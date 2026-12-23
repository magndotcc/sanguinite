package mcentityfixtures;

import static mcentityfixtures.Travel.*;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.*;

/** The cases of each group: random surroundings, all kinds of entity, both directions, and what goes wrong. */
final class TravelCases {
    static final String[] KINDS = {"zombie", "pig", "cow", "item", "experience_orb", "minecart", "chest_minecart", "tnt_minecart", "oak_boat", "bamboo_chest_raft", "arrow", "snowball", "ender_pearl", "egg", "falling_block", "tnt", "fireball",
        "wither_skull", "armor_stand", "villager", "wandering_trader", "horse", "camel", "slime", "ghast", "end_crystal", "cushion", "wither", "ender_dragon", "creaking", "enderman", "chicken", "spider", "bat", "iron_golem", "ravager", "trident",
        "firework_rocket", "wind_charge", "strider", "squid", "shulker", "warden", "happy_ghast", "text_display", "interaction", "marker", "area_effect_cloud", "evoker_fangs", "ominous_item_spawner", "item_frame", "glow_item_frame", "leash_knot"};
    static final String[] GROUND = {"stone", "netherrack", "grass_block", "sand", "oak_leaves", "oak_slab[type=bottom]", "oak_slab[type=top]", "snow[layers=3]", "glass", "ice", "soul_sand", "farmland", "dirt_path", "obsidian", "end_stone", "oak_stairs"};
    static final String[] STUFF = {"stone", "short_grass", "water", "lava", "oak_fence", "torch", "oak_leaves", "white_carpet", "cobblestone_wall", "oak_trapdoor[open=true,facing=north]", "oak_trapdoor[half=top]", "ladder", "cactus", "bamboo", "scaffolding[distance=0]",
        "powder_snow", "oak_slab", "vine[east=true]", "chest", "pointed_dripstone", "anvil", "snow[layers=2]", "oak_door[half=lower]", "stone_stairs[half=top]", "sweet_berry_bush[age=3]", "cobweb", "soul_fire", "magma_block", "campfire", "wither_rose", "honey_block", "end_portal"};

    static double coord() { return switch (rng.below(5)) { case 0 -> rng.range(-300, 300); case 1 -> rng.below(200) - 100; case 2 -> rng.range(-3000, 3000); default -> rng.range(-60, 60); }; }
    static int low(int d) { return L[d].getMinY(); }
    static BlockPos at(double x, double y, double z) { return BlockPos.containing(x, y, z); }

    /** Ground of some sort within `r` blocks of a place, or none at all. */
    static int ground(int d, int cx, int cz, int r, int base) {
        int kind = rng.below(6), y = base + rng.below(20) - 10;
        String s = rng.pick(GROUND);
        if (kind == 0) return y;
        if (kind == 1) {
            // Rock with rooms in it.
            fill(d, cx - r, y - 6, cz - r, cx + r, y + 24, cz + r, "netherrack");
            for (int k = rng.below(5); k > 0; k--) {
                int x = cx - r + rng.below(2 * r), z = cz - r + rng.below(2 * r), h = y - 4 + rng.below(24);
                fill(d, x, h, z, x + 2 + rng.below(6), h + 2 + rng.below(6), z + 2 + rng.below(6), "air");
            }
            return y;
        }
        fill(d, cx - r, y - rng.below(3), cz - r, cx + r, y, cz + r, s);
        if (kind == 2) fill(d, cx - r, y + 1, cz - r, cx + r, y + 1 + rng.below(3), cz + r, rng.chance(0.7) ? "water" : "lava");
        if (kind >= 4) for (int k = 4 + rng.below(20); k > 0; k--) {
            int x = cx - r + rng.below(2 * r), z = cz - r + rng.below(2 * r);
            fill(d, x, y + 1, z, x + rng.below(5), y + 1 + rng.below(4), z + rng.below(5), rng.chance(0.5) ? rng.pick(GROUND) : rng.pick(STUFF));
        }
        return y;
    }

    /** A portal `w` by `h` with its lower corner at `p`, with a frame or without. */
    static void gate(int d, BlockPos p, boolean alongX, int w, int h, boolean frame) {
        Direction a = alongX ? Direction.EAST : Direction.SOUTH;
        BlockPos q = p.relative(a, w - 1).above(h - 1);
        if (frame) {
            BlockPos lo = p.relative(a, -1).below(), hi = p.relative(a, w).above(h);
            fill(d, lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ(), "obsidian");
        }
        fill(d, p.getX(), p.getY(), p.getZ(), q.getX(), q.getY(), q.getZ(), "nether_portal[axis=" + (alongX ? "x" : "z") + "]");
    }

    static Entity anyone(int d, double x, double y, double z) { return rng.chance(0.3) ? player(d, x, y, z) : spawn(d, rng.pick(KINDS), x, y, z); }

    /** Riders of all sorts on `e`, and on those. */
    static void riders(Entity e, int d, int depth) {
        if (depth == 0) return;
        for (int k = rng.below(3); k > 0; k--) {
            Entity r = rng.chance(0.4) ? player(d, e.getX(), e.getY(), e.getZ()) : spawn(d, rng.pick(new String[] {"zombie", "pig", "chicken", "item", "minecart", "arrow", "villager", "armor_stand"}), e.getX(), e.getY(), e.getZ());
            if (!r.startRiding(e, true, false)) continue;
            e.positionRider(r);
            if (rng.chance(0.3)) riders(r, d, depth - 1);
        }
    }
    /** Someone who looks through its eyes. */
    static void watcher(Entity e, int d) {
        if (!rng.chance(0.2)) return;
        ServerPlayer p = player(d, GameType.SPECTATOR, e.getX() + rng.below(3), e.getY(), e.getZ());
        RigLevel.put(ServerPlayer.class, "camera", p, e);
    }
    static void somewhere() {
        worldSpawn(Travel.at(rng.chance(0.85) ? 0 : rng.below(3), new BlockPos(rng.below(80) - 40, 50 + rng.below(40), rng.below(80) - 40), rng.chance(0.5) ? 0 : (float) rng.range(-180, 180), rng.chance(0.7) ? 0 : (float) rng.range(-90, 90)));
        ((TravelServer) FakeLevel.SERVER).respawns();
    }
    static void weather(int d) { if (rng.chance(0.2)) { L[d].raining = true; tell("rain " + d); } }
    static void aged(ServerPlayer p) {
        p.seenCredits = rng.chance(0.6);
        if (rng.chance(0.3)) RigLevel.put(ServerPlayer.class, "enteredNetherPosition", p, new Vec3(rng.range(-50, 50), 70, rng.range(-50, 50)));
    }

