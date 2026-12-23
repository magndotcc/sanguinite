import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ContextChain;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.Message;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseBox;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.arguments.ValidationWrapper;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.*;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.flag.FeatureFlags;

/** Generates mccommand conformance fixtures from vanilla 26.4.1 and checks them against Calcite hashes. */
public class ConformanceOracle {
    static Field parseResultsField;
    static ParseBox parseBox;
    static HolderLookup.Provider registries;

    static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') b.append("\\\\");
            else if (c == '\t') b.append("\\t");
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else b.append(c);
        }
        return b.toString();
    }

    static void jsonString(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') b.append("\\\"");
            else if (c == '\\') b.append("\\\\");
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else if (c == '\b') b.append("\\b");
            else if (c == '\f') b.append("\\f");
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        b.append('"');
    }

    static void writeRangeArray(StringBuilder b, JsonArray arr) {
        b.append('[');
        for (int i = 0; i < arr.size(); i++) {
            if (i > 0) b.append(',');
            writeCanonical(b, arr.get(i));
        }
        b.append(']');
    }

    // canonical JSON for the command_parse output shape
    static void writeCanonical(StringBuilder b, JsonElement e) {
        if (e == null || e.isJsonNull()) { b.append("null"); return; }
        if (e.isJsonPrimitive()) {
            var p = e.getAsJsonPrimitive();
            if (p.isString()) jsonString(b, p.getAsString());
            else b.append(p.toString());
            return;
        }
        if (e.isJsonArray()) writeRangeArray(b, e.getAsJsonArray());
        if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            List<String> keys = new ArrayList<>(o.keySet());
            Collections.sort(keys);
            b.append('{');
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) b.append(',');
                jsonString(b, keys.get(i));
                b.append(':');
                writeCanonical(b, o.get(keys.get(i)));
            }
            b.append('}');
        }
    }

    static String hex(byte[] d) {
        return HexFormat.of().formatHex(d);
    }

    static String digest(JsonObject output, byte[] blob) throws Exception {
        StringBuilder b = new StringBuilder();
        writeCanonical(b, output);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(b.toString().getBytes(StandardCharsets.UTF_8));
        if (blob != null) {
            long n = blob.length;
            byte[] len = new byte[8];
            for (int i = 0; i < 8; i++) len[i] = (byte) (n >>> (56 - 8 * i));
            md.update(len);
            md.update(blob);
        }
        return hex(md.digest());
    }

    static String argText(Object o) {
        if (o instanceof Component c) {
            ComponentContents contents = c.getContents();
            if (contents instanceof PlainTextContents p) return p.text();
            if (contents instanceof TranslatableContents t) return t.getKey();
            return String.valueOf(o);
        }
        return String.valueOf(o);
    }

    static class Out {
        String category, id, input, key = "", contexts = "";
        int level, cursor, errorCursor = -1, argc = 0;
        String[] args = new String[4];
        boolean ok;
        String hash;
    }

    static Out runCase(String category, String id, JsonObject in) throws Exception {
        String text = in.get("input").getAsString();
        int level = in.get("level").getAsInt();
        ParseContext ctx = new ParseContext.Simple(
                LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level)),
                registries, FeatureFlags.REGISTRY.allFlags(), ValidationWrapper.Provider.IMMEDIATE);
        ParseBox.Result parsed = parseBox.parse(text, ctx);
        ParseResults<ParseContext> parse = (ParseResults<ParseContext>) parseResultsField.get(parsed);
        JsonArray contexts = new JsonArray();
        StringBuilder cs = new StringBuilder();
        boolean firstCtx = true;
        for (CommandContextBuilder<ParseContext> c = parse.getContext(); c != null; c = c.getChild()) {
            JsonObject co = new JsonObject();
            JsonArray nodes = new JsonArray();
            if (!firstCtx) cs.append(';');
            firstCtx = false;
            if (c.getCommand() != null) cs.append('1'); else cs.append('0');
            cs.append('|');
            boolean first = true;
            for (ParsedCommandNode<ParseContext> node : c.getNodes()) {
                JsonArray x = new JsonArray();
                x.add(node.getNode().getName());
                x.add(node.getRange().getStart());
                x.add(node.getRange().getEnd());
                nodes.add(x);
                if (!first) cs.append('~'); first = false;
                cs.append(node.getNode().getName()).append(',').append(node.getRange().getStart()).append(',').append(node.getRange().getEnd());
            }
            cs.append('|');
            JsonArray arguments = new JsonArray();
            first = true;
            for (Map.Entry<String, ParsedArgument<ParseContext, ?>> a : c.getArguments().entrySet()) {
                JsonArray x = new JsonArray();
                x.add(a.getKey()); x.add(a.getValue().getRange().getStart()); x.add(a.getValue().getRange().getEnd());
                arguments.add(x);
                if (!first) cs.append('~'); first = false;
                cs.append(a.getKey()).append(',').append(a.getValue().getRange().getStart()).append(',').append(a.getValue().getRange().getEnd());
            }
            co.add("nodes", nodes); co.add("arguments", arguments); co.addProperty("command", c.getCommand() != null);
            contexts.add(co);
        }
        JsonObject output = new JsonObject();
        output.add("contexts", contexts);
        output.addProperty("cursor", parse.getReader().getCursor());
        CommandSyntaxException error = Commands.getParseException(parse);
        if (error == null && ContextChain.tryFlatten(parse.getContext().build(text)).isEmpty()) {
            error = CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().createWithContext(parse.getReader());
        }
        byte[] blob = null;
        Out o = new Out();
        o.category = category; o.id = id; o.input = text; o.level = level; o.cursor = parse.getReader().getCursor(); o.contexts = cs.toString();
        if (error == null) {
            output.add("error", JsonNull.INSTANCE);
            o.ok = true;
        } else {
            JsonObject failed = new JsonObject();
            failed.addProperty("cursor", error.getCursor());
            output.add("error", failed);
            o.ok = false; o.errorCursor = error.getCursor();
            Message raw = error.getRawMessage();
            Component comp = raw instanceof Component ? (Component) raw : Component.literal(raw.getString());
            if (comp.getContents() instanceof TranslatableContents t) {
                o.key = t.getKey();
                Object[] as = t.getArgs();
                o.argc = Math.min(as.length, 4);
                for (int i = 0; i < o.argc; i++) o.args[i] = argText(as[i]);
            } else if (comp.getContents() instanceof PlainTextContents p) {
                o.key = p.text();
            } else {
                o.key = comp.getString();
            }
            Tag msg = ComponentSerialization.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), ComponentUtils.fromMessage(raw)).getOrThrow();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            NbtIo.writeAnyTag(msg, new DataOutputStream(bo));
            blob = bo.toByteArray();
        }
        o.hash = digest(output, blob);
        if (id.equals("root-advancement-0")) {
            StringBuilder dbg = new StringBuilder(); writeCanonical(dbg, output);
            System.err.println("DBG canon=" + dbg + " blob=" + (blob == null ? "null" : hex(blob)));
        }
        return o;
    }

    public static void main(String[] args) throws Exception {
        String casesDir = args[0];
        String expectedFile = args[1];
        String outDir = args[2];
        int shards = Integer.parseInt(args[3]);
        parseResultsField = ParseBox.Result.class.getDeclaredField("parseResults");
        parseResultsField.setAccessible(true);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        registries = VanillaRegistries.createWorldLookup();
        parseBox = Commands.createVanilla(Commands.CommandSelection.DEDICATED, Commands.createValidationContext()).parseBox();

        JsonObject expected = JsonParser.parseString(Files.readString(Path.of(expectedFile))).getAsJsonObject();
        JsonObject hashes = expected.getAsJsonObject("hashes");
        List<Out> outs = new ArrayList<>();
        int checked = 0, mismatches = 0, skipped = 0;
        for (String fname : new String[]{"generated.json", "tags.json"}) {
            Path p = Path.of(casesDir, fname);
            if (!Files.exists(p)) continue;
            JsonObject root = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
            for (JsonElement ce : root.getAsJsonArray("cases")) {
                JsonObject c = ce.getAsJsonObject();
                String id = c.get("id").getAsString();
                String cat = id.contains("-") ? id.substring(0, id.indexOf('-')) : id;
                if (fname.equals("tags.json")) cat = "tag";
                JsonElement h = hashes.get(id);
                if (h == null) { skipped++; continue; }
                Out o = runCase(cat, id, c.getAsJsonObject("input"));
                checked++;
                if (!o.hash.equals(h.getAsString())) {
                    mismatches++;
                    if (mismatches <= 2) {
            StringBuilder db = new StringBuilder(); JsonObject dbg = new JsonObject();
            System.err.println("HASH MISMATCH " + id + " expected=" + h.getAsString() + " got=" + o.hash + " input=" + o.input + " ctx=" + o.contexts + " key=" + o.key + " ok=" + o.ok);
        }
                }
                outs.add(o);
            }
        }
        System.err.println("checked=" + checked + " mismatches=" + mismatches + " skipped=" + skipped);
        Files.createDirectories(Path.of(outDir, "shards"));
        BufferedWriter[] ws = new BufferedWriter[shards];
        for (int i = 0; i < shards; i++) ws[i] = Files.newBufferedWriter(Path.of(outDir, "shards", "shard_" + i + ".tsv"), StandardCharsets.UTF_8);
        // round-robin keeps categories spread across shards
        for (int i = 0; i < outs.size(); i++) {
            Out o = outs.get(i);
            StringBuilder b = new StringBuilder();
            b.append(esc(o.category)).append('\t').append(esc(o.id)).append('\t').append(o.level).append('\t')
             .append(esc(o.input)).append('\t').append(o.cursor).append('\t').append(o.errorCursor).append('\t')
             .append(esc(o.ok ? "" : o.key)).append('\t').append(o.argc);
            for (int k = 0; k < 4; k++) b.append('\t').append(esc(o.argc > k ? o.args[k] : ""));
            b.append('\t').append(esc(o.contexts)).append('\n');
            BufferedWriter w = ws[i % shards];
            w.write(b.toString());
        }
        for (BufferedWriter w : ws) w.close();
        if (mismatches > 0) System.exit(1);
    }
}
