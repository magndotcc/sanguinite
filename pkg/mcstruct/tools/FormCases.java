import com.google.gson.*;
import com.mojang.serialization.*;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.*;
import net.minecraft.util.valueproviders.*;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.carver.*;
import net.minecraft.world.level.levelgen.heightproviders.HeightProvider;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.placement.*;
import net.minecraft.world.level.levelgen.structure.pools.*;
import net.minecraft.world.level.levelgen.structure.pools.alias.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;

// Records what vanilla makes of biomes, carvers, structures, sets, pools and processor lists in which every field has
// every form a pack may write it in, right ones and wrong ones: numbers and each kind of int, float and height provider,
// one name, a list, a tag, an entry written out, a field left out, limits and what lies just past them.
//
//   tools/java -Xmx1g -Xss16m -XX:-OmitStackTraceInFastThrow -cp "$(cat /tmp/mc-oracle/classpath.txt)" FormCases.java OUT_DIR SEED
//
// OUT_DIR/forms.jsonl has the lines of mcpack's CodecCases.java: {"r": registry, "j": the file's text} and "o", the
// whole entry as vanilla writes it (hex), or "e", the exception that stops it.
// OUT_DIR/form_pack.jsonl is one data pack of all entries that vanilla reads and that name only what there is, which
// vanilla has loaded as a whole: {"r", "id", "j", "c": the entry as vanilla writes it, "v": what it read, in words}.
public class FormCases {
    static Random random;
    static boolean unbound;

    static final class Getter<T> implements HolderGetter<T> {
        final HolderLookup.RegistryLookup<T> known;
        final Map<ResourceKey<T>, Holder.Reference<T>> made = new HashMap<>();
        Getter(HolderLookup.RegistryLookup<T> known) { this.known = known; }
        public Optional<Holder.Reference<T>> get(ResourceKey<T> id) {
            Optional<Holder.Reference<T>> there = known.get(id);
            if (there.isEmpty()) unbound = true;
            return there.isPresent() ? there : Optional.of(made.computeIfAbsent(id, k -> Holder.Reference.createStandAlone(known, k)));
        }
        public Optional<HolderSet.Named<T>> get(TagKey<T> id) {
            Optional<HolderSet.Named<T>> there = known.get(id);
            if (there.isEmpty()) unbound = true;
            return there.isPresent() ? there : Optional.of(HolderSet.emptyNamed(known, id));
        }
        public boolean canSerialize(HolderOwner<T> owner) { return known.canSerialize(owner); }
    }

    static JsonElement j(String s) { return JsonParser.parseString(s.replace('\'', '"')); }

    static List<String> ints(int lo, int hi) {
        int mid = lo + (hi - lo) / 2;
        String span = "'min_inclusive':" + lo + ",'max_inclusive':" + hi;
        return List.of("" + lo, "" + hi, "" + (lo - 1L), "" + (hi + 1L), lo + ".9", "{'type':'constant','value':" + mid + "}", "{'type':'minecraft:constant','value':" + hi + "}",
            "{'type':'uniform'," + span + "}", "{'type':'minecraft:uniform','min_inclusive':" + mid + ",'max_inclusive':" + mid + "}", "{'type':'biased_to_bottom'," + span + "}",
            "{'type':'very_biased_to_bottom'," + span + "}", "{'type':'clamped','source':{'type':'uniform','min_inclusive':" + (lo - 3) + ",'max_inclusive':" + (hi + 3) + "}," + span + "}",
            "{'type':'clamped','source':" + mid + "," + span + "}", "{'type':'clamped','source':" + (hi + 4) + "," + span + "}",
            "{'type':'clamped_normal','mean':" + mid + ",'deviation':1.25," + span + "}", "{'type':'clamped_normal','mean':" + lo + ".5,'deviation':-2," + span + "}",
            "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':0}", "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':1}",
            "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':" + (hi - lo) + "}", "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':-2}",
            "{'type':'weighted_list','distribution':[{'data':" + lo + ",'weight':3},{'data':{'type':'uniform'," + span + "},'weight':1},{'data':" + mid + ",'weight':0}]}",
            "{'type':'weighted_list','distribution':[{'weight':80,'data':{'type':'weighted_list','distribution':[{'data':" + hi + ",'weight':1}]}},{'data':" + lo + ",'weight':7}]}",
            // Wrong ones.
            "{'type':'uniform','min_inclusive':" + hi + ",'max_inclusive':" + (hi - 1) + "}", "{'type':'uniform','min_inclusive':" + lo + "}", "{'type':'nothing','value':1}", "{'value':1}",
            "{'type':'weighted_list','distribution':[]}", "{'type':'weighted_list','distribution':[{'data':" + lo + ",'weight':0}]}", "{'type':'weighted_list','distribution':[{'data':" + lo + ",'weight':-1}]}",
            "{'type':'weighted_list','distribution':[{'data':" + lo + ",'weight':2147483647},{'data':" + lo + ",'weight':1}]}", "{'type':'weighted_list','distribution':{'data':" + lo + ",'weight':1}}",
            "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':" + (hi - lo + 1) + "}", "{'type':'trapezoid','min':" + lo + ",'max':" + hi + "}",
            "{'type':'clamped_normal','mean':1,'deviation':1,'min_inclusive':" + hi + ",'max_inclusive':" + (hi - 1) + "}", "{'type':'clamped','source':'x'," + span + "}", "[" + lo + "," + hi + "]");
    }

    static List<String> floats(double lo, double hi) {
        double mid = (lo + hi) / 2;
        return List.of("" + lo, "" + hi, "" + (lo - 0.5), "" + (hi + 0.5), "" + Math.round(mid), "{'type':'constant','value':" + mid + "}", "{'type':'minecraft:constant','value':" + lo + "}",
            "{'type':'uniform','min_inclusive':" + lo + ",'max_exclusive':" + hi + "}", "{'type':'minecraft:clamped_normal','mean':" + mid + ",'deviation':0.3,'min':" + lo + ",'max':" + hi + "}",
            "{'type':'clamped_normal','mean':" + lo + ",'deviation':2,'min':" + mid + ",'max':" + mid + "}", "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':0}",
            "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':" + (hi - lo) / 4 + "}", "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':" + (hi - lo) + "}",
            "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':-1}",
            "{'type':'uniform','min_inclusive':" + mid + ",'max_exclusive':" + mid + "}", "{'type':'uniform','min_inclusive':" + lo + ",'max_inclusive':" + hi + "}",
            "{'type':'trapezoid','min':" + lo + ",'max':" + hi + ",'plateau':" + (hi - lo + 1) + "}", "{'type':'clamped_normal','mean':0,'deviation':1,'min':" + hi + ",'max':" + lo + "}",
            "{'type':'weighted_list','distribution':[{'data':" + mid + ",'weight':1}]}", "{'type':'biased_to_bottom','min_inclusive':0,'max_inclusive':1}", "[" + lo + "," + hi + "]", "1e60");
    }

