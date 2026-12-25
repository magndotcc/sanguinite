import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Random little worlds around one block, one vanilla operation each, and everything vanilla did.
 * `java Sim OP OUT.bin PER_BLOCK`. The format is in `replay_tests.blood`, which replays the file.
 */
public final class Sim {
    static final int SET = 0, DESTROY = 1, SHAPE = 2, NEIGHBOR = 3, TICK = 4, RANDOM = 5, SURVIVE = 6, SIGNAL = 7, PRECIP = 8;
    static final String[] OPS = {"set", "destroy", "shape", "neighbor", "tick", "random", "survive", "signal", "precip", "place", "use", "item", "attack", "break", "blast", "step", "fall", "inside", "shot", "pour", "call", "scene", "machine", "works", "loose"};
    static final int MAX_EVENTS = 6000;
    static final BlockPos C = new BlockPos(8, 64, 8);
    static final Direction[] DIRS = Direction.values();

    static final Map<Class<?>, List<Block>> families = new HashMap<>();
    static final List<Block> all = new ArrayList<>();
    static Block[] redstone, soils, solids;
    static final Map<String, Integer> failures = new TreeMap<>();

    static void tables() {
        for (Block b : BuiltInRegistries.BLOCK) {
            all.add(b);
            families.computeIfAbsent(b.getClass(), k -> new ArrayList<>()).add(b);
        }
        redstone = new Block[] {Blocks.REDSTONE_WIRE, Blocks.REDSTONE_WIRE, Blocks.REDSTONE_TORCH, Blocks.REDSTONE_WALL_TORCH, Blocks.REPEATER, Blocks.COMPARATOR, Blocks.LEVER, Blocks.REDSTONE_BLOCK,
            Blocks.OBSERVER, Blocks.PISTON, Blocks.STICKY_PISTON, Blocks.REDSTONE_LAMP, Blocks.STONE_BUTTON, Blocks.STONE_PRESSURE_PLATE, Blocks.TARGET, Blocks.TNT, Blocks.POWERED_RAIL, Blocks.SLIME_BLOCK, Blocks.HONEY_BLOCK};
        soils = new Block[] {Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.FARMLAND, Blocks.SAND, Blocks.GRAVEL, Blocks.PODZOL, Blocks.MOSS_BLOCK, Blocks.MUD, Blocks.CLAY, Blocks.NETHERRACK, Blocks.SOUL_SAND, Blocks.SOUL_SOIL,
            Blocks.END_STONE, Blocks.CRIMSON_NYLIUM, Blocks.OBSIDIAN, Blocks.BEDROCK, Blocks.JUNGLE_LOG, Blocks.OAK_LEAVES, Blocks.ICE, Blocks.MAGMA_BLOCK, Blocks.MYCELIUM, Blocks.SNOW_BLOCK, Blocks.HAY_BLOCK};
        solids = new Block[] {Blocks.STONE, Blocks.STONE, Blocks.GLASS, Blocks.OAK_PLANKS, Blocks.OAK_SLAB, Blocks.OAK_STAIRS, Blocks.OAK_FENCE, Blocks.COBBLESTONE_WALL, Blocks.GLOWSTONE, Blocks.DIRT};
    }

    static BlockState state(Block b, Random r) {
        List<BlockState> s = b.getStateDefinition().getPossibleStates();
        return s.get(r.nextInt(s.size()));
    }

    static BlockState near(Block center, Random r) {
        int k = r.nextInt(100);
        if (k < 24) {
            List<Block> f = families.get(center.getClass());
            return state(r.nextInt(3) > 0 ? center : f.get(r.nextInt(f.size())), r);
        }
        if (k < 40) return state(solids[r.nextInt(solids.length)], r);
        if (k < 52) return state(soils[r.nextInt(soils.length)], r);
        if (k < 66) return state(redstone[r.nextInt(redstone.length)], r);
        if (k < 74) return r.nextInt(3) > 0 ? Blocks.WATER.defaultBlockState() : state(r.nextBoolean() ? Blocks.WATER : Blocks.LAVA, r);
        if (k < 77) return Blocks.AIR.defaultBlockState();
        return state(all.get(r.nextInt(all.size())), r);
    }

