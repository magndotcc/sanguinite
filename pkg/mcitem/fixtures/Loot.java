// Rolls every vanilla 26.4.1 loot table in many situations and records the exact stacks, in order.
//
// Run with the classpath of /tmp/mc-oracle/classpath.txt: Loot OUT_DIR [rolls per table]
// Writes loot.tsv: "table TAB seed TAB situation TAB stacks TAB maps TAB next", where the situation is
// `key=value` pairs split by `;`, the stacks are network-coded hex split by `,`, `maps` holds the scale + 1
// of each treasure map made, and `next` is the random source's nextInt() after the roll.
// Lines starting with "fill" spread a chest's table over 27 slots, "order" ones record named sequences.
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.TagKey;
import net.minecraft.util.*;
import net.minecraft.util.context.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.raid.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.material.*;
import net.minecraft.world.level.saveddata.maps.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.*;

public class Loot extends Vanilla {
  static {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
  }
  static final BlockPos AT = new BlockPos(8, 70, 8);

  static class World extends FakeLevel {
    BlockState up, down;
    Holder<Biome> biome;
    List<Integer> scales;

    static World make() {
      World w = blank(World.class);
      FakeLevel f = FakeLevel.make(line -> {});
      for (Class<?> c = FakeLevel.class; c != Object.class; c = c.getSuperclass())
        for (java.lang.reflect.Field x : c.getDeclaredFields())
          if (!java.lang.reflect.Modifier.isStatic(x.getModifiers())) {
            Object v = null;
            if (x.getType().isPrimitive()) continue;
            v = Vanilla.get(f, x.getName());
            if (v != null) Vanilla.set(w, x.getName(), v);
          }
      w.scales = new ArrayList<>();
      return w;
    }

    @Override public BlockState getBlockState(BlockPos p) {
      if (p.equals(AT)) return block;
      if (p.equals(AT.above())) return up;
      if (p.equals(AT.below())) return down;
      return Blocks.AIR.defaultBlockState();
    }

    @Override public Holder<Biome> getBiome(BlockPos p) { return biome; }
    @Override public boolean isLoaded(BlockPos p) { return true; }
    @Override public boolean isRaided(BlockPos p) { return false; }
    @Override public Raid getRaidAt(BlockPos p) { return null; }
    @Override public Difficulty getDifficulty() { return Difficulty.NORMAL; }
    @Override public net.minecraft.server.ServerScoreboard getScoreboard() { return new net.minecraft.server.ServerScoreboard(Vanilla.server); }
    @Override public int getSeaLevel() { return 63; }

    @Override public StructureManager structureManager() {
      return new StructureManager(null, null, null) {
        @Override public StructureStart getStructureAt(BlockPos p, HolderSet<Structure> s) { return null; }
      };
    }

    @Override public BlockPos findNearestMapStructure(HolderSet<Structure> s, BlockPos from, int radius, boolean known) {
      String name = s.unwrapKey().map(k -> "#" + k.location()).orElseGet(() -> s.get(0).unwrapKey().get().identifier().toString());
      return new BlockPos(name.length() * 100 + radius, 64, known ? -500 : 500);
    }

    @Override public void setMapData(MapId id, MapItemSavedData d) {
      if (id.id() == maps.size()) scales.add(d.scale + 1);
      while (maps.size() <= id.id()) maps.add(null);
      maps.set(id.id(), d);
    }
  }

  static World world;
  static Random r = new Random(26_4_1);

  static <T> T pick(List<T> l) { return l.get(r.nextInt(l.size())); }

