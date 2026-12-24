package mcentityfixtures;

import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.gossip.*;
import net.minecraft.world.entity.ai.village.poi.*;

/** Drawn at random and written down with vanilla's answers: what is asked of points of interest and of gossip. */
final class Lookups {
    static String cell(BlockPos p) { return p.getX() + "," + p.getY() + "," + p.getZ(); }

    /** `a KIND CELL`, `r CELL`, `t KIND CELL FAR = CELL`, `e CELL = 0|1`, `q KIND USE CELL FAR = CELL ...`, `c KIND CELL FAR = CELL`, `v SX SY SZ = STEPS`, `w KIND CELL FAR = CELL ...` in a square, `h KIND CX CZ = CELL ...` in a chunk. */
    static void points(PoiManager p, int seed, int count) {
        Random r = new Random(seed);
        List<BlockPos> there = new ArrayList<>();
        int[] kinds = {0, 4, 9, 13, 13, 13, 14, 15, 18};
        for (int k = 0; k < count; k++) {
            int kind = kinds[r.nextInt(kinds.length)], op = r.nextInt(100), far = r.nextInt(5) == 0 ? r.nextInt(100) : r.nextInt(48);
            Holder<PoiType> type = BuiltInRegistries.POINT_OF_INTEREST_TYPE.get(kind).get();
            // Some close together, so that sets grow and hashes meet.
            BlockPos at = r.nextInt(3) == 0 ? new BlockPos(r.nextInt(16), 64 + r.nextInt(16), r.nextInt(16)) : new BlockPos(r.nextInt(160) - 80, r.nextInt(120), r.nextInt(160) - 80);
            BlockPos old = there.isEmpty() ? null : there.get(r.nextInt(there.size()));
            String line;
            if (op < 40 || old == null) {
                if (there.contains(at)) continue;
                p.add(at, type);
                there.add(at);
                line = "a " + kind + " " + cell(at);
            } else if (op < 52) {
                p.remove(old);
                there.remove(old);
                line = "r " + cell(old);
            } else if (op < 68) {
                line = "t " + kind + " " + cell(at) + " " + far + " = " + p.take(h -> h.equals(type), (h, q) -> true, at, far).map(Lookups::cell).orElse("-");
            } else if (op < 74) {
                line = "e " + cell(old) + " = " + (p.release(old) ? 1 : 0);
            } else if (op < 86) {
                int use = r.nextInt(3);
                line = "q " + kind + " " + use + " " + cell(at) + " " + far + " = " + p.getInRange(h -> h.equals(type), at, far, PoiManager.Occupancy.values()[use]).map(q -> cell(q.getPos())).collect(Collectors.joining(" "));
            } else if (op < 92) {
                line = "c " + kind + " " + cell(at) + " " + far + " = " + p.findClosest(h -> h.equals(type), at, far, PoiManager.Occupancy.ANY).map(Lookups::cell).orElse("-");
            } else if (op == 98) {
                line = "w " + kind + " " + cell(at) + " " + far + " = " + p.getInSquare(h -> h.equals(type), at, far, PoiManager.Occupancy.ANY).map(q -> cell(q.getPos())).collect(Collectors.joining(" "));
            } else if (op == 99) {
                net.minecraft.world.level.ChunkPos c = net.minecraft.world.level.ChunkPos.containing(old);
                line = "h " + kind + " " + c.x() + " " + c.z() + " = " + p.getInChunk(h -> h.equals(type), c, PoiManager.Occupancy.ANY).map(q -> cell(q.getPos())).collect(Collectors.joining(" "));
            } else {
                SectionPos s = SectionPos.of(at);
                line = "v " + s.x() + " " + s.y() + " " + s.z() + " = " + p.sectionsToVillage(s);
            }
            Rig.out.println(line);
        }
    }

    static String all(GossipContainer c) {
        StringBuilder t = new StringBuilder();
        c.getGossipEntries().forEach((id, kinds) -> { for (GossipType g : GossipType.values()) { int n = kinds.getInt(g); if (n != 0) t.append(' ').append(id.getMostSignificantBits()).append(',').append(id.getLeastSignificantBits()).append(':').append(g.ordinal()).append(':').append(n); } });
        return t.toString();
    }

