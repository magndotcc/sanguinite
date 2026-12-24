// Records what Java 25 says of patterns with inline flags, Unicode sets and large repeats:
//   flags.tsv    pattern, text (both hex of UTF-8), what find and matches say ("tf" is found and
//                not whole), or pattern, "bad" and the message of Java's exception (hex)
//   names.tsv    the same as flags.tsv, with `\\N{..}` in every pattern
//   classes.tsv  a pattern of one set, and the characters it takes: ranges in hex, or "bad"
//   composed.tsv the same as flags.tsv, with sets under the flag `c` in every pattern; flags.tsv
//                has none of those
// fixtures/run.sh runs it.
import java.io.*;
import java.lang.Character.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.Normalizer;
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

    static final String[] NAMES = {"SNOWMAN", "snowman", " Latin Small Letter A ", "\tLATIN SMALL LETTER A\n", "LATIN SMALL LETTER E WITH ACUTE", "GRINNING FACE", "CJK UNIFIED IDEOGRAPHS 4E00", "HANGUL SYLLABLES AC00", "HANGUL SYLLABLE GA",
        "NULL", "LINE FEED (LF)", "BELL", "BEL", "HIGH SURROGATES D83D", "PRIVATE USE AREA E000", "COMBINING ACUTE ACCENT", "NOPE", "", " ", "LATIN  SMALL LETTER A", "LATIN SMALL LETTER A\u0301", "é", "U+0041", "HYPHEN-MINUS", "ZERO WIDTH JOINER", "x\"", "x\\", "DIGIT ONE", "BASIC LATIN 41", "BASIC_LATIN 41", "BASIC LATIN 378",
        "GREEK AND COPTIC 378", "LATIN CAPITAL LETTER K", "KELVIN SIGN", "SPACE", "TIBETAN LETTER -A", "MARK-1", "CUNEIFORM SIGN KA TIMES A"};
    static final String[] AROUND = {"%", "%", "%+", "[%]", "[%-\\x{1F600}]", "[^%]", "[a%b]", "(?i)%", "(?iu)%", "(?iu)[%]", "(?x) %", "a%", "%|1", "(%)\\1", "(?<=%)a", "[a-%]", "[%&&\\w]", "%{2}"};

    static void names(Path file) throws IOException {
        var r = new Random(2641);
        var all = new LinkedHashSet<String>();
        for (var s : new String[] {"\\N", "\\N{", "\\NA", "\\N{A", "\\N{}", "[\\N]", "[\\N{", "\\N{SNOWMAN", "\\N{SNOWMAN}}", "(?x)\\N {SNOWMAN}", "(?x)\\N{SNOW MAN}", "(?x)\\N{ SNOWMAN }", "(?x)\\N{LATIN SMALL LETTER A}", "\\Q\\N{SNOWMAN}\\E", "\\N{\\QSNOWMAN\\E}"}) all.add(s);
        for (var n : NAMES) for (var a : AROUND) all.add(a.replace("%", "\\N{" + n + "}"));
        // Any character with a name: Java's own names, in either case.
        while (all.size() < 4000) { int c = r.nextInt(8) == 0 ? r.nextInt(0x110000) : r.nextInt(0x20000); var n = Character.getName(c); if (n != null && (c < 0xd800 || c > 0xdfff)) all.add("\\N{" + (r.nextBoolean() ? n : n.toLowerCase(Locale.ROOT)) + "}"); }
        try (var w = Files.newBufferedWriter(file)) {
            int bad = 0, n = 0;
            for (var regex : all) {
                Pattern p;
                try { p = Pattern.compile(regex); } catch (RuntimeException e) {
                    w.write(hex(regex) + "\tbad\t" + hex(e.getMessage()) + "\n"); bad++; n++; continue;
                }
                var texts = new LinkedHashSet<String>(List.of("a", "A", "☃", "aa", "K", "x1", "é", "😀", "가", "一"));
                int from = regex.indexOf("\\N{") + 3, to = regex.indexOf('}');
                if (from > 2 && to > from) try { var c = Character.toString(Character.codePointOf(regex.substring(from, to))); if (!c.matches("[\\x{D800}-\\x{DFFF}]")) { texts.add(c); texts.add(c + c); } } catch (IllegalArgumentException e) {}
                for (var t : texts) { var m = p.matcher(t); boolean f = m.find(); w.write(hex(regex) + "\t" + hex(t) + "\t" + (f ? "t" : "f") + (p.matcher(t).matches() ? "t" : "f") + "\n"); n++; }
            }
            System.out.println(n + " cases of names, " + bad + " refused");
        }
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

    // What sets under the flag `c` may take, and what makes it up.
    static final String[] MADE = {"é", "ḗ", "Å", "\u212b", "ǻ", "ǖ", "ệ", "ỗ", "ṩ", "ΐ", "\u1fd3", "ᾧ", "ώ", "가", "각", "힣", "ऩ", "क़", "ো", "が", "\ufb1d", "\u2adc", "\u0344", "\u0340", "\u1fbe", "\u212a", "ķ", "豈", "\ud834\udd5e", "\ud804\udc9a", "≠", "i\u0307", "İ", "a"};
    static final String[] MARKS = {"\u0301", "\u0301", "\u0300", "\u0302", "\u0304", "\u0307", "\u0308", "\u030a", "\u0323", "\u0323", "\u0327", "\u0328", "\u0338", "\u0345", "\u0313", "\u0342", "\u093c", "\u09be", "\u3099", "\u05b4", "\u20dd", "\u200d", "\u0340", "\u0344", "\u1fbe", "\ud804\udcba", "\u1161", "\u1175", "\u11a8", "\u11c2", "\u11a7", "\u0334"};
    static final String[] FIRSTS = {"a", "e", "u", "o", "s", "A", "i", "k", "K", "ι", "ω", "α", "=", "ᄀ", "ᄒ", "ᅡ", "न", "क", "ে", "か", "י", "\ud804\udc99", "\r", "\n", "1", "\ud81b\udd67", " "};

    static String made(Random r) {
        var s = MADE[r.nextInt(MADE.length)];
        return r.nextInt(3) > 0 ? s : Normalizer.normalize(s, Normalizer.Form.NFD);
    }

    static String wide(Random r) {
        int k = r.nextInt(10);
        if (k == 0) return new String[] {"\\p{L}", "\\P{L}", "\\pM", "\\p{Ll}", "\\P{Lu}", "\\p{IsGreek}", "\\p{IsHangul}", "\\p{InLatin1Supplement}", "\\P{ASCII}"}[r.nextInt(9)];
        var s = new StringBuilder(r.nextInt(4) == 0 ? "[^" : "[");
        for (int i = 1 + r.nextInt(3); i > 0; i--) s.append(switch (r.nextInt(9)) {
            case 0 -> "\\p{L}"; case 1 -> "가-힣"; case 2 -> "à-ÿ"; case 3 -> "\\P{Lu}&&"; case 4 -> "\\x{100}-\\x{1fff}"; default -> made(r); });
        return s.append("]").toString();
    }

    static String composedText(Random r) {
        var s = new StringBuilder();
        for (int i = 1 + r.nextInt(3); i > 0; i--) {
            s.append(r.nextInt(3) > 0 ? made(r) : FIRSTS[r.nextInt(FIRSTS.length)]);
            for (int k = r.nextInt(4); k > 0; k--) s.append(MARKS[r.nextInt(MARKS.length)]);
        }
        return switch (r.nextInt(4)) { case 0 -> Normalizer.normalize(s, Normalizer.Form.NFD); case 1 -> Normalizer.normalize(s, Normalizer.Form.NFC); default -> s.toString(); };
    }

    static void composed(Path file) throws IOException {
        var r = new Random(2641);
        var rows = new LinkedHashSet<String>();
        String[] after = {"", "", "", "*", "+", "?", "*?", "+?", "??", "*+", "?+", "{2}", "{1,2}?", "{0,3}", "{2,}"};
        String[] between = {"", "", "", "", ".", "\\X", "\\b{g}", "$", "^", "\\b", "\\pM*", "a", "\u0301", "|", "\\1", "(?-c)", "(?i)", "(?iu)", "(?U)", "(?x)"};
        int bad = 0, found = 0, all = 0, slow = 0;
        // Every character that has parts, alone and under sets with it and without.
        for (int c = 0; c < 0x110000; c++) {
            if (c >= 0xd800 && c <= 0xdfff || c >= 0xac00 && c <= 0xd7a3 && c % 97 != 0) continue;
            var one = Character.toString(c);
            var parts = Normalizer.normalize(one, Normalizer.Form.NFD);
            if (parts.equals(one)) continue;
            var regex = "(?c)[" + one + "]";
            var p = Pattern.compile(regex);
            for (var text : new String[] {parts, one, parts + "\u0301"}) { var both = answers(p, text); rows.add(hex(regex) + "\t" + hex(text) + "\t" + (both[0] ? "t" : "f") + (both[1] ? "t" : "f")); }
        }
        while (rows.size() < 40000) {
            var s = new StringBuilder(new String[] {"(?c)", "(?c)", "(?c)", "(?ci)", "(?ciu)", "(?cU)", "(?cx)"}[r.nextInt(7)]);
            for (int i = 1 + r.nextInt(3); i > 0; i--) {
                s.append(between[r.nextInt(between.length)]);
                var set = wide(r) + after[r.nextInt(after.length)];
                s.append(switch (r.nextInt(12)) { case 0 -> "(" + set + ")\\1"; case 1 -> "(?<=" + set + ")"; case 2 -> "(?<!" + set + ")"; case 3 -> "(?=" + set + ")"; case 4 -> "(" + set + ")*"; case 5 -> "(?:" + set + "|" + wide(r) + ")+"; case 6 -> "(?>" + set + ")"; case 7 -> "(" + set + "){1,2}"; default -> set; });
            }
            var regex = s.toString();
            Pattern p;
            try { p = Pattern.compile(regex); } catch (RuntimeException e) {
                if (bad < 1500 && rows.add(hex(regex) + "\tbad\t" + hex(e.getMessage()))) bad++;
                continue;
            }
            for (int k = 0; k < 6; k++) {
                var text = composedText(r);
                var both = answers(p, text);
                if (both == null) { slow++; break; }
                rows.add(hex(regex) + "\t" + hex(text) + "\t" + (both[0] ? "t" : "f") + (both[1] ? "t" : "f"));
            }
        }
        for (var row : rows) { all++; if (row.endsWith("\ttf") || row.endsWith("\ttt")) found++; }
        Files.write(file, rows);
        System.out.println(all + " cases of composed characters, " + bad + " refused, " + found + " found; left out " + slow + " that took Java too long");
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
        if (a.length < 2 || a[1].equals("names")) names(Path.of(a[0], "names.tsv"));
        if (a.length < 2 || a[1].equals("composed")) composed(Path.of(a[0], "composed.tsv"));
        System.exit(0);
    }
}
