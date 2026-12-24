// What vanilla's own authlib makes of a session server's answers, for recorded_net_tests.blood. The server is one on
// loopback in here; nothing else is ever asked.
//   tools/java -Xmx512m -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/bmc/fixtures/SessionAnswers.java ~/.cache/bmc-ref/fixtures/bmc
// session_answers.tsv: status, body in hex, outcome (`no`, `unavailable` or `UUID NAME [NAME=VALUE/SIGNATURE...]`, each word
// percent-encoded). session_queries.tsv: name, digest, address or -, and the query that was sent.
import com.mojang.authlib.Environment;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.authlib.services.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class SessionAnswers {
    static int status; static byte[] body; static String query, location; static int hops, stall;
    static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    public static void main(String[] args) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        s.createContext("/discovery", x -> {
            byte[] b = ("{\"environment\":\"test\",\"product\":\"minecraft\",\"discovery\":{\"product\":\"minecraft\",\"session\":{\"endpoints\":{\"verify\":{\"uri\":\"" + base + "/verify\"}}}}}").getBytes();
            x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); });
        s.createContext("/verify", x -> {
            query = x.getRequestURI().getRawQuery();
            if (stall > 0) try { Thread.sleep(stall); } catch (InterruptedException e) { }
            if (location != null) { x.getResponseHeaders().add("Location", location); }
            x.sendResponseHeaders(status, body.length == 0 ? -1 : body.length); if (body.length > 0) x.getResponseBody().write(body); x.close(); });
        s.createContext("/moved", x -> { hops++; byte[] b = "{\"id\":\"069a79f444e94726a5befca90e38aaf5\"}".getBytes(); x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); });
        s.start();
        SessionService service = MinecraftServicesDiscoveryService.create(Proxy.NO_PROXY, false, new Environment(base + "/discovery", "test"), "26.4.1").createMinecraftSessionService();
        String id = "\"id\":\"069a79f444e94726a5befca90e38aaf5\"";
        List<String> bodies = new ArrayList<>(List.of("", "null", "{}", "[]", "[1]", "5", "\"x\"", "not json", "{" + id + "}", "{" + id + ",\"name\":\"Other\"}", "{" + id, "{" + id + "} trailing", "{" + id + "}{}",
            "{\"id\":null}", "{\"id\":\"nope\"}", "{\"id\":\"\"}", "{\"id\":5}", "{\"id\":\"069a79f4-44e9-4726-a5be-fca90e38aaf5\"}", "{\"id\":\"069A79F444E94726A5BEFCA90E38AAF5\"}", "{\"id\":\"069a79f444e94726a5befca90e38aaf\"}",
            "{\"id\":\"069a79f444e94726a5befca90e38aaf55\"}", "{\"id\":\"069a79f444e94726a5befca90e38aag5\"}", "{\"id\":\"-069a79f444e94726a5befca90e38aaf5\"}", "{\"id\":{\"a\":1}}", "{'id':'069a79f444e94726a5befca90e38aaf5'}", "{id:069a79f444e94726a5befca90e38aaf5}",
            "{" + id + ",\"id\":\"11112222333344445555666677778888\"}", "{\"id\":\"1-2-3-4-5\"}", "{\"id\":\"1-2-3-4\"}", "{\"id\":\"123456789-22222-3-4-5\"}", "{\"id\":\"1--3-4-5\"}", "{\"ID\":\"069a79f444e94726a5befca90e38aaf5\"}"));
        for (String props : List.of("null", "[]", "{}", "5", "\"x\"", "[null]", "[7]", "[[]]", "[{}]", "[{\"name\":\"a\",\"value\":\"1\"}]", "[{\"name\":\"a\",\"value\":\"1\",\"signature\":\"s\"}]", "[{\"name\":\"a\",\"value\":\"1\",\"signature\":null}]",
            "[{\"name\":\"a\",\"value\":2}]", "[{\"name\":\"a\",\"value\":true}]", "[{\"name\":\"a\",\"value\":null}]", "[{\"name\":null,\"value\":\"1\"}]", "[{\"value\":\"1\"}]", "[{\"name\":\"a\"}]", "[{\"name\":\"a\",\"value\":[\"1\"]}]", "[{\"name\":\"a\",\"value\":{}}]",
            "[{\"name\":\"b\",\"value\":\"1\"},{\"name\":\"a\",\"value\":\"2\"},{\"name\":\"b\",\"value\":\"3\"}]", "[{\"name\":\"a\",\"value\":\"1\"},{\"name\":\"a\",\"value\":\"1\"}]", "[{\"name\":\"a\",\"value\":\"1\"},7]", "{\"textures\":[\"x\",\"y\"]}", "{\"textures\":\"x\"}", "{\"textures\":[1,true]}", "{\"textures\":[null]}", "{\"b\":[\"1\"],\"a\":[\"2\"]}"))
            bodies.add("{" + id + ",\"properties\":" + props + "}");
        for (String acts : List.of("null", "[]", "5", "{}", "[\"FORCED_NAME_CHANGE\"]", "[\"USING_BANNED_SKIN\"]", "[\"NEW_THING\"]", "[{\"type\":\"FORCED_NAME_CHANGE\"}]", "[{\"type\":\"NEW\"}]", "[{\"type\":null}]", "[{}]", "[{\"type\":5}]", "[{\"type\":{}}]", "[{\"type\":\"USING_BANNED_SKIN\"},{\"type\":\"FORCED_NAME_CHANGE\"}]", "[null]", "[5]")) bodies.add("{" + id + ",\"profileActions\":" + acts + "}");
        for (int n : new int[] {0, 1, 2, 5, 16, 17, 30}) { StringBuilder b = new StringBuilder("{" + id + ",\"properties\":["); for (int i = 0; i < n; i++) b.append(i > 0 ? "," : "").append("{\"name\":\"n" + i + "\",\"value\":\"v\"}"); bodies.add(b + "]}"); }
        for (String e : List.of("5", "null", "\"\"", "\"Oops\"", "\"ForbiddenOperationException\"", "\"forbiddenoperationexception\"", "\"multiplayer.access.banned\"", "\"FORCED_USERNAME_CHANGE\"", "\"InsufficientPrivilegesException\"", "\"InvalidCredentialsException\"", "[\"x\"]", "{}", "true"))
            bodies.add("{\"error\":" + e + ",\"errorMessage\":\"m\"}");
        bodies.add("{\"path\":\"/x\",\"errorMessage\":\"m\"}"); bodies.add("{\"path\":5}"); bodies.add("{\"path\":[]}"); bodies.add("{\"details\":5}"); for (String d : new String[] {"null", "{}", "{\"a\":[1]}", "[]", "[5]", "[[\"a\",1]]", "[[\"a\"]]", "[[{},1]]", "[[\"a\",1],[\"a\",2]]", "[[1,2,3]]", "\"x\""}) bodies.add("{\"details\":" + d + "}"); bodies.add("{\"errorMessage\":{}}");
        StringBuilder out = new StringBuilder();
        for (int code : new int[] {200, 201, 204, 206, 300, 304, 400, 401, 403, 404, 408, 429, 499, 500, 502, 503, 504, 599}) for (String b : bodies) {
            status = code; body = code == 204 || code == 304 ? new byte[0] : b.getBytes(StandardCharsets.UTF_8);
            if (body.length == 0 && !b.isEmpty()) continue;
            out.append(code).append('\t').append(HexFormat.of().formatHex(body)).append('\t').append(ask(service, "Steve", "ABC", null)).append('\n');
        }
        Files.writeString(Path.of(args[0], "session_answers.tsv"), out);
        StringBuilder q = new StringBuilder(); status = 204; body = new byte[0];
        for (String n : List.of("", "Steve", "a&b=c", "~!*'();:@", "a+b%20", "x-y_z.w", "$,/?#[]", "\"<>\\^`{|}")) for (String ip : new String[] {null, "203.0.113.7", "2001:db8::a:ff00", "::1"}) {
            ask(service, n, "0AZV", ip); q.append(n).append("\t0AZV\t").append(ip == null ? "-" : InetAddress.getByName(ip).getHostAddress()).append('\t').append(query).append('\n'); }
        Files.writeString(Path.of(args[0], "session_queries.tsv"), q);
        // How it behaves on the wire, for the end-to-end test: redirects and silence.
        body = new byte[0]; StringBuilder w = new StringBuilder();
        for (int code : new int[] {301, 302, 303, 307, 308}) { location = base + "/moved"; status = code; hops = 0; w.append("redirect ").append(code).append('\t').append(ask(service, "Steve", "A", null)).append(" hops ").append(hops).append('\n'); }
        location = null; status = 204; for (int ms : new int[] {4000, 6000}) { stall = ms; w.append("silent ").append(ms).append('\t').append(ask(service, "Steve", "A", null)).append('\n'); }
        Files.writeString(Path.of(args[0], "session_wire.tsv"), w); System.exit(0);
    }

    static String ask(SessionService service, String name, String digest, String ip) throws Exception {
        try {
            ProfileResult r = service.hasJoinedServer(name, digest, ip == null ? null : InetAddress.getByName(ip));
            if (r == null) return "no";
            StringBuilder b = new StringBuilder(r.profile().id() + " " + enc(r.profile().name()));
            for (var p : r.profile().properties().values()) b.append(' ').append(enc(p.name())).append('=').append(enc(p.value())).append('/').append(p.signature() == null ? "-" : enc(p.signature()));
            return b.toString();
        } catch (AuthenticationUnavailableException e) { return "unavailable"; } catch (RuntimeException e) { return "thrown " + e.getClass().getName(); }
    }
}
