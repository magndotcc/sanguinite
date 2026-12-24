import com.google.common.net.HostAndPort;
import com.google.gson.*;
import io.netty.buffer.*;
import io.netty.channel.*;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.nio.NioIoHandler;
import io.netty.handler.codec.http.*;
import io.netty.handler.codec.http.websocketx.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.jsonrpc.*;
import net.minecraft.server.jsonrpc.internalapi.MinecraftApi;
import net.minecraft.server.jsonrpc.security.*;
import net.minecraft.server.jsonrpc.websocket.*;
import net.minecraft.server.notifications.NotificationManager;
import net.minecraft.server.players.*;
import net.minecraft.world.level.gamerules.GameRules;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

// Records what vanilla's management server answers to bytes: requests and frames, whole, broken, cut into pieces and
// changed at random. `ManageCases` calls it.
public class ManageWires {
    // ---- bytes ----

    // The test channel runs what is put off at once, a socket's event loop after the read: this holds it back.
    static final class Tasks extends ArrayDeque<Runnable> {
        boolean held;
        public Runnable poll() { return held ? null : super.poll(); }
    }
    static Tasks tasks(Channel c) throws Exception {
        Field f = c.eventLoop().getClass().getDeclaredField("tasks");
        f.setAccessible(true);
        Tasks t = new Tasks();
        t.addAll((Collection<Runnable>) f.get(c.eventLoop()));
        f.set(c.eventLoop(), t);
        return t;
    }
    static final String KEY = "dGhlIHNhbXBsZSBub25jZQ==";
    static String hex(ByteBuf b) { String s = ByteBufUtil.hexDump(b); b.release(); return s; }
    static String hex(String s) { return HexFormat.of().formatHex(s.getBytes(StandardCharsets.ISO_8859_1)); }

    static JsonObject wire(String origins, List<String> in) throws Exception {
        ManageCases.Run r = new ManageCases.Run(false, true, origins);
        Tasks tasks = tasks(r.channel);
        JsonObject row = new JsonObject();
        row.addProperty("origins", origins);
        JsonArray given = new JsonArray(), sent = new JsonArray();
        List<String> all = new ArrayList<>(in);
        // Every client leaves at last, some earlier.
        if (one(30)) all.add(ManageCases.random.nextInt(in.size() + 1), ".");
        all.add(".");
        for (String x : all) {
            given.add(x);
            try {
                Channel c = r.channel;
                if (x.startsWith("+")) r.channel.advanceTimeBy(Long.parseLong(x.substring(1)), TimeUnit.MILLISECONDS);
                else {
                    tasks.held = true;
                    try {
                    if (x.equals(".")) c.unsafe().close(c.newPromise());
                    else if (x.startsWith("!")) ManageCases.notice(r, x.substring(1));
                    else { c.pipeline().fireChannelRead(Unpooled.wrappedBuffer(HexFormat.of().parseHex(x))); c.pipeline().fireChannelReadComplete(); }
                    } finally { tasks.held = false; }
                }
                r.channel.runPendingTasks();
                r.channel.checkException();
            } catch (Exception e) {}
            StringBuilder b = new StringBuilder();
            for (Object o; (o = r.channel.readOutbound()) != null; ) if (o instanceof ByteBuf x2) b.append(hex(x2)); else b.append(""); // What nothing encodes can't go out on a socket.
            if (!r.channel.isOpen()) b.append("(closed)");
            sent.add(b.toString());
            if (!r.channel.isOpen()) break;
        }
        row.add("in", given);
        row.add("out", sent);
        row.add("log", ManageCases.logs());
        JsonArray did = new JsonArray();
        ManageServer.DONE.forEach(did::add);
        row.add("did", did);
        r.end();
        return row;
    }

