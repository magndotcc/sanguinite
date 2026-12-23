// Makes small worlds in the chunk formats of 1.12 to 1.15 for Slime World Manager's importers to
// read: OldWorlds OUT. Everything in them is random but the same each time.
import com.flowpowered.nbt.*;
import com.flowpowered.nbt.stream.*;
import java.io.*;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

final class OldWorlds {
    static final int[][] PLACES = {{0, 0}, {1, 0}, {-2, 3}, {5, -1}, {31, 2}, {32, 1}};
    static Random r;

    static CompoundTag compound(String name, Tag<?>... tags) {
        CompoundMap m = new CompoundMap();
        for (Tag<?> t : tags) if (t != null) m.put(t);
        return new CompoundTag(name, m);
    }

    static byte[] bytes(int n) {
        byte[] b = new byte[n];
        r.nextBytes(b);
        return b;
    }

    static ListTag<DoubleTag> pos(int x, int z) {
        return new ListTag<>("Pos", TagType.TAG_DOUBLE, List.of(
            new DoubleTag("", x * 16 + r.nextDouble() * 16), new DoubleTag("", 70.5), new DoubleTag("", z * 16 + r.nextDouble() * 16)));
    }

    /** `version` as in level.dat; `missing` leaves some light out, as the End and the Nether do. */
    static CompoundTag chunk(int x, int z, int version, int biomes, boolean missing) {
        List<CompoundTag> sections = new ArrayList<>();
        if (version >= 1901) sections.add(compound("", new ByteTag("Y", (byte) -1)));
        for (int y = 0; y < 16; y += 3 + r.nextInt(5)) {
            Tag<?> a, b;
            if (version < 1451) {
                byte[] blocks = bytes(4096);
                a = new ByteArrayTag("Blocks", blocks);
                b = new ByteArrayTag("Data", bytes(2048));
            } else {
                List<CompoundTag> palette = new ArrayList<>();
                palette.add(compound("", new StringTag("Name", "minecraft:air")));
                palette.add(compound("", new StringTag("Name", "minecraft:oak_log"), compound("Properties", new StringTag("axis", "x"))));
                for (int i = r.nextInt(10); i > 0; i--) palette.add(compound("", new StringTag("Name", "test:block_" + i)));
                long[] states = new long[256];
                for (int i = 0; i < 256; i++) for (int k = 0; k < 16; k++) states[i] |= (long) r.nextInt(palette.size()) << (k * 4);
                a = new ListTag<>("Palette", TagType.TAG_COMPOUND, palette);
                b = new LongArrayTag("BlockStates", states);
            }
            sections.add(compound("", new ByteTag("Y", (byte) y), a, b,
                missing && r.nextBoolean() ? null : new ByteArrayTag("BlockLight", bytes(2048)),
                missing && r.nextBoolean() ? null : new ByteArrayTag("SkyLight", bytes(2048))));
        }
        int[] ids = new int[biomes];
        for (int i = 0; i < biomes; i++) ids[i] = r.nextInt(100);
        int[] heights = new int[256];
        for (int i = 0; i < 256; i++) heights[i] = r.nextInt(256);
        long[] packed = new long[36];
        for (int i = 0; i < 36; i++) packed[i] = r.nextLong();
        CompoundTag level = compound("Level", new IntTag("xPos", x), new IntTag("zPos", z),
            version < 1451 ? null : new StringTag("Status", version < 1901 ? "postprocessed" : "full"),
            biomes == 0 ? new ByteArrayTag("Biomes", bytes(256)) : new IntArrayTag("Biomes", ids),
            version < 1451 ? new IntArrayTag("HeightMap", heights)
                : compound("Heightmaps", new LongArrayTag("MOTION_BLOCKING", packed), new LongArrayTag("WORLD_SURFACE", packed.clone())),
            new ListTag<>("Sections", TagType.TAG_COMPOUND, sections),
            new ListTag<>("TileEntities", TagType.TAG_COMPOUND, List.of(compound("", new StringTag("id", "minecraft:chest"),
                new IntTag("x", x * 16 + 3), new IntTag("y", 40), new IntTag("z", z * 16 + 15), new StringTag("Lock", "k" + x)))),
            new ListTag<>("Entities", TagType.TAG_COMPOUND, List.of(
                compound("", new StringTag("id", "minecraft:pig"), pos(x, z), new ShortTag("Air", (short) 300)),
                compound("", new StringTag("id", "minecraft:cow"), pos(x, z)))));
        return compound("", new IntTag("DataVersion", version), level);
    }

    static byte[] nbt(Tag<?> t) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new NBTOutputStream(out, NBTInputStream.NO_COMPRESSION, ByteOrder.BIG_ENDIAN).writeTag(t);
        return out.toByteArray();
    }

    static void world(Path dir, int version, int biomes, boolean missing) throws IOException {
        r = new Random(version);
        Files.createDirectories(dir.resolve("region"));
        Map<String, ByteArrayOutputStream> bodies = new TreeMap<>();
        Map<String, int[]> headers = new TreeMap<>();
        for (int[] p : PLACES) {
            String name = "r." + (p[0] >> 5) + "." + (p[1] >> 5) + ".mca";
            ByteArrayOutputStream body = bodies.computeIfAbsent(name, k -> new ByteArrayOutputStream());
            int[] header = headers.computeIfAbsent(name, k -> new int[2048]);
            ByteArrayOutputStream z = new ByteArrayOutputStream();
            try (DeflaterOutputStream d = new DeflaterOutputStream(z)) { d.write(nbt(chunk(p[0], p[1], version, biomes, missing))); }
            int sectors = (z.size() + 5 + 4095) / 4096;
            // The importers read only four bits of the sector count.
            if (sectors > 15) throw new IllegalStateException("chunk of " + sectors + " sectors");
            int i = (p[0] & 31) + (p[1] & 31) * 32;
            header[i] = (2 + body.size() / 4096) << 8 | sectors;
            header[1024 + i] = 1700000000;
            DataOutputStream out = new DataOutputStream(body);
            out.writeInt(z.size() + 1);
            out.writeByte(2);
            out.write(z.toByteArray());
            out.write(new byte[sectors * 4096 - z.size() - 5]);
        }
        for (String name : bodies.keySet()) {
            try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(dir.resolve("region").resolve(name)))) {
                for (int v : headers.get(name)) out.writeInt(v);
                out.write(bodies.get(name).toByteArray());
            }
        }
        try (GZIPOutputStream out = new GZIPOutputStream(Files.newOutputStream(dir.resolve("level.dat")))) {
            out.write(nbt(compound("", compound("Data", new IntTag("DataVersion", version), compound("GameRules", new StringTag("doFireTick", "false"))))));
        }
        Files.createDirectories(dir.resolve("data"));
        try (GZIPOutputStream out = new GZIPOutputStream(Files.newOutputStream(dir.resolve("data/map_7.dat")))) {
            out.write(nbt(compound("", compound("data", new ByteTag("scale", (byte) 2), new ByteArrayTag("colors", bytes(64))))));
        }
    }

    public static void main(String[] a) throws IOException {
        world(Path.of(a[0], "w1343"), 1343, 0, false);
        world(Path.of(a[0], "w1513"), 1513, 256, false);
        world(Path.of(a[0], "w1976"), 1976, 256, true);
        world(Path.of(a[0], "w2230"), 2230, 1024, true);
    }
}
