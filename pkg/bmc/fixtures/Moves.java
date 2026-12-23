package mcentityfixtures;

import com.mojang.authlib.GameProfile;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/** Players moving as their clients say, through vanilla's own `ServerGamePacketListenerImpl`: every packet and tick, and what it left. */
public final class Moves {
    static MoveLevel level;
    static ByteArrayOutputStream inBytes, outBytes;
    static DataOutputStream in, out;
    static final List<String> events = new ArrayList<>();
    static final Class<?> NET = ServerGamePacketListenerImpl.class;

    /** mcentity's level with a tick rate, a chunk source that follows players, and a server that asks about flying. */
    public static class MoveLevel extends RigLevel {
        private MoveLevel() {}
        static final TickRateManager RATE = new TickRateManager();
        @Override public TickRateManager tickRateManager() { return RATE; }
        // Tripwire asks for these when a player stands in it.
        static final net.minecraft.world.ticks.LevelTicks<Block> BLOCK_TICKS = new net.minecraft.world.ticks.LevelTicks<>(l -> true);
        static final net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid> FLUID_TICKS = new net.minecraft.world.ticks.LevelTicks<>(l -> true);
        @Override public net.minecraft.world.ticks.LevelTicks<Block> getBlockTicks() { return BLOCK_TICKS; }
        @Override public net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid> getFluidTicks() { return FLUID_TICKS; }
        // Only the steps of a case change blocks: what players trample or tilt stays.
        @Override public boolean setBlock(BlockPos at, BlockState s, int flags, int limit) { return false; }
        @Override public boolean destroyBlock(BlockPos at, boolean drop, Entity by, int limit) { return false; }
        @Override public void playSound(Entity except, double x, double y, double z, net.minecraft.sounds.SoundEvent s, net.minecraft.sounds.SoundSource c, float v, float p) {}
        @Override public void playSound(Entity except, double x, double y, double z, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> s, net.minecraft.sounds.SoundSource c, float v, float p) {}
        @Override public void gameEvent(net.minecraft.core.Holder<net.minecraft.world.level.gameevent.GameEvent> e, Vec3 p, net.minecraft.world.level.gameevent.GameEvent.Context c) {}
    }
    public static class Source extends FakeLevel.FakeChunkSource {
        private Source() { super(); }
        @Override public void move(ServerPlayer p) {}
        @Override public void sendToTrackingPlayers(Entity e, Packet<? super ClientGamePacketListener> p) {}
        @Override public void sendToTrackingPlayersAndSelf(Entity e, Packet<? super ClientGamePacketListener> p) {}
    }
    public static class Host extends RigLevel.Server {
        static boolean fly;
        private Host() { super(); }
        @Override public boolean allowFlight() { return fly; }
        @Override public boolean isSingleplayerOwner(net.minecraft.server.players.NameAndId id) { return false; }
        @Override public boolean isUnderSpawnProtection(ServerLevel l, BlockPos at, net.minecraft.world.entity.player.Player who) { return true; }
        @Override public boolean isPaused() { return false; }
    }
    public static class Net extends ServerGamePacketListenerImpl {
        private Net() { super(null, null, null, null); }
        @Override public void send(Packet<?> p) {
            switch (p) {
                case ClientboundPlayerPositionPacket t -> {
                    var c = t.change();
                    events.add("P " + t.id() + " " + Rig.d(c.position().x) + " " + Rig.d(c.position().y) + " " + Rig.d(c.position().z) + " " + Rig.d(c.deltaMovement().lengthSqr()) + " " + Rig.f(c.yRot()) + " " + Rig.f(c.xRot()) + " " + t.relatives().size());
                }
                case ClientboundBlockUpdatePacket b -> events.add("B " + b.getPos().getX() + " " + b.getPos().getY() + " " + b.getPos().getZ());
                default -> {}
            }
        }
        @Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l) { send(p); }
        @Override public void disconnect(Component c) { events.add("K " + ((TranslatableContents) c.getContents()).getKey()); }
        @Override public boolean isAcceptingMessages() { return true; }
    }
    public static class Walker extends ServerPlayer {
        // Who wakes a sleeper is not the listener's to say.
        @Override public void stopSleepInBed(boolean at, boolean list) {}
        Walker() { super(level.getServer(), level, new GameProfile(new UUID(1, 2), "walker"), ClientInformation.createDefault()); }
        // Being hurt is another recording's: here it is only written down.
        @Override public boolean hurtServer(ServerLevel l, DamageSource s, float amount) {
            events.add("H " + s.type().msgId() + " " + Rig.f(amount));
            return false;
        }
        @Override protected void pushEntities() {}
    }
    public static class Told extends net.minecraft.stats.ServerStatsCounter {
        private Told() { super(null, null); }
        @Override public void setValue(net.minecraft.world.entity.player.Player p, net.minecraft.stats.Stat<?> s, int n) {}
        @Override public int getValue(net.minecraft.stats.Stat<?> s) { return 0; }
        @Override public void increment(net.minecraft.world.entity.player.Player p, net.minecraft.stats.Stat<?> s, int n) {
            String k = s.getName();
            if (k.endsWith("_one_cm") || k.endsWith(".jump")) events.add("S " + k.substring(k.lastIndexOf('.') + 1) + " " + n);
        }
    }

    static Object get(Class<?> c, String name, Object on) { return RigLevel.get(c, name, on); }
    static void put(Class<?> c, String name, Object on, Object v) { RigLevel.put(c, name, on, v); }
    static Object call(Class<?> c, String name, Object on, Class<?>[] types, Object... a) {
        try { Method m = c.getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(on, a); }
        catch (InvocationTargetException e) { throw new IllegalStateException(name, e.getCause()); }
        catch (Exception e) { throw new IllegalStateException(name, e); }
    }

    static void copy(Class<?> of, Object from, Object to) throws Exception {
        for (Class<?> c = of; c != null; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                f.set(to, f.get(from));
            }
    }
    static void boot() throws Exception {
        Support.start();
        RigLevel from = RigLevel.create();
        level = (MoveLevel) FakeLevel.allocate2(MoveLevel.class);
        copy(RigLevel.class, from, level);
        Host host = (Host) FakeLevel.allocate2(Host.class);
        copy(RigLevel.Server.class, FakeLevel.SERVER, host);
        put(net.minecraft.server.MinecraftServer.class, "packetProcessor", host, new net.minecraft.network.PacketProcessor(Thread.currentThread()));
        FakeLevel.SERVER = host;
        put(ServerLevel.class, "server", level, host);
        RigLevel.Server.LEVEL = level;
        put(net.minecraft.server.MinecraftServer.class, "levels", host, new LinkedHashMap<>(Map.of(Level.OVERWORLD, level)));
        Source s = (Source) FakeLevel.allocate2(Source.class);
        copy(FakeLevel.FakeChunkSource.class, get(FakeLevel.class, "source", from), s);
        s.ourLevel = level;
        put(ServerChunkCache.class, "level", s, level);
        put(FakeLevel.class, "source", level, s);
    }

    // What a case starts with.
    static Support.Small world;
    static Walker p;
    static Net net;

    static void flags(boolean... v) throws IOException { int n = 0; for (int i = 0; i < v.length; i++) if (v[i]) n |= 1 << i; in.writeShort(n); }

    static void begin(Support.Rng r, Support.Small w, GameType mode, double x, double y, double z, boolean mayFly, boolean flying, boolean glide, boolean sleep) throws Exception {
        inBytes = new ByteArrayOutputStream(); in = new DataOutputStream(inBytes);
        outBytes = new ByteArrayOutputStream(); out = new DataOutputStream(outBytes);
        world = w;
        level.clear(1);
        level.rules.set(GameRules.PLAYER_MOVEMENT_CHECK, rules[0], null);
        level.rules.set(GameRules.ELYTRA_MOVEMENT_CHECK, rules[1], null);
        w.install(level);
        level.border.setCenter(0, 0);
        level.border.setSize(5.9999968E7);
        w.write(in);
        p = new Walker();
        net = (Net) FakeLevel.allocate2(Net.class);
        put(NET, "player", net, p);
        put(ServerCommonPacketListenerImpl.class, "server", net, level.getServer());
        p.connection = net;
        put(ServerPlayer.class, "stats", p, FakeLevel.allocate2(Told.class));
        p.setGameMode(mode);
        p.getAbilities().mayfly = mayFly;
        p.getAbilities().flying = flying;
        p.noPhysics = mode == GameType.SPECTATOR;
        p.snapTo(x, y, z, 0f, 0f);
        level.addFreshEntity(p);
        if (glide) {
            p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
            call(Entity.class, "setSharedFlag", p, new Class<?>[] {int.class, boolean.class}, 7, true);
        }
        if (sleep) { p.setPose(Pose.SLEEPING); p.setSleepingPos(BlockPos.containing(x, y, z)); p.setPos(x, y, z); }
        events.clear();
        in.writeDouble(x); in.writeDouble(y); in.writeDouble(z);
        in.writeByte(mode.getId());
        flags(mayFly, flying, glide, Host.fly, level.rules.get(GameRules.PLAYER_MOVEMENT_CHECK), level.rules.get(GameRules.ELYTRA_MOVEMENT_CHECK));
        in.writeInt((int) get(NET, "clientLoadedTimeoutTimer", net));
    }

    static int amplifier(net.minecraft.core.Holder<MobEffect> e) { var m = p.getEffect(e); return m == null ? -1 : m.getAmplifier(); }

    /** What the step finds: facts which others decide, not the listener. */
    static void before(int kind) throws Exception {
        in.writeByte(kind);
        flags(p.isSleeping(), p.isFallFlying(), p.isAutoSpinAttack(), p.isInPostImpulseGraceTime(), p.isShiftKeyDown(), p.isSprinting(), p.isSwimming(), p.getAbilities().flying);
        if (kind != 0) effects(p.getBbWidth(), p.getBbHeight(), p.getEyeHeight());
        events.clear();
    }
    static void effects(float width, float height, float eyes) throws Exception {
        in.writeByte(amplifier(MobEffects.LEVITATION)); in.writeByte(amplifier(MobEffects.JUMP_BOOST));
        in.writeBoolean(p.hasEffect(MobEffects.SLOW_FALLING));
        in.writeFloat(width); in.writeFloat(height); in.writeFloat(eyes);
    }
    /** What it left. */
    static void after() throws Exception {
        Vec3 v = p.getDeltaMovement();
        Support.vec(out, p.position()); Support.vec(out, v);
        out.writeFloat(p.getYRot()); out.writeFloat(p.getXRot());
        out.writeByte((p.onGround() ? 1 : 0) | (p.horizontalCollision ? 2 : 0) | (p.verticalCollisionBelow ? 4 : 0) | ((boolean) get(NET, "clientIsFloating", net) ? 8 : 0) | ((boolean) get(NET, "receivedPositionThisTick", net) ? 16 : 0) | (p.isInPowderSnow ? 32 : 0));
        out.writeDouble(p.fallDistance);
        Support.packPos(p.mainSupportingBlockPos, out);
        out.writeInt((int) get(NET, "aboveGroundTickCount", net));
        out.writeInt((int) get(NET, "awaitingTeleport", net));
        Vec3 a = (Vec3) get(NET, "awaitingPositionFromClient", net);
        out.writeBoolean(a != null);
        Support.vec(out, a == null ? Vec3.ZERO : a);
        out.writeInt((int) get(NET, "clientLoadedTimeoutTimer", net));
        out.writeByte(events.size());
        for (String s : events) { byte[] b = s.getBytes(StandardCharsets.UTF_8); out.writeShort(b.length); out.write(b); }
    }
    static boolean kicked() { return events.stream().anyMatch(s -> s.startsWith("K ")); }

    static void tick() throws Exception {
        before(0);
        level.gameTime++;
        // Effects run out at the start of a tick, before the body moves: written as they are then.
        float width = p.getBbWidth(), height = p.getBbHeight(), eyes = p.getEyeHeight();
        net.tickClientLoadTimeout();
        call(NET, "tickPlayer", net, new Class<?>[0]);
        effects(width, height, eyes);
        after();
    }
    static void move(boolean pos, double x, double y, double z, boolean rot, float yaw, float pitch, boolean ground, boolean wall) throws Exception {
        before(pos ? rot ? 2 : 1 : rot ? 3 : 4);
        if (pos) { in.writeDouble(x); in.writeDouble(y); in.writeDouble(z); }
        if (rot) { in.writeFloat(yaw); in.writeFloat(pitch); }
        in.writeByte((ground ? 1 : 0) | (wall ? 2 : 0));
        net.handleMovePlayer(pos ? rot ? new ServerboundMovePlayerPacket.PosRot(x, y, z, yaw, pitch, ground, wall) : new ServerboundMovePlayerPacket.Pos(x, y, z, ground, wall)
            : rot ? new ServerboundMovePlayerPacket.Rot(yaw, pitch, ground, wall) : new ServerboundMovePlayerPacket.StatusOnly(ground, wall));
        after();
    }
    static void accept(int id, double x, double y, double z, float yaw, float pitch) throws Exception {
        before(5);
        in.writeInt(id); in.writeDouble(x); in.writeDouble(y); in.writeDouble(z); in.writeFloat(yaw); in.writeFloat(pitch);
        net.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(id, x, y, z, yaw, pitch));
        after();
    }
    static void endTick() throws Exception { before(6); net.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE); after(); }
    static void loaded() throws Exception { before(9); net.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket()); after(); }
    static void send(double x, double y, double z, float yaw, float pitch) throws Exception {
        before(10);
        in.writeDouble(x); in.writeDouble(y); in.writeDouble(z); in.writeFloat(yaw); in.writeFloat(pitch);
        net.teleport(x, y, z, yaw, pitch);
        after();
    }
    static void push(double x, double y, double z) throws Exception {
        before(11);
        in.writeDouble(x); in.writeDouble(y); in.writeDouble(z);
        p.setDeltaMovement(x, y, z);
        after();
    }
    static void block(int x, int y, int z, BlockState s) throws Exception {
        if (!level.source.chunks.containsKey(ChunkPos.pack(x >> 4, z >> 4))) return;
        before(12);
        in.writeInt(x); in.writeInt(y); in.writeInt(z); in.writeShort(Block.getId(s));
        level.put(x, y, z, s);
        after();
    }
    static void border(double x, double z, double size) throws Exception {
        before(13);
        level.border.setCenter(x, z); level.border.setSize(size);
        in.writeDouble(level.border.getMinX()); in.writeDouble(level.border.getMinZ()); in.writeDouble(level.border.getMaxX()); in.writeDouble(level.border.getMaxZ());
        after();
    }
    static void unload(int cx, int cz) throws Exception {
        before(14);
        in.writeInt(cx); in.writeInt(cz);
        level.source.chunks.remove(ChunkPos.pack(cx, cz));
        after();
    }

    // ---- What the cases do ----

    static Support.Small ground(Support.Rng r, int kind) {
        var w = new Support.Small(-7, 60, -7, 15, 14, 15);
        BlockState floor = r.chance(0.7) ? Blocks.STONE.defaultBlockState() : Palette.named(r.pick(new String[] {"soul_sand", "honey_block", "slime_block", "ice", "mud", "oak_slab", "farmland", "magma_block"}));
        if (kind != 3) w.fill(-7, 60, -7, 7, 63, 7, floor);
        switch (kind) {
            case 1 -> { for (int i = 0; i < 26; i++) w.set(r.below(11) - 5, 64 + r.below(4), r.below(11) - 5, Blocks.STONE.defaultBlockState()); }
            case 2 -> { for (int i = 0; i < 60; i++) w.set(r.below(11) - 5, 63 + r.below(5), r.below(11) - 5, Palette.shaped(r)); }
            case 4 -> { boolean lava = r.chance(0.3); for (int i = 0; i < 160; i++) w.set(r.below(11) - 5, 62 + r.below(6), r.below(11) - 5, Palette.fluid(r, lava)); }
            case 5 -> { for (int y = 64; y < 74; y++) { w.set(0, y, 1, Blocks.STONE.defaultBlockState()); w.set(0, y, 0, Palette.of(r.pick(new String[] {"ladder", "vine", "scaffolding", "twisting_vines", "cobweb"})).get(0)); } }
            default -> {}
        }
        for (int y = 64; y < 67; y++) if (r.chance(0.8) && kind != 5) w.set(0, y, 0, Blocks.AIR.defaultBlockState());
        return w;
    }

    /** Where the world lets the player go: what an honest client would say. */
    static Vec3 honest(Vec3 want) { return p.position().add((Vec3) call(Entity.class, "collide", p, new Class<?>[] {Vec3.class}, want)); }

    static final double[] SIZES = {0.0, 0.01, 0.05, 0.1, 0.2, 0.28, 0.6, 1.0, 3.0, 9.0, 9.9, 10.5, 17.0, 40.0};
    static double side(Support.Rng r, boolean wild) {
        double d = SIZES[r.below(wild ? SIZES.length : 7)];
        return r.chance(0.5) ? d * r.unit() : r.chance(0.5) ? d : -d;
    }
    static double odd(Support.Rng r) {
        // Where nobody checks the way, vanilla walks through all the blocks of it, for hours.
        if (!rules[0] || p.isFallFlying() && !rules[1]) return r.chance(0.3) ? Double.NaN : r.range(-60, 60);
        return switch (r.below(12)) {
            case 0 -> Double.NaN; case 1 -> Double.POSITIVE_INFINITY; case 2 -> Double.NEGATIVE_INFINITY; case 3 -> 3.0E7; case 4 -> -3.1E7; case 5 -> 1.0E300;
            case 6 -> Double.MIN_VALUE; case 7 -> -0.0; case 8 -> 2.0E7; case 9 -> Double.MAX_VALUE; case 10 -> 100.0; default -> 0.0;
        };
    }
    static float oddAngle(Support.Rng r) {
        return switch (r.below(9)) {
            case 0 -> Float.NaN; case 1 -> Float.POSITIVE_INFINITY; case 2 -> 1.0E30f; case 3 -> -540.0f; case 4 -> 90.00001f; case 5 -> 180.0f; case 6 -> -180.0f; case 7 -> Float.MAX_VALUE; default -> 359.99997f;
        };
    }

    static void one(Support.Out file, int n, Support.Rng r) throws Exception {
        int kind = r.below(6);
        GameType mode = r.chance(0.7) ? GameType.SURVIVAL : r.pick(new GameType[] {GameType.CREATIVE, GameType.ADVENTURE, GameType.SPECTATOR});
        boolean free = mode == GameType.CREATIVE || mode == GameType.SPECTATOR;
        boolean may = free || r.chance(0.05);
        boolean flying = mode == GameType.SPECTATOR || may && r.chance(0.6);
        boolean glide = r.chance(0.15);
        boolean sleep = !free && !glide && r.chance(0.04);
        Host.fly = r.chance(0.1);
        boolean way = r.chance(0.9), wing = r.chance(0.85);
        var w = ground(r, kind);
        if (sleep) w.set(0, 64, 0, Palette.named("white_bed"));
        double x = 0.5 + r.range(-0.25, 0.25), z = 0.5 + r.range(-0.25, 0.25), y = r.chance(0.75) ? 64.0 : 64.0 + r.range(0.0, 6.0);
        rules = new boolean[] {way, wing};
        begin(r, w, mode, x, y, z, may, flying, glide, sleep);
        if (r.chance(0.8)) loaded();
        if (r.chance(0.7)) { send(x, y, z, 0f, 0f); if (r.chance(0.9)) accept((int) get(NET, "awaitingTeleport", net), x, y, z, 0f, 0f); }
        if (r.chance(0.12)) border(r.range(-3, 3), r.range(-3, 3), r.range(1.5, 12));
        if (r.chance(0.05)) unload(r.below(3) - 1, r.below(3) - 1);
        int steps = 24 + r.below(50);
        double drop = 0.0;
        boolean wild = r.chance(0.4), hang = r.chance(0.12);
        for (int i = 0; i < steps && !kicked(); i++) {
            // An honest client confirms a teleport at once.
            if (get(NET, "awaitingPositionFromClient", net) != null && r.chance(0.75)) {
                accept((int) get(NET, "awaitingTeleport", net), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
                continue;
            }
            double what = r.unit();
            if (what < 0.06) { before(7); boolean s = r.chance(0.5); in.writeBoolean(s); p.setShiftKeyDown(s); after(); }
            else if (what < 0.10) { before(8); boolean s = r.chance(0.6); in.writeBoolean(s); p.setSprinting(s); after(); }
            else if (what < 0.12) push(r.range(-3, 3), r.range(-2, 3), r.range(-3, 3));
            else if (what < 0.135) block(p.blockPosition().getX() + r.below(3) - 1, p.blockPosition().getY() + r.below(3) - 1, p.blockPosition().getZ() + r.below(3) - 1, Palette.shaped(r));
            else if (what < 0.145) send(p.getX() + side(r, true), p.getY() + side(r, false), p.getZ() + side(r, true), r.unit() < 0.5 ? 400f : -30f, 95f);
            else if (what < 0.17) accept((int) get(NET, "awaitingTeleport", net) + (r.chance(0.2) ? 1 : 0), p.getX() + (r.chance(0.7) ? 0 : side(r, wild)), p.getY(), p.getZ(), 30f, r.chance(0.02) ? Float.NaN : -10f);
            else if (what < 0.19) { p.addEffect(new MobEffectInstance(r.pick(new net.minecraft.core.Holder[] {MobEffects.LEVITATION, MobEffects.JUMP_BOOST, MobEffects.SLOW_FALLING}), 5 + r.below(60), r.below(3))); }
            else if (what < 0.20) p.applyPostImpulseGraceTime(r.below(30));
            else if (what < 0.205) p.startAutoSpinAttack(10, 1f, ItemStack.EMPTY);
            else if (what < 0.21) border(r.range(-3, 3), r.range(-3, 3), r.range(1.5, 12));
            else if (what < 0.214) move(true, odd(r), r.chance(0.5) ? p.getY() : odd(r), r.chance(0.5) ? p.getZ() : odd(r), r.chance(0.5), r.chance(0.5) ? 0f : oddAngle(r), 0f, true, false);
            else if (what < 0.23) move(false, 0, 0, 0, r.chance(0.6), r.chance(0.8) ? (float) r.range(-700, 700) : oddAngle(r), r.chance(0.8) ? (float) r.range(-120, 120) : 0f, p.onGround(), false);
            else {
                drop = p.onGround() ? r.chance(0.12) ? 0.42 : -0.0784 : (drop - 0.08) * 0.98;
                if (hang) drop = r.chance(0.9) ? 0.0 : 0.02;
                Vec3 want = new Vec3(side(r, wild), flying || glide ? side(r, wild) * 0.6 : r.chance(0.95) ? drop : side(r, wild), side(r, wild));
                Vec3 to = r.chance(0.85) ? honest(want) : p.position().add(want);
                boolean lands = want.y < 0 && to.y != p.getY() + want.y;
                boolean ground = r.chance(0.95) ? lands : r.chance(0.5);
                move(true, to.x, to.y, to.z, r.chance(0.3), (float) r.range(-200, 200), (float) r.range(-95, 95), ground, r.chance(0.3));
                if (!kicked() && r.chance(0.99)) endTick();
                if (!kicked() && r.chance(0.93)) tick();
            }
        }
        // Hanging in the air until it is enough.
        if (hang && !kicked()) for (int i = 0; i < 90 && !kicked(); i++) {
            endTick();
            Vec3 to = p.position();
            move(true, to.x, to.y, to.z, false, 0f, 0f, false, false);
            if (!kicked()) tick();
        }
        in.writeByte(255);
        file.line("move" + n, inBytes, outBytes);
    }
    /** The game rules player_movement_check and elytra_movement_check. */
    static boolean[] rules;

    public static void main(String[] a) throws Exception {
        try {
            boot();
            int count = a.length > 1 ? Integer.parseInt(a[1]) : 600, seed = a.length > 2 ? Integer.parseInt(a[2]) : 7000;
            try (var file = new Support.Out(Path.of(a[0]), "moves.jsonl")) { for (int i = 0; i < count; i++) one(file, i, new Support.Rng(seed + i)); }
        } catch (Throwable t) {
            StringBuilder s = new StringBuilder();
            for (Throwable c = t; c != null; c = c.getCause()) { s.append("Caused ").append(c); for (int i = 0; i < Math.min(12, c.getStackTrace().length); i++) s.append("\n  at ").append(c.getStackTrace()[i]); s.append('\n'); }
            System.err.println(s);
            System.exit(1);
        }
        System.exit(0);
    }
}
