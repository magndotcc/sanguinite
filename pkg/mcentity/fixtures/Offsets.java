package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Collision and outline boxes of every state with a random offset, at several places: state x y z collision outline. */
public final class Offsets {
    static final int[][] AT = {{0, 0, 0}, {1, 64, 0}, {0, 64, 1}, {-1, 70, -1}, {7, -3, 12}, {100, 5, -250}, {-3301, 80, 977}, {29999983, 319, -29999983}};
    static String boxes(VoxelShape s) {
        StringBuilder b = new StringBuilder();
        for (AABB x : s.toAabbs()) {
            if (!b.isEmpty()) b.append(';');
            b.append(Rig.d(x.minX)).append(',').append(Rig.d(x.minY)).append(',').append(Rig.d(x.minZ)).append(',').append(Rig.d(x.maxX)).append(',').append(Rig.d(x.maxY)).append(',').append(Rig.d(x.maxZ));
        }
        return b.isEmpty() ? "-" : b.toString();
    }
    public static void main(String[] a) throws Exception {
        try {
            Support.start();
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "offsets.tsv")))) {
                for (BlockState s : Block.BLOCK_STATE_REGISTRY) {
                    if (!s.hasOffsetFunction()) continue;
                    for (int[] p : AT) {
                        BlockPos at = new BlockPos(p[0], p[1], p[2]);
                        out.println(Block.getId(s) + "\t" + p[0] + "\t" + p[1] + "\t" + p[2] + "\t" + boxes(s.getCollisionShape(EmptyBlockGetter.INSTANCE, at)) + "\t" + boxes(s.getShape(EmptyBlockGetter.INSTANCE, at)));
                    }
                }
            }
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "conductors.tsv")))) {
                for (BlockState s : Block.BLOCK_STATE_REGISTRY) {
                    boolean yes = s.isRedstoneConductor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO), whole = s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                    int full = 0;
                    for (net.minecraft.core.Direction f : net.minecraft.core.Direction.values()) if (Block.isFaceFull(s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO), f)) full |= 1 << f.ordinal();
                    out.println(Block.getId(s) + "\t" + full + "\t" + (yes ? 1 : 0) + "\t" + (whole ? 1 : 0) + "\t" + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()));
                }
            }
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(0);
    }
}
