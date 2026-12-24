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
    static final RecipeManager RECIPES = recipes();
    static final List<Block> TILES = new ArrayList<>();
    static final List<String> NAMES = new ArrayList<>();
    static final Map<String, Integer> SKIPPED = new TreeMap<>();
    static final String[] ITEMS = {"dirt", "redstone", "iron_ingot", "ender_pearl", "wooden_sword", "stick"};

    static RecipeManager recipes() {
        List<HolderLookup.RegistryLookup<?>> known = new ArrayList<>();
        Rig.registries.listRegistries().forEach(known::add);
        var more = RegistryDataLoader.load(Rig.files, known, RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join();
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
        Rig.put(ServerLevel.class, c.l, "gameEventDispatcher", new net.minecraft.world.level.gameevent.GameEventDispatcher(c.l));
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        build.accept(all);
        all.values().removeIf(BlockState::isAir);
        Machines.lay(c, all);
        List<BlockPos> boxes = new ArrayList<>();
        boolean hoppers = false;
        for (BlockPos p : all.keySet()) {
            hoppers |= c.l.getBlockState(p).getBlock() instanceof HopperBlock;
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
        int moved = 0, last = holds(c, boxes, null);
        try {
            c.go();
            for (int i = 0; i < ticks; i++) {
                c.l.events.clear();
                if (i % every == 0 && i / every < changes) c.l.setBlock(C, i / every % 2 == 0 ? on : off, 3, 512);
                c.l.gameTick();
                var changed = new TreeMap<Integer, Integer>();
                IntArrayList v = c.l.events;
                for (int j = 0; j < v.size(); j += 1 + Machines.FIELDS[v.getInt(j)]) {
                    if (v.getInt(j) == Rig.WRITE) {
                        BlockPos p = new BlockPos(v.getInt(j + 1), v.getInt(j + 2), v.getInt(j + 3));
                        if (Math.abs(p.getX() - 8) > 7 || Math.abs(p.getZ() - 8) > 7) return skip("it leaves its chunk");
                        changed.put(Sim.packed(p), Block.getId(c.l.getBlockState(p)));
                    }
                    // A thing on the ground is not part of this world, and hoppers would take it.
                    if (v.getInt(j) == Rig.ENTITY && hoppers) return skip("things near hoppers");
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
        random(out, each * 10, salt);
        err.println("  skipped: " + SKIPPED);
        return NAMES.size();
    }

    private Works() {
    }
}
