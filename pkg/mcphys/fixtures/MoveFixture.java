package mcphysfixtures;

import java.io.*;
import java.nio.file.Paths;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** `Entity.move`, a few times in a row, then `applyEffectsFromBlocks`, in small random worlds. */
public final class MoveFixture {
    static final double[] EDGE = {0.0, 1.0e-8, 1.0e-7, -1.0e-7, 3.0e-7, 1.0e-6, 1.0e-5, -1.0e-5, 0.0625, 0.5, -0.0};

    static double some(Support.Rng r, double most) {
        double k = r.unit();
        if (k < 0.12) return 0.0;
        if (k < 0.2) return r.pick(new Double[]{1.0e-8, -1.0e-8, 1.0e-6, -2.0e-5, 0.003, -0.05, 0.1, -0.5, 1.0, -0.0});
        return r.range(-most, most);
    }

    static Subject subject(Support.Rng r) {
        Subject s = new Subject();
        double k = r.unit();
        s.kind = k < 0.4 ? Subject.LIVING : k < 0.8 ? Subject.PLAYER : Subject.THING;
        float[][] sizes = {{0.6f, 1.8f}, {0.6f, 1.95f}, {0.25f, 0.25f}, {1.4f, 1.4f}, {0.9f, 0.9f}, {2.04f, 2.04f}, {0.7f, 2.4f}, {0.4f, 0.3f}, {1.95f, 2.2f}, {0.5f, 0.5f}};
        float[] z = r.chance(0.5) ? sizes[0] : r.pick(sizes);
        s.width = z[0]; s.height = z[1]; s.eyes = z[1] * 0.85f;
        s.step = r.chance(0.6) ? 0.6f : r.pick(new Float[]{0.0f, 0.5f, 1.0f, 1.25f, 0.0625f});
        s.shift = r.chance(0.3);
        s.boots = r.chance(0.2) && s.kind != Subject.THING;
        s.lavaWalker = s.kind == Subject.LIVING && r.chance(0.1);
        s.flying = s.kind == Subject.PLAYER && r.chance(0.08);
        s.gliding = s.kind == Subject.PLAYER && r.chance(0.05);
        s.weaving = s.kind != Subject.THING && r.chance(0.1);
        s.bounce = r.chance(0.1) ? r.unit() : 0.0;
        s.moveEff = r.chance(0.1) ? (float) r.unit() : 0.0f;
        s.airDrag = r.chance(0.1) ? (float) (r.unit() * 2) : 1.0f;
        s.slowFall = s.kind != Subject.THING && r.chance(0.05);
        s.noGravity = r.chance(0.03);
        s.onGround = r.chance(0.6);
        s.fall = r.chance(0.6) ? 0.0 : r.range(0, 6);
        if (r.chance(0.08)) { s.stuckX = 0.25; s.stuckY = 0.05f; s.stuckZ = 0.25; }
        return s;
    }

    static double offset(Support.Rng r) { return r.chance(0.35) ? r.below(17) / 16.0 : r.unit(); }

