// Answers item cases with vanilla's own codecs, called directly in Mojang's jar. No server is
// started. Run by record.sh:   RecordItems CASES OUT [PACK NAMES]
// With PACK, a data pack folder, its entries and tags are loaded beside vanilla's, and NAMES gets
// each registry's entries in network id order and its tags.
import com.google.common.hash.HashCode;
import com.google.gson.*;
import com.mojang.serialization.*;
import io.netty.buffer.Unpooled;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.HashOps;
import net.minecraft.world.item.ItemStack;

public class RecordItems {
    static RegistryAccess.Frozen access;

    static void load(Path pack) throws Exception {
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        repository.reload();
        repository.setSelected(List.of("vanilla"));
        List<PackResources> packs = new ArrayList<>(repository.openAllSelected());
        if (pack != null) {
            packs.add(new PathPackResources(new PackLocationInfo("extra", Component.literal("extra"), PackSource.DEFAULT, Optional.empty()), pack));
        }
        ResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, packs);
        LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
        RegistryAccess.Frozen world = RegistryDataLoader.load(resources, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        tags.forEach(Registry.PendingTags::apply);
        access = initial.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(DataComponentInitializers.PendingComponents::apply);
    }

    /** Some of vanilla's classes print as `Class@1a2b3c`, a number that says nothing about the value. */
    static String text(String s) { return s.replaceAll("(net\\.minecraft\\.[A-Za-z.$]+)@[0-9a-f]{1,8}\\b", "$1@0"); }

    /** Fills in `{{WIDTH*COUNT}}`: COUNT strings of WIDTH letters. */
    static String filled(String s) {
        var m = java.util.regex.Pattern.compile("\\{\\{(\\d+)\\*(\\d+)}}").matcher(s);
        return m.replaceAll(x -> String.join(",", Collections.nCopies(Integer.parseInt(x.group(2)), '"' + "a".repeat(Integer.parseInt(x.group(1))) + '"')));
    }

    /** Bytes as hex, or their number and CRC-32C from 200,000 on. */
    static String shown(byte[] b) {
        if (b.length < 200_000) return HexFormat.of().formatHex(b);
        var c = new java.util.zip.CRC32C();
        c.update(b);
        return "crc32c:" + b.length + ":" + c.getValue();
    }

    /** JSON with the names of each object in order. */
    static JsonElement sorted(JsonElement e) {
        if (e instanceof JsonArray a) { JsonArray r = new JsonArray(); a.forEach(x -> r.add(sorted(x))); return r; }
        if (!(e instanceof JsonObject o)) return e;
        JsonObject r = new JsonObject();
        o.keySet().stream().sorted().forEach(k -> r.add(k, sorted(o.get(k))));
        return r;
    }

    static byte[] hex(String s) { return HexFormat.of().parseHex(s); }

