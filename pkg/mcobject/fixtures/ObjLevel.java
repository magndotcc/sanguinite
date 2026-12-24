package mcentityfixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.phys.Vec3;

/** The level of mcentity's rig, with the features and rules vehicles ask for, and what decorations tell it. */
public class ObjLevel extends RigLevel {
    /** Whether `minecart_improvements` is on. */
    public boolean fresh;
    /** Whether sounds, game events and comparator updates are written down, and whether spawn protection is everywhere. */
    public boolean news, guarded;
    /** In the order of mcobject's HEARD_*, from 4 on. */
    static final String[] SOUNDS = {"item_frame.break", "item_frame.remove_item", "item_frame.add_item", "painting.break", "lead.untied", "cushion.break", "armor_stand.break", "about_to_spawn_item"};
    protected ObjLevel() {}
    @Override public FeatureFlagSet enabledFeatures() { return fresh ? FeatureFlagSet.of(FeatureFlags.VANILLA, FeatureFlags.MINECART_IMPROVEMENTS) : FeatureFlags.VANILLA_SET; }
    @Override public void clear(long seed) { super.clear(seed); fresh = false; news = false; guarded = false; rules = new GameRules(FeatureFlagSet.of(FeatureFlags.VANILLA, FeatureFlags.MINECART_IMPROVEMENTS)); rules.set(GameRules.MOB_DROPS, false, null); }
    @Override public boolean mayInteract(Entity e, BlockPos pos) { return !guarded; }
    @Override public <T extends Entity> boolean hasEntities(net.minecraft.world.level.entity.EntityTypeTest<Entity, T> type, net.minecraft.world.phys.AABB box, java.util.function.Predicate<? super T> which) {
        for (Entity e : entities) { T t = type.tryCast(e); if (t != null && e.getBoundingBox().intersects(box) && which.test(t)) return true; }
        return false;
    }
    @Override public boolean canSpreadFireAround(BlockPos pos) { return true; }
    void tell(String s) { if (news) events.append(s).append('\n'); }
    @Override public void updateNeighbourForOutputSignal(BlockPos pos, Block block) { tell("C " + pos.getX() + " " + pos.getY() + " " + pos.getZ()); }
    @Override public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {
        String name = event.unwrapKey().get().identifier().getPath();
        if (!name.equals("block_change") && !name.equals("entity_die") && !name.equals("entity_damage") && !name.equals("entity_place") && !name.equals("lightning_strike")) return;
        // Mobs and items have the same events, which are not the business of these recordings.
        if (!name.equals("entity_damage") && (!name.equals("entity_die") || context.sourceEntity() instanceof net.minecraft.world.entity.OminousItemSpawner || context.sourceEntity() instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon)) tell("G " + name + " " + (context.sourceEntity() == null ? 0 : context.sourceEntity().getId()));
        else if (StackWalker.getInstance().walk(q -> q.anyMatch(f -> f.getClassName().contains(".entity.decoration.") || f.getClassName().contains(".entity.vehicle.")))) tell("G " + name + " " + (context.sourceEntity() == null ? 0 : context.sourceEntity().getId()));
    }
    void heard(SoundEvent s) {
        String name = s.location().getPath();
        for (int i = 0; i < SOUNDS.length; i++) if (name.endsWith(SOUNDS[i])) tell("W " + (i + 4));
    }
    @Override public void playSound(Entity except, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch) { heard(sound); }
    @Override public void playSound(Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch) { heard(sound.value()); }
}
