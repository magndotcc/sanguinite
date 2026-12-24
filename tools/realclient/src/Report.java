import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What was seen and what was wrong. Equal problems are counted, the first one is kept with its packet. */
final class Report {
  /** ERROR: a real client disconnects, logs an error or shows a wrong world. ODD: it copes, but vanilla never sends this. */
  enum Level { ERROR, ODD }

  static final class Finding {
    Level level;
    String where;
    String kind;
    String detail;
    String packet;
    int count;
  }

  static final class Seen {
    int count;
    long bytes;
    int same;
    int reordered;
  }

  final Map<String, Finding> findings = new LinkedHashMap<>();
  final Map<String, Seen> seen = new TreeMap<>();
  final List<String> passed = new ArrayList<>();
  String scenario = "";

  void add(Level level, String where, String kind, String detail, byte[] packet) {
    Finding f = findings.get(where + "|" + kind);
    if (f == null) {
      f = new Finding();
      f.level = level;
      f.where = where;
      f.kind = kind;
      f.detail = "[" + scenario + "] " + detail;
      f.packet = packet == null ? "" : hex(packet);
      findings.put(where + "|" + kind, f);
    }
    f.count++;
  }

  static String hex(byte[] b) {
    int n = Math.min(b.length, 600);
    return HexFormat.of().formatHex(b, 0, n) + (n < b.length ? "... (" + b.length + " bytes)" : "");
  }

  /** Every finding with its details, to tell new ones from those a session has anyway. */
  java.util.Set<String> keys() {
    java.util.Set<String> k = new java.util.HashSet<>();
    findings.forEach((n, f) -> k.add(n + "|" + f.detail));
    return k;
  }

  int errors() {
    int n = 0;
    for (Finding f : findings.values()) if (f.level == Level.ERROR) n++;
    return n;
  }

  String text() {
    StringBuilder s = new StringBuilder();
    for (Level l : Level.values()) {
      for (Finding f : findings.values()) {
        if (f.level != l) continue;
        s.append(l).append(' ').append(f.where).append(": ").append(f.kind).append(" (").append(f.count).append("x)\n");
        s.append("    first: ").append(f.detail).append('\n');
        if (!f.packet.isEmpty()) s.append("    packet: ").append(f.packet).append('\n');
      }
    }
    return s.toString();
  }

  String packets() {
    StringBuilder s = new StringBuilder();
    seen.forEach((k, v) -> s.append(String.format("%-52s %7d packets %10d bytes %7d same bytes %6d same, other order%n", k, v.count, v.bytes, v.same, v.reordered)));
    return s.toString();
  }
}
