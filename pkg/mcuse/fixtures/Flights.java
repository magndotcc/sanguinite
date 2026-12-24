package mcentityfixtures;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;

/** Bobbers and firework rockets, from the hand to their end. */
final class Flights {
    static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;

    static ServerPlayer one(String name, GameType mode, InteractionHand hand, String thing, float yaw, float pitch) {
        Play.begin(name.replace(" ", "") + "/" + mode.getName(), Uses.seed++);
        ServerPlayer p = Play.player(mode, 0.5, 64.0, 0.5, yaw, pitch);
        Play.give(p, hand == MAIN ? 0 : 40, "minecraft:" + thing);
        return p;
    }
    static void pond(String water) { Play.fill(-6, 60, 2, 6, 63, 12, "minecraft:" + water); }

    static void fishing() {
        String[] rods = {"fishing_rod", "fishing_rod[enchantments={lure:3,luck_of_the_sea:2}]", "fishing_rod[damage=62]", "fishing_rod[enchantments={unbreaking:3,lure:5},damage=10]"};
        // Every length of wait, and what it brings.
        for (String rod : rods) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) for (int round = 0; round < 12; round++) {
            ServerPlayer p = one("pond " + rod + "/" + h + "/" + round, round % 5 == 4 ? GameType.CREATIVE : GameType.SURVIVAL, h, rod, -20.0f + 5 * round, 10.0f + round);
            pond("water");
            if (round % 3 == 1) Play.world("rain=1");
            if (round % 4 == 2) Play.fill(-8, 72, -8, 8, 72, 14, "minecraft:stone");
            if (round == 5) Play.put(0, 64, 6, "minecraft:lily_pad");
            if (round == 6) Play.fill(-2, 63, 4, 2, 63, 4, "minecraft:stone");
            Play.settle(p);
            Play.use(p, h);
            for (int n = 0; n < 14; n++) Play.fly(p, n < 4 ? 5 : n < 8 ? 30 : 47 + n * round % 11);
            Play.use(p, h);
            Play.use(p, h);
            Play.fly(p, 3);
        }
        // Pulled just when it bites: the state after each tick shows when that is.
        for (int round = 0; round < 40; round++) {
            ServerPlayer p = one("bite " + round, GameType.SURVIVAL, MAIN, rods[round % 4], 0.0f, 20.0f);
            pond("water");
            Play.settle(p);
            Play.use(p, MAIN);
            var hook = p.fishing;
            for (int n = 0; n < 900 && (int) RigLevel.get(net.minecraft.world.entity.projectile.FishingHook.class, "nibble", hook) <= round % 7; n++) Play.fly(p, n < 60 ? 10 : 1);
            Play.use(p, MAIN);
            Play.use(p, MAIN);
        }
        // Land, walls, flowing water, lava, and things that can be hooked.
        for (String ground : new String[] {"stone", "water[level=3]", "lava", "honey_block", "slime_block", "oak_slab", "cobweb"}) for (int pitch = -60; pitch <= 60; pitch += 24) {
            ServerPlayer p = one("on " + ground + "/" + pitch, GameType.SURVIVAL, MAIN, "fishing_rod", 10.0f, pitch);
            pond(ground);
            Play.fill(-6, 64, 10, 6, 68, 10, "minecraft:stone");
            Play.settle(p);
            Play.use(p, MAIN);
            for (int n = 0; n < 6; n++) Play.fly(p, 6);
            Play.use(p, MAIN);
        }
        for (String kind : new String[] {"cow", "armor_stand", "item", "minecart", "oak_boat", "arrow", "breeze", "end_crystal", "experience_orb", "tnt", "player", "villager"}) for (int way = 0; way < 5; way++) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            ServerPlayer p = one("hook " + kind + "/" + way, mode, MAIN, way == 4 ? "fishing_rod[damage=60]" : "fishing_rod", 0.0f, way == 1 ? 25.0f : 14.0f);
            Entity e = kind.equals("player") ? Play.player(GameType.SURVIVAL, 0.6, 64.0, 5.5, 0.0f, 0.0f) : Play.spawn(kind, 0.6, 64.0, way == 1 ? 3.0 : 5.5);
            Play.settle(p);
            Play.use(p, MAIN);
            for (int n = 0; n < 8; n++) Play.fly(p, 2);
            if (way == 2) { Play.step("gone " + e.getId(), e::discard); Play.fly(p, 1); Play.fly(p, 5); }
            if (way == 3) { Play.give(p, 0, "minecraft:stick"); Play.fly(p, 2); }
            Play.use(p, MAIN);
            Play.use(p, MAIN);
        }
        // Too far away, and too long on the ground.
        ServerPlayer p = one("long", GameType.SURVIVAL, MAIN, "fishing_rod", 0.0f, 80.0f);
        Play.settle(p);
        Play.use(p, MAIN);
        for (int n = 0; n < 13; n++) Play.fly(p, 100);
        for (int up = 0; up < 3; up++) {
            p = one("far " + up, GameType.SURVIVAL, MAIN, "fishing_rod", 0.0f, -50.0f);
            Play.fill(-8, 62, -8, 8, 63, 40, "minecraft:air");
            Play.settle(p);
            Play.use(p, MAIN);
            for (int n = 0; n < 8; n++) Play.fly(p, 10 + up);
            Play.use(p, MAIN);
        }
        for (GameType mode : new GameType[] {GameType.ADVENTURE, GameType.SPECTATOR}) {
            p = one("mode", mode, MAIN, "fishing_rod", 0.0f, 0.0f);
            Play.settle(p);
            Play.use(p, MAIN);
            Play.fly(p, 5);
            Play.use(p, MAIN);
        }
    }

    static void rockets() {
        String star = "{shape:star,colors:[I;1,2]}";
        String[] kinds = {"firework_rocket*3", "firework_rocket[fireworks={flight_duration:0b,explosions:[" + star + "]}]*3", "firework_rocket[fireworks={flight_duration:2b,explosions:[" + star + "," + star + "," + star + "]}]*3"};
        for (String kind : kinds) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) for (int way = 0; way < 14; way++) {
            // Put on a block, with things above and around it.
            ServerPlayer p = one("set " + kind + "/" + way, mode, MAIN, kind, 0.0f, 30.0f);
            if (way == 1) Play.fill(-1, 70, 1, 3, 70, 4, "minecraft:stone");
            if (way == 2) Play.fill(-1, 66, 1, 3, 66, 4, "minecraft:glass");
            Play.settle(p);
            if (way == 3) Play.spawn("cow", 1.5, 67.0, 2.5);
            if (way == 4) { Play.spawn("cow", 3.5, 64.0, 2.5); Play.spawn("armor_stand", 1.5, 64.0, 5.5); }
            if (way == 5) { Play.spawn("zombie", 1.5, 74.0, 2.5); Play.spawn("breeze", 1.5, 80.0, 2.5); }
            if (way == 6) { Play.fill(-1, 68, 1, 3, 68, 4, "minecraft:water"); Play.spawn("oak_boat", 1.5, 72.0, 2.5); }
            if (way == 7) { Play.spawn("breeze", 1.5, 68.0, 2.5); }
            if (way == 8) { Play.fill(2, 64, 1, 2, 67, 4, "minecraft:stone"); Play.spawn("cow", 4.5, 64.0, 2.5); }
            if (way == 9) Play.put(1, 67, 2, "minecraft:cobweb");
            if (way == 10) Play.put(1, 67, 2, "minecraft:cactus");
            Play.useOn(p, MAIN, 1, 63, 2, net.minecraft.core.Direction.UP, 0.4, 1.0, 0.6);
            for (int n = 0; n < 60; n++) Play.fly(p, 1);
        }
        for (String kind : kinds) for (int way = 0; way < 12; way++) for (InteractionHand h : new InteractionHand[] {MAIN, OFF}) {
            // Pulling a player who glides, or no longer does, or is gone.
            ServerPlayer p = one("ride " + kind + "/" + way + "/" + h, way == 7 ? GameType.CREATIVE : GameType.SURVIVAL, h, kind, 35.0f * way, -40.0f + 10 * way);
            Play.give(p, 38, "minecraft:elytra");
            if (way == 8) Play.give(p, h == MAIN ? 40 : 0, "minecraft:firework_rocket");
            Play.settle(p);
            Play.set(p, "glide=1", "v=0.1,-0.2,0.3");
            if (way == 5) Play.spawn("cow", 2.5, 64.0, 0.5);
            Play.use(p, h);
            for (int n = 0; n < 45; n++) {
                Play.fly(p, 1);
                if (n == 5 && way == 3) Play.set(p, "glide=0");
                if (n == 8 && way == 4) Play.set(p, "rot=170,-80");
            }
        }
        for (String kind : kinds) for (int pitch = -80; pitch <= 80; pitch += 40) for (int way = 0; way < 3; way++) {
            // Shot from a crossbow.
            ServerPlayer p = one("shot " + kind + "/" + pitch + "/" + way, GameType.SURVIVAL, OFF, kind, 20.0f, pitch);
            Play.give(p, 0, "minecraft:crossbow" + (way == 1 ? "[enchantments={multishot:1}]" : ""));
            if (way == 2) Play.fill(-6, 64, 6, 6, 70, 6, "minecraft:stone");
            Play.settle(p);
            Play.spawn("cow", -1.0, 64.0, 4.5);
            Play.use(p, MAIN);
            Play.hold(p, 30);
            Play.release(p);
            Play.use(p, MAIN);
            for (int n = 0; n < 40; n++) Play.fly(p, 1);
        }
    }

    /** At the edge of the world: bobbers bounce, rockets go off. */
    /** Tridents and arrows meet lightning rods and other blocks, in a thunderstorm and without one, under the sky and a roof. */
    static void rods() {
        String[] things = {"trident", "trident[enchantments={channeling:1}]", "trident[enchantments={channeling:1,loyalty:2,unbreaking:3},damage=30]"};
        for (String thing : things) for (String weather : new String[] {"thunder=1", "thunder=0", "rain=1"}) for (String block : new String[] {"lightning_rod", "weathered_lightning_rod", "waxed_oxidized_lightning_rod", "lightning_rod[facing=north]", "stone", "copper_block"})
            for (int roof = 0; roof < 2; roof++) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
                ServerPlayer p = one("rod " + thing + "/" + weather + "/" + block + "/" + roof, mode, MAIN, thing, 0.0f, -10.0f);
                Play.world(weather);
                Play.put(3, 64, 3, "minecraft:" + block);
                if (roof == 1) Play.put(3, 70, 3, "minecraft:stone");
                Play.settle(p);
                Play.use(p, MAIN);
                Play.hold(p, 12);
                Play.release(p);
                Entity e = null;
                for (Entity x : Play.level.entities) if (x instanceof net.minecraft.world.entity.projectile.arrow.ThrownTrident) e = x;
                Play.meets(e, 3, 64, 3, 3.5, 65.0, 3.5);
                Play.meets(e, 3, 64, 3, 3.0, 64.25, 3.75);
            }
        for (String bow : new String[] {"bow", "bow[enchantments={channeling:1}]"}) for (String block : new String[] {"lightning_rod", "stone"}) {
            ServerPlayer p = one("rod " + bow + "/" + block, GameType.SURVIVAL, MAIN, bow, 0.0f, -10.0f);
            Play.give(p, 9, "minecraft:arrow");
            Play.world("thunder=1");
            Play.put(3, 64, 3, "minecraft:" + block);
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 25);
            Play.release(p);
            Entity e = null;
            for (Entity x : Play.level.entities) if (x instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow) e = x;
            Play.meets(e, 3, 64, 3, 3.5, 65.0, 3.5);
        }
    }

    static void edges() {
        String star = "{shape:star,colors:[I;1,2]}";
        String[] borders = {"border=0,-2,16", "border=0.3,-3.1,16", "border=-4.5,0,14", "border=0,0,6"};
        for (String border : borders) for (int pitch = -50; pitch <= 40; pitch += 15) for (float yaw : new float[] {0.0f, -40.0f, 25.0f}) {
            ServerPlayer p = one("bobber " + border.replace("border=", "") + "/" + pitch + "/" + yaw, GameType.SURVIVAL, MAIN, "fishing_rod", yaw, pitch);
            Play.world(border);
            if (pitch == 10) pond("water");
            Play.settle(p);
            Play.use(p, MAIN);
            for (int n = 0; n < 12; n++) Play.fly(p, n < 6 ? 1 : 5);
            Play.use(p, MAIN);
        }
        for (String kind : new String[] {"firework_rocket", "firework_rocket[fireworks={flight_duration:1b,explosions:[" + star + "]}]"}) for (String border : borders) for (int pitch = -40; pitch <= 20; pitch += 20) {
            ServerPlayer p = one("rocket " + border.replace("border=", "") + "/" + pitch, GameType.SURVIVAL, OFF, kind, 10.0f, pitch);
            Play.world(border);
            Play.give(p, 0, "minecraft:crossbow");
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 30);
            Play.release(p);
            Play.use(p, MAIN);
            for (int n = 0; n < 30; n++) Play.fly(p, 1);
        }
        // What a rocket does to the blocks it runs into.
        for (String block : new String[] {"cactus", "honey_block", "wither_rose", "lava_cauldron", "big_dripleaf", "hopper", "slime_block", "campfire", "powder_snow", "tnt", "target"}) for (int pitch = -20; pitch <= 60; pitch += 20) for (int stars = 0; stars < 2; stars++) {
            ServerPlayer p = one("into " + block + "/" + pitch, GameType.SURVIVAL, OFF, stars == 0 ? "firework_rocket" : "firework_rocket[fireworks={flight_duration:1b,explosions:[" + star + "]}]", 0.0f, pitch);
            Play.fill(-3, 64, 5, 3, 68, 5, "minecraft:" + block);
            Play.give(p, 0, "minecraft:crossbow");
            Play.settle(p);
            Play.use(p, MAIN);
            Play.hold(p, 30);
            Play.release(p);
            Play.use(p, MAIN);
            for (int n = 0; n < 25; n++) Play.fly(p, 1);
        }
    }
}
