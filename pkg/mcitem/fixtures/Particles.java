// Particles as data packs name them, read by vanilla 26.4.1's `ParticleTypes.CODEC` and written by its `STREAM_CODEC`.
// Run:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt):pkg/mcitem/fixtures" \
//       pkg/mcitem/fixtures/Particles.java ~/.cache/bmc-ref/fixtures/mcitem/particles.tsv
// Lines: the JSON, a tab, and the packet's bytes behind the type's number in hex, `-` for none, `refused` when vanilla refuses it.
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;

public class Particles {
  static final String[] COLORS = {"255", "-1", "16711680", "4294901760", "1.5", "[1.0,0.0,0.0]", "[0.5,0.25,0.999]", "[2.0,-0.5,1.004]",
      "[1.0,0.5,0.25,0.75]", "[1,0]", "[]", "\"#ff0000\"", "\"ff0000\"", "null", "{}"};
  static final String[] FLOATS = {"0", "1", "1.0", "0.1", "0.01", "0.009", "4.0", "4.001", "-0.5", "1e10", "\"1\"", "[1.0]"};
  static final String[] INTS = {"0", "1", "7", "-3", "300", "2.9", "-2.9", "2147483647", "3000000000", "\"4\"", "[4]"};
  static final String[] BLOCKS = {"\"minecraft:stone\"", "\"stone\"", "\"minecraft:oak_stairs\"", "\"minecraft:nothing\"", "\"\"", "3",
      "{\"id\":\"minecraft:stone\"}", "{\"id\":\"oak_stairs\",\"properties\":{\"facing\":\"east\",\"half\":\"top\"}}",
      "{\"id\":\"minecraft:oak_stairs\",\"properties\":{\"facing\":\"up\",\"half\":\"top\"}}",
      "{\"id\":\"minecraft:oak_stairs\",\"properties\":{\"colour\":\"red\",\"half\":\"top\"}}",
      "{\"id\":\"minecraft:snow\",\"properties\":{\"layers\":\"3\"}}", "{\"id\":\"minecraft:snow\",\"properties\":{\"layers\":3}}",
      "{\"id\":\"minecraft:snow\",\"properties\":[]}", "{\"properties\":{}}", "{\"Name\":\"minecraft:stone\"}", "{\"id\":\"minecraft:nothing\"}"};
  static final String[] ITEMS = {"\"minecraft:diamond\"", "\"diamond\"", "\"minecraft:air\"", "\"minecraft:nothing\"", "{\"id\":\"minecraft:diamond\"}",
      "{\"id\":\"minecraft:diamond\",\"count\":5}", "{\"id\":\"minecraft:diamond\",\"count\":0}", "{\"id\":\"minecraft:diamond\",\"count\":100}",
      "{\"id\":\"minecraft:diamond_sword\",\"components\":{\"minecraft:damage\":3,\"minecraft:custom_name\":{\"text\":\"Hi\",\"color\":\"red\"}}}",
      "{\"id\":\"minecraft:stick\",\"components\":{\"minecraft:custom_data\":{\"a\":1,\"b\":300,\"c\":1.5,\"d\":0.1,\"e\":true,\"f\":[1,2],\"g\":5000000000}}}",
      "{\"id\":\"minecraft:stick\",\"components\":{\"!minecraft:rarity\":{}}}", "{\"id\":\"minecraft:stick\",\"components\":{\"minecraft:nothing\":1}}",
      "{\"id\":\"minecraft:stick\",\"components\":{\"minecraft:max_stack_size\":1000}}", "{\"count\":1}", "4"};

  static final List<String> all = new ArrayList<>();

  static void add(String type, String fields) { all.add("{\"type\":\"" + type + "\"" + (fields.isEmpty() ? "" : "," + fields) + "}"); }

