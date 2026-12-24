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

// Records what vanilla's management server answers, with its own connection, handlers and methods over a made-up server
// (ManageServer.java). Nothing listens on a port and no Minecraft server is started.
//
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" ManageCases.java SCRATCH OUT SECONDS SEED
//
// The tests read ~/.cache/bmc-ref/fixtures/mcmanage/calls.jsonl and wire.jsonl. OUT/calls.jsonl has cases of one
// connection: {"pre": the server isn't there yet, "in": [texts], "out": [[texts sent after each]], "log": [[level, text]],
// "did": [what was done to the server]}. A text of "in" that starts with "!" is a notification: see `notice`.
// OUT/wire.jsonl has cases of bytes: {"in": [hex, "." when the client leaves, "+" a time in ms or "!" a notification], "out": [hex, "(closed)"], "log", "did", "origins": allowed ones}.
public class ManageCases {
    static final String SECRET = "abcdefghijABCDEFGHIJ0123456789abcdefghij";
    static final List<String[]> LOGS = new ArrayList<>();
    static Random random;
    static EventLoopGroup group;
    static Path scratch;

    static final class Wire extends EmbeddedChannel {
        Wire(ChannelHandler h) { super(h); }
        protected SocketAddress remoteAddress0() { return isActive() ? new InetSocketAddress(InetAddress.getLoopbackAddress(), 5000) : null; }
    }

    static final class Run {
        NotificationManager notices = new NotificationManager();
        ManagementServer rpc;
        ManageServer server;
        MinecraftApi api;
        Wire channel;
        Run(boolean pre, boolean bytes, String origins) throws Exception {
            Field f = Connection.class.getDeclaredField("CONNECTION_ID_COUNTER");
            f.setAccessible(true);
            ((AtomicInteger) f.get(null)).set(0);
            LOGS.clear();
            ManageServer.DONE.clear();
            AuthenticationHandler auth = new AuthenticationHandler(new SecurityConfig(SECRET), origins);
            rpc = new ManagementServer(HostAndPort.fromParts("localhost", 0), auth, group);
            api = MinecraftApi.of(notices);
            notices.registerService(new JsonRpcNotificationService(api, rpc));
            server = ManageServer.make(scratch, notices, rpc);
            if (!pre) notices.setServer(server);
            channel = new Wire(new ChannelInitializer<Channel>() {
                protected void initChannel(Channel c) {
                    ChannelPipeline p = c.pipeline();
                    // The order of `ManagementServer.start`.
                    if (bytes) p.addLast(new HttpServerCodec()).addLast(auth).addLast(new HttpObjectAggregator(65536)).addLast(new WebSocketServerProtocolHandler("/"))
                        .addLast(new HandshakeTimeoutHandler(10000)).addLast(new WebSocketFrameAggregator(65536));
                    p.addLast(new WebSocketToJsonCodec()).addLast(new JsonToWebSocketEncoder()).addLast(new Connection(c, rpc, api, new JsonRpcLogger()));
                    // Where the pipeline ends, and what no handler took is logged.
                    if (bytes) p.addLast(new ChannelInboundHandlerAdapter() { public void exceptionCaught(ChannelHandlerContext x, Throwable e) { LOGS.add(new String[] {"THROWN", String.valueOf(e).replaceAll("Promise@[0-9a-f]+", "Promise@0")}); } });
                }
            });
        }
        List<String> sent() {
            List<String> out = new ArrayList<>();
            for (Object o; (o = channel.readOutbound()) != null; ) out.add(inOrder(((TextWebSocketFrame) o).text()));
            return out;
        }
        void end() { rpc.scheduleHeartbeat(notices, 0); try { channel.finishAndReleaseAll(); } catch (Exception e) {} }
    }

    // Vanilla lists game rules by the addresses of their objects, another order in every run. Here they stand as in their registry.
    static String inOrder(String text) {
        if (!text.contains("{\"type\":\"") || !text.contains("\"result\":[{\"type\"")) return text;
        JsonElement all = JsonParser.parseString(text);
        for (JsonElement e : all.isJsonArray() ? all.getAsJsonArray().asList() : List.of(all)) {
            JsonObject answer = e.getAsJsonObject();
            if (!answer.has("result") || !answer.get("result").isJsonArray() || answer.getAsJsonArray("result").isEmpty() || !answer.getAsJsonArray("result").get(0).getAsJsonObject().has("key")) continue;
            List<JsonElement> rules = new ArrayList<>(answer.getAsJsonArray("result").asList());
            List<String> keys = new ArrayList<>();
            BuiltInRegistries.GAME_RULE.stream().forEach(r -> keys.add(BuiltInRegistries.GAME_RULE.getKey(r).toString()));
            rules.sort(Comparator.comparingInt(x -> keys.indexOf(x.getAsJsonObject().get("key").getAsString())));
            JsonArray sorted = new JsonArray();
            rules.forEach(sorted::add);
            answer.add("result", sorted);
        }
        return all.toString();
    }

