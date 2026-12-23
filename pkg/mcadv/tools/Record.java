// Records what vanilla's own advancement classes answer, for ../*_tests.blood. No server is started:
// the server, the level and the player are empty shells, made without their constructors, for the
// classes under test to ask.
// usage: tools/java -Xmx1g -cp <vanilla's classpath> Record.java OUT_DIR SEED [layout times vanilla progress]
//   layout.jsonl    random trees: positions and visibility
//   progress.jsonl  random advancements, and what a player's progress makes of awards, saves and packets
//   times.jsonl     times as progress files write them, whole and broken
//   vanilla.jsonl   the game's own advancements as a player joins, in vanilla's order
import com.google.gson.*;
import com.mojang.serialization.*;
import io.netty.buffer.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.stream.*;
import net.minecraft.*;
import net.minecraft.advancements.*;
import net.minecraft.advancements.triggers.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.advancements.*;
import net.minecraft.server.dedicated.*;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.*;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.*;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.phys.Vec3;

public class Record {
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
  static Object get(Class<?> c, Object o, String name) throws Exception {
    Field f = c.getDeclaredField(name);
    f.setAccessible(true);
    return f.get(o);
  }
  @SuppressWarnings("unchecked") static <T> T make(Class<T> c) throws Exception { return (T) UNSAFE.allocateInstance(c); }

  static JsonArray events = new JsonArray();
  static RegistryAccess access;
  static void event(String kind, JsonElement v) { JsonArray a = new JsonArray(); a.add(kind); a.add(v); events.add(a); }
  static String hex(ByteBuf b) { return ByteBufUtil.hexDump(b); }

