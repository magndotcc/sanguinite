// Dumps vanilla's environment attributes and what the weather does to them, as JSON, for gen.mjs.
// usage: java -cp <vanilla's classpath> GenAttributes.java OUT.json
import com.google.gson.*;
import com.mojang.serialization.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.attribute.*;
import org.joml.*;

public class GenAttributes {
  /** Colours as their floats, as the codec's `#rrggbb` could round them; all else by the codec. */
  static JsonElement json(Codec codec, Object v) {
    float[] f = v instanceof Vector4fc c ? new float[] {c.x(), c.y(), c.z(), c.w()}
      : v instanceof Vector3fc c ? new float[] {c.x(), c.y(), c.z()} : null;
    if (f == null) return (JsonElement) codec.encodeStart(JsonOps.INSTANCE, v).getOrThrow();
    JsonArray a = new JsonArray();
    for (float x : f) a.add(x);
    return a;
  }

  static JsonObject entries(EnvironmentAttributeMap map) {
    JsonObject out = new JsonObject();
    for (EnvironmentAttribute at : BuiltInRegistries.ENVIRONMENT_ATTRIBUTE) {
      EnvironmentAttributeMap.Entry e = map.get(at);
      if (e == null) continue;
      JsonObject o = new JsonObject();
      o.add("modifier", (JsonElement) at.type().modifierCodec().encodeStart(JsonOps.INSTANCE, e.modifier()).getOrThrow());
      o.add("argument", json(e.modifier().argumentCodec(at), e.argument()));
      out.add(BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getKey(at).toString(), o);
    }
    return out;
  }

  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    JsonArray list = new JsonArray();
    Field range = EnvironmentAttribute.class.getDeclaredField("valueRange");
    range.setAccessible(true);
    for (EnvironmentAttribute at : BuiltInRegistries.ENVIRONMENT_ATTRIBUTE) {
      JsonObject o = new JsonObject();
      o.addProperty("name", BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getKey(at).toString());
      o.addProperty("type", BuiltInRegistries.ATTRIBUTE_TYPE.getKey(at.type()).toString());
      o.add("default", json(at.type().valueCodec(), at.defaultValue()));
      Object r = range.get(at);
      JsonArray bounds = new JsonArray();
      for (Field f : r.getClass().getDeclaredFields()) {
        if (f.getType() == float.class) { f.setAccessible(true); bounds.add(Float.toString(f.getFloat(r))); }
      }
      o.add("range", bounds);
      o.addProperty("synced", at.isSyncable());
      o.addProperty("positional", at.isPositional());
      list.add(o);
    }
    JsonObject out = new JsonObject();
    out.add("attributes", list);
    for (String name : new String[] {"RAIN", "THUNDER"}) {
      Field f = WeatherAttributes.class.getDeclaredField(name);
      f.setAccessible(true);
      out.add(name.toLowerCase(), entries((EnvironmentAttributeMap) f.get(null)));
    }
    Files.writeString(Path.of(args[0]), new GsonBuilder().setPrettyPrinting().create().toJson(out));
  }
}
