package mcentityfixtures;

import com.google.common.collect.ImmutableList;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.phys.Vec3;

/** Where riders sit on every type and where they hold on: vehicle baby size scale time turn index riders seat hold. */
public final class Seats {
    static final String[][] RIDERS = {{"player"}, {"player", "player"}, {"cow"}, {"player", "cow"}, {"cow", "player"}, {"cow!", "chicken"}, {"villager"}, {"wandering_trader"}, {"spider"}, {"cave_spider", "zombie!"}, {"slime"}, {"player", "player", "player", "player", "player"}};
    static final int[] TIMES = {0, 1, 10, 23, 24, 25, 28, 30, 32, 39, 40, 45, 51, 52, 60};

    static Entity make(String name, float turn) throws Exception {
        boolean baby = name.endsWith("!");
        Rig.command((name.equals("player") ? "player 0 0 0 " : "spawn " + name.replace("!", "") + " 0 0 0 ") + turn + (baby ? " baby" : ""));
        return Rig.made.get(Rig.made.size() - 1);
    }
    static String at(Vec3 v) { return Rig.d(v.x) + " " + Rig.d(v.y) + " " + Rig.d(v.z); }

    static void seats(PrintWriter out, String vehicle, String baby, int size, double scale, long pose, float turn) throws Exception {
        for (String[] riders : RIDERS) {
            Rig.command("case seats 1");
            Rig.level.gameTime = 1000;
            Entity v = make(vehicle + baby, turn);
            if (size > 0) ((net.minecraft.world.entity.monster.cubemob.AbstractCubeMob) v).setSize(size, true);
            if (v instanceof LivingEntity l && scale != 1) l.getAttribute(Attributes.SCALE).setBaseValue(scale);
            if (v instanceof LivingEntity) v.refreshDimensions();
            if (v instanceof Camel c) c.getEntityData().set(Camel.LAST_POSE_CHANGE_TICK, pose);
            List<Entity> on = new ArrayList<>();
            for (String r : riders) on.add(make(r, -71.5f));
            RigLevel.put(Entity.class, "passengers", v, ImmutableList.copyOf(on));
            for (int k = 0; k < on.size(); k++)
                out.println(BuiltInRegistries.ENTITY_TYPE.getId(v.getType()) + " " + (baby.isEmpty() ? 0 : 1) + " " + size + " " + scale + " " + pose + " " + turn + " " + k + " " + String.join(",", riders) + " " + at(v.getPassengerRidingPosition(on.get(k))) + " " + at(on.get(k).getVehicleAttachmentPoint(v)));
        }
    }

    public static void main(String[] a) throws Exception {
        int code = 1;
        try {
            Support.start();
            Rig.level = RigLevel.create();
            Rig.out = new PrintWriter(java.io.Writer.nullWriter());
            try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[0], "seats.txt")))) {
                for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
                    String name = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
                    if (name.equals("player") || name.equals("mannequin")) continue;
                    Rig.command("case seats 1");
                    Entity e;
                    try { e = make(name, 0); } catch (Throwable x) { System.err.println("left out: " + name); continue; }
                    boolean mob = e instanceof Mob, cube = e instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob, camel = e instanceof Camel;
                    if (!(e instanceof LivingEntity) && !name.contains("boat") && !name.contains("raft") && !name.contains("minecart")) continue;
                    for (int size : cube ? new int[] {1, 2, 4} : new int[] {0}) {
                        seats(out, name, "", size, 1, 0, 0);
                        seats(out, name, "", size, 1, 0, 37.25f);
                        if (e instanceof LivingEntity) seats(out, name, "", size, 1.7, 0, -120);
                    }
                    if (mob) { ((Mob) e).setBaby(true); if (((Mob) e).isBaby()) seats(out, name, "!", 0, 1, 0, 37.25f); }
                    if (camel) for (int since : TIMES) for (int way : new int[] {1, -1}) {
                        seats(out, name, "", 0, 1, way * (1000 - since), 37.25f);
                        if (since % 10 == 0) seats(out, name, "!", 0, 1.7, way * (1000 - since), 37.25f);
                    }
                }
            }
            code = 0;
        } catch (Throwable t) { t.printStackTrace(System.err); }
        System.exit(code);
    }
}
