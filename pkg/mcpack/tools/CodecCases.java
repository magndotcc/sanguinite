import com.google.gson.*;
import com.mojang.serialization.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.StrictJsonParser;

// Records what vanilla's codecs make of entries of the registries clients are sent.
//
//   node codec_keys.mjs ~/.cache/bmc-ref/mc-src > KEYS
//   tools/java -Xmx1g -XX:-OmitStackTraceInFastThrow -cp "$(cat /tmp/mc-oracle/classpath.txt)" CodecCases.java KEYS OUT SECONDS SEED [GROUP SEEDS [REGISTRIES]]
//
// Without the -XX flag Java leaves the message out of an exception it has thrown often.
// GROUP is "synced" (those clients are sent), "reloadable" (loot tables, recipes and the like, read after
// the world's registries) or "world" (those of the world that clients aren't sent). SEEDS is seeds.jsonl
// beside this file: valid entries of kinds that vanilla's files don't use. REGISTRIES are the only ones to
// try, with commas between them.
//
// codec_tests.blood reads ~/.cache/bmc-ref/fixtures/mcpack/codecs.jsonl: lines picked from four such runs.
//
// It starts from vanilla's own files, changes them at random, and keeps what gives an answer of a
// new kind to change further. An error that names a missing field gets that field. A line of KEYS holds
// the names of the fields of one of vanilla's classes, to try beside each other. A line of OUT is {"r": registry, "j": the file's text} and one of
// "o": the entry as clients get it (hex of NbtIo.writeAnyTag), "e": the exception that stops it, or
// "s": the exception that stops sending it.
public class CodecCases {
    record Seed(int registry, JsonElement json) {}

    static final class Getter<T> implements HolderGetter<T> {
        final HolderLookup.RegistryLookup<T> known;
        final Map<ResourceKey<T>, Holder.Reference<T>> made = new HashMap<>();
        Getter(HolderLookup.RegistryLookup<T> known) { this.known = known; }
        // While the packs load, every name of a registry that is being loaded gives a holder.
        public Optional<Holder.Reference<T>> get(ResourceKey<T> id) {
            Optional<Holder.Reference<T>> there = known.get(id);
            return there.isPresent() ? there : Optional.of(made.computeIfAbsent(id, k -> Holder.Reference.createStandAlone(known, k)));
        }
        public Optional<HolderSet.Named<T>> get(TagKey<T> id) {
            Optional<HolderSet.Named<T>> there = known.get(id);
            return there.isPresent() ? there : Optional.of(HolderSet.emptyNamed(known, id));
        }
        public boolean canSerialize(HolderOwner<T> owner) { return known.canSerialize(owner); }
    }

    static Random random;
    static final Map<String, List<JsonElement>> VALUES = new HashMap<>();
    static final Map<String, Set<String>> SEEN = new HashMap<>();
    static final Map<String, List<String>> SIBLINGS = new HashMap<>();
    static Set<String> usual;
    static List<String> keys;
    static List<String> usedKeys;
    static final List<Set<String>> GROUPS = new ArrayList<>();

