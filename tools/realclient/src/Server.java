import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/** A running bmc in a folder of its own. */
final class Server implements AutoCloseable {
  final Path dir;
  final int port;
  final Process process;
  final Path log;

  /** Starts it in a new folder, or in the one a server before it left behind. */
  Server(Path program, Path dir, boolean fresh, Map<String, String> settings, List<Client> ops, List<String> options) throws Exception {
    this.dir = dir;
    if (fresh) clear(dir);
    Files.createDirectories(dir);
    try (ServerSocket s = new ServerSocket()) {
      s.bind(new InetSocketAddress("127.0.0.1", 0));
      port = s.getLocalPort();
    }
    Map<String, String> p = new TreeMap<>(Map.of(
        "server-ip", "127.0.0.1", "online-mode", "false", "level-type", "minecraft:flat", "view-distance", "8", "level-seed", "4711",
        "network-compression-threshold", "256", "spawn-protection", "0", "white-list", "false", "difficulty", "normal"));
    p.putAll(settings);
    p.put("server-port", "" + port);
    StringBuilder text = new StringBuilder();
    p.forEach((k, v) -> text.append(k).append('=').append(v.replace(":", "\\:")).append('\n'));
    Files.writeString(dir.resolve("server.properties"), text);
    StringBuilder o = new StringBuilder("[");
    for (Client c : ops)
      o.append(o.length() > 1 ? "," : "").append("{\"uuid\":\"").append(c.offlineId).append("\",\"name\":\"").append(c.name).append("\",\"level\":4,\"bypassesPlayerLimit\":true}");
    if (!ops.isEmpty()) Files.writeString(dir.resolve("ops.json"), o.append("]"));
    log = dir.resolve("server.log");
    List<String> cmd = new ArrayList<>(List.of(program.toString()));
    cmd.addAll(options);
    ProcessBuilder b = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true);
    b.redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
    b.redirectInput(ProcessBuilder.Redirect.PIPE);
    process = b.start();
    Runtime.getRuntime().addShutdownHook(new Thread(process::destroyForcibly));
    long limit = System.nanoTime() + 60_000_000_000L;
    while (true) {
      if (!process.isAlive()) throw new IOException("the server stopped at once:\n" + tail());
      if (System.nanoTime() > limit) throw new IOException("the server does not listen after 60 s:\n" + tail());
      try (Socket s = new Socket()) {
        s.connect(new InetSocketAddress("127.0.0.1", port), 200);
        return;
      } catch (IOException e) {
        Thread.sleep(100);
      }
    }
  }

  static void clear(Path dir) throws IOException {
    if (!Files.exists(dir)) return;
    try (var s = Files.walk(dir)) {
      s.sorted(java.util.Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
    }
  }

  /** Seconds each thread of the server has run, and has waited for a free processor: by thread name. */
  java.util.Map<String, double[]> threads() throws IOException {
    java.util.Map<String, double[]> out = new TreeMap<>();
    try (var t = Files.list(Path.of("/proc/" + process.pid() + "/task"))) {
      for (Path q : t.toList()) {
        try {
          String[] n = Files.readString(q.resolve("schedstat")).trim().split(" ");
          out.put(q.getFileName() + " " + Files.readString(q.resolve("comm")).trim(), new double[] {Long.parseLong(n[0]) / 1e9, Long.parseLong(n[1]) / 1e9});
        } catch (IOException e) {
          continue; // the thread has ended
        }
      }
    }
    return out;
  }

  /** The busiest threads since an earlier look. */
  String busy(java.util.Map<String, double[]> before) throws IOException {
    List<String> l = new ArrayList<>();
    threads().entrySet().stream()
        .map(e -> {
          double[] b = before.getOrDefault(e.getKey(), new double[2]);
          return Map.entry(e.getKey(), new double[] {e.getValue()[0] - b[0], e.getValue()[1] - b[1]});
        })
        .sorted((x, y) -> Double.compare(y.getValue()[0] + y.getValue()[1], x.getValue()[0] + x.getValue()[1])).limit(4)
        .forEach(e -> l.add(String.format("%s ran %.1f waited %.1f", e.getKey().replaceAll("^\\d+ ", ""), e.getValue()[0], e.getValue()[1])));
    return String.join("; ", l);
  }

  String tail() throws IOException {
    List<String> l = Files.readAllLines(log);
    return String.join("\n", l.subList(Math.max(0, l.size() - 25), l.size()));
  }

  /** Stops it as an administrator does. Says what was wrong, or null. */
  String stop() throws Exception {
    if (!process.isAlive()) return "the server had already ended with " + process.exitValue() + ":\n" + tail();
    process.destroy();
    if (!process.waitFor(20, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      return "the server did not stop within 20 s";
    }
    return process.exitValue() == 0 ? null : "the server ended with " + process.exitValue() + ":\n" + tail();
  }

  @Override
  public void close() {
    process.destroyForcibly();
  }
}
