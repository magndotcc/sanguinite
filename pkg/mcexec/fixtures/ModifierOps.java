package mcexecfixtures;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.functions.*;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * What vanilla's item modifiers make of stacks, for `mcitem`: `ModifierOps OUT_FILE`.
 * First the facts of the scene (`tool`, `storage`, `data WHO`, `parts WHO`, `player WHO`, `resolve WHO`), then a line for each
 * case: `case`, the seed, the stack, the modifier, the stack afterwards and the random source's next number.
 */
public final class ModifierOps {
    static CommandRig rig;
    static net.minecraft.resources.RegistryOps<Tag> ops;

    static final String[] STACKS = {
        "{id:stone,count:3}", "{id:diamond_sword,components:{enchantments:{sharpness:2},damage:5}}", "{id:player_head,count:2}", "{id:barrel}", "{id:chest,components:{container:[{slot:0,item:{id:stone,count:60}},{slot:4,item:{id:egg,count:16}},{slot:9,item:{id:dirt}}]}}",
        "{id:bundle,components:{bundle_contents:[{id:stone,count:10},{id:egg,count:2}]}}", "{id:bundle}", "{id:crossbow,components:{charged_projectiles:[{id:arrow},{id:firework_rocket}]}}", "{id:white_banner,components:{banner_patterns:[{pattern:cross,color:red}]}}", "{id:red_banner}",
        "{id:written_book,components:{written_book_content:{title:\"T\",author:\"A\",generation:1,pages:[\"one\",{text:\"two\",color:red},\"three\"]}}}", "{id:written_book}", "{id:writable_book,components:{writable_book_content:{pages:[\"one\",\"two\",\"three\"]}}}", "{id:writable_book}",
        "{id:firework_star,components:{firework_explosion:{shape:star,colors:[I;1,2],fade_colors:[I;3],has_trail:1b}}}", "{id:firework_star}", "{id:firework_rocket,components:{fireworks:{flight_duration:2,explosions:[{shape:star},{shape:burst,colors:[I;7]}]}}}", "{id:firework_rocket,count:64}",
        "{id:stick,components:{custom_data:{a:1b,b:{c:[1,2],d:\"x\"},l:[1,2]},lore:[\"l1\",{text:\"l2\",italic:0b}],custom_name:\"named\"}}", "{id:stick,components:{custom_model_data:{floats:[1f,2f],flags:[1b,0b],strings:[\"s\"],colors:[I;5,6,7]},tooltip_display:{hide_tooltip:1b,hidden_components:[lore,damage]}}}",
        "{id:iron_chestplate,components:{attribute_modifiers:[{type:armor,id:\"a:b\",amount:2d,operation:add_value,slot:chest},{type:armor,id:\"a:c\",amount:1d,operation:add_multiplied_base}]}}", "{id:iron_chestplate}", "{id:stick,components:{\"!lore\":{},\"!attribute_modifiers\":{}}}", "{id:splash_potion}",
    };
    static final String[] NUMBERS = {"2", "2.5f", "{type:uniform,min:1,max:5}", "-1", "{type:uniform,min:-2f,max:3f}"}, WHOLE = {"3", "{type:uniform,min:1,max:9}", "-1", "16711680"};
    static final String[] MODES = {"mode:append", "mode:replace_all", "mode:insert", "mode:insert,offset:1", "mode:insert,offset:9", "mode:replace_section", "mode:replace_section,offset:1", "mode:replace_section,offset:1,size:0", "mode:replace_section,size:2", "mode:replace_section,offset:0,size:9", "mode:replace_section,offset:7", "mode:replace_section,offset:3,size:1"};
    static final String[] WHO = {"this", "attacker", "direct_attacker", "attacking_player", "target_entity", "interacting_entity"};
    static final String[] TEXTS = {"\"x\"", "{text:\"y\",color:gold}", "{selector:\"@s\"}", "{score:{name:\"@s\",objective:\"o\"}}", "{nbt:\"n\",storage:\"a:s\"}", "{nbt:\"CustomName\",entity:\"@e[type=pig]\"}", "[\"p\",{selector:\"@s\"}]", "{translate:\"a.b\",with:[1b,{selector:\"@s\"}]}"};
    static final String[] INNER = {"{type:set_count,count:70}", "{type:set_count,count:{type:uniform,min:0,max:40},add:1b}", "{type:discard}", "{type:set_item,item:egg}", "[{type:set_item,item:bow},{type:set_damage,damage:{type:uniform,min:0f,max:1f}}]", "{type:set_name,name:\"in\"}", "{type:set_components,components:{max_stack_size:5}}"};
    static final String[] ENTRIES = {"[]", "[{type:item,name:stone}]", "[{type:item,name:stone,modifier:{type:set_count,count:100}}]", "[{type:item,name:egg,modifier:{type:set_count,count:{type:uniform,min:1,max:40}}},{type:item,name:shulker_box},{type:item,name:diamond_sword,modifier:{type:set_damage,damage:{type:uniform,min:0f,max:1f}}}]",
        "[{type:tag,items:\"#minecraft:coals\"},{type:tag,items:\"#minecraft:coals\",expand:1b}]", "[{type:empty},{type:item,name:dirt}]", "[{type:alternatives,children:[{type:item,name:dirt,condition:{type:random_chance,chance:0.5f}},{type:item,name:sand}]}]", "[{type:group,modifier:{type:set_count,count:2,add:1b},children:[{type:item,name:dirt},{type:item,name:sand}]}]",
        "[{type:loot_table,value:\"minecraft:chests/simple_dungeon\"}]", "[{type:loot_table,value:{pools:[{rolls:3,entries:[{type:item,name:dirt},{type:item,name:sand,weight:3}]}]}}]", "[{type:item,name:dirt,weight:0},{type:item,name:sand,weight:-3}]"};
    static final String[] SOURCES = {"{type:storage,source:\"a:s\"}", "{type:storage,source:\"a:none\"}", "block_entity", "{type:context,target:this}"};
    static final String[] PATHS = {"n", "c.x", "l[]", "l[0]", "none", "{}", "s", "Items[0]", "Items[].id", "CustomName", "Health"}, TARGETS = {"n", "a", "b.c", "b", "l", "l[0]", "new.deep", "{}", "l[]", "b.c[1]"};

