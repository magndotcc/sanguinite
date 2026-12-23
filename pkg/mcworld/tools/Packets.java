// Records `level_chunk_with_light` as vanilla's own classes make it, for tests of what mcworld sends: chunks just
// made, the same chunks saved and loaded again, and those after blocks changed. The terrain comes from Calcite's vanilla
// adapter (MIT), with its features; lighting, saving and the packet are Mojang's classes. It starts no server.
// tools/packets.sh runs it; what it writes never belongs in the repository.
package calcite.rig.vanilla;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTaskDispatcher;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.ticks.LevelChunkTicks;

public final class Packets {
    static final int REACH = 2;

    /** The level, as far as chunks and their packets ask it. */
    static final class Level extends ServerLevel {
        Source source;
        PalettedContainerFactory containers;
        RegistryAccess registries;
        DimensionType type;
        int minY;
        int height;

        private Level() { super(null, null, null, null, null, null, null, false); }
        @Override public DimensionType dimensionType() { return type; }
        @Override public ServerChunkCache getChunkSource() { return source; }
        @Override public PalettedContainerFactory palettedContainerFactory() { return containers; }
        @Override public RegistryAccess registryAccess() { return registries; }
        @Override public int getMinY() { return minY; }
        @Override public int getHeight() { return height; }
    }

    static final class Source extends ServerChunkCache {
        ThreadedLevelLightEngine engine;

        private Source() { super(null, null, null, null, null, null, 0, 0, false, null); }
        @Override public ThreadedLevelLightEngine getLightEngine() { return engine; }
        @Override public void onSectionEmptinessChanged(int x, int y, int z, boolean empty) {}
        @Override public void onLightUpdate(LightLayer layer, SectionPos pos) {}
    }

    /** Takes the light engine's tasks at once, in the order they come. */
    static final class AtOnce extends ChunkTaskDispatcher {
        private AtOnce() { super(null, null); }
        @Override public void submit(Runnable task, long pos, IntSupplier level) { task.run(); }
    }

    static final class Queues extends ChunkMap {
        private Queues() { super(null, null, null, null, null, null, null, null, null, null, 0, false); }
        @Override protected IntSupplier getChunkQueueLevel(long pos) { return () -> 0; }
    }

    @SuppressWarnings("unchecked")
    static <T> T blank(Class<T> type) throws Exception { return (T) FeaturesProbe.allocate(type); }

    static final class World {
        final Map<Long, ChunkAccess> chunks = new HashMap<>();
        final Map<Long, BitSet[]> changed = new HashMap<>();
        final Level level;
        final ThreadedLevelLightEngine engine;

        World(RegistryAccess access, PalettedContainerFactory containers, DimensionType type, int minY, int height) throws Exception {
            level = blank(Level.class);
            level.registries = access;
            level.containers = containers;
            level.type = type;
            level.minY = minY;
            level.height = height;
            level.source = blank(Source.class);
            engine = new ThreadedLevelLightEngine(new LightChunkGetter() {
                @Override public LightChunk getChunkForLighting(int x, int z) { return chunks.get(ChunkPos.pack(x, z)); }
                @Override public BlockGetter getLevel() { return level; }
                @Override public void onLightUpdate(LightLayer layer, SectionPos pos) {
                    int row = pos.y() - (minY >> 4) + 1;
                    if (row < 0 || row > height / 16 + 1) { return; }
                    BitSet[] sets = changed.computeIfAbsent(ChunkPos.pack(pos.x(), pos.z()), k -> new BitSet[] {new BitSet(), new BitSet()});
                    sets[layer == LightLayer.SKY ? 0 : 1].set(row);
                }
            }, blank(Queues.class), type.hasSkyLight(), null, blank(AtOnce.class));
            level.source.engine = engine;
        }

        /** What the light thread does with the tasks it has. */
        void update() throws Exception {
            Field tasks = ThreadedLevelLightEngine.class.getDeclaredField("lightTasks");
            tasks.setAccessible(true);
            Method run = ThreadedLevelLightEngine.class.getDeclaredMethod("runUpdate");
            run.setAccessible(true);
            do { run.invoke(engine); } while (!((List<?>) tasks.get(engine)).isEmpty() || engine.hasLightWork());
        }

        void light(List<ChunkAccess> all, boolean lighted) throws Exception {
            for (ChunkAccess c : all) {
                c.initializeLightSources();
                engine.initializeLight(c, lighted);
            }
            update();
            for (ChunkAccess c : all) { engine.lightChunk(c, lighted); }
            update();
        }
    }

