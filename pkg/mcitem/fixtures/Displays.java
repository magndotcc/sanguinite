// Records what vanilla 26.4.1 sends about recipes: every recipe's book entries, the property sets and the
// stonecutter's list, ghost recipes, and players' recipe books learning, forgetting, saving and loading.
// Sets whose order is random in vanilla (it differs from run to run) are put in order before vanilla's own
// codecs write them: property sets by name, items by id, known recipes by name.
// Run: Displays OUTFILE
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import io.netty.buffer.Unpooled;
import java.io.PrintWriter;
import java.util.*;
import java.util.stream.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.stats.*;
import net.minecraft.world.flag.*;
import net.minecraft.world.inventory.RecipeBookType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.*;

public class Displays extends Vanilla {
  static PrintWriter out;

  static <T> String wire(StreamCodec<? super RegistryFriendlyByteBuf, T> c, T v) {
    RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
    c.encode(b, v);
    byte[] x = new byte[b.readableBytes()];
    b.readBytes(x);
    return HexFormat.of().formatHex(x);
  }

  static class Watch extends FakeAdvancements {
    int unlocked;

    @Override
    public <T extends net.minecraft.advancements.CriterionTriggerInstance> Map<TriggerInstanceKey, T> getTriggerMapForType(
        net.minecraft.advancements.triggers.CriterionTrigger<T> type) {
      if (type == net.minecraft.advancements.triggers.CriteriaTriggers.RECIPE_UNLOCKED) unlocked++;
      return null;
    }
  }

  @SuppressWarnings("unchecked")
  static String updates(RecipeManager m) throws Exception {
    java.lang.reflect.Constructor<?> k = RecipePropertySet.class.getDeclaredConstructors()[0];
    k.setAccessible(true);
    Map<ResourceKey<RecipePropertySet>, RecipePropertySet> sorted = new LinkedHashMap<>();
    List<ResourceKey<RecipePropertySet>> keys = new ArrayList<>(m.getSynchronizedItemProperties().keySet());
    keys.sort(Comparator.comparing(x -> x.identifier().toString()));
    for (ResourceKey<RecipePropertySet> key : keys) {
      Set<Holder<Item>> items = (Set<Holder<Item>>) get(m.getSynchronizedItemProperties().get(key), "items");
      Set<Holder<Item>> set = items.stream()
          .sorted(Comparator.comparingInt(h -> BuiltInRegistries.ITEM.getId(h.value())))
          .collect(Collectors.toCollection(LinkedHashSet::new));
      sorted.put(key, (RecipePropertySet) k.newInstance(set));
    }
    return wire(ClientboundUpdateRecipesPacket.STREAM_CODEC,
        new ClientboundUpdateRecipesPacket(sorted, m.getSynchronizedStonecutterRecipes()));
  }

  static List<RecipeManager.ServerDisplayInfo> all(RecipeManager m) {
    List<RecipeManager.ServerDisplayInfo> l = new ArrayList<>();
    for (int i = 0; m.getRecipeFromDisplay(new RecipeDisplayId(i)) != null; i++) l.add(m.getRecipeFromDisplay(new RecipeDisplayId(i)));
    return l;
  }

  static void table(RecipeManager m) throws Exception {
    for (RecipeHolder<?> h : m.getRecipes()) {
      int[] n = {0};
      StringBuilder ids = new StringBuilder();
      m.listDisplaysForRecipe(h.id(), e -> ids.append(n[0]++ == 0 ? "" : ",").append(e.id().index()));
      out.println("R\t" + h.id().identifier() + "\t" + (h.value().showNotification() ? 1 : 0) + "\t"
          + (h.value().isSpecial() ? 1 : 0) + "\t" + ids);
    }
    for (RecipeManager.ServerDisplayInfo i : all(m)) out.println("E\t" + i.parent().id().identifier() + "\t" + wire(RecipeDisplayEntry.STREAM_CODEC, i.display()));
    out.println("U\t" + updates(m));
  }

  // ---- made-up recipes ----

  static Random r = new Random(77);
  static List<String> items = new ArrayList<>(), tags = new ArrayList<>();

  static String pick(List<String> l) { return l.get(r.nextInt(l.size())); }

  static String item() { return "\"" + pick(items) + "\""; }

  static String ing() {
    int k = r.nextInt(6);
    if (k < 2) return "\"#" + pick(tags) + "\"";
    if (k < 4) return item();
    return "[" + r.ints(1 + r.nextInt(4), 0, items.size()).distinct().mapToObj(i -> "\"" + items.get(i) + "\"").collect(Collectors.joining(",")) + "]";
  }

