package mcentityfixtures;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/**
 * Every block broken with each kind of tool, through the listener that takes a client's packets and the player's own ticks:
 * the client begins, says after 9 ticks that it is done, and 30 more ticks pass. `pkg/bmc/break_table_tests.blood` does the same in the running server.
 * The lines are those of `Matrix`, and `X item block way result other dx dy dz`, where `other` is the block's other half at that
 * distance, -1 for none. Besides the words of `Matrix`: `kSTAGE` the cracks the others see, `pblock` a block the player is told
 * again, `half` what the other half is afterwards, `h` the player's exhaustion in ten thousandths.
 */
final class Breaks {
    static final String[] TOOLS = {"", "wooden_pickaxe", "iron_pickaxe[damage=249]", "diamond_pickaxe", "netherite_shovel", "iron_axe", "shears", "iron_sword", "trident", "mace", "stick", "golden_hoe"};
    static final String[] MAKERS = {"", "stick", "iron_sword", "trident", "mace", "debug_stick", "diamond_pickaxe"};
    static final String[] LIMITED = {"", "diamond_pickaxe", "diamond_pickaxe[can_break={blocks:\"#minecraft:mineable/pickaxe\"}]"};
    static final BlockPos AT = new BlockPos(1, 64, 2);

    record Half(BlockState state, int x, int y, int z) {}

    /** The other half of a door, a bed, a tall plant, a chest or a piston. */
    static Half half(BlockState s) {
        if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            boolean low = s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
            return new Half(s.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, low ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER), 0, low ? 1 : -1, 0);
        }
        Direction d = null;
        BlockState o = null;
        if (s.getBlock() instanceof BedBlock) { d = BedBlock.getConnectedDirection(s); o = s.cycle(BedBlock.PART); }
        else if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) { d = ChestBlock.getConnectedDirection(s); o = s.setValue(ChestBlock.TYPE, s.getValue(ChestBlock.TYPE).getOpposite()); }
        else if (s.getBlock() instanceof PistonBaseBlock && s.getValue(PistonBaseBlock.EXTENDED)) {
            d = s.getValue(DirectionalBlock.FACING);
            o = Blocks.PISTON_HEAD.defaultBlockState().setValue(DirectionalBlock.FACING, d).setValue(PistonHeadBlock.TYPE, s.is(Blocks.STICKY_PISTON) ? PistonType.STICKY : PistonType.DEFAULT);
        } else if (s.getBlock() instanceof PistonHeadBlock && !s.getValue(PistonHeadBlock.SHORT)) {
            d = s.getValue(DirectionalBlock.FACING).getOpposite();
            o = (s.getValue(PistonHeadBlock.TYPE) == PistonType.STICKY ? Blocks.STICKY_PISTON : Blocks.PISTON).defaultBlockState().setValue(DirectionalBlock.FACING, d.getOpposite()).setValue(PistonBaseBlock.EXTENDED, true);
        }
        return d == null ? null : new Half(o, d.getStepX(), d.getStepY(), d.getStepZ());
    }

    static float exhaustion(net.minecraft.world.entity.player.Player p) {
        try {
            var f = net.minecraft.world.food.FoodData.class.getDeclaredField("exhaustionLevel");
            f.setAccessible(true);
            return f.getFloat(p.getFoodData());
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static void one(String tool, BlockState b, int way) {
        Half h = half(b);
        int i = Matrix.item(tool), n = Matrix.block(b), o = h == null ? -1 : Matrix.block(h.state);
        net.minecraft.server.level.ServerPlayer[] who = new net.minecraft.server.level.ServerPlayer[1];
        Matrix.first = p -> {
            who[0] = p;
            if (h != null) Matrix.level.put(AT.getX() + h.x, AT.getY() + h.y, AT.getZ() + h.z, h.state);
        };
        Matrix.act = p -> {
            p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(Action.START_DESTROY_BLOCK, AT, Direction.UP, 1));
            for (int t = 0; t < 9; t++) p.gameMode.tick();
            p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(Action.STOP_DESTROY_BLOCK, AT, Direction.UP, 2));
            for (int t = 0; t < 30; t++) p.gameMode.tick();
        };
        Matrix.also = () -> {
            TreeMap<String, Integer> all = new TreeMap<>();
            for (String line : Matrix.level.events.toString().split("\n")) {
                String[] w = line.split(" ");
                if (w[0].equals("K")) all.merge("k" + (Integer.parseInt(w[5]) & 255), 1, Integer::sum);
                if (w[0].equals("P") && w[2].equals("block")) all.merge("pblock", 1, Integer::sum);
            }
            all.put("h", Math.round(exhaustion(who[0]) * 10000));
            StringBuilder s = new StringBuilder();
            if (h != null) all.put("half", Block.getId(Matrix.level.getBlockState(AT.offset(h.x, h.y, h.z))));
            all.forEach((k, v) -> s.append(k).append('=').append(v).append(' '));
            return s.toString();
        };
        int r = Boards.click(tool, b, way, Direction.UP, 0.5, 1.0, 0.5);
        Play.out.println("X " + i + " " + n + " " + way + " " + r + " " + o + " " + (h == null ? "0 0 0" : h.x + " " + h.y + " " + h.z));
    }

    static void breaks(int part) throws Exception {
        UseLevel old = Play.level;
        Boards.begin();
        try {
            int n = 0;
            for (Block b : BuiltInRegistries.BLOCK) {
                if (n++ % 4 != part || b.defaultBlockState().isAir() || b == Blocks.MOVING_PISTON) continue;
                BlockState s = b.defaultBlockState();
                for (String t : TOOLS) one(t, s, 0);
                for (String t : MAKERS) one(t, s, 2);
                for (String t : LIMITED) one(t, s, 4);
                one("diamond_pickaxe", s, 1);
                one("", s, 6);
                one("", s, 12);
                one("", s, 13);
                // Some of its other states, spread over all.
                List<BlockState> all = b.getStateDefinition().getPossibleStates();
                int most = Math.min(all.size(), 8);
                for (int k = 0; k < most; k++) {
                    BlockState x = all.get((int) ((long) k * (all.size() - 1) / Math.max(1, most - 1)));
                    if (x == s) continue;
                    one("", x, 0);
                    one("diamond_pickaxe", x, 0);
                    one("", x, 2);
                }
            }
        } finally { Matrix.act = null; Boards.end(old); }
    }
}
