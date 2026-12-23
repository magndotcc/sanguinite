// Records normal draws of vanilla 26.4.1's random sources on a JVM started without options, as servers are.
// The `rng` goldens were made with `-XX:-UseLibmIntrinsic`, where `Math.log` is `StrictMath.log`.
//
// Compile together with Vanilla.java; run: Gaussians OUT_DIR. Writes gaussians.tsv: kind seed eight-draws(hex bits)
import java.io.PrintWriter;
import java.nio.file.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.*;

public class Gaussians {
  public static void main(String[] args) throws Exception {
    java.util.Random r = new java.util.Random(26_4_1);
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "gaussians.tsv")))) {
      for (int n = 0; n < 4000; n++) {
        long seed = r.nextLong();
        boolean xoro = n % 2 == 1;
        RandomSource s = xoro ? new XoroshiroRandomSource(seed, 1L) : new LegacyRandomSource(seed);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(String.format("%016x", Double.doubleToRawLongBits(s.nextGaussian())));
        out.println((xoro ? "xoroshiro" : "legacy") + "\t" + seed + "\t" + b);
      }
    }
  }
}
