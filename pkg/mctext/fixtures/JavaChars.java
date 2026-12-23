import java.nio.file.*;
/** Run: java JavaChars.java OUT.blood. Writes `java_chars.blood`: which chars Java's `Character` calls letters or
 * digits, and which it takes as decimal digits, for the methods that look at one 16-bit char at a time. */
public class JavaChars {
  public static void main(String[] a) throws Exception {
    StringBuilder runs = new StringBuilder(), digits = new StringBuilder(); int n = 0, d = 0;
    for (int c = 0; c < 65536; c++) {
      if (Character.isLetterOrDigit((char) c)) {
        int from = c; while (c + 1 < 65536 && Character.isLetterOrDigit((char) (c + 1))) c++;
        runs.append(n % 8 == 0 ? "\n    " : " ").append("(0x%04X, 0x%04X),".formatted(from, c)); n++;
      }
    }
    for (int c = 0; c < 65536; c++) {
      int v = Character.digit((char) c, 10);
      if (v < 0) continue;
      if (v != 0) throw new Error("run of digits not from 0 at " + c);
      for (int i = 0; i < 10; i++) if (Character.digit((char) (c + i), 10) != i) throw new Error("short run at " + c);
      digits.append(d % 12 == 0 ? "\n    " : " ").append("0x%04X,".formatted(c)); d++; c += 9;
    }
    for (int c = 0; c < 65536; c++) {
      int v = Character.digit((char) c, 36); if (v < 10) continue;
      int base = c >= 0xFF00 ? c - 0xFEE0 : c;
      if (v != Character.toLowerCase(base) - 'a' + 10) throw new Error("other letter " + c);
    }
    Files.writeString(Path.of(a[0]), ("""
// Written by fixtures/JavaChars.java from Java %s's own tables: do not edit.
namespace mctext

/// Runs of 16-bit chars that `Character.isLetterOrDigit` accepts, first and last.
priv const LETTER_OR_DIGIT: [(u32, u32); %d] = [%s
]

/// The zeros of the runs of ten decimal digits among 16-bit chars.
priv const DIGIT_ZEROS: [u32; %d] = [%s
]
""").formatted(System.getProperty("java.version"), n, runs, d, digits));
  }
}
