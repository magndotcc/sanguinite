package mcentityfixtures;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;

/** Items whose components hold the greatest and smallest numbers their saved form allows: only commands and changed files make them. */
final class Extremes {
    static final String MOST = "2147483647", HUGE = "3.4028234E38f", LOW = "-3.4028234E38f";
    static final String[] FLOATS = {"0.0f", "1.0E-45f", "0.05f", "1.0E7f", "1.07374184E8f", "1.0E30f", HUGE};

    static ServerPlayer one(String name, GameType mode, InteractionHand h, String what) {
        Play.begin(name.replace(" ", "") + "/" + Uses.hand(h), Uses.seed++);
        ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, 0.0f, 12.0f);
        // Commands refuse what is worn out already, and saved files don't.
        int worn = what.indexOf(",damage=");
        var s = Play.item("minecraft:" + (worn < 0 ? what : what.substring(0, worn) + "]"));
        if (worn >= 0) s.set(net.minecraft.core.component.DataComponents.DAMAGE, Integer.parseInt(what.substring(worn + 8, what.length() - 1)));
        p.getInventory().setItem(Play.cell(h), s);
        Play.out.println("give " + p.getId() + " " + Play.cell(h) + " " + Play.hex(s));
        return p;
    }

    /** Used, held for a while, let go, used again: what has a cooldown or never ends shows. */
    static void round(ServerPlayer p, InteractionHand h, int first) {
        Play.settle(p);
        Play.use(p, h);
        Play.hold(p, 1);
        Play.hold(p, first);
        Play.release(p);
        Play.use(p, h);
        Play.hold(p, 2);
        Play.cancel(p);
    }

    static void eaten() {
        java.util.List<String> all = new java.util.ArrayList<>();
        for (String n : new String[] {"0", "1000000000", MOST}) for (String s : new String[] {"0.0f", HUGE, LOW, "1.0E-45f"}) all.add("apple[food={nutrition:" + n + ",saturation:" + s + ",can_always_eat:true}]*3");
        for (String f : FLOATS) all.add("apple[consumable={consume_seconds:" + f + "}]*3");
        for (String f : FLOATS) if (!f.equals("0.0f")) for (String i : new String[] {"apple", "ender_pearl", "snowball", "goat_horn", "wind_charge"}) all.add(i + "[use_cooldown={seconds:" + f + "}]" + (i.equals("goat_horn") ? "" : "*3"));
        for (String d : new String[] {"1", "-1", MOST, "-2147483648", "2147483646"}) for (int a : new int[] {0, 127, 255}) for (String e : new String[] {"instant_health", "instant_damage", "speed", "saturation", "absorption", "health_boost"})
            all.add("honey_bottle[consumable={on_consume_effects:[{type:apply_effects,effects:[{id:" + e + ",duration:" + d + ",amplifier:" + a + "}]}]}]*3");
        for (String f : new String[] {"1.0E-45f", "1.0E9f", HUGE}) all.add("chorus_fruit[consumable={on_consume_effects:[{type:teleport_randomly,diameter:" + f + "}]}]*3");
        for (String f : new String[] {"0.0f", "1.0E-45f", HUGE}) for (String d : new String[] {"1", MOST, "-1"}) for (String i : new String[] {"potion", "splash_potion", "lingering_potion"})
            all.add(i + "[potion_duration_scale=" + f + ",potion_contents={custom_effects:[{id:speed,duration:" + d + ",amplifier:255}]}]");
        for (String what : all) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) round(one("eat " + what + "/" + mode.getName(), mode, InteractionHand.MAIN_HAND, what), InteractionHand.MAIN_HAND, 45);
    }

    static void struck() {
        java.util.List<String> all = new java.util.ArrayList<>();
        for (String i : new String[] {"iron_sword", "mace", "iron_spear", "trident"}) {
            for (String a : new String[] {"1.0E308d", "-1.0E308d", "2048.0d", "1.0E-300d"}) for (String t : new String[] {"attack_damage", "attack_speed", "attack_knockback", "entity_interaction_range", "sweeping_damage_ratio"})
                all.add(i + "[attribute_modifiers=[{type:" + t + ",amount:" + a + ",id:x,operation:add_value,slot:mainhand}]]");
            for (String n : new String[] {"0", MOST}) for (String f : new String[] {"0.0f", HUGE}) all.add(i + "[weapon={item_damage_per_attack:" + n + ",disable_blocking_for_seconds:" + f + "}]");
            for (String m : new String[] {"1", MOST}) for (String d : new String[] {"0", "2147483646", MOST}) all.add(i + "[max_damage=" + m + ",damage=" + d + "]");
            for (String n : new String[] {"0", "1", MOST}) all.add(i + "[attack_animation={duration:" + n + "}]");
            for (String f : new String[] {"0.0f", "64.0f"}) all.add(i + "[attack_range={min_reach:0.0f,max_reach:" + f + ",min_creative_reach:0.0f,max_creative_reach:" + f + ",hitbox_margin:1.0f}]");
            all.add(i + "[minimum_attack_charge=1.0f]");
            all.add(i + "[enchantments={sharpness:255,knockback:255,fire_aspect:255,sweeping_edge:255,unbreaking:255}]");
            all.add(i + "[enchantments={density:255,breach:255,wind_burst:255,impaling:255,smite:255}]");
        }
        for (String n : new String[] {"0", MOST}) for (String c : new String[] {"0", MOST}) for (String f : new String[] {"0.0f", HUGE, LOW}) for (String m : new String[] {LOW, "0.0f", HUGE})
            all.add("iron_spear[kinetic_weapon={delay_ticks:" + n + ",contact_cooldown_ticks:" + c + ",damage_multiplier:" + f + ",damage_conditions:{max_duration_ticks:" + MOST + ",min_speed:" + m + ",min_relative_speed:" + m + "},knockback_conditions:{max_duration_ticks:" + MOST + "}}]");
        for (String what : all) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            ServerPlayer p = one("hit " + what + "/" + mode.getName(), mode, InteractionHand.MAIN_HAND, what);
            Entity cow = Play.spawn("iron_golem", 0.5, 64.0, 2.6);
            Play.spawn("cow", 1.4, 64.0, 2.4);
            Play.settle(p);
            Play.set(p, "strength=100", "ground=1");
            Play.attack(p, cow);
            Play.stab(p);
            Play.hold(p, 1);
            Play.set(p, "strength=100", "ground=0", "fall=1.0E300");
            Play.attack(p, cow);
            Play.set(p, "strength=2147483647", "fall=0.0", "known=0,0,0.6");
            Play.use(p, InteractionHand.MAIN_HAND);
            Play.hold(p, 13);
            Play.stab(p);
            Play.release(p);
        }
    }

    static void shot() {
        java.util.List<String> all = new java.util.ArrayList<>();
        for (String e : new String[] {"power", "punch", "flame", "infinity", "unbreaking"}) all.add("bow[enchantments={" + e + ":255}]");
        for (String e : new String[] {"quick_charge", "piercing", "multishot", "unbreaking"}) all.add("crossbow[enchantments={" + e + ":255}]");
        for (int n : new int[] {1, 64, 300}) for (String i : new String[] {"arrow", "firework_rocket", "stick", "wind_charge"}) all.add("crossbow[charged_projectiles=[" + ("{id:" + i + "},").repeat(n).replaceAll(",$", "") + "]]");
        for (String e : new String[] {"riptide", "loyalty", "channeling"}) all.add("trident[enchantments={" + e + ":255}]");
        for (String e : new String[] {"lure", "luck_of_the_sea"}) all.add("fishing_rod[enchantments={" + e + ":255}]");
        for (int f : new int[] {0, 127, 255}) all.add("firework_rocket[fireworks={flight_duration:" + f + "}]*2");
        for (String m : new String[] {"1", MOST}) for (String d : new String[] {"0", MOST}) for (String i : new String[] {"bow", "crossbow", "trident", "fishing_rod", "shield", "brush"}) all.add(i + "[max_damage=" + m + ",damage=" + d + "]");
        for (String what : all) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (int wet = 0; wet < (what.startsWith("trident") ? 2 : 1); wet++) {
            ServerPlayer p = one("shoot " + what.substring(0, Math.min(60, what.length())) + what.length() + "/" + mode.getName() + "/" + wet, mode, InteractionHand.MAIN_HAND, what);
            Play.give(p, 5, "minecraft:arrow*64");
            if (wet == 1) Play.world("rain=1");
            round(p, InteractionHand.MAIN_HAND, 26);
        }
    }

    /** Enchantments on what is shot or thrown, and on the weapon as well. */
    static void loaded() {
        for (String e : new String[] {"flame:1", "power:5,punch:2,piercing:3", "flame:1,channeling:1"}) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            for (String weapon : new String[] {"bow", "bow[enchantments={flame:1}]", "bow[enchantments={power:3}]", "crossbow", "crossbow[enchantments={multishot:1}]", "crossbow[enchantments={flame:1}]"})
                for (String ammo : new String[] {"arrow", "spectral_arrow", "tipped_arrow", "firework_rocket"}) {
                    if (ammo.startsWith("fire") && weapon.startsWith("bow")) continue;
                    ServerPlayer p = one("load " + weapon + "/" + ammo + "/" + e + "/" + mode.getName(), mode, InteractionHand.MAIN_HAND, weapon);
                    Play.give(p, 40, "minecraft:" + ammo + "[enchantments={" + e + "}]*5");
                    round(p, InteractionHand.MAIN_HAND, 26);
                }
            for (String item : new String[] {"egg", "snowball", "ender_pearl", "experience_bottle", "wind_charge", "splash_potion[potion_contents={potion:poison},", "lingering_potion[potion_contents={potion:healing},", "trident", "fishing_rod"}) {
                ServerPlayer p = one("throw " + item.replaceAll("\\[.*", "") + "/" + e + "/" + mode.getName(), mode, InteractionHand.MAIN_HAND, item + (item.endsWith(",") ? "" : "[") + "enchantments={" + e + "}]");
                round(p, InteractionHand.MAIN_HAND, 12);
            }
            ServerPlayer p = one("set rocket/" + e + "/" + mode.getName(), mode, InteractionHand.MAIN_HAND, "firework_rocket[enchantments={" + e + "}]*3");
            Play.settle(p);
            Play.useOn(p, InteractionHand.MAIN_HAND, 1, 63, 2, net.minecraft.core.Direction.UP, 0.4, 1.0, 0.6);
            Play.hold(p, 3);
        }
    }

    /** Blows at what hangs on a block or lies there, where the player may and where they may not. */
    static void hitdecor() {
        for (String kind : new String[] {"item_frame", "painting", "leash_knot", "cushion"}) for (GameType mode : GameType.values()) for (String item : new String[] {"stick", "diamond_sword", "iron_axe", "mace"})
            for (String where : new String[] {"", "0,64,2", "1,64,2"}) {
                ServerPlayer p = one("hit " + kind + "/" + item + "/" + mode.getName() + "/" + where, mode, InteractionHand.MAIN_HAND, item);
                var e = Play.spawn("minecraft:" + kind, 0.9, 64.0, 2.0);
                if (!where.isEmpty()) Play.world("shielded=" + where);
                Play.settle(p);
                Play.attack(p, e);
                Play.hold(p, 1);
            }
    }

    static void warded() {
        String[] kept = {LOW, "-1.0f", "0.0f", "1.0f", HUGE};
        for (String base : kept) for (String factor : kept) for (String what : new String[] {
                "damage_reductions:[{base:" + base + ",factor:" + factor + "}]",
                "damage_reductions:[{base:" + base + ",factor:" + factor + ",horizontal_blocking_angle:1.0E-45f}]",
                "item_damage:{threshold:0.0f,base:" + base + ",factor:" + factor + "}",
                "block_delay_seconds:" + (base.startsWith("-") ? "0.0f" : base) + ",disable_cooldown_scale:" + (factor.startsWith("-") ? "0.0f" : factor)})
            for (float amount : new float[] {0.0f, 7.0f, Float.MAX_VALUE}) {
                ServerPlayer p = one("ward " + what + "/" + amount, GameType.SURVIVAL, InteractionHand.OFF_HAND, "shield[blocks_attacks={" + what + "}]");
                Play.settle(p);
                Play.use(p, InteractionHand.OFF_HAND);
                Play.hold(p, 7);
                Play.hurt(p, "minecraft:mob_projectile", amount, null, null, new net.minecraft.world.phys.Vec3(0.5, 64.5, 4.0));
                Play.hold(p, 1);
            }
    }

    /** Items as a changed client in creative mode writes them, and whether the packet's codec takes them. */
    static void creative() {
        float[] f = {0.0f, 1.0E-45f, 1.0f, 1.5f, 64.0f, 65.0f, Float.MAX_VALUE, -1.0E-45f, -1.0f, -Float.MAX_VALUE, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
        int[] n = {0, 1, 99, 100, 255, 256, Integer.MAX_VALUE, -1, -255, Integer.MIN_VALUE};
        var sword = "minecraft:iron_sword";
        for (float x : f) {
            var c = new net.minecraft.world.item.component.Consumable(x, net.minecraft.world.item.ItemUseAnimation.EAT, java.util.Optional.empty(), false, java.util.List.of());
            taken("consume_seconds " + x, "minecraft:apple", s -> s.set(net.minecraft.core.component.DataComponents.CONSUMABLE, c));
            taken("saturation " + x, "minecraft:apple", s -> s.set(net.minecraft.core.component.DataComponents.FOOD, new net.minecraft.world.food.FoodProperties(1, x, true)));
            taken("cooldown " + x, "minecraft:apple", s -> s.set(net.minecraft.core.component.DataComponents.USE_COOLDOWN, new net.minecraft.world.item.component.UseCooldown(x, java.util.Optional.empty())));
            taken("disable " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.WEAPON, new net.minecraft.world.item.component.Weapon(1, x)));
            taken("charge " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.MINIMUM_ATTACK_CHARGE, x));
            taken("duration scale " + x, "minecraft:potion", s -> s.set(net.minecraft.core.component.DataComponents.POTION_DURATION_SCALE, x));
            taken("reach " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.ATTACK_RANGE, new net.minecraft.world.item.component.AttackRange(0.0f, x, 0.0f, 5.0f, 0.3f, 1.0f)));
            taken("margin " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.ATTACK_RANGE, new net.minecraft.world.item.component.AttackRange(0.0f, 3.0f, 0.0f, 5.0f, x, 1.0f)));
            taken("mob factor " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.ATTACK_RANGE, new net.minecraft.world.item.component.AttackRange(0.0f, 3.0f, 0.0f, 5.0f, 0.3f, x)));
        }
        for (int x : n) {
            taken("nutrition " + x, "minecraft:apple", s -> s.set(net.minecraft.core.component.DataComponents.FOOD, new net.minecraft.world.food.FoodProperties(x, 1.0f, true)));
            taken("damage " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.DAMAGE, x));
            taken("max damage " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, x));
            taken("max stack " + x, "minecraft:stick", s -> s.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, x));
            taken("repair cost " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.REPAIR_COST, x));
            taken("wear " + x, sword, s -> s.set(net.minecraft.core.component.DataComponents.WEAPON, new net.minecraft.world.item.component.Weapon(x, 0.0f)));
            taken("flight " + x, "minecraft:firework_rocket", s -> s.set(net.minecraft.core.component.DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(x, java.util.List.of())));
            if (x > 0) taken("count " + x, "minecraft:stick", s -> s.setCount(x));
        }
    }
    static void taken(String name, String item, java.util.function.Consumer<net.minecraft.world.item.ItemStack> change) {
        var s = Play.item(item);
        change.accept(s);
        Play.cases++;
        var reg = Play.level.registryAccess();
        var raw = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), reg);
        net.minecraft.world.item.ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(raw, s);
        String hex = io.netty.buffer.ByteBufUtil.hexDump(raw);
        boolean ok;
        try { net.minecraft.world.item.ItemStack.validatedStreamCodec(net.minecraft.world.item.ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC).decode(raw); ok = true; } catch (io.netty.handler.codec.DecoderException e) { ok = false; }
        Play.out.println((ok ? "taken " : "refused ") + hex + " " + name);
    }

    /** Tools, effects and attributes that break blocks at any speed and wear by any number. */
    static void mined() {
        String[] tools = {"stick[tool={rules:[],default_mining_speed:3.4028234E38f}]", "stick[tool={rules:[],default_mining_speed:-3.4028234E38f}]", "stick[tool={rules:[],default_mining_speed:1.4E-45f}]", "stick[tool={rules:[],default_mining_speed:0f}]",
            "iron_pickaxe[tool={rules:[{blocks:\"#mineable/pickaxe\",speed:3.4028234E38f,correct_for_drops:true}],damage_per_block:2147483647}]", "iron_pickaxe[tool={rules:[{blocks:stone,speed:9f}],damage_per_block:0}]",
            "iron_pickaxe[tool={rules:[{blocks:stone,correct_for_drops:false},{blocks:\"#mineable/pickaxe\",speed:20f,correct_for_drops:true}]}]", "iron_pickaxe[max_damage=2147483647,damage=2147483646]", "iron_pickaxe[max_damage=1,damage=0]", "iron_pickaxe[damage=249]",
            "iron_pickaxe[max_damage=2147483647,damage=2147483646,tool={rules:[],default_mining_speed:100f,damage_per_block:2147483647}]", "iron_pickaxe[unbreakable={},tool={rules:[],default_mining_speed:100f,damage_per_block:2147483647}]",
            "iron_pickaxe[enchantments={efficiency:255,unbreaking:255}]", "iron_pickaxe[enchantments={efficiency:255,unbreaking:255},damage=249]", "stick[enchantments={efficiency:255}]", "iron_pickaxe[tool={rules:[],default_mining_speed:100f,can_destroy_blocks_in_creative:false}]",
            "iron_pickaxe[attribute_modifiers=[{type:mining_efficiency,amount:1.0E308d,id:x,operation:add_value,slot:mainhand}]]", "iron_pickaxe[attribute_modifiers=[{type:block_break_speed,amount:1.0E308d,id:x,operation:add_value,slot:mainhand}]]",
            "iron_pickaxe[attribute_modifiers=[{type:block_break_speed,amount:-1.0E308d,id:x,operation:add_value,slot:mainhand}]]", "iron_pickaxe[attribute_modifiers=[{type:block_interaction_range,amount:-1.0E308d,id:x,operation:add_value,slot:mainhand}]]"};
        String[] blocks = {"stone", "obsidian", "bedrock", "short_grass", "dirt", "oak_log"};
        String[] states = {"", "effect=haste,200,127", "effect=haste,200,255", "effect=mining_fatigue,200,255", "effect=conduit_power,200,255"};
        for (String tool : tools) for (String block : blocks) for (String state : states) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            if (!state.isEmpty() && (mode == GameType.CREATIVE || block.equals("dirt") || block.equals("oak_log"))) continue;
            ServerPlayer p = Digs.digger("mined " + tool.replace(' ', '_') + "/" + block + "/" + state, mode, tool, block);
            Play.settle(p);
            if (!state.isEmpty()) Play.set(p, state);
            Play.dig(p, Digs.START, 1, 64, 2, net.minecraft.core.Direction.UP);
            Play.mine(p, 5);
            Play.dig(p, Digs.STOP, 1, 64, 2, net.minecraft.core.Direction.UP);
            Play.mine(p, 40);
        }
    }
}
