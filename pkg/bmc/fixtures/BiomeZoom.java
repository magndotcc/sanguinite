import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.biome.*;

/** Which quarter vanilla takes a block's biome from (`BiomeManager.getBiome`), for climate_tests.blood. */
public class BiomeZoom {
    public static void main(String[] a) throws Exception {
        StringBuilder o = new StringBuilder();
        Random r = new Random(4);
        for (int i = 0; i < 40; i++) {
            long seed = i < 10 ? i - 5 : r.nextLong();
            int[] got = new int[3];
            int x = r.nextInt(2000) - 1000, y = r.nextInt(400) - 70, z = i % 5 == 0 ? -r.nextInt(30000000) : r.nextInt(300) - 150;
            new BiomeManager((qx, qy, qz) -> { got[0] = qx; got[1] = qy; got[2] = qz; return null; }, seed).getBiome(new BlockPos(x, y, z));
            o.append("    (").append(seed).append(", [").append(x).append(", ").append(y).append(", ").append(z).append("], [").append(got[0]).append(", ").append(got[1]).append(", ").append(got[2]).append("]),\n");
        }
        java.nio.file.Files.writeString(java.nio.file.Path.of(a[0]), o);
    }
}
