// Records what vanilla's own maps (MapItemSavedData and MapItem) answer, for ../*_tests.blood. No server is
// started: levels, chunks, players and frames are empty shells, made without their constructors, and the land
// is a formula that ../land_tests.blood has too.
// usage: tools/java -Xmx1g -cp <vanilla's classpath> Maps OUT_DIR SEED SESSIONS   (with mcadv/tools/Record.java)
//   sessions.jsonl  first the kinds of marks, all states' colours and the states the land is made of; then a map
//                   a line: what happened to it, step by step, with every packet
//   fresh.jsonl     where new maps lie
//   previews.jsonl  explorers' maps
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.*;
import net.minecraft.world.phys.Vec3;

public class Maps extends Record {
  static BlockState[] solid, clear, wet;
  static int grain, epoch, damp;
  static boolean holes;
  static Holder<Biome> sea, shore;

  // Of the last column, asked for again and again.
  static int nx, nz, ne, ng = -1, held;
  static int noise(int x, int z) {
    if (x != nx || z != nz || epoch != ne || grain != ng) { nx = x; nz = z; ne = epoch; ng = grain; held = fresh(x, z); }
    return held;
  }
  static int fresh(int x, int z) {
    x >>= grain; z >>= grain;
    int h = x * 73428767 ^ z * 912931 ^ epoch * 15485863;
    h ^= h >>> 13;
    h *= 1274126177;
    return h ^ h >>> 16;
  }
  static int top(int min, int x, int z) {
    int h = noise(x, z);
    return switch (h >>> 28) { case 0 -> min - 1; case 1 -> min + 5; case 9 -> min + 1 + (h >>> 4 & 7); default -> min + 70 + (h & 7) + (x >> 3 & 3); };
  }
  static BlockState block(int min, int x, int y, int z) {
    int h = noise(x, z), k = top(min, x, z) - y, deep = (h >>> 4) % 14 + 1;
    if (k < 0) return Blocks.AIR.defaultBlockState();
    BlockState under = solid[(h >>> 8) % solid.length], over = clear[(h >>> 4) % clear.length], sea = wet[(h >>> 12) % wet.length], water = Blocks.WATER.defaultBlockState();
    return switch (h >>> 28) {
      case 1 -> over;
      case 2, 3, 4, 5 -> k == 0 ? sea : k < deep ? water : under;
      case 6 -> k < 1 + (h >>> 4) % 4 ? Blocks.LAVA.defaultBlockState() : under;
      case 7 -> k < 1 + (h >>> 4) % 4 ? over : under;
      case 8 -> k < 2 ? over : k < 2 + deep ? sea : under;
      case 9 -> water;
      default -> under;
    };
  }

