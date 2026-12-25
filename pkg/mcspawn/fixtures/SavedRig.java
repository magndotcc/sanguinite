package mcspawnfixtures;

import java.io.*;
import java.util.*;
import java.util.function.Supplier;
import mcentityfixtures.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.storage.*;

/** Records how vanilla loads entities from NBT of all sorts and saves them again. */
final class SavedRig {
    static final Random r = new Random(79);
    static final Map<String, Supplier<Tag>> KEYS = new LinkedHashMap<>();
    static List<EntityType<?>> all;

    static Tag b(boolean v) { return ByteTag.valueOf(v); }
    static Tag n(int v) { return switch (r.nextInt(12)) { case 0 -> LongTag.valueOf(v); case 1 -> DoubleTag.valueOf(v + 0.75); case 2 -> FloatTag.valueOf(v + 0.25f); case 3 -> ShortTag.valueOf((short) v); case 4 -> ByteTag.valueOf((byte) v); default -> IntTag.valueOf(v); }; }
    static Tag s(String... of) { return StringTag.valueOf(of[r.nextInt(of.length)]); }
    static Tag ints(int... v) { return new IntArrayTag(v); }
    static Tag pos() { return ints(r.nextInt(200) - 100, r.nextInt(200) - 60, r.nextInt(200) - 100); }
    static Tag uuid() { return ints(r.nextInt(3), r.nextInt(3), r.nextInt(3), r.nextInt(3) + 1); }
    static CompoundTag c(Object... kv) { CompoundTag t = new CompoundTag(); for (int i = 0; i < kv.length; i += 2) if (kv[i + 1] != null) t.put((String) kv[i], (Tag) kv[i + 1]); return t; }
    static ListTag list(Tag... v) { ListTag l = new ListTag(); for (Tag t : v) l.add(t); return l; }
    static ListTag some(int most, Supplier<Tag> f) { ListTag l = new ListTag(); for (int k = r.nextInt(most + 1); k > 0; k--) l.add(f.get()); return l; }
    static Tag d(double v) { return DoubleTag.valueOf(v); }
    static Tag f(double v) { return FloatTag.valueOf((float) v); }
    static Tag maybe(Supplier<Tag> f) { return r.nextInt(2) == 0 ? null : f.get(); }
    static Tag stack() {
        return c("id", s("minecraft:stone", "minecraft:iron_sword", "minecraft:diamond_helmet", "minecraft:bread", "minecraft:crossbow", "minecraft:nothing_like_it", "wheat"), "count", maybe(() -> n(r.nextInt(5) + (r.nextInt(6) == 0 ? -1 : 1))),
            "components", r.nextInt(3) != 0 ? null : c("minecraft:damage", IntTag.valueOf(3), "minecraft:enchantments", c("minecraft:sharpness", IntTag.valueOf(2))));
    }
    static Tag state() { return r.nextInt(3) == 0 ? c("Name", s("minecraft:oak_log"), "Properties", c("axis", s("x", "z", "q"))) : c("Name", s("minecraft:stone", "minecraft:grass_block", "minecraft:air", "minecraft:unheard_of", "minecraft:anvil")); }
    static Tag effect(int deep) {
        return c("id", s("minecraft:speed", "minecraft:poison", "minecraft:health_boost", "minecraft:strength", "minecraft:unheard_of", "minecraft:absorption", "minecraft:invisibility", "minecraft:infested"), "amplifier", maybe(() -> n(r.nextInt(6))), "duration", maybe(() -> n(r.nextInt(5) == 0 ? -1 : r.nextInt(2000))),
            "ambient", maybe(() -> b(r.nextBoolean())), "show_particles", maybe(() -> b(r.nextBoolean())), "show_icon", maybe(() -> b(r.nextBoolean())), "hidden_effect", deep > 0 && r.nextInt(4) == 0 ? ((CompoundTag) effect(deep - 1)) : null);
    }
    static final String[] ATTRIBUTES = {"minecraft:max_health", "minecraft:movement_speed", "minecraft:follow_range", "minecraft:attack_damage", "minecraft:armor", "minecraft:scale", "minecraft:jump_strength", "minecraft:unheard_of", "minecraft:spawn_reinforcements", "minecraft:luck"};
    static Tag attribute() {
        return c("id", s(ATTRIBUTES), "base", maybe(() -> d(r.nextInt(3) == 0 ? r.nextInt(3000) : r.nextDouble() * 4)), "modifiers", r.nextInt(3) != 0 ? null : some(3, () -> c("id", s("minecraft:random_spawn_bonus", "minecraft:leader_zombie_bonus", "minecraft:effect.speed", "own:thing", "own:other", "minecraft:reinforcement_caller_charge", "minecraft:baby"), "amount", d(r.nextInt(9) / 8.0 - 0.25), "operation", s("add_value", "add_multiplied_base", "add_multiplied_total"))));
    }
    static Tag villager() { return c("type", maybe(() -> s("minecraft:desert", "minecraft:swamp", "minecraft:nowhere")), "profession", maybe(() -> s("minecraft:farmer", "minecraft:nitwit", "minecraft:none", "minecraft:king")), "level", maybe(() -> n(r.nextInt(8) - 1))); }
    static Tag offer() { return c("buy", c("id", s("minecraft:emerald", "minecraft:paper"), "count", n(1 + r.nextInt(20))), "buyB", r.nextInt(3) == 0 ? c("id", s("minecraft:book")) : null, "sell", stack(), "uses", maybe(() -> n(r.nextInt(5))), "maxUses", maybe(() -> n(r.nextInt(12))), "rewardExp", maybe(() -> b(r.nextBoolean())), "specialPrice", maybe(() -> n(r.nextInt(5) - 2)), "demand", maybe(() -> n(r.nextInt(5) - 2)), "priceMultiplier", maybe(() -> f(0.05)), "xp", maybe(() -> n(r.nextInt(9)))); }
    static Tag gossip() { return c("Target", uuid(), "Type", s("major_negative", "minor_negative", "minor_positive", "major_positive", "trading", "slander"), "Value", n(r.nextInt(30))); }
    static Tag place() { return c("dimension", s("minecraft:overworld", "minecraft:the_nether"), "pos", pos()); }
    static Tag memories() {
        CompoundTag m = new CompoundTag();
        Map<String, Supplier<Tag>> kinds = new LinkedHashMap<>();
        for (String p : new String[] {"home", "job_site", "potential_job_site", "meeting_point", "liked_noteblock"}) kinds.put(p, SavedRig::place);
        for (String p : new String[] {"golem_detected_recently", "danger_detected_recently", "has_hunting_cooldown", "is_panicking", "universal_anger", "admiring_item", "admiring_disabled", "hunted_recently"}) kinds.put(p, () -> b(r.nextBoolean()));
        for (String p : new String[] {"last_slept", "last_woken", "last_worked_at_poi"}) kinds.put(p, () -> LongTag.valueOf(r.nextInt(100000)));
        for (String p : new String[] {"play_dead_ticks", "temptation_cooldown_ticks", "gaze_cooldown_ticks", "long_jump_cooling_down", "ram_cooldown_ticks", "charge_cooldown_ticks", "attack_target_cooldown", "liked_noteblock_cooldown_ticks", "item_pickup_cooldown_ticks"}) kinds.put(p, () -> n(r.nextInt(400)));
        for (String p : new String[] {"is_in_water", "is_pregnant", "recent_projectile", "is_sniffing", "is_emerging", "roar_sound_delay", "dig_cooldown", "roar_sound_cooldown", "sniff_cooldown", "touch_cooldown", "vibration_cooldown", "sonic_boom_cooldown", "sonic_boom_sound_cooldown", "sonic_boom_sound_delay", "breeze_jump_cooldown", "breeze_shoot", "breeze_shoot_charging", "breeze_shoot_recover", "breeze_shoot_cooldown", "breeze_jump_inhaling", "breeze_leaving_water"}) kinds.put(p, CompoundTag::new);
        for (String p : new String[] {"angry_at", "liked_player"}) kinds.put(p, SavedRig::uuid);
        for (String p : new String[] {"visited_block_positions", "unreachable_transport_block_positions", "sniffer_explored_positions"}) kinds.put(p, () -> some(3, SavedRig::place));
        kinds.put("breeze_jump_target", SavedRig::pos);
        kinds.put("walk_target", SavedRig::pos);
        for (var e : kinds.entrySet()) if (r.nextInt(3) == 0) m.put("minecraft:" + e.getKey(), c("value", r.nextInt(40) == 0 ? s("bad") : e.getValue().get(), "ttl", r.nextInt(3) != 0 ? null : LongTag.valueOf(r.nextInt(900))));
        return c("memories", m);
    }
    static Tag listener() { return c("event", r.nextInt(2) == 0 ? null : c("game_event", s("minecraft:step"), "distance", f(4.5), "pos", list(d(1), d(2), d(3)), "source", maybe(SavedRig::uuid)), "selector", c("event", r.nextInt(2) == 0 ? null : c("game_event", s("minecraft:splash"), "distance", f(2.5), "pos", list(d(4), d(5), d(6))), "tick", LongTag.valueOf(r.nextInt(3) == 0 ? -1 : r.nextInt(50))), "event_delay", maybe(() -> n(r.nextInt(9)))); }

