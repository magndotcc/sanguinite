package mcentityfixtures;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.waypoints.ServerWaypointManager;

/** A level that ticks real entities with no server behind it. */
public class RigLevel extends FakeLevel {
    @Override public int getSeaLevel() { return 63; }
    /** How far the village around the middle reaches, in sections; below 0 for none, which is far more away than anything asks for. */
    public int village = -1;
    /** Whether what a tracker does after each tick runs too: effects reach the shared flags. */
    public boolean sync;
    @Override public Holder<net.minecraft.world.level.biome.Biome> getBiome(BlockPos pos) { return access.lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS); }
    /** The beds of the village. */
    public List<BlockPos> homes;
    /** Hives, with how many bees are in each. */
    public LinkedHashMap<BlockPos, Hive> hives;
    public boolean bees;
    /** Whether cats bring a present for certain, or never. */
    public boolean gifts, melts;
    /** Where the search for a ruin or wreck ends up. */
    public BlockPos treasure;
    @Override public BlockPos findNearestMapStructure(net.minecraft.tags.TagKey<net.minecraft.world.level.levelgen.structure.Structure> tag, BlockPos from, int radius, boolean reference) { return treasure; }
    /** Whether every entity's numbers and flags in its synced data are written too. */
    public boolean data;
    /** Whether base values, ages, owners and entries of registries are written down too. */
    public boolean traits;
    public static class Hive extends net.minecraft.world.level.block.entity.BeehiveBlockEntity {
        int in;
        Hive(RigLevel l, BlockPos p, int in) { super(p, net.minecraft.world.level.block.Blocks.BEEHIVE.defaultBlockState()); this.in = in; setLevel(l); }
        @Override public boolean isFull() { return in >= 3; }
        @Override public void addOccupant(net.minecraft.world.entity.animal.bee.Bee bee) {
            if (in >= 3) return;
            bee.stopRiding();
            bee.ejectPassengers();
            BlockPos p = getBlockPos(), q = bee.getSavedFlowerPos();
            ((RigLevel) level).event("H " + bee.getId() + " " + p.getX() + " " + p.getY() + " " + p.getZ() + " " + (q == null ? "none" : q.getX() + " " + q.getY() + " " + q.getZ()) + " " + ++in);
            bee.discard();
        }
    }
    @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) { return hives == null ? null : hives.get(pos); }
    @Override public int sectionsToVillage(SectionPos pos) {
        return village < 0 ? 100 : Math.max(0, Math.max(Math.abs(pos.x()), Math.max(Math.abs(pos.y() - 3), Math.abs(pos.z()))) - village);
    }
    @Override public net.minecraft.world.entity.ai.village.poi.PoiManager getPoiManager() { return (Points) allocate2(Points.class); }
    public static class Points extends net.minecraft.world.entity.ai.village.poi.PoiManager {
        private Points() { super(null, null, null, false, null, null); }
        @Override public java.util.stream.Stream<net.minecraft.world.entity.ai.village.poi.PoiRecord> getInRange(Predicate<Holder<net.minecraft.world.entity.ai.village.poi.PoiType>> kind, BlockPos center, int r, Occupancy who) {
            var bees = net.minecraft.world.entity.ai.village.poi.PoiTypes.BEEHIVE;
            if (kind.test(bees) && !kind.test(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME)) return Server.LEVEL.hives.keySet().stream().filter(p -> p.distSqr(center) <= r * r).map(p -> new net.minecraft.world.entity.ai.village.poi.PoiRecord(p, bees, () -> {}));
            var home = net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME;
            return Server.LEVEL.homes.stream().filter(p -> p.distSqr(center) <= r * r).map(p -> new net.minecraft.world.entity.ai.village.poi.PoiRecord(p, home, () -> {}));
        }
    }
    /** An entity with the section it stands in and when it entered it: vanilla's lookup order. */
    static final class Seat { Entity e; long section; long seq; boolean ticks = true; }
    public LinkedHashMap<Entity, Seat> seats;
    public List<ServerPlayer> playerList;
    public StringBuilder events;
    public long seq, gameTime, dayTime;
    public Difficulty difficulty;
    public boolean raidless, burn, raining, thunder, stats;
    public int blockLight, dark;
    public GameRules rules;
    public EnvironmentAttributeSystem env;

    static void put(Class<?> c, String name, Object on, Object v) {
        try { Field f = c.getDeclaredField(name); f.setAccessible(true); f.set(on, v); }
        catch (Exception e) { throw new IllegalStateException(name, e); }
    }
    static Object get(Class<?> c, String name, Object on) {
        try { Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(on); }
        catch (Exception e) { throw new IllegalStateException(name, e); }
    }

    public static class Server extends net.minecraft.server.dedicated.DedicatedServer {
        private Server() { super(null, null, null, null, null, null, null, null, null, null); }
        @Override public net.minecraft.server.dedicated.DedicatedPlayerList getPlayerList() { return LIST; }
        @Override public net.minecraft.world.level.GameType getForcedGameType() { return null; }
        @Override public net.minecraft.world.level.GameType getDefaultGameType() { return net.minecraft.world.level.GameType.SURVIVAL; }
        @Override public net.minecraft.server.ServerScoreboard getScoreboard() { return SCOREBOARD; }
        @Override public net.minecraft.world.level.storage.LevelData.RespawnData getRespawnData() { return RESPAWN; }
        @Override public GameRules getGameRules() { return LEVEL.rules; }
        @Override public net.minecraft.server.ReloadableServerRegistries.Holder reloadableRegistries() { return new net.minecraft.server.ReloadableServerRegistries.Holder(LEVEL.access) {
            // Two tables with one item each: that is enough to see what comes with it.
            @Override public net.minecraft.world.level.storage.loot.LootTable getLootTable(ResourceKey<net.minecraft.world.level.storage.loot.LootTable> id) {
                var item = id.equals(net.minecraft.world.level.storage.loot.BuiltInLootTables.CHICKEN_LAY) ? net.minecraft.world.item.Items.EGG
                    : id.equals(net.minecraft.world.level.storage.loot.BuiltInLootTables.CHARGED_CREEPER) ? net.minecraft.world.item.Items.ZOMBIE_HEAD : null;
                return item == null ? super.getLootTable(id) : net.minecraft.world.level.storage.loot.LootTable.lootTable()
                    .withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool().add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(item))).build();
            }
        }; }
        static RigLevel LEVEL;
    }
    public static class Players extends net.minecraft.server.dedicated.DedicatedPlayerList {
        @Override public net.minecraft.server.level.ServerPlayer getPlayer(java.util.UUID id) { return null; }
        private Players() { super(null, null, null); }
        @Override public ServerStatsCounter getPlayerStats(Player player) { return (ServerStatsCounter) allocate2(Stats.class); }
        @Override public net.minecraft.server.PlayerAdvancements getPlayerAdvancements(ServerPlayer player) {
            Object a = allocate2(net.minecraft.server.PlayerAdvancements.class);
            put(net.minecraft.server.PlayerAdvancements.class, "activeTriggers", a, new IdentityHashMap<>());
            return (net.minecraft.server.PlayerAdvancements) a;
        }
        @Override public void broadcast(Player except, double x, double y, double z, double range, ResourceKey<Level> dimension, Packet<?> packet) {}
        @Override public void broadcastAll(Packet<?> packet) {}
        @Override public void broadcastSystemMessage(net.minecraft.network.chat.Component message, boolean overlay) {}
        @Override public List<ServerPlayer> getPlayers() { return Server.LEVEL.playerList; }
    }
    public static class Stats extends ServerStatsCounter {
        private Stats() { super(null, null); }
        @Override public void setValue(Player player, net.minecraft.stats.Stat<?> stat, int count) {}
        @Override public int getValue(net.minecraft.stats.Stat<?> stat) { return 0; }
        // With `world stats=1`: the three that only an event tells the server of.
        @Override public void increment(Player player, net.minecraft.stats.Stat<?> stat, int count) {
            if (Server.LEVEL == null || !Server.LEVEL.stats) return;
            String what = String.valueOf(stat.getValue());
            if (what.endsWith("damage_resisted") || what.endsWith("damage_dealt_resisted") || what.endsWith("fall_one_cm"))
                Server.LEVEL.events.append("C ").append(player.getId()).append(' ').append(what.substring(what.indexOf(':') + 1)).append(' ').append(count).append('\n');
        }
    }
    static final net.minecraft.server.dedicated.DedicatedPlayerList LIST = (net.minecraft.server.dedicated.DedicatedPlayerList) allocate2(Players.class);

    protected RigLevel() {}

    public static RigLevel create() throws Exception {
        RigLevel l = FakeLevel.make(RigLevel.class);
        Server s = (Server) allocate2(Server.class);
        for (Class<?> c = MinecraftServer.class; c == MinecraftServer.class; c = null) put(c, "debugSubscribers", s, get(c, "debugSubscribers", FakeLevel.SERVER));
        put(MinecraftServer.class, "random", s, new LegacyRandomSource(0));
        FakeLevel.SERVER = s;
        Server.LEVEL = l;
        put(MinecraftServer.class, "levels", s, new LinkedHashMap<>(Map.of(Level.OVERWORLD, l)));
        put(ServerLevel.class, "server", l, s);
        put(Level.class, "damageSources", l, new DamageSources(l.access));
        put(Level.class, "dimension", l, Level.OVERWORLD);
        put(Level.class, "registryAccess", l, l.access);
        put(Level.class, "thread", l, Thread.currentThread());
        put(Level.class, "blockEntityTickers", l, new ArrayList<>());
        put(Level.class, "dimensionTypeRegistration", l, l.access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD));
        put(ServerLevel.class, "entityTickList", l, new net.minecraft.world.level.entity.EntityTickList() { @Override public boolean contains(Entity e) { return l.entities.contains(e); } });
        put(ServerLevel.class, "pathTypesByPosCache", l, new net.minecraft.world.level.pathfinder.PathTypeCache());
        put(ServerLevel.class, "navigatingMobs", l, new HashSet<>());
        put(ServerLevel.class, "dragonParts", l, new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>());
        put(ServerLevel.class, "waypointManager", l, allocate2(Waypoints.class));
        put(ServerLevel.class, "players", l, new ArrayList<>());
        put(ServerLevel.class, "raids", l, allocate2(NoRaids.class));
        // Nobody tracks anything: what falling blocks and others tell their watchers goes nowhere.
        Object map = allocate2(net.minecraft.server.level.ChunkMap.class);
        put(net.minecraft.server.level.ChunkMap.class, "entityMap", map, new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>());
        put(net.minecraft.server.level.ServerChunkCache.class, "chunkMap", l.getChunkSource(), map);
        Object data = java.lang.reflect.Proxy.newProxyInstance(RigLevel.class.getClassLoader(), new Class<?>[]{ServerLevelData.class}, (p, m, a) -> switch (m.getName()) {
            case "getGameTime" -> l.gameTime;
            case "getDifficulty" -> l.difficulty;
            case "isHardcore", "isDifficultyLocked" -> false;
            default -> m.getReturnType() == boolean.class ? (Object) false : m.getReturnType() == int.class ? (Object) 0 : m.getReturnType() == long.class ? (Object) 0L : null;
        });
        put(Level.class, "levelData", l, data);
        put(ServerLevel.class, "serverLevelData", l, data);
        l.rules = new GameRules(FeatureFlags.VANILLA_SET);
        return l;
    }
    public static class Waypoints extends ServerWaypointManager {
        private Waypoints() { super(); }
        @Override public void updatePlayer(ServerPlayer p) {}
        @Override public void updateWaypoint(net.minecraft.world.waypoints.WaypointTransmitter w) {}
        @Override public void trackWaypoint(net.minecraft.world.waypoints.WaypointTransmitter w) {}
        @Override public void untrackWaypoint(net.minecraft.world.waypoints.WaypointTransmitter w) {}
    }
    public static class NoRaids extends net.minecraft.world.entity.raid.Raids {
        private NoRaids() { super(); }
        @Override public net.minecraft.world.entity.raid.Raid getNearbyRaid(BlockPos pos, int r) { return null; }
    }

    /** Back to an empty world; `seed` starts both the level's random source and the entities'. */
    public void clear(long seed) {
        reset();
        seats = new LinkedHashMap<>();
        playerList = new ArrayList<>();
        events = new StringBuilder();
        seq = 0; gameTime = 0; dayTime = 6000; difficulty = Difficulty.NORMAL; raidless = false; burn = false; raining = false; thunder = false; stats = false; blockLight = 0; dark = 0;
        nextEntityId = 1;
        Seeds.next = seed;
        put(Level.class, "random", this, new LegacyRandomSource(seed ^ 0x5DEECE66DL));
        put(Level.class, "soundSeedGenerator", this, new LegacyRandomSource(0));
        rules = new GameRules(FeatureFlags.VANILLA_SET);
        rules.set(GameRules.MOB_DROPS, false, null);
        env = null;
        village = -1;
        border.setCenter(0, 0);
        border.setSize(5.9999968E7);
        sync = false;
        homes = new ArrayList<>();
        hives = new LinkedHashMap<>();
        bees = false; gifts = false; melts = false; treasure = null;
        data = System.getenv("RIG_DATA") != null;
        put(ServerLevel.class, "raids", this, new net.minecraft.world.entity.raid.Raids());
        ((Set<?>) get(ServerLevel.class, "navigatingMobs", this)).clear();
        put(ServerLevel.class, "pathTypesByPosCache", this, new net.minecraft.world.level.pathfinder.PathTypeCache());
    }

    private void seat(Seat s) {
        long now = SectionPos.asLong(s.e.blockPosition());
        if (now != s.section || s.seq == 0) { s.section = now; s.seq = ++seq; }
    }
    @Override public boolean addFreshEntity(Entity e) {
        // The bolt of a skeleton horse's trap: mcobject's, and only to be seen. It takes an id and a seed all the same.
        if (e instanceof net.minecraft.world.entity.LightningBolt) return true;
        // Vanilla walks effects by hashes that differ at every start; here in the order they came, as we do.
        if (Rig.drawn && e instanceof net.minecraft.world.entity.LivingEntity l && !(get(net.minecraft.world.entity.LivingEntity.class, "activeEffects", l) instanceof LinkedHashMap))
            put(net.minecraft.world.entity.LivingEntity.class, "activeEffects", l, new LinkedHashMap<>((Map<?, ?>) get(net.minecraft.world.entity.LivingEntity.class, "activeEffects", l)));
        Seat s = new Seat();
        s.e = e;
        e.setLevelCallback(new EntityInLevelCallback() {
            @Override public void onMove() { seat(s); }
            @Override public void onRemove(Entity.RemovalReason reason) { seats.remove(e); entities.remove(e); playerList.remove(e); e.setLevelCallback(NULL); }
        });
        seats.put(e, s);
        entities.add(e);
        seat(s);
        if (e instanceof ServerPlayer p) playerList.add(p);
        return true;
    }
    @Override public boolean addWithUUID(Entity e) { return addFreshEntity(e); }
    @Override public boolean tryAddFreshEntityWithPassengers(Entity e) { e.getSelfAndPassengers().forEach(this::addFreshEntity); return true; }

    private List<Seat> near(AABB bb) {
        int x0 = SectionPos.posToSectionCoord(bb.minX - 2.0), y0 = SectionPos.posToSectionCoord(bb.minY - 4.0), z0 = SectionPos.posToSectionCoord(bb.minZ - 2.0);
        int x1 = SectionPos.posToSectionCoord(bb.maxX + 2.0), y1 = SectionPos.posToSectionCoord(bb.maxY), z1 = SectionPos.posToSectionCoord(bb.maxZ + 2.0);
        List<Seat> out = new ArrayList<>();
        for (Seat s : seats.values()) {
            int x = SectionPos.x(s.section), y = SectionPos.y(s.section), z = SectionPos.z(s.section);
            if (x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1) out.add(s);
        }
        out.sort((a, b) -> {
            int c = Integer.compare(SectionPos.x(a.section), SectionPos.x(b.section));
            if (c == 0) c = Long.compare(a.section, b.section);
            // Sections of one x are walked in the order of their packed key.
            return c != 0 ? c : Long.compare(a.seq, b.seq);
        });
        return out;
    }
    @Override public List<Entity> getEntities(Entity except, AABB bb, Predicate<? super Entity> selector) {
        List<Entity> out = new ArrayList<>();
        for (Seat s : near(bb)) if (s.e != except && s.e.getBoundingBox().intersects(bb) && selector.test(s.e)) out.add(s.e);
        return out;
    }
    @Override public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB bb, Predicate<? super T> selector) {
        List<T> out = new ArrayList<>();
        for (Seat s : near(bb)) { T t = type.tryCast(s.e); if (t != null && s.e.getBoundingBox().intersects(bb) && selector.test(t)) out.add(t); }
        return out;
    }
    @Override public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> type, AABB bb, Predicate<? super T> selector, List<? super T> result, int max) {
        for (T t : getEntities(type, bb, selector)) { if (result.size() >= max) return; result.add(t); }
    }
    @Override public List<ServerPlayer> players() { return playerList; }
    @Override public List<ServerPlayer> getPlayers(Predicate<? super ServerPlayer> which, int most) { return playerList.stream().filter(which).limit(most).toList(); }
    @Override public Entity getEntity(int id) { for (Entity e : entities) if (e.getId() == id) return e; return null; }
    @Override public Entity getEntity(UUID id) { for (Entity e : entities) if (e.getUUID().equals(id)) return e; return null; }

    @Override public GameRules getGameRules() { return rules; }
    /** Vanilla's recipes for dyes, which lambs' colours are mixed by; from the data report. */
    static net.minecraft.world.item.crafting.RecipeManager dyes;
    @Override public net.minecraft.world.item.crafting.RecipeManager recipeAccess() {
        if (dyes != null) return dyes;
        try {
            var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, (net.minecraft.core.HolderLookup.Provider) access);
            var byType = com.google.common.collect.ImmutableMultimap.<net.minecraft.world.item.crafting.RecipeType<?>, net.minecraft.world.item.crafting.RecipeHolder<?>>builder();
            var byKey = new java.util.HashMap<ResourceKey<net.minecraft.world.item.crafting.Recipe<?>>, net.minecraft.world.item.crafting.RecipeHolder<?>>();
            var dir = java.nio.file.Path.of("/tmp/mc-ref-26/generated/data/minecraft/recipe");
            try (var files = java.nio.file.Files.list(dir)) {
                for (var p : (Iterable<java.nio.file.Path>) files.filter(q -> q.getFileName().toString().contains("_dye") && !q.toString().contains("dyed")).sorted()::iterator) {
                    var name = p.getFileName().toString().replace(".json", "");
                    var r = net.minecraft.world.item.crafting.Recipe.CODEC.parse(ops, com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(p))).getOrThrow().value();
                    ResourceKey<net.minecraft.world.item.crafting.Recipe<?>> key = ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, net.minecraft.resources.Identifier.withDefaultNamespace(name));
                    var h = new net.minecraft.world.item.crafting.RecipeHolder<>(key, r);
                    byType.put(r.getType(), h);
                    byKey.put(key, h);
                }
            }
            var c = net.minecraft.world.item.crafting.RecipeMap.class.getDeclaredConstructors()[0];
            c.setAccessible(true);
            var m = (net.minecraft.world.item.crafting.RecipeManager) FakeLevel.allocate2(net.minecraft.world.item.crafting.RecipeManager.class);
            put(net.minecraft.world.item.crafting.RecipeManager.class, "recipes", m, c.newInstance(byType.build(), byKey));
            return dyes = m;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    @Override public long getGameTime() { return gameTime; }
    @Override public long getOverworldClockTime() { return dayTime; }
    @Override public Difficulty getDifficulty() { return difficulty; }
    @Override public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) { return new DifficultyInstance(difficulty, dayTime, 0, 0.0f); }
    @Override public FeatureFlagSet enabledFeatures() { return FeatureFlags.VANILLA_SET; }
    @Override public EnvironmentAttributeSystem environmentAttributes() {
        if (env == null) env = EnvironmentAttributeSystem.builder().addConstantLayer(EnvironmentAttributes.MONSTERS_BURN, base -> burn).addConstantLayer(EnvironmentAttributes.CAN_START_RAID, base -> !raidless).addConstantLayer(EnvironmentAttributes.BEES_STAY_IN_HIVE, base -> bees).addConstantLayer(EnvironmentAttributes.CAT_WAKING_UP_GIFT_CHANCE, base -> gifts ? 1.0f : 0.0f).addConstantLayer(EnvironmentAttributes.SNOW_GOLEM_MELTS, base -> melts).build();
        return env;
    }
    @Override public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types type, int x, int z) {
        for (int y = 159; y >= 0; y--) if (type.isOpaque().test(getBlockState(new BlockPos(x, y, z)))) return y + 1;
        return getMinY();
    }
    @Override public int getSkyDarken() { return dark; }
    private boolean open(BlockPos p) {
        if (p.getY() >= getMinY() + getHeight()) return true;
        for (int y = Math.max(p.getY(), getMinY()); y < 160; y++) if (getBlockState(new BlockPos(p.getX(), y, p.getZ())).getLightDampening() > 0) return false;
        return true;
    }
    @Override public int getBrightness(LightLayer layer, BlockPos p) { return layer == LightLayer.SKY ? (open(p) ? 15 : 0) : blockLight; }
    @Override public int getRawBrightness(BlockPos p, int darkening) { return Math.max(blockLight, getBrightness(LightLayer.SKY, p) - darkening); }
    @Override public boolean isRaining() { return raining; }
    @Override public boolean isThundering() { return thunder; }
    @Override public boolean isRainingAt(BlockPos p) { return raining && open(p); }
    @Override public boolean isDarkOutside() { return dark >= 4; }
    @Override public boolean isBrightOutside() { return dark < 4; }
    @Override public boolean isPositionEntityTicking(BlockPos p) { return true; }

    private void event(String s) { events.append(s).append('\n'); }
    @Override public void broadcastEntityEvent(Entity e, byte id) { event("V " + e.getId() + " " + id); }
    @Override public void broadcastDamageEvent(Entity e, DamageSource s) { event("D " + e.getId() + " " + access.lookupOrThrow(Registries.DAMAGE_TYPE).getId(s.type())); }
    @Override public boolean setBlock(BlockPos pos, BlockState state, int flags, int limit) {
        if (getBlockState(pos) == state) return false;
        BlockState old = getBlockState(pos);
        put(pos.getX(), pos.getY(), pos.getZ(), state);
        if (Rig.drawn) reshaped(pos, old, state);
        event("B " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + Block.getId(state));
        return true;
    }
    /** `ServerLevel.sendBlockUpdated`, for whoever is on their way. */
    void reshaped(BlockPos at, BlockState old, BlockState now) {
        getPathTypeCache().invalidate(at);
        if (!net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(old.getCollisionShape(this, at), now.getCollisionShape(this, at), net.minecraft.world.phys.shapes.BooleanOp.NOT_SAME)) return;
        var todo = new ArrayList<net.minecraft.world.entity.ai.navigation.PathNavigation>();
        for (Entity e : entities) if (e instanceof net.minecraft.world.entity.Mob m && m.getNavigation().shouldRecomputePath(at)) todo.add(m.getNavigation());
        for (var nav : todo) nav.recomputePath();
    }
    /** No structure is anywhere: cats and others ask when they spawn. */
    @Override public net.minecraft.world.level.StructureManager structureManager() {
        return new net.minecraft.world.level.StructureManager(this, null, null) {
            @Override public net.minecraft.world.level.levelgen.structure.StructureStart getStructureWithPieceAt(BlockPos at, java.util.function.Predicate<net.minecraft.core.Holder<net.minecraft.world.level.levelgen.structure.Structure>> which) { return null; }
        };
    }
    @Override public boolean destroyBlock(BlockPos pos, boolean drop, Entity by, int limit) { return setBlock(pos, getFluidState(pos).createLegacyBlock(), 3, limit); }
    @Override public void explode(Entity source, DamageSource damageSource, net.minecraft.world.level.ExplosionDamageCalculator calculator, double x, double y, double z, float radius, boolean fire, Level.ExplosionInteraction interaction) {
        explode(source, damageSource, calculator, x, y, z, radius, fire, interaction, null, null, null, null);
    }
    @Override public void explode(Entity source, DamageSource damageSource, net.minecraft.world.level.ExplosionDamageCalculator calculator, double x, double y, double z, float radius, boolean fire, Level.ExplosionInteraction interaction,
            ParticleOptions small, ParticleOptions large, net.minecraft.util.random.WeightedList<net.minecraft.core.particles.ExplosionParticleInfo> blocks, net.minecraft.core.Holder<SoundEvent> sound) {
        event("X " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + " " + Float.floatToRawIntBits(radius) + " " + (fire ? 1 : 0) + " " + interaction.ordinal());
    }
    /** With TOLD=1: every packet of particles, whoever is near enough to get it. */
    @Override public <T extends ParticleOptions> int sendParticles(T p, boolean far, boolean always, double x, double y, double z, int n, double a, double b, double c, double u, double v, double w,
            net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket.RandomizationType how) {
        if (Rig.told == null) return 0;
        int of = p instanceof net.minecraft.core.particles.BlockParticleOption q ? Block.getId(q.getState())
            : p instanceof net.minecraft.core.particles.ItemParticleOption q ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(q.getItem().item().value()) : -1;
        Rig.told.println("s " + net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE.getId(p.getType()) + " " + of + " " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + " " + n
            + " " + Rig.f((float) a) + " " + Rig.f((float) b) + " " + Rig.f((float) c) + " " + Rig.f((float) u) + " " + Rig.f((float) v) + " " + Rig.f((float) w) + " " + how.ordinal());
        return 0;
    }
    @Override public void globalLevelEvent(int type, BlockPos p, int data) { levelEvent(null, type, p, data); }
    @Override public void levelEvent(Entity source, int type, BlockPos pos, int data) { event("L " + type + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + data); }
    @Override public void updateNeighborsAt(BlockPos pos, Block source) {}

    /** Every raid as it is after its own tick. */
    private void tellRaids() {
        var all = (it.unimi.dsi.fastutil.ints.Int2ObjectMap<net.minecraft.world.entity.raid.Raid>) get(net.minecraft.world.entity.raid.Raids.class, "raidMap", getRaids());
        for (var x : all.int2ObjectEntrySet()) {
            var r = x.getValue();
            Class<?> c = r.getClass();
            var bar = (ServerBossEvent) get(c, "raidEvent", r);
            String name = bar.getName().toString();
            int title = name.contains("victory") ? 2 : name.contains("defeat") ? 3 : name.contains("raiders_remaining") ? 1 : 0;
            BlockPos p = r.getCenter();
            event("R " + x.getIntKey() + " " + (r.isActive() ? 1 : 0) + " " + ((Enum<?>) get(c, "status", r)).ordinal() + " " + r.getGroupsSpawned() + " " + get(c, "raidCooldownTicks", r) + " " + get(c, "ticksActive", r)
                + " " + Rig.f(r.getTotalHealth()) + " " + Rig.f(bar.getProgress()) + " " + title + " " + bar.getPlayers().size() + " " + (bar.isVisible() ? 1 : 0) + " " + r.getTotalRaidersAlive() + " " + r.getRaidOmenLevel()
                + " " + p.getX() + "," + p.getY() + "," + p.getZ() + " " + Long.toHexString(Rig.seed(get(c, "random", r))));
        }
    }

    /** One game tick of every entity, as `ServerLevel.tick` runs them. */
    // What a player's own tick asks for besides.
    static final net.minecraft.world.TickRateManager RATE = new net.minecraft.world.TickRateManager();
    static final net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.block.Block> BLOCK_TICKS = new net.minecraft.world.ticks.LevelTicks<>(l -> true);
    static final net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid> FLUID_TICKS = new net.minecraft.world.ticks.LevelTicks<>(l -> true);
    @Override public net.minecraft.world.TickRateManager tickRateManager() { return RATE; }
    @Override public net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.block.Block> getBlockTicks() { return BLOCK_TICKS; }
    @Override public net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid> getFluidTicks() { return FLUID_TICKS; }

    public void tickAll() {
        gameTime++;
        getRaids().tick(this);
        tellRaids();
        for (Entity e : new ArrayList<>(entities)) {
            if (e.isRemoved()) continue;
            if (!(e instanceof ServerPlayer)) {
                e.checkDespawn();
                if (e.isRemoved()) continue;
                Entity v = e.getVehicle();
                if (v != null) { if (!v.isRemoved() && v.hasPassenger(e)) continue; e.stopRiding(); }
                tickNonPassenger(e);
            }
        }
        if (sync) for (Entity e : entities) e.updateDataBeforeSync();
    }
}
