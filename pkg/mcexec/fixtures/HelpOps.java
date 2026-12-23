// Vanilla's usage lines of every node of its command tree, for each permission level, as `help` shows them.
// Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" HelpOps.java OUT
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.server.permissions.*;
import net.minecraft.world.phys.*;

public class HelpOps {
    static List<String> rows = new ArrayList<>();
    static CommandDispatcher<CommandSourceStack> all = new CommandDispatcher<>();

    public static void main(String[] a) {
        try { run(Path.of(a[0])); System.exit(0); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
    }

    static void walk(CommandNode<CommandSourceStack> n, String path, int level, CommandSourceStack src) {
        rows.add(level + "\t" + path + "\t" + String.join("\t", all.getSmartUsage(n, src).values()));
        for (CommandNode<CommandSourceStack> c : n.getChildren()) walk(c, path.isEmpty() ? c.getName() : path + " " + c.getName(), level, src);
    }

    static void run(Path out) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Commands.registerVanillaCommands(all, Commands.CommandSelection.DEDICATED, Commands.createValidationContext());
        for (int level = 0; level <= 4; level++) {
            PermissionSet p = LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level));
            walk(all.getRoot(), "", level, new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, p, net.minecraft.network.chat.Component.literal("x"), null));
        }
        Files.write(out, rows);
    }
}
