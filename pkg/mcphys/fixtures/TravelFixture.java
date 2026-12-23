package mcphysfixtures;

import java.io.*;
import java.nio.file.Paths;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Whole `tick()`s of a living entity, one after another, with everything it steers by recorded. */
public final class TravelFixture {
    static final String[] SCENES = {
        "walk", "walk_stairs", "sprint_jump", "rough", "ice", "slime", "bed", "still_water", "flowing_water", "waterfall", "lava", "flowing_lava",
        "ladder", "vines", "scaffolding", "cobweb", "honey_wall", "soul_sand", "bubble_up", "bubble_down", "elytra", "slow_fall", "levitation",
        "swim", "dolphins", "depth_strider", "powder_snow", "berries", "strider", "trapdoor", "jump_boost", "edge", "creative", "bouncy", "wild",
    };
    static final int EACH = 10, TICKS = 120;

    static final class Act { float xxa, yya, zza, yRot, xRot; boolean jump, shift, sprint; int left; }

    static BlockState b(Block k) { return k.defaultBlockState(); }
    static BlockState water(int level) { return b(Blocks.WATER).setValue(LiquidBlock.LEVEL, level); }

    static Support.Small world(String scene, Support.Rng r, Subject e) {
        int n = 25;
        Support.Small s = new Support.Small(-12, 0, -12, n, 22, n);
        s.fill(-12, 0, -12, 12, 0, 12, b(Blocks.STONE));
        e.kind = r.chance(0.5) ? Subject.LIVING : Subject.PLAYER;
        e.y = 1; e.x = r.range(-2, 2); e.z = r.range(-2, 2);
        e.onGround = true;
        e.speed = r.pick(new Float[]{0.1f, 0.23f, 0.3f, 0.35f});
        if (e.kind == Subject.LIVING && r.chance(0.4)) { e.width = r.pick(new Float[]{0.4f, 0.9f, 1.4f}); e.height = e.width * 1.3f; e.eyes = e.height * 0.85f; }
        Direction[] sides = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
        switch (scene) {
            case "walk_stairs" -> {
                for (int k = 0; k < 90; k++) {
                    BlockState t = r.pick(new BlockState[]{b(Blocks.OAK_SLAB), Palette.named("white_carpet"), b(Blocks.STONE), b(Blocks.OAK_FENCE), b(Blocks.COBBLESTONE_WALL)});
                    if (r.chance(0.5)) t = b(Blocks.STONE_STAIRS).setValue(StairBlock.FACING, r.pick(sides));
                    s.set(r.below(25) - 12, 1 + r.below(2), r.below(25) - 12, t);
                }
                e.y = 3; e.onGround = false;
            }
            case "rough", "wild" -> {
                for (int k = 0; k < (scene.equals("wild") ? 900 : 200); k++) s.set(r.below(25) - 12, scene.equals("wild") ? 1 + r.below(6) : 1, r.below(25) - 12, Palette.shaped(r));
                e.y = 5 + r.unit() * 3; e.onGround = false;
                if (r.chance(0.3)) e.bounce = r.unit();
            }
            case "ice" -> s.fill(-12, 0, -12, 12, 0, 12, b(r.pick(new Block[]{Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE, Blocks.SLIME_BLOCK})));
            case "slime", "bed", "bouncy" -> {
                BlockState t = scene.equals("bed") ? Palette.named("red_bed") : b(Blocks.SLIME_BLOCK);
                if (!scene.equals("bouncy")) s.fill(-12, 0, -12, 12, 0, 12, t); else { e.bounce = r.unit(); s.fill(3, 1, -12, 3, 8, 12, b(Blocks.STONE)); s.fill(-4, 1, -12, -4, 8, 12, b(Blocks.STONE)); }
                e.y = 4 + r.unit() * 10; e.onGround = false; e.vx = r.range(-0.3, 0.3); e.vz = r.range(-0.3, 0.3);
            }
            case "still_water", "swim", "dolphins", "depth_strider", "lava" -> {
                s.fill(-9, 1, -9, 9, 8, 9, b(scene.equals("lava") ? Blocks.LAVA : Blocks.WATER));
                for (int k = 0; k < 12; k++) s.fill(r.below(17) - 8, 1, r.below(17) - 8, r.below(17) - 8, 2 + r.below(8), r.below(17) - 8, b(Blocks.STONE));
                s.fill(-10, 1, -10, 10, 8, -10, b(Blocks.STONE)); s.fill(-10, 1, 10, 10, 8, 10, b(Blocks.STONE));
                s.fill(-10, 1, -10, -10, 8, 10, b(Blocks.STONE)); s.fill(10, 1, -10, 10, 8, 10, b(Blocks.STONE));
                s.fill(-1, 1, -1, 1, 10, 1, b(scene.equals("lava") ? Blocks.LAVA : Blocks.WATER));
                s.fill(-1, 9, -1, 1, 10, 1, b(Blocks.AIR));
                e.x = r.range(-0.6, 0.6); e.z = r.range(-0.6, 0.6); e.y = r.range(2, 9); e.onGround = false;
                if (!scene.equals("still_water") && !scene.equals("lava")) e.kind = Subject.PLAYER;
                if (e.kind == Subject.PLAYER) { e.width = 0.6f; e.height = scene.equals("swim") ? 0.6f : 1.8f; e.eyes = scene.equals("swim") ? 0.4f : 1.62f; }
                e.dolphins = scene.equals("dolphins");
                if (scene.equals("depth_strider")) e.waterEff = (1 + r.below(3)) / 3.0f;
            }
            case "flowing_water", "flowing_lava" -> {
                Block k = scene.equals("flowing_lava") ? Blocks.LAVA : Blocks.WATER;
                for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
                    int l = Math.min(7, Math.abs(x + 3) / 2 + Math.abs(z) / 3);
                    if (l < 7) s.set(x, 1, z, b(k).setValue(LiquidBlock.LEVEL, l));
                    if (r.chance(0.08)) s.set(x, 1, z, b(Blocks.STONE));
                    if (r.chance(0.06)) s.set(x, 1, z, Palette.fluid(r, r.chance(0.2)));
                    if (r.chance(0.05)) s.set(x, 0, z, b(k).setValue(LiquidBlock.LEVEL, 8));
                }
                e.y = 1 + r.unit() * 2; e.onGround = false;
            }
            case "waterfall" -> {
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 1; y <= 12; y++) {
                    s.set(x, y, z, water(r.chance(0.8) ? 8 : r.below(16)));
                    if (r.chance(0.06)) s.set(x, y, z, r.pick(new BlockState[]{b(Blocks.STONE), b(Blocks.ICE), b(Blocks.OAK_FENCE), b(Blocks.STONE_SLAB).setValue(SlabBlock.WATERLOGGED, true)}));
                }
                e.y = 8 + r.unit() * 6; e.onGround = false;
            }
            case "ladder", "trapdoor", "vines", "scaffolding" -> {
                s.fill(-12, 1, 1, 12, 14, 1, b(Blocks.STONE));
                BlockState t = switch (scene) {
                    case "vines" -> b(r.pick(new Block[]{Blocks.VINE, Blocks.TWISTING_VINES, Blocks.CAVE_VINES}));
                    case "scaffolding" -> b(Blocks.SCAFFOLDING).setValue(ScaffoldingBlock.DISTANCE, 0);
                    default -> b(Blocks.LADDER).setValue(LadderBlock.FACING, Direction.NORTH);
                };
                if (t.hasProperty(VineBlock.SOUTH)) t = t.setValue(VineBlock.SOUTH, true);
                s.fill(-3, 1, 0, 3, 10, 0, t);
                if (scene.equals("scaffolding")) {
                    s.fill(-3, 1, -3, 3, 10, 0, b(Blocks.AIR));
                    for (int x = -3; x <= 3; x++) for (int z = -3; z <= 0; z++) for (int y = 1; y < 10; y++)
                        if (r.chance(0.6)) s.set(x, y, z, t.setValue(ScaffoldingBlock.DISTANCE, r.below(8)).setValue(ScaffoldingBlock.BOTTOM, r.chance(0.5)));
                }
                if (scene.equals("trapdoor")) for (int x = -3; x <= 3; x++) for (int y = 2; y < 10; y++)
                    if (r.chance(0.4)) s.set(x, y, 0, b(Blocks.OAK_TRAPDOOR).setValue(TrapDoorBlock.OPEN, r.chance(0.85)).setValue(TrapDoorBlock.FACING, r.chance(0.8) ? Direction.NORTH : Direction.EAST));
                e.z = 0.5; e.x = r.range(-2, 2); e.y = 1 + r.unit() * 8; e.onGround = false;
                e.width = 0.6f; e.height = 1.8f; e.eyes = 1.62f;
            }
            case "cobweb", "berries", "powder_snow" -> {
                BlockState t = b(scene.equals("cobweb") ? Blocks.COBWEB : scene.equals("berries") ? Blocks.SWEET_BERRY_BUSH : Blocks.POWDER_SNOW);
                for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) for (int y = 1; y <= 4; y++)
                    if (r.chance(scene.equals("powder_snow") ? 0.9 : 0.35)) s.set(x, y, z, t);
                e.y = 4 + r.unit() * 6; e.onGround = false; e.weaving = r.chance(0.3); e.boots = r.chance(0.5);
            }
            case "honey_wall" -> {
                s.fill(-12, 1, 1, 12, 18, 1, b(Blocks.HONEY_BLOCK));
                if (r.chance(0.5)) s.fill(-12, 0, -12, 12, 0, 12, b(Blocks.HONEY_BLOCK));
                e.y = 12 + r.unit() * 6; e.onGround = false; e.z = 0.6; e.vz = 0.1;
            }
            case "soul_sand" -> {
                for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++)
                    if (r.chance(0.7)) s.set(x, 0, z, b(r.pick(new Block[]{Blocks.SOUL_SAND, Blocks.HONEY_BLOCK, Blocks.SOUL_SOIL, Blocks.MUD})));
                if (r.chance(0.4)) e.moveEff = 1.0f;
            }
            case "bubble_up", "bubble_down" -> {
                s.fill(-6, 1, -6, 6, 10, 6, b(Blocks.WATER));
                for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
                    if (r.chance(0.6)) s.fill(x, 1, z, x, 7 + r.below(4), z, b(Blocks.BUBBLE_COLUMN).setValue(BubbleColumnBlock.DRAG_DOWN, scene.equals("bubble_down")));
                e.y = 1 + r.unit() * 11; e.onGround = false;
            }
            case "elytra" -> { e.kind = r.chance(0.7) ? Subject.PLAYER : Subject.LIVING; e.glider = r.chance(0.9); e.gliding = true; e.onGround = false; e.y = 60 + r.unit() * 40; e.vx = r.range(-1, 1); e.vz = r.range(-1, 1); e.xRot = (float) r.range(-60, 60); e.width = 0.6f; e.height = 0.6f; e.eyes = 0.4f;
                if (r.chance(0.3)) { e.y = 6; s.fill(6, 1, -12, 6, 15, 12, b(Blocks.STONE)); s.fill(-6, 1, -12, -6, 15, 12, b(Blocks.CAVE_VINES)); } }
            case "slow_fall" -> { e.slowFall = true; e.y = 15 + r.unit() * 6; e.onGround = false; }
            case "levitation" -> { e.levitation = r.below(4); s.fill(-12, 14, -12, 12, 14, 12, b(Blocks.STONE)); }
            case "strider" -> {
                e.kind = Subject.LIVING; e.lavaWalker = true; e.width = 0.9f; e.height = 1.7f; e.eyes = 1.4f;
                s.fill(-12, 1, -12, 12, 3, 12, b(Blocks.LAVA));
                for (int k = 0; k < 40; k++) s.set(r.below(25) - 12, 3, r.below(25) - 12, r.chance(0.5) ? b(Blocks.STONE) : Palette.fluid(r, true));
                e.y = 3.5 + r.unit() * 3; e.onGround = false;
            }
            case "jump_boost" -> e.jumpBoost = r.below(4);
            case "edge" -> {
                e.kind = Subject.PLAYER; e.width = 0.6f; e.height = 1.5f; e.eyes = 1.27f;
                for (int k = 0; k < 120; k++) s.set(r.below(25) - 12, 3, r.below(25) - 12, r.pick(new BlockState[]{b(Blocks.STONE), b(Blocks.OAK_SLAB), b(Blocks.OAK_FENCE), b(Blocks.STONE)}));
                s.fill(-3, 3, -3, 3, 3, 3, b(Blocks.STONE));
                e.y = 4;
            }
            case "creative" -> { e.kind = Subject.PLAYER; e.flying = true; e.onGround = false; e.width = 0.6f; e.height = 1.8f; e.eyes = 1.62f; e.y = 3 + r.unit() * 5; s.fill(4, 1, -12, 6, 6, 12, b(Blocks.WATER)); s.fill(-6, 1, -12, -4, 6, 12, b(Blocks.COBWEB)); }
            default -> {}
        }
        if (r.chance(0.15)) e.airDrag = (float) r.range(0.2, 1.6);
        if (r.chance(0.1)) e.friction = (float) r.range(0.2, 1.6);
        if (scene.equals("walk") && r.chance(0.2)) { e.noFriction = true; e.speed = 0.01f; }
        return s;
    }

    static void act(String scene, Support.Rng r, Subject e, Act a) {
        a.left = 5 + r.below(30);
        a.yRot = (float) r.range(-180, 180);
        a.xRot = (float) r.range(-60, 60);
        a.zza = r.chance(0.8) ? r.pick(new Float[]{1.0f, 1.0f, 0.5f, -1.0f}) : 0.0f;
        a.xxa = r.chance(0.3) ? r.pick(new Float[]{1.0f, -1.0f, 0.3f}) : 0.0f;
        a.yya = scene.equals("creative") && r.chance(0.6) ? r.pick(new Float[]{1.0f, -1.0f, 3.0f}) : 0.0f;
        a.jump = r.chance(0.3);
        a.shift = r.chance(0.12);
        a.sprint = r.chance(0.3);
        switch (scene) {
            case "sprint_jump", "jump_boost" -> { a.jump = r.chance(0.8); a.sprint = r.chance(0.8); a.zza = 1; }
            case "swim" -> { a.sprint = r.chance(0.9); a.zza = 1; }
            case "edge" -> { a.shift = r.chance(0.9); a.jump = false; }
            case "ladder", "trapdoor", "vines", "scaffolding", "honey_wall" -> { a.yRot = (float) r.range(-40, 40); a.shift = r.chance(0.35); }
            case "still_water", "lava", "bubble_down" -> a.jump = r.chance(0.6);
            case "slime", "bed", "bouncy" -> { a.zza = r.chance(0.4) ? 1 : 0; a.shift = r.chance(0.1); }
            default -> {}
        }
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        level.radius = 8;
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "travel.jsonl")) {
            for (int c = 0; c < SCENES.length; c++) for (int i = 0; i < EACH; i++) one(w, level, SCENES[c], c * 1000L + i + 77, i);
        }
        System.exit(0);
    }

    static void one(Support.Out w, FakeLevel level, String scene, long seed, int i) throws Exception {
        Support.Rng r = new Support.Rng(seed);
        Subject e = new Subject();
        Support.Small s = world(scene, r, e);
        s.install(level);
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        LivingEntity v = (LivingEntity) e.make(level);
        e.write(o);
        Subject.state(a, v);
        ByteArrayOutputStream steps = new ByteArrayOutputStream();
        DataOutputStream p = new DataOutputStream(steps);
        int ticks = 0;
        Act act = new Act();
        for (int t = 0; t < TICKS; t++) {
            if (act.left-- <= 0) act(scene, r, e, act);
            if (scene.equals("elytra")) { act.yRot += 5; act.xRot = Math.clamp(act.xRot + (float) r.range(-6, 6), -90, 90); }
            v.xxa = act.xxa; v.yya = act.yya; v.zza = act.zza;
            v.setYRot(act.yRot); v.setXRot(act.xRot);
            v.setJumping(act.jump);
            v.setShiftKeyDown(act.shift);
            if (v.isSprinting() != act.sprint) v.setSprinting(act.sprint);
            v.setSpeed((float) v.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
            p.writeFloat(act.xxa); p.writeFloat(act.yya); p.writeFloat(act.zza); p.writeFloat(act.yRot); p.writeFloat(act.xRot); p.writeFloat(v.getSpeed());
            p.writeByte((act.jump ? 1 : 0) | (act.shift ? 2 : 0) | (act.sprint ? 4 : 0));
            level.gameTime++;
            v.setOldPosAndRot();
            v.tickCount++;
            v.tick();
            Subject.state(a, v);
            a.writeDouble(Subject.landed(v));
            FixtureLiving.landed(v);
            ticks++;
            // The loaded chunks end at 128 blocks.
            if (Math.abs(v.getX()) > 120 || Math.abs(v.getZ()) > 120) break;
        }
        if (ticks < 100) throw new IllegalStateException(scene + i + " left the world after " + ticks);
        o.writeShort(ticks);
        o.write(steps.toByteArray());
        w.line(scene + i, in, out);
    }
}
