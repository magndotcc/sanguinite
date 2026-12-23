// Records what vanilla's own classes answer about structures once they exist, for the tests: reading
// saved starts back (whole and damaged), the nearest structure, and which structure a block is in.
// Run it through record.sh. Its output never enters the repo.

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.*;
import net.minecraft.util.datafix.*;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;

public class RecordQueries {
  static final sun.misc.Unsafe UNSAFE;
  static {
    try { Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); UNSAFE = (sun.misc.Unsafe) f.get(null); }
    catch (Exception e) { throw new ExceptionInInitializerError(e); }
  }
  @SuppressWarnings("unchecked") static <T> T allocate(Class<T> c) throws Exception { return (T) UNSAFE.allocateInstance(c); }
  @SuppressWarnings("deprecation") static void put(Class<?> owner, String name, Object at, Object value) throws Exception {
    UNSAFE.putObject(at, UNSAFE.objectFieldOffset(owner.getDeclaredField(name)), value);
  }

  static final class Templates extends StructureTemplateManager {
    Map<Identifier, Optional<StructureTemplate>> loaded; HolderGetter<Block> blocks;
    private Templates() { super(null, null, null, null); }
    @Override public StructureTemplate getOrEmpty(Identifier id) { return get(id).orElse(StructureTemplate.EMPTY); }
    @Override public Optional<StructureTemplate> get(Identifier id) {
      Optional<StructureTemplate> had = loaded.get(id);
      if (had == null) loaded.put(id, had = load(id));
      return had;
    }
    private Optional<StructureTemplate> load(Identifier id) {
      try (InputStream in = RecordQueries.class.getClassLoader().getResourceAsStream("data/" + id.getNamespace() + "/structure/" + id.getPath() + ".nbt")) {
        if (in == null) return Optional.empty();
        CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        return Optional.of(StructureTemplate.load(blocks, DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), tag, NbtUtils.getDataVersion(tag, 500))));
      } catch (IOException e) { throw new UncheckedIOException(e); }
    }
  }

  /** A level that only knows its structure starts, made as they're asked for. Made without its constructor. */
  static final class Starts extends ServerLevel {
    Map<Long, ProtoChunk> chunks; World world;
    private Starts() { super(null, null, null, null, null, null, null, false); }
    @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
      ProtoChunk had = chunks.get(ChunkPos.pack(x, z));
      if (had == null) {
        had = world.make(x, z);
        chunks.put(ChunkPos.pack(x, z), had);
        world.check.onStructureLoad(had.getPos(), had.getAllStarts());
      }
      return had;
    }
    @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status) { return getChunk(x, z, status, true); }
  }

  static RegistryAccess.Frozen access;
  static Templates templates;
  static StructurePieceSerializationContext context;
  static Registry<Structure> registry;

  static final class World {
    long seed; NoiseBasedChunkGenerator generator; RandomState random; ChunkGeneratorStructureState state; LevelHeightAccessor heights;
    PalettedContainerFactory containers; ResourceKey<Level> dimension; StructureCheck check; StructureManager manager; Starts level;

    World(JsonObject input) throws Exception {
      seed = input.get("seed").getAsLong();
      Identifier id = Identifier.parse(input.get("settings").getAsString());
      Holder<NoiseGeneratorSettings> settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, id));
      BiomeSource source = BiomeSource.CODEC.parse(access.createSerializationContext(JsonOps.INSTANCE), input.get("source")).getOrThrow();
      JsonArray l = input.getAsJsonArray("level");
      heights = LevelHeightAccessor.create(l.get(0).getAsInt(), l.get(1).getAsInt());
      generator = new NoiseBasedChunkGenerator(source, settings);
      random = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), seed, settings.value());
      state = generator.createState(access.lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
      containers = PalettedContainerFactory.create(access);
      dimension = id.getPath().equals("nether") ? Level.NETHER : id.getPath().equals("end") ? Level.END : Level.OVERWORLD;
      check = new StructureCheck((pos, visitor) -> CompletableFuture.completedFuture(null), access, templates, dimension, generator, random, heights, source, seed, DataFixers.getDataFixer());
      WorldOptions options = new WorldOptions(seed, true, false);
      level = allocate(Starts.class);
      level.chunks = new HashMap<>(); level.world = this;
      manager = new StructureManager(level, options, check);
      ChunkMap map = allocate(ChunkMap.class); put(ChunkMap.class, "chunkGeneratorState", map, state);
      ServerChunkCache cache = allocate(ServerChunkCache.class); put(ServerChunkCache.class, "chunkMap", cache, map);
      MinecraftServer server = allocate(DedicatedServer.class);
      put(MinecraftServer.class, "worldGenSettings", server, new WorldGenSettings(options, null));
      put(ServerLevel.class, "server", level, server); put(ServerLevel.class, "chunkSource", level, cache); put(ServerLevel.class, "structureManager", level, manager);
    }

    ProtoChunk make(int x, int z) {
      ProtoChunk chunk = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, heights, containers, null);
      generator.createStructures(access, state, manager, chunk, templates, dimension).join();
      return chunk;
    }
  }

  static DataOutputStream open(Path p) throws IOException { return new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(Files.newOutputStream(p)))); }
  static void tag(DataOutputStream o, Tag t) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream(); NbtIo.writeAnyTag(t, new DataOutputStream(b)); o.writeInt(b.size()); b.writeTo(o);
  }

  static final List<String> notes = Collections.synchronizedList(new ArrayList<>());
  static void note(String s) { notes.add(s); }

  // Reading saved starts back.

  static int loads = 0, refused = 0, unsaved = 0;
  static void reload(DataOutputStream o, String id, long seed, CompoundTag in) throws IOException {
    Structure structure = registry.getValue(Identifier.parse(id));
    StructureStart start = StructureStart.load(context, in.copy(), seed, structure);
    Tag back = null;
    if (start != null) {
      // One whose junction names no projection can't be saved again.
      try { back = start.createTag(context, start.getChunkPos()); } catch (NullPointerException e) { unsaved++; return; }
    }
    o.writeBoolean(true); o.writeUTF(id); o.writeLong(seed); tag(o, in);
    o.writeBoolean(start != null);
    if (start != null) { tag(o, back); BoundingBox b = start.getBoundingBox(); for (int v : new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()}) o.writeInt(v); }
    else refused++;
    loads++;
  }

  static CompoundTag with(CompoundTag start, CompoundTag piece) { CompoundTag c = start.copy(); ListTag l = new ListTag(); l.add(piece); c.put("Children", l); return c; }

  static List<Tag> values(String key) {
    if (key.equals("id")) {
      List<Tag> l = new ArrayList<>();
      for (String s : new String[] {"minecraft:nvi", "pcp", "minecraft:BastionRemnant", "minecraft:runtime", ":jigsaw", "jigsaw", "MineCraft:MSCorridor", "x", "a b", "a:b:c", "a/b:c", "é", ""}) l.add(StringTag.valueOf(s));
      l.add(IntTag.valueOf(1));
      return l;
    }
    List<Tag> l = new ArrayList<>(List.of(StringTag.valueOf("x"), StringTag.valueOf("none"), IntTag.valueOf(7), IntTag.valueOf(-3), IntTag.valueOf(256), IntTag.valueOf(1), ByteTag.valueOf((byte) 1),
      ShortTag.valueOf((short) -2), LongTag.valueOf(4294967297L), LongTag.valueOf(4294967296L), FloatTag.valueOf(0.5f), FloatTag.valueOf(-0.5f), FloatTag.valueOf(256.5f), DoubleTag.valueOf(-2.7), DoubleTag.valueOf(Double.NaN),
      new ListTag(), new CompoundTag(), new IntArrayTag(new int[] {1, 2, 3, 4, 5, 6})));
    if (key.equals("BB") || key.equals("Entrances")) {
      l.add(new IntArrayTag(new int[] {9, 9, 9, 1, 2, 3})); l.add(new IntArrayTag(new int[] {1, 2, 3, 4, 5}));
      l.add(new ByteArrayTag(new byte[] {-1, 2, 3, 4, 5, 6})); l.add(new LongArrayTag(new long[] {1, 2, 3, 4, 5, 4294967302L}));
      ListTag mixed = new ListTag(); for (int i = 0; i < 6; i++) mixed.add(DoubleTag.valueOf(i * 1.75 - 3)); l.add(mixed);
      ListTag boxes = new ListTag(); boxes.add(mixed.copy()); boxes.add(StringTag.valueOf("x")); boxes.add(new IntArrayTag(new int[] {5, 5, 5, 4, 4, 4})); l.add(boxes);
    }
    if (key.equals("O")) for (int i = -6; i < 10; i++) l.add(IntTag.valueOf(i));
    return l;
  }

  static void damaged(DataOutputStream o, String id, long seed, CompoundTag start, CompoundTag piece) throws IOException {
    for (String key : new TreeSet<>(piece.keySet())) {
      // An unknown template or element is where bmc leaves the piece out; the sizes of temples it knows.
      boolean known = Set.of("Template", "Width", "Height", "Depth").contains(key);
      if (known) continue;
      CompoundTag gone = piece.copy(); gone.remove(key); reload(o, id, seed, with(start, gone));
      for (Tag v : values(key)) { if (key.equals("pool_element") && v instanceof CompoundTag) continue; CompoundTag c = piece.copy(); c.put(key, v.copy()); reload(o, id, seed, with(start, c)); }
    }
    if (piece.get("Properties") instanceof CompoundTag p) for (String key : new TreeSet<>(p.keySet())) {
      CompoundTag gone = piece.copy(); ((CompoundTag) gone.get("Properties")).remove(key); reload(o, id, seed, with(start, gone));
      for (Tag v : values(key)) { CompoundTag c = piece.copy(); ((CompoundTag) c.get("Properties")).put(key, v.copy()); reload(o, id, seed, with(start, c)); }
    }
    if (piece.get("junctions") instanceof ListTag l && !l.isEmpty()) for (String key : new TreeSet<>(((CompoundTag) l.get(0)).keySet())) {
      for (Tag v : values(key)) { CompoundTag c = piece.copy(); ((CompoundTag) ((ListTag) c.get("junctions")).get(0)).put(key, v.copy()); reload(o, id, seed, with(start, c)); }
    }
  }

  static void reloads(List<JsonObject> cases, Path out) throws Exception {
    Map<String, Integer> whole = new HashMap<>(); Map<String, Integer> pieces = new HashMap<>();
    try (DataOutputStream o = open(out)) {
      for (JsonObject c : cases) {
        long seed = c.getAsJsonObject("input").get("seed").getAsLong();
        JsonElement blob = c.get("out"); if (blob.isJsonArray()) blob = blob.getAsJsonArray().get(0);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(HexFormat.of().parseHex(blob.getAsString())));
        for (JsonElement e : c.getAsJsonObject("input").getAsJsonArray("ops")) {
          String op = e.getAsJsonArray().get(0).getAsString();
          int n = op.equals("ring_starts") ? in.readInt() : 1;
          for (int i = 0; i < n; i++) {
            CompoundTag all = (CompoundTag) NbtIo.readAnyTag(in, NbtAccounter.unlimitedHeap());
            for (String id : all.keySet()) {
              CompoundTag start = (CompoundTag) all.get(id);
              if (whole.merge(id, 1, Integer::sum) <= 3) reload(o, id, seed, start);
              for (Tag t : start.getListOrEmpty("Children")) {
                CompoundTag piece = (CompoundTag) t;
                // A piece of each kind, and for jigsaws one with junctions.
                boolean joined = piece.get("junctions") instanceof ListTag l && !l.isEmpty();
                if (piece.contains("junctions") && !joined) continue;
                if (pieces.merge(piece.getStringOr("id", ""), 1, Integer::sum) <= 1) damaged(o, id, seed, start, piece);
              }
              if (whole.get(id) == 1) {
                CompoundTag none = start.copy(); none.remove("Children"); reload(o, id, seed, none);
                for (String key : new String[] {"ChunkX", "references", "Children"}) for (Tag v : values(key)) { CompoundTag d = start.copy(); d.put(key, v.copy()); reload(o, id, seed, d); }
                CompoundTag more = start.copy(); ListTag l = more.getListOrEmpty("Children"); l.add(new CompoundTag()); l.add(StringTag.valueOf("x")); reload(o, id, seed, more);
              }
            }
          }
        }
      }
      o.writeBoolean(false);
    }
    note("reloads: " + loads + ", no start from " + refused + ", " + unsaved + " can't be saved again; " + pieces.size() + " kinds of piece");
  }

  // The nearest structure.

  static int locates = 0, found = 0;
  static JsonObject input(String seed, String settings, int low, int height, String source) {
    return JsonParser.parseString("{\"seed\":\"" + seed + "\",\"settings\":\"" + settings + "\",\"level\":[" + low + "," + height + "],\"source\":" + source + "}").getAsJsonObject();
  }
  static void locate(DataOutputStream o, World w, List<String> wanted, int x, int y, int z, int radius, boolean fresh) throws IOException {
    List<Holder<Structure>> list = new ArrayList<>();
    for (String s : wanted) list.add(registry.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Identifier.parse(s))));
    var got = w.generator.findNearestMapStructure(w.level, HolderSet.direct(list), new BlockPos(x, y, z), radius, fresh);
    o.writeBoolean(true); o.writeInt(wanted.size()); for (String s : wanted) o.writeUTF(s);
    o.writeInt(x); o.writeInt(y); o.writeInt(z); o.writeInt(radius); o.writeBoolean(fresh); o.writeBoolean(got != null);
    if (got != null) { found++; o.writeInt(got.getFirst().getX()); o.writeInt(got.getFirst().getY()); o.writeInt(got.getFirst().getZ()); o.writeUTF(got.getSecond().unwrapKey().orElseThrow().identifier().toString()); }
    locates++;
  }
  static List<String> tagged(String tag) {
    List<String> l = new ArrayList<>();
    for (Holder<Structure> h : registry.getOrThrow(net.minecraft.tags.TagKey.create(Registries.STRUCTURE, Identifier.parse(tag)))) l.add(h.unwrapKey().orElseThrow().identifier().toString());
    return l;
  }

  static void nearest(Path out) throws Exception {
    String over = "{\"type\":\"minecraft:multi_noise\",\"preset\":\"minecraft:overworld\"}", nether = "{\"type\":\"minecraft:multi_noise\",\"preset\":\"minecraft:nether\"}", end = "{\"type\":\"minecraft:the_end\"}";
    List<JsonObject> worlds = List.of(input("1105328639482988390", "minecraft:overworld", -64, 384, over), input("-4172144997902289642", "minecraft:overworld", -64, 384, over),
      input("77", "minecraft:nether", 0, 256, nether), input("12345", "minecraft:end", 0, 256, end));
    String[][] singles = {
      {"village_plains", "village_desert", "village_snowy", "mineshaft", "mineshaft_mesa", "stronghold", "monument", "buried_treasure", "shipwreck", "shipwreck_beached", "ruined_portal", "ruined_portal_ocean", "ocean_ruin_warm", "ocean_ruin_cold", "igloo",
        "desert_pyramid", "jungle_pyramid", "swamp_hut", "pillager_outpost", "ancient_city", "trail_ruins", "trial_chambers", "mansion", "fortress"},
      {"fortress", "bastion_remnant", "nether_fossil", "ruined_portal_nether", "village_plains"}, {"end_city", "stronghold"}};
    String[] tags = {"village", "dolphin_located", "eye_of_ender_located", "mineshaft", "shipwreck", "ruined_portal", "ocean_ruin", "on_treasure_maps", "abandoned_camp", "cats_spawn_in"};
    try (DataOutputStream o = open(out)) {
      Random r = new Random(5);
      o.writeInt(worlds.size());
      for (int k = 0; k < worlds.size(); k++) {
        JsonObject in = worlds.get(k); World w = new World(in);
        byte[] text = in.toString().getBytes("UTF-8"); o.writeInt(text.length); o.write(text);
        int set = Math.max(0, k - 1);
        for (String s : singles[set]) for (int i = 0; i < 3; i++) {
          int far = i == 0 ? 200 : i == 1 ? 20000 : 4000000;
          locate(o, w, List.of("minecraft:" + s), r.nextInt(2 * far) - far, r.nextInt(300) - 64, r.nextInt(2 * far) - far, s.equals("mansion") ? 12 : 25, false);
        }
        if (set == 0) for (String t : tags) for (int i = 0; i < 2; i++) locate(o, w, tagged("minecraft:" + t), r.nextInt(20000) - 10000, 64, r.nextInt(20000) - 10000, 20, false);
        // Each time the next one, as maps are made; then again without counting.
        String[] series = set == 0 ? new String[] {"buried_treasure", "shipwreck", "trial_chambers", "village_plains"} : set == 1 ? new String[] {"fortress"} : new String[] {"end_city"};
        for (String s : series) { for (int i = 0; i < 6; i++) locate(o, w, List.of("minecraft:" + s), 5000, 64, -3000, 20, true); locate(o, w, List.of("minecraft:" + s), 5000, 64, -3000, 20, false); }
        List<String> mixed = new ArrayList<>(); for (String s : singles[set]) if (!s.equals("mansion")) mixed.add("minecraft:" + s);
        for (int i = 0; i < 3; i++) { Collections.shuffle(mixed, r); locate(o, w, mixed, r.nextInt(60000) - 30000, r.nextInt(200), r.nextInt(60000) - 30000, 10, false); }
        o.writeBoolean(false);
      }
    }
    note("nearest: " + locates + ", " + found + " found");
  }

  // Which structure a block is in.

  static void inside(List<JsonObject> cases, Path out) throws Exception {
    int asked = 0, in = 0, mobs = 0;
    List<JsonObject> chosen = new ArrayList<>(); Set<String> kinds = new HashSet<>();
    for (JsonObject c : cases) {
      String id = c.get("id").getAsString();
      if (id.contains("stronghold") || !kinds.add(id.replaceAll("-\\d+$", "").replaceAll("abandoned_.*", "abandoned"))) continue;
      chosen.add(c);
    }
    try (DataOutputStream o = open(out)) {
      for (JsonObject c : chosen) {
        World w = new World(c.getAsJsonObject("input"));
        JsonArray op = null; ProtoChunk home = null;
        for (JsonElement e : c.getAsJsonObject("input").getAsJsonArray("ops")) {
          op = e.getAsJsonArray(); home = (ProtoChunk) w.level.getChunk(op.get(1).getAsInt(), op.get(2).getAsInt(), ChunkStatus.STRUCTURE_STARTS);
          if (!home.getAllStarts().isEmpty()) break;
        }
        if (home.getAllStarts().isEmpty()) continue;
        StructureStart start = home.getAllStarts().values().iterator().next();
        Random r = new Random(9);
        for (int k = 0; k < 2; k++) {
          BoundingBox p = start.getPieces().get(r.nextInt(start.getPieces().size())).getBoundingBox();
          ChunkPos at = new ChunkPos(p.getCenter().getX() >> 4, p.getCenter().getZ() >> 4);
          // Structures reaching further than references do keep to those that reach.
          ProtoChunk chunk = (ProtoChunk) w.level.getChunk(at.x(), at.z(), ChunkStatus.STRUCTURE_REFERENCES);
          StructureManager region = w.manager;
          references(w, chunk);
          byte[] text = c.getAsJsonObject("input").toString().getBytes("UTF-8");
          o.writeInt(text.length); o.write(text); o.writeInt(at.x()); o.writeInt(at.z());
          int count = 60; o.writeInt(count);
          for (int i = 0; i < count; i++) {
            BoundingBox q = start.getPieces().get(r.nextInt(start.getPieces().size())).getBoundingBox();
            int x = at.getMinBlockX() + r.nextInt(16), z = at.getMinBlockZ() + r.nextInt(16), y = q.minY() - 6 + r.nextInt(q.getYSpan() + 12);
            BlockPos pos = new BlockPos(x, y, z);
            o.writeInt(x); o.writeInt(y); o.writeInt(z);
            StructureStart whole = region.getStructureAt(pos, start.getStructure()), piece = region.getStructureWithPieceAt(x, y, z, start.getStructure());
            asked++; if (piece != null) in++;
            o.writeUTF(registry.getKey(start.getStructure()).toString());
            for (StructureStart s : new StructureStart[] {whole, piece}) { o.writeBoolean(s != null); if (s != null) { o.writeInt(s.getChunkPos().x()); o.writeInt(s.getChunkPos().z()); } }
            for (MobCategory category : MobCategory.values()) {
              // Without an override it goes on to ask the level for the biome's, which this one can't answer.
              try {
                var list = w.generator.getMobsAt(w.level, region, category, pos).unwrap(); mobs++;
                o.writeInt(list.size());
                for (var e : list) { o.writeUTF(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.value().type()).toString()); o.writeInt(e.weight()); o.writeInt(e.value().count().minInclusive()); o.writeInt(e.value().count().maxInclusive()); }
              } catch (NullPointerException e) { o.writeInt(-1); }
            }
          }
        }
      }
      o.writeInt(0);
    }
    note("inside: " + asked + " blocks, " + in + " in a piece, " + mobs + " overrides");
  }

  static void references(World w, ProtoChunk chunk) {
    ChunkPos c = chunk.getPos();
    for (int x = c.x() - 8; x <= c.x() + 8; x++) for (int z = c.z() - 8; z <= c.z() + 8; z++) {
      ProtoChunk near = (ProtoChunk) w.level.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS);
      for (StructureStart s : near.getAllStarts().values())
        if (s.getBoundingBox().intersects(c.getMinBlockX(), c.getMinBlockZ(), c.getMinBlockX() + 15, c.getMinBlockZ() + 15)) chunk.addReferenceForStructure(s.getStructure(), near.getPos().pack());
    }
  }

  /** Loads vanilla's registries; its log is of no use here. */
  static void start() throws Exception {
    SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); GenStruct.load();
    access = GenStruct.access; registry = access.lookupOrThrow(Registries.STRUCTURE);
    templates = allocate(Templates.class); templates.loaded = new java.util.concurrent.ConcurrentHashMap<>(); templates.blocks = access.lookupOrThrow(Registries.BLOCK);
    context = new StructurePieceSerializationContext(access, templates);
    org.apache.logging.log4j.core.config.Configurator.setRootLevel(org.apache.logging.log4j.Level.OFF);
  }

  public static void main(String[] a) throws Exception {
    start();
    List<JsonObject> cases = new ArrayList<>();
    for (String line : Files.readAllLines(Path.of(a[0]))) {
      JsonObject c = JsonParser.parseString(line).getAsJsonObject();
      if (c.get("id").getAsString().startsWith("starts-")) cases.add(c);
    }
    Path dir = Path.of(a[1]); Files.createDirectories(dir);
    List<Thread> work = new ArrayList<>(); List<Throwable> bad = Collections.synchronizedList(new ArrayList<>());
    interface Job { void run() throws Exception; }
    Map<String, Job> jobs = Map.of("reloads", () -> reloads(cases, dir.resolve("reloads.bin")), "nearest", () -> nearest(dir.resolve("nearest.bin")), "inside", () -> inside(cases, dir.resolve("inside.bin")));
    for (Job j : a.length > 2 ? List.of(jobs.get(a[2])) : jobs.values())
      work.add(new Thread(null, () -> { try { j.run(); } catch (Throwable e) { bad.add(e); } }, "record", 64 << 20));
    for (Thread t : work) t.start();
    for (Thread t : work) t.join();
    try (PrintWriter log = new PrintWriter(dir.resolve("record" + (a.length > 2 ? "-" + a[2] : "") + ".log").toFile())) { for (Throwable t : bad) t.printStackTrace(log); for (String n : notes) log.println(n); }
    System.exit(bad.isEmpty() ? 0 : 1);
  }
}
