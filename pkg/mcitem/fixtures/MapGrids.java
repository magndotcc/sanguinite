// Records which crafting grids around a map vanilla 26.4.1 takes for extending it, by what the map is: its scale, whether
// it is locked, whether there is such a map at all, and what lies around it.
//
// Compile together with Vanilla.java; run: MapGrids OUT_DIR. Writes map_grids.tsv:
//   scale (-1: no such map) locked(1 or 0) stacks of the 3 by 3 grid -> recipe (or "-") result
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.*;

public class MapGrids extends Vanilla {
  static {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
  }

  static String join(List<ItemStack> l) {
    StringJoiner j = new StringJoiner(",");
    for (ItemStack s : l) j.add(hex(s));
    return j.toString();
  }

  public static void main(String[] args) throws Exception {
    load();
    FakeLevel level = FakeLevel.make(l -> {});
    Item[] middles = { Items.FILLED_MAP, Items.BURIED_TREASURE_MAP, Items.WOODLAND_MANSION_MAP, Items.MAP, Items.COMPASS };
    int found = 0, lines = 0;
    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[0], "map_grids.tsv")))) {
      for (int scale = -1; scale <= 4; scale++) for (int locked = 0; locked < 2; locked++) for (Item middle : middles) for (int shape = 0; shape < 7; shape++) {
        level.maps.clear();
        level.maps.add(null);
        MapItemSavedData d = scale < 0 ? null : MapItemSavedData.createFresh(0, 0, (byte) scale, true, false, Level.OVERWORLD);
        if (d != null && locked == 1) d = d.locked();
        level.maps.add(d);
        List<ItemStack> g = new ArrayList<>();
        for (int i = 0; i < 9; i++) g.add(new ItemStack(Items.PAPER));
        ItemStack map = new ItemStack(middle);
        // Shape 1: without a number. 2: a paper too few. 3: more than one of each. 4: something else among the paper.
        if (shape != 1) map.set(DataComponents.MAP_ID, new MapId(1));
        g.set(4, map);
        if (shape == 2) g.set(8, ItemStack.EMPTY);
        if (shape == 3) for (ItemStack s : g) s.setCount(5);
        if (shape == 4) g.set(0, new ItemStack(Items.MAP));
        // The first stack with a number counts, also when it is paper.
        if (shape == 5) { g.get(0).set(DataComponents.MAP_ID, new MapId(1)); map.set(DataComponents.MAP_ID, new MapId(0)); }
        if (shape == 6) g.get(0).set(DataComponents.MAP_ID, new MapId(0));
        CraftingInput in = CraftingInput.of(3, 3, g);
        var hit = recipes.getRecipeFor(RecipeType.CRAFTING, in, level);
        if (hit.isPresent()) found++;
        lines++;
        out.println(scale + "\t" + locked + "\t" + join(g) + "\t" + (hit.isEmpty() ? "-\t" : hit.get().id().identifier() + "\t" + hex(hit.get().value().assemble(in))));
      }
    }
    System.err.println("done: " + lines + " grids, " + found + " make something");
  }
}
