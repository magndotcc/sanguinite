import java.util.List;
import java.util.OptionalInt;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** What players and entities do to a block, for `Sim`. The arguments are read by `acts_tests.blood`. */
final class Acts {
    static final int PLACE = 9, USE = 10, ITEM = 11, ATTACK = 12, BREAK = 13, BLAST = 14, STEP = 15, FALL = 16, INSIDE = 17, SHOT = 18, POUR = 19;

    static final Item[] HELD = {Items.AIR, Items.AIR, Items.AIR, Items.SHEARS, Items.HONEYCOMB, Items.GLASS_BOTTLE, Items.GLOWSTONE, Items.FLINT_AND_STEEL, Items.FIRE_CHARGE, Items.BONE_MEAL, Items.BUCKET,
        Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.POWDER_SNOW_BUCKET, Items.CANDLE, Items.STONE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.DANDELION, Items.OAK_SAPLING, Items.SKELETON_SKULL,
        Items.STICK, Items.ENDER_EYE, Items.CACTUS};
    static final Item[] TOOLS = {Items.IRON_AXE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.IRON_HOE, Items.FLINT_AND_STEEL, Items.FIRE_CHARGE, Items.HONEYCOMB, Items.SHEARS, Items.ENDER_EYE, Items.BONE_MEAL, Items.BONE_MEAL, Items.BONE_MEAL};

    static final class Hand extends Rig.SimPlayer0 {
        ItemStack held = ItemStack.EMPTY;
        boolean sneaking, creative, operator, correct, hungry;
        float yaw, pitch;

