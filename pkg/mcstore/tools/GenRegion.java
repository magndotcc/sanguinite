// Ported from Calcite (MIT): its vanilla adapter's probes, changed to write whole regions and NBT for mcstore's tests.
package calcite.rig.vanilla;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.IdentifierException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.Difficulty;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.ticks.ProtoChunkTicks;
import net.minecraft.world.ticks.SavedTick;

/**
 * `features`: chunks decorated as {@code ChunkGenerator.applyBiomeDecoration} decorates them in
 * 26.4, or one placed feature placed, in a {@code WorldGenRegion} over chunks the probe makes
 * (rig/PROTOCOL.md).
 *
 * <p>For an op at a chunk, the 5×5 chunks around it get their biomes as {@code createBiomes}
 * gives them, and the 3×3 around it their terrain, each as the `carvers` probe makes its chunk,
 * with the settings' own rule and its biomes' carvers, and are marked done with {@code terrain}.
 * The region is vanilla's own class, made field by field as its constructor would make it for
 * the {@code features} step, since its constructor wants holders the probe doesn't have: its
 * cache holds those chunks and, out to 8 away, empty chunks marked done with
 * {@code structure_starts}, as a server holds them. Its level is a stand-in for a
 * {@code ServerLevel}, made without its constructor, that notes the point-of-interest changes
 * the region tells it of. Structures don't generate: the probe's structure manager says so.
 *
 * <p>A `structured` op decorates with structures. The chunks out to 9 around get their starts, as
 * the `structures` probe's `bearded` op makes them, and each of the 3×3 its references and its
 * terrain filled with their beardifier. The region's chunks are given those starts, and the 3×3
 * their references, and the structure manager says structures generate. Entities of the types
 * Calcite makes whole are written whole, their attributes in order of their IDs (CAL-87); the
 * rest only as their type, position and rotation.
 */
final class GenRegion {
    private static final long MAX_CHUNKS = 64;
    private static final Heightmap.Types[] FINAL = {
        Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
    };

    /** The types of entity a `structured` op writes whole, as Calcite makes them (CAL-87, CAL-270, CAL-200, CAL-201, CAL-318), not a drowned, whose attribute bonuses `Zombie.handleAttributes` draws from its own random. */
    private static final Set<String> WHOLE = Set.of("minecraft:witch", "minecraft:villager", "minecraft:zombie_villager", "minecraft:cow", "minecraft:pig", "minecraft:sheep", "minecraft:chicken", "minecraft:horse", "minecraft:donkey", "minecraft:chest_minecart", "minecraft:item_frame", "minecraft:elder_guardian", "minecraft:evoker", "minecraft:vindicator", "minecraft:shulker", "minecraft:iron_golem", "minecraft:cat", "minecraft:piglin", "minecraft:piglin_brute", "minecraft:hoglin", "minecraft:allay");

