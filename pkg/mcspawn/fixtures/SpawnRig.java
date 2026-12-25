package mcspawnfixtures;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import mcentityfixtures.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.*;
import net.minecraft.world.attribute.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.*;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.structure.*;

/** Records what vanilla says about where mobs may spawn and what they are like when they do. */
public final class SpawnRig {
    static final java.io.PrintStream TELL = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true);
    static SpawnLevel level;
    static Registry<Biome> biomes;
    static final List<EntityType<?>> MOBS = new ArrayList<>();

    static String d(double v) { return Long.toHexString(Double.doubleToRawLongBits(v)); }
    static String f(float v) { return Integer.toHexString(Float.floatToRawIntBits(v)); }
    static long seed(Object r) { return ((java.util.concurrent.atomic.AtomicLong) Reach.get(LegacyRandomSource.class, "seed", r)).get(); }

    public static void main(String[] a) throws Exception {
        int code = 0;
        try { run(a); } catch (Throwable t) { t.printStackTrace(TELL); code = 1; }
        System.exit(code);
    }

    static void run(String[] a) throws Exception {
        Support.start();
        level = SpawnLevel.create();
        biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
        level.fresh(1);
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
            try { if (t.create(level, EntitySpawnReason.NATURAL) instanceof Mob) MOBS.add(t); } catch (Throwable x) { TELL.println("cannot make " + t + ": " + x); }
        }
        Path out = Path.of(a[0]);
        Files.createDirectories(out);
        for (int i = 1; i < a.length; i++) {
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out.resolve(a[i] + ".txt")))) {
                switch (a[i]) {
                    case "rules" -> rules(w);
                    case "finalize" -> finalizes(w);
                    case "natural" -> NaturalRig.record(w);
                    case "odd" -> NaturalRig.record(w, true);
                    case "special" -> SpecialRig.record(w);
                    case "saved" -> SavedRig.record(w);
                    case "drawn" -> SavedRig.recordDrawn(w);
                    case "shots" -> SavedRig.recordShots(w);
                    default -> throw new IllegalArgumentException(a[i]);
                }
            }
            TELL.println(a[i] + ": " + Files.size(out.resolve(a[i] + ".txt")) + " bytes");
        }
    }

    // ---- placements and rules ----

    static void rules(PrintWriter out) throws Exception {
        Random r = new Random(77);
        List<BlockState> all = new ArrayList<>();
        Block.BLOCK_STATE_REGISTRY.forEach(all::add);
        String[] grounds = {"grass_block", "mycelium", "sand", "red_sand", "stone", "snow_block", "ice", "packed_ice", "podzol", "mud", "coarse_dirt", "moss_block", "nether_wart_block", "netherrack", "clay", "oak_leaves", "jungle_log", "frosted_ice", "magma_block", "bedrock", "crimson_nylium", "soul_sand", "warped_nylium", "glass", "red_nether_bricks", "deepslate", "gravel", "terracotta", "blue_ice", "barrier", "sculk", "air", "infested_stone", "lava", "water", "stone_slab"};
        String[] rooms = {"air", "air", "air", "air", "short_grass", "snow", "powder_snow", "cactus", "fire", "sweet_berry_bush", "wither_rose", "rail", "torch", "lever", "redstone_wire", "oak_slab", "stone", "water", "lava", "campfire", "bubble_column", "seagrass", "kelp", "cobweb", "vine"};
        int n = 0;
        EntitySpawnReason[] reasons = {EntitySpawnReason.NATURAL, EntitySpawnReason.NATURAL, EntitySpawnReason.CHUNK_GENERATION, EntitySpawnReason.SPAWNER, EntitySpawnReason.TRIAL_SPAWNER, EntitySpawnReason.REINFORCEMENT, EntitySpawnReason.STRUCTURE, EntitySpawnReason.PATROL};
        for (EntityType<?> t : MOBS) for (int k = 0; k < 150; k++) {
            long seed = r.nextLong();
            level.fresh(seed);
            var kind = SpawnPlacements.getPlacementType(t);
            boolean wet = kind == SpawnPlacementTypes.IN_WATER, hot = kind == SpawnPlacementTypes.IN_LAVA;
            if (r.nextInt(12) == 0) { wet = r.nextBoolean(); hot = !wet; }
            int[] edges = {30, 38, 50, 58, 63, 67};
            int y = r.nextInt(3) == 0 ? edges[r.nextInt(6)] + r.nextInt(3) - 1 : 25 + r.nextInt(50);
            BlockState[] col = new BlockState[9];
            for (int i = 0; i < 9; i++) {
                String[] from = i < 3 ? grounds : rooms;
                col[i] = r.nextInt(8) == 0 ? all.get(r.nextInt(all.size())) : BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(from[r.nextInt(from.length)])).defaultBlockState();
                if (i >= 3 && r.nextInt(3) != 0) col[i] = Blocks.AIR.defaultBlockState();
                if ((wet || hot) && i >= 1 && r.nextInt(8) != 0) col[i] = (wet ? Blocks.WATER : Blocks.LAVA).defaultBlockState();
            }
            if (!wet && !hot && r.nextInt(3) != 0) { String[] own = own(t); if (own != null) col[2] = BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(own[r.nextInt(own.length)])).defaultBlockState(); }
            BlockState deep = r.nextInt(3) == 0 ? Blocks.AIR.defaultBlockState() : r.nextInt(6) == 0 ? Blocks.ICE.defaultBlockState() : Blocks.WATER.defaultBlockState();
            for (int x = 7; x <= 9; x++) for (int z = 7; z <= 9; z++) {
                for (int i = 0; i < 9; i++) level.put(x, y - 3 + i, z, col[i]);
                for (int up = y + 6; up < 63; up++) level.put(x, up, z, deep);
            }
            level.biome = r.nextInt(biomes.size());
            level.blockLight = r.nextInt(2) == 0 ? 0 : r.nextInt(16);
            level.sky = r.nextInt(3) == 0 ? 15 : r.nextInt(3) == 0 ? 0 : r.nextInt(16);
            level.dark = r.nextInt(12);
            level.thunder = r.nextInt(4) == 0;
            level.difficulty = Difficulty.byId(r.nextInt(8) == 0 ? 0 : 1 + r.nextInt(3));
            level.nether = r.nextInt(4) == 0;
            level.slimes = r.nextInt(5) / 4.0f;
            level.worldSeed = r.nextInt(100000);
            level.small = r.nextInt(30) == 0;
            EntitySpawnReason why = reasons[r.nextInt(reasons.length)];
            // Somebody who may be in the way, and a player who may be too near.
            double ex = r.nextInt(4) == 0 ? r.nextDouble() * 2 - 1 : 99, px = r.nextInt(3) == 0 ? r.nextDouble() * 8 : 99;
            boolean creative = r.nextInt(5) == 0;
            BlockPos at = new BlockPos(8, y, 8);
            StringBuilder line = new StringBuilder("R " + BuiltInRegistries.ENTITY_TYPE.getId(t) + " " + why.ordinal() + " " + seed + " " + level.biome + " " + y + " " + level.blockLight + " " + level.sky + " " + level.dark + " " + bit(level.thunder) + " " + level.difficulty.getId() + " " + bit(level.nether) + " " + f(level.slimes) + " " + level.worldSeed + " " + bit(level.small) + " " + d(ex) + " " + d(px) + " " + bit(creative) + " " + Block.getId(deep));
            for (BlockState s : col) line.append(' ').append(Block.getId(s));
            level.getWorldBorder().setSize(level.small ? 2 : 5.9999968E7);
            if (px < 90) level.person(8.5 + px, y, 8.5, creative);
            boolean fits = SpawnPlacements.isSpawnPositionOk(t, level, at);
            boolean may = rule(t, why, at);
            line.append(" > ").append(bit(fits)).append(' ').append(bit(may)).append(' ').append(Long.toHexString(seed(level.getRandom())));
            line.append(' ').append(bit(level.noCollision(t.getSpawnAABB(8.5, y, 8.5))));
            if (ex < 90) { Entity e = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.NATURAL); e.setPos(8.5 + ex, y, 8.5); level.addFreshEntity(e); }
            // Monsters are not even made in peace; what they say to a place does not depend on it.
            if (level.difficulty == Difficulty.PEACEFUL) level.difficulty = Difficulty.NORMAL;
            Mob m = (Mob) t.create(level, EntitySpawnReason.NATURAL);
            m.snapTo(8.5, y, 8.5, 0.0f, 0.0f);
            line.append(' ').append(bit(m.checkSpawnRules(level, why))).append(' ').append(bit(m.checkSpawnObstruction(level)));
            out.println(line);
            n++;
        }
        level.getWorldBorder().setSize(5.9999968E7);
        out.println("END " + n);
    }
    /** Ground a type asks for, so that its other questions are reached. */
    static String[] own(EntityType<?> t) {
        String n = BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath();
        return switch (n) {
            case "turtle", "armadillo", "camel", "rabbit" -> new String[] {"sand", "red_sand", "snow_block"};
            case "frog", "slime" -> new String[] {"mud", "grass_block"};
            case "goat", "polar_bear", "wolf" -> new String[] {"snow_block", "ice", "stone", "packed_ice"};
            case "mooshroom" -> new String[] {"mycelium"};
            case "parrot", "ocelot" -> new String[] {"jungle_log", "oak_leaves", "grass_block"};
            case "axolotl" -> new String[] {"clay"};
            default -> new String[] {"grass_block", "stone"};
        };
    }
    @SuppressWarnings("unchecked")
    static <T extends Entity> boolean rule(EntityType<T> t, EntitySpawnReason why, BlockPos at) { return SpawnPlacements.checkSpawnRules(t, level, why, at, level.getRandom()); }
    static int bit(boolean b) { return b ? 1 : 0; }

    // ---- what a new mob is like ----

    static final Set<String> RARE = Set.of("zombie", "husk", "drowned", "frostbite", "zombie_villager", "zombified_piglin", "skeleton", "stray", "bogged", "parched", "spider", "strider", "pillager", "piglin", "vindicator", "zombie_horse", "fox", "tropical_fish", "vex");

    static void finalizes(PrintWriter out) throws Exception {
        Random r = new Random(78);
        int n = 0;
        EntitySpawnReason[] reasons = {EntitySpawnReason.NATURAL, EntitySpawnReason.NATURAL, EntitySpawnReason.NATURAL, EntitySpawnReason.CHUNK_GENERATION, EntitySpawnReason.STRUCTURE, EntitySpawnReason.EVENT, EntitySpawnReason.PATROL, EntitySpawnReason.CONVERSION, EntitySpawnReason.TRIGGERED, EntitySpawnReason.BREEDING, EntitySpawnReason.JOCKEY, EntitySpawnReason.SPAWNER, EntitySpawnReason.BUCKET};
        for (EntityType<?> t : MOBS) {
            int cases = RARE.contains(BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath()) ? 120 : 12;
            for (int k = 0; k < cases; k++) {
                long seed = r.nextLong();
                level.fresh(seed);
                level.gameTime = r.nextInt(4) == 0 ? 0 : r.nextInt(100000);
                level.biome = r.nextInt(biomes.size());
                level.moon = r.nextInt(8);
                level.inside = r.nextInt(5) == 0;
                level.difficulty = Difficulty.byId(1 + r.nextInt(3));
                level.local = new DifficultyInstance(level.difficulty, r.nextInt(2000000), r.nextInt(4000000), DimensionType.MOON_BRIGHTNESS_PER_PHASE[level.moon]);
                boolean pumpkins = r.nextInt(4) == 0;
                System.setProperty("rig.halloween", "" + pumpkins);
                EntitySpawnReason why = reasons[r.nextInt(reasons.length)];
                int group = 1 + r.nextInt(4);
                boolean chicken = r.nextInt(3) == 0, wall = r.nextInt(8) == 0;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) level.put(x, 63, z, Blocks.STONE.defaultBlockState());
                if (wall) level.put(8, 65, 8, Blocks.STONE.defaultBlockState());
                out.println("F " + BuiltInRegistries.ENTITY_TYPE.getId(t) + " " + why.ordinal() + " " + seed + " " + level.biome + " " + level.moon + " " + bit(level.inside) + " " + level.difficulty.getId() + " " + f(level.local.getSpecialMultiplier()) + " " + bit(pumpkins) + " " + group + " " + bit(chicken) + " " + bit(wall) + " " + level.gameTime);
                if (chicken) { Entity c = EntityTypes.CHICKEN.create(level, EntitySpawnReason.NATURAL); c.setPos(10.5, 64, 9.5); level.addFreshEntity(c); }
                SpawnGroupData data = null;
                for (int g = 0; g < group; g++) {
                    Mob m = (Mob) t.create(level, EntitySpawnReason.NATURAL);
                    m.snapTo(8.5, 64, 8.5, level.getRandom().nextFloat() * 360.0f, 0.0f);
                    data = m.finalizeSpawn(level, level.local, why, data);
                    level.addFreshEntityWithPassengers(m);
                }
                out.println("L " + Long.toHexString(seed(level.getRandom())));
                for (Entity e : level.entities) out.println(show(e));
                n++;
            }
        }
        out.println("END " + n);
    }

    static List<MemoryModuleType<?>> told; // made after the registries
    static List<MemoryModuleType<?>> told() { return told != null ? told : (told = List.of(MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS, MemoryModuleType.RAM_COOLDOWN_TICKS, MemoryModuleType.ATTACK_TARGET_COOLDOWN, MemoryModuleType.HUNTED_RECENTLY, MemoryModuleType.DIG_COOLDOWN, MemoryModuleType.IS_EMERGING, MemoryModuleType.HOME)); }

    static String show(Entity e) {
        StringBuilder s = new StringBuilder("E " + e.getId() + " " + BuiltInRegistries.ENTITY_TYPE.getId(e.getType()) + " " + d(e.getX()) + " " + d(e.getY()) + " " + d(e.getZ()) + " " + f(e.getYRot()) + " " + f(e.getXRot()));
        LivingEntity l = (LivingEntity) e;
        s.append(' ').append(f(l.yBodyRot)).append(' ').append(f(l.yHeadRot)).append(' ').append(f(l.getHealth())).append(' ').append(e.getVehicle() == null ? 0 : e.getVehicle().getId());
        s.append(' ').append(Long.toHexString(seed(e.getRandom()))).append(' ').append(f(e.getBbWidth())).append(' ').append(f(e.getBbHeight()));
        Mob m = (Mob) e;
        s.append(' ').append(m instanceof AgeableMob a ? a.getAge() : 0).append(' ').append(bit(m.isBaby())).append(bit(m.isLeftHanded())).append(bit(m.canPickUpLoot())).append(bit(m.isPersistenceRequired()));
        s.append(bit(m instanceof net.minecraft.world.entity.monster.zombie.Zombie z && z.canBreakDoors()));
        var p = m instanceof net.minecraft.world.entity.monster.PatrollingMonster x ? x : null;
        s.append(bit(p != null && p.isPatrolLeader())).append(bit(p != null && (boolean) Reach.get(net.minecraft.world.entity.monster.PatrollingMonster.class, "patrolling", p)));
        s.append(bit(m instanceof net.minecraft.world.entity.raid.Raider q && q.canJoinRaid())).append(bit(m instanceof net.minecraft.world.entity.animal.chicken.Chicken c && c.isChickenJockey()));
        s.append(" gear=");
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            ItemStack i = l.getItemBySlot(slot);
            if (i.isEmpty()) continue;
            s.append(slot.ordinal()).append(':').append(BuiltInRegistries.ITEM.getId(i.getItem())).append('*').append(i.getCount());
            var ids = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap();
            s.append(EnchantmentHelper.getEnchantmentsForCrafting(i).entrySet().stream().map(x -> "+" + ids.getId(x.getKey()) + "." + x.getIntValue()).sorted().collect(Collectors.joining()));
            s.append('/').append(f(((DropChances) Reach.get(Mob.class, "dropChances", m)).byEquipment(slot))).append(',');
        }
        s.append(" attr=");
        @SuppressWarnings("unchecked") AttributeSupplier usual = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) e.getType());
        for (Attribute a : BuiltInRegistries.ATTRIBUTE) {
            var h = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(a);
            if (!usual.hasAttribute(h) || l.getAttributeValue(h) == usual.getValue(h)) continue;
            s.append(BuiltInRegistries.ATTRIBUTE.getId(a)).append(':').append(d(l.getAttributeValue(h))).append(',');
        }
        s.append(" fx=");
        l.getActiveEffects().stream().map(x -> BuiltInRegistries.MOB_EFFECT.getId(x.getEffect().value()) + "." + x.getDuration() + ",").sorted().forEach(s::append);
        s.append(" data=");
        var packed = e.getEntityData().getNonDefaultValues();
        if (packed != null) for (SynchedEntityData.DataValue<?> v : packed) if (v.id() != 9 && v.id() != 10) s.append(v.id()).append(':').append(value(v.value())).append(',');
        s.append(" mem=");
        for (int i = 0; i < told().size(); i++) {
            var type = told().get(i);
            if (!m.getBrain().hasMemoryValue(type)) continue;
            Object v = m.getBrain().getMemory(type).get();
            s.append(i).append(':').append(v instanceof Integer x ? (long) x : m.getBrain().getTimeUntilExpiry(type) < 100000000L ? m.getBrain().getTimeUntilExpiry(type) : -1L).append(',');
        }
        return s.toString();
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    static String value(Object v) {
        if (v instanceof Integer || v instanceof Byte || v instanceof Long) return v.toString();
        if (v instanceof Float x) return f(x);
        if (v instanceof Boolean b) return b ? "true" : "false";
        if (v instanceof Pose p) return "" + p.ordinal();
        if (v instanceof net.minecraft.world.entity.npc.villager.VillagerData x) return BuiltInRegistries.VILLAGER_TYPE.getId(x.type().value()) + "." + BuiltInRegistries.VILLAGER_PROFESSION.getId(x.profession().value()) + "." + x.level();
        if (v instanceof Holder.Reference h) return "" + ((Registry) level.registryAccess().lookupOrThrow(h.key().registryKey())).getId(h.value());
        return "?" + v.getClass().getSimpleName();
    }
}
