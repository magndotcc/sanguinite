// Records how vanilla 26.4.1 sends, saves and loads merchants' offers, what they cost, and which offers go
// with a villager's job and level.
//
// Run it outside this folder: javac would take Items.java for Minecraft's class.
// Compile together with Vanilla.java, Loot.java and Picks.java; run: Merchants OUT_DIR. Writes merchants.tsv:
//   save  offers as NBT (binary), loaded from it and sent, price and whether sold out of each; the same after updateDemand + resetUses
//   load  damaged NBT -> the offers as sent, or - when there are none
//   set   job level -> trade set or -
import io.netty.buffer.Unpooled;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.Vec3;

public class Merchants extends Picks {
  static String sent(MerchantOffers o) {
    RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
    MerchantOffers.STREAM_CODEC.encode(b, o);
    byte[] v = new byte[b.readableBytes()];
    b.readBytes(v);
    return HexFormat.of().formatHex(v);
  }

  /** NBT as bytes: its text forgets -0.0 and NaN. */
  static String nbt(Tag t) throws Exception {
    var b = new java.io.ByteArrayOutputStream();
    NbtIo.writeAnyTag(t, new java.io.DataOutputStream(b));
    return HexFormat.of().formatHex(b.toByteArray());
  }

  /** Vanilla walks a stack's enchantments in an order that changes with every start, so at most one. */
  static boolean steady(MerchantOffer o) {
    ItemStack s = o.getResult();
    return s.getOrDefault(DataComponents.ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY).size() < 2
        && s.getOrDefault(DataComponents.STORED_ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY).size() < 2;
  }

  static String prices(MerchantOffers o) {
    StringBuilder b = new StringBuilder();
    for (MerchantOffer f : o) b.append(b.length() > 0 ? "," : "").append(f.getCostA().getCount()).append(f.isOutOfStock() ? "x" : "");
    return b.toString();
  }

  static int number(int usual) {
    return switch (r.nextInt(12)) { case 0 -> r.nextInt(); case 1 -> Integer.MAX_VALUE - r.nextInt(3); case 2 -> Integer.MIN_VALUE + r.nextInt(3); default -> r.nextInt(2 * usual + 1) - usual; };
  }