    static final List<String> HEIGHTS = List.of("{'absolute':40}", "{'above_bottom':5}", "{'below_top':12}", "{'relative_to_sea_level':-7}", "{'absolute':2031}", "{'absolute':2032}", "{'absolute':-2032}", "{'absolute':-2033}",
        "{'absolute':1.5}", "{'absolute':1,'below_top':2}", "{'minecraft:absolute':1}", "{'type':'constant','value':{'below_top':3}}", "{'type':'minecraft:constant','value':{'relative_to_sea_level':3}}", "{'type':'constant','value':7}",
        "{'type':'uniform','min_inclusive':{'absolute':-10},'max_inclusive':{'relative_to_sea_level':20}}", "{'type':'uniform','min_inclusive':{'absolute':50},'max_inclusive':{'absolute':10}}",
        "{'type':'uniform','min_inclusive':-10,'max_inclusive':20}", "{'type':'uniform','min_inclusive':{'absolute':1}}",
        "{'type':'biased_to_bottom','min_inclusive':{'above_bottom':0},'max_inclusive':{'absolute':20}}", "{'type':'minecraft:biased_to_bottom','min_inclusive':{'above_bottom':3},'max_inclusive':{'absolute':20},'inner':9}",
        "{'type':'biased_to_bottom','min_inclusive':{'above_bottom':3},'max_inclusive':{'absolute':20},'inner':0}", "{'type':'biased_to_bottom','min_inclusive':{'above_bottom':3},'max_inclusive':{'above_bottom':9},'inner':200}",
        "{'type':'very_biased_to_bottom','min_inclusive':{'above_bottom':0},'max_inclusive':{'below_top':20}}", "{'type':'very_biased_to_bottom','min_inclusive':{'above_bottom':0},'max_inclusive':{'below_top':20},'inner':8}",
        "{'type':'very_biased_to_bottom','min_inclusive':{'absolute':5},'max_inclusive':{'absolute':6},'inner':1}", "{'type':'trapezoid','min_inclusive':{'absolute':-24},'max_inclusive':{'absolute':56}}",
        "{'type':'trapezoid','min_inclusive':{'absolute':-24},'max_inclusive':{'absolute':56},'plateau':21}", "{'type':'trapezoid','min_inclusive':{'absolute':-24},'max_inclusive':{'absolute':56},'plateau':500}",
        "{'type':'trapezoid','min_inclusive':{'absolute':-24},'max_inclusive':{'absolute':56},'plateau':-3}", "{'type':'trapezoid','min_inclusive':{'absolute':60},'max_inclusive':{'absolute':56}}",
        "{'type':'weighted_list','distribution':[{'data':{'absolute':3},'weight':2},{'data':{'type':'uniform','min_inclusive':{'absolute':100},'max_inclusive':{'below_top':3}},'weight':5}]}",
        "{'type':'weighted_list','distribution':[{'data':{'type':'weighted_list','distribution':[{'data':{'relative_to_sea_level':3},'weight':2}]},'weight':70},{'data':{'above_bottom':1},'weight':0}]}",
        "{'type':'weighted_list','distribution':[]}", "{'type':'weighted_list','distribution':[{'data':{'absolute':3},'weight':0}]}", "{'type':'nothing'}", "64", "[{'absolute':1}]");

    /** The forms of a set of entries of a registry: one name, a tag, lists. */
    static List<String> sets(String a, String b, String tag) {
        String bare = a.replace("minecraft:", "");
        return List.of("'" + a + "'", "'" + bare + "'", "'#" + tag + "'", "'#" + tag.replace("minecraft:", "") + "'", "['" + a + "']", "['" + a + "','" + b + "']", "['" + b + "','" + bare + "','" + a + "']", "[]",
            "['#" + tag + "']", "['#" + tag + "','" + a + "']", "'#own:unknown'", "'own:unknown'", "['own:unknown']", "'Not A Name'", "'#Not A Tag'", "'#'", "['" + a + "',3]", "[['" + a + "']]", "{'values':['" + a + "']}", "{'id':'" + a + "'}");
    }

