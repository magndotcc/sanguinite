import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;

/** Makes cases for Answers.java out of recorded ones: `Mutate.java CASES OUT COUNT SEED MODE`. `versions` has the
 * data start at another of the versions the cases are from; `damage` breaks one or two values in it as well. */
class Mutate {
  static Random random;

  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    random = new Random(Long.parseLong(args[3]));
    boolean damage = args[4].equals("damage");
    Map<String, List<CompoundTag>> data = new TreeMap<>();
    Map<String, List<Integer>> versions = new TreeMap<>();
    for (String path : args[0].split(",")) {
      try (var lines = Files.lines(Path.of(path))) {
        lines.forEach(line -> {
          JsonObject input = JsonParser.parseString(line).getAsJsonObject().getAsJsonObject("input");
          if (!input.has("snbt")) return;
          String snbt = input.get("snbt").getAsString(), type = input.get("type").getAsString();
          if (snbt.length() > Integer.getInteger("most", 6000)) return;
          if (!type.startsWith(System.getProperty("type", ""))) return;
          try {
            CompoundTag tag = TagParser.parseCompoundFully(snbt);
            data.computeIfAbsent(type, k -> new ArrayList<>()).add(tag);
            int v = input.has("version") ? input.get("version").getAsInt() : NbtUtils.getDataVersion(tag, 1343);
            versions.computeIfAbsent(type, k -> new ArrayList<>()).add(v);
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        });
      }
    }
    List<String> types = new ArrayList<>(data.keySet()), out = new ArrayList<>();
    for (int i = 0; i < Integer.parseInt(args[2]); i++) {
      String type = types.get(i % types.size());
      CompoundTag tag = data.get(type).get(random.nextInt(data.get(type).size())).copy();
      List<Integer> froms = versions.get(type);
      if (!damage || random.nextInt(3) == 0) tag.putInt("DataVersion", froms.get(random.nextInt(froms.size())));
      if (damage) for (int n = 1 + random.nextInt(2); n > 0; n--) change(tag);
      JsonObject input = new JsonObject(), row = new JsonObject();
      input.addProperty("type", type);
      if (type.equals("chunk") && random.nextInt(4) == 0) input.addProperty("dimension", "minecraft:the_nether");
      if (type.equals("chunk") && random.nextInt(2) == 0) input.addProperty("generator", "minecraft:noise");
      input.addProperty("snbt", tag.toString());
      row.addProperty("id", args[4] + "-" + args[3] + "-" + i);
      row.add("input", input);
      out.add(row.toString());
    }
    Files.write(Path.of(args[1]), out);
    System.exit(0);
  }

  // One value somewhere in the data left out, made another kind of value or a hostile number, or put in twice.
  static void change(CompoundTag root) {
    List<Runnable> spots = new ArrayList<>();
    walk(root, 0, spots);
    if (!spots.isEmpty()) spots.get(random.nextInt(spots.size())).run();
  }

  static void walk(Tag tag, int depth, List<Runnable> spots) {
    if (tag instanceof CompoundTag c) {
      for (String key : List.copyOf(c.keySet())) {
        if (depth == 0 && key.equals("DataVersion")) continue;
        spots.add(() -> { if (random.nextInt(3) == 0) c.remove(key); else c.put(key, other(c.get(key))); });
        walk(c.get(key), depth + 1, spots);
      }
    } else if (tag instanceof ListTag l) {
      for (int i = 0; i < l.size(); i++) {
        int at = i;
        spots.add(() -> { if (random.nextInt(3) == 0) l.remove(at); else l.setTag(at, other(l.get(at))); });
        walk(l.get(i), depth + 1, spots);
      }
    }
  }

  static Tag other(Tag was) {
    ListTag list = new ListTag();
    int n = random.nextInt(14);
    if (n == 12) list.add(was.copy());
    CompoundTag map = new CompoundTag();
    if (n == 13) map.put("id", was.copy());
    return switch (n) {
      case 0 -> IntTag.valueOf(Integer.MAX_VALUE);
      case 1 -> IntTag.valueOf(Integer.MIN_VALUE);
      case 2 -> LongTag.valueOf(random.nextLong());
      case 3 -> DoubleTag.valueOf(Double.NaN);
      case 4 -> ByteTag.valueOf((byte) random.nextInt());
      case 5 -> StringTag.valueOf("");
      case 6 -> StringTag.valueOf("minecraft:\u00e9");
      case 7 -> StringTag.valueOf("{\"text\":\"a\",\"extra\":[]}");
      case 8 -> new IntArrayTag(new int[] {-1, 3, 70000});
      case 9 -> new ByteArrayTag(new byte[] {-1, 3});
      case 10 -> new LongArrayTag(new long[] {-1, 3});
      case 11 -> new CompoundTag();
      case 12 -> list;
      default -> map;
    };
  }
}
