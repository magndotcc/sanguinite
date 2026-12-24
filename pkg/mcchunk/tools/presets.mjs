// Records chunks of flat, debug and other worlds from vanilla's own classes, for presets_tests.blood:
//   node pkg/mcchunk/tools/presets.mjs [--only TEXT]
// writes ~/.cache/bmc-ref/fixtures/mcchunk/presets.bin.
//
// Calcite's vanilla adapter (MIT) can decorate a chunk with vanilla's classes, but only those of noise settings.
// This changes a copy of it, outside the repo, to take any dimension's JSON, and runs it with tools/goldens/record.mjs.
// No server is started. The output comes from Mojang's code: keep it out of the repo.
import { execFileSync } from 'node:child_process';
import { cpSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../../..');
const ref = process.env.CALCITE_REF ?? '/tmp/calcite-ref/src';
const oracle = process.env.MC_ORACLE ?? '/tmp/mc-oracle';
const data = join(process.env.MC_DATA ?? '/tmp/mc-ref-26/generated', 'data/minecraft');
const work = join(homedir(), '.cache/bmc-ws/presets');
const out = join(homedir(), '.cache/bmc-ref/fixtures/mcchunk');
const only = process.argv.includes('--only') ? process.argv[process.argv.indexOf('--only') + 1] : '';
const json = (path) => JSON.parse(readFileSync(join(data, path), 'utf8'));

// --- the adapter, changed ---
const at = 'oracle/vanilla-adapter/src/calcite/rig/vanilla';
rmSync(work, { recursive: true, force: true });
mkdirSync(join(work, 'oracle/probe-classes'), { recursive: true });
mkdirSync(join(work, 'src'), { recursive: true });
cpSync(join(oracle, 'probe-classes'), join(work, 'oracle/probe-classes'), { recursive: true });
const cp = readFileSync(join(oracle, 'classpath.txt'), 'utf8').trim();
writeFileSync(join(work, 'oracle/classpath.txt'), cp);
const change = (file, pairs) => {
  let s = readFileSync(join(ref, at, file), 'utf8');
  for (const [a, b] of pairs) {
    if (!s.includes(a)) throw new Error(`${file} has no: ${a}`);
    s = s.replaceAll(a, b);
  }
  writeFileSync(join(work, 'src', file), s);
};
change('StructuresProbe.java', [
  ['            NoiseBasedChunkGenerator generator,\n            ChunkGeneratorStructureState structures,\n            FeaturesProbe.Templates', '            net.minecraft.world.level.chunk.ChunkGenerator generator,\n            ChunkGeneratorStructureState structures,\n            FeaturesProbe.Templates'],
  ['references(RegistryAccess.Frozen access, NoiseBasedChunkGenerator generator', 'references(RegistryAccess.Frozen access, net.minecraft.world.level.chunk.ChunkGenerator generator'],
]);
change('FeaturesProbe.java', [
  ['NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(source, settings);',
    `ChunkGenerator generator = ChunkGenerator.CODEC.parse(ops, Args.field(input, "generator")).getOrThrow();
        source = generator.getBiomeSource();
        // Flat worlds take their filled layers out when their features are first asked for.
        generator.validate();`],
  ['RandomState state = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), seed, settings.value());', 'RandomState state = RandomState.createForGenerator(access.lookupOrThrow(Registries.NOISE), seed, generator, heights);'],
  ['fake.type = dimensionType(access, id);', 'fake.type = DimensionType.CODEC.parse(ops, Args.field(input, "type")).getOrThrow().value();'],
  ['terrain(generator, settings.value(), state,', 'terrain(generator, generator instanceof NoiseBasedChunkGenerator n ? n.generatorSettings().value() : null, state,'],
  ['            NoiseBasedChunkGenerator generator,\n            NoiseGeneratorSettings settings,', '            ChunkGenerator generator,\n            NoiseGeneratorSettings settings,'],
  ['MaterialRule rule = settings.materialRule().value();', 'MaterialRule rule = settings == null ? null : settings.materialRule().value();'],
  ['                NoiseSettings noise = settings.noiseSettings()', '                if (settings == null) generator.buildTerrain(chunk, Blender.empty(), state, null, null, null).join();\n                NoiseSettings noise = settings == null ? new NoiseSettings(0, 0) : settings.noiseSettings()'],
  ['TerrainProbe.noiseChunk(generator, settings', 'TerrainProbe.noiseChunk((NoiseBasedChunkGenerator) generator, settings'],
  // Of a block entity and an entity only that it's there: mcfeat and mcstruct compare what they hold.
  ['            NbtIo.writeAnyTag(entities.get(pos), out);\n', ''],
  ['            NbtIo.writeAnyTag(masked, out);\n', ''],
]);
change('TerrainProbe.java', [
  // What a section holds: a chunk answers plain air for every block of a section that has only air.
  ['chunk.getBlockState(pos.set(x, y, z))', 'chunk.getSection(chunk.getSectionIndex(y)).getBlockState(x, y & 15, z)'],
]);
const java = join(root, 'tools/java');
execFileSync(java, ['-Xmx1g', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-nowarn', '-proc:none', '-cp', `${work}/oracle/probe-classes:${cp}`, '-d', `${work}/oracle/probe-classes`, `${work}/src/StructuresProbe.java`, `${work}/src/TerrainProbe.java`, `${work}/src/FeaturesProbe.java`], { stdio: 'inherit' });

// --- the cases ---
/** Chunks with a start of a structure, by world. */
const STARTS = {
  'flat': [[-14, 7], [-13, 6], [-95, 73]], 'flat classic': [[-20, 49]], 'flat overworld': [[-19, 5], [-18, 76], [3, 86], [15, 46]],
  'flat desert': [[-20, 77], [-19, -5], [-18, 84]], 'flat snowy kingdom': [[-16, -9], [-11, 56]], 'flat tunnels': [[-14, 36]],
  'flat water world': [[-20, 40], [-18, 53], [-15, 10]], 'flat of everything': [[-20, 25], [-16, -13], [-14, 81], [15, 54]],
};
const overworld = 'minecraft:overworld';
const flat = (settings) => ({ type: overworld, generator: { type: 'minecraft:flat', settings } });
const flatPreset = (name) => flat(json(`worldgen/flat_level_generator_preset/${name}.json`).settings);
const preset = (name, dimension) => json(`worldgen/world_preset/${name}.json`).dimensions[dimension];
const caves = json('worldgen/noise_settings/caves.json');
const type = json('dimension_type/overworld.json');
// [name, seed, dimension, chunks]
let cases = [
  ['flat', '20261223', preset('flat', overworld), CHUNKS('flat')],
  ['flat classic', '1', flatPreset('classic_flat'), CHUNKS('flat classic')],
  ['flat overworld', '-77', flatPreset('overworld'), CHUNKS('flat overworld')],
  ['flat desert', '5', flatPreset('desert'), CHUNKS('flat desert')],
  ['flat snowy kingdom', '6', flatPreset('snowy_kingdom'), CHUNKS('flat snowy kingdom')],
  ['flat void', '7', flatPreset('the_void'), [[0, 0], [-1, 0], [5, 9]]],
  ['flat tunnels', '8', flatPreset('tunnelers_dream'), CHUNKS('flat tunnels')],
  ['flat water world', '9', flatPreset('water_world'), CHUNKS('flat water world')],
  // Every set of structures, by leaving the list out; lakes without features; layers a feature fills, one above another.
  ['flat of everything', '10', flat({ biome: 'minecraft:forest', lakes: true, features: false, layers: [{ block: 'minecraft:stone', height: 40 }, { block: 'minecraft:short_grass', height: 1 }, { block: 'minecraft:air', height: 3 }, { block: 'minecraft:cave_air', height: 1 }, { block: 'minecraft:dirt', height: 2 }, { block: 'minecraft:snow', height: 1 }] }), CHUNKS('flat of everything')],
  ['debug', '11', preset('debug_all_block_states', overworld), [[0, 0], [1, 3], [12, 5], [-1, -1], [24, 24], [-16, 19]]],
  ['large biomes', '12', preset('large_biomes', overworld), [[3, 4], [0, 59], [14, 51]]],
  ['amplified', '13', preset('amplified', overworld), [[3, 4], [-19, 8], [-18, 70]]],
  ['single biome', '14', preset('single_biome_surface', overworld), [[0, 0], [-19, 97], [-17, 13]]],
  // A data pack's: everything written where it's used, with a level that isn't its generator's.
  ['written out', '15', {
    type: { ...type, min_y: -32, height: 224, logical_height: 224, has_skylight: false },
    generator: { type: 'minecraft:noise', settings: { ...caves, sea_level: 20 }, biome_source: { type: 'minecraft:checkerboard', scale: 1, biomes: ['minecraft:lush_caves', 'minecraft:dripstone_caves', 'minecraft:swamp', 'minecraft:deep_dark'] } },
  }, [[0, 0], [7, -8], [0, 38], [6, 22], [18, 46], [91, 40]]],
];
function CHUNKS(name) {
  // Around starts of structures, and two other places.
  return [[0, 0], [100, -100], ...(STARTS[name] ?? [])];
}
cases = cases.filter((c) => c[0].includes(only));

const box = (dimension) => {
  const t = typeof dimension.type === 'string' ? json(`dimension_type/${dimension.type.slice(10)}.json`) : dimension.type;
  return [t.min_y, t.height];
};
mkdirSync(join(work, 'ref/cases/features'), { recursive: true });
mkdirSync(join(work, 'ref/expected/26.4.1'), { recursive: true });
mkdirSync(join(work, 'ref/oracle/vanilla-adapter'), { recursive: true });
cpSync(join(ref, 'oracle/vanilla-adapter/log4j2.xml'), join(work, 'ref/oracle/vanilla-adapter/log4j2.xml'));
writeFileSync(join(work, 'ref/expected/26.4.1/features.json'), '{"hashes":{}}');
writeFileSync(join(work, 'ref/cases/features/presets.json'), JSON.stringify({ cases: cases.map(([id, seed, dimension, chunks]) => ({ id, input: { seed, settings: overworld, level: box(dimension), source: { type: 'minecraft:fixed', biome: 'minecraft:plains' }, type: dimension.type, generator: dimension.generator, ops: chunks.map(([x, z]) => ['structured', x, z]) } })) }));
execFileSync('node', [join(root, 'tools/goldens/record.mjs'), 'features', '--out', join(work, 'out')], { stdio: 'inherit', env: { ...process.env, CALCITE_REF: join(work, 'ref'), MC_ORACLE: join(work, 'oracle'), JAVA25: java } });

// --- the fixture: for each case its name, seed and JSON, its chunks, and vanilla's bytes ---
const parts = [];
const u32 = (v) => { const b = Buffer.alloc(4); b.writeInt32BE(v); parts.push(b); };
const bytes = (b) => { u32(b.length); parts.push(b); };
const lines = readFileSync(join(work, 'out/features.jsonl'), 'utf8').trim().split('\n').map((l) => JSON.parse(l));
if (lines.length !== cases.length) throw new Error(`${lines.length} of ${cases.length} cases came back`);
u32(cases.length);
for (const [i, [id, seed, dimension, chunks]] of cases.entries()) {
  if (lines[i].id !== id || !lines[i].out.length) throw new Error(`${id}: ${JSON.stringify(lines[i].output)}`);
  for (const text of [id, seed, JSON.stringify(dimension)]) bytes(Buffer.from(text));
  u32(chunks.length);
  for (const [x, z] of chunks) { u32(x); u32(z); }
  bytes(Buffer.from(lines[i].out[0], 'hex'));
}
mkdirSync(out, { recursive: true });
const all = Buffer.concat(parts);
writeFileSync(join(out, 'presets.bin'), all);
console.log(`presets.bin: ${cases.length} worlds, ${cases.reduce((n, c) => n + c[3].length, 0)} chunks decorated, ${all.length} bytes`);
