package mcentityfixtures;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Experience that mends things, and mobs that eat what they have in their mouth. */
final class Mouths {
    static void mending() {
        String[] things = {"iron_sword[enchantments={mending:1},damage=100]", "iron_sword[enchantments={mending:1},damage=3]", "iron_sword[enchantments={mending:1}]", "iron_sword[damage=50]",
            "iron_boots[enchantments={mending:1},damage=120]", "elytra[enchantments={mending:1},damage=400]", "shield[enchantments={mending:1},damage=5]", "iron_sword[enchantments={mending:3},damage=200]"};
        int[] cells = {0, 40, 36, 37, 38, 39};
        for (GameType mode : Hands.MODES) for (int amount : new int[] {1, 2, 3, 7, 11, 37, 149, 2477}) for (int way = 0; way < 14; way++) {
            ServerPlayer p = Hands.one("mend " + amount + "/" + way, mode, "", "");
            if (way < 8) Play.give(p, way == 4 ? 36 : way == 5 ? 38 : way == 6 ? 40 : 0, "minecraft:" + things[way]);
            else for (int n = 0; n < way - 6 && n < cells.length; n++) Play.give(p, cells[n], "minecraft:" + (n == 2 ? things[4] : n == 4 ? things[5] : things[(n + way) % 3]));
            if (way == 13) Play.give(p, 5, "minecraft:" + things[0]);
            Play.step("mend " + p.getId() + " " + amount, () -> {
                var orb = new ExperienceOrb(Play.level, 0.5, 64.0, 0.5, amount);
                var m = ExperienceOrb.class.getDeclaredMethod("repairPlayerItems", ServerPlayer.class, int.class);
                m.setAccessible(true);
                UseLevel.log("K " + p.getId() + " " + m.invoke(orb, p, amount));
            });
        }
    }

    static void mouths() {
        String[] food = {"sweet_berries*3", "sweet_berries", "glow_berries*2", "apple", "golden_apple", "enchanted_golden_apple*2", "chicken", "rotten_flesh*4", "pufferfish", "spider_eye", "poisonous_potato",
            "mushroom_stew", "mushroom_stew[max_stack_size=16]*3", "beetroot_soup", "rabbit_stew", "suspicious_stew[suspicious_stew_effects=[{id:night_vision,duration:100}]]", "chorus_fruit*2", "honey_bottle*2", "honey_bottle", "milk_bucket", "potion[potion_contents=swiftness]", "ominous_bottle[ominous_bottle_amplifier=2]", "dried_kelp", "stick"};
        for (String kind : new String[] {"fox", "zombie", "witch"}) for (String f : food) for (String how : new String[] {"", "silent=1", "effect=minecraft:poison,200,0"}) {
            Hands.one("mouth " + kind + "/" + f + "/" + how, GameType.SURVIVAL, "", "");
            LivingEntity e = (LivingEntity) Play.spawn("minecraft:" + kind, 4.5, 64.0, 0.5);
            Play.tune(e, "wear=0:minecraft:" + f);
            if (!how.isEmpty()) Play.tune(e, how);
            Play.step("munch " + e.getId(), () -> {
                ItemStack left = e.getMainHandItem().finishUsingItem(Play.level, e);
                UseLevel.log("K " + e.getId() + " " + Play.hex(left));
            });
        }
    }
}