  static class Land extends LevelChunk {
    int cx, cz, min;
    Land() { super((Level) null, null); }
    @Override public boolean isEmpty() { return holes && (cx * 31 + cz * 17 & 7) == 0; }
    @Override public int getHeight(Heightmap.Types t, int x, int z) {
      if (t != Heightmap.Types.WORLD_SURFACE || x >> 4 != cx || z >> 4 != cz) throw new IllegalStateException();
      return top(min, x, z);
    }
    @Override public BlockState getBlockState(BlockPos p) {
      if (p.getX() >> 4 != cx || p.getZ() >> 4 != cz || p.getY() < min) throw new IllegalStateException();
      return block(min, p.getX(), p.getY(), p.getZ());
    }
  }
  static class World extends ServerLevel {
    ResourceKey<Level> name; DimensionType type; long time; Map<BlockPos, BlockEntity> banners; MapItemSavedData data; Land last;
    World() { super(null, null, null, null, null, null, null, false); }
    @Override public ResourceKey<Level> dimension() { return name; }
    @Override public DimensionType dimensionType() { return type; }
    @Override public int getMinY() { return type.minY(); }
    @Override public long getGameTime() { return time; }
    @Override public int getSeaLevel() { return 63; }
    @Override public BlockEntity getBlockEntity(BlockPos p) { return banners.get(p); }
    @Override public MapItemSavedData getMapData(MapId id) { return data; }
    @Override public LevelChunk getChunk(int x, int z) {
      if (last != null && last.cx == x && last.cz == z) return last;
      try { last = make(Land.class); } catch (Exception e) { throw new RuntimeException(e); }
      last.cx = x; last.cz = z; last.min = type.minY();
      return last;
    }
    @Override public Holder<Biome> getBiome(BlockPos p) {
      if (p.getY() != 63) throw new IllegalStateException();
      boolean yes = (noise(p.getX(), p.getZ()) >>> 20 & 15) < damp;
      return yes ? sea : shore;
    }
  }
  static class Hero extends ServerPlayer {
    World at; Inventory bag; boolean hidden; String called;
    Hero() { super(null, null, null, null); }
    @Override public ServerLevel level() { return at; }
    @Override public Inventory getInventory() { return bag; }
    @Override public String getPlainTextName() { return called; }
    @Override public ItemStack getItemBySlot(EquipmentSlot s) {
      // What is in a hand doesn't hide its holder.
      return s == EquipmentSlot.HEAD && hidden || s == EquipmentSlot.MAINHAND ? new ItemStack(Items.CARVED_PUMPKIN) : ItemStack.EMPTY;
    }
  }
  static class Frame extends ItemFrame {
    Direction way; BlockPos where;
    Frame() { super((EntityType<? extends ItemFrame>) null, null); }
    @Override public Direction getDirection() { return way; }
    @Override public BlockPos getPos() { return where; }
  }

