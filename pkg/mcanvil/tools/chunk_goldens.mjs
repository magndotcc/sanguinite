// Records vanilla's answers for chunks in the current format, as goldens/chunk_nbt_current.jsonl.
//
//   node pkg/mcanvil/tools/chunk_goldens.mjs [GOLDENS_DIR]
//
// Calcite's `chunk_nbt` cases still spell the status key `Status`, which 26.4.1 doesn't read, so
// vanilla answers "no chunk" to all 265 of them. This runs the same cases with the key and data
// version of 26.4.1, plus cases of our own for what they leave out. The recorder is
// tools/goldens/record.mjs; nothing starts a Minecraft server.
import { spawnSync } from "node:child_process";
import { mkdirSync, readFileSync, renameSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const REF = process.env.CALCITE_REF ?? "/tmp/calcite-ref/src";
const REPORTS = process.env.MC_REPORTS ?? "/tmp/mc-ref-26/generated/reports";
const goldens = process.argv[2] ?? `${homedir()}/.cache/bmc-ref/goldens`;
const work = `${homedir()}/.cache/bmc-ws/mcanvil-chunk-cases`;
const recorder = join(dirname(fileURLToPath(import.meta.url)), "../../../tools/goldens/record.mjs");

const cases = JSON.parse(readFileSync(`${REF}/cases/chunk_nbt/generated.json`, "utf8")).cases.map((c) => ({
  ...c,
  input: { ...c.input, snbt: c.input.snbt.replace(/([{,])Status:/g, "$1status:").replace(/DataVersion:5023\b/g, "DataVersion:5141") },
}));

// --- our own cases ---
let seed = 0x2545f491;
const random = (bound) => {
  seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5;
  return (seed >>> 0) % bound;
};
const blocks = Object.keys(JSON.parse(readFileSync(`${REPORTS}/blocks.json`, "utf8")));
const biomes = "plains forest desert ocean river taiga swamp jungle savanna badlands dripstone_caves lush_caves deep_dark beach snowy_plains mushroom_fields cherry_grove meadow"
  .split(" ").map((b) => `minecraft:${b}`);
const pack = (values, bits) => {
  const per = Math.floor(64 / bits), out = [];
  for (let i = 0; i < values.length; i += per) {
    let word = 0n;
    values.slice(i, i + per).forEach((v, k) => { word |= BigInt(v) << BigInt(k * bits); });
    out.push(BigInt.asIntN(64, word));
  }
  return out;
};
const longs = (words) => `[L;${words.map((w) => `${w}L`).join(",")}]`;
const log2 = (n) => Math.ceil(Math.log2(n));
const names = (list) => list.map((n) => `"${n}"`).join(",");
const box = (palette, data) => `{palette:[${names(palette)}]${data ? `,data:${data}` : ""}}`;
const fill = (size, pick) => Array.from({ length: size }, (_, i) => pick(i));
const section = (y, parts) => `{${[...Object.entries(parts).map(([k, v]) => `${k}:${v}`), `Y:${y}b`].join(",")}}`;
const chunk = (sections, status = "full", extra = "") =>
  `{DataVersion:5141,xPos:3,yPos:-4,zPos:-7,LastUpdate:1L,InhabitedTime:2L,status:"minecraft:${status}",sections:[${sections.join(",")}]${extra}}`;
const add = (id, snbt, min_y = -64, sections = 24) => cases.push({ id: `bmc-${id}`, input: { min_y, sections, snbt } });
const light = `[B;${fill(2048, (i) => `${(i * 7) % 128}b`).join(",")}]`;
const stone = box(["minecraft:stone"]), plains = box(["minecraft:plains"]);

// Block palettes: past 256 entries, with entries nobody uses, repeated entries, one value only.
for (const n of [17, 33, 65, 129, 256, 257, 300, 512, 513]) {
  const bits = Math.max(4, log2(n));
  add(`blocks-all-${n}`, chunk([section(0, { block_states: box(blocks.slice(0, n), longs(pack(fill(4096, (i) => (i < n ? n - 1 - i : random(n))), bits))) })]));
  add(`blocks-few-of-${n}`, chunk([section(0, { block_states: box(blocks.slice(0, n), longs(pack(fill(4096, () => n - 1 - random(5)), bits))) })]));
  add(`blocks-one-of-${n}`, chunk([section(0, { block_states: box(blocks.slice(0, n), longs(pack(fill(4096, () => n >> 1), bits))) })]));
  add(`blocks-wrong-length-${n}`, chunk([section(0, { block_states: box(blocks.slice(0, n), longs(pack(fill(4000, () => 1), bits))) })]));
}
for (const at of [0, 1, 15, 16, 4095]) {
  add(`blocks-past-palette-at-${at}`, chunk([section(0, { block_states: box(blocks.slice(0, 9), longs(pack(fill(4096, (i) => (i === at ? 12 : i % 9)), 4))) })]));
  add(`blocks-past-big-palette-at-${at}`, chunk([section(0, { block_states: box(blocks.slice(0, 300), longs(pack(fill(4096, (i) => (i === at ? 400 : i % 9)), 9))) })]));
}
for (const n of [300, 70, 20, 3]) {
  const repeated = fill(n, (i) => ["minecraft:stone", "minecraft:dirt", "minecraft:nope", "minecraft:air"][i % 4]);
  add(`blocks-repeated-${n}`, chunk([section(0, { block_states: box(repeated, longs(pack(fill(4096, () => random(n)), Math.max(4, log2(n))))) })]));
}
add("blocks-extra-word", chunk([section(0, { block_states: box(blocks.slice(0, 9), longs([...pack(fill(4096, (i) => i % 9), 4), 0n])) })]));
add("blocks-high-bits-set", chunk([section(0, { block_states: box(blocks.slice(0, 32), longs(pack(fill(4096, (i) => i % 32), 5).map((w) => BigInt.asIntN(64, w | (15n << 60n))))) })]));
add("blocks-single-with-data", chunk([section(0, { block_states: box(["minecraft:dirt"], longs(pack(fill(4096, () => 1), 4))) })]));

// Per-block biomes and the coarse biomes that generation uses.
for (const [key, size] of [["biomes", 4096], ["noise_biomes", 64]]) {
  for (const n of [1, 2, 3, 4, 5, 8, 9, 16, 17, 18, 40, 300]) {
    const palette = fill(n, (i) => biomes[i % biomes.length]);
    const bits = log2(n);
    const data = (pick, length = size) => (bits ? longs(pack(fill(length, pick), bits)) : "");
    const used = (parts) => chunk([section(0, { block_states: stone, ...parts }), section(1, { block_states: stone })], "terrain");
    add(`${key}-${n}`, used({ [key]: box(palette, data((i) => (i < n ? n - 1 - i : random(n)))) }));
    if (n > 1) {
      add(`${key}-one-of-${n}`, used({ [key]: box(palette, data(() => n - 1)) }));
      add(`${key}-short-${n}`, used({ [key]: box(palette, data(() => 0, size - 40)) }));
      add(`${key}-no-data-${n}`, used({ [key]: box(palette) }));
      if (n < 1 << bits) {
        for (const at of [0, size - 1]) add(`${key}-past-palette-${n}-${at}`, used({ [key]: box(palette, data((i) => (i === at ? n : 0))) }));
      }
    }
  }
  add(`${key}-empty-palette`, chunk([section(0, { block_states: stone, [key]: "{palette:[]}" })]));
  add(`${key}-empty-palette-with-data`, chunk([section(0, { block_states: stone, [key]: "{palette:[],data:[L;1L]}" })]));
  add(`${key}-no-palette`, chunk([section(0, { block_states: stone, [key]: "{data:[L;1L]}" })]));
  add(`${key}-unknown`, chunk([section(0, { block_states: stone, [key]: box(["minecraft:nope"]) })]));
  add(`${key}-unknown-one-of-two`, chunk([section(0, { block_states: stone, [key]: box(["minecraft:nope", "minecraft:desert"], longs(pack(fill(size, (i) => i & 1), 1))) })]));
  add(`${key}-not-compound`, chunk([section(0, { block_states: stone, [key]: "5" })]));
  add(`${key}-palette-not-list`, chunk([section(0, { block_states: stone, [key]: "{palette:3}" })]));
  add(`${key}-data-not-list`, chunk([section(0, { block_states: stone, [key]: `{palette:[${names(biomes.slice(0, 2))}],data:"x"}` })]));
  add(`${key}-data-ints`, chunk([section(0, { block_states: stone, [key]: `{palette:[${names(biomes.slice(0, 2))}],data:[I;5]}` })]));
}
const noise = box(biomes.slice(3, 6), longs(pack(fill(64, (i) => i % 3), 2)));
add("noise-one-section-of-three", chunk([section(-4, { block_states: stone }), section(5, { noise_biomes: noise }), section(19, { block_states: stone })], "terrain"));
add("noise-with-light-below-world", chunk([section(-5, { BlockLight: light }), section(0, { noise_biomes: noise }), section(20, { SkyLight: light })], "terrain"));
add("noise-outside-world", chunk([section(-5, { noise_biomes: noise }), section(20, { noise_biomes: noise }), section(0, { block_states: stone })], "terrain"));
add("noise-same-section-twice", chunk([section(0, { noise_biomes: noise }), section(0, { noise_biomes: plains })], "terrain"));
add("noise-nether-height", chunk([section(0, { noise_biomes: noise }), section(15, {})], "terrain"), 0, 16);
add("noise-full-chunk", chunk([section(0, { noise_biomes: noise })]));

// Sections with nothing in them, twice the same Y, and Y as other numbers.
add("section-empty-outside", chunk([section(-5, {}), section(20, {}), section(100, {}), section(-128, {})]));
add("section-empty-inside", chunk([section(3, {})]));
add("section-no-y", chunk([`{block_states:${stone}}`]));
add("section-y-int", chunk([`{block_states:${stone},Y:3}`, `{block_states:${stone},Y:300}`, `{block_states:${stone},Y:2.7d}`]));
add("section-y-text", chunk([`{block_states:${stone},Y:"3"}`]));
add("section-same-y-twice", chunk([section(1, { block_states: stone }), section(1, { block_states: box(["minecraft:dirt"]) })]));
add("section-unknown-key", chunk([section(1, { block_states: stone, custom: "{a:1b}" })]));
add("section-outside-with-blocks", chunk([section(-5, { block_states: stone, biomes: plains, SkyLight: light }), section(20, { block_states: stone })]));
add("section-list-of-numbers", chunk(["1", "2"]));
add("section-light-list", chunk([section(0, { BlockLight: "[1b,2b]", SkyLight: "[I;1]" })]));
for (const n of [0, 2047, 2049]) add(`section-light-${n}`, chunk([section(0, { BlockLight: `[B;${fill(n, () => "1b").join(",")}]` })]));

// Numbers and lists of other kinds where the chunk's own fields go.
for (const [name, v] of Object.entries({ byte: "1b", zero: "0", int: "256", float: "0.4f", double: "1.0d", text: '"true"', list: "[1b]" })) {
  add(`light-on-${name}`, chunk([], "full", `,isLightOn:${v}`));
}
add("heightmaps-odd", chunk([], "full", ",Heightmaps:{MOTION_BLOCKING:[L;1L,2L],WORLD_SURFACE:[I;1],OCEAN_FLOOR:[L;],WORLD_SURFACE_WG:[1L,2L],other:[L;5L]}"));
add("heightmaps-not-compound", chunk([], "full", ",Heightmaps:[L;1L]"));
for (const s of ["empty", "terrain", "features", "light", "spawn", "full"]) {
  add(`entities-at-${s}`, chunk([], s, ',entities:[{id:"minecraft:pig",Pos:[1.0d,2.0d,3.0d]},{id:"minecraft:cow"}],block_entities:[{id:"minecraft:chest",x:48,y:3,z:-100}]'));
}

// Run them through the shared recorder, on a reference tree that holds only these cases.
rmSync(work, { recursive: true, force: true });
mkdirSync(`${work}/ref/cases/chunk_nbt`, { recursive: true });
mkdirSync(`${work}/ref/expected/26.4.1`, { recursive: true });
symlinkSync(`${REF}/oracle`, `${work}/ref/oracle`);
writeFileSync(`${work}/ref/cases/chunk_nbt/current.json`, JSON.stringify({ probe: "chunk_nbt", probe_version: 1, cases }));
writeFileSync(`${work}/ref/expected/26.4.1/chunk_nbt.json`, '{"hashes":{}}');
const run = spawnSync("node", [recorder, "chunk_nbt", "--out", `${work}/out`], { stdio: "inherit", env: { ...process.env, CALCITE_REF: `${work}/ref` } });
if (run.status !== 0) process.exit(run.status ?? 1);
renameSync(`${work}/out/chunk_nbt.jsonl`, `${goldens}/chunk_nbt_current.jsonl`);