    static String frame(int first, byte[] body, boolean mask, int len) {
        ByteBuf b = Unpooled.buffer();
        b.writeByte(first);
        int m = mask ? 0x80 : 0;
        if (len == 0 && body.length < 126) b.writeByte(m | body.length);
        else if (len <= 16 && body.length < 65536) { b.writeByte(m | 126); b.writeShort(body.length); }
        else { b.writeByte(m | 127); b.writeLong(body.length); }
        byte[] key = {(byte) ManageCases.random.nextInt(256), 2, 3, (byte) 0x80};
        if (mask) { b.writeBytes(key); for (int i = 0; i < body.length; i++) b.writeByte(body[i] ^ key[i % 4]); } else b.writeBytes(body);
        return hex(b);
    }
    static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    static String upgrade(String line, String... headers) { return line + "\r\n" + String.join("\r\n", headers) + "\r\n\r\n"; }
    static final String[] GOOD = {"Host: localhost", "Upgrade: websocket", "Connection: Upgrade", "Sec-WebSocket-Key: " + KEY, "Sec-WebSocket-Version: 13", "Authorization: Bearer " + ManageCases.SECRET};

    static void record(Path out) throws Exception {
        List<JsonObject> all = new ArrayList<>();
        String get = "GET / HTTP/1.1";
        String good = hex(upgrade(get, GOOD));
        String ask = "{\"id\":1,\"method\":\"minecraft:serversettings/motd\"}";
        List<String> heads = new ArrayList<>();
        for (int i = 0; i < GOOD.length; i++) { List<String> less = new ArrayList<>(List.of(GOOD)); less.remove(i); heads.add(upgrade(get, less.toArray(new String[0]))); }
        for (String[] x : new String[][] {{"5", "Authorization: Bearer x"}, {"5", "Authorization: bearer " + ManageCases.SECRET}, {"5", "Authorization: Bearer   " + ManageCases.SECRET + "  "}, {"5", "Authorization: Bearer "}, {"5", "authorization: Bearer " + ManageCases.SECRET}, {"5", "Authorization: Basic abc"}, {"5", "Authorization: Bearer " + ManageCases.SECRET + "x"}, {"5", "Authorization:Bearer " + ManageCases.SECRET}, {"5", "Authorization: Bearer x\r\nAuthorization: Bearer " + ManageCases.SECRET},
            {"4", "Sec-WebSocket-Version: 8"}, {"4", "Sec-WebSocket-Version: 7"}, {"4", "Sec-WebSocket-Version: 0"}, {"4", "Sec-WebSocket-Version: 99"}, {"4", "Sec-WebSocket-Version: "}, {"4", "Sec-WebSocket-Version:  13 "}, {"3", "Sec-WebSocket-Key: "}, {"3", "Sec-WebSocket-Key: short"}, {"3", "Sec-WebSocket-Key: \u00e9"}, {"2", "Connection: keep-alive"}, {"2", "Connection: keep-alive, upgrade"}, {"2", "connection: UPGRADE"}, {"2", "Connection: keep-alive\r\nConnection: Upgrade"}, {"1", "Upgrade: WebSocket"}, {"1", "Upgrade: h2c"}, {"1", "Upgrade: h2c, websocket"},
            {"0", "Host: x\r\nSec-WebSocket-Protocol: chat"}, {"0", "Host: x\r\nSec-WebSocket-Protocol: minecraft-v1," + ManageCases.SECRET}, {"0", "Host: x\r\nOrigin: http://evil"}, {"0", "Host: x\r\nSec-WebSocket-Extensions: permessage-deflate"}, {"0", "Host: x\r\nContent-Length: 5"}, {"0", "Host: x\r\nTransfer-Encoding: chunked"}, {"0", "Host: x\r\nExpect: 100-continue"}, {"0", "Host: x\r\nExpect: nonsense"}, {"0", "Host: x\r\nContent-Length: 70000"}, {"0", "Host: x\r\nContent-Length: -5"}, {"0", "Host: x\r\nContent-Length: abc"}, {"0", "no colon here"}, {"0", " folded: x"}, {"0", "Host: x\r\n more"}, {"0", "Ho st: x"}, {"0", "Host: " + "x".repeat(8000)}, {"0", "Host: " + "x".repeat(8300)}, {"0", ": empty"}, {"0", "Host: a\u0000b"}, {"0", "Host: a\rb"}}) {
            String[] h = GOOD.clone(); h[Integer.parseInt(x[0])] = x[1]; heads.add(upgrade(get, h));
        }
        for (String line : new String[] {"GET / HTTP/1.0", "POST / HTTP/1.1", "GET /x HTTP/1.1", "GET /?a=b HTTP/1.1", "GET // HTTP/1.1", "GET http://localhost/ HTTP/1.1", "HEAD / HTTP/1.1", "GET /", "GET", "", "\r\nGET / HTTP/1.1", "get / HTTP/1.1", "GET  /  HTTP/1.1", "GET / HTTP/2.0", "GET / http/1.1", "GET / HTTP/1.1 x", "NONSENSE", "GET /" + "a".repeat(4070) + " HTTP/1.1", "GET /" + "a".repeat(4090) + " HTTP/1.1", "G\u0000ET / HTTP/1.1", "GET /# HTTP/1.1", "OPTIONS * HTTP/1.1", "GET / HTTP/1.1\nX: y", "PRI * HTTP/2.0"}) heads.add(upgrade(line, GOOD));
        String[] web = {"Host: localhost", "Upgrade: websocket", "Connection: Upgrade", "Sec-WebSocket-Key: " + KEY, "Sec-WebSocket-Version: 13", "Sec-WebSocket-Protocol: minecraft-v1," + ManageCases.SECRET, "Origin: http://ok"};
        for (String origins : new String[] {"", "http://ok", "http://a,http://ok", "http://a, http://ok", "HTTP://OK", "http://ok,"}) all.add(wire(origins, List.of(hex(upgrade(get, web)), frame(0x81, utf(ask), true, 0))));
        for (String[] x : new String[][] {{"5", "Sec-WebSocket-Protocol: minecraft-v1, " + ManageCases.SECRET}, {"5", "Sec-WebSocket-Protocol: minecraft-v1,wrong"}, {"5", "Sec-WebSocket-Protocol: minecraft-v1"}, {"5", "Sec-WebSocket-Protocol: minecraft-v1\r\nSec-WebSocket-Protocol: " + ManageCases.SECRET}, {"5", "Sec-WebSocket-Protocol: x, minecraft-v1," + ManageCases.SECRET}, {"6", "Origin: "}, {"6", "Origin: http://no"}, {"6", "X: y"}, {"6", "Origin: http://no\r\nAuthorization: Bearer " + ManageCases.SECRET}, {"5", "Sec-WebSocket-Protocol: minecraft-v1," + ManageCases.SECRET + "\r\nAuthorization: Bearer no"}}) {
            String[] h = web.clone(); h[Integer.parseInt(x[0])] = x[1]; all.add(wire("http://ok", List.of(hex(upgrade(get, h)), frame(0x81, utf(ask), true, 0))));
        }
        for (String h : heads) { all.add(wire("", List.of(hex(h), frame(0x81, utf(ask), true, 0)))); }
        for (String h : List.of(heads.get(0), upgrade(get, GOOD), upgrade("GET /x HTTP/1.1", GOOD))) { String x = hex(h); int half = x.length() / 4 * 2; all.add(wire("", List.of(x.substring(0, half), "+9000", x.substring(half), frame(0x81, utf(ask), true, 0)))); all.add(wire("", List.of(x.substring(0, half), "+9000", "+1000", x.substring(half)))); all.add(wire("", List.of(x + frame(0x81, utf(ask), true, 0)))); }
        all.add(wire("", List.of("+9000", "+1000", "+1")));
        all.add(wire("", List.of(good, "+20000", frame(0x81, utf(ask), true, 0), "!started", "!joined Ann")));
        all.add(wire("", List.of("!started", good, "!started")));
        String[] frames = {
            frame(0x81, utf(ask), true, 16), frame(0x81, utf(ask), true, 64), frame(0x81, utf(ask), false, 0), frame(0x82, utf(ask), true, 0), frame(0x89, utf("ping"), true, 0), frame(0x89, new byte[0], true, 0), frame(0x89, new byte[125], true, 0), frame(0x89, new byte[126], true, 0), frame(0x8a, utf("pong"), true, 0), frame(0x88, new byte[0], true, 0), frame(0x88, new byte[] {3, (byte) 0xe8}, true, 0), frame(0x88, new byte[] {3, (byte) 0xe8, 'b', 'y', 'e'}, true, 0),
            frame(0x88, new byte[] {3}, true, 0), frame(0x88, new byte[] {0, 5}, true, 0), frame(0x88, new byte[] {3, (byte) 0xed}, true, 0), frame(0x88, new byte[] {3, (byte) 0xe8, (byte) 0xff}, true, 0), frame(0x88, new byte[] {19, (byte) 0x88}, true, 0), frame(0x88, new byte[] {11, (byte) 0xb8}, true, 0), frame(0x01, utf("{\"id\":1,"), true, 0) + frame(0x80, utf("\"method\":\"minecraft:serversettings/motd\"}"), true, 0), frame(0x01, utf("{\"id\":1,"), true, 0) + frame(0x89, utf("p"), true, 0) + frame(0x00, utf("\"method\":"), true, 0) + frame(0x80, utf("\"minecraft:serversettings/motd\"}"), true, 0),
            frame(0x80, utf("x"), true, 0), frame(0x00, utf("x"), true, 0), frame(0x01, utf("a"), true, 0) + frame(0x81, utf(ask), true, 0), frame(0x09, utf("x"), true, 0), frame(0xc1, utf(ask), true, 0), frame(0x83, utf("x"), true, 0), frame(0x8b, utf("x"), true, 0), frame(0x81, new byte[] {(byte) 0xc3}, true, 0), frame(0x81, new byte[] {(byte) 0xff, 'a'}, true, 0), frame(0x81, new byte[] {(byte) 0xed, (byte) 0xa0, (byte) 0x80}, true, 0), frame(0x01, new byte[] {'"', (byte) 0xc3}, true, 0) + frame(0x80, new byte[] {(byte) 0xa9, '"'}, true, 0),
            frame(0x81, utf("\u00e9"), true, 0), frame(0x81, new byte[0], true, 0), frame(0x81, utf("[" + " ".repeat(65534) + "]"), true, 0), frame(0x81, utf("[" + " ".repeat(65535) + "]"), true, 0), frame(0x01, utf("[" + " ".repeat(40000)), true, 0) + frame(0x80, utf(" ".repeat(20000) + "]"), true, 0), frame(0x01, utf("[" + " ".repeat(40000)), true, 0) + frame(0x80, utf(" ".repeat(30000) + "]"), true, 0), "81fe0005" + "01020304" + "0000000000", "81ff0000000000000005" + "01020304" + "0000000000", "81ffffffffffffffffff" + "01020304", "81ff00000000ffffffff01020304", frame(0x82, new byte[0], true, 0), frame(0x02, utf("ab"), true, 0) + frame(0x80, utf("cd"), true, 0),
            frame(0x81, utf("{\"id\":1,\"method\":\"minecraft:rpc.discover\"}"), true, 0), frame(0x81, utf("{"), true, 0),
        };
        for (String f : frames) {
            all.add(wire("", List.of(good, f, frame(0x81, utf(ask), true, 0), "!started")));
            if (f.length() < 400) { List<String> bytes = new ArrayList<>(List.of(good)); for (int i = 0; i < f.length(); i += 2) bytes.add(f.substring(i, i + 2)); bytes.add(frame(0x81, utf(ask), true, 0)); all.add(wire("", bytes)); }
        }
        for (String h : ODD_HEADS) { all.add(wire("", List.of(hex(h), frame(0x81, utf(ask), true, 0)))); }
        all.add(wire("", List.of(hex(upgrade("HEAD /x HTTP/1.1", GOOD) + upgrade("GET / HTTP/1.1", GOOD[5])))));
        all.add(wire("", List.of(hex(upgrade("GET /x HTTP/1.1", GOOD[5]).repeat(128)), good)));
        all.add(wire("", List.of(hex(upgrade("GET /x HTTP/1.1", GOOD[5]).repeat(127)), good)));
        all.add(wire("", List.of(hex(upgrade("GET /x HTTP/1.1", GOOD[5]).repeat(140)), good)));
        for (int n = 0; n < 4000; n++) all.add(anyRequest());
        for (int n = 0; n < 3000; n++) all.add(anyFrames(good));
        try (BufferedWriter w = Files.newBufferedWriter(out)) { for (JsonObject o : all) { w.write(o.toString()); w.newLine(); } }
        System.err.println("wire: " + all.size());
    }