    // ---------------------------------------------------------------- Borders

    static String edges(WorldBorder b) { return Rig.d(b.getMinX()) + " " + Rig.d(b.getMinZ()) + " " + Rig.d(b.getMaxX()) + " " + Rig.d(b.getMaxZ()) + " " + TravelLevel.border(b) + " " + Rig.d(b.getLerpSpeed()); }

    static void borderCase(int i) throws Exception {
        WorldBorder b = new WorldBorder();
        b.setAbsoluteMaxSize(29999984);
        b.applyInitialSettings(0);
        for (int k = 0; k < 30; k++) {
            int what = rng.below(12);
            switch (what) {
                case 0, 1 -> { double s = rng.chance(0.2) ? 5.9999968E7 : rng.chance(0.2) ? 1 : rng.range(1, 400); b.setSize(s); tell("size " + Rig.d(s)); }
                case 2, 3 -> {
                    double from = rng.chance(0.6) ? b.getSize() : rng.range(1, 400), to = rng.chance(0.15) ? from : rng.range(1, 400);
                    long t = rng.chance(0.1) ? 0 : 1 + rng.below(30);
                    b.lerpSizeBetween(from, to, t, 0);
                    tell("move " + Rig.d(from) + " " + Rig.d(to) + " " + t);
                }
                case 4 -> { double x = rng.chance(0.1) ? 2.9999984E7 : coord(), z = coord(); b.setCenter(x, z); tell("center " + Rig.d(x) + " " + Rig.d(z)); }
                case 5 -> { int n = rng.below(40); b.setWarningTime(n); tell("warntime " + n); }
                case 6 -> { int n = rng.below(40); b.setWarningBlocks(n); tell("warnblocks " + n); }
                case 7 -> { double p = rng.unit(), s = rng.range(0, 8); b.setDamagePerBlock(p); b.setSafeZone(s); tell("hurts " + Rig.d(p) + " " + Rig.d(s)); }
                case 8 -> { WorldBorder.Settings s = new WorldBorder.Settings(b); b = new WorldBorder(s); b.setAbsoluteMaxSize(29999984); b.applyInitialSettings(0); tell("reload"); }
                default -> { b.tick(); tell("tick"); }
            }
            out.println(edges(b));
            double x = b.getCenterX() + rng.range(-1, 1) * b.getSize() * 0.6, z = b.getCenterZ() + rng.range(-1, 1) * b.getSize() * 0.6, w = rng.range(0.1, 4);
            if (rng.chance(0.2)) x = b.getMaxX();
            if (rng.chance(0.2)) z = b.getMinZ();
            AABB a = new AABB(x - w / 2, 0, z - w / 2, x + w / 2, 2, z + w / 2);
            BlockPos p = at(x, 0, z);
            Vec3 c = b.clampVec3ToBound(x, 3, z);
            // As `LivingEntity.baseTick` hurts those outside.
            float hurt = 0;
            if (!b.isWithinBounds(a)) {
                double dist = b.getDistanceToBorder(x, z) + b.getSafeZone();
                if (dist < 0.0) { double per = b.getDamagePerBlock(); if (per > 0.0) hurt = Math.max(1, net.minecraft.util.Mth.floor(-dist * per)); }
            }
            tell("ask " + Rig.d(x) + " " + Rig.d(z) + " " + Rig.d(w));
            out.println((b.isWithinBounds(x, z) ? 1 : 0) + " " + (b.isWithinBounds(p) ? 1 : 0) + " " + (b.isWithinBounds(new ChunkPos(p.getX() >> 4, p.getZ() >> 4)) ? 1 : 0) + " " + (b.isWithinBounds(a) ? 1 : 0) + " " + TravelLevel.d3(c) + " " + Rig.d(b.getDistanceToBorder(x, z)) + " " + Rig.f(hurt));
        }
    }

    // ---------------------------------------------------------------- Nether portals

