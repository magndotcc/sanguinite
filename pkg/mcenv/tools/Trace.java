// Runs vanilla's own environment, weather and clocks through the scripts in ../trace_tests.blood and
// prints a checksum of all they answer. No server is started: the level and the server are empty
// shells, made without their constructors, for the methods under test to ask.
// usage: java -cp <vanilla's classpath> Trace.java
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dedicated.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.TriState;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.attribute.*;
import net.minecraft.world.clock.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.timeline.Timeline;
import org.joml.*;

public class Trace {
  static long hash = 0xcbf29ce484222325L;
  static void put(long v) { hash = (hash ^ v) * 0x100000001B3L; }
  static void put(boolean v) { put(v ? 1 : 0); }
  static void put(float v) { put((long) Float.floatToIntBits(v)); }
  static void done(String name) { System.err.println("TRACE " + name + " 0x" + Long.toHexString(hash).toUpperCase()); hash = 0xcbf29ce484222325L; }

  static final sun.misc.Unsafe UNSAFE;
  static {
    try {
      Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
      f.setAccessible(true);
      UNSAFE = (sun.misc.Unsafe) f.get(null);
    } catch (Exception e) { throw new RuntimeException(e); }
  }
  static void set(Class<?> c, Object o, String name, Object v) throws Exception {
    UNSAFE.putObject(o, UNSAFE.objectFieldOffset(c.getDeclaredField(name)), v);
  }

  static class Players extends DedicatedPlayerList {
    List<Integer> told;
    Players() { super(null, null, null); }
    void tell(Packet<?> p, int more) {
      if (!(p instanceof ClientboundGameEventPacket e)) return;
      var t = e.getEvent();
      told.add(more + (t == ClientboundGameEventPacket.RAIN_LEVEL_CHANGE ? 1 : t == ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE ? 2
        : t == ClientboundGameEventPacket.STOP_RAINING ? 3 : t == ClientboundGameEventPacket.START_RAINING ? 4 : 5));
    }
    @Override public void broadcastAll(Packet<?> p) { tell(p, 0); }
    @Override public void broadcastAll(Packet<?> p, ResourceKey<Level> dimension) { tell(p, 10); }
  }
  static class Server extends DedicatedServer {
    Players players;
    WeatherData weather;
    GameRules rules;
    Server() { super(null, null, null, null, null, null, null, null, null, null); }
    @Override public DedicatedPlayerList getPlayerList() { return players; }
    @Override public WeatherData getWeatherData() { return weather; }
    @Override public GameRules getGameRules() { return rules; }
    @Override public GameRules getGlobalGameRules() { return rules; }
    @Override public Iterable<ServerLevel> getAllLevels() { return List.of(); }
  }

  static void put(EnvironmentAttribute<?> at, Object v, int entry) {
    if (v instanceof Float f) put(f.floatValue());
    else if (v instanceof Boolean b) put(b.booleanValue());
    else if (v instanceof Vector4fc c) { put(c.x()); put(c.y()); put(c.z()); put(c.w()); }
    else if (v instanceof Vector3fc c) { put(c.x()); put(c.y()); put(c.z()); }
    else if (v instanceof MoonPhase m) put(m.index());
    else if (v instanceof TriState t) put(t == TriState.DEFAULT ? 0 : t == TriState.TRUE ? 1 : 2);
    else if (v instanceof Activity a) put(BuiltInRegistries.ACTIVITY.getId(a));
    else if (v instanceof BedRule r) {
      put(r.canSleep().ordinal()); put(r.canSetSpawn().ordinal()); put(r.destroyOnUse()); put(r.destroyOnLeave()); put(r.errorMessage().isPresent());
    } else if (v instanceof MobSpawnSettings s) {
      if (entry != 0) return; // The settings stay the same all day.
      for (MobCategory c : MobCategory.values()) {
        var list = s.getMobsInCategory(c);
        put(list != null);
        if (list == null) continue;
        for (var w : list.unwrap()) {
          put(BuiltInRegistries.ENTITY_TYPE.getId(w.value().type()));
          put(w.weight()); put(w.value().count().minInclusive()); put(w.value().count().maxInclusive()); put(w.value().count() instanceof UniformInt);
        }
      }
      for (EntityType<?> e : BuiltInRegistries.ENTITY_TYPE) {
        var c = s.getMobSpawnCost(e);
        if (c != null) { put(BuiltInRegistries.ENTITY_TYPE.getId(e)); put(Double.doubleToLongBits(c.energyBudget())); put(Double.doubleToLongBits(c.charge())); }
      }
    } else throw new IllegalStateException(at + " " + v);
  }
  static boolean client(EnvironmentAttribute<?> a) {
    return a.type() == AttributeTypes.PARTICLE || a.type() == AttributeTypes.AMBIENT_PARTICLES || a.type() == AttributeTypes.BACKGROUND_MUSIC || a.type() == AttributeTypes.AMBIENT_SOUNDS;
  }

