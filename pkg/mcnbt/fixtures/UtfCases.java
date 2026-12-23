import java.io.*; import java.nio.file.*; import java.util.*;
/** Run: java UtfCases.java OUT.tsv 40000 SEED
 * What `DataInputStream.readUTF` makes of byte strings, and what `writeUTF` writes for the result:
 * `bytes \t units | err \t bytes written`, all in hex. Every string of one byte and every lead byte
 * with a choice of second bytes, then random ones. */
public class UtfCases {
  static final int[] B = {0, 1, 0x41, 0x7F, 0x80, 0x81, 0x9F, 0xA0, 0xB0, 0xBF, 0xC0, 0xC1, 0xC2, 0xDF, 0xE0, 0xE1, 0xED, 0xEE, 0xEF, 0xF0, 0xF4, 0xF8, 0xFF};
  static String hex(byte[] b) { return HexFormat.of().formatHex(b); }
  static void put(Writer w, byte[] b) throws IOException {
    byte[] framed = new byte[b.length + 2]; framed[0] = (byte) (b.length >> 8); framed[1] = (byte) b.length; System.arraycopy(b, 0, framed, 2, b.length);
    String units, back = "";
    try {
      String s = new DataInputStream(new ByteArrayInputStream(framed)).readUTF();
      StringBuilder u = new StringBuilder(); for (char c : s.toCharArray()) u.append(String.format("%04x", (int) c)); units = u.toString();
      ByteArrayOutputStream o = new ByteArrayOutputStream(); new DataOutputStream(o).writeUTF(s); back = hex(o.toByteArray()).substring(4);
    } catch (UTFDataFormatException e) { units = "err"; }
    w.write(hex(b) + "\t" + units + "\t" + back + "\n");
  }
  public static void main(String[] a) throws Exception {
    Random r = new Random(Long.parseLong(a[2])); int n = Integer.parseInt(a[1]);
    try (Writer w = Files.newBufferedWriter(Path.of(a[0]))) {
      for (int x = 0; x < 256; x++) { put(w, new byte[]{(byte) x}); for (int y : B) put(w, new byte[]{(byte) x, (byte) y}); }
      for (int x : B) for (int y : B) for (int z : B) put(w, new byte[]{(byte) x, (byte) y, (byte) z});
      for (int i = 0; i < n; i++) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int k = 1 + r.nextInt(6); k > 0; k--) switch (r.nextInt(5)) {
          case 0 -> o.write(r.nextInt(128));
          case 1 -> { o.write(0xC0 + r.nextInt(32)); o.write(0x80 + r.nextInt(64)); }
          case 2 -> { o.write(0xE0 + r.nextInt(16)); o.write(0x80 + r.nextInt(64)); o.write(0x80 + r.nextInt(64)); }
          case 3 -> { o.write(0xED); o.write(0xA0 + r.nextInt(32)); o.write(0x80 + r.nextInt(64)); }
          default -> { if (r.nextInt(4) == 0) o.write(B[r.nextInt(B.length)]); else { o.write(0xED); o.write(0xA0 + r.nextInt(16)); o.write(0x80 + r.nextInt(64)); o.write(0xED); o.write(0xB0 + r.nextInt(16)); o.write(0x80 + r.nextInt(64)); } }
        }
        put(w, o.toByteArray());
      }
    }
  }
}
