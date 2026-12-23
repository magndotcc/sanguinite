// Vanilla 26.4.1 packet fixture oracle for mcproto.
//
// Usage:
//   RAI=$(cat /tmp/mc-oracle/classpath.txt)
//   /usr/lib/jvm/java-25-openjdk-amd64/bin/java -cp "$RAI" \
//       pkg/mcproto/fixtures/Fixtures.java <input.tsv> <output.tsv>
//
// Input lines: key<TAB>packet_name<TAB>protocol_id<TAB>packet_class<TAB>hex_body
// Each hex_body is decoded with the vanilla packet class's STREAM_CODEC, required
// to consume every byte, and re-encoded with the same STREAM_CODEC. Output lines:
// key<TAB>packet_name<TAB>protocol_id<TAB>hex_body<TAB>status
// status is "ok" or "err:<exception>". The generated hex is vanilla-verified.

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.Bootstrap;

public class Fixtures {
    static byte[] unhex(String s) {
        int n = s.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        List<String> lines = Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder();
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        RegistryAccess ra = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        for (String line : lines) {
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            String key = parts[0];
            String name = parts[1];
            String id = parts[2];
            String clsName = parts[3];
            byte[] body = unhex(parts[4]);
            String status = "ok";
            String resultHex = "";
            try {
                Class<?> cls = Class.forName(clsName);
                @SuppressWarnings("rawtypes")
                StreamCodec codec = null;
                String[] fieldNames = {"STREAM_CODEC", "CONFIG_STREAM_CODEC", "GAMEPLAY_STREAM_CODEC"};
                for (String fn : fieldNames) {
                    try {
                        codec = (StreamCodec) cls.getField(fn).get(null);
                        break;
                    } catch (NoSuchFieldException ignored) {
                    }
                }
                if (codec == null) throw new NoSuchFieldException("STREAM_CODEC");
                RegistryFriendlyByteBuf in = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(body), ra);
                Object pkt = codec.decode(in);
                if (in.readableBytes() != 0) {
                    throw new RuntimeException("trailing bytes: " + in.readableBytes());
                }
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), ra);
                codec.encode(buf, pkt);
                resultHex = ByteBufUtil.hexDump(buf, buf.readerIndex(), buf.readableBytes());
            } catch (Throwable t) {
                Throwable root = t;
                while (root.getCause() != null) root = root.getCause();
                String msg = root.getClass().getSimpleName() + ": " + String.valueOf(root.getMessage());
                msg = msg.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
                status = "err:" + msg;
            }
            out.append(key).append('\t').append(name).append('\t').append(id)
               .append('\t').append(resultHex).append('\t').append(status).append('\n');
        }
        Files.writeString(Path.of(args[1]), out.toString(), StandardCharsets.UTF_8);
    }
}
