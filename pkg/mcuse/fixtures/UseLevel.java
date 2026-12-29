package mcentityfixtures;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/** mcentity's level, which also writes down sounds, game events, statistics, criteria and packets. */
public class UseLevel extends RigLevel {
    static UseLevel live;
    /** Where the nearest stronghold is, or nowhere. */
    public BlockPos stronghold;
    /** A block under spawn protection. */
    static BlockPos guarded;
    /** A block nobody may touch. */
    public BlockPos shielded;

    protected UseLevel() {}

    /** With the parts of dragons, last, as `Level.getEntities` has them. */
    @Override public java.util.List<net.minecraft.world.entity.Entity> getEntities(net.minecraft.world.entity.Entity except, net.minecraft.world.phys.AABB bb, java.util.function.Predicate<? super net.minecraft.world.entity.Entity> selector) {
        var out = super.getEntities(except, bb, selector);
        for (var e : entities) if (e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon d && d != except)
            for (var part : d.getSubEntities()) if (part != except && selector.test(part) && bb.intersects(part.getBoundingBox())) out.add(part);
        return out;
    }

    @Override public net.minecraft.world.level.saveddata.maps.MapId getFreeMapId() { return new net.minecraft.world.level.saveddata.maps.MapId(7); }
    @Override public void setMapData(net.minecraft.world.level.saveddata.maps.MapId id, net.minecraft.world.level.saveddata.maps.MapItemSavedData data) {
        log("Y " + data.centerX + " " + data.centerZ);
    }
    public static class Learnt extends net.minecraft.stats.ServerRecipeBook {
        private Learnt() { super(null); }
        @Override public int addRecipes(Collection<net.minecraft.world.item.crafting.RecipeHolder<?>> all, ServerPlayer p) { for (var r : all) log("Y " + r.id().identifier()); return all.size(); }
    }

    public static UseLevel create() throws Exception { return create(UseLevel.class, Chunks.class); }
    static UseLevel create(Class<? extends UseLevel> what, Class<? extends Chunks> how) throws Exception {
        RigLevel from = RigLevel.create();
        UseLevel to = (UseLevel) allocate2(what);
        copy(RigLevel.class, from, to);
        live = to;
        Server.LEVEL = to;
        put(net.minecraft.server.MinecraftServer.class, "levels", SERVER, new LinkedHashMap<>(Map.of(Level.OVERWORLD, to)));
        Chunks source = (Chunks) allocate2(how);
        copy(FakeChunkSource.class, get(FakeLevel.class, "source", from), source);
        source.ourLevel = to;
        put(ServerChunkCache.class, "level", source, to);
        put(FakeLevel.class, "source", to, source);
        put(net.minecraft.server.MinecraftServer.class, "packetProcessor", SERVER, new net.minecraft.network.PacketProcessor(Thread.currentThread()));
        // Nobody is an operator.
        var ops = allocate2(net.minecraft.server.players.ServerOpList.class);
        put(net.minecraft.server.players.StoredUserList.class, "map", ops, OPS);
        put(net.minecraft.server.players.PlayerList.class, "ops", SERVER.getPlayerList(), ops);
        put(net.minecraft.server.players.PlayerList.class, "server", SERVER.getPlayerList(), SERVER);
        var managers = allocate2(net.minecraft.server.ReloadableServerResources.class);
        put(net.minecraft.server.ReloadableServerResources.class, "fullRegistryHolder", managers, LOOT);
        put(net.minecraft.server.ReloadableServerResources.class, "recipes", managers, allocate2(NoRecipes.class));
        var all = Class.forName("net.minecraft.server.MinecraftServer$ReloadableResources");
        var maker = all.getDeclaredConstructors()[0];
        maker.setAccessible(true);
        put(net.minecraft.server.MinecraftServer.class, "resources", SERVER, maker.newInstance(null, managers));
        return to;
    }

