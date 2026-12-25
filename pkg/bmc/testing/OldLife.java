// A village people live in and redstone that is running, saved in the middle of it by an old version: 1.12.2's form for worlds before
// 3465, 1.20.1's for later ones. Whether life goes on is for old_life.mjs to see; both know the same places.
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.util.datafix.*;
import net.minecraft.world.level.ChunkPos;

final class OldLife {
    static CompoundTag n(String s) { return OldContent.n(s); }
    /** A thing in both forms: `at` is within chunk 0 (redstone) or chunk 1 (the village), y from 64 on. */
    interface Put { void block(int x, int y, int z, int id, int meta, String now); void tile(int x, int y, int z, int id, int meta, String now, String old, String fresh); void tick(int x, int y, int z, String old, String now, int t, int p); }

    static void redstone(Put w) {
        // Four repeaters in a ring, two of them on, each 8 ticks: something is always on its way. Facing is where the input comes from.
        // (1,0) goes east, (2,1) south, (1,2) west, (0,1) north.
        int[][] ring = { { 1, 0, 1 }, { 2, 1, 2 }, { 1, 2, 3 }, { 0, 1, 0 } }; String[] from = { "west", "north", "east", "south" }; int[] number = { 1, 2, 3, 0 };
        for (int i = 0; i < 4; i++) { boolean on = i < 2; w.block(1 + ring[i][0], 64, 1 + ring[i][1], on ? 94 : 93, number[i] | 3 << 2, "repeater[facing=" + from[i] + ",delay=4,powered=" + on + "]"); }
        // The corner behind each has its power.
        int[][] corner = { { 2, 0 }, { 2, 2 }, { 0, 2 }, { 0, 0 } }; String[] sides = { "west=side,south=side", "north=side,west=side", "east=side,north=side", "south=side,east=side" };
        for (int i = 0; i < 4; i++) { w.block(1 + corner[i][0], 64, 1 + corner[i][1], 55, i < 2 ? 15 : 0, "redstone_wire[" + sides[i] + ",power=" + (i < 2 ? 15 : 0) + "]"); w.block(1 + corner[i][0], 63, 1 + corner[i][1], i < 2 ? 124 : 123, 0, "redstone_lamp[lit=" + (i < 2) + "]"); }
        w.tick(2, 64, 1, "powered_repeater", "repeater", 5, -2); w.tick(2, 64, 3, "unpowered_repeater", "repeater", 5, -1);
        // Two observers that watch each other.
        w.block(8, 64, 1, 218, 5 | 8, "observer[facing=east,powered=true]"); w.block(9, 64, 1, 218, 4, "observer[facing=west,powered=false]"); w.tick(8, 64, 1, "observer", "observer", 2, 0); w.tick(9, 64, 1, "observer", "observer", 2, 0);
        // Two hoppers that hand each other one item.
        w.tile(12, 64, 1, 154, 5, "hopper[facing=east]", "{id:\"minecraft:hopper\",TransferCooldown:5,Items:[{Slot:0b,id:\"minecraft:diamond\",Count:1b,Damage:0s}]}", "{id:\"minecraft:hopper\",TransferCooldown:5,Items:[{Slot:0b,id:\"minecraft:diamond\",Count:1b}]}");
        w.tile(13, 64, 1, 154, 4, "hopper[facing=west]", "{id:\"minecraft:hopper\",TransferCooldown:0,Items:[]}", "{id:\"minecraft:hopper\",TransferCooldown:0,Items:[]}");
        // A piston halfway up with a gold block on it.
        w.block(2, 64, 7, 33, 1 | 8, "piston[facing=up,extended=true]"); w.block(3, 64, 7, 152, 0, "redstone_block");
        w.tile(2, 65, 7, 36, 1, "moving_piston[facing=up,type=normal]", "{id:\"minecraft:piston\",blockId:34,blockData:1,facing:1,progress:0.5f,extending:1b,source:1b}", "{id:\"minecraft:piston\",blockState:{Name:\"minecraft:piston_head\",Properties:{facing:\"up\",short:\"false\",type:\"normal\"}},facing:1,progress:0.5f,extending:1b,source:1b}");
        w.tile(2, 66, 7, 36, 1, "moving_piston[facing=up,type=normal]", "{id:\"minecraft:piston\",blockId:41,blockData:0,facing:1,progress:0.5f,extending:1b,source:0b}", "{id:\"minecraft:piston\",blockState:{Name:\"minecraft:gold_block\"},facing:1,progress:0.5f,extending:1b,source:0b}");
        // A pressed button, and the lamp it lights through its block.
        w.block(6, 64, 7, 1, 0, "stone"); w.block(7, 64, 7, 77, 1 | 8, "stone_button[face=wall,facing=east,powered=true]"); w.block(5, 64, 7, 124, 0, "redstone_lamp[lit=true]"); w.tick(7, 64, 7, "stone_button", "stone_button", 10, 0);
        // A comparator that reads a chest with 14 stacks of 27: signal 8.
        StringBuilder a = new StringBuilder(), b = new StringBuilder(); for (int i = 0; i < 14; i++) { a.append(i == 0 ? "" : ",").append("{Slot:" + i + "b,id:\"minecraft:stone\",Count:64b,Damage:0s}"); b.append(i == 0 ? "" : ",").append("{Slot:" + i + "b,id:\"minecraft:stone\",Count:64b}"); }
        w.tile(11, 64, 7, 54, 2, "chest[facing=north]", "{id:\"minecraft:chest\",Items:[" + a + "]}", "{id:\"minecraft:chest\",Items:[" + b + "]}");
        w.tile(12, 64, 7, 150, 1 | 8, "comparator[facing=west,powered=true]", "{id:\"minecraft:comparator\",OutputSignal:8}", "{id:\"minecraft:comparator\",OutputSignal:8}"); w.block(13, 64, 7, 55, 8, "redstone_wire[west=side,east=side,power=8]");
        // Water on its way, between walls: it would wash the button away.
        for (int[] q : new int[][] { { 7, 12 }, { 8, 11 }, { 8, 13 }, { 9, 11 }, { 9, 13 }, { 10, 12 } }) w.block(q[0], 64, q[1], 1, 0, "stone");
        w.block(8, 64, 12, 8, 0, "water[level=0]"); w.tick(8, 64, 12, "flowing_water", "", 3, 0);
    }

