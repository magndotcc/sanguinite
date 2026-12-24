import com.google.gson.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.arguments.ValidationWrapper;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.context.ContextKeySet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.*;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

// Records which loot vanilla's commands take where (ValidationWrapper.Provider.IMMEDIATE), as names and written out:
//
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" FitCases.java SCRATCH OUT SEED
//
// The first line of OUT holds the pack's files, as in cases.json. Then a line each has [registry, value as SNBT, the
// context's number, the answer]: "ok", "bad" and the line logged, or "error" and why the value can't be read.
public class FitCases {
    static final List<String> LOGS = Collections.synchronizedList(new ArrayList<>());
    static final String PACK = """
        {"a/a/predicate/tool.json": {"type": "match_tool", "predicate": {"items": "stone"}},
         "a/a/predicate/killed.json": {"type": "killed_by_player"},
         "a/a/predicate/chance.json": {"type": "random_chance", "chance": 0.5},
         "a/a/predicate/both.json": {"type": "all_of", "terms": ["a:tool", {"type": "inverted", "term": "a:killed"}]},
         "a/a/predicate/tagged.json": {"type": "any_of", "terms": "#a:some"},
         "a/a/tags/predicate/some.json": {"values": ["a:tool", "a:chance"]},
         "a/a/predicate/attacker.json": {"type": "entity_properties", "entity": "attacker", "predicate": {}},
         "a/a/predicate/level.json": {"type": "random_chance_with_enchanted_bonus", "enchantment": "looting", "unenchanted_chance": 0.1, "enchanted_chance": {"type": "linear", "base": 0.2, "per_level_above_first": 0.1}},
         "a/a/item_modifier/count.json": {"type": "set_count", "count": 5, "condition": "a:tool"},
         "a/a/item_modifier/several.json": {"type": "sequence", "functions": ["a:count", {"type": "furnace_smelt"}, {"type": "enchanted_count_increase", "enchantment": "looting", "count": 1}]},
         "a/a/item_modifier/explosion.json": {"type": "explosion_decay"},
         "a/a/slot_source/plain.json": {"type": "group", "terms": [{"type": "slot_range", "slots": "container.*"}]},
         "a/a/slot_source/some.json": {"type": "group", "terms": "#a:two"},
         "a/a/tags/slot_source/two.json": {"values": ["a:plain"]},
         "a/a/context_int_provider/n.json": {"type": "uniform", "min": 0, "max": 3},
         "a/a/context_float_provider/f.json": {"type": "uniform", "min": 0, "max": {"type": "from_int", "input": "a:n"}},
         "a/a/loot_table/fish.json": {"type": "fishing", "pools": [{"rolls": "a:n", "condition": "a:both", "modifier": "a:count", "entries": [{"type": "loot_table", "value": "a:block"}]}]},
         "a/a/loot_table/block.json": {"type": "generic", "pools": [{"rolls": 1, "condition": {"type": "match_block", "blocks": "furnace", "state": {"lit": "true"}}, "entries": [{"type": "item", "name": "stone", "modifier": "a:explosion"}]}]},
         "a/a/loot_table/free.json": {"pools": [{"rolls": 1, "entries": [{"type": "item", "name": "stone", "condition": "a:chance"}]}]},
         "a/a/loot_table/warned.json": {"type": "chest", "pools": [{"rolls": 1, "entries": [{"type": "group", "children": []}]}]}}
        """;
    // Values written out, by registry; `%` stands for a name in it.
    static final Map<String, String[]> INLINE = Map.of(
        "loot_table", new String[] {"{pools:[{rolls:1,entries:[{type:\"item\",name:\"stone\",modifier:%M}]}]}", "{pools:[{rolls:%N,condition:%P,entries:[{type:\"loot_table\",value:%T}]}]}", "{pools:[{rolls:1}]}", "{type:\"chest\"}", "{}", "{pools:3}", "{pools:[{rolls:1,entries:[{type:\"loot_table\",value:{pools:[{rolls:%N,condition:%P,entries:[]}]}}]}]}"},
        "predicate", new String[] {"{type:\"inverted\",term:%P}", "[%P,%P]", "{type:\"any_of\",terms:[%P,%P]}", "{type:\"weather_check\",raining:1b}", "{type:\"nope\"}", "{type:\"int_value_check\",value:%N,test:{min:1}}", "{type:\"damage_source_properties\"}", "{}", "{type:\"reference\"}"},
        "item_modifier", new String[] {"{type:\"set_count\",count:%N,condition:%P}", "[%M,%M]", "{type:\"filtered\",item_filter:{items:\"dirt\"},on_pass:%M}", "{type:\"copy_name\",source:\"attacker\"}", "{type:\"set_count\"}", "{type:\"set_contents\",component:\"container\",entries:[{type:\"loot_table\",value:%T}]}"},
        "slot_source", new String[] {"{type:\"group\",terms:[%S]}", "{type:\"slot_range\",slots:\"weapon.mainhand\"}", "{type:\"filtered\",slot_source:%S,item_filter:{items:\"stone\"}}", "{type:\"slot_range\",slots:\"x\"}", "[%S,{type:\"slot_range\",slots:\"armor.*\"}]", "{type:\"slot_range\",source:\"this\",slots:\"armor.head\"}"},
        "context_int_provider", new String[] {"3", "%N", "{type:\"uniform\",min:%N,max:9}", "{type:\"score\",target:\"this\",score:\"x\"}", "\"x y\"", "{type:\"nope\"}"},
        "context_float_provider", new String[] {"3.5f", "{type:\"from_int\",input:%N}", "{type:\"mul\",inputs:[2,%F]}", "{type:\"mul\"}", "{type:\"enchantment_level\",amount:{type:\"linear\",base:1,per_level_above_first:1}}"});

