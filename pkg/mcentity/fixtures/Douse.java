package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** What `AbstractThrownPotion.douseFire` makes of every block state: the state and what it becomes where that differs, then "states" and how many were tried. */
public final class Douse {
    public static void main(String[] a) throws Exception {
        int code = 1;
        try {
            Support.start();
            Rig.level = RigLevel.create();
            Rig.out = new PrintWriter(java.io.Writer.nullWriter());
            Rig.command("case douse 77");
            Rig.command("spawn splash_potion 0.5 64 0.5 0 potion=splash_potion,water");
            var m = AbstractThrownPotion.class.getDeclaredMethod("douseFire", BlockPos.class);
            m.setAccessible(true);
            BlockPos at = new BlockPos(4, 61, 4);
            int n = 0;
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "douse.txt")))) {
                for (BlockState s : Block.BLOCK_STATE_REGISTRY) {
                    n++;
                    Rig.level.put(at.getX(), at.getY(), at.getZ(), s);
                    // The small level keeps every kind of air as plain air.
                    BlockState was = Rig.level.getBlockState(at);
                    if (was != s && !s.isAir()) throw new IllegalStateException("not placed: " + s);
                    m.invoke(Rig.made.get(0), at);
                    BlockState now = Rig.level.getBlockState(at);
                    if (now != was) out.println(Block.getId(s) + " " + Block.getId(now));
                }
                out.println("states " + n);
            }
            code = 0;
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(code);
    }
}
