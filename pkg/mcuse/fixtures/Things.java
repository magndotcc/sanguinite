package mcentityfixtures;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;

/** Things on walls and floors, on water, out of buckets and bundles; the brush and the debug stick. */
final class Things {
    static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;
    static final GameType[] MODES = GameType.values();

    /** A deep case with one player; see `Hands.one`. */
    static ServerPlayer one(String name, GameType mode, InteractionHand h, String what, float yaw, float pitch) {
        ServerPlayer p = Uses.holder(name.replace(' ', '_'), mode, h, "minecraft:" + what, yaw, pitch);
        Play.world("deep=1");
        return p;
    }
    static void on(ServerPlayer p, InteractionHand h, int x, int y, int z, Direction f) { Play.useOn(p, h, x, y, z, f, 0.5 + f.getStepX() * 0.5, 0.5 + f.getStepY() * 0.5, 0.5 + f.getStepZ() * 0.5); }

    static void hanging() {
        String[] things = {"item_frame*3", "glow_item_frame*2", "painting*5", "painting[painting/variant=kebab]", "painting[painting/variant=wither]", "item_frame[custom_name=x]", "item_frame[can_place_on={blocks:stone}]*2", "painting[can_place_on={blocks:stone}]"};
        for (String thing : things) for (Direction f : Direction.values()) for (GameType mode : MODES) for (String wall : new String[] {"stone", "wide", "glass", "slab", "torch", "repeater", "taken"}) {
            if (mode != GameType.SURVIVAL && !wall.equals("stone") && !wall.equals("wide")) continue;
            if (f.getAxis().isVertical() && !wall.equals("stone")) continue;
            InteractionHand h = (Uses.seed & 1) == 0 ? MAIN : OFF;
            ServerPlayer p = one("hang " + thing + "/" + f + "/" + wall, mode, h, thing, 33.0f, 10.0f);
            Direction side = f.getAxis().isVertical() ? Direction.EAST : f.getClockWise();
            Play.put(2, 66, 2, "minecraft:" + switch (wall) { case "glass" -> "glass"; case "slab" -> "oak_slab[type=top]"; case "repeater" -> "repeater"; default -> "stone"; });
            if (wall.equals("wide") || wall.equals("taken")) for (int a = -2; a <= 2; a++) for (int y = 64; y < 69; y++) Play.put(2 + a * side.getStepX(), y, 2 + a * side.getStepZ(), "minecraft:stone");
            if (wall.equals("torch")) Play.put(2 + f.getStepX(), 66, 2 + f.getStepZ(), "minecraft:torch");
            Play.settle(p);
            if (wall.equals("repeater")) Play.set(p, "sneak=1");
            on(p, h, 2, 66, 2, f);
            if (wall.equals("taken")) on(p, h, 2 + side.getStepX(), 67, 2 + side.getStepZ(), f);
            on(p, h, 2, 66, 2, f);
        }
    }

