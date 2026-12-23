// Dumps what vanilla itself says about every block, block state, item and entity type, as JSON.
// usage: GenVanilla GENERATED_DIR OUT.json
//
// Block states are asked as the game's own cache asks them: in an EmptyBlockGetter at the origin,
// with no entity. Blocks that are drawn with a random offset are asked without it, and once more with
// it at the origin for the collision and outline shapes.
import com.google.gson.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.attribute.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

public class GenVanilla {
  static final BlockGetter EMPTY = EmptyBlockGetter.INSTANCE;
  static final BlockPos ZERO = BlockPos.ZERO;

  static Field field(Class<?> c, String name) throws Exception {
    for (Class<?> k = c; k != null; k = k.getSuperclass()) {
      for (Field f : k.getDeclaredFields()) if (f.getName().equals(name)) { f.setAccessible(true); return f; }
    }
    throw new NoSuchFieldException(c + "." + name);
  }
  static Object get(Object o, String name) throws Exception { return field(o.getClass(), name).get(o); }
  /** The value of the first field of type `t` on `o`'s class or its parents, or null. */
  static Object byType(Object o, Class<?> t) throws Exception {
    for (Class<?> k = o.getClass(); k != null && k != Block.class; k = k.getSuperclass()) {
      for (Field f : k.getDeclaredFields()) {
        if (f.getType() == t && !Modifier.isStatic(f.getModifiers())) { f.setAccessible(true); return f.get(o); }
      }
    }
    return null;
  }
  static String sound(SoundEvent s) { return BuiltInRegistries.SOUND_EVENT.getKey(s).toString(); }

  // ------------------------------------------------------------------ interned tables
  static final JsonArray SHAPES = new JsonArray();
  static final Map<String, Integer> SHAPE_IDS = new HashMap<>();
  // Grid lines by shape, only for shapes whose boxes joined in order would get other lines.
  static final JsonObject LINES = new JsonObject();
  static List<Object> lines(VoxelShape s) {
    List<Object> out = new ArrayList<>();
    for (Direction.Axis a : Direction.Axis.values()) out.add(new ArrayList<>(s.getCoords(a)));
    return out;
  }
  static int shape(VoxelShape s) {
    List<Object> own = s.isEmpty() ? List.of() : lines(s);
    if (own.isEmpty() || own.equals(lines(s.optimize()))) return shape(s, null);
    return shape(s, own);
  }
  static int shape(VoxelShape s, List<Object> lines) {
    JsonArray boxes = new JsonArray();
    for (AABB b : s.toAabbs()) {
      for (double v : new double[] {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ}) boxes.add(v == 0 ? 0.0 : v);
    }
    return SHAPE_IDS.computeIfAbsent(boxes + " " + lines, k -> {
      if (lines != null) LINES.add(Integer.toString(SHAPES.size()), new Gson().toJsonTree(lines));
      SHAPES.add(boxes);
      return SHAPES.size() - 1;
    });
  }
  static final JsonArray SPAWNS = new JsonArray();
  static final Map<String, Integer> SPAWN_IDS = new HashMap<>();
  static int spawn(BlockState s, List<EntityType<?>> types) {
    StringBuilder bits = new StringBuilder();
    for (EntityType<?> t : types) bits.append(s.isValidSpawn(EMPTY, ZERO, t) ? '1' : '0');
    String key = bits.toString();
    return SPAWN_IDS.computeIfAbsent(key, k -> { SPAWNS.add(k); return SPAWNS.size() - 1; });
  }

