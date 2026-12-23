// Writes others.txt: small worlds of the block entities that look at players, mobs, light and loot, and what vanilla's do in
// them step by step. The format is described in other_tests.blood.
import com.google.common.collect.ImmutableList;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntConsumer;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.entity.trialspawner.*;
import net.minecraft.world.level.block.entity.vault.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.providers.number.ints.ConstantValue;
import net.minecraft.world.phys.*;

public class GenOthers {
    static PrintWriter out;
    static Random random;
    static OtherLevel level;
    static java.util.function.BiFunction<Long, Long, OtherLevel> maker = OtherLevel::start;
    static final Map<BlockPos, String> saved = new TreeMap<>(), hidden = new TreeMap<>();
    static final Map<Integer, Vec3> speeds = new TreeMap<>();
    static final Map<Integer, Boolean> torn = new TreeMap<>();
    static long seed;
    static final Set<BlockState> SOLID = new HashSet<>();

    static boolean solid(BlockState s) { return SOLID.contains(s); }

    // ---------- what changed ----------

    static Object field(Object o, String name) {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                continue;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        throw new RuntimeException(o.getClass() + "." + name);
    }

    static int flag(Object o, String name) { return (Boolean) field(o, name) ? 1 : 0; }

    static String openers(Object chest) {
        Object c = field(chest, "openersCounter");
        return field(c, "openCount") + " " + field(c, "maxInteractionRange");
    }

    /** What a block entity knows and does not save. */
    static String secrets(BlockEntity b) {
        return switch (b) {
            case BellBlockEntity x -> x.ticks + " " + flag(x, "shaking") + " " + field(x, "resonationTicks") + " " + flag(x, "resonating") + " " + (x.shaking ? x.clickDirection.get3DDataValue() : 0);
            case ShulkerBoxBlockEntity x -> field(x, "openCount") + " " + x.getAnimationStatus() + " " + field(x, "progress");
            case SignBlockEntity x -> x.getPlayerWhoMayEdit() == null ? "-" : "" + x.getPlayerWhoMayEdit().getLeastSignificantBits();
            case TheEndGatewayBlockEntity x -> "" + field(x, "teleportCooldown");
            case BeaconBlockEntity x -> field(x, "lastCheckY") + " " + !((List<?>) field(x, "beamSections")).isEmpty() + " " + !((List<?>) field(x, "checkingBeamSections")).isEmpty();
            case ConduitBlockEntity x -> x.isActive() + " " + x.isHunting() + " " + field(x, "nextAmbientSoundActivation") + " " + ((List<?>) field(x, "effectBlocks")).size();
            case CreakingHeartBlockEntity x -> field(x, "ticksExisted") + " " + field(x, "ticker") + " " + field(x, "emitter") + " " + field(x, "outputSignal");
            case PotentSulfurBlockEntity x -> "" + x.waitingCountdown;
            case ChestBlockEntity x -> openers(x);
            case EnderChestBlockEntity x -> openers(x);
            case BarrelBlockEntity x -> openers(x);
            case BrushableBlockEntity x -> field(x, "brushCount") + " " + field(x, "brushCountResetsAtTick") + " " + field(x, "coolDownEndsAtTick");
            default -> "";
        };
    }

    /** Vanilla saves these sets in an order that is different each time it is started (`Set.copyOf`). */
    static CompoundTag sorted(CompoundTag t) {
        for (String name : List.of("registered_players", "current_mobs")) {
            t.getList(name).ifPresent(list -> {
                List<Tag> all = new ArrayList<>(list);
                all.sort(Comparator.comparing(Tag::toString));
                ListTag s = new ListTag();
                s.addAll(all);
                t.put(name, s);
            });
        }
        return t;
    }

