import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Whole redstone machines: random dense ones, and the classics. The block in the middle changes between two states every few
 * ticks. Args: the two states, the ticks between changes, how many changes; 7: ticks.
 */
final class Machines {
    static final int MACHINE = 22;
    static final BlockPos C = Sim.C;
    static final int MOST = 60000;
    static final List<Block> PARTS = new ArrayList<>();
    /** What `level.setBlock` leaves to the player's hand: which way a block looks and how it is set. */
    static final List<Property<?>> TURNS = List.of(BlockStateProperties.FACING, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.DELAY, BlockStateProperties.MODE_COMPARATOR,
        BlockStateProperties.AXIS, BlockStateProperties.ATTACH_FACE, BlockStateProperties.LEVEL_CAULDRON, BlockStateProperties.LEVEL_COMPOSTER, BlockStateProperties.BITES,
        BlockStateProperties.RAIL_SHAPE_STRAIGHT, BlockStateProperties.HALF, BlockStateProperties.SLAB_TYPE);

    static void part(int weight, String... names) {
        for (int i = 0; i < weight; i++) PARTS.add(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(names[i % names.length])));
    }

    static void parts() {
        part(26, "redstone_wire");
        part(8, "repeater");
        part(6, "comparator");
        part(5, "redstone_torch");
        part(4, "redstone_wall_torch");
        part(12, "observer");
        part(10, "sticky_piston");
        part(6, "piston");
        part(8, "slime_block");
        part(4, "honey_block");
        part(4, "redstone_block");
        part(5, "redstone_lamp");
        part(3, "target");
        part(8, "copper_bulb", "exposed_copper_bulb", "weathered_copper_bulb", "oxidized_copper_bulb", "waxed_copper_bulb", "waxed_exposed_copper_bulb", "waxed_weathered_copper_bulb", "waxed_oxidized_copper_bulb");
        part(3, "note_block");
        part(4, "oak_trapdoor", "iron_trapdoor", "oak_fence_gate", "copper_trapdoor");
        part(4, "powered_rail", "activator_rail", "detector_rail", "rail");
        part(6, "water_cauldron", "composter", "cake");
        part(3, "lever", "stone_button", "oak_button");
        part(4, "sand", "obsidian", "white_glazed_terracotta");
        part(3, "glass", "oak_slab", "oak_leaves");
        part(1, "tnt");
        part(16, "stone");
    }

    static <T extends Comparable<T>> BlockState turned(BlockState s, Property<T> p, Random r) {
        List<T> v = p.getPossibleValues();
        return s.setValue(p, v.get(r.nextInt(v.size())));
    }

    static BlockState turned(BlockState s, Random r) {
        for (Property<?> p : TURNS) if (s.hasProperty(p)) s = turned(s, p, r);
        return s;
    }

    /** Lays the blocks out, then lets each take the shape its neighbours give it; what cannot stay is gone. */
    static void lay(Sim.Case c, java.util.Map<BlockPos, BlockState> all) {
        all.forEach((p, s) -> c.l.place(p, s));
        for (int round = 0; round < 3; round++) for (BlockPos p : all.keySet()) {
            BlockState s = c.l.getBlockState(p), t = Block.updateFromNeighbourShapes(s, c.l, p);
            if (!t.canSurvive(c.l, p)) t = Blocks.AIR.defaultBlockState();
            if (t != s) c.l.place(p, t);
        }
        for (BlockPos p : all.keySet()) {
            BlockState s = c.l.getBlockState(p);
            if (s.isAir()) continue;
            c.placed.add(Sim.packed(p));
            c.placed.add(Block.getId(s));
        }
        // The shapes asked for some ticks; the machine starts at rest.
        c.l.bt.clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(-60, 0, -60, 60, 200, 60));
        c.l.ft.clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(-60, 0, -60, 60, 200, 60));
    }

    static final int[] FIELDS = {0, 5, 6, 6, 6, 5, 6, 4, 1, 5, 1, 5, 4};
    static final long[] COUNTS = new long[20];
    static int least = 0;

    static boolean machine(String name, long seed, boolean wires, int every, int changes, int ticks, BlockState on, BlockState off, java.io.OutputStream out, Consumer<java.util.Map<BlockPos, BlockState>> build) throws java.io.IOException {
        Sim.Case c = new Sim.Case();
        c.env.experiments = wires;
        c.begin(seed);
        java.util.Map<BlockPos, BlockState> all = new java.util.LinkedHashMap<>();
        build.accept(all);
        all.values().removeIf(BlockState::isAir);
        lay(c, all);
        c.center = on.getBlock();
        c.args[0] = Block.getId(on);
        c.args[1] = Block.getId(off);
        c.args[2] = every;
        c.args[3] = changes;
        try {
            c.go();
            for (int i = 0; i < ticks && c.l.events.size() < MOST; i++) {
                if (i % every == 0 && i / every < changes) c.result(c.l.setBlock(C, i / every % 2 == 0 ? on : off, 3, 512) ? 1 : 0);
                c.l.gameTick();
                // Marks the end of a tick, so that a difference in time shows.
                c.result(i);
                c.args[7] = i + 1;
            }
        } catch (RuntimeException | StackOverflowError t) {
            Sim.failed(on.getBlock(), t);
            return false;
        }
        c.l.logging = false;
        if (c.l.events.size() >= MOST) return false;
        int[] n = new int[20];
        for (int i = 0; i < c.l.events.size(); i += 1 + FIELDS[c.l.events.getInt(i)]) n[c.l.events.getInt(i)]++;
        // One that hardly moves shows nothing.
        if (n[Rig.WRITE] < least) return false;
        for (int i = 0; i < n.length; i++) COUNTS[i] += n[i];
        Extra.NAMES.add(name + (wires ? " (experimental)" : ""));
        Sim.write(out, MACHINE, c);
        return true;
    }

    static void random(int n, long salt, java.io.OutputStream out) throws java.io.IOException {
        least = 40;
        for (int k = 0, from = Extra.NAMES.size(); Extra.NAMES.size() - from < n; k++) {
            long seed = salt * 1000003L + k * 7919L + 5;
            Random r = new Random(seed);
            double full = 0.25 + r.nextDouble() * 0.65;
            boolean floors = r.nextInt(3) > 0;
            int half = 2 + r.nextInt(4), high = 2 + r.nextInt(4), every = 1 + r.nextInt(r.nextBoolean() ? 4 : 16);
            BlockState on = r.nextInt(3) == 0 ? turned(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("observer")).defaultBlockState(), r) : Blocks.REDSTONE_BLOCK.defaultBlockState();
            BlockState off = r.nextInt(3) == 0 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
            machine("random " + k, seed, k % 4 == 3, every, 4 + r.nextInt(12), 90, on, off, out, all -> {
                for (int x = 8 - half; x <= 8 + half; x++) for (int z = 8 - half; z <= 8 + half; z++) {
                    all.put(new BlockPos(x, 62, z), Blocks.STONE.defaultBlockState());
                    for (int y = 63; y < 63 + high; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (p.equals(C) || r.nextDouble() > full) continue;
                        Block b = PARTS.get(r.nextInt(PARTS.size()));
                        // Something to stand on under every second layer.
                        if (floors && y % 2 == 0) b = r.nextInt(3) > 0 ? Blocks.STONE : b;
                        all.put(p, turned(b.defaultBlockState(), r));
                    }
                }
            });
        }
    }

    /** A state by its text, as commands write it: `sticky_piston[facing=east]`. */
    static BlockState state(String text) {
        try {
            return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    /** Machines by hand. Each line is `dx dy dz state`, from the middle; built looking all four ways. */
    static void classic(java.io.OutputStream out, String name, int every, int changes, int ticks, String on, String off, String... lines) throws java.io.IOException {
        least = 0;
        for (var turn : net.minecraft.world.level.block.Rotation.values()) for (int wires = 0; wires < 2; wires++) {
            boolean done = machine(name + " " + turn, (name + turn).hashCode(), wires == 1, every, changes, ticks, state(on).rotate(turn), state(off).rotate(turn), out, all -> {
                for (String line : lines) {
                    String[] w = line.split(" ");
                    all.put(C.offset(new BlockPos(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2])).rotate(turn)), state(w[3]).rotate(turn));
                }
            });
            if (!done) throw new IllegalStateException(name + " did not run");
        }
    }

    static String[] join(String[]... parts) {
        return java.util.Arrays.stream(parts).flatMap(java.util.Arrays::stream).toArray(String[]::new);
    }

    /** `n` lines, with `%d` for the number. */
    static String[] row(int from, int to, String line) {
        return java.util.stream.IntStream.rangeClosed(from, to).mapToObj(i -> line.replace("%d", "" + i)).toArray(String[]::new);
    }

    static void classics(java.io.OutputStream out) throws java.io.IOException {
        // Two engines of slime that pull each other along, started by a block beside the observer.
        classic(out, "flying machine", 6, 1, 120, "stone", "air",
            "1 0 0 observer[facing=west]", "2 0 0 slime_block", "3 0 0 sticky_piston[facing=east]", "4 0 0 slime_block", "2 0 1 slime_block", "2 0 -1 piston[facing=east]", "5 0 0 observer[facing=east]",
            "4 0 1 sticky_piston[facing=west]", "4 0 -1 slime_block");
        classic(out, "flying machine, two ways", 40, 2, 160, "redstone_block", "air",
            "1 0 0 observer[facing=west]", "2 0 0 sticky_piston[facing=east]", "3 0 0 slime_block", "4 0 0 slime_block", "3 1 0 slime_block", "4 1 0 observer[facing=west]", "5 1 0 piston[facing=east]", "3 0 1 honey_block",
            "5 0 0 sticky_piston[facing=west]", "6 0 0 observer[facing=east]", "2 1 0 piston[facing=west]");
        for (String load : new String[] {"stone", "slime_block", "redstone_block", "observer[facing=up]", "waxed_copper_bulb", "sand"}) {
            // A pulse shorter than a tick: the block that powers the piston goes away in the same tick.
            classic(out, "0-tick pulse " + load, 8, 6, 60, "redstone_block", "air",
                "0 -1 0 stone", "1 -1 0 stone", "1 0 0 redstone_wire", "2 -1 0 stone", "2 0 0 redstone_wire", "2 0 -1 sticky_piston[facing=up]", "2 1 -1 redstone_block", "2 2 1 stone", "2 1 1 sticky_piston[facing=north]",
                "3 1 -1 sticky_piston[facing=east]", "4 1 -1 " + load, "3 2 -1 stone", "3 3 -1 redstone_wire", "2 3 -1 observer[facing=down]", "4 2 -1 redstone_lamp", "5 0 -1 stone", "6 1 -1 redstone_lamp");
            classic(out, "double extender " + load, 14, 4, 80, "redstone_block", "air",
                "0 -1 0 stone", "1 -1 0 stone", "1 0 0 redstone_wire", "2 -1 0 stone", "2 0 0 repeater[facing=west,delay=2]", "3 0 0 sticky_piston[facing=east]", "4 0 0 sticky_piston[facing=east]", "5 0 0 " + load, "3 -1 0 stone",
                "1 -1 1 stone", "1 0 1 redstone_wire", "2 -1 1 stone", "2 0 1 redstone_wire", "3 -1 1 stone", "3 0 1 repeater[facing=west,delay=1]", "4 -1 1 stone", "4 0 1 redstone_wire");
        }
        for (int delay = 1; delay <= 4; delay++) {
            classic(out, "comparator clock " + delay, 60, 2, 120, "redstone_block", "stone",
                "0 -1 0 stone", "1 -1 0 stone", "1 0 0 comparator[facing=west,mode=subtract]", "2 -1 0 stone", "2 0 0 redstone_wire", "2 -1 1 stone", "2 0 1 redstone_wire", "1 -1 1 stone",
                "1 0 1 repeater[facing=east,delay=" + delay + "]", "0 -1 1 stone", "0 0 1 redstone_wire", "3 -1 0 stone", "3 0 0 redstone_wire", "4 0 0 redstone_lamp", "3 0 1 copper_bulb");
            classic(out, "repeater loop " + delay, 3, 2, 120, "redstone_block", "air",
                "0 -1 0 stone", "1 -1 0 stone", "1 0 0 redstone_wire", "2 -1 0 stone", "2 0 0 repeater[facing=west,delay=" + delay + "]", "3 -1 0 stone", "3 0 0 redstone_wire", "3 -1 1 stone", "3 0 1 redstone_wire", "2 -1 1 stone",
                "2 0 1 repeater[facing=east,delay=3]", "1 -1 1 stone", "1 0 1 redstone_wire", "4 0 0 oxidized_copper_bulb", "4 0 1 note_block");
        }
        classic(out, "comparator fades", 30, 3, 100, "redstone_block", "air", join(
            new String[] {"0 -1 0 stone", "1 -1 0 stone", "1 0 0 redstone_wire", "2 -1 0 stone", "2 0 0 comparator[facing=west]", "3 -1 0 stone", "3 0 0 redstone_wire", "3 -1 1 stone", "3 0 1 redstone_wire", "2 -1 1 stone", "2 0 1 comparator[facing=east]", "1 -1 1 stone", "1 0 1 redstone_wire"},
            row(4, 14, "%d -1 0 stone"), row(4, 14, "%d 0 0 redstone_wire")));
        // Observers in a row, each watching the one before; round corners; and with lamps and bulbs at the end.
        classic(out, "observer chain", 5, 8, 80, "stone", "air", join(row(1, 14, "%d 0 0 observer[facing=west]"), new String[] {"15 0 0 waxed_copper_bulb", "14 1 0 redstone_lamp"}));
        classic(out, "observer chain, up and down", 7, 8, 90, "oak_fence", "glass",
            "1 0 0 observer[facing=west]", "2 0 0 observer[facing=west]", "3 0 0 observer[facing=west]", "4 0 0 redstone_lamp", "4 1 0 observer[facing=down]", "4 2 0 observer[facing=down]", "4 3 0 waxed_oxidized_copper_bulb",
            "5 3 0 observer[facing=west]", "6 3 0 sticky_piston[facing=east]", "7 3 0 slime_block", "8 3 0 observer[facing=west]", "7 4 0 observer[facing=down]", "7 5 0 note_block", "7 2 0 observer[facing=up]", "7 1 0 oak_trapdoor[facing=east]");
        for (String kind : new String[] {"", "exposed_", "weathered_", "oxidized_"}) {
            classic(out, kind + "copper bulbs count", 4, 20, 100, "redstone_block", "air",
                "1 0 0 waxed_" + kind + "copper_bulb", "2 0 0 comparator[facing=west]", "2 -1 0 stone", "3 0 0 waxed_" + kind + "copper_bulb", "4 0 0 comparator[facing=west]", "4 -1 0 stone", "5 0 0 waxed_" + kind + "copper_bulb",
                "6 0 0 comparator[facing=west]", "6 -1 0 stone", "7 0 0 redstone_wire", "7 -1 0 stone", "8 0 0 redstone_lamp", "1 1 0 observer[facing=down]", "1 2 0 redstone_lamp");
        }
        // Lines whose ends are switched in the order the wire's updates reach them.
        classic(out, "wire order", 6, 8, 60, "redstone_block", "air", join(
            row(0, 14, "%d -1 0 stone"), row(1, 14, "%d 0 0 redstone_wire"), row(1, 14, "%d 0 1 sticky_piston[facing=up]"), row(1, 14, "%d 1 1 sand"), row(1, 14, "%d 0 -1 note_block"), row(-14, -1, "%d -1 0 stone"), row(-14, -1, "%d 0 0 redstone_wire"),
            row(-7, -2, "%d 0 1 tnt"), row(-14, -8, "%d 0 -1 oak_trapdoor[half=top]")));
        classic(out, "torch tower", 10, 6, 100, "redstone_block", "air",
            "1 0 0 stone", "2 0 0 redstone_wall_torch[facing=east]", "2 1 0 stone", "2 2 0 redstone_torch", "2 3 0 stone", "3 3 0 redstone_wall_torch[facing=east]", "3 4 0 stone", "3 5 0 redstone_torch", "3 6 0 redstone_lamp", "1 1 0 redstone_wire");
        // A torch that is switched too often burns out, and comes back.
        classic(out, "torch burns out", 200, 1, 300, "redstone_wire", "air",
            "0 -1 0 stone", "1 -1 0 stone", "1 0 0 stone", "1 1 0 redstone_torch", "1 2 0 stone", "0 1 0 stone", "0 2 0 redstone_wire", "2 0 0 redstone_wire", "2 -1 0 stone", "1 0 -1 redstone_wire", "1 -1 -1 stone", "2 1 0 redstone_wire");
        classic(out, "piston tape", 9, 12, 120, "redstone_block", "air", join(
            new String[] {"0 -1 0 stone", "1 -1 0 stone", "1 0 0 redstone_wire", "2 0 0 piston[facing=east]", "1 0 1 redstone_wire", "1 -1 1 stone", "1 -1 2 stone", "1 0 2 repeater[facing=north,delay=4]", "1 0 3 stone", "2 0 3 redstone_wire", "2 -1 3 stone"},
            row(3, 14, "%d 0 0 white_glazed_terracotta"), row(3, 14, "%d 1 0 rail[shape=east_west]")));
        classic(out, "rails powered along", 7, 8, 60, "redstone_block", "air", join(row(0, 15, "%d -1 0 stone"), row(1, 12, "%d 0 0 powered_rail[shape=east_west]"), row(1, 12, "%d 0 1 activator_rail[shape=east_west]"), row(1, 12, "%d -1 1 stone")));
    }
}
