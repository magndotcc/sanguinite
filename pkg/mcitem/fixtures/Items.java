// Generates vanilla 26.4.1 item stack rule fixtures.
// Run:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" \
//       pkg/mcitem/fixtures/Items.java $HOME/.cache/bmc-ref/fixtures/mcitem/items.tsv
import com.mojang.datafixers.util.Pair;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.item.enchantment.Repairable;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.WorldDataConfiguration;

public class Items {
  static RegistryAccess.Frozen access() throws Exception {
    PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
    Pair<WorldDataConfiguration, CloseableResourceManager> packs =
        new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
    CloseableResourceManager resources = packs.getSecond();
    LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
    List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
    RegistryAccess.Frozen context = initial.getAccessForLoading(RegistryLayer.WORLD);
    List<HolderLookup.RegistryLookup<?>> contextRegistries = TagLoader.buildUpdatedLookups(context, staticTags);
    RegistryAccess.Frozen world = RegistryDataLoaderProxy.load(resources, contextRegistries);
    staticTags.forEach(Registry.PendingTags::apply);
    initial.replaceFrom(RegistryLayer.WORLD, world);
    RegistryAccess.Frozen access = initial.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(DataComponentInitializers.PendingComponents::apply);
    return access;
  }

  static class RegistryDataLoaderProxy {
    static RegistryAccess.Frozen load(CloseableResourceManager resources, List<HolderLookup.RegistryLookup<?>> lookups) {
      return net.minecraft.resources.RegistryDataLoader.load(resources, lookups,
          net.minecraft.resources.RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    }
  }

  static String bits(float f) { return Integer.toHexString(Float.floatToRawIntBits(f)); }
  static String bits(double d) { return Long.toHexString(Double.doubleToRawLongBits(d)); }

  public static void main(String[] args) throws Exception {
    Path outPath = Path.of(args.length > 0 ? args[0] : "items.tsv");
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    RegistryAccess.Frozen access = access();
    StringBuilder out = new StringBuilder();
    for (Item item : BuiltInRegistries.ITEM) {
      int id = BuiltInRegistries.ITEM.getId(item);
      ItemStack st = new ItemStack(item, 1);
      int maxStack = st.getMaxStackSize();
      int maxDamage = st.getMaxDamage();
      boolean damageable = st.isDamageableItem();
      int useDuration = st.getUseDuration(null);
      String anim = st.getUseAnimation().getSerializedName();
      ItemAttributeModifiers mods = st.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
      double ad = mods.compute(Attributes.ATTACK_DAMAGE, 0.0, EquipmentSlot.MAINHAND);
      double as = mods.compute(Attributes.ATTACK_SPEED, 0.0, EquipmentSlot.MAINHAND);
      FoodProperties food = st.get(DataComponents.FOOD);
      String foodNutrition = "-1";
      String foodSat = "0";
      String foodAlways = "0";
      if (food != null) {
        foodNutrition = Integer.toString(food.nutrition());
        foodSat = bits(food.saturation());
        foodAlways = food.canAlwaysEat() ? "1" : "0";
      }
      Consumable cons = st.get(DataComponents.CONSUMABLE);
      String consSec = "-";
      String consAnim = "-";
      String consPart = "0";
      if (cons != null) {
        consSec = bits(cons.consumeSeconds());
        consAnim = cons.animation().getSerializedName();
        consPart = cons.hasConsumeParticles() ? "1" : "0";
      }
      Weapon weapon = st.get(DataComponents.WEAPON);
      String wpnDmg = "-1";
      String wpnDis = "0";
      if (weapon != null) {
        wpnDmg = Integer.toString(weapon.itemDamagePerAttack());
        wpnDis = bits(weapon.disableBlockingForSeconds());
      }
      Enchantable ench = st.get(DataComponents.ENCHANTABLE);
      String enchVal = ench == null ? "-1" : Integer.toString(ench.value());
      Equippable eq = st.get(DataComponents.EQUIPPABLE);
      String eqSlot = eq == null ? "-" : eq.slot().name();
      out.append("ITEM\t").append(id)
          .append('\t').append(maxStack)
          .append('\t').append(maxDamage)
          .append('\t').append(damageable ? "1" : "0")
          .append('\t').append(useDuration)
          .append('\t').append(anim)
          .append('\t').append(bits(ad))
          .append('\t').append(bits(as))
          .append('\t').append(foodNutrition)
          .append('\t').append(foodSat)
          .append('\t').append(foodAlways)
          .append('\t').append(consSec)
          .append('\t').append(consAnim)
          .append('\t').append(consPart)
          .append('\t').append(wpnDmg)
          .append('\t').append(wpnDis)
          .append('\t').append(enchVal)
          .append('\t').append(eqSlot)
          .append('\n');
      Repairable rep = st.get(DataComponents.REPAIRABLE);
      if (rep != null) {
        StringBuilder ids = new StringBuilder();
        boolean first = true;
        for (Holder<Item> h : rep.items()) {
          if (!first) ids.append(',');
          first = false;
          ids.append(BuiltInRegistries.ITEM.getId(h.value()));
        }
        out.append("REPAIR\t").append(id).append('\t').append(ids).append('\n');
      }
      if (damageable) {
        int[] values = { -5, 0, 1, Math.max(0, maxDamage - 2), Math.max(0, maxDamage - 1), maxDamage, maxDamage + 5 };
        for (int v : values) {
          ItemStack d = new ItemStack(item, 5);
          d.setDamageValue(v);
          out.append("DAMAGE\t").append(id)
              .append('\t').append(v)
              .append('\t').append(d.getDamageValue())
              .append('\t').append(d.isDamaged() ? "1" : "0")
              .append('\t').append(d.isBroken() ? "1" : "0")
              .append('\t').append(d.nextDamageWillBreak() ? "1" : "0")
              .append('\t').append(d.getBarWidth())
              .append('\t').append(d.isStackable() ? "1" : "0")
              .append('\n');
        }
      }
    }
    // Tool rules for every block state's default block.
    for (Item item : BuiltInRegistries.ITEM) {
      ItemStack st = new ItemStack(item, 1);
      if (st.get(DataComponents.TOOL) == null) continue;
      int id = BuiltInRegistries.ITEM.getId(item);
      for (Block block : BuiltInRegistries.BLOCK) {
        int bid = BuiltInRegistries.BLOCK.getId(block);
        BlockState state = block.defaultBlockState();
        out.append("TOOL\t").append(id)
            .append('\t').append(bid)
            .append('\t').append(bits(st.getDestroySpeed(state)))
            .append('\t').append(st.isCorrectToolForDrops(state) ? "1" : "0")
            .append('\n');
      }
    }
    Files.writeString(outPath, out.toString(), StandardCharsets.UTF_8);
  }
}
