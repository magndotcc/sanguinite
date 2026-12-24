// Writes ../unicode_tables.blood: what Java 25 says of characters, as runs. Run it with
// `fixtures/run.sh tables`. A number is written in base 32, lowest digit first, each digit as the
// character 48 further on (`~` for a backslash), and 32 more on every digit but the last.
import java.lang.Character.*;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;
import java.util.function.*;

public class UnicodeTables {
    static final int END = 0x110000;
    static final StringBuilder OUT = new StringBuilder();

    static void put(StringBuilder s, int n) {
        do {
            int d = n & 31;
            n >>>= 5;
            char c = (char) (48 + (n != 0 ? d + 32 : d));
            s.append(c == '\\' ? '~' : c);
        } while (n != 0);
    }

    static void table(String name, String doc, CharSequence text) {
        OUT.append("// ").append(doc).append("\nconst ").append(name).append(": str = \"").append(text).append("\"\n\n");
    }

    // Lengths of runs that alternately lack and have the property.
    static void runs(StringBuilder s, IntPredicate p) {
        boolean on = false;
        int from = 0;
        for (int c = 0; c < END; c++) if (p.test(c) != on) { put(s, c - from); from = c; on = !on; }
        if (on) put(s, END - from);
    }

    static void property(String name, int mask, IntPredicate p) {
        var s = new StringBuilder();
        runs(s, c -> p.test(c) != ((mask >> Character.getType(c) & 1) != 0));
        table(name, "Where it differs from the categories " + mask + ".", s);
    }

    static void valued(String name, String doc, IntUnaryOperator f) {
        var s = new StringBuilder();
        for (int c = 0; c < END;) {
            int v = f.applyAsInt(c), d = c;
            while (d < END && f.applyAsInt(d) == v) d++;
            put(s, v);
            put(s, d - c);
            c = d;
        }
        table(name, doc, s);
    }

    static void mapped(String name, String doc, IntUnaryOperator f) {
        var s = new StringBuilder();
        int last = 0;
        for (int c = 0; c < END; c++) {
            int by = f.applyAsInt(c) - c;
            if (by == 0) continue;
            int step = f.applyAsInt(c + 1) - (c + 1) == by ? 1 : 2, n = 1;
            while (f.applyAsInt(c + n * step) - (c + n * step) == by && (step == 1 || f.applyAsInt(c + n * step - 1) == c + n * step - 1)) n++;
            if (n == 1) step = 1;
            put(s, c - last);
            put(s, (n - 1) * 2 + step - 1);
            put(s, by < 0 ? -by * 2 + 1 : by * 2);
            c = last = c + (n - 1) * step;
        }
        table(name, doc, s);
    }

    static Object hidden(Class<?> k, String field) throws Exception {
        var f = k.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(null);
    }

    static String nfd(int c) { return Normalizer.normalize(Character.toString(c), Normalizer.Form.NFD); }
    static String nfc(String s) { return Normalizer.normalize(s, Normalizer.Form.NFC); }