    static void cushions() {
        String[] grounds = {"stone", "oak_slab[type=bottom]", "short_grass", "hopper", "composter[level=0]", "composter[level=7]", "cauldron", "water_cauldron[level=3]", "oak_stairs[facing=north]", "oak_fence", "snow[layers=3]", "white_carpet", "magma_block", "ice", "farmland", "cactus", "chest", "slime_block", "oak_leaves"};
        for (String ground : grounds) for (Direction f : new Direction[] {Direction.UP, Direction.NORTH}) for (double[] at : new double[][] {{0.5, 0.5}, {0.05, 0.4}, {0.3, 0.85}}) for (GameType mode : MODES) {
            if (mode != GameType.SURVIVAL && (!ground.equals("stone") || f != Direction.UP)) continue;
            InteractionHand h = (Uses.seed & 1) == 0 ? MAIN : OFF;
            String[] colours = {"white", "red", "black", "lime"};
            ServerPlayer p = one("cushion " + ground + "/" + f + "/" + at[0], mode, h, colours[(int) (Uses.seed % 4)] + "_cushion*3", (Uses.seed % 8) * 47.0f - 170.0f, 30.0f);
            Play.put(1, 64, 2, "minecraft:" + ground);
            Play.settle(p);
            double top = switch (ground.split("\\[")[0]) { case "oak_slab" -> 0.5; case "snow" -> 0.25; case "white_carpet" -> 0.0625; case "farmland", "cactus" -> 0.9375; case "chest" -> 0.875; case "short_grass" -> 0.8125; default -> 1.0; };
            Play.useOn(p, h, 1, 64, 2, f, at[0], f == Direction.UP ? top : 0.4, f == Direction.UP ? at[1] : 0.0);
            Play.useOn(p, h, 1, 64, 2, f, at[0], f == Direction.UP ? top : 0.4, f == Direction.UP ? at[1] : 0.0);
        }
        // Something above it, somebody there, fire beside it, a name.
        for (String how : new String[] {"roof", "slab", "pig", "named", "fire", "fire2", "lava", "shielded"}) {
            ServerPlayer p = one("cushion at " + how, GameType.SURVIVAL, MAIN, "blue_cushion" + (how.equals("named") ? "[custom_name=y]" : "") + "*3", 100.0f, 30.0f);
            Play.put(1, 64, 2, how.equals("fire") ? "minecraft:netherrack" : "minecraft:stone");
            if (how.equals("roof")) Play.put(1, 65, 2, "minecraft:stone");
            if (how.equals("slab")) Play.put(1, 65, 2, "minecraft:oak_slab[type=top]");
            if (how.equals("fire")) Play.put(1, 65, 2, "minecraft:fire");
            if (how.equals("fire2")) Play.put(2, 65, 2, "minecraft:fire");
            if (how.equals("lava")) Play.put(1, 65, 2, "minecraft:lava[level=7]");
            if (how.equals("pig")) Play.spawn("pig", 1.5, 65.0, 2.5);
            if (how.equals("shielded")) Play.world("shielded=1,65,2");
            Play.settle(p);
            Play.useOn(p, MAIN, 1, 64, 2, Direction.UP, 0.5, 1.0, 0.5);
        }
    }

    /** Bottles in cauldrons, and what is washed there. */
    static void cauldrons() {
        String layers = "banner_patterns=[{pattern:creeper,color:red},{pattern:bricks,color:lime}]";
        String[] things = {"potion[potion_contents={potion:water}]", "potion[potion_contents={potion:water},max_stack_size=16]*3", "potion[potion_contents={potion:swiftness}]", "potion[!potion_contents]", "potion[potion_contents={potion:water,custom_color:77}]", "splash_potion[potion_contents={potion:water}]", "glass_bottle", "glass_bottle*5",
            "leather_boots[dyed_color=1234567,damage=3]", "leather_boots", "leather_horse_armor[dyed_color=99]", "wolf_armor[dyed_color=5]", "stick[dyed_color=5]", "red_banner[" + layers + "]*3", "red_banner[" + layers + ",custom_name=x]", "white_banner[banner_patterns=[{pattern:base,color:red}]]", "red_banner*2",
            "red_shulker_box[container=[{slot:3,item:{id:stick,count:2}}],custom_name=box]", "shulker_box", "blue_shulker_box[max_stack_size=16]*3", "red_cushion*2", "stone*3", "bucket*2", "water_bucket", "lava_bucket", "powder_snow_bucket", ""};
        String[] states = {"cauldron", "water_cauldron[level=1]", "water_cauldron[level=2]", "water_cauldron[level=3]", "lava_cauldron", "powder_snow_cauldron[level=2]"};
        for (String thing : things) for (String state : states) for (GameType mode : MODES) for (int sneak = 0; sneak < 2; sneak++) {
            if (mode != GameType.SURVIVAL && !state.equals("water_cauldron[level=2]") || sneak == 1 && (mode != GameType.SURVIVAL || !state.endsWith("1]"))) continue;
            InteractionHand h = (Uses.seed & 1) == 0 ? MAIN : OFF;
            ServerPlayer p = one("wash " + thing.replace(" ", "") + "/" + state + "/" + sneak, mode, h, thing.isEmpty() ? "stick" : thing, 33.0f, 30.0f);
            Play.put(1, 64, 2, "minecraft:" + state);
            if (thing.isEmpty()) Play.give(p, h == MAIN ? 0 : 40, "minecraft:air");
            Play.settle(p);
            if (sneak == 1) Play.set(p, "sneak=1");
            on(p, h, 1, 64, 2, Direction.UP);
            on(p, h, 1, 64, 2, Direction.UP);
        }
    }

