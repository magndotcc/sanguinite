// Records which recipe vanilla 26.4.1 finds for many crafting grids, most of them near misses, and the
// numbers its recipe book gives recipes.
//
// Compile together with Vanilla.java; run: Grids OUT_DIR. Writes grids.tsv:
//   grid  width height stacks -> recipe (or "-") result remaining
//   valid stack -> whether vanilla lets a recipe or loot table make it (1 or 0)
//   show  display number, recipe, group number (or -1), book category
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.saveddata.maps.MapId;

public class Grids extends Vanilla {
  static {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
  }

  static final Random r = new Random(26_4_1);

  static <T> T pick(List<T> l) { return l.get(r.nextInt(l.size())); }

  static Item random() { return BuiltInRegistries.ITEM.byId(1 + r.nextInt(BuiltInRegistries.ITEM.size() - 1)); }

  /** An item as players hold it, now and then with components that special recipes read. */
  static ItemStack held(Item i) {
    ItemStack s = new ItemStack(i, 1);
    if (s.isDamageableItem() && r.nextInt(2) == 0) s.setDamageValue(1 + r.nextInt(s.getMaxDamage() - 1));
    if (r.nextInt(12) == 0) s.set(DataComponents.CUSTOM_NAME, Component.literal("N"));
    if (i == Items.FILLED_MAP && r.nextInt(3) != 0) s.set(DataComponents.MAP_ID, new MapId(r.nextInt(3)));
    if (i == Items.WRITTEN_BOOK) s.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(net.minecraft.server.network.Filterable.passThrough("T"), "a", r.nextInt(3), List.of(), true));
    if ((s.is(Items.POTION) || s.is(Items.LINGERING_POTION) || s.is(Items.TIPPED_ARROW)) && r.nextInt(3) != 0)
      s = PotionContents.createItemStack(i, pick(BuiltInRegistries.POTION.listElements().toList()));
    if (s.has(DataComponents.BANNER_PATTERNS) && r.nextInt(2) == 0) {
      var b = new BannerPatternLayers.Builder();
      for (int k = r.nextInt(8); k >= 0; k--) b.add(pick(access.lookupOrThrow(Registries.BANNER_PATTERN).listElements().toList()), pick(List.of(DyeColor.values())));
      s.set(DataComponents.BANNER_PATTERNS, b.build());
    }
    if ((i.toString().contains("leather_") || i == Items.WOLF_ARMOR) && r.nextInt(2) == 0) s.set(DataComponents.DYED_COLOR, new DyedItemColor(r.nextInt(1 << 24)));
    if (i == Items.FIREWORK_STAR && r.nextInt(3) != 0)
      s.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(pick(List.of(FireworkExplosion.Shape.values())), it.unimi.dsi.fastutil.ints.IntList.of(r.nextInt(1 << 24)), it.unimi.dsi.fastutil.ints.IntList.of(), r.nextBoolean(), false));
    if (r.nextInt(6) == 0) s.setCount(1 + r.nextInt(s.getMaxStackSize()));
    return s;
  }

  static ItemStack inner() {
    ItemStack s = new ItemStack(random(), 1);
    if (r.nextInt(4) == 0) s.setCount(1 + r.nextInt(99));
    if (r.nextInt(6) == 0) s.set(DataComponents.MAX_STACK_SIZE, 1 + r.nextInt(99));
    if (r.nextInt(8) == 0 && !s.isEmpty()) s.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(ItemStackTemplate.fromNonEmptyStack(new ItemStack(random(), 1 + r.nextInt(3))))));
    return s;
  }

  /** Adds components that a stack may not have together. */
  static ItemStack odd(ItemStack s) {
    if (r.nextInt(5) == 0) s.set(DataComponents.MAX_STACK_SIZE, 1 + r.nextInt(3));
    if (r.nextInt(5) == 0) s.set(DataComponents.MAX_DAMAGE, 1 + r.nextInt(4));
    if (r.nextInt(5) == 0) s.set(DataComponents.DAMAGE, r.nextInt(5));
    if (r.nextInt(5) == 0) s.set(DataComponents.UNBREAKABLE, net.minecraft.util.Unit.INSTANCE);
    if (r.nextInt(6) == 0) s.remove(DataComponents.MAX_STACK_SIZE);
    if (r.nextInt(4) == 0) s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(inner(), ItemStack.EMPTY, inner())));
    if (r.nextInt(5) == 0) s.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(ItemStackTemplate.fromNonEmptyStack(inner()), ItemStackTemplate.fromNonEmptyStack(inner()))));
    if (r.nextInt(5) == 0) s.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(List.of(inner())));
    return s;
  }

  static final List<List<String>> POOLS = List.of(
      List.of("leather_boots", "leather_helmet", "wolf_armor", "leather_horse_armor", "red_dye", "blue_dye", "white_dye", "black_dye"),
      List.of("gunpowder", "paper", "firework_star", "gunpowder", "firework_rocket"),
      List.of("gunpowder", "red_dye", "lime_dye", "diamond", "glowstone_dust", "fire_charge", "feather", "skeleton_skull", "firework_star", "gold_nugget"),
      List.of("written_book", "writable_book", "writable_book"),
      List.of("filled_map", "map", "paper", "map"),
      List.of("white_banner", "white_banner", "red_banner", "shield"),
      List.of("brick", "angler_pottery_sherd", "skull_pottery_sherd", "brick"),
      List.of("arrow", "arrow", "arrow", "arrow", "arrow", "arrow", "arrow", "arrow", "lingering_potion"),
      List.of("iron_sword", "iron_sword", "diamond_pickaxe", "shears", "shears", "bow", "bow"),
      List.of("shulker_box", "red_shulker_box", "blue_dye", "green_dye", "bundle", "white_wool", "white_bed", "white_carpet"),
      List.of("oak_planks", "stick", "cobblestone", "iron_ingot", "gold_ingot", "oak_log", "redstone", "string"),
      List.of("honey_bottle", "milk_bucket", "sugar", "egg", "wheat", "red_mushroom", "brown_mushroom", "bowl", "oxeye_daisy"));

  static List<ItemStack> grid(List<RecipeHolder<?>> all, int w, int h) {
    List<ItemStack> g = new ArrayList<>(Collections.nCopies(w * h, ItemStack.EMPTY));
    int how = r.nextInt(3);
    if (how == 0) {
      List<String> pool = pick(POOLS);
      int n = 1 + r.nextInt(w * h);
      for (int i = 0; i < n; i++) g.set(r.nextInt(w * h), held(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(pick(pool)))));
      return g;
    }
    PlacementInfo p = ((Recipe<?>) pick(all).value()).placementInfo();
    if (p.isImpossibleToPlace()) return g;
    List<Ingredient> in = p.ingredients();
    var at = p.slotsToIngredientIndex();
    int rw = Math.max(1, w), n = at.size();
    if (n == 0) return g;
    if (n <= w * h) {
      boolean flip = r.nextInt(4) == 0;
      int shift = r.nextInt(3) == 0 ? r.nextInt(w * h - n + 1) : 0;
      for (int i = 0; i < n; i++) {
        int k = at.getInt(i);
        if (k < 0) continue;
        int to = i + shift;
        if (flip) to = to / rw * rw + (rw - 1 - to % rw);
        List<Holder<Item>> options = in.get(k).items().toList();
        g.set(to, held(pick(options).value()));
      }
    }
    if (how == 2) {
      int change = r.nextInt(w * h);
      g.set(change, r.nextBoolean() ? ItemStack.EMPTY : held(r.nextBoolean() ? random() : g.stream().filter(s -> !s.isEmpty()).findAny().map(ItemStack::getItem).orElse(Items.STICK)));
    }
    return g;
  }

  static String join(Iterable<ItemStack> l) {
    StringBuilder b = new StringBuilder();
    for (ItemStack s : l) { if (b.length() > 0) b.append(','); b.append(hex(s)); }
    return b.toString();
  }

  public static void main(String[] args) throws Exception {
    load();
    FakeLevel level = FakeLevel.make(l -> {});
    List<RecipeHolder<?>> all = new ArrayList<>();
    for (RecipeHolder<?> h : recipes.getRecipes()) if (h.value() instanceof CraftingRecipe) all.add(h);
    all.sort(Comparator.comparing(h -> h.id().identifier().toString()));
    int found = 0;
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "grids.tsv")))) {
      for (int n = 0; n < 50000; n++) {
        int side = r.nextInt(5) == 0 ? 2 : 3;
        List<ItemStack> g = grid(all, side, side);
        if (n >= 40000) for (ItemStack s : g) if (!s.isEmpty() && r.nextInt(3) == 0) odd(s);
        CraftingInput in = CraftingInput.of(side, side, g);
        var hit = recipes.getRecipeFor(RecipeType.CRAFTING, in, level);
        if (hit.isEmpty()) out.println("grid\t" + side + "\t" + side + "\t" + join(g) + "\t-\t\t");
        else {
          found++;
          out.println("grid\t" + side + "\t" + side + "\t" + join(g) + "\t" + hit.get().id().identifier() + "\t" + hex(hit.get().value().assemble(in)) + "\t" + join(hit.get().value().getRemainingItems(in)));
        }
      }
      for (int n = 0; n < 6000; n++) {
        ItemStack s = odd(held(random()));
        out.println("valid\t" + hex(s) + "\t" + (ItemStack.validateStrict(s).isSuccess() ? 1 : 0));
      }
      List<?> shown = (List<?>) get(recipes, "allDisplays");
      for (Object o : shown) {
        RecipeManager.ServerDisplayInfo d = (RecipeManager.ServerDisplayInfo) o;
        out.println("show\t" + d.display().id().index() + "\t" + d.parent().id().identifier() + "\t" + d.display().group().orElse(-1) + "\t" + BuiltInRegistries.RECIPE_BOOK_CATEGORY.getKey(d.display().category()));
      }
      System.err.println("done, found " + found + ", displays " + shown.size());
    }
  }
}