    static List<String> anInt(long lo, long hi) {
        return List.of("" + lo, "" + hi, "" + (lo - 1), "" + (hi + 1), (lo + hi) / 2 + "", (lo + hi) / 2 + ".75", hi + ".0", "'" + lo + "'", "[" + lo + "]", "{'type':'constant','value':" + lo + "}", "4294967297", "1e1");
    }
    static List<String> aFloat(double lo, double hi) {
        return List.of("" + lo, "" + hi, "" + (lo - 0.001), "" + (hi + 0.001), "" + (lo + hi) / 2, "1", "0", "-0.0", "1e-60", "{'type':'constant','value':" + hi + "}", "'0.5'");
    }
    static List<String> words(String... names) {
        List<String> out = new ArrayList<>();
        for (String n : names) out.add("'" + n + "'");
        out.add("'" + names[0].toUpperCase(Locale.ROOT) + "'"); out.add("'" + names[0].toLowerCase(Locale.ROOT) + "'"); out.add("'minecraft:" + names[0] + "'"); out.add("'nothing'"); out.add("0"); out.add("['" + names[0] + "']");
        return out;
    }
    static final List<String> BOOLS = List.of("true", "false", "1", "0", "'true'", "null"),
        IDS = List.of("'own:some'", "'some'", "'own:a/b_c.d-e'", "'Own:Some'", "'own:'", "':some'", "'a:b:c'", "''", "3"),
        COLORS = List.of("'#3f76e4'", "4159204", "'#80ffffff'", "'#fff'", "'3f76e4'", "[0.5,0.25,1.0]", "-1", "'#3F76E4'", "4294967295", "[1,2,3,4]"),
        ELEMENTS = List.of("{'element_type':'empty_pool_element'}", "{'element_type':'minecraft:single_pool_element','location':'igloo/top','processors':'minecraft:mossify_10_percent','projection':'terrain_matching'}",
            "{'element_type':'legacy_single_pool_element','location':'minecraft:igloo/top','processors':[],'projection':'rigid'}", "{'element_type':'single_pool_element','location':'minecraft:igloo/top','processors':'empty','projection':'rigid','override_liquid_settings':'ignore_waterlogging'}",
            "{'element_type':'legacy_single_pool_element','location':'minecraft:igloo/top','processors':{'processors':[{'processor_type':'block_rot','integrity':0.4},{'processor_type':'capped','limit':{'type':'clamped_normal','mean':2,'deviation':0.7,'min_inclusive':1,'max_inclusive':4},'delegate':{'processor_type':'block_age','mossiness':0.3}}]},'projection':'rigid'}",
            "{'element_type':'feature_pool_element','feature':'minecraft:oak','projection':'rigid'}", "{'element_type':'feature_pool_element','feature':{'feature':'minecraft:oak','placement':[{'type':'count','count':{'type':'clamped_normal','mean':2,'deviation':1.1,'min_inclusive':0,'max_inclusive':4}},{'type':'rarity_filter','chance':3}]},'projection':'terrain_matching'}",
            "{'element_type':'feature_pool_element','feature':'nothing_such','projection':'rigid'}", "{'element_type':'list_pool_element','projection':'rigid','elements':[{'element_type':'single_pool_element','location':'igloo/top','processors':[],'projection':'terrain_matching'},{'element_type':'empty_pool_element'}]}",
            "{'element_type':'list_pool_element','projection':'rigid','elements':[]}", "{'element_type':'list_pool_element','projection':'rigid','elements':[{'element_type':'empty_pool_element'}]}", "{'type':'single_pool_element','location':'igloo/top','processors':[],'projection':'rigid'}",
            "{'element_type':'single_pool_element','location':'igloo/top','processors':[],'projection':'rigid','corner_constraint':[{'density_function':'minecraft:zero','acceptable_density':[-0.5,1],'required_corners':[1,4]},{'density_function':0.5,'acceptable_density':{'min_inclusive':0,'max_inclusive':0.25},'required_corners':8,'padding':2,'corners':'top'}]}",
            "{'element_type':'single_pool_element','location':'igloo/top','processors':[],'projection':'rigid','corner_constraint':[{'density_function':'minecraft:overworld/ridges','acceptable_density':3,'required_corners':{'min_inclusive':2,'max_inclusive':2},'corners':'bottom'}]}",
            "{'element_type':'single_pool_element','location':'igloo/top','processors':[],'projection':'rigid','corner_constraint':[{'density_function':{'type':'constant','argument':1},'acceptable_density':[2,1],'required_corners':[4,1]}]}",
            "{'element_type':'single_pool_element','location':'igloo/top','processors':[{'processor_type':'rule','rules':[{'input_predicate':{'predicate_type':'random_block_match','block':'stone','probability':0.1},'location_predicate':{'predicate_type':'always_true'},'position_predicate':{'predicate_type':'linear_pos','min_chance':0.3,'max_dist':2},'output_state':'stone','block_entity_modifier':{'type':'append_static','data':{'a':1,'b':[1,2],'c':1.5,'d':true,'e':'x','f':300,'g':70000,'h':0.1,'i':[1,300],'j':[1.5,2],'k':5000000000,'l':[],'m':[true,false],'n':[70000,80000],'o':[{'p':1},{}],'q':-129}}}]}],'projection':'rigid'}",
            "{'element_type':'feature_pool_element','feature':{'feature':'minecraft:oak','placement':[{'type':'noise_threshold_count','noise_level':-0.8,'below_noise':5,'above_noise':10},{'type':'noise_based_count','noise_to_count_ratio':3,'noise_factor':80.5,'noise_offset':0.3},{'type':'offset','x':1,'y':{'type':'clamped_normal','mean':0.1,'deviation':1,'min_inclusive':0,'max_inclusive':4},'z':0}]},'projection':'rigid'}",
            "{'element_type':'single_pool_element','location':'no/such/template','processors':[],'projection':'rigid'}"),
        POOL_OF = List.of("'minecraft:empty'", "'empty'", "'minecraft:village/plains/houses'", "'own:unknown'", "'#minecraft:empty'", "{'fallback':'empty','elements':[{'weight':2,'element':{'element_type':'single_pool_element','location':'igloo/top','processors':[],'projection':'rigid'}}]}",
            "{'fallback':{'fallback':'minecraft:empty','elements':[]},'elements':[]}", "{'fallback':'empty'}"),
        ALIASES = List.of("[]", "[{'type':'direct','alias':'own:a','target':'empty'}]", "[{'type':'minecraft:direct','alias':'a','target':'own:unknown'}]", "[{'type':'random','alias':'own:a','targets':[{'data':'own:b','weight':2},{'data':'own:c','weight':0},{'data':'minecraft:empty','weight':3}]}]",
            "[{'type':'random','alias':'own:a','targets':[]}]", "[{'type':'random','alias':'own:a','targets':[{'data':'own:b','weight':0}]}]", "[{'type':'random','alias':'own:a','targets':['own:b']}]",
            "[{'type':'random_group','groups':[{'weight':1,'data':[{'type':'direct','alias':'own:a','target':'own:x'},{'type':'random','alias':'own:b','targets':[{'data':'own:y','weight':1},{'data':'own:z','weight':1}]}]},{'weight':2,'data':[]}]},{'type':'direct','alias':'own:c','target':'own:d'}]",
            "[{'type':'random_group','groups':[{'weight':1,'data':{'type':'direct','alias':'own:a','target':'own:x'}}]}]", "{'type':'direct','alias':'own:a','target':'own:b'}", "[{'type':'direct','alias':'own:a','target':{'fallback':'empty','elements':[]}}]"),
        TESTS = List.of("{'predicate_type':'always_true'}", "{'predicate_type':'minecraft:block_match','block':'stone'}", "{'predicate_type':'block_match','block':'#minecraft:logs'}", "{'predicate_type':'blockstate_match','block_state':'minecraft:oak_log[axis=x]'}", "{'predicate_type':'blockstate_match','block_state':{'Name':'minecraft:oak_log','Properties':{'axis':'x'}}}",
            "{'predicate_type':'blockstate_match','block_state':{'Name':'oak_log'}}", "{'predicate_type':'blockstate_match','block_state':{'Name':'oak_log','Properties':{'axis':'nowhere','other':'1'}}}", "{'predicate_type':'tag_match','tag':'minecraft:logs'}", "{'predicate_type':'tag_match','tag':'#minecraft:logs'}", "{'predicate_type':'tag_match','tag':'own:unknown'}",
            "{'predicate_type':'random_block_match','block':'dirt','probability':0.25}", "{'predicate_type':'random_block_match','block':'dirt','probability':7}", "{'predicate_type':'random_blockstate_match','block_state':'minecraft:dirt','probability':0.5}", "{'predicate_type':'height_match','min_inclusive':3,'max_inclusive':1}",
            "{'predicate_type':'all_of','rules':[{'predicate_type':'not','rule':{'predicate_type':'block_match','block':'stone'}},{'predicate_type':'height_match','min_inclusive':-3,'max_inclusive':90}]}", "{'predicate_type':'any_of','rules':[]}", "{'predicate_type':'any_of','rules':{'predicate_type':'always_true'}}", "{'type':'always_true'}", "'always_true'"),
        PROCESSORS = List.of("[]", "{'processors':[]}", "[{'processor_type':'nop'},{'processor_type':'jigsaw_replacement'},{'processor_type':'blackstone_replace'},{'processor_type':'lava_submerged_block'}]", "[{'processor_type':'block_ignore','blocks':['minecraft:stone','minecraft:oak_log[axis=x]',{'Name':'minecraft:dirt'}]}]", "[{'processor_type':'block_ignore','blocks':'minecraft:stone'}]",
            "[{'processor_type':'block_rot','integrity':0.5,'rottable_blocks':'#minecraft:logs'}]", "[{'processor_type':'block_rot','integrity':1,'rottable_blocks':['stone','dirt']}]", "[{'processor_type':'block_rot','integrity':1.5}]", "[{'processor_type':'block_rot','integrity':0,'rottable_blocks':'stone'}]", "[{'processor_type':'protected_blocks','value':'#features_cannot_replace'}]", "[{'processor_type':'protected_blocks','value':'minecraft:chest'}]", "[{'processor_type':'protected_blocks','value':['chest','barrel']}]", "[{'processor_type':'protected_blocks','value':'chest'}]",
            "[{'processor_type':'gravity'}]", "[{'processor_type':'gravity','heightmap':'MOTION_BLOCKING','offset':-3}]", "[{'processor_type':'gravity','heightmap':'motion_blocking'}]", "[{'processor_type':'block_age','mossiness':3.5}]", "[{'processor_type':'capped','limit':0,'delegate':{'processor_type':'nop'}}]", "[{'type':'nop'}]", "[{'processor_type':'nothing'}]", "'minecraft:mossify_10_percent'"),
        MODIFIERS = List.of("{'type':'passthrough'}", "{'type':'clear'}", "{'type':'append_loot','loot_table':'minecraft:archaeology/desert_well'}", "{'type':'append_loot','loot_table':'Bad Name'}", "{'type':'append_static','data':{'a':1,'b':[1,2],'c':1.5,'d':true,'e':'x'}}", "{'type':'append_static','data':'{a:1b}'}", "{'type':'nothing'}", "3"),
        POSITIONS = List.of("{'predicate_type':'always_true'}", "{'predicate_type':'linear_pos','min_chance':0.1,'max_chance':0.9,'min_dist':1,'max_dist':9}", "{'predicate_type':'linear_pos','min_dist':5,'max_dist':5}", "{'predicate_type':'linear_pos'}", "{'predicate_type':'axis_aligned_linear_pos','max_dist':7,'max_chance':1}", "{'predicate_type':'axis_aligned_linear_pos','axis':'x','min_chance':1,'max_dist':3}", "{'predicate_type':'axis_aligned_linear_pos','axis':'w','max_dist':3}", "{'predicate_type':'nothing'}", "4"),
        CARVER_OF = List.of("'minecraft:cave'", "'canyon'", "['cave','minecraft:canyon']", "[]", "'#own:unknown'", "'own:unknown'", "'#minecraft:cave'", "[{'type':'cave','probability':0.5,'y':{'absolute':3},'count':2,'thickness':1,'room_vertical_radius_multiplier':1,'horizontal_radius_multiplier':1,'vertical_radius_multiplier':1,'floor_level':-0.7}]",
            "{'type':'cave','probability':0.5,'y':{'absolute':3},'count':2,'thickness':1,'room_vertical_radius_multiplier':1,'horizontal_radius_multiplier':1,'vertical_radius_multiplier':1,'floor_level':-0.7}", "['cave',{'type':'cave'}]", "3"),
        FEATURES = List.of("[]", "[[],['minecraft:ore_dirt','ore_gravel']]", "['minecraft:ore_dirt']", "['#own:unknown']", "[['minecraft:ore_dirt'],[],'minecraft:ore_gravel']", "[[{'feature':'minecraft:oak','placement':[]}]]", "[{'feature':'minecraft:oak','placement':[]}]", "[['nothing_such']]", "[[3]]", "{}", "[[],[],[],[],[],[],[],[],[],[],[],['ore_dirt'],[]]"),
        COSTS = List.of("{}", "{'minecraft:enderman':{'energy_budget':0.12,'charge':1}}", "{'enderman':{'energy_budget':-3,'charge':0}}", "{'minecraft:enderman':{'charge':1}}", "{'own:unknown':{'energy_budget':1,'charge':1}}", "{'Bad Name':{'energy_budget':1,'charge':1}}", "{'pig':{'energy_budget':1e300,'charge':1e-300},'cow':{'energy_budget':1,'charge':1}}", "[]");