  static ItemStack with(Item i, Object... levels) {
    ItemStack s = new ItemStack(i);
    var e = access.lookupOrThrow(Registries.ENCHANTMENT);
    for (int k = 0; k < levels.length; k += 2)
      s.enchant(e.getOrThrow(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace((String) levels[k]))), (int) levels[k + 1]);
    return s;
  }

  static ItemStack tool() {
    return switch (r.nextInt(12)) {
      case 0 -> ItemStack.EMPTY;
      case 1 -> with(Items.DIAMOND_PICKAXE, "fortune", 1 + r.nextInt(3));
      case 2 -> with(Items.DIAMOND_PICKAXE, "silk_touch", 1);
      case 3 -> with(Items.SHEARS);
      case 4 -> with(Items.NETHERITE_HOE, "fortune", 3);
      case 5 -> with(Items.DIAMOND_SWORD, "looting", 1 + r.nextInt(3));
      case 6 -> with(Items.WOODEN_SHOVEL);
      case 7 -> with(Items.IRON_AXE, "fortune", 7, "efficiency", 2);
      case 8 -> with(Items.BRUSH);
      case 9 -> with(Items.FISHING_ROD, "luck_of_the_sea", 3);
      case 10 -> with(Items.SHEARS, "silk_touch", 1);
      default -> with(Items.STONE_PICKAXE);
    };
  }

  static ItemStack weapon() {
    return switch (r.nextInt(6)) {
      case 0 -> with(Items.DIAMOND_SWORD, "looting", 3);
      case 1 -> with(Items.DIAMOND_SWORD, "looting", 1);
      case 2 -> with(Items.IRON_SWORD, "fire_aspect", 1, "looting", 2);
      case 3 -> with(Items.WOODEN_SWORD, "looting", 20);
      case 4 -> with(Items.BOW, "flame", 1);
      default -> ItemStack.EMPTY;
    };
  }

  /** Makes an entity of this type with random special features, noted in `out`. */
  static Entity entity(EntityType<?> t, StringBuilder out) {
    Entity e;
    if (t == EntityTypes.PLAYER) {
      try { e = FakePlayer.make(world, line -> {}, s -> 0, 1); } catch (Exception x) { throw new RuntimeException(x); }
    } else if (t == EntityTypes.FISHING_BOBBER || t == EntityTypes.VILLAGER) {
      if (t == EntityTypes.VILLAGER) e = blank(net.minecraft.world.entity.npc.villager.Villager.class);
      else e = blank(FishingHook.class);
      Vanilla.set(e, "type", t);
      Vanilla.set(e, "level", world);
    } else {
      e = t.create(world, EntitySpawnReason.LOAD);
    }
    if (e == null) throw new RuntimeException("no " + t);
    out.append(BuiltInRegistries.ENTITY_TYPE.getId(t));
    if (t != EntityTypes.FISHING_BOBBER && r.nextInt(3) == 0) {
      e.setRemainingFireTicks(t == EntityTypes.PLAYER ? 0 : 100);
      if (e.isOnFire()) out.append(",fire=1");
    }
    if (e instanceof net.minecraft.world.entity.animal.sheep.Sheep s) {
      DyeColor c = pick(List.of(DyeColor.values()));
      s.setColor(c);
      s.setSheared(r.nextInt(4) == 0);
      out.append(",part=minecraft:sheep/color:").append(c.getSerializedName()).append(",sheared=").append(s.isSheared() ? 1 : 0);
    }
    if (e instanceof net.minecraft.world.entity.animal.frog.Frog f) {
      var reg = access.lookupOrThrow(Registries.FROG_VARIANT);
      var v = pick(reg.listElements().toList());
      f.setComponent(DataComponents.FROG_VARIANT, v);
      out.append(",part=minecraft:frog/variant:").append(v.key().identifier());
    }
    if (e instanceof net.minecraft.world.entity.animal.cow.MushroomCow m) {
      var v = pick(List.of(net.minecraft.world.entity.animal.cow.MushroomCow.Variant.values()));
      m.setComponent(DataComponents.MOOSHROOM_VARIANT, v);
      out.append(",part=minecraft:mooshroom/variant:").append(v.getSerializedName());
    }
    if (e instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob s) {
      s.setSize(1 + r.nextInt(3), false);
      out.append(",size=").append(s.getSize());
    }
    if (e instanceof Raider p) {
      if (r.nextBoolean()) p.setItemSlot(EquipmentSlot.HEAD, Raid.getOminousBannerInstance(access.lookupOrThrow(Registries.BANNER_PATTERN)));
      p.setPatrolLeader(r.nextInt(4) != 0);
      if (p.isCaptain()) out.append(",captain=1");
    }
    if (e instanceof FishingHook h) {
      boolean open = r.nextBoolean();
      Vanilla.set(h, "openWater", open);
      out.append(",open=").append(open ? 1 : 0);
    }
    return e;
  }

  static void arm(Entity e, StringBuilder out) {
    if (!(e instanceof LivingEntity l)) { out.append(",dead=1"); return; }
    ItemStack a = weapon(), b = r.nextInt(3) == 0 ? weapon() : ItemStack.EMPTY;
    l.setItemSlot(EquipmentSlot.MAINHAND, a);
    l.setItemSlot(EquipmentSlot.OFFHAND, b);
    out.append(",hand=").append(hex(a)).append(",off=").append(hex(b));
  }

  static final List<EntityType<?>> KILLERS = List.of(EntityTypes.PLAYER, EntityTypes.PLAYER, EntityTypes.ZOMBIE, EntityTypes.FROG,
      EntityTypes.FROG, EntityTypes.FROG, EntityTypes.SKELETON, EntityTypes.WOLF, EntityTypes.CREEPER);
  static final List<EntityType<?>> SHOTS = List.of(EntityTypes.ARROW, EntityTypes.FIREBALL, EntityTypes.TRIDENT);

  static LootParams situation(ContextKeySet set, String table, StringBuilder o) {
    LootParams.Builder b = new LootParams.Builder(world);
    float luck = new float[] {0, 0, 0, 1, 2.5f, -1, -3}[r.nextInt(7)];
    b.withLuck(luck);
    o.append("luck=").append(luck);
    var biomes = access.lookupOrThrow(Registries.BIOME);
    world.biome = r.nextInt(3) != 0 ? biomes.asHolderIdMap().byId(r.nextInt(biomes.size()))
        : biomes.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(
            pick(List.of("bamboo_jungle", "cherry_grove", "birch_forest", "dappled_forest", "jungle", "sparse_jungle", "desert")))));
    o.append(";biome=").append(biomes.asHolderIdMap().getId(world.biome));
    world.up = world.down = world.block = Blocks.AIR.defaultBlockState();
    world.maps.clear();
    world.scales.clear();
    if (set.allowed().contains(LootContextParams.ORIGIN)) {
      b.withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(AT));
      o.append(";at=1");
    }
    if (set.allowed().contains(LootContextParams.TOOL) && (set.required().contains(LootContextParams.TOOL) || r.nextInt(3) != 0)) {
      ItemStack t = tool();
      b.withParameter(LootContextParams.TOOL, t);
      o.append(";tool=").append(hex(t));
    }
    if (set.allowed().contains(LootContextParams.BLOCK_STATE)) {
      List<Block> owners = OWNERS.getOrDefault(table, List.of(Blocks.STONE, Blocks.PUMPKIN, Blocks.SWEET_BERRY_BUSH));
      Block k = pick(owners);
      BlockState s = pick(k.getStateDefinition().getPossibleStates());
      world.block = s;
      if (r.nextInt(3) != 0) world.up = pick(k.getStateDefinition().getPossibleStates());
      if (r.nextInt(3) != 0) world.down = pick(k.getStateDefinition().getPossibleStates());
      o.append(";state=").append(Block.getId(s)).append(";up=").append(Block.getId(world.up)).append(";down=").append(Block.getId(world.down));
      b.withParameter(LootContextParams.BLOCK_STATE, s);
      if (set.allowed().contains(LootContextParams.BLOCK_ENTITY) && k instanceof EntityBlock eb) {
        BlockEntity e = eb.newBlockEntity(AT, s);
        if (e != null) {
          ItemStack from = new ItemStack(k.asItem());
          if (from.isEmpty()) from = new ItemStack(Items.STONE);
          if (r.nextBoolean()) from.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Named " + r.nextInt(50)));
          if (r.nextBoolean()) from.set(DataComponents.ITEM_NAME, net.minecraft.network.chat.Component.literal("Item"));
          if (r.nextBoolean()) from.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIRT, 5), ItemStack.EMPTY, tool())));
          if (r.nextBoolean()) from.set(DataComponents.RARITY, Rarity.EPIC);
          if (r.nextBoolean()) from.set(DataComponents.CONTAINER_LOOT, new SeededContainerLoot(ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace("chests/igloo_chest")), r.nextInt(3)));
          if (r.nextBoolean()) from.set(DataComponents.NOTE_BLOCK_SOUND, Identifier.withDefaultNamespace("entity.pig.ambient"));
          if (r.nextBoolean()) from.set(DataComponents.POT_DECORATIONS, new PotDecorations(Optional.empty(), Optional.of(new ItemStackTemplate(Items.ANGLER_POTTERY_SHERD)), Optional.empty(), Optional.of(new ItemStackTemplate(Items.SKULL_POTTERY_SHERD))));
          if (r.nextBoolean()) from.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers.Builder().add(
              pick(access.lookupOrThrow(Registries.BANNER_PATTERN).listElements().toList()), DyeColor.RED).build());
          e.applyComponentsFromItemStack(from);
          ItemStack carrier = new ItemStack(Items.STONE);
          carrier.applyComponents(e.collectComponents());
          b.withParameter(LootContextParams.BLOCK_ENTITY, e);
          o.append(";parts=").append(hex(carrier));
        }
      }
    }
    if (set.allowed().contains(LootContextParams.EXPLOSION_RADIUS) && r.nextInt(3) == 0) {
      float x = new float[] {1, 2, 3, 4, 6.5f}[r.nextInt(5)];
      b.withParameter(LootContextParams.EXPLOSION_RADIUS, x);
      o.append(";boom=").append(x);
    }
    boolean needsThis = set.required().contains(LootContextParams.THIS_ENTITY);
    if (needsThis || set.allowed().contains(LootContextParams.THIS_ENTITY) && r.nextBoolean()) {
      EntityType<?> t = VICTIMS.getOrDefault(table, table.contains("fishing") ? EntityTypes.FISHING_BOBBER
          : table.contains("shearing/sheep") ? EntityTypes.SHEEP : table.contains("mooshroom") ? EntityTypes.MOOSHROOM : EntityTypes.PLAYER);
      o.append(";this=");
      b.withParameter(LootContextParams.THIS_ENTITY, entity(t, o));
    }
    if (set.allowed().contains(LootContextParams.TARGET_ENTITY)) {
      o.append(";target=");
      b.withParameter(LootContextParams.TARGET_ENTITY, entity(EntityTypes.ARMADILLO, o));
    }
    if (set.allowed().contains(LootContextParams.INTERACTING_ENTITY) && r.nextBoolean()) {
      o.append(";user=");
      b.withParameter(LootContextParams.INTERACTING_ENTITY, entity(EntityTypes.PLAYER, o));
    }
    if (set.allowed().contains(LootContextParams.DAMAGE_SOURCE)) {
      Entity by = null, shot = null;
      if (r.nextInt(4) != 0) {
        o.append(";by=");
        by = entity(pick(KILLERS), o);
        arm(by, o);
        shot = by;
        if (r.nextInt(4) == 0) {
          o.append(";shot=");
          shot = entity(pick(SHOTS), o);
          arm(shot, o);
        } else o.append(";melee=1");
      }
      var types = access.lookupOrThrow(Registries.DAMAGE_TYPE);
      Holder<DamageType> kind = r.nextInt(3) == 0 ? types.asHolderIdMap().byId(r.nextInt(types.size()))
          : types.getOrThrow(pick(List.of(DamageTypes.PLAYER_ATTACK, DamageTypes.FIREBALL, DamageTypes.LIGHTNING_BOLT, DamageTypes.ARROW)));
      DamageSource d = new DamageSource(kind, shot, by);
      o.append(";damage=").append(types.asHolderIdMap().getId(kind)).append(";direct=").append(d.isDirect() ? 1 : 0);
      b.withParameter(LootContextParams.DAMAGE_SOURCE, d);
      b.withOptionalParameter(LootContextParams.ATTACKING_ENTITY, by);
      b.withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, shot);
      if (r.nextBoolean()) {
        o.append(";player=");
        b.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, (net.minecraft.world.entity.player.Player) entity(EntityTypes.PLAYER, o));
      }
    }
    if (table.contains("decorated_pot")) {
      List<ItemStack> l = List.of(new ItemStack(Items.BRICK), new ItemStack(Items.ANGLER_POTTERY_SHERD), new ItemStack(Items.BRICK), new ItemStack(Items.BURN_POTTERY_SHERD));
      b.withDynamicDrop(DecoratedPotBlock.SHERDS_DYNAMIC_DROP_ID, c -> l.forEach(s -> c.accept(s.copy())));
      o.append(";sherds=").append(join(l));
    }
    return b.create(set);
  }

  static String join(List<ItemStack> l) {
    StringBuilder b = new StringBuilder();
    for (ItemStack s : l) { if (b.length() > 0) b.append('|'); b.append(hex(s)); }
    return b.toString();
  }

  static final Map<String, List<Block>> OWNERS = new HashMap<>();
  static final Map<String, EntityType<?>> VICTIMS = new HashMap<>();

  public static void main(String[] args) throws Exception {
    load();
    int rolls = args.length > 1 ? Integer.parseInt(args[1]) : 16;
    world = World.make();
    for (Block b : BuiltInRegistries.BLOCK) b.getLootTable().ifPresent(k -> OWNERS.computeIfAbsent(k.identifier().getPath(), x -> new ArrayList<>()).add(b));
    for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) t.getDefaultLootTable().ifPresent(k -> VICTIMS.put(k.identifier().getPath(), t));
    var tables = reloadable.lookup().lookupOrThrow(Registries.LOOT_TABLE).listElements()
        .sorted(Comparator.comparing(h -> h.key().identifier().toString())).toList();
    Set<String> errors = new TreeSet<>();
    int n = 0;
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "loot.tsv")))) {
      for (var h : tables) {
        String name = h.key().identifier().getPath();
        for (int i = 0; i < rolls; i++) {
          long seed = r.nextLong();
          StringBuilder o = new StringBuilder();
          try {
            LootParams p = situation(h.value().getParamSet(), name, o);
            RandomSource rand = RandomSource.create(seed);
            LootContext c = new LootContext.Builder(p).withOptionalRandomSource(rand).create(Optional.empty());
            List<ItemStack> got = new ArrayList<>();
            h.value().getRandomItems(c, got::add);
            StringBuilder maps = new StringBuilder();
            for (int s : world.scales) maps.append(s);
            out.println(name + "\t" + seed + "\t" + o + "\t" + join(got) + "\t" + maps + "\t" + rand.nextInt());
            n++;
          } catch (Throwable x) {
            StackTraceElement at = x.getStackTrace().length > 0 ? x.getStackTrace()[0] : null;
            if (errors.add(x.getClass().getSimpleName() + " " + x.getMessage() + " " + at)) System.err.println(name + " " + o + " " + x + " " + Arrays.toString(Arrays.copyOf(x.getStackTrace(), 5)));
          }
        }
        if (h.value().getParamSet() == LootContextParamSets.CHEST) {
          for (int i = 0; i < rolls; i++) {
            long seed = i == 0 ? 1 : r.nextLong();
            StringBuilder o = new StringBuilder();
            LootParams p = situation(LootContextParamSets.CHEST, name, o);
            SimpleContainer box = new SimpleContainer(i % 3 == 0 ? 9 : 27);
            int taken = i % 4 == 0 ? r.nextInt(box.getContainerSize() + 1) : 0;
            for (int k = 0; k < taken; k++) box.setItem(r.nextInt(box.getContainerSize()), new ItemStack(Items.STICK, 1));
            List<ItemStack> before = new ArrayList<>(), after = new ArrayList<>();
            for (int k = 0; k < box.getContainerSize(); k++) before.add(box.getItem(k).copy());
            h.value().fill(box, p, seed);
            for (int k = 0; k < box.getContainerSize(); k++) after.add(box.getItem(k));
            out.println("fill:" + name + "\t" + seed + "\t" + o + "\t" + join(before) + "\t" + join(after));
            n++;
          }
        }
      }
      for (long seed : new long[] {0, 1, -7, 123456789012345L})
        for (String s : List.of("minecraft:blocks/stone", "minecraft:entities/zombie", "minecraft:chests/simple_dungeon", "a:b")) {
          RandomSource x = new RandomSequence(seed, Identifier.parse(s)).random();
          out.println("order\t" + seed + "\t" + s + "\t" + x.nextInt() + "," + x.nextInt(10) + "," + x.nextFloat() + "," + x.nextInt());
          n++;
        }
    }
    System.err.println(tables.size() + " tables, " + n + " lines, " + errors.size() + " kinds of errors");
  }
}