    static void keys() {
        KEYS.put("Motion", () -> list(d(r.nextInt(5) == 0 ? 11 : r.nextDouble()), d(r.nextDouble() - 0.5), d(r.nextInt(5) == 0 ? -10.5 : r.nextDouble())));
        KEYS.put("Rotation", () -> list(f(r.nextDouble() * 800 - 400), f(r.nextDouble() * 300 - 150)));
        KEYS.put("fall_distance", () -> d(r.nextDouble() * 9));
        for (String k : "Fire Air".split(" ")) KEYS.put(k, () -> n(r.nextInt(400) - 60));
        for (String k : "OnGround Invulnerable CustomNameVisible Silent NoGravity Glowing HasVisualFire FallFlying CanPickUpLoot PersistenceRequired LeftHanded NoAI AgeLocked FromBucket from_bucket HasNectar HasStung IsChickenJockey GotFish ChestedHorse EatingHaystack Bred Tame SkeletonTrap Trusting Sleeping Sitting Crouching IsScreamingGoat HasLeftHorn HasRightHorn PlayerCreated Pumpkin Sheared sheared has_egg powered ignited wasOnGround IsImmuneToZombification CannotBeHunted CannotHunt Johnny PatrolLeader Patrolling IsBaby CanBreakDoors VillagerDataFinalized CanJoinRaid".split(" ")) KEYS.put(k, () -> b(r.nextBoolean()));
        for (String k : "PortalCooldown invulnerable_time TicksFrozen HurtTime DeathTime current_impulse_context_reset_grace_time last_hurt_by_player_memory_time ticks_since_last_hurt_by_mob home_radius ForcedAge InLove scute_time TicksSincePollination CannotEnterHiveTicks CropsGrownSincePollination EggLayTime Moistness Temper Strength SkeletonTrapTime DespawnDelay PuffState still_timeout MoreCarrotTicks DarkTicksRemaining Invul Fuse ExplosionRadius Size pickup_timer fuse Lifetime ExplosionPower TimeInOverworld SpellTicks size AttackTick StunTick RoarTick Peek Color life_ticks InWaterTime DrownedConversionTime StrayConversionTime FrostbiteConversionTime FreezingTime ConversionTime Xp FoodLevel RestocksToday Wave AngerTime".split(" ")) KEYS.put(k, () -> n(r.nextInt(6) == 0 ? -1 : r.nextInt(4) == 0 ? r.nextInt(3000) : r.nextInt(8)));
        KEYS.put("Age", () -> n(r.nextInt(3) == 0 ? -r.nextInt(24000) : r.nextInt(6000)));
        for (String k : "DeathLootTableSeed DuplicationCooldown LastPoseTick next_weather_age anger_end_time LastRestock LastGossipDecay".split(" ")) KEYS.put(k, () -> LongTag.valueOf(r.nextInt(5) == 0 ? -r.nextInt(50) : r.nextInt(100000)));
        for (String k : "LoveCause Owner last_hurt_by_player last_hurt_by_mob owner angry_at ConversionPlayer".split(" ")) KEYS.put(k, SavedRig::uuid);
        for (String k : "home_pos hive_pos flower_pos patrol_target anchor_pos bound_pos wander_target".split(" ")) KEYS.put(k, SavedRig::pos);
        KEYS.put("CustomName", () -> r.nextInt(2) == 0 ? s("Bob", "Grumm", "Dinnerbone") : c("text", s("Bob"), "color", s("red", "#123456")));
        KEYS.put("Tags", () -> some(3, () -> s("one", "two", "three")));
        KEYS.put("data", () -> c("a", n(3), "b", list(n(1))));
        KEYS.put("Health", () -> f(r.nextInt(4) == 0 ? 5000 : r.nextDouble() * 20));
        KEYS.put("AbsorptionAmount", () -> f(r.nextDouble() * 6 - 1));
        KEYS.put("current_explosion_impact_pos", () -> list(d(1.5), d(r.nextDouble()), d(3)));
        KEYS.put("attributes", () -> some(5, SavedRig::attribute));
        KEYS.put("active_effects", () -> some(3, () -> effect(2)));
        KEYS.put("Brain", SavedRig::memories);
        KEYS.put("equipment", () -> { CompoundTag t = new CompoundTag(); for (String k : "mainhand offhand feet legs chest head body saddle".split(" ")) if (r.nextInt(3) == 0) t.put(k, stack()); return t; });
        KEYS.put("drop_chances", () -> { CompoundTag t = new CompoundTag(); for (String k : "mainhand offhand feet legs chest head body saddle".split(" ")) if (r.nextInt(3) == 0) t.put(k, f(r.nextInt(12) == 0 ? -1 : r.nextInt(5) / 2.0)); return t; });
        KEYS.put("locator_bar_icon", () -> c("style", s("minecraft:default", "minecraft:bowtie"), "color", maybe(() -> n(r.nextInt(0xffffff)))));
        KEYS.put("leash", () -> r.nextInt(2) == 0 ? c("UUID", uuid()) : pos());
        KEYS.put("DeathLootTable", () -> s("minecraft:entities/pig", "own:table", "No Good"));
        KEYS.put("Variant", () -> r.nextInt(3) != 0 ? n(r.nextInt(8)) : s("gold", "1"));
        KEYS.put("variant", () -> s("minecraft:temperate", "minecraft:warm", "minecraft:cold", "minecraft:tabby", "minecraft:snowy", "nonsense"));
        KEYS.put("sound_variant", () -> s("minecraft:classic", "minecraft:big", "minecraft:royal", "nonsense"));
        KEYS.put("Type", () -> s("red", "snow", "brown", "blue"));
        KEYS.put("type", () -> s("small", "medium", "large", "huge"));
        KEYS.put("RabbitType", () -> n(r.nextInt(3) == 0 ? 99 : r.nextInt(8)));
        KEYS.put("CollarColor", () -> n(r.nextInt(18) - 1));
        KEYS.put("BatFlags", () -> n(r.nextInt(4)));
        KEYS.put("state", () -> s("idle", "rolling", "scared", "unrolling", "asleep"));
        KEYS.put("weather_state", () -> s("unaffected", "exposed", "weathered", "oxidized", "melted"));
        KEYS.put("MainGene", () -> s("normal", "lazy", "worried", "playful", "brown", "weak", "aggressive", "odd"));
        KEYS.put("HiddenGene", () -> s("normal", "lazy", "worried", "playful", "brown", "weak", "aggressive", "odd"));
        KEYS.put("AttachFace", () -> n(r.nextInt(7)));
        KEYS.put("carriedBlockState", SavedRig::state);
        KEYS.put("stew_effects", () -> some(2, () -> c("id", s("minecraft:speed", "minecraft:blindness"), "duration", maybe(() -> n(r.nextInt(200))))));
        KEYS.put("item_based_steering", () -> c("boosting", maybe(() -> b(r.nextBoolean())), "boost_time", maybe(() -> n(r.nextInt(200))), "boost_time_total", maybe(() -> n(r.nextInt(900)))));
        KEYS.put("Trusted", () -> some(3, SavedRig::uuid));
        KEYS.put("Items", () -> some(4, () -> { CompoundTag t = (CompoundTag) stack(); t.put("Slot", ByteTag.valueOf((byte) r.nextInt(18))); return t; }));
        KEYS.put("Inventory", () -> some(4, SavedRig::stack));
        KEYS.put("VillagerData", SavedRig::villager);
        KEYS.put("Offers", () -> c("Recipes", some(3, SavedRig::offer)));
        KEYS.put("Gossips", () -> some(5, SavedRig::gossip));
        KEYS.put("listener", SavedRig::listener);
        KEYS.put("anger", () -> c("suspects", some(3, () -> c("uuid", uuid(), "anger", n(r.nextInt(200) - 10)))));
        // Items, orbs, falling blocks and TNT.
        KEYS.put("PickupDelay", () -> n(r.nextInt(3) == 0 ? 32767 : r.nextInt(50)));
        KEYS.put("Thrower", SavedRig::uuid);
        KEYS.put("Item", SavedRig::stack);
        KEYS.put("Value", () -> n(r.nextInt(200)));
        KEYS.put("Count", () -> n(r.nextInt(5)));
        KEYS.put("BlockState", SavedRig::state);
        KEYS.put("block_state", SavedRig::state);
        KEYS.put("Time", () -> n(r.nextInt(300)));
        for (String k : "DropItem HurtEntities CancelDrop".split(" ")) KEYS.put(k, () -> b(r.nextBoolean()));
        KEYS.put("FallHurtAmount", () -> f(r.nextDouble() * 3));
        KEYS.put("FallHurtMax", () -> n(r.nextInt(50)));
        KEYS.put("TileEntityData", () -> c("Lock", s("x")));
        KEYS.put("explosion_power", () -> f(r.nextInt(3) == 0 ? 500 : r.nextInt(3) * 2));
    }