  /** Vanilla's own offers of a set, and now and then made-up ones. */
  static MerchantOffers some(TradeSet t, boolean wanders, Method make) throws Exception {
    AbstractVillager v = wanders ? new WanderingTrader(EntityTypes.WANDERING_TRADER, world) : new Villager(EntityTypes.VILLAGER, world);
    LootContext c = new LootContext.Builder(new LootParams.Builder(world).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(AT))
        .withParameter(LootContextParams.THIS_ENTITY, v).withParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED, net.minecraft.util.Unit.INSTANCE)
        .create(LootContextParamSets.VILLAGER_TRADE)).withOptionalRandomSource(RandomSource.create(r.nextLong())).create(Optional.empty());
    MerchantOffers o = new MerchantOffers();
    make.invoke(null, c, o, t.trades(), t.calculateNumberOfTrades(c));
    if (r.nextInt(3) == 0) {
      ItemCost a = new ItemCost(randomItem(), 1 + r.nextInt(99));
      if (r.nextBoolean()) a = new ItemCost(Items.POTION.builtInRegistryHolder(), 1 + r.nextInt(3), DataComponentExactPredicate.expect(DataComponents.POTION_CONTENTS, new PotionContents(Potions.WATER)));
      Optional<ItemCost> b = r.nextBoolean() ? Optional.of(new ItemCost(randomItem(), 1 + r.nextInt(64))) : Optional.empty();
      o.add(new MerchantOffer(a, b, worn(randomItem()), r.nextInt(5), number(16), number(30), pick(List.of(0.0F, -0.0F, 0.05F, 0.2F, 1.5F, -1.0F, 1.0E9F)), number(20)));
    }
    o.removeIf(f -> !steady(f));
    if (r.nextInt(2) == 0) for (MerchantOffer f : o) {
      Vanilla.setInt(f, "uses", number(8));
      Vanilla.setInt(f, "demand", number(60));
      f.setSpecialPriceDiff(number(30));
      if (r.nextInt(6) == 0) Vanilla.UNSAFE.putBoolean(f, Vanilla.UNSAFE.objectFieldOffset(Vanilla.field(MerchantOffer.class, "rewardExp")), false);
    }
    return o;
  }

  static Tag junk() {
    return switch (r.nextInt(12)) {
      case 0 -> StringTag.valueOf(pick(List.of("", "minecraft:air", "minecraft:stone", "no such thing", "3")));
      case 1 -> IntTag.valueOf(r.nextInt(5) - 2);
      case 2 -> ByteTag.valueOf((byte) r.nextInt(3));
      case 3 -> DoubleTag.valueOf(pick(List.of(2.5, -2.5, 1.0E12, Double.NaN)));
      case 4 -> LongTag.valueOf(pick(List.of(4294967299L, -1L, 256L)));
      case 5 -> new ListTag();
      case 6 -> new CompoundTag();
      case 7 -> new IntArrayTag(new int[] {1, 2});
      case 8 -> FloatTag.valueOf(pick(List.of(0.5F, 3.0F, -0.0F)));
      case 9 -> ShortTag.valueOf((short) 300);
      case 10 -> { CompoundTag c = new CompoundTag(); c.putInt("minecraft:max_stack_size", r.nextInt(120)); yield c; }
      default -> { CompoundTag c = new CompoundTag(); c.put(pick(List.of("!minecraft:damage", "minecraft:nothing", "minecraft:damage")), new CompoundTag()); yield c; }
    };
  }

  static final List<String> KEYS = List.of("uses", "maxUses", "rewardExp", "specialPrice", "demand", "priceMultiplier", "xp", "buyB", "buy", "sell");

  /** Changes something at a random depth. */
  static void damage(Tag t, int deep) {
    if (t instanceof CompoundTag c) {
      List<String> k = new ArrayList<>(c.keySet());
      Collections.sort(k);
      if (c.contains("buy") && r.nextInt(3) == 0) { c.put(pick(KEYS), junk()); return; }
      if (k.isEmpty()) { c.put(pick(List.of("id", "count", "components")), junk()); return; }
      String s = pick(k);
      if (deep > 0 && r.nextInt(6) != 0 && (c.get(s) instanceof CompoundTag || c.get(s) instanceof ListTag)) damage(c.get(s), deep - 1);
      else if (r.nextInt(3) == 0) c.remove(s);
      else c.put(s, junk());
    } else if (t instanceof ListTag l && !l.isEmpty()) {
      int i = r.nextInt(l.size());
      if (r.nextInt(8) == 0) l.setTag(i, junk()); else damage(l.get(i), deep - 1);
    }
  }

  public static void main(String[] args) throws Exception {
    load();
    world = World.make();
    world.biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
    world.block = world.up = world.down = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    all = access.lookupOrThrow(Registries.ENCHANTMENT).listElements().toList();
    Vanilla.set(world, "environmentAttributes", net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build());
    Method make = AbstractVillager.class.getDeclaredMethod("addOffersFromItemListingsWithoutDuplicates", LootContext.class, MerchantOffers.class, HolderSet.class, int.class);
    make.setAccessible(true);
    var ops = access.createSerializationContext(NbtOps.INSTANCE);
    try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "merchants.tsv")))) {
      out = w;
      for (var t : access.lookupOrThrow(Registries.TRADE_SET).listElements().toList()) {
        boolean wanders = t.key().identifier().getPath().startsWith("wandering");
        for (int n = 0; n < 60; n++) {
          MerchantOffers o = n == 0 ? new MerchantOffers() : some(t.value(), wanders, make);
          Tag tag = MerchantOffers.CODEC.encodeStart(ops, o).getOrThrow();
          o = MerchantOffers.CODEC.parse(ops, tag).getOrThrow();
          tag = MerchantOffers.CODEC.encodeStart(ops, o).getOrThrow();
          String before = sent(o), cost = prices(o);
          for (MerchantOffer f : o) { f.updateDemand(); f.resetUses(); }
          line("save", nbt(tag), before, cost, sent(o), prices(o));
          for (int k = 0; k < 3; k++) {
            Tag bad = tag.copy();
            for (int i = r.nextInt(3); i >= 0; i--) damage(bad, 6);
            if (r.nextInt(60) == 0) bad = junk();
            var got = MerchantOffers.CODEC.parse(ops, bad).resultOrPartial();
            line("load", nbt(bad), got.map(Merchants::sent).orElse("-"));
          }
        }
      }
      for (var p : BuiltInRegistries.VILLAGER_PROFESSION.listElements().toList())
        for (int l = -1; l < 8; l++) line("set", BuiltInRegistries.VILLAGER_PROFESSION.getId(p.value()), l, p.value().getTrades(l) == null ? "-" : p.value().getTrades(l).identifier());
    }
  }
}