    // ---- requests changed at random ----

    static String pick(String... of) { return ManageCases.pick(of); }
    static boolean one(int in) { return ManageCases.random.nextInt(in) == 0; }
    static String ask() { return pick("{\"id\":1,\"method\":\"minecraft:serversettings/motd\"}", "{\"id\":2,\"method\":\"minecraft:serversettings/motd/set\",\"params\":[\"\u00e9\u20ac\ud83d\ude00\"]}", "{\"method\":\"minecraft:serversettings/motd/set\",\"params\":[\"x\"]}", "{\"id\":3,\"method\":\"minecraft:server/save\",\"params\":[true]}", "[", "1", "[1]", "{\"id\":9,\"method\":\"minecraft:players\"}", ""); }

    static final String[] ODD_HEADS = {
        // The oldest protocol, in its two forms, and what may be wrong with it.
        old("Origin: http://x"), old("Origin: http://x\r\nWebSocket-Protocol: chat"), old(""), old("Origin: http://x").replace("Upgrade: WebSocket", "Upgrade: h2c"), old("Origin: http://x").replace("GET", "PUT"),
        old("Origin: http://x\r\nSec-WebSocket-Key1: 4 @1  46546xW%0l 1 5\r\nSec-WebSocket-Key2: 12998 5 Y3 1  .P00") + "^n:ds[4U",
        old("Origin: http://x\r\nSec-WebSocket-Key1: 4 @1  46546xW%0l 1 5\r\nSec-WebSocket-Key2: 12998 5 Y3 1  .P00") + "^n:",
        old("Origin: http://x\r\nSec-WebSocket-Key1: 4 @1  46546xW%0l 1 5\r\nSec-WebSocket-Key2: 12998 5 Y3 1  .P00\r\nContent-Length: 0"),
        old("Origin: http://x\r\nSec-WebSocket-Key1: 4 @1  46546xW%0l 1 5\r\nSec-WebSocket-Key2: 12998 5 Y3 1  .P00\r\nContent-Length: 12") + "^n:ds[4U1234",
        old("Origin: http://x\r\nSec-WebSocket-Key1: 1\r\nSec-WebSocket-Key2: 1 ") + "^n:ds[4U", old("Origin: http://x\r\nSec-WebSocket-Key1: x x\r\nSec-WebSocket-Key2: 1 1") + "^n:ds[4U",
        old("Origin: http://x\r\nSec-WebSocket-Key1: 99999999999999999999 1\r\nSec-WebSocket-Key2: 1 1") + "^n:ds[4U", old("Origin: http://x\r\nSec-WebSocket-Key1: 9999999999999 1\r\nSec-WebSocket-Key2: 1 1") + "^n:ds[4U",
        old("Sec-WebSocket-Key1: 1 1\r\nSec-WebSocket-Key2: 1 1") + "^n:ds[4U", old("Origin: http://x\r\nSec-WebSocket-Key1: 1 1\r\nSec-WebSocket-Key2: 1 1\r\nSec-WebSocket-Protocol: a").replace("Host: h\r\n", "") + "^n:ds[4U",
        old("Origin: http://x\r\nSec-WebSocket-Key1: 1 1"),
    };
    static String old(String more) { return upgrade("GET / HTTP/1.1", "Host: h", "Upgrade: WebSocket", "Connection: Upgrade", "Authorization: Bearer " + ManageCases.SECRET) .replace("\r\n\r\n", more.isEmpty() ? "\r\n\r\n" : "\r\n" + more + "\r\n\r\n"); }

