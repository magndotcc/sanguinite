package mcentityfixtures;

import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Players who break blocks: `ServerPlayerGameMode.handleBlockBreakAction` and its tick. */
final class Digs {
    static final Action START = Action.START_DESTROY_BLOCK, TURN = Action.CHANGE_DESTROY_DIRECTION, ABORT = Action.ABORT_DESTROY_BLOCK, STOP = Action.STOP_DESTROY_BLOCK;

    static ServerPlayer digger(String name, GameType mode, String tool, String block) {
        Play.begin(name + "/" + mode.getName(), Uses.seed++);
        ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, 20.0f, 30.0f);
        if (!tool.isEmpty()) Play.give(p, 0, "minecraft:" + tool);
        if (!block.isEmpty()) Play.put(1, 64, 2, block);
        return p;
    }

    static void digging() {
        String[] blocks = {"stone", "dirt", "oak_log", "obsidian", "iron_ore", "gravel", "glass", "cobweb", "bedrock", "short_grass", "torch", "note_block", "snow", "oak_leaves", "white_wool", "command_block", "cobblestone_slab[type=double]", "oak_stairs[waterlogged=true]", "deepslate", "melon", "air"};
        String[] tools = {"", "wooden_pickaxe", "iron_pickaxe[damage=249]", "diamond_pickaxe[enchantments={efficiency:5,unbreaking:3}]", "netherite_shovel", "iron_axe[enchantments={silk_touch:1}]", "shears", "iron_sword", "stick*3", "trident", "mace", "golden_hoe"};
        // Done as soon as the client may say so, too early, and late.
        for (String block : blocks) for (String tool : tools) for (int way = 0; way < 3; way++) {
            ServerPlayer p = digger(block + "/" + tool + "/" + way, GameType.SURVIVAL, tool, block);
            Play.settle(p);
            Play.dig(p, START, 1, 64, 2, Direction.UP);
            Play.mine(p, way == 0 ? 3 : way == 1 ? 9 : 160);
            Play.dig(p, STOP, 1, 64, 2, Direction.UP);
            Play.mine(p, 30);
        }
        for (GameType mode : new GameType[] {GameType.CREATIVE, GameType.ADVENTURE, GameType.SPECTATOR}) for (String block : new String[] {"stone", "bedrock", "command_block", "torch", "air", "oak_stairs[waterlogged=true]"})
            for (String tool : new String[] {"", "iron_sword", "trident", "mace", "stick", "iron_pickaxe", "iron_pickaxe[can_break={blocks:stone}]", "stick[can_break=[{blocks:torch},{blocks:oak_stairs,state:{waterlogged:\"true\"}}]]", "stick[can_break={blocks:oak_stairs,state:{waterlogged:\"false\"}}]"}) {
                ServerPlayer p = digger(block + "/" + tool, mode, tool, block);
                Play.settle(p);
                Play.dig(p, START, 1, 64, 2, Direction.NORTH);
                Play.mine(p, 12);
                Play.dig(p, STOP, 1, 64, 2, Direction.NORTH);
                Play.mine(p, 25);
            }
        // What makes a player faster or slower.
        String[] states = {"ground=0", "effect=haste,200,0", "effect=haste,200,3", "effect=conduit_power,200,1", "effect=mining_fatigue,200,0", "effect=mining_fatigue,200,2", "effect=mining_fatigue,200,4", "effect=haste,200,1 effect=conduit_power,200,2 effect=mining_fatigue,200,1", "water", "water helmet", "water ground=0", "helmet"};
        for (String state : states) for (String tool : new String[] {"", "iron_pickaxe", "iron_pickaxe[enchantments={efficiency:3}]", "diamond_shovel"}) for (String block : new String[] {"stone", "dirt"}) {
            ServerPlayer p = digger(state + "/" + tool + "/" + block, GameType.SURVIVAL, tool, block);
            for (String s : state.split(" ")) if (s.equals("water")) Play.put(0, 65, 0, "water"); else if (s.equals("helmet")) Play.give(p, 39, "minecraft:turtle_helmet[enchantments={aqua_affinity:1}]");
            Play.settle(p);
            for (String s : state.split(" ")) if (s.contains("=")) Play.set(p, s); else if (s.equals("water")) Play.set(p, "wet=1");
            Play.dig(p, START, 1, 64, 2, Direction.WEST);
            Play.mine(p, 7);
            Play.mine(p, 20);
            Play.dig(p, STOP, 1, 64, 2, Direction.WEST);
            Play.mine(p, 60);
        }
        // Clients who change their mind, reach too far or are not allowed to.
        for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (int way = 0; way < 14; way++) {
            ServerPlayer p = digger("odd " + way, mode, "iron_pickaxe", "stone");
            Play.put(2, 64, 2, "oak_log");
            if (way == 7) Play.world("shielded=1,64,2");
            if (way == 8) Play.put(0, 64, 5, "stone");
            if (way == 9) Play.put(0, 64, 6, "stone");
            Play.settle(p);
            if (way == 10) Play.set(p, "reach=1.0");
            switch (way) {
                case 0 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 4); Play.dig(p, ABORT, 1, 64, 2, Direction.UP); Play.mine(p, 4); }
                case 1 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 4); Play.dig(p, ABORT, 2, 64, 2, Direction.UP); Play.mine(p, 4); }
                case 2 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 4); Play.dig(p, START, 2, 64, 2, Direction.UP); Play.mine(p, 4); Play.dig(p, STOP, 1, 64, 2, Direction.UP); Play.dig(p, STOP, 2, 64, 2, Direction.UP); Play.mine(p, 40); }
                case 3 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 3); Play.dig(p, TURN, 1, 64, 2, Direction.SOUTH); Play.mine(p, 3); }
                case 4 -> { Play.dig(p, STOP, 1, 64, 2, Direction.UP); Play.dig(p, STOP, 0, 0, 0, Direction.UP); Play.dig(p, ABORT, 0, 0, 0, Direction.UP); Play.mine(p, 2); }
                case 5 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 2); Play.dig(p, STOP, 1, 64, 2, Direction.UP); Play.dig(p, START, 2, 64, 2, Direction.UP); Play.mine(p, 5); Play.dig(p, STOP, 2, 64, 2, Direction.UP); Play.mine(p, 90); }
                case 6 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 3); Play.put(1, 64, 2, "air"); Play.mine(p, 3); Play.dig(p, STOP, 1, 64, 2, Direction.UP); }
                case 7, 10 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 3); Play.dig(p, STOP, 1, 64, 2, Direction.UP); Play.dig(p, ABORT, 1, 64, 2, Direction.UP); }
                case 8 -> { Play.dig(p, START, 0, 64, 5, Direction.UP); Play.mine(p, 10); Play.dig(p, STOP, 0, 64, 5, Direction.UP); }
                case 9 -> { Play.dig(p, START, 0, 64, 6, Direction.UP); Play.mine(p, 10); Play.dig(p, STOP, 0, 64, 6, Direction.UP); }
                case 11 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 1); Play.dig(p, STOP, 1, 64, 2, Direction.UP); Play.put(1, 64, 2, "air"); Play.mine(p, 5); }
                case 12 -> { Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 2); Play.dig(p, ABORT, 0, 64, 9, Direction.UP); Play.dig(p, START, 1, 64, 2, Direction.UP); Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 9); Play.dig(p, STOP, 1, 64, 2, Direction.UP); Play.mine(p, 3); }
                default -> { Play.dig(p, START, 0, 320, 0, Direction.UP); Play.dig(p, START, 1, 64, 2, Direction.UP); Play.mine(p, 2); Play.put(1, 64, 2, "dirt"); Play.mine(p, 6); Play.dig(p, STOP, 1, 64, 2, Direction.UP); Play.mine(p, 9); }
            }
        }
        // Blocks that answer to a hit.
        for (String block : new String[] {"note_block[note=5]", "redstone_ore", "deepslate_redstone_ore[lit=true]", "dragon_egg"}) for (GameType mode : GameType.values()) {
            ServerPlayer p = digger("hit " + block, mode, "", block);
            Play.settle(p);
            Play.dig(p, START, 1, 64, 2, Direction.EAST);
            Play.mine(p, 5);
            Play.dig(p, ABORT, 1, 64, 2, Direction.EAST);
        }
    }
}
