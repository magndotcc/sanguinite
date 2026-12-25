package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.*;

/** What the dead leave of what they wore, held and carried. Reads the lines of drops.py, "id seed drops killer weapon hit mob",
 *  and writes each with the items that fell in order, what the mob still has on, the state of its random source, and the experience. */
public final class Drops {
    static CompoundTag tag(String s) throws Exception { return TagParser.parseCompoundFully(s); }
    static Entity load(CompoundTag t) {
        return EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, Rig.level.registryAccess(), t), Rig.level, new EntitySpawnRequest(EntitySpawnReason.LOAD, false)).orElseThrow();
    }
    static ItemStack stack(String s) throws Exception {
        return s.equals("-") ? ItemStack.EMPTY : ItemStack.CODEC.parse(Rig.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag(s)).getOrThrow();
    }
    static String text(ItemStack s) {
        return ItemStack.CODEC.encodeStart(Rig.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), s).getOrThrow().toString();
    }

    public static void main(String[] a) throws Exception {
        int code = 1;
        try {
            Support.start();
            Rig.level = RigLevel.create();
            Rig.out = new PrintWriter(java.io.Writer.nullWriter());
            int kept = 0, fell = 0, failed = 0;
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[1])))) {
                for (String line : Files.readAllLines(Path.of(a[0]))) {
                    String[] f = line.split("\t");
                    try {
                        Rig.command("case d " + f[1]);
                        Rig.command("fill -3 60 -3 3 60 3 stone");
                        Rig.level.rules.set(GameRules.MOB_DROPS, f[2].equals("1"), null);
                        if (!(load(tag(f[6])) instanceof Mob mob)) continue;
                        Rig.level.addFreshEntity(mob);
                        LivingEntity killer = null;
                        if (f[3].equals("player") || f[5].equals("1")) {
                            Rig.command("player 2.5 61 0.5 0");
                            killer = (LivingEntity) Rig.made.get(Rig.made.size() - 1);
                            killer.setItemInHand(InteractionHand.MAIN_HAND, stack(f[4]));
                        }
                        if (f[5].equals("1")) mob.setLastHurtByPlayer((Player) killer, 100);
                        if (f[3].equals("-")) killer = null;
                        else if (!f[3].equals("player")) {
                            killer = (LivingEntity) load(tag("{id:\"" + f[3] + "\",Pos:[2.5d,61.0d,0.5d]}"));
                            Rig.level.addFreshEntity(killer);
                            killer.setItemInHand(InteractionHand.MAIN_HAND, stack(f[4]));
                        }
                        DamageSource by = killer == null ? Rig.level.damageSources().generic()
                            : killer instanceof Player p ? Rig.level.damageSources().playerAttack(p) : Rig.level.damageSources().mobAttack(killer);
                        Rig.act(mob, new String[] {"seed=" + ((Long.parseLong(f[1]) * 31 ^ 0x5DEECE66DL) & (1L << 48) - 1)}, 0);
                        Set<Entity> before = new HashSet<>(Rig.level.entities);
                        mob.setHealth(0.0f);
                        mob.die(by);
                        StringJoiner items = new StringJoiner("|");
                        for (Entity e : Rig.level.entities) if (e instanceof ItemEntity i && !before.contains(e)) { items.add(text(i.getItem())); fell++; }
                        int worth = 0;
                        for (Entity e : Rig.level.entities) if (e instanceof ExperienceOrb o && !before.contains(e)) worth += o.getValue() * (int) RigLevel.get(ExperienceOrb.class, "count", o);
                        StringJoiner worn = new StringJoiner("|");
                        for (EquipmentSlot s : EquipmentSlot.VALUES) { ItemStack i = mob.getItemBySlot(s); worn.add(i.isEmpty() ? "-" : text(i)); }
                        out.println(line + "\t" + (items.length() == 0 ? "-" : items) + "\t" + worn + "\t" + Rig.seed(mob.getRandom()) + "\t" + worth);
                        kept++;
                    } catch (Throwable e) { if (failed++ < 5) { System.err.println(line); e.printStackTrace(System.err); } }
                }
            }
            System.err.println(kept + " deaths, " + fell + " items fell, " + failed + " failed");
            code = failed == 0 ? 0 : 1;
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(code);
    }
}
