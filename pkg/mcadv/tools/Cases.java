// Records what vanilla makes of advancement files, whole and broken, for ../file_tests.blood.
// It changes files at random the way pkg/mcpack/tools/CodecCases.java does, whose helpers it uses.
// usage: Cases KEYS OUT_DIR SECONDS SEED    (KEYS: see CodecCases)
// files.jsonl: the first line has the named predicates {"predicates": {id: json}, "ints": ..}. Then a line for each file:
//   {"j": the file's text} and "o" (hex of NbtIo.writeAnyTag of the entry's codec) with "p", the report of
//   `Advancement.validate`, when it has problems, or "u" when it names a predicate nobody has;
//   or "e", the error's message, or "x", the exception thrown instead of an error.
import com.google.gson.*;
import com.mojang.serialization.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.*;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

public class Cases extends CodecCases {
  static final String ENTITY = "{\"type\":\"entity_properties\",\"entity\":\"this\",\"predicate\":{\"entity_type\":\"pig\"}}";
  static final String PLACE = "{\"type\":\"location_check\",\"predicate\":{\"dimension\":\"the_nether\"}}";
  static final String ITEM = "{\"items\":\"stick\",\"count\":{\"min\":2}}";
  static final String DISTANCE = "{\"x\":{\"min\":1},\"y\":2.5,\"z\":{\"max\":3},\"horizontal\":{\"min\":1,\"max\":4},\"absolute\":{\"max\":9}}";
  static final String DAMAGE = "{\"dealt\":{\"min\":2},\"taken\":3.5,\"source_entity\":{\"entity_type\":\"zombie\"},\"blocked\":true,\"type\":{\"tags\":[{\"id\":\"#is_fire\",\"expected\":true}]}}";
  static final String BLOW = "{\"tags\":[{\"id\":\"#is_projectile\",\"expected\":false}],\"direct_entity\":{\"entity_type\":\"arrow\"},\"is_direct\":false}";
  // Every criterion with all its conditions. In a value, E is an entity's condition, and so on.
  static final String[] ALL = {
    "impossible",
    "location,slept_in_bed,tick,hero_of_the_village,voluntary_exile,avoid_vibration,started_riding",
    "player_killed_entity,entity_killed_player,kill_mob_near_sculk_catalyst entity=E killing_blow=" + BLOW,
    "enter_block,slide_down_block blocks=\"honey_block\" state={\"lit\":\"true\",\"level\":{\"min\":\"1\",\"max\":\"3\"}}",
    "inventory_changed slots={\"occupied\":{\"min\":3},\"full\":2,\"empty\":{\"max\":5}} items=[I,{\"items\":\"#logs\"}]",
    "recipe_unlocked recipes=\"minecraft:stick\"",
    "player_hurt_entity entity=E damage=H", "entity_hurt_player damage=H",
    "enchanted_item item=I levels={\"min\":4}",
    "filled_bucket,consume_item,used_totem,shot_crossbow,using_item item=I",
    "brewed_potion potion={\"potions\":[\"swiftness\",\"long_swiftness\"],\"effects\":{\"contains\":[{\"speed\":{\"amplifier\":1}}],\"count\":[{\"test\":{\"speed\":{}},\"count\":2}],\"size\":{\"min\":1}}}",
    "construct_beacon level={\"min\":2,\"max\":4}", "used_ender_eye distance={\"min\":12.5}",
    "summoned_entity,tame_animal entity=E", "bred_animals parent=E partner=E child=E",
    "cured_zombie_villager zombie=E villager=E", "villager_trade villager=E item=I",
    "item_durability_changed item=I durability={\"max\":10} delta=3",
    "levitation distance=D duration={\"min\":40}", "changed_dimension from=\"overworld\" to=\"the_end\"",
    "placed_block,item_used_on_block,allay_drop_item_on_block,default_block_use,any_block_use location=P",
    "effects_changed effects={\"poison\":{\"amplifier\":{\"min\":1},\"duration\":7,\"ambient\":true,\"visible\":false}} source=E",
    "nether_travel,fall_from_height,ride_entity_in_lava start_position={\"position\":{\"y\":{\"min\":300}},\"biomes\":\"plains\"} distance=D",
    "fishing_rod_hooked rod=I entity=E item=I", "channeled_lightning victims=[E,P]", "spear_mobs count=5",
    "killed_by_arrow victims=[E,E] unique_entity_types={\"min\":2} fired_from_weapon=I",
    "bee_nest_destroyed blocks=[\"bee_nest\",\"beehive\"] state={\"honey_level\":\"5\"} item=I num_bees_inside=3",
    "target_hit signal_strength=15 projectile=E", "player_generates_container_loot loot_tables=[\"minecraft:chests/igloo_chest\",\"a:b\"]",
    "thrown_item_picked_up_by_entity,thrown_item_picked_up_by_player,player_interacted_with_entity,player_sheared_equipment item=I entity=E",
    "lightning_strike lightning=E bystander=E", "recipe_crafted,crafter_recipe_crafted recipes=[\"minecraft:stick\"] ingredients=[I,I]",
    "fall_after_explosion start_position={\"position\":{\"y\":5}} distance=D cause=E",
  };
  static final String[] NAMED = {
    "test:tool", "{\"type\":\"match_tool\",\"predicate\":{\"items\":\"stick\"}}",
    "test:pig", ENTITY,
    "test:loop", "{\"type\":\"inverted\",\"term\":\"test:loop\"}",
    "test:both", "{\"type\":\"any_of\",\"terms\":[\"test:tool\",\"test:pig\",\"test:tool\"]}",
    "test:hung", "{\"type\":\"int_value_check\",\"value\":{\"type\":\"conditional\",\"condition\":\"test:tool\",\"on_true\":1,\"on_false\":\"test:level\"},\"test\":1}",
    "test:block", "{\"type\":\"match_block\",\"predicate\":{\"blocks\":\"stone\"}}",
  };

