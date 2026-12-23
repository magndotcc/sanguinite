// The same as FlowWriter for the versions built on adventure-nbt (12 and 13):
// AdventureWriter CHUNKS.nbts OUT.slime ENVIRONMENT COUNT [all]. With `all`, version 13 also
// saves points of interest and scheduled ticks.
import com.infernalsuite.asp.api.utils.NibbleArray;
import com.infernalsuite.asp.api.world.*;
import com.infernalsuite.asp.api.world.properties.*;
import com.infernalsuite.asp.serialization.slime.SlimeSerializer;
import com.infernalsuite.asp.skeleton.*;
import it.unimi.dsi.fastutil.longs.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.nbt.*;

final class AdventureWriter {
    static NibbleArray light(CompoundBinaryTag s, String key) {
        return s.get(key) == null ? null : new NibbleArray(s.getByteArray(key));
    }

    static CompoundBinaryTag tick(String id, int x, int z) {
        return CompoundBinaryTag.builder().putString("i", id).putInt("x", x * 16 + 1).putInt("y", 5).putInt("z", z * 16 + 2).putInt("t", 9).putInt("p", -1).build();
    }

    /** Version 12's chunks lack the last fields. */
    static SlimeChunk chunk(Object... fields) throws Exception {
        var made = SlimeChunkSkeleton.class.getDeclaredConstructors()[0];
        return (SlimeChunk) made.newInstance(Arrays.copyOf(fields, made.getParameterCount()));
    }

    public static void main(String[] a) throws Exception {
        boolean all = a.length > 4;
        DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(a[0]))));
        in.readInt();
        Long2ObjectMap<SlimeChunk> chunks = new Long2ObjectLinkedOpenHashMap<>();
        int version = 0;
        int low = a[2].equals("normal") ? -4 : 0;
        for (int i = Integer.parseInt(a[3]); i > 0; i--) {
            byte[] b = in.readNBytes(in.readInt());
            CompoundBinaryTag c = BinaryTagIO.unlimitedReader().read(new ByteArrayInputStream(b));
            version = c.getInt("DataVersion");
            int x = c.getInt("xPos"), z = c.getInt("zPos");
            SlimeChunkSection[] sections = new SlimeChunkSection[low < 0 ? 24 : 16];
            for (BinaryTag t : c.getList("sections")) {
                CompoundBinaryTag s = (CompoundBinaryTag) t;
                int y = s.getByte("Y") - low;
                if (y >= 0 && y < sections.length) {
                    sections[y] = new SlimeChunkSectionSkeleton(s.getCompound("block_states"), s.getCompound("biomes"), light(s, "BlockLight"), light(s, "SkyLight"));
                }
            }
            List<CompoundBinaryTag> tiles = new ArrayList<>();
            for (BinaryTag t : c.getList("block_entities")) tiles.add((CompoundBinaryTag) t);
            CompoundBinaryTag pig = CompoundBinaryTag.builder().putString("id", "minecraft:pig").put("Pos", ListBinaryTag.from(List.of(
                DoubleBinaryTag.doubleBinaryTag(x * 16 + 0.5), DoubleBinaryTag.doubleBinaryTag(70), DoubleBinaryTag.doubleBinaryTag(z * 16 + 15.5)))).build();
            Map<String, BinaryTag> extra = new HashMap<>();
            extra.put("ChunkBukkitValues", CompoundBinaryTag.builder().putInt("test:x", x).build());
            CompoundBinaryTag poi = !all ? null : CompoundBinaryTag.builder().put("3", CompoundBinaryTag.builder().putByte("Valid", (byte) 1).put("Records", ListBinaryTag.empty()).build()).build();
            chunks.put(((long) z << 32) | (x & 0xffffffffL), chunk(x, z, sections, c.getCompound("Heightmaps"), tiles, List.of(pig), extra, null, poi,
                !all ? null : ListBinaryTag.from(List.of(tick("minecraft:stone", x, z))), !all ? null : ListBinaryTag.from(List.of(tick("minecraft:water", x, z), tick("minecraft:lava", x, z)))));
        }
        SlimePropertyMap p = new SlimePropertyMap();
        p.setValue(SlimeProperties.ENVIRONMENT, a[2]);
        if (all) {
            for (String name : List.of("SAVE_POI", "SAVE_BLOCK_TICKS", "SAVE_FLUID_TICKS")) {
                p.setValue((SlimeProperty<Boolean, ByteBinaryTag>) SlimeProperties.class.getField(name).get(null), true);
            }
        }
        ConcurrentHashMap<String, BinaryTag> extra = new ConcurrentHashMap<>();
        extra.put("made-by", StringBinaryTag.stringBinaryTag("mcstore's generator"));
        Files.write(Path.of(a[1]), SlimeSerializer.serialize(new SkeletonSlimeWorld("test", null, true, chunks, extra, p, version)));
    }
}