    static int packed(BlockPos p) {
        return (p.getX() + 64) | p.getY() + 64 << 8 | (p.getZ() + 64) << 20;
    }

    /** One world and what happened in it. */
    static final class Case {
        Rig.SimLevel l;
        Rig.Env env = new Rig.Env();
        IntArrayList placed = new IntArrayList(), memory = new IntArrayList();
        int[] args = new int[8];
        long seed;
        int crowd;
        Block center;

        void begin(long seed) {
            this.seed = seed;
            l = Rig.level(env, seed);
            l.crowd = crowd;
            // A section without any block answers `air` for cave air too; that is storage, not behaviour.
            put(new BlockPos(0, 50, 0), Blocks.STONE.defaultBlockState());
            put(new BlockPos(0, 70, 0), Blocks.STONE.defaultBlockState());
        }

        void put(BlockPos p, BlockState s) {
            if (s.isAir() && s.getBlock() == Blocks.AIR) {
                return;
            }
            l.place(p, s);
            placed.add(packed(p));
            placed.add(Block.getId(s));
        }

        void remember(BlockPos p, int kind, int value) {
            memory.add(packed(p));
            memory.add(kind);
            memory.add(value);
        }

        /** Starts recording: from here on the random source is the seed's. */
        void go() {
            l.getRandom().setSeed(seed);
            l.logging = true;
        }

        void result(int v) {
            l.log(Rig.RESULT, v);
        }
    }

    static void surroundings(Case c, Block b, Random r) {
        double air = new double[] {0.1, 0.4, 0.6, 0.8, 0.95}[r.nextInt(5)];
        for (BlockPos p : BlockPos.betweenClosed(C.offset(-1, -1, -1), C.offset(1, 1, 1))) {
            if (!p.equals(C) && r.nextDouble() >= air) {
                c.put(p.immutable(), near(b, r));
            }
        }
        // A floor or a wall of something ordinary makes most blocks stand.
        if (r.nextInt(2) == 0) {
            c.put(C.below(), state(r.nextInt(2) == 0 ? soils[r.nextInt(soils.length)] : solids[r.nextInt(solids.length)], r));
        }
        if (r.nextInt(4) == 0) {
            for (int i = 0; i < 6; i++) {
                c.put(C.offset(r.nextInt(5) - 2, r.nextInt(5) - 2, r.nextInt(5) - 2).equals(C) ? C.above(2) : C.relative(DIRS[r.nextInt(6)], 2), near(b, r));
            }
        }
        if (r.nextInt(3) == 0) {
            c.put(C.relative(DIRS[r.nextInt(6)]), Blocks.AIR.defaultBlockState());
        }
    }

    static void conditions(Case c, Random r) {
        Rig.Env e = c.env;
        e.blockLight = r.nextInt(3) == 0 ? 0 : r.nextInt(16);
        e.skyLight = r.nextInt(3) == 0 ? 15 : r.nextInt(16);
        e.skyDarken = r.nextInt(2) == 0 ? 0 : r.nextInt(12);
        e.seesSky = r.nextBoolean();
        e.raining = r.nextInt(3) == 0;
        e.fastLava = r.nextInt(4) == 0;
        e.waterEvaporates = r.nextInt(5) == 0;
        e.fireSpreads = r.nextInt(6) != 0;
        e.eyeblossom = r.nextInt(3);
        e.creakingActive = r.nextBoolean();
        e.experiments = r.nextInt(5) == 0;
        e.grows = r.nextBoolean();
        e.piglins = r.nextBoolean();
        e.anchors = r.nextInt(4) == 0;
        e.time = 1000 + r.nextInt(100000);
        for (int i = 0; i < 6; i++) if (r.nextInt(8) == 0) e.rules |= 1 << i;
        c.crowd = r.nextInt(3) == 0 ? 1 + r.nextInt(16) : 0;
    }

