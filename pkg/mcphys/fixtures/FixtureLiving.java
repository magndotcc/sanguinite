package mcphysfixtures;

import java.lang.reflect.Field;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/** A plain LivingEntity: vanilla's own physics, no goals, unhurtable, with a chosen size. */
public class FixtureLiving extends LivingEntity {
    public boolean boots, glider, lavaWalker, flyer;
    public float fluidSpeed, airSpeed, hurt;
    public double landed;
    private EntityDimensions dims;

    public FixtureLiving(FakeLevel level, float width, float height) { this(level, width, height, height * 0.85f); }
    public FixtureLiving(FakeLevel level, float width, float height, float eyes) {
        super(EntityTypes.ZOMBIE, level);
        dims = EntityDimensions.scalable(width, height).withEyeHeight(eyes);
        refreshDimensions();
    }
    @Override protected EntityDimensions getDefaultDimensions(Pose pose) { return dims == null ? super.getDefaultDimensions(pose) : dims; }
    @Override public HumanoidArm getMainArm() { return HumanoidArm.RIGHT; }
    @Override protected void serverAiStep() {}
    @Override protected void pushEntities() {}
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { hurt = damage; return false; }
    /** Ghasts, phantoms and the like travel with `travelFlying`. */
    @Override public void travel(Vec3 input) { if (flyer) travelFlying(input, fluidSpeed, airSpeed); else super.travel(input); }
    @Override public boolean canStandOnFluid(FluidState fluid) { return lavaWalker && fluid.is(net.minecraft.tags.FluidTags.LAVA); }
    private static final net.minecraft.world.phys.shapes.VoxelShape STRIDER = net.minecraft.world.level.block.Block.column(16.0, 0.0, 8.0);
    @Override public net.minecraft.world.phys.shapes.VoxelShape getLiquidCollisionShape() { return lavaWalker ? STRIDER : super.getLiquidCollisionShape(); }
    @Override public ItemStack getItemBySlot(EquipmentSlot slot) {
        return worn(slot, boots, glider);
    }
    @Override protected void checkFallDamage(boolean onGround, BlockState on, BlockPos pos) {
        landed = onGround ? fallDistance : 0.0;
        super.checkFallDamage(onGround, on, pos);
    }
    static ItemStack worn(EquipmentSlot slot, boolean boots, boolean glider) {
        if (boots && slot == EquipmentSlot.FEET) return new ItemStack(Items.LEATHER_BOOTS);
        return glider && slot == EquipmentSlot.CHEST ? new ItemStack(Items.ELYTRA) : ItemStack.EMPTY;
    }
    /** Forgets a landing once it is written down: `checkFallDamage` does not run every tick. */
    static void landed(LivingEntity e) { if (e instanceof FixtureLiving l) l.landed = 0; else ((FixturePlayer) e).landed = 0; }
    public void effects() { applyEffectsFromBlocks(); }
    public void glide(boolean on) { setSharedFlag(7, on); }
    static Field field(String name) {
        try { Field f = Entity.class.getDeclaredField(name); f.setAccessible(true); return f; } catch (Exception e) { throw new IllegalStateException(e); }
    }
    static final Field STUCK = field("stuckSpeedMultiplier"), NO_BLOCKS = field("onGroundNoBlocks"), POWDER = field("isInPowderSnow"),
        WAS_POWDER = field("wasInPowderSnow"), SUPPORT = field("mainSupportingBlockPos");
    static Vec3 stuck(Entity e) { try { return (Vec3) STUCK.get(e); } catch (Exception x) { throw new IllegalStateException(x); } }
    static boolean flag(Field f, Entity e) { try { return f.getBoolean(e); } catch (Exception x) { throw new IllegalStateException(x); } }
    @SuppressWarnings("unchecked")
    static Optional<BlockPos> support(Entity e) { try { return (Optional<BlockPos>) SUPPORT.get(e); } catch (Exception x) { throw new IllegalStateException(x); } }
}
