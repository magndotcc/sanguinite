package mcentityfixtures;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.util.ProblemReporter;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Every block whose class has a click of its own (`useItemOn`, `useWithoutItem`), in its states and with something in it, clicked
 * once with an empty hand and with what it may react to, in each game mode. It stands on `Matrix` and the rig of
 * `pkg/mcuse/fixtures`; `pkg/bmc/click_states_tests.blood` does the same in the running server.
 * `X n places`: blocks beside it (its other half, what holds it); `D n data`: what the block entity holds;
 * `K item block way result face spot beside data`: a case. Words of its own in a result: `x` a block beside it, `t` what the block entity holds,
 * `d` an item that lies there, `fell`: something this world does not give may lie there too.
 */
final class States {
    static final BlockPos AT = new BlockPos(1, 64, 2);
    static final int MOST = Integer.getInteger("most", 40), LEAST = 3;
    static final String[] ITEMS = {"", "stick", "stone", "red_dye", "ink_sac", "glow_ink_sac", "honeycomb", "book", "enchanted_book", "written_book[written_book_content={title:\"a\",author:\"b\",pages:[\"c\"]}]", "writable_book", "music_disc_13",
        "beef", "bucket", "water_bucket", "lava_bucket", "powder_snow_bucket", "glass_bottle", "potion[potion_contents={potion:water}]", "potion[potion_contents={potion:swiftness}]", "leather_boots[dyed_color=255]", "white_shulker_box",
        "white_banner[banner_patterns=[{pattern:stripe_top,color:red}]]", "trial_key", "ominous_trial_key", "glowstone", "shears", "wheat_seeds", "bone_meal", "dandelion", "candle", "flint_and_steel", "fire_charge", "iron_axe",
        "skeleton_skull", "lead", "copper_ingot", "compass", "debug_stick"};
    /** What is in the off hand, and which hands click, for `Both`: 1 the main one, 2 the off hand, 3 one after the other. */
    static String off = "";
    static int hands = 0;
    static final Map<String, Integer> beside = new LinkedHashMap<>(), datas = new LinkedHashMap<>();
    static BlockState air() { return Blocks.AIR.defaultBlockState(); }

    static int number(Map<String, Integer> all, String key, String word) {
        Integer n = all.get(key);
        if (n == null) { all.put(key, n = all.size()); Play.out.println(word + " " + n + " " + key); }
        return n;
    }

    /** The class with the click, or null. */
    static Class<?> clicked(Block b) {
        for (Class<?> c = b.getClass(); c != BlockBehaviour.class; c = c.getSuperclass())
            for (var m : c.getDeclaredMethods()) if (m.getName().equals("useItemOn") || m.getName().equals("useWithoutItem")) return c;
        return null;
    }

    static <T extends Comparable<T>> BlockState other(BlockState s, Property<T> p, T a, T b) { return s.setValue(p, s.getValue(p) == a ? b : a); }

