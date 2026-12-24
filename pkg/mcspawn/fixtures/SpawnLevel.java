package mcspawnfixtures;

import mcentityfixtures.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.attribute.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.*;
import net.minecraft.world.level.levelgen.structure.*;

/** mcentity's level for recordings, with a biome, light and a difficulty of the case's choosing. */
public class SpawnLevel extends RigLevel {
    public int biome, sky, moon;
    public long worldSeed;
    public float slimes;
    public boolean nether, small, inside;
    public DifficultyInstance local;
    /** For natural spawning: which of `NaturalRig.named` is everywhere (from 1), the last chunk where entities tick, the world's spawn. */
    public int structure, border;
    public BlockPos spawn = BlockPos.ZERO;
    public boolean hasSpawn;
    public float chance;
    public net.minecraft.world.level.biome.MobSpawnSettings spawns;
    /** For the special spawners: nothing is loaded beyond the landscape and no structure is at 0, 0, 0; the siege's hour; the beds. */
    public boolean edges, hour;
    public List<BlockPos> beds;
    public Set<BlockPos> used;
    private EnvironmentAttributeSystem mine;
    private Structures structures;

    protected SpawnLevel() {}
    public static SpawnLevel create() throws Exception { return make0(); }

    private static SpawnLevel make0() throws Exception { RigLevel.KIND = SpawnLevel.class; return (SpawnLevel) RigLevel.create(); }
    public void fresh(long seed) { clear(seed); mine = null; biome = 0; sky = 15; moon = 0; slimes = 0; nether = small = inside = false; structure = 0; edges = hour = false; beds = null; spawns = null; local = new DifficultyInstance(Difficulty.NORMAL, 0, 0, 0.0f); }

