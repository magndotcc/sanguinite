package mcentityfixtures;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which sounds every living type makes, dry and in water, grown and as a baby, and by the data clients see.
 * A line: type id, name, baby, wet, data id, data value (-1 -1 for none), then the sounds as registry ids (-1 for none):
 * ambient, hurt, death, step (-2 for the block's own) and the volumes of the voice and the step as float bits.
 */
public final class Voices {
    static int id(Object s) {
        if (s instanceof Holder<?> h) s = h.value();
        return s instanceof SoundEvent e ? BuiltInRegistries.SOUND_EVENT.getId(e) : -1;
    }
    static Method find(Class<?> c, String name, int n) {
        for (; c != null; c = c.getSuperclass()) for (Method m : c.getDeclaredMethods())
            if (m.getName().equals(name) && m.getParameterCount() == n && !m.isBridge()) { m.setAccessible(true); return m; }
        throw new IllegalStateException(name);
    }
    static Object ask(Object on, String name, Object... a) throws Exception { return find(on.getClass(), name, a.length).invoke(on, a); }
    static EntityDataAccessor<?> field(Object on, String name) throws Exception {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) for (Field f : c.getDeclaredFields())
            if (f.getName().equals(name)) { f.setAccessible(true); return (EntityDataAccessor<?>) f.get(null); }
        throw new IllegalStateException(name + " of " + on.getClass());
    }
    record State(String field, Object value, int number) {}
    static List<State> states(RigLevel level, String kind) {
        List<State> out = new ArrayList<>();
        out.add(null);
        switch (kind) {
            case "goat" -> { out.add(new State("DATA_IS_SCREAMING_GOAT", false, 0)); out.add(new State("DATA_IS_SCREAMING_GOAT", true, 1)); }
            case "shulker" -> { for (int v : new int[]{0, 30, 100}) out.add(new State("DATA_PEEK_ID", (byte) v, v)); }
            case "armadillo" -> { for (var v : net.minecraft.world.entity.animal.armadillo.Armadillo.ArmadilloState.values()) out.add(new State("ARMADILLO_STATE", v, v.ordinal())); }
            case "copper_golem" -> { for (var v : net.minecraft.world.level.block.WeatheringCopper.WeatherState.values()) out.add(new State("DATA_WEATHER_STATE", v, v.ordinal())); }
            case "slime", "magma_cube", "sulfur_cube" -> { for (int v : new int[]{1, 2, 4}) out.add(new State("ID_SIZE", v, v)); }
            case "enderman" -> out.add(new State("DATA_CREEPY", true, 1));
            case "cow" -> voices(level, out, Registries.COW_SOUND_VARIANT);
            case "pig" -> voices(level, out, Registries.PIG_SOUND_VARIANT);
            case "chicken" -> voices(level, out, Registries.CHICKEN_SOUND_VARIANT);
            case "cat" -> voices(level, out, Registries.CAT_SOUND_VARIANT);
            case "wolf" -> voices(level, out, Registries.WOLF_SOUND_VARIANT);
            default -> {}
        }
        return out;
    }
    static <T> void voices(RigLevel level, List<State> out, net.minecraft.resources.ResourceKey<net.minecraft.core.Registry<T>> key) {
        var r = level.registryAccess().lookupOrThrow(key);
        for (T v : r) out.add(new State("DATA_SOUND_VARIANT_ID", r.wrapAsHolder(v), r.getId(v)));
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] a) throws Exception {
        try { run(a); } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(0);
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void run(String[] a) throws Exception {
        Support.start();
        RigLevel level = RigLevel.create();
        BlockState stone = Blocks.STONE.defaultBlockState();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "voices.tsv")))) {
            for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                int id = BuiltInRegistries.ENTITY_TYPE.getId(t);
                String name = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
                for (int wet = 0; wet < 2; wet++) for (int baby = 0; baby < 2; baby++) for (State s : states(level, name)) {
                    level.clear(1);
                    for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                        level.setBlock(new BlockPos(x, 63, z), stone, 2, 0);
                        for (int y = 64; y < 74; y++) level.setBlock(new BlockPos(x, y, z), (wet == 1 ? Blocks.WATER : Blocks.AIR).defaultBlockState(), 2, 0);
                    }
                    Seeds.next = 1000 + id;
                    Entity e = null;
                    try { e = t.create(level, EntitySpawnReason.COMMAND); } catch (Throwable x) { }
                    if (!(e instanceof LivingEntity l)) continue;
                    e.setPos(0.5, 64, 0.5);
                    if (baby == 1) { if (!(e instanceof Mob m)) continue; m.setBaby(true); if (!m.isBaby()) continue; }
                    e.setOnGround(true);
                    int at = -1, value = -1;
                    if (s != null) {
                        EntityDataAccessor f = field(e, s.field());
                        e.getEntityData().set(f, s.value());
                        at = f.id(); value = s.number();
                    }
                    ask(e, "updateFluidInteraction");
                    if (e.isInWater() != (wet == 1)) throw new IllegalStateException(name + " is not in water as it should be");
                    DamageSource src = level.damageSources().generic();
                    int ambient = e instanceof Mob ? id(ask(e, "getAmbientSound")) : -1;
                    int hurt = id(ask(e, "getHurtSound", src)), death = id(ask(e, "getDeathSound"));
                    FakeLevel.heard = new ArrayList<>();
                    ask(e, "playStepSound", new BlockPos(0, 63, 0), stone);
                    int step = -1; float loud = 0;
                    if (!FakeLevel.heard.isEmpty()) {
                        var h = FakeLevel.heard.get(0);
                        loud = h.volume();
                        step = BuiltInRegistries.SOUND_EVENT.getKey(h.sound()).getPath().equals("block.stone.step") ? -2 : id(h.sound());
                        if (h.pitch() != 1.0F || FakeLevel.heard.size() != 1) throw new IllegalStateException(name + " steps otherwise: " + FakeLevel.heard);
                    }
                    FakeLevel.heard = null;
                    out.println(id + "\t" + name + "\t" + baby + "\t" + wet + "\t" + at + "\t" + value + "\t" + ambient + "\t" + hurt + "\t" + death + "\t" + step
                        + "\t" + Rig.f((float) ask(e, "getSoundVolume")) + "\t" + Rig.f(loud) + "\t" + e.getSoundSource().ordinal());
                }
            }
        }
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "voices_more.tsv")))) {
            // What wolves and cats say in other moods: kind, baby, variant, then the sounds.
            for (int baby = 0; baby < 2; baby++) for (String kind : new String[]{"wolf", "cat"}) for (State s : states(level, kind)) {
                if (s == null) continue;
                Mob m = (Mob) BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(kind)).create(level, EntitySpawnReason.COMMAND);
                m.setBaby(baby == 1);
                m.getEntityData().set((EntityDataAccessor) field(m, s.field()), s.value());
                Object set = ask(m, "getSoundSet");
                StringBuilder b = new StringBuilder(kind + "\t" + baby + "\t" + s.number());
                for (String n : kind.equals("wolf") ? new String[]{"ambientSound", "pantSound", "whineSound", "growlSound"} : new String[]{"strayAmbientSound", "ambientSound", "purreowSound", "purrSound", "hissSound", "begForFoodSound"})
                    b.append("\t").append(id(((Optional<?>) ask(set, n)).orElse(null)));
                out.println(b);
            }
            Field f = net.minecraft.world.entity.animal.parrot.Parrot.class.getDeclaredField("MOB_SOUND_MAP");
            f.setAccessible(true);
            StringBuilder b = new StringBuilder("parrot");
            for (Object v : List.copyOf(((Map<?, ?>) f.get(null)).values())) b.append("\t").append(id(v));
            out.println(b);
        }
    }
}
