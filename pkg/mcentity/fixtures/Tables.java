package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.phys.AABB;

/** Every attribute, what each living type starts with, and the plain facts of each entity type. gen_facts.py reads it. */
public final class Tables {
    static String hex(double v) { return Long.toHexString(Double.doubleToRawLongBits(v)); }
    @SuppressWarnings("unchecked")
    public static void main(String[] a) throws Exception {
        int code = 1;
        try {
            Support.start();
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "tables.tsv")))) {
                for (Attribute at : BuiltInRegistries.ATTRIBUTE) {
                    RangedAttribute r = (RangedAttribute) at;
                    out.println("ATTR\t" + BuiltInRegistries.ATTRIBUTE.getKey(at).getPath() + "\t" + hex(at.getDefaultValue()) + "\t" + hex(r.getMinValue()) + "\t" + hex(r.getMaxValue()));
                }
                for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                    int id = BuiltInRegistries.ENTITY_TYPE.getId(t);
                    AABB box = t.getSpawnAABB(0, 0, 0);
                    int flags = (t.canSummon() ? 1 : 0) | (t.fireImmune() ? 2 : 0) | (t.canSpawnFarFromPlayer() ? 4 : 0) | (t.isAllowedInPeaceful() ? 8 : 0);
                    out.println("TYPE\t" + id + "\t" + BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath() + "\t" + t.getCategory().ordinal() + "\t" + flags + "\t" + hex(box.maxX) + "\t" + hex(box.maxY) + "\t" + t.clientTrackingRange());
                    if (!DefaultAttributes.hasSupplier(t)) continue;
                    AttributeSupplier s = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) t);
                    for (Attribute at : BuiltInRegistries.ATTRIBUTE) {
                        var h = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(at);
                        if (s.hasAttribute(h)) out.println("BASE\t" + id + "\t" + BuiltInRegistries.ATTRIBUTE.getId(at) + "\t" + hex(s.getBaseValue(h)));
                    }
                }
            }
            code = 0;
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(code);
    }
}
