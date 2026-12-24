import com.google.common.net.HostAndPort;
import com.google.gson.*;
import java.io.BufferedWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.jsonrpc.security.*;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.*;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/** What vanilla makes of the settings of the management server at its start: args OUT SEED. Opens nothing. */
public class ManageOpening {
    static final List<String> LOGS = Collections.synchronizedList(new ArrayList<>());

    static JsonObject row(String kind, String text, int port, String answer) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", kind); o.addProperty("text", text); o.addProperty("port", port); o.addProperty("answer", answer);
        return o;
    }

    public static void main(String[] args) throws Exception {
        Random random = new Random(Long.parseLong(args[1]));
        LoggerContext context = (LoggerContext) LogManager.getContext(JsonRpcSslContextProvider.class.getClassLoader(), false);
        var appender = new AbstractAppender("cases", null, null, true, Property.EMPTY_ARRAY) {
            public void append(LogEvent e) { LOGS.add(e.getLevel() + " " + e.getMessage().getFormattedMessage()); }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, org.apache.logging.log4j.Level.INFO, null);
        context.updateLoggers();
        String[] hosts = {"localhost", "127.0.0.1", "::1", "[::1]", "[::1]:25585", "example.org:80", "", ":", "a:", "[a]", "[a:b]", "a:b", "a:-0", "a:-1", "a:+1", "a:65535", "a:65536", "a:2147483647", "a:2147483648", "a:-2147483648", "a:-2147483649", "[::]:", "[::]:\u0661", "[]", "[:]", ":[]", "[:]]", "a:000000000000000000001", "a:\u0661", "\u00e9:1", "a:-"};
        String chars = "0123456789a[]::::-+.\u0665\u00e9 ";
        int[] ports = {0, 25585, 65535, -1, 65536, Integer.MIN_VALUE, Integer.MAX_VALUE};
        try (BufferedWriter w = Files.newBufferedWriter(Path.of(args[0]))) {
            List<JsonObject> rows = new ArrayList<>();
            for (int n = 0; n < 4000; n++) {
                StringBuilder b = new StringBuilder(hosts[n % hosts.length]);
                if (n >= hosts.length) for (int k = random.nextInt(4); k > 0; k--) {
                    int at = random.nextInt(b.length() + 1);
                    String c = String.valueOf(chars.charAt(random.nextInt(chars.length())));
                    if (at == b.length() || random.nextBoolean()) b.insert(at, c); else b.deleteCharAt(at);
                }
                int port = n >= hosts.length && random.nextInt(8) == 0 ? ports[random.nextInt(ports.length)] : 25585;
                String answer;
                try { HostAndPort h = HostAndPort.fromParts(b.toString(), port); answer = h.getHost() + "\n" + h; } catch (Exception e) { answer = e.toString(); }
                rows.add(row("host", b.toString(), port, answer));
            }
            String good = "0123456789abcdefghijABCDEFGHIJKLMNOPQRST";
            for (String s : new String[] {good, "", good + "a", good.substring(1), good.replace('a', '_'), good.replace('a', '\u00e4'), good + "\n", good.replace('a', '\u0661'), good.replace('a', ' ')}) rows.add(row("secret", s, 0, String.valueOf(SecurityConfig.isValid(s))));
            for (String s : new String[] {"", "missing/keys.p12", "."}) {
                String answer = "";
                try { JsonRpcSslContextProvider.createFrom(s, "x"); } catch (Exception e) { answer = e.toString(); }
                rows.add(row("keystore", s, 0, answer));
            }
            LOGS.clear();
            JsonRpcSslContextProvider.printInstructions();
            rows.add(row("help", "", 0, String.join("\n", LOGS)));
            for (JsonObject o : rows) { w.write(o.toString()); w.newLine(); }
        }
        System.exit(0);
    }
}
