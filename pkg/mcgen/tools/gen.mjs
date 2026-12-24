#!/usr/bin/env node
// Writes mcgen.dat: the JSON world generation reads, vanilla's worldgen registries and the tags they
// name, and the structure templates its features place. ../packed.blood reads it and says how it's laid out.
//
//   node pkg/mcgen/tools/gen.mjs [--ref DIR] [--out FILE]
//
// DIR is the data generator's output, with server.jar beside it. What's written is Mojang's: it's
// made on the user's machine and never enters the repository.
import { existsSync, mkdirSync, readFileSync, readdirSync, renameSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { deflateSync, gunzipSync, inflateRawSync } from 'node:zlib';

const args = process.argv.slice(2);
const option = (name, other) => { const i = args.indexOf(name); return i >= 0 && args[i + 1] ? args[i + 1] : other; };
const ref = resolve(option('--ref', '/tmp/mc-ref-26/generated'));
const out = resolve(option('--out', 'build/mcgen.dat'));
const data = join(ref, 'data', 'minecraft');
const jar = join(dirname(ref), 'server.jar');
const fail = (why) => { console.error(`mcgen.dat: ${why}`); process.exit(1); };

const VERSION = 1;
const REGISTRIES = [
  'dimension_type',
  'worldgen/biome', 'worldgen/block_state_provider', 'worldgen/carver', 'worldgen/density_function', 'worldgen/feature',
  'worldgen/material_condition', 'worldgen/material_rule', 'worldgen/multi_noise_biome_source_parameter_list', 'worldgen/noise',
  'worldgen/noise_settings', 'worldgen/placed_feature', 'worldgen/processor_list', 'worldgen/structure', 'worldgen/structure_set', 'worldgen/template_pool', 'worldgen/world_preset', 'tags/block', 'tags/fluid', 'tags/worldgen/biome', 'tags/worldgen/feature',
];

/** JSON without its white space. Numbers keep their text, which vanilla reads floats from. */
function squeeze(text) {
  JSON.parse(text);
  return text.replace(/"(?:[^"\\]|\\.)*"|\s+/g, (m) => (m[0] === '"' ? m : ''));
}

const files = [];
for (const dir of REGISTRIES) {
  const top = join(data, dir);
  if (!existsSync(top)) fail(`no ${top}`);
  const tag = dir.startsWith('tags/');
  const walk = (at, prefix) => {
    for (const e of readdirSync(at, { withFileTypes: true }).sort((a, b) => (a.name < b.name ? -1 : 1))) {
      if (e.isDirectory()) walk(join(at, e.name), `${prefix}${e.name}/`);
      else if (e.name.endsWith('.json')) {
        const id = `minecraft:${prefix}${e.name.slice(0, -5)}`;
        files.push({ registry: tag ? 'tags' : dir, id, body: Buffer.from(squeeze(readFileSync(join(at, e.name), 'utf8'))) });
      }
    }
  };
  walk(top, tag ? `${dir.slice(5)}/` : '');
}

/** The files of a zip, by name, each read as it's asked for. */
function unzip(b) {
  let end = b.length - 22;
  while (end >= 0 && b.readUInt32LE(end) !== 0x06054b50) end--;
  if (end < 0) fail('server.jar is not a zip');
  const found = new Map();
  let at = b.readUInt32LE(end + 16);
  for (let i = b.readUInt16LE(end + 10); i > 0; i--) {
    const method = b.readUInt16LE(at + 10);
    const size = b.readUInt32LE(at + 20);
    const name = b.readUInt16LE(at + 28);
    const local = b.readUInt32LE(at + 42);
    found.set(b.toString('utf8', at + 46, at + 46 + name), () => {
      const from = local + 30 + b.readUInt16LE(local + 26) + b.readUInt16LE(local + 28);
      return method === 0 ? b.subarray(from, from + size) : inflateRawSync(b.subarray(from, from + size));
    });
    at += 46 + name + b.readUInt16LE(at + 30) + b.readUInt16LE(at + 32);
  }
  return found;
}

const outer = unzip(readFileSync(jar));
const listed = outer.get('META-INF/versions.list')?.().toString().trim().split('\n')[0].split('\t');
if (!listed) fail('server.jar lists no version');
const inner = unzip(outer.get(`META-INF/versions/${listed[2]}`)());
const version = JSON.parse(inner.get('version.json')().toString());
const templates = new Set();
for (const f of files) {
  if (f.registry !== 'worldgen/feature') continue;
  for (const m of f.body.toString().matchAll(/"minecraft:([a-z0-9_./-]+)"/g)) {
    if (inner.has(`data/minecraft/structure/${m[1]}.nbt`)) templates.add(m[1]);
  }
}
for (const name of [...templates].sort()) {
  files.push({ registry: 'structure', id: `minecraft:${name}`, body: gunzipSync(inner.get(`data/minecraft/structure/${name}.nbt`)()) });
}

const u32 = (n) => { const b = Buffer.alloc(4); b.writeUInt32LE(n); return b; };
const u16 = (n) => { const b = Buffer.alloc(2); b.writeUInt16LE(n); return b; };
const name = (s) => { const b = Buffer.from(s); return Buffer.concat([u16(b.length), b]); };
const names = [...new Set(files.map((f) => f.registry))];
const body = Buffer.concat([
  u32(names.length), ...names.map(name), u32(files.length),
  ...files.map((f) => Buffer.concat([u16(names.indexOf(f.registry)), name(f.id), u32(f.body.length)])),
  ...files.map((f) => f.body),
]);
const all = Buffer.concat([Buffer.from('BMCWGEN\0'), u32(VERSION), u32(version.world_version), u32(body.length), deflateSync(body, { level: 9 })]);
mkdirSync(dirname(out), { recursive: true });
writeFileSync(`${out}.part`, all);
renameSync(`${out}.part`, out);
console.log(`${out}: ${version.id}, ${files.length} files, ${body.length} bytes, ${all.length} packed`);
