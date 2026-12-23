// Records flat worlds from vanilla's own classes, for flat_tests.blood:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcgen/tools/Flats.java ~/.cache/bmc-ref/fixtures/mcgen
// Three lines for each case: the settings as JSON; the level's lowest y and height, then what vanilla makes of
// them: biome, lakes, features, spawn height, the state of each height of a chunk's terrain up to its last block
// (every column checked to be the same), the base column's free heights, and the layers features fill.
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.feature.*;
import net.minecraft.world.level.levelgen.flat.*;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public class Flats {
  static RegistryAccess.Frozen all;
  static final StringBuilder out = new StringBuilder();

  static void record(JsonElement json, int minY, int height) throws Exception {
    var ops = RegistryOps.create(JsonOps.INSTANCE, all);
    var parsed = FlatLevelGeneratorSettings.CODEC.parse(ops, json);
    out.append(json).append('\n').append(minY).append(' ').append(height).append('\n');
    if (parsed.result().isEmpty()) { out.append("error\n"); return; }
    var settings = parsed.result().get();
    var source = new FlatLevelSource(settings);
    // What a server's start does before the first chunk.
    source.validate();
    var level = LevelHeightAccessor.create(minY, height);
    var chunk = new ProtoChunk(new ChunkPos(3, -5), UpgradeData.EMPTY, level, PalettedContainerFactory.create(all), null);
    source.buildTerrain(chunk, null, null, null, null, null).join();
    var states = new ArrayList<Integer>();
    int last = 0;
    for (int y = minY; y < minY + height; y++) {
      BlockState s = chunk.getBlockState(new BlockPos(48, y, -80));
      for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) if (chunk.getBlockState(new BlockPos(48 + x, y, -80 + z)) != s) throw new IllegalStateException("not flat");
      states.add(Block.getId(s));
      if (!s.isAir()) last = states.size();
    }
    out.append(settings.getBiome().unwrapKey().get().identifier());
    out.append(' ').append(field(settings, "addLakes")).append(' ').append(field(settings, "decoration")).append(' ').append(source.getSpawnHeight(level)).append(' ').append(last);
    for (int i = 0; i < last; i++) out.append(' ').append(states.get(i));
    for (var type : new Heightmap.Types[] {Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG}) out.append(' ').append(source.getFirstFreeHeight(0, 0, type, level, null));
    var steps = source.getBiomeGenerationSettings(settings.getBiome()).features();
    var fills = new StringBuilder();
    int count = 0;
    if (steps.size() > GenerationStep.Decoration.TOP_LAYER_MODIFICATION.ordinal()) {
      for (Holder<PlacedFeature> f : steps.get(GenerationStep.Decoration.TOP_LAYER_MODIFICATION.ordinal())) {
        var j = PlacedFeature.DIRECT_CODEC.encodeStart(ops, f.value()).getOrThrow().toString();
        if (!j.contains("fill_layer")) continue;
        var o = find(JsonParser.parseString(j));
        BlockState s = BlockState.CODEC.parse(ops, o.get("state")).getOrThrow();
        fills.append(' ').append(o.get("height").getAsInt()).append(' ').append(Block.getId(s));
        count++;
      }
    }
    out.append(' ').append(count).append(fills).append('\n');
  }

  /** The object that has a fill layer's height and state. */
  static JsonObject find(JsonElement e) {
    if (!e.isJsonObject()) return null;
    var o = e.getAsJsonObject();
    if (o.has("height") && o.has("state")) return o;
    for (var v : o.entrySet()) { var r = find(v.getValue()); if (r != null) return r; }
    return null;
  }

  static Object field(Object o, String name) throws Exception {
    Field f = o.getClass().getDeclaredField(name);
    f.setAccessible(true);
    return f.get(o);
  }

  /** Loads every registry as a server start does, with the vanilla pack alone. */
  static void load() {
    var repository = ServerPacksSource.createVanillaTrustedRepository();
    var resources = new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager().getSecond();
    var initial = RegistryLayer.createRegistryAccess();
    var tags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
    var lookups = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
    var world = RegistryDataLoader.load(resources, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    tags.forEach(Registry.PendingTags::apply);
    all = initial.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
  }

  static JsonObject layer(String block, int height) {
    var o = new JsonObject();
    o.addProperty("block", block);
    o.addProperty("height", height);
    return o;
  }

  public static void main(String[] a) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    load();
    var ops = RegistryOps.create(JsonOps.INSTANCE, all);
    var presets = new ArrayList<JsonElement>();
    all.lookupOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET).listElements().sorted(Comparator.comparing(h -> h.key().identifier().toString())).forEach(h -> presets.add(FlatLevelGeneratorSettings.CODEC.encodeStart(ops, h.value().settings()).getOrThrow()));
    for (var p : presets) for (int[] level : new int[][] {{-64, 384}, {0, 256}, {-16, 16}}) record(p, level[0], level[1]);
    // Any blocks, biomes and heights, with fields missing, and some that vanilla refuses.
    var random = new Random(26);
    var blocks = BuiltInRegistries.BLOCK.listElements().map(h -> h.key().identifier().toString()).sorted().toList();
    var some = List.of("minecraft:air", "minecraft:water", "minecraft:lava", "minecraft:short_grass", "minecraft:cave_air", "minecraft:oak_leaves", "minecraft:kelp", "minecraft:snow", "minecraft:barrier");
    var biomes = all.lookupOrThrow(Registries.BIOME).listElements().map(h -> h.key().identifier().toString()).sorted().toList();
    for (int i = 0; i < 400; i++) {
      var o = new JsonObject();
      var layers = new JsonArray();
      int n = random.nextInt(12);
      for (int k = 0; k < n; k++) layers.add(layer(random.nextInt(3) == 0 ? some.get(random.nextInt(some.size())) : blocks.get(random.nextInt(blocks.size())), random.nextInt(40) == 0 ? 4000 : random.nextInt(random.nextInt(4) == 0 ? 60 : 5)));
      if (random.nextInt(30) != 0) o.add("layers", layers);
      if (random.nextInt(4) != 0) o.addProperty("biome", random.nextInt(20) == 0 ? "minecraft:nowhere" : random.nextInt(6) == 0 ? "minecraft:the_void" : biomes.get(random.nextInt(biomes.size())));
      if (random.nextInt(2) == 0) o.addProperty("lakes", random.nextBoolean());
      if (random.nextInt(2) == 0) { if (random.nextInt(30) == 0) o.addProperty("features", "yes"); else o.addProperty("features", random.nextBoolean()); }
      record(o, random.nextInt(8) * 16 - 64, (random.nextInt(24) + 1) * 16);
    }
    Files.writeString(Path.of(a[0], "flats.txt"), out);
    // The debug world: the number of states, then x, z and the state there, beside and in the grid.
    var debug = new StringBuilder();
    var source = new DebugLevelSource(all.lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS));
    var at = DebugLevelSource.class.getDeclaredMethod("getBlockStateFor", int.class, int.class);
    at.setAccessible(true);
    int states = ((List<?>) field(source, "allBlocks")).size();
    int side = 2 * (int) field(source, "gridWidth");
    debug.append(states).append('\n');
    for (int i = 0; i < 20000; i++) {
      int x = random.nextInt(side + 40) - 20, z = random.nextInt(side + 40) - 20;
      if (i < 12000) { x |= 1; z |= 1; }
      if (i < 200) x = side - 3 + i % 5;
      debug.append(x).append(' ').append(z).append(' ').append(Block.getId((BlockState) at.invoke(source, x, z))).append('\n');
    }
    Files.writeString(Path.of(a[0], "debug.txt"), debug);
  }
}
