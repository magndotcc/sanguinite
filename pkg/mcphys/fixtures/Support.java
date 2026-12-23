package mcphysfixtures;

import com.mojang.datafixers.util.Pair;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Start-up, seeded randomness, small worlds and the output format shared by the mcphys recorders. */
public final class Support {
    private static RegistryAccess worldAccess;

    private Support() {}

    /** Boots the registries and binds the vanilla data pack's tags. */
    public static void start() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        Pair<WorldDataConfiguration, CloseableResourceManager> packs =
            new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
        CloseableResourceManager resources = packs.getSecond();
        LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
        RegistryAccess.Frozen context = initial.getAccessForLoading(RegistryLayer.WORLD);
        List<HolderLookup.RegistryLookup<?>> lookups = TagLoader.buildUpdatedLookups(context, staticTags);
        RegistryAccess.Frozen world = net.minecraft.resources.RegistryDataLoader.load(
            resources, lookups, net.minecraft.resources.RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        staticTags.forEach(Registry.PendingTags::apply);
        worldAccess = initial.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
        net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(worldAccess).forEach(c -> c.apply());
    }

    public static RegistryAccess worldAccess() { return worldAccess; }

    /** Writes `{"id":..,"in":"hex","out":"hex"}` lines. */
    public static final class Out implements Closeable {
        private final Writer w;
        private int n;
        private final Path path;
        public Out(Path dir, String name) throws IOException {
            Files.createDirectories(dir);
            path = dir.resolve(name);
            w = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
        }
        public void line(String id, ByteArrayOutputStream in, ByteArrayOutputStream out) throws IOException {
            HexFormat h = HexFormat.of();
            w.write("{\"id\":\"" + id + "\",\"in\":\"" + h.formatHex(in.toByteArray()) + "\",\"out\":\"" + h.formatHex(out.toByteArray()) + "\"}\n");
            n++;
        }
        @Override public void close() throws IOException { w.close(); System.err.println(n + " lines -> " + path); }
    }

    /** Seeded xorshift, the same worlds each run. */
    public static final class Rng {
        private long s;
        public Rng(long seed) { s = seed == 0 ? 0x9E3779B97F4A7C15L : seed; for (int i = 0; i < 8; i++) next(); }
        public long next() { s ^= s << 13; s ^= s >>> 7; s ^= s << 17; return s * 0x2545F4914F6CDD1DL; }
        public int below(int n) { return (int) Math.floorMod(next() >>> 16, (long) n); }
        public double unit() { return (next() >>> 11) * 0x1.0p-53; }
        public double range(double lo, double hi) { return lo + unit() * (hi - lo); }
        public boolean chance(double p) { return unit() < p; }
        public <T> T pick(T[] a) { return a[below(a.length)]; }
    }

    /** A box of block states from (x0,y0,z0), written as a palette and one byte a block, y then z then x. */
    public static final class Small {
        public final int x0, y0, z0, sx, sy, sz;
        private final BlockState[] cells;
        public Small(int x0, int y0, int z0, int sx, int sy, int sz) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.sx = sx; this.sy = sy; this.sz = sz;
            cells = new BlockState[sx * sy * sz];
            Arrays.fill(cells, Blocks.AIR.defaultBlockState());
        }
        private int at(int x, int y, int z) { return ((y - y0) * sz + (z - z0)) * sx + (x - x0); }
        public boolean has(int x, int y, int z) {
            return x >= x0 && y >= y0 && z >= z0 && x < x0 + sx && y < y0 + sy && z < z0 + sz;
        }
        public void set(int x, int y, int z, BlockState s) { if (has(x, y, z)) cells[at(x, y, z)] = s; }
        public BlockState get(int x, int y, int z) { return has(x, y, z) ? cells[at(x, y, z)] : Blocks.AIR.defaultBlockState(); }
        public void fill(int xa, int ya, int za, int xb, int yb, int zb, BlockState s) {
            for (int y = ya; y <= yb; y++) for (int z = za; z <= zb; z++) for (int x = xa; x <= xb; x++) set(x, y, z, s);
        }
        /** Replaces what the level holds with these blocks. */
        public void install(FakeLevel level) {
            level.reset();
            for (int y = y0; y < y0 + sy; y++) for (int z = z0; z < z0 + sz; z++) for (int x = x0; x < x0 + sx; x++) {
                BlockState s = get(x, y, z);
                if (!s.isAir() || s.getBlock() != Blocks.AIR) level.put(x, y, z, s);
            }
        }
        /** Large worlds: how often each block comes in a row, marked by the palette size's top bit. */
        public boolean runs;
        public void write(DataOutputStream o) throws IOException {
            o.writeInt(x0); o.writeInt(y0); o.writeInt(z0);
            o.writeByte(sx); o.writeByte(sy); o.writeByte(sz);
            LinkedHashMap<BlockState, Integer> palette = new LinkedHashMap<>();
            for (BlockState s : cells) palette.putIfAbsent(s, palette.size());
            o.writeShort(palette.size() | (runs ? 0x8000 : 0));
            for (BlockState s : palette.keySet()) o.writeShort(Block.BLOCK_STATE_REGISTRY.getId(s));
            if (runs) {
                for (int i = 0; i < cells.length; ) {
                    int n = 1;
                    while (i + n < cells.length && n < 65535 && cells[i + n] == cells[i]) n++;
                    o.writeShort(n); o.writeShort(palette.get(cells[i]));
                    i += n;
                }
                return;
            }
            for (BlockState s : cells) if (palette.size() > 256) o.writeShort(palette.get(s)); else o.writeByte(palette.get(s));
        }
    }

    public static int packPos(Optional<net.minecraft.core.BlockPos> p, DataOutputStream o) throws IOException {
        o.writeByte(p.isPresent() ? 1 : 0);
        o.writeInt(p.map(net.minecraft.core.BlockPos::getX).orElse(0));
        o.writeInt(p.map(net.minecraft.core.BlockPos::getY).orElse(0));
        o.writeInt(p.map(net.minecraft.core.BlockPos::getZ).orElse(0));
        return 13;
    }
    public static void vec(DataOutputStream o, net.minecraft.world.phys.Vec3 v) throws IOException {
        o.writeDouble(v.x); o.writeDouble(v.y); o.writeDouble(v.z);
    }
}
