package mcphysfixtures;

import java.io.*;
import java.lang.reflect.*;
import java.nio.file.Paths;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.item.*;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.*;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;

/** Whole explosions, step by step with ServerExplosion's own methods, and the kinds `ServerLevel.explode` makes. */
public final class BlastFixture {
    /** What the explosion did to each entity. */
    static final class Log { boolean reached; float hurt, asked; boolean wounded, counted; Vec3 push; }
    static final Map<Entity, Log> LOGS = new IdentityHashMap<>();
    static Log log(Entity e) { return LOGS.computeIfAbsent(e, k -> new Log()); }
    static boolean wound(Entity e, float n) { log(e).wounded = true; log(e).hurt = n; return false; }

    static class Beast extends FixtureLiving {
        Beast(FakeLevel l, float w, float h) { super(l, w, h); }
        @Override public boolean hurtServer(ServerLevel l, DamageSource s, float n) { return wound(this, n); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }
    static class Man extends FixturePlayer {
        GameType mode = GameType.SURVIVAL;
        Man(FakeLevel l) { super(l, 0.6f, 1.8f, 1.62f); }
        @Override public GameType gameMode() { return mode == null ? GameType.SURVIVAL : mode; }
        @Override public boolean hurtServer(ServerLevel l, DamageSource s, float n) { return wound(this, n); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }
    static class Tnt extends PrimedTnt {
        Tnt(FakeLevel l) { super(EntityTypes.TNT, l); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }
    static class Item extends ItemEntity {
        Item(FakeLevel l) { super(EntityTypes.ITEM, l); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }
    static class Stand extends ArmorStand {
        Stand(FakeLevel l) { super(EntityTypes.ARMOR_STAND, l); }
        @Override public boolean hurtServer(ServerLevel l, DamageSource s, float n) { return wound(this, n); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }
    static class Picture extends Painting {
        Picture(FakeLevel l) { super(EntityTypes.PAINTING, l); }
        @Override public boolean hurtServer(ServerLevel l, DamageSource s, float n) { return wound(this, n); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }
    static class Cart extends MinecartTNT {
        Cart(FakeLevel l) { super(EntityTypes.TNT_MINECART, l); }
        @Override public boolean hurtServer(ServerLevel l, DamageSource s, float n) { return wound(this, n); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }
    static class Digger extends Warden {
        Digger(FakeLevel l) { super(EntityTypes.WARDEN, l); }
        @Override public boolean hurtServer(ServerLevel l, DamageSource s, float n) { return wound(this, n); }
        @Override public void pushFromExplosion(Vec3 v) { log(this).push = v; }
        @Override public void onExplosionHit(Entity by) { log(this).reached = true; }
    }

    /** The explosion's own calculator, listened to: what it answers goes straight into the entity's hurtServer. */
    static final class Listener extends ExplosionDamageCalculator {
        final ExplosionDamageCalculator to;
        Listener(ExplosionDamageCalculator to) { this.to = to; }
        @Override public Optional<Float> getBlockExplosionResistance(Explosion e, BlockGetter l, BlockPos p, BlockState b, net.minecraft.world.level.material.FluidState f) { return to.getBlockExplosionResistance(e, l, p, b, f); }
        @Override public boolean shouldBlockExplode(Explosion e, BlockGetter l, BlockPos p, BlockState b, float n) { return to.shouldBlockExplode(e, l, p, b, n); }
        @Override public boolean shouldDamageEntity(Explosion e, Entity t) { return to.shouldDamageEntity(e, t); }
        @Override public float getKnockbackMultiplier(Entity t) { return to.getKnockbackMultiplier(t); }
        @Override public float getEntityDamageAmount(Explosion e, Entity t, float seen) { float n = to.getEntityDamageAmount(e, t, seen); log(t).asked = n; log(t).counted = true; return n; }
    }

