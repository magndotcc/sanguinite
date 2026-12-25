import com.google.gson.*;
import com.mojang.serialization.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.SharedConstants;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.permissions.*;
import net.minecraft.world.flag.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;

// Records what vanilla's own structure processors make of a template's blocks, for pkg/mcfeat/processors.blood: random
// lists of processors, read by vanilla's codec, over random blocks in a made-up world. No server is started.
//
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" ProcessorCases.java EMPTY_FOLDER OUT CASES
//
// A line of OUT: {"list", "seed", "at", "turn", "box", "blocks": [[x, y, z, state id, data as hex]..], "out": the same in
// the world, "after": the next number of the feature's random}.
public class ProcessorCases {
    static class FakeLevel extends ServerLevel {
        long seed;
        FakeLevel() { super(null, null, null, null, null, null, null, false); }
        @Override public long getSeed() { return seed; }
    }
    static final String[] WORLD = {"air", "stone", "lava", "water", "cobblestone", "bedrock", "oak_leaves", "cave_air"};
    static Random r = new Random(20261225);
    static String pick(String... s) { return s[r.nextInt(s.length)]; }
    static BlockState world(BlockPos p) {
        if (p.getY() < 0 || p.getY() >= 128) return Blocks.AIR.defaultBlockState();
        return named(WORLD[(p.getX() * 5 + p.getY() * 3 + p.getZ() * 11 + (p.getX() * p.getZ() >> 2)) & 7]).defaultBlockState();
    }
    static int height(int map, int x, int z) { return 40 + (x * 7 + z * 13 + map * 5 & 31); }
    static Block named(String s) { return BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:" + s)); }
    static final String[] BLOCKS = {"stone", "stone_bricks", "chiseled_stone_bricks", "cracked_stone_bricks", "stone_brick_stairs", "oak_stairs", "cobblestone_stairs", "mossy_cobblestone_stairs",
        "stone_stairs", "mossy_stone_brick_stairs", "stone_brick_slab", "stone_slab", "smooth_stone_slab", "oak_slab", "cobblestone_slab", "stone_brick_wall", "cobblestone_wall", "mossy_cobblestone_wall",
        "obsidian", "iron_bars", "cobblestone", "mossy_cobblestone", "air", "structure_block", "sand", "gravel", "oak_fence", "glass", "torch", "gold_block", "chest", "jigsaw", "jigsaw", "suspicious_sand"};
    static String f() { return String.valueOf(r.nextInt(5) == 0 ? r.nextInt(2) : Math.round(r.nextFloat() * 100) / 100f); }
    static String block() { return "\"minecraft:" + pick(BLOCKS) + "\""; }
    static String test(int deep) {
        switch (r.nextInt(deep > 2 ? 7 : 10)) {
            case 0, 1: return "{\"predicate_type\":\"always_true\"}";
            case 2: return "{\"predicate_type\":\"block_match\",\"block\":" + block() + "}";
            case 3: return "{\"predicate_type\":\"random_block_match\",\"block\":" + block() + ",\"probability\":" + f() + "}";
            case 4: return "{\"predicate_type\":\"tag_match\",\"tag\":\"minecraft:" + pick("stairs", "slabs", "walls", "base_stone_overworld", "leaves", "air") + "\"}";
            case 5: return "{\"predicate_type\":\"height_match\",\"min_inclusive\":" + r.nextInt(60) + ",\"max_inclusive\":" + (50 + r.nextInt(60)) + "}";
            case 6: return "{\"predicate_type\":\"random_blockstate_match\",\"block_state\":{\"id\":" + block() + "},\"probability\":" + f() + "}";
            case 7: return "{\"predicate_type\":\"not\",\"rule\":" + test(deep + 1) + "}";
            case 8: return "{\"predicate_type\":\"all_of\",\"rules\":[" + test(deep + 1) + "," + test(deep + 1) + "]}";
            default: return "{\"predicate_type\":\"any_of\",\"rules\":[" + test(deep + 1) + "," + test(deep + 1) + "]}";
        }
    }
    static String ramp() {
        int low = r.nextInt(6) - 1; StringBuilder b = new StringBuilder();
        if (r.nextInt(6) > 0) b.append(",\"min_chance\":").append(f()); if (r.nextInt(6) > 0) b.append(",\"max_chance\":").append(f());
        b.append(",\"min_dist\":").append(low).append(",\"max_dist\":").append(low + 1 + r.nextInt(9)); return b.toString();
    }
    static String rule() {
        StringBuilder b = new StringBuilder("{\"input_predicate\":" + test(0) + ",\"location_predicate\":" + (r.nextBoolean() ? "{\"predicate_type\":\"always_true\"}" : test(0)));
        switch (r.nextInt(5)) {
            case 0, 1: b.append(",\"position_predicate\":{\"predicate_type\":\"linear_pos\"" + ramp() + "}"); break;
            case 2, 3: b.append(",\"position_predicate\":{\"predicate_type\":\"axis_aligned_linear_pos\"" + ramp() + (r.nextInt(4) == 0 ? "" : ",\"axis\":\"" + pick("x", "y", "z") + "\"") + "}"); break;
            default: if (r.nextInt(3) == 0) b.append(",\"position_predicate\":{\"predicate_type\":\"always_true\"}");
        }
        b.append(",\"output_state\":" + (r.nextInt(3) == 0 ? "{\"id\":\"minecraft:oak_stairs\",\"properties\":{\"facing\":\"" + pick("north", "east", "up") + "\",\"half\":\"top\"}}" : block()));
        switch (r.nextInt(6)) {
            case 0: b.append(",\"block_entity_modifier\":{\"type\":\"append_loot\",\"loot_table\":\"minecraft:archaeology/desert_well\"}"); break;
            case 1: b.append(",\"block_entity_modifier\":{\"type\":\"append_static\",\"data\":" + pick("{\"a\":1,\"in\":{\"b\":300,\"c\":[1,2]}}", "{\"in\":{\"d\":1.5,\"e\":0.1},\"f\":true}", "{\"final_state\":\"minecraft:glass\",\"x\":70000}", "{\"l\":5000000000}") + "}"); break;
            case 2: b.append(",\"block_entity_modifier\":{\"type\":\"clear\"}"); break;
            case 3: b.append(",\"block_entity_modifier\":" + pick("{\"type\":\"passthrough\"}", "{\"type\":\"no_such\"}", "{\"type\":\"append_loot\"}", "{\"type\":\"append_static\",\"data\":\"{a:1}\"}")); break;
            default:
        }
        return b.append("}").toString();
    }
    static String processor(int deep) {
        switch (r.nextInt(deep > 1 ? 11 : 13)) {
            case 0: return "{\"processor_type\":\"nop\"}";
            case 1: return "{\"processor_type\":\"block_rot\",\"integrity\":" + f() + (r.nextBoolean() ? ",\"rottable_blocks\":\"#minecraft:stairs\"" : "") + "}";
            case 2: return "{\"processor_type\":\"protected_blocks\",\"value\":\"#minecraft:" + pick("features_cannot_replace", "leaves", "base_stone_overworld") + "\"}";
            case 3: return "{\"processor_type\":\"block_ignore\",\"blocks\":[" + block() + ",{\"id\":" + block() + "}]}";
            case 4: return "{\"processor_type\":\"block_age\",\"mossiness\":" + f() + "}";
            case 5: return "{\"processor_type\":\"blackstone_replace\"}";
            case 6: return "{\"processor_type\":\"gravity\"" + (r.nextInt(4) == 0 ? "" : ",\"heightmap\":\"" + pick("WORLD_SURFACE_WG", "WORLD_SURFACE", "OCEAN_FLOOR_WG", "OCEAN_FLOOR", "MOTION_BLOCKING", "MOTION_BLOCKING_NO_LEAVES") + "\"") + (r.nextInt(3) == 0 ? "" : ",\"offset\":" + (r.nextInt(7) - 3)) + "}";
            case 7: return "{\"processor_type\":\"lava_submerged_block\"}";
            case 8: return "{\"processor_type\":\"jigsaw_replacement\"}";
            case 9, 10: return "{\"processor_type\":\"rule\",\"rules\":[" + rule() + (r.nextBoolean() ? "," + rule() : "") + "]}";
            default: return "{\"processor_type\":\"capped\",\"delegate\":" + processor(deep + 1) + ",\"limit\":" + pick("1", "3", "50", "{\"type\":\"uniform\",\"min_inclusive\":1,\"max_inclusive\":9}") + "}";
        }
    }
    static String hex(CompoundTag t) throws IOException {
        if (t == null) return "";
        var b = new ByteArrayOutputStream(); NbtIo.writeAnyTag(t, new DataOutputStream(b)); return HexFormat.of().formatHex(b.toByteArray());
    }
    static JsonArray row(StructureTemplate.StructureBlockInfo i) throws IOException {
        JsonArray a = new JsonArray(); a.add(i.pos().getX()); a.add(i.pos().getY()); a.add(i.pos().getZ()); a.add(Block.getId(i.state())); a.add(hex(i.nbt())); return a;
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        PackRepository packs = ServerPacksSource.createPackRepository(Path.of(args[0]), new net.minecraft.world.level.validation.DirectoryValidator(p -> true));
        var config = new WorldLoader.InitConfig(new WorldLoader.PackConfig(packs, new WorldDataConfiguration(DataPackConfig.DEFAULT, FeatureFlags.DEFAULT_FLAGS), false, false),
            Commands.CommandSelection.DEDICATED, LevelBasedPermissionSet.GAMEMASTER);
        RegistryAccess all = WorldLoader.load(config, c -> new WorldLoader.DataLoadOutput<>(null, c.datapackDimensions()),
            (manager, managers, registries, cookie) -> { managers.updateComponentsAndStaticRegistryTags(); return registries.compositeAccess(); }, Runnable::run, Runnable::run).get();
        DynamicOps<JsonElement> ops = all.createSerializationContext(JsonOps.INSTANCE);
        Field u = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe"); u.setAccessible(true); Object unsafe = u.get(null);
        FakeLevel fake = (FakeLevel) unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, FakeLevel.class);
        ServerLevelAccessor level = (ServerLevelAccessor) Proxy.newProxyInstance(ProcessorCases.class.getClassLoader(), new Class<?>[]{ServerLevelAccessor.class}, (self, m, a) -> switch (m.getName()) {
            case "getBlockState" -> world((BlockPos) a[0]);
            case "getHeight" -> a != null && a.length == 3 ? height(((Heightmap.Types) a[0]).ordinal(), (Integer) a[1], (Integer) a[2]) : 128;
            case "getLevel" -> fake;
            case "registryAccess" -> all;
            case "holderLookup" -> all.lookupOrThrow((ResourceKey) a[0]);
            default -> { if (m.isDefault()) yield InvocationHandler.invokeDefault(self, m, a); throw new IllegalStateException(m.toString()); }
        });
        int refused = 0;
        try (PrintWriter out = new PrintWriter(args[1], "UTF-8")) {
            for (int n = 0; n < Integer.parseInt(args[2]); n++) {
                StringBuilder list = new StringBuilder("["); int count = 1 + r.nextInt(3);
                for (int k = 0; k < count; k++) list.append(k > 0 ? "," : "").append(processor(0));
                JsonElement json = JsonParser.parseString((n % 2 == 0 ? "{\"processors\":" + list + "]}" : list + "]"));
                JsonObject o = new JsonObject(); o.add("list", json);
                var read = StructureProcessorType.DIRECT_CODEC.parse(ops, json);
                if (read.isError()) { refused++; o.addProperty("error", read.error().get().message()); out.println(o); continue; }
                long seed = r.nextLong(); fake.seed = r.nextLong(); o.addProperty("seed", String.valueOf(seed)); o.addProperty("world", String.valueOf(fake.seed));
                BlockPos at = new BlockPos(r.nextInt(9), 45 + r.nextInt(30), r.nextInt(9)); JsonArray p = new JsonArray(); p.add(at.getX()); p.add(at.getY()); p.add(at.getZ()); o.add("at", p);
                Rotation turn = Rotation.values()[r.nextInt(4)]; o.addProperty("turn", turn.ordinal());
                var random = new WorldgenRandom(new XoroshiroRandomSource(seed));
                StructurePlaceSettings how = new StructurePlaceSettings().setRotation(turn).setRandom(random);
                if (r.nextInt(3) == 0) { how.setBoundingBox(new BoundingBox(-2, 48, -1, 9, 70, 8)); o.addProperty("box", true); }
                for (var q : read.result().get().list()) how.addProcessor(q);
                List<StructureTemplate.StructureBlockInfo> blocks = new ArrayList<>(); JsonArray in = new JsonArray(); Set<BlockPos> used = new HashSet<>();
                for (int k = r.nextInt(30) + 1; k > 0; k--) {
                    BlockPos q = new BlockPos(r.nextInt(6), r.nextInt(5), r.nextInt(6)); if (!used.add(q)) continue;
                    Block b = named(pick(BLOCKS)); var states = b.getStateDefinition().getPossibleStates(); CompoundTag tag = null;
                    if (b == Blocks.JIGSAW && r.nextInt(5) > 0) { tag = new CompoundTag(); if (r.nextInt(5) > 0) tag.putString("final_state", pick("minecraft:oak_stairs[facing=east,half=top]", "minecraft:stone", "stone_brick_slab[ type = top ]", "minecraft:structure_void", "minecraft:air", "minecraft:nope")); }
                    if (b == Blocks.CHEST && r.nextBoolean() || b == Blocks.SUSPICIOUS_SAND) { tag = new CompoundTag(); tag.putInt("a", 5); CompoundTag i = new CompoundTag(); i.putInt("b", 6); tag.put("in", i); }
                    var info = new StructureTemplate.StructureBlockInfo(q, states.get(r.nextInt(states.size())), tag); blocks.add(info); in.add(row(info));
                }
                o.add("blocks", in);
                JsonArray got = new JsonArray(); for (var i : StructureTemplate.processBlockInfos(level, at, at, how, blocks)) got.add(row(i));
                o.add("out", got); o.addProperty("after", random.nextInt()); out.println(o);
            }
        }
        try (PrintWriter w = new PrintWriter(args[1] + ".note")) { w.println("cases " + args[2] + ", refused by vanilla " + refused); }
        System.exit(0);
    }
}
