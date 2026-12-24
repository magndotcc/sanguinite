package mcentityfixtures;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.enderdragon.*;
import net.minecraft.world.entity.boss.enderdragon.phases.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.TheEndPortalBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.end.*;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The ender dragon and its fight for `ObjRig`: a level that has one, their commands, and what is written of them. */
public class EndRig extends ObjLevel {
    /** What the End's features have placed since they were last asked for a generator, which every placing does first. */
    static final class Placed { int at; String name; LinkedHashMap<BlockPos, BlockState> blocks = new LinkedHashMap<>(); }
    public List<Placed> placed;
    boolean fresh2;
    public long seed;
    protected EndRig() {}

    @Override public void clear(long s) {
        super.clear(s);
        setDragonFight(null);
        placed = new ArrayList<>();
        seed = 0;
        RigLevel.put(ServerChunkCache.class, "chunkMap", source, FakeLevel.allocate2(Chunks.class));
    }
    @Override public long getSeed() { return seed; }
    public static class Chunks extends ChunkMap {
        private Chunks() { super(null, null, null, null, null, null, null, null, null, null, 0, false); }
        @Override public void waitForLightBeforeSending(ChunkPos p, int r) {}
        @Override protected net.minecraft.world.level.chunk.ChunkGenerator generator() { ((EndRig) Rig.level).fresh2 = true; return null; }
    }
    @Override public List<? extends EnderDragon> getDragons() { return entities.stream().filter(e -> e instanceof EnderDragon d && d.isAlive()).map(e -> (EnderDragon) e).toList(); }
    @Override public List<Entity> getEntities(Entity except, AABB bb, Predicate<? super Entity> which) {
        List<Entity> out = super.getEntities(except, bb, which);
        for (EnderDragon d : List.copyOf(entities).stream().filter(e -> e instanceof EnderDragon).map(e -> (EnderDragon) e).toList())
            for (EnderDragonPart p : d.getSubEntities()) if (p != except && d != except && which.test(p) && bb.intersects(p.getBoundingBox())) out.add(p);
        return out;
    }

    @Override public boolean setBlock(BlockPos pos, BlockState state, int flags, int limit) {
        BlockState old = getBlockState(pos);
        String by = StackWalker.getInstance().walk(q -> q.map(f -> f.getClassName()).filter(n -> n.contains(".levelgen.feature.") && !n.endsWith(".Feature")).map(n -> n.substring(n.lastIndexOf('.') + 1)).findFirst().orElse(null));
        if (by != null && fresh2) {
            fresh2 = false;
            Placed p = new Placed();
            p.name = by;
            events.append("F ").append(by).append('\n');
            p.at = events.length();
            placed.add(p);
        }
        int before = events.length();
        boolean did = super.setBlock(pos, state, flags, limit);
        if (by != null) {
            events.setLength(before);
            if (did && pos.getY() >= 0) placed.get(placed.size() - 1).blocks.put(pos.immutable(), state);
        }
        if (did) {
            var all = source.makeChunk(pos.getX() >> 4, pos.getZ() >> 4).getBlockEntities();
            if (state.is(Blocks.END_PORTAL)) all.put(pos.immutable(), new TheEndPortalBlockEntity(pos.immutable(), state));
            else if (old.is(Blocks.END_PORTAL)) all.remove(pos);
        }
        return did;
    }

    /** Behind each `F` line the blocks of it, as columns `x,z,y0,y1,state`: the business of mcfeat, and given to those who replay. */
    void tellPlaced() {
        for (int i = placed.size() - 1; i >= 0; i--) {
            Placed p = placed.get(i);
            StringBuilder s = new StringBuilder("f");
            var left = new TreeMap<BlockPos, BlockState>(Comparator.comparingInt((BlockPos b) -> b.getX()).thenComparingInt(b -> b.getZ()).thenComparingInt(b -> b.getY()));
            left.putAll(p.blocks);
            BlockPos from = null, last = null;
            BlockState st = null;
            for (var e : left.entrySet()) {
                BlockPos b = e.getKey();
                if (from != null && st == e.getValue() && b.getX() == last.getX() && b.getZ() == last.getZ() && b.getY() == last.getY() + 1) { last = b; continue; }
                if (from != null) run(s, from, last, st);
                from = last = b;
                st = e.getValue();
            }
            if (from != null) run(s, from, last, st);
            events.insert(p.at, s.append(" .\n"));
        }
        placed.clear();
    }
    private static void run(StringBuilder s, BlockPos from, BlockPos last, BlockState st) {
        s.append(' ').append(from.getX()).append(',').append(from.getZ()).append(',').append(from.getY()).append(',').append(last.getY()).append(',').append(Block.getId(st));
    }

