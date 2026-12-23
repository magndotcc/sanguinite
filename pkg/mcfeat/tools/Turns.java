// Writes the fixture turns.bin: for each block state its five turns, from vanilla's own `rotate` and `mirror`.
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcfeat/tools/Turns.java ~/.cache/bmc-ref/fixtures/mcfeat/turns.bin
// u16le by state: rotated by 90, 180 and 270 degrees, mirrored left to right and front to back. It starts no server.
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public class Turns {
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int states = Block.BLOCK_STATE_REGISTRY.size();
        ByteBuffer out = ByteBuffer.allocate(states * 10).order(ByteOrder.LITTLE_ENDIAN);
        for (int s = 0; s < states; s++) {
            var state = Block.stateById(s);
            out.putShort((short) Block.getId(state.rotate(Rotation.CLOCKWISE_90)));
            out.putShort((short) Block.getId(state.rotate(Rotation.CLOCKWISE_180)));
            out.putShort((short) Block.getId(state.rotate(Rotation.COUNTERCLOCKWISE_90)));
            out.putShort((short) Block.getId(state.mirror(Mirror.LEFT_RIGHT)));
            out.putShort((short) Block.getId(state.mirror(Mirror.FRONT_BACK)));
        }
        Files.write(Path.of(args[0]), out.array());
        System.exit(0);
    }
}
