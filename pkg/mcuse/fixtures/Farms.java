package mcentityfixtures;

import java.util.ArrayList;
import java.util.Random;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.GameType;

/** Farm work put together by chance: any useful item on any animal in any state, several times. */
final class Farms {
    static final String[] KINDS = {"cow", "pig", "sheep", "sheep", "chicken", "rabbit", "turtle", "goat", "bee", "fox", "panda", "frog", "axolotl", "hoglin", "strider", "sniffer", "armadillo", "mooshroom", "mooshroom", "wolf", "wolf", "cat", "ocelot", "parrot",
        "polar_bear", "dolphin", "happy_ghast", "nautilus", "horse", "horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "llama", "trader_llama", "camel", "camel_husk", "snow_golem", "iron_golem", "tadpole", "squid"};
    static final String[] ITEMS = {"wheat", "carrot", "wheat_seeds", "dandelion", "golden_dandelion", "seagrass", "poppy", "sweet_berries", "bamboo", "slime_ball", "tropical_fish_bucket", "crimson_fungus", "warped_fungus", "torchflower_seeds", "spider_eye", "beef", "rotten_flesh", "bone", "cod",
        "salmon", "cookie", "snowball", "pufferfish", "sugar", "hay_block", "apple", "golden_carrot", "golden_apple", "enchanted_golden_apple", "red_mushroom", "cactus", "rabbit_foot", "shears", "shears", "shears[damage=237]", "shears[enchantments={unbreaking:3}]", "bucket", "bucket", "bowl",
        "white_dye", "blue_dye", "red_dye", "lime_dye", "name_tag[custom_name=\"Eve\"]", "saddle", "iron_ingot", "water_bucket", "brush", "armadillo_scute", "wolf_armor", "iron_horse_armor", "chest", "lead", "stick", ""};
    /** What each kind eats, so that not nearly every click is for nothing. */
    static final String[] MEALS = {"cow wheat", "pig carrot", "sheep wheat", "chicken wheat_seeds", "rabbit dandelion", "turtle seagrass", "goat wheat", "bee poppy", "fox sweet_berries", "panda bamboo", "frog slime_ball", "axolotl tropical_fish_bucket", "hoglin crimson_fungus", "strider warped_fungus",
        "sniffer torchflower_seeds", "armadillo spider_eye", "mooshroom wheat", "wolf beef", "cat cod", "ocelot cod", "parrot wheat_seeds", "dolphin cod", "happy_ghast snowball", "nautilus pufferfish", "horse golden_carrot", "donkey golden_apple", "mule sugar", "zombie_horse red_mushroom",
        "llama hay_block", "trader_llama wheat", "camel cactus", "camel_husk rabbit_foot", "iron_golem iron_ingot", "tadpole slime_ball", "snow_golem shears", "polar_bear cod", "skeleton_horse wheat", "squid cod"};

    static void farms() {
        Brawls.r = new Random(26_0402);
        for (int n = 0; n < 2400; n++) {
            String kind = Brawls.of(KINDS), item = Brawls.of(ITEMS);
            if (Brawls.chance(0.45)) for (String m : MEALS) if (m.startsWith(kind + " ")) item = m.substring(kind.length() + 1);
            if (!item.isEmpty() && !item.contains("[") && !item.contains("_bucket") && !item.equals("shears") && !item.equals("brush") && !item.equals("saddle") && !item.contains("armor") && Brawls.chance(0.7)) item += "*" + (1 + Brawls.r.nextInt(8));
            Entity e = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(kind)).create(Play.level, EntitySpawnReason.NATURAL);
            var how = new ArrayList<String>();
            if (e instanceof AgeableMob m && m.canBeABaby()) {
                if (Brawls.chance(0.3)) how.add("age=" + -(1 + Brawls.r.nextInt(24000)));
                else if (Brawls.chance(0.3)) how.add("age=" + (1 + Brawls.r.nextInt(6000)));
                if (Brawls.chance(0.15)) how.add("sync=17,1");
            }
            if (e instanceof Animal && Brawls.chance(0.2)) how.add("loves=" + (1 + Brawls.r.nextInt(600)));
            if ((e instanceof TamableAnimal || e instanceof AbstractHorse) && Brawls.chance(0.6)) how.add("own=1");
            if (Brawls.chance(0.35)) how.add("health=" + (1 + Brawls.r.nextInt(6)));
            if (kind.equals("sheep")) how.add("sync=18," + Brawls.r.nextInt(32));
            if (kind.equals("mooshroom")) how.add("sync=18," + Brawls.r.nextInt(2));
            if (Brawls.chance(0.1)) how.add("silent=1");
            if (Brawls.chance(0.1)) how.add("sneak");
            Clicks.one(kind, item, Brawls.chance(0.2) ? GameType.CREATIVE : GameType.SURVIVAL, Brawls.chance(0.2) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, 3, how.toArray(new String[0]));
        }
    }
}
