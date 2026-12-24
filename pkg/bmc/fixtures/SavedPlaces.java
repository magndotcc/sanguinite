// What vanilla's codec takes of a player's `Dimension`, `Pos` and `Rotation` (PrepareSpawnTask), also of broken ones:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/bmc/fixtures/SavedPlaces.java ~/.cache/bmc-ref/fixtures/bmc/saved_places.tsv
// Not in it: a place that is not finite. Vanilla lets the player in there, bmc at the spawn point.
// A line: the tag as SNBT, a tab, the level or -, a tab, the place's numbers or -, a tab, the rotation's or -.
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;

public class SavedPlaces {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        List<Tag> places = new ArrayList<>(), looks = new ArrayList<>(), levels = new ArrayList<>();
        for (String s : List.of("[1.5d,2.5d,3.5d]", "[1.5f,2.5f,3.5f]", "[1,2,3]", "[1L,2L,3L]", "[1s,2s,3s]", "[1b,2b,3b]", "[]", "[1.0d]", "[1.0d,2.0d]", "[1.0d,2.0d,3.0d,4.0d]", "[I;1,2,3]", "[L;1L,2L,3L]", "[B;1b,2b,3b]", "[I;1,2]", "\"x\"", "7", "{}", "[\"1\",\"2\",\"3\"]", "[1.0d,\"a\",3.0d]", "[1.0d,2.0d,\"a\"]", "[1.0d,2.0d,3.0d,\"a\"]", "[1.0e9d,-1.0e9d,5.0d]")) places.add(tag(s));
        for (String s : List.of("[10.0f,20.0f]", "[10.0d,20.0d]", "[10,20]", "[]", "[10.0f]", "[10.0f,20.0f,30.0f]", "\"x\"", "[\"a\",20.0f]", "[I;10,20]", "[\"a\",20.0f,30.0f]", "[400.0f,95.0f]", "[-20.0f,-500.0f]")) looks.add(tag(s));
        for (String s : List.of("\"minecraft:the_nether\"", "\"the_end\"", "\"a:b\"", "\"Not A Name\"", "5", "\"\"", "\"-1\"", "-1", "1")) levels.add(tag(s));
        List<String> out = new ArrayList<>();
        CompoundTag none = new CompoundTag(); one(out, none);
        for (Tag p : places) { CompoundTag c = whole(); c.put("Pos", p); one(out, c); }
        for (Tag l : looks) { CompoundTag c = whole(); c.put("Rotation", l); one(out, c); }
        for (Tag l : levels) { CompoundTag c = whole(); c.put("Dimension", l); one(out, c); }
        for (String k : List.of("Pos", "Rotation", "Dimension")) { CompoundTag c = whole(); c.remove(k); one(out, c); }
        Files.write(Path.of(a[0]), out);
    }
    static Tag tag(String s) throws Exception { return TagParser.parseCompoundFully("{a:" + s + "}").get("a"); }
    static CompoundTag whole() throws Exception { return TagParser.parseCompoundFully("{Dimension:\"minecraft:the_nether\",Pos:[7.5d,8.5d,9.5d],Rotation:[30.0f,40.0f]}"); }
    static void one(List<String> out, CompoundTag c) {
        ServerPlayer.SavedPosition p = c.read(ServerPlayer.SavedPosition.MAP_CODEC).orElse(ServerPlayer.SavedPosition.EMPTY);
        out.add(c + "\t" + p.dimension().map(k -> k.identifier().toString()).orElse("-") + "\t" + p.position().map(v -> v.x + " " + v.y + " " + v.z).orElse("-") + "\t" + p.rotation().map(v -> v.x + " " + v.y).orElse("-"));
    }
}
