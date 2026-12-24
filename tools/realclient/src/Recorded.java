import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;

/**
 * Reads what other clients of ours recorded: {@code run --recordings DIR}. DIR has {@code SCENARIO.PLAYER.rec.gz}, each a
 * row of packets: a byte (0 from the server, 1 to it), the length (4 bytes), the packet with its id. {@code tools/playtest} writes them.
 */
final class Recorded {
  record Step(boolean toServer, byte[] bytes) {}

  /** ODD things that also count here: a colleague of the real client that hid them let a real fault through. */
  private static final Set<String> COUNT = Set.of("about an entity the client does not have");

  static List<Step> read(Path f) throws Exception {
    List<Step> out = new ArrayList<>();
    try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(Files.newInputStream(f), 1 << 16)))) {
      while (true) {
        int way = in.read();
        if (way < 0) return out;
        byte[] b = new byte[in.readInt()];
        in.readFully(b);
        out.add(new Step(way == 1, b));
      }
    } catch (EOFException e) {
      throw new IllegalStateException(f + " is cut short");
    }
  }

  static Client play(Path f, Report report) throws Exception {
    String[] name = f.getFileName().toString().split("\\.");
    report.scenario = name[0];
    Client c = new Client(name[1], report);
    c.knowsPack = false; // the playtest's client asks for everything
    for (Step s : read(f)) {
      if (s.toServer()) c.sent(s.bytes());
      else c.receive(s.bytes());
    }
    return c;
  }

  /** The number of files with something a real client rejects. */
  static int run(Path dir, PrintStream out) throws Exception {
    List<Path> files;
    try (var s = Files.list(dir)) {
      files = s.filter(f -> f.toString().endsWith(".rec.gz")).sorted().toList();
    }
    if (files.isEmpty()) throw new IllegalStateException("no recordings in " + dir);
    Set<String> rejected = new TreeSet<>();
    Map<String, String> notes = new LinkedHashMap<>();
    Set<String> types = new TreeSet<>();
    Client last = null;
    long packets = 0;
    for (Path f : files) {
      Report r = new Report();
      String who = f.getFileName().toString().replaceAll("\\..*", "");
      Client c = play(f, r);
      for (var s : r.seen.entrySet()) {
        types.add(s.getKey());
        packets += s.getValue().count;
      }
      for (Report.Finding x : r.findings.values()) {
        String line = x.where + ": " + x.kind + " (" + x.count + "x), first: " + (x.detail.length() > 300 ? x.detail.substring(0, 300) + "..." : x.detail);
        if (x.level == Report.Level.ERROR || COUNT.contains(x.kind)) {
          rejected.add(who);
          out.println("REJECT " + who + ": " + line + (x.packet.isEmpty() ? "" : "\n       packet " + (x.packet.length() > 200 ? x.packet.substring(0, 200) + "..." : x.packet)));
        } else notes.merge(x.where + ": " + x.kind, who, (a, b) -> a.contains(b) ? a : a + ", " + b);
      }
      if (c.state == Client.State.PLAY && c.world != null && c.disconnected == null) last = c;
    }
    notes.forEach((k, v) -> out.println("note   " + k + " [" + v + "]"));
    int blind = last == null ? 1 : spoil(last, out);
    if (last == null) out.println("BLIND  no recording ends in the game, so nothing shows that the checks work");
    out.printf("strict client: %d recordings, %d packets of %d types; %d scenarios rejected%s%n", files.size(), packets, types.size(), rejected.size(), rejected.isEmpty() ? "" : ": " + String.join(", ", rejected));
    return rejected.size() + blind;
  }

  // ------------------------------------------------------------------ can it fail?

  /** Gives a client that has played a recording packets a real one rejects. Every one must be noticed. */
  private static int spoil(Client c, PrintStream out) {
    Report real = c.report;
    int pig = 1_000_000, arrow = 1_000_001, never = 1_000_002;
    c.report = new Report();
    c.receive(bytes(c, add(pig, EntityTypes.PIG)));
    c.receive(bytes(c, add(arrow, EntityTypes.ARROW)));
    int blind = 0;
    if (!c.report.findings.isEmpty()) {
      out.println("BLIND  refuses two good entities: " + c.report.text());
      blind++;
    }
    Map<String, byte[]> bad = new LinkedHashMap<>();
    bad.put("wakes up a pig", raw(c, "animate", b -> b.writeVarInt(pig).writeByte(0)));
    bad.put("moves an entity never sent", raw(c, "set_entity_motion", b -> {
      b.writeVarInt(never);
      Vec3.LP_STREAM_CODEC.encode(b, Vec3.ZERO);
    }));
    for (String t : List.of("animate", "hurt_animation", "projectile_power")) bad.put(t + " of an entity never sent", raw(c, t, b -> {
      b.writeVarInt(never);
      if (t.equals("animate")) b.writeByte(1);
      if (t.equals("hurt_animation")) b.writeFloat(0);
      if (t.equals("projectile_power")) b.writeDouble(0);
    }));
    bad.put("attributes of an arrow", raw(c, "update_attributes", b -> b.writeVarInt(arrow).writeVarInt(0)));
    bad.put("an entity of no type", raw(c, "add_entity", b -> {
      b.writeVarInt(never);
      b.writeUUID(new UUID(5, 5));
      b.writeVarInt(BuiltInRegistries.ENTITY_TYPE.size());
      b.writeBytes(new byte[24]); // place
      b.writeByte(0); // no movement
      b.writeBytes(new byte[4]); // turned, and no data
    }));
    bad.put("a block of no state", raw(c, "block_update", b -> b.writeBlockPos(BlockPos.ZERO).writeVarInt(net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.size())));
    bad.put("a menu of no type", raw(c, "open_screen", b -> b.writeVarInt(1).writeVarInt(BuiltInRegistries.MENU.size()).writeByte(8).writeShort(0)));
    bad.put("an item of no kind", raw(c, "set_cursor_item", b -> b.writeVarInt(1).writeVarInt(BuiltInRegistries.ITEM.size()).writeVarInt(0).writeVarInt(0)));
    bad.put("an effect of no kind", raw(c, "update_mob_effect", b -> b.writeVarInt(pig).writeVarInt(BuiltInRegistries.MOB_EFFECT.size()).writeVarInt(0).writeVarInt(20).writeByte(0)));
    bad.put("damage of no type", raw(c, "damage_event", b -> b.writeVarInt(pig).writeVarInt(c.access.lookupOrThrow(Registries.DAMAGE_TYPE).size() + 1).writeVarInt(0).writeVarInt(0).writeBoolean(false)));
    bad.put("a sound of no kind", raw(c, "sound", b -> b.writeVarInt(BuiltInRegistries.SOUND_EVENT.size() + 1).writeBytes(new byte[64])));
    bad.put("a particle of no kind", raw(c, "level_particles", b -> b.writeVarInt(BuiltInRegistries.PARTICLE_TYPE.size()).writeBytes(new byte[2 + 24 + 24 + 2])));
    bad.put("a packet of no type", new byte[] {(byte) 0xff, 0x01});
    // The same packets as they should be: noticing these would make the tests above worthless.
    Map<String, byte[]> good = new LinkedHashMap<>();
    good.put("animate", raw(c, "animate", b -> b.writeVarInt(pig).writeByte(1)));
    good.put("player waking", raw(c, "animate", b -> b.writeVarInt(c.me).writeByte(0)));
    good.put("hurt_animation", raw(c, "hurt_animation", b -> b.writeVarInt(pig).writeFloat(0)));
    good.put("projectile_power", raw(c, "projectile_power", b -> b.writeVarInt(arrow).writeDouble(0)));
    good.put("set_entity_motion", raw(c, "set_entity_motion", b -> {
      b.writeVarInt(pig);
      Vec3.LP_STREAM_CODEC.encode(b, Vec3.ZERO);
    }));
    good.put("update_attributes", raw(c, "update_attributes", b -> b.writeVarInt(pig).writeVarInt(0)));
    good.put("open_screen", raw(c, "open_screen", b -> b.writeVarInt(1).writeVarInt(0).writeByte(8).writeShort(0)));
    good.put("set_cursor_item", raw(c, "set_cursor_item", b -> b.writeVarInt(1).writeVarInt(1).writeVarInt(0).writeVarInt(0)));
    good.put("update_mob_effect", raw(c, "update_mob_effect", b -> b.writeVarInt(pig).writeVarInt(0).writeVarInt(0).writeVarInt(20).writeByte(0)));
    good.put("damage_event", raw(c, "damage_event", b -> b.writeVarInt(pig).writeVarInt(1).writeVarInt(0).writeVarInt(0).writeBoolean(false)));
    for (var g : good.entrySet()) {
      Set<String> seen = noticed(c, g.getValue());
      if (seen.isEmpty()) {
        // One byte too many at the end of a good packet.
        bad.put("a byte too many: " + g.getKey(), Arrays.copyOf(g.getValue(), g.getValue().length + 1));
        continue;
      }
      out.println("BLIND  refuses a good " + g.getKey() + ": " + seen);
      blind++;
    }
    for (var b : bad.entrySet()) {
      Set<String> seen = noticed(c, b.getValue());
      if (System.getenv("RECORDED_WHY") != null) out.println("why    " + b.getKey() + ": " + seen);
      if (!seen.isEmpty()) continue;
      out.println("BLIND  does not notice: " + b.getKey());
      blind++;
    }
    int tried = bad.size() + 1;
    // Another dimension: the client drops all it knew.
    CommonPlayerSpawnInfo in = new CommonPlayerSpawnInfo(c.access.lookupOrThrow(Registries.DIMENSION_TYPE).getAny().orElseThrow(), other(c), net.minecraft.world.level.GameType.SURVIVAL, java.util.Optional.empty(), false, java.util.Optional.empty(), 0, 63);
    c.receive(bytes(c, new ClientboundRespawnPacket(in, (byte) 0)));
    if (noticed(c, good.get("animate")).isEmpty()) {
      out.println("BLIND  does not notice: an entity from before a change of dimension");
      blind++;
    }
    c.report = real;
    out.printf("strict client: %d of %d wrong packets noticed, %d good ones taken%n", tried - Math.min(blind, tried), tried, good.size());
    return blind;
  }

  private static ResourceKey<net.minecraft.world.level.Level> other(Client c) {
    return c.world.name.equals("minecraft:the_nether") ? net.minecraft.world.level.Level.OVERWORLD : net.minecraft.world.level.Level.NETHER;
  }

  /** What the client says about a packet and counts. */
  private static Set<String> noticed(Client c, byte[] raw) {
    Report was = c.report;
    c.report = new Report();
    c.receive(raw);
    Set<String> out = new TreeSet<>();
    for (Report.Finding f : c.report.findings.values()) if (f.level == Report.Level.ERROR || COUNT.contains(f.kind)) out.add(f.kind);
    if (c.disconnected != null) out.add(c.disconnected);
    c.disconnected = null;
    c.report = was;
    return out;
  }

  private static ClientboundAddEntityPacket add(int id, EntityType<?> type) {
    return new ClientboundAddEntityPacket(id, new UUID(7, id), 0, 0, 0, 0, 0, type, 0, Vec3.ZERO, 0);
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static byte[] bytes(Client c, Packet<?> p) {
    ByteBuf b = Unpooled.buffer();
    ((net.minecraft.network.codec.StreamCodec) GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(c.access)).codec()).encode(b, p);
    return Arrays.copyOf(b.array(), b.readableBytes());
  }

  private static byte[] raw(Client c, String type, Consumer<RegistryFriendlyByteBuf> body) {
    int[] id = {-1};
    GameProtocols.CLIENTBOUND_TEMPLATE.details().listPackets((t, n) -> {
      if (t.id().getPath().equals(type)) id[0] = n;
    });
    if (id[0] < 0) throw new IllegalStateException("no packet " + type);
    RegistryFriendlyByteBuf b = new RegistryFriendlyByteBuf(Unpooled.buffer(), c.access);
    b.writeVarInt(id[0]);
    body.accept(b);
    return Arrays.copyOf(b.array(), b.readableBytes());
  }
}
