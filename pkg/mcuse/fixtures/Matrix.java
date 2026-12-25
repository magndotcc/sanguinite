package mcentityfixtures;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Every item on every block and in the air, through the listener that takes a client's packets. `pkg/bmc/item_table_tests.blood`
 * does the same in the running server. The lines: `I n bytes` an item, `B n state` a block, `R n text` what came of a case,
 * `C item block way result` a case; a block of -1 is a use in the air. The ways are in `WAYS`.
 * `K item block way result face spot clicks` is a case of a block that holds something, clicked more than once.
 */
final class Matrix {
    /** Mode, sneaking, where: 0 usual, 1 top of the world, 2 its bottom, 3 protected. */
    static final int[][] WAYS = {{0, 0, 0}, {0, 1, 0}, {1, 0, 0}, {1, 1, 0}, {2, 0, 0}, {2, 1, 0}, {3, 0, 0}, {3, 1, 0}, {0, 0, 1}, {1, 0, 1}, {0, 0, 2}, {1, 0, 2}, {0, 0, 3}, {1, 0, 3}};
    /** What does something to blocks, one of each kind. */
    static final String[] ACTIVE = {"", "stick", "shears", "honeycomb", "glass_bottle", "flint_and_steel", "fire_charge", "bone_meal", "bucket", "water_bucket", "lava_bucket", "powder_snow_bucket", "cod_bucket", "iron_axe", "iron_shovel", "iron_hoe",
        "brush", "potion[potion_contents={potion:water}]", "red_dye", "white_dye", "ink_sac", "glow_ink_sac", "candle", "stone", "torch", "dandelion", "skeleton_skull", "ender_eye", "map", "compass", "book", "writable_book",
        "written_book[written_book_content={title:\"a\",author:\"b\",pages:[\"c\"]}]", "music_disc_13", "armor_stand", "end_crystal", "item_frame", "painting", "lead", "minecart", "oak_boat", "pig_spawn_egg", "firework_rocket", "redstone", "string", "wheat_seeds",
        "cocoa_beans", "sweet_berries", "bamboo", "scaffolding", "oak_sign", "oak_hanging_sign", "white_banner", "glowstone", "carrot", "beef", "shield", "trident", "trial_key", "ominous_trial_key", "debug_stick", "name_tag", "experience_bottle", "iron_sword",
        "bundle", "oak_slab", "oak_door", "white_bed", "snow", "sea_pickle", "turtle_egg", "vine", "command_block", "ladder", "lever", "rail", "chest", "ender_pearl", "wind_charge", "oak_leaves", "kelp", "lily_pad", "oak_sapling", "iron_nautilus_armor", "leather_boots"};
    static final String[] FEW = {"", "stone", "stick", "honeycomb", "flint_and_steel", "bone_meal", "water_bucket", "bucket", "iron_axe", "iron_shovel", "oak_sign", "red_dye", "glass_bottle", "ender_eye", "debug_stick"};
    static final String[] GROUNDS = {"stone", "grass_block", "farmland", "water", "chest", "water_cauldron[level=3]", "composter", "jukebox", "oak_fence", "soul_sand", "decorated_pot", "campfire", "lodestone", "short_grass", "chiseled_bookshelf[facing=north]"};

    static final Map<String, Integer> items = new LinkedHashMap<>(), results = new HashMap<>();
    static final Map<BlockState, Integer> blocks = new LinkedHashMap<>();
    static final TreeMap<String, Integer> broken = new TreeMap<>();
    static WholeLevel level;
    /** What `Boards` does before a click, and what it adds to the answer. */
    static java.util.function.Consumer<ServerPlayer> first;
    static java.util.function.Supplier<String> also;
    /** What `Breaks` does instead of the click. */
    static java.util.function.Consumer<ServerPlayer> act;

    static int item(String s) {
        Integer n = items.get(s);
        if (n == null) {
            items.put(s, n = items.size());
            Play.out.println("I " + n + " " + (s.isEmpty() ? "00" : Play.hex(stack(s))) + " " + (s.isEmpty() ? "nothing" : s.replace(' ', '_')));
        }
        return n;
    }
    static ItemStack stack(String s) {
        if (s.isEmpty()) return ItemStack.EMPTY;
        ItemStack one = Play.item("minecraft:" + s);
        one.setCount(Math.min(3, one.getMaxStackSize()));
        return one;
    }
    static int block(BlockState s) {
        Integer n = blocks.get(s);
        if (n == null) {
            blocks.put(s, n = blocks.size());
            Play.out.println("B " + n + " " + Block.getId(s) + " " + BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath());
        }
        return n;
    }

