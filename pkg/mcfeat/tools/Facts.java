// Writes pkg/mcfeat/poi_data.blood: the point-of-interest type of each block state, from vanilla's own registry.
// Run as the head of poi_data.blood says. It starts no server.
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.Block;

public class Facts {
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int states = Block.BLOCK_STATE_REGISTRY.size();
        StringBuilder rows = new StringBuilder();
        int n = 0;
        int first = 0;
        int last = -1;
        for (int s = 0; s <= states; s++) {
            int type = -1;
            if (s < states) {
                var found = PoiTypes.forState(Block.stateById(s));
                if (found.isPresent()) {
                    type = BuiltInRegistries.POINT_OF_INTEREST_TYPE.getId(found.get().value());
                }
            }
            if (type != last) {
                if (last >= 0) {
                    rows.append("    (").append(first).append(", ").append(s - first).append(", ").append(last).append("),\n");
                    n++;
                }
                first = s;
                last = type;
            }
        }
        Files.writeString(Path.of(args[0]), "// Generated from vanilla 26.4.1 by tools/Facts.java. Do not edit:\n"
                + "// java -cp \"$(cat /tmp/mc-oracle/classpath.txt)\" pkg/mcfeat/tools/Facts.java pkg/mcfeat/poi_data.blood\n"
                + "namespace mcfeat\n\n/// Block states this table was made for.\npub const POI_STATES: u32 = " + states
                + "\n\n/// Runs of block states that are points of interest: the first state, how many, the type's registry id.\n"
                + "pub const POI_RUNS: [(u32, u32, i32); " + n + "] = [\n" + rows + "]\n");
        System.exit(0);
    }
}