  static String parts() {
    String[] some = {
      "\"minecraft:custom_name\":{\"text\":\"Odd\",\"color\":\"red\"}", "\"minecraft:potion_contents\":{\"potion\":\"minecraft:healing\",\"custom_color\":77}",
      "\"minecraft:dyed_color\":1193046", "\"minecraft:enchantments\":{\"minecraft:sharpness\":3}", "\"minecraft:lore\":[\"a\",{\"text\":\"b\",\"bold\":true}]",
      "\"!minecraft:food\":{}", "\"minecraft:max_damage\":50", "\"minecraft:custom_data\":{\"a\":1}", "\"minecraft:suspicious_stew_effects\":[{\"id\":\"minecraft:speed\",\"duration\":7}]",
      "\"minecraft:potion_contents\":{\"custom_effects\":[{\"id\":\"minecraft:speed\",\"amplifier\":2,\"duration\":40}]}", "\"dye\":\"red\"" };
    return ",\"components\":{" + some[r.nextInt(some.length)] + "}";
  }

  static String result(boolean bare) {
    if (r.nextInt(6) == 0) return item();
    String s = bare && r.nextBoolean() ? "" : "\"id\":" + item() + ",";
    s += "\"count\":" + (1 + r.nextInt(12));
    return "{" + s + (r.nextInt(3) == 0 ? parts() : "") + "}";
  }

  static String common(String type, String... cats) {
    String s = "{\"type\":\"minecraft:" + type + "\"";
    if (cats.length > 0 && r.nextInt(4) > 0) s += ",\"category\":\"" + cats[r.nextInt(cats.length)] + "\"";
    if (cats.length > 0 && r.nextBoolean()) s += ",\"group\":\"g" + r.nextInt(12) + "\"";
    if (r.nextInt(3) == 0) s += ",\"show_notification\":" + r.nextBoolean();
    return s;
  }

  static final String[] CRAFT = {"building", "redstone", "equipment", "misc"}, COOK = {"food", "blocks", "misc"};

  static String made() {
    switch (r.nextInt(9)) {
      case 0: {
        int w = 1 + r.nextInt(3), h = 1 + r.nextInt(3);
        String keys = r.nextInt(3) == 0 ? "é#字" : "ABC";
        Set<Character> used = new LinkedHashSet<>();
        List<String> rows = new ArrayList<>();
        for (int y = 0; y < h; y++) {
          StringBuilder b = new StringBuilder();
          for (int x = 0; x < w; x++) {
            char c = x == 0 && y == 0 || r.nextInt(4) > 0 ? keys.charAt(r.nextInt(3)) : ' ';
            if (r.nextInt(5) == 0 && y > 0) c = ' ';
            b.append(c);
            if (c != ' ') used.add(c);
          }
          rows.add("\"" + b + "\"");
        }
        return common("crafting_shaped", CRAFT) + ",\"pattern\":[" + String.join(",", rows) + "],\"key\":{"
            + used.stream().map(c -> "\"" + c + "\":" + ing()).collect(Collectors.joining(",")) + "},\"result\":" + result(false) + "}";
      }
      case 1:
        return common("crafting_shapeless", CRAFT) + ",\"ingredients\":[" + IntStream.range(0, 1 + r.nextInt(9)).mapToObj(i -> ing()).collect(Collectors.joining(","))
            + "],\"result\":" + result(false) + "}";
      case 2: {
        int a = 1 + r.nextInt(8), b = a + r.nextInt(9 - a);
        String count = r.nextInt(3) == 0 ? "" : r.nextBoolean() ? ",\"material_count\":" + a : ",\"material_count\":{\"min\":" + a + ",\"max\":" + b + "}";
        return common("crafting_transmute", CRAFT) + ",\"input\":" + ing() + ",\"material\":" + ing() + count
            + (r.nextBoolean() ? ",\"add_material_count_to_result\":" + r.nextBoolean() : "") + ",\"result\":" + result(true) + "}";
      }
      case 3:
        return common("crafting_dye", CRAFT) + ",\"target\":" + ing() + ",\"dye\":" + ing() + ",\"result\":" + result(false) + "}";
      case 4:
        return common("crafting_imbue", CRAFT) + ",\"source\":" + ing() + ",\"material\":" + ing() + ",\"result\":" + result(false) + "}";
      case 5: {
        String t = new String[] {"smelting", "blasting", "smoking", "campfire_cooking"}[r.nextInt(4)];
        return common(t, COOK) + ",\"ingredient\":" + ing() + ",\"cookingtime\":" + (1 + r.nextInt(900))
            + (r.nextBoolean() ? ",\"experience\":" + r.nextInt(100) / 8.0 : "") + ",\"result\":" + result(false) + "}";
      }
      case 6:
        return common("stonecutting") + ",\"ingredient\":" + ing() + ",\"result\":" + result(false) + "}";
      case 7:
        return common("smithing_transform") + (r.nextBoolean() ? ",\"template\":" + ing() : "") + ",\"base\":" + ing()
            + (r.nextBoolean() ? ",\"addition\":" + ing() : "") + ",\"result\":" + result(false) + "}";
      default: {
        String p = r.nextInt(3) > 0 ? "\"minecraft:" + new String[] {"sentry", "vex", "bolt", "wild"}[r.nextInt(4)] + "\""
            : "{\"asset_id\":\"a:odd\",\"description\":{\"text\":\"Odd\"},\"decal\":" + r.nextBoolean() + "}";
        return common("smithing_trim") + ",\"template\":" + ing() + ",\"base\":" + ing() + ",\"addition\":" + ing() + ",\"pattern\":" + p + "}";
      }
    }
  }

