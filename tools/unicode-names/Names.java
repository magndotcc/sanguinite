import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Names.java names OUT: every code point with a name, `hex \t name`.
 *  Names.java cases OUT: what `Character.codePointOf` answers, `text \t hex` (`-` for no such name): every
 *  name, and names with a few characters changed. */
public class Names {
  static String find(String s) {
    try { return Integer.toHexString(Character.codePointOf(s)); } catch (IllegalArgumentException e) { return "-"; }
  }
  public static void main(String[] a) throws IOException {
    if (Runtime.version().feature() != 25) throw new IllegalStateException("Minecraft 26.4.1 runs on Java 25");
    Random r = new Random(1);
    String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcz0123456789 -";
    try (BufferedWriter w = Files.newBufferedWriter(Path.of(a[1]), StandardCharsets.UTF_8)) {
      for (int c = 0; c <= Character.MAX_CODE_POINT; c++) {
        String name = Character.getName(c);
        if (name == null) continue;
        if (a[0].equals("names")) { w.write(Integer.toHexString(c) + "\t" + name + "\n"); continue; }
        w.write(name + "\t" + find(name) + "\n");
        // One wrong or oddly written name for each real one, fewer for the ideographs.
        if (c > 0x3400 && c < 0xF900 || c > 0x20000 && c < 0xE0000 || c > 0xF0000) { if (r.nextInt(20) > 0) continue; }
        StringBuilder b = new StringBuilder(name);
        for (int n = 1 + r.nextInt(2); n > 0; n--) {
          int i = r.nextInt(b.length() + 1);
          switch (r.nextInt(6)) {
            case 0 -> b.insert(i, chars.charAt(r.nextInt(chars.length())));
            case 1 -> { if (i < b.length()) b.deleteCharAt(i); }
            case 2 -> { if (i < b.length()) b.setCharAt(i, chars.charAt(r.nextInt(chars.length()))); }
            case 3 -> { if (i < b.length()) b.setCharAt(i, Character.toLowerCase(b.charAt(i))); }
            case 4 -> { if (b.lastIndexOf(" ") > 0) b.setLength(b.lastIndexOf(" ")); }
            default -> b.insert(r.nextBoolean() ? 0 : b.length(), " ");
          }
          if (b.isEmpty()) b.append("A");
        }
        w.write(b + "\t" + find(b.toString()) + "\n");
      }
    }
  }
}
