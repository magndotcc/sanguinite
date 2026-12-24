package mcentityfixtures;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Stacks given a `block_transformer`, or deprived of theirs, used on blocks. */
final class Transforms {
    static final String[] ITEMS = {"stick[block_transformer=axe]*3", "stick[block_transformer=axe]", "stick[block_transformer=shovel]*3", "stick[block_transformer=hoe]*3", "stick[block_transformer=honeycomb]*3",
        "iron_axe[!block_transformer]", "iron_axe[block_transformer=hoe]", "diamond_pickaxe[block_transformer=honeycomb]", "iron_hoe[damage=249,block_transformer=axe]", "iron_shovel[block_transformer=axe,max_stack_size=1]",
        "honeycomb[block_transformer=axe]*2", "shears[block_transformer=axe]", "stone[block_transformer=axe]*2", "music_disc_13[block_transformer=honeycomb]", "saddle[block_transformer=shovel]", "bread[block_transformer=hoe]*2", "iron_axe"};
    static final String[] BLOCKS = {"oak_log[axis=x]", "dirt", "coarse_dirt", "rooted_dirt", "copper_block", "weathered_copper", "waxed_exposed_copper", "waxed_oxidized_copper_bulb[lit=true]", "exposed_cut_copper_stairs[half=top]", "copper_chest", "waxed_copper_trapdoor", "stone"};

    static void transforming() {
        for (String it : ITEMS) for (String b : BLOCKS) for (int way = 0; way < 6; way++) {
            GameType mode = way == 2 ? GameType.CREATIVE : way == 3 ? GameType.ADVENTURE : GameType.SURVIVAL;
            Play.begin("transform " + it + "/" + b + "/" + way, Uses.seed++);
            ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, 20.0f, 30.0f);
            Play.give(p, way == 5 ? 40 : 0, "minecraft:" + it);
            if (way == 1 || way == 4) Play.give(p, 40, "minecraft:shield");
            Play.put(1, 64, 2, "minecraft:" + b);
            Play.settle(p);
            if (way == 4) Play.set(p, "sneak=1");
            Direction face = way == 2 ? Direction.DOWN : Direction.UP;
            Play.useOn(p, way == 5 ? Uses.OFF : Uses.MAIN, 1, 64, 2, face, 0.5, face == Direction.UP ? 1.0 : 0.0, 0.5);
            Play.useOn(p, way == 5 ? Uses.OFF : Uses.MAIN, 1, 64, 2, face, 0.5, face == Direction.UP ? 1.0 : 0.0, 0.5);
        }
    }
}