  static final String[] NUMBERS = {
    "test:level", "{\"type\":\"score\",\"target\":\"attacker\",\"score\":\"s\"}",
    "test:sum", "{\"type\":\"add\",\"inputs\":[1,\"test:level\",\"test:sum\"]}",
  };
  // Conditions on numbers: only these ask for more than an advancement may use.
  static String number(int depth) {
    return switch (random.nextInt(depth > 2 ? 4 : 9)) {
      case 0 -> "3";
      case 1 -> "{\"type\":\"score\",\"target\":\"" + pick(List.of("this", "attacker", "direct_attacker", "attacking_player", "target_entity")) + "\",\"score\":\"s\"}";
      case 2 -> "\"test:" + pick(List.of("level", "sum")) + "\"";
      case 3 -> "{\"type\":\"uniform\",\"min\":1,\"max\":4}";
      case 4 -> "{\"type\":\"uniform\",\"min\":" + number(depth + 1) + ",\"max\":" + number(depth + 1) + "}";
      case 5 -> "{\"type\":\"add\",\"inputs\":[" + number(depth + 1) + "," + number(depth + 1) + "]}";
      case 6, 7 -> "{\"type\":\"conditional\",\"condition\":" + condition() + ",\"on_true\":" + number(depth + 1) + (random.nextBoolean() ? "" : ",\"on_false\":" + number(depth + 1)) + "}";
      default -> "{\"type\":\"number_dispatcher\",\"cases\":[{\"condition\":" + condition() + ",\"value\":" + number(depth + 1) + "}],\"default\":" + number(depth + 1) + "}";
    };
  }
  static JsonElement condition() {
    return switch (random.nextInt(12)) {
      case 8, 9 -> StrictJsonParser.parse("{\"type\":\"int_value_check\",\"value\":" + number(0) + ",\"test\":" + (random.nextBoolean() ? "2" : "{\"min\":" + number(1) + "}") + "}");
      case 10 -> StrictJsonParser.parse("{\"type\":\"" + pick(List.of("all_of", "any_of")) + "\",\"terms\":[" + (random.nextInt(4) == 0 ? "" : condition() + "," + condition()) + "]}");
      case 11 -> StrictJsonParser.parse("{\"type\":\"inverted\",\"term\":" + condition() + "}");
      case 0 -> new JsonPrimitive(NAMED[random.nextInt(NAMED.length / 2) * 2]);
      case 1 -> StrictJsonParser.parse("{\"type\":\"killed_by_player\"}");
      case 2 -> StrictJsonParser.parse("{\"type\":\"all_of\",\"terms\":[" + ENTITY + ",{\"type\":\"damage_source_properties\",\"predicate\":{}}]}");
      case 3, 4 -> StrictJsonParser.parse(PLACE);
      default -> StrictJsonParser.parse(ENTITY);
    };
  }
  static JsonElement value(String s) {
    if (s.startsWith("[") && s.contains("E") || s.startsWith("[I")) {
      JsonArray a = new JsonArray();
      for (String x : s.substring(1, s.length() - 1).split(",(?![^{]*\\})")) a.add(value(x));
      return a;
    }
    return switch (s) {
      case "E", "P" -> condition();
      case "I" -> StrictJsonParser.parse(ITEM);
      case "D" -> StrictJsonParser.parse(DISTANCE);
      case "H" -> StrictJsonParser.parse(DAMAGE);
      default -> StrictJsonParser.parse(s);
    };
  }