    static List<String> spawners() {
        List<String> out = new ArrayList<>();
        for (String c : ints(1, 6)) out.add("[{'type':'minecraft:pig','count':" + c + ",'weight':3},{'type':'cow','count':2,'weight':1}]");
        Collections.addAll(out, "[]", "[{'type':'minecraft:pig','count':1,'weight':0}]", "[{'type':'minecraft:pig','count':1,'weight':-1}]", "[{'type':'minecraft:pig','count':1}]", "[{'type':'minecraft:pig','minCount':1,'maxCount':4,'weight':1}]", "[{'type':'minecraft:player','count':1,'weight':1}]",
            "[{'type':'minecraft:arrow','count':1,'weight':1}]", "[{'type':'own:unknown','count':1,'weight':1}]", "[{'type':'pig','count':0,'weight':1}]", "[{'type':'pig','count':-4,'weight':1}]", "[{'type':'pig','count':1,'weight':2147483647},{'type':'cow','count':1,'weight':1}]",
            "[{'data':{'type':'pig','count':1},'weight':1}]", "{'type':'pig','count':1,'weight':1}", "['pig']", "[{'type':'#own:pigs','count':1,'weight':1}]", "[{'type':'pig','count':1,'weight':5},{'type':'pig','count':3,'weight':5}]");
        return out;
    }
    static List<String> spawnMaps(boolean structure) {
        List<String> out = new ArrayList<>();
        for (String c : new String[] {"monster", "creature", "ambient", "axolotls", "underground_water_creature", "water_creature", "water_ambient", "misc", "MONSTER", "minecraft:monster", "nothing"}) for (String s : new String[] {"[]", "[{'type':'pig','count':{'type':'trapezoid','min':1,'max':9,'plateau':3},'weight':1}]"})
            out.add(structure ? "{'" + c + "':{'bounding_box':'full','spawns':" + s + "}}" : "{'" + c + "':" + s + "}");
        out.add("{}"); out.add("[]");
        return out;
    }

