// Writes what lies in the chunks before a feature is placed, for each recorded `features` case without structures:
// the terrain Calcite's vanilla adapter (MIT) makes, with its biomes by block. It calls the classes in Mojang's jar
// and starts no server. See fixtures.mjs, which runs it.
package calcite.rig.vanilla;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

public final class PreState {
    static void varint(DataOutputStream out, int v) throws Exception {
        while ((v & ~127) != 0) {
            out.writeByte(v & 127 | 128);
            v >>>= 7;
        }
        out.writeByte(v);
    }

    /** One chunk: its blocks as runs, y, then z, then x fastest, its marks, and its biomes as runs. */
    static void chunk(ProtoChunk chunk, DataOutputStream out, Map<String, Integer> names) throws Exception {
        int last = -1;
        int run = 0;
        for (LevelChunkSection s : chunk.getSections()) {
            for (int i = 0; i < 4096; i++) {
                int state = Block.getId(s.getBlockState(i & 15, i >> 8, i >> 4 & 15));
                if (state != last) {
                    if (run > 0) {
                        varint(out, last);
                        varint(out, run);
                    }
                    last = state;
                    run = 0;
                }
                run++;
            }
        }
        varint(out, last);
        varint(out, run);
        for (var list : chunk.getPostProcessing()) {
            varint(out, list == null ? 0 : list.size());
            for (int i = 0; list != null && i < list.size(); i++) {
                varint(out, list.getShort(i) & 0xffff);
            }
        }
        last = -1;
        run = 0;
        for (LevelChunkSection s : chunk.getSections()) {
            for (int i = 0; i < 4096; i++) {
                Holder<Biome> b = s.getBiome(i & 15, i >> 8, i >> 4 & 15);
                int id = names.computeIfAbsent(b.unwrapKey().orElseThrow().identifier().toString(), k -> names.size());
                if (id != last) {
                    if (run > 0) {
                        varint(out, last);
                        varint(out, run);
                    }
                    last = id;
                    run = 0;
                }
                run++;
            }
        }
        varint(out, last);
        varint(out, run);
    }

    @SuppressWarnings("unchecked")
    static void one(JsonObject row, Path dir, Method terrain) throws Exception {
        JsonObject input = row.getAsJsonObject("input");
        RegistryAccess.Frozen access = RegistriesProbe.access();
        long seed = Long.parseLong(input.get("seed").getAsString());
        Holder<NoiseGeneratorSettings> settings = access.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse(input.get("settings").getAsString())));
        JsonArray level = input.getAsJsonArray("level");
        LevelHeightAccessor heights = LevelHeightAccessor.create(level.get(0).getAsInt(), level.get(1).getAsInt());
        BiomeSource source = BiomeSource.CODEC.parse(access.createSerializationContext(JsonOps.INSTANCE), input.get("source")).getOrThrow();
        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(source, settings);
        PalettedContainerFactory containers = PalettedContainerFactory.create(access);
        RandomState state = RandomState.createForTesting(access.lookupOrThrow(Registries.NOISE), seed, settings.value());
        Map<String, Integer> names = new HashMap<>();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        for (var e : input.getAsJsonArray("ops")) {
            JsonArray op = e.getAsJsonArray();
            int cx = op.get(1).getAsInt();
            int cz = op.get(2).getAsInt();
            var chunks = (Map<Long, ProtoChunk>) terrain.invoke(
                    null, generator, settings.value(), state, source, heights, containers, cx, cz, new HashMap<>(), null);
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    chunk(chunks.get(ChunkPos.pack(cx + dx, cz + dz)), out, names);
                }
            }
        }
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        DataOutputStream head = new DataOutputStream(all);
        varint(head, names.size());
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(names.entrySet());
        sorted.sort(Map.Entry.comparingByValue());
        for (var n : sorted) {
            byte[] b = n.getKey().getBytes("UTF-8");
            varint(head, b.length);
            head.write(b);
        }
        bytes.writeTo(all);
        Files.write(dir.resolve(row.get("id").getAsString() + ".pre"), all.toByteArray());
    }

    public static void main(String[] args) throws Exception {
        List<JsonObject> rows = new ArrayList<>();
        try (BufferedReader in = Files.newBufferedReader(Path.of(args[0]))) {
            for (String line; (line = in.readLine()) != null; ) {
                rows.add(JsonParser.parseString(line).getAsJsonObject());
            }
        }
        Path dir = Path.of(args[1]);
        Files.createDirectories(dir);
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        RegistriesProbe.access();
        Method terrain = null;
        for (Method m : FeaturesProbe.class.getDeclaredMethods()) {
            if (m.getName().equals("terrain")) {
                terrain = m;
            }
        }
        terrain.setAccessible(true);
        Method found = terrain;
        AtomicInteger next = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();
        Thread[] workers = new Thread[Integer.getInteger("threads", 2)];
        for (int w = 0; w < workers.length; w++) {
            workers[w] = new Thread(() -> {
                for (int i; (i = next.getAndIncrement()) < rows.size(); ) {
                    JsonObject row = rows.get(i);
                    if (Files.exists(dir.resolve(row.get("id").getAsString() + ".pre"))) {
                        continue;
                    }
                    // A parameter list's search starts from the thread's last result, so each case has its own.
                    Thread t = new Thread(null, () -> {
                        try {
                            one(row, dir, found);
                        } catch (Throwable e) {
                            failed.incrementAndGet();
                            System.err.println(row.get("id") + ": " + (e.getCause() == null ? e : e.getCause()));
                        }
                    }, "case", 64 << 20);
                    t.start();
                    try {
                        t.join();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            });
            workers[w].start();
        }
        for (Thread w : workers) {
            w.join();
        }
        System.err.println("failed " + failed.get());
        System.exit(failed.get() == 0 ? 0 : 1);
    }
}
