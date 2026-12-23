// Tests random vanilla 26.4.1 predicates and conditions on random subjects and records every answer.
//
// Compile and run through tools/java with the classpath of /tmp/mc-oracle/classpath.txt: Rules OUT_DIR
// Writes rules_parts.tsv (items, block states, fluids, bounds, distances, movement, potions).
// Every line starts with its kind. Upper case kinds add a subject, lower case ones test a predicate, given as
// SNBT of vanilla's own encoding, on all subjects; the answers are the bits of a hex string, first bit first.
import com.mojang.serialization.Codec;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.stream.*;
import net.minecraft.advancements.predicates.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.*;

public class Rules extends Loot {
  static RegistryOps<Tag> ops;
  static PrintWriter out;

  static int n(int k) { return r.nextInt(k); }
  static boolean yes(int k) { return r.nextInt(k) == 0; }
  static String any(String... s) { return s[r.nextInt(s.length)]; }
  static String q(String s) { return StringTag.quoteAndEscape(s); }

  static <T> T read(Codec<T> c, String text) {
    try {
      return c.parse(ops, TagParser.create(NbtOps.INSTANCE).parseFully(text)).getOrThrow();
    } catch (Exception e) {
      throw new RuntimeException(text, e);
    }
  }

  static <T> String write(Codec<T> c, T v) { return c.encodeStart(ops, v).getOrThrow().toString(); }

