// Records what vanilla 26.4.1's menus do: random sessions of clicks, buttons, renames, trades,
// recipe placements and closings go through the real packet handlers, and every packet, drop, cost
// and slot is written down. See `menu_fixture_tests.blood` for the reader.
// Run: java Menus.java OUT_DIR [sessions per menu] [menu name]
import it.unimi.dsi.fastutil.ints.*;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.*;
import net.minecraft.util.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.equine.*;
import net.minecraft.world.entity.animal.nautilus.*;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.Items;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.saveddata.maps.*;

public class Menus {
  static PrintWriter out;
  static Random r;
  static List<ItemStack> table;
  static Map<String, Integer> seen;

  static int id(ItemStack s) {
    if (s.isEmpty()) return 0;
    String h = Vanilla.hex(s);
    Integer known = seen.get(h);
    if (known != null) return known;
    int n = seen.size() + 1;
    seen.put(h, n);
    table.add(s.copy());
    out.println("S\t" + n + "\t" + h);
    return n;
  }

  static final String[] KINDS = {
    "inventory", "chest1", "chest2", "chest3", "chest4", "chest5", "chest6", "dispenser", "crafter", "jukebox", "anvil",
    "beacon", "blast_furnace", "brewing_stand", "crafting", "enchantment", "furnace", "grindstone", "hopper", "lectern",
    "loom", "merchant", "shulker_box", "smithing", "smoker", "cartography", "stonecutter", "horse", "llama", "donkey", "nautilus"
  };

  public static void main(String[] args) throws Exception {
    Vanilla.load();
    Path dir = Path.of(args[0]);
    Files.createDirectories(dir);
    int sessions = args.length > 1 ? Integer.parseInt(args[1]) : 30;
    pools();
    for (String kind : KINDS) {
      if (args.length > 2 && !args[2].equals(kind)) continue;
      out = new PrintWriter(Files.newBufferedWriter(dir.resolve("menu_" + kind + ".tsv"), StandardCharsets.UTF_8));
      seen = new HashMap<>();
      table = new ArrayList<>();
      r = new Random(kind.hashCode() * 31L + 7);
      for (int i = 0; i < sessions; i++) new Session(kind, i).run();
      out.println("END");
      out.close();
    }
    BOOMS.forEach((k, v) -> System.err.println(v + " x " + k));
    System.exit(0);
  }

  // ------------------------------------------------------------------ stacks

  static Map<String, List<Item>> pool = new HashMap<>();

