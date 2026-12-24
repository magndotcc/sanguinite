package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.*;

/** Attribute values after many modifiers came and went: the order in which vanilla adds them up shows in the last bit. */
public final class Modifiers {
    static final String[] NAMES = {"baby", "powder_snow", "attacking", "evil", "suffocating", "sprinting", "drinking", "covered", "effect.speed", "effect.slowness", "effect.strength", "effect.weakness", "effect.luck", "effect.unluck", "random_spawn_bonus", "zombie_random_spawn_bonus", "leader_zombie_bonus", "base_attack_damage", "base_attack_speed", "armor.helmet", "armor.chestplate", "armor.leggings", "armor.boots", "creative_mode_block_range"};
    public static void main(String[] a) throws Exception {
        try {
            Support.start();
            Random r = new Random(5141);
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "modifiers.txt")))) {
                for (int c = 0; c < 3000; c++) {
                    AttributeInstance at = new AttributeInstance(Attributes.ATTACK_DAMAGE, x -> {});
                    at.setBaseValue(2.0);
                    StringBuilder line = new StringBuilder();
                    int steps = 1 + r.nextInt(c % 10 == 0 ? 60 : 12);
                    for (int k = 0; k < steps; k++) {
                        String n = r.nextInt(3) == 0 ? "bmc:m" + r.nextInt(40) : "minecraft:" + NAMES[r.nextInt(NAMES.length)];
                        Identifier id = Identifier.parse(n);
                        boolean gone = r.nextInt(5) == 0;
                        at.removeModifier(id);
                        if (gone) { line.append(n).append(",-,0 "); continue; }
                        int op = r.nextInt(3);
                        double amount = op == 0 ? r.nextInt(100) / 10.0 : r.nextInt(100) / 300.0 - 0.1;
                        at.addPermanentModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.values()[op]));
                        line.append(n).append(',').append(op).append(',').append(Long.toHexString(Double.doubleToRawLongBits(amount))).append(' ');
                    }
                    out.println(line + "= " + Long.toHexString(Double.doubleToRawLongBits(at.getValue())));
                }
            }
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(0);
    }
}