    static <T> T pick(List<T> of) { return of.get(random.nextInt(of.size())); }
    static String pick(String... of) { return of[random.nextInt(of.length)]; }

    // ---- requests ----

    static final Map<String, String[]> PARAMS = new HashMap<>();
    static String person() {
        String[] p = ManageServer.PEOPLE[random.nextInt(ManageServer.PEOPLE.length)];
        return switch (random.nextInt(9)) {
            case 0, 1 -> "{\"name\":\"" + p[0] + "\"}";
            case 2 -> "{\"name\":\"" + p[0].toUpperCase() + "\"}";
            case 3, 4 -> "{\"id\":\"" + p[1] + "\"}";
            case 5 -> "{\"id\":\"" + p[1] + "\",\"name\":\"Other\"}";
            case 6 -> pick("{}", "{\"name\":\"Nobody\"}", "{\"id\":\"99999999-0000-0000-0000-000000000000\"}", "{\"id\":\"1-2-3-4-5\"}", "{\"id\":\"" + pick("", "1-2-3-4", "1-2-3-4-5-6", "1--3-4-5", "+1-2-3-4-5", "+-2-3-4-5", "g-2-3-4-5", "1-2-3-4-5\\u00e9", "12345678123456789-2-3-4-5", "11111111-2222-3333-4444-5555555555555", "11111111111122223333444455555555", "ffffffffffffffff-1-1-1-1", "7fffffffffffffff-2-3-4-5", "1-2-3-4-000000000000000000005", "11111111-2222-3333-4444-55555555555G", "ANN", "EEEEEEEE-1111-4111-8111-111111111111") + "\"}", "{\"id\":null,\"name\":\"Ann\"}", "{\"id\":\"zz\",\"name\":\"Ann\"}", "{\"id\":[1,2,3,4]}", "{\"name\":5}");
            default -> "{\"id\":\"" + p[1] + "\",\"name\":\"" + p[0] + "\"}";
        };
    }
    static String optional(String... fields) {
        StringBuilder b = new StringBuilder();
        for (String f : fields) if (random.nextInt(2) == 0) b.append(',').append(f);
        return b.toString();
    }
    static String expires() {
        return "\"expires\":" + pick("\"2030-01-02T03:04:05Z\"", "\"2030-01-02T03:04:05.678Z\"", "\"2030-01-02T03:04:05.678901Z\"", "\"2030-01-02T03:04:05.123456789Z\"", "\"1999-12-31T23:59:60Z\"", "\"2030-01-02T24:00:00Z\"", "\"2030-01-02\"", "\"2030-01-02T03:04:05+01:00\"",
            "\"forever\"", "\"+1000000001-01-01T00:00:00Z\"", "\"-9999999999-01-01T00:00:00Z\"", "\"+9999999999-12-31T00:00:00.5Z\"", "\"+292278994-08-17T07:12:55.807Z\"", "\"+292278994-08-17T07:12:55.808Z\"", "\"-292275055-05-16T16:47:04.192Z\"", "\"-292275055-05-16T16:47:04.191Z\"", "\"2030-01-02T03:04:05+18:00\"", "\"2030-01-02T03:04:05-18:00:01\"", "\"2030-01-02T03:04:05+24:00\"", "\"2030-01-02T03:04:05+0100\"", "\"2030-01-02T03:04:05-01:02:03\"", "\"2030-01-02T03:04:05-01:02:\"", "\"2030-01-02T03:04:05-01:62\"", "\"2030-01-02T03:04:05\"", "\"2030-01-02T03:04:05Zx\"", "\"-0000-01-02T03:04:05Z\"", "\"+2030-01-02T03:04:05Z\"", "\"12030-01-02T03:04:05Z\"", "\"230-01-02T03:04:05Z\"", "\"+-230-01-02T03:04:05Z\"", "\"2030-1-02T03:04:05Z\"", "\"2030/01-02T03:04:05Z\"", "\"\"", "\"Z\"", "\"2030-01-02T23:59:60Z\"", "\"2030-01-02T22:59:60Z\"", "\"2030-01-02T24:00:01Z\"", "\"2030-01-02 03:04:05Z\"", "\"2030-01-02T03:04:05.1234567891Z\"", "\"1900-02-29T00:00:00Z\"", "\"2030-00-10T00:00:00Z\"", "\"2030-04-31T00:00:00Z\"", "\"2030-01-02T03:04:05Zyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyy\"", "\"\\ud83d\\ude002030\"", "\"-12030-01-02T03:04:05.01Z\"", "\"-0005-01-02T03:04:05Z\"", "\"+10000-01-01T00:00:00Z\"", "\"-0001-01-01T00:00:00Z\"", "\"2030-02-30T00:00:00Z\"", "\"2000-02-29T00:00:00Z\"", "\"2030-01-02t03:04:05z\"", "\"2030-01-02T03:04Z\"", "5", "\"+1000000000-12-31T23:59:59.999999999Z\"", "\"1969-12-31T23:59:59.5Z\"", "\"2030-13-01T00:00:00Z\"", "\"2030-01-02T03:04:05.Z\"", "\"2030-01-02T03:04:05.5000Z\"", "\"0000-01-01T00:00:00Z\"", "\"2030-01-02T25:00:00Z\"", "\"2030-01-02T03:04:05-01:30\"", "\"\"");
    }
    static String ip() { return "\"" + pick("10.0.0.1", "10.0.0.2", "10.0.0.3", "::1", "0:0:0:0:0:0:0:1", "1.2.3", "localhost", "", "1.2.3.4", "fe80::1%eth0", "::ffff:1.2.3.4", "01.2.3.4", "256.1.1.1", "2001:DB8::1", "1::2::3", "[::1]", "::", "1.2.3.4 ") + "\""; }
    static String message() {
        return pick("{\"literal\":\"hi\"}", "{\"translatable\":\"a.b\"}", "{\"translatable\":\"a.b\",\"translatableParams\":[\"x\",\"y\"]}", "{\"literal\":\"hi\",\"translatable\":\"t\"}", "{}", "{\"translatableParams\":[\"x\"]}", "{\"translatable\":\"a %s\",\"translatableParams\":[1]}", "{\"literal\":\"\\u00a7cred \\\"q\\\"\"}",
            "{\"translatable\":\"a.b\",\"translatableParams\":[]}", "{\"literal\":5}", "\"hi\"", "{\"translatable\":\"multiplayer.player.joined\",\"translatableParams\":[\"Ann\"]}", "{\"translatable\":\"death.attack.arrow\",\"translatableParams\":[\"Ann\"]}", "{\"translatable\":\"commands.op.success\",\"translatableParams\":[\"A\",\"B\"]}", "{\"translatable\":\"%s and %2$s%%\",\"translatableParams\":[\"p\",\"q\"]}");
    }
    static String list(java.util.function.Supplier<String> of) {
        StringBuilder b = new StringBuilder("[");
        for (int n = pick("0", "1", "1", "1", "2", "3", "5").charAt(0) - '0', i = 0; i < n; i++) b.append(i > 0 ? "," : "").append(of.get());
        return b.append("]").toString();
    }
    static String ban(String key) { return "{" + key + optional("\"reason\":\"" + pick("r", "", "bad \u00e9") + "\"", "\"source\":\"" + pick("S", "") + "\"", expires()) + "}"; }
    static String whole() { return pick("0", "1", "5", "9", "10", "11", "20", "1000", "1001", "-1", "2147483647", "2147483648", "-2147483648", "1.5", "1e2", "\"5\"", "true", "null", "[]", "9223372036854775808"); }
    static String flag() { return pick("true", "false", "true", "false", "true", "false", "1", "\"true\"", "null", "{}"); }

