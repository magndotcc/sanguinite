import java.nio.file.*;
import java.util.*;
import joptsimple.*;

/// Records how vanilla's `Main` reads its command line, with the library it uses (no code of the game runs):
/// tools/java -cp jopt-simple-5.0.4.jar OptionCases.java OUT
/// Lines `ARGUMENTS<TAB>ANSWER`, the arguments each with U+001F behind it. The answer is `help`, `fails`, or the options that are
/// set in the order of `FLAGS` and `VALUES`, then the words that are no options.
public class OptionCases {
    static final String[] FLAGS = {"nogui", "initSettings", "demo", "bonusChest", "forceUpgrade", "eraseCache", "recreateRegionFiles", "safeMode", "jfrProfile"};
    static final String[] VALUES = {"universe", "world", "port", "serverId", "pidFile"};
    static final Random R = new Random(17);
    static String pick(String... s) { return s[R.nextInt(s.length)]; }

    static String answer(String... args) {
        var p = new OptionParser();
        for (String f : FLAGS) p.accepts(f);
        p.accepts("help").forHelp();
        var universe = p.accepts("universe").withRequiredArg().defaultsTo(".");
        p.accepts("world").withRequiredArg(); p.accepts("port").withRequiredArg().ofType(Integer.class).defaultsTo(-1); p.accepts("serverId").withRequiredArg(); p.accepts("pidFile").withRequiredArg();
        var others = p.nonOptions();
        try {
            OptionSet o = p.parse(args);
            if (o.has("help")) return "help";
            var out = new StringBuilder();
            for (String f : FLAGS) if (o.has(f)) out.append(f).append(';');
            for (String v : VALUES) { Object x = o.valueOf(v); if (x != null) out.append(v).append('=').append(x).append(';'); }
            for (Object x : o.valuesOf(others)) out.append('+').append(x).append(';');
            return out.toString();
        } catch (OptionException e) { return "fails"; }
    }

    static String word() {
        String name = R.nextInt(4) == 0 ? "help" : R.nextBoolean() ? FLAGS[R.nextInt(FLAGS.length)] : VALUES[R.nextInt(VALUES.length)];
        String dash = pick("--", "--", "--", "-", "");
        String cut = R.nextInt(3) == 0 ? name.substring(0, 1 + R.nextInt(name.length())) : name;
        return switch (R.nextInt(12)) {
            case 0 -> pick("nogui", "--", "-", "---port", "", "x", "convert", "--=5", "-=5", "=", "--Port", "--ports", "--nogui=yes", "-w5", "-wnogui", "-uw", "-nw", "-np", "-ndw", "-fbd=1", "-w=5", "-j=");
            case 1, 2, 3 -> pick("5", "25565", "+7", "-5", "70000", "2147483647", "2147483648", "-2147483649", "0x10", " 5", "5 ", "\u0665", "00012", "my world", "a=b", "..", "worlds/a");
            case 4, 5 -> dash + cut + "=" + pick("", "5", "a", "a=b", "-1", "nogui");
            default -> dash + cut;
        };
    }

    public static void main(String[] a) throws Exception {
        var cases = new LinkedHashSet<List<String>>();
        cases.add(List.of()); cases.add(List.of("nogui")); cases.add(List.of("--nogui")); cases.add(List.of("--port", "25570", "--world", "a", "nogui"));
        for (String f : FLAGS) for (int n = 1; n <= f.length(); n++) { cases.add(List.of("--" + f.substring(0, n))); cases.add(List.of("-" + f.substring(0, n))); }
        for (String f : VALUES) for (int n = 1; n <= f.length(); n++) { cases.add(List.of("--" + f.substring(0, n), "7")); cases.add(List.of("-" + f.substring(0, n) + "=7")); cases.add(List.of("--" + f.substring(0, n))); }
        while (cases.size() < 4000) { var l = new ArrayList<String>(); for (int n = R.nextInt(5); n >= 0; n--) l.add(word()); cases.add(l); }
        var out = new ArrayList<String>(); int bad = 0;
        for (var c : cases) { String r = answer(c.toArray(new String[0])); if (r.equals("fails")) bad++; var b = new StringBuilder(); for (String s : c) b.append(s).append('\u001f'); out.add(b + "\t" + r); }
        Files.write(Path.of(a[0]), out); System.out.println(out.size() + " cases, " + bad + " fail");
    }
}
