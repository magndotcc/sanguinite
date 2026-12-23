#!/usr/bin/env node
// Makes the fixtures of the recorded `features` cases: those without structures for mcfeat's tests, each with the
// terrain vanilla has before the feature is placed, and those with structures for pkg/mcstruct/features_goldens_tests.blood,
// which makes the terrain itself. Nothing it writes belongs in the repository.
//   node pkg/mcfeat/tools/fixtures.mjs [--work DIR] [--pack] [--structured]
//     (--pack: only pack.bin; --structured: only the cases with structures)
// Needs /tmp/mc-ref-26 and /tmp/mc-oracle, and ~/.cache/bmc-ref/goldens/features.jsonl.
// The terrain takes about ten minutes the first time and is kept in DIR.
import { createReadStream, existsSync, mkdirSync, readFileSync, readdirSync, renameSync, statSync, writeFileSync } from 'node:fs';
import { createInterface } from 'node:readline';
import { execFileSync } from 'node:child_process';
import { homedir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { deflateSync, gunzipSync } from 'node:zlib';

const args = process.argv.slice(2);
const here = dirname(fileURLToPath(import.meta.url));
const at = args.indexOf('--work');
const work = at >= 0 ? args[at + 1] : join(homedir(), '.cache/bmc-ws/mcfeat');
const goldens = join(homedir(), '.cache/bmc-ref/goldens/features.jsonl');
const out = join(homedir(), '.cache/bmc-ref/fixtures/mcfeat');
const DATA = '/tmp/mc-ref-26/generated/data';
const JAR = '/tmp/mc-oracle/jar/META-INF/versions/26.4.1/server-26.4.1.jar';
// Java 25 in a queue shared with everybody else on this machine.
const JAVA = fileURLToPath(new URL('../../../tools/java', import.meta.url));
const PLACE_FILES = 12;
const DECORATE_FILES = 6;
const STRUCTURED_FILES = { grid: 15, orders: 7, structured: 8 };
mkdirSync(out, { recursive: true });
mkdirSync(join(work, 'pre'), { recursive: true });

class Out {
  constructor() { this.parts = []; this.buf = Buffer.alloc(1 << 16); this.n = 0; }
  byte(b) { if (this.n === this.buf.length) this.flush(); this.buf[this.n++] = b; }
  flush() { this.parts.push(Buffer.from(this.buf.subarray(0, this.n))); this.n = 0; }
  varint(v) { while (v > 127) { this.byte((v & 127) | 128); v >>>= 7; } this.byte(v); }
  raw(b) { this.flush(); this.parts.push(b); }
  text(s) { const b = Buffer.from(s, 'utf8'); this.varint(b.length); this.raw(b); }
  done() { this.flush(); return Buffer.concat(this.parts); }
}

class In {
  constructor(b) { this.b = b; this.at = 0; }
  i32() { const v = this.b.readInt32BE(this.at); this.at += 4; return v; }
  varint() { let v = 0, s = 0; for (;;) { const c = this.b[this.at++]; v |= (c & 127) << s; if (c < 128) return v; s += 7; } }
}

/** Runs of a chunk into `into`, states from `next`. */
function fill(into, size, next) {
  for (let i = 0; i < size;) {
    const [state, n] = next();
    into.fill(state, i, i + n);
    i += n;
  }
}

/** Skips one NBT value of `type`. */
function skipTag(r, type) {
  const b = r.b;
  switch (type) {
    case 0: return;
    case 1: r.at += 1; return;
    case 2: r.at += 2; return;
    case 3: case 5: r.at += 4; return;
    case 4: case 6: r.at += 8; return;
    case 7: { const n = r.i32(); r.at += n; return; }
    case 8: { const n = b.readUInt16BE(r.at); r.at += 2 + n; return; }
    case 9: { const t = b[r.at++]; const n = r.i32(); for (let i = 0; i < n; i++) skipTag(r, t); return; }
    case 10: for (;;) { const t = b[r.at++]; if (t === 0) return; const n = b.readUInt16BE(r.at); r.at += 2 + n; skipTag(r, t); }
    case 11: { const n = r.i32(); r.at += 4 * n; return; }
    case 12: { const n = r.i32(); r.at += 8 * n; return; }
    default: throw new Error(`tag type ${type}`);
  }
}

/**
 * A case: its ID, input and output as JSON, whether there is a blob, then the terrain as PreState.java
 * writes it, and for each op: each chunk's changed blocks, as (unchanged, how many, state) runs ending
 * in a zero count, the rest of the chunk as recorded with its length first, and the changes of points of interest.
 */
function convert(row, input) {
  const w = new Out();
  w.text(row.id);
  w.text(input);
  w.text(JSON.stringify(row.output));
  const pre = readFileSync(join(work, 'pre', `${row.id}.pre`));
  const has = row.out.length > 0;
  w.byte(has ? 1 : 0);
  w.varint(pre.length);
  w.raw(pre);
  if (!has) return w.done();
  const height = row.input.level[1];
  const size = height * 256;
  const a = new In(pre);
  for (let i = a.varint(); i > 0; i--) { const n = a.varint(); a.at += n; }
  const before = new Uint16Array(size);
  const after = new Uint16Array(size);
  const biomes = new Uint16Array(size);
  if (row.out.length !== 1) throw new Error(`${row.id}: ${row.out.length} blobs`);
  const r = new In(Buffer.from(row.out[0], 'hex'));
  for (let op = 0; op < row.input.ops.length; op++) {
    for (let c = 0; c < 9; c++) {
      fill(before, size, () => [a.varint(), a.varint()]);
      for (let s = 0; s < height / 16; s++) for (let n = a.varint(); n > 0; n--) a.varint();
      fill(biomes, size, () => [a.varint(), a.varint()]);
      let runs = r.i32();
      fill(after, size, () => { runs--; return [r.i32(), r.i32()]; });
      if (runs !== 0) throw new Error(`${row.id}: ${runs} runs left`);
      let same = 0;
      for (let i = 0; i < size;) {
        // The recorded blocks of a section of nothing but air read as plain air; leave that to the test.
        if (before[i] === after[i]) { same++; i++; continue; }
        let n = 1;
        while (i + n < size && after[i + n] === after[i] && before[i + n] !== after[i + n]) n++;
        w.varint(same); w.varint(n); w.varint(after[i]);
        same = 0;
        i += n;
      }
      w.varint(same); w.varint(0);
      const from = r.at;
      r.at += 2 * 256 * 4;
      for (let s = 0; s < height / 16; s++) { const n = r.i32(); r.at += 4 * n; }
      r.at += 4 * 256 * 4;
      for (let n = r.i32(); n > 0; n--) { r.at += 12; skipTag(r, r.b[r.at++]); }
      for (let n = r.i32(); n > 0; n--) r.at += 20;
      for (let n = r.i32(); n > 0; n--) r.at += 20;
      for (let n = r.i32(); n > 0; n--) skipTag(r, r.b[r.at++]);
      w.varint(r.at - from);
      w.raw(r.b.subarray(from, r.at));
    }
    const from = r.at;
    r.at += 4 + 20 * r.b.readInt32BE(from);
    w.varint(r.at - from);
    w.raw(r.b.subarray(from, r.at));
  }
  if (r.at !== r.b.length) throw new Error(`${row.id}: ${r.b.length - r.at} bytes left`);
  if (a.at !== pre.length) throw new Error(`${row.id}: the terrain has ${pre.length - a.at} bytes left`);
  return w.done();
}

let unverified = 0;

/** Reads the golden rows with structures, or those that place or decorate without: calls `each(row)`. */
async function rows(each, structured = false) {
  for await (const line of createInterface({ input: createReadStream(goldens), crlfDelay: Infinity })) {
    if (line.length === 0) continue;
    const row = JSON.parse(line);
    if ((row.input.ops[0][0] === 'structured') !== structured) continue;
    // `verified` tells whether the answer has the hash Calcite publishes. Calcite recorded with -XX:-UseLibmIntrinsic,
    // so an answer that hangs on the last bit of a sine may rightly differ; a row without the field was never checked.
    if (typeof row.verified !== 'boolean') throw new Error(`${row.id} has no \`verified\``);
    if (row.output === undefined || row.output === null || !Array.isArray(row.out)) throw new Error(`${row.id} has no answer`);
    // An op leaves a blob, unless vanilla refuses the feature or throws, which the output then says.
    if (row.out.some((b) => b.length === 0) || (row.out.length === 0 && Object.keys(row.output).length === 0)) throw new Error(`${row.id} has an empty answer`);
    if (!row.verified) unverified++;
    await each(row);
  }
}

function terrain(wanted) {
  const missing = wanted.filter((r) => !existsSync(join(work, 'pre', `${r.id}.pre`)));
  if (missing.length === 0) return;
  console.log(`recording the terrain of ${missing.length} cases`);
  const cases = join(work, 'cases-missing.jsonl');
  writeFileSync(cases, missing.map((r) => JSON.stringify({ id: r.id, input: r.input }) + '\n').join(''));
  const cp = `/tmp/mc-oracle/probe-classes:${readFileSync('/tmp/mc-oracle/classpath.txt', 'utf8').trim()}`;
  mkdirSync(join(work, 'classes'), { recursive: true });
  execFileSync(JAVA, ['-Xmx1g', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-cp', cp, '-d', join(work, 'classes'), join(here, 'PreState.java')], { stdio: 'inherit' });
  execFileSync(JAVA, ['-Xmx1g', '-Dthreads=2',
    '-Dlog4j2.configurationFile=/tmp/calcite-ref/src/oracle/vanilla-adapter/log4j2.xml',
    '-cp', `${join(work, 'classes')}:${cp}`, 'calcite.rig.vanilla.PreState', cases, join(work, 'pre')], { stdio: ['ignore', 'ignore', 'inherit'] });
}

/** Vanilla's own data that features are read from, as (registry, ID, text), and its templates' NBT. */
function pack() {
  const w = new Out();
  const files = [];
  const walk = (dir, prefix, registry) => {
    for (const e of readdirSync(dir, { withFileTypes: true }).sort((x, y) => (x.name < y.name ? -1 : 1))) {
      if (e.isDirectory()) walk(join(dir, e.name), `${prefix}${e.name}/`, registry);
      else if (e.name.endsWith('.json')) files.push([registry, `minecraft:${prefix}${e.name.slice(0, -5)}`, readFileSync(join(dir, e.name), 'utf8')]);
    }
  };
  for (const registry of ['worldgen/feature', 'worldgen/placed_feature', 'worldgen/block_state_provider', 'worldgen/processor_list', 'worldgen/biome', 'worldgen/noise_settings',
    'worldgen/multi_noise_biome_source_parameter_list', 'tags']) {
    walk(join(DATA, 'minecraft', registry), '', registry);
  }
  w.varint(files.length);
  for (const [registry, id, text] of files) { w.text(registry); w.text(id); w.text(JSON.stringify(JSON.parse(text))); }
  const wanted = new Set();
  for (const [registry, , text] of files) {
    if (registry !== 'worldgen/feature') continue;
    for (const m of text.matchAll(/"minecraft:([a-z_0-9]+\/[a-z_0-9/]+)"/g)) wanted.add(m[1]);
  }
  const listed = execFileSync('unzip', ['-Z1', JAR, 'data/minecraft/structure/*'], { maxBuffer: 1 << 26 }).toString().split('\n');
  const names = [...wanted].filter((n) => listed.includes(`data/minecraft/structure/${n}.nbt`)).sort();
  w.varint(names.length);
  for (const n of names) {
    w.text(`minecraft:${n}`);
    const nbt = gunzipSync(execFileSync('unzip', ['-p', JAR, `data/minecraft/structure/${n}.nbt`], { maxBuffer: 1 << 26 }));
    w.varint(nbt.length);
    w.raw(nbt);
  }
  write('pack.bin', w.done());
  console.log(`pack: ${files.length} files, ${names.length} templates`);
}

/** Writes a file whole: its size, then its bytes with zlib. */
function write(name, body) {
  const head = Buffer.alloc(4);
  head.writeUInt32LE(body.length);
  const path = join(out, name);
  writeFileSync(`${path}.part`, Buffer.concat([head, deflateSync(body, { level: 6 })]));
  renameSync(`${path}.part`, path);
}

/** A case as it lies in a file: its size, its size with zlib, and its bytes. */
function pressed(body) {
  const zipped = deflateSync(body, { level: 6 });
  const head = Buffer.alloc(8);
  head.writeUInt32LE(body.length, 0);
  head.writeUInt32LE(zipped.length, 4);
  return Buffer.concat([head, zipped]);
}

/** Writes a file of cases: how many, then each. */
function writeCases(name, cases) {
  const head = Buffer.alloc(4);
  head.writeUInt32LE(cases.length);
  writeFileSync(join(out, `${name}.part`), Buffer.concat([head, ...cases]));
  renameSync(join(out, `${name}.part`), join(out, `${name}.bin`));
  return (statSync(join(out, `${name}.bin`)).size / 1e6).toFixed(1);
}

/**
 * The cases with structures: each case's ID, its input as JSON and its blob as recorded. The cases of one world
 * (seed, settings, biomes) stay in one file, so that a test works out the world's structures once.
 */
async function structured() {
  const worlds = new Map();
  await rows((row) => {
    if (row.out.length !== 1) throw new Error(`${row.id}: ${row.out.length} blobs`);
    const w = new Out();
    w.text(row.id);
    w.text(JSON.stringify(row.input));
    w.raw(Buffer.from(row.out[0], 'hex'));
    const kind = row.id.split('-')[0];
    const { seed, settings, source, level } = row.input;
    const key = kind === 'structured' ? row.id : JSON.stringify([kind, seed, settings, source, level]);
    const weight = { 'minecraft:end': 1, 'minecraft:nether': 2 }[settings] ?? 3;
    if (!worlds.has(key)) worlds.set(key, { kind, ops: 0, weight: 0, cases: [] });
    const world = worlds.get(key);
    world.ops += row.input.ops.length;
    world.weight += row.input.ops.length * weight;
    world.cases.push(pressed(w.done()));
  }, true);
  for (const [kind, count] of Object.entries(STRUCTURED_FILES)) {
    const files = [];
    for (let i = 0; i < count; i++) files.push({ name: `${kind}${String(i).padStart(2, '0')}`, ops: 0, weight: 0, cases: [] });
    for (const world of [...worlds.values()].filter((w) => w.kind === kind).sort((x, y) => y.weight - x.weight)) {
      const f = files.reduce((x, y) => (y.weight < x.weight ? y : x));
      f.ops += world.ops;
      f.weight += world.weight;
      f.cases.push(...world.cases);
    }
    for (const f of files) console.log(`${f.name}: ${f.cases.length} cases, ${f.ops} ops, ${writeCases(f.name, f.cases)} MB`);
  }
}

process.on('exit', () => { if (unverified > 0) console.log(`${unverified} rows read whose answer differs from Calcite's`); });
if (args.includes('--structured')) {
  await structured();
  process.exit(0);
}
pack();
if (args.includes('--pack')) process.exit(0);
const wanted = [];
await rows((row) => { wanted.push({ id: row.id, input: row.input, kind: row.input.ops[0][0], ops: row.input.ops.length }); });
terrain(wanted);
// Cases go to the file with the fewest ops, largest first, so the files take about as long as each other.
const files = [];
for (let i = 0; i < PLACE_FILES; i++) files.push({ name: `place${String(i).padStart(2, '0')}`, kind: 'place', ops: 0, cases: [] });
for (let i = 0; i < DECORATE_FILES; i++) files.push({ name: `decorate${i}`, kind: 'decorate', ops: 0, cases: [] });
const home = new Map();
for (const c of [...wanted].sort((x, y) => y.ops - x.ops || (x.id < y.id ? -1 : 1))) {
  const f = files.filter((x) => x.kind === c.kind).sort((x, y) => x.ops - y.ops)[0];
  f.ops += c.ops;
  home.set(c.id, f);
}
await rows((row) => {
  const body = convert(row, JSON.stringify(row.input));
  home.get(row.id).cases.push(pressed(body));
});
for (const f of files) console.log(`${f.name}: ${f.cases.length} cases, ${f.ops} ops, ${writeCases(f.name, f.cases)} MB`);
await structured();