  // ------------------------------------------------------------------ registries
  static RegistryAccess load(Path root) throws Exception {
    PackLocationInfo info = new PackLocationInfo("vanilla", Component.literal("vanilla"), PackSource.BUILT_IN, Optional.empty());
    CloseableResourceManager rm = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(new PathPackResources(info, root)));
    RegistryAccess.Frozen builtin = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    List<Registry.PendingTags<?>> pending = net.minecraft.tags.TagLoader.loadTagsForExistingRegistries(rm, builtin);
    for (var p : pending) p.apply();
    List<HolderLookup.RegistryLookup<?>> ctx = net.minecraft.tags.TagLoader.buildUpdatedLookups(builtin, pending);
    var world = RegistryDataLoader.load(rm, ctx, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).get(300, TimeUnit.SECONDS);
    List<Registry<?>> all = new ArrayList<>();
    builtin.registries().forEach(e -> all.add(e.value()));
    world.registries().forEach(e -> all.add(e.value()));
    return new RegistryAccess.ImmutableRegistryAccess(all);
  }

  // ------------------------------------------------------------------ blocks
  static JsonObject blocks(RegistryAccess access, List<EntityType<?>> types) throws Exception {
    Method pathType = WalkNodeEvaluator.class.getDeclaredMethod("getPathTypeFromState", BlockGetter.class, BlockPos.class);
    pathType.setAccessible(true);
    Field offset = field(BlockBehaviour.BlockStateBase.class, "offsetFunction");
    Object fire = Blocks.FIRE;
    var ignite = (it.unimi.dsi.fastutil.objects.Object2IntMap<Block>) get(fire, "igniteOdds");
    var burn = (it.unimi.dsi.fastutil.objects.Object2IntMap<Block>) get(fire, "burnOdds");
    Map<Object, String> setNames = new IdentityHashMap<>();
    JsonArray sets = new JsonArray(), woods = new JsonArray();
    for (Field f : BlockSetType.class.getFields()) {
      if (f.getType() != BlockSetType.class) continue;
      BlockSetType t = (BlockSetType) f.get(null);
      String name = f.getName().toLowerCase(Locale.ROOT);
      setNames.put(t, name);
      JsonObject o = new JsonObject();
      o.addProperty("name", name);
      o.addProperty("open_by_hand", t.canOpenByHand());
      o.addProperty("open_by_wind_charge", t.canOpenByWindCharge());
      o.addProperty("button_by_arrows", t.canButtonBeActivatedByArrows());
      o.addProperty("plate_mobs_only", t.pressurePlateSensitivity() == BlockSetType.PressurePlateSensitivity.MOBS);
      o.addProperty("sound_set", t.blockSoundSet().identifier().toString());
      JsonArray s = new JsonArray();
      for (SoundEvent e : List.of(t.doorClose(), t.doorOpen(), t.trapdoorClose(), t.trapdoorOpen(), t.pressurePlateClickOff(),
          t.pressurePlateClickOn(), t.buttonClickOff(), t.buttonClickOn())) s.add(sound(e));
      o.add("sounds", s);
      sets.add(o);
    }
    for (Field f : WoodType.class.getFields()) {
      if (f.getType() != WoodType.class) continue;
      WoodType t = (WoodType) f.get(null);
      JsonObject o = new JsonObject();
      o.addProperty("name", t.name());
      o.addProperty("set_type", setNames.get(t.setType()));
      o.addProperty("sound_set", t.blockSoundSet().identifier().toString());
      o.addProperty("hanging_sign_sound_set", t.hangingSignSoundSet().identifier().toString());
      o.addProperty("fence_gate_close", sound(t.fenceGateClose()));
      o.addProperty("fence_gate_open", sound(t.fenceGateOpen()));
      woods.add(o);
    }
    JsonArray blocks = new JsonArray(), states = new JsonArray();
    for (Block b : BuiltInRegistries.BLOCK) {
      Object p = b.properties();
      JsonObject o = new JsonObject();
      o.addProperty("name", BuiltInRegistries.BLOCK.getKey(b).toString());
      o.addProperty("friction", b.getFriction());
      o.addProperty("speed_factor", b.getSpeedFactor());
      o.addProperty("jump_factor", b.getJumpFactor());
      o.addProperty("bounce_restitution", (Float) get(p, "bounceRestitution"));
      o.addProperty("fall_distance_reduction", (Float) get(p, "fallDistanceReduction"));
      o.addProperty("explosion_resistance", b.getExplosionResistance());
      o.addProperty("destroy_time", b.defaultDestroyTime());
      o.addProperty("dynamic_shape", b.hasDynamicShape());
      o.addProperty("item", BuiltInRegistries.ITEM.getId(b.asItem()));
      o.addProperty("loot_table", b.getLootTable().map(k -> k.identifier().toString()).orElse(null));
      o.addProperty("max_horizontal_offset", (Float) call(b, BlockBehaviour.class, "getMaxHorizontalOffset"));
      o.addProperty("max_vertical_offset", (Float) call(b, BlockBehaviour.class, "getMaxVerticalOffset"));
      o.addProperty("ignite_odds", ignite.getInt(b));
      o.addProperty("burn_odds", burn.getInt(b));
      BlockSetType set = (BlockSetType) byType(b, BlockSetType.class);
      WoodType wood = (WoodType) byType(b, WoodType.class);
      o.addProperty("set_type", set == null ? null : setNames.get(set));
      o.addProperty("wood_type", wood == null ? null : wood.name());
      o.addProperty("description", b.getDescriptionId());
      int entity = -1;
      for (BlockEntityType<?> t : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
        if (t.isValid(b.defaultBlockState())) entity = BuiltInRegistries.BLOCK_ENTITY_TYPE.getId(t);
      }
      o.addProperty("block_entity_type", entity);
      o.addProperty("offset", offsetType(b.defaultBlockState()));
      var xp = (net.minecraft.util.valueproviders.IntProvider) byType(b, net.minecraft.util.valueproviders.IntProvider.class);
      if (xp != null) { o.addProperty("xp_min", xp.minInclusive()); o.addProperty("xp_max", xp.maxInclusive()); }
      blocks.add(o);
      for (BlockState s : b.getStateDefinition().getPossibleStates()) states.add(state(s, b, offset, pathType, types));
    }
    JsonObject out = new JsonObject();
    out.add("blocks", blocks);
    out.add("states", states);
    out.add("set_types", sets);
    out.add("wood_types", woods);
    JsonArray paths = new JsonArray();
    for (PathType t : PathType.values()) {
      JsonObject o = new JsonObject();
      o.addProperty("name", t.name().toLowerCase(Locale.ROOT));
      o.addProperty("malus", t.getMalus());
      paths.add(o);
    }
    out.add("path_types", paths);
    return out;
  }
  static Object call(Object o, Class<?> c, String name) throws Exception {
    for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
      try { Method m = k.getDeclaredMethod(name); m.setAccessible(true); return m.invoke(o); } catch (NoSuchMethodException e) { }
    }
    throw new NoSuchMethodException(name);
  }
  static int offsetType(BlockState s) {
    if (!s.hasOffsetFunction()) return 0;
    for (int x = 0; x < 64; x++) if (s.getOffset(new BlockPos(x, 0, 0)).y != 0) return 2;
    return 1;
  }
  static final List<String> STATE_FLAGS = List.of("air", "ignited_by_lava", "requires_tool", "shape_for_light", "replaceable", "liquid",
      "solid", "collision_full_block", "redstone_conductor", "random_ticks", "solid_render", "can_occlude", "analog_output",
      "signal_source", "skylight_down", "block_entity", "large_collision", "suffocating", "path_land", "path_water", "path_air",
      "terrain_particles", "post_process", "light_permeable", "burning", "entity_inside", "own_visual");
  /** Whether the block's class, or one above it short of BlockBehaviour, has a method of that name. */
  static boolean overrides(Block b, String method) {
    for (Class<?> c = b.getClass(); c != BlockBehaviour.class; c = c.getSuperclass()) {
      for (Method m : c.getDeclaredMethods()) if (m.getName().equals(method)) return true;
    }
    return false;
  }
  static JsonArray state(BlockState s, Block b, Field offset, Method pathType, List<EntityType<?>> types) throws Exception {
    int collisionAtOrigin = shape(s.getCollisionShape(EMPTY, ZERO), null), outlineAtOrigin = shape(s.getShape(EMPTY, ZERO), null);
    if (s.hasOffsetFunction()) offset.set(s, null);
    boolean[] f = {s.isAir(), s.ignitedByLava(), s.requiresCorrectToolForDrops(), s.useShapeForLightOcclusion(), s.canBeReplaced(), s.liquid(),
      s.isSolid(), s.isCollisionShapeFullBlock(EMPTY, ZERO), s.isRedstoneConductor(EMPTY, ZERO), s.isRandomlyTicking(), s.isSolidRender(),
      s.canOcclude(), s.hasAnalogOutputSignal(), s.isSignalSource(), s.propagatesSkylightDown(), s.hasBlockEntity(), s.hasLargeCollisionShape(),
      s.isSuffocating(EMPTY, ZERO), s.isPathfindable(PathComputationType.LAND), s.isPathfindable(PathComputationType.WATER),
      s.isPathfindable(PathComputationType.AIR), s.shouldSpawnTerrainParticles(), s.getPostProcessPos(EMPTY, ZERO) != null, s.isLightPermeable(),
      NodeEvaluator.isBurningBlock(s), overrides(b, "entityInside"), overrides(b, "getVisualShape")};
    long flags = 0;
    for (int i = 0; i < f.length; i++) if (f[i]) flags |= 1L << i;
    int sturdy = 0;
    for (Direction d : Direction.values()) {
      for (SupportType t : SupportType.values()) {
        if (s.isFaceSturdy(EMPTY, ZERO, d, t)) sturdy |= 1 << (t.ordinal() * 6 + d.get3DDataValue());
      }
    }
    int occluded = 0;
    for (Direction d : Direction.values()) if (Block.isShapeFullBlock(Shapes.or(s.getFaceOcclusionShape(d), Shapes.empty()))) occluded |= 1 << d.get3DDataValue();
    FluidState fluid = s.getFluidState();
    boolean falling = fluid.isFalling();
    int inside;
    try { inside = shape(s.getEntityInsideCollisionShape(EMPTY, ZERO, null)); } catch (Throwable t) { inside = -1; }
    Object path;
    BlockGetter one = new BlockGetter() {
      public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p) { return null; }
      public BlockState getBlockState(BlockPos p) { return s; }
      public FluidState getFluidState(BlockPos p) { return s.getFluidState(); }
      public int getHeight() { return 384; }
      public int getMinY() { return -64; }
    };
    path = pathType.invoke(null, one, ZERO);
    JsonArray r = new JsonArray();
    r.add(flags);
    r.add(s.getLightEmission());
    r.add(s.getLightDampening());
    r.add(s.getMapColor(EMPTY, ZERO).id);
    r.add(s.getSounds().map(k -> k.identifier().toString()).orElse(""));
    r.add(s.getDestroySpeed(EMPTY, ZERO));
    r.add(s.getPistonPushReaction().name());
    r.add(s.instrument().getSerializedName());
    r.add(sturdy);
    r.add(((PathType) path).ordinal());
    r.add(BuiltInRegistries.FLUID.getId(fluid.getType()));
    r.add(fluid.getAmount());
    r.add(falling);
    r.add(spawn(s, types));
    r.add(shape(s.getCollisionShape(EMPTY, ZERO)));
    r.add(shape(s.getShape(EMPTY, ZERO)));
    r.add(shape(s.getBlockSupportShape(EMPTY, ZERO)));
    r.add(shape(s.getOcclusionShape()));
    r.add(shape(s.getInteractionShape(EMPTY, ZERO)));
    r.add(inside);
    r.add(occluded);
    r.add(collisionAtOrigin);
    r.add(outlineAtOrigin);
    r.add(shape(s.getVisualShape(EMPTY, ZERO, CollisionContext.empty())));
    return r;
  }
  static final List<String> STATE_COLUMNS = List.of("flags", "light_emission", "light_dampening", "map_color", "sound_set", "destroy_speed",
      "push_reaction", "instrument", "sturdy", "path_type", "fluid", "fluid_amount", "fluid_falling", "valid_spawn", "collision", "outline",
      "support", "occlusion", "interaction", "inside", "occluded_faces",
      "collision_at_origin", "outline_at_origin", "visual");

  // ------------------------------------------------------------------ items
  static JsonArray items(RegistryAccess access) throws Exception {
    var ops = access.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
    JsonArray out = new JsonArray();
    for (Item i : BuiltInRegistries.ITEM) {
      JsonObject o = new JsonObject();
      o.addProperty("name", BuiltInRegistries.ITEM.getKey(i).toString());
      ItemStackTemplate rest = i.getCraftingRemainder();
      if (rest != null) o.add("crafting_remainder", ItemStackTemplate.MAP_CODEC.codec().encodeStart(ops, rest).getOrThrow());
      if (i instanceof BlockItem bi) o.addProperty("block", BuiltInRegistries.BLOCK.getId(bi.getBlock()));
      if (i instanceof StandingAndWallBlockItem) o.addProperty("wall_block", BuiltInRegistries.BLOCK.getId((Block) get(i, "wallBlock")));
      ItemStack stack = i.getDefaultInstance();
      o.addProperty("fits_in_containers", i.canFitInsideContainerItems());
      o.addProperty("use_on_release", i.useOnRelease(stack));
      o.addProperty("use_animation", i.getUseAnimation(stack).getSerializedName());
      int duration;
      try { duration = i.getUseDuration(stack, null); } catch (NullPointerException e) { duration = -1; }
      o.addProperty("use_duration", duration);
      o.addProperty("class", i.getClass().getSimpleName());
      o.addProperty("description", i.getDescriptionId());
      out.add(o);
    }
    return out;
  }

  // ------------------------------------------------------------------ entities
  static JsonArray dims(EntityDimensions d) throws Exception {
    JsonArray r = new JsonArray();
    r.add(d.width()); r.add(d.height()); r.add(d.eyeHeight()); r.add(d.fixed());
    Map<EntityAttachment, List<Vec3>> points = (Map<EntityAttachment, List<Vec3>>) get(d.attachments(), "attachments");
    for (EntityAttachment a : EntityAttachment.values()) {
      JsonArray l = new JsonArray();
      for (Vec3 v : points.get(a)) { l.add(v.x); l.add(v.y); l.add(v.z); }
      r.add(l);
    }
    return r;
  }
  static JsonObject poses(Entity e) throws Exception {
    JsonObject o = new JsonObject();
    for (Pose p : Pose.values()) o.add(p.getSerializedName(), dims(e.getDimensions(p)));
    return o;
  }
  static JsonArray entities(RegistryAccess access) throws Exception {
    Level level = level(access);
    Map<Pose, EntityDimensions> playerPoses = (Map<Pose, EntityDimensions>) field(Avatar.class, "POSES").get(null);
    EntityDimensions standing = (EntityDimensions) field(Avatar.class, "STANDING_DIMENSIONS").get(null);
    JsonArray out = new JsonArray();
    for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
      JsonObject o = new JsonObject();
      o.addProperty("name", BuiltInRegistries.ENTITY_TYPE.getKey(t).toString());
      o.addProperty("category", t.getCategory().getSerializedName());
      o.addProperty("serialize", t.canSerialize());
      o.addProperty("summon", t.canSummon());
      o.addProperty("fire_immune", t.fireImmune());
      o.addProperty("spawn_far_from_player", t.canSpawnFarFromPlayer());
      o.addProperty("allowed_in_peaceful", t.isAllowedInPeaceful());
      o.addProperty("track_deltas", t.trackDeltas());
      o.addProperty("op_only_nbt", t.onlyOpCanSetNbt());
      o.addProperty("tracking_range", t.clientTrackingRange());
      o.addProperty("update_interval", t.updateInterval());
      o.addProperty("spawn_dimensions_scale", (Float) get(t, "spawnDimensionsScale"));
      o.addProperty("immune_to", ((net.minecraft.tags.TagKey<?>) get(t, "immuneTo")).location().toString());
      o.addProperty("loot_table", t.getDefaultLootTable().map(k -> k.identifier().toString()).orElse(null));
      o.add("dimensions", dims(t.getDimensions()));
      if (DefaultAttributes.hasSupplier(t)) {
        AttributeSupplier s = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) t);
        JsonObject a = new JsonObject();
        BuiltInRegistries.ATTRIBUTE.listElements().forEach(h -> {
          if (s.hasAttribute(h)) a.addProperty(h.key().identifier().toString(), s.getBaseValue(h));
        });
        o.add("attributes", a);
      }
      if (t == EntityTypes.PLAYER) {
        o.addProperty("living", true);
        JsonObject poses = new JsonObject();
        for (Pose p : Pose.values()) poses.add(p.getSerializedName(), dims(playerPoses.getOrDefault(p, standing)));
        o.add("poses", poses);
      } else {
        Entity e = t.create(level, EntitySpawnReason.COMMAND);
        o.addProperty("living", e instanceof LivingEntity);
        o.add("poses", poses(e));
        if (e instanceof Mob m) {
          m.setBaby(true);
          if (m.isBaby()) o.add("baby_poses", poses(m));
        } else if (e instanceof net.minecraft.world.entity.decoration.ArmorStand a) {
          Method small = a.getClass().getDeclaredMethod("setSmall", boolean.class);
          small.setAccessible(true);
          small.invoke(a, true);
          o.add("baby_poses", poses(a));
        }
      }
      out.add(o);
    }
    return out;
  }
  static JsonArray attributes() {
    JsonArray out = new JsonArray();
    for (Attribute a : BuiltInRegistries.ATTRIBUTE) {
      JsonObject o = new JsonObject();
      o.addProperty("name", BuiltInRegistries.ATTRIBUTE.getKey(a).toString());
      o.addProperty("default", a.getDefaultValue());
      if (a instanceof RangedAttribute r) { o.addProperty("min", r.getMinValue()); o.addProperty("max", r.getMaxValue()); }
      o.addProperty("synced", a.isClientSyncable());
      out.add(o);
    }
    return out;
  }

  /** A level good enough to construct entities in: it holds registries and nothing else. */
  static Level level(RegistryAccess access) {
    var factory = net.minecraft.world.level.chunk.PalettedContainerFactory.create(access);
    var attributes = net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build();
    var data = new net.minecraft.world.level.storage.PrimaryLevelData(new LevelSettings("o", GameType.SURVIVAL,
        LevelSettings.DifficultySettings.DEFAULT, false, WorldDataConfiguration.DEFAULT),
        net.minecraft.world.level.storage.PrimaryLevelData.SpecialWorldProperty.NONE, com.mojang.serialization.Lifecycle.stable());
    var dimension = access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD);
    return new Level(data, Level.OVERWORLD, access, dimension, false, 0) {
      public void sendBlockUpdated(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState o, net.minecraft.world.level.block.state.BlockState c, int f) {}
      public void playSeededSound(net.minecraft.world.entity.Entity e, double x, double y, double z, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> snd, net.minecraft.sounds.SoundSource src, float v, float pi, long seed) {}
      public void playSeededSound(net.minecraft.world.entity.Entity e, net.minecraft.world.entity.Entity a, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> snd, net.minecraft.sounds.SoundSource src, float v, float pi, long seed) {}
      public void explode(net.minecraft.world.entity.Entity e, net.minecraft.world.damagesource.DamageSource d, net.minecraft.world.level.ExplosionDamageCalculator c, double x, double y, double z, float f, boolean b, net.minecraft.world.level.Level.ExplosionInteraction i, net.minecraft.core.particles.ParticleOptions p1, net.minecraft.core.particles.ParticleOptions p2, net.minecraft.util.random.WeightedList<net.minecraft.core.particles.ExplosionParticleInfo> wl, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> h) {}
      public void setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData r) {}
      public net.minecraft.world.level.storage.LevelData.RespawnData getRespawnData() { return null; }
      public net.minecraft.world.entity.Entity getEntity(int id) { return null; }
      public java.util.Collection<net.minecraft.world.entity.boss.enderdragon.EnderDragonPart> dragonParts() { return java.util.List.of(); }
      public net.minecraft.world.TickRateManager tickRateManager() { return null; }
      public net.minecraft.world.level.saveddata.maps.MapItemSavedData getMapData(net.minecraft.world.level.saveddata.maps.MapId id) { return null; }
      public void destroyBlockProgress(int id, net.minecraft.core.BlockPos pos, int progress) {}
      public net.minecraft.world.scores.Scoreboard getScoreboard() { return new net.minecraft.world.scores.Scoreboard(); }
      public net.minecraft.world.item.crafting.RecipeAccess recipeAccess() { return null; }
      protected net.minecraft.world.level.entity.LevelEntityGetter<net.minecraft.world.entity.Entity> getEntities() { return null; }
      public net.minecraft.world.clock.ClockManager clockManager() { return null; }
      public net.minecraft.world.attribute.EnvironmentAttributeSystem environmentAttributes() { return attributes; }
      public net.minecraft.world.level.chunk.ChunkSource getChunkSource() { return null; }
      public net.minecraft.world.level.chunk.PalettedContainerFactory palettedContainerFactory() { return factory; }
      public net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> getUncachedBiome(int x, int y, int z) { return null; }
      public net.minecraft.world.level.border.WorldBorder getWorldBorder() { return new net.minecraft.world.level.border.WorldBorder(); }
      public java.util.List<? extends net.minecraft.world.entity.player.Player> players() { return java.util.List.of(); }
      public net.minecraft.world.ticks.LevelTickAccess<net.minecraft.world.level.block.Block> getBlockTicks() { return null; }
      public net.minecraft.world.ticks.LevelTickAccess<net.minecraft.world.level.material.Fluid> getFluidTicks() { return null; }
      public int getSeaLevel() { return 63; }
      public net.minecraft.world.flag.FeatureFlagSet enabledFeatures() { return net.minecraft.world.flag.FeatureFlags.REGISTRY.allFlags(); }
      public void levelEvent(net.minecraft.world.entity.Entity src, int type, net.minecraft.core.BlockPos pos, int data) {}
      public void gameEvent(net.minecraft.core.Holder<net.minecraft.world.level.gameevent.GameEvent> g, net.minecraft.world.phys.Vec3 v, net.minecraft.world.level.gameevent.GameEvent.Context c) {}
    };
  }

  // ------------------------------------------------------------------ environment attributes
  /** Colours as their floats, as `#rrggbb` would round them; all else by the codec. */
  static JsonElement attributeValue(com.mojang.serialization.Codec codec, Object v) {
    float[] f = v instanceof org.joml.Vector4fc c ? new float[] {c.x(), c.y(), c.z(), c.w()}
      : v instanceof org.joml.Vector3fc c ? new float[] {c.x(), c.y(), c.z()} : null;
    if (f == null) return (JsonElement) codec.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, v).getOrThrow();
    JsonArray a = new JsonArray();
    for (float x : f) a.add(x);
    return a;
  }
  static JsonObject environment() throws Exception {
    JsonObject types = new JsonObject(), defaults = new JsonObject(), out = new JsonObject();
    for (EnvironmentAttribute at : BuiltInRegistries.ENVIRONMENT_ATTRIBUTE) {
      String name = BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getKey(at).toString();
      types.addProperty(name, BuiltInRegistries.ATTRIBUTE_TYPE.getKey(at.type()).toString());
      defaults.add(name, attributeValue(at.type().valueCodec(), at.defaultValue()));
    }
    out.add("types", types);
    out.add("defaults", defaults);
    for (String weather : List.of("RAIN", "THUNDER")) {
      EnvironmentAttributeMap map = (EnvironmentAttributeMap) field(WeatherAttributes.class, weather).get(null);
      JsonObject layers = new JsonObject();
      for (EnvironmentAttribute at : BuiltInRegistries.ENVIRONMENT_ATTRIBUTE) {
        EnvironmentAttributeMap.Entry e = map.get(at);
        if (e == null) continue;
        JsonObject o = new JsonObject();
        o.add("modifier", (JsonElement) at.type().modifierCodec().encodeStart(com.mojang.serialization.JsonOps.INSTANCE, e.modifier()).getOrThrow());
        o.add("argument", attributeValue(e.modifier().argumentCodec(at), e.argument()));
        layers.add(BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getKey(at).toString(), o);
      }
      out.add(weather.toLowerCase(Locale.ROOT), layers);
    }
    return out;
  }

  // ------------------------------------------------------------------ text
  /** The English table the server looks messages up in, after vanilla dropped and renamed old keys. */
  static JsonObject language() throws Exception {
    net.minecraft.locale.Language lang = net.minecraft.locale.Language.getInstance();
    Map<String, String> table = null;
    for (Field f : lang.getClass().getDeclaredFields()) {
      if (Map.class.isAssignableFrom(f.getType())) { f.setAccessible(true); table = (Map<String, String>) f.get(lang); }
    }
    JsonObject out = new JsonObject();
    new TreeMap<>(table).forEach(out::addProperty);
    return out;
  }
  /** Every UTF-16 unit that `Integer.parseInt` reads as a digit, with its value. */
  static JsonArray digits() {
    JsonArray out = new JsonArray();
    for (int c = 0; c < 0x10000; c++) {
      int v = Character.digit((char) c, 10);
      if (v < 0) continue;
      JsonArray one = new JsonArray();
      one.add(c);
      one.add(v);
      out.add(one);
    }
    return out;
  }
  /** What a number property (0 to 25) makes of odd texts; -1 is no value. */
  static JsonObject intValues() {
    JsonObject out = new JsonObject();
    for (String t : List.of("7", "07", "+7", "-7", "-0", "+0", "+", "-", "", " 7", "7 ", "1_0", "++7", "25", "26", "2147483648", "00000000000000000000007",
        "4294967303", "18446744073709551623", "\u0667", "-\u0660", "+\u0967", "1\u0662", "\uff12\uff15", "\u0662\uff15", "\uff16\uff15", "\ud835\udfd5", "\u00b2", "\u2167", "\u4e03", "7\u0000", "0x7", "7.0", "7e0")) {
      out.addProperty(t, net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_25.getValue(t).orElse(-1));
    }
    return out;
  }

  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    RegistryAccess access = load(Path.of(args[0]));
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(p -> p.apply());
    List<EntityType<?>> types = new ArrayList<>();
    for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) types.add(t);
    JsonObject out = blocks(access, types);
    JsonArray columns = new JsonArray(), flags = new JsonArray();
    STATE_COLUMNS.forEach(columns::add);
    STATE_FLAGS.forEach(flags::add);
    out.add("state_columns", columns);
    out.add("state_flags", flags);
    out.add("shapes", SHAPES);
    out.add("shape_lines", LINES);
    out.add("valid_spawns", SPAWNS);
    out.add("items", items(access));
    out.add("entities", entities(access));
    out.add("attributes", attributes());
    out.add("environment", environment());
    out.add("language", language());
    out.add("digits", digits());
    out.add("int_values", intValues());
    JsonArray packs = new JsonArray();
    net.minecraft.server.packs.repository.KnownPack core = net.minecraft.server.packs.repository.BuiltInPackSource.CORE_PACK_INFO;
    for (String s : List.of(core.namespace(), core.id(), core.version())) packs.add(s);
    out.add("known_pack", packs);
    Files.write(Path.of(args[1]), new GsonBuilder().serializeNulls().create().toJson(out).getBytes(StandardCharsets.UTF_8));
    Runtime.getRuntime().halt(0);
  }
}
