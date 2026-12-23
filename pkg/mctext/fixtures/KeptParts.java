import com.google.gson.*; import com.mojang.serialization.*;
import java.io.BufferedWriter; import java.nio.file.*; import java.util.*;
import net.minecraft.core.HolderLookup; import net.minecraft.nbt.*;
import net.minecraft.network.chat.*; import net.minecraft.util.GsonHelper;
/** Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" KeptParts.java OUT.tsv COUNT SEED   (uses TextFuzz.java beside it)
 * Writes what vanilla's component codec keeps of components with something wrong in them, and what it says:
 * `nbt|json \t input \t kept|none \t the kept component written back \t ok|err \t error`.
 * First every kind of mistake in every place a component can stand, then pairs of mistakes in one component, then
 * COUNT random ones, of which only those with an error are written. Item components are left out (see TextFuzz). */
public class KeptParts {
  /** Members of a compound, each wrong in its own way, and two that are right. */
  static final String[] FIELDS = {
    "bold:1b", "insertion:\"i\"",
    "color:\"nope\"", "color:\"#12\"", "color:\"#1234567\"", "color:3", "shadow_color:\"x\"", "shadow_color:[1.0f,0.5f]", "shadow_color:[1.0f,0.5f,0.0f,1.0f,1.0f]", "shadow_color:[1.0f,\"a\",0.0f,1.0f,1.0f]", "shadow_color:[1.0f,\"a\",0.0f,1.0f]",
    "bold:\"x\"", "italic:[]", "underlined:{}", "strikethrough:\"1\"", "obfuscated:\"\"", "insertion:1", "font:\"Bad Name\"", "font:2",
    "click_event:1", "click_event:{}", "click_event:{action:\"nope\"}", "click_event:{action:\"open_file\",path:\"x\"}", "click_event:{action:\"open_url\",url:\"ftp://x\"}", "click_event:{action:\"open_url\",url:\"http://a b\"}", "click_event:{action:\"run_command\"}", "click_event:{action:\"suggest_command\",command:\"\u00a7a\"}",
    "click_event:{action:\"change_page\",page:0}", "click_event:{action:\"change_page\",page:\"1\"}", "click_event:{action:\"copy_to_clipboard\",value:1}", "click_event:{action:\"custom\",id:\"Bad Name\"}", "click_event:{action:\"custom\",id:\"a:b\",payload:{x:[]}}",
    "click_event:{action:\"show_dialog\",dialog:\"nope\"}", "click_event:{action:\"show_dialog\",dialog:{type:\"notice\"}}", "click_event:{action:\"show_dialog\",dialog:{type:\"notice\",title:\"t\",pause:\"x\",body:[{type:\"plain_message\",contents:\"c\",width:0}]}}", "click_event:{action:\"show_dialog\",dialog:{type:\"notice\",title:\"t\",external_title:{}}}",
    "hover_event:1", "hover_event:{}", "hover_event:{action:\"nope\"}", "hover_event:{action:\"show_text\"}", "hover_event:{action:\"show_text\",value:{}}", "hover_event:{action:\"show_text\",value:[{},\"kept\"]}", "hover_event:{action:\"show_text\",value:{text:\"h\",color:\"nope\"}}",
    "hover_event:{action:\"show_entity\",id:\"nope\",uuid:[I;1,2,3,4]}", "hover_event:{action:\"show_entity\",id:\"pig\",uuid:[I;1,2]}", "hover_event:{action:\"show_entity\",id:\"pig\",uuid:\"x\"}", "hover_event:{action:\"show_entity\",id:\"pig\",uuid:[I;1,2,3,4],name:{}}", "hover_event:{action:\"show_entity\",id:\"pig\",uuid:[I;1,2,3,4],name:{text:\"n\",bold:\"x\"}}", "hover_event:{action:\"show_entity\"}",
    "hover_event:{action:\"show_item\",id:\"nope\"}", "hover_event:{action:\"show_item\",id:\"stone\",count:0}", "hover_event:{action:\"show_item\",id:\"stone\",count:\"x\"}", "hover_event:{action:\"show_item\",id:\"air\"}", "hover_event:{action:\"show_item\"}",
    "extra:1", "extra:[]", "extra:[{}]", "extra:[\"a\",{},\"b\"]", "extra:[{text:\"a\",color:\"nope\"},1]", "extra:{text:\"a\"}", "extra:[{text:\"a\",extra:[{text:\"b\",font:1},{}]}]", "extra:[1,2]", "extra:\"a\"",
  };
  /** Components wrong in their contents, or no components at all. */
  static final String[] WHOLES = {
    "\"fine\"", "{text:\"fine\"}", "1", "1b", "[]", "{}", "[{}]", "[1,\"a\",{}]", "[I;1]", "[{text:\"a\",color:\"nope\"},\"b\",2]", "{color:\"nope\"}",
    "{text:1}", "{text:1,keybind:\"k\"}", "{type:\"nope\",text:\"a\"}", "{type:1,text:\"a\"}", "{type:\"keybind\",text:\"a\"}", "{type:\"text\",text:\"a\",color:\"nope\"}", "{keybind:[]}",
    "{translate:1}", "{translate:\"k\",with:1}", "{translate:\"k\",with:[]}", "{translate:\"k\",with:[{},\"a\",[],{text:\"b\",bold:\"x\"},2]}", "{translate:\"k\",fallback:1}", "{type:\"translatable\",translate:\"k\",with:[{},\"a\"]}", "{type:\"translatable\",with:[{}]}", "{type:\"translatable\",translate:\"k\",with:\"a\",fallback:[]}",
    "{score:1}", "{score:{name:\"a\"}}", "{score:{name:1,objective:2}}", "{type:\"score\",score:{name:1,objective:\"o\"}}",
    "{selector:\"@e[\"}", "{type:\"selector\",selector:\"@e[\",separator:{}}", "{type:\"selector\",selector:\"@s\",separator:{}}", "{type:\"selector\",selector:\"@s\",separator:{text:\"s\",color:\"nope\"}}", "{selector:\"@s\",separator:{text:\"s\",color:\"nope\"}}",
    "{nbt:\"a[\",storage:\"a:b\"}", "{type:\"nbt\",nbt:\"a[\",storage:\"Bad Name\"}", "{type:\"nbt\",nbt:\"a\",source:\"nope\"}", "{type:\"nbt\",nbt:\"a\",block:\"x\"}", "{type:\"nbt\",nbt:\"a\",storage:\"a:b\",interpret:1b,plain:1b}", "{type:\"nbt\",nbt:\"a\",storage:\"a:b\",separator:{},interpret:\"x\"}", "{type:\"nbt\",nbt:\"a\",storage:\"a:b\",separator:{text:\"s\",bold:\"x\"}}", "{type:\"nbt\",nbt:\"a\",source:\"entity\",entity:\"@e[\"}",
    "{sprite:\"Bad Name\"}", "{type:\"object\",sprite:\"a:b\",atlas:\"Bad Name\"}", "{type:\"object\",object:\"atlas\",sprite:\"a:b\",atlas:\"Bad Name\"}", "{type:\"object\",object:\"atlas\",sprite:\"a:b\",fallback:{}}", "{type:\"object\",object:\"atlas\",sprite:\"a:b\",fallback:{text:\"f\",color:\"nope\"}}", "{type:\"object\",object:\"nope\"}", "{type:\"object\"}",
    "{type:\"object\",object:\"player\",player:\"Bob\",hat:\"x\"}", "{type:\"object\",object:\"player\",player:{name:\"Bob\",id:[I;1]},hat:0b}", "{type:\"object\",object:\"player\",player:{name:1,texture:\"Bad Name\"}}", "{type:\"object\",object:\"player\",player:{name:\"Bob\",properties:[{name:\"a\",value:\"v\"},{name:\"b\"},1]}}", "{type:\"object\",object:\"player\",player:{name:\"Bob\",properties:{a:[\"v\",1],b:2}}}", "{type:\"object\",object:\"player\",player:{name:\"Bob\",model:\"nope\",cape:\"Bad Name\",elytra:\"e\"}}", "{type:\"object\",object:\"player\",player:{name:\"a name that is far too long\"}}", "{type:\"object\",object:\"player\"}",
  };
  /** Where a component can stand; @ is its place. */
  static final String[] PLACES = {
    "@", "[@]", "[@,\"z\"]", "[\"a\",@,\"z\"]", "[\"a\",[@,\"y\"],\"z\"]", "{text:\"p\",extra:[@]}", "{text:\"p\",extra:[\"a\",@,\"z\"]}", "{text:\"p\",extra:[{text:\"q\",extra:[@,\"y\"]}]}", "{text:\"p\",bold:\"x\",extra:[@,{}],insertion:1}",
    "{text:\"p\",hover_event:{action:\"show_text\",value:@}}", "{text:\"p\",hover_event:{action:\"show_text\",value:[\"a\",@]}}", "{text:\"p\",hover_event:{action:\"show_entity\",id:\"pig\",uuid:[I;1,2,3,4],name:@}}", "{text:\"p\",hover_event:{action:\"show_entity\",id:\"nope\",uuid:[I;1,2,3,4],name:@}}",
    "{translate:\"k\",with:[@]}", "{translate:\"k\",with:[\"a\",@,1]}", "{type:\"translatable\",translate:\"k\",with:[@]}", "{type:\"translatable\",translate:\"k\",with:[\"a\",@,1],color:\"nope\"}", "{selector:\"@s\",separator:@}", "{type:\"selector\",selector:\"@s\",separator:@}", "{type:\"nbt\",nbt:\"a\",storage:\"a:b\",separator:@}", "{sprite:\"a:b\",fallback:@}", "{type:\"object\",object:\"atlas\",sprite:\"a:b\",fallback:@}",
    "{text:\"p\",click_event:{action:\"show_dialog\",dialog:{type:\"notice\",title:@}}}", "{text:\"p\",click_event:{action:\"show_dialog\",dialog:{type:\"notice\",title:\"t\",external_title:@}}}", "{text:\"p\",click_event:{action:\"show_dialog\",dialog:{type:\"notice\",title:\"t\",body:[{type:\"plain_message\",contents:@},{type:\"item\",item:\"stone\",description:@}]}}}", "{text:\"p\",click_event:{action:\"show_dialog\",dialog:{type:\"notice\",title:\"t\",action:{label:@,tooltip:@}}}}",
    "{text:\"p\",click_event:{action:\"show_dialog\",dialog:{type:\"multi_action\",title:\"t\",actions:[{label:@},{label:\"b\"}],inputs:[{type:\"boolean\",key:\"k\",label:@},{type:\"single_option\",key:\"o\",label:\"o\",options:[{id:\"a\",display:@},\"b\"]}]}}}",
  };
  static final Set<String> seen = new HashSet<>();
  static BufferedWriter out; static DynamicOps<Tag> nbt; static DynamicOps<JsonElement> json; static int thrown;

