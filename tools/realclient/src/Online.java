import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Online mode: encryption, the session service, and signed chat between two players. */
final class Online {
  static void run(Main m) throws Exception {
    try (Keys service = new Keys()) {
      Client a = player(m, service, "Anna");
      Client b = player(m, service, "Bert");
      b.recording = new java.util.ArrayList<>();
      Client c = new Client("Carl", m.report); // has an account, but never told the service that it joins
      service.accounts.put("Carl", UUID.randomUUID());
      try (Server s = new Server(m.program, m.work.resolve("online"), true, Map.of("online-mode", "true", "enforce-secure-profile", "true"), List.of(),
          List.of("--session-server", service.url("/session/minecraft"), "--discovery-url", service.url("/discovery")))) {
        for (Client x : List.of(a, b)) {
          x.trace = new java.io.PrintWriter(s.dir.resolve("trace-" + x.name + ".txt").toFile());
          x.connect("127.0.0.1", s.port);
          m.need(x.name + " joins with encryption", 30, () -> x.loaded);
          m.expect("the connection is encrypted", 0, () -> x.wire.encrypted());
          m.expect("the id comes from the session service", 0, () -> x.id.equals(service.accounts.get(x.name)));
        }
        m.expect("the server says it is online and wants signed chat", 0, () -> a.onlineServer && a.secureChat);
        m.expect("the skin arrives with the player", 2, () -> Keys.textures("Anna").equals(b.skins.get(a.id)));
        m.expect("the chat sessions reach both", 5, () -> b.chatSessions.containsKey(a.id) && a.chatSessions.containsKey(b.id));
        for (int i = 0; i < 12; i++) {
          Client from = i % 3 == 2 ? b : a;
          String text = "message " + i;
          from.say(text);
          m.expect("signed chat arrives and is accepted", 3, () -> Life.has(a, "> " + text) && Life.has(b, "> " + text));
          m.run(0.3);
        }
        a.signedCommand("me waves", "action", "waves");
        m.expect("a signed command arrives", 2, () -> Life.has(b, "waves"));
        a.signedCommand("tell Bert secret", "message", "secret");
        m.expect("a signed whisper arrives", 2, () -> Life.has(b, "secret"));
        a.say("after the commands");
        m.expect("chat goes on after signed commands", 2, () -> Life.has(b, "after the commands"));
        c.connect("127.0.0.1", s.port);
        m.clients.add(c);
        m.expect("someone the service does not know is refused", 10, () -> c.disconnected != null && c.state == Client.State.LOGIN);
        m.clients.remove(c);
        m.expect("both are still there", 0, () -> a.disconnected == null && b.disconnected == null);
        String bad = s.stop();
        if (bad != null) m.report.add(Report.Level.ERROR, "session", "stops cleanly", bad, null);
        for (String type : List.of("minecraft:player_chat", "minecraft:player_info_update")) {
          Mutate.Count k = Mutate.whole(b.recording, "Bert", type, 14);
          Main.out.print(Mutate.text(Map.of("play " + type + " (signed)", k)));
          if (k.noticed * 2 < k.tried) m.report.add(Report.Level.ERROR, "changed-bytes", "too few changes noticed in " + type, k.noticed + " of " + k.tried, null);
        }
      }
    }
  }

  private static Client player(Main m, Keys service, String name) throws Exception {
    Client c = m.client(name);
    UUID id = UUID.randomUUID();
    service.accounts.put(name, id);
    c.sessions = service;
    c.chatKeys = service.chatKeys(id);
    return c;
  }
}
