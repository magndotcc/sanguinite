package mcentityfixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;

/** What enchantments do as their wearer walks, and those that make explosions and lightning. */
final class Treads {
    static void feet(LivingEntity e) {
        UseLevel.log("Y " + e.getId() + " " + Rig.d(e.getAttributeValue(Attributes.MOVEMENT_SPEED)) + " " + Rig.d(e.getAttributeValue(Attributes.MOVEMENT_EFFICIENCY)));
    }
    static void walk(LivingEntity e, double x, double y, double z, boolean ground) {
        Play.step("walk " + e.getId() + " " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + " " + (ground ? 1 : 0), () -> {
            e.setPos(x, y, z);
            e.setOnGround(ground);
            call(e instanceof ServerPlayer ? ServerPlayer.class : LivingEntity.class, "onChangedBlock", new Class<?>[] {ServerLevel.class, BlockPos.class}, e, Play.level, e.blockPosition());
            feet(e);
        });
    }
    static void call(Class<?> of, String name, Class<?>[] kinds, Object on, Object... with) throws Exception {
        var m = of.getDeclaredMethod(name, kinds);
        m.setAccessible(true);
        m.invoke(on, with);
    }
    static void magic(LivingEntity e, int ticks) {
        Play.step("magic " + e.getId() + " " + ticks, () -> { e.tickCount = ticks; EnchantmentHelper.tickEffects(Play.level, e); });
    }
    static void gear(LivingEntity e) { Play.step("gear " + e.getId(), () -> { Play.detect(e); feet(e); }); }
    static void ground(String what) { Play.fill(-8, 63, -8, 8, 63, 8, "minecraft:" + what); }

    static void treading() {
        String[] boots = {"iron_boots[enchantments={soul_speed:1}]", "iron_boots[enchantments={soul_speed:2}]", "iron_boots[enchantments={soul_speed:3}]", "leather_boots[enchantments={soul_speed:3},damage=64]", "iron_boots[enchantments={soul_speed:3,unbreaking:3}]",
            "iron_boots[enchantments={frost_walker:1}]", "iron_boots[enchantments={frost_walker:2}]", "iron_boots[enchantments={frost_walker:2,soul_speed:1}]", "iron_boots[enchantments={soul_speed:40}]", "iron_boots"};
        for (GameType mode : Hands.MODES) for (String boot : boots) for (String floor : new String[] {"soul_sand", "soul_soil", "water", "stone", "water[level=3]"}) for (String way : new String[] {"", "glide", "hands"}) {
            if (mode != GameType.SURVIVAL && way.equals("hands")) continue;
            ServerPlayer p = Hands.one("walk " + boot + "/" + floor + "/" + way, mode, way.equals("hands") ? boot : "", "");
            if (!way.equals("hands")) Play.give(p, 36, "minecraft:" + boot);
            ground(floor);
            if (floor.startsWith("water")) Play.spawn("cow", 2.5, 62.5, 0.5);
            double y = floor.equals("soul_sand") ? 63.875 : 64.0;
            if (way.equals("glide")) Play.set(p, "glide=1");
            gear(p);
            for (int n = 0; n < 3; n++) walk(p, 0.5 + n * 0.8, y, 0.5 - n, true);
            // In the air over it, and then back on other ground.
            walk(p, 1.5, y + 1.0, 0.5, false);
            Play.set(p, "known=0.1,0,0.2");
            magic(p, 5);
            Play.set(p, "ground=1");
            walk(p, 1.5, y, 0.5, true);
            for (int n = 9; n < 16; n++) magic(p, n);
            for (int n = 20; n < 60; n += 5) magic(p, n);
            Play.put(3, 63, 3, "minecraft:stone");
            walk(p, 3.5, 64.0, 3.5, true);
            magic(p, 100);
            walk(p, 1.5, y, 1.5, true);
            Play.give(p, 36, "minecraft:air");
            gear(p);
            Play.give(p, 36, "minecraft:" + boots[2]);
            gear(p);
        }
        for (String boot : boots) for (String floor : new String[] {"soul_sand", "water"}) for (String kind : new String[] {"zombie", "piglin", "armor_stand"}) for (boolean rides : new boolean[] {false, true}) {
            ServerPlayer p = Hands.one("mob " + kind + "/" + boot + "/" + floor + "/" + rides, GameType.SURVIVAL, "", "");
            ground(floor);
            Play.settle(p);
            LivingEntity e = (LivingEntity) Play.spawn(kind, 0.5, 64.0, 0.5);
            Play.tune(e, "wear=2:minecraft:" + boot);
            if (rides) Play.tune(e, "on=" + Play.spawn("pig", 0.5, 64.0, 0.5).getId());
            double y = floor.equals("soul_sand") ? 63.875 : 64.0;
            for (int n = 0; n < 4; n++) walk(e, 0.5 + n, y, 0.5, true);
            magic(e, 10);
        }
    }