  static <T> String answer(DynamicOps<T> ops, T in, boolean wrongOnly) {
    DataResult<Component> res;
    try { res = ComponentSerialization.CODEC.parse(ops, in); } catch (RuntimeException e) { thrown++; return null; }
    if (wrongOnly && !res.isError()) return null;
    String kept = "none\t";
    if (res.resultOrPartial().isPresent()) {
      T back = ComponentSerialization.CODEC.encodeStart(ops, res.resultOrPartial().get()).getOrThrow();
      kept = "kept\t" + TextFuzz.esc(back instanceof JsonElement j ? GsonHelper.toStableString(j) : back.toString());
    }
    return kept + "\t" + (res.isError() ? "err\t" + TextFuzz.esc(res.error().orElseThrow().message()) : "ok\t");
  }
  static void row(boolean asJson, Tag t, boolean wrongOnly, boolean change) throws Exception {
    t = TextFuzz.parse(t.toString());
    String in, said;
    if (asJson) {
      JsonElement e = NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, t);
      e = JsonParser.parseString((change ? TextFuzz.json(e) : e).toString());
      in = e.toString(); said = answer(json, e, wrongOnly);
    } else { in = t.toString(); said = answer(nbt, t, wrongOnly); }
    String line = (asJson ? "json\t" : "nbt\t") + TextFuzz.esc(in) + "\t" + said;
    if (said != null && seen.add(line)) { out.write(line); out.newLine(); }
  }
  static void both(String s) throws Exception { Tag t = TextFuzz.parse(s); row(false, t, false, false); row(true, t, false, false); }

  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
    HolderLookup.Provider reg = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
    nbt = reg.createSerializationContext(NbtOps.INSTANCE); json = reg.createSerializationContext(JsonOps.INSTANCE);
    TextFuzz.r = new Random(Long.parseLong(a[2]));
    int fixed;
    try (BufferedWriter w = Files.newBufferedWriter(Path.of(a[0]))) {
      out = w;
      List<String> wrong = new ArrayList<>(List.of(WHOLES));
      for (String f : FIELDS) wrong.add("{text:\"t\"," + f + "}");
      for (String place : PLACES) for (String c : wrong) both(place.replace("@s", "\0").replace("@", c).replace("\0", "@s"));
      for (String x : FIELDS) for (String y : FIELDS) {
        if (x.substring(0, x.indexOf(':')).compareTo(y.substring(0, y.indexOf(':'))) >= 0) continue;
        both("{text:\"t\"," + x + "," + y + "}");
        both("{text:\"p\",extra:[{text:\"t\"," + x + "},{type:\"nope\"},{text:\"u\"," + y + "}]}");
      }
      fixed = seen.size();
      int seeds = TextFuzz.SEEDS.length + 2 * TextFuzz.DIALOGS.length;
      for (int i = 0; i < Integer.parseInt(a[1]); i++) {
        Tag t = TextFuzz.seed(TextFuzz.r.nextInt(seeds));
        for (int m = 1 + TextFuzz.r.nextInt(4); m > 0; m--) t = TextFuzz.mutate(t);
        if (!TextFuzz.others(t)) row(i % 2 == 1, t, true, true);
      }
    }
    Files.writeString(Path.of(a[0] + ".counts"), "fixed " + fixed + " total " + seen.size() + " thrown " + thrown + "\n");
  }
}
