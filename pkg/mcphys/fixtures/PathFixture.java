package mcphysfixtures;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.Paths;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.*;
import net.minecraft.world.phys.AABB;

/** Paths through random worlds with every evaluator: each node, its costs, the target picked and whether it was reached. */
public final class PathFixture {
    static final int WALK = 0, FLY = 1, SWIM = 2, AMPHIBIOUS = 3, FROG = 4, CREAKING = 5;

    /** A mob with no goals, whose size, step and falls are chosen. */
    static final class Walker extends Mob {
        EntityDimensions dims;
        float step = 0.6f;
        int fall = 3;
        boolean onLava, boots, wet;
        Walker(FakeLevel level) { super(EntityTypes.ZOMBIE, level); }
        void size(float w, float h) { dims = EntityDimensions.scalable(w, h); refreshDimensions(); }
        @Override protected EntityDimensions getDefaultDimensions(Pose pose) { return dims == null ? super.getDefaultDimensions(pose) : dims; }
        @Override protected void registerGoals() {}
        @Override public float maxUpStep() { return step; }
        @Override public int getMaxFallDistance() { return fall; }
        @Override public boolean isInWater() { return wet; }
        @Override public boolean isInFloatableFluid() { return wet; }
        @Override public boolean canStandOnFluid(FluidState f) { return onLava && f.is(net.minecraft.tags.FluidTags.LAVA); }
        @Override public ItemStack getItemBySlot(EquipmentSlot slot) { return FixtureLiving.worn(slot, boots, false); }
        @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { return false; }
    }

    /** `Creaking.HomeNodeEvaluator`, which only a real creaking can make: the same rule around vanilla's own walking. */
    static final class HomeEvaluator extends WalkNodeEvaluator {
        final BlockPos home;
        HomeEvaluator(BlockPos home) { this.home = home; }
        @Override public PathType getPathType(PathfindingContext c, int x, int y, int z) {
            double d = home.distSqr(new BlockPos(x, y, z));
            return d > 1024.0 && d >= home.distSqr(c.mobPosition()) ? PathType.BLOCKED : super.getPathType(c, x, y, z);
        }
    }

    static NodeEvaluator evaluator(int kind, boolean special, BlockPos home) throws Exception {
        switch (kind) {
            case FLY: return new FlyNodeEvaluator();
            case SWIM: return new SwimNodeEvaluator(special);
            case AMPHIBIOUS: return new AmphibiousNodeEvaluator(special);
            case FROG: {
                Constructor<?> c = Class.forName("net.minecraft.world.entity.animal.frog.Frog$FrogNodeEvaluator").getDeclaredConstructor(boolean.class);
                c.setAccessible(true);
                return (NodeEvaluator) c.newInstance(true);
            }
            case CREAKING: return new HomeEvaluator(home);
            default: return new WalkNodeEvaluator();
        }
    }

    static final String[] GROUND = {
        "stone", "dirt", "oak_slab", "stone_stairs", "farmland", "dirt_path", "soul_sand", "honey_block", "magma_block", "snow", "white_carpet", "mud",
        "lily_pad", "moss_carpet", "scaffolding", "powder_snow", "cactus", "sweet_berry_bush", "wither_rose", "oak_leaves", "big_dripleaf", "pointed_dripstone",
    };
    static final String[] THINGS = {
        "oak_fence", "cobblestone_wall", "oak_fence_gate", "oak_door", "iron_door", "oak_trapdoor", "rail", "powered_rail", "fire", "campfire", "cactus",
        "cobweb", "sweet_berry_bush", "oak_leaves", "glass_pane", "oak_slab", "stone_stairs", "chest", "anvil", "lava_cauldron", "short_grass", "torch",
        "stone", "bamboo", "cocoa", "powder_snow", "honey_block", "scaffolding", "azalea", "candle", "bell", "wither_rose", "end_rod", "ladder", "vine",
    };
    static BlockState any(Support.Rng r, String[] names) {
        if (r.chance(0.02)) return Palette.shaped(r);
        List<BlockState> s = Palette.of(r.pick(names));
        return s.get(r.below(s.size()));
    }

