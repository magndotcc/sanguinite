// The level of GenEdits: it notes what is asked of structure templates, chunks and commands instead of doing it.
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.core.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.*;
import net.minecraft.world.ticks.LevelTicks;

class EditLevel extends OtherLevel {
    static RegistryAccess access;
    Map<String, Template> templates;
    boolean disk, power;

    static EditLevel begin(long seed, long time) {
        EditLevel l = start(EditLevel.class, seed, time);
        l.templates = new TreeMap<>();
        l.disk = true;
        return l;
    }

    @Override public RegistryAccess registryAccess() { return access; }

    static EditLevel now() { return (EditLevel) GenOthers.level; }

    static final class Runs extends Commands {
        private Runs() { super(null); }
        @Override public void performPrefixedCommand(CommandSourceStack from, String command) {
            Vec3 p = from.getPosition();
            boolean powers = from.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) && !from.permissions().hasPermission(Permissions.COMMANDS_ADMIN);
            now().log("C " + p.x + " " + p.y + " " + p.z + " " + from.getEntity().getId() + " " + powers + " " + command);
        }
    }

    static final class Template extends StructureTemplate {
        String name, by;
        Vec3i big;
        @Override public Vec3i getSize() { return big; }
        @Override public String getAuthor() { return by; }
        @Override public boolean placeInWorld(ServerLevelAccessor level, BlockPos at, BlockPos pivot, StructurePlaceSettings s, RandomSource random, int flags) {
            String part = "1.0";
            for (var x : s.getProcessors()) if (x instanceof BlockRotProcessor b) part = "" + GenOthers.field(b, "integrity");
            String from = random == now().getRandom() ? "level" : "" + seedOf(random);
            now().log("T place " + name + " " + at(at) + " " + s.getMirror().ordinal() + " " + s.getRotation().ordinal() + " " + !s.isIgnoreEntities() + " " + s.getKnownShape() + " " + part + " "
                + (from.equals("level") || !GenEdits.fromClock ? from : "clock") + " " + flags);
            if (!at.equals(pivot)) throw new RuntimeException("pivot");
            return true;
        }
    }

    static long seedOf(RandomSource r) { return ((java.util.concurrent.atomic.AtomicLong) GenOthers.field(r, "seed")).get(); }

    void template(String name, Vec3i size, String by) {
        Template t = make(Template.class);
        t.name = name;
        t.big = size;
        t.by = by;
        templates.put(name, t);
    }

    static final class Manager extends StructureTemplateManager {
        private Manager() { super(null, null, null, null); }
        @Override public Optional<StructureTemplate> get(Identifier id) { return Optional.ofNullable(now().templates.get(id.toString())); }
        @Override public void remove(Identifier id) { now().log("T drop " + id); }
        @Override public boolean save(Identifier id) {
            now().log("T save " + id);
            return now().disk;
        }
        @Override public void store(Identifier id, StructureTemplate t) {
            List<String> blocks = new ArrayList<>();
            for (Object p : (List<?>) GenOthers.field(t, "palettes")) for (StructureBlockInfo b : ((StructureTemplate.Palette) p).blocks()) if (!b.state().isAir())
                blocks.add(String.format("%03d,%03d,%03d=%d", b.pos().getY(), b.pos().getZ(), b.pos().getX(), Block.getId(b.state())));
            Collections.sort(blocks);
            boolean air = false;
            for (Object p : (List<?>) GenOthers.field(t, "palettes")) for (StructureBlockInfo b : ((StructureTemplate.Palette) p).blocks()) air |= b.state().isAir();
            Vec3i s = t.getSize();
            now().log("T store " + id + " " + s.getX() + " " + s.getY() + " " + s.getZ() + " [" + t.getAuthor() + "] " + (air ? "air " : "") + String.join(" ", blocks));
        }
    }
    static final Manager MANAGER = make(Manager.class);
    @Override public StructureTemplateManager getStructureTemplateManager() { return MANAGER; }

    @SuppressWarnings("rawtypes")
    static final class Ticks extends LevelTicks {
        private Ticks() { super(null); }
        @Override public void clearArea(BoundingBox b) { now().log("k " + b.minX() + " " + b.minY() + " " + b.minZ() + " " + b.maxX() + " " + b.maxY() + " " + b.maxZ()); }
        @Override public boolean willTickThisTick(BlockPos p, Object type) { return false; }
    }
    static final Ticks TICKS = make(Ticks.class);
    @SuppressWarnings("unchecked") @Override public LevelTicks<Block> getBlockTicks() { return TICKS; }
    @Override public void clearBlockEvents(BoundingBox b) { }
    @Override public boolean setChunkForced(int x, int z, boolean on) {
        log("F " + x + " " + z + " " + on);
        return true;
    }
    @Override public boolean hasNeighborSignal(BlockPos p) { return power; }
    @Override public <T extends Entity> List<T> getEntitiesOfClass(Class<T> c, AABB bb, java.util.function.Predicate<? super T> want) {
        if (GenEdits.saving) log("E " + bb.minX + " " + bb.minY + " " + bb.minZ + " " + bb.maxX + " " + bb.maxY + " " + bb.maxZ);
        return super.getEntitiesOfClass(c, bb, want);
    }
}
