// Shared by the mcitem fixture programs: vanilla 26.4.1's registries, recipes and packet handlers
// without a running server. The server, level and player objects are allocated without their
// constructors, so no world, thread or socket exists; only the item code runs, unchanged.
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.packs.resources.*;
import net.minecraft.sounds.*;
import net.minecraft.stats.*;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.flag.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.material.*;
import net.minecraft.world.level.saveddata.maps.*;
import net.minecraft.world.phys.*;

public class Vanilla {
  static final sun.misc.Unsafe UNSAFE = unsafe();
  static RegistryAccess.Frozen access;
  static CloseableResourceManager resources;
  static RecipeManager recipes;
  static ReloadableServerRegistries.Holder reloadable;

  static sun.misc.Unsafe unsafe() {
    try {
      Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
      f.setAccessible(true);
      return (sun.misc.Unsafe) f.get(null);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  static <T> T blank(Class<T> c) {
    try {
      return c.cast(UNSAFE.allocateInstance(c));
    } catch (InstantiationException e) {
      throw new RuntimeException(e);
    }
  }

  static Field field(Class<?> c, String name) {
    for (Class<?> k = c; k != null; k = k.getSuperclass()) {
      try {
        Field f = k.getDeclaredField(name);
        return f;
      } catch (NoSuchFieldException e) {
        continue;
      }
    }
    throw new RuntimeException("no field " + name + " in " + c);
  }

  /** Sets a field, final or not. */
  static void set(Object o, String name, Object v) {
    UNSAFE.putObject(o, UNSAFE.objectFieldOffset(field(o.getClass(), name)), v);
  }

  static void setInt(Object o, String name, int v) {
    UNSAFE.putInt(o, UNSAFE.objectFieldOffset(field(o.getClass(), name)), v);
  }

  static Object get(Object o, String name) {
    return UNSAFE.getObject(o, UNSAFE.objectFieldOffset(field(o.getClass(), name)));
  }

  static void load() throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
    Pair<WorldDataConfiguration, CloseableResourceManager> packs =
        new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
    resources = packs.getSecond();
    LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
    List<Registry.PendingTags<?>> staticTags =
        TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
    RegistryAccess.Frozen context = initial.getAccessForLoading(RegistryLayer.WORLD);
    List<HolderLookup.RegistryLookup<?>> lookups = TagLoader.buildUpdatedLookups(context, staticTags);
    RegistryAccess.Frozen world =
        RegistryDataLoader.load(resources, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    LayeredRegistryAccess<RegistryLayer> layers = initial.replaceFrom(RegistryLayer.WORLD, world);
    ReloadableServerResources managers =
        ReloadableServerResources.loadResources(
                resources, layers, staticTags, FeatureFlags.DEFAULT_FLAGS,
                net.minecraft.commands.Commands.CommandSelection.DEDICATED,
                net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS, Runnable::run, Runnable::run)
            .join();
    managers.updateComponentsAndStaticRegistryTags();
    reloadable = managers.fullRegistries();
    access = layers.compositeAccess();
    recipes = managers.getRecipeManager();
    recipes.finalizeRecipeLoading(FeatureFlags.DEFAULT_FLAGS);
    server = blank(FakeServer.class);
    Class<?> holder = Class.forName("net.minecraft.server.MinecraftServer$ReloadableResources");
    Constructor<?> make = holder.getDeclaredConstructors()[0];
    make.setAccessible(true);
    set(server, "resources", make.newInstance(resources, managers));
    set(server, "packetProcessor", new net.minecraft.network.PacketProcessor(Thread.currentThread()));
  }

  static FakeServer server;

  static class FakeServer extends DedicatedServer {
    FakeServer() {
      super(null, null, null, null, null, null, null, null, null, null);
    }

    @Override
    public RegistryAccess.Frozen registryAccess() {
      return access;
    }

    @Override
    public ServerScoreboard getScoreboard() {
      return null;
    }
  }

  /** Writes what vanilla did, one line each. */
  interface Log {
    void add(String line);
  }

  static String hex(ItemStack s) {
    RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
    ItemStack.OPTIONAL_STREAM_CODEC.encode(b, s);
    byte[] out = new byte[b.readableBytes()];
    b.readBytes(out);
    return HexFormat.of().formatHex(out);
  }

  static class FakeLevel extends ServerLevel {
    Log log;
    BlockState block;
    int shelves;
    BlockEntity entity;
    long time;
    GameRules rules;
    RandomSource rand;
    List<MapItemSavedData> maps;
    boolean anvilHurt;

    FakeLevel() {
      super(null, null, null, null, null, null, null, false);
    }

    static final BlockPos POS = new BlockPos(0, 64, 0);

    static FakeLevel make(Log log) {
      FakeLevel l = blank(FakeLevel.class);
      l.log = log;
      l.block = Blocks.AIR.defaultBlockState();
      l.rules = new GameRules(FeatureFlags.DEFAULT_FLAGS);
      l.rand = new LegacyRandomSource(1) {
        @Override
        public int nextInt(int bound) {
          return 0;
        }
      };
      l.maps = new ArrayList<>();
      Vanilla.set(l, "dimension", Level.OVERWORLD);
      Vanilla.set(l, "soundSeedGenerator", new LegacyRandomSource(1));
      Vanilla.set(l, "dimensionTypeRegistration", access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD));
      return l;
    }

    @Override public MinecraftServer getServer() { return Vanilla.server; }
    @Override public RecipeManager recipeAccess() { return recipes; }
    @Override public RegistryAccess registryAccess() { return access; }
    @Override public FeatureFlagSet enabledFeatures() { return FeatureFlags.DEFAULT_FLAGS; }
    @Override public GameRules getGameRules() { return rules; }
    @Override public RandomSource getRandom() { return rand; }
    @Override public long getGameTime() { return time; }
    @Override public BlockEntity getBlockEntity(BlockPos p) { return entity; }
    @Override public boolean setBlock(BlockPos p, BlockState s, int flags, int limit) { anvilHurt = true; return true; }
    @Override public boolean removeBlock(BlockPos p, boolean moved) { anvilHurt = true; return true; }
    @Override public void scheduleTick(BlockPos p, Block b, int delay) {}
    @Override public void updateNeighborsAt(BlockPos p, Block b) {}
    @Override public void updateNeighborsAt(BlockPos p, Block b, net.minecraft.world.level.redstone.Orientation o) {}
    @Override public void blockEntityChanged(BlockPos p) {}
    @Override public void updateNeighbourForOutputSignal(BlockPos p, Block b) {}
    @Override public void sendBlockUpdated(BlockPos p, BlockState a, BlockState b, int f) {}
    @Override public void gameEvent(Holder<GameEvent> e, Vec3 p, GameEvent.Context c) {}
    @Override public FluidState getFluidState(BlockPos p) { return Fluids.EMPTY.defaultFluidState(); }

    @Override
    public BlockState getBlockState(BlockPos p) {
      if (p.equals(POS)) return block;
      List<BlockPos> offsets = net.minecraft.world.level.block.EnchantingTableBlock.BOOKSHELF_OFFSETS;
      for (int i = 0; i < shelves && i < offsets.size(); i++) {
        if (POS.offset(offsets.get(i)).equals(p)) return Blocks.BOOKSHELF.defaultBlockState();
      }
      return Blocks.AIR.defaultBlockState();
    }

    @Override
    public void levelEvent(Entity source, int type, BlockPos pos, int data) {
      if (type == 1029 || type == 1030) {
        log.add("V\t" + (anvilHurt ? 1 : 0));
        anvilHurt = false;
      } else if (type == 1042) {
        log.add("G\t" + orbs);
        orbs = 0;
      } else if (type == 1044) {
        log.add("H");
      } else if (type != 1043) {
        log.add("LE\t" + type);
      }
    }

    int orbs;

    @Override
    public boolean addFreshEntity(Entity e) {
      if (e instanceof ExperienceOrb orb) orbs += orb.getValue();
      else log.add("ENTITY\t" + e.getClass().getSimpleName());
      return true;
    }

    @Override public net.minecraft.world.level.BlockGetter getChunkForCollisions(int x, int z) { return null; }
    @Override public List<net.minecraft.world.phys.shapes.VoxelShape> getEntityCollisions(Entity e, AABB b) { return List.of(); }
    @Override public int getNextEntityId() { return 1; }

    @Override
    public <T extends Entity> List<T> getEntities(net.minecraft.world.level.entity.EntityTypeTest<Entity, T> t, AABB b, Predicate<? super T> s) {
      return new ArrayList<>();
    }

    @Override
    public void playSeededSound(Entity except, double x, double y, double z, Holder<SoundEvent> s, SoundSource c, float v, float p, long seed) {
      if (s.value() == SoundEvents.UI_LOOM_TAKE_RESULT || s.value() == SoundEvents.UI_STONECUTTER_TAKE_RESULT
          || s.value() == SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT) log.add("Z");
      else if (s.value() == SoundEvents.BUNDLE_INSERT) log.add("U\t0");
      else if (s.value() == SoundEvents.BUNDLE_INSERT_FAIL) log.add("U\t1");
      else if (s.value() == SoundEvents.BUNDLE_REMOVE_ONE) log.add("U\t2");
    }

    @Override
    public void playLocalSound(double x, double y, double z, SoundEvent s, SoundSource c, float v, float p, boolean d) {
      log.add("N");
    }

    @Override
    public MapItemSavedData getMapData(MapId id) {
      return id.id() >= 0 && id.id() < maps.size() ? maps.get(id.id()) : null;
    }

    @Override
    public void setMapData(MapId id, MapItemSavedData d) {
      while (maps.size() <= id.id()) maps.add(null);
      maps.set(id.id(), d);
      log.add("A\t" + id.id() + "\t" + mapByte(d));
    }

    @Override public MapId getFreeMapId() { return new MapId(maps.size()); }

    static int mapByte(MapItemSavedData d) {
      return d == null ? 0 : (d.scale + 1) | (d.locked ? 128 : 0);
    }
  }

  static class FakePlayer extends ServerPlayer {
    Log log;
    GameType mode;
    java.util.function.Function<Packet<?>, String> packets;
    java.util.function.Function<ItemStack, Integer> ids;

    FakePlayer() {
      super(null, null, null, null);
    }

    static FakePlayer make(FakeLevel level, Log log, java.util.function.Function<ItemStack, Integer> ids, long seed) throws Exception {
      FakePlayer p = blank(FakePlayer.class);
      p.log = log;
      p.ids = ids;
      p.mode = GameType.SURVIVAL;
      p.advancements = blank(FakeAdvancements.class);
      p.advancements.log = log;
      Vanilla.set(p, "type", EntityTypes.PLAYER);
      Vanilla.set(p, "level", level);
      Vanilla.set(p, "position", Vec3.ZERO);
      Vanilla.set(p, "blockPosition", BlockPos.ZERO);
      Vanilla.set(p, "random", new LegacyRandomSource(seed));
      Vanilla.set(p, "abilities", new Abilities());
      Vanilla.set(p, "gameProfile", new GameProfile(new UUID(1, 2), "tester"));
      Vanilla.set(p, "server", Vanilla.server);
      Vanilla.set(p, "uuid", new UUID(1, 2));
      EntityEquipment equipment = new PlayerEquipment(p);
      Vanilla.set(p, "equipment", equipment);
      Vanilla.set(p, "inventory", new Inventory(p, equipment));
      Vanilla.set(p, "useItem", ItemStack.EMPTY);
      Vanilla.set(p, "recipeBook", new ServerRecipeBook((id, out) -> recipes.listDisplaysForRecipe(id, out)));
      for (String n : new String[] {"containerSynchronizer", "containerListener"}) {
        Class<?> c = Class.forName("net.minecraft.server.level.ServerPlayer$" + (n.equals("containerSynchronizer") ? 1 : 2));
        Constructor<?> k = c.getDeclaredConstructors()[0];
        k.setAccessible(true);
        Vanilla.set(p, n, k.newInstance(p));
      }
      ContainerListener real = (ContainerListener) Vanilla.get(p, "containerListener");
      Vanilla.set(p, "containerListener", new ContainerListener() {
        @Override
        public void slotChanged(AbstractContainerMenu m, int i, ItemStack s) {
          Slot slot = m.getSlot(i);
          if (!(slot instanceof ResultSlot) && slot.container == p.getInventory()) p.log.add("I\t" + slot.getContainerSlot());
          real.slotChanged(m, i, s);
        }

        @Override
        public void dataChanged(AbstractContainerMenu m, int id, int v) {}
      });
      FakeConn conn = blank(FakeConn.class);
      conn.player = p;
      conn.log = log;
      Vanilla.set(conn, "server", Vanilla.server);
      Vanilla.set(conn, "dropSpamThrottler", new TickThrottler(1, 1000000000));
      p.connection = conn;
      InventoryMenu menu = new InventoryMenu(p.getInventory(), true, p);
      Vanilla.set(p, "inventoryMenu", menu);
      p.containerMenu = menu;
      return p;
    }

    @Override public GameType gameMode() { return mode; }
    @Override public boolean isDeadOrDying() { return false; }
    @Override public boolean isAlive() { return true; }
    @Override public boolean isSilent() { return false; }
    @Override public boolean isSpectator() { return false; }
    @Override public boolean isWithinBlockInteractionRange(BlockPos p, double extra) { return true; }
    @Override public boolean isWithinEntityInteractionRange(Entity e, double extra) { return true; }
    @Override public TextFilter getTextFilter() { return TextFilter.DUMMY; }
    @Override public boolean isInWater() { return false; }

    @Override
    public ItemEntity drop(ItemStack s, boolean thrown, Prediction prediction) {
      if (!s.isEmpty()) log.add("X\t" + ids.apply(s) + "\t" + (thrown ? 1 : 0));
      return null;
    }

    @Override
    public void awardStat(Stat<?> stat, int count) {
      if (stat.getType() == Stats.ITEM_CRAFTED && count > 0) {
        log.add("C\t" + BuiltInRegistries.ITEM.getId((Item) stat.getValue()) + "\t" + count);
      }
    }

    @Override public void resetStat(Stat<?> stat) {}

    @Override
    public void triggerRecipeCrafted(RecipeHolder<?> r, List<ItemStack> items) {
      log.add("R\t" + r.id().identifier());
    }

    @Override
    public void giveExperienceLevels(int n) {
      log.add("L\t" + n);
      super.giveExperienceLevels(n);
    }

    @Override
    public void onEnchantmentPerformed(ItemStack s, int cost) {
      log.add("E\t" + cost);
      super.onEnchantmentPerformed(s, cost);
    }

    @Override
    public void onEquipItem(EquipmentSlot slot, ItemStack old, ItemStack now) {
      log.add("Q\t" + slot.getName() + "\t" + ids.apply(old) + "\t" + ids.apply(now) + "\t0");
    }

    FakeAdvancements advancements;

    @Override
    public PlayerAdvancements getAdvancements() {
      return advancements;
    }
  }

  /** Nobody listens to any criterion; a brewed potion taken is written down. */
  static class FakeAdvancements extends PlayerAdvancements {
    Log log;

    FakeAdvancements() {
      super(null, null, null, null, null);
    }

    @Override
    public <T extends net.minecraft.advancements.CriterionTriggerInstance> Map<TriggerInstanceKey, T> getTriggerMapForType(
        net.minecraft.advancements.triggers.CriterionTrigger<T> type) {
      if (type.getClass().getSimpleName().equals("BrewedPotionTrigger")) log.add("B");
      return null;
    }
  }

  static class FakeConn extends ServerGamePacketListenerImpl {
    Log log;

    FakeConn() {
      super(null, null, null, null);
    }

    @Override
    public void send(Packet<?> p) {
      log.add(((FakePlayer) player).packets.apply(p));
    }

    @Override
    public void disconnect(net.minecraft.network.chat.Component reason) {
      log.add("KICK");
    }
  }
}
