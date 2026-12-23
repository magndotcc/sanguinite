package mcphysfixtures;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;

/** A Player whose movement this side runs, as the client runs its own; its size never changes. */
public class FixturePlayer extends Player {
    public boolean boots, glider;
    public double landed;
    private final EntityDimensions dims;
    public FixturePlayer(FakeLevel level, float width, float height, float eyes) {
        super(level, new GameProfile(new UUID(1, 2), "fixture"));
        dims = EntityDimensions.scalable(width, height).withEyeHeight(eyes);
        refreshDimensions();
    }
    @Override public EntityDimensions getDefaultDimensions(Pose pose) { return dims == null ? super.getDefaultDimensions(pose) : dims; }
    @Override public GameType gameMode() { return GameType.SURVIVAL; }
    @Override public boolean isClientAuthoritative() { return false; }
    @Override public boolean isEffectiveAi() { return true; }
    @Override protected void pushEntities() {}
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { return false; }
    @Override public ItemStack getItemBySlot(EquipmentSlot slot) { return FixtureLiving.worn(slot, boots, glider); }
    @Override protected void checkFallDamage(boolean onGround, BlockState on, BlockPos pos) {
        landed = onGround ? fallDistance : 0.0;
        super.checkFallDamage(onGround, on, pos);
    }
    public void effects() { applyEffectsFromBlocks(); }
    public void glide(boolean on) { setSharedFlag(7, on); }
}