    static Field field(Class<?> c, String name) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); return f; }
    static Method method(Class<?> c, String name, Class<?>... args) throws Exception { Method m = c.getDeclaredMethod(name, args); m.setAccessible(true); return m; }

    static final String[] USUAL = {"stone", "dirt", "sand", "gravel", "oak_leaves", "oak_planks", "obsidian", "glass", "cobweb", "water", "lava", "rail", "powered_rail", "nether_portal",
        "soul_sand", "soul_soil", "netherrack", "bedrock", "end_stone_bricks", "tnt", "oak_door", "lever", "bell", "short_grass", "oak_slab", "barrier", "oak_stairs", "snow", "mud", "white_wool",
        "waterlogged", "end_portal_frame", "reinforced_deepslate", "light", "cave_air"};

    static BlockState block(Support.Rng r) {
        if (r.chance(0.1)) return Palette.shaped(r);
        String n = r.pick(USUAL);
        if (n.equals("waterlogged")) return Palette.named("oak_fence").setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
        if (n.equals("water") || n.equals("lava")) return Palette.fluid(r, n.equals("lava"));
        return Palette.named(n);
    }

    static Support.Small world(Support.Rng r, int cx, int cy, int cz, int half, boolean large) {
        int y0 = Math.max(-64, cy - half), y1 = Math.min(319, cy + half);
        Support.Small s = new Support.Small(cx - half, y0, cz - half, 2 * half + 1, y1 - y0 + 1, 2 * half + 1);
        int kind = r.below(6);
        if (large) {
            s.runs = true;
            BlockState weak = r.pick(new BlockState[]{Blocks.AIR.defaultBlockState(), Palette.named("short_grass"), Palette.named("snow")});
            s.fill(s.x0, y0, s.z0, s.x0 + s.sx, cy - 3, s.z0 + s.sz, weak);
            for (int k = 0; k < 40; k++) {
                int x = s.x0 + r.below(s.sx), y = y0 + r.below(s.sy), z = s.z0 + r.below(s.sz);
                s.fill(x, y, z, x + r.below(6), y + r.below(4), z + r.below(6), block(r));
            }
            return s;
        }
        double full = new double[]{0.0, 0.08, 0.3, 0.6, 1.0, 0.3}[kind];
        BlockState main = r.pick(new BlockState[]{Blocks.STONE.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Palette.named("soul_sand"), Palette.named("netherrack"), Palette.named("rail")});
        int floor = cy - r.below(4);
        for (int y = y0; y <= y1; y++) for (int z = s.z0; z < s.z0 + s.sz; z++) for (int x = s.x0; x < s.x0 + s.sx; x++) {
            if (r.chance(full)) s.set(x, y, z, r.chance(0.4) ? main : block(r));
            else if (y < floor && kind != 0) s.set(x, y, z, main);
            else if (kind == 5) s.set(x, y, z, Blocks.WATER.defaultBlockState());
        }
        return s;
    }

    static final int ORDINARY = 0, PORTALS = 1, RAILS = 2, SKULL = 3, IMMUNE = 4, ANCHOR = 5;
    static final int BEAST = 0, ITEM = 1, STAND = 2, PICTURE = 3, CART = 4, DIGGER = 5;

    /** Whether the source stands in water. */
    static boolean inWater;
    static Entity source(FakeLevel level, Support.Rng r, int which) throws Exception {
        return switch (which) {
            case 0 -> null;
            case 1 -> { PrimedTnt t = new PrimedTnt(EntityTypes.TNT, level) { @Override public boolean isInWater() { return inWater; } }; if (r.chance(0.5)) field(PrimedTnt.class, "owner").set(t, EntityReference.of(new Beast(level, 1, 1))); yield t; }
            case 2 -> { MinecartTNT m = new MinecartTNT(EntityTypes.TNT_MINECART, level) { @Override public boolean isInWater() { return inWater; } }; field(MinecartTNT.class, "fuse").setInt(m, r.chance(0.8) ? 0 : -1); yield m; }
            case 3 -> { WitherSkull s = new WitherSkull(EntityTypes.WITHER_SKULL, level) { @Override public boolean isInWater() { return inWater; } }; s.setDangerous(r.chance(0.7)); yield s; }
            case 4 -> new Creeper(EntityTypes.CREEPER, level) { @Override public boolean isInWater() { return inWater; } };
            case 5 -> new WindCharge(EntityTypes.WIND_CHARGE, level) { @Override public boolean isInWater() { return inWater; } };
            default -> new BreezeWindCharge(EntityTypes.BREEZE_WIND_CHARGE, level) { @Override public boolean isInWater() { return inWater; } };
        };
    }

