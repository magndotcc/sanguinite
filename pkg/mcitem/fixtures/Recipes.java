// Generates vanilla 26.4.1 recipe fixtures: every recipe assembled from its own ingredients,
// with vanilla's matched recipe, result stack, remaining items, placement info and category.
// Run:
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" \
//       pkg/mcitem/fixtures/Recipes.java $HOME/.cache/bmc-ref/fixtures/mcitem/recipes.tsv
import com.mojang.datafixers.util.Pair;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.IntList;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.predicates.MinMaxBounds;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.predicates.PotionsPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.saveddata.maps.MapId;

public class Recipes {
  static RegistryAccess.Frozen access;
  static CloseableResourceManager resources;

  static void load() throws Exception {
    PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
    Pair<WorldDataConfiguration, CloseableResourceManager> packs =
        new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
    resources = packs.getSecond();
    LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
    List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
    RegistryAccess.Frozen context = initial.getAccessForLoading(RegistryLayer.WORLD);
    List<HolderLookup.RegistryLookup<?>> contextRegistries = TagLoader.buildUpdatedLookups(context, staticTags);
    RegistryAccess.Frozen world = RegistryDataLoader.load(resources, contextRegistries, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    staticTags.forEach(Registry.PendingTags::apply);
    LayeredRegistryAccess<RegistryLayer> layers = initial.replaceFrom(RegistryLayer.WORLD, world);
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(layers.compositeAccess()).forEach(DataComponentInitializers.PendingComponents::apply);
    List<HolderLookup.RegistryLookup<?>> reloadLookups = TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.RELOADABLE), List.of());
    RegistryAccess.Frozen reloadable = RegistryDataLoader.load(resources, reloadLookups, RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join();
    layers = layers.replaceFrom(RegistryLayer.RELOADABLE, reloadable);
    access = layers.compositeAccess();
  }

  static Object fld(Object o, String name) {
    try {
      Class<?> c = o.getClass();
      while (c != null) {
        try {
          Field f = c.getDeclaredField(name);
          f.setAccessible(true);
          return f.get(o);
        } catch (NoSuchFieldException e) {
          c = c.getSuperclass();
        }
      }
      throw new NoSuchFieldException(name + " in " + o.getClass());
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  static String hex(ItemStack s) {
    RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
    ItemStack.OPTIONAL_STREAM_CODEC.encode(b, s);
    return ByteBufUtil.hexDump(b);
  }

  static ItemStack first(Ingredient ing) {
    Holder<Item> h = ing.items().findFirst().orElseThrow();
    return new ItemStack(h.value(), 1);
  }

  static ItemStack firstDistinct(Ingredient ing, Ingredient avoid) {
    for (Holder<Item> h : ing.items().toList()) {
      ItemStack st = new ItemStack(h.value(), 1);
      if (!avoid.test(st)) return st;
    }
    return first(ing);
  }

  static String csvStacks(List<ItemStack> stacks) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < stacks.size(); i++) {
      if (i > 0) sb.append(',');
      sb.append(hex(stacks.get(i)));
    }
    return sb.toString();
  }

  static String name(Recipe<?> r, ResourceKey<Recipe<?>> key) {
    return key.identifier().toString();
  }

  static String typeOf(Recipe<?> r) {
    Identifier id = BuiltInRegistries.RECIPE_SERIALIZER.getKey(r.getSerializer());
    return id == null ? "?" : id.toString();
  }

  static String matchedName(CraftingInput input, Registry<Recipe<?>> recipes, String ownType) {
    if (ownType.equals("minecraft:crafting_special_mapextending")) return "-";
    for (Holder.Reference<Recipe<?>> h : recipes.listElements().toList()) {
      Recipe<?> cand = h.value();
      if (cand.getType() != RecipeType.CRAFTING) continue;
      try {
        if (((Recipe<CraftingInput>) (Recipe<?>) cand).matches(input, null)) return h.key().identifier().toString();
      } catch (Throwable th) {
        // MapExtending needs a Level; nothing else should throw.
      }
    }
    return "-";
  }

  static String bookCat(Recipe<?> r) {
    try {
      RecipeBookCategory cat = r.recipeBookCategory();
      if (cat == null) return "-";
      Identifier id = BuiltInRegistries.RECIPE_BOOK_CATEGORY.getKey(cat);
      return id == null ? "-" : id.toString();
    } catch (Throwable th) {
      return "-";
    }
  }

