package mcentityfixtures;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

/**
 * Clicks on signs that say something, from all sides, and on shelves and bookshelves that hold something, in rows too.
 * `pkg/bmc/sign_shelf_tests.blood` does the same in the running server. `I`, `B` and `R` lines are as in `Matrix`; then
 * `D n snbt` what a sign says,
 * `S item block text editing x z face way result` a click on a sign by a player at x, 64, z; `editing`: somebody else writes on it,
 * `H block count clicked way face across up holds.. | hotbar.. | result` a click on one of `count` shelves in a row, whose
 * items are given from the row's first shelf on, by their numbers.
 */
final class Boards {
    static final String[] TEXTS = {
        "{front_text:{messages:[\"a\",\"b\",\"\",\"\"]}}",
        "{front_text:{messages:[\"a\",\"\",\"\",\"\"],color:\"red\",has_glowing_text:1b},back_text:{messages:[\"\",\"x\",\"\",\"\"]}}",
        "{is_waxed:1b,front_text:{messages:[{text:\"a\",click_event:{action:\"run_command\",command:\"say a\"}},\"\",\"\",\"\"]},back_text:{messages:[\"x\",\"\",\"\",\"\"]}}",
        "{is_waxed:1b,front_text:{messages:[{text:\"a\",click_event:{action:\"custom\",id:\"a:b\"}},\"\",\"\",\"\"]},back_text:{messages:[{text:\"x\",click_event:{action:\"open_url\",url:\"https://example.com\"}},\"\",\"\",\"\"]}}",
        "{front_text:{messages:[{translate:\"a\"},\"\",\"\",\"\"]},back_text:{messages:[\"\",\"\",\"\",{text:\"x\",click_event:{action:\"run_command\",command:\"say x\"}}]}}",
        "{front_text:{messages:[{text:\"a\",bold:1b},\"\",\"\",\"\"]},back_text:{messages:[{text:\"\",extra:[\"x\"]},\"\",\"\",\"\"],has_glowing_text:1b}}",
    };
    static final double[][] PLACES = {{1.5, 0.5}, {3.5, 0.5}, {3.5, 2.5}, {3.25, 4.5}, {1.5, 4.5}, {-0.5, 4.5}, {-0.5, 2.5}, {0.0, 0.875}, {3.5, 2.75}, {3.5, 2.25}, {1.75, 4.5}, {1.25, 4.5}};
    static final String[] HELD = {"", "red_dye", "ink_sac", "glow_ink_sac", "honeycomb", "oak_hanging_sign", "stick"};
    /** Ways of `Matrix`, taken in turn. */
    static final int[] TURNS = {0, 0, 2, 0, 4, 0, 1};
    static final BlockPos AT = new BlockPos(1, 64, 2);

    static void begin() throws Exception {
        Matrix.items.clear(); Matrix.results.clear(); Matrix.blocks.clear(); Matrix.broken.clear();
        Play.level = Matrix.level = WholeLevel.whole();
        Rig.level = Matrix.level;
        UseLevel.editors = true;
    }
    static void end(UseLevel old) {
        Matrix.broken.forEach((k, v) -> Rig.TELL.println("broken " + v + " " + k));
        Matrix.first = null;
        Matrix.also = null;
        UseLevel.editors = false;
        Play.level = old;
        Rig.level = old;
        UseLevel.live = old;
        RigLevel.Server.LEVEL = old;
    }
    static int click(String it, BlockState b, int way, Direction f, double x, double y, double z) {
        String got;
        try { got = Matrix.play(it, b, Matrix.WAYS[way], f, x, y, z, 1); }
        catch (Throwable t) {
            got = "!";
            Throwable c = t; while (c.getCause() != null) c = c.getCause();
            Matrix.broken.merge(c + " at " + (c.getStackTrace().length > 0 ? c.getStackTrace()[0] : ""), 1, Integer::sum);
        }
        Integer r = Matrix.results.get(got);
        if (r == null) { Matrix.results.put(got, r = Matrix.results.size()); Play.out.println("R " + r + " " + got); }
        Play.cases++;
        return r;
    }

