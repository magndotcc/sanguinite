package mcentityfixtures;

import java.nio.file.*;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;

/** Records what every item does in a player's hands: `Uses OUT [GROUP ...]`. */
public final class Uses {
    static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;
    static long seed = 1000;

    interface Group { void run() throws Exception; }
    static final Map<String, Group> GROUPS = new LinkedHashMap<>();
    static {
        // The place in this list makes the seeds: new groups go to the end.
        GROUPS.put("throwing", Uses::throwing);
        GROUPS.put("eating", Uses::eating);
        GROUPS.put("ranged", Uses::ranged);
        GROUPS.put("held", Uses::held);
        GROUPS.put("buckets", Uses::buckets);
        GROUPS.put("attacks", Uses::attacks);
        GROUPS.put("blocking", Uses::blocking);
        GROUPS.put("rams", Uses::rams);
        GROUPS.put("saving", Uses::saving);
        GROUPS.put("spears", Uses::spears);
        GROUPS.put("placing", Uses::placing);
        GROUPS.put("clicks", Clicks::clicks);
        GROUPS.put("beasts", Clicks::beasts);
        GROUPS.put("stands", Clicks::stands);
        GROUPS.put("leads", Clicks::leads);
        GROUPS.put("digging", Digs::digging);
        GROUPS.put("frames", Clicks::frames);
        GROUPS.put("hands", Hands::hands);
        GROUPS.put("picking", Hands::picking);
        GROUPS.put("clones", Hands::clones);
        GROUPS.put("claims", Hands::claims);
        GROUPS.put("handticks", Hands::handticks);
        GROUPS.put("sticks", Hands::sticks);
        GROUPS.put("wearing", Hands::wearing);
        GROUPS.put("treading", Treads::treading);
        GROUPS.put("cubes", Treads::cubes);
        GROUPS.put("bursts", Treads::bursts);
        GROUPS.put("spins", Treads::spins);
        GROUPS.put("masters", Things::masters);
        GROUPS.put("dragonparts", Treads::dragonparts);
        GROUPS.put("dragonspears", Treads::dragonspears);
        GROUPS.put("leashticks", Pulls::leashticks);
        GROUPS.put("mending", Mouths::mending);
        GROUPS.put("mouths", Mouths::mouths);
        GROUPS.put("fishing", Flights::fishing);
        GROUPS.put("rockets", Flights::rockets);
        GROUPS.put("edges", Flights::edges);
        GROUPS.put("rods", Flights::rods);
        GROUPS.put("barding", Hands::barding);
        GROUPS.put("hanging", Things::hanging);
        GROUPS.put("cushions", Things::cushions);
        GROUPS.put("floating", Things::floating);
        GROUPS.put("mobbuckets", Things::mobbuckets);
        GROUPS.put("bundles", Things::bundles);
        GROUPS.put("eaten", Extremes::eaten);
        GROUPS.put("creative", Extremes::creative);
        GROUPS.put("struck", Extremes::struck);
        GROUPS.put("shot", Extremes::shot);
        GROUPS.put("warded", Extremes::warded);
        GROUPS.put("bundlepicks", Things::bundlepicks);
        GROUPS.put("brushes", Things::brushes);
        GROUPS.put("debugging", Things::debugging);
        GROUPS.put("cauldrons", Things::cauldrons);
        GROUPS.put("playerfiles", Saved::playerfiles);
        GROUPS.put("mined", Extremes::mined);
        GROUPS.put("transforming", Transforms::transforming);
        for (int part = 0; part < 12; part++) { int n = part; GROUPS.put("table" + n, () -> Matrix.table(n)); }
        for (int part = 0; part < 4; part++) { int n = part; GROUPS.put("holders" + n, () -> Matrix.holders(n)); }
        GROUPS.put("signs", Boards::signs);
        GROUPS.put("shelves", Boards::shelves);
        GROUPS.put("brawls", Brawls::brawls);
        GROUPS.put("farms", Farms::farms);
        GROUPS.put("loaded", Extremes::loaded);
        GROUPS.put("hitdecor", Extremes::hitdecor);
        for (int part = 0; part < 4; part++) { int n = part; GROUPS.put("breaks" + n, () -> Breaks.breaks(n)); }
    }

    public static void main(String[] a) throws Exception {
        try {
            Support.start();
            Play.level = UseLevel.create();
            Rig.level = Play.level;
            Path to = Path.of(a[0]);
            Files.deleteIfExists(to.resolve("error.txt"));
            for (var g : GROUPS.entrySet()) {
                if (a.length > 1 && !Arrays.asList(a).subList(1, a.length).contains(g.getKey())) continue;
                seed = 1000L * (1 + new ArrayList<>(GROUPS.keySet()).indexOf(g.getKey()));
                Play.open(to.resolve(g.getKey() + ".txt"));
                g.getValue().run();
                Play.close(g.getKey());
            }
            if (!Clicks.BAD.isEmpty()) { Clicks.BAD.forEach(Rig.TELL::println); System.exit(1); }
        } catch (Throwable t) {
            for (Throwable c = t; c != null; c = c.getCause()) {
                Rig.TELL.println("Caused " + c);
                for (int i = 0; i < Math.min(16, c.getStackTrace().length); i++) Rig.TELL.println("  at " + c.getStackTrace()[i]);
            }
            System.exit(1);
        }
        System.exit(0);
    }