  static final List<String> DISPLAYS = List.of("{\"icon\":{\"id\":\"stick\"},\"title\":\"a\",\"description\":{\"text\":\"b\",\"color\":\"red\"},\"background\":\"a:b\"}",
    "{\"icon\":{\"id\":\"stick\",\"count\":3},\"title\":{\"translate\":\"x\"},\"description\":\"\",\"frame\":\"goal\",\"show_toast\":false,\"announce_to_chat\":true,\"hidden\":true}");

  static final List<JsonElement> TABLES = new ArrayList<>(), RECIPES = new ArrayList<>();
  static JsonArray listed(List<JsonElement> of) { JsonArray a = new JsonArray(); for (int i = random.nextInt(3); i > 0; i--) a.add(pick(of).deepCopy()); return a; }

  static JsonObject file(String kind, List<String> fields) {
    JsonObject o = new JsonObject(), c = new JsonObject(), t = new JsonObject(), w = new JsonObject();
    if (random.nextInt(3) == 0) o.addProperty("parent", "a:parent");
    if (random.nextInt(3) == 0) o.add("display", StrictJsonParser.parse(DISPLAYS.get(o.has("parent") ? 1 : 0)));
    if (random.nextInt(4) == 0) o.add("rewards", StrictJsonParser.parse("{\"experience\":5,\"loot\":[\"a:b\"],\"recipes\":[\"stick\"],\"function\":\"a:f\"}"));
    t.addProperty("trigger", kind);
    if (random.nextInt(3) > 0) w.add("player", condition());
    // Loot tables and recipes may stand in place, too: the game's own, to be changed.
    if (!TABLES.isEmpty() && random.nextInt(12) == 0) { JsonObject l = new JsonObject(); l.add("loot", random.nextBoolean() ? pick(TABLES).deepCopy() : listed(TABLES)); o.add("rewards", l); }
    for (String f : fields) if (f.startsWith("recipes=") || f.startsWith("loot_tables=") || random.nextInt(4) > 0) w.add(f.substring(0, f.indexOf('=')), value(f.substring(f.indexOf('=') + 1)));
    if (!RECIPES.isEmpty() && random.nextInt(2) == 0) for (String f : List.of("recipes", "loot_tables")) if (w.has(f)) {
      List<JsonElement> of = f.equals("recipes") ? RECIPES : TABLES;
      w.add(f, random.nextBoolean() ? pick(of).deepCopy() : listed(of));
    }
    if (!w.isEmpty()) t.add("conditions", w);
    c.add(pick(List.of("a", "Done it", "\u00fc", "x_y")), t);
    if (random.nextInt(2) == 0) c.add("other", StrictJsonParser.parse("{\"trigger\":\"impossible\"}"));
    o.add("criteria", c);
    if (random.nextInt(3) == 0) {
      JsonArray r = new JsonArray();
      List<String> names = new ArrayList<>(c.keySet());
      if (random.nextInt(4) == 0) names.add(pick(List.of("nobody", "b", "zz")));
      if (random.nextInt(8) == 0) for (int i = random.nextInt(9); i >= 0; i--) names.add("n" + random.nextInt(30));
      if (random.nextInt(6) == 0) names.remove(0);
      for (String n : names) { if (r.isEmpty() || random.nextBoolean()) r.add(new JsonArray()); r.get(r.size() - 1).getAsJsonArray().add(n); }
      if (random.nextInt(8) == 0) r.add(new JsonArray());
      o.add("requirements", r);
    }
    if (random.nextInt(4) == 0) o.addProperty("sends_telemetry_event", random.nextBoolean());
    return o;
  }

