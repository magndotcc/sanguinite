// Records how vanilla's own `Blender` fits new chunks to old ones, for blending_tests.blood:
//   O=/tmp/mc-oracle; W=~/.cache/bmc-ws/blends; mkdir -p $W; CP="$W:$O/probe-classes:$(cat $O/classpath.txt)"
//   tools/java -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -cp "$CP" -d $W pkg/mcgen/tools/Blends.java
//   tools/java -Xmx1g -cp "$CP" calcite.rig.vanilla.Blends ~/.cache/bmc-ref/fixtures/mcgen
// writes blends.bin and old_blocks.txt there. $O/probe-classes are Calcite's vanilla adapter (MIT), compiled by
// tools/goldens/record.mjs. No server is started. The output comes from Mojang's code: keep it out of the repo.
//
// The old chunks are ones the same generator makes of another seed, so that a test can make them itself.
package calcite.rig.vanilla;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.*;

public final class Blends {
  static final int KEPT = 1, HEIGHTS = 2;
  static PalettedContainerFactory containers;

  /** A region that is only what `Blender` and the beardifier ask of one. */
  static final class Near extends WorldGenRegion {
    Map<Long, ProtoChunk> old;
    StaticCache2D<ChunkAccess> chunks;
    @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) { return chunks.get(x, z); }
    private Near() { super(null, null, null, null); }
    @Override public boolean isOldChunkAround(ChunkPos pos, int range) {
      for (int x = -range; x <= range; x++) for (int z = -range; z <= range; z++) if (old.containsKey(ChunkPos.pack(pos.x() + x, pos.z() + z))) return true;
      return false;
    }
  }

  static final class World {
    long seed, oldSeed;
    NoiseBasedChunkGenerator generator;
    RandomState state, oldState;
    LevelHeightAccessor level;
    Map<Long, ProtoChunk> old = new HashMap<>(), quarts = new HashMap<>();

    Near region(int cx, int cz) throws Exception {
      Near r = (Near) FeaturesProbe.allocate(Near.class);
      r.old = old;
      StaticCache2D<ChunkAccess> cache = StaticCache2D.create(cx, cz, 8, (x, z) -> {
        ProtoChunk found = old.get(ChunkPos.pack(x, z));
        return found != null ? found : new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, level, containers, null);
      });
      r.chunks = cache;
      for (var f : Map.of("cache", cache, "center", cache.get(cx, cz), "centerChunkX", cx, "centerChunkZ", cz).entrySet()) {
        Field field = WorldGenRegion.class.getDeclaredField(f.getKey());
        field.setAccessible(true);
        field.set(r, f.getValue());
      }
      return r;
    }

    /** A new chunk with its quarter biomes, or an old one. */
    ProtoChunk quarter(int x, int z) throws Exception {
      long key = ChunkPos.pack(x, z);
      if (old.containsKey(key)) return old.get(key);
      if (!quarts.containsKey(key)) {
        ProtoChunk c = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, level, containers, null);
        generator.createNoiseBiomes(state, Blender.of(region(x, z)), c, containers).join();
        c.setPersistedStatus(ChunkStatus.NOISE_BIOMES);
        quarts.put(key, c);
      }
      return quarts.get(key);
    }

    ProtoChunk makeOld(int x, int z, BlendingData.Packed data, int variant) throws Exception {
      Map<Long, ProtoChunk> nine = new HashMap<>();
      for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
        ProtoChunk c = new ProtoChunk(new ChunkPos(x + dx, z + dz), UpgradeData.EMPTY, level, containers, dx == 0 && dz == 0 ? BlendingData.unpack(data) : null);
        generator.createNoiseBiomes(oldState, Blender.empty(), c, containers).join();
        nine.put(c.getPos().pack(), c);
      }
      ProtoChunk c = nine.get(ChunkPos.pack(x, z));
      generator.createBiomes((qx, qy, qz) -> nine.get(ChunkPos.pack(qx >> 2, qz >> 2)).getNoiseBiomeChunk().getNoiseBiome(qx, qy, qz), oldState, c).join();
      c.setPersistedStatus(ChunkStatus.BIOMES);
      terrain(c, Blender.empty(), oldState, new Near[] {plain(x, z)});
      if ((variant & KEPT) == 0) {
        // As a finished chunk is: without quarter biomes and world generation heightmaps.
        c.setNoiseBiomeChunk(null);
        Field maps = ChunkAccess.class.getDeclaredField("heightmaps");
        maps.setAccessible(true);
        ((Map<?, ?>) maps.get(c)).remove(Heightmap.Types.WORLD_SURFACE_WG);
      }
      return c;
    }

    Near plain(int x, int z) throws Exception {
      Map<Long, ProtoChunk> kept = old;
      old = new HashMap<>();
      try { return region(x, z); } finally { old = kept; }
    }

    void terrain(ProtoChunk c, Blender blender, RandomState random, Near[] near) throws Exception {
      var structures = new StructureManager(near[0], new WorldOptions(seed, false, false), null);
      Set<Holder<Biome>> biomes = c.collectBiomesInPalette(new ObjectOpenHashSet<>());
      generator.buildTerrain(c, blender, random, structures, null, biomes).join();
      Heightmap.primeHeightmaps(c, ChunkStatus.FINAL_HEIGHTMAPS);
      Heightmap.copyHeightmap(c, Heightmap.Types.WORLD_SURFACE, Heightmap.Types.WORLD_SURFACE_WG);
      Heightmap.copyHeightmap(c, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.OCEAN_FLOOR_WG);
      c.setPersistedStatus(ChunkStatus.TERRAIN);
    }

    ProtoChunk make(int x, int z, Blender blender) throws Exception {
      ProtoChunk[] nine = new ProtoChunk[9];
      for (int i = 0; i < 9; i++) nine[i] = quarter(x + i / 3 - 1, z + i % 3 - 1);
      ProtoChunk c = nine[4];
      generator.createBiomes((qx, qy, qz) -> {
        ProtoChunk n = nine[((qx >> 2) - x + 1) * 3 + (qz >> 2) - z + 1];
        return n.getNoiseBiomeChunk() != null ? n.getNoiseBiomeChunk().getNoiseBiome(qx, qy, qz) : n.getBiome(qx << 2, qy << 2, qz << 2);
      }, state, c).join();
      c.setPersistedStatus(ChunkStatus.BIOMES);
      terrain(c, blender, state, new Near[] {region(x, z)});
      return c;
    }
  }

  static void text(DataOutputStream out, String s) throws IOException {
    byte[] b = s.getBytes(StandardCharsets.UTF_8);
    out.writeInt(b.length);
    out.write(b);
  }

  static float[] heights(ProtoChunk c) throws Exception {
    Field f = BlendingData.class.getDeclaredField("heights");
    f.setAccessible(true);
    return (float[]) f.get(c.getBlendingData());
  }

  static float number(Object record, String name) throws Exception {
    Method m = record.getClass().getDeclaredMethod(name);
    m.setAccessible(true);
    return (float) m.invoke(record);
  }

  record Case(String name, String settings, String source, long seed, long oldSeed, int minSection, int maxSection, int variant, int x, int z, int reach, BiPredicate<Integer, Integer> old, int[][] targets) {}

  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    var access = RegistriesProbe.access();
    containers = PalettedContainerFactory.create(access);
    blocks(Path.of(a[0], "old_blocks.txt"));
    String over = "{\"type\":\"minecraft:multi_noise\",\"preset\":\"minecraft:overworld\"}";
    var cases = List.of(
      // An old world's straight edge, and how far it reaches: 7 chunks on, nothing is left of it.
      new Case("edge", "overworld", over, 1, 2, -4, 20, 0, 0, 0, 4, (x, z) -> x < 0, new int[][] {{0, 0}, {1, 0}, {2, 1}, {4, 0}, {6, 1}, {7, 0}, {8, 0}}),
      new Case("edge kept", "overworld", over, 3, 4, -4, 20, KEPT, 40, -30, 4, (x, z) -> z > 1, new int[][] {{0, 0}, {0, 1}, {-1, 1}, {1, -1}, {0, -5}}),
      // From before the world grew: only heights 0 to 255 are old.
      new Case("old heights", "overworld", over, 5, 6, 0, 16, KEPT, -70, 12, 4, (x, z) -> x > 0 && z > 0, new int[][] {{0, 0}, {1, 0}, {0, 1}, {0, 4}, {-2, -2}}),
      // One chunk alone, seen from every side, and a hole in an old world.
      new Case("one", "overworld", over, 7, 8, -4, 20, 0, 9, 9, 1, (x, z) -> x == 0 && z == 0, new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}, {3, 2}}),
      new Case("hole", "overworld", over, 9, 10, -4, 20, KEPT, 500, 600, 2, (x, z) -> x != 0 || z != 0, new int[][] {{0, 0}}),
      new Case("scattered", "overworld", over, 11, 12, -4, 20, HEIGHTS, -300, -300, 5, (x, z) -> Math.floorMod(x * 7 + z * 3, 5) == 0, new int[][] {{0, 1}, {1, 0}, {2, 2}, {-1, 3}}),
      new Case("some heights known", "overworld", over, 13, 14, 0, 16, HEIGHTS | KEPT, 77, -9, 4, (x, z) -> x + z < 0, new int[][] {{0, 0}, {1, 0}, {2, -2}, {3, 2}}),
      // Old mountains beside new sea and the other way round, whatever the seeds give.
      new Case("amplified", "amplified", over, 15, 16, -4, 20, KEPT, 0, 0, 3, (x, z) -> x > 0, new int[][] {{0, 0}, {-1, 1}, {-3, 0}}),
      new Case("large biomes", "large_biomes", over, 17, 18, -4, 20, 0, 33, 200, 3, (x, z) -> z < 0, new int[][] {{0, 0}, {1, 2}}),
      // Vanilla's upgrade gives the nether and the end no such data, but it reads it there as well.
      new Case("nether", "nether", "{\"type\":\"minecraft:multi_noise\",\"preset\":\"minecraft:nether\"}", 19, 20, 0, 8, KEPT, 5, 5, 3, (x, z) -> x < 0, new int[][] {{0, 0}, {2, 0}}),
      new Case("end", "end", "{\"type\":\"minecraft:the_end\"}", 21, 22, 0, 16, 0, 0, 0, 3, (x, z) -> z > 0, new int[][] {{0, 0}, {1, -1}}));
    var bytes = new ByteArrayOutputStream();
    var out = new DataOutputStream(bytes);
    out.writeInt(cases.size());
    var ids = access.lookupOrThrow(Registries.BIOME).asHolderIdMap();
    Method both = Blender.class.getDeclaredMethod("blendOffsetAndFactor", int.class, int.class);
    both.setAccessible(true);
    for (Case c : cases) {
      var w = new World();
      var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.withDefaultNamespace(c.settings)));
      var source = BiomeSource.CODEC.parse(access.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(c.source)).getOrThrow();
      w.seed = c.seed;
      w.oldSeed = c.oldSeed;
      w.generator = new NoiseBasedChunkGenerator(source, settings);
      w.state = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), c.seed, settings.value());
      w.oldState = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), c.oldSeed, settings.value());
      boolean overworld = !c.settings.equals("nether") && !c.settings.equals("end");
      w.level = LevelHeightAccessor.create(overworld ? -64 : 0, overworld ? 384 : 256);
      // Only the old chunks some target can see.
      var places = new ArrayList<int[]>();
      for (int x = -17; x <= 17; x++) for (int z = -17; z <= 17; z++) {
        if (Math.abs(x) > c.reach || Math.abs(z) > c.reach || !c.old.test(x, z)) continue;
        places.add(new int[] {c.x + x, c.z + z});
      }
      for (String s : List.of(c.name, c.settings, c.source, "" + c.seed, "" + c.oldSeed)) text(out, s);
      for (int v : new int[] {w.level.getMinY(), w.level.getHeight(), c.minSection, c.maxSection, c.variant, places.size()}) out.writeInt(v);
      for (int[] p : places) {
        float[] known = new float[16];
        // As a chunk is that was read before on some of its sides.
        for (int i = 0; i < 16; i++) known[i] = i % 3 == 0 ? 60 + (p[0] * 5 + p[1] * 3 & 31) + i : Float.MAX_VALUE;
        w.old.put(ChunkPos.pack(p[0], p[1]), w.makeOld(p[0], p[1], new BlendingData.Packed(c.minSection, c.maxSection, (c.variant & HEIGHTS) != 0 ? Optional.of(known) : Optional.empty()), c.variant));
        out.writeInt(p[0]);
        out.writeInt(p[1]);
        for (int i = 0; i < 16; i++) out.writeInt((c.variant & HEIGHTS) != 0 ? Float.floatToRawIntBits(known[i]) : Float.floatToRawIntBits(Float.MAX_VALUE));
      }
      out.writeInt(c.targets.length);
      for (int[] t : c.targets) {
        int x = c.x + t[0], z = c.z + t[1];
        if (w.old.containsKey(ChunkPos.pack(x, z))) throw new IllegalStateException(c.name + ": an old target");
        out.writeInt(x);
        out.writeInt(z);
        Blender blender = Blender.of(w.region(x, z));
        out.writeInt(blender.isEmpty() ? 1 : 0);
        for (int i = 0; i < 25; i++) {
          Object made = both.invoke(blender, x * 16 + i % 5 * 4, z * 16 + i / 5 * 4);
          out.writeInt(Float.floatToRawIntBits(number(made, "alpha")));
          out.writeInt(Float.floatToRawIntBits(number(made, "blendingOffset")));
        }
        var quarts = w.quarter(x, z).getNoiseBiomeChunk();
        for (int y = 0; y < w.level.getHeight() / 4; y++) for (int i = 0; i < 16; i++) out.writeInt(ids.getId(quarts.getNoiseBiome(x * 4 + (i & 3), (w.level.getMinY() >> 2) + y, z * 4 + (i >> 2))));
        var blob = new ByteArrayOutputStream();
        ProtoChunk made = w.make(x, z, blender);
        TerrainProbe.write(made, new DataOutputStream(blob));
        // It's not to be made on again from its own biomes.
        w.quarts.remove(ChunkPos.pack(x, z));
        out.writeInt(blob.size());
        blob.writeTo(out);
      }
      for (int[] p : places) for (float h : heights(w.old.get(ChunkPos.pack(p[0], p[1])))) out.writeInt(Float.floatToRawIntBits(h));
      Files.writeString(Path.of(a[0], "blends.log"), c.name + " " + bytes.size() + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
    Files.write(Path.of(a[0], "blends.bin"), bytes.toByteArray());
    System.exit(0);
  }

  /** Of every state: 1 if it's ground, and 2 more if the old surface may be of it. */
  static void blocks(Path to) throws Exception {
    Method ground = BlendingData.class.getDeclaredMethod("isGround", ChunkAccess.class, BlockPos.class);
    ground.setAccessible(true);
    Field list = BlendingData.class.getDeclaredField("SURFACE_BLOCKS");
    list.setAccessible(true);
    var surface = (List<?>) list.get(null);
    var c = new ProtoChunk(new ChunkPos(0, 0), UpgradeData.EMPTY, LevelHeightAccessor.create(0, 16), containers, null);
    var s = new StringBuilder();
    for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
      c.getSection(0).setBlockState(0, 0, 0, state);
      s.append(((boolean) ground.invoke(null, c, BlockPos.ZERO) ? 1 : 0) + (surface.contains(state.getBlock()) ? 2 : 0));
    }
    Files.writeString(to, s.toString());
  }
}
