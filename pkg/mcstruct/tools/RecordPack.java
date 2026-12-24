// Records what vanilla makes of tools/testpack, a data pack whose structures use what vanilla's own do not: chunks its
// structures are placed in (as record-bare.sh does), starts of `/place jigsaw`, and the pack itself with its
// templates, which are made here. Run it through record-bare.sh pack.

import com.google.gson.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pools.*;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

public class RecordPack {
  static final int[] SIZE_BASE = {7, 5, 7}, SIZE_WALL = {5, 4, 3};

  static ListTag ints(int... v) { ListTag l = new ListTag(); for (int i : v) l.add(IntTag.valueOf(i)); return l; }

  /** A template being written: its blocks by place, and their states as `NbtUtils.writeBlockState` has them. */
  static final class Maker {
    final List<BlockState> palette = new ArrayList<>(); final ListTag blocks = new ListTag(), entities = new ListTag(); final int[] size;
    Maker(int[] size) { this.size = size; }
    void put(int x, int y, int z, BlockState s, CompoundTag nbt) {
      if (!palette.contains(s)) palette.add(s);
      CompoundTag b = new CompoundTag(); b.put("pos", ints(x, y, z)); b.putInt("state", palette.indexOf(s));
      if (nbt != null) b.put("nbt", nbt);
      blocks.add(b);
    }
    void put(int x, int y, int z, Block b) { put(x, y, z, b.defaultBlockState(), null); }
    void jigsaw(int x, int y, int z, FrontAndTop to, String name, String target, String pool, String joint, String becomes, int placement, int selection) {
      CompoundTag n = new CompoundTag(); n.putString("id", "minecraft:jigsaw"); n.putString("name", name); n.putString("target", target); n.putString("pool", pool);
      if (!joint.isEmpty()) n.putString("joint", joint);
      n.putString("final_state", becomes); n.putInt("placement_priority", placement); n.putInt("selection_priority", selection);
      put(x, y, z, Blocks.JIGSAW.defaultBlockState().setValue(JigsawBlock.ORIENTATION, to), n);
    }
    CompoundTag tag() {
      CompoundTag t = new CompoundTag(); t.put("size", ints(size)); t.put("blocks", blocks); t.put("entities", entities);
      ListTag p = new ListTag(); for (BlockState s : palette) p.add(NbtUtils.writeBlockState(s)); t.put("palette", p);
      return NbtUtils.addCurrentDataVersion(t);
    }
    /** The same with a second palette, where jigsaws face elsewhere or are none. */
    CompoundTag twoPalettes() {
      CompoundTag t = tag(); ListTag first = t.getListOrEmpty("palette"), second = new ListTag(), both = new ListTag();
      for (BlockState s : palette) {
        BlockState to = !s.is(Blocks.JIGSAW) ? s.is(Blocks.GLASS) ? Blocks.IRON_BLOCK.defaultBlockState() : s : switch (s.getValue(JigsawBlock.ORIENTATION)) {
          case SOUTH_UP -> s.setValue(JigsawBlock.ORIENTATION, FrontAndTop.EAST_UP); case UP_EAST -> Blocks.EMERALD_BLOCK.defaultBlockState(); default -> s; };
        second.add(NbtUtils.writeBlockState(to));
      }
      both.add(first.copy()); both.add(second); t.remove("palette"); t.put("palettes", both); return t;
    }
  }

  /** A block entity's data as the game saves it, but for its place. */
  static CompoundTag data(BlockState s) {
    BlockEntity e = ((EntityBlock) s.getBlock()).newBlockEntity(BlockPos.ZERO, s);
    CompoundTag t = e.saveWithFullMetadata(GenStruct.access); t.remove("x"); t.remove("y"); t.remove("z"); return t;
  }