    static CompoundTag make(int kind) {
        CompoundTag t = c("Pos", list(d(8.5), d(64 + r.nextInt(3) / 2.0), d(8.5)), "UUID", ints(r.nextInt(), r.nextInt(), r.nextInt(), r.nextInt()));
        if (kind == 0) return t;
        int one = kind % 4 == 1 ? 12 : kind % 4 == 2 ? 3 : 2;
        for (var e : KEYS.entrySet()) if (r.nextInt(one) == 0) t.put(e.getKey(), r.nextInt(50) == 0 ? (r.nextBoolean() && !e.getKey().equals("Owner") ? s("bad") : n(1)) : e.getValue().get());
        return t;
    }

    static String hex(CompoundTag t) throws IOException {
        var o = new ByteArrayOutputStream();
        NbtIo.writeUnnamedTagWithFallback(t, new DataOutputStream(o));
        return HexFormat.of().formatHex(o.toByteArray());
    }

    static void record(PrintWriter out) throws Exception {
        keys();
        all = new ArrayList<>(SpawnRig.MOBS);
        for (EntityType<?> t : List.of(EntityTypes.ITEM, EntityTypes.EXPERIENCE_ORB, EntityTypes.FALLING_BLOCK, EntityTypes.TNT)) all.add(t);
        record(out, 40);
    }