  static void environment(HolderLookup.Provider all, String type, List<String> lines, boolean weather) {
    float[] sky = new float[2];
    long[] ticks = new long[1];
    ClockInstance clock = new ClockInstance() {
      public long totalTicks() { return ticks[0]; }
      public float partialTick() { return 0; }
      public float rate() { return 1; }
      public boolean isPaused() { return false; }
    };
    ClockManager clocks = (ClockManager) Proxy.newProxyInstance(Trace.class.getClassLoader(), new Class<?>[] {ClockManager.class}, (p, m, a) -> clock);
    var access = (WeatherAttributes.WeatherAccess) Proxy.newProxyInstance(Trace.class.getClassLoader(), new Class<?>[] {WeatherAttributes.WeatherAccess.class},
      (p, m, a) -> m.getName().toLowerCase().contains("thunder") ? sky[1] : sky[0]);
    List<Holder.Reference<Biome>> biomes = all.lookupOrThrow(Registries.BIOME).listElements().sorted(Comparator.comparing(b -> b.key().identifier().toString())).toList();
    var builder = EnvironmentAttributeSystem.builder();
    var dim = all.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.withDefaultNamespace(type))).value();
    builder.addConstantLayer(dim.attributes());
    Set<EnvironmentAttribute<?>> set = new LinkedHashSet<>();
    for (var b : biomes) set.addAll(b.value().getAttributes().keySet());
    for (EnvironmentAttribute a : set) builder.addPositionalLayer(a, (v, pos, w) -> biomes.get((int) pos.x).value().getAttributes().applyModifier(a, v));
    for (String l : lines) builder.addTimelineLayer((Holder<Timeline>) (Holder) all.lookupOrThrow(Registries.TIMELINE).getOrThrow(ResourceKey.create(Registries.TIMELINE, Identifier.withDefaultNamespace(l))), clocks);
    if (weather) WeatherAttributes.addBuiltinLayers(builder, access);
    var system = builder.build();
    for (int k = 0; k < 60; k++) {
      ticks[0] = k * 4111L;
      sky[0] = (k % 5) / 4.0F;
      sky[1] = sky[0] * ((k % 3) / 2.0F);
      system.invalidateTickCache();
      for (EnvironmentAttribute<?> a : BuiltInRegistries.ENVIRONMENT_ATTRIBUTE) {
        if (client(a)) continue;
        put(a, system.getDimensionValue(a), k);
        for (int b = 0; b < biomes.size(); b++) put(a, system.getValue(a, new Vec3(b, 0, 0), null), k);
      }
    }
    done("environment " + type);
  }

  static ServerLevel level(Server server, HolderLookup.Provider all, long seed) throws Exception {
    ServerLevel level = (ServerLevel) UNSAFE.allocateInstance(ServerLevel.class);
    set(ServerLevel.class, level, "server", server);
    set(Level.class, level, "random", new LegacyRandomSource(seed));
    set(Level.class, level, "dimension", Level.OVERWORLD);
    set(Level.class, level, "dimensionTypeRegistration", all.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.withDefaultNamespace("overworld"))));
    return level;
  }

  static void weather(Server server, HolderLookup.Provider all) throws Exception {
    Method step = ServerLevel.class.getDeclaredMethod("advanceWeatherCycle"), prepare = ServerLevel.class.getDeclaredMethod("prepareWeather", WeatherData.class);
    step.setAccessible(true);
    prepare.setAccessible(true);
    for (int seed = 1; seed <= 3; seed++) {
      server.weather = new WeatherData(seed == 2 ? 50 : 0, 0, 0, seed == 2, seed == 2);
      ServerLevel level = level(server, all, seed);
      if (server.weather.isRaining()) prepare.invoke(level, server.weather);
      for (int i = 0; i < 600000; i++) {
        if (i % 100003 == 100002) server.setWeatherParameters(0, 6000, true, i % 2 == 0);
        if (i % 150001 == 150000) level.resetWeatherCycle();
        server.rules.set(GameRules.ADVANCE_WEATHER, i % 70000 > 500, null);
        server.players.told.clear();
        step.invoke(level);
        put(level.getRainLevel(1.0F)); put(level.getThunderLevel(1.0F)); put(level.isRaining()); put(level.isThundering());
        var w = server.weather;
        put(w.getClearWeatherTime()); put(w.getRainTime()); put(w.getThunderTime()); put(w.isRaining()); put(w.isThundering());
        for (int t : server.players.told) put(t);
      }
    }
    done("weather");
  }

  static void clocks(Server server, HolderLookup.Provider all) throws Exception {
    var make = ServerClockManager.class.getDeclaredConstructor(PackedClockStates.class);
    make.setAccessible(true);
    ServerClockManager m = make.newInstance(PackedClockStates.EMPTY);
    set(ServerClockManager.class, m, "server", server);
    Field f = ServerClockManager.class.getDeclaredField("clocks");
    f.setAccessible(true);
    var map = (Map<Holder<WorldClock>, ServerClockManager.ServerClockInstance>) f.get(m);
    List<Holder<WorldClock>> list = new ArrayList<>(all.lookupOrThrow(Registries.WORLD_CLOCK).listElements().sorted(Comparator.comparing(c -> c.key().identifier().toString())).toList());
    for (var c : list) map.put(c, new ServerClockManager.ServerClockInstance());
    Method register = ServerClockManager.class.getDeclaredMethod("registerTimeMarker", ResourceKey.class, ClockTimeMarker.class);
    register.setAccessible(true);
    all.lookupOrThrow(Registries.TIMELINE).listElements().forEach(t -> t.value().registerTimeMarkers((k, v) -> {
      try { register.invoke(m, k, v); } catch (Exception e) { throw new RuntimeException(e); }
    }));
    String[] names = {"day", "midnight", "night", "noon", "roll_village_siege", "wake_up_from_sleep", "nothing"};
    LegacyRandomSource r = new LegacyRandomSource(7);
    for (int i = 0; i < 200000; i++) {
      Holder<WorldClock> c = list.get(r.nextInt(2));
      switch (r.nextInt(40)) {
        case 0 -> m.setRate(c, (r.nextInt(4000) + 1) / 256.0F);
        case 1 -> m.setPaused(c, r.nextInt(3) == 0);
        case 2 -> m.setTotalTicks(c, r.nextInt(100000));
        case 3 -> m.addTicks(c, r.nextInt(40000) - 20000);
        case 4, 5 -> put(m.moveToTimeMarker(c, ResourceKey.create(ClockTimeMarkers.ROOT_ID, Identifier.withDefaultNamespace(names[r.nextInt(7)]))).ordinal());
        default -> {
          server.rules.set(GameRules.ADVANCE_TIME, r.nextInt(9) != 0, null);
          m.tick();
        }
      }
      for (var x : list) {
        var s = m.getInstance(x);
        put(s.totalTicks()); put(s.partialTick()); put(s.packNetworkState(server).rate());
        for (String n : names) put(m.isAtTimeMarker(x, ResourceKey.create(ClockTimeMarkers.ROOT_ID, Identifier.withDefaultNamespace(n))));
      }
    }
    done("clocks");
  }

  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    HolderLookup.Provider all = VanillaRegistries.createWorldLookup();
    List<String> day = List.of("villager_schedule", "day", "moon", "early_game");
    environment(all, "overworld", day, true);
    environment(all, "overworld_caves", day, false);
    environment(all, "the_end", List.of("villager_schedule"), false);
    environment(all, "the_nether", List.of("villager_schedule"), false);
    Server server = (Server) UNSAFE.allocateInstance(Server.class);
    server.players = (Players) UNSAFE.allocateInstance(Players.class);
    server.players.told = new ArrayList<>();
    server.rules = new GameRules(FeatureFlags.VANILLA_SET);
    // `getGameTime` asks the overworld.
    ServerLevel overworld = level(server, all, 0);
    set(Level.class, overworld, "levelData", Proxy.newProxyInstance(Trace.class.getClassLoader(), new Class<?>[] {net.minecraft.world.level.storage.WritableLevelData.class}, (p, m, a) -> 0L));
    set(net.minecraft.server.MinecraftServer.class, server, "levels", Map.of(Level.OVERWORLD, overworld));
    weather(server, all);
    clocks(server, all);
    System.exit(0);
  }
}
