// Records what vanilla's own text filter makes of configurations, texts and answers, for text_filter_tests.blood.
// tools/java -cp "$(cat /tmp/mc-oracle/classpath.txt)" FilterCases.java OUT
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.lang.reflect.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.network.*;
import net.minecraft.util.LenientJsonParser;

public class FilterCases {
    static String hex(String s) { return HexFormat.of().formatHex(s.getBytes(StandardCharsets.UTF_8)); }

    static Object field(Class<?> c, Object o, String name) throws Exception {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    static Method method(Class<?> c, String name) {
        for (Method m : c.getDeclaredMethods()) if (m.getName().equals(name)) { m.setAccessible(true); return m; }
        throw new IllegalStateException(name);
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        StringBuilder out = new StringBuilder();
        Random r = new Random(26);
        String base = "\"apiServer\":\"http://127.0.0.1:9/x\",\"apiKey\":\"k\"";
        List<String> configs = new ArrayList<>(List.of("{" + base + "}", "{}", "[]", "", "nonsense", "null", "{\"apiServer\":\"http://a\"}", "{\"apiServer\":\"http://a\",\"apiKey\":\"\"}",
            "{\"apiServer\":5,\"apiKey\":\"k\"}", "{\"apiServer\":\"a.b\",\"apiKey\":\"k\"}", "{\"apiServer\":\"https://a.b:81/c/d?e=f#g\",\"apiKey\":\"k\\u00e9y \\ud83d\\ude00:x\"}",
            "{\"apiServer\":\"http://a b\",\"apiKey\":\"k\"}", "{\"apiServer\":null,\"apiKey\":\"k\"}", "{\"apiServer\":\"http://a\",\"apiKey\":7}", "{\"apiServer\":\"http://a\",\"apiKey\":true}"));
        String[][] more = {{"ruleId", "5", "-3", "\"5\"", "2.7", "null", "4294967297", "true"}, {"serverId", "\"s\\\"1\"", "9", "null", "[]", "\"\\u00e4\\n\\u0001\\u2028\""}, {"roomId", "\"r\"", "false", "{}"},
            {"hashesToDrop", "0", "1", "3", "-1", "-7", "\"0\""}, {"maxConcurrentRequests", "1", "0", "-1", "12", "9999", "1.9", "\"2\""},
            {"endpoints", "{}", "null", "[]", "5", "{\"chat\":\"v2/text\"}", "{\"chat\":\"v1/chat\",\"join\":\"j\",\"leave\":\"l/m\"}", "{\"join\":\"a b\"}", "{\"chat\":7}", "{\"leave\":null}", "{\"chat\":\"a|b\"}", "{\"chat\":\"\"}"}};
        for (String[] m : more) for (int i = 1; i < m.length; i++) configs.add("{" + base + ",\"" + m[0] + "\":" + m[i] + "}");
        configs.add("{" + base + ",\"ruleId\":1,\"ruleId\":2} trailing");
        String[] texts = {"hello", "a", "", "say \"hi\" \\ / <b>&'=", "tab\tnew\nline\u0001\u0008\u000c\r\u007f", "\u00e4\u00df\u20ac", "x\ud83d\ude00y\ud83d\ude01", "\u2028\u2029", "a longer text that has more than a few words in it"};
        UUID id = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        GameProfile who = new GameProfile(id, "Steve");
        Class<?> encoder = Class.forName("net.minecraft.server.network.ServerTextFilter$MessageEncoder");
        Class<?> comes = Class.forName("net.minecraft.server.network.LegacyTextFilter$JoinOrLeaveEncoder");
        Method encode = method(encoder, "encode"), greet = method(comes, "encode"), judge = method(LegacyTextFilter.class, "filterText");
        String[] answers = {"{}", "", "null", "[]", "5", "nonsense", "{\"response\":true}", "{\"response\":false}", "{\"response\":\"TRUE\"}", "{\"response\":\"yes\",\"hashed\":\"x\",\"hashes\":[]}", "{\"response\":1}", "{\"response\":null}",
            "{\"response\":[]}", "{\"hashed\":null}", "{\"hashed\":\"x\"}", "{\"hashed\":\"x\",\"hashes\":null}", "{\"hashed\":\"x\",\"hashes\":{}}", "{\"hashed\":{},\"hashes\":[]}", "{\"hashed\":7,\"hashes\":[0]}", "{\"hashed\":true,\"hashes\":[]}",
            "{\"hashed\":\"x\",\"hashes\":[-1]}", "{\"hashed\":\"x\",\"hashes\":[\"1\"]}", "{\"hashed\":\"x\",\"hashes\":[\"a\"]}", "{\"hashed\":\"x\",\"hashes\":[true]}", "{\"hashed\":\"x\",\"hashes\":[null]}", "{\"hashed\":\"x\",\"hashes\":[1.9]}",
            "{\"hashed\":\"x\",\"hashes\":[4294967296]}", "{\"hashed\":\"x\",\"hashes\":[[1]]}", "{'hashed':x,hashes:[0;1]}", "{\"response\":false,\"response\":true}", "{\"response\":true} more", "{\"response\":true", "{\"hashed\":\"x\",\"hashes\":[1e0]}"};
        for (String config : configs) {
            ServerTextFilter f = LegacyTextFilter.createTextFilterFromConfig(config);
            out.append("C\t").append(hex(config)).append('\t');
            if (f == null) { out.append("none\n"); continue; }
            Object threads = field(ServerTextFilter.class, f, "workerPool");
            URL chat = (URL) field(ServerTextFilter.class, f, "chatEndpoint");
            out.append(hex(chat + " " + field(LegacyTextFilter.class, f, "joinEndpoint") + " " + field(LegacyTextFilter.class, f, "leaveEndpoint") + " " + field(LegacyTextFilter.class, f, "authKey") + " "
                + ((java.util.concurrent.ThreadPoolExecutor) threads).getMaximumPoolSize())).append('\n');
            out.append("P\t").append(hex(greet.invoke(field(LegacyTextFilter.class, f, "joinEncoder"), who).toString())).append('\n');
            Object ignore = field(ServerTextFilter.class, f, "chatIgnoreStrategy");
            for (String text : texts) {
                out.append("T\t").append(hex(text)).append('\t').append(hex(encode.invoke(field(ServerTextFilter.class, f, "chatEncoder"), who, text).toString())).append('\n');
                List<String> all = new ArrayList<>(List.of(answers));
                for (int n = 0; n < 12; n++) {
                    StringJoiner j = new StringJoiner(",", "{\"hashed\":\"#\",\"hashes\":[", "]}");
                    int most = Math.max(text.length(), 1);
                    for (int k = r.nextInt(most + 1); k > 0; k--) j.add("" + r.nextInt(most));
                    all.add(j.toString());
                }
                for (String answer : all) {
                    String said;
                    try {
                        JsonObject o = LenientJsonParser.parse(new java.io.StringReader(answer)).getAsJsonObject();
                        FilteredText t = (FilteredText) judge.invoke(f, text, ignore, o);
                        io.netty.buffer.ByteBuf b = io.netty.buffer.Unpooled.buffer();
                        net.minecraft.network.chat.FilterMask.STREAM_CODEC.encode(b, t.mask());
                        byte[] wire = new byte[b.readableBytes()];
                        b.readBytes(wire);
                        said = HexFormat.of().formatHex(wire) + "\t" + hex(t.filteredOrEmpty());
                    } catch (InvocationTargetException | RuntimeException e) { said = "failed\t"; }
                    out.append("A\t").append(hex(answer)).append('\t').append(said).append('\n');
                }
            }
            f.close();
        }
        java.nio.file.Files.writeString(java.nio.file.Path.of(args[0]), out.toString());
        System.exit(0);
    }
}
