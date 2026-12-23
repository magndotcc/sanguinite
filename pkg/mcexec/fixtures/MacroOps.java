// Vanilla's answers for macros: numbers as text, templates, and whole functions read from lines.
// Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" MacroOps.java COUNT SEED OUT
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.functions.*;
import net.minecraft.nbt.*;

public class MacroOps {
    static String esc(String s) { return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\r", "\\r"); }

    public static void main(String[] a) {
        try { run(Integer.parseInt(a[0]), Long.parseLong(a[1]), Path.of(a[2])); System.exit(0); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
    }

    static double number(Random r) {
        return switch (r.nextInt(9)) {
            case 0 -> Double.longBitsToDouble(r.nextLong());
            case 1 -> r.nextInt(2000) - 1000;
            case 2 -> (r.nextInt(200000) - 100000) / 1000.0;
            case 3 -> r.nextGaussian();
            case 4 -> (r.nextInt(1 << 20) * 2 + 1) / 65536.0 * (r.nextBoolean() ? 1 : -1);
            case 5 -> r.nextInt(100000) * 1e-15 + 5e-16;
            case 6 -> r.nextInt(1000) / 8.0;
            case 7 -> r.nextLong();
            default -> Math.scalb(r.nextDouble(), r.nextInt(80) - 60);
        };
    }

    static void run(int count, long seed, Path out) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Random r = new Random(seed);
        List<String> rows = new ArrayList<>();
        Method stringify = MacroFunction.class.getDeclaredMethod("stringify", Tag.class);
        stringify.setAccessible(true);
        double[] fixed = {0.0, -0.0, 1.0, 0.5, 0.005, 0.015, 0.045, 1e15, 1e16, 1e17, 1e-15, 5e-16, 1.5e-15, 2.5e-15, 4.9e-324, Double.MAX_VALUE,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.1 + 0.2, 9.999999999999999, 0.9999999999999999, 99.995, 1.005};
        for (int i = 0; i < count; i++) {
            double v = i < fixed.length ? fixed[i] : number(r);
            rows.add("double\t" + Long.toHexString(Double.doubleToRawLongBits(v)) + "\t" + stringify.invoke(null, DoubleTag.valueOf(v)) + "\t" + String.format(Locale.ROOT, "%.2f", v));
            float f = (float) v;
            rows.add("float\t" + Long.toHexString(Double.doubleToRawLongBits(f)) + "\t" + stringify.invoke(null, FloatTag.valueOf(f)) + "\t" + String.format(Locale.ROOT, "%.2f", (double) f));
        }
        String[] parts = {"$", "(", ")", "$(a)", "$(b_1)", "$(Ä)", "$(a b)", "$()", "say ", "x", " ", "$(a", "é", "$$", "$(c)", "(a)", "$(9)", "٣", "$(٣)", "-"};
        for (int i = 0; i < count / 4; i++) {
            StringBuilder s = new StringBuilder();
            int n = 1 + r.nextInt(7);
            for (int k = 0; k < n; k++) s.append(parts[r.nextInt(parts.length)]);
            String answer;
            try {
                StringTemplate t = StringTemplate.fromString(s.toString());
                List<String> values = new ArrayList<>();
                for (String v : t.variables()) values.add("<" + v + ">");
                answer = "ok\t" + String.join(",", t.variables()) + "\t" + esc(t.substitute(values));
            } catch (IllegalArgumentException e) { answer = "bad\t" + esc(e.getMessage()) + "\t"; }
            rows.add("template\t" + esc(s.toString()) + "\t" + answer);
        }
        Files.write(out, rows);
    }
}