    /** What blocks in sulfur cubes do where the cube stands. */
    static void cubes() {
        String[] blocks = {"blue_ice", "ice", "packed_ice", "snow_block", "stone", "magma_block", "tnt", "slime_block"};
        for (String block : blocks) for (String floor : new String[] {"water", "stone", "water[level=3]", "soul_sand", "lava"}) for (String then : new String[] {"air", "stone", "packed_ice", "blue_ice"}) for (boolean magic : new boolean[] {false, true}) {
            ServerPlayer p = Hands.one("cube " + block + "/" + floor + "/" + then + "/" + magic, GameType.SURVIVAL, "", "");
            ground(floor);
            Play.settle(p);
            LivingEntity e = (LivingEntity) Play.spawn("sulfur_cube", 0.5, 64.0, 0.5);
            if (magic) Play.tune(e, "wear=2:minecraft:iron_boots[enchantments={frost_walker:1}]");
            for (int n = 0; n < 2; n++) walk(e, 0.5 + n, 64.0, 0.5, true);
            Play.tune(e, "wear=6:minecraft:" + block);
            gear(e);
            for (int n = 0; n < 3; n++) walk(e, 0.5 - n, 64.0, 0.5 + n, n != 1);
            Play.tune(e, "wear=6:minecraft:" + then);
            gear(e);
            for (int n = 0; n < 2; n++) walk(e, -3.5 + n, 64.0, -3.5, true);
        }
    }

    static void bursts() {
        for (GameType mode : Hands.MODES) for (int level = 1; level < 5; level++) for (String way : new String[] {"", "ground=0 fall=1.4", "ground=0 fall=1.6", "ground=0 fall=9.0", "ground=0 fall=3.0 glide=1"}) for (String with : new String[] {"", ",density:3", ",breach:2"}) {
            ServerPlayer p = Hands.one("burst " + level + with + "/" + way, mode, "mace[enchantments={wind_burst:" + level + with + "}]", "");
            Play.settle(p);
            Entity e = Play.spawn("cow", 0.5, 64.0, 2.0);
            if (!way.isEmpty()) Play.set(p, way.split(" "));
            Play.attack(p, e);
        }
    }

    static void dragonparts() {
        for (GameType mode : Hands.MODES) for (String arm : new String[] {"", "stick", "iron_sword[enchantments={sharpness:5,knockback:2,fire_aspect:2,sweeping_edge:3,unbreaking:3}]", "mace[enchantments={density:3,wind_burst:1}]", "iron_axe[enchantments={smite:3}]", "trident"})
            for (int part = 0; part < 8; part++) for (String way : new String[] {"ground=1", "ground=0 fall=2.5", "ground=1 sprint=1", "ground=1 strength=5"}) {
                ServerPlayer p = Hands.one("part " + part + "/" + arm + "/" + way, mode, arm, "");
                // The dragon last: each of its parts draws a seed of its own.
                Play.spawn("cow", 1.5, 64.0, 2.5);
                var d = (net.minecraft.world.entity.boss.enderdragon.EnderDragon) Play.spawn("ender_dragon", 0.5, 64.0, 4.5);
                Play.settle(p);
                Play.set(p, way.split(" "));
                var hit = d.getSubEntities()[part];
                hit.setPos(0.5, 64.0, 2.5);
                int k = part;
                for (int n = 0; n < 2; n++) Play.step("hitpart " + p.getId() + " " + d.getId() + " " + k + " " + hit.getId(), () -> { p.attack(hit); UseLevel.log("K " + Rig.f(d.getHealth()) + " " + d.getRemainingFireTicks()); });
            }
    }

