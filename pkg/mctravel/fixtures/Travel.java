package mcentityfixtures;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.*;

/**
 * Vanilla's own travelling, written down: portals, gateways, teleports, respawning, beds, chorus fruit, pearls, spreading, borders.
 * Lines that begin with `>` tell the replay what is there and what is done; the others are what came of it, in order.
 */
public final class Travel {
    static TravelLevel[] L;
    static PrintWriter out;
    static int cases;
    static Support.Rng rng;
    static final List<Entity> made = new ArrayList<>();
    static final Set<String> ruled = new HashSet<>();

    interface Group { void run(int i) throws Exception; }

    public static void main(String[] a) throws Exception {
        try {
            Support.start();
            TravelLevel.createAll();
            L = TravelLevel.ALL;
            Map<String, Object[]> groups = new LinkedHashMap<>();
            groups.put("border", new Object[] {600, (Group) TravelCases::borderCase});
            groups.put("nether", new Object[] {900, (Group) TravelCases::netherCase});
            groups.put("contact", new Object[] {500, (Group) TravelCases::contactCase});
            groups.put("end", new Object[] {500, (Group) TravelCases::endCase});
            groups.put("gateway", new Object[] {300, (Group) TravelCases::gatewayCase});
            groups.put("teleport", new Object[] {1200, (Group) TravelCases::teleportCase});
            groups.put("stand", new Object[] {1500, (Group) TravelCases::standCase});
            groups.put("spawn", new Object[] {400, (Group) TravelCases::spawnCase});
            groups.put("respawn", new Object[] {500, (Group) TravelCases::respawnCase});
            groups.put("hop", new Object[] {1000, (Group) TravelCases::hopCase});
            groups.put("pearl", new Object[] {600, (Group) TravelCases::pearlCase});
            groups.put("spread", new Object[] {300, (Group) TravelCases::spreadCase});
            groups.put("sleep", new Object[] {600, (Group) TravelCases::sleepCase});
            List<String> want = a.length > 1 ? List.of(a).subList(1, a.length) : List.copyOf(groups.keySet());
            for (String g : want) {
                Object[] what = groups.get(g);
                long t0 = System.nanoTime();
                cases = 0;
                Path to = Path.of(a[0], g + ".txt"), tmp = Path.of(a[0], g + ".part");
                out = new PrintWriter(Files.newBufferedWriter(tmp));
                for (int i = 0; i < (Integer) what[0]; i++) {
                    long seed = g.hashCode() * 1000003L + i;
                    rng = new Support.Rng(seed);
                    TravelLevel.clearAll(seed & 0xffffffL);
                    made.clear();
                    ruled.clear();
                    cases++;
                    out.println("case " + g + "-" + i);
                    try { ((Group) what[1]).run(i); } catch (Throwable e) { out.close(); throw new IllegalStateException(g + "-" + i, e); }
                }
                out.println("end " + cases);
                out.close();
                Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
                Rig.TELL.println(g + ": " + cases + " cases, " + (System.nanoTime() - t0) / 1000000 + " ms, " + Files.size(to) / 1024 + " KiB");
            }
        } catch (Throwable t) {
            for (Throwable c = t; c != null; c = c.getCause()) { Rig.TELL.println("Caused " + c); for (int i = 0; i < Math.min(12, c.getStackTrace().length); i++) Rig.TELL.println("  at " + c.getStackTrace()[i]); }
        }
        Runtime.getRuntime().halt(0);
    }

    static void tell(String s) { out.println("> " + s); }

    // ---------------------------------------------------------------- The world