    static void one(Support.Out w, FakeLevel level, Support.Rng r, int i, boolean large) throws Exception {
        LOGS.clear();
        int cy = r.chance(0.04) ? -63 + r.below(3) : r.chance(0.04) ? 317 + r.below(4) : 60 + r.below(10);
        double x = r.below(20) - 10, y = cy, z = r.below(20) - 10;
        x += r.chance(0.2) ? 0.5 : r.unit(); z += r.chance(0.2) ? 0.5 : r.unit(); y += r.chance(0.2) ? 0.0625 : r.unit();
        // Some at the end of the world, where rays stop.
        level.midX = level.midZ = 0;
        if (!large && i % 40 == 7) { boolean low = r.chance(0.5); if (r.chance(0.5)) { x += low ? -29999993 : 29999992; level.midX = low ? -1875000 : 1875000; } else { z += low ? -29999993 : 29999992; level.midZ = low ? -1875000 : 1875000; } }
        Vec3 center = new Vec3(x, y, z);
        int at = r.below(8);
        Entity source = source(level, r, at);
        float radius = large ? (float) r.range(9, 26) : r.pick(new Float[]{1.0f, 1.2f, 3.0f, 3.0f, 4.0f, 4.0f, 5.0f, 6.0f, (float) r.range(0, 7), 0.0f});
        if (at >= 5 && !large) radius = r.pick(new Float[]{1.2f, 3.0f});
        int half = large ? 40 : Math.min(9, (int) (radius * 1.6) + 2);
        BlockPos home = BlockPos.containing(center);
        Support.Small s = world(r, home.getX(), Math.max(-64, Math.min(319, cy)), home.getZ(), half, large);
        s.install(level);
        level.entities.clear();
        // The calculator: the source's own, or one that is named.
        ExplosionDamageCalculator calc = null;
        int blocks = ORDINARY;
        boolean breaks = true, hurts = true, sparesFlying = false;
        float push = 1.0f;
        List<Block> immune = List.of();
        BlockPos anchor = home;
        if (source instanceof MinecartTNT m && m.isPrimed()) blocks = RAILS;
        if (source instanceof WitherSkull k && k.isDangerous()) blocks = SKULL;
        if (source instanceof PrimedTnt && r.chance(0.5)) { calc = PrimedTnt.USED_PORTAL_DAMAGE_CALCULATOR; blocks = PORTALS; }
        if (source instanceof AbstractWindCharge) {
            blocks = IMMUNE; hurts = false; sparesFlying = true;
            calc = AbstractWindCharge.EXPLOSION_DAMAGE_CALCULATOR;
            if (source instanceof WindCharge) { calc = (ExplosionDamageCalculator) field(WindCharge.class, "EXPLOSION_DAMAGE_CALCULATOR").get(null); push = 1.22f; }
        } else if (source == null && r.chance(0.5)) {
            anchor = home.relative(r.pick(Direction.values()), r.below(2));
            if (s.has(anchor.getX(), anchor.getY(), anchor.getZ()) && anchor.getY() < 319) {
                BlockPos up = anchor.above();
                s.set(anchor.getX(), anchor.getY(), anchor.getZ(), Blocks.AIR.defaultBlockState());
                if (r.chance(0.7)) s.set(up.getX(), up.getY(), up.getZ(), Blocks.WATER.defaultBlockState());
                s.install(level);
                method(RespawnAnchorBlock.class, "explode", BlockState.class, ServerLevel.class, BlockPos.class).invoke(Blocks.RESPAWN_ANCHOR, Blocks.RESPAWN_ANCHOR.defaultBlockState(), level, anchor);
                calc = level.calculator;
                boolean wet = false;
                for (Field f : calc.getClass().getDeclaredFields()) if (f.getType() == boolean.class) { f.setAccessible(true); wet = f.getBoolean(calc); }
                if (wet) blocks = ANCHOR;
            }
        } else if (r.chance(0.25)) {
            breaks = r.chance(0.7); hurts = r.chance(0.6); sparesFlying = true;
            Optional<Float> times = r.chance(0.3) ? Optional.empty() : Optional.of(r.pick(new Float[]{0.0f, 0.5f, 1.22f, 2.5f}));
            push = times.orElse(1.0f);
            blocks = ORDINARY;
            Optional<HolderSet<Block>> set = Optional.empty();
            if (r.chance(0.5)) {
                blocks = IMMUNE;
                immune = List.of(Blocks.STONE, Blocks.OBSIDIAN, Blocks.WATER, Blocks.SOUL_SAND, Blocks.OAK_FENCE);
                set = Optional.of(HolderSet.direct(Block::builtInRegistryHolder, immune));
            }
            calc = new SimpleExplosionDamageCalculator(breaks, hurts, times, set);
        }
        boolean fire = r.chance(0.4), griefing = r.chance(0.7), wet = source != null && r.chance(0.2);
        level.getGameRules().set(GameRules.MOB_GRIEFING, griefing, null);
        inWater = wet;
        if (source != null) source.setPos(center);
        Explosion.BlockInteraction kind = r.pick(Explosion.BlockInteraction.values());
        long seed = r.below(1 << 30);
        level.seed(seed);
        ServerExplosion e = new ServerExplosion(level, source, level.damageSources().generic(), calc, center, radius, fire, kind);
        Field own = field(ServerExplosion.class, "damageCalculator");
        own.set(e, new Listener((ExplosionDamageCalculator) own.get(e)));

        ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
        s.write(o);
        Support.vec(o, center); o.writeFloat(radius); o.writeLong(seed);
        o.writeByte(blocks); o.writeInt(anchor.getX()); o.writeInt(anchor.getY()); o.writeInt(anchor.getZ());
        o.writeByte((breaks ? 1 : 0) | (hurts ? 2 : 0) | (sparesFlying ? 4 : 0) | (fire ? 8 : 0) | (griefing ? 16 : 0) | (wet ? 32 : 0) | (e.getIndirectSourceEntity() instanceof Mob ? 64 : 0));
        o.writeFloat(push);
        o.writeByte(kind.ordinal());
        o.writeByte(source instanceof WindCharge ? 1 : source instanceof BreezeWindCharge ? 2 : 0);
        o.writeByte(immune.size());
        for (Block b : immune) { var all = b.getStateDefinition().getPossibleStates(); o.writeShort(Block.getId(all.get(0))); o.writeShort(all.size()); }

        int n = r.below(7);
        List<Entity> targets = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int what = 0, extra = 0;
            Entity t;
            switch (r.below(12)) {
                case 0 -> { t = new Item(level); what = ITEM; }
                case 1 -> { Stand d = new Stand(level); d.setInvisible(r.chance(0.3)); t = d; what = STAND; extra = d.isInvisible() ? 1 : 0; }
                case 2 -> { t = new Picture(level); what = PICTURE; }
                case 3 -> { t = new Cart(level); what = CART; }
                case 4 -> { Digger d = new Digger(level); d.setPose(r.pick(new Pose[]{Pose.STANDING, Pose.DIGGING, Pose.EMERGING})); t = d; what = DIGGER; extra = d.getPose() == Pose.STANDING ? 0 : 1; }
                case 5 -> t = new Tnt(level);
                case 6, 7 -> { Man m = new Man(level); m.getAbilities().flying = r.chance(0.5); m.mode = r.chance(0.5) ? GameType.CREATIVE : GameType.SURVIVAL; m.boots = r.chance(0.3); t = m; }
                default -> { Beast b = new Beast(level, r.pick(new Float[]{0.6f, 1.4f, 0.3f, 4.0f}), r.pick(new Float[]{1.8f, 0.5f, 2.9f})); b.boots = r.chance(0.3); t = b; }
            }
            double far = 2 * radius + 2;
            Vec3 p = r.chance(0.03) ? center : center.add(r.range(-far, far) * r.unit(), r.range(-far, far) * r.unit(), r.range(-far, far) * r.unit());
            if (what == PICTURE) { field(Entity.class, "position").set(t, p); t.setBoundingBox(AABB.ofSize(p, 1, 1, 0.0625)); }
            else t.setPos(p);
            if (r.chance(0.3)) t.setShiftKeyDown(true);
            if (r.chance(0.2)) t.fallDistance = r.range(0, 5);
            if (r.chance(0.15)) field(Entity.class, "vehicle").set(t, new Beast(level, 1, 1));
            double held = 0;
            if (t instanceof LivingEntity l) { l.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE).setBaseValue(PushFixture.resist(r)); held = l.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE); }
            boolean flying = t instanceof Man m && m.getAbilities().flying;
            boolean snow = net.minecraft.world.level.block.PowderSnowBlock.canEntityWalkOnPowderSnow(t);
            // What an item has left tells that the damage reached it.
            int health = 0;
            if (t instanceof ItemEntity) { health = r.chance(0.3) ? 5 : 1 + r.below(200); field(ItemEntity.class, "health").setInt(t, health); }
            o.writeByte(what);
            o.writeByte(extra | (t.isPushedByExplosions() ? 2 : 0) | (flying ? 4 : 0) | (t.isDescending() ? 8 : 0) | (snow ? 16 : 0));
            Support.vec(o, t.position()); o.writeFloat(t instanceof PrimedTnt ? 0 : t.getEyeHeight());
            ClipFixture.box(o, t.getBoundingBox());
            o.writeDouble(t.fallDistance); o.writeDouble(held); o.writeInt(health);
            targets.add(t); level.entities.add(t);
        }
        o.writeByte(0); // so that a reader that loses its place notices

