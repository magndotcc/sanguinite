package mcentityfixtures;

import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.pathfinder.PathType;

/** Facts of every entity type that vanilla keeps in overridden methods, read by calling them. */
public final class Kinds {
    static Object call(Object on, String name, Object... args) {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) for (Method m : c.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length || m.isBridge()) continue;
            try { m.setAccessible(true); return m.invoke(on, args); } catch (Exception e) { return null; }
        }
        return null;
    }
    static int bit(Object o) { return o instanceof Boolean b ? (b ? 1 : 0) : o != null ? 1 : 0; }
    static String num(Object o) { return o instanceof Float f ? Rig.f(f) : o instanceof Double d ? Rig.d(d) : String.valueOf(o); }
    public static void main(String[] a) throws Exception {
        try { run(a); } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(0);
    }
    static void run(String[] a) throws Exception {
        Support.start();
        RigLevel level = RigLevel.create();
        level.clear(1);

        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "kinds.tsv")))) {
            for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                int id = BuiltInRegistries.ENTITY_TYPE.getId(t);
                Entity e;
                try { Seeds.next = 1000 + id; e = t.create(level, EntitySpawnReason.COMMAND); } catch (Throwable x) { e = null; Throwable r = x; while (r.getCause() != null) r = r.getCause(); System.err.println("KIND " + id + " " + r + " " + (r.getStackTrace().length > 0 ? r.getStackTrace()[0] : "")); }
                if (e == null) { out.println(id + "\t" + BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath() + "\tNONE"); continue; }
                e.setPos(0.5, 64, 0.5);
                StringBuilder s = new StringBuilder(id + "\t" + BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath());
                DamageSource src = level.damageSources().generic();
                s.append("\temission=").append(((Enum<?>) call(e, "getMovementEmission")).ordinal());
                s.append("\tpushed=").append(bit(call(e, "isPushedByFluid")));
                s.append("\tair=").append(e.getMaxAirSupply());
                s.append("\tpushable=").append(bit(call(e, "isPushable")));
                StringBuilder is = new StringBuilder();
                for (Class<?> c = e.getClass(); c != Object.class; c = c.getSuperclass()) is.append(c.getSimpleName()).append(',');
                s.append("\tis=").append(is);
                s.append("\tgravity=").append(num(call(e, "getDefaultGravity"))).append("\trand=").append(Long.toHexString(Rig.seed(RigLevel.get(Entity.class, "random", e)))).append("\tstart=").append(num(e.getBbWidth())).append(',').append(num(e.getBbHeight())).append(',').append(num(e.getEyeHeight())).append("\tyrot=").append(num(e.getYRot()));
                if (e instanceof LivingEntity l) {
                    s.append("\thurt=").append(bit(call(e, "getHurtSound", src))).append("\tdeath=").append(bit(call(e, "getDeathSound")));
                    s.append("\tslow=").append(num(call(e, "getWaterSlowDown")));
                    s.append("\twet=").append(bit(call(e, "isSensitiveToWater")));
                    s.append("\tjumpat=").append(num(call(e, "getFluidJumpThreshold")));
                    s.append("\taffected=").append(bit(call(e, "isAffectedByFluids")));
                    s.append("\tfly=").append(num(call(e, "getFlyingSpeed")));
                }
                if (e instanceof Mob m) {
                    s.append("\tambient=").append(bit(call(e, "getAmbientSound"))).append("\tinterval=").append(m.getAmbientSoundInterval());
                    s.append("\txp=").append(RigLevel.get(Mob.class, "xpReward", m));
                    s.append("\theadspeed=").append(m.getHeadRotSpeed()).append("\theadx=").append(m.getMaxHeadXRot()).append("\theady=").append(m.getMaxHeadYRot());
                    s.append("\tnav=").append(named(m.getNavigation().getClass())).append("\tfloat=").append(bit(m.getNavigation().canFloat()));
                    s.append("\tmove=").append(m.getMoveControl().getClass().getSimpleName()).append("\tlook=").append(m.getLookControl().getClass().getSimpleName());
                    s.append("\tcluster=").append(m.getMaxSpawnClusterSize()).append("\tfaraway=").append(bit(m.removeWhenFarAway(1e6)));
                    StringBuilder mal = new StringBuilder();
                    for (PathType p : PathType.values()) if (m.getPathfindingMalus(p) != p.getMalus()) mal.append(p.ordinal()).append(':').append(Rig.f(m.getPathfindingMalus(p))).append(',');
                    s.append("\tmalus=").append(mal);
                    StringBuilder goals = new StringBuilder();
                    for (String which : new String[]{"targetSelector", "goalSelector"}) {
                        var sel = (net.minecraft.world.entity.ai.goal.GoalSelector) RigLevel.get(Mob.class, which, m);
                        for (var g : sel.getAvailableGoals()) goals.append(which.charAt(0)).append(g.getPriority()).append(':').append(g.getGoal().getClass().getName().replaceAll(".*\\.", "")).append(g.getFlags()).append(' ');
                    }
                    s.append("\tgoals=").append(goals);
                    s.append("\tturns=").append(m.getMaxHeadYRot()).append("\tpick=").append(bit(m.canPickUpLoot())).append("\tpersist=").append(bit(m.isPersistenceRequired())).append("\tcolliding=").append(bit(m.canBeCollidedWith(null)));
                    s.append("\tbrain=").append(bit(!m.getBrain().isBrainDead()));
                    m.setBaby(true);
                    if (m.isBaby()) { s.append("\tbaby=").append(num(m.getBbWidth())).append(',').append(num(m.getBbHeight())).append(',').append(num(m.getEyeHeight())); m.setBaby(false); }
                }
                for (Pose p : Pose.values()) {
                    EntityDimensions base = e.getDimensions(Pose.STANDING), d = e.getDimensions(p);
                    if (d.width() != base.width() || d.height() != base.height() || d.eyeHeight() != base.eyeHeight()) s.append("\tpose").append(p.ordinal()).append('=').append(num(d.width())).append(',').append(num(d.height())).append(',').append(num(d.eyeHeight()));
                }
                out.println(s);
            }
        }
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "path_types.tsv")))) {
            for (PathType p : PathType.values()) out.println(p.ordinal() + "\t" + p.name() + "\t" + Rig.f(p.getMalus()));
        }
    }

    /** A class without a name of its own goes by the one it extends. */
    static String named(Class<?> c) { return c.getSimpleName().isEmpty() ? c.getSuperclass().getSimpleName() : c.getSimpleName(); }
}