    /** Beds stand at z 2 and 3, workplaces at z 12, the bell in the middle; three grown-ups with a trade each. */
    static final int[] BED = { 2, 6, 10 }, WORK = { 2, 6, 10 };
    static void village(Put w, boolean old) {
        for (int x : BED) {
            w.tile(x, 64, 2, 26, 2 | 8, "red_bed[part=head,facing=north]", "{id:\"minecraft:bed\",color:14}", "{id:\"minecraft:bed\"}"); w.tile(x, 64, 3, 26, 2, "red_bed[part=foot,facing=north]", "{id:\"minecraft:bed\",color:14}", "{id:\"minecraft:bed\"}");
        }
        if (old) { w.tile(2, 64, 12, 117, 0, "", "{id:\"minecraft:brewing_stand\",Items:[],Fuel:0b,BrewTime:0s}", ""); w.block(6, 64, 12, 118, 0, ""); return; }
        w.tile(2, 64, 12, 0, 0, "lectern", "", "{id:\"minecraft:lectern\"}"); w.block(6, 64, 12, 0, 0, "composter"); w.block(10, 64, 12, 0, 0, "smithing_table"); w.tile(7, 64, 7, 0, 0, "bell[attachment=floor,facing=north]", "", "{id:\"minecraft:bell\"}");
    }
    static String trade(String buy, String sell, boolean old) { String d = old ? ",Damage:0s" : ""; return "{buy:{id:\"minecraft:" + buy + "\",Count:3b" + d + "},sell:{id:\"minecraft:" + sell + "\",Count:1b" + d + "},uses:2,maxUses:12,rewardExp:1b" + (old ? "" : ",xp:2,priceMultiplier:0.05f,demand:0,specialPrice:0") + "}"; }
    static final String[] JOB = { "librarian", "farmer", "toolsmith" };