  static World[] worlds = new World[3];
  static Hero[] heroes;
  static World world(int i) throws Exception {
    World w = make(World.class);
    w.name = List.of(Level.OVERWORLD, Level.NETHER, Level.END).get(i);
    w.type = access.lookupOrThrow(Registries.DIMENSION_TYPE).getValueOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, w.name.identifier()));
    w.banners = new HashMap<>();
    return w;
  }

  static String sum(byte[] b) {
    long h = 0xcbf29ce484222325L;
    for (byte x : b) h = (h ^ (x & 255)) * 0x100000001b3L;
    return String.format("%d:%016x", b.length, h);
  }
  static JsonElement told(MapItemSavedData m, MapId id, Hero h) {
    var p = (ClientboundMapItemDataPacket) m.getUpdatePacket(id, h);
    if (p == null) return JsonNull.INSTANCE;
    var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
    ClientboundMapItemDataPacket.STREAM_CODEC.encode(b, p);
    byte[] all = ByteBufUtil.getBytes(b);
    return new JsonPrimitive(all.length <= 400 ? HexFormat.of().formatHex(all) : sum(all));
  }
  static String named(Component c) {
    var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
    ComponentSerialization.TRUSTED_STREAM_CODEC.encode(b, c);
    return hex(b);
  }
  static JsonArray saved(MapItemSavedData m) throws Exception {
    var ops = access.createSerializationContext(NbtOps.INSTANCE);
    CompoundTag t = (CompoundTag) MapItemSavedData.CODEC.encodeStart(ops, m).getOrThrow();
    JsonArray banners = new JsonArray(), frames = new JsonArray(), all = new JsonArray();
    for (Tag x : t.getListOrEmpty("banners")) {
      MapBanner b = MapBanner.CODEC.parse(ops, x).getOrThrow();
      banners.add(b.pos().getX() + " " + b.pos().getY() + " " + b.pos().getZ() + " " + b.color().getId() + " " + (b.name().isPresent() ? named(b.name().get()) : "-"));
    }
    for (Tag x : t.getListOrEmpty("frames")) {
      MapFrame f = MapFrame.CODEC.parse(ops, x).getOrThrow();
      frames.add(f.pos().getX() + " " + f.pos().getY() + " " + f.pos().getZ() + " " + f.rotation() + " " + f.entityId());
    }
    all.add(banners); all.add(frames);
    all.add(sum(m.colors));
    all.add(m.dimension.identifier() + " " + m.centerX + " " + m.centerZ + " " + m.scale + " " + get(MapItemSavedData.class, m, "trackingPosition") + " " + get(MapItemSavedData.class, m, "unlimitedTracking") + " " + m.locked);
    return all;
  }

  static final String[] WORDS = { "Base", "", "Ünï ☃", "a \"b\"\n", "The End?" };
  static Component word() {
    MutableComponent c = Component.literal(WORDS[r.nextInt(WORDS.length)]);
    if (r.nextInt(3) == 0) c = c.withStyle(net.minecraft.ChatFormatting.values()[r.nextInt(16)]);
    if (r.nextInt(6) == 0) c = Component.translatable("block.minecraft.banner").append(c);
    return c;
  }

  static MapItemSavedData map;
  static JsonArray ops;
  static void note(Object... of) {
    JsonArray a = new JsonArray();
    for (Object o : of) a.add(o == null ? JsonNull.INSTANCE : o instanceof JsonElement e ? e : o instanceof Number n ? new JsonPrimitive(n) : o instanceof Boolean b ? new JsonPrimitive(b) : new JsonPrimitive((String) o));
    ops.add(a);
  }
  static double near(int center, int scale) {
    double half = 64 << scale;
    return switch (r.nextInt(12)) {
      case 0 -> center + (r.nextDouble() * 2 - 1) * half * 6;
      case 1 -> center + (r.nextBoolean() ? half : -half) * (r.nextBoolean() ? 1 : 5) + (r.nextInt(9) - 4) * (1 << scale) / 2.0;
      case 2 -> r.nextInt(6) == 0 ? r.nextInt(60000001) - 30000000 : center + r.nextInt(5) - 2;
      default -> center + (r.nextDouble() * 2 - 1) * half;
    };
  }
  static void place(Hero h, int i) throws Exception {
    double x = near(map.centerX, map.scale), z = near(map.centerZ, map.scale);
    float yaw = r.nextInt(4) == 0 ? (r.nextInt(65) - 32) * 11.25f : (r.nextFloat() * 2 - 1) * 720;
    set(Entity.class, h, "position", new Vec3(x, 64, z));
    h.setYRot(yaw);
    note("p", i, x, z, h.getYRot());
  }
  static void carry(Hero h, ItemStack map, boolean has) {
    h.bag.clearContent();
    h.bag.setItem(3, new ItemStack(Items.FILLED_MAP));
    if (has) h.bag.setItem(r.nextInt(36), map);
  }
  static BlockPos spot() { return new BlockPos((int) Math.floor(near(map.centerX, map.scale)), r.nextInt(300) - 64, (int) Math.floor(near(map.centerZ, map.scale))); }
  static void hang(World w, BlockPos p, boolean there) throws Exception {
    if (!there) { w.banners.remove(p); note("b", p.getX(), p.getY(), p.getZ(), -1, null); return; }
    DyeColor c = DyeColor.byId(r.nextInt(16));
    Component name = r.nextInt(3) == 0 ? word() : null;
    BannerBlockEntity b = new BannerBlockEntity(p, Blocks.BANNER.pick(c).defaultBlockState(), c);
    set(BannerBlockEntity.class, b, "name", name);
    w.banners.put(p, b);
    note("b", p.getX(), p.getY(), p.getZ(), c.getId(), name == null ? null : named(name));
  }

  static JsonObject session(int n) throws Exception {
    boolean crowd = n % 40 == 7;
    int dim = r.nextInt(5) < 3 ? 0 : 1 + r.nextInt(2), scale = r.nextInt(crowd ? 2 : 5);
    grain = r.nextInt(5); epoch = r.nextInt(1000); holes = r.nextInt(3) == 0;
    for (int i = 0; i < 3; i++) worlds[i] = world(i);
    World w = worlds[dim];
    long time = r.nextInt(4) == 0 ? r.nextLong() >>> 1 : r.nextInt(100000);
    for (World x : worlds) x.time = time;
    JsonObject o = new JsonObject();
    ops = new JsonArray();
    int x = r.nextInt(3) == 0 ? r.nextInt(40000000) - 20000000 : r.nextInt(5000) - 2500, z = r.nextInt(5000) - 2500;
    boolean track = crowd || r.nextInt(6) != 0, unlimited = r.nextInt(3) == 0;
    MapId id = new MapId(r.nextInt(3) == 0 ? r.nextInt(100000) : r.nextInt(20));
    map = MapItemSavedData.createFresh(x, z, (byte) scale, track, unlimited, w.name);
    o.addProperty("dim", dim); o.addProperty("x", x); o.addProperty("z", z); o.addProperty("scale", scale); o.addProperty("track", track); o.addProperty("unlimited", unlimited);
    o.addProperty("id", id.id()); o.addProperty("grain", grain); o.addProperty("epoch", epoch); o.addProperty("holes", holes); o.addProperty("time", time);
    ItemStack held = new ItemStack(Items.FILLED_MAP);
    held.set(DataComponents.MAP_ID, id);
    if (r.nextInt(2) == 0) {
      CompoundTag t = new CompoundTag();
      var kinds = BuiltInRegistries.MAP_DECORATION_TYPE;
      for (int i = r.nextInt(5); i >= 0; i--) {
        CompoundTag d = new CompoundTag();
        d.putString("type", kinds.getKey(kinds.byId(r.nextInt(kinds.size()))).toString());
        d.putDouble("x", near(map.centerX, scale)); d.putDouble("z", near(map.centerZ, scale)); d.putFloat("rotation", (r.nextFloat() * 2 - 1) * 400);
        t.put(List.of("+", "village", "Trial", "a b", "zz9", "monument", "ü").get(r.nextInt(7)), d);
      }
      held.set(DataComponents.MAP_DECORATIONS, MapDecorations.CODEC.parse(NbtOps.INSTANCE, t).getOrThrow());
      ByteBuf b = Unpooled.buffer();
      NbtIo.writeAnyTag(t, new ByteBufOutputStream(b));
      o.addProperty("marks", hex(b));
    }
    heroes = new Hero[4];
    for (int i = 0; i < 4; i++) {
      Hero h = heroes[i] = make(Hero.class);
      h.setId(i + 1);
      h.called = List.of("Steve", "Alex", "frame-5", "Bo").get(i);
      h.bag = new Inventory(h, new EntityEquipment());
      h.at = worlds[r.nextInt(6) == 0 ? r.nextInt(3) : dim];
      note("d", i, List.of(worlds).indexOf(h.at));
      place(h, i);
      boolean has = r.nextInt(4) != 0;
      carry(h, held, has);
      note("has", i, has);
    }
    List<BlockPos> hung = new ArrayList<>();
    BlockPos[] walls = new BlockPos[4];
    for (int i = 0; i < 4; i++) walls[i] = spot();
    if (crowd) for (int i = 0; i < 280; i++) {
      BlockPos p = new BlockPos(map.centerX + r.nextInt(100 << scale) - (50 << scale), 64, map.centerZ + r.nextInt(100 << scale) - (50 << scale));
      hang(w, p, true); hung.add(p);
      note("tb", p.getX(), p.getY(), p.getZ(), map.toggleBanner(w, p));
    }
    int steps = crowd ? 40 : 70 + r.nextInt(90), who = 0;
    for (int s = 0; s < steps; s++) {
      int what = r.nextInt(100);
      Hero h = heroes[who];
      if (what < 62) {
        // Mostly the same one, for the scan to go on.
        if (r.nextInt(5) == 0) who = r.nextInt(4);
        h = heroes[who];
        Frame f = null;
        JsonElement hung2 = JsonNull.INSTANCE;
        if (r.nextInt(6) == 0) {
          f = make(Frame.class);
          int at = r.nextInt(4);
          f.where = walls[at]; f.way = Direction.values()[r.nextInt(3) == 0 ? r.nextInt(6) : 3]; f.setId(r.nextInt(3) == 0 ? 5 + r.nextInt(6) : 20 + at);
          JsonArray a = new JsonArray();
          a.add(f.where.getX()); a.add(f.where.getY()); a.add(f.where.getZ()); a.add(f.way.get2DDataValue()); a.add(f.getId());
          hung2 = a;
        }
        boolean hand = f == null && r.nextInt(4) != 0;
        int times = hand && !crowd && r.nextInt(3) == 0 ? 1 + r.nextInt(16) : 1;
        map.tickCarriedBy(h, held, f);
        for (int i = 0; i < times; i++) if (hand && !map.locked) ((MapItem) Items.FILLED_MAP).update(h.at, h, map);
        note("t", who, hung2, hand ? times : 0, map.isDirty());
        if (r.nextInt(5) != 0) note("u", who, told(map, id, h));
      } else if (what < 70) place(h, who);
      else if (what < 73) { boolean has = r.nextInt(3) != 0; carry(h, held, has); note("has", who, has); }
      else if (what < 75) { h.hidden = !h.hidden; note("hide", who, h.hidden); }
      else if (what < 77) { boolean gone = !h.isRemoved(); set(Entity.class, h, "removalReason", gone ? Entity.RemovalReason.DISCARDED : null); note("gone", who, gone); }
      else if (what < 78) { h.at = worlds[r.nextInt(2) == 0 ? r.nextInt(3) : dim]; note("d", who, List.of(worlds).indexOf(h.at)); }
      else if (what < 82) { if (r.nextInt(3) == 0) epoch++; else epoch ^= 1; note("epoch", epoch); }
      else if (what < 84) { long t = time + r.nextInt(100000); for (World y : worlds) y.time = t; note("time", t); }
      else if (what < 92) {
        BlockPos p = !hung.isEmpty() && r.nextInt(3) != 0 ? hung.get(r.nextInt(hung.size())) : spot();
        if (!hung.contains(p)) hung.add(p);
        if (r.nextInt(3) != 0) hang(w, p, r.nextInt(4) != 0);
        if (r.nextInt(5) != 0) note("tb", p.getX(), p.getY(), p.getZ(), map.toggleBanner(w, p));
      } else if (what < 95) {
        int at = r.nextInt(4), e = r.nextInt(3) == 0 ? 5 + r.nextInt(6) : 20 + at;
        map.removedFromFrame(walls[at], e);
        note("lf", walls[at].getX(), walls[at].getY(), walls[at].getZ(), e);
      } else if (what < 96) { map = map.locked(); note("lock"); }
      else if (what < 97) { if (r.nextInt(3) == 0) { map = map.scaled(); note("zoom"); } }
      else if (what < 98) { map.setDirty(false); note("clean"); }
      else {
        note("save", saved(map));
        if (r.nextBoolean()) {
          var nbt = access.createSerializationContext(NbtOps.INSTANCE);
          map = MapItemSavedData.CODEC.parse(nbt, MapItemSavedData.CODEC.encodeStart(nbt, map).getOrThrow()).getOrThrow();
          note("load");
        }
      }
    }
    note("save", saved(map));
    o.add("ops", ops);
    return o;
  }

  static BlockState[] some(int n, java.util.function.Predicate<BlockState> of) {
    List<BlockState> l = new ArrayList<>();
    for (BlockState s : Block.BLOCK_STATE_REGISTRY) if (of.test(s)) l.add(s);
    Collections.shuffle(l, r);
    return l.subList(0, Math.min(n, l.size())).toArray(BlockState[]::new);
  }
  static JsonArray ids(BlockState[] l) { JsonArray a = new JsonArray(); for (BlockState s : l) a.add(Block.getId(s)); return a; }

  static void lines(Path p, List<String> l) throws Exception { Files.write(p, l); System.out.println("RECORDED " + System.nanoTime() / 1000000000 % 1000 + "s " + p.getFileName() + " " + l.size()); }

  public static void main(String[] a) throws Exception {
    net.minecraft.SharedConstants.tryDetectVersion();
    net.minecraft.server.Bootstrap.bootStrap();
    r = new Random(Long.parseLong(a[1]));
    load();
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(access).forEach(c -> c.apply());
    Path dir = Path.of(a[0]);
    Files.createDirectories(dir);

    System.out.println("RECORDED " + System.nanoTime() / 1000000000 % 1000 + "s loaded");
    for (var b : access.lookupOrThrow(Registries.BIOME).listElements().toList()) if (b.is(net.minecraft.tags.BiomeTags.WATER_ON_MAP_OUTLINES)) sea = b; else shore = b;
    solid = some(300, s -> true);
    clear = some(12, s -> s.getMapColor(null, BlockPos.ZERO) == MapColor.NONE);
    wet = some(24, s -> !s.getFluidState().isEmpty());
    wet[0] = Blocks.WATER.defaultBlockState();
    for (int i = 1; i < 10; i++) wet[i] = Blocks.WATER.defaultBlockState();
    JsonObject first = new JsonObject();
    JsonArray kinds = new JsonArray();
    for (var k : BuiltInRegistries.MAP_DECORATION_TYPE) kinds.add(BuiltInRegistries.MAP_DECORATION_TYPE.getKey(k) + " " + k.trackCount());
    first.add("kinds", kinds);
    first.add("solid", ids(solid)); first.add("clear", ids(clear)); first.add("wet", ids(wet));
    StringBuilder colors = new StringBuilder();
    var correct = MapItem.class.getDeclaredMethod("getCorrectStateForFluidBlock", Level.class, BlockState.class, BlockPos.class);
    correct.setAccessible(true);
    for (BlockState s : Block.BLOCK_STATE_REGISTRY)
      colors.append(String.format("%02x%02x%s", s.getMapColor(null, BlockPos.ZERO).id, ((BlockState) correct.invoke(Items.FILLED_MAP, null, s, BlockPos.ZERO)).getMapColor(null, BlockPos.ZERO).id, s.getFluidState().isEmpty() ? "0" : "1"));
    first.addProperty("colors", colors.toString());
    List<String> out = new ArrayList<>();
    out.add(first.toString());
    int sessions = Integer.parseInt(a[2]);
    for (int i = 0; i < sessions; i++) { out.add(session(i).toString()); if (i % 100 == 99) System.out.println("SAY " + System.nanoTime() / 1000000000 % 1000 + "s session " + i); }
    lines(dir.resolve("sessions.jsonl"), out);

    out = new ArrayList<>();
    for (int i = 0; i < 20000; i++) {
      double lim = i % 4 == 0 ? 3e7 : i % 4 == 1 ? 1e10 : 3000;
      double x = i % 3 == 0 ? r.nextInt(200) * 64 - 6400 : (r.nextDouble() * 2 - 1) * lim, z = (r.nextDouble() * 2 - 1) * lim;
      byte s = (byte) r.nextInt(5);
      MapItemSavedData m = MapItemSavedData.createFresh(x, z, s, true, false, Level.OVERWORLD), n = m.scaled();
      out.add("[" + x + "," + z + "," + s + "," + m.centerX + "," + m.centerZ + "," + n.centerX + "," + n.centerZ + "," + n.scale + "]");
    }
    lines(dir.resolve("fresh.jsonl"), out);

    out = new ArrayList<>();
    for (int i = 0; i < 400; i++) {
      World w = world(0);
      int scale = i % 5, x = r.nextInt(20000) - 10000, z = r.nextInt(20000) - 10000;
      grain = r.nextInt(8); epoch = i; damp = 1 + r.nextInt(16);
      w.data = MapItemSavedData.createFresh(x, z, (byte) scale, true, true, w.name);
      MapItem.renderBiomePreviewMap(w, new ItemStack(Items.FILLED_MAP));
      ItemStack s = new ItemStack(Items.FILLED_MAP);
      s.set(DataComponents.MAP_ID, new MapId(1));
      MapItem.renderBiomePreviewMap(w, s);
      out.add("[" + x + "," + z + "," + scale + "," + grain + "," + epoch + "," + damp + ",\"" + sum(w.data.colors) + "\"]");
    }
    lines(dir.resolve("previews.jsonl"), out);
    System.exit(0);
  }
}
