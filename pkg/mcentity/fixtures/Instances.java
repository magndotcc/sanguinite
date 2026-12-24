package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.storage.*;

/** Of which attributes a new entity of every living kind has an instance: "type stage always ever", the last two a bit for each attribute, over 60 seeds. */
public final class Instances {
    static final int SEEDS = 60;
    interface Stage { LivingEntity make(EntityType<?> t) throws Exception; }

    static long bits(LivingEntity l) {
        long bits = 0;
        for (Object k : ((Map<?, ?>) RigLevel.get(net.minecraft.world.entity.ai.attributes.AttributeMap.class, "attributes", l.getAttributes())).keySet()) {
            @SuppressWarnings("unchecked") var h = (net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute>) k;
            bits |= 1L << BuiltInRegistries.ATTRIBUTE.getId(h.value());
        }
        return bits;
    }
    static LivingEntity fresh(EntityType<?> t) throws Exception {
        String name = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
        Rig.command((name.equals("player") ? "player" : "spawn " + name) + " 0.5 61 0.5 0");
        return (LivingEntity) Rig.made.get(Rig.made.size() - 1);
    }
    static LivingEntity load(EntityType<?> t, CompoundTag tag) {
        tag.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(t).toString());
        return (LivingEntity) EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, Rig.level.registryAccess(), tag), Rig.level, new EntitySpawnRequest(EntitySpawnReason.LOAD, false)).orElseThrow();
    }
    static CompoundTag save(LivingEntity l) {
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, Rig.level.registryAccess());
        l.saveWithoutId(out);
        CompoundTag t = out.buildResult();
        t.remove("attributes");
        return t;
    }

    public static void main(String[] a) throws Exception {
        int code = 1;
        try {
            Support.start();
            Rig.level = RigLevel.create();
            Rig.out = new PrintWriter(java.io.Writer.nullWriter());
            Map<String, Stage> stages = new LinkedHashMap<>();
            stages.put("new", Instances::fresh);
            stages.put("bare", t -> load(t, new CompoundTag()));
            // Everything of its own save but the list of attributes, so that only what reading touches is there.
            stages.put("loaded", t -> load(t, save(fresh(t))));
            stages.put("child", t -> { var c = new CompoundTag(); c.putBoolean("IsBaby", true); c.putInt("Age", -1000); return load(t, c); });
            for (EntitySpawnReason r : List.of(EntitySpawnReason.NATURAL, EntitySpawnReason.SPAWN_ITEM_USE, EntitySpawnReason.COMMAND))
                stages.put(r.name().toLowerCase(Locale.ROOT), t -> {
                    LivingEntity l = fresh(t);
                    if (l instanceof Mob m) m.finalizeSpawn(Rig.level, Rig.level.getCurrentDifficultyAt(m.blockPosition()), r, null);
                    return l;
                });
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "instances.txt")))) {
                for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                    String name = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
                    if (!name.equals("player") && !net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(t)) continue;
                    for (var s : stages.entrySet()) {
                        if (name.equals("player") && !s.getKey().equals("new")) continue;
                        long always = -1, ever = 0;
                        String failed = null;
                        for (int seed = 0; seed < SEEDS && failed == null; seed++) {
                            Rig.command("case i " + (seed * 7919 + 1));
                            Rig.command("fill -3 60 -3 3 60 3 stone");
                            try { long b = bits(s.getValue().make(t)); always &= b; ever |= b; } catch (Throwable e) { failed = e.toString(); }
                        }
                        if (failed != null) System.err.println(name + " " + s.getKey() + ": " + failed);
                        else out.println(BuiltInRegistries.ENTITY_TYPE.getId(t) + " " + s.getKey() + " " + Long.toHexString(always) + " " + Long.toHexString(ever));
                    }
                }
            }
            code = 0;
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(code);
    }
}
