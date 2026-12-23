package mcphysfixtures;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.item.crafting.RecipeAccess;

/** Minimal stand-in Level for vanilla movement, clip, explosion and path calls. */
public class FakeLevel extends ServerLevel {
        public FakeChunkSource source;
    public WorldBorder border;
    public RegistryAccess access;
    public PalettedContainerFactory containers;
    public DimensionType dimType;
    public List<Entity> entities;
    public int nextEntityId = 1;

    private FakeLevel() { super(null, null, null, null, null, null, null, false); }

    public static FakeLevel make() throws Exception {
        FakeLevel level = (FakeLevel) allocate2(FakeLevel.class);
        try {
            java.lang.reflect.Field f = FakeLevel.class.getDeclaredField("source");
            f.setAccessible(true);
            f.set(level, FakeChunkSource.make(level));
            java.lang.reflect.Field b = FakeLevel.class.getDeclaredField("border");
            b.setAccessible(true);
            b.set(level, new WorldBorder());
            level.entities = new ArrayList<>();
            level.radius = 4;
            java.lang.reflect.Field p = ServerLevel.class.getDeclaredField("players");
            p.setAccessible(true);
            p.set(level, new ArrayList<>());
        } catch (Exception ex) { throw new IllegalStateException(ex); }
        level.access = Support.worldAccess();
        level.containers = PalettedContainerFactory.create(level.access);
        SERVER = server();
        DEBUG = (net.minecraft.util.debug.LevelDebugSynchronizers) allocate2(net.minecraft.util.debug.LevelDebugSynchronizers.class);
        level.dimType = level.access.lookupOrThrow(Registries.DIMENSION_TYPE)
            .getOrThrow(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD).value();
        return level;
    }