  static CompoundTag base() {
    Maker m = new Maker(SIZE_BASE);
    for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
      m.put(x, 0, z, (x + z) % 3 == 0 ? Blocks.COBBLESTONE : Blocks.STONE_BRICKS);
      boolean edge = x == 0 || z == 0 || x == 6 || z == 6;
      for (int y = 1; y < 4; y++) if (edge && !(x == 3 || z == 3)) m.put(x, y, z, y == 2 ? Blocks.OAK_PLANKS : Blocks.STONE_BRICKS); else if (!edge && !(x == 3 && z == 3)) {
        Block b = y > 1 ? Blocks.AIR : x == 1 && z == 1 ? Blocks.CHEST : x == 5 && z == 5 ? Blocks.BARREL : x == 1 && z == 5 ? Blocks.SAND : x == 5 && z == 1 ? Blocks.GRAVEL : x == 2 ? Blocks.IRON_BLOCK : Blocks.AIR;
        BlockState s = b.defaultBlockState();
        CompoundTag n = null;
        if (b == Blocks.CHEST || b == Blocks.BARREL) { n = data(s); if (b == Blocks.BARREL) n.putString("CustomName", "\"full\""); }
        m.put(x, y, z, s, n);
      }
      m.put(x, 4, z, (x == 3 && z == 3 || !edge ? Blocks.STONE_BRICK_SLAB : Blocks.STONE_BRICK_STAIRS));
    }
    m.blocks.removeIf(b -> { ListTag p = ((CompoundTag) b).getListOrEmpty("pos"); return p.getIntOr(0, 0) == 3 && p.getIntOr(1, 0) == 0 && p.getIntOr(2, 0) == 3 || p.getIntOr(1, 0) == 4 && p.getIntOr(0, 0) == 3 && p.getIntOr(2, 0) == 3; });
    m.jigsaw(3, 0, 3, FrontAndTop.DOWN_NORTH, "own:foot", "own:none", "minecraft:empty", "", "minecraft:oak_stairs[facing=east,half=top]", 0, 0);
    m.jigsaw(3, 4, 3, FrontAndTop.UP_EAST, "own:roof", "own:foot2", "own:top", "aligned", "minecraft:gold_block{}", 5, 2);
    FrontAndTop[] out = {FrontAndTop.NORTH_UP, FrontAndTop.SOUTH_UP, FrontAndTop.WEST_UP, FrontAndTop.EAST_UP}; int[][] at = {{3, 1, 0}, {3, 1, 6}, {0, 1, 3}, {6, 1, 3}};
    for (int i = 0; i < 4; i++) m.jigsaw(at[i][0], at[i][1], at[i][2], out[i], "own:side", "own:in", "own:walls", i == 0 ? "rollable" : "", i == 1 ? "no such block" : i == 2 ? "structure_void" : "minecraft:torch", i, 3 - i);
    return m.tag();
  }

  static CompoundTag wall() {
    Maker m = new Maker(SIZE_WALL);
    for (int x = 0; x < 5; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 3; z++) {
      if (z == 0 && y == 1 && x == 2 || z == 2 && y == 1 && x == 2 || y == 0 && x == 0 && z == 1) continue;
      m.put(x, y, z, (x * 5 + y * 3 + z * 7) % 6 == 0 ? Blocks.STONE_BRICK_STAIRS : z == 1 && y > 0 ? Blocks.GLASS : y == 3 ? Blocks.STONE_BRICK_WALL : (x + y) % 2 == 0 ? Blocks.COBBLESTONE : Blocks.STONE_BRICKS);
    }
    m.put(2, 4, 1, Blocks.LANTERN); // Above its size.
    m.jigsaw(2, 1, 0, FrontAndTop.NORTH_UP, "own:in", "own:side", "own:walls", "", "minecraft:cobblestone", 0, 1);
    m.jigsaw(2, 1, 2, FrontAndTop.SOUTH_UP, "own:side", "own:in", "own:walls", "", "minecraft:oak_fence", 2, 0);
    m.jigsaw(0, 0, 1, FrontAndTop.DOWN_SOUTH, "own:foot2", "own:roof", "own:walls", "", "minecraft:cobblestone", 0, 0);
    return m.tag();
  }

  /** Its two palettes don't have the same jigsaws. */
  static CompoundTag two() {
    Maker m = new Maker(new int[] {5, 3, 5});
    for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int y = 0; y < 3; y++) if (!(y == 1 && (x == 2 && (z == 0 || z == 4) || x == 4 && z == 2) || y == 2 && x == 2 && z == 2)) m.put(x, y, z, y == 0 ? Blocks.COBBLESTONE : y == 1 ? Blocks.GLASS : Blocks.STONE_BRICK_SLAB);
    m.jigsaw(2, 1, 0, FrontAndTop.NORTH_UP, "own:in", "own:side", "own:walls", "", "minecraft:cobblestone", 0, 1);
    m.jigsaw(2, 1, 4, FrontAndTop.SOUTH_UP, "own:side", "own:in", "own:walls_b", "", "minecraft:oak_fence", 2, 0);
    m.jigsaw(4, 1, 2, FrontAndTop.SOUTH_UP, "own:side", "own:in", "own:walls_a", "rollable", "minecraft:gold_block", 1, 3);
    m.jigsaw(2, 2, 2, FrontAndTop.UP_EAST, "own:roof", "own:foot2", "own:walls_a", "aligned", "minecraft:diamond_block", 0, 2);
    return m.twoPalettes();
  }

  static void write(DataOutputStream o, String s) throws IOException { byte[] b = s.getBytes(StandardCharsets.UTF_8); o.writeInt(b.length); o.write(b); }

  /** The pack as one file: its JSON files and its templates, unpacked. */
  static void save(Path pack, Map<String, CompoundTag> templates, Path out) throws IOException {
    try (DataOutputStream o = RecordQueries.open(out)) {
      List<Path> files; try (Stream<Path> s = Files.walk(pack)) { files = s.filter(p -> p.toString().endsWith(".json")).sorted().toList(); }
      o.writeInt(files.size());
      for (Path p : files) {
        String name = pack.relativize(p).toString(), space = name.substring(0, name.indexOf('/')), rest = name.substring(space.length() + 1, name.length() - 5);
        boolean tag = rest.startsWith("tags/"); int cut = tag ? 4 : rest.indexOf('/', "worldgen/".length());
        write(o, rest.substring(0, cut)); write(o, space + ":" + rest.substring(cut + 1)); write(o, Files.readString(p));
      }
      o.writeInt(templates.size());
      for (Map.Entry<String, CompoundTag> e : templates.entrySet()) {
        write(o, e.getKey()); ByteArrayOutputStream b = new ByteArrayOutputStream(); NbtIo.write(e.getValue(), (DataOutput) new DataOutputStream(b)); o.writeInt(b.size()); b.writeTo(o);
      }
    }
  }

  /** Makes the folder `data` that holds pack and templates, for the class path, and gives it to GenStruct. */
  static void prepare(Path source, Path data, Path out) throws Exception {
    try (Stream<Path> s = Files.walk(source)) { for (Path p : (Iterable<Path>) s::iterator) { Path to = data.resolve("data").resolve(source.relativize(p).toString()); if (Files.isDirectory(p)) Files.createDirectories(to); else Files.copy(p, to, StandardCopyOption.REPLACE_EXISTING); } }
    GenStruct.extra = data;
    RecordQueries.start();
    // The probe keeps registries of its own.
    Field f = Class.forName("calcite.rig.vanilla.RegistriesProbe").getDeclaredField("layers"); f.setAccessible(true); f.set(null, GenStruct.layers);
    Map<String, CompoundTag> templates = new TreeMap<>(Map.of("own:base", base(), "own:wall", wall(), "own:two", two()));
    Files.createDirectories(data.resolve("data/own/structure"));
    for (Map.Entry<String, CompoundTag> e : templates.entrySet()) NbtIo.writeCompressed(e.getValue(), data.resolve("data/own/structure/" + e.getKey().substring(4) + ".nbt"));
    save(source, templates, out.resolve("pack.bin"));
  }

  static void choose(List<JsonObject> cases, String settings, int low, int height, String biome, long seed, String structure, int starts, int most) throws Exception {
    JsonObject in = RecordQueries.input(Long.toString(seed), "minecraft:" + settings, low, height, "{\"type\":\"minecraft:fixed\",\"biome\":\"minecraft:" + biome + "\"}");
    RecordQueries.World w = new RecordQueries.World(in);
    Structure s = RecordQueries.registry.getValue(Identifier.parse("own:" + structure));
    int found = 0, n = 0;
    search: for (int r = 0; r < 60; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z += Math.abs(x) == r ? 1 : Math.max(1, 2 * r)) {
      StructureStart start = ((ProtoChunk) w.level.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS)).getStartForStructure(s);
      if (start == null) continue;
      Set<Long> done = new LinkedHashSet<>();
      for (StructurePiece p : start.getPieces()) { BoundingBox b = p.getBoundingBox(); done.add(ChunkPos.pack(b.getCenter().getX() >> 4, b.getCenter().getZ() >> 4)); }
      int k = 0;
      for (long c : done) { if (k++ == most) break; cases.add(kase(in, structure + "-" + (settings.equals("nether") ? settings : biome) + "-" + n++, ChunkPos.getX(c), ChunkPos.getZ(c))); }
      RecordBare.note(structure + " in " + biome + ": " + start.getPieces().size() + " pieces at " + x + " " + z);
      if (++found == starts) break search;
    }
    RecordBare.note(structure + " in " + biome + ": " + found + " starts, " + n + " chunks");
  }

  static JsonObject kase(JsonObject world, String id, int x, int z) {
    JsonObject in = world.deepCopy(); in.add("ops", JsonParser.parseString("[[\"structured\"," + x + "," + z + "]]"));
    JsonObject c = new JsonObject(); c.addProperty("id", id); c.add("input", in); return c;
  }

  /** `JigsawPlacement.generateJigsaw` up to the pieces, for vanilla's pools and the pack's. */
  static void jigsaws(Path out) throws Exception {
    String[][] wanted = {{"own:base", "own:foot"}, {"own:base", "own:side"}, {"own:base", "own:nothing"}, {"own:walls_a", "own:in"}, {"own:walls_b", "own:in"}, {"own:walls_b", "own:side"}, {"own:walls_b", "own:roof"}, {"own:corner", "own:side"}, {"minecraft:empty", "minecraft:empty"},
        {"minecraft:village/plains/town_centers", "minecraft:bottom"}, {"minecraft:village/plains/streets", "minecraft:street"}, {"minecraft:bastion/starts", "minecraft:empty"}, {"minecraft:trial_chambers/corridor", "minecraft:trial_chambers/corridor"},
        {"minecraft:ancient_city/city_center", "minecraft:city_anchor"}, {"minecraft:pillager_outpost/base_plates", "minecraft:bottom_opening"}, {"minecraft:trail_ruins/tower", "minecraft:trail_ruins/tower"}};
    JsonObject in = RecordQueries.input("-77", "minecraft:overworld", -64, 384, "{\"type\":\"minecraft:fixed\",\"biome\":\"minecraft:the_void\"}");
    RecordQueries.World w = new RecordQueries.World(in);
    Registry<StructureTemplatePool> pools = GenStruct.access.lookupOrThrow(Registries.TEMPLATE_POOL);
    int count = 0, made = 0; ByteArrayOutputStream all = new ByteArrayOutputStream(); DataOutputStream o = new DataOutputStream(all);
    for (String[] v : wanted) for (int depth : new int[] {1, 3, 20}) for (int[] p : new int[][] {{5, 70, 9}, {-1000, -20, 333}, {48, 318, -16}, {-7, 0, -7}}) {
      BlockPos at = new BlockPos(p[0], p[1], p[2]);
      Structure.GenerationContext c = new Structure.GenerationContext(GenStruct.access, w.generator, w.generator.getBiomeSource(), w.random.createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED), w.random,
          RecordQueries.templates, w.seed, ChunkPos.containing(at), w.heights, b -> true);
      Optional<Structure.GenerationStub> stub = JigsawPlacement.addPieces(c, pools.getOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL, Identifier.parse(v[0]))), Optional.of(Identifier.parse(v[1])), depth, at, false, Optional.empty(),
          new JigsawStructure.MaxDistance(128), PoolAliasLookup.EMPTY, JigsawStructure.DEFAULT_DIMENSION_PADDING, JigsawStructure.DEFAULT_LIQUID_SETTINGS);
      write(o, v[0]); write(o, v[1]); o.writeInt(depth); for (int q : p) o.writeInt(q);
      List<StructurePiece> pieces = stub.isPresent() ? stub.get().getPiecesBuilder().build().pieces() : List.of();
      o.writeInt(stub.isPresent() ? pieces.size() : -1);
      for (StructurePiece piece : pieces) { BoundingBox b = piece.getBoundingBox(); for (int q : new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(), piece.getRotation().ordinal()}) o.writeInt(q); }
      count++; if (stub.isPresent()) made++;
    }
    try (DataOutputStream f = RecordQueries.open(out)) { f.writeInt(count); all.writeTo(f); }
    RecordBare.note("jigsaws " + count + ", " + made + " made");
  }

  static void cases(List<JsonObject> cases) throws Exception {
    for (String s : new String[] {"tower", "heap", "cave", "edge", "home"}) choose(cases, "overworld", -64, 384, "plains", 41, s, s.equals("home") ? 1 : 5, 4);
    choose(cases, "overworld", -64, 384, "deep_ocean", 42, "tower", 3, 3);
    choose(cases, "overworld", -64, 384, "deep_ocean", 42, "home", 1, 3);
    choose(cases, "overworld", -64, 384, "desert", 43, "heap", 3, 3);
    choose(cases, "nether", 0, 256, "plains", 44, "edge", 3, 3);
    choose(cases, "nether", 0, 256, "plains", 44, "cave", 3, 3);
  }
}
