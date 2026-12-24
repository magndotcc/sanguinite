import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** What the clients do, one server each. */
final class Sessions {
  static void register(Map<String, Main.Scenario> all) {
    all.put("known", m -> join(m, true));
    all.put("unknown", m -> join(m, false));
    all.put("changed-bytes", Sessions::changed);
    all.put("changed-stream", Sessions::stream);
    all.put("extras", Sessions::extras);
    all.put("online", Online::run);
    all.put("carts", Sessions::carts);
    all.put("managed", Sessions::managed);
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

  /** Changes one byte of the TCP stream itself, while joining: the length, the compressed data, anything. */
  static void stream(Main m) throws Exception {
    Report real = m.report;
    java.util.Random r = new java.util.Random(8);
    int noticed = 0;
    int tried = 0;
    StringBuilder missed = new StringBuilder();
    for (String threshold : new String[] {"64", "-1"}) {
      try (Server s = new Server(m.program, m.work.resolve("run"), true, Map.of("network-compression-threshold", threshold, "view-distance", "3"), List.of(), List.of())) {
        for (int i = 0; i < 12; i++) {
          m.report = new Report();
          m.report.scenario = "changed-stream";
          Client c = m.client("Anna");
          long at = r.nextInt(120_000);
          byte with = (byte) (1 + r.nextInt(255));
          c.connect("127.0.0.1", s.port);
          c.wire.tamper = (d, from, to, offset) -> {
            if (at >= offset && at < offset + to - from) d[(int) (at - offset) + from] ^= with;
          };
          m.until(4, () -> c.disconnected != null || !c.report.findings.isEmpty() || c.loaded && c.wire.bytesIn > at + 20_000 || c.ticks > 40);
          boolean reached = c.wire.bytesIn > at;
          c.close();
          m.clients.clear();
          if (!reached) continue;
          tried++;
          if (c.disconnected != null || !c.report.findings.isEmpty()) noticed++;
          else missed.append(' ').append(at);
          Thread.sleep(100);
        }
      } finally {
        m.report = real;
      }
    }
    Main.out.printf("%d of %d changed bytes in the TCP stream noticed%s%n", noticed, tried, missed.isEmpty() ? "" : ", not at" + missed);
    if (tried < 12 || noticed * 2 < tried) m.report.add(Report.Level.ERROR, "changed-stream", "too few changes noticed", noticed + " of " + tried, null);
  }

  /** What a server can ask for before a player joins, and the ping of the server list. */
  static void extras(Main m) throws Exception {
    java.nio.file.Path dir = m.work.resolve("run");
    Server.clear(dir);
    java.nio.file.Files.createDirectories(dir.resolve("codeofconduct"));
    java.nio.file.Files.writeString(dir.resolve("codeofconduct/en_us.txt"), "Be kind.\n");
    try (Server s = new Server(m.program, dir, false, Map.of("enable-code-of-conduct", "true", "resource-pack", "http://127.0.0.1:9/pack.zip",
        "resource-pack-sha1", "0123456789abcdef0123456789abcdef01234567", "require-resource-pack", "true", "resource-pack-prompt", "{\"text\":\"Please\"}",
        "bug-report-link", "http://127.0.0.1/bugs", "motd", "two\\nlines"), List.of(), List.of())) {
      Status.ping(m, s.port);
      Client a = m.client("Anna");
      a.connect("127.0.0.1", s.port);
      m.need("joins after the code of conduct and the resource pack", 20, () -> a.loaded);
      for (String t : List.of("code_of_conduct", "resource_pack_push", "server_links"))
        m.expect("is asked: " + t, 0, () -> a.received.containsKey("configuration minecraft:" + t));
      Client b = m.client("Bert");
      b.acceptResourcePack = false;
      b.connect("127.0.0.1", s.port);
      m.expect("who declines the required pack is thrown out", 10, () -> b.disconnected != null);
      String bad = s.stop();
      if (bad != null) m.report.add(Report.Level.ERROR, "session", "stops cleanly", bad, null);
    }
  }

  /** A world with the feature minecart_improvements: a cart tells its way along the track. */
  static void carts(Main m) throws Exception {
    Client a = m.client("Anna");
    try (Server s = new Server(m.program, m.work.resolve("carts"), true, Map.of("initial-enabled-packs", "vanilla,minecart_improvements", "gamemode", "creative"), List.of(a), List.of())) {
      a.connect("127.0.0.1", s.port);
      m.need("joins a world with a feature that is not on by default", 20, () -> a.loaded);
      m.expect("is told of the feature", 0, () -> a.received.containsKey("configuration minecraft:update_enabled_features"));
      m.run(0.5);
      net.minecraft.core.BlockPos p = net.minecraft.core.BlockPos.containing(a.pos);
      a.command(String.format("fill %d %d %d %d %d %d minecraft:rail", p.getX() + 3, p.getY(), p.getZ() - 8, p.getX() + 3, p.getY(), p.getZ() + 8));
      m.run(0.5);
      a.command(String.format("summon minecraft:minecart %d.5 %d.0625 %d.5 {Motion:[0.0d,0.0d,0.35d]}", p.getX() + 3, p.getY(), p.getZ() - 6));
      m.expect("move_minecart_along_track comes", 3, () -> a.received.getOrDefault("play minecraft:move_minecart_along_track", 0) > 3);
      m.expect("is still there", 0.1, () -> a.disconnected == null);
      String bad = s.stop();
      if (bad != null) m.report.add(Report.Level.ERROR, "session", "stops cleanly", bad, null);
    }
  }

  /** What whoever runs the server changes over the management server, and being thrown out. */
  static void managed(Main m) throws Exception {
    Client a = m.client("Anna");
    int port;
    try (var s = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
      port = s.getLocalPort();
    }
    String secret = "realclient0realclient0realclient0realcli";
    try (Server s = new Server(m.program, m.work.resolve("managed"), true, Map.of("management-server-enabled", "true", "management-server-host", "127.0.0.1",
        "management-server-port", "" + port, "management-server-secret", secret, "management-server-tls-enabled", "false"), List.of(a), List.of());
        var http = java.net.http.HttpClient.newHttpClient()) {
      a.connect("127.0.0.1", s.port);
      m.need("joins", 20, () -> a.loaded);
      var answers = new java.util.concurrent.ConcurrentLinkedQueue<String>();
      var socket = http.newWebSocketBuilder().header("Authorization", "Bearer " + secret).buildAsync(java.net.URI.create("ws://127.0.0.1:" + port), new java.net.http.WebSocket.Listener() {
        final StringBuilder text = new StringBuilder();

        @Override
        public java.util.concurrent.CompletionStage<?> onText(java.net.http.WebSocket w, CharSequence part, boolean last) {
          text.append(part);
          if (last) {
            answers.add(text.toString());
            text.setLength(0);
          }
          w.request(1);
          return null;
        }
      }).get(10, java.util.concurrent.TimeUnit.SECONDS);
      int id = 0;
      for (var x : List.of(Map.entry("view_distance", "set_chunk_cache_radius"), Map.entry("simulation_distance", "set_simulation_distance"))) {
        int n = a.received.getOrDefault("play minecraft:" + x.getValue(), 0);
        String mark = "\"id\":" + ++id;
        socket.sendText("{\"jsonrpc\":\"2.0\"," + mark + ",\"method\":\"minecraft:serversettings/" + x.getKey() + "/set\",\"params\":[5]}", true).get(5, java.util.concurrent.TimeUnit.SECONDS);
        m.expect("the management server answers for " + x.getKey(), 3, () -> answers.stream().anyMatch(t -> t.contains(mark) && t.contains("\"result\":5")));
        m.expect(x.getValue() + " comes", 3, () -> a.received.getOrDefault("play minecraft:" + x.getValue(), 0) > n);
      }
      m.expect("sees only the chunks of the smaller view", 5, () -> a.world.radius == 5 && a.world.chunks.keySet().stream().allMatch(k -> a.world.inView(net.minecraft.world.level.ChunkPos.getX(k), net.minecraft.world.level.ChunkPos.getZ(k))));
      socket.abort();
      a.command("kick Anna out you go");
      m.expect("is thrown out with the reason", 3, () -> "play: out you go".equals(a.disconnected));
      m.clients.remove(a);
      String bad = s.stop();
      if (bad != null) m.report.add(Report.Level.ERROR, "session", "stops cleanly", bad, null);
    }
  }
}
