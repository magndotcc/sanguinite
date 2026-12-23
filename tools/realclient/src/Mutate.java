import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/** Plays a recorded session again and changes single bytes, to show that the client would have noticed. */
final class Mutate {
  static final class Count {
    int tried;
    int noticed;
    final List<String> missed = new ArrayList<>();
  }

  /**
   * Plays the recording. Before a packet is taken as it was, copies of it with one byte changed are given to the client,
   * and what it says about them is counted and forgotten. A change that only another server could judge (a coordinate,
   * a time) can't be noticed; those are listed by the place in the packet.
   */
  static Map<String, Count> play(List<Client.Frame> session, String name, boolean knowsPack, int perType) {
    Map<String, List<Integer>> places = new LinkedHashMap<>();
    Client first = new Client(name, new Report());
    first.knowsPack = knowsPack;
    for (int i = 0; i < session.size(); i++) {
      String before = first.state + " " + Client.firstVarInt(session.get(i).bytes());
      first.receive(session.get(i).bytes());
      places.computeIfAbsent(before, k -> new ArrayList<>()).add(i);
    }
    if (!first.report.findings.isEmpty()) throw new IllegalStateException("the recording itself has findings:\n" + first.report.text());
    Random r = new Random(5);
    Map<Integer, Integer> tries = new TreeMap<>();
    places.forEach((k, v) -> {
      for (int i = 0; i < perType; i++) tries.merge(v.get(r.nextInt(v.size())), 1, Integer::sum);
    });
    Map<String, Count> out = new TreeMap<>();
    Report real = new Report();
    Client c = new Client(name, real);
    c.knowsPack = knowsPack;
    for (int i = 0; i < session.size(); i++) {
      byte[] raw = session.get(i).bytes();
      int n = tries.getOrDefault(i, 0);
      if (n > 0 && c.canProbe(raw)) {
        String type = c.typeOf(raw);
        Count k = out.computeIfAbsent(type, x -> new Count());
        for (int j = 0; j < n; j++) {
          byte[] bad = raw.clone();
          int at = r.nextInt(raw.length);
          bad[at] ^= (byte) (1 + r.nextInt(255));
          k.tried++;
          if (c.probe(bad)) k.noticed++;
          else if (k.missed.size() < 8) k.missed.add(at + "/" + raw.length);
        }
      }
      c.receive(raw);
    }
    return out;
  }

  /** The configuration once more for each change: the registries are built only at its end. */
  static Map<String, Count> configuration(List<Client.Frame> session, String name, boolean knowsPack, int perType) {
    Map<String, List<Integer>> places = new TreeMap<>();
    Client first = new Client(name, new Report());
    first.knowsPack = knowsPack;
    int end = 0;
    while (first.state != Client.State.PLAY) {
      byte[] raw = session.get(end).bytes();
      String type = first.typeOf(raw);
      first.receive(raw);
      places.computeIfAbsent(type, k -> new ArrayList<>()).add(end++);
    }
    Random r = new Random(6);
    Map<String, Count> out = new TreeMap<>();
    for (var e : places.entrySet()) {
      Count k = out.computeIfAbsent(e.getKey(), x -> new Count());
      for (int j = 0; j < perType; j++) {
        int which = e.getValue().get(r.nextInt(e.getValue().size()));
        byte[] bad = session.get(which).bytes().clone();
        int at = r.nextInt(bad.length);
        bad[at] ^= (byte) (1 + r.nextInt(255));
        Client c = new Client(name, new Report());
        c.knowsPack = knowsPack;
        for (int i = 0; i < end && c.disconnected == null; i++) c.receive(i == which ? bad : session.get(i).bytes());
        k.tried++;
        if (!c.report.findings.isEmpty() || c.disconnected != null || c.state != Client.State.PLAY) k.noticed++;
        else if (k.missed.size() < 8) k.missed.add(at + "/" + bad.length);
      }
    }
    return out;
  }

  static String text(Map<String, Count> m) {
    StringBuilder s = new StringBuilder();
    m.forEach((k, v) -> s.append(String.format("%-52s %4d of %4d changed bytes noticed%s%n", k, v.noticed, v.tried, v.missed.isEmpty() ? "" : ", not at " + String.join(" ", v.missed))));
    return s.toString();
  }
}
