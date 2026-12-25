// Writes sinks.txt: how far vanilla's `StructurePiecesBuilder.moveBelowSeaLevel` moves a mineshaft's room, for seas up to the
// ends of an `int`; `throws` where it throws. Lines: sea, the world's bottom, seed, answer, the next draw after it.
// Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcstruct/tools/Sinks.java OUT
import java.io.PrintWriter;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftPieces;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftStructure;

public class Sinks {
  public static void main(String[] a) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    int[] seas = {63, 32, -64, 2000, Integer.MAX_VALUE, Integer.MAX_VALUE - 9, Integer.MIN_VALUE, Integer.MIN_VALUE + 9, Integer.MIN_VALUE + 10, 1 << 30, -(1 << 30)};
    try (PrintWriter out = new PrintWriter(a[0])) {
      for (int sea : seas) for (int min : new int[] {-2032, -64, 0, 2016}) for (long seed = 1; seed <= 5; seed++) {
        var random = new LegacyRandomSource(seed);
        var pieces = new StructurePiecesBuilder();
        pieces.addPiece(new MineshaftPieces.MineShaftRoom(0, random, 2, 2, MineshaftStructure.Type.NORMAL));
        String said;
        try { said = "" + pieces.moveBelowSeaLevel(sea, min, random, 10); } catch (IllegalArgumentException e) { said = "throws"; }
        out.println(sea + " " + min + " " + seed + " " + said + " " + pieces.getBoundingBox().minY() + " " + random.nextInt(1000));
      }
    }
  }
}