    static void entities(Case c, Random r, boolean fill) {
        for (int i = 0; i + 1 < c.placed.size(); i += 2) {
            int k = c.placed.getInt(i);
            BlockPos p = new BlockPos((k & 255) - 64, (k >> 8 & 4095) - 64, (k >> 20) - 64);
            BlockEntity e = c.l.getBlockEntity(p);
            if (e instanceof ComparatorBlockEntity m && r.nextInt(3) > 0) {
                m.setOutputSignal(r.nextInt(16));
                c.remember(p, 0, m.getOutputSignal());
            }
            if (e instanceof net.minecraft.world.level.block.entity.LecternBlockEntity m) c.remember(p, 4, m.getRedstoneSignal());
            if (fill && e instanceof BaseContainerBlockEntity m && r.nextInt(3) > 0) {
                int n = r.nextInt(m.getContainerSize() + 1);
                for (int j = m instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity ? 1 : 0; j < n; j++) {
                    m.setItem(j, new ItemStack(r.nextBoolean() ? Items.STONE : Items.ENDER_PEARL, 1 + r.nextInt(16)));
                }
            }
        }
            for (int i = 0; fill && i + 1 < c.placed.size(); i += 2) {
            int k = c.placed.getInt(i);
            BlockPos p = new BlockPos((k & 255) - 64, (k >> 8 & 4095) - 64, (k >> 20) - 64);
            BlockState s = c.l.getBlockState(p);
            if (c.l.getBlockEntity(p) instanceof BaseContainerBlockEntity && s.hasAnalogOutputSignal()) c.remember(p, 1, s.getAnalogOutputSignal(c.l, p, Direction.NORTH));
        }
    }

    /** Whether every block still is what was put there: filling a chest may have told a comparator to fall off. */
    static boolean intact(Case c) {
        Map<Integer, Integer> last = new HashMap<>();
        for (int i = 0; i + 1 < c.placed.size(); i += 2) last.put(c.placed.getInt(i), c.placed.getInt(i + 1));
        for (var e : last.entrySet()) {
            int k = e.getKey();
            if (Block.getId(c.l.getBlockState(new BlockPos((k & 255) - 64, (k >> 8 & 4095) - 64, (k >> 20) - 64))) != e.getValue()) return false;
        }
        return true;
    }

    static boolean run(int op, Case c, Block b, Random r) {
        conditions(c, r);
        c.center = b;
        c.begin(r.nextLong());
        surroundings(c, b, r);
        BlockState s = state(b, r);
        if (op == Acts.PLACE) {
            c.put(C, r.nextInt(3) == 0 ? s : near(b, r));
        } else if (op == SET) {
            if (r.nextInt(3) > 0) c.put(C, near(b, r));
        } else {
            c.put(C, s);
        }
        entities(c, r, op == SIGNAL);
        if (!intact(c)) return false;
        BlockState now = c.l.getBlockState(C);
        int ticks = r.nextInt(3) == 0 ? 1 + r.nextInt(12) : 0;
        switch (op) {
            case SET -> {
                int[] flags = {3, 3, 3, 2, 11, 18, 0, 1, 34, 67, 16, 260};
                c.args[0] = Block.getId(s);
                c.args[1] = flags[r.nextInt(flags.length)];
                c.go();
                c.result(c.l.setBlock(C, s, c.args[1], 512) ? 1 : 0);
            }
            case DESTROY -> {
                c.args[0] = r.nextInt(3) == 0 ? 0 : 1;
                c.go();
                c.result(c.l.destroyBlock(C, c.args[0] == 1, null, 512) ? 1 : 0);
            }
            case SHAPE -> {
                ticks = 0;
                c.go();
                for (Direction d : DIRS) {
                    BlockPos q = C.relative(d);
                    c.result(Block.getId(now.updateShape(c.l, c.l, C, d, q, c.l.getBlockState(q), c.l.getRandom())));
                }
            }
            case NEIGHBOR -> {
                Block n = r.nextBoolean() ? Blocks.REDSTONE_WIRE : near(b, r).getBlock();
                c.args[0] = BuiltInRegistries.BLOCK.getId(n);
                c.go();
                c.l.neighborChanged(C, n, null);
            }
            case TICK -> {
                c.go();
                now.tick(c.l, C, c.l.getRandom());
            }
            case RANDOM -> {
                if (!now.isRandomlyTicking() && !now.getFluidState().isRandomlyTicking()) return false;
                c.args[0] = 1 + r.nextInt(4);
                c.go();
                for (int i = 0; i < c.args[0]; i++) c.l.randomTick(C);
            }
            case SURVIVE -> {
                ticks = 0;
                c.go();
                c.result(now.canSurvive(c.l, C) ? 1 : 0);
            }
            case SIGNAL -> {
                ticks = 0;
                c.go();
                for (Direction d : DIRS) {
                    c.result(now.getSignal(c.l, C, d));
                    c.result(now.getDirectSignal(c.l, C, d));
                    c.result(now.hasAnalogOutputSignal() ? now.getAnalogOutputSignal(c.l, C, d) : 0);
                    c.result(c.l.getSignal(C, d));
                }
                c.result(c.l.getBestNeighborSignal(C));
                c.result(c.l.hasNeighborSignal(C) ? 1 : 0);
                c.result(c.l.getDirectSignalTo(C));
            }
            case PRECIP -> {
                ticks = 0;
                c.args[0] = r.nextInt(2);
                c.go();
                now.getBlock().handlePrecipitation(now, c.l, C, c.args[0] == 1 ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN);
            }
            default -> {
                if (ticks > 2) ticks = 2;
                if (!(op == Extra.CALL ? Extra.call(c, now, r) : Acts.run(op, c, now, r))) return false;
            }
        }
        c.args[7] = ticks;
        for (int i = 0; i < ticks && c.l.events.size() < MAX_EVENTS; i++) {
            c.l.gameTick();
        }
        c.l.logging = false;
        return c.l.events.size() < MAX_EVENTS;
    }

