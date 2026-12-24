package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;

/** What every damage type does to every living type, by nobody and by some attackers: victim baby damage by -> hurt health fire random. */
public final class Harm {
    static final String[] BY = {"-", "player", "arrow", "fireball", "wind_charge", "breeze", "wither_skeleton", "warden"};

    public static void main(String[] a) throws Exception {
        int code = 1;
        try {
            Support.start();
            Rig.level = RigLevel.create();
            Rig.out = new PrintWriter(java.io.Writer.nullWriter());
            var types = Rig.level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).listElements().toList();
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "harm.txt")))) {
                for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                    String name = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
                    if (name.equals("mannequin") || name.equals("ender_dragon") || !(name.equals("player") || net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(t))) continue;
                    for (var d : types) for (String by : BY) {
                        // Attackers only where the attacker matters.
                        String kind = d.key().identifier().getPath();
                        if (!by.equals("-") && !List.of("mob_attack", "player_attack", "arrow", "fireball", "unattributed_fireball", "wind_charge", "mob_projectile", "explosion", "player_explosion", "sonic_boom", "thorns", "magic", "wither", "in_fire", "freeze", "trident").contains(kind)) continue;
                        Rig.command("case harm 77");
                        Rig.command((name.equals("player") ? "player" : "spawn " + name) + " 0.5 61 0.5 0");
                        LivingEntity v = (LivingEntity) Rig.made.get(0);
                        Entity direct = null, cause = null;
                        if (!by.equals("-")) {
                            Rig.command((by.equals("player") ? "player" : "spawn " + by) + " 0.5 61 3.5 180");
                            direct = Rig.made.get(1);
                            cause = direct;
                            if (!(direct instanceof LivingEntity)) { Rig.command("player 0.5 61 6.5 180"); cause = Rig.made.get(2); ((net.minecraft.world.entity.projectile.Projectile) direct).setOwner(cause); }
                        }
                        boolean hurt = v.hurtServer(Rig.level, new DamageSource(d, direct, cause), 3.0f);
                        out.println(BuiltInRegistries.ENTITY_TYPE.getId(t) + " " + kind + " " + by + " " + (hurt ? 1 : 0) + " " + Rig.f(v.getHealth()) + " " + v.getRemainingFireTicks() + " " + (v.isRemoved() ? "-" : Long.toHexString(Rig.seed(RigLevel.get(Entity.class, "random", v)))) + " " + Rig.d(v.getDeltaMovement().x) + " " + Rig.d(v.getDeltaMovement().y) + " " + Rig.d(v.getDeltaMovement().z));
                    }
                }
            }
            code = 0;
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(code);
    }
}
