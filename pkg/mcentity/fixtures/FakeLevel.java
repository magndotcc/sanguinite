package mcentityfixtures;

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

    protected FakeLevel() { super(null, null, null, null, null, null, null, false); }

    public static FakeLevel make() throws Exception { return make(FakeLevel.class); }
    public static <T extends FakeLevel> T make(Class<T> type) throws Exception {
        T level = (T) allocate2(type);
        try {
            java.lang.reflect.Field f = FakeLevel.class.getDeclaredField("source");
            f.setAccessible(true);
            f.set(level, FakeChunkSource.make(level));
            java.lang.reflect.Field b = FakeLevel.class.getDeclaredField("border");
            b.setAccessible(true);
            b.set(level, new WorldBorder());
            level.entities = new ArrayList<>();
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
    public void reset() {
        source.chunks.clear();
        entities.clear();
        for (int x = -4; x <= 3; x++) for (int z = -4; z <= 3; z++) source.makeChunk(x, z);
    }
    /** Puts a state straight into the chunk section, so no block update runs. */
    public void put(int x, int y, int z, BlockState state) {
        LevelChunk c = source.makeChunk(x >> 4, z >> 4);
        c.getSection(c.getSectionIndex(y)).setBlockState(x & 15, y & 15, z & 15, state, false);
    }
    @Override public boolean setBlock(BlockPos pos, BlockState state, int flags, int limit) { return false; }
    @Override public int getHeight() { return 384; }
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
    @Override public void playSeededSound(Entity except, double x, double y, double z, net.minecraft.core.Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) { hear(sound.value(), source, volume, pitch, x, y, z); }
    @Override public void playSeededSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, long seed) { hear(sound, source, volume, pitch, x, y, z); }
    @Override public void playSeededSound(Entity except, Entity from, net.minecraft.core.Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) { hear(sound.value(), source, volume, pitch, from.getX(), from.getY(), from.getZ()); }
    /** What is played, while somebody listens. */
    public record Heard(SoundEvent sound, SoundSource source, float volume, float pitch, double x, double y, double z) {}
    public static java.util.List<Heard> heard;
    static void hear(SoundEvent sound, SoundSource source, float volume, float pitch, double x, double y, double z) {
        if (heard != null) heard.add(new Heard(sound, source, volume, pitch, x, y, z));
        if (noted != null) noted.add("n " + net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getId(sound) + " " + source.ordinal() + " " + Integer.toHexString(Float.floatToIntBits(volume)) + " " + Integer.toHexString(Float.floatToIntBits(pitch)) + " " + Long.toHexString(Double.doubleToLongBits(x)) + " " + Long.toHexString(Double.doubleToLongBits(y)) + " " + Long.toHexString(Double.doubleToLongBits(z)));
    }
    @Override public void explode(Entity source, net.minecraft.world.damagesource.DamageSource damageSource, net.minecraft.world.level.ExplosionDamageCalculator calculator, double x, double y, double z, float radius, boolean fire, Level.ExplosionInteraction interaction) {}
    @Override public void setRespawnData(LevelData.RespawnData respawnData) {}
    @Override public LevelData.RespawnData getRespawnData() { return RESPAWN; }
    public static final LevelData.RespawnData RESPAWN = respawn();
    static LevelData.RespawnData respawn() {
        LevelData.RespawnData r = (LevelData.RespawnData) allocate2(LevelData.RespawnData.class);
        return r;
    }
    @Override public Entity getEntity(int id) { return null; }
    @Override public Collection<EnderDragonPart> dragonParts() { return List.of(); }
    @Override public TickRateManager tickRateManager() { return null; }
    @Override public MapItemSavedData getMapData(MapId id) { return null; }
    @Override public void destroyBlockProgress(int id, BlockPos blockPos, int progress) {}
    @Override public net.minecraft.server.ServerScoreboard getScoreboard() { return SCOREBOARD; }
    public static final net.minecraft.server.ServerScoreboard SCOREBOARD = (net.minecraft.server.ServerScoreboard) allocate2(Board.class);
    /** Teams without the packets and the file. */
    public static class Board extends net.minecraft.server.ServerScoreboard {
        private Board() { super(null); }
        @Override protected void setDirty() {}
        @Override public void removePlayerFromTeam(String name, net.minecraft.world.scores.PlayerTeam team) { ((java.util.Map<?, ?>) RigLevel.get(Scoreboard.class, "teamsByPlayer", this)).remove(name); }
        @SuppressWarnings("unchecked")
        @Override public boolean addPlayerToTeam(String name, net.minecraft.world.scores.PlayerTeam team) {
            ((java.util.Map<String, net.minecraft.world.scores.PlayerTeam>) RigLevel.get(Scoreboard.class, "teamsByPlayer", this)).put(name, team);
            return true;
        }
    }
    static {
        try {
            java.lang.reflect.Field f = net.minecraft.world.scores.Scoreboard.class.getDeclaredField("teamsByPlayer");
            f.setAccessible(true);
            f.set(SCOREBOARD, new it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap<>());
            java.lang.reflect.Field g = net.minecraft.world.scores.Scoreboard.class.getDeclaredField("playerScores");
            g.setAccessible(true);
            g.set(SCOREBOARD, new java.util.HashMap<>());
            java.lang.reflect.Field h = net.minecraft.world.scores.Scoreboard.class.getDeclaredField("objectivesByCriteria");
            h.setAccessible(true);
            h.set(SCOREBOARD, new it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap<>());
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
    @Override public void gameEvent(net.minecraft.core.Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {
        if (noted != null) noted.add("g " + net.minecraft.core.registries.BuiltInRegistries.GAME_EVENT.getId(event.value()) + " " + (context.sourceEntity() == null ? 0 : context.sourceEntity().getId()) + " " + Long.toHexString(Double.doubleToLongBits(pos.x)) + " " + Long.toHexString(Double.doubleToLongBits(pos.y)) + " " + Long.toHexString(Double.doubleToLongBits(pos.z)));
    }
    /** Sounds and game events as lines, in their order, while somebody listens. */
    public static java.util.List<String> noted;
    @Override public void playSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch) { hear(sound, source, volume, pitch, x, y, z); }
    @Override public void playSound(Entity except, double x, double y, double z, net.minecraft.core.Holder<SoundEvent> sound, SoundSource source, float volume, float pitch) { hear(sound.value(), source, volume, pitch, x, y, z); }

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
            java.lang.reflect.Field tickets = ServerChunkCache.class.getDeclaredField("ticketStorage");
            tickets.setAccessible(true);
            tickets.set(s, new net.minecraft.world.level.TicketStorage());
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
        /** Past the loaded chunks: empty ones, made when asked for and not counted as loaded. */
        private Map<Long, LevelChunk> strays;
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus targetStatus, boolean loadOrGenerate) {
            LevelChunk c = chunks.get(ChunkPos.pack(x, z));
            if (c != null || !loadOrGenerate) return c;
            if (strays == null) strays = new HashMap<>();
            return strays.computeIfAbsent(ChunkPos.pack(x, z), k -> new LevelChunk(getLevel(), new ChunkPos(x, z)));
        }
        @Override public boolean hasChunk(int x, int z) { return chunks.containsKey(ChunkPos.pack(x, z)); }
        @Override public LevelChunk getChunkNow(int x, int z) { return chunks.get(ChunkPos.pack(x, z)); }
        @Override public void sendToTrackingPlayersAndSelf(Entity e, Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener> p) {}
        @Override public void sendToTrackingPlayers(Entity e, Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener> p) {}
        @Override public void tick(BooleanSupplier haveTime, boolean tickChunks) {}
        @Override public String gatherStats() { return ""; }
        @Override public int getLoadedChunksCount() { return chunks.size(); }
        @Override public net.minecraft.server.level.ThreadedLevelLightEngine getLightEngine() { return null; }
        @Override public Level getLevel() { return ourLevel; }
    }
}