    /** `g WHO ID KIND MORE`, `d WHO`, `x SEED MOST = TOLD` (the second tells the first), each with all the changed one says; `s ID = REPUTATION`, `n` a new first one. */
    static void gossips(int seed, int count) {
        Random r = new Random(seed);
        GossipContainer[] of = {new GossipContainer(), new GossipContainer()};
        UUID[] ids = new UUID[60];
        for (int k = 0; k < ids.length; k++) ids[k] = new UUID(r.nextLong(), r.nextLong());
        for (int k = 0; k < count; k++) {
            int op = r.nextInt(100), who = r.nextInt(2), n = r.nextInt(ids.length);
            UUID id = ids[n];
            // The one that tells says one thing of each: between two of one target vanilla has no fixed order.
            GossipType kind = GossipType.values()[who == 1 ? n % 5 : r.nextInt(5)];
            String told = id.getMostSignificantBits() + "," + id.getLeastSignificantBits();
            if (op < 70) {
                int more = r.nextInt(4) == 0 ? r.nextInt(260) : r.nextInt(30);
                of[who].add(id, kind, more);
                Rig.out.println("g " + who + " " + told + " " + kind.ordinal() + " " + more + " =" + all(of[who]));
            } else if (op < 75) {
                of[who].decay();
                Rig.out.println("d " + who + " =" + all(of[who]));
            } else if (op < 90) {
                int from = r.nextInt(1 << 30), most = 1 + r.nextInt(10);
                java.util.Set<UUID> before = new java.util.HashSet<>(of[0].getGossipEntries().keySet());
                int came = of[0].transferFrom(of[1], RandomSource.create(from), most);
                // New targets come in the order of an identity set: chance, once two fall into one bucket. Then the listener starts afresh.
                java.util.Set<Integer> buckets = new java.util.HashSet<>();
                boolean chance = false;
                for (UUID u : of[0].getGossipEntries().keySet()) if (!before.contains(u)) chance |= !buckets.add((u.hashCode() ^ u.hashCode() >>> 16) & 15);
                if (chance) {
                    of[0] = new GossipContainer();
                    Rig.out.println("n");
                } else Rig.out.println("x " + from + " " + most + " " + came + " =" + all(of[0]));
            } else Rig.out.println("s " + told + " = " + of[0].getReputation(id, g -> true));
        }
    }

    /** What a container says, in the order it is saved: `ID:KIND:VALUE ...`; one kind for each target, as two have no fixed order. */
    static String saved(GossipContainer c) {
        StringBuilder t = new StringBuilder();
        for (net.minecraft.nbt.Tag e : (net.minecraft.nbt.ListTag) GossipContainer.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, c).getOrThrow()) {
            net.minecraft.nbt.CompoundTag g = (net.minecraft.nbt.CompoundTag) e;
            UUID id = net.minecraft.core.UUIDUtil.uuidFromIntArray(g.getIntArray("Target").get());
            t.append(' ').append(id.getMostSignificantBits()).append(',').append(id.getLeastSignificantBits()).append(':').append(g.getStringOr("Type", "")).append(':').append(g.getIntOr("Value", 0));
        }
        return t.toString();
    }

    static GossipContainer again(GossipContainer c) {
        return GossipContainer.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, GossipContainer.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, c).getOrThrow()).getOrThrow();
    }

    /** A villager that turns into a zombie and is cured, `Zombie.convertVillagerToZombieVillager` and `ZombieVillager.finishConversion`:
     *  `n`, `a ID KIND VALUE` ..., then `z = ` what the zombie saves, `l = ` what it saves after it was loaded, `c = ` what the cured villager says, `m = ` what one says whose zombie was loaded twice. */
    static void converts(int seed, int count) {
        Random r = new Random(seed);
        for (int k = 0; k < count; k++) {
            GossipContainer villager = new GossipContainer();
            Rig.out.println("n");
            int many = r.nextInt(4) == 0 ? r.nextInt(120) : r.nextInt(20);
            // Some hashes alike, so that buckets get crowded.
            int spread = r.nextInt(3) == 0 ? 8 : 1 << 30;
            for (int j = 0; j < many; j++) {
                UUID id = new UUID(r.nextInt(spread) * 65536L * (r.nextBoolean() ? 1 : 65537L), r.nextInt(spread));
                if (villager.getGossipEntries().containsKey(id)) continue;
                GossipType kind = GossipType.values()[r.nextInt(5)];
                int much = 2 + r.nextInt(Math.min(kind.max, 100) - 1);
                villager.add(id, kind, much);
                Rig.out.println("a " + id.getMostSignificantBits() + "," + id.getLeastSignificantBits() + " " + kind.ordinal() + " " + much);
            }
            GossipContainer zombie = villager.copy();
            Rig.out.println("z =" + saved(zombie));
            GossipContainer cured = new GossipContainer();
            cured.putAll(zombie);
            Rig.out.println("c =" + saved(cured));
            GossipContainer loaded = again(zombie);
            Rig.out.println("l =" + saved(loaded));
            GossipContainer late = new GossipContainer();
            late.putAll(again(loaded));
            Rig.out.println("m =" + saved(late));
        }
    }
}
