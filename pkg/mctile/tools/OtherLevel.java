// A TickLevel with players and mobs, for the block entities that look at them. What is another package's work (light, loot,
// lines of sight, whether a mob may spawn) has simple made-up rules here, which world_tests.blood has too.
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.attribute.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.warden.WardenSpawnTracker;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;

class OtherLevel extends TickLevel {
    List<ServerPlayer> crowd;
    List<String> late;
    BlockPos lastChanged;
    int born;
    boolean finalizing, refuses;
    /** Whether somebody asks for those who look into a container. */
    boolean looking;
    boolean bees, creakings;
    long worldSeed;

    static OtherLevel start(long seed, long time) { return start(OtherLevel.class, seed, time); }

    static <T extends OtherLevel> T start(Class<T> c, long seed, long time) {
        T l = create(c, seed, time);
        l.crowd = new ArrayList<>();
        l.late = new ArrayList<>();
        l.worldSeed = seed;
        put(ServerLevel.class, l, "players", l.crowd);
        return l;
    }

    long randomSeed() {
        try {
            Field f = LegacyRandomSource.class.getDeclaredField("seed");
            f.setAccessible(true);
            return ((java.util.concurrent.atomic.AtomicLong) f.get(getRandom())).get();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ---------- somebody ----------

    static String effect(MobEffectInstance e) { return e.getEffect().unwrapKey().get().identifier() + " " + e.getDuration() + " " + e.getAmplifier() + " " + e.isAmbient(); }

    /** Advancements that wait for nothing. */
    static final net.minecraft.server.PlayerAdvancements NONE = make(net.minecraft.server.PlayerAdvancements.class);
    static { put(net.minecraft.server.PlayerAdvancements.class, NONE, "activeTriggers", new HashMap<>()); }

    static final class Fake extends ServerPlayer {
        boolean alive, creative, spectator, wet, reach, careful, damped, filters;
        /** The containers they have open, and how far they reach. */
        Set<BlockPos> opened;
        double range;
        Map<Holder<MobEffect>, MobEffectInstance> effects;
        WardenSpawnTracker tracker;
        private Fake() { super(null, null, null, null); }
        @Override public boolean isAlive() { return alive; }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean isSpectator() { return spectator; }
        @Override public boolean isInWaterOrRain() { return wet; }
        @Override public boolean isWithinBlockInteractionRange(BlockPos p, double extra) { return reach; }
        @Override public boolean isSteppingCarefully() { return careful; }
        @Override public boolean dampensVibrations() { return damped; }
        @Override public boolean hasInfiniteMaterials() { return false; }
        @Override public float getLuck() { return 0; }
        @Override public String getPlainTextName() { return "x"; }
        @Override public boolean isTextFilteringEnabled() { return filters; }
        @Override public boolean canUseGameMasterBlocks() { return true; }
        @Override public void sendSystemMessage(net.minecraft.network.chat.Component m, boolean overlay) { ((OtherLevel) level()).log("M " + getId() + " " + (overlay ? 1 : 0) + " " + GenEdits.text(m)); }
        @Override public void openDialog(Holder<net.minecraft.server.dialog.Dialog> d) { ((OtherLevel) level()).log("D " + getId() + " " + d.unwrapKey().map(k -> k.identifier().toString()).orElse("own")); }
        @Override public boolean hasContainerOpen(net.minecraft.world.level.block.entity.ContainerOpenersCounter c, BlockPos p) { return opened.contains(p); }
        @Override public double getContainerInteractionRange() { return range; }
        @Override public void awardStat(net.minecraft.stats.Stat<?> s, int n) { }
        @Override public WardenSpawnTracker getWardenSpawnTracker() { return tracker; }
        @Override public net.minecraft.server.PlayerAdvancements getAdvancements() { ((OtherLevel) level()).late.add("built " + getId()); return NONE; }
        @Override public boolean hasEffect(Holder<MobEffect> e) { return effects.containsKey(e); }
        @Override public MobEffectInstance getEffect(Holder<MobEffect> e) { return effects.get(e); }
        @Override public boolean removeEffect(Holder<MobEffect> e) {
            ((OtherLevel) level()).log("w- " + getId() + " " + e.unwrapKey().get().identifier());
            return effects.remove(e) != null;
        }
        @Override public boolean addEffect(MobEffectInstance e, Entity from) {
            ((OtherLevel) level()).log("w " + getId() + " " + effect(e));
            return true;
        }
    }

    Fake player(Vec3 at) {
        Fake p = make(Fake.class);
        p.alive = true;
        p.reach = true;
        p.effects = new HashMap<>();
        p.opened = new HashSet<>();
        p.tracker = new WardenSpawnTracker(0, 0, 0);
        put(Entity.class, p, "type", EntityTypes.PLAYER);
        put(Entity.class, p, "level", this);
        put(Entity.class, p, "uuid", new UUID(7, ++born));
        put(Entity.class, p, "random", new LegacyRandomSource(1));
        put(Entity.class, p, "passengers", com.google.common.collect.ImmutableList.of());
        put(ServerPlayer.class, p, "gameMode", make(ServerPlayerGameMode.class));
        put(ServerPlayerGameMode.class, p.gameMode, "gameModeForPlayer", GameType.SURVIVAL);
        p.setId(getNextEntityId());
        move(p, at);
        crowd.add(p);
        return p;
    }

    void move(Entity e, Vec3 at) {
        if (!(e instanceof Fake)) {
            e.setPos(at);
            return;
        }
        put(Entity.class, e, "position", at);
        put(Entity.class, e, "blockPosition", BlockPos.containing(at));
        put(Entity.class, e, "bb", EntityTypes.PLAYER.getDimensions().makeBoundingBox(at));
        try {
            U.putFloat(e, U.objectFieldOffset(Entity.class.getDeclaredField("eyeHeight")), 1.62F);
        } catch (Exception x) {
            throw new RuntimeException(x);
        }
        put(Entity.class, e, "dimensions", EntityTypes.PLAYER.getDimensions());
    }

    static final class Peasant extends Villager {
        Peasant(OtherLevel l) { super(EntityTypes.VILLAGER, l); }
        @Override public boolean addEffect(MobEffectInstance e, Entity from) { ((OtherLevel) level()).log("w " + getId() + " " + effect(e)); return true; }
    }
    static final class Bandit extends Pillager {
        Bandit(OtherLevel l) { super(EntityTypes.PILLAGER, l); }
        @Override public boolean addEffect(MobEffectInstance e, Entity from) { ((OtherLevel) level()).log("w " + getId() + " " + effect(e)); return true; }
    }
    static final class Drowner extends Zombie {
        boolean wet;
        Drowner(OtherLevel l) { super(EntityTypes.ZOMBIE, l); }
        @Override public boolean isInWaterOrRain() { return wet; }
        @Override public boolean hurtServer(ServerLevel l, net.minecraft.world.damagesource.DamageSource s, float amount) { ((OtherLevel) l).log("h " + getId() + " " + amount); return true; }
        @Override public boolean addEffect(MobEffectInstance e, Entity from) { ((OtherLevel) level()).log("w " + getId() + " " + effect(e)); return true; }
    }
    static final class Corpse extends Zombie {
        int charge;
        Corpse(OtherLevel l) { super(EntityTypes.ZOMBIE, l); }
        @Override protected int getBaseExperienceReward(ServerLevel l) { return charge; }
        @Override public boolean shouldDropExperience() { return true; }
    }

    <T extends Entity> T mob(T e, Vec3 at) {
        e.setPos(at);
        e.setUUID(new UUID(7, ++born));
        entities.add(e);
        return e;
    }

    // ---------- what the level says ----------

    @Override public Entity getEntity(UUID id) {
        for (Entity e : crowd) if (e.getUUID().equals(id)) return e;
        for (Entity e : entities) if (!e.isRemoved() && e.getUUID().equals(id)) return e;
        return null;
    }
    @Override public Entity getEntityInAnyDimension(UUID id) { return getEntity(id); }
    @Override public List<ServerPlayer> players() { return crowd; }
    @Override public <T extends Entity> List<T> getEntities(net.minecraft.world.level.entity.EntityTypeTest<Entity, T> type, AABB bb, Predicate<? super T> selector) {
        List<T> out = new ArrayList<>();
        List<Entity> all = new ArrayList<>(crowd);
        all.addAll(entities);
        for (Entity e : all) {
            T t = type.tryCast(e);
            if (t != null && !e.isRemoved() && e.getBoundingBox().intersects(bb) && selector.test(t)) out.add(t);
        }
        return out;
    }
    @Override public List<Entity> getEntities(Entity except, AABB bb, Predicate<? super Entity> selector) {
        if (except == null) log("B " + bb.minX + " " + bb.minY + " " + bb.minZ + " " + bb.maxX + " " + bb.maxY + " " + bb.maxZ);
        List<Entity> out = super.getEntities(except, bb, selector);
        if (looking) for (Entity e : crowd) if (e.getBoundingBox().intersects(bb) && selector.test(e)) out.add(e);
        return out;
    }
    static final net.minecraft.server.waypoints.ServerWaypointManager WAYPOINTS = new net.minecraft.server.waypoints.ServerWaypointManager();
    @Override public net.minecraft.server.waypoints.ServerWaypointManager getWaypointManager() { return WAYPOINTS; }
    @Override public long getSeed() { return worldSeed; }
    @Override public int getHeight(Heightmap.Types type, int x, int z) {
        for (int y = 100; y > 40; y--) if (!getBlockState(new BlockPos(x, y, z)).isAir()) return y + 1;
        return getMinY();
    }
    @Override public int getBrightness(LightLayer layer, BlockPos p) { return p.getX() * 3 + p.getY() * 5 + p.getZ() * 7 & 15; }
    @Override public int getRawBrightness(BlockPos p, int dark) { return getBrightness(LightLayer.BLOCK, p); }
    @Override public int getEffectiveSkyBrightness(BlockPos p) { return p.getX() + p.getY() + p.getZ() & 15; }
    @Override public float getPathfindingCostFromLightLevels(BlockPos p) { return (p.getX() + p.getZ() & 1) == 0 ? 1 : -1; }
    @Override public boolean isUnobstructed(Entity e) { return ((int) e.getYRot() & 3) != 0; }
    @Override public boolean noCollision(AABB bb) { return getBlockState(BlockPos.containing((bb.minX + bb.maxX) / 2, bb.minY, (bb.minZ + bb.maxZ) / 2)).isAir(); }
    @Override public BlockHitResult clip(ClipContext c) {
        Vec3 a = c.getFrom(), b = c.getTo();
        for (int i = 0; i <= 64; i++) {
            double part = i / 64.0;
            BlockPos p = BlockPos.containing(a.x + (b.x - a.x) * part, a.y + (b.y - a.y) * part, a.z + (b.z - a.z) * part);
            if (GenOthers.solid(getBlockState(p))) return new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false);
        }
        return BlockHitResult.miss(b, Direction.UP, BlockPos.containing(b));
    }
    @Override public EnvironmentAttributeSystem environmentAttributes() {
        return EnvironmentAttributeSystem.builder().addConstantLayer(EnvironmentAttributes.BEES_STAY_IN_HIVE, v -> bees).addConstantLayer(EnvironmentAttributes.CREAKING_ACTIVE, v -> creakings).build();
    }
    @Override public LevelData getLevelData() {
        return (LevelData) Proxy.newProxyInstance(OtherLevel.class.getClassLoader(), new Class<?>[] {WritableLevelData.class}, (o, m, a) -> m.getName().equals("getDifficulty") ? difficulty : null);
    }
    @Override public DifficultyInstance getCurrentDifficultyAt(BlockPos p) {
        finalizing = true;
        return new DifficultyInstance(difficulty, 0, 0, 0);
    }
    /** Tells where the random numbers were after a mob got ready, which is another package's work. */
    void settled() {
        if (finalizing) log("f " + randomSeed());
        finalizing = false;
    }

    // ---------- what happens ----------

    @Override public void blockEntityChanged(BlockPos pos) {
        super.blockEntityChanged(pos);
        lastChanged = pos.immutable();
    }
    @Override public void updateNeighbourForOutputSignal(BlockPos pos, Block block) {
        if (!pos.equals(lastChanged)) log("m " + at(pos));
        lastChanged = null;
    }
    @Override public void neighborShapeChanged(Direction d, BlockPos p, BlockPos q, BlockState s, int flags, int limit) { if (d == Direction.WEST) log("S " + at(q)); }
    @Override public boolean addFreshEntity(Entity e) {
        if (e instanceof net.minecraft.world.entity.item.ItemEntity) return super.addFreshEntity(e);
        if (e instanceof OminousItemSpawner s) {
            log("O " + e.getX() + " " + e.getY() + " " + e.getZ() + " " + GenOthers.field(s, "spawnItemAfterTicks") + " " + snbt(s.getItem()));
            return true;
        }
        if (e instanceof ExperienceOrb o) {
            log("X " + e.getX() + " " + e.getY() + " " + e.getZ() + " " + o.getValue());
            return true;
        }
        if (refuses) return false;
        e.setUUID(new UUID(7, ++born));
        entities.add(e);
        if (e instanceof Creaking) return true;
        String more = "";
        if (e instanceof Bee b) more = " " + (b.hasSavedFlowerPos() ? at(b.getSavedFlowerPos()) : "-") + " " + b.hasNectar() + " " + b.getAge() + " " + (b.getHivePos() == null ? "-" : at(b.getHivePos()));
        log("e " + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() + " " + born + " " + e.getX() + " " + e.getY() + " " + e.getZ() + " " + e.getYRot() + more);
        return true;
    }
    @Override public boolean tryAddFreshEntityWithPassengers(Entity e) {
        settled();
        return addFreshEntity(e);
    }
    /** How often a minecart said that its spawner waits again. */
    int waits;
    @Override public void broadcastEntityEvent(Entity e, byte event) {
        if (event == 20) log("a " + born);
        if (event == 1 && e instanceof net.minecraft.world.entity.vehicle.minecart.MinecartSpawner) waits++;
    }
    @Override public <T extends ParticleOptions> int sendParticles(T p, double x, double y, double z, int n, double a, double b, double c, double s) {
        if (p instanceof VibrationParticleOption v) {
            Vec3 to = v.getDestination().getPosition(this).get();
            log("p vibration " + x + " " + y + " " + z + " " + to.x + " " + to.y + " " + to.z + " " + v.getArrivalInTicks() + " -");
            return 1;
        }
        if (p.getType() == ParticleTypes.BLOCK_CRUMBLE) return 1;
        return super.sendParticles(p, x, y, z, n, a, b, c, s);
    }
    @Override public <T extends ParticleOptions> int sendParticles(T p, boolean far, boolean always, double x, double y, double z, int n, double a, double b, double c, double s) {
        if (p instanceof TrailParticleOption t) {
            log("p trail " + x + " " + y + " " + z + " " + t.target().x + " " + t.target().y + " " + t.target().z + " " + t.duration() + " " + t.color());
            return 1;
        }
        return super.sendParticles(p, far, always, x, y, z, n, a, b, c, s);
    }
    @Override public void playSeededSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
        String name = sound.value().location().getPath();
        if (name.startsWith("entity.creaking")) return;
        // The creaking came: where it is, and the random numbers after that.
        if (name.equals("block.creaking_heart.spawn")) {
            Entity e = entities.getLast();
            log("K " + randomSeed() + " " + born + " " + GenOthers.creaking((Creaking) e));
        }
        super.playSeededSound(except, x, y, z, sound, source, volume, pitch, seed);
    }
    @Override public void playSeededSound(Entity except, Entity from, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) { }
    @Override public void gameEvent(Holder<GameEvent> e, Vec3 p, GameEvent.Context c) {
        if (c.sourceEntity() instanceof Creaking || e.is(GameEvent.ENTITY_DISMOUNT)) return;
        super.gameEvent(e, p, c);
    }
}
