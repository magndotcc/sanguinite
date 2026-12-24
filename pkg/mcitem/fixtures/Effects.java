// Records what vanilla 26.4.1's enchantment effects do (`EnchantmentHelper`).
//
// Compile together with Vanilla.java and Loot.java; run: Effects OUT_DIR. Writes effects.tsv. Floats and
// doubles are written as raw bits. Situations are `key=value` pairs split by `;` as in loot.tsv, with
// `rl` / `rt` / `ra` / `rd` the seeds of the level's, the victim's, the attacker's and the direct attacker's random.
//   item  situation stack ammo amount  -> durability ammo xp piercing repair ; next level int
//   with  situation stack              -> trident fishtime fishluck count spread crossbow spin ; next int
//   hit   situation stack              -> damage smash knockback armor ; next victim int
//   worn  situation                    -> protection immune drop mobxp ; next victim int
//   attr  stack slot                   -> attribute id amount op ..
//   mend  seed stacks                  -> slot ; next int
//   post  situation weapon loose       -> events ; weapon after ; next ints
//   tick / thrust / fired / block      -> the same
//   walk  situation boots steps        -> per step: modifiers on the two attributes ; damage of the boots
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.TagKey;
import net.minecraft.util.*;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.*;

public class Effects extends Loot {
  static PrintWriter out;
  static StringBuilder events = new StringBuilder();
  static Entity self, attacker, direct;
  static List<Holder.Reference<Enchantment>> all;
  static Arena arena;
  /** Another program's kind of entity. */
  static java.util.function.Supplier<Entity> other;

  static String b(float f) { return Integer.toString(Float.floatToRawIntBits(f)); }
  static String b(double f) { return Long.toString(Double.doubleToRawLongBits(f)); }

  static void note(Entity e, String text) {
    if (events.length() > 0) events.append(' ');
    events.append(e == self ? "T" : e == attacker ? "A" : e == direct ? "D" : "?").append(':').append(text);
  }

  static void ignite(Entity e, int ticks) { note(e, "ignite:" + ticks); }
  static boolean effect(Entity e, MobEffectInstance m) {
    note(e, "effect:" + BuiltInRegistries.MOB_EFFECT.getId(m.getEffect().value()) + ":" + m.getDuration() + ":" + m.getAmplifier());
    return true;
  }
  static boolean struck(Entity e, DamageSource s, float amount) {
    note(e, "hurt:" + access.lookupOrThrow(Registries.DAMAGE_TYPE).asHolderIdMap().getId(s.typeHolder()) + ":" + b(amount));
    return true;
  }
  static void shove(Entity e, Vec3 v) { note(e, "push:" + b(v.x) + ":" + b(v.y) + ":" + b(v.z)); }

  static class S extends Spider {
    S() { super(EntityTypes.SPIDER, arena); }
    @Override public void igniteForTicks(int s) { ignite(this, s); }
    @Override public boolean addEffect(MobEffectInstance m, Entity by) { return effect(this, m); }
    @Override public boolean hurtServer(ServerLevel l, DamageSource s, float a) { return struck(this, s, a); }
    @Override public void addDeltaMovement(Vec3 v) { shove(this, v); }
  }

  static class Z extends Zombie {
    Z() { super(EntityTypes.ZOMBIE, arena); }
    @Override public void igniteForTicks(int s) { ignite(this, s); }
    @Override public boolean addEffect(MobEffectInstance m, Entity by) { return effect(this, m); }
    @Override public boolean hurtServer(ServerLevel l, DamageSource s, float a) { return struck(this, s, a); }
    @Override public void addDeltaMovement(Vec3 v) { shove(this, v); }
  }

  static class Q extends Pig {
    Q() { super(EntityTypes.PIG, arena); }
    @Override public void igniteForTicks(int s) { ignite(this, s); }
    @Override public boolean addEffect(MobEffectInstance m, Entity by) { return effect(this, m); }
    @Override public boolean hurtServer(ServerLevel l, DamageSource s, float a) { return struck(this, s, a); }
    @Override public void addDeltaMovement(Vec3 v) { shove(this, v); }
  }