        @SuppressWarnings("unchecked") List<BlockPos> hit = (List<BlockPos>) method(ServerExplosion.class, "calculateExplodedPositions").invoke(e);
        a.writeInt(hit.size());
        for (BlockPos p : hit) spot(a, p, home);
        method(ServerExplosion.class, "hurtEntities").invoke(e);
        for (Entity t : targets) {
            Log l = log(t);
            // Items and lit TNT let nobody override hurtServer: for the others both must agree.
            if (t instanceof ItemEntity || t instanceof PrimedTnt) { l.wounded = l.counted; l.hurt = l.asked; }
            else if (l.wounded != l.counted || l.hurt != l.asked) throw new IllegalStateException("the damage changed on its way");
            // An item the damage destroys gets off what it rode, and only then vanilla asks whether to push it.
            a.writeByte((l.reached ? 1 : 0) | (l.wounded ? 2 : 0) | (l.push != null ? 4 : 0) | (t.isPushedByExplosions() ? 8 : 0));
            a.writeFloat(l.hurt); Support.vec(a, l.push == null ? Vec3.ZERO : l.push);
            a.writeInt(t instanceof ItemEntity ? field(ItemEntity.class, "health").getInt(t) : 0);
        }
        if (kind != Explosion.BlockInteraction.KEEP) {
            level.asked = new ArrayList<>();
            method(ServerExplosion.class, "interactWithBlocks", List.class).invoke(e, hit);
            List<BlockPos> order = level.asked;
            level.asked = null;
            if (!order.equals(hit)) throw new IllegalStateException("not the shuffled order");
            for (BlockPos p : order) spot(a, p, home);
            if (kind != Explosion.BlockInteraction.TRIGGER_BLOCK) for (BlockPos p : order) if (!level.getBlockState(p).isAir()) level.put(p.getX(), p.getY(), p.getZ(), Blocks.AIR.defaultBlockState());
        }
        if (fire) {
            level.placed = new ArrayList<>();
            method(ServerExplosion.class, "createFire", List.class).invoke(e, hit);
            a.writeInt(level.placed.size());
            for (var p : level.placed) { spot(a, p.getKey(), home); a.writeShort(Block.getId(p.getValue())); }
            level.placed = null;
        }
        a.writeInt(level.getRandom().nextInt(1000003));
        w.line("x" + i, in, out);
    }
    static void spot(DataOutputStream a, BlockPos p, BlockPos home) throws IOException {
        a.writeByte(p.getX() - home.getX()); a.writeByte(p.getY() - home.getY()); a.writeByte(p.getZ() - home.getZ());
    }

