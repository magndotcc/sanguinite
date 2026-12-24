// What vanilla 26.4.1 makes of numbers written in a command, and what its `ArithmeticException` says where it throws.
//
// Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" Written.java OUT_DIR. Writes written.tsv: `int` or `float`, the provider in SNBT, and `ok` with the number's
// bits as a double, or `no` with the message.
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.storage.loot.providers.number.floats.*;
import net.minecraft.world.level.storage.loot.providers.number.ints.*;

public class Written {
  public static void main(String[] a) {
    try { record(a); } catch (Throwable e) {
      try { Files.writeString(Path.of(a[0], "written.log"), "FAILED " + e + "\n" + Arrays.toString(e.getStackTrace()).replace(", ", "\n")); } catch (Exception x) { }
      Runtime.getRuntime().halt(1);
    }
    Runtime.getRuntime().halt(0);
  }

  static void record(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    var ops = VanillaRegistries.createReloadableLookup(VanillaRegistries.createWorldLookup()).createSerializationContext(NbtOps.INSTANCE);
    int[] ints = {0, 1, -1, 2, -2, 3, 7, -7, 31, 32, 46341, 65536, 2147483647, -2147483648};
    String[] floats = {"0.0f", "-0.0f", "1.5f", "-2.5f", "3.0f", "-7.25f", "2147483600.0f", "2.5e9f", "-2147483648.0f", "-3.0e9f", "1.0e30f", "-1.0e30f", "3.4e38f", "9.223372E18f"};
    List<String> whole = new ArrayList<>(), real = new ArrayList<>();
    for (String op : List.of("sub", "div", "mod", "floor_div", "floor_mod", "pow"))
      for (int x : ints) for (int y : ints) whole.add("{type:\"" + op + "\",left:" + x + ",right:" + y + "}");
    for (String op : List.of("abs", "negate")) for (int x : ints) whole.add("{type:\"" + op + "\",input:" + x + "}");
    for (String op : List.of("sum", "add", "mul", "avg", "min", "max"))
      for (int x : ints) for (int y : ints) { whole.add("{type:\"" + op + "\",inputs:[" + x + "," + y + "]}"); whole.add("{type:\"" + op + "\",inputs:[" + x + "," + y + "," + x + "]}"); }
    for (String op : List.of("sum", "add", "mul", "avg", "min", "max")) whole.add("{type:\"" + op + "\",inputs:[]}");
    for (String x : floats) whole.add("{type:\"from_float\",input:" + x + "}");
    for (String x : floats) for (String y : floats) whole.add("{type:\"from_float\",input:{type:\"div\",left:" + x + ",right:" + y + "}}");
    for (String p : List.of("{type:\"div\",left:0.0f,right:0.0f}", "{type:\"div\",left:1.0f,right:0.0f}")) whole.add("{type:\"binomial\",n:3,p:" + p + "}");
    for (String op : List.of("sub", "div", "mod", "pow")) for (String x : floats) for (String y : floats) real.add("{type:\"" + op + "\",left:" + x + ",right:" + y + "}");
    for (String op : List.of("abs", "negate", "ceil", "floor", "round", "truncate", "sqrt")) for (String x : floats) real.add("{type:\"" + op + "\",input:" + x + "}");
    for (int x : ints) for (int y : ints) real.add("{type:\"from_int\",input:{type:\"div\",left:" + x + ",right:" + y + "}}");
    var parser = TagParser.create(NbtOps.INSTANCE);
    int refused = 0;
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "written.tsv")))) {
      for (int k = 0; k < 2; k++)
        for (String text : k == 0 ? whole : real) {
          Tag tag = parser.parseFully(text);
          String got;
          try {
            double v;
            if (k == 0) {
              var r = ContextIntProviders.CODEC.parse(ops, tag);
              if (r.isError()) { refused++; continue; }
              v = r.getOrThrow().value().getIntUnsafe(null);
            } else {
              var r = ContextFloatProviders.CODEC.parse(ops, tag);
              if (r.isError()) { refused++; continue; }
              v = r.getOrThrow().value().getFloatUnsafe(null);
            }
            got = "ok\t" + Long.toHexString(Double.doubleToLongBits(v));
          } catch (ArithmeticException e) { got = "no\t" + e.getMessage(); }
          out.println((k == 0 ? "int" : "float") + "\t" + text + "\t" + got);
        }
    }
    Files.writeString(Path.of(a[0], "written.log"), "asked " + (whole.size() + real.size()) + ", refused by the codec " + refused + "\n");
  }
}
