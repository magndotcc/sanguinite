package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;

/**
 * What every synced field of every entity type starts with, over the registries loaded from vanilla's data:
 * type, field, serializer, kind (see `decode_default` in value.blood) and four numbers. Things from a registry are
 * written as their id there, whatever their codec makes of it on the wire. gen_synced.py reads it.
 */
public final class Synced {
    static long bits(float f) { return Float.floatToRawIntBits(f); }
    static String row(long kind, long... n) {
        long[] q = Arrays.copyOf(n, 4);
        return kind + "\t" + q[0] + "\t" + q[1] + "\t" + q[2] + "\t" + q[3];
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static long id(RigLevel level, Holder h) {
        ResourceKey key = (ResourceKey) h.unwrapKey().orElseThrow();
        Registry r = level.registryAccess().lookupOrThrow(ResourceKey.createRegistryKey(key.registry()));
        return r.getId(h.value());
    }
    static String show(RigLevel level, Object v) {
        if (v instanceof Byte b) return row(1, b);
        if (v instanceof Integer i) return row(2, i);
        if (v instanceof Long l) return row(3, l);
        if (v instanceof Float f) return row(4, bits(f));
        if (v instanceof Boolean b) return row(5, b ? 1 : 0);
        if (v instanceof Rotations r) return row(6, bits(r.x()), bits(r.y()), bits(r.z()));
        if (v instanceof net.minecraft.world.entity.npc.villager.VillagerData d) return row(7, id(level, d.type()), id(level, d.profession()), d.level());
        if (v instanceof BlockPos p) return row(8, p.getX(), p.getY(), p.getZ());
        if (v instanceof net.minecraft.core.particles.ColorParticleOption c) return row(9, BuiltInRegistries.PARTICLE_TYPE.getId(c.getType()), -1);
        if (v instanceof net.minecraft.world.item.ItemStack) return row(10);
        if (v instanceof net.minecraft.world.item.component.ResolvableProfile) return row(11);
        if (v instanceof net.minecraft.network.chat.Component) return row(12);
        if (v instanceof Optional<?> o) return row(o.isPresent() && o.get() instanceof net.minecraft.network.chat.Component ? 13 : 0);
        if (v instanceof OptionalInt) return row(0);
        if (v instanceof List<?>) return row(0);
        if (v instanceof org.joml.Vector3fc q) return row(16, bits(q.x()), bits(q.y()), bits(q.z()));
        if (v instanceof org.joml.Quaternionfc q) return row(17, bits(q.x()), bits(q.y()), bits(q.z()), bits(q.w()));
        if (v instanceof String) return row(18);
        if (v instanceof net.minecraft.world.level.block.state.BlockState b) return row(2, net.minecraft.world.level.block.Block.getId(b));
        if (v instanceof Enum<?> e) return row(2, e.ordinal());
        if (v instanceof Holder<?> h) return row(2, id(level, h));
        throw new IllegalStateException("no kind for " + v.getClass());
    }
    public static void main(String[] a) {
        int code = 1;
        try {
            Support.start();
            RigLevel level = RigLevel.create();
            level.clear(1);
            Rig.level = level;
            StringBuilder out = new StringBuilder();
            for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                int id = BuiltInRegistries.ENTITY_TYPE.getId(t);
                Entity e;
                if (t == EntityTypes.PLAYER) { Rig.made = new ArrayList<>(); Rig.player("player 0.5 64 0.5 0".split(" ")); e = Rig.made.get(0); }
                else e = t.create(level, EntitySpawnReason.COMMAND);
                if (e == null) throw new IllegalStateException("no " + t);
                Object[] items = (Object[]) RigLevel.get(SynchedEntityData.class, "itemsById", e.getEntityData());
                for (int i = 0; i < items.length; i++) {
                    var item = (SynchedEntityData.DataItem<?>) items[i];
                    // A zombie villager draws its profession when it is made: no default, so none (0) stands here.
                    if (t == EntityTypes.ZOMBIE_VILLAGER && RigLevel.get(SynchedEntityData.DataItem.class, "initialValue", item) instanceof net.minecraft.world.entity.npc.villager.VillagerData v)
                        RigLevel.put(SynchedEntityData.DataItem.class, "initialValue", item, net.minecraft.world.entity.npc.villager.Villager.createDefaultVillagerData());
                    out.append(id).append('\t').append(i).append('\t').append(EntityDataSerializers.getSerializedId(item.getAccessor().serializer()))
                        .append('\t').append(show(level, RigLevel.get(SynchedEntityData.DataItem.class, "initialValue", item))).append('\n');
                }
            }
            Files.writeString(Path.of(a[0], "synced_defaults.tsv"), out);
            code = 0;
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(code);
    }
}