    static byte[] packet(World w, LevelChunk c) throws Exception {
        RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), w.level.registries);
        ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(b, new ClientboundLevelChunkWithLightPacket(c, w.engine, null, null));
        byte[] out = new byte[b.readableBytes()];
        b.readBytes(out);
        // The heightmaps come out of a map ordered by addresses, so each run of vanilla has its own order: here by ID.
        int longs = out[10];
        if (out[8] != 3 || out[9] > 5) { throw new IllegalStateException("not three heightmaps"); }
        int one = 2 + longs * 8;
        byte[] sorted = out.clone();
        List<Integer> at = new ArrayList<>(List.of(9, 9 + one, 9 + 2 * one));
        at.sort((x, y) -> out[x] - out[y]);
        for (int i = 0; i < 3; i++) { System.arraycopy(out, at.get(i), sorted, 9 + i * one, one); }
        return sorted;
    }

    /** The `light_update` for the sections whose light changed since the last one, as `ChunkHolder` sends it. */
    static byte[] update(World w, LevelChunk c) {
        BitSet[] sets = w.changed.getOrDefault(c.getPos().pack(), new BitSet[] {new BitSet(), new BitSet()});
        ByteBuf b = Unpooled.buffer();
        ClientboundLightUpdatePacketData.STREAM_CODEC.encode(b, new ClientboundLightUpdatePacketData(c.getPos(), w.engine, sets[0], sets[1]));
        byte[] out = new byte[b.readableBytes()];
        b.readBytes(out);
        return out;
    }

    static <T> void container(PalettedContainerRO.PackedData<T> data, IdMap<T> ids, DataOutputStream out) throws Exception {
        List<T> entries = data.paletteEntries();
        out.writeShort(entries.size());
        for (T e : entries) { out.writeShort(ids.getId(e)); }
        long[] longs = data.storage().isEmpty() ? new long[0] : data.storage().get().toArray();
        out.writeShort(longs.length);
        for (long l : longs) { out.writeLong(l); }
    }

    static void bytes(byte[] b, DataOutputStream out) throws Exception {
        out.writeInt(b.length);
        out.write(b);
    }

    /** Saves a chunk as `SerializableChunkData.copyOf` does, through NBT, and loads it into another world. */
    static LevelChunk reload(World from, LevelChunk chunk, World to) throws Exception {
        ChunkPos pos = chunk.getPos();
        List<SerializableChunkData.SectionData> sections = new ArrayList<>();
        for (int y = from.engine.getMinLightSection(); y < from.engine.getMaxLightSection(); y++) {
            int i = chunk.getSectionIndexFromSectionY(y);
            boolean has = i >= 0 && i < chunk.getSectionsCount();
            DataLayer block = from.engine.getLayerListener(LightLayer.BLOCK).getDataLayerData(SectionPos.of(pos, y));
            DataLayer sky = from.engine.getLayerListener(LightLayer.SKY).getDataLayerData(SectionPos.of(pos, y));
            block = block != null && !block.isEmpty() ? block.copy() : null;
            sky = sky != null && !sky.isEmpty() ? sky.copy() : null;
            if (has || block != null || sky != null) {
                sections.add(new SerializableChunkData.SectionData(y, has ? chunk.getSection(i).copy() : null, block, sky));
            }
        }
        Map<Heightmap.Types, long[]> maps = new EnumMap<>(Heightmap.Types.class);
        for (var e : chunk.getHeightmaps()) { maps.put(e.getKey(), e.getValue().getRawData().clone()); }
        SerializableChunkData data = new SerializableChunkData(
                from.level.containers, pos, chunk.getMinSectionY(), 0L, 0L, ChunkStatus.FULL, null, null, UpgradeData.EMPTY, maps,
                chunk.getTicksForSerialization(0L), chunk.getPostProcessing(), true, sections, null, List.of(), List.of(), new CompoundTag());
        SerializableChunkData read = SerializableChunkData.parse(to.level, to.level.containers, data.write());
        LevelChunkSection[] all = new LevelChunkSection[to.level.getSectionsCount()];
        to.engine.retainData(pos, true);
        for (var s : read.sectionData()) {
            if (s.chunkSection() != null) { all[to.level.getSectionIndexFromSectionY(s.y())] = s.chunkSection(); }
            if (s.blockLight() != null) { to.engine.queueSectionData(LightLayer.BLOCK, SectionPos.of(pos, s.y()), s.blockLight()); }
            if (s.skyLight() != null && to.level.type.hasSkyLight()) { to.engine.queueSectionData(LightLayer.SKY, SectionPos.of(pos, s.y()), s.skyLight()); }
        }
        LevelChunk c = new LevelChunk(to.level, pos, UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, all, null, null);
        read.heightmaps().forEach(c::setHeightmap);
        c.setLightCorrect(true);
        return c;
    }

    static void clear(ChunkAccess c, String field) throws Exception {
        Field f = ChunkAccess.class.getDeclaredField(field);
        f.setAccessible(true);
        ((Map<?, ?>) f.get(c)).clear();
    }

    static List<ProtoChunk> noise(RegistryAccess.Frozen access, PalettedContainerFactory containers, String dimension, long seed, int cx, int cz,
            LevelHeightAccessor heights) throws Exception {
        String source = dimension.equals("end") ? "{\"type\":\"minecraft:the_end\"}"
                : "{\"type\":\"minecraft:multi_noise\",\"preset\":\"minecraft:" + dimension + "\"}";
        Identifier id = Identifier.withDefaultNamespace(dimension);
        Holder<NoiseGeneratorSettings> settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, id));
        BiomeSource biomes = BiomeSource.CODEC.parse(access.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(source)).getOrThrow();
        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(biomes, settings);
        RandomState state = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), seed, settings.value());
        Method terrain = null;
        Method region = null;
        for (Method m : FeaturesProbe.class.getDeclaredMethods()) {
            if (m.getName().equals("terrain")) { terrain = m; }
            if (m.getName().equals("region")) { region = m; }
        }
        terrain.setAccessible(true);
        region.setAccessible(true);
        Class<?> levelClass = Class.forName("calcite.rig.vanilla.FeaturesProbe$Level");
        Class<?> sourceClass = Class.forName("calcite.rig.vanilla.FeaturesProbe$Source");
        Object fake = FeaturesProbe.allocate(levelClass);
        Object chunkSource = FeaturesProbe.allocate(sourceClass);
        put(sourceClass, chunkSource, "state", state);
        put(sourceClass, chunkSource, "generator", generator);
        put(levelClass, fake, "source", chunkSource);
        put(levelClass, fake, "type", FeaturesProbe.dimensionType(access, id));
        put(levelClass, fake, "key", dimension.equals("nether") ? net.minecraft.world.level.Level.NETHER
                : dimension.equals("end") ? net.minecraft.world.level.Level.END : net.minecraft.world.level.Level.OVERWORLD);
        put(levelClass, fake, "registries", access);
        put(levelClass, fake, "seed", seed);
        put(levelClass, fake, "minY", heights.getMinY());
        put(levelClass, fake, "height", heights.getHeight());
        put(levelClass, fake, "seaLevel", generator.getSeaLevel());
        put(levelClass, fake, "poi", new ArrayList<int[]>());
        Class<?> templatesClass = Class.forName("calcite.rig.vanilla.FeaturesProbe$Templates");
        Object templates = FeaturesProbe.allocate(templatesClass);
        put(templatesClass, templates, "loaded", new HashMap<>());
        put(templatesClass, templates, "blocks", access.lookupOrThrow(Registries.BLOCK));
        Object server = FeaturesProbe.allocate(net.minecraft.server.dedicated.DedicatedServer.class);
        put(net.minecraft.server.MinecraftServer.class, server, "structureTemplateManager", templates);
        put(levelClass, fake, "server", server);
        BlockGetter nothing = (BlockGetter) fake;
        put(levelClass, fake, "light", new net.minecraft.world.level.lighting.LevelLightEngine(new LightChunkGetter() {
            @Override public LightChunk getChunkForLighting(int x, int z) { return null; }
            @Override public BlockGetter getLevel() { return nothing; }
        }, true, !dimension.equals("nether")));
        Map<Long, ProtoChunk> world = new HashMap<>();
        for (int x = cx - 1; x <= cx + 1; x++) {
            for (int z = cz - 1; z <= cz + 1; z++) {
                Object chunks = terrain.invoke(null, generator, settings.value(), state, biomes, heights, containers, x, z, new HashMap<>(), world);
                var r = (net.minecraft.server.level.WorldGenRegion) region.invoke(null, fake, chunks, state, seed, heights, containers, x, z, null);
                StructureManager structures = new StructureManager(r, new WorldOptions(seed, false, false), null);
                put(levelClass, fake, "structures", structures);
                generator.applyBiomeDecoration(r, world.get(ChunkPos.pack(x, z)), structures);
            }
        }
        List<ProtoChunk> out = new ArrayList<>();
        for (int x = cx - REACH; x <= cx + REACH; x++) {
            for (int z = cz - REACH; z <= cz + REACH; z++) { out.add(world.get(ChunkPos.pack(x, z))); }
        }
        return out;
    }

    static void put(Class<?> type, Object owner, String name, Object value) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        f.set(owner, value);
    }

    /** The default flat world: `FlatLevelSource.buildTerrain`'s order of blocks, and one biome. */
    static List<ProtoChunk> flat(RegistryAccess access, PalettedContainerFactory containers, int cx, int cz, LevelHeightAccessor heights) {
        Holder<Biome> plains = access.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        BlockState[] layers = {Blocks.BEDROCK.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Blocks.GRASS_BLOCK.defaultBlockState()};
        List<ProtoChunk> out = new ArrayList<>();
        for (int x = cx - REACH; x <= cx + REACH; x++) {
            for (int z = cz - REACH; z <= cz + REACH; z++) {
                ProtoChunk c = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, heights, containers, null);
                // As `ChunkGenerator.createBiomes`, after `createNoiseBiomes` of one biome.
                c.fillBiomes(new net.minecraft.world.level.biome.CachedChunkBiomeResolver(c, (qx, qy, qz) -> plains, 0L));
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                for (int y = 0; y < layers.length; y++) {
                    for (int bx = 0; bx < 16; bx++) {
                        for (int bz = 0; bz < 16; bz++) { c.setBlockState(p.set(bx, heights.getMinY() + y, bz), layers[y]); }
                    }
                }
                Heightmap.primeHeightmaps(c, ChunkStatus.FINAL_HEIGHTMAPS);
                out.add(c);
            }
        }
        return out;
    }

    static final class Changes {
        static final Block[] ALL = {
            Blocks.AIR, Blocks.AIR, Blocks.AIR, Blocks.STONE, Blocks.TORCH, Blocks.GLOWSTONE, Blocks.WATER, Blocks.OAK_LEAVES, Blocks.OAK_SLAB, Blocks.GLASS,
            Blocks.LAVA, Blocks.GRANITE, Blocks.DIORITE, Blocks.SPONGE, Blocks.TINTED_GLASS, Blocks.OAK_PLANKS, Blocks.SEA_LANTERN, Blocks.DIRT,
        };
    }

    static void one(RegistryAccess.Frozen access, String kind, long seed, int cx, int cz, DataOutputStream out) throws Exception {
        PalettedContainerFactory containers = PalettedContainerFactory.create(access);
        boolean flat = kind.equals("flat");
        String dimension = flat ? "overworld" : kind;
        DimensionType type = FeaturesProbe.dimensionType(access, Identifier.withDefaultNamespace(dimension));
        LevelHeightAccessor heights = LevelHeightAccessor.create(type.minY(), type.height());
        List<ProtoChunk> protos = flat ? flat(access, containers, cx, cz, heights) : noise(access, containers, dimension, seed, cx, cz, heights);
        IdMap<Holder<Biome>> biomeIds = access.lookupOrThrow(Registries.BIOME).asHolderIdMap();
        out.writeByte(flat ? 0 : dimension.equals("overworld") ? 1 : dimension.equals("nether") ? 2 : 3);
        out.writeInt(heights.getMinY());
        out.writeInt(heights.getSectionsCount());
        out.writeByte(type.hasSkyLight() ? 1 : 0);
        out.writeInt(biomeIds.size());
        World made = new World(access, containers, type, heights.getMinY(), heights.getHeight());
        for (ProtoChunk c : protos) {
            // Block entities have contents of their own, which are not what this is about.
            clear(c, "blockEntities");
            clear(c, "pendingBlockEntities");
            made.chunks.put(c.getPos().pack(), c);
            out.writeInt(c.getPos().x());
            out.writeInt(c.getPos().z());
            for (LevelChunkSection s : c.getSections()) {
                container(s.getStates().pack(containers.blockStatesStrategy()), Block.BLOCK_STATE_REGISTRY, out);
                container(s.getBiomes().pack(containers.biomeStrategy()), biomeIds, out);
            }
        }
        made.light(new ArrayList<>(protos), false);
        List<LevelChunk> full = new ArrayList<>();
        for (ProtoChunk c : protos) {
            LevelChunk l = new LevelChunk(made.level, c, null);
            made.chunks.put(c.getPos().pack(), l);
            full.add(l);
        }
        inner(made, full, cx, cz, out);

        World again = new World(access, containers, type, heights.getMinY(), heights.getHeight());
        List<LevelChunk> loaded = new ArrayList<>();
        for (LevelChunk c : full) {
            LevelChunk l = reload(made, c, again);
            again.chunks.put(c.getPos().pack(), l);
            loaded.add(l);
        }
        again.light(new ArrayList<>(loaded), true);
        inner(again, loaded, cx, cz, out);

        // Blocks change in and around the surface, in the ground and in the air above it.
        Random random = new Random(seed * 31 + cx * 7L + cz);
        for (int round = 0; round < 3; round++) {
            int count = round == 0 ? 1 : 300;
            out.writeInt(count);
            again.changed.clear();
            for (int i = 0; i < count; i++) {
                int x = (cx - 1) * 16 + random.nextInt(48);
                int z = (cz - 1) * 16 + random.nextInt(48);
                LevelChunk c = (LevelChunk) again.chunks.get(ChunkPos.pack(x >> 4, z >> 4));
                int top = c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                int y = switch (random.nextInt(4)) {
                    case 0 -> heights.getMinY() + random.nextInt(heights.getHeight());
                    case 1 -> top + 1 + random.nextInt(24);
                    default -> top + 2 - random.nextInt(6);
                };
                y = Math.clamp(y, heights.getMinY(), heights.getMaxY());
                BlockState state = Changes.ALL[random.nextInt(Changes.ALL.length)].defaultBlockState();
                out.writeInt(x);
                out.writeInt(y);
                out.writeInt(z);
                out.writeInt(Block.getId(state));
                c.setBlockState(new BlockPos(x, y, z), state, 2 | 16 | 256 | 512);
            }
            again.update();
            inner(again, loaded, cx, cz, out);
            for (LevelChunk c : loaded) {
                if (Math.abs(c.getPos().x() - cx) <= 1 && Math.abs(c.getPos().z() - cz) <= 1) { bytes(update(again, c), out); }
            }
        }
    }

    static void inner(World w, List<LevelChunk> all, int cx, int cz, DataOutputStream out) throws Exception {
        for (LevelChunk c : all) {
            if (Math.abs(c.getPos().x() - cx) <= 1 && Math.abs(c.getPos().z() - cz) <= 1) { bytes(packet(w, c), out); }
        }
    }

    /** What light, heightmaps and counts ask of each block state. */
    static void tables(Path path) throws Exception {
        int n = Block.BLOCK_STATE_REGISTRY.size();
        byte[] all = new byte[n * 5];
        for (int i = 0; i < n; i++) {
            BlockState s = Block.stateById(i);
            all[i] = (byte) s.getLightDampening();
            all[n + i] = (byte) s.getLightEmission();
            int flags = 0;
            // mcworld's `HM_*` bits.
            Heightmap.Types[] maps = {Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES};
            for (int m = 0; m < 4; m++) { if (maps[m].isOpaque().test(s)) { flags |= 1 << m; } }
            all[2 * n + i] = (byte) flags;
            all[3 * n + i] = (byte) (s.getFluidState().isEmpty() ? 0 : 1);
            all[4 * n + i] = (byte) (s.isAir() ? 1 : 0);
        }
        Files.write(path, all);
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        Files.createDirectories(dir);
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        RegistryAccess.Frozen access = RegistriesProbe.access();
        tables(dir.resolve("packet_tables.bin"));
        for (int a = 1; a < args.length; a++) {
            String[] c = args[a].split(",");
            Path to = dir.resolve("packets_" + c[0] + ".bin");
            Path part = dir.resolve("packets_" + c[0] + ".part");
            Throwable[] thrown = new Throwable[1];
            // A parameter list's search starts from the thread's last result, so each case has its own.
            Thread t = new Thread(null, () -> {
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(part)))) {
                    one(access, c[1], Long.parseLong(c[2]), Integer.parseInt(c[3]), Integer.parseInt(c[4]), out);
                } catch (Throwable e) {
                    thrown[0] = e;
                }
            }, "case", 64 << 20);
            t.start();
            t.join();
            if (thrown[0] != null) {
                thrown[0].printStackTrace();
                System.exit(1);
            }
            Files.move(part, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            System.err.println(c[0] + " " + Files.size(to));
        }
        System.exit(0);
    }
}
