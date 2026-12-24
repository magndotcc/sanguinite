import com.mojang.authlib.GameProfile;
import com.mojang.authlib.services.*;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.serialization.JsonOps;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.Services;
import net.minecraft.server.dedicated.*;
import net.minecraft.server.jsonrpc.ManagementServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.notifications.NotificationManager;
import net.minecraft.server.permissions.*;
import net.minecraft.server.players.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.storage.WorldData;

// A made-up server for ManageCases: vanilla's own settings, player lists and game rules, and nothing else of a server.
// Its objects are made without running a constructor, so no Minecraft server is started or even built.
class ManageServer extends DedicatedServer {
    static final sun.misc.Unsafe UNSAFE;
    static {
        try { Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); UNSAFE = (sun.misc.Unsafe) f.get(null); } catch (Exception e) { throw new RuntimeException(e); }
    }
    // What was done to the server beyond its lists and settings.
    static final List<String> DONE = new ArrayList<>();
    // The people there are: {name, id, address}; the address is of those that are online. `Eve` isn't in the cache, `Nobody` is nowhere.
    static final String[][] PEOPLE = {
        {"Ann", "11111111-2222-3333-4444-555555555555", "10.0.0.1"}, {"bob", "00000000-0000-0000-0000-00000000000b", "10.0.0.2"},
        {"Cat", "c0c0c0c0-c0c0-4c0c-8c0c-c0c0c0c0c0c0", "10.0.0.2"}, {"Dan", "dddddddd-0000-4000-8000-000000000001", "::1"},
        {"Eve", "eeeeeeee-1111-4111-8111-111111111111", null}, {"Fay", "f0000000-0000-4000-8000-00000000000f", null},
        {"Gus", "12345678-9abc-4def-8123-456789abcdef", null},
    };
    static final boolean[] CACHED = {true, true, true, true, false, true, true};

    NotificationManager notices;
    People people;
    GameRules rules;
    boolean autosave, ready, saves;
    Difficulty difficulty;
    GameType gameType;

    ManageServer() { super(null, null, null, null, null, null, null, null, null, null); }

    @SuppressWarnings("unchecked")
    static <T> T blank(Class<T> of) { try { return (T) UNSAFE.allocateInstance(of); } catch (InstantiationException e) { throw new RuntimeException(e); } }

    static void put(Object to, Class<?> in, String field, Object value) {
        try { Field f = in.getDeclaredField(field); UNSAFE.putObject(to, UNSAFE.objectFieldOffset(f), value); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    static ManageServer make(Path dir, NotificationManager notices, ManagementServer rpc) throws Exception {
        ManageServer s = blank(ManageServer.class);
        Path file = dir.resolve("server.properties");
        Files.writeString(file, "white-list=false\nmotd=Hello\n");
        s.notices = notices;
        s.autosave = s.ready = s.saves = true;
        s.difficulty = Difficulty.EASY;
        s.gameType = GameType.SURVIVAL;
        s.rules = new GameRules(FeatureFlags.VANILLA_SET);
        put(s, DedicatedServer.class, "settings", new DedicatedServerSettings(file));
        put(s, DedicatedServer.class, "jsonRpcServer", rpc);
        put(s, net.minecraft.server.MinecraftServer.class, "worldData", Proxy.newProxyInstance(ManageServer.class.getClassLoader(), new Class<?>[] {WorldData.class}, (p, m, a) -> switch (m.getName()) {
            case "getDifficulty" -> s.difficulty;
            case "getGameType" -> s.gameType;
            case "setGameType" -> { s.gameType = (GameType) a[0]; yield null; }
            default -> throw new UnsupportedOperationException(m.getName());
        }));
        s.people = People.make(s, dir, notices);
        return s;
    }

    static class People extends DedicatedPlayerList {
        List<ServerPlayer> online;
        UserWhiteList allowed;
        ServerOpList ops;
        UserBanList bans;
        IpBanList ipBans;
        ManageServer server;
        People() { super(null, null, null); }
        static People make(ManageServer s, Path dir, NotificationManager notices) {
            People l = blank(People.class);
            l.server = s;
            l.online = new ArrayList<>();
            l.allowed = new UserWhiteList(dir.resolve("a.json").toFile(), notices);
            l.ops = new ServerOpList(dir.resolve("o.json").toFile(), notices);
            l.bans = new UserBanList(dir.resolve("b.json").toFile(), notices);
            l.ipBans = new IpBanList(dir.resolve("i.json").toFile(), notices);
            for (String[] p : PEOPLE) if (p[2] != null) l.online.add(Player.make(p));
            return l;
        }
        public UserWhiteList getWhiteList() { return allowed; }
        public ServerOpList getOps() { return ops; }
        public UserBanList getBans() { return bans; }
        public IpBanList getIpBans() { return ipBans; }
        public List<ServerPlayer> getPlayers() { return online; }
        public ServerPlayer getPlayer(UUID id) { for (ServerPlayer p : online) if (p.getGameProfile().id().equals(id)) return p; return null; }
        public ServerPlayer getPlayerByName(String name) { for (ServerPlayer p : online) if (p.getGameProfile().name().equalsIgnoreCase(name)) return p; return null; }
        public List<ServerPlayer> getPlayersWithAddress(String ip) { List<ServerPlayer> out = new ArrayList<>(); for (ServerPlayer p : online) if (p.getIpAddress().equals(ip)) out.add(p); return out; }
        public void remove(ServerPlayer p) { DONE.add("remove " + p.getGameProfile().name()); online.removeIf(x -> x == p); server.notices.playerLeft(p); }
        // As `PlayerList.op`, whose next step tells the player.
        public void op(NameAndId who, Optional<LevelBasedPermissionSet> level, Optional<Boolean> bypass) {
            ops.add(new ServerOpListEntry(who, level.orElse(server.operatorUserPermissions()), bypass.orElse(ops.canBypassPlayerLimit(who))));
            if (getPlayer(who.id()) != null) DONE.add("permissions " + who.name());
        }
        public void deop(NameAndId who) { if (ops.remove(who) && getPlayer(who.id()) != null) DONE.add("permissions " + who.name()); }
        public void setViewDistance(int d) { DONE.add("view distance " + d); }
        public void setSimulationDistance(int d) { DONE.add("simulation distance " + d); }
    }

    static class Player extends ServerPlayer {
        GameProfile who;
        String address;
        Player() { super(null, null, null, null); }
        static Player make(String[] p) {
            Player x = blank(Player.class);
            x.who = new GameProfile(UUID.fromString(p[1]), p[0]);
            x.address = p[2];
            put(x, net.minecraft.world.entity.player.Player.class, "gameProfile", x.who);
            Link l = blank(Link.class);
            l.name = p[0];
            x.connection = l;
            return x;
        }
        public GameProfile getGameProfile() { return who; }
        public NameAndId nameAndId() { return new NameAndId(who); }
        public String getIpAddress() { return address; }
        public void sendSystemMessage(Component c, boolean overlay) { DONE.add((overlay ? "overlay " : "message ") + who.name() + " " + json(c)); }
    }

    static class Link extends ServerGamePacketListenerImpl {
        String name;
        Link() { super(null, null, null, null); }
        public void disconnect(Component c) { DONE.add("disconnect " + name + " " + json(c)); }
        public void send(Packet<?> p) { DONE.add("send " + name + " " + p.getClass().getSimpleName()); }
    }

    static String json(Component c) { return ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, c).getOrThrow().toString(); }

    static Optional<NameAndId> find(boolean cachedOnly, UUID id, String name) {
        for (int i = 0; i < PEOPLE.length; i++) {
            NameAndId p = new NameAndId(UUID.fromString(PEOPLE[i][1]), PEOPLE[i][0]);
            if ((!cachedOnly || CACHED[i]) && (id != null ? p.id().equals(id) : p.name().equalsIgnoreCase(name))) return Optional.of(p);
        }
        return Optional.empty();
    }

    public NotificationManager notificationManager() { return notices; }
    public RegistryAccess.Frozen registryAccess() { return RegistryAccess.EMPTY; }
    public DedicatedPlayerList getPlayerList() { return people; }
    public GameRules getGameRules() { return rules; }
    public Iterable<ServerLevel> getAllLevels() { return List.of(); }
    public boolean isAutoSave() { return autosave; }
    public boolean setAutoSave(boolean on) { boolean was = autosave != on; autosave = on; return was; }
    public boolean isReady() { return ready; }
    public void setDifficulty(Difficulty d, boolean ignoreLock) { difficulty = d; DONE.add("difficulty " + d.getSerializedName()); }
    public boolean saveEverything(boolean silent, boolean flush, boolean force) { DONE.add("save " + silent + " " + flush + " " + force); return saves; }
    public void halt(boolean wait) { DONE.add("halt " + wait); }
    public <T> void onGameRuleChanged(GameRule<T> rule, T value) { notices.onGameRuleChanged(rule, value); }
    public <V> CompletableFuture<V> submit(Supplier<V> what) { return CompletableFuture.supplyAsync(what, Runnable::run); }
    public CompletableFuture<Void> submit(Runnable what) { return CompletableFuture.runAsync(what, Runnable::run); }
    public int enforceGameTypeForPlayers(GameType t) { DONE.add("game mode for all " + (t == null ? "none" : t.getSerializedName())); return 0; }
    public Services services() {
        UserNameToIdResolver cache = new UserNameToIdResolver() {
            public void add(NameAndId p) {}
            public Optional<NameAndId> get(String name) { return find(false, null, name); }
            public Optional<NameAndId> get(UUID id) { return find(true, id, null); }
            public void resolveOfflineUsers(boolean v) {}
            public void save() {}
        };
        SessionService session = (SessionService) Proxy.newProxyInstance(ManageServer.class.getClassLoader(), new Class<?>[] {SessionService.class}, (p, m, a) -> {
            if (!m.getName().equals("fetchProfile")) throw new UnsupportedOperationException(m.getName());
            return find(false, (UUID) a[0], null).map(x -> new ProfileResult(new GameProfile(x.id(), x.name()))).orElse(null);
        });
        return new Services(session, null, null, cache, null);
    }
}
