package mcphysfixtures;

import java.io.*;
import java.lang.reflect.Method;
import java.nio.file.Paths;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

/** `ServerGamePacketListenerImpl.isEntityCollidingWithAnythingNew` itself, in small random worlds. */
public final class NewHitFixture {
    static double nudge(Support.Rng r) {
        double k = r.unit();
        if (k < 0.3) return 0.0;
        if (k < 0.55) return r.pick(new Double[]{1.0e-8, -1.0e-7, 1.0e-6, -1.0e-5, 1.0e-5, 1.01e-5, -2.0e-5, 2.0e-5, 0.0625, -0.0625, 0.125, -0.5, 1.0, -1.0});
        return r.range(-0.9, 0.9);
    }

    static void box(DataOutputStream o, AABB b) throws IOException {
        for (double d : new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}) o.writeDouble(d);
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        Support.Rng r = new Support.Rng(20261224);
        Method asked = ServerGamePacketListenerImpl.class.getDeclaredMethod("isEntityCollidingWithAnythingNew", LevelReader.class, Entity.class, AABB.class, double.class, double.class, double.class);
        asked.setAccessible(true);
        Object listener = FakeLevel.allocate(ServerGamePacketListenerImpl.class);
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "new_hits.jsonl")) {
            for (int i = 0; i < 12000; i++) one(w, level, r, i, asked, listener);
        }
        System.exit(0);
    }

    static void one(Support.Out w, FakeLevel level, Support.Rng r, int i, Method asked, Object listener) throws Exception {
        int bx = r.pick(new Integer[]{-3, 0, 13, -19}), bz = r.pick(new Integer[]{-3, 0, 13, -19});
        Support.Small s = new Support.Small(bx, 0, bz, 7, 7, 7);
        if (r.chance(0.7)) s.fill(bx, 0, bz, bx + 6, 0, bz + 6, r.chance(0.5) ? Blocks.STONE.defaultBlockState() : Palette.shaped(r));
        BlockState[] few = {Palette.shaped(r), Palette.shaped(r), r.pick(new BlockState[]{Blocks.SCAFFOLDING.defaultBlockState(), Blocks.POWDER_SNOW.defaultBlockState(), Blocks.STONE.defaultBlockState()})};
        double thick = r.pick(new Double[]{0.0, 0.05, 0.2, 0.45});
        for (int y = 0; y < 5; y++) for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++)
            if (r.chance(thick)) s.set(bx + x, y, bz + z, r.chance(0.8) ? r.pick(few) : Palette.shaped(r));
        s.install(level);
        level.border = new net.minecraft.world.level.border.WorldBorder();
        Subject e = MoveFixture.subject(r);
        // Now and then small and in the block at the origin, where `Shapes.create` has grids of its own.
        boolean origin = r.chance(0.15);
        if (origin) { e.width = r.pick(new Float[]{0.25f, 0.5f, 0.6f}); e.height = r.pick(new Float[]{0.25f, 0.5f}); e.eyes = 0.2f; }
        e.x = origin ? r.below(9) / 8.0 + nudge(r) : bx + 2 + r.below(3) + MoveFixture.offset(r);
        e.z = origin ? r.below(9) / 8.0 + nudge(r) : bz + 2 + r.below(3) + MoveFixture.offset(r);
        e.y = origin ? r.below(9) / 8.0 : MoveFixture.stand(r, level, e.x, e.z);
        int others = r.chance(0.35) ? 1 + r.below(3) : 0;
        FixtureThing[] things = new FixtureThing[others];
        for (int k = 0; k < others; k++) {
            boolean thin = r.chance(0.1);
            things[k] = new FixtureThing(level, thin ? 0.0f : r.pick(new Float[]{1.0f, 1.375f, 0.5f, 0.25f}), r.pick(new Float[]{1.0f, 0.5625f, 0.5f}), 0.5f);
            if (origin && r.chance(0.6)) things[k].setPos(r.below(9) / 8.0, r.below(9) / 8.0, r.below(9) / 8.0);
            else things[k].setPos(e.x + r.range(-1.2, 1.2), e.y + r.range(-1, 1.5), e.z + r.range(-1.2, 1.2));
            level.entities.add(things[k]);
        }
        Entity v = e.make(level);
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        o.writeByte(0);
        o.writeByte(others);
        for (FixtureThing t : things) box(o, t.getBoundingBox());
        e.write(o);
        int asks = 4;
        o.writeByte(asks);
        for (int k = 0; k < asks; k++) {
            // The entity stands where the move left it; the old box is where it came from.
            AABB old = v.getBoundingBox().move(nudge(r), nudge(r), nudge(r));
            if (r.chance(0.03)) old = new AABB(old.minX, old.minY, old.minZ, old.minX + r.pick(new Double[]{1.0e-5, 2.0e-5, 2.005e-5, 2.02e-5}), old.maxY, old.maxZ);
            double x = v.getX() + nudge(r), y = v.getY() + nudge(r), z = v.getZ() + nudge(r);
            box(o, v.getBoundingBox().move(x - v.getX(), y - v.getY(), z - v.getZ()));
            box(o, old);
            a.writeByte((Boolean) asked.invoke(listener, level, v, old, x, y, z) ? 1 : 0);
        }
        w.line("hit" + i, in, out);
    }
}