    static CompoundTag villager(int i, boolean old, int version) {
        String u = old ? "UUIDMost:77L,UUIDLeast:" + (900 + i) + "L" : "UUID:[I;0,77,0," + (900 + i) + "]"; int x = 16 + BED[i];
        String s = "{id:\"minecraft:villager\",Pos:[" + x + ".5d,64d,9.5d],Motion:[0d,0d,0d],Rotation:[0f,0f]," + u + ",FallDistance:0f,Fire:-1s,Air:300s,OnGround:1b,Health:20f,Age:0,PersistenceRequired:1b,Tags:[\"v" + i + "\"],Offers:{Recipes:[" + trade("wheat", "emerald", old) + "," + trade("emerald", "bread", old) + "]}";
        if (old) return n(s + ",Profession:" + new int[] { 1, 4, 3 }[i] + ",Career:1,CareerLevel:2,Riches:0,Willing:0b,Dimension:0}");
        String at = "{value:{dimension:\"minecraft:overworld\",pos:[I;%d,64,%d]}}"; String type = new String[] { "librarian", "farmer", "toolsmith" }[i];
        return n(s + ",VillagerData:{type:\"minecraft:plains\",profession:\"minecraft:" + type + "\",level:2},Xp:12,LastRestock:0L,RestocksToday:0,LastGossipDecay:0L,Gossips:[],FoodLevel:12b,Inventory:[],Brain:{memories:{\"minecraft:home\":" + at.formatted(x, 2) + ",\"minecraft:job_site\":" + at.formatted(16 + WORK[i], 12) + ",\"minecraft:meeting_point\":" + at.formatted(23, 7) + "}}}");
    }