    static List<String> modifiers(Random r) {
        List<String> all = new ArrayList<>();
        for (String i : List.of("stone", "bow", "player_head", "shulker_box", "written_book", "iron_chestplate")) all.add("{type:set_item,item:" + i + "}");
        for (String t : List.of("{a:2b,z:[1L]}", "{}", "\"{a:3s,b:{e:1f}}\"", "{b:{c:{q:1}}}")) all.add("{type:set_custom_data,tag:" + t + "}");
        for (String w : WHO) { all.add("{type:copy_name,source:" + w + "}"); all.add("{type:fill_player_head,entity:" + w + "}"); }
        all.add("{type:copy_name,source:block_entity}");
        for (String c : List.of("container", "bundle_contents", "charged_projectiles")) {
            for (String i : INNER) all.add("{type:modify_contents,component:" + c + ",modifier:" + i + "}");
            for (String e : ENTRIES) all.add("{type:set_contents,component:" + c + ",entries:" + e + "}");
        }
        for (String t : List.of("chests/simple_dungeon", "blocks/stone")) for (String s : List.of("", ",seed:5L", ",seed:-9223372036854775808L", ",seed:0")) all.add("{type:set_loot_table,loot_table_id:\"" + t + "\"" + s + "}");
        for (String m : MODES) {
            all.add("{type:set_lore,lore:[\"a\",{text:\"b\",bold:1b}]," + m + "}");
            all.add("{type:set_lore,lore:[]," + m + "}");
            for (String p : List.of("[\"p\",\"q\"]", "[{raw:\"r\",filtered:\"f\"}]", "[]")) { all.add("{type:set_writable_book_pages,pages:" + p + "," + m + "}"); all.add("{type:set_written_book_pages,pages:" + p + "," + m + "}"); }
            all.add("{type:set_written_book_pages,pages:[{text:\"c\",color:blue},[\"d\",{selector:\"@s\"}]]," + m + "}");
            all.add("{type:set_fireworks,explosions:{values:[{shape:large_ball,colors:[I;9],has_twinkle:1b},{shape:creeper}]," + m + "}}");
            all.add("{type:set_custom_model_data,floats:{values:[" + NUMBERS[2] + ",1.5f]," + m + "},colors:{values:[" + WHOLE[1] + ",[1f,0f,0.5f],7]," + m + "},flags:{values:[1b,1b]," + m + "},strings:{values:[\"u\",\"v\"]," + m + "}}");
        }
        for (String t : TEXTS) for (String w : List.of("", ",entity:this", ",entity:attacker", ",entity:target_entity")) {
            all.add("{type:set_lore,mode:append,lore:[" + t + ",\"end\"]" + w + "}");
            all.add("{type:set_name,name:" + t + w + "}");
            all.add("{type:set_name,target:item_name,name:" + t + w + "}");
        }
        all.add("{type:set_name}"); all.add("{type:set_name,entity:this}");
        all.add("{type:set_fireworks,flight_duration:3}"); all.add("{type:set_fireworks,flight_duration:255}"); all.add("{type:set_fireworks}"); all.add("{type:set_custom_model_data}");
        for (String s : List.of("", ",shape:burst", ",colors:[I;4,5]", ",fade_colors:[I;6]", ",trail:1b", ",trail:0b,twinkle:1b", ",shape:star,colors:[],fade_colors:[1,2],trail:1b,twinkle:0b")) all.add("{type:set_firework_explosion" + s + "}");
        for (String s : List.of("", ",title:\"N\"", ",author:\"me\"", ",generation:3", ",title:{raw:\"r\",filtered:\"f\"},author:\"\",generation:0")) all.add("{type:set_book_cover" + s + "}");
        for (String s : List.of("[]", "[{pattern:cross,color:blue}]", "[{pattern:creeper,color:lime},{pattern:border,color:black}]")) for (String b : List.of("0b", "1b")) all.add("{type:set_banner_pattern,patterns:" + s + ",append:" + b + "}");
        for (String s : List.of("lore:0b", "lore:1b", "damage:0b,lore:0b,enchantments:0b", "damage:1b,unbreakable:0b", "custom_name:0b,trim:0b,dyed_color:0b,rarity:0b,food:0b", "")) all.add("{type:toggle_tooltips,toggles:{" + s + "}}");
        for (int i = 0; i < 40; i++) {
            StringBuilder m = new StringBuilder();
            for (int k = 0; k <= r.nextInt(3); k++) m.append(k == 0 ? "" : ",").append("{id:\"").append(pick(r, "a:b", "a:c", "x")).append("\",attribute:").append(pick(r, "armor", "attack_damage", "max_health")).append(",operation:").append(pick(r, "add_value", "add_multiplied_base", "add_multiplied_total"))
                .append(",amount:").append(pick(r, NUMBERS)).append(",slot:").append(pick(r, "chest", "any", "[mainhand,offhand]", "[head,legs,feet]", "armor")).append("}");
            all.add("{type:set_attributes,modifiers:[" + m + "]" + pick(r, "", ",replace:0b", ",replace:1b") + "}");
        }
        for (int i = 0; i < 220; i++) {
            StringBuilder o = new StringBuilder();
            for (int k = 0; k <= r.nextInt(3); k++) o.append(k == 0 ? "" : ",").append("{source:\"").append(pick(r, PATHS)).append("\",target:\"").append(pick(r, TARGETS)).append("\",op:").append(pick(r, "replace", "append", "merge")).append("}");
            all.add("{type:copy_custom_data,source:" + pick(r, SOURCES) + ",ops:[" + o + "]}");
        }
        for (String s : List.of("this", "attacker", "target_entity", "block_entity", "tool")) for (String f : List.of("", ",include:[custom_name,container,damage]", ",exclude:[custom_name,lore]", ",include:[custom_name,lore,enchantments],exclude:[lore]")) all.add("{type:copy_components,source:" + s + f + "}");
        return all;
    }
    static String pick(Random r, String... of) { return of[r.nextInt(of.length)]; }

