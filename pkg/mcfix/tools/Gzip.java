import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;

/** Damages gzipped NBT files, cut short, with a byte changed in the gzip stream or in the NBT inside it, and writes
 * each with what vanilla 26.4.1's `NbtIo.readCompressed` throws, or an empty text where it reads:
 * `java -cp ... Gzip.java OUT`. */
class Gzip {
  static final List<String> rows = new ArrayList<>();

  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    Random random = new Random(5141);
    for (int size : new int[] {0, 40, 3000, 9000}) {
      ByteArrayOutputStream raw = new ByteArrayOutputStream();
      NbtIo.write(sample(random, size), new DataOutputStream(raw));
      byte[] nbt = raw.toByteArray();
      byte[] whole = gzip(nbt);
      add("whole-" + size, whole);
      int most = size > 100 ? 14 : 60;
      for (int i = 0; i < most; i++) {
        int at = i < most / 3 ? i * 2 : random.nextInt(whole.length);
        add("cut-" + size + "-" + at, Arrays.copyOf(whole, Math.min(at, whole.length)));
        byte[] changed = whole.clone();
        int where = random.nextInt(whole.length);
        changed[where] ^= (byte) (1 << random.nextInt(8));
        add("changed-" + size + "-" + where, changed);
        if (size > 100) continue;
        byte[] inside = nbt.clone();
        int which = random.nextInt(nbt.length);
        inside[which] = (byte) random.nextInt(random.nextBoolean() ? 16 : 256);
        add("nbt-" + size + "-" + i + "-" + which, gzip(inside));
        add("short-" + size + "-" + i, gzip(Arrays.copyOf(nbt, i)));
      }
    }
    Files.write(Path.of(args[0]), rows);
    System.exit(0);
  }

  static CompoundTag sample(Random random, int size) {
    CompoundTag data = new CompoundTag();
    data.putInt("DataVersion", 3000);
    data.putString("LevelName", "World");
    ListTag list = new ListTag();
    for (int i = 0; i < 3; i++) { CompoundTag c = new CompoundTag(); c.putLong("l", i); list.add(c); }
    data.put("list", list);
    data.putLongArray("longs", new long[] {1, 2, 3});
    int[] ints = new int[size];
    for (int i = 0; i < size; i++) ints[i] = random.nextInt();
    data.putIntArray("ints", ints);
    CompoundTag root = new CompoundTag();
    root.put("Data", data);
    return root;
  }

  static byte[] gzip(byte[] b) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (GZIPOutputStream z = new GZIPOutputStream(out)) { z.write(b); }
    return out.toByteArray();
  }

  static void add(String id, byte[] file) {
    String threw = "";
    try {
      NbtIo.readCompressed(new ByteArrayInputStream(file), NbtAccounter.unlimitedHeap());
    } catch (Throwable e) {
      threw = e.toString();
    }
    JsonObject row = new JsonObject();
    row.addProperty("id", id);
    row.addProperty("file", Base64.getEncoder().encodeToString(file));
    row.addProperty("threw", threw);
    rows.add(row.toString());
  }
}
