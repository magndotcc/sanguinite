// Records what Java 25 says of patterns with inline flags, Unicode sets and large repeats:
//   flags.tsv    pattern, text (both hex of UTF-8), what find and matches say ("tf" is found and
//                not whole), or pattern, "bad" and the message of Java's exception (hex)
//   classes.tsv  a pattern of one set, and the characters it takes: ranges in hex, or "bad"
// Left out are `\N{..}`, and sets under the flag `c`, which mcanvil refuses. fixtures/run.sh runs it.
import java.io.*;
import java.lang.Character.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

public class PatternFixtures {
    static final String[] PIECES = {"a", "b", "k", "s", "é", "É", "ß", "ſ", "\u212a", "İ", "ı", "σ", "ς", "Σ", "ǆ", "ǅ", "😀", "𐐀", "\u0301", "e", "1", "٣", "_", ".", ".", "^", "$", "|", "(", "(", "(?:", ")", ")", ")",
        "*", "+", "?", "*?", "+?", "??", "*+", "?+", "++", "{2}", "{0}", "{1,3}", "{1,2}?", "{2,}", "{0,1}", "{500}", "{0,9000}", "{0,70000}?", "a{2147483647}", "a{0,2147483647}", "{2147483648}", "{3,2}", "{1,", "{,2}",
        " ", "  ", "#", "# x\n", "#(\r", "\n", "\t", "\u0085", "\u2028", "\\ ", "\\#", "\\R", "\\X", "\\b{g}", "\\b{x}", "\\b", "\\B", "\\G", "\\A", "\\z", "\\Z", "\\h", "\\H", "\\v", "\\V", "\\d", "\\D", "\\w", "\\W", "\\s", "\\S",
        "\\p{L}", "\\P{L}", "\\pL", "\\PN", "\\p{Lu}", "\\p{Ll}", "\\p{IsLatin}", "\\p{IsGreek}", "\\p{InGreek}", "\\p{IsAlphabetic}", "\\p{Lower}", "\\p{Upper}", "\\p{Punct}", "\\p{Space}", "\\p{sc=Han}", "\\p{javaLowerCase}", "\\p{IsEmoji}",
        "\\p{Mn}", "\\P{M}\\p{M}*", "\\p{Nope}", "\\p{}", "\\p{L", "\\p", "\\x{1F600}", "\\x{e9}", "\\x{110000}", "\\x4", "\\uD83D\\uDE00", "\\uD83D", "\\u00e9", "\\07", "\\0141", "\\0400", "\\09", "\\cA", "\\c", "\\1", "\\2", "\\12", "(?<n>", "(?<n>", "(?<2>", "\\k<n>", "\\k<m>", "\\kn",
        "(?=", "(?!", "(?<=", "(?<!", "(?>", "(?$", "(?*", "\\Q *a\\E", "\\Q1", "\\E", "\\y", "\\", "]", "}", "&&", "-"};
    static final String[] INSIDE = {"a", "b", "z", "A", "Z", "é", "É", "ß", "ſ", "k", "s", "i", "\u212a", "ÿ", "µ", "å", "1", "_", "-", "-", "-", "&&", "&&", "&", "[", "[^", "]", "^", " ", "#", "\n", "\\d", "\\D", "\\w", "\\W", "\\s", "\\h", "\\v", "\\p{L}", "\\P{L}", "\\p{Lu}", "\\p{IsGreek}",
        "\\x{1F600}", "😀", "σ", "Σ", "\\-", "\\]", "\\[", "\\^", "\\b", "\\t", "\\u00e0", "\\x41", "\\R", ".", "(", "$", "\\Qa-z\\E", "à", "þ", "a-z", "A-Z", "à-þ", "α-ω", "0-9", "[a-c]"};
    static final String[] TEXTS = {"a", "a", "b", "k", "K", "s", "S", "i", "I", "é", "É", "ß", "ẞ", "ſ", "\u212a", "İ", "ı", "σ", "ς", "Σ", "Ǆ", "ǅ", "ǆ", "😀", "𐐀", "𐐨", "\u0301", "e", "1", "٣", "_", " ", "#", "\n", "\r", "\r\n", "\t", "\u0085", "\u2028", "\u00a0", "\u000b",
        "中", "\u200d", "👨\u200d👩\u200d👧", "🇩🇪", "🇫", "가", "각", "ᄀ", "ᅡ", "ᆨ", "क्ष", "क", "👍🏽", "\u0600", "x", "*", "-", "&", "ÿ", "Ÿ", "µ", "μ", "å", "Å", "\u212b", "à", "À", "z", "\u0007", "\u0001"};
    static final HexFormat HEX = HexFormat.of();

    static String hex(String s) { return HEX.formatHex(s.getBytes(StandardCharsets.UTF_8)); }