    static String hex(ItemStack s) {
        var b = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), rig.access);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(b, s);
        byte[] x = new byte[b.readableBytes()];
        b.readBytes(x);
        return HexFormat.of().formatHex(x);
    }
    static Tag parse(String s) throws Exception { return TagParser.create(NbtOps.INSTANCE).parseFully(s); }

    @SuppressWarnings("unchecked") public static void main(String[] a) throws Exception {
        PrintStream err = new PrintStream(new FileOutputStream(FileDescriptor.err), true);
        int refused = 0, thrown = 0, n = 0;
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0]), StandardCharsets.UTF_8))) {
            rig = new CommandRig(Path.of("files"));
            rig.reset(1);
            ops = rig.access.createSerializationContext(NbtOps.INSTANCE);
            Entity alice = rig.player("Alice", 0, 1.5, 0, 2.5, 30, 10, GameType.SURVIVAL);
            Entity pig = rig.entity("minecraft:pig", 0, 4.5, 0, 4.5, "{CustomName:{text:\"Pig\",color:red},Health:7f,data:{q:1}}"), cow = rig.entity("minecraft:cow", 0, 5.5, 0, 4.5, "{}");
            BlockPos at = new BlockPos(1, 0, 5);
            rig.levels.get(0).write(at, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
            var box = rig.levels.get(0).getBlockEntity(at);
            box.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, rig.access, TagParser.parseCompoundFully("{CustomName:\"Box\",Items:[{Slot:2b,id:stone,count:3},{Slot:5b,id:egg}],components:{lore:[\"bl\"]}}")));
            var source = rig.server.createCommandSourceStack(rig.server.overworld());
            for (String c : List.of("data merge storage a:s {n:4s,c:{x:1b,y:{z:2}},l:[1,2,3],s:\"abc\"}", "scoreboard objectives add o dummy", "scoreboard players set Alice o 7", "scoreboard players set @e[type=pig] o 9")) rig.commands.performPrefixedCommand(source, c);
            ItemStack tool = ItemStack.CODEC.parse(ops, parse("{id:diamond_pickaxe,components:{damage:3,custom_name:\"tool\",lore:[\"tl\"],enchantments:{fortune:2}}}")).getOrThrow();
            Map<String, Entity> who = new LinkedHashMap<>();
            who.put("this", pig); who.put("attacker", alice); who.put("direct_attacker", cow); who.put("attacking_player", alice);
            out.println("tool\t" + hex(tool));
            out.println("storage\ta:s\t" + Watch.nbt(rig.server.getCommandStorage().get(net.minecraft.resources.Identifier.parse("a:s"))));
            out.println("data\tblock_entity\t" + Watch.nbt(box.saveWithFullMetadata(rig.access)));
            ItemStack parts = new ItemStack(Items.STICK);
            parts.applyComponents(box.collectComponents());
            out.println("parts\tblock_entity\t" + hex(parts));
            for (var e : who.entrySet()) {
                out.println("data\t" + e.getKey() + "\t" + Watch.nbt(net.minecraft.advancements.predicates.NbtPredicate.getEntityTagToCompare(e.getValue())));
                parts = new ItemStack(Items.STICK);
                for (var t : BuiltInRegistries.DATA_COMPONENT_TYPE) { TypedDataComponent<?> v = e.getValue().getTyped(t); if (v != null) parts.set(v); }
                out.println("parts\t" + e.getKey() + "\t" + hex(parts));
                if (e.getValue() instanceof net.minecraft.world.entity.player.Player p) {
                    ItemStack head = new ItemStack(Items.PLAYER_HEAD);
                    head.set(DataComponents.PROFILE, net.minecraft.world.item.component.ResolvableProfile.createResolved(p.getGameProfile()));
                    out.println("player\t" + e.getKey() + "\t" + hex(head));
                }
                for (String t : TEXTS) {
                    var text = ComponentSerialization.CODEC.parse(ops, parse(t)).getOrThrow();
                    try {
                        var made = net.minecraft.network.chat.ComponentUtils.resolve(net.minecraft.network.chat.ResolutionContext.create(e.getValue().createCommandSourceStackForNameResolution(rig.levels.get(0)).withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER)), text);
                        out.println("resolve\t" + e.getKey() + "\t" + Watch.nbt(ComponentSerialization.CODEC.encodeStart(ops, text).getOrThrow()) + "\t" + Watch.nbt(ComponentSerialization.CODEC.encodeStart(ops, made).getOrThrow()));
                    } catch (com.mojang.brigadier.exceptions.CommandSyntaxException x) { }
                }
            }
            var set = new ContextKeySet.Builder().required(LootContextParams.ORIGIN).required(LootContextParams.THIS_ENTITY).required(LootContextParams.ATTACKING_ENTITY).required(LootContextParams.DIRECT_ATTACKING_ENTITY).required(LootContextParams.LAST_DAMAGE_PLAYER).required(LootContextParams.BLOCK_ENTITY).required(LootContextParams.TOOL).build();
            LootParams given = new LootParams.Builder(rig.levels.get(0)).withParameter(LootContextParams.ORIGIN, new net.minecraft.world.phys.Vec3(0.5, 0, 0.5)).withParameter(LootContextParams.THIS_ENTITY, pig).withParameter(LootContextParams.ATTACKING_ENTITY, alice)
                .withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, cow).withParameter(LootContextParams.LAST_DAMAGE_PLAYER, (net.minecraft.world.entity.player.Player) alice).withParameter(LootContextParams.BLOCK_ENTITY, box).withParameter(LootContextParams.TOOL, tool).create(set);
            Random r = new Random(26_4_1);
            List<String> all = modifiers(r);
            for (int i = 0; i < 600; i++) all.add("[" + all.get(r.nextInt(all.size())) + "," + all.get(r.nextInt(all.size())) + "]");
            for (String m : all) {
                var read = LootItemFunctions.CODEC.parse(ops, parse(m));
                if (read.isError()) { refused++; err.println("refused " + m + " " + read.error().get().message()); continue; }
                for (int k = 0; k < (m.startsWith("[") ? 4 : STACKS.length); k++) {
                    ItemStack in = ItemStack.CODEC.parse(ops, parse(STACKS[m.startsWith("[") ? r.nextInt(STACKS.length) : k])).getOrThrow();
                    long seed = r.nextLong();
                    RandomSource rand = RandomSource.create(seed);
                    String before = hex(in);
                    try {
                        ItemStack made = read.getOrThrow().value().apply(in, new LootContext.Builder(given).withOptionalRandomSource(rand).create(Optional.empty()));
                        out.println("case\t" + seed + "\t" + before + "\t" + m + "\t" + hex(made) + "\t" + rand.nextInt());
                        n++;
                    } catch (RuntimeException x) { thrown++; err.println("thrown " + STACKS[k % STACKS.length] + " " + m + " " + x); }
                }
            }
        } catch (Throwable t) { t.printStackTrace(err); err.println("FAILED"); }
        err.println(n + " cases, " + refused + " refused by the codec, " + thrown + " thrown");
        Runtime.getRuntime().halt(0);
    }
}
