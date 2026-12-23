import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** What the clients do, one server each. */
final class Sessions {
  static void register(Map<String, Main.Scenario> all) {
    all.put("known", m -> join(m, true));
    all.put("unknown", m -> join(m, false));
    all.put("changed-bytes", Sessions::changed);
    all.put("life", m -> Life.run(m, false, "256"));
    all.put("life-flat", m -> Life.run(m, true, "-1"));
  }

  /** Joins a flat world and stands there for some seconds. */
  static void join(Main m, boolean knowsPack) throws Exception {
    Client a = m.client("Anna");
    a.knowsPack = knowsPack;
    a.recording = new java.util.ArrayList<>();
    try (Server s = new Server(m.program, m.work.resolve("run"), true, Map.of("network-compression-threshold", knowsPack ? "256" : "-1"), List.of(a), List.of())) {
      a.connect("127.0.0.1", s.port);
      m.need("joins", 20, () -> a.state == Client.State.PLAY && a.world != null);
      m.need("gets its position and its chunk", 20, () -> a.loaded);
      m.expect("gets all chunks in view", 20, () -> a.world.chunks.size() >= 17 * 17);
      m.run(3);
      m.expect("is still there", 0.1, () -> a.disconnected == null);
      String bad = s.stop();
      if (bad != null) m.report.add(Report.Level.ERROR, "session", "stops cleanly", bad, null);
    }
    m.recorded.put(m.report.scenario, a.recording);
  }

  /** Changes single bytes of what the first two sessions received. The tool is only worth something if it notices. */
  static void changed(Main m) throws Exception {
    for (boolean known : new boolean[] {true, false}) {
      var frames = m.recorded.get(known ? "known" : "unknown");
      if (frames == null) throw new Main.Failed("needs the sessions known and unknown before it");
      var c = Mutate.configuration(frames, "Anna", known, 6);
      Main.out.print((known ? "vanilla's pack known\n" : "no pack known\n") + Mutate.text(c));
      for (var e : c.entrySet())
        if (e.getValue().noticed == 0) m.report.add(Report.Level.ERROR, "changed-bytes", "no change noticed in " + e.getKey(), "", null);
    }
    Main.out.print(Mutate.text(Mutate.play(m.recorded.get("known"), "Anna", true, 60)));
  }
}
