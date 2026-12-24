import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.notifications.*;
import net.minecraft.server.players.*;

/**
 * What vanilla's own classes read from ops.json, whitelist.json, banned-players.json and banned-ips.json, whole or damaged:
 * args OUT COUNT SEED. A line has the kind of list, the file in hex, `ok` or the exception, and in hex the entries that are in
 * the list afterwards, sorted, one a line, with their fields between tabs. A ban made "now" says so.
 *   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcconf/tools/ListCases.java ~/.cache/bmc-ref/fixtures/mcconf/lists.txt 12000 1
 */
public class ListCases {
    static Random r;
    static String pick(String... of) { return of[r.nextInt(of.length)]; }
    static final String[] IDS = {"\"8667ba71-b85a-4004-af54-457a9734eed7\"", "\"ec561538-f3fd-461d-aff5-086b22154bce\"", "\"00000000-0000-0000-0000-000000000001\"", "\"EC561538-F3FD-461D-AFF5-086B22154BCE\""};
    static String odd() { return pick("null", "5", "-1", "1.5", "1e2", "\"\"", "true", "false", "{}", "[]", "[\"a\"]", "[1,2]", "[[3]]", "\"x\"", "\"3\"", "\"TRUE\"", "99999999999", "1e300", "\" 2\"", "2147483648", "-0", "[null]"); }
    static String id() { return r.nextInt(12) == 0 ? pick("\"1-2-3-4-5\"", "\"no\"", "\"8667ba71b85a4004af54457a9734eed7\"", "\"8667ba71-b85a-4004-af54-457a9734eed7f\"", "\"-1-2-3-4\"", "\"g-1-1-1-1\"", odd()) : pick(IDS); }
    static String name() { return r.nextInt(15) == 0 ? odd() : pick("\"Ann\"", "\"Ben\"", "\"\u00e9\\u0041\"", "\"a b\"", "'Cid'", "Dora"); }
    static String date() { return r.nextInt(8) == 0 ? odd() : pick("\"2026-10-29 12:00:00 +0100\"", "\"forever\"", "\"2099-01-02 03:04:05 +0000\"", "\"2026-13-40 25:61:00 -0230\"", "\"soon\""); }
    static void put(List<String> to, String key, String value, int often) { if (r.nextInt(100) < often) to.add((r.nextInt(40) == 0 ? key : "\"" + key + "\"") + ":" + value); }
    static String entry(String kind) {
        if (r.nextInt(40) == 0) return odd();
        List<String> f = new ArrayList<>();
        if (kind.equals("ips")) put(f, "ip", r.nextInt(12) == 0 ? odd() : pick("\"10.1.2.3\"", "\"10.1.2.4\"", "\"::1\"", "\"no ip\""), 95);
        else { put(f, "uuid", id(), 96); put(f, "name", name(), 96); }
        if (kind.equals("ops")) { put(f, "level", r.nextInt(6) == 0 ? odd() : pick("0", "1", "2", "3", "4", "7", "-3"), 85); put(f, "bypassesPlayerLimit", r.nextInt(6) == 0 ? odd() : pick("true", "false"), 85); }
        if (kind.equals("bans") || kind.equals("ips")) { put(f, "created", date(), 85); put(f, "source", r.nextInt(10) == 0 ? odd() : pick("\"Server\"", "\"me\""), 85); put(f, "expires", date(), 85); put(f, "reason", r.nextInt(10) == 0 ? odd() : pick("\"loud\"", "\"\""), 70); }
        if (r.nextInt(20) == 0 && !f.isEmpty()) f.add(f.get(r.nextInt(f.size())));
        if (r.nextInt(10) == 0) f.add("\"more\":" + odd());
        return "{" + String.join(r.nextInt(3) == 0 ? ",\n  " : ",", f) + "}";
    }
    static String file(String kind) {
        if (r.nextInt(60) == 0) return pick("", " ", "null", "{}", "5", "\"a\"", "[", "[]", "[] x", "[]]", "[,]", "[{}]", "[{},]", "// nothing\n[]", "\ufeff[]", "[;{}]");
        StringJoiner j = new StringJoiner(r.nextBoolean() ? "," : ",\n", "[", "]");
        for (int n = 1 + r.nextInt(4); n > 0; n--) j.add(entry(kind));
        StringBuilder s = new StringBuilder(j.toString());
        // What people do to such files by hand.
        if (r.nextInt(4) == 0) for (int n = 1 + r.nextInt(2); n > 0 && s.length() > 1; n--) {
            int at = r.nextInt(s.length());
            switch (r.nextInt(4)) {
                case 0 -> s.deleteCharAt(at);
                case 1 -> s.insert(at, pick(",", "\"", "}", "{", "]", "[", ":", " ", "x", "#", "//", "/*", "\\", "=", ";", "'"));
                case 2 -> s.setLength(at);
                default -> s.setCharAt(at, pick(",", "\"", "}", "]", ":", "0", "\n").charAt(0));
            }
        }
        return s.toString();
    }
    static Object field(Object of, String name) throws Exception {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) try { var f = c.getDeclaredField(name); f.setAccessible(true); return f.get(of); } catch (NoSuchFieldException e) { }
        throw new NoSuchFieldException(name);
    }
    static String shown(Object s) { return s == null ? "-" : "+" + s; }
    static String time(Object d) { if (d == null) return "-"; long t = ((Date) d).getTime(); return Math.abs(t - System.currentTimeMillis()) < 60_000 ? "now" : "" + t; }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        r = new Random(Long.parseLong(args[2]));
        HexFormat hex = HexFormat.of();
        Path tmp = Files.createTempFile(Path.of(args[0]).toAbsolutePath().getParent(), "case", ".json");
        NotificationService quiet = new EmptyNotificationService();
        String[] kinds = {"ops", "whitelist", "bans", "ips"};
        Map<String, Integer> counts = new TreeMap<>();
        try (BufferedWriter w = Files.newBufferedWriter(Path.of(args[0]))) {
            for (int n = 0; n < Integer.parseInt(args[1]); n++) {
                String kind = kinds[n % 4];
                byte[] text = file(kind).getBytes(StandardCharsets.UTF_8);
                Files.write(tmp, text);
                StoredUserList<?, ?> list = switch (kind) { case "ops" -> new ServerOpList(tmp.toFile(), quiet); case "whitelist" -> new UserWhiteList(tmp.toFile(), quiet); case "bans" -> new UserBanList(tmp.toFile(), quiet); default -> new IpBanList(tmp.toFile(), quiet); };
                String end = "ok";
                try { list.load(); } catch (Exception e) { end = e.getClass().getSimpleName(); }
                counts.merge(kind + " " + end, 1, Integer::sum);
                List<String> all = new ArrayList<>();
                for (Object e : list.getEntries()) {
                    Object user = field(e, "user");
                    String line = user instanceof NameAndId p ? p.id() + "\t" + p.name() : user.toString();
                    if (e instanceof ServerOpListEntry o) line += "\t" + o.permissions().level().id() + "\t" + o.getBypassesPlayerLimit();
                    if (e instanceof BanListEntry<?> b) line += "\t" + time(field(e, "created")) + "\t" + b.getSource() + "\t" + time(b.getExpires()) + "\t" + shown(b.getReason());
                    all.add(line);
                }
                Collections.sort(all);
                w.write(kind + "\t" + hex.formatHex(text) + "\t" + end + "\t" + hex.formatHex(String.join("\n", all).getBytes(StandardCharsets.UTF_8))); w.newLine();
            }
        }
        Files.delete(tmp);
        Files.writeString(Path.of(args[0] + ".counts"), counts + "\n");
    }
}
