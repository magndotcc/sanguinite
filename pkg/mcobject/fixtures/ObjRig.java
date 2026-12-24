package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.entity.decoration.painting.Painting;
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
    /// The bolt that `struck` hits things with: some look at what hit them.
    static LightningBolt bolt;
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
        RigLevel.KIND = EndRig.class;
        level = (ObjLevel) RigLevel.create();
        Rig.level = level;
        bolt = new LightningBolt(EntityTypes.LIGHTNING_BOLT, level);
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
        if (((EndRig) level).command(line, w, out)) return;
        switch (w[0]) {
            case "rule" -> {
                switch (w[1]) {
                    case "fresh" -> level.fresh = Rig.n(w[2]) != 0;
                    case "drops" -> level.rules.set(GameRules.ENTITY_DROPS, Rig.n(w[2]) != 0, null);
                    case "tnt" -> level.rules.set(GameRules.TNT_EXPLODES, Rig.n(w[2]) != 0, null);
                    case "speed" -> level.rules.set(GameRules.MAX_MINECART_SPEED, Rig.n(w[2]), null);
                    case "grief" -> level.rules.set(GameRules.MOB_GRIEFING, Rig.n(w[2]) != 0, null);
                    case "blocks" -> level.rules.set(GameRules.BLOCK_DROPS, Rig.n(w[2]) != 0, null);
                    case "loot" -> level.rules.set(GameRules.MOB_DROPS, Rig.n(w[2]) != 0, null);
                    case "news" -> level.news = Rig.n(w[2]) != 0;
                    case "guarded" -> level.guarded = Rig.n(w[2]) != 0;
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
                CompoundTag t = o.buildResult();
                if (Rig.ent(w[1]) instanceof LivingEntity || Rig.ent(w[1]) instanceof net.minecraft.world.entity.projectile.Projectile) for (String k : List.copyOf(t.keySet())) if (!OWN.contains(k)) t.remove(k);
                out.println("N " + t);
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
            // `hang KIND X Y Z DIR`, `paintas X Y Z DIR VARIANT`, `cushion X Y Z`: makes one, and whether it could be placed there.
            // With `test` it only comes when it could.
            case "hang" -> {
                BlockPos at = new BlockPos(Rig.n(w[2]), Rig.n(w[3]), Rig.n(w[4]));
                Direction d = Direction.from3DDataValue(Rig.n(w[5]));
                BlockAttachedEntity e = w[1].equals("leash_knot") ? new LeashFenceKnotEntity(level, at) : w[1].equals("item_frame") ? new ItemFrame(level, at, d) : new GlowItemFrame(level, at, d);
                place(line, w, e, e instanceof HangingEntity h ? h.canBePlaced() : e.survives());
            }
            case "paintas" -> {
                Painting e = new Painting(level, new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3])), Direction.from3DDataValue(Rig.n(w[4])), level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getOrThrow(ResourceKey.create(Registries.PAINTING_VARIANT, Identifier.parse(w[5]))));
                place(line, w, e, e.canBePlaced());
            }
            case "cushion" -> {
                Cushion e = new Cushion(EntityTypes.CUSHION, level);
                e.setPos(Rig.num(w[1]), Rig.num(w[2]), Rig.num(w[3]));
                place(line, w, e, Cushion.canBePlacedAt(level, e.getBoundingBox()));
            }
            // `paint X Y Z DIR`: `Painting.create`, and which one came of it.
            case "paint" -> {
                var e = Painting.create(level, new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3])), Direction.from3DDataValue(Rig.n(w[4])));
                out.println(line);
                out.println("P " + e.map(q -> q.getVariant().unwrapKey().get().identifier().toString()).orElse("none"));
                Rig.made.add(e.orElse(null));
                if (e.isPresent()) level.addFreshEntity(e.get());
            }
            // `frame N KEY=VALUE...`
            case "frame" -> {
                ItemFrame e = (ItemFrame) Rig.ent(w[1]);
                level.events.setLength(0);
                for (int i = 2; i < w.length; i++) {
                    String[] kv = w[i].split("=");
                    switch (kv[0]) {
                        case "item" -> {
                            ItemStack st = Rig.item(kv[1]);
                            if (kv[1].equals("filled_map")) st.set(net.minecraft.core.component.DataComponents.MAP_ID, new net.minecraft.world.level.saveddata.maps.MapId(5));
                            e.setItem(st);
                        }
                        case "turn" -> e.setRotation(Rig.n(kv[1]));
                        case "chance" -> RigLevel.put(ItemFrame.class, "dropChance", e, (float) Rig.num(kv[1]));
                        case "fixed" -> RigLevel.put(ItemFrame.class, "fixed", e, true);
                        default -> throw new IllegalArgumentException(kv[0]);
                    }
                }
                out.println(line);
            }
            // `strike N TYPE AMOUNT [CAUSE [DIRECT]]`: `hurt`, with its answer and what it told.
            case "strike" -> {
                Entity cause = w.length > 4 ? Rig.ent(w[4]) : null, direct = w.length > 5 ? Rig.ent(w[5]) : cause;
                var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(w[2])));
                level.events.setLength(0);
                boolean did = !(Rig.ent(w[1]) instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon gone && gone.isRemoved()) && Rig.ent(w[1]).hurtServer(level, new net.minecraft.world.damagesource.DamageSource(type, direct, cause), (float) Rig.num(w[3]));
                out.println(line);
                out.println("P " + b(did));
                ((EndRig) level).tellPlaced();
                out.print(level.events);
                level.events.setLength(0);
            }
            // `zap X Y Z [visual]`: a lightning bolt; `ominous X Y Z ITEM`; `beam N`.
            case "zap" -> {
                LightningBolt e = new LightningBolt(EntityTypes.LIGHTNING_BOLT, level);
                e.setPos(Rig.num(w[1]), Rig.num(w[2]), Rig.num(w[3]));
                e.setVisualOnly(w.length > 4);
                Rig.made.add(e);
                level.addFreshEntity(e);
                out.println(line);
            }
            case "ominous" -> {
                OminousItemSpawner e = OminousItemSpawner.create(level, Rig.item(w[4]));
                e.setPos(Rig.num(w[1]), Rig.num(w[2]), Rig.num(w[3]));
                Rig.made.add(e);
                level.addFreshEntity(e);
                out.println(line);
            }
            // `shove N X Y Z`: `push`; `bolt N`: lightning.
            case "shove" -> { level.events.setLength(0); Rig.ent(w[1]).push(Rig.num(w[2]), Rig.num(w[3]), Rig.num(w[4])); out.println(line); }
            // `piston N D FAR`: a piston moves it by FAR along direction D.
            case "piston" -> {
                level.events.setLength(0);
                var move = net.minecraft.world.level.block.piston.PistonMovingBlockEntity.class.getDeclaredMethod("moveEntityByPiston", Direction.class, Entity.class, double.class, Direction.class);
                move.setAccessible(true);
                var d = Direction.from3DDataValue(Rig.n(w[2]));
                if (!Rig.ent(w[1]).isRemoved()) move.invoke(null, d, Rig.ent(w[1]), Rig.num(w[3]), d);
                out.println(line);
            }
            case "struck" -> { level.events.setLength(0); Rig.ent(w[1]).thunderHit(level, bolt); out.println(line); }
            case "adventure" -> { ((ServerPlayer) Rig.ent(w[1])).setGameMode(net.minecraft.world.level.GameType.ADVENTURE); out.println(line); }
            // `name N [NAME]`: a custom name, the empty one when none is given.
            case "name" -> { Rig.ent(w[1]).setCustomName(net.minecraft.network.chat.Component.literal(w.length > 2 ? w[2] : "")); out.println(line); }
            // `shield N T`: nothing but the void and the like harms it for T ticks.
            case "shield" -> { Rig.ent(w[1]).setInvulnerableTime(Rig.n(w[2])); out.println(line); }
            case "off" -> { Rig.ent(w[1]).stopRiding(); out.println(line); }
            case "push" -> { Rig.ent(w[1]).push(Rig.ent(w[2])); out.println(line); }
            case "tick" -> {
                out.println(line);
                for (int i = 0; i < Rig.n(w[1]); i++) { level.events.setLength(0); Rig.watch(); if (level.getDragonFight() != null) level.getDragonFight().tick(); level.tickAll(); Rig.ticks++; dump(); }
            }
            // `skip N`: ticks of which only the last is shown, with the events of all.
            case "skip" -> {
                out.println(line);
                level.events.setLength(0);
                for (int i = 0; i < Rig.n(w[1]); i++) { Rig.watch(); if (level.getDragonFight() != null) level.getDragonFight().tick(); level.tickAll(); Rig.ticks++; }
                dump();
            }
            case "show" -> { out.println(line); dump(); }
            default -> Rig.command(line);
        }
    }

    static void place(String line, String[] w, Entity e, boolean fits) {
        out.println(line);
        out.println("P " + b(fits));
        Rig.made.add(e);
        if (fits || !w[w.length - 1].equals("test")) level.addFreshEntity(e);
    }

    /** What living entities keep that is not all living entities'. */
    static final Set<String> OWN = Set.of("Invisible", "Small", "ShowArms", "DisabledSlots", "NoBasePlate", "Marker", "Pose", "profile", "hidden_layers", "main_hand", "pose", "immovable", "description", "hide_description", "DragonPhase", "DragonDeathTime", "sitting_damage_received", "Life", "LifeTime", "FireworksItem", "ShotAtAngle");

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
        ((EndRig) level).tellPlaced();
        Rig.dump();
        String fight = ((EndRig) level).fight();
        if (fight != null) out.println(fight);
        for (Entity e : level.entities) {
            StringBuilder s = new StringBuilder("O ").append(e.getId());
            if (e instanceof ItemEntity i) {
                stack(s, 0, i.getItem());
                var name = i.getItem().get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
                if (name != null) s.append(" =").append(name.getString());
            }
            else if (e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon q) EndRig.dragon(s, q);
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
            } else if (e instanceof BlockAttachedEntity h) {
                BlockPos p = h.getPos();
                s.append(' ').append(p.getX()).append(' ').append(p.getY()).append(' ').append(p.getZ()).append(' ').append(get(BlockAttachedEntity.class, "ticksSinceLastCheck", e));
                box(s, e);
                if (e instanceof HangingEntity) s.append(' ').append(e.getDirection().get3DDataValue());
                if (e instanceof ItemFrame f) {
                    s.append(' ').append(f.getRotation()).append(' ').append(f.getAnalogOutput()).append(' ').append(Rig.f((float) get(ItemFrame.class, "dropChance", e))).append(' ').append(b((boolean) get(ItemFrame.class, "fixed", e))).append(' ').append(b(e.isInvisible()));
                    stack(s, 0, f.getItem());
                }
                if (e instanceof Painting q) s.append(' ').append(q.getVariant().unwrapKey().get().identifier());
                if (e instanceof Cushion q) s.append(' ').append(q.getColor().getId());
            } else if (e instanceof LightningBolt q) {
                s.append(' ').append(get(LightningBolt.class, "life", e)).append(' ').append(get(LightningBolt.class, "flashes", e)).append(' ').append(q.getBlocksSetOnFire()).append(" |");
                ((Set<Entity>) get(LightningBolt.class, "hitEntities", e)).stream().mapToInt(Entity::getId).sorted().forEach(id -> s.append(' ').append(id));
            } else if (e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal q) {
                BlockPos p = q.getBeamTarget();
                s.append(p == null ? " none" : " " + p.getX() + "," + p.getY() + "," + p.getZ()).append(' ').append(b(q.showsBottom()));
                box(s, e);
            } else if (e instanceof Display || e instanceof Interaction || e instanceof OminousItemSpawner || e instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity) {
                Object[] items = (Object[]) get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData());
                for (int i = 8; i < items.length; i++) s.append(' ').append(shown(((net.minecraft.network.syncher.SynchedEntityData.DataItem<?>) items[i]).getValue()));
                if (e instanceof OminousItemSpawner) s.append(' ').append(get(OminousItemSpawner.class, "spawnItemAfterTicks", e));
                box(s, e);
            } else if (e instanceof ArmorStand a) {
                s.append(' ').append(a.getEntityData().get(ArmorStand.DATA_CLIENT_FLAGS)).append(' ').append(get(ArmorStand.class, "disabledSlots", e)).append(' ').append(b((boolean) get(ArmorStand.class, "invisible", e))).append(' ').append(b(a.isInvisible())).append(' ').append(a.lastHit).append(' ').append(b(a.noPhysics)).append(' ').append(Rig.f(a.getEyeHeight()));
                box(s, e);
                for (Rotations r : List.of(a.getHeadPose(), a.getBodyPose(), a.getLeftArmPose(), a.getRightArmPose(), a.getLeftLegPose(), a.getRightLegPose())) s.append(" (").append(Rig.f(r.x())).append(' ').append(Rig.f(r.y())).append(' ').append(Rig.f(r.z()));
                worn(s, a);
            } else if (e instanceof Mannequin m) {
                Object[] items = (Object[]) get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData());
                Object[] v = new Object[20];
                for (int i = 15; i < 20; i++) v[i] = ((net.minecraft.network.syncher.SynchedEntityData.DataItem<?>) items[i]).getValue();
                s.append(' ').append(m.getPose().id()).append(' ').append(m.getMainArm().ordinal()).append(' ').append(v[16]).append(' ').append(b((boolean) v[18])).append(' ').append(((Optional<?>) v[19]).isPresent() ? 1 : 0).append(' ').append(Rig.f(m.getEyeHeight()));
                box(s, e);
                worn(s, m);
            } else continue;
            out.println(s);
        }
    }

    static String shown(Object x) {
        if (x instanceof Float f) return Rig.f(f);
        if (x instanceof Boolean q) return b(q);
        if (x instanceof Number) return x.toString();
        if (x instanceof org.joml.Vector3fc v) return "(" + Rig.f(v.x()) + " " + Rig.f(v.y()) + " " + Rig.f(v.z());
        if (x instanceof org.joml.Quaternionfc v) return "(" + Rig.f(v.x()) + " " + Rig.f(v.y()) + " " + Rig.f(v.z()) + " " + Rig.f(v.w());
        if (x instanceof net.minecraft.world.level.block.state.BlockState v) return "" + net.minecraft.world.level.block.Block.getId(v);
        if (x instanceof ItemStack v) return BuiltInRegistries.ITEM.getId(v.getItem()) + "*" + v.getCount();
        return "-";
    }

    static void box(StringBuilder s, Entity e) {
        var q = e.getBoundingBox();
        for (double v : new double[] {q.minX, q.minY, q.minZ, q.maxX, q.maxY, q.maxZ}) s.append(' ').append(Rig.d(v));
    }

    static void worn(StringBuilder s, LivingEntity e) { for (EquipmentSlot q : EquipmentSlot.values()) stack(s, q.ordinal(), e.getItemBySlot(q)); }

    static void stack(StringBuilder s, int slot, ItemStack i) { if (!i.isEmpty()) s.append(" #").append(slot).append(':').append(BuiltInRegistries.ITEM.getId(i.getItem())).append('*').append(i.getCount()); }
}