    static JsonObject answer(JsonObject input, byte[] blob, JsonArray out) {
        JsonObject o = new JsonObject();
        String from = input.get("from").getAsString(), to = input.get("to").getAsString();
        ItemStack stack;
        if (from.equals("json") || from.equals("snbt")) {
            DataResult<ItemStack> read;
            String value = filled(input.get("value").getAsString());
            try {
                read = from.equals("json")
                    ? ItemStack.CODEC.parse(access.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(value))
                    : ItemStack.CODEC.parse(access.createSerializationContext(NbtOps.INSTANCE), TagParser.create(NbtOps.INSTANCE).parseFully(value));
            } catch (Exception e) { throw new IllegalArgumentException("bad case: " + e); }
            if (read.isError()) {
                o.addProperty("error", text(read.error().orElseThrow().message()));
                o.addProperty("partial", read.hasResultOrPartial());
                if (!to.equals("kept") || !read.hasResultOrPartial()) return o;
            }
            stack = read.resultOrPartial().orElseThrow();
        } else {
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(blob), access);
            try {
                stack = (from.equals("wire") ? ItemStack.OPTIONAL_STREAM_CODEC : ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC).decode(buf);
            } catch (RuntimeException e) { o.addProperty("error", e.toString()); return o; }
            if (buf.readableBytes() != 0) o.addProperty("left", buf.readableBytes());
        }
        o.addProperty("empty", stack.isEmpty());
        if (to.equals("wire") || to.equals("creative")) {
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
            StreamCodec<RegistryFriendlyByteBuf, ItemStack> codec = to.equals("wire") ? ItemStack.OPTIONAL_STREAM_CODEC : ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC;
            try { codec.encode(buf, stack); } catch (RuntimeException e) { o.addProperty("write_error", e.toString()); return o; }
            byte[] b = new byte[buf.readableBytes()];
            buf.readBytes(b);
            out.add(shown(b));
        } else if (stack.isEmpty()) {
            return o;
        } else if (to.equals("json")) {
            DataResult<JsonElement> w = ItemStack.CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE), stack);
            if (w.isError()) { o.addProperty("write_error", w.error().orElseThrow().message()); return o; }
            o.add("json", new JsonPrimitive(new GsonBuilder().disableHtmlEscaping().serializeNulls().create().toJson(sorted(w.getOrThrow()))));
        } else if (to.equals("nbt") || to.equals("kept")) {
            DataResult<Tag> w = ItemStack.CODEC.encodeStart(access.createSerializationContext(NbtOps.INSTANCE), stack);
            if (w.isError()) { o.addProperty("write_error", w.error().orElseThrow().message()); return o; }
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            // As files are written: strings over 65,535 bytes become empty.
            try { NbtIo.writeAnyTag(w.getOrThrow(), new NbtIo.StringFallbackDataOutput(new DataOutputStream(b))); }
            catch (IOException e) { throw new UncheckedIOException(e); }
            out.add(shown(b.toByteArray()));
        } else {
            DynamicOps<HashCode> ops = access.createSerializationContext(HashOps.CRC32C_INSTANCE);
            JsonObject added = new JsonObject();
            TreeMap<String, JsonPrimitive> sorted = new TreeMap<>();
            var split = stack.getComponentsPatch().split();
            for (TypedDataComponent<?> c : split.added()) {
                DataResult<HashCode> r = c.encodeValue(ops);
                sorted.put(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(c.type()).toString(),
                    r.isError() ? new JsonPrimitive("error: " + r.error().orElseThrow().message()) : new JsonPrimitive(r.getOrThrow().asInt()));
            }
            sorted.forEach(added::add);
            TreeSet<String> gone = new TreeSet<>();
            for (DataComponentType<?> t : split.removed()) gone.add(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(t).toString());
            JsonArray removed = new JsonArray();
            gone.forEach(removed::add);
            JsonObject h = new JsonObject();
            h.addProperty("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            h.addProperty("count", stack.getCount());
            h.add("added", added);
            h.add("removed", removed);
            o.add("hash", h);
        }
        return o;
    }

    static <T> JsonObject names(RegistryAccess.RegistryEntry<T> r) {
        JsonObject o = new JsonObject();
        o.addProperty("registry", r.key().identifier().toString());
        JsonArray entries = new JsonArray(), tags = new JsonArray();
        for (int i = 0; i < r.value().size(); i++) entries.add(r.value().getKey(r.value().byIdOrThrow(i)).toString());
        r.value().getTags().map(t -> t.key().location().toString()).sorted().forEach(tags::add);
        o.add("entries", entries);
        // What an enchantment prints as in messages.
        if (r.key().equals(net.minecraft.core.registries.Registries.ENCHANTMENT)) {
            JsonArray titles = new JsonArray();
            for (int i = 0; i < r.value().size(); i++) titles.add(r.value().byIdOrThrow(i).toString());
            o.add("titles", titles);
        }
        o.add("tags", tags);
        return o;
    }

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        load(a.length > 2 ? Path.of(a[2]) : null);
        Gson gson = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
        int n = 0;
        try (Writer w = Files.newBufferedWriter(Path.of(a[1]), StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(Files.newBufferedReader(Path.of(a[0]))).getAsJsonObject().getAsJsonArray("cases")) {
                JsonObject c = e.getAsJsonObject(), row = new JsonObject();
                String blob = c.has("blob") ? c.get("blob").getAsString() : null;
                JsonArray blobs = new JsonArray(), out = new JsonArray();
                if (blob != null) blobs.add(blob);
                row.add("id", c.get("id"));
                row.add("input", c.get("input"));
                row.add("blobs", blobs);
                row.add("output", answer(c.getAsJsonObject("input"), blob == null ? null : hex(blob), out));
                row.add("out", out);
                w.write(gson.toJson(row));
                w.write("\n");
                n++;
            }
        }
        if (a.length > 3) {
            try (Writer w = Files.newBufferedWriter(Path.of(a[3]), StandardCharsets.UTF_8)) {
                for (RegistryAccess.RegistryEntry<?> r : (Iterable<RegistryAccess.RegistryEntry<?>>) access.registries()::iterator) {
                    w.write(gson.toJson(names(r)));
                    w.write("\n");
                }
            }
        }
        Files.writeString(Path.of(a[1] + ".count"), n + "\n");
        System.exit(0);
    }
}
