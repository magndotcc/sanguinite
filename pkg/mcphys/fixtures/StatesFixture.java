package mcphysfixtures;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;

/** Every block state's physics facts, with each voxel shape's own grid lines and filled cells. */
public final class StatesFixture {
    static final List<byte[]> SHAPES = new ArrayList<>();
    static final Map<String, Integer> IDS = new HashMap<>();
    static Field discrete;

    static int shape(VoxelShape s) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        DiscreteVoxelShape d = (DiscreteVoxelShape) discrete.get(s);
        Direction.Axis[] axes = Direction.Axis.values();
        for (Direction.Axis a : axes) {
            var c = s.isEmpty() ? new it.unimi.dsi.fastutil.doubles.DoubleArrayList(new double[]{0.0}) : s.getCoords(a);
            o.writeByte(c.size());
            for (int i = 0; i < c.size(); i++) o.writeDouble(c.getDouble(i));
        }
        if (!s.isEmpty()) {
            for (int x = 0; x < d.getSize(axes[0]); x++) for (int y = 0; y < d.getSize(axes[1]); y++) for (int z = 0; z < d.getSize(axes[2]); z++)
                o.writeByte(d.isFullWide(x, y, z) ? 1 : 0);
        }
        var boxes = s.toAabbs();
        o.writeShort(boxes.size());
        for (var x : boxes) { o.writeDouble(x.minX); o.writeDouble(x.minY); o.writeDouble(x.minZ); o.writeDouble(x.maxX); o.writeDouble(x.maxY); o.writeDouble(x.maxZ); }
        String key = HexFormat.of().formatHex(b.toByteArray());
        Integer id = IDS.get(key);
        if (id == null) { id = SHAPES.size(); IDS.put(key, id); SHAPES.add(b.toByteArray()); }
        return id;
    }

    /** Whether the block's class, or one above it short of BlockBehaviour, overrides `entityInside`. */
    static boolean reacts(Block b) {
        for (Class<?> c = b.getClass(); c != Block.class; c = c.getSuperclass())
            for (Method m : c.getDeclaredMethods()) if (m.getName().equals("entityInside")) return true;
        return false;
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        level.reset();
        discrete = VoxelShape.class.getDeclaredField("shape");
        discrete.setAccessible(true);
        FixtureLiving e = new FixtureLiving(level, 0.6f, 1.8f);
        e.setPos(0.5, 0.0, 0.5);
        shape(Shapes.empty());
        shape(Shapes.block());
        EmptyBlockGetter g = EmptyBlockGetter.INSTANCE;
        BlockPos p = BlockPos.ZERO;
        CollisionContext none = CollisionContext.empty();
        Method raw = WalkNodeEvaluator.class.getDeclaredMethod("getPathTypeFromState", net.minecraft.world.level.BlockGetter.class, BlockPos.class);
        raw.setAccessible(true);
        int n = Block.BLOCK_STATE_REGISTRY.size();
        ByteArrayOutputStream rows = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(rows);
        for (int id = 0; id < n; id++) {
            BlockState s = Block.BLOCK_STATE_REGISTRY.byId(id);
            Block k = s.getBlock();
            level.put(0, 0, 0, s);
            VoxelShape c = s.getCollisionShape(g, p, none);
            o.writeShort(shape(c));
            o.writeShort(shape(s.getShape(g, p, none)));
            o.writeShort(shape(s.getVisualShape(g, p, none)));
            o.writeShort(shape(s.getInteractionShape(g, p)));
            VoxelShape inside = s.getEntityInsideCollisionShape(level, p, e);
            o.writeShort(shape(inside));
            o.writeFloat(k.getFriction());
            o.writeFloat(k.getSpeedFactor());
            o.writeFloat(k.getJumpFactor());
            o.writeFloat(k.getBounceRestitution());
            int faces = 0;
            for (Direction d : Direction.values()) if (s.isFaceSturdy(g, p, d)) faces |= 1 << d.ordinal();
            o.writeByte(faces);
            o.writeByte(((PathType) raw.invoke(null, level, p)).ordinal());
            int pf = 0;
            for (PathComputationType t : PathComputationType.values()) if (s.isPathfindable(t)) pf |= 1 << t.ordinal();
            o.writeByte(pf);
            FluidState f = s.getFluidState();
            o.writeByte(f.isEmpty() ? 0 : f.is(FluidTags.WATER) ? 1 : f.is(FluidTags.LAVA) ? 2 : 3);
            o.writeByte(f.getAmount() | (f.isSource() ? 16 : 0) | (!f.isEmpty() && f.isFalling() ? 32 : 0));
            boolean[] fl = {
                s.hasLargeCollisionShape(), s.is(BlockTags.CLIMBABLE), s.is(Blocks.SCAFFOLDING),
                s.is(Blocks.SCAFFOLDING) && s.getValue(ScaffoldingBlock.DISTANCE) != 0 && s.getValue(ScaffoldingBlock.BOTTOM),
                s.is(Blocks.POWDER_SNOW), k instanceof WebBlock, k instanceof HoneyBlock, k instanceof SlimeBlock,
                s.is(BlockTags.BLOCKS_FLUID_FLOW), s.isAir(), s.is(BlockTags.SUPPRESSES_BOUNCE), s.is(BlockTags.FENCES),
                s.is(BlockTags.WALLS) || k instanceof FenceGateBlock, s.is(Blocks.WATER) || s.is(Blocks.BUBBLE_COLUMN),
                s.is(Blocks.BUBBLE_COLUMN), s.is(Blocks.BUBBLE_COLUMN) && s.getValue(BubbleColumnBlock.DRAG_DOWN),
                k instanceof SweetBerryBushBlock, s.is(BlockTags.FALL_DAMAGE_RESETTING), s.is(BlockTags.CAN_GLIDE_THROUGH),
                k instanceof IceBlock, s.is(Blocks.MOVING_PISTON), k instanceof TrapDoorBlock && s.getValue(TrapDoorBlock.OPEN),
                s.is(Blocks.LADDER), c == Shapes.block(), inside == Shapes.block(), s.hasOffsetFunction(), reacts(k),
            };
            int bits = 0;
            for (int i = 0; i < fl.length; i++) if (fl[i]) bits |= 1 << i;
            o.writeInt(bits);
            o.writeByte(k instanceof TrapDoorBlock || k instanceof LadderBlock ? s.getValue(BlockStateProperties.HORIZONTAL_FACING).ordinal() : 255);
            BlockPos q = new BlockPos(5, 70, -9);
            Vec3 off = s.getOffset(q);
            Support.vec(o, off);
            o.writeShort(shape(s.getCollisionShape(g, q, none)));
            o.writeShort(shape(s.getShape(g, q, none)));
        }
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        DataOutputStream h = new DataOutputStream(head);
        h.writeInt(n);
        h.writeInt(SHAPES.size());
        for (byte[] b : SHAPES) h.write(b);
        h.write(rows.toByteArray());
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "states.jsonl")) { w.line("states", new ByteArrayOutputStream(), head); }
        System.err.println(n + " states, " + SHAPES.size() + " shapes");
        System.exit(0);
    }
}
