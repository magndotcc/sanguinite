// Tests random vanilla 26.4.1 predicates and conditions that ask about places, entities and damage.
//
// Compile Rules.java first; run like it: Scenes OUT_DIR. Writes rules_scenes.tsv, in the format Rules.java
// explains. A subject's line has `key=value` pairs; other subjects are named by their number.
import java.io.PrintWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.stream.*;
import net.minecraft.advancements.*;
import net.minecraft.advancements.predicates.*;
import net.minecraft.advancements.predicates.entity.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.stats.*;
import net.minecraft.util.*;
import net.minecraft.util.context.*;
import net.minecraft.world.attribute.*;
import net.minecraft.world.clock.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.raid.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.material.*;
import net.minecraft.world.level.storage.CommandStorage;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.providers.number.floats.*;
import net.minecraft.world.level.storage.loot.providers.number.ints.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

public class Scenes extends Rules {
  static class Spot {
    BlockPos pos;
    boolean loaded, sky;
    BlockState state;
    Holder<Biome> biome;
    int light;
    Set<String> structures = new TreeSet<>();
    ResourceKey<Level> dimension;
    BlockEntity entity;
  }

  static final Map<BlockPos, Spot> AT_POS = new HashMap<>();
  static final List<Spot> SPOTS = new ArrayList<>();
  static final List<Entity> BODIES = new ArrayList<>();

  static class Place extends World {
    Board board;
    EnvironmentAttributeSystem attributes;
    ServerClockManager clocks;
    boolean rain, thunder;

    static Place of(World from) {
      Place w = blank(Place.class);
      for (Class<?> c = World.class; c != Object.class; c = c.getSuperclass())
        for (Field x : c.getDeclaredFields())
          if (!Modifier.isStatic(x.getModifiers()) && !x.getType().isPrimitive()) {
            Object v = Vanilla.get(from, x.getName());
            if (v != null) Vanilla.set(w, x.getName(), v);
          }
      return w;
    }

    @Override public BlockState getBlockState(BlockPos p) {
      Spot s = AT_POS.get(p);
      return s == null ? Blocks.AIR.defaultBlockState() : s.state;
    }
    @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
    @Override public boolean isLoaded(BlockPos p) { Spot s = AT_POS.get(p); return s == null || s.loaded; }
    @Override public Holder<Biome> getBiome(BlockPos p) {
      Spot s = AT_POS.get(p);
      return s == null ? access.lookupOrThrow(Registries.BIOME).asHolderIdMap().byId(0) : s.biome;
    }
    @Override public int getMaxLocalRawBrightness(BlockPos p) { Spot s = AT_POS.get(p); return s == null ? 0 : s.light; }
    @Override public boolean canSeeSky(BlockPos p) { Spot s = AT_POS.get(p); return s == null || s.sky; }
    @Override public BlockEntity getBlockEntity(BlockPos p) { Spot s = AT_POS.get(p); return s == null ? null : s.entity; }
    @Override public StructureManager structureManager() {
      return new StructureManager(null, null, null) {
        @Override public StructureStart getStructureWithPieceAt(BlockPos p, HolderSet<Structure> set) {
          Spot s = AT_POS.get(p);
          return s != null && set.stream().anyMatch(h -> s.structures.contains(h.unwrapKey().get().identifier().toString())) ? blank(StructureStart.class) : null;
        }
      };
    }
    @Override public ServerScoreboard getScoreboard() { return board; }
    @Override public EnvironmentAttributeSystem environmentAttributes() { return attributes; }
    @Override public ServerClockManager clockManager() { return clocks; }
    // Whoever a player looks at stands straight ahead of their eyes, whatever its own place is.
    @Override public List<Entity> getEntities(Entity except, AABB box, Predicate<? super Entity> p) {
      if (!(except instanceof Someone s) || s.looks == null) return List.of();
      Vec3 a = s.getEyePosition().add(s.getViewVector(1).scale(5));
      s.looks.setBoundingBox(new AABB(a, a).inflate(1));
      return List.of(s.looks);
    }
    @Override public Raids getRaids() { return new Raids(); }
    @Override public boolean isRaining() { return rain; }
    @Override public boolean isThundering() { return thunder; }
  }

  static class Board extends ServerScoreboard {
    Board() { super(Vanilla.server); }
    @Override protected void onScoreChanged(ScoreHolder o, Objective j, Score s) {}
    @Override public void onObjectiveAdded(Objective o) {}
    @Override public void onTeamAdded(PlayerTeam t) {}
    @Override public void onTeamChanged(PlayerTeam t) {}
    @Override public boolean addPlayerToTeam(String name, PlayerTeam t) {
      t.getPlayers().add(name);
      TEAMS.put(name, t);
      return true;
    }
    @Override public PlayerTeam getPlayersTeam(String name) { return TEAMS.get(name); }
  }

  static final Map<String, PlayerTeam> TEAMS = new HashMap<>();

  static class Someone extends FakePlayer {
    Entity looks;
    Map<AdvancementHolder, AdvancementProgress> done;

    static Someone make() throws Exception {
      FakePlayer from = FakePlayer.make(place, line -> {}, s -> 0, 1);
      Someone p = blank(Someone.class);
      for (Class<?> c = FakePlayer.class; c != Object.class; c = c.getSuperclass())
        for (Field x : c.getDeclaredFields())
          if (!Modifier.isStatic(x.getModifiers()) && !x.getType().isPrimitive()) {
            Object v = Vanilla.get(from, x.getName());
            if (v != null) Vanilla.set(p, x.getName(), v);
          }
      p.mode = GameType.byId(n(4));
      SynchedEntityData.Builder b = new SynchedEntityData.Builder(p);
      define(b, "DATA_SHARED_FLAGS_ID", (byte) 0);
      define(b, "DATA_AIR_SUPPLY_ID", 300);
      define(b, "DATA_CUSTOM_NAME_VISIBLE", false);
      define(b, "DATA_CUSTOM_NAME", Optional.empty());
      define(b, "DATA_SILENT", false);
      define(b, "DATA_NO_GRAVITY", false);
      define(b, "DATA_POSE", Pose.STANDING);
      define(b, "DATA_TICKS_FROZEN", 0);
      Method m = null;
      for (Class<?> c = ServerPlayer.class; m == null; c = c.getSuperclass())
        for (Method x : c.getDeclaredMethods()) if (x.getName().equals("defineSynchedData")) m = x;
      m.setAccessible(true);
      m.invoke(p, b);
      Vanilla.set(p, "entityData", b.build());
      Vanilla.set(p, "activeEffects", new HashMap<>());
      Vanilla.set(p, "attributes", new net.minecraft.world.entity.ai.attributes.AttributeMap(net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier(EntityTypes.PLAYER)));
      Vanilla.set(p, "tags", new HashSet<>());
      Vanilla.set(p, "passengers", com.google.common.collect.ImmutableList.of());
      Vanilla.set(p, "deltaMovement", Vec3.ZERO);
      Vanilla.set(p, "lastKnownClientMovement", Vec3.ZERO);
      Vanilla.set(p, "dimensions", EntityDimensions.scalable(0.6F, 1.8F));
      Vanilla.set(p, "bb", new AABB(0, 0, 0, 1, 1, 1));
      Vanilla.set(p, "mainSupportingBlockPos", Optional.empty());
      Vanilla.set(p, "enderChestInventory", new PlayerEnderChestContainer());
      Vanilla.set(p, "foodData", new net.minecraft.world.food.FoodData());
      ServerStatsCounter stats = blank(ServerStatsCounter.class);
      Vanilla.set(stats, "stats", new it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap<>());
      Vanilla.set(stats, "dirty", new HashSet<>());
      Vanilla.set(p, "stats", stats);
      p.done = new HashMap<>();
      Progress a = blank(Progress.class);
      a.of = p;
      p.advancements = a;
      return p;
    }