    static String hand(InteractionHand h) { return h == MAIN ? "main" : "off"; }
    /** A world with one player who holds `what`. */
    static ServerPlayer holder(String name, GameType mode, InteractionHand h, String what, float yaw, float pitch) {
        Play.begin(name + "/" + mode.getName() + "/" + hand(h), seed++);
        ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, yaw, pitch);
        Play.give(p, Play.cell(h), what);
        return p;
    }

    /** Everything thrown at once. */
    static void throwing() {
        String[] items = {"egg", "blue_egg", "brown_egg", "snowball", "ice_ball", "ender_pearl", "experience_bottle", "wind_charge",
            "splash_potion[potion_contents={potion:poison}]", "lingering_potion[potion_contents={potion:healing}]"};
        for (String item : items) for (GameType mode : GameType.values()) for (InteractionHand h : InteractionHand.values()) {
            String max = item.contains("potion[") ? "" : "*7";
            ServerPlayer p = holder(item, mode, h, "minecraft:" + item + max, 33.0f, -12.5f);
            Play.settle(p);
            Play.use(p, h);
            // Again at once: a cooldown, where the item has one.
            Play.use(p, h);
            Play.hold(p, 10);
            Play.use(p, h);
            Play.hold(p, 11);
            Play.use(p, h);
        }
        for (String item : items) {
            ServerPlayer p = holder(item + "/last, moving", GameType.SURVIVAL, MAIN, "minecraft:" + item, -140.0f, 61.0f);
            Play.settle(p);
            Play.set(p, "ground=0", "v=0.1,-0.3,0.2");
            Play.use(p, MAIN);
            Play.use(p, MAIN);
        }
    }

    /** Bows, crossbows and tridents. */
    static void ranged() {
        String[] bows = {"bow", "bow[enchantments={power:5,punch:2,flame:1,unbreaking:3}]", "bow[enchantments={infinity:1}]", "bow[damage=383]"};
        String[] ammo = {"", "arrow*3", "arrow", "spectral_arrow*2", "tipped_arrow[potion_contents={potion:strong_turtle_master}]*5"};
        for (String bow : bows) for (String shot : ammo) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (int ticks : new int[] {1, 3, 9, 20, 33}) {
            InteractionHand h = ticks == 9 ? OFF : MAIN;
            ServerPlayer p = holder(bow + "/" + shot + "/" + ticks, mode, h, "minecraft:" + bow, 33.0f, -12.5f);
            if (!shot.isEmpty()) Play.give(p, ticks == 20 && h == MAIN ? 40 : 14, "minecraft:" + shot);
            Play.settle(p);
            Play.use(p, h);
            Play.hold(p, ticks);
            Play.release(p);
            Play.use(p, h);
            Play.hold(p, 5);
            Play.cancel(p);
        }
        String[] crossbows = {"crossbow", "crossbow[enchantments={quick_charge:1,multishot:1}]", "crossbow[enchantments={quick_charge:3,piercing:4,unbreaking:3}]", "crossbow[damage=464,enchantments={quick_charge:2,multishot:1}]"};
        String[] loads = {"", "arrow*3", "arrow", "spectral_arrow*2", "tipped_arrow[potion_contents={potion:healing}]*5", "firework_rocket[fireworks={flight_duration:2,explosions:[{shape:star,colors:[I;255]}]}]*4"};
        for (String bow : crossbows) for (String shot : loads) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (int ticks : new int[] {4, 13, 40}) {
            InteractionHand h = ticks == 40 && !shot.startsWith("firework") ? OFF : MAIN;
            ServerPlayer p = holder(bow + "/" + shot + "/" + ticks, mode, h, "minecraft:" + bow, -50.0f, 25.0f);
            // Rockets only count in the other hand.
            if (!shot.isEmpty()) Play.give(p, shot.startsWith("firework") && ticks != 4 ? 40 : 14, "minecraft:" + shot);
            Play.settle(p);
            Play.use(p, h);
            Play.hold(p, ticks);
            Play.release(p);
            Play.use(p, h);
            Play.hold(p, 26);
            Play.release(p);
            Play.use(p, h);
        }
        String[] tridents = {"trident", "trident[damage=248]", "trident[damage=249]", "trident[enchantments={loyalty:3,impaling:2,unbreaking:3}]", "trident[enchantments={riptide:1}]", "trident[enchantments={riptide:3,unbreaking:3}]", "trident[enchantments={channeling:1}]"};
        for (String trident : tridents) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (String rain : new String[] {"", "rain=1"}) for (int ticks : new int[] {9, 10, 30}) {
            InteractionHand h = ticks == 30 ? OFF : MAIN;
            ServerPlayer p = holder(trident + "/" + rain + "/" + ticks, mode, h, "minecraft:" + trident, 110.0f, -30.0f);
            if (!rain.isEmpty()) Play.world(rain);
            Play.settle(p);
            if (ticks == 10) Play.set(p, "ground=0");
            Play.use(p, h);
            Play.hold(p, ticks);
            Play.release(p);
            Play.use(p, h);
        }
    }

    /** What is held up or blown: spyglass, horns, shield; and things without a use. */
    static void held() {
        List<String> items = new ArrayList<>(List.of("spyglass", "shield", "stick", "stone", "goat_horn", "iron_pickaxe", "stick[blocks_attacks={}]", "goat_horn[!instrument]"));
        for (String horn : new String[] {"ponder", "sing", "seek", "feel", "admire", "call", "yearn", "dream"}) items.add("goat_horn[instrument=" + horn + "_goat_horn]");
        for (String item : items) for (GameType mode : GameType.values()) for (InteractionHand h : InteractionHand.values()) {
            ServerPlayer p = holder(item, mode, h, "minecraft:" + item, 10.0f, 20.0f);
            Play.settle(p);
            Play.use(p, h);
            Play.hold(p, 7);
            Play.use(p, h);
            Play.release(p);
            Play.use(p, h);
            Play.hold(p, 141);
            Play.use(p, h);
            if (item.equals("spyglass")) { Play.hold(p, 1200); Play.hold(p, 1); }
            Play.give(p, Play.cell(h), "minecraft:apple");
            Play.hold(p, 1);
            Play.use(p, h);
        }
    }

    /** Buckets of water, lava and nothing, and bottles, on all that holds or gives way to them. */
    static void buckets() {
        String[] scenes = {"", "water", "water[level=3]", "lava", "lava[level=2]", "powder_snow", "stone_slab[type=bottom,waterlogged=true]", "stone_slab[type=bottom]", "stone_slab[type=double]", "barrier[waterlogged=true]", "barrier",
            "oak_stairs", "fire", "seagrass", "kelp", "snow[layers=1]", "snow[layers=5]", "water_cauldron[level=3]", "bubble_column", "end_portal", "lit", "stone", "oak_sign", "oak_leaves[waterlogged=true,distance=1]"};
        String[] items = {"bucket", "bucket*5", "water_bucket", "lava_bucket", "glass_bottle", "glass_bottle*3"};
        for (String scene : scenes) for (String item : items) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (int sneak = 0; sneak < 2; sneak++) {
            if (sneak == 1 && !item.contains("r_") && !item.startsWith("lava")) continue;
            InteractionHand h = item.contains("*") ? OFF : MAIN;
            ServerPlayer p = holder(scene + "/" + item + "/" + sneak, mode, h, "minecraft:" + item, 0.0f, 38.0f);
            if (!scene.isEmpty()) Play.put(0, 64, 2, "minecraft:" + (scene.equals("lit") ? "campfire[lit=true]" : scene));
            Play.settle(p);
            if (sneak == 1) Play.set(p, "sneak=1");
            Play.use(p, h);
            Play.use(p, h);
        }
        // No room, out of reach, into the air, protected ground, and players who may not build.
        for (String item : new String[] {"bucket*5", "bucket", "water_bucket", "lava_bucket", "glass_bottle*3"}) {
            for (String how : new String[] {"full", "short", "long", "up", "shielded", "adventure", "allowed", "tag", "state", "wrong"}) {
                boolean adventure = how.equals("adventure") || how.equals("allowed") || how.equals("tag") || how.equals("state") || how.equals("wrong");
                String on = switch (how) {
                    case "allowed" -> "[can_place_on={blocks:[stone,water]}]";
                    case "tag" -> "[can_place_on={blocks:'#base_stone_overworld'}]";
                    case "state" -> "[can_place_on=[{state:{level:{min:'0',max:'3'}}},{state:{level:'9'}}]]";
                    case "wrong" -> "[can_place_on={blocks:dirt}]";
                    default -> "";
                };
                int star = item.indexOf('*');
                String full = star < 0 ? item + on : item.substring(0, star) + on + item.substring(star);
                for (String scene : new String[] {"stone", "water"}) {
                    ServerPlayer p = holder(how + "/" + scene + "/" + full, adventure ? GameType.ADVENTURE : GameType.SURVIVAL, MAIN, "minecraft:" + full, 0.0f, how.equals("up") ? -60.0f : 38.0f);
                    Play.put(0, 64, 2, "minecraft:" + scene);
                    if (how.equals("full")) for (int c = 1; c < 36; c++) Play.give(p, c, "minecraft:stick*64");
                    if (how.equals("shielded")) Play.world("shielded=0,64,2");
                    Play.settle(p);
                    if (how.equals("short")) Play.set(p, "reach=1.5");
                    if (how.equals("long")) Play.set(p, "reach=40", "rot=0,8");
                    Play.use(p, MAIN);
                    Play.use(p, MAIN);
                }
            }
        }
    }

    static final String[] ARMS = {"stick", "wooden_sword", "iron_sword[enchantments={sharpness:5,knockback:2,fire_aspect:2,sweeping_edge:3,unbreaking:3}]", "diamond_axe", "netherite_axe[enchantments={smite:4,bane_of_arthropods:3}]",
        "trident[enchantments={impaling:5}]", "mace", "mace[enchantments={density:5}]", "mace[enchantments={breach:4,fire_aspect:1}]", "iron_sword[damage=249]", "golden_hoe", "iron_pickaxe[damage=100]"};

    /** Hits with everything on all kinds of things: strength, crits, sweeps, knockback, maces. */
    static void attacks() {
        String[] ways = {"", "strength=3", "strength=9", "sprint=1", "ground=0 fall=1.0", "ground=0 fall=2.0", "ground=0 fall=4.5 v=0.1,-0.6,0.2", "ground=0 fall=12.0", "known=0.3,0,0", "ground=0 fall=2.0 effect=blindness,200,0", "effect=strength,200,1", "ground=0 fall=3.0 glide=1"};
        for (String arm : ARMS) for (String way : ways) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            if (mode == GameType.CREATIVE && !(way.isEmpty() || way.contains("4.5"))) continue;
            ServerPlayer p = holder(arm + "/" + way, mode, MAIN, "minecraft:" + arm, 20.0f, 5.0f);
            var target = Play.spawn("minecraft:pig", 0.2, 64.0, 2.0);
            var other = Play.spawn("minecraft:zombie", 1.0, 64.0, 2.2);
            var far = Play.spawn("minecraft:spider", 2.6, 64.0, 3.9);
            Play.tune(target, "ground=1", "v=0.05,0.0,-0.02");
            Play.tune(other, "ground=1");
            Play.settle(p);
            if (!way.isEmpty()) Play.set(p, way.split(" "));
            Play.attack(p, target);
            Play.hold(p, 1);
            Play.attack(p, other);
            Play.set(p, "strength=40");
            Play.attack(p, far);
        }
        String[] targets = {"zombie", "spider", "wind_charge", "fireball", "item", "arrow", "ender_dragon", "chicken", "iron_golem", "sulfur_cube", "falling_block", "tnt", "end_crystal", "enderman", "experience_orb"};
        for (String to : targets) for (String arm : new String[] {"stick", "iron_sword[enchantments={sharpness:5,knockback:2,fire_aspect:2,sweeping_edge:3,unbreaking:3}]", "mace"}) {
            ServerPlayer p = holder(to + "/" + arm, GameType.SURVIVAL, MAIN, "minecraft:" + arm, 20.0f, 5.0f);
            var target = Play.spawn("minecraft:" + to, 0.2, 64.0, 2.0);
            Play.settle(p);
            Play.set(p, "ground=0", "fall=2.5");
            Play.attack(p, target);
            Play.set(p, "strength=40", "ground=1");
            Play.attack(p, target);
        }
        // Players: armour that wears, and is worn out, game modes, and those who hold no weapon.
        String[] worn = {"", "36:iron_boots 37:iron_leggings 38:iron_chestplate 39:iron_helmet", "38:netherite_chestplate[enchantments={protection:4,thorns:3}]", "38:leather_chestplate[damage=79] 39:turtle_helmet[enchantments={unbreaking:3}]"};
        for (String wear : worn) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE, GameType.ADVENTURE}) for (String arm : new String[] {"iron_sword", "mace", "diamond_axe[enchantments={sharpness:3}]"}) for (String way : new String[] {"sprint=1", "ground=0 fall=4.0"}) {
            Play.begin("player " + wear + "/" + arm + "/" + way + "/" + mode.getName(), seed++);
            // The first player's items are written down: here they belong to the one who is hit.
            ServerPlayer him = Play.player(mode, 0.2, 64.0, 2.0, 180.0f, 0.0f);
            ServerPlayer p = Play.player(GameType.SURVIVAL, 0.5, 64.0, 0.5, 20.0f, 5.0f);
            Play.give(p, 0, "minecraft:" + arm);
            if (!wear.isEmpty()) for (String w : wear.split(" ")) Play.give(him, Integer.parseInt(w.substring(0, 2)), "minecraft:" + w.substring(3));
            Play.settle(him);
            Play.settle(p);
            // Enough life to stay alive: a player's death is told to everybody in the chat.
            Play.set(him, "effect=health_boost,9999,19", "health=90");
            Play.set(p, way.split(" "));
            Play.attack(p, him);
            Play.set(p, "strength=40");
            Play.attack(p, him);
        }
    }

    /** Shields held up, by players and mobs, against blows from every side and of every sort. */
    /** What a blow into a shield does to those who strike hard themselves. How hoglins toss somebody is mcbrain's. */
    static void rams() {
        for (String kind : new String[] {"ravager", "vindicator", "zombie", "iron_golem", "warden", "goat"}) for (InteractionHand h : InteractionHand.values()) for (float amount : new float[] {0.0f, 2.0f, 12.0f}) for (int way = 0; way < 4; way++) {
            ServerPlayer p = holder("ram " + kind + "/" + amount + "/" + way, GameType.SURVIVAL, h, "minecraft:shield", way == 1 ? 60.0f : 0.0f, 10.0f);
            var by = Play.spawn("minecraft:" + kind, way == 2 ? 1.5 : 0.5, 64.0, 2.5);
            Play.settle(p);
            Play.set(p, "effect=health_boost,9999,19", "health=90");
            Play.use(p, h);
            Play.hold(p, way == 3 ? 2 : 6);
            for (int n = 0; n < 4; n++) {
                Play.hurt(p, "mob_attack", amount, by, by, null);
                Play.set(p, "rest=1");
            }
        }
    }
    static void blocking() {
        String shield = "minecraft:shield[enchantments={unbreaking:1}]";
        for (InteractionHand h : InteractionHand.values()) for (float yaw : new float[] {0, 45, 89, 91, 135, 180, 270}) for (int held : new int[] {3, 5, 40}) {
            ServerPlayer p = holder("side " + yaw + "/" + held, GameType.SURVIVAL, h, shield, yaw, 10.0f);
            var by = Play.spawn("minecraft:zombie", 0.5, 64.0, 2.0);
            Play.settle(p);
            Play.set(p, "effect=health_boost,9999,19", "health=90");
            Play.use(p, h);
            Play.hold(p, held);
            Play.hurt(p, "mob_attack", 5.0f, by, by, null);
            Play.set(p, "rest=1");
            Play.hurt(p, "mob_attack", 2.0f, by, by, null);
        }
        for (String type : kinds()) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            ServerPlayer p = holder("kind " + type, mode, OFF, "minecraft:shield", 0.0f, 0.0f);
            var by = Play.spawn("minecraft:husk", 0.4, 64.0, 2.0);
            var arrow = Play.spawn("minecraft:arrow", 0.5, 65.0, 1.5);
            Play.tune(arrow, "v=0.1,0.0,-1.2");
            Play.settle(p);
            Play.set(p, "effect=health_boost,9999,19", "health=90");
            Play.use(p, OFF);
            Play.hold(p, 6);
            Play.hurt(p, type, 4.0f, by, by, null);
            Play.set(p, "rest=1");
            Play.hurt(p, type, 4.0f, arrow, by, null);
            Play.set(p, "rest=1");
            Play.hurt(p, type, 6.5f, null, null, new net.minecraft.world.phys.Vec3(1.0, 64.0, 3.0));
            Play.set(p, "rest=1");
            Play.hurt(p, type, 1.5f, null, null, null);
        }
        for (int pierce = 0; pierce < 3; pierce++) for (float amount : new float[] {0.0f, 1.0f, 7.0f}) {
            ServerPlayer p = holder("arrow " + pierce + "/" + amount, GameType.SURVIVAL, OFF, "minecraft:shield", 0.0f, 0.0f);
            var arrow = Play.spawn("minecraft:arrow", 0.5, 65.0, 1.5);
            var snow = Play.spawn("minecraft:snowball", 0.5, 65.0, 1.5);
            Play.tune(arrow, "v=0.1,0.0,-1.2", "pierce=" + pierce);
            Play.settle(p);
            Play.set(p, "effect=health_boost,9999,19", "health=90");
            Play.use(p, OFF);
            Play.hold(p, 6);
            Play.hurt(p, "arrow", amount, arrow, null, null);
            Play.set(p, "rest=1");
            Play.hurt(p, "thrown", amount, snow, null, null);
        }
        // Weapons that knock shields down; what the attacker is using instead does not.
        String[] arms = {"iron_axe", "diamond_axe[enchantments={sharpness:5}]", "iron_sword", "stick[weapon={disable_blocking_for_seconds:0.4f}]", "stick[weapon={disable_blocking_for_seconds:0.02f}]"};
        String[] shields = {"shield", "shield[damage=333]", "stick[blocks_attacks={}]", "stick[blocks_attacks={disable_cooldown_scale:0.0f}]",
            "iron_sword[blocks_attacks={block_delay_seconds:0.5f,disable_cooldown_scale:2.5f,damage_reductions:[{horizontal_blocking_angle:60.0f,base:1.0f,factor:0.25f},{type:\"minecraft:mob_attack\",base:0.5f,factor:0.1f}],item_damage:{threshold:0.5f,base:2.0f,factor:1.5f},block_sound:\"minecraft:entity.cat.purr\",disabled_sound:\"minecraft:block.anvil.land\"}]"};
        for (String up : shields) for (String arm : arms) for (String by : new String[] {"zombie", "zombie using", "player"}) {
            ServerPlayer p = holder("down " + up.split("\\[")[0] + "/" + arm + "/" + by, GameType.SURVIVAL, OFF, "minecraft:" + up, 5.0f, 0.0f);
            net.minecraft.world.entity.LivingEntity him;
            if (by.equals("player")) {
                ServerPlayer q = Play.player(GameType.SURVIVAL, 0.6, 64.0, 2.4, 180.0f, 0.0f);
                Play.give(q, 0, "minecraft:" + arm);
                him = q;
            } else {
                him = (net.minecraft.world.entity.LivingEntity) Play.spawn("minecraft:zombie", 0.6, 64.0, 2.4);
                Play.tune(him, "wear=0:minecraft:" + arm, "wear=1:minecraft:spyglass");
                if (by.length() > 6) Play.tune(him, "using=1,3");
            }
            Play.settle(p);
            Play.set(p, "effect=health_boost,9999,19", "health=90");
            if (him instanceof ServerPlayer q) Play.settle(q);
            Play.use(p, OFF);
            Play.hold(p, 11);
            if (him instanceof ServerPlayer q) {
                Play.attack(q, p);
                Play.set(p, "rest=1");
                Play.set(q, "strength=30", "ground=0", "fall=1.0");
                Play.attack(q, p);
            } else {
                Play.hurt(p, "mob_attack", 6.0f, him, him, null);
                Play.set(p, "rest=1");
                Play.hurt(p, "mob_attack", 3.0f, him, him, null);
            }
            Play.use(p, OFF);
            Play.hold(p, 12);
        }
        // Mobs hold shields up as well; nothing of theirs wears.
        for (String mob : new String[] {"zombie", "pillager", "skeleton"}) for (float head : new float[] {0, 100, 180}) for (int held : new int[] {2, 9}) for (String arm : new String[] {"iron_axe", "iron_sword", "mace"}) {
            ServerPlayer p = holder("mob " + mob + "/" + head + "/" + held + "/" + arm, GameType.SURVIVAL, MAIN, "minecraft:" + arm, 0.0f, 0.0f);
            var him = Play.spawn("minecraft:" + mob, 0.6, 64.0, 2.4);
            Play.tune(him, "ground=1", "wear=1:minecraft:shield", "using=1," + held, "head=" + head);
            Play.settle(p);
            Play.set(p, "effect=health_boost,9999,19", "health=90");
            Play.attack(p, him);
            Play.tune(him, "rest=1");
            Play.set(p, "strength=40");
            Play.attack(p, him);
        }
    }
    static List<String> kinds() {
        return Play.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).keySet().stream().map(Object::toString).sorted().toList();
    }

    /** What keeps from death in a hand. */
    static void saving() {
        String[] kept = {"totem_of_undying", "stick[death_protection={}]*3", "stick[death_protection={death_effects:[{type:apply_effects,effects:[{id:speed,duration:90,amplifier:1},{id:poison,duration:50}],probability:0.6f},{type:play_sound,sound:\"minecraft:entity.cat.purr\"},{type:remove_effects,effects:\"minecraft:blindness\"},{type:clear_all_effects}]}]*2", "stick[death_protection={death_effects:[{type:teleport_randomly,diameter:6.0f}]}]"};
        for (String what : kept) for (InteractionHand h : InteractionHand.values()) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE, GameType.ADVENTURE}) for (String kind : new String[] {"mob_attack", "fall", "magic", "in_fire"}) {
            ServerPlayer p = holder("player " + what + "/" + kind, mode, h, "minecraft:" + what, 0.0f, 0.0f);
            var by = Play.spawn("minecraft:zombie", 0.4, 64.0, 2.0);
            Play.set(p, "effect=blindness,300,0", "effect=regeneration,40,0", "health=3");
            Play.settle(p);
            boolean near = kind.equals("mob_attack");
            Play.hurt(p, kind, 9.0f, near ? by : null, near ? by : null, null);
        }
        for (String what : kept) for (String mob : new String[] {"zombie", "cow", "villager"}) for (int slot = 0; slot < 2; slot++) for (String kind : new String[] {"player_attack", "fall", "generic_kill"}) {
            ServerPlayer p = holder("mob " + mob + "/" + what + "/" + kind + "/" + slot, GameType.SURVIVAL, MAIN, "minecraft:stick", 0.0f, 0.0f);
            var him = Play.spawn("minecraft:" + mob, 0.4, 64.0, 2.0);
            Play.tune(him, "ground=1", "effect=speed,200,0", "wear=" + slot + ":minecraft:" + what, "health=2");
            Play.settle(p);
            boolean near = kind.equals("player_attack");
            Play.hurt(him, kind, 7.0f, near ? p : null, near ? p : null, null);
        }
    }

    /** Spears: a thrust at a click, and held out while running or riding, by players and mobs. */
    static void spears() {
        String[] arms = {"wooden_spear", "iron_spear[enchantments={sharpness:3,knockback:1,fire_aspect:1}]", "netherite_spear[damage=2030]", "golden_spear[enchantments={lunge:3}]", "stick[piercing_weapon={deals_knockback:false,dismounts:true}]", "mace[piercing_weapon={}]"};
        String[] ways = {"", "strength=4", "strength=12", "sprint=1", "known=0.0,0.0,0.6", "ground=0 fall=3.0", "sneak=1", "food=4,0"};
        for (String arm : arms) for (String way : ways) for (GameType mode : GameType.values()) {
            if (!way.isEmpty() && mode != GameType.SURVIVAL) continue;
            ServerPlayer p = holder("thrust " + arm + "/" + way, mode, MAIN, "minecraft:" + arm, 0.0f, 12.0f);
            var one = Play.spawn("minecraft:pig", 0.5, 64.0, 2.9);
            var two = Play.spawn("minecraft:zombie", 0.7, 64.0, 3.9);
            var seat = Play.spawn("minecraft:pig", 0.3, 64.0, 4.4);
            var rider = Play.spawn("minecraft:skeleton", 0.3, 64.0, 4.4);
            Play.spawn("minecraft:item", 0.5, 64.5, 3.2);
            var ball = Play.spawn("minecraft:fireball", 0.6, 64.6, 3.4);
            Play.tune(rider, "on=" + seat.getId());
            Play.tune(one, "ground=1");
            Play.tune(two, "ground=1", "v=0.03,0.0,0.01");
            Play.settle(p);
            if (!way.isEmpty()) Play.set(p, way.split(" "));
            Play.stab(p);
            Play.hold(p, 1);
            Play.set(p, "strength=40");
            Play.stab(p);
        }
        // A wall between them, and one just behind the first.
        for (int wall = 1; wall < 4; wall++) {
            ServerPlayer p = holder("wall " + wall, GameType.SURVIVAL, MAIN, "minecraft:iron_spear", 0.0f, 5.0f);
            Play.put(0, 65, wall, "minecraft:glass");
            Play.spawn("minecraft:pig", 0.5, 64.8, 2.6);
            Play.spawn("minecraft:creeper", 0.5, 64.0, 4.2);
            Play.settle(p);
            Play.stab(p);
        }
        // Held out: how fast both go decides what happens, and for how long it has been held.
        String[] held = {"iron_spear", "wooden_spear[enchantments={sharpness:2,fire_aspect:1}]", "netherite_spear[damage=2030]"};
        for (String arm : held) for (InteractionHand h : InteractionHand.values()) for (double speed : new double[] {0.0, 0.24, 0.3, 0.6}) for (double theirs : new double[] {0.0, -0.3, 0.3}) for (int before : new int[] {0, 60}) {
            ServerPlayer p = holder("charge " + arm + "/" + speed + "/" + theirs + "/" + before, GameType.SURVIVAL, h, "minecraft:" + arm, 0.0f, 0.0f);
            var one = Play.spawn("minecraft:zombie", 0.5, 64.0, 3.4);
            var seat = Play.spawn("minecraft:cow", 0.8, 63.6, 3.9);
            var rider = Play.spawn("minecraft:husk", 0.8, 63.6, 3.9);
            Play.tune(rider, "on=" + seat.getId());
            Play.tune(one, "speed=0,0," + theirs, "ground=1");
            Play.settle(p);
            Play.use(p, h);
            Play.hold(p, before + 11);
            Play.set(p, "known=0,0," + speed);
            Play.hold(p, 1);
            Play.hold(p, 1);
            Play.hold(p, 8);
            Play.tune(one, "rest=1");
            Play.hold(p, 9);
            Play.release(p);
        }
        // Mobs do the same, with less reach and at lower speeds.
        for (String mob : new String[] {"zombie", "skeleton", "piglin"}) for (String arm : held) for (double speed : new double[] {0.0, 0.05, 0.12, 0.6}) for (String who : new String[] {"player", "pig", "shield"}) {
            Play.begin("mob charge " + mob + "/" + arm + "/" + speed + "/" + who, seed++);
            net.minecraft.world.entity.Entity him;
            if (who.equals("pig")) him = Play.spawn("minecraft:pig", 0.5, 64.0, 1.9);
            else {
                ServerPlayer q = Play.player(GameType.SURVIVAL, 0.5, 64.0, 1.9, 180.0f, 0.0f);
                Play.give(q, 40, "minecraft:shield");
                Play.settle(q);
                Play.set(q, "effect=health_boost,9999,19", "health=90");
                if (who.equals("shield")) { Play.use(q, OFF); Play.hold(q, 6); }
                him = q;
            }
            var by = (net.minecraft.world.entity.LivingEntity) Play.spawn("minecraft:" + mob, 0.5, 64.0, 0.5);
            Play.tune(by, "wear=0:minecraft:" + arm, "speed=0,0," + speed, "ground=1", "using=0,0");
            Play.wield(by, 9);
            Play.wield(by, 1);
            Play.wield(by, 5);
            Play.wield(by, 12);
        }
    }

    /** Items that become entities, and clicks on blocks: which hand, what is in the other, who may, and what is left. */
    static void placing() {
        Direction[] faces = {Direction.UP, Direction.DOWN, Direction.NORTH, Direction.EAST};
        String[] things = {"creeper_spawn_egg*2", "silverfish_spawn_egg", "iron_golem_spawn_egg", "armor_stand*3", "end_crystal*2", "oak_boat", "minecart", "tnt_minecart", "firework_rocket*3", "firework_rocket[fireworks={flight_duration:3b,explosions:[{shape:star,colors:[I;1,2]}]}]", "ender_eye*2", "water_bucket", "stick", "sweet_berries*2", "pig_spawn_egg[!entity_data]"};
        String[] grounds = {"minecraft:stone", "minecraft:obsidian", "minecraft:rail[shape=east_west]", "minecraft:rail[shape=ascending_north]", "minecraft:short_grass", "minecraft:oak_slab[type=bottom]", "minecraft:oak_fence", "minecraft:bedrock"};
        for (String thing : things) for (String ground : grounds) for (Direction f : faces) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE, GameType.ADVENTURE, GameType.SPECTATOR}) {
            if (mode != GameType.SURVIVAL && (f != Direction.UP || !ground.equals("minecraft:stone") && !ground.equals("minecraft:obsidian"))) continue;
            if (f != Direction.UP && !ground.equals("minecraft:stone") && !ground.equals("minecraft:oak_slab[type=bottom]")) continue;
            InteractionHand h = (cases++ & 1) == 0 ? MAIN : OFF;
            ServerPlayer p = holder("on " + thing + "/" + ground + "/" + f, mode, h, "minecraft:" + thing, 33.0f, 40.0f);
            Play.put(2, 65, 2, ground);
            Play.settle(p);
            Play.useOn(p, h, 2, 65, 2, f, 0.5 + f.getStepX() * 0.5, 0.5 + f.getStepY() * 0.5, 0.5 + f.getStepZ() * 0.5);
            Play.useOn(p, h, 2, 65, 2, f, 0.25, 0.5, 0.75);
        }
        // Somebody or something in the way, and no room.
        for (String thing : new String[] {"armor_stand", "end_crystal", "creeper_spawn_egg"}) for (String who : new String[] {"pig", "item", "arrow"}) {
            ServerPlayer p = holder("taken " + thing + "/" + who, GameType.SURVIVAL, MAIN, "minecraft:" + thing, 33.0f, 40.0f);
            Play.put(2, 64, 2, "minecraft:obsidian");
            Play.spawn("minecraft:" + who, 2.4, 65.0, 2.5);
            Play.settle(p);
            Play.useOn(p, MAIN, 2, 64, 2, Direction.UP, 0.5, 1.0, 0.5);
        }
        for (String thing : new String[] {"armor_stand", "end_crystal", "creeper_spawn_egg"}) {
            ServerPlayer p = holder("low " + thing, GameType.SURVIVAL, MAIN, "minecraft:" + thing, 33.0f, 40.0f);
            Play.put(2, 64, 2, "minecraft:obsidian");
            Play.put(2, 66, 2, "minecraft:stone");
            Play.settle(p);
            Play.useOn(p, MAIN, 2, 64, 2, Direction.UP, 0.5, 1.0, 0.5);
        }
        // Looking down at the ground or at water: boats, eggs, eyes.
        for (String thing : new String[] {"oak_boat", "bamboo_chest_raft", "creeper_spawn_egg*2", "silverfish_spawn_egg", "ender_eye*2", "firework_rocket*2", "written_book[written_book_content={title:\"a\",author:\"b\",pages:[]}]", "writable_book", "shears"}) for (String ground : new String[] {"minecraft:stone", "minecraft:water", "minecraft:lava", "minecraft:end_portal_frame", "nothing"}) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE, GameType.ADVENTURE}) for (InteractionHand h : InteractionHand.values()) {
            if (h == OFF && mode != GameType.SURVIVAL) continue;
            ServerPlayer p = holder("at " + thing.split("\\[")[0] + "/" + ground, mode, h, "minecraft:" + thing, -20.0f, ground.equals("nothing") ? -30.0f : 50.0f);
            if (!ground.equals("nothing")) Play.fill(-1, 64, 1, 2, 64, 3, ground);
            Play.settle(p);
            Play.use(p, h);
            Play.world("stronghold=" + (h == MAIN ? "900,20,-450" : "4,40,5"));
            Play.use(p, h);
            Play.set(p, "glide=1");
            Play.use(p, h);
        }
        for (String who : new String[] {"pig", "oak_boat", "arrow", "fireball", "item"}) {
            ServerPlayer p = holder("boat at " + who, GameType.SURVIVAL, MAIN, "minecraft:oak_boat", -20.0f, 50.0f);
            Play.spawn("minecraft:" + who, 0.6, 65.0, 0.7);
            Play.spawn("minecraft:" + who, 1.2, 64.0, 1.9);
            Play.settle(p);
            Play.use(p, MAIN);
        }
        // What a click asks first: the block, the bare hand, the item; a sneaking player's item goes first.
        String[] items = {"", "stick", "stone*5", "torch*2", "flint_and_steel", "fire_charge*2", "honeycomb*2", "iron_axe", "iron_hoe[damage=249]", "iron_shovel", "bone_meal*2", "potion[potion_contents={potion:water}]", "splash_potion[potion_contents={potion:water}]", "compass*1", "compass*3", "shears"};
        String[] blocks = {"minecraft:stone", "minecraft:lever[face=floor,facing=north]", "minecraft:oak_log", "minecraft:wheat[age=2]", "minecraft:dirt", "minecraft:lodestone", "minecraft:campfire[lit=false]", "minecraft:copper_block", "minecraft:note_block"};
        for (String it : items) for (String b : blocks) for (int way = 0; way < 4; way++) {
            if (b.contains("wheat") && !it.startsWith("bone_meal")) continue;
            GameType mode = way == 2 ? GameType.CREATIVE : way == 3 ? GameType.ADVENTURE : GameType.SURVIVAL;
            Play.begin("click " + it + "/" + b + "/" + way, seed++);
            ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, 20.0f, 30.0f);
            if (!it.isEmpty()) Play.give(p, 0, "minecraft:" + it);
            if (way == 1) Play.give(p, 40, "minecraft:shield");
            Play.put(1, 64, 2, b);
            Play.settle(p);
            if (way == 1) Play.set(p, "sneak=1");
            Play.useOn(p, MAIN, 1, 64, 2, Direction.UP, 0.5, 1.0, 0.5);
        }
    }
    static int cases;

    /** Everything eaten and drunk. */
    static void eating() {
        for (Item item : BuiltInRegistries.ITEM) {
            var c = item.components().get(DataComponents.CONSUMABLE);
            if (c == null) continue;
            String name = BuiltInRegistries.ITEM.getKey(item).getPath();
            for (GameType mode : GameType.values()) for (InteractionHand h : InteractionHand.values()) {
                String what = "minecraft:" + name + (item.getDefaultMaxStackSize() > 1 ? "*3" : "");
                ServerPlayer p = holder(name + "/hungry", mode, h, what, 20.0f, 5.0f);
                Play.set(p, "food=11,1.5", "health=9");
                Play.settle(p);
                Play.use(p, h);
                Play.hold(p, c.consumeTicks() - 1);
                Play.hold(p, 1);
                Play.hold(p, 3);
            }
            ServerPlayer p = holder(name + "/full", GameType.SURVIVAL, MAIN, "minecraft:" + name, 20.0f, 5.0f);
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 40);
            p = holder(name + "/stopped", GameType.SURVIVAL, OFF, "minecraft:" + name, 20.0f, 5.0f);
            Play.set(p, "food=3,0");
            Play.settle(p);
            Play.use(p, OFF);
            Play.hold(p, c.consumeTicks() - 1);
            Play.release(p);
            Play.hold(p, 5);
        }
        String[] potions = {"night_vision", "long_swiftness", "strong_healing", "strong_harming", "turtle_master", "strong_turtle_master", "water", "slow_falling", "strong_poison", "infested", "oozing", "weaving", "wind_charged", "luck"};
        for (String kind : potions) {
            ServerPlayer p = holder("potion of " + kind, GameType.SURVIVAL, MAIN, "minecraft:potion[potion_contents={potion:" + kind + "}]", 0.0f, 0.0f);
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 32);
        }
        for (String effect : new String[] {"[{id:blindness,duration:120},{id:saturation,duration:7}]", "[{id:poison,duration:200}]", "[]"}) {
            ServerPlayer p = holder("stew " + effect.replace(" ", ""), GameType.SURVIVAL, MAIN, "minecraft:suspicious_stew[suspicious_stew_effects=" + effect + "]", 0.0f, 0.0f);
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 32);
        }
        for (int power : new int[] {0, 2, 4}) {
            ServerPlayer p = holder("ominous bottle " + power, GameType.SURVIVAL, MAIN, "minecraft:ominous_bottle[ominous_bottle_amplifier=" + power + "]*2", 0.0f, 0.0f);
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 32);
        }
        // Milk and honey against effects, a full inventory for what is left over, and food that is no food.
        for (String cure : new String[] {"milk_bucket", "honey_bottle*2"}) {
            ServerPlayer p = holder(cure + "/cure", GameType.SURVIVAL, MAIN, "minecraft:" + cure, 0.0f, 0.0f);
            Play.set(p, "effect=minecraft:poison,300,0", "effect=minecraft:speed,300,1", "effect=minecraft:absorption,300,1");
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 40);
        }
        for (String left : new String[] {"honey_bottle*2", "ominous_bottle*2"}) {
            ServerPlayer p = holder(left + "/no room", GameType.SURVIVAL, MAIN, "minecraft:" + left, 70.0f, 10.0f);
            for (int c = 1; c < 36; c++) Play.give(p, c, "minecraft:dirt*64");
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 40);
        }
        ServerPlayer p = holder("eaten at once", GameType.SURVIVAL, MAIN, "minecraft:stick[consumable={consume_seconds:0.0f,animation:drink,sound:\"minecraft:block.anvil.use\",has_consume_particles:false,on_consume_effects:[{type:play_sound,sound:\"minecraft:entity.cat.purr\"},{type:apply_effects,effects:[{id:speed,duration:60}],probability:0.5f},{type:apply_effects,effects:[{id:haste,duration:60}],probability:0.5f}]},use_remainder={id:stone},use_cooldown={seconds:2.0f,cooldown_group:\"minecraft:sticks\"},food={nutrition:3,saturation:2.5f}]*2", 0.0f, 0.0f);
        Play.set(p, "food=8,0");
        Play.settle(p);
        for (int i = 0; i < 4; i++) { Play.use(p, MAIN); Play.hold(p, 25); }
    }
}
