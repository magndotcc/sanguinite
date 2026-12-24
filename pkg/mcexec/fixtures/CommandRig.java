package mcexecfixtures;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import net.minecraft.SharedConstants;
import net.minecraft.commands.*;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.dedicated.*;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.permissions.*;
import net.minecraft.server.players.*;
import net.minecraft.server.rcon.RconConsoleSource;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.Util;
import net.minecraft.world.*;
import net.minecraft.world.clock.*;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.*;
import net.minecraft.world.level.entity.*;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.timers.TimerQueue;
import net.minecraft.world.phys.*;

/** Vanilla's own commands on a server that never starts: real scoreboard, storage, entities and players, and levels that are a map of blocks. */
public final class CommandRig {
    static final Object UNSAFE;
    static { try { var f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe"); f.setAccessible(true); UNSAFE = f.get(null); } catch (Exception e) { throw new IllegalStateException(e); } }
    @SuppressWarnings("unchecked") static <T> T blank(Class<T> c) {
        try { return (T) UNSAFE.getClass().getMethod("allocateInstance", Class.class).invoke(UNSAFE, c); } catch (Exception e) { throw new IllegalStateException(e); }
    }
    static void put(Class<?> c, String name, Object on, Object v) { Watch.put(c, name, on, v); }

    final RegistryAccess access;
    final LayeredRegistryAccess<RegistryLayer> layers;
    final Path files;
    Server server;
    Players players;
    List<Sim> levels;
    RconConsoleSource rcon;
    IdentityHashMap<Entity, Integer> numbers;
    List<Entity> all;
    Set<Entity> gone;
    int seq, nextId;
    long now, gameTime;

    CommandRig(Path files) throws Exception {
        this.files = files;
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        Pair<WorldDataConfiguration, CloseableResourceManager> packs = new WorldLoader.PackConfig(repository, WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
        // Vanilla's own data, and the game tests of `tests_pack`.
        List<net.minecraft.server.packs.PackResources> all = new ArrayList<>(packs.getSecond().listPacks().toList());
        all.add(new net.minecraft.server.packs.PathPackResources(new net.minecraft.server.packs.PackLocationInfo("tests", net.minecraft.network.chat.Component.literal("tests"), net.minecraft.server.packs.repository.PackSource.BUILT_IN, Optional.empty()), Path.of(System.getProperty("tests.pack"))));
        CloseableResourceManager resources = new net.minecraft.server.packs.resources.MultiPackResourceManager(net.minecraft.server.packs.PackType.SERVER_DATA, all);
        LayeredRegistryAccess<RegistryLayer> initial = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> lookups = TagLoader.buildUpdatedLookups(initial.getAccessForLoading(RegistryLayer.WORLD), tags);
        RegistryAccess.Frozen world = RegistryDataLoader.load(resources, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        tags.forEach(Registry.PendingTags::apply);
        // Loot tables, recipes, advancements and predicates.
        layers = ReloadableServerRegistries.reload(initial.replaceFrom(RegistryLayer.WORLD, world), List.of(), resources, Runnable::run).join().layers();
        access = layers.compositeAccess();
        recipes = new net.minecraft.world.item.crafting.RecipeManager(access);
        recipes.finalizeRecipeLoading(FeatureFlags.VANILLA_SET);
        advancements = new ServerAdvancementManager(access);
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(net.minecraft.core.component.DataComponentInitializers.PendingComponents::apply);
        Watch.rig = this;
        commands = Commands.createVanilla(Commands.CommandSelection.DEDICATED, Commands.createValidationContext());
    }
    final Commands commands;
    final net.minecraft.world.item.crafting.RecipeManager recipes;
    final ServerAdvancementManager advancements;
    /** Whether players have real advancements, and items and attributes are told. */
    boolean gear;
    /** Whether game tests run, for which it can rain. */
    boolean tests;

    // --- A fresh world ---

    @SuppressWarnings("unchecked") void reset(long seed) throws Exception {
        Watch.on = false;
        gear = tests = false;
        Watch.known.clear();
        if (Files.isDirectory(files.resolve("datapacks"))) try (var all = Files.walk(files.resolve("datapacks"))) { for (Path p : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        if (Files.isDirectory(files.resolve("debug"))) for (File f : files.resolve("debug").toFile().listFiles()) f.delete();
        if (!Files.exists(files.resolve("none"))) Files.createFile(files.resolve("none"));
        Files.createDirectories(files.resolve("datapacks"));
        WorldRig.reset(this, seed);
        Watch.next = seed;
        numbers = new IdentityHashMap<>();
        all = new ArrayList<>();
        gone = Collections.newSetFromMap(new IdentityHashMap<>());
        seq = 0; nextId = 1; now = 1_000_000; gameTime = 5000;
        Util.setTimeSource(() -> now * 1_000_000L);
        put(java.util.Collections.class, "r", null, new Watch.Shuffled(seed));
        Server s = server = blank(Server.class);
        s.rig = this;
        s.rules = new GameRules(FeatureFlags.VANILLA_SET);
        s.rules.set(GameRules.MOB_DROPS, false, null);
        s.log = new ArrayList<>();
        s.difficulty = Difficulty.NORMAL;
        s.mode = GameType.SURVIVAL;
        s.published = s.saves = true;
        put(MinecraftServer.class, "random", s, new Watch.Drawn(seed));
        put(MinecraftServer.class, "gameRules", s, s.rules);
        put(MinecraftServer.class, "worldGenSettings", s, new net.minecraft.world.level.levelgen.WorldGenSettings(new net.minecraft.world.level.levelgen.WorldOptions(1234567890123L, true, false), null));
        put(MinecraftServer.class, "scoreboard", s, new ServerScoreboard(s));
        put(MinecraftServer.class, "registries", s, layers);
        put(MinecraftServer.class, "debugSubscribers", s, new net.minecraft.util.debug.ServerDebugSubscribers(s));
        put(MinecraftServer.class, "notificationManager", s, new net.minecraft.server.notifications.NotificationManager());
        long[] times = new long[100];
        for (int i = 0; i < 100; i++) times[i] = (i * 37 % 100) * 1_010_101L;
        put(MinecraftServer.class, "tickTimesNanos", s, times);
        put(MinecraftServer.class, "customBossEvents", s, make(net.minecraft.server.bossevents.CustomBossEvents.class));
        put(MinecraftServer.class, "randomSequences", s, new RandomSequences());
        put(MinecraftServer.class, "stopwatches", s, make(Stopwatches.class));
        put(MinecraftServer.class, "scheduledEvents", s, new TimerQueue<MinecraftServer>());
        put(MinecraftServer.class, "tickRateManager", s, new ServerTickRateManager(s));
        put(MinecraftServer.class, "commandStorage", s, new CommandStorage(new SavedDataStorage(files.resolve("none"), net.minecraft.util.datafix.DataFixers.getDataFixer(), access)));
        put(MinecraftServer.class, "worldData", s, Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {WorldData.class}, (p, m, a) -> switch (m.getName()) {
            case "getDifficulty" -> s.difficulty;
            case "setDifficulty" -> { s.difficulty = (Difficulty) a[0]; yield null; }
            case "getGameType" -> s.mode;
            case "setGameType" -> { s.mode = (GameType) a[0]; yield null; }
            case "getLevelName" -> "world";
            case "getDataConfiguration" -> new net.minecraft.world.level.WorldDataConfiguration(new net.minecraft.world.level.DataPackConfig(List.of(), WorldRig.disabled), FeatureFlags.VANILLA_SET);
            case "overworldData" -> levels.get(0).facts;
            default -> none(m.getReturnType());
        }));
        put(MinecraftServer.class, "services", s, new Services(null, null, null, new UserNameToIdResolver() {
            @Override public void add(NameAndId who) {}
            @Override public Optional<NameAndId> get(String name) { return name.startsWith("Nobody") ? Optional.empty() : Optional.of(named(name)); }
            @Override public Optional<NameAndId> get(UUID id) { return Optional.empty(); }
            @Override public void resolveOfflineUsers(boolean on) {}
            @Override public void save() {}
        }, WorldRig.PROFILES));
        Files.createDirectories(files);
        var quiet = new net.minecraft.server.notifications.EmptyNotificationService();
        Players p = players = blank(Players.class);
        put(PlayerList.class, "server", p, s);
        put(PlayerList.class, "registries", p, layers);
        put(PlayerList.class, "players", p, new ArrayList<>());
        put(PlayerList.class, "playersByUUID", p, new HashMap<>());
        put(PlayerList.class, "bans", p, new UserBanList(new File(files.toFile(), "bans.json"), quiet));
        put(PlayerList.class, "ipBans", p, new IpBanList(new File(files.toFile(), "ipbans.json"), quiet));
        put(PlayerList.class, "ops", p, new ServerOpList(new File(files.toFile(), "ops.json"), quiet));
        put(PlayerList.class, "whitelist", p, new UserWhiteList(new File(files.toFile(), "white.json"), quiet));
        put(MinecraftServer.class, "playerList", s, p);
        levels = new ArrayList<>();
        Map<ResourceKey<Level>, ServerLevel> byKey = new LinkedHashMap<>();
        put(MinecraftServer.class, "levels", s, byKey);
        add(byKey, Level.OVERWORLD, BuiltinDimensionTypes.OVERWORLD, seed);
        add(byKey, Level.NETHER, BuiltinDimensionTypes.NETHER, seed + 1);
        add(byKey, Level.END, BuiltinDimensionTypes.END, seed + 2);
        ServerClockManager clocks = make(ServerClockManager.class, PackedClockStates.class, PackedClockStates.EMPTY);
        put(MinecraftServer.class, "clockManager", s, clocks);
        clocks.init(s);
        ServerFunctionLibrary library = new ServerFunctionLibrary(LevelBasedPermissionSet.GAMEMASTER, access, FeatureFlags.VANILLA_SET, commands.parseBox());
        put(ServerFunctionLibrary.class, "functions", library, functions = new LinkedHashMap<>());
        put(ServerFunctionLibrary.class, "tags", library, functionTags = new LinkedHashMap<>());
        put(MinecraftServer.class, "functionManager", s, new ServerFunctionManager(s, library));
        this.library = library;
        rcon = new RconConsoleSource(s);
    }
    ServerFunctionLibrary library;
    Map<Identifier, CommandFunction<CommandSourceStack>> functions;
    Map<Identifier, List<CommandFunction<CommandSourceStack>>> functionTags;

    static Object none(Class<?> t) {
        return t == boolean.class ? (Object) false : t == int.class ? (Object) 0 : t == long.class ? (Object) 0L : t == float.class ? (Object) 0.0f : t == double.class ? (Object) 0.0 : null;
    }
    static <T> T make(Class<T> c, Object... typed) throws Exception {
        var k = typed.length == 0 ? c.getDeclaredConstructor() : c.getDeclaredConstructor((Class<?>) typed[0]);
        k.setAccessible(true);
        return typed.length == 0 ? k.newInstance() : k.newInstance(typed[1]);
    }
    /** Someone's id is their name's hash, so that Blood's side can make it too. */
    static NameAndId named(String name) { return new NameAndId(new UUID(name.hashCode(), name.length()), name); }

    /** Why a function can't be loaded, or null. */
    @SuppressWarnings("unchecked") String function(String id, List<String> lines) {
        try {
            var provider = (net.minecraft.commands.functions.CommandParser.Provider<CommandSourceStack>) Watch.get(ServerFunctionLibrary.class, "parserProvider", library);
            functions.put(Identifier.parse(id), CommandFunction.fromLines(Identifier.parse(id), provider, lines));
            return null;
        } catch (RuntimeException e) { return e.getMessage() == null ? e.toString() : e.getMessage(); }
    }
    void functionTag(String id, List<String> members) {
        List<CommandFunction<CommandSourceStack>> of = new ArrayList<>();
        for (String m : members) of.add(functions.get(Identifier.parse(m)));
        functionTags.put(Identifier.parse(id), of);
    }

    // --- Entities ---

    int index(Entity e) {
        Integer n = numbers.get(e);
        if (n != null) return n;
        numbers.put(e, all.size());
        all.add(e);
        return all.size() - 1;
    }
    boolean seated(Entity e) { return numbers.containsKey(e); }
    int dim(ServerLevel l) { return levels.indexOf(l); }
    int dimOf(WorldBorder b) { for (int i = 0; i < 3; i++) if (levels.get(i).border == b) return i; return -1; }
    int dimOf(net.minecraft.server.waypoints.ServerWaypointManager m) { for (int i = 0; i < 3; i++) if (levels.get(i).getWaypointManager() == m) return i; return -1; }
    int biome(Holder<net.minecraft.world.level.biome.Biome> b) { return access.lookupOrThrow(Registries.BIOME).getId(b.value()); }
    int clock(Holder<?> h) { return access.lookupOrThrow(Registries.WORLD_CLOCK).getId((WorldClock) h.value()); }

    ServerPlayer player(String name, int dim, double x, double y, double z, float yaw, float pitch, GameType mode) throws Exception {
        Person p = new Person(server, levels.get(dim), new GameProfile(new UUID(name.hashCode(), name.length()), name), ClientInformation.createDefault());
        p.connection = blank(Net.class);
        put(ServerGamePacketListenerImpl.class, "player", p.connection, p);
        Wire wire = blank(Wire.class);
        wire.last = 7 + all.size();
        put(net.minecraft.server.network.ServerCommonPacketListenerImpl.class, "connection", p.connection, wire);
        p.setId(nextId++);
        p.snapTo(x, y, z, yaw, pitch);
        p.yHeadRot = yaw;
        if (mode != GameType.SURVIVAL) p.setGameMode(mode);
        players.getPlayers().add(p);
        @SuppressWarnings("unchecked") Map<UUID, ServerPlayer> by = (Map<UUID, ServerPlayer>) Watch.get(PlayerList.class, "playersByUUID", players);
        by.put(p.getUUID(), p);
        levels.get(dim).seat(p);
        return p;
    }
    Entity entity(String type, int dim, double x, double y, double z, String snbt) throws Exception {
        CompoundTag t = TagParser.parseCompoundFully(snbt).copy(); // `{}` is one shared tag
        t.putString("id", type);
        Entity e = EntityType.loadEntityRecursive(t, levels.get(dim), new EntitySpawnRequest(EntitySpawnReason.COMMAND, false), q -> { q.snapTo(x, y, z, q.getYRot(), q.getXRot()); return q; });
        e.getSelfAndPassengers().forEach(levels.get(dim)::seat);
        return e;
    }

    // --- What the state is ---

    void state(BiConsumer<String, String> tell) {
        WorldRig.state(tell);
        for (int i = 0; i < all.size(); i++) {
            Entity e = all.get(i);
            if (gone.contains(e)) continue;
            Sim l = (Sim) e.level();
            if (e.isRemoved() || !l.seats.containsKey(e)) { tell.accept("e\t" + i, "-"); gone.add(e); continue; }
            tell.accept("e\t" + i, describe(e, l));
        }
        for (int i = 0; i < all.size(); i++)
            if (all.get(i) instanceof ServerPlayer p && (!p.getPostEffects().isEmpty() || Watch.known.containsKey("fx\t" + i))) tell.accept("fx\t" + i, String.join(",", p.getPostEffects().stream().map(Object::toString).toList()));
        if (gear) for (int i = 0; i < all.size(); i++) {
            Entity e = all.get(i);
            if (gone.contains(e)) continue;
            tell.accept("i\t" + i, slots(e::getSlot));
            tell.accept("l\t" + i, e.getLootTable().map(k -> k.identifier().toString()).orElse("-"));
            if (e instanceof LivingEntity v) tell.accept("a\t" + i, attributes(v));
            if (e instanceof ServerPlayer p) tell.accept("v\t" + i, String.join("\t", ASKED.stream().map(id -> {
                var a = p.getAdvancements().getOrStartProgress(advancements.get(Identifier.withDefaultNamespace(id)));
                List<String> has = new ArrayList<>();
                a.getCompletedCriteria().forEach(has::add);
                return "minecraft:" + id + "=" + a.isDone() + "=" + String.join(",", has);
            }).toList()));
        }
        for (Sim l : levels) {
            if (!l.forced.isEmpty() || Watch.known.containsKey("forced\t" + dim(l))) tell.accept("forced\t" + dim(l), String.join(";", l.forced.longStream().mapToObj(c -> ChunkPos.getX(c) + "," + ChunkPos.getZ(c)).toList()));
            if (!l.getWaypointManager().transmitters().isEmpty() || Watch.known.containsKey("way\t" + dim(l))) tell.accept("way\t" + dim(l), String.join(";", l.getWaypointManager().transmitters().stream().map(t -> index((Entity) t) + "," + t.waypointIcon().style.identifier() + "," + (t.waypointIcon().color.isPresent() ? t.waypointIcon().color.get() : "-")).toList()));
            for (BlockPos p : l.touched) {
                BlockEntity t = l.tiles.get(p);
                tell.accept("b\t" + dim(l) + "\t" + Watch.pos(p), Block.getId(l.getBlockState(p)) + "\t" + (t == null ? "-" : Watch.ordered(t.saveWithFullMetadata(access))));
            }
            if (gear) for (BlockPos p : l.touched) {
                String key = "c\t" + dim(l) + "\t" + Watch.pos(p);
                if (l.tiles.get(p) instanceof Container c) tell.accept(key, slots(c::getSlot));
                else if (Watch.known.containsKey(key)) tell.accept(key, "-");
            }
            WorldBorder b = l.border;
            tell.accept("border\t" + dim(l), Watch.d(b.getSize()) + "\t" + b.getLerpTime() + "\t" + Watch.d(b.getCenterX()) + "\t" + Watch.d(b.getCenterZ()) + "\t" + Watch.d(b.getDamagePerBlock()) + "\t"
                + Watch.d(b.getSafeZone()) + "\t" + b.getWarningBlocks() + "\t" + b.getWarningTime());
        }
        access.lookupOrThrow(Registries.WORLD_CLOCK).listElements().forEach(c -> {
            var i = server.clockManager().getInstance(c);
            tell.accept("clock\t" + clock(c), i.totalTicks() + "\t" + i.isPaused() + "\t" + Watch.f(i.rate()));
        });
        StringBuilder bans = new StringBuilder(), ips = new StringBuilder();
        for (var b : players.getBans().getEntries()) bans.append(ban(b.getUser().name(), b));
        for (var b : players.getIpBans().getEntries()) ips.append(ban(b.getUser(), b));
        tell.accept("bans", bans.toString());
        tell.accept("ipbans", ips.toString());
        tell.accept("white", Watch.esc(String.join("\u001f", players.getWhiteListNames())));
        tell.accept("ops", Watch.esc(String.join("\u001f", players.getOpNames())));
        var t = server.tickRateManager();
        tell.accept("tick", Watch.f(t.tickrate()) + "\t" + t.isFrozen() + "\t" + t.isSprinting() + "\t" + t.isSteppingForward());
        tell.accept("server", server.difficulty.getId() + "\t" + server.mode.getId() + "\t" + server.white);
    }
    private static String ban(String name, BanListEntry<?> b) {
        return Watch.esc(name) + "\u001f" + Watch.esc(b.getSource()) + "\u001f" + (b.getReason() == null ? "-" : "=" + Watch.esc(b.getReason())) + "\u001e";
    }

    /** The advancements that the scenes' selectors ask for. */
    static final List<String> ASKED = List.of("story/root", "story/mine_stone", "adventure/adventuring_time");
    static final int[] SLOTS = java.util.stream.IntStream.of(0, 54, 98, 107, 200, 227, 300, 308, 499, 515).boxed().toList().stream().mapToInt(x -> x).toArray();
    /** The slots there are, and what those that aren't empty hold. */
    static String slots(IntFunction<SlotAccess> of) {
        StringBuilder there = new StringBuilder(), held = new StringBuilder();
        for (int k = 0; k < SLOTS.length; k += 2) for (int n = SLOTS[k]; n < SLOTS[k + 1]; n++) {
            SlotAccess a = of.apply(n);
            if (a == null) continue;
            there.append(there.isEmpty() ? "" : ",").append(n);
            if (!a.get().isEmpty()) held.append(n).append('\u001f').append(Watch.stack(a.get())).append('\u001e');
        }
        return there + "\t" + held;
    }
    /** Number, base, value and modifiers of each attribute. */
    private static String attributes(LivingEntity v) {
        StringBuilder s = new StringBuilder();
        for (var a : BuiltInRegistries.ATTRIBUTE.listElements().toList()) {
            var m = v.getAttributes();
            if (!m.hasAttribute(a)) continue;
            s.append(BuiltInRegistries.ATTRIBUTE.getId(a.value())).append(',').append(Watch.d(m.getBaseValue(a))).append(',').append(Watch.d(m.getValue(a)));
            @SuppressWarnings("unchecked") var own = ((Map<Holder<?>, net.minecraft.world.entity.ai.attributes.AttributeInstance>) Watch.get(net.minecraft.world.entity.ai.attributes.AttributeMap.class, "attributes", m)).get(a);
            if (own != null) for (var x : own.getModifiers()) s.append(',').append(x.id()).append('=').append(Watch.d(x.amount()));
            s.append(';');
        }
        return s.toString();
    }

    String describe(Entity e, Sim l) {
        StringBuilder s = new StringBuilder();
        AABB b = e.getBoundingBox();
        s.append(BuiltInRegistries.ENTITY_TYPE.getId(e.getType())).append('\t').append(dim(l)).append('\t').append(Watch.vec(e.position())).append('\t').append(Watch.f(e.getYRot())).append('\t').append(Watch.f(e.getXRot()));
        s.append('\t').append(Watch.f(e.getEyeHeight())).append('\t').append(Watch.d(b.minX)).append('\t').append(Watch.d(b.minY)).append('\t').append(Watch.d(b.minZ)).append('\t').append(Watch.d(b.maxX)).append('\t').append(Watch.d(b.maxY)).append('\t').append(Watch.d(b.maxZ));
        s.append('\t').append(Long.toHexString(e.getUUID().getMostSignificantBits())).append('\t').append(Long.toHexString(e.getUUID().getLeastSignificantBits()));
        s.append('\t').append(e.isAlive() ? 1 : 0).append(e instanceof Player ? 1 : 0).append(e instanceof LivingEntity ? 1 : 0).append(e instanceof ServerPlayer p && players.isOp(p.nameAndId()) ? 1 : 0);
        s.append('\t').append(e.getId()).append('\t').append(l.seats.get(e).seq).append('\t').append(l.seats.get(e).order);
        if (e instanceof ServerPlayer p) s.append('\t').append(p.gameMode.getGameModeForPlayer().getId()).append('\t').append(p.experienceLevel).append('\t').append(net.minecraft.util.Mth.floor(p.experienceProgress * p.getXpNeededForNextLevel())).append('\t').append(p.getXpNeededForNextLevel());
        else s.append("\t0\t0\t0\t0");
        s.append('\t').append(near(e, e instanceof OwnableEntity o ? o.getOwner() : null)).append(',').append(near(e, e instanceof Leashable o ? o.getLeashHolder() : null)).append(',').append(near(e, e instanceof Targeting o ? o.getTarget() : null)).append(',')
            .append(near(e, e instanceof Attackable o ? o.getLastAttacker() : null)).append(',').append(near(e, e.getVehicle())).append(',').append(near(e, e.getControllingPassenger())).append(',').append(near(e, e instanceof TraceableEntity o ? o.getOwner() : null));
        for (Entity r : e.getPassengers()) s.append(',').append(near(e, r));
        s.append('\t').append(Watch.text(e.getName())).append('\t').append(Watch.esc(e.getPlainTextName())).append('\t').append(Watch.esc(String.join("\u001f", e.entityTags())));
        CompoundTag data = net.minecraft.advancements.predicates.NbtPredicate.getEntityTagToCompare(e);
        // A thousand recipes, which nothing in these scenes looks at.
        if (gear) data.remove("recipeBook");
        s.append('\t').append(Watch.ordered(data));
        return s.toString();
    }
    private String near(Entity e, Entity o) { return o == null || o.isRemoved() ? "-" : Integer.toString(index(o)); }

    // --- The levels ---

    private void add(Map<ResourceKey<Level>, ServerLevel> to, ResourceKey<Level> key, ResourceKey<DimensionType> type, long seed) {
        Sim l = blank(Sim.class);
        l.rig = this;
        l.blocks = new HashMap<>();
        l.tiles = new HashMap<>();
        l.touched = new LinkedHashSet<>();
        l.seats = new LinkedHashMap<>();
        l.here = new ArrayList<>();
        l.border = new WorldBorder();
        l.number = levels.size();
        l.env = net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build();
        l.respawn = LevelData.RespawnData.of(Level.OVERWORLD, new BlockPos(0, 0, 0), 0.0f, 0.0f);
        l.chunks = blank(Chunks.class);
        l.chunks.level = l;
        l.debug = new net.minecraft.util.debug.LevelDebugSynchronizers(l);
        Holder.Reference<DimensionType> kind = access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(type);
        put(ServerLevel.class, "server", l, server);
        put(Level.class, "damageSources", l, new DamageSources(access));
        put(Level.class, "dimension", l, key);
        put(Level.class, "registryAccess", l, access);
        put(Level.class, "thread", l, Thread.currentThread());
        put(Level.class, "dimensionTypeRegistration", l, kind);
        put(Level.class, "random", l, new Watch.Drawn(seed));
        put(Level.class, "soundSeedGenerator", l, new net.minecraft.world.level.levelgen.LegacyRandomSource(0));
        put(ServerLevel.class, "navigatingMobs", l, new HashSet<>());
        put(ServerLevel.class, "dragonParts", l, new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>());
        put(ServerLevel.class, "waypointManager", l, new net.minecraft.server.waypoints.ServerWaypointManager());
        put(net.minecraft.server.waypoints.ServerWaypointManager.class, "waypoints", l.getWaypointManager(), new LinkedHashSet<>());
        put(ServerChunkCache.class, "chunkMap", l.chunks, blank(Map3.class));
        ((Map3) l.chunks.chunkMap).sim = l;
        l.ticks = blank(Ticks.class);
        l.ticks.sim = l;
        l.sections = new HashMap<>();
        l.newBiomes = new ArrayList<>();
        l.forced = new it.unimi.dsi.fastutil.longs.LongAVLTreeSet();
        put(ServerLevel.class, "players", l, l.here);
        put(ServerLevel.class, "pathTypesByPosCache", l, new net.minecraft.world.level.pathfinder.PathTypeCache());
        put(ServerLevel.class, "raids", l, new net.minecraft.world.entity.raid.Raids());
        l.facts = (ServerLevelData) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {ServerLevelData.class}, (p, m, a) -> switch (m.getName()) {
            case "getGameTime" -> gameTime;
            case "getDifficulty" -> server.difficulty;
            case "getRespawnData" -> l.respawn;
            case "getGameType" -> server.mode;
            default -> none(m.getReturnType());
        });
        put(Level.class, "levelData", l, l.facts);
        put(ServerLevel.class, "serverLevelData", l, l.facts);
        levels.add(l);
        to.put(key, l);
    }

    static final class Seat { long section; int seq, order; }

    public static final class Sim extends ServerLevel {
        private Sim() { super(null, null, null, null, null, null, null, false); }
        CommandRig rig;
        int number;
        Map<BlockPos, BlockState> blocks;
        Map<BlockPos, BlockEntity> tiles;
        LinkedHashSet<BlockPos> touched;
        LinkedHashMap<Entity, Seat> seats;
        List<ServerPlayer> here;
        WorldBorder border;
        ServerLevelData facts;
        LevelData.RespawnData respawn;
        Chunks chunks;
        net.minecraft.util.debug.LevelDebugSynchronizers debug;
        net.minecraft.world.attribute.EnvironmentAttributeSystem env;
        Ticks ticks;
        /** Of the chunks whose biomes were changed. */
        Map<Long, net.minecraft.world.level.chunk.LevelChunkSection[]> sections;
        List<int[]> newBiomes;
        it.unimi.dsi.fastutil.longs.LongAVLTreeSet forced;

        @Override public net.minecraft.world.ticks.LevelTicks<Block> getBlockTicks() { return ticks; }
        @Override public net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid> getFluidTicks() { return blank(FluidTicks.class); }
        @Override public it.unimi.dsi.fastutil.longs.LongSet getForceLoadedChunks() { return new it.unimi.dsi.fastutil.longs.LongAVLTreeSet(forced); }
        @Override public boolean setChunkForced(int x, int z, boolean on) {
            Watch.due();
            boolean new_ = on ? forced.add(ChunkPos.pack(x, z)) : forced.remove(ChunkPos.pack(x, z));
            if (Watch.open()) Watch.done("force\t" + number + "\t" + x + "\t" + z + "\t" + on, new_);
            return new_;
        }
        private void place(Entity e, Seat s) {
            long at = SectionPos.asLong(e.blockPosition());
            if (at != s.section || s.seq == 0) { s.section = at; s.seq = ++rig.seq; }
        }
        void seat(Entity e) {
            Seat s = new Seat();
            s.order = ++rig.seq;
            rig.index(e);
            e.setLevelCallback(new EntityInLevelCallback() {
                @Override public void onMove() { place(e, s); }
                @Override public void onRemove(Entity.RemovalReason why) { seats.remove(e); here.remove(e); e.setLevelCallback(NULL); if (why.shouldDestroy()) Watch.end(e); }
            });
            seats.put(e, s);
            place(e, s);
            if (e instanceof ServerPlayer p) here.add(p);
        }
        @Override public boolean addFreshEntity(Entity e) {
            boolean drop = rig.gear && Watch.open() && e instanceof net.minecraft.world.entity.item.ItemEntity;
            if (drop) Watch.due();
            seat(e);
            if (drop) Watch.done("drop\t" + number + "\t" + Watch.vec(e.position()) + "\t" + Watch.result(((net.minecraft.world.entity.item.ItemEntity) e).getItem()), null);
            return true;
        }
        @Override public boolean addWithUUID(Entity e) { return addFreshEntity(e); }
        @Override public void addDuringTeleport(Entity e) { seat(e); }
        @Override public boolean tryAddFreshEntityWithPassengers(Entity e) {
            if (Watch.on && Watch.summoning != null) Watch.changes('~');
            boolean taken = e.getSelfAndPassengers().anyMatch(q -> { for (Entity o : seats.keySet()) if (o.getUUID().equals(q.getUUID())) return true; return false; });
            // `addEntity` leaves out who is gone already, as an item of nothing is once it was read.
            if (!taken) e.getSelfAndPassengers().forEach(q -> { if (!q.isRemoved()) seat(q); });
            if (Watch.on && Watch.summoning != null) {
                String s = "summon\t" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + "\t" + number + "\t" + Watch.vec(e.position()) + "\t" + Watch.summoning + "\t" + Watch.fresh;
                Watch.summoning = null;
                Watch.depth = 0;
                Watch.done(s, taken ? -1 : rig.index(e));
            }
            return !taken;
        }
        private List<Entity> near(AABB b) {
            int x0 = SectionPos.posToSectionCoord(b.minX - 2.0), y0 = SectionPos.posToSectionCoord(b.minY - 4.0), z0 = SectionPos.posToSectionCoord(b.minZ - 2.0);
            int x1 = SectionPos.posToSectionCoord(b.maxX + 2.0), y1 = SectionPos.posToSectionCoord(b.maxY), z1 = SectionPos.posToSectionCoord(b.maxZ + 2.0);
            List<Map.Entry<Entity, Seat>> out = new ArrayList<>();
            for (var s : seats.entrySet()) {
                long at = s.getValue().section;
                int x = SectionPos.x(at), y = SectionPos.y(at), z = SectionPos.z(at);
                if (x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1 && s.getKey().getBoundingBox().intersects(b)) out.add(s);
            }
            out.sort(Comparator.<Map.Entry<Entity, Seat>>comparingInt(s -> SectionPos.x(s.getValue().section)).thenComparingLong(s -> s.getValue().section).thenComparingInt(s -> s.getValue().seq));
            List<Entity> found = new ArrayList<>();
            for (var s : out) found.add(s.getKey());
            return found;
        }
        @Override public List<Entity> getEntities(Entity except, AABB b, Predicate<? super Entity> want) {
            List<Entity> out = new ArrayList<>();
            for (Entity e : near(b)) if (e != except && want.test(e)) out.add(e);
            return out;
        }
        @Override public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB b, Predicate<? super T> want) {
            List<T> out = new ArrayList<>();
            getEntities(type, b, want, out, Integer.MAX_VALUE);
            return out;
        }
        @Override public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> type, AABB b, Predicate<? super T> want, List<? super T> out, int max) {
            for (Entity e : near(b)) { T t = type.tryCast(e); if (t != null && want.test(t)) { out.add(t); if (out.size() >= max) return; } }
        }
        @Override public <T extends Entity> List<? extends T> getEntities(EntityTypeTest<Entity, T> type, Predicate<? super T> want) {
            List<T> out = new ArrayList<>();
            getEntities(type, want, out, Integer.MAX_VALUE);
            return out;
        }
        @Override public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> type, Predicate<? super T> want, List<? super T> out, int max) {
            for (Entity e : List.copyOf(seats.keySet())) { T t = type.tryCast(e); if (t != null && want.test(t)) { out.add(t); if (out.size() >= max) return; } }
        }
        @Override public List<ServerPlayer> players() { return here; }
        @Override public Entity getEntity(int id) { for (Entity e : seats.keySet()) if (e.getId() == id) return e; return null; }
        @Override public Entity getEntity(UUID id) { for (Entity e : seats.keySet()) if (e.getUUID().equals(id)) return e; return null; }
        @Override public int getNextEntityId() { return rig.nextId++; }
        @Override public Collection<net.minecraft.world.entity.boss.enderdragon.EnderDragonPart> dragonParts() { return List.of(); }

        // Blocks
        static boolean around(int cx, int cz) { return cx >= -8 && cx < 8 && cz >= -8 && cz < 8; }
        @Override public BlockState getBlockState(BlockPos p) { return isOutsideBuildHeight(p) ? Blocks.VOID_AIR.defaultBlockState() : blocks.getOrDefault(p, Blocks.AIR.defaultBlockState()); }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return tiles.get(p); }
        void write(BlockPos at, BlockState s) {
            BlockPos p = at.immutable();
            BlockState old = getBlockState(p);
            blocks.put(p, s);
            touched.add(p);
            if (old.getBlock() != s.getBlock()) tiles.remove(p);
            if (s.getBlock() instanceof EntityBlock b && !tiles.containsKey(p)) {
                BlockEntity t = b.newBlockEntity(p, s);
                if (t != null) { t.setLevel(this); tiles.put(p, t); }
            } else if (tiles.get(p) != null) tiles.get(p).setBlockState(s);
        }
        @Override public boolean setBlock(BlockPos p, BlockState s, int flags, int limit) {
            Watch.due();
            boolean can = !isOutsideBuildHeight(p) && getBlockState(p) != s;
            if (can) write(p, s);
            if (Watch.open()) Watch.done("set\t" + number + "\t" + Watch.pos(p) + "\t" + Block.getId(s) + "\t" + flags, can);
            return can;
        }
        @Override public boolean destroyBlock(BlockPos p, boolean drop, Entity by, int limit) {
            Watch.due();
            boolean can = !getBlockState(p).isAir();
            if (can) write(p, getFluidState(p).createLegacyBlock());
            if (Watch.open()) Watch.done("destroy\t" + number + "\t" + Watch.pos(p) + "\t" + drop, can);
            return can;
        }
        @Override public void updateNeighboursOnBlockSet(BlockPos p, BlockState old) { if (Watch.open()) Watch.act("near\t" + number + "\t" + Watch.pos(p) + "\t" + Block.getId(old), null); }
        @Override public void sendBlockUpdated(BlockPos p, BlockState a, BlockState b, int flags) {}
        @Override public void updateNeighborsAt(BlockPos p, Block b) {}
        @Override public Holder<net.minecraft.world.level.biome.Biome> getBiome(BlockPos p) { return getBiome(p.getX(), p.getY(), p.getZ()); }
        @Override public Holder<net.minecraft.world.level.biome.Biome> getBiome(int x, int y, int z) { return sections.containsKey(ChunkPos.pack(x >> 4, z >> 4)) ? chunks.getChunkNow(x >> 4, z >> 4).getBiome(x, y, z) : biomeAt(x); }
        /** Plains, and desert from x = 64 on. */
        private Holder<net.minecraft.world.level.biome.Biome> biomeAt(int x) { return rig.access.lookupOrThrow(Registries.BIOME).getOrThrow(x >= 64 ? net.minecraft.world.level.biome.Biomes.DESERT : net.minecraft.world.level.biome.Biomes.PLAINS); }
        @Override public int getHeight(Heightmap.Types type, int x, int z) {
            if (!around(x >> 4, z >> 4)) return getMinY();
            for (int y = getMinY() + getHeight() - 1; y >= getMinY(); y--) { BlockState s = blocks.get(new BlockPos(x, y, z)); if (s != null && type.isOpaque().test(s)) return y + 1; }
            return getMinY();
        }
        @Override public ServerChunkCache getChunkSource() { return chunks; }
        @Override public boolean areEntitiesLoaded(long chunk) { return true; }
        @Override public boolean isPositionEntityTicking(BlockPos p) { return true; }

        // The rest
        @Override public com.mojang.datafixers.util.Pair<BlockPos, Holder<net.minecraft.world.level.biome.Biome>> findClosestBiome3d(Predicate<Holder<net.minecraft.world.level.biome.Biome>> of, BlockPos from, int far, int across, int up) {
            var r = (net.minecraft.commands.arguments.ResourceOrTagArgument.Result<?>) of;
            return (com.mojang.datafixers.util.Pair) WorldRig.nearest("biome", this, from, r.asPrintable(), WorldRig.all(r));
        }
        @Override public net.minecraft.world.entity.ai.village.poi.PoiManager getPoiManager() { WorldRig.asked = this; return blank(net.minecraft.world.entity.ai.village.poi.PoiManager.class); }
        @Override public MinecraftServer getServer() { return rig.server; }
        @Override public GameRules getGameRules() { return rig.server.rules; }
        @Override public long getGameTime() { return rig.gameTime; }
        @Override public long getSeed() { return 1234567890123L; }
        @Override public DifficultyInstance getCurrentDifficultyAt(BlockPos p) { return new DifficultyInstance(rig.server.difficulty, 0, 0, 0.0f); }
        @Override public FeatureFlagSet enabledFeatures() { return FeatureFlags.VANILLA_SET; }
        @Override public WorldBorder getWorldBorder() { return border; }
        @Override public ServerScoreboard getScoreboard() { return rig.server.getScoreboard(); }
        @Override public LevelData.RespawnData getRespawnData() { return respawn; }
        @Override public void setRespawnData(LevelData.RespawnData r) {
            if (Watch.open()) Watch.act("worldspawn\t" + number + "\t" + Watch.pos(r.pos()) + "\t" + Watch.f(r.yaw()) + "\t" + Watch.f(r.pitch()), null);
        }
        @Override public net.minecraft.world.attribute.EnvironmentAttributeSystem environmentAttributes() { return env; }
        @Override public ServerClockManager clockManager() { return rig.server.clockManager(); }
        @Override public net.minecraft.util.debug.LevelDebugSynchronizers debugSynchronizers() { return debug; }
        @Override public TickRateManager tickRateManager() { return rig.server.tickRateManager(); }
        @Override public net.minecraft.world.item.crafting.RecipeManager recipeAccess() { return rig.recipes; }
        @Override public int getBrightness(LightLayer l, BlockPos p) { return 15; }
        @Override public int getSkyDarken() { return 0; }
        @Override public boolean isRaining() { return rig.tests && rig.server.rains; }
        @Override public boolean isThundering() { return rig.tests && rig.server.thunders; }
        @Override public void resetWeatherCycle() {}
        @Override public boolean areEntitiesActuallyLoadedAndTicking(ChunkPos p) { return around(p.x(), p.z()); }
        @Override public void clearBlockEvents(net.minecraft.world.level.levelgen.structure.BoundingBox b) {}
        @Override public net.minecraft.world.attribute.EnvironmentAttributeSystem setEnvironmentAttributes(net.minecraft.world.attribute.EnvironmentAttributeSystem e) { var old = env; env = e; return old; }
        @Override public boolean isRainingAt(BlockPos p) { return false; }
        @Override public void playSeededSound(Entity x, double a, double b, double c, Holder<net.minecraft.sounds.SoundEvent> s, net.minecraft.sounds.SoundSource o, float v, float p, long seed) {}
        @Override public void playSound(Entity x, double a, double b, double c, net.minecraft.sounds.SoundEvent s, net.minecraft.sounds.SoundSource o, float v, float p) {}
        @Override public void playSound(Entity x, double a, double b, double c, Holder<net.minecraft.sounds.SoundEvent> s, net.minecraft.sounds.SoundSource o, float v, float p) {}
        @Override public void gameEvent(Holder<net.minecraft.world.level.gameevent.GameEvent> e, Vec3 p, net.minecraft.world.level.gameevent.GameEvent.Context c) {}
        @Override public void broadcastEntityEvent(Entity e, byte id) {}
        @Override public void broadcastDamageEvent(Entity e, net.minecraft.world.damagesource.DamageSource s) {}
        @Override public void levelEvent(Entity by, int id, BlockPos p, int data) {}
        @Override public <T extends net.minecraft.core.particles.ParticleOptions> int sendParticles(T p, double x, double y, double z, int n, double a, double b, double c, double s) { return 0; }
        @Override public void updateSleepingPlayerList() {}
        @Override public int sectionsToVillage(SectionPos p) { return 100; }
        @Override public int getSeaLevel() { return 63; }
        @Override public String toString() { return "level " + number; }
    }

