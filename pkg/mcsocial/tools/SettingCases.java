import com.google.gson.*;
import java.io.BufferedWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.*;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/**
 * What vanilla makes of the settings for the resource pack and the bug report link: args OUT COUNT SEED.
 * Fields between tabs, with \t, \n and \\ written so: what, six settings, the answer, the log.
 */
public class SettingCases {
    static final List<String> LOGS = Collections.synchronizedList(new ArrayList<>());
    static String esc(String s) { return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r"); }

    static String pick(Random r, String... of) { return of[r.nextInt(of.length)]; }

    static String spoil(Random r, String s, String chars) {
        StringBuilder b = new StringBuilder(s);
        for (int k = r.nextInt(3) == 0 ? 1 + r.nextInt(2) : 0; k > 0; k--) {
            int at = r.nextInt(b.length() + 1);
            char c = chars.charAt(r.nextInt(chars.length()));
            if (at == b.length() || r.nextBoolean()) b.insert(at, c); else b.deleteCharAt(at);
        }
        return b.toString();
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Random r = new Random(Long.parseLong(args[2]));
        LoggerContext context = (LoggerContext) LogManager.getContext(DedicatedServer.class.getClassLoader(), false);
        var appender = new AbstractAppender("cases", null, null, true, Property.EMPTY_ARRAY) {
            public void append(LogEvent e) {
                if (!e.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.INFO)) return;
                LOGS.add(e.getLevel() + " " + e.getMessage().getFormattedMessage() + (e.getThrown() != null ? "\n" + e.getThrown() : ""));
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, org.apache.logging.log4j.Level.INFO, null);
        context.updateLoggers();
        Field u = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        u.setAccessible(true);
        var unsafe = (sun.misc.Unsafe) u.get(null);
        Method pack = DedicatedServerProperties.class.getDeclaredMethod("getServerPackInfo", String.class, String.class, String.class, String.class, boolean.class, String.class);
        Method bug = DedicatedServer.class.getDeclaredMethod("parseBugReportLink", DedicatedServerProperties.class);
        pack.setAccessible(true);
        bug.setAccessible(true);
        Field link = DedicatedServerProperties.class.getDeclaredField("bugReportLink");
        String hex = "0123456789abcdefABCDEF0123456789abcdef01";
        try (BufferedWriter w = Files.newBufferedWriter(Path.of(args[0]))) {
            for (int n = 0; n < Integer.parseInt(args[1]); n++) {
                LOGS.clear();
                String[] in;
                String answer;
                if (n % 4 == 0) {
                    in = new String[] {spoil(r, pick(r, "https://example.org/bugs", "http://[::1]:80/a?b#c", "HTTPS://user@host:1/", "ftp://a.b/", "mailto:a@b", "", "example.org", "https:", "https://", "http:///x", "https://a_b/", "https://\u00e4.org/%20", "file:///etc", "http:x", "//a/b", "http://a b/", "https://1.2.3.4.5/", "https://a.1/"), " %[]:/#?@._\u00e9-1aZ\\^{\t"), "", "", "", "", ""};
                    DedicatedServerProperties p = (DedicatedServerProperties) unsafe.allocateInstance(DedicatedServerProperties.class);
                    unsafe.putObject(p, unsafe.objectFieldOffset(link), in[0]);
                    answer = ((Optional<?>) bug.invoke(null, p)).map(Object::toString).orElse("-");
                } else {
                    in = new String[] {
                        spoil(r, pick(r, "", "", "01234567-89ab-cdef-0123-456789abcdef", "1-2-3-4-5", "nonsense", "01234567-89AB-CDEF-0123-456789ABCDEF"), "-0fG+\u0661 "),
                        r.nextInt(12) == 0 ? "" : spoil(r, pick(r, "https://example.org/pack.zip", "http://x/\u00e4.zip", "x"), " a/\u20ac"),
                        spoil(r, pick(r, "", hex, hex, "abc"), "0gG a"), spoil(r, pick(r, "", "", "", hex, "old"), "0gG a"), "" + r.nextBoolean(),
                        spoil(r, pick(r, "", "", "\"Please\"", "Please", "{\"text\":\"a\",\"color\":\"red\"}", "{\"text\":\"a\",\"extra\":[\"b\",{\"text\":1}]}", "{\"translate\":\"a.b\",\"with\":[1,true,\"x\"]}", "[\"\",{\"text\":\"b\",\"bold\":true}]", "{\"color\":\"red\"}", "{\"text\":\"a\",\"color\":\"nope\",\"italic\":7}", "null", "7", "{\"text\":\"a\",\"extra\":[]}", "{\"text\":\"a\",\"click_event\":{\"action\":\"open_url\",\"url\":\"https://a.b\"}}", "{\"text\":\"a\",\"click_event\":{\"action\":\"open_url\",\"url\":\"nope\"}}", "{\"text\":\"a\",\"hover_event\":{\"action\":\"show_item\",\"id\":\"minecraft:stone\"}}", "{\"text\":\"a\",\"click_event\":{\"action\":\"show_dialog\",\"dialog\":\"minecraft:quick_actions\"}}", "[]"), "\"{}[]:, a1\\")};
                    Optional<?> got;
                    got = (Optional<?>) pack.invoke(null, in[0], in[1], in[2], in[3].isEmpty() && r.nextBoolean() ? null : in[3], in[4].equals("true"), in[5]);
                    answer = got.map(x -> {
                        var i = (MinecraftServer.ServerResourcePackInfo) x;
                        String prompt = i.prompt() == null ? "-" : net.minecraft.network.chat.ComponentSerialization.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, i.prompt()).mapOrElse(t -> {
                            var b = io.netty.buffer.Unpooled.buffer();
                            net.minecraft.network.chat.ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.encode(b, i.prompt());
                            return io.netty.buffer.ByteBufUtil.hexDump(b);
                        }, e -> "error " + e.message());
                        return i.id() + " " + i.hash() + " " + i.isRequired() + " " + prompt;
                    }).orElse("-");
                }
                StringJoiner line = new StringJoiner("\t");
                line.add(n % 4 == 0 ? "bug" : "pack");
                for (String s : in) line.add(esc(s));
                w.write(line.add(esc(answer)).add(esc(String.join("\u0001", LOGS))).toString());
                w.newLine();
            }
        }
        System.exit(0);
    }
}
