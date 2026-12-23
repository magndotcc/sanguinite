// Records vanilla 26.4.1's real answers for Calcite's rig cases, and proves each against the hash
// Calcite committed. Calcite's repository holds only hashes, which say that an answer is wrong
// but not where.
//
//   node tools/goldens/record.mjs PROBE [PROBE...] [--out DIR] [--limit N]
//
// It runs Calcite's vanilla adapter (MIT), which calls the classes in Mojang's jar directly. It
// never starts a Minecraft server. The output comes from Mojang's code: keep it out of the repo.
// Each line of DIR/PROBE.jsonl is one case:
//   {"id","input","blobs":[hex...],"output","out":[hex...],"verified":true|false|null}
// `verified` is null where the runner normalises the answer before hashing ("unordered" cases).
import { spawn } from "node:child_process";
import { createHash } from "node:crypto";
import { createWriteStream, existsSync, mkdirSync, readFileSync, readdirSync, renameSync } from "node:fs";
import { homedir } from "node:os";

const REF = process.env.CALCITE_REF ?? "/tmp/calcite-ref/src";
const ORACLE = process.env.MC_ORACLE ?? "/tmp/mc-oracle";
const JAVA = process.env.JAVA25 ?? "/usr/lib/jvm/java-25-openjdk-amd64/bin/java";

const argv = process.argv.slice(2);
const opt = (name, fallback) => {
  const i = argv.indexOf(name);
  return i < 0 ? fallback : argv.splice(i, 2)[1];
};
const outDir = opt("--out", `${homedir()}/.cache/bmc-ref/goldens`);
const limit = Number(opt("--limit", "Infinity"));
if (!argv.length) {
  console.error("usage: record.mjs PROBE [PROBE...] [--out DIR] [--limit N]");
  process.exit(2);
}

// --- case blobs (rig/README.md, "Blobs in case files") ---
const M64 = (1n << 64n) - 1n;
const splitmix = (seed) => {
  let s = BigInt(seed) & M64;
  return () => {
    s = (s + 0x9e3779b97f4a7c15n) & M64;
    let z = s;
    z = ((z ^ (z >> 30n)) * 0xbf58476d1ce4e5b9n) & M64;
    z = ((z ^ (z >> 27n)) * 0x94d049bb133111ebn) & M64;
    return z ^ (z >> 31n);
  };
};
const num = (v) => {
  const s = String(v).toLowerCase();
  const sign = s.startsWith("-") ? -1 : 1;
  const t = s.replace(/^[+-]/, "");
  if (t === "nan") return NaN;
  if (t.startsWith("inf")) return sign * Infinity;
  const h = /^0x([0-9a-f]*)\.?([0-9a-f]*)p([+-]?\d+)$/.exec(t);
  if (!h) return Number(s);
  let e = Number(h[3]) - 4 * h[2].length;
  let m = Number(BigInt("0x" + (h[1] + h[2] || "0")));
  while (e < -1000) { m /= 2 ** 60; e += 60; }
  return sign * m * 2 ** e;
};
const pack = (vals, size, put) => {
  const b = Buffer.alloc(vals.length * size);
  vals.forEach((v, i) => put(b, v, i * size));
  return b;
};
const f64 = (v) => pack(v, 8, (b, x, o) => b.writeDoubleBE(x, o));
const f32 = (v) => pack(v, 4, (b, x, o) => b.writeFloatBE(x, o));
const i32 = (v) => pack(v, 4, (b, x, o) => b.writeInt32BE(Number(x), o));
const i64 = (v) => pack(v, 8, (b, x, o) => b.writeBigInt64BE(BigInt.asIntN(64, BigInt(x)), o));
const u64 = (v) => pack(v, 8, (b, x, o) => b.writeBigUInt64BE(x, o));
const u32 = (v) => pack(v, 4, (b, x, o) => b.writeUInt32BE(Number(x), o));
const generate = (p) => {
  const next = splitmix(p.seed);
  if (p.gen === "f64_bits") return u64(Array.from({ length: p.count }, next));
  if (p.gen === "f32_bits") return u32(Array.from({ length: p.count }, () => next() >> 32n));
  const ranges = p.ranges ?? [[p.min, p.max]];
  const vals = [];
  for (let i = 0; i < p.count; i++) {
    for (const [lo, hi] of ranges) {
      if (p.gen === "i32_range") {
        vals.push(BigInt(lo) + (next() % (BigInt(hi) - BigInt(lo) + 1n)));
      } else {
        vals.push(num(lo) + (num(hi) - num(lo)) * (Number(next() >> 11n) * 2 ** -53));
      }
    }
  }
  if (p.gen === "i32_range") return i32(vals);
  if (p.gen === "f64_range") return f64(vals);
  if (p.gen === "f32_range") return f32(vals);
  throw new Error(`unknown generator ${p.gen}`);
};
const part = (p) => {
  if (typeof p === "string") return Buffer.from(p, "base64");
  if (Array.isArray(p)) return Buffer.concat(p.map(part));
  if (p.gen) return generate(p);
  if (p.hex) return Buffer.from(p.hex.join("").replace(/\s/g, ""), "hex");
  if (p.f64) return f64(p.f64.map(num));
  if (p.f32) return f32(p.f32.map(num));
  if (p.f64_bits) return u64(p.f64_bits.map((x) => BigInt("0x" + x)));
  if (p.f32_bits) return u32(p.f32_bits.map((x) => BigInt("0x" + x)));
  if (p.i32) return i32(p.i32);
  if (p.i64) return i64(p.i64);
  throw new Error(`unknown blob part ${JSON.stringify(p).slice(0, 80)}`);
};

