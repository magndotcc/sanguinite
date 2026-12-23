// Records where vanilla's own search puts a dimension's origin, for origin_tests.blood:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcgen/tools/Origins.java ~/.cache/bmc-ref/fixtures/mcgen/origins.txt
// A line for each settings and seed: settings, seed, chunk x, chunk z.
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

public class Origins {
  public static void main(String[] a) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    HolderLookup.Provider all = VanillaRegistries.createWorldLookup();
    var out = new StringBuilder();
    for (String name : new String[] {"overworld", "large_biomes", "amplified", "nether"}) {
      var settings = all.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.withDefaultNamespace(name)));
      var biome = all.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
      var generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(biome), settings);
      Random seeds = new Random(26);
      int count = name.equals("overworld") ? 200 : name.equals("nether") ? 5 : 60;
      for (int i = 0; i < count; i++) {
        long seed = i < 5 ? i - 2 : seeds.nextLong();
        var at = generator.getOrigin(RandomState.createForTesting(all.lookupOrThrow(Registries.NOISE), seed, settings.value()));
        out.append(name).append(' ').append(seed).append(' ').append(at.x()).append(' ').append(at.z()).append('\n');
      }
    }
    Files.writeString(Path.of(a[0]), out);
  }
}
