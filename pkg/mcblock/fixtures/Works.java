import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Machines with block entities at work: hoppers, droppers, crafters, containers read by comparators, sculk sensors. The whole server
 * has to do the same (`pkg/bmc/works_tests.blood`), so only what is there after each tick is written down, not how it came about.
 *
 * A file: "MCW1"; per machine its length in ints, then name hash, every, changes, ticks, on, off, blocks placed (cell, state),
 * containers (cell), what they hold (container, slot, item, count), then per tick the cells that changed (cell, state) and what the
 * containers hold, or -1 when that is as before. Every list has its length before it.
 */
final class Works {
    static final int WORKS = 23;
    static final BlockPos C = Sim.C;
    /** Everything a data pack may change while the server runs. */
    static net.minecraft.core.RegistryAccess MORE;
    static final RecipeManager RECIPES = recipes();
    /**
     * With things on the ground (Loose), a file of its own, "MCW2": after what the containers hold come the things that lie there at
     * first (item, count, place and motion as six doubles); each tick begins with the state of the level's random source and ends
     * with the things there, in the order they came (item, count, place as three doubles).
     */
    static boolean loose;
    static Consumer<Rig.SimLevel> thrown = l -> {};
    static final int MANY = 40;

    static void two(IntArrayList o, long v) {
        o.add((int) v);
        o.add((int) (v >> 32));
    }

    static void things(Rig.SimLevel l, IntArrayList o, boolean motion) {
        int at = o.size(), n = 0;
        o.add(0);
        for (var e : l.entities) {
            if (e.isRemoved() || !(e instanceof net.minecraft.world.entity.item.ItemEntity i)) continue;
            n++;
            o.add(BuiltInRegistries.ITEM.getId(i.getItem().getItem()));
            o.add(i.getItem().getCount());
            for (double d : new double[] {i.getX(), i.getY(), i.getZ()}) two(o, Double.doubleToRawLongBits(d));
            var m = i.getDeltaMovement();
            if (motion) for (double d : new double[] {m.x, m.y, m.z}) two(o, Double.doubleToRawLongBits(d));
        }
        o.set(at, n);
    }
    static final List<Block> TILES = new ArrayList<>();
    static final List<String> NAMES = new ArrayList<>();
    static final Map<String, Integer> SKIPPED = new TreeMap<>();
    static final String[] ITEMS = {"dirt", "redstone", "iron_ingot", "ender_pearl", "wooden_sword", "stick"};

    static RecipeManager recipes() {
        List<HolderLookup.RegistryLookup<?>> known = new ArrayList<>();
        Rig.registries.listRegistries().forEach(known::add);
        var more = RegistryDataLoader.load(Rig.files, known, RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join();
        MORE = more;
        return new RecipeManager(more);
    }

    static void tile(int weight, String... names) {
        for (int i = 0; i < weight; i++) TILES.add(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(names[i % names.length])));
    }