  static void each(String type, String key, String[] values, String rest) {
    add(type, rest);
    for (String v : values) { add(type, "\"" + key + "\":" + v + (rest.isEmpty() ? "" : "," + rest)); }
  }

  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    RegistryAccess.Frozen access = Items.access();
    for (var id : BuiltInRegistries.PARTICLE_TYPE.keySet()) { add(id.toString(), ""); add(id.getPath(), "\"color\":1,\"scale\":9,\"power\":2.5"); }
    add("minecraft:nothing", "");
    for (String t : new String[] {"block", "block_marker", "falling_dust", "dust_pillar", "block_crumble"}) { each(t, "block_state", BLOCKS, ""); }
    for (String t : new String[] {"geyser", "geyser_plume"}) { each(t, "water_blocks", INTS, ""); }
    for (String t : new String[] {"geyser_base", "geyser_poof"}) {
      each(t, "water_blocks", INTS, "\"burst_impulse_base\":0.5");
      each(t, "burst_impulse_base", FLOATS, "\"water_blocks\":3");
    }
    each("dragon_breath", "power", FLOATS, "");
    each("dust", "color", COLORS, "\"scale\":1.5");
    each("dust", "scale", FLOATS, "\"color\":[1.0,0.0,0.0]");
    each("dust_color_transition", "from_color", COLORS, "\"to_color\":5,\"scale\":1.0");
    each("dust_color_transition", "to_color", COLORS, "\"from_color\":5,\"scale\":1.0");
    each("dust_color_transition", "scale", FLOATS, "\"from_color\":5,\"to_color\":6");
    for (String t : new String[] {"effect", "instant_effect"}) {
      each(t, "color", COLORS, "");
      each(t, "power", FLOATS, "\"color\":[0.1,0.2,0.3]");
    }
    for (String t : new String[] {"entity_effect", "tinted_leaves", "flash"}) { each(t, "color", COLORS, ""); }
    each("sculk_charge", "roll", FLOATS, "");
    each("shriek", "delay", INTS, "");
    each("item", "item", ITEMS, "");
    String[] places = {"{\"type\":\"minecraft:block\",\"pos\":[1,-2,3]}", "{\"type\":\"block\",\"pos\":[30000000,300,-30000000]}", "{\"type\":\"block\",\"pos\":[1.9,-1.9,3]}",
        "{\"type\":\"block\",\"pos\":[1,2]}", "{\"type\":\"block\",\"pos\":[1,2,3,4]}", "{\"type\":\"block\"}", "{\"pos\":[1,2,3]}",
        "{\"type\":\"entity\",\"source_entity\":[1,2,3,4]}", "[1,2,3]"};
    each("vibration", "destination", places, "\"arrival_in_ticks\":20");
    each("vibration", "arrival_in_ticks", INTS, "\"destination\":" + places[0]);
    each("trail", "target", new String[] {"[1.5,-2.25,3]", "[0.1,0.2,0.3]", "[1,2]", "[1,2,3,4]", "[1,\"2\",3]", "5"}, "\"color\":7,\"duration\":10");
    each("trail", "color", COLORS, "\"target\":[1,2,3],\"duration\":10");
    each("trail", "duration", INTS, "\"target\":[1,2,3],\"color\":7");
    each("current_down", "radius", FLOATS, "");
    each("bubble_column_up", "pop_chance", FLOATS, "");
    var ops = access.createSerializationContext(JsonOps.INSTANCE);
    StringBuilder out = new StringBuilder();
    for (String text : all) {
      JsonElement json = JsonParser.parseString(text);
      String answer = "refused";
      var read = ParticleTypes.CODEC.parse(ops, json).result();
      if (read.isPresent()) {
        ParticleOptions p = read.get();
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        ParticleTypes.STREAM_CODEC.encode(buf, p);
        buf.readVarInt();
        byte[] rest = new byte[buf.readableBytes()];
        buf.readBytes(rest);
        answer = rest.length == 0 ? "-" : HexFormat.of().formatHex(rest);
      }
      out.append(text).append('\t').append(answer).append('\n');
    }
    Files.writeString(Path.of(args[0]), out.toString());
  }
}