    static Object get(Class<?> c, String name, Object on) { return RigLevel.get(c, name, on); }
    static BlockPos pos(String s) { String[] p = s.split(","); return new BlockPos(Rig.n(p[0]), Rig.n(p[1]), Rig.n(p[2])); }

    void placeAt(net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.feature.Feature> key, BlockPos at) {
        registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(key).value().place(this, getChunkSource().getGenerator(), RandomSource.create(), at);
    }

    /** What the scenes say of the dragon and its fight; false for what is not theirs. */
    boolean command(String line, String[] w, java.io.PrintWriter out) throws Exception {
        switch (w[0]) {
            // `podium 0|1 X Y Z`: builds one, open or not.
            case "podium" -> {
                events.setLength(0);
                placeAt(Rig.n(w[1]) != 0 ? net.minecraft.data.worldgen.features.EndFeatures.END_PODIUM_ACTIVE : net.minecraft.data.worldgen.features.EndFeatures.END_PODIUM_INACTIVE, new BlockPos(Rig.n(w[2]), Rig.n(w[3]), Rig.n(w[4])));
                out.println(line);
                tellPlaced();
                out.print(events);
                events.setLength(0);
            }
            // `fight SEED KEY=VALUE...`: this level has a fight, as `init` starts a saved one.
            case "fight" -> {
                seed = Long.parseLong(w[1]);
                Map<String, String> kv = new HashMap<>();
                for (int i = 2; i < w.length; i++) kv.put(w[i].substring(0, w[i].indexOf('=')), w[i].substring(w[i].indexOf('=') + 1));
                List<Integer> gates = new ArrayList<>();
                if (kv.containsKey("gates")) for (String s : kv.get("gates").split(",")) gates.add(Rig.n(s));
                List<EntityReference<EndCrystal>> callers = new ArrayList<>();
                if (kv.containsKey("callers")) for (String s : kv.get("callers").split(",")) callers.add(EntityReference.of((EndCrystal) Rig.ent(s)));
                EnderDragonFight f = new EnderDragonFight(kv.containsKey("scan"), kv.containsKey("killed"), kv.containsKey("before"),
                    kv.containsKey("back") ? Optional.of(DragonRespawnStage.values()[Rig.n(kv.get("back").split(",")[0]) - 1]) : Optional.empty(), kv.containsKey("back") ? Rig.n(kv.get("back").split(",")[1]) : 0,
                    kv.containsKey("dragon") ? Optional.of(Rig.ent(kv.get("dragon")).getUUID()) : Optional.empty(), kv.containsKey("exit") ? Optional.of(pos(kv.get("exit"))) : Optional.empty(), gates, callers);
                f.skipArenaLoadedCheck();
                f.init(this, seed, kv.containsKey("origin") ? pos(kv.get("origin")) : BlockPos.ZERO);
                if (kv.containsKey("seen")) RigLevel.put(EnderDragonFight.class, "ticksSinceDragonSeen", f, Rig.n(kv.get("seen")));
                setDragonFight(f);
                out.println(line);
                StringBuilder s = new StringBuilder("P");
                for (var q : EndSpikeFeature.getSpikesForLevel(this)) s.append(' ').append(q.getCenterX()).append(',').append(q.getCenterZ()).append(',').append(q.getRadius()).append(',').append(q.getHeight()).append(',').append(q.isGuarded() ? 1 : 0);
                out.println(s);
            }
            // `respawn`: somebody has put up a crystal.
            case "respawn" -> { events.setLength(0); getDragonFight().tryRespawn(); out.println(line); show(out); }
            // `slay N`: `/kill`. `part N K TYPE AMOUNT [CAUSE [DIRECT]]`: strikes a part.
            case "slaykill" -> { events.setLength(0); if (!Rig.ent(w[1]).isRemoved()) Rig.ent(w[1]).kill(this); out.println(line); show(out); }
            case "part" -> {
                Entity cause = w.length > 5 ? Rig.ent(w[5]) : null, direct = w.length > 6 ? Rig.ent(w[6]) : cause;
                var type = registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.DAMAGE_TYPE, net.minecraft.resources.Identifier.parse(w[3])));
                events.setLength(0);
                boolean did = !Rig.ent(w[1]).isRemoved() && ((EnderDragon) Rig.ent(w[1])).getSubEntities()[Rig.n(w[2])].hurtServer(this, new DamageSource(type, direct, cause), (float) Rig.num(w[4]));
                out.println(line);
                out.println("P " + (did ? 1 : 0));
                show(out);
            }
            // `fighter N`: a dragon of a fight elsewhere, at an origin of its own.
            case "origin" -> { ((EnderDragon) Rig.ent(w[1])).setFightOrigin(pos(w[2])); out.println(line); }
            default -> { return false; }
        }
        return true;
    }

    private void show(java.io.PrintWriter out) { tellPlaced(); out.print(events); events.setLength(0); }

    static void dragon(StringBuilder s, EnderDragon e) {
        Class<?> c = EnderDragon.class;
        var phase = e.getPhaseManager().getCurrentPhase();
        s.append(' ').append(phase.getPhase().getId()).append(' ').append(e.dragonDeathTime).append(' ').append(Rig.f((float) get(c, "sittingDamageReceived", e))).append(' ').append(Rig.f(e.yRotA)).append(' ').append(e.inWall ? 1 : 0)
            .append(' ').append(e.nearestCrystal == null ? 0 : e.nearestCrystal.getId()).append(' ').append(e.getDragonFight() == null ? 0 : 1);
        Vec3 to = phase.getFlyTargetLocation();
        s.append(to == null ? " none" : " " + Rig.d(to.x) + "," + Rig.d(to.y) + "," + Rig.d(to.z)).append(" |");
        for (EnderDragonPart p : e.getSubEntities()) s.append(' ').append(Rig.d(p.getX())).append(',').append(Rig.d(p.getY())).append(',').append(Rig.d(p.getZ()));
        s.append(' ').append(e.getPose().id()).append(' ').append(e.hurtTime);
    }

    /** `K`: the fight, as it is saved and as its boss bar shows it. */
    String fight() {
        EnderDragonFight f = getDragonFight();
        if (f == null) return null;
        Class<?> c = EnderDragonFight.class;
        ServerBossEvent bar = (ServerBossEvent) get(c, "dragonEvent", f);
        Object stage = get(c, "respawnStage", f), id = get(c, "dragonUUID", f);
        BlockPos exit = (BlockPos) get(c, "exitPortalLocation", f);
        String b = bar.getName().getString();
        return "K " + b(get(c, "needsStateScanning", f)) + " " + b(get(c, "dragonKilled", f)) + " " + b(get(c, "hasPreviouslyKilledDragon", f)) + " " + (stage == null ? 0 : ((Enum<?>) stage).ordinal() + 1) + " " + get(c, "respawnTime", f)
            + " " + (id == null ? "none" : id) + " " + (exit == null ? "none" : exit.getX() + "," + exit.getY() + "," + exit.getZ()) + " " + get(c, "aliveCrystals", f) + " " + get(c, "ticksSinceDragonSeen", f) + " " + get(c, "gateways", f).toString().replace(" ", "")
            + " " + ((List<?>) get(c, "respawnCrystals", f)).size() + " | " + bar.getId() + " " + Rig.f(bar.getProgress()) + " " + b(bar.isVisible()) + " " + bar.getPlayers().size() + " " + (b.equals("entity.minecraft.ender_dragon") || b.equals("Ender Dragon") ? "-" : b);
    }
    static String b(Object v) { return (Boolean) v ? "1" : "0"; }
}