  static class Players extends DedicatedPlayerList {
    Players() { super(null, null, null); }
    @Override public void broadcastSystemMessage(Component c, boolean overlay) {
      event("chat", ComponentSerialization.CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE), c).getOrThrow());
    }
  }
  static class Server extends DedicatedServer {
    GameRules rules;
    Players players;
    Server() { super(null, null, null, null, null, null, null, null, null, null); }
    @Override public GameRules getGameRules() { return rules; }
    @Override public GameRules getGlobalGameRules() { return rules; }
    @Override public ServerFunctionManager getFunctions() { return null; }
    @Override public ReloadableServerRegistries.Holder reloadableRegistries() { return new ReloadableServerRegistries.Holder(access); }
    @Override public DedicatedPlayerList getPlayerList() { return players; }
  }
  static class Wire extends ServerGamePacketListenerImpl {
    Wire() { super(null, null, null, null); }
    @Override public void send(Packet<?> p) {
      try { if (before != null) stamp(Record.player.held, before, at); } catch (Exception e) { throw new RuntimeException(e); }
      RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
      if (p instanceof ClientboundUpdateAdvancementsPacket u) {
        ClientboundUpdateAdvancementsPacket.STREAM_CODEC.encode(b, u);
        event("update", new JsonPrimitive(hex(b)));
      } else if (p instanceof ClientboundSelectAdvancementsTabPacket s) {
        ClientboundSelectAdvancementsTabPacket.STREAM_CODEC.encode(b, s);
        event("tab", new JsonPrimitive(hex(b)));
      } else throw new IllegalStateException(p.toString());
    }
  }
  static class Player extends ServerPlayer {
    ServerLevel at;
    PlayerAdvancements held;
    Player() { super(null, null, null, null); }
    @Override public ServerLevel level() { return at; }
    @Override public Vec3 position() { return Vec3.ZERO; }
    @Override public Component getDisplayName() { return Component.literal("Steve"); }
    @Override public PlayerAdvancements getAdvancements() { return held; }
    @Override public void giveExperiencePoints(int n) { event("xp", new JsonPrimitive(n)); }
    @Override public void awardRecipesByKey(List<ResourceKey<Recipe<?>>> l) {
      JsonArray a = new JsonArray();
      for (var k : l) a.add(k.identifier().toString());
      event("recipes", a);
    }
  }

  static Random r;
  // Everything obtained since `before` was obtained at `at`, which the tests are told.
  static Instant before, at;
  static Player player;
  static Server server;
  static final List<String> LOG = Collections.synchronizedList(new ArrayList<>());

  static void listen() {
    var root = (org.apache.logging.log4j.core.Logger) org.apache.logging.log4j.LogManager.getRootLogger();
    var appender = new org.apache.logging.log4j.core.appender.AbstractAppender("record", null, null, true, org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY) {
      @Override public void append(org.apache.logging.log4j.core.LogEvent e) { if (e.getLoggerName().contains("dvancement")) LOG.add(e.getLevel() + " " + e.getMessage().getFormattedMessage()); }
    };
    appender.start();
    var config = root.getContext().getConfiguration();
    for (var l : config.getLoggers().values()) l.addAppender(appender, null, null);
    root.getContext().updateLoggers();
  }
  static JsonArray log() { JsonArray a = new JsonArray(); for (String s : LOG) a.add(s.replace(file.toString(), "FILE")); LOG.clear(); return a; }
  static Path file;

  static <T> T pick(List<T> l) { return l.get(r.nextInt(l.size())); }
  static final List<String> WORDS = List.of("root", "a", "b", "c", "mine_stone", "kill", "x/y", "adventure/root", "story", "Aa", "BB", "z", "nether", "end", "q", "w", "e", "husbandry/plant", "t", "smelt");

  static JsonObject display(boolean root) {
    JsonObject d = new JsonObject();
    JsonObject icon = new JsonObject();
    icon.addProperty("id", pick(List.of("minecraft:stone", "minecraft:diamond_sword", "minecraft:map", "minecraft:apple")));
    if (r.nextInt(3) == 0) icon.addProperty("count", 1 + r.nextInt(5));
    if (r.nextInt(4) == 0) icon.add("components", JsonParser.parseString("{\"minecraft:enchantment_glint_override\":true}"));
    d.add("icon", icon);
    d.add("title", text());
    d.add("description", text());
    if (root) d.addProperty("background", pick(List.of("minecraft:gui/advancements/backgrounds/stone", "a:b")));
    if (r.nextInt(2) == 0) d.addProperty("frame", pick(List.of("task", "challenge", "goal")));
    if (r.nextInt(3) == 0) d.addProperty("show_toast", r.nextBoolean());
    if (r.nextInt(3) == 0) d.addProperty("announce_to_chat", r.nextBoolean());
    if (r.nextInt(3) == 0) d.addProperty("hidden", r.nextBoolean());
    return d;
  }
  static JsonElement text() {
    return JsonParser.parseString(pick(List.of("\"plain\"", "{\"translate\":\"advancements.story.root.title\"}", "{\"text\":\"red\",\"color\":\"red\"}", "{\"text\":\"\",\"extra\":[\"b\",{\"text\":\"c\",\"bold\":true}]}",
      "{\"text\":\"blue\",\"color\":\"blue\",\"italic\":false,\"hover_event\":{\"action\":\"show_text\",\"value\":\"h\"}}", "{\"text\":\"g\",\"color\":\"green\"}", "{\"text\":\"i\",\"insertion\":\"q\"}", "\"\\u00e4\\ud83d\\ude00\"")));
  }

  static final List<String> TRIGGERS = List.of("impossible", "tick", "location", "slept_in_bed", "hero_of_the_village", "voluntary_exile", "avoid_vibration");
  static JsonObject advancement(List<String> ids, List<String> all, int most) {
    JsonObject a = new JsonObject();
    boolean root = ids.isEmpty() || r.nextInt(8) == 0;
    if (!root) a.addProperty("parent", r.nextInt(25) == 0 ? "minecraft:nowhere" : pick(r.nextInt(20) == 0 ? all : ids));
    if (r.nextInt(10) < 7) a.add("display", display(root));
    if (r.nextInt(3) == 0) {
      JsonObject w = new JsonObject();
      if (r.nextBoolean()) w.addProperty("experience", r.nextInt(100));
      if (r.nextBoolean()) { JsonArray l = new JsonArray(); for (int i = r.nextInt(3); i >= 0; i--) l.add("minecraft:r" + r.nextInt(5)); w.add("recipes", l); }
      a.add("rewards", w);
    }
    JsonObject c = new JsonObject();
    int n = 1 + r.nextInt(r.nextInt(6) == 0 ? most : 5);
    List<String> names = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      String name = r.nextInt(3) == 0 ? pick(WORDS) : "c" + r.nextInt(most * 3);
      if (names.contains(name)) continue;
      names.add(name);
      JsonObject t = new JsonObject();
      t.addProperty("trigger", "minecraft:" + pick(TRIGGERS));
      c.add(name, t);
    }
    a.add("criteria", c);
    if (r.nextInt(3) > 0) {
      List<List<String>> req = new ArrayList<>();
      for (String s : names) { if (req.isEmpty() || r.nextBoolean()) req.add(new ArrayList<>()); pick(req).add(s); }
      req.removeIf(List::isEmpty);
      if (r.nextInt(5) == 0) pick(req).add(pick(names));
      JsonArray q = new JsonArray();
      for (var l : req) { JsonArray s = new JsonArray(); l.forEach(s::add); q.add(s); }
      a.add("requirements", q);
    }
    if (r.nextInt(3) == 0) a.addProperty("sends_telemetry_event", r.nextBoolean());
    return a;
  }

  static ServerAdvancementManager manager(Map<Identifier, Advancement> all) {
    MappedRegistry<Advancement> reg = new MappedRegistry<>(Registries.ADVANCEMENT, Lifecycle.stable());
    all.forEach((id, a) -> Registry.register(reg, id, a));
    reg.freeze();
    return new ServerAdvancementManager(HolderLookup.Provider.create(Stream.of(reg)));
  }
  // What the tests need to have the same tree: the order of what vanilla keeps by address or by chance.
  static JsonObject world(ServerAdvancementManager m, boolean json) {
    JsonObject w = new JsonObject();
    JsonArray list = new JsonArray();
    var ops = access.createSerializationContext(JsonOps.INSTANCE);
    for (AdvancementHolder h : m.getAllAdvancements()) {
      JsonObject a = new JsonObject();
      a.addProperty("id", h.id().toString());
      if (json) a.addProperty("json", Advancement.CODEC.encodeStart(ops, h.value()).getOrThrow().toString());
      else { JsonArray c = new JsonArray(); h.value().criteria().keySet().forEach(c::add); a.add("criteria", c); }
      AdvancementNode n = m.tree().get(h);
      if (n != null) {
        JsonArray c = new JsonArray();
        for (var x : n.children()) c.add(x.holder().id().toString());
        a.add("children", c);
        a.addProperty("x", Float.floatToRawIntBits(n.x()));
        a.addProperty("y", Float.floatToRawIntBits(n.y()));
      }
      list.add(a);
    }
    w.add("advancements", list);
    JsonArray t = new JsonArray();
    for (var n : m.tree().nodes()) t.add(n.holder().id().toString());
    w.add("tree", t);
    return w;
  }

  static final Field OBTAINED;
  static {
    try { OBTAINED = CriterionProgress.class.getDeclaredField("obtained"); OBTAINED.setAccessible(true); } catch (Exception e) { throw new RuntimeException(e); }
  }
  static void stamp(PlayerAdvancements p, Instant before, Instant time) throws Exception {
    for (AdvancementProgress a : ((Map<?, AdvancementProgress>) get(PlayerAdvancements.class, p, "progress")).values())
      for (CriterionProgress c : ((Map<?, CriterionProgress>) get(AdvancementProgress.class, a, "criteria")).values()) {
        Instant at = c.getObtained();
        if (at != null && !at.isBefore(before)) OBTAINED.set(c, time);
      }
  }
  static Instant time() { return Instant.ofEpochMilli((r.nextInt(4) == 0 ? 1700000000L + r.nextInt(5) : r.nextInt(1790000000)) * 1000 + r.nextInt(1000)); }

  static String when(int bad) {
    String s = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(time().atZone(ZoneOffset.ofTotalSeconds((r.nextInt(120) - 60) * 900)));
    while (bad > 0 && r.nextInt(bad) == 0) {
      int i = r.nextInt(s.length());
      String c = pick(List.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "9", "-", "+", " ", ":", "Z", "", "T", "00", "31", "24:00:00", "60", "02-30", "18"));
      s = s.substring(0, i) + c + s.substring(Math.min(s.length(), i + (r.nextInt(4) == 0 ? 0 : c.length())));
    }
    return s;
  }
  static String progressFile(ServerAdvancementManager m) {
    JsonObject o = new JsonObject();
    List<AdvancementHolder> all = new ArrayList<>(m.getAllAdvancements());
    int bad = r.nextInt(3) == 0 ? 30 : 0;
    if (r.nextInt(8) == 0) o.addProperty("DataVersion", 5141);
    for (int i = r.nextInt(8); i > 0; i--) {
      AdvancementHolder h = pick(all);
      String id = r.nextInt(8) == 0 ? "minecraft:gone" + r.nextInt(3) : h.id().toString();
      if (r.nextInt(6) == 0) id = id.replace("minecraft:", "");
      if (bad > 0 && r.nextInt(bad) == 0) id = "Bad id";
      JsonObject p = new JsonObject(), c = new JsonObject();
      for (String n : h.value().criteria().keySet()) if (r.nextInt(3) > 0) c.addProperty(n, when(bad * 4));
      while (r.nextInt(3) == 0) c.addProperty("old" + r.nextInt(9), when(bad * 4));
      if (r.nextInt(12) > 0) p.add("criteria", c);
      if (bad > 0 && r.nextInt(bad) == 0) p.add("criteria", new JsonPrimitive(3));
      if (r.nextInt(4) > 0) p.addProperty("done", r.nextBoolean());
      if (bad > 0 && r.nextInt(bad) == 0) p.add("done", pick(List.of(new JsonPrimitive("true"), new JsonPrimitive(1), JsonNull.INSTANCE)));
      o.add(id, bad > 0 && r.nextInt(bad) == 0 ? new JsonArray() : p);
    }
    if (!o.has("DataVersion")) o.addProperty("DataVersion", 5141);
    String s = r.nextBoolean() ? o.toString() : new GsonBuilder().setPrettyPrinting().create().toJson(o);
    if (bad > 0 && r.nextInt(6) == 0) s = s.substring(0, r.nextInt(s.length()));
    if (bad > 0 && r.nextInt(12) == 0) s = pick(List.of("", "[]", "null", "{}", "{\"DataVersion\":5141}", "3"));
    return s;
  }
  static JsonObject op(String name, Object... args) {
    JsonObject o = new JsonObject();
    JsonArray a = new JsonArray();
    a.add(name);
    for (Object x : args) if (x instanceof JsonElement e) a.add(e); else if (x instanceof Number n) a.add(n); else if (x instanceof Boolean b) a.add(b); else a.add(x == null ? null : x.toString());
    o.add("op", a);
    return o;
  }

  static List<AdvancementHolder> through(AdvancementNode n, AdvancementHolder h, boolean parents, boolean children) throws Exception {
    if (n == null) return List.of(h);
    List<AdvancementHolder> l = new ArrayList<>();
    if (parents) for (var p = n.parent(); p != null; p = p.parent()) l.add(p.holder());
    l.add(h);
    if (children) {
      Method m = net.minecraft.server.commands.AdvancementCommands.class.getDeclaredMethod("addChildren", AdvancementNode.class, List.class);
      m.setAccessible(true);
      m.invoke(null, n, l);
    }
    return l;
  }

  static void steps(ServerAdvancementManager m, int count, List<JsonObject> out) throws Exception {
    events = new JsonArray();
    PlayerAdvancements p;
    JsonObject start;
    if (r.nextInt(3) == 0) { Files.deleteIfExists(file); start = op("new", (Object) null); }
    else { String s = progressFile(m); Files.writeString(file, s); start = op("new", s); }
    p = new PlayerAdvancements(DataFixers.getDataFixer(), server.players, m, file, player);
    player.held = p;
    start.add("events", events); start.add("log", log());
    out.add(start);
    List<AdvancementHolder> all = new ArrayList<>(m.getAllAdvancements());
    Class<?> action = Class.forName("net.minecraft.server.commands.AdvancementCommands$Action");
    Method perform = action.getDeclaredMethod("perform", ServerPlayer.class, Iterable.class, boolean.class);
    perform.setAccessible(true);
    for (int i = 0; i < count; i++) {
      events = new JsonArray();
      before = Instant.now(); at = time();
      AdvancementHolder h = pick(all);
      JsonObject o;
      switch (r.nextInt(12)) {
        case 0, 1, 2 -> {
          String c = r.nextInt(12) == 0 ? "nothing" : pick(new ArrayList<>(h.value().criteria().keySet()));
          o = op("award", h.id(), c, at.toEpochMilli());
          o.addProperty("result", p.award(h, c));
        }
        case 3 -> {
          String c = pick(new ArrayList<>(h.value().criteria().keySet()));
          o = op("revoke", h.id(), c);
          o.addProperty("result", p.revoke(h, c));
        }
        case 4, 5, 6 -> { boolean show = r.nextBoolean(); o = op("flush", show); p.flushDirty(player, show); }
        case 7 -> { boolean none = r.nextInt(4) == 0; o = op("tab", none ? null : h.id()); p.setSelectedTab(none ? null : h); }
        case 8 -> {
          // Vanilla's own criteria of `location` ask about the world.
          String t = pick(TRIGGERS.subList(all.size() > 1000 ? 3 : 1, TRIGGERS.size()));
          o = op("fire", "minecraft:" + t, at.toEpochMilli());
          ((PlayerTrigger) BuiltInRegistries.TRIGGER_TYPES.getValue(Identifier.withDefaultNamespace(t))).trigger(player);
        }
        case 9 -> { p.save(); o = op("save"); o.addProperty("file", Files.readString(file)); }
        case 10 -> {
          boolean grant = r.nextInt(3) > 0;
          boolean parents = r.nextBoolean(), children = r.nextBoolean();
          boolean every = r.nextInt(4) == 0;
          boolean show = !(every && grant);
          o = op("command", grant, every ? null : h.id(), parents, children, show, at.toEpochMilli());
          Collection<AdvancementHolder> targets = every ? m.getAllAdvancements() : through(m.tree().get(h), h, parents, children);
          JsonArray t = new JsonArray();
          for (var x : targets) t.add(x.id().toString());
          o.add("targets", t);
          o.addProperty("result", (int) perform.invoke(action.getEnumConstants()[grant ? 0 : 1], player, targets, show));
        }
        default -> {
          if (r.nextInt(3) > 0) { p.save(); o = op("reload", (Object) null); }
          else { String s = progressFile(m); Files.writeString(file, s); o = op("reload", s); }
          p.reload(m);
        }
      }
      stamp(p, before, at);
      o.add("events", events);
      JsonArray l = log();
      if (!l.isEmpty()) o.add("log", l);
      out.add(o);
    }
  }

  static void write(Path to, List<JsonObject> lines) throws Exception {
    Gson g = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
    try (var w = Files.newBufferedWriter(to)) { for (var l : lines) { w.write(g.toJson(l)); w.newLine(); } }
    System.err.println("RECORDED " + to.getFileName() + " " + lines.size());
  }

  static void layout(Path to) throws Exception {
    List<JsonObject> out = new ArrayList<>();
    for (int k = 0; k < 3000; k++) {
      int n = 1 + r.nextInt(k % 20 == 0 ? 150 : 25);
      int[] parent = new int[n];
      AdvancementNode[] node = new AdvancementNode[n];
      JsonArray nodes = new JsonArray();
      int chain = 1 + r.nextInt(6);
      Map<AdvancementNode, Integer> index = new IdentityHashMap<>();
      for (int i = 0; i < n; i++) {
        parent[i] = i == 0 ? -1 : Math.max(0, r.nextInt(3) == 0 ? r.nextInt(i) : i - 1 - r.nextInt(Math.min(i, chain)));
        boolean shown = i == 0 ? r.nextInt(10) > 0 : r.nextInt(8) > 0, hidden = r.nextInt(6) == 0;
        Optional<DisplayInfo> d = shown ? Optional.of(new DisplayInfo(new ItemStackTemplate(Items.STONE), Component.empty(), Component.empty(), Optional.empty(), AdvancementType.TASK, true, true, hidden)) : Optional.empty();
        var a = new Advancement(Optional.empty(), d, AdvancementRewards.EMPTY, Map.of(), AdvancementRequirements.EMPTY, false);
        node[i] = new AdvancementNode(new AdvancementHolder(Identifier.withDefaultNamespace("n" + i), a), i == 0 ? null : node[parent[i]]);
        index.put(node[i], i);
        if (i > 0) node[parent[i]].addChild(node[i]);
      }
      if (node[0].advancement().display().isPresent()) TreeNodePosition.run(node[0]);
      for (int i = 0; i < n; i++) {
        JsonArray a = new JsonArray();
        var d = node[i].advancement().display();
        a.add(d.isEmpty() ? 0 : d.get().hidden() ? 2 : 1);
        a.add(Float.floatToRawIntBits(node[i].x()));
        a.add(Float.floatToRawIntBits(node[i].y()));
        JsonArray c = new JsonArray();
        for (var x : node[i].children()) c.add(index.get(x));
        a.add(c);
        nodes.add(a);
      }
      JsonObject o = new JsonObject();
      o.add("nodes", nodes);
      JsonArray seen = new JsonArray();
      for (int v = 0; v < 3; v++) {
        StringBuilder done = new StringBuilder();
        int odds = 1 + r.nextInt(20);
        for (int i = 0; i < n; i++) done.append(r.nextInt(odds) == 0 ? '1' : '0');
        StringBuilder order = new StringBuilder();
        AdvancementVisibilityEvaluator.evaluateVisibility(node[r.nextInt(n)], x -> done.charAt(index.get(x)) == '1', (x, y) -> order.append(index.get(x)).append(y ? "+" : "-"));
        JsonArray a = new JsonArray();
        a.add(done.toString());
        a.add(order.toString());
        seen.add(a);
      }
      o.add("visible", seen);
      out.add(o);
    }
    write(to, out);
  }

  static void times(Path to) throws Exception {
    List<JsonObject> out = new ArrayList<>();
    Field f = AdvancementProgress.class.getDeclaredField("OBTAINED_TIME_CODEC");
    f.setAccessible(true);
    Codec<Instant> codec = (Codec<Instant>) f.get(null);
    Set<String> seen = new HashSet<>();
    while (out.size() < 20000) {
      String s = out.size() < 4000 ? when(0) : when(2 + r.nextInt(3));
      if (!seen.add(s)) continue;
      JsonObject o = new JsonObject();
      o.addProperty("s", s);
      var got = codec.parse(JsonOps.INSTANCE, new JsonPrimitive(s));
      if (got.isSuccess()) {
        Instant i = got.getOrThrow();
        o.addProperty("sec", i.getEpochSecond());
        int zone = (r.nextInt(145) - 72) * 900;
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofTotalSeconds(zone)));
        o.addProperty("zone", zone);
        o.addProperty("text", codec.encodeStart(JsonOps.INSTANCE, i).getOrThrow().getAsString());
      }
      out.add(o);
    }
    write(to, out);
  }

  public static void main(String[] args) throws Exception {
    Path dir = Path.of(args[0]);
    r = new Random(Long.parseLong(args[1]));
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    file = Files.createTempDirectory(dir, "scratch").resolve("p.json");
    listen();
    List<String> sets = args.length > 2 ? List.of(args).subList(2, args.length) : List.of("layout", "times", "vanilla", "progress");
    if (sets.contains("layout")) layout(dir.resolve("layout.jsonl"));
    if (sets.contains("times")) times(dir.resolve("times.jsonl"));
    if (sets.contains("vanilla") || sets.contains("progress")) players(dir, sets);
    Files.deleteIfExists(file);
    Files.delete(file.getParent());
    System.exit(0);
  }

  // Vanilla sends an item's components in the order of their types' addresses, another one each run. Here they get
  // the order that pkg/mcslot sends them in.
  static final List<String> ORDER = List.of("item_name", "tooltip_display", "rarity", "banner_patterns");
  static void order(net.minecraft.core.component.DataComponentPatch p) throws Exception {
    if (p.size() < 2) return;
    Map<net.minecraft.core.component.DataComponentType<?>, Object> old = (Map<net.minecraft.core.component.DataComponentType<?>, Object>) get(p.getClass(), p, "map");
    var sorted = new it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap<net.minecraft.core.component.DataComponentType<?>, Object>();
    old.entrySet().stream().sorted(Comparator.comparing(e -> {
      int i = ORDER.indexOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(e.getKey()).getPath());
      if (i < 0) throw new IllegalStateException(e.getKey().toString());
      return i;
    })).forEach(e -> sorted.put(e.getKey(), e.getValue()));
    set(p.getClass(), p, "map", sorted);
  }

  // The game's own data, with `access` as a server has it.
  static MultiPackResourceManager load() throws Exception {
    var packs = ServerPacksSource.createVanillaTrustedRepository();
    packs.reload();
    packs.setSelected(List.of("vanilla"));
    var manager = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected());
    var layers = RegistryLayer.createRegistryAccess();
    var tags = TagLoader.loadTagsForExistingRegistries(manager, layers.getLayer(RegistryLayer.STATIC));
    var context = TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD), tags);
    var world = RegistryDataLoader.load(manager, context, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    List<HolderLookup.RegistryLookup<?>> more = new ArrayList<>(context);
    world.listRegistries().forEach(more::add);
    var reloadable = RegistryDataLoader.load(manager, more, RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join();
    access = layers.replaceFrom(RegistryLayer.WORLD, world, reloadable).compositeAccess();
    tags.forEach(t -> t.apply());
    return manager;
  }

  static void players(Path dir, List<String> sets) throws Exception {
    var manager = load();

    server = make(Server.class);
    server.rules = new GameRules(FeatureFlags.VANILLA_SET);
    server.players = make(Players.class);
    ServerLevel level = make(ServerLevel.class);
    set(ServerLevel.class, level, "server", server);
    player = make(Player.class);
    player.at = level;
    player.connection = make(Wire.class);
    LOG.clear();

    if (sets.contains("vanilla")) {
      ServerAdvancementManager real = new ServerAdvancementManager(access);
      for (AdvancementHolder h : real.getAllAdvancements()) if (h.value().display().isPresent()) order(h.value().display().get().icon().components());
      List<JsonObject> out = new ArrayList<>();
      JsonObject w = world(real, false);
      w.add("log", log());
      TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofTotalSeconds(3600)));
      w.addProperty("zone", 3600);
      // Every advancement as a client gets it, and its name in the chat.
      int i = 0;
      for (AdvancementHolder h : real.getAllAdvancements()) {
        JsonObject a = w.getAsJsonArray("advancements").get(i++).getAsJsonObject();
        try (var in = manager.getResourceOrThrow(h.id().withPath(p -> "advancement/" + p + ".json")).openAsReader()) { a.addProperty("json", JsonParser.parseReader(in).toString()); }
        RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        AdvancementHolder.STREAM_CODEC.encode(b, h);
        a.addProperty("wire", hex(b));
        a.add("name", ComponentSerialization.CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE), Advancement.name(h)).getOrThrow());
      }
      out.add(w);
      for (int k = 0; k < 6; k++) steps(real, 60, out);
      write(dir.resolve("vanilla.jsonl"), out);
    }
    if (sets.contains("progress")) {
      List<JsonObject> out = new ArrayList<>();
      for (int k = 0; k < 400; k++) {
        int zone = (r.nextInt(145) - 72) * 900;
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofTotalSeconds(zone)));
        Set<Identifier> ids = new TreeSet<>();
        int n = 1 + r.nextInt(k % 10 == 0 ? 60 : 14);
        for (int i = 0; i < n; i++) ids.add(Identifier.fromNamespaceAndPath(r.nextInt(6) == 0 ? pick(List.of("a", "zz")) : "minecraft", pick(WORDS).toLowerCase(Locale.ROOT) + (r.nextInt(3) == 0 ? "" : r.nextInt(30))));
        List<String> names = ids.stream().map(Object::toString).toList();
        Map<Identifier, Advancement> all = new LinkedHashMap<>();
        // Most have a parent that comes before them in another order than that of their names.
        List<Identifier> mixed = new ArrayList<>(ids);
        Collections.shuffle(mixed, r);
        int width = 1 + r.nextInt(6);
        for (int i = 0; i < mixed.size(); i++) {
          List<String> earlier = mixed.subList(Math.max(0, i - width), i).stream().map(Object::toString).toList();
          all.put(mixed.get(i), Advancement.CODEC.parse(access.createSerializationContext(JsonOps.INSTANCE), advancement(earlier, names, k % 7 == 0 ? 40 : 8)).getOrThrow());
        }
        for (Identifier id : ids) all.put(id, all.remove(id));
        LOG.clear();
        ServerAdvancementManager m = manager(all);
        server.rules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, k % 9 != 0, null);
        JsonObject w = world(m, true);
        w.addProperty("zone", zone);
        w.addProperty("messages", k % 9 != 0);
        w.add("log", log());
        out.add(w);
        steps(m, 60, out);
      }
      write(dir.resolve("progress.jsonl"), out);
    }
  }
}
