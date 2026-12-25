import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.notifications.*;
import net.minecraft.server.permissions.*;
import net.minecraft.server.players.*;

/**
 * In which order vanilla's lists keep their entries, and the files it writes, after many additions and removals: args OUT COUNT SEED.
 * A line has the kind of list, the steps and the file in hex. A step is `+key,name,n,m` or `-key`; what the entry says is made from
 * n, the date of a ban from m.
 *   tools/java -Xmx1g -Duser.timezone=UTC -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcconf/tools/ListOrders.java ~/.cache/bmc-ref/fixtures/mcconf/orders.txt 800 1
 */
public class ListOrders {
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Random r = new Random(Long.parseLong(args[2]));
        HexFormat hex = HexFormat.of();
        Path tmp = Files.createTempFile(Path.of(args[0]).toAbsolutePath().getParent(), "order", ".json");
        NotificationService quiet = new EmptyNotificationService();
        String[] kinds = {"ops", "whitelist", "bans", "ips"};
        try (BufferedWriter w = Files.newBufferedWriter(Path.of(args[0]))) {
            for (int c = 0; c < Integer.parseInt(args[1]); c++) {
                String kind = kinds[c % 4];
                Files.delete(tmp);
                File f = tmp.toFile();
                ServerOpList ops = new ServerOpList(f, quiet); UserWhiteList white = new UserWhiteList(f, quiet); UserBanList bans = new UserBanList(f, quiet); IpBanList ips = new IpBanList(f, quiet);
                int many = 1 + r.nextInt(r.nextInt(8) == 0 ? 150 : 25);
                String[] keys = new String[many];
                for (int i = 0; i < many; i++) keys[i] = kind.equals("ips") ? "10." + r.nextInt(3) + "." + r.nextInt(256) + "." + r.nextInt(256) : new UUID(r.nextLong(), r.nextLong()).toString();
                StringJoiner steps = new StringJoiner(" ");
                for (int i = many + r.nextInt(2 * many + 1); i > 0; i--) {
                    String key = keys[r.nextInt(many)];
                    NameAndId who = kind.equals("ips") ? null : new NameAndId(UUID.fromString(key), "P" + key.substring(0, 6));
                    if (r.nextInt(4) == 0) {
                        steps.add("-" + key);
                        switch (kind) { case "ops" -> ops.remove(who); case "whitelist" -> white.remove(who); case "bans" -> bans.remove(who); default -> ips.remove(key); }
                    } else {
                        int n = r.nextInt(5), m = r.nextInt(1000000);
                        steps.add("+" + key + "," + (who == null ? "" : who.name()) + "," + n + "," + m);
                        Date made = new Date(m * 100000L), ends = n % 2 == 1 ? null : new Date(4000000000000L + n * 1000L);
                        String why = n % 3 == 0 ? null : "r" + n;
                        switch (kind) {
                            case "ops" -> ops.add(new ServerOpListEntry(who, LevelBasedPermissionSet.forLevel(PermissionLevel.byId(n)), n % 2 == 1));
                            case "whitelist" -> white.add(new UserWhiteListEntry(who));
                            case "bans" -> bans.add(new UserBanListEntry(who, made, "s" + n, ends, why));
                            default -> ips.add(new IpBanListEntry(key, made, "s" + n, ends, why));
                        }
                    }
                }
                switch (kind) { case "ops" -> ops.save(); case "whitelist" -> white.save(); case "bans" -> bans.save(); default -> ips.save(); }
                w.write(kind + "\t" + steps + "\t" + hex.formatHex(Files.readAllBytes(tmp))); w.newLine();
            }
        }
        Files.delete(tmp);
    }
}
