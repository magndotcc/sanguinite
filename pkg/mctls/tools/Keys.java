import java.io.FileInputStream;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** What Java's own PKCS12 reader, which vanilla uses, finds in each keystore: one line a case for keystore_tests.blood. */
public class Keys {
    static String hash(byte[] b) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); }

    public static void main(String[] a) throws Exception {
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(a[0], "list.txt"))) {
            String[] f = line.split("\t", -1);
            String found;
            try (FileInputStream in = new FileInputStream(Path.of(a[0], f[0] + ".p12").toFile())) {
                KeyStore k = KeyStore.getInstance("PKCS12");
                k.load(in, f[1].toCharArray());
                List<String> all = new ArrayList<>();
                for (String alias : Collections.list(k.aliases())) {
                    if (!k.isKeyEntry(alias)) continue;
                    StringBuilder s = new StringBuilder(hash(k.getKey(alias, f[1].toCharArray()).getEncoded()));
                    for (var c : k.getCertificateChain(alias)) s.append(',').append(hash(c.getEncoded()));
                    all.add(s.toString());
                }
                Collections.sort(all);
                found = "ok " + String.join(";", all);
            } catch (Exception e) { found = "error " + e; }
            out.add(line + "\t" + found.replace('\n', ' '));
        }
        Files.write(Path.of(a[0], "cases.tsv"), out);
    }
}
