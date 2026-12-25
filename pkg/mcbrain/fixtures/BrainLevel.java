package mcentityfixtures;

import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.ai.village.poi.*;
import net.minecraft.world.entity.raid.*;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ServerLevelData;

/** mcentity's rig level with what brains need beside it: points of interest, days, bells and raids. */
public class BrainLevel extends RigLevel {
    boolean zombify;
    PoiManager points;
    BrainRaids allRaids;
    Map<BlockPos, BlockEntity> tiles;
    List<Object[]> blockEvents;
    /** Whether the time of day moves on. */
    boolean clock;

    private BrainLevel() {}

    public static BrainLevel make() throws Exception {
        RigLevel base = RigLevel.create();
        MinecraftServer server = FakeLevel.SERVER;
        BrainLevel l = FakeLevel.make(BrainLevel.class);
        FakeLevel.SERVER = server;
        FakeLevel.DEBUG = (NoDebug) allocate2(NoDebug.class);
        for (Class<?> c : new Class<?>[]{Level.class, ServerLevel.class}) for (Field f : c.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
            f.setAccessible(true);
            if (f.get(l) == null && f.get(base) != null) f.set(l, f.get(base));
        }
        RigLevel.Server.LEVEL = l;
        put(MinecraftServer.class, "levels", server, new LinkedHashMap<>(Map.of(Level.OVERWORLD, l)));
        Object data = Proxy.newProxyInstance(BrainLevel.class.getClassLoader(), new Class<?>[]{ServerLevelData.class}, (p, m, a) -> switch (m.getName()) {
            case "getGameTime" -> l.gameTime;
            case "getDifficulty" -> l.difficulty;
            default -> m.getReturnType() == boolean.class ? (Object) false : m.getReturnType() == int.class ? (Object) 0 : m.getReturnType() == long.class ? (Object) 0L : null;
        });
        put(Level.class, "levelData", l, data);
        put(ServerLevel.class, "serverLevelData", l, data);
        l.allRaids = new BrainRaids();
        put(ServerLevel.class, "raids", l, l.allRaids);
        put(ServerLevel.class, "entityTickList", l, new net.minecraft.world.level.entity.EntityTickList() { @Override public boolean contains(net.minecraft.world.entity.Entity e) { return l.entities.contains(e); } });
        Object settings = allocate2(net.minecraft.world.level.levelgen.WorldGenSettings.class);
        put(net.minecraft.world.level.levelgen.WorldGenSettings.class, "options", settings, new net.minecraft.world.level.levelgen.WorldOptions(0L, true, false));
        put(MinecraftServer.class, "worldGenSettings", server, settings);
        // `Collections.shuffle` has a source of its own. A walk indoors shuffles the 27 blocks around: each time from one seed.
        Field shuffle = Collections.class.getDeclaredField("r");
        shuffle.setAccessible(true);
        shuffle.set(null, new Random(77) {
            int last;
            // So does the choice between four angles of a long jump.
            @Override public int nextInt(int n) { if (n == 27 || n == 4 && last != 5) setSeed(77); last = n; return super.nextInt(n); }
        });
        return l;
    }

    private Watched watched;
    @Override public net.minecraft.server.level.ServerChunkCache getChunkSource() {
        if (source == null) return null;
        if (watched == null || watched.all != source) {
            watched = (Watched) allocate2(Watched.class);
            watched.all = source;
            for (String name : new String[]{"level", "ticketStorage"}) put(net.minecraft.server.level.ServerChunkCache.class, name, watched, get(net.minecraft.server.level.ServerChunkCache.class, name, source));
            // Nobody is told anything through it: it follows no entity.
            Object tracker = allocate2(net.minecraft.server.level.ChunkMap.class);
            put(net.minecraft.server.level.ChunkMap.class, "entityMap", tracker, new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>());
            put(net.minecraft.server.level.ServerChunkCache.class, "chunkMap", watched, tracker);
        }
        return watched;
    }

