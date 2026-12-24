// Records chunks that vanilla's own classes place structures in, without any feature, for the tests:
// the goldens' `structured` cases (`cases`), and chunks chosen for the mobs that those lack (`mobs`).
// or a data pack's (`pack`, RecordPack.java). Run it through record-bare.sh, which gives it Calcite's `features` probe (MIT) with features off.

import com.google.gson.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.Deflater;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

public class RecordBare {
  static PrintWriter log;
  /** The server takes stdout for its log. */
  static synchronized void note(String s) { log.println(s); log.flush(); }

  static void save(Path dir, JsonObject c, byte[] out) throws IOException {
    byte[] input = c.toString().getBytes(StandardCharsets.UTF_8);
    Deflater d = new Deflater(9); d.setInput(out); d.finish();
    ByteArrayOutputStream z = new ByteArrayOutputStream(); byte[] b = new byte[65536];
    while (!d.finished()) z.write(b, 0, d.deflate(b));
    ByteArrayOutputStream f = new ByteArrayOutputStream(); DataOutputStream o = new DataOutputStream(f);
    o.writeInt(input.length); o.write(input); o.writeInt(out.length); z.writeTo(o);
    Files.write(dir.resolve(c.get("id").getAsString().replace("structured-", "") + ".bin"), f.toByteArray());
  }

  /** What a piece can bring to life: its templates' entities and markers. */
  static void contents(Tag piece, Set<String> out) {
    if (piece instanceof ListTag l) for (Tag t : l) contents(t, out);
    if (!(piece instanceof CompoundTag c)) return;
    for (String key : c.keySet()) {
      if (key.equals("processors") || key.equals("junctions")) continue;
      if ((key.equals("location") || key.equals("Template")) && c.get(key) instanceof StringTag) {
        String name = c.getStringOr(key, "");
        if (c.getStringOr("id", "").equals("minecraft:wmp")) name = "woodland_mansion/" + name;
        CompoundTag t = RecordQueries.templates.getOrEmpty(Identifier.parse(name)).save(new CompoundTag());
        for (Tag e : t.getListOrEmpty("entities")) out.add(((CompoundTag) e).getCompoundOrEmpty("nbt").getStringOr("id", "") + (((CompoundTag) e).getCompoundOrEmpty("nbt").getIntOr("Age", 0) < 0 ? "-young" : ""));
        for (Tag e : t.getListOrEmpty("blocks")) { String mark = ((CompoundTag) e).getCompoundOrEmpty("nbt").getStringOr("metadata", ""); if (!mark.isEmpty() && !mark.startsWith("Chest")) out.add("marker " + mark); }
      } else contents(c.get(key), out);
    }
  }