    @SuppressWarnings("unchecked")
    static <T> void define(SynchedEntityData.Builder b, String name, T value) throws Exception {
      Field f = Entity.class.getDeclaredField(name);
      f.setAccessible(true);
      b.define((EntityDataAccessor<T>) f.get(null), value);
    }

    @Override public boolean hasLineOfSight(Entity e) { return true; }
    // A player made without a constructor cannot be saved; this is what a test sees of it, and vanilla adds the held item.
    @Override public void saveWithoutId(net.minecraft.world.level.storage.ValueOutput o) {
      o.putInt("XpLevel", experienceLevel);
      o.putInt("foodLevel", getFoodData().getFoodLevel());
    }
  }

  static class Progress extends FakeAdvancements {
    Someone of;
    @Override public AdvancementProgress getOrStartProgress(AdvancementHolder a) { return of.done.computeIfAbsent(a, k -> { var p = new AdvancementProgress(); p.update(k.value().requirements()); return p; }); }
  }

  static Place place;
  static int crashes;

  // ---------------------------------------------------------------- subjects

  static final String[] STRUCTURES = {"minecraft:fortress", "minecraft:monument", "minecraft:village_plains", "minecraft:village_desert", "minecraft:mansion"};
  static final String[] BIOMES = {"minecraft:plains", "minecraft:desert", "minecraft:jungle", "minecraft:snowy_slopes", "minecraft:nether_wastes"};
  static final String[] WORLDS = {"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"};
  static final String[] BLOCKS = {"minecraft:stone", "minecraft:chest", "minecraft:furnace", "minecraft:water", "minecraft:oak_stairs", "minecraft:beehive",
      "minecraft:campfire", "minecraft:white_banner", "minecraft:lectern", "minecraft:lava", "minecraft:soul_sand", "minecraft:oak_fence", "minecraft:shulker_box"};

  static String key(BlockPos p) { return p.getX() + "," + p.getY() + "," + p.getZ(); }