    static void make(int version, Path world) throws Exception {
        boolean old = version < 3465; Map<ChunkPos, CompoundTag> land = new LinkedHashMap<>(), folk = new LinkedHashMap<>(); OldContentNewer form = new OldContentNewer(3465);
        for (int cx = -3; cx < 5; cx++) for (int cz = -3; cz < 4; cz++) {
            OldContent.Old o = new OldContent.Old(cx, cz); OldContentNewer.Land l = form.new Land(cx, cz, -4, 24); ListTag ticks = new ListTag(), wet = new ListTag(); int x0 = cx * 16, z0 = cz * 16;
            for (int i = 0; i < 256; i++) for (int y = 60; y < 64; y++) { o.set(i & 15, y, i >> 4, y < 63 ? 3 : 2, 0); l.set(i & 15, y, i >> 4, OldContentNewer.state(y < 63 ? "dirt" : "grass_block")); }
            Put w = new Put() {
                public void block(int x, int y, int z, int id, int meta, String now) { o.set(x, y, z, id, meta); if (!old) l.set(x, y, z, OldContentNewer.state(now)); }
                public void tile(int x, int y, int z, int id, int meta, String now, String was, String fresh) { if (old) o.tile(x, y, z, id, meta, n(was)); else l.tile(x, y, z, OldContentNewer.state(now), n(fresh)); }
                public void tick(int x, int y, int z, String was, String now, int t, int p) { String rest = ",x:" + (x0 + x) + ",y:" + y + ",z:" + (z0 + z) + ",t:" + t + ",p:" + p + "}"; o.ticks.add(n("{i:\"minecraft:" + was + "\"" + rest)); if (now.isEmpty()) wet.add(n("{i:\"minecraft:water\"" + rest)); else ticks.add(n("{i:\"minecraft:" + now + "\"" + rest)); }
            };
            if (cz == 0 && cx == 0) redstone(w);
            if (cz == 0 && cx == 1) { village(w, old); for (int i = 0; i < 3; i++) (old ? o.entities : l.folk).add(villager(i, old, version)); }
            CompoundTag c = old ? o.tag() : l.tag(); ChunkPos p = new ChunkPos(cx, cz);
            // Everything here lies under the sky; an old game had said so.
            if (old) for (Tag s : c.getCompoundOrEmpty("Level").getListOrEmpty("Sections")) { byte[] sky = new byte[2048]; if (((CompoundTag) s).getByteOr("Y", (byte) 0) > 3) Arrays.fill(sky, (byte) -1); ((CompoundTag) s).putByteArray("SkyLight", sky); }
            else { c.putBoolean("isLightOn", false); c.put("block_ticks", ticks); c.put("fluid_ticks", wet); }
            int from = old ? 1343 : 3465;
            if (old && version >= 2730) { CompoundTag mid = OldContent.fix(DataFixTypes.CHUNK, c, 1343, 2586); ListTag e = mid.getCompoundOrEmpty("Level").getListOrEmpty("Entities"); if (!e.isEmpty()) { CompoundTag own = n("{DataVersion:2586,Position:[I;" + cx + "," + cz + "]}"); own.put("Entities", e.copy()); folk.put(p, OldContent.fix(DataFixTypes.ENTITY_CHUNK, own, 2586, version)); } mid.getCompoundOrEmpty("Level").put("Entities", new ListTag()); c = mid; from = 2586; }
            land.put(p, OldContent.fix(DataFixTypes.CHUNK, c, from, version));
            if (!l.folk.isEmpty()) { CompoundTag own = n("{DataVersion:3465,Position:[I;" + cx + "," + cz + "]}"); own.put("Entities", l.folk); folk.put(p, OldContent.fix(DataFixTypes.ENTITY_CHUNK, own, 3465, version)); }
        }
        int files = Math.min(version, 4671);
        OldContent.region(world.resolve("region"), land); if (!folk.isEmpty()) OldContent.region(world.resolve("entities"), folk);
        if (!old) {
            // Who has which bed: each is taken.
            StringBuilder r = new StringBuilder("{pos:[I;23,64,7],type:\"minecraft:meeting\",free_tickets:29}"); for (int i = 0; i < 3; i++) r.append(",{pos:[I;" + (16 + BED[i]) + ",64,2],type:\"minecraft:home\",free_tickets:0},{pos:[I;" + (16 + WORK[i]) + ",64,12],type:\"minecraft:" + JOB[i] + "\",free_tickets:0}");
            OldContent.region(world.resolve("poi"), Map.of(new ChunkPos(1, 0), OldContent.fix(DataFixTypes.POI_CHUNK, n("{DataVersion:3465,Sections:{\"4\":{Valid:1b,Records:[" + r + "]}}}"), 3465, files)));
        }
        CompoundTag data = n(OldContent.LEVEL).getCompoundOrEmpty("Data"); data.putInt("SpawnY", 64); data.putInt("SpawnX", 8); data.putInt("SpawnZ", 20); data.putLong("DayTime", 6000);
        if (!old) { data = n(OldContentNewer.LEVEL); data.putInt("SpawnY", 64); data.putInt("SpawnX", 8); data.putInt("SpawnZ", 20); data.putLong("DayTime", 6000); }
        if (version > 1343) data = (CompoundTag) DataFixTypes.LEVEL.update(DataFixers.getDataFixer(), data, old ? 1343 : 3465, files); if (old) OldContent.settled(data, files); data.putInt("DataVersion", files); data.put("Version", n("{Id:" + files + ",Name:\"old\",Series:\"main\",Snapshot:0b}"));
        CompoundTag level = new CompoundTag(); level.put("Data", data); OldContent.write(world.resolve("level.dat"), level);
        if (version > files) OldContent.fileFixed(world, version);
        System.err.println("made life " + version + ": " + land.size() + " chunks");
    }
}
