package mcentityfixtures;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.village.poi.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.portal.PortalForcer;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;

/** One of three dimensions without a server behind them, which writes down all that travelling does to it. */
public class TravelLevel extends RigLevel {
    static final TravelLevel[] ALL = new TravelLevel[3];
    static final StringBuilder LOG = new StringBuilder();
    /** What the replay is told beforehand: seats, places beside vehicles, seeds. */
    static final StringBuilder HELP = new StringBuilder();
    static final Map<UUID, Integer> LABELS = new HashMap<>();
    static int ids, drawn;
    static long draws;
    static LevelData.RespawnData spawn;
    static GameType mode;
    static int spawnHeight;
    static ChunkPos origin;

    int index;
    PortalForcer forcer;
    Pois pois;
    Set<Long> gone;
    Map<BlockPos, BlockEntity> tiles;

    protected TravelLevel() {}

    // ---------------------------------------------------------------- What the agent calls

    private static final StackWalker WALK = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    public static RandomSource source() {
        String who = WALK.walk(s -> s.skip(2).findFirst().map(f -> f.getClassName()).orElse(""));
        if (who.equals("net.minecraft.world.entity.Entity")) return new LegacyRandomSource(Seeds.next++);
        if (who.endsWith("PlayerSpawnFinder") || who.endsWith("SpreadPlayersCommand")) {
            long seed = ++draws * 7919;
            HELP.append("draw ").append(seed).append('\n');
            return new LegacyRandomSource(seed);
        }
        return new LegacyRandomSource(77L);
    }
    public static void gotOff(Entity e, double x, double y, double z) { if (!e.isRemoved()) HELP.append("off ").append(label(e)).append(' ').append(d3(x, y, z)).append('\n'); }
    public static void seated(Entity e) { HELP.append("seat ").append(label(e)).append(' ').append(d3(e.getX(), e.getY(), e.getZ())).append(' ').append(Rig.f(e.getYRot())).append(' ').append(Rig.f(e.getXRot())).append('\n'); }
    public static void ridersSeated(Entity e) { e.getIndirectPassengers().forEach(TravelLevel::seated); }