  // Any name and any tag is there, as while the packs load. Those of recipes and loot tables are empty,
  // for writing asks for what they hold; the others aren't bound yet.
  static final class Open<T> implements HolderGetter<T> {
    final Getter<T> all;
    final HolderOwner<T> owner;
    final Map<TagKey<T>, HolderSet.Named<T>> tags = new HashMap<>();
    Open(HolderLookup.RegistryLookup<T> known) { all = new Getter<>(known); owner = known; }
    public Optional<Holder.Reference<T>> get(ResourceKey<T> id) { return all.get(id); }
    public Optional<HolderSet.Named<T>> get(TagKey<T> id) {
      return Optional.of(tags.computeIfAbsent(id, k -> {
        try {
          var named = HolderSet.emptyNamed(owner, k);
          if (!k.registry().equals(Registries.RECIPE) && !k.registry().equals(Registries.LOOT_TABLE)) return named;
          var bind = HolderSet.Named.class.getDeclaredMethod("bind", List.class);
          bind.setAccessible(true);
          bind.invoke(named, List.of());
          return named;
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
      }));
    }
    public boolean canSerialize(HolderOwner<T> owner) { return all.canSerialize(owner); }
  }

  static final Pattern ADDRESS = Pattern.compile("[a-zA-Z]@[0-9a-f]{5,8}\\b");
  static final Pattern LISTED = Pattern.compile("Missing: \\[([^\\]]*)\\]\\. Unknown");
  // Vanilla lists the missing criteria in an order that is another one each run. Here they get that of the file.
  static String ordered(String error, JsonElement json) {
    Matcher m = LISTED.matcher(error);
    if (!m.find() || !m.group(1).contains(", ")) return error;
    List<String> of = new ArrayList<>(json.getAsJsonObject().getAsJsonObject("criteria").keySet());
    List<String> names = new ArrayList<>(List.of(m.group(1).split(", ")));
    if (!of.containsAll(names)) throw new IllegalStateException(error);
    names.sort(Comparator.comparingInt(of::indexOf));
    return error.substring(0, m.start(1)) + String.join(", ", names) + error.substring(m.end(1));
  }

  static final Pattern SET = Pattern.compile("in context \\[([^\\]]*)\\]");
  static final List<String> DECLARED = List.of("this_entity", "origin", "tool", "block_state", "block_entity");
  // So is the order in which vanilla shows what a context has: here it is that of the declaration.
  static String sets(String report) {
    return SET.matcher(report).replaceAll(m -> {
      List<String> names = new ArrayList<>(List.of(m.group(1).split(", ")));
      names.sort(Comparator.comparingInt(x -> DECLARED.indexOf(x.substring(x.indexOf(':') + 1))));
      return "in context [" + String.join(", ", names) + "]";
    });
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  public static void main(String[] args) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    random = new Random(Long.parseLong(args[3]));
    keys = new ArrayList<>();
    for (String line : Files.readAllLines(Path.of(args[0]))) GROUPS.add(new LinkedHashSet<>(List.of(line.split(" "))));
    for (Set<String> g : GROUPS) for (String k : g) if (!keys.contains(k)) keys.add(k);
    usual = new HashSet<>(keys);
    var packs = ServerPacksSource.createVanillaTrustedRepository();
    packs.reload();
    packs.setSelected(List.of("vanilla"));
    var manager = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected());
    var initial = RegistryLayer.createRegistryAccess();
    var tags = TagLoader.loadTagsForExistingRegistries(manager, initial.getLayer(RegistryLayer.STATIC));
    List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
    var world = RegistryDataLoader.load(manager, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();

    Map<ResourceKey<?>, HolderGetter<?>> getters = new HashMap<>();
    for (var c : context) getters.put(c.key(), c);
    world.registries().forEach(e -> getters.put(e.key(), e.value()));
    for (var r : RegistryDataLoader.RELOADABLE_REGISTRIES) getters.put(r.key(), new Open(new MappedRegistry(r.key(), Lifecycle.stable())));
    HolderGetter.Provider provider = new HolderGetter.Provider() {
      public <T> Optional<? extends HolderGetter<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) { return Optional.ofNullable((HolderGetter<T>) getters.get(key)); }
    };
    RegistryOps<JsonElement> from = provider.createSerializationContext(JsonOps.INSTANCE);
    RegistryOps<Tag> to = provider.createSerializationContext(NbtOps.INSTANCE);
    var predicates = (HolderGetter<LootItemCondition>) getters.get(Registries.PREDICATE);
    JsonObject named = new JsonObject();
    for (int i = 0; i < NAMED.length; i += 2) {
      named.add(NAMED[i], StrictJsonParser.parse(NAMED[i + 1]));
      LootItemCondition c = LootItemCondition.DIRECT_CODEC.parse(from, named.get(NAMED[i])).getOrThrow();
      var bind = Holder.Reference.class.getDeclaredMethod("bindValue", Object.class);
      bind.setAccessible(true);
      bind.invoke(predicates.get(ResourceKey.create(Registries.PREDICATE, Identifier.parse(NAMED[i]))).get(), c);
    }

