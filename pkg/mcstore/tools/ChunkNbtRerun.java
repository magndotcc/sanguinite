// Ported from Calcite (MIT): its vanilla adapter's probes, changed to write whole regions and NBT for mcstore's tests.
package calcite.rig.vanilla;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Runs the chunk_nbt probe on the recorded cases with `Status` spelled as 26.4.1 reads it. */
final class ChunkNbtRerun {
    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ChunkNbtProbe p = new ChunkNbtProbe();
        StringBuilder out = new StringBuilder();
        int[] kinds = new int[4];
        for (String line : Files.readAllLines(Path.of(a[0]))) {
            JsonObject c = JsonParser.parseString(line).getAsJsonObject();
            JsonObject in = c.getAsJsonObject("input");
            in.addProperty("snbt", in.get("snbt").getAsString().replace("Status:", "status:"));
            JsonObject o = new JsonObject();
            o.add("id", c.get("id"));
            o.add("input", in);
            byte[] r = p.run(in, List.of()).blobs().get(0);
            o.addProperty("out", HexFormat.of().formatHex(r));
            out.append(o).append('\n');
        }
        Files.writeString(Path.of(a[1]), out);
        System.exit(0);
    }
}
