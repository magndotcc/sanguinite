// Has vanilla's own classes read worlds that mcsave's tests wrote (see vanilla_reads.sh). Never starts a server.
package calcite.rig.vanilla;

import java.io.DataInputStream;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.util.datafix.*;
import net.minecraft.world.entity.ai.village.poi.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.storage.*;

final class VanillaReads {
    static int NOW;
    static int bad = 0;

    static void bad(String why) { if (++bad < 20) System.err.println("BAD " + why); }

    static List<Path> files(Path top, String ending) throws Exception {
        if (!Files.isDirectory(top)) return List.of();
        try (var all = Files.walk(top)) { return all.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(ending)).sorted().toList(); }
    }

    static RegionFile open(Path file) throws Exception {
        var info = new RegionStorageInfo("w", Level.OVERWORLD, "chunk");
        return new RegionFile(info, file, file.getParent(), false);
    }

    static CompoundTag read(RegionFile r, int x, int z) throws Exception {
        try (DataInputStream in = r.getChunkDataInputStream(new ChunkPos(x, z))) { return in == null ? null : NbtIo.read(in); }
    }

    /** Block entities are saved in the order of a hash set, which says nothing. */
    static CompoundTag ordered(CompoundTag tag) {
        CompoundTag out = tag.copy();
        List<Tag> list = new ArrayList<>(out.getListOrEmpty("block_entities"));
        list.sort(Comparator.comparing(Tag::toString));
        ListTag sorted = new ListTag();
        sorted.addAll(list);
        out.put("block_entities", sorted);
        return out;
    }

    static LevelHeightAccessor heights(Path file) {
        return file.toString().contains("overworld") ? LevelHeightAccessor.create(-64, 384) : LevelHeightAccessor.create(0, 256);
    }

    static String first(CompoundTag a, CompoundTag b) {
        for (String k : new TreeSet<>(a.keySet())) if (!Objects.equals(a.get(k), b.get(k))) return k + ": " + cut(a.get(k)) + " / " + cut(b.get(k));
        for (String k : b.keySet()) if (!a.contains(k)) return k + " only in the second";
        return "";
    }

    static String cut(Tag t) { String s = String.valueOf(t); return s.length() > 300 ? s.substring(0, 300) : s; }

    /** The records of a section are in the order of a hash table, which changes as they're loaded. */
    static CompoundTag byPlace(CompoundTag tag) {
        CompoundTag out = tag.copy();
        CompoundTag sections = out.getCompoundOrEmpty("Sections");
        for (String y : List.copyOf(sections.keySet())) {
            CompoundTag section = sections.getCompoundOrEmpty(y);
            List<Tag> list = new ArrayList<>(section.getListOrEmpty("Records"));
            list.sort(Comparator.comparing(Tag::toString));
            ListTag sorted = new ListTag();
            sorted.addAll(list);
            section.put("Records", sorted);
        }
        return out;
    }

    /** The points of interest as the game's own storage reads them from this folder, then writes them to its own. */
    static final class Poi implements AutoCloseable {
        final Path to = Files.createTempDirectory(Path.of(System.getProperty("user.home"), ".cache/bmc-ws/mcsave-reads"), "poi");
        final SimpleRegionStorage ours, theirs;
        final SectionStorage<PoiSection, PoiSection.Packed> in, out;
        final RegistryAccess access;
        final LevelHeightAccessor height;

        Poi(Path folder, RegistryAccess access, LevelHeightAccessor height) throws Exception {
            this.access = access;
            this.height = height;
            var info = new RegionStorageInfo("w", Level.OVERWORLD, "poi");
            ours = new SimpleRegionStorage(info, folder, DataFixers.getDataFixer(), false, DataFixTypes.POI_CHUNK);
            theirs = new SimpleRegionStorage(info, to, DataFixers.getDataFixer(), false, DataFixTypes.POI_CHUNK);
            in = storage(ours);
            out = storage(theirs);
        }

        SectionStorage<PoiSection, PoiSection.Packed> storage(SimpleRegionStorage regions) {
            return new SectionStorage<>(regions, PoiSection.Packed.CODEC, PoiSection::pack, PoiSection.Packed::unpack, PoiSection::new, access, ERRORS, height);
        }

        static Object call(Object on, String name, Class<?>[] types, Object... args) throws Exception {
            var m = SectionStorage.class.getDeclaredMethod(name, types);
            m.setAccessible(true);
            return m.invoke(on, args);
        }

        /** Vanilla's storage loads our chunk by itself, and what it would write is what we wrote. Gives how many places it has. */
        int same(String at, int x, int z, CompoundTag tag) throws Exception {
            ChunkPos pos = new ChunkPos(x, z);
            int records = 0;
            for (int y = height.getMinSectionY(); y <= height.getMaxSectionY(); y++) {
                var section = (Optional<?>) call(in, "getOrLoad", new Class<?>[] {long.class}, SectionPos.of(pos, y).asLong());
                if (section.isPresent()) records += (int) ((PoiSection) section.get()).getRecords(t -> true, PoiManager.Occupancy.ANY).count();
            }
            var ops = access.createSerializationContext(NbtOps.INSTANCE);
            Tag back = (Tag) ((com.mojang.serialization.Dynamic<?>) call(in, "writeChunk", new Class<?>[] {ChunkPos.class, com.mojang.serialization.DynamicOps.class}, pos, ops)).getValue();
            if (!byPlace((CompoundTag) back).equals(byPlace(tag))) bad(at + " " + x + " " + z + ": POI read and written by vanilla: " + first(tag, (CompoundTag) back));
            // Through a region file of vanilla's own, too.
            theirs.write(pos, (CompoundTag) back).join();
            if (!theirs.read(pos).join().map(back::equals).orElse(false)) bad(at + " " + x + " " + z + ": POI from vanilla's own file");
            return records;
        }

        public void close() throws Exception {
            in.close();
            out.close();
            try (var all = Files.walk(to)) { for (Path p : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        }
    }

    static final ChunkIOErrorReporter ERRORS = new ChunkIOErrorReporter() {
        public void reportChunkLoadFailure(Throwable t, RegionStorageInfo info, ChunkPos pos) { bad("load of " + pos + ": " + t); }
        public void reportChunkSaveFailure(Throwable t, RegionStorageInfo info, ChunkPos pos) { bad("save of " + pos + ": " + t); }
        public void reportMisplacedChunk(ChunkPos a, ChunkPos b, RegionStorageInfo info) { bad("misplaced " + a + " " + b); }
    };

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        RegistryAccess.Frozen access = RegistriesProbe.access();
        NOW = net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version();
        PalettedContainerFactory containers = PalettedContainerFactory.create(access);
        Path keep = Path.of(args[0]);
        int same = 0, parsed = 0, entities = 0, poi = 0, places = 0, nbt = 0;
        Map<String, Integer> statuses = new TreeMap<>();
        for (Path file : files(keep, ".mca")) {
            String at = keep.relativize(file).toString();
            if (at.contains("/a/")) continue; // vanilla's own
            boolean chunks = file.getParent().endsWith("region");
            String[] n = file.getFileName().toString().split("\\.");
            int rx = Integer.parseInt(n[1]), rz = Integer.parseInt(n[2]);
            Path from = at.startsWith("round-") ? keep.resolve(at.replaceFirst("/b/", "/a/")) : null;
            boolean points = file.getParent().endsWith("poi");
            try (RegionFile ours = open(file); RegionFile theirs = from == null ? null : open(from); Poi storage = points ? new Poi(file.getParent(), access, heights(file)) : null) {
                for (int z = rz * 32; z < rz * 32 + 32; z++) for (int x = rx * 32; x < rx * 32 + 32; x++) {
                    CompoundTag tag = read(ours, x, z);
                    if (tag == null) continue;
                    if (tag.getIntOr("DataVersion", 0) != NOW) bad(at + " " + x + " " + z + ": another version");
                    if (points) {
                        places += storage.same(at, x, z, tag);
                        poi++;
                        continue;
                    }
                    if (!chunks) {
                        if (at.contains("/entities/")) {
                            ChunkPos pos = tag.read("Position", ChunkPos.CODEC).orElseThrow();
                            if (pos.x() != x || pos.z() != z) bad(at + ": entities of " + pos);
                        }
                        entities++;
                        continue;
                    }
                    if (theirs != null) {
                        CompoundTag other = read(theirs, x, z);
                        if (other == null || !ordered(other).equals(ordered(tag))) bad(at + " " + x + " " + z + ": " + (other == null ? "vanilla has none" : first(ordered(other), ordered(tag))));
                        else same++;
                    }
                    SerializableChunkData data = SerializableChunkData.parse(heights(file), containers, tag);
                    if (data == null) { bad(at + " " + x + " " + z + ": vanilla reads nothing"); continue; }
                    CompoundTag back = data.write();
                    if (!ordered(back).equals(ordered(tag))) bad(at + " " + x + " " + z + ", " + tag.getStringOr("status", "") + ", read and written by vanilla: " + first(ordered(tag), ordered(back)));
                    else { parsed++; statuses.merge(tag.getStringOr("status", ""), 1, Integer::sum); }
                }
            }
        }
        for (Path file : files(keep, ".dat")) {
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            if (file.endsWith("level.dat")) tag = tag.getCompoundOrEmpty("Data");
            if (tag.isEmpty()) bad(file + " is empty");
            nbt++;
        }
        String line = same + " chunks are vanilla's own again, " + parsed + " are the same after vanilla read and wrote them " + statuses + ", " + entities + " chunks of entities, " + poi + " chunks of POI with " + places + " places, " + nbt + " other files, " + bad + " bad";
        Files.writeString(Path.of(args[1]), line + "\n");
        // A world from live_kills.sh needs no entities or points of interest: its players only build.
        System.exit(bad == 0 && parsed > 0 && (args.length > 2 || entities > 0 && places > 0) ? 0 : 1);
    }
}