    static void write(OutputStream out, int op, Case c) throws IOException {
        IntArrayList o = new IntArrayList();
        o.add(op);
        o.add((int) c.seed);
        o.add((int) (c.seed >> 32));
        o.add(c.env.pack());
        o.add(c.env.time);
        o.add(c.crowd);
        o.add(BuiltInRegistries.BLOCK.getId(c.center));
        for (int a : c.args) o.add(a);
        o.add(c.placed.size() / 2);
        o.addAll(c.placed);
        o.add(c.memory.size() / 3);
        o.addAll(c.memory);
        o.add(c.l.events.size());
        o.addAll(c.l.events);
        long s = c.l.rngState();
        o.add((int) s);
        o.add((int) (s >> 32));
        ByteBuffer b = ByteBuffer.allocate(4 + 4 * o.size()).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(o.size());
        for (int i = 0; i < o.size(); i++) b.putInt(o.getInt(i));
        out.write(b.array());
    }

    /** How many random numbers an empty block entity draws while it is taken away. */
    static int spilling(Block k) {
        if (!(k instanceof net.minecraft.world.level.block.EntityBlock e) || e.newBlockEntity(C, k.defaultBlockState()) == null) return 0;
        Rig.SimLevel l = Rig.level(new Rig.Env(), 1L);
        l.setBlock(C, k.defaultBlockState(), 2 | 16 | 256 | 512);
        var count = new net.minecraft.world.level.levelgen.LegacyRandomSource(1L) {
            int n = 0;

            @Override
            public int next(int bits) {
                n++;
                return super.next(bits);
            }
        };
        Rig.put(net.minecraft.world.level.Level.class, l, "random", count);
        count.n = 0;
        l.getBlockEntity(C).preRemoveSideEffects(C, k.defaultBlockState());
        return count.n;
    }

