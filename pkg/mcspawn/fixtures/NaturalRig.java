package mcspawnfixtures;

import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Consumer;
import it.unimi.dsi.fastutil.longs.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.util.random.*;
import net.minecraft.util.valueproviders.*;
import net.minecraft.world.*;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.structure.*;

/** Records `NaturalSpawner` in small landscapes: around players tick by tick, and in new chunks. */
final class NaturalRig {
    static final int SIDE = 112, LOW = -48;
    static SpawnLevel level;
    static final List<Map<Long, LevelChunk>> lands = new ArrayList<>();
    static final List<Structure> named = new ArrayList<>();

    /** The chunk map as far as spawning asks it. */
    static class Map2 extends ChunkMap {
        private Map2() { super(null, null, null, null, null, null, null, null, null, null, 0, false); }
        @Override protected ChunkGenerator generator() { return (ChunkGenerator) Reach.allocate(NoiseBasedChunkGenerator.class); }
        @Override public List<ServerPlayer> getPlayersCloseForSpawning(ChunkPos pos) {
            try {
                Method m = ChunkMap.class.getDeclaredMethod("playerIsCloseEnoughForSpawning", ServerPlayer.class, ChunkPos.class);
                m.setAccessible(true);
                List<ServerPlayer> out = new ArrayList<>();
                for (ServerPlayer p : NaturalRig.level.playerList) if ((boolean) m.invoke(this, p, pos)) out.add(p);
                return out;
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
    }

    static BlockState block(String n) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(n)).defaultBlockState(); }

