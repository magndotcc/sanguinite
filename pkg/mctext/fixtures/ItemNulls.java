import com.google.gson.*; import com.mojang.serialization.*;
import java.io.*; import java.nio.file.*; import java.util.*; import java.util.regex.*;
import net.minecraft.core.*; import net.minecraft.core.component.*; import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*; import net.minecraft.network.chat.*; import net.minecraft.server.*;
import net.minecraft.server.packs.*; import net.minecraft.server.packs.repository.*; import net.minecraft.server.packs.resources.*;
import net.minecraft.resources.*; import net.minecraft.tags.TagLoader; import net.minecraft.util.GsonHelper;
/** Run: tools/java -Xmx1g -XX:-OmitStackTraceInFastThrow -cp "$(cat /tmp/mc-oracle/classpath.txt)" ItemNulls.java OUT.tsv SAMPLES GOLDENS COUNT SEED   (uses TextFuzz.java beside it)
 * What vanilla makes of nulls inside an item's `components`. SAMPLES is pkg/mcslot/fixtures/Fixtures.java, which has a
 * value of every component; GOLDENS is items.jsonl, whose items give more. Two kinds of lines:
 *   patch \t json|nbt \t input \t kept|none|threw \t kept as NBT \t kept as JSON \t ok|err \t error or exception   (DataComponentPatch.CODEC)
 *   text  \t json|nbt \t input \t kept|none|threw \t kept as it came \t \t ok|err \t error or exception              (ComponentSerialization.CODEC, the patch in it)
 * Every place of every value gets a null in turn, every list one at either end, every map one more member; then pairs of
 * components; then COUNT random ones with one to three nulls. NBT has no null: its lines have the member or element left out. */
public class ItemNulls {
  static BufferedWriter out; static DynamicOps<Tag> nbt; static DynamicOps<JsonElement> json; static final Set<String> seen = new HashSet<>();
  static final int[] n = new int[4]; static RegistryAccess.Frozen access; static Random r;

