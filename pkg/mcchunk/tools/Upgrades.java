import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.UpgradeData;

/**
 * Records what vanilla's own `UpgradeData.upgrade` does to chunks in random little worlds, on the stand-in level of
 * pkg/mcblock/fixtures (its classes must be on the class path): `java Upgrades OUT.bin`. No server is started.
 * The format is in upgrade_data_tests.blood.
 */
public final class Upgrades {
    static final Direction[] SIDEWAYS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    static BlockState chest(Block b, Direction facing, Random r) {
        BlockState s = b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, r.nextInt(5) == 0 ? SIDEWAYS[r.nextInt(4)] : facing);
        return r.nextInt(6) == 0 ? s.setValue(BlockStateProperties.CHEST_TYPE, ChestType.values()[r.nextInt(3)]) : s;
    }

    /** Puts a few blocks around `c` that have to do with `b`. */
    static void cluster(Sim.Case w, Block b, BlockPos c, Random r, List<BlockPos> placed) {
        List<BlockPos> cells = new ArrayList<>();
        BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1)).forEach(p -> cells.add(p.immutable()));
        double air = new double[] {0.2, 0.5, 0.7, 0.85}[r.nextInt(4)];
        Direction facing = SIDEWAYS[r.nextInt(4)];
        boolean chests = b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST, stem = b == Blocks.MELON_STEM || b == Blocks.PUMPKIN_STEM;
        for (BlockPos p : cells) {
            if (p.getY() < -64 || p.getY() > 319) continue;
            BlockState s;
            if (p.equals(c)) {
                s = Sim.state(b, r);
                if (chests) s = chest(b, facing, r);
                if (stem && r.nextInt(5) > 0) s = b.defaultBlockState().setValue(BlockStateProperties.AGE_7, 7);
            } else if (chests && r.nextInt(3) > 0 && p.getY() == c.getY()) {
                s = chest(r.nextInt(5) == 0 ? Blocks.TRAPPED_CHEST : r.nextInt(4) == 0 ? Blocks.CHEST : b, facing, r);
            } else if (stem && p.getY() == c.getY() && r.nextInt(3) == 0) {
                s = (r.nextBoolean() ? Blocks.MELON : Blocks.PUMPKIN).defaultBlockState();
            } else if (stem && p.equals(c.below()) && r.nextInt(4) > 0) {
                s = Blocks.FARMLAND.defaultBlockState();
            } else if (r.nextDouble() < air) {
                continue;
            } else {
                s = Sim.near(b, r);
            }
            if (s.isAir()) continue;
            w.put(p, s);
            placed.add(p);
        }
    }

    static CompoundTag tick(String kind, BlockPos p, Random r) {
        CompoundTag t = new CompoundTag();
        t.putString("i", kind);
        t.putInt("x", p.getX());
        t.putInt("y", p.getY());
        t.putInt("z", p.getZ());
        t.putInt("t", r.nextInt(40) - 4);
        t.putInt("p", r.nextInt(7) - 3);
        return t;
    }

    static void contents(Rig.SimLevel l, List<BlockPos> placed, IntArrayList out) {
        for (BlockPos p : placed) {
            if (l.getBlockEntity(p) instanceof ChestBlockEntity e) {
                int n = -1;
                for (int i = 0; i < 27; i++) if (!e.getItem(i).isEmpty()) n = (n == -1 ? 0 : 1 << 20) + i + 27 * (e.getItem(i).getCount() - 1);
                out.add(Sim.packed(p));
                out.add(n);
            }
        }
    }

    public static void main(String[] a) throws Exception {
        PrintStream said = new PrintStream(new FileOutputStream(java.io.FileDescriptor.out), true);
        Rig.boot();
        Sim.tables();
        List<Block> centres = new ArrayList<>(Sim.all);
        for (int i = 0; i < 100; i++) Collections.addAll(centres, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.MELON_STEM, Blocks.PUMPKIN_STEM);
        for (int i = 0; i < 20; i++) Collections.addAll(centres, Blocks.OAK_LEAVES, Blocks.OAK_FENCE, Blocks.OAK_STAIRS, Blocks.OAK_DOOR, Blocks.REDSTONE_WIRE, Blocks.TRIPWIRE, Blocks.VINE);
        int written = 0, broken = 0, changed = 0, swapped = 0;
        try (FileOutputStream out = new FileOutputStream(a[0])) {
            ByteBuffer head = ByteBuffer.allocate(8 + 4 * Sim.all.size()).order(ByteOrder.LITTLE_ENDIAN);
            head.putInt(0x31475055).putInt(Sim.all.size());
            for (Block b : Sim.all) head.putInt(b.getLootTable().map(t -> Rig.hash(t.identifier().getPath())).orElse(0));
            out.write(head.array());
            for (int n = 0; n < centres.size(); n++) {
                Random r = new Random(n * 7919L + 26);
                Block b = centres.get(n);
                Sim.Case w = new Sim.Case();
                Sim.conditions(w, r);
                w.crowd = 0;
                w.begin(r.nextLong());
                int cx = r.nextInt(3) - 1, cz = r.nextInt(3) - 1;
                List<BlockPos> placed = new ArrayList<>();
                for (int k = 0; k < 6; k++) {
                    int y = k == 0 ? -64 + r.nextInt(2) : k == 1 ? 319 - r.nextInt(2) : r.nextInt(380) - 62;
                    // Half of them at the chunk's edges, often its corners.
                    int x = r.nextBoolean() ? r.nextInt(16) : r.nextBoolean() ? 0 : 15, z = r.nextBoolean() ? r.nextInt(16) : r.nextBoolean() ? 0 : 15;
                    cluster(w, b, new BlockPos(cx * 16 + x, y, cz * 16 + z), r, placed);
                }
                placed = new ArrayList<>(new java.util.LinkedHashSet<>(placed));
                CompoundTag tag = new CompoundTag(), indices = new CompoundTag();
                Map<Integer, IntArrayList> marks = new java.util.TreeMap<>();
                for (BlockPos p : placed) {
                    if (p.getX() >> 4 == cx && p.getZ() >> 4 == cz && r.nextInt(5) > 0) marks.computeIfAbsent((p.getY() + 64) >> 4, k -> new IntArrayList()).add((p.getY() & 15) << 8 | (p.getZ() & 15) << 4 | p.getX() & 15);
                }
                boolean inOrder = r.nextBoolean();
                marks.forEach((k, v) -> {
                    if (inOrder) v.sort(null);
                    indices.putIntArray(String.valueOf(k), v.toIntArray());
                });
                tag.put("Indices", indices);
                tag.putByte("Sides", (byte) (r.nextInt(4) == 0 ? 0 : r.nextInt(256)));
                ListTag blocks = new ListTag(), fluids = new ListTag();
                for (int k = r.nextInt(4); k > 0; k--) {
                    BlockPos p = placed.get(r.nextInt(placed.size()));
                    blocks.add(tick(r.nextBoolean() ? "minecraft:air" : BuiltInRegistries.BLOCK.getKey(r.nextBoolean() ? w.l.getBlockState(p).getBlock() : Sim.all.get(r.nextInt(Sim.all.size()))).toString(), p, r));
                }
                for (int k = r.nextInt(4); k > 0; k--) fluids.add(tick(new String[] {"minecraft:empty", "minecraft:empty", "minecraft:water", "minecraft:lava"}[r.nextInt(4)], placed.get(r.nextInt(placed.size())), r));
                tag.put("neighbor_block_ticks", blocks);
                tag.put("neighbor_fluid_ticks", fluids);
                int item = 0;
                for (BlockPos p : placed) {
                    if (w.l.getBlockEntity(p) instanceof ChestBlockEntity e) {
                        e.setItem(item % 27, new ItemStack(Items.STONE, 1 + item / 27));
                        item++;
                    }
                }
                IntArrayList before = new IntArrayList(), after = new IntArrayList();
                contents(w.l, placed, before);
                LevelChunk chunk = w.l.getChunk(cx, cz);
                UpgradeData data = new UpgradeData(tag, chunk);
                Rig.put(ChunkAccess.class, chunk, "upgradeData", data);
                // The blocks as they are now: a comparator beside a chest is told of the items, and falls off if nothing holds it.
                IntArrayList start = new IntArrayList();
                java.util.LinkedHashSet<BlockPos> around = new java.util.LinkedHashSet<>(placed);
                for (BlockPos p : placed) for (Direction d : Direction.values()) around.add(p.relative(d));
                for (BlockPos p : around) {
                    if (p.getY() < -64 || p.getY() > 319 || w.l.getBlockState(p).isAir()) continue;
                    start.add(Sim.packed(p));
                    start.add(Block.getId(w.l.getBlockState(p)));
                }
                CompoundTag opaque = new CompoundTag();
                opaque.put("UpgradeData", data.write());
                ByteArrayOutputStream nbt = new ByteArrayOutputStream();
                NbtIo.writeAnyTag(opaque, new DataOutputStream(nbt));
                while (nbt.size() % 4 != 0) nbt.write(0);
                w.go();
                try {
                    data.upgrade(chunk);
                } catch (Throwable t) {
                    broken++;
                    said.println(b + ": " + t + " " + (t.getStackTrace().length > 0 ? t.getStackTrace()[0] : ""));
                    continue;
                }
                w.l.logging = false;
                if (!data.isEmpty()) throw new IllegalStateException("something is left to upgrade");
                contents(w.l, placed, after);
                if (!before.equals(after)) swapped++;
                if (!w.l.events.isEmpty()) changed++;
                IntArrayList c = new IntArrayList();
                c.add((int) w.seed);
                c.add((int) (w.seed >> 32));
                c.add(w.env.pack());
                c.add(w.env.time);
                c.add(cx);
                c.add(cz);
                c.add((int) w.l.rngState());
                c.add((int) (w.l.rngState() >> 32));
                for (IntArrayList l : List.of(start, before, w.l.events, after)) {
                    c.add(l.size());
                    c.addAll(l);
                }
                ByteBuffer o = ByteBuffer.allocate(8 + 4 * c.size() + nbt.size()).order(ByteOrder.LITTLE_ENDIAN);
                o.putInt(c.size() + 1 + nbt.size() / 4);
                for (int v : c) o.putInt(v);
                o.putInt(nbt.size() / 4);
                o.put(nbt.toByteArray());
                out.write(o.array());
                written++;
            }
        }
        said.println("cases " + written + ", vanilla threw " + broken + ", with events " + changed + ", contents swapped " + swapped);
        System.exit(0);
    }
}
