// Writes edits.txt: what vanilla's structure, jigsaw, test, test instance and command blocks, spawners, signs and hopper minecarts do when operators
// and players use them, through vanilla's own packet handlers. The format is described in edit_tests.blood.
import com.google.gson.*;
import com.mojang.serialization.*;
import io.netty.buffer.Unpooled;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.server.network.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.vehicle.minecart.*;
import net.minecraft.world.item.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Spawner;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;

public class GenEdits {
    static { Vanilla.load(); }

    static PrintWriter out;
    static Random random;
    static boolean saving, fromClock;
    static final BlockPos P = new BlockPos(5, 64, 5);
    static OtherLevel.Fake who;
    static ServerGamePacketListenerImpl hands;

    static EditLevel level() { return EditLevel.now(); }
    static BlockEntity at(BlockPos p) { return level().getBlockEntity(p); }
    static String at3(BlockPos p) { return TickLevel.at(p); }
    static void step(String line, Runnable what) { GenOthers.step(line, what); }
    static String text(Component c) { return ComponentSerialization.CODEC.encodeStart(Vanilla.access.createSerializationContext(NbtOps.INSTANCE), c).getOrThrow().toString(); }
    static <T> T one(List<T> all) { return all.get(random.nextInt(all.size())); }
    static int up(int n) { return random.nextInt(n); }

    static final class Wire extends Connection {
        private Wire() { super(null); }
        @Override public void send(Packet<?> p) {
            if (p instanceof ClientboundTestInstanceBlockStatus s)
                level().log("A " + who.getId() + " " + s.size().map(v -> v.getX() + "," + v.getY() + "," + v.getZ()).orElse("-") + " " + text(s.status()));
        }
    }

    static void start(String name) {
        GenOthers.start(name);
        GenTicks.level = level();
        who = GenOthers.player(6, 64, 7);
        hands = TickLevel.make(ServerGamePacketListenerImpl.class);
        hands.player = who;
        TickLevel.put(ServerCommonPacketListenerImpl.class, hands, "connection", TickLevel.make(Wire.class));
    }

    static void put(BlockPos p, BlockState s) { GenOthers.put(p, s); }
    static void put(BlockPos p, Block b) { GenOthers.put(p, b.defaultBlockState()); }
    static void load(BlockPos p, String snbt) { GenOthers.load(p, snbt); }

