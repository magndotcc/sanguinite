import com.google.gson.*; import com.mojang.serialization.*;
import java.io.BufferedWriter; import java.nio.file.*; import java.util.*;
import net.minecraft.core.HolderLookup; import net.minecraft.nbt.*;
import net.minecraft.network.chat.*; import net.minecraft.util.GsonHelper;
/** Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" TextFuzz.java OUT.tsv COUNT SEED
 * Writes random text components and vanilla's answer: `nbt|json \t input \t ok|err \t what`, where `what` is the
 * component written back in the same format, or the error. Then `link` rows (is this a link a component may
 * open?) and `uuid` rows (`UUID.fromString`), for the two texts with the most ways to be wrong. `bytes` rows give the network NBT that a component
 * read from SNBT is sent as, in hex. Components of items are left out here and are the whole of the output when a fourth argument `items` is given
 * (for the package that knows their codecs). */
public class TextFuzz {
  static Random r;
  static final String[] SEEDS = {
    "{text:\"a\"}", "\"plain\"", "[\"a\",{text:\"b\"},[\"c\"]]", "{text:\"a\",extra:[\"b\",{text:\"c\",bold:1b}]}",
    "{text:\"a\",color:\"red\",shadow_color:[1.0f,0.5f,0.0f,1.0f],bold:1b,italic:0b,underlined:1b,strikethrough:0b,obfuscated:1b,insertion:\"i\",font:\"minecraft:alt\"}",
    "{text:\"a\",color:\"#ff00aa\",shadow_color:-1}", "{type:\"text\",text:\"a\"}",
    "{translate:\"k\",fallback:\"f\",with:[1,2.5d,\"s\",{text:\"t\"},1b,3L]}", "{type:\"translatable\",translate:\"k\",with:[\"a\",{keybind:\"b\"}]}",
    "{keybind:\"key.jump\"}", "{score:{name:\"@s\",objective:\"o\"}}", "{score:{name:\"Bob\",objective:\"o\"}}",
    "{selector:\"@e[type=pig]\",separator:\", \"}", "{type:\"selector\",selector:\"@a\",separator:{text:\"x\"}}",
    "{nbt:\"a.b[0]\",entity:\"@s\",interpret:1b,separator:\"x\"}", "{nbt:\"a\",block:\"1 ~2 3\",plain:1b}", "{nbt:\"a\",storage:\"a:b\"}", "{type:\"nbt\",source:\"storage\",nbt:\"a\",storage:\"a:b\"}", "{nbt:\"a\",source:\"block\",block:\"^1 ^ ^2\"}",
    "{sprite:\"block/stone\",atlas:\"minecraft:blocks\",fallback:\"f\"}", "{object:\"atlas\",sprite:\"a:b\"}", "{player:\"Bob\",hat:0b}", "{object:\"player\",player:{name:\"Bob\",id:[I;1,2,3,4]},fallback:{text:\"x\"}}",
    "{text:\"a\",click_event:{action:\"open_url\",url:\"https://a.b/c\"}}", "{text:\"a\",click_event:{action:\"run_command\",command:\"/x\"}}", "{text:\"a\",click_event:{action:\"suggest_command\",command:\"x\"}}",
    "{text:\"a\",click_event:{action:\"change_page\",page:3}}", "{text:\"a\",click_event:{action:\"copy_to_clipboard\",value:\"v\"}}", "{text:\"a\",click_event:{action:\"custom\",id:\"a:b\",payload:{x:1}}}", "{text:\"a\",click_event:{action:\"show_dialog\",dialog:\"minecraft:server_links\"}}",
    "{text:\"a\",hover_event:{action:\"show_text\",value:{text:\"h\"}}}", "{text:\"a\",hover_event:{action:\"show_text\",value:[\"h\",\"i\"]}}",
    "{text:\"a\",hover_event:{action:\"show_entity\",id:\"minecraft:pig\",uuid:[I;1,2,3,4],name:\"n\"}}", "{text:\"a\",hover_event:{action:\"show_entity\",id:\"pig\",uuid:\"00000001-0002-0003-0004-000000000005\"}}",
    "{text:\"a\",hover_event:{action:\"show_item\",id:\"minecraft:stone\",count:3}}",
    "{player:{name:\"Bob\",id:[I;1,2,3,4],properties:[{name:\"textures\",value:\"v\",signature:\"s\"},{name:\"b\",value:\"w\"},{name:\"textures\",value:\"x\"}]}}", "{player:{properties:{textures:[\"v\",\"w\"],b:[\"x\"],\"a c\":[]},texture:\"a:b\",cape:\"c\",elytra:\"e/f\",model:\"slim\"}}", "{object:\"player\",player:{id:[I;1,2,3,4],model:\"wide\",properties:{a:[\"1\"],b:[\"2\"],c:[\"3\"]}},hat:1b}",
    "{nbt:\"a.\\\"b c\\\"{x:1b}[{y:[1,2]}].c[-3][]\",storage:\"a:b\"}", "{type:\"nbt\",nbt:\"{a:'b'}.c\",source:\"block\",block:\"~1.5 ~ -3\"}", "{type:\"nbt\",nbt:\"a\",source:\"entity\",entity:\"@e[type=pig,limit=2]\"}",
    "{text:\"a\",click_event:{action:\"open_url\",url:\"http://u:p@[1:2::3.4.5.6%e1]:80/p%20q;r?s=t&u#f\"}}", "{text:\"a\",click_event:{action:\"open_url\",url:\"HTTPS://a-b.c1.d:99?x\"}}",
    "{text:\"a\",font:\"a:b\",insertion:\"i\",hover_event:{action:\"show_text\",value:\"v\"},click_event:{action:\"change_page\",page:1},extra:[\"b\"]}",
  };
  static final String[] DIALOGS = {
    "{type:\"notice\",title:\"t\"}",
    "{type:\"minecraft:notice\",title:{text:\"t\",bold:1b},external_title:\"e\",can_close_with_escape:0b,pause:0b,after_action:\"none\",body:{type:\"plain_message\",contents:\"c\",width:100},action:{label:\"l\",tooltip:\"tt\",width:99,action:{type:\"open_url\",url:\"https://a.b\"}}}",
    "{type:\"notice\",title:\"t\",action:{label:{translate:\"gui.ok\"}}}", "{type:\"notice\",title:\"t\",action:{label:{translate:\"gui.ok\"},width:150},after_action:\"wait_for_response\"}",
    "{type:\"confirmation\",title:\"t\",yes:{label:\"y\",action:{type:\"run_command\",command:\"/x\"}},no:{label:\"n\",action:{type:\"dynamic/run_command\",template:\"say $(a) $(b_1)\"}},inputs:[{type:\"text\",key:\"a\",label:\"A\",initial:\"abc\",max_length:5,label_visible:0b,multiline:{max_lines:3,height:20},width:50},{type:\"boolean\",key:\"b_1\",label:\"B\",initial:1b,on_true:\"1\",on_false:\"0\"}]}",
    "{type:\"multi_action\",title:\"t\",actions:[{label:\"a\",action:{type:\"dynamic/custom\",id:\"a:b\",additions:{x:1b,pause:1b}}},{label:\"b\",action:{type:\"custom\",id:\"c\",payload:[1,2]}}],columns:3,exit_action:{label:\"x\",action:{type:\"change_page\",page:2}},inputs:[{type:\"number_range\",key:\"n\",label:\"N\",start:1,end:10,initial:3,step:0.5f,label_format:\"f\",width:77}]}",
    "{type:\"multi_action\",title:\"t\",actions:[{label:\"a\"}],inputs:[{type:\"single_option\",key:\"o\",label:\"O\",label_visible:0b,options:[\"p\",{id:\"q\",display:\"Q\",initial:1b},{id:\"r\",initial:0b}],width:8}]}",
    "{type:\"server_links\",title:\"t\",columns:1,button_width:33,exit_action:{label:\"x\",action:{type:\"copy_to_clipboard\",value:\"v\"}}}",
    "{type:\"dialog_list\",title:\"t\",dialogs:\"#pause_screen_additions\",columns:2,button_width:150}", "{type:\"dialog_list\",title:\"t\",dialogs:[\"server_links\",{type:\"notice\",title:\"u\"}]}", "{type:\"dialog_list\",title:\"t\",dialogs:{type:\"notice\",title:\"u\"},exit_action:{label:\"x\",action:{type:\"show_dialog\",dialog:\"quick_actions\"}}}",
    "{type:\"notice\",title:\"t\",body:[{type:\"item\",item:\"stone\"},{type:\"item\",item:{id:\"minecraft:stick\",count:3},description:{contents:\"d\",width:20},show_decorations:0b,show_tooltip:0b,width:32,height:8},{type:\"item\",item:{id:\"dirt\",count:1},description:{text:\"only text\"}},{type:\"plain_message\",contents:[\"a\",\"b\"]}]}",
    "{type:\"confirmation\",title:\"t\",yes:{label:\"y\",action:{type:\"suggest_command\",command:\"x\"}},no:{label:\"n\",action:{type:\"show_dialog\",dialog:{type:\"notice\",title:\"z\"}}},body:[]}",
  };
  static final String[] ITEMS = {
    "{text:\"a\",hover_event:{action:\"show_item\",id:\"stone\",components:{\"custom_name\":\"x\",\"minecraft:lore\":[\"a\",{text:\"b\",italic:0b}],\"!damage\":{},max_stack_size:5}}}",
    "{text:\"a\",hover_event:{action:\"show_item\",id:\"diamond_sword\",count:2,components:{enchantments:{sharpness:3b},tooltip_display:{hide_tooltip:1b,hidden_components:[\"lore\"]},enchantment_glint_override:1b,unbreakable:{},damage:3}}}",
    "{text:\"a\",hover_event:{action:\"show_item\",id:\"bundle\",components:{bundle_contents:[{id:\"stone\",count:1},{id:\"stick\",count:4,components:{item_name:{text:\"n\",hover_event:{action:\"show_text\",value:\"h\"}}}}]}}}",
    "{text:\"a\",hover_event:{action:\"show_item\",id:\"written_book\",components:{written_book_content:{title:\"t\",author:\"a\",pages:[\"p\",{raw:{translate:\"k\",with:[1,2.5f]},filtered:\"f\"}],resolved:1b,generation:2}}}}",
    "{text:\"a\",hover_event:{action:\"show_item\",id:\"player_head\",components:{profile:{name:\"Bob\"},custom_data:{pause:1b,x:[B;1b]},dyed_color:255,rarity:\"epic\",repair_cost:3,custom_model_data:{floats:[1.0f],flags:[1b,0b],strings:[\"s\"],colors:[1]}}}}",
    "{text:\"a\",hover_event:{action:\"show_item\",id:\"apple\",components:{food:{nutrition:4,saturation:2.4f,can_always_eat:1b},consumable:{consume_seconds:1.6f,animation:\"eat\",has_consume_particles:0b},attribute_modifiers:[{type:\"armor\",id:\"a:b\",amount:1.0d,operation:\"add_value\",slot:\"head\"}],potion_contents:{potion:\"healing\",custom_color:3}}}}",
    "{text:\"a\",click_event:{action:\"show_dialog\",dialog:{type:\"notice\",title:\"t\",body:{type:\"item\",item:{id:\"stone\",components:{custom_name:\"x\",damage:1}}}}}}",
  };
  static final String[] ATOMS = {"\"$(a)\"","\"$(a b)\"","\"$(\"","\"a_\u0660\"","\"notice\"","\"#nope\"","\"#quick_actions\"","\"server_links\"","\"dynamic/custom\"","\"none\"","\"close\"","\"air\"","\"#\uff11\uff26\u0663\"","0.0f","-0.0f","1025","257","99","{type:\"notice\",title:\"\"}","{label:\"a\"}","{contents:\"a\"}","{id:\"a\"}","1","0","-1","3","100","1b","0b","5s","3000000000L","1.5f","-2.5d","1e30d","0.005f","1.0E-5d","\"\"","\"x\"","\"minecraft:nope\"","\"mine@raft:x\"","\"a:b:c\"","\"path/BAD\"","\":x\"","\"é\"","\"q\\\"t\"","\"it's \\\"\"","\"\\\\\"","\"\\u0001\"","\"§a\"","\"@e\"","\"@e[\"","\"a[\"","\"1 2\"","\"stone\"","\"Bad Name\"","\"#12345\"","\"#GG0000\"","\"#1234567\"","\"#-0\"","\"#+0000ff\"","\"#-1\"","\"#80000000\"","\"#-80000000\"","\"#-80000001\"","\"blue\"","\"ftp://x\"","\"https://a b\"","\"http://\"",
    "\"text\"","\"nbt\"","\"object\"","\"open_file\"","\"open_url\"","\"show_item\"","\"show_text\"","\"entity\"","\"block\"","\"storage\"","\"player\"","{}","[]","{a:1}","{\"a b\":\"c\",b:[B;1b,-2b],a:[L;5L]}","{text:\"t\"}","{text:1}","[1,2]","[1,2,3]","[1,2,3,4]","[1,2,3,4,5]","[1,\"a\",3,4]","[1,\"a\",3,4,5]","[I;1,2,3]","[I;1,2,3,4]","[I;]","[B;1b]","[B;1b,2b,3b,4b]","[L;1L,2L,3L,4L]","[1,\"a\",{}]","[\"a\",{}]","[{},{text:\"b\"},[]]","[1.0f,2.0f,-1.0f,0.5f]"};
  static final String[] LINKS = {"http://a.b/c", "https://u:p@h.x:80/p;q?r#s", "http://[1:2:3:4:5:6:7:8]/", "http://[::1]:8", "http://[1::2:3]", "http://[1:2:3:4:5:6:1.2.3.4]", "http://[::1.2.3.4%25en0]/x", "http://[1:2::3.4.5.6%e1]", "http://1.2.3.4:5", "http://a@[::]", "http:a?b", "ftp://x/%41", "a/b?c#d", "//h/p", "http:///p", "http://[abcd:12345::]", "https://ex\u00e4mple.org/\u3042", "http://[a.b]", "http://a..b-:9[]"};
  static final String[] UUIDS = {"00000001-0002-0003-0004-000000000005", "1-2-3-4-5", "+1-2-3-4-+f", "ffffffff-ffff-ffff-ffff-ffffffffffff", "123456789a-12345-6-7-8", "7fffffffffffffff-1-1-1-1", "8000000000000000-1-1-1-1", "1-2-3-4-12345678901234567890", "\u0661-\uff12\uff21-3-4-\u0967f"};
  /** The seeds by number; the dialogs come twice, and stand in a click event. */
  static Tag seed(int i) throws Exception {
    if (i < SEEDS.length) return parse(SEEDS[i]);
    i -= SEEDS.length;
    if (i >= DIALOGS.length && i - DIALOGS.length < ITEMS.length && all) return parse(ITEMS[i - DIALOGS.length]);
    return parse("{text:\"a\",click_event:{action:\"show_dialog\",dialog:" + DIALOGS[i % DIALOGS.length] + "}}");
  }
  static boolean all;
  static Tag parse(String s) throws Exception { return TagParser.create(NbtOps.INSTANCE).parseFully(s); }
  static Tag atom() throws Exception { return parse(r.nextInt(6) == 0 ? SEEDS[r.nextInt(SEEDS.length)] : ATOMS[r.nextInt(ATOMS.length)]); }
  static final String[] KEYS = {"title","external_title","pause","after_action","body","inputs","actions","dialogs","dialog","columns","width","label","tooltip","item","count","contents","description","key","initial","start","end","step","max_length","multiline","options","display","template","additions","payload","yes","no","exit_action","components","text","translate","with","fallback","keybind","score","selector","separator","nbt","interpret","plain","source","entity","block","storage","sprite","atlas","player","hat","object","type","extra","color","shadow_color","bold","font","insertion","click_event","hover_event","action","value","name","id","uuid"};
  static final String CHARS = "[]{}%:/@.?#-~^ \"'\\,=0123abcfgzAFZ+_$()é§\u0665\uff13\uff22\u3000\u0001\ud83d\ude00|";
  /** Changes, adds or removes a few characters. */
  static String edit(String s) {
    for (int n = 1 + r.nextInt(2); n > 0; n--) {
      int i = r.nextInt(s.length() + 1), c = CHARS.codePointAt(r.nextInt(CHARS.length()));
      if (Character.isSurrogate((char) c)) c = 0x1F600;
      int kind = r.nextInt(3), end = kind > 0 && i < s.length() ? i + 1 : i;
      if (i > 0 && i < s.length() && Character.isLowSurrogate(s.charAt(i)) || end < s.length() && end > 0 && Character.isLowSurrogate(s.charAt(end))) continue;
      s = s.substring(0, i) + (kind < 2 ? Character.toString(c) : "") + s.substring(end);
    }
    return s;
  }
  static Tag mutate(Tag t) throws Exception {
    if (t instanceof StringTag s && r.nextInt(3) > 0) return StringTag.valueOf(edit(s.value()));
    if (r.nextInt(5) == 0) return atom();
    if (t instanceof CompoundTag c && !c.isEmpty()) {
      List<String> ks = new ArrayList<>(c.keySet()); Collections.sort(ks); String k = ks.get(r.nextInt(ks.size()));
      switch (r.nextInt(8)) {
        case 0 -> c.remove(k);
        case 1 -> { Tag v = c.get(k); c.remove(k); c.put(KEYS[r.nextInt(KEYS.length)], v); }
        case 2 -> c.put(KEYS[r.nextInt(KEYS.length)], atom());
        default -> c.put(k, mutate(c.get(k)));
      }
      return c;
    }
    if (t instanceof ListTag l && !l.isEmpty()) {
      int i = r.nextInt(l.size());
      switch (r.nextInt(6)) {
        case 0 -> l.remove(i);
        case 1 -> l.add(atom());
        default -> { Tag v = mutate(l.get(i).copy()); ListTag n = new ListTag(); for (int j = 0; j < l.size(); j++) n.add(j == i ? v : l.get(j)); return n; }
      }
      return l;
    }
    return atom();
  }
  /** Item components. */
  static boolean others(Tag t) {
    if (t instanceof CompoundTag c) for (String k : c.keySet()) { if (k.equals("components")) return true; if (others(c.get(k))) return true; }
    if (t instanceof ListTag l) for (Tag x : l) if (others(x)) return true;
    return false;
  }
  /** Turns some values into what only JSON has. */
  static JsonElement json(JsonElement e) {
    if (r.nextInt(40) == 0) return switch (r.nextInt(6)) { case 0 -> JsonNull.INSTANCE; case 1 -> new JsonPrimitive(true); case 2 -> new JsonPrimitive(new java.math.BigDecimal("1.0")); case 3 -> new JsonPrimitive(new java.math.BigDecimal("1E+2")); case 4 -> new JsonPrimitive(1.5); default -> new JsonPrimitive(false); };
    if (e instanceof JsonObject o) { JsonObject n = new JsonObject(); for (var x : o.entrySet()) { boolean flag = x.getValue() instanceof JsonPrimitive p && p.isNumber() && (p.getAsInt() == 0 || p.getAsInt() == 1) && !x.getKey().equals("page") && r.nextInt(8) != 0; n.add(x.getKey(), flag ? new JsonPrimitive(x.getValue().getAsInt() == 1) : json(x.getValue())); } return n; }
    if (e instanceof JsonArray a) { JsonArray n = new JsonArray(); for (var x : a) n.add(json(x)); return n; }
    return e;
  }
  /** Escapes a field; half a surrogate pair becomes U+10F800 + k, as mctext holds it. */
  static String esc(String t) {
    StringBuilder b = new StringBuilder();
    t.codePoints().forEach(c -> b.appendCodePoint(c >= 0xD800 && c < 0xE000 ? 0x10F800 + c - 0xD800 : c));
    String s = b.toString();
    return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r");
  }
  static final Map<String, Integer> thrown = new TreeMap<>();
  /** Null where vanilla itself throws instead of answering. */
  static <T> String answer(DynamicOps<T> ops, T in) {
    DataResult<Component> res;
    try { res = ComponentSerialization.CODEC.parse(ops, in); } catch (RuntimeException e) { thrown.merge(e.toString(), 1, Integer::sum); return null; }
    if (res.isError()) return "err\t" + esc(res.error().orElseThrow().message());
    T out = ComponentSerialization.CODEC.encodeStart(ops, res.getOrThrow()).getOrThrow();
    return "ok\t" + esc(out instanceof JsonElement j ? GsonHelper.toStableString(j) : out.toString());
  }
  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
    HolderLookup.Provider reg = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
    DynamicOps<Tag> nbt = reg.createSerializationContext(NbtOps.INSTANCE);
    DynamicOps<JsonElement> json = reg.createSerializationContext(JsonOps.INSTANCE);
    r = new Random(Long.parseLong(a[2])); int n = Integer.parseInt(a[1]); Set<String> seen = new HashSet<>(); boolean items = a.length > 3;
    try (BufferedWriter w = Files.newBufferedWriter(Path.of(a[0]))) {
      for (int i = 0; i < n + SEEDS.length + DIALOGS.length + ITEMS.length; i++) {
        int seeds = SEEDS.length + DIALOGS.length + ITEMS.length;
        Tag t = seed((all = i < seeds || items) && i < seeds ? i : items ? SEEDS.length + DIALOGS.length + r.nextInt(ITEMS.length) : r.nextInt(SEEDS.length + 2 * DIALOGS.length));
        if (i >= seeds) for (int m = 1 + r.nextInt(3); m > 0; m--) t = mutate(t);
        if (others(t) != items) continue;
        // Read back from its text, so that names in one hash bucket stand in the order a reader finds them.
        t = parse(t.toString());
        String line;
        if (i % 2 == 0) line = "nbt\t" + esc(t.toString()) + "\t" + answer(nbt, t);
        else {
          // Read back from its text, as numbers are when they come from a file.
          JsonElement e = JsonParser.parseString(json(NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, t)).toString());
          line = "json\t" + esc(e.toString()) + "\t" + answer(json, e);
        }
        if (!line.endsWith("\tnull") && seen.add(line)) { w.write(line); w.newLine(); }
        if (i % 2 == 0 && i % 8 == 0 && line.contains("\tok\t")) {
          var bytes = new java.io.ByteArrayOutputStream();
          NbtIo.writeAnyTag(ComponentSerialization.CODEC.encodeStart(nbt, ComponentSerialization.CODEC.parse(nbt, t).getOrThrow()).getOrThrow(), new java.io.DataOutputStream(bytes));
          line = "bytes\t" + esc(t.toString()) + "\tok\t" + HexFormat.of().formatHex(bytes.toByteArray());
          if (seen.add(line)) { w.write(line); w.newLine(); }
        }
      }
      if (items) return;
      for (int i = 0; i < n / 2; i++) {
        boolean link = i % 4 != 0;
        String[] from = link ? LINKS : UUIDS; String t = from[r.nextInt(from.length)];
        for (int m = r.nextInt(4); m > 0; m--) t = edit(t);
        String said;
        try {
          said = "ok\t" + (link ? net.minecraft.util.Util.parseAndValidateUntrustedUri(t) : UUID.fromString(t));
        } catch (java.net.URISyntaxException | IllegalArgumentException e) { said = "err\t" + esc(e.getMessage()); }
        if (said.startsWith("ok") && link) said = "ok\t";
        String line = (link ? "link\t" : "uuid\t") + esc(t) + "\t" + said;
        if (seen.add(line)) { w.write(line); w.newLine(); }
      }
    }
    Files.writeString(Path.of(a[0] + ".thrown"), thrown.toString());
  }
}