  static void spot(int i) {
    Spot s = new Spot();
    s.pos = new BlockPos(i % 20 * 20 - 100, 60 + n(20), i / 20 * 20 - 100);
    s.loaded = !yes(12);
    s.sky = yes(2);
    s.light = n(16);
    s.dimension = i % 3 == 0 ? ResourceKey.create(Registries.DIMENSION, Identifier.parse(any(WORLDS))) : Level.OVERWORLD;
    Block b = BuiltInRegistries.BLOCK.getValue(Identifier.parse(any(BLOCKS)));
    s.state = pick(b.getStateDefinition().getPossibleStates());
    s.biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(any(BIOMES))));
    for (String x : STRUCTURES) if (yes(4)) s.structures.add(x);
    if (b instanceof EntityBlock eb) {
      s.entity = eb.newBlockEntity(s.pos, s.state);
      if (s.entity != null && !yes(4)) s.entity.applyComponentsFromItemStack(read(ItemStack.CODEC, "{id:\"minecraft:stone\",components:{"
          + any("\"minecraft:custom_name\":\"one\"", "\"minecraft:custom_name\":\"two\",\"minecraft:custom_data\":{a:1}", "\"minecraft:custom_data\":{a:1,s:\"x\"}", "\"minecraft:rarity\":\"epic\"",
              "\"minecraft:container\":[{slot:0,item:{id:\"minecraft:stone\",count:3}}]", "\"minecraft:banner_patterns\":[{pattern:\"minecraft:creeper\",color:\"red\"}]") + "}}"));
    }
    if (yes(4)) {
      Spot under = new Spot();
      under.pos = s.pos.below(1 + n(6));
      under.state = Blocks.CAMPFIRE.defaultBlockState();
      under.loaded = true;
      under.sky = false;
      under.biome = s.biome;
      under.dimension = s.dimension;
      add(under);
    }
    add(s);
  }

  static void add(Spot s) { AT_POS.put(s.pos, s); SPOTS.add(s); }

  static String carrier(DataComponentGetter from, Iterable<DataComponentType<?>> types) {
    ItemStack x = new ItemStack(Items.STONE);
    for (DataComponentType<?> t : types) carry(x, t, from);
    return hex(x);
  }

  static <T> void carry(ItemStack x, DataComponentType<T> t, DataComponentGetter from) {
    T v = from.get(t);
    if (v != null && !t.isTransient()) x.set(t, v); else x.remove(t);
  }

  static void writeSpots() {
    for (Spot s : SPOTS) {
      String line = "S\tat=" + key(s.pos) + "\tloaded=" + (s.loaded ? 1 : 0) + "\tstate=" + Block.getId(s.state) + "\tsky=" + (s.sky ? 1 : 0) + "\tlight=" + s.light
          + "\tbiome=" + access.lookupOrThrow(Registries.BIOME).asHolderIdMap().getId(s.biome) + "\tsmoke=" + (CampfireBlock.isSmokeyPos(place, s.pos) ? 1 : 0)
          + "\tdim=" + s.dimension.identifier() + "\tin=" + String.join(",", s.structures);
      if (s.entity != null) {
        DataComponentMap m = s.entity.collectComponents();
        line += "\tdata=" + s.entity.saveWithFullMetadata(access) + "\tparts=" + carrier(m, BuiltInRegistries.DATA_COMPONENT_TYPE);
      }
      out.println(line);
    }
    // Smoke just above and below a spot, for conditions with an offset.
    for (Spot s : SPOTS)
      for (BlockPos p : new BlockPos[] {s.pos.above(), s.pos.below()})
        if (!AT_POS.containsKey(p) && CampfireBlock.isSmokeyPos(place, p)) out.println("Q\t" + key(p));
  }

  static final String[] KINDS = {"zombie", "sheep", "slime", "magma_cube", "pillager", "vindicator", "ravager", "cow", "frog", "cat", "wolf", "armor_stand", "arrow",
      "fishing_bobber", "lightning_bolt", "oak_boat", "horse", "donkey", "chest_minecart", "item", "experience_orb", "axolotl", "creeper", "trident", "mooshroom", "llama"};
  static final String[] TAGS = {"red", "blue", "green"};
  static final String[] CRITERIA = {"minecraft:story/mine_stone", "minecraft:adventure/adventuring_time", "minecraft:nether/all_effects", "minecraft:story/root"};
  static final String[] KNOWN = {"minecraft:stick", "minecraft:chest", "minecraft:torch"};
  static final String[][] STATS = {{"mined", "minecraft:stone"}, {"custom", "minecraft:jump"}, {"killed", "minecraft:zombie"}, {"used", "minecraft:stick"}, {"custom", "minecraft:play_time"}};

  static Stat<?> stat(String[] s) { return stat(BuiltInRegistries.STAT_TYPE.getValue(Identifier.withDefaultNamespace(s[0])), s[1]); }
  static <T> Stat<T> stat(StatType<T> t, String of) { return t.get(t.getRegistry().getValue(Identifier.parse(of))); }

  static Entity body(int i) throws Exception {
    String kind = i % 4 == 0 ? "player" : any(KINDS);
    Entity e;
    if (kind.equals("player")) e = Someone.make();
    else {
      EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(kind));
      if (kind.equals("fishing_bobber")) {
        e = blank(FishingHook.class);
        for (Field f : Entity.class.getDeclaredFields())
          if (!Modifier.isStatic(f.getModifiers()) && !f.getType().isPrimitive()) Vanilla.set(e, f.getName(), Vanilla.get(EntityTypes.ARROW.create(place, EntitySpawnReason.LOAD), f.getName()));
        Vanilla.set(e, "type", t);
        UNSAFE.putBoolean(e, UNSAFE.objectFieldOffset(FishingHook.class.getDeclaredField("openWater")), yes(2));
      } else e = t.create(place, EntitySpawnReason.LOAD);
    }
    e.setId(i + 1);
    Vanilla.set(e, "uuid", new UUID(7, i));
    if (e instanceof Someone p) Vanilla.set(p, "gameProfile", new com.mojang.authlib.GameProfile(new UUID(7, i), "p" + i));
    Spot s = pick(SPOTS);
    Vec3 at = new Vec3(s.pos.getX() + n(4) / 4.0, s.pos.getY() + (yes(3) ? 1 : yes(4) ? 1.3 : 0), s.pos.getZ() + r.nextDouble());
    Vanilla.set(e, "position", at);
    Vanilla.set(e, "blockPosition", BlockPos.containing(at));
    e.setOnGround(yes(2));
    Vec3 v = new Vec3((n(9) - 4) / 20.0, r.nextGaussian() / 4, yes(3) ? 0 : (n(9) - 4) / 40.0);
    e.setDeltaMovement(v);
    if (e instanceof ServerPlayer p) p.setKnownMovement(v);
    e.fallDistance = yes(2) ? 0 : n(12) / 2.0;
    e.tickCount = n(200);
    if (yes(3)) e.setRemainingFireTicks(100);
    if (yes(4)) e.setSprinting(true);
    if (yes(4)) e.setSwimming(true);
    if (yes(4)) e.setPose(Pose.CROUCHING);
    if (yes(4) && !(e instanceof Player)) wet(e);
    for (String x : TAGS) if (yes(3)) e.addTag(x);
    if (e instanceof LivingEntity l) {
      for (EquipmentSlot q : EquipmentSlot.values()) if (yes(4)) l.setItemSlot(q, read(ItemStack.CODEC, stack(0)));
      for (int k = n(3); k > 0; k--) {
        MobEffectInstance x = read(MobEffectInstance.CODEC, effects().get());
        l.getActiveEffectsMap().put(x.getEffect(), x);
      }
      if (yes(5)) glide(l);
    }
    if (e instanceof AgeableMob a) a.setBaby(yes(3));
    if (e instanceof net.minecraft.world.entity.monster.zombie.Zombie a) a.setBaby(yes(3));
    if (e instanceof AbstractCubeMob c) c.setSize(1 + n(4), false);
    if (e instanceof net.minecraft.world.entity.animal.sheep.Sheep c) c.setSheared(yes(2));
    for (String c : new String[] {"frog/variant", "cat/variant", "wolf/variant", "axolotl/variant", "sheep/color"})
      if (yes(2)) apply(e, BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.withDefaultNamespace(c)), value(c, 0));
    if (yes(3)) apply(e, DataComponents.CUSTOM_NAME, TEXT.get());
    if (yes(3)) apply(e, DataComponents.CUSTOM_DATA, NBT.get());
    if (e instanceof Raider p) {
      if (yes(2)) p.setItemSlot(EquipmentSlot.HEAD, Raid.getOminousBannerInstance(access.lookupOrThrow(Registries.BANNER_PATTERN)));
      p.setPatrolLeader(yes(2));
      if (yes(3)) p.setCurrentRaid(blank(Raid.class));
    }
    if (e instanceof LightningBolt b) {
      setInt(b, "blocksSetOnFire", n(4));
      @SuppressWarnings("unchecked") Set<Entity> hit = (Set<Entity>) get(b, "hitEntities");
      for (int k = n(3); k > 0 && !BODIES.isEmpty(); k--) hit.add(pick(BODIES));
    }
    if (e instanceof Mob m && yes(2) && !BODIES.isEmpty() && pick(BODIES) instanceof LivingEntity l) Vanilla.set(m, "target", l);
    if (e instanceof net.minecraft.world.Container c) for (int k = 0; k < c.getContainerSize(); k++) if (yes(6)) c.setItem(k, read(ItemStack.CODEC, stack(0)));
    if (e instanceof Someone p) {
      for (int k = 0; k < 36; k++) if (yes(8)) p.getInventory().setItem(k, read(ItemStack.CODEC, stack(0)));
      if (yes(3)) p.getEnderChestInventory().setItem(n(27), read(ItemStack.CODEC, stack(0)));
      p.getAbilities().flying = yes(3);
      p.experienceLevel = n(6);
      p.getFoodData().setFoodLevel(n(21));
      p.getFoodData().setSaturation(n(10) / 2f);
      for (String[] x : STATS) if (yes(2)) p.getStats().setValue(p, stat(x), n(6));
      for (String x : KNOWN) if (yes(2)) p.getRecipeBook().add(ResourceKey.create(Registries.RECIPE, Identifier.parse(x)));
      for (String x : CRITERIA) {
        AdvancementHolder a = server.getAdvancements().get(Identifier.parse(x));
        AdvancementProgress g = p.getAdvancements().getOrStartProgress(a);
        int all = n(3);
        for (String c : a.value().criteria().keySet()) if (all == 0 || all == 1 && yes(2)) g.grantProgress(c);
      }
      p.setLastClientInput(new Input(yes(2), yes(2), yes(2), yes(2), yes(2), yes(2), yes(2)));
      if (yes(2) && !BODIES.isEmpty()) p.looks = pick(BODIES);
    }
    // What it rides is any earlier entity, whoever may ride whom.
    if (yes(4) && !BODIES.isEmpty() && !(e instanceof Player)) {
      Entity v2 = pick(BODIES);
      Vanilla.set(e, "vehicle", v2);
      Vanilla.set(v2, "passengers", com.google.common.collect.ImmutableList.<Entity>builder().addAll(v2.getPassengers()).add(e).build());
    }
    if (yes(3)) {
      String name = e.getScoreboardName();
      place.board.addPlayerToTeam(name, place.board.getPlayerTeam(any("team1", "team2")));
    }
    for (Objective o : place.board.getObjectives()) if (yes(2)) place.board.getOrCreatePlayerScore(e, o).set(n(9) - 3);
    return e;
  }

  static void wet(Entity e) throws Exception {
    Object f = get(e, "fluidInteraction");
    Method m = f.getClass().getDeclaredMethod("getOrCreateTrackerFor", Holder.class);
    m.setAccessible(true);
    Object t = m.invoke(f, BuiltInRegistries.FLUID.wrapAsHolder(Fluids.WATER));
    UNSAFE.putDouble(t, UNSAFE.objectFieldOffset(t.getClass().getDeclaredField("height")), 0.5);
  }

  static void glide(Entity e) throws Exception {
    Method m = Entity.class.getDeclaredMethod("setSharedFlag", int.class, boolean.class);
    m.setAccessible(true);
    m.invoke(e, 7, true);
  }

  static <T> void apply(Entity e, DataComponentType<T> t, String text) { e.setComponent(t, read(t.codec(), text)); }

  static final int[] SLOT_IDS = IntStream.concat(IntStream.range(0, 54), IntStream.concat(IntStream.range(98, 107),
      IntStream.concat(IntStream.range(200, 227), IntStream.concat(IntStream.range(300, 308), IntStream.range(499, 515))))).toArray();

  static String number(Entity e) { return e == null ? "-1" : "" + BODIES.indexOf(e); }
  static String numbers(Collection<Entity> l) { return l.stream().map(Scenes::number).collect(Collectors.joining(",")); }
  static int one(boolean b) { return b ? 1 : 0; }
  static String short_(ItemStack s) { return s.isEmpty() ? "" : hex(s); }

  static void writeBody(Entity e) {
    StringBuilder o = new StringBuilder("E\tkind=" + BuiltInRegistries.ENTITY_TYPE.getId(e.getType()));
    Vec3 v = e.getKnownMovement();
    boolean living = e instanceof LivingEntity;
    LivingEntity l = living ? (LivingEntity) e : null;
    o.append("\tat=" + e.getX() + "," + e.getY() + "," + e.getZ() + "\tmove=" + v.x + "," + v.y + "," + v.z + "\tfall=" + e.fallDistance + "\tticks=" + e.tickCount);
    o.append("\tflags=" + one(e.isOnFire()) + one(e.isCrouching()) + one(e.isSprinting()) + one(e.isSwimming()) + one(living && l.isBaby()) + one(e.onGround())
        + one(living && (l.isFallFlying() || e instanceof Player p && p.getAbilities().flying)) + one(living && l.isFallFlying()) + one(e.isInWater()) + one(living));
    o.append("\ton=" + key(e.getOnPos()) + "\tslide=" + key(e.getBlockPosBelowThatAffectsMyMovement()));
    o.append("\ttags=" + String.join(",", e.entityTags()));
    if (e.getTeam() != null) o.append("\tteam=" + e.getTeam().getName());
    o.append("\tscores=" + place.board.getObjectives().stream().filter(x -> place.board.getPlayerScoreInfo(e, x) != null)
        .map(x -> x.getName() + ":" + place.board.getPlayerScoreInfo(e, x).value()).collect(Collectors.joining(",")));
    if (living) {
      o.append("\tgear=" + Stream.of(EquipmentSlot.MAINHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.OFFHAND, EquipmentSlot.BODY, EquipmentSlot.SADDLE)
          .map(x -> short_(l.getItemBySlot(x))).collect(Collectors.joining("|")));
      o.append("\teffects=" + l.getActiveEffectsMap().values().stream().map(Rules::effect).collect(Collectors.joining(";")));
    }
    StringJoiner slots = new StringJoiner("|");
    for (int i : SLOT_IDS) { SlotAccess a = e.getSlot(i); if (a != null) slots.add(i + ":" + short_(a.get())); }
    o.append("\tslots=" + slots + "\tdata=" + NbtPredicate.getEntityTagToCompare(e) + "\tparts=" + carrier(e, BuiltInRegistries.DATA_COMPONENT_TYPE));
    o.append("\tvehicle=" + number(e.getVehicle()) + "\triders=" + numbers(new ArrayList<>(e.getPassengers())) + "\ttarget=" + number(e instanceof Mob m ? m.getTarget() : null));
    if (e instanceof AbstractCubeMob c) o.append("\tsize=" + c.getSize());
    if (e instanceof Raider c) o.append("\traider=" + one(c.hasRaid()) + one(c.isCaptain()));
    if (e instanceof net.minecraft.world.entity.animal.sheep.Sheep c) o.append("\tsheared=" + one(c.isSheared()));
    if (e instanceof FishingHook c) o.append("\topen=" + one(c.isOpenWaterFishing()));
    if (e instanceof LightningBolt c) o.append("\tfires=" + c.getBlocksSetOnFire() + "\thits=" + numbers(c.getHitEntities().toList()));
    if (e instanceof Someone p) {
      Input k = p.getLastClientInput();
      o.append("\tmode=" + p.gameMode().getId() + "\tlevel=" + p.experienceLevel + "\tfood=" + p.getFoodData().getFoodLevel() + "\tfull=" + p.getFoodData().getSaturationLevel());
      o.append("\tkeys=" + one(k.forward()) + one(k.backward()) + one(k.left()) + one(k.right()) + one(k.jump()) + one(k.shift()) + one(k.sprint()));
      o.append("\tstats=" + Arrays.stream(STATS).map(x -> "minecraft:" + x[0] + "/" + x[1] + "/" + p.getStats().getValue(stat(x))).collect(Collectors.joining(",")));
      o.append("\tknown=" + Arrays.stream(KNOWN).filter(x -> p.getRecipeBook().contains(ResourceKey.create(Registries.RECIPE, Identifier.parse(x)))).collect(Collectors.joining(",")));
      o.append("\tdone=" + Arrays.stream(CRITERIA).map(x -> {
        AdvancementHolder a = server.getAdvancements().get(Identifier.parse(x));
        AdvancementProgress g = p.getAdvancements().getOrStartProgress(a);
        return x + ">" + one(g.isDone()) + a.value().criteria().keySet().stream().sorted().map(c -> ">" + c + ">" + one(g.getCriterion(c).isDone())).collect(Collectors.joining());
      }).collect(Collectors.joining(",")));
      o.append("\tlooks=" + number(p.looks));
    }
    out.println(o);
  }

  // ---------------------------------------------------------------- tests

  static String stateTest(Spot s) {
    var props = List.copyOf(s.state.getProperties());
    if (props.isEmpty()) return "{}";
    var p = props.get(n(props.size()));
    String v = q(valueName(p, n(p.getPossibleValues().size())));
    return "{" + q(p.getName()) + ":" + (yes(2) ? v : yes(2) ? "{min:" + v + "}" : "{max:" + v + "}") + "}";
  }

  /** One member of a compound, or one inside it. */
  static String partOf(CompoundTag t) {
    List<String> k = t.keySet().stream().sorted().toList();
    if (k.isEmpty()) return "{}";
    String a = pick(k);
    Tag v = t.get(a);
    return "{" + q(a) + ":" + (v instanceof CompoundTag c && yes(2) ? partOf(c) : v instanceof ListTag l && !l.isEmpty() && yes(2) ? "[" + l.get(n(l.size())) + "]" : v.toString()) + "}";
  }

  static String blockTest() {
    Spot s = pick(SPOTS);
    StringJoiner j = new StringJoiner(",", "{", "}");
    if (yes(2)) j.add("blocks:" + holders(Registries.BLOCK, BLOCKS).get());
    if (yes(2)) j.add("state:" + stateTest(s));
    if (yes(3) && s.entity != null) j.add("nbt:" + partOf(s.entity.saveWithFullMetadata(access)));
    if (yes(3)) j.add(any("components:{\"minecraft:custom_name\":\"one\"}", "components:{\"minecraft:rarity\":\"epic\"}", "predicates:{\"minecraft:custom_data\":{a:1}}",
        "predicates:{\"minecraft:container\":{items:{size:1}}}", "predicates:{\"minecraft:banner_patterns\":{}}", "components:{\"minecraft:banner_patterns\":[]}"));
    return j.toString();
  }

  static String about(double v) {
    double a = v + (n(5) - 2) * 8, b = v + (n(5) - 2) * 8;
    return switch (n(3)) { case 0 -> "{min:" + a + "d}"; case 1 -> "{max:" + a + "d}"; default -> "{min:" + Math.min(a, b) + "d,max:" + Math.max(a, b) + "d}"; };
  }

  static String placeTest() {
    Spot s = pick(SPOTS);
    int k = 1 + n(2);
    StringBuilder t = new StringBuilder();
    Set<Integer> used = new HashSet<>();
    while (k-- > 0) {
      int w = n(9);
      if (!used.add(w)) continue;
      t.append(t.isEmpty() ? "" : ",").append(switch (w) {
        case 0 -> "position:" + some(2, "x", () -> about(s.pos.getX()), "y", () -> about(s.pos.getY()), "z", () -> about(s.pos.getZ()));
        case 1 -> "biomes:" + holders(Registries.BIOME, BIOMES).get();
        case 2 -> "structures:" + holders(Registries.STRUCTURE, STRUCTURES).get();
        case 3 -> "dimension:" + q(any(WORLDS));
        case 4 -> "smokey:" + BOOL.get();
        case 5 -> "light:{light:" + ints(0, 15).get() + "}";
        case 6 -> "block:" + blockTest();
        case 7 -> "fluid:" + (yes(2) ? "{fluids:" + holders(Registries.FLUID, "minecraft:water", "minecraft:lava").get() + "}" : fluidTest());
        default -> "can_see_sky:" + BOOL.get();
      });
    }
    return "{" + t + "}";
  }

  static final String[] RANGES = {"contents", "container.0", "container.3", "container.*", "hotbar.*", "hotbar.2", "inventory.*", "inventory.26", "enderchest.*", "enderchest.4", "mob.inventory.*",
      "horse.*", "horse.0", "weapon", "weapon.mainhand", "weapon.offhand", "weapon.*", "armor.head", "armor.chest", "armor.legs", "armor.feet", "armor.body", "armor.*", "saddle", "horse.chest",
      "player.cursor", "player.crafting.1", "player.crafting.*"};
  static final String[] SUB = {"entity_type", "distance", "movement", "location", "stepping_on", "movement_affected_by", "effects", "nbt", "flags", "equipment", "periodic_tick", "vehicle", "passenger",
      "targeted_entity", "team", "slots", "components", "predicates", "entity_tags", "type_specific/lightning", "type_specific/fishing_hook", "type_specific/player", "type_specific/player", "type_specific/cube_mob",
      "type_specific/raider", "type_specific/sheep"};

  /** An item test that half of the time asks for what some entity has. */
  static String gearTest() { return yes(3) ? "{}" : yes(3) ? "{count:{min:1}}" : itemTest(1); }

  static String playerTest(int depth) {
    return some(4, "level", ints(0, 5), "food", () -> some(2, "level", ints(0, 20), "saturation", doubles(0, 5)), "gamemode", () -> list(0, 3, names("survival", "creative", "adventure", "spectator")),
        "stats", () -> list(0, 2, () -> { String[] x = STATS[n(STATS.length)]; return "{type:" + q("minecraft:" + x[0]) + ",stat:" + q(x[1]) + ",value:" + ints(0, 5).get() + "}"; }),
        "recipes", () -> some(2, KNOWN[0], BOOL, KNOWN[1], BOOL, "a:none", () -> "false"),
        "advancements", () -> some(2, CRITERIA[0], () -> yes(3) ? "{}" : yes(2) ? BOOL.get() : "{get_stone:" + BOOL.get() + "}", CRITERIA[1], () -> yes(2) ? BOOL.get() : some(2, "minecraft:plains", BOOL, "minecraft:desert", BOOL),
            CRITERIA[2], () -> yes(3) ? "{nothing:" + BOOL.get() + "}" : BOOL.get()),
        "looking_at", () -> depth > 1 ? "{}" : entityTest(depth + 1),
        "input", () -> some(4, "forward", BOOL, "backward", BOOL, "left", BOOL, "right", BOOL, "jump", BOOL, "sneak", BOOL, "sprint", BOOL));
  }

  static String subTest(String k, int depth) {
    return switch (k) {
      case "entity_type" -> holders(Registries.ENTITY_TYPE, "minecraft:player", "minecraft:sheep", "minecraft:zombie", "minecraft:pillager", "minecraft:wolf").get();
      case "distance" -> some(3, "x", doubles(0, 200), "y", doubles(0, 20), "z", doubles(0, 200), "horizontal", doubles(0, 300), "absolute", doubles(0, 300));
      case "movement" -> some(4, "x", doubles(-4, 4), "y", doubles(-4, 4), "z", doubles(-2, 2), "speed", doubles(0, 6), "horizontal_speed", doubles(0, 5), "vertical_speed", doubles(0, 6), "fall_distance", doubles(0, 6));
      case "location", "stepping_on", "movement_affected_by" -> placeTest();
      case "effects" -> effectTests();
      case "nbt" -> partOf(NbtPredicate.getEntityTagToCompare(pick(BODIES)));
      case "flags" -> some(5, "is_on_ground", BOOL, "is_on_fire", BOOL, "is_sneaking", BOOL, "is_sprinting", BOOL, "is_swimming", BOOL, "is_flying", BOOL, "is_baby", BOOL, "is_in_water", BOOL, "is_fall_flying", BOOL);
      case "equipment" -> some(5, "head", Scenes::gearTest, "chest", Scenes::gearTest, "legs", Scenes::gearTest, "feet", Scenes::gearTest, "body", Scenes::gearTest, "saddle", Scenes::gearTest, "mainhand", Scenes::gearTest, "offhand", Scenes::gearTest);
      case "periodic_tick" -> "" + (1 + n(4));
      case "vehicle", "passenger", "targeted_entity" -> depth > 1 ? "{}" : entityTest(depth + 1);
      case "team" -> q(any("team1", "team2", "team3"));
      case "slots" -> "{" + q(any(RANGES)) + ":" + gearTest() + (yes(3) ? "," + q("weapon.*") + ":" + gearTest() : "") + "}";
      case "components" -> {
        Entity e = pick(BODIES);
        var l = BuiltInRegistries.DATA_COMPONENT_TYPE.stream().filter(t -> !t.isTransient() && e.get(t) != null).toList();
        if (l.isEmpty() || yes(4)) { String c = any("frog/variant", "cat/variant", "wolf/variant", "axolotl/variant", "sheep/color"); yield "{" + q("minecraft:" + c) + ":" + value(c, 0) + "}"; }
        yield "{" + exactOf(e, l.get(n(l.size()))) + "}";
      }
      case "predicates" -> any("{\"minecraft:custom_data\":" + NBT.get() + "}", "{\"minecraft:custom_name\":{}}", "{\"minecraft:cat/variant\":{}}", "{\"minecraft:damage\":{}}");
      case "entity_tags" -> some(2, "any_of", () -> list(0, 2, names(TAGS)), "all_of", () -> list(0, 2, names(TAGS)), "none_of", () -> list(0, 2, names(TAGS)));
      case "type_specific/lightning" -> some(2, "blocks_set_on_fire", ints(0, 3), "entity_struck", () -> depth > 1 ? "{}" : entityTest(depth + 1));
      case "type_specific/fishing_hook" -> some(1, "in_open_water", BOOL);
      case "type_specific/player" -> playerTest(depth);
      case "type_specific/cube_mob" -> some(1, "size", ints(1, 4));
      case "type_specific/raider" -> some(2, "has_raid", BOOL, "is_captain", BOOL);
      case "type_specific/sheep" -> some(2, "sheared", BOOL);
      default -> throw new RuntimeException(k);
    };
  }

  static <T> String exactOf(Entity e, DataComponentType<T> t) {
    return q(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(t).toString()) + ":" + write(t.codec(), e.get(t));
  }

  static String entityTest(int depth) {
    Map<String, String> parts = new TreeMap<>();
    for (int k = yes(20) ? 0 : 1 + n(3) / 2; k > 0; k--) { String s = any(SUB); parts.put(s, subTest(s, depth)); }
    return parts.entrySet().stream().map(x -> q("minecraft:" + x.getKey()) + ":" + x.getValue()).collect(Collectors.joining(",", "{", "}"));
  }

  static String damageTest() {
    return some(2, "tags", () -> list(0, 2, () -> "{id:" + holders(Registries.DAMAGE_TYPE, "minecraft:arrow", "minecraft:lava").get() + ",expected:" + BOOL.get() + "}"),
        "direct_entity", () -> entityTest(1), "source_entity", () -> entityTest(1), "is_direct", BOOL);
  }

  // ---------------------------------------------------------------- conditions

  static final String[] WHO = {"this", "attacker", "direct_attacker", "attacking_player", "target_entity", "interacting_entity"};
  static final String[] PATHS = {"a", "b.c", "l", "l[0]", "none", "s", "big", "f", "l[]"};
  static final String STORE = "{a:3,b:{c:-2.75d},l:[4,5],s:\"x\",big:9000000000L,f:1.5f}";
  static final String[] FLOATS = {"minecraft:gameplay/turtle_egg_hatch_chance", "minecraft:visual/cloud_height", "minecraft:gameplay/sky_light_level", "minecraft:audio/music_volume"};
  static final String[] FLAGS = {"minecraft:gameplay/fast_lava", "minecraft:gameplay/piglins_zombify", "minecraft:gameplay/monsters_burn"};

  static String intNumber(int depth) {
    Supplier<String> x = () -> intNumber(depth + 1);
    int k = depth > 2 ? 0 : n(20);
    String t = "{type:\"minecraft:";
    return switch (k) {
      case 0, 1 -> "" + (yes(12) ? any("2147483647", "-2147483648", "65536") : "" + (n(14) - 4));
      case 2 -> t + "uniform\",min:" + x.get() + ",max:" + x.get() + "}";
      case 3 -> t + "binomial\",n:" + n(9) + ",p:" + floatNumber(depth + 1) + "}";
      case 4 -> t + any("abs", "negate") + "\",input:" + x.get() + "}";
      case 5, 6 -> t + any("avg", "max", "min", "mul", "add") + "\",inputs:" + list(1, 3, x) + "}";
      case 7, 8 -> t + any("sub", "floor_mod", "floor_div", "mod", "div") + "\",left:" + x.get() + ",right:" + x.get() + "}";
      case 9 -> t + "pow\",base:" + x.get() + ",exponent:" + x.get() + "}";
      case 10 -> t + "conditional\",condition:" + condition(2) + ",on_true:" + x.get() + (yes(2) ? "" : ",on_false:" + x.get()) + "}";
      case 11 -> t + "number_dispatcher\",cases:" + list(0, 3, () -> "{condition:" + condition(2) + ",value:" + x.get() + "}") + (yes(2) ? "" : ",default:" + x.get()) + "}";
      case 12, 13 -> t + "from_float\",input:" + floatNumber(depth + 1) + "}";
      case 14, 15 -> t + "score\",target:" + (yes(3) ? "{type:\"minecraft:fixed\",name:" + q(any("Someone", "Nobody")) + "}" : q(any(WHO))) + ",score:" + q(any("kills", "deaths", "missing")) + (yes(2) ? "" : ",fallback:" + x.get()) + "}";
      case 16, 17 -> t + "storage\",storage:" + q(any("a:store", "a:nothing")) + ",path:" + q(any(PATHS)) + (yes(2) ? "" : ",fallback:" + x.get()) + "}";
      case 18 -> t + "constant\",value:" + n(5) + "}";
      default -> t + "weighted_list\",distribution:" + list(1, 3, () -> "{data:" + x.get() + ",weight:" + (1 + n(4)) + "}") + "}";
    };
  }

  static String floatNumber(int depth) {
    Supplier<String> x = () -> floatNumber(depth + 1);
    int k = depth > 2 ? 0 : n(22);
    String t = "{type:\"minecraft:";
    return switch (k) {
      case 0, 1 -> any("0.0f", "0.5f", "1.0f", "-1.5f", "2.25f", "0.1f", "-0.0f", "7.0f", r.nextFloat() + "f", "1.0E20f");
      case 2 -> t + "uniform\",min:" + x.get() + ",max:" + x.get() + "}";
      case 3, 4 -> t + any("abs", "ceil", "cos", "floor", "negate", "round", "sin", "sqrt", "truncate") + "\",input:" + x.get() + "}";
      case 5, 6 -> t + any("avg", "length", "max", "min", "mul", "add") + "\",inputs:" + list(1, 3, x) + "}";
      case 7, 8 -> t + any("sub", "mod", "div") + "\",left:" + x.get() + ",right:" + x.get() + "}";
      case 9, 10 -> t + "pow\",base:" + x.get() + ",exponent:" + x.get() + "}";
      case 11 -> t + "conditional\",condition:" + condition(2) + ",on_true:" + x.get() + (yes(2) ? "" : ",on_false:" + x.get()) + "}";
      case 12 -> t + "number_dispatcher\",cases:" + list(0, 3, () -> "{condition:" + condition(2) + ",value:" + x.get() + "}") + (yes(2) ? "" : ",default:" + x.get()) + "}";
      case 13, 14 -> t + "from_int\",input:" + intNumber(depth + 1) + "}";
      case 15 -> t + "enchantment_level\",amount:" + level(0) + "}";
      case 16, 17 -> t + "environment_attribute\",attribute:" + q(any(FLOATS)) + "}";
      case 18, 19 -> t + "storage\",storage:" + q(any("a:store", "a:nothing")) + ",path:" + q(any(PATHS)) + (yes(2) ? "" : ",fallback:" + x.get()) + "}";
      case 20 -> t + "constant\",value:" + n(5) + ".5f}";
      default -> t + "weighted_list\",distribution:" + list(1, 3, () -> "{data:" + x.get() + ",weight:" + (1 + n(4)) + "}") + "}";
    };
  }

  static String level(int depth) {
    String t = "{type:\"minecraft:";
    return switch (depth > 1 ? 0 : n(7)) {
      case 1 -> t + "linear\",base:0.5f,per_level_above_first:" + any("0.25f", "2.0f") + "}";
      case 2 -> t + "clamped\",value:" + level(depth + 1) + ",min:0.5f,max:3.0f}";
      case 3 -> t + "fraction\",numerator:" + level(depth + 1) + ",denominator:" + level(depth + 1) + "}";
      case 4 -> t + "levels_squared\",added:1.0f}";
      case 5 -> t + "lookup\",values:[0.1f,0.2f],fallback:" + level(depth + 1) + "}";
      case 6 -> t + "exponent\",base:" + level(depth + 1) + ",power:" + level(depth + 1) + "}";
      default -> any("1.0f", "0.3f", "2.5f");
    };
  }

  static String intRange() { return yes(4) ? intNumber(1) : some(2, "min", () -> intNumber(1), "max", () -> intNumber(1)); }
  static String floatRange() { return yes(4) ? floatNumber(1) : some(2, "min", () -> floatNumber(1), "max", () -> floatNumber(1)); }

  /** In the order in which a compound tag lists them, for that is the order vanilla tests them in here. */
  static final String[] SCORES = parsed("{kills:0,deaths:0,missing:0}");
  static String[] parsed(String t) {
    try { return TagParser.parseCompoundFully(t).keySet().toArray(String[]::new); } catch (Exception e) { throw new RuntimeException(e); }
  }

  static String condition(int depth) {
    String t = "{type:\"minecraft:";
    return switch (n(24)) {
      case 0 -> depth > 1 ? t + "killed_by_player\"}" : t + "inverted\",term:" + condition(depth + 1) + "}";
      case 1, 2 -> depth > 1 ? t + "survives_explosion\"}" : t + any("any_of", "all_of") + "\",terms:" + list(0, 3, () -> condition(depth + 1)) + "}";
      case 3 -> t + "random_chance\",chance:" + floatNumber(1) + "}";
      case 4 -> t + "random_chance_with_enchanted_bonus\",unenchanted_chance:0.3f,enchanted_chance:" + level(0) + ",enchantment:" + q(any(ENCHANTS)) + "}";
      case 5, 6, 7 -> t + "entity_properties\",entity:" + q(any(WHO)) + (yes(9) ? "" : ",predicate:" + entityTest(1)) + "}";
      case 8 -> t + any("killed_by_player", "survives_explosion") + "\"}";
      case 9, 10 -> t + "entity_scores\",entity:" + q(any(WHO)) + ",scores:" + some(2, SCORES[0], Scenes::intRange, SCORES[1], Scenes::intRange, SCORES[2], Scenes::intRange) + "}";
      case 11 -> { String b = blockTest(); yield t + "match_block\"" + (b.length() > 2 ? "," + b.substring(1) : "}"); }
      case 12 -> t + "match_tool\"" + (yes(8) ? "" : ",predicate:" + itemTest(1)) + "}";
      case 13 -> t + "table_bonus\",enchantment:" + q(any(ENCHANTS)) + ",chances:[0.1f,0.4f,0.8f]}";
      case 14, 15 -> t + "damage_source_properties\"" + (yes(8) ? "" : ",predicate:" + damageTest()) + "}";
      case 16, 17 -> t + "location_check\"" + (yes(8) ? "" : ",predicate:" + placeTest()) + (yes(2) ? "" : ",offsetX:" + (n(3) - 1) + ",offsetY:" + (n(3) - 1)) + "}";
      case 18 -> t + "weather_check\"" + (yes(2) ? "" : ",raining:" + BOOL.get()) + (yes(2) ? "" : ",thundering:" + BOOL.get()) + "}";
      case 19 -> t + "time_check\",clock:" + q(any(all(Registries.WORLD_CLOCK))) + (yes(3) ? "" : ",period:" + any("24000L", "7L", "100000000000L")) + ",value:" + (yes(2) ? "{min:" + n(12000) + "}" : intRange()) + "}";
      case 20 -> t + "int_value_check\",value:" + intNumber(1) + ",test:" + intRange() + "}";
      case 21 -> t + "float_value_check\",value:" + floatNumber(1) + ",test:" + floatRange() + "}";
      case 22 -> t + "enchantment_active_check\",active:" + BOOL.get() + "}";
      default -> yes(2) ? t + "environment_attribute_check\",attribute:" + q(any(FLAGS)) + ",value:" + BOOL.get() + "}"
          : t + "environment_attribute_check\",attribute:" + q(FLOATS[0]) + ",value:" + any("0.002f", "0.25f") + "}";
    };
  }

  static <T> EnvironmentAttribute<?> attribute(EnvironmentAttributeSystem.Builder b, String name, T value) {
    @SuppressWarnings("unchecked") var a = (EnvironmentAttribute<T>) BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getValue(Identifier.parse(name));
    b.addConstantLayer(a, old -> value);
    return a;
  }

  static <T> void writeAttribute(EnvironmentAttribute<T> a) {
    T here = place.attributes.getValue(a, Vec3.ZERO);
    T none = a.isPositional() ? a.defaultValue() : place.attributes.getDimensionValue(a);
    out.println("A\t" + BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getKey(a) + "\t" + write(a.valueCodec(), here) + "\t" + write(a.valueCodec(), none));
  }

  record Context(LootParams params, Spot spot) {}

  static Context context() {
    LootParams.Builder b = new LootParams.Builder(place);
    StringBuilder o = new StringBuilder("C");
    ContextKeySet.Builder set = new ContextKeySet.Builder();
    for (ContextKey<?> k : List.of(LootContextParams.THIS_ENTITY, LootContextParams.ATTACKING_ENTITY, LootContextParams.DIRECT_ATTACKING_ENTITY, LootContextParams.LAST_DAMAGE_PLAYER,
        LootContextParams.TARGET_ENTITY, LootContextParams.INTERACTING_ENTITY, LootContextParams.ORIGIN, LootContextParams.TOOL, LootContextParams.BLOCK_STATE, LootContextParams.BLOCK_ENTITY,
        LootContextParams.EXPLOSION_RADIUS, LootContextParams.DAMAGE_SOURCE, LootContextParams.ENCHANTMENT_LEVEL, LootContextParams.ENCHANTMENT_ACTIVE)) set.optional(k);
    String[] name = {"this", "attacker", "direct", "target", "user"};
    List<ContextKey<Entity>> keys = List.of(LootContextParams.THIS_ENTITY, LootContextParams.ATTACKING_ENTITY, LootContextParams.DIRECT_ATTACKING_ENTITY, LootContextParams.TARGET_ENTITY, LootContextParams.INTERACTING_ENTITY);
    Entity[] got = new Entity[5];
    for (int i = 0; i < 5; i++) {
      if (yes(5)) continue;
      got[i] = i == 2 && yes(2) && got[1] != null ? got[1] : pick(BODIES);
      b.withParameter(keys.get(i), got[i]);
      o.append("\t" + name[i] + "=" + number(got[i]));
    }
    if (yes(2)) {
      Entity p = pick(BODIES.stream().filter(e -> e instanceof Player).toList());
      b.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, (Player) p);
      o.append("\tplayer=" + number(p));
    }
    Spot s = pick(SPOTS);
    if (!yes(6)) {
      Vec3 at = new Vec3(s.pos.getX() + 0.5, s.pos.getY() + n(2) / 2.0, s.pos.getZ() + 0.25);
      b.withParameter(LootContextParams.ORIGIN, at);
      o.append("\tat=" + at.x + "," + at.y + "," + at.z);
    }
    if (!yes(4)) {
      ItemStack x = yes(8) ? ItemStack.EMPTY : read(ItemStack.CODEC, stack(0));
      b.withParameter(LootContextParams.TOOL, x);
      o.append("\ttool=" + hex(x));
    }
    if (!yes(4)) {
      b.withParameter(LootContextParams.BLOCK_STATE, s.state);
      o.append("\tstate=" + Block.getId(s.state));
      if (s.entity != null && !yes(3)) {
        b.withParameter(LootContextParams.BLOCK_ENTITY, s.entity);
        o.append("\tblock=" + SPOTS.indexOf(s));
      }
    }
    if (yes(2)) {
      float x = any("1", "2", "3.5").length() > 1 ? 3.5f : 2f;
      b.withParameter(LootContextParams.EXPLOSION_RADIUS, x);
      o.append("\tboom=" + x);
    }
    if (!yes(4)) {
      var types = access.lookupOrThrow(Registries.DAMAGE_TYPE);
      DamageSource d = new DamageSource(types.asHolderIdMap().byId(n(types.size())), got[2], got[1]);
      b.withParameter(LootContextParams.DAMAGE_SOURCE, d);
      o.append("\tdamage=" + types.asHolderIdMap().getId(d.typeHolder()) + "," + one(d.isDirect()));
    }
    int level = 1 + n(5);
    b.withParameter(LootContextParams.ENCHANTMENT_LEVEL, level);
    o.append("\tlevel=" + level);
    if (yes(2)) {
      boolean on = yes(2);
      b.withParameter(LootContextParams.ENCHANTMENT_ACTIVE, on);
      o.append("\tactive=" + one(on));
    }
    out.println(o);
    return new Context(b.create(set.build()), s);
  }

  static void ask(char kind, String text, List<Context> all, Function<LootContext, String> what) {
    int c = n(all.size());
    long seed = r.nextLong();
    RandomSource rand = RandomSource.create(seed);
    place.rain = c % 2 == 0;
    place.thunder = c % 4 == 0;
    try {
      String got = what.apply(new LootContext.Builder(all.get(c).params()).withOptionalRandomSource(rand).create(Optional.empty()));
      out.println(kind + "\t" + text + "\t" + c + "\t" + seed + "\t" + got + "\t" + rand.nextInt());
    } catch (Throwable x) {
      crashes++;
      out.println(kind + "\t" + text + "\t" + c + "\t" + seed + "\t!" + x.getMessage() + "\t" + rand.nextInt());
    }
  }

  /** Loot tables with ranges that may be wider than an int: what was handed out before vanilla threw. */
  static void wild(int count) {
    String[] ends = {"0", "1", "2", "3", "-2000000000", "2000000000", "2147483647", "-2147483648", "5"};
    String[] items = {"stone", "stick", "diamond", "apple"};
    List<String> names = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      StringBuilder t = new StringBuilder("{\"type\":\"minecraft:generic\",\"pools\":[");
      int pools = 1 + n(4);
      for (int p = 0; p < pools; p++) {
        if (p > 0) t.append(',');
        String rolls = yes(4) ? "{\"type\":\"minecraft:uniform\",\"min\":" + (yes(2) ? "-2000000000" : "1") + ",\"max\":" + (yes(2) ? "2000000000" : "3") + "}" : "" + (1 + n(3));
        if (rolls.contains("\"min\":1") && rolls.contains("2000000000")) rolls = "2";
        t.append("{\"rolls\":").append(rolls).append(",\"entries\":[");
        int entries = 1 + n(3);
        for (int e = 0; e < entries; e++) {
          if (e > 0) t.append(',');
          t.append("{\"type\":\"minecraft:item\",\"name\":\"minecraft:").append(items[n(4)]).append("\"");
          if (yes(6)) t.append(",\"weight\":2000000000");
          if (yes(2)) {
            String lo = ends[n(ends.length)], hi = ends[n(ends.length)];
            if (Long.parseLong(hi) > 100 && Long.parseLong(hi) - Long.parseLong(lo) < Integer.MAX_VALUE) hi = "4";
            t.append(",\"functions\":[{\"function\":\"minecraft:set_count\",\"count\":{\"type\":\"minecraft:uniform\",\"min\":").append(lo).append(",\"max\":").append(hi).append("}}]");
          }
          t.append('}');
        }
        t.append("]}");
      }
      t.append("]}");
      out.println("J\t" + String.format("a:t%04d", i) + "\t" + t);
      names.add(t.toString());
    }
    for (int i = 0; i < count; i++) {
      var table = net.minecraft.world.level.storage.loot.LootTable.DIRECT_CODEC
          .parse(access.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), com.google.gson.JsonParser.parseString(names.get(i))).getOrThrow();
      for (int k = 0; k < 4; k++) {
        long seed = r.nextLong();
        RandomSource rand = RandomSource.create(seed);
        List<String> got = new ArrayList<>();
        String end = "";
        try {
          table.getRandomItems(new LootContext.Builder(new LootParams.Builder(place).create(LootContextParamSets.EMPTY)).withOptionalRandomSource(rand).create(Optional.empty()),
              x -> { if (!x.isEmpty()) got.add(hex(x)); });
        } catch (Throwable x) {
          end = "!" + x.getMessage();
        }
        out.println("L\t" + i + "\t" + seed + "\t" + String.join(",", got) + "\t" + end + "\t" + rand.nextInt());
      }
    }
  }

  public static void main(String[] args) throws Exception {
    load();
    ops = access.createSerializationContext(NbtOps.INSTANCE);
    world = World.make();
    place = Place.of(world);
    Vanilla.set(place, "damageSources", new DamageSources(access));
    place.board = new Board();
    for (String s : new String[] {"kills", "deaths", "missing"}) place.board.addObjective(s, ObjectiveCriteria.DUMMY, net.minecraft.network.chat.Component.literal(s), ObjectiveCriteria.RenderType.INTEGER, false, null);
    for (String s : new String[] {"team1", "team2"}) place.board.addPlayerTeam(s);
    out = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "rules_scenes.tsv")));
    for (int i = 0; i < 300; i++) spot(i);
    writeSpots();
    for (int i = 0; i < 240; i++) BODIES.add(body(i));
    for (Entity e : BODIES) writeBody(e);

    for (int i = 0; i < 6000; i++) {
      String text = placeTest();
      LocationPredicate p = read(LocationPredicate.CODEC, text);
      out.println("p\t" + text + "\t" + bits(SPOTS.size(), k -> {
        Spot s = SPOTS.get(k);
        Vanilla.set(place, "dimension", s.dimension);
        return p.matches(place, s.pos.getX() + 0.25, s.pos.getY() + 0.75, s.pos.getZ() + 0.5);
      }));
    }
    Vanilla.set(place, "dimension", Level.OVERWORLD);
    for (int i = 0; i < 3000; i++) {
      String text = blockTest();
      BlockPredicate p = read(BlockPredicate.CODEC, text);
      out.println("b\t" + text + "\t" + bits(SPOTS.size(), k -> p.matches(place, SPOTS.get(k).pos)));
    }
    for (int i = 0; i < 20000; i++) {
      String text = entityTest(0);
      EntityPredicate p = read(EntityPredicate.CODEC, text);
      Vec3 from = pick(BODIES).position();
      try {
        String got = bits(BODIES.size(), k -> p.matches(place, from, BODIES.get(k)));
        out.println("e\t" + (yes(2) ? text : write(EntityPredicate.CODEC, p)) + "\t" + from.x + "," + from.y + "," + from.z + "\t" + got);
      } catch (Throwable x) {
        if (crashes++ < 5) { System.err.println(text); x.printStackTrace(); }
      }
    }

    EnvironmentAttributeSystem.Builder sky = EnvironmentAttributeSystem.builder();
    List<EnvironmentAttribute<?>> made = new ArrayList<>();
    for (String s : FLOATS) made.add(attribute(sky, s, 0.25f));
    for (String s : FLAGS) made.add(attribute(sky, s, yes(2)));
    place.attributes = sky.build();
    for (EnvironmentAttribute<?> a : made) writeAttribute(a);
    place.clocks = blank(ServerClockManager.class);
    Map<Holder<WorldClock>, ServerClockManager.ServerClockInstance> clocks = new HashMap<>();
    access.lookupOrThrow(Registries.WORLD_CLOCK).listElements().sorted(Comparator.comparing(h -> h.key().identifier().toString())).forEach(h -> {
      ServerClockManager.ServerClockInstance c = blank(ServerClockManager.ServerClockInstance.class);
      long t = yes(2) ? 98765432109L : n(100000);
      c.loadFrom(new ClockState(t, 0, 1, false));
      clocks.put(h, c);
      out.println("K\t" + h.key().identifier() + "\t" + t);
    });
    Vanilla.set(place.clocks, "clocks", clocks);
    CompoundTag store = (CompoundTag) parse(STORE);
    Vanilla.set(server, "commandStorage", new CommandStorage(null) {
      @Override public CompoundTag get(Identifier id) { return id.toString().equals("a:store") ? store : new CompoundTag(); }
    });
    for (String s : PATHS) {
      List<Tag> l;
      try { l = net.minecraft.commands.arguments.NbtPathArgument.NbtPath.of(s).get(store); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException x) { l = List.of(); }
      if (l.size() == 1 && l.get(0) instanceof NumericTag t) out.println("W\ta:store\t" + s + "\t" + t);
    }
    place.board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("Someone"), place.board.getObjective("kills")).set(5);
    out.println("N\tSomeone\tkills\t5");
    List<Context> contexts = new ArrayList<>();
    for (int i = 0; i < 300; i++) contexts.add(context());
    for (int i = 0; i < 30000; i++) {
      String text = condition(0);
      LootItemCondition c = read(LootItemCondition.DIRECT_CODEC, text);
      ask('c', text, contexts, x -> "" + one(c.test(x)));
    }
    for (int i = 0; i < 20000; i++) {
      String text = intNumber(0);
      ContextIntProvider c = read(ContextIntProviders.DIRECT_CODEC, text);
      ask('g', text, contexts, x -> "" + c.getInt(x));
    }
    for (int i = 0; i < 20000; i++) {
      String text = floatNumber(0);
      ContextFloatProvider c = read(ContextFloatProviders.DIRECT_CODEC, text);
      ask('h', text, contexts, x -> Integer.toUnsignedString(Float.floatToIntBits(c.getFloat(x))));
    }
    wild(400);
    out.close();
    System.err.println(crashes + " crashes");
  }
}
