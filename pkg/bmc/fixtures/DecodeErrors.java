// What vanilla 26.4.1's own packet pipeline makes of good, damaged and hostile frames, for recorded_net_tests.blood. No server runs: the decoders stand in an EmbeddedChannel.
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/bmc/fixtures/DecodeErrors.java \
//     pkg/mcproto/fixtures/inputs.tsv ~/.cache/bmc-ref/fixtures/bmc/decode_errors.tsv
// Output: state, compression threshold (-1 for none), the bytes, and what came of them: `ok NAMES`, `wait`
// (more bytes are needed) or the exception's text, which a client is shown after "Internal Exception: ".
import io.netty.buffer.*;
import io.netty.channel.*;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.*;
import java.util.zip.Deflater;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.handshake.HandshakeProtocols;
import net.minecraft.network.protocol.login.LoginProtocols;
import net.minecraft.network.protocol.status.StatusProtocols;
import net.minecraft.server.Bootstrap;

public class DecodeErrors {
    static final Map<String, ProtocolInfo<?>> INFO = new HashMap<>();
    static final Set<String> SEEN = new HashSet<>();
    static final StringBuilder OUT = new StringBuilder();
    static final HexFormat HEX = HexFormat.of();

    static byte[] varint(int v) { ByteBuf b = Unpooled.buffer(); VarInt.write(b, v); return ByteBufUtil.getBytes(b); }
    static byte[] cat(byte[]... parts) { var o = new ByteArrayOutputStream(); for (byte[] p : parts) o.writeBytes(p); return o.toByteArray(); }
    static byte[] frame(byte[] b) { return cat(varint(b.length), b); }
    static byte[] deflate(byte[] b) { Deflater d = new Deflater(); d.setInput(b); d.finish(); byte[] t = new byte[b.length * 2 + 100]; return Arrays.copyOf(t, d.deflate(t)); }

    static void run(String state, int threshold, byte[] stream) {
        if (!SEEN.add(state + threshold + HEX.formatHex(stream))) return;
        List<String> names = new ArrayList<>(); String[] error = {null};
        EmbeddedChannel ch = new EmbeddedChannel();
        ch.pipeline().addLast("splitter", new Varint21FrameDecoder(null));
        if (threshold >= 0) ch.pipeline().addLast("decompress", new CompressionDecoder(threshold, true));
        ch.pipeline().addLast("decoder", new PacketDecoder<>(INFO.get(state))).addLast(new ChannelInboundHandlerAdapter() {
            @Override public void channelRead(ChannelHandlerContext c, Object m) { if (error[0] == null) names.add(((Packet<?>) m).type().id().getPath()); }
            @Override public void exceptionCaught(ChannelHandlerContext c, Throwable t) { if (error[0] == null) error[0] = t instanceof SkipPacketException ? "skip" : t.toString(); }
        });
        try { ch.writeInbound(Unpooled.wrappedBuffer(stream)); } catch (Throwable t) { if (error[0] == null) error[0] = t.toString(); }
        String said = error[0] != null ? error[0] : names.isEmpty() ? "wait" : "ok " + String.join(" ", names);
        OUT.append(state).append('\t').append(threshold).append('\t').append(HEX.formatHex(stream)).append('\t').append(said.replaceAll("[\\t\\r\\n]", " ")).append('\n');
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        RegistryAccess ra = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        INFO.put("handshake", HandshakeProtocols.SERVERBOUND); INFO.put("status", StatusProtocols.SERVERBOUND); INFO.put("login", LoginProtocols.SERVERBOUND);
        INFO.put("configuration", ConfigurationProtocols.SERVERBOUND);
        INFO.put("play", GameProtocols.SERVERBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(ra), new GameProtocols.Context() {
            public boolean hasInfiniteMaterials() { return true; } public boolean canUseCommandBlocks() { return true; } }));
        Random r = new Random(26);
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            String[] p = line.split("\t", -1);
            if (!p[0].endsWith("_serverbound")) continue;
            String state = p[0].replace("_serverbound", ""); byte[] id = varint(Integer.parseInt(p[2])), body = HEX.parseHex(p[4]);
            byte[] whole = cat(id, body);
            run(state, -1, frame(whole)); run(state, 64, frame(cat(varint(0), whole)));
            if (whole.length >= 64) run(state, 64, frame(cat(varint(whole.length), deflate(whole))));
            for (int extra : new int[] {1, 2, 300}) run(state, -1, frame(cat(whole, new byte[extra])));
            for (int cut = 0; cut < body.length; cut += 1 + body.length / 12) run(state, -1, frame(cat(id, Arrays.copyOf(body, cut))));
            for (int k = 0; k < 40 && body.length > 0; k++) {
                byte[] b = body.clone(); for (int n = 1 + r.nextInt(3); n > 0; n--) b[r.nextInt(3) == 0 ? r.nextInt(b.length) : r.nextInt(Math.min(b.length, 24))] = (byte) (r.nextBoolean() ? r.nextInt(256) : r.nextInt(4));
                run(state, -1, frame(cat(id, b)));
            }
        }
        for (String state : List.of("handshake", "status", "login", "configuration", "play")) {
            for (int id : new int[] {-1, 11, 69, 70, 99, 127, 128, 300, Integer.MAX_VALUE, Integer.MIN_VALUE}) run(state, -1, frame(varint(id)));
            for (String s : List.of("00", "ffffff7f", "80808000", "808000", "8000", "80", "ffff7f", "05", "01ff", "02ffff", "05ffffffffff", "06ffffffffffff", "0680808080807f", "058080808010", "05808080807f"))
                run(state, -1, HEX.parseHex(s));
        }
        // A play packet that fits any size: a command.
        byte[] small = cat(varint(7), varint(4), "help".getBytes()), big = cat(varint(7), varint(300), "x".repeat(300).getBytes()), zip = deflate(big);
        int n = big.length; String st = "play";
        run(st, 256, frame(cat(varint(0), big))); run(st, 0, frame(cat(varint(0), small))); run(st, 256, frame(cat(varint(n), zip)));
        run(st, 256, frame(cat(varint(n), zip, new byte[5]))); run(st, 256, frame(cat(varint(small.length), deflate(small)))); run(st, 0, frame(cat(varint(small.length), deflate(small))));
        for (int lie : new int[] {1, 255, 256, n - 1, n + 1, 5000, 8388608, 8388609, Integer.MAX_VALUE, -1, Integer.MIN_VALUE}) run(st, 256, frame(cat(varint(lie), zip)));
        for (int cut : new int[] {0, 1, 2, 3, 5, zip.length / 2, zip.length - 5, zip.length - 4, zip.length - 1}) run(st, 256, frame(cat(varint(n), Arrays.copyOf(zip, cut))));
        for (int at = 0; at < zip.length; at++) for (int x : new int[] {1, 0x80, 0xff}) { byte[] z = zip.clone(); z[at] ^= (byte) x; run(st, 256, frame(cat(varint(n), z))); }
        run(st, 256, frame(varint(0))); run(st, 256, frame(varint(n))); run(st, 256, HEX.parseHex("0180"));
        for (int k = 0; k < 60; k++) { byte[] b = new byte[r.nextInt(60)]; r.nextBytes(b); if (b.length > 2 && k % 2 == 0) { b[0] = 0x78; b[1] = (byte) 0x9c; } run(st, 256, frame(cat(varint(n), b))); }
        Files.writeString(Path.of(args[1]), OUT);
        System.exit(0);
    }
}