    @Override public Holder<Biome> getBiome(BlockPos pos) { return registryAccess().lookupOrThrow(Registries.BIOME).get(biome).get(); }
    @Override public int getBrightness(LightLayer layer, BlockPos p) { return layer == LightLayer.SKY ? sky : blockLight; }
    @Override public int getRawBrightness(BlockPos p, int less) { return Math.max(blockLight, sky - less); }
    @Override public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) { return local; }
    @Override public long getSeed() { return worldSeed; }
    @Override public DimensionType dimensionType() { return registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(nether ? BuiltinDimensionTypes.NETHER : BuiltinDimensionTypes.OVERWORLD).value(); }
    @Override public EnvironmentAttributeSystem environmentAttributes() {
        if (mine == null) mine = EnvironmentAttributeSystem.builder().addConstantLayer(EnvironmentAttributes.MOON_PHASE, x -> MoonPhase.values()[moon]).addConstantLayer(EnvironmentAttributes.SURFACE_SLIME_SPAWN_CHANCE, x -> slimes)
            .addConstantLayer(EnvironmentAttributes.NATURAL_MOB_SPAWNS, x -> spawns != null ? spawns : (spawns = getBiome(BlockPos.ZERO).value().getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, x)))
            .addConstantLayer(EnvironmentAttributes.CREATURE_WORLD_GEN_SPAWN_PROBABILITY, x -> chance).build();
        return mine;
    }
    @Override public StructureManager structureManager() { if (structures == null) structures = (Structures) Reach.allocate(Structures.class); structures.level = this; return structures; }

    @Override public Iterable<Entity> getAllEntities() { return new ArrayList<>(entities); }
    @Override public boolean canSpawnEntitiesInChunk(ChunkPos pos) { return pos.x() <= border; }
    @Override public net.minecraft.world.level.storage.LevelData.RespawnData getRespawnData() {
        return new net.minecraft.world.level.storage.LevelData.RespawnData(GlobalPos.of(hasSpawn ? Level.OVERWORLD : Level.END, spawn), 0.0f, 0.0f);
    }

    @Override public boolean hasChunk(int x, int z) { return edges ? x >= -3 && x <= 3 && z >= -3 && z <= 3 : super.hasChunk(x, z); }
    @Override public net.minecraft.world.entity.ai.village.poi.PoiManager getPoiManager() {
        if (beds == null) return super.getPoiManager();
        Beds b = (Beds) Reach.allocate(Beds.class);
        b.level = this;
        return b;
    }
    public static class Beds extends net.minecraft.world.entity.ai.village.poi.PoiManager {
        SpawnLevel level;
        private Beds() { super(null, null, null, false, null, null); }
        @Override public java.util.stream.Stream<net.minecraft.world.entity.ai.village.poi.PoiRecord> getInRange(java.util.function.Predicate<Holder<net.minecraft.world.entity.ai.village.poi.PoiType>> kind, BlockPos center, int r, Occupancy who) {
            var home = net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME;
            if (!kind.test(home) || who != Occupancy.IS_OCCUPIED) throw new IllegalStateException("asks for other points");
            return level.beds.stream().filter(p -> level.used.contains(p) && p.distSqr(center) <= r * r).map(p -> new net.minecraft.world.entity.ai.village.poi.PoiRecord(p, home, () -> {}));
        }
    }
    private net.minecraft.world.clock.ServerClockManager clocks;
    /** Vanilla's own clocks with their time markers, at the hour of the siege or an hour before. */
    @Override public net.minecraft.world.clock.ServerClockManager clockManager() {
        Class<?> c = net.minecraft.world.clock.ServerClockManager.class;
        try {
            if (clocks == null) {
                clocks = net.minecraft.world.clock.ServerClockManager.TYPE.constructor().get();
                @SuppressWarnings("unchecked") var all = (Map<Object, Object>) Reach.get(c, "clocks", clocks);
                registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).listElements().forEach(k -> all.put(k, new net.minecraft.world.clock.ServerClockManager.ServerClockInstance()));
                var add = c.getDeclaredMethod("registerTimeMarker", net.minecraft.resources.ResourceKey.class, net.minecraft.world.clock.ClockTimeMarker.class);
                add.setAccessible(true);
                registryAccess().lookupOrThrow(Registries.TIMELINE).listElements().forEach(t -> t.value().registerTimeMarkers((key, marker) -> {
                    try { add.invoke(clocks, key, marker); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
                }));
            }
            Reach.put(net.minecraft.world.clock.ServerClockManager.ServerClockInstance.class, "totalTicks", clocks.getInstance(dimensionType().defaultClock().get()), hour ? 18000L + 24000L * 7 : 17000L);
            return clocks;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    public static class Structures extends StructureManager {
        SpawnLevel level;
        private Structures() { super(null, null, null); }
        @Override public net.minecraft.core.RegistryAccess registryAccess() { return level.registryAccess(); }
        @Override public StructureStart getStructureWithPieceAt(BlockPos pos, HolderSet<Structure> which) { return level.inside && which.size() > 0 && !(level.edges && pos.equals(BlockPos.ZERO)) ? (StructureStart) Reach.allocate(StructureStart.class) : null; }
        @Override public StructureStart getStructureWithPieceAt(BlockPos pos, net.minecraft.tags.TagKey<Structure> which) { return getStructureWithPieceAt(pos, level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(which)); }
        @Override public StructureStart getStructureAt(BlockPos pos, Structure s) { return level.structure != 0 && NaturalRig.named.get(level.structure - 1) == s ? (StructureStart) Reach.allocate(StructureStart.class) : null; }
        @Override public Map<Structure, it.unimi.dsi.fastutil.longs.LongSet> getAllStructuresAt(BlockPos pos) { return level.structure == 0 ? Map.of() : Map.of(NaturalRig.named.get(level.structure - 1), new it.unimi.dsi.fastutil.longs.LongOpenHashSet()); }
        // Pieces and boxes hold the blocks with x from 0 on.
        @Override public void fillStartsForStructure(Structure s, it.unimi.dsi.fastutil.longs.LongSet refs, java.util.function.Consumer<StructureStart> use) {
            StructureStart start = (StructureStart) Reach.allocate(StructureStart.class);
            Reach.put(StructureStart.class, "cachedBoundingBox", start, new BoundingBox(0, -64, -100, 100, 320, 100));
            use.accept(start);
        }
        @Override public boolean structureHasPieceAt(BlockPos pos, StructureStart start) { return pos.getX() >= 0; }
    }

    /** Somebody who stands there, without a connection. */
    public void person(double x, double y, double z, boolean creative) throws Exception {
        ServerPlayer p = new ServerPlayer(getServer(), this, new GameProfile(new UUID(1, 1), "p"), ClientInformation.createDefault());
        p.snapTo(x, y, z, 0.0f, 0.0f);
        p.getAbilities().instabuild = creative;
        Reach.put(ServerPlayerGameMode.class, "gameModeForPlayer", p.gameMode, creative ? GameType.CREATIVE : GameType.SURVIVAL);
        addFreshEntity(p);
    }
}
