import com.google.gson.*;
import com.mojang.serialization.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.StrictJsonParser;

// Records what vanilla's codecs make of texts that name dialogs or show items, and of NBT with typed arrays.
//
//   tools/java -Xmx1g -XX:-OmitStackTraceInFastThrow -cp "$(cat /tmp/mc-oracle/classpath.txt)" TextCases.java KEYS OUT SECONDS SEED
//
// KEYS is as for CodecCases.java, whose random changes this uses. texts_tests.blood reads
// ~/.cache/bmc-ref/fixtures/mcpack/texts.jsonl. A line of OUT is {"m": "loading", "whole" or "nbt", "r": what is read,
// "j": the JSON or "n": the NBT (hex), "o": what it is written as (hex) or "e": the exception,
// "d": the dialogs it named that aren't there, tags with a #, in order}.
public class TextCases {
    static final class Getter<T> implements HolderGetter<T> {
        final HolderLookup.RegistryLookup<T> known;
        final boolean note;
        Getter(HolderLookup.RegistryLookup<T> known) { this.known = known; this.note = known.key().equals(Registries.DIALOG); }
        public Optional<Holder.Reference<T>> get(ResourceKey<T> id) {
            Optional<Holder.Reference<T>> there = known.get(id);
            if (there.isPresent()) return there;
            if (note) NAMED.add(id.identifier().toString());
            return Optional.of(Holder.Reference.createStandAlone(known, id));
        }
        public Optional<HolderSet.Named<T>> get(TagKey<T> id) {
            Optional<HolderSet.Named<T>> there = known.get(id);
            if (there.isPresent()) return there;
            if (note) NAMED.add("#" + id.location());
            return Optional.of(HolderSet.emptyNamed(known, id));
        }
        public boolean canSerialize(HolderOwner<T> owner) { return known.canSerialize(owner); }
    }