    /** What to try at the place `path` of an entry of `registry`. */
    static List<String> forms(String registry, String path) {
        String key = path.substring(path.lastIndexOf('.') + 1);
        switch (registry) {
            case "worldgen/carver": switch (key) {
                case "probability": return aFloat(0, 1);
                case "y": return HEIGHTS;
                case "count": return ints(0, 9);
                case "thickness": return floats(0, 4);
                case "floor_level": return floats(-1, 1);
                case "weird_thickness_bias": return BOOLS;
                case "width_smoothness": return anInt(1, 2147483647L);
                case "vertical_radius_default_factor": case "vertical_radius_center_factor": return aFloat(-2, 3);
                case "shape": return List.of();
                case "type": return List.of("'cave'", "'canyon'", "'minecraft:nether_cave'");
                default: return floats(-0.5, 2);
            }
            case "worldgen/biome": switch (key) {
                case "has_precipitation": return BOOLS;
                case "temperature": case "downfall": return aFloat(-3, 3);
                case "temperature_modifier": return words("none", "frozen");
                case "water_color": case "foliage_color": case "dry_foliage_color": case "grass_color": return COLORS;
                case "grass_color_modifier": return words("none", "dark_forest", "swamp");
                case "carvers": return CARVER_OF;
                case "features": return FEATURES;
                case "creature": return spawners();
                case "spawn_costs": return COSTS;
                case "spawns_by_category": return spawnMaps(false);
                case "minecraft:gameplay/natural_mob_spawns": return List.of("{'modifier':'override','argument':{'spawns_by_category':{},'spawn_costs':{}}}", "{'modifier':'overlay','argument':{'spawns_by_category':{'creature':[{'type':'pig','count':{'type':'uniform','min_inclusive':0,'max_inclusive':0},'weight':1}]},'spawn_costs':{}}}",
                    "{'spawns_by_category':{'monster':[{'type':'husk','count':{'type':'very_biased_to_bottom','min_inclusive':2,'max_inclusive':5},'weight':1}]},'spawn_costs':{}}", "{'modifier':'nothing','argument':{}}", "{'spawns_by_category':{}}");
                default: return List.of();
            }
            case "worldgen/structure": switch (key) {
                case "type": return words("igloo", "stronghold", "jigsaw", "mineshaft");
                case "biomes": return sets("minecraft:plains", "minecraft:desert", "minecraft:is_forest");
                case "step": return words("raw_generation", "lakes", "local_modifications", "underground_structures", "surface_structures", "strongholds", "underground_ores", "underground_decoration", "fluid_springs", "vegetal_decoration", "top_layer_modification");
                case "terrain_adaptation": return words("none", "bury", "beard_thin", "beard_box", "encapsulate");
                case "spawn_overrides": return spawnMaps(true);
                case "bounding_box": return words("piece", "full");
                case "spawns": return spawners();
                case "start_pool": return POOL_OF;
                case "start_jigsaw_name": return IDS;
                case "size": return anInt(0, 20);
                case "start_height": case "height": return HEIGHTS;
                case "use_expansion_hack": case "is_beached": case "overgrown": case "vines": case "can_be_cold": case "replace_with_blackstone": return BOOLS;
                case "project_start_to_heightmap": return words("WORLD_SURFACE_WG", "WORLD_SURFACE", "OCEAN_FLOOR_WG", "OCEAN_FLOOR", "MOTION_BLOCKING", "MOTION_BLOCKING_NO_LEAVES");
                case "max_distance_from_center": return List.of("1", "116", "117", "128", "129", "0", "{'horizontal':80}", "{'horizontal':80,'vertical':4064}", "{'horizontal':80,'vertical':4065}", "{'horizontal':80,'vertical':1}", "{'horizontal':80,'vertical':0}", "{'horizontal':128,'vertical':20}", "{'horizontal':129}", "{'vertical':20}", "[80,20]", "80.9");
                case "pool_aliases": return ALIASES;
                case "dimension_padding": return List.of("0", "10", "-1", "2147483647", "{'bottom':3}", "{'top':4}", "{'bottom':3,'top':4}", "{}", "{'bottom':-1,'top':4}", "{'bottom':'x'}", "{'top':5,'bottom':5}", "[1,2]", "2.5");
                case "liquid_settings": return words("ignore_waterlogging", "apply_waterlogging");
                case "mineshaft_type": return words("normal", "mesa");
                case "biome_temp": return words("warm", "cold");
                case "large_probability": case "cluster_probability": case "air_pocket_probability": case "mossiness": return aFloat(0, 1);
                case "placement": return words("on_land_surface", "partly_buried", "on_ocean_floor", "in_mountain", "underground", "in_nether");
                case "weight": return path.contains("setups") ? aFloat(0, 50) : anInt(0, 2147483647L);
                case "setups": return List.of("[]", "{}");
                default: return List.of();
            }
            case "worldgen/structure_set": switch (key) {
                case "structure": return List.of("'minecraft:igloo'", "'stronghold'", "'own:unknown'", "'#minecraft:village'", "{'type':'igloo','biomes':'plains','spawn_overrides':{},'step':'surface_structures'}", "{'type':'igloo'}", "['igloo']");
                case "structures": return List.of("[]", "'minecraft:igloo'", "[{'structure':'igloo','weight':2},{'structure':'desert_pyramid','weight':3},{'structure':'igloo','weight':1}]", "[{'structure':'igloo'}]", "['igloo']");
                case "weight": return anInt(1, 2147483647L);
                case "spacing": case "separation": return anInt(0, 4096);
                case "salt": return anInt(0, 2147483647L);
                case "frequency": return aFloat(0, 1);
                case "frequency_reduction_method": return words("default", "legacy_type_1", "legacy_type_2", "legacy_type_3");
                case "spread_type": return words("linear", "triangular");
                case "locate_offset": return List.of("[0,0,0]", "[16,-16,3]", "[17,0,0]", "[1,2]", "[1,2,3,4]", "[1.5,2,3]", "{'x':1,'y':2,'z':3}", "3", "['1',2,3]");
                case "other_set": return List.of("'minecraft:villages'", "'villages'", "'own:unknown'", "{'structures':[],'placement':{'type':'dimension_origin'}}", "'#villages'");
                case "chunk_count": return anInt(1, 16);
                case "exclusion_zone": return List.of("'villages'", "{'other_set':'villages'}");
                case "distance": case "spread": return anInt(0, 1023);
                case "count": return anInt(1, 4095);
                case "preferred_biomes": return sets("minecraft:plains", "minecraft:desert", "minecraft:is_forest");
                case "type": return words("random_spread", "concentric_rings", "dimension_origin");
                default: return List.of();
            }
            case "worldgen/template_pool": switch (key) {
                case "fallback": return POOL_OF;
                case "weight": return anInt(1, 150);
                case "element": return ELEMENTS;
                case "projection": return words("terrain_matching", "rigid");
                case "processors": return PROCESSORS;
                case "location": return IDS;
                case "elements": return List.of("[]", "[{'element':{'element_type':'empty_pool_element'}}]");
                default: return List.of();
            }
            case "worldgen/processor_list": switch (key) {
                case "": return PROCESSORS;
                case "processors": return PROCESSORS;
                case "limit": return ints(1, 5);
                case "input_predicate": case "location_predicate": return TESTS;
                case "position_predicate": return POSITIONS;
                case "block_entity_modifier": return MODIFIERS;
                case "output_state": return List.of("'minecraft:oak_log[axis=x]'", "'oak_log'", "{'Name':'minecraft:oak_log','Properties':{'axis':'x'}}", "{'Name':'minecraft:oak_log'}", "{'Name':'own:unknown'}", "'#minecraft:logs'", "{'name':'stone'}", "'minecraft:oak_log[axis=w]'", "'minecraft:oak_log[axis=x'");
                default: return List.of();
            }
        }
        return List.of();
    }