    static String param(String method) {
        if (random.nextInt(25) == 0) return pick("null", "[]", "{}", "5", "\"x\"", "true", "[null]", "[5]", "[[]]", "[{}]");
        String m = method.replace("minecraft:", "");
        return switch (m) {
            case "allowlist/set", "allowlist/add", "allowlist/remove", "bans/remove", "operators/remove" -> list(ManageCases::person);
            case "bans/set", "bans/add" -> list(() -> ban("\"player\":" + person()));
            case "ip_bans/set" -> list(() -> ban("\"ip\":" + ip()));
            case "ip_bans/add" -> list(() -> { String s = ban(random.nextInt(3) == 0 ? "\"player\":" + person() : "\"ip\":" + ip()); return random.nextInt(8) == 0 ? "{\"player\":" + person() + ",\"ip\":" + ip() + "}" : s; });
            case "ip_bans/remove" -> list(ManageCases::ip);
            // One at a time where the order would hang on an enum's address.
            case "operators/add" -> list(() -> operator());
            case "operators/set" -> "[" + (random.nextInt(4) == 0 ? "" : operator()) + "]";
            case "players/kick" -> list(() -> "{\"player\":" + person() + optional("\"message\":" + message()) + "}");
            case "server/system_message" -> "{\"message\":" + message() + ",\"overlay\":" + flag() + optional("\"receivingPlayers\":" + (random.nextInt(8) == 0 ? "5" : list(ManageCases::person))) + "}";
            case "gamerules/update" -> "{\"key\":\"" + rule() + "\",\"value\":" + (random.nextBoolean() ? flag() : whole()) + "}";
            case "serversettings/difficulty/set" -> pick("\"peaceful\"", "\"easy\"", "\"normal\"", "\"hard\"", "\"HARD\"", "2", "\"x\"");
            case "serversettings/game_mode/set" -> pick("\"survival\"", "\"creative\"", "\"adventure\"", "\"spectator\"", "\"x\"", "1");
            case "serversettings/motd/set" -> pick("\"new\"", "\"\"", "\"a\\nb\"", "5", "\"\\u00a7a \\\\ {}\"", "null", "\"<b>&'=\\u2028\"");
            case "server/save", "serversettings/autosave/set", "serversettings/enforce_allowlist/set", "serversettings/use_allowlist/set", "serversettings/allow_flight/set", "serversettings/force_game_mode/set", "serversettings/accept_transfers/set", "serversettings/hide_online_players/set", "serversettings/status_replies/set" -> flag();
            default -> whole();
        };
    }
    static String operator() { return "{\"player\":" + person() + optional("\"permissionLevel\":" + pick("0", "1", "2", "3", "4", "5", "-1", "\"1\""), "\"bypassesPlayerLimit\":" + flag()) + "}"; }
    static String rule() {
        if (random.nextInt(8) == 0) return pick("nothing", "minecraft:keep_inventory", "Bad Name", "a:b", "keepInventory", "");
        var ids = new ArrayList<>(BuiltInRegistries.GAME_RULE.keySet());
        return "minecraft:" + pick(ids).getPath();
    }