    /** `ServerLevel.explode` with every cause, rule and kind of source: which explosion it makes. */
    static void kinds(Support.Out w, FakeLevel level, Support.Rng r) throws Exception {
        level.reset();
        level.seed(1);
        int i = 0;
        for (Level.ExplosionInteraction cause : Level.ExplosionInteraction.values()) for (int rules = 0; rules < 16; rules++) for (int from : new int[]{0, 4, 5, 6}) {
            level.getGameRules().set(GameRules.MOB_GRIEFING, (rules & 1) != 0, null);
            level.getGameRules().set(GameRules.BLOCK_EXPLOSION_DROP_DECAY, (rules & 2) != 0, null);
            level.getGameRules().set(GameRules.MOB_EXPLOSION_DROP_DECAY, (rules & 4) != 0, null);
            level.getGameRules().set(GameRules.TNT_EXPLOSION_DROP_DECAY, (rules & 8) != 0, null);
            Explosion[] made = {null};
            ExplosionDamageCalculator spy = new ExplosionDamageCalculator() {
                @Override public Optional<Float> getBlockExplosionResistance(Explosion e, BlockGetter l, BlockPos p, BlockState b, net.minecraft.world.level.material.FluidState f) { made[0] = e; return Optional.empty(); }
            };
            float radius = r.pick(new Float[]{1.0f, 1.9999999f, 2.0f, 4.0f});
            level.real(source(level, r, from), spy, new Vec3(0.5, 100.5, 0.5), radius, cause);
            ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(in), a = new DataOutputStream(out);
            ServerExplosion e = (ServerExplosion) made[0];
            o.writeByte(cause.ordinal()); o.writeByte(rules); o.writeByte(from == 5 ? 1 : from == 6 ? 2 : 0); o.writeFloat(radius);
            a.writeByte(e.getBlockInteraction().ordinal());
            a.writeByte(e.canTriggerBlocks() ? 1 : 0); a.writeByte(e.shouldAffectBlocklikeEntities() ? 1 : 0); a.writeByte(e.isSmall() ? 1 : 0);
            w.line("k" + i++, in, out);
        }
    }

    public static void main(String[] args) throws Exception {
        Support.start();
        FakeLevel level = FakeLevel.make();
        PushFixture.registries(level);
        Support.Rng r = new Support.Rng(909);
        boolean large = args.length > 1;
        if (!large) try (Support.Out w = new Support.Out(Paths.get(args[0]), "blast_kinds.jsonl")) { kinds(w, level, r); }
        try (Support.Out w = new Support.Out(Paths.get(args[0]), large ? "blast_large.jsonl" : "blast.jsonl")) {
            for (int i = 0; i < (large ? 60 : 2400); i++) one(w, level, r, i, large);
        }
        System.exit(0);
    }
}
