package mcspawnfixtures;

import java.io.PrintWriter;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.valueproviders.*;
import net.minecraft.world.level.levelgen.LegacyRandomSource;

/** Records what vanilla draws from every kind of `IntProvider`, as a dimension's `monster_spawn_light_level` may be one: SNBT, seed, draws. */
public class LightDraws {
    static final String[] KINDS = {
        "5", "{type:\"minecraft:constant\",value:9}", "{type:\"minecraft:uniform\",min_inclusive:0,max_inclusive:7}", "{type:\"minecraft:uniform\",min_inclusive:4,max_inclusive:4}",
        "{type:\"minecraft:biased_to_bottom\",min_inclusive:0,max_inclusive:15}", "{type:\"minecraft:biased_to_bottom\",min_inclusive:3,max_inclusive:11}",
        "{type:\"minecraft:very_biased_to_bottom\",min_inclusive:0,max_inclusive:15}", "{type:\"minecraft:very_biased_to_bottom\",min_inclusive:2,max_inclusive:9}",
        "{type:\"minecraft:clamped\",source:{type:\"minecraft:uniform\",min_inclusive:-4,max_inclusive:20},min_inclusive:0,max_inclusive:12}",
        "{type:\"minecraft:clamped\",source:{type:\"minecraft:clamped_normal\",mean:6.0f,deviation:9.0f,min_inclusive:-10,max_inclusive:40},min_inclusive:1,max_inclusive:15}",
        "{type:\"minecraft:clamped_normal\",mean:7.5f,deviation:3.25f,min_inclusive:0,max_inclusive:15}", "{type:\"minecraft:clamped_normal\",mean:20.0f,deviation:0.0f,min_inclusive:0,max_inclusive:15}",
        "{type:\"minecraft:trapezoid\",min:0,max:15,plateau:4}", "{type:\"minecraft:trapezoid\",min:2,max:13,plateau:11}", "{type:\"minecraft:trapezoid\",min:0,max:0,plateau:0}",
        "{type:\"minecraft:trapezoid\",min:1,max:14,plateau:0}",
        "{type:\"minecraft:clamped\",source:{type:\"minecraft:trapezoid\",min:-9,max:9,plateau:0},min_inclusive:0,max_inclusive:15}",
        "{type:\"minecraft:weighted_list\",distribution:[{data:0,weight:3},{data:15,weight:1},{data:7,weight:0}]}",
        "{type:\"minecraft:weighted_list\",distribution:[{data:{type:\"minecraft:uniform\",min_inclusive:0,max_inclusive:3},weight:5},{data:{type:\"minecraft:biased_to_bottom\",min_inclusive:8,max_inclusive:15},weight:2},{data:11,weight:1}]}",
    };
    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        try (PrintWriter out = new PrintWriter(a[0])) {
            for (String kind : KINDS) {
                IntProvider p = IntProviders.codec(0, 15).parse(NbtOps.INSTANCE, TagParser.create(NbtOps.INSTANCE).parseFully(kind)).getOrThrow();
                // As the codec writes it: that is what a server keeps.
                String kept = IntProviders.CODEC.encodeStart(NbtOps.INSTANCE, p).getOrThrow().toString();
                for (long seed : new long[]{0, 1, 42, -7311, 987654321987L}) {
                    LegacyRandomSource r = new LegacyRandomSource(seed);
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < 60; i++) b.append(p.sample(r)).append(' ');
                    // Where the generator stands afterwards.
                    out.println(kept + "\t" + seed + "\t" + b + r.nextInt());
                }
            }
        }
    }
}
