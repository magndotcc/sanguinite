import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.handshake.ClientIntent;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.handshake.HandshakeProtocols;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.network.protocol.status.ClientboundStatusResponsePacket;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.network.protocol.status.ServerboundStatusRequestPacket;
import net.minecraft.network.protocol.status.StatusProtocols;

/** The ping of the server list. */
final class Status {
  @SuppressWarnings({"unchecked", "rawtypes"})
  private static void send(Wire w, ProtocolInfo<?> p, Packet<?> packet) throws Exception {
    ByteBuf b = Unpooled.buffer();
    ((net.minecraft.network.codec.StreamCodec) p.codec()).encode(b, packet);
    byte[] d = new byte[b.readableBytes()];
    b.readBytes(d);
    w.send(d);
  }

  private static Packet<?> read(Main m, Wire w) throws Exception {
    byte[][] got = new byte[1][];
    long end = System.nanoTime() + 5_000_000_000L;
    while (got[0] == null && System.nanoTime() < end && !w.ended()) {
      got[0] = w.next();
      Thread.sleep(1);
    }
    if (got[0] == null) throw new Main.Failed("no answer to the ping");
    ByteBuf b = Game.buf(got[0]);
    Packet<?> p = (Packet<?>) StatusProtocols.CLIENTBOUND.codec().decode(b);
    String name = "status " + p.type().id();
    Report.Seen s = m.report.seen.computeIfAbsent(name, k -> new Report.Seen());
    s.count++;
    s.bytes += got[0].length;
    if (b.isReadable()) m.report.add(Report.Level.ERROR, name, "bytes left over", "" + b.readableBytes(), got[0]);
    return p;
  }

  static void ping(Main m, int port) throws Exception {
    try (Wire w = new Wire("127.0.0.1", port)) {
      send(w, HandshakeProtocols.SERVERBOUND, new ClientIntentionPacket(779, "127.0.0.1", port, ClientIntent.STATUS));
      send(w, StatusProtocols.SERVERBOUND, ServerboundStatusRequestPacket.INSTANCE);
      ServerStatus s = ((ClientboundStatusResponsePacket) read(m, w)).status();
      if (s.version().isEmpty() || s.version().get().protocol() != 779 || !s.version().get().name().equals("26.4.1") || s.players().isEmpty())
        m.report.add(Report.Level.ERROR, "status", "wrong answer to the ping", s.toString(), null);
      if (!s.description().getString().equals("two\nlines")) m.report.add(Report.Level.ERROR, "status", "another description than in the settings", s.description().getString(), null);
      send(w, StatusProtocols.SERVERBOUND, new ServerboundPingRequestPacket(1234567890123L));
      if (((ClientboundPongResponsePacket) read(m, w)).time() != 1234567890123L) m.report.add(Report.Level.ERROR, "status", "another time in the pong", "", null);
    }
  }
}
