package mcentityfixtures;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Players doing things in vanilla's code: each step is written down as a command, with everything that came of it. */
public final class Play {
    static UseLevel level;
    static PrintWriter out;
    static int cases;
    static String[] cells = new String[0];

    public static class Net extends ServerGamePacketListenerImpl {
        private Net() { super(null, null, null, null); }
        @Override public void send(Packet<?> p) { UseLevel.sent(player.getId(), p); }
        @Override public void send(Packet<?> p, io.netty.channel.ChannelFutureListener l) { send(p); }
        @Override public void teleport(double x, double y, double z, float a, float b) { UseLevel.log("P " + player.getId() + " teleport"); }
        @Override public void resetPosition() {}
        @Override public boolean isAcceptingMessages() { return true; }
        @Override public boolean hasClientLoaded() { return true; }
        @Override public void disconnect(net.minecraft.network.chat.Component c) { UseLevel.log("P " + player.getId() + " kicked"); }
    }

    static void open(Path to) throws Exception {
        out = new PrintWriter(Files.newBufferedWriter(to));
        cases = 0;
    }
    static void close(String name) {
        out.println("end " + cases);
        out.close();
        Rig.TELL.println(name + ": " + cases + " cases");
    }

    /** A new, empty world with a floor of stone below y = 64 around the middle. */
    static void begin(String name, long seed) {
        cases++;
        level.clear(seed);
        level.getWorldBorder().setCenter(0.0, 0.0);
        level.getWorldBorder().setSize(net.minecraft.world.level.border.WorldBorder.MAX_SIZE);
        Clicks.deep = false;
        Things.mobs = false;
        Rig.made = new ArrayList<>();
        cells = new String[0];
        out.println("case " + name + " " + seed);
        fill(-8, 62, -8, 8, 63, 8, "minecraft:stone");
    }
    static void fill(int x0, int y0, int z0, int x1, int y1, int z1, String state) {
        try {
            var s = Rig.state(state);
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) level.put(x, y, z, s);
            out.println("fill " + x0 + " " + y0 + " " + z0 + " " + x1 + " " + y1 + " " + z1 + " " + net.minecraft.world.level.block.Block.getId(s));
        } catch (Exception e) { throw new IllegalStateException(state, e); }
    }
    static void put(int x, int y, int z, String state) { fill(x, y, z, x, y, z, state); }

    static ServerPlayer player(GameType mode, double x, double y, double z, float yaw, float pitch) {
        try {
            int n = Rig.made.size();
            ServerPlayer p = new ServerPlayer(level.getServer(), level, new GameProfile(new UUID(1, n), "p" + n), ClientInformation.createDefault());
            p.connection = (ServerGamePacketListenerImpl) FakeLevel.allocate2(Net.class);
            RigLevel.put(ServerGamePacketListenerImpl.class, "player", p.connection, p);
            RigLevel.put(net.minecraft.server.network.ServerCommonPacketListenerImpl.class, "server", p.connection, level.getServer());
            UseLevel.Raised told = (UseLevel.Raised) FakeLevel.allocate2(UseLevel.Raised.class);
            told.who = p.getId();
            for (String set : new String[] {"rootsToUpdate", "progressChanged", "visible"}) RigLevel.put(net.minecraft.server.PlayerAdvancements.class, set, told, new HashSet<>());
            RigLevel.put(net.minecraft.server.PlayerAdvancements.class, "activeTriggers", told, new IdentityHashMap<>());
            RigLevel.put(ServerPlayer.class, "advancements", p, told);
            RigLevel.put(ServerPlayer.class, "stats", p, FakeLevel.allocate2(UseLevel.Counted.class));
            RigLevel.put(ServerPlayer.class, "recipeBook", p, FakeLevel.allocate2(UseLevel.Learnt.class));
            p.setGameMode(mode);
            p.snapTo(x, y, z, yaw, pitch);
            p.yHeadRot = yaw;
            p.setOnGround(true);
            Rig.made.add(p);
            level.addFreshEntity(p);
            level.events.setLength(0);
            out.println("player " + mode.getId() + " " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + " " + Rig.f(yaw) + " " + Rig.f(pitch));
            return p;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Another entity; `how` takes the settings of mcentity's scenarios. */
    static Entity spawn(String type, double x, double y, double z, String... how) {
        try {
            Entity e = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(type)).create(level, EntitySpawnReason.NATURAL);
            e.snapTo(x, y, z, 0.0f, 0.0f);
            if (e instanceof LivingEntity l) { l.yHeadRot = 0; l.yBodyRot = 0; }
            Rig.made.add(e);
            Rig.act(e, how, 0);
            if (!level.entities.contains(e)) level.addFreshEntity(e);
            level.events.setLength(0);
            // What hangs on a block finds its own place.
            if (e instanceof net.minecraft.world.entity.decoration.BlockAttachedEntity) { x = e.getX(); y = e.getY(); z = e.getZ(); }
            out.println("spawn " + BuiltInRegistries.ENTITY_TYPE.getId(e.getType()) + " " + Rig.d(x) + " " + Rig.d(y) + " " + Rig.d(z) + (how.length == 0 ? "" : " " + String.join(" ", how)));
            return e;
        } catch (Exception e) { throw new IllegalStateException(type, e); }
    }

    /** An item written as in commands: `minecraft:bow[enchantments={power:5}]*3`. */
    static ItemStack item(String s) {
        int star = s.lastIndexOf('*');
        int n = 1;
        if (star > s.lastIndexOf(']') && star > 0) { n = Integer.parseInt(s.substring(star + 1)); s = s.substring(0, star); }
        try {
            var parser = new net.minecraft.commands.arguments.item.ItemParser(level.registryAccess());
            var reader = new com.mojang.brigadier.StringReader(s);
            return parser.parse(reader).createItemStack(n);
        } catch (Exception e) { throw new IllegalStateException(s, e); }
    }
    static String hex(ItemStack s) {
        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(b, s);
        byte[] a = new byte[b.readableBytes()];
        b.readBytes(a);
        return HexFormat.of().formatHex(a);
    }

    static int size(ServerPlayer p) { return p.getInventory().getContainerSize(); }
    static void give(ServerPlayer p, int cell, String what) {
        ItemStack s = item(what);
        p.getInventory().setItem(cell, s);
        out.println("give " + p.getId() + " " + cell + " " + hex(s));
    }
    static int cell(InteractionHand hand) { return hand == InteractionHand.MAIN_HAND ? 0 : 40; }

    /** Puts what a player wears into effect at once, as their first tick would. */
    static void settle(ServerPlayer p) {
        try {
            var m = LivingEntity.class.getDeclaredMethod("detectEquipmentUpdates");
            m.setAccessible(true);
            m.invoke(p);
            RigLevel.put(Player.class, "lastItemInMainHand", p, p.getMainHandItem().copy());
            RigLevel.put(LivingEntity.class, "attackStrengthTicker", p, 100);
            RigLevel.put(LivingEntity.class, "itemSwapTicker", p, 100);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        level.events.setLength(0);
        out.println("settle " + p.getId());
    }

    static String answer(InteractionResult r) {
        return switch (r) {
            case InteractionResult.Success s -> (s.swingSource() == InteractionResult.SwingSource.NONE ? "consume" : s.swingSource() == InteractionResult.SwingSource.PREDICTED ? "success" : "server") + (s.wasItemInteraction() ? "" : " plain");
            case InteractionResult.Fail f -> "fail";
            case InteractionResult.Pass q -> "pass";
            default -> "empty";
        };
    }

    interface Step { void run() throws Exception; }
    /** Runs one step and writes down the command, the events and what changed. */
    static void step(String command, Step s) {
        level.events.setLength(0);
        out.println("> " + command);
        try { s.run(); } catch (Exception e) { throw new IllegalStateException(command, e); }
        UseLevel.dusty();
        dump();
    }

    static void use(ServerPlayer p, InteractionHand hand) {
        step("use " + p.getId() + " " + hand.ordinal(), () -> UseLevel.log("R " + answer(p.gameMode.useItem(p, level, p.getItemInHand(hand), hand))));
    }
    static void useOn(ServerPlayer p, InteractionHand hand, int x, int y, int z, Direction face, double fx, double fy, double fz) {
        var hit = new BlockHitResult(new Vec3(x + fx, y + fy, z + fz), face, new BlockPos(x, y, z), false);
        step("useon " + p.getId() + " " + hand.ordinal() + " " + x + " " + y + " " + z + " " + face.ordinal() + " " + Rig.d(fx) + " " + Rig.d(fy) + " " + Rig.d(fz),
            () -> UseLevel.log("R " + answer(p.gameMode.useItemOn(p, level, p.getItemInHand(hand), hand, hit))));
    }
    /** A client's word about breaking a block, and what the game mode makes of it with time. */
    static void dig(ServerPlayer p, ServerboundPlayerActionPacket.Action what, int x, int y, int z, Direction face) {
        step("dig " + p.getId() + " " + what.ordinal() + " " + x + " " + y + " " + z + " " + face.ordinal(), () -> p.gameMode.handleBlockBreakAction(new BlockPos(x, y, z), what, face, 319, 0));
    }
    static void mine(ServerPlayer p, int ticks) {
        step("mine " + p.getId() + " " + ticks, () -> {
            for (int i = 0; i < ticks; i++) { level.gameTime++; p.gameMode.tick(); }
        });
    }
    /** Bobbers and rockets fly for some ticks. */
    static void fly(ServerPlayer p, int ticks) {
        step("fly " + p.getId() + " " + ticks, () -> {
            for (int i = 0; i < ticks; i++) {
                level.gameTime++;
                for (Entity e : new ArrayList<>(level.entities)) if (!e.isRemoved() && (e instanceof net.minecraft.world.entity.projectile.FishingHook || e instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity)) { e.commonTick(); e.tick(); }
            }
        });
    }
    /** What the weapon of an arrow or trident does to the block it meets. */
    static void meets(Entity e, int x, int y, int z, double hx, double hy, double hz) {
        step("meets " + e.getId() + " " + x + " " + y + " " + z + " " + Rig.d(hx) + " " + Rig.d(hy) + " " + Rig.d(hz), () -> {
            var a = (net.minecraft.world.entity.projectile.arrow.AbstractArrow) e;
            ItemStack weapon = a.getWeaponItem();
            if (weapon == null) return;
            Class<?> c = e instanceof net.minecraft.world.entity.projectile.arrow.ThrownTrident ? e.getClass() : net.minecraft.world.entity.projectile.arrow.AbstractArrow.class;
            var m = c.getDeclaredMethod("hitBlockEnchantmentEffects", net.minecraft.server.level.ServerLevel.class, BlockHitResult.class, ItemStack.class);
            m.setAccessible(true);
            m.invoke(e, level, new BlockHitResult(new Vec3(hx, hy, hz), Direction.UP, new BlockPos(x, y, z), false), weapon);
        });
    }
    static void release(ServerPlayer p) { step("release " + p.getId(), p::releaseUsingItem); }
    static void cancel(ServerPlayer p) { step("cancel " + p.getId(), p::cancelUsingItem); }
    /** Runs a player's use of an item for some ticks: what `LivingEntity.tick` and `Player.tick` do about it. */
    static void hold(ServerPlayer p, int ticks) {
        step("hold " + p.getId() + " " + ticks, () -> {
            var m = LivingEntity.class.getDeclaredMethod("updatingUsingItem");
            m.setAccessible(true);
            for (int i = 0; i < ticks; i++) {
                level.gameTime++;
                m.invoke(p);
                p.getCooldowns().tick();
            }
        });
    }
    static void interact(ServerPlayer p, Entity e, InteractionHand hand, Vec3 at) {
        step("interact " + p.getId() + " " + e.getId() + " " + hand.ordinal() + " " + Rig.d(at.x) + " " + Rig.d(at.y) + " " + Rig.d(at.z),
            () -> UseLevel.log("R " + answer(p.interactOn(e, hand, at))));
    }
    static void attack(ServerPlayer p, Entity e) { step("attack " + p.getId() + " " + e.getId(), () -> p.attack(e)); }
    static void stab(ServerPlayer p) { step("stab " + p.getId(), () -> {
        var w = p.getMainHandItem().get(net.minecraft.core.component.DataComponents.PIERCING_WEAPON);
        // What `handlePlayerAction` asks first.
        if (w != null && !p.isSpectator() && !p.cannotAttackWithItem(p.getMainHandItem(), 5)) w.attack(p, EquipmentSlot.MAINHAND);
    }); }

    /** Damage from outside: `direct` struck for `cause` (either may be missing), or it came from the place `at`. */
    static void hurt(Entity victim, String kind, float amount, Entity direct, Entity cause, Vec3 at) {
        var types = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE);
        var type = types.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE, Identifier.parse(kind)));
        var from = at == null ? new net.minecraft.world.damagesource.DamageSource(type, direct, cause) : new net.minecraft.world.damagesource.DamageSource(type, at);
        step("hurt " + victim.getId() + " " + types.getId(type.value()) + " " + Rig.f(amount) + " " + (direct == null ? 0 : direct.getId()) + " " + (cause == null ? 0 : cause.getId())
            + (at == null ? "" : " " + Rig.d(at.x) + " " + Rig.d(at.y) + " " + Rig.d(at.z)), () -> UseLevel.log("R " + victim.hurtServer(level, from, amount)));
    }
    /** A mob's use of an item for some ticks. */
    static void wield(LivingEntity e, int ticks) {
        step("wield " + e.getId() + " " + ticks, () -> {
            var m = LivingEntity.class.getDeclaredMethod("updatingUsingItem");
            m.setAccessible(true);
            for (int i = 0; i < ticks; i++) { level.gameTime++; m.invoke(e); }
        });
    }

    /** Settings of a player between steps; the same words are read by the replay. */
    static void set(ServerPlayer p, String... words) {
        for (String w : words) {
            String[] kv = w.split("=");
            String v = kv.length > 1 ? kv[1] : "";
            String[] c = v.split(",");
            switch (kv[0]) {
                case "food" -> { p.getFoodData().setFoodLevel(Integer.parseInt(c[0])); p.getFoodData().setSaturation(Float.parseFloat(c[1])); }
                case "health" -> p.setHealth(Float.parseFloat(v));
                case "effect" -> p.addEffect(new MobEffectInstance(BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(c[0])).get(), Integer.parseInt(c[1]), Integer.parseInt(c[2])));
                case "fall" -> p.fallDistance = Double.parseDouble(v);
                case "reach" -> p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(Double.parseDouble(v));
                case "ground" -> p.setOnGround(v.equals("1"));
                case "sprint" -> p.setSprinting(v.equals("1"));
                case "wet" -> ((net.minecraft.world.entity.EntityFluidInteraction) RigLevel.get(Entity.class, "fluidInteraction", p)).update(p, true);
                case "sneak" -> p.setShiftKeyDown(v.equals("1"));
                case "v" -> p.setDeltaMovement(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2]));
                case "glide" -> { try { var m = Entity.class.getDeclaredMethod("setSharedFlag", int.class, boolean.class); m.setAccessible(true); m.invoke(p, 7, v.equals("1")); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }
                case "known" -> { try { RigLevel.put(ServerPlayer.class, "lastKnownClientMovement", p, new Vec3(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2]))); } catch (Exception e) { throw new IllegalStateException(e); } }
                case "rest" -> RigLevel.put(LivingEntity.class, "damageCooldownTime", p, 0);
                case "looked" -> { p.yHeadRotO = Float.parseFloat(c[0]); p.xRotO = Float.parseFloat(c[1]); }
                case "strength" -> { RigLevel.put(LivingEntity.class, "attackStrengthTicker", p, Integer.parseInt(v)); }
                case "water" -> { try { var m = Entity.class.getDeclaredMethod("updateFluidInteraction"); m.setAccessible(true); m.invoke(p); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }
                case "rot" -> { p.setYRot(Float.parseFloat(c[0])); p.yHeadRot = p.getYRot(); p.setXRot(Float.parseFloat(c[1])); }
                case "ride" -> p.startRiding(Rig.made.get(Integer.parseInt(v) - 1), true, false);
                default -> throw new IllegalArgumentException(w);
            }
        }
        level.events.setLength(0);
        out.println("set " + p.getId() + " " + String.join(" ", words));
    }
    /** Settings of any entity: v, ground, health, effect, and `wear=SLOT:ITEM` with mcentity's slot numbers. */
    static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.BODY, EquipmentSlot.SADDLE};
    static void tune(Entity e, String... words) {
        LivingEntity l = e instanceof LivingEntity x ? x : null;
        StringBuilder s = new StringBuilder("tune " + e.getId());
        for (String w : words) {
            String[] kv = w.split("=", 2);
            String[] c = kv[1].split(",");
            switch (kv[0]) {
                case "v" -> e.setDeltaMovement(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2]));
                case "ground" -> e.setOnGround(kv[1].equals("1"));
                case "fall" -> e.fallDistance = Double.parseDouble(kv[1]);
                case "health" -> l.setHealth(Float.parseFloat(kv[1]));
                case "effect" -> l.addEffect(new MobEffectInstance(BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(c[0])).get(), Integer.parseInt(c[1]), Integer.parseInt(c[2])));
                case "rest" -> RigLevel.put(LivingEntity.class, "damageCooldownTime", e, 0);
                case "head" -> l.yHeadRot = Float.parseFloat(kv[1]);
                case "rot" -> { e.setYRot(Float.parseFloat(c[0])); if (l != null) l.yHeadRot = e.getYRot(); e.setXRot(Float.parseFloat(c[1])); }
                case "speed" -> RigLevel.put(Entity.class, "lastKnownSpeed", e, new Vec3(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2])));
                case "pierce" -> { try { var m = net.minecraft.world.entity.projectile.arrow.AbstractArrow.class.getDeclaredMethod("setPierceLevel", byte.class); m.setAccessible(true); m.invoke(e, Byte.parseByte(kv[1])); } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); } }
                case "on" -> e.startRiding(Rig.made.get(Integer.parseInt(kv[1]) - 1), true, false);
                case "using" -> { l.startUsingItem(InteractionHand.values()[Integer.parseInt(c[0])]); RigLevel.put(LivingEntity.class, "useItemRemaining", l, l.getUseItemRemainingTicks() - Integer.parseInt(c[1])); }
                case "wear" -> {
                    int at = kv[1].indexOf(':');
                    int slot = Integer.parseInt(kv[1].substring(0, at));
                    ItemStack i = item(kv[1].substring(at + 1));
                    l.setItemSlot(SLOTS[slot], i);
                    detect(l);
                    w = "wear=" + slot + "," + hex(i);
                }
                default -> { if (!Clicks.tune(e, kv[0], kv[1])) throw new IllegalArgumentException(w); }
            }
            s.append(' ').append(w);
        }
        level.events.setLength(0);
        out.println(s);
    }
    static void detect(LivingEntity e) {
        try {
            var m = LivingEntity.class.getDeclaredMethod("detectEquipmentUpdates");
            m.setAccessible(true);
            m.invoke(e);
        } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
    }
    static void world(String... words) {
        for (String w : words) {
            String[] kv = w.split("=");
            switch (kv[0]) {
                case "op" -> UseLevel.op(kv[1].equals("1"));
                case "mobs" -> Things.mobs = true;
                case "deep" -> Clicks.deep = true;
                case "rain" -> level.raining = kv[1].equals("1");
                case "thunder" -> level.thunder = kv[1].equals("1");
                case "border" -> {
                    String[] c = kv[1].split(",");
                    level.getWorldBorder().setCenter(Double.parseDouble(c[0]), Double.parseDouble(c[1]));
                    level.getWorldBorder().setSize(Double.parseDouble(c[2]));
                }
                case "time" -> level.gameTime = Long.parseLong(kv[1]);
                case "stronghold" -> { String[] c = kv[1].split(","); level.stronghold = new BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])); }
                case "shielded" -> { String[] c = kv[1].split(","); level.shielded = new BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])); }
                default -> throw new IllegalArgumentException(w);
            }
        }
        out.println("world " + String.join(" ", words));
    }

    private static byte loyalty(net.minecraft.world.entity.projectile.arrow.ThrownTrident t) {
        @SuppressWarnings("unchecked") var id = (net.minecraft.network.syncher.EntityDataAccessor<Byte>) RigLevel.get(t.getClass(), "ID_LOYALTY", null);
        return t.getEntityData().get(id);
    }

    /** What only some entities have: arrows, tridents, rockets and what is thrown. */
    static void more(Entity e) {
        var at = net.minecraft.world.entity.projectile.arrow.AbstractArrow.class;
        if (e instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow a) {
            ItemStack w = (ItemStack) RigLevel.get(at, "firedFromWeapon", a);
            String last = "-";
            if (a instanceof net.minecraft.world.entity.projectile.arrow.Arrow x) last = "" + x.getColor();
            if (a instanceof net.minecraft.world.entity.projectile.arrow.ThrownTrident x) last = "" + loyalty(x) + (x.isFoil() ? "f" : "");
            out.println("A " + e.getId() + " " + a.pickup.ordinal() + " " + (a.isCritArrow() ? 1 : 0) + " " + a.getPierceLevel() + " " + hex(a.getPickupItemStackOrigin()) + " " + (w == null ? "00" : hex(w)) + " " + last);
        }
        if (Things.mobs && e instanceof net.minecraft.world.entity.animal.axolotl.Axolotl a) {
            var wait = net.minecraft.world.entity.ai.memory.MemoryModuleType.HAS_HUNTING_COOLDOWN;
            out.println("Y " + e.getId() + " waits " + (a.getBrain().hasMemoryValue(wait) ? a.getBrain().getTimeUntilExpiry(wait) : -1));
        }
        if (Things.mobs && e instanceof net.minecraft.world.entity.animal.frog.Tadpole) out.println("Y " + e.getId() + " old " + RigLevel.get(net.minecraft.world.entity.animal.frog.Tadpole.class, "age", e));
        if (e instanceof net.minecraft.world.entity.projectile.FishingHook h) {
            var c = net.minecraft.world.entity.projectile.FishingHook.class;
            @SuppressWarnings("unchecked") var holds = (net.minecraft.network.syncher.EntityDataAccessor<Integer>) RigLevel.get(c, "DATA_HOOKED_ENTITY", null);
            StringBuilder s = new StringBuilder("B " + e.getId());
            for (String f : new String[] {"life", "nibble", "timeUntilLured", "timeUntilHooked"}) s.append(' ').append(RigLevel.get(c, f, h));
            s.append(' ').append(Rig.f((float) RigLevel.get(c, "fishAngle", h))).append(' ').append(((Enum<?>) RigLevel.get(c, "currentState", h)).ordinal()).append(' ').append(h.getEntityData().get(holds));
            for (String f : new String[] {"openWater", "outOfWaterTime", "biting", "luck", "lureSpeed"}) s.append(' ').append(RigLevel.get(c, f, h));
            out.println(s);
        }
        if (e instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity r) {
            var c = net.minecraft.world.entity.projectile.FireworkRocketEntity.class;
            LivingEntity on = (LivingEntity) RigLevel.get(c, "attachedToEntity", r);
            out.println("F " + e.getId() + " " + RigLevel.get(c, "life", r) + " " + RigLevel.get(c, "lifetime", r) + " " + (r.isShotAtAngle() ? 1 : 0) + " " + (on == null ? 0 : on.getId()) + " " + hex(r.getItem()));
        }
    }

    /** Everything after a step: events, the level's random source, players, changed cells and entities. */
    static void dump() {
        for (var b : UseLevel.bolts) UseLevel.log("V " + Rig.d(b.getX()) + " " + Rig.d(b.getY()) + " " + Rig.d(b.getZ()) + " " + UseLevel.id(b.getCause()));
        UseLevel.bolts.clear();
        out.print(level.events);
        out.println("T " + Long.toHexString(Rig.seed(level.getRandom())));
        for (Entity e : level.entities) {
            Vec3 v = e.getDeltaMovement();
            LivingEntity l = e instanceof LivingEntity x ? x : null;
            StringBuilder s = new StringBuilder("E ");
            s.append(e.getId()).append(' ').append(BuiltInRegistries.ENTITY_TYPE.getId(e.getType()));
            for (double d : new double[] {e.getX(), e.getY(), e.getZ(), v.x, v.y, v.z}) s.append(' ').append(Rig.d(d));
            s.append(' ').append(Rig.f(e.getYRot())).append(' ').append(Rig.f(e.getXRot()));
            s.append(' ').append(Rig.f(l == null ? 0 : l.getHealth())).append(' ').append(Rig.d(e.fallDistance)).append(' ').append(e.getRemainingFireTicks());
            s.append(' ').append(Long.toHexString(Rig.seed(RigLevel.get(Entity.class, "random", e))));
            if (e instanceof net.minecraft.world.entity.item.ItemEntity i) s.append(' ').append(hex(i.getItem()));
            out.println(s);
            more(e);
            if (Clicks.deep) Clicks.inside(e);
        }
        for (Entity e : level.entities) if (e instanceof ServerPlayer p) {
            var food = p.getFoodData();
            StringBuilder s = new StringBuilder("U ").append(p.getId());
            s.append(' ').append(p.isUsingItem() ? 1 + p.getUsedItemHand().ordinal() : 0).append(' ').append(p.getUseItemRemainingTicks());
            s.append(' ').append(food.getFoodLevel()).append(' ').append(Rig.f(food.getSaturationLevel())).append(' ').append(Rig.f((float) RigLevel.get(food.getClass(), "exhaustionLevel", food)));
            s.append(' ').append(RigLevel.get(LivingEntity.class, "attackStrengthTicker", p)).append(' ').append(Rig.f(p.getAbsorptionAmount()));
            var active = new TreeMap<String, String>();
            for (MobEffectInstance m : p.getActiveEffects()) active.put(m.getEffect().unwrapKey().get().identifier().getPath(), m.getDuration() + ":" + m.getAmplifier());
            s.append(' ').append(active.toString().replace(" ", ""));
            out.println(s);
            String[] now = new String[size(p)];
            boolean known = cells.length == now.length;
            for (int c = 0; c < now.length; c++) {
                now[c] = hex(p.getInventory().getItem(c));
                if (Rig.made.get(0) == p ? !known || !now[c].equals(cells[c]) : false) { if (known || !now[c].equals("00")) out.println("I " + p.getId() + " " + c + " " + now[c]); }
            }
            if (Rig.made.get(0) == p) cells = now;
        }
        out.println(".");
    }
}