    static final String[] LINES = {"GET / HTTP/1.1", "GET / HTTP/1.1", "GET / HTTP/1.1", "GET / HTTP/1.1", "GET / HTTP/1.1", "GET / HTTP/1.1", "HEAD / HTTP/1.1", "GET /x HTTP/1.1", "HEAD /x HTTP/1.1", "POST / HTTP/1.1", "CONNECT / HTTP/1.1", "GET / HTTP/1.0", "GET / http/1.1", "GET / HTTP/2.0", "GET / HTTP/0.9", "GET /", "G(T / HTTP/1.1", "GET\t/\tHTTP/1.1", " GET / HTTP/1.1", "GET / HTTP/1.1 ", "GET / HTTP/1:1", "GET / HTTP/1.x", "GET / HTTP/\u00b9.1", "GET  / HTTP/1.1\u0000"};
    static final String[] MORE = {
        "X: y", "Expect: 100-continue", "Expect: 100-Continue", "Expect: x", "Expect: 100-continue, x", "Expect:", "Content-Length: 0", "Content-Length: 3", "Content-Length: 65536", "Content-Length: 65537", "Content-Length: 70000", "content-length: 03", "Content-Length: +3", "Content-Length: -3", "Content-Length: 3, 3", "Content-Length: 3\r\nContent-Length: 3", "Content-Length: 3 3", "Content-Length: 99999999999999999999", "Content-Length: 9223372036854775807", "Content-Length:",
        "Transfer-Encoding: chunked", "Transfer-Encoding: Chunked", "Transfer-Encoding: gzip, chunked", "Transfer-Encoding: chunked, gzip", "Transfer-Encoding: chunked, chunked", "Transfer-Encoding: gzip", "Transfer-Encoding: chunked,", "Transfer-Encoding:", "Transfer-Encoding: gzip\r\nTransfer-Encoding: chunked",
        "Connection: close", "Connection: Upgrade, close", "Connection: ,upgrade,", "Connection: upgrade\r\nConnection: close", "Upgrade: websocket, x", "Upgrade: x\r\nUpgrade: websocket", "Upgrade: \u00a0websocket", "Sec-WebSocket-Version: 13", "Sec-WebSocket-Version: 8", "Sec-WebSocket-Version: 12", "Sec-WebSocket-Version:", "Sec-WebSocket-Key: a", "Sec-WebSocket-Key: \u00e9\u00ff", "Sec-WebSocket-Protocol: minecraft-v1," + ManageCases.SECRET, "Sec-WebSocket-Protocol: minecraft-v1,", "Sec-WebSocket-Protocol: minecraft-v1,x",
        "Origin: http://ok", "Origin: http://no", "Origin:", "Authorization: Bearer x", "Authorization: Bearer \t" + ManageCases.SECRET + " \t", "Authorization: Bearer", "Authorization: Bearer " + ManageCases.SECRET, "Authorization: Bearer\r\n " + ManageCases.SECRET, "Sec-WebSocket-Key1: 1 2 3", "Sec-WebSocket-Key2: 4 5 6", " continued", "\tcontinued", ": x", "X", "X : y", "X\t: y", "X:", "X: \u0000", "X: a\u0001", "X: a\u007f", "X: \u0085", "X: \u000b y", "X:\u001f", "X: a\r", "X: \u00a0a", "\u00e9: x", "X{: y", "\u0000X: y", "X: a\tb", "Te: x", "WebSocket-Protocol: chat",
    };
    static final String[] BODIES = {"", "", "", "abc", "abcdef", "3\r\nabc\r\n0\r\n\r\n", "0\r\n\r\n", "0\r\nX: y\r\n z\r\nContent-Length: 5\r\n\r\n", "3;a=b;c=\"d\\\"e\"\r\nabc\r\n0;x\r\n\r\n", "3;a=\"b\r\nabc\r\n0\r\n\r\n", "3;=\r\nabc\r\n0\r\n\r\n", ";a\r\nabc\r\n", "3 \r\nabc\r\n0\r\n\r\n", "3 ;a\r\nabc\r\n0\r\n\r\n", "g\r\n", "\r\n", "3\nabc\r\n", "3\r\nabcd\r\n", "80000000\r\n", "7fffffff\r\n", "10001\r\n" + "a".repeat(65537) + "\r\n0\r\n\r\n", "0\r\nX\r\n\r\n", "0\r\nX: \u0000\r\n\r\n", "00000003\r\nabc\r\n0\r\n\n", "3;a=b\"\r\nabc\r\n0\r\n\r\n", "3;a=b c\r\nabc\r\n0\r\n\r\n", "3;a=(\r\n", "3;a;b=\t\"\u00e9\"\t;c\r\nabc\r\n0\r\n\r\n", "3\r\nab"};

