// Writes structures.dat: everything about structures the server reads, packed from vanilla's own
// classes and data pack. Run it through gen.sh. The layout is documented in ../format.blood.
//
// Nothing of Mojang's is in this file; what it writes is, so its output never enters the repo.

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.Deflater;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.block.entity.JigsawBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.pools.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;

public class GenStruct {
  static final int VERSION = 2;

  static LayeredRegistryAccess<RegistryLayer> layers;
  static CloseableResourceManager resources;
  static RegistryAccess.Frozen access;

  /** A data pack's folder to load over vanilla's, or none. */
  static Path extra;

  /** Loads every registry as a server start does, with the vanilla pack alone or `extra` over it. */
  static void load() {
    PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
    resources = new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager().getSecond();
    if (extra != null) {
      List<net.minecraft.server.packs.PackResources> packs = new ArrayList<>(resources.listPacks().toList());
      packs.add(new net.minecraft.server.packs.PathPackResources(new net.minecraft.server.packs.PackLocationInfo("own", net.minecraft.network.chat.Component.literal("own"),
          net.minecraft.server.packs.repository.PackSource.DEFAULT, Optional.empty()), extra));
      resources = new net.minecraft.server.packs.resources.MultiPackResourceManager(net.minecraft.server.packs.PackType.SERVER_DATA, packs);
    }
    LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
    List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
    RegistryAccess.Frozen context = initial.getAccessForLoading(RegistryLayer.WORLD);
    List<HolderLookup.RegistryLookup<?>> lookups = TagLoader.buildUpdatedLookups(context, tags);
    RegistryAccess.Frozen world = RegistryDataLoader.load(resources, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    tags.forEach(Registry.PendingTags::apply);
    layers = initial.replaceFrom(RegistryLayer.WORLD, world);
    access = layers.compositeAccess();
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(DataComponentInitializers.PendingComponents::apply);
  }

  /** Little-endian output with variable-length integers. */
  static final class Out {
    final ByteArrayOutputStream b = new ByteArrayOutputStream();
    void u8(int v) { b.write(v); }
    void bool(boolean v) { b.write(v ? 1 : 0); }
    void uv(long v) {
      if (v < 0) throw new IllegalArgumentException("negative " + v);
      while (v >= 128) { b.write((int) (v & 127) | 128); v >>>= 7; }
      b.write((int) v);
    }
    void iv(int v) { uv(((long) v << 1 ^ (long) v >> 63) & 0xFFFFFFFFL); }
    void u32(int v) { for (int i = 0; i < 4; i++) b.write(v >>> (8 * i)); }
    void u64(long v) { u32((int) v); u32((int) (v >>> 32)); }
    void f32(float v) { u32(Float.floatToRawIntBits(v)); }
    void f64(double v) { u64(Double.doubleToRawLongBits(v)); }
    void bytes(byte[] v) { uv(v.length); b.write(v, 0, v.length); }
    void add(Out o) { byte[] v = o.b.toByteArray(); b.write(v, 0, v.length); }
  }

  static final Map<String, Integer> strings = new LinkedHashMap<>();
  static int str(String s) { return strings.computeIfAbsent(s, k -> strings.size()); }
  static int strOpt(String s) { return s == null ? 0 : str(s) + 1; }

  static final Map<String, Integer> nbtIndex = new HashMap<>();
  static final List<byte[]> nbts = new ArrayList<>();
  static int nbt(Tag tag) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    NbtIo.writeAnyTag(tag, new DataOutputStream(bytes));
    byte[] v = bytes.toByteArray();
    String key = new String(v, StandardCharsets.ISO_8859_1);
    Integer known = nbtIndex.get(key);
    if (known != null) return known;
    nbts.add(v);
    nbtIndex.put(key, nbts.size() - 1);
    return nbts.size() - 1;
  }

  static final Map<List<Integer>, Integer> blockSets = new LinkedHashMap<>();
  static int blockSet(Collection<Integer> ids) {
    List<Integer> l = new ArrayList<>(new TreeSet<>(ids));
    Integer known = blockSets.get(l);
    if (known != null) return known;
    blockSets.put(l, blockSets.size());
    return blockSets.size() - 1;
  }
  static int blockId(String id) {
    return BuiltInRegistries.BLOCK.getId(BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow());
  }
  static int blockTag(String id) {
    List<Integer> ids = new ArrayList<>();
    for (Holder<Block> h : BuiltInRegistries.BLOCK.getTagOrEmpty(TagKey.create(Registries.BLOCK, Identifier.parse(id)))) ids.add(BuiltInRegistries.BLOCK.getId(h.value()));
    if (ids.isEmpty()) throw new IllegalStateException("empty block tag " + id);
    return blockSet(ids);
  }
  /** A holder set as JSON writes one: an id, a `#tag`, or a list of ids. */
  static int holderSet(JsonElement e) {
    if (e.isJsonArray()) {
      List<Integer> ids = new ArrayList<>();
      for (JsonElement x : e.getAsJsonArray()) ids.add(blockId(x.getAsString()));
      return blockSet(ids);
    }
    String s = e.getAsString();
    return s.startsWith("#") ? blockTag(s.substring(1)) : blockSet(List.of(blockId(s)));
  }

