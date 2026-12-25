import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Holder;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import sun.misc.Unsafe;

/**
 * A stand-in for a running server level that executes vanilla 26.4.1's own block code and writes
 * down everything it does. The level is made without its constructor; its chunks, tick queues,
 * block events, neighbour updater and random are the real classes. No server is started.
 */
public final class Rig {
    static final Unsafe U;
    static RegistryAccess.Frozen registries;
    static LayeredRegistryAccess<RegistryLayer> layers;

    // Event codes, one int each, followed by their fields. `pkg/mcblock/replay_tests.blood` reads them.
    static final int WRITE = 1, BTICK = 2, FTICK = 3, BEVENT = 4, LEVENT = 5, SOUND = 6, GEVENT = 7, LOOT = 8, ENTITY = 9, RESULT = 10, EXPLODE = 11, GROW = 12;

    static {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            U = (Unsafe) f.get(null);
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @SuppressWarnings("unchecked")
    static <T> T make(Class<T> c) {
        try {
            return (T) U.allocateInstance(c);
        } catch (InstantiationException e) {
            throw new RuntimeException(e);
        }
    }

    static void put(Class<?> owner, Object o, String name, Object value) {
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            f.set(o, value);
        } catch (Exception e) {
            throw new RuntimeException(owner + "." + name, e);
        }
    }