    /** The level's chunks; entity events sent straight through them are written down as well (swapped hands). */
    public static class Watched extends net.minecraft.server.level.ServerChunkCache {
        FakeLevel.FakeChunkSource all;
        private Watched() { super(null, null, null, null, null, null, 0, 0, false, null); }
        @Override public net.minecraft.world.level.chunk.ChunkAccess getChunk(int x, int z, net.minecraft.world.level.chunk.status.ChunkStatus s, boolean make) { return all.getChunk(x, z, s, make); }
        @Override public boolean hasChunk(int x, int z) { return all.hasChunk(x, z); }
        @Override public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x, int z) { return all.getChunkNow(x, z); }
        @Override public void sendToTrackingPlayersAndSelf(net.minecraft.world.entity.Entity e, net.minecraft.network.protocol.Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener> p) { seen(e, p); }
        @Override public void sendToTrackingPlayers(net.minecraft.world.entity.Entity e, net.minecraft.network.protocol.Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener> p) { seen(e, p); }
        private void seen(net.minecraft.world.entity.Entity e, Object p) {
            if (p instanceof net.minecraft.network.protocol.game.ClientboundEntityEventPacket v) ((BrainLevel) all.getLevel()).broadcastEntityEvent(e, (byte) v.getEventId());
        }
        @Override public void tick(java.util.function.BooleanSupplier time, boolean chunks) {}
        @Override public String gatherStats() { return ""; }
        @Override public int getLoadedChunksCount() { return all.getLoadedChunksCount(); }
        @Override public net.minecraft.server.level.ThreadedLevelLightEngine getLightEngine() { return null; }
        @Override public Level getLevel() { return all.getLevel(); }
    }

    private net.minecraft.world.clock.ServerClockManager clocks;
    /** Every clock of the world shows this level's time of day. */
    @Override public net.minecraft.world.clock.ServerClockManager clockManager() {
        var one = net.minecraft.world.clock.ServerClockManager.ServerClockInstance.class;
        if (clocks == null) {
            clocks = (net.minecraft.world.clock.ServerClockManager) allocate2(net.minecraft.world.clock.ServerClockManager.class);
            Map<Object, Object> all = new HashMap<>();
            Object it = allocate2(one);
            access.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_CLOCK).listElements().forEach(h -> all.put(h, it));
            put(net.minecraft.world.clock.ServerClockManager.class, "clocks", clocks, all);
        }
        for (Object it : ((Map<?, ?>) get(net.minecraft.world.clock.ServerClockManager.class, "clocks", clocks)).values()) put(one, "totalTicks", it, dayTime);
        return clocks;
    }

    /** Nobody watches vanilla's debug views. */
    public static class NoDebug extends net.minecraft.util.debug.LevelDebugSynchronizers {
        private NoDebug() { super(null); }
        @Override public void updatePoi(BlockPos pos) {}
        @Override public void registerPoi(PoiRecord r) {}
        @Override public void dropPoi(BlockPos pos) {}
    }

    public static class BrainRaids extends Raids {
        Raid now;
        private BrainRaids() { super(); }
        @Override public Raid getNearbyRaid(BlockPos pos, int r) { return now != null && now.isActive() && now.getCenter().distSqr(pos) < r ? now : null; }
    }

    @Override public void clear(long seed) {
        super.clear(seed);
        tiles = new HashMap<>();
        blockEvents = new ArrayList<>();
        waiting = new TreeMap<>();
        clock = true;
        allRaids.now = null;
        // The base makes a raid table of its own for each case.
        put(ServerLevel.class, "raids", this, allRaids);
        put(MinecraftServer.class, "randomSequences", FakeLevel.SERVER, new net.minecraft.world.RandomSequences());
        try {
            Path none = Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")), "poi");
            points = new PoiManager(new RegionStorageInfo("bmc", Level.OVERWORLD, "poi"), none, null, false, access, this);
            for (Field f : Sensor.class.getDeclaredFields()) if (f.getType() == TargetingConditions.class) { f.setAccessible(true); ((TargetingConditions) f.get(null)).range(16.0); }
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** As `ServerLevel.updatePOIOnBlockStateChange` keeps them. */
    @Override public void put(int x, int y, int z, BlockState state) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState old = getBlockState(pos);
        super.put(x, y, z, state);
        var before = PoiTypes.forState(old);
        var after = PoiTypes.forState(state);
        if (!before.equals(after)) {
            before.ifPresent(t -> points.remove(pos));
            after.ifPresent(t -> points.add(pos, t));
        }
        if (old.getBlock() != state.getBlock()) tiles.remove(pos);
    }
    @Override public PoiManager getPoiManager() { return points; }
    @Override public int sectionsToVillage(SectionPos pos) { return points.sectionsToVillage(pos); }

    /** The chunk knows this block entity as well. */
    void keep(BlockEntity t) { ((Map<BlockPos, BlockEntity>) get(net.minecraft.world.level.chunk.ChunkAccess.class, "blockEntities", source.makeChunk(t.getBlockPos().getX() >> 4, t.getBlockPos().getZ() >> 4))).put(t.getBlockPos(), t); }
    /** Block entities whose block is gone leave their chunk. */
    void sweep() {
        for (var c : source.chunks.values()) ((Map<BlockPos, BlockEntity>) get(net.minecraft.world.level.chunk.ChunkAccess.class, "blockEntities", c)).entrySet().removeIf(e -> {
            if (tiles.get(e.getKey()) == e.getValue()) return false;
            e.getValue().setRemoved();
            return true;
        });
    }
    @Override public BlockEntity getBlockEntity(BlockPos pos) {
        BlockState s = getBlockState(pos);
        if (!(s.getBlock() instanceof net.minecraft.world.level.block.EntityBlock b)) return null;
        return tiles.computeIfAbsent(pos.immutable(), p -> { BlockEntity e = b.newBlockEntity(p, s); if (e != null) e.setLevel(this); return e; });
    }
    @Override public void blockEvent(BlockPos pos, Block block, int a, int b) { blockEvents.add(new Object[]{pos.immutable(), a, b}); }

    /** Fireworks fly in mcuse: here only what was sent up, `F owner dye flight`, as if no entity had been made. */
    @Override public boolean addFreshEntity(net.minecraft.world.entity.Entity e) {
        if (!(e instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity f)) return super.addFreshEntity(e);
        var made = f.getItem().get(net.minecraft.core.component.DataComponents.FIREWORKS);
        int dye = 0;
        for (var c : net.minecraft.world.item.DyeColor.values()) if (net.minecraft.world.item.component.FireworkExplosion.defaultFireworkTint(c) == made.explosions().get(0).colors().getInt(0)) dye = c.ordinal();
        events.append("F " + f.getOwner().getId() + " " + dye + " " + made.flightDuration() + "\n");
        nextEntityId--;
        Seeds.next--;
        return true;
    }

    /** No structures here: a cartographer's search finds nothing. */
    // Trapped chests tell their neighbours; nothing here listens.
    @Override public void updateNeighborsAt(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.Block block) {}
    @Override public void updateNeighborsAt(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.Block block, net.minecraft.world.level.redstone.Orientation way) {}

    @Override public BlockPos findNearestMapStructure(net.minecraft.core.HolderSet<net.minecraft.world.level.levelgen.structure.Structure> what, BlockPos from, int far, boolean mark) { return null; }

    /** Ticks blocks asked for: when, where. */
    private TreeMap<Long, List<BlockPos>> waiting;
    @Override public void scheduleTick(BlockPos pos, Block block, int delay) { waiting.computeIfAbsent(gameTime + delay, k -> new ArrayList<>()).add(pos.immutable()); }
    @Override public void scheduleTick(BlockPos pos, net.minecraft.world.level.material.Fluid fluid, int delay) {}

    /** Counted from the blocks: this level writes past the chunks' own height maps. */
    @Override public int getHeight(Heightmap.Types type, int x, int z) {
        for (int y = 159; y >= getMinY(); y--) if (type.isOpaque().test(getBlockState(new BlockPos(x, y, z)))) return y + 1;
        return getMinY();
    }

    /** What the `villager_schedule` timeline says; mcenv has the timeline itself. */
    static Activity villager(long time, boolean baby) {
        long t = Math.floorMod(time, 24000L);
        if (t < 10 || t >= 12000) return Activity.REST;
        if (baby) return t < 3000 || t >= 6000 && t < 10000 ? Activity.IDLE : Activity.PLAY;
        return t < 2000 || t >= 11000 ? Activity.IDLE : t < 9000 ? Activity.WORK : Activity.MEET;
    }
    @Override public EnvironmentAttributeSystem environmentAttributes() {
        if (env == null) env = EnvironmentAttributeSystem.builder().addConstantLayer(EnvironmentAttributes.MONSTERS_BURN, base -> burn).addConstantLayer(EnvironmentAttributes.PIGLINS_ZOMBIFY, base -> zombify)
            .addConstantLayer(EnvironmentAttributes.CLOUD_COLOR, base -> net.minecraft.util.ARGB.vector4fFromARGB32(0xCCFFFFFF))
            .addTimeBasedLayer(EnvironmentAttributes.VILLAGER_ACTIVITY, (base, id) -> villager(dayTime, false))
            .addTimeBasedLayer(EnvironmentAttributes.BABY_VILLAGER_ACTIVITY, (base, id) -> villager(dayTime, true)).build();
        return env;
    }

    @Override public void tickAll() {
        if (clock) dayTime++;
        if (env != null) env.invalidateTickCache();
        gameTime++;
        while (!waiting.isEmpty() && waiting.firstKey() <= gameTime) for (BlockPos p : waiting.pollFirstEntry().getValue()) getBlockState(p).tick(this, p, getRandom());
        List<Object[]> now = blockEvents;
        blockEvents = new ArrayList<>();
        for (Object[] e : now) { BlockEntity t = getBlockEntity((BlockPos) e[0]); if (t != null) t.triggerEvent((int) e[1], (int) e[2]); }
        gameTime--;
        super.tickAll();
        // Wear is mcuse's: a weapon that struck stays as good as new, which counts when it finds another of its kind.
        for (net.minecraft.world.entity.Entity e : entities) if (e instanceof net.minecraft.world.entity.Mob m) for (var at : net.minecraft.world.entity.EquipmentSlot.values()) if (m.getItemBySlot(at).isDamaged()) m.getItemBySlot(at).setDamageValue(0);
    }

    /** `K SOUND VOLUME PITCH` for every sound since the last tick was written down. */
    static final StringBuilder noises = new StringBuilder();

    private void noise(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, float volume, float pitch) {
        noises.append("K ").append(sound.value().location().getPath()).append(' ').append(Integer.toHexString(Float.floatToIntBits(volume))).append(' ').append(Integer.toHexString(Float.floatToIntBits(pitch))).append('\n');
    }

    @Override public void playSeededSound(Entity except, double x, double y, double z, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, net.minecraft.sounds.SoundSource source, float volume, float pitch, long seed) { noise(sound, volume, pitch); }
    @Override public void playSeededSound(Entity except, double x, double y, double z, net.minecraft.sounds.SoundEvent sound, net.minecraft.sounds.SoundSource source, float volume, float pitch, long seed) { noise(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), volume, pitch); }
    @Override public void playSeededSound(Entity except, Entity by, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, net.minecraft.sounds.SoundSource source, float volume, float pitch, long seed) { noise(sound, volume, pitch); }
    @Override public void playSound(Entity except, double x, double y, double z, net.minecraft.sounds.SoundEvent sound, net.minecraft.sounds.SoundSource source, float volume, float pitch) { noise(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), volume, pitch); }
    @Override public void playSound(Entity except, double x, double y, double z, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, net.minecraft.sounds.SoundSource source, float volume, float pitch) { noise(sound, volume, pitch); }
}
