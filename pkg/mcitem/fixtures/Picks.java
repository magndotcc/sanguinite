// Records what vanilla 26.4.1 computes for enchanting picks and costs, spawn enchantments, anvils,
// grindstones, trades, fuels, composting and brewing stands.
//
// Compile together with Vanilla.java and Loot.java; run: Picks OUT_DIR. Writes picks.tsv, one case a line:
//   cost  seed slot books stack                 -> cost next
//   pick  seed cost source stack                -> id:level,.. next
//   give  seed cost source stack                -> stack
//   prov  seed name special stack               -> stack next
//   anvil left right name survival              -> result cost
//   grind left right                            -> result
//   burn  stack state                           -> ticks speed      brew stack -> uses speed
//   comp  seed stack state                      -> layers next      (-1 when it does not compost)
//   trade seed set variant                      -> offers next      offer = a/b/result/uses/max/xp/multiplier
//   stand cells(5) ticks                        -> after each tick: time,total,fuel,totalFuel[,cells] ; drops
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.*;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.item.enchantment.providers.*;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.phys.Vec3;

public class Picks extends Loot {
  static PrintWriter out;
  static List<Holder.Reference<Enchantment>> all;
  static List<Item> enchantable = new ArrayList<>();

  static void line(Object... f) {
    StringBuilder b = new StringBuilder();
    for (Object x : f) { if (b.length() > 0) b.append('\t'); b.append(x); }
    out.println(b);
  }

  static Item randomItem() { return BuiltInRegistries.ITEM.byId(1 + r.nextInt(BuiltInRegistries.ITEM.size() - 1)); }

  /** An item with random enchantments, damage, name and repair cost, much as players bring to an anvil. */
  static ItemStack worn(Item i) {
    ItemStack s = new ItemStack(i);
    int n = r.nextInt(4);
    for (int k = 0; k < n; k++) {
      Holder<Enchantment> e = pick(all);
      if (r.nextInt(4) != 0 && !e.value().canEnchant(s) && i != Items.ENCHANTED_BOOK) continue;
      int level = r.nextInt(12) == 0 ? 1 + r.nextInt(255) : 1 + r.nextInt(e.value().getMaxLevel());
      s.enchant(e, level);
    }
    if (s.isDamageableItem() && r.nextInt(3) != 0) s.setDamageValue(r.nextInt(s.getMaxDamage()));
    if (r.nextInt(3) == 0) s.set(DataComponents.REPAIR_COST, r.nextInt(8) == 0 ? r.nextInt(Integer.MAX_VALUE) : (1 << r.nextInt(6)) - 1);
    if (r.nextInt(5) == 0) s.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Old " + r.nextInt(9)));
    if (s.getMaxStackSize() > 1 && r.nextInt(3) == 0) s.setCount(1 + r.nextInt(s.getMaxStackSize()));
    return s;
  }

