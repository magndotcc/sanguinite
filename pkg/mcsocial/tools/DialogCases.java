import io.netty.buffer.*;
import java.io.BufferedWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dialog.*;

/**
 * Dialogs as `/dialog show` sends them: args OUT COUNT SEED. A line has the dialog as it was written, in NBT, and the
 * packet's bytes or the error, between a tab.
 */
public class DialogCases {
    static Random r;
    static String pick(String... of) { return of[r.nextInt(of.length)]; }
    static String text() { return pick("\"a\"", "\"\"", "{text:\"b\",color:\"red\"}", "{translate:\"gui.ok\"}", "[\"a\",{text:\"b\",bold:1b}]", "{text:\"c\",hover_event:{action:\"show_text\",value:\"h\"}}", "\"\u00e9\\u0000\ud83d\ude00\"", "{text:\"i\",hover_event:{action:\"show_item\",id:\"minecraft:stone\",count:2}}"); }
    static String action() { return pick("{type:\"run_command\",command:\"say hi\"}", "{type:\"minecraft:open_url\",url:\"https://a.b/c\"}", "{type:\"copy_to_clipboard\",value:\"v\"}", "{type:\"suggest_command\",command:\"/x\"}", "{type:\"change_page\",page:3}", "{type:\"show_dialog\",dialog:\"minecraft:server_links\"}", "{type:\"show_dialog\",dialog:" + (r.nextInt(3) == 0 ? dialog(1) : "\"quick_actions\"") + "}", "{type:\"custom\",id:\"a:b\"}", "{type:\"custom\",id:\"a:b\",payload:{x:1,y:[1b,2b],z:[I;1,2]}}", "{type:\"dynamic/run_command\",template:\"say $(a) $(b)\"}", "{type:\"dynamic/custom\",id:\"q\"}", "{type:\"dynamic/custom\",id:\"q\",additions:{k:1.5d,l:\"t\"}}", "{type:\"open_url\",url:\"nope\"}"); }
    static String button() { return "{label:" + text() + opt("tooltip:" + text()) + opt("width:" + pick("150", "1", "1024", "1025", "0", "200")) + opt("action:" + action()) + "}"; }
    static String opt(String s) { return r.nextInt(3) == 0 ? "," + s : ""; }
    static String some(java.util.function.Supplier<String> of) { StringJoiner j = new StringJoiner(",", "[", "]"); for (int n = r.nextInt(12) == 0 ? 0 : 1 + r.nextInt(3); n > 0; n--) j.add(of.get()); return j.toString(); }
    static String body() { return pick("{type:\"plain_message\",contents:" + text() + opt("width:" + pick("200", "5", "2000")) + "}", "{type:\"item\",item:{id:\"minecraft:diamond_sword\"" + opt("count:" + pick("1", "5", "0", "64")) + opt("components:{\"minecraft:damage\":5,\"minecraft:enchantment_glint_override\":1b}") + "}" + opt("description:" + text()) + opt("show_decorations:0b") + opt("show_tooltip:1b") + opt("width:16") + opt("height:" + pick("16", "257", "20")) + "}"); }
    static String input() {
        return "{key:\"" + pick("a", "b", "a_1", "a-b", "") + "\"," + pick(
            "type:\"text\",label:" + text() + opt("width:10") + opt("label_visible:0b") + opt("initial:\"abc\"") + opt("max_length:" + pick("32", "2", "0")) + opt("multiline:{" + pick("", "max_lines:3", "height:40", "max_lines:3,height:513") + "}"),
            "type:\"boolean\",label:" + text() + opt("initial:1b") + opt("on_true:\"yes\"") + opt("on_false:\"false\""),
            "type:\"single_option\",label:" + text() + opt("label_visible:1b") + opt("width:300") + ",options:" + some(() -> pick("\"x\"", "{id:\"y\"}", "{id:\"z\",display:" + text() + "}", "{id:\"w\",initial:1b}")),
            "type:\"number_range\",label:" + text() + opt("label_format:\"options.generic_value\"") + ",start:" + pick("0", "0.0f", "-5.5d") + ",end:" + pick("1", "100.0f", "-5.5d") + opt("step:" + pick("1", "0.5f", "0", "-1")) + opt("initial:" + pick("0", "0.3f", "7", "1000"))) + "}";
    }
    static String dialog(int deep) {
        String common = "title:" + text() + opt("external_title:" + text()) + opt("can_close_with_escape:" + pick("0b", "1b", "true")) + opt("pause:" + pick("0b", "1b")) + opt("after_action:\"" + pick("close", "none", "wait_for_response", "x") + "\"") + opt("body:" + pick(body(), some(DialogCases::body))) + opt("inputs:" + some(DialogCases::input));
        return "{" + common + "," + switch (r.nextInt(6)) {
            case 0 -> "type:\"notice\"" + opt("action:" + pick(button(), "{label:{translate:\"gui.ok\"}}"));
            case 1 -> "type:\"minecraft:confirmation\",yes:" + button() + ",no:" + button();
            case 2 -> "type:\"multi_action\",actions:" + some(DialogCases::button) + opt("exit_action:" + button()) + opt("columns:" + pick("1", "2", "3", "0"));
            case 3 -> "type:\"server_links\"" + opt("exit_action:" + button()) + opt("columns:3") + opt("button_width:" + pick("150", "20", "1025"));
            case 4 -> "type:\"dialog_list\",dialogs:" + pick("\"#minecraft:pause_screen_additions\"", "\"minecraft:server_links\"", "[\"quick_actions\",\"custom_options\"]", "[]", "\"#no:tag\"", "\"no:dialog\"", deep > 0 ? "[" + dialog(0) + "]" : "[]") + opt("exit_action:" + button()) + opt("button_width:20");
            default -> "type:\"" + pick("notice", "nothing", "notice", "a b") + "\"";
        } + "}";
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        r = new Random(Long.parseLong(args[2]));
        HolderLookup.Provider vanilla = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        Registry<Dialog> dialogs = new MappedRegistry<>(Registries.DIALOG, com.mojang.serialization.Lifecycle.stable());
        // In the order in which they come from vanilla's own data.
        List<Holder.Reference<Dialog>> own = vanilla.lookupOrThrow(Registries.DIALOG).listElements().sorted(Comparator.comparing(h -> h.key().identifier())).toList();
        for (var h : own) Registry.register(dialogs, h.key().identifier(), h.value());
        ((MappedRegistry<Dialog>) dialogs).bindTags(Map.of(TagKeyOf("pause_screen_additions"), List.of(), TagKeyOf("quick_actions"), List.of()));
        dialogs.freeze();
        List<Registry<?>> all = new ArrayList<>();
        BuiltInRegistries.REGISTRY.forEach(all::add);
        all.add(dialogs);
        RegistryAccess access = new RegistryAccess.ImmutableRegistryAccess(all).freeze();
        var ops = access.createSerializationContext(NbtOps.INSTANCE);
        int good = 0;
        try (BufferedWriter w = Files.newBufferedWriter(Path.of(args[0]))) {
            StringJoiner names = new StringJoiner(" ");
            for (Dialog d : dialogs) names.add(dialogs.getKey(d).toString());
            w.write(names.toString()); w.newLine();
            for (int n = 0; n < Integer.parseInt(args[1]); n++) {
                Tag t = n < own.size() ? StringTag.valueOf(own.get(n).key().identifier().toString()) : TagParser.create(NbtOps.INSTANCE).parseFully(dialog(2));
                var in = Unpooled.buffer();
                NbtIo.writeAnyTag(t, new ByteBufOutputStream(in));
                String out;
                try {
                    out = Dialog.CODEC.parse(ops, t).mapOrElse(h -> {
                        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
                        ClientboundShowDialogPacket.STREAM_CODEC.encode(b, new ClientboundShowDialogPacket(h));
                        return "ok " + ByteBufUtil.hexDump(b);
                    }, e -> "error " + e.message());
                } catch (Exception e) { out = "thrown " + e; }
                if (out.startsWith("ok")) good++;
                w.write(ByteBufUtil.hexDump(in) + "\t" + out.replace("\n", "\\n")); w.newLine();
            }
        }
        System.err.println("dialogs: " + good + " good of " + args[1]);
        System.exit(0);
    }

    static net.minecraft.tags.TagKey<Dialog> TagKeyOf(String name) { return net.minecraft.tags.TagKey.create(Registries.DIALOG, Identifier.withDefaultNamespace(name)); }
}
