package mcphysfixtures;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** Block states worth moving into, looking at and walking around. */
public final class Palette {
    static final String[] SHAPED = {
        "oak_stairs", "stone_stairs", "oak_slab", "stone_slab", "oak_fence", "nether_brick_fence", "cobblestone_wall", "oak_fence_gate", "white_carpet",
        "moss_carpet", "honey_block", "soul_sand", "slime_block", "powder_snow", "scaffolding", "shulker_box", "glass_pane", "iron_bars", "iron_chain",
        "lantern", "oak_door", "oak_trapdoor", "iron_trapdoor", "ladder", "cobweb", "sweet_berry_bush", "bubble_column", "bamboo", "pointed_dripstone",
        "white_bed", "cauldron", "water_cauldron", "anvil", "piston", "piston_head", "cactus", "snow", "mud", "farmland", "dirt_path", "ice", "blue_ice",
        "chest", "lectern", "hopper", "composter", "end_rod", "candle", "cake", "flower_pot", "grindstone", "bell", "brewing_stand", "campfire",
        "big_dripleaf", "azalea", "turtle_egg", "sea_pickle", "conduit", "chorus_plant", "chorus_flower", "end_portal_frame", "enchanting_table", "vine",
        "twisting_vines", "cave_vines", "lily_pad", "heavy_core", "decorated_pot", "sniffer_egg", "dragon_egg", "daylight_detector", "stonecutter",
        "cocoa", "repeater", "skeleton_skull", "amethyst_cluster", "soul_soil", "magma_block", "stone", "dirt", "glass", "poppy", "short_grass",
    };
    static final List<BlockState> ALL = new ArrayList<>();
    static BlockState named(String n) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(n)).defaultBlockState(); }
    static List<BlockState> of(String... names) {
        List<BlockState> out = new ArrayList<>();
        for (String n : names) out.addAll(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(n)).getStateDefinition().getPossibleStates());
        return out;
    }
    /** Any state of one of the shaped blocks, or now and then any state at all. */
    static BlockState shaped(Support.Rng r) {
        if (ALL.isEmpty()) for (BlockState s : Block.BLOCK_STATE_REGISTRY) ALL.add(s);
        if (r.chance(0.12)) return ALL.get(r.below(ALL.size()));
        List<BlockState> s = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(r.pick(SHAPED))).getStateDefinition().getPossibleStates();
        return s.get(r.below(s.size()));
    }
    static BlockState fluid(Support.Rng r, boolean lava) {
        BlockState s = (lava ? Blocks.LAVA : Blocks.WATER).defaultBlockState();
        return r.chance(0.5) ? s : s.setValue(LiquidBlock.LEVEL, r.below(16));
    }
}