    static String join(Random r, String[] from, int most) {
        var s = new StringBuilder();
        for (int i = r.nextInt(most + 1); i > 0; i--) s.append(from[r.nextInt(from.length)]);
        return s.toString();
    }

    static String flags(Random r) {
        var s = new StringBuilder("(?");
        for (int i = r.nextInt(3); i >= 0; i--) s.append("iiimsuuxxdUc".charAt(r.nextInt(12)));
        if (r.nextInt(4) == 0) s.append('-').append("imsuxdUc".charAt(r.nextInt(8)));
        if (r.nextInt(40) == 0) s.append(r.nextBoolean() ? "q" : "-");
        return s.append(r.nextInt(3) == 0 ? ':' : ')').toString();
    }

    static String pattern(Random r) {
        var s = new StringBuilder();
        if (r.nextInt(3) > 0) s.append(flags(r));
        for (int i = 1 + r.nextInt(5); i > 0; i--) {
            int k = r.nextInt(12);
            if (k == 0) s.append(flags(r));
            else if (k < 4) s.append(r.nextInt(4) == 0 ? "[^" : "[").append(join(r, INSIDE, 5)).append(r.nextInt(20) == 0 ? "" : "]");
            else s.append(PIECES[r.nextInt(PIECES.length)]);
        }
        // Most random patterns lack an end.
        for (int open = open(s); open > 0 && r.nextInt(12) > 0; open--) s.append(")");
        return s.toString();
    }