  static Item item(String n) {
    return BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(n)).orElseThrow(() -> new RuntimeException(n));
  }

  static List<Item> items(String names) {
    List<Item> v = new ArrayList<>();
    for (String n : names.split(" ")) v.add(item(n));
    return v;
  }

  static List<Item> tag(TagKey<Item> t) {
    List<Item> v = new ArrayList<>();
    for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(t)) v.add(h.value());
    return v;
  }

  static void pools() {
    pool.put("any", items("stone dirt cobblestone oak_planks stick torch egg snowball ender_pearl apple bread diamond emerald"
        + " iron_ingot bucket water_bucket milk_bucket honey_bottle glass_bottle potion cake saddle oak_sign paper book arrow"));
    pool.put("anvil", items("iron_sword diamond_pickaxe iron_ingot diamond enchanted_book enchanted_book book bow elytra phantom_membrane"
        + " shield oak_planks golden_helmet gold_ingot turtle_helmet turtle_scute stone name_tag mace breeze_rod trident netherite_sword netherite_ingot"));
    pool.put("beacon", tag(ItemTags.BEACON_PAYMENT_ITEMS));
    pool.put("furnace", items("iron_ore raw_iron raw_gold beef potato oak_log cobblestone sand coal charcoal coal_block lava_bucket bucket"
        + " wet_sponge oak_planks stick iron_sword kelp dried_kelp_block blaze_rod bamboo cactus netherrack"));
    pool.put("brewing_stand", items("potion splash_potion lingering_potion glass_bottle nether_wart redstone glowstone_dust gunpowder blaze_powder"
        + " sugar dragon_breath spider_eye fermented_spider_eye water_bucket ghast_tear"));
    pool.put("crafting", items("oak_planks oak_log stick cobblestone iron_ingot gold_ingot diamond redstone string paper leather map compass"
        + " red_dye blue_dye white_wool gunpowder firework_star book feather ink_sac milk_bucket sugar egg wheat honey_bottle glass_bottle"
        + " filled_map written_book writable_book leather_chestplate iron_sword shield white_banner arrow lingering_potion slime_ball coal"));
    pool.put("enchantment", items("lapis_lazuli lapis_lazuli lapis_lazuli lapis_lazuli iron_sword diamond_pickaxe book book book bow golden_chestplate"
        + " trident crossbow fishing_rod elytra iron_boots netherite_axe mace leather_helmet"));
    pool.put("grindstone", items("iron_sword diamond_pickaxe enchanted_book iron_sword diamond_pickaxe bow golden_helmet shield book stone elytra carved_pumpkin"));
    pool.put("lectern", items("written_book writable_book"));
    List<Item> loom = new ArrayList<>(tag(ItemTags.LOOM_PATTERNS));
    loom.addAll(items("white_banner red_banner black_banner white_banner red_dye blue_dye black_dye white_dye yellow_dye green_dye lime_dye"));
    pool.put("loom", loom);
    pool.put("merchant", items("emerald emerald emerald emerald_block wheat paper book compass diamond potato coal rotten_flesh string iron_ingot"));
    pool.put("shulker_box", items("shulker_box red_shulker_box stone diamond bundle egg iron_sword"));
    List<Item> smith = new ArrayList<>(tag(ItemTags.TRIM_MATERIALS));
    smith.addAll(items("netherite_upgrade_smithing_template netherite_upgrade_smithing_template netherite_ingot netherite_ingot netherite_ingot diamond_sword"
        + " diamond_chestplate iron_boots coast_armor_trim_smithing_template bolt_armor_trim_smithing_template leather_helmet diamond_hoe stone"));
    pool.put("smithing", smith);
    pool.put("cartography", items("filled_map filled_map filled_map map paper glass_pane compass filled_map"));
    pool.put("stonecutter", items("stone cobblestone stone_bricks andesite quartz_block copper_block cut_copper sandstone deepslate dirt oak_planks purpur_block"));
    pool.put("mount", items("saddle iron_horse_armor diamond_horse_armor leather_horse_armor white_carpet red_carpet blue_carpet hay_block"
        + " iron_nautilus_armor diamond_nautilus_armor copper_horse_armor saddle"));
    pool.put("crafter", pool.get("crafting"));
    pool.put("jukebox", items("music_disc_cat music_disc_13 music_disc_blocks stone"));
    pool.put("wear", items("iron_helmet diamond_chestplate golden_leggings leather_boots elytra carved_pumpkin player_head shield turtle_helmet"));
  }

  static <T> T pick(List<T> v) {
    return v.get(r.nextInt(v.size()));
  }

  static String poolOf(String kind) {
    return switch (kind) {
      case "furnace", "blast_furnace", "smoker" -> "furnace";
      case "inventory" -> "crafting";
      case "horse", "llama", "donkey", "nautilus" -> "mount";
      default -> pool.containsKey(kind) ? kind : "any";
    };
  }

  static ItemStack randomStack(String kind, int depth) {
    int k = r.nextInt(100);
    Item it;
    if (k < 62) it = pick(pool.get(poolOf(kind)));
    else if (k < 80) it = pick(pool.get("any"));
    else if (k < 88) it = pick(pool.get("wear"));
    else if (k < 94) it = r.nextBoolean() ? Items.BUNDLE : item("red_bundle");
    else it = BuiltInRegistries.ITEM.byId(1 + r.nextInt(BuiltInRegistries.ITEM.size() - 1));
    ItemStack s = new ItemStack(it);
    dress(s, kind, depth);
    int max = s.getMaxStackSize();
    int n = r.nextInt(5);
    s.setCount(n == 0 ? max : n == 1 ? 1 : 1 + r.nextInt(max));
    if (r.nextInt(60) == 0 && !s.has(DataComponents.BUNDLE_CONTENTS)) s.setCount(99);
    return s;
  }

  static void dress(ItemStack s, String kind, int depth) {
    if (s.isDamageableItem() && r.nextInt(3) > 0) s.setDamageValue(r.nextInt(s.getMaxDamage()));
    boolean book = s.is(Items.ENCHANTED_BOOK);
    if (book || (s.has(DataComponents.ENCHANTABLE) || s.isDamageableItem()) && r.nextInt(3) == 0) {
      ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
      List<Holder.Reference<Enchantment>> all = Vanilla.access.lookupOrThrow(Registries.ENCHANTMENT).listElements().toList();
      int want = 1 + r.nextInt(book ? 3 : 2);
      for (int i = 0; i < 40 && m.keySet().size() < want; i++) {
        Holder.Reference<Enchantment> e = pick(all);
        if (!book && !e.value().canEnchant(s)) continue;
        if (!EnchantmentHelper.isEnchantmentCompatible(m.keySet(), e)) continue;
        m.set(e, 1 + r.nextInt(e.value().getMaxLevel()));
      }
      EnchantmentHelper.setEnchantments(s, m.toImmutable());
    }
    if (r.nextInt(14) == 0) s.set(DataComponents.CUSTOM_NAME, Component.literal(pick(List.of("Foo", "Bar baz", " x ", "Éclair"))));
    if (r.nextInt(20) == 0) s.set(DataComponents.REPAIR_COST, pick(List.of(1, 3, 7, 15, 31, 63)));
    if (r.nextInt(60) == 0 && !s.isDamageableItem()) s.set(DataComponents.MAX_STACK_SIZE, pick(List.of(1, 5, 32, 99)));
    if (s.is(Items.POTION) || s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION) || s.is(Items.TIPPED_ARROW)) {
      s.set(DataComponents.POTION_CONTENTS, new PotionContents(pick(List.of(Potions.WATER, Potions.AWKWARD, Potions.SWIFTNESS))));
    }
    if (s.is(Items.FILLED_MAP) && r.nextInt(8) > 0) s.set(DataComponents.MAP_ID, new MapId(r.nextInt(7)));
    if (s.is(Items.WRITTEN_BOOK)) {
      List<Filterable<Component>> pages = new ArrayList<>();
      for (int i = r.nextInt(5); i > 0; i--) pages.add(Filterable.passThrough(Component.literal("page " + i)));
      s.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("T"), "A", r.nextInt(3), pages, true));
    }
    if (s.is(Items.WRITABLE_BOOK)) {
      List<Filterable<String>> pages = new ArrayList<>();
      for (int i = r.nextInt(5); i > 0; i--) pages.add(Filterable.passThrough("p" + i));
      s.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(pages));
    }
    if (s.getItem() instanceof BannerItem && r.nextInt(3) == 0) {
      BannerPatternLayers.Builder b = new BannerPatternLayers.Builder();
      List<Holder.Reference<BannerPattern>> all = Vanilla.access.lookupOrThrow(Registries.BANNER_PATTERN).listElements().toList();
      for (int i = pick(List.of(1, 2, 5, 6)); i > 0; i--) b.add(pick(all), pick(List.of(DyeColor.values())));
      s.set(DataComponents.BANNER_PATTERNS, b.build());
    }
    if (s.has(DataComponents.BUNDLE_CONTENTS) && depth < 2 && r.nextInt(3) > 0) {
      BundleContents.Mutable m = new BundleContents.Mutable();
      for (int i = r.nextInt(4); i > 0; i--) m.tryInsert(randomStack(kind, depth + 1));
      s.set(DataComponents.BUNDLE_CONTENTS, m.toImmutable());
    }
    if (s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock && depth < 1 && r.nextBoolean()) {
      s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(randomStack(kind, 2), ItemStack.EMPTY, randomStack(kind, 2))));
    }
  }

  static ItemStack maybe(String kind, int emptyPercent) {
    return r.nextInt(100) < emptyPercent ? ItemStack.EMPTY : randomStack(kind, 0);
  }

  // ------------------------------------------------------------------ a hashed stack decided when read

  static class Lazy implements HashedStack {
    ItemStack stack = ItemStack.EMPTY;

    @Override
    public boolean matches(ItemStack s, HashedPatchMap.HashGenerator h) {
      return HashedStack.create(stack, h).matches(s, h);
    }
  }

  // ------------------------------------------------------------------ block entities and mounts that only record

  static class Furnace extends FurnaceBlockEntity {
    Vanilla.Log log;
    Furnace() { super(Vanilla.FakeLevel.POS, Blocks.FURNACE.defaultBlockState()); }
    @Override public boolean stillValid(Player p) { return true; }
    @Override public void awardUsedRecipesAndPopExperience(ServerPlayer p) { log.add("Y"); }
    ContainerData data() { return dataAccess; }
  }
  static class Blast extends BlastFurnaceBlockEntity {
    Vanilla.Log log;
    Blast() { super(Vanilla.FakeLevel.POS, Blocks.BLAST_FURNACE.defaultBlockState()); }
    @Override public boolean stillValid(Player p) { return true; }
    @Override public void awardUsedRecipesAndPopExperience(ServerPlayer p) { log.add("Y"); }
    ContainerData data() { return dataAccess; }
  }
  static class Smoke extends SmokerBlockEntity {
    Vanilla.Log log;
    Smoke() { super(Vanilla.FakeLevel.POS, Blocks.SMOKER.defaultBlockState()); }
    @Override public boolean stillValid(Player p) { return true; }
    @Override public void awardUsedRecipesAndPopExperience(ServerPlayer p) { log.add("Y"); }
    ContainerData data() { return dataAccess; }
  }
  static class Craft extends CrafterBlockEntity {
    Craft() { super(Vanilla.FakeLevel.POS, Blocks.CRAFTER.defaultBlockState()); }
    @Override public boolean stillValid(Player p) { return true; }
    ContainerData data() { return containerData; }
  }

  static class MyHorse extends Horse {
    boolean tame; Vanilla.Log log;
    MyHorse() { super(null, null); }
    @Override public boolean canUseSlot(EquipmentSlot s) { return s != EquipmentSlot.SADDLE || tame; }
    @Override public void onEquipItem(EquipmentSlot s, ItemStack a, ItemStack b) { log.add("Q\t" + s.getName() + "\t" + id(a) + "\t" + id(b) + "\t1"); }
    @Override public void setItemSlot(EquipmentSlot s, ItemStack i) { equipment.set(s, i); }
    @Override public boolean isAlive() { return true; }
    @Override public boolean hasInventoryChanged(Container c) { return false; }
  }
  static class MyLlama extends Llama {
    boolean tame; Vanilla.Log log;
    MyLlama() { super(null, null); }
    @Override public boolean canUseSlot(EquipmentSlot s) { return s != EquipmentSlot.SADDLE || tame; }
    @Override public void onEquipItem(EquipmentSlot s, ItemStack a, ItemStack b) { log.add("Q\t" + s.getName() + "\t" + id(a) + "\t" + id(b) + "\t1"); }
    @Override public void setItemSlot(EquipmentSlot s, ItemStack i) { equipment.set(s, i); }
    @Override public boolean isAlive() { return true; }
    @Override public boolean hasInventoryChanged(Container c) { return false; }
  }
  static class MyDonkey extends Donkey {
    boolean tame; Vanilla.Log log;
    MyDonkey() { super(null, null); }
    @Override public boolean canUseSlot(EquipmentSlot s) { return s != EquipmentSlot.SADDLE || tame; }
    @Override public void onEquipItem(EquipmentSlot s, ItemStack a, ItemStack b) { log.add("Q\t" + s.getName() + "\t" + id(a) + "\t" + id(b) + "\t1"); }
    @Override public void setItemSlot(EquipmentSlot s, ItemStack i) { equipment.set(s, i); }
    @Override public boolean isAlive() { return true; }
    @Override public boolean hasInventoryChanged(Container c) { return false; }
  }
  static class MyNautilus extends Nautilus {
    boolean tame; Vanilla.Log log;
    MyNautilus() { super(null, null); }
    @Override public boolean canUseSlot(EquipmentSlot s) { return s != EquipmentSlot.SADDLE && s != EquipmentSlot.BODY || tame; }
    @Override public void onEquipItem(EquipmentSlot s, ItemStack a, ItemStack b) { log.add("Q\t" + s.getName() + "\t" + id(a) + "\t" + id(b) + "\t1"); }
    @Override public void setItemSlot(EquipmentSlot s, ItemStack i) { equipment.set(s, i); }
    @Override public boolean isAlive() { return true; }
    @Override public boolean hasInventoryChanged(Container c) { return false; }
  }

  static class Trader extends Villager {
    Vanilla.Log log; MerchantOffers mine; Vanilla.FakeLevel lvl;
    Trader() { super(null, null); }
    @Override public MerchantOffers getOffers() { return mine; }
    @Override public void notifyTrade(MerchantOffer o) {
      o.increaseUses();
      for (int i = 0; i < mine.size(); i++) if (mine.get(i) == o) log.add("T\t" + i);
    }
    @Override public void notifyTradeUpdated(ItemStack s) { log.add("W"); }
    @Override public int getVillagerXp() { return 0; }
    @Override public void overrideXp(int x) {}
    @Override public boolean isClientSide() { return false; }
    @Override public boolean stillValid(Player p) { return true; }
    @Override public void setTradingPlayer(Player p) {}
    @Override public SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
  }

  // ------------------------------------------------------------------ one session

  static class Session {
    final String kind;
    final int no;
    final List<String> log = new ArrayList<>();
    final Vanilla.FakeLevel level;
    final Vanilla.FakePlayer player;
    Container own;
    ContainerData data;
    CrafterBlockEntity crafter;
    LivingEntity mount;
    Trader trader;
    int entityType = -1;
    boolean worldBacked;
    List<RecipeHolder<?>> wanted = new ArrayList<>();
    Map<String, Integer> last = new HashMap<>();

    Session(String kind, int no) throws Exception {
      this.kind = kind;
      this.no = no;
      Vanilla.Log l = s -> { if (s != null) log.add(s); };
      level = Vanilla.FakeLevel.make(l);
      long seed = r.nextInt(1000000);
      randSeed = seed;
      player = Vanilla.FakePlayer.make(level, l, Menus::id, seed);
      player.packets = this::packet;
    }

    long randSeed;

    String packet(Packet<?> p) {
      if (p instanceof ClientboundContainerSetSlotPacket s) return "S\t" + s.getContainerId() + "\t" + s.getStateId() + "\t" + s.getSlot() + "\t" + id(s.getItem());
      if (p instanceof ClientboundContainerSetContentPacket s) {
        StringBuilder b = new StringBuilder("F\t" + s.containerId() + "\t" + s.stateId() + "\t" + id(s.carriedItem()) + "\t");
        for (ItemStack i : s.items()) b.append(id(i)).append(',');
        return b.toString();
      }
      if (p instanceof ClientboundSetCursorItemPacket s) return "K\t" + id(s.contents());
      if (p instanceof ClientboundContainerSetDataPacket s) return "D\t" + s.getContainerId() + "\t" + s.getId() + "\t" + s.getValue();
      if (p instanceof ClientboundSetPlayerInventoryPacket s) return "P\t" + s.slot() + "\t" + id(s.contents());
      if (p instanceof ClientboundPlaceGhostRecipePacket) return "O";
      if (p instanceof ClientboundRecipeBookAddPacket) return null;
      return "PACKET\t" + p.getClass().getSimpleName();
    }

    void initMenu(AbstractContainerMenu m) throws Exception {
      // Vanilla walks a drag's slots in identity-hash order; the first to the last is one such order.
      Vanilla.set(m, "quickcraftSlots", new LinkedHashSet<Slot>());
      Method f = ServerPlayer.class.getDeclaredMethod("initMenu", AbstractContainerMenu.class);
      f.setAccessible(true);
      f.invoke(player, m);
    }

    void run() throws Exception {
      boolean creative = r.nextInt(4) == 0;
      player.mode = creative ? GameType.CREATIVE : GameType.SURVIVAL;
      player.getAbilities().instabuild = creative;
      player.getAbilities().mayBuild = r.nextInt(5) > 0;
      player.experienceLevel = pick(List.of(0, 1, 2, 3, 10, 30, 60, 200));
      int seed = r.nextInt();
      Vanilla.setInt(player, "enchantmentSeed", seed);
      Inventory inv = player.getInventory();
      inv.setSelectedSlot(r.nextInt(9));
      level.shelves = pick(List.of(0, 1, 5, 10, 15, 15));
      boolean limited = r.nextInt(4) == 0;
      level.rules.set(GameRules.LIMITED_CRAFTING, limited, null);
      StringBuilder maps = new StringBuilder();
      for (int i = 0; i < 5; i++) {
        MapItemSavedData d = MapItemSavedData.createFresh(0, 0, (byte) r.nextInt(5), true, false, Level.OVERWORLD);
        if (r.nextInt(4) == 0) d = d.locked();
        if (i == 3) d = null;
        level.maps.add(d);
        maps.append(Vanilla.FakeLevel.mapByte(d)).append(',');
      }
      // Recipes this session places, with their ingredients at hand.
      List<RecipeHolder<?>> all = new ArrayList<>(Vanilla.recipes.getRecipes());
      boolean cooks = poolOf(kind).equals("furnace");
      for (int i = 0; i < 4000 && wanted.size() < 4; i++) {
        RecipeHolder<?> h = pick(all);
        boolean fits = cooks ? h.value() instanceof AbstractCookingRecipe : h.value() instanceof CraftingRecipe;
        if (fits && !h.value().placementInfo().isImpossibleToPlace() && !h.value().display().isEmpty()) wanted.add(h);
      }
      StringBuilder known = new StringBuilder();
      for (RecipeHolder<?> h : all) {
        if (!limited || r.nextInt(2) == 0 || wanted.contains(h)) {
          player.getRecipeBook().add(h.id());
          if (limited) known.append(h.id().identifier()).append(',');
        }
      }
      int emptiness = pick(List.of(5, 40, 40, 80, 0));
      for (int i = 0; i < 36; i++) inv.setItem(i, maybe(kind, emptiness));
      if (r.nextInt(3) == 0 && (kind.equals("crafting") || kind.equals("inventory") || cooks)) {
        for (RecipeHolder<?> h : wanted) {
          for (Ingredient in : h.value().placementInfo().ingredients()) {
            Item it = in.items().findFirst().get().value();
            inv.setItem(r.nextInt(36), new ItemStack(it, 1 + r.nextInt(it.getDefaultMaxStackSize())));
          }
        }
      }
      for (int i = 36; i < 43; i++) {
        if (r.nextInt(3) > 0) continue;
        ItemStack s = maybe("wear", 0);
        s.setCount(1);
        inv.setItem(i, s);
      }
      out.println("M\t" + kind + "\t" + no + "\t" + (creative ? 1 : 0) + "\t" + (player.getAbilities().mayBuild ? 1 : 0) + "\t"
          + player.experienceLevel + "\t" + seed + "\t" + randSeed + "\t" + level.shelves + "\t" + (limited ? 1 : 0) + "\t" + inv.getSelectedSlot());
      out.println("G\t" + maps);
      if (limited) out.println("KNOWN\t" + known);
      cells();
      // The player's own menu first.
      act("login");
      initMenu(player.inventoryMenu);
      done();
      int before = kind.equals("inventory") ? 50 : r.nextInt(3) == 0 ? 4 : 0;
      for (int i = 0; i < before; i++) if (!step()) return;
      if (!kind.equals("inventory")) {
        open();
        for (int i = 0; i < 45; i++) if (!step()) return;
      }
      act("close");
      player.connection.handleContainerClose(new ServerboundContainerClosePacket(player.containerMenu.containerId));
      done();
      act("sync");
      player.containerMenu.broadcastChanges();
      done();
      for (int i = 0; i < 4; i++) if (!step()) return;
    }

    void cells() {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < 43; i++) b.append(id(player.getInventory().getItem(i))).append(',');
      out.println("I\t" + b);
    }

    String pending;

    void act(String a) {
      pending = a;
      log.clear();
      level.time += 1;
    }

    /** Writes the action, what it caused, and every slot that differs from the last time. */
    void done() {
      out.println(">\t" + pending);
      for (String s : log) out.println(s);
      StringBuilder b = new StringBuilder("=");
      AbstractContainerMenu m = player.containerMenu;
      put(b, "l", player.experienceLevel);
      put(b, "e", player.getEnchantmentSeed());
      put(b, "t", m.getStateId());
      put(b, "k", id(m.getCarried()));
      for (int i = 0; i < 43; i++) put(b, "c" + i, id(player.getInventory().getItem(i)));
      for (int i = 0; i < m.slots.size(); i++) put(b, "s" + i, id(m.slots.get(i).getItem()));
      out.println(b);
    }

    void put(StringBuilder b, String key, int v) {
      Integer old = last.put(key, v);
      if (old == null || old != v) b.append('\t').append(key).append(':').append(v);
    }

    void open() throws Exception {
      int cid = 1 + r.nextInt(100);
      Inventory inv = player.getInventory();
      ContainerLevelAccess at = ContainerLevelAccess.create(level, Vanilla.FakeLevel.POS);
      AbstractContainerMenu m;
      Vanilla.Log l = s -> log.add(s);
      worldBacked = true;
      String extra = "";
      switch (kind) {
        case "chest1", "chest2", "chest3", "chest4", "chest5", "chest6" -> {
          int rows = kind.charAt(5) - '0';
          own = new SimpleContainer(rows * 9);
          MenuType<?>[] t = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3, MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};
          fill();
          m = new ChestMenu(t[rows - 1], cid, inv, own, rows);
        }
        case "dispenser" -> { own = new SimpleContainer(9); fill(); m = new DispenserMenu(cid, inv, own); }
        case "hopper" -> { own = new SimpleContainer(5); fill(); m = new HopperMenu(cid, inv, own); }
        case "shulker_box" -> { own = new SimpleContainer(27); fill(); m = new ShulkerBoxMenu(cid, inv, own); }
        case "jukebox" -> {
          own = new SimpleContainer(27); fill(); data = new SimpleContainerData(1);
          m = new JukeboxMenu(cid, inv, own, data);
        }
        case "brewing_stand" -> {
          own = new SimpleContainer(5); fill(); data = new SimpleContainerData(4);
          m = new BrewingStandMenu(cid, inv, own, data);
        }
        case "crafter" -> {
          Craft c = new Craft();
          c.setLevel(level);
          crafter = c; own = c; data = c.data();
          fill();
          for (int i = 0; i < 9; i++) if (r.nextInt(4) == 0) c.setSlotState(i, false);
          m = new CrafterMenu(cid, inv, c, data);
        }
        case "furnace" -> {
          Furnace f = new Furnace(); f.log = l; f.setLevel(level); own = f; data = f.data(); fill();
          m = new FurnaceMenu(cid, inv, own, data);
        }
        case "blast_furnace" -> {
          Blast f = new Blast(); f.log = l; f.setLevel(level); own = f; data = f.data(); fill();
          m = new BlastFurnaceMenu(cid, inv, own, data);
        }
        case "smoker" -> {
          Smoke f = new Smoke(); f.log = l; f.setLevel(level); own = f; data = f.data(); fill();
          m = new SmokerMenu(cid, inv, own, data);
        }
        case "beacon" -> {
          BeaconBlockEntity b = new BeaconBlockEntity(Vanilla.FakeLevel.POS, Blocks.BEACON.defaultBlockState());
          b.setLevel(level); level.entity = b; level.block = Blocks.BEACON.defaultBlockState();
          data = (ContainerData) Vanilla.get(b, "dataAccess");
          data.set(0, r.nextInt(5));
          worldBacked = false;
          m = new BeaconMenu(cid, inv, data, at);
        }
        case "lectern" -> {
          LecternBlockEntity b = new LecternBlockEntity(Vanilla.FakeLevel.POS, Blocks.LECTERN.defaultBlockState());
          level.entity = b; level.block = Blocks.LECTERN.defaultBlockState();
          ItemStack book = new ItemStack(pick(pool.get("lectern")));
          dress(book, kind, 0);
          b.setBook(book);
          b.setLevel(level);
          own = (Container) Vanilla.get(b, "bookAccess");
          data = (ContainerData) Vanilla.get(b, "dataAccess");
          m = new LecternMenu(cid, own, data);
        }
        case "anvil" -> { level.block = Blocks.ANVIL.defaultBlockState(); worldBacked = false; m = new AnvilMenu(cid, inv, at); }
        case "crafting" -> { level.block = Blocks.CRAFTING_TABLE.defaultBlockState(); worldBacked = false; m = new CraftingMenu(cid, inv, at); }
        case "enchantment" -> { level.block = Blocks.ENCHANTING_TABLE.defaultBlockState(); worldBacked = false; m = new EnchantmentMenu(cid, inv, at); }
        case "grindstone" -> { level.block = Blocks.GRINDSTONE.defaultBlockState(); worldBacked = false; m = new GrindstoneMenu(cid, inv, at); }
        case "loom" -> { level.block = Blocks.LOOM.defaultBlockState(); worldBacked = false; m = new LoomMenu(cid, inv, at); }
        case "smithing" -> { level.block = Blocks.SMITHING_TABLE.defaultBlockState(); worldBacked = false; m = new SmithingMenu(cid, inv, at); }
        case "cartography" -> { level.block = Blocks.CARTOGRAPHY_TABLE.defaultBlockState(); worldBacked = false; m = new CartographyTableMenu(cid, inv, at); }
        case "stonecutter" -> { level.block = Blocks.STONECUTTER.defaultBlockState(); worldBacked = false; m = new StonecutterMenu(cid, inv, at); }
        case "merchant" -> {
          worldBacked = false;
          trader = Vanilla.blank(Trader.class);
          trader.log = l;
          Vanilla.set(trader, "level", level);
          Vanilla.set(trader, "position", net.minecraft.world.phys.Vec3.ZERO);
          trader.mine = offers();
          extra = "\t" + offerText();
          m = new MerchantMenu(cid, inv, trader);
        }
        case "horse", "llama", "donkey", "nautilus" -> {
          boolean tame = r.nextInt(4) > 0;
          int cols = kind.equals("llama") ? r.nextInt(6) : kind.equals("donkey") ? 5 * r.nextInt(2) : 0;
          EntityType<?> type;
          switch (kind) {
            case "horse" -> { MyHorse h = Vanilla.blank(MyHorse.class); h.tame = tame; h.log = l; mount = h; type = EntityTypes.HORSE; }
            case "llama" -> { MyLlama h = Vanilla.blank(MyLlama.class); h.tame = tame; h.log = l; mount = h; type = EntityTypes.LLAMA; }
            case "donkey" -> { MyDonkey h = Vanilla.blank(MyDonkey.class); h.tame = tame; h.log = l; mount = h; type = EntityTypes.DONKEY; }
            default -> { MyNautilus h = Vanilla.blank(MyNautilus.class); h.tame = tame; h.log = l; mount = h; type = EntityTypes.NAUTILUS; }
          }
          Vanilla.set(mount, "type", type);
          Vanilla.set(mount, "level", level);
          Vanilla.set(mount, "position", net.minecraft.world.phys.Vec3.ZERO);
          Vanilla.set(mount, "equipment", new EntityEquipment());
          Vanilla.set(mount, "dropChances", DropChances.DEFAULT);
          own = new SimpleContainer(cols * 3);
          fill();
          if (r.nextBoolean()) mount.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
          extra = "\t" + cols + "\t" + BuiltInRegistries.ENTITY_TYPE.getId(type) + "\t" + (tame ? 1 : 0) + "\t" + (tame || !kind.equals("nautilus") ? 1 : 0);
          m = kind.equals("nautilus")
              ? new NautilusInventoryMenu(cid, inv, own, (AbstractNautilus) mount, cols)
              : new HorseInventoryMenu(cid, inv, own, (AbstractHorse) mount, cols);
        }
        default -> throw new RuntimeException(kind);
      }
      if (worldBacked && data != null && !kind.equals("lectern") && !kind.equals("crafter")) {
        for (int i = 0; i < data.getCount(); i++) data.set(i, r.nextInt(300));
      }
      StringBuilder b = new StringBuilder();
      if (worldBacked) {
        if (mount != null) {
          b.append(id(mount.getItemBySlot(EquipmentSlot.SADDLE))).append(',').append(id(mount.getItemBySlot(EquipmentSlot.BODY))).append(',');
        }
        for (int i = 0; i < own.getContainerSize(); i++) b.append(id(own.getItem(i))).append(',');
      }
      StringBuilder d = new StringBuilder();
      if (data != null) for (int i = 0; i < data.getCount(); i++) d.append(data.get(i)).append(',');
      last.keySet().removeIf(k -> k.startsWith("s"));
      act("open\t" + cid + "\t" + b + "\t" + d + extra);
      player.containerMenu = m;
      initMenu(m);
      done();
    }

    void fill() {
      int emptiness = pick(List.of(10, 50, 90));
      for (int i = 0; i < own.getContainerSize(); i++) {
        ItemStack s = maybe(kind, emptiness);
        own.setItem(i, s);
      }
    }

    MerchantOffers offers() {
      MerchantOffers v = new MerchantOffers();
      List<Item> p = pool.get("merchant");
      for (int i = 1 + r.nextInt(6); i > 0; i--) {
        Item a = pick(p);
        ItemCost ca = new ItemCost(a, 1 + r.nextInt(a.getDefaultMaxStackSize()));
        if (r.nextInt(8) == 0) {
          ca = new ItemCost(Items.POTION.builtInRegistryHolder(), 1,
              DataComponentExactPredicate.expect(DataComponents.POTION_CONTENTS, new PotionContents(Potions.WATER)));
        }
        Optional<ItemCost> cb = r.nextInt(3) == 0 ? Optional.of(new ItemCost(pick(p), 1 + r.nextInt(12))) : Optional.empty();
        ItemStack res = randomStack("merchant", 1);
        MerchantOffer o = new MerchantOffer(ca, cb, res, r.nextInt(4), pick(List.of(3, 12, 16, 100)), 1 + r.nextInt(5), pick(List.of(0.05F, 0.2F, 0.0F)), r.nextInt(12) - 3);
        o.setSpecialPriceDiff(r.nextInt(3) == 0 ? r.nextInt(20) - 12 : 0);
        v.add(o);
      }
      return v;
    }

    String offerText() {
      StringBuilder b = new StringBuilder();
      for (MerchantOffer o : trader.mine) {
        b.append(id(o.getItemCostA().itemStack())).append(':').append(o.getItemCostB().map(c -> id(c.itemStack())).orElse(0)).append(':')
            .append(id(o.getResult())).append(':').append(o.getUses()).append(':').append(o.getMaxUses()).append(':').append(o.getXp()).append(':')
            .append(o.getSpecialPriceDiff()).append(':').append(o.getDemand()).append(':').append(Float.floatToIntBits(o.getPriceMultiplier())).append(',');
      }
      return b.toString();
    }

    // ---------------------------------------------------------------- actions

    boolean step() throws Exception {
      int k = r.nextInt(100);
      try {
        if (r.nextInt(6) == 0 && player.containerMenu.slots.size() > 9) {
          Boolean helped = assist();
          if (helped != null) return helped;
        }
        if (k < 66) return clickOne();
        if (k < 72) return drag();
        if (k < 86) return special();
        if (k < 90) { act("sync"); player.containerMenu.broadcastChanges(); done(); return true; }
        if (k < 94) {
          int c = r.nextInt(43);
          ItemStack s = maybe(kind, 30);
          if (c >= 36) s = s.copyWithCount(1);
          act("poke\t" + c + "\t" + id(s));
          player.getInventory().setItem(c, s);
          player.containerMenu.broadcastChanges();
          done();
          return true;
        }
        if (k < 96 && own != null && worldBacked && mount == null && !kind.equals("lectern") && player.containerMenu != player.inventoryMenu) {
          int c = r.nextInt(own.getContainerSize());
          ItemStack s = maybe(kind, 30);
          act("pokeown\t" + c + "\t" + id(s));
          own.setItem(c, s);
          player.containerMenu.broadcastChanges();
          done();
          return true;
        }
        if (k < 98 && data != null && worldBacked && !kind.equals("lectern") && player.containerMenu != player.inventoryMenu) {
          int c = kind.equals("crafter") ? 9 : r.nextInt(data.getCount());
          int v = kind.equals("crafter") ? r.nextInt(2) : r.nextInt(3000);
          act("data\t" + c + "\t" + v);
          data.set(c, v);
          player.containerMenu.broadcastChanges();
          done();
          return true;
        }
        act("resend");
        player.containerMenu.sendAllDataToRemote();
        done();
        return true;
      } catch (RuntimeException e) {
        if (e instanceof NullPointerException) throw e;
        if (e instanceof IndexOutOfBoundsException || e instanceof net.minecraft.ReportedException || e instanceof IllegalArgumentException) {
          out.println(">\t" + pending);
          out.println("BOOM");
          Throwable c = e.getCause() == null ? e : e.getCause();
          if (c instanceof NullPointerException) throw new RuntimeException(c);
StringBuilder at = new StringBuilder(c.toString());
          for (int i = 0; i < Math.min(7, c.getStackTrace().length); i++) at.append(" < ").append(c.getStackTrace()[i].getMethodName());
          BOOMS.merge(at.toString().replaceAll("-?\\d+", "#"), 1, Integer::sum);
          return false;
        }
        throw e;
      }
    }

    /** Puts a stack straight into a slot, as the server's own code may. */
    void put(int slot, ItemStack s) {
      act("fill\t" + slot + "\t" + id(s));
      player.containerMenu.slots.get(slot).set(s.copy());
      player.containerMenu.broadcastChanges();
      done();
    }

    ItemStack from(Ingredient in, int count) {
      List<Holder<Item>> v = in.items().toList();
      ItemStack s = new ItemStack(pick(v).value());
      dress(s, kind, 1);
      s.setCount(Math.min(s.getMaxStackSize(), count));
      return s;
    }

    /** Takes a result in one of the ways a player can, a few times. */
    boolean take(int slot) {
      for (int i = r.nextInt(3); i >= 0; i--) {
        int k = r.nextInt(8);
        boolean ok = k < 3 ? click(slot, r.nextInt(2), ContainerInput.PICKUP)
            : k < 5 ? click(slot, 0, ContainerInput.QUICK_MOVE)
            : k == 5 ? click(slot, r.nextInt(9), ContainerInput.SWAP)
            : k == 6 ? click(slot, r.nextInt(2), ContainerInput.THROW)
            : click(-999, 0, ContainerInput.PICKUP);
        if (!ok) return false;
      }
      return true;
    }

    void button(int b) {
      act("button\t" + b);
      player.connection.handleContainerButtonClick(new ServerboundContainerButtonClickPacket(player.containerMenu.containerId, b));
      done();
    }

    int some(int max) {
      return r.nextInt(3) == 0 ? max : 1 + r.nextInt(max);
    }

    /** Fills a station with inputs that work and takes what it makes; null when it has none. */
    Boolean assist() throws Exception {
      AbstractContainerMenu m = player.containerMenu;
      String at = m == player.inventoryMenu ? "inventory" : kind;
      switch (at) {
        case "smithing" -> {
          List<SmithingRecipe> all = new ArrayList<>();
          for (RecipeHolder<?> h : Vanilla.recipes.getRecipes()) if (h.value() instanceof SmithingRecipe s) all.add(s);
          SmithingRecipe s = pick(all);
          if (s.templateIngredient().isPresent()) put(0, from(s.templateIngredient().get(), some(64)));
          put(1, from(s.baseIngredient(), 1));
          if (s.additionIngredient().isPresent()) put(2, from(s.additionIngredient().get(), some(64)));
          return take(3);
        }
        case "anvil" -> {
          ItemStack a = new ItemStack(pick(items("iron_sword diamond_pickaxe elytra shield netherite_sword golden_helmet trident bow stone turtle_helmet mace")));
          dress(a, kind, 1);
          if (a.is(item("stone"))) a.setCount(some(64));
          if (a.isDamageableItem() && r.nextInt(3) > 0) a.setDamageValue(r.nextInt(a.getMaxDamage()));
          ItemStack b = ItemStack.EMPTY;
          int k = r.nextInt(4);
          if (k == 0) { b = new ItemStack(a.getItem()); dress(b, kind, 1); }
          if (k == 1) { b = new ItemStack(Items.ENCHANTED_BOOK); dress(b, kind, 1); }
          if (k == 2 && a.has(DataComponents.REPAIRABLE)) b = new ItemStack(pick(a.get(DataComponents.REPAIRABLE).items().stream().toList()).value(), some(8));
          if (r.nextInt(3) == 0 && !b.isEmpty()) b.set(DataComponents.REPAIR_COST, 3);
          if (r.nextInt(4) > 0) { act("levels\t" + 45); player.experienceLevel = 45; done(); }
          put(0, a);
          put(1, b);
          if (r.nextInt(3) == 0 || b.isEmpty()) {
            String n = pick(List.of("New name", "", "Foo", "Iron Sword", "Bow"));
            act("rename\t" + HexFormat.of().formatHex(n.getBytes(StandardCharsets.UTF_8)));
            player.connection.handleRenameItem(new ServerboundRenameItemPacket(n));
            done();
          }
          return take(2);
        }
        case "enchantment" -> {
          act("levels\t" + 40);
          player.experienceLevel = 40;
          done();
          Item it = r.nextInt(3) == 0 ? Items.BOOK : pick(items("iron_sword diamond_pickaxe bow golden_chestplate trident crossbow fishing_rod iron_boots netherite_axe mace leather_helmet copper_sword"));
          put(1, new ItemStack(item("lapis_lazuli"), some(64)));
          put(0, new ItemStack(it, 1));
          button(r.nextInt(3));
          return take(0);
        }
        case "loom" -> {
          put(0, new ItemStack(pick(items("white_banner red_banner lime_banner")), some(16)));
          put(1, new ItemStack(pick(items("red_dye blue_dye black_dye lime_dye")), some(64)));
          put(2, r.nextInt(3) == 0 ? new ItemStack(pick(tag(ItemTags.LOOM_PATTERNS))) : ItemStack.EMPTY);
          button(r.nextInt(3) == 0 ? 0 : r.nextInt(34));
          return take(3);
        }
        case "cartography" -> {
          ItemStack map = new ItemStack(Items.FILLED_MAP, some(4));
          map.set(DataComponents.MAP_ID, new MapId(r.nextInt(level.maps.size())));
          put(0, map);
          put(1, new ItemStack(pick(items("paper map glass_pane")), some(8)));
          return take(2);
        }
        case "grindstone" -> {
          Item it = pick(items("iron_sword diamond_pickaxe bow golden_helmet enchanted_book"));
          for (int i = 0; i < 2; i++) {
            ItemStack s = new ItemStack(it);
            dress(s, kind, 1);
            if (i == 0 || r.nextInt(3) > 0) put(i, s);
          }
          return take(2);
        }
        case "merchant" -> {
          MerchantOffer o = pick(trader.mine);
          int b = trader.mine.indexOf(o);
          if (r.nextBoolean()) {
            act("trade\t" + b);
            player.connection.handleSelectTrade(new ServerboundSelectTradePacket(b));
            done();
          }
          ItemStack a = o.getCostA();
          put(0, a.copyWithCount(Math.min(a.getMaxStackSize(), a.getCount() * (1 + r.nextInt(4)))));
          ItemStack c = o.getCostB();
          if (!c.isEmpty()) put(1, c.copyWithCount(Math.min(c.getMaxStackSize(), c.getCount() * (1 + r.nextInt(4)))));
          return take(2);
        }
        case "beacon" -> {
          put(0, new ItemStack(pick(tag(ItemTags.BEACON_PAYMENT_ITEMS))));
          List<Integer> good = List.of(1, 3, 11, 8, 5);
          int a = pick(good);
          int c = r.nextInt(3) == 0 ? 0 : r.nextBoolean() ? a : 10;
          act("beacon\t" + a + "\t" + c);
          player.connection.handleSetBeaconPacket(new ServerboundSetBeaconPacket(effect(a), effect(c)));
          done();
          return true;
        }
        case "stonecutter" -> {
          put(0, new ItemStack(pick(pool.get("stonecutter")), some(64)));
          button(r.nextInt(6));
          return take(1);
        }
        case "crafting", "inventory" -> {
          int w = at.equals("crafting") ? 3 : 2;
          for (int tries = 0; tries < 200; tries++) {
            RecipeHolder<?> h = pick(new ArrayList<>(Vanilla.recipes.getRecipes()));
            List<Optional<Ingredient>> in = new ArrayList<>();
            int rw = w;
            if (h.value() instanceof ShapedRecipe s) {
              if (s.getWidth() > w || s.getHeight() > w) continue;
              rw = s.getWidth();
              in.addAll(s.getIngredients());
            } else if (h.value() instanceof ShapelessRecipe s) {
              for (Ingredient i : s.placementInfo().ingredients()) in.add(Optional.of(i));
              if (in.size() > w * w) continue;
            } else {
              continue;
            }
            int n = some(16);
            for (int i = 0; i < w * w; i++) {
              int x = i % w, y = i / w, k = x + y * rw;
              boolean inside = x < rw && k < in.size() && in.get(k).isPresent();
              if (inside) put(1 + i, from(in.get(k).get(), n));
              else if (m.slots.get(1 + i).hasItem()) put(1 + i, ItemStack.EMPTY);
            }
            return take(0);
          }
          return null;
        }
        default -> { return null; }
      }
    }

    int someSlot() {
      int n = player.containerMenu.slots.size();
      int k = r.nextInt(100);
      if (k < 4) return -999;
      if (k < 5) return -1;
      if (k < 6) return n + r.nextInt(3);
      if (k < 7) return r.nextInt(70000) - 35000 + 0;
      int ownSlots = Math.max(1, n - 36);
      if (k < 50) return r.nextInt(Math.min(n, ownSlots + 1));
      for (int i = 0; i < 5; i++) {
        int s = r.nextInt(n);
        if (player.containerMenu.slots.get(s).hasItem()) return s;
      }
      return r.nextInt(n);
    }

    boolean clickOne() {
      int slot = (short) someSlot();
      int mode = r.nextInt(10);
      int button = r.nextInt(2);
      ContainerInput in;
      if (mode < 4) in = ContainerInput.PICKUP;
      else if (mode < 7) in = ContainerInput.QUICK_MOVE;
      else if (mode == 7) { in = ContainerInput.SWAP; button = r.nextInt(8) == 0 ? 40 : r.nextInt(9); }
      else if (mode == 8) in = ContainerInput.THROW;
      else { in = r.nextBoolean() ? ContainerInput.CLONE : ContainerInput.PICKUP_ALL; if (r.nextBoolean()) button = 0; }
      if (r.nextInt(60) == 0) button = (byte) r.nextInt(256);
      return click(slot, button, in);
    }

    boolean drag() {
      int type = r.nextInt(3);
      if (player.containerMenu.getCarried().isEmpty()) {
        for (int i = 0; i < 6 && player.containerMenu.getCarried().isEmpty(); i++) {
          int s = r.nextInt(player.containerMenu.slots.size());
          if (player.containerMenu.slots.get(s).hasItem()) if (!click(s, 0, ContainerInput.PICKUP)) return false;
        }
      }
      if (!click(-999, type << 2, ContainerInput.QUICK_CRAFT)) return false;
      for (int i = r.nextInt(8); i >= 0; i--) {
        if (!click((short) (r.nextInt(30) == 0 ? someSlot() : r.nextInt(player.containerMenu.slots.size())), 1 | type << 2, ContainerInput.QUICK_CRAFT)) return false;
      }
      if (r.nextInt(12) == 0) return true;
      return click(-999, 2 | type << 2, ContainerInput.QUICK_CRAFT);
    }

    /** The click itself; the client's claims are right most of the time. */
    boolean click(int slot, int button, ContainerInput how) {
      ContainerInput in = how;
      AbstractContainerMenu m = player.containerMenu;
      // Vanilla copies the book when a forged packet swaps it out of a lectern; bmc refuses that.
      if (m instanceof LecternMenu && in == ContainerInput.SWAP && slot >= 0) in = ContainerInput.THROW;
      int state = r.nextInt(25) == 0 ? r.nextInt(40000) : m.getStateId();
      int manner = r.nextInt(10);
      Lazy carried = new Lazy();
      StringBuilder claims = new StringBuilder();
      int[] carriedId = {0};
      List<ItemStack> before = new ArrayList<>();
      for (Slot s : m.slots) before.add(s.getItem().copy());
      Int2ObjectMap<HashedStack> changed = new Int2ObjectOpenHashMap<HashedStack>() {
        @Override
        public FastEntrySet<HashedStack> int2ObjectEntrySet() {
          // Vanilla reads this right after the click, so the true state is known here.
          Int2ObjectLinkedOpenHashMap<HashedStack> v = new Int2ObjectLinkedOpenHashMap<>();
          carried.stack = manner == 0 ? maybe(kind, 50) : m.getCarried().copy();
          carriedId[0] = id(carried.stack);
          if (manner < 8) {
            for (int i = 0; i < m.slots.size(); i++) {
              if (!ItemStack.matches(before.get(i), m.slots.get(i).getItem()) && r.nextInt(12) > 0) {
                claim(v, i, r.nextInt(10) == 0 ? maybe(kind, 30) : m.slots.get(i).getItem().copy());
              }
            }
          }
          if (manner == 1) claim(v, r.nextInt(m.slots.size() + 4) - 2, maybe(kind, 30));
          return v.int2ObjectEntrySet();
        }

        void claim(Int2ObjectMap<HashedStack> v, int i, ItemStack s) {
          // This component has no codec, so vanilla fails to hash it and drops the connection.
          if (s.has(DataComponents.MAP_POST_PROCESSING)) return;
          if (i >= 0 && i < m.slots.size() && m.slots.get(i).getItem().has(DataComponents.MAP_POST_PROCESSING)) return;
          Lazy h = new Lazy();
          h.stack = s;
          v.put(i, h);
          claims.append(i).append(':').append(id(s)).append(',');
        }
      };
      act("click\t" + state + "\t" + slot + "\t" + button + "\t" + in.id());
      String head = pending;
      pending = head + "\t\t0";
      player.connection.handleContainerClick(new ServerboundContainerClickPacket(m.containerId, state, (short) slot, (byte) button, in, changed, carried));
      pending = head + "\t" + claims + "\t" + carriedId[0];
      done();
      return true;
    }

    boolean special() throws Exception {
      AbstractContainerMenu m = player.containerMenu;
      int k = r.nextInt(4);
      if (k == 0) {
        // Scrolling in a bundle.
        int slot = r.nextInt(m.slots.size());
        for (int i = 0; i < m.slots.size(); i++) {
          int s = r.nextInt(m.slots.size());
          if (m.slots.get(s).getItem().has(DataComponents.BUNDLE_CONTENTS)) { slot = s; break; }
        }
        int entry = r.nextInt(5) - 1;
        act("bundle\t" + slot + "\t" + entry);
        player.connection.handleBundleItemSelectedPacket(new ServerboundSelectBundleItemPacket(slot, entry));
        done();
        return true;
      }
      if (k == 1) {
        int slot = r.nextInt(50) - 2;
        ItemStack s = maybe(kind, 20);
        if (r.nextInt(10) == 0 && !s.isEmpty()) s.setCount(1 + r.nextInt(99));
        act("creative\t" + slot + "\t" + id(s));
        player.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(slot, s.copy()));
        done();
        return true;
      }
      if (m == player.inventoryMenu || kind.equals("crafting") || poolOf(kind).equals("furnace")) return place();
      switch (kind) {
        case "enchantment", "stonecutter", "loom", "lectern" -> {
          int b = kind.equals("enchantment") ? r.nextInt(3) : kind.equals("lectern") ? pick(List.of(1, 2, 3, 100, 101, 102, 104)) : r.nextInt(12);
          if (r.nextInt(12) == 0) b = r.nextInt(300) - 100;
          act("button\t" + b);
          player.connection.handleContainerButtonClick(new ServerboundContainerButtonClickPacket(m.containerId, b));
          done();
        }
        case "anvil" -> {
          String n = pick(List.of("", " ", "Foo", "Sword of Doom", "Iron Sword", "Diamond Pickaxe", "Bar baz", "a\u00a7b\tc", "x".repeat(50), "y".repeat(51), "\ud83d\ude00 hi", "Stone"));
          act("rename\t" + HexFormat.of().formatHex(n.getBytes(StandardCharsets.UTF_8)));
          player.connection.handleRenameItem(new ServerboundRenameItemPacket(n));
          done();
        }
        case "merchant" -> {
          int b = r.nextInt(10) == 0 ? r.nextInt(20) - 5 : r.nextInt(trader.mine.size());
          act("trade\t" + b);
          player.connection.handleSelectTrade(new ServerboundSelectTradePacket(b));
          done();
        }
        case "beacon" -> {
          int n = BuiltInRegistries.MOB_EFFECT.size();
          List<Integer> likely = List.of(0, 1, 3, 11, 8, 5, 10, 1, 3);
          int a = r.nextInt(6) == 0 ? r.nextInt(n + 1) : pick(likely);
          int c = r.nextInt(3) == 0 ? a : r.nextInt(6) == 0 ? r.nextInt(n + 1) : pick(likely);
          act("beacon\t" + a + "\t" + c);
          player.connection.handleSetBeaconPacket(new ServerboundSetBeaconPacket(effect(a), effect(c)));
          done();
        }
        case "crafter" -> {
          int slot = r.nextInt(12) == 0 ? r.nextInt(60) : r.nextInt(9);
          boolean on = r.nextBoolean();
          act("cslot\t" + slot + "\t" + (on ? 1 : 0));
          player.connection.handleContainerSlotStateChanged(new ServerboundContainerSlotStateChangedPacket(slot, m.containerId, on));
          done();
        }
        default -> { return clickOne(); }
      }
      return true;
    }

    Optional<Holder<MobEffect>> effect(int a) {
      if (a == 0) return Optional.empty();
      return Optional.of(BuiltInRegistries.MOB_EFFECT.asHolderIdMap().byId(a - 1));
    }

    boolean place() {
      RecipeHolder<?> h = pick(wanted);
      // A recipe of the wrong family makes vanilla throw a ClassCastException; bmc just refuses it.
      if (h.value() instanceof AbstractCookingRecipe != player.containerMenu instanceof AbstractFurnaceMenu) return clickOne();
      // With several fitting items vanilla's pick depends on object addresses, so only sure cases count.
      for (Ingredient in : h.value().placementInfo().ingredients()) {
        Set<Item> fits = new HashSet<>();
        for (int i = 0; i < 36; i++) collect(fits, in, player.getInventory().getItem(i));
        for (Slot s : player.containerMenu.slots) collect(fits, in, s.getItem());
        if (fits.size() > 1) return clickOne();
      }
      List<net.minecraft.world.item.crafting.display.RecipeDisplayEntry> shown = new ArrayList<>();
      @SuppressWarnings({"unchecked", "rawtypes"})
      ResourceKey<Recipe<?>> key = (ResourceKey) h.id();
      Vanilla.recipes.listDisplaysForRecipe(key, shown::add);
      if (shown.isEmpty()) return clickOne();
      boolean max = r.nextInt(3) == 0;
      act("place\t" + h.id().identifier() + "\t" + shown.get(0).id().index() + "\t" + (max ? 1 : 0));
      player.connection.handlePlaceRecipe(new ServerboundPlaceRecipePacket(player.containerMenu.containerId, shown.get(0).id(), max));
      done();
      return true;
    }

    void collect(Set<Item> fits, Ingredient in, ItemStack s) {
      if (!s.isEmpty() && in.test(s)) fits.add(s.getItem());
    }
  }

  static final Map<String, Integer> BOOMS = new TreeMap<>();
}
