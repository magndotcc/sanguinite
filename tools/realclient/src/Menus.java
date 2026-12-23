import com.mojang.authlib.GameProfile;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipePropertySet;

/** How many slots and data values the client's menu of a type has: asked of vanilla's own menus, built with a player that is only a shell. */
final class Menus {
  private static final Map<MenuType<?>, int[]> SIZES = new HashMap<>();
  private static final sun.misc.Unsafe UNSAFE;

  static {
    try {
      Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
      f.setAccessible(true);
      UNSAFE = (sun.misc.Unsafe) f.get(null);
    } catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  static final class NoRecipes extends RecipeManager {
    NoRecipes() {
      super(null);
    }

    @Override
    public RecipePropertySet propertySet(ResourceKey<RecipePropertySet> k) {
      return RecipePropertySet.EMPTY;
    }
  }

  static final class ShellLevel extends ServerLevel {
    RecipeManager recipes;

    ShellLevel() {
      super(null, null, null, null, null, null, List.of(), false);
    }

    @Override
    public RecipeManager recipeAccess() {
      return recipes;
    }

    @Override
    public net.minecraft.core.RegistryAccess.Frozen registryAccess() {
      return Game.vanilla;
    }
  }

  static final class ShellPlayer extends ServerPlayer {
    ServerLevel at;

    ShellPlayer() {
      super(null, null, new GameProfile(null, null), null);
    }

    @Override
    public ServerLevel level() {
      return at;
    }

    @Override
    public net.minecraft.core.RegistryAccess.Frozen registryAccess() {
      return Game.vanilla;
    }
  }

  static void start() throws Exception {
    ShellPlayer p = (ShellPlayer) UNSAFE.allocateInstance(ShellPlayer.class);
    ShellLevel l = (ShellLevel) UNSAFE.allocateInstance(ShellLevel.class);
    l.recipes = (RecipeManager) UNSAFE.allocateInstance(NoRecipes.class);
    p.at = l;
    Field data = AbstractContainerMenu.class.getDeclaredField("dataSlots");
    data.setAccessible(true);
    for (MenuType<?> t : BuiltInRegistries.MENU) {
      AbstractContainerMenu m = t.create(1, new Inventory(p, new EntityEquipment()));
      SIZES.put(t, new int[] {m.slots.size(), ((List<?>) data.get(m)).size()});
    }
  }

  static int slots(MenuType<?> t) {
    return SIZES.get(t)[0];
  }

  static int data(MenuType<?> t) {
    return SIZES.get(t)[1];
  }

  static String all() {
    StringBuilder s = new StringBuilder();
    SIZES.forEach((t, n) -> s.append(BuiltInRegistries.MENU.getKey(t).getPath()).append(' ').append(n[0]).append('/').append(n[1]).append("  "));
    return s.toString();
  }
}
