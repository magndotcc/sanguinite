import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Joins a bmc of its own as a real client does. See ../README.md. */
public final class Main {
  interface Scenario {
    void run(Main m) throws Exception;
  }

  static PrintStream out;
  Report report = new Report();
  Path program;
  Path work;
  final List<Client> clients = new ArrayList<>();
  final Map<String, List<Client.Frame>> recorded = new LinkedHashMap<>();
  static final Map<String, Scenario> ALL = new LinkedHashMap<>();

  static {
    Sessions.register(ALL);
  }

  public static void main(String[] args) throws Exception {
    out = System.out; // vanilla's bootstrap puts its logger in the way
    Main m = new Main();
    m.work = Path.of(System.getenv().getOrDefault("REALCLIENT_WS", System.getProperty("user.home") + "/.cache/bmc-ws/realclient"));
    Path build = Path.of("build");
    List<String> only = new ArrayList<>();
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--build" -> build = Path.of(args[++i]);
        case "--only" -> only.addAll(List.of(args[++i].split(",")));
        case "--parts" -> Life.only.addAll(List.of(args[++i].split(",")));
        case "--recordings" -> {
          Game.start();
          listen();
          Menus.start();
          int wrong = Recorded.run(Path.of(args[++i]), out);
          out.flush();
          Runtime.getRuntime().exit(wrong > 0 ? 1 : 0);
        }
        case "--list" -> {
          ALL.keySet().forEach(out::println);
          return;
        }
        default -> throw new IllegalArgumentException("unknown option " + args[i]);
      }
    }
    for (String s : only) if (!ALL.containsKey(s)) throw new IllegalArgumentException("no session " + s + ", there are " + ALL.keySet());
    // A copy: the build folder changes while others work.
    Path copy = m.work.resolve("server");
    Files.createDirectories(copy);
    try (var files = Files.list(build)) {
      for (Path f : files.toList()) if (Files.isRegularFile(f)) Files.copy(f, copy.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
    }
    m.program = copy.resolve("bmc").toAbsolutePath();
    long t = System.nanoTime();
    Game.start();
    listen();
    Menus.start();
    out.printf("vanilla's classes ready in %.1f s%n", (System.nanoTime() - t) / 1e9);
    boolean failed = false;
    for (var s : ALL.entrySet()) {
      if (!only.isEmpty() && !only.contains(s.getKey())) continue;
      t = System.nanoTime();
      m.report.scenario = s.getKey();
      String end;
      try {
        s.getValue().run(m);
        end = "ran";
      } catch (Throwable e) {
        failed = true;
        end = "STOPPED: " + e;
        if (!(e instanceof Failed)) e.printStackTrace(out);
      }
      m.clients.forEach(Client::close);
      m.clients.clear();
      out.printf("%-14s %s in %.1f s%n", s.getKey(), end, (System.nanoTime() - t) / 1e9);
    }
    out.println();
    out.print(m.report.packets());
    out.println();
    out.print(never(m.report));
    out.println();
    out.print(m.report.text());
    out.printf("%d checks of the sessions passed%n", m.report.passed.size());
    Files.write(m.work.resolve("passed.txt"), m.report.passed);
    out.printf("%d errors, %d oddities%n", m.report.errors(), m.report.findings.size() - m.report.errors());
    out.flush();
    Runtime.getRuntime().exit(failed || m.report.errors() > 0 ? 1 : 0);
  }

  /** Every type of packet a server can send and that no session has seen. */
  private static String never(Report r) {
    List<String> not = new ArrayList<>();
    int[] all = {0};
    Map<String, net.minecraft.network.ProtocolInfo.Details> from = new LinkedHashMap<>();
    from.put("status", net.minecraft.network.protocol.status.StatusProtocols.CLIENTBOUND_TEMPLATE.details());
    from.put("login", net.minecraft.network.protocol.login.LoginProtocols.CLIENTBOUND_TEMPLATE.details());
    from.put("configuration", net.minecraft.network.protocol.configuration.ConfigurationProtocols.CLIENTBOUND_TEMPLATE.details());
    from.put("play", net.minecraft.network.protocol.game.GameProtocols.CLIENTBOUND_TEMPLATE.details());
    from.forEach((state, d) -> d.listPackets((type, id) -> {
      all[0]++;
      if (!r.seen.containsKey(state + " " + type.id())) not.add(state + " " + type.id().getPath());
    }));
    return "Never seen, " + not.size() + " of " + all[0] + " types: " + String.join(", ", not) + "\n";
  }

  /** What vanilla's classes have warned about since the last look: a real client writes this to its log and shows nothing. */
  static final List<String> warnings = new ArrayList<>();

  private static void listen() {
    var root = (org.apache.logging.log4j.core.Logger) org.apache.logging.log4j.LogManager.getRootLogger();
    root.getAppenders().values().forEach(root::removeAppender);
    var in = new org.apache.logging.log4j.core.appender.AbstractAppender("realclient", null, null, true, null) {
      @Override
      public void append(org.apache.logging.log4j.core.LogEvent e) {
        if (!e.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN)) return;
        synchronized (warnings) {
          warnings.add(e.getLoggerName().replaceAll(".*\\.", "") + ": " + e.getMessage().getFormattedMessage());
        }
      }
    };
    in.start();
    root.addAppender(in);
  }

  static List<String> warned() {
    synchronized (warnings) {
      List<String> w = List.copyOf(warnings);
      warnings.clear();
      return w;
    }
  }

  static final class Failed extends RuntimeException {
    Failed(String m) {
      super(m);
    }
  }

  Client client(String name) {
    Client c = new Client(name, report);
    clients.add(c);
    return c;
  }

  /** When the next tick is due; kept between calls, or every call would tick at once. */
  private long next;

  /** Runs everyone's ticks at 20 a second until the condition holds; false after the time is over. */
  boolean until(double seconds, BooleanSupplier done) throws Exception {
    long end = System.nanoTime() + (long) (seconds * 1e9);
    while (true) {
      for (Client c : clients) if (c.wire != null) c.poll();
      if (done.getAsBoolean()) return true;
      long now = System.nanoTime();
      if (now > end) return false;
      if (now >= next) {
        for (Client c : clients) c.tick();
        next = Math.max(next + 50_000_000L, now);
      }
      Thread.sleep(1);
    }
  }

  void run(double seconds) throws Exception {
    until(seconds, () -> false);
  }

  /** Like until, but a check: reports when it does not happen. */
  boolean expect(String what, double seconds, BooleanSupplier done) throws Exception {
    return expect(what, seconds, seconds, done);
  }

  private boolean expect(String what, double seconds, double said, BooleanSupplier done) throws Exception {
    if (until(seconds, done)) {
      report.passed.add(report.scenario + ": " + what);
      return true;
    }
    StringBuilder s = new StringBuilder();
    for (Client c : clients) if (c.disconnected != null) s.append(' ').append(c.name).append(" left: ").append(c.disconnected);
    report.add(Report.Level.ERROR, "session", what, "did not happen within " + said + " s" + s, null);
    return false;
  }

  void need(String what, double seconds, BooleanSupplier done) throws Exception {
    long gone = clients.stream().filter(c -> c.disconnected != null).count();
    until(seconds, () -> done.getAsBoolean() || clients.stream().filter(c -> c.disconnected != null).count() > gone);
    if (!expect(what, 0, seconds, done)) throw new Failed(what);
  }
}