    static int open(CharSequence s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) n += s.charAt(i) == '(' ? 1 : s.charAt(i) == ')' ? -1 : 0;
        return n;
    }

    static final Pattern CANONICAL = Pattern.compile("\\(\\?[a-zA-Z]*c");

    static void flags(Path file) throws IOException {
        var r = new Random(2641);
        var seen = new HashSet<String>();
        try (var w = Files.newBufferedWriter(file)) {
            int bad = 0, no = 0, slow = 0;
            for (int i = 0; i < 40000;) {
                var regex = pattern(r);
                if (CANONICAL.matcher(regex).find() && (regex.contains("[") || regex.contains("\\p") || regex.contains("\\P"))) continue;
                Pattern p;
                try {
                    p = Pattern.compile(regex);
                } catch (RuntimeException e) {
                    if (bad > 9000 || !seen.add(regex)) continue;
                    bad++;
                    i++;
                    w.write(hex(regex) + "\tbad\t" + hex(e.getMessage()) + "\n");
                    continue;
                }
                for (int k = 0; k < 8; k++) {
                    // Half the texts are made of what the pattern is.
                    var text = r.nextInt(4) == 0 ? regex.replaceAll("[\\\\(){}?*+|\\[\\]^$]", "") : join(r, TEXTS, 6);
                    var both = answers(p, text);
                    // Nested large repeats of nothing would take Java for ever.
                    if (both == null) { slow++; break; }
                    boolean found = both[0], whole = both[1];
                    if (!found && no > 14000) continue;
                    if (!found) no++;
                    i++;
                    w.write(hex(regex) + "\t" + hex(text) + "\t" + (found ? "t" : "f") + (whole ? "t" : "f") + "\n");
                }
            }
            System.out.println("40000 cases, " + bad + " refused; left out " + slow + " that took Java too long");
        }
    }

    static java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor();

    static boolean[] answers(Pattern p, String text) {
        var task = worker.submit(() -> new boolean[] {p.matcher(text).find(), p.matcher(text).matches()});
        try {
            return task.get(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            worker = java.util.concurrent.Executors.newSingleThreadExecutor();
            return null;
        }
    }

    /** One character, which can be changed. */
    static class One implements CharSequence {
        final char[] units = new char[2];
        int n;
        void set(int c) { if (c < 0x110000) n = Character.toChars(c, units, 0); }
        public int length() { return n; }
        public char charAt(int i) { return units[i]; }
        public CharSequence subSequence(int a, int b) { return toString().substring(a, b); }
        public String toString() { return new String(units, 0, n); }
    }

    static String ranges(String regex) {
        var one = new One();
        Matcher m;
        try {
            m = Pattern.compile(regex).matcher(one);
        } catch (RuntimeException e) {
            return "bad";
        }
        var s = new StringBuilder();
        int from = -1;
        // A folded character only matches others that have cases.
        boolean single = regex.codePointCount(0, regex.length()) <= 8 && regex.startsWith("(?iu)");
        int self = single ? regex.codePointAt(regex.charAt(5) == '[' ? 6 : 5) : 0;
        for (int c = 0; c <= 0x110000; c++) {
            if (single && c != self && c < 0x110000 && Character.toUpperCase(c) == c && Character.toLowerCase(c) == c) {
                if (from < 0) continue;
            }
            one.set(c);
            boolean in = c < 0x110000 && m.reset().matches();
            if (in && from < 0) from = c;
            if (!in && from >= 0) {
                s.append(s.isEmpty() ? "" : ",").append(Integer.toHexString(from)).append('-').append(Integer.toHexString(c - 1));
                from = -1;
            }
        }
        return s.toString();
    }

    @SuppressWarnings("unchecked")
    static Set<String> keys(Class<?> k, String field) throws Exception {
        var f = k.getDeclaredField(field);
        f.setAccessible(true);
        return ((Map<String, ?>) f.get(null)).keySet();
    }

    static void classes(Path file) throws Exception {
        var all = new LinkedHashSet<String>();
        for (var n : ("Cn Lu Ll Lt Lm Lo Mn Me Mc Nd Nl No Zs Zl Zp Cc Cf Co Cs Pd Ps Pe Pc Po Sm Sc Sk So Pi Pf L M N Z C P S LC LD L1 all ASCII Alnum Alpha Blank Cntrl Digit Graph Lower Print Punct Space Upper XDigit "
            + "javaLowerCase javaUpperCase javaAlphabetic javaIdeographic javaTitleCase javaDigit javaDefined javaLetter javaLetterOrDigit javaJavaIdentifierStart javaJavaIdentifierPart javaUnicodeIdentifierStart javaUnicodeIdentifierPart "
            + "javaIdentifierIgnorable javaSpaceChar javaWhitespace javaISOControl javaMirrored lu alpha javaLowercase Cx").split(" "))
            for (var f : new String[] {"", "(?i)", "(?U)", "(?iU)"}) { all.add(f + "\\p{" + n + "}"); all.add(f + "\\p{Is" + n + "}"); }
        for (var n : ("Alphabetic Assigned Control Emoji Emoji_Presentation Emoji_Modifier Emoji_Modifier_Base Emoji_Component Extended_Pictographic HexDigit Hex_Digit Ideographic JoinControl Join_Control Letter Lowercase NoncharacterCodePoint "
            + "Noncharacter_Code_Point Titlecase Punctuation Uppercase WhiteSpace White_Space Word emoji ALPHABETIC WhıteSpace").split(" "))
            for (var f : new String[] {"", "(?i)"}) all.add(f + "\\p{Is" + n + "}");
        for (var k : UnicodeScript.values()) { all.add("\\p{Is" + k + "}"); all.add("\\p{script=" + k.name().toLowerCase(Locale.ROOT) + "}"); }
        for (var k : keys(UnicodeScript.class, "aliases")) all.add("\\p{sc=" + k + "}");
        for (var k : keys(UnicodeBlock.class, "map")) { all.add("\\p{In" + k + "}"); }
        for (var n : new String[] {"\\p{blk=Basic Latin}", "\\p{BLOCK=greek}", "\\p{gc=Lu}", "\\p{general_category=Zs}", "\\p{gc=IsLu}", "\\p{x=Lu}", "\\p{sc=}", "\\p{=}", "\\p{InNowhere}", "\\p{IsLatın}", "\\p{Inbaſic_latin}", "\\p{\u017fc=latin}",
            "\\w", "\\W", "\\d", "\\D", "\\s", "\\S", "\\h", "\\H", "\\v", "\\V", "(?U)\\w", "(?U)\\W", "(?U)\\d", "(?U)\\s", ".", "(?s).", "(?d).", "(?iu)[a-z]", "(?i)[X-b]", "(?iu)[à-þ]", "(?iu)[ÿ]", "(?iu)[µk]", "(?iu)[\\x{100}-\\x{2FF}]",
            "(?iu)[α-ω]", "(?iu)[ǅ]", "(?iu)\\x{10428}", "(?iu)ı", "(?iu)İ", "(?iu)[^k]", "(?iu)[\\x{0}-\\x{10FFFF}&&[^ſ]]", "[a&&b&c]", "[ab&&[b]&a]", "[^\\W\\d_]", "[\\p{L}&&[^\\p{IsLatin}]]"}) all.add(n);
        // Single characters in either case, as Java folds them.
        for (int c = 0x80; c < 0x250; c++) { all.add("(?iu)" + Character.toString(c)); all.add("(?iu)[" + Character.toString(c) + "]"); }
        var list = new ArrayList<>(all);
        var out = list.parallelStream().map(p -> hex(p) + "\t" + ranges(p)).collect(Collectors.toList());
        Files.write(file, out);
        System.out.println(list.size() + " sets");
    }

    public static void main(String[] a) throws Exception {
        if (a.length < 2 || a[1].equals("flags")) flags(Path.of(a[0], "flags.tsv"));
        if (a.length < 2 || a[1].equals("classes")) classes(Path.of(a[0], "classes.tsv"));
        System.exit(0);
    }
}