    static void netherCase(int i) throws Exception {
        int from = i % 2, to = 1 - from;
        double scale = from == 0 ? 0.125 : 8;
        double x = coord(), z = coord();
        int y = rng.chance(0.1) ? low(from) + 2 + rng.below(4) : rng.chance(0.1) ? (from == 0 ? 310 : 250) + rng.below(4) : 40 + rng.below(80);
        boolean alongX = rng.chance(0.5);
        BlockPos p = at(x, y, z);
        int w = rng.chance(0.6) ? 2 : 1 + rng.below(6), h = rng.chance(0.6) ? 3 : 1 + rng.below(6);
        gate(from, p, alongX, w, h, true);
        if (rng.chance(0.1)) put(from, p.relative(alongX ? Direction.EAST : Direction.SOUTH, rng.below(w)).above(rng.below(h)), Blocks.AIR.defaultBlockState());
        int tx = (int) Math.floor(p.getX() * scale), tz = (int) Math.floor(p.getZ() * scale);
        if (rng.chance(0.25)) {
            border(to, tx + rng.range(-20, 20), tz + rng.range(-20, 20), rng.range(4, 90));
        }
        int g = ground(to, tx, tz, 10 + rng.below(14), rng.chance(0.1) ? 240 : rng.chance(0.1) ? 4 : 60);
        // Portals there, near and far, whole and in ruins.
        int far = to == 1 ? 16 : 128;
        for (int k = rng.chance(0.5) ? 0 : 1 + rng.below(4); k > 0; k--) {
            int reach = rng.chance(0.5) ? 14 : far + 2;
            BlockPos q = new BlockPos(tx - reach + rng.below(2 * reach), Math.max(low(to) + 2, Math.min(L[to].getMaxY() - 8, y - 20 + rng.below(40))), tz - reach + rng.below(2 * reach));
            gate(to, q, rng.chance(0.5), rng.chance(0.5) ? 2 : 1 + rng.below(5), rng.chance(0.5) ? 3 : 1 + rng.below(5), rng.chance(0.8));
            if (rng.chance(0.4)) for (int n = rng.below(4); n > 0; n--) put(to, q.offset(rng.below(3) - 1, rng.below(3), rng.below(3) - 1), state(rng.pick(STUFF)));
        }
        somewhere();
        weather(to);
        double sideways = rng.range(-0.7, w + 0.7), across = rng.range(-0.3, 1.3), up = rng.chance(0.5) ? 0 : rng.range(-0.5, h);
        Entity e = anyone(from, p.getX() + (alongX ? sideways : across), y + up, p.getZ() + (alongX ? across : sideways));
        if (rng.chance(0.3)) riders(e, from, 2);
        watcher(e, from);
        for (Entity m : made) if (m instanceof ServerPlayer s) aged(s);
        BlockPos entry = p.relative(alongX ? Direction.EAST : Direction.SOUTH, rng.below(w)).above(rng.below(h));
        contact(e, "nether_portal", entry, 1000);
        start();
        tick(now(e));
        // And back.
        Entity n = now(e);
        if (n != null && n.isAlive() && rng.chance(0.5)) back(n);
    }
    static void contact(Entity e, String portal, BlockPos entry, int time) {
        PortalProcessor c = new PortalProcessor((net.minecraft.world.level.block.Portal) state(portal).getBlock(), entry);
        RigLevel.put(PortalProcessor.class, "portalTime", c, time);
        e.portalProcess = c;
        e.setPortalCooldown(0);
    }
    /** From the portal it came out of. */
    static void back(Entity e) throws Exception {
        int d = TravelLevel.dim(e.level());
        BlockPos p = e.blockPosition();
        if (!L[d].getBlockState(p).is(Blocks.NETHER_PORTAL)) return;
        act("ready " + TravelLevel.label(e) + " 0 " + TravelLevel.p3(p), () -> { contact(e, "nether_portal", p, 1000); return null; });
        tick(e);
    }

    // ---------------------------------------------------------------- Waiting in portals

    static void contactCase(int i) throws Exception {
        int d = rng.below(3);
        String[] names = {"nether_portal", "end_portal", "end_gateway"};
        int which = rng.chance(0.6) ? 0 : rng.below(3);
        BlockPos p = new BlockPos(rng.below(20), 70, rng.below(20));
        put(d, p, state(names[which]));
        BlockPos other = p.above();
        int second = rng.chance(0.7) ? which : rng.below(3);
        put(d, other, state(names[second]));
        for (var t : L[d].tiles.values()) if (rng.chance(0.5)) ((TheEndGatewayBlockEntity) t).setExitPosition(new BlockPos(rng.below(20), 70 + rng.below(9), rng.below(20)), rng.chance(0.5));
        if (rng.chance(0.6)) rule(GameRules.PLAYERS_NETHER_PORTAL_DEFAULT_DELAY, rng.below(12));
        if (rng.chance(0.4)) rule(GameRules.PLAYERS_NETHER_PORTAL_CREATIVE_DELAY, rng.below(4));
        if (rng.chance(0.2)) rule(GameRules.ALLOW_ENTERING_NETHER_USING_PORTALS, false);
        somewhere();
        Entity e = rng.chance(0.6) ? player(d, p.getX() + 0.5, 70, p.getZ() + 0.5) : anyone(d, p.getX() + 0.5, 70, p.getZ() + 0.5);
        if (rng.chance(0.3)) riders(e, d, 1);
        if (rng.chance(0.15)) { Entity v = spawn(d, "minecart", p.getX(), 70, p.getZ()); if (e.startRiding(v, true, false)) v.positionRider(e); }
        for (Entity m : made) if (m instanceof ServerPlayer s) aged(s);
        if (rng.chance(0.4)) e.setPortalCooldown(rng.below(12));
        if (e instanceof ServerPlayer s && rng.chance(0.1)) RigLevel.put(ServerPlayer.class, "isChangingDimension", s, true);
        start();
        double stay = rng.chance(0.5) ? 1 : 0.7;
        for (int k = 0; k < 14; k++) {
            Entity n = now(e);
            if (n == null || TravelLevel.dim(n.level()) != d) break;
            if (rng.chance(stay)) { BlockPos q = rng.chance(0.5) ? p : other; touch(n, d, q); }
            n = now(e);
            if (n == null) break;
            tick(n);
        }
    }

    // ---------------------------------------------------------------- The End

    static void endCase(int i) throws Exception {
        boolean home = i % 2 == 1;
        int d = home ? 2 : rng.chance(0.8) ? 0 : 1;
        if (!home && rng.chance(0.7)) for (int k = rng.below(12); k > 0; k--) {
            int x = 96 + rng.below(8), y = 46 + rng.below(8), z = rng.below(8) - 4;
            fill(2, x, y, z, x + rng.below(3), y + rng.below(3), z + rng.below(3), rng.chance(0.4) ? "obsidian" : rng.pick(STUFF));
        }
        somewhere();
        if (home) homes();
        weather(home ? 0 : 2);
        Entity e = anyone(d, rng.range(-20, 20), 70, rng.range(-20, 20));
        if (rng.chance(0.4)) riders(e, d, 2);
        watcher(e, d);
        for (Entity m : made) if (m instanceof ServerPlayer s) { aged(s); if (home && rng.chance(0.6)) own(s); effects(s); }
        if (e instanceof ThrownEnderpearl t && rng.chance(0.7)) { ServerPlayer o = player(d, 0, 70, 0); aged(o); t.setOwner(o); }
        contact(e, "end_portal", e.blockPosition(), rng.below(3));
        start();
        if (e instanceof ThrownEnderpearl t) tell("owner 1 " + TravelLevel.label(t.getOwner()));
        tick(now(e));
    }
    /** Ground around the world's spawn point. */
    static void homes() {
        var s = TravelLevel.spawn;
        int d = TravelLevel.dim(s.dimension());
        if (rng.chance(0.15)) border(d, coord(), coord(), rng.range(2, 60));
        ((TravelServer) FakeLevel.SERVER).respawns();
        var t = L[0].getRespawnData();
        ground(d, t.pos().getX(), t.pos().getZ(), 12, 60);
        if (rng.chance(0.5)) rule(GameRules.RESPAWN_RADIUS, rng.below(12));
    }

