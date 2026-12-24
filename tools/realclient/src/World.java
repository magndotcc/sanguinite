import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

/** What the client knows of one dimension, with the checks a chunk has to pass. */
final class World implements BlockGetter {
  static final class Chunk {
    LevelChunkSection[] sections;
    final Map<BlockPos, BlockEntityType<?>> tiles = new HashMap<>();
  }

  static final class Seen {
    EntityType<?> type;
    java.util.UUID uuid;
    Vec3 pos;
    EntityDataSerializer<?>[] fields;
    final Map<Integer, Object> data = new HashMap<>();
    int vehicle = -1;
  }

  /** Where a check reports: kind of problem and its details. */
  interface Say {
    void error(String kind, String detail);

    void odd(String kind, String detail);
  }

  /** Chunks that come a second time, after a death. */
  final java.util.Set<Long> again = new java.util.HashSet<>();
  final RegistryAccess access;
  final PalettedContainerFactory factory;
  final String name;
  final DimensionType type;
  final Map<Long, Chunk> chunks = new HashMap<>();
  final Map<Integer, Seen> entities = new HashMap<>();
  int centerX;
  int centerZ;
  int radius;

  World(RegistryAccess access, String name, Holder<DimensionType> type, int radius) {
    this.access = access;
    this.factory = PalettedContainerFactory.create(access);
    this.name = name;
    this.type = type.value();
    this.radius = radius;
  }

  static long key(int x, int z) {
    return ChunkPos.pack(x, z);
  }

  /** Some block of this kind among the loaded chunks, or null. */
  BlockPos find(Block b) {
    for (var e : chunks.entrySet()) {
      LevelChunkSection[] all = e.getValue().sections;
      for (int i = 0; i < all.length; i++) {
        if (!all[i].maybeHas(s -> s.is(b))) continue;
        for (int k = 0; k < 4096; k++)
          if (all[i].getBlockState(k & 15, k >> 8, k >> 4 & 15).is(b))
            return new BlockPos(ChunkPos.getX(e.getKey()) * 16 + (k & 15), type.minY() + i * 16 + (k >> 8), ChunkPos.getZ(e.getKey()) * 16 + (k >> 4 & 15));
      }
    }
    return null;
  }

  /** The client keeps chunks up to this distance and ignores the others. */
  boolean inView(int x, int z) {
    int r = Math.max(2, radius) + 3;
    return Math.abs(x - centerX) <= r && Math.abs(z - centerZ) <= r;
  }

