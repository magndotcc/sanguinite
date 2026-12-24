import java.io.*; import java.nio.file.*; import java.util.*;
import net.minecraft.nbt.*;
/** Run with vanilla's classes: java NumberCases.java OUT.tsv 20000 SEED
 * What becomes of a float or double that is made into a tag: `f|d \t bits put in \t bits the tag gives back \t payload written \t
 * bits read again from the untouched payload \t as SNBT`, bits and bytes in hex. `putFloat` and `putDouble` of a compound make the tag. */
public class NumberCases {
  static String hex(byte[] b) { return HexFormat.of().formatHex(b); }
  static byte[] payload(Tag t) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); t.write(new DataOutputStream(o)); return o.toByteArray(); }
  static void f(Writer w, int bits) throws IOException {
    CompoundTag c = new CompoundTag(); c.putFloat("v", Float.intBitsToFloat(bits)); Tag t = c.get("v");
    ByteArrayOutputStream raw = new ByteArrayOutputStream(); new DataOutputStream(raw).writeInt(bits);
    FloatTag again = FloatTag.TYPE.load(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())), NbtAccounter.unlimitedHeap());
    w.write(String.format("f\t%08x\t%08x\t%s\t%08x\t%s\n", bits, Float.floatToRawIntBits(c.getFloatOr("v", 7)), hex(payload(t)), Float.floatToRawIntBits(again.floatValue()), t));
  }
  static void d(Writer w, long bits) throws IOException {
    CompoundTag c = new CompoundTag(); c.putDouble("v", Double.longBitsToDouble(bits)); Tag t = c.get("v");
    ByteArrayOutputStream raw = new ByteArrayOutputStream(); new DataOutputStream(raw).writeLong(bits);
    DoubleTag again = DoubleTag.TYPE.load(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())), NbtAccounter.unlimitedHeap());
    w.write(String.format("d\t%016x\t%016x\t%s\t%016x\t%s\n", bits, Double.doubleToRawLongBits(c.getDoubleOr("v", 7)), hex(payload(t)), Double.doubleToRawLongBits(again.doubleValue()), t));
  }
  public static void main(String[] a) throws Exception {
    Random r = new Random(Long.parseLong(a[2])); int n = Integer.parseInt(a[1]);
    try (Writer w = Files.newBufferedWriter(Path.of(a[0]))) {
      for (float v : new float[]{0f, -0f, 1f, -1f, 1.5f, -1.5f, 0.1f, Float.MIN_VALUE, -Float.MIN_VALUE, Float.MIN_NORMAL, -Float.MIN_NORMAL, Float.MAX_VALUE, -Float.MAX_VALUE, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e7f, 1e-3f, 9999999f}) f(w, Float.floatToRawIntBits(v));
      for (int b : new int[]{0x7fc00000, 0x7fc00001, 0xffc00000, 0xffffffff, 0x7fffffff}) f(w, b);
      for (double v : new double[]{0d, -0d, 1d, -1d, 1.5, -1.5, 0.1, Double.MIN_VALUE, -Double.MIN_VALUE, Double.MIN_NORMAL, -Double.MIN_NORMAL, Double.MAX_VALUE, -Double.MAX_VALUE, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1e7, 1e-3, 9999999d}) d(w, Double.doubleToRawLongBits(v));
      for (long b : new long[]{0x7ff8000000000000L, 0x7ff8000000000001L, 0xfff8000000000000L, -1L, Long.MAX_VALUE}) d(w, b);
      for (int i = 0; i < n; i++) { f(w, r.nextInt()); d(w, r.nextLong()); }
    }
  }
}
