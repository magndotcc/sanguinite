import java.io.BufferedWriter; import java.nio.file.*; import java.util.*;
import com.mojang.serialization.*;
import net.minecraft.core.*; import net.minecraft.core.registries.*; import net.minecraft.nbt.*;
import net.minecraft.resources.*;
/** Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" CodecFuzz.java OUT.tsv COUNT SEED
 * Writes random values for item predicates, particle options and inline features, and vanilla's answer:
 * `kind \t id \t snbt \t error` (empty error: accepted). Values that reach an item
 * component codec are left out. */
public class CodecFuzz {
  static Random r;
  static final String[][] SEEDS = {
    {"count","","3"},{"count","","{min:1,max:5}"},
    {"pred","damage","{durability:{min:1,max:5},damage:3}"},{"pred","damage","{damage:{max:4.7d}}"},
    {"pred","enchantments","[{enchantments:\"minecraft:sharpness\",levels:{min:1}},{levels:3},{enchantments:[\"mending\",\"minecraft:unbreaking\"]}]"},
    {"pred","stored_enchantments","[{enchantments:\"#minecraft:curse\",levels:{max:2}}]"},
    {"pred","potion_contents","{potions:[\"minecraft:swiftness\",\"healing\"],effects:{contains:[{\"minecraft:speed\":{amplifier:1,duration:{min:3},ambient:1b,visible:0b},\"minecraft:haste\":{}}],size:1}}"},
    {"pred","custom_data","{a:1,b:{c:\"x\"}}"},{"pred","custom_data","\"{a:1b,b:[1,2]}\""},
    {"pred","container","{items:{contains:[{items:\"minecraft:dirt\",count:{min:1}},{items:\"#minecraft:planks\",predicates:{damage:{damage:1},\"minecraft:enchantments\":[{levels:1}],lore:{}}}],count:[{test:{items:[\"stone\",\"dirt\"]},count:2}],size:{min:1,max:3}}}"},
    {"pred","bundle_contents","{items:{size:{min:1},count:[{test:{count:4},count:{max:2}}]}}"},
    {"pred","firework_explosion","{shape:\"star\",has_twinkle:1b,has_trail:0b}"},
    {"pred","fireworks","{explosions:{contains:[{shape:\"burst\"}],count:[{test:{has_trail:1b},count:1}],size:2},flight_duration:{min:1,max:3}}"},
    {"pred","writable_book_content","{pages:{contains:[\"hi\",\"there\"],count:[{test:\"x\",count:1}],size:1}}"},
    {"pred","written_book_content","{pages:{contains:[\"hi\",\"there\"],size:1},author:\"me\",title:\"t\",generation:{min:1},resolved:1b}"},
    {"pred","written_book_content","{pages:{contains:[{text:\"a\"},{text:\"b\",bold:1b,extra:[\"c\"]}],count:[{test:{translate:\"k\",with:[1,\"x\"]},count:1}]}}"},
    {"pred","attribute_modifiers","{modifiers:{contains:[{attribute:\"minecraft:armor\",id:\"a:b\",amount:{min:1.5d,max:2.0d},operation:\"add_value\",slot:\"mainhand\"}],size:1}}"},
    {"pred","trim","{material:[\"minecraft:gold\",\"iron\"],pattern:\"minecraft:coast\"}"},
    {"pred","jukebox_playable","{song:\"minecraft:cat\"}"},{"pred","villager/variant","[\"minecraft:plains\",\"desert\"]"},{"pred","villager/variant","\"minecraft:plains\""},
    {"pred","lore","{a:1}"},
    {"particle","dust","{color:[1.0,0.5f,0],scale:2.0}"},{"particle","dust","{color:255,scale:1}"},
    {"particle","dust_color_transition","{from_color:[1.0f,0.0f,0.0f],to_color:1,scale:1.5f}"},
    {"particle","block","{block_state:\"minecraft:stone\"}"},{"particle","block_marker","{block_state:{id:\"minecraft:oak_stairs\",properties:{facing:\"east\"}}}"},
    {"particle","falling_dust","{block_state:{id:\"sand\"}}"},{"particle","dust_pillar","{block_state:\"dirt\"}"},{"particle","block_crumble","{block_state:\"dirt\"}"},
    {"particle","geyser","{water_blocks:3}"},{"particle","geyser_plume","{water_blocks:3}"},{"particle","geyser_base","{water_blocks:3,burst_impulse_base:1.0f}"},{"particle","geyser_poof","{water_blocks:2,burst_impulse_base:2}"},
    {"particle","dragon_breath","{power:1.5f}"},{"particle","effect","{color:-1,power:1.0}"},{"particle","instant_effect","{color:[1f,1f,0f]}"},
    {"particle","entity_effect","{color:[1.0,0.5,0.25,1.0]}"},{"particle","tinted_leaves","{color:-1}"},{"particle","flash","{color:7}"},
    {"particle","sculk_charge","{roll:0.5f}"},{"particle","shriek","{delay:5}"},{"particle","flame","{x:1}"},
    {"particle","item","{item:\"minecraft:stone\"}"},{"particle","item","{item:{id:\"minecraft:diamond\",count:2}}"},
    {"particle","vibration","{destination:{type:\"minecraft:block\",pos:[1,2,3]},arrival_in_ticks:10}"},{"particle","vibration","{destination:{type:\"entity\",source_entity:[I;1,2,3,4],y_offset:1f},arrival_in_ticks:10}"},
    {"particle","trail","{target:[1.0,2.0,3.0],color:255,duration:5}"},{"particle","current_down","{radius:1.0f}"},{"particle","bubble_column_up","{pop_chance:0.5f}"},
    {"style","","{color:\"red\",bold:1b,insertion:\"x\"}"},{"style","","{color:\"#ff00aa\",shadow_color:[1.0f,1.0f,0.0f,1.0f],italic:0b,font:\"minecraft:alt\"}"},{"style","","{click_event:{action:\"open_url\",url:\"https://a.b\"},hover_event:{action:\"show_text\",value:{text:\"a\"}}}"},
    {"feature","","{type:\"minecraft:simple_block\",to_place:{type:\"minecraft:simple\",state:\"minecraft:gold_block\"},schedule_tick:1b}"},
    {"feature","","{type:\"simple_block\",to_place:{id:\"minecraft:oak_log\",properties:{axis:\"x\"}}}"},
    {"feature","","{type:\"simple_block\",to_place:{type:\"simple\",state:{id:\"stone\"}}}"},
  };
  static final String[] ATOMS = {"1","0","-1","3","99","100","1b","0b","5s","3000000000L","1.5f","-2.5d","1e30d","0.005f","4.0f","4.5f","1.0E-5d","NaN","\"\"","\"x\"","\"minecraft:nope\"","\"#minecraft:nope\"","\"#Bad:tag\"","\"mine@raft:x\"","\"a:b:c\"","\"path/BAD\"","\"é\"","\"q\\\"t\"","\"#\"","\":\"","\"minecraft:air\"","\"{a:\"","\"[1]\"","\"stone\"","\"simple\"","\"entity\"","\"block\"","\"east\"","\"star\"","\"mainhand\"","{}","[]","{a:1}","[1,2]","[1,2,3]","[1,2,3,4]","[I;1,2,3]","[I;1,2]","[B;1b]","[L;1L,2L,3L,4L]","[\"minecraft:stone\",\"minecraft:nope\"]","{min:3,max:1}","{min:1}","{min:\"a\",max:\"b\"}","{min:2.5d,max:1.5f}","[1,\"a\",{}]","{type:\"minecraft:block\"}","{id:\"stone\"}","{id:1}","{contains:1,count:{},size:\"x\"}","{shape:1,has_trail:\"a\"}"};
  static Tag atom() throws Exception { return TagParser.create(NbtOps.INSTANCE).parseFully(ATOMS[r.nextInt(ATOMS.length)]); }
  static Tag mutate(Tag t, int budget) throws Exception {
    if (r.nextInt(4) == 0) return atom();
    if (t instanceof CompoundTag c && !c.isEmpty()) {
      List<String> ks = new ArrayList<>(c.keySet()); Collections.sort(ks); String k = ks.get(r.nextInt(ks.size()));
      switch (r.nextInt(8)) {
        case 0 -> c.remove(k);
        case 1 -> { Tag v = c.get(k); c.remove(k); c.put(k + "x", v); }
        case 2 -> c.put("extra", atom());
        default -> c.put(k, mutate(c.get(k), budget));
      }
      return c;
    }
    if (t instanceof ListTag l && !l.isEmpty()) {
      int i = r.nextInt(l.size());
      switch (r.nextInt(6)) {
        case 0 -> l.remove(i);
        case 1 -> l.add(atom());
        default -> { Tag v = mutate(l.get(i).copy(), budget); ListTag n = new ListTag(); for (int j = 0; j < l.size(); j++) n.add(j == i ? v : l.get(j)); return n; }
      }
      return l;
    }
    return atom();
  }
  static boolean usesComponents(Tag t) {
    if (t instanceof CompoundTag c) for (String k : c.keySet()) { if (k.equals("components")) return true; if (usesComponents(c.get(k))) return true; }
    if (t instanceof ListTag l) for (Tag x : l) if (usesComponents(x)) return true;
    return false;
  }
  static String esc(String s) { return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r"); }
  @SuppressWarnings("unchecked")
  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
    HolderLookup.Provider reg = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
    DynamicOps<Tag> ops = reg.createSerializationContext(NbtOps.INSTANCE);
    var f = net.minecraft.commands.arguments.item.ItemPredicateArgument.class.getDeclaredField("PSEUDO_PREDICATES"); f.setAccessible(true);
    var count = (net.minecraft.commands.arguments.item.ItemPredicateArgument.PredicateWrapper) ((Map<?, ?>) f.get(null)).values().iterator().next();
    r = new Random(Long.parseLong(a[2])); int n = Integer.parseInt(a[1]); Set<String> seen = new HashSet<>();
    try (BufferedWriter w = Files.newBufferedWriter(Path.of(a[0]))) {
      for (int i = 0; i < n + SEEDS.length; i++) {
        String[] s = SEEDS[i < SEEDS.length ? i : r.nextInt(SEEDS.length)];
        Tag t = TagParser.create(NbtOps.INSTANCE).parseFully(s[2]);
        if (i >= SEEDS.length) for (int m = 1 + r.nextInt(3); m > 0; m--) t = mutate(t, 0);
        if (usesComponents(t) || t.toString().contains("NaN")) continue;
        Decoder<?> d = switch (s[0]) {
          case "count" -> count.type();
          case "pred" -> { Identifier id = Identifier.parse(s[1]); var p = BuiltInRegistries.DATA_COMPONENT_PREDICATE_TYPE.getValue(id); yield p != null ? p.codec() : MapCodec.unitCodec(1); }
          case "particle" -> BuiltInRegistries.PARTICLE_TYPE.getValue(Identifier.parse(s[1])).codec().codec();
          case "style" -> net.minecraft.network.chat.Style.Serializer.CODEC;
          default -> net.minecraft.world.level.levelgen.feature.Feature.DIRECT_CODEC;
        };
        DataResult<?> res = d.parse(ops, t);
        String line = s[0] + "\t" + s[1] + "\t" + esc(t.toString()) + "\t" + res.error().map(e -> esc(e.message())).orElse("");
        if (seen.add(line)) { w.write(line); w.newLine(); }
      }
    }
  }
}