    static JsonElement any(int depth) {
        return switch (random.nextInt(depth > 1 ? 6 : 8)) {
            case 0 -> new JsonPrimitive(random.nextInt(5) - 1);
            case 1 -> new JsonPrimitive(random.nextBoolean());
            case 2 -> new JsonPrimitive(pick("", "x", "Ann", "10.0.0.1", "minecraft:keep_inventory"));
            case 3 -> JsonNull.INSTANCE;
            case 4 -> new JsonObject();
            case 5 -> new JsonPrimitive(1.5);
            case 6 -> { JsonArray a = new JsonArray(); for (int i = random.nextInt(3); i >= 0; i--) a.add(any(depth + 1)); yield a; }
            default -> { JsonObject o = new JsonObject(); for (int i = random.nextInt(3); i >= 0; i--) o.add(pick("id", "name", "player", "ip", "key", "value", "x"), any(depth + 1)); yield o; }
        };
    }
    static void change(JsonElement e) {
        List<Runnable> all = new ArrayList<>();
        walk(e, all);
        if (!all.isEmpty()) pick(all).run();
    }
    static void walk(JsonElement e, List<Runnable> out) {
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            for (int i = 0; i < a.size(); i++) { int at = i; out.add(() -> a.set(at, any(0))); out.add(() -> a.remove(at)); walk(a.get(i), out); }
            out.add(() -> a.add(any(0)));
        } else if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            for (String k : o.keySet()) { out.add(() -> o.add(k, any(0))); out.add(() -> o.remove(k)); walk(o.get(k), out); }
            out.add(() -> o.add(pick("id", "method", "params", "result", "error", "extra"), any(0)));
        }
    }

    static String request(List<String> methods) {
        String m = pick(methods);
        var found = BuiltInRegistries.INCOMING_RPC_METHOD.getOptional(net.minecraft.resources.Identifier.parse(m));
        String shown = switch (random.nextInt(24)) { case 0 -> m.replace("minecraft:", ""); case 1 -> pick("x", "a:b", "Bad Name", "", "minecraft:notification/server/started", "minecraft:Allowlist"); default -> m; };
        String id = switch (random.nextInt(14)) { case 0 -> ""; case 1 -> "\"id\":null,"; case 2 -> "\"id\":\"s\\\"\\u00e9<\","; case 3 -> "\"id\":" + pick("1.50", "1e3", "-0", "12345678901234567890", "true", "{}", "[1]", "\"\"", "0") + ","; default -> "\"id\":" + random.nextInt(100) + ","; };
        String params = "";
        var info = found.get().info().params();
        if (info.isPresent()) {
            String p = param(m);
            params = switch (random.nextInt(10)) { case 0, 1, 2, 3 -> ",\"params\":[" + p + "]"; case 4, 5, 6, 7 -> ",\"params\":{\"" + info.get().name() + "\":" + p + "}"; case 8 -> ",\"params\":" + pick("[]", "{}", "[" + p + "," + p + "]", "null", "5", "{\"x\":" + p + "}", p); default -> ""; };
            if (random.nextInt(4) > 0 && (params.isEmpty())) params = ",\"params\":[" + p + "]";
        } else if (random.nextInt(6) == 0) params = ",\"params\":" + pick("[]", "{}", "null", "[1]", "5", "[null]");
        String text = "{" + (random.nextInt(10) == 0 ? "" : "\"jsonrpc\":\"" + pick("2.0", "2.0", "2.0", "1.0") + "\",") + id + "\"method\":\"" + shown + "\"" + params + "}";
        if (random.nextInt(6) == 0) try { JsonElement e = JsonParser.parseString(text); change(e); text = e.toString(); } catch (Exception e) {}
        return text;
    }

    static final String[] ODD = {
        "", " ", "null", "5", "\"x\"", "true", "[]", "[{}]", "[1]", "[null]", "{}", "{", "}", "[", "]", "{\"a\":}", "{\"a\" 1}", "{a:1}", "{'id':1,'method':'minecraft:players'}", "{\"id\":1;\"method\"=\"minecraft:players\"}", "{\"id\":1,\"method\":\"minecraft:players\"} x", "{\"id\":1,\"method\":\"minecraft:players\"}{}",
        "// c\n{\"id\":1,\"method\":\"minecraft:players\"}", "/* c */ {\"id\":1,\"method\":minecraft:players}", "# c\n{id:abc,method:'minecraft:players'}", "{\"id\":NaN,\"method\":\"minecraft:players\"}", "{\"id\":01,\"method\":\"minecraft:players\"}", "{\"id\":1,\"id\":2,\"method\":\"minecraft:players\"}", "{\"id\":TRUE,\"method\":\"minecraft:players\"}", "{\"id\":nUll,\"method\":\"minecraft:players\"}",
        "{\"id\":\"\\x\"}", "{\"id\":\"\\u12G4\"}", "{\"id\":\"abc", "{\"id\":\"a\\", "{\"id\":\"a\nb\\\nc\\'\",\"method\":\"minecraft:players\"}", "{\"id\":\"\\ud83d\",\"method\":\"minecraft:players\"}", "[1,2", "[1 2]", "[,]", "[1,,2]", "[1,]", "{,}", "{\"a\":1,}", "{\"a\":1,,}", "{\"id\":1:2}", ")]}'\n{\"id\":1,\"method\":\"minecraft:players\"}", "\ufeff{\"id\":1,\"method\":\"minecraft:players\"}", "/", "/x", "/* open", "a b", "'x", "{\"id\":1,\"method\":\"minecraft:players\"}//", "{\"id\":\"\\ud83d\\ude00\",\"method\":\"minecraft:players\"}", "{'a", "{\"a\"", "{\"a\":", "{\"a\":[", "{\"a\":[1", "{\"a\":{\"b\":[1,{\"c\":x y}]}}", "{\"id\":-,\"method\":\"minecraft:players\"}", "{\"id\":1.,\"method\":\"minecraft:players\"}", "{\"id\":+1,\"method\":\"minecraft:players\"}", "{\"id\":1\u00a0,\"method\":\"minecraft:players\"}", "{\"\":1}", "{\"id\":0x1F,\"method\":\"minecraft:players\"}", "\n\n  {\n \"a\": ?? }", "{\"a\\u0041\":1 \"b\"}",
        "{\"id\":1,\"result\":5}", "{\"id\":\"1\",\"result\":5}", "{\"id\":null,\"result\":5}", "{\"result\":5}", "{\"id\":1,\"error\":{\"code\":1}}", "{\"error\":{}}", "{\"id\":\"x\",\"error\":{\"a\":1}}", "{\"id\":1,\"error\":5}", "{\"id\":1,\"error\":null}", "{\"id\":1,\"method\":5}", "{\"id\":1,\"method\":null}", "{\"id\":1,\"method\":[]}", "{\"id\":1,\"method\":\"minecraft:players\",\"result\":1}", "{\"id\":1,\"method\":\"minecraft:players\",\"error\":{}}", "{\"id\":1,\"method\":\"minecraft:players\",\"result\":null}", "{\"id\":true,\"error\":{\"a\":\"b\"}}", "{\"id\":1.7,\"result\":[1]}", "{\"id\":99999999999,\"result\":[1]}", "{\"id\":1,\"error\":\"x\"}", "{\"id\":1,\"error\":[1]}", "{\"id\":{\"a\":1},\"result\":1}",
    };

    // ---- notifications ----

    static final String[] NOTICES = {"started", "stopping", "saving", "saved", "activity", "upgrade", "progress 0.0", "progress 0.5", "progress 0.33333334", "progress 1.0E-4", "progress 100.0", "progress 1.0E7", "finished", "failed why", "failed ", "joined Ann", "left bob", "heartbeat",
        "allow Ann", "allow Eve", "unallow Ann", "op Ann 3 true", "op Eve 0 false", "deop Ann", "ban Ann", "ban2 Eve", "pardon Ann", "banip 1.2.3.4", "banip2 ::1", "pardonip 1.2.3.4", "rule keep_inventory true", "rule random_tick_speed 7", "rule keep_inventory false"};

    static void notice(Run r, String what) {
        String[] w = what.split(" ", -1);
        NameAndId who = w.length > 1 ? ManageServer.find(false, null, w[1]).orElse(null) : null;
        var n = r.notices;
        switch (w[0]) {
            case "started" -> n.serverStarted();
            case "stopping" -> n.serverShuttingDown();
            case "saving" -> n.serverSaveStarted();
            case "saved" -> n.serverSaveCompleted();
            case "activity" -> n.serverActivityOccured();
            case "upgrade" -> n.worldUpgradeStarted();
            case "progress" -> n.worldUpgradeProgress(Float.parseFloat(w[1]));
            case "finished" -> n.worldUpgradeFinished();
            case "failed" -> n.worldUpgradeFailed(w[1]);
            case "joined" -> n.playerJoined(r.server.people.getPlayerByName(w[1]));
            case "left" -> n.playerLeft(r.server.people.getPlayerByName(w[1]));
            case "heartbeat" -> n.statusHeartbeat();
            case "allow" -> n.playerAddedToAllowlist(who);
            case "unallow" -> n.playerRemovedFromAllowlist(who);
            case "op" -> n.playerOped(new ServerOpListEntry(who, net.minecraft.server.permissions.LevelBasedPermissionSet.forLevel(net.minecraft.server.permissions.PermissionLevel.byId(Integer.parseInt(w[2]))), w[3].equals("true")));
            case "deop" -> n.playerDeoped(new ServerOpListEntry(who, net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER, false));
            case "ban" -> n.playerBanned(new UserBanListEntry(who));
            case "ban2" -> n.playerBanned(new UserBanListEntry(who, null, "Server", Date.from(java.time.Instant.parse("2030-01-02T03:04:05.120Z")), "why"));
            case "pardon" -> n.playerUnbanned(who);
            case "banip" -> n.ipBanned(new IpBanListEntry(w[1]));
            case "banip2" -> n.ipBanned(new IpBanListEntry(w[1], null, "Server", new Date(0), "why"));
            case "pardonip" -> n.ipUnbanned(w[1]);
            case "rule" -> { if (w[1].equals("keep_inventory")) n.onGameRuleChanged(GameRules.KEEP_INVENTORY, w[2].equals("true")); else n.onGameRuleChanged(GameRules.RANDOM_TICK_SPEED, Integer.parseInt(w[2])); }
            default -> throw new IllegalArgumentException(what);
        }
    }

    static JsonObject calls(boolean pre, List<String> in) throws Exception {
        Run r = new Run(pre, false, "");
        JsonObject row = new JsonObject();
        if (pre) row.addProperty("pre", true);
        JsonArray given = new JsonArray(), sent = new JsonArray();
        for (String text : in) {
            given.add(text);
            if (text.startsWith("!")) notice(r, text.substring(1));
            else try { r.channel.writeInbound(new TextWebSocketFrame(text)); r.channel.checkException(); } catch (Exception e) { LOGS.add(new String[] {"THROWN", String.valueOf(e)}); }
            JsonArray step = new JsonArray();
            r.sent().forEach(step::add);
            if (!r.channel.isOpen()) step.add("(closed)");
            sent.add(step);
            if (!r.channel.isOpen()) break;
        }
        row.add("in", given);
        row.add("out", sent);
        row.add("log", logs());
        JsonArray did = new JsonArray();
        ManageServer.DONE.forEach(did::add);
        row.add("did", did);
        r.end();
        return row;
    }

    static JsonArray logs() {
        JsonArray log = new JsonArray();
        for (String[] l : LOGS) { JsonArray a = new JsonArray(); a.add(l[0]); a.add(l[1]); log.add(a); }
        return log;
    }

    static final java.util.regex.Pattern VARIES = java.util.regex.Pattern.compile("\"(\\\\.|[^\"\\\\])*\"|-?[0-9][0-9.E+-]*|[a-z0-9_.-]+:[a-z0-9_/.-]*");

    static void record(Path out, long end) throws Exception {
        List<String> methods = new ArrayList<>();
        BuiltInRegistries.INCOMING_RPC_METHOD.keySet().forEach(i -> { if (!i.getPath().equals("rpc.discover")) methods.add(i.toString()); });
        Set<String> kinds = new HashSet<>();
        int n = 0, tried = 0;
        try (BufferedWriter w = Files.newBufferedWriter(out)) {
            List<JsonObject> fixed = new ArrayList<>();
            fixed.add(calls(false, List.of("{\"id\":1,\"method\":\"minecraft:rpc.discover\"}")));
            fixed.add(calls(true, List.of("{\"id\":1,\"method\":\"rpc.discover\",\"params\":[]}")));
            for (String odd : ODD) fixed.add(calls(false, List.of(odd, "{\"id\":2,\"method\":\"minecraft:serversettings/motd\"}")));
            for (String x : NOTICES) for (boolean pre : new boolean[] {false, true}) if (!(pre && x.startsWith("x"))) fixed.add(calls(pre, List.of("!" + x)));
            for (String m : methods) { fixed.add(calls(false, List.of("{\"id\":1,\"method\":\"" + m + "\"}"))); fixed.add(calls(true, List.of("{\"id\":1,\"method\":\"" + m + "\"}"))); }
            for (JsonObject o : fixed) { w.write(o.toString()); w.newLine(); n++; }
            String beat = "{\"id\":1,\"method\":\"minecraft:serversettings/status_heartbeat_interval/set\",\"params\":[%d]}";
            for (int[] x : new int[][] {{5, 0, 5, 5}, {0, 0, 5}, {5, 7}, {-1, 3, -1, -1}, {5, 0, 0}}) { List<String> in = new ArrayList<>(); for (int v : x) in.add(String.format(beat, v)); JsonObject row = calls(false, in); w.write(row.toString()); w.newLine(); n++; }
            while (System.nanoTime() < end) {
                List<String> in = new ArrayList<>();
                // Lists have something in them, as often as not.
                String[] fill = {"{\"method\":\"minecraft:allowlist/add\",\"params\":[[{\"name\":\"Ann\"},{\"name\":\"Fay\"},{\"name\":\"Gus\"},{\"name\":\"Eve\"}]]}", "{\"method\":\"minecraft:operators/add\",\"params\":[[{\"player\":{\"name\":\"Ann\"},\"permissionLevel\":2},{\"player\":{\"name\":\"Gus\"}}]]}",
                    "{\"method\":\"minecraft:bans/add\",\"params\":[[{\"player\":{\"name\":\"Gus\"},\"reason\":\"r\"},{\"player\":{\"name\":\"bob\"}},{\"player\":{\"name\":\"Fay\"},\"expires\":\"2030-01-02T03:04:05Z\"}]]}", "{\"method\":\"minecraft:ip_bans/add\",\"params\":[[{\"ip\":\"10.0.0.3\"},{\"ip\":\"1.2.3.4\",\"reason\":\"r\"}]]}",
                    "{\"method\":\"minecraft:serversettings/use_allowlist/set\",\"params\":[true]}", "{\"method\":\"minecraft:serversettings/enforce_allowlist/set\",\"params\":[true]}", "{\"method\":\"minecraft:serversettings/force_game_mode/set\",\"params\":[true]}"};
                for (int i = random.nextInt(4); i > 0; i--) in.add(pick(fill));
                int from = in.size();
                for (int i = random.nextInt(3); i >= 0; i--) {
                    String t = request(methods);
                    if (random.nextInt(12) == 0) t = "[" + t + "," + request(methods) + (random.nextInt(6) == 0 ? "," + pick("1", "null", "[]", "{}") : "") + "]";
                    if (random.nextInt(14) == 0) { StringBuilder b = new StringBuilder(t); int at = random.nextInt(b.length()); if (random.nextBoolean()) b.deleteCharAt(at); else b.insert(at, pick("\"", "'", "{", "}", "[", "]", ",", ":", "\\", "/", "#", " ", "\n", "x", "=", ";", "=>")); t = b.toString(); }
                    in.add(t);
                }
                if (random.nextInt(40) == 0) in.add(pick(ODD));
                tried++;
                JsonObject row = calls(random.nextInt(60) == 0, in);
                boolean fresh = false;
                for (JsonElement step : row.getAsJsonArray("out")) for (JsonElement t : step.getAsJsonArray()) fresh |= kinds.add(VARIES.matcher(t.getAsString().replace("\\\"", "'")).replaceAll("_"));
                for (JsonElement l : row.getAsJsonArray("log")) fresh |= kinds.add(VARIES.matcher(l.toString().replace("\\\"", "'")).replaceAll("_"));
                if (fresh || random.nextInt(12) == 0) { w.write(row.toString()); w.newLine(); n++; }
            }
        }
        System.err.println("calls: tried " + tried + ", written " + n + ", kinds " + kinds.size());
    }

    // What Guava takes for an address, from good ones changed at random.
    static void addresses(Path out) throws Exception {
        String[] seeds = {"10.0.0.1", "255.255.255.255", "::1", "::", "1:2:3:4:5:6:7:8", "fe80::1%eth0", "::ffff:1.2.3.4", "2001:db8::ff00:42:8329", "1::", "1:2:3:4:5:6:1.2.3.4", "1:2:3:4:5:6:7::", "::2:3:4:5:6:7:8", "\u0661.2.3.4", "\uff11::\uff21", "[::1]", "1.2.3.4%x"};
        String chars = "0123456789abcfgAF::::....%x[ -\u0665\uff10\u00e9";
        try (BufferedWriter w = Files.newBufferedWriter(out)) {
            for (int n = 0; n < 6000; n++) {
                StringBuilder b = new StringBuilder(seeds[n % seeds.length]);
                for (int k = n < seeds.length ? 0 : 1 + random.nextInt(3); k > 0; k--) {
                    int at = random.nextInt(b.length() + 1);
                    String c = String.valueOf(chars.charAt(random.nextInt(chars.length())));
                    if (at == b.length() || random.nextInt(3) == 0) b.insert(at, c); else if (random.nextInt(2) == 0 && b.length() > 1) b.deleteCharAt(at); else b.replace(at, at + 1, c);
                }
                JsonArray row = new JsonArray();
                row.add(b.toString());
                row.add(com.google.common.net.InetAddresses.isInetAddress(b.toString()));
                w.write(row.toString());
                w.newLine();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        scratch = Path.of(args[0]);
        Files.createDirectories(scratch);
        random = new Random(Long.parseLong(args[3]));
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        var appender = new AbstractAppender("cases", null, null, true, Property.EMPTY_ARRAY) {
            public void append(LogEvent e) {
                if (!e.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.INFO)) return;
                String text = e.getMessage().getFormattedMessage();
                if (e.getThrown() != null) text += "\n" + e.getThrown();
                LOGS.add(new String[] {e.getLevel().toString(), text});
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, org.apache.logging.log4j.Level.INFO, null);
        context.updateLoggers();
        group = new MultiThreadIoEventLoopGroup(1, new io.netty.util.concurrent.DefaultThreadFactory("beats", true), NioIoHandler.newFactory());
        Path out = Path.of(args[1]);
        ManageWires.record(out.resolve("wire.jsonl"));
        if (args.length > 4) System.exit(0); // Only the bytes.
        // The texts of the server's language that the cases use.
        JsonObject texts = new JsonObject();
        for (String k : new String[] {"multiplayer.player.joined", "death.attack.arrow", "commands.op.success", "multiplayer.disconnect.banned.reason.default"}) texts.addProperty(k, net.minecraft.locale.Language.getInstance().getOrDefault(k));
        Files.writeString(out.resolve("texts.json"), texts.toString());
        addresses(out.resolve("addresses.jsonl"));
        record(out.resolve("calls.jsonl"), System.nanoTime() + Long.parseLong(args[2]) * 1_000_000_000L);
        System.exit(0);
    }
}