    /** Only the colours of a lamb of two like parents are looked up here, and two like dyes make nothing. */
    static class NoRecipes extends net.minecraft.world.item.crafting.RecipeManager {
        NoRecipes() { super(null); }
        /** Every recipe with "known" in its name exists. */
        @Override public Optional<net.minecraft.world.item.crafting.RecipeHolder<?>> byKey(net.minecraft.resources.ResourceKey<net.minecraft.world.item.crafting.Recipe<?>> id) {
            return id.identifier().getPath().contains("known") ? Optional.of(new net.minecraft.world.item.crafting.RecipeHolder<>(id, null)) : Optional.empty();
        }
        @Override public <I extends net.minecraft.world.item.crafting.RecipeInput, T extends net.minecraft.world.item.crafting.Recipe<I>> Optional<net.minecraft.world.item.crafting.RecipeHolder<T>> getRecipeFor(net.minecraft.world.item.crafting.RecipeType<T> type, I input, Level l) { return Optional.empty(); }
    }

    static final Map<String, Object> OPS = new HashMap<>();
    /** All players may use what only operators may, or none. */
    static void op(boolean yes) {
        OPS.clear();
        for (Entity e : yes ? Rig.made : List.<Entity>of()) if (e instanceof ServerPlayer p) OPS.put(p.getUUID().toString(), new net.minecraft.server.players.ServerOpListEntry(p.nameAndId(), net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER, false));
    }

