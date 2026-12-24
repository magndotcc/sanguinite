import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.waypoints.Waypoint;

/// Records how vanilla reads `locator_bar_icon` of a saved living thing: tools/java -cp CLASSPATH IconCases.java OUT.
/// Lines `SNBT<TAB>style<TAB>color or -`; an icon that can't be read is the ordinary one, as in LivingEntity.
public class IconCases {
    static final Random R = new Random(11);
    static String pick(String... s) { return s[R.nextInt(s.length)]; }
    static String number() {
        return switch (R.nextInt(6)) {
            case 0 -> pick("0", "1", "-1", "255", "0b", "1b", "-128b", "300s", "-1s", "16711680", "-65536", "2147483647", "-2147483648");
            case 1 -> pick("1L", "4294967297L", "-1L", "9223372036854775807L");
            case 2 -> pick("1.5f", "-0.5f", "3000000000.0f", "0.999f", "1.0E30f");
            case 3 -> pick("0.5d", "-1.5d", "1.0E10d", "0.1d", "255.9d", "-1.0E300d");
            default -> "" + R.nextInt();
        };
    }
    static String part() { return R.nextInt(4) == 0 ? number() : pick("0.0f", "1.0f", "0.5f", "0.25d", "1.1f", "-0.1f", "0.003f", "0.9999f", "2.0f", "1b", "0", "\"a\""); }
    static String color() {
        return switch (R.nextInt(8)) {
            case 0 -> pick("\"red\"", "\"\"", "{}", "[]", "[B;1b,0b,1b]", "[I;1,0,1]", "[L;0L,1L,1L]", "[I;1,0]", "true");
            case 1, 2, 3 -> { int n = R.nextInt(5) == 0 ? R.nextInt(6) : 3; var l = new ArrayList<String>(); for (int i = 0; i < n; i++) l.add(part()); yield "[" + String.join(",", l) + "]"; }
            default -> number();
        };
    }
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        var out = new ArrayList<String>();
        while (out.size() < 4000) {
            var f = new ArrayList<String>();
            if (R.nextInt(8) != 0) f.add("style:" + pick("\"minecraft:default\"", "\"minecraft:bowtie\"", "\"bowtie\"", "\"a:b/c.d-e_f\"", "\"A:b\"", "\"a b\"", "\"\"", "\":x\"", "\"x:\"", "\"a:b:c\"", "5", "{}", "[\"bowtie\"]"));
            if (R.nextInt(8) != 0) f.add("color:" + color());
            if (R.nextInt(20) == 0) f.add("more:1");
            String t = R.nextInt(60) == 0 ? pick("5", "\"bowtie\"", "[]") : "{" + String.join(",", f) + "}";
            Tag tag; try { tag = TagParser.create(NbtOps.INSTANCE).parseFully(t); } catch (Exception e) { continue; }
            var icon = Waypoint.Icon.CODEC.parse(NbtOps.INSTANCE, tag).result().orElseGet(Waypoint.Icon::new);
            out.add(t + "\t" + icon.style.identifier() + "\t" + icon.color.map(String::valueOf).orElse("-"));
        }
        Files.write(Path.of(a[0]), out);
    }
}