    static final Map<String, List<String>> BASES = new LinkedHashMap<>();
    static {
        String common = "'biomes':'#minecraft:is_forest','spawn_overrides':{},'step':'surface_structures'";
        BASES.put("worldgen/structure", List.of(
            "{'type':'jigsaw'," + common + ",'terrain_adaptation':'beard_box','start_pool':'minecraft:village/plains/houses','start_jigsaw_name':'minecraft:bottom','size':3,'start_height':{'absolute':0},'use_expansion_hack':false,'project_start_to_heightmap':'OCEAN_FLOOR_WG','max_distance_from_center':80,'pool_aliases':[],'dimension_padding':{'bottom':1,'top':2},'liquid_settings':'ignore_waterlogging'}",
            "{'type':'jigsaw'," + common + ",'start_pool':'minecraft:empty','size':1,'start_height':{'absolute':0},'use_expansion_hack':true,'max_distance_from_center':{'horizontal':20,'vertical':30}}",
            "{'type':'minecraft:igloo'," + common.replace("'spawn_overrides':{}", "'spawn_overrides':{'monster':{'bounding_box':'piece','spawns':[{'type':'witch','count':1,'weight':1}]}}") + "}",
            "{'type':'nether_fossil'," + common + ",'height':{'absolute':32}}", "{'type':'mineshaft'," + common + ",'mineshaft_type':'normal'}", "{'type':'shipwreck'," + common + ",'is_beached':true}",
            "{'type':'ocean_ruin'," + common + ",'biome_temp':'warm','large_probability':0.3,'cluster_probability':0.9}",
            "{'type':'ruined_portal'," + common + ",'setups':[{'placement':'underground','air_pocket_probability':0.5,'mossiness':0.2,'overgrown':false,'vines':true,'can_be_cold':true,'replace_with_blackstone':false,'weight':0.5},{'placement':'in_nether','air_pocket_probability':0,'mossiness':0,'overgrown':true,'vines':false,'can_be_cold':false,'replace_with_blackstone':true,'weight':2}]}"));
        for (String t : new String[] {"buried_treasure", "desert_pyramid", "end_city", "fortress", "jungle_temple", "ocean_monument", "stronghold", "swamp_hut", "woodland_mansion"})
            BASES.merge("worldgen/structure", List.of("{'type':'" + t + "'," + common + "}"), (a, b) -> { List<String> l = new ArrayList<>(a); l.addAll(b); return l; });
        BASES.put("worldgen/structure_set", List.of(
            "{'structures':[{'structure':'minecraft:igloo','weight':1}],'placement':{'type':'random_spread','spacing':20,'separation':8,'salt':5,'spread_type':'triangular','locate_offset':[9,0,9],'frequency_reduction_method':'legacy_type_2','frequency':0.5,'exclusion_zone':{'other_set':'minecraft:villages','chunk_count':3}}}",
            "{'structures':[{'structure':'minecraft:igloo','weight':1},{'structure':'minecraft:desert_pyramid','weight':4}],'placement':{'type':'minecraft:concentric_rings','distance':20,'spread':3,'count':7,'salt':1,'preferred_biomes':'#minecraft:is_forest'}}",
            "{'structures':[{'structure':'minecraft:igloo','weight':1}],'placement':{'type':'dimension_origin'}}"));
        BASES.put("worldgen/template_pool", List.of(
            "{'fallback':'minecraft:empty','elements':[{'weight':3,'element':{'element_type':'single_pool_element','location':'minecraft:igloo/top','processors':[],'projection':'rigid'}},{'weight':1,'element':{'element_type':'minecraft:empty_pool_element'}}]}",
            "{'fallback':'minecraft:village/plains/houses','elements':[{'weight':3,'element':{'element_type':'legacy_single_pool_element','location':'minecraft:village/plains/houses/plains_small_house_1','processors':'minecraft:mossify_10_percent','projection':'terrain_matching'}}]}"));
        BASES.put("worldgen/processor_list", List.of(
            "{'processors':[{'processor_type':'rule','rules':[{'input_predicate':{'predicate_type':'always_true'},'location_predicate':{'predicate_type':'always_true'},'position_predicate':{'predicate_type':'always_true'},'output_state':'minecraft:stone','block_entity_modifier':{'type':'passthrough'}}]}]}",
            "[{'processor_type':'capped','limit':3,'delegate':{'processor_type':'rule','rules':[{'input_predicate':{'predicate_type':'always_true'},'location_predicate':{'predicate_type':'always_true'},'output_state':'minecraft:stone'}]}}]"));
        BASES.put("worldgen/carver", List.of(
            "{'type':'cave','probability':0.15,'y':{'absolute':4},'count':3,'thickness':1,'weird_thickness_bias':true,'room_vertical_radius_multiplier':0.5,'horizontal_radius_multiplier':1,'vertical_radius_multiplier':1,'start_vertical_radius_multiplier':0.5,'floor_level':-0.7}",
            "{'type':'canyon','probability':0.01,'y':{'absolute':4},'vertical_rotation':0.1,'shape':{'distance_factor':1,'thickness':2,'width_smoothness':3,'horizontal_radius_factor':1,'vertical_radius_default_factor':1,'vertical_radius_center_factor':0,'y_scale':3}}"));
        BASES.put("worldgen/biome", List.of(
            "{'has_precipitation':true,'temperature':0.8,'temperature_modifier':'frozen','downfall':0.4,'attributes':{'minecraft:gameplay/natural_mob_spawns':{'modifier':'overlay','argument':{'spawns_by_category':{'creature':[{'type':'sheep','count':4,'weight':12}]},'spawn_costs':{}}}},'effects':{'water_color':'#3f76e4','foliage_color':'#aea42a','dry_foliage_color':'#aea42a','grass_color':'#90814d','grass_color_modifier':'swamp'},'carvers':['minecraft:cave'],'features':[]}",
            "{'has_precipitation':false,'temperature':2,'downfall':0,'effects':{'water_color':4159204},'carvers':[],'features':[]}"));
    }

    interface Place { void set(JsonElement e); void remove(); String path(); }
    static void places(JsonElement e, String path, List<Place> out) {
        if (e.isJsonArray()) { for (JsonElement x : e.getAsJsonArray()) places(x, path, out); return; }
        if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject();
        for (String k : o.keySet()) {
            String at = path + "." + k;
            out.add(new Place() {
                public void set(JsonElement x) { o.add(k, x); }
                public void remove() { o.remove(k); }
                public String path() { return at; }
            });
            places(o.get(k), at, out);
        }
    }

    static final String[] ANY = {"null", "{}", "[]", "'x'", "1", "true", "-1", "1.5", "'1'"};
    static final Pattern ADDRESS = Pattern.compile("[A-Za-z0-9]@[0-9a-f]{5,8}\\b|\\$\\$Lambda");

    static Set<String> cases(String registry, int mixed) {
        Set<String> out = new LinkedHashSet<>();
        List<String> bases = BASES.get(registry);
        for (String b : bases) {
            out.add(j(b).toString());
            List<Place> count = new ArrayList<>();
            places(j(b), "", count);
            for (int i = 0; i < count.size(); i++) {
                List<String> all = new ArrayList<>(forms(registry, count.get(i).path()));
                Collections.addAll(all, ANY);
                for (int k = -1; k < all.size(); k++) {
                    JsonElement e = j(b);
                    List<Place> p = new ArrayList<>();
                    places(e, "", p);
                    if (k < 0) p.get(i).remove(); else p.get(i).set(j(all.get(k)));
                    out.add(e.toString());
                }
            }
        }
        for (String whole : forms(registry, "")) out.add(j(whole).toString());
        for (int n = 0; n < mixed; n++) {
            JsonElement e = j(bases.get(random.nextInt(registry.equals("worldgen/structure") && random.nextBoolean() ? 2 : bases.size())));
            for (int left = 2 + random.nextInt(4); left > 0; left--) {
                List<Place> p = new ArrayList<>();
                places(e, "", p);
                if (p.isEmpty()) break;
                Place at = p.get(random.nextInt(p.size()));
                List<String> all = forms(registry, at.path());
                if (!all.isEmpty()) at.set(j(all.get(random.nextInt(all.size()))));
            }
            out.add(e.toString());
        }
        return out;
    }

    // ----- what vanilla has read, in words -----

