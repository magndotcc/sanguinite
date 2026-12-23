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
    private EnvironmentAttributeSystem mine;
    private Structures structures;

    protected SpawnLevel() {}
    public static SpawnLevel create() throws Exception { return make0(); }

    private static SpawnLevel make0() throws Exception { RigLevel.KIND = SpawnLevel.class; return (SpawnLevel) RigLevel.create(); }
    public void fresh(long seed) { clear(seed); mine = null; biome = 0; sky = 15; moon = 0; slimes = 0; nether = small = inside = false; structure = 0; spawns = null; local = new DifficultyInstance(Difficulty.NORMAL, 0, 0, 0.0f); }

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

    public static class Structures extends StructureManager {
        SpawnLevel level;
        private Structures() { super(null, null, null); }
        @Override public net.minecraft.core.RegistryAccess registryAccess() { return level.registryAccess(); }
        @Override public StructureStart getStructureWithPieceAt(BlockPos pos, HolderSet<Structure> which) { return level.inside && which.size() > 0 ? (StructureStart) Reach.allocate(StructureStart.class) : null; }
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
