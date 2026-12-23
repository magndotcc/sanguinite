package mcentityfixtures;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;

/** Seeds of the random sources vanilla makes for new entities: counted up, so a recording repeats. */
public final class Seeds {
    public static long next = 1;
    private static final StackWalker WALK = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private Seeds() {}
    /** Called by the patched `RandomSource.create()`. */
    public static RandomSource make() {
        String who = WALK.walk(s -> s.skip(2).findFirst().map(f -> f.getClassName()).orElse(""));
        return new LegacyRandomSource(who.equals("net.minecraft.world.entity.Entity") ? next++ : 77L);
    }
}