    /** The height an entity stands at over what is below (x, z), or a random one. */
    static double stand(Support.Rng r, FakeLevel level, double x, double z) {
        if (r.chance(0.3)) return r.range(0.5, 5.0);
        int by = 1;
        double top = 1.0;
        for (int y = 0; y <= 3; y++) {
            var p = new net.minecraft.core.BlockPos((int) Math.floor(x), y, (int) Math.floor(z));
            var s = level.getBlockState(p).getCollisionShape(level, p);
            if (!s.isEmpty()) top = y + s.max(net.minecraft.core.Direction.Axis.Y);
            if (r.chance(0.3)) break;
        }
        return r.chance(0.8) ? top : top + r.pick(EDGE2);
    }
    static final Double[] EDGE2 = {1.0e-7, -1.0e-7, 1.0e-6, -1.0e-6, 1.0e-5, 0.001, 0.0625, 0.4};

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        Support.Rng r = new Support.Rng(20261223);
        int n = 12000;
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "move.jsonl")) {
            for (int i = 0; i < n; i++) one(w, level, r, i);
        }
        System.exit(0);
    }

    static void one(Support.Out w, FakeLevel level, Support.Rng r, int i) throws Exception {
        // Most worlds straddle a chunk corner; some lie across the origin and at negative coordinates.
        int bx = r.pick(new Integer[]{-3, 0, 13, -19}), bz = r.pick(new Integer[]{-3, 0, 13, -19});
        Support.Small s = new Support.Small(bx, 0, bz, 7, 7, 7);
        BlockState floor = r.chance(0.5) ? Blocks.STONE.defaultBlockState() : Palette.shaped(r);
        s.fill(bx, 0, bz, bx + 6, 0, bz + 6, floor);
        double thick = r.pick(new Double[]{0.05, 0.2, 0.45});
        BlockState[] few = {Palette.shaped(r), Palette.shaped(r), Palette.shaped(r), Palette.shaped(r)};
        for (int y = 0; y < 5; y++) for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++)
            if (r.chance(y == 0 ? 0.3 : thick)) s.set(bx + x, y, bz + z, r.chance(0.7) ? r.pick(few) : Palette.shaped(r));
        if (r.chance(0.2)) for (int k = 0; k < 40; k++) s.set(bx + r.below(7), 1 + r.below(3), bz + r.below(7), Palette.fluid(r, r.chance(0.3)));
        s.install(level);
        Subject e = subject(r);
        e.x = bx + 2 + r.below(3) + offset(r);
        e.z = bz + 2 + r.below(3) + offset(r);
        if (r.chance(0.3)) { e.x = Math.floor(e.x) + e.width / 2; }
        e.y = stand(r, level, e.x, e.z);
        e.vx = some(r, 0.6); e.vy = some(r, 1.2); e.vz = some(r, 0.6);
        boolean border = r.chance(0.08);
        level.border = new net.minecraft.world.level.border.WorldBorder();
        if (border) {
            level.border.setCenter(bx + r.range(-1, 4), bz + r.range(-1, 4));
            level.border.setSize(r.pick(new Double[]{4.0, 5.5, 7.25, 3.0}));
        }
        int others = r.chance(0.15) ? 1 + r.below(3) : 0;
        FixtureThing[] things = new FixtureThing[others];
        for (int k = 0; k < others; k++) {
            things[k] = new FixtureThing(level, r.pick(new Float[]{1.0f, 1.375f, 0.5f}), r.pick(new Float[]{1.0f, 0.5625f, 0.5f}), 0.5f);
            things[k].setPos(bx + 2 + r.below(3) + offset(r), r.below(4) + offset(r), bz + 2 + r.below(3) + offset(r));
            level.entities.add(things[k]);
        }
        Entity v = e.make(level);
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        o.writeByte(border ? 1 : 0);
        if (border) { o.writeDouble(level.border.getMinX()); o.writeDouble(level.border.getMinZ()); o.writeDouble(level.border.getMaxX()); o.writeDouble(level.border.getMaxZ()); }
        o.writeByte(others);
        for (FixtureThing t : things) {
            AABB b = t.getBoundingBox();
            for (double d : new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}) o.writeDouble(d);
        }
        e.write(o);
        Subject.state(a, v);
        int moves = 1 + r.below(3);
        o.writeByte(moves);
        for (int k = 0; k < moves; k++) {
            double g = r.unit();
            MoverType m = g < 0.8 ? MoverType.SELF : g < 0.9 ? MoverType.PISTON : MoverType.SHULKER_BOX;
            Vec3 d = r.chance(0.5) ? v.getDeltaMovement() : new Vec3(some(r, r.chance(0.1) ? 4 : 0.8), some(r, r.chance(0.1) ? 4 : 0.8), some(r, r.chance(0.1) ? 4 : 0.8));
            level.gameTime = r.below(3);
            o.writeByte(m == MoverType.SELF ? 0 : m == MoverType.PISTON ? 1 : 2);
            o.writeByte((int) level.gameTime);
            Support.vec(o, d);
            v.move(m, d);
            Subject.state(a, v);
        }
        Subject.effects(v);
        Subject.state(a, v);
        a.writeDouble(Subject.landed(v));
        w.line("move" + i, in, out);
    }
}