    /** As the server reads it from the wire, which bounds its numbers. */
    static <T> T sent(net.minecraft.network.codec.StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T packet) {
        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), Vanilla.access);
        codec.encode(b, packet);
        return codec.decode(b);
    }

    static String quote(String s) { return StringTag.valueOf(s).toString(); }

    static void template(String name, int x, int y, int z, String by) {
        level().template(name, new Vec3i(x, y, z), by);
        out.println("template " + name + " " + x + " " + y + " " + z + " [" + by + "]");
    }

    static void disk(boolean works) {
        level().disk = works;
        out.println("disk " + (works ? 1 : 0));
    }

    static void power(BlockPos p, boolean on) {
        step("machine " + at3(p) + " " + (on ? 1 : 0), () -> {
            level().power = on;
            saving = true;
            fromClock = at(p) instanceof StructureBlockEntity s && s.getSeed() == 0;
            level().getBlockState(p).handleNeighborChanged(level(), p, Blocks.STONE, null, false);
            saving = false;
        });
    }

    // ---------- structure blocks ----------

    static final List<String> NAMES = List.of("test:a", "test:b", "a", "test:sub/c", "", "Bad Name", "test:none", ":x", "test:a", "test:a");

    static void edit(BlockPos p) {
        String name = one(NAMES), data = one(List.of("", "chest", "\u00e4 b"));
        int mode = up(4), task = up(4), mirror = up(3), turn = up(4);
        if (task > 0 && up(4) != 0) mode = task == 1 ? 0 : task == 2 ? 1 : 0;
        int wide = up(4) == 0 ? 256 : 12;
        int[] n = new int[6];
        for (int i = 0; i < 6; i++) n[i] = wide == 256 ? up(256) - 128 : i < 3 ? up(12) - 6 : up(8);
        if (task == 2 && up(2) == 0) { n[3] = 3; n[4] = 4; n[5] = 5; }
        boolean ignore = up(2) == 0, strict = up(2) == 0, air = up(2) == 0, box = up(2) == 0;
        float part = one(List.of(1F, 0.5F, 0F, 2F, -1F, 0.25F));
        long seed = up(3) == 0 ? 0 : random.nextLong();
        var packet = new ServerboundSetStructureBlockPacket(p, StructureBlockEntity.UpdateType.values()[task], StructureMode.values()[mode], name, new BlockPos(n[0], n[1], n[2]), new Vec3i(n[3], n[4], n[5]),
            Mirror.values()[mirror], Rotation.values()[turn], data, ignore, strict, air, box, part, seed);
        step("structure " + at3(p) + " " + who.getId() + " " + task + " " + mode + " " + mirror + " " + turn + " " + n[0] + " " + n[1] + " " + n[2] + " " + n[3] + " " + n[4] + " " + n[5] + " "
            + (ignore ? 1 : 0) + " " + (strict ? 1 : 0) + " " + (air ? 1 : 0) + " " + (box ? 1 : 0) + " " + part + " " + seed + " [" + quote(name) + "," + quote(data) + "]", () -> {
                saving = true;
                fromClock = seed == 0;
                hands.handleSetStructureBlock(sent(ServerboundSetStructureBlockPacket.STREAM_CODEC, packet));
                saving = false;
            });
    }

    static void structures(int n) {
        start("structure " + n);
        put(P, Blocks.STRUCTURE_BLOCK);
        for (String name : List.of("test:a", "test:b", "minecraft:a")) if (up(4) != 0) template(name, 3, 4, 5, one(List.of("", "somebody")));
        int corners = up(5);
        for (int i = 0; i < corners; i++) {
            int far = up(3) == 0 ? 80 + up(3) : 1 + up(7);
            BlockPos c = P.offset(one(List.of(-1, 1)) * far, up(9) - 3, one(List.of(-1, 1)) * (1 + up(7)));
            if (level().getBlockEntity(c) != null) continue;
            put(c, Blocks.STRUCTURE_BLOCK);
            load(c, "{mode:'" + (up(6) == 0 ? "SAVE" : "CORNER") + "',name:'" + one(List.of("test:a", "test:a", "test:a", "minecraft:a")) + "'}");
        }
        for (int i = 0; i < 12; i++) {
            BlockPos q = P.offset(up(12) - 6, up(8) - 2, up(12) - 6);
            if (level().getBlockEntity(q) == null) put(q, one(List.of(Blocks.STONE, Blocks.CHEST, Blocks.OAK_STAIRS, Blocks.STRUCTURE_VOID, Blocks.SNOW)));
        }
        for (int i = 0; i < 30; i++) {
            if (up(8) == 0) disk(up(3) != 0);
            if (up(12) == 0) step("created " + at3(P) + " x", () -> level().getBlockState(P).getBlock().setPlacedBy(level(), P, level().getBlockState(P), who, ItemStack.EMPTY));
            if (up(3) == 0) power(P, up(2) == 0); else edit(P);
        }
    }

    // ---------- jigsaw and test blocks ----------

    static void jigsaws(int n) {
        start("jigsaw " + n);
        put(P, GenHands.any(Blocks.JIGSAW));
        for (int i = 0; i < 20; i++) {
            String name = one(List.of("a", "test:b", "minecraft:empty")), target = one(List.of("c", "test:d/e")), pool = one(List.of("p", "minecraft:village/plains/houses")), last = one(List.of("minecraft:air", "oak_stairs[facing=east]", "?"));
            String joint = one(List.of("rollable", "aligned", "odd"));
            int selection = random.nextInt(), placement = up(9) - 4;
            step("jigsaw " + at3(P) + " " + selection + " " + placement + " " + joint + " [" + quote(name) + "," + quote(target) + "," + quote(pool) + "," + quote(last) + "]", () -> {
                var b = new FriendlyByteBuf(Unpooled.buffer());
                b.writeBlockPos(P);
                for (String s : List.of(name, target, pool)) b.writeIdentifier(Identifier.parse(s));
                b.writeUtf(last);
                b.writeUtf(joint);
                b.writeVarInt(selection);
                b.writeVarInt(placement);
                hands.handleSetJigsawBlock(ServerboundSetJigsawBlockPacket.STREAM_CODEC.decode(b));
            });
            if (up(5) == 0) load(P, "{}");
        }
    }

    static void tests(int n) {
        start("testblock " + n);
        put(P, GenHands.any(Blocks.TEST_BLOCK));
        for (int i = 0; i < 40; i++) switch (up(6)) {
            case 0, 1 -> {
                int mode = up(4);
                String message = one(List.of("", " ", "failed", "\u00e4"));
                step("testblock " + at3(P) + " " + mode + " [" + quote(message) + "]", () -> hands.handleSetTestBlock(sent(ServerboundSetTestBlockPacket.STREAM_CODEC, new ServerboundSetTestBlockPacket(P, TestBlockMode.values()[mode], message))));
            }
            case 2, 3 -> power(P, up(2) == 0);
            case 4 -> step("retest " + at3(P), () -> level().getBlockState(P).tick(level(), P, level().getRandom()));
            default -> step("trigger " + at3(P), () -> ((TestBlockEntity) at(P)).trigger());
        }
    }

    // ---------- test instance blocks ----------

    static final Map<String, String> TESTS = new LinkedHashMap<>();

    static RegistryAccess registry() {
        TESTS.put("minecraft:always_pass", "{type:'minecraft:function',environment:'minecraft:default',function:'minecraft:always_pass',max_ticks:1,required:0b,setup_ticks:1,structure:'minecraft:empty'}");
        TESTS.put("test:one", "{type:'minecraft:block_based',environment:'minecraft:default',max_ticks:20,structure:'test:a'}");
        TESTS.put("test:turned", "{type:'minecraft:block_based',environment:'minecraft:default',dimension:'minecraft:the_nether',max_ticks:20,structure:'test:b',rotation:'clockwise_90',padding:2}");
        TESTS.put("test:sky", "{type:'minecraft:block_based',environment:'minecraft:default',max_ticks:20,structure:'test:a',rotation:'180',sky_access:1b,padding:1}");
        TESTS.put("test:lost", "{type:'minecraft:block_based',environment:'minecraft:default',max_ticks:20,structure:'test:none',rotation:'counterclockwise_90'}");
        var made = new MappedRegistry<GameTestInstance>(Registries.TEST_INSTANCE, Lifecycle.stable());
        for (var e : TESTS.entrySet()) {
            out.println("testinfo " + e.getKey() + " " + e.getValue());
            var t = GameTestInstance.DIRECT_CODEC.parse(Vanilla.access.createSerializationContext(NbtOps.INSTANCE), tag(e.getValue())).getOrThrow();
            Registry.register(made, ResourceKey.create(Registries.TEST_INSTANCE, Identifier.parse(e.getKey())), t);
        }
        Map<ResourceKey<? extends Registry<?>>, Registry<?>> all = new HashMap<>();
        Vanilla.access.registries().forEach(r -> all.put(r.key(), r.value()));
        all.put(Registries.TEST_INSTANCE, made.freeze());
        return new RegistryAccess.ImmutableRegistryAccess(all).freeze();
    }

    static CompoundTag tag(String snbt) {
        try {
            return TagParser.parseCompoundFully(snbt);
        } catch (Exception e) {
            throw new RuntimeException(snbt, e);
        }
    }

    static void instances(int n) {
        start("instance " + n);
        put(P, Blocks.TEST_INSTANCE_BLOCK);
        for (String name : List.of("test:a", "test:b", "minecraft:empty")) if (up(5) != 0) template(name, 1 + up(4), 1 + up(4), 1 + up(4), "");
        for (int i = 0; i < 25; i++) {
            if (up(3) == 0) for (int k = 0; k < 4; k++) {
                BlockPos q = P.offset(up(10) - 2, up(9), up(10) - 1);
                if (!q.equals(P)) put(q, one(List.of(Blocks.STONE, Blocks.CHEST, Blocks.BARRIER, Blocks.SNOW, Blocks.TEST_INSTANCE_BLOCK)));
            }
            // One whose structure has no size clears itself away.
            if (at(P) == null) put(P, Blocks.TEST_INSTANCE_BLOCK);
            switch (up(8)) {
                case 0 -> {
                    BlockPos m = P.offset(up(5), up(5), up(5));
                    step("mark " + at3(P) + " " + at3(m) + " 'wrong'", () -> ((TestInstanceBlockEntity) at(P)).markError(m, Component.literal("wrong")));
                }
                case 1 -> step("wall " + at3(P), () -> ((TestInstanceBlockEntity) at(P)).encaseStructure());
                case 2 -> {
                    int status = up(3);
                    step("outcome " + at3(P) + " " + status, () -> {
                        var t = (TestInstanceBlockEntity) at(P);
                        if (status == 0) t.setErrorMessage(Component.literal("bad")); else if (status == 1) t.setRunning(); else t.setSuccess();
                    });
                }
                default -> {
                    int task = up(6);
                    String data = "{" + (up(6) == 0 ? "" : "test:'" + one(List.of("test:one", "test:turned", "test:sky", "test:lost", "test:unknown", "minecraft:always_pass")) + "',") + "size:[I;" + up(6) + "," + up(5) + "," + up(6) + "],rotation:'"
                        + Rotation.values()[up(4)].getSerializedName() + "',ignore_entities:" + up(2) + "b,status:'" + one(List.of("cleared", "running", "finished")) + "'" + (up(4) == 0 ? ",error_message:'why'" : "") + "}";
                    var d = TestInstanceBlockEntity.Data.CODEC.parse(Vanilla.access.createSerializationContext(NbtOps.INSTANCE), tag(data)).getOrThrow();
                    step("instance " + at3(P) + " " + who.getId() + " " + task + " " + data, () -> {
                        saving = task == 4 || task == 5;
                        hands.handleTestInstanceBlockAction(sent(ServerboundTestInstanceBlockActionPacket.STREAM_CODEC,
                            new ServerboundTestInstanceBlockActionPacket(P, ServerboundTestInstanceBlockActionPacket.Action.values()[task], d)));
                        saving = false;
                    });
                }
            }
        }
    }

    // ---------- signs ----------

    static final List<String> LINES = List.of("''", "'plain'", "{text:'c',click_event:{action:'run_command',command:'/say hi'}}", "{text:'c',click_event:{action:'run_command',command:'kill @s'}}",
        "{text:'',extra:[{text:'x',click_event:{action:'run_command',command:'say inside'}}]}", "[{text:'l',click_event:{action:'run_command',command:'say list'}},'b']", "{text:'d',click_event:{action:'show_dialog',dialog:'minecraft:quick_actions'}}",
        "{text:'d',click_event:{action:'show_dialog',dialog:{type:'minecraft:notice',title:'x'}}}", "{text:'u',click_event:{action:'custom',id:'a:b',payload:{x:1}}}", "{text:'s',click_event:{action:'suggest_command',command:'say no'}}",
        "{text:'p',click_event:{action:'copy_to_clipboard',value:'x'}}");

    static String side() {
        String s = "{messages:[" + one(LINES) + "," + one(LINES) + "," + one(LINES) + "," + one(LINES) + "]";
        return s + (up(2) == 0 ? ",filtered_messages:[" + one(LINES) + "," + one(LINES) + "," + one(LINES) + "," + one(LINES) + "]}" : "}");
    }

    static void signs(int n) {
        start("click " + n);
        put(P, n % 2 == 0 ? Blocks.OAK_SIGN : Blocks.OAK_HANGING_SIGN);
        for (int i = 0; i < 25; i++) {
            if (i == 0 || up(2) == 0) load(P, "{front_text:" + side() + ",back_text:" + side() + ",allow_op_features:" + (up(3) == 0 ? 0 : 1) + "b}");
            boolean back = up(2) == 0;
            who.filters = up(3) == 0;
            step("click " + at3(P) + " " + who.getId() + " " + (back ? 1 : 0) + " " + (who.filters ? 1 : 0), () -> {
                if (((SignBlockEntity) at(P)).executeClickCommandsIfPresent(level(), who, P, back ? SignTextSlot.BACK : SignTextSlot.FRONT)) level().late.add("clicked");
            });
        }
    }

    // ---------- command blocks ----------

    static void commands(int n) {
        start("commands " + n);
        List<Block> kinds = List.of(Blocks.COMMAND_BLOCK, Blocks.REPEATING_COMMAND_BLOCK, Blocks.CHAIN_COMMAND_BLOCK);
        BlockState first = GenHands.any(one(kinds));
        put(P, first);
        BlockPos behind = P.relative(first.getValue(CommandBlock.FACING).getOpposite());
        for (int i = 0; i < 30; i++) {
            if (up(4) == 0) {
                if (up(4) == 0) put(behind, Blocks.STONE); else {
                    if (!(at(behind) instanceof CommandBlockEntity)) put(behind, one(kinds));
                    load(behind, "{Command:'x',SuccessCount:" + up(3) + "}");
                }
            }
            if (up(3) == 0) load(P, "{Command:'say old',SuccessCount:" + up(4) + ",TrackOutput:" + up(2) + "b,LastOutput:'before',powered:" + up(2) + "b,auto:" + up(2) + "b,conditionMet:" + up(2) + "b}");
            BlockPos q = up(12) == 0 ? P.above(5) : P;
            String command = one(List.of("", "say hi", "/say hi", "\u00e4 b", "Searge"));
            int mode = up(3);
            boolean track = up(2) == 0, conditional = up(2) == 0, auto = up(2) == 0;
            step("command " + at3(q) + " " + who.getId() + " " + mode + " " + (track ? 1 : 0) + " " + (conditional ? 1 : 0) + " " + (auto ? 1 : 0) + " [" + quote(command) + "]", () ->
                hands.handleSetCommandBlock(sent(ServerboundSetCommandBlockPacket.STREAM_CODEC,
                    new ServerboundSetCommandBlockPacket(q, command, CommandBlockEntity.Mode.values()[mode], track, conditional, auto))));
        }
    }

    // ---------- spawn eggs on spawners ----------

    // Kinds the test's world knows, since what they were made of also spawns here.
    static final List<String> MOBS = List.of("{entity:{id:'pig'}}", "{entity:{id:'minecraft:blaze',IsBaby:1b,a:{b:1,c:2}}}", "{entity:{}}", "{entity:{id:'pig',Pos:[7.5d,65.0d,3.25d]},custom_spawn_rules:{block_light_limit:3}}", "{entity:{id:'armor_stand'},equipment:{loot_table:'test:sword',slot_drop_chances:0.5f}}");
    static final List<String> EGG_DATA = List.of("{id:'minecraft:pig'}", "{id:'minecraft:armor_stand',Small:1b}", "{id:'minecraft:blaze',a:{b:5,d:{e:1}},IsBaby:0b}", "{id:'minecraft:pig',a:3,CustomName:'x'}");

    static String mobs() {
        StringBuilder s = new StringBuilder("[");
        for (int i = up(4); i > 0; i--) s.append(s.length() > 1 ? "," : "").append("{data:").append(one(MOBS)).append(",weight:").append(1 + up(3)).append("}");
        return s + "]";
    }

    static void eggs(int n) {
        start("egg " + n);
        boolean trial = n % 2 == 1, ready = false;
        for (int i = 0; i < 20; i++) {
            if (i == 0 || up(3) == 0) {
                // An ominous one rolls its items soon: only from tables the test's world knows.
                boolean known = up(2) == 0;
                if (i == 0 || trial || up(3) == 0) {
                    put(P, Blocks.AIR);
                    put(P, !trial ? Blocks.SPAWNER.defaultBlockState() : GenHands.any(Blocks.TRIAL_SPAWNER).setValue(TrialSpawnerBlock.OMINOUS, known && up(2) == 0));
                }
                String s = "Delay:0,RequiredPlayerRange:16" + (up(2) == 0 ? ",SpawnData:" + one(MOBS) : "") + (up(3) != 0 ? ",SpawnPotentials:" + mobs() : "");
                if (trial) s = "registered_players:[[I;1,2,3,4]],current_mobs:[[I;5,6,7,8]],cooldown_ends_at:" + up(3) * 100 + "L,next_mob_spawns_at:" + up(3) * 100 + "L,total_mobs_spawned:" + up(3) + (up(2) == 0 ? ",spawn_data:" + one(MOBS) : "")
                    + (known ? ",normal_config:" + GenOthers.config() + ",ominous_config:" + GenOthers.config() : up(2) == 0 ? ",normal_config:'minecraft:trial_chamber/small_melee/slime/normal',ominous_config:'minecraft:trial_chamber/small_melee/slime/ominous'" : "");
                if (known || up(4) != 0) load(P, "{" + s + "}");
                ready = known || !trial;
            }
            // Before an egg one of vanilla's own configurations would send mobs the test's world does not know.
            if (ready && up(3) == 0) GenOthers.tick(1 + up(3));
            if (!(at(P) instanceof Spawner)) continue;
            var data = net.minecraft.world.item.component.TypedEntityData.codec(EntityType.CODEC).parse(NbtOps.INSTANCE, tag(one(EGG_DATA))).getOrThrow();
            boolean operator = up(2) == 0;
            ready = true;
            step("egg " + at3(P) + " " + BuiltInRegistries.ENTITY_TYPE.getKey(data.type()) + " " + (operator ? data.copyTagWithoutId() : "-"), () -> {
                var s = (Spawner) at(P);
                if (operator) s.setEntityData(data, level().getRandom()); else s.setEntityId(data.type(), level().getRandom());
                level().sendBlockUpdated(P, level().getBlockState(P), level().getBlockState(P), 3);
            });
        }
    }

    static CompoundTag saved(MinecartSpawner cart) {
        var o = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, Vanilla.access);
        cart.getSpawner().save(o);
        return o.buildResult();
    }

    static void looseSpawners(int n) {
        start("loose " + n);
        GenOthers.level = level();
        GenOthers.ground(4);
        var cart = new MinecartSpawner(EntityTypes.SPAWNER_MINECART, level());
        cart.setPos(P.getX() + 0.5, P.getY() + 0.1, P.getZ() + 0.5);
        int min = n % 5 == 0 ? 0 : 1 + up(4);
        CompoundTag first = tag("{Delay:" + (n % 4 == 3 ? -1 : up(5)) + "s,MinSpawnDelay:" + min + "s,MaxSpawnDelay:" + (min + up(4)) + "s,SpawnCount:" + (1 + up(4)) + "s,MaxNearbyEntities:" + (n % 4 == 0 ? 30 : 5) + "s,SpawnRange:" + (1 + up(4)) + "s"
            + (n % 3 == 0 ? "" : ",SpawnData:" + GenOthers.spawn()) + (n % 7 == 6 ? "" : ",SpawnPotentials:" + GenOthers.potentials()) + "}");
        cart.getSpawner().load(level(), P, TagValueInput.create(ProblemReporter.DISCARDING, Vanilla.access, first));
        for (int i = 0; i < 40; i++) {
            if (i % 10 == 9) GenOthers.rule(one(List.of("peaceful", "spawners", "refuses")), up(2) == 0);
            if (i % 20 == 15) { GenOthers.rule("spawners", true); GenOthers.rule("refuses", false); }
            if (i == 25) GenOthers.move(who, 5.5, 64, 30);
            if (i == 28) GenOthers.move(who, 7, 64, 7);
            step("loose " + at3(P) + " " + saved(cart), () -> {
                level().waits = 0;
                cart.getSpawner().serverTick(level(), cart.blockPosition());
                level().late.add("loose " + level().waits + " " + saved(cart));
            });
        }
    }

    // ---------- hopper minecarts ----------

    static void carts(int n) {
        start("cart " + n);
        BlockPos top = P.above();
        Block above = List.of(Blocks.CHEST, Blocks.FURNACE, Blocks.BREWING_STAND, Blocks.COMPOSTER, Blocks.JUKEBOX, Blocks.CHISELED_BOOKSHELF, Blocks.BARREL, Blocks.HOPPER, Blocks.SHULKER_BOX, Blocks.OAK_SHELF, Blocks.CRAFTER, Blocks.STONE, Blocks.AIR, Blocks.AIR).get(n % 14);
        if (above == Blocks.COMPOSTER) put(top, above.defaultBlockState().setValue(ComposterBlock.LEVEL, 8));
        else if (above == Blocks.CHEST && n % 28 == 0) {
            BlockState s = above.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT);
            put(top, s);
            put(top.relative(ChestBlock.getConnectedDirection(s)), s.setValue(ChestBlock.TYPE, ChestType.LEFT));
        } else if (above != Blocks.AIR) put(top, above);
        if (above == Blocks.STONE || above == Blocks.AIR) for (int i = 0; i < 3; i++) if (up(3) != 0) GenTicks.cart(top.offset(up(2), 0, up(2)));
        var cart = new MinecartHopper(EntityTypes.HOPPER_MINECART, level());
        List<ItemStack> held = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            if (i % 8 == 0) {
                if (at(top) != null) GenHands.fill(top);
                if (above == Blocks.COMPOSTER) put(top, above.defaultBlockState().setValue(ComposterBlock.LEVEL, up(9)));
                boolean full = up(3) == 0;
                for (int k = 0; k < 5; k++) cart.setItem(k, full || up(3) == 0 ? GenTicks.anyItem() : ItemStack.EMPTY);
            }
            cart.setPos(P.getX() + 0.05 + up(10) / 10.0, P.getY() + up(4) / 16.0, P.getZ() + 0.05 + up(10) / 10.0);
            step("suck " + cart.getLevelX() + " " + (cart.getLevelY() + 1.0) + " " + cart.getLevelZ() + " " + GenTicks.list(cart), () -> {
                boolean did = HopperBlockEntity.suckInItems(level(), cart);
                level().late.add("cart " + did + " " + GenTicks.list(cart));
                // Taking an item out and putting it back is noted, although nothing is different then.
                if (!did) level().changed.removeIf(p -> at(p) != null && at(p).saveCustomOnly(Vanilla.access).toString().equals(GenOthers.saved.get(p)));
            });
        }
    }

    public static void main(String[] a) throws Exception {
        random = GenOthers.random = GenTicks.random = GenHands.random = new Random(20261226);
        out = GenOthers.out = GenTicks.out = GenHands.out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "edits.txt")));
        EditLevel.access = registry();
        GenOthers.maker = EditLevel::begin;
        GenOthers.level = EditLevel.begin(1, 0);
        GenOthers.facts();
        for (String name : GenTicks.POOL) GenTicks.STACKS.add(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name))));
        var made_up = TickLevel.tables;
        var vanilla = new net.minecraft.server.ReloadableServerRegistries.Holder(Vanilla.reloadable);
        TickLevel.tables = name -> name.startsWith("test:") ? made_up.apply(name) : vanilla.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(name)));
        for (int i = 0; i < 60; i++) structures(i);
        for (int i = 0; i < 6; i++) jigsaws(i);
        for (int i = 0; i < 12; i++) tests(i);
        for (int i = 0; i < 60; i++) instances(i);
        for (int i = 0; i < 16; i++) signs(i);
        for (int i = 0; i < 56; i++) carts(i);
        for (int i = 0; i < 30; i++) commands(i);
        for (int i = 0; i < 40; i++) eggs(i);
        for (int i = 0; i < 40; i++) looseSpawners(i);
        out.close();
    }
}
