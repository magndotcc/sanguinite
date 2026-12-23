import com.google.gson.*;
import com.mojang.serialization.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.LenientJsonParser;
import net.minecraft.util.datafix.*;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;

/** Has vanilla 26.4.1's data fixers upgrade the cases of a file of JSON lines, `{id, input}`, and writes each with
 * its `output`, in the form of the recorded `datafix` answers. It calls the fixers only, never the server:
 * `java -cp ... Answers.java CASES OUT`. */
class Answers {
  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    List<String> lines = Files.readAllLines(Path.of(args[0]));
    String[] out = new String[lines.size()];
    java.util.stream.IntStream.range(0, out.length).parallel().forEach(i -> {
      JsonObject row = JsonParser.parseString(lines.get(i)).getAsJsonObject();
      row.add("output", answer(row.getAsJsonObject("input"), row.get("id").getAsString()));
      out[i] = row.toString();
    });
    Files.write(Path.of(args[1]), List.of(out));
    System.exit(0);
  }

  static JsonObject answer(JsonObject input, String id) {
    int to = SharedConstants.getCurrentVersion().dataVersion().version();
    DataFixTypes type = DataFixTypes.valueOf(input.get("type").getAsString().toUpperCase(Locale.ROOT));
    JsonObject output = new JsonObject();
    CompoundTag tag = null;
    Dynamic<JsonElement> json = null;
    int from;
    try {
      if (input.has("json")) {
        JsonElement read = LenientJsonParser.parse(input.get("json").getAsString());
        json = new Dynamic<>(JsonOps.INSTANCE, read);
        from = NbtUtils.getDataVersion(json, 1343);
        if (type == DataFixTypes.ADVANCEMENTS) json = new Dynamic<>(JsonOps.INSTANCE, JsonOps.INSTANCE.remove(read, "DataVersion"));
      } else {
        tag = TagParser.parseCompoundFully(input.get("snbt").getAsString());
        from = NbtUtils.getDataVersion(tag, switch (type) {
          case STRUCTURE -> 500;
          case POI_CHUNK -> 1945;
          case CHUNK, ENTITY_CHUNK, PLAYER, LEVEL -> -1;
          default -> 1343;
        });
      }
    } catch (Exception e) {
      throw new IllegalStateException("the case " + id + " doesn't read: " + e);
    }
    try {
      if (json != null) {
        output.addProperty("json", sorted(type.update(DataFixers.getDataFixer(), json, from, to).getValue()).toString());
        return output;
      }
      boolean region = type == DataFixTypes.CHUNK || type == DataFixTypes.ENTITY_CHUNK || type == DataFixTypes.POI_CHUNK;
      if (!region) {
        tag = type.update(DataFixers.getDataFixer(), tag, from, to);
      } else if (from < to) {
        if (type == DataFixTypes.CHUNK) {
          CompoundTag context = new CompoundTag();
          context.putString("dimension", input.has("dimension") ? input.get("dimension").getAsString() : "minecraft:overworld");
          if (input.has("generator")) context.putString("generator", input.get("generator").getAsString());
          SimpleRegionStorage.injectDatafixingContext(tag, context);
        }
        tag = type.update(DataFixers.getDataFixer(), tag, from, to);
        tag.remove("__context");
        NbtUtils.addDataVersion(tag, to);
      }
      output.addProperty("snbt", tag.toString());
    } catch (RuntimeException e) {
      output.addProperty("loads", false);
      output.addProperty("threw", e.toString().lines().findFirst().orElse(""));
    }
    return output;
  }

  static JsonElement sorted(JsonElement element) {
    if (element instanceof JsonObject object) {
      JsonObject out = new JsonObject();
      new TreeMap<>(object.asMap()).forEach((key, value) -> out.add(key, sorted(value)));
      return out;
    }
    if (element instanceof JsonArray array) {
      JsonArray out = new JsonArray();
      array.forEach(value -> out.add(sorted(value)));
      return out;
    }
    return element;
  }
}