    static final Set<String> NAMED = new TreeSet<>();
    static final String[] TEXTS = {
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"minecraft:server_links\"}}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"pack:lost\"}}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"Bad Name\"}}",
        "[\"a\",{\"text\":\"b\",\"extra\":[{\"text\":\"c\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"pack:other\"}}]}]",
        "{\"translate\":\"a.b\",\"with\":[{\"text\":\"c\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"lost\"}},1,true]}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"minecraft:notice\",\"title\":{\"text\":\"t\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"pack:inner\"}}}}}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"dialog_list\",\"title\":\"t\",\"dialogs\":\"#pack:list\"}}}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"dialog_list\",\"title\":\"t\",\"dialogs\":[\"pack:one\",\"minecraft:quick_actions\",{\"type\":\"server_links\",\"title\":\"t\"}],\"exit_action\":{\"label\":\"x\"}}}}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"dialog_list\",\"title\":\"t\",\"dialogs\":\"#minecraft:quick_actions\"}}}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":{\"type\":\"notice\",\"title\":\"t\",\"body\":[{\"type\":\"item\",\"item\":{\"id\":\"stone\",\"count\":2,\"components\":{\"custom_name\":\"n\"}}}],\"action\":{\"label\":\"l\",\"action\":{\"type\":\"custom\",\"id\":\"a:b\",\"payload\":{\"x\":[1,2]}}}}}}",
        "{\"text\":\"a\",\"hover_event\":{\"action\":\"show_item\",\"id\":\"stone\",\"count\":3,\"components\":{\"minecraft:custom_name\":{\"text\":\"b\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"pack:deep\"}},\"!damage\":{}}}}",
        "{\"text\":\"a\",\"hover_event\":{\"action\":\"show_item\",\"id\":\"diamond_sword\",\"components\":{\"enchantments\":{\"sharpness\":3},\"unbreakable\":{},\"custom_data\":{\"a\":[1,2],\"b\":true}}}}",
        "{\"text\":\"a\",\"hover_event\":{\"action\":\"show_item\",\"id\":\"stone\",\"components\":{\"lore\":[\"a\",{\"text\":\"b\"}],\"max_stack_size\":200}}}",
        "{\"text\":\"a\",\"hover_event\":{\"action\":\"show_text\",\"value\":{\"text\":\"b\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"pack:hover\"}}}}",
        "{\"text\":\"a\",\"hover_event\":{\"action\":\"show_entity\",\"id\":\"pig\",\"uuid\":[1,2,3,4],\"name\":{\"text\":\"b\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"pack:pig\"}}}}",
        "{\"text\":\"a\",\"click_event\":{\"action\":\"custom\",\"id\":\"a:b\",\"payload\":{\"dialog\":\"pack:payload\"}},\"insertion\":\"dialog\"}",
    };
    // Read as commands read them, with typed arrays put in.
    static final String[][] SHAPES = {
        {"loot_table", "{\"type\":\"minecraft:chest\",\"pools\":[{\"rolls\":2,\"entries\":[{\"type\":\"item\",\"name\":\"stone\",\"modifier\":[{\"type\":\"set_count\",\"count\":3},{\"type\":\"set_custom_data\",\"tag\":{\"a\":[1,2,3]}}]}]}]}"},
        {"item_modifier", "[{\"type\":\"set_components\",\"components\":{\"custom_data\":{\"a\":[1,2]},\"profile\":{\"id\":[1,2,3,4]},\"custom_model_data\":{\"colors\":[1,2],\"floats\":[1,2]}}},{\"type\":\"set_lore\",\"lore\":[\"a\",{\"text\":\"b\"}],\"mode\":\"append\"}]"},
        {"item_modifier", "{\"type\":\"set_custom_model_data\",\"colors\":{\"values\":[1,2],\"mode\":\"append\"},\"floats\":{\"values\":[1,2],\"mode\":\"replace_all\"}}"},
        {"predicate", "{\"type\":\"entity_properties\",\"entity\":\"this\",\"predicate\":{\"nbt\":\"{a:1}\",\"location\":{\"position\":{\"x\":{\"min\":1}},\"light\":{\"light\":3}}}}"},
        {"predicate", "{\"type\":\"all_of\",\"terms\":[{\"type\":\"random_chance\",\"chance\":0.5},{\"type\":\"match_tool\",\"predicate\":{\"items\":[\"stone\",\"dirt\"],\"components\":{\"custom_data\":{\"a\":[1,2]}}}}]}"},
        {"dialog", "{\"type\":\"multi_action\",\"title\":\"t\",\"inputs\":[{\"type\":\"boolean\",\"key\":\"a\",\"label\":\"b\"},{\"type\":\"single_option\",\"key\":\"c\",\"label\":\"d\",\"options\":[\"x\",{\"id\":\"y\",\"initial\":true}]}],\"actions\":[{\"label\":\"l\",\"action\":{\"type\":\"custom\",\"id\":\"a:b\",\"payload\":{\"x\":[1,2]}}},{\"label\":\"m\",\"action\":{\"type\":\"dynamic/custom\",\"id\":\"a:b\",\"additions\":{\"x\":[1,2]}}}]}"},
        {"dialog", "{\"type\":\"dialog_list\",\"title\":\"t\",\"dialogs\":[\"server_links\",\"pack:lost\"]}"},
        {"dialog", "{\"type\":\"notice\",\"title\":\"t\",\"body\":[{\"type\":\"plain_message\",\"contents\":\"a\"},{\"type\":\"item\",\"item\":{\"id\":\"stone\"},\"description\":\"q\"}],\"action\":{\"label\":\"l\",\"action\":{\"type\":\"show_dialog\",\"dialog\":\"server_links\"}}}"},
    };

    static Random random;

    static Tag array() {
        int n = random.nextInt(6);
        if (random.nextInt(4) == 0) n = 0;
        switch (random.nextInt(3)) {
            case 0: { byte[] v = new byte[n]; for (int i = 0; i < n; i++) v[i] = (byte) (random.nextInt(8) == 0 ? -128 : random.nextInt(4)); return new ByteArrayTag(v); }
            case 1: { int[] v = new int[n]; for (int i = 0; i < n; i++) v[i] = random.nextInt(8) == 0 ? Integer.MIN_VALUE : random.nextInt(4); return new IntArrayTag(v); }
            default: { long[] v = new long[n]; for (int i = 0; i < n; i++) v[i] = random.nextInt(8) == 0 ? Long.MIN_VALUE : random.nextInt(4); return new LongArrayTag(v); }
        }
    }

    // Puts typed arrays in at random, more often where a list is.
    static Tag arrays(Tag t, int one_in) {
        if (random.nextInt(t instanceof ListTag ? Math.max(1, one_in / 4) : one_in) == 0) return array();
        if (t instanceof CompoundTag c) { for (String k : new TreeSet<>(c.keySet())) c.put(k, arrays(c.get(k), one_in)); }
        else if (t instanceof ListTag l) { ListTag out = new ListTag(); for (Tag x : l) out.add(arrays(x, one_in)); return out; }
        return t;
    }

    static String hex(Tag t) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        NbtIo.writeAnyTag(t, new DataOutputStream(b));
        return HexFormat.of().formatHex(b.toByteArray());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        random = CodecCases.random = new Random(Long.parseLong(args[3]));
        CodecCases.keys = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(args[0]))) CodecCases.GROUPS.add(new LinkedHashSet<>(List.of(line.split(" "))));
        for (Set<String> g : CodecCases.GROUPS) for (String k : g) if (!CodecCases.keys.contains(k)) CodecCases.keys.add(k);
        CodecCases.usual = new HashSet<>(CodecCases.keys);
        var packs = ServerPacksSource.createVanillaTrustedRepository();
        packs.reload();
        packs.setSelected(List.of("vanilla"));
        var manager = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected());
        var initial = RegistryLayer.createRegistryAccess();
        var tags = TagLoader.loadTagsForExistingRegistries(manager, initial.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
        RegistryAccess.Frozen world = RegistryDataLoader.load(manager, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        List<HolderLookup.RegistryLookup<?>> all = new ArrayList<>(context);
        world.registries().forEach(e -> all.add(e.value()));
        RegistryAccess.Frozen reloaded = RegistryDataLoader.load(manager, all, RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join();

        Map<ResourceKey<?>, HolderGetter<?>> loading = new HashMap<>(), whole = new HashMap<>();
        for (var c : context) { loading.put(c.key(), c); whole.put(c.key(), c); }
        world.registries().forEach(e -> { loading.put(e.key(), new Getter(e.value())); whole.put(e.key(), e.value()); });
        reloaded.registries().forEach(e -> whole.put(e.key(), e.value()));
        HolderGetter.Provider first = new HolderGetter.Provider() {
            public <T> Optional<? extends HolderGetter<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) { return Optional.ofNullable((HolderGetter<T>) loading.get(key)); }
        };
        HolderGetter.Provider then = new HolderGetter.Provider() {
            public <T> Optional<? extends HolderGetter<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) { return Optional.ofNullable((HolderGetter<T>) whole.get(key)); }
        };

        for (Registry<?> r : BuiltInRegistries.REGISTRY) {
            List<String> ids = new ArrayList<>();
            r.keySet().forEach(i -> ids.add(i.toString()));
            for (String i : ids) CodecCases.SIBLINGS.putIfAbsent(i, ids);
        }
        List<String> dialogs = List.of("minecraft:server_links", "minecraft:quick_actions", "minecraft:custom_options", "pack:lost", "pack:other");
        for (String i : dialogs) CodecCases.SIBLINGS.put(i, dialogs);
        Map<String, Codec<Object>> codecs = new HashMap<>();
        codecs.put("text", (Codec<Object>) (Codec) ComponentSerialization.CODEC);
        for (var s : RegistryDataLoader.WORLD_REGISTRIES) codecs.put(s.key().identifier().getPath(), (Codec<Object>) (Codec) s.elementCodec());
        for (var s : RegistryDataLoader.RELOADABLE_REGISTRIES) codecs.put(s.key().identifier().getPath(), (Codec<Object>) (Codec) s.elementCodec());

        List<Map.Entry<String, JsonElement>> texts = new ArrayList<>(), others = new ArrayList<>();
        for (String t : TEXTS) { JsonElement e = JsonParser.parseString(t); CodecCases.gather(e); texts.add(Map.entry("text", e)); }
        for (String[] t : SHAPES) { JsonElement e = JsonParser.parseString(t[1]); CodecCases.gather(e); others.add(Map.entry(t[0], e)); }
        CodecCases.usedKeys = new ArrayList<>(CodecCases.VALUES.keySet());
        Collections.sort(CodecCases.usedKeys);
        for (int n = 0; n < 4; n++) CodecCases.keys.addAll(CodecCases.usedKeys);

        long end = System.nanoTime() + Long.parseLong(args[2]) * 1_000_000_000L;
        Set<String> kinds = new HashSet<>();
        Set<String> written = new HashSet<>();
        int[] counts = new int[4];
        try (BufferedWriter out = Files.newBufferedWriter(Path.of(args[1]))) {
            while (System.nanoTime() < end) {
                String mode = new String[] {"loading", "whole", "nbt", "nbt"}[random.nextInt(4)];
                List<Map.Entry<String, JsonElement>> from = mode.equals("nbt") && random.nextInt(3) > 0 ? others : texts;
                var seed = from.get(random.nextInt(from.size()));
                JsonElement json = seed.getValue().deepCopy();
                for (int n = random.nextInt(4); n > 0; n--) json = CodecCases.change(json);
                String text = json.toString();
                if (text.length() > 3000) continue;
                JsonObject line = new JsonObject();
                line.addProperty("m", mode);
                line.addProperty("r", seed.getKey());
                Codec<Object> codec = codecs.get(seed.getKey());
                NAMED.clear();
                Object value = null;
                String error = null;
                HolderGetter.Provider names = mode.equals("loading") ? first : then;
                if (mode.equals("nbt")) {
                    Tag t;
                    try { t = arrays(JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, json), 12); } catch (RuntimeException e) { continue; }
                    line.addProperty("n", hex(t));
                    try { value = codec.parse(names.createSerializationContext(NbtOps.INSTANCE), t).getOrThrow(); } catch (Exception e) { error = e.toString(); }
                } else {
                    line.addProperty("j", text);
                    try { value = codec.parse(names.createSerializationContext(JsonOps.INSTANCE), StrictJsonParser.parse(text)).getOrThrow(); } catch (Exception e) { error = e.toString(); }
                }
                if (error != null && (error.contains("Both alternatives read successfully") || CodecCases.ADDRESS.matcher(error).find() || error.length() > 20000)) continue;
                List<String> named = List.copyOf(NAMED);
                if (error == null) {
                    try { line.addProperty("o", hex(codec.encodeStart(names.createSerializationContext(NbtOps.INSTANCE), value).getOrThrow())); }
                    catch (Exception e) { line.addProperty("s", e.toString()); }
                } else line.addProperty("e", error);
                line.addProperty("d", String.join(" ", named));
                boolean fresh = false;
                if (error != null) for (String p : CodecCases.kind(error).split(";")) fresh |= kinds.add(mode + seed.getKey() + p);
                if (!fresh && random.nextInt(error == null ? 10 : 20) != 0) continue;
                if (!written.add(line.toString())) continue;
                out.write(line.toString());
                out.newLine();
                counts[line.has("o") ? 0 : line.has("e") ? 1 : 2]++;
            }
        }
        Files.writeString(Path.of(args[1] + ".log"), "written " + counts[0] + ", refused " + counts[1] + ", not writable " + counts[2] + ", kinds " + kinds.size() + "\n");
        System.exit(0);
    }
}
