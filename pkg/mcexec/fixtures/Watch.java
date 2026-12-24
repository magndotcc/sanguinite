package mcexecfixtures;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.server.players.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.*;

/**
 * Writes what a command does, in order. A line `name TAB arguments TAB = result` for everything it asks the server to do; after it, lines
 * that begin with a small sign tell the state it left: `:` what that act changed, `~` what changed without one.
 */
public final class Watch {
    public static PrintWriter out;
    static boolean on;
    static int depth;
    static String line;
    static String summoning;
    static boolean fresh;
    static CommandRig rig;

    // --- Text ---

    static String d(double v) { return Long.toHexString(Double.doubleToRawLongBits(v)); }
    static String f(float v) { return Integer.toHexString(Float.floatToRawIntBits(v)); }
    static String esc(String s) { return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r"); }
    static String nbt(Tag t) { return esc(t.toString()); }
    /** With the keys as the map has them, which `data get` shows. */
    static String ordered(Tag t) { StringBuilder b = new StringBuilder(); order(t, b); return esc(b.toString()); }
    private static void order(Tag t, StringBuilder b) {
        if (t instanceof CompoundTag c) {
            b.append('{');
            for (String k : c.keySet()) {
                String one = StringTag.valueOf(k).toString();
                if (b.charAt(b.length() - 1) != '{') b.append(',');
                b.append(one).append(':');
                order(c.get(k), b);
            }
            b.append('}');
        } else if (t instanceof ListTag l) {
            b.append('[');
            for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); order(l.get(i), b); }
            b.append(']');
        } else b.append(t);
    }
    static String text(Component c) {
        return nbt(ComponentSerialization.CODEC.encodeStart(rig.access.createSerializationContext(NbtOps.INSTANCE), c).getOrThrow());
    }
    static String pos(BlockPos p) { return p.getX() + "\t" + p.getY() + "\t" + p.getZ(); }
    @SuppressWarnings("unchecked") static String result(Object r) {
        if (r == null) return "-";
        if (r instanceof WorldRig.Text t) return t.of();
        if (r instanceof Boolean b) return b ? "1" : "0";
        if (r instanceof ItemStack s) return s.isEmpty() ? "-" : stack(s);
        if (r instanceof List<?> l && (l.isEmpty() || l.getFirst() instanceof ItemStack)) return String.join("\u001e", ((List<ItemStack>) l).stream().map(Watch::result).toList());
        if (r instanceof List<?> l) return String.join(",", ((List<net.minecraft.advancements.AdvancementHolder>) l).stream().map(h -> h.id().toString()).toList());
        if (r instanceof Double v) return d(v);
        if (r instanceof Float v && line != null && line.startsWith("compute")) return f(v);
        if (r instanceof net.minecraft.world.level.block.state.BlockState s) return Integer.toString(net.minecraft.world.level.block.Block.getId(s));
        return r instanceof Number || r instanceof Enum<?> ? r.toString() : "?";
    }
    /** What runs aside is run at once. */
    static net.minecraft.TracingExecutor atOnce() {
        return new net.minecraft.TracingExecutor(new java.util.concurrent.AbstractExecutorService() {
            @Override public void execute(Runnable r) { r.run(); }
            @Override public void shutdown() {}
            @Override public List<Runnable> shutdownNow() { return List.of(); }
            @Override public boolean isShutdown() { return false; }
            @Override public boolean isTerminated() { return false; }
            @Override public boolean awaitTermination(long n, java.util.concurrent.TimeUnit u) { return true; }
        });
    }
    static Object get(Class<?> c, String name, Object on) {
        try { Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(on); }
        catch (Exception e) { throw new IllegalStateException(name, e); }
    }
    static void put(Class<?> c, String name, Object on, Object v) {
        try { Field f = c.getDeclaredField(name); f.setAccessible(true); f.set(on, v); }
        catch (Exception e) { throw new IllegalStateException(name, e); }
    }

    // --- Randomness ---

    static long next;
    /** `RandomSource.create()`. */
    public static RandomSource random() {
        // For tools/bot/replay, which gives the running server the same numbers.
        if (LIVE && open()) out.println("randseed\t= " + next);
        return new LegacyRandomSource(next++);
    }
    static final boolean LIVE = "1".equals(System.getenv("LIVE"));

    static boolean open() { return on && depth == 0 && summoning == null; }

    /** The random source of a level, which commands draw from. */
    static final class Drawn extends LegacyRandomSource {
        Drawn(long seed) { super(seed); }
        @Override public int nextInt(int bound) { int v = super.nextInt(bound); if (open()) act("rand\t" + bound, v); return v; }
        @Override public long nextLong() { long v = super.nextLong(); if (open()) act("randlong", v); return v; }
    }
    /** What `Collections.shuffle` draws from. */
    static final class Shuffled extends java.util.Random {
        Shuffled(long seed) { super(seed); }
        @Override public int nextInt(int bound) { int v = super.nextInt(bound); if (open()) act("rand\t" + bound, v); return v; }
    }

    // --- Acts ---

    static void start() { on = true; depth = 0; line = null; summoning = null; fresh = false; }
    static void stop() { summoning = null; depth = 0; changes('~'); on = false; }
    /** Hundreds of advancements may change in one command: what came of that is told once, before anything else. */
    static boolean late;
    static boolean sprints() { return on && line != null && (line.startsWith("tick.stopSprinting") || line.startsWith("test.reset")); }
    static final List<String> held = new ArrayList<>();
    static final List<Entity> ended = new ArrayList<>();
    /** An entity is out of the world for good. */
    static void end(Entity e) { if (on && depth > 0 && line != null) ended.add(e); else rig.server.getScoreboard().entityRemoved(e); }
    public static <T, K> java.util.stream.Collector<T, ?, Map<K, List<T>>> grouping(java.util.function.Function<? super T, ? extends K> by) {
        return java.util.stream.Collectors.groupingBy(by, LinkedHashMap::new, java.util.stream.Collectors.toList());
    }

    /** Something done, with what came of it. */
    static void act(String what, Object r) { due(); done(what, r); }
    /** To be called before something is done that `done` tells. */
    static void due() { if (open()) changes('~'); }
    static void done(String what, Object r) {
        out.println(what + "\t= " + result(r));
        changes(':');
    }

    public static void before(String name, Object self, Object[] a) {
        if (!on) return;
        if (summoning != null) {
            if (name.equals("sendSystemMessage")) summoning = null;
            else { if (name.equals("finalizeSpawn")) fresh = true; depth++; return; }
        }
        // No places were found: that is told by an error.
        if (name.equals("sendSystemMessage")) failedSpread();
        // An act that threw never came to its end.
        if (name.equals("sendSystemMessage") && ((Component) a[0]).toString().contains("command.failed")) { depth = 0; line = null; }
        // What it tells comes after it here.
        if (depth == 1 && sprints() && name.equals("sendSystemMessage")) held.add(describe(name, self, a) + "\t= -");
        if (depth++ > 0) return;
        if (name.equals("load") && self instanceof Entity e && !rig.seated(e)) {
            summoning = nbt(input(a[0]));
            fresh = false;
            return;
        }
        // A waypoint is changed just before it is tracked anew: that belongs to this act.
        // So is an attribute that an entity makes its own when it is asked for.
        if (!(late && name.startsWith("perform")) && !name.equals("trackWaypoint") && !(self instanceof net.minecraft.world.entity.ai.attributes.AttributeInstance)) changes('~');
        line = describe(name, self, a);
    }

    public static void after(Object r) {
        if (!on) return;
        if (depth > 0) depth--;
        if (depth > 0 || line == null) return;
        // What may be there needs no telling.
        if (line.startsWith("refuse\t") && Boolean.TRUE.equals(r)) { line = null; return; }
        // An attribute it doesn't have: nothing was done.
        if (line.startsWith("attribute.reset") && Boolean.FALSE.equals(r)) { line = null; return; }
        // A shape that stays as it is needs no telling.
        if (line.startsWith("shape\t") && line.endsWith("\t" + result(r))) { line = null; return; }
        // `resetTest` tells only of a structure that was placed.
        out.println(line + "\t= " + (line.startsWith("test.reset\t") ? held.isEmpty() ? "0" : "1" : line.startsWith("pick\t") ? pos(((BlockHitResult) r).getBlockPos()).replace('\t', ',') : line.startsWith("test.set") || line.startsWith("timelines") ? "-" : result(r)));
        late = line.startsWith("advancement\t");
        line = null;
        if (!late) changes(':');
        held.forEach(out::println);
        held.clear();
        // What is gone leaves its team now, so that the packets about it come after this act.
        List<Entity> left = List.copyOf(ended);
        ended.clear();
        for (Entity e : left) rig.server.getScoreboard().entityRemoved(e);
    }

    /** A number provider's arithmetic failed. */
    public static void threw(ArithmeticException e) {
        if (!on) return;
        if (depth > 0) depth--;
        if (depth > 0 || line == null) return;
        out.println(line + "\t= !" + esc(e.getMessage()));
        line = null;
        changes(':');
    }

    static void failedSpread() {
        if (line == null || !line.startsWith("spreadPositions")) return;
        out.println(line + "\t= failed");
        line = null;
        depth = 0;
    }

    static Tag input(Object v) {
        CompoundTag t = (CompoundTag) get(v.getClass(), "input", v);
        return t.copy();
    }

    static String who(Entity e) { return e == null ? "-" : Integer.toString(rig.index(e)); }

    @SuppressWarnings("unchecked") static String describe(String name, Object self, Object[] a) {
        if (self instanceof Entity e) {
            String w = name + "\t" + who(e);
            switch (name) {
                case "addTag", "removeTag": return w + "\t" + esc((String) a[0]);
                case "load": return w + "\t" + nbt(input(a[0]));
                case "kill": return w + "\t" + rig.dim((ServerLevel) a[0]);
                case "lookAt":
                    if (a.length == 3) return w + "\t" + a[0] + "\t" + who((Entity) a[1]) + "\t" + a[2];
                    return w + "\t" + a[0] + "\t" + vec((Vec3) a[1]);
                case "forceSetRotation": return w + "\t" + f((float) a[0]) + "\t" + a[1] + "\t" + f((float) a[2]) + "\t" + a[3];
                case "startRiding": return w + "\t" + who((Entity) a[0]) + "\t" + a[1] + "\t" + a[2];
                case "stopRiding", "removeAllEffects": return w;
                case "hurtServer": {
                    DamageSource s = (DamageSource) a[1];
                    return w + "\t" + rig.dim((ServerLevel) a[0]) + "\t" + s.typeHolder().unwrapKey().get().identifier() + "\t" + f((float) a[2]) + "\t"
                        + who(s.getDirectEntity()) + "\t" + who(s.getEntity()) + "\t" + (s.sourcePositionRaw() == null ? "-" : vec(s.sourcePositionRaw()));
                }
                case "addEffect": {
                    MobEffectInstance i = (MobEffectInstance) a[0];
                    return w + "\t" + BuiltInRegistries.MOB_EFFECT.getId(i.getEffect().value()) + "\t" + i.getDuration() + "\t" + i.getAmplifier() + "\t" + i.isAmbient() + "\t"
                        + i.isVisible() + "\t" + i.showIcon() + "\t" + who(a.length > 1 ? (Entity) a[1] : null);
                }
                case "removeEffect": return w + "\t" + BuiltInRegistries.MOB_EFFECT.getId((MobEffect) ((Holder<?>) a[0]).value());
                case "giveExperiencePoints", "giveExperienceLevels", "setExperiencePoints", "setExperienceLevels": return w + "\t" + a[0];
                case "setRespawnPosition": {
                    var c = (ServerPlayer.RespawnConfig) a[0];
                    var r = c.respawnData();
                    return w + "\t" + rig.dim(rig.server.getLevel(r.dimension())) + "\t" + pos(r.pos()) + "\t" + f(r.yaw()) + "\t" + f(r.pitch()) + "\t" + c.forced() + "\t" + a[1];
                }
                case "swing": {
                    if (a.length != 3) return null;
                    var i = (net.minecraft.world.item.component.SwingAnimation) a[1];
                    return w + "\t" + ((net.minecraft.world.InteractionHand) a[0]).ordinal() + "\t" + i.type().getId() + "\t" + i.duration() + "\t" + a[2];
                }
                case "awardRecipes", "resetRecipes": {
                    var all = (Collection<net.minecraft.world.item.crafting.RecipeHolder<?>>) a[0];
                    return name + "\t" + who(e) + "\t" + (all.size() == 1 ? all.iterator().next().id().identifier() : all.size() == rig.server.getRecipeManager().getLearnableRecipes().size() ? "*" : "?");
                }
                case "pick": return w + "\t" + d((double) a[0]);
                case "setCamera": return w + "\t" + who((Entity) a[0]);
                case "addPostEffect", "removePostEffect": return w + "\t" + a[0];
                case "clearPostEffects": return w;
                case "openDialog": {
                    var h = (Holder<net.minecraft.server.dialog.Dialog>) a[0];
                    return w + "\t" + (h.unwrapKey().isPresent() ? h.unwrapKey().get().identifier() : nbt(net.minecraft.server.dialog.Dialog.DIRECT_CODEC.encodeStart(rig.access.createSerializationContext(NbtOps.INSTANCE), h.value()).getOrThrow()));
                }
                case "setGameMode": return w + "\t" + ((GameType) a[0]).getId();
                case "sendSystemMessage": return "tell\t" + who(e) + "\t" + text((Component) a[0]) + (a.length > 1 && (boolean) a[1] ? "\toverlay" : "");
                case "sendChatMessage": return "chat\t" + who(e) + "\t" + bound((ChatType.Bound) a[2]) + "\t" + said((OutgoingChatMessage) a[0]);
                case "teleportTo":
                    if (a.length != 8) return null;
                    return w + "\t" + rig.dim((ServerLevel) a[0]) + "\t" + d((double) a[1]) + "\t" + d((double) a[2]) + "\t" + d((double) a[3]) + "\t" + relatives((Set<?>) a[4]) + "\t"
                        + f((float) a[5]) + "\t" + f((float) a[6]) + "\t" + a[7];
                default: return null;
            }
        }
        if (self instanceof net.minecraft.world.level.block.entity.TestInstanceBlockEntity b && !name.startsWith("load")) return test(name, b, a);
        if (self instanceof net.minecraft.world.level.block.entity.TestBlockEntity b && a.length == 0) return "test." + name + "\t" + rig.dim((ServerLevel) b.getLevel()) + "\t" + pos(b.getBlockPos());
        if (self instanceof net.minecraft.gametest.framework.GameTestInfo i) {
            if (i.hasFailed()) return null;
            AABB b = i.getStructureBounds().inflate(1.0);
            return "test.discard\t" + rig.dim(i.getLevel()) + "\t" + d(b.minX) + "\t" + d(b.minY) + "\t" + d(b.minZ) + "\t" + d(b.maxX) + "\t" + d(b.maxY) + "\t" + d(b.maxZ);
        }
        if (name.equals("clearSpaceForStructure")) return "test.space\t" + rig.dim((ServerLevel) a[1]) + "\t" + box((net.minecraft.world.level.levelgen.structure.BoundingBox) a[0]);
        if (self instanceof net.minecraft.gametest.framework.TestEnvironmentDefinition.Timelines t)
            return name.equals("setup") ? "timelines.push\t" + rig.dim((ServerLevel) a[0]) + "\t" + String.join(",", t.timelines().stream().map(WorldRig::name).toList()) : "timelines.pop\t" + rig.dim((ServerLevel) a[0]);
        if (self instanceof BlockEntity b && name.equals("setComponents"))
            return name + "\t" + rig.dim((ServerLevel) b.getLevel()) + "\t" + pos(b.getBlockPos()) + "\t" + nbt(net.minecraft.core.component.DataComponentMap.CODEC.encodeStart(rig.access.createSerializationContext(NbtOps.INSTANCE), (net.minecraft.core.component.DataComponentMap) a[0]).getOrThrow());
        if (self instanceof net.minecraft.server.waypoints.ServerWaypointManager m) {
            var icon = ((net.minecraft.world.waypoints.WaypointTransmitter) a[0]).waypointIcon();
            return "waypoint\t" + rig.dimOf(m) + "\t" + who((Entity) a[0]) + "\t" + icon.style.identifier() + "\t" + (icon.color.isPresent() ? icon.color.get() : "-");
        }
        if (name.equals("updateFromNeighbourShapes"))
            return a[1] instanceof ServerLevel l ? "shape\t" + rig.dim(l) + "\t" + pos((BlockPos) a[2]) + "\t" + result(a[0]) : null;
        if (name.equals("spreadPositions")) {
            var c = (Vec2) a[0];
            return name + "\t" + rig.dim((ServerLevel) a[2]) + "\t" + f(c.x) + "\t" + f(c.y) + "\t" + d((double) a[1]) + "\t" + d((double) a[4]) + "\t" + d((double) a[7]) + "\t" + a[8] + "\t" + ((Object[]) a[9]).length;
        }
        if (name.equals("setPlayerPositions")) {
            // Whose place is whose, by the number of each place in the order of its first one.
            StringBuilder s = new StringBuilder(name + "\t" + rig.dim((ServerLevel) a[1]) + "\t" + a[3] + "\t");
            List<Object> teams = new ArrayList<>();
            int i = 0;
            for (Entity e : (Collection<Entity>) a[0]) {
                Object team = (boolean) a[4] ? (e instanceof Player ? e.getTeam() : null) : e;
                if (!teams.contains(team)) teams.add(team);
                s.append(i++ > 0 ? "," : "").append(who(e)).append(':').append(teams.indexOf(team));
            }
            return s.toString();
        }
        if (name.equals("canPlaceItem")) return "refuse\t" + pos(((BlockEntity) self).getBlockPos()) + "\t" + a[0] + "\t" + result(a[1]);
        if (self instanceof BlockEntity b) return name + "\t" + rig.dim((ServerLevel) b.getLevel()) + "\t" + pos(b.getBlockPos()) + "\t" + nbt(input(a[0]));
        if (self instanceof Inventory i && name.equals("clearOrCountMatchingItems")) return (boolean) a[1] ? null : "clear\t" + who(i.player);
        if (self instanceof SlotAccess slot) {
            // Slots inside an item are changed with the item.
            if (name.equals("set") && slot.getClass().getSimpleName().isEmpty() && Arrays.stream(slot.getClass().getDeclaredFields()).anyMatch(x -> x.getName().equals("val$setter") && get(slot.getClass(), "val$setter", slot).getClass().getName().contains("MutableContainer"))) return null;
            return "put\t" + result(a[0]);
        }
        if (name.startsWith("lambda$applyModifier")) return "modify\t" + result(a[2]);
        if (a.length == 1 && a[0] instanceof net.minecraft.world.level.storage.loot.LootContext c && (name.equals("test") || name.endsWith("Unsafe"))) {
            // Others ask such things as well.
            if (StackWalker.getInstance().walk(s -> s.noneMatch(f -> f.getClassName().startsWith("net.minecraft.server.commands.") && (f.getClassName().contains("ExecuteCommand") || f.getClassName().contains("ComputeCommand") || f.getClassName().contains("DataCommands")) || f.getClassName().contains(".EntitySelector")))) return null;
            var state = c.getOptional(LootContextParams.BLOCK_STATE);
            String at = vec(c.getOptional(LootContextParams.ORIGIN)), me = who((Entity) c.getOptional(LootContextParams.THIS_ENTITY));
            if (name.equals("test")) return "test\t" + named(Registries.PREDICATE, self) + "\t" + rig.dim(c.getLevel()) + "\t" + at + "\t" + me;
            boolean whole = name.equals("getIntUnsafe");
            return "compute\t" + (whole ? "i" : "f") + "\t" + (whole ? named(Registries.CONTEXT_INT_PROVIDER, self) : named(Registries.CONTEXT_FLOAT_PROVIDER, self)) + "\t" + at + "\t" + me + "\t" + (state == null ? "-" : result(state)) + "\t" + who((Entity) c.getOptional(LootContextParams.TARGET_ENTITY));
        }
        if (self instanceof net.minecraft.world.level.storage.loot.LootTable t) return a.length == 1 && a[0] instanceof net.minecraft.world.level.storage.loot.LootParams p ? roll(t, p) : null;
        if (self instanceof ItemStack s) {
            for (Entity e : rig.all) if (!rig.gone.contains(e) && e instanceof LivingEntity l && l.getMainHandItem() == s) return "enchant\t" + who(e) + "\t" + rig.access.lookupOrThrow(Registries.ENCHANTMENT).getId(((Holder<net.minecraft.world.item.enchantment.Enchantment>) a[0]).value()) + "\t" + a[1];
            return null;
        }
        if (self instanceof net.minecraft.world.entity.ai.attributes.AttributeInstance i) {
            for (Entity e : rig.all) if (!rig.gone.contains(e) && e instanceof LivingEntity l && l.getAttributes().getInstance(i.getAttribute()) == i) {
                String at = "attribute." + name + "\t" + who(e) + "\t" + BuiltInRegistries.ATTRIBUTE.getId(i.getAttribute().value()) + "\t";
                if (a[0] instanceof Double v) return at + d(v);
                if (a[0] instanceof net.minecraft.world.entity.ai.attributes.AttributeModifier m) return at + m.id() + "\t" + d(m.amount()) + "\t" + m.operation().ordinal();
                return at + a[0];
            }
            return null;
        }
        if (self instanceof net.minecraft.world.entity.ai.attributes.AttributeMap m) {
            for (Entity e : rig.all) if (!rig.gone.contains(e) && e instanceof LivingEntity l && l.getAttributes() == m) return "attribute.reset\t" + who(e) + "\t" + BuiltInRegistries.ATTRIBUTE.getId(((Holder<net.minecraft.world.entity.ai.attributes.Attribute>) a[0]).value());
            return null;
        }
        if (name.equals("flushDirty")) return "flush\t" + who((Entity) a[0]) + "\t" + a[1];
        if (name.equals("getAdvancements")) return "advancements\t" + ((Holder.Reference<?>) a[1]).key().identifier() + "\t" + a[2];
        if (name.startsWith("perform") && self instanceof Enum<?> k) {
            if (!(a[1] instanceof net.minecraft.advancements.AdvancementHolder h)) return null;
            return "advancement\t" + who((Entity) a[0]) + "\t" + h.id() + "\t" + (k.ordinal() == 0) + "\t" + (a.length > 2 ? esc((String) a[2]) : "-");
        }
        if (self instanceof Inventory i) { ItemStack s = (ItemStack) a[0]; if (s.isEmpty()) return null; return "give\t" + who(i.player) + "\t" + stack(s); }
        if (self instanceof net.minecraft.world.level.border.WorldBorder b) {
            StringBuilder s = new StringBuilder("border." + name + "\t" + rig.dimOf(b));
            for (int i = 0; i < a.length - (name.equals("lerpSizeBetween") ? 1 : 0); i++) s.append('\t').append(a[i] instanceof Double v ? d(v) : a[i]);
            return s.toString();
        }
        if (self instanceof net.minecraft.world.clock.ServerClockManager) {
            String s = "clock." + name + "\t" + rig.clock((Holder<?>) a[0]);
            return s + "\t" + (a[1] instanceof Float v ? f(v) : a[1] instanceof ResourceKey<?> k ? k.identifier() : a[1]);
        }
        if (self instanceof net.minecraft.server.rcon.RconConsoleSource) return "tell\trcon\t" + text((Component) a[0]);
        if (self.getClass().getName().endsWith("$CloseableCommandBlockSource")) return "tell\tblock\t" + text((Component) a[0]);
        if (self instanceof StoredUserList<?, ?> l) {
            String list = l instanceof UserBanList ? "bans" : l instanceof IpBanList ? "ipbans" : l instanceof UserWhiteList ? "whitelist" : "ops";
            Object entry = a[0], user = entry instanceof StoredUserEntry<?> e ? user(e) : entry;
            String more = entry instanceof BanListEntry<?> b ? "\t" + esc(b.getSource()) + "\t" + (b.getReason() == null ? "-" : "=" + esc(b.getReason())) : "";
            return list + "." + name + "\t" + (user instanceof NameAndId n ? esc(n.name()) : esc(user.toString())) + more;
        }
        if (self instanceof PlayerList) {
            if (name.equals("broadcastChatMessage")) {
                if (!(a[1] instanceof net.minecraft.commands.CommandSourceStack)) return null;
                PlayerChatMessage m = (PlayerChatMessage) a[0];
                return "chat\t*\t" + bound((ChatType.Bound) a[2]) + "\t" + esc(m.signedContent()) + "\t" + text(m.decoratedContent());
            }
            return name + (a.length > 0 ? "\t" + esc(((NameAndId) a[0]).name()) : "");
        }
        if (self instanceof net.minecraft.server.ServerTickRateManager) return "tick." + name + (a.length == 0 || name.equals("stopSprinting") ? "" : "\t" + (a[0] instanceof Float v ? f(v) : a[0]));
        return null;
    }
    static String box(net.minecraft.world.level.levelgen.structure.BoundingBox b) { return b.minX() + "\t" + b.minY() + "\t" + b.minZ() + "\t" + b.maxX() + "\t" + b.maxY() + "\t" + b.maxZ(); }
    /** What is done with a test instance block. */
    private static String test(String name, net.minecraft.world.level.block.entity.TestInstanceBlockEntity b, Object[] a) {
        String at = "\t" + rig.dim((ServerLevel) b.getLevel()) + "\t" + pos(b.getBlockPos());
        switch (name) {
            case "set": {
                var d = (net.minecraft.world.level.block.entity.TestInstanceBlockEntity.Data) a[0];
                return "test.set" + at + "\t" + d.test().map(k -> k.identifier().toString()).orElse("-") + "\t" + d.size().getX() + "," + d.size().getY() + "," + d.size().getZ() + "\t" + d.rotation().ordinal()
                    + "\t" + d.ignoreEntities() + "\t" + d.status().ordinal() + "\t" + d.errorMessage().map(Watch::text).orElse("-");
            }
            case "setRunning": return "test.note" + at + "\t1\t-";
            case "setSuccess": return "test.note" + at + "\t2\t-";
            case "setErrorMessage": return "test.note" + at + "\t2\t" + text((Component) a[0]);
            case "markError": return "test.mark" + at + "\t" + pos((BlockPos) a[0]) + "\t" + text((Component) a[1]);
            case "resetTest": return "test.reset" + at;
            case "placeStructure": return a.length == 0 ? "test.place" + at : null;
            default: {
                var test = b.test().flatMap(rig.access::get);
                return "test.wall\t" + rig.dim((ServerLevel) b.getLevel()) + "\t" + box(b.getStructureBoundingBox()) + "\t" + test.map(h -> h.value().skyAccess()).orElse(false) + "\t" + name.equals("encaseStructure");
            }
        }
    }
    /** The name of what a registry has, by the thing itself: some written out are equal to it. */
    @SuppressWarnings("unchecked") private static <T> String named(net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<T>> of, Object x) {
        for (var h : rig.access.lookupOrThrow(of).listElements().toList()) if (h.value() == x) return h.key().identifier().toString();
        return "-";
    }
    private static String roll(net.minecraft.world.level.storage.loot.LootTable t, net.minecraft.world.level.storage.loot.LootParams p) {
        var m = (net.minecraft.util.context.ContextMap) get(p.getClass(), "params", p);
        var id = rig.access.lookupOrThrow(Registries.LOOT_TABLE).getKey(t);
        java.util.function.Function<Object, String> who = e -> who((Entity) e);
        var tool = (ItemStack) m.get(LootContextParams.TOOL);
        var state = m.get(LootContextParams.BLOCK_STATE);
        return "roll\t" + (id == null ? "-" : id) + "\t" + vec(m.get(LootContextParams.ORIGIN)) + "\t" + who.apply(m.get(LootContextParams.THIS_ENTITY)) + "\t" + (tool == null ? "none" : result(tool)) + "\t"
            + (state == null ? "-" : result(state)) + "\t" + who.apply(m.get(LootContextParams.ATTACKING_ENTITY)) + "\t" + who.apply(m.get(LootContextParams.LAST_DAMAGE_PLAYER));
    }
    static Object user(StoredUserEntry<?> e) {
        try { var m = StoredUserEntry.class.getDeclaredMethod("getUser"); m.setAccessible(true); return m.invoke(e); } catch (Exception x) { throw new IllegalStateException(x); }
    }
    static String vec(Vec3 v) { return d(v.x) + "\t" + d(v.y) + "\t" + d(v.z); }
    static int relatives(Set<?> s) { int n = 0; for (Object o : s) n |= 1 << ((Relative) o).ordinal(); return n; }
    static String stack(ItemStack s) {
        return nbt(ItemStack.CODEC.encodeStart(rig.access.createSerializationContext(NbtOps.INSTANCE), s).getOrThrow());
    }
    static String bound(ChatType.Bound b) {
        return b.chatType().unwrapKey().get().identifier() + "\t" + text(b.name()) + "\t" + (b.targetName().isPresent() ? text(b.targetName().get()) : "-");
    }
    static String said(OutgoingChatMessage m) {
        return (m instanceof OutgoingChatMessage.Player p ? esc(p.message().signedContent()) : "-") + "\t" + text(m.content());
    }

    // --- State ---

    static final Map<String, String> known = new LinkedHashMap<>();

    /** Tells every piece of the world's state that is not what was last told. */
    static void changes(char sign) {
        char mark = late ? ':' : sign;
        late = false;
        int keep = depth;
        boolean was = on;
        on = false;
        rig.state((key, now) -> { if (!now.equals(known.put(key, now))) out.println(mark + key + "\t" + now); });
        on = was;
        depth = keep;
    }
}
