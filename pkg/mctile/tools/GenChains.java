// Writes chains.txt: hoppers, containers, comparators, redstone and carts next to each other in a small space, and what is where
// after every tick in vanilla: which hopper passes on what in which tick, and what comparators make of it.
//   scene N            everything is gone, a new one begins
//   p X Y Z STATE      a block is set, as a player would (flags 3)
//   i X Y Z SLOT ITEM COUNT
//   c ID KIND X Y Z    a cart on the middle of the rail there; KIND is hopper or chest
//   j ID SLOT ITEM COUNT
//   a                  all that is there before the first tick follows, as below
//   t                  a tick; then what is different from before:
//   > X Y Z STATE ITEMS      ITEMS is slot:item:count,... or - for what holds none
//   > k ID ITEMS
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.world.Container;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.vehicle.minecart.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;

public class GenChains {
    static final int X = 5, Y = -60, Z = 5, WIDE = 4, TALL = 3;
    static PrintWriter out;
    static Random random;
    static TickLevel level;
    static final Map<String, String> before = new TreeMap<>();
    static Item[] items;

    static void put(BlockPos p, BlockState s) {
        level.setBlock(p, s, 3);
        out.println("p " + TickLevel.at(p) + " " + Block.getId(s));
    }

    static ItemStack any() {
        Item item = items[random.nextInt(items.length)];
        int most = new ItemStack(item).getMaxStackSize();
        return new ItemStack(item, random.nextInt(4) == 0 ? most : 1 + random.nextInt(Math.min(most, 6)));
    }

