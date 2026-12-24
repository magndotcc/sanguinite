// Records what vanilla's own classes make of upgraded chunks, for upgrade_tests.blood. Compile pkg/mcgen/tools/Blends.java
// as its head says, then this with the same class path, and run
//   tools/java -Xmx1g -cp "$CP" calcite.rig.vanilla.Reruns ~/.cache/bmc-ref/fixtures/mcchunk
// which writes reruns.bin and deeper.txt there. No server is started. The output comes from Mojang's code: keep it out
// of the repo. The steps are done as `ChunkStatusTasks` does them.
//
// The old chunks are ones the same generator makes of another seed, so that the test can make them itself.
package calcite.rig.vanilla;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.*;
import net.minecraft.world.level.levelgen.structure.*;

public final class Reruns {
  // What a chunk is; the test has the same numbers.
  static final int NEW = 0, BIOMES = 1, DEEPER = 2, FINISHED = 3, BIOMES_BLENDING = 4, HALF = 5, DEEPER_TERRAIN = 6;
  static final long SEED = 20261223, OLD_SEED = 77;
  static final int REACH = 5;

  static int kind(int x, int z) {
    if (x > 0) return NEW;
    if (x == 0) return new int[] {BIOMES, DEEPER, FINISHED, BIOMES_BLENDING, HALF, DEEPER_TERRAIN}[Math.floorMod(z, 6)];
    return new int[] {DEEPER, HALF, DEEPER, BIOMES_BLENDING, BIOMES, FINISHED, DEEPER_TERRAIN, NEW}[Math.floorMod(x * 3 + z, 8)];
  }

  static Blends.World world;
  static RegistryAccess.Frozen access;
  static Holder<Biome> plains;

  static BlendingData.Packed blending(int kind) {
    return switch (kind) {
      case DEEPER, HALF, DEEPER_TERRAIN -> new BlendingData.Packed(0, 16, Optional.empty());
      case FINISHED, BIOMES_BLENDING -> new BlendingData.Packed(-4, 20, Optional.empty());
      default -> null;
    };
  }

  static String retro(int kind) {
    return switch (kind) {
      case BIOMES, BIOMES_BLENDING -> "{\"target_status\":\"full\",\"statuses_to_rerun\":[\"biomes\"]}";
      case DEEPER -> "{\"target_status\":\"full\",\"has_below_zero_retrogen\":true,\"statuses_to_rerun\":[\"structure_starts\",\"structure_references\",\"noise_biomes\",\"biomes\",\"terrain\",\"features\",\"initialize_light\",\"light\",\"spawn\",\"full\"]}";
      case HALF -> "{\"target_status\":\"features\",\"has_below_zero_retrogen\":true,\"statuses_to_rerun\":[\"biomes\",\"terrain\",\"features\"]}";
      case DEEPER_TERRAIN -> "{\"target_status\":\"terrain\",\"has_below_zero_retrogen\":true,\"statuses_to_rerun\":[\"structure_starts\",\"structure_references\",\"noise_biomes\",\"biomes\",\"terrain\"]}";
      default -> null;
    };
  }

  static boolean hole(int x, int z, int bx, int bz) { return Math.floorMod(x + z, 2) == 0 && (bx * 5 + bz * 3) % 7 == 0; }