    /** Spears find the dragon through its parts: a thrust strikes each of them, a spear held out the dragon itself. */
    static void dragonspears() {
        String[] arms = {"wooden_spear", "iron_spear[enchantments={sharpness:3,knockback:1,fire_aspect:1}]", "netherite_spear[damage=2030]", "stick[piercing_weapon={deals_knockback:false,dismounts:true}]", "mace[piercing_weapon={deals_knockback:true},enchantments={density:2}]"};
        // Which parts stand on the line, by their number and how far away.
        String[] lines = {"0:2.9", "1:2.9", "2:3.4", "5:2.4", "7:3.0", "0:2.4,2:3.6", "2:2.4,0:3.6", "3:2.2,4:3.0,5:3.8", "6:6.5"};
        for (String arm : arms) for (String line : lines) for (GameType mode : Hands.MODES) for (String way : new String[] {"strength=40", "strength=5", "sprint=1", "ground=0 fall=3.0"}) for (boolean cow : new boolean[] {false, true}) {
            if (cow && !way.equals("strength=40")) continue;
            ServerPlayer p = Hands.one("dragon thrust " + arm + "/" + line + "/" + way + "/" + cow, mode, arm, "");
            if (cow) Play.spawn("cow", 0.0, 64.0, 2.4);
            var d = dragon(line);
            Play.settle(p);
            Play.set(p, way.split(" "));
            Play.stab(p);
            Play.hold(p, 11);
            Play.set(p, "strength=40");
            Play.stab(p);
        }
        for (String arm : new String[] {"iron_spear", "wooden_spear[enchantments={sharpness:2,fire_aspect:1}]"}) for (String line : lines) for (double speed : new double[] {0.0, 0.24, 0.3, 0.6}) for (GameType mode : Hands.MODES) {
            ServerPlayer p = Hands.one("dragon charge " + arm + "/" + line + "/" + speed, mode, arm, "");
            var d = dragon(line);
            Play.settle(p);
            Play.use(p, InteractionHand.MAIN_HAND);
            Play.hold(p, 11);
            Play.set(p, "known=" + -speed * 0.342 + ",0," + speed * 0.94);
            Play.hold(p, 1);
            Play.hold(p, 9);
            Play.hold(p, 12);
            Play.release(p);
        }
    }

    /** A dragon out of reach, some of whose parts stand in the player's line of sight (yaw 20, pitch 30). */
    static net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon(String line) {
        var d = (net.minecraft.world.entity.boss.enderdragon.EnderDragon) Play.spawn("ender_dragon", 0.5, 64.0, 30.5);
        for (String one : line.split(",")) {
            String[] kv = one.split(":");
            int n = Integer.parseInt(kv[0]);
            double far = Double.parseDouble(kv[1]);
            var part = d.getSubEntities()[n];
            part.setPos(0.5 - far * 0.342, 64.0, 0.5 + far * 0.94);
            Play.out.println("partat " + d.getId() + " " + n + " " + Rig.d(part.getX()) + " " + Rig.d(part.getY()) + " " + Rig.d(part.getZ()));
        }
        return d;
    }

    /** A trident's spin meets somebody. */
    static void spins() {
        for (GameType mode : Hands.MODES) for (String arm : new String[] {"trident[enchantments={riptide:3}]", "trident[enchantments={riptide:1,impaling:5,unbreaking:3}]", "trident[enchantments={riptide:2,sharpness:4,fire_aspect:2,knockback:2},damage=249]"})
            for (String now : new String[] {"", "stick", "iron_sword", "mace"}) for (String kind : new String[] {"cow", "skeleton", "squid", "iron_golem", "armor_stand"}) for (String way : new String[] {"ground=1", "ground=0 fall=2.5", "ground=0 sprint=1"}) {
                // They let go of the trident and have something else in the hand by then, or not.
                int cell = now.isEmpty() ? 0 : 5;
                ServerPlayer p = Hands.one("spin " + arm + "/" + now + "/" + kind + "/" + way, mode, now.isEmpty() ? arm : now, "");
                if (cell > 0) Play.give(p, cell, "minecraft:" + arm);
                Entity e = Play.spawn(kind, 0.5, 64.0, 2.0);
                Play.settle(p);
                Play.set(p, way.split(" "));
                var s = p.getInventory().getItem(cell);
                Play.step("spin " + p.getId() + " " + e.getId() + " " + cell, () -> {
                    p.startAutoSpinAttack(20, 8.0f, s);
                    java.lang.reflect.Method m = null;
                    for (Class<?> c = p.getClass(); m == null; c = c.getSuperclass()) for (java.lang.reflect.Method x : c.getDeclaredMethods()) if (x.getName().equals("doAutoAttackOnTouch")) m = x;
                    m.setAccessible(true);
                    m.invoke(p, e);
                });
            }
    }
}
