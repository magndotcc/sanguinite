// Records which dimensions vanilla's own classes make of `level-type` and `generator-settings`, for
// dimensions_tests.blood here and in bmc:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcgen/tools/Dimensions.java ~/.cache/bmc-ref/fixtures/mcgen
// Six lines for each case: numbers of the overworld's generator (the spawn height in a level from -64 with 384 blocks and
// in one from 0 with 16, the sea level), the type, the settings as JSON, what the server logs (each line with its level,
// parted by tabs), the dimensions as JSON, and all of the saved settings as SNBT.
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.io.StringReader;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.dedicated.DedicatedServerProperties;
import net.minecraft.server.packs.repository.*;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.flat.*;
import org.apache.logging.log4j.*;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

public class Dimensions {
  static RegistryAccess.Frozen all;
  static final StringBuilder out = new StringBuilder();
  static final List<String> logged = new ArrayList<>();
  static int cases = 0;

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

  static void record(String type, String settings) {
    var p = new Properties();
    if (type != null) p.setProperty("level-type", type);
    p.setProperty("generator-settings", settings);
    p.setProperty("level-seed", "26");
    var properties = new DedicatedServerProperties(p);
    logged.clear();
    var made = properties.createDimensions(all);
    var said = String.join("\t", logged).replace("\n", "\\n");
    var whole = new WorldGenSettings(properties.worldOptions, made);
    var json = WorldDimensions.CODEC.codec().encodeStart(RegistryOps.create(JsonOps.INSTANCE, all), made).getOrThrow();
    var nbt = WorldGenSettings.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, all), whole).getOrThrow();
    var over = made.overworld();
    out.append(over.getSpawnHeight(LevelHeightAccessor.create(-64, 384))).append(' ').append(over.getSpawnHeight(LevelHeightAccessor.create(0, 16))).append(' ').append(over.getSeaLevel()).append('\n');
    out.append(type).append('\n').append(settings).append('\n').append(said).append('\n').append(json.getAsJsonObject().get("dimensions")).append('\n').append(nbt).append('\n');
    cases++;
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
    var catcher = new AbstractAppender("catcher", null, null, true, Property.EMPTY_ARRAY) {
      public void append(LogEvent e) { logged.add(e.getLevel() + " " + e.getMessage().getFormattedMessage()); }
    };
    catcher.start();
    ((org.apache.logging.log4j.core.Logger) LogManager.getRootLogger()).addAppender(catcher);
    // Every way to name a preset, also the wrong ones.
    for (var t : new String[] {null, "", "default", "minecraft:default", "normal", "minecraft:normal", "MINECRAFT:Normal", "flat", "minecraft:flat", "FLAT", "largebiomes", "largeBiomes", "large_biomes", "minecraft:large_biomes", "amplified", "single_biome_surface", "minecraft:single_biome_surface", "debug_all_block_states", "minecraft:debug_all_block_states", "flat_all_dimensions", "minecraft:flat_all_dimensions", "nonsense", "other:flat", "a:b:c", "bad name", ":flat", "minecraft:", "buffet", "customized", "default_1_1"}) {
      record(t, "{}");
      record(t, "{\"layers\":[{\"block\":\"minecraft:stone\",\"height\":3}]}");
    }
    // Every flat preset, by itself.
    var ops = RegistryOps.create(JsonOps.INSTANCE, all);
    all.lookupOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET).listElements().sorted(Comparator.comparing(h -> h.key().identifier().toString())).forEach(h -> record("minecraft:flat", FlatLevelGeneratorSettings.CODEC.encodeStart(ops, h.value().settings()).getOrThrow().toString()));
    // Fields that are missing, wrong or strange.
    for (var s : new String[] {
      "", "{\"layers\":[]}", "{\"layers\":{}}", "{\"layers\":null}", "{\"layers\":\"stone\"}", "{\"layers\":[1]}", "{\"layers\":[{}]}", "{\"layers\":[[]]}",
      "{\"layers\":[{\"block\":\"stone\"}]}", "{\"layers\":[{\"height\":1}]}", "{\"layers\":[{\"block\":\"stone\",\"height\":1},{\"block\":\"stoned\",\"height\":2},{\"block\":\"dirt\",\"height\":3}]}",
      "{\"layers\":[{\"block\":\"stone\",\"height\":-1},{\"block\":\"dirt\",\"height\":4065},{\"block\":\"dirt\",\"height\":4064}]}", "{\"layers\":[{\"block\":\"stone\",\"height\":4064},{\"block\":\"dirt\",\"height\":1}]}",
      "{\"layers\":[{\"block\":\"stone\",\"height\":2000},{\"block\":\"sand\",\"height\":2000},{\"block\":\"dirt\",\"height\":2000}],\"features\":true}",
      "{\"layers\":[{\"block\":\"stone\",\"height\":2.9},{\"block\":\"dirt\",\"height\":\"3\"},{\"block\":\"sand\",\"height\":1e1},{\"block\":\"sand\",\"height\":true},{\"block\":\"sand\",\"height\":5000000000}]}",
      "{\"layers\":[{\"block\":\"stone\",\"height\":2,\"more\":1}],\"more\":[1,2]}", "{\"layers\":[{\"block\":\"Stone\",\"height\":2}]}", "{\"layers\":[{\"block\":\"minecraft:stone[a=b]\",\"height\":2}]}", "{\"layers\":[{\"block\":{\"Name\":\"stone\"},\"height\":2}]}",
      "{\"layers\":[],\"lakes\":1}", "{\"layers\":[],\"lakes\":true,\"features\":\"true\"}", "{\"layers\":[],\"lakes\":\"a\",\"features\":\"b\"}", "{\"layers\":[],\"lakes\":null}", "{\"lakes\":true,\"features\":true}", "{\"lakes\":7}", "{\"layers\":[{\"block\":\"stoned\",\"height\":2}],\"lakes\":7}",
      "{\"layers\":[],\"biome\":\"nowhere\"}", "{\"layers\":[],\"biome\":\"desert\"}", "{\"layers\":[],\"biome\":7}", "{\"layers\":[],\"biome\":\"minecraft:the_void\",\"features\":true}", "{\"biome\":\"desert\"}", "{\"layers\":[],\"biome\":\"#minecraft:is_forest\"}", "{\"layers\":[],\"biome\":null}",
      "{\"layers\":[],\"structure_overrides\":[]}", "{\"layers\":[],\"structure_overrides\":\"villages\"}", "{\"layers\":[],\"structure_overrides\":[\"villages\"]}", "{\"layers\":[],\"structure_overrides\":[\"strongholds\",\"villages\",\"minecraft:villages\"]}",
      "{\"layers\":[],\"structure_overrides\":[\"villages\",\"towns\"]}", "{\"layers\":[],\"structure_overrides\":\"#minecraft:towns\"}", "{\"layers\":[],\"structure_overrides\":\"towns\"}", "{\"layers\":[],\"structure_overrides\":7}", "{\"layers\":[],\"structure_overrides\":{}}", "{\"layers\":[],\"structure_overrides\":[7]}", "{\"layers\":[],\"structure_overrides\":[[\"villages\"]]}", "{\"layers\":[],\"structure_overrides\":[\"#minecraft:villages\"]}",
      "{\"layers\":[{\"block\":\"stone\",\"height\":4000},{\"block\":\"stoned\",\"height\":1},{\"block\":\"dirt\",\"height\":4000},{\"block\":\"a b:dirt\",\"height\":4}],\"lakes\":3}",
      "{\"layers\":[{\"block\":\"stone\",\"height\":1.9e1},{\"block\":\"dirt\",\"height\":-0.5},{\"block\":\"sand\",\"height\":1e19},{\"block\":\"sand\",\"height\":4294967299},{\"block\":\"sand\",\"height\":0.03e2},{\"block\":\"sand\",\"height\":-4294967290},{\"block\":\"sand\",\"height\":1E300}]}",
      "{\"structures\":{\"village\":{}},\"layers\":[{\"block\":\"minecraft:bedrock\",\"height\":1}],\"biome\":\"minecraft:plains\"}",
    }) record("minecraft:flat", s);
    var random = new Random(26);
    var blocks = BuiltInRegistries.BLOCK.listElements().map(h -> h.key().identifier().toString()).sorted().toList();
    var biomes = all.lookupOrThrow(Registries.BIOME).listElements().map(h -> h.key().identifier().toString()).sorted().toList();
    var sets = all.lookupOrThrow(Registries.STRUCTURE_SET).listElements().map(h -> h.key().identifier().toString()).sorted().toList();
    for (int i = 0; i < 300; i++) {
      var o = new JsonObject();
      var layers = new JsonArray();
      int n = random.nextInt(8);
      for (int k = 0; k < n; k++) layers.add(layer(random.nextInt(40) == 0 ? "minecraft:nothing" : blocks.get(random.nextInt(blocks.size())), random.nextInt(40) == 0 ? 4000 : random.nextInt(random.nextInt(4) == 0 ? 60 : 5)));
      if (random.nextInt(30) != 0) o.add("layers", layers);
      if (random.nextInt(4) != 0) o.addProperty("biome", random.nextInt(20) == 0 ? "minecraft:nowhere" : biomes.get(random.nextInt(biomes.size())));
      if (random.nextInt(2) == 0) o.addProperty("lakes", random.nextBoolean());
      if (random.nextInt(2) == 0) { if (random.nextInt(30) == 0) o.addProperty("features", "yes"); else o.addProperty("features", random.nextBoolean()); }
      if (random.nextInt(2) == 0) {
        var some = new JsonArray();
        int m = random.nextInt(4);
        for (int k = 0; k < m; k++) some.add(random.nextInt(20) == 0 ? "minecraft:nothing" : sets.get(random.nextInt(sets.size())));
        o.add("structure_overrides", some);
      }
      record("flat", o.toString());
    }
    Files.writeString(Path.of(a[0], "dimensions.txt"), out);
    Files.writeString(Path.of(a[0], "dimensions.log"), cases + " cases\n");
  }
}