  static ProtoChunk old(int x, int z, int kind) throws Exception {
    BlendingData.Packed data = blending(kind);
    // `makeOld` wants some; those without get a chunk of their own below.
    ProtoChunk made = world.makeOld(x, z, data == null ? new BlendingData.Packed(-4, 20, Optional.empty()) : data, Blends.KEPT);
    ProtoChunk c = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, world.level, Blends.containers, data == null ? null : BlendingData.unpack(data));
    boolean cut = kind == DEEPER || kind == DEEPER_TERRAIN;
    var pos = new BlockPos.MutableBlockPos();
    for (int y = -64; y < 320; y++) for (int bz = 0; bz < 16; bz++) for (int bx = 0; bx < 16; bx++) {
      BlockState s = made.getBlockState(pos.set(bx, y, bz));
      if (cut && (y < 0 || y >= 256)) s = Blocks.AIR.defaultBlockState();
      if (cut && y >= 0 && y < 5 && (bx * 7 + bz * 3 + y * 5) % 4 < 2 && !hole(x, z, bx, bz)) s = Blocks.BEDROCK.defaultBlockState();
      c.getSection(c.getSectionIndex(y)).setBlockState(bx, y & 15, bz, s, false);
    }
    var noise = made.getNoiseBiomeChunk();
    if (kind == FINISHED) {
      c.fillBiomes((bx, by, bz) -> made.getBiome(bx, by, bz));
      c.setPersistedStatus(ChunkStatus.FULL);
      return c;
    }
    c.fillBiomes((bx, by, bz) -> plains);
    var kept = new NoiseBiomeChunk(world.level, c.getPos(), Blends.containers);
    kept.fillSections(Blends.containers, (qx, qy, qz) -> cut && (qy < 0 || qy >= 64) ? plains : noise.getNoiseBiome(qx, qy, qz), world.level);
    c.setNoiseBiomeChunk(kept);
    c.setPersistedStatus(cut ? ChunkStatus.EMPTY : ChunkStatus.NOISE_BIOMES);
    var json = JsonParser.parseString(retro(kind)).getAsJsonObject();
    if (cut) {
      var holes = new BitSet();
      for (int bz = 0; bz < 16; bz++) for (int bx = 0; bx < 16; bx++) if (hole(x, z, bx, bz)) holes.set(bz * 16 + bx);
      var list = new JsonArray();
      for (long word : holes.toLongArray()) list.add(word);
      if (!list.isEmpty()) json.add("missing_bedrock", list);
    }
    c.setRetroGen(RetroGen.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    Heightmap.primeHeightmaps(c, c.getPersistedStatus().heightmapsAfter());
    return c;
  }

  static ProtoChunk at(int x, int z) throws Exception { return world.old.get(ChunkPos.pack(x, z)); }

  static void done(ProtoChunk c, ChunkStatus step) { if (c.getPersistedStatus().isBefore(step)) c.setPersistedStatus(c.updateRetroGenStatus(step)); }

  static final Set<Long> quartered = new HashSet<>();

  /** A chunk with its quarter biomes made. */
  static ProtoChunk quarter(int x, int z) throws Exception {
    ProtoChunk c = at(x, z);
    if (c == null) return world.quarter(x, z);
    if (c.getPersistedStatus().isBefore(ChunkStatus.NOISE_BIOMES) && quartered.add(ChunkPos.pack(x, z))) {
      done(c, ChunkStatus.STRUCTURE_REFERENCES);
      world.generator.createNoiseBiomes(world.state, Blender.of(world.region(x, z)), c, Blends.containers).join();
      done(c, ChunkStatus.NOISE_BIOMES);
    }
    return c;
  }

  static void biomes(ProtoChunk c) throws Exception {
    int x = c.getPos().x(), z = c.getPos().z();
    ProtoChunk[] nine = new ProtoChunk[9];
    for (int i = 0; i < 9; i++) nine[i] = quarter(x + i / 3 - 1, z + i % 3 - 1);
    world.generator.createBiomes((qx, qy, qz) -> {
      ProtoChunk n = nine[((qx >> 2) - x + 1) * 3 + (qz >> 2) - z + 1];
      return n.getNoiseBiomeChunk() != null ? n.getNoiseBiomeChunk().getNoiseBiome(qx, qy, qz) : n.getBiome(qx << 2, qy << 2, qz << 2);
    }, world.state, c).join();
    done(c, ChunkStatus.BIOMES);
  }

  static void terrain(ProtoChunk c) throws Exception {
    var region = world.region(c.getPos().x(), c.getPos().z());
    var structures = new StructureManager(region, new WorldOptions(SEED, false, false), null);
    Set<Holder<Biome>> biomes = c.collectBiomesInPalette(new ObjectOpenHashSet<>());
    world.generator.buildTerrain(c, Blender.of(region), world.state, structures, null, biomes).join();
    RetroGen retro = c.getRetroGen();
    if (retro != null) {
      RetroGen.replaceOldBedrock(c);
      if (retro.hasBedrockHoles()) retro.applyBedrockMask(c);
    }
    Heightmap.primeHeightmaps(c, ChunkStatus.FINAL_HEIGHTMAPS);
    Heightmap.copyHeightmap(c, Heightmap.Types.WORLD_SURFACE, Heightmap.Types.WORLD_SURFACE_WG);
    Heightmap.copyHeightmap(c, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.OCEAN_FLOOR_WG);
    done(c, ChunkStatus.TERRAIN);
  }