    static Object get(Class<?> owner, Object o, String name) {
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception e) {
            throw new RuntimeException(owner + "." + name, e);
        }
    }

    /** Boots vanilla and binds the vanilla data pack's registries, tags and item components. */
    static net.minecraft.server.packs.resources.ResourceManager files;

    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var packs = new WorldLoader.PackConfig(ServerPacksSource.createVanillaTrustedRepository(), WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
        var resources = packs.getSecond();
        files = resources;
        var initial = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, initial.getLayer(RegistryLayer.STATIC));
        RegistryAccess.Frozen context = initial.getAccessForLoading(RegistryLayer.WORLD);
        List<HolderLookup.RegistryLookup<?>> lookups = TagLoader.buildUpdatedLookups(context, staticTags);
        RegistryAccess.Frozen world = RegistryDataLoader.load(resources, lookups, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        staticTags.forEach(Registry.PendingTags::apply);
        layers = initial.replaceFrom(RegistryLayer.WORLD, world);
        registries = layers.compositeAccess();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(registries).forEach(DataComponentInitializers.PendingComponents::apply);
    }

    /** 32-bit FNV-1a, so names compare as ints. */
    static int hash(String s) {
        int h = 0x811c9dc5;
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            h = (h ^ (b & 255)) * 0x01000193;
        }
        return h;
    }

    /** Conditions of a case that are not blocks. */
    /** Apart, so that they load after the bootstrap. */
    static final class Rules {
        static final List<net.minecraft.world.level.gamerules.GameRule<Boolean>> ALL = List.of(GameRules.BLOCK_DROPS, GameRules.LAVA_SOURCE_CONVERSION, GameRules.WATER_SOURCE_CONVERSION, GameRules.MOB_GRIEFING, GameRules.SPREAD_VINES, GameRules.TNT_EXPLODES);
    }

    static final class Env {
        int blockLight = 0, skyLight = 15, skyDarken = 0;
        boolean seesSky = true, raining = false, experiments = false, fastLava = false, waterEvaporates = false, fireSpreads = true;
        /** 0 = false, 1 = true, 2 = default. */
        int eyeblossom = 2;
        boolean anchors = false, creakingActive = false, grows = false, piglins = false;
        int time = 1000;
        /** Game rules turned away from their usual value, by `Rules`. */
        int rules = 0;

        int pack() {
            return blockLight | skyLight << 4 | skyDarken << 8 | (seesSky ? 1 << 12 : 0) | (raining ? 1 << 13 : 0) | (experiments ? 1 << 14 : 0)
                | (fastLava ? 1 << 15 : 0) | (waterEvaporates ? 1 << 16 : 0) | (fireSpreads ? 1 << 17 : 0) | eyeblossom << 18 | (creakingActive ? 1 << 20 : 0) | (grows ? 1 << 21 : 0) | (piglins ? 1 << 22 : 0) | rules << 23 | (anchors ? 1 << 29 : 0);
        }
    }

    static final class Server extends DedicatedServer {
        LootLog loot;

        private Server() {
            super(null, null, null, null, null, null, null, null, null, null);
        }

        @Override
        public ReloadableServerRegistries.Holder reloadableRegistries() {
            return loot;
        }

        @Override
        public void execute(Runnable r) {
        }

        @Override
        public net.minecraft.util.RandomSource getRandomSequence(net.minecraft.resources.Identifier key) {
            return new LegacyRandomSource(1L);
        }

        @Override
        public boolean isUnderSpawnProtection(ServerLevel level, BlockPos pos, Player player) {
            return false;
        }

        @Override
        public net.minecraft.world.level.GameType getDefaultGameType() {
            return net.minecraft.world.level.GameType.SURVIVAL;
        }
    }

    /** What an item counts for in a composter; it lies with the loot tables, not with the registries. */
    static final class Counts {
        static final HolderLookup.Provider ALL = new net.minecraft.core.RegistrySetBuilder().add(Registries.CONTEXT_INT_PROVIDER, net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders::bootstrap)
            .add(Registries.PREDICATE, net.minecraft.world.level.storage.loot.predicates.LootPredicates::bootstrap).build(registries);
    }

    /** Notes each loot table a block asks for and drops nothing, so a drop draws no randoms here. */
    static final class LootLog extends ReloadableServerRegistries.Holder {
        SimLevel level;

        LootLog(HolderLookup.Provider p) {
            super(p);
        }

        @Override
        public LootTable getLootTable(ResourceKey<LootTable> id) {
            level.log(LOOT, hash(id.identifier().getPath()));
            if (level.loose) return Works.MORE.lookupOrThrow(Registries.LOOT_TABLE).get(id).map(Holder.Reference::value).orElse(LootTable.EMPTY);
            return LootTable.EMPTY;
        }
    }

    static final class Light extends ThreadedLevelLightEngine {
        private Light() {
            super(null, null, false, null, null);
        }

        @Override
        public void checkBlock(BlockPos pos) {
        }

        @Override
        public void updateSectionStatus(SectionPos pos, boolean empty) {
        }
    }

    static final class Source extends ServerChunkCache {
        SimLevel level;
        Light light;

        private Source() {
            super(null, null, null, null, null, null, 0, 0, false, null);
        }

        @Override
        public ThreadedLevelLightEngine getLightEngine() {
            return light;
        }

        @Override
        public LevelChunk getChunkNow(int x, int z) {
            return level.getChunk(x, z);
        }

        @Override
        public void onSectionEmptinessChanged(int x, int y, int z, boolean empty) {
        }

        @Override
        public void blockChanged(BlockPos pos) {
        }

        @Override
        public boolean hasChunk(int x, int z) {
            return true;
        }

        @Override
        public void sendToTrackingPlayersAndSelf(Entity e, net.minecraft.network.protocol.Packet<? super net.minecraft.network.protocol.game.ClientGamePacketListener> p) {
        }

        @Override
        public net.minecraft.world.level.chunk.ChunkGenerator getGenerator() {
            return null;
        }
    }

    static final class SimChunk extends LevelChunk {
        final SimLevel sim;

        SimChunk(SimLevel level, ChunkPos pos) {
            super(level, pos);
            sim = level;
            setLoaded(true);
        }

        @Override
        public BlockState setBlockState(BlockPos pos, BlockState state, int flags) {
            if (getBlockState(pos) != state) {
                sim.log(WRITE, pos.getX(), pos.getY(), pos.getZ(), Block.getId(state), flags);
            }
            return super.setBlockState(pos, state, flags);
        }

        @Override
        public FullChunkStatus getFullStatus() {
            return FullChunkStatus.ENTITY_TICKING;
        }
    }

    static final class Ticks<T> extends LevelTicks<T> {
        final SimLevel level;
        final int code;

        Ticks(SimLevel level, int code) {
            super(p -> true);
            this.level = level;
            this.code = code;
        }

        @Override
        public void schedule(ScheduledTick<T> t) {
            int type = t.type() instanceof Block b ? BuiltInRegistries.BLOCK.getId(b) : BuiltInRegistries.FLUID.getId((Fluid) t.type());
            BlockPos p = t.pos();
            level.log(code, p.getX(), p.getY(), p.getZ(), type, (int) (t.triggerTick() - level.time), t.priority().getValue());
            super.schedule(t);
        }
    }

    static final net.minecraft.world.TickRateManager TICKING = new net.minecraft.world.TickRateManager();
    static final LevelData DATA = (LevelData) java.lang.reflect.Proxy.newProxyInstance(Rig.class.getClassLoader(), new Class<?>[] {net.minecraft.world.level.storage.ServerLevelData.class},
        (o, m, a) -> m.getName().equals("getDifficulty") ? Difficulty.NORMAL : m.getReturnType() == boolean.class ? (Object) false : null);
    /** Made once vanilla is booted. */
    static final class Presser {
        static final Entity ONE = make(net.minecraft.world.entity.projectile.arrow.Arrow.class);
    }

    static final java.util.Set<String> PRESSED = java.util.Set.of("net.minecraft.world.level.block.PressurePlateBlock", "net.minecraft.world.level.block.WeightedPressurePlateBlock",
        "net.minecraft.world.level.block.BasePressurePlateBlock", "net.minecraft.world.level.block.TripWireBlock", "net.minecraft.world.level.block.ButtonBlock");

    static final class SimLevel extends ServerLevel {
        Long2ObjectOpenHashMap<LevelChunk> chunks;
        Env env;
        IntArrayList events;
        boolean logging;
        long time;
        Ticks<Block> bt;
        Ticks<Fluid> ft;
        GameRules rules;
        WorldBorder border;
        Server srv;
        Source src;
        Holder<DimensionType> dim;
        PalettedContainerFactory containers;
        Holder<Biome> biome;
        EnvironmentAttributeSystem attributes;
        List<Entity> entities;
        /** How many entities press each plate, button and tripwire. */
        int crowd;
        boolean asksHeight;
        /** All block entities tick, sensors hear, and recipes are there (Works). */
        boolean works;
        /** Things on the ground live too: they get ids, move, and hoppers, plates and each other find them (Loose). */
        boolean loose;
        /** Something other than an item came into being, which does not live here. */
        boolean strange;
        int ids, entries;
        java.util.Map<Entity, Placed> placedIn;

        private SimLevel() {
            super(null, null, null, null, null, null, null, false);
        }

        void log(int... v) {
            if (logging) {
                for (int i : v) {
                    events.add(i);
                }
            }
        }

        @Override public LevelChunk getChunk(int x, int z) {
            long k = ChunkPos.pack(x, z);
            LevelChunk c = chunks.get(k);
            if (c == null) {
                c = new SimChunk(this, new ChunkPos(x, z));
                chunks.put(k, c);
                bt.addContainer(c.getPos(), (LevelChunkTicks<Block>) c.getBlockTicks());
                ft.addContainer(c.getPos(), (LevelChunkTicks<Fluid>) c.getFluidTicks());
            }
            return c;
        }

        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) { return getChunk(x, z); }
        @Override public boolean hasChunk(int x, int z) { return true; }
        @Override public LevelTicks<Block> getBlockTicks() { return bt; }
        @Override public LevelTicks<Fluid> getFluidTicks() { return ft; }
        @Override public long getGameTime() { return time; }
        @Override public ServerChunkCache getChunkSource() { return src; }
        @Override public MinecraftServer getServer() { return srv; }
        @Override public GameRules getGameRules() { return rules; }
        @Override public WorldBorder getWorldBorder() { return border; }
        @Override public DimensionType dimensionType() { return dim.value(); }
        @Override public Holder<DimensionType> dimensionTypeRegistration() { return dim; }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public PalettedContainerFactory palettedContainerFactory() { return containers; }
        /** The least height of a tree or mushroom is asked of the real feature, growing of its stand-in. */
        @Override public RegistryAccess registryAccess() {
            if (logging && asksHeight) {
                growths(!StackWalker.getInstance().walk(f -> f.limit(3).anyMatch(k -> k.getMethodName().equals("getMinimumHeight") || k.getMethodName().equals("isValidBonemealTarget"))));
            }
            return registries;
        }

        @Override public FeatureFlagSet enabledFeatures() { return env.experiments ? FeatureFlags.VANILLA_SET.join(FeatureFlagSet.of(FeatureFlags.REDSTONE_EXPERIMENTS)) : FeatureFlags.VANILLA_SET; }
        @Override public EnvironmentAttributeSystem environmentAttributes() { return attributes; }
        @Override public Difficulty getDifficulty() { return Difficulty.NORMAL; }
        @Override public int getSkyDarken() { return env.skyDarken; }
        @Override public int getBrightness(LightLayer layer, BlockPos pos) { return layer == LightLayer.BLOCK ? env.blockLight : env.skyLight; }
        @Override public int getRawBrightness(BlockPos pos, int dampen) { return Math.max(env.blockLight, env.skyLight - dampen); }
        @Override public boolean canSeeSky(BlockPos pos) { return env.seesSky; }
        @Override public boolean isRaining() { return env.raining; }
        @Override public boolean isRainingAt(BlockPos pos) { return env.raining; }
        @Override public Biome.Precipitation precipitationAt(BlockPos pos) { return env.raining ? Biome.Precipitation.RAIN : Biome.Precipitation.NONE; }
        @Override public Holder<Biome> getBiome(BlockPos pos) { return biome; }
        @Override public boolean canSpreadFireAround(BlockPos pos) { return env.fireSpreads; }
        @Override public boolean isPositionEntityTicking(BlockPos pos) { return true; }
        @Override public boolean shouldTickBlocksAt(long pos) { return true; }
        @Override public boolean shouldTickBlocksAt(BlockPos pos) { return true; }
        @Override public void sendBlockUpdated(BlockPos pos, BlockState old, BlockState current, int flags) { }
        @Override public void updatePOIOnBlockStateChange(BlockPos pos, BlockState a, BlockState b) { }
        @Override public boolean isPositionTickingWithEntitiesLoaded(long k) { return true; }
        @Override public boolean areEntitiesLoaded(long k) { return true; }
        @Override public boolean mayInteract(Entity e, BlockPos p) { return true; }
        @Override public net.minecraft.world.item.crafting.RecipeManager recipeAccess() { return works ? Works.RECIPES : Kit.RECIPES; }
        @Override public int getNextEntityId() { return loose ? ++ids : 1; }
        @Override public LevelData getLevelData() { return DATA; }
        /** Asked for right before a piglin leaves a portal; its spawning is not a block's work. */
        @Override public boolean anyPlayerCloseEnoughForSpawning(BlockPos p) {
            portal = 1;
            return true;
        }

        /** 1: a portal looks for its floor; 2: it asks whether a piglin can stand there. */
        int portal;

        @Override public BlockState getBlockState(BlockPos p) {
            BlockState s = super.getBlockState(p);
            if (portal == 0 || portal == 1 && s.is(net.minecraft.world.level.block.Blocks.NETHER_PORTAL)) return s;
            if (portal == 1) {
                log(ENTITY, hash("portal"), p.getX(), p.getY(), p.getZ(), 0);
                portal = 2;
                return s;
            }
            portal = 0;
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
        @Override public net.minecraft.server.ServerScoreboard getScoreboard() { return Kit.TEAMS; }
        @Override public net.minecraft.world.TickRateManager tickRateManager() { return TICKING; }
        @Override public void broadcastEntityEvent(Entity e, byte event) { }

        @Override public void levelEvent(Entity source, int type, BlockPos pos, int data) { log(LEVENT, type, pos.getX(), pos.getY(), pos.getZ(), data); }
        @Override public void globalLevelEvent(int type, BlockPos pos, int data) { log(LEVENT, type, pos.getX(), pos.getY(), pos.getZ(), data); }

        @Override public void playSeededSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
            if (hurting()) return;
            log(SOUND, (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), hash(sound.value().location().getPath()), Float.floatToRawIntBits(volume), Float.floatToRawIntBits(pitch));
        }

        @Override public void playSeededSound(Entity except, Entity from, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
            playSeededSound(except, from.getX(), from.getY(), from.getZ(), sound, source, volume, pitch, seed);
        }

        @Override public void gameEvent(Holder<GameEvent> e, Vec3 p, GameEvent.Context c) {
            if (works) {
                super.gameEvent(e, p, c);
                return;
            }
            if (hurting()) return;
            log(GEVENT, (int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z), hash(e.unwrapKey().get().identifier().getPath()));
        }

        @Override public void blockEvent(BlockPos pos, Block block, int a, int b) {
            log(BEVENT, pos.getX(), pos.getY(), pos.getZ(), BuiltInRegistries.BLOCK.getId(block), a, b);
            super.blockEvent(pos, block, a, b);
        }

        @Override public boolean addFreshEntity(Entity e) {
            int extra = switch (e) {
                case FallingBlockEntity f -> Block.getId(f.getBlockState());
                case net.minecraft.world.entity.item.ItemEntity i -> BuiltInRegistries.ITEM.getId(i.getItem().getItem()) << 7 | i.getItem().getCount();
                case net.minecraft.world.entity.ExperienceOrb o -> o.getValue();
                case net.minecraft.world.entity.item.PrimedTnt t -> t.getFuse();
                default -> 0;
            };
            log(ENTITY, hash(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath()), (int) Math.floor(e.getX()), (int) Math.floor(e.getY()), (int) Math.floor(e.getZ()), extra);
            if (loose) {
                if (e instanceof net.minecraft.world.entity.item.ItemEntity) {
                    // The sideways speed it is born with comes from its own source too, unless the thrower gave it one.
                    if (e.getDeltaMovement().y == 0.2) {
                        var own = new LegacyRandomSource(e.getId() * 1000L + 500);
                        e.setDeltaMovement(own.nextDouble() * 0.2 - 0.1, 0.2, own.nextDouble() * 0.2 - 0.1);
                    }
                    entities.add(e);
                    Placed p = new Placed(e, this);
                    placedIn.put(e, p);
                    e.setLevelCallback(p);
                } else strange = true;
            }
            return true;
        }

        /** Which section an entity is in and since when: vanilla finds entities section by section, the oldest there first. */
        static final class Placed implements net.minecraft.world.level.entity.EntityInLevelCallback {
            final Entity who;
            final SimLevel level;
            long section;
            int entry;
            Placed(Entity e, SimLevel l) {
                who = e;
                level = l;
                section = net.minecraft.core.SectionPos.asLong(e.blockPosition());
                entry = ++l.entries;
            }
            @Override public void onMove() {
                long now = net.minecraft.core.SectionPos.asLong(who.blockPosition());
                if (now != section) {
                    section = now;
                    entry = ++level.entries;
                }
            }
            @Override public void onRemove(Entity.RemovalReason reason) { level.placedIn.remove(who); }
        }

        /** Those in the box, in vanilla's order. */
        private List<Entity> within(AABB bb) {
            List<Placed> found = new ArrayList<>();
            for (Placed p : placedIn.values()) if (!p.who.isRemoved() && p.who.getBoundingBox().intersects(bb)) found.add(p);
            found.sort((a, b) -> a.section != b.section ? Long.compare(a.section, b.section) : Integer.compare(a.entry, b.entry));
            List<Entity> out = new ArrayList<>();
            for (Placed p : found) out.add(p.who);
            return out;
        }

        private void tickThings() {
            // Those that come into being meanwhile wait for the next tick.
            for (Entity e : new ArrayList<>(entities)) {
                if (e.isRemoved()) continue;
                // Nobody knows the seed of an entity's own source, which pushes it out of a block: here it goes by its number and the tick.
                put(Entity.class, e, "random", new LegacyRandomSource(e.getId() * 1000L + time));
                e.commonTick();
                e.tick();
            }
            entities.removeIf(Entity::isRemoved);
        }

        /** Set while an entity touches a block. */
        boolean touched;

        /** What an entity does when it is hurt or lands is its own work, not the block's. */
        private boolean hurting() {
            return touched && StackWalker.getInstance().walk(f -> f.limit(24).anyMatch(k -> k.getClassName().startsWith("net.minecraft.world.entity.") && (k.getMethodName().equals("hurtServer") || k.getMethodName().equals("causeFallDamage")) || k.getClassName().endsWith(".HoneyBlock") && k.getMethodName().startsWith("lambda$fallOn")));
        }

        private boolean pressed() {
            return crowd > 0 && StackWalker.getInstance().walk(f -> f.limit(8).anyMatch(k -> PRESSED.contains(k.getClassName())));
        }

        @Override public List<Entity> getEntities(Entity except, AABB bb, Predicate<? super Entity> sel) {
            if (loose) {
                List<Entity> out = within(bb);
                out.removeIf(e -> e == except || !sel.test(e));
                return out;
            }
            return pressed() ? java.util.Collections.nCopies(crowd, Presser.ONE) : List.of();
        }
        @SuppressWarnings("unchecked")
        @Override public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB bb, Predicate<? super T> sel) {
            if (loose) {
                List<T> out = new ArrayList<>();
                for (Entity e : within(bb)) {
                    T t = type.tryCast(e);
                    if (t != null && sel.test(t)) out.add(t);
                }
                return out;
            }
            if (pressed()) {
                return java.util.Collections.nCopies(crowd, (T) Presser.ONE);
            }
            return List.of();
        }

        @Override public void explode(Entity source, net.minecraft.world.damagesource.DamageSource damage, net.minecraft.world.level.ExplosionDamageCalculator calculator, double x, double y, double z, float r, boolean fire,
                ExplosionInteraction interaction, net.minecraft.core.particles.ParticleOptions small, net.minecraft.core.particles.ParticleOptions large,
                net.minecraft.util.random.WeightedList<net.minecraft.core.particles.ExplosionParticleInfo> particles, Holder<SoundEvent> sound) {
            BlockPos p = BlockPos.containing(x, y, z);
            // Bit 1: the explosion treats its own place as water.
            boolean wet = calculator != null && calculator.getBlockExplosionResistance(null, this, p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState()).isPresent();
            log(EXPLODE, p.getX(), p.getY(), p.getZ(), Float.floatToRawIntBits(r), (fire ? 1 : 0) | (wet ? 2 : 0));
        }
        @Override public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> type, AABB bb, Predicate<? super T> sel, List<? super T> out, int max) {
            if (loose) for (T t : getEntities(type, bb, sel)) if (out.size() < max) out.add(t);
        }
        @Override public <T extends net.minecraft.core.particles.ParticleOptions> int sendParticles(T particle, double x, double y, double z, int count, double xd, double yd, double zd, double speed) { return 0; }
        @Override public net.minecraft.server.level.ServerPlayer getRandomPlayer() { return null; }

        /** One game tick as `ServerLevel.tick` orders it: block ticks, fluid ticks, block events, block entities. */
        void gameTick() {
            time++;
            put(ServerLevel.class, this, "handlingTick", true);
            bt.tick(time, 65536, (pos, type) -> {
                BlockState s = getBlockState(pos);
                if (s.is(type)) {
                    s.tick(this, pos, getRandom());
                }
            });
            ft.tick(time, 65536, (pos, type) -> {
                BlockState s = getBlockState(pos);
                FluidState f = s.getFluidState();
                if (f.is(type)) {
                    f.tick(this, pos, s);
                }
            });
            runEvents();
            put(ServerLevel.class, this, "handlingTick", false);
            if (loose) tickThings();
            if (!works) {
                blockEntityTickers.removeIf(t -> !t.getType().equals("minecraft:piston"));
                pendingTickers().removeIf(t -> !t.getType().equals("minecraft:piston"));
            }
            tickBlockEntities();
        }

        @SuppressWarnings("unchecked")
        private List<net.minecraft.world.level.block.entity.TickingBlockEntity> pendingTickers() {
            return (List<net.minecraft.world.level.block.entity.TickingBlockEntity>) Rig.get(Level.class, this, "pendingBlockEntityTickers");
        }

        private void runEvents() {
            try {
                var m = ServerLevel.class.getDeclaredMethod("runBlockEvents");
                m.setAccessible(true);
                m.invoke(this);
            } catch (java.lang.reflect.InvocationTargetException e) {
                if (!(e.getCause() instanceof NullPointerException)) {
                    throw new RuntimeException(e.getCause());
                }
                throw new RuntimeException(e.getCause());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        void randomTick(BlockPos pos) {
            BlockState s = getBlockState(pos);
            if (s.isRandomlyTicking()) {
                s.randomTick(this, pos, getRandom());
            }
            FluidState f = s.getFluidState();
            if (f.isRandomlyTicking()) {
                f.randomTick(this, pos, getRandom());
            }
        }

        long rngState() {
            return ((java.util.concurrent.atomic.AtomicLong) Rig.get(LegacyRandomSource.class, getRandom(), "seed")).get();
        }

        /** Puts a block with its block entity and tells nobody. */
        void place(BlockPos pos, BlockState state) {
            setBlock(pos, state, 2 | 16 | 256 | 512);
        }
    }

    /** Stands in for a tree or other feature: notes that it was asked for and says whether it fitted. */
    record Growth(int name) implements net.minecraft.world.level.levelgen.feature.Feature {
        @Override
        public com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.levelgen.feature.Feature> codec() {
            return null;
        }

        @Override
        public boolean place(net.minecraft.world.level.WorldGenLevel level, net.minecraft.world.level.chunk.ChunkGenerator g, net.minecraft.util.RandomSource r, BlockPos p) {
            SimLevel l = (SimLevel) level;
            l.log(GROW, p.getX(), p.getY(), p.getZ(), name);
            return l.env.grows;
        }
    }

    private static final java.util.Map<Holder.Reference<?>, Object[]> growths = new java.util.HashMap<>();

    private static boolean standing;

    /** Swaps every feature for its stand-in, or back. */
    static void growths(boolean on) {
        if (growths.isEmpty()) {
            registries.lookupOrThrow(Registries.FEATURE).listElements().forEach(h -> growths.put(h, new Object[] {h.value(), new Growth(hash(h.key().identifier().getPath()))}));
            registries.lookupOrThrow(Registries.PLACED_FEATURE).listElements().forEach(h -> growths.put(h, new Object[] {h.value(),
                new net.minecraft.world.level.levelgen.placement.PlacedFeature(Holder.direct(new Growth(hash(h.key().identifier().getPath()))), List.of())}));
        }
        if (standing == on) return;
        standing = on;
        growths.forEach((h, v) -> put(Holder.Reference.class, h, "value", v[on ? 1 : 0]));
    }

    static final class Players extends net.minecraft.server.dedicated.DedicatedPlayerList {
        private Players() {
            super(null, null, null);
        }

        @Override
        public void broadcast(Player except, double x, double y, double z, double range, ResourceKey<Level> dimension, net.minecraft.network.protocol.Packet<?> packet) {
        }
    }

    /** A fresh, empty level. */
    static SimLevel level(Env env, long seed) {
        SimLevel l = make(SimLevel.class);
        l.env = env;
        l.events = new IntArrayList();
        l.chunks = new Long2ObjectOpenHashMap<>();
        l.entities = new ArrayList<>();
        l.placedIn = new java.util.IdentityHashMap<>();
        l.time = env.time;
        l.bt = new Ticks<>(l, BTICK);
        l.ft = new Ticks<>(l, FTICK);
        l.rules = new GameRules(FeatureFlags.VANILLA_SET);
        // Without wardens every shrieker shrieks for a player at once.
        l.rules.set(GameRules.SPAWN_WARDENS, false, null);
        for (int i = 0; i < Rules.ALL.size(); i++) if ((env.rules >> i & 1) != 0) l.rules.set(Rules.ALL.get(i), !l.rules.get(Rules.ALL.get(i)), null);
        l.border = new WorldBorder();
        l.dim = registries.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
        l.biome = registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        l.containers = PalettedContainerFactory.create(registries);
        l.src = make(Source.class);
        l.src.level = l;
        l.src.light = make(Light.class);
        l.srv = make(Server.class);
        l.srv.loot = new LootLog(Counts.ALL);
        l.srv.loot.level = l;
        put(MinecraftServer.class, l.srv, "playerList", make(Players.class));
        put(MinecraftServer.class, l.srv, "debugSubscribers", new net.minecraft.util.debug.ServerDebugSubscribers(l.srv));
        put(Level.class, l, "random", new LegacyRandomSource(seed));
        put(Level.class, l, "soundSeedGenerator", new LegacyRandomSource(1L));
        put(Level.class, l, "neighborUpdater", new CollectingNeighborUpdater(l, 1000000));
        put(Level.class, l, "blockEntityTickers", new ArrayList<>());
        put(Level.class, l, "pendingBlockEntityTickers", new ArrayList<>());
        put(Level.class, l, "thread", Thread.currentThread());
        put(Level.class, l, "registryAccess", registries);
        put(Level.class, l, "dimensionTypeRegistration", l.dim);
        put(Level.class, l, "damageSources", new net.minecraft.world.damagesource.DamageSources(registries));
        put(ServerLevel.class, l, "blockEvents", new it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet<>());
        put(ServerLevel.class, l, "blockEventsToReschedule", new ArrayList<>());
        put(ServerLevel.class, l, "server", l.srv);
        put(ServerLevel.class, l, "chunkSource", l.src);
        put(ServerLevel.class, l, "debugSynchronizers", new net.minecraft.util.debug.LevelDebugSynchronizers(l));
        put(ServerLevel.class, l, "players", new ArrayList<>());
        var a = EnvironmentAttributeMap.builder();
        a.set(net.minecraft.world.attribute.EnvironmentAttributes.FAST_LAVA, env.fastLava);
        a.set(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, env.waterEvaporates);
        a.set(net.minecraft.world.attribute.EnvironmentAttributes.NETHER_PORTAL_SPAWNS_PIGLINS, env.piglins);
        a.set(net.minecraft.world.attribute.EnvironmentAttributes.RESPAWN_ANCHOR_WORKS, env.anchors);
        a.set(net.minecraft.world.attribute.EnvironmentAttributes.SUN_ANGLE, env.time % 3600 / 10.0F);
        a.set(net.minecraft.world.attribute.EnvironmentAttributes.CREAKING_ACTIVE, env.creakingActive);
        a.set(net.minecraft.world.attribute.EnvironmentAttributes.EYEBLOSSOM_OPEN,
            env.eyeblossom == 0 ? net.minecraft.util.TriState.FALSE : env.eyeblossom == 1 ? net.minecraft.util.TriState.TRUE : net.minecraft.util.TriState.DEFAULT);
        l.attributes = EnvironmentAttributeSystem.builder().addConstantLayer(a.build()).build();
        return l;
    }

    /** No advancements, no connection, no recipes. */
    static final class Kit {
        static final net.minecraft.world.item.crafting.RecipeManager RECIPES = make(net.minecraft.world.item.crafting.RecipeManager.class);
        static final net.minecraft.server.PlayerAdvancements GOALS = make(net.minecraft.server.PlayerAdvancements.class);
        static final Line LINE = make(Line.class);
        static final net.minecraft.server.ServerScoreboard TEAMS = new net.minecraft.server.ServerScoreboard(null);

        static {
            put(net.minecraft.world.item.crafting.RecipeManager.class, RECIPES, "propertySets", java.util.Map.of());
            put(net.minecraft.server.PlayerAdvancements.class, GOALS, "activeTriggers", new java.util.HashMap<>());
        }
    }

    static final class Line extends net.minecraft.server.network.ServerGamePacketListenerImpl {
        private Line() {
            super(null, null, null, null);
        }

        @Override
        public void send(net.minecraft.network.protocol.Packet<?> p) {
        }

        @Override
        public void send(net.minecraft.network.protocol.Packet<?> p, io.netty.channel.ChannelFutureListener f) {
        }
    }

    /** A server player made without its constructor; `Acts.Hand` gives it hands. */
    static class SimPlayer0 extends net.minecraft.server.level.ServerPlayer {
        SimLevel sim;

        protected SimPlayer0() {
            super(null, null, null, null);
        }

        @Override public ServerLevel level() { return sim; }
    }

    /** Fills in what vanilla's code reads straight from a player's fields. */
    static void ready(SimPlayer0 p, SimLevel l) {
        put(Entity.class, p, "level", l);
        put(Entity.class, p, "type", net.minecraft.world.entity.EntityTypes.PLAYER);
        put(Entity.class, p, "position", new Vec3(8.5, 80, 8.5));
        put(Entity.class, p, "bb", new AABB(8.2, 80, 8.2, 8.8, 81.8, 8.8));
        put(Entity.class, p, "dimensions", net.minecraft.world.entity.EntityTypes.PLAYER.getDimensions());
        put(Entity.class, p, "random", new LegacyRandomSource(1L));
        put(Entity.class, p, "deltaMovement", Vec3.ZERO);
        put(net.minecraft.server.level.ServerPlayer.class, p, "advancements", Kit.GOALS);
        put(net.minecraft.server.level.ServerPlayer.class, p, "connection", Kit.LINE);
        var mode = make(net.minecraft.server.level.ServerPlayerGameMode.class);
        put(net.minecraft.server.level.ServerPlayerGameMode.class, mode, "gameModeForPlayer", net.minecraft.world.level.GameType.SURVIVAL);
        put(net.minecraft.server.level.ServerPlayer.class, p, "gameMode", mode);
        var worn = new net.minecraft.world.entity.EntityEquipment();
        put(net.minecraft.world.entity.LivingEntity.class, p, "equipment", worn);
        put(net.minecraft.world.entity.LivingEntity.class, p, "activeEffects", new java.util.HashMap<>());
        put(Player.class, p, "inventory", new net.minecraft.world.entity.player.Inventory(p, worn));
        put(Player.class, p, "gameProfile", new com.mojang.authlib.GameProfile(new java.util.UUID(0, 0), "Rig"));
        put(Player.class, p, "foodData", new net.minecraft.world.food.FoodData());
        put(Player.class, p, "abilities", new net.minecraft.world.entity.player.Abilities());
    }

    static final class Ctx extends BlockPlaceContext {
        Ctx(Level level, Player player, ItemStack item, BlockHitResult hit) {
            super(level, player, InteractionHand.MAIN_HAND, item, hit);
        }
    }

    private Rig() {
    }
}
