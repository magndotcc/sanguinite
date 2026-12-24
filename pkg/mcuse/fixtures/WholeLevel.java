package mcentityfixtures;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.redstone.*;

/** `UseLevel` with vanilla's own chunks, block entities and neighbour updates, for the table of all items on all blocks. */
public class WholeLevel extends UseLevel {
    NeighborUpdater around;
    net.minecraft.util.debug.LevelDebugSynchronizers bugs;
    @Override public net.minecraft.util.debug.LevelDebugSynchronizers debugSynchronizers() { return bugs; }
    /** What an item counts for in a composter lies with the loot tables. */
    static net.minecraft.core.HolderLookup.Provider counts(net.minecraft.core.RegistryAccess all) {
        return new net.minecraft.core.RegistrySetBuilder().add(net.minecraft.core.registries.Registries.CONTEXT_INT_PROVIDER, net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders::bootstrap)
            .add(net.minecraft.core.registries.Registries.PREDICATE, net.minecraft.world.level.storage.loot.predicates.LootPredicates::bootstrap).build(all);
    }
    net.minecraft.world.item.crafting.RecipeManager recipes;
    /** Every place that was written since the case began. */
    Set<BlockPos> written;

    protected WholeLevel() {}

    static WholeLevel whole() throws Exception {
        WholeLevel l = (WholeLevel) create(WholeLevel.class, WholeChunks.class);
        ((WholeChunks) l.source).light = (Dark) allocate2(Dark.class);
        l.around = new CollectingNeighborUpdater(l, 1000000);
        l.written = new LinkedHashSet<>();
        put(Level.class, "neighborUpdater", l, l.around);
        put(Level.class, "blockEntityTickers", l, new ArrayList<>());
        put(Level.class, "pendingBlockEntityTickers", l, new ArrayList<>());
        put(Level.class, "thread", l, Thread.currentThread());
        put(net.minecraft.server.level.ServerLevel.class, "debugSynchronizers", l, l.bugs = new net.minecraft.util.debug.LevelDebugSynchronizers(l));
        put(net.minecraft.server.ReloadableServerRegistries.Holder.class, "registries", LOOT, counts(l.access));
        put(net.minecraft.server.level.ServerLevel.class, "blockEvents", l, new it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet<>());
        l.recipes = Support.recipes();
        l.recipes.finalizeRecipeLoading(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
        return l;
    }

    static final class Dark extends net.minecraft.server.level.ThreadedLevelLightEngine {
        private Dark() { super(null, null, false, null, null); }
        @Override public void checkBlock(BlockPos p) {}
        @Override public void updateSectionStatus(SectionPos p, boolean empty) {}
    }

    public static class WholeChunks extends Chunks {
        Dark light;
        private WholeChunks() { super(); }
        @Override public net.minecraft.server.level.ThreadedLevelLightEngine getLightEngine() { return light; }
        @Override public void onSectionEmptinessChanged(int x, int y, int z, boolean empty) {}
        @Override public net.minecraft.world.level.chunk.ChunkGenerator getGenerator() { return (net.minecraft.world.level.chunk.ChunkGenerator) allocate2(net.minecraft.world.level.levelgen.FlatLevelSource.class); }
        @Override public void blockChanged(BlockPos p) {}
        @Override public LevelChunk makeChunk(int x, int z) {
            LevelChunk c = super.makeChunk(x, z);
            c.setLoaded(true);
            return c;
        }
    }

    @Override public void reset() {
        source.chunks.clear();
        entities.clear();
        for (int x = -1; x <= 0; x++) for (int z = -1; z <= 0; z++) source.makeChunk(x, z);
    }
    @Override public void clear(long seed) {
        super.clear(seed);
        if (written != null) written.clear();
        ((List<?>) get(Level.class, "blockEntityTickers", this)).clear();
        ((List<?>) get(Level.class, "pendingBlockEntityTickers", this)).clear();
    }

    @Override public net.minecraft.world.item.crafting.RecipeManager recipeAccess() { return recipes; }
    @Override public BlockEntity getBlockEntity(BlockPos p) { return isOutsideBuildHeight(p) ? null : getChunkAt(p).getBlockEntity(p, LevelChunk.EntityCreationType.IMMEDIATE); }
    @Override public void setBlockEntity(BlockEntity e) { if (!isOutsideBuildHeight(e.getBlockPos())) getChunkAt(e.getBlockPos()).addAndRegisterBlockEntity(e); }
    @Override public void removeBlockEntity(BlockPos p) { if (!isOutsideBuildHeight(p)) getChunkAt(p).removeBlockEntity(p); }

    /** `Level.setBlock`. */
    @Override public boolean setBlock(BlockPos p, BlockState state, int flags, int limit) {
        if (isOutsideBuildHeight(p)) return false;
        BlockState old = getChunkAt(p).setBlockState(p, state, flags);
        if (old == null) return false;
        written.add(p.immutable());
        if (getBlockState(p) == state) {
            if ((flags & 1) != 0) {
                updateNeighborsAt(p, old.getBlock());
                if (state.hasAnalogOutputSignal()) updateNeighbourForOutputSignal(p, state.getBlock());
            }
            if ((flags & 16) == 0 && limit > 0) {
                int f = flags & -34;
                old.updateIndirectNeighbourShapes(this, p, f, limit - 1);
                state.updateNeighbourShapes(this, p, f, limit - 1);
                state.updateIndirectNeighbourShapes(this, p, f, limit - 1);
            }
        }
        return true;
    }
    /** `Level.destroyBlock`. */
    @Override public boolean destroyBlock(BlockPos p, boolean drop, net.minecraft.world.entity.Entity by, int limit) {
        BlockState s = getBlockState(p);
        if (s.isAir()) return false;
        s.getBlock().spawnDestroyParticles(this, p, s);
        if (drop) Block.dropResources(s, this, p, s.hasBlockEntity() ? getBlockEntity(p) : null, by, net.minecraft.world.item.ItemStack.EMPTY);
        var f = getFluidState(p);
        boolean gone = setBlock(p, f.createLegacyBlock(), 3, limit);
        if (gone) gameEvent(net.minecraft.world.level.gameevent.GameEvent.BLOCK_DESTROY, p, net.minecraft.world.level.gameevent.GameEvent.Context.of(by, s));
        return gone;
    }
    @Override public void updateNeighborsAt(BlockPos p, Block b) { updateNeighborsAt(p, b, ExperimentalRedstoneUtils.initialOrientation(this, null, null)); }
    @Override public void updateNeighborsAt(BlockPos p, Block b, Orientation o) { around.updateNeighborsAtExceptFromFacing(p, b, null, o); }
    @Override public void updateNeighborsAtExceptFromFacing(BlockPos p, Block b, Direction d, Orientation o) { around.updateNeighborsAtExceptFromFacing(p, b, d, o); }
    @Override public void neighborChanged(BlockPos p, Block b, Orientation o) { around.neighborChanged(p, b, o); }
    @Override public void neighborChanged(BlockState s, BlockPos p, Block b, Orientation o, boolean moved) { around.neighborChanged(s, p, b, o, moved); }
    @Override public void neighborShapeChanged(Direction d, BlockPos p, BlockPos from, BlockState s, int flags, int limit) { around.shapeUpdate(d, s, p, from, flags, limit); }
}
