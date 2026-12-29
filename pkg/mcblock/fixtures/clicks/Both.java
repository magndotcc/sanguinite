package mcentityfixtures;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/**
 * The blocks of `States` clicked with something in each hand: what the first hand uses up and what it passes on. The last two
 * numbers of a `K` line are the item in the off hand and the hands that click (1 the main one, 2 the off hand, 3 both, one after the other, as a client
 * sends them that did nothing with the first). `own=n`: swings that the player's own client is told of.
 */
final class Both {
    /** Blocks without a click of their own that items change or hold on to. */
    static final String[] PLAIN = {"stone", "oak_log", "dirt", "grass_block", "copper_block", "oxidized_copper", "waxed_copper_block", "farmland", "obsidian", "end_portal_frame", "carved_pumpkin", "oak_leaves", "wheat"};
    /** What may hold the other hand back, or do something by itself. */
    static final List<String> OTHERS = List.of("shield", "torch", "glowstone");

    static void pairs(BlockState s, boolean first) {
        var more = States.around(s);
        Direction front = Direction.NORTH;
        for (Property<?> p : s.getProperties()) if (p.getName().equals("facing") && s.getValue(p) instanceof Direction d) front = d;
        for (String data : States.contents(s)) {
            // Which items it reacts to, in either hand; not written down.
            var out = Play.out;
            Play.out = new java.io.PrintWriter(java.io.Writer.nullWriter());
            var known = List.of(new HashMap<>(Matrix.results), new LinkedHashMap<>(Matrix.items), new LinkedHashMap<>(Matrix.blocks), new LinkedHashMap<>(States.beside), new LinkedHashMap<>(States.datas));
            Set<String> main = new LinkedHashSet<>(List.of("", "stone")), off = new LinkedHashSet<>(List.of("", "stone"));
            States.off = ""; States.hands = 1;
            String plain = States.effect(States.click("stick", s, 0, front, 0, more, data));
            for (String it : States.ITEMS) if (!it.equals("stick") && !States.effect(States.click(it, s, 0, front, 0, more, data)).equals(plain)) main.add(it);
            States.hands = 2; States.off = "stick";
            plain = States.effect(States.click("stick", s, 0, front, 0, more, data));
            for (String it : States.ITEMS) { States.off = it; if (!it.equals("stick") && !States.effect(States.click("stick", s, 0, front, 0, more, data)).replaceAll("i40=\\S+", "").equals(plain.replaceAll("i40=\\S+", ""))) off.add(it); }
            Play.out = out;
            back(known);
            if (first) { main.addAll(OTHERS); off.addAll(OTHERS); }
            for (String a : main) for (String b : off) {
                States.off = b;
                for (int hands : a.isEmpty() || a.equals("stone") ? new int[] {1, 2, 3} : new int[] {1, 3}) {
                    States.hands = hands;
                    States.click(a, s, 0, front, 0, more, data);
                    if (first && hands != 1) for (int way : new int[] {1, 2, 4}) States.click(a, s, way, front, 0, more, data);
                    if (first && hands == 3) States.click(a, s, 0, Direction.UP, 1, more, data);
                }
            }
        }
    }

    @SuppressWarnings("unchecked") static void back(List<? extends Map<?, Integer>> known) {
        Map<?, Integer>[] now = new Map[] {Matrix.results, Matrix.items, Matrix.blocks, States.beside, States.datas};
        for (int i = 0; i < now.length; i++) { now[i].clear(); ((Map<Object, Integer>) now[i]).putAll(known.get(i)); }
    }

    static void record(int part, int parts) throws Exception {
        Map<Class<?>, List<Block>> kinds = new LinkedHashMap<>();
        for (Block b : BuiltInRegistries.BLOCK) if (States.clicked(b) != null) kinds.computeIfAbsent(b.getClass(), k -> new ArrayList<>()).add(b);
        int nth = 0, states = 0;
        for (List<Block> kind : kinds.values()) for (Block b : kind.subList(0, Math.min(kind.size(), 2))) {
            List<BlockState> all = new ArrayList<>(b.getStateDefinition().getPossibleStates());
            all.removeIf(s -> s.hasProperty(BlockStateProperties.WATERLOGGED) && s.getValue(BlockStateProperties.WATERLOGGED));
            Collections.shuffle(all, new Random(BuiltInRegistries.BLOCK.getKey(b).toString().hashCode()));
            BlockState plain = b.defaultBlockState().hasProperty(BlockStateProperties.WATERLOGGED) ? b.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false) : b.defaultBlockState();
            all.remove(plain);
            all.add(0, plain);
            // Every charge of an anchor.
            int most = b == kind.get(0) ? b instanceof RespawnAnchorBlock ? 9 : 5 : 1;
            for (BlockState s : all.subList(0, Math.min(all.size(), most))) if (nth++ % parts == part) { states++; pairs(s, s == plain && b == kind.get(0) || b instanceof RespawnAnchorBlock); }
        }
        for (String name : PLAIN) if (nth++ % parts == part) { states++; pairs(BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(name)).defaultBlockState(), true); }
        Rig.TELL.println("part " + part + ": " + kinds.size() + " classes, " + states + " states, " + Matrix.results.size() + " results, " + Play.cases + " cases");
    }

    public static void main(String[] a) throws Exception {
        try {
            Support.start();
            Play.level = UseLevel.create();
            Rig.level = Play.level;
            Play.level = Matrix.level = WholeLevel.whole();
            Rig.level = Matrix.level;
            UseLevel.tellsOwn = true;
            int part = Integer.parseInt(a[1]), parts = Integer.parseInt(a[2]);
            Play.open(Path.of(a[0]).resolve("both" + part + ".txt"));
            record(part, parts);
            Play.close("both" + part);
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
