package mcentityfixtures;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.Vec3;

/** Runs scenario files against vanilla's own entity code and writes every entity's state after every tick. */
public final class Rig {
    static String d(double v) { return Long.toHexString(Double.doubleToRawLongBits(v)); }
    static String f(float v) { return Integer.toHexString(Float.floatToRawIntBits(v)); }
    static RigLevel level;
    static PrintWriter out;
    static List<Entity> made;

    public static class Net extends ServerGamePacketListenerImpl {
        private Net() { super(null, null, null, null); }
        @Override public void send(Packet<?> p) { send(p, null); }
        /** With TOLD=1: what a player alone is sent, by name; the direction of a blow and game events with their numbers. */
        @Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l) {
            if (told == null || player == null) return;
            String more = p instanceof net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket h ? " " + f(h.yaw())
                : p instanceof net.minecraft.network.protocol.game.ClientboundGameEventPacket e ? " " + gameEvent(e) + " " + f(e.getParam()) : "";
            told.println("p " + player.getId() + " " + p.type().id().getPath() + more);
        }
        @Override public void teleport(double x, double y, double z, float a, float b) {}
        @Override public void resetPosition() {}
        @Override public boolean isAcceptingMessages() { return true; }
    }

    static PrintWriter told;
    static int gameEvent(net.minecraft.network.protocol.game.ClientboundGameEventPacket e) {
        try { return (Integer) RigLevel.get(net.minecraft.network.protocol.game.ClientboundGameEventPacket.Type.class, "id", e.getEvent()); }
        catch (Exception x) { throw new IllegalStateException(x); }
    }

    public static void main(String[] a) throws Exception {
        try { run(a); } catch (Throwable t) { StringBuilder s = new StringBuilder(t.toString()); for (Throwable c = t; c != null; c = c.getCause()) { s.append("\nCaused ").append(c); for (int i = 0; i < Math.min(14, c.getStackTrace().length); i++) s.append("\n  at ").append(c.getStackTrace()[i]); } Files.writeString(Path.of(a[0], "error.txt"), s.toString()); System.err.println(s); }
        System.exit(0);
    }

    static void run(String[] a) throws Exception {
        Files.deleteIfExists(Path.of(a[0], "error.txt"));
        Support.start();
        level = RigLevel.create();
        // A fluid keeps its first shape for the whole process, a full block if it met water under water first. Here that is always its own.
        for (var fluid : BuiltInRegistries.FLUID) for (var st : fluid.getStateDefinition().getPossibleStates()) st.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        for (int i = 1; i < a.length; i++) {
            Path in = Path.of(a[i]);
            Path to = Path.of(a[0], in.getFileName().toString().replace(".txt", ".trace"));
            int cases = 0;
            // With HEARD=1 the sounds and game events of every tick go to a file of their own beside the traces.
            Path sounds = Path.of(a[0]).resolveSibling("heard").resolve(to.getFileName());
            if (System.getenv("HEARD") != null) { Files.createDirectories(sounds.getParent()); FakeLevel.noted = new ArrayList<>(); }
            // With MADE=1 so do the attributes every living entity has an instance of, whenever these change.
            Path instances = Path.of(a[0]).resolveSibling("made").resolve(in.getFileName());
            if (System.getenv("MADE") != null) Files.createDirectories(instances.getParent());
            // With TOLD=1 so do the packets a player alone is sent.
            Path packets = Path.of(a[0]).resolveSibling("told").resolve(in.getFileName());
            if (System.getenv("TOLD") != null) Files.createDirectories(packets.getParent());
            try (PrintWriter q = System.getenv("TOLD") == null ? null : new PrintWriter(Files.newBufferedWriter(packets)); PrintWriter m = System.getenv("MADE") == null ? null : new PrintWriter(Files.newBufferedWriter(instances)); PrintWriter w = new PrintWriter(Files.newBufferedWriter(to)); PrintWriter h = FakeLevel.noted == null ? null : new PrintWriter(Files.newBufferedWriter(sounds))) {
                out = w; ear = h; instanced = m; told = q;
                for (String line : Files.readAllLines(in)) {
                    line = line.strip();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    if (line.startsWith("case ")) cases++;
                    try { command(line); } catch (Exception e) { throw new IllegalStateException(in.getFileName() + ": " + line, e); }
                }
            }
            System.err.println(cases + " cases -> " + to);
        }
    }

    static BlockState state(String s) throws Exception {
        return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, s, false).blockState();
    }
    static double num(String s) { return Double.parseDouble(s); }
    static int n(String s) { return Integer.parseInt(s); }
    static Entity ent(String s) { return made.get(n(s) - 1); }

    static void command(String line) throws Exception {
        String[] w = line.split(" +");
        switch (w[0]) {
            case "case" -> { ((Map<?, ?>) RigLevel.get(net.minecraft.world.scores.Scoreboard.class, "teamsByPlayer", FakeLevel.SCOREBOARD)).clear(); had.clear(); if (instanced != null) instanced.println(line); if (told != null) told.println(line); gear = false; hits = false; fresh = false; drawn = false; FakeLevel.noted = FakeLevel.noted == null ? null : new ArrayList<>(); level.clear(Long.parseLong(w[2])); made = new ArrayList<>(); ticks = 0; now = w[1]; out.println(line); if (ear != null) { ear.println(line); FakeLevel.noted.clear(); } }
            case "fill" -> {
                BlockState s = state(w[7]);
                for (int x = n(w[1]); x <= n(w[4]); x++) for (int y = n(w[2]); y <= n(w[5]); y++) for (int z = n(w[3]); z <= n(w[6]); z++) {
                    level.put(x, y, z, s);
                    // `ServerLevel.updatePOIOnBlockStateChange` and its like tell the paths' cache of every change.
                    if (level.getPathTypeCache() != null) level.getPathTypeCache().invalidate(new BlockPos(x, y, z));
                }
                out.println(line.substring(0, line.lastIndexOf(' ')) + " " + Block.getId(s));
            }
            // The same as `Level.setBlock` does it: those on their way hear of it (`ServerLevel.sendBlockUpdated`).
            case "wall" -> {
                BlockState s = state(w[7]);
                for (int x = n(w[1]); x <= n(w[4]); x++) for (int y = n(w[2]); y <= n(w[5]); y++) for (int z = n(w[3]); z <= n(w[6]); z++) {
                    BlockPos at = new BlockPos(x, y, z);
                    BlockState old = level.getBlockState(at);
                    if (old == s) continue;
                    level.put(x, y, z, s);
                    if (level.getPathTypeCache() != null) level.getPathTypeCache().invalidate(at);
                    if (!net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(old.getCollisionShape(level, at), s.getCollisionShape(level, at), net.minecraft.world.phys.shapes.BooleanOp.NOT_SAME)) continue;
                    var todo = new ArrayList<net.minecraft.world.entity.ai.navigation.PathNavigation>();
                    for (Entity e : level.entities) if (e instanceof Mob m && m.getNavigation().shouldRecomputePath(at)) todo.add(m.getNavigation());
                    for (var nav : todo) nav.recomputePath();
                }
                out.println(line.substring(0, line.lastIndexOf(' ')) + " " + Block.getId(s));
            }
            case "world" -> {
                for (int i = 1; i < w.length; i++) {
                    String[] kv = w[i].split("=");
                    switch (kv[0]) {
                        case "time" -> level.gameTime = n(kv[1]);
                        case "day" -> level.dayTime = n(kv[1]);
                        case "difficulty" -> level.difficulty = Difficulty.byId(n(kv[1]));
                        case "raidless" -> { level.raidless = n(kv[1]) != 0; level.env = null; }
                        case "burn" -> { level.burn = n(kv[1]) != 0; level.env = null; }
                        case "rain" -> level.raining = n(kv[1]) != 0;
                        case "thunder" -> level.thunder = n(kv[1]) != 0;
                        case "light" -> level.blockLight = n(kv[1]);
                        case "stats" -> level.stats = n(kv[1]) != 0;
                        case "sync" -> level.sync = n(kv[1]) != 0;
                        case "village" -> level.village = n(kv[1]);
                        // Its middle and how wide it is.
                        case "border" -> { String[] p = kv[1].split(","); level.border.setCenter(num(p[0]), num(p[1])); level.border.setSize(num(p[2])); }
                        case "home" -> { String[] p = kv[1].split(","); level.homes.add(new BlockPos(n(p[0]), n(p[1]), n(p[2]))); }
                        case "hive" -> { String[] p = kv[1].split(","); BlockPos at = new BlockPos(n(p[0]), n(p[1]), n(p[2])); level.hives.put(at, new RigLevel.Hive(level, at, n(p[3]))); }
                        case "melts" -> { level.melts = n(kv[1]) != 0; level.env = null; }
                        case "treasure" -> { String[] p = kv[1].split(","); level.treasure = new BlockPos(n(p[0]), n(p[1]), n(p[2])); }
                        case "gifts" -> { level.gifts = n(kv[1]) != 0; level.env = null; }
                        case "bees" -> { level.bees = n(kv[1]) != 0; level.env = null; }
                        case "data" -> level.data = n(kv[1]) != 0;
                        case "traits" -> level.traits = n(kv[1]) != 0;
                        case "dark" -> level.dark = n(kv[1]);
                        case "regen" -> level.rules.set(net.minecraft.world.level.gamerules.GameRules.NATURAL_HEALTH_REGENERATION, n(kv[1]) != 0, null);
                        case "keep" -> level.rules.set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, n(kv[1]) != 0, null);
                        case "fresh" -> fresh = n(kv[1]) != 0;
                        case "gear" -> gear = n(kv[1]) != 0;
                        case "hits" -> hits = n(kv[1]) != 0;
                        // A drawn scene: who is gone does nothing, and nothing is done to them or by them.
                        case "drawn" -> drawn = n(kv[1]) != 0;
                        case "drops" -> level.rules.set(net.minecraft.world.level.gamerules.GameRules.MOB_DROPS, n(kv[1]) != 0, null);
                        case "anger" -> level.rules.set(net.minecraft.world.level.gamerules.GameRules.UNIVERSAL_ANGER, n(kv[1]) != 0, null);
                        default -> throw new IllegalArgumentException(kv[0]);
                    }
                }
                out.println(line);
            }
            case "spawn" -> { spawn(w); out.println(line.replace("minecraft:", "")); }
            case "player" -> { player(w); out.println(line); }
            case "save" -> { out.println(line); for (int i = 1; i < w.length; i++) save(n(w[i])); }
            case "do" -> { if (!drawn || here(w[1])) act(ent(w[1]), w, 2); out.println(line); }
            case "hurt" -> { if (!drawn || here(w[1])) hurt(drawn && w.length > 4 && !here(w[4]) ? Arrays.copyOf(w, 4) : w); out.println(line); }
            // The patrol spawner's turn comes that many times, or the wandering trader's until one comes.
            case "patrols" -> {
                var s = new net.minecraft.world.level.levelgen.PatrolSpawner();
                for (int i = 0; i < n(w[1]); i++) { RigLevel.put(s.getClass(), "nextTick", s, 0); s.tick(level, true); }
                out.println(line);
            }
            case "traders" -> {
                var s = new net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner(null);
                var data = new net.minecraft.world.level.saveddata.WanderingTraderData(0, 100);
                RigLevel.put(s.getClass(), "traderData", s, data);
                for (int i = 0; i < n(w[1]); i++) { data.setSpawnDelay(0); RigLevel.put(s.getClass(), "tickDelay", s, 0); s.tick(level, true); }
                out.println(line);
            }
            // A player's raid omen ends at a place; `omen=` puts another level into the raid than their effect did.
            case "raid" -> {
                var raid = level.getRaids().createOrExtendRaid((ServerPlayer) ent(w[1]), new BlockPos(n(w[2]), n(w[3]), n(w[4])));
                if (w.length > 5) raid.setRaidOmenLevel(n(w[5]));
                out.println(line);
            }
            // A raider comes back from a save with its raid's number and wave, as `Raider.readAdditionalSaveData` does it.
            case "rejoin" -> {
                var r = (net.minecraft.world.entity.raid.Raider) ent(w[1]);
                r.setWave(n(w[3]));
                var raid = level.getRaids().get(n(w[2]));
                r.setCurrentRaid(raid);
                if (raid != null) {
                    raid.addWaveMob(level, n(w[3]), r, false);
                    if (r.isPatrolLeader()) raid.setLeader(n(w[3]), r);
                }
                out.println(line);
            }
            // It walks to the nearest of several blocks: `nearest E REACH X,Y,Z ...`.
            case "nearest" -> {
                var m = (Mob) ent(w[1]);
                var all = new java.util.HashSet<BlockPos>();
                for (int i = 3; i < w.length; i++) { var p = w[i].split(","); all.add(new BlockPos(n(p[0]), n(p[1]), n(p[2]))); }
                m.getNavigation().moveTo(m.getNavigation().createPath(all, n(w[2])), 1.0);
                out.println(line);
            }
            // Lightning strikes them, all with one bolt.
            case "bolt" -> {
                level.events.setLength(0);
                var bolt = new net.minecraft.world.entity.LightningBolt(EntityTypes.LIGHTNING_BOLT, level);
                for (int i = 1; i < w.length; i++) if (!drawn || here(w[i])) ent(w[i]).thunderHit(level, bolt);
                out.println(line);
            }
            // A player strikes every raider dead, or those of one type.
            case "slay" -> {
                for (Entity e : new ArrayList<>(level.entities)) if (e instanceof net.minecraft.world.entity.raid.Raider && (w.length < 3 || e.getType() == BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(w[2]))))
                    e.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse("player_attack"))), ent(w[1]), ent(w[1])), 1000f);
                out.println(line);
            }
            case "tick" -> {
                out.println(line);
                for (int i = 0; i < n(w[1]); i++) { level.events.setLength(0); if (ear != null && !hits) FakeLevel.noted.clear(); watch(); level.tickAll(); mend(); ticks++; dump(); }
            }
            // The same, and then every player's own tick (`ServerPlayer.tick` and `doTick`), which puts them back where they were.
            case "live" -> {
                out.println(line);
                for (int i = 0; i < n(w[1]); i++) {
                    level.events.setLength(0);
                    if (ear != null && !hits) FakeLevel.noted.clear();
                    watch();
                    level.tickAll();
                    mend();
                    var all = level.entities.stream().filter(e -> e instanceof ServerPlayer).map(e -> (ServerPlayer) e).toList();
                    for (ServerPlayer p : all) { p.setOldPosAndRot(); p.tickCount++; p.tick(); }
                    for (ServerPlayer p : all) {
                        Vec3 at = p.position();
                        p.xo = at.x; p.yo = at.y; p.zo = at.z;
                        p.doTick();
                        p.absSnapTo(at.x, at.y, at.z, p.getYRot(), p.getXRot());
                    }
                    ticks++;
                    dump();
                    for (ServerPlayer p : all) {
                        if (!level.entities.contains(p)) continue;
                        var food = p.getFoodData();
                        out.println("P " + p.getId() + " " + food.getFoodLevel() + " " + f(food.getSaturationLevel()) + " " + f((float) RigLevel.get(net.minecraft.world.food.FoodData.class, "exhaustionLevel", food)) + " " + RigLevel.get(net.minecraft.world.food.FoodData.class, "tickTimer", food)
                            + " " + p.experienceLevel + " " + f(p.experienceProgress) + " " + p.totalExperience + " " + p.getScore() + " " + p.getPose().ordinal() + " " + f(p.getAbsorptionAmount()) + " " + f(p.getSpeed()) + " " + p.getActiveEffects().size() + " " + (p.isAutoSpinAttack() ? 1 : 0));
                    }
                }
            }
            // `run N K`: N ticks, of which every Kth and the last are written whole. Of the others a line `t`: the level's random
            // source, a sum over where everybody is, how they are and their own random sources, and how many they are.
            case "run" -> {
                out.println(line);
                int many = n(w[1]), each = n(w[2]);
                for (int i = 1; i <= many; i++) {
                    level.events.setLength(0);
                    if (ear != null && !hits) FakeLevel.noted.clear();
                    watch(); level.tickAll(); mend(); ticks++;
                    if (i % each == 0 || i == many) { dump(); continue; }
                    aside();
                    long h = 17;
                    for (Entity e : level.entities) {
                        Vec3 v = e.getDeltaMovement();
                        long[] all = {e.getId(), Double.doubleToRawLongBits(e.getX()), Double.doubleToRawLongBits(e.getY()), Double.doubleToRawLongBits(e.getZ()), Double.doubleToRawLongBits(v.x),
                            Double.doubleToRawLongBits(v.y), Double.doubleToRawLongBits(v.z), Float.floatToRawIntBits(e.getYRot()) & 0xFFFFFFFFL, e instanceof LivingEntity l ? Float.floatToRawIntBits(l.getHealth()) & 0xFFFFFFFFL : 0L, e.getAirSupply(), e.getRemainingFireTicks()};
                        for (long x : all) h = (h ^ x) * 0x100000001b3L;
                        h = (h ^ seed(RigLevel.get(Entity.class, "random", e))) * 0x100000001b3L;
                    }
                    out.println("t " + Long.toHexString(seed(level.getRandom())) + " " + Long.toHexString(h >>> 24) + " n" + level.entities.size());
                    out.print(level.events);
                }
            }
            case "show" -> { out.println(line); dump(); }
            default -> throw new IllegalArgumentException(w[0]);
        }
    }

    static int ticks;
    static String now = "";
    static final java.io.PrintStream TELL = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true);
    static final String WATCH = System.getenv("RIG_WATCH");

    /** `RIG_WATCH=case,index in the case,first tick,last tick`: tells where that entity draws from its random source. */
    static void watch() throws Exception {
        if (WATCH == null) return;
        String[] p = WATCH.split(",");
        Watched.on = p[0].equals(now) && ticks >= n(p[2]) && ticks <= n(p[3]);
        if (!Watched.on) return;
        TELL.println("== tick " + ticks);
        // Index 0: the level's own source.
        if (n(p[1]) == 0 && !(level.getRandom() instanceof Watched)) {
            Watched r = new Watched();
            ((java.util.concurrent.atomic.AtomicLong) RigLevel.get(LegacyRandomSource.class, "seed", r)).set(((java.util.concurrent.atomic.AtomicLong) RigLevel.get(LegacyRandomSource.class, "seed", level.getRandom())).get());
            RigLevel.put(net.minecraft.world.level.Level.class, "random", level, r);
        }
        for (Entity e : level.entities) {
            if (e.getId() != n(p[1]) || e.getRandom() instanceof Watched) continue;
            Watched r = new Watched();
            ((java.util.concurrent.atomic.AtomicLong) RigLevel.get(LegacyRandomSource.class, "seed", r)).set(((java.util.concurrent.atomic.AtomicLong) RigLevel.get(LegacyRandomSource.class, "seed", e.getRandom())).get());
            RigLevel.put(Entity.class, "random", e, r);
        }
    }

    static final class Watched extends LegacyRandomSource {
        static boolean on;
        Watched() { super(0); }
        @Override public int next(int bits) {
            int v = super.next(bits);
            if (on) {
                StringBuilder b = new StringBuilder("draw " + bits + " " + v);
                int k = 0;
                for (StackTraceElement f : new Throwable().getStackTrace()) {
                    String c = f.getClassName();
                    if (c.contains("Random") && !c.contains("goal") || c.contains("Rig")) continue;
                    if (k++ == 4) break;
                    b.append(" < ").append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());
                }
                TELL.println(b);
            }
            return v;
        }
    }

    static final Map<String, net.minecraft.world.scores.PlayerTeam> TEAMS = new HashMap<>();
    static net.minecraft.world.scores.PlayerTeam team(String name) throws Exception {
        var t = TEAMS.get(name);
        if (t == null) {
            t = new net.minecraft.world.scores.PlayerTeam(FakeLevel.SCOREBOARD, name);
            RigLevel.put(net.minecraft.world.scores.PlayerTeam.class, "allowFriendlyFire", t, name.equals("red"));
            TEAMS.put(name, t);
        }
        return t;
    }
    /**
     * Saves a mob, unloads it and loads it again at once; the new one takes its number. A line `N WHO SNBT` has what was saved.
     * Whoever rides, is ridden or is on a leash stays as it is.
     */
    static void save(int who) {
        Entity old = made.get(who - 1);
        if (!level.entities.contains(old) || old.isPassenger() || old.isVehicle() || old instanceof Leashable l && l.isLeashed()) return;
        for (Entity e : level.entities) if (e instanceof Leashable l && l.getLeashHolder() == old) return;
        if (!(old instanceof Mob)) throw new IllegalArgumentException(old + " is no mob");
        var tag = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
        old.saveWithoutId(tag);
        var saved = tag.buildResult();
        out.println("N " + who + " " + saved);
        old.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        Entity e = old.getType().create(level, EntitySpawnReason.LOAD);
        // Effects in the order they were saved: vanilla's own map has another at every start.
        RigLevel.put(LivingEntity.class, "activeEffects", e, new LinkedHashMap<>());
        e.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), saved));
        made.set(who - 1, e);
        level.addFreshEntity(e);
    }

    /** With `world fresh=1`: nothing that is worn or held wears out. */
    static boolean fresh;
    static void mend() {
        if (!fresh) return;
        for (Entity e : level.entities) if (e instanceof LivingEntity l) for (EquipmentSlot s : EquipmentSlot.values()) {
            ItemStack st = l.getItemBySlot(s);
            if (st.isDamageableItem() && st.getDamageValue() > 0) st.setDamageValue(0);
        }
    }

    static void spawn(String[] w) throws Exception {
        EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(w[1]));
        Entity e = t.create(level, EntitySpawnReason.NATURAL);
        e.snapTo(num(w[2]), num(w[3]), num(w[4]), (float) num(w[5]), 0.0f);
        if (e instanceof LivingEntity l) { l.yHeadRot = l.getYRot(); l.yBodyRot = l.getYRot(); }
        made.add(e);
        act(e, w, 6);
        if (!level.entities.contains(e)) level.addFreshEntity(e);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void data(Entity e, int f, int to) {
        var item = ((net.minecraft.network.syncher.SynchedEntityData.DataItem) ((Object[]) RigLevel.get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData()))[f]);
        Object was = item.getValue();
        Object now = was instanceof Byte ? (Object) (byte) to : was instanceof Integer ? (Object) to : was instanceof Boolean ? (Object) (to != 0) : was instanceof net.minecraft.core.Holder h ? registry(h).asHolderIdMap().byId(to) : null;
        if (now == null) throw new IllegalArgumentException("field " + f + " of " + e + " cannot be " + to);
        e.getEntityData().set(item.getAccessor(), now);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static net.minecraft.core.Registry<Object> registry(net.minecraft.core.Holder h) {
        return (net.minecraft.core.Registry<Object>) level.registryAccess().lookupOrThrow((ResourceKey) ResourceKey.createRegistryKey(((ResourceKey<?>) h.unwrapKey().get()).registry()));
    }

    /** `BreedGoal.breed` without the walk to each other; foxes have their own. */
    static void breed(net.minecraft.world.entity.animal.Animal a, net.minecraft.world.entity.animal.Animal b) throws Exception {
        if (!(a instanceof net.minecraft.world.entity.animal.fox.Fox)) { a.spawnChildFromBreeding(level, b); return; }
        var c = Class.forName("net.minecraft.world.entity.animal.fox.Fox$FoxBreedGoal").getDeclaredConstructors()[0];
        c.setAccessible(true);
        Object g = c.newInstance(a, 1.0);
        RigLevel.put(net.minecraft.world.entity.ai.goal.BreedGoal.class, "partner", g, b);
        var m = g.getClass().getDeclaredMethod("breed");
        m.setAccessible(true);
        m.invoke(g);
    }

    static void player(String[] w) throws Exception {
        ServerPlayer p = new ServerPlayer(level.getServer(), level, new GameProfile(new UUID(1, made.size()), "p" + made.size()), ClientInformation.createDefault());
        p.connection = (ServerGamePacketListenerImpl) FakeLevel.allocate2(Net.class);
        RigLevel.put(ServerGamePacketListenerImpl.class, "player", p.connection, p);
        Object adv = FakeLevel.allocate2(net.minecraft.server.PlayerAdvancements.class);
        for (String set : new String[] {"rootsToUpdate", "progressChanged", "visible"}) RigLevel.put(adv.getClass(), set, adv, new java.util.HashSet<>());
        RigLevel.put(adv.getClass(), "activeTriggers", adv, new java.util.IdentityHashMap<>());
        RigLevel.put(ServerPlayer.class, "advancements", p, adv);
        p.snapTo(num(w[1]), num(w[2]), num(w[3]), (float) num(w[4]), 0.0f);
        p.yHeadRot = p.getYRot();
        made.add(p);
        act(p, w, 5);
        level.addFreshEntity(p);
    }

    static ItemStack item(String s) {
        String[] p = s.split("\\*");
        if (p[0].equals("ominous_banner")) return net.minecraft.world.entity.raid.Raid.getOminousBannerInstance(level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN));
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(p[0])), p.length > 1 ? n(p[1]) : 1);
    }

    static void act(Entity e, String[] w, int from) throws Exception {
        for (int i = from; i < w.length; i++) {
            String[] kv = w[i].split("=", 2);
            String v = kv.length > 1 ? kv[1] : "";
            LivingEntity l = e instanceof LivingEntity x ? x : null;
            switch (kv[0]) {
                case "v" -> { String[] p = v.split(","); e.setDeltaMovement(num(p[0]), num(p[1]), num(p[2])); }
                case "pos" -> { String[] p = v.split(","); e.setPos(num(p[0]), num(p[1]), num(p[2])); }
                case "rot" -> { String[] p = v.split(","); e.setYRot((float) num(p[0])); e.setXRot((float) num(p[1])); }
                case "baby" -> { if (e instanceof Mob m) m.setBaby(true); }
                case "seed" -> ((java.util.concurrent.atomic.AtomicLong) RigLevel.get(LegacyRandomSource.class, "seed", e.getRandom())).set(Long.parseLong(v));
                case "leash" -> { if (!drawn || here(v)) ((net.minecraft.world.entity.Leashable) e).setLeashedTo(ent(v), false); }
                case "sleep" -> { String[] p = v.split(","); l.startSleeping(new BlockPos(n(p[0]), n(p[1]), n(p[2]))); }
                case "wake" -> ((ServerPlayer) e).stopSleepInBed(false, false);
                case "noai" -> ((Mob) e).setNoAi(true);
                case "persist" -> ((Mob) e).setPersistenceRequired();
                case "health" -> l.setHealth((float) num(v));
                case "fire" -> e.setRemainingFireTicks(n(v));
                case "frozen" -> e.setTicksFrozen(n(v));
                case "air" -> e.setAirSupply(n(v));
                case "fall" -> e.fallDistance = num(v);
                case "ground" -> e.setOnGround(true);
                case "nogravity" -> e.setNoGravity(true);
                case "effect" -> { String[] p = v.split(","); l.addEffect(new MobEffectInstance(BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(p[0])).get(), n(p[1]), n(p[2]))); }
                case "attr" -> { String[] p = v.split(","); l.getAttribute(BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(p[0])).get()).setBaseValue(num(p[1])); }
                case "item" -> give(e, item(v));
                case "potion" -> { String[] p = v.split(","); ItemStack st = item(p[0]); st.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(BuiltInRegistries.POTION.get(Identifier.parse(p[1])).get())); give(e, st); }
                case "bullet" -> {
                    String[] p = v.split(",");
                    RigLevel.put(e.getClass(), "finalTarget", e, net.minecraft.world.entity.EntityReference.of(ent(p[0])));
                    RigLevel.put(e.getClass(), "currentMoveDirection", e, net.minecraft.core.Direction.UP);
                    var turn = e.getClass().getDeclaredMethod("selectNextMoveDirection", net.minecraft.core.Direction.Axis.class, Entity.class);
                    turn.setAccessible(true);
                    turn.invoke(e, net.minecraft.core.Direction.Axis.valueOf(p[1]), ent(p[0]));
                }
                // A method of one switch or number.
                case "call" -> {
                    String[] p = v.split(",");
                    java.lang.reflect.Method m = null;
                    for (Class<?> c = e.getClass(); c != null && m == null; c = c.getSuperclass())
                        for (var x : c.getDeclaredMethods()) if (x.getName().equals(p[0]) && x.getParameterCount() == 1 && (x.getParameterTypes()[0] == boolean.class || x.getParameterTypes()[0] == int.class)) m = x;
                    m.setAccessible(true);
                    if (m.getParameterTypes()[0] == boolean.class) m.invoke(e, n(p[1]) != 0); else m.invoke(e, n(p[1]));
                }
                case "strength" -> { var m = net.minecraft.world.entity.animal.equine.Llama.class.getDeclaredMethod("setStrength", int.class); m.setAccessible(true); m.invoke(e, n(v)); }
                case "signal" -> { String[] p = v.split(","); ((net.minecraft.world.entity.projectile.EyeOfEnder) e).signalTo(new Vec3(num(p[0]), num(p[1]), num(p[2]))); }
                case "equip" -> { String[] p = v.split(","); l.setItemSlot(EquipmentSlot.byName(p[0]), item(p[1])); }
                case "age" -> { if (e instanceof AgeableMob m) m.setAge(n(v)); else RigLevel.put(e.getClass(), "age", e, n(v)); }
                case "size" -> { if (e instanceof net.minecraft.world.entity.monster.Phantom p) p.setPhantomSize(n(v)); else ((net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) e).setSize(n(v), true); }
                case "trade" -> ((net.minecraft.world.entity.npc.villager.AbstractVillager) e).setTradingPlayer((net.minecraft.world.entity.player.Player) ent(v));
                case "home" -> { String[] p = v.split(","); ((Mob) e).setHomeTo(new BlockPos(n(p[0]), n(p[1]), n(p[2])), n(p[3])); }
                case "dye" -> ((net.minecraft.world.entity.animal.sheep.Sheep) e).setColor(net.minecraft.world.item.DyeColor.byId(n(v)));
                case "life" -> ((net.minecraft.world.entity.monster.Vex) e).setLimitedLife(n(v));
                case "place" -> { String[] p = v.split(","); RigLevel.put(p[0].equals("patrolTarget") ? net.minecraft.world.entity.monster.PatrollingMonster.class : e.getClass(), p[0], e, new BlockPos(n(p[1]), n(p[2]), n(p[3]))); }
                case "target" -> ((Mob) e).setTarget((LivingEntity) ent(v));
                // Whom they struck last, as `Player.attack` notes it.
                case "struck" -> l.setLastHurtMob(ent(v));
                case "push" -> { String[] p = v.split(","); e.push(num(p[0]), num(p[1]), num(p[2])); }
                case "creative" -> ((ServerPlayer) e).setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                case "spectator" -> { ((ServerPlayer) e).setGameMode(net.minecraft.world.level.GameType.SPECTATOR); e.noPhysics = true; }
                case "flying" -> { ((ServerPlayer) e).getAbilities().mayfly = true; ((ServerPlayer) e).getAbilities().flying = n(v) != 0; }
                case "sneak" -> e.setShiftKeyDown(n(v) != 0);
                case "sprint" -> e.setSprinting(n(v) != 0);
                case "glide" -> { l.setItemSlot(EquipmentSlot.CHEST, item("elytra")); ((ServerPlayer) e).startFallFlying(); }
                case "spin" -> ((ServerPlayer) e).startAutoSpinAttack(n(v), 8f, ItemStack.EMPTY);
                case "xp" -> ((ServerPlayer) e).giveExperiencePoints(n(v));
                case "levels" -> ((ServerPlayer) e).giveExperienceLevels(n(v));
                case "food" -> {
                    String[] p = v.split(",");
                    var food = ((ServerPlayer) e).getFoodData();
                    food.setFoodLevel(n(p[0])); food.setSaturation((float) num(p[1])); food.addExhaustion((float) num(p[2]));
                }
                case "carry" -> ((net.minecraft.world.entity.monster.Enderman) e).setCarriedBlock(Block.stateById(n(v)));
                // That many parrots on this player's shoulders.
                // Red lets its members hurt each other, blue does not.
                case "team" -> {
                    @SuppressWarnings("unchecked") var teams = (Map<String, net.minecraft.world.scores.PlayerTeam>) RigLevel.get(net.minecraft.world.scores.Scoreboard.class, "teamsByPlayer", FakeLevel.SCOREBOARD);
                    teams.put(e.getScoreboardName(), team(v));
                }
                case "perched" -> { for (int k = 0; k < n(v); k++) { var t = new net.minecraft.nbt.CompoundTag(); t.putString("id", "minecraft:parrot"); var m = ServerPlayer.class.getDeclaredMethod(k == 0 ? "setShoulderEntityLeft" : "setShoulderEntityRight", net.minecraft.nbt.CompoundTag.class); m.setAccessible(true); m.invoke(e, t); } }
                case "goals" -> { if (v.equals("none")) ((Mob) e).removeFreeWill(); }
                case "block" -> RigLevel.put(net.minecraft.world.entity.item.FallingBlockEntity.class, "blockState", e, BuiltInRegistries.BLOCK.getValue(Identifier.parse(v)).defaultBlockState());
                case "set" -> { String[] p = v.split(","); field(e, p[0], p[1]); }
                // A shield stopped the blow of a ravager.
                case "stun" -> { var m = e.getClass().getDeclaredMethod("blockedByItem", LivingEntity.class, DamageSource.class, float.class, boolean.class); m.setAccessible(true); m.invoke(e, ent(v), level.damageSources().mobAttack(l), 5f, true); }
                case "ench" -> { String[] p = v.split(","); var it = l.getItemBySlot(EquipmentSlot.byName(p[0])); it.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(ResourceKey.create(Registries.ENCHANTMENT, Identifier.parse(p[1]))), n(p[2])); }
                case "ride" -> e.startRiding(ent(v), true, false);
                case "off" -> e.stopRiding();
                case "keep" -> ((Mob) e).setGuaranteedDrop(EquipmentSlot.byName(v));
                case "land" -> e.causeFallDamage(num(v), 1.0f, level.damageSources().fall());
                case "trap" -> { ((net.minecraft.world.entity.animal.equine.SkeletonHorse) e).setTrap(true); field(e, "trapTime", v); }
                case "finalize" -> ((Mob) e).finalizeSpawn(level, level.getCurrentDifficultyAt(e.blockPosition()), EntitySpawnReason.NATURAL, null);
                case "fox" -> {
                    var f = net.minecraft.world.entity.animal.fox.Fox.class;
                    var a = f.getDeclaredMethod("setVariant", net.minecraft.world.entity.animal.fox.Fox.Variant.class);
                    a.setAccessible(true);
                    a.invoke(e, net.minecraft.world.entity.animal.fox.Fox.Variant.byId(n(v)));
                    var b = f.getDeclaredMethod("setTargetGoals");
                    b.setAccessible(true);
                    b.invoke(e);
                }
                case "trust" -> {
                    var m = net.minecraft.world.entity.animal.fox.Fox.class.getDeclaredMethod("addTrustedEntity", LivingEntity.class);
                    m.setAccessible(true);
                    m.invoke(e, ent(v));
                }
                case "gene" -> {
                    String[] p = v.split(",");
                    var a = (net.minecraft.world.entity.animal.panda.Panda) e;
                    a.setMainGene(net.minecraft.world.entity.animal.panda.Panda.Gene.byId(n(p[0])));
                    a.setHiddenGene(net.minecraft.world.entity.animal.panda.Panda.Gene.byId(n(p[1])));
                    a.setAttributes();
                }
                case "kind" -> {
                    var m = net.minecraft.world.entity.animal.rabbit.Rabbit.class.getDeclaredMethod("setVariant", net.minecraft.world.entity.animal.rabbit.Rabbit.Variant.class);
                    m.setAccessible(true);
                    m.invoke(e, net.minecraft.world.entity.animal.rabbit.Rabbit.Variant.byId(n(v)));
                }
                // What a villager holds against a player: `MAJOR_NEGATIVE` gossip.
                case "grudge" -> { String[] p = v.split(","); ((net.minecraft.world.entity.npc.villager.Villager) e).getGossips().add(ent(p[0]).getUUID(), net.minecraft.world.entity.ai.gossip.GossipType.MAJOR_NEGATIVE, n(p[1])); }
                case "cure" -> {
                    var m = net.minecraft.world.entity.monster.zombie.ZombieVillager.class.getDeclaredMethod("startConverting", UUID.class, int.class);
                    m.setAccessible(true);
                    m.invoke(e, null, n(v));
                }
                case "sheared" -> ((net.minecraft.world.entity.animal.sheep.Sheep) e).setSheared(true);
                case "grow" -> ((AgeableMob) e).ageUp(n(v), true);
                // A golden dandelion: the age stands still, or goes on again.
                case "lock" -> { var lock = AgeableMob.class.getDeclaredMethod("setAgeLockedData"); lock.setAccessible(true); lock.invoke(e); }
                case "ignite" -> ((net.minecraft.world.entity.monster.Creeper) e).ignite();
                case "charge" -> { var f = net.minecraft.world.entity.monster.Creeper.class.getDeclaredField("DATA_IS_POWERED"); f.setAccessible(true); @SuppressWarnings("unchecked") var a = (net.minecraft.network.syncher.EntityDataAccessor<Boolean>) f.get(null); e.getEntityData().set(a, true); }
                // With a player's number: in love because they fed it.
                case "love" -> ((net.minecraft.world.entity.animal.Animal) e).setInLove(v.isEmpty() ? null : (ServerPlayer) ent(v));
                // A synced value by its number: a byte, an integer, or an entry of a registry by its ID.
                case "data" -> { String[] p = v.split(","); data(e, n(p[0]), n(p[1])); }
                case "breed" -> breed((net.minecraft.world.entity.animal.Animal) e, (net.minecraft.world.entity.animal.Animal) ent(v));
                case "awake" -> ((net.minecraft.world.entity.boss.wither.WitherBoss) e).makeInvulnerable();
                case "boost" -> ((net.minecraft.world.entity.ItemSteerable) e).boost();
                case "input" -> ((ServerPlayer) e).setLastClientInput(new net.minecraft.world.entity.player.Input((n(v) & 1) != 0, (n(v) & 2) != 0, false, false, false, false, false));
                case "swallow" -> ((net.minecraft.world.entity.monster.cubemob.SulfurCube) e).equipItem(item(v));
                case "shear" -> { var c = (net.minecraft.world.entity.monster.cubemob.SulfurCube) e; if (c.readyForShearing()) c.shear(level, net.minecraft.sounds.SoundSource.PLAYERS, ItemStack.EMPTY); }
                case "lit" -> ((net.minecraft.world.entity.monster.cubemob.SulfurCube) e).primeTime(n(v) != 0);
                case "known" -> { String[] p = v.split(","); ((ServerPlayer) e).setKnownMovement(new Vec3(num(p[0]), num(p[1]), num(p[2]))); }
                case "motionfrom" -> { String[] p = v.split(","); ((net.minecraft.world.entity.projectile.Projectile) e).shoot(num(p[0]), num(p[1]), num(p[2]), (float) num(p[3]), (float) num(p[4])); }
                case "owner" -> {
                    if (e instanceof net.minecraft.world.entity.TamableAnimal pet) { pet.setTame(true, true); pet.setOwner((LivingEntity) ent(v)); }
                    else if (e instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse) { horse.setTamed(true); horse.setOwner((LivingEntity) ent(v)); }
                    else if (e instanceof net.minecraft.world.entity.monster.Vex vex) vex.setOwner((Mob) ent(v));
                    else ((net.minecraft.world.entity.projectile.Projectile) e).setOwner(ent(v));
                }
                default -> throw new IllegalArgumentException(kv[0]);
            }
        }
    }

    static void give(Entity e, ItemStack s) {
        if (e instanceof ItemEntity i) i.setItem(s);
        else if (e instanceof net.minecraft.world.entity.projectile.EyeOfEnder i) i.setItem(s);
        else if (e instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow a) RigLevel.put(net.minecraft.world.entity.projectile.arrow.AbstractArrow.class, "pickupItemStack", a, s);
        else ((net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile) e).setItem(s);
    }

    static void field(Entity e, String name, String v) throws Exception {
        for (Class<?> c = e.getClass(); c != null; c = c.getSuperclass()) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                if (f.getType() == int.class) f.setInt(e, n(v)); else if (f.getType() == boolean.class) f.setBoolean(e, n(v) != 0);
                else if (f.getType() == float.class) f.setFloat(e, (float) num(v)); else f.setDouble(e, num(v));
                return;
            } catch (NoSuchFieldException x) { }
        }
        throw new NoSuchFieldException(name);
    }

    /** `hurt VICTIM TYPE AMOUNT [CAUSE [DIRECT]]` */
    static void hurt(String[] w) {
        var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(w[2])));
        Entity cause = w.length > 4 ? ent(w[4]) : null;
        Entity direct = w.length > 5 ? ent(w[5]) : cause;
        ent(w[1]).hurtServer(level, new DamageSource(type, direct, cause), (float) num(w[3]));
    }

    static long seed(Object random) {
        if (!(random instanceof LegacyRandomSource)) return -1;
        return ((java.util.concurrent.atomic.AtomicLong) RigLevel.get(LegacyRandomSource.class, "seed", random)).get();
    }

    static PrintWriter ear;
    /** With `world gear=1`: what every mob holds and wears, item and count for each slot, in a line of its own. */
    static boolean gear;
    /** With `world hits=1`: what is heard between two ticks, of `hurt` and `do`, counts for the next one. */
    static boolean hits;
    public static boolean drawn;
    static boolean here(String s) { return level.entities.contains(ent(s)); }
    static PrintWriter instanced;
    static final Map<Integer, Long> had = new HashMap<>();
    /** One bit for every attribute, by its number in the registry. */
    static void instances() {
        instanced.println("t");
        for (Entity e : level.entities) {
            if (!(e instanceof LivingEntity l)) continue;
            long bits = 0;
            for (Object k : ((Map<?, ?>) RigLevel.get(net.minecraft.world.entity.ai.attributes.AttributeMap.class, "attributes", l.getAttributes())).keySet()) {
                @SuppressWarnings("unchecked") var h = (net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute>) k;
                bits |= 1L << BuiltInRegistries.ATTRIBUTE.getId(h.value());
            }
            Long old = had.put(e.getId(), bits);
            if (old == null || old != bits) instanced.println("a " + e.getId() + " " + Long.toHexString(bits));
        }
    }
    /** What goes to the files beside the trace. */
    static void aside() {
        if (instanced != null) instances();
        if (told != null) told.println("t");
        if (ear != null) { ear.println("t"); for (String s : FakeLevel.noted) ear.println(s); FakeLevel.noted.clear(); }
    }
    static void dump() {
        aside();
        out.println("T " + Long.toHexString(seed(level.getRandom())));
        out.print(level.events);
        for (Entity e : level.entities) {
            Vec3 v = e.getDeltaMovement();
            StringBuilder s = new StringBuilder("E ");
            s.append(e.getId()).append(' ').append(BuiltInRegistries.ENTITY_TYPE.getId(e.getType()));
            s.append(' ').append(d(e.getX())).append(' ').append(d(e.getY())).append(' ').append(d(e.getZ()));
            s.append(' ').append(d(v.x)).append(' ').append(d(v.y)).append(' ').append(d(v.z));
            s.append(' ').append(f(e.getYRot())).append(' ').append(f(e.getXRot()));
            LivingEntity l = e instanceof LivingEntity x ? x : null;
            s.append(' ').append(f(l == null ? 0 : l.yBodyRot)).append(' ').append(f(e.getYHeadRot()));
            s.append(' ').append(e.onGround() ? 1 : 0).append(' ').append(f(l == null ? 0 : l.getHealth()));
            s.append(' ').append(d(e.fallDistance)).append(' ').append(e.getAirSupply()).append(' ').append(e.getRemainingFireTicks()).append(' ').append(e.getTicksFrozen());
            s.append(' ').append(Long.toHexString(seed(RigLevel.get(Entity.class, "random", e))));
            s.append(' ').append(f(e.getBbWidth())).append(' ').append(f(e.getBbHeight()));
            out.println(s);
            if (gear && e instanceof Mob m) {
                StringBuilder q = new StringBuilder("Q ").append(e.getId());
                for (EquipmentSlot at : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD}) {
                    ItemStack held = m.getItemBySlot(at);
                    q.append(' ').append(held.isEmpty() ? 0 : BuiltInRegistries.ITEM.getId(held.getItem())).append('x').append(held.isEmpty() ? 0 : held.getCount());
                }
                out.println(q);
            }
            if (level.data) {
                StringBuilder q = new StringBuilder("S ").append(e.getId());
                Object[] items = (Object[]) RigLevel.get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData());
                for (int i = 16; i < items.length; i++) {
                    Object x = ((net.minecraft.network.syncher.SynchedEntityData.DataItem<?>) items[i]).getValue();
                    if (x instanceof Byte || x instanceof Integer) q.append(' ').append(i).append('=').append(x);
                    else if (x instanceof Boolean b) q.append(' ').append(i).append('=').append(b ? 1 : 0);
                    else if (x instanceof Long) q.append(' ').append(i).append('=').append(x);
                }
                out.println(q);
            }
            if (level.traits && l != null) {
                // What the lines above leave out: base values, and values that are entries of a registry.
                StringBuilder q = new StringBuilder("A ").append(e.getId());
                for (var at : java.util.List.of(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH, net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)) q.append(' ').append(l.getAttributes().hasAttribute(at) ? d(l.getAttributes().getBaseValue(at)) : "none");
                q.append(' ').append(e instanceof AgeableMob m ? m.getAge() : 0);
                q.append(' ').append(e instanceof Mob m && m.isPersistenceRequired() ? 1 : 0);
                Entity by = e instanceof net.minecraft.world.entity.OwnableEntity o ? o.getOwner() : null;
                q.append(' ').append(by == null ? 0 : by.getId());
                Object[] items = (Object[]) RigLevel.get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData());
                for (int i = 16; i < items.length; i++) if (((net.minecraft.network.syncher.SynchedEntityData.DataItem<?>) items[i]).getValue() instanceof net.minecraft.core.Holder<?> h) q.append(' ').append(i).append('=').append(registry(h).getId(h.value()));
                out.println(q);
            }
            if (System.getenv("GOALS") != null && e instanceof Mob m) out.println("G " + e.getId() + running(m, "goalSelector") + " |" + running(m, "targetSelector") + " | target " + (m.getTarget() == null ? 0 : m.getTarget().getId()) + " seed " + Long.toHexString(seed(RigLevel.get(Entity.class, "random", e))) + (m.getBrain() == null ? "" : " " + m.getBrain().getRunningBehaviors()) + way(m));
        }
    }

    static String way(Mob m) {
        var p = m.getNavigation().getPath();
        if (p == null) return " no way";
        StringBuilder s = new StringBuilder(" way " + p.getNextNodeIndex() + " to " + (p.getTarget() == null ? "-" : p.getTarget().toShortString().replace(", ", ",")) + ":");
        for (int i = 0; i < p.getNodeCount(); i++) s.append(' ').append(p.getNode(i).x).append(',').append(p.getNode(i).y).append(',').append(p.getNode(i).z);
        return s.toString();
    }

    /** What a selector runs now, for finding out where two runs part. */
    static String running(Mob m, String selector) {
        StringBuilder s = new StringBuilder();
        for (var g : ((net.minecraft.world.entity.ai.goal.GoalSelector) RigLevel.get(Mob.class, selector, m)).getAvailableGoals()) if (g.isRunning()) s.append(' ').append(g.getGoal().getClass().getName().replaceAll(".*[.$]", ""));
        return s.toString();
    }
}
