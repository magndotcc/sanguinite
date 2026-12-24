// A level without a server that ticks vanilla's own block entities in real chunks and writes down what they do.
// Blocks are only put where they are asked for: neighbours are not updated, that is not this package's work.
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.attribute.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.flag.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.*;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.*;

class TickLevel extends ServerLevel {
    static final sun.misc.Unsafe U;
    static {
        try {
            Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            U = (sun.misc.Unsafe) f.get(null);
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    static <T> T make(Class<T> c) {
        try {
            return c.cast(U.allocateInstance(c));
        } catch (InstantiationException e) {
            throw new RuntimeException(e);
        }
    }

    static void put(Class<?> owner, Object o, String name, Object value) {
        try {
            Field f = owner.getDeclaredField(name);
            U.putObject(o, U.objectFieldOffset(f), value);
        } catch (Exception e) {
            throw new RuntimeException(owner + "." + name, e);
        }
    }

    static final class Server extends DedicatedServer {
        private Server() { super(null, null, null, null, null, null, null, null, null, null); }
        @Override public ReloadableServerRegistries.Holder reloadableRegistries() {
            if (tables == null) return new ReloadableServerRegistries.Holder(Vanilla.reloadable);
            return new ReloadableServerRegistries.Holder(Vanilla.reloadable) {
                @Override public net.minecraft.world.level.storage.loot.LootTable getLootTable(ResourceKey<net.minecraft.world.level.storage.loot.LootTable> id) { return tables.apply(id.identifier().toString()); }
            };
        }
        @Override public void execute(Runnable r) { }
        @Override public net.minecraft.util.debug.ServerDebugSubscribers debugSubscribers() { return make(Nobody.class); }
        @Override public net.minecraft.network.PacketProcessor packetProcessor() { return new net.minecraft.network.PacketProcessor(Thread.currentThread()); }
        @Override public net.minecraft.commands.Commands getCommands() { return make(EditLevel.Runs.class); }
        @Override public net.minecraft.util.RandomSource getRandomSequence(Identifier key) { return new LegacyRandomSource(42); }
    }

    static final class Nobody extends net.minecraft.util.debug.ServerDebugSubscribers {
        private Nobody() { super(null); }
        @Override public boolean hasAnySubscriberFor(net.minecraft.util.debug.DebugSubscription<?> s) { return false; }
    }

    static final class Light extends ThreadedLevelLightEngine {
        private Light() { super(null, null, false, null, null); }
        @Override public void checkBlock(BlockPos pos) { }
        @Override public void updateSectionStatus(SectionPos pos, boolean empty) { }
    }

    static final class Source extends ServerChunkCache {
        private Source() { super(null, null, null, null, null, null, 0, 0, false, null); }
        @Override public ThreadedLevelLightEngine getLightEngine() { return make(Light.class); }
        @Override public void onSectionEmptinessChanged(int x, int y, int z, boolean empty) { }
        @Override public void blockChanged(BlockPos pos) { }
        @Override public boolean hasChunk(int x, int z) { return true; }
        @Override public ChunkGenerator getGenerator() { return null; }
        /** Only asked whether there is one. */
        @Override public LevelChunk getChunkNow(int x, int z) { return ANY; }
        static final LevelChunk ANY = make(LevelChunk.class);
    }

    static final class Chunk extends LevelChunk {
        Chunk(TickLevel level, ChunkPos pos) {
            super(level, pos);
            setLoaded(true);
        }
        @Override public FullChunkStatus getFullStatus() { return FullChunkStatus.ENTITY_TICKING; }
    }

    static final net.minecraft.world.TickRateManager TICKING = new net.minecraft.world.TickRateManager();

    Map<Long, LevelChunk> chunks;
    List<Entity> entities;
    List<String> events;
    TreeSet<BlockPos> changed;
    long time;
    Source source;
    Server srv;
    GameRules rules;
    Holder<DimensionType> dim;
    PalettedContainerFactory containers;
    Difficulty difficulty;
    int nextId;

    /** Whether neighbours, comparators and scheduled ticks work as in a running level. */
    boolean whole;

    /** Loot tables made up for a fixture, instead of vanilla's. */
    static java.util.function.Function<String, net.minecraft.world.level.storage.loot.LootTable> tables;

    TickLevel() { super(null, null, null, null, null, null, null, false); }

    static TickLevel create(long seed, long time) { return create(TickLevel.class, seed, time); }

    static <T extends TickLevel> T create(Class<T> c, long seed, long time) {
        T l = make(c);
        l.chunks = new HashMap<>();
        l.entities = new ArrayList<>();
        l.events = new ArrayList<>();
        l.changed = new TreeSet<>();
        l.time = time;
        l.source = make(Source.class);
        l.srv = make(Server.class);
        l.rules = new GameRules(FeatureFlags.VANILLA_SET);
        l.dim = Vanilla.access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
        l.containers = PalettedContainerFactory.create(Vanilla.access);
        l.difficulty = Difficulty.NORMAL;
        put(Level.class, l, "random", new LegacyRandomSource(seed));
        put(Level.class, l, "soundSeedGenerator", new LegacyRandomSource(1L));
        put(Level.class, l, "blockEntityTickers", new ArrayList<>());
        put(Level.class, l, "pendingBlockEntityTickers", new ArrayList<>());
        put(Level.class, l, "thread", Thread.currentThread());
        put(Level.class, l, "registryAccess", Vanilla.access);
        put(Level.class, l, "dimensionTypeRegistration", l.dim);
        put(Level.class, l, "damageSources", new net.minecraft.world.damagesource.DamageSources(Vanilla.access));
        put(ServerLevel.class, l, "server", l.srv);
        put(ServerLevel.class, l, "chunkSource", l.source);
        put(ServerLevel.class, l, "debugSynchronizers", new net.minecraft.util.debug.LevelDebugSynchronizers(l));
        put(ServerLevel.class, l, "players", new ArrayList<>());
        return l;
    }

    static String at(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }

    void log(String s) { events.add(s); }

    /** Puts a block, and its block entity, and tells nobody. */
    void place(BlockPos pos, BlockState state) { getChunk(pos.getX() >> 4, pos.getZ() >> 4).setBlockState(pos, state, 2 | 16 | 256 | 512); }

    @Override public boolean setBlock(BlockPos pos, BlockState state, int flags, int limit) {
        if (whole) return super.setBlock(pos, state, flags, limit);
        if (getBlockState(pos) == state) return false;
        log("b " + at(pos) + " " + Block.getId(state) + " " + flags);
        place(pos, state);
        return true;
    }
    @Override public LevelChunk getChunk(int x, int z) { return chunks.computeIfAbsent(ChunkPos.pack(x, z), k -> {
        Chunk c = new Chunk(this, new ChunkPos(x, z));
        if (whole) c.registerTickContainerInLevel(this);
        return c;
    }); }
    @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) { return getChunk(x, z); }
    @Override public boolean hasChunk(int x, int z) { return true; }
    @Override public boolean isLoaded(BlockPos p) { return true; }
    @Override public long getGameTime() { return time; }
    @Override public ServerChunkCache getChunkSource() { return source; }
    @Override public MinecraftServer getServer() { return srv; }
    @Override public GameRules getGameRules() { return rules; }
    @Override public DimensionType dimensionType() { return dim.value(); }
    @Override public Holder<DimensionType> dimensionTypeRegistration() { return dim; }
    @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
    @Override public PalettedContainerFactory palettedContainerFactory() { return containers; }
    @Override public RegistryAccess registryAccess() { return Vanilla.access; }
    @Override public FeatureFlagSet enabledFeatures() { return FeatureFlags.VANILLA_SET; }
    @Override public RecipeManager recipeAccess() { return Vanilla.recipes; }
    @Override public Difficulty getDifficulty() { return difficulty; }
    @Override public boolean isPositionEntityTicking(BlockPos pos) { return true; }
    @Override public boolean shouldTickBlocksAt(long pos) { return true; }
    @Override public boolean shouldTickBlocksAt(BlockPos pos) { return true; }
    @Override public boolean areEntitiesLoaded(long k) { return true; }
    @Override public void updatePOIOnBlockStateChange(BlockPos pos, BlockState a, BlockState b) { }
    @Override public int getNextEntityId() { return ++nextId; }
    @Override public net.minecraft.world.TickRateManager tickRateManager() { return TICKING; }
    static final net.minecraft.world.level.border.WorldBorder BORDER = new net.minecraft.world.level.border.WorldBorder();
    @Override public net.minecraft.world.level.border.WorldBorder getWorldBorder() { return BORDER; }

    @Override public void blockEntityChanged(BlockPos pos) { changed.add(pos.immutable()); }
    @Override public void updateNeighbourForOutputSignal(BlockPos pos, Block block) { if (whole) super.updateNeighbourForOutputSignal(pos, block); }
    @Override public void sendBlockUpdated(BlockPos pos, BlockState old, BlockState current, int flags) { log("s " + at(pos)); }
    @Override public void updateNeighborsAt(BlockPos pos, Block block) { if (whole) super.updateNeighborsAt(pos, block); else log("u " + at(pos) + " " + BuiltInRegistries.BLOCK.getId(block)); }
    @Override public void updateNeighborsAt(BlockPos pos, Block block, net.minecraft.world.level.redstone.Orientation way) { if (whole) super.updateNeighborsAt(pos, block, way); else updateNeighborsAt(pos, block); }
    @Override public void scheduleTick(BlockPos pos, Block block, int delay) { if (whole) super.scheduleTick(pos, block, delay); else log("t " + at(pos) + " " + BuiltInRegistries.BLOCK.getId(block) + " " + delay); }
    @Override public void blockEvent(BlockPos pos, Block block, int a, int b) { log("v " + at(pos) + " " + BuiltInRegistries.BLOCK.getId(block) + " " + a + " " + b); }
    @Override public void levelEvent(Entity from, int type, BlockPos pos, int data) { log("l " + type + " " + at(pos) + " " + data); }
    @Override public void globalLevelEvent(int type, BlockPos pos, int data) { log("l " + type + " " + at(pos) + " " + data); }
    @Override public void gameEvent(Holder<GameEvent> e, Vec3 p, GameEvent.Context c) {
        log("g " + e.unwrapKey().get().identifier().getPath() + " " + p.x + " " + p.y + " " + p.z + " " + (c.affectedState() == null ? -1 : Block.getId(c.affectedState())));
    }
    @Override public void playSeededSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
        log("o " + sound.value().location().getPath() + " " + x + " " + y + " " + z + " " + volume + " " + pitch);
    }
    @Override public <T extends ParticleOptions> int sendParticles(T p, double x, double y, double z, int n, double a, double b, double c, double s) {
        log("p " + BuiltInRegistries.PARTICLE_TYPE.getKey(p.getType()).getPath() + " " + x + " " + y + " " + z + " " + n + " " + a + " " + b + " " + c + " " + s);
        return 1;
    }
    @Override public boolean addFreshEntity(Entity e) {
        if (e instanceof ItemEntity i) {
            Vec3 m = i.getDeltaMovement();
            // An item told no motion hops by random numbers of its own.
            if (m.y == 0.2 && Math.abs(m.x) <= 0.1 && Math.abs(m.z) <= 0.1) {
                log("j " + i.getX() + " " + i.getY() + " " + i.getZ() + " " + snbt(i.getItem()));
                return true;
            }
            log("i " + i.getX() + " " + i.getY() + " " + i.getZ() + " " + m.x + " " + m.y + " " + m.z + " " + snbt(i.getItem()));
        } else {
            log("e " + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath());
        }
        return true;
    }