    // ---------------------------------------------------------------- Gateways

    static void gatewayCase(int i) throws Exception {
        int d = rng.chance(0.95) ? 2 : 0;
        double a = rng.range(0, 7);
        BlockPos p = rng.chance(0.7) ? at(96 * Math.cos(a), 75, 96 * Math.sin(a)) : new BlockPos(rng.below(3000) - 1500, 60 + rng.below(20), rng.below(3000) - 1500);
        put(d, p, state("end_gateway"));
        var g = (TheEndGatewayBlockEntity) L[d].tiles.get(p);
        if (rng.chance(0.4)) {
            BlockPos exit = new BlockPos(rng.below(200) - 100, 60 + rng.below(20), rng.below(200) - 100);
            g.setExitPosition(exit, rng.chance(0.4));
            if (rng.chance(0.7)) for (int k = rng.below(12); k > 0; k--) put(d, exit.getX() + rng.below(13) - 6, exit.getY() - 8 + rng.below(16), exit.getZ() + rng.below(13) - 6, rng.chance(0.7) ? rng.pick(GROUND) : rng.pick(STUFF));
            if (rng.chance(0.2)) put(d, exit.getX(), exit.getY() + rng.below(6), exit.getZ(), "bedrock");
        } else if (d == 2) {
            // Islands along the way.
            Vec3 way = new Vec3(p.getX(), 0, p.getZ()).normalize();
            for (int k = rng.below(6); k > 0; k--) {
                Vec3 c = way.scale(rng.range(700, 1300));
                int x = (int) c.x, z = (int) c.z, y = rng.chance(0.3) ? 15 - rng.below(3) : 20 + rng.below(60), r = 2 + rng.below(12);
                fill(2, x - r, y - rng.below(4), z - r, x + r, y, z + r, rng.chance(0.8) ? "end_stone" : "chorus_flower");
                if (rng.chance(0.4)) fill(2, x - r, y + 1 + rng.below(3), z - r, x + r, y + 1 + rng.below(3), z + r, rng.pick(STUFF));
                if (rng.chance(0.2)) put(2, x, 250, z, "stone");
            }
        }
        Entity e = anyone(d, p.getX() + rng.unit(), p.getY(), p.getZ() + rng.unit());
        if (rng.chance(0.3)) riders(e, d, 2);
        start();
        touch(now(e), d, p);
        tick(now(e));
        if (rng.chance(0.3)) { touch(now(e), d, p); tick(now(e)); }
    }

    // ---------------------------------------------------------------- Teleporting

    static void teleportCase(int i) throws Exception {
        int d = rng.below(3), to = rng.chance(0.5) ? d : rng.below(3);
        for (int k = 0; k < 3; k++) weather(k);
        somewhere();
        if (rng.chance(0.3)) border(to, coord(), coord(), rng.range(1, 900));
        Entity e = anyone(d, coord(), 70, coord());
        if (rng.chance(0.6)) riders(e, d, 3);
        if (rng.chance(0.3)) { Entity v = spawn(d, rng.pick(new String[] {"minecart", "oak_boat", "pig", "horse"}), e.getX(), e.getY(), e.getZ()); if (e.startRiding(v, true, false)) v.positionRider(e); }
        watcher(e, d);
        for (Entity m : List.copyOf(made)) { if (m instanceof ServerPlayer s) aged(s); effects(m); }
        start();
        Vec3 pos = rng.chance(0.3) ? new Vec3(0, 0, 0) : new Vec3(coord(), rng.range(0, 200), coord()), speed = rng.chance(0.5) ? Vec3.ZERO : new Vec3(rng.range(-1, 1), rng.range(-1, 1), rng.range(-1, 1));
        float yaw = (float) rng.range(-400, 400), pitch = (float) rng.range(-120, 120);
        int rel = rng.chance(0.3) ? 0 : rng.chance(0.5) ? rng.below(512) : rng.pick(new Integer[] {24, 480, 504, 496, 511, 31});
        Entity who = rng.chance(0.85) ? now(e) : now(made.get(rng.below(made.size())));
        String m = TravelLevel.d3(pos) + " " + TravelLevel.d3(speed) + " " + Rig.f(yaw) + " " + Rig.f(pitch) + " " + rel;
        Set<Relative> set = Relative.unpack(rel);
        int how = rng.below(10);
        if (how < 6) {
            boolean missing = rng.chance(0.1), sound = rng.chance(0.5), ticket = rng.chance(0.5);
            var after = TeleportTransition.DO_NOTHING;
            if (sound) after = after.then(TeleportTransition.PLAY_PORTAL_SOUND);
            if (ticket) after = after.then(TeleportTransition.PLACE_PORTAL_TICKET);
            var t = new TeleportTransition(L[to], pos, speed, yaw, pitch, missing, false, set, after);
            act("teleport " + TravelLevel.label(who) + " " + to + " " + m + " " + (missing ? 1 : 0) + " " + (sound ? 1 : 0) + " " + (ticket ? 1 : 0), () -> TravelLevel.label(who.teleport(t)));
        } else if (how < 9) {
            boolean eyes = rng.chance(0.7);
            act("send " + TravelLevel.label(who) + " " + to + " " + m + " " + (eyes ? 1 : 0), () -> who.teleportTo(L[to], pos.x, pos.y, pos.z, set, yaw, pitch, eyes));
        } else act("hop " + TravelLevel.label(who) + " " + TravelLevel.d3(pos), () -> { who.teleportTo(pos.x, pos.y, pos.z); return null; });
    }

    // ---------------------------------------------------------------- Beds, anchors, spawn points