    static void log(String s) { LOG.append(s).append('\n'); }
    static String d3(double x, double y, double z) { return Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z); }
    static String d3(Vec3 v) { return d3(v.x, v.y, v.z); }
    static String p3(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    static int label(Entity e) { return e == null ? 0 : LABELS.getOrDefault(e.getUUID(), 0); }
    static int label(int id) { for (TravelLevel l : ALL) for (Entity e : l.entities) if (e.getId() == id) return label(e); return 0; }
    static int dim(ResourceKey<Level> k) { return k == Level.OVERWORLD ? 0 : k == Level.NETHER ? 1 : 2; }
    static int dim(Level l) { return ((TravelLevel) l).index; }
    static String move(PositionMoveRotation m) { return d3(m.position()) + " " + d3(m.deltaMovement()) + " " + Rig.f(m.yRot()) + " " + Rig.f(m.xRot()); }
    static String data(LevelData.RespawnData d) { return dim(d.dimension()) + " " + p3(d.pos()) + " " + Rig.f(d.yaw()) + " " + Rig.f(d.pitch()); }
    static String border(WorldBorder b) {
        return Rig.d(b.getCenterX()) + " " + Rig.d(b.getCenterZ()) + " " + Rig.d(b.getSize()) + " " + Rig.d(b.getLerpTarget()) + " " + b.getLerpTime() + " " + b.getWarningBlocks() + " " + b.getWarningTime();
    }

    // ---------------------------------------------------------------- Making them

    static final ResourceKey<?>[] KEYS = {Level.OVERWORLD, Level.NETHER, Level.END};

    @SuppressWarnings("unchecked")
    static void createAll() throws Exception {
        TravelServer s = null;
        for (int i = 0; i < 3; i++) {
            RigLevel from = RigLevel.create();
            TravelLevel to = (TravelLevel) allocate2(TravelLevel.class);
            UseLevelCopy.copy(RigLevel.class, from, to);
            to.index = i;
            to.gone = new HashSet<>();
            to.tiles = new HashMap<>();
            Chunks source = (Chunks) allocate2(Chunks.class);
            UseLevelCopy.copy(FakeChunkSource.class, get(FakeLevel.class, "source", from), source);
            source.ourLevel = to;
            put(ServerChunkCache.class, "level", source, to);
            ChunkMap nobody = (ChunkMap) allocate2(ChunkMap.class);
            put(ChunkMap.class, "entityMap", nobody, new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>());
            put(ServerChunkCache.class, "chunkMap", source, nobody);
            put(FakeLevel.class, "source", to, source);
            var type = to.access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(i == 0 ? BuiltinDimensionTypes.OVERWORLD : i == 1 ? BuiltinDimensionTypes.NETHER : BuiltinDimensionTypes.END);
            to.dimType = type.value();
            put(Level.class, "dimensionTypeRegistration", to, type);
            put(Level.class, "dimension", to, KEYS[i]);
            put(ServerLevel.class, "entityTickList", to, new net.minecraft.world.level.entity.EntityTickList() { @Override public boolean contains(Entity e) { return to.entities.contains(e); } });
            to.forcer = new PortalForcer(to);
            to.pois = (Pois) allocate2(Pois.class);
            to.pois.at = new ArrayList<>();
            to.env = null;
            if (s == null) {
                s = (TravelServer) allocate2(TravelServer.class);
                put(MinecraftServer.class, "debugSubscribers", s, get(MinecraftServer.class, "debugSubscribers", FakeLevel.SERVER));
                put(MinecraftServer.class, "random", s, new LegacyRandomSource(0));
                put(MinecraftServer.class, "worldData", s, TravelServer.worldData());
                put(MinecraftServer.class, "levels", s, new LinkedHashMap<>());
                s.list = (TravelServer.Players) allocate2(TravelServer.Players.class);
                put(net.minecraft.server.players.PlayerList.class, "server", s.list, s);
                put(net.minecraft.server.players.PlayerList.class, "players", s.list, new ArrayList<>());
                put(net.minecraft.server.players.PlayerList.class, "playersByUUID", s.list, new HashMap<>());
                s.clocks = (net.minecraft.world.clock.ServerClockManager) allocate2(net.minecraft.world.clock.ServerClockManager.class);
                put(net.minecraft.world.clock.ServerClockManager.class, "clocks", s.clocks, new HashMap<>());
                put(net.minecraft.world.clock.ServerClockManager.class, "server", s.clocks, s);
                s.rate = (TravelServer.Rate) allocate2(TravelServer.Rate.class);
            }
            put(ServerLevel.class, "server", to, s);
            ((Map<ResourceKey<Level>, ServerLevel>) get(MinecraftServer.class, "levels", s)).put((ResourceKey<Level>) KEYS[i], to);
            ALL[i] = to;
        }
        FakeLevel.SERVER = s;
        Server.LEVEL = ALL[0];
    }

    static void clearAll(long seed) {
        LABELS.clear();
        LOG.setLength(0);
        HELP.setLength(0);
        ids = 1;
        draws = seed & 0xffffff;
        spawn = LevelData.RespawnData.of(Level.OVERWORLD, new BlockPos(0, 64, 0), 0, 0);
        mode = GameType.SURVIVAL;
        spawnHeight = 64;
        origin = new ChunkPos(0, 0);
        TravelServer.hardcore = false;
        for (TravelLevel l : ALL) {
            l.clear(seed);
            l.gone.clear();
            l.tiles.clear();
            l.pois.at.clear();
            l.border = new WorldBorder();
            l.border.setAbsoluteMaxSize(29999984);
            l.border.applyInitialSettings(0);
            l.rules = ALL[0].rules;
            l.env = null;
        }
        TravelServer s = (TravelServer) FakeLevel.SERVER;
        s.list.getPlayers().clear();
        s.respawns();
    }

    // ---------------------------------------------------------------- Blocks

    @Override public void reset() { source.chunks.clear(); entities.clear(); }
    @Override public void put(int x, int y, int z, BlockState state) {
        LevelChunk c = source.makeChunk(x >> 4, z >> 4);
        if (y < getMinY() || y > getMaxY()) return;
        c.getSection(c.getSectionIndex(y)).setBlockState(x & 15, y & 15, z & 15, state, false);
        ((Map<?, ?>) get(ChunkAccess.class, "heightmaps", c)).clear();
        BlockPos p = new BlockPos(x, y, z);
        if (state.is(Blocks.NETHER_PORTAL)) { if (!pois.at.contains(p)) pois.at.add(p); } else pois.at.remove(p);
        if (state.is(Blocks.END_GATEWAY)) {
            if (!tiles.containsKey(p)) { var t = new TheEndGatewayBlockEntity(p, state); t.setLevel(this); tiles.put(p, t); }
        } else tiles.remove(p);
    }
    @Override public boolean setBlock(BlockPos p, BlockState state, int flags, int limit) {
        if (p.getY() < getMinY() || p.getY() > getMaxY() || getBlockState(p) == state) return false;
        put(p.getX(), p.getY(), p.getZ(), state);
        log("set " + index + " " + p3(p) + " " + Block.getId(state) + " " + flags);
        return true;
    }
    @Override public boolean destroyBlock(BlockPos p, boolean drop, Entity by, int limit) {
        BlockState s = getBlockState(p);
        if (s.isAir()) return false;
        if (s.getBlock() instanceof net.minecraft.world.level.block.AbstractBedBlock) {
            // Its other half goes with it, as the neighbour update would have it.
            Direction f = s.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
            BlockPos o = p.relative(s.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD ? f.getOpposite() : f);
            put(o.getX(), o.getY(), o.getZ(), Blocks.AIR.defaultBlockState());
        }
        put(p.getX(), p.getY(), p.getZ(), getFluidState(p).createLegacyBlock());
        log("break " + index + " " + p3(p));
        return true;
    }
    @Override public BlockEntity getBlockEntity(BlockPos p) { return tiles.get(p); }
    @Override public void blockEntityChanged(BlockPos p) {}
    @Override public void updateNeighbourForOutputSignal(BlockPos p, Block b) {}
    @Override public void blockEvent(BlockPos p, Block b, int a, int c) { log("rest " + index + " " + p3(p)); }
    @Override public int getHeight() { return dimType.height(); }
    @Override public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types type, int x, int z) { return source.makeChunk(x >> 4, z >> 4).getHeight(type, x & 15, z & 15) + 1; }
    @Override public int getMinY() { return dimType.minY(); }
    @Override public int getSeaLevel() { return 63; }
    @Override public int getNextEntityId() { return ids++; }
    @Override public PortalForcer getPortalForcer() { return forcer; }
    @Override public PoiManager getPoiManager() { return pois; }
    @Override public LevelData.RespawnData getRespawnData() { return getServer().getRespawnData(); }
    @Override public void setRespawnData(LevelData.RespawnData d) { getServer().setRespawnData(d); }
    @Override public void resetEmptyTime() { log("wake " + index); }
    @Override public void updateSleepingPlayerList() {}
    @Override public EnvironmentAttributeSystem environmentAttributes() {
        if (env == null) env = EnvironmentAttributeSystem.builder().addConstantLayer(dimType.attributes()).build();
        return env;
    }
    /** `ServerLevel.noise` and the like never run. */
    @Override public float getRainLevel(float a) { return raining ? 0.75f : 0; }
    @Override public float getThunderLevel(float a) { return raining ? 0.25f : 0; }

    // ---------------------------------------------------------------- Entities

    @Override public boolean addFreshEntity(Entity e) {
        super.addFreshEntity(e);
        return true;
    }
    @Override public void addDuringTeleport(Entity e) { log("enter " + label(e) + " " + index); addFreshEntity(e); }
    @Override public void addRespawnedPlayer(ServerPlayer e) { addDuringTeleport(e); }
    @Override public Entity getEntityInAnyDimension(UUID id) { for (TravelLevel l : ALL) { Entity e = l.getEntity(id); if (e != null) return e; } return null; }
    @Override public List<ServerPlayer> players() { return playerList; }

    // ---------------------------------------------------------------- What is told

    @Override public void broadcastEntityEvent(Entity e, byte id) { if (id == 46) log("vanish " + label(e)); }
    @Override public void broadcastDamageEvent(Entity e, net.minecraft.world.damagesource.DamageSource s) {}
    @Override public void levelEvent(Entity source, int type, BlockPos p, int data) { if (type == 2017) log("trail " + index + " " + p3(p) + " " + data); }
    @Override public void playSeededSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
        String s = sound.value().location().getPath();
        if (s.contains("teleport")) log("sound " + index + " " + d3(x, y, z) + " " + s + " " + source.ordinal());
    }
    @Override public void playSeededSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, long seed) { playSeededSound(except, x, y, z, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source, volume, pitch, seed); }
    @Override public void playSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch) { playSeededSound(except, x, y, z, sound, source, volume, pitch, 0); }
    @Override public void playSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch) { playSeededSound(except, x, y, z, sound, source, volume, pitch, 0); }
    @Override public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {
        if (event.unwrapKey().get().identifier().getPath().equals("teleport")) log("jumped " + label(context.sourceEntity()) + " " + d3(pos));
    }
    @Override public <T extends ParticleOptions> int sendParticles(T p, double x, double y, double z, int n, double a, double b, double c, double s) { return 0; }

    static void sent(int to, Packet<?> p) {
        String a = "to " + to + " ";
        switch (p) {
            case ClientboundRespawnPacket r -> log(a + "respawn " + dim(r.commonPlayerSpawnInfo().dimension()) + " " + r.dataToKeep());
            case ClientboundChangeDifficultyPacket r -> log(a + "difficulty");
            case ClientboundPlayerPositionPacket r -> log(a + "position " + TravelLevel.move(r.change()) + " " + Relative.pack(r.relatives()));
            case ClientboundPlayerAbilitiesPacket r -> log(a + "abilities");
            case ClientboundInitializeBorderPacket r -> log(a + "border " + Rig.d(r.getNewCenterX()) + " " + Rig.d(r.getNewCenterZ()) + " " + Rig.d(r.getOldSize()) + " " + Rig.d(r.getNewSize()) + " " + r.getLerpTime() + " " + r.getWarningBlocks() + " " + r.getWarningTime());
            case ClientboundSetTimePacket r -> log(a + "clocks");
            case ClientboundSetDefaultSpawnPositionPacket r -> log(a + "spawn " + data(r.respawnData()));
            case ClientboundGameEventPacket r -> log(a + "event " + get(ClientboundGameEventPacket.Type.class, "id", r.getEvent()) + " " + Rig.f(r.getParam()));
            case ClientboundContainerSetContentPacket r -> log(a + "inventory");
            case ClientboundSetHeldSlotPacket r -> log(a + "slot");
            case ClientboundSetExperiencePacket r -> log(a + "experience");
            case ClientboundUpdateMobEffectPacket r -> log(a + "effect " + (r.shouldBlend() ? 1 : 0));
            case net.minecraft.network.protocol.common.ClientboundPostEffectsPacket r -> log(a + "posteffects");
            case ClientboundLevelEventPacket r -> { if (r.getType() == 1032) log(a + "portalsound"); }
            case ClientboundTeleportEntityPacket r -> log(a + "entity " + label(r.id()) + " " + TravelLevel.move(r.change()) + " " + Relative.pack(r.relatives()) + " " + (r.onGround() ? 1 : 0));
            case ClientboundSetCameraPacket r -> log(a + "camera");
            case ClientboundSoundPacket r -> log(a + "anchor " + (int) r.getX() + " " + (int) r.getY() + " " + (int) r.getZ());
            case ClientboundSetPassengersPacket r -> log(a + "passengers " + label(r.getVehicle()));
            case ClientboundContainerSetDataPacket r -> {}
            case ClientboundSetHealthPacket r -> {}
            case ClientboundSystemChatPacket r -> log(a + "chat");
            case ClientboundAnimatePacket r -> {}
            case ClientboundSetEntityMotionPacket r -> {}
            default -> log(a + "? " + p.getClass().getSimpleName());
        }
    }

    public static class Net extends net.minecraft.server.network.ServerGamePacketListenerImpl {
        private Net() { super(null, null, null, null); }
        @Override public void send(Packet<?> p) { sent(label(player), p); }
        @Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l) { send(p); }
        @Override public void resetPosition() { log("checks " + label(player)); }
        @Override public void resetFlyingTicks() { log("checks " + label(player)); }
        @Override public boolean isAcceptingMessages() { return true; }
        @Override public boolean hasClientLoaded() { return true; }
    }

    /** Portals as points of interest, in the order they came. */
    public static class Pois extends PoiManager {
        List<BlockPos> at;
        private Pois() { super(null, null, null, false, null, null); }
        @Override public void ensureLoadedAndValid(LevelReader reader, BlockPos center, int radius) {}
        @Override public Stream<PoiRecord> getInSquare(Predicate<Holder<PoiType>> what, BlockPos c, int radius, PoiManager.Occupancy use) {
            Holder<PoiType> type = BuiltInRegistries.POINT_OF_INTEREST_TYPE.getOrThrow(PoiTypeIds.NETHER_PORTAL);
            return at.stream().filter(p -> Math.abs(p.getX() - c.getX()) <= radius && Math.abs(p.getZ() - c.getZ()) <= radius).map(p -> new PoiRecord(p, type, () -> {}));
        }
    }

    public static class Chunks extends FakeChunkSource {
        private Chunks() { super(); }
        TravelLevel level() { return (TravelLevel) ourLevel; }
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) { return level().gone.contains(ChunkPos.pack(x, z)) && !load ? null : makeChunk(x, z); }
        @Override public boolean hasChunk(int x, int z) { return !level().gone.contains(ChunkPos.pack(x, z)); }
        @Override public LevelChunk getChunkNow(int x, int z) { return hasChunk(x, z) ? makeChunk(x, z) : null; }
        @Override public void addTicketWithRadius(TicketType type, ChunkPos p, int radius) {
            if (type == TicketType.PORTAL || type == TicketType.ENDER_PEARL) log("ticket " + (type == TicketType.PORTAL ? "portal" : "pearl") + " " + level().index + " " + p.x() + " " + p.z() + " " + radius);
        }
        @Override public CompletableFuture<?> addTicketAndLoadWithRadius(TicketType type, ChunkPos p, int radius) { return CompletableFuture.completedFuture(null); }
        @Override public void sendToTrackingPlayersFiltered(Entity e, Packet<? super ClientGamePacketListener> p, Predicate<ServerPlayer> who) {
            if (p instanceof ClientboundTeleportEntityPacket r) log("near " + label(e) + " " + TravelLevel.move(r.change()) + " " + Relative.pack(r.relatives()) + " " + (r.onGround() ? 1 : 0));
        }
        @Override public void move(ServerPlayer p) {}
        @Override public ChunkGenerator getGenerator() { return GEN; }
        @Override public net.minecraft.world.level.levelgen.RandomState randomState() { return null; }
    }
    static final Gen GEN = (Gen) allocate2(Gen.class);
    public static class Gen extends net.minecraft.world.level.levelgen.FlatLevelSource {
        private Gen() { super(null); }
        @Override public int getSpawnHeight(LevelHeightAccessor h) { return spawnHeight; }
        @Override public ChunkPos getOrigin(net.minecraft.world.level.levelgen.RandomState r) { return origin; }
    }

    static final class UseLevelCopy {
        static void copy(Class<?> of, Object from, Object to) throws Exception {
            for (Class<?> c = of; c != null; c = c.getSuperclass())
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    f.set(to, f.get(from));
                }
        }
    }
}