  static <T> JsonElement json(Codec<T> codec, T value) {
    return codec.encodeStart(RegistryOps.create(JsonOps.INSTANCE, access), value).getOrThrow();
  }
  static BlockState state(JsonElement e) {
    return BlockState.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, access), e).getOrThrow();
  }
  static String plain(String id) { return id.startsWith("minecraft:") ? id.substring(10) : id; }
  static void only(JsonObject o, String... keys) {
    Set<String> known = Set.of(keys);
    for (String k : o.keySet()) if (!known.contains(k)) throw new IllegalStateException("unknown field " + k + " in " + o);
  }

  static void ruleTest(Out o, JsonObject t) {
    switch (plain(t.get("predicate_type").getAsString())) {
      case "always_true" -> o.u8(0);
      case "block_match" -> { o.u8(1); o.uv(blockId(t.get("block").getAsString())); }
      case "blockstate_match" -> { o.u8(2); o.uv(Block.getId(state(t.get("block_state")))); }
      case "tag_match" -> { o.u8(3); o.uv(blockTag(t.get("tag").getAsString())); }
      case "random_block_match" -> { o.u8(4); o.uv(blockId(t.get("block").getAsString())); o.f32(t.get("probability").getAsFloat()); }
      case "random_blockstate_match" -> { o.u8(5); o.uv(Block.getId(state(t.get("block_state")))); o.f32(t.get("probability").getAsFloat()); }
      default -> throw new IllegalStateException("rule test " + t);
    }
  }
  static void posTest(Out o, JsonObject t) {
    String kind = plain(t.get("predicate_type").getAsString());
    switch (kind) {
      case "always_true" -> o.u8(0);
      case "axis_aligned_linear_pos", "linear_pos" -> {
        o.u8(kind.startsWith("axis") ? 1 : 2);
        o.f32(t.has("min_chance") ? t.get("min_chance").getAsFloat() : 0);
        o.f32(t.has("max_chance") ? t.get("max_chance").getAsFloat() : 0);
        o.iv(t.has("min_dist") ? t.get("min_dist").getAsInt() : 0);
        o.iv(t.has("max_dist") ? t.get("max_dist").getAsInt() : 0);
        o.u8("xyz".indexOf(t.has("axis") ? t.get("axis").getAsString() : "y"));
      }
      default -> throw new IllegalStateException("position test " + t);
    }
  }
  static void processor(Out o, JsonObject p) {
    switch (plain(p.get("processor_type").getAsString())) {
      case "rule" -> {
        only(p, "processor_type", "rules");
        o.u8(0);
        JsonArray rules = p.getAsJsonArray("rules");
        o.uv(rules.size());
        for (JsonElement e : rules) {
          JsonObject r = e.getAsJsonObject();
          only(r, "input_predicate", "location_predicate", "position_predicate", "output_state", "block_entity_modifier");
          ruleTest(o, r.getAsJsonObject("input_predicate"));
          ruleTest(o, r.getAsJsonObject("location_predicate"));
          if (r.has("position_predicate")) posTest(o, r.getAsJsonObject("position_predicate")); else o.u8(0);
          o.uv(Block.getId(state(r.get("output_state"))));
          if (!r.has("block_entity_modifier")) o.u8(0);
          else {
            JsonObject m = r.getAsJsonObject("block_entity_modifier");
            switch (plain(m.get("type").getAsString())) {
              case "passthrough" -> o.u8(0);
              case "append_loot" -> { o.u8(1); o.uv(str(m.get("loot_table").getAsString())); }
              default -> throw new IllegalStateException("block entity modifier " + m);
            }
          }
        }
      }
      case "block_rot" -> {
        only(p, "processor_type", "integrity", "rottable_blocks");
        o.u8(1);
        o.f32(p.get("integrity").getAsFloat());
        o.uv(p.has("rottable_blocks") ? holderSet(p.get("rottable_blocks")) + 1 : 0);
      }
      case "protected_blocks" -> { only(p, "processor_type", "value"); o.u8(2); o.uv(holderSet(p.get("value"))); }
      case "capped" -> {
        only(p, "processor_type", "delegate", "limit");
        o.u8(3);
        o.uv(p.get("limit").getAsInt());
        processor(o, p.getAsJsonObject("delegate"));
      }
      default -> throw new IllegalStateException("processor " + p);
    }
  }

  // Processor lists by the text of their direct encoding, so that a list written inline shares.
  static final Map<String, Integer> lists = new HashMap<>();
  static final Out listOut = new Out();
  static int processorList(StructureProcessorList list) {
    JsonElement e = json(StructureProcessorType.DIRECT_CODEC, list);
    Integer known = lists.get(e.toString());
    if (known != null) return known;
    JsonArray ps = e.isJsonArray() ? e.getAsJsonArray() : e.getAsJsonObject().getAsJsonArray("processors");
    listOut.uv(ps.size());
    for (JsonElement p : ps) processor(listOut, p.getAsJsonObject());
    lists.put(e.toString(), lists.size());
    return lists.size() - 1;
  }

  static Object get(Object o, Class<?> c, String field) throws Exception {
    Field f = c.getDeclaredField(field);
    f.setAccessible(true);
    return f.get(o);
  }

  static final TreeMap<String, StructureTemplate> templates = new TreeMap<>();
  static final Map<String, Integer> templateIndex = new HashMap<>();

  static final Set<String> missing = new TreeSet<>();

  static void readTemplates() throws Exception {
    Map<String, StructureTemplate> read = new java.util.concurrent.ConcurrentHashMap<>();
    HolderGetter<Block> blocks = access.lookupOrThrow(Registries.BLOCK);
    resources.listResources("structure", id -> id.getPath().endsWith(".nbt")).entrySet().parallelStream().forEach(e -> {
      String path = e.getKey().getPath();
      String id = e.getKey().getNamespace() + ":" + path.substring("structure/".length(), path.length() - 4);
      try (InputStream in = e.getValue().open()) {
        CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        tag = DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), tag, NbtUtils.getDataVersion(tag, 500));
        read.put(id, StructureTemplate.load(blocks, tag));
      } catch (java.io.IOException x) {
        throw new java.io.UncheckedIOException(x);
      }
    });
    templates.putAll(read);
    for (String id : templates.keySet()) templateIndex.put(id, templateIndex.size());
  }

  /** The jigsaws' final states that aren't written as a block's name alone, by template and place: the last of `nbts`. */
  static final CompoundTag finals = new CompoundTag();

  static void template(Out o, String id, StructureTemplate t) throws Exception {
    Vec3i size = t.getSize();
    @SuppressWarnings("unchecked")
    List<StructureTemplate.Palette> palettes = (List<StructureTemplate.Palette>) get(t, StructureTemplate.class, "palettes");
    @SuppressWarnings("unchecked")
    List<StructureTemplate.StructureEntityInfo> entities = (List<StructureTemplate.StructureEntityInfo>) get(t, StructureTemplate.class, "entityInfoList");
    o.uv(str(id));
    o.uv(size.getX()); o.uv(size.getY()); o.uv(size.getZ());

    byte[] jigsaws = null, markers = null;
    o.uv(palettes.size());
    for (StructureTemplate.Palette p : palettes) {
      Map<BlockState, Integer> states = new LinkedHashMap<>();
      for (StructureTemplate.StructureBlockInfo b : p.blocks()) states.computeIfAbsent(b.state(), s -> states.size());
      o.uv(states.size());
      for (BlockState s : states.keySet()) o.uv(Block.getId(s));
      o.uv(p.blocks().size());
      // Each block: its distance in y, x, z order from the one before, whether its state is that
      // one's, and whether it has a block entity.
      Out bs = new Out();
      int at = -1, last = -1;
      for (StructureTemplate.StructureBlockInfo b : p.blocks()) {
        BlockPos q = b.pos();
        if (q.getX() < 0 || q.getY() < 0 || q.getZ() < 0 || q.getX() >= size.getX() || q.getY() >= size.getY() || q.getZ() >= size.getZ())
          throw new IllegalStateException(id + ": block outside the size at " + q);
        int i = (q.getY() * size.getX() + q.getX()) * size.getZ() + q.getZ();
        int s = states.get(b.state());
        boolean own = b.nbt() != null && !b.state().is(Blocks.JIGSAW) && !b.state().is(Blocks.STRUCTURE_BLOCK) && b.state().hasBlockEntity();
        int step = i - at - 1;
        long zig = ((long) step << 1 ^ (long) step >> 63) & 0xFFFFFFFFL;
        bs.uv(zig << 2 | (own ? 2 : 0) | (s == last ? 1 : 0));
        if (s != last) bs.uv(s);
        if (own) bs.uv(nbt(blockEntity(b.state(), b.nbt())));
        at = i;
        last = s;
      }
      o.bytes(bs.b.toByteArray());

      Out js = new Out();
      js.uv(p.jigsaws().size());
      List<StructureTemplate.StructureBlockInfo> raw = p.blocks(Blocks.JIGSAW);
      for (int k = 0; k < raw.size(); k++) {
        StructureTemplate.JigsawBlockInfo j = p.jigsaws().get(k);
        if (!Vec3i.ZERO.equals(j.pos().subtract(raw.get(k).pos()))) throw new IllegalStateException("jigsaw order");
        js.uv(j.pos().getX()); js.uv(j.pos().getY()); js.uv(j.pos().getZ());
        js.u8(JigsawBlock.getFrontFacing(j.state()).get3DDataValue());
        js.u8(JigsawBlock.getTopFacing(j.state()).get3DDataValue());
        js.bool(j.jointType() == JigsawBlockEntity.JointType.ROLLABLE);
        js.uv(str(j.name().toString()));
        js.uv(str(j.target().toString()));
        js.uv(str(j.pool().identifier().toString()));
        js.iv(j.placementPriority());
        js.iv(j.selectionPriority());
        BlockState becomes;
        try {
          becomes = BlockStateParser.parseForBlock(access.lookupOrThrow(Registries.BLOCK), raw.get(k).nbt().getStringOr("final_state", "minecraft:air"), true).blockState();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
          becomes = Blocks.STRUCTURE_VOID.defaultBlockState();
        }
        // Most are the name of what they become. The others are kept as they're written.
        String text = raw.get(k).nbt().getStringOr("final_state", "minecraft:air");
        String usual = becomes.is(Blocks.STRUCTURE_VOID) ? "minecraft:structure_void" : BuiltInRegistries.BLOCK.getKey(becomes.getBlock()).toString();
        if (!text.equals(usual)) { CompoundTag own = finals.getCompoundOrEmpty(id); own.putString("" + k, text); finals.put(id, own); }
        js.uv(becomes.is(Blocks.STRUCTURE_VOID) ? 0 : Block.getId(becomes) + 1);
      }
      Out ms = new Out();
      List<StructureTemplate.StructureBlockInfo> data = new ArrayList<>();
      for (StructureTemplate.StructureBlockInfo b : p.blocks(Blocks.STRUCTURE_BLOCK)) if (b.nbt() != null && b.nbt().getStringOr("mode", "").equals("DATA")) data.add(b);
      ms.uv(data.size());
      for (StructureTemplate.StructureBlockInfo b : data) {
        ms.uv(b.pos().getX()); ms.uv(b.pos().getY()); ms.uv(b.pos().getZ());
        ms.uv(str(b.nbt().getStringOr("metadata", "")));
      }
      if (jigsaws == null) { jigsaws = js.b.toByteArray(); markers = ms.b.toByteArray(); }
      else if (!Arrays.equals(jigsaws, js.b.toByteArray()) || !Arrays.equals(markers, ms.b.toByteArray()))
        throw new IllegalStateException(id + ": the palettes' jigsaws or markers differ");
    }
    if (jigsaws == null) { o.uv(0); o.uv(0); }
    else { o.b.write(jigsaws, 0, jigsaws.length); o.b.write(markers, 0, markers.length); }
    o.uv(entities.size());
    for (StructureTemplate.StructureEntityInfo e : entities) {
      o.f64(e.pos.x); o.f64(e.pos.y); o.f64(e.pos.z);
      o.iv(e.blockPos.getX()); o.iv(e.blockPos.getY()); o.iv(e.blockPos.getZ());
      o.uv(nbt(entity(e.nbt)));
    }
  }

  static final Set<Integer> containers = new TreeSet<>();
  static final Map<String, CompoundTag> ownData = new HashMap<>();

  /** A block entity's data as the game saves it once a template's has been loaded into it, at 0, 0, 0. */
  static CompoundTag blockEntity(BlockState state, CompoundTag given) {
    String key = Block.getId(state) + given.toString();
    CompoundTag known = ownData.get(key);
    if (known != null) return known;
    CompoundTag first = null;
    for (Mirror m : Mirror.values()) for (Rotation r : Rotation.values()) {
      BlockEntity e = ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state.mirror(m).rotate(r));
      CompoundTag data = given.copy();
      if (e instanceof RandomizableContainer) data.putLong("LootTableSeed", 1);
      e.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, access, data));
      CompoundTag out = e.saveWithFullMetadata(access);
      if (first == null) first = out;
      else if (!first.equals(out)) throw new IllegalStateException("a turn changes the data of " + state + ": " + first + " " + out);
    }
    ownData.put(key, first);
    return first;
  }

  /** The level entities are made in: only what they ask of it as they load. */
  static final class Fake extends ServerLevel {
    private Fake() { super(null, null, null, null, null, null, null, false); }
    @Override public net.minecraft.world.level.dimension.DimensionType dimensionType() {
      return access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD).value();
    }
    @Override public ResourceKey<net.minecraft.world.level.Level> dimension() { return net.minecraft.world.level.Level.OVERWORLD; }
    @Override public int getNextEntityId() { return 1; }
    @Override public RegistryAccess registryAccess() { return access; }
    @Override public net.minecraft.world.flag.FeatureFlagSet enabledFeatures() { return net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS; }
    @Override public int getMinY() { return -64; }
    @Override public int getHeight() { return 384; }
    @Override public int getSeaLevel() { return 63; }
    @Override public long getGameTime() { return 0; }
    @Override public long getOverworldClockTime() { return 0; }
    @Override public net.minecraft.world.Difficulty getDifficulty() { return net.minecraft.world.Difficulty.NORMAL; }
    @Override public long getSeed() { return 0; }
    @Override public net.minecraft.world.attribute.EnvironmentAttributeSystem environmentAttributes() { return attributes; }
    @Override public void playSound(Entity except, double x, double y, double z, net.minecraft.sounds.SoundEvent sound, net.minecraft.sounds.SoundSource source, float volume, float pitch) {}
    @Override public void playSound(Entity except, double x, double y, double z, Holder<net.minecraft.sounds.SoundEvent> sound, net.minecraft.sounds.SoundSource source, float volume, float pitch) {}
    @Override public net.minecraft.server.MinecraftServer getServer() { return server; }
    net.minecraft.world.attribute.EnvironmentAttributeSystem attributes;
    net.minecraft.server.MinecraftServer server;
  }
  static Fake level;
  static void makeLevel() throws Exception {
    Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
    f.setAccessible(true);
    sun.misc.Unsafe unsafe = (sun.misc.Unsafe) f.get(null);
    level = (Fake) unsafe.allocateInstance(Fake.class);
    level.server = (net.minecraft.server.MinecraftServer) unsafe.allocateInstance(net.minecraft.server.dedicated.DedicatedServer.class);
    level.attributes = net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build();
  }

  /** Without UUIDs, its riders' too: whoever loads it gives it one. */
  static void unnamed(CompoundTag tag) {
    tag.remove("UUID");
    for (Tag rider : tag.getListOrEmpty("Passengers")) unnamed((CompoundTag) rider);
  }

  static CompoundTag saved(Entity e) {
    TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
    if (!e.save(out)) throw new IllegalStateException("not saved: " + e);
    CompoundTag tag = out.buildResult();
    unnamed(tag);
    if (tag.contains("attributes")) {
      List<CompoundTag> l = new ArrayList<>();
      for (Tag t : tag.getListOrEmpty("attributes")) l.add((CompoundTag) t);
      l.sort(Comparator.comparing(a -> a.getStringOr("id", "")));
      ListTag sorted = new ListTag();
      sorted.addAll(l);
      tag.put("attributes", sorted);
    }
    return tag;
  }

  /** A template's entity as the game saves it once it's been made of the template's data. */
  static CompoundTag entity(CompoundTag given) {
    CompoundTag data = given.copy();
    data.remove("UUID");
    // The rider of a horse the template keeps as nothing but an empty compound isn't made.
    if (!data.contains("id")) return new CompoundTag();
    return saved(EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, access, data), level,
        new EntitySpawnRequest(EntitySpawnReason.STRUCTURE, false)).orElseThrow());
  }

  /** What the hand-written pieces spawn, as made, before it is put anywhere. */
  static final List<String> SPAWNED = List.of("witch", "cat", "elder_guardian", "drowned", "evoker", "vindicator", "allay", "shulker", "item_frame", "chest_minecart", "chicken", "zombie_nautilus");

  static final List<String> VILLAGERS = List.of("desert", "jungle", "savanna", "snow", "swamp", "taiga");

  static final Map<StructurePoolElement, Integer> elementIndex = new IdentityHashMap<>();
  static final Map<String, Integer> elementByCode = new HashMap<>();
  static final Out elementOut = new Out();
  static final List<Integer> heights = new ArrayList<>();

  /** An element, after those a list of elements holds, so an index always points backwards. */
  static int element(StructurePoolElement e) throws Exception {
    Tag code = StructurePoolElement.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, access), e).getOrThrow();
    String key = code.toString();
    Integer known = elementByCode.get(key);
    if (known != null) return known;
    Out o = new Out();
    int kind, height;
    if (e instanceof ListPoolElement l) {
      @SuppressWarnings("unchecked")
      List<StructurePoolElement> parts = (List<StructurePoolElement>) get(l, ListPoolElement.class, "elements");
      kind = 3;
      height = 0;
      o.uv(parts.size());
      for (StructurePoolElement p : parts) { int i = element(p); o.uv(i); height = Math.max(height, heights.get(i)); }
    } else if (e instanceof FeaturePoolElement f) {
      @SuppressWarnings("unchecked")
      Holder<net.minecraft.world.level.levelgen.placement.PlacedFeature> h = (Holder<net.minecraft.world.level.levelgen.placement.PlacedFeature>) get(f, FeaturePoolElement.class, "feature");
      kind = 2;
      height = 1;
      o.uv(str(h.unwrapKey().orElseThrow().identifier().toString()));
    } else if (e instanceof SinglePoolElement s) {
      @SuppressWarnings("unchecked")
      Either<Identifier, StructureTemplate> t = (Either<Identifier, StructureTemplate>) get(s, SinglePoolElement.class, "template");
      @SuppressWarnings("unchecked")
      Holder<StructureProcessorList> ps = (Holder<StructureProcessorList>) get(s, SinglePoolElement.class, "processors");
      @SuppressWarnings("unchecked")
      Optional<LiquidSettings> liquid = (Optional<LiquidSettings>) get(s, SinglePoolElement.class, "overrideLiquidSettings");
      kind = e instanceof LegacySinglePoolElement ? 1 : 0;
      String id = t.left().orElseThrow().toString();
      Integer ti = templateIndex.get(id);
      // Vanilla's own pools name a few templates it lacks, and it places an empty one for them.
      if (ti == null) { missing.add(id); templates.put(id, StructureTemplate.EMPTY); templateIndex.put(id, ti = templateIndex.size()); }
      height = Math.abs(templates.get(id).getSize().getY() - 1) + 1;
      o.uv(ti);
      o.uv(processorList(ps.value()));
      o.u8(liquid.map(l -> l.ordinal() + 1).orElse(0));
    } else if (e == EmptyPoolElement.INSTANCE) {
      kind = 4;
      height = 0;
    } else throw new IllegalStateException("pool element " + e);
    elementOut.u8(kind);
    elementOut.bool(e.getProjection() == StructureTemplatePool.Projection.RIGID);
    elementOut.uv(nbt(code));
    elementOut.add(o);
    heights.add(height);
    elementByCode.put(key, heights.size() - 1);
    return heights.size() - 1;
  }

  static final List<String> STEPS = List.of("raw_generation", "lakes", "local_modifications", "underground_structures", "surface_structures",
      "strongholds", "underground_ores", "underground_decoration", "fluid_springs", "vegetal_decoration", "top_layer_modification");
  static final List<String> ADAPT = List.of("none", "bury", "beard_thin", "beard_box", "encapsulate");
  static final List<String> KINDS = List.of("jigsaw", "buried_treasure", "desert_pyramid", "end_city", "fortress", "igloo", "jungle_temple",
      "mineshaft", "nether_fossil", "ocean_monument", "ocean_ruin", "ruined_portal", "shipwreck", "stronghold", "swamp_hut", "woodland_mansion");
  static final List<String> CATEGORIES = List.of("monster", "creature", "ambient", "axolotls", "underground_water_creature", "water_creature",
      "water_ambient", "misc");
  static final List<String> PLACEMENTS = List.of("on_land_surface", "partly_buried", "on_ocean_floor", "in_mountain", "underground", "in_nether");
  static int index(List<String> l, JsonElement e) {
    int i = l.indexOf(plain(e.getAsString()));
    if (i < 0) throw new IllegalStateException("unknown name " + e);
    return i;
  }
  static float num(JsonObject o, String k, float d) { return o.has(k) ? o.get(k).getAsFloat() : d; }
  static int whole(JsonObject o, String k, int d) { return o.has(k) ? o.get(k).getAsInt() : d; }

  static void biomes(Out o, HolderSet<net.minecraft.world.level.biome.Biome> set) {
    o.uv(set.size());
    for (Holder<net.minecraft.world.level.biome.Biome> h : set) o.uv(str(h.unwrapKey().orElseThrow().identifier().toString()));
  }
  static List<Holder<net.minecraft.world.level.biome.Biome>> tagged(TagKey<net.minecraft.world.level.biome.Biome> tag) {
    List<Holder<net.minecraft.world.level.biome.Biome>> l = new ArrayList<>();
    for (Holder<net.minecraft.world.level.biome.Biome> h : access.lookupOrThrow(Registries.BIOME).getTagOrEmpty(tag)) l.add(h);
    return l;
  }
  static void anchor(Out o, JsonObject a) {
    for (Map.Entry<String, JsonElement> e : a.entrySet()) {
      o.u8(List.of("absolute", "above_bottom", "below_top").indexOf(e.getKey()));
      o.iv(e.getValue().getAsInt());
      return;
    }
    throw new IllegalStateException("anchor " + a);
  }
  /** A height provider: constant or uniform, all vanilla's structures use. */
  static void height(Out o, JsonObject h) {
    if (!h.has("type")) { anchor(o, h); anchor(o, h); return; }
    switch (plain(h.get("type").getAsString())) {
      case "constant" -> { anchor(o, h.getAsJsonObject("value")); anchor(o, h.getAsJsonObject("value")); }
      case "uniform" -> { anchor(o, h.getAsJsonObject("min_inclusive")); anchor(o, h.getAsJsonObject("max_inclusive")); }
      default -> throw new IllegalStateException("height provider " + h);
    }
  }
  static void alias(Out o, JsonObject a) {
    switch (plain(a.get("type").getAsString())) {
      case "direct" -> { o.u8(0); o.uv(str(a.get("alias").getAsString())); o.uv(str(a.get("target").getAsString())); }
      case "random" -> {
        o.u8(1);
        o.uv(str(a.get("alias").getAsString()));
        JsonArray t = a.getAsJsonArray("targets");
        o.uv(t.size());
        for (JsonElement e : t) { o.uv(str(e.getAsJsonObject().get("data").getAsString())); o.uv(e.getAsJsonObject().get("weight").getAsInt()); }
      }
      case "random_group" -> {
        o.u8(2);
        JsonArray g = a.getAsJsonArray("groups");
        o.uv(g.size());
        for (JsonElement e : g) {
          o.uv(e.getAsJsonObject().get("weight").getAsInt());
          JsonArray d = e.getAsJsonObject().getAsJsonArray("data");
          o.uv(d.size());
          for (JsonElement x : d) alias(o, x.getAsJsonObject());
        }
      }
      default -> throw new IllegalStateException("pool alias " + a);
    }
  }

  static void structure(Out o, String id, Structure s, Registry<StructureTemplatePool> pools) {
    JsonObject j = json(Structure.DIRECT_CODEC, s).getAsJsonObject();
    int kind = index(KINDS, j.get("type"));
    o.uv(str(id));
    o.u8(kind);
    biomes(o, s.biomes());
    o.u8(index(STEPS, j.get("step")));
    o.u8(j.has("terrain_adaptation") ? index(ADAPT, j.get("terrain_adaptation")) : 0);
    JsonObject spawns = j.getAsJsonObject("spawn_overrides");
    o.uv(spawns.size());
    for (Map.Entry<String, JsonElement> e : spawns.entrySet()) {
      JsonObject v = e.getValue().getAsJsonObject();
      o.u8(index(CATEGORIES, new com.google.gson.JsonPrimitive(e.getKey())));
      o.bool(v.get("bounding_box").getAsString().equals("full"));
      JsonArray l = v.getAsJsonArray("spawns");
      o.uv(l.size());
      for (JsonElement x : l) {
        JsonObject y = x.getAsJsonObject();
        only(y, "type", "weight", "count");
        JsonElement c = y.get("count");
        if (c.isJsonObject() && !plain(c.getAsJsonObject().get("type").getAsString()).equals("uniform")) throw new IllegalStateException("count " + c);
        int least = c.isJsonObject() ? c.getAsJsonObject().get("min_inclusive").getAsInt() : c.getAsInt();
        int most = c.isJsonObject() ? c.getAsJsonObject().get("max_inclusive").getAsInt() : c.getAsInt();
        o.uv(BuiltInRegistries.ENTITY_TYPE.getId(BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(y.get("type").getAsString())).orElseThrow()));
        o.uv(y.get("weight").getAsInt()); o.uv(least); o.uv(most);
      }
    }
    List<String> shared = List.of("type", "biomes", "step", "terrain_adaptation", "spawn_overrides");
    Set<String> own = new TreeSet<>(j.keySet());
    own.removeAll(shared);
    switch (KINDS.get(kind)) {
      case "jigsaw" -> {
        own.removeAll(List.of("start_pool", "start_jigsaw_name", "size", "start_height", "use_expansion_hack", "project_start_to_heightmap",
            "max_distance_from_center", "pool_aliases", "dimension_padding", "liquid_settings"));
        o.uv(pools.getId(pools.getValueOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL, Identifier.parse(j.get("start_pool").getAsString())))));
        o.uv(j.has("start_jigsaw_name") ? str(j.get("start_jigsaw_name").getAsString()) + 1 : 0);
        o.uv(j.get("size").getAsInt());
        height(o, j.getAsJsonObject("start_height"));
        o.bool(j.get("use_expansion_hack").getAsBoolean());
        o.u8(j.has("project_start_to_heightmap") ? 1 + List.of("WORLD_SURFACE_WG", "WORLD_SURFACE", "OCEAN_FLOOR_WG", "OCEAN_FLOOR", "MOTION_BLOCKING",
            "MOTION_BLOCKING_NO_LEAVES").indexOf(j.get("project_start_to_heightmap").getAsString()) : 0);
        JsonElement far = j.get("max_distance_from_center");
        if (far.isJsonObject()) { o.uv(far.getAsJsonObject().get("horizontal").getAsInt()); o.uv(whole(far.getAsJsonObject(), "vertical", 4096)); }
        else { o.uv(far.getAsInt()); o.uv(far.getAsInt()); }
        JsonArray al = j.has("pool_aliases") ? j.getAsJsonArray("pool_aliases") : new JsonArray();
        o.uv(al.size());
        for (JsonElement e : al) alias(o, e.getAsJsonObject());
        JsonElement pad = j.get("dimension_padding");
        if (pad == null) { o.uv(0); o.uv(0); }
        else if (pad.isJsonObject()) { o.uv(whole(pad.getAsJsonObject(), "bottom", 0)); o.uv(whole(pad.getAsJsonObject(), "top", 0)); }
        else { o.uv(pad.getAsInt()); o.uv(pad.getAsInt()); }
        o.bool(j.has("liquid_settings") && j.get("liquid_settings").getAsString().equals("ignore_waterlogging"));
      }
      case "shipwreck" -> { own.remove("is_beached"); o.bool(j.get("is_beached").getAsBoolean()); }
      case "mineshaft" -> { own.remove("mineshaft_type"); o.bool(j.get("mineshaft_type").getAsString().equals("mesa")); }
      case "ocean_ruin" -> {
        own.removeAll(List.of("biome_temp", "large_probability", "cluster_probability"));
        o.bool(j.get("biome_temp").getAsString().equals("warm"));
        o.f32(j.get("large_probability").getAsFloat());
        o.f32(j.get("cluster_probability").getAsFloat());
      }
      case "nether_fossil" -> { own.remove("height"); height(o, j.getAsJsonObject("height")); }
      case "ruined_portal" -> {
        own.remove("setups");
        JsonArray l = j.getAsJsonArray("setups");
        o.uv(l.size());
        for (JsonElement e : l) {
          JsonObject x = e.getAsJsonObject();
          only(x, "placement", "air_pocket_probability", "mossiness", "overgrown", "vines", "can_be_cold", "replace_with_blackstone", "weight");
          o.u8(index(PLACEMENTS, x.get("placement")));
          o.f32(num(x, "air_pocket_probability", 0)); o.f32(num(x, "mossiness", 0));
          o.bool(x.get("overgrown").getAsBoolean()); o.bool(x.get("vines").getAsBoolean()); o.bool(x.get("can_be_cold").getAsBoolean());
          o.bool(x.get("replace_with_blackstone").getAsBoolean());
          o.f32(x.get("weight").getAsFloat());
        }
      }
      case "ocean_monument" -> {
        List<String> around = new ArrayList<>();
        for (Holder<net.minecraft.world.level.biome.Biome> h : access.lookupOrThrow(Registries.BIOME).getTagOrEmpty(net.minecraft.tags.BiomeTags.REQUIRED_OCEAN_MONUMENT_SURROUNDING))
          around.add(h.unwrapKey().orElseThrow().identifier().toString());
        o.uv(around.size());
        for (String b : around) o.uv(str(b));
      }
      default -> {}
    }
    if (!own.isEmpty()) throw new IllegalStateException(id + ": unknown fields " + own);
  }

  static void set(Out o, String id, StructureSet s, Registry<Structure> structures, Registry<StructureSet> sets) {
    o.uv(str(id));
    o.uv(s.structures().size());
    for (StructureSet.StructureSelectionEntry e : s.structures()) { o.uv(structures.getId(e.structure().value())); o.uv(e.weight()); }
    JsonObject p = json(StructureSet.DIRECT_CODEC, s).getAsJsonObject().getAsJsonObject("placement");
    JsonElement off = p.get("locate_offset");
    for (int i = 0; i < 3; i++) o.iv(off == null ? 0 : off.getAsJsonArray().get(i).getAsInt());
    o.u8(p.has("frequency_reduction_method") ? List.of("default", "legacy_type_1", "legacy_type_2", "legacy_type_3").indexOf(p.get("frequency_reduction_method").getAsString()) : 0);
    o.f32(num(p, "frequency", 1));
    o.uv(p.get("salt").getAsInt());
    if (p.has("exclusion_zone")) {
      JsonObject z = p.getAsJsonObject("exclusion_zone");
      o.uv(sets.getId(sets.getValueOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, Identifier.parse(z.get("other_set").getAsString())))) + 1);
      o.uv(z.get("chunk_count").getAsInt());
    } else { o.uv(0); o.uv(0); }
    switch (plain(p.get("type").getAsString())) {
      case "random_spread" -> {
        only(p, "type", "locate_offset", "frequency_reduction_method", "frequency", "salt", "exclusion_zone", "spacing", "separation", "spread_type");
        o.u8(0);
        o.uv(p.get("spacing").getAsInt()); o.uv(p.get("separation").getAsInt());
        o.bool(p.has("spread_type") && p.get("spread_type").getAsString().equals("triangular"));
      }
      case "concentric_rings" -> {
        only(p, "type", "locate_offset", "frequency_reduction_method", "frequency", "salt", "exclusion_zone", "distance", "spread", "count", "preferred_biomes");
        o.u8(1);
        o.uv(p.get("distance").getAsInt()); o.uv(p.get("spread").getAsInt()); o.uv(p.get("count").getAsInt());
        biomes(o, ((net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement) s.placement()).preferredBiomes());
      }
      default -> throw new IllegalStateException("placement " + p);
    }
  }

  static <T> String key(Registry<T> r, T v) { return r.getKey(v).toString(); }

  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    load();
    makeLevel();
    readTemplates();

    Registry<StructureTemplatePool> pools = access.lookupOrThrow(Registries.TEMPLATE_POOL);
    Out ps = new Out();
    ps.uv(pools.size());
    for (StructureTemplatePool p : pools) {
      ps.uv(str(key(pools, p)));
      ps.uv(pools.getId(p.getFallback().value()));
      int most = 0;
      List<Pair<StructurePoolElement, Integer>> l = p.getTemplates();
      ps.uv(l.size());
      for (Pair<StructurePoolElement, Integer> e : l) {
        int i = element(e.getFirst());
        if (e.getFirst() != EmptyPoolElement.INSTANCE) most = Math.max(most, heights.get(i));
        ps.uv(i);
        ps.uv(e.getSecond());
      }
      ps.uv(most);
    }

    Out ts = new Out();
    ts.uv(templates.size());
    String[] order = new String[templates.size()];
    templateIndex.forEach((id, i) -> order[i] = id);
    for (String id : order) template(ts, id, templates.get(id));

    Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);
    Out ss = new Out();
    ss.uv(structures.size());
    for (Structure s : structures) structure(ss, key(structures, s), s, pools);
    Registry<StructureSet> sets = access.lookupOrThrow(Registries.STRUCTURE_SET);
    Out es = new Out();
    es.uv(sets.size());
    for (StructureSet s : sets) set(es, key(sets, s), s, structures, sets);

    // How states turn: clockwise, then mirrored left to right, then front to back, each as the step
    // from the state's own number.
    Out turns = new Out();
    int states = Block.BLOCK_STATE_REGISTRY.size();
    turns.uv(states);
    for (int i = 0; i < states; i++) {
      BlockState b = Block.stateById(i), r = b.rotate(Rotation.CLOCKWISE_90);
      if (r.rotate(Rotation.CLOCKWISE_90) != b.rotate(Rotation.CLOCKWISE_180) || b.rotate(Rotation.CLOCKWISE_180).rotate(Rotation.CLOCKWISE_90) != b.rotate(Rotation.COUNTERCLOCKWISE_90))
        throw new IllegalStateException("turns don't add up for " + b);
      turns.iv(Block.getId(r) - i);
    }
    for (Mirror m : List.of(Mirror.LEFT_RIGHT, Mirror.FRONT_BACK)) for (int i = 0; i < states; i++) turns.iv(Block.getId(Block.stateById(i).mirror(m)) - i);
    for (int i = 0; i < states; i++) {
      BlockState b = Block.stateById(i);
      if (b.hasBlockEntity() && ((EntityBlock) b.getBlock()).newBlockEntity(BlockPos.ZERO, b) instanceof RandomizableContainer) containers.add(BuiltInRegistries.BLOCK.getId(b.getBlock()));
    }
    Out extra = new Out();
    extra.uv(blockSet(containers));
    biomes(extra, HolderSet.direct(tagged(net.minecraft.tags.BiomeTags.MINESHAFT_BLOCKING)));
    extra.uv(SPAWNED.size());
    for (String id : SPAWNED) {
      Entity e = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id)).orElseThrow().create(level, EntitySpawnReason.STRUCTURE);
      if (e instanceof net.minecraft.world.entity.decoration.ItemFrame f) f.setItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA), false);
      CompoundTag made = saved(e);
      // Drawn from the clock, and again where it's placed.
      made.remove("Rotation");
      if (made.contains("EggLayTime")) made.putInt("EggLayTime", 6000);
      extra.uv(nbt(made));
    }
    biomes(extra, HolderSet.direct(tagged(net.minecraft.tags.BiomeTags.SPAWNS_WARM_VARIANT_FARM_ANIMALS)));
    biomes(extra, HolderSet.direct(tagged(net.minecraft.tags.BiomeTags.SPAWNS_COLD_VARIANT_FARM_ANIMALS)));
    biomes(extra, HolderSet.direct(tagged(net.minecraft.tags.BiomeTags.MORE_FREQUENT_DROWNED_SPAWNS)));
    biomes(extra, HolderSet.direct(tagged(net.minecraft.tags.BiomeTags.SPAWNS_CORAL_VARIANT_ZOMBIE_NAUTILUS)));
    // The biomes of each villager type but plains.
    for (String id : VILLAGERS) {
      List<Holder<net.minecraft.world.level.biome.Biome>> l = new ArrayList<>();
      access.lookupOrThrow(Registries.BIOME).listElements().filter(h -> net.minecraft.world.entity.npc.villager.VillagerType.byBiome(h).identifier().getPath().equals(id)).forEach(l::add);
      biomes(extra, HolderSet.direct(l));
    }

    CompoundTag last = new CompoundTag();
    last.put("final_states", finals);
    nbt(last);

    Out body = new Out();
    body.uv(strings.size());
    for (String s : strings.keySet()) body.bytes(s.getBytes(StandardCharsets.UTF_8));
    body.uv(nbts.size());
    for (byte[] v : nbts) body.bytes(v);
    body.uv(blockSets.size());
    for (List<Integer> l : blockSets.keySet()) { body.uv(l.size()); for (int i : l) body.uv(i); }
    body.uv(lists.size());
    body.add(listOut);
    body.add(ts);
    body.uv(heights.size());
    body.add(elementOut);
    body.add(ps);
    body.add(ss);
    body.add(es);
    body.add(extra);
    body.add(turns);

    byte[] raw = body.b.toByteArray();
    long hash = 0xCBF29CE484222325L;
    for (byte b : raw) hash = (hash ^ (b & 255)) * 0x100000001B3L;
    Deflater d = new Deflater(9);
    d.setInput(raw);
    d.finish();
    Out file = new Out();
    file.b.write("BMCSTRUC".getBytes(StandardCharsets.US_ASCII));
    file.u32(VERSION);
    file.u32(raw.length);
    file.u64(hash);
    byte[] buffer = new byte[1 << 16];
    while (!d.finished()) file.b.write(buffer, 0, d.deflate(buffer));
    Path to = Path.of(args[0]);
    Path tmp = to.resolveSibling(to.getFileName() + ".tmp");
    Files.write(tmp, file.b.toByteArray());
    Files.move(tmp, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    System.err.println("strings " + strings.size() + ", nbt " + nbts.size() + ", templates " + templates.size() + " (" + ts.b.size() + " bytes), elements "
        + heights.size() + ", pools " + pools.size() + ", processor lists " + lists.size() + ", structures " + structures.size() + ", sets " + sets.size()
        + "; " + raw.length + " bytes raw, " + file.b.size() + " packed; missing templates: " + missing);
    System.exit(0);
  }
}