    static ItemStack stack(String item, int count) {
        Item i = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(item));
        return new ItemStack(i, Math.min(count, new ItemStack(i).getMaxStackSize()));
    }

    interface Filler {
        void fill(BlockPos p, Container c);
    }

    static int holds(Sim.Case c, List<BlockPos> boxes, IntArrayList out) {
        int h = 7;
        for (int b = 0; b < boxes.size(); b++) {
            if (!(c.l.getBlockEntity(boxes.get(b)) instanceof Container m)) continue;
            for (int s = 0; s < m.getContainerSize(); s++) {
                ItemStack i = m.getItem(s);
                if (i.isEmpty()) continue;
                int id = BuiltInRegistries.ITEM.getId(i.getItem());
                for (int v : new int[] {b, s, id, i.getCount()}) {
                    h = h * 31 + v;
                    if (out != null) out.add(v);
                }
            }
        }
        return h;
    }

    static boolean work(OutputStream out, String name, long seed, int every, int changes, int ticks, BlockState on, BlockState off, int least, Consumer<Map<BlockPos, BlockState>> build, Filler filler) throws IOException {
        Sim.Case c = new Sim.Case();
        c.env.time = 1000;
        c.begin(seed);
        c.placed.clear();
        c.l.works = true;
        c.l.loose = loose;
        Rig.put(ServerLevel.class, c.l, "gameEventDispatcher", new net.minecraft.world.level.gameevent.GameEventDispatcher(c.l));
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        build.accept(all);
        all.values().removeIf(BlockState::isAir);
        if (loose) {
            var rest = Loose.settled(all);
            if (rest != all) {
                all.clear();
                all.putAll(rest);
            }
        }
        Machines.lay(c, all);
        List<BlockPos> boxes = new ArrayList<>();
        boolean feels = false;
        for (BlockPos p : all.keySet()) {
            Block k = c.l.getBlockState(p).getBlock();
            feels |= k instanceof HopperBlock || k instanceof net.minecraft.world.level.block.SculkSensorBlock;
            if (c.l.getBlockEntity(p) instanceof Container m) {
                boxes.add(p);
                filler.fill(p, m);
            }
        }
        // Filling them told comparators, which asked for ticks.
        c.l.bt.clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(-60, 0, -60, 60, 200, 60));
        ((java.util.Collection<?>) Rig.get(ServerLevel.class, c.l, "blockEvents")).clear();
        IntArrayList o = new IntArrayList();
        for (int v : new int[] {Rig.hash(name), every, changes, ticks, Block.getId(on), Block.getId(off)}) o.add(v);
        o.add(c.placed.size() / 2);
        for (int i = 0; i < c.placed.size(); i += 2) {
            // As it stands now: filling may have changed what a container looks like.
            int k = c.placed.getInt(i);
            o.add(k);
            o.add(Block.getId(c.l.getBlockState(cell(k))));
        }
        o.add(boxes.size());
        for (BlockPos p : boxes) o.add(Sim.packed(p));
        IntArrayList held = new IntArrayList();
        holds(c, boxes, held);
        o.add(held.size() / 4);
        o.addAll(held);
        if (loose) {
            c.l.entities.clear();
            c.l.placedIn.clear();
            c.l.ids = 0;
            thrown.accept(c.l);
            things(c.l, o, true);
        }
        int moved = 0, last = holds(c, boxes, null);
        try {
            c.go();
            for (int i = 0; i < ticks; i++) {
                c.l.events.clear();
                if (loose) two(o, c.l.rngState());
                if (i % every == 0 && i / every < changes) c.l.setBlock(C, i / every % 2 == 0 ? on : off, 3, 512);
                if (!loose && lucky(c, boxes)) return skip("a dropper chooses by chance");
                c.l.gameTick();
                var changed = new TreeMap<Integer, Integer>();
                IntArrayList v = c.l.events;
                for (int j = 0; j < v.size(); j += 1 + Machines.FIELDS[v.getInt(j)]) {
                    if (v.getInt(j) == Rig.WRITE) {
                        BlockPos p = new BlockPos(v.getInt(j + 1), v.getInt(j + 2), v.getInt(j + 3));
                        if (Math.abs(p.getX() - 8) > 7 || Math.abs(p.getZ() - 8) > 7) return skip("it leaves its chunk");
                        changed.put(Sim.packed(p), Block.getId(c.l.getBlockState(p)));
                    }
                    // A thing on the ground is not part of this world: hoppers would take it, sensors hear it land. Those by hand throw nothing to theirs.
                    if (!loose && v.getInt(j) == Rig.ENTITY && feels && name.startsWith("random")) return skip("things near hoppers or sensors");
                }
                if (v.size() > Machines.MOST) return skip("too much at once");
                moved += changed.size();
                o.add(changed.size());
                changed.forEach((k, s) -> {
                    o.add((int) k);
                    o.add((int) s);
                });
                int h = holds(c, boxes, null);
                if (h == last) o.add(-1); else {
                    moved++;
                    held.clear();
                    holds(c, boxes, held);
                    o.add(held.size() / 4);
                    o.addAll(held);
                }
                last = h;
                if (loose) {
                    if (c.l.strange) return skip("something else than an item");
                    if (c.l.entities.size() > MANY) return skip("too many things");
                    for (var e : c.l.entities) if (Math.abs(e.getX() - 8.5) > 7 || Math.abs(e.getZ() - 8.5) > 7 || e.getY() < 52) return skip("a thing leaves its chunk");
                    things(c.l, o, false);
                }
            }
        } catch (RuntimeException | StackOverflowError | ExceptionInInitializerError t) {
            Sim.failed(on.getBlock(), t);
            return false;
        }
        if (moved < least) return skip("hardly moves");
        ByteBuffer b = ByteBuffer.allocate(4 + 4 * o.size()).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(o.size());
        for (int i = 0; i < o.size(); i++) b.putInt(o.getInt(i));
        out.write(b.array());
        NAMES.add(name);
        return true;
    }

    /** Whether a dropper that has its signal, so will work soon, has more than one stack to choose from: by chance, which no two worlds share. */
    static boolean lucky(Sim.Case c, List<BlockPos> boxes) {
        for (BlockPos p : boxes) {
            BlockState s = c.l.getBlockState(p);
            if (!(s.getBlock() instanceof net.minecraft.world.level.block.DispenserBlock) || !s.getValue(net.minecraft.world.level.block.DispenserBlock.TRIGGERED)) continue;
            Container m = (Container) c.l.getBlockEntity(p);
            int stacks = 0;
            for (int i = 0; i < m.getContainerSize(); i++) if (!m.getItem(i).isEmpty()) stacks++;
            if (stacks > 1) return true;
        }
        return false;
    }

    static boolean skip(String why) {
        SKIPPED.merge(why, 1, Integer::sum);
        return false;
    }

    static BlockPos cell(int k) {
        return new BlockPos((k & 255) - 64, (k >> 8 & 4095) - 64, (k >> 20) - 64);
    }

    static void random(OutputStream out, int n, long salt) throws IOException {
        tile(16, "hopper");
        tile(8, "dropper", "dispenser");
        tile(6, "crafter");
        tile(8, "barrel", "chest", "decorated_pot", "chiseled_bookshelf", "trapped_chest", "copper_chest", "shulker_box", "jukebox");
        tile(8, "comparator");
        tile(4, "sculk_sensor", "calibrated_sculk_sensor");
        for (int kept = 0, k = 0; kept < n && k < n * 60; k++) {
            long seed = salt * 1000003L + k * 104729L + 11;
            Random r = new Random(seed);
            double full = 0.3 + r.nextDouble() * 0.6;
            int half = 2 + r.nextInt(2), high = 2 + r.nextInt(3), every = 1 + r.nextInt(r.nextBoolean() ? 6 : 20);
            if (work(out, "random " + k, seed, every, 4 + r.nextInt(12), 100, Blocks.REDSTONE_BLOCK.defaultBlockState(), Blocks.AIR.defaultBlockState(), 25, all -> {
                for (int x = 8 - half; x <= 8 + half; x++) for (int z = 8 - half; z <= 8 + half; z++) {
                    all.put(new BlockPos(x, 62, z), Blocks.STONE.defaultBlockState());
                    for (int y = 63; y < 63 + high; y++) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (p.equals(C) || r.nextDouble() > full) continue;
                        Block b = r.nextInt(5) < 2 ? TILES.get(r.nextInt(TILES.size())) : Machines.PARTS.get(r.nextInt(Machines.PARTS.size()));
                        // These become entities, which this world has none of.
                        if (b == Blocks.TNT || b == Blocks.SAND) b = Blocks.STONE;
                        all.put(p, turned(b, r));
                    }
                }
            }, (p, m) -> {
                if (r.nextInt(5) == 0) return;
                int filled = r.nextInt(3) == 0 ? m.getContainerSize() : 1 + r.nextInt(Math.min(4, m.getContainerSize()));
                boolean one = m.getContainerSize() == 9 && !(m instanceof net.minecraft.world.level.block.entity.CrafterBlockEntity);
                String same = ITEMS[r.nextInt(ITEMS.length)];
                for (int s = 0; s < filled; s++) {
                    // Droppers with one stack need no luck to choose it.
                    if (one && s > 0) break;
                    ItemStack i = stack(r.nextInt(3) == 0 ? ITEMS[r.nextInt(ITEMS.length)] : same, 1 + r.nextInt(r.nextBoolean() ? 3 : 64));
                    if (m.canPlaceItem(s, i)) m.setItem(s, i);
                }
            })) kept++;
        }
    }

    static BlockState turned(Block b, Random r) {
        BlockState s = Machines.turned(b.defaultBlockState(), r);
        for (var p : new net.minecraft.world.level.block.state.properties.Property<?>[] {net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING_HOPPER, net.minecraft.world.level.block.state.properties.BlockStateProperties.ORIENTATION}) {
            if (s.hasProperty(p)) s = Machines.turned(s, p, r);
        }
        return s;
    }

    static int record(OutputStream out, int each, long salt, java.io.PrintStream err) throws IOException {
        out.write(new byte[] {'M', 'C', 'W', '1'});
        classics(out);
        err.println("  by hand: " + NAMES.size());
        random(out, each * 10, salt);
        err.println("  skipped: " + SKIPPED);
        return NAMES.size();
    }

    /** A machine by hand, all four ways: lines as `Machines.classic`; `fill` as `dx dy dz slot item count`. */
    static void classic(OutputStream out, String name, int every, int changes, String on, String off, String[] lines, String... fill) throws IOException {
        for (var turn : net.minecraft.world.level.block.Rotation.values()) {
            Map<BlockPos, List<String[]>> into = new LinkedHashMap<>();
            for (String f : fill) {
                String[] w = f.split(" ");
                into.computeIfAbsent(at(w, turn), k -> new ArrayList<>()).add(w);
            }
            int[] filled = {0};
            int failed = Sim.failures.size();
            boolean done = work(out, name + " " + turn, (name + turn).hashCode(), every, changes, 100, Machines.state(on).rotate(turn), Machines.state(off).rotate(turn), 5, all -> {
                for (String line : lines) {
                    String[] w = line.split(" ");
                    all.put(at(w, turn), Machines.state(w[3]).rotate(turn));
                }
            }, (p, m) -> {
                for (String[] w : into.getOrDefault(p, List.of())) {
                    m.setItem(Integer.parseInt(w[3]), stack(w[4], Integer.parseInt(w[5])));
                    filled[0]++;
                }
            });
            if (!done || filled[0] != fill.length || Sim.failures.size() != failed) throw new IllegalStateException(name + " did not run: " + SKIPPED + " " + Sim.failures + " " + filled[0]);
        }
    }

    static BlockPos at(String[] w, net.minecraft.world.level.block.Rotation turn) {
        return C.offset(new BlockPos(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2])).rotate(turn));
    }

    static void classics(OutputStream out) throws IOException {
        // The usual sorter: 41 of its item and four fillers hold the filter hopper; a torch locks the one below.
        String[] sorter = Machines.join(Machines.row(-4, 3, "%d 3 0 hopper[facing=east]"), new String[] {
            "4 3 0 chest", "-4 4 0 chest", "0 2 0 hopper[facing=south]", "0 2 1 comparator[facing=north]", "0 1 1 stone", "0 1 2 stone", "0 2 2 redstone_wire", "0 1 3 stone", "0 2 3 redstone_wire", "0 0 2 repeater[facing=south]", "0 -1 2 stone",
            "0 0 3 redstone_wire", "0 -1 3 stone", "0 0 1 stone", "0 1 0 hopper[facing=down]", "0 0 0 barrel", "2 2 0 hopper[facing=south]", "2 2 1 comparator[facing=north]", "2 1 1 stone", "2 2 2 redstone_lamp", "2 1 0 hopper[facing=west]", "1 1 0 dropper[facing=west]", "-3 2 0 stone"});
        String[] things = {"-4 4 0 0 redstone 20", "-4 4 0 1 dirt 9", "-4 4 0 2 redstone 5", "-4 4 0 3 ender_pearl 3", "0 2 0 0 redstone 41", "0 2 0 1 stick 1", "0 2 0 2 stick 1", "0 2 0 3 stick 1", "0 2 0 4 stick 1", "2 2 0 0 dirt 18", "2 2 0 1 stick 1"};
        // The middle is the barrel that gets what is sorted out; nothing has to be switched.
        classic(out, "item sorter", 50, 1, "barrel", "barrel", sorter, things);
        for (int n : new int[] {1, 5, 17}) {
            classic(out, "hopper clock " + n, 30, 2, "redstone_block", "stone", new String[] {"1 0 1 hopper[facing=east]", "2 0 1 hopper[facing=west]", "1 0 2 comparator[facing=north]", "1 -1 2 stone", "1 0 3 redstone_wire", "1 -1 3 stone", "2 0 2 comparator[facing=north]", "2 -1 2 stone",
                "2 0 3 stone", "3 0 3 redstone_wall_torch[facing=east]", "3 0 1 redstone_lamp", "1 0 4 waxed_copper_bulb", "0 0 1 sticky_piston[facing=south]", "0 0 2 redstone_block"}, "1 0 1 0 dirt " + n, "2 0 1 1 stick 2");
        }
        classic(out, "dropper line", 4, 25, "redstone_block", "air", new String[] {"1 0 0 dropper[facing=up]", "1 1 0 dropper[facing=up]", "1 2 0 dropper[facing=east]", "2 2 0 dropper[facing=east]", "3 2 0 chest", "0 1 0 observer[facing=down]", "0 2 0 redstone_lamp", "3 2 1 comparator[facing=north]", "3 1 1 stone",
            "3 2 2 redstone_lamp", "2 1 0 comparator[facing=west]", "2 0 0 stone", "3 1 0 redstone_lamp", "1 0 1 hopper[facing=north]", "1 1 1 barrel"}, "1 0 0 0 dirt 7", "1 1 1 0 dirt 30");
        for (String front : new String[] {"chest", "crafter[orientation=east_up]", "hopper[facing=down]", "decorated_pot"}) {
            classic(out, "crafter into " + front, 12, 8, "redstone_block", "air", new String[] {"1 0 0 crafter[orientation=east_up]", "2 0 0 " + front, "1 1 0 hopper[facing=down]", "1 2 0 barrel", "1 0 1 comparator[facing=north]", "1 -1 1 stone", "1 0 2 redstone_lamp", "1 0 -1 observer[facing=south]", "1 0 -2 redstone_lamp",
                "2 -1 0 barrel", "2 0 1 comparator[facing=north]", "2 -1 1 stone", "2 0 2 redstone_wire", "2 -1 2 stone"}, Machines.join(Machines.row(0, 8, "1 0 0 %d iron_ingot 2"), new String[] {"1 2 0 0 iron_ingot 50"}));
        }
        classic(out, "crafter, sticks make nothing", 9, 8, "redstone_block", "air", new String[] {"1 0 0 crafter[orientation=up_north]", "1 1 0 dropper[facing=up]", "1 2 0 barrel", "1 0 1 comparator[facing=north]", "1 -1 1 stone", "1 0 2 redstone_lamp"}, "1 0 0 0 stick 3", "1 0 0 4 dirt 2", "1 1 0 0 dirt 4");
        // Sensors, their comparators, and the filter: power into the calibrated one's side picks what it hears.
        classic(out, "sculk sensor", 45, 3, "redstone_block", "air", new String[] {"1 0 0 piston[facing=up]", "4 0 0 sculk_sensor", "4 -1 0 stone", "5 0 0 comparator[facing=west]", "5 -1 0 stone", "6 0 0 redstone_lamp", "4 0 1 redstone_lamp", "3 0 3 sculk_sensor", "3 -1 3 stone", "3 0 4 observer[facing=north]", "3 0 5 waxed_copper_bulb", "4 0 3 white_wool"});
        for (int power = 0; power <= 15; power++) {
            // A barrel's fill gives the filter its strength.
            int stacks = power == 0 ? 0 : Math.min(27, (int) Math.ceil((power - 1) * 27 / 14.0 + 0.01));
            String[] lines = {"1 0 0 piston[facing=up]", "0 0 3 oak_trapdoor[facing=west]", "-1 0 0 iron_trapdoor", "5 0 0 calibrated_sculk_sensor[facing=west]", "5 -1 0 stone", "6 0 0 comparator[facing=east]", "6 -1 0 stone", "7 0 0 barrel", "5 0 1 comparator[facing=north]", "5 -1 1 stone", "5 0 2 redstone_lamp", "4 0 0 redstone_wire", "4 -1 0 stone",
                "0 1 1 copper_bulb", "3 0 -2 note_block", "2 0 -2 stone", "0 0 -1 redstone_wire", "0 -1 -1 stone", "1 0 -1 redstone_wire", "1 -1 -1 stone", "1 -1 -2 stone", "1 0 -2 redstone_wire", "2 0 -1 repeater[facing=west]", "2 -1 -1 stone", "3 0 -1 stone"};
            classic(out, "calibrated sensor " + power, 24, 4, "redstone_block", "air", lines, stacks == 0 ? new String[0] : Machines.row(0, stacks - 1, "7 0 0 %d dirt 64"));
        }
    }

    private Works() {
    }
}
