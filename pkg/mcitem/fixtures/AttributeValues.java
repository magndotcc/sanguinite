// Which written values of an environment attribute vanilla 26.4.1 takes for the same (`EnvironmentAttributeCheck`).
//
// Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" AttributeValues.java OUT_DIR. Writes attribute_values.tsv:
// the attribute, the value the world has as SNBT (colours as their floats, everything else as its codec writes it), a value
// as a pack writes it in JSON, and 1 when they are equal, 0 when not, x when it cannot be read; then the same value
// in SNBT, as a command takes it, and what vanilla says to that: there a number may stand for true or false.
import com.google.gson.JsonParser;
import com.mojang.serialization.*;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.attribute.*;
import org.joml.Vector3fc;
import org.joml.Vector4fc;

public class AttributeValues {
  public static void main(String[] a) {
    try { record(a); } catch (Throwable e) {
      try { Files.writeString(Path.of(a[0], "attribute_values.log"), "FAILED " + e + "\n" + Arrays.toString(e.getStackTrace()).replace(", ", "\n")); } catch (Exception x) { }
      Runtime.getRuntime().halt(1);
    }
    Runtime.getRuntime().halt(0);
  }

  static void record(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "attribute_values.tsv")))) {
      pairs(out, "visual/sky_color", EnvironmentAttributes.SKY_COLOR, "\"#78a7ff\"", "\"#78A7FF\"", "7907327", "[0.47058824,0.654902,1]", "[0.47058823529411764,0.6549019607843137,1.0]",
        "[0.47,0.65,1.0]", "-8869889", "4302874623", "7907327.9", "\"#000000\"", "0", "[0,0,0]", "[0,-0.0,0]", "\"#ffffff\"", "-1", "16777215", "[1,1,1]", "[2,1,1]", "\"#fff\"", "\"red\"", "[1,1]", "[1,1,1,1]", "true", "\"#ff78a7ff\"");
      pairs(out, "visual/cloud_color", EnvironmentAttributes.CLOUD_COLOR, "\"#ccffffff\"", "\"#CCFFFFFF\"", "-855638017", "3439329279", "[1,1,1,0.8]", "[0.8,1,1,1]", "\"#ffffff\"", "\"#00ffffff\"", "16777215",
        "[1,1,1,0]", "\"#00000000\"", "0", "[0,0,0,0]", "\"#80402010\"", "-2143281136", "[0.2509804,0.1254902,0.0627451,0.5019608]", "[1,1,1]");
      pairs(out, "gameplay/bed_rule", EnvironmentAttributes.BED_RULE, "{\"can_sleep\":\"always\",\"can_set_spawn\":\"always\"}", "{\"can_sleep\":\"always\",\"can_set_spawn\":\"always\",\"destroy_on_use\":false,\"destroy_on_leave\":false}",
        "{\"can_set_spawn\":\"always\",\"can_sleep\":\"always\",\"unknown\":3}", "{\"can_sleep\":\"always\",\"can_set_spawn\":\"always\",\"destroy_on_use\":true}", "{\"can_sleep\":\"always\",\"can_set_spawn\":\"always\",\"destroy_on_use\":false,\"destroy_on_leave\":true}",
        "{\"can_sleep\":\"when_dark\",\"can_set_spawn\":\"always\",\"error_message\":{\"translate\":\"block.minecraft.bed.no_sleep\"}}", "{\"can_sleep\":\"when_dark\",\"can_set_spawn\":\"always\",\"error_message\":{\"type\":\"translatable\",\"translate\":\"block.minecraft.bed.no_sleep\"},\"destroy_on_use\":false}",
        "{\"can_sleep\":\"when_dark\",\"can_set_spawn\":\"always\",\"error_message\":\"no\"}", "{\"can_sleep\":\"when_dark\",\"can_set_spawn\":\"always\",\"error_message\":{\"text\":\"no\"}}", "{\"can_sleep\":\"when_dark\",\"can_set_spawn\":\"always\",\"error_message\":[\"no\"]}",
        "{\"can_sleep\":\"when_dark\",\"can_set_spawn\":\"always\"}", "{\"can_sleep\":\"never\",\"can_set_spawn\":\"never\",\"destroy_on_use\":true}", "{\"can_sleep\":\"never\"}", "{\"can_sleep\":\"Never\",\"can_set_spawn\":\"never\"}", "\"never\"");
      pairs(out, "gameplay/villager_activity", EnvironmentAttributes.VILLAGER_ACTIVITY, "\"minecraft:work\"", "\"work\"", "\"rest\"", "\"minecraft:rest\"", "\"nothing\"", "\":work\"", "3");
      pairs(out, "visual/moon_phase", EnvironmentAttributes.MOON_PHASE, "\"full_moon\"", "\"new_moon\"", "\"minecraft:full_moon\"", "0");
      pairs(out, "gameplay/eyeblossom_open", EnvironmentAttributes.EYEBLOSSOM_OPEN, "true", "false", "\"true\"", "\"false\"", "\"default\"", "1", "0");
      pairs(out, "gameplay/monsters_burn", EnvironmentAttributes.MONSTERS_BURN, "true", "false", "1", "0", "2", "0.5", "\"true\"");
      pairs(out, "visual/fog_start_distance", EnvironmentAttributes.FOG_START_DISTANCE, "0.1", "0.10000000149011612", "0", "0.0", "-0.0", "1", "1.0", "16777217", "16777216", "1e40", "\"1\"");
    }
    Files.writeString(Path.of(a[0], "attribute_values.log"), "ok");
  }

  static <T> void pairs(PrintWriter out, String name, EnvironmentAttribute<T> of, String... written) {
    List<Optional<T>> read = new ArrayList<>(), typed = new ArrayList<>();
    List<Tag> tags = new ArrayList<>();
    for (String w : written) {
      var json = JsonParser.parseString(w);
      read.add(of.valueCodec().parse(JsonOps.INSTANCE, json).result());
      tags.add(JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, json));
      typed.add(of.valueCodec().parse(NbtOps.INSTANCE, tags.getLast()).result());
    }
    Set<String> had = new HashSet<>();
    for (Optional<T> have : read) {
      if (have.isEmpty()) continue;
      Tag tag;
      if (have.get() instanceof Vector3fc v) tag = floats(v.x(), v.y(), v.z());
      else if (have.get() instanceof Vector4fc v) tag = floats(v.x(), v.y(), v.z(), v.w());
      else tag = of.valueCodec().encodeStart(NbtOps.INSTANCE, have.get()).getOrThrow();
      if (!had.add(tag.toString())) continue;
      for (int i = 0; i < written.length; i++)
        out.println(name + "\t" + tag + "\t" + written[i] + "\t" + says(read.get(i), have.get()) + "\t" + tags.get(i) + "\t" + says(typed.get(i), have.get()));
    }
  }

  static String says(Optional<?> read, Object have) { return read.isEmpty() ? "x" : read.get().equals(have) ? "1" : "0"; }

  static Tag floats(float... v) {
    ListTag l = new ListTag();
    for (float x : v) l.add(FloatTag.valueOf(x));
    return l;
  }
}