// Case files keep numbers as written: a plain JSON.parse would send -0.0 as 0 and 1.0 as 1.
const parseExact = (text) =>
  JSON.parse(text, (_, v, ctx) => (typeof v === "number" && ctx.source !== String(v) ? JSON.rawJSON(ctx.source) : v));

// --- hashing (rig/PROTOCOL.md, "Results and hashes") ---
const canonical = (v) =>
  Array.isArray(v) ? `[${v.map(canonical).join(",")}]`
  : v && typeof v === "object"
    ? `{${Object.keys(v).sort((a, b) => Buffer.compare(Buffer.from(a), Buffer.from(b)))
        .map((k) => `${JSON.stringify(k)}:${canonical(v[k])}`).join(",")}}`
  : JSON.stringify(v);
const hashOf = (output, blobs) => {
  const h = createHash("sha256").update(canonical(output));
  for (const b of blobs) {
    const n = Buffer.alloc(8);
    n.writeBigUInt64BE(BigInt(b.length));
    h.update(n).update(b);
  }
  return h.digest("hex");
};

// --- the adapter: one frame out, one frame back ---
// Calcite records with -XX:-UseLibmIntrinsic, which makes Math.log, pow, sin and cos answer like StrictMath. A
// normal server runs without it, so we do too: cases that depend on the last bit then differ from Calcite's
// hashes (`verified` is false for them). Record on an Intel processor: AMD's differ in the last bit again.
const start = () => {
  const cp = readFileSync(`${ORACLE}/classpath.txt`, "utf8");
  const child = spawn(JAVA, [
    "-Xmx1500m", "-Xss64m", "-XX:-OmitStackTraceInFastThrow", "-Dfile.encoding=UTF-8",
    `-Dlog4j2.configurationFile=${REF}/oracle/vanilla-adapter/log4j2.xml`,
    "-cp", `${ORACLE}/probe-classes:${cp}`, "calcite.rig.vanilla.Main",
  ], { cwd: ORACLE, stdio: ["pipe", "pipe", "pipe"] });
  let log = "";
  child.stderr.on("data", (d) => { log = (log + d).slice(-4000); });
  const it = child.stdout[Symbol.asyncIterator]();
  let chunks = [], have = 0;
  const read = async (n) => {
    while (have < n) {
      const { value, done } = await it.next();
      if (done) throw new Error(`adapter exited\n${log}`);
      chunks.push(value);
      have += value.length;
    }
    const all = chunks.length === 1 ? chunks[0] : Buffer.concat(chunks);
    chunks = [all.subarray(n)];
    have = all.length - n;
    return all.subarray(0, n);
  };
  const ask = async (header, blobs = []) => {
    const h = Buffer.from(JSON.stringify({ ...header, blobs: blobs.map((b) => b.length) }));
    const n = Buffer.alloc(4);
    n.writeUInt32BE(h.length);
    child.stdin.write(Buffer.concat([n, h, ...blobs]));
    const back = JSON.parse((await read((await read(4)).readUInt32BE(0))).toString("utf8"));
    const got = [];
    for (const len of back.blobs ?? []) got.push(Buffer.from(await read(len)));
    return { ...back, got };
  };
  return { ask, child };
};