    /** Whether what buckets keep of a mob beyond its looks is written down. */
    static boolean mobs;

    static void floating() {
        String[] things = {"lily_pad*3", "frogspawn*2", "lily_pad", "powder_snow_bucket", "lily_pad[can_place_on={blocks:water}]"};
        String[] scenes = {"", "water", "water[level=3]", "lava", "ice", "stone", "barrier[waterlogged=true]", "seagrass", "kelp", "oak_slab[type=bottom,waterlogged=true]", "covered", "short_grass"};
        for (String thing : things) for (String scene : scenes) for (GameType mode : MODES) for (float pitch : new float[] {50.0f, -20.0f}) {
            if (pitch < 0 && !scene.equals("water")) continue;
            InteractionHand h = (Uses.seed & 1) == 0 ? MAIN : OFF;
            ServerPlayer p = one("float " + thing + "/" + scene, mode, h, thing, -20.0f, pitch);
            if (!scene.isEmpty()) Play.fill(-1, 64, 1, 2, 64, 3, "minecraft:" + (scene.equals("covered") ? "water" : scene));
            if (scene.equals("short_grass")) Play.fill(-1, 63, 1, 2, 63, 3, "minecraft:dirt");
            if (scene.equals("covered")) Play.fill(-1, 65, 1, 2, 65, 3, "minecraft:white_carpet");
            Play.settle(p);
            Play.use(p, h);
            Play.use(p, h);
            on(p, h, 1, 64, 2, Direction.UP);
            on(p, h, 1, 64, 2, Direction.NORTH);
        }
        for (String thing : new String[] {"lily_pad", "frogspawn"}) for (int y : new int[] {318, 319}) {
            ServerPlayer p = one("high " + thing + "/" + y, GameType.SURVIVAL, MAIN, thing + "*2", 0.0f, 60.0f);
            Play.fill(-1, y, 0, 2, y, 3, "minecraft:water");
            p.snapTo(0.5, y + 1.0, 0.5, 0.0f, 60.0f);
            Play.out.println("move " + p.getId() + " " + Rig.d(0.5) + " " + Rig.d(y + 1.0) + " " + Rig.d(0.5));
            Play.settle(p);
            Play.use(p, MAIN);
        }
    }

    static void mobbuckets() {
        String full = "NoAI:1b,Silent:1b,NoGravity:1b,Glowing:1b,Invulnerable:1b,PersistenceRequired:1b,Health:1.5f", plain = "Health:2.0f,NoAI:0b,PersistenceRequired:0b";
        String[] things = {"cod_bucket", "cod_bucket[bucket_entity_data={" + full + "}]", "cod_bucket[bucket_entity_data={" + plain + "},custom_name=z]", "salmon_bucket[salmon/size=large]", "salmon_bucket[salmon/size=small,bucket_entity_data={" + plain + "}]",
            "tropical_fish_bucket[tropical_fish/pattern=betty,tropical_fish/base_color=red,tropical_fish/pattern_color=lime]", "pufferfish_bucket", "axolotl_bucket", "axolotl_bucket[axolotl/variant=blue,bucket_entity_data={" + full + ",Age:-200,AgeLocked:1b,HuntingCooldown:77L}]",
            "axolotl_bucket[bucket_entity_data={Age:300}]", "tadpole_bucket", "tadpole_bucket[bucket_entity_data={Age:300,AgeLocked:1b,Health:3.0f}]", "sulfur_cube_bucket", "sulfur_cube_bucket[bucket_entity_data={age:-300,age_locked:1b,Health:1.0f}]", "sulfur_cube_bucket[sulfur_cube_content={id:\"minecraft:stone\"}]"};
        String[] scenes = {"stone", "water", "lava", "short_grass", "oak_slab[type=bottom]", "wall", "nothing"};
        for (String thing : things) for (String scene : scenes) for (GameType mode : MODES) for (int sneak = 0; sneak < 2; sneak++) {
            if (mode != GameType.SURVIVAL && !scene.equals("stone") || sneak == 1 && !scene.startsWith("oak")) continue;
            InteractionHand h = (Uses.seed & 1) == 0 ? MAIN : OFF;
            ServerPlayer p = one("mob " + thing.replace(" ", "") + "/" + scene + "/" + sneak, mode, h, thing, 0.0f, scene.equals("wall") ? 0.0f : 38.0f);
            Play.world("mobs=1");
            if (scene.equals("short_grass")) Play.put(0, 63, 2, "minecraft:dirt");
            if (scene.equals("wall")) Play.put(0, 65, 2, "minecraft:stone");
            else if (!scene.equals("nothing")) Play.put(0, 64, 2, "minecraft:" + scene);
            Play.settle(p);
            if (sneak == 1) Play.set(p, "sneak=1");
            Play.use(p, h);
        }
    }