  static class P extends FakePlayer {
    static P of() throws Exception {
      P p = blank(P.class);
      FakePlayer f = FakePlayer.make(arena, l -> {}, s -> 0, 1);
      for (Class<?> c = FakePlayer.class; c != Object.class; c = c.getSuperclass())
        for (java.lang.reflect.Field x : c.getDeclaredFields())
          if (!java.lang.reflect.Modifier.isStatic(x.getModifiers()) && !x.getType().isPrimitive()) {
            Object v = Vanilla.get(f, x.getName());
            if (v != null) Vanilla.set(p, x.getName(), v);
          }
      EntityEquipment q = new net.minecraft.world.entity.player.PlayerEquipment(p);
      Vanilla.set(p, "equipment", q);
      Vanilla.set(p, "inventory", new net.minecraft.world.entity.player.Inventory(p, q));
      Vanilla.set(p, "foodData", new net.minecraft.world.food.FoodData());
      Vanilla.set(p, "lastKnownClientMovement", Vec3.ZERO);
      Vanilla.set(p, "deltaMovement", Vec3.ZERO);
      Vanilla.set(p, "chunkPosition", new ChunkPos(0, 0));
      Vanilla.set(p, "levelCallback", net.minecraft.world.level.entity.EntityInLevelCallback.NULL);
      Vanilla.set(p, "dimensions", EntityTypes.PLAYER.getDimensions());
      p.kind = GameType.SURVIVAL;
      p.setId(5);
      p.connection = blank(Quiet.class);
      Vanilla.set(p, "attributes", new AttributeMap(net.minecraft.world.entity.player.Player.createAttributes().build()));
      Vanilla.set(p, "mainSupportingBlockPos", Optional.empty());
      return p;
    }
    GameType kind = GameType.SURVIVAL;
    @Override public GameType gameMode() { return kind; }
    @Override public void igniteForTicks(int s) { ignite(this, s); }
    @Override public boolean addEffect(MobEffectInstance m, Entity by) { return effect(this, m); }
    @Override public boolean hurtServer(ServerLevel l, DamageSource s, float a) { return struck(this, s, a); }
    @Override public void addDeltaMovement(Vec3 v) { shove(this, v); }
    @Override public void causeFoodExhaustion(float a) { note(this, "exhaust:" + b(a)); }
    @Override public boolean isAutoSpinAttack() { return false; }
    @Override public boolean isTransmittingWaypoint() { return false; }
    @Override public boolean isFallFlying() { return gliding; }
    @Override public boolean isSilent() { return false; }
    @Override public boolean isBaby() { return false; }
    @Override public boolean isInWater() { return wet; }
    boolean gliding, wet;
  }

  static class Quiet extends FakeConn {
    @Override public void send(net.minecraft.network.protocol.Packet<?> p) {}
  }

  static class Arena extends World {
    boolean sky, thunder, rain;
    int layout;
    List<BlockState> ground;

    static Arena of(World from) {
      Arena w = blank(Arena.class);
      for (Class<?> c = World.class; c != Object.class; c = c.getSuperclass())
        for (java.lang.reflect.Field x : c.getDeclaredFields())
          if (!java.lang.reflect.Modifier.isStatic(x.getModifiers()) && !x.getType().isPrimitive()) {
            Object v = Vanilla.get(from, x.getName());
            if (v != null) Vanilla.set(w, x.getName(), v);
          }
      w.ground = List.of(Blocks.WATER.defaultBlockState(), Blocks.WATER.defaultBlockState(), Blocks.WATER.defaultBlockState(), Blocks.AIR.defaultBlockState(),
          Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3), Blocks.STONE.defaultBlockState(), Blocks.KELP.defaultBlockState());
      return w;
    }

