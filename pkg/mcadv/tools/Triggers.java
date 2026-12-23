// Records which criteria vanilla's triggers find met, for ../trigger_tests.blood: random conditions on random
// happenings. The world, the player and the entities are empty shells, as in Record.java.
// usage: Triggers OUT_DIR SEED
// triggers.jsonl: {"t": trigger, "criteria": [conditions, ..], "events": [{what the trigger was told, "met": ["0101..", ..]}]}
import com.google.gson.*;
import com.mojang.serialization.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.*;
import net.minecraft.advancements.*;
import net.minecraft.advancements.triggers.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class Triggers extends Record {
  // Entities of any type: only the class matters where vanilla asks for one.
  static class Beast extends Pig { Beast() { super(null, null); } }
  static class Dead extends Zombie { Dead() { super((EntityType<? extends Zombie>) null, null); } }
  static class Trader extends Villager { Trader() { super(null, null); } }
  static class Bolt extends LightningBolt { Bolt() { super(null, null); } }
  static class Drop extends ItemEntity { ItemStack held; Drop() { super(null, null); } @Override public ItemStack getItem() { return held; } }
  static class Hook extends FishingHook { Entity in; Hook() { super((EntityType<? extends FishingHook>) null, null); } @Override public Entity getHookedIn() { return in; } }
  static class World extends ServerLevel {
    BlockState state; BlockEntity entity; ResourceKey<Level> name; MinecraftServer home;
    World() { super(null, null, null, null, null, null, null, false); }
    @Override public BlockState getBlockState(BlockPos p) { return state; }
    @Override public BlockEntity getBlockEntity(BlockPos p) { return entity; }
    @Override public boolean isLoaded(BlockPos p) { return true; }
    @Override public ResourceKey<Level> dimension() { return name; }
    @Override public MinecraftServer getServer() { return home; }
    @Override public RegistryAccess registryAccess() { return access; }
    @Override public net.minecraft.util.RandomSource getRandom() { return net.minecraft.util.RandomSource.create(5); }
  }
  static class Hero extends ServerPlayer {
    World at; Seen seen; Map<Holder<MobEffect>, MobEffectInstance> effects;
    Hero() { super(null, null, null, null); }
    @Override public ServerLevel level() { return at; }
    @Override public PlayerAdvancements getAdvancements() { return seen; }
    @Override public Map<Holder<MobEffect>, MobEffectInstance> getActiveEffectsMap() { return effects; }
  }
  static class Seen extends PlayerAdvancements {
    Map<TriggerInstanceKey, CriterionTriggerInstance> waiting; Set<String> met;
    Seen() { super(null, null, null, null, null); }
    @Override public <T extends CriterionTriggerInstance> Map<TriggerInstanceKey, T> getTriggerMapForType(CriterionTrigger<T> t) { return (Map<TriggerInstanceKey, T>) (Map<?, ?>) waiting; }
    @Override public boolean award(AdvancementHolder h, String c) { met.add(c); return true; }
  }
  static World world;
  static Hero hero;

  static final List<String> KINDS = List.of("pig", "zombie", "skeleton", "villager", "player", "arrow");
  static final List<String> ITEMS = List.of("stick", "stone", "oak_log", "birch_log", "diamond_sword", "iron_pickaxe", "bow", "potion");
  static final List<String> BLOCKS = List.of("stone", "honey_block", "bee_nest", "beehive", "barrel", "redstone_lamp", "campfire");
  static boolean yes(int n) { return r.nextInt(n) == 0; }
  static String q(String s) { return "\"" + s + "\""; }
  static double spot() { return (r.nextInt(33) - 16) / 2.0; }
  static String range(double lo, double hi, boolean whole) {
    double a = lo + r.nextDouble() * (hi - lo), b = lo + r.nextDouble() * (hi - lo);
    if (whole) { a = Math.round(a); b = Math.round(b); } else { a = Math.round(a * 4) / 4.0; b = Math.round(b * 4) / 4.0; }
    String x = whole ? "" + (int) Math.min(a, b) : "" + Math.min(a, b), y = whole ? "" + (int) Math.max(a, b) : "" + Math.max(a, b);
    return switch (r.nextInt(5)) { case 0 -> x; case 1, 2 -> "{\"min\":" + x + "}"; case 3 -> "{\"max\":" + y + "}"; default -> "{\"min\":" + x + ",\"max\":" + y + "}"; };
  }
  static String some(int one, String... f) {
    StringJoiner j = new StringJoiner(",", "{", "}");
    for (int i = 0; i < f.length; i += 2) if (r.nextInt(one) == 0) j.add(q(f[i]) + ":" + f[i + 1]);
    return j.toString();
  }
  static String set(List<String> of, String... tags) {
    if (yes(4)) return q("#" + pick(List.of(tags)));
    if (yes(2)) return q(pick(of));
    return "[" + q(pick(of)) + "," + q(pick(of)) + "," + q(pick(of)) + "]";
  }
  static String distance() { return some(3, "x", range(0, 12, false), "y", range(0, 12, false), "z", range(0, 12, false), "horizontal", range(0, 16, false), "absolute", range(2, 20, false)); }
  static String entity() { return some(2, "entity_type", set(KINDS, "skeletons", "zombies", "arrows"), "distance", some(2, "absolute", range(2, 20, false), "x", range(0, 12, false))); }
  static String who() {
    return switch (r.nextInt(12)) {
      case 0 -> "{\"type\":\"killed_by_player\"}";
      case 1 -> "{\"type\":\"random_chance\",\"chance\":" + r.nextInt(2) + "}";
      case 2 -> "{\"type\":\"inverted\",\"term\":" + who() + "}";
      case 3 -> "{\"type\":\"" + (r.nextBoolean() ? "any_of" : "all_of") + "\",\"terms\":[" + who() + "," + who() + "]}";
      case 4, 5 -> "{\"type\":\"location_check\",\"predicate\":{\"position\":" + some(2, "x", range(-8, 8, false), "y", range(-8, 8, false)) + "}" + (yes(2) ? ",\"offsetY\":" + (r.nextInt(5) - 2) : "") + "}";
      default -> "{\"type\":\"entity_properties\",\"entity\":\"this\",\"predicate\":" + entity() + "}";
    };
  }
  static String place(boolean bare) {
    return switch (r.nextInt(8)) {
      case 0 -> who();
      case 1, 2 -> bare ? who() : "{\"type\":\"match_tool\",\"predicate\":" + item() + "}";
      case 3 -> "{\"type\":\"all_of\",\"terms\":[" + place(bare) + "," + place(bare) + "]}";
      case 4 -> bare ? who() : "{\"type\":\"match_block\",\"predicate\":" + (yes(2) ? "{\"nbt\":\"{CustomName:\\\"x\\\"}\"}" : "{\"components\":{\"custom_name\":\"x\"}}") + "}";
      default -> "{\"type\":\"match_block\",\"predicate\":" + some(2, "blocks", set(BLOCKS, "beehives", "campfires"), "state", state()) + "}";
    };
  }
  static String state() { return some(2, "lit", q(yes(2) ? "true" : "false"), "honey_level", yes(2) ? q("" + r.nextInt(6)) : "{\"min\":\"" + r.nextInt(6) + "\"}"); }
  static String item() { return some(2, "items", set(ITEMS, "logs", "swords"), "count", range(1, 8, true), "components", yes(3) ? "{\"custom_name\":\"x\"}" : "{}"); }
  static String many(int least, int most, java.util.function.Supplier<String> of) {
    StringJoiner j = new StringJoiner(",", "[", "]");
    for (int i = least + r.nextInt(most - least + 1); i > 0; i--) j.add(of.get());
    return j.toString();
  }
  static String blow() { return some(2, "tags", many(1, 2, () -> "{\"id\":\"#" + pick(List.of("is_fire", "is_projectile", "is_explosion")) + "\",\"expected\":" + yes(2) + "}"), "direct_entity", entity(), "source_entity", entity(), "is_direct", "" + yes(2)); }
  static String hit() { return some(2, "dealt", range(0, 10, false), "taken", range(0, 10, false), "source_entity", entity(), "blocked", "" + yes(2), "type", blow()); }
  static List<String> recipes, tables;
  static final List<String> WORLDS = List.of("overworld", "the_nether", "the_end");

  // Conditions for a trigger. Fields that are always needed stand first, with `!`.
  static String conditions(String t) {
    List<String> f = new ArrayList<>(switch (t) {
      case "location", "slept_in_bed", "tick", "hero_of_the_village", "voluntary_exile", "avoid_vibration", "started_riding" -> List.<String>of();
      case "player_killed_entity", "entity_killed_player", "kill_mob_near_sculk_catalyst" -> List.of("entity", who(), "killing_blow", blow());
      case "enter_block", "slide_down_block" -> List.of("blocks", set(BLOCKS, "beehives", "campfires"), "state", state());
      case "inventory_changed" -> List.of("slots", some(2, "occupied", range(0, 9, true), "full", range(0, 4, true), "empty", range(0, 9, true)), "items", yes(2) ? many(1, 1, Triggers::item) : many(0, 3, Triggers::item));
      case "recipe_unlocked" -> List.of("!recipes", many(0, 3, () -> q(pick(recipes))));
      case "recipe_crafted", "crafter_recipe_crafted" -> List.of("!recipes", yes(2) ? q(pick(recipes)) : many(1, 4, () -> q(pick(recipes))), "ingredients", many(0, 3, Triggers::item));
      case "player_hurt_entity" -> List.of("entity", who(), "damage", hit());
      case "entity_hurt_player" -> List.of("damage", hit());
      case "enchanted_item" -> List.of("item", item(), "levels", range(1, 30, true));
      case "filled_bucket", "consume_item", "used_totem", "shot_crossbow", "using_item" -> List.of("item", item());
      case "brewed_potion" -> List.of("potion", some(2, "potions", set(List.of("swiftness", "poison", "water"), "tradeable"), "effects", some(2, "contains", many(1, 1, Triggers::effects), "size", range(0, 3, true), "count", "[{\"test\":" + effects() + ",\"count\":" + range(0, 2, true) + "}]")));
      case "construct_beacon" -> List.of("level", range(0, 4, true));
      case "used_ender_eye" -> List.of("distance", range(0, 20, false));
      case "summoned_entity", "tame_animal" -> List.of("entity", who());
      case "bred_animals" -> List.of("parent", who(), "partner", who(), "child", who());
      case "cured_zombie_villager" -> List.of("zombie", who(), "villager", who());
      case "villager_trade" -> List.of("villager", who(), "item", item());
      case "item_durability_changed" -> List.of("item", item(), "durability", range(0, 1600, true), "delta", range(-20, 20, true));
      case "levitation" -> List.of("distance", distance(), "duration", range(0, 60, true));
      case "changed_dimension" -> List.of("from", q(pick(WORLDS)), "to", q(pick(WORLDS)));
      case "placed_block", "item_used_on_block", "allay_drop_item_on_block", "any_block_use" -> List.of("location", place(false));
      case "default_block_use" -> List.of("location", place(true));
      case "effects_changed" -> List.of("effects", effects(), "source", who());
      case "nether_travel", "fall_from_height", "ride_entity_in_lava" -> List.of("start_position", start(), "distance", distance());
      case "fall_after_explosion" -> List.of("start_position", start(), "distance", distance(), "cause", who());
      case "fishing_rod_hooked" -> List.of("rod", item(), "entity", who(), "item", item());
      case "channeled_lightning" -> List.of("victims", many(0, 3, Triggers::who));
      case "spear_mobs" -> List.of("count", "" + (1 + r.nextInt(6)));
      case "killed_by_arrow" -> List.of("victims", many(0, 3, Triggers::who), "unique_entity_types", range(0, 3, true), "fired_from_weapon", item());
      case "bee_nest_destroyed" -> List.of("blocks", set(BLOCKS, "beehives", "campfires"), "state", state(), "item", item(), "num_bees_inside", range(0, 3, true));
      case "target_hit" -> List.of("signal_strength", range(0, 15, true), "projectile", who());
      case "player_generates_container_loot" -> List.of("!loot_tables", yes(2) ? q(pick(tables)) : many(0, 3, () -> q(pick(tables))));
      case "thrown_item_picked_up_by_entity", "thrown_item_picked_up_by_player", "player_interacted_with_entity", "player_sheared_equipment" -> List.of("item", item(), "entity", who());
      case "lightning_strike" -> List.of("lightning", who(), "bystander", who());
      default -> throw new IllegalStateException(t);
    });
    StringJoiner j = new StringJoiner(",", "{", "}");
    if (yes(f.isEmpty() ? 1 : 5)) j.add("\"player\":" + who());
    for (int i = 0; i < f.size(); i += 2) {
      boolean must = f.get(i).startsWith("!");
      if (must || !yes(3)) j.add(q(must ? f.get(i).substring(1) : f.get(i)) + ":" + f.get(i + 1));
    }
    return j.toString();
  }
  static String start() { return some(1, "position", some(2, "x", range(-8, 8, false), "y", range(-8, 8, false), "z", range(-8, 8, false))).replace("}}", yes(3) ? "},\"dimension\":" + q(pick(WORLDS)) + "}" : "}}"); }
  static String effects() { return some(2, "speed", effect(), "poison", effect()); }
  static String effect() { return some(3, "amplifier", range(0, 2, true), "duration", range(0, 200, true), "ambient", "" + yes(2), "visible", "" + yes(2)); }

  // What happens. Each gives itself to `o` in the form the tests read.
  static JsonObject o;
  static final Field TYPE, POSITION;
  static {
    try { TYPE = Entity.class.getDeclaredField("type"); POSITION = Entity.class.getDeclaredField("position"); } catch (Exception e) { throw new RuntimeException(e); }
  }
  static <T extends Entity> T entity(Class<T> c, String kind, double x, double y, double z) throws Exception {
    T e = make(c);
    UNSAFE.putObject(e, UNSAFE.objectFieldOffset(TYPE), BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(kind)));
    UNSAFE.putObject(e, UNSAFE.objectFieldOffset(POSITION), new Vec3(x, y, z));
    return e;
  }
  static JsonArray shown(Entity e) {
    JsonArray a = new JsonArray();
    a.add(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
    a.add(e.position().x); a.add(e.position().y); a.add(e.position().z);
    return a;
  }
  static <T extends Entity> T some(Class<T> c) throws Exception { return entity(c, pick(KINDS), spot(), spot(), spot()); }
  static <T extends Entity> T some(Class<T> c, String name) throws Exception { T e = some(c); o.add(name, shown(e)); return e; }
  static List<Entity> group(String name) throws Exception {
    List<Entity> l = new ArrayList<>();
    JsonArray a = new JsonArray();
    for (int i = r.nextInt(4); i > 0; i--) { Entity e = some(Beast.class); l.add(e); a.add(shown(e)); }
    o.add(name, a);
    return l;
  }
  static JsonElement shown(ItemStack s) { return ItemStack.OPTIONAL_CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE), s).getOrThrow(); }
  static ItemStack stack() {
    if (yes(8)) return ItemStack.EMPTY;
    ItemStack s = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(pick(ITEMS))));
    s.setCount(1 + r.nextInt(yes(3) ? s.getMaxStackSize() : Math.min(8, s.getMaxStackSize())));
    if (yes(4)) s.setCount(s.getMaxStackSize());
    if (yes(3)) s.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(yes(2) ? "x" : "y"));
    if (s.isDamageableItem() && yes(2)) s.setDamageValue(r.nextInt(s.getMaxDamage()));
    return s;
  }
  static ItemStack stack(String name) { ItemStack s = stack(); o.add(name, shown(s)); return s; }
  static List<ItemStack> stacks(String name, int most) {
    List<ItemStack> l = new ArrayList<>();
    JsonArray a = new JsonArray();
    for (int i = r.nextInt(most + 1); i > 0; i--) { ItemStack s = stack(); l.add(s); a.add(shown(s)); }
    o.add(name, a);
    return l;
  }
  static DamageSource damage() throws Exception {
    var all = access.lookupOrThrow(Registries.DAMAGE_TYPE).listElements().toList();
    var type = pick(all);
    Entity direct = yes(4) ? null : some(Beast.class), cause = direct == null || yes(3) ? direct : some(Beast.class);
    if (direct == null && yes(2)) cause = some(Beast.class);
    DamageSource s = new DamageSource(type, direct, cause);
    JsonObject b = new JsonObject();
    b.addProperty("type", type.key().identifier().toString());
    b.addProperty("is_direct", s.isDirect());
    if (s.getEntity() != null) b.add("attacker", shown(s.getEntity()));
    if (s.getDirectEntity() != null) b.add("direct", shown(s.getDirectEntity()));
    o.add("blow", b);
    return s;
  }
  static BlockState block() {
    BlockState s = pick(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(pick(BLOCKS))).getStateDefinition().getPossibleStates());
    o.addProperty("state", Block.getId(s));
    return s;
  }
  static int number(String name, int lo, int hi) { int n = lo + r.nextInt(hi - lo + 1); o.addProperty(name, n); return n; }
  static Vec3 point(String name) {
    Vec3 v = new Vec3(spot(), spot(), spot());
    JsonArray a = new JsonArray(); a.add(v.x); a.add(v.y); a.add(v.z);
    o.add(name, a);
    return v;
  }
  static BlockPos pos() {
    BlockPos p = new BlockPos(r.nextInt(17) - 8, r.nextInt(17) - 8, r.nextInt(17) - 8);
    JsonArray a = new JsonArray(); a.add(p.getX()); a.add(p.getY()); a.add(p.getZ());
    o.add("pos", a);
    return p;
  }
  static void ground() throws Exception {
    world.state = block();
    world.entity = null;
    if (world.state.is(Blocks.BARREL)) {
      BarrelBlockEntity b = new BarrelBlockEntity(new BlockPos(1, 2, 3), world.state);
      String name = pick(List.of("x", "y", ""));
      if (!name.isEmpty()) b.applyComponents(net.minecraft.core.component.DataComponentMap.EMPTY, net.minecraft.core.component.DataComponentPatch.builder().set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(name)).build());
      world.entity = b;
      var ops = access.createSerializationContext(JsonOps.INSTANCE);
      o.addProperty("data", b.saveWithFullMetadata(access).toString());
      var parts = net.minecraft.core.component.DataComponentPatch.builder();
      b.collectComponents().forEach(c -> parts.set((net.minecraft.core.component.TypedDataComponent) c));
      o.add("parts", net.minecraft.core.component.DataComponentPatch.CODEC.encodeStart(ops, parts.build()).getOrThrow());
    }
  }

  static void happen(String t, CriterionTrigger<?> g) throws Exception {
    switch (g) {
      case PlayerTrigger x -> x.trigger(hero);
      case StartRidingTrigger x -> x.trigger(hero);
      case KilledTrigger x -> x.trigger(hero, some(Beast.class, "entity"), damage());
      case EnterBlockTrigger x -> x.trigger(hero, block());
      case SlideDownBlockTrigger x -> x.trigger(hero, block());
      case InventoryChangeTrigger x -> {
        var all = stacks("slots", 9);
        var bag = new net.minecraft.world.entity.player.Inventory(hero, new EntityEquipment()) {
          @Override public int getContainerSize() { return all.size(); }
          @Override public ItemStack getItem(int i) { return all.get(i); }
        };
        ItemStack changed = !all.isEmpty() && !yes(4) ? pick(all) : stack();
        o.add("item", shown(changed));
        x.trigger(hero, bag, changed);
      }
      case RecipeUnlockedTrigger x -> { String n = pick(recipes); o.addProperty("name", n); x.trigger(hero, new net.minecraft.world.item.crafting.RecipeHolder<>(ResourceKey.create(Registries.RECIPE, Identifier.parse(n)), null)); }
      case RecipeCraftedTrigger x -> { String n = pick(recipes); o.addProperty("name", n); x.trigger(hero, ResourceKey.create(Registries.RECIPE, Identifier.parse(n)), stacks("slots", 4)); }
      case LootTableTrigger x -> { String n = pick(tables); o.addProperty("name", n); x.trigger(hero, ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(n))); }
      case PlayerHurtEntityTrigger x -> x.trigger(hero, some(Beast.class, "entity"), damage(), number("dealt", 0, 40) / 4f, number("taken", 0, 40) / 4f, number("blocked", 0, 1) == 1);
      case EntityHurtPlayerTrigger x -> x.trigger(hero, damage(), number("dealt", 0, 40) / 4f, number("taken", 0, 40) / 4f, number("blocked", 0, 1) == 1);
      case EnchantedItemTrigger x -> x.trigger(hero, stack("item"), number("n", 1, 30));
      case FilledBucketTrigger x -> x.trigger(hero, stack("item"));
      case ConsumeItemTrigger x -> x.trigger(hero, stack("item"));
      case UsedTotemTrigger x -> x.trigger(hero, stack("item"));
      case ShotCrossbowTrigger x -> x.trigger(hero, stack("item"));
      case UsingItemTrigger x -> x.trigger(hero, stack("item"));
      case BrewedPotionTrigger x -> {
        var potion = access.lookupOrThrow(Registries.POTION).getOrThrow(ResourceKey.create(Registries.POTION, Identifier.withDefaultNamespace(pick(List.of("swiftness", "poison", "water", "strong_swiftness")))));
        PotionContents p = new PotionContents(yes(5) ? Optional.empty() : Optional.of(potion), Optional.empty(), yes(2) ? List.of() : List.of(new MobEffectInstance(MobEffects.POISON, 1 + r.nextInt(200), r.nextInt(3), yes(2), yes(2))), Optional.empty());
        ItemStack s = new ItemStack(Items.POTION);
        s.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, p);
        o.add("item", shown(s));
        x.trigger(hero, p);
      }
      case ConstructBeaconTrigger x -> x.trigger(hero, number("n", 0, 4));
      case SpearMobsTrigger x -> x.trigger(hero, number("n", 0, 7));
      case UsedEnderEyeTrigger x -> x.trigger(hero, pos());
      case SummonedEntityTrigger x -> x.trigger(hero, some(Beast.class, "entity"));
      case TameAnimalTrigger x -> x.trigger(hero, some(Beast.class, "entity"));
      case BredAnimalsTrigger x -> x.trigger(hero, some(Beast.class, "entity"), some(Beast.class, "second"), yes(4) ? null : some(Beast.class, "third"));
      case CuredZombieVillagerTrigger x -> x.trigger(hero, some(Dead.class, "entity"), some(Trader.class, "second"));
      case TradeTrigger x -> x.trigger(hero, some(Trader.class, "entity"), stack("item"));
      case ItemDurabilityTrigger x -> x.trigger(hero, stack("item"), number("n", 0, 60));
      case LevitationTrigger x -> x.trigger(hero, point("start"), number("n", 0, 60));
      case ChangeDimensionTrigger x -> {
        String a = pick(WORLDS), b = pick(WORLDS);
        o.addProperty("from", "minecraft:" + a); o.addProperty("to", "minecraft:" + b);
        x.trigger(hero, ResourceKey.create(Registries.DIMENSION, Identifier.parse(a)), ResourceKey.create(Registries.DIMENSION, Identifier.parse(b)));
      }
      case DefaultBlockInteractionTrigger x -> { ground(); x.trigger(hero, pos()); }
      case AnyBlockInteractionTrigger x -> { ground(); x.trigger(hero, pos(), stack("item")); }
      case ItemUsedOnLocationTrigger x -> { ground(); x.trigger(hero, pos(), stack("item")); }
      case EffectsChangedTrigger x -> {
        JsonArray a = new JsonArray();
        hero.effects = new HashMap<>();
        for (var e : List.of(MobEffects.SPEED, MobEffects.POISON)) if (yes(2)) {
          var i = new MobEffectInstance(e, 1 + r.nextInt(200), r.nextInt(3), yes(2), yes(2));
          hero.effects.put(e, i);
          JsonArray l = new JsonArray();
          l.add(BuiltInRegistries.MOB_EFFECT.getId(e.value())); l.add(i.getAmplifier()); l.add(i.getDuration()); l.add(i.isAmbient()); l.add(i.isVisible());
          a.add(l);
        }
        o.add("effects", a);
        x.trigger(hero, yes(3) ? null : some(Beast.class, "entity"));
      }
      case DistanceTrigger x -> x.trigger(hero, point("start"));
      case FallAfterExplosionTrigger x -> x.trigger(hero, point("start"), yes(3) ? null : some(Beast.class, "entity"));
      case FishingRodHookedTrigger x -> {
        Hook h = make(Hook.class);
        Entity shown = h;
        if (yes(3)) { h.in = shown = some(Beast.class); }
        else if (yes(2)) { Drop d = some(Drop.class); d.held = stack("held"); h.in = shown = d; }
        else { Hook f = entity(Hook.class, "fishing_bobber", spot(), spot(), spot()); h = f; shown = f; }
        o.add("entity", shown(shown));
        x.trigger(hero, stack("rod"), h, stacks("slots", 3));
      }
      case ChanneledLightningTrigger x -> x.trigger(hero, group("group"));
      case KilledByArrowTrigger x -> x.trigger(hero, group("group"), yes(3) ? null : stack("item"));
      case BeeNestDestroyedTrigger x -> x.trigger(hero, block(), stack("item"), number("n", 0, 3));
      case TargetBlockTrigger x -> x.trigger(hero, some(Beast.class, "entity"), Vec3.ZERO, number("n", 0, 15));
      case PickedUpItemTrigger x -> x.trigger(hero, stack("item"), some(Beast.class, "entity"));
      case PlayerInteractTrigger x -> x.trigger(hero, stack("item"), some(Beast.class, "entity"));
      case LightningStrikeTrigger x -> x.trigger(hero, some(Bolt.class, "entity"), group("group"));
      default -> throw new IllegalStateException(t);
    }
  }

  public static void main(String[] args) throws Exception {
    r = new Random(Long.parseLong(args[1]));
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    load();
    // Items get their components once all data is there.
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(c -> c.apply());
    server = make(Server.class);
    world = make(World.class);
    world.home = server;
    hero = make(Hero.class);
    hero.at = world;
    hero.seen = make(Seen.class);
    UNSAFE.putObject(hero, UNSAFE.objectFieldOffset(TYPE), EntityTypes.PLAYER);
    recipes = access.lookupOrThrow(Registries.RECIPE).listElementIds().map(k -> k.identifier().toString()).sorted().limit(5).toList();
    tables = access.lookupOrThrow(Registries.LOOT_TABLE).listElementIds().map(k -> k.identifier().toString()).sorted().limit(5).toList();
    var ops = access.createSerializationContext(JsonOps.INSTANCE);
    List<JsonObject> out = new ArrayList<>();
    int asked = 0, met = 0;
    for (var g : BuiltInRegistries.TRIGGER_TYPES) {
      String t = BuiltInRegistries.TRIGGER_TYPES.getKey(g).getPath();
      if (t.equals("impossible")) continue;
      int mine = 0, all = 0;
      for (int k = 0; k < 6; k++) {
        JsonObject line = new JsonObject();
        line.addProperty("t", "minecraft:" + t);
        JsonArray list = new JsonArray();
        Map<PlayerAdvancements.TriggerInstanceKey, CriterionTriggerInstance> waiting = new LinkedHashMap<>();
        for (int i = 0; i < 24; i++) {
          String c = "{\"trigger\":\"" + t + "\",\"conditions\":" + (i == 0 && !conditions(t).contains("\"recipes\"") && !conditions(t).contains("loot_tables") ? "{}" : conditions(t)) + "}";
          var got = Criterion.CODEC.parse(ops, JsonParser.parseString(c));
          if (got.isError()) throw new IllegalStateException(c + " " + got.error().get().message());
          waiting.put(new PlayerAdvancements.TriggerInstanceKey(null, "" + i), got.getOrThrow().triggerInstance());
          list.add(JsonParser.parseString(c));
        }
        line.add("criteria", list);
        JsonArray events = new JsonArray();
        for (int n = 0; n < 25; n++) {
          o = new JsonObject();
          world.name = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace(pick(WORLDS)));
          o.addProperty("world", world.name.identifier().toString());
          UNSAFE.putObject(hero, UNSAFE.objectFieldOffset(POSITION), new Vec3(spot(), spot(), spot()));
          o.add("player", shown(hero));
          hero.seen.waiting = waiting;
          hero.seen.met = new HashSet<>();
          happen(t, g);
          StringBuilder b = new StringBuilder();
          for (int i = 0; i < waiting.size(); i++) b.append(hero.seen.met.contains("" + i) ? '1' : '0');
          o.addProperty("met", b.toString());
          mine += hero.seen.met.size(); all += waiting.size();
          events.add(o);
        }
        line.add("events", events);
        out.add(line);
      }
      if (mine * 50 < all || mine * 50 > all * 49) System.err.println("SAY " + t + " met " + mine + " of " + all);
      asked += all; met += mine;
    }
    write(Path.of(args[0]).resolve("triggers.jsonl"), out);
    System.err.println("SAY met " + met + " of " + asked);
    System.exit(0);
  }
}