    static void bundles() {
        String[] things = {"bundle", "bundle[bundle_contents=[{id:stone,count:3},{id:egg,count:2},{id:dirt,count:1}]]", "red_bundle[bundle_contents=[{id:diamond_sword,count:1,components:{damage:4}}]]", "blue_bundle[bundle_contents=[{id:bundle,count:1,components:{bundle_contents:[{id:stick,count:4}]}},{id:stick,count:9}]]", "bundle[!bundle_contents]",
            "bundle[bundle_contents=[" + "{id:stick,count:1},{id:dirt,count:1},".repeat(30) + "{id:egg,count:1}]]"};
        for (String thing : things) for (GameType mode : MODES) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (int end : new int[] {3, 40, 230}) {
            ServerPlayer p = one("bundle " + thing.replace(" ", "") .substring(0, Math.min(40, thing.length())) + "/" + end, mode, h, thing, 77.0f, -12.0f);
            Play.settle(p);
            Play.use(p, h);
            Play.hold(p, 1);
            Play.hold(p, end);
            Play.release(p);
            Play.use(p, h);
            Play.hold(p, 11);
            Play.cancel(p);
        }
    }

    /** What the player scrolled to comes out first, once. */
    static void bundlepicks() {
        String[] things = {"bundle[bundle_contents=[{id:stone,count:3},{id:egg,count:2},{id:dirt,count:1}]]", "red_bundle[bundle_contents=[{id:diamond_sword,count:1,components:{damage:4}}]]", "bundle"};
        for (String thing : things) for (GameType mode : MODES) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (int entry = -1; entry < 4; entry++) for (int end : new int[] {1, 14}) {
            ServerPlayer p = one("pick " + entry + "/" + thing.replace(" ", "").substring(0, Math.min(40, thing.length())) + "/" + end, mode, h, thing, 77.0f, -12.0f);
            Play.settle(p);
            for (int n = 0; n < 2; n++) {
                var s = p.getItemInHand(h);
                net.minecraft.world.item.BundleItem.toggleSelectedItem(s, entry);
                var c = s.get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);
                Play.out.println("choose " + p.getId() + " " + Play.cell(h) + " " + (c == null ? -1 : c.getSelectedItemIndex()));
                Play.use(p, h);
                Play.hold(p, end);
                Play.release(p);
            }
        }
    }

    static void brushes() {
        String[] blocks = {"suspicious_sand", "suspicious_gravel", "stone", "sand", "barrier", "oak_slab[type=bottom]", "short_grass", "water", "moving_piston", "oak_fence"};
        for (String block : blocks) for (GameType mode : MODES) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (String brush : new String[] {"brush", "brush[damage=63]"}) {
            if (brush.length() > 5 && !block.startsWith("suspicious")) continue;
            ServerPlayer p = one("brush " + block + "/" + brush, mode, h, brush, 0.0f, 30.0f);
            Play.fill(-1, 64, 2, 2, 66, 3, "minecraft:" + block);
            Play.settle(p);
            Play.set(p, "looked=0,30");
            on(p, h, 0, 64, 2, Direction.NORTH);
            Play.hold(p, 4);
            Play.hold(p, 1);
            Play.hold(p, 31);
            Play.set(p, "looked=10,-80");
            Play.hold(p, 2);
            on(p, h, 0, 64, 2, Direction.NORTH);
            Play.set(p, "looked=0,30");
            on(p, h, 0, 64, 2, Direction.NORTH);
            Play.hold(p, 203);
        }
        // Somebody in between, who can be picked or not.
        for (String who : new String[] {"pig", "item", "arrow", "oak_boat", "item_frame", "armor_stand", "interaction", "experience_orb"}) for (double z : new double[] {1.5, 5.5}) {
            ServerPlayer p = one("brush past " + who + "/" + z, GameType.SURVIVAL, MAIN, "brush", 0.0f, 0.0f);
            Play.fill(-1, 64, 4, 2, 66, 4, "minecraft:sand");
            Play.spawn(who, 0.5, who.equals("item") || who.equals("arrow") ? 65.5 : 65.0, z);
            Play.settle(p);
            Play.set(p, "looked=0,0");
            on(p, MAIN, 0, 65, 4, Direction.NORTH);
            Play.hold(p, 12);
        }
    }

    static void debugging() {
        String[] blocks = {"stone", "oak_stairs[facing=west,half=top,shape=inner_left,waterlogged=true]", "oak_slab[type=double]", "redstone_wire[power=15]", "oak_log", "snow[layers=8]", "white_banner[rotation=4]", "wall_torch[facing=east]", "note_block[note=24]", "oak_fence"};
        String[] sticks = {"debug_stick", "debug_stick[debug_stick_state={\"minecraft:oak_stairs\":\"half\",\"minecraft:snow\":\"layers\"}]", "debug_stick[debug_stick_state={\"minecraft:oak_stairs\":\"waterlogged\"}]", "debug_stick[!debug_stick_state]"};
        for (String block : blocks) for (String stick : sticks) for (GameType mode : MODES) for (int way = 0; way < 4; way++) {
            if (mode != GameType.CREATIVE && way > 0) continue;
            ServerPlayer p = one("debug " + block + "/" + stick.replace(" ", "") + "/" + way, mode, MAIN, stick, 0.0f, 30.0f);
            if (way != 3) Play.world("op=1");
            Play.put(0, 64, 2, "minecraft:" + block);
            Play.settle(p);
            if (way == 1) Play.set(p, "sneak=1");
            for (int n = 0; n < 3; n++) {
                on(p, MAIN, 0, 64, 2, Direction.NORTH);
                Play.dig(p, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, 0, 64, 2, Direction.NORTH);
                if (way == 2 && n == 1) Play.set(p, "sneak=1");
            }
        }
        // Banners on maps.
        for (String block : new String[] {"white_banner", "red_wall_banner[facing=north]", "stone"}) for (String map : new String[] {"filled_map[map_id=7]", "filled_map[map_id=8]", "filled_map"}) for (GameType mode : MODES) {
            ServerPlayer p = one("banner " + block + "/" + map, mode, MAIN, map, 0.0f, 30.0f);
            Play.put(0, 64, 2, "minecraft:" + block);
            Play.settle(p);
            on(p, MAIN, 0, 64, 2, Direction.NORTH);
        }
    }

    /** Blocks only game masters may place, open and break. */
    static void masters() {
        String[] blocks = {"command_block", "chain_command_block[facing=up,conditional=true]", "repeating_command_block", "structure_block[mode=load]", "jigsaw", "test_block", "test_instance_block", "spawner", "stone"};
        for (String block : blocks) for (GameType mode : MODES) for (int op = 0; op < 2; op++) for (boolean off : new boolean[] {false, true}) {
            String item = block.contains("[") ? block.substring(0, block.indexOf('[')) : block;
            ServerPlayer p = one("master " + block + "/" + op, mode, off ? OFF : MAIN, item + "*3", 0.0f, 30.0f);
            if (op == 1) Play.world("op=1");
            Play.put(0, 64, 3, "minecraft:stone");
            Play.put(1, 64, 3, "minecraft:" + block);
            Play.settle(p);
            on(p, off ? OFF : MAIN, 0, 64, 3, Direction.NORTH);
            on(p, off ? OFF : MAIN, 1, 64, 3, Direction.NORTH);
            Play.set(p, "sneak=1");
            on(p, off ? OFF : MAIN, 1, 64, 3, Direction.NORTH);
            if (mode == GameType.CREATIVE) Play.dig(p, net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, 1, 64, 3, Direction.NORTH);
        }
    }
}
