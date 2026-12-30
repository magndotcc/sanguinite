package calcite.rig.vanilla;

import java.io.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.lighting.*;
import net.minecraft.world.level.material.FluidState;

/**
 * The histories of light_histories_tests.blood through Mojang's own light engine, driven as its server does (ThreadedLevelLightEngine, ChunkStatusTasks).
 * Build and run with the oracle's classes, RegistriesProbe is from Calcite's rig:
 *   CP="/tmp/mc-oracle/probe-classes:$(cat /tmp/mc-oracle/classpath.txt)"; javac -cp "$CP" -d OUT Hist.java
 *   tools/java -Xmx1g -cp "OUT:$CP" calcite.rig.vanilla.Hist FILE gen DIM,STYLE,TALL,NEAR,FRESH,SEED,COUNT ...
 * writes FILE.bin, which light_mojang_tests.blood reads, and FILE.txt with the worlds that end with wrong light. `gen` makes chunks in the running world,
 * `load` reads them as from a disk; 1 or 2 behind it takes them in another order, 3 lets the engine drop layers before chunks that go together are saved.
 */
public final class Hist {
    static final int SIDE = 5, WIDE = 80;
    long s;
    long raw() { s += 0x9E3779B97F4A7C15L; long z = s; z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L; z = (z ^ z >>> 27) * 0x94D049BB133111EBL; return z ^ z >>> 31; }
    int pick(int low, int high) { return low + (int) Long.remainderUnsigned(raw(), high - low + 1); }
    boolean oneIn(int n) { return pick(1, n) == 1; }
    static final int[] DAMP = {0, 15, 0, 1, 1, 0, 15, 0, 0, 15, 0}, GLOW = {0, 0, 0, 0, 0, 14, 15, 0, 0, 0, 10}, HALF = {0, 0, 0, 0, 0, 0, 0, 1, 2, 0, 0};
    static BlockState[] K;

    final int minY, height, low, high, rows, order; final boolean sky, gen;
    final LevelHeightAccessor acc;
    final ProtoChunk[] chunks = new ProtoChunk[25];
    final byte[] blocks;               // y from one section under the world
    boolean[] in = new boolean[25], lit = new boolean[25];
    @SuppressWarnings("unchecked") final Map<Integer, DataLayer>[] saved = new Map[25];
    LevelLightEngine lv;