    static Tag potion() {
        return c("potion", maybe(() -> s("minecraft:poison", "minecraft:strong_healing", "minecraft:unheard_of")), "custom_color", maybe(() -> IntTag.valueOf(r.nextInt(0xffffff))), "custom_effects", maybe(() -> some(3, () -> effect(1))), "custom_name", maybe(() -> s("odd")));
    }

    /** What flies, and clouds. */
    static void recordShots(PrintWriter out) throws Exception {
        keys();
        for (String k : "Brain attributes active_effects equipment Offers Gossips Inventory Items memories listener anger drop_chances VillagerData".split(" ")) KEYS.remove(k);
        for (String k : "LeftOwner HasBeenShot inGround crit DealtDamage dangerous".split(" ")) KEYS.put(k, () -> b(r.nextBoolean()));
        for (String k : "life Steps Warmup WaitTime ReapplicationDelay DurationOnUse Duration".split(" ")) KEYS.put(k, () -> n(r.nextInt(300) - 20));
        for (String k : "TXD TYD TZD damage acceleration_power".split(" ")) KEYS.put(k, () -> d(r.nextDouble() * 4 - 1));
        for (String k : "RadiusOnUse RadiusPerTick Radius".split(" ")) KEYS.put(k, () -> f(r.nextInt(6) == 0 ? 50 : r.nextDouble() * 4 - 1));
        KEYS.put("potion_duration_scale", () -> f(r.nextInt(3) == 0 ? 1 : r.nextDouble()));
        KEYS.put("inBlockState", SavedRig::state);
        KEYS.put("shake", () -> n(r.nextInt(300) - 20));
        KEYS.put("pickup", () -> n(r.nextInt(4) - 1));
        KEYS.put("PierceLevel", () -> n(r.nextInt(6)));
        KEYS.put("ExplosionPower", () -> n(r.nextInt(160) - 10));
        KEYS.put("Dir", () -> n(r.nextInt(20) - 9));
        KEYS.put("SoundEvent", () -> s("minecraft:item.crossbow.hit", "block.stone.step", "minecraft:never.heard"));
        KEYS.put("item", () -> r.nextInt(3) == 0 ? c("id", s("minecraft:trident"), "components", c("minecraft:enchantments", c("minecraft:loyalty", IntTag.valueOf(1 + r.nextInt(3))))) : stack());
        KEYS.put("weapon", SavedRig::stack);
        KEYS.put("Target", SavedRig::uuid);
        KEYS.put("potion_contents", SavedRig::potion);
        KEYS.put("custom_particle", () -> c("type", s("minecraft:flame", "minecraft:heart")));
        all = new ArrayList<>(List.of(EntityTypes.ARROW, EntityTypes.SPECTRAL_ARROW, EntityTypes.TRIDENT, EntityTypes.SNOWBALL, EntityTypes.ICE_BALL, EntityTypes.EGG, EntityTypes.ENDER_PEARL, EntityTypes.EXPERIENCE_BOTTLE,
            EntityTypes.SPLASH_POTION, EntityTypes.LINGERING_POTION, EntityTypes.FIREBALL, EntityTypes.SMALL_FIREBALL, EntityTypes.DRAGON_FIREBALL, EntityTypes.WITHER_SKULL, EntityTypes.WIND_CHARGE, EntityTypes.BREEZE_WIND_CHARGE,
            EntityTypes.LLAMA_SPIT, EntityTypes.SHULKER_BULLET, EntityTypes.EVOKER_FANGS, EntityTypes.EYE_OF_ENDER, EntityTypes.AREA_EFFECT_CLOUD));
        record(out, 60);
    }