    static String anyHead() {
        List<String> heads = new ArrayList<>(List.of(GOOD));
        if (one(5)) { heads.set(5, "Sec-WebSocket-Protocol: minecraft-v1," + ManageCases.SECRET); heads.add("Origin: http://ok"); }
        if (one(12)) { heads.remove(4); heads.set(3, "Origin: http://o"); if (one(2)) { heads.add("Sec-WebSocket-Key1: 12 3 4"); heads.add("Sec-WebSocket-Key2: 56 7 8"); } }
        if (one(3)) Collections.shuffle(heads, ManageCases.random);
        for (int k = ManageCases.random.nextInt(3); k > 0; k--) heads.add(ManageCases.random.nextInt(heads.size() + 1), pick(MORE));
        if (one(8)) heads.remove(ManageCases.random.nextInt(heads.size()));
        if (one(8)) { int at = ManageCases.random.nextInt(heads.size()); heads.set(at, heads.get(at).toLowerCase(Locale.ROOT)); }
        if (one(60)) heads.add(ManageCases.random.nextInt(heads.size() + 1), "X: " + "x".repeat(7800 + ManageCases.random.nextInt(400)));
        String line = one(120) ? "GET /" + "a".repeat(4070 + ManageCases.random.nextInt(20)) + " HTTP/1.1" : pick(LINES);
        return upgrade(line, heads.toArray(new String[0]));
    }
    static String changed(String s) {
        StringBuilder b = new StringBuilder(s);
        for (int k = 1 + ManageCases.random.nextInt(2); k > 0 && b.length() > 0; k--) {
            int at = ManageCases.random.nextInt(b.length());
            String c = pick("\r", "\n", "\r\n", " ", "\t", ":", "\u0000", ",", "x", "\u00ff", "\u000b", "\u007f", "/", "1", "\u0085", ";");
            switch (ManageCases.random.nextInt(4)) { case 0 -> b.deleteCharAt(at); case 1 -> b.replace(at, at + 1, c); case 2 -> b.insert(at, c); default -> { int to = Math.min(b.length(), at + ManageCases.random.nextInt(20)); b.delete(at, to); } }
        }
        return b.toString();
    }
    // Cut into pieces at random, with time between some.
    static List<String> pieces(String hex) {
        List<String> out = new ArrayList<>();
        int cuts = one(2) ? 0 : 1 + ManageCases.random.nextInt(4), from = 0;
        TreeSet<Integer> at = new TreeSet<>();
        for (int i = 0; i < cuts && hex.length() > 2; i++) at.add(2 * (1 + ManageCases.random.nextInt(hex.length() / 2)));
        for (int x : at) if (x > from) { out.add(hex.substring(from, x)); from = x; if (one(12)) out.add("+" + pick("1", "4000", "5000", "9000", "10000")); }
        if (from < hex.length()) out.add(hex.substring(from));
        return out;
    }
    static JsonObject anyRequest() throws Exception {
        String all = one(15) ? pick("\r\n", " ", "\u0000\r\n", "x\r\n", "\n") : "";
        for (int k = one(6) ? 2 + ManageCases.random.nextInt(3) : 1; k > 0; k--) { String h = anyHead(); if (one(3)) h = changed(h); if (one(25)) h = h.replace("\r\n", "\n"); all += h + (one(3) ? pick(BODIES) : ""); }
        List<String> in = pieces(hex(all));
        in.add(frame(0x81, utf("{\"id\":1,\"method\":\"minecraft:serversettings/motd\"}"), true, 0));
        if (one(4)) in.add(hex(upgrade("GET / HTTP/1.1", GOOD)));
        if (one(8)) in.add("+" + pick("9000", "10000", "10001"));
        return wire(pick("", "http://ok", "http://a,http://ok"), in);
    }