    static Support.Small world(Support.Rng r, int kind) {
        int w = r.pick(new Integer[]{16, 22, 28}), h = r.pick(new Integer[]{8, 12, 16});
        int bx = r.pick(new Integer[]{0, -11, 40, -60, 120}), bz = r.pick(new Integer[]{0, -11, 40, -60}), by = r.pick(new Integer[]{0, 40, 60, -64});
        Support.Small s = new Support.Small(bx, by, bz, w, h, w);
        BlockState stone = Blocks.STONE.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
        boolean wet = kind == SWIM || kind == AMPHIBIOUS || kind == FROG || r.chance(0.15);
        double rough = r.pick(new Double[]{0.0, 0.08, 0.25}), busy = r.pick(new Double[]{0.02, 0.08, 0.2}), odd = r.pick(new Double[]{0.0, 0.1, 0.4});
        int level = by + (wet ? 3 + r.below(h - 4) : 0);
        int[][] top = new int[w][w];
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) {
            int from = x > 0 ? top[x - 1][z] : z > 0 ? top[x][z - 1] : 2;
            top[x][z] = Math.max(0, Math.min(h - 3, from + (r.chance(rough) ? r.below(5) - 2 : 0)));
            if (r.chance(0.01)) top[x][z] = -1;
            for (int y = 0; y <= top[x][z]; y++) s.set(bx + x, by + y, bz + z, stone);
            if (top[x][z] >= 0 && r.chance(odd)) s.set(bx + x, by + top[x][z], bz + z, any(r, GROUND));
            for (int y = top[x][z] + 1; by + y < level; y++) s.set(bx + x, by + y, bz + z, water);
            if (r.chance(busy)) s.set(bx + x, by + top[x][z] + 1, bz + z, any(r, THINGS));
            if (r.chance(busy / 3)) s.set(bx + x, by + top[x][z] + 2, bz + z, any(r, THINGS));
            if (r.chance(busy / 4)) s.set(bx + x, by + r.below(h), bz + z, stone);
        }
        // A wall with a way through, which is what paths are for.
        if (r.chance(0.6)) {
            int x = 4 + r.below(w - 8), gap = r.below(w), high = 1 + r.below(3);
            BlockState of = r.chance(0.5) ? stone : any(r, THINGS);
            for (int z = 0; z < w; z++) if (z != gap) for (int y = 1; y <= high; y++) s.set(bx + x, by + Math.max(0, top[x][z]) + y, bz + z, of);
            if (r.chance(0.6)) s.set(bx + x, by + Math.max(0, top[x][gap]) + 1, bz + gap, any(r, new String[]{"oak_door", "oak_fence_gate", "iron_door", "oak_trapdoor", "rail"}));
        }
        if (r.chance(0.3)) for (int k = 0; k < 30; k++) s.set(bx + r.below(w), by + r.below(h), bz + r.below(w), Palette.fluid(r, r.chance(0.5)));
        return s;
    }

    /** Mostly open ground 100 blocks wide, so that a giant can move, with obstacles near and far. */
    static Support.Small plain(Support.Rng r, int kind) {
        boolean wet = kind == SWIM || kind == AMPHIBIOUS || kind == FROG;
        Support.Small s = new Support.Small(r.pick(new Integer[]{-60, -53, 8}), 60, r.pick(new Integer[]{-60, -47, 8}), 100, wet ? 11 : 6, 100);
        s.runs = true;
        s.fill(s.x0, s.y0, s.z0, s.x0 + 99, s.y0, s.z0 + 99, Blocks.STONE.defaultBlockState());
        if (wet) s.fill(s.x0, s.y0 + 1, s.z0, s.x0 + 99, s.y0 + 9, s.z0 + 99, Blocks.WATER.defaultBlockState());
        int things = r.pick(new Integer[]{20, 60, 150});
        for (int k = 0; k < things; k++) {
            int x = s.x0 + r.below(100), z = s.z0 + r.below(100);
            s.set(x, s.y0 + 1 + r.below(3), z, any(r, THINGS));
            if (r.chance(0.2)) s.fill(x, s.y0 + 1, z, Math.min(x + r.below(20), s.x0 + 99), s.y0 + 1 + r.below(3), z, r.chance(0.5) ? Blocks.STONE.defaultBlockState() : any(r, THINGS));
            if (r.chance(0.2)) s.fill(x, s.y0 + r.below(2), z, Math.min(x + r.below(20), s.x0 + 99), s.y0 + r.below(2), Math.min(z + r.below(20), s.z0 + 99), wet ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        return s;
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        level.radius = 12;
        Support.Rng r = new Support.Rng(5150);
        if (args.length < 2) try (Support.Out w = new Support.Out(Paths.get(args[0]), "path.jsonl")) {
            for (int i = 0; i < 1800; i++) one(w, level, r, i, false);
        }
        else if (args[1].equals("shared")) try (Support.Out w = new Support.Out(Paths.get(args[0]), "path_shared.jsonl")) {
            for (int i = 0; i < 500; i++) shared(w, level, r, i);
        }
        // Scaled-up mobs, whose own size reaches over the edge of the region they look at.
        else try (Support.Out w = new Support.Out(Paths.get(args[0]), "path_edge.jsonl")) {
            for (int i = 0; i < 700; i++) one(w, level, r, i, true);
        }
        System.exit(0);
    }

    static double inside(Support.Rng r) { return r.chance(0.5) ? 0.5 : r.unit(); }

    static void one(Support.Out w, FakeLevel level, Support.Rng r, int i, boolean giant) throws Exception {
        int kind = i % 9 == 8 ? CREAKING : i % 9 == 7 ? FROG : i % 9 == 6 ? AMPHIBIOUS : i % 9 >= 4 ? SWIM : i % 9 >= 2 ? FLY : WALK;
        Support.Small s = giant ? plain(r, kind) : world(r, kind);
        s.install(level);
        level.border = new net.minecraft.world.level.border.WorldBorder();
        boolean border = r.chance(0.05);
        if (border) { level.border.setCenter(s.x0 + r.range(4, 12), s.z0 + r.range(4, 12)); level.border.setSize(r.pick(new Double[]{6.0, 9.5, 12.0})); }
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        o.writeByte(border ? 1 : 0);
        if (border) { o.writeDouble(level.border.getMinX()); o.writeDouble(level.border.getMinZ()); o.writeDouble(level.border.getMaxX()); o.writeDouble(level.border.getMaxZ()); }

        ask(level, r, s, kind, giant ? GIANT : ANYWHERE, o, a);
        w.line("p" + i + "k" + kind, in, out);
    }

    /** Mobs anywhere; giants in the middle of the level; ordinary mobs that have to pass a place the cache is wrong about. */
    static final int ANYWHERE = 0, GIANT = 1, CLOSE = 2;
    static BlockPos wrong;
    static final PathTypeCache FRESH = new PathTypeCache();

    /** One search: who looks for what, and the path. */
    static void ask(FakeLevel level, Support.Rng r, Support.Small s, int kind, int mode, DataOutputStream o, DataOutputStream a) throws Exception {
        boolean giant = mode == GIANT, close = mode == CLOSE;
        Walker m = new Walker(level);
        float[][] sizes = {{0.6f, 1.95f}, {0.4f, 0.7f}, {0.9f, 1.4f}, {1.4f, 1.6f}, {1.95f, 2.2f}, {0.25f, 0.5f}, {0.7f, 0.6f}, {1.0f, 1.0f}, {2.04f, 2.04f}, {0.35f, 0.6f}};
        float[] z = r.chance(0.35) ? sizes[0] : r.pick(sizes);
        if (giant) z = new float[]{r.pick(new Float[]{5.0f, 6.5f, 8.0f, 9.6f, 13.0f}), r.pick(new Float[]{1.5f, 3.9f, 6.0f})};
        m.size(z[0], z[1]);
        m.step = r.chance(0.6) ? 0.6f : r.pick(new Float[]{0.0f, 1.0f, 1.25f, 2.0f});
        m.fall = r.pick(new Integer[]{3, 3, 3, 0, 1, 7, 20});
        m.onLava = r.chance(0.08);
        m.boots = r.chance(0.1);
        m.wet = kind >= SWIM && kind <= FROG ? r.chance(0.6) : r.chance(0.2);
        m.setOnGround(r.chance(0.7));
        m.setShiftKeyDown(r.chance(0.05));
        m.fallDistance = r.chance(0.1) ? 4.0 : 0.0;
        int px = 1 + r.below(s.sx - 2), pz = 1 + r.below(s.sz - 2), py = s.sy - 1;
        if (giant) { px = s.sx / 2 - 8 + r.below(16); pz = s.sz / 2 - 8 + r.below(16); }
        if (close) { px = Math.clamp(wrong.getX() - s.x0 + r.below(9) - 4, 1, s.sx - 2); pz = Math.clamp(wrong.getZ() - s.z0 + r.below(9) - 4, 1, s.sz - 2); }
        while (py > 0 && s.get(s.x0 + px, s.y0 + py - 1, s.z0 + pz).getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() && !(kind >= FLY && kind <= AMPHIBIOUS && r.chance(0.25))) py--;
        m.setPos(s.x0 + px + inside(r), s.y0 + py + (r.chance(0.7) ? 0.0 : r.unit()), s.z0 + pz + inside(r));
        BlockPos home = m.blockPosition().offset(r.below(50) - 25, r.below(9) - 4, r.below(50) - 25);

        EnumMap<PathType, Float> maluses = new EnumMap<>(PathType.class);
        for (PathType t : PathType.values()) {
            if (r.chance(0.15)) m.setPathfindingMalus(t, r.pick(new Float[]{-1.0f, 0.0f, 0.0f, 2.0f, 4.0f, 8.0f, 16.0f}));
            maluses.put(t, m.getPathfindingMalus(t));
        }
        boolean floats = r.chance(0.5), opens = r.chance(0.4), passes = r.chance(0.8), fences = r.chance(0.15), special = r.chance(0.5), across = r.chance(0.1);
        NodeEvaluator e = evaluator(kind, special, home);
        e.setCanFloat(floats); e.setCanOpenDoors(opens); e.setCanPassDoors(passes); e.setCanWalkOverFences(fences);

        // What the mob is, for the port.
        o.writeByte(kind);
        o.writeDouble(m.getX()); o.writeDouble(m.getY()); o.writeDouble(m.getZ());
        AABB b = m.getBoundingBox();
        for (double d : new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}) o.writeDouble(d);
        o.writeFloat(m.getBbWidth()); o.writeFloat(m.getBbHeight()); o.writeFloat(m.step);
        o.writeInt(m.fall); o.writeDouble(m.fallDistance);
        boolean[] f = {m.onGround(), m.wet, m.onLava, m.boots, floats, opens, passes, fences, special, across, m.isDescending()};
        int bits = 0;
        for (int k = 0; k < f.length; k++) if (f[k]) bits |= 1 << k;
        o.writeInt(bits);
        o.writeInt(level.getSeaLevel());
        o.writeInt(home.getX()); o.writeInt(home.getY()); o.writeInt(home.getZ());
        for (PathType t : PathType.values()) o.writeFloat(maluses.get(t));

        int n = r.chance(0.55) ? 1 : r.pick(new Integer[]{2, 3, 5, 14, 30});
        Set<BlockPos> targets = new LinkedHashSet<>();
        for (int k = 0; k < n; k++) {
            int tx = s.x0 + r.below(s.sx), tz = s.z0 + r.below(s.sz), ty = s.y0 + r.below(s.sy);
            if (r.chance(0.7)) { ty = s.y0 + s.sy - 1; while (ty > s.y0 && s.get(tx, ty - 1, tz).getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) ty--; }
            if (giant) { tx = m.getBlockX() + r.below(25) - 12; tz = m.getBlockZ() + r.below(25) - 12; }
            if (close) { tx = 2 * wrong.getX() - m.getBlockX() + r.below(7) - 3; tz = 2 * wrong.getZ() - m.getBlockZ() + r.below(7) - 3; }
            targets.add(new BlockPos(tx, ty, tz));
        }
        if (r.chance(0.03)) { targets.clear(); targets.add(m.blockPosition()); }
        o.writeByte(targets.size());
        for (BlockPos t : targets) { o.writeInt(t.getX()); o.writeInt(t.getY()); o.writeInt(t.getZ()); }
        float length = r.pick(new Float[]{16.0f, 35.0f, 48.0f, 8.0f});
        int reach = r.pick(new Integer[]{0, 1, 1, 2, 4}), visits = r.pick(new Integer[]{560, 256, 40, 1600}); 
        float times = r.pick(new Float[]{1.0f, 1.0f, 0.5f, 10.0f});
        if (giant) { length = r.pick(new Float[]{2.0f, 4.0f, 8.0f, 11.5f}); visits = 50; }
        int margin = r.chance(0.3) ? 16 : 8;
        o.writeByte(margin);
        o.writeFloat(length); o.writeInt(reach); o.writeInt(visits); o.writeFloat(times);
        long seed = r.below(1000000);
        o.writeLong(seed);
        m.getRandom().setSeed(seed);

        PathFinder finder = across ? new PathFinder(e, visits) { @Override protected float distance(Node p, Node q) { return p.distanceToXZ(q); } } : new PathFinder(e, visits);
        BlockPos at = m.blockPosition();
        PathNavigationRegion region = new PathNavigationRegion(level, at.offset(-(int) (length + margin), -(int) (length + margin), -(int) (length + margin)), at.offset((int) (length + margin), (int) (length + margin), (int) (length + margin)));
        Path p = finder.findPath(region, m, targets, length, reach, times);
        a.writeInt(p == null ? -1 : p.getNodeCount());
        if (p != null) {
            for (int k = 0; k < p.getNodeCount(); k++) {
                Node q = p.getNode(k);
                a.writeInt(q.x); a.writeInt(q.y); a.writeInt(q.z);
                a.writeByte(q.type.ordinal());
                a.writeFloat(q.costMalus); a.writeFloat(q.walkedDistance); a.writeFloat(q.g); a.writeFloat(q.h); a.writeFloat(q.f);
                a.writeByte(q.closed ? 1 : 0);
            }
            BlockPos t = p.getTarget();
            a.writeInt(t.getX()); a.writeInt(t.getY()); a.writeInt(t.getZ());
            a.writeFloat(p.getDistToTarget());
            a.writeByte(p.canReach() ? 1 : 0);
        }
        a.writeInt(m.getRandom().nextInt(1000003));
    }

    static long digest(PathTypeCache c) throws Exception {
        Field p = PathTypeCache.class.getDeclaredField("positions"), t = PathTypeCache.class.getDeclaredField("pathTypes");
        p.setAccessible(true); t.setAccessible(true);
        long[] at = (long[]) p.get(c);
        PathType[] types = (PathType[]) t.get(c);
        long h = 0xCBF29CE484222325L;
        for (int i = 0; i < at.length; i++) {
            h = (h ^ at[i]) * 0x100000001B3L;
            h = (h ^ (types[i] == null ? 255 : types[i].ordinal())) * 0x100000001B3L;
        }
        return h;
    }

    /** One of the places inside the level where the cache no longer agrees with the blocks, or null. */
    static BlockPos stale(PathTypeCache c, FakeLevel level, Support.Small s, Support.Rng r) throws Exception {
        Field p = PathTypeCache.class.getDeclaredField("positions"), t = PathTypeCache.class.getDeclaredField("pathTypes");
        p.setAccessible(true); t.setAccessible(true);
        long[] at = (long[]) p.get(c);
        PathType[] types = (PathType[]) t.get(c);
        List<BlockPos> all = new java.util.ArrayList<>();
        for (int i = 0; i < at.length; i++) {
            BlockPos q = BlockPos.of(at[i]);
            FRESH.invalidate(q);
            if (types[i] != null && s.has(q.getX(), q.getY(), q.getZ()) && types[i] != FRESH.getOrCompute(level, q)) all.add(q);
        }
        return all.isEmpty() ? null : all.get(r.below(all.size()));
    }

    /** Several mobs in one level, whose cache of path types they share. */
    static void shared(Support.Out w, FakeLevel level, Support.Rng r, int i) throws Exception {
        int first = r.pick(new Integer[]{WALK, WALK, FLY, AMPHIBIOUS, FROG, CREAKING});
        Support.Small s = r.chance(0.8) ? plain(r, first) : world(r, first);
        s.install(level);
        level.border = new net.minecraft.world.level.border.WorldBorder();
        PathTypeCache cache = new PathTypeCache();
        Field f = ServerLevel.class.getDeclaredField("pathTypesByPosCache");
        f.setAccessible(true);
        f.set(level, cache);
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        int n = 3 + r.below(5);
        o.writeByte(n);
        for (int k = 0; k < n; k++) {
            int kind = r.chance(0.6) ? first : r.pick(new Integer[]{WALK, FLY, SWIM, AMPHIBIOUS, FROG, CREAKING});
            // On the plain a giant first, whose small region leaves air behind at its edge, then others around it.
            int mode = s.sx < 100 ? ANYWHERE : k % 3 == 0 ? GIANT : (wrong = stale(cache, level, s, r)) != null ? CLOSE : ANYWHERE;
            o.writeByte(mode);
            ask(level, r, s, kind, mode, o, a);
            a.writeLong(digest(cache));
            // Blocks that change are told to the cache.
            int changes = r.chance(0.4) ? r.below(60) : 0;
            o.writeByte(changes);
            for (int c = 0; c < changes; c++) {
                BlockPos p = new BlockPos(s.x0 + s.sx / 2 + r.below(40) - 20, s.y0 + r.below(Math.min(s.sy, 4)), s.z0 + s.sz / 2 + r.below(40) - 20);
                if (!s.has(p.getX(), p.getY(), p.getZ())) p = new BlockPos(s.x0, s.y0, s.z0);
                BlockState b = r.chance(0.4) ? Blocks.AIR.defaultBlockState() : any(r, THINGS);
                s.set(p.getX(), p.getY(), p.getZ(), b);
                level.put(p.getX(), p.getY(), p.getZ(), b);
                cache.invalidate(p);
                o.writeInt(p.getX()); o.writeInt(p.getY()); o.writeInt(p.getZ()); o.writeShort(Block.getId(b));
            }
            // Goals ask for single places in between.
            int asked = r.chance(0.4) ? r.below(12) : 0;
            o.writeByte(asked);
            Walker m = new Walker(level);
            for (int c = 0; c < asked; c++) {
                BlockPos p = new BlockPos(s.x0 + s.sx / 2 + r.below(40) - 20, s.y0 + r.below(5) - 1, s.z0 + s.sz / 2 + r.below(40) - 20);
                boolean fly = r.chance(0.4);
                m.setPos(p.getX() + 1.5, p.getY() - 1, p.getZ() + 0.5);
                o.writeInt(p.getX()); o.writeInt(p.getY()); o.writeInt(p.getZ()); o.writeByte(fly ? 1 : 0);
                a.writeByte((fly ? new FlyNodeEvaluator().getPathType(m, p) : WalkNodeEvaluator.getPathTypeStatic(m, p)).ordinal());
            }
            a.writeLong(digest(cache));
        }
        f.set(level, null);
        w.line("m" + i, in, out);
    }
}