    /** Mobs as vanilla saved them in the middle of drawn scenes (`TYPE SNBT` a line, from `N` lines of mcentity's recordings). */
    static Map<EntityType<?>, List<CompoundTag>> given;
    static void recordDrawn(PrintWriter out) throws Exception {
        r.setSeed(4242);
        given = new LinkedHashMap<>();
        for (String l : java.nio.file.Files.readAllLines(java.nio.file.Path.of(System.getProperty("user.home"), ".cache/bmc-ref/fixtures/mcspawn/drawn_in.txt"))) {
            int at = l.indexOf(' ');
            given.computeIfAbsent(BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(l.substring(0, at))), x -> new ArrayList<>()).add(TagParser.parseCompoundFully(l.substring(at + 1)));
        }
        all = new ArrayList<>(given.keySet());
        record(out, 0);
        given = null;
    }

    static void record(PrintWriter out, int each) throws Exception {
        SpawnLevel level = SpawnRig.level;
        // A happy ghast tells those who see it that it stands still: nobody.
        Object seen = Reach.allocate(net.minecraft.server.level.ChunkMap.class);
        Reach.put(net.minecraft.server.level.ChunkMap.class, "entityMap", seen, new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>());
        Reach.put(net.minecraft.server.level.ServerChunkCache.class, "chunkMap", level.getChunkSource(), seen);
        int n = 0, thrown = 0;
        Set<EntityType<?>> silent = new HashSet<>();
        for (EntityType<?> t : all) for (int k = 0; k < (given == null ? each : given.get(t).size()); k++) {
            long seed = r.nextLong();
            level.fresh(seed);
            level.gameTime = r.nextInt(3) == 0 ? 0 : r.nextInt(100000);
            CompoundTag in = given == null ? make(k) : given.get(t).get(k);
            in.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(t).toString());
            if (given == null && k > 20 && r.nextInt(3) == 0) {
                CompoundTag rider = make(r.nextInt(3));
                rider.putString("id", new String[] {"minecraft:pig", "minecraft:zombie", "minecraft:item", "minecraft:unheard_of"}[r.nextInt(4)]);
                in.put("Passengers", list(rider));
            }
            String head = "S " + BuiltInRegistries.ENTITY_TYPE.getId(t) + " " + seed + " " + level.gameTime + " " + hex(in);
            Entity e;
            try {
                e = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), in), level, EntitySpawnReason.LOAD, x -> x);
            } catch (Throwable x) {
                if (thrown++ < 5) x.printStackTrace(SpawnRig.TELL);
                out.println(head + " threw");
                n++;
                continue;
            }
            n++;
            if (e == null || e.isRemoved()) {
                out.println(head + " nobody");
                if (e == null && silent.add(t)) try {
                    t.create(level, EntitySpawnReason.LOAD).load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), in));
                } catch (Throwable x) { SpawnRig.TELL.println(t + ": " + x + " at " + x.getStackTrace()[0] + " " + x.getStackTrace()[1] + " " + x.getStackTrace()[2]); }
                continue;
            }
            TagValueOutput o = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            e.save(o);
            out.println(head + " " + hex(o.buildResult()));
            out.println(e instanceof Mob ? SpawnRig.show(e) : "-");
        }
        SpawnRig.TELL.println(n + " cases, " + thrown + " threw");
        out.println("END " + n);
    }
}
