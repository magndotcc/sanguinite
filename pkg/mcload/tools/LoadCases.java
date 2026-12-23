import com.google.gson.*;
import com.mojang.serialization.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.packs.resources.*;
import net.minecraft.server.permissions.*;
import net.minecraft.tags.*;
import net.minecraft.world.flag.*;
import net.minecraft.world.level.*;
import org.apache.logging.log4j.*;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

// Records what vanilla makes of data packs at the start and at `/reload`, log lines included, with its
// own loaders; no server is started.
//
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" LoadCases.java CASES SCRATCH OUT [PART PARTS]
//
// CASES is cases.json beside this file. SCRATCH is a folder for the packs. A line of OUT is
// {"name", "steps": [step..]}; a step has "ok", "logs" ([level, text]..), and when it loaded "changed":
// for each registry the names that came ("+"), went ("-") or changed ("~", with the entry's JSON) against
// vanilla alone, its tags that differ, "functions" and their tags.
public class LoadCases {
    static final List<String[]> LOGS = Collections.synchronizedList(new ArrayList<>());

    static String chain(Throwable t) {
        StringBuilder b = new StringBuilder();
        for (Throwable x = t; x != null; x = x.getCause()) { if (b.length() > 0) b.append("\nCaused by: "); b.append(x); }
        return b.toString();
    }

    // Without the lines of a stack, which show Java's threads, not vanilla's behaviour.
    static String plain(String text) {
        StringBuilder b = new StringBuilder();
        for (String l : text.split("\n", -1)) if (!l.startsWith("\tat ") && !l.matches("\t\\.\\.\\. \\d+ .*")) { if (b.length() > 0) b.append('\n'); b.append(l); }
        return b.toString();
    }

    // Vanilla writes maps in the order of Java's hash maps, which changes from start to start.
    static JsonElement sorted(JsonElement e) {
        if (e.isJsonArray()) { JsonArray a = new JsonArray(); for (JsonElement x : e.getAsJsonArray()) a.add(sorted(x)); return a; }
        if (!e.isJsonObject()) return e;
        JsonObject o = new JsonObject();
        for (String k : new TreeSet<>(e.getAsJsonObject().keySet())) o.add(k, sorted(e.getAsJsonObject().get(k)));
        return o;
    }

    record State(LayeredRegistryAccess<RegistryLayer> layers, ReloadableServerResources resources) {}

    static PackRepository repository(Path datapacks) {
        return ServerPacksSource.createPackRepository(datapacks, new net.minecraft.world.level.validation.DirectoryValidator(p -> true));
    }

    static State start(Path datapacks) throws Exception {
        PackRepository packs = repository(datapacks);
        var config = new WorldLoader.InitConfig(
            new WorldLoader.PackConfig(packs, new WorldDataConfiguration(DataPackConfig.DEFAULT, FeatureFlags.DEFAULT_FLAGS), false, false),
            Commands.CommandSelection.DEDICATED, LevelBasedPermissionSet.GAMEMASTER);
        CompletableFuture<State> f = WorldLoader.load(config,
            c -> new WorldLoader.DataLoadOutput<>(null, c.datapackDimensions()),
            (manager, managers, registries, cookie) -> new State(registries, managers), Runnable::run, Runnable::run);
        State s = f.get();
        // What the server does next, once it has its world.
        s.resources.getRecipeManager().finalizeRecipeLoading(FeatureFlags.DEFAULT_FLAGS);
        return s;
    }

    static State reload(State old, Path datapacks) throws Exception {
        PackRepository packs = repository(datapacks);
        packs.reload();
        // `openAllSelected` of the packs that `/reload` picks: vanilla, then the new ones.
        List<String> on = new ArrayList<>(List.of("vanilla"));
        for (String id : packs.getAvailableIds()) if (id.startsWith("file/")) on.add(id);
        List<PackResources> open = on.stream().map(packs::getPack).filter(Objects::nonNull).flatMap(Pack::open).toList();
        CloseableResourceManager manager = new MultiPackResourceManager(PackType.SERVER_DATA, open);
        var tags = TagLoader.loadTagsForExistingRegistries(manager, old.layers.compositeAccess());
        ReloadableServerResources r = ReloadableServerResources.loadResources(manager, old.layers, tags, FeatureFlags.DEFAULT_FLAGS,
            Commands.CommandSelection.DEDICATED, LevelBasedPermissionSet.GAMEMASTER, Runnable::run, Runnable::run).get();
        r.updateComponentsAndStaticRegistryTags();
        r.getRecipeManager().finalizeRecipeLoading(FeatureFlags.DEFAULT_FLAGS);
        return new State(old.layers, r);
    }

    record View(Map<String, Map<String, String>> entries, Map<String, Map<String, List<String>>> tags) {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    static View view(State s) {
        RegistryAccess all = null;
        HolderLookup.Provider lookup = s.resources.fullRegistries().lookup();
        RegistryOps<JsonElement> ops = lookup.createSerializationContext(JsonOps.INSTANCE);
        Map<ResourceKey<?>, Codec<?>> codecs = new HashMap<>();
        for (var r : RegistryDataLoader.WORLD_REGISTRIES) codecs.put(r.key(), r.elementCodec());
        for (var r : RegistryDataLoader.RELOADABLE_REGISTRIES) codecs.put(r.key(), r.elementCodec());
        for (var r : RegistryDataLoader.DIMENSION_REGISTRIES) codecs.put(r.key(), r.elementCodec());
        Map<String, Map<String, String>> entries = new TreeMap<>();
        Map<String, Map<String, List<String>>> tags = new TreeMap<>();
        lookup.listRegistries().forEach(reg -> {
            String name = reg.key().identifier().toString();
            Codec codec = codecs.get(reg.key());
            Map<String, String> es = new LinkedHashMap<>();
            if (codec != null) reg.listElements().forEach(h -> {
                Holder.Reference<?> e = (Holder.Reference<?>) h;
                String json = "?";
                try { json = sorted((JsonElement) ((DataResult) codec.encodeStart(ops, e.value())).getOrThrow()).toString(); } catch (Exception x) { json = "!" + x; }
                es.put(e.key().identifier().toString(), json);
            });
            entries.put(name, es);
            Map<String, List<String>> ts = new TreeMap<>();
            ((HolderLookup.RegistryLookup<?>) reg).listTags().forEach(t -> ts.put(t.key().location().toString(), t.stream().map(Holder::getRegisteredName).toList()));
            tags.put(name, ts);
        });
        return new View(entries, tags);
    }