  void load(int cx, int cz, ClientboundLevelChunkPacketData data, ClientboundLightUpdatePacketData light, Say say) {
    String at = name + " chunk " + cx + "," + cz;
    if (!inView(cx, cz)) say.error("chunk outside the view, the client ignores it", at + " center " + centerX + "," + centerZ + " radius " + radius);
    Chunk c = new Chunk();
    c.sections = new LevelChunkSection[type.height() / 16];
    FriendlyByteBuf in = data.getReadBuffer();
    int total = in.readableBytes();
    for (int i = 0; i < c.sections.length; i++) {
      LevelChunkSection s = new LevelChunkSection(factory);
      int from = in.readerIndex();
      s.read(in);
      int to = in.readerIndex();
      ByteBuf was = in.slice(from, to - from);
      for (int k = 0; k < 4096; k++)
        if (s.getBlockState(k & 15, k >> 8, k >> 4 & 15) == null) throw new IllegalStateException("no block state in section " + i + " at " + k);
      for (int k = 0; k < 64; k++) if (s.getBiome(k & 3, k >> 4, k >> 2 & 3) == null) throw new IllegalStateException("no biome in section " + i);
      s.recalcBlockCounts();
      FriendlyByteBuf again = new FriendlyByteBuf(Unpooled.buffer(to - from));
      s.write(again);
      if (!again.equals(was)) {
        if (again.getInt(0) != was.getInt(0))
          say.error("section counts are wrong", at + " section " + i + ": got " + was.getShort(0) + " blocks " + was.getShort(2) + " fluids, are " + again.getShort(0) + " and " + again.getShort(2));
        else say.error("section is not as vanilla writes it", at + " section " + i + ": " + was.readableBytes() + " bytes, vanilla " + again.readableBytes());
      }
      c.sections[i] = s;
    }
    if (in.isReadable()) say.error("bytes left after the last section", at + ": " + in.readableBytes() + " of " + total);
    heightmaps(at, c, data.getHeightmaps(), say);
    light(at, light, say);
    boolean had = chunks.put(key(cx, cz), c) != null;
    if (had && !again.remove(key(cx, cz))) say.odd("chunk sent again without forgetting it", at);
    data.forEachBlockEntityTag(cx, cz, (pos, type, tag) -> {
      BlockPos p = pos.immutable();
      if (c.tiles.put(p, type) != null) say.error("two block entities in one place", at + " " + p.toShortString());
      tile(p, type, tag, say);
    });
    for (int i = 0; i < c.sections.length; i++) {
      LevelChunkSection s = c.sections[i];
      if (!s.maybeHas(b -> b.getBlock() instanceof EntityBlock)) continue;
      for (int k = 0; k < 4096; k++) {
        BlockState b = s.getBlockState(k & 15, k >> 8, k >> 4 & 15);
        if (!(b.getBlock() instanceof EntityBlock e)) continue;
        BlockPos p = new BlockPos(cx * 16 + (k & 15), type.minY() + i * 16 + (k >> 8), cz * 16 + (k >> 4 & 15));
        if (!c.tiles.containsKey(p) && e.newBlockEntity(p, b) != null) say.error("block without its block entity", at + " " + p.toShortString() + " " + b);
      }
    }
  }

  private void heightmaps(String at, Chunk c, Map<Heightmap.Types, long[]> maps, Say say) {
    int height = type.height();
    int bits = Mth.ceillog2(height + 1);
    for (Heightmap.Types t : Heightmap.Types.values()) {
      long[] raw = maps.get(t);
      if (raw == null) {
        if (t.sendToClient()) say.error("heightmap missing", at + " " + t);
        continue;
      }
      if (!t.sendToClient()) {
        say.odd("heightmap that is not for clients", at + " " + t);
        continue;
      }
      int want = new SimpleBitStorage(bits, 256).getRaw().length;
      if (raw.length != want) {
        say.error("heightmap has the wrong size, the client ignores it", at + " " + t + ": " + raw.length + " longs, wants " + want);
        continue;
      }
      SimpleBitStorage got = new SimpleBitStorage(bits, 256, raw);
      for (int k = 0; k < 256; k++) {
        int y = height - 1;
        while (y >= 0) {
          LevelChunkSection s = c.sections[y >> 4];
          if (s.hasOnlyAir()) {
            y = (y >> 4 << 4) - 1;
            continue;
          }
          if (t.isOpaque().test(s.getBlockState(k & 15, y & 15, k >> 4))) break;
          y--;
        }
        if (got.get(k) != y + 1) {
          say.error("heightmap does not match the blocks", at + " " + t + " column " + (k & 15) + "," + (k >> 4) + ": got " + got.get(k) + ", blocks say " + (y + 1));
          break;
        }
      }
    }
  }

  void light(String at, ClientboundLightUpdatePacketData d, Say say) {
    int n = type.height() / 16 + 2;
    layer(at + " sky light", d.skyYMask(), d.emptySkyYMask(), d.skyUpdates(), n, say);
    layer(at + " block light", d.blockYMask(), d.emptyBlockYMask(), d.blockUpdates(), n, say);
    if (!type.hasSkyLight() && !(d.skyYMask().isEmpty() && d.emptySkyYMask().isEmpty())) say.odd("sky light in a dimension without it", at);
  }

