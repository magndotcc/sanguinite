package mcentityfixtures;

import java.util.ArrayList;
import java.util.Random;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;

/** Fights put together by chance: any weapon with any enchantments, by anybody in any state, on mobs and players in any armour. */
final class Brawls {
    static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;
    static final String[] METALS = {"wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"};
    static final int[] LASTS = {59, 131, 190, 250, 32, 1561, 2031};
    static final String[] TOOLS = {"sword", "sword", "sword", "axe", "axe", "pickaxe", "shovel", "hoe"};
    static final String[] ARMOURS = {"leather", "chainmail", "copper", "iron", "golden", "diamond", "netherite"};
    static final String[] PARTS = {"boots", "leggings", "chestplate", "helmet"};
    static final String[] BLOWS = {"sharpness:5", "smite:5", "bane_of_arthropods:5", "impaling:5", "density:5", "breach:4", "knockback:2", "fire_aspect:2", "sweeping_edge:3", "unbreaking:3", "wind_burst:3", "looting:3", "mending:1", "vanishing_curse:1"};
    static final String[] GUARDS = {"protection:4", "fire_protection:4", "blast_protection:4", "projectile_protection:4", "thorns:3", "unbreaking:3", "mending:1", "feather_falling:4", "binding_curse:1"};
    // Without villagers: their anger is mcbrain's.
    static final String[] MOBS = {"zombie", "husk", "skeleton", "spider", "cave_spider", "silverfish", "endermite", "pig", "cow", "sheep", "chicken", "iron_golem", "ravager", "witch", "blaze", "drowned", "guardian", "squid", "dolphin", "turtle", "wolf", "horse",
        "vindicator", "shulker", "bat", "phantom", "creeper", "strider", "snow_golem", "warden", "wither_skeleton", "bee", "armor_stand"};
    static Random r;

    static boolean chance(double c) { return r.nextDouble() < c; }
    static String of(String... all) { return all[r.nextInt(all.length)]; }
    static String num(double low, double high) { return String.format(java.util.Locale.ROOT, "%.3f", low + r.nextDouble() * (high - low)); }

    /** Up to `most` enchantments of the list, each of any level it can have. */
    static String magic(String[] from, int most) {
        var some = new ArrayList<String>();
        for (int k = r.nextInt(most + 1); k > 0; k--) {
            String[] e = of(from).split(":");
            if (some.stream().noneMatch(s -> s.startsWith(e[0] + ":"))) some.add(e[0] + ":" + (1 + r.nextInt(Integer.parseInt(e[1]))));
        }
        return some.isEmpty() ? "" : "enchantments={" + String.join(",", some) + "}";
    }
    static String thing(String name, String magic, int damage) {
        var parts = new ArrayList<String>();
        if (!magic.isEmpty()) parts.add(magic);
        if (damage > 0) parts.add("damage=" + damage);
        return "minecraft:" + name + (parts.isEmpty() ? "" : "[" + String.join(",", parts) + "]");
    }
    static String weapon() {
        int metal = r.nextInt(METALS.length);
        String kind = of("tool", "tool", "tool", "tool", "tool", "mace", "mace", "trident", "other");
        // One in six breaks soon.
        return switch (kind) {
            case "tool" -> thing(METALS[metal] + "_" + of(TOOLS), magic(BLOWS, 4), chance(0.17) ? LASTS[metal] - 1 - r.nextInt(3) : 0);
            case "mace" -> thing("mace", magic(BLOWS, 4), chance(0.17) ? 499 - r.nextInt(3) : 0);
            case "trident" -> thing("trident", magic(BLOWS, 4), chance(0.17) ? 249 - r.nextInt(3) : 0);
            default -> thing(of("stick", "shield", "bow", "apple", "torch"), magic(BLOWS, 3), 0);
        };
    }
    static String armour(int part) { return thing(of(ARMOURS) + "_" + PARTS[part], magic(GUARDS, 3), chance(0.1) ? 50 : 0); }

