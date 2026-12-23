import java.io.PrintWriter;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.FillLayerFeature;
import net.minecraft.world.level.levelgen.flat.*;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Which features vanilla gives a flat world and in which order: every biome, with and without lakes and features, for
 * three stacks of layers. `tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcfeat/fixtures/Flat.java OUT`.
 * A line: biome lakes features all_air fills(height:state,...) steps(feature,feature;...), `=` before each list.
 */
public class Flat {
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var all = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        var biomes = all.lookupOrThrow(Registries.BIOME);
        var lakes = FlatLevelGeneratorSettings.createLakesList(all.lookupOrThrow(Registries.PLACED_FEATURE));
        List<List<FlatLayerInfo>> stacks = List.of(
            List.of(new FlatLayerInfo(1, Blocks.BEDROCK), new FlatLayerInfo(2, Blocks.DIRT), new FlatLayerInfo(1, Blocks.GRASS_BLOCK)),
            List.of(new FlatLayerInfo(3, Blocks.AIR)),
            List.of(new FlatLayerInfo(1, Blocks.STONE), new FlatLayerInfo(2, Blocks.AIR), new FlatLayerInfo(1, Blocks.WATER), new FlatLayerInfo(2, Blocks.SHORT_GRASS), new FlatLayerInfo(1, Blocks.STONE), new FlatLayerInfo(1, Blocks.TORCH)));
        int lines = 0;
        try (var out = new PrintWriter(args[0])) {
            for (var biome : biomes.listElements().sorted(Comparator.comparing(b -> b.key().identifier().toString())).toList()) for (var stack : stacks) for (int n = 0; n < 4; n++) {
                var s = new FlatLevelGeneratorSettings(Optional.empty(), biome, lakes).withBiomeAndLayers(stack, Optional.empty(), biome);
                if ((n & 1) != 0) s.setAddLakes();
                if ((n & 2) != 0) s.setDecoration();
                var fills = new ArrayList<String>();
                boolean air = true;
                for (int i = 0; i < s.getLayers().size(); i++) {
                    var layer = s.getLayers().get(i);
                    air &= layer.is(Blocks.AIR);
                    if (!Heightmap.Types.MOTION_BLOCKING.isOpaque().test(layer)) fills.add(i + ":" + Block.getId(layer));
                }
                var made = s.adjustGenerationSettings(biome);
                var steps = new ArrayList<String>();
                for (var step : FeatureSorter.buildFeaturesPerStep(List.of((Holder<Biome>) biome), b -> made.features(), true)) {
                    var names = new ArrayList<String>();
                    for (PlacedFeature f : step.features()) names.add(name(made, f));
                    steps.add(String.join(",", names));
                }
                out.println(biome.key().identifier() + " " + (n & 1) + " " + (n >> 1) + " " + (air ? 1 : 0) + " =" + String.join(",", fills) + " =" + String.join(";", steps));
                lines++;
            }
            out.println("end " + lines);
        }
    }

    static String name(BiomeGenerationSettings s, PlacedFeature f) {
        for (var step : s.features()) for (var h : step) if (h.value() == f) return h.unwrapKey().map(k -> k.identifier().toString()).orElseGet(() -> {
            var fill = (FillLayerFeature) f.feature().value();
            return "fill/" + fill.height() + "/" + Block.getId(fill.state());
        });
        throw new IllegalStateException();
    }
}