    // ---- frames changed at random ----

    static byte[] raw(int... b) { byte[] out = new byte[b.length]; for (int i = 0; i < b.length; i++) out[i] = (byte) b[i]; return out; }
    static String anyFrame() {
        int kind = ManageCases.random.nextInt(24);
        byte[] text = utf(ask());
        switch (kind) {
            case 0: case 1: case 2: case 3: case 4: case 5: return frame(0x81, text, true, pickLength());
            case 6: case 7: case 8: {
                int at = ManageCases.random.nextInt(text.length + 1), first = one(5) ? 2 : 1;
                String mid = one(3) ? frame(0x89, utf("p"), true, 0) : one(3) ? frame(0x8a, utf("q"), true, 0) : one(4) ? frame(0x00, new byte[0], true, 0) : "";
                return frame(first, Arrays.copyOf(text, at), true, 0) + mid + (one(12) ? "" : frame(0x80, Arrays.copyOfRange(text, at, text.length), true, 0));
            }
            case 9: return frame(0x89, utf(pick("", "ping")), true, 0);
            case 10: return frame(0x8a, utf(pick("", "pong")), true, 0);
            case 11: return frame(0x82, text, true, 0);
            case 12: { byte[] b = ManageCases.random.nextInt(3) == 0 ? raw(3, 0xe8, 0xc3, 0x28) : raw(ManageCases.random.nextInt(256), ManageCases.random.nextInt(256), 'x'); return frame(0x88, Arrays.copyOf(b, ManageCases.random.nextInt(b.length + 1)), true, 0); }
            case 13: { int code = Integer.parseInt(pick("999", "1000", "1003", "1004", "1005", "1006", "1007", "1014", "1015", "2999", "3000", "4999", "5000", "32767", "32768", "65535")); return frame(0x88, raw(code >> 8, code), true, 0); }
            case 14: case 15: case 16: { byte[] b = pickBytes(); return one(2) ? frame(0x81, b, true, 0) : frame(0x01, b, true, 0) + frame(one(2) ? 0x80 : 0x00, pickBytes(), true, 0); }
            case 17: return frame(ManageCases.random.nextInt(256), text, !one(4), pickLength());
            case 18: if (!one(12)) return frame(0x81, text, true, 0); return frame(0x01, new byte[40000], true, 0) + frame(one(2) ? 0x80 : 0, new byte[25536 + ManageCases.random.nextInt(2)], true, 0);
            case 19: { String f = frame(0x81, text, true, 0); int at = 2 * ManageCases.random.nextInt(f.length() / 2); return f.substring(0, at) + String.format("%02x", ManageCases.random.nextInt(256)) + f.substring(at + 2); }
            default: return frame(0x81, text, true, 0);
        }
    }
    static int pickLength() { return one(12) ? one(2) ? 16 : 64 : 0; }
    static byte[] pickBytes() {
        return switch (ManageCases.random.nextInt(14)) {
            case 0 -> raw(0xc3); case 1 -> raw(0xa9); case 2 -> raw('"', 0xe2, 0x82); case 3 -> raw(0xac, '"'); case 4 -> raw(0xf0, 0x9f, 0x98); case 5 -> raw(0x80); case 6 -> raw(0xf4, 0x90, 0x80, 0x80);
            case 7 -> raw(0xc0, 0x80); case 8 -> raw(0xe0, 0x9f, 0xbf); case 9 -> raw(0xf0, 0x8f, 0xbf, 0xbf); case 10 -> raw(0xef, 0xbf, 0xbf); case 11 -> raw(0xf8); case 12 -> new byte[0]; default -> raw('1');
        };
    }
    static JsonObject oldFrames() throws Exception {
        String all = "";
        for (int k = 1 + ManageCases.random.nextInt(4); k > 0; k--) all += switch (ManageCases.random.nextInt(9)) {
            case 0 -> "ff00"; case 1 -> "80" + pick("00", "0161", "0261", "8001" + "61", "800161", "ffff7f", "818080808080808001", "808080808080808001"); case 2 -> "01" + hex("[") + "ff"; case 3 -> "00" + HexFormat.of().formatHex(pickBytes()) + "ff"; case 4 -> "00" + HexFormat.of().formatHex(utf(ask())) + pick("", "80"); case 5 -> one(8) ? "00" + "20".repeat(65536 + ManageCases.random.nextInt(2)) + pick("ff", "") : "7f31ff";
            default -> "00" + HexFormat.of().formatHex(utf(ask())) + "ff";
        };
        List<String> in = new ArrayList<>(List.of(hex(ODD_HEADS[pick("0", "5").charAt(0) - '0'])));
        in.addAll(pieces(all));
        if (one(2)) in.add("!started");
        in.add("00" + HexFormat.of().formatHex(utf("{\"id\":7,\"method\":\"minecraft:serversettings/motd\"}")) + "ff");
        return wire("", in);
    }
    static JsonObject anyFrames(String good) throws Exception {
        String all = "";
        for (int k = 1 + ManageCases.random.nextInt(4); k > 0; k--) all += anyFrame();
        if (one(12)) return oldFrames();
        List<String> in = new ArrayList<>(List.of(one(15) ? hex(upgrade("GET / HTTP/1.1", GOOD).replace(": 13", ": 8")) : good));
        in.addAll(pieces(all));
        if (one(3)) in.add("!started");
        in.add(frame(0x81, utf("{\"id\":7,\"method\":\"minecraft:serversettings/motd\"}"), true, 0));
        return wire("", in);
    }
}