    static void signs() throws Exception {
        UseLevel old = Play.level;
        begin();
        for (int n = 0; n < TEXTS.length; n++) Play.out.println("D " + n + " " + TEXTS[n]);
        List<String> boards = new ArrayList<>();
        for (int r = 0; r < 16; r++) { boards.add("oak_sign[rotation=" + r + "]"); boards.add("oak_hanging_sign[rotation=" + r + "]"); }
        for (String f : new String[] {"north", "south", "west", "east"}) { boards.add("oak_wall_sign[facing=" + f + "]"); boards.add("oak_wall_hanging_sign[facing=" + f + "]"); }
        int turn = 0;
        for (String board : boards) {
            BlockState b = Rig.state("minecraft:" + board);
            for (int text = 0; text < TEXTS.length; text++) for (int h = 0; h < HELD.length; h++) for (int place = 0; place < PLACES.length; place++) {
                if (h > 0 && (place + text + h) % 3 != 0) continue;
                String says = TEXTS[text];
                boolean editing = turn % 11 == 10;
                double[] who = PLACES[place];
                Matrix.first = p -> {
                    p.setPos(who[0], 64.0, who[1]);
                    var sign = (SignBlockEntity) Matrix.level.getBlockEntity(AT);
                    try { sign.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, Matrix.level.registryAccess(), TagParser.parseCompoundFully(says))); } catch (Exception e) { throw new IllegalStateException(e); }
                    if (editing) sign.setAllowedPlayerEditor(new UUID(9, 9));
                };
                Matrix.also = () -> {
                    var e = Matrix.level.getBlockEntity(AT);
                    return e == null ? "" : "t" + e.saveCustomOnly(Matrix.level.registryAccess()).toString().replace(' ', '_') + " ";
                };
                Direction f = Direction.values()[(turn / 2) % 6];
                int way = TURNS[turn % 7];
                double[] at = {0.5, 0.5, 0.5};
                at[f.getAxis().ordinal()] = f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 : 0.0;
                int i = Matrix.item(HELD[h]), n = Matrix.block(b), r = click(HELD[h], b, way, f, at[0], at[1], at[2]);
                Play.out.println("S " + i + " " + n + " " + text + " " + (editing ? 1 : 0) + " " + who[0] + " " + who[1] + " " + f.ordinal() + " " + way + " " + r);
                turn++;
            }
        }
        end(old);
    }

    static final String[] STOCK = {"stone", "stick", "book", "enchanted_book", "iron_sword", "red_dye", "oak_sign", "bundle", "beef"};

    static void shelves() throws Exception {
        UseLevel old = Play.level;
        begin();
        for (String it : STOCK) Matrix.item(it);
        for (String facing : new String[] {"north", "south", "west", "east"}) {
            for (int count = 1; count <= 4; count++) for (int clicked = 0; clicked < count; clicked++) for (int full = 0; full < 3; full++) for (int bar = 0; bar < 3; bar++)
                for (int way : new int[] {0, 2, 4, 1}) row("oak_shelf", facing, true, count, clicked, 3, full, bar == 0 ? "" : "stone", bar, way, 1, 0);
            for (int k = 0; k < 3; k++) for (int full = 0; full < 3; full++) for (String it : new String[] {"", "stone", "book", "bundle"})
                for (int way : new int[] {0, 2, 4}) row("oak_shelf", facing, false, 1, 0, 3, full, it, 0, way, k, 0);
            for (int k = 0; k < 6; k++) for (int full = 0; full < 3; full++) for (String it : new String[] {"", "book", "enchanted_book", "stick"})
                for (int way : new int[] {0, 2, 4}) row("chiseled_bookshelf", facing, false, 1, 0, 6, full, it, 0, way, k % 3, k / 3);
        }
        end(old);
    }

    /** `full`: 0 nothing, 1 everything, 2 every other place; `bar` the same for the rest of the hotbar; the third is the player's own. */
    static void row(String kind, String facing, boolean powered, int count, int clicked, int size, int full, String it, int bar, int way, int column, int line) throws Exception {
        BlockState b = Rig.state("minecraft:" + kind + "[facing=" + facing + (powered ? ",powered=true" : "") + "]");
        Direction f = Direction.byName(facing), along = facing.equals("north") || facing.equals("south") ? Direction.EAST : Direction.SOUTH;
        boolean books = size == 6;
        String[] holds = new String[count * size], has = new String[9];
        for (int n = 0; n < holds.length; n++) holds[n] = full == 0 || full == 2 && n % 2 == 1 ? "" : books ? STOCK[2 + n % 2] : STOCK[n % STOCK.length];
        for (int n = 0; n < 9; n++) has[n] = n == 0 ? it : bar == 0 || bar == 2 && n % 2 == 0 ? "" : STOCK[(n * 5 + 1) % STOCK.length];
        Matrix.first = p -> {
            Matrix.level.setBlock(AT, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            for (int n = 0; n < count; n++) {
                BlockPos q = AT.relative(along, n - clicked);
                if (powered) Matrix.level.setBlock(q.below(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState(), 2 | 16);
            }
            for (int n = 0; n < count; n++) Matrix.level.setBlock(AT.relative(along, n - clicked), b, 3);
            for (int n = 0; n < count; n++) {
                Container c = (Container) Matrix.level.getBlockEntity(AT.relative(along, n - clicked));
                for (int k = 0; k < size; k++) if (!holds[n * size + k].isEmpty()) { var s = Matrix.stack(holds[n * size + k]); if (books) s.setCount(1); c.setItem(k, s); }
            }
            for (int n = 1; n < 9; n++) p.getInventory().setItem(n, Matrix.stack(has[n]));
        };
        Matrix.also = () -> {
            StringBuilder s = new StringBuilder();
            for (int n = 0; n < count; n++) {
                BlockPos q = AT.relative(along, n - clicked);
                s.append("h").append(n).append('=').append(Block.getId(Matrix.level.getBlockState(q))).append(' ');
                var e = Matrix.level.getBlockEntity(q);
                s.append("t").append(n).append(e == null ? "none" : e.saveCustomOnly(Matrix.level.registryAccess()).toString().replace(' ', '_')).append(' ');
            }
            return s.toString();
        };
        double across = size == 3 || size == 6 ? (column * 2 + 1) / 6.0 : 0.5, up = size == 6 ? line == 0 ? 0.75 : 0.25 : 0.5;
        double x = f == Direction.NORTH ? across : f == Direction.SOUTH ? across : f == Direction.EAST ? 1.0 : 0.0, z = f == Direction.WEST || f == Direction.EAST ? across : f == Direction.SOUTH ? 1.0 : 0.0;
        StringBuilder line1 = new StringBuilder();
        for (String s : holds) line1.append(' ').append(Matrix.item(s));
        line1.append(" |");
        for (String s : has) line1.append(' ').append(Matrix.item(s));
        int n = Matrix.block(b), r = click(it, b, way, f, x, up, z);
        Play.out.println("H " + n + " " + count + " " + clicked + " " + way + " " + f.ordinal() + " " + (float) across + " " + (float) up + line1 + " | " + r);
    }
}
