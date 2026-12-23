package mcphysfixtures;

import java.io.*;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** What a moving entity is in a case: written for the port, and made for vanilla. */
public final class Subject {
    static final int LIVING = 0, PLAYER = 1, THING = 2;
    int kind;
    double x, y, z, vx, vy, vz, fall, gravity = 0.08, bounce, stuckX, stuckY, stuckZ;
    float width = 0.6f, height = 1.8f, eyes = 1.62f, step = 0.6f, yRot, xRot, speed = 0.1f, flySpeed = 0.05f;
    float jump = 0.42f, waterEff, moveEff, airDrag = 1, friction = 1;
    boolean onGround, shift, sprint, jumping, boots, lavaWalker, flying, gliding, glider, noGravity, slowFall, dolphins, weaving, noFriction, swimming;
    int levitation = -1, jumpBoost = -1;

    void write(DataOutputStream o) throws IOException {
        o.writeByte(kind);
        for (double d : new double[]{x, y, z, vx, vy, vz, fall, gravity, bounce, stuckX, stuckY, stuckZ}) o.writeDouble(d);
        for (float f : new float[]{width, height, eyes, step, yRot, xRot, speed, flySpeed, jump, waterEff, moveEff, airDrag, friction}) o.writeFloat(f);
        boolean[] b = {onGround, shift, sprint, jumping, boots, lavaWalker, flying, gliding, glider, noGravity, slowFall, dolphins, weaving, noFriction, swimming};
        int bits = 0;
        for (int i = 0; i < b.length; i++) if (b[i]) bits |= 1 << i;
        o.writeInt(bits);
        o.writeByte(levitation); o.writeByte(jumpBoost);
    }

    private static double attr(LivingEntity e, Holder<Attribute> a, double v) {
        AttributeInstance i = e.getAttribute(a);
        i.setBaseValue(v);
        return e.getAttributeValue(a);
    }
    private static void effect(LivingEntity e, Holder<MobEffect> m, int amplifier) {
        if (amplifier >= 0) e.addEffect(new MobEffectInstance(m, -1, amplifier, false, false));
    }

    /** Makes the entity and takes over the values vanilla settled on, so call this before `write`. */
    Entity make(FakeLevel level) throws Exception {
        Entity e;
        if (kind == THING) {
            FixtureThing t = new FixtureThing(level, width, height, eyes);
            t.step = step;
            gravity = 0.04; bounce = 0;
            e = t;
        } else {
            LivingEntity l;
            if (kind == PLAYER) {
                FixturePlayer p = new FixturePlayer(level, width, height, eyes);
                p.boots = boots; p.glider = glider;
                p.getAbilities().flying = flying;
                p.getAbilities().setFlyingSpeed(flySpeed);
                p.glide(gliding);
                l = p;
            } else {
                FixtureLiving v = new FixtureLiving(level, width, height, eyes);
                v.boots = boots; v.glider = glider; v.lavaWalker = lavaWalker;
                v.glide(gliding);
                l = v;
            }
            gravity = attr(l, Attributes.GRAVITY, gravity);
            bounce = attr(l, Attributes.BOUNCINESS, bounce);
            step = (float) attr(l, Attributes.STEP_HEIGHT, step);
            jump = (float) attr(l, Attributes.JUMP_STRENGTH, jump);
            waterEff = (float) attr(l, Attributes.WATER_MOVEMENT_EFFICIENCY, waterEff);
            moveEff = (float) attr(l, Attributes.MOVEMENT_EFFICIENCY, moveEff);
            airDrag = (float) attr(l, Attributes.AIR_DRAG_MODIFIER, airDrag);
            friction = (float) attr(l, Attributes.FRICTION_MODIFIER, friction);
            speed = (float) attr(l, Attributes.MOVEMENT_SPEED, speed);
            l.setSpeed(speed);
            l.setDiscardFriction(noFriction);
            effect(l, MobEffects.LEVITATION, levitation);
            effect(l, MobEffects.JUMP_BOOST, jumpBoost);
            if (slowFall) effect(l, MobEffects.SLOW_FALLING, 0);
            if (dolphins) effect(l, MobEffects.DOLPHINS_GRACE, 0);
            if (weaving) effect(l, MobEffects.WEAVING, 0);
            l.setJumping(jumping);
            e = l;
        }
        e.setPos(x, y, z);
        e.setYRot(yRot); e.setXRot(xRot);
        e.setDeltaMovement(vx, vy, vz);
        e.fallDistance = fall;
        e.setNoGravity(noGravity);
        e.setShiftKeyDown(shift);
        e.setSprinting(sprint && kind != THING);
        // Sprinting speeds an entity up by an attribute modifier.
        if (e instanceof LivingEntity l) { speed = (float) l.getAttributeValue(Attributes.MOVEMENT_SPEED); l.setSpeed(speed); }
        e.setSwimming(swimming);
        FixtureLiving.STUCK.set(e, new Vec3(stuckX, stuckY, stuckZ));
        e.setOldPosAndRot();
        e.setOnGround(onGround);
        return e;
    }

    static double landed(Entity e) {
        return e instanceof FixtureLiving l ? l.landed : e instanceof FixturePlayer p ? p.landed : ((FixtureThing) e).landed;
    }
    static void effects(Entity e) {
        if (e instanceof FixtureLiving l) l.effects(); else if (e instanceof FixturePlayer p) p.effects(); else ((FixtureThing) e).effects();
    }

    static void state(DataOutputStream o, Entity e) throws IOException {
        Support.vec(o, e.position());
        Support.vec(o, e.getDeltaMovement());
        o.writeDouble(e.fallDistance);
        Support.vec(o, FixtureLiving.stuck(e));
        o.writeDouble(e.getFluidHeight(FluidTags.WATER));
        o.writeDouble(e.getFluidHeight(FluidTags.LAVA));
        boolean[] b = {e.onGround(), e.horizontalCollision, e.verticalCollision, e.verticalCollisionBelow, FixtureLiving.flag(FixtureLiving.NO_BLOCKS, e),
            FixtureLiving.flag(FixtureLiving.POWDER, e), e.isSwimming(), e instanceof LivingEntity l && l.isFallFlying(), e.isUnderWater(), e.isEyeInFluid(FluidTags.LAVA)};
        int bits = 0;
        for (int i = 0; i < b.length; i++) if (b[i]) bits |= 1 << i;
        o.writeShort(bits);
        Support.packPos(FixtureLiving.support(e), o);
    }
}
