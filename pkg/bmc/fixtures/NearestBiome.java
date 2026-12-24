// Records where vanilla's own BiomeSource.findClosestBiome3d finds biomes, as /locate biome asks it:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" NearestBiome.java OUT/nearest_biomes.txt
// A line: dimension, x, y, z, the biomes wanted (commas), then what was found: "x y z name" or "none". The seed is 1.
import java.io.PrintWriter;
import java.lang.reflect.Proxy;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

public class NearestBiome {
  public static void main(String[] a) throws Exception {
    SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    HolderLookup.Provider all = VanillaRegistries.createWorldLookup();
    HolderGetter<Biome> biomes = all.lookupOrThrow(Registries.BIOME);
    var lists = all.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST);
    BiomeSource[] sources = {
      MultiNoiseBiomeSource.createFromPreset(lists.getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)),
      MultiNoiseBiomeSource.createFromPreset(lists.getOrThrow(MultiNoiseBiomeSourceParameterLists.NETHER)), TheEndBiomeSource.create(biomes) };
    List<ResourceKey<NoiseGeneratorSettings>> settings = List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.NETHER, NoiseGeneratorSettings.END);
    int[][] heights = {{-64, 319}, {0, 255}, {0, 255}};
    int[][] from = {{0, 64, 0}, {-1234, 200, 987}, {70001, -70, -50003}};
    try (PrintWriter out = new PrintWriter(a[0])) {
      for (int d = 0; d < 3; d++) {
        int low = heights[d][0], high = heights[d][1];
        LevelReader level = (LevelReader) Proxy.newProxyInstance(LevelReader.class.getClassLoader(), new Class<?>[] {LevelReader.class}, (p, m, v) -> switch (m.getName()) {
          case "getMinY" -> low; case "getMaxY" -> high; default -> throw new IllegalStateException(m.getName()); });
        RandomState random = RandomState.createForTesting(all.lookupOrThrow(Registries.NOISE), 1L, all.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(settings.get(d)).value());
        List<String> names = new ArrayList<>();
        for (Holder<Biome> b : sources[d].possibleBiomes()) names.add(b.unwrapKey().get().identifier().toString());
        Collections.sort(names);
        List<List<String>> asks = new ArrayList<>();
        for (String n : names) asks.add(List.of(n));
        asks.add(List.of(names.get(0), names.get(names.size() - 1)));
        asks.add(List.of("minecraft:the_void"));
        for (int[] f : from) for (List<String> ask : asks) {
          var found = sources[d].findClosestBiome3d(new BlockPos(f[0], f[1], f[2]), 6400, 32, 64, h -> ask.contains(h.unwrapKey().get().identifier().toString()), random, level);
          out.println(d + " " + f[0] + " " + f[1] + " " + f[2] + " " + String.join(",", ask) + " " + (found == null ? "none"
            : found.getFirst().getX() + " " + found.getFirst().getY() + " " + found.getFirst().getZ() + " " + found.getSecond().unwrapKey().get().identifier()));
        }
      }
    }
    System.exit(0);
  }
}