  static void madeUp(int count) throws Exception {
    MappedRegistry<Recipe<?>> reg = new MappedRegistry<>(Registries.RECIPE, Lifecycle.stable());
    var ops = access.createSerializationContext(JsonOps.INSTANCE);
    for (int i = 0; i < count; i++) {
      String json = made();
      Recipe<?> x = Recipe.DIRECT_CODEC.parse(ops, JsonParser.parseString(json)).getOrThrow(m -> new RuntimeException(m + " in " + json));
      String name = String.format("a:r%04d", i);
      reg.register(ResourceKey.create(Registries.RECIPE, Identifier.parse(name)), x, RegistrationInfo.BUILT_IN);
      out.println("J\t" + name + "\t" + json);
    }
    reg.freeze();
    RecipeManager m = new RecipeManager(HolderLookup.Provider.create(Stream.of(reg)));
    m.finalizeRecipeLoading(FeatureFlags.DEFAULT_FLAGS);
    out.println("T\tmade");
    table(m);
  }

  // ---- recipe books ----

  static Comparator<ResourceKey<Recipe<?>>> byName = Comparator.comparing(k -> k.identifier().toString());

  static ServerRecipeBook book() {
    ServerRecipeBook b = new ServerRecipeBook((id, o) -> recipes.listDisplaysForRecipe(id, o));
    set(b, "known", new TreeSet<>(byName));
    set(b, "highlight", new TreeSet<>(byName));
    return b;
  }

  static String saved(ServerRecipeBook b) {
    Tag t = ServerRecipeBook.Packed.CODEC.encodeStart(NbtOps.INSTANCE, b.pack()).getOrThrow();
    return new SnbtPrinterTagVisitor("", 0, new ArrayList<>()).visit(t).replace("\n", " ");
  }

  static String packet(Packet<?> p) {
    if (p instanceof ClientboundRecipeBookAddPacket x) return "P\tadd\t" + wire(ClientboundRecipeBookAddPacket.STREAM_CODEC, x);
    if (p instanceof ClientboundRecipeBookRemovePacket x) return "P\tremove\t" + wire(ClientboundRecipeBookRemovePacket.STREAM_CODEC, x);
    if (p instanceof ClientboundRecipeBookSettingsPacket x) return "P\tsettings\t" + wire(ClientboundRecipeBookSettingsPacket.STREAM_CODEC, x);
    throw new RuntimeException(p.toString());
  }