    static void gather(JsonElement e) {
        if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) gather(x);
        if (!e.isJsonObject()) return;
        for (var m : e.getAsJsonObject().entrySet()) {
            String text = m.getValue().toString();
            Set<String> seen = SEEN.computeIfAbsent(m.getKey(), k -> new HashSet<>());
            if (text.length() < 1500 && seen.size() < 300 && seen.add(text)) VALUES.computeIfAbsent(m.getKey(), k -> new ArrayList<>()).add(m.getValue());
            gather(m.getValue());
        }
    }

    static <T> T pick(List<T> of) { return of.get(random.nextInt(of.size())); }

    static JsonElement any(int depth) {
        switch (random.nextInt(depth > 2 ? 9 : 12)) {
            case 0: return new JsonPrimitive(random.nextInt(5) - 1);
            case 1: return new JsonPrimitive(new double[] {0.5, 1.0, -0.25, 1.5, 1e10, -1e300, 3.4e38, 1e-46, 0.1, 100.0, 1024.0, 256.5}[random.nextInt(12)]);
            case 2: return new JsonPrimitive(new long[] {255, 256, 65536, 2147483647L, 2147483648L, -2147483649L, 4294967295L, 9223372036854775807L, 16777217L}[random.nextInt(9)]);
            case 3: return new JsonPrimitive(random.nextBoolean());
            case 4: return new JsonPrimitive(new String[] {"", "minecraft:stone", "#minecraft:logs", "nothing", "Bad Name", "#Bad", "a:b", "#a:b", "this", "attacker", "any", "0", "1.5", "#ff0000", "#80ff0000", "red", "\u00e9\ud83d\ude00", "minecraft:"}[random.nextInt(18)]);
            case 5: return JsonNull.INSTANCE;
            case 6: return new JsonObject();
            case 7: return new JsonArray();
            case 8: return pick(VALUES.get(pick(usedKeys))).deepCopy();
            case 9: { JsonArray a = new JsonArray(); for (int i = random.nextInt(4); i >= 0; i--) a.add(any(depth + 1)); return a; }
            case 10: { JsonObject o = new JsonObject(); for (int i = random.nextInt(3); i >= 0; i--) o.add(pick(keys), any(depth + 1)); return o; }
            default: { JsonObject o = new JsonObject(); o.add("min", any(3)); o.add("max", any(3)); return o; }
        }
    }

    static JsonElement forKey(String key) {
        List<JsonElement> there = VALUES.get(key);
        return there != null && random.nextInt(5) > 0 ? pick(there).deepCopy() : any(0);
    }

    // Another name of the registry that `text` is of.
    static JsonElement sibling(String text) {
        String bare = text.startsWith("!") || text.startsWith("#") ? text.substring(1) : text;
        List<String> of = SIBLINGS.get(bare.contains(":") ? bare : "minecraft:" + bare);
        if (of == null) return null;
        String name = pick(of);
        if (random.nextInt(4) == 0) name = name.replace("minecraft:", "");
        return new JsonPrimitive(name);
    }

    // A field of a class that has most of what the object has.
    static String fitting(JsonObject o) {
        if (random.nextInt(8) == 0) return pick(keys);
        List<Set<String>> best = new ArrayList<>();
        int most = 1;
        for (Set<String> g : GROUPS) {
            int n = 0;
            for (String k : o.keySet()) if (g.contains(k)) n++;
            if (n > most) { most = n; if (random.nextInt(4) > 0) best.clear(); }
            if (n == most) best.add(g);
        }
        if (best.isEmpty()) return pick(keys);
        List<String> of = new ArrayList<>(pick(best));
        for (int i = 0; i < 4; i++) { String k = pick(of); if (!o.has(k)) return k; }
        return pick(of);
    }

    interface Place { JsonElement get(); void set(JsonElement e); void remove(); String key(); }

    static void places(JsonElement e, String key, List<Place> out) {
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            for (int i = 0; i < a.size(); i++) {
                int at = i;
                out.add(new Place() {
                    public JsonElement get() { return a.get(at); }
                    public void set(JsonElement x) { a.set(at, x); }
                    public void remove() { a.remove(at); }
                    public String key() { return key; }
                });
                places(a.get(i), key, out);
            }
        } else if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            for (String k : o.keySet()) {
                out.add(new Place() {
                    public JsonElement get() { return o.get(k); }
                    public void set(JsonElement x) { o.add(k, x); }
                    public void remove() { o.remove(k); }
                    public String key() { return k; }
                });
                places(o.get(k), k, out);
            }
        }
    }

    static JsonElement change(JsonElement json) {
        JsonElement root = json.deepCopy();
        List<Place> all = new ArrayList<>();
        places(root, "", all);
        if (all.isEmpty() || random.nextInt(200) == 0) return any(0);
        Place p = pick(all);
        switch (random.nextInt(9)) {
            case 0: p.remove(); break;
            case 1: p.set(any(0)); break;
            case 2: case 3: p.set(forKey(p.key())); break;
            case 4: case 5: {
                // Half of the changes of names go to `type` and its like.
                List<Place> names = new ArrayList<>();
                for (Place x : all) if (x.get().isJsonPrimitive() && x.get().getAsJsonPrimitive().isString() && sibling(x.get().getAsString()) != null) names.add(x);
                if (names.isEmpty()) { p.set(forKey(p.key())); break; }
                Place n = pick(names);
                n.set(sibling(n.get().getAsString()));
                break;
            }
            case 6: case 7: {
                List<JsonObject> objects = new ArrayList<>();
                if (root.isJsonObject()) objects.add(root.getAsJsonObject());
                for (Place x : all) if (x.get().isJsonObject()) objects.add(x.get().getAsJsonObject());
                if (objects.isEmpty()) break;
                JsonObject o = pick(objects);
                String key = fitting(o);
                o.add(key, forKey(key));
                break;
            }
            default: {
                JsonElement v = p.get();
                if (v.isJsonArray()) { v.getAsJsonArray().add(v.getAsJsonArray().isEmpty() ? forKey(p.key()) : pick(v.getAsJsonArray().asList()).deepCopy()); break; }
                JsonArray a = new JsonArray(); a.add(v); p.set(a);
            }
        }
        return root;
    }

    static final Pattern ADDRESS = Pattern.compile("[A-Za-z0-9]@[0-9a-f]{5,8}\\b|\\$\\$Lambda");
    static final Pattern MISSING = Pattern.compile("No key (\\S+) in MapLike\\[");

    // Gives an object the field that the error says it lacks.
    static boolean fill(JsonElement root, String error) {
        Matcher m = MISSING.matcher(error);
        boolean done = false;
        List<Place> all = new ArrayList<>();
        places(root, "", all);
        while (m.find()) {
            String key = m.group(1);
            if (root.isJsonObject() && error.startsWith(root.toString(), m.end())) { root.getAsJsonObject().add(key, forKey(key)); done = true; continue; }
            for (Place p : all) if (p.get().isJsonObject() && error.startsWith(p.get().toString(), m.end())) { p.get().getAsJsonObject().add(key, forKey(key)); done = true; break; }
        }
        return done;
    }

    static void shape(JsonElement e, String key, Set<String> out) {
        if (e.isJsonArray()) { out.add(key + "[" + Math.min(e.getAsJsonArray().size(), 2)); for (JsonElement x : e.getAsJsonArray()) shape(x, key, out); return; }
        if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            String type = "";
            for (String k : new String[] {"type", "condition", "function", "effect", "processor_type", "predicate_type", "element_type"}) if (o.has(k) && o.get(k).isJsonPrimitive()) { type = o.get(k).getAsString(); break; }
            if (!SIBLINGS.containsKey(type.contains(":") ? type : "minecraft:" + type)) type = "";
            // Names a pack makes up, such as the letters of a recipe's pattern, are all of one kind.
            for (var m : o.entrySet()) { String k = usual.contains(m.getKey()) ? m.getKey() : "*"; out.add(type + "." + k); shape(m.getValue(), k, out); }
            return;
        }
        if (e.isJsonPrimitive()) out.add(key + (e.getAsJsonPrimitive().isString() ? "s" : e.getAsJsonPrimitive().isNumber() ? "n" : "b"));
    }

    static final Pattern VARIES = Pattern.compile("\"(\\\\.|[^\"\\\\])*\"|-?[0-9][0-9.E+-]*|[a-z0-9_.-]+:[a-z0-9_/.-]*");

    static String kind(String error) {
        // Of each part of the message, what is left without names, numbers and the JSON it shows.
        StringBuilder b = new StringBuilder();
        for (String part : error.split("; ")) {
            String p = part.length() > 400 ? part.substring(0, 400) : part;
            int cut = p.indexOf('{');
            if (cut < 0) cut = p.indexOf('[');
            if (cut >= 0) p = p.substring(0, cut);
            b.append(VARIES.matcher(p).replaceAll("_")).append(';');
            if (b.length() > 500) break;
        }
        return b.toString();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        random = new Random(Long.parseLong(args[3]));
        keys = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(args[0]))) GROUPS.add(new LinkedHashSet<>(List.of(line.split(" "))));
        for (Set<String> g : GROUPS) for (String k : g) if (!keys.contains(k)) keys.add(k);
        usual = new HashSet<>(keys);
        var packs = ServerPacksSource.createVanillaTrustedRepository();
        packs.reload();
        packs.setSelected(List.of("vanilla"));
        var manager = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected());
        var initial = RegistryLayer.createRegistryAccess();
        var tags = TagLoader.loadTagsForExistingRegistries(manager, initial.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
        RegistryAccess.Frozen world = RegistryDataLoader.load(manager, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();

        Map<ResourceKey<?>, HolderGetter<?>> getters = new HashMap<>();
        for (var c : context) getters.put(c.key(), c);
        world.registries().forEach(e -> getters.put(e.key(), new Getter(e.value())));
        HolderGetter.Provider provider = new HolderGetter.Provider() {
            public <T> Optional<? extends HolderGetter<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) { return Optional.ofNullable((HolderGetter<T>) getters.get(key)); }
        };
        RegistryOps<JsonElement> from = provider.createSerializationContext(JsonOps.INSTANCE);
        RegistryOps<Tag> to = provider.createSerializationContext(NbtOps.INSTANCE);

        int sparse = args.length > 4 ? 300 : 60;
        String group = args.length > 4 ? args[4] : "synced";
        List<ResourceKey<?>> names = new ArrayList<>();
        List<Codec<Object>> reads = new ArrayList<>(), writes = new ArrayList<>();
        if (group.equals("reloadable")) {
            world.registries().forEach(e -> getters.put(e.key(), e.value()));
            List<HolderLookup.RegistryLookup<?>> all = new ArrayList<>(context);
            world.registries().forEach(e -> all.add(e.value()));
            RegistryAccess.Frozen reloaded = RegistryDataLoader.load(manager, all, RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join();
            reloaded.registries().forEach(e -> getters.put(e.key(), new Getter(e.value())));
        }
        if (!group.equals("synced")) {
            Set<ResourceKey<?>> sent = new HashSet<>();
            for (var s : RegistryDataLoader.SYNCHRONIZED_REGISTRIES) sent.add(s.key());
            for (var s : group.equals("world") ? RegistryDataLoader.WORLD_REGISTRIES : RegistryDataLoader.RELOADABLE_REGISTRIES) {
                // Advancements are read by mcadv, which has cases of its own.
                if (sent.contains(s.key()) || s.key().equals(net.minecraft.core.registries.Registries.ADVANCEMENT)) continue;
                if (args.length > 6 && !List.of(args[6].split(",")).contains(s.key().identifier().getPath())) continue;
                names.add(s.key());
                reads.add((Codec<Object>) (Codec) s.elementCodec());
                writes.add((Codec<Object>) (Codec) s.elementCodec());
            }
        }
        if (group.equals("synced")) for (var s : RegistryDataLoader.SYNCHRONIZED_REGISTRIES) {
            names.add(s.key());
            writes.add((Codec<Object>) (Codec) s.elementCodec());
            for (var w : RegistryDataLoader.WORLD_REGISTRIES) if (w.key().equals(s.key())) reads.add((Codec<Object>) (Codec) w.elementCodec());
        }

        for (Registry<?> r : BuiltInRegistries.REGISTRY) {
            List<String> ids = new ArrayList<>();
            r.keySet().forEach(i -> ids.add(i.toString()));
            // The first registry to have a name keeps it, but the small ones hold the types.
            if (ids.size() < 400) for (String i : ids) { List<String> old = SIBLINGS.get(i); if (old == null || random.nextBoolean()) SIBLINGS.put(i, ids); }
            else for (String i : ids) SIBLINGS.putIfAbsent(i, ids);
        }
        List<List<Seed>> seeds = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) seeds.add(new ArrayList<>());
        for (var e : manager.listResources("", x -> x.getPath().endsWith(".json")).entrySet()) all(e.getValue());
        for (String dir : new String[] {"loot_table", "advancement", "recipe", "predicate", "item_modifier", "villager_trade", "enchantment_provider", "worldgen", "tags"})
            for (var e : manager.listResources(dir, x -> x.getPath().endsWith(".json")).entrySet()) all(e.getValue());
        for (int i = 0; i < names.size(); i++)
            for (var e : FileToIdConverter.registry((ResourceKey) names.get(i)).listMatchingResources(manager).entrySet())
                seeds.get(i).add(new Seed(i, all((Resource) ((Map.Entry) e).getValue())));
        if (args.length > 5) for (String line : Files.readAllLines(Path.of(args[5]))) {
            if (line.isBlank()) continue;
            JsonObject row = JsonParser.parseString(line).getAsJsonObject();
            JsonElement j = row.get("j");
            gather(j);
            for (int i = 0; i < names.size(); i++)
                if (names.get(i).identifier().getPath().equals(row.get("r").getAsString())) for (int n = 0; n < 3; n++) seeds.get(i).add(new Seed(i, j));
        }
        for (int i = 0; i < names.size(); i++) if (seeds.get(i).isEmpty()) System.err.println("no seeds for " + names.get(i));
        usedKeys = new ArrayList<>(VALUES.keySet());
        Collections.sort(usedKeys);
        // Fields vanilla's files use come up more often.
        for (int n = 0; n < 2; n++) keys.addAll(usedKeys);

        long end = System.nanoTime() + Long.parseLong(args[2]) * 1_000_000_000L;
        Set<String> kinds = new HashSet<>();
        Set<String> written = new HashSet<>();
        long tried = 0;
        int good = 0, bad = 0, unsent = 0;
        try (BufferedWriter out = Files.newBufferedWriter(Path.of(args[1]))) {
            while (System.nanoTime() < end) {
                // Enchantments hold most of what there is to try.
                int r = group.equals("synced") && random.nextInt(3) == 0 ? names.indexOf(net.minecraft.core.registries.Registries.ENCHANTMENT) : random.nextInt(names.size());
                List<Seed> of = seeds.get(r);
                if (of.isEmpty()) continue;
                int newest = of.size() > 50 && random.nextBoolean() ? of.size() - 1 - random.nextInt(of.size() / 5) : random.nextInt(of.size());
                JsonElement json = change(of.get(newest).json);
                for (int step = 0; step < 6; step++) {
                    String text = json.toString();
                    if (text.length() > (group.equals("world") ? 9000 : 3000)) break;
                    tried++;
                    JsonObject line = new JsonObject();
                    line.addProperty("r", names.get(r).identifier().toString());
                    line.addProperty("j", text);
                    String error = null;
                    Object value = null;
                    try { value = reads.get(r).parse(from, StrictJsonParser.parse(text)).getOrThrow(); } catch (Exception e) { error = e.toString(); line.addProperty("e", error); }
                    Set<String> parts = new TreeSet<>();
                    if (error == null) {
                        try {
                            ByteArrayOutputStream b = new ByteArrayOutputStream();
                            NbtIo.writeAnyTag(writes.get(r).encodeStart(to, value).getOrThrow(), new DataOutputStream(b));
                            line.addProperty("o", HexFormat.of().formatHex(b.toByteArray()));
                            // A field that vanilla doesn't know makes no new kind, so its own writing counts.
                            shape(args.length > 4 ? writes.get(r).encodeStart(from, value).getOrThrow() : json, "", parts);
                        } catch (Exception e) { line.addProperty("s", e.toString()); parts.add("!" + kind(e.toString())); }
                    } else {
                        for (String p : kind(error).split(";")) parts.add("!" + p);
                    }
                    boolean fresh = false;
                    for (String p : parts) fresh |= kinds.add(r + p);
                    // Shows Java objects as they print themselves, most of them by an address that is new
                    // every time: there is no one answer.
                    if (error != null && (error.contains("Both alternatives read successfully") || ADDRESS.matcher(error).find())) break;
                    if ((fresh || random.nextInt(sparse) == 0) && (error == null || error.length() < 20000) && written.add(r + text)) {
                        out.write(line.toString());
                        out.newLine();
                        if (line.has("o")) good++; else if (line.has("e")) bad++; else unsent++;
                    }
                    if (fresh && (error == null || random.nextInt(3) == 0)) of.add(new Seed(r, json.deepCopy()));
                    if (error == null) { json = change(json); continue; }
                    json = json.deepCopy();
                    if (!fill(json, error)) json = change(json);
                }
            }
        }
        Files.writeString(Path.of(args[1] + ".log"), "tried " + tried + ", sent " + good + ", refused " + bad + ", not sendable " + unsent + ", kinds " + kinds.size() + "\n");
        System.exit(0);
    }

    static JsonElement all(Resource r) throws Exception {
        try (Reader in = r.openAsReader()) { JsonElement e = StrictJsonParser.parse(in); gather(e); return e; }
    }
}