    public static Object allocate(Class<?> type) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        java.lang.reflect.Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
        return allocate.invoke(theUnsafe.get(null), type);
    }

    /** Drops every chunk and entity, then makes empty loaded chunks around the origin. */
    public int radius;
    /** The chunk in the middle. */
    public int midX, midZ;
    public void reset() {
        source.chunks.clear();
        entities.clear();
        for (int x = -radius; x < radius; x++) for (int z = -radius; z < radius; z++) source.makeChunk(midX + x, midZ + z);
    }
    /** Puts a state straight into the chunk section, so no block update runs. */
    public void put(int x, int y, int z, BlockState state) {
        LevelChunk c = source.makeChunk(x >> 4, z >> 4);
        c.getSection(c.getSectionIndex(y)).setBlockState(x & 15, y & 15, z & 15, state, false);
    }
    /** While set, every block placed is written down and put there. */
    public List<Map.Entry<BlockPos, BlockState>> placed;
    /** While set, every block asked for is written down and answered with air, which explosions leave alone. */
    public List<BlockPos> asked;
    @Override public BlockState getBlockState(BlockPos pos) {
        if (asked == null) return super.getBlockState(pos);
        asked.add(pos.immutable());
        return Blocks.AIR.defaultBlockState();
    }
    @Override public boolean setBlock(BlockPos pos, BlockState state, int flags, int limit) {
        if (placed == null) return false;
        placed.add(Map.entry(pos.immutable(), state));
        put(pos.getX(), pos.getY(), pos.getZ(), state);
        return true;
    }
    /** `ServerLevel.explode` itself. */
    public void real(Entity source, net.minecraft.world.level.ExplosionDamageCalculator c, Vec3 at, float radius, Level.ExplosionInteraction cause) {
        super.explode(source, damageSources().generic(), c, at.x, at.y, at.z, radius, false, cause, null, null, net.minecraft.util.random.WeightedList.of(), null);
    }
    /** The calculator of the last explosion asked for. */
    public net.minecraft.world.level.ExplosionDamageCalculator calculator;
    /** `Level.random` and `getRandom`. */
    public void seed(long seed) throws Exception {
        java.lang.reflect.Field f = Level.class.getDeclaredField("random");
        f.setAccessible(true);
        random = net.minecraft.util.RandomSource.create(seed);
        f.set(this, random);
    }
    @Override public boolean mayInteract(Entity by, BlockPos pos) { return false; }
    @Override public void updateNeighbourForOutputSignal(BlockPos pos, Block block) {}
    @Override public void updateNeighborsAt(BlockPos pos, Block block) {}
    @Override public void updateNeighborsAt(BlockPos pos, Block block, net.minecraft.world.level.redstone.Orientation o) {}
    private net.minecraft.server.waypoints.ServerWaypointManager way;
    @Override public net.minecraft.server.waypoints.ServerWaypointManager getWaypointManager() {
        if (way == null) way = new net.minecraft.server.waypoints.ServerWaypointManager();
        return way;
    }
    public long gameTime;
    private net.minecraft.world.ticks.LevelTicks<Block> ticks;
    @Override public net.minecraft.world.ticks.LevelTicks<Block> getBlockTicks() {
        if (ticks == null) ticks = new net.minecraft.world.ticks.LevelTicks<>(c -> true) {
            @Override public boolean hasScheduledTick(BlockPos pos, Block type) { return false; }
        };
        return ticks;
    }
    private net.minecraft.world.level.gamerules.GameRules rules;
    @Override public net.minecraft.world.level.gamerules.GameRules getGameRules() {
        if (rules == null) rules = new net.minecraft.world.level.gamerules.GameRules(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
        return rules;
    }
    private net.minecraft.util.RandomSource random;
    @Override public net.minecraft.util.RandomSource getRandom() {
        if (random == null) random = net.minecraft.util.RandomSource.create(1);
        return random;
    }
    @Override public void scheduleTick(BlockPos pos, Block type, int delay) {}
    @Override public void scheduleTick(BlockPos pos, net.minecraft.world.level.material.Fluid type, int delay) {}
    @Override public boolean destroyBlock(BlockPos pos, boolean drop, Entity by, int limit) { return false; }
    @Override public boolean removeBlock(BlockPos pos, boolean moved) { return false; }
    @Override public void broadcastEntityEvent(Entity e, byte id) {}
    @Override public void levelEvent(Entity source, int type, BlockPos pos, int data) {}
    @Override public <T extends net.minecraft.core.particles.ParticleOptions> int sendParticles(T p, double x, double y, double z, int n, double dx, double dy, double dz, double speed) { return 0; }
    private net.minecraft.world.damagesource.DamageSources sources;
    @Override public net.minecraft.world.damagesource.DamageSources damageSources() {
        if (sources == null) sources = new net.minecraft.world.damagesource.DamageSources(access);
        return sources;
    }
    @Override public long getGameTime() { return gameTime; }
    @Override public int getHeight() { return 384; }
    @Override public net.minecraft.world.flag.FeatureFlagSet enabledFeatures() { return net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS; }
    @Override public int getSeaLevel() { return 63; }
    @Override public int getMinY() { return -64; }
    @Override public DimensionType dimensionType() { return dimType; }
    @Override public RegistryAccess registryAccess() { return access; }
    @Override public WorldBorder getWorldBorder() { return border; }
    @Override public ServerChunkCache getChunkSource() { return source; }
    @Override public PalettedContainerFactory palettedContainerFactory() { return containers; }
    @Override public int getNextEntityId() { return nextEntityId++; }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public List<Entity> getEntities(Entity except, AABB bb, Predicate<? super Entity> selector) {
        List<Entity> out = new ArrayList<>();
        for (Entity e : entities) if (e != except && bb.intersects(e.getBoundingBox()) && selector.test(e)) out.add(e);
        return out;
    }
    @Override public <T extends Entity> List<T> getEntities(net.minecraft.world.level.entity.EntityTypeTest<Entity, T> type, AABB bb, Predicate<? super T> selector) {
        List<T> out = new ArrayList<>();
        for (Entity e : entities) if (bb.intersects(e.getBoundingBox()) && type.tryCast(e) instanceof T t && selector.test(t)) out.add(t);
        return out;
    }
    @Override public boolean isClientSide() { return false; }
    @Override public MinecraftServer getServer() { return SERVER; }
    @Override public net.minecraft.util.debug.LevelDebugSynchronizers debugSynchronizers() { return DEBUG; }
    public static net.minecraft.util.debug.LevelDebugSynchronizers DEBUG;
    public static MinecraftServer SERVER;
    static MinecraftServer server() {
        MinecraftServer s = (MinecraftServer) allocate2(net.minecraft.server.dedicated.DedicatedServer.class);
        try {
            java.lang.reflect.Field u = MinecraftServer.class.getDeclaredField("debugSubscribers");
            u.setAccessible(true);
            Object subs = allocate2(net.minecraft.util.debug.ServerDebugSubscribers.class);
            java.lang.reflect.Field m = net.minecraft.util.debug.ServerDebugSubscribers.class.getDeclaredField("enabledSubscriptions");
            m.setAccessible(true);
            m.set(subs, new HashMap<>());
            u.set(s, subs);
        } catch (Exception e) { throw new IllegalStateException(e); }
        return s;
    }
    static Object allocate2(Class<?> t) {
        try { return allocate(t); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    @Override public void sendBlockUpdated(BlockPos pos, BlockState oldState, BlockState newState, int flags) {}
    @Override public void playSeededSound(Entity except, double x, double y, double z, net.minecraft.core.Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {}
    @Override public void playSeededSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, long seed) {}
    @Override public void explode(Entity source, net.minecraft.world.damagesource.DamageSource damageSource, net.minecraft.world.level.ExplosionDamageCalculator calculator, double x, double y, double z, float radius, boolean fire, Level.ExplosionInteraction interaction,
        net.minecraft.core.particles.ParticleOptions small, net.minecraft.core.particles.ParticleOptions large, net.minecraft.util.random.WeightedList<net.minecraft.core.particles.ExplosionParticleInfo> blocks, net.minecraft.core.Holder<SoundEvent> sound) { this.calculator = calculator; }
    @Override public void setRespawnData(LevelData.RespawnData respawnData) {}
    @Override public LevelData.RespawnData getRespawnData() { return RESPAWN; }
    public static final LevelData.RespawnData RESPAWN = respawn();
    static LevelData.RespawnData respawn() {
        LevelData.RespawnData r = new LevelData.RespawnData(net.minecraft.core.GlobalPos.of(Level.NETHER, BlockPos.ZERO), 0f, 0f);
        return r;
    }
    @Override public Entity getEntity(int id) { return null; }
    @Override public Collection<EnderDragonPart> dragonParts() { return List.of(); }
    @Override public TickRateManager tickRateManager() { return null; }
    @Override public MapItemSavedData getMapData(MapId id) { return null; }
    @Override public void destroyBlockProgress(int id, BlockPos blockPos, int progress) {}
    @Override public net.minecraft.server.ServerScoreboard getScoreboard() { return SCOREBOARD; }
    public static final net.minecraft.server.ServerScoreboard SCOREBOARD = (net.minecraft.server.ServerScoreboard) allocate2(net.minecraft.server.ServerScoreboard.class);
    static {
        try {
            java.lang.reflect.Field f = net.minecraft.world.scores.Scoreboard.class.getDeclaredField("teamsByPlayer");
            f.setAccessible(true);
            f.set(SCOREBOARD, new it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap<>());
            java.lang.reflect.Field g = net.minecraft.world.scores.Scoreboard.class.getDeclaredField("playerScores");
            g.setAccessible(true);
            g.set(SCOREBOARD, new java.util.HashMap<>());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    @Override public net.minecraft.world.item.crafting.RecipeManager recipeAccess() { return null; }
    @Override protected LevelEntityGetter<Entity> getEntities() { return null; }
    @Override public net.minecraft.world.clock.ServerClockManager clockManager() { return null; }
    @Override public EnvironmentAttributeSystem environmentAttributes() { return ENV; }
    public static EnvironmentAttributeSystem ENV = env();
    static EnvironmentAttributeSystem env() {
        try {
            return net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build();
        } catch (Throwable t) {
            return null;
        }
    }
    @Override public boolean isRainingAt(BlockPos pos) { return false; }
    @Override public void gameEvent(net.minecraft.core.Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}
    @Override public void playSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch) {}
    @Override public void playSound(Entity except, double x, double y, double z, net.minecraft.core.Holder<SoundEvent> sound, SoundSource source, float volume, float pitch) {}

    /** Chunk source exposing LevelChunks built for path finding. */
    public static class FakeChunkSource extends ServerChunkCache {
        public Map<Long, LevelChunk> chunks;
        public FakeLevel ourLevel;
        // Never run: made with `Unsafe.allocateInstance`.
        private FakeChunkSource() { super(null, null, null, null, null, null, 0, 0, false, null); }
        public static FakeChunkSource make(FakeLevel level) throws Exception {
            FakeChunkSource s = (FakeChunkSource) allocate2(FakeChunkSource.class);
            java.lang.reflect.Field f = ServerChunkCache.class.getDeclaredField("level");
            f.setAccessible(true);
            f.set(s, level);
            s.ourLevel = level;
            s.chunks = new HashMap<>();
            return s;
        }
        public LevelChunk makeChunk(int cx, int cz) {
            long key = ChunkPos.pack(cx, cz);
            LevelChunk c = chunks.get(key);
            if (c == null) {
                c = new LevelChunk(getLevel(), new ChunkPos(cx, cz));
                chunks.put(key, c);
            }
            return c;
        }
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus targetStatus, boolean loadOrGenerate) {
            return chunks.get(ChunkPos.pack(x, z));
        }
        @Override public LevelChunk getChunkNow(int x, int z) { return chunks.get(ChunkPos.pack(x, z)); }
        @Override public void sendToTrackingPlayers(Entity e, Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener> p) {}
        @Override public void sendToTrackingPlayersAndSelf(Entity e, Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener> p) {}
        @Override public boolean hasChunk(int x, int z) { return chunks.containsKey(ChunkPos.pack(x, z)); }
        @Override public void tick(BooleanSupplier haveTime, boolean tickChunks) {}
        @Override public String gatherStats() { return ""; }
        @Override public int getLoadedChunksCount() { return chunks.size(); }
        @Override public net.minecraft.server.level.ThreadedLevelLightEngine getLightEngine() { return null; }
        @Override public Level getLevel() { return ourLevel; }
    }
}