    static BlockState state(String s) { try { return Rig.state(s.contains(":") ? s : "minecraft:" + s); } catch (Exception e) { throw new IllegalStateException(s, e); } }
    static void fill(int d, int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        y0 = Math.max(y0, L[d].getMinY());
        y1 = Math.min(y1, L[d].getMaxY());
        if (y1 < y0) return;
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) L[d].put(x, y, z, s);
        tell("fill " + d + " " + x0 + " " + y0 + " " + z0 + " " + x1 + " " + y1 + " " + z1 + " " + Block.getId(s));
    }
    static void fill(int d, int x0, int y0, int z0, int x1, int y1, int z1, String s) { fill(d, x0, y0, z0, x1, y1, z1, state(s)); }
    static void put(int d, int x, int y, int z, String s) { fill(d, x, y, z, x, y, z, s); }
    static void put(int d, BlockPos p, BlockState s) { fill(d, p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ(), s); }

    static void border(int d, double x, double z, double size) {
        L[d].border.setCenter(x, z);
        L[d].border.setSize(size);
        tell("border " + d + " " + Rig.d(x) + " " + Rig.d(z) + " " + Rig.d(size));
    }
    static void gone(int d, int cx, int cz) { L[d].gone.add(ChunkPos.pack(cx, cz)); tell("gone " + d + " " + cx + " " + cz); }
    static <T> void rule(GameRule<T> r, T v) {
        L[0].rules.set(r, v, null);
        tell("rule " + r.toString().replace("minecraft:", "") + " " + (v instanceof Boolean b ? b ? 1 : 0 : v));
    }
    static LevelData.RespawnData at(int d, BlockPos p, float yaw, float pitch) { return LevelData.RespawnData.of(L[d].dimension(), p, yaw, pitch); }
    static void worldSpawn(LevelData.RespawnData d) { TravelLevel.spawn = d; tell("worldspawn " + TravelLevel.data(d)); }

    // ---------------------------------------------------------------- Entities

    static Entity add(Entity e, int d) {
        made.add(e);
        TravelLevel.LABELS.put(e.getUUID(), made.size());
        L[d].addFreshEntity(e);
        return e;
    }
    static Entity spawn(int d, String type, double x, double y, double z) {
        EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse("minecraft:" + type));
        Entity e = t.create(L[d], EntitySpawnReason.NATURAL);
        e.setUUID(new UUID(2, made.size()));
        float yaw = (float) rng.range(-200, 200), pitch = (float) rng.range(-90, 90);
        e.snapTo(x, y, z, yaw, pitch);
        e.setYHeadRot(yaw);
        if (rng.chance(0.7)) e.setDeltaMovement(rng.range(-1, 1), rng.range(-1, 1), rng.range(-1, 1));
        e.setOnGround(rng.chance(0.5));
        if (e instanceof net.minecraft.world.entity.monster.creaking.Creaking c && rng.chance(0.5)) c.setHomePos(new BlockPos(0, 64, 0));
        // As one loaded from a file: made anew it has no size until someone sets one.
        if (e instanceof net.minecraft.world.entity.Interaction) e.refreshDimensions();
        // Items without a stack are gone once loaded; these never merge.
        if (e instanceof net.minecraft.world.entity.item.ItemEntity i) { i.setItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE)); i.setNeverPickUp(); }
        return add(e, d);
    }
    static ServerPlayer player(int d, GameType mode, double x, double y, double z) {
        try {
            int n = made.size();
            ServerPlayer p = new ServerPlayer((MinecraftServer) FakeLevel.SERVER, L[d], new GameProfile(new UUID(1, n), "p" + n), ClientInformation.createDefault());
            p.connection = (TravelLevel.Net) FakeLevel.allocate2(TravelLevel.Net.class);
            RigLevel.put(net.minecraft.server.network.ServerGamePacketListenerImpl.class, "player", p.connection, p);
            p.setGameMode(mode);
            float yaw = (float) rng.range(-200, 200), pitch = (float) rng.range(-90, 90);
            p.snapTo(x, y, z, yaw, pitch);
            p.setYHeadRot(yaw);
            p.setOnGround(rng.chance(0.5));
            if (rng.chance(0.7)) p.setKnownMovement(new Vec3(rng.range(-1, 1), rng.range(-1, 1), rng.range(-1, 1)));
            if (rng.chance(0.3)) p.setDeltaMovement(rng.range(-1, 1), rng.range(-1, 1), rng.range(-1, 1));
            add(p, d);
            ((TravelServer) FakeLevel.SERVER).list.getPlayers().add(p);
            p.initInventoryMenu();
            return p;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    static ServerPlayer player(int d, double x, double y, double z) { return player(d, GameType.byId(rng.below(8) > 5 ? rng.below(4) : 0), x, y, z); }
    static void effects(Entity e) {
        if (!(e instanceof LivingEntity l) || !rng.chance(0.3)) return;
        l.addEffect(new MobEffectInstance(MobEffects.SPEED, 300));
        if (rng.chance(0.5)) l.addEffect(new MobEffectInstance(MobEffects.HASTE, 300, 1));
    }
    static boolean flag(Entity e, String name) { return (Boolean) RigLevel.get(e instanceof ServerPlayer ? ServerPlayer.class : e.getClass(), name, e); }

    static Entity now(Entity e) {
        for (TravelLevel l : L) { Entity n = l.getEntity(e.getUUID()); if (n != null) return n; }
        return null;
    }
    static Vec3 known(ServerPlayer p) { return (Vec3) RigLevel.get(ServerPlayer.class, "lastKnownClientMovement", p); }

    /** All about them that travelling can change. */
    static void show(String lead) {
        for (int i = 0; i < made.size(); i++) {
            Entity e = now(made.get(i));
            Entity last = e == null ? made.get(i) : e;
            String who = (i + 1) + " ";
            if (e == null && !(last instanceof ServerPlayer)) { out.println(lead + "gone " + who); continue; }
            Entity c = last.getVehicle();
            out.println(lead + "ent " + who + (e == null ? "-" : "+") + " " + TravelLevel.dim(last.level()) + " " + TravelLevel.d3(last.position()) + " " + TravelLevel.d3(last.getDeltaMovement()) + " "
                + Rig.f(last.getYRot()) + " " + Rig.f(last.getXRot()) + " " + (last instanceof LivingEntity ? Rig.f(last.getYHeadRot()) : "0") + " " + last.getPortalCooldown() + " " + TravelLevel.label(c));
            if (last.getPassengers().stream().anyMatch(r -> !r.isRemoved())) {
                StringBuilder s = new StringBuilder("riders " + who.strip());
                for (Entity r : last.getPassengers()) if (!r.isRemoved()) s.append(' ').append(TravelLevel.label(r));
                out.println(lead + s);
            }
            if (last.portalProcess != null) {
                PortalProcessor p = last.portalProcess;
                Object portal = RigLevel.get(PortalProcessor.class, "portal", p);
                out.println(lead + "contact " + who + (portal instanceof NetherPortalBlock ? 0 : portal instanceof EndPortalBlock ? 1 : 2) + " " + TravelLevel.p3(p.getEntryPosition()) + " " + p.getPortalTime() + " " + (p.isInsidePortalThisTick() ? 1 : 0));
            }
            if (last instanceof ServerPlayer p) {
                var own = p.getRespawnConfig();
                Vec3 in = (Vec3) RigLevel.get(ServerPlayer.class, "enteredNetherPosition", p);
                out.println(lead + "player " + who + TravelLevel.label(p.getCamera()) + " " + (p.wonGame ? 1 : 0) + " " + (p.seenCredits ? 1 : 0) + " " + (flag(p, "isChangingDimension") ? 1 : 0)
                    + (own == null ? " -" : " " + TravelLevel.data(own.respawnData()) + " " + (own.forced() ? 1 : 0)) + (in == null ? " -" : " " + TravelLevel.d3(in)));
            }
        }
        for (int d = 0; d < 3; d++) for (var t : new TreeMap<>(L[d].tiles).entrySet()) {
            var g = (TheEndGatewayBlockEntity) t.getValue();
            BlockPos exit = (BlockPos) RigLevel.get(TheEndGatewayBlockEntity.class, "exitPortal", g);
            out.println(lead + "gate " + d + " " + TravelLevel.p3(t.getKey()) + " " + (exit == null ? "-" : TravelLevel.p3(exit)) + " " + ((Boolean) RigLevel.get(TheEndGatewayBlockEntity.class, "exactTeleport", g) ? 1 : 0) + " " + (g.isCoolingDown() ? 1 : 0));
        }
    }

    /** What is fixed about them, then `show`. After this everything is written down that comes. */
    static void start() {
        for (int i = 0; i < made.size(); i++) {
            Entity e = made.get(i);
            int bits = 0;
            boolean[] f = {e.onGround(), e.isAlive(), e instanceof LivingEntity l && l.isSleeping(), e instanceof net.minecraft.world.entity.monster.creaking.Creaking c && c.isHeartBound(), e.isSilent(), e.isSpectator(),
                e instanceof Player p && p.isCreative(), e instanceof Player p && p.getAbilities().invulnerable, steers(e), e instanceof LivingEntity, e.canBeCollidedWith(null)};
            for (int k = 0; k < f.length; k++) if (f[k]) bits |= 1 << k;
            tell("new " + (i + 1) + " " + BuiltInRegistries.ENTITY_TYPE.getId(e.getType()) + " " + Rig.f(e.getBbWidth()) + " " + Rig.f(e.getBbHeight()) + " " + bits + " " + (e instanceof LivingEntity l ? l.getActiveEffects().size() : 0)
                + (e instanceof ServerPlayer p ? " " + TravelLevel.d3(known(p)) : ""));
        }
        ((TravelServer) FakeLevel.SERVER).respawns();
        show("> ");
        TravelLevel.LOG.setLength(0);
        TravelLevel.HELP.setLength(0);
        for (TravelLevel l : L) l.events.setLength(0);
    }
    /** Whether its first rider, when a player, steers it. */
    static boolean steers(Entity e) { return e instanceof net.minecraft.world.entity.vehicle.boat.AbstractBoat || e.getControllingPassenger() instanceof Player; }

    interface Deed { Object run() throws Exception; }

    /** Does it, and writes down what the replay must know, the command, what happened and what it answered. */
    static void act(String command, Deed d) throws Exception {
        TravelLevel.LOG.setLength(0);
        TravelLevel.HELP.setLength(0);
        Object answer;
        try { answer = d.run(); } catch (InvocationTargetException e) { throw e.getCause() instanceof Exception x ? x : e; }
        for (String s : TravelLevel.HELP.toString().split("\n")) if (!s.isEmpty()) tell(s);
        tell(command);
        out.print(TravelLevel.LOG);
        if (answer != null) out.println("answer " + answer);
        for (int i = 0; i < made.size(); i++) {
            Entity e = made.get(i);
            if (e instanceof net.minecraft.world.entity.item.FallingBlockEntity f && f.forceTickAfterTeleportToDuplicate) { out.println("double " + (i + 1)); f.forceTickAfterTeleportToDuplicate = false; }
            Entity n = now(e);
            if (n != null) made.set(i, n);
        }
        show("");
    }
    static Object call(Class<?> of, String name, Object on, Class<?>[] types, Object... args) throws Exception {
        Method m = of.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(on, args);
    }
    static void tick(Entity e) throws Exception { act("tick " + TravelLevel.label(e), () -> { call(Entity.class, "handlePortal", e, new Class<?>[0]); return null; }); }
    static void touch(Entity e, int d, BlockPos p) throws Exception {
        act("touch " + TravelLevel.label(e) + " " + TravelLevel.p3(p), () -> {
            BlockState s = L[d].getBlockState(p);
            call(net.minecraft.world.level.block.state.BlockBehaviour.BlockStateBase.class, "entityInside", s, new Class<?>[] {Level.class, BlockPos.class, Entity.class, InsideBlockEffectApplier.class, boolean.class}, L[d], p, e, InsideBlockEffectApplier.NOOP, true);
            return null;
        });
    }
}