  static String placeSlots(Recipe<?> r) {
    try {
      PlacementInfo p = r.placementInfo();
      StringBuilder sb = new StringBuilder();
      IntList l = p.slotsToIngredientIndex();
      for (int i = 0; i < l.size(); i++) {
        if (i > 0) sb.append(',');
        sb.append(l.getInt(i));
      }
      return sb.toString();
    } catch (Throwable th) {
      return "";
    }
  }

  static int placeIngCount(Recipe<?> r) {
    try {
      return r.placementInfo().ingredients().size();
    } catch (Throwable th) {
      return 0;
    }
  }

  public static void main(String[] args) throws Exception {
    Path outPath = Path.of(args.length > 0 ? args[0] : "recipes.tsv");
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    load();
    Registry<Recipe<?>> recipes = access.lookupOrThrow(Registries.RECIPE);
    var dungeon = access.lookupOrThrow(Registries.BANNER_PATTERN).listElements().findFirst().orElseThrow();
    var potionStrength = access.lookupOrThrow(Registries.POTION).get(net.minecraft.resources.ResourceKey.create(Registries.POTION, Identifier.parse("minecraft:strength"))).orElseThrow();
    StringBuilder out = new StringBuilder();
    int count = 0;
    for (Holder.Reference<Recipe<?>> holder : recipes.listElements().toList()) {
      Recipe<?> r = holder.value();
      String nm = name(r, holder.key());
      String ty = typeOf(r);
      if (r.getType() == RecipeType.CRAFTING) {
        CraftingRecipe cr = (CraftingRecipe) r;
        int width = 0, height = 0;
        List<ItemStack> stacks = new ArrayList<>();
        List<Optional<Ingredient>> optionalIngs = null;
        if (r instanceof ShapedRecipe sr) {
          width = sr.getWidth();
          height = sr.getHeight();
          optionalIngs = sr.getIngredients();
          for (Optional<Ingredient> oi : optionalIngs) {
            stacks.add(oi.isPresent() ? first(oi.get()) : ItemStack.EMPTY);
          }
        } else if (r instanceof ShapelessRecipe) {
          List<Ingredient> ings = r.placementInfo().ingredients();
          width = ings.size();
          height = 1;
          for (Ingredient ing : ings) stacks.add(first(ing));
        } else if (ty.equals("minecraft:crafting_transmute")) {
          Ingredient input = (Ingredient) fld(r, "input");
          Ingredient material = (Ingredient) fld(r, "material");
          MinMaxBounds.Ints mc = (MinMaxBounds.Ints) fld(r, "materialCount");
          boolean add = (Boolean) fld(r, "addMaterialCountToResult");
          int lo = mc.min().orElse(1);
          int hi = mc.max().orElse(8);
          int n = add && lo < 2 && hi >= 2 ? 2 : lo;
          if (n > hi) n = hi;
          width = n + 1;
          height = 1;
          stacks.add(first(input));
          for (int i = 0; i < n; i++) stacks.add(first(material));
        } else if (ty.equals("minecraft:crafting_dye")) {
          Ingredient target = (Ingredient) fld(r, "target");
          Ingredient dye = (Ingredient) fld(r, "dye");
          width = 2;
          height = 1;
          stacks.add(first(target));
          stacks.add(first(dye));
        } else if (ty.equals("minecraft:crafting_imbue")) {
          Ingredient source = (Ingredient) fld(r, "source");
          Ingredient material = (Ingredient) fld(r, "material");
          width = 3;
          height = 3;
          ItemStack src = first(source);
          src.set(DataComponents.POTION_CONTENTS, new PotionContents(potionStrength));
          for (int i = 0; i < 9; i++) {
            if (i == 4) stacks.add(src);
            else stacks.add(first(material));
          }
        } else if (ty.equals("minecraft:crafting_decorated_pot")) {
          Ingredient back = (Ingredient) fld(r, "backPattern");
          Ingredient left = (Ingredient) fld(r, "leftPattern");
          Ingredient right = (Ingredient) fld(r, "rightPattern");
          Ingredient front = (Ingredient) fld(r, "frontPattern");
          width = 3;
          height = 3;
          for (int i = 0; i < 9; i++) stacks.add(ItemStack.EMPTY);
          List<Holder<Item>> backItems = back.items().toList();
          ItemStack backStack = new ItemStack(backItems.get(Math.min(1, backItems.size() - 1)).value(), 1);
          stacks.set(1, backStack);
          stacks.set(3, first(left));
          stacks.set(5, first(right));
          stacks.set(7, first(front));
        } else if (ty.equals("minecraft:crafting_special_bookcloning")) {
          Ingredient source = (Ingredient) fld(r, "source");
          Ingredient material = (Ingredient) fld(r, "material");
          width = 2;
          height = 1;
          ItemStack book = first(source);
          book.set(DataComponents.WRITTEN_BOOK_CONTENT,
              new WrittenBookContent(
                  net.minecraft.server.network.Filterable.passThrough("Title"),
                  "Author", 0,
                  List.of(net.minecraft.server.network.Filterable.passThrough(Component.literal("Page"))),
                  true));
          stacks.add(book);
          stacks.add(firstDistinct(material, source));
        } else if (ty.equals("minecraft:crafting_special_firework_rocket")) {
          Ingredient shell = (Ingredient) fld(r, "shell");
          Ingredient fuel = (Ingredient) fld(r, "fuel");
          Ingredient star = (Ingredient) fld(r, "star");
          width = 3;
          height = 1;
          ItemStack starStack = first(star);
          starStack.set(DataComponents.FIREWORK_EXPLOSION,
              new FireworkExplosion(FireworkExplosion.Shape.STAR, IntList.of(1, 2), IntList.of(3), true, false));
          stacks.add(first(shell));
          stacks.add(first(fuel));
          stacks.add(starStack);
        } else if (ty.equals("minecraft:crafting_special_firework_star")) {
          Ingredient fuel = (Ingredient) fld(r, "fuel");
          Ingredient dye = (Ingredient) fld(r, "dye");
          Ingredient trail = (Ingredient) fld(r, "trail");
          Ingredient twinkle = (Ingredient) fld(r, "twinkle");
          Map<FireworkExplosion.Shape, Ingredient> shapes = (Map<FireworkExplosion.Shape, Ingredient>) fld(r, "shapes");
          width = 3;
          height = 2;
          stacks.add(first(fuel));
          stacks.add(first(dye));
          stacks.add(first(trail));
          stacks.add(first(twinkle));
          stacks.add(first(shapes.values().iterator().next()));
          stacks.add(ItemStack.EMPTY);
        } else if (ty.equals("minecraft:crafting_special_firework_star_fade")) {
          Ingredient target = (Ingredient) fld(r, "target");
          Ingredient dye = (Ingredient) fld(r, "dye");
          width = 2;
          height = 1;
          ItemStack tgt = first(target);
          tgt.set(DataComponents.FIREWORK_EXPLOSION,
              new FireworkExplosion(FireworkExplosion.Shape.CREEPER, IntList.of(1), IntList.of(), true, true));
          stacks.add(tgt);
          stacks.add(first(dye));
        } else if (ty.equals("minecraft:crafting_special_bannerduplicate")) {
          Ingredient banner = (Ingredient) fld(r, "banner");
          width = 2;
          height = 1;
          ItemStack target = first(banner);
          ItemStack source = new ItemStack(target.getItem(), 1);
          source.set(DataComponents.BANNER_PATTERNS,
              new BannerPatternLayers(List.of(new BannerPatternLayers.Layer(dungeon, DyeColor.RED))));
          stacks.add(target);
          stacks.add(source);
        } else if (ty.equals("minecraft:crafting_special_shielddecoration")) {
          Ingredient banner = (Ingredient) fld(r, "banner");
          Ingredient target = (Ingredient) fld(r, "target");
          width = 2;
          height = 1;
          ItemStack bn = first(banner);
          bn.set(DataComponents.BANNER_PATTERNS,
              new BannerPatternLayers(List.of(new BannerPatternLayers.Layer(dungeon, DyeColor.BLUE))));
          stacks.add(bn);
          stacks.add(first(target));
        } else if (ty.equals("minecraft:crafting_special_repairitem")) {
          width = 2;
          height = 1;
          ItemStack a = new ItemStack(Items.DIAMOND_SWORD, 1);
          a.setDamageValue(10);
          ItemStack b = new ItemStack(Items.DIAMOND_SWORD, 1);
          b.setDamageValue(20);
          stacks.add(a);
          stacks.add(b);
        } else if (ty.equals("minecraft:crafting_special_mapextending")) {
          Ingredient map = (Ingredient) fld(r, "map");
          Ingredient material = (Ingredient) fld(r, "material");
          width = 3;
          height = 3;
          ItemStack mapStack = first(map);
          mapStack.set(DataComponents.MAP_ID, new MapId(1));
          for (int i = 0; i < 9; i++) {
            if (i == 4) stacks.add(mapStack);
            else stacks.add(first(material));
          }
        } else {
          out.append("SKIP\t").append(nm).append('\t').append(ty).append('\n');
          continue;
        }
        CraftingInput input = CraftingInput.of(width, height, stacks);
        String matched = matchedName(input, recipes, ty);
        ItemStack result = cr.assemble(input);
        List<ItemStack> remaining = new ArrayList<>();
        try {
          remaining = cr.getRemainingItems(input);
        } catch (Throwable th) {
          remaining = new ArrayList<>();
        }
        out.append("CRAFT\t").append(nm)
            .append('\t').append(ty)
            .append('\t').append(input.width()).append('\t').append(input.height())
            .append('\t').append(matched)
            .append('\t').append(hex(result))
            .append('\t').append(csvStacks(remaining))
            .append('\t').append(bookCat(r))
            .append('\t').append(placeSlots(r))
            .append('\t').append(placeIngCount(r))
            .append('\t').append(csvStacks(input.items()))
            .append('\n');
        count++;
      } else if (r instanceof AbstractCookingRecipe cook) {
        Ingredient ing = r.placementInfo().ingredients().get(0);
        ItemStack in = first(ing);
        SingleRecipeInput sri = new SingleRecipeInput(in);
        ItemStack result = ((Recipe<SingleRecipeInput>) (Recipe<?>) r).assemble(sri);
        out.append("COOK\t").append(nm)
            .append('\t').append(ty)
            .append('\t').append(hex(in))
            .append('\t').append(hex(result))
            .append('\t').append(cook.cookingTime())
            .append('\t').append(Integer.toHexString(Float.floatToRawIntBits(cook.experience())))
            .append('\t').append(bookCat(r))
            .append('\t').append(placeSlots(r))
            .append('\t').append(placeIngCount(r))
            .append('\n');
        count++;
      } else if (r instanceof StonecutterRecipe sc) {
        Ingredient ing = r.placementInfo().ingredients().get(0);
        ItemStack in = first(ing);
        SingleRecipeInput sri = new SingleRecipeInput(in);
        ItemStack result = ((Recipe<SingleRecipeInput>) (Recipe<?>) sc).assemble(sri);
        out.append("STONE\t").append(nm)
            .append('\t').append(hex(in))
            .append('\t').append(hex(result))
            .append('\t').append(bookCat(r))
            .append('\t').append(placeSlots(r))
            .append('\t').append(placeIngCount(r))
            .append('\n');
        count++;
      } else if (r instanceof SmithingRecipe sm) {
        ItemStack template = sm.templateIngredient().isPresent() ? first(sm.templateIngredient().get()) : ItemStack.EMPTY;
        ItemStack base = first(sm.baseIngredient());
        ItemStack addition = sm.additionIngredient().isPresent() ? first(sm.additionIngredient().get()) : ItemStack.EMPTY;
        SmithingRecipeInput sri = new SmithingRecipeInput(template, base, addition);
        ItemStack result = sm.assemble(sri);
        String matched = "-";
        for (Holder.Reference<Recipe<?>> hh : recipes.listElements().toList()) {
          Recipe<?> cand = hh.value();
          if (cand.getType() != RecipeType.SMITHING) continue;
          try {
            if (((Recipe<SmithingRecipeInput>) (Recipe<?>) cand).matches(sri, null)) { matched = hh.key().identifier().toString(); break; }
          } catch (Throwable th) {}
        }
        out.append("SMITH\t").append(nm)
            .append('\t').append(ty)
            .append('\t').append(hex(template))
            .append('\t').append(hex(base))
            .append('\t').append(hex(addition))
            .append('\t').append(hex(result))
            .append('\t').append(matched)
            .append('\t').append(bookCat(r))
            .append('\t').append(placeSlots(r))
            .append('\t').append(placeIngCount(r))
            .append('\n');
        count++;
      } else if (r instanceof BrewingRecipe br) {
        PotionIngredient pin = br.getInput();
        PotionIngredient reag = br.getReagent();
        HolderSet<Potion> ps = pin.potions().orElseThrow().potions().orElseThrow();
        Holder<Potion> potion = ps.iterator().next();
        ItemStack in = first(pin.ingredient());
        in.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
        ItemStack reagent = first(reag.ingredient());
        BrewingInput bi = new BrewingInput(in, reagent);
        ItemStack result = br.assemble(bi);
        out.append("BREW\t").append(nm)
            .append('\t').append(hex(in))
            .append('\t').append(hex(reagent))
            .append('\t').append(hex(result))
            .append('\t').append(bookCat(r))
            .append('\n');
        count++;
      } else {
        out.append("SKIP\t").append(nm).append('\t').append(ty).append('\n');
      }
    }
    out.append("TOTAL\t").append(count).append('\n');
    Files.writeString(outPath, out.toString(), StandardCharsets.UTF_8);
  }
}