    static void note(boolean print) {
        List<String> lines = new ArrayList<>();
        Set<BlockPos> places = new TreeSet<>(saved.keySet());
        for (var c : level.chunks.values()) places.addAll(c.getBlockEntities().keySet());
        StringBuilder marks = new StringBuilder();
        for (BlockPos p : level.changed) marks.append(' ').append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ());
        level.changed.clear();
        if (!marks.isEmpty()) lines.add("c" + marks);
        for (BlockPos p : places) {
            BlockEntity b = level.getBlockEntity(p);
            if (b == null) {
                saved.remove(p);
                hidden.remove(p);
                lines.add("n " + TickLevel.at(p) + " -");
                continue;
            }
            String now = sorted(b.saveCustomOnly(Vanilla.access)).toString(), secret = secrets(b);
            if (!now.equals(saved.put(p.immutable(), now))) lines.add("n " + TickLevel.at(p) + " " + now);
            if (!secret.equals(hidden.put(p.immutable(), secret))) lines.add("x " + TickLevel.at(p) + " " + secret);
        }
        // What happened to entities, in no order.
        List<String> late = level.late;
        for (Entity e : level.entities) {
            if (e.isRemoved()) late.add("gone " + e.getUUID().getLeastSignificantBits());
            if (!(e instanceof Projectile) && !e.getDeltaMovement().equals(Vec3.ZERO)) {
                late.add("pushed " + e.getId() + " " + e.getDeltaMovement().y);
                e.setDeltaMovement(Vec3.ZERO);
            }
            if (e instanceof OtherLevel.Peasant v && v.getBrain().getMemory(MemoryModuleType.HEARD_BELL_TIME).isPresent()) {
                late.add("heard " + e.getId());
                v.getBrain().eraseMemory(MemoryModuleType.HEARD_BELL_TIME);
            }
            if (e instanceof Creaking c && c.isTearingDown() && torn.put(e.getId(), true) == null) late.add("torn " + e.getUUID().getLeastSignificantBits());
        }
        Collections.sort(late);
        for (String s : late) lines.add("~" + s);
        late.clear();
        level.entities.removeIf(Entity::isRemoved);
        long now = level.randomSeed();
        if (now != seed) lines.add("z " + now);
        seed = now;
        if (print) for (String s : lines) out.println("> " + s);
    }

    /** Prints a step and does it. */
    static void step(String line, Runnable what) {
        level.events.clear();
        out.println(line);
        what.run();
        level.finalizing = false;
        for (String s : level.events) out.println("> " + s);
        level.events.clear();
        note(true);
    }

    static void tick(int n) { for (int i = 0; i < n; i++) step("tick", level::tick); }

    static void start(String name, long time) {
        long s = random.nextLong() & 0xffffffffffffL;
        level = maker.apply(s, time);
        saved.clear();
        hidden.clear();
        torn.clear();
        seed = level.randomSeed();
        out.println("world " + s + " " + time + " " + name);
    }

    static void start(String name) { start(name, random.nextInt(100000)); }

    static void put(BlockPos p, BlockState s) { step("put " + TickLevel.at(p) + " " + Block.getId(s), () -> level.place(p, s)); }

    static void put(BlockPos p, Block b) { put(p, b.defaultBlockState()); }

    static void load(BlockPos p, String snbt) {
        step("load " + TickLevel.at(p) + " " + snbt, () -> {
            try {
                level.getBlockEntity(p).loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, Vanilla.access, TagParser.parseCompoundFully(snbt)));
            } catch (Exception e) {
                throw new RuntimeException(snbt, e);
            }
        });
    }

    static void rule(String name, boolean on) {
        step("rule " + name + " " + (on ? 1 : 0), () -> {
            switch (name) {
                case "spawners" -> level.rules.set(GameRules.SPAWNER_BLOCKS_WORK, on, null);
                case "mobs" -> level.rules.set(GameRules.SPAWN_MOBS, on, null);
                case "monsters" -> level.rules.set(GameRules.SPAWN_MONSTERS, on, null);
                case "wardens" -> level.rules.set(GameRules.SPAWN_WARDENS, on, null);
                case "peaceful" -> level.difficulty = on ? Difficulty.PEACEFUL : Difficulty.NORMAL;
                case "bees" -> level.bees = on;
                case "creakings" -> level.creakings = on;
                case "refuses" -> level.refuses = on;
                default -> throw new RuntimeException(name);
            }
        });
    }

    // ---------- somebody ----------

    static String kind(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(); }

    static void tell(Entity e) {
        String flags = "";
        if (e.isAlive()) flags += "a";
        if (e instanceof LivingEntity) flags += "l";
        if (e instanceof OtherLevel.Fake p) flags += "p" + (p.creative ? "c" : "") + (p.spectator ? "s" : "") + (p.reach ? "R" : "") + (p.careful ? "q" : "") + (p.damped ? "d" : "");
        if (e.is(EntityTypeTags.RAIDERS)) flags += "r";
        if (e instanceof Enemy) flags += "e";
        if (e.isInWaterOrRain()) flags += "w";
        Entity owner = e instanceof OtherLevel.Fake ? e : e instanceof Projectile x ? x.getOwner() : null;
        out.println("who " + e.getId() + " " + e.getUUID().getLeastSignificantBits() + " " + kind(e) + " " + e.getX() + " " + e.getY() + " " + e.getZ() + " " + e.getEyeY() + " " + e.getBbWidth() + " " + e.getBbHeight()
            + " " + (flags.isEmpty() ? "-" : flags) + " " + (owner == null ? "-" : "" + owner.getUUID().getLeastSignificantBits()));
    }

    static OtherLevel.Fake player(double x, double y, double z) {
        OtherLevel.Fake p = level.player(new Vec3(x, y, z));
        tell(p);
        return p;
    }

    static void move(Entity e, double x, double y, double z) {
        level.move(e, new Vec3(x, y, z));
        tell(e);
    }

    static <T extends Entity> T mob(T e, double x, double y, double z) {
        level.mob(e, new Vec3(x, y, z));
        tell(e);
        return e;
    }

    static void leave(OtherLevel.Fake p) {
        level.crowd.remove(p);
        out.println("leave " + p.getUUID().getLeastSignificantBits());
    }

    static void die(Entity e) {
        level.entities.remove(e);
        e.discard();
        out.println("leave " + e.getUUID().getLeastSignificantBits());
    }

    static void omen(OtherLevel.Fake p, Holder<MobEffect> e, int amplifier) {
        p.effects.put(e, new MobEffectInstance(e, 1000, amplifier));
        out.println("omen " + p.getId() + " " + e.unwrapKey().get().identifier() + " " + amplifier);
    }

    // ---------- worlds ----------

    static final BlockPos P = new BlockPos(5, 64, 5);

    static double near(int spread) { return 5.5 + (random.nextDouble() - 0.5) * 2 * spread; }

    static Direction anyDirection() { return Direction.values()[random.nextInt(6)]; }

    static void bell(int n) {
        start("bell " + n);
        put(P, Blocks.BELL);
        for (int i = 0; i < 4; i++) {
            mob(new OtherLevel.Peasant(level), near(40), 64 + random.nextInt(4), near(40));
            mob(new OtherLevel.Bandit(level), near(n % 3 == 0 ? 70 : 30), 64, near(30));
        }
        for (int i = 0; i < 6; i++) {
            Direction d = anyDirection();
            step("ring " + TickLevel.at(P) + " " + d.get3DDataValue(), () -> ((BellBlockEntity) level.getBlockEntity(P)).onHit(d));
            event(P, 1, d.get3DDataValue());
            if (i == 2 && !level.entities.isEmpty()) die(level.entities.get(1));
            if (i == 3) mob(new OtherLevel.Bandit(level), near(20), 64, near(20));
            tick(1 + random.nextInt(i == 4 ? 80 : 30));
        }
        tick(60);
    }

    static void event(BlockPos p, int a, int b) {
        step("event " + TickLevel.at(p) + " " + a + " " + b, () -> { if (level.getBlockEntity(p).triggerEvent(a, b)) level.late.add("told"); });
    }

    static void shulker(int n) {
        start("shulker " + n);
        put(P, Blocks.SHULKER_BOX.defaultBlockState().setValue(ShulkerBoxBlock.FACING, Direction.values()[n % 6]));
        OtherLevel.Fake a = player(6.5, 64, 5.5), b = player(4.5, 64, 5.5);
        boolean[] open = {false, false};
        int viewers = 0;
        for (int i = 0; i < 10; i++) {
            int k = random.nextInt(2);
            OtherLevel.Fake p = k == 0 ? a : b;
            open[k] = !open[k];
            boolean opens = open[k];
            step("lid " + TickLevel.at(P) + " " + p.getId() + " " + (opens ? 1 : 0), () -> {
                var box = (ShulkerBoxBlockEntity) level.getBlockEntity(P);
                if (opens) box.startOpen(p); else box.stopOpen(p);
            });
            viewers += opens ? 1 : -1;
            event(P, 1, viewers);
            tick(1 + random.nextInt(14));
        }
        event(P, 1, 0);
        tick(12);
    }

    static void sign(int n) {
        start("sign " + n);
        put(P, n % 2 == 0 ? Blocks.OAK_SIGN : Blocks.OAK_HANGING_SIGN);
        OtherLevel.Fake a = player(6.5, 64, 5.5);
        Runnable edit = () -> step("editor " + TickLevel.at(P) + " " + a.getUUID().getLeastSignificantBits(), () -> ((SignBlockEntity) level.getBlockEntity(P)).setAllowedPlayerEditor(a.getUUID()));
        edit.run();
        tick(3);
        a.reach = false;
        tell(a);
        tick(3);
        edit.run();
        a.reach = true;
        tell(a);
        tick(2);
        leave(a);
        tick(2);
    }

    static void gateway(int n) {
        start("gateway " + n);
        put(P, Blocks.END_GATEWAY);
        load(P, "{Age:" + (n == 0 ? 150 : 2370 - n * 10) + "L}");
        for (int i = 0; i < 3; i++) {
            tick(20 + random.nextInt(60));
            step("pass " + TickLevel.at(P), () -> {
                var g = (TheEndGatewayBlockEntity) level.getBlockEntity(P);
                if (!g.isCoolingDown()) {
                    TheEndGatewayBlockEntity.triggerCooldown(level, P, level.getBlockState(P), g);
                    level.late.add("free");
                }
            });
            if (i == 1) event(P, 1, 0);
        }
        tick(60);
    }

    static void sulfur(int n) {
        start("sulfur " + n);
        PotentSulfurState[] states = PotentSulfurState.values();
        EnumProperty<PotentSulfurState> state = PotentSulfurBlock.STATE;
        put(P, Blocks.POTENT_SULFUR.defaultBlockState().setValue(state, states[n % 5]));
        int water = 1 + random.nextInt(5);
        for (int i = 1; i <= water; i++) put(P.above(i), n % 7 == 6 && i == 2 ? Blocks.STONE : Blocks.WATER);
        if (n % 4 == 3) put(P.above(water + 1 + random.nextInt(8)), Blocks.STONE);
        if (n % 5 == 4) put(P.above(water + 1), Blocks.SCAFFOLDING);
        for (int i = 0; i < 3; i++) {
            put(new BlockPos(4 + i, 64 + water, 6), Blocks.WATER);
            player(4.5 + i + random.nextDouble() * 0.4, 64 + water - 0.3, 6.5);
            mob(new OtherLevel.Peasant(level), near(1), 64 + random.nextInt(8), near(1));
        }
        mob(new OtherLevel.Drowner(level), 5.5, 65 + random.nextInt(20), 5.5);
        level.crowd.get(1);
        for (int i = 0; i < 4; i++) {
            tick(60 + random.nextInt(40));
            if (i == 1) put(P.above(water), Blocks.AIR);
            if (i == 2) {
                put(P.above(water), Blocks.WATER);
                put(P, level.getBlockState(P).setValue(state, states[random.nextInt(5)]));
                step("reset " + TickLevel.at(P), () -> ((PotentSulfurBlockEntity) level.getBlockEntity(P)).resetCountdown());
            }
        }
    }

    static void beacon(int n) {
        start("beacon " + n);
        int levels = 1 + n % 4;
        for (int s = levels; s >= 1; s--)
            for (int x = -s; x <= s; x++) for (int z = -s; z <= s; z++) put(P.offset(x, -s, z), random.nextInt(3) == 0 ? Blocks.GOLD_BLOCK : Blocks.IRON_BLOCK);
        put(P, Blocks.BEACON);
        String[] first = {"speed", "haste", "resistance", "jump_boost", "strength"};
        String power = first[random.nextInt(levels * 2 > 5 ? 5 : levels * 2)];
        load(P, "{primary_effect:'minecraft:" + power + "'" + (n % 8 == 3 ? ",secondary_effect:'minecraft:regeneration'" : n % 8 == 7 ? ",secondary_effect:'minecraft:" + power + "'" : "") + "}");
        player(near(10), 64, near(10));
        player(near(40), 60, near(40));
        player(near(60), 80, near(60)).spectator = n % 2 == 0;
        tell(level.crowd.get(2));
        tick(100);
        put(P.above(5), Blocks.STAINED_GLASS.pick(DyeColor.BLUE));
        if (n % 3 == 0) put(P.above(18), Blocks.GLASS);
        tick(90);
        put(P.above(9), Blocks.STONE);
        tick(90);
        put(P.above(9), n % 2 == 0 ? Blocks.BEDROCK : Blocks.AIR);
        tick(90);
        put(P.offset(1, -1, 0), Blocks.DIRT);
        tick(170);
    }

    static void conduit(int n) {
        start("conduit " + n);
        for (BlockPos q : BlockPos.betweenClosed(P.offset(-1, -1, -1), P.offset(1, 1, 1))) put(q.immutable(), Blocks.WATER);
        put(P, Blocks.CONDUIT.defaultBlockState());
        int skipped = n % 3 == 0 ? 0 : n % 3 == 1 ? 9 : 24;
        List<BlockPos> frame = new ArrayList<>();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            int a = Math.abs(x), b = Math.abs(y), c = Math.abs(z);
            if ((a > 1 || b > 1 || c > 1) && (x == 0 && (b == 2 || c == 2) || y == 0 && (a == 2 || c == 2) || z == 0 && (a == 2 || b == 2))) frame.add(P.offset(x, y, z));
        }
        Collections.shuffle(frame, random);
        for (int i = skipped; i < frame.size(); i++) put(frame.get(i), random.nextBoolean() ? Blocks.PRISMARINE : Blocks.SEA_LANTERN);
        player(near(20), 64, near(20)).wet = true;
        tell(level.crowd.get(0));
        player(near(20), 64, near(20));
        player(near(90), 100, near(90)).wet = true;
        tell(level.crowd.get(2));
        for (int i = 0; i < 3; i++) {
            var z = mob(new OtherLevel.Drowner(level), near(6), 64, near(6));
            z.wet = i != 1;
            tell(z);
        }
        mob(new OtherLevel.Peasant(level), near(4), 64, near(4));
        tick(110);
        for (int i = 0; i < 3; i++) {
            Entity z = level.entities.get(0);
            if (i == 1) die(z); else move(z, near(12), 64, near(12));
            tick(45);
        }
        put(P.above(), Blocks.AIR);
        tick(50);
        put(P.above(), Blocks.WATER);
        tick(50);
    }

    static void call(Object o, String name, boolean value) {
        try {
            Method m = o.getClass().getDeclaredMethod(name, boolean.class);
            m.setAccessible(true);
            m.invoke(o, value);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static String bee(boolean nectar, int in, int min) {
        String more = random.nextInt(3) == 0 ? ",flower_pos:[I;1,70,2]" : "";
        if (random.nextInt(3) == 0) more += ",Age:" + (random.nextInt(2000) - 1000);
        if (random.nextInt(4) == 0) more += ",UUID:[I;1,2,3,4],Pos:[1d,2d,3d],Air:5s";
        return "{entity_data:{id:'minecraft:bee',HasNectar:" + (nectar ? 1 : 0) + "b" + more + "},ticks_in_hive:" + in + ",min_ticks_in_hive:" + min + "}";
    }

    static void hive(int n) {
        start("hive " + n);
        BlockState s = (n % 2 == 0 ? Blocks.BEE_NEST : Blocks.BEEHIVE).defaultBlockState().setValue(BeehiveBlock.FACING, Direction.from2DDataValue(n)).setValue(BeehiveBlock.HONEY_LEVEL, random.nextInt(6));
        put(P, s);
        List<String> bees = new ArrayList<>();
        for (int i = 0; i < 3; i++) bees.add(bee(random.nextInt(3) != 0, 560 + random.nextInt(40), 600));
        if (n % 5 == 4) bees.set(1, "{entity_data:{id:'minecraft:pig'},ticks_in_hive:595,min_ticks_in_hive:600}");
        load(P, "{bees:[" + String.join(",", bees) + "]" + (n % 3 != 0 ? ",flower_pos:[I;8,64,9]" : "") + "}");
        BlockPos front = P.relative(s.getValue(BeehiveBlock.FACING));
        if (n % 4 == 1) put(front, Blocks.STONE);
        if (n % 4 == 2) rule("bees", true);
        if (n % 6 == 5) rule("refuses", true);
        tick(60);
        put(front, Blocks.AIR);
        rule("bees", false);
        rule("refuses", false);
        tick(15);
        for (int i = 0; i < 4; i++) {
            Bee b = new Bee(EntityTypes.BEE, level);
            b.setPos(5.5, 64, 5.5);
            b.setUUID(new UUID(7, ++level.born));
            b.setYRot(level.born * 37 % 360);
            level.entities.add(b);
            if (random.nextBoolean()) b.setSavedFlowerPos(new BlockPos(random.nextInt(9), 64, 3));
            if (random.nextBoolean()) call(b, "setHasNectar", true);
            tell(b);
            TagValueOutput t = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, Vanilla.access);
            b.save(t);
            step("enter " + TickLevel.at(P) + " " + b.getId() + " " + (b.hasSavedFlowerPos() ? TickLevel.at(b.getSavedFlowerPos()).replace(' ', ',') : "-") + " " + t.buildResult(), () -> ((BeehiveBlockEntity) level.getBlockEntity(P)).addOccupant(b));
            tick(random.nextInt(4));
        }
        if (n % 2 == 0) {
            put(front, Blocks.STONE);
            boolean emergency = n % 4 == 0;
            step("empty " + TickLevel.at(P) + " " + Block.getId(level.getBlockState(P)) + " " + (emergency ? 1 : 0), () -> ((BeehiveBlockEntity) level.getBlockEntity(P)).emptyAllLivingFromHive(null, level.getBlockState(P),
                emergency ? BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY : BeehiveBlockEntity.BeeReleaseStatus.BEE_RELEASED));
        }
        tick(20);
    }

    static final String[] SPAWNS = {
        "{id:'minecraft:blaze'}", "{id:'minecraft:pig'}", "{id:'minecraft:blaze',CustomName:'x'}", "{id:'minecraft:pig',Passengers:[{id:'minecraft:blaze',Passengers:[{id:'minecraft:pig'}]},{id:'minecraft:player'}]}",
        "{id:'minecraft:armor_stand'}", "{id:'pig',Pos:[7.5d,65.0d,3.25d]}", "{id:'minecraft:player'}", "{id:'minecraft:nothing'}", "{}", "{id:'minecraft:blaze',Rotation:[31f,3f]}",
    };

    static String spawn() {
        String s = "{entity:" + SPAWNS[random.nextInt(random.nextInt(4) == 0 ? SPAWNS.length : 6)];
        if (random.nextInt(4) == 0) s += ",custom_spawn_rules:{block_light_limit:{min_inclusive:" + random.nextInt(8) + ",max_inclusive:15},sky_light_limit:[0,12]}";
        if (random.nextInt(4) == 0) s += ",equipment:{loot_table:'test:sword',slot_drop_chances:0.5f}";
        return s + "}";
    }

    static String potentials() {
        List<String> all = new ArrayList<>();
        for (int i = 1 + random.nextInt(4); i > 0; i--) all.add("{data:" + spawn() + ",weight:" + (1 + random.nextInt(5)) + "}");
        return "[" + String.join(",", all) + "]";
    }

    static void ground(int size) {
        for (int x = -size; x <= size; x++) for (int z = -size; z <= size; z++) {
            int k = random.nextInt(8);
            put(P.offset(x, -1, z), k < 5 ? Blocks.GRASS_BLOCK : Blocks.STONE);
            if (random.nextInt(12) == 0 && (x != 0 || z != 0)) put(P.offset(x, 0, z), Blocks.STONE);
        }
    }

    static void spawner(int n) {
        start("spawner " + n);
        ground(4);
        put(P, Blocks.SPAWNER);
        int min = n % 5 == 0 ? 0 : 10 + random.nextInt(20);
        load(P, "{Delay:" + (n % 6 == 5 ? -1 : random.nextInt(20)) + "s,MinSpawnDelay:" + min + "s,MaxSpawnDelay:" + (min + random.nextInt(30)) + "s,SpawnCount:" + (1 + random.nextInt(5)) + "s,MaxNearbyEntities:" + (n % 4 == 0 ? 30 : 5) + "s,SpawnRange:"
            + (1 + random.nextInt(4)) + "s" + (n % 3 == 0 ? "" : ",SpawnData:" + spawn()) + (n % 7 == 6 ? "" : ",SpawnPotentials:" + potentials()) + "}");
        OtherLevel.Fake p = player(10, 64, 10);
        for (int i = 0; i < 6; i++) {
            tick(25 + random.nextInt(20));
            switch (random.nextInt(6)) {
                case 0 -> move(p, 5.5, 64, 21.5 + random.nextInt(2) - 0.5);
                case 1 -> rule("peaceful", true);
                case 2 -> rule("spawners", random.nextBoolean());
                case 3 -> rule("refuses", random.nextBoolean());
                case 4 -> {
                    p.spectator = !p.spectator;
                    tell(p);
                }
                default -> { if (!level.entities.isEmpty()) die(level.entities.get(0)); }
            }
            if (i % 2 == 1) {
                rule("peaceful", false);
                rule("spawners", true);
                p.spectator = false;
                move(p, 9, 64, 9);
            }
        }
    }

    static String config() {
        return "{spawn_range:" + (1 + random.nextInt(4)) + ",total_mobs:" + random.nextInt(5) + ".5f,simultaneous_mobs:" + (1 + random.nextInt(2)) + "f,total_mobs_added_per_player:1f,simultaneous_mobs_added_per_player:0.5f,ticks_between_spawn:" + (3 + random.nextInt(20))
            + (random.nextInt(9) == 0 ? "" : ",spawn_potentials:" + potentials()) + ",loot_tables_to_eject:[{data:'test:key',weight:2},{data:'test:food',weight:3}],items_to_drop_when_ominous:'test:" + (random.nextInt(4) == 0 ? "none" : "food") + "'}";
    }

    static void trial(int n) {
        BlockPos at = P.offset(random.nextInt(3), 0, random.nextInt(3));
        start("trial " + n, n % 2 == 0 ? random.nextInt(100000) : random.nextInt(1000));
        ground(6);
        boolean ominous = n % 6 == 5;
        put(at, Blocks.TRIAL_SPAWNER.defaultBlockState().setValue(TrialSpawnerBlock.OMINOUS, ominous));
        load(at, "{normal_config:" + config() + ",ominous_config:" + config() + ",target_cooldown_length:" + (60 + random.nextInt(60)) + (n % 5 == 4 ? ",required_player_range:5" : "") + (n % 9 == 8 ? ",spawn_data:" + spawn() : "") + "}");
        tick(25);
        OtherLevel.Fake a = player(8.5, 64, 9.5), b = player(1.5, 64, 2.5);
        if (n % 7 == 3) {
            a.creative = true;
            tell(a);
        }
        for (int i = 0; i < 12; i++) {
            tick(20 + random.nextInt(25));
            // Somebody beats them.
            for (Entity e : List.copyOf(level.entities)) if (random.nextInt(3) == 0) die(e); else if (random.nextInt(9) == 0) move(e, 80, 64, 5);
            switch (random.nextInt(9)) {
                case 0 -> move(b, near(12), 64, near(12));
                case 1 -> omen(a, MobEffects.BAD_OMEN, random.nextInt(3));
                case 2 -> { if (random.nextBoolean()) omen(b, MobEffects.TRIAL_OMEN, 0); }
                case 3 -> {
                    rule(random.nextBoolean() ? "mobs" : "spawners", false);
                    tick(25);
                    rule("mobs", true);
                    rule("spawners", true);
                }
                case 4 -> {
                    rule("peaceful", true);
                    tick(2);
                    rule("peaceful", false);
                }
                case 5 -> {
                    a.alive = !a.alive;
                    tell(a);
                }
                case 6 -> put(at.offset(1, 1, 1), random.nextBoolean() ? Blocks.STONE : Blocks.AIR);
                case 7 -> {
                    move(a, 40, 64, 40);
                    move(b, 40, 64, 40);
                    for (Entity e : List.copyOf(level.entities)) die(e);
                    tick(50);
                    move(a, 7.5, 64, 7.5);
                    move(b, 4.5, 64, 9.5);
                }
                default -> { }
            }
        }
        for (Entity e : List.copyOf(level.entities)) die(e);
        tick(200);
    }

    static ItemStack stack(String snbt) { return GenTicks.stack(snbt); }

    static void vault(int n) {
        start("vault " + n);
        boolean ominous = n % 2 == 1;
        put(P, Blocks.VAULT.defaultBlockState().setValue(VaultBlock.OMINOUS, ominous));
        String key = n % 3 == 0 ? "{id:'minecraft:trial_key',count:2}" : "{id:'minecraft:stick',count:1}";
        String table = n % 7 == 6 ? "test:none" : n % 2 == 0 ? "test:food" : "test:key";
        load(P, "{config:{loot_table:'" + table + "'" + (n % 9 == 8 ? "" : ",key_item:" + key) + (n % 4 == 1 ? ",override_loot_table_to_display:'test:key'" : "") + "}}");
        tick(30);
        List<OtherLevel.Fake> all = new ArrayList<>();
        for (int i = 0; i < 5; i++) all.add(player(near(5), 64, near(5)));
        all.get(1).spectator = true;
        all.get(2).creative = true;
        tell(all.get(1));
        tell(all.get(2));
        tick(45);
        for (int i = 0; i < 6; i++) {
            OtherLevel.Fake p = all.get(random.nextInt(3) == 0 ? 0 : random.nextInt(5));
            String item = random.nextInt(4) == 0 ? "{id:'minecraft:apple',count:3}" : random.nextInt(6) == 0 ? "{id:'minecraft:trial_key',count:1}" : key.replace("count:2", "count:5");
            step("key " + TickLevel.at(P) + " " + p.getId() + " " + item, () -> {
                ItemStack s = stack(item);
                var v = (VaultBlockEntity) level.getBlockEntity(P);
                int had = s.getCount();
                VaultBlockEntity.Server.tryInsertKey(level, P, level.getBlockState(P), v.getConfig(), v.getServerData(), v.getSharedData(), p, s);
                if (s.getCount() != had) level.late.add("used");
            });
            tick(1 + random.nextInt(random.nextBoolean() ? 130 : 12));
            for (OtherLevel.Fake q : all) if (random.nextInt(4) == 0) move(q, near(6), 64, near(6));
        }
        for (OtherLevel.Fake q : all) move(q, 40, 64, 40);
        tick(60);
    }

    static String creaking(Creaking c) {
        AABB b = c.getBoundingBox();
        return b.minX + " " + b.minY + " " + b.minZ + " " + b.maxX + " " + b.maxY + " " + b.maxZ + " " + c.getX() + " " + c.getY() + " " + c.getZ() + " " + c.isPersistenceRequired() + " " + c.playerIsStuckInYou();
    }

    static void tellCreaking(Creaking c) { out.println("creaking " + c.getUUID().getLeastSignificantBits() + " " + creaking(c)); }

    static void heart(int n) {
        start("heart " + n);
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) put(P.offset(x, -4, z), Blocks.STONE);
        Direction.Axis axis = Direction.Axis.values()[n % 3];
        BlockState log = Blocks.PALE_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
        put(P, Blocks.CREAKING_HEART.defaultBlockState().setValue(CreakingHeartBlock.AXIS, axis).setValue(CreakingHeartBlock.STATE, CreakingHeartState.DORMANT));
        for (Direction d : axis.getDirections()) for (int i = 1; i < 3; i++) put(P.relative(d, i), log);
        for (int i = 0; i < 4; i++) put(P.offset(1, i - 2, 1), i == 1 ? Blocks.WATER.defaultBlockState() : log);
        rule("creakings", n % 4 != 3);
        OtherLevel.Fake p = player(9, 64, 9);
        tick(60);
        for (int i = 0; i < 8; i++) {
            Creaking c = null;
            for (Entity e : level.entities) if (e instanceof Creaking x) c = x;
            switch (random.nextInt(c == null ? 3 : 8)) {
                case 0 -> rule("creakings", random.nextInt(3) != 0);
                case 1 -> move(p, near(30), 64, near(30));
                case 2 -> put(P.relative(axis.getPositive()), random.nextBoolean() ? log : Blocks.STONE.defaultBlockState());
                case 3 -> {
                    move(c, near(20), 62, near(20));
                    tellCreaking(c);
                }
                case 4 -> {
                    c.getBrain().setMemory(MemoryModuleType.NEAREST_PLAYERS, List.of(p));
                    move(p, c.getX(), c.getY(), c.getZ());
                    for (int k = 0; k < 6; k++) c.playerIsStuckInYou();
                    tellCreaking(c);
                }
                case 5 -> {
                    die(c);
                    out.println("creaking " + c.getUUID().getLeastSignificantBits() + " -");
                }
                case 6 -> {
                    c.setPersistenceRequired();
                    tellCreaking(c);
                    rule("creakings", false);
                }
                default -> { }
            }
            step("hurt " + TickLevel.at(P), () -> ((CreakingHeartBlockEntity) level.getBlockEntity(P)).creakingHurt());
            tick(30 + random.nextInt(40));
        }
        step("part " + TickLevel.at(P), () -> ((CreakingHeartBlockEntity) level.getBlockEntity(P)).removeProtector(null));
        tick(3);
    }

    static final String[] EVENTS = {"step", "hit_ground", "swim", "block_place", "block_destroy", "entity_place", "explode", "projectile_land", "container_open", "block_change", "sculk_sensor_tendrils_clicking", "resonate_3", "teleport", "entity_die", "flap"};

    static void hear(BlockPos p, String name, Vec3 from, Entity by, BlockState about) {
        Holder<GameEvent> e = BuiltInRegistries.GAME_EVENT.get(Identifier.withDefaultNamespace(name)).orElseThrow();
        step("hear " + TickLevel.at(p) + " " + name + " " + from.x + " " + from.y + " " + from.z + " " + (by == null ? "-" : "" + by.getId()) + " " + (about == null ? "-" : "" + Block.getId(about)), () -> {
            var listener = ((net.minecraft.world.level.gameevent.GameEventListener.Provider<?>) level.getBlockEntity(p)).getListener();
            if (listener.handleGameEvent(level, e, GameEvent.Context.of(by, about), from)) level.late.add("heard");
        });
    }

    static void noise(BlockPos p, int spread, List<Entity> who) {
        for (int i = random.nextInt(4); i > 0; i--) {
            Vec3 from = random.nextInt(6) == 0 ? Vec3.atCenterOf(p) : new Vec3(near(spread), 64 + random.nextInt(5) + random.nextDouble(), near(spread));
            Entity by = random.nextInt(3) == 0 ? null : who.get(random.nextInt(who.size()));
            BlockState about = random.nextInt(3) == 0 ? (random.nextBoolean() ? Blocks.WOOL.pick(DyeColor.WHITE) : Blocks.STONE).defaultBlockState() : null;
            hear(p, EVENTS[random.nextInt(EVENTS.length)], from, by, about);
        }
    }

    static List<Entity> crowd() {
        OtherLevel.Fake a = player(8.5, 64, 9.5), b = player(1.5, 64, 2.5), c = player(3, 64, 3);
        b.careful = true;
        c.damped = random.nextBoolean();
        if (!c.damped) c.spectator = true;
        tell(b);
        tell(c);
        Arrow arrow = mob(new Arrow(EntityTypes.ARROW, level), 6, 66, 6);
        arrow.setOwner(a);
        tell(arrow);
        Entity v = mob(new OtherLevel.Peasant(level), 6, 64, 3);
        return List.of(a, b, c, arrow, v);
    }

    static void sensor(int n) {
        start("sensor " + n);
        boolean calibrated = n % 3 == 2;
        BlockState s = calibrated ? Blocks.CALIBRATED_SCULK_SENSOR.defaultBlockState().setValue(CalibratedSculkSensorBlock.FACING, Direction.from2DDataValue(n)) : Blocks.SCULK_SENSOR.defaultBlockState();
        if (n % 5 == 0) s = s.setValue(SculkSensorBlock.WATERLOGGED, true);
        put(P, s);
        if (calibrated) put(P.relative(s.getValue(CalibratedSculkSensorBlock.FACING).getOpposite()), Blocks.TARGET.defaultBlockState().setValue(BlockStateProperties.POWER, random.nextInt(4) == 0 ? 0 : 1 + random.nextInt(15)));
        for (int i = 0; i < 12; i++) put(new BlockPos((int) near(4), 64 + random.nextInt(3), (int) near(4)).offset(random.nextInt(2), 0, 0).equals(P) ? P.above(9) : anyNear(4), Blocks.WOOL.pick(DyeColor.WHITE));
        List<Entity> who = crowd();
        for (int i = 0; i < 60; i++) {
            noise(P, calibrated ? 15 : 8, who);
            tick(1 + random.nextInt(4));
            // The block wakes again by itself.
            if (random.nextInt(4) == 0) put(P, level.getBlockState(P).setValue(SculkSensorBlock.PHASE, SculkSensorPhase.INACTIVE).setValue(SculkSensorBlock.POWER, 0));
            if (i == 30) load(P, level.getBlockEntity(P).saveCustomOnly(Vanilla.access).toString());
        }
    }

    static BlockPos anyNear(int spread) {
        while (true) {
            BlockPos q = BlockPos.containing(near(spread), 64 + random.nextInt(4), near(spread));
            if (!q.equals(P) && level.getBlockState(q).isAir()) return q;
        }
    }

    static void shrieker(int n) {
        start("shrieker " + n);
        put(P, Blocks.SCULK_SHRIEKER.defaultBlockState().setValue(SculkShriekerBlock.CAN_SUMMON, n % 3 != 2));
        List<Entity> who = crowd();
        OtherLevel.Fake a = (OtherLevel.Fake) who.get(0);
        if (n % 4 == 3) rule("wardens", false);
        for (int i = 0; i < 16; i++) {
            int warned = random.nextInt(5), rest = random.nextInt(5) == 0 ? 100 : 0;
            for (Entity e : who) if (e instanceof OtherLevel.Fake p) p.tracker = new net.minecraft.world.entity.monster.warden.WardenSpawnTracker(0, warned, rest);
            out.println("warned " + warned + " " + rest);
            if (i % 5 == 4) step("step " + TickLevel.at(P) + " " + a.getId(), () -> ((SculkShriekerBlockEntity) level.getBlockEntity(P)).tryShriek(level, a));
            else noise(P, 7, who);
            tick(12);
            if (level.getBlockState(P).getValue(SculkShriekerBlock.SHRIEKING)) {
                put(P, level.getBlockState(P).setValue(SculkShriekerBlock.SHRIEKING, false));
                step("answer " + TickLevel.at(P), () -> ((SculkShriekerBlockEntity) level.getBlockEntity(P)).tryRespond(level));
            }
        }
    }

    static void catalyst(int n) {
        start("catalyst " + n);
        Block[] pool = {Blocks.STONE, Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.OAK_PLANKS, Blocks.AIR, Blocks.SCULK, Blocks.WATER, Blocks.MOSS_BLOCK, Blocks.OAK_SLAB, Blocks.SHORT_GRASS};
        int size = 4 + n % 5;
        for (int x = -size; x <= size; x++) for (int z = -size; z <= size; z++) for (int y = -2; y <= (random.nextInt(4) == 0 ? 0 : -1); y++)
            if (x != 0 || z != 0 || y != 0) put(P.offset(x, y, z), pool[random.nextInt(n % 2 == 0 ? 4 : pool.length)]);
        put(P, Blocks.SCULK_CATALYST);
        for (int i = 0; i < 6; i++) put(anyNear(size), Blocks.SCULK_VEIN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(anyDirection()), true));
        if (n % 6 == 5) load(P, "{cursors:[{pos:[I;5,63,6],charge:900,decay_delay:1,update_delay:3,facings:['up','north']},{pos:[I;5,63,6],charge:300},{pos:[I;6,63,6],charge:20,facings:[]}]}");
        for (int i = 0; i < 5; i++) {
            Vec3 at = new Vec3(near(size - 1), 63.6 + random.nextInt(2), near(size - 1));
            int charge = i == 3 ? 0 : random.nextInt(n % 3 == 0 ? 2500 : 60);
            OtherLevel.Corpse body = new OtherLevel.Corpse(level);
            body.charge = charge;
            step("die " + TickLevel.at(P) + " " + at.x + " " + at.y + " " + at.z + " " + charge, () -> ((SculkCatalystBlockEntity) level.getBlockEntity(P)).getListener().handleGameEvent(level, GameEvent.ENTITY_DIE, GameEvent.Context.of(body), at));
            tick(8 + random.nextInt(40));
        }
        tick(60);
    }

    // ---------- what the game knows ----------

    static final Map<String, LootTable> TABLES = new HashMap<>();

    /** A loot table: each pool is weights and stacks in turn. */
    static void table(String name, Object[]... pools) {
        LootTable.Builder t = LootTable.lootTable().setRandomSequence(Identifier.parse("test:any"));
        for (Object[] pool : pools) {
            LootPool.Builder b = LootPool.lootPool().setRolls(Holder.direct(new ConstantValue(1)));
            StringBuilder line = new StringBuilder("pool " + name);
            for (int i = 0; i < pool.length; i += 3) {
                Item item = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace((String) pool[i + 1]));
                b.add(LootItem.lootTableItem(item).setWeight((Integer) pool[i]).apply(SetItemCountFunction.setCount(Holder.direct(new ConstantValue((Integer) pool[i + 2])))));
                line.append(i == 0 ? " " : "|").append(pool[i]).append('|').append(TickLevel.snbt(new ItemStack(item, (Integer) pool[i + 2])));
            }
            t.withPool(b);
            out.println(line);
        }
        TABLES.put(name, t.build());
    }

    static void facts() {
        table("test:food", new Object[] {3, "apple", 2, 2, "bread", 5, 1, "cake", 1}, new Object[] {1, "stone", 7}, new Object[] {5, "stick", 3, 4, "egg", 6});
        table("test:key", new Object[] {1, "trial_key", 1}, new Object[] {2, "diamond", 1, 2, "emerald", 2});
        table("test:sword", new Object[] {1, "iron_sword", 1});
        TickLevel.tables = name -> {
            level.log("q " + name);
            return TABLES.getOrDefault(name, LootTable.EMPTY);
        };
        for (EntityType<?> t : List.of(EntityTypes.BLAZE, EntityTypes.PIG, EntityTypes.ARMOR_STAND, EntityTypes.BEE, EntityTypes.PLAYER)) {
            boolean mob = t != EntityTypes.ARMOR_STAND && t != EntityTypes.PLAYER;
            out.println("type " + BuiltInRegistries.ENTITY_TYPE.getKey(t) + " " + t.getWidth() + " " + t.getHeight() + " " + (mob ? "m" : "-") + (t.builtInRegistryHolder().is(EntityTypeTags.BEEHIVE_INHABITORS) ? "h" : "") + (t.isAllowedInPeaceful() ? "q" : "")
                + (t.getCategory().isFriendly() ? "f" : "") + (t == EntityTypes.PLAYER ? "" : "c"));
        }
        for (Block b : BuiltInRegistries.BLOCK) {
            boolean full = true, open = true;
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                if (b.hasDynamicShape() || b == Blocks.MOVING_PISTON) full = false;
                else if (s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) SOLID.add(s); else full = false;
                if (b.hasDynamicShape() || b == Blocks.MOVING_PISTON || !s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) open = false;
            }
            if (!full) b.getStateDefinition().getPossibleStates().forEach(SOLID::remove);
            if (full) out.println("full " + BuiltInRegistries.BLOCK.getId(b));
            if (open) out.println("open " + BuiltInRegistries.BLOCK.getId(b));
        }
    }

    public static void main(String[] a) throws Exception {
        Vanilla.load();
        random = new Random(20261224);
        out = new PrintWriter(new BufferedWriter(new FileWriter(Path.of(a[0], "others.txt").toFile())));
        String only = a.length > 1 ? a[1] : "";
        level = OtherLevel.start(1, 0);
        facts();
        Object[][] kinds = {
            {"bell", 6, (IntConsumer) GenOthers::bell}, {"shulker", 6, (IntConsumer) GenOthers::shulker}, {"sign", 2, (IntConsumer) GenOthers::sign}, {"gateway", 3, (IntConsumer) GenOthers::gateway},
            {"sulfur", 20, (IntConsumer) GenOthers::sulfur}, {"beacon", 12, (IntConsumer) GenOthers::beacon}, {"conduit", 9, (IntConsumer) GenOthers::conduit}, {"hive", 24, (IntConsumer) GenOthers::hive},
            {"spawner", 36, (IntConsumer) GenOthers::spawner}, {"trial", 36, (IntConsumer) GenOthers::trial}, {"vault", 18, (IntConsumer) GenOthers::vault}, {"heart", 16, (IntConsumer) GenOthers::heart},
            {"sensor", 15, (IntConsumer) GenOthers::sensor}, {"shrieker", 12, (IntConsumer) GenOthers::shrieker}, {"catalyst", 24, (IntConsumer) GenOthers::catalyst},
        };
        for (Object[] k : kinds) if (only.isEmpty() || only.equals(k[0])) for (int i = 0; i < (Integer) k[1]; i++) ((IntConsumer) k[2]).accept(i);
        out.close();
    }
}