  static void load() throws Exception {
    PackRepository repo = ServerPacksSource.createVanillaTrustedRepository(); repo.reload(); repo.setSelected(List.of("vanilla"));
    ResourceManager res = new MultiPackResourceManager(PackType.SERVER_DATA, new ArrayList<>(repo.openAllSelected()));
    LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
    List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(res, initial.getLayer(RegistryLayer.STATIC));
    List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
    RegistryAccess.Frozen world = RegistryDataLoader.load(res, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    tags.forEach(Registry.PendingTags::apply);
    access = initial.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(DataComponentInitializers.PendingComponents::apply);
    nbt = access.createSerializationContext(NbtOps.INSTANCE); json = access.createSerializationContext(JsonOps.INSTANCE);
  }
  /** Some classes print as `Class@1a2b3c`, a number that says nothing. */
  static String said(String s) { return TextFuzz.esc(s.replaceAll("(net\\.minecraft\\.[A-Za-z.$]+)@[0-9a-f]{1,8}\\b", "$1@0")); }
  static <T> String back(Codec<T> codec, DynamicOps<?> ops, T v) {
    Object o = codec.encodeStart(ops, v).getOrThrow();
    return TextFuzz.esc(o instanceof JsonElement j ? GsonHelper.toStableString(j) : o.toString());
  }
  static com.google.common.cache.Cache<?, ?> written;
  /** Vanilla keeps what it wrote of a component and gives it again for an equal one, though equal ones may differ (effects
   * without their hidden ones, sets in another order). Forgotten before each line, so that none depends on those before it. */
  static void forget() throws Exception {
    if (written == null) {
      var f = DataComponents.class.getDeclaredField("ENCODER_CACHE"); f.setAccessible(true); Object c = f.get(null);
      var g = c.getClass().getDeclaredField("cache"); g.setAccessible(true); written = (com.google.common.cache.Cache<?, ?>) g.get(c);
    }
    written.invalidateAll();
  }
  static <T, C> void row(String kind, Codec<C> codec, DynamicOps<T> ops, T in) throws Exception {
    String form = in instanceof JsonElement ? "json" : "nbt", key = kind + "\t" + form + "\t" + TextFuzz.esc(in.toString());
    if (!seen.add(key)) return;
    forget();
    String line;
    DataResult<C> res = null;
    try { res = codec.parse(ops, in); line = null; }
    catch (RuntimeException e) { n[2]++; line = "threw\t\t\terr\t" + said(e.toString()); }
    if (res != null) {
      line = "none\t\t";
      if (res.resultOrPartial().isPresent()) {
        C v = res.resultOrPartial().get();
        try { line = "kept\t" + (kind.equals("patch") ? back(codec, nbt, v) + "\t" + back(codec, json, v) : back(codec, ops, v) + "\t"); }
        catch (RuntimeException e) { n[3]++; System.err.println("unwritable: " + key + " " + e); return; }
      }
      line += "\t" + (res.isError() ? "err\t" + said(res.error().orElseThrow().message()) : "ok\t");
    }
    out.write(key + "\t" + line); out.newLine(); n[kind.equals("patch") ? 0 : 1]++;
  }
  static final String[] PLACES = {
    "{\"text\":\"t\",\"hover_event\":{\"action\":\"show_item\",\"id\":\"stone\",\"components\":%%}}",
    "{\"text\":1,\"hover_event\":{\"action\":\"show_item\",\"id\":\"nope\",\"count\":0,\"components\":%%},\"color\":\"nope\"}",
    "{\"translate\":\"k\",\"with\":[\"a\",{\"text\":\"t\",\"hover_event\":{\"action\":\"show_item\",\"id\":\"stone\",\"count\":2,\"components\":%%}}]}",
    "{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"body\":{\"type\":\"item\",\"item\":{\"id\":\"stone\",\"components\":%%}}}}}",
  };
  static int turn;
  static void patch(JsonElement p) throws Exception {
    row("patch", DataComponentPatch.CODEC, json, p);
    row("text", ComponentSerialization.CODEC, json, JsonParser.parseString(PLACES[0].replace("%%", p.toString())));
    row("text", ComponentSerialization.CODEC, json, JsonParser.parseString(PLACES[1 + turn++ % 3].replace("%%", p.toString())));
    JsonElement q = without(p);
    if (q == null || q.toString().contains("\"\":")) return; // SNBT has no empty names.
    Tag t = JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, q);
    row("patch", DataComponentPatch.CODEC, nbt, TextFuzz.parse(t.toString()));
    row("text", ComponentSerialization.CODEC, nbt, TextFuzz.parse(JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, JsonParser.parseString(PLACES[0].replace("%%", q.toString()))).toString()));
  }
  static JsonElement without(JsonElement e) {
    if (e.isJsonNull()) return null;
    if (e instanceof JsonArray a) { JsonArray o = new JsonArray(); for (JsonElement x : a) { JsonElement y = without(x); if (y != null) o.add(y); } return o; }
    if (e instanceof JsonObject m) { JsonObject o = new JsonObject(); for (var x : m.entrySet()) { JsonElement y = without(x.getValue()); if (y != null) o.add(x.getKey(), y); } return o; }
    return e;
  }
  /** `e` with a null at each of its places in turn. */
  static List<JsonElement> spoiled(JsonElement e) {
    List<JsonElement> all = new ArrayList<>(); all.add(JsonNull.INSTANCE);
    if (e instanceof JsonArray a) {
      JsonArray f = new JsonArray(); f.add(JsonNull.INSTANCE); f.addAll(a.deepCopy()); all.add(f);
      JsonArray l = a.deepCopy(); l.add(JsonNull.INSTANCE); all.add(l);
      for (int i = 0; i < Math.min(a.size(), 3); i++) for (JsonElement x : spoiled(a.get(i))) { JsonArray c = a.deepCopy(); c.set(i, x); all.add(c); }
    } else if (e instanceof JsonObject m) {
      JsonObject c = m.deepCopy(); c.add("x", JsonNull.INSTANCE); all.add(c);
      c = m.deepCopy(); c.add("minecraft:stone", JsonNull.INSTANCE); all.add(c);
      for (String k : new ArrayList<>(m.keySet())) for (JsonElement x : spoiled(m.get(k))) { c = m.deepCopy(); c.add(k, x); all.add(c); }
    }
    return all;
  }
  static JsonObject one(String k, JsonElement v) { JsonObject o = new JsonObject(); o.add(k, v); return o; }
  static JsonElement js(String s) { return JsonParser.parseString(s); }
  static JsonObject join(JsonObject a, JsonObject b) { JsonObject c = a.deepCopy(); b.entrySet().forEach(x -> c.add(x.getKey(), x.getValue())); return c; }

  public static void main(String[] a) throws Exception {
    // Java's launcher hides what went wrong behind an exception of its own.
    try { record(a); } catch (Throwable e) { StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); Files.writeString(Path.of(a[0] + ".failed"), w.toString()); System.exit(1); }
    System.exit(0);
  }
  static void record(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); load();
    r = new Random(Long.parseLong(a[4]));
    Map<String, List<JsonElement>> samples = new LinkedHashMap<>();
    Matcher m = Pattern.compile("(?m)^    s\\((\"[^\"]+\"), (\".*\")\\);$").matcher(Files.readString(Path.of(a[1])));
    while (m.find()) samples.computeIfAbsent("minecraft:" + js(m.group(1)).getAsString(), k -> new ArrayList<>()).add(plain(js(m.group(2)).getAsString()));
    for (String l : Files.readAllLines(Path.of(a[2]))) {
      JsonObject in = js(l).getAsJsonObject().getAsJsonObject("input"); String from = in.get("from").getAsString();
      if (!in.has("value") || in.get("value").getAsString().length() > 1500) continue;
      JsonElement v;
      try { v = from.equals("json") ? js(in.get("value").getAsString()) : from.equals("snbt") ? plain(in.get("value").getAsString()) : null; } catch (Exception e) { continue; }
      if (v instanceof JsonObject o && o.get("components") instanceof JsonObject c) for (var x : c.entrySet()) {
        List<JsonElement> s = samples.computeIfAbsent(x.getKey(), k -> new ArrayList<>());
        if (s.size() < 6 && !s.contains(x.getValue()) && x.getValue().toString().length() < 400) s.add(x.getValue());
      }
    }
    try (BufferedWriter w = Files.newBufferedWriter(Path.of(a[0]))) {
      out = w;
      String[] odd = { "null", "{}", "[]", "[null]", "{\"a\":null}", "{\"a\":[null]}", "1", "\"x\"" };
      for (String o : odd) patch(js(o));
      List<String> keys = new ArrayList<>(samples.keySet());
      for (DataComponentType<?> t : BuiltInRegistries.DATA_COMPONENT_TYPE) { String k = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(t).toString(); if (!samples.containsKey(k)) { keys.add(k); System.err.println("no sample: " + k + (t.isTransient() ? " (transient)" : "")); } }
      keys.addAll(List.of("nope", "minecraft:nope", "Bad Key", "", "a:b", "damage", "custom_data"));
      List<JsonObject> bad = new ArrayList<>(), all = new ArrayList<>();
      for (String k : keys) {
        for (String o : odd) { patch(one(k, js(o))); patch(one("!" + k, js(o))); }
        bad.add(one(k, JsonNull.INSTANCE)); bad.add(one("!" + k, JsonNull.INSTANCE));
      }
      int sampleCount = 0;
      for (var x : samples.entrySet()) for (JsonElement v : x.getValue()) { sampleCount++; all.add(one(x.getKey(), v)); for (JsonElement s : spoiled(v)) { patch(one(x.getKey(), s)); if (r.nextInt(4) == 0) bad.add(one(x.getKey(), s)); } }
      // Two in one patch: which is reached first, and what stands beside.
      JsonObject[] beside = { js("{\"minecraft:damage\":3}").getAsJsonObject(), js("{\"minecraft:damage\":\"x\"}").getAsJsonObject(), js("{\"minecraft:nope\":1}").getAsJsonObject(), js("{\"minecraft:custom_data\":{\"a\":null}}").getAsJsonObject(), js("{\"minecraft:custom_name\":{\"nbt\":\"a[\",\"storage\":\"a:b\"}}").getAsJsonObject() };
      for (JsonObject b : bad) { JsonObject c = beside[r.nextInt(beside.length)]; patch(join(b, c)); patch(join(c, b)); }
      int fixed = n[0] + n[1];
      for (int i = 0; i < Integer.parseInt(a[3]); i++) {
        JsonObject p = new JsonObject();
        for (int c = 1 + r.nextInt(3); c > 0; c--) p = join(p, all.get(r.nextInt(all.size())));
        JsonElement e = p;
        for (int c = 1 + r.nextInt(3); c > 0; c--) { List<JsonElement> s = spoiled(e); e = s.get(1 + r.nextInt(s.size() - 1)); }
        // Sometimes in an item in an item, or in a text in an item.
        if (r.nextInt(5) == 0) e = js("{\"minecraft:container\":[{\"slot\":0,\"item\":{\"id\":\"stone\",\"components\":" + e + "}}]}");
        else if (r.nextInt(5) == 0) e = one("minecraft:custom_name", js(PLACES[0].replace("%%", e.toString())));
        patch(e);
      }
      Files.writeString(Path.of(a[0] + ".counts"), "samples " + sampleCount + " fixed " + fixed + " patch " + n[0] + " text " + n[1] + " thrown " + n[2] + " unwritable " + n[3] + "\n");
    }
  }
  static JsonElement plain(String snbt) throws Exception { return NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, TextFuzz.parse(snbt)); }
}