    static JsonObject changes(View was, View is) {
        JsonObject out = new JsonObject();
        for (String reg : is.entries.keySet()) {
            JsonObject r = new JsonObject();
            Map<String, String> a = was.entries.getOrDefault(reg, Map.of()), b = is.entries.get(reg);
            for (String k : b.keySet()) if (!a.containsKey(k)) r.addProperty("+" + k, b.get(k)); else if (!a.get(k).equals(b.get(k))) r.addProperty("~" + k, b.get(k));
            for (String k : a.keySet()) if (!b.containsKey(k)) r.addProperty("-" + k, "");
            Map<String, List<String>> ta = was.tags.getOrDefault(reg, Map.of()), tb = is.tags.get(reg);
            for (String k : tb.keySet()) if (!tb.get(k).equals(ta.get(k))) r.addProperty("#" + k, String.join(" ", tb.get(k)));
            for (String k : ta.keySet()) if (!tb.containsKey(k)) r.addProperty("-#" + k, "");
            // The order of all names, which is their ids.
            if (!r.isEmpty()) { r.addProperty("order", Integer.toHexString(String.join(" ", b.keySet()).hashCode())); out.add(reg, r); }
        }
        return out;
    }

    static void clear(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var all = Files.walk(dir)) { for (Path p : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
    }

    static void write(Path datapacks, JsonObject files) throws IOException {
        clear(datapacks);
        Files.createDirectories(datapacks);
        for (var f : files.entrySet()) {
            // `pack/namespace/rest`, under the pack's `data`.
            String[] at = f.getKey().split("/", 2);
            Path pack = datapacks.resolve(at[0]);
            Files.createDirectories(pack);
            Path meta = pack.resolve("pack.mcmeta");
            if (!Files.exists(meta)) Files.writeString(meta, "{\"pack\":{\"description\":\"p\",\"min_format\":129,\"max_format\":129}}");
            Path to = at[1].equals("pack.mcmeta") ? meta : pack.resolve("data").resolve(at[1]);
            Files.createDirectories(to.getParent());
            Files.writeString(to, f.getValue().isJsonPrimitive() ? f.getValue().getAsString() : f.getValue().toString());
        }
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        var appender = new AbstractAppender("cases", null, null, true, Property.EMPTY_ARRAY) {
            public void append(LogEvent e) {
                if (!e.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.INFO)) return;
                String text = e.getMessage().getFormattedMessage();
                if (e.getThrown() != null) text += "\n" + chain(e.getThrown());
                LOGS.add(new String[] {e.getLevel().toString(), plain(text)});
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, org.apache.logging.log4j.Level.INFO, null);
        context.updateLoggers();

        JsonArray cases = JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();
        Path scratch = Path.of(args[1]), datapacks = scratch.resolve("datapacks");
        int part = args.length > 3 ? Integer.parseInt(args[3]) : 0, parts = args.length > 4 ? Integer.parseInt(args[4]) : 1;
        write(datapacks, new JsonObject());
        View vanilla = view(start(datapacks));
        try (BufferedWriter out = Files.newBufferedWriter(Path.of(args[2]))) {
            for (int i = 0; i < cases.size(); i++) {
                if (i % parts != part) continue;
                JsonObject c = cases.get(i).getAsJsonObject();
                JsonObject line = new JsonObject();
                line.add("name", c.get("name"));
                JsonArray steps = new JsonArray();
                State now = null;
                for (JsonElement files : c.getAsJsonArray("steps")) {
                    write(datapacks, files.getAsJsonObject());
                    LOGS.clear();
                    JsonObject step = new JsonObject();
                    State next = null;
                    String error = null;
                    try { next = now == null ? start(datapacks) : reload(now, datapacks); }
                    catch (Throwable t) { Throwable x = t instanceof ExecutionException ? t.getCause() : t; error = x.toString(); }
                    JsonArray logs = new JsonArray();
                    for (String[] l : List.copyOf(LOGS)) { JsonArray row = new JsonArray(); row.add(l[0]); row.add(l[1]); logs.add(row); }
                    step.addProperty("ok", next != null);
                    if (error != null) step.addProperty("error", error);
                    step.add("logs", logs);
                    if (next != null) {
                        now = next;
                        step.add("changed", changes(vanilla, view(now)));
                        JsonObject functions = new JsonObject();
                        var library = now.resources.getFunctionLibrary();
                        library.getFunctions().keySet().stream().map(Object::toString).sorted().forEach(id -> functions.addProperty(id, ""));
                        for (var tag : library.getAvailableTags()) functions.addProperty("#" + tag, String.join(" ", library.getTag(tag).get().stream().map(f -> f.id().toString()).toList()));
                        step.add("functions", functions);
                    }
                    steps.add(step);
                    // A server that doesn't start can't reload.
                    if (now == null) break;
                }
                line.add("steps", steps);
                out.write(line.toString());
                out.newLine();
            }
        }
        clear(scratch);
        System.exit(0);
    }
}
