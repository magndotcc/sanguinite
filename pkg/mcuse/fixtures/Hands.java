package mcentityfixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** What clients say about hands, through vanilla's own packet handlers, and the hands' part of a player's tick. */
final class Hands {
    static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;
    static final GameType[] MODES = GameType.values();

    /** The slot, the two counters and the item remembered. */
    static void state(ServerPlayer p) {
        var breath = p.getEffect(MobEffects.WATER_BREATHING);
        UseLevel.log("H " + p.getId() + " " + p.getInventory().getSelectedSlot() + " " + RigLevel.get(LivingEntity.class, "attackStrengthTicker", p) + " " + RigLevel.get(LivingEntity.class, "itemSwapTicker", p)
            + " " + Play.hex((ItemStack) RigLevel.get(Player.class, "lastItemInMainHand", p)) + " " + (breath != null && breath.getDuration() == 200 ? 1 : 0));
    }
    static void say(ServerPlayer p, String command, Play.Step s) { Play.step(command, () -> { s.run(); state(p); }); }

    static void act(ServerPlayer p, Action a) { say(p, "act " + p.getId() + " " + a.ordinal(), () -> p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(a, BlockPos.ZERO, Direction.DOWN))); }
    static void slot(ServerPlayer p, int n) { say(p, "slot " + p.getId() + " " + n, () -> p.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(n))); }
    static void pick(ServerPlayer p, Entity e) { say(p, "pick " + p.getId() + " " + e.getId(), () -> p.connection.handlePickItemFromEntity(new ServerboundPickItemFromEntityPacket(e.getId(), false))); }
    static void used(ServerPlayer p, InteractionHand h, float y, float x) {
        say(p, "used " + p.getId() + " " + h.ordinal() + " " + Rig.f(y) + " " + Rig.f(x), () -> p.connection.handleUseItem(new ServerboundUseItemPacket(h, 1, y, x)));
    }
    static void usedOn(ServerPlayer p, InteractionHand h, int x, int y, int z, Direction face, double fx, double fy, double fz) {
        var hit = new BlockHitResult(new Vec3(x + fx, y + fy, z + fz), face, new BlockPos(x, y, z), false);
        say(p, "usedon " + p.getId() + " " + h.ordinal() + " " + x + " " + y + " " + z + " " + face.ordinal() + " " + Rig.d(fx) + " " + Rig.d(fy) + " " + Rig.d(fz), () -> p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(h, hit, 1)));
    }
    static void click(ServerPlayer p, Entity e, InteractionHand h, boolean sneaking) {
        Vec3 at = new Vec3(0.1, 0.5, 0.2);
        say(p, "clicked " + p.getId() + " " + e.getId() + " " + h.ordinal() + " " + (sneaking ? 1 : 0) + " " + Rig.d(at.x) + " " + Rig.d(at.y) + " " + Rig.d(at.z), () -> p.connection.handleInteract(new ServerboundInteractPacket(e.getId(), h, at, sneaking)));
    }
    /** Whole ticks of the player, of which only the state of the hands is written down. */
    static void ticks(ServerPlayer p, int n) {
        Play.level.events.setLength(0);
        for (int i = 0; i < n; i++) { Play.level.gameTime++; p.doTick(); }
        Play.level.events.setLength(0);
        state(p);
        Play.out.println("> ticks " + p.getId() + " " + n);
        Play.out.print(Play.level.events);
        Play.out.println(".");
    }

    static ServerPlayer one(String name, GameType mode, String main, String off) {
        Play.begin(name + "/" + mode.getName(), Uses.seed++);
        ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, 20.0f, 30.0f);
        if (!main.isEmpty()) Play.give(p, 0, "minecraft:" + main);
        if (!off.isEmpty()) Play.give(p, 40, "minecraft:" + off);
        return p;
    }

    static void hands() {
        String[] things = {"", "stone*3", "stone", "bread*2", "shield", "bow", "diamond_sword[enchantments={sharpness:3}]", "arrow*64"};
        for (GameType mode : MODES) for (String a : things) for (String b : things) {
            ServerPlayer p = one("swap " + a + "/" + b, mode, a, b);
            if (a.equals("bread*2") || b.equals("bread*2")) Play.set(p, "food=8,0");
            Play.settle(p);
            Play.use(p, b.equals("shield") ? OFF : MAIN);
            Play.hold(p, 3);
            act(p, Action.SWAP_ITEM_WITH_OFFHAND);
            Play.hold(p, 2);
            act(p, Action.DROP_ITEM);
            act(p, Action.SWAP_ITEM_WITH_OFFHAND);
            act(p, Action.DROP_ALL_ITEMS);
        }
        // Throwing away what is in use, wholly or a part of it.
        for (GameType mode : MODES) for (String a : things) for (Action how : new Action[] {Action.DROP_ITEM, Action.DROP_ALL_ITEMS}) for (int way = 0; way < 3; way++) {
            ServerPlayer p = one("drop " + a + "/" + how + "/" + way, mode, a, way == 2 ? "shield" : "");
            Play.set(p, "food=8,0");
            Play.settle(p);
            if (way > 0) { Play.use(p, way == 2 ? OFF : MAIN); Play.hold(p, 7); }
            act(p, how);
            Play.hold(p, 2);
            act(p, how);
            act(p, Action.RELEASE_USE_ITEM);
        }
        // Other slots, with something in use in either hand.
        for (int n : new int[] {0, 1, 8, 9, -1, 36}) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (Action end : new Action[] {Action.RELEASE_USE_ITEM, Action.CANCEL_USE_ITEM}) {
            ServerPlayer p = one("slot " + n + "/" + h + "/" + end, GameType.SURVIVAL, "bow", "shield");
            Play.give(p, 1, "minecraft:bow");
            Play.give(p, 9, "minecraft:arrow*5");
            Play.settle(p);
            Play.use(p, h);
            Play.hold(p, 25);
            slot(p, n);
            Play.hold(p, 3);
            act(p, end);
            slot(p, 0);
        }
        for (String w : new String[] {"wooden_spear", "iron_spear", "stone"}) for (int strength : new int[] {2, 100}) for (GameType mode : MODES) {
            ServerPlayer p = one("thrust " + w + "/" + strength, mode, w, "");
            Play.settle(p);
            Entity e = Play.spawn("cow", 0.0, 64.0, 2.6);
            Play.set(p, "strength=" + strength);
            act(p, Action.STAB);
        }
    }

    /** The item of every block state that `getCloneItemStack` gives where no block entity is, without and with its data. */
    static void clones() {
        var at = new net.minecraft.core.BlockPos(5, 90, 5);
        for (var b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            var states = b.getStateDefinition().getPossibleStates();
            Play.begin("clone " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath() + "/any", Uses.seed++);
            Play.step("clones " + net.minecraft.world.level.block.Block.getId(states.get(0)) + " " + states.size(), () -> {
                String old = "";
                for (int n = 0; n < states.size(); n++) {
                    String now = Play.hex(states.get(n).getCloneItemStack(Play.level, at, false)) + " " + Play.hex(states.get(n).getCloneItemStack(Play.level, at, true));
                    if (!now.equals(old)) UseLevel.log("Y " + n + " " + now);
                    old = now;
                }
            });
        }
    }

    static void picking() {
        String[] kinds = {"cow", "zombie", "ender_dragon", "iron_golem", "villager", "oak_boat", "bamboo_chest_raft", "minecart", "chest_minecart", "spawner_minecart", "tnt_minecart", "command_block_minecart", "furnace_minecart", "hopper_minecart", "armor_stand", "end_crystal", "painting", "leash_knot", "item_frame", "glow_item_frame", "cushion", "arrow", "experience_orb", "interaction", "marker", "mannequin", "snowball", "falling_block", "tnt"};
        for (String kind : kinds) for (GameType mode : MODES) for (int way = 0; way < 6; way++) {
            ServerPlayer p = one("pick " + kind + "/" + way, mode, way == 1 ? "stone" : "", "");
            String egg = kind.equals("spawner_minecart") ? "minecart" : BUILT.contains(kind) ? kind : kind + "_spawn_egg";
            if (kind.equals("leash_knot")) egg = "lead";
            if (kind.equals("cushion")) egg = "white_cushion";
            boolean known = net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.Identifier.parse(egg));
            if (way == 2 && known) Play.give(p, 5, "minecraft:" + egg + "*1");
            if (way == 3 && known) { Play.give(p, 0, "minecraft:stone"); Play.give(p, 20, "minecraft:" + egg + "*1"); }
            if (way == 4) for (int c = 0; c < 36; c++) Play.give(p, c, c < 3 ? "minecraft:iron_sword[enchantments={sharpness:1}]" : "minecraft:dirt*" + (c + 1));
            if (way == 5) { for (int c = 0; c < 9; c++) Play.give(p, c, "minecraft:iron_sword[enchantments={sharpness:1}]"); if (known) Play.give(p, 30, "minecraft:" + egg); }
            Play.settle(p);
            if (way == 1) slot(p, 4);
            if (BLOCKED.contains(kind)) Play.put(0, 64, 3, kind.equals("leash_knot") ? "oak_fence" : "stone");
            Entity e = Play.spawn(kind, 0.0, 64.0, 2.0);
            pick(p, e);
            pick(p, e);
        }
        for (GameType mode : new GameType[] {GameType.CREATIVE}) for (double z : new double[] {5.0, 8.0, 8.4, 8.6, 9.0, 12.0}) {
            ServerPlayer p = one("far " + z, mode, "stone", "");
            Play.settle(p);
            pick(p, Play.spawn("cow", 0.5, 64.0, z));
        }
        for (String s : new String[] {"stick*3", "filled_map[map_id=3]", "diamond_sword[damage=5]"}) for (GameType mode : MODES) {
            ServerPlayer p = one("framed " + s, mode, "stone", "");
            Play.settle(p);
            Entity e = Play.spawn("item_frame", 0.0, 64.0, 2.0);
            Play.set(p, "strength=100");
            ((net.minecraft.world.entity.decoration.ItemFrame) e).setItem(Play.item("minecraft:" + s), false);
            Play.out.println("tune " + e.getId() + " framed=" + Play.hex(((net.minecraft.world.entity.decoration.ItemFrame) e).getItem()));
            Play.level.events.setLength(0);
            pick(p, e);
        }
    }
    static final java.util.Set<String> BUILT = java.util.Set.of("oak_boat", "bamboo_chest_raft", "minecart", "chest_minecart", "tnt_minecart", "command_block_minecart", "furnace_minecart", "hopper_minecart", "armor_stand", "end_crystal", "painting", "item_frame", "glow_item_frame", "leash_knot");
    static final java.util.Set<String> BLOCKED = java.util.Set.of("leash_knot", "item_frame", "glow_item_frame", "painting");

    static void claims() {
        // Clicks on blocks: near and far, inside the block and beside it.
        String[] items = {"", "stone*5", "bread*2", "water_bucket", "stick", "flint_and_steel", "bow", "stick[interact_animation={type:stab,duration:9}]", "stone[interact_animation={type:none,duration:3}]*4"};
        for (GameType mode : MODES) for (String thing : items) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (int way = 0; way < 11; way++) {
            ServerPlayer p = one("on " + thing + "/" + h + "/" + way, mode, h == MAIN ? thing : "", h == OFF ? thing : "");
            Play.put(1, 64, 2, way == 1 ? "lever[face=floor]" : "stone");
            if (way == 2) Play.put(0, 64, 5, "stone");
            if (way == 3) Play.put(0, 64, 6, "stone");
            if (way == 4) Play.put(0, 64, 7, "stone");
            if (way == 5) Play.world("shielded=1,64,2");
            Play.settle(p);
            if (way == 10) Play.set(p, "strength=3");
            switch (way) {
                case 2 -> usedOn(p, h, 0, 64, 5, Direction.UP, 0.5, 1.0, 0.5);
                case 3 -> usedOn(p, h, 0, 64, 6, Direction.NORTH, 0.5, 0.5, 0.0);
                case 4 -> usedOn(p, h, 0, 64, 7, Direction.NORTH, 0.5, 0.5, 0.0);
                case 6 -> usedOn(p, h, 1, 64, 2, Direction.UP, 0.5, 1.6, 0.5);
                case 7 -> usedOn(p, h, 1, 64, 2, Direction.UP, 0.5, 1.5, 1.5);
                case 8 -> usedOn(p, h, 1, 64, 2, Direction.WEST, -0.6, 0.5, 0.5);
                case 9 -> usedOn(p, h, 1, 64, 2, Direction.DOWN, 0.5, 0.0, 0.5);
                default -> { usedOn(p, h, 1, 64, 2, Direction.UP, 0.5, 1.0, 0.5); usedOn(p, h, 1, 64, 2, Direction.UP, 0.5, 1.0, 0.5); }
            }
        }
        // The top and the bottom of the world.
        for (GameType mode : MODES) for (String thing : new String[] {"", "stone*5", "water_bucket", "lava_bucket", "bucket", "cod_bucket", "powder_snow_bucket", "flint_and_steel", "fire_charge*2", "stick", "milk_bucket", "stone[use_cooldown={seconds:3f}]*2"}) for (int way = 0; way < 6; way++) {
            Play.begin("edge " + thing + "/" + way + "/" + mode.getName(), Uses.seed++);
            boolean high = way < 3;
            int y = high ? 319 : -64;
            ServerPlayer p = Play.player(mode, 0.5, high ? 319.0 : -63.0, 0.5, 20.0f, 30.0f);
            if (!thing.isEmpty()) Play.give(p, 0, "minecraft:" + thing);
            Play.put(1, y, 2, "stone");
            Play.settle(p);
            switch (way) {
                case 0 -> usedOn(p, MAIN, 1, y, 2, Direction.UP, 0.5, 1.0, 0.5);
                case 1 -> usedOn(p, MAIN, 1, y, 2, Direction.EAST, 1.0, 0.5, 0.5);
                case 2 -> usedOn(p, MAIN, 1, 320, 2, Direction.UP, 0.5, 1.0, 0.5);
                case 3 -> usedOn(p, MAIN, 1, y, 2, Direction.DOWN, 0.5, 0.0, 0.5);
                case 4 -> usedOn(p, MAIN, 1, y, 2, Direction.EAST, 1.0, 0.5, 0.5);
                default -> usedOn(p, MAIN, 1, -65, 2, Direction.UP, 0.5, 1.0, 0.5);
            }
        }
        // Clicks into the air, looking somewhere else.
        for (GameType mode : MODES) for (String thing : new String[] {"", "snowball*3", "ender_pearl*2", "bread*2", "shield", "goat_horn", "stick", "iron_helmet", "snowball[interact_animation={type:stab,duration:12}]*3"}) for (InteractionHand h : new InteractionHand[] {MAIN, OFF})
            for (float[] r : new float[][] {{20.0f, 30.0f}, {200.0f, -45.0f}, {-725.5f, 100.0f}, {540.0f, -179.0f}}) {
                ServerPlayer p = one("air " + thing + "/" + h + "/" + r[0], mode, h == MAIN ? thing : "", h == OFF ? thing : "");
                Play.settle(p);
                used(p, h, r[0], r[1]);
                used(p, h, r[0], r[1]);
            }
        // Clicks on entities.
        for (GameType mode : MODES) for (String thing : new String[] {"", "bucket", "wheat*2", "stick", "shears", "bucket[interact_animation={type:none,duration:4}]"}) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (double z : new double[] {2.0, 5.5, 6.1, 6.6, 9.0}) for (boolean sneaking : new boolean[] {false, true}) {
            ServerPlayer p = one("entity " + thing + "/" + h + "/" + z + "/" + sneaking, mode, h == MAIN ? thing : "", h == OFF ? thing : "");
            Play.settle(p);
            Entity e = Play.spawn("cow", 0.5, 64.0, z);
            Entity m = Play.spawn("oak_boat", 0.5, 64.0, -z);
            click(p, e, h, sneaking);
            click(p, m, h, sneaking);
        }
    }

    static void wearing() {
        String[] things = {"iron_helmet", "diamond_chestplate[enchantments={binding_curse:1}]", "golden_leggings[damage=3]", "leather_boots", "elytra", "carved_pumpkin*3", "skeleton_skull*2", "turtle_helmet", "stick[equippable={slot:head}]*2", "stick[equippable={slot:offhand,equip_sound:\"minecraft:entity.cat.purr\"}]*3", "stick[equippable={slot:mainhand}]", "stone[equippable={slot:body}]", "stone[equippable={slot:saddle,swappable:false}]", "stick[equippable={slot:feet,allowed_entities:\"minecraft:cow\"}]", "stick[equippable={slot:legs,allowed_entities:[\"minecraft:player\",\"minecraft:pig\"]}]", "white_carpet", "saddle", "wolf_armor"};
        String[] worn = {"", "chainmail_helmet[enchantments={protection:1}]", "iron_helmet[enchantments={binding_curse:1}]", "same"};
        for (GameType mode : MODES) for (String thing : things) for (String on : worn) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (int full = 0; full < 2; full++) {
            ServerPlayer p = one("wear " + thing.replace(" ", "") + "/" + on + "/" + h + "/" + full, mode, h == MAIN ? thing : "", h == OFF ? thing : "");
            String over = on.equals("same") ? thing : on;
            if (!over.isEmpty()) for (int c = 36; c < 40; c++) Play.give(p, c, "minecraft:" + over);
            if (full == 1) for (int c = 0; c < 36; c++) if (c > 0 || h == OFF) Play.give(p, c, "minecraft:dirt*64");
            Play.settle(p);
            if (full == 1 || h == OFF) { RigLevel.put(Entity.class, "firstTick", p, false); Play.out.println("set " + p.getId() + " lived"); }
            Play.use(p, h);
            Play.use(p, h);
        }
    }

    /** The armour of wolves and horses. */
    static void barding() {
        String[] armours = {"wolf_armor", "wolf_armor[damage=2]", "wolf_armor[damage=18]", "wolf_armor[damage=42]", "wolf_armor[damage=60]", "wolf_armor[unbreakable={}]", "wolf_armor[enchantments={unbreaking:3}]", "wolf_armor[max_damage=10]"};
        String[] kinds = {"minecraft:player_attack", "minecraft:in_fire", "minecraft:fall", "minecraft:magic", "minecraft:out_of_world", "minecraft:cactus", "minecraft:arrow"};
        for (String armour : armours) for (String kind : kinds) for (float amount : new float[] {0.4f, 3.0f, 11.0f, 30.0f}) {
            ServerPlayer p = one("wolf " + armour + "/" + kind + "/" + amount, GameType.SURVIVAL, "", "");
            Play.world("deep=1");
            Entity e = Play.spawn("wolf", 0.5, 64.0, 2.5);
            Play.tune(e, "wear=6:minecraft:" + armour);
            Play.settle(p);
            for (int n = 0; n < 3; n++) { Play.hurt(e, kind, amount, p, p, null); if (e.isAlive()) Play.tune(e, "rest=1"); }
        }
        for (String armour : new String[] {"leather_horse_armor", "iron_horse_armor", "netherite_horse_armor", "iron_horse_armor[max_damage=9,max_stack_size=1,damage=3,equippable={slot:body,damage_on_hurt:true}]", "iron_horse_armor[max_damage=9,max_stack_size=1,damage_resistant={types:\"#minecraft:is_fire\"},equippable={slot:body}]"}) for (String kind : kinds) for (float amount : new float[] {0.4f, 9.0f}) {
            ServerPlayer p = one("horse " + armour + "/" + kind + "/" + amount, GameType.SURVIVAL, "", "");
            Play.world("deep=1");
            Entity e = Play.spawn("horse", 0.5, 64.0, 2.5);
            Play.tune(e, "wear=6:minecraft:" + armour);
            Play.settle(p);
            for (int n = 0; n < 3; n++) { Play.hurt(e, kind, amount, p, p, null); if (e.isAlive()) Play.tune(e, "rest=1"); }
        }
    }

    static void sticks() {
        for (GameType mode : MODES) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (String stick : new String[] {"carrot_on_a_stick", "warped_fungus_on_a_stick", "carrot_on_a_stick[damage=20,custom_name=x]", "warped_fungus_on_a_stick[damage=99,enchantments={unbreaking:3}]", "carrot_on_a_stick[unbreakable={},damage=24]"}) for (String mount : new String[] {"", "pig", "strider", "cow"}) for (boolean saddled : new boolean[] {true, false}) {
            ServerPlayer p = one(stick + "/" + h + "/" + mount + "/" + saddled, mode, h == MAIN ? stick : "", h == OFF ? stick : "");
            Play.settle(p);
            if (!mount.isEmpty()) {
                Entity e = Play.spawn(mount, 0.5, 64.0, 0.5);
                if (saddled) Play.tune(e, "wear=7:minecraft:saddle");
                Play.tune(p, "on=" + e.getId());
            }
            for (int n = 0; n < 2; n++) Play.use(p, h);
        }
        for (GameType mode : MODES) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (String map : new String[] {"map", "map*2", "map*64", "knowledge_book", "knowledge_book[max_stack_size=4,recipes=[]]*2", "knowledge_book[max_stack_size=4,recipes=[\"known_a\",\"x:known/b\"]]*2", "knowledge_book[recipes=[\"known_a\",\"missing\"]]", "knowledge_book[recipes=[\"known_c\"]]"}) for (int full = 0; full < 3; full++) {
            ServerPlayer p = one(map.replace(" ", "") + "/" + h + "/" + full, mode, h == MAIN ? map : "", h == OFF ? map : "");
            for (int c = 1; c < 36; c++) if (full > 0) Play.give(p, c, full == 2 && c == 9 ? "minecraft:filled_map[map_id=7]" : "minecraft:dirt*64");
            if (full > 0 && h == OFF) Play.give(p, 0, "minecraft:dirt*64");
            Play.settle(p);
            for (int n = 0; n < 2; n++) Play.use(p, h);
        }
    }

    static void handticks() {
        String[] things = {"", "stone*3", "stone*2", "stone[custom_name=x]*3", "iron_sword", "iron_sword[damage=3]", "iron_axe"};
        for (String a : things) for (String b : things) {
            ServerPlayer p = one("held " + a + "/" + b, GameType.SURVIVAL, a, "");
            Play.settle(p);
            ticks(p, 1);
            ticks(p, 3);
            Play.give(p, 0, b.isEmpty() ? "minecraft:air" : "minecraft:" + b);
            ticks(p, 1);
            ticks(p, 2);
        }
        for (GameType mode : MODES) for (int cell : new int[] {36, 37, 38, 39, 40, 0}) for (String worn : new String[] {"turtle_helmet", "turtle_helmet[equippable={slot:chest}]", "turtle_helmet[!equippable]", "iron_helmet"}) for (int water = 0; water < 2; water++) {
            ServerPlayer p = one("worn " + worn + "/" + cell + "/" + water, mode, "", "");
            Play.give(p, cell, "minecraft:" + worn);
            if (water == 1) for (int y = 64; y < 67; y++) Play.fill(-1, y, -1, 1, y, 1, "minecraft:water");
            Play.settle(p);
            if (water == 1) Play.set(p, "wet=1");
            ticks(p, 1);
            ticks(p, 5);
        }
    }
}
