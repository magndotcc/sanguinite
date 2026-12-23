package mcentityfixtures;

import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;

/** The level of mcentity's rig, with the features and rules vehicles ask for. */
public class ObjLevel extends RigLevel {
    /** Whether `minecart_improvements` is on. */
    public boolean fresh;
    protected ObjLevel() {}
    @Override public FeatureFlagSet enabledFeatures() { return fresh ? FeatureFlagSet.of(FeatureFlags.VANILLA, FeatureFlags.MINECART_IMPROVEMENTS) : FeatureFlags.VANILLA_SET; }
    @Override public void clear(long seed) { super.clear(seed); fresh = false; rules = new net.minecraft.world.level.gamerules.GameRules(FeatureFlagSet.of(FeatureFlags.VANILLA, FeatureFlags.MINECART_IMPROVEMENTS)); rules.set(net.minecraft.world.level.gamerules.GameRules.MOB_DROPS, false, null); }
}
