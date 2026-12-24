package mcentityfixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** What a lead does each tick: `Leashable.tickLeash`. */
final class Pulls {
    static void state(Entity e) {
        Vec3 v = e.getDeltaMovement();
        StringBuilder s = new StringBuilder("K " + e.getId() + " " + Rig.f(e.getYRot()) + " " + Rig.d(v.x) + " " + Rig.d(v.y) + " " + Rig.d(v.z) + " " + Rig.d(e.fallDistance) + " " + Clicks.id(((Leashable) e).getLeashHolder()));
        if (e instanceof Mob m) {
            BlockPos h = m.getHomePosition();
            var off = (java.util.Set<?>) RigLevel.get(net.minecraft.world.entity.ai.goal.GoalSelector.class, "disabledFlags", RigLevel.get(Mob.class, "goalSelector", m));
            var path = m.getNavigation().getPath();
            s.append(m.hasHome() ? " home " + h.getX() + "," + h.getY() + "," + h.getZ() + "," + m.getHomeRadius() : " home -").append(off.contains(Goal.Flag.MOVE) ? " held" : " free");
            s.append(path == null ? " way -" : " way " + path.getTarget().getX() + "," + path.getTarget().getY() + "," + path.getTarget().getZ() + "," + path.getNodeCount() + "," + Rig.d((double) RigLevel.get(net.minecraft.world.entity.ai.navigation.PathNavigation.class, "speedModifier", m.getNavigation())));
        }
        UseLevel.log(s.toString());
    }
    static void pull(Entity e, int times) {
        for (int n = 0; n < times; n++) Play.step("lead " + e.getId(), () -> { Leashable.tickLeash(Play.level, (Entity & Leashable) e); state(e); });
    }

    static final String[] LED = {"cow", "horse", "llama", "camel", "sniffer", "oak_boat", "happy_ghast", "allay", "squid", "wolf", "trader_llama", "iron_golem", "bee", "slime"};
    static final String[] HOLDERS = {"player", "leash_knot", "happy_ghast", "cow", "ghast"};

    static void leashticks() {
        for (String led : LED) {
            for (String by : HOLDERS) for (double far : new double[] {1.5, 4.0, 6.5, 9.0, 11.5, 14.0, 17.0}) for (int way = 0; way < 5; way++) {
                ServerPlayer p = Hands.one("lead " + led + "/" + by + "/" + far + "/" + way, GameType.SURVIVAL, "", "");
                Entity holder = by.equals("player") ? p : Play.spawn("minecraft:" + by, 0.5, 64.0, 0.5);
                double a = way * 1.1 + 0.3;
                Entity e = Play.spawn("minecraft:" + led, 0.5 + far * Math.cos(a), way == 3 ? 66.0 : 64.0, 0.5 + far * Math.sin(a));
                Play.tune(e, "led=" + holder.getId(), "rot=" + (way * 77 - 100) + ",0", "ground=" + (way == 3 ? 0 : 1));
                if (way == 1) Play.tune(e, "v=0.2,0.1,-0.3");
                if (way == 2) Play.tune(e, "v=-0.4,-0.7,0.1");
                if (way == 3) { if (holder instanceof Mob) Play.tune(holder, "v=0.3,0.2,0.1", "rot=40,0"); Play.set(p, "known=0.1,0.0,-0.2"); Play.tune(e, "fall=3.0"); }
                if (way == 4 && (led.equals("horse") || led.equals("camel"))) Play.tune(e, led.equals("horse") ? "sync=18,18" : "sync=18,2");
                pull(e, 3);
            }
        }
        // Holders and the led that take no part any more.
        for (String by : new String[] {"player", "leash_knot", "cow"}) for (String what : new String[] {"health=0", "gone", "spectator"}) for (boolean holder : new boolean[] {true, false}) {
            if (what.equals("spectator") && !(by.equals("player") && holder)) continue;
            if (what.equals("health=0") && by.equals("leash_knot") && holder) continue;
            ServerPlayer p = Hands.one("lead lost " + by + "/" + what + "/" + holder, what.equals("spectator") ? GameType.SPECTATOR : GameType.SURVIVAL, "", "");
            Entity h = by.equals("player") ? p : Play.spawn("minecraft:" + by, 0.5, 64.0, 0.5);
            Entity e = Play.spawn("minecraft:cow", 3.5, 64.0, 0.5);
            Play.tune(e, "led=" + h.getId());
            if (what.equals("health=0")) Play.tune(holder ? h : e, what);
            if (what.equals("gone")) { if (holder) Play.step("gone " + h.getId(), h::discard); else continue; }
            pull(e, 2);
        }
    }
}
