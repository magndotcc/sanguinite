package mcentityfixtures;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.*;

/** What entities and levels ask of a server, without one running. */
public class TravelServer extends net.minecraft.server.dedicated.DedicatedServer {
    Players list;
    net.minecraft.world.clock.ServerClockManager clocks;
    Rate rate;
    static boolean hardcore;
    private TravelServer() { super(null, null, null, null, null, null, null, null, null, null); }
    @Override public net.minecraft.server.dedicated.DedicatedPlayerList getPlayerList() { return list; }
    @Override public GameType getForcedGameType() { return null; }
    @Override public GameType getDefaultGameType() { return GameType.SURVIVAL; }
    @Override public net.minecraft.server.ServerScoreboard getScoreboard() { return FakeLevel.SCOREBOARD; }
    @Override public GameRules getGameRules() { return TravelLevel.ALL[0].rules; }
    @Override public net.minecraft.server.ReloadableServerRegistries.Holder reloadableRegistries() { return new net.minecraft.server.ReloadableServerRegistries.Holder(TravelLevel.ALL[0].access); }
    @Override public net.minecraft.world.clock.ServerClockManager clockManager() { return clocks; }
    @Override public net.minecraft.server.ServerTickRateManager tickRateManager() { return rate; }
    /** One after the other, so that a long search does not nest. */
    static final ArrayDeque<Runnable> WORK = new ArrayDeque<>();
    static boolean working;
    @Override public void execute(Runnable r) {
        WORK.add(r);
        if (working) return;
        working = true;
        try { while (!WORK.isEmpty()) WORK.poll().run(); } finally { working = false; }
    }
    @Override public boolean isHardcore() { return hardcore; }

    /** Vanilla's own `updateEffectiveRespawnData`. */
    void respawns() {
        try {
            Method m = MinecraftServer.class.getDeclaredMethod("updateEffectiveRespawnData");
            m.setAccessible(true);
            m.invoke(this);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static Object proxy(Class<?> of, java.util.function.BiFunction<String, Object[], Object> f) {
        return Proxy.newProxyInstance(TravelServer.class.getClassLoader(), new Class<?>[]{of}, (p, m, a) -> {
            Object v = f.apply(m.getName(), a);
            Class<?> r = m.getReturnType();
            if (v != null) return v;
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == long.class ? (Object) 0L : null;
        });
    }
    static WorldData worldData() {
        ServerLevelData level = (ServerLevelData) proxy(ServerLevelData.class, (n, a) -> switch (n) {
            case "getRespawnData" -> TravelLevel.spawn;
            case "setSpawn" -> { TravelLevel.spawn = (LevelData.RespawnData) a[0]; yield null; }
            default -> null;
        });
        return (WorldData) proxy(WorldData.class, (n, a) -> switch (n) {
            case "overworldData" -> level;
            case "getGameType" -> TravelLevel.mode;
            default -> null;
        });
    }
    static ServerLevelData levelData() { return ((WorldData) RigLevel.get(MinecraftServer.class, "worldData", FakeLevel.SERVER)).overworldData(); }

    public static class Players extends net.minecraft.server.dedicated.DedicatedPlayerList {
        private Players() { super(null, null, null); }
        @Override public net.minecraft.stats.ServerStatsCounter getPlayerStats(Player player) { return (net.minecraft.stats.ServerStatsCounter) FakeLevel.allocate2(RigLevel.Stats.class); }
        @Override public net.minecraft.server.PlayerAdvancements getPlayerAdvancements(ServerPlayer player) {
            Raised a = (Raised) FakeLevel.allocate2(Raised.class);
            a.who = player;
            for (String set : new String[] {"rootsToUpdate", "progressChanged", "visible"}) RigLevel.put(net.minecraft.server.PlayerAdvancements.class, set, a, new HashSet<>());
            RigLevel.put(net.minecraft.server.PlayerAdvancements.class, "activeTriggers", a, new IdentityHashMap<>());
            return a;
        }
        @Override public void broadcastAll(net.minecraft.network.protocol.Packet<?> p) {}
        @Override public void sendPlayerPermissionLevel(ServerPlayer p) { TravelLevel.log("to " + TravelLevel.label(p) + " permissions"); }
    }
    public static class Raised extends net.minecraft.server.PlayerAdvancements {
        Player who;
        private Raised() { super(null, null, null, null, null); }
        @Override public <T extends net.minecraft.advancements.CriterionTriggerInstance> Map<net.minecraft.server.PlayerAdvancements.TriggerInstanceKey, T> getTriggerMapForType(net.minecraft.advancements.triggers.CriterionTrigger<T> t) {
            String n = BuiltInRegistries.TRIGGER_TYPES.getKey(t).getPath();
            if (n.equals("changed_dimension") || n.equals("nether_travel")) TravelLevel.log("trigger " + TravelLevel.label(who) + " " + n);
            return null;
        }
    }
    public static class Rate extends net.minecraft.server.ServerTickRateManager {
        private Rate() { super(null); }
        @Override public void updateJoiningPlayer(ServerPlayer p) { TravelLevel.log("to " + TravelLevel.label(p) + " tickrate"); }
    }
}