  static void runs(DataOutputStream out, IntStream values) throws IOException {
    int[] v = values.toArray();
    var made = new ArrayList<int[]>();
    for (int i : v) if (!made.isEmpty() && made.getLast()[0] == i) made.getLast()[1]++; else made.add(new int[] {i, 1});
    out.writeInt(made.size());
    for (int[] r : made) { out.writeInt(r[0]); out.writeInt(r[1]); }
  }

  static void marks(ProtoChunk c, DataOutputStream out) throws IOException {
    for (var list : c.getPostProcessing()) {
      out.writeInt(list == null ? 0 : list.size());
      if (list != null) for (int i = 0; i < list.size(); i++) out.writeInt(list.getShort(i));
    }
  }

  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    access = RegistriesProbe.access();
    Blends.containers = PalettedContainerFactory.create(access);
    var registry = access.lookupOrThrow(Registries.BIOME);
    plains = registry.getOrThrow(Biomes.PLAINS);
    var ids = registry.asHolderIdMap();
    world = new Blends.World();
    var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
    var source = BiomeSource.CODEC.parse(access.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString("{\"type\":\"minecraft:multi_noise\",\"preset\":\"minecraft:overworld\"}")).getOrThrow();
    world.seed = SEED;
    world.oldSeed = OLD_SEED;
    world.generator = new NoiseBasedChunkGenerator(source, settings);
    world.state = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), SEED, settings.value());
    world.oldState = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), OLD_SEED, settings.value());
    world.level = LevelHeightAccessor.create(-64, 384);
    Path dir = Path.of(a[0]);
    deeper(dir.resolve("deeper.txt"));
    var made = new HashMap<Long, ProtoChunk>();
    for (int x = -REACH; x <= REACH; x++) for (int z = -REACH; z <= REACH; z++) if (kind(x, z) != NEW) made.put(ChunkPos.pack(x, z), old(x, z, kind(x, z)));
    world.old = made;
    // Chunks whose neighbours and theirs are all of the area.
    var places = new ArrayList<int[]>();
    for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (kind(x, z) != FINISHED) places.add(new int[] {x, z});
    var bytes = new ByteArrayOutputStream();
    var out = new DataOutputStream(bytes);
    out.writeInt(places.size());
    var pos = new BlockPos.MutableBlockPos();
    for (int[] p : places) {
      int kind = kind(p[0], p[1]);
      ProtoChunk c = quarter(p[0], p[1]);
      for (int v : new int[] {p[0], p[1], kind}) out.writeInt(v);
      var quarts = c.getNoiseBiomeChunk();
      runs(out, IntStream.range(0, 96 * 16).map(i -> ids.getId(quarts.getNoiseBiome(p[0] * 4 + (i & 3), i / 16 - 16, p[1] * 4 + (i >> 2 & 3)))));
      if (kind == NEW) {
        // As it is, `quarter` gives it to its neighbours without biomes by block.
        c = new ProtoChunk(new ChunkPos(p[0], p[1]), UpgradeData.EMPTY, world.level, Blends.containers, null);
        c.setNoiseBiomeChunk(quarts);
        c.setPersistedStatus(ChunkStatus.NOISE_BIOMES);
      }
      biomes(c);
      if (kind != BIOMES && kind != BIOMES_BLENDING) terrain(c);
      ProtoChunk f = c;
      runs(out, IntStream.range(0, 384 * 256).map(i -> ids.getId(f.getBiome(p[0] * 16 + (i & 15), i / 256 - 64, p[1] * 16 + (i >> 4 & 15)))));
      runs(out, IntStream.range(0, 384 * 256).map(i -> Block.BLOCK_STATE_REGISTRY.getId(f.getBlockState(pos.set(i & 15, i / 256 - 64, i >> 4 & 15)))));
      for (var type : List.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG)) for (int i = 0; i < 256; i++) out.writeInt(f.getOrCreateHeightmapUnprimed(type).getFirstAvailable(i & 15, i >> 4));
      out.writeInt(f.isUpgrading() ? 1 : 0);
      marks(f, out);
    }
    // Decorated with leaves and water, some leaves full of it, and then its border.
    for (int[] p : places) {
      ProtoChunk c = at(p[0], p[1]);
      if (kind(p[0], p[1]) != DEEPER && kind(p[0], p[1]) != HALF) continue;
      for (int[] s : scattered(p[0], p[1])) c.setBlockState(pos.set(s[0], s[1], s[2]), Block.BLOCK_STATE_REGISTRY.byId(s[3]));
      Blender.generateBorderTicks(world.region(p[0], p[1]), c);
      out.writeInt(p[0]);
      out.writeInt(p[1]);
      marks(c, out);
    }
    // The heights worked out for old chunks.
    var known = new ArrayList<ProtoChunk>();
    for (int[] p : places) if (at(p[0], p[1]) != null && at(p[0], p[1]).getBlendingData() != null) known.add(at(p[0], p[1]));
    out.writeInt(known.size());
    for (ProtoChunk c : known) {
      out.writeInt(c.getPos().x());
      out.writeInt(c.getPos().z());
      for (float h : Blends.heights(c)) out.writeInt(Float.floatToRawIntBits(h));
    }
    Files.write(dir.resolve("reruns.bin"), bytes.toByteArray());
    System.exit(0);
  }

  /** The same places as the test's `Leafer` has. */
  static List<int[]> scattered(int x, int z) {
    int leaves = Block.BLOCK_STATE_REGISTRY.getId(Blocks.OAK_LEAVES.defaultBlockState());
    int wet = Block.BLOCK_STATE_REGISTRY.getId(Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.WATERLOGGED, true));
    int water = Block.BLOCK_STATE_REGISTRY.getId(Blocks.WATER.defaultBlockState());
    var out = new ArrayList<int[]>();
    long h = x * 341873128712L + z * 132897987541L + 5;
    for (int i = 0; i < 3000; i++) {
      h = h * 6364136223846793005L + 1442695040888963407L;
      long v = h >>> 32;
      int y = (v >>> 24 & 7) == 0 ? new int[] {-1, 0, 255, 256}[(int) (v >>> 8 & 3)] : (int) (v >>> 8 & 0xFFFF) % 320 - 64;
      out.add(new int[] {(int) (v & 15), y, (int) (v >>> 4 & 15), new int[] {leaves, wet, water}[(int) (v >>> 28) % 3]});
    }
    return out;
  }

  /** The starts of chunks that are made again below zero, out of those they have and those they'd get. */
  static void deeper(Path to) throws Exception {
    var sets = access.lookupOrThrow(Registries.STRUCTURE_SET);
    FeaturesProbe.Templates templates = (FeaturesProbe.Templates) FeaturesProbe.allocate(FeaturesProbe.Templates.class);
    templates.loaded = new HashMap<>();
    templates.blocks = access.lookupOrThrow(Registries.BLOCK);
    var state = world.generator.createState(sets, world.state, SEED);
    var before = world.generator.createState(sets, world.oldState, OLD_SEED);
    var registry = access.lookupOrThrow(Registries.STRUCTURE);
    var manager = (StructureManager) FeaturesProbe.allocate(StructureManager.class);
    var lines = new StringBuilder();
    for (int x = -60; x < 60; x++) for (int z = -60; z < 60; z++) {
      var c = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, world.level, Blends.containers, null);
      int which = Math.floorMod(x + z, 3);
      if (which == 0) world.generator.createStructures(access, before, manager, c, templates, Level.OVERWORLD).join();
      if (which == 1) world.generator.createStructures(access, state, manager, c, templates, Level.OVERWORLD).join();
      c.setRetroGen(RetroGen.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(retro(DEEPER))).getOrThrow());
      world.generator.createStructures(access, state, manager, c, templates, Level.OVERWORLD).join();
      c.getAllStarts().entrySet().stream().map(e -> {
        var b = e.getValue().getBoundingBox();
        return registry.getKey(e.getKey()) + " " + b.minX() + " " + b.minY() + " " + b.minZ() + " " + b.maxX() + " " + b.maxY() + " " + b.maxZ();
      }).sorted().forEach(s -> lines.append(c.getPos().x()).append(' ').append(c.getPos().z()).append(' ').append(s).append('\n'));
    }
    Files.writeString(to, lines.toString());
  }
}