  static void choose(List<JsonObject> cases, String structure, String settings, int low, int height, String biome, long seed, int starts, int each, String only) throws Exception {
    JsonObject in = RecordQueries.input(Long.toString(seed), "minecraft:" + settings, low, height, "{\"type\":\"minecraft:fixed\",\"biome\":\"minecraft:" + biome + "\"}");
    RecordQueries.World w = new RecordQueries.World(in);
    Structure s = RecordQueries.registry.getValue(Identifier.parse("minecraft:" + structure));
    Map<String, Integer> had = new TreeMap<>(); int found = 0, n = 0;
    search: for (int r = 0; r < 700; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z += Math.abs(x) == r ? 1 : Math.max(1, 2 * r)) {
      boolean may = false;
      for (var p : w.state.getPlacementsForStructure(RecordQueries.registry.wrapAsHolder(s))) may |= p.isStructureChunk(w.state, x, z);
      if (!may) continue;
      StructureStart start = ((ProtoChunk) w.level.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS)).getStartForStructure(s);
      if (start == null) continue;
      Set<Long> done = new HashSet<>();
      for (StructurePiece p : start.getPieces()) {
        Set<String> kinds = new TreeSet<>(); contents(p.createTag(RecordQueries.context), kinds); kinds.removeIf(k -> !k.contains(only));
        BoundingBox b = p.getBoundingBox();
        if (structure.equals("monument")) for (int k = 0; k < 16; k++) at(cases, in, structure, n++, (b.minX() >> 4) + k % 4, (b.minZ() >> 4) + k / 4);
        boolean fresh = false;
        for (String k : kinds) fresh |= had.getOrDefault(k, 0) < each;
        long key = ChunkPos.pack(b.getCenter().getX() >> 4, b.getCenter().getZ() >> 4);
        if (!fresh || !done.add(key)) continue;
        for (String k : kinds) had.merge(k, 1, Integer::sum);
        at(cases, in, structure, n++, b.getCenter().getX() >> 4, b.getCenter().getZ() >> 4);
      }
      if (++found == starts) break search;
    }
    note(structure + " " + n + " " + had);
  }
  static void at(List<JsonObject> cases, JsonObject world, String structure, int n, int x, int z) {
    JsonObject in = world.deepCopy(); in.add("ops", JsonParser.parseString("[[\"structured\"," + x + "," + z + "]]"));
    JsonObject c = new JsonObject(); c.addProperty("id", "mobs-" + structure + "-" + (cases.size() + 1)); c.add("input", in); cases.add(c);
  }

  public static void main(String[] a) throws Exception {
    Path dir = Path.of(a[2]); Files.createDirectories(dir);
    log = new PrintWriter(new FileWriter(dir.resolve("record.log").toFile()));
    List<JsonObject> cases = new ArrayList<>();
    if (a[0].equals("pack")) {
      RecordPack.prepare(Path.of(a[1]), Path.of(a[3]), dir);
      RecordPack.jigsaws(dir.resolve("jigsaws.bin"));
      RecordPack.cases(cases);
    } else RecordQueries.start();
    if (a[0].equals("pack")) {
    } else if (a[0].equals("cases")) {
      try (BufferedReader r = Files.newBufferedReader(Path.of(a[1], "features.jsonl"))) {
        for (String l; (l = r.readLine()) != null;) {
          if (!l.substring(0, Math.min(60, l.length())).contains("structured-")) continue;
          JsonObject j = JsonParser.parseString(l).getAsJsonObject(), c = new JsonObject();
          c.add("id", j.get("id")); c.add("input", j.get("input")); cases.add(c);
        }
      }
    } else {
      choose(cases, "mansion", "overworld", -64, 384, "dark_forest", 77, 5, 2, "");
      choose(cases, "monument", "overworld", -64, 384, "deep_ocean", 5, 1, 1, "");
      choose(cases, "igloo", "overworld", -64, 384, "snowy_plains", 12, 9, 3, "");
      for (String[] v : new String[][] {{"village_plains", "plains"}, {"village_desert", "desert"}, {"village_savanna", "savanna"}, {"village_snowy", "snowy_plains"}, {"village_taiga", "taiga"}})
        choose(cases, v[0], "overworld", -64, 384, v[1], 31, 12, 2, "");
      choose(cases, "ocean_ruin_cold", "overworld", -64, 384, "cold_ocean", 3, 60, 14, "drowned");
      choose(cases, "ocean_ruin_warm", "overworld", -64, 384, "warm_ocean", 4, 60, 8, "drowned");
      choose(cases, "village_plains", "overworld", -64, 384, "plains", 32, 200, 8, "zombie");
      choose(cases, "village_taiga", "overworld", -64, 384, "taiga", 33, 200, 8, "zombie");
      choose(cases, "pillager_outpost", "overworld", -64, 384, "plains", 8, 8, 2, "");
      choose(cases, "bastion_remnant", "nether", 0, 256, "crimson_forest", 8, 4, 2, "");
    }
    // The probe's class is not public.
    Class<?> kind = Class.forName("calcite.rig.vanilla.FeaturesProbe");
    Constructor<?> make = kind.getDeclaredConstructor(); make.setAccessible(true);
    Object probe = make.newInstance();
    Method run = kind.getDeclaredMethod("run", JsonObject.class, List.class); run.setAccessible(true);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    int[] ok = {0};
    for (JsonObject c : cases) pool.submit(() -> {
      try {
        Object r = run.invoke(probe, c.getAsJsonObject("input"), new ArrayList<byte[]>());
        byte[] out = null;
        for (RecordComponent q : r.getClass().getRecordComponents()) {
          q.getAccessor().setAccessible(true);
          Object v = q.getAccessor().invoke(r);
          if (v instanceof List<?> l && !l.isEmpty() && l.get(0) instanceof byte[] x) out = x;
          if (v instanceof byte[][] x && x.length > 0) out = x[0];
        }
        if (out == null) throw new IllegalStateException(r.toString());
        save(dir, c, out);
        synchronized (ok) { ok[0]++; }
      } catch (Throwable t) { note("failed " + c.get("id") + " " + (t.getCause() == null ? t : t.getCause())); }
    });
    pool.shutdown(); pool.awaitTermination(1, TimeUnit.HOURS);
    note(ok[0] + " of " + cases.size() + " recorded");
    System.exit(ok[0] == cases.size() ? 0 : 1);
  }
}
