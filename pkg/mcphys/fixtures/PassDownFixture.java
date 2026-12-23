package mcphysfixtures;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.Paths;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;

/** `ServerPlayer.fallDamageResettingHack` itself, on a player whose fields come from a FixturePlayer. */
public final class PassDownFixture {
    static ServerPlayer copy(Entity from) throws Exception {
        ServerPlayer p = (ServerPlayer) FakeLevel.allocate(ServerPlayer.class);
        for (Class<?> c = net.minecraft.world.entity.player.Player.class; c != Object.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                f.set(p, f.get(from));
            }
        return p;
    }

    /** Whether the way met water or lava: its trackers, made anew for every way. */
    static int fluids(Object seen) throws Exception {
        Field list = EntityFluidInteraction.class.getDeclaredField("fluidTrackers");
        list.setAccessible(true);
        int out = 0;
        for (Object t : (List<?>) list.get(seen)) {
            Field type = t.getClass().getDeclaredField("fluidType");
            type.setAccessible(true);
            out |= ((net.minecraft.core.Holder<net.minecraft.world.level.material.Fluid>) type.get(t)).is(FluidTags.LAVA) ? 4 : 2;
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        Support.Rng r = new Support.Rng(20261225);
        Field interaction = Entity.class.getDeclaredField("fluidInteraction");
        interaction.setAccessible(true);
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "pass_down.jsonl")) {
            for (int i = 0; i < 8000; i++) one(w, level, r, i, interaction);
        }
        System.exit(0);
    }

    static void one(Support.Out w, FakeLevel level, Support.Rng r, int i, Field interaction) throws Exception {
        int bx = r.pick(new Integer[]{-3, 0, 13, -19}), bz = r.pick(new Integer[]{-3, 0, 13, -19});
        Support.Small s = new Support.Small(bx, 0, bz, 7, 12, 7);
        List<BlockState> resets = Palette.of("ladder", "vine", "cobweb", "sweet_berry_bush", "scaffolding", "twisting_vines", "weeping_vines", "cave_vines", "end_portal", "end_gateway", "nether_portal");
        double thick = r.pick(new Double[]{0.01, 0.04, 0.15});
        for (int y = 0; y < 12; y++) for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++)
            if (r.chance(thick)) s.set(bx + x, y, bz + z, r.chance(0.35) ? Palette.fluid(r, r.chance(0.5)) : r.chance(0.6) ? resets.get(r.below(resets.size())) : Palette.shaped(r));
        s.install(level);
        level.border = new net.minecraft.world.level.border.WorldBorder();
        Subject e = MoveFixture.subject(r);
        e.kind = Subject.PLAYER; e.lavaWalker = false; e.flying = false;
        e.x = bx + 1 + r.below(5) + MoveFixture.offset(r);
        e.y = r.below(9) + MoveFixture.offset(r);
        e.z = bz + 1 + r.below(5) + MoveFixture.offset(r);
        // A side that reaches a hair into the next block: less than the 1e-5 other passages leave out.
        boolean hair = r.chance(0.25);
        if (hair) e.x = Math.floor(e.x) + (r.chance(0.5) ? e.width / 2.0 - 5.0e-6 : 1 - e.width / 2.0 + 5.0e-6);
        ServerPlayer v = copy(e.make(level));
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        e.write(o);
        int ways = 4;
        o.writeByte(ways);
        for (int k = 0; k < ways; k++) {
            double far = r.pick(new Double[]{0.3, 1.0, 4.0, 10.0});
            Vec3 by = r.chance(0.08) ? new Vec3(0, r.pick(new Double[]{-1.0e-6, -9.0e-6, -1.1e-5}), 0) : new Vec3(MoveFixture.some(r, far), -r.unit() * far, MoveFixture.some(r, far));
            Vec3 from = v.position().subtract(by);
            if (hair && r.chance(0.8)) by = new Vec3(0, by.y, 0);
            boolean rule = r.chance(0.5);
            level.getGameRules().set(GameRules.PLAYERS_NETHER_PORTAL_DEFAULT_DELAY, rule ? 0 : 80, null);
            Support.vec(o, from);
            o.writeByte(rule ? 1 : 0);
            v.fallDistance = 5.0;
            Object seen = new EntityFluidInteraction();
            interaction.set(v, seen);
            v.fallDamageResettingHack(from);
            a.writeByte((v.fallDistance == 0.0 ? 1 : 0) | fluids(seen));
        }
        w.line("down" + i, in, out);
    }
}