    /** What has to stand around it: its other half, then something that holds it. */
    static Map<BlockPos, BlockState> around(BlockState s) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        var half = BlockStateProperties.DOUBLE_BLOCK_HALF;
        if (s.hasProperty(half)) out.put(s.getValue(half) == DoubleBlockHalf.LOWER ? AT.above() : AT.below(), other(s, half, DoubleBlockHalf.LOWER, DoubleBlockHalf.UPPER));
        if (s.hasProperty(BlockStateProperties.BED_PART)) {
            Direction f = s.getValue(BlockStateProperties.HORIZONTAL_FACING);
            out.put(AT.relative(s.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT ? f : f.getOpposite()), other(s, BlockStateProperties.BED_PART, BedPart.FOOT, BedPart.HEAD));
        }
        if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE)
            out.put(AT.relative(ChestBlock.getConnectedDirection(s)), other(s, ChestBlock.TYPE, ChestType.LEFT, ChestType.RIGHT));
        var level = Matrix.level;
        level.clear(77);
        for (int x = -4; x <= 5; x++) for (int z = -4; z <= 6; z++) for (int y = 62; y <= 63; y++) level.put(x, y, z, Blocks.STONE.defaultBlockState());
        level.put(1, 64, 2, s);
        out.forEach((p, o) -> level.put(p.getX(), p.getY(), p.getZ(), o));
        if (!s.canSurvive(level, AT)) for (Direction d : Direction.values()) for (String hold : new String[] {"stone", "grass_block"}) {
            BlockPos p = AT.relative(d);
            if (out.containsKey(p) || s.canSurvive(level, AT)) continue;
            BlockState was = level.getBlockState(p), by = (hold.equals("stone") ? Blocks.STONE : Blocks.GRASS_BLOCK).defaultBlockState();
            level.put(p.getX(), p.getY(), p.getZ(), by);
            if (s.canSurvive(level, AT)) out.put(p, by); else level.put(p.getX(), p.getY(), p.getZ(), was);
        }
        return out;
    }

    /** What it may hold; the first is nothing. */
    static List<String> contents(BlockState s) {
        String book = "{id:\"minecraft:writable_book\",count:1}", stone = "{id:\"minecraft:stone\",count:5}";
        Block b = s.getBlock();
        if (b instanceof JukeboxBlock) return s.getValue(JukeboxBlock.HAS_RECORD) ? List.of("{RecordItem:{id:\"minecraft:music_disc_cat\",count:1}}") : List.of("{}");
        if (b instanceof LecternBlock) return s.getValue(LecternBlock.HAS_BOOK) ? List.of("{Book:" + book + ",Page:0}") : List.of("{}");
        if (b instanceof DecoratedPotBlock) return List.of("{}", "{item:" + stone + "}", "{item:{id:\"minecraft:stick\",count:63}}", "{item:{id:\"minecraft:stick\",count:64}}");
        if (b instanceof CampfireBlock) return List.of("{}", "{Items:[{Slot:0b,id:\"minecraft:beef\",count:1},{Slot:1b,id:\"minecraft:beef\",count:1},{Slot:2b,id:\"minecraft:beef\",count:1},{Slot:3b,id:\"minecraft:beef\",count:1}]}");
        if (b instanceof ChiseledBookShelfBlock) {
            StringBuilder all = new StringBuilder();
            for (int n = 0; n < 6; n++) if (s.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(n))) all.append(all.length() == 0 ? "" : ",").append("{Slot:").append(n).append("b,id:\"minecraft:book\",count:1}");
            return List.of("{Items:[" + all + "],last_interacted_slot:-1}");
        }
        if (b instanceof ShelfBlock) return List.of("{}", "{Items:[{Slot:0b,id:\"minecraft:stone\",count:5},{Slot:2b,id:\"minecraft:stick\",count:1}],align_items_to_bottom:0b}");
        if (b instanceof SignBlock) return List.of("{}", "{is_waxed:1b}", "{front_text:{messages:[\"a\",\"\",\"\",\"b\"]},back_text:{messages:[\"\",\"c\",\"\",\"\"]}}");
        return List.of("{}");
    }

    static void load(String data) {
        var e = Matrix.level.getBlockEntity(AT);
        if (e == null || data.equals("{}")) return;
        try { e.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, Matrix.level.registryAccess(), TagParser.parseCompoundFully(data))); } catch (Exception x) { throw new IllegalStateException(x); }
    }

    /** Where on the face it is clicked. */
    static double spotOf(Direction f, int spot, int axis) {
        if (f.getAxis().ordinal() == axis) return f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 : 0.0;
        return (spot == 0) == (axis == 1) ? (axis == 1 ? 0.7 : 0.8) : axis == 1 ? 0.3 : 0.2;
    }

    static String click(String it, BlockState b, int way, Direction f, int spot, Map<BlockPos, BlockState> more, String data) {
        Matrix.first = p -> {
            // A vault keeps quiet for a while after a key that did not fit: at the very beginning of the world too.
            Matrix.level.gameTime = 1000;
            more.forEach((q, s) -> Matrix.level.put(q.getX(), q.getY(), q.getZ(), s));
            load(data);
            if (hands != 0) p.getInventory().setItem(40, Matrix.stack(off));
        };
        Matrix.act = hands == 0 ? null : p -> {
            Vec3 at = new Vec3(AT.getX() + spotOf(f, spot, 0), AT.getY() + spotOf(f, spot, 1), AT.getZ() + spotOf(f, spot, 2));
            for (InteractionHand h : InteractionHand.values()) if ((hands >> h.ordinal() & 1) != 0)
                p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(h, new BlockHitResult(at, f, AT, false), 1 + h.ordinal()));
        };
        Matrix.also = () -> {
            StringBuilder s = new StringBuilder();
            int n = 0;
            for (BlockPos q : more.keySet()) s.append("x").append(n++).append('=').append(Block.getId(Matrix.level.getBlockState(q))).append(' ');
            var e = Matrix.level.getBlockEntity(AT);
            if (e != null) s.append("t").append(e.saveCustomOnly(Matrix.level.registryAccess()).toString().replace(' ', '_')).append(' ');
            // What blocks drop when they go is empty here, and so is what an explosion leaves: `fell` says that something may lie there.
            if (("\n" + Matrix.level.events).contains("\nX blocks/") || b.getBlock() instanceof RespawnAnchorBlock && !Matrix.level.getBlockState(AT).is(b.getBlock())) s.append("fell ");
            List<String> lie = new ArrayList<>();
            for (Entity i : Matrix.level.entities) if (i instanceof ItemEntity one) lie.add("d" + Play.hex(one.getItem()));
            Collections.sort(lie);
            for (String x : lie) s.append(x).append(' ');
            // In which order it sounded, and in which it was felt.
            StringBuilder heard = new StringBuilder(), felt = new StringBuilder();
            for (String line : Matrix.level.events.toString().split("\n")) {
                String[] w = line.split(" ");
                switch (w[0]) {
                    case "N" -> heard.append('>').append(w[1]);
                    case "L", "G" -> heard.append('>').append(w[1]);
                    case "Q" -> felt.append('>').append(w[1]);
                    default -> {}
                }
            }
            if (heard.lastIndexOf(">") > 0) s.append("heard").append(heard).append(' ');
            if (felt.lastIndexOf(">") > 0) s.append("felt").append(felt).append(' ');
            if (hands != 0) s.append("own=").append(("\n" + Matrix.level.events).split("\nZ own", -1).length - 1).append(' ');
            return s.toString();
        };
        String got;
        try { got = Matrix.play(it, b, Matrix.WAYS[way], f, spotOf(f, spot, 0), spotOf(f, spot, 1), spotOf(f, spot, 2), 1); }
        catch (Throwable t) {
            got = "!";
            Throwable c = t; while (c.getCause() != null) c = c.getCause();
            Matrix.broken.merge(b.getBlock() + " " + c + " at " + (c.getStackTrace().length > 0 ? c.getStackTrace()[0] : ""), 1, Integer::sum);
        }
        Integer r = Matrix.results.get(got);
        if (r == null) { Matrix.results.put(got, r = Matrix.results.size()); Play.out.println("R " + r + " " + got); }
        StringBuilder places = new StringBuilder();
        more.forEach((q, s) -> places.append(places.length() == 0 ? "" : ";").append(q.getX()).append(',').append(q.getY()).append(',').append(q.getZ()).append(',').append(Block.getId(s)));
        int i = Matrix.item(it), n = Matrix.block(b), x = number(beside, places.length() == 0 ? "-" : places.toString(), "X"), d = number(datas, data, "D");
        Play.out.println("K " + i + " " + n + " " + way + " " + r + " " + f.ordinal() + " " + spot + " " + x + " " + d + (hands == 0 ? "" : " " + Matrix.item(off) + " " + hands));
        Play.cases++;
        return got;
    }

    /** What an item did to the block, for telling those it reacts to from the rest. */
    static String effect(String got) {
        StringBuilder s = new StringBuilder();
        for (String w : got.split(" ")) if (w.startsWith("b1,64,2=") || w.startsWith("t") || w.startsWith("d") || w.startsWith("menu") || w.startsWith("x") || w.startsWith("nminecraft") && !w.contains(".place")) s.append(w).append(' ');
        return s.toString();
    }

    static void record(int part, int parts) throws Exception {
        Map<Class<?>, List<Block>> kinds = new LinkedHashMap<>();
        for (Block b : BuiltInRegistries.BLOCK) if (clicked(b) != null) kinds.computeIfAbsent(b.getClass(), k -> new ArrayList<>()).add(b);
        int nth = 0, states = 0, blocks = 0;
        for (var kind : kinds.entrySet()) for (Block b : kind.getValue()) {
            boolean first = b == kind.getValue().get(0);
            List<BlockState> all = new ArrayList<>(b.getStateDefinition().getPossibleStates());
            // Water in it changes nothing about a click; one state in water is enough.
            var wet = BlockStateProperties.WATERLOGGED;
            BlockState soaked = all.get(0).hasProperty(wet) ? b.defaultBlockState().setValue(wet, true) : null;
            all.removeIf(s -> s.hasProperty(wet) && s.getValue(wet));
            Collections.shuffle(all, new Random(BuiltInRegistries.BLOCK.getKey(b).toString().hashCode()));
            all.remove(b.defaultBlockState().hasProperty(wet) ? b.defaultBlockState().setValue(wet, false) : b.defaultBlockState());
            List<BlockState> some = new ArrayList<>(all.subList(0, Math.min(all.size(), first ? MOST : LEAST)));
            some.add(0, b.defaultBlockState());
            if (soaked != null && first) some.add(soaked);
            for (BlockState s : some) {
                if (nth++ % parts != part) continue;
                states++;
                var more = around(s);
                Direction front = Direction.NORTH;
                for (Property<?> p : s.getProperties()) if (p.getName().equals("facing") && s.getValue(p) instanceof Direction d) front = d;
                for (String data : contents(s)) {
                    List<String> reacts = new ArrayList<>(List.of("", "stick", "stone"));
                    String plain = effect(click("stick", s, 0, front, 0, more, data));
                    for (String it : ITEMS) {
                        String got = it.equals("stick") ? "" : click(it, s, 0, front, 0, more, data);
                        if (!reacts.contains(it) && !effect(got).equals(plain)) reacts.add(it);
                    }
                    for (String it : reacts) {
                        click(it, s, 0, front, 1, more, data);
                        click(it, s, 0, Direction.UP, 0, more, data);
                        for (int way : new int[] {1, 2, 3, 4, 5, 6, 7}) click(it, s, way, front, 0, more, data);
                    }
                }
            }
        }
        Rig.TELL.println("part " + part + ": " + kinds.size() + " classes, " + states + " states, " + Matrix.results.size() + " results");
    }

    public static void main(String[] a) throws Exception {
        try {
            Support.start();
            Play.level = UseLevel.create();
            Rig.level = Play.level;
            Play.level = Matrix.level = WholeLevel.whole();
            Rig.level = Matrix.level;
            int part = Integer.parseInt(a[1]), parts = Integer.parseInt(a[2]);
            Play.open(Path.of(a[0]).resolve("turns" + part + ".txt"));
            record(part, parts);
            Play.close("turns" + part);
            Matrix.broken.forEach((k, v) -> Rig.TELL.println("broken " + v + " " + k));
        } catch (Throwable t) {
            for (Throwable c = t; c != null; c = c.getCause()) {
                Rig.TELL.println("Caused " + c);
                for (int i = 0; i < Math.min(12, c.getStackTrace().length); i++) Rig.TELL.println("  at " + c.getStackTrace()[i]);
            }
            System.exit(1);
        }
        System.exit(0);
    }
}