    Hist(int dim, boolean tall, boolean gen, int order) {
        this.gen = gen; this.order = order; sky = dim != 1;
        minY = tall ? -128 : dim == 0 ? -64 : 0; height = tall ? 640 : dim == 0 ? 384 : 256;
        low = minY; high = minY + height - 1; rows = height / 16 + 2; acc = LevelHeightAccessor.create(minY, height);
        blocks = new byte[rows * 16 * WIDE * WIDE];
        PalettedContainerFactory f = PalettedContainerFactory.create(RegistriesProbe.access());
        for (int i = 0; i < 25; i++) chunks[i] = new ProtoChunk(new ChunkPos(i / 5, i % 5), UpgradeData.EMPTY, acc, f, null);
    }
    int cell(int x, int y, int z) { return ((y - minY + 16) * WIDE + z) * WIDE + x; }
    void fill(int x0, int y0, int z0, int x1, int y1, int z1, int k) {
        for (int x = Math.max(x0, 0); x <= Math.min(x1, WIDE - 1); x++) for (int z = Math.max(z0, 0); z <= Math.min(z1, WIDE - 1); z++) for (int y = Math.max(y0, low); y <= Math.min(y1, high); y++) {
            int c = cell(x, y, z); if (blocks[c] == k) continue; blocks[c] = (byte) k;
            ProtoChunk p = chunks[(x >> 4) * 5 + (z >> 4)]; p.getSection(p.getSectionIndex(y)).setBlockState(x & 15, y & 15, z & 15, K[k], false);
        }
    }
    void ball(int x0, int y0, int z0, int rx, int ry, int rz, int k) {
        for (int x = x0 - rx; x <= x0 + rx; x++) for (int z = z0 - rz; z <= z0 + rz; z++) {
            double dx = (double) (x - x0) / rx, dz = (double) (z - z0) / rz, left = 1.0 - dx * dx - dz * dz;
            if (left < 0) continue;
            int up = (int) (Math.sqrt(left) * ry); fill(x, y0 - up, z, x, y0 + up, z, k);
        }
    }
    void land(int style) {
        int e = WIDE - 1;
        if (style <= 1) {
            int top = pick(40, 90); fill(0, low, 0, e, top, e, 1);
            for (int i = 0; i < (style == 0 ? 26 : 3); i++) {
                int a = style == 0 ? pick(2, 9) : pick(18, 34), b = style == 0 ? pick(2, 6) : pick(18, 42), c = style == 0 ? pick(2, 9) : pick(18, 34);
                int x = pick(0, e), y = pick(low + 8, top + 4), z = pick(0, e); ball(x, y, z, a, b, c, 0);
            }
            for (int i = 0; i < 3; i++) { int x = pick(0, e), z = pick(0, e), y = pick(low + 4, top), x1 = x + pick(0, 2), z1 = z + pick(0, 2); fill(x, y, z, x1, top, z1, 0); }
        } else if (style == 2) {
            int n = pick(2, 7);
            for (int i = 0; i < n; i++) { int x = pick(-10, e), y = pick(low + 20, high - 4), z = pick(-10, e), x1 = x + pick(6, 40), y1 = y + pick(0, 2), z1 = z + pick(6, 40); fill(x, y, z, x1, y1, z1, 1); }
        } else if (style == 3) {
            int n = pick(2, 5);
            for (int i = 0; i < n; i++) { int x = pick(0, e), y = pick(30, 90), z = pick(0, e), a = pick(8, 30), b = pick(3, 14), c = pick(8, 30); ball(x, y, z, a, b, c, 1); }
        } else {
            fill(0, low, 0, e, low + pick(10, 40), e, 1); fill(0, pick(90, 118), 0, e, 127, e, 1);
            for (int i = 0; i < 8; i++) { int x = pick(0, e), y = pick(4, 124), z = pick(0, e), a = pick(3, 14), b = pick(3, 9), c = pick(3, 14); ball(x, y, z, a, b, c, 0); }
        }
        int n = pick(0, 8);
        for (int i = 0; i < n; i++) { int x = pick(0, e), y = pick(low, high), z = pick(0, e); fill(x, y, z, x, y, z, 6); }
    }
    LevelLightEngine engine(boolean all) {
        BlockGetter level = new BlockGetter() {
            public BlockEntity getBlockEntity(BlockPos p) { return null; }
            public BlockState getBlockState(BlockPos p) { throw new IllegalStateException(); }
            public FluidState getFluidState(BlockPos p) { throw new IllegalStateException(); }
            public int getHeight() { return height; }
            public int getMinY() { return minY; }
        };
        return new LevelLightEngine(new LightChunkGetter() {
            public LightChunk getChunkForLighting(int x, int z) { return x < 0 || z < 0 || x >= SIDE || z >= SIDE || !(all || in[x * 5 + z]) ? null : chunks[x * 5 + z]; }
            public BlockGetter getLevel() { return level; }
        }, true, sky);
    }
    LightLayer[] kinds() { return sky ? new LightLayer[]{LightLayer.BLOCK, LightLayer.SKY} : new LightLayer[]{LightLayer.BLOCK}; }
    void sections(LevelLightEngine e, int i) {
        ProtoChunk c = chunks[i];
        for (int n = 0; n < c.getSectionsCount(); n++) if (!c.getSections()[n].hasOnlyAir()) e.updateSectionStatus(SectionPos.of(i / 5, acc.getSectionYFromSectionIndex(n), i % 5), false);
    }
    /** What SerializableChunkData.copyOf keeps. */
    Map<Integer, DataLayer> save(LevelLightEngine e, int i) {
        Map<Integer, DataLayer> m = new TreeMap<>();
        for (int y = (minY >> 4) - 1; y <= (high >> 4) + 1; y++) for (LightLayer l : kinds()) { DataLayer d = e.getLayerListener(l).getDataLayerData(SectionPos.of(i / 5, y, i % 5)); if (d != null && !d.isEmpty()) m.put(y * 2 + l.ordinal(), d.copy()); }
        return m;
    }
    /** ThreadedLevelLightEngine.updateChunkStatus. */
    void leave(int i) {
        if (order == 3) { lv.runLightUpdates(); if (lit[i]) saved[i] = save(lv, i); }
        ChunkPos p = new ChunkPos(i / 5, i % 5); in[i] = false;
        lv.retainData(p, false); lv.setLightEnabled(p, false);
        for (int y = (minY >> 4) - 1; y <= (high >> 4) + 1; y++) for (LightLayer l : LightLayer.values()) lv.queueSectionData(l, SectionPos.of(p, y), null);
        for (int y = minY >> 4; y <= high >> 4; y++) lv.updateSectionStatus(SectionPos.of(p, y), true);
    }
    /** Read from disk or made, then the step INITIALIZE_LIGHT. */
    void begin(int i) {
        ChunkPos p = new ChunkPos(i / 5, i % 5); in[i] = true;
        if (lit[i]) {
            if (!saved[i].isEmpty()) lv.retainData(p, true);
            for (var q : saved[i].entrySet()) lv.queueSectionData(LightLayer.values()[q.getKey() & 1], SectionPos.of(p, q.getKey() >> 1), q.getValue().copy());
        }
        chunks[i].initializeLightSources(); sections(lv, i);
        lv.runLightUpdates(); lv.setLightEnabled(p, lit[i]); lv.retainData(p, false);
    }
    /** A chunk becomes whole: those around it get as far as INITIALIZE_LIGHT, then the step LIGHT. */
    void come(int i) {
        int[] near = new int[9]; int n = 0;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) { int x = i / 5 + a, z = i % 5 + b; if (x >= 0 && z >= 0 && x < 5 && z < 5) near[n++] = x * 5 + z; }
        for (int k = 0; k < n; k++) { int j = near[order == 1 ? n - 1 - k : k]; if (!in[j]) begin(j); }
        if (!lit[i]) { lv.propagateLightSources(new ChunkPos(i / 5, i % 5)); lit[i] = true; }
        if (order == 2) lv.runLightUpdates();
    }
    void set(int x, int y, int z, int k) {
        int at = cell(x, y, z); if (blocks[at] == k) return; blocks[at] = (byte) k;
        ProtoChunk c = chunks[(x >> 4) * 5 + (z >> 4)]; LevelChunkSection sec = c.getSection(c.getSectionIndex(y));
        boolean was = sec.hasOnlyAir(); BlockState old = sec.setBlockState(x & 15, y & 15, z & 15, K[k]); BlockPos p = new BlockPos(x, y, z);
        if (was != sec.hasOnlyAir()) lv.updateSectionStatus(p, sec.hasOnlyAir());
        if (LightEngine.hasDifferentLightProperties(old, K[k])) { c.getSkyLightSources().update(c, x & 15, y, z & 15); lv.checkBlock(p); }
    }
    static boolean whole(boolean[] th, int x, int z) { for (int a = Math.max(x - 1, 0); a <= Math.min(x + 1, 4); a++) for (int b = Math.max(z - 1, 0); b <= Math.min(z + 1, 4); b++) if (!th[a * 5 + b]) return false; return true; }

    static boolean needed(boolean[] there, int i) { for (int j = 0; j < 25; j++) if (there[j] && Math.abs(i / 5 - j / 5) <= 1 && Math.abs(i % 5 - j % 5) <= 1) return true; return false; }
    void play(int style, long seed, boolean near8, boolean fresh) {
        s = seed * 7919 + style; land(style);
        if (fresh) for (int i = 0; i < 160; i++) {
            int x = pick(0, 4) * 16 + pick(-3, 2), y = pick(low, high), z = pick(0, WIDE - 1); boolean t = oneIn(2); int px = t ? x : z, pz = t ? z : x;
            fill(px, y, pz, px, y, pz, oneIn(2) ? 6 : 5);
        }
        if (!gen) {
            LevelLightEngine a = engine(true);
            for (int i = 0; i < 25; i++) { chunks[i].initializeLightSources(); sections(a, i); }
            for (int i = 0; i < 25; i++) a.propagateLightSources(new ChunkPos(i / 5, i % 5));
            a.runLightUpdates();
            for (int i = 0; i < 25; i++) { saved[i] = save(a, i); lit[i] = true; }
        }
        lv = engine(false);
        int[] border = {15, 16, 31, 32, 47, 48, 63, 64}; int[][] spots = new int[12][];
        for (int i = 0; i < 12; i++) { int x = border[pick(0, 7)], z = pick(0, WIDE - 1); if (oneIn(2)) { int y = pick(low + 2, high - 2); spots[i] = new int[]{x, y, z}; } else { int y = pick(low + 2, high - 2); spots[i] = new int[]{z, y, x}; } }
        boolean[] there = new boolean[25]; int turns = fresh ? 14 : 90;
        for (int turn = 0; turn < turns; turn++) {
            boolean last = turn == turns - 1;
            if (!last && turn > 0 && !fresh) {
                for (int i = 0; i < 25; i++) { int every = turn % 9 == 0 ? 1 : 4; if (there[i] && oneIn(near8 ? every * 3 : every)) there[i] = false; }
                // All that go in one tick are saved before the light engine, a thread of its own, hears of it; with order 3 it is faster than that.
                lv.runLightUpdates(); if (order != 3) for (int i = 0; i < 25; i++) if (in[i] && lit[i] && !needed(there, i)) saved[i] = save(lv, i);
                for (int i = 0; i < 25; i++) if (in[i]) {
                    boolean w = needed(there, i);
                    if (!w) leave(i);
                }
            }
            for (int j = 0; j < 25; j++) {
                int i = (j * 7 + turn * 3) % 25; if (there[i] || !(last || oneIn(fresh ? 6 : 2))) continue;
                come(i); there[i] = true; if (oneIn(3)) lv.runLightUpdates();
            }
            oneIn(2); lv.runLightUpdates();
            if (last) break;
            int n = pick(1, 5);
            for (int q = 0; q < n; q++) {
                int[] p = spots[pick(0, 11)]; int x = p[0], y = p[1], z = p[2];
                if (oneIn(3)) { x = pick(0, WIDE - 1); y = pick(low, high); z = pick(0, WIDE - 1); }
                int w = 0, h = 0, b = 0;
                switch (pick(0, 7)) { case 0 -> { w = pick(3, 20); b = pick(3, 20); } case 1 -> { h = pick(4, 30); b = pick(3, 9); } case 2 -> h = pick(10, 60); case 3 -> { w = pick(1, 4); h = pick(1, 4); b = pick(1, 4); } default -> { } }
                boolean small = w + h + b == 0; int what = small ? pick(0, 10) : oneIn(2) ? 0 : 1;
                if (small && oneIn(3)) what = 0;
                if (small && fresh && oneIn(2)) what = oneIn(2) ? 6 : 5;
                for (int px = x; px <= Math.min(x + w, WIDE - 1); px++) for (int pz = z; pz <= Math.min(z + b, WIDE - 1); pz++) for (int py = y; py <= Math.min(y + h, high); py++) { if (!there[(px >> 4) * 5 + (pz >> 4)] || near8 && !whole(there, px >> 4, pz >> 4)) continue; set(px, py, pz, what); }
                if (oneIn(2)) lv.runLightUpdates();
            }
            if (oneIn(2)) lv.runLightUpdates();
        }
        for (int i = 0; i < 3; i++) lv.runLightUpdates();
    }

    byte[][] value = new byte[2][]; boolean[][] kept = new boolean[2][];
    void read() {
        for (LightLayer layer : LightLayer.values()) {
            int k = layer == LightLayer.SKY ? 1 : 0; byte[] v = value[k] = new byte[blocks.length]; boolean[] kp = kept[k] = new boolean[rows * 25];
            if (k == 1 && !sky) continue;
            var l = lv.getLayerListener(layer); BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int r = 0; r < rows; r++) for (int cz = 0; cz < 5; cz++) for (int cx = 0; cx < 5; cx++) {
                DataLayer d = l.getDataLayerData(SectionPos.of(cx, (minY >> 4) - 1 + r, cz)); kp[(r * 5 + cz) * 5 + cx] = d != null;
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
                    v[((r * 16 + y) * WIDE + cz * 16 + z) * WIDE + cx * 16 + x] = (byte) (d != null ? d.get(x, y, z) : l.getLightValue(p.set(cx * 16 + x, (r - 1) * 16 + minY + y, cz * 16 + z)));
            }
        }
    }
    static final int[][] DS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    List<Long> wrong() {
        int tall = rows * 16; List<Long> out = new ArrayList<>(); int[] open = new int[WIDE * WIDE];
        for (int q = 0; q < open.length; q++) { int above = 0, o = tall; while (o > 0) { int b = blocks[(o - 1) * WIDE * WIDE + q]; if (DAMP[b] != 0 || HALF[above] == 1 || HALF[b] == 2) break; above = b; o--; } open[q] = o; }
        for (int sk = 0; sk < (sky ? 2 : 1); sk++) { byte[] v = value[sk]; boolean[] kp = kept[sk];
            for (int y = 0; y < tall; y++) for (int z = 0; z < WIDE; z++) for (int x = 0; x < WIDE; x++) {
                if (!kp[((y >> 4) * 5 + (z >> 4)) * 5 + (x >> 4)]) continue;
                int at = (y * WIDE + z) * WIDE + x, me = blocks[at], most = sk == 1 ? 0 : GLOW[me], sure = most;
                if (sk == 1 && y >= open[z * WIDE + x]) { most = 15; sure = 15; }
                int cost = Math.max(1, DAMP[me]);
                for (int[] d : DS) {
                    int a = x + d[0], b = y + d[1], c = z + d[2]; if (a < 0 || b < 0 || c < 0 || a >= WIDE || c >= WIDE || b >= tall) continue;
                    int th = (b * WIDE + c) * WIDE + a, w = v[th], from = HALF[blocks[th]], to = HALF[me], dy = -d[1];
                    boolean shut = dy > 0 ? from == 2 || to == 1 : dy < 0 ? from == 1 || to == 2 : from + to == 3;
                    if (w <= cost || w - cost <= sure || shut) continue;
                    if (w - cost > most) most = w - cost;
                    if (kp[((b >> 4) * 5 + (c >> 4)) * 5 + (a >> 4)]) sure = w - cost;
                }
                if (v[at] != most && v[at] != sure) out.add((long) at * 32 + sk * 16 + v[at]);
            }
        }
        return out;
    }
    /** Of one chunk, row by row, y outermost. */
    long hash(byte[] v, int i) {
        long h = 7;
        for (int y = 0; y < rows * 16; y++) for (int z = 0; z < 16; z++) { long r = 0; int at = (y * WIDE + (i % 5) * 16 + z) * WIDE + (i / 5) * 16; for (int x = 0; x < 16; x++) r |= (long) v[at + x] << (4 * x); h = (h ^ r) * 0x100000001b3L; h ^= h >>> 32; }
        return h;
    }
    /** OUT MODE(gen|load)[order] [full] dim,style,tall,near,fresh,from,count ... */
    public static void main(String[] args) throws Exception {
        PrintStream say = new PrintStream(args[0] + ".txt"); DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0] + ".bin")));
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState();
        K = new BlockState[]{Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.GLASS.defaultBlockState(), Blocks.WATER.defaultBlockState(), Blocks.OAK_LEAVES.defaultBlockState(), Blocks.TORCH.defaultBlockState(), Blocks.GLOWSTONE.defaultBlockState(), slab.setValue(SlabBlock.TYPE, SlabType.BOTTOM), slab.setValue(SlabBlock.TYPE, SlabType.TOP), Blocks.TINTED_GLASS.defaultBlockState(), Blocks.SOUL_TORCH.defaultBlockState()};
        boolean gen = args[1].startsWith("gen"); int order = args[1].matches(".*\\d") ? args[1].charAt(args[1].length() - 1) - '0' : 0; long t0 = System.nanoTime(); int played = 0, bad = 0;
        for (int i = 2; i < args.length; i++) {
            String[] a = args[i].split(","); int dim = Integer.parseInt(a[0]), style = Integer.parseInt(a[1]); boolean tall = a[2].equals("1"), near = a[3].equals("1"), fresh = a[4].equals("1"); long from = Long.parseLong(a[5]); int count = Integer.parseInt(a[6]);
            for (long seed = from; seed < from + count; seed++) {
                Hist h = new Hist(dim, tall, gen, order); h.play(style, seed, near, fresh); h.read(); List<Long> w = h.wrong(); played++; if (!w.isEmpty()) bad++;
                out.writeByte(dim); out.writeByte(style); out.writeByte((tall ? 1 : 0) + (near ? 2 : 0) + (fresh ? 4 : 0)); out.writeLong(seed);
                long b = 7; for (int c = 0; c < 25; c++) b = b * 31 + h.hash(h.blocks, c); out.writeLong(b);
                for (int k = 0; k < 2; k++) for (int c = 0; c < 25; c++) out.writeLong(h.hash(h.value[k], c));
                out.writeInt(w.size()); for (long c : w) out.writeLong(c);
                if (!w.isEmpty()) { long c = w.get(0); int n = (int) (c / 32); say.println(dim + "/" + style + "/" + seed + " tall " + tall + " near8 " + near + " fresh " + fresh + ": " + w.size() + " wrong, " + ((c & 16) != 0 ? "sky " : "block ") + n % 80 + " " + (n / 6400 - 16 + h.minY) + " " + n / 80 % 80 + " has " + c % 16); say.flush(); }
            }
        }
        out.close(); say.println("PLAYED " + played + " wrong " + bad + " in " + (System.nanoTime() - t0) / 1000000 + " ms"); say.close(); System.exit(0);
    }
}