  static String bits(int count, IntPredicate p) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < count; i += 4) {
      int x = 0;
      for (int k = 0; k < 4; k++) if (i + k < count && p.test(i + k)) x |= 1 << k;
      b.append(Character.forDigit(x, 16));
    }
    return b.toString();
  }

  static String list(int least, int most, Supplier<String> one) {
    int k = least + n(most - least + 1);
    StringJoiner j = new StringJoiner(",", "[", "]");
    for (int i = 0; i < k; i++) j.add(one.get());
    return j.toString();
  }

  /** An object with a random part of these fields. Each is a name and a supplier. */
  static String fields(int inverse, Object... f) {
    StringJoiner j = new StringJoiner(",", "{", "}");
    for (int i = 0; i < f.length; i += 2) if (yes(inverse)) j.add(q((String) f[i]) + ":" + ((Supplier<?>) f[i + 1]).get());
    return j.toString();
  }

  static String some(int k, String a, Supplier<String> aa) { return fields(k, a, aa); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb) { return fields(k, a, aa, b, bb); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb, String c, Supplier<String> cc) { return fields(k, a, aa, b, bb, c, cc); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb, String c, Supplier<String> cc, String d, Supplier<String> dd) { return fields(k, a, aa, b, bb, c, cc, d, dd); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb, String c, Supplier<String> cc, String d, Supplier<String> dd, String e, Supplier<String> ee) { return fields(k, a, aa, b, bb, c, cc, d, dd, e, ee); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb, String c, Supplier<String> cc, String d, Supplier<String> dd, String e, Supplier<String> ee, String f, Supplier<String> ff) { return fields(k, a, aa, b, bb, c, cc, d, dd, e, ee, f, ff); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb, String c, Supplier<String> cc, String d, Supplier<String> dd, String e, Supplier<String> ee, String f, Supplier<String> ff, String g, Supplier<String> gg) { return fields(k, a, aa, b, bb, c, cc, d, dd, e, ee, f, ff, g, gg); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb, String c, Supplier<String> cc, String d, Supplier<String> dd, String e, Supplier<String> ee, String f, Supplier<String> ff, String g, Supplier<String> gg, String h, Supplier<String> hh) { return fields(k, a, aa, b, bb, c, cc, d, dd, e, ee, f, ff, g, gg, h, hh); }
  static String some(int k, String a, Supplier<String> aa, String b, Supplier<String> bb, String c, Supplier<String> cc, String d, Supplier<String> dd, String e, Supplier<String> ee, String f, Supplier<String> ff, String g, Supplier<String> gg, String h, Supplier<String> hh, String i, Supplier<String> ii) { return fields(k, a, aa, b, bb, c, cc, d, dd, e, ee, f, ff, g, gg, h, hh, i, ii); }

  static Supplier<String> ints(int lo, int hi) {
    return () -> {
      int a = lo + n(hi - lo + 1), b = lo + n(hi - lo + 1);
      return switch (n(4)) { case 0 -> "" + a; case 1 -> "{min:" + a + "}"; case 2 -> "{max:" + a + "}"; default -> "{min:" + Math.min(a, b) + ",max:" + Math.max(a, b) + "}"; };
    };
  }

  static Supplier<String> doubles(double lo, double hi) {
    return () -> {
      double a = lo + r.nextInt(17) / 16.0 * (hi - lo), b = lo + r.nextDouble() * (hi - lo);
      return switch (n(4)) { case 0 -> a + "d"; case 1 -> "{min:" + a + "d}"; case 2 -> "{max:" + b + "d}"; default -> "{min:" + Math.min(a, b) + "d,max:" + Math.max(a, b) + "d}"; };
    };
  }

  static final Supplier<String> BOOL = () -> any("true", "false");

  static Supplier<String> names(String... s) { return () -> q(any(s)); }

  /** A holder set over these names, or over a tag of the registry. */
  static <T> Supplier<String> holders(ResourceKey<? extends Registry<T>> key, String... s) {
    var reg = access.lookupOrThrow(key);
    List<String> tags = reg.getTags().map(t -> "#" + t.key().location()).sorted().toList();
    return () -> yes(3) && !tags.isEmpty() ? q(pick(tags)) : yes(2) ? q(any(s)) : list(0, 3, names(s));
  }

  static <T> String[] all(ResourceKey<? extends Registry<T>> key) {
    return access.lookupOrThrow(key).listElements().map(h -> h.key().identifier().toString()).sorted().toArray(String[]::new);
  }

  // ---------------------------------------------------------------- components

  static final String[] ENCHANTS = {"minecraft:sharpness", "minecraft:unbreaking", "minecraft:mending", "minecraft:smite", "minecraft:fortune"};
  static final String[] EFFECTS = {"minecraft:speed", "minecraft:poison", "minecraft:regeneration", "minecraft:strength"};
  static final String[] ITEMS = {"minecraft:stone", "minecraft:diamond_sword", "minecraft:iron_chestplate", "minecraft:potion", "minecraft:splash_potion",
      "minecraft:firework_rocket", "minecraft:firework_star", "minecraft:written_book", "minecraft:writable_book", "minecraft:music_disc_cat",
      "minecraft:music_disc_13", "minecraft:music_disc_pigstep", "minecraft:enchanted_book", "minecraft:bundle", "minecraft:red_bundle", "minecraft:shulker_box",
      "minecraft:white_banner", "minecraft:elytra", "minecraft:bow", "minecraft:villager_spawn_egg", "minecraft:axolotl_bucket", "minecraft:golden_boots",
      "minecraft:oak_log", "minecraft:arrow", "minecraft:leather_helmet"};
  static final String[] ATTRS = {"minecraft:attack_damage", "minecraft:armor", "minecraft:max_health"};
  static final String[] SLOTS = {"any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle"};
  static final String[] OPS = {"add_value", "add_multiplied_base", "add_multiplied_total"};
  static final String[] SHAPES = {"small_ball", "large_ball", "star", "creeper", "burst"};
  static final Supplier<String> NBT = () -> some(2, "a", () -> any("1b", "1", "2", "1.5d", "\"x\""), "b", () -> some(2, "c", () -> any("1", "2"), "d", names("p", "q")),
      "l", () -> any("[]", "[1,2]", "[2]", "[1,2,3]", "[{x:1},{x:2,y:1}]", "[{x:1}]", "[{y:1}]", "[B;1b,2b]", "[I;1,2]"), "s", names("x", "y"));
  static final Supplier<String> TEXT = () -> any("\"one\"", "\"two\"", "{text:\"one\"}", "{text:\"one\",color:\"red\"}", "{text:\"one\",extra:[\"b\"]}", "{translate:\"item.minecraft.stone\"}", "[\"one\",\"b\"]");

  static Supplier<String> effects() {
    return () -> "{id:" + q(any(EFFECTS)) + ",amplifier:" + n(3) + "b,duration:" + any("-1", "100", "200", "400") + ",ambient:" + BOOL.get() + ",show_particles:" + BOOL.get() + "}";
  }

  static String star() {
    return "{shape:" + q(any(SHAPES)) + ",colors:[I;1,2],has_trail:" + BOOL.get() + ",has_twinkle:" + BOOL.get() + "}";
  }

  /** A random value for a component, as its codec reads it. */
  static String value(String id, int depth) {
    return switch (id) {
      case "damage" -> "" + n(12);
      case "max_damage" -> "" + (10 + n(8));
      case "enchantments", "stored_enchantments" -> some(2, ENCHANTS[0], () -> "" + (1 + n(5)), ENCHANTS[1], () -> "" + (1 + n(3)), ENCHANTS[2], () -> "1");
      case "potion_contents" -> some(2, "potion", names(all(Registries.POTION)), "custom_effects", () -> list(1, 2, effects()), "custom_color", () -> "" + n(3));
      case "custom_data" -> NBT.get();
      case "container" -> {
        int k = n(4);
        StringJoiner j = new StringJoiner(",", "[", "]");
        for (int i = 0; i < k; i++) j.add("{slot:" + i * 2 + ",item:" + stack(depth + 1) + "}");
        yield j.toString();
      }
      case "bundle_contents" -> list(0, 3, () -> "{id:" + q(any("minecraft:stone", "minecraft:arrow", "minecraft:oak_log")) + ",count:" + (1 + n(5)) + "}");
      case "firework_explosion" -> star();
      case "fireworks" -> "{explosions:" + list(0, 3, Rules::star) + ",flight_duration:" + n(4) + "}";
      case "writable_book_content" -> "{pages:" + list(0, 3, names("p1", "p2", "p3")) + "}";
      case "written_book_content" -> "{pages:" + list(0, 3, TEXT) + ",title:" + q(any("t1", "t2")) + ",author:" + q(any("a1", "a2")) + ",generation:" + n(4) + ",resolved:" + BOOL.get() + "}";
      case "attribute_modifiers" -> list(0, 3, () -> "{type:" + q(any(ATTRS)) + ",id:" + q("m:" + any("x", "y", "z") + n(99)) + ",amount:" + any("1.0d", "2.5d", "-3.0d") + ",operation:" + q(any(OPS)) + ",slot:" + q(any(SLOTS)) + "}");
      case "trim" -> "{material:" + q(any("minecraft:gold", "minecraft:iron", "minecraft:quartz")) + ",pattern:" + q(any("minecraft:coast", "minecraft:dune", "minecraft:wild")) + "}";
      case "jukebox_playable" -> q(any("minecraft:cat", "minecraft:13", "minecraft:pigstep"));
      case "villager/variant" -> q(any(all(Registries.VILLAGER_TYPE)));
      case "item_name", "custom_name" -> TEXT.get();
      case "lore" -> list(0, 2, TEXT);
      case "banner_patterns" -> list(0, 3, () -> "{pattern:" + q(any("minecraft:creeper", "minecraft:rhombus", "minecraft:border")) + ",color:" + q(any("red", "blue")) + "}");
      case "unbreakable", "glider" -> "{}";
      case "rarity" -> q(any("common", "epic"));
      case "dyed_color" -> "" + n(2);
      case "repair_cost" -> "" + n(3);
      case "max_stack_size" -> "" + (60 + n(3));
      case "enchantment_glint_override" -> BOOL.get();
      case "frog/variant" -> q(any("minecraft:cold", "minecraft:warm", "minecraft:temperate"));
      case "cat/variant" -> q(any(all(Registries.CAT_VARIANT)));
      case "wolf/variant" -> q(any(all(Registries.WOLF_VARIANT)));
      case "axolotl/variant" -> q(any("lucy", "wild", "gold"));
      case "sheep/color" -> q(any("red", "white", "pink"));
      case "instrument" -> q(any("minecraft:ponder_goat_horn", "minecraft:seek_goat_horn"));
      case "block_state" -> some(2, "lit", names("true", "false"), "level", names("1", "2"));
      case "tooltip_style", "item_model" -> q(any("minecraft:stone", "a:b"));
      case "base_color" -> q(any("red", "blue"));
      case "map_id" -> "" + n(3);
      default -> throw new RuntimeException(id);
    };
  }

  static final String[] TESTED = {"damage", "enchantments", "stored_enchantments", "potion_contents", "custom_data", "container", "bundle_contents",
      "firework_explosion", "fireworks", "writable_book_content", "written_book_content", "attribute_modifiers", "trim", "jukebox_playable", "villager/variant"};
  static final String[] OTHERS = {"item_name", "custom_name", "lore", "banner_patterns", "unbreakable", "glider", "rarity", "dyed_color", "repair_cost",
      "enchantment_glint_override", "frog/variant", "cat/variant", "wolf/variant", "axolotl/variant", "sheep/color", "instrument", "block_state",
      "tooltip_style", "item_model", "base_color", "map_id"};

  static String component() { return yes(3) ? any(OTHERS) : any(TESTED); }

  static String home(String id) {
    return switch (id) {
      case "damage" -> any("minecraft:diamond_sword", "minecraft:bow", "minecraft:elytra", "minecraft:stone");
      case "potion_contents" -> any("minecraft:potion", "minecraft:splash_potion", "minecraft:arrow");
      default -> any(ITEMS);
    };
  }

  static String stack(int depth) {
    for (;;) {
      String first = component();
      if (depth > 0 && (first.equals("container") || first.equals("bundle_contents"))) continue;
      Map<String, String> parts = new TreeMap<>();
      if (!yes(5)) parts.put("minecraft:" + first, value(first, depth));
      if (first.equals("damage") && yes(2)) parts.put("minecraft:max_damage", value("max_damage", depth));
      for (int i = n(3); i > 0; i--) {
        String c = component();
        if (depth > 0 && (c.equals("container") || c.equals("bundle_contents"))) continue;
        parts.put("minecraft:" + c, value(c, depth));
      }
      if (yes(8)) parts.put("!minecraft:" + any("attribute_modifiers", "enchantments", "jukebox_playable", "damage"), "{}");
      for (String k : List.copyOf(parts.keySet())) if (k.startsWith("!")) parts.remove(k.substring(1));
      boolean worn = parts.containsKey("minecraft:damage") || parts.containsKey("minecraft:max_damage");
      StringJoiner j = new StringJoiner(",", "{", "}");
      parts.forEach((k, v) -> j.add(q(k) + ":" + v));
      String text = "{id:" + q(home(first)) + ",count:" + (worn ? 1 : 1 + n(16)) + ",components:" + j + "}";
      if (ItemStack.CODEC.parse(ops, parse(text)).result().isPresent()) return text;
    }
  }

  static Tag parse(String text) {
    try { return TagParser.create(NbtOps.INSTANCE).parseFully(text); } catch (Exception e) { throw new RuntimeException(text, e); }
  }

  static String many(Supplier<String> one) {
    return some(2, "contains", () -> list(0, 2, one), "count", () -> list(0, 2, () -> "{test:" + one.get() + ",count:" + ints(0, 3).get() + "}"), "size", ints(0, 3));
  }

  static String effectTests() {
    Supplier<String> one = () -> some(3, "amplifier", ints(0, 2), "duration", () -> any("{min:150}", "100", "{max:200}", "-1", "{min:-1,max:3600}"), "ambient", BOOL, "visible", BOOL);
    return some(3, EFFECTS[0], one, EFFECTS[1], one, EFFECTS[2], one, EFFECTS[3], one);
  }

  static String starTest() { return some(3, "shape", names(SHAPES), "has_twinkle", BOOL, "has_trail", BOOL); }

  static String partTest(String id, int depth) {
    return switch (id) {
      case "damage" -> some(2, "durability", ints(0, 20), "damage", ints(0, 12));
      case "enchantments", "stored_enchantments" -> list(0, 2, () -> some(2, "enchantments", holders(Registries.ENCHANTMENT, ENCHANTS), "levels", ints(0, 5)));
      case "potion_contents" -> some(2, "potions", holders(Registries.POTION, all(Registries.POTION)), "effects", () -> many(Rules::effectTests));
      case "custom_data" -> NBT.get();
      case "container", "bundle_contents" -> some(1, "items", () -> many(() -> itemTest(depth + 1)));
      case "firework_explosion" -> starTest();
      case "fireworks" -> some(2, "explosions", () -> many(Rules::starTest), "flight_duration", ints(0, 3));
      case "writable_book_content" -> some(1, "pages", () -> many(names("p1", "p2", "p3")));
      case "written_book_content" -> some(3, "pages", () -> many(TEXT), "author", names("a1", "a2"), "title", names("t1", "t2"), "generation", ints(0, 3), "resolved", BOOL);
      case "attribute_modifiers" -> some(1, "modifiers", () -> many(() -> some(4, "attribute", holders(Registries.ATTRIBUTE, ATTRS), "id", names("m:x1", "m:y2"), "amount", doubles(-3, 3), "operation", names(OPS), "slot", names(SLOTS))));
      case "trim" -> some(2, "material", holders(Registries.TRIM_MATERIAL, "minecraft:gold", "minecraft:iron"), "pattern", holders(Registries.TRIM_PATTERN, "minecraft:coast", "minecraft:dune"));
      case "jukebox_playable" -> some(2, "song", holders(Registries.JUKEBOX_SONG, "minecraft:cat", "minecraft:13"));
      case "villager/variant" -> holders(Registries.VILLAGER_TYPE, all(Registries.VILLAGER_TYPE)).get();
      default -> "{}";
    };
  }

  static String matchers(int depth, String own, boolean items) {
    StringJoiner exact = new StringJoiner(",", "{", "}"), part = new StringJoiner(",", "{", "}");
    int w = n(4);
    if (w == 0 || w == 3) {
      String c = items ? component() : own;
      if (depth > 0 && c.equals("container")) c = "damage";
      exact.add(q("minecraft:" + c) + ":" + value(c, 1));
    }
    if (w == 1 || w == 3) {
      String c = component();
      if (depth > 0 && (c.equals("container") || c.equals("bundle_contents"))) c = "damage";
      part.add(q("minecraft:" + c) + ":" + partTest(c, depth));
    }
    return "components:" + exact + ",predicates:" + part;
  }

  static String itemTest(int depth) {
    StringJoiner j = new StringJoiner(",", "{", "}");
    if (yes(4)) j.add("items:" + holders(Registries.ITEM, ITEMS).get());
    if (yes(5)) j.add("count:" + ints(0, 16).get());
    if (!yes(4)) j.add(matchers(depth, "damage", true));
    return j.toString();
  }

  static void items() {
    List<ItemStack> pool = new ArrayList<>();
    pool.add(ItemStack.EMPTY);
    for (int i = 0; i < 500; i++) pool.add(read(ItemStack.CODEC, stack(0)));
    for (ItemStack s : pool) out.println("I\t" + hex(s));
    for (int i = 0; i < 8000; i++) {
      String text;
      if (i % 4 != 0) text = itemTest(0);
      else {
        // One exact component that some stack has, so that such tests hold often enough.
        ItemStack s = pool.get(1 + n(pool.size() - 1));
        List<TypedDataComponent<?>> l = s.getComponents().stream().filter(c -> c.type().codec() != null).toList();
        TypedDataComponent<?> c = l.get(n(l.size()));
        text = "{components:{" + q(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(c.type()).toString()) + ":" + c.encodeValue(ops).getOrThrow() + "}}";
      }
      ItemPredicate p = read(ItemPredicate.CODEC, text);
      // Packs hold components as their authors wrote them, so half of the lines keep that form.
      out.println("i\t" + (yes(2) ? text : write(ItemPredicate.CODEC, p)) + "\t" + bits(pool.size(), k -> p.test(pool.get(k))));
    }
  }

  // ---------------------------------------------------------------- states

  static <T extends Comparable<T>> String valueName(Property<T> p, int i) { return p.getName(p.getPossibleValues().get(i)); }

  static void stateLine(Block b, String text) {
    StatePropertiesPredicate p = read(StatePropertiesPredicate.CODEC, text);
    List<BlockState> l = b.getStateDefinition().getPossibleStates();
    out.println("s\t" + write(StatePropertiesPredicate.CODEC, p) + "\t" + Block.getId(l.get(0)) + "\t" + l.size() + "\t" + bits(l.size(), k -> p.matches(l.get(k))));
  }

  static void states() {
    Set<Property<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    for (Block b : BuiltInRegistries.BLOCK) {
      Collection<Property<?>> props = b.getStateDefinition().getProperties();
      for (Property<?> p : props) {
        int k = p.getPossibleValues().size();
        String name = q(p.getName());
        if (seen.add(p)) {
          for (int i = 0; i < k; i++) {
            stateLine(b, "{" + name + ":" + q(valueName(p, i)) + "}");
            for (int j = 0; j < k; j++) stateLine(b, "{" + name + ":{min:" + q(valueName(p, i)) + ",max:" + q(valueName(p, j)) + "}}");
            stateLine(b, "{" + name + ":{min:" + q(valueName(p, i)) + "}}");
            stateLine(b, "{" + name + ":{max:" + q(valueName(p, i)) + "}}");
          }
          for (String odd : new String[] {"", "nope", "07", "+3", "-1", "3 ", "TRUE", "99999999999", "\u0663"}) {
            stateLine(b, "{" + name + ":" + q(odd) + "}");
            stateLine(b, "{" + name + ":{min:" + q(odd) + "}}");
            stateLine(b, "{" + name + ":{max:" + q(odd) + "}}");
          }
        } else stateLine(b, "{" + name + ":{min:" + q(valueName(p, n(k))) + ",max:" + q(valueName(p, n(k))) + "}}");
      }
      for (int i = 0; i < 2 && props.size() > 1; i++) {
        StringJoiner j = new StringJoiner(",", "{", "}");
        for (Property<?> p : props) if (yes(2)) j.add(q(p.getName()) + ":" + q(valueName(p, n(p.getPossibleValues().size()))));
        stateLine(b, j.toString());
      }
      if (yes(20)) stateLine(b, "{nothing:\"1\"}");
    }
  }

  static void fluids() {
    Map<FluidState, BlockState> first = new LinkedHashMap<>();
    for (BlockState s : Block.BLOCK_STATE_REGISTRY) first.putIfAbsent(s.getFluidState(), s);
    List<BlockState> pool = List.copyOf(first.values());
    for (BlockState s : pool) out.println("F\t" + Block.getId(s));
    for (int i = 0; i < 600; i++) {
      FluidPredicate p = read(FluidPredicate.CODEC, fluidTest());
      out.println("f\t" + write(FluidPredicate.CODEC, p) + "\t" + bits(pool.size(), k -> {
        FluidState s = pool.get(k).getFluidState();
        return (p.fluids().isEmpty() || s.is(p.fluids().get())) && (p.properties().isEmpty() || p.properties().get().matches(s));
      }));
    }
  }

  static String fluidTest() {
    Supplier<String> level = names("0", "1", "2", "3", "5", "7", "8", "9", "x", "07");
    Supplier<String> bool = names("true", "false", "maybe");
    return some(2, "fluids", holders(Registries.FLUID, all(Registries.FLUID)), "state", () -> some(2,
        "level", () -> yes(2) ? level.get() : some(2, "min", level, "max", level), "source", () -> yes(2) ? bool.get() : some(2, "min", bool, "max", bool)));
  }

  // ---------------------------------------------------------------- numbers

  static double coordinate() {
    return switch (n(5)) { case 0 -> n(9) - 4; case 1 -> (n(65) - 32) / 8.0; case 2 -> r.nextGaussian() * 3; case 3 -> r.nextGaussian() * 1e6; default -> 0; };
  }

  static String distanceTest() {
    return some(3, "x", doubles(0, 4), "y", doubles(0, 4), "z", doubles(0, 4), "horizontal", doubles(0, 6), "absolute", doubles(0, 6));
  }

  static void numbers() {
    double[][] pool = new double[400][];
    for (int i = 0; i < pool.length; i++) {
      double[] a = {coordinate(), coordinate(), coordinate(), 0, 0, 0};
      for (int k = 0; k < 3; k++) a[3 + k] = a[k] + (yes(2) ? n(9) - 4 : r.nextGaussian() * 3);
      pool[i] = a;
      out.println("P\t" + Arrays.stream(a).mapToObj(Double::toString).collect(Collectors.joining("\t")));
    }
    for (int i = 0; i < 1500; i++) {
      DistancePredicate p = read(DistancePredicate.CODEC, distanceTest());
      out.println("x\t" + write(DistancePredicate.CODEC, p) + "\t" + bits(pool.length, k -> { double[] a = pool[k]; return p.matches(a[0], a[1], a[2], a[3], a[4], a[5]); }));
    }
    for (int i = 0; i < 600; i++) {
      MinMaxBounds.Doubles p = read(MinMaxBounds.Doubles.CODEC, doubles(-4, 4).get());
      out.println("n\t" + write(MinMaxBounds.Doubles.CODEC, p) + "\t" + bits(pool.length, k -> p.matches(pool[k][0])) + "\t" + bits(pool.length, k -> p.matchesSqr(pool[k][0] * pool[k][0])));
      MinMaxBounds.Ints v = read(MinMaxBounds.Ints.CODEC, ints(-4, 4).get());
      out.println("z\t" + write(MinMaxBounds.Ints.CODEC, v) + "\t" + bits(pool.length, k -> v.matches((int) pool[k][0])));
    }
  }

  /** `MobEffectsPredicate` on whole lists of effects. */
  static void effectLists() {
    List<Map<Holder<MobEffect>, MobEffectInstance>> pool = new ArrayList<>();
    for (int i = 0; i < 200; i++) {
      Map<Holder<MobEffect>, MobEffectInstance> m = new LinkedHashMap<>();
      for (int k = n(4); k > 0; k--) {
        MobEffectInstance e = read(MobEffectInstance.CODEC, effects().get());
        m.put(e.getEffect(), e);
      }
      pool.add(m);
      out.println("M\t" + m.values().stream().map(Rules::effect).collect(Collectors.joining(";")));
    }
    for (int i = 0; i < 1000; i++) {
      MobEffectsPredicate p = read(MobEffectsPredicate.CODEC, effectTests());
      out.println("m\t" + write(MobEffectsPredicate.CODEC, p) + "\t" + bits(pool.size(), k -> p.matches(pool.get(k))));
    }
  }

  static String effect(MobEffectInstance e) {
    return BuiltInRegistries.MOB_EFFECT.asHolderIdMap().getId(e.getEffect()) + "," + e.getAmplifier() + "," + e.getDuration() + "," + (e.isAmbient() ? 1 : 0) + "," + (e.isVisible() ? 1 : 0);
  }

  public static void main(String[] args) throws Exception {
    load();
    ops = access.createSerializationContext(NbtOps.INSTANCE);
    world = World.make();
    out = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "rules_parts.tsv")));
    items();
    states();
    fluids();
    numbers();
    effectLists();
    out.close();
  }
}