    // What composed characters are made of, without the Hangul syllables, which are reckoned, and
    // without those whose parts make up no other character.
    static void composing() throws Exception {
        var useful = new TreeSet<Integer>();
        var after = new TreeSet<Integer>();
        var all = new TreeMap<Integer, int[]>();
        for (int c = 0; c < END; c++) {
            if (c >= 0xac00 && c <= 0xd7a3 || c >= 0xd800 && c <= 0xdfff) continue;
            var d = nfd(c);
            if (d.equals(Character.toString(c))) continue;
            int[] parts = d.codePoints().toArray();
            if (!nfc(d).equals(Character.toString(c))) { all.put(c, parts); continue; }
            if (parts.length < 2 || parts.length > 4) throw new IllegalStateException("composed of " + parts.length);
            all.put(c, parts);
            useful.add(parts[0]);
            for (int i = 1; i < parts.length; i++) { useful.add(parts[i]); after.add(parts[i]); }
        }
        var s = new StringBuilder();
        int last = 0;
        for (var e : all.entrySet()) {
            int c = e.getKey();
            int[] parts = e.getValue();
            if (!Arrays.stream(parts).allMatch(useful::contains)) continue;
            int b = parts.length == 1 ? 0 : parts[parts.length - 1];
            var rest = nfc(new String(parts, 0, Math.max(1, parts.length - 1)));
            if (rest.codePointCount(0, rest.length()) != 1) throw new IllegalStateException("made of three");
            put(s, (c - last) * 2 + (nfc(Character.toString(c)).equals(Character.toString(c)) ? 1 : 0));
            put(s, rest.codePointAt(0));
            put(s, b);
            last = c;
        }
        table("COMPOSED_CHARS", "Composed characters: how far on, twice, with a low bit if its parts become it again; what it is made of but for the last part; and that part, or 0.", s);
        var kind = Class.forName("jdk.internal.icu.lang.UCharacter").getDeclaredMethod("getCombiningClass", int.class);
        kind.setAccessible(true);
        s = new StringBuilder();
        last = 0;
        for (int c : after) {
            put(s, c - last);
            put(s, (int) kind.invoke(null, c));
            last = c;
        }
        table("COMBINING_CLASSES", "The combining classes of the parts that come after a first: how far on, and the class.", s);
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] a) throws Exception {
        OUT.append("// What Java 25 says of characters. Generated by fixtures/UnicodeTables.java, which tells the\n// format: do not edit.\nnamespace mcanvil\n\n");
        var s = new StringBuilder();
        // Capitals and small letters take turns over long stretches: 31 and 17, which are no categories, stand for that.
        for (int c = 0; c < END;) {
            int v = Character.getType(c), d = c;
            if (v == 1 || v == 2) {
                while (d < END && Character.getType(d) == (v == 1 ? 1 + (d - c) % 2 : 2 - (d - c) % 2)) d++;
                if (d - c > 3) {
                    put(s, v == 1 ? 31 : 17);
                    put(s, d - c);
                    c = d;
                    continue;
                }
                d = c;
            }
            while (d < END && Character.getType(d) == v) d++;
            put(s, v);
            put(s, d - c);
            c = d;
        }
        table("CATEGORY_RUNS", "`Character.getType`, then how many. 31 is 1 and 2 by turns, 17 is 2 and 1.", s);
        mapped("UPPER_RUNS", "`Character.toUpperCase`: how far on, characters less one twice with a low bit for every other one, and the difference with its sign lowest.", Character::toUpperCase);
        mapped("LOWER_RUNS", "`Character.toLowerCase`, the same way.", Character::toLowerCase);
        int letters = 62, nl = 1 << 10;
        property("ALPHABETIC_RUNS", letters | nl, Character::isAlphabetic);
        property("IDEOGRAPHIC_RUNS", 0, Character::isIdeographic);
        property("LOWERCASE_RUNS", 1 << 2, Character::isLowerCase);
        property("UPPERCASE_RUNS", 1 << 1, Character::isUpperCase);
        property("MIRRORED_RUNS", 0, Character::isMirrored);
        property("WHITESPACE_RUNS", 7 << 12, Character::isWhitespace);
        property("IGNORABLE_RUNS", 1 << 16, Character::isIdentifierIgnorable);
        int start = letters | nl | 1 << 23 | 1 << 26, part = start | 1 << 9 | 1 << 8 | 1 << 6 | 1 << 16;
        property("JAVA_START_RUNS", start, Character::isJavaIdentifierStart);
        property("JAVA_PART_RUNS", part, Character::isJavaIdentifierPart);
        property("UNICODE_START_RUNS", letters | nl, Character::isUnicodeIdentifierStart);
        property("UNICODE_PART_RUNS", part & ~(1 << 26), Character::isUnicodeIdentifierPart);
        property("EMOJI_RUNS", 0, Character::isEmoji);
        property("EMOJI_PRESENTATION_RUNS", 0, Character::isEmojiPresentation);
        property("EMOJI_MODIFIER_RUNS", 0, Character::isEmojiModifier);
        property("EMOJI_MODIFIER_BASE_RUNS", 0, Character::isEmojiModifierBase);
        property("EMOJI_COMPONENT_RUNS", 0, Character::isEmojiComponent);
        property("PICTOGRAPHIC_RUNS", 0, Character::isExtendedPictographic);

        var scripts = UnicodeScript.values();
        valued("SCRIPT_RUNS", "The place of a character's script in `SCRIPT_NAMES`, then how many.", c -> UnicodeScript.of(c).ordinal());
        var other = new TreeMap<String, UnicodeScript>((Map<String, UnicodeScript>) hidden(UnicodeScript.class, "aliases"));
        s = new StringBuilder();
        for (var k : scripts) {
            s.append(k == scripts[0] ? "" : " ").append(k.name());
            for (var e : other.entrySet()) if (e.getValue() == k && !e.getKey().equals(k.name())) s.append(',').append(e.getKey());
        }
        table("SCRIPT_NAMES", "Every script: its name, and others for it.", s);

        // Every name of a block; `*` first says that it goes with spaces and with nothing for `_` too.
        var names = new TreeMap<Integer, TreeSet<String>>();
        var blocks = (Map<String, UnicodeBlock>) hidden(UnicodeBlock.class, "map");
        var from = new HashMap<UnicodeBlock, int[]>();
        for (int c = 0; c < END; c++) {
            var b = UnicodeBlock.of(c);
            if (b == null) continue;
            int at = c;
            var r = from.computeIfAbsent(b, k -> new int[] {at, at});
            if (r[1] != c) throw new IllegalStateException("a block in two parts");
            r[1]++;
        }
        var starts = new HashMap<Integer, int[]>();
        int nowhere = END;
        var spare = new HashMap<UnicodeBlock, Integer>();
        for (var e : new TreeMap<>(blocks).entrySet()) {
            var r = from.get(e.getValue());
            if (r == null) {
                if (!spare.containsKey(e.getValue())) spare.put(e.getValue(), nowhere++);
                r = new int[] {spare.get(e.getValue()), spare.get(e.getValue())};
            }
            starts.put(r[0], r);
            names.computeIfAbsent(r[0], k -> new TreeSet<>()).add(e.getKey());
        }
        s = new StringBuilder();
        var n = new StringBuilder();
        int last = 0;
        for (var e : names.entrySet()) {
            var r = starts.get(e.getKey());
            boolean empty = r[0] == r[1];
            if (!empty && (r[0] % 16 != 0 || r[1] % 16 != 0)) throw new IllegalStateException("an odd block");
            put(s, empty ? 0 : (r[0] - last) / 16);
            put(s, (r[1] - r[0]) / 16);
            if (!empty) last = r[1];
            var set = e.getValue();
            var short_ = new ArrayList<String>();
            for (var k : new ArrayList<>(set)) {
                if (!k.contains("_") && !k.contains(" ") && !k.contains("-")) continue;
                var both = List.of(k.replace('_', ' '), k.replace("_", ""));
                if (k.contains("_") && set.containsAll(both)) { set.remove(k); set.removeAll(both); short_.add("*" + k); }
            }
            short_.addAll(set);
            n.append(n.isEmpty() ? "" : ";").append(String.join(",", short_));
        }
        table("BLOCK_RUNS", "How far each block starts after the last one's end, and its length, in sixteens.", s);
        table("BLOCK_NAMES", "Every block's names. `*` stands for the name with `_`, with spaces and with neither.", n);

        var type = Class.forName("jdk.internal.util.regex.Grapheme").getDeclaredMethod("getType", int.class);
        type.setAccessible(true);
        IntUnaryOperator kind = c -> { try { return (int) type.invoke(null, c); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } };
        // Hangul syllables take turns every 28, so only their first is told.
        valued("GRAPHEME_RUNS", "The part of a grapheme a character is, by the JDK's numbers, then how many. 15 is a Hangul syllable, LV or LVT.",
            c -> c >= 0xac00 && c <= 0xd7a3 ? 15 : kind.applyAsInt(c));
        var indic = Class.forName("jdk.internal.util.regex.IndicConjunctBreak");
        for (var k : new String[] {"Linker", "Consonant", "Extend"}) {
            var m = indic.getDeclaredMethod("is" + k, int.class);
            m.setAccessible(true);
            property("INDIC_" + k.toUpperCase(Locale.ROOT) + "_RUNS", 0, c -> { try { return (boolean) m.invoke(null, c); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } });
        }
        composing();
        Files.writeString(Path.of(a[0]), OUT.toString().stripTrailing() + "\n");
    }
}
