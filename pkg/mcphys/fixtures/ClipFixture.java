package mcphysfixtures;

import java.io.*;
import java.nio.file.Paths;
import java.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Lines through small random worlds, through boxes and past entities, and how much of an entity an explosion sees. */
public final class ClipFixture {
    static final class Target extends FixtureThing {
        final float pick;
        final boolean inside;
        final Entity vehicle;
        Target(FakeLevel level, float w, float h, float pick, boolean inside, Entity vehicle) {
            super(level, w, h, h * 0.8f);
            this.pick = pick; this.inside = inside; this.vehicle = vehicle;
        }
        @Override public float getPickRadius() { return pick; }
        @Override public boolean canBePickedFromInside() { return inside; }
        @Override public Entity getRootVehicle() { return vehicle == null ? this : vehicle; }
    }

    static double spot(Support.Rng r, double from, double to) {
        double v = r.range(from, to), k = r.unit();
        if (k < 0.25) return Math.floor(v * 16) / 16;
        if (k < 0.35) return Math.floor(v);
        if (k < 0.42) return Math.floor(v) + r.pick(MoveFixture.EDGE2);
        return v;
    }
    static Vec3 aim(Support.Rng r, Vec3 a, Vec3 b) {
        double k = r.unit();
        if (k < 0.08) return new Vec3(b.x, a.y, a.z);
        if (k < 0.16) return new Vec3(a.x, b.y, a.z);
        if (k < 0.24) return new Vec3(a.x, a.y, b.z);
        if (k < 0.3) return new Vec3(b.x, a.y, b.z);
        if (k < 0.32) return a;
        if (k < 0.35) return a.add(r.range(-1e-3, 1e-3), r.range(-1e-3, 1e-3), 0);
        if (k < 0.37) return a.add(b.subtract(a).scale(1e-5));
        return b;
    }
    static Support.Small world(Support.Rng r, int size) {
        int bx = r.pick(new Integer[]{-3, 0, 13, -19}), bz = r.pick(new Integer[]{-3, 0, 13, -19});
        Support.Small s = new Support.Small(bx, 0, bz, size, size, size);
        double thick = r.pick(new Double[]{0.05, 0.15, 0.4});
        for (int y = 0; y < size; y++) for (int z = 0; z < size; z++) for (int x = 0; x < size; x++)
            if (r.chance(thick)) s.set(bx + x, y, bz + z, Palette.shaped(r));
        if (r.chance(0.4)) for (int k = 0; k < size * size; k++) s.set(bx + r.below(size), r.below(size), bz + r.below(size), Palette.fluid(r, r.chance(0.3)));
        return s;
    }
    static void hit(DataOutputStream o, BlockHitResult h) throws IOException {
        Support.vec(o, h.getLocation());
        o.writeByte(h.getDirection().get3DDataValue());
        BlockPos p = h.getBlockPos();
        o.writeInt(p.getX()); o.writeInt(p.getY()); o.writeInt(p.getZ());
        o.writeByte((h.getType() == HitResult.Type.MISS ? 1 : 0) | (h.isInside() ? 2 : 0) | (h.isWorldBorderHit() ? 4 : 0));
    }
    static void box(DataOutputStream o, AABB b) throws IOException {
        for (double d : new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}) o.writeDouble(d);
    }
    static Subject looker(Support.Rng r, Support.Small s) {
        Subject e = MoveFixture.subject(r);
        e.x = s.x0 + r.range(1, 5); e.y = r.range(0, 5); e.z = s.z0 + r.range(1, 5);
        return e;
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        level.radius = 8;
        // Vanilla keeps a fluid state's shape from the first block it looks at: let that be one with air above.
        level.reset();
        for (BlockState s : Block.BLOCK_STATE_REGISTRY) if (!s.getFluidState().isEmpty()) s.getFluidState().getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        var dir = Paths.get(args[0]);
        Support.Rng r = new Support.Rng(77001);
        try (Support.Out w = new Support.Out(dir, "clip.jsonl")) {
            for (int i = 0; i < 6000; i++) lines(w, level, r, i);
        }
        try (Support.Out w = new Support.Out(dir, "aabb.jsonl")) {
            for (int i = 0; i < 20; i++) boxes(w, r, i);
        }
        try (Support.Out w = new Support.Out(dir, "entity_hits.jsonl")) {
            for (int i = 0; i < 9000; i++) entities(w, level, r, i);
        }
        try (Support.Out w = new Support.Out(dir, "seen.jsonl")) {
            for (int i = 0; i < 6000; i++) seen(w, level, r, i);
        }
        System.exit(0);
    }

    static void border(FakeLevel level, Support.Rng r, Support.Small s, DataOutputStream o, double odds) throws IOException {
        boolean border = r.chance(odds);
        level.border = new net.minecraft.world.level.border.WorldBorder();
        if (border) {
            level.border.setCenter(s.x0 + r.range(1, 6), s.z0 + r.range(1, 6));
            level.border.setSize(r.pick(new Double[]{4.0, 5.5, 7.25, 3.0}));
        }
        o.writeByte(border ? 1 : 0);
        if (border) { o.writeDouble(level.border.getMinX()); o.writeDouble(level.border.getMinZ()); o.writeDouble(level.border.getMaxX()); o.writeDouble(level.border.getMaxZ()); }
    }

    static void lines(Support.Out w, FakeLevel level, Support.Rng r, int i) throws Exception {
        Support.Small s = world(r, 7);
        s.install(level);
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        border(level, r, s, o, 0.3);
        Subject e = looker(r, s);
        Entity v = e.make(level);
        e.write(o);
        for (int k = 0; k < 6; k++) {
            Vec3 from = new Vec3(s.x0 + spot(r, 0, 7), spot(r, 0, 7), s.z0 + spot(r, 0, 7));
            Vec3 to = aim(r, from, new Vec3(s.x0 + spot(r, -1, 8), spot(r, -1, 8), s.z0 + spot(r, -1, 8)));
            int bm = r.below(3), fm = r.below(4);
            boolean edge = r.chance(0.3), nobody = r.chance(0.3);
            ClipContext.Block block = new ClipContext.Block[]{ClipContext.Block.COLLIDER, ClipContext.Block.OUTLINE, ClipContext.Block.VISUAL}[bm];
            ClipContext.Fluid fluid = new ClipContext.Fluid[]{ClipContext.Fluid.NONE, ClipContext.Fluid.ANY, ClipContext.Fluid.SOURCE_ONLY, ClipContext.Fluid.WATER}[fm];
            Support.vec(o, from); Support.vec(o, to);
            o.writeByte(bm); o.writeByte(fm); o.writeByte((edge ? 1 : 0) | (nobody ? 2 : 0));
            ClipContext c = nobody ? new ClipContext(from, to, block, fluid, CollisionContext.empty()) : new ClipContext(from, to, block, fluid, v);
            hit(a, edge ? level.clipIncludingBorder(c) : level.clip(c));
        }
        w.line("c" + i, in, out);
    }

    static void boxes(Support.Out w, Support.Rng r, int i) throws Exception {
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        for (int k = 0; k < 1000; k++) {
            double x = spot(r, -2, 2), y = spot(r, -2, 2), z = spot(r, -2, 2);
            AABB b = new AABB(x, y, z, x + spot(r, 0, 2), y + spot(r, 0, 2), z + spot(r, 0, 2));
            Vec3 from = new Vec3(spot(r, -4, 5), spot(r, -4, 5), spot(r, -4, 5));
            Vec3 to = r.chance(0.6) ? new Vec3(r.range(b.minX, b.maxX), r.range(b.minY, b.maxY), r.range(b.minZ, b.maxZ)) : new Vec3(spot(r, -4, 5), spot(r, -4, 5), spot(r, -4, 5));
            to = aim(r, from, to);
            box(o, b); Support.vec(o, from); Support.vec(o, to);
            Optional<Vec3> h = b.clip(from, to);
            a.writeByte(h.isPresent() ? 1 : 0);
            Support.vec(a, h.orElse(Vec3.ZERO));
        }
        w.line("b" + i, in, out);
    }

    static void entities(Support.Out w, FakeLevel level, Support.Rng r, int i) throws Exception {
        Support.Small s = r.chance(0.5) ? world(r, 7) : new Support.Small(0, 0, 0, 7, 7, 7);
        s.install(level);
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        border(level, r, s, o, 0.1);
        Subject e = looker(r, s);
        Entity v = e.make(level);
        e.write(o);
        Vec3 from = new Vec3(s.x0 + spot(r, 0, 7), spot(r, 0, 7), s.z0 + spot(r, 0, 7));
        Vec3 to = aim(r, from, new Vec3(s.x0 + spot(r, 0, 7), spot(r, 0, 7), s.z0 + spot(r, 0, 7)));
        int n = 1 + r.below(6);
        List<Target> targets = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            Target t = new Target(level, r.pick(new Float[]{0.6f, 1.0f, 0.25f, 2.0f}), r.pick(new Float[]{1.8f, 0.5f, 1.0f}), r.pick(new Float[]{0.0f, 0.0f, 0.3f, 1.0f}), r.chance(0.7), r.chance(0.2) ? v : null);
            Vec3 at = r.chance(0.6) ? from.lerp(to, r.unit()).add(r.range(-0.6, 0.6), r.range(-1.2, 0.4), r.range(-0.6, 0.6)) : new Vec3(s.x0 + spot(r, 0, 7), spot(r, 0, 7), s.z0 + spot(r, 0, 7));
            if (r.chance(0.1) && k > 0) at = targets.get(k - 1).position();
            t.setPos(at);
            targets.add(t);
            level.entities.add(t);
        }
        Support.vec(o, from); Support.vec(o, to);
        o.writeByte(n);
        for (Target t : targets) {
            box(o, t.getBoundingBox());
            o.writeFloat(t.pick);
            o.writeByte((t.inside ? 1 : 0) | (t.vehicle != null ? 2 : 0));
        }
        AABB all = new AABB(-100, -100, -100, 100, 100, 100);
        // An arrow's line, with the margin its age gives.
        v.tickCount = r.below(12);
        o.writeInt(v.tickCount);
        float margin = ProjectileUtil.computeMargin(v);
        a.writeFloat(margin);
        one(a, targets, ProjectileUtil.getEntityHitResult(level, v, from, to, all, x -> true, margin));
        // What somebody looks at.
        double most = r.chance(0.2) ? 0.0 : r.range(0, 60);
        o.writeDouble(most);
        one(a, targets, ProjectileUtil.getEntityHitResult(v, from, to, all, x -> true, most));
        // All of them, as a piercing arrow or a spear asks.
        int bm = r.below(2);
        boolean near = r.chance(0.5), surface = r.chance(0.5);
        float around = r.pick(new Float[]{0.0f, 0.3f, 0.5f});
        o.writeByte(bm | (near ? 2 : 0) | (surface ? 4 : 0));
        o.writeFloat(around);
        Collection<EntityHitResult> many = ProjectileUtil.getManyEntityHitResult(level, v, from, to, all, x -> true, around, bm == 0 ? ClipContext.Block.COLLIDER : ClipContext.Block.OUTLINE, near, surface);
        a.writeByte(many.size());
        for (EntityHitResult h : many) one(a, targets, h);
        w.line("e" + i, in, out);
    }
    static void one(DataOutputStream a, List<Target> targets, EntityHitResult h) throws IOException {
        a.writeByte(h == null ? 255 : targets.indexOf(h.getEntity()));
        Support.vec(a, h == null ? Vec3.ZERO : h.getLocation());
    }

    static void seen(Support.Out w, FakeLevel level, Support.Rng r, int i) throws Exception {
        Support.Small s = world(r, 6);
        s.install(level);
        level.border = new net.minecraft.world.level.border.WorldBorder();
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        Subject e = looker(r, s);
        Entity v = e.make(level);
        e.write(o);
        Vec3 center = new Vec3(s.x0 + spot(r, 0, 6), spot(r, 0, 6), s.z0 + spot(r, 0, 6));
        Support.vec(o, center);
        box(a, v.getBoundingBox());
        a.writeFloat(ServerExplosion.getSeenPercent(center, v));
        w.line("x" + i, in, out);
    }
}
