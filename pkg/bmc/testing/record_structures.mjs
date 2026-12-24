#!/usr/bin/env node
// Records what vanilla's own classes put into the structures that structures.mjs visits, for it to compare with:
//   BMC_FOUND=DIR node pkg/bmc/testing/structures.mjs villages temples deep small nether end   # where they are
//   node pkg/bmc/testing/record_structures.mjs DIR OUT [NAME ...]
// OUT is ~/.cache/bmc-ref/fixtures/bmc/structures; it never enters the repo. Calcite's `features` probe (MIT) makes the chunks, with the
// generator's features taken away. It takes a second or two for a chunk, up to 40 chunks of each structure, two at a time.
// With AGAIN=1 it only writes the files again from the chunks of the last time.
import fs from 'fs'
import os from 'os'
import path from 'path'
import { LEVELS, change, plain, probe } from './record_vanilla.mjs'
import { readNbt } from './world_files.mjs'

const [found, out, ...names] = process.argv.slice(2).map((a, i) => i < 2 ? path.resolve(a) : a)
const work = path.join(os.homedir(), '.cache/bmc-ws/bmc-structures')
const run = probe(work, s => {
  s = change(s, 'LevelHeightAccessor heights = LevelHeightAccessor.create(minY, height);\n        PalettedContainerFactory containers', `LevelHeightAccessor heights = LevelHeightAccessor.create(minY, height);
        try { Field per = ChunkGenerator.class.getDeclaredField("featuresPerStep"); per.setAccessible(true); per.set(generator, (java.util.function.Supplier<List<Object>>) List::of); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        PalettedContainerFactory containers`)
  s = change(s, '                for (int dz = -1; dz <= 1; dz++) {\n                    for (int dx = -1; dx <= 1; dx++) {\n                        write(', '                dump(center, access);\n                for (int dz = -1; dz <= 1; dz++) {\n                    for (int dx = -1; dx <= 1; dx++) {\n                        write(')
  s = change(s, '    private static void writeTick(', `    /** The middle chunk's block entities and entities, whole. */
    private static void dump(ProtoChunk chunk, RegistryAccess access) throws IOException {
        Map<BlockPos, CompoundTag> tiles = new HashMap<>(chunk.getBlockEntityNbts());
        for (Map.Entry<BlockPos, BlockEntity> e : chunk.getBlockEntities().entrySet()) tiles.put(e.getKey(), e.getValue().saveWithFullMetadata(access));
        // The stand-in for one nobody has asked for tells which block it is.
        for (Map.Entry<BlockPos, CompoundTag> e : tiles.entrySet()) if (e.getValue().getStringOr("id", "").equals("DUMMY")) { CompoundTag t = e.getValue().copy(); t.putString("block", BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(e.getKey()).getBlock()).toString()); e.setValue(t); }
        net.minecraft.nbt.ListTag ts = new net.minecraft.nbt.ListTag(), es = new net.minecraft.nbt.ListTag();
        ts.addAll(tiles.values()); es.addAll(chunk.getEntities());
        CompoundTag all = new CompoundTag(); all.put("tiles", ts); all.put("mobs", es);
        NbtIo.write(all, java.nio.file.Path.of(System.getProperty("dump"), chunk.getPos().x() + "." + chunk.getPos().z() + ".nbt"));
    }

    private static void writeTick(`)
  return s
})

const spread = (l, n) => l.length <= n ? l : Array.from({ length: n }, (_, i) => l[Math.floor(i * l.length / n)])
const list = fs.readdirSync(found).map(f => JSON.parse(fs.readFileSync(path.join(found, f), 'utf8'))).filter(f => !names.length || names.includes(f.name))
const picked = f => [...spread(f.chunks.filter(c => c.full), 36), ...spread(f.chunks.filter(c => !c.full), 4)]
for (const dim of Object.keys(LEVELS)) {
  const here = list.filter(f => f.dim === dim), dir = path.join(work, dim + (names.length ? '-' + names[0] : '')); if (!here.length) continue
  if (!process.env.AGAIN) fs.rmSync(dir, { recursive: true, force: true })
  fs.mkdirSync(path.join(dir, 'dump'), { recursive: true })
  const cases = new Map(here.flatMap(f => picked(f).map(c => [`${c.x}.${c.z}`, { id: `structured-${c.x}.${c.z}`, input: { seed: f.seed, ...LEVELS[dim], ops: [['structured', c.x, c.z]] } }])))
  fs.writeFileSync(path.join(dir, 'features.jsonl'), [...cases.values()].map(c => JSON.stringify(c) + '\n').join(''))
  if (!process.env.AGAIN) run(dir)
  fs.mkdirSync(out, { recursive: true })
  for (const f of here) {
    const chunks = picked(f).map(({ x, z }) => ({ x, z, ...plain(readNbt(fs.readFileSync(path.join(dir, 'dump', `${x}.${z}.nbt`)))) }))
    const count = { tiles: chunks.reduce((n, c) => n + c.tiles.length, 0), mobs: chunks.reduce((n, c) => n + c.mobs.length, 0) }
    fs.writeFileSync(path.join(out, f.name + '.json'), JSON.stringify({ name: f.name, dim, seed: f.seed, count, chunks }))
    console.log(f.name, chunks.length, 'chunks', count.tiles, 'block entities', count.mobs, 'entities')
  }
}