    static Object get(Object of, String name) {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) {
            try { Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(of); } catch (NoSuchFieldException e) { continue; } catch (IllegalAccessException e) { throw new RuntimeException(e); }
        }
        throw new RuntimeException("no " + name + " in " + of.getClass());
    }
    static final VerticalAnchor.Context WORLD = new VerticalAnchor.Context(-64, 384, 63);
    interface Draw { Object of(RandomSource r); }
    /** Eight draws, each from a source of its own. */
    static String draws(Draw d) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            String v;
            try { Object o = d.of(new LegacyRandomSource(i * 7919L + 3)); v = o instanceof Float f ? Integer.toHexString(Float.floatToIntBits(f)) : o.toString(); } catch (RuntimeException e) { v = "throws"; }
            b.append(i > 0 ? "," : "").append(v);
        }
        return b.toString();
    }
    static String draws(IntProvider p) { return draws(r -> p.sample(r)); }
    static String draws(FloatProvider p) { return draws(r -> p.sample(r)); }
    static String draws(HeightProvider p) { return draws(r -> p.sample(r, WORLD)); }
    static String bits(double f) { return Integer.toHexString(Float.floatToIntBits((float) f)); }
    static String name(Holder<?> h) { return h.unwrapKey().map(k -> k.identifier().toString()).orElse("-"); }
    static String biomes(HolderSet<?> s) {
        List<String> names = new ArrayList<>();
        for (Holder<?> h : s) if (!names.contains(name(h))) names.add(name(h));
        Collections.sort(names);
        return names.size() + ":" + String.join(",", names).hashCode();
    }

    static String alias(PoolAliasBinding a) {
        if (a instanceof DirectPoolAlias d) return d.alias().identifier() + "=" + d.target().identifier();
        if (a instanceof RandomPoolAlias r) {
            StringBuilder b = new StringBuilder(r.alias().identifier().toString());
            for (var t : r.targets().unwrap()) b.append("|").append(t.value().identifier()).append("*").append(t.weight());
            return b.toString();
        }
        StringBuilder b = new StringBuilder("groups");
        for (var g : ((RandomGroupPoolAlias) a).groups().unwrap()) {
            b.append(" *").append(g.weight()).append("(");
            for (PoolAliasBinding one : g.value()) b.append(alias(one)).append(",");
            b.append(")");
        }
        return b.toString();
    }

    static RegistryOps<Tag> tags;
    static StructureTemplateManager templates;

    static String element(StructurePoolElement e) {
        Tag t = StructurePoolElement.CODEC.encodeStart(tags, e).getOrThrow();
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try { NbtIo.writeAnyTag(t, new DataOutputStream(b)); } catch (IOException x) { throw new UncheckedIOException(x); }
        // All empty elements are one object, whose projection every list that holds it sets anew; nothing asks for it.
        return e.getClass().getSimpleName() + " " + (e instanceof EmptyPoolElement ? StructureTemplatePool.Projection.TERRAIN_MATCHING : e.getProjection()).getSerializedName() + " " + HexFormat.of().formatHex(b.toByteArray());
    }
    static String pool(StructureTemplatePool p) {
        // A list of nothing but empty elements has no size: vanilla throws once it wants to build one.
        String most;
        try { most = "" + p.getMaxSize(templates); } catch (IllegalStateException e) { most = "throws"; }
        StringBuilder b = new StringBuilder("pool " + name(p.getFallback()) + " " + most);
        String last = "";
        int n = 0;
        for (Object o : (List<?>) get(p, "templates")) {
            String e = element((StructurePoolElement) o);
            if (!e.equals(last)) { if (n > 0) b.append(" *").append(n); b.append(" [").append(e).append("]"); n = 0; }
            last = e;
            n++;
        }
        if (n > 0) b.append(" *").append(n);
        if (p.getFallback().unwrapKey().isEmpty()) b.append(" then ").append(pool(p.getFallback().value()));
        return b.toString();
    }

    static String structure(Structure s) {
        StringBuilder b = new StringBuilder(BuiltInRegistries.STRUCTURE_TYPE.getKey(s.type()).getPath());
        b.append(" ").append(biomes(s.biomes())).append(" ").append(s.step().ordinal()).append(" ").append(s.terrainAdaptation().ordinal());
        for (MobCategory c : MobCategory.values()) {
            StructureSpawnOverride o = s.spawnOverrides().get(c);
            if (o == null) continue;
            b.append(" ").append(c.getSerializedName()).append(" ").append(o.boundingBox().getSerializedName()).append("(");
            for (var m : o.spawns().unwrap()) b.append(BuiltInRegistries.ENTITY_TYPE.getKey(m.value().type())).append("*").append(m.weight()).append("=").append(draws(m.value().count())).append(";");
            b.append(")");
        }
        switch (BuiltInRegistries.STRUCTURE_TYPE.getKey(s.type()).getPath()) {
            case "jigsaw": {
                Object far = get(s, "maxDistanceFromCenter"), pad = get(s, "dimensionPadding");
                @SuppressWarnings("unchecked") Holder<StructureTemplatePool> pool = (Holder<StructureTemplatePool>) get(s, "startPool");
                Optional<?> map = (Optional<?>) get(s, "projectStartToHeightmap"), start = (Optional<?>) get(s, "startJigsawName");
                b.append(" ").append(start.map(Object::toString).orElse("-")).append(" ").append(get(s, "maxDepth")).append(" ").append(draws((HeightProvider) get(s, "startHeight"))).append(" ").append(get(s, "useExpansionHack"));
                b.append(" ").append(map.map(m -> m == Heightmap.Types.WORLD_SURFACE || m == Heightmap.Types.WORLD_SURFACE_WG ? "surface" : "floor").orElse("free"));
                b.append(" ").append(get(far, "horizontal")).append(" ").append(get(far, "vertical")).append(" ").append(get(pad, "bottom")).append(" ").append(get(pad, "top"));
                b.append(" ").append(get(s, "liquidSettings") == LiquidSettings.APPLY_WATERLOGGING ? "wet" : "dry");
                for (Object a : (List<?>) get(s, "poolAliases")) b.append(" ").append(alias((PoolAliasBinding) a));
                b.append(" ").append(pool.unwrapKey().isPresent() ? name(pool) : pool(pool.value()));
                break;
            }
            case "nether_fossil": b.append(" ").append(draws((HeightProvider) get(s, "height"))); break;
            case "mineshaft": b.append(" ").append(get(s, "type").toString().toLowerCase(Locale.ROOT)); break;
            case "shipwreck": b.append(" ").append(get(s, "isBeached")); break;
            case "ocean_ruin": b.append(" ").append(get(s, "biomeTemp").toString().toLowerCase(Locale.ROOT)).append(" ").append(bits((Float) get(s, "largeProbability"))).append(" ").append(bits((Float) get(s, "clusterProbability"))); break;
            case "ruined_portal":
                for (Object p : (List<?>) get(s, "setups"))
                    b.append(" [").append(((StringRepresentable) get(p, "placement")).getSerializedName()).append(" ").append(bits((Float) get(p, "airPocketProbability"))).append(" ").append(bits((Float) get(p, "mossiness"))).append(" ").append(get(p, "overgrown"))
                        .append(" ").append(get(p, "vines")).append(" ").append(get(p, "canBeCold")).append(" ").append(get(p, "replaceWithBlackstone")).append(" ").append(bits((Float) get(p, "weight"))).append("]");
                break;
            default:
        }
        return b.toString();
    }

    static String set(StructureSet s) {
        StringBuilder b = new StringBuilder();
        for (var e : s.structures()) b.append(name(e.structure())).append("*").append(e.weight()).append(" ");
        if (!(s.placement() instanceof AbstractSpreadingStructurePlacement p)) return b.append("origin").toString();
        Vec3i o = (Vec3i) get(p, "locateOffset");
        b.append(o.getX()).append(",").append(o.getY()).append(",").append(o.getZ()).append(" ").append(((StringRepresentable) get(p, "frequencyReductionMethod")).getSerializedName()).append(" ").append(bits((Float) get(p, "frequency"))).append(" ").append(get(p, "salt"));
        Optional<?> zone = (Optional<?>) get(p, "exclusionZone");
        if (zone.isPresent()) b.append(" not ").append(name((Holder<?>) get(zone.get(), "otherSet"))).append(" ").append(get(zone.get(), "chunkCount"));
        if (p instanceof RandomSpreadStructurePlacement r) b.append(" spread ").append(r.spacing()).append(" ").append(r.separation()).append(" ").append(r.spreadType().getSerializedName());
        if (p instanceof ConcentricRingsStructurePlacement r) b.append(" rings ").append(r.distance()).append(" ").append(r.spread()).append(" ").append(r.count()).append(" ").append(biomes(r.preferredBiomes()));
        return b.toString();
    }

    static String carver(WorldCarver c) {
        StringBuilder b = new StringBuilder();
        String[] names = c instanceof CaveWorldCarver ? new String[] {"probability", "y", "count", "thickness", "weirdThicknessBias", "roomVerticalRadiusMultiplier", "horizontalRadiusMultiplier", "verticalRadiusMultiplier", "startVerticalRadiusMultiplier", "floorLevel"}
            : new String[] {"probability", "y", "verticalRotation", "shape"};
        List<Object> all = new ArrayList<>();
        for (String n : names) all.add(get(c, n));
        if (!(c instanceof CaveWorldCarver)) { Object s = all.remove(3); for (String n : new String[] {"distanceFactor", "thickness", "widthSmoothness", "horizontalRadiusFactor", "verticalRadiusDefaultFactor", "verticalRadiusCenterFactor", "yScale"}) all.add(get(s, n)); }
        b.append(c instanceof CaveWorldCarver ? "cave" : "canyon");
        for (Object v : all) b.append(" ").append(v instanceof Float f ? bits(f) : v instanceof HeightProvider h ? draws(h) : v instanceof IntProvider p ? draws(p) : v instanceof FloatProvider p ? draws(p) : v.toString());
        return b.toString();
    }

    static String biome(Biome b) {
        StringBuilder out = new StringBuilder(b.hasPrecipitation() + " " + bits(b.getBaseTemperature()) + " " + ((StringRepresentable) get(get(b, "climateSettings"), "temperatureModifier")).getSerializedName() + " carvers");
        for (Holder<?> h : b.getGenerationSettings().getCarvers()) out.append(" ").append(name(h));
        out.append(" features");
        for (HolderSet<?> step : b.getGenerationSettings().features()) { out.append(" ["); for (Holder<?> h : step) out.append(name(h)).append(" "); out.append("]"); }
        return out.toString();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        random = new Random(Long.parseLong(args[1]));
        Path dir = Path.of(args[0]);
        var packs = ServerPacksSource.createVanillaTrustedRepository();
        packs.reload();
        packs.setSelected(List.of("vanilla"));
        List<PackResources> opened = new ArrayList<>(packs.openAllSelected());
        var manager = new MultiPackResourceManager(PackType.SERVER_DATA, opened);
        var initial = RegistryLayer.createRegistryAccess();
        var pending = TagLoader.loadTagsForExistingRegistries(manager, initial.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), pending);
        RegistryAccess.Frozen world = RegistryDataLoader.load(manager, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        Map<ResourceKey<?>, HolderGetter<?>> getters = new HashMap<>();
        for (var c : context) getters.put(c.key(), c);
        world.registries().forEach(e -> getters.put(e.key(), new Getter(e.value())));
        HolderGetter.Provider provider = new HolderGetter.Provider() {
            public <T> Optional<? extends HolderGetter<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) { return Optional.ofNullable((HolderGetter<T>) getters.get(key)); }
        };
        RegistryOps<JsonElement> from = provider.createSerializationContext(JsonOps.INSTANCE);
        RegistryOps<Tag> to = provider.createSerializationContext(NbtOps.INSTANCE);

        Map<String, Codec<Object>> codecs = new HashMap<>();
        for (var s : RegistryDataLoader.WORLD_REGISTRIES) codecs.put(s.key().identifier().getPath(), (Codec<Object>) (Codec) s.elementCodec());

        record Good(String registry, String id, String json, String canonical) {}
        List<Good> good = new ArrayList<>();
        StringBuilder log = new StringBuilder();
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("forms.jsonl"))) {
            for (String registry : BASES.keySet()) {
                int accepted = 0, refused = 0, skipped = 0, whole = 0;
                Codec<Object> read = codecs.get(registry);
                for (String text : cases(registry, 1500)) {
                    unbound = false;
                    JsonObject line = new JsonObject();
                    line.addProperty("r", "minecraft:" + registry);
                    line.addProperty("j", text);
                    String error = null, canonical = null;
                    try {
                        Object value = read.parse(from, StrictJsonParser.parse(text)).getOrThrow();
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        try {
                            NbtIo.writeAnyTag(read.encodeStart(to, value).getOrThrow(), new DataOutputStream(b));
                            canonical = read.encodeStart(from, value).getOrThrow().toString().replace(":Infinity", ":1e60"); // Gson writes what is no JSON.
                            line.addProperty("o", HexFormat.of().formatHex(b.toByteArray()));
                        } catch (Exception e) { line.addProperty("s", e.toString()); }
                    } catch (Exception e) { error = e.toString(); line.addProperty("e", error); }
                    if (error != null && (error.contains("Both alternatives read successfully") || ADDRESS.matcher(error).find() || error.length() > 20000)) { skipped++; continue; }
                    out.write(line.toString());
                    out.newLine();
                    if (error != null) { refused++; continue; }
                    accepted++;
                    if (!unbound && canonical != null) good.add(new Good(registry, "forms:" + registry.substring(9, 11) + whole++, text, canonical));
                }
                log.append(registry + ": accepted " + accepted + ", refused " + refused + ", no single answer " + skipped + ", in the pack " + whole + "\n");
            }
        }

        // The pack as a whole. What stops it is left out and said.
        Path pack = Files.createTempDirectory(dir, "pack"); // Whoever runs this removes it.
        Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"p\",\"min_format\":129,\"max_format\":129}}");
        for (Good g : good) {
            Path p = pack.resolve("data/forms/" + g.registry + "/" + g.id.substring(6) + ".json");
            Files.createDirectories(p.getParent());
            Files.writeString(p, g.json);
        }
        opened.add(new PathPackResources(new PackLocationInfo("own", net.minecraft.network.chat.Component.literal("own"), net.minecraft.server.packs.repository.PackSource.DEFAULT, Optional.empty()), pack));
        var both = new MultiPackResourceManager(PackType.SERVER_DATA, opened);
        RegistryAccess.Frozen loaded;
        try { loaded = RegistryDataLoader.load(both, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join(); }
        catch (Exception e) { StringWriter w = new StringWriter(); e.printStackTrace(new PrintWriter(w)); Files.writeString(dir.resolve("forms.log"), log + "the pack is refused: " + w.toString()); System.exit(1); return; }
        pending.forEach(Registry.PendingTags::apply);
        tags = initial.replaceFrom(RegistryLayer.WORLD, loaded).compositeAccess().createSerializationContext(NbtOps.INSTANCE);
        Path level = Files.createDirectories(dir.resolve("level"));
        var storage = net.minecraft.world.level.storage.LevelStorageSource.createDefault(level).createAccess("w");
        templates = new StructureTemplateManager(both, storage, net.minecraft.util.datafix.DataFixers.getDataFixer(), BuiltInRegistries.BLOCK);
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("form_pack.jsonl"))) {
            for (Good g : good) {
                Object v = loaded.lookupOrThrow(ResourceKey.createRegistryKey(Identifier.parse(g.registry))).getValue(Identifier.parse(g.id));
                JsonObject line = new JsonObject();
                line.addProperty("r", g.registry); line.addProperty("id", g.id); line.addProperty("j", g.json); line.addProperty("c", g.canonical);
                String said = v instanceof Structure s ? structure(s) : v instanceof StructureSet s ? set(s) : v instanceof StructureTemplatePool p ? pool(p) : v instanceof WorldCarver c ? carver(c) : v instanceof Biome b ? biome(b) : "";
                line.addProperty("v", said);
                out.write(line.toString());
                out.newLine();
            }
        }
        Files.writeString(dir.resolve("forms.log"), log + "the pack of " + good.size() + " entries is loaded\n");
        System.exit(0);
    }
}