  private static void layer(String at, java.util.BitSet mask, java.util.BitSet empty, List<byte[]> data, int n, Say say) {
    if (mask.length() > n || empty.length() > n) say.error("light for a section that does not exist", at + " " + mask + " " + empty);
    if (mask.intersects(empty)) say.error("light section both filled and empty", at + " " + mask + " " + empty);
    if (mask.cardinality() != data.size()) say.error("light arrays do not match the mask", at + " " + mask + ": " + data.size() + " arrays");
    for (byte[] b : data) {
      if (b.length != 2048) say.error("light array of the wrong size", at + ": " + b.length);
    }
  }

  /** Loads a block entity as the client does, and compares with what vanilla would have sent for it. */
  void tile(BlockPos pos, BlockEntityType<?> type, CompoundTag tag, Say say) {
    String id = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type));
    BlockState state = getBlockState(pos);
    if (!type.isValid(state)) {
      say.error("block entity " + id + " does not fit its block", pos.toShortString() + " " + state);
      return;
    }
    BlockEntity e = type.create(pos, state);
    if (e == null) {
      say.error("no block entity for " + id, pos.toShortString() + " " + state);
      return;
    }
    if (tag == null) tag = new CompoundTag();
    ProblemReporter.Collector problems = new ProblemReporter.Collector();
    e.loadWithComponents(TagValueInput.create(problems, access, tag));
    if (problems.hasAnyProblems()) say.error("block entity " + id + " has data vanilla cannot read", problems.getReport() + " in " + tag);
    CompoundTag vanilla = e.getUpdateTag(access);
    if (!vanilla.equals(tag)) say.odd("block entity " + id + " is sent other data than vanilla", "got " + tag + " vanilla " + vanilla);
  }

  boolean set(BlockPos p, BlockState s) {
    Chunk c = chunks.get(key(p.getX() >> 4, p.getZ() >> 4));
    int y = p.getY() - type.minY();
    if (c == null || y < 0 || y >= type.height()) return false;
    c.sections[y >> 4].setBlockState(p.getX() & 15, y & 15, p.getZ() & 15, s, false);
    BlockEntityType<?> t = c.tiles.get(p);
    if (t != null && !t.isValid(s)) c.tiles.remove(p);
    return true;
  }

  @Override
  public BlockEntity getBlockEntity(BlockPos pos) {
    return null;
  }

  @Override
  public BlockState getBlockState(BlockPos p) {
    Chunk c = chunks.get(key(p.getX() >> 4, p.getZ() >> 4));
    int y = p.getY() - type.minY();
    if (c == null || y < 0 || y >= type.height()) return Blocks.AIR.defaultBlockState();
    return c.sections[y >> 4].getBlockState(p.getX() & 15, y & 15, p.getZ() & 15);
  }

  @Override
  public FluidState getFluidState(BlockPos p) {
    return getBlockState(p).getFluidState();
  }

  @Override
  public int getHeight() {
    return type.height();
  }

  @Override
  public int getMinY() {
    return type.minY();
  }

  /** The highest free y above ground in a column, or the bottom of the world. */
  int top(int x, int z) {
    for (int y = type.minY() + type.logicalHeight() - 1; y >= type.minY(); y--) {
      BlockState s = getBlockState(new BlockPos(x, y, z));
      if (!s.getCollisionShape(this, new BlockPos(x, y, z)).isEmpty()) return y + 1;
    }
    return type.minY();
  }

  List<BlockPos> find(Block b, int limit) {
    List<BlockPos> out = new ArrayList<>();
    chunks.forEach((k, c) -> {
      for (int i = 0; i < c.sections.length; i++) {
        if (out.size() >= limit || !c.sections[i].maybeHas(s -> s.is(b))) continue;
        for (int n = 0; n < 4096 && out.size() < limit; n++)
          if (c.sections[i].getBlockState(n & 15, n >> 8, n >> 4 & 15).is(b))
            out.add(new BlockPos(ChunkPos.getX(k) * 16 + (n & 15), type.minY() + i * 16 + (n >> 8), ChunkPos.getZ(k) * 16 + (n >> 4 & 15)));
      }
    });
    return out;
  }
}