  static Stream<Holder<Enchantment>> source(String tag) {
    var reg = access.lookupOrThrow(Registries.ENCHANTMENT);
    if (tag.isEmpty()) return reg.listElements().map(h -> h);
    return reg.getOrThrow(TagKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace(tag))).stream();
  }

  static int id(Holder<Enchantment> e) { return access.lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap().getId(e); }

  static void enchanting() {
    for (int n = 0; n < 1500; n++) {
      long seed = r.nextLong();
      RandomSource x = RandomSource.create(seed);
      ItemStack s = new ItemStack(n % 9 == 0 ? randomItem() : pick(enchantable));
      int slot = r.nextInt(3), books = r.nextInt(18);
      int cost = EnchantmentHelper.getEnchantmentCost(x, slot, books, s);
      line("cost", seed, slot, books, hex(s), cost, x.nextInt());
    }
    for (int n = 0; n < 6000; n++) {
      long seed = r.nextLong();
      RandomSource x = RandomSource.create(seed);
      ItemStack s = new ItemStack(n % 9 == 0 ? randomItem() : n % 7 == 0 ? Items.BOOK : pick(enchantable));
      if (n % 11 == 0) s.set(DataComponents.ENCHANTABLE, new Enchantable(1 + r.nextInt(200)));
      int cost = n % 13 == 0 ? r.nextInt(300) : 1 + r.nextInt(40);
      String tag = pick(List.of("in_enchanting_table", "in_enchanting_table", "on_traded_equipment", "on_random_loot", ""));
      if (n % 3 != 0) {
        StringBuilder b = new StringBuilder();
        for (EnchantmentInstance e : EnchantmentHelper.selectEnchantment(x, s, cost, source(tag))) {
          if (b.length() > 0) b.append(',');
          b.append(id(e.enchantment())).append(':').append(e.level());
        }
        line("pick", seed, cost, tag, hex(s), b, x.nextInt());
      } else {
        String before = hex(s);
        line("give", seed, cost, tag, before, hex(EnchantmentHelper.enchantItem(x, s, cost, source(tag))), x.nextInt());
      }
    }
    for (var p : access.lookupOrThrow(Registries.ENCHANTMENT_PROVIDER).listElements().toList()) {
      for (int n = 0; n < 150; n++) {
        long seed = r.nextLong();
        RandomSource x = RandomSource.create(seed);
        ItemStack s = n % 5 == 0 ? worn(pick(enchantable)) : new ItemStack(pick(enchantable));
        DifficultyInstance d = new DifficultyInstance(net.minecraft.world.Difficulty.HARD, r.nextInt(3) == 0 ? 0 : r.nextInt(4000000), r.nextInt(4000000), r.nextFloat());
        String before = hex(s);
        EnchantmentHelper.enchantItemFromProvider(s, access, p.key(), d, x);
        line("prov", seed, p.key().identifier(), d.getSpecialMultiplier(), before, hex(s), x.nextInt());
      }
    }
  }

  static void anvils() throws Exception {
    FakePlayer p = FakePlayer.make(world, l -> {}, s -> 0, 1);
    for (int n = 0; n < 6000; n++) {
      Item i = n % 10 == 0 ? randomItem() : pick(enchantable);
      ItemStack a = worn(i), b;
      int how = r.nextInt(5);
      if (how == 0) b = worn(Items.ENCHANTED_BOOK);
      else if (how == 1) b = worn(i);
      else if (how == 2) {
        Repairable fix = a.get(DataComponents.REPAIRABLE);
        b = fix == null || fix.items().size() == 0 ? ItemStack.EMPTY : new ItemStack(fix.items().get(r.nextInt(fix.items().size())), 1 + r.nextInt(8));
      } else if (how == 3) b = ItemStack.EMPTY;
      else b = worn(randomItem());
      String name = r.nextInt(3) == 0 ? pick(List.of("Bob", "Old 3", "", "  ", "A very long name that goes past fifty characters for sure!")) : "-";
      p.getAbilities().instabuild = n % 5 == 0;
      AnvilMenu m = new AnvilMenu(1, p.getInventory());
      m.getSlot(0).set(a.copy());
      m.getSlot(1).set(b.copy());
      if (name.equals("-")) name = a.getHoverName().getString();
      m.setItemName(name);
      line("anvil", hex(a), hex(b), name, p.getAbilities().instabuild ? 1 : 0, hex(m.getSlot(2).getItem()), m.getCost());
    }
    p.getAbilities().instabuild = false;
    for (int n = 0; n < 2500; n++) {
      Item i = n % 10 == 0 ? randomItem() : pick(enchantable);
      ItemStack a = worn(i), b = r.nextInt(3) == 0 ? ItemStack.EMPTY : worn(r.nextInt(4) == 0 ? randomItem() : i);
      if (r.nextInt(6) == 0) { ItemStack t = a; a = b; b = t; }
      GrindstoneMenu m = new GrindstoneMenu(1, p.getInventory());
      m.getSlot(0).set(a.copy());
      m.getSlot(1).set(b.copy());
      line("grind", hex(a), hex(b), hex(m.getSlot(2).getItem()));
    }
  }

  static void fuels() throws Exception {
    Method ticks = AbstractFurnaceBlockEntity.class.getDeclaredMethod("getBurnDuration", net.minecraft.server.level.ServerLevel.class, ItemStack.class);
    Method speed = AbstractFurnaceBlockEntity.class.getDeclaredMethod("getSpeedMultiplier", net.minecraft.server.level.ServerLevel.class, ItemStack.class);
    ticks.setAccessible(true);
    speed.setAccessible(true);
    BlockState brewer = Blocks.BREWING_STAND.defaultBlockState();
    LootContext at = new LootContext.Builder(new LootParams.Builder(world).withParameter(LootContextParams.BLOCK_STATE, brewer)
        .withParameter(LootContextParams.BLOCK_ENTITY, new BrewingStandBlockEntity(AT, brewer)).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(AT))
        .withParameter(LootContextParams.CONTAINER, new BrewingStandBlockEntity(AT, brewer)).create(LootContextParamSets.CONTAINER_PROCESS)).create(Optional.empty());
    for (Item i : BuiltInRegistries.ITEM) {
      ItemStack s = new ItemStack(i);
      if (s.isEmpty()) continue;
      if (s.has(DataComponents.COOKING_FUEL)) {
        for (Block b : List.of(Blocks.FURNACE, Blocks.SMOKER, Blocks.BLAST_FURNACE)) {
          BlockState st = b.defaultBlockState();
          BlockEntity e = ((EntityBlock) b).newBlockEntity(AT, st);
          line("burn", hex(s), Block.getId(st), ticks.invoke(e, world, s), speed.invoke(e, world, s));
        }
      } else line("burn", hex(s), 0, -1, 0);
      BrewingFuel f = s.get(DataComponents.BREWING_FUEL);
      if (f != null) line("brew", hex(s), Block.getId(brewer), f.uses().get(at, 0), f.speedMultiplier().get(at, 1.0F));
      Compostable c = s.get(DataComponents.COMPOSTABLE);
      if (c == null) line("comp", 0, hex(s), 0, -1, 0);
      else for (int n = 0; n < 6; n++) {
        BlockState st = Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, n);
        long seed = r.nextLong();
        RandomSource x = RandomSource.create(seed);
        LootContext lc = new LootContext.Builder(new LootParams.Builder(world).withParameter(LootContextParams.BLOCK_STATE, st)
            .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(AT)).create(LootContextParamSets.BLOCK_INTERACT)).withOptionalRandomSource(x).create(Optional.empty());
        line("comp", seed, hex(s), Block.getId(st), c.layers().get(lc, 0), x.nextInt());
      }
    }
  }

  static String cost(ItemCost c) { return c.item().value() == Items.AIR ? "" : hex(c.itemStack()) + "*" + c.count(); }

  static void trades() throws Exception {
    Vanilla.set(world, "environmentAttributes", net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build());
    Method once = AbstractVillager.class.getDeclaredMethod("addOffersFromItemListingsWithoutDuplicates", LootContext.class, MerchantOffers.class, HolderSet.class, int.class);
    Method again = AbstractVillager.class.getDeclaredMethod("addOffersFromItemListings", LootContext.class, MerchantOffers.class, HolderSet.class, int.class);
    once.setAccessible(true);
    again.setAccessible(true);
    var kinds = access.lookupOrThrow(Registries.VILLAGER_TYPE).listElements().toList();
    for (var t : access.lookupOrThrow(Registries.TRADE_SET).listElements().toList()) {
      for (int n = 0; n < 40; n++) {
        long seed = r.nextLong();
        RandomSource x = RandomSource.create(seed);
        world.maps.clear();
        world.scales.clear();
        String variant = "";
        AbstractVillager v;
        if (t.key().identifier().getPath().startsWith("wandering")) v = new WanderingTrader(EntityTypes.WANDERING_TRADER, world);
        else {
          Villager w = new Villager(EntityTypes.VILLAGER, world);
          var k = kinds.get(n % kinds.size());
          w.setVillagerData(w.getVillagerData().withType(k));
          variant = k.key().identifier().toString();
          v = w;
        }
        LootContext c = new LootContext.Builder(new LootParams.Builder(world).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(AT))
            .withParameter(LootContextParams.THIS_ENTITY, v).withParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED, net.minecraft.util.Unit.INSTANCE)
            .create(LootContextParamSets.VILLAGER_TRADE)).withOptionalRandomSource(x).create(Optional.empty());
        MerchantOffers o = new MerchantOffers();
        int count = t.value().calculateNumberOfTrades(c);
        (t.value().allowDuplicates() ? again : once).invoke(null, c, o, t.value().trades(), count);
        StringBuilder b = new StringBuilder();
        for (MerchantOffer f : o) {
          if (b.length() > 0) b.append('|');
          b.append(cost(f.getItemCostA())).append('/').append(f.getItemCostB().map(Picks::cost).orElse("")).append('/').append(hex(f.getResult()))
              .append('/').append(f.getUses()).append('/').append(f.getMaxUses()).append('/').append(f.getXp()).append('/').append(f.getPriceMultiplier());
        }
        line("trade", seed, t.key().identifier(), variant, b, x.nextInt());
      }
    }
  }

  static final List<ItemStack> dropped = new ArrayList<>();

  static void stands() throws Exception {
    List<Item> reagents = List.of(Items.NETHER_WART, Items.NETHER_WART, Items.REDSTONE, Items.GLOWSTONE_DUST, Items.GUNPOWDER, Items.DRAGON_BREATH, Items.DRAGON_BREATH, Items.SUGAR,
        Items.FERMENTED_SPIDER_EYE, Items.BLAZE_POWDER, Items.GHAST_TEAR, Items.STICK);
    var potions = BuiltInRegistries.POTION.listElements().toList();
    World w = LogWorld.of(world);
    for (int n = 0; n < 260; n++) {
      BlockState st = Blocks.BREWING_STAND.defaultBlockState();
      w.block = st;
      BrewingStandBlockEntity e = new BrewingStandBlockEntity(AT, st);
      Vanilla.set(e, "level", w);
      boolean slow = n % 13 == 0;
      ItemStack f = new ItemStack(r.nextInt(9) == 0 ? Items.STICK : Items.BLAZE_POWDER, 1 + r.nextInt(3));
      if (!slow && f.is(Items.BLAZE_POWDER))
        f.set(DataComponents.BREWING_FUEL, new BrewingFuel(new ResolvableInt.Constant(1 + r.nextInt(3)), new ResolvableFloat.Constant(pick(List.of(40f, 77.7f, 100f, 1000f)))));
      for (int k = 0; k < 3; k++) {
        if (r.nextInt(4) == 0) continue;
        Item c = pick(List.of(Items.POTION, Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION));
        Holder<Potion> p = r.nextInt(2) == 0 ? pick(List.of(Potions.WATER, Potions.AWKWARD)) : pick(potions);
        e.setItem(k, PotionContents.createItemStack(c, p));
      }
      e.setItem(3, new ItemStack(pick(reagents), 1 + r.nextInt(3)));
      e.setItem(4, f);
      StringBuilder start = new StringBuilder(), b = new StringBuilder();
      for (int k = 0; k < 5; k++) start.append(k > 0 ? "|" : "").append(hex(e.getItem(k)));
      String last = start.toString();
      int ticks = slow ? 450 : 40;
      dropped.clear();
      // Halfway the ingredient is swapped, as a player would.
      Item swap = pick(reagents);
      for (int t = 0; t < ticks; t++) {
        if (t == ticks / 2 + 2) { e.setItem(3, new ItemStack(swap, 2)); }
        BrewingStandBlockEntity.serverTick(w, AT, st, e);
        StringBuilder now = new StringBuilder();
        for (int k = 0; k < 5; k++) now.append(k > 0 ? "|" : "").append(hex(e.getItem(k)));
        if (b.length() > 0) b.append(' ');
        ContainerData data = (ContainerData) Vanilla.get(e, "dataAccess");
        b.append(data.get(0)).append(',').append(data.get(2)).append(',').append(data.get(1)).append(',').append(data.get(3));
        if (!now.toString().equals(last)) b.append(',').append(now);
        last = now.toString();
      }
      line("stand", start, ticks, hex(new ItemStack(swap, 2)), b, join(dropped));
    }
  }

  static class LogWorld extends World {
    static World of(World from) {
      LogWorld w = blank(LogWorld.class);
      for (Class<?> c = World.class; c != Object.class; c = c.getSuperclass())
        for (java.lang.reflect.Field x : c.getDeclaredFields())
          if (!java.lang.reflect.Modifier.isStatic(x.getModifiers()) && !x.getType().isPrimitive()) {
            Object v = Vanilla.get(from, x.getName());
            if (v != null) Vanilla.set(w, x.getName(), v);
          }
      return w;
    }

    @Override public boolean addFreshEntity(Entity e) {
      if (e instanceof ItemEntity i) dropped.add(i.getItem().copy());
      return true;
    }
  }

  public static void main(String[] args) throws Exception {
    load();
    world = World.make();
    world.biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
    world.block = world.up = world.down = Blocks.AIR.defaultBlockState();
    all = access.lookupOrThrow(Registries.ENCHANTMENT).listElements().toList();
    for (Item i : BuiltInRegistries.ITEM) if (new ItemStack(i).has(DataComponents.ENCHANTABLE)) enchantable.add(i);
    try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "picks.tsv")))) {
      out = w;
      enchanting();
      anvils();
      fuels();
      trades();
      stands();
    }
  }
}