    public static final class Chunks extends ServerChunkCache {
        private Chunks() { super(null, null, null, null, null, null, 0, 0, false, null); }
        Sim level;
        @Override public boolean hasChunk(int x, int z) { return Sim.around(x, z); }
        /** The inner chunks tick. */
        @Override public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x, int z) {
            if (!Sim.around(x, z)) return null;
            Chunk c = blank(Chunk.class);
            c.sim = level;
            c.ticks = x >= -4 && x < 4 && z >= -4 && z < 4;
            c.x = x;
            c.z = z;
            put(net.minecraft.world.level.chunk.ChunkAccess.class, "chunkPos", c, new ChunkPos(x, z));
            put(net.minecraft.world.level.chunk.ChunkAccess.class, "levelHeightAccessor", c, level);
            put(net.minecraft.world.level.chunk.ChunkAccess.class, "sections", c, level.sections.get(ChunkPos.pack(x, z)));
            return c;
        }
        @Override public net.minecraft.world.level.chunk.ChunkAccess getChunk(int x, int z, net.minecraft.world.level.chunk.status.ChunkStatus s, boolean load) { return getChunkNow(x, z); }
        @Override public Level getLevel() { return level; }
        @Override public net.minecraft.world.level.chunk.ChunkGenerator getGenerator() { return blank(net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator.class); }
        @Override public net.minecraft.world.level.levelgen.RandomState randomState() { return blank(net.minecraft.world.level.levelgen.RandomState.class); }
        @Override public void sendToTrackingPlayersAndSelf(Entity e, Packet<? super ClientGamePacketListener> p) {}
        @Override public void sendToTrackingPlayers(Entity e, Packet<? super ClientGamePacketListener> p) {}
        @Override public void sendToTrackingPlayersFiltered(Entity e, Packet<? super ClientGamePacketListener> p, java.util.function.Predicate<ServerPlayer> who) {}
        @Override public void blockChanged(BlockPos p) {}
        @Override public void move(ServerPlayer p) {}
    }
    public static final class Chunk extends net.minecraft.world.level.chunk.LevelChunk {
        private Chunk() { super(null, null); }
        boolean ticks;
        int x, z;
        Sim sim;
        /** The real ones, with sections made for it. */
        @Override public void fillBiomes(net.minecraft.world.level.biome.BiomeResolver r) {
            long key = ChunkPos.pack(x, z);
            if (!sim.sections.containsKey(key)) {
                var made = net.minecraft.world.level.chunk.PalettedContainerFactory.create(sim.rig.access);
                var all = new net.minecraft.world.level.chunk.LevelChunkSection[sim.getSectionsCount()];
                for (int i = 0; i < all.length; i++) {
                    all[i] = new net.minecraft.world.level.chunk.LevelChunkSection(made);
                    all[i].fillBiome((a, b, c) -> sim.biomeAt(x * 16), 0, 0, 0);
                }
                sim.sections.put(key, all);
                put(net.minecraft.world.level.chunk.ChunkAccess.class, "sections", this, all);
            }
            List<int[]> old = new ArrayList<>();
            super.fillBiomes((a, b, c) -> {
                var is = r.getBiome(a, b, c);
                int n = sim.rig.biome(is);
                if (n != sim.rig.biome(getBiome(a, b, c))) old.add(new int[] {a, b, c, n});
                return is;
            });
            sim.newBiomes.addAll(old);
        }
        @Override public BlockState getBlockState(BlockPos p) { return sim.getBlockState(p); }
        @Override public FluidState getFluidState(BlockPos p) { return sim.getFluidState(p); }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return sim.getBlockEntity(p); }
        @Override public void markUnsaved() {}
        @Override public FullChunkStatus getFullStatus() { return ticks ? FullChunkStatus.ENTITY_TICKING : FullChunkStatus.FULL; }
    }

    public static final class Map3 extends ChunkMap {
        private Map3() { super(null, null, null, null, null, null, null, null, null, null, 0, false); }
        Sim sim;
        /** Tells the chunks, how many blocks changed, and a hash of which and to what. */
        @Override public void resendBiomesForChunks(List<net.minecraft.world.level.chunk.ChunkAccess> all) {
            StringBuilder s = new StringBuilder("biomes\t" + sim.number + "\t");
            for (var c : all) s.append(c.getPos().x()).append(',').append(c.getPos().z()).append(';');
            long h = 0;
            for (int[] b : sim.newBiomes) for (int v : b) h = h * 1000003 + v;
            if (Watch.open()) Watch.act(s + "\t" + sim.newBiomes.size() + "\t" + h, null);
            sim.newBiomes.clear();
        }
    }
    public static final class FluidTicks extends net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid> {
        private FluidTicks() { super(null); }
        @Override public void schedule(net.minecraft.world.ticks.ScheduledTick<net.minecraft.world.level.material.Fluid> t) {}
    }
    public static final class Ticks extends net.minecraft.world.ticks.LevelTicks<Block> {
        private Ticks() { super(null); }
        @Override public void schedule(net.minecraft.world.ticks.ScheduledTick<Block> t) {}
        @Override public boolean willTickThisTick(BlockPos p, Block b) { return false; }
        @Override public void clearArea(net.minecraft.world.level.levelgen.structure.BoundingBox b) { if (Watch.open()) Watch.act("ticks.clear\t" + sim.number + "\t" + Watch.box(b), null); }
        Sim sim;
        @Override public void copyAreaFrom(net.minecraft.world.ticks.LevelTicks<Block> from, net.minecraft.world.level.levelgen.structure.BoundingBox a, Vec3i by) {
            if (Watch.open()) Watch.act("ticks\t" + ((Ticks) from).sim.number + "\t" + a.minX() + "\t" + a.minY() + "\t" + a.minZ() + "\t" + a.maxX() + "\t" + a.maxY() + "\t" + a.maxZ() + "\t" + sim.number + "\t" + by.getX() + "\t" + by.getY() + "\t" + by.getZ(), null);
        }
    }

    // --- The server ---

    public static final class Server extends DedicatedServer {
        private Server() { super(null, null, null, null, null, null, null, null, null, null); }
        CommandRig rig;
        GameRules rules;
        Difficulty difficulty;
        GameType mode, forced;
        boolean white, published, tellOps, rconOps, saves;
        List<String> log;
        private static void act(String s, Object r) { if (Watch.open()) Watch.done(s, r); }
        @Override public DedicatedPlayerList getPlayerList() { return rig.players; }
        @Override public Commands getCommands() { return rig.commands; }
        @Override public RegistryAccess.Frozen registryAccess() { return (RegistryAccess.Frozen) rig.access; }
        @Override public ReloadableServerRegistries.Holder reloadableRegistries() { return new ReloadableServerRegistries.Holder(rig.access); }
        @Override public net.minecraft.world.item.crafting.RecipeManager getRecipeManager() { return rig.recipes; }
        @Override public ServerAdvancementManager getAdvancements() { return rig.advancements; }
        @Override public GameRules getGameRules() { return rules; }
        @Override public GameType getDefaultGameType() { return mode; }
        @Override public GameType getForcedGameType() { return forced; }
        @Override public void setDefaultGameType(GameType m) { Watch.due(); mode = m; act("defaultmode\t" + m.getId(), null); }
        @Override public void setDifficulty(Difficulty d, boolean force) { Watch.due(); difficulty = d; act("difficulty\t" + d.getId() + "\t" + force, null); }
        @Override public LevelBasedPermissionSet operatorUserPermissions() { return LevelBasedPermissionSet.OWNER; }
        @Override public PermissionSet getFunctionCompilationPermissions() { return LevelBasedPermissionSet.GAMEMASTER; }
        @Override public boolean shouldInformAdmins() { return tellOps; }
        @Override public boolean shouldRconBroadcast() { return rconOps; }
        @Override public boolean isPublished() { return published; }
        @Override public boolean isSingleplayerOwner(NameAndId who) { return false; }
        @Override public void sendSystemMessage(Component m) { if (Watch.sprints()) { Watch.held.add("tell\tserver\t" + Watch.text(m) + "\t= -"); return; } Watch.failedSpread(); Watch.summoning = null; if (m.toString().contains("command.failed")) Watch.depth = 0; Watch.due(); act("tell\tserver\t" + Watch.text(m), null); }
        @Override public void execute(Runnable r) { r.run(); }
        @Override public void executeIfPossible(Runnable r) { r.run(); }
        @Override public boolean isSameThread() { return true; }
        boolean rains, thunders;
        @Override public void setWeatherParameters(int clear, int rain, boolean raining, boolean thunder) { Watch.due(); rains = raining; thunders = thunder; act("weather\t" + clear + "\t" + rain + "\t" + raining + "\t" + thunder, null); }
        @Override public boolean saveEverything(boolean silent, boolean flush, boolean force) { Watch.due(); act("saveall\t" + flush, saves); return saves; }
        @Override public boolean setAutoSave(boolean on) { Watch.due(); boolean r = super.setAutoSave(on); act("autosave\t" + on, r); return r; }
        @Override public void setPlayerIdleTimeout(int n) { Watch.due(); act("idletimeout\t" + n, null); }
        @Override public void halt(boolean wait) { Watch.due(); act("halt\t" + wait, null); }
        @Override public boolean isUsingWhitelist() { return white; }
        @Override public void setUsingWhitelist(boolean on) { Watch.due(); white = on; act("usewhitelist\t" + on, null); }
        @Override public void kickUnlistedPlayers() { Watch.due(); act("kickunlisted", null); }
        @Override public <T> void onGameRuleChanged(GameRule<T> r, T v) { Watch.due(); act("rule\t" + r.getIdentifier() + "\t" + v, null); }
        @Override public long getAverageTickTimeNanos() { return 12_345_678L; }
        @Override public void onTickRateChanged() {}
        @Override public void logChatMessage(Component m, net.minecraft.network.chat.ChatType.Bound b, String tag) {}
        @Override public net.minecraft.network.chat.ChatDecorator getChatDecorator() { return net.minecraft.network.chat.ChatDecorator.PLAIN; }
        @Override public int getMaxPlayers() { return 20; }
        @Override public ServerLevel findRespawnDimension() { return overworld(); }
        @Override public LevelData.RespawnData getRespawnData() { return overworld().getRespawnData(); }
        @Override public net.minecraft.server.network.TextFilter createTextFilterForPlayer(ServerPlayer p) { return net.minecraft.server.network.TextFilter.DUMMY; }
        @Override public ServerPlayerGameMode createGameModeForPlayer(ServerPlayer p) { return new ServerPlayerGameMode(p); }
        @Override public net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager getStructureTemplateManager() { return blank(net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager.class); }
        @Override public net.minecraft.server.packs.repository.PackRepository getPackRepository() { return WorldRig.repository; }
        @Override public java.util.concurrent.CompletableFuture<Void> reloadResources(Collection<String> packs) {
            boolean ok = WorldRig.draw.nextInt(4) > 0;
            Watch.act("reload\t" + String.join(",", packs), ok);
            if (!ok) return java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("no"));
            WorldRig.repository.setSelected(packs);
            return java.util.concurrent.CompletableFuture.completedFuture(null);
        }
        /** Every fifth time there can be no folder. */
        @Override public Path getFile(String name) { return rig.files.resolve(WorldRig.traces % 5 == 0 ? "none/no" : name); }
        @Override public Path getWorldPath(net.minecraft.world.level.storage.LevelResource r) { return rig.files.resolve(r.id()); }
        @Override public boolean isTimeProfilerRunning() { return WorldRig.profiling; }
        @Override public void startTimeProfiler() { WorldRig.profiling = true; act("profiler.start", null); }
        @Override public net.minecraft.util.profiling.ProfileResults stopTimeProfiler() { WorldRig.profiling = false; return WorldRig.results("profiler.stop"); }
        @Override public boolean isRecordingMetrics() { return WorldRig.metrics; }
        @Override public void startRecordingMetrics(java.util.function.Consumer<net.minecraft.util.profiling.ProfileResults> stopped, java.util.function.Consumer<Path> done) { WorldRig.metrics = true; WorldRig.told = stopped; act("metrics.start", null); }
        @Override public void finishRecordingMetrics() { WorldRig.metrics = false; WorldRig.told.accept(WorldRig.results("metrics.stop")); }
        @Override public String toString() { return "server"; }
    }
    public static final class Players extends DedicatedPlayerList {
        private Players() { super(null, null, null); }
        @Override public net.minecraft.stats.ServerStatsCounter getPlayerStats(Player p) { return blank(Stats.class); }
        @Override public PlayerAdvancements getPlayerAdvancements(ServerPlayer p) {
            if (Watch.rig.gear) return new PlayerAdvancements(net.minecraft.util.datafix.DataFixers.getDataFixer(), this, Watch.rig.advancements, Watch.rig.files.resolve("none.json"), p);
            PlayerAdvancements a = blank(PlayerAdvancements.class);
            for (String set : new String[] {"rootsToUpdate", "progressChanged", "visible"}) put(PlayerAdvancements.class, set, a, new HashSet<>());
            put(PlayerAdvancements.class, "activeTriggers", a, new IdentityHashMap<>());
            return a;
        }
        @Override public int getMaxPlayers() { return 20; }
        @Override public void broadcast(Player except, double x, double y, double z, double range, ResourceKey<Level> dimension, Packet<?> packet) {}
        @Override public void sendPlayerPermissionLevel(ServerPlayer p) {}
        @Override public void reloadWhiteList() { if (Watch.open()) Watch.act("reloadwhitelist", null); }
    }
    public static final class Stats extends net.minecraft.stats.ServerStatsCounter {
        private Stats() { super(null, null); }
        @Override public void setValue(Player p, net.minecraft.stats.Stat<?> s, int n) {}
        @Override public int getValue(net.minecraft.stats.Stat<?> s) { return 0; }
        @Override public void increment(Player p, net.minecraft.stats.Stat<?> s, int n) {}
    }
    /** A player whose way to another dimension is short: no packets, no loading. */
    public static final class Person extends ServerPlayer {
        Person(MinecraftServer s, ServerLevel l, GameProfile g, ClientInformation c) { super(s, l, g, c); }
        @Override public ServerPlayer teleport(TeleportTransition t) {
            if (isRemoved()) return null;
            var to = PositionMoveRotation.calculateAbsolute(PositionMoveRotation.of(this), PositionMoveRotation.of(t), t.relatives());
            stopRiding();
            if (t.newLevel() != level()) {
                ((Sim) level()).seats.remove(this);
                ((Sim) level()).here.remove(this);
                setServerLevel(t.newLevel());
                setPosRaw(to.position().x, to.position().y, to.position().z);
                ((Sim) level()).seat(this);
            }
            setPos(to.position());
            setDeltaMovement(to.deltaMovement());
            setYRot(to.yRot());
            setXRot(to.xRot());
            setOldPosAndRot();
            return this;
        }
    }
    /** Players come from 10.0.0.7 and on. */
    public static final class Wire extends net.minecraft.network.Connection {
        private Wire() { super(null); }
        int last;
        @Override public java.net.SocketAddress getRemoteAddress() { try { return new java.net.InetSocketAddress(java.net.InetAddress.getByAddress(new byte[] {10, 0, 0, (byte) last}), 25565); } catch (java.net.UnknownHostException e) { throw new IllegalStateException(e); } }
    }
    public static final class Net extends ServerGamePacketListenerImpl {
        private Net() { super(null, null, null, null); }
        @Override public void send(Packet<?> p) {
            if (!Watch.open() || !TOLD.contains(p.getClass())) return;
            Watch.act("send\t" + Watch.who(player) + "\t" + encode(p, Watch.rig.access), null);
        }
        @Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l) { send(p); }
        @Override public void disconnect(Component why) { if (Watch.open()) Watch.act("kick\t" + Watch.who(player) + "\t" + Watch.text(why), null); }
        @Override public void teleport(double x, double y, double z, float a, float b) {}
        @Override public void resetPosition() {}
        @Override public boolean isAcceptingMessages() { return true; }
    }
    /** The packets that commands themselves make. */
    static final Set<Class<?>> TOLD = Set.of(net.minecraft.network.protocol.game.ClientboundGameTestHighlightPosPacket.class, ClientboundSetObjectivePacket.class, ClientboundSetScorePacket.class, ClientboundResetScorePacket.class, ClientboundSetDisplayObjectivePacket.class,
        ClientboundSetPlayerTeamPacket.class, ClientboundBossEventPacket.class, ClientboundSetTitleTextPacket.class, ClientboundSetSubtitleTextPacket.class, ClientboundSetActionBarTextPacket.class,
        ClientboundSetTitlesAnimationPacket.class, ClientboundClearTitlesPacket.class, ClientboundLevelParticlesPacket.class, ClientboundSoundPacket.class, ClientboundStopSoundPacket.class,
        net.minecraft.network.protocol.common.ClientboundTransferPacket.class, net.minecraft.network.protocol.common.ClientboundClearDialogPacket.class);
    static Object codec;
    @SuppressWarnings("unchecked") static String encode(Packet<?> p, RegistryAccess access) {
        var b = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), access);
        if (codec == null) codec = GameProtocols.CLIENTBOUND_TEMPLATE.bind(x -> (net.minecraft.network.RegistryFriendlyByteBuf) x).codec();
        ((net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Packet<?>>) codec).encode(b, p);
        return io.netty.buffer.ByteBufUtil.hexDump(b);
    }
}
