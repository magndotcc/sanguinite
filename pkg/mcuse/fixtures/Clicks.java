package mcentityfixtures;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Players who click on entities: `ServerPlayer.interactOn` and all that each kind answers. */
final class Clicks {
    static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;
    /** Whether the insides of all entities are written down too. */
    static boolean deep;
    static int turn;

    // ---- what is inside an entity ----

    static String value(Object x) {
        if (x instanceof Byte || x instanceof Integer || x instanceof Long) return x.toString();
        if (x instanceof Boolean b) return b ? "1" : "0";
        if (x instanceof Float f) return Rig.f(f);
        if (x instanceof Optional<?> o && o.isPresent() && o.get() instanceof net.minecraft.network.chat.Component c) return "\"" + c.getString() + "\"";
        if (x instanceof Enum<?> v) return "" + v.ordinal();
        if (x instanceof ItemStack s) return Play.hex(s);
        return "~";
    }
    static Object get(Object of, String name) {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) try {
            var f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(of);
        } catch (NoSuchFieldException e) { /* its parent then */ } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        return null;
    }
    static int id(Object e) { return e instanceof Entity x ? x.getId() : 0; }
    static int bit(boolean b) { return b ? 1 : 0; }
    static int who(EntityReference<?> r) { if (r == null) return 0; for (Entity e : Play.level.entities) if (r.getUUID().equals(e.getUUID())) return e.getId(); return -1; }

    static void inside(Entity e) {
        if (e instanceof ServerPlayer p) {
            Play.out.println("M " + e.getId() + " on " + id(e.getVehicle()));
            return;
        }
        StringBuilder s = new StringBuilder("M ").append(e.getId());
        for (Object item : (Object[]) RigLevel.get(SynchedEntityData.class, "itemsById", e.getEntityData())) {
            var d = (SynchedEntityData.DataItem<?>) item;
            if (!d.isSetToDefault() && !(e instanceof net.minecraft.world.entity.decoration.painting.Painting && d.getAccessor().id() == 9)) s.append(' ').append(d.getAccessor().id()).append('=').append(value(d.getValue()));
        }
        if (e instanceof net.minecraft.world.entity.decoration.painting.Painting p) s.append(" shows ").append(p.getVariant().getRegisteredName());
        s.append(" on ").append(id(e.getVehicle()));
        if (e instanceof Leashable l) s.append(" led ").append(id(l.getLeashHolder()));
        if (e instanceof LivingEntity l) for (EquipmentSlot slot : Play.SLOTS) if (l.hasItemInSlot(slot)) s.append(" wears ").append(Arrays.asList(Play.SLOTS).indexOf(slot)).append(':').append(Play.hex(l.getItemBySlot(slot)));
        if (e instanceof LivingEntity l && !l.getActiveEffects().isEmpty()) {
            var all = new TreeSet<String>();
            for (var m : l.getActiveEffects()) all.add(m.getEffect().unwrapKey().get().identifier().getPath() + "=" + m.getDuration() + ":" + m.getAmplifier());
            s.append(" feels ").append(String.join(",", all));
        }
        if (e instanceof Mob m) s.append(" stays ").append(bit(m.isPersistenceRequired())).append(" after ").append(id(m.getTarget()));
        if (e instanceof AgeableMob m) s.append(" age ").append(m.getAge()).append(',').append(get(m, "forcedAge")).append(',').append(get(m, "forcedAgeTimer")).append(',').append(get(m, "ageLockParticleTimer"));
        if (e instanceof Animal m) s.append(" loves ").append(m.getInLoveTime()).append(',').append(who((EntityReference<?>) get(m, "loveCause")));
        if (e instanceof TamableAnimal m) s.append(" of ").append(id(m.getOwner())).append(',').append(bit(m.isOrderedToSit()));
        if (e instanceof AbstractHorse m) s.append(" of ").append(id(m.getOwner())).append(',').append(m.getTemper());
        Play.out.println(s);
    }

    // ---- settings, the same words in `replay_tests.blood` ----

    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean tune(Entity e, String word, String v) {
        String[] c = v.split(",");
        switch (word) {
            case "baby" -> ((Mob) e).setBaby(v.equals("1"));
            case "age" -> ((AgeableMob) e).setAge(Integer.parseInt(v));
            case "lived" -> RigLevel.put(Entity.class, "firstTick", e, false);
            case "silent" -> e.setSilent(true);
            case "stays" -> ((Mob) e).setPersistenceRequired();
            case "after" -> ((Mob) e).setTarget((LivingEntity) Rig.made.get(Integer.parseInt(v) - 1));
            case "led" -> ((Leashable) e).setLeashedTo(Rig.made.get(Integer.parseInt(v) - 1), false);
            case "own" -> {
                var p = (ServerPlayer) Rig.made.get(Integer.parseInt(v) - 1);
                if (e instanceof TamableAnimal t) { t.setTame(true, true); t.setOwner(p); }
                if (e instanceof AbstractHorse h) { h.setTamed(true); h.setOwner(p); }
            }
            case "sits" -> { ((TamableAnimal) e).setOrderedToSit(true); ((TamableAnimal) e).setInSittingPose(true); }
            case "offers" -> {
                var list = new net.minecraft.world.item.trading.MerchantOffers();
                if (v.equals("1")) list.add(new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(net.minecraft.world.item.Items.EMERALD), new ItemStack(net.minecraft.world.item.Items.BRICK), 3, 1, 0.05f));
                RigLevel.put(net.minecraft.world.entity.npc.villager.AbstractVillager.class, "offers", e, list);
            }
            case "fixed" -> RigLevel.put(net.minecraft.world.entity.decoration.ItemFrame.class, "fixed", e, true);
            case "temper" -> ((AbstractHorse) e).setTemper(Integer.parseInt(v));
            case "loves" -> ((Animal) e).setInLoveTime(Integer.parseInt(v));
            case "sync" -> {
                var d = (SynchedEntityData.DataItem) ((Object[]) RigLevel.get(SynchedEntityData.class, "itemsById", e.getEntityData()))[Integer.parseInt(c[0])];
                Object now = d.getValue();
                Object x = now instanceof Byte ? (Object) Byte.parseByte(c[1]) : now instanceof Integer ? (Object) Integer.parseInt(c[1]) : now instanceof Boolean ? (Object) c[1].equals("1") : now instanceof Long ? (Object) Long.parseLong(c[1]) : now instanceof Enum<?> old ? old.getDeclaringClass().getEnumConstants()[Integer.parseInt(c[1])] : null;
                e.getEntityData().set(d.getAccessor(), x);
            }
            default -> { return false; }
        }
        return true;
    }

    // ---- cases ----

    static ServerPlayer clicker(String name, GameType mode, InteractionHand h, String what) {
        Play.begin(name + "/" + mode.getName() + "/" + Uses.hand(h), Uses.seed++);
        Play.world("deep=1");
        ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, 20.0f, 30.0f);
        if (!what.isEmpty()) Play.give(p, Play.cell(h), "minecraft:" + what);
        return p;
    }
    static void click(ServerPlayer p, Entity e, InteractionHand h) { Play.interact(p, e, h, new Vec3(0.1, e.getBbHeight() * 0.6, -0.2)); }

    /** One mob, one item, clicked twice. `how` are words of `tune`, "sneak" the player's. */
    static void one(String kind, String item, GameType mode, InteractionHand h, int times, String... how) {
        try { tries(kind, item, mode, h, times, how); } catch (RuntimeException e) { bad(e); }
    }
    /** What a recording broke on: all of it is shown in one go, and `Uses` fails in the end. */
    static final Set<String> BAD = new LinkedHashSet<>();
    static void bad(RuntimeException e) {
        Throwable c = e;
        while (c.getCause() != null) c = c.getCause();
        var where = new StringBuilder();
        for (int n = 0; n < Math.min(9, c.getStackTrace().length); n++) where.append(' ').append(c.getStackTrace()[n].getFileName()).append(':').append(c.getStackTrace()[n].getLineNumber());
        String what = c.toString();
        BAD.add(where + " " + what.substring(0, Math.min(110, what.length())));
    }
    private static void tries(String kind, String item, GameType mode, InteractionHand h, int times, String... how) {
        ServerPlayer p = clicker(kind + "/" + item + "/" + String.join(" ", how), mode, h, item);
        Entity e = Play.spawn("minecraft:" + kind, 0.9, 64.0, 2.0);
        var words = new ArrayList<String>();
        boolean sneak = false;
        words.add("lived=1");
        // A llama has at least some strength once it has lived.
        if (kind.endsWith("llama")) words.add("sync=20,3");
        // What somebody sells is found by the package of villagers.
        if (kind.equals("villager") || kind.equals("wandering_trader")) words.add(turn % 4 == 0 ? "offers=0" : "offers=1");
        for (String w : how) if (w.equals("sneak")) sneak = true; else words.add(w);
        Play.tune(e, words.toArray(new String[0]));
        Play.settle(p);
        if (sneak) Play.set(p, "sneak=1");
        for (int n = 0; n < times; n++) click(p, e, h);
    }
    static void one(String kind, String item, String... how) { one(kind, item, (turn++ % 3) == 2 ? GameType.CREATIVE : GameType.SURVIVAL, turn % 5 == 0 ? OFF : MAIN, 2, how); }

    /** Every kind of entity, with what works on many of them. */
    static void clicks() {
        String[] items = {"", "name_tag[custom_name=\"Bob\"]*2", "name_tag", "lead*2", "shears", "golden_dandelion*2", "water_bucket", "bucket", "saddle", "stick*3"};
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            String kind = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
            if (kind.equals("player") || kind.equals("lightning_bolt") || kind.equals("fishing_bobber") || kind.equals("ender_dragon") || kind.equals("item") || kind.equals("falling_block")) continue;
            Entity e = type.create(Play.level, EntitySpawnReason.NATURAL);
            boolean living = e instanceof LivingEntity;
            if (kind.endsWith("frame") || kind.equals("painting") || kind.equals("leash_knot")) continue;
            for (String item : items) {
                if (!living && item.startsWith("golden")) continue;
                one(kind, item);
                if (e instanceof Mob && !item.startsWith("stick")) one(kind, item, "baby=1");
            }
            if (BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.Identifier.withDefaultNamespace(kind + "_spawn_egg"))) {
                one(kind, kind + "_spawn_egg*3");
                one(kind, (kind.equals("cow") ? "pig" : "cow") + "_spawn_egg*3");
            }
            if (living) one(kind, "name_tag[custom_name=\"Eve\"]", "health=0");
        }
        // Two players' cooldowns, spectators, somebody else's hands.
        for (String kind : new String[] {"cow", "villager", "chest_minecart", "oak_chest_boat", "armor_stand", "horse"}) {
            one(kind, "bucket", GameType.SPECTATOR, MAIN, 1);
            one(kind, "bucket", GameType.ADVENTURE, OFF, 2);
        }
    }

    /** Feeding, taming, healing, riding, dyeing, milking, shearing. */
    static void beasts() {
        String[][] food = {
            {"cow", "wheat*5"}, {"pig", "carrot*5"}, {"sheep", "wheat*5"}, {"chicken", "wheat_seeds*5"}, {"rabbit", "dandelion*5"}, {"turtle", "seagrass*5"}, {"goat", "wheat*5"}, {"bee", "poppy*5"}, {"bee", "wither_rose*5"}, {"bee", "sunflower*5"},
            {"fox", "sweet_berries*5"}, {"panda", "bamboo*5"}, {"frog", "slime_ball*5"}, {"tadpole", "slime_ball*5"}, {"axolotl", "tropical_fish_bucket"}, {"hoglin", "crimson_fungus*5"}, {"strider", "warped_fungus*5"}, {"sniffer", "torchflower_seeds*5"}, {"armadillo", "spider_eye*5"},
            {"mooshroom", "wheat*5"}, {"wolf", "beef*5"}, {"wolf", "bone*5"}, {"cat", "cod*5"}, {"ocelot", "cod*5"}, {"parrot", "wheat_seeds*5"}, {"parrot", "cookie*5"}, {"polar_bear", "cod*5"}, {"dolphin", "cod*5"}, {"happy_ghast", "snowball*5"}, {"nautilus", "pufferfish*5"}, {"nautilus", "pufferfish_bucket"}, {"zombie_nautilus", "pufferfish*5"},
            {"horse", "wheat*5"}, {"horse", "sugar*5"}, {"horse", "hay_block*5"}, {"horse", "apple*5"}, {"horse", "red_mushroom*5"}, {"horse", "carrot*5"}, {"horse", "golden_carrot*5"}, {"horse", "golden_apple*5"}, {"horse", "enchanted_golden_apple*5"}, {"donkey", "golden_carrot*5"}, {"mule", "wheat*5"},
            {"skeleton_horse", "wheat*5"}, {"zombie_horse", "red_mushroom*5"}, {"llama", "wheat*5"}, {"llama", "hay_block*5"}, {"trader_llama", "hay_block*5"}, {"camel", "cactus*5"}, {"camel_husk", "rabbit_foot*5"}, {"sulfur_cube", "slime_ball*5"}, {"squid", "cod*2"}, {"iron_golem", "iron_ingot*3"}};
        for (String[] f : food) for (String[] how : new String[][] {{}, {"age=-20000"}, {"age=-300", "sync=17,1"}, {"age=500"}, {"loves=300"}, {"health=1"}, {"health=1", "own=1"}, {"own=1"}, {"own=1", "sneak"}, {"own=1", "age=-9000"}, {"silent=1", "health=2"}, {"own=1", "loves=20"}}) {
            Entity e = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(f[0])).create(Play.level, EntitySpawnReason.NATURAL);
            boolean fits = true;
            for (String w : how) {
                if (w.startsWith("own") && !(e instanceof TamableAnimal || e instanceof AbstractHorse)) fits = false;
                if ((w.startsWith("age") || w.startsWith("sync")) && !(e instanceof AgeableMob)) fits = false;
                if (w.startsWith("loves") && !(e instanceof Animal)) fits = false;
            }
            if (fits) one(f[0], f[1], how);
        }
        // More tries at what comes by luck.
        for (String[] f : new String[][] {{"wolf", "bone*9"}, {"cat", "cod*9"}, {"parrot", "melon_seeds*9"}, {"ocelot", "salmon*9"}, {"nautilus", "pufferfish*9"}}) for (int n = 0; n < 6; n++) one(f[0], f[1], GameType.SURVIVAL, MAIN, 4);
        for (String kind : new String[] {"horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "llama", "trader_llama", "camel", "camel_husk", "nautilus", "zombie_nautilus", "pig", "strider", "happy_ghast", "wolf", "cat", "parrot"})
            for (String item : new String[] {"", "saddle", "chest*2", "stick", "leather_horse_armor", "white_carpet*2", "red_harness", "wolf_armor", "iron_nautilus_armor", "shears", "lead"}) for (String[] how : new String[][] {{}, {"own=1"}, {"own=1", "sneak"}, {"own=1", "baby=1"}, {"own=1", "wear=7:minecraft:saddle"}, {"wear=7:minecraft:saddle", "sneak"}, {"own=1", "wear=6:minecraft:red_harness"}, {"wear=6:minecraft:wolf_armor[damage=20]", "own=1"}}) {
                Entity e = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(kind)).create(Play.level, EntitySpawnReason.NATURAL);
                boolean fits = true;
                for (String w : how) {
                    if (w.startsWith("own") && !(e instanceof TamableAnimal || e instanceof AbstractHorse)) fits = false;
                    if (w.contains("harness") && !kind.equals("happy_ghast") || w.contains("wolf_armor") && !kind.equals("wolf")) fits = false;
                    if (w.contains("saddle") && (kind.equals("wolf") || kind.equals("cat") || kind.equals("parrot") || kind.equals("happy_ghast") || kind.contains("llama"))) fits = false;
                }
                if (fits) one(kind, item, how);
            }
        // Collars and wool, wolves' armour, horns of milk, stew, golems, creepers and their like.
        for (String[] f : new String[][] {{"wolf", "blue_dye*3"}, {"wolf", "red_dye*3"}, {"cat", "blue_dye*3"}, {"cat", "red_dye*3"}, {"wolf", "armadillo_scute*3"}}) for (String[] how : new String[][] {{}, {"own=1"}, {"own=1", "sits=1", "wear=6:minecraft:wolf_armor[damage=40]"}, {"own=1", "sits=1"}}) if (!f[0].equals("cat") || how.length != 3) one(f[0], f[1], how);
        String[][] rest = {
            {"sheep", "shears"}, {"sheep", "shears", "baby=1"}, {"sheep", "shears[damage=237]"}, {"sheep", "white_dye*3"}, {"sheep", "lime_dye*3"}, {"sheep", "lime_dye*3", "sync=18,16"}, {"sheep", "shears", "sync=18,16"},
            {"mooshroom", "bowl*2"}, {"mooshroom", "bowl"}, {"mooshroom", "bowl*2", "baby=1"}, {"mooshroom", "shears"}, {"mooshroom", "shears", "baby=1"}, {"mooshroom", "poppy*2"}, {"mooshroom", "poppy*2", "sync=18,1"}, {"mooshroom", "azure_bluet*2", "sync=18,1", "baby=1"}, {"mooshroom", "stick", "sync=18,1"}, {"mooshroom", "bucket*2"},
            {"cow", "bucket"}, {"cow", "bucket*3"}, {"cow", "bucket*3", "baby=1"}, {"goat", "bucket*3"}, {"goat", "bucket*3", "sync=18,1"}, {"goat", "bucket", "baby=1"},
            {"snow_golem", "shears"}, {"snow_golem", "shears", "sync=16,0"}, {"bogged", "shears"}, {"bogged", "shears", "sync=16,1"}, {"iron_golem", "iron_ingot*3", "health=50"}, {"iron_golem", "iron_ingot*3", "health=80"},
            {"creeper", "flint_and_steel"}, {"creeper", "flint_and_steel[damage=63]"}, {"creeper", "fire_charge*2"}, {"creeper", "stick"},
            {"zombie_villager", "golden_apple*2"}, {"zombie_villager", "golden_apple*2", "effect=weakness,300,0"}, {"zombie_villager", "golden_apple*2", "effect=weakness,300,0", "baby=1"},
            {"copper_golem", "shears"}, {"copper_golem", "shears", "wear=5:minecraft:poppy"}, {"copper_golem", "", "wear=0:minecraft:apple*3"}, {"copper_golem", "honeycomb*3"}, {"copper_golem", "iron_axe"}, {"copper_golem", "iron_axe", "sync=16,2"},
            {"allay", "cookie*3"}, {"allay", "", "wear=0:minecraft:apple"}, {"allay", "cookie*3", "wear=0:minecraft:apple"}, {"allay", "amethyst_shard*3"}, {"allay", "amethyst_shard*3", "sync=16,1"}, {"allay", "amethyst_shard*3", "sync=16,1", "sync=17,0"},
            {"piglin", "gold_ingot*3"}, {"piglin", "gold_ingot*3", "baby=1"}, {"piglin", "gold_nugget"}, {"armadillo", "brush"}, {"armadillo", "brush[damage=60]"}, {"armadillo", "brush", "baby=1"}, {"armadillo", "brush", "sync=18,1"},
            {"sulfur_cube", "stone*3"}, {"sulfur_cube", "tnt*3"}, {"sulfur_cube", "shears", "wear=6:minecraft:stone"}, {"sulfur_cube", "flint_and_steel", "wear=6:minecraft:tnt"}, {"sulfur_cube", "fire_charge*2", "wear=6:minecraft:tnt"}, {"sulfur_cube", "bucket*2"}, {"sulfur_cube", "bucket", "baby=1"}, {"sulfur_cube", "lead", "wear=6:minecraft:stone"},
            {"cod", "water_bucket"}, {"salmon", "water_bucket"}, {"tropical_fish", "water_bucket", "sync=17,65536"}, {"pufferfish", "water_bucket", "health=2"}, {"axolotl", "water_bucket", "sync=18,3", "age=-500"}, {"axolotl", "water_bucket", "led=1"}, {"tadpole", "water_bucket"}, {"cod", "water_bucket", "silent=1", "stays=1"},
            {"panda", "bamboo*3", "sync=23,16"}, {"panda", "", "sync=23,16"}, {"panda", "bamboo*3", "sync=23,8"}, {"panda", "bamboo*3", "after=1"}, {"panda", "bamboo*3", "wear=0:minecraft:cake", "age=500"},
            {"villager", "", "sync=18,3"}, {"wandering_trader", ""}, {"wandering_trader", "emerald*3"}};
        for (String[] r : rest) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (InteractionHand h : InteractionHand.values()) if (h == MAIN || mode == GameType.SURVIVAL) one(r[0], r[1], mode, h, 3, Arrays.copyOfRange(r, 2, r.length));
    }

    /** Armour stands, frames, cushions, boats and carts. */
    static void stands() {
        String[] things = {"", "stick*3", "iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots", "shield", "carved_pumpkin*3", "elytra", "name_tag", "name_tag[custom_name=\"Bob\"]", "saddle"};
        String[][] worn = {{}, {"wear=5:minecraft:gold_helmet".replace("gold_", "golden_"), "wear=4:minecraft:golden_chestplate", "wear=3:minecraft:golden_leggings", "wear=2:minecraft:golden_boots"}, {"wear=0:minecraft:apple", "wear=1:minecraft:torch*2", "sync=15,4"}, {"sync=15,5", "wear=5:minecraft:skeleton_skull"}, {"sync=15,16"}};
        for (String thing : things) for (String[] on : worn) for (double up : new double[] {0.2, 0.7, 1.2, 1.8}) {
            if (!thing.isEmpty() && up != 0.7) continue;
            GameType mode = turn++ % 4 == 3 ? GameType.CREATIVE : GameType.SURVIVAL;
            ServerPlayer p = clicker("stand/" + thing + "/" + String.join(" ", on) + "/" + up, mode, MAIN, thing);
            Entity e = Play.spawn("minecraft:armor_stand", 0.9, 64.0, 2.0);
            Play.tune(e, "lived=1");
            if (on.length > 0) Play.tune(e, on);
            Play.settle(p);
            Play.interact(p, e, MAIN, new Vec3(0.1, up, -0.2));
            Play.interact(p, e, MAIN, new Vec3(0.1, up, -0.2));
        }
        for (String kind : new String[] {"oak_boat", "bamboo_raft", "oak_chest_boat", "minecart", "chest_minecart", "hopper_minecart", "furnace_minecart", "tnt_minecart", "command_block_minecart", "spawner_minecart", "interaction", "cushion"}) for (String thing : new String[] {"", "coal*3", "stick", "lead", "shears"}) for (int way = 0; way < 4; way++) {
            GameType mode = way == 3 ? GameType.CREATIVE : GameType.SURVIVAL;
            ServerPlayer p = clicker("ride " + kind + "/" + thing + "/" + way, mode, MAIN, thing);
            Entity e = Play.spawn("minecraft:" + kind, 0.9, 64.0, 2.0);
            if (way == 2) { Entity pig = Play.spawn("minecraft:pig", 0.9, 64.0, 2.0); Play.tune(pig, "on=2"); }
            Play.settle(p);
            if (way == 1) Play.set(p, "sneak=1");
            click(p, e, MAIN);
            click(p, e, MAIN);
        }
    }

    /** Leads: taking somebody along, tying them to another, letting go. */
    static void leads() {
        String[] kinds = {"cow", "zombie", "wolf", "bat", "squid", "villager", "horse", "hoglin", "oak_boat", "iron_golem", "happy_ghast", "camel", "turtle", "panda", "axolotl", "strider"};
        for (String kind : kinds) for (String item : new String[] {"", "lead*2", "shears", "shears[damage=237]", "stick"}) for (int way = 0; way < 6; way++) {
            GameType mode = way == 5 ? GameType.CREATIVE : GameType.SURVIVAL;
            ServerPlayer p = clicker("lead " + kind + "/" + item + "/" + way, mode, MAIN, item);
            Entity e = Play.spawn("minecraft:" + kind, 0.9, 64.0, 2.0);
            Entity pig = Play.spawn("minecraft:pig", 2.5, 64.0, 1.0);
            Entity sheep = Play.spawn("minecraft:sheep", way == 3 ? 14.0 : -1.5, 64.0, 1.0);
            if (way == 1 || way == 5) Play.tune(e, "led=1");
            if (way == 2 || way == 3) { Play.tune(pig, "led=1"); Play.tune(sheep, "led=1"); }
            if (way == 4) { Play.tune(pig, "led=2"); Play.tune(sheep, "led=2"); Play.tune(e, "led=3"); }
            Play.settle(p);
            if (way == 2 || way == 3) Play.set(p, "sneak=1");
            click(p, e, MAIN);
            click(p, e, MAIN);
        }
    }

    /** Item frames, and knots of leads on a fence. */
    static void frames() {
        for (String kind : new String[] {"item_frame", "glow_item_frame", "painting"}) for (String item : new String[] {"", "stick*3", "diamond_sword[damage=5]", "name_tag[custom_name=\"Bob\"]", "lead*2", "shears", "filled_map"}) for (String how : new String[] {"", "fixed=1", "silent=1"}) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            if (kind.equals("painting") && how.startsWith("fixed")) continue;
            ServerPlayer p = clicker(kind + "/" + item + "/" + how, mode, turn++ % 5 == 0 ? OFF : MAIN, item);
            Entity e = Play.spawn("minecraft:" + kind, 0.9, 64.0, 2.0);
            Play.tune(e, how.isEmpty() ? new String[] {"lived=1"} : new String[] {"lived=1", how});
            Play.settle(p);
            // Once around, and one more.
            for (int n = 0; n < (item.startsWith("stick") ? 10 : 2); n++) click(p, e, turn % 5 == 1 ? OFF : MAIN);
        }
        for (String kind : new String[] {"cow", "zombie", "villager", "oak_boat"}) for (String item : new String[] {"", "lead*2", "shears", "shears[damage=237]", "stick"}) for (int way = 0; way < 8; way++) {
            ServerPlayer p = clicker("knot " + kind + "/" + item + "/" + way, way == 7 ? GameType.CREATIVE : GameType.SURVIVAL, MAIN, item);
            Entity knot = Play.spawn("minecraft:leash_knot", 0.9, 64.0, 2.0);
            Entity e = Play.spawn("minecraft:" + kind, 2.5, 64.0, 1.0);
            Entity sheep = Play.spawn("minecraft:sheep", way == 3 ? 14.0 : -1.5, 64.0, 1.0);
            if (way == 1 || way == 3 || way == 5) Play.tune(e, "led=1");
            if (way == 2 || way == 4 || way == 7) Play.tune(e, "led=2");
            if (way >= 2) Play.tune(sheep, way == 5 || way == 6 ? "led=2" : "led=1");
            if (way == 6) Play.tune(knot, "silent=1");
            Play.settle(p);
            if (way == 4 || way == 6) Play.set(p, "sneak=1");
            click(p, knot, MAIN);
            // Who is led no more leaves no knot behind, and a server finds nothing to click on then.
            if (!knot.isRemoved()) click(p, knot, MAIN);
        }
    }
}
