package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.vehicle.*;
import net.minecraft.world.entity.vehicle.boat.*;
import net.minecraft.world.entity.vehicle.minecart.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.Vec3;

/** Runs scenario files against vanilla's vehicles and decorations: mcentity's `Rig`, and what those keep to themselves. */
public final class ObjRig {
    static ObjLevel level;
    static PrintWriter out;

    public static void main(String[] a) throws Exception {
        try { run(a); } catch (Throwable t) {
            StringBuilder s = new StringBuilder();
            for (Throwable c = t; c != null; c = c.getCause()) { s.append("\nCaused ").append(c); for (int i = 0; i < Math.min(14, c.getStackTrace().length); i++) s.append("\n  at ").append(c.getStackTrace()[i]); }
            System.err.println("FAILED " + s);
            System.exit(1);
        }
        System.exit(0);
    }

    static void run(String[] a) throws Exception {
        Support.start();
        RigLevel.KIND = ObjLevel.class;
        level = (ObjLevel) RigLevel.create();
        Rig.level = level;
        for (var fluid : BuiltInRegistries.FLUID) for (var st : fluid.getStateDefinition().getPossibleStates()) st.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        for (int i = 1; i < a.length; i++) {
            Path in = Path.of(a[i]);
            Path to = Path.of(a[0], in.getFileName().toString().replace(".txt", ".trace"));
            int cases = 0;
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(to))) {
                out = w;
                Rig.out = w;
                for (String line : Files.readAllLines(in)) {
                    line = line.strip();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    if (line.startsWith("case ")) cases++;
                    try { command(line); } catch (Throwable e) { throw new IllegalStateException(in.getFileName() + ": " + Rig.now + ": " + line, e); }
                }
            }
            System.err.println(cases + " cases -> " + to);
        }
    }

    static Object get(Class<?> c, String name, Object on) { return RigLevel.get(c, name, on); }

    static void command(String line) throws Exception {
        String[] w = line.split(" +");
        switch (w[0]) {
            case "rule" -> {
                switch (w[1]) {
                    case "fresh" -> level.fresh = Rig.n(w[2]) != 0;
                    case "drops" -> level.rules.set(GameRules.ENTITY_DROPS, Rig.n(w[2]) != 0, null);
                    case "tnt" -> level.rules.set(GameRules.TNT_EXPLODES, Rig.n(w[2]) != 0, null);
                    case "speed" -> level.rules.set(GameRules.MAX_MINECART_SPEED, Rig.n(w[2]), null);
                    default -> throw new IllegalArgumentException(w[1]);
                }
                out.println(line);
            }
            // `keys PLAYER fblr`: what a player presses.
            case "keys" -> {
                String k = w.length > 2 ? w[2] : "";
                ((ServerPlayer) Rig.ent(w[1])).setLastClientInput(new Input(k.contains("f"), k.contains("b"), k.contains("l"), k.contains("r"), false, false, false));
                out.println(line);
            }
            // `paddle BOAT LEFT RIGHT`, as the driver's packet says.
            case "paddle" -> { ((AbstractBoat) Rig.ent(w[1])).setPaddleState(w[2].equals("1"), w[3].equals("1")); out.println(line); }
            // `load N SNBT`: its own fields from NBT; `save N` writes them.
            case "load" -> {
                CompoundTag t = TagParser.parseCompoundFully(line.substring(line.indexOf(w[1], 5) + w[1].length() + 1));
                call(Rig.ent(w[1]), "readAdditionalSaveData", ValueInput.class, TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), t));
                out.println(line);
            }
            case "save" -> {
                TagValueOutput o = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                call(Rig.ent(w[1]), "addAdditionalSaveData", ValueOutput.class, o);
                out.println(line);
                out.println("N " + o.buildResult());
            }
            // `put N SLOT ITEM*COUNT`
            case "put" -> { ((ContainerEntity) Rig.ent(w[1])).setItem(Rig.n(w[2]), Rig.item(w[3])); out.println(line); }
            // `use PLAYER N`: an empty hand on it, or what `hold` put there.
            case "use" -> {
                ServerPlayer p = (ServerPlayer) Rig.ent(w[1]);
                Entity e = Rig.ent(w[2]);
                String r = e.interact(p, InteractionHand.MAIN_HAND, e.position()).toString();
                out.println(line);
                out.println("I " + (r.startsWith("Success") ? "success" : r.startsWith("Fail") ? "fail" : r.startsWith("Pass") ? "pass" : r));
            }
            case "off" -> { Rig.ent(w[1]).stopRiding(); out.println(line); }
            case "push" -> { Rig.ent(w[1]).push(Rig.ent(w[2])); out.println(line); }
            case "tick" -> {
                out.println(line);
                for (int i = 0; i < Rig.n(w[1]); i++) { level.events.setLength(0); Rig.watch(); level.tickAll(); Rig.ticks++; dump(); }
            }
            case "show" -> { out.println(line); dump(); }
            default -> Rig.command(line);
        }
    }

    static void call(Entity e, String name, Class<?> type, Object arg) throws Exception {
        for (Class<?> c = e.getClass(); c != null; c = c.getSuperclass()) {
            try {
                var m = c.getDeclaredMethod(name, type);
                m.setAccessible(true);
                m.invoke(e, arg);
                return;
            } catch (NoSuchMethodException x) { }
        }
        throw new NoSuchMethodException(name);
    }

    static String b(boolean v) { return v ? "1" : "0"; }

    /** The entities as mcentity's rig writes them, then a line `O` for what each vehicle and item adds. */
    static void dump() {
        level.data = false;
        Rig.dump();
        for (Entity e : level.entities) {
            StringBuilder s = new StringBuilder("O ").append(e.getId());
            if (e instanceof ItemEntity i) stack(s, 0, i.getItem());
            else if (e instanceof VehicleEntity) {
                Object[] items = (Object[]) get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData());
                for (int i = 8; i < items.length; i++) {
                    Object x = ((net.minecraft.network.syncher.SynchedEntityData.DataItem<?>) items[i]).getValue();
                    s.append(' ').append(x instanceof Float f ? Rig.f(f) : x instanceof Boolean q ? b(q) : x instanceof Optional<?> q ? "" + q.map(v -> net.minecraft.world.level.block.Block.getId((net.minecraft.world.level.block.state.BlockState) v)).orElse(0) : x instanceof Integer ? x.toString() : "-");
                }
                s.append(" |");
                if (e instanceof AbstractBoat) {
                    Class<?> c = AbstractBoat.class;
                    Object st = get(c, "status", e);
                    float[] p = (float[]) get(c, "paddlePositions", e);
                    s.append(' ').append(st == null ? 0 : ((Enum<?>) st).ordinal() + 1).append(' ').append(Rig.f((float) get(c, "outOfControlTicks", e))).append(' ').append(Rig.f((float) get(c, "deltaRotation", e)))
                        .append(' ').append(Rig.d((double) get(c, "waterLevel", e))).append(' ').append(Rig.f((float) get(c, "landFriction", e))).append(' ').append(Rig.d((double) get(c, "lastYd", e)))
                        .append(' ').append(Rig.f(p[0])).append(' ').append(Rig.f(p[1]));
                } else {
                    Class<?> c = AbstractMinecart.class;
                    s.append(' ').append(b((boolean) get(c, "flipped", e))).append(' ').append(b((boolean) get(c, "onRails", e)));
                    if (e instanceof MinecartFurnace f) s.append(' ').append(get(MinecartFurnace.class, "fuel", e)).append(' ').append(Rig.d(f.push.x)).append(' ').append(Rig.d(f.push.z));
                    if (e instanceof MinecartTNT t) s.append(' ').append(t.getFuse());
                    if (e instanceof MinecartHopper h) s.append(' ').append(b(h.isEnabled()));
                    if (((AbstractMinecart) e).getBehavior() instanceof NewMinecartBehavior n) {
                        for (var q : n.lerpSteps) {
                            Vec3 p = q.position(), v = q.movement();
                            s.append(" (").append(Rig.d(p.x)).append(' ').append(Rig.d(p.y)).append(' ').append(Rig.d(p.z)).append(' ').append(Rig.d(v.x)).append(' ').append(Rig.d(v.y)).append(' ').append(Rig.d(v.z)).append(' ').append(Rig.f(q.yRot())).append(' ').append(Rig.f(q.xRot())).append(' ').append(Rig.f(q.weight()));
                        }
                        n.lerpSteps.clear();
                    }
                }
                if (e instanceof ContainerEntity q) for (int i = 0; i < q.getItemStacks().size(); i++) stack(s, i, q.getItemStacks().get(i));
            } else continue;
            out.println(s);
        }
    }

    static void stack(StringBuilder s, int slot, ItemStack i) { if (!i.isEmpty()) s.append(" #").append(slot).append(':').append(BuiltInRegistries.ITEM.getId(i.getItem())).append('*').append(i.getCount()); }
}
