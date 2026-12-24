package mcspawnfixtures;

import java.io.PrintWriter;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.server.level.*;
import net.minecraft.stats.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.level.*;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.*;

/** Records vanilla's phantom, cat and village siege spawners, ticked in the landscapes of `NaturalRig`. */
final class SpecialRig {
    static class Rest extends ServerStatsCounter {
        int ticks;
        private Rest() { super(null, null); }
        @Override public int getValue(Stat<?> stat) {
            if (stat != Stats.CUSTOM.get(Stats.TIME_SINCE_REST)) throw new IllegalStateException("asks for another statistic");
            return ticks;
        }
    }

    static void record(PrintWriter out) throws Exception {
        SpawnLevel level = NaturalRig.level = SpawnRig.level;
        Random r = new Random(83);
        level.fresh(1);
        NaturalRig.lands.clear();
        NaturalRig.land(out, r, new String[] {"grass_block", "grass_block", "sand", "grass_block", "snow_block", "mycelium", "oak_leaves", "stone"}, "water", new String[] {"stone", "clay"});
        NaturalRig.land(out, r, new String[] {"grass_block", "stone", "podzol", "dirt_path", "grass_block", "coarse_dirt", "grass_block", "gravel"}, "water", new String[] {"deepslate", "stone"});
        List<Integer> over = new ArrayList<>();
        int mushrooms = -1;
        for (int i = 0; i < SpawnRig.biomes.size(); i++) {
            String n = SpawnRig.biomes.getKey(SpawnRig.biomes.byId(i)).getPath();
            if (n.equals("mushroom_fields")) mushrooms = i;
            if (!Set.of("nether_wastes", "soul_sand_valley", "crimson_forest", "warped_forest", "basalt_deltas").contains(n)) over.add(i);
        }
        int[] rests = {0, 1, 71999, 72000, 72001, 90000, 150000, 500000, 2000000, Integer.MAX_VALUE, -5};
        int n = 0;
        for (int k = 0; k < 2100; k++) {
            char kind = "PCV".charAt(k % 3);
            int land = r.nextInt(2);
            long seed = r.nextLong();
            // Vanilla rolls a siege once in ten nights: most cases get a seed that brings one.
            if (kind == 'V' && r.nextInt(5) != 0) while (new LegacyRandomSource(seed ^ 0x5DEECE66DL).nextInt(10) != 0) seed = r.nextLong();
            level.source.chunks = new HashMap<>();
            level.fresh(seed);
            level.source.chunks = NaturalRig.lands.get(land);
            level.edges = true;
            level.biome = kind == 'V' && r.nextInt(8) == 0 ? mushrooms : over.get(r.nextInt(over.size()));
            level.sky = kind == 'P' ? r.nextInt(6) == 0 ? r.nextInt(16) : 15 : r.nextInt(3) == 0 ? r.nextInt(16) : 15;
            level.blockLight = r.nextInt(5) == 0 ? r.nextInt(16) : 0;
            level.dark = kind == 'C' ? r.nextInt(12) : r.nextInt(6) == 0 ? r.nextInt(6) : 5 + r.nextInt(7);
            level.moon = r.nextInt(8);
            level.difficulty = Difficulty.byId(r.nextInt(8) == 0 ? 0 : 1 + r.nextInt(3));
            level.local = new DifficultyInstance(level.difficulty, r.nextInt(2000000), r.nextInt(4000000), DimensionType.MOON_BRIGHTNESS_PER_PHASE[level.moon]);
            boolean rule = r.nextInt(10) != 0, enemies = r.nextInt(12) != 0;
            level.rules.set(GameRules.SPAWN_PHANTOMS, rule, null);
            level.village = r.nextInt(4) == 0 ? -1 : r.nextInt(3);
            level.inside = r.nextInt(2) == 0;
            System.setProperty("rig.halloween", "false");
            int ticks = kind == 'P' ? 1 + r.nextInt(2) * r.nextInt(4000) : kind == 'C' ? 1 + r.nextInt(12) * 1200 : 1 + r.nextInt(90);
            int hour = r.nextInt(12) == 0 ? -1 : r.nextInt(3) == 0 ? r.nextInt(20) : 0, bright = r.nextInt(6) == 0 ? r.nextInt(90) : -1;
            StringBuilder line = new StringBuilder(kind + " " + land + " " + seed + " " + level.biome + " " + level.sky + " " + level.blockLight + " " + level.dark + " " + level.difficulty.getId() + " " + SpawnRig.f(level.local.getSpecialMultiplier()) + " "
                + SpawnRig.f(level.local.getEffectiveDifficulty()) + " " + SpawnRig.bit(rule) + " " + level.village + " " + SpawnRig.bit(level.inside) + " " + SpawnRig.bit(enemies) + " " + ticks + " " + hour + " " + bright + " " + level.moon);
            int players = r.nextInt(12) == 0 ? 0 : 1 + r.nextInt(3);
            line.append(' ').append(players);
            for (int p = 0; p < players; p++) {
                double x = r.nextInt(50) - 20 + 0.5, z = r.nextInt(50) - 20 + 0.25;
                int y = kind == 'P' ? 56 + r.nextInt(30) : 60 + r.nextInt(8), mode = r.nextInt(8) == 0 ? 1 : r.nextInt(8) == 0 ? 2 : 0, rest = rests[r.nextInt(rests.length)];
                level.person(x, y, z, false);
                ServerPlayer who = level.playerList.get(level.playerList.size() - 1);
                if (mode == 1) Reach.put(ServerPlayerGameMode.class, "gameModeForPlayer", who.gameMode, GameType.SPECTATOR);
                if (mode == 2) who.setHealth(0.0f);
                Rest s = (Rest) Reach.allocate(Rest.class);
                s.ticks = rest;
                Reach.put(ServerPlayer.class, "stats", who, s);
                line.append(' ').append(SpawnRig.d(x)).append(' ').append(y).append(' ').append(SpawnRig.d(z)).append(' ').append(mode).append(' ').append(rest);
            }
            level.beds = new ArrayList<>();
            level.used = new HashSet<>();
            int beds = kind == 'C' ? r.nextInt(14) : 0;
            line.append(' ').append(beds);
            for (int b = 0; b < beds; b++) {
                BlockPos p = new BlockPos(r.nextInt(100) - 45, 50 + r.nextInt(30), r.nextInt(100) - 45);
                boolean used = r.nextInt(6) != 0;
                if (level.beds.contains(p)) { b--; continue; }
                level.beds.add(p);
                if (used) level.used.add(p);
                line.append(' ').append(p.getX()).append(' ').append(p.getY()).append(' ').append(p.getZ()).append(' ').append(SpawnRig.bit(used));
            }
            int cats = kind == 'C' && r.nextInt(3) != 0 ? r.nextInt(8) : 0;
            line.append(' ').append(cats);
            for (int c = 0; c < cats; c++) {
                int x = r.nextInt(100) - 45, y = 50 + r.nextInt(30), z = r.nextInt(100) - 45;
                Mob cat = (Mob) EntityTypes.CAT.create(level, EntitySpawnReason.NATURAL);
                cat.setPos(x + 0.5, y, z + 0.5);
                level.addFreshEntity(cat);
                line.append(' ').append(x).append(' ').append(y).append(' ').append(z);
            }
            out.println(line);
            CustomSpawner it = kind == 'P' ? new PhantomSpawner() : kind == 'C' ? new CatSpawner() : new VillageSiege();
            for (int t = 0; t < ticks; t++) {
                if (t == bright) level.dark = 0;
                level.hour = t == hour;
                it.tick(level, enemies);
            }
            StringBuilder s = new StringBuilder("L " + Long.toHexString(SpawnRig.seed(level.getRandom())));
            if (kind == 'V') {
                s.append(' ').append(SpawnRig.bit(((Enum<?>) Reach.get(VillageSiege.class, "siegeState", it)).name().equals("SIEGE_TONIGHT"))).append(' ').append(SpawnRig.bit((boolean) Reach.get(VillageSiege.class, "hasSetupSiege", it)));
                s.append(' ').append(Reach.get(VillageSiege.class, "zombiesToSpawn", it)).append(' ').append(Reach.get(VillageSiege.class, "nextSpawnTime", it));
            } else s.append(' ').append(Reach.get(it.getClass(), "nextTick", it));
            out.println(s);
            for (Entity e : level.entities) if (e instanceof Mob) out.println(SpawnRig.show(e));
            n++;
        }
        level.source.chunks = new HashMap<>();
        out.println("END " + n);
    }
}
