// Records what Java itself says for mcanvil's own LZ4 streams and patterns:
//   lz4.tsv    stream (hex), then what LZ4BlockInputStream reads from it (hex) or "!"
//   find.tsv   pattern, text (both hex of UTF-8), then what Matcher.find says: "true", "false" or "bad"
//   behind.tsv the same for lookbehinds
//   regex.tsv  "regex" or "glob", pattern, text (both hex of UTF-8), then "true", "false" or "bad"
// Run it with fixtures/run.sh.
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import net.jpountz.lz4.*;

public class AnvilFixtures {
    static final HexFormat HEX = HexFormat.of();

    static String read(byte[] stream) {
        try (var in = new LZ4BlockInputStream(new ByteArrayInputStream(stream))) {
            return HEX.formatHex(in.readAllBytes());
        } catch (IOException | RuntimeException e) {
            return "!";
        }
    }

    static byte[] pack(byte[] data) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var lz4 = new LZ4BlockOutputStream(out)) { lz4.write(data); }
        return out.toByteArray();
    }

    static byte[] data(Random r, int n, int kind) {
        var b = new byte[n];
        if (kind == 0) r.nextBytes(b);
        else if (kind == 1) for (int i = 0; i < n; i++) b[i] = (byte) (r.nextInt(8) == 0 ? r.nextInt(5) : 7);
        else if (kind == 2) for (int i = 0; i < n; i++) b[i] = i >= 300 && r.nextInt(200) != 0 ? b[i - 300] : (byte) r.nextInt();
        else Arrays.fill(b, (byte) 3);
        return b;
    }

    static void lz4(Path file) throws IOException {
        var r = new Random(26);
        try (var w = Files.newBufferedWriter(file)) {
            for (int n : new int[] {0, 1, 4, 5, 11, 12, 13, 14, 15, 16, 18, 19, 20, 64, 255, 270, 285, 1000, 5000, 65535, 65536, 65537, 140000})
                for (int kind = 0; kind < 4; kind++) {
                    var s = pack(data(r, n, kind));
                    w.write(HEX.formatHex(s) + "\t" + read(s) + "\n");
                }
            for (int i = 0; i < 6000; i++) {
                var s = pack(data(r, 1 + r.nextInt(120), r.nextInt(4)));
                int how = r.nextInt(5);
                if (how == 0) s = Arrays.copyOf(s, r.nextInt(s.length));
                else if (how == 1) s[r.nextInt(s.length)] ^= (byte) (1 << r.nextInt(8));
                else if (how == 2) s[r.nextInt(21)] = (byte) r.nextInt();
                else if (how == 3) s[s.length - 1 - r.nextInt(21)] = (byte) r.nextInt();
                else { s = Arrays.copyOf(s, s.length + 1 + r.nextInt(30)); }
                w.write(HEX.formatHex(s) + "\t" + read(s) + "\n");
            }
        }
    }

    static final String[] PIECES = {"a", "b", "c", "/", ".", "-", "\\.", "\\d", "\\w", "\\W", "\\s", "\\S", "\\D", "[ab]", "[^ab]", "[a-c]", "[a-c&&[^b]]",
        "[/.-]", "(", "(?:", ")", ")", "|", "*", "+", "?", "*?", "+?", "??", "*+", "{2}", "{1,2}", "{0,}", "{1,2}?", "^", "$", "\\b", "\\B", "(?=", "(?!", "(?<=",
        "(?<!", "(?>", "\\1", "(?<n>", "\\k<n>", "\\Qa.\\E", "\\x61", "\\u0062", "(?i)", "A", "é", "\\/", "\\\\", "[", "]", "{", "}", "\\p{Alpha}", "\\A", "\\z", "\\Z", "\\t"};
    static final String[] GLOBS = {"a", "b", "c", "/", ".", "-", "*", "**", "?", "[ab]", "[!a]", "[^a]", "[a-c]", "[-a]", "{a,b}", "{", "}", ",", "[", "]", "!", "\\*", "\\", "\\a", "&&", "[a&&b]", "+", "$", "(", "|", "é"};
    static final String[] TEXTS = {"a", "b", "c", "/", ".", "-", "A", "1", "_", " ", "é", "ab", "aa", "*", "\\", ",", "&", "+", "\n"};

    static String join(Random r, String[] from, int most) {
        var s = new StringBuilder();
        for (int i = r.nextInt(most + 1); i > 0; i--) s.append(from[r.nextInt(from.length)]);
        return s.toString();
    }

    static String hex(String s) { return HEX.formatHex(s.getBytes(StandardCharsets.UTF_8)); }

    static void regex(Path file) throws IOException {
        var r = new Random(4);
        try (var w = Files.newBufferedWriter(file)) {
            int bad = 0, no = 0;
            for (int i = 0; i < 40000;) {
                boolean glob = r.nextInt(3) == 0;
                var pattern = join(r, glob ? GLOBS : PIECES, 6);
                PathMatcher globbed = null;
                Pattern p = null;
                try {
                    if (glob) globbed = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
                    else p = Pattern.compile(pattern);
                } catch (IllegalArgumentException e) {
                    if (bad > 4000) continue;
                    bad++; i++;
                    w.write((glob ? "glob" : "regex") + "\t" + hex(pattern) + "\t\tbad\n");
                    continue;
                }
                for (int k = 0; k < 6; k++) {
                    var text = join(r, TEXTS, 5);
                    if (glob) text = Path.of(text).toString();
                    boolean yes = glob ? globbed.matches(Path.of(text)) : p.matcher(text).matches();
                    if (!yes && no > 20000) continue;
                    if (!yes) no++;
                    i++;
                    w.write((glob ? "glob" : "regex") + "\t" + hex(pattern) + "\t" + hex(text) + "\t" + yes + "\n");
                }
            }
        }
    }

    static void find(Path file) throws IOException {
        var r = new Random(77);
        try (var w = Files.newBufferedWriter(file)) {
            int yeses = 0;
            for (int i = 0; i < 40000;) {
                // A third are lookarounds, and what may see past them.
                var pattern = r.nextInt(3) > 0 ? join(r, PIECES, 6)
                    : join(r, PIECES, 1) + AROUND[r.nextInt(AROUND.length)] + join(r, PIECES, 2) + SEEING[r.nextInt(SEEING.length)] + ")" + join(r, PIECES, 1);
                Pattern p;
                try {
                    p = Pattern.compile(pattern);
                } catch (IllegalArgumentException e) {
                    if (r.nextInt(8) != 0) continue;
                    i++;
                    w.write(hex(pattern) + "\t\tbad\n");
                    continue;
                }
                for (int k = 0; k < 6; k++) {
                    var text = join(r, TEXTS, 7);
                    boolean yes = p.asPredicate().test(text);
                    if (yes && yeses > 18000) continue;
                    if (yes) yeses++;
                    i++;
                    w.write(hex(pattern) + "\t" + hex(text) + "\t" + yes + "\n");
                }
            }
        }
    }

    // Lookbehinds of every shape, for which are refused and how far the others look.
    static void behind(Path file) throws IOException {
        var r = new Random(5);
        String[] atoms = {"a", "b", "ab", ".", "[ab]", "(?:ab)", "(a|b)", "(?:a|bc)", "(?:a|)", "(a)", "(?>a|ab)", "(?>ab)", "(?=a)", "(?:)", "\\1", "\\b", "^", "(?:a*)", "(?:ab{1,})", "(?:(a))", "(?i)"};
        String[] repeats = {"", "", "", "", "*", "+", "?", "*?", "*+", "?+", "??", "{2}", "{1,2}", "{1,}", "{0}", "{0,1}", "{0,1}+", "{2,}+", "{1,2}?"};
        String[] letters = {"a", "b", "c", "a", "b"};
        try (var w = Files.newBufferedWriter(file)) {
            for (int i = 0; i < 40000;) {
                var in = new StringBuilder();
                for (int k = 1 + r.nextInt(4); k > 0; k--) in.append(atoms[r.nextInt(atoms.length)]).append(r.nextInt(12) == 0 ? "|" : repeats[r.nextInt(repeats.length)]);
                var pattern = (r.nextInt(3) == 0 ? "(a)" : "") + (r.nextInt(3) == 0 ? "(?<!" : "(?<=") + in + ")" + (r.nextBoolean() ? "c" : "$");
                Pattern p;
                try {
                    p = Pattern.compile(pattern);
                } catch (IllegalArgumentException e) {
                    i++;
                    w.write(hex(pattern) + "\t\tbad\n");
                    continue;
                }
                for (int k = 0; k < 4; k++, i++) {
                    var text = join(r, letters, 6) + (r.nextBoolean() ? "c" : "");
                    w.write(hex(pattern) + "\t" + hex(text) + "\t" + p.asPredicate().test(text) + "\n");
                }
            }
        }
    }

    static final String[] AROUND = {"(?=", "(?!", "(?<=", "(?<!", "(?>"};
    static final String[] SEEING = {"", "$", "\\b", "\\B", "\\z", "\\Z", "^", "(?=b)", "(?!a)", "(?<=a)"};

    public static void main(String[] a) throws IOException {
        if (a.length > 1) {
            // Reads streams of ours: each line is the data and the stream, both hex.
            int n = 0;
            for (var line : Files.readAllLines(Path.of(a[1]))) {
                var t = line.split("\t", -1);
                if (!read(HEX.parseHex(t[1])).equals(t[0])) throw new IllegalStateException("line " + (n + 1));
                n++;
            }
            System.out.println("lz4-java read " + n + " streams");
            return;
        }
        lz4(Path.of(a[0], "lz4.tsv"));
        regex(Path.of(a[0], "regex.tsv"));
        find(Path.of(a[0], "find.tsv"));
        behind(Path.of(a[0], "behind.tsv"));
    }
}