    var numbers = (HolderGetter<net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider>) getters.get(Registries.CONTEXT_INT_PROVIDER);
    JsonObject ints = new JsonObject();
    for (int i = 0; i < NUMBERS.length; i += 2) {
      ints.add(NUMBERS[i], StrictJsonParser.parse(NUMBERS[i + 1]));
      var c = net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders.DIRECT_CODEC.parse(from, ints.get(NUMBERS[i])).getOrThrow();
      var bind = Holder.Reference.class.getDeclaredMethod("bindValue", Object.class);
      bind.setAccessible(true);
      bind.invoke(numbers.get(ResourceKey.create(Registries.CONTEXT_INT_PROVIDER, Identifier.parse(NUMBERS[i]))).get(), c);
    }

    for (Registry<?> r : BuiltInRegistries.REGISTRY) {
      List<String> ids = new ArrayList<>();
      r.keySet().forEach(i -> ids.add(i.toString()));
      if (r == BuiltInRegistries.TRIGGER_TYPES) for (String i : ids) SIBLINGS.put(i, ids);
      else for (String i : ids) SIBLINGS.putIfAbsent(i, ids);
    }
    List<JsonElement> seeds = new ArrayList<>();
    Set<String> covered = new TreeSet<>();
    List<String[]> kinds = new ArrayList<>();
    for (String line : ALL) for (String k : line.split(" ")[0].split(",")) { kinds.add(new String[] {k, line}); covered.add("minecraft:" + k); }
    Set<String> there = new TreeSet<>();
    BuiltInRegistries.TRIGGER_TYPES.keySet().forEach(i -> there.add(i.toString()));
    if (!there.equals(covered)) { there.removeAll(covered); throw new IllegalStateException("not all triggers: " + there); }
    for (var e : manager.listResources("advancement", x -> x.getPath().endsWith(".json")).entrySet())
      try (Reader in = e.getValue().openAsReader()) {
        JsonElement j = StrictJsonParser.parse(in);
        gather(j);
        if (!e.getKey().getPath().contains("/recipes/") && j.toString().length() < 3000) seeds.add(j);
      }
    for (String dir : List.of("loot_table", "recipe"))
      for (var e : manager.listResources(dir, x -> x.getPath().endsWith(".json")).entrySet())
        try (Reader in = e.getValue().openAsReader()) {
          JsonElement j = StrictJsonParser.parse(in);
          gather(j);
          if (j.toString().length() < 700) (dir.equals("recipe") ? RECIPES : TABLES).add(j);
        }
    for (String[] k : kinds) for (int i = 0; i < 4; i++) { JsonObject j = file(k[0], fields(k[1])); gather(j); seeds.add(j); }
    usedKeys = new ArrayList<>(VALUES.keySet());
    Collections.sort(usedKeys);
    for (int n = 0; n < 3; n++) keys.addAll(usedKeys);

