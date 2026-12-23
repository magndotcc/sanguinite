import com.google.gson.*;
import java.io.BufferedWriter; import java.nio.file.*; import java.util.*;
import net.minecraft.core.HolderLookup; import net.minecraft.nbt.*;
import net.minecraft.network.chat.*; import net.minecraft.util.GsonHelper;
import com.mojang.serialization.*;
/** Run: tools/java -Xmx1g -XX:-OmitStackTraceInFastThrow -cp "$(cat /tmp/mc-oracle/classpath.txt)" Throws.java OUT.tsv COUNT SEED   (uses TextFuzz.java and KeptParts.java beside it)
 * Texts at which vanilla's component codec throws a Java exception instead of giving an error, among others much like
 * them at which it doesn't. Lines as KeptParts writes them, but what threw is `nbt|json \t input \t threw \t \t err \t exception`.
 * First every such mistake in every place a component can stand, alone and with a second one before or behind it;
 * then COUNT random texts with nulls and cut paths put in. Without the -XX option Java leaves the message out of an
 * exception it has thrown often. */
public class Throws {
  static final String[] PATHS = { "a[", "[", "a.b[", "a[0][", "\"q r\"[", "a{b:1}[", "é𝄞[", "a[ ", "a [", "a[[", "a[]", "a[{", "a[{}", "a[1", "a.", "{}[", "a[\"" };
  static final String[] NULLS = { "{\"a\":null}", "[null]", "{\"text\":null}", "[\"a\",null]", "{\"text\":\"a\",\"x\":null}", "{\"a\":{\"b\":[1,null]}}", "null", "{}", "[]", "[[]]", "{\"text\":\"a\"}", "[[null]]", "{\"text\":\"a\",\"extra\":[null]}" };
  static final List<String> bad = new ArrayList<>();
  static BufferedWriter out; static DynamicOps<Tag> nbt; static DynamicOps<JsonElement> json; static int thrown, total;
  static final Set<String> seen = new HashSet<>();

