package mcphysfixtures;

import java.io.*;
import java.lang.reflect.Method;
import java.nio.file.Paths;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.projectile.arrow.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.item.enchantment.effects.AddValue;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;

/** Knockback of hits, arrows and explosions, what an explosion hurts, and `travelFlying`. */
public final class PushFixture {
    static double way(Support.Rng r) {
        double k = r.unit();
        if (k < 0.15) return 0.0;
        if (k < 0.3) return r.range(-0.004, 0.004);
        if (k < 0.32) return Double.NaN;
        return r.range(-5, 5);
    }
    static double resist(Support.Rng r) { return r.chance(0.6) ? 0.0 : r.chance(0.2) ? 1.0 : r.unit(); }

    static FixtureLiving victim(FakeLevel level, Support.Rng r, DataOutputStream o) throws Exception {
        FixtureLiving v = new FixtureLiving(level, r.pick(new Float[]{0.6f, 1.4f}), r.pick(new Float[]{1.8f, 0.7f}));
        v.setPos(r.range(-3, 3), 60 + r.range(0, 4), r.range(-3, 3));
        v.setDeltaMovement(r.range(-1, 1), r.range(-1, 1), r.range(-1, 1));
        v.setOnGround(r.chance(0.5));
        double a = resist(r), b = resist(r);
        v.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(a);
        v.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE).setBaseValue(b);
        Support.vec(o, v.position()); Support.vec(o, v.getDeltaMovement());
        o.writeFloat(v.getBbWidth()); o.writeFloat(v.getBbHeight()); o.writeFloat(v.getEyeHeight());
        o.writeByte(v.onGround() ? 1 : 0);
        o.writeDouble(v.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)); o.writeDouble(v.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE));
        return v;
    }

    static void set(Class<?> c, Object on, String name, Object value) throws Exception {
        java.lang.reflect.Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.set(on, value);
    }
    /** Loot contexts, which enchantments ask, want a server with registries. */
    static void registries(FakeLevel level) throws Exception {
        Object managers = FakeLevel.allocate2(net.minecraft.server.ReloadableServerResources.class);
        set(net.minecraft.server.ReloadableServerResources.class, managers, "fullRegistryHolder", new net.minecraft.server.ReloadableServerRegistries.Holder(level.registryAccess()));
        Class<?> both = Class.forName("net.minecraft.server.MinecraftServer$ReloadableResources");
        var c = both.getDeclaredConstructors()[0];
        c.setAccessible(true);
        set(net.minecraft.server.MinecraftServer.class, level.getServer(), "resources", c.newInstance(null, managers));
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        level.reset();
        Support.Rng r = new Support.Rng(4242);
        Method arrowPush = AbstractArrow.class.getDeclaredMethod("doKnockback", LivingEntity.class, DamageSource.class);
        arrowPush.setAccessible(true);
        Method hurt = ServerExplosion.class.getDeclaredMethod("hurtEntities");
        hurt.setAccessible(true);
        Enchantment punch = Enchantment.enchantment(Enchantment.definition(HolderSet.direct(Items.BOW.builtInRegistryHolder()), 1, 5, Enchantment.constantCost(1), Enchantment.constantCost(2), 1, EquipmentSlotGroup.MAINHAND))
            .withEffect(EnchantmentEffectComponents.KNOCKBACK, new AddValue(LevelBasedValue.perLevel(1.0f))).build(net.minecraft.resources.Identifier.withDefaultNamespace("punch"));
        registries(level);
        var dir = Paths.get(args[0]);
        try (Support.Out w = new Support.Out(dir, "push.jsonl")) {
            for (int i = 0; i < 9000; i++) {
                ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
                DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
                int kind = i % 3;
                o.writeByte(kind);
                FixtureLiving v = victim(level, r, o);
                if (kind == 0) {
                    double power = r.chance(0.3) ? 0.4 : r.range(-0.2, 2), x = way(r), z = way(r);
                    long seed = r.below(1 << 20);
                    v.getRandom().setSeed(seed);
                    o.writeDouble(power); o.writeDouble(x); o.writeDouble(z); o.writeLong(seed);
                    v.knockback(power, x, z, level.damageSources().generic(), 1.0f);
                    Support.vec(a, v.getDeltaMovement());
                    a.writeDouble(v.getRandom().nextDouble());
                } else if (kind == 1) {
                    int strength = 1 + r.below(4);
                    ItemStack bow = new ItemStack(Items.BOW);
                    ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
                    m.set(Holder.direct(punch), strength);
                    bow.set(DataComponents.ENCHANTMENTS, m.toImmutable());
                    Arrow arrow = new Arrow(level, 0, 61, 0, new ItemStack(Items.ARROW), bow);
                    double x = r.chance(0.1) ? 0.0 : r.range(-3, 3), z = r.chance(0.1) ? r.range(-1e-5, 1e-5) : r.range(-3, 3);
                    if (r.chance(0.05)) { x = 0; z = 0; }
                    arrow.setDeltaMovement(x, r.range(-1, 1), z);
                    o.writeDouble(strength); o.writeDouble(x); o.writeDouble(z);
                    arrowPush.invoke(arrow, v, level.damageSources().generic());
                    Support.vec(a, v.getDeltaMovement());
                } else {
                    float radius = r.pick(new Float[]{1.0f, 3.0f, 4.0f, 6.0f});
                    float times = r.pick(new Float[]{1.0f, 1.0f, 0.5f, 1.22f});
                    Vec3 center = r.chance(0.03) ? v.getEyePosition() : v.position().add(r.range(-4, 4), r.range(-3, 3), r.range(-4, 4));
                    for (int k = 0; k < 40; k++) level.put(r.below(9) - 4, 58 + r.below(8), r.below(9) - 4, Blocks.AIR.defaultBlockState());
                    level.entities.clear(); level.entities.add(v);
                    ServerExplosion e = new ServerExplosion(level, null, level.damageSources().generic(), new ExplosionDamageCalculator() {
                        @Override public float getKnockbackMultiplier(Entity x) { return times; }
                    }, center, radius, false, Explosion.BlockInteraction.KEEP);
                    v.hurt = -1;
                    o.writeFloat(radius); o.writeFloat(times); Support.vec(o, center);
                    hurt.invoke(e);
                    a.writeFloat(v.hurt);
                    Support.vec(a, v.getDeltaMovement());
                    level.entities.clear();
                }
                w.line("k" + i, in, out);
            }
        }
        try (Support.Out w = new Support.Out(dir, "fly.jsonl")) {
            level.radius = 10;
            for (int i = 0; i < 200; i++) fly(w, level, r, i);
        }
        System.exit(0);
    }

    static void fly(Support.Out w, FakeLevel level, Support.Rng r, int i) throws Exception {
        Support.Small s = new Support.Small(-12, 0, -12, 25, 22, 25);
        s.fill(-12, 0, -12, 12, 0, 12, Blocks.STONE.defaultBlockState());
        for (int k = 0; k < 120; k++) s.set(r.below(25) - 12, 1 + r.below(20), r.below(25) - 12, Palette.shaped(r));
        if (i % 4 == 1) s.fill(-9, 1, -9, 9, 9, 9, Blocks.WATER.defaultBlockState());
        if (i % 4 == 2) s.fill(-9, 1, -9, 9, 9, 9, Blocks.LAVA.defaultBlockState());
        s.install(level);
        Subject e = new Subject();
        e.kind = Subject.LIVING; e.noGravity = r.chance(0.5);
        e.x = r.range(-3, 3); e.y = r.range(3, 12); e.z = r.range(-3, 3);
        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        FixtureLiving v = (FixtureLiving) e.make(level);
        v.flyer = true;
        v.fluidSpeed = r.pick(new Float[]{0.02f, 0.05f}); v.airSpeed = r.pick(new Float[]{0.02f, 0.05f, 0.1f});
        e.write(o);
        o.writeFloat(v.fluidSpeed); o.writeFloat(v.airSpeed);
        Subject.state(a, v);
        ByteArrayOutputStream steps = new ByteArrayOutputStream();
        DataOutputStream p = new DataOutputStream(steps);
        int ticks = 0;
        float xxa = 0, yya = 0, zza = 0, yRot = 0;
        for (int t = 0; t < 100; t++) {
            if (t % 12 == 0) { xxa = (float) r.range(-1, 1); yya = (float) r.range(-1, 1); zza = (float) r.range(-1, 1); yRot = (float) r.range(-180, 180); }
            v.xxa = xxa; v.yya = yya; v.zza = zza; v.setYRot(yRot);
            p.writeFloat(xxa); p.writeFloat(yya); p.writeFloat(zza); p.writeFloat(yRot);
            level.gameTime++;
            v.setOldPosAndRot(); v.tickCount++;
            v.tick();
            Subject.state(a, v);
            ticks++;
            if (Math.abs(v.getX()) > 150 || Math.abs(v.getZ()) > 150) break;
        }
        o.writeByte(ticks);
        o.write(steps.toByteArray());
        w.line("fly" + i, in, out);
    }
}