    /** A saved list of attributes in order of their IDs, as the attribute map keeps no order two runs share. */
    private static net.minecraft.nbt.ListTag sortedAttributes(net.minecraft.nbt.ListTag list) {
        List<CompoundTag> entries = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            entries.add(list.getCompoundOrEmpty(i));
        }
        entries.sort(Comparator.comparing((CompoundTag a) -> a.getStringOr("id", "")));
        net.minecraft.nbt.ListTag out = new net.minecraft.nbt.ListTag();
        out.addAll(entries);
        return out;
    }

    /** The level, as far as the region and features ask it. */
    private static final class Level extends ServerLevel {
        Source source;
        DimensionType type;
        RegistryAccess registries;
        int minY;
        int height;
        int seaLevel;
        List<int[]> poi;
        LevelLightEngine light;
        MinecraftServer server;
        long seed;
        StructureManager structures;
        EnvironmentAttributeSystem attributes;
        ResourceKey<net.minecraft.world.level.Level> key;

        // Never run: the level is made with `Unsafe.allocateInstance`.
        private Level() {
            super(null, null, null, null, null, null, null, false);
        }

        @Override
        public DimensionType dimensionType() {
            return type;
        }

        // The level's key, which a piglin brute's home remembers it by (CAL-318).
        @Override
        public ResourceKey<net.minecraft.world.level.Level> dimension() {
            return key;
        }

        @Override
        public ServerChunkCache getChunkSource() {
            return source;
        }

        // An entity's network ID, which a feature's entity is made with and which isn't saved.
        @Override
        public int getNextEntityId() {
            return 1;
        }

        // A sound, which plays to the players near and to nothing saved, and here to none, as the
        // level has none: the one an End city's item frame plays as its elytra goes in (CAL-270).
        @Override
        public void playSound(net.minecraft.world.entity.Entity except, double x, double y, double z, net.minecraft.sounds.SoundEvent sound, net.minecraft.sounds.SoundSource source, float volume, float pitch) {
        }

        @Override
        public void playSound(net.minecraft.world.entity.Entity except, double x, double y, double z, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, net.minecraft.sounds.SoundSource source, float volume, float pitch) {
        }

        @Override
        public RegistryAccess registryAccess() {
            return registries;
        }

        @Override
        public MinecraftServer getServer() {
            return server;
        }

        @Override
        public FeatureFlagSet enabledFeatures() {
            return FeatureFlags.DEFAULT_FLAGS;
        }

        @Override
        public int getMinY() {
            return minY;
        }

        @Override
        public int getHeight() {
            return height;
        }

        @Override
        public int getSeaLevel() {
            return seaLevel;
        }

        // The level's data, as the region's: what a structure's mob asks as it's made.
        @Override
        public LevelData getLevelData() {
            return DATA;
        }

        // The world's seed, which a capped processor seeds its random from.
        @Override
        public long getSeed() {
            return seed;
        }

        // The decoration's structure manager, over the region's chunks, which are those of the
        // chunk being decorated and around it: where a cat asks whether it's in a swamp hut.
        @Override
        public StructureManager structureManager() {
            return structures;
        }

        // The region's attributes, the dimension's and its biomes': what a villager's schedule
        // reads as it's made.
        @Override
        public EnvironmentAttributeSystem environmentAttributes() {
            return attributes;
        }

        // A new world's clock, at 0 with a full moon: what a structure's mob's difficulty reads.
        @Override
        public long getOverworldClockTime() {
            return 0L;
        }

        @Override
        public float getMoonBrightness(BlockPos pos) {
            return DimensionType.MOON_BRIGHTNESS_PER_PHASE[0];
        }

        /**
         * A light engine with no sections, as the server's is for chunks not yet lit: the sky
         * light is 15 wherever the dimension has one, and the block light 0.
         */
        @Override
        public LevelLightEngine getLightEngine() {
            return light;
        }

        @Override
        public void updatePOIOnBlockStateChange(BlockPos pos, BlockState oldState, BlockState newState) {
            Optional<Holder<PoiType>> oldType = PoiTypes.forState(oldState);
            Optional<Holder<PoiType>> newType = PoiTypes.forState(newState);
            if (!oldType.equals(newType)) {
                poi.add(new int[] {pos.getX(), pos.getY(), pos.getZ(), poiId(oldType), poiId(newType)});
            }
        }

        private static int poiId(Optional<Holder<PoiType>> type) {
            return type.map(t -> BuiltInRegistries.POINT_OF_INTEREST_TYPE.getId(t.value())).orElse(-1);
        }
    }

    /** The chunk source, for the random state and the generator. */
    private static final class Source extends ServerChunkCache {
        RandomState state;
        ChunkGenerator generator;

        // Never run, as the level's.
        private Source() {
            super(null, null, null, null, null, null, 0, 0, false, null);
        }

        @Override
        public RandomState randomState() {
            return state;
        }

        @Override
        public ChunkGenerator getGenerator() {
            return generator;
        }
    }

    /**
     * The server's structure templates, as its {@code StructureTemplateManager} loads them from
     * the vanilla data pack: {@code data/<namespace>/structure/<path>.nbt} read with
     * {@code NbtIo.readCompressed}, upgraded from its data version and loaded with the block
     * registry. One that isn't there is an empty template, as {@code getOrCreate} makes it.
     */
    static final class TemplatesX extends StructureTemplateManager {
        Map<Identifier, Optional<StructureTemplate>> loaded;
        HolderGetter<Block> blocks;

        // Never run, as the level's.
        private TemplatesX() {
            super(null, null, null, null);
        }

        @Override
        public StructureTemplate getOrEmpty(Identifier id) {
            return get(id).orElse(StructureTemplate.EMPTY);
        }

        @Override
        public Optional<StructureTemplate> get(Identifier id) {
            return loaded.computeIfAbsent(id, this::load);
        }

        private Optional<StructureTemplate> load(Identifier id) {
            String path = "data/" + id.getNamespace() + "/structure/" + id.getPath() + ".nbt";
            try (InputStream in = GenRegion.class.getClassLoader().getResourceAsStream(path)) {
                if (in == null) {
                    return Optional.empty();
                }
                CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                int version = NbtUtils.getDataVersion(tag, 500);
                StructureTemplate template = StructureTemplate.load(
                        blocks, DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), tag, version));
                return Optional.of(template);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    public static void main(String[] argv) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        long seed = Long.parseLong(argv[0]);
        Identifier id = Identifier.parse(argv[1]);
        int rx = Integer.parseInt(argv[2]), rz = Integer.parseInt(argv[3]);
        java.nio.file.Path outDir = java.nio.file.Path.of(argv[4]);
        String tagName = argv[5];
        java.nio.file.Files.createDirectories(outDir);
        RegistryAccess.Frozen access = RegistriesProbe.access();
        RegistryOps<JsonElement> ops = access.createSerializationContext(JsonOps.INSTANCE);
        try (var names = new java.io.PrintWriter(outDir.resolve("names.txt").toFile(), "UTF-8")) {
            names.println("states " + Block.BLOCK_STATE_REGISTRY.size());
            for (BlockState st : Block.BLOCK_STATE_REGISTRY) {
                String s = st.toString();
                int close = s.indexOf('}');
                names.println(s.substring(s.indexOf('{') + 1, close) + s.substring(close + 1));
            }
            var br = access.lookupOrThrow(Registries.BIOME);
            names.println("biomes " + br.size());
            for (int i = 0; i < br.size(); i++) names.println(br.getKey(br.byId(i)));
            names.println("blocks " + BuiltInRegistries.BLOCK.size());
            for (Block b : BuiltInRegistries.BLOCK) names.println(BuiltInRegistries.BLOCK.getKey(b));
            names.println("fluids " + BuiltInRegistries.FLUID.size());
            for (Fluid b : BuiltInRegistries.FLUID) names.println(BuiltInRegistries.FLUID.getKey(b));
            names.println("block_entities " + BuiltInRegistries.BLOCK_ENTITY_TYPE.size());
            for (var b : BuiltInRegistries.BLOCK_ENTITY_TYPE) names.println(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b));
        }
        if (id.getPath().equals("names")) return;
        Holder<NoiseGeneratorSettings> settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, id));
        DimensionType dim = dimensionType(access, id);
        int minY = dim.minY(), height = dim.height();
        String src = id.getPath().equals("end") ? "{\"type\":\"minecraft:the_end\"}" : "{\"type\":\"minecraft:multi_noise\",\"preset\":\"" + id + "\"}";
        BiomeSource source = BiomeSource.CODEC.parse(ops, com.google.gson.JsonParser.parseString(src)).getOrThrow();
        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(source, settings);
        LevelHeightAccessor heights = LevelHeightAccessor.create(minY, height);
        PalettedContainerFactory containers = PalettedContainerFactory.create(access);
        RandomState state = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), seed, settings.value());
        Level fake = (Level) allocate(Level.class);
        fake.source = (Source) allocate(Source.class);
        fake.source.state = state;
        fake.source.generator = generator;
        fake.type = dim;
        fake.key = id.getPath().equals("nether") ? net.minecraft.world.level.Level.NETHER
                : id.getPath().equals("end") ? net.minecraft.world.level.Level.END : net.minecraft.world.level.Level.OVERWORLD;
        fake.registries = access;
        fake.seed = seed;
        FeaturesProbe.Templates templates = (FeaturesProbe.Templates) allocate(FeaturesProbe.Templates.class);
        templates.loaded = new HashMap<>();
        templates.blocks = access.lookupOrThrow(Registries.BLOCK);
        fake.server = (MinecraftServer) allocate(DedicatedServer.class);
        Field templateField = MinecraftServer.class.getDeclaredField("structureTemplateManager");
        templateField.setAccessible(true);
        templateField.set(fake.server, templates);
        fake.minY = minY;
        fake.height = height;
        fake.seaLevel = generator.getSeaLevel();
        fake.light = new LevelLightEngine(new LightChunkGetter() {
            @Override public LightChunk getChunkForLighting(int x, int z) { return null; }
            @Override public BlockGetter getLevel() { return fake; }
        }, true, dim.hasSkyLight());
        ChunkGeneratorStructureState structureState = generator.createState(access.lookupOrThrow(Registries.STRUCTURE_SET), state, seed);
        int x0 = rx * 32, z0 = rz * 32;
        long t0 = System.nanoTime();
        Map<Long, ProtoChunk> starts = StructuresProbe.startsAround(access, generator, structureState, templates, fake.key, heights, containers, new ChunkPos(x0 + 16, z0 + 16), 28);
        StructureManager startsManager = StructuresProbe.manager(starts);
        Map<Long, Beardifier> beards = new HashMap<>();
        for (int z = z0 - 2; z < z0 + 34; z++) for (int x = x0 - 2; x < x0 + 34; x++) {
            ProtoChunk c = starts.get(ChunkPos.pack(x, z));
            StructuresProbe.references(access, generator, startsManager, c);
            beards.put(c.getPos().pack(), Beardifier.forStructuresInChunk(startsManager, c.getPos()));
        }
        System.err.println("starts " + (System.nanoTime() - t0) / 1000000 + " ms");
        Map<Long, ProtoChunk> world = new HashMap<>();
        for (int cz = z0 - 1; cz < z0 + 33; cz++) {
            for (int cx = x0 - 1; cx < x0 + 33; cx++) {
                fake.poi = new ArrayList<>();
                Map<Long, ProtoChunk> chunks = terrain(generator, settings.value(), state, source, heights, containers, cx, cz, beards, world);
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    long key = ChunkPos.pack(cx + dx, cz + dz);
                    chunks.get(key).setAllStarts(starts.get(key).getAllStarts());
                    chunks.get(key).setAllReferences(starts.get(key).getAllReferences());
                }
                WorldGenRegion region = region(fake, chunks, state, seed, heights, containers, cx, cz, starts);
                StructureManager structures = new StructureManager(region, new WorldOptions(seed, true, false), null);
                fake.structures = structures;
                generator.applyBiomeDecoration(region, chunks.get(ChunkPos.pack(cx, cz)), structures);
            }
            System.err.println("row " + (cz - z0) + " " + (System.nanoTime() - t0) / 1000000 + " ms");
        }
        // Light, as ThreadedLevelLightEngine.initializeLight and lightChunk do it.
        BlockGetter getter = new BlockGetter() {
            @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
            @Override public BlockState getBlockState(BlockPos pos) {
                ProtoChunk c = world.get(ChunkPos.pack(pos));
                return c == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : c.getBlockState(pos);
            }
            @Override public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
            @Override public int getHeight() { return height; }
            @Override public int getMinY() { return minY; }
        };
        LevelLightEngine engine = new LevelLightEngine(new LightChunkGetter() {
            @Override public LightChunk getChunkForLighting(int x, int z) { return world.get(ChunkPos.pack(x, z)); }
            @Override public BlockGetter getLevel() { return getter; }
        }, true, dim.hasSkyLight());
        for (ProtoChunk c : world.values()) {
            c.initializeLightSources();
            for (int i = 0; i < c.getSectionsCount(); i++) {
                if (!c.getSections()[i].hasOnlyAir()) {
                    engine.updateSectionStatus(net.minecraft.core.SectionPos.of(c.getPos(), heights.getSectionYFromSectionIndex(i)), false);
                }
            }
            engine.setLightEnabled(c.getPos(), false);
        }
        engine.runLightUpdates();
        for (ProtoChunk c : world.values()) engine.propagateLightSources(c.getPos());
        engine.runLightUpdates();
        System.err.println("lit " + (System.nanoTime() - t0) / 1000000 + " ms");
        java.nio.file.Path mca = outDir.resolve(tagName + ".r." + rx + "." + rz + ".mca");
        java.nio.file.Files.deleteIfExists(mca);
        var info = new net.minecraft.world.level.chunk.storage.RegionStorageInfo("bench", fake.key, "chunk");
        var ctx = new net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext(access, templates);
        Method pack = net.minecraft.world.level.chunk.storage.SerializableChunkData.class.getDeclaredMethod("packStructureData",
                net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext.class, ChunkPos.class, Map.class, Map.class);
        pack.setAccessible(true);
        long rawBytes = 0;
        try (var file = new net.minecraft.world.level.chunk.storage.RegionFile(info, mca, outDir, false);
             var raw = new DataOutputStream(new java.io.BufferedOutputStream(java.nio.file.Files.newOutputStream(outDir.resolve(tagName + ".nbts"))))) {
            raw.writeInt(1024);
            for (int cz = z0; cz < z0 + 32; cz++) for (int cx = x0; cx < x0 + 32; cx++) {
                ProtoChunk c = world.get(ChunkPos.pack(cx, cz));
                CompoundTag tag = save(c, access, containers, engine, ctx, pack);
                try (DataOutputStream o = file.getChunkDataOutputStream(c.getPos())) { NbtIo.write(tag, o); }
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                NbtIo.write(tag, new DataOutputStream(b));
                raw.writeInt(b.size());
                b.writeTo(raw);
                rawBytes += b.size();
            }
        }
        System.err.println(tagName + ": 1024 chunks, raw NBT " + rawBytes + ", mca " + java.nio.file.Files.size(mca) + ", " + (System.nanoTime() - t0) / 1000000 + " ms");
        System.exit(0);
    }

    /** The chunk as `SerializableChunkData.copyOf` takes a full chunk, written by its own `write`. */
    private static CompoundTag save(ProtoChunk c, RegistryAccess access, PalettedContainerFactory containers, LevelLightEngine engine,
            net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext ctx, Method pack) throws Exception {
        ChunkPos pos = c.getPos();
        List<net.minecraft.world.level.chunk.storage.SerializableChunkData.SectionData> sections = new ArrayList<>();
        for (int y = engine.getMinLightSection(); y < engine.getMaxLightSection(); y++) {
            int i = c.getSectionIndexFromSectionY(y);
            boolean has = i >= 0 && i < c.getSections().length;
            var bl = engine.getLayerListener(net.minecraft.world.level.LightLayer.BLOCK).getDataLayerData(net.minecraft.core.SectionPos.of(pos, y));
            var sl = engine.getLayerListener(net.minecraft.world.level.LightLayer.SKY).getDataLayerData(net.minecraft.core.SectionPos.of(pos, y));
            bl = bl != null && !bl.isEmpty() ? bl.copy() : null;
            sl = sl != null && !sl.isEmpty() ? sl.copy() : null;
            if (has || bl != null || sl != null) {
                sections.add(new net.minecraft.world.level.chunk.storage.SerializableChunkData.SectionData(y, has ? c.getSections()[i] : null, bl, sl));
            }
        }
        List<CompoundTag> blockEntities = new ArrayList<>();
        for (BlockPos p : c.getBlockEntitiesPos()) {
            BlockEntity be = c.getBlockEntities().get(p);
            CompoundTag t = be != null ? be.saveWithFullMetadata(access) : c.getBlockEntityNbts().get(p).copy();
            t.putBoolean("keepPacked", be == null);
            blockEntities.add(t);
        }
        Map<Heightmap.Types, long[]> maps = new java.util.EnumMap<>(Heightmap.Types.class);
        for (Heightmap.Types type : FINAL) maps.put(type, c.getHeightmap(type).getRawData().clone());
        it.unimi.dsi.fastutil.shorts.ShortList[] post = java.util.Arrays.stream(c.getPostProcessing())
                .map(s -> s != null && !s.isEmpty() ? new it.unimi.dsi.fastutil.shorts.ShortArrayList(s) : null)
                .toArray(it.unimi.dsi.fastutil.shorts.ShortList[]::new);
        CompoundTag structures = (CompoundTag) pack.invoke(null, ctx, pos, c.getAllStarts(), c.getAllReferences());
        return new net.minecraft.world.level.chunk.storage.SerializableChunkData(containers, pos, c.getMinSectionY(), 24000L, 1200L, ChunkStatus.FULL,
                null, null, UpgradeData.EMPTY, maps, c.getTicksForSerialization(0L), post, true, sections, null, List.of(), blockEntities, structures).write();
    }

    /** The dimension type the settings' world has: the Nether's or the End's, or the Overworld's. */
    static DimensionType dimensionType(RegistryAccess access, Identifier settings) {
        ResourceKey<DimensionType> key = settings.getPath().equals("nether")
                ? BuiltinDimensionTypes.NETHER
                : settings.getPath().equals("end") ? BuiltinDimensionTypes.END : BuiltinDimensionTypes.OVERWORLD;
        return access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(key).value();
    }

    /**
     * The 5×5 chunks around {@code cx}, {@code cz} with their biomes, and the 3×3 with their
     * terrain, marked done with {@code terrain}. With a {@code world}, a chunk it has is taken as
     * it is, and each of the 3×3 is kept in it.
     */
    private static Map<Long, ProtoChunk> terrain(
            NoiseBasedChunkGenerator generator,
            NoiseGeneratorSettings settings,
            RandomState state,
            BiomeSource source,
            LevelHeightAccessor heights,
            PalettedContainerFactory containers,
            int cx,
            int cz,
            Map<Long, Beardifier> beards,
            Map<Long, ProtoChunk> world) {
        Map<Long, ProtoChunk> chunks = new HashMap<>();
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                ChunkPos pos = new ChunkPos(cx + dx, cz + dz);
                if (world != null && world.containsKey(pos.pack())) {
                    chunks.put(pos.pack(), world.get(pos.pack()));
                    continue;
                }
                ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, heights, containers, null);
                generator.createNoiseBiomes(state, Blender.empty(), chunk, containers).join();
                chunk.setPersistedStatus(ChunkStatus.NOISE_BIOMES);
                chunks.put(pos.pack(), chunk);
            }
        }
        MaterialRule rule = settings.materialRule().value();
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int x = cx + dx;
                int z = cz + dz;
                ProtoChunk chunk = chunks.get(ChunkPos.pack(x, z));
                if (world != null && world.containsKey(ChunkPos.pack(x, z))) {
                    continue;
                }
                NoiseBiomeResolver noiseBiomes = (quartX, quartY, quartZ) -> {
                    int sx = QuartPos.toSection(quartX);
                    int sz = QuartPos.toSection(quartZ);
                    if (Math.abs(sx - x) > 1 || Math.abs(sz - z) > 1) {
                        throw new IllegalStateException("a biome outside the chunk's neighbours");
                    }
                    ProtoChunk neighbour = chunks.get(ChunkPos.pack(sx, sz));
                    if (neighbour.getNoiseBiomeChunk() != null) {
                        return neighbour.getNoiseBiomeChunk().getNoiseBiome(quartX, quartY, quartZ);
                    }
                    return neighbour.getBiome(QuartPos.toBlock(quartX), QuartPos.toBlock(quartY), QuartPos.toBlock(quartZ));
                };
                generator.createBiomes(noiseBiomes, state, chunk).join();
                chunk.setPersistedStatus(ChunkStatus.BIOMES);
                Set<Holder<Biome>> possibleBiomes = chunk.collectBiomesInPalette(new ObjectOpenHashSet<>());
                NoiseSettings noise = settings.noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
                if (noise.height() > 0) {
                    try (NoiseChunk noiseChunk = TerrainProbe.noiseChunk(generator, settings, state, chunk, noise, beards.get(ChunkPos.pack(x, z)))) {
                        Climate.Sampler noiseClimateSampler = settings.noiseRouter().createClimateSampler(noiseChunk.cachingSamplers());
                        NoiseBiomeResolver noiseBiomeResolver = source.createResolver(noiseClimateSampler);
                        CarvingMask mask = (CarvingMask) TerrainProbe.invoke(
                                SurfaceProbe.GENERATE_CARVING_MASK,
                                generator,
                                chunk,
                                Blender.empty(),
                                state,
                                null,
                                noiseBiomeResolver,
                                chunk.getHeightAccessorForGeneration(),
                                state.verticalAnchors());
                        ChunkTerrainBuilder terrainBuilder = new ChunkTerrainBuilder(
                                state, noiseChunk.cachingSamplers(), noiseChunk.volumeWithBlocks(), rule, chunk, possibleBiomes);
                        terrainBuilder.fillChunk(chunk, noiseChunk, mask);
                    }
                }
                Heightmap.primeHeightmaps(chunk, ChunkStatus.FINAL_HEIGHTMAPS);
                Heightmap.copyHeightmap(chunk, Heightmap.Types.WORLD_SURFACE, Heightmap.Types.WORLD_SURFACE_WG);
                Heightmap.copyHeightmap(chunk, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.OCEAN_FLOOR_WG);
            }
        }
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                ProtoChunk chunk = chunks.get(ChunkPos.pack(cx + dx, cz + dz));
                chunk.setNoiseBiomeChunk(null);
                chunk.setPersistedStatus(ChunkStatus.TERRAIN);
                if (world != null) {
                    world.put(chunk.getPos().pack(), chunk);
                }
            }
        }
        return chunks;
    }

    /** The region for the {@code features} step at {@code cx}, {@code cz}, as its constructor makes it. */
    private static WorldGenRegion region(
            Level level,
            Map<Long, ProtoChunk> chunks,
            RandomState state,
            long seed,
            LevelHeightAccessor heights,
            PalettedContainerFactory containers,
            int cx,
            int cz,
            Map<Long, ProtoChunk> starts) throws Exception {
        WorldGenRegion region = (WorldGenRegion) allocate(WorldGenRegion.class);
        ProtoChunk center = chunks.get(ChunkPos.pack(cx, cz));
        StaticCache2D<ChunkAccess> cache = StaticCache2D.create(cx, cz, 8, (x, z) -> {
            if (Math.abs(x - cx) <= 1 && Math.abs(z - cz) <= 1) {
                return chunks.get(ChunkPos.pack(x, z));
            }
            ProtoChunk empty = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, heights, containers, null);
            empty.setPersistedStatus(ChunkStatus.STRUCTURE_STARTS);
            if (starts != null) {
                empty.setAllStarts(starts.get(ChunkPos.pack(x, z)).getAllStarts());
            }
            return empty;
        });
        set(region, "cache", cache);
        set(region, "center", center);
        set(region, "level", level);
        set(region, "seed", seed);
        set(region, "levelData", DATA);
        set(region, "random", state.getOrCreateRandomFactory(Identifier.withDefaultNamespace("worldgen_region_random")).at(center.getPos().getWorldPosition()));
        set(region, "dimensionType", level.type);
        set(region, "blockTicks", new net.minecraft.world.ticks.WorldGenTickAccess<Block>(pos -> region.getChunk(pos).getBlockTicks()));
        set(region, "fluidTicks", new net.minecraft.world.ticks.WorldGenTickAccess<Fluid>(pos -> region.getChunk(pos).getFluidTicks()));
        set(region, "generatingStep", ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES));
        set(region, "subTickCount", new AtomicLong());
        set(region, "centerChunkX", cx);
        set(region, "centerChunkZ", cz);
        set(region, "writeRadius", ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES).blockStateWriteRadius());
        EnvironmentAttributeSystem attributes = EnvironmentAttributeSystem.builder().addStaticLayers(region).build();
        set(region, "environmentAttributes", attributes);
        level.attributes = attributes;
        return region;
    }

    private static final Data DATA = new Data();

    /** The level's data, as far as ticks and mobs ask it: the time is 0 and the difficulty normal. */
    private static final class Data implements LevelData {
        @Override
        public LevelData.RespawnData getRespawnData() {
            return LevelData.RespawnData.DEFAULT;
        }

        @Override
        public long getGameTime() {
            return 0L;
        }

        @Override
        public boolean isHardcore() {
            return false;
        }

        @Override
        public Difficulty getDifficulty() {
            return Difficulty.NORMAL;
        }

        @Override
        public boolean isDifficultyLocked() {
            return false;
        }
    }

    private static void set(Object owner, String name, Object value) throws ReflectiveOperationException {
        Field f = WorldGenRegion.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(owner, value);
    }

    static Object allocate(Class<?> type) throws Exception {
        // `sun.misc.Unsafe`, found by name, since the build takes no warnings.
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
        return allocate.invoke(theUnsafe.get(null), type);
    }
}