    static void one(String it, BlockState b, int way) {
        int i = item(it), n = b == null ? -1 : block(b);
        String got;
        try { got = play(it, b, WAYS[way]); }
        catch (Throwable t) {
            got = "!";
            Throwable c = t; while (c.getCause() != null) c = c.getCause();
            broken.merge(c + " at " + (c.getStackTrace().length > 0 ? c.getStackTrace()[0] : ""), 1, Integer::sum);
        }
        Integer r = results.get(got);
        if (r == null) { results.put(got, r = results.size()); Play.out.println("R " + r + " " + got); }
        Play.out.println("C " + i + " " + n + " " + way + " " + r);
        Play.cases++;
    }

    static final Set<String> SPOKEN = Set.of("S", "C", "P", "N", "O", "G", "W", "X", "V");
    /** The world with one block, the player and the click; then what is different. */
    static String play(String it, BlockState b, int[] way) { return play(it, b, way, way[2] == 2 ? Direction.DOWN : Direction.UP, 0.5, way[2] == 2 ? 0.0 : 1.0, 0.5, 1); }
    /** `times` clicks on the same spot; for more than one, what the block holds is written too. */
    static String play(String it, BlockState b, int[] way, Direction face, double fx, double fy, double fz, int times) {
        level.clear(77);
        Rig.made = new ArrayList<>();
        int up = way[2] == 1 ? 255 : way[2] == 2 ? -128 : 0;
        BlockState stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        for (int x = -4; x <= 5; x++) for (int z = -4; z <= 6; z++) for (int y = 62; y <= 63; y++) if (y + up >= -64) level.put(x, y + up, z, stone);
        BlockPos at = new BlockPos(1, 64 + up, 2);
        if (b != null) level.put(1, 64 + up, 2, b);
        if (way[2] == 3) UseLevel.guarded = at;
        var out = Play.out;
        Play.out = new java.io.PrintWriter(java.io.Writer.nullWriter());
        ServerPlayer p;
        try { p = Play.player(GameType.values()[way[0]], 0.5, 64.0 + up, 0.5, 20.0f, 30.0f); Play.settle(p); } finally { Play.out = out; }
        // Who has lived a tick is heard putting on armour.
        RigLevel.put(net.minecraft.world.entity.Entity.class, "firstTick", p, false);
        p.getInventory().setItem(0, stack(it));
        p.setShiftKeyDown(way[1] == 1);
        if (first != null) first.accept(p);
        String before = Play.hex(p.getInventory().getItem(0));
        level.written.clear();
        level.events.setLength(0);
        UseLevel.felt = new ArrayList<>();
        UseLevel.bolts.clear();
        if (act != null) act.accept(p); else for (int t = 0; t < times; t++)
        if (b == null) p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 20.0f, 30.0f));
        else p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(1 + fx, 64.0 + up + fy, 2 + fz), face, at, false), 1));
        StringBuilder s = new StringBuilder();
        for (int c = 0; c < p.getInventory().getContainerSize(); c++) {
            String now = Play.hex(p.getInventory().getItem(c));
            if (!now.equals(c == 0 ? before : "00")) s.append("i").append(c).append('=').append(now).append(' ');
        }
        TreeMap<String, Integer> changed = new TreeMap<>();
        for (BlockPos w : level.written) {
            BlockState now = level.getBlockState(w), was = w.equals(at) && b != null ? b : w.getY() - up <= 63 && w.getY() - up >= 62 ? stone : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            if (now != was) changed.put(w.getX() + "," + (w.getY() - up) + "," + w.getZ(), Block.getId(now));
        }
        changed.forEach((k, v) -> s.append("b").append(k).append('=').append(v).append(' '));
        if (times > 1) {
            var e = level.getBlockEntity(at);
            if (e != null) s.append("t").append(e.saveCustomOnly(level.registryAccess()).toString().replace(' ', '_')).append(' ');
        }
        TreeMap<String, Integer> told = new TreeMap<>();
        for (String line : level.events.toString().split("\n")) {
            String[] w = line.split(" ");
            switch (w[0]) {
                case "S" -> told.merge("s" + w[2], Integer.parseInt(w[3]), Integer::sum);
                case "C" -> told.merge("c" + w[2], 1, Integer::sum);
                case "P" -> { if (!w[2].equals("block")) told.merge("p" + w[2] + (w[2].equals("cooldown") ? "," + w[3] + "," + w[4] : w[2].equals("chat") ? "," + w[3] : ""), 1, Integer::sum); }
                case "N" -> told.merge("n" + w[1] + (w[8].equals("0") ? "" : ",hidden"), 1, Integer::sum);
                case "O" -> { if (w[6].equals("0")) told.merge("o" + w[1], 1, Integer::sum); }
                case "L", "G" -> told.merge("l" + w[1], 1, Integer::sum);
                case "W" -> { if (w[2].equals("swing")) told.merge("pswing", 1, Integer::sum); }
                case "E" -> told.merge("psign," + w[1], 1, Integer::sum);
                default -> {}
            }
        }
        for (int type : UseLevel.hushed) {
            told.merge("l" + type, -1, (x, y) -> x + y == 0 ? null : x + y);
            told.merge("l" + type + ",hidden", 1, Integer::sum);
        }
        UseLevel.hushed.clear();
        for (String line : UseLevel.felt) {
            // From the usual height, wherever the player is.
            String[] w = line.split(",");
            told.merge(w[0] + "," + w[1] + "," + (Integer.parseInt(w[2]) - up) + "," + w[3] + "," + w[4], 1, Integer::sum);
        }
        UseLevel.felt = null;
        if (also != null) s.append(also.get());
        for (Entity e : level.entities) if (e != p) told.merge("e" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum);
        if (p.isUsingItem()) told.put("using", p.getUseItemRemainingTicks());
        if (p.containerMenu != p.inventoryMenu) told.put("menu", 1);
        if (p.isSleeping()) told.put("asleep", 1);
        told.forEach((k, v) -> s.append(k).append('=').append(v).append(' '));
        return s.length() == 0 ? "-" : s.toString().trim();
    }

    static void table(int part) throws Exception {
        items.clear(); results.clear(); blocks.clear(); broken.clear();
        UseLevel old = Play.level;
        Play.level = level = WholeLevel.whole();
        Rig.level = level;
        List<BlockState> all = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) if (!b.defaultBlockState().isAir() && b != net.minecraft.world.level.block.Blocks.MOVING_PISTON) all.add(b.defaultBlockState());
        List<String> every = new ArrayList<>();
        for (Item i : BuiltInRegistries.ITEM) if (i != Items.AIR) every.add(BuiltInRegistries.ITEM.getKey(i).getPath());
        List<BlockState> grounds = new ArrayList<>();
        for (String g : GROUNDS) grounds.add(Rig.state("minecraft:" + g));
        if (part < 4) { for (int k = part; k < all.size(); k += 4) for (String it : ACTIVE) one(it, all.get(k), 0); }
        else if (part < 8) { for (int k = part - 4; k < all.size(); k += 4) for (String it : FEW) for (int way = 1; way < 14; way++) if (way < 6 || way > 7 || it.length() < 6) one(it, all.get(k), way); }
        else for (int k = part - 8; k < every.size(); k += 4) {
            for (int way = 0; way < 14; way++) {
                if (way < 8) one(every.get(k), null, way);
                for (int g = 0; g < grounds.size(); g++) if (way < 3 || way == 4 || way >= 8 && g == 0) one(every.get(k), grounds.get(g), way);
            }
        }
        broken.forEach((k, v) -> Rig.TELL.println("broken " + v + " " + k));
        Play.level = old;
        Rig.level = old;
        UseLevel.live = old;
        RigLevel.Server.LEVEL = old;
    }

    /** Blocks that hold something, by their states. */
    static final String[] HOLDERS = {"oak_sign[rotation=0]", "oak_sign[rotation=5]", "oak_sign[rotation=8]", "oak_wall_sign[facing=north]", "oak_wall_sign[facing=south]", "oak_wall_sign[facing=west]", "oak_wall_sign[facing=east]",
        "oak_hanging_sign[rotation=3]", "oak_wall_hanging_sign[facing=north]", "oak_wall_hanging_sign[facing=east]", "chiseled_bookshelf[facing=north]", "chiseled_bookshelf[facing=south]", "chiseled_bookshelf[facing=west]", "chiseled_bookshelf[facing=east]",
        "oak_shelf[facing=north]", "oak_shelf[facing=south]", "oak_shelf[facing=west]", "oak_shelf[facing=east]", "oak_shelf[facing=north,powered=true]", "oak_shelf[facing=west,powered=true]", "decorated_pot", "lectern", "lectern[facing=east]", "jukebox", "campfire",
        "soul_campfire", "campfire[lit=false]", "cauldron", "water_cauldron[level=1]", "water_cauldron[level=2]", "water_cauldron[level=3]", "lava_cauldron", "powder_snow_cauldron[level=1]", "powder_snow_cauldron[level=3]", "vault[vault_state=active]",
        "vault[vault_state=active,ominous=true]", "respawn_anchor", "respawn_anchor[charges=1]", "respawn_anchor[charges=3]", "respawn_anchor[charges=4]", "beehive[honey_level=5]", "bee_nest[honey_level=5]", "composter[level=6]", "composter[level=8]", "flower_pot",
        "potted_dandelion", "candle[candles=2,lit=true]", "candle[candles=2]", "candle_cake[lit=true]", "cake", "cake[bites=6]", "end_portal_frame", "end_portal_frame[eye=true]", "sweet_berry_bush[age=3]", "cave_vines[berries=true]", "tnt", "white_bed[part=head,facing=north]",
        "white_bed[part=foot,facing=south]", "note_block", "daylight_detector", "comparator", "repeater", "lever", "stone_button", "oak_door", "iron_door", "oak_trapdoor", "oak_fence_gate", "carved_pumpkin", "pumpkin", "oak_log", "copper_block", "waxed_copper_block", "exposed_copper",
        "dirt", "coarse_dirt", "rooted_dirt", "grass_block", "dirt_path", "farmland[moisture=7]", "sea_pickle[waterlogged=false]", "pink_petals", "leaf_litter", "turtle_egg", "snow[layers=2]", "redstone_wire", "redstone_ore", "dragon_egg", "bell", "crafter", "trial_spawner", "spawner",
        "suspicious_sand", "creeper_head", "white_banner", "conduit", "ender_chest", "shulker_box", "barrel", "furnace", "hopper", "beacon", "brewing_stand", "enchanting_table", "crafting_table", "stonecutter", "loom", "grindstone", "smithing_table", "cartography_table", "anvil",
        "command_block", "structure_block", "jigsaw", "light", "barrier", "scaffolding", "vine", "glow_lichen", "sculk_shrieker", "calibrated_sculk_sensor", "copper_bulb", "copper_golem_statue", "dried_ghast"};
    static final String[] GIVEN = {"", "stick", "stone", "red_dye", "black_dye", "ink_sac", "glow_ink_sac", "honeycomb", "book", "enchanted_book", "written_book[written_book_content={title:\"a\",author:\"b\",pages:[\"c\"]}]", "writable_book", "music_disc_13", "beef", "potato", "bucket", "water_bucket",
        "lava_bucket", "powder_snow_bucket", "glass_bottle", "potion[potion_contents={potion:water}]", "potion[potion_contents={potion:swiftness}]", "leather_boots[dyed_color=255]", "white_shulker_box", "white_banner[banner_patterns=[{pattern:stripe_top,color:red}]]", "trial_key", "ominous_trial_key",
        "glowstone", "shears", "wheat_seeds", "bone_meal", "dandelion", "red_candle", "candle", "flint_and_steel", "fire_charge", "iron_axe", "iron_shovel", "iron_hoe", "iron_pickaxe", "ender_eye", "compass", "brush", "pig_spawn_egg", "diamond_sword", "iron_boots", "bundle", "sea_pickle", "leaf_litter", "copper_ingot", "map"};

    static void holders(int part) throws Exception {
        items.clear(); results.clear(); blocks.clear(); broken.clear();
        UseLevel old = Play.level;
        Play.level = level = WholeLevel.whole();
        Rig.level = level;
        for (int k = part; k < HOLDERS.length; k += 4) {
            BlockState b = Rig.state("minecraft:" + HOLDERS[k]);
            for (String it : GIVEN) for (Direction f : Direction.values()) for (int spot = 0; spot < 2; spot++) for (int way : new int[] {0, 2, 1, 4}) for (int times = 2; times <= 3; times++) {
                if (way != 0 && (spot != 0 || times != 2)) continue;
                if (times == 3 && spot == 1) continue;
                double[] at = {spot == 0 ? 0.2 : 0.8, spot == 0 ? 0.7 : 0.3, spot == 0 ? 0.2 : 0.8};
                at[f.getAxis().ordinal()] = f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 : 0.0;
                String got;
                try { got = play(it, b, WAYS[way], f, at[0], at[1], at[2], times); }
                catch (Throwable t) {
                    got = "!";
                    Throwable c = t; while (c.getCause() != null) c = c.getCause();
                    broken.merge(c + " at " + (c.getStackTrace().length > 0 ? c.getStackTrace()[0] : ""), 1, Integer::sum);
                }
                int i = item(it), n = block(b);
                Integer r = results.get(got);
                if (r == null) { results.put(got, r = results.size()); Play.out.println("R " + r + " " + got); }
                Play.out.println("K " + i + " " + n + " " + way + " " + r + " " + f.ordinal() + " " + spot + " " + times);
                Play.cases++;
            }
        }
        broken.forEach((k, v) -> Rig.TELL.println("broken " + v + " " + k));
        Play.level = old;
        Rig.level = old;
        UseLevel.live = old;
        RigLevel.Server.LEVEL = old;
    }
}