    static String list(Container c) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack x = c.getItem(i);
            if (!x.isEmpty()) s.append(s.isEmpty() ? "" : ",").append(i).append(':').append(BuiltInRegistries.ITEM.getKey(x.getItem()).getPath()).append(':').append(x.getCount());
        }
        return s.isEmpty() ? "-" : s.toString();
    }

    static void look() {
        Map<String, String> now = new TreeMap<>();
        for (int y = 0; y < TALL; y++) for (int z = 0; z < WIDE; z++) for (int x = 0; x < WIDE; x++) {
            BlockPos p = new BlockPos(X + x, Y + y, Z + z);
            now.put(TickLevel.at(p), Block.getId(level.getBlockState(p)) + " " + (level.getBlockEntity(p) instanceof Container c ? list(c) : "-"));
        }
        for (Entity e : level.entities) if (e instanceof Container c) now.put("k " + e.getId(), list(c));
        now.forEach((k, v) -> { if (!v.equals(before.get(k))) out.println("> " + k + " " + v); });
        before.clear();
        before.putAll(now);
    }

    static Direction side() { return Direction.Plane.HORIZONTAL.getRandomDirection(net.minecraft.util.RandomSource.create(random.nextLong())); }

    static void fill(BlockPos p) {
        if (!(level.getBlockEntity(p) instanceof Container c)) return;
        for (int n = random.nextInt(4); n > 0; n--) {
            int slot = random.nextInt(Math.min(c.getContainerSize(), 9));
            ItemStack s = any();
            out.println("i " + TickLevel.at(p) + " " + slot + " " + BuiltInRegistries.ITEM.getKey(s.getItem()).getPath() + " " + s.getCount());
            c.setItem(slot, s);
            // As a menu does; a hopper given an item does not say so itself.
            c.setChanged();
        }
    }

    static BlockState hopper() {
        return Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, random.nextInt(3) == 0 ? Direction.DOWN : side());
    }

    /** `floor`: whether what needs ground may stand here. */
    static BlockState block(boolean floor) {
        int n = random.nextInt(floor ? 20 : 13);
        if (n < 7) return hopper();
        if (n < 9) return Blocks.BARREL.defaultBlockState();
        if (n < 10) return Blocks.STONE.defaultBlockState();
        if (n < 11) return Blocks.REDSTONE_LAMP.defaultBlockState();
        if (n < 13) return Blocks.AIR.defaultBlockState();
        if (n < 17) return Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, side()).setValue(ComparatorBlock.MODE, random.nextInt(4) == 0 ? ComparatorMode.SUBTRACT : ComparatorMode.COMPARE);
        return Blocks.REDSTONE_WIRE.defaultBlockState();
    }

    static void scene(int number) {
        out.println("scene " + number);
        random = new Random(number * 7919L);
        level = TickLevel.create(number, 1000);
        level.wake();
        before.clear();
        for (int z = -1; z <= WIDE; z++) for (int x = -1; x <= WIDE; x++) put(new BlockPos(X + x, Y - 1, Z + z), Blocks.STONE.defaultBlockState());
        List<BlockPos> places = new ArrayList<>();
        for (int y = 0; y < TALL; y++) for (int z = 0; z < WIDE; z++) for (int x = 0; x < WIDE; x++) places.add(new BlockPos(X + x, Y + y, Z + z));
        Collections.shuffle(places, random);
        // Every third has carts: a rail on the ground, or on a hopper, with a hopper or barrel over it.
        Set<BlockPos> taken = new HashSet<>();
        if (number % 3 == 0) for (int n = 1 + random.nextInt(2); n > 0; n--) {
            BlockPos low = new BlockPos(X + 2 * n - 1, Y, Z + random.nextInt(WIDE));
            boolean raised = random.nextBoolean();
            BlockPos rail = raised ? low.above() : low;
            if (raised) put(low, hopper());
            put(rail, Blocks.RAIL.defaultBlockState());
            BlockPos over = rail.above();
            if (random.nextInt(4) > 0) put(over, random.nextInt(3) == 0 ? Blocks.BARREL.defaultBlockState() : Blocks.HOPPER.defaultBlockState());
            taken.addAll(List.of(low, rail, over));
            boolean hopper = random.nextBoolean();
            AbstractMinecartContainer c = hopper ? new MinecartHopper(EntityTypes.HOPPER_MINECART, level) : new MinecartChest(EntityTypes.CHEST_MINECART, level);
            c.setPos(rail.getX() + 0.5, rail.getY() + 0.0625, rail.getZ() + 0.5);
            level.entities.add(c);
            out.println("c " + c.getId() + " " + (hopper ? "hopper" : "chest") + " " + TickLevel.at(rail));
            for (int i = random.nextInt(4); i > 0; i--) {
                int slot = random.nextInt(5);
                ItemStack s = any();
                out.println("j " + c.getId() + " " + slot + " " + BuiltInRegistries.ITEM.getKey(s.getItem()).getPath() + " " + s.getCount());
                c.setItem(slot, s);
            }
        }
        for (BlockPos p : places) if (!taken.contains(p)) {
            BlockState s = block(p.getY() == Y);
            if (!s.isAir()) put(p, s);
        }
        for (BlockPos p : places) fill(p);
        out.println("a");
        look();
        for (int t = 0; t < 100; t++) {
            if (t % 23 == 22) {
                // Somebody puts in more, or a block of redstone comes or goes outside.
                BlockPos p = places.get(random.nextInt(places.size()));
                if (random.nextBoolean()) fill(p);
                else {
                    BlockPos edge = new BlockPos(X - 1, Y + random.nextInt(2), Z + random.nextInt(WIDE));
                    put(edge, level.getBlockState(edge).isAir() ? Blocks.REDSTONE_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
            level.tickWhole();
            out.println("t");
            look();
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        int n = args.length > 1 ? Integer.parseInt(args[1]) : 240;
        Vanilla.load();
        items = new Item[] {Items.STONE, Items.STONE, Items.DIRT, Items.ENDER_PEARL, Items.IRON_SWORD};
        out = new PrintWriter(Files.newBufferedWriter(dir.resolve("chains.txt")));
        for (int i = 1; i <= n; i++) scene(i);
        out.println("end");
        out.close();
    }
}