  static void books(int sessions) throws Exception {
    List<RecipeHolder<?>> every = new ArrayList<>(recipes.getRecipes());
    int displays = all(recipes).size();
    List<String> lines = new ArrayList<>();
    Log log = lines::add;
    for (int s = 0; s < sessions; s++) {
      out.println("B\t" + s);
      Random q = new Random(5000 + s);
      FakePlayer p = FakePlayer.make(FakeLevel.make(log), log, x -> 0, s);
      p.packets = Displays::packet;
      Watch w = blank(Watch.class);
      w.log = log;
      p.advancements = w;
      ServerRecipeBook b = book();
      set(p, "recipeBook", b);
      for (int step = 0; step < 14; step++) {
        lines.clear();
        w.unlocked = 0;
        int op = q.nextInt(10);
        if (op < 5) {
          int n = q.nextInt(14) == 0 ? every.size() : q.nextInt(3) == 0 ? q.nextInt(300) : q.nextInt(6);
          List<RecipeHolder<?>> some = new ArrayList<>();
          if (n == every.size()) some.addAll(every);
          else for (int i = 0; i < n; i++) some.add(every.get(q.nextInt(every.size())));
          String names = n == every.size() ? "*" : some.stream().map(h -> h.id().identifier().toString()).collect(Collectors.joining(","));
          if (op < 3) {
            int got = p.awardRecipes(some);
            out.println("A\t" + names + "\t" + got + "\t" + w.unlocked);
          } else out.println("D\t" + names + "\t" + p.resetRecipes(some));
        } else if (op == 5) {
          int d = q.nextInt(displays + 4) - 2;
          RecipeManager.ServerDisplayInfo e = recipes.getRecipeFromDisplay(new RecipeDisplayId(d));
          if (e != null) b.removeHighlight(e.parent().id());
          out.println("H\t" + d);
        } else if (op == 6) {
          RecipeBookType t = RecipeBookType.values()[q.nextInt(4)];
          boolean open = q.nextBoolean(), filter = q.nextBoolean();
          b.setBookSetting(t, open, filter);
          out.println("S\t" + t.ordinal() + "\t" + (open ? 1 : 0) + "\t" + (filter ? 1 : 0));
        } else if (op == 7) {
          b.sendInitialRecipeBook(p);
          out.println("I");
        } else {
          CompoundTag t = (CompoundTag) ServerRecipeBook.Packed.CODEC.encodeStart(NbtOps.INSTANCE, b.pack()).getOrThrow();
          switch (q.nextInt(9)) {
            case 0 -> t.getListOrEmpty("recipes").add(StringTag.valueOf("a:gone"));
            case 1 -> { t.getListOrEmpty("toBeDisplayed").add(StringTag.valueOf("minecraft:torch")); t.getListOrEmpty("toBeDisplayed").add(StringTag.valueOf("gone")); }
            case 2 -> t.remove("recipes");
            case 3 -> t.remove("toBeDisplayed");
            case 4 -> { t.putString("isGuiOpen", "yes"); }
            case 5 -> { t.putInt("isSmokerGuiOpen", 3); t.remove("isFurnaceGuiOpen"); }
            case 6 -> t.getListOrEmpty("recipes").add(StringTag.valueOf("Bad Name"));
            case 7 -> t.getListOrEmpty("recipes").add(IntTag.valueOf(4));
            default -> t.getListOrEmpty("recipes").add(StringTag.valueOf("torch"));
          }
          ServerRecipeBook fresh = book();
          int[] lost = {0};
          ServerRecipeBook.Packed.CODEC.parse(NbtOps.INSTANCE, t).resultOrPartial()
              .ifPresent(x -> fresh.loadUntrusted(x, id -> {
                boolean known = recipes.byKey(id).isPresent();
                if (!known) lost[0]++;
                return known;
              }));
          b = fresh;
          set(p, "recipeBook", b);
          out.println("L\t" + new SnbtPrinterTagVisitor("", 0, new ArrayList<>()).visit(t).replace("\n", " ") + "\t" + lost[0]);
        }
        for (String l : lines) out.println(l);
        if (op > 7 || step == 13) out.println("W\t" + saved(b));
      }
    }
  }

  public static void main(String[] a) throws Exception {
    load();
    out = new PrintWriter(a[0], java.nio.charset.StandardCharsets.UTF_8);
    long off = BuiltInRegistries.ITEM.stream().filter(i -> !i.isEnabled(FeatureFlags.DEFAULT_FLAGS)).count();
    out.println("O\t" + off);
    BuiltInRegistries.ITEM.keySet().stream().map(Identifier::toString).sorted().filter(s -> !s.equals("minecraft:air")).forEach(items::add);
    BuiltInRegistries.ITEM.getTags().filter(t -> t.size() > 0).map(t -> t.key().location().toString()).sorted().forEach(tags::add);
    out.println("T\tvanilla");
    table(recipes);
    List<RecipeManager.ServerDisplayInfo> every = all(recipes);
    for (int i = 0; i < every.size(); i += 7) {
      int c = i % 101;
      out.println("G\t" + i + "\t" + c + "\t" + wire(ClientboundPlaceGhostRecipePacket.STREAM_CODEC, new ClientboundPlaceGhostRecipePacket(c, every.get(i).display().display())));
    }
    books(60);
    madeUp(3000);
    out.close();
  }
}