    /** A bed, an anchor or something else at `p`, among other blocks. */
    static void home(int d, BlockPos p) {
        int r = 3;
        if (rng.chance(0.85)) fill(d, p.getX() - r, p.getY() - 1, p.getZ() - r, p.getX() + r, p.getY() - 1, p.getZ() + r, rng.pick(GROUND));
        double much = rng.unit() * 0.9;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 2; y++) if (rng.chance(much * 0.6)) put(d, p.getX() + x, p.getY() + y, p.getZ() + z, rng.chance(0.4) ? rng.pick(GROUND) : rng.pick(STUFF));
        Direction f = Direction.from2DDataValue(rng.below(4));
        switch (rng.below(10)) {
            case 0, 1, 2, 3 -> {
                String bed = rng.chance(0.85) ? "red_bed" : strawBed();
                bed(d, p, f, bed);
                if (rng.chance(0.3)) bed(d, p.below(), rng.chance(0.7) ? f : f.getClockWise(), "red_bed");
                if (rng.chance(0.2)) bed(d, p.above(), f, "blue_bed");
            }
            case 4, 5, 6, 7 -> put(d, p, state("respawn_anchor[charges=" + rng.below(5) + "]"));
            case 8 -> put(d, p, state(rng.pick(new String[] {"oak_sign", "stone_pressure_plate", "white_banner", "oak_wall_hanging_sign", "light_weighted_pressure_plate", "short_grass", "water", "stone"})));
            default -> {}
        }
    }
    static String strawBed() {
        for (Block b : BuiltInRegistries.BLOCK) if (b.getClass().getSimpleName().contains("StrawBed")) return BuiltInRegistries.BLOCK.getKey(b).toString();
        throw new IllegalStateException("no straw bed");
    }
    static void bed(int d, BlockPos p, Direction f, String name) {
        put(d, p.relative(f.getOpposite()), state(name + "[part=foot,facing=" + f.getName() + "]"));
        put(d, p, state(name + "[part=head,facing=" + f.getName() + "]"));
    }
    static ServerPlayer.RespawnConfig own(ServerPlayer p) {
        int d = rng.chance(0.5) ? 0 : rng.below(3);
        BlockPos at = new BlockPos(rng.below(60) - 30, 90 + rng.below(20), rng.below(60) - 30);
        home(d, at);
        if (rng.chance(0.1)) border(d, at.getX() + rng.range(-3, 3), at.getZ() + rng.range(-3, 3), rng.range(1, 8));
        var c = new ServerPlayer.RespawnConfig(Travel.at(d, at, (float) rng.range(-180, 180), (float) rng.range(-90, 90)), rng.chance(0.3));
        p.setRespawnPosition(c, false);
        return c;
    }
    static void dark(int d) { if (rng.chance(0.5)) { L[d].dark = 8; tell("dark " + d); } }

    static void standCase(int i) throws Exception {
        ServerPlayer p = player(0, 0, 70, 0);
        dark(0);
        var c = own(p);
        start();
        boolean use = rng.chance(0.5);
        Method m = ServerPlayer.class.getDeclaredMethod("findRespawnAndUseSpawnBlock", ServerLevel.class, ServerPlayer.RespawnConfig.class, boolean.class);
        m.setAccessible(true);
        act("own 1 " + (use ? 1 : 0), () -> {
            Optional<?> o = (Optional<?>) m.invoke(null, FakeLevel.SERVER.getLevel(c.respawnData().dimension()), c, use);
            if (o.isEmpty()) return "none";
            Object r = o.get();
            Vec3 v = (Vec3) part(r, "position");
            return TravelLevel.d3(v) + " " + Rig.f((Float) part(r, "yaw")) + " " + Rig.f((Float) part(r, "pitch"));
        });
    }
    static Object part(Object r, String name) throws Exception { Method m = r.getClass().getDeclaredMethod(name); m.setAccessible(true); return m.invoke(r); }

    static void columns(int d, int cx, int cz, int r, double share) {
        for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) if (rng.chance(share)) {
            int y = 58 + rng.below(12);
            fill(d, x, y - 1, z, x, y, z, rng.pick(GROUND));
            if (rng.chance(0.4)) put(d, x, y + 1 + rng.below(2), z, rng.pick(STUFF));
        }
    }

    static void spawnCase(int i) throws Exception {
        TravelLevel.mode = GameType.byId(rng.chance(0.75) ? rng.below(2) : rng.below(4));
        TravelLevel.spawnHeight = rng.chance(0.8) ? 64 : rng.chance(0.5) ? -65 : 61;
        tell("mode " + TravelLevel.mode.getId() + " " + TravelLevel.spawnHeight);
        int d = rng.chance(0.75) ? 0 : 1 + rng.below(2);
        if (i % 4 == 3) {
            // A new world.
            TravelLevel.origin = new ChunkPos(rng.below(5) - 2, rng.below(5) - 2);
            int cx = TravelLevel.origin.x() + rng.below(9) - 4, cz = TravelLevel.origin.z() + rng.below(9) - 4;
            if (rng.chance(0.8)) columns(d, cx * 16 + rng.below(16), cz * 16 + rng.below(16), rng.below(3), 0.5);
            if (rng.chance(0.5)) fill(d, TravelLevel.origin.x() * 16, 50, TravelLevel.origin.z() * 16, TravelLevel.origin.x() * 16 + 15, 52 + rng.below(9), TravelLevel.origin.z() * 16 + 15, "water");
            start();
            Method m = MinecraftServer.class.getDeclaredMethod("setInitialSpawn", ServerLevel.class, net.minecraft.world.level.storage.ServerLevelData.class, boolean.class, boolean.class, net.minecraft.server.level.progress.LevelLoadListener.class);
            m.setAccessible(true);
            Object quiet = TravelServer.proxy(net.minecraft.server.level.progress.LevelLoadListener.class, (n, a) -> null);
            act("first " + d + " " + TravelLevel.origin.x() + " " + TravelLevel.origin.z(), () -> { m.invoke(null, L[d], TravelServer.levelData(), false, false, quiet); return TravelLevel.data(TravelLevel.spawn); });
            return;
        }
        if (rng.chance(0.6)) rule(GameRules.RESPAWN_RADIUS, rng.below(20));
        BlockPos p = new BlockPos(rng.below(60) - 30, 58 + rng.below(12), rng.below(60) - 30);
        if (rng.chance(0.25)) border(d, p.getX() + rng.range(-6, 6), p.getZ() + rng.range(-6, 6), rng.range(1, 30));
        if (rng.chance(0.4)) ground(d, p.getX(), p.getZ(), 14, 60);
        else columns(d, p.getX(), p.getZ(), 12, rng.chance(0.5) ? 0.03 : 0.3);
        if (rng.chance(0.3)) for (int k = 0; k < 4; k++) spawn(d, rng.pick(new String[] {"oak_boat", "shulker", "pig", "happy_ghast"}), p.getX() + rng.range(-4, 4), 60 + rng.below(10), p.getZ() + rng.range(-4, 4));
        start();
        act("find " + d + " " + TravelLevel.p3(p), () -> TravelLevel.d3(PlayerSpawnFinder.findSpawn(L[d], p).get()));
    }

    // ---------------------------------------------------------------- Respawning

    static void respawnCase(int i) throws Exception {
        int d = rng.below(3);
        somewhere();
        homes();
        for (int k = 0; k < 3; k++) { weather(k); dark(k); }
        ServerPlayer p = player(d, coord(), 70, coord());
        aged(p);
        effects(p);
        if (rng.chance(0.6)) own(p);
        if (rng.chance(0.3)) rule(GameRules.KEEP_INVENTORY, true);
        p.experienceLevel = 7;
        p.getFoodData().setFoodLevel(5);
        if (rng.chance(0.2)) { Entity v = spawn(d, "minecart", p.getX(), 70, p.getZ()); if (p.startRiding(v, true, false)) v.positionRider(p); }
        p.wonGame = rng.chance(0.4);
        if (!rng.chance(0.1)) p.setHealth(p.wonGame && rng.chance(0.5) ? 20 : 0);
        float health = p.getHealth();
        if (p.wonGame && rng.chance(0.7)) { p.level().removePlayerImmediately(p, Entity.RemovalReason.CHANGED_DIMENSION); }
        start();
        // `PERFORM_RESPAWN` of `handleClientCommand`, without its thread check.
        act("again 1 " + Rig.f(health), () -> {
            var list = ((TravelServer) FakeLevel.SERVER).list;
            var net = (TravelLevel.Net) p.connection;
            ServerPlayer n;
            boolean won = p.wonGame;
            if (won) {
                p.wonGame = false;
                n = list.respawn(p, true, Entity.RemovalReason.CHANGED_DIMENSION);
            } else {
                if (p.getHealth() > 0.0F) return "no";
                n = list.respawn(p, false, Entity.RemovalReason.KILLED);
            }
            TravelLevel.HELP.append("fresh ").append(Rig.f(n.getYHeadRot())).append('\n');
            net.player = n;
            net.resetPosition();
            if (won) CriteriaTriggers.CHANGED_DIMENSION.trigger(n, Level.END, Level.OVERWORLD);
            return (won ? "end " : "death ") + n.experienceLevel + " " + n.getFoodData().getFoodLevel();
        });
    }

    // ---------------------------------------------------------------- Hops

    static void hopCase(int i) throws Exception {
        int d = rng.below(3);
        double x = rng.range(-40, 40), z = rng.range(-40, 40);
        int y = rng.chance(0.1) ? low(d) + rng.below(6) : 60 + rng.below(20);
        if (rng.chance(0.2)) border(d, x + rng.range(-8, 8), z + rng.range(-8, 8), rng.range(1, 24));
        ground(d, (int) x, (int) z, 9, y - 2);
        if (rng.chance(0.4)) columns(d, (int) x, (int) z, 8, 0.15);
        if (rng.chance(0.1)) gone(d, (int) x >> 4, (int) z >> 4);
        Entity e = rng.chance(0.4) ? player(d, x, y, z) : spawn(d, rng.pick(new String[] {"enderman", "fox", "cat", "zombie", "villager", "ravager", "cow"}), x, y, z);
        if (rng.chance(0.2)) { Entity v = spawn(d, "minecart", x, y, z); if (e.startRiding(v, true, false)) v.positionRider(e); }
        else if (rng.chance(0.1)) riders(e, d, 1);
        if (rng.chance(0.3)) for (int k = 0; k < 3; k++) spawn(d, rng.pick(new String[] {"oak_boat", "shulker", "happy_ghast"}), x + rng.range(-5, 5), y + rng.range(-3, 3), z + rng.range(-5, 5));
        e.setSilent(rng.chance(0.1));
        start();
        LivingEntity l = (LivingEntity) e;
        if (i % 2 == 0) {
            float wide = rng.chance(0.7) ? 16 : (float) rng.range(1, 40);
            boolean trail = rng.chance(0.4);
            var how = consume(wide, trail);
            long seed = rng.next() & 0xffffffffL;
            e.getRandom().setSeed(seed);
            tell("random 1 " + seed);
            act("chorus 1 " + Rig.f(wide) + " " + (trail ? 1 : 0), () -> how.apply(L[d], net.minecraft.world.item.ItemStack.EMPTY, l) ? 1 : 0);
        } else {
            Vec3 to = new Vec3(x + rng.range(-9, 9), y + rng.range(-3, 12), z + rng.range(-9, 9));
            int tag = rng.below(3);
            boolean show = rng.chance(0.5);
            var tags = List.of(net.minecraft.tags.BlockTags.ENDERMAN_DOES_NOT_TELEPORT_TO, net.minecraft.tags.BlockTags.CAT_DOES_NOT_TELEPORT_TO, net.minecraft.tags.BlockTags.CONSUMABLE_DOES_NOT_TELEPORT_TO);
            act("random_hop 1 " + TravelLevel.d3(to) + " " + (show ? 1 : 0) + " " + tag, () -> l.randomTeleport(to.x, to.y, to.z, show, tags.get(tag)) ? 1 : 0);
        }
    }
    static net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect consume(float wide, boolean trail) throws Exception {
        for (Constructor<?> c : net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect.class.getDeclaredConstructors()) {
            c.setAccessible(true);
            if (c.getParameterCount() == 2) return (net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect) c.newInstance(wide, trail);
        }
        throw new IllegalStateException("constructor");
    }

    // ---------------------------------------------------------------- Pearls

    static void pearlCase(int i) throws Exception {
        int d = rng.below(3), od = rng.chance(0.6) ? d : rng.below(3);
        if (rng.chance(0.2)) rule(GameRules.ENDER_PEARLS_VANISH_ON_DEATH, false);
        if (rng.chance(0.1)) rule(GameRules.SPAWN_MONSTERS, false);
        somewhere();
        Entity o = rng.chance(0.75) ? player(od, coord(), 70, coord()) : spawn(od, rng.pick(new String[] {"zombie", "cow", "enderman", "wither"}), coord(), 70, coord());
        if (o instanceof ServerPlayer s) aged(s);
        ThrownEnderpearl p = (ThrownEnderpearl) spawn(d, "ender_pearl", coord(), 80, coord());
        if (rng.chance(0.9)) p.setOwner(o);
        if (rng.chance(0.3)) { Entity v = spawn(od, "minecart", o.getX(), o.getY(), o.getZ()); if (o.startRiding(v, true, false)) v.positionRider(o); }
        if (o instanceof LivingEntity l && rng.chance(0.2)) { l.setHealth(0); if (rng.chance(0.3) && l instanceof ServerPlayer s) s.wonGame = true; }
        if (o instanceof LivingEntity l && rng.chance(0.1)) l.setSleepingPos(BlockPos.ZERO);
        if (rng.chance(0.4)) p.setPortalCooldown(1 + rng.below(3));
        int po = TravelLevel.label(p);
        start();
        tell("owner " + po + " " + TravelLevel.label(p.getOwner()));
        if (i % 2 == 0) {
            Vec3 old = new Vec3(p.getX() + rng.range(-1, 1), p.getY() + rng.range(0, 1), p.getZ() + rng.range(-1, 1));
            p.setOldPosAndRot(old, 0, 0);
            // Few seeds bring an endermite: some of those that do.
            long seed = rng.next() & 0xffffffffL;
            boolean want = rng.chance(0.2);
            for (;; seed++) {
                p.getRandom().setSeed(seed);
                for (int k = 0; k < 32; k++) { p.getRandom().nextDouble(); p.getRandom().nextGaussian(); p.getRandom().nextGaussian(); }
                if (!want || p.getRandom().nextFloat() < 0.05F) break;
            }
            p.getRandom().setSeed(seed);
            tell("random " + po + " " + seed);
            act("lands " + po + " " + TravelLevel.d3(old), () -> {
                int n = L[od].entities.size();
                call(ThrownEnderpearl.class, "onHit", p, new Class<?>[] {HitResult.class}, BlockHitResult.miss(old, Direction.UP, BlockPos.containing(old)));
                Entity mite = L[TravelLevel.dim(o.level())].entities.stream().filter(e -> TravelLevel.label(e) == 0).findFirst().orElse(null);
                return mite == null ? "-" : "mite " + TravelLevel.dim(mite.level()) + " " + TravelLevel.d3(mite.position());
            });
            return;
        }
        if (o instanceof LivingEntity && rng.chance(0.3)) act("nothing", () -> null);
        long left = rng.below(4);
        for (int k = 0; k < 3; k++) {
            RigLevel.put(ThrownEnderpearl.class, "ticketTimer", p, left);
            Vec3 before = p.position();
            // `tick` with a flight of its own: through the air, sometimes into the next chunk.
            p.setDeltaMovement(rng.range(-9, 9), 0, rng.range(-9, 9));
            boolean[] lives = new boolean[1];
            String command = "flies " + po + " " + left + " ";
            TravelLevel.LOG.setLength(0);
            TravelLevel.HELP.setLength(0);
            p.tick();
            String log = TravelLevel.LOG.toString();
            boolean on = p.isAlive();
            tell(command + TravelLevel.d3(before) + " " + TravelLevel.d3(p.position()));
            out.print(log);
            out.println("answer " + (on ? "flies " + RigLevel.get(ThrownEnderpearl.class, "ticketTimer", p) : "vanishes"));
            if (!on) break;
            left = Math.max(0, (Long) RigLevel.get(ThrownEnderpearl.class, "ticketTimer", p)) % (1 + rng.below(4));
        }
    }

    // ---------------------------------------------------------------- Spreading

    static void spreadCase(int i) throws Exception {
        int d = rng.below(3), n = 1 + rng.below(7);
        float x = (float) rng.range(-100, 100), z = (float) rng.range(-100, 100), range = (float) rng.range(1, 30), apart = (float) (rng.chance(0.03) ? rng.range(5, 60) : rng.range(0, range / 6));
        int kind = rng.chance(0.03) ? 3 : 0, r = (int) range + 2;
        if (kind < 3) {
            fill(d, (int) x - r, 60, (int) z - r, (int) x + r, 60 + rng.below(4), (int) z + r, rng.pick(GROUND));
            for (int k = rng.below(12); k > 0; k--) { int a = (int) x - r + rng.below(2 * r), b = (int) z - r + rng.below(2 * r); fill(d, a, 60, b, a + rng.below(r), 65 + rng.below(3), b + rng.below(r), rng.pick(STUFF)); }
        }
        var sb = FakeLevel.SCOREBOARD;
        @SuppressWarnings("unchecked") Map<String, Object> teams = (Map<String, Object>) RigLevel.get(net.minecraft.world.scores.Scoreboard.class, "teamsByPlayer", sb);
        teams.clear();
        Object[] made3 = {FakeLevel.allocate2(net.minecraft.world.scores.PlayerTeam.class), FakeLevel.allocate2(net.minecraft.world.scores.PlayerTeam.class)};
        StringBuilder who = new StringBuilder();
        List<Entity> all = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            Entity e = rng.chance(0.6) ? player(d, x, 70, z) : spawn(d, rng.pick(new String[] {"zombie", "pig", "minecart"}), x, 70, z);
            int t = rng.below(3) - 1;
            if (t >= 0) teams.put(e.getScoreboardName(), made3[t]);
            who.append(' ').append(e instanceof Player ? t : -1);
            all.add(e);
        }
        int max = rng.chance(0.6) ? L[d].getMaxY() + 1 : rng.chance(0.2) ? low(d) - 1 : 58 + rng.below(12);
        boolean byTeam = rng.chance(0.4);
        start();
        var src = (net.minecraft.commands.CommandSourceStack) FakeLevel.allocate2(net.minecraft.commands.CommandSourceStack.class);
        RigLevel.put(net.minecraft.commands.CommandSourceStack.class, "level", src, L[d]);
        String[] said = {""};
        RigLevel.put(net.minecraft.commands.CommandSourceStack.class, "silent", src, false);
        RigLevel.put(net.minecraft.commands.CommandSourceStack.class, "source", src, new net.minecraft.commands.CommandSource() {
            @Override public void sendSystemMessage(net.minecraft.network.chat.Component c) { var t = (net.minecraft.network.chat.contents.TranslatableContents) c.getContents(); said[0] = t.getArgs()[0] + " " + t.getArgs()[3]; }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        });
        Method m = net.minecraft.server.commands.SpreadPlayersCommand.class.getDeclaredMethod("spreadPlayers", net.minecraft.commands.CommandSourceStack.class, Vec2.class, float.class, float.class, int.class, boolean.class, Collection.class);
        m.setAccessible(true);
        act("spread " + d + " " + Rig.f(x) + " " + Rig.f(z) + " " + Rig.f(apart) + " " + Rig.f(range) + " " + max + " " + (byTeam ? 1 : 0) + who, () -> {
            try { m.invoke(null, src, new Vec2(x, z), apart, range, max, byTeam, all); return said[0]; }
            catch (InvocationTargetException e) {
                if (!(e.getCause() instanceof com.mojang.brigadier.exceptions.CommandSyntaxException c)) throw e;
                var t = (net.minecraft.network.chat.contents.TranslatableContents) ((net.minecraft.network.chat.Component) c.getRawMessage()).getContents();
                return t.getKey().endsWith("height") ? "low " + t.getArgs()[1] : "crowded " + t.getArgs()[0] + " " + t.getArgs()[t.getArgs().length - 1];
            }
        });
    }

    // ---------------------------------------------------------------- Beds

    static void sleepCase(int i) throws Exception {
        int d = rng.chance(0.85) ? 0 : 1 + rng.below(2);
        dark(d);
        BlockPos p = new BlockPos(rng.below(20) - 10, 70, rng.below(20) - 10);
        Direction f = Direction.from2DDataValue(rng.below(4));
        String name = rng.chance(0.8) ? "red_bed" : strawBed();
        for (int k = rng.below(4); k > 0; k--) put(d, p.offset(rng.below(3) - 1, rng.below(3), rng.below(3) - 1), state(rng.chance(0.5) ? rng.pick(GROUND) : rng.pick(STUFF)));
        if (rng.chance(0.6)) fill(d, p.getX() - 3, 69, p.getZ() - 3, p.getX() + 3, 69, p.getZ() + 3, "stone");
        bed(d, p, f, name);
        double far = rng.chance(0.7) ? 3 : 5;
        ServerPlayer s = player(d, rng.chance(0.5) ? GameType.SURVIVAL : GameType.byId(rng.below(3)), p.getX() + 0.5 + rng.range(-far, far), 70 + rng.range(-2.2, 2.2), p.getZ() + 0.5 + rng.range(-far, far));
        if (rng.chance(0.3)) s.setRespawnPosition(new ServerPlayer.RespawnConfig(Travel.at(d, rng.chance(0.6) ? p : p.above(), 1, 2), rng.chance(0.5)), false);
        if (rng.chance(0.05)) s.setHealth(0);
        if (rng.chance(0.3)) spawn(d, rng.pick(new String[] {"zombie", "creeper", "pig", "zombified_piglin", "enderman"}), p.getX() + rng.range(-10, 10), 70 + rng.range(-7, 7), p.getZ() + rng.range(-10, 10));
        start();
        for (Entity e : made) if (e instanceof net.minecraft.world.entity.monster.Monster m && m.isPreventingPlayerRest(L[d], s)) tell("monster " + TravelLevel.label(e));
        BlockState b = L[d].getBlockState(p);
        AbstractBedBlock block = (AbstractBedBlock) b.getBlock();
        Method g = AbstractBedBlock.class.getDeclaredMethod("getBedRule", Level.class, BlockPos.class);
        g.setAccessible(true);
        BedRule rule = (BedRule) g.invoke(block, L[d], p);
        TravelLevel.LOG.setLength(0);
        var r = s.startSleepInBed(block, b, rule, p);
        String log = TravelLevel.LOG.toString();
        var why = r.left().orElse(null);
        tell("lie 1 " + TravelLevel.p3(p));
        for (String line : log.split("\n")) if (line.endsWith("chat")) out.println(line);
        out.println("answer " + (why == null ? "sleeps" : why == Player.BedSleepingProblem.TOO_FAR_AWAY ? "far" : why == Player.BedSleepingProblem.OBSTRUCTED ? "blocked" : why == Player.BedSleepingProblem.NOT_SAFE ? "unsafe" : why == Player.BedSleepingProblem.OTHER_PROBLEM ? "other" : "not now"));
        var own = s.getRespawnConfig();
        out.println("own " + (own == null ? "-" : TravelLevel.data(own.respawnData()) + " " + (own.forced() ? 1 : 0)));
        if (why != null) return;
        float yaw = (float) rng.range(-200, 200);
        s.setYRot(yaw);
        s.stopSleeping();
        if (!L[d].getBlockState(p).is(block)) tell("fill " + d + " " + TravelLevel.p3(p) + " " + TravelLevel.p3(p) + " 0");
        if (!L[d].getBlockState(p.relative(f.getOpposite())).is(block)) tell("fill " + d + " " + TravelLevel.p3(p.relative(f.getOpposite())) + " " + TravelLevel.p3(p.relative(f.getOpposite())) + " 0");
        tell("rise " + d + " " + TravelLevel.p3(p) + " " + f.get3DDataValue() + " " + Rig.f(yaw));
        out.println("answer " + TravelLevel.d3(s.position()) + " " + Rig.f(s.getYRot()) + " " + Rig.f(s.getXRot()));
    }
}
