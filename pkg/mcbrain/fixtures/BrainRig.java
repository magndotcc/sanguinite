package mcentityfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.util.Unit;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.*;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.*;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.BlockState;

/** mcentity's `Rig` for mobs with brains: also writes what each one remembers and does after every tick. */
public final class BrainRig {
    static BrainLevel level;
    /** Vanilla's start-up sends `System.err` to its log. */
    static final java.io.PrintStream SAY = System.err;

    public static void main(String[] a) throws Exception {
        try { run(a); } catch (Throwable t) {
            for (Throwable c = t; c != null; c = c.getCause()) { SAY.println("Caused " + c); for (int i = 0; i < Math.min(12, c.getStackTrace().length); i++) SAY.println("  at " + c.getStackTrace()[i]); }
            SAY.flush();
            Runtime.getRuntime().halt(1);
        }
        SAY.flush();
        Runtime.getRuntime().halt(0);
    }

    static void run(String[] a) throws Exception {
        Support.start();
        loot();
        level = BrainLevel.make();
        Rig.level = level;
        for (int i = 1; i < a.length; i++) {
            Path in = Path.of(a[i]), to = Path.of(a[0], in.getFileName().toString().replace(".txt", ".trace")), part = Path.of(to + ".part");
            int cases = 0;
            long start = System.nanoTime();
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(part))) {
                Rig.out = w;
                for (String line : Files.readAllLines(in)) {
                    line = line.strip();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    if (line.startsWith("case ")) cases++;
                    try { command(line); } catch (Throwable e) { throw new IllegalStateException(in.getFileName() + ": " + line + " at tick " + level.gameTime, e); }
                }
            }
            Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
            SAY.println(cases + " cases -> " + to + " in " + (System.nanoTime() - start) / 1000000 + " ms");
        }
    }

    /** Adds loot tables and number providers to the registries the rig level gets. */
    static void loot() throws Exception {
        RegistryAccess world = Support.worldAccess();
        var packs = new net.minecraft.server.WorldLoader.PackConfig(net.minecraft.server.packs.repository.ServerPacksSource.createVanillaTrustedRepository(), net.minecraft.world.level.WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
        List<HolderLookup.RegistryLookup<?>> known = new ArrayList<>();
        List<Registry<?>> all = new ArrayList<>();
        world.registries().forEach(e -> { known.add(e.value()); all.add(e.value()); });
        RegistryDataLoader.load(packs.getSecond(), known, RegistryDataLoader.RELOADABLE_REGISTRIES, Runnable::run).join().registries().forEach(e -> all.add(e.value()));
        RigLevel.put(Support.class, "worldAccess", null, new RegistryAccess.ImmutableRegistryAccess(all));
    }

    static final Set<String> OWN = Set.of("loot", "multishot", "blocked", "job", "kind", "food", "give", "gossip", "trader", "xp", "settle", "day", "calm", "nohunt", "immune", "hunted", "home", "mem", "scute", "data", "sprint", "like", "hear", "dance", "heart", "weather", "flag", "jump", "off", "midair");

    static void command(String line) throws Exception {
        String[] w = line.split(" +");
        switch (w[0]) {
            case "spawn", "player", "do" -> {
                List<String> rest = new ArrayList<>(), own = new ArrayList<>();
                for (String s : w) if (OWN.contains(s.split("=")[0]) && s.contains("=")) own.add(s); else rest.add(s);
                String[] r = rest.toArray(new String[0]);
                Entity e;
                if (w[0].equals("do")) { e = Rig.ent(w[1]); Rig.act(e, r, 2); }
                else { if (w[0].equals("spawn")) Rig.spawn(r); else Rig.player(r); e = Rig.made.get(Rig.made.size() - 1); }
                for (String s : own) act(e, s.split("=", 2)[0], s.split("=", 2)[1]);
                Rig.out.println(line.replace("minecraft:", ""));
            }
            case "fill" -> { Rig.command(line); level.sweep(); }
            // `chest X Y Z ITEM*N ...`: a chest that stands there gets a block entity with this in it, `-` for an empty place.
            case "chest" -> {
                BlockPos at = new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3]));
                var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(at);
                level.keep(chest);
                for (int k = 4; k < w.length; k++) if (!w[k].equals("-")) chest.setItem(k - 4, Rig.item(w[k]));
                Rig.out.println(line);
            }
            // `bolt WHO NAME`: lightning strikes; the same name is the same bolt.
            case "bolt" -> { Rig.ent(w[1]).thunderHit(level, bolts.computeIfAbsent(w[2], k -> new LightningBolt(EntityTypes.LIGHTNING_BOLT, level))); Rig.out.println(line); }
            // `event NAME X Y Z [WHO]`: a game event, told to whoever has ears here. Those of the mobs themselves are told to nobody.
            case "event" -> {
                Vec3 at = new Vec3(Rig.num(w[2]), Rig.num(w[3]), Rig.num(w[4]));
                var what = BuiltInRegistries.GAME_EVENT.get(Identifier.parse(w[1])).get();
                var context = net.minecraft.world.level.gameevent.GameEvent.Context.of(w.length > 5 ? Rig.ent(w[5]) : null);
                for (Entity e : new ArrayList<>(level.entities)) e.updateDynamicGameEventListener((l, on) -> {
                    var ear = l.getListener().getListenerSource().getPosition(on);
                    if (ear.isPresent() && BlockPos.containing(ear.get()).distSqr(BlockPos.containing(at)) <= l.getListener().getListenerRadius() * l.getListener().getListenerRadius()) l.getListener().handleGameEvent(on, what, context, at);
                });
                Rig.out.println(line);
            }
            case "zombify" -> { level.zombify = Rig.n(w[1]) != 0; level.env = null; Rig.out.println(line); }
            case "case" -> { BrainLevel.noises.setLength(0); SHOWN.clear(); bolts.clear(); level.zombify = false; level.env = null; Rig.command(line); level.sweep(); }
            case "trade" -> { Villager v = (Villager) Rig.ent(w[1]); if (level.entities.contains(v) && Rig.n(w[2]) < v.getOffers().size()) v.notifyTrade(v.getOffers().get(Rig.n(w[2]))); Rig.out.println(line); }
            // `serve WHO PLAYER`: a player clicks on a villager; everything of `mobInteract` but the screen.
            case "serve" -> {
                Villager v = (Villager) Rig.ent(w[1]);
                var p = (net.minecraft.world.entity.player.Player) Rig.ent(w[2]);
                if (level.entities.contains(v) && v.isAlive() && !v.isTrading() && !v.isSleeping()) {
                    if (v.isBaby() || v.getOffers().isEmpty()) privately(Villager.class, "setUnhappy", v);
                    else { privately(Villager.class, "updateSpecialPrices", v, p); v.setTradingPlayer(p); }
                }
                Rig.out.println(line);
            }
            // `save WHO ...`: each is written to NBT, taken out of the world and read back, as when its chunk goes and comes.
            case "save" -> {
                Rig.out.println(line);
                for (int k = 1; k < w.length; k++) {
                    Entity old = Rig.ent(w[k]);
                    if (!level.entities.contains(old)) continue;
                    var tag = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
                    old.saveWithoutId(tag);
                    old.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    Entity e = old.getType().create(level, EntitySpawnReason.LOAD);
                    e.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), tag.buildResult()));
                    // When a warden looks for those it hates is drawn from a source of the thread, another in every run: here from its own as it is now.
                    if (e instanceof net.minecraft.world.entity.monster.warden.Warden) {
                        long seed = Rig.seed(RigLevel.get(Entity.class, "random", e));
                        RigLevel.put(net.minecraft.world.entity.monster.warden.AngerManagement.class, "conversionDelay", RigLevel.get(net.minecraft.world.entity.monster.warden.Warden.class, "angerManagement", e), new net.minecraft.world.level.levelgen.LegacyRandomSource(seed ^ 0x5DEECE66DL).nextInt(3));
                    }
                    Rig.made.set(Rig.n(w[k]) - 1, e);
                    level.addFreshEntity(e);
                }
            }
            // `pay WHO PLAYER`: the player clicks on a piglin with what they hold.
            case "pay" -> { Rig.ent(w[1]).interact((net.minecraft.world.entity.player.Player) Rig.ent(w[2]), net.minecraft.world.InteractionHand.MAIN_HAND, Vec3.ZERO); Rig.out.println(line); }
            // `theft PLAYER 0|1`: a player opens a chest, or breaks gold where piglins see it.
            case "theft" -> { net.minecraft.world.entity.monster.piglin.PiglinAi.angerNearbyPiglins(level, (net.minecraft.world.entity.player.Player) Rig.ent(w[1]), !w[2].equals("0")); Rig.out.println(line); }
            // `summon X Y Z`: what a shrieker there does at its fourth warning.
            case "summon" -> {
                var came = net.minecraft.util.SpawnUtil.trySpawnMob(EntityTypes.WARDEN, EntitySpawnReason.TRIGGERED, level, new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3])), 20, 5, 6, net.minecraft.util.SpawnUtil.Strategy.ON_TOP_OF_COLLIDER, false);
                Rig.out.println(line + " = " + (came.isPresent() ? cell(came.get().blockPosition()) : "-"));
            }
            // `broken X Y Z`: a blow breaks the heart there.
            case "broken" -> { ((net.minecraft.world.level.block.entity.CreakingHeartBlockEntity) level.getBlockEntity(new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3])))).removeProtector(level.damageSources().generic()); Rig.out.println(line); }
            // `creaking X Y Z`: what a heart there does when somebody is near at night.
            case "creaking" -> {
                net.minecraft.world.entity.monster.creaking.Creaking came = null;
                try {
                    var m = net.minecraft.world.level.block.entity.CreakingHeartBlockEntity.class.getDeclaredMethod("spawnProtector", net.minecraft.server.level.ServerLevel.class, net.minecraft.world.level.block.entity.CreakingHeartBlockEntity.class);
                    m.setAccessible(true);
                    var heart = (net.minecraft.world.level.block.entity.CreakingHeartBlockEntity) level.getBlockEntity(new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3])));
                    came = (net.minecraft.world.entity.monster.creaking.Creaking) m.invoke(null, level, heart);
                    if (came != null) heart.setCreakingInfo(came);
                } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
                if (came != null) { came.makeSound(net.minecraft.sounds.SoundEvents.CREAKING_SPAWN); }
                Rig.out.println(line + " = " + (came != null ? cell(came.blockPosition()) : "-"));
            }
            case "points" -> Lookups.points(level.points, Rig.n(w[1]), Rig.n(w[2]));
            case "converts" -> Lookups.converts(Rig.n(w[1]), Rig.n(w[2]));
            case "gossips" -> Lookups.gossips(Rig.n(w[1]), Rig.n(w[2]));
            case "children" -> Clicks.children(level, Rig.n(w[1]), Rig.n(w[2]));
            case "tadpoles" -> Clicks.tadpoles(level, Rig.n(w[1]), Rig.n(w[2]));
            case "clock" -> { level.clock = Rig.n(w[1]) != 0; Rig.out.println(line); }
            case "ring" -> { new BlockPos(0, 0, 0); ((net.minecraft.world.level.block.entity.BellBlockEntity) level.getBlockEntity(new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3])))).onHit(Direction.NORTH); Rig.out.println(line); }
            case "raid" -> { raid(w); Rig.out.println(line); }
            case "tick" -> {
                Rig.out.println(line);
                for (int i = 0; i < Rig.n(w[1]); i++) { level.events.setLength(0); level.tickAll(); Rig.dump(); for (Entity e : level.entities) dump(e); Rig.out.print(BrainLevel.noises); BrainLevel.noises.setLength(0); }
            }
            // `run N K`: N ticks, of which every Kth and the last are written whole. Of the others only `t`, the level's
            // random source, with what happened, what was offered and what items came to lie there.
            case "run" -> {
                Rig.out.println(line);
                int n = Rig.n(w[1]), each = Rig.n(w[2]);
                for (int i = 1; i <= n; i++) {
                    level.events.setLength(0);
                    level.tickAll();
                    if (i % each == 0 || i == n) { Rig.dump(); for (Entity e : level.entities) dump(e); Rig.out.print(BrainLevel.noises); BrainLevel.noises.setLength(0); continue; }
                    Rig.out.println("t " + Long.toHexString(Rig.seed(level.getRandom())));
                    Rig.out.print(level.events);
                    for (Entity e : level.entities) {
                        if (e instanceof net.minecraft.world.entity.item.ItemEntity t && t.tickCount <= 1) Rig.out.println("S " + e.getId() + " " + stack(t.getItem()));
                        if (e instanceof Villager v) offers(v);
                    }
                    BrainLevel.noises.setLength(0);
                }
            }
            case "look" -> { Rig.out.println(line); level.tiles.values().stream().filter(t -> t instanceof net.minecraft.world.level.block.entity.ChestBlockEntity).sorted(Comparator.comparing(BlockEntity::getBlockPos)).forEach(BrainRig::contents); }
            case "show" -> { Rig.command(line); for (Entity e : level.entities) dump(e); }
            default -> Rig.command(line);
        }
    }

    /** Calls a method of its own, found by name. */
    static void privately(Class<?> c, String name, Object on, Object... with) {
        try { for (var m : c.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == with.length) { m.setAccessible(true); m.invoke(on, with); return; } }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
        throw new IllegalStateException(name);
    }

    static final Map<String, LightningBolt> bolts = new HashMap<>();

    /** `C X Y Z` and the 27 places of a chest. */
    static void contents(BlockEntity t) {
        BlockPos p = t.getBlockPos();
        StringBuilder s = new StringBuilder("C " + p.getX() + " " + p.getY() + " " + p.getZ());
        for (ItemStack x : (net.minecraft.world.level.block.entity.ChestBlockEntity) t) s.append(' ').append(x.isEmpty() ? "-" : BuiltInRegistries.ITEM.getId(x.getItem()) + "*" + x.getCount());
        Rig.out.println(s);
    }

    /** `raid off` or `raid X Y Z before|wave|between|won|lost` */
    static void raid(String[] w) {
        if (w[1].equals("off")) { level.allRaids.now = null; return; }
        Raid r = new Raid(new BlockPos(Rig.n(w[1]), Rig.n(w[2]), Rig.n(w[3])), level.difficulty);
        RigLevel.put(Raid.class, "groupsSpawned", r, w[4].equals("before") ? 0 : 1);
        RigLevel.put(Raid.class, "raidCooldownTicks", r, w[4].equals("between") || w[4].equals("before") ? 300 : 0);
        if (w[4].equals("won") || w[4].equals("lost")) for (Object s : ((Object) RigLevel.get(Raid.class, "status", r)).getClass().getEnumConstants()) if (s.toString().equals(w[4].equals("won") ? "VICTORY" : "LOSS")) RigLevel.put(Raid.class, "status", r, s);
        level.allRaids.now = r;
    }

    static void act(Entity e, String key, String v) {
        String[] p = v.split(",");
        switch (key) {
            case "job" -> { Villager x = (Villager) e; x.setVillagerData(x.getVillagerData().withProfession(level.registryAccess(), ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.parse(p[0]))).withLevel(p.length > 1 ? Rig.n(p[1]) : 1)); x.refreshBrain(level); }
            case "kind" -> { Villager x = (Villager) e; x.setVillagerData(x.getVillagerData().withType(level.registryAccess(), ResourceKey.create(Registries.VILLAGER_TYPE, Identifier.parse(p[0])))); }
            case "food" -> RigLevel.put(Villager.class, "foodLevel", e, Rig.n(v));
            case "xp" -> ((Villager) e).setVillagerXp(Rig.n(v));
            case "give" -> ((InventoryCarrier) e).getInventory().addItem(Rig.item(v));
            case "mem" -> ((LivingEntity) e).getBrain().setMemory((MemoryModuleType<Integer>) BuiltInRegistries.MEMORY_MODULE_TYPE.byId(Rig.n(p[0])), Rig.n(p[1]));
            case "like" -> ((LivingEntity) e).getBrain().setMemory(MemoryModuleType.LIKED_PLAYER, Rig.ent(v).getUUID());
            case "hear" -> net.minecraft.world.entity.animal.allay.AllayAi.hearNoteblock((LivingEntity) e, new BlockPos(Rig.n(p[0]), Rig.n(p[1]), Rig.n(p[2])));
            case "dance" -> ((net.minecraft.world.entity.animal.allay.Allay) e).setJukeboxPlaying(new BlockPos(Rig.n(p[0]), Rig.n(p[1]), Rig.n(p[2])), true);
            case "heart" -> {
                var creaking = (net.minecraft.world.entity.monster.creaking.Creaking) e;
                BlockPos at = new BlockPos(Rig.n(p[0]), Rig.n(p[1]), Rig.n(p[2]));
                creaking.setTransient(at);
                ((net.minecraft.world.level.block.entity.CreakingHeartBlockEntity) level.getBlockEntity(at)).setCreakingInfo(creaking);
            }
            case "weather" -> RigLevel.put(net.minecraft.world.entity.animal.golem.CopperGolem.class, "nextWeatheringTick", e, (long) Rig.n(v));
            case "flag" -> ((LivingEntity) e).getBrain().setMemoryWithExpiry((MemoryModuleType<Unit>) BuiltInRegistries.MEMORY_MODULE_TYPE.byId(Rig.n(p[0])), Unit.INSTANCE, Rig.n(p[1]));
            // What the server does with a player's START_RIDING_JUMP.
            case "jump" -> { if (e.getControlledVehicle() instanceof net.minecraft.world.entity.PlayerRideableJumping m && m.canJump() && Rig.n(v) > 0) m.handleStartJump(Rig.n(v)); }
            case "off" -> e.stopRiding();
            // A crossbow with Multishot in its hand.
            case "multishot" -> {
                ItemStack bow = Rig.item("crossbow");
                bow.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MULTISHOT), Rig.n(v));
                ((LivingEntity) e).setItemSlot(EquipmentSlot.MAINHAND, bow);
            }
            case "loot" -> ((Mob) e).setCanPickUpLoot(Rig.n(v) != 0);
            // Somebody held up a shield against its blow.
            case "blocked" -> {
                try {
                    var m = LivingEntity.class.getDeclaredMethod("blockedByItem", LivingEntity.class, DamageSource.class, float.class, boolean.class);
                    m.setAccessible(true);
                    m.invoke(e, Rig.ent(p[0]), level.damageSources().mobAttack((LivingEntity) e), 3.0F, Rig.n(p[1]) != 0);
                } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
            }
            case "midair" -> e.setOnGround(false);
            case "sprint" -> e.setSprinting(Rig.n(v) != 0);
            case "scute" -> RigLevel.put(net.minecraft.world.entity.animal.armadillo.Armadillo.class, "scuteTime", e, Rig.n(v));
            case "data" -> { for (Object it : (Object[]) RigLevel.get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData())) { var x = (net.minecraft.network.syncher.SynchedEntityData.DataItem<Object>) it; if (x.getAccessor().id() == Rig.n(p[0])) e.getEntityData().set(x.getAccessor(), p[1].equals("true") || p[1].equals("false") ? (Object) Boolean.valueOf(p[1]) : x.getValue() instanceof Enum<?> en ? en.getClass().getEnumConstants() == null ? en.getDeclaringClass().getEnumConstants()[Rig.n(p[1])] : en.getClass().getEnumConstants()[Rig.n(p[1])] : x.getValue() instanceof Long ? (Object) Long.valueOf(p[1]) : (Object) Integer.valueOf(Rig.n(p[1]))); } }
            case "calm" -> { for (String s : new String[]{"goalSelector", "targetSelector"}) ((net.minecraft.world.entity.ai.goal.GoalSelector) RigLevel.get(Mob.class, s, e)).removeAllGoals(g -> true); }
            case "nohunt" -> { if (e instanceof net.minecraft.world.entity.monster.hoglin.Hoglin) RigLevel.put(net.minecraft.world.entity.monster.hoglin.Hoglin.class, "cannotBeHunted", e, true); else RigLevel.put(net.minecraft.world.entity.monster.piglin.Piglin.class, "cannotHunt", e, true); }
            case "immune" -> { if (e instanceof net.minecraft.world.entity.monster.hoglin.Hoglin h) h.setImmuneToZombification(true); else ((net.minecraft.world.entity.monster.piglin.AbstractPiglin) e).setImmuneToZombification(true); }
            case "hunted" -> ((LivingEntity) e).getBrain().setMemoryWithExpiry(MemoryModuleType.HUNTED_RECENTLY, true, Rig.n(v));
            case "home" -> ((LivingEntity) e).getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), e.blockPosition()));
            case "gossip" -> { for (GossipType t : GossipType.values()) if (t.getSerializedName().equals(p[1])) ((Villager) e).getGossips().add(Rig.ent(p[0]).getUUID(), t, Rig.n(p[2])); }
            case "trader" -> ((Villager) e).setTradingPlayer(v.equals("0") ? null : (net.minecraft.world.entity.player.Player) Rig.ent(v));
            default -> throw new IllegalArgumentException(key);
        }
    }

    static String cell(BlockPos p) { return p.getX() + "," + p.getY() + "," + p.getZ(); }

    static String value(Object v) {
        return switch (v) {
            case Boolean b -> b ? "1" : "0";
            case Unit u -> "1";
            case Number n -> n.toString();
            case Entity e -> "e" + e.getId();
            case UUID u -> "u" + Long.toHexString(u.getMostSignificantBits()) + "-" + Long.toHexString(u.getLeastSignificantBits());
            case GlobalPos g -> cell(g.pos());
            case BlockPos b -> cell(b);
            case net.minecraft.world.phys.Vec3 p -> cell(BlockPos.containing(p));
            case Enum<?> n -> "" + n.ordinal();
            case WalkTarget t -> value(t.getTarget()) + "@" + Rig.f(t.getSpeedModifier()) + "," + t.getCloseEnoughDist();
            case EntityTracker t -> "e" + t.getEntity().getId();
            case PositionTracker t -> cell(t.currentBlockPosition());
            case DamageSource d -> "d" + level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getId(d.type());
            case NearestVisibleLivingEntities n -> value(RigLevel.get(NearestVisibleLivingEntities.class, "nearbyEntities", n));
            case Set<?> s -> s.stream().map(BrainRig::value).sorted().toList().toString().replace(" ", "");
            case Collection<?> s -> s.stream().map(BrainRig::value).toList().toString().replace(" ", "");
            case net.minecraft.world.level.pathfinder.Path p -> "path";
            default -> v.getClass().getSimpleName();
        };
    }

    /** `M id activities memory=value~ttl ...`, then `W`, what a villager has beside its brain. */
    /** A registry entry's number. */
    static int number(net.minecraft.core.Holder.Reference<?> h) {
        var r = (net.minecraft.core.Registry<Object>) level.registryAccess().lookupOrThrow((ResourceKey) ResourceKey.createRegistryKey(h.key().registry()));
        return r.getId(h.value());
    }

    static void dump(Entity e) {
        if (e instanceof net.minecraft.world.entity.item.ItemEntity t) { Rig.out.println("S " + e.getId() + " " + stack(t.getItem())); return; }
        if (!(e instanceof LivingEntity l) || e instanceof net.minecraft.world.entity.player.Player) return;
        Map<?, ?> all = (Map<?, ?>) RigLevel.get(Brain.class, "memories", l.getBrain());
        if (all.isEmpty()) return;
        int active = 0;
        for (Activity a : l.getBrain().getActiveActivities()) active |= 1 << BuiltInRegistries.ACTIVITY.getId(a);
        StringBuilder s = new StringBuilder("M " + e.getId() + " " + active);
        TreeMap<Integer, MemorySlot<?>> sorted = new TreeMap<>();
        all.forEach((k, v) -> { if (((MemorySlot<?>) v).hasValue()) sorted.put(BuiltInRegistries.MEMORY_MODULE_TYPE.getId((MemoryModuleType<?>) k), (MemorySlot<?>) v); });
        sorted.forEach((k, v) -> s.append(' ').append(k).append('=').append(value(v.value())).append(v.canExpire() ? "~" + v.timeToLive() : ""));
        Rig.out.println(s);
        if (e instanceof InventoryCarrier c) {
            StringBuilder t = new StringBuilder("I " + e.getId());
            for (int i = 0; i < c.getInventory().getContainerSize(); i++) { ItemStack x = c.getInventory().getItem(i); t.append(' ').append(x.isEmpty() ? "-" : BuiltInRegistries.ITEM.getId(x.getItem()) + "*" + x.getCount()); }
            Rig.out.println(t);
        }
        if (!(e instanceof Villager) && !(e instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin)) {
            StringBuilder t = new StringBuilder("Y " + e.getId() + " " + e.getPose().ordinal() + " " + (e instanceof AgeableMob m ? m.getAge() : 0));
            Object[] fields = (Object[]) RigLevel.get(net.minecraft.network.syncher.SynchedEntityData.class, "itemsById", e.getEntityData());
            for (int k = 16; k < fields.length; k++) {
                Object x = ((net.minecraft.network.syncher.SynchedEntityData.DataItem<?>) fields[k]).getValue();
                t.append(' ').append(x instanceof Boolean b ? b ? "1" : "0" : x instanceof Enum<?> n ? "" + n.ordinal() : x instanceof java.util.OptionalInt o ? o.isPresent() ? "" + o.getAsInt() : "-" : x instanceof java.util.Optional<?> o && o.isEmpty() ? "-" : x instanceof net.minecraft.core.Holder.Reference<?> h ? "" + number(h) : x instanceof Byte || x instanceof Integer || x instanceof Long ? x.toString() : "?");
            }
            if (e instanceof net.minecraft.world.entity.animal.golem.CopperGolem g) { ItemStack x = g.getMainHandItem(); t.append(' ').append(x.isEmpty() ? "-" : BuiltInRegistries.ITEM.getId(x.getItem()) + "*" + x.getCount()); }
            Rig.out.println(t);
        }
        if (e instanceof Villager v) {
            VillagerData d = v.getVillagerData();
            StringBuilder t = new StringBuilder("W " + e.getId() + " " + BuiltInRegistries.VILLAGER_TYPE.getId(d.type().value()) + " " + BuiltInRegistries.VILLAGER_PROFESSION.getId(d.profession().value()) + " " + d.level());
            t.append(' ').append(RigLevel.get(Villager.class, "foodLevel", v)).append(' ').append(v.getVillagerXp()).append(' ').append(v.getPose().ordinal()).append(' ').append(v.getAge());
            v.getGossips().getGossipEntries().forEach((id, kinds) -> { for (GossipType g : GossipType.values()) { int n = kinds.getInt(g); if (n != 0) t.append(' ').append(Long.toHexString(id.getMostSignificantBits())).append(':').append(g.ordinal()).append(':').append(n); } });
            Rig.out.println(t);
            offers(v);
        }
    }

    static final Map<Integer, String> SHOWN = new HashMap<>();
    static String stack(ItemStack x) { return x.isEmpty() ? "-" : BuiltInRegistries.ITEM.getId(x.getItem()) + "*" + x.getCount(); }

    /** `O id`, then every offer: two costs, the goods, uses, most uses, special price, demand, multiplier, experience, whether it gives any. When they changed. */
    static void offers(Villager v) {
        var all = (net.minecraft.world.item.trading.MerchantOffers) RigLevel.get(AbstractVillager.class, "offers", v);
        StringBuilder t = new StringBuilder("O " + v.getId());
        if (all != null) for (var o : all) t.append(' ').append(stack(o.getBaseCostA())).append(',').append(stack(o.getCostB())).append(',').append(stack(o.getResult())).append(',').append(o.getUses()).append(',').append(o.getMaxUses())
            .append(',').append(o.getSpecialPriceDiff()).append(',').append(o.getDemand()).append(',').append(Rig.f(o.getPriceMultiplier())).append(',').append(o.getXp()).append(',').append(o.shouldRewardExp() ? 1 : 0);
        if (all != null && !t.toString().equals(SHOWN.put(v.getId(), t.toString()))) Rig.out.println(t);
    }
}
