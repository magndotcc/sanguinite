

import java.io.IOException;
import java.io.OutputStream;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Machines in which things lie on the ground: thrown by droppers and dispensers, spilt, carried by water, sliding on ice, pushed by
 * pistons, pressing plates, taken by hoppers, burning in lava. After each tick every thing has to be where vanilla's is, to the last
 * bit (`pkg/bmc/loose_tests.blood`). The file is that of `Works`, with what `Works.loose` adds.
 */
final class Loose {
    static final int LOOSE = 24;
    static final List<Block> PARTS = new ArrayList<>();
    static final String[] ITEMS = {"dirt", "redstone", "iron_ingot", "wooden_sword", "stick", "netherite_ingot", "cobblestone", "snowball"};

    static void part(int weight, String... names) {
        for (int i = 0; i < weight; i++) PARTS.add(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(names[i % names.length])));
    }

    static void parts() {
        part(14, "hopper");
        part(16, "dropper", "dropper", "dispenser");
        part(12, "sticky_piston", "piston");
        part(8, "observer");
        part(10, "redstone_wire");
        part(8, "repeater", "comparator");
        part(3, "redstone_block");
        part(8, "ice", "packed_ice", "blue_ice", "frosted_ice");
        part(9, "water");
        part(3, "lava");
        part(10, "oak_pressure_plate", "stone_pressure_plate", "light_weighted_pressure_plate", "heavy_weighted_pressure_plate");
        part(6, "tripwire", "tripwire", "tripwire_hook");
        part(8, "slime_block", "honey_block");
        part(5, "soul_sand", "magma_block", "cobweb");
        part(10, "oak_slab", "stone_stairs", "oak_fence", "cobblestone_wall", "oak_trapdoor", "iron_trapdoor", "stone_button", "white_carpet");
        part(6, "chest", "barrel", "crafter");
        part(4, "powered_rail", "redstone_lamp", "note_block");
        part(12, "stone");
    }

    /** Lets water and lava run until they stand still, so that a machine begins at rest. */
    static Map<BlockPos, BlockState> settled(Map<BlockPos, BlockState> all) {
        if (all.values().stream().allMatch(s -> s.getFluidState().isEmpty())) return all;
        Sim.Case c = new Sim.Case();
        c.env.time = 1000;
        c.begin(5);
        c.l.works = true;
        Rig.put(net.minecraft.server.level.ServerLevel.class, c.l, "gameEventDispatcher", new net.minecraft.world.level.gameevent.GameEventDispatcher(c.l));
        Machines.lay(c, all);
        for (BlockPos p : all.keySet()) {
            var f = c.l.getFluidState(p);
            if (!f.isEmpty()) c.l.scheduleTick(p, f.getType(), 1);
        }
        for (int i = 0; i < 200; i++) c.l.gameTick();
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (int y = 50; y < 82; y++) for (int z = 1; z < 16; z++) for (int x = 1; x < 16; x++) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = c.l.getBlockState(p);
            if (!s.isAir() && !s.is(Blocks.MOVING_PISTON) && !p.equals(Sim.C)) out.put(p, s);
        }
        return out;
    }

    static void random(OutputStream out, int n, long salt) throws IOException {
        parts();
        for (int kept = 0, k = 0; kept < n && k < n * 40; k++) {
            long seed = salt * 1000003L + k * 130363L + 17;
            Random r = new Random(seed);
            double full = 0.15 + r.nextDouble() * 0.5;
            int half = 2 + r.nextInt(3), high = 2 + r.nextInt(3), every = 2 + r.nextInt(r.nextBoolean() ? 6 : 20), lying = r.nextInt(7);
            Works.thrown = l -> {
                for (int i = 0; i < lying; i++) {
                    ItemEntity e = new ItemEntity(l, 8.5 + (r.nextDouble() * 2 - 1) * half, 64 + r.nextDouble() * high, 8.5 + (r.nextDouble() * 2 - 1) * half, Works.stack(ITEMS[r.nextInt(ITEMS.length)], 1 + r.nextInt(r.nextBoolean() ? 3 : 64)),
                        r.nextDouble() * 0.4 - 0.2, r.nextDouble() * 0.3, r.nextDouble() * 0.4 - 0.2);
                    l.addFreshEntity(e);
                }
            };
            if (Works.work(out, "loose " + k, seed, every, 4 + r.nextInt(16), 100, Blocks.REDSTONE_BLOCK.defaultBlockState(), Blocks.AIR.defaultBlockState(), 8, all -> {
                for (int x = 7 - half; x <= 9 + half; x++) for (int z = 7 - half; z <= 9 + half; z++) {
                    boolean wall = Math.abs(x - 8) > half || Math.abs(z - 8) > half;
                    all.put(new BlockPos(x, 62, z), Blocks.STONE.defaultBlockState());
                    for (int y = 63; y < 64 + high; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (wall) all.put(p, Blocks.GLASS.defaultBlockState());
                        else if (!p.equals(Sim.C) && y < 63 + high && r.nextDouble() < full) all.put(p, Works.turned(PARTS.get(r.nextInt(PARTS.size())), r));
                    }
                }
            }, (p, m) -> {
                if (r.nextInt(6) == 0) return;
                int filled = 1 + r.nextInt(Math.min(4, m.getContainerSize()));
                for (int s = 0; s < filled; s++) {
                    var i = Works.stack(ITEMS[r.nextInt(ITEMS.length)], 1 + r.nextInt(r.nextBoolean() ? 3 : 64));
                    if (m.canPlaceItem(s, i)) m.setItem(s, i);
                }
            })) kept++;
        }
        Works.thrown = l -> {};
    }

    static void classics(OutputStream out) throws IOException {
        String[] floor = Machines.join(Machines.row(0, 6, "%d -1 0 stone"), Machines.row(0, 6, "%d 0 1 glass"), Machines.row(0, 6, "%d 0 -1 glass"));
        String on = "redstone_block", off = "air";
        Works.classic(out, "dropper onto a plate", 8, 10, on, off, Machines.join(floor, new String[] {"1 0 0 dropper[facing=east]", "3 0 0 oak_pressure_plate", "4 0 0 stone", "3 -2 0 redstone_lamp"}), "1 0 0 0 dirt 9", "1 0 0 1 stick 4");
        Works.classic(out, "dropper over a hopper", 8, 10, on, off, Machines.join(floor, new String[] {"1 0 0 dropper[facing=east]", "2 -1 0 hopper[facing=down]", "2 -2 0 barrel", "3 0 0 stone"}), "1 0 0 0 dirt 9", "1 0 0 3 iron_ingot 9");
        for (String ice : new String[] {"ice", "packed_ice", "blue_ice", "slime_block", "honey_block", "soul_sand"})
            Works.classic(out, "dropper along " + ice, 8, 10, on, off, Machines.join(floor, Machines.row(2, 6, "%d -1 0 " + ice), new String[] {"1 0 0 dropper[facing=east]", "6 0 0 stone"}), "1 0 0 0 dirt 9", "1 0 0 1 stick 4");
        Works.classic(out, "a stream to a hopper", 8, 10, on, off, Machines.join(floor, new String[] {"1 0 0 dropper[facing=up]", "1 1 1 glass", "1 1 -1 glass", "0 1 0 glass", "1 1 0 water", "5 -1 0 hopper[facing=down]", "5 -2 0 barrel", "6 0 0 stone", "2 1 1 glass", "2 1 -1 glass"}), "1 0 0 0 dirt 9", "1 0 0 1 stick 4");
        Works.classic(out, "dropper into lava", 8, 10, on, off, Machines.join(floor, new String[] {"1 0 0 dropper[facing=east]", "2 -1 0 lava", "2 -2 0 stone", "2 -1 1 stone", "2 -1 -1 stone", "3 0 0 stone", "2 1 0 glass"}), "1 0 0 0 dirt 5", "1 0 0 1 netherite_ingot 5");
        Works.classic(out, "dropper onto a tripwire", 20, 5, on, off, Machines.join(floor, new String[] {"1 0 0 dropper[facing=east]", "3 0 0 tripwire[attached=true,north=true,south=true]", "3 0 1 tripwire_hook[facing=north,attached=true]", "3 0 2 stone", "3 0 -1 tripwire_hook[facing=south,attached=true]", "3 0 -2 stone", "4 0 0 stone", "4 1 0 glass", "2 1 0 glass", "3 1 0 glass", "3 -1 1 stone", "3 -1 -1 stone", "2 0 2 glass", "4 0 2 glass", "2 0 -2 glass", "4 0 -2 glass"}), "1 0 0 0 dirt 5");
        for (String push : new String[] {"stone", "slime_block", "honey_block"})
            Works.classic(out, "a piston under things with " + push, 10, 8, on, off, Machines.join(floor, new String[] {"1 0 0 sticky_piston[facing=up]", "1 1 0 " + push, "1 2 1 dropper[facing=north]", "0 2 0 glass", "2 2 0 glass", "1 2 -1 glass", "0 1 1 redstone_block"}), "1 2 1 0 dirt 9");
        Works.classic(out, "a chest that is pushed off", 10, 3, on, off, Machines.join(floor, new String[] {"1 0 0 piston[facing=east]", "2 0 0 redstone_wire", "3 0 0 repeater[facing=west]", "4 0 0 stone"}), new String[0]);
    }

    static int record(OutputStream out, int each, long salt, java.io.PrintStream err) throws IOException {
        out.write(new byte[] {'M', 'C', 'W', '2'});
        Works.loose = true;
        classics(out);
        err.println("  by hand: " + Works.NAMES.size());
        random(out, each * 20, salt);
        err.println("  with loose things: " + Works.NAMES.size() + ", skipped: " + Works.SKIPPED);
        Works.SKIPPED.clear();
        // The machines of `Works`, now with those it leaves out.
        Works.random(out, each * 10, salt);
        err.println("  skipped: " + Works.SKIPPED);
        return Works.NAMES.size();
    }

    private Loose() {
    }
}