    static void land(PrintWriter out, Random r, String[] tops, String fluid, String[] floors) {
        level.source.chunks = new HashMap<>();
        BlockState[] top = new BlockState[8];
        for (int i = 0; i < 8; i++) top[i] = block(tops[i % tops.length]);
        BlockState wet = block(fluid), a = block(floors[0]), b = block(floors[1]), stone = block("stone");
        StringBuilder line = new StringBuilder("T " + Block.getId(wet) + " " + Block.getId(a) + " " + Block.getId(b));
        for (BlockState s : top) line.append(' ').append(Block.getId(s));
        StringBuilder h = new StringBuilder(), t = new StringBuilder(), c = new StringBuilder();
        double p = r.nextDouble() * 9, q = r.nextDouble() * 9;
        for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
            int high = 61 + (int) Math.round(5 * Math.sin(x / 9.0 + p) * Math.cos(z / 11.0 + q) + r.nextDouble());
            int kind = r.nextInt(10) == 0 ? r.nextInt(8) : (x / 9 + z / 7) % 8, cave = (x / 13 + z / 17) % 4;
            h.append((char) ('A' + high - 50)); t.append(kind); c.append(cave);
            BlockState[] col = new BlockState[1];
            for (int y = -60; y < 40; y++) {
                BlockState s = y % 4 == 0 && cave != 0 ? (cave == 1 ? a : b) : cave == 3 ? wet : null;
                if (s != null) level.put(x + LOW, y, z + LOW, s);
            }
            for (int y = 40; y < high; y++) level.put(x + LOW, y, z + LOW, stone);
            level.put(x + LOW, high, z + LOW, top[kind]);
            for (int y = high + 1; y < 63; y++) level.put(x + LOW, y, z + LOW, wet);
        }
        for (LevelChunk chunk : level.source.chunks.values()) Heightmap.primeHeightmaps(chunk, EnumSet.allOf(Heightmap.Types.class));
        out.println(line.append(' ').append(h).append(' ').append(t).append(' ').append(c));
        lands.add(level.source.chunks);
    }

    /** Mobs whose numbers only a data pack has drawn so: every kind of `IntProvider`. */
    static List<MobSpawnSettings> oddOnes(PrintWriter out) throws Exception {
        String[][] mobs = {{"zombie", "skeleton", "creeper", "spider", "magma_cube"}, {"cow", "sheep", "pig", "chicken", "strider"}, {"bat"}, {"squid", "dolphin"}, {"cod", "salmon"}};
        List<MobSpawnSettings> all = new ArrayList<>();
        int k = 0;
        for (int i = 0; i < 6; i++) {
            var b = new MobSpawnSettings.Builder();
            for (String[] few : mobs) for (String name : few) {
                String kind = LightDraws.KINDS[k++ * 7 % LightDraws.KINDS.length];
                IntProvider n = IntProviders.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, net.minecraft.nbt.TagParser.create(net.minecraft.nbt.NbtOps.INSTANCE).parseFully(kind)).getOrThrow();
                EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(name));
                b.addSpawn(t, 1 + k % 4, n);
                out.println("S " + i + " " + t.getCategory().ordinal() + " " + BuiltInRegistries.ENTITY_TYPE.getId(t) + " " + (1 + k % 4) + " " + kind);
            }
            all.add(b.build());
        }
        return all;
    }

    static void record(PrintWriter out) throws Exception { record(out, false); }

    /** `odd`: with the mobs of `oddOnes` instead of the biomes' and the structures'. */
    static void record(PrintWriter out, boolean odd) throws Exception {
        level = SpawnRig.level;
        Random r = new Random(odd ? 80 : 79);
        Reach.put(ServerChunkCache.class, "chunkMap", level.source, Reach.allocate(Map2.class));
        level.fresh(1);
        String[] green = {"grass_block", "grass_block", "sand", "grass_block", "snow_block", "mycelium", "oak_leaves", "stone"};
        String[] cold = {"snow_block", "grass_block", "ice", "stone", "podzol", "coarse_dirt", "grass_block", "gravel"};
        String[] hot = {"netherrack", "crimson_nylium", "soul_sand", "nether_wart_block", "nether_bricks", "warped_nylium", "basalt", "magma_block"};
        land(out, r, green, "water", new String[] {"stone", "clay"});
        land(out, r, cold, "water", new String[] {"deepslate", "stone"});
        land(out, r, hot, "lava", new String[] {"nether_bricks", "soul_sand"});
        var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        for (String s : new String[] {"fortress", "swamp_hut", "pillager_outpost", "monument", "trial_chambers"}) {
            Structure v = structures.getValue(Identifier.withDefaultNamespace(s));
            named.add(v);
            StringBuilder line = new StringBuilder("O " + (named.size()));
            for (MobCategory c : MobCategory.values()) {
                var o = v.spawnOverrides().get(c);
                if (o == null) continue;
                line.append(" | ").append(c.ordinal());
                for (var m : o.spawns().unwrap()) {
                    var n = m.value().count();
                    boolean drawn = !(n instanceof ConstantInt);
                    line.append(' ').append(BuiltInRegistries.ENTITY_TYPE.getId(m.value().type())).append(' ').append(m.weight()).append(' ').append(n.minInclusive()).append(' ').append(n.maxInclusive()).append(' ').append(SpawnRig.bit(drawn));
                }
            }
            out.println(line);
        }
        List<Integer> nether = new ArrayList<>(), over = new ArrayList<>();
        for (int i = 0; i < SpawnRig.biomes.size(); i++) {
            String n = SpawnRig.biomes.getKey(SpawnRig.biomes.byId(i)).getPath();
            if (Set.of("nether_wastes", "soul_sand_valley", "crimson_forest", "warped_forest", "basalt_deltas").contains(n)) nether.add(i); else over.add(i);
        }
        List<MobSpawnSettings> strange = odd ? oddOnes(out) : List.of();
        int n = 0;
        for (int k = 0; k < (odd ? 400 : 1100); k++) {
            boolean fresh = k >= (odd ? 250 : 800);
            int land = r.nextInt(3);
            long seed = r.nextLong();
            level.source.chunks = new HashMap<>();
            level.fresh(seed);
            level.source.chunks = lands.get(land);
            level.nether = land == 2;
            level.biome = land == 2 && r.nextInt(6) != 0 ? nether.get(r.nextInt(5)) : over.get(r.nextInt(over.size()));
            level.sky = level.nether ? 0 : fresh ? 15 : r.nextInt(3) == 0 ? 15 : r.nextInt(3) == 0 ? r.nextInt(16) : 0;
            level.blockLight = r.nextInt(5) == 0 ? r.nextInt(16) : 0;
            level.dark = fresh ? 0 : r.nextInt(12);
            level.moon = r.nextInt(8);
            level.slimes = r.nextInt(5) / 4.0f;
            level.worldSeed = r.nextInt(100000);
            level.structure = !fresh && r.nextInt(4) == 0 ? 1 + r.nextInt(5) : level.nether && r.nextInt(2) == 0 ? 1 : 0;
            if (odd) level.structure = 0;
            level.inside = level.structure != 0;
            level.border = LOW / 16 + 3 + r.nextInt(4);
            level.difficulty = Difficulty.byId(1 + r.nextInt(3));
            level.local = new DifficultyInstance(level.difficulty, r.nextInt(2000000), r.nextInt(4000000), DimensionType.MOON_BRIGHTNESS_PER_PHASE[level.moon]);
            level.spawn = new BlockPos(r.nextInt(60) - 20, 50 + r.nextInt(20), r.nextInt(60) - 20);
            level.hasSpawn = r.nextInt(3) != 0;
            System.setProperty("rig.halloween", "false");
            StringBuilder line = new StringBuilder((fresh ? "G " : "N ") + land + " " + seed + " " + level.biome + " " + level.sky + " " + level.blockLight + " " + level.dark + " " + level.moon + " " + SpawnRig.f(level.slimes) + " " + level.worldSeed + " " + level.structure
                + " " + level.border + " " + level.difficulty.getId() + " " + SpawnRig.f(level.local.getSpecialMultiplier()) + " " + (level.hasSpawn ? level.spawn.getX() + " " + level.spawn.getY() + " " + level.spawn.getZ() : "none 0 0"));
            level.spawns = odd ? strange.get(k % strange.size()) : null;
            if (odd) out.println("U " + k % strange.size());
            if (fresh) {
                int cx = r.nextInt(3) - 1, cz = r.nextInt(3) - 1;
                float chance = SpawnRig.biomes.byId(level.biome).getAttributes().applyModifier(EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY, EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY.defaultValue());
                // Often enough to be worth a case.
                level.chance = r.nextInt(3) == 0 ? chance : 0.5f + r.nextFloat() * 0.3f;
                out.println(line + " " + cx + " " + cz + " " + SpawnRig.f(level.chance));
                WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(5));
                random.setDecorationSeed(level.worldSeed, cx * 16, cz * 16);
                NaturalSpawner.spawnMobsForChunkGeneration(level, new BlockPos(cx * 16, 319, cz * 16), new ChunkPos(cx, cz), random);
                out.println("L " + Long.toHexString(SpawnRig.seed(level.getRandom())));
            } else {
                int chunks = r.nextInt(3) == 0 ? r.nextInt(60) : 200 + r.nextInt(300), rounds = 1 + r.nextInt(12);
                boolean enemies = r.nextInt(6) != 0, lasting = r.nextInt(2) == 0;
                line.append(' ').append(chunks).append(' ').append(rounds).append(' ').append(SpawnRig.bit(enemies)).append(' ').append(SpawnRig.bit(lasting));
                int players = 1 + r.nextInt(3), mobs = r.nextInt(3) == 0 ? r.nextInt(80) : r.nextInt(6);
                line.append(" P ").append(players);
                for (int p = 0; p < players; p++) {
                    double x = r.nextInt(5) == 0 ? 400 : r.nextInt(100) - 40 + 0.5, z = r.nextInt(5) == 0 ? 180 : r.nextInt(100) - 40 + 0.25;
                    int y = r.nextInt(3) == 0 ? 160 : 40 + r.nextInt(40);
                    boolean watches = r.nextInt(5) == 0;
                    level.person(x, y, z, false);
                    if (watches) Reach.put(ServerPlayerGameMode.class, "gameModeForPlayer", level.playerList.get(p).gameMode, GameType.SPECTATOR);
                    line.append(' ').append(SpawnRig.d(x)).append(' ').append(y).append(' ').append(SpawnRig.d(z)).append(' ').append(SpawnRig.bit(watches));
                }
                line.append(" M ").append(mobs);
                // A crowd of few kinds, so that caps and charges are met.
                String[] crowd = land == 2 ? new String[] {"skeleton", "ghast", "enderman", "strider", "zombified_piglin"} : new String[] {"zombie", "cow", "squid", "bat", "cod", "glow_squid", "axolotl", "wolf"};
                String most = crowd[r.nextInt(crowd.length)];
                for (int m = 0; m < mobs; m++) {
                    EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(r.nextInt(3) == 0 ? crowd[r.nextInt(crowd.length)] : most));
                    int x = r.nextInt(130) - 60, y = 40 + r.nextInt(40), z = r.nextInt(130) - 60;
                    Mob mob = (Mob) t.create(level, EntitySpawnReason.NATURAL);
                    mob.setPos(x + 0.5, y, z + 0.5);
                    boolean stays = r.nextInt(5) == 0;
                    if (stays) mob.setPersistenceRequired();
                    level.addFreshEntity(mob);
                    line.append(' ').append(BuiltInRegistries.ENTITY_TYPE.getId(t)).append(' ').append(x).append(' ').append(y).append(' ').append(z).append(' ').append(SpawnRig.bit(stays));
                }
                out.println(line);
                var near = new LocalMobCapCalculator((ChunkMap) Reach.get(ServerChunkCache.class, "chunkMap", level.source));
                NaturalSpawner.ChunkGetter getter = (key, use) -> { LevelChunk c = level.source.chunks.get(key); if (c != null) use.accept(c); };
                var state = NaturalSpawner.createState(chunks, level, getter, near);
                for (int q = 0; q < rounds; q++) {
                    // As a tick does: what may spawn is chosen once, and then each chunk has its try.
                    var kinds = NaturalSpawner.getFilteredSpawningCategories(state, enemies, lasting);
                    for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) NaturalSpawner.spawnForChunk(level, level.source.chunks.get(ChunkPos.pack(cx, cz)), state, kinds);
                }
                StringBuilder s = new StringBuilder("L " + Long.toHexString(SpawnRig.seed(level.getRandom())));
                for (MobCategory c : MobCategory.values()) s.append(' ').append(state.getMobCategoryCounts().getInt(c));
                out.println(s);
            }
            for (Entity e : level.entities) if (e instanceof Mob) out.println(SpawnRig.show(e));
            n++;
        }
        level.source.chunks = new HashMap<>();
        out.println("END " + n);
    }
}
