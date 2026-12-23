// Records Gaussian draws of vanilla's own random sources, for gaussian_tests.blood:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcgen/tools/Gaussians.java ~/.cache/bmc-ref/fixtures/mcgen/gaussians.bin
// Each of SOURCES in turn, with each of SEEDS in turn, DRAWS draws: each a double's bits, big end first.
import java.io.*;
import java.nio.file.*;
import java.util.function.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.*;

public class Gaussians {
  static final long[] SEEDS = {0L, 1L, -1L, 42L, 1234L, -987654321L, 8675309123456789L, Long.MIN_VALUE};
  static final int DRAWS = 2500;

  public static void main(String[] a) throws Exception {
    @SuppressWarnings("unchecked")
    LongFunction<RandomSource>[] sources = new LongFunction[] {
      (LongFunction<RandomSource>) s -> new LegacyRandomSource(s),
      (LongFunction<RandomSource>) s -> new SingleThreadedRandomSource(s),
      (LongFunction<RandomSource>) s -> new XoroshiroRandomSource(s),
      (LongFunction<RandomSource>) s -> new WorldgenRandom(new LegacyRandomSource(s)),
      (LongFunction<RandomSource>) s -> new WorldgenRandom(new XoroshiroRandomSource(s)),
    };
    try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(a[0]))))) {
      for (var source : sources)
        for (long seed : SEEDS) {
          RandomSource r = source.apply(seed);
          for (int i = 0; i < DRAWS; i++) out.writeLong(Double.doubleToRawLongBits(r.nextGaussian()));
        }
    }
  }
}
