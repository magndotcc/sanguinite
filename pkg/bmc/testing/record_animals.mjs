#!/usr/bin/env node
// Records the first animals vanilla puts into new chunks, whole, for the group `animals` of structures.mjs to compare with:
//   node pkg/bmc/testing/record_animals.mjs OUT [NAME ...]      one or two minutes for each NAME
// OUT is ~/.cache/bmc-ref/fixtures/bmc/animals; it never enters the repo. Each chunk and its eight neighbours are decorated, in four orders, then
// `spawnOriginalMobs` runs with a region of its own, as in `ChunkStatusTasks.generateSpawn`.
import fs from 'fs'
import os from 'os'
import path from 'path'
import { LEVELS, change, plain, probe } from './record_vanilla.mjs'
import { readNbt } from './world_files.mjs'

const SEED = '42'
// Chunks where structures.mjs' server made animals: each kind up to three times, striders (whose riders are rare) up to twelve times, and
// two chunks of the End, which has none. c and d have more of the herds that live among trees, where few chunks are steady, e has frogs.
const PLACES = {
  overworld_a: [[-103, -107], [-119, -36], [-120, -29], [-61, -70], [-62, -67], [-63, -66], [180, -19], [184, -20], [20, -24], [22, -17], [41, -60], [49, -44], [51, -43], [77, 77], [81, 80]],
  overworld_b: [[-124, -38], [16, -19], [17, -22], [17, -26], [185, -22], [19, -17], [24, -14], [24, -17], [24, -25], [295, 35], [299, 41], [41, -50], [43, -47], [44, -48], [47, -50], [5, -4]],
  overworld_c: [[26, -14], [-70, -61], [-67, -59], [56, -51], [82, 76], [88, 83], [-13, 14], [26, -23], [-68, -59], [76, 75], [82, 74], [-12, 10], [-2, 2]],
  overworld_d: [[37, -39], [-68, -62], [85, 75], [-8, 16], [-4, 6], [-1, 2]],
  overworld_e: [[303, 20], [574, -29], [577, -27], [578, -34], [580, -36], [-502, 103], [-500, 96], [-495, 106], [-262, -123], [-261, -122], [-259, -121], [-35, -394]],
  the_nether: [[-1, -1], [-1, -5], [-1, 2], [-3, 1], [-3, 7], [-4, 6], [-4, 8], [-5, 9], [-6, 4], [-8, -4], [-8, 8], [4, -1]],
  the_end: [[-46, -46], [0, 0]]
}
const out = path.resolve(process.argv[2]), names = process.argv.slice(3), work = path.join(os.homedir(), '.cache/bmc-ws/bmc-animals')
fs.mkdirSync(work, { recursive: true })
const run = probe(work, s => {
  s = change(s, "                for (int dz = -1; dz <= 1; dz++) {\n                    for (int dx = -1; dx <= 1; dx++) {\n                        write(", `                if (op == steps.get(steps.size() - 1)) {
                    // The middle of the nine, whichever came last.
                    int mx = 0, mz = 0; for (var o : steps) { mx += (int) o[1]; mz += (int) o[2]; } mx /= steps.size(); mz /= steps.size();
                    ProtoChunk mid = world.get(ChunkPos.pack(mx, mz)); int before = mid.getEntities().size();
                    Map<Long, ProtoChunk> near = StructuresProbe.startsAround(access, generator, structureState, templates, fake.key, heights, containers, new ChunkPos(mx, mz), 9);
                    // ChunkStatusTasks.generateSpawn makes a region of its own.
                    generator.spawnOriginalMobs(region(fake, world, state, seed, heights, containers, mx, mz, near));
                    CompoundTag all = new CompoundTag(); net.minecraft.nbt.ListTag es = new net.minecraft.nbt.ListTag();
                    // They are read back from the chunk as it becomes a whole one, ChunkStatusTasks.postLoadProtoChunk, which changes some of them.
                    net.minecraft.world.entity.EntityType.loadEntitiesRecursive(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, access, mid.getEntities()), fake, net.minecraft.world.entity.EntitySpawnReason.LOAD).forEach(e -> {
                        var one = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, access);
                        if (e.save(one)) es.add(one.buildResult());
                    });
                    if (es.size() != mid.getEntities().size()) throw new IllegalStateException("only " + es.size() + " of " + mid.getEntities().size() + " can be read back");
                    all.put("mobs", es); all.putInt("before", before);
                    // What decides about them: the biome over the chunk's corner, and how high the ground is.
                    all.putString("biome", mid.getBiome(mx * 16, mid.getMaxY(), mz * 16).getRegisteredName());
                    int[] high = new int[256]; for (int i = 0; i < 256; i++) high[i] = mid.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, i & 15, i >> 4);
                    all.putIntArray("high", high);
                    NbtIo.write(all, java.nio.file.Path.of(System.getProperty("dump"), mx + "." + mz + ".nbt"));
                }
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        write(`)
  s = change(s, "        // The level's data, as the region's: what a structure's mob asks as it's made.", `        @Override
        public net.minecraft.world.level.gamerules.GameRules getGameRules() {
            return RULES;
        }

        @Override
        public long getGameTime() {
            return 0L;
        }

        // What a world saves beside its chunks: new, whoever asks.
        @Override
        public net.minecraft.world.level.storage.SavedDataStorage getDataStorage() {
            try { return (Store) allocate(Store.class); } catch (Exception e) { throw new IllegalStateException(e); }
        }

        private static final class Store extends net.minecraft.world.level.storage.SavedDataStorage {
            private Store() { super(null, null, null); }
            @Override public <T extends net.minecraft.world.level.saveddata.SavedData> T computeIfAbsent(net.minecraft.world.level.saveddata.SavedDataType<T> type) { return type.constructor().get(); }
        }

        // The level's data, as the region's: what a structure's mob asks as it's made.`)
  s = change(s, "    private static final Data DATA = new Data();", `    private static final net.minecraft.world.level.gamerules.GameRules RULES = new net.minecraft.world.level.gamerules.GameRules(FeatureFlags.DEFAULT_FLAGS);
    private static final Data DATA = new Data();`)
  s = change(s, "    private static final class Data implements LevelData {", `    private static final class Data implements net.minecraft.world.level.storage.WritableLevelData {
        @Override
        public void setSpawn(LevelData.RespawnData data) {
        }
`)
  s = change(s, "            fake.source = (Source) allocate(Source.class);", `            Field levelData = net.minecraft.world.level.Level.class.getDeclaredField("levelData"); levelData.setAccessible(true); levelData.set(fake, DATA);
            fake.source = (Source) allocate(Source.class);`)
  return s
})
fs.mkdirSync(out, { recursive: true })
for (const [name, places] of Object.entries(PLACES)) {
  if (names.length && !names.includes(name)) continue
  const dim = name.replace(/_[a-e]$/, '')
  const nine = [-1, 0, 1].flatMap(dz => [-1, 0, 1].map(dx => [dx, dz])), around = nine.filter(([dx, dz]) => dx || dz)
  // Trees at a border stand as the chunk decorated first allows, and which one that is, is chance in vanilla.
  const orders = { last: [...around, [0, 0]], back: [...around.toReversed(), [0, 0]], first: [[0, 0], ...around], rows: nine }, all = {}
  for (const [order, steps] of Object.entries(orders)) {
    const dir = path.join(work, name, order); fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(path.join(dir, 'dump'), { recursive: true })
    fs.writeFileSync(path.join(dir, 'features.jsonl'), places.map(([x, z]) => JSON.stringify({ id: `structured-${x}.${z}`, input: { seed: SEED, ...LEVELS[dim], ops: steps.map(([dx, dz]) => ['structured', x + dx, z + dz]), shared: true } }) + '\n').join(''))
    run(dir)
    all[order] = places.map(([x, z]) => ({ x, z, ...plain(readNbt(fs.readFileSync(path.join(dir, 'dump', `${x}.${z}.nbt`)))) }))
  }
  const who = c => JSON.stringify([c.biome, c.high, c.mobs.map(e => [e.id, e.Pos])])
  // Only chunks whose ground and animals are the same in every order can be compared, so only those are written.
  const steady = places.map((_, i) => Object.values(all).every(l => who(l[i]) === who(all.last[i])))
  const chunks = all.last.filter((_, i) => steady[i]), count = chunks.reduce((n, c) => n + c.mobs.length, 0)
  fs.writeFileSync(path.join(out, name + '.json'), JSON.stringify({ name, dim, seed: SEED, count, chunks }))
  console.log(name, count, 'mobs in', chunks.length, 'chunks; not the same in every order:', places.filter((_, i) => !steady[i]).join(' ') || 'none')
}