    /** Below the entity's block: a mix that depends on the place; above it: mostly air. */
    @Override public BlockState getBlockState(BlockPos p) {
      if (p.equals(AT)) return block;
      if (p.equals(AT.below()) && down != null) return down;
      int h = Math.floorMod((p.getX() - AT.getX()) * 31 + (p.getZ() - AT.getZ()) * 17 + layout, 7);
      if (p.getY() < AT.getY()) return ground.get(h);
      return h == 6 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }
    @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
    @Override public boolean canSeeSky(BlockPos p) { return sky; }
    @Override public boolean isThundering() { return thunder; }
    @Override public boolean isRaining() { return rain; }
    @Override public boolean setBlock(BlockPos p, BlockState s, int flags, int limit) {
      note(self, "block:" + (p.getX() - AT.getX()) + ":" + (p.getY() - AT.getY()) + ":" + (p.getZ() - AT.getZ()) + ":" + Block.getId(s));
      return true;
    }
    @Override public boolean isUnobstructed(Entity e, net.minecraft.world.phys.shapes.VoxelShape s) { return true; }
    @Override public void playSeededSound(Entity except, double x, double y, double z, Holder<SoundEvent> s, SoundSource c, float v, float p, long seed) {
      note(at(x, y, z), "sound:" + s.value().location().getPath() + ":" + b(v) + ":" + b(p));
    }
    @Override public boolean addFreshEntity(Entity e) {
      last = e;
      note(self, "summon:" + BuiltInRegistries.ENTITY_TYPE.getId(e.getType()));
      return true;
    }
    @Override public void explode(Entity source, DamageSource d, ExplosionDamageCalculator k, double x, double y, double z, float radius, boolean fire,
        Level.ExplosionInteraction how, ParticleOptions small, ParticleOptions large, WeightedList<net.minecraft.core.particles.ExplosionParticleInfo> parts, Holder<SoundEvent> sound) {
      note(at(x, y, z), "explode:" + b(radius) + ":" + b(k.getKnockbackMultiplier(self)) + ":" + how.getSerializedName() + ":" + sound.value().location().getPath()
          + ":" + BuiltInRegistries.PARTICLE_TYPE.getKey(small.getType()).getPath() + ":" + BuiltInRegistries.PARTICLE_TYPE.getKey(large.getType()).getPath());
    }
    @Override public <T extends ParticleOptions> int sendParticles(T t, double x, double y, double z, int n, double dx, double dy, double dz, double speed) {
      note(self, "particle:" + BuiltInRegistries.PARTICLE_TYPE.getKey(t.getType()).getPath() + ":" + b(x) + ":" + b(y) + ":" + b(z) + ":" + b(dx) + ":" + b(dy) + ":" + b(dz) + ":" + b(speed));
      return 1;
    }
    Entity last;
    Entity at(double x, double y, double z) {
      for (Entity e : new Entity[] {self, attacker, direct}) if (e != null && e.getX() == x && e.getY() == y && e.getZ() == z) return e;
      return null;
    }
  }

  static ItemStack enchanted(List<Item> from, int many) {
    ItemStack s = new ItemStack(pick(from));
    for (int k = 0; k < many; k++) {
      Holder<Enchantment> e = pick(all);
      if (r.nextInt(4) != 0 && !e.value().canEnchant(s)) continue;
      s.enchant(e, r.nextInt(8) == 0 ? 1 + r.nextInt(255) : 1 + r.nextInt(e.value().getMaxLevel()));
    }
    return s;
  }

  static ItemStack having(ItemStack s, String name) {
    var e = access.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(ResourceKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace(name)));
    s.enchant(e, 1 + r.nextInt(e.value().getMaxLevel() + (r.nextInt(5) == 0 ? 3 : 0)));
    return s;
  }

  static final List<Item> WEAPONS = List.of(Items.DIAMOND_SWORD, Items.NETHERITE_AXE, Items.TRIDENT, Items.MACE, Items.BOW, Items.CROSSBOW, Items.FISHING_ROD, Items.IRON_SPEAR, Items.DIAMOND_PICKAXE);
  static final Map<EquipmentSlot, List<Item>> ARMOR = Map.of(EquipmentSlot.HEAD, List.of(Items.DIAMOND_HELMET, Items.TURTLE_HELMET), EquipmentSlot.CHEST, List.of(Items.IRON_CHESTPLATE, Items.ELYTRA),
      EquipmentSlot.LEGS, List.of(Items.NETHERITE_LEGGINGS), EquipmentSlot.FEET, List.of(Items.GOLDEN_BOOTS), EquipmentSlot.OFFHAND, List.of(Items.SHIELD, Items.DIAMOND_SWORD));

  /** Puts an entity somewhere, with random features; describes it as loot.tsv does. */
  static Entity thing(String who, StringBuilder o, int kind, int place) throws Exception {
    Entity e = switch (kind) { case 0 -> new Z(); case 1 -> new S(); case 2 -> new Q(); case 3 -> P.of();
      case 4 -> EntityTypes.ARROW.create(arena, EntitySpawnReason.LOAD); case 6 -> other.get(); default -> EntityTypes.TRIDENT.create(arena, EntitySpawnReason.LOAD); };
    double x = AT.getX() + r.nextDouble(), y = AT.getY() + place * 10, z = AT.getZ() + r.nextDouble();
    if (e instanceof P p) { Vanilla.set(p, "position", new Vec3(x, y, z)); Vanilla.set(p, "blockPosition", BlockPos.containing(x, y, z)); }
    else e.setPos(x, y, z);
    if (e instanceof P p) Vanilla.set(p, "bb", new AABB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3));
    float yaw = r.nextFloat() * 720 - 360, pitch = r.nextFloat() * 180 - 90;
    e.setYRot(yaw);
    e.setXRot(pitch);
    boolean ground = r.nextInt(3) != 0;
    land(e, ground);
    Vec3 v = r.nextInt(4) == 0 ? Vec3.ZERO : new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5);
    if (e instanceof P p) Vanilla.set(p, "lastKnownClientMovement", v); else e.setDeltaMovement(v);
    double fall = r.nextInt(3) == 0 ? r.nextDouble() * 5 : 0;
    e.fallDistance = fall;
    e.tickCount = r.nextInt(12);
    long seed = r.nextLong();
    Vanilla.set(e, "random", new LegacyRandomSource(seed));
    o.append(';').append(who).append('=').append(BuiltInRegistries.ENTITY_TYPE.getId(e.getType())).append(",seed=").append(seed).append(",x=").append(b(x)).append(",y=").append(b(y)).append(",z=").append(b(z))
        .append(",yaw=").append(b(e.getYRot())).append(",pitch=").append(b(e.getXRot())).append(",ground=").append(e.onGround() ? 1 : 0).append(",vx=").append(b(v.x)).append(",vy=").append(b(v.y)).append(",vz=").append(b(v.z))
        .append(",fall=").append(b(fall)).append(",ticks=").append(e.tickCount);
    if (e instanceof P p) {
      if (r.nextInt(3) == 0) p.kind = GameType.CREATIVE;
      p.gliding = r.nextInt(4) == 0;
      p.wet = r.nextInt(4) == 0;
      int food = r.nextInt(21);
      p.getFoodData().setFoodLevel(food);
      Vanilla.set(p, "dimensions", EntityTypes.PLAYER.getDimensions());
      o.append(",mode=").append(p.kind.getId()).append(",glide=").append(p.gliding ? 1 : 0).append(",wet=").append(p.wet ? 1 : 0).append(",food=").append(food);
    }
    if (!(e instanceof LivingEntity)) o.append(",dead=1");
    o.append(",w=").append(b(e.getBbWidth())).append(",h=").append(b(e.getBbHeight()));
    if (r.nextInt(5) == 0 && kind < 4) {
      Entity ride = EntityTypes.PIG.create(arena, EntitySpawnReason.LOAD);
      Vanilla.set(e, "vehicle", ride);
      if (e instanceof P) ride.setDeltaMovement(v);
      o.append(",ride=").append(BuiltInRegistries.ENTITY_TYPE.getId(ride.getType()));
    }
    o.append(",floor=").append(Block.getId(arena.getBlockState(e.getBlockPosBelowThatAffectsMyMovement())));
    return e;
  }

  static void land(Entity e, boolean ground) throws Exception {
    java.lang.reflect.Field f = Entity.class.getDeclaredField("onGround");
    f.setAccessible(true);
    f.setBoolean(e, ground);
  }

  static void dress(Entity e, StringBuilder o, ItemStack weapon) {
    LivingEntity l = (LivingEntity) e;
    StringBuilder g = new StringBuilder();
    for (EquipmentSlot s : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.OFFHAND)) {
      ItemStack x = s == EquipmentSlot.MAINHAND ? weapon : r.nextInt(3) == 0 ? ItemStack.EMPTY : enchanted(ARMOR.get(s), r.nextInt(4));
      ((EntityEquipment) Vanilla.get(l, "equipment")).set(s, x);
      if (e instanceof P p && s == EquipmentSlot.MAINHAND) p.getInventory().setItem(0, x);
      g.append(g.length() > 0 ? "|" : "").append(hex(x));
    }
    o.append(",gear=").append(g);
  }

  static void weather(StringBuilder o) {
    arena.sky = r.nextInt(3) != 0;
    arena.thunder = r.nextInt(3) != 0;
    arena.rain = arena.thunder || r.nextBoolean();
    arena.layout = r.nextInt(1000);
    arena.block = Blocks.AIR.defaultBlockState();
    arena.down = pick(List.of(Blocks.STONE, Blocks.SOUL_SAND, Blocks.SOUL_SAND, Blocks.SOUL_SOIL)).defaultBlockState();
    long seed = r.nextLong();
    arena.rand = new LegacyRandomSource(seed);
    o.append("rl=").append(seed).append(";sky=").append(arena.sky ? 1 : 0).append(";storm=").append(arena.thunder ? 1 : 0).append(";rain=").append(arena.rain ? 1 : 0)
        .append(";layout=").append(arena.layout).append(";down=").append(Block.getId(arena.down));
  }

  static final List<ResourceKey<DamageType>> KINDS = List.of(DamageTypes.PLAYER_ATTACK, DamageTypes.MOB_ATTACK, DamageTypes.ARROW, DamageTypes.TRIDENT, DamageTypes.FALL, DamageTypes.HOT_FLOOR, DamageTypes.CAMPFIRE,
      DamageTypes.PLAYER_EXPLOSION, DamageTypes.LAVA, DamageTypes.FELL_OUT_OF_WORLD, DamageTypes.MACE_SMASH, DamageTypes.FIREBALL);

  /** A hit on `self`; `weapon` is in the attacker's main hand when there is one. */
  static DamageSource blow(StringBuilder o, ItemStack weapon, boolean shot) throws Exception {
    attacker = direct = null;
    if (r.nextInt(6) != 0) {
      attacker = thing("by", o, r.nextInt(3) == 0 ? 0 : 3, 1);
      dress(attacker, o, weapon);
      direct = attacker;
    }
    if (shot || r.nextInt(5) == 0) direct = thing("shot", o, r.nextInt(2) == 0 ? 4 : 5, 2);
    else if (attacker != null) o.append(";melee=1");
    var types = access.lookupOrThrow(Registries.DAMAGE_TYPE);
    Holder<DamageType> kind = r.nextInt(4) == 0 ? types.asHolderIdMap().byId(r.nextInt(types.size())) : types.getOrThrow(pick(KINDS));
    DamageSource d = new DamageSource(kind, direct, attacker);
    o.append(";damage=").append(types.asHolderIdMap().getId(kind)).append(";direct=").append(d.isDirect() ? 1 : 0);
    return d;
  }

  static int next(Entity e) { return e == null ? 0 : e.getRandom().nextInt(); }

  static void line(Object... f) { out.println(Arrays.stream(f).map(String::valueOf).collect(Collectors.joining("\t"))); }

  static String gear(Entity e) {
    if (!(e instanceof LivingEntity l)) return "";
    StringBuilder g = new StringBuilder();
    for (EquipmentSlot s : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.OFFHAND))
      g.append(g.length() > 0 ? "|" : "").append(hex(((EntityEquipment) Vanilla.get(l, "equipment")).get(s)));
    return g.toString();
  }

  static String after() { return arena.rand.nextInt() + "," + next(self) + "," + next(attacker == self ? null : attacker) + "," + next(direct == attacker ? null : direct); }

  static void numbers() throws Exception {
    List<Item> ammo = List.of(Items.ARROW, Items.TIPPED_ARROW, Items.SPECTRAL_ARROW, Items.FIREWORK_ROCKET);
    for (int n = 0; n < 1500; n++) {
      StringBuilder o = new StringBuilder();
      weather(o);
      List<Item> any = r.nextInt(3) == 0 ? pick(List.copyOf(ARMOR.values())) : WEAPONS;
      ItemStack s = enchanted(any, r.nextInt(4));
      if (r.nextInt(2) == 0) having(s, pick(List.of("unbreaking", "infinity", "silk_touch", "mending", "piercing")));
      ItemStack a = new ItemStack(pick(ammo));
      int many = n % 10 == 0 ? r.nextInt(3000) : r.nextInt(12);
      String res = EnchantmentHelper.processDurabilityChange(arena, s, many) + "," + EnchantmentHelper.processAmmoUse(arena, s, a, many) + "," + EnchantmentHelper.processBlockExperience(arena, s, many)
          + "," + EnchantmentHelper.getPiercingCount(arena, s, a) + "," + EnchantmentHelper.modifyDurabilityToRepairFromXp(arena, s, many);
      line("item", o, hex(s), hex(a), many, res, arena.rand.nextInt());
    }
    for (int n = 0; n < 800; n++) {
      StringBuilder o = new StringBuilder();
      weather(o);
      self = thing("this", o, r.nextInt(4), 0);
      attacker = direct = null;
      ItemStack s = enchanted(WEAPONS, r.nextInt(4));
      if (r.nextInt(2) == 0) having(s, pick(List.of("loyalty", "lure", "luck_of_the_sea", "multishot", "quick_charge", "riptide")));
      LivingEntity l = (LivingEntity) self;
      String res = EnchantmentHelper.getTridentReturnToOwnerAcceleration(arena, s, self) + "," + b(EnchantmentHelper.getFishingTimeReduction(arena, s, self)) + "," + EnchantmentHelper.getFishingLuckBonus(arena, s, self)
          + "," + EnchantmentHelper.processProjectileCount(arena, s, self, 1) + "," + b(EnchantmentHelper.processProjectileSpread(arena, s, self, 1.5F)) + "," + b(EnchantmentHelper.modifyCrossbowChargingTime(s, l, 1.25F))
          + "," + b(EnchantmentHelper.getTridentSpinAttackStrength(s, l));
      line("with", o, hex(s), res, after());
      String loading = EnchantmentHelper.pickHighestLevel(s, EnchantmentEffectComponents.CROSSBOW_CHARGING_SOUNDS).map(x -> x.start().get().value().location() + "," + x.end().get().value().location()).orElse("");
      String spin = EnchantmentHelper.pickHighestLevel(s, EnchantmentEffectComponents.TRIDENT_SOUND).map(x -> x.value().location().toString()).orElse("");
      line("ask", hex(s), loading, spin, EnchantmentHelper.has(s, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP) ? 1 : 0, EnchantmentHelper.has(s, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE) ? 1 : 0);
    }
    for (int n = 0; n < 2500; n++) {
      StringBuilder o = new StringBuilder();
      weather(o);
      self = thing("this", o, r.nextInt(4), 0);
      dress(self, o, enchanted(WEAPONS, 1));
      ItemStack s = enchanted(WEAPONS, r.nextInt(5));
      DamageSource d = blow(o, s, false);
      float v = r.nextFloat() * 10;
      line("hit", o, hex(s), b(v), b(EnchantmentHelper.modifyDamage(arena, s, self, d, v)) + "," + b(EnchantmentHelper.modifyFallBasedDamage(arena, s, self, d, v)) + ","
          + b(EnchantmentHelper.modifyKnockback(arena, s, self, d, v)) + "," + b(EnchantmentHelper.modifyArmorEffectiveness(arena, s, self, d, v)), after());
      if (attacker == null || attacker instanceof LivingEntity) {
        self.getRandom().setSeed(n);
        arena.rand.setSeed(n);
        line("worn", o, n, b(v), b(EnchantmentHelper.getDamageProtection(arena, (LivingEntity) self, d)) + "," + (EnchantmentHelper.isImmuneToDamage(arena, (LivingEntity) self, d) ? 1 : 0) + ","
            + b(EnchantmentHelper.processEquipmentDropChance(arena, (LivingEntity) self, d, 0.085F)) + "," + EnchantmentHelper.processMobExperience(arena, attacker, self, 7), arena.rand.nextInt() + "," + next(self));
      }
    }
    for (int n = 0; n < 1200; n++) {
      EquipmentSlot slot = pick(List.of(EquipmentSlot.values()));
      ItemStack s = enchanted(ARMOR.getOrDefault(slot, WEAPONS), 1 + r.nextInt(5));
      if (n % 3 == 0) having(s, pick(List.of("efficiency", "swift_sneak", "depth_strider", "sweeping_edge", "blast_protection", "fire_protection")));
      StringBuilder x = new StringBuilder();
      EnchantmentHelper.forEachModifier(s, slot, (a, m) -> x.append(x.length() > 0 ? " " : "").append(BuiltInRegistries.ATTRIBUTE.getId(a.value())).append(',').append(m.id()).append(',').append(b(m.amount())).append(',').append(m.operation().id()));
      line("attr", hex(s), slot.getSerializedName(), x);
    }
    for (int n = 0; n < 600; n++) {
      StringBuilder o = new StringBuilder();
      weather(o);
      self = thing("this", o, 3, 0);
      attacker = direct = null;
      StringBuilder g = new StringBuilder();
      for (EquipmentSlot s : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.OFFHAND)) {
        ItemStack x = r.nextInt(3) == 0 ? ItemStack.EMPTY : enchanted(ARMOR.getOrDefault(s, WEAPONS), r.nextInt(2));
        if (!x.isEmpty() && r.nextInt(3) != 0) having(x, "mending");
        if (!x.isEmpty() && r.nextInt(2) != 0) x.setDamageValue(3);
        ((EntityEquipment) Vanilla.get(self, "equipment")).set(s, x);
        if (s == EquipmentSlot.MAINHAND) ((P) self).getInventory().setItem(0, x);
        g.append(g.length() > 0 ? "|" : "").append(hex(x));
      }
      o.append(",gear=").append(g);
      var got = EnchantmentHelper.getRandomItemWith(EnchantmentEffectComponents.REPAIR_WITH_XP, (LivingEntity) self, ItemStack::isDamaged);
      line("mend", o, got.map(x -> x.inSlot().getSerializedName()).orElse(""), after());
    }
  }

  static void deeds() throws Exception {
    List<String> strikes = List.of("fire_aspect", "bane_of_arthropods", "channeling", "wind_burst", "unbreaking", "thorns");
    for (int n = 0; n < 4000; n++) {
      StringBuilder o = new StringBuilder();
      weather(o);
      self = thing("this", o, r.nextInt(4), 0);
      dress(self, o, enchanted(WEAPONS, 1));
      ItemStack s = having(enchanted(WEAPONS, r.nextInt(3)), pick(strikes));
      if (r.nextBoolean()) having(s, pick(strikes));
      if (n % 5 == 0) {
        ItemStack chest = having(having(new ItemStack(Items.IRON_CHESTPLATE), "thorns"), "unbreaking");
        ((EntityEquipment) Vanilla.get(self, "equipment")).set(EquipmentSlot.CHEST, chest);
        o.append(",chest=").append(hex(chest));
      }
      DamageSource d = blow(o, s, n % 3 == 0);
      boolean loose = attacker == null && r.nextBoolean();
      events.setLength(0);
      String before = hex(s);
      EnchantmentHelper.doPostAttackEffectsWithItemSourceOnBreak(arena, self, d, s, loose ? x -> {} : null);
      line("post", o, before, loose ? 1 : 0, events, hex(s), gear(self), after());
    }
    for (int n = 0; n < 5000; n++) {
      StringBuilder o = new StringBuilder();
      weather(o);
      int kind = n % 5;
      self = thing("this", o, kind == 2 || kind == 3 ? 4 + r.nextInt(2) : r.nextInt(4) == 0 ? r.nextInt(3) : 3, 0);
      attacker = direct = null;
      ItemStack s = having(having(enchanted(WEAPONS, r.nextInt(3)), pick(List.of("lunge", "flame", "channeling"))), "unbreaking");
      events.setLength(0);
      String before = hex(s);
      if (kind == 0 || kind == 1) {
        if (kind == 0) s = having(new ItemStack(Items.IRON_SPEAR), "lunge");
        dress(self, o, s);
        ItemStack feet = having(having(new ItemStack(Items.GOLDEN_BOOTS), "soul_speed"), "unbreaking");
        ((EntityEquipment) Vanilla.get(self, "equipment")).set(EquipmentSlot.FEET, feet);
        o.append(",feet=").append(hex(feet));
        before = hex(s);
        if (kind == 0) {
          EnchantmentHelper.doPostPiercingAttackEffects(arena, (LivingEntity) self);
          line("thrust", o, before, events, hex(s), gear(self), after());
        } else {
          EnchantmentHelper.tickEffects(arena, (LivingEntity) self);
          line("tick", o, before, events, hex(s), gear(self), after());
        }
      } else if (kind == 2) {
        attacker = thing("by", o, 3, 1);
        ((Projectile) self).setOwner(attacker);
        EnchantmentHelper.onProjectileSpawned(arena, s, (Projectile) self, x -> {});
        if (self.getRemainingFireTicks() > 0) ignite(self, self.getRemainingFireTicks());
        line("fired", o, before, events, hex(s), "", after());
      } else {
        attacker = thing("by", o, 3, 1);
        arena.block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(pick(List.of("lightning_rod", "lightning_rod", "stone")))).defaultBlockState();
        o.append(";state=").append(Block.getId(arena.block));
        EnchantmentHelper.onHitBlock(arena, s, (LivingEntity) attacker, self, null, self.position(), arena.block, x -> {});
        line("block", o, before, events, hex(s), "", after());
      }
    }
  }

  static String modifiers(LivingEntity e) {
    StringBuilder x = new StringBuilder();
    for (Holder<Attribute> a : List.of(Attributes.MOVEMENT_SPEED, Attributes.MOVEMENT_EFFICIENCY)) {
      e.getAttribute(a).getModifiers().stream().filter(m -> m.id().getPath().startsWith("enchantment.")).forEach(
          m -> x.append(x.length() > 0 ? "|" : "").append(BuiltInRegistries.ATTRIBUTE.getId(a.value())).append(',').append(m.id()).append(',').append(b(m.amount())).append(',').append(m.operation().id()));
    }
    return x.toString();
  }

  static void walks() throws Exception {
    for (int n = 0; n < 500; n++) {
      StringBuilder o = new StringBuilder();
      weather(o);
      self = thing("this", o, 0, 0);
      attacker = direct = null;
      LivingEntity e = (LivingEntity) self;
      ItemStack s = new ItemStack(Items.GOLDEN_BOOTS);
      int which = r.nextInt(3);
      if (which != 0) having(s, "soul_speed");
      if (which != 1) having(s, "frost_walker");
      if (r.nextBoolean()) having(s, "unbreaking");
      ((EntityEquipment) Vanilla.get(e, "equipment")).set(EquipmentSlot.FEET, s);
      o.append(",feet=").append(hex(s));
      StringBuilder steps = new StringBuilder(), res = new StringBuilder();
      for (int k = 0; k < 10; k++) {
        boolean ground = r.nextInt(3) != 0;
        BlockState floor = pick(List.of(Blocks.STONE, Blocks.SOUL_SAND, Blocks.SOUL_SAND, Blocks.WATER)).defaultBlockState();
        land(e, ground);
        arena.down = floor;
        boolean stop = r.nextInt(6) == 0;
        events.setLength(0);
        if (stop) EnchantmentHelper.stopLocationBasedEffects(s, e, EquipmentSlot.FEET);
        else EnchantmentHelper.runLocationChangedEffects(arena, e);
        steps.append(k > 0 ? "|" : "").append(ground ? 1 : 0).append(',').append(Block.getId(arena.getBlockState(e.getBlockPosBelowThatAffectsMyMovement()))).append(',').append(stop ? 1 : 0).append(',').append(Block.getId(floor));
        res.append(k > 0 ? "/" : "").append(events).append('#').append(modifiers(e)).append('#').append(s.getDamageValue());
      }
      line("walk", o, hex(s), steps, res, after());
    }
  }

  public static void main(String[] args) throws Exception {
    load();
    world = World.make();
    Vanilla.set(world, "environmentAttributes", net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build());
    arena = Arena.of(world);
    arena.biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
    arena.block = arena.up = arena.down = Blocks.AIR.defaultBlockState();
    all = access.lookupOrThrow(Registries.ENCHANTMENT).listElements().toList();
    try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "effects.tsv")))) {
      out = w;
      numbers();
      deeds();
      walks();
    }
    System.err.println("done");
  }
}