        @Override public float getYRot() { return yaw; }
        @Override public float getXRot() { return pitch; }
        @Override public float getViewYRot(float a) { return yaw; }
        @Override public float getViewXRot(float a) { return pitch; }
        @Override public Direction getDirection() { return Direction.fromYRot(yaw); }
        @Override public ItemStack getItemInHand(InteractionHand hand) { return hand == InteractionHand.MAIN_HAND ? held : ItemStack.EMPTY; }
        @Override public ItemStack getMainHandItem() { return held; }
        @Override public ItemStack getOffhandItem() { return ItemStack.EMPTY; }
        @Override public void setItemInHand(InteractionHand hand, ItemStack s) { held = s; }
        @Override public boolean isSecondaryUseActive() { return sneaking; }
        @Override public boolean isShiftKeyDown() { return sneaking; }
        @Override public boolean isSteppingCarefully() { return sneaking; }
        @Override public boolean isSuppressingBounce() { return sneaking; }
        @Override public boolean hasCorrectToolForDrops(BlockState state) { return correct; }
        @Override public boolean mayBuild() { return true; }
        @Override public boolean isSpectator() { return false; }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean hasInfiniteMaterials() { return creative; }
        @Override public boolean preventsBlockDrops() { return creative; }
        @Override public boolean canUseGameMasterBlocks() { return operator; }
        @Override public boolean blockActionRestricted(net.minecraft.world.level.Level l, BlockPos p, GameType t) { return false; }
        @Override public boolean canEat(boolean always) { return hungry; }
        @Override public void awardStat(net.minecraft.stats.Stat<?> stat, int n) { }
        @Override public void causeFoodExhaustion(float n) { }
        @Override public boolean addItem(ItemStack s) { return true; }
        @Override public net.minecraft.world.entity.item.ItemEntity drop(ItemStack s, boolean thrown, net.minecraft.util.Prediction p) { return null; }
        @Override public OptionalInt openMenu(net.minecraft.world.MenuProvider p) { return OptionalInt.empty(); }
        @Override public void onEquippedItemBroken(ItemStack s, net.minecraft.world.entity.EquipmentSlot slot) { }
        @Override public boolean isOnFire() { return false; }
        @Override public float getHealth() { return 20.0F; }
        @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel l, net.minecraft.world.damagesource.DamageSource s, float n) { return false; }
        @Override public boolean causeFallDamage(double distance, float factor, net.minecraft.world.damagesource.DamageSource from) { return landed(sim, distance, factor, from); }
    }

    static boolean landed(Rig.SimLevel l, double distance, float factor, net.minecraft.world.damagesource.DamageSource from) {
        l.log(Rig.RESULT, Float.floatToRawIntBits((float) distance));
        l.log(Rig.RESULT, Float.floatToRawIntBits(factor));
        l.log(Rig.RESULT, from.is(net.minecraft.world.damagesource.DamageTypes.STALAGMITE) ? 1 : 0);
        return false;
    }

    static Hand hand(Rig.SimLevel l) {
        Hand h = Rig.make(Hand.class);
        h.sim = l;
        h.held = ItemStack.EMPTY;
        h.correct = true;
        Rig.ready(h, l);
        return h;
    }

    static int code(InteractionResult r) {
        return r instanceof InteractionResult.Success s ? (s.swingSource() == InteractionResult.SwingSource.NONE ? 3 : 2) : r instanceof InteractionResult.Fail ? 4 : r instanceof InteractionResult.TryEmptyHandInteraction ? 1 : 0;
    }

    static ItemStack stack(Item i) {
        return i == Items.AIR ? ItemStack.EMPTY : new ItemStack(i, Math.min(5, i.getDefaultMaxStackSize()));
    }

    /** A click on the middle block: item, face, hit point in 16ths, yaw, pitch and flags go into the arguments. */
    static BlockHitResult click(Sim.Case c, Random r, Hand h) {
        Direction face = Sim.DIRS[r.nextInt(6)];
        int[] at = {r.nextInt(17), r.nextInt(17), r.nextInt(17)};
        at[face.getAxis().ordinal()] = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 16 : 0;
        h.yaw = r.nextInt(720) / 2.0F - 180.0F;
        h.pitch = r.nextInt(5) == 0 ? (r.nextBoolean() ? 90 : -90) : r.nextInt(360) / 2.0F - 90.0F;
        h.sneaking = r.nextInt(4) == 0;
        h.creative = r.nextInt(5) == 0;
        h.operator = r.nextInt(4) != 0;
        h.hungry = r.nextInt(3) != 0;
        h.getAbilities().instabuild = h.creative;
        c.args[0] = BuiltInRegistries.ITEM.getId(h.held.getItem());
        c.args[6] = h.held.getCount();
        c.args[1] = face.ordinal();
        c.args[2] = at[0] | at[1] << 8 | at[2] << 16;
        c.args[3] = Float.floatToRawIntBits(h.yaw);
        c.args[4] = Float.floatToRawIntBits(h.pitch);
        c.args[5] = (h.sneaking ? 1 : 0) | (h.creative ? 2 : 0) | (h.operator ? 4 : 0) | (h.hungry ? 8 : 0);
        return new BlockHitResult(new Vec3(Sim.C.getX() + at[0] / 16.0, Sim.C.getY() + at[1] / 16.0, Sim.C.getZ() + at[2] / 16.0), face, Sim.C, false);
    }

    /** What became of the stack in hand. */
    static void spent(Sim.Case c, Hand h, Item item) {
        c.result(h.held.is(item) ? h.held.getCount() : -1);
        c.result(h.held.is(item) ? h.held.getDamageValue() : 0);
    }

    static final EntityType<?>[] KINDS = {null, null, EntityTypes.RAVAGER, EntityTypes.ZOMBIE, EntityTypes.TURTLE, EntityTypes.BAT, EntityTypes.COW, EntityTypes.OAK_BOAT, EntityTypes.FALLING_BLOCK, EntityTypes.MINECART, EntityTypes.POLAR_BEAR, EntityTypes.ITEM};

    static Entity toucher(Sim.Case c, Random r) {
        Rig.SimLevel l = c.l;
        int k = r.nextInt(KINDS.length);
        Entity e;
        if (KINDS[k] == null) {
            Hand h = hand(l);
            h.sneaking = r.nextInt(3) == 0;
            k = 0;
            c.args[1] = h.sneaking ? 1 : 0;
            e = h;
        } else {
            e = k == 6 ? new net.minecraft.world.entity.animal.cow.Cow(EntityTypes.COW, l) {
                @Override
                public boolean causeFallDamage(double d, float f, net.minecraft.world.damagesource.DamageSource s) {
                    return landed(l, d, f, s);
                }
            } : KINDS[k].create(l, EntitySpawnReason.COMMAND);
        }
        double up = r.nextInt(17) / 16.0;
        boolean ground = r.nextInt(3) != 0;
        l.touched = true;
        Rig.put(Entity.class, e, "position", new Vec3(8.5, 64 + up, 8.5));
        Rig.put(Entity.class, e, "bb", e.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(new Vec3(8.5, 64 + up, 8.5)));
        Rig.put(Entity.class, e, "onGround", ground);
        c.args[0] = k;
        c.args[1] |= (ground ? 2 : 0) | (e.is(net.minecraft.tags.EntityTypeTags.DOES_NOT_BREAK_BRITTLE_ICE) ? 4 : 0);
        c.args[2] = Float.floatToRawIntBits((float) up);
        c.args[4] = Float.floatToRawIntBits(e.getBbWidth());
        c.args[5] = Float.floatToRawIntBits(e.getBbHeight());
        return e;
    }

    static boolean run(int op, Sim.Case c, BlockState now, Random r) {
        Rig.SimLevel l = c.l;
        BlockPos p = Sim.C;
        Hand h = hand(l);
        switch (op) {
            case PLACE -> {
                if (!(c.center.asItem() instanceof BlockItem item)) return false;
                h.held = stack(item);
                BlockHitResult hit = click(c, r, h);
                c.go();
                c.result(item.place(new Rig.Ctx(l, h, h.held, hit)).consumesAction() ? 1 : 0);
                c.result(h.held.getCount());
            }
            case USE -> {
                Item item = HELD[r.nextInt(HELD.length)];
                h.held = stack(item);
                BlockHitResult hit = click(c, r, h);
                c.go();
                InteractionResult first = now.useItemOn(h.held, l, h, InteractionHand.MAIN_HAND, hit);
                c.result(code(first));
                if (first instanceof InteractionResult.TryEmptyHandInteraction) {
                    // As the game does: the block as it was when the click came.
                    c.result(code(now.useWithoutItem(l, h, hit)));
                }
                spent(c, h, item);
            }
            case ITEM -> {
                Item item = TOOLS[r.nextInt(TOOLS.length)];
                h.held = stack(item);
                BlockHitResult hit = click(c, r, h);
                h.creative = false;
                c.args[5] &= ~2;
                l.asksHeight = item == Items.BONE_MEAL;
                c.go();
                c.result(code(h.held.getItem().useOn(new UseOnContext(h, InteractionHand.MAIN_HAND, hit))));
                spent(c, h, item);
                l.asksHeight = false;
                Rig.growths(true);
            }
            case ATTACK -> {
                c.go();
                now.attack(l, p, h);
            }
            case BREAK -> {
                Item[] with = {Items.AIR, Items.SHEARS, Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SWORD};
                h.held = stack(with[r.nextInt(with.length)]);
                c.args[0] = BuiltInRegistries.ITEM.getId(h.held.getItem());
                boolean silk = !h.held.isEmpty() && r.nextInt(4) == 0;
                if (silk) h.held.enchant(Rig.registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
                h.creative = r.nextInt(3) == 0;
                h.operator = r.nextInt(3) != 0;
                h.correct = r.nextInt(3) != 0;
                h.getAbilities().instabuild = h.creative;
                c.args[1] = (h.creative ? 1 : 0) | (h.correct ? 2 : 0) | (silk ? 4 : 0) | (h.operator ? 8 : 0);
                ServerPlayerGameMode m = Rig.make(ServerPlayerGameMode.class);
                Rig.put(ServerPlayerGameMode.class, m, "level", l);
                Rig.put(ServerPlayerGameMode.class, m, "player", h);
                Rig.put(ServerPlayerGameMode.class, m, "gameModeForPlayer", h.creative ? GameType.CREATIVE : GameType.SURVIVAL);
                c.go();
                c.result(m.destroyBlock(p) ? 1 : 0);
            }
            case BLAST -> {
                boolean trigger = r.nextInt(3) == 0, player = r.nextBoolean();
                c.args[0] = (trigger ? 1 : 0) | (player ? 2 : 0);
                var blast = new ServerExplosion(l, player ? h : null, null, null, Vec3.atCenterOf(p.above(3)), 4.0F, false, trigger ? Explosion.BlockInteraction.TRIGGER_BLOCK : Explosion.BlockInteraction.DESTROY);
                c.go();
                now.onExplosionHit(l, p, blast, (stack, at) -> { });
            }
            case STEP -> {
                Entity e = toucher(c, r);
                c.go();
                now.getBlock().stepOn(l, p, now, e);
            }
            case FALL -> {
                Entity e = toucher(c, r);
                // Only a player and a cow note how they land.
                if (c.args[0] != 0 && c.args[0] != 6) Rig.put(Entity.class, e, "permanentlyInvulnerable", true);
                double far = r.nextInt(72) / 8.0;
                c.args[3] = Float.floatToRawIntBits((float) far);
                c.go();
                now.getBlock().fallOn(l, now, p, e, far);
            }
            case INSIDE -> {
                Entity e = toucher(c, r);
                c.go();
                now.entityInside(l, p, e, InsideBlockEffectApplier.NOOP, true);
            }
            case SHOT -> {
                int k = r.nextInt(5);
                Projectile e = (Projectile) new EntityType<?>[] {EntityTypes.ARROW, EntityTypes.ARROW, EntityTypes.TRIDENT, EntityTypes.SNOWBALL, EntityTypes.SMALL_FIREBALL}[k].create(l, EntitySpawnReason.COMMAND);
                if (k == 1) e.setRemainingFireTicks(100);
                boolean fast = r.nextBoolean();
                e.setDeltaMovement(new Vec3(0, fast ? 1.0 : 0.1, 0));
                BlockHitResult hit = click(c, r, h);
                c.args[0] = k;
                c.args[5] = fast ? 1 : 0;
                c.go();
                now.onProjectileHit(l, now, hit, e);
            }
            case POUR -> {
                boolean lava = r.nextBoolean();
                BucketItem item = (BucketItem) (lava ? Items.LAVA_BUCKET : Items.WATER_BUCKET);
                h.held = stack(item);
                BlockHitResult hit = click(c, r, h);
                BlockPos at = now.getBlock() instanceof net.minecraft.world.level.block.LiquidBlockContainer && !lava ? p : p.relative(hit.getDirection());
                c.go();
                c.result(item.emptyContents(h, l, at, hit) ? 1 : 0);
            }
        }
        return true;
    }

    private Acts() {
    }
}