    static Random r;
    static String some(String s) {
        return s.replaceAll("%M", quote("a:count", "a:several", "a:explosion", "minecraft:none")).replaceAll("%N", r.nextBoolean() ? "2" : quote("a:n")).replaceAll("%F", quote("a:f"))
            .replaceAll("%P", quote("a:tool", "a:killed", "a:both", "a:tagged", "a:attacker", "a:level", "a:chance", "a:none")).replaceAll("%T", quote("a:fish", "a:block", "a:free", "blocks/stone", "chests/simple_dungeon", "a:none", "a:warned")).replaceAll("%S", quote("a:plain", "a:some"));
    }
    static String quote(String... of) { return "\"" + of[r.nextInt(of.length)] + "\""; }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static String fits(Holder h, ContextKeySet set) {
        LOGS.clear();
        try { ValidationWrapper.Provider.IMMEDIATE.getOrCreate(h, set); return "ok"; }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { return "bad" + String.join("\n", LOGS); }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        r = new Random(Long.parseLong(args[2]));
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        var appender = new AbstractAppender("cases", null, null, true, Property.EMPTY_ARRAY) {
            public void append(LogEvent e) { LOGS.add(e.getLevel() + " " + e.getMessage().getFormattedMessage()); }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, org.apache.logging.log4j.Level.INFO, null);
        context.updateLoggers();
        Path datapacks = Path.of(args[0]).resolve("datapacks");
        JsonObject pack = JsonParser.parseString(PACK).getAsJsonObject();
        LoadCases.write(datapacks, pack);
        LoadCases.State s = LoadCases.start(datapacks);
        HolderLookup.Provider lookup = s.resources().fullRegistries().lookup();
        var ops = lookup.createSerializationContext(NbtOps.INSTANCE);
        List<ContextKeySet> sets = new ArrayList<>();
        BuiltInRegistries.CONTEXT_KEY_SET.forEach(sets::add);
        int n = 0;
        Map<String, Integer> kinds = new TreeMap<>();
        try (BufferedWriter out = Files.newBufferedWriter(Path.of(args[1]))) {
            out.write(pack.toString()); out.newLine();
            for (var data : net.minecraft.resources.RegistryDataLoader.RELOADABLE_REGISTRIES) {
                String kind = data.key().identifier().getPath();
                if (!INLINE.containsKey(kind)) continue;
                HolderLookup.RegistryLookup reg = lookup.lookupOrThrow((ResourceKey) data.key());
                List<Object[]> todo = new ArrayList<>();
                for (Object o : reg.listElements().toList()) {
                    Holder.Reference h = (Holder.Reference) o;
                    boolean own = h.key().identifier().getNamespace().equals("a");
                    for (int i = 0; i < sets.size(); i++) if (own || r.nextInt(12) == 0) todo.add(new Object[] {StringTag.valueOf(h.key().identifier().toString()), h, i});
                }
                // The commands' own, which take lists where a pack's file may not be one.
                com.mojang.serialization.Codec direct = switch (kind) {
                    case "item_modifier" -> net.minecraft.world.level.storage.loot.functions.LootItemFunctions.DIRECT_CODEC;
                    case "slot_source" -> net.minecraft.world.item.slot.SlotSources.DIRECT_CODEC;
                    default -> data.elementCodec();
                };
                for (int k = 0; k < 700; k++) {
                    Tag t = TagParser.create(NbtOps.INSTANCE).parseFully(some(INLINE.get(kind)[r.nextInt(INLINE.get(kind).length)]));
                    // As ResourceOrIdArgument has it: a text is a name.
                    if (t instanceof StringTag) continue;
                    com.mojang.serialization.DataResult<?> read = direct.parse(ops, t);
                    todo.add(new Object[] {t, read.isSuccess() ? Holder.direct(read.getOrThrow()) : read.error().get().message(), r.nextInt(sets.size())});
                }
                for (Object[] c : todo) {
                    JsonArray row = new JsonArray();
                    String answer = c[1] instanceof Holder h ? fits(h, sets.get((int) c[2])) : "error" + c[1];
                    row.add("minecraft:" + kind); row.add(c[0].toString()); row.add((int) c[2]); row.add(answer);
                    out.write(row.toString()); out.newLine();
                    n++;
                    kinds.merge(kind + " " + answer.substring(0, 2), 1, Integer::sum);
                }
            }
        }
        System.err.println("fits: " + n + " " + kinds);
        System.exit(0);
    }
}
