import java.nio.file.*;
import java.text.*;
import java.util.*;

/// Records how Java's SimpleDateFormat, which vanilla uses for the player lists, reads and writes dates.
/// java DateCases.java OUT: lines `r<TAB>text<TAB>ms or -` and `w<TAB>ms<TAB>zone minutes<TAB>text`.
public class DateCases {
    static final Random R = new Random(7);
    static String pick(String... s) { return s[R.nextInt(s.length)]; }
    static String year() {
        return switch (R.nextInt(8)) {
            case 0 -> pick("0", "1", "0000", "0001", "99", "9999", "10000", "292278994", "292278995", "2147483647", "2147483648", "4294967296", "99999999999", "9223372036854775807", "9223372036854775808", "99999999999999999999999");
            case 1 -> "1582";
            case 2 -> pick("1581", "1583", "1500", "1700", "1900", "2000", "4");
            case 3 -> "" + R.nextInt(3000);
            default -> "" + (1970 + R.nextInt(200));
        };
    }
    static String part(int max) {
        return switch (R.nextInt(12)) {
            case 0 -> pick("0", "00", "99", "-5", "-0", "+5", "1E1", "2e1", "1E-1", "7.5", "", "1000", "2147483647", "2147483648", "3000000000", "99999999999999999999");
            case 1 -> "" + R.nextInt(100000);
            default -> String.format("%02d", R.nextInt(max + 1));
        };
    }
    public static void main(String[] a) throws Exception {
        List<String> out = new ArrayList<>();
        var f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT);
        for (int i = 0; i < 20000; i++) {
            String t = year() + "-" + part(12) + "-" + part(31) + " " + part(23) + ":" + part(59) + ":" + part(59) + " " + pick("+0000", "+0100", "-0230", "+1200", "GMT", "UTC", "GMT+1:30");
            String ms;
            try { ms = "" + f.parse(t).getTime(); } catch (ParseException e) { ms = "-"; }
            out.add("r\t" + t + "\t" + ms);
        }
        for (int i = 0; i < 20000; i++) {
            long ms = switch (R.nextInt(5)) {
                case 0 -> R.nextLong();
                case 1 -> -12219292800000L + R.nextInt(2000000000) - 1000000000;
                case 2 -> -62135769600000L + R.nextInt(2000000000) - 1000000000;
                case 3 -> R.nextLong() >> 16;
                default -> R.nextLong() >> 21;
            };
            if (i < 2) ms = i == 0 ? Long.MAX_VALUE : Long.MIN_VALUE;
            int zone = new int[] {0, 60, -150, 720}[R.nextInt(4)];
            f.setTimeZone(new SimpleTimeZone(zone * 60000, "x"));
            out.add("w\t" + ms + "\t" + zone + "\t" + f.format(new Date(ms)));
        }
        Files.write(Path.of(a[0]), out);
    }
}