    static void header(OutputStream out) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(8 + 4 * all.size()).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x3142434D);
        b.putInt(all.size());
        for (Block k : all) b.putInt(k.getLootTable().map(t -> Rig.hash(t.identifier().getPath())).orElse(0));
        out.write(b.array());
        b = ByteBuffer.allocate(4 * all.size()).order(ByteOrder.LITTLE_ENDIAN);
        for (Block k : all) b.putInt(spilling(k));
        out.write(b.array());
        var flowers = Rig.registries.lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS).value().getGenerationSettings().getBoneMealFeatures();
        b = ByteBuffer.allocate(4 + 4 * flowers.size()).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(flowers.size());
        for (var f : flowers) b.putInt(f instanceof Rig.Growth g ? g.name() : 0);
        out.write(b.array());
    }

    static void failed(Block b, Throwable t) {
        StackTraceElement[] at = t.getStackTrace();
        StringBuilder w = new StringBuilder(t.toString().split("\n")[0]);
        if (w.length() > 150) w.setLength(150);
        for (int i = 0; i < Math.min(4, at.length); i++) w.append(" < ").append(at[i].getFileName()).append(":").append(at[i].getLineNumber());
        failures.merge(w.toString(), 1, Integer::sum);
    }

    public static void main(String[] a) throws Exception {
        java.io.PrintStream err = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true);
        Rig.boot();
        tables();
        Rig.growths(true);
        int each = Integer.parseInt(a[2]);
        for (String name : a[0].split(",")) {
            int op = List.of(OPS).indexOf(name);
            int kept = 0, dull = 0;
            failures.clear();
            long t0 = System.nanoTime();
            Path to = Path.of(a[1], "sim-" + name + ".bin");
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(to), 1 << 20)) {
                if (op != Works.WORKS && op != Loose.LOOSE) header(out);
                if (op == Extra.SCENE) {
                    Extra.scenes();
                    for (int i = 0; i < Extra.DONE.size(); i++) {
                        write(out, Extra.OPS.get(i), Extra.DONE.get(i));
                        kept++;
                    }
                    Files.write(Path.of(a[1], "sim-scene.txt"), Extra.NAMES);
                }
                if (op == Works.WORKS) {
                    Machines.parts();
                    kept = Works.record(out, each, Long.getLong("salt", 0), err);
                    Files.write(Path.of(a[1], "sim-works.txt"), Works.NAMES);
                }
                if (op == Loose.LOOSE) {
                    Machines.parts();
                    Works.NAMES.clear();
                    kept = Loose.record(out, each, Long.getLong("salt", 0), err);
                    Files.write(Path.of(a[1], "sim-loose.txt"), Works.NAMES);
                }
                if (op == Machines.MACHINE) {
                    // Written one by one: they are long. PER_BLOCK times 25 random ones.
                    Machines.parts();
                    Machines.classics(out);
                    Machines.random(each * 25, Long.getLong("salt", 0), out);
                    kept = Extra.NAMES.size();
                    err.println("  events by kind: " + java.util.Arrays.toString(Machines.COUNTS));
                    Files.write(Path.of(a[1], "sim-machine.txt"), Extra.NAMES);
                    Extra.NAMES.clear();
                }
                Set<Integer> seen = new HashSet<>();
                for (Block b : op >= Extra.SCENE ? List.<Block>of() : all) {
                    Random r = new Random(op * 1000003L + BuiltInRegistries.BLOCK.getId(b) * 7919L + Long.getLong("salt", 0) * 1000000007L);
                    int states = b.getStateDefinition().getPossibleStates().size();
                    int n = Math.min(each * 6, Math.max(each, states / 2));
                    if (op == RANDOM) {
                        if (b.getStateDefinition().getPossibleStates().stream().noneMatch(s -> s.isRandomlyTicking() || s.getFluidState().isRandomlyTicking())) continue;
                        n *= 15;
                    }
                    for (int i = 0; i < n; i++) {
                        Case c = new Case();
                        try {
                            if (!run(op, c, b, r)) continue;
                        } catch (Throwable t) {
                            failed(b, t);
                            continue;
                        }
                        // Keep only a few cases a block in which nothing happened.
                        if (c.l.events.isEmpty() && i % 4 != 0) {
                            dull++;
                            continue;
                        }
                        write(out, op, c);
                        kept++;
                    }
                }
            }
            err.println(name + ": " + kept + " cases, " + dull + " dull, " + Files.size(to) / 1024 + " KB, " + (System.nanoTime() - t0) / 1000000 + " ms");
            failures.forEach((k, v) -> err.println("  " + v + " x " + k));
        }
        System.exit(0);
    }
}