    static String snbt(ItemStack s) {
        if (s.isEmpty()) return "{}";
        return ItemStack.CODEC.encodeStart(Vanilla.access.createSerializationContext(NbtOps.INSTANCE), s).getOrThrow().toString();
    }

    @Override public List<Entity> getEntities(Entity except, AABB bb, Predicate<? super Entity> selector) {
        List<Entity> out = new ArrayList<>();
        for (Entity e : entities) if (e != except && !e.isRemoved() && e.getBoundingBox().intersects(bb) && selector.test(e)) out.add(e);
        return out;
    }
    @Override public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB bb, Predicate<? super T> selector) {
        List<T> out = new ArrayList<>();
        for (Entity e : entities) {
            T t = type.tryCast(e);
            if (t != null && !e.isRemoved() && e.getBoundingBox().intersects(bb) && selector.test(t)) out.add(t);
        }
        return out;
    }

    /** From now on as in a running level: `tickWhole`. */
    void wake() {
        whole = true;
        put(Level.class, this, "neighborUpdater", new net.minecraft.world.level.redstone.CollectingNeighborUpdater(this, 1000000));
        put(ServerLevel.class, this, "blockTicks", new net.minecraft.world.ticks.LevelTicks<Block>(p -> true));
        put(ServerLevel.class, this, "fluidTicks", new net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid>(p -> true));
    }

    /** The parts of `ServerLevel.tick` that hoppers depend on, in its order: scheduled ticks, entities, block entities. */
    void tickWhole() {
        time++;
        getBlockTicks().tick(time, 65536, (pos, type) -> {
            BlockState state = getBlockState(pos);
            if (state.is(type)) state.tick(this, pos, getRandom());
        });
        for (Entity e : List.copyOf(entities)) if (!e.isRemoved()) {
            e.setOldPosAndRot();
            e.tickCount++;
            e.tick();
        }
        entities.removeIf(Entity::isRemoved);
        tickBlockEntities();
    }

    /** One game tick of the block entities. */
    void tick() {
        time++;
        tickBlockEntities();
    }
}