    /** Suspicious sand and gravel: the brush itself is `mctile`'s, here every third stroke is the last. */
    static class Dusty extends net.minecraft.world.level.block.entity.BrushableBlockEntity {
        static int strokes;
        Dusty(BlockPos p, net.minecraft.world.level.block.state.BlockState s) { super(p, s); }
        @Override public boolean brush(long time, ServerLevel level, net.minecraft.world.entity.LivingEntity user, net.minecraft.core.Direction d, net.minecraft.world.item.ItemStack brush) {
            log("Y brushed " + getBlockPos().getX() + " " + getBlockPos().getY() + " " + getBlockPos().getZ() + " " + d.get3DDataValue());
            return ++strokes % 3 == 0;
        }
    }
    @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p) {
        var s = getBlockState(p);
        return s.getBlock() instanceof net.minecraft.world.level.block.BrushableBlock ? new Dusty(p.immutable(), s) : super.getBlockEntity(p);
    }
    @Override public <T extends Entity> boolean hasEntities(net.minecraft.world.level.entity.EntityTypeTest<Entity, T> type, net.minecraft.world.phys.AABB box, java.util.function.Predicate<? super T> which) { return !getEntities(type, box, which).isEmpty(); }
    /** Only map 8 exists, and it covers this place. */
    @Override public net.minecraft.world.level.saveddata.maps.MapItemSavedData getMapData(net.minecraft.world.level.saveddata.maps.MapId id) {
        return id.id() == 8 ? net.minecraft.world.level.saveddata.maps.MapItemSavedData.createFresh(0, 0, (byte) 0, true, false, Level.OVERWORLD) : null;
    }

    static final Loot LOOT = new Loot();
    /** Loot is another package's: here every table gives the same two things, without a draw. */
    static class Loot extends net.minecraft.server.ReloadableServerRegistries.Holder {
        Loot() { super(null); }
        @Override public net.minecraft.world.level.storage.loot.LootTable getLootTable(net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> id) {
            log("X " + id.identifier().getPath());
            var table = net.minecraft.world.level.storage.loot.LootTable.lootTable();
            // A fish and something that is none, and what the bobber says about the water and its luck.
            if (id.identifier().getPath().equals("gameplay/fishing")) return new net.minecraft.world.level.storage.loot.LootTable.Builder().withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool().add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(net.minecraft.world.item.Items.COD))).withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool().add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(net.minecraft.world.item.Items.BRICK))).build();
            // What blocks drop is their own package's: only that they do is written down.
            for (int n = 0; n < (id.identifier().getPath().startsWith("blocks/") ? 0 : 2); n++) table.withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool().add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(net.minecraft.world.item.Items.BRICK)));
            return table.build();
        }
    }

    @Override public net.minecraft.world.item.crafting.RecipeManager recipeAccess() { return SERVER.getRecipeManager(); }

    static void copy(Class<?> of, Object from, Object to) throws Exception {
        for (Class<?> c = of; c != null; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                f.set(to, f.get(from));
            }
    }

    static void log(String s) { if (live != null && live.events != null) live.events.append(s).append('\n'); }
    static int id(Entity e) { return e == null ? 0 : e.getId(); }
    static String f(float v) { return Rig.f(v); }

    /** What a player is sent. */
    /** Whether the screen for a sign's text is written down: only `Boards` asks for it. */
    static boolean editors;
    /** Every game event with its block and who caused it, for `Matrix`. */
    static List<String> felt;
    static void sent(int to, Packet<?> p) {
        if (editors && p instanceof ClientboundOpenSignEditorPacket s) log("E " + s.slot().name().toLowerCase(java.util.Locale.ROOT));
        switch (p) {
            case ClientboundSetEntityMotionPacket m -> log("P " + to + " motion " + m.id());
            case ClientboundBlockUpdatePacket b -> log("P " + to + " block " + b.getPos().getX() + " " + b.getPos().getY() + " " + b.getPos().getZ());
            case ClientboundOpenBookPacket b -> log("P " + to + " book " + b.hand().ordinal());
            case ClientboundCooldownPacket c -> log("P " + to + " cooldown " + c.cooldownGroup() + " " + c.duration());
            case ClientboundEntityEventPacket e -> log("P " + to + " event " + e.getEventId());
            case ClientboundSetHeldSlotPacket s -> log("P " + to + " slot " + s.slot());
            case ClientboundSystemChatPacket s -> {
                log("P " + to + " chat " + s.overlay());
                // The debug stick's words are part of what it does.
                if (s.content().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().startsWith("item.minecraft.debug_stick")) {
                    var line = new StringBuilder("Y " + t.getKey());
                    for (Object x : t.getArgs()) line.append(' ').append(x);
                    log(line.toString());
                }
            }
            case ClientboundPlayerAbilitiesPacket s -> log("P " + to + " abilities");
            case ClientboundOpenScreenPacket s -> log("P " + to + " screen");
            case ClientboundSetEntityLinkPacket s -> log("W " + s.getSourceId() + " led " + s.getDestId());
            case ClientboundMountScreenOpenPacket s -> log("P " + to + " mount " + s.getEntityId());
            case ClientboundSwingAnimationPacket s -> log("W " + to + " swing");
            case ClientboundAnimatePacket s -> log("W " + to + " animate " + s.getId() + " " + s.getAction());
            default -> {}
        }
    }

    /** Whether a swing that is sent to who swings, too, has a line of its own; only `Both` wants it. */
    static boolean tellsOwn;

    public static class Chunks extends FakeChunkSource {
        protected Chunks() { super(); }
        @Override public void sendToTrackingPlayersAndSelf(Entity e, Packet<? super ClientGamePacketListener> p) {
            sent(id(e), p);
            if (tellsOwn && p instanceof ClientboundSwingAnimationPacket) log("Z own");
        }
        @Override public void sendToTrackingPlayers(Entity e, Packet<? super ClientGamePacketListener> p) { sent(id(e), p); }
    }

    /** Statistics by name, in the order they are given. */
    public static class Counted extends net.minecraft.stats.ServerStatsCounter {
        private Counted() { super(null, null); }
        @Override public void setValue(Player player, net.minecraft.stats.Stat<?> stat, int count) {}
        @Override public int getValue(net.minecraft.stats.Stat<?> stat) { return 0; }
        @Override public void increment(Player player, net.minecraft.stats.Stat<?> stat, int count) { log("S " + id(player) + " " + stat.getName() + " " + count); }
    }

    /** Criteria by name; nobody waits for any. */
    public static class Raised extends net.minecraft.server.PlayerAdvancements {
        int who;
        private Raised() { super(null, null, null, null, null); }
        @Override public <T extends net.minecraft.advancements.CriterionTriggerInstance> Map<net.minecraft.server.PlayerAdvancements.TriggerInstanceKey, T> getTriggerMapForType(net.minecraft.advancements.triggers.CriterionTrigger<T> t) {
            log("C " + who + " " + BuiltInRegistries.TRIGGER_TYPES.getKey(t).getPath());
            return null;
        }
    }

    // Draws from the random source that only makes seeds for sounds are not written down.
    @Override public void playSeededSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
        log("N " + sound.value().location() + " " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + " " + source.ordinal() + " " + f(volume) + " " + f(pitch) + " " + id(except));
    }
    @Override public void playSeededSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, long seed) {
        playSeededSound(except, x, y, z, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source, volume, pitch, seed);
    }
    @Override public void playSeededSound(Entity except, Entity on, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
        log("O " + sound.value().location() + " " + id(on) + " " + source.ordinal() + " " + f(volume) + " " + f(pitch) + " " + id(except));
    }
    @Override public void playSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch) { playSeededSound(except, x, y, z, sound, source, volume, pitch, 0); }
    @Override public void playSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch) { playSeededSound(except, x, y, z, sound, source, volume, pitch, 0); }
    /** The level events that a player caused and is not sent, while `felt` is written. */
    static final List<Integer> hushed = new ArrayList<>();
    @Override public void levelEvent(Entity source, int type, BlockPos pos, int data) {
        if (felt != null && source instanceof Player) hushed.add(type);
        super.levelEvent(source, type, pos, data);
    }
    @Override public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {
        if (felt != null) felt.add("g" + event.unwrapKey().get().identifier().getPath() + "," + net.minecraft.util.Mth.floor(pos.x) + "," + net.minecraft.util.Mth.floor(pos.y) + "," + net.minecraft.util.Mth.floor(pos.z) + "," + (context.sourceEntity() == null ? "nobody" : context.sourceEntity() instanceof Player ? "player" : BuiltInRegistries.ENTITY_TYPE.getKey(context.sourceEntity().getType()).getPath()));
        log("Q " + event.unwrapKey().get().identifier().getPath() + " " + Rig.d(pos.x) + " " + Rig.d(pos.y) + " " + Rig.d(pos.z) + " " + id(context.sourceEntity()));
    }
    @Override public <T extends ParticleOptions> int sendParticles(T p, double x, double y, double z, int n, double a, double b, double c, double s) {
        log("Z " + BuiltInRegistries.PARTICLE_TYPE.getKey(p.getType()).getPath() + " " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + " " + n + " " + Rig.d(a) + " " + Rig.d(b) + " " + Rig.d(c) + " " + Rig.d(s));
        return 0;
    }
    /** All other ways to send particles come through here: three speeds, and how the client scatters them. */
    @Override public <T extends ParticleOptions> int sendParticles(T p, boolean far, boolean always, double x, double y, double z, int n, double a, double b, double c, double u, double v, double w, net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket.RandomizationType how) {
        String with = p instanceof net.minecraft.core.particles.SpellParticleOption s ? ":" + RigLevel.get(net.minecraft.core.particles.SpellParticleOption.class, "color", s) + ":" + f(s.getPower()) : "";
        log("Zz " + BuiltInRegistries.PARTICLE_TYPE.getKey(p.getType()).getPath() + with + " " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + " " + n + " " + Rig.d(a) + " " + Rig.d(b) + " " + Rig.d(c) + " " + Rig.d(u) + " " + Rig.d(v) + " " + Rig.d(w) + " " + how.ordinal() + (far ? " far" : "") + (always ? " always" : ""));
        return 0;
    }
    /** Whom a smash with a mace left with dust to throw up when they land; asked once after each step. */
    static void dusty() {
        for (Entity e : live.entities) if (e instanceof net.minecraft.server.level.ServerPlayer p && (Boolean) RigLevel.get(net.minecraft.server.level.ServerPlayer.class, "spawnExtraParticlesOnFall", p)) {
            log("dusty " + e.getId());
            p.setSpawnExtraParticlesOnFall(false);
        }
    }
    @Override public void destroyBlockProgress(int id, BlockPos p, int progress) { log("K " + id + " " + p.getX() + " " + p.getY() + " " + p.getZ() + " " + progress); }
    @Override public void globalLevelEvent(int type, BlockPos p, int data) { log("G " + type + " " + p.getX() + " " + p.getY() + " " + p.getZ() + " " + data); }
    /** Lightning that came down since the last step was written: it gets its place and its cause only after it is added. */
    static final java.util.List<net.minecraft.world.entity.LightningBolt> bolts = new java.util.ArrayList<>();
    @Override public boolean addFreshEntity(Entity e) {
        if (e instanceof net.minecraft.world.entity.LightningBolt b) bolts.add(b);
        return super.addFreshEntity(e);
    }
    @Override public boolean mayInteract(Entity e, BlockPos p) { return !p.equals(shielded); }
    @Override public BlockPos findNearestMapStructure(net.minecraft.tags.TagKey<net.minecraft.world.level.levelgen.structure.Structure> tag, BlockPos origin, int radius, boolean skip) { return stronghold; }
    @Override public Entity getEntity(int id) { for (Entity e : entities) if (e.getId() == id) return e; return null; }
    @Override public Entity getEntityOrPart(int id) { return getEntity(id); }

    /** Ticks that blocks ask for; nobody waits for them. */
    static class NoTicks<T> extends net.minecraft.world.ticks.LevelTicks<T> {
        NoTicks() { super(p -> true); }
        @Override public void schedule(net.minecraft.world.ticks.ScheduledTick<T> t) {}
    }
    static final NoTicks<net.minecraft.world.level.block.Block> BLOCK_TICKS = new NoTicks<>();
    static final NoTicks<net.minecraft.world.level.material.Fluid> FLUID_TICKS = new NoTicks<>();
    @Override public net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.block.Block> getBlockTicks() { return BLOCK_TICKS; }
    @Override public net.minecraft.world.ticks.LevelTicks<net.minecraft.world.level.material.Fluid> getFluidTicks() { return FLUID_TICKS; }

    // A new block acts at once, as `LevelChunk.setBlockState` lets it: lava beside water turns to stone.
    @Override public boolean setBlock(BlockPos p, net.minecraft.world.level.block.state.BlockState state, int flags, int limit) {
        if (isOutsideBuildHeight(p)) return false;
        var old = getBlockState(p);
        if (!super.setBlock(p, state, flags, limit)) return false;
        if ((flags & 512) == 0) state.onPlace(this, p.immutable(), old, false);
        // The rest of `Level.setBlock`: the blocks around take their new shapes.
        if (getBlockState(p) == state && (flags & 16) == 0 && limit > 0) {
            int f = flags & -34;
            old.updateIndirectNeighbourShapes(this, p, f, limit - 1);
            state.updateNeighbourShapes(this, p, f, limit - 1);
            state.updateIndirectNeighbourShapes(this, p, f, limit - 1);
        }
        return true;
    }

    @Override public void neighborShapeChanged(net.minecraft.core.Direction d, BlockPos p, BlockPos from, net.minecraft.world.level.block.state.BlockState s, int flags, int limit) {
        net.minecraft.world.level.redstone.NeighborUpdater.executeShapeUpdate(this, d, p, from, s, flags, limit);
    }

    // The blocks around take their shapes, but are not told of the change: redstone is mcblock's.
    @Override public void updateNeighborsAt(BlockPos p, net.minecraft.world.level.block.Block b) {}
    @Override public void neighborChanged(BlockPos p, net.minecraft.world.level.block.Block b, net.minecraft.world.level.redstone.Orientation o) {}
    @Override public void neighborChanged(net.minecraft.world.level.block.state.BlockState s, BlockPos p, net.minecraft.world.level.block.Block b, net.minecraft.world.level.redstone.Orientation o, boolean moved) {}
    @Override public void updateNeighborsAt(BlockPos p, net.minecraft.world.level.block.Block b, net.minecraft.world.level.redstone.Orientation o) {}
    @Override public void updateNeighborsAtExceptFromFacing(BlockPos p, net.minecraft.world.level.block.Block b, net.minecraft.core.Direction d, net.minecraft.world.level.redstone.Orientation o) {}

    @Override public void blockEvent(BlockPos p, net.minecraft.world.level.block.Block b, int x, int y) {}

    // As `Level.destroyBlock`, but nothing drops: loot is another package's.
    @Override public boolean destroyBlock(BlockPos p, boolean drop, Entity by, int limit) {
        var s = getBlockState(p);
        if (s.isAir()) return false;
        s.getBlock().spawnDestroyParticles(this, p, s);
        boolean gone = setBlock(p, getFluidState(p).createLegacyBlock(), 3, limit);
        if (gone) gameEvent(GameEvent.BLOCK_DESTROY, p, GameEvent.Context.of(by, s));
        return gone;
    }

    @Override public void clear(long seed) {
        super.clear(seed);
        stronghold = null;
        shielded = null;
        guarded = null;
        op(false);
        Dusty.strokes = 0;
    }
}
