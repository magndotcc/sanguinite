// Saves vanilla chunks with Advanced Slime World Manager's own serializer, for the versions built
// on flow-nbt (10 and 11): FlowWriter CHUNKS.nbts OUT.slime ENVIRONMENT COUNT.
import com.flowpowered.nbt.*;
import com.flowpowered.nbt.stream.*;
import com.infernalsuite.aswm.ChunkPos;
import com.infernalsuite.aswm.api.utils.NibbleArray;
import com.infernalsuite.aswm.api.world.*;
import com.infernalsuite.aswm.api.world.properties.*;
import com.infernalsuite.aswm.serialization.slime.SlimeSerializer;
import com.infernalsuite.aswm.skeleton.*;
import java.io.*;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;

final class FlowWriter {
    static NibbleArray light(CompoundTag s, String key) {
        return s.getByteArrayValue(key).map(NibbleArray::new).orElse(null);
    }

    public static void main(String[] a) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(a[0]))));
        in.readInt();
        Map<ChunkPos, SlimeChunk> chunks = new LinkedHashMap<>();
        int version = 0;
        int low = a[2].equals("normal") ? -4 : 0;
        for (int i = Integer.parseInt(a[3]); i > 0; i--) {
            byte[] b = in.readNBytes(in.readInt());
            CompoundTag c = (CompoundTag) new NBTInputStream(new ByteArrayInputStream(b), NBTInputStream.NO_COMPRESSION, ByteOrder.BIG_ENDIAN).readTag();
            version = c.getIntValue("DataVersion").get();
            int x = c.getIntValue("xPos").get(), z = c.getIntValue("zPos").get();
            SlimeChunkSection[] sections = new SlimeChunkSection[low < 0 ? 24 : 16];
            for (Tag<?> t : (List<? extends Tag<?>>) c.getAsListTag("sections").get().getValue()) {
                CompoundTag s = (CompoundTag) t;
                int y = s.getByteValue("Y").get() - low;
                if (y < 0 || y >= sections.length) continue;
                sections[y] = new SlimeChunkSectionSkeleton(s.getAsCompoundTag("block_states").orElse(null), s.getAsCompoundTag("biomes").orElse(null),
                    light(s, "BlockLight"), light(s, "SkyLight"));
            }
            List<CompoundTag> tiles = new ArrayList<>((List<CompoundTag>) c.getAsListTag("block_entities").get().getValue());
            CompoundMap pig = new CompoundMap();
            pig.put(new StringTag("id", "minecraft:pig"));
            pig.put(new ListTag<>("Pos", TagType.TAG_DOUBLE, List.of(new DoubleTag("", x * 16 + 0.5), new DoubleTag("", 70), new DoubleTag("", z * 16 + 15.5))));
            chunks.put(new ChunkPos(x, z), new SlimeChunkSkeleton(x, z, sections, c.getAsCompoundTag("Heightmaps").get(), tiles, new ArrayList<>(List.of(new CompoundTag("", pig)))));
        }
        SlimePropertyMap p = new SlimePropertyMap();
        p.setValue(SlimeProperties.ENVIRONMENT, a[2]);
        CompoundMap extra = new CompoundMap();
        extra.put(new StringTag("made-by", "mcstore's generator"));
        Files.write(Path.of(a[1]), SlimeSerializer.serialize(new SkeletonSlimeWorld("test", null, true, chunks, new CompoundTag("", extra), p, version)));
    }
}
