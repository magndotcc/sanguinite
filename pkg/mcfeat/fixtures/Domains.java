import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.io.PrintWriter;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * What vanilla says of biomes whose features are placed too far away: random placements in small registries of biomes.
 * `tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcfeat/fixtures/Domains.java OUT`. A line is one
 * registry: {"features": [[name or "", json]..], "biomes": [[[feature..]..]..], "errors": [[biome, message]..]}.
 */
public class Domains {
    static Random r = new Random(779);
    static JsonElement json(String s) { return JsonParser.parseString(s); }

    static String provider(int low, int high) {
        int a = low + r.nextInt(high - low + 1), b = low + r.nextInt(high - low + 1);
        int x = Math.min(a, b), y = Math.max(a, b);
        return switch (r.nextInt(5)) {
            case 0 -> "" + a;
            case 1 -> "{\"type\":\"uniform\",\"min_inclusive\":" + x + ",\"max_inclusive\":" + y + "}";
            case 2 -> "{\"type\":\"biased_to_bottom\",\"min_inclusive\":" + x + ",\"max_inclusive\":" + y + "}";
            case 3 -> "{\"type\":\"clamped\",\"source\":{\"type\":\"uniform\",\"min_inclusive\":" + x + ",\"max_inclusive\":" + y + "},\"min_inclusive\":" + low + ",\"max_inclusive\":" + a + "}";
            default -> "{\"type\":\"weighted_list\",\"distribution\":[{\"data\":" + a + ",\"weight\":1},{\"data\":" + b + ",\"weight\":3}]}";
        };
    }

    static String modifier(int deep) {
        return switch (r.nextInt(deep > 2 ? 9 : 11)) {
            case 0, 1 -> "{\"type\":\"in_square\"}";
            case 2 -> "{\"type\":\"count_on_every_layer\",\"count\":3}";
            case 3 -> "{\"type\":\"count\",\"count\":4}";
            case 4, 5 -> "{\"type\":\"offset\",\"x\":" + provider(-16, 16) + ",\"y\":" + provider(-16, 16) + ",\"z\":" + provider(-16, 16) + "}";
            case 6 -> "{\"type\":\"cuboid\",\"xz_size\":" + provider(1, 16) + ",\"y_size\":" + provider(1, 16) + "}";
            case 7 -> {
                var all = new ArrayList<String>();
                for (int n = 1 + r.nextInt(3); n > 0; n--) all.add("[" + (r.nextInt(200) - 100) + "," + r.nextInt(50) + "," + (r.nextInt(200) - 100) + "]");
                yield "{\"type\":\"fixed_placement\",\"positions\":[" + String.join(",", all) + "]}";
            }
            case 8 -> r.nextBoolean() ? "{\"type\":\"biome\"}" : "{\"type\":\"heightmap\",\"heightmap\":\"WORLD_SURFACE_WG\"}";
            default -> {
                var all = new ArrayList<String>();
                for (int n = 1 + r.nextInt(3); n > 0; n--) all.add(modifier(deep + 1));
                yield "{\"type\":\"randomly_selected\",\"placements\":[" + String.join(",", all) + "]}";
            }
        };
    }

    public static void main(String[] args) throws Exception {
        var err = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true);
        try { record(args[0]); } catch (Throwable t) { t.printStackTrace(err); System.exit(1); }
    }

    static void record(String to) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var all = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        var ops = RegistryOps.create(JsonOps.INSTANCE, all);
        var plains = all.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS).value();
        int lines = 0;
        try (var out = new PrintWriter(to)) {
            for (int c = 0; c < 600; c++) {
                var features = new MappedRegistry<PlacedFeature>(Registries.PLACED_FEATURE, com.mojang.serialization.Lifecycle.stable());
                var holders = new ArrayList<Holder<PlacedFeature>>();
                var listed = new JsonArray();
                for (int n = 1 + r.nextInt(7); n > 0; n--) {
                    var mods = new ArrayList<String>();
                    for (int m = r.nextInt(5); m > 0; m--) mods.add(modifier(0));
                    // The number in it keeps two written out ones apart.
                    mods.add("{\"type\":\"count\",\"count\":" + (100 + holders.size()) + "}");
                    var node = json("{\"feature\":\"minecraft:oak\",\"placement\":[" + String.join(",", mods) + "]}");
                    var made = PlacedFeature.DIRECT_CODEC.parse(ops, node).getOrThrow();
                    String name = r.nextInt(4) == 0 ? "" : "test:f" + holders.size();
                    holders.add(name.isEmpty() ? Holder.direct(made) : features.register(ResourceKey.create(Registries.PLACED_FEATURE, Identifier.parse(name)), made, RegistrationInfo.BUILT_IN));
                    var pair = new JsonArray();
                    pair.add(name);
                    pair.add(node);
                    listed.add(pair);
                }
                var biomes = new MappedRegistry<Biome>(Registries.BIOME, com.mojang.serialization.Lifecycle.stable());
                var shown = new JsonArray();
                var keys = new ArrayList<ResourceKey<Biome>>();
                for (int b = 1 + r.nextInt(4); b > 0; b--) {
                    var steps = new ArrayList<HolderSet<PlacedFeature>>();
                    var biome = new JsonArray();
                    for (int s = r.nextInt(4); s > 0; s--) {
                        var step = new JsonArray();
                        var these = new ArrayList<Holder<PlacedFeature>>();
                        for (int k = r.nextInt(5); k > 0; k--) { int f = r.nextInt(holders.size()); step.add(f); these.add(holders.get(f)); }
                        biome.add(step);
                        steps.add(HolderSet.direct(these));
                    }
                    shown.add(biome);
                    var key = ResourceKey.create(Registries.BIOME, Identifier.parse("test:b" + keys.size()));
                    keys.add(key);
                    var make = BiomeGenerationSettings.class.getDeclaredConstructors()[0];
                    make.setAccessible(true);
                    var settings = (BiomeGenerationSettings) make.newInstance(HolderSet.direct(), steps);
                    biomes.register(key, new Biome.BiomeBuilder().hasPrecipitation(false).temperature(1).downfall(1).specialEffects(plains.getSpecialEffects()).mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(settings).build(), RegistrationInfo.BUILT_IN);
                }
                var errors = new LinkedHashMap<ResourceKey<?>, Exception>();
                features.freeze();
                biomes.freeze();
                Biome.validateRegistry(biomes, errors);
                var told = new JsonArray();
                for (var e : errors.entrySet()) { var pair = new JsonArray(); pair.add(keys.indexOf(e.getKey())); pair.add(e.getValue().getMessage()); told.add(pair); }
                var line = new JsonObject();
                line.add("features", listed);
                line.add("biomes", shown);
                line.add("errors", told);
                out.println(line);
                lines++;
            }
            out.println("end " + lines);
        }
    }
}
