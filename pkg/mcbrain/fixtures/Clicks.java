package mcentityfixtures;

import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.LegacyRandomSource;

/** What clicks on mobs with brains do to them, drawn at random: children of spawn eggs, fed tadpoles. */
final class Clicks {
    static String wait(LivingEntity e, MemoryModuleType<Integer> m) { return !e.getBrain().hasMemoryValue(m) ? "-" : e.getBrain().getMemory(m).map(String::valueOf).orElse("-"); }

    /** `child TYPE LEVELSEED SEED LOOKS OTHERS = JUMP RAM SCREAMS LOOKS JOB SETTLED PERSISTENT LEVELRANDOM RANDOM`, looks being a goat's voice or a villager's type. */
    static void children(ServerLevel level, int seed, int count) {
        Random r = new Random(seed);
        List<EntityType<? extends AgeableMob>> kinds = List.of(EntityTypes.GOAT, EntityTypes.FROG, EntityTypes.VILLAGER, EntityTypes.HOGLIN, EntityTypes.AXOLOTL, EntityTypes.ARMADILLO, EntityTypes.CAMEL);
        for (int k = 0; k < count; k++) {
            EntityType<? extends AgeableMob> t = kinds.get(r.nextInt(kinds.size()));
            AgeableMob a = t.create(level, EntitySpawnReason.COMMAND), b = t.create(level, EntitySpawnReason.COMMAND);
            int[] looks = {r.nextInt(7), r.nextInt(7)};
            looks(level, a, looks[0]);
            looks(level, b, looks[1]);
            int outer = r.nextInt(1 << 30), own = r.nextInt(1 << 30);
            RigLevel.put(Level.class, "random", level, new LegacyRandomSource(outer));
            RigLevel.put(Entity.class, "random", a, new LegacyRandomSource(own));
            a.snapTo(0.5, 1.0, 0.5, 0.0F, 0.0F);
            AgeableMob c = a.getBreedOffspring(level, b);
            StringBuilder s = new StringBuilder("child " + BuiltInRegistries.ENTITY_TYPE.getId(t) + " " + outer + " " + own + " " + looks[0] + " " + looks[1] + " =");
            s.append(' ').append(wait(c, MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS)).append(' ').append(wait(c, MemoryModuleType.RAM_COOLDOWN_TICKS));
            s.append(' ').append(c instanceof Goat g && g.isScreamingGoat() ? 1 : 0);
            if (c instanceof Villager v) {
                s.append(' ').append(BuiltInRegistries.VILLAGER_TYPE.getId(v.getVillagerData().type().value())).append(' ').append(BuiltInRegistries.VILLAGER_PROFESSION.getId(v.getVillagerData().profession().value()));
                s.append(' ').append(v.getVillagerDataFinalized() ? 1 : 0);
            } else s.append(" - - -");
            s.append(' ').append(c.isPersistenceRequired() ? 1 : 0).append(' ').append(Rig.seed(level.getRandom())).append(' ').append(Rig.seed(RigLevel.get(Entity.class, "random", a)));
            Rig.out.println(s);
        }
    }

    static void looks(ServerLevel level, AgeableMob a, int n) {
        if (a instanceof Goat g) g.setScreamingGoat((n & 1) != 0);
        if (a instanceof Villager v) v.setVillagerData(v.getVillagerData().withType(BuiltInRegistries.VILLAGER_TYPE.get(n).get()));
    }

    /** `fed AGE = AGE`. */
    static void tadpoles(ServerLevel level, int seed, int count) throws Exception {
        Random r = new Random(seed);
        Method grow = Tadpole.class.getDeclaredMethod("ageUp", int.class), left = Tadpole.class.getDeclaredMethod("getTicksLeftUntilAdult"), set = Tadpole.class.getDeclaredMethod("setAge", int.class), age = Tadpole.class.getDeclaredMethod("getAge");
        for (Method m : List.of(grow, left, set, age)) m.setAccessible(true);
        Tadpole t = EntityTypes.TADPOLE.create(level, EntitySpawnReason.COMMAND);
        for (int k = 0; k < count; k++) {
            int from = r.nextInt(10) == 0 ? 23000 + r.nextInt(1000) : r.nextInt(10) == 0 ? -r.nextInt(100000) : r.nextInt(24000);
            set.invoke(t, from);
            grow.invoke(t, AgeableMob.getSpeedUpSecondsWhenFeeding((int) left.invoke(t)));
            Rig.out.println("fed " + from + " = " + age.invoke(t));
        }
    }
}
