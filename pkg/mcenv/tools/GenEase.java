// Records vanilla's easings, for ../ease_tests.blood.
// usage: java -cp <vanilla's classpath> GenEase.java OUT.bin
//
// The file is records to its end, big-endian: a byte and that many bytes of the easing's name, or of
// `bezier` and its four controls; an int and that many pairs of floats, what goes in and what comes out.
// The last record, `sine_table`, has `Mth.sin`'s table: the entry's number as a float, and the entry.
//
// Vanilla eases with `Math.pow` and `Math.sin`, whose last bit is not always `StrictMath`'s. This looks for
// inputs where that changes the easing's float, through every float from 2^-12 to 1, and records those too.
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.DoubleBinaryOperator;
import java.util.stream.IntStream;
import net.minecraft.util.*;

public class GenEase {
  static final String[] NAMES = {
    "constant", "linear", "in_back", "in_bounce", "in_circ", "in_cubic", "in_elastic", "in_expo", "in_quad", "in_quart", "in_quint",
    "in_sine", "in_out_back", "in_out_bounce", "in_out_circ", "in_out_cubic", "in_out_elastic", "in_out_expo", "in_out_quad",
    "in_out_quart", "in_out_quint", "in_out_sine", "out_back", "out_bounce", "out_circ", "out_cubic", "out_elastic", "out_expo",
    "out_quad", "out_quart", "out_quint", "out_sine",
  };
  static final int KEPT = 2000;

  static EasingType named(JsonElement e) { return EasingType.CODEC.parse(JsonOps.INSTANCE, e).getOrThrow(); }

  static double pow(double a, double b) { return StrictMath.pow(a, b); }
  static float half(double x, double n) { return (float) (1 - pow(2 - 2 * x, n) / 2); }

  /** The easing by `StrictMath`, for those that ask `Math` for more than a root; `other` for the rest. */
  static float strict(String name, float f, float other) {
    double x = f;
    boolean low = f < 0.5F;
    return switch (name) {
      case "in_elastic" -> (float) (-pow(2, 10 * x - 10) * StrictMath.sin((x * 10 - 10.75) * 2.094395160675049));
      case "out_elastic" -> (float) (pow(2, -10 * x) * StrictMath.sin((x * 10 - 0.75) * 2.094395160675049) + 1);
      case "in_out_elastic" -> {
        double s = StrictMath.sin((20 * x - 11.125) * 1.3962634801864624);
        yield low ? (float) (-(pow(2, 20 * x - 10) * s) / 2) : (float) (pow(2, -20 * x + 10) * s / 2 + 1);
      }
      case "in_expo" -> (float) pow(2, 10 * x - 10);
      case "out_expo" -> 1 - (float) pow(2, -10 * x);
      case "in_out_expo" -> low ? (float) (pow(2, 20 * x - 10) / 2) : (float) ((2 - pow(2, -20 * x + 10)) / 2);
      case "out_quint" -> 1 - (float) pow(1 - x, 5);
      case "in_out_circ" -> low ? (float) ((1 - Math.sqrt(1 - pow(2 * x, 2))) / 2) : (float) ((Math.sqrt(1 - pow(-2 * x + 2, 2)) + 1) / 2);
      case "in_out_cubic" -> low ? other : half(x, 3);
      case "in_out_quad" -> low ? other : half(x, 2);
      case "in_out_quart" -> low ? other : half(x, 4);
      case "in_out_quint" -> low ? other : half(x, 5);
      default -> other;
    };
  }

  static List<Float> differing(String name, EasingType e, AtomicLong count) {
    if (strict(name, 0.3F, 9) == 9 && strict(name, 0.7F, 9) == 9) return List.of();
    List<Float> found = Collections.synchronizedList(new ArrayList<>());
    int from = Float.floatToIntBits(0x1p-12F), to = Float.floatToIntBits(1F), part = 1 << 16;
    IntStream.range(0, (to - from) / part).parallel().forEach(p -> {
      for (int i = from + p * part; i < from + (p + 1) * part; i++) {
        float x = Float.intBitsToFloat(i), y = e.apply(x);
        if (Float.floatToIntBits(y) != Float.floatToIntBits(strict(name, x, y)) && count.incrementAndGet() > 0) found.add(x);
      }
    });
    Collections.sort(found);
    if (found.size() <= KEPT) return found;
    List<Float> some = new ArrayList<>();
    for (int i = 0; i < KEPT; i++) some.add(found.get((int) ((long) i * found.size() / KEPT)));
    return some;
  }

  static void put(DataOutputStream out, String name, List<Float> xs, java.util.function.Function<Float, Float> f) throws IOException {
    byte[] b = name.getBytes("UTF-8");
    out.writeByte(b.length);
    out.write(b);
    out.writeInt(xs.size());
    for (float x : xs) { out.writeInt(Float.floatToIntBits(x)); out.writeInt(Float.floatToIntBits(f.apply(x))); }
  }

  public static void main(String[] args) throws Exception {
    Random r = new Random(1);
    List<Float> inputs = new ArrayList<>(List.of(0F, 1F, Math.nextDown(1F), 0.5F, Math.nextDown(0.5F), Math.nextUp(0.5F), Float.MIN_VALUE));
    // As a track makes them, from whole ticks; evenly spread; and every size down to the smallest.
    for (int i = 0; i < 12000; i++) { int n = 2 + r.nextInt(24000); inputs.add((float) (long) (1 + r.nextInt(n - 1)) / (float) n); }
    for (int i = 0; i < 8000; i++) inputs.add(r.nextFloat());
    for (int i = 0; i < 4000; i++) inputs.add(Float.intBitsToFloat(1 + r.nextInt(Float.floatToIntBits(1F))));
    StringBuilder told = new StringBuilder();
    long total = 0;
    try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[0]))))) {
      for (String name : NAMES) {
        EasingType e = named(new JsonPrimitive(name));
        AtomicLong count = new AtomicLong();
        List<Float> xs = new ArrayList<>(inputs);
        xs.addAll(differing(name, e, count));
        put(out, name, xs, e::apply);
        total += xs.size();
        if (count.get() > 0) told.append(name).append(": StrictMath differs for ").append(count.get()).append(" floats, ").append(xs.size() - inputs.size()).append(" recorded\n");
      }
      for (int i = 0; i < 40; i++) {
        float[] c = {r.nextFloat(), r.nextFloat() * 4 - 2, r.nextFloat(), r.nextFloat() * 4 - 2};
        if (i == 0) c = new float[] {0.362F, 0.241F, 0.638F, 0.759F};
        JsonArray a = new JsonArray();
        StringBuilder name = new StringBuilder("bezier");
        for (float f : c) { a.add(f); name.append(' ').append(f); }
        JsonObject o = new JsonObject();
        o.add("cubic_bezier", a);
        EasingType e = named(o);
        List<Float> xs = inputs.subList(0, 4000);
        put(out, name.toString(), xs, e::apply);
        total += xs.size();
      }
      List<Float> all = new ArrayList<>();
      int off = 0;
      for (int i = 0; i < 65536; i++) {
        all.add((float) i);
        // Vanilla sets the quarter turns itself.
        if (i % 16384 != 0 && Mth.sin(i / 10430.378350470453) != (float) StrictMath.sin(i / 10430.378350470453)) off++;
      }
      put(out, "sine_table", all, i -> Mth.sin(i / 10430.378350470453));
      total += 65536;
      told.append("sine_table: StrictMath differs for ").append(off).append(" entries\n");
    }
    told.append("total ").append(total).append('\n');
    System.out.print(told);
  }
}