    long end = System.nanoTime() + Long.parseLong(args[2]) * 1_000_000_000L;
    Set<String> seen = new HashSet<>(), written = new HashSet<>();
    int good = 0, bad = 0, thrown = 0, problems = 0, unbound = 0, tried = 0;
    try (BufferedWriter out = Files.newBufferedWriter(Path.of(args[1]).resolve("files.jsonl"))) {
      JsonObject first = new JsonObject();
      first.add("predicates", named);
      first.add("ints", ints);
      out.write(first + "\n");
      while (System.nanoTime() < end) {
        // The first round takes every trigger as it is.
        boolean whole = tried < 4000;
        JsonElement json;
        if (whole || random.nextInt(4) == 0) { String[] k = kinds.get(tried % kinds.size()); json = file(k[0], fields(k[1])); }
        else json = change(seeds.size() > 900 && random.nextBoolean() ? seeds.get(seeds.size() - 1 - random.nextInt(seeds.size() / 5)) : pick(seeds));
        if (!whole && random.nextInt(4) == 0) json = change(json);
        for (int step = 0; step < 5; step++) {
          String text = json.toString();
          if (text.length() > 1800) break;
          tried++;
          JsonObject line = new JsonObject();
          line.addProperty("j", text);
          Set<String> parts = new TreeSet<>();
          String error = null;
          // Only what vanilla throws is an answer: anything else that goes wrong stops the recorder.
          JsonElement strict = null;
          DataResult<Advancement> got = null;
          Tag written1 = null;
          try {
            strict = StrictJsonParser.parse(text);
            got = Advancement.CODEC.parse(from, strict);
          } catch (Exception e) { error = e.toString(); line.addProperty("x", error); }
          if (error == null && got.isSuccess()) {
            // A tag nobody has can't be written back; vanilla never does that, but refuses the pack for it.
            try { written1 = Advancement.CODEC.encodeStart(to, got.getOrThrow()).getOrThrow(); }
            catch (IllegalStateException e) { if (!e.getMessage().startsWith("Tags not bound")) throw e; break; }
          }
          if (written1 != null) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            NbtIo.writeAnyTag(written1, new DataOutputStream(b));
            line.addProperty("o", HexFormat.of().formatHex(b.toByteArray()));
            shape(json, "", parts);
            ProblemReporter.Collector p = new ProblemReporter.Collector();
            boolean bound = true;
            try { got.getOrThrow().validate(p); }
            catch (IllegalStateException | UnsupportedOperationException e) {
              if (!e.getMessage().contains("unbound") && !e.getMessage().contains("during construction")) throw e;
              bound = false;
            }
            if (!bound) line.addProperty("u", true);
            else if (p.hasAnyProblems()) { line.addProperty("p", sets(p.getReport())); parts.add("?" + kind(p.getReport())); }
          } else if (error == null) { error = ordered(got.error().get().message(), strict); line.addProperty("e", error); }
          if (error != null) {
            for (String p : kind(error).split(";")) parts.add("!" + p);
            // Prints Java objects by their addresses.
            if (error.contains("Both alternatives read successfully") || ADDRESS.matcher(error).find()) break;
          }
          boolean fresh = false;
          for (String p : parts) fresh |= seen.add(p);
          if ((fresh || whole || random.nextInt(40) == 0) && (error == null || error.length() < 20000) && written.add(text)) {
            out.write(line.toString());
            out.newLine();
            if (line.has("o")) good++; else if (line.has("e")) bad++; else thrown++;
            if (line.has("p")) problems++;
            if (line.has("u")) unbound++;
          }
          if (fresh && (error == null || random.nextInt(3) == 0)) seeds.add(json.deepCopy());
          if (whole) break;
          json = json.deepCopy();
          if (error == null || !fill(json, error)) json = change(json);
        }
      }
    }
    System.err.println("RECORDED files tried " + tried + ", read " + good + ", refused " + bad + ", thrown " + thrown + ", with problems " + problems + ", unbound " + unbound + ", kinds " + seen.size());
    System.exit(0);
  }
  // The fields after the names; no value has a space.
  static List<String> fields(String line) { String[] a = line.split(" "); return List.of(a).subList(1, a.length); }
}