mkdirSync(outDir, { recursive: true });
let bad = 0;
for (const probe of argv) {
  const dir = `${REF}/cases/${probe}`;
  const expectedFile = `${REF}/expected/26.4.1/${probe}.json`;
  if (!existsSync(dir) || !existsSync(expectedFile)) {
    console.log(`${probe}: no cases or no expected hashes`);
    bad++;
    continue;
  }
  const { hashes } = JSON.parse(readFileSync(expectedFile, "utf8"));
  const cases = readdirSync(dir).filter((f) => f.endsWith(".json")).sort()
    .flatMap((f) => {
      const text = readFileSync(`${dir}/${f}`, "utf8");
      const plain = JSON.parse(text).cases ?? [];
      const exact = parseExact(text).cases ?? [];
      // Blobs are expanded here, so they need real numbers; the input goes to vanilla as written.
      return plain.map((c, i) => ({ ...c, input: exact[i].input }));
    })
    .filter((c) => c.system !== "windows").slice(0, limit);
  const { ask, child } = start();
  const n = { ok: 0, mismatch: 0, unordered: 0, unhashed: 0, failed: 0 };
  const wrong = [];
  const tmp = `${outDir}/${probe}.jsonl.tmp`;
  const file = createWriteStream(tmp);
  try {
    await ask({ type: "hello", protocol: 1 });
    let id = 0;
    for (const c of cases) {
      const blobs = (c.blobs ?? []).map(part);
      const r = await ask({ type: "run", id: id++, probe, case: c.id, input: c.input }, blobs);
      if (r.status !== "ok") {
        n.failed++;
        wrong.push(`${c.id}: ${r.status} ${r.message ?? ""}`.slice(0, 200));
        continue;
      }
      let verified = null;
      if (c.unordered) n.unordered++;
      else if (!hashes[c.id]) n.unhashed++;
      else if ((verified = hashOf(r.output, r.got) === hashes[c.id])) n.ok++;
      else { n.mismatch++; wrong.push(`${c.id}: hash differs`); }
      const line = JSON.stringify({
        id: c.id, input: c.input, blobs: blobs.map((b) => b.toString("hex")),
        output: r.output, out: r.got.map((b) => b.toString("hex")), verified,
      });
      if (!file.write(line + "\n")) await new Promise((ok) => file.once("drain", ok));
    }
  } catch (e) {
    n.failed++;
    wrong.push(String(e.message).slice(0, 600));
  }
  child.stdin.end();
  child.kill();
  await new Promise((ok) => file.end(ok));
  if (n.failed || n.mismatch) bad++;
  renameSync(tmp, `${outDir}/${probe}.jsonl`);
  console.log(`${probe}: ${cases.length} cases, verified ${n.ok}, mismatch ${n.mismatch}, unordered ${n.unordered}, no hash ${n.unhashed}, failed ${n.failed}`);
  for (const w of wrong.slice(0, 5)) console.log(`   ${w}`);
}
process.exit(bad ? 1 : 0);
