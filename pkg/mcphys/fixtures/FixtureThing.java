package mcphysfixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** A plain Entity that is not alive; it can also stand in the way of others. */
public class FixtureThing extends Entity {
    public float step;
    public double landed;
    private EntityDimensions dims;
    public FixtureThing(FakeLevel level, float width, float height, float eyes) {
        super(EntityTypes.ITEM, level);
        dims = EntityDimensions.scalable(width, height).withEyeHeight(eyes);
        refreshDimensions();
    }
    @Override public EntityDimensions getDimensions(Pose pose) { return dims == null ? super.getDimensions(pose) : dims; }
    @Override public float maxUpStep() { return step; }
    @Override protected double getDefaultGravity() { return 0.04; }
    @Override public boolean canBeCollidedWith(Entity other) { return true; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { return false; }
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
    @Override protected void checkFallDamage(boolean onGround, BlockState on, BlockPos pos) {
        landed = onGround ? fallDistance : 0.0;
        super.checkFallDamage(onGround, on, pos);
    }
    public void effects() { applyEffectsFromBlocks(); }
}