    static String[] attacker() {
        var w = new ArrayList<String>();
        w.add("strength=" + (chance(0.3) ? 40 : r.nextInt(26)));
        w.add("sprint=" + (chance(0.3) ? 1 : 0));
        if (chance(0.45)) { w.add("ground=0"); w.add("fall=" + num(0.0, chance(0.3) ? 14.0 : 3.0)); w.add("v=" + num(-0.2, 0.2) + "," + num(-0.7, 0.1) + "," + num(-0.2, 0.2)); }
        else w.add("ground=1");
        if (chance(0.4)) w.add("known=" + num(-0.4, 0.4) + ",0," + num(-0.4, 0.4));
        if (chance(0.25)) w.add("effect=" + of("strength", "weakness", "haste", "mining_fatigue", "blindness", "slow_falling", "levitation", "speed") + ",200," + r.nextInt(3));
        if (chance(0.08)) w.add("sneak=1");
        return w.toArray(new String[0]);
    }
    static String mood() { return "effect=" + of("resistance", "absorption", "fire_resistance", "weakness", "slowness", "invisibility", "wind_charged", "infested", "oozing") + ",300," + r.nextInt(3); }

    /** A player on a mob, another mob beside it for the sweep. */
    static void mobs(int n) {
        GameType mode = chance(0.1) ? GameType.CREATIVE : chance(0.05) ? GameType.ADVENTURE : GameType.SURVIVAL;
        String arm = weapon(), to = of(MOBS);
        ServerPlayer p = Uses.holder("mob " + n + "/" + to, mode, MAIN, arm, (float) (r.nextInt(80) - 40), 5.0f);
        var target = Play.spawn("minecraft:" + to, 0.2, 64.0, 2.0);
        var near = Play.spawn("minecraft:" + of(MOBS), 1.1, 64.0, 2.2);
        var words = new ArrayList<String>();
        words.add("ground=" + (chance(0.8) ? 1 : 0));
        if (chance(0.4) && !to.equals("shulker")) words.add("v=" + num(-0.3, 0.3) + "," + num(-0.2, 0.4) + "," + num(-0.3, 0.3));
        if (chance(0.35)) words.add(mood());
        if (!to.equals("armor_stand")) for (int part = 0; part < 4; part++) if (chance(0.3)) words.add("wear=" + (2 + part) + ":" + armour(part));
        Play.tune(target, words.toArray(new String[0]));
        Play.tune(near, "ground=1");
        // What the dead wore is the server's to drop: here nobody lets anything fall.
        if (target instanceof net.minecraft.world.entity.Mob m) for (var slot : net.minecraft.world.entity.EquipmentSlot.VALUES) m.setDropChance(slot, 0.0f);
        blows(p, target, near);
    }
    static void blows(ServerPlayer p, net.minecraft.world.entity.Entity target, net.minecraft.world.entity.Entity near) {
        Play.settle(p);
        for (int k = 0; k < 4; k++) {
            Play.set(p, attacker());
            Play.attack(p, k == 2 && near != null ? near : target);
            if (chance(0.5)) Play.tune(target, "rest=1");
            if (chance(0.3)) Play.hold(p, 1 + r.nextInt(12));
        }
    }
    /** A player on another, who may hold a shield up. */
    static void players(int n) {
        Play.begin("player " + n, Uses.seed++);
        ServerPlayer him = Play.player(chance(0.1) ? GameType.CREATIVE : GameType.SURVIVAL, 0.2, 64.0, 2.0, chance(0.6) ? 180.0f + r.nextInt(100) - 50 : r.nextInt(360), 0.0f);
        ServerPlayer p = Play.player(GameType.SURVIVAL, 0.5, 64.0, 0.5, 20.0f, 5.0f);
        Play.give(p, 0, weapon());
        for (int part = 0; part < 4; part++) if (chance(0.5)) Play.give(him, 36 + part, armour(part));
        boolean shield = chance(0.4);
        if (shield) Play.give(him, 40, thing("shield", magic(new String[] {"unbreaking:3", "mending:1"}, 1), chance(0.15) ? 334 : 0));
        Play.settle(him);
        // Enough life to stay alive: a player's death is told to everybody in the chat.
        Play.set(him, "effect=health_boost,9999,60", "health=250");
        if (chance(0.3)) Play.set(him, mood());
        if (shield) { Play.use(him, OFF); Play.hold(him, 1 + r.nextInt(12)); }
        blows(p, him, null);
    }

    static void brawls() {
        r = new Random(26_0401);
        for (int n = 0; n < 1600; n++) mobs(n);
        for (int n = 0; n < 1000; n++) players(n);
    }
}