  static <T> void row(DynamicOps<T> ops, T in) throws Exception {
    String said;
    try {
      DataResult<Component> res = ComponentSerialization.CODEC.parse(ops, in);
      said = "none\t";
      if (res.resultOrPartial().isPresent()) {
        T back = ComponentSerialization.CODEC.encodeStart(ops, res.resultOrPartial().get()).getOrThrow();
        said = "kept\t" + TextFuzz.esc(back instanceof JsonElement j ? GsonHelper.toStableString(j) : back.toString());
      }
      said += "\t" + (res.isError() ? "err\t" + TextFuzz.esc(res.error().orElseThrow().message()) : "ok\t");
    } catch (RuntimeException e) { said = "threw\t\terr\t" + TextFuzz.esc(e.toString()); }
    String line = (in instanceof JsonElement ? "json\t" : "nbt\t") + TextFuzz.esc(in.toString()) + "\t" + said;
    if (!seen.add(line)) return;
    total++; if (said.startsWith("threw")) thrown++;
    out.write(line); out.newLine();
  }
  static void both(String s) throws Exception {
    JsonElement e = JsonParser.parseString(s);
    row(json, e);
    if (!s.contains("null")) row(nbt, TextFuzz.parse(JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, e).toString()));
  }
  /** Puts a null or a cut path somewhere into `e`. */
  static JsonElement spoil(JsonElement e, int depth) {
    Random r = TextFuzz.r;
    if (e.isJsonObject() && e.getAsJsonObject().size() > 0 && (depth == 0 || r.nextInt(4) > 0)) {
      List<String> keys = new ArrayList<>(e.getAsJsonObject().keySet()); String k = keys.get(r.nextInt(keys.size()));
      if (r.nextInt(6) == 0) k = new String[] { "with", "nbt", "separator", "payload", "extra", "fallback" }[r.nextInt(6)];
      JsonElement old = e.getAsJsonObject().get(k);
      e.getAsJsonObject().add(k, k.equals("nbt") ? new JsonPrimitive(PATHS[r.nextInt(PATHS.length)]) : spoil(old == null ? new JsonArray() : old, depth + 1)); return e;
    }
    if (e.isJsonArray() && (depth == 0 || r.nextInt(3) > 0)) {
      JsonArray a = e.getAsJsonArray();
      if (a.isEmpty() || r.nextInt(3) == 0) a.add(JsonParser.parseString(r.nextBoolean() ? NULLS[r.nextInt(NULLS.length)] : bad.get(r.nextInt(bad.size()))));
      else { int i = r.nextInt(a.size()); a.set(i, spoil(a.get(i), depth + 1)); }
      return e;
    }
    return JsonParser.parseString(r.nextBoolean() ? NULLS[r.nextInt(NULLS.length)] : bad.get(r.nextInt(bad.size())));
  }
  static String q(String s) { return new JsonPrimitive(s).toString(); }

  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
    HolderLookup.Provider reg = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
    nbt = reg.createSerializationContext(NbtOps.INSTANCE); json = reg.createSerializationContext(JsonOps.INSTANCE);
    TextFuzz.r = new Random(Long.parseLong(a[2]));
    String path = "{\"nbt\":\"a[\",\"storage\":\"a:b\"}", nul = "{\"translate\":\"k\",\"with\":[{\"a\":null}]}";
    for (String p : PATHS) bad.add("{\"nbt\":" + q(p) + ",\"storage\":\"a:b\"}");
    for (String n : NULLS) {
      bad.add("{\"translate\":\"k\",\"with\":[" + n + "]}"); bad.add("{\"translate\":\"k\",\"with\":[\"x\"," + n + ",{}]}");
      bad.add("{\"text\":\"t\",\"click_event\":{\"action\":\"custom\",\"id\":\"a:b\",\"payload\":" + n + "}}");
      bad.add("{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"action\":{\"label\":\"l\",\"action\":{\"type\":\"dynamic/custom\",\"id\":\"a:b\",\"additions\":" + n + "}}}}}");
      for (String k : new String[] { "color", "shadow_color", "bold", "insertion", "font", "click_event", "hover_event", "extra", "with", "type", "text" }) bad.add("{\"keybind\":\"k\",\"" + k + "\":" + n + "}");
      bad.add("{\"object\":\"player\",\"player\":" + n + "}"); bad.add("{\"object\":\"player\",\"player\":{\"name\":\"B\",\"properties\":" + n + "}}");
    }
    String[] more = {
      "{\"type\":\"nbt\",\"nbt\":\"a[\"}", "{\"type\":\"nbt\",\"nbt\":\"a[\",\"source\":\"nope\"}", "{\"type\":\"text\",\"text\":\"t\",\"nbt\":\"a[\"}", "{\"text\":\"t\",\"nbt\":\"a[\",\"with\":[{\"a\":null}]}",
      "{\"text\":1,\"nbt\":\"a[\"}", "{\"text\":1,\"with\":[{\"a\":null}]}", "{\"nbt\":\"a[\",\"with\":[{\"a\":null}]}", "{\"type\":\"nbt\",\"nbt\":\"a[\",\"with\":[{\"a\":null}]}",
      "{\"translate\":\"k\",\"with\":[" + path + "]}", "{\"translate\":\"k\",\"with\":[" + path + ",{\"a\":null}]}", "{\"translate\":\"k\",\"with\":[{\"a\":null}," + path + "]}", "{\"translate\":1,\"with\":[{\"a\":null}]}", "{\"type\":\"translatable\",\"with\":[{\"a\":null}]}",
      "{\"nbt\":\"a\",\"storage\":\"a:b\",\"separator\":" + path + "}", "{\"nbt\":\"a\",\"storage\":\"a:b\",\"separator\":" + nul + "}", "{\"nbt\":\"a[\",\"storage\":\"a:b\",\"separator\":" + nul + "}", "{\"nbt\":\"a.\",\"separator\":" + nul + "}",
      "{\"selector\":\"@s\",\"separator\":" + path + "}", "{\"selector\":1,\"separator\":" + path + "}", "{\"keybind\":\"k\",\"separator\":" + path + "}", "{\"color\":\"red\",\"separator\":" + path + "}", "{\"color\":\"red\",\"fallback\":" + path + "}", "{\"object\":\"nope\",\"fallback\":" + path + "}", "{\"sprite\":\"a:b\",\"fallback\":" + path + "}",
      "{\"color\":\"red\",\"with\":[{\"a\":null}]}", "{\"keybind\":\"k\",\"with\":[{\"a\":null}]}", "{\"score\":1,\"with\":[{\"a\":null}]}", "{\"type\":\"nope\",\"with\":[{\"a\":null}],\"nbt\":\"a[\"}",
      "{\"text\":\"t\",\"extra\":[" + path + "],\"hover_event\":{\"action\":\"show_text\",\"value\":" + nul + "}}", "{\"text\":\"t\",\"extra\":[" + nul + "],\"hover_event\":{\"action\":\"show_text\",\"value\":" + path + "}}",
      "{\"translate\":\"k\",\"with\":[{\"a\":null}],\"extra\":[" + path + "]}", "{\"nbt\":\"a[\",\"storage\":\"a:b\",\"extra\":[" + nul + "]}",
      "{\"text\":\"t\",\"click_event\":{\"action\":\"custom\",\"id\":\"a:b\",\"payload\":[null]},\"hover_event\":{\"action\":\"show_text\",\"value\":" + path + "}}", "{\"text\":\"t\",\"click_event\":{\"action\":\"custom\",\"id\":\"Bad Id\",\"payload\":[null]}}", "{\"text\":\"t\",\"click_event\":{\"action\":\"custom\",\"payload\":[null]}}",
      "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"confirmation\",\"title\":" + path + ",\"yes\":{\"label\":" + nul + "},\"no\":{\"label\":\"n\"}}}}",
      "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"dialog_list\",\"title\":\"t\",\"dialogs\":[{\"type\":\"notice\",\"title\":" + path + "}]}}}", "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"dialog_list\",\"title\":\"t\",\"dialogs\":{\"type\":\"notice\",\"title\":" + path + "}}}}",
      "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"body\":{\"type\":\"plain_message\",\"contents\":" + path + "}}}}", "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"body\":[" + path + ",{\"type\":\"plain_message\",\"contents\":" + path + "}]}}}",
      "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"body\":{\"type\":\"item\",\"item\":\"stone\",\"description\":" + path + "}}}}", "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"body\":{\"type\":\"item\",\"item\":\"stone\",\"description\":{\"contents\":" + path + "}}}}}",
      "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"inputs\":[{\"type\":\"single_option\",\"key\":\"k\",\"label\":\"l\",\"options\":[{\"id\":\"a\",\"display\":" + path + "}]}]}}}",
      "{\"text\":\"t\",\"hover_event\":{\"action\":\"show_entity\",\"id\":\"nope\",\"uuid\":\"x\",\"name\":" + path + "}}",
    };
    bad.addAll(List.of(more));
    try (BufferedWriter w = Files.newBufferedWriter(Path.of(a[0]))) {
      out = w;
      for (String b : bad) both(b);
      String[] places = Arrays.stream(KeptParts.PLACES).map(p -> p.replace("@s", "\0")).toArray(String[]::new);
      for (String p : places) for (String b : new String[] { path, nul, "{\"keybind\":\"k\",\"with\":[[null]]}", "{\"text\":\"t\",\"click_event\":{\"action\":\"custom\",\"id\":\"a:b\",\"payload\":[null]}}" }) {
        JsonElement whole = NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, TextFuzz.parse(p.replace("@", "\"%%\"").replace("\0", "@s")));
        both(whole.toString().replace("\"%%\"", b));
        // Another one before and behind it: which is reached first?
        String other = b == path ? nul : path;
        both("[" + other + "," + whole.toString().replace("\"%%\"", b) + "]"); both("[" + whole.toString().replace("\"%%\"", b) + "," + other + "]");
        if (whole.isJsonObject()) for (String k : new String[] { "extra", "hover_event" }) {
          JsonObject o = whole.deepCopy().getAsJsonObject();
          if (!o.has(k)) { o.add(k, JsonParser.parseString(k == "extra" ? "[" + other + "]" : "{\"action\":\"show_text\",\"value\":" + other + "}")); both(o.toString().replace("\"%%\"", b)); }
        }
      }
      int fixed = total, seeds = TextFuzz.SEEDS.length + 2 * TextFuzz.DIALOGS.length;
      for (int i = 0; i < Integer.parseInt(a[1]); i++) {
        Tag t = TextFuzz.seed(TextFuzz.r.nextInt(seeds));
        if (TextFuzz.r.nextInt(3) == 0) t = TextFuzz.mutate(t);
        if (TextFuzz.others(t)) continue;
        JsonElement e = NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, TextFuzz.parse(t.toString()));
        for (int m = 1 + TextFuzz.r.nextInt(3); m > 0; m--) e = spoil(e, 0);
        both(e.toString());
      }
      Files.writeString(Path.of(a[0] + ".counts"), "fixed " + fixed + " total " + total + " thrown " + thrown + "\n");
    }
  }
}
