// Has vanilla's own classes load what a played world holds, thing by thing, and write it again: entities with their riders, block
// entities, players, saved data and level.dat. Prints what vanilla refuses, loses, changes or fills in, by kind, with one example each.
// Never starts a server: the level is mctile's TickLevel, which has none. See played.sh.
import com.mojang.serialization.Dynamic;
import java.io.DataInputStream;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.util.ProblemReporter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.storage.*;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.world.level.storage.*;

final class VanillaPlayed {
    /** What was found, with how often and the first example. */
    static final TreeMap<String, String> first = new TreeMap<>();
    static final TreeMap<String, Integer> count = new TreeMap<>();
    static final TreeMap<String, Integer> seen = new TreeMap<>();

    static void bad(String what, String example) {
        first.putIfAbsent(what, example.length() > 3000 ? example.substring(0, 3000) : example);
        count.merge(what, 1, Integer::sum);
    }

    /** What mobs ask of their level while they are loaded, and TickLevel has no answer for. */
    static class Played extends TickLevel {
        net.minecraft.world.attribute.EnvironmentAttributeSystem attributes;
        net.minecraft.world.entity.raid.Raids raids = null;
        @Override public net.minecraft.world.entity.raid.Raids getRaids() { return raids; }
        @Override public int getSeaLevel() { return 63; }
        /** Whom somebody is angry at is looked for when they are loaded; nobody is here. */
        @Override public Entity getEntity(UUID id) { return null; }
        @Override public Entity getEntityInAnyDimension(UUID id) { return null; }
        @Override public net.minecraft.world.attribute.EnvironmentAttributeSystem environmentAttributes() { return attributes; }
        @Override public void broadcastEntityEvent(Entity entity, byte event) { }
    }

    /** What a player asks of its server while it is made and loaded. */
    static class Host extends net.minecraft.server.dedicated.DedicatedServer {
        Host() { super(null, null, null, null, null, null, null, null, null, null); }
        @Override public net.minecraft.server.network.TextFilter createTextFilterForPlayer(ServerPlayer p) { return net.minecraft.server.network.TextFilter.DUMMY; }
        @Override public net.minecraft.server.level.ServerPlayerGameMode createGameModeForPlayer(ServerPlayer p) { return new net.minecraft.server.level.ServerPlayerGameMode(p); }
        @Override public GameType getForcedGameType() { return null; }
        @Override public GameType getDefaultGameType() { return GameType.SURVIVAL; }
        @Override public net.minecraft.world.item.crafting.RecipeManager getRecipeManager() { return Vanilla.recipes; }
        @Override public net.minecraft.server.dedicated.DedicatedPlayerList getPlayerList() { return TickLevel.make(Players.class); }
    }

    static class Players extends net.minecraft.server.dedicated.DedicatedPlayerList {
        Players() { super(null, null, null); }
        @Override public net.minecraft.stats.ServerStatsCounter getPlayerStats(net.minecraft.world.entity.player.Player p) { return null; }
        @Override public net.minecraft.server.PlayerAdvancements getPlayerAdvancements(ServerPlayer p) { return null; }
    }

    static void player(TickLevel level, String file, CompoundTag tag) {
        seen.merge("player", 1, Integer::sum);
        ProblemReporter.Collector in = reporter(), out = reporter();
        try {
            ServerPlayer p = new ServerPlayer(TickLevel.make(Host.class), level, new com.mojang.authlib.GameProfile(UUID.fromString(file.replace(".dat", "")), "Player"), net.minecraft.server.level.ClientInformation.createDefault());
            CompoundTag mine = tag.copy();
            // These join the world on their own, after the player.
            mine.getCompound("RootVehicle").ifPresent(v -> {
                if (!v.contains("Attach")) bad("player.RootVehicle: no Attach", v.toString());
                entity(level, v.getCompoundOrEmpty("Entity"), "player's vehicle ");
            });
            mine.remove("RootVehicle");
            for (Tag t : mine.getListOrEmpty("ender_pearls")) {
                CompoundTag pearl = ((CompoundTag) t).copy();
                if (!pearl.contains("ender_pearl_dimension")) bad("player.ender_pearls: no dimension", pearl.toString());
                pearl.remove("ender_pearl_dimension");
                entity(level, pearl, "player's ");
            }
            mine.remove("ender_pearls");
            // The level here is always the overworld.
            String dimension = mine.getStringOr("Dimension", "");
            if (!List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end").contains(dimension)) bad("player.Dimension: unknown", dimension);
            mine.putString("Dimension", "minecraft:overworld");
            p.load(TagValueInput.create(in, Vanilla.access, mine));
            told("player", in);
            TagValueOutput output = TagValueOutput.createWithContext(out, Vanilla.access);
            p.saveWithoutId(output);
            told("player", out);
            compare("player", "", mine, output.buildResult());
        } catch (Throwable t) {
            StackTraceElement[] s = t.getStackTrace();
            bad("player: " + t, s.length > 2 ? s[0] + " " + s[1] + " " + s[2] : "");
        }
    }

    static ProblemReporter.Collector reporter() { return new ProblemReporter.Collector(); }

    static void told(String kind, ProblemReporter.Collector r) {
        String text = r.getReport().trim();
        if (!text.isEmpty()) bad(kind + ": vanilla complains", text.replace('\n', ' '));
    }

    /** Lists whose order says nothing are compared sorted; the numbers in a path are left out. */
    static void compare(String kind, String path, Tag ours, Tag theirs) {
        if (Objects.equals(ours, theirs)) return;
        // Vanilla turns angles into one circle when it loads them.
        if (path.endsWith(".Rotation[]") && ours instanceof FloatTag a && theirs instanceof FloatTag b && Math.abs(Math.IEEEremainder(a.floatValue() - b.floatValue(), 360)) < 1e-3) return;
        // Stopwatches run on while they are read.
        if (path.startsWith(".stopwatches.") && ours instanceof LongTag a && theirs instanceof LongTag b && b.longValue() >= a.longValue() && b.longValue() - a.longValue() < 60000) return;
        if (ours instanceof CompoundTag a && theirs instanceof CompoundTag b) {
            for (String k : a.keySet()) {
                // Vanilla sets it whenever it loads a villager that has data, and so changes its own files too.
                // Only counted in water, and there is none here.
                if (k.equals("InWaterTime") && b.getIntOr(k, 0) == -1) continue;
                // Pillagers take things once they have been loaded, not before.
                if (kind.equals("entity pillager") && k.equals("CanPickUpLoot") && b.getBooleanOr(k, false)) continue;
                // A player's first visit saves 0, and vanilla draws one whenever it loads a 0.
                if (kind.equals("player") && k.equals("XpSeed") && a.getIntOr(k, 1) == 0 && b.contains(k)) continue;
                if (k.equals("VillagerDataFinalized") && a.contains("VillagerData") && b.getBooleanOr(k, false)) continue;
                String p = path + "." + (k.contains(":") ? "*" : k);
                if (!b.contains(k)) bad(kind + p + ": lost", k + " = " + a.get(k)); else compare(kind, p, a.get(k), b.get(k));
            }
            for (String k : b.keySet()) if (!a.contains(k)) bad(kind + path + "." + (k.contains(":") ? "*" : k) + ": filled in", k + " = " + b.get(k));
            return;
        }
        if (ours instanceof ListTag a && theirs instanceof ListTag b) {
            if (path.endsWith(".attributes")) {
                // By their ids. Loading a zombie looks at its speed, which vanilla then writes too, with the kind's own base and nothing else.
                Map<String, Tag> x = new TreeMap<>(), y = new TreeMap<>();
                for (Tag t : a) x.put(((CompoundTag) t).getStringOr("id", "?"), t);
                for (Tag t : b) y.put(((CompoundTag) t).getStringOr("id", "?"), t);
                for (var e : x.entrySet()) if (y.containsKey(e.getKey())) compare(kind, path + "[]", e.getValue(), y.get(e.getKey())); else bad(kind + path + ": lost", e.getValue().toString());
                for (var e : y.entrySet()) if (!x.containsKey(e.getKey()) && (e.getValue().toString().contains("modifiers") || !e.getKey().equals("minecraft:movement_speed"))) bad(kind + path + ": filled in", e.getValue().toString());
                return;
            }
            if (a.size() == b.size()) {
                List<Tag> x = new ArrayList<>(a), y = new ArrayList<>(b);
                x.sort(Comparator.comparing(Tag::toString));
                y.sort(Comparator.comparing(Tag::toString));
                if (x.equals(y)) return;
                for (int i = 0; i < a.size(); i++) compare(kind, path + "[]", a.get(i), b.get(i));
                return;
            }
        }
        bad(kind + path + ": changed", ours + " -> " + theirs);
    }

    static CompoundTag read(RegionFile r, int x, int z) throws Exception {
        try (DataInputStream in = r.getChunkDataInputStream(new ChunkPos(x, z))) { return in == null ? null : NbtIo.read(in); }
    }

    static void entity(TickLevel level, CompoundTag tag, String where) {
        String kind = where + "entity " + tag.getStringOr("id", "?").replace("minecraft:", "");
        seen.merge(kind, 1, Integer::sum);
        ProblemReporter.Collector in = reporter(), out = reporter();
        try {
            Entity e = EntityType.loadEntityRecursive(TagValueInput.create(in, Vanilla.access, tag), level, EntitySpawnReason.LOAD, x -> x);
            told(kind, in);
            if (e == null) { bad(kind + ": refused", tag.toString()); return; }
            TagValueOutput output = TagValueOutput.createWithContext(out, Vanilla.access);
            if (!e.save(output)) { bad(kind + ": not saved again", tag.toString()); return; }
            told(kind, out);
            compare(kind, "", tag, output.buildResult());
        } catch (Throwable t) {
            StackTraceElement[] s = t.getStackTrace();
            bad(kind + ": " + t, s.length > 1 ? s[0] + " " + s[1] : "");
        }
    }

    static void blockEntity(BlockState state, BlockPos pos, CompoundTag tag, boolean finished) {
        String kind = "block entity " + tag.getStringOr("id", "?").replace("minecraft:", "");
        seen.merge(kind, 1, Integer::sum);
        if (kind.equals("block entity DUMMY")) {
            // Vanilla's own form in a chunk that isn't finished, or where nobody has touched it since: LevelChunk makes a new one from the block.
            if ((!finished || tag.getBooleanOr("keepPacked", false)) && state.hasBlockEntity()) return;
            bad(kind + (finished ? ": in a finished chunk" : ": no block for it"), state + " " + tag);
            return;
        }
        try {
            BlockEntity b = BlockEntity.loadStatic(pos, state, tag, Vanilla.access);
            if (b == null) { bad(kind + ": refused", state + " " + tag); return; }
            CompoundTag back = b.saveWithFullMetadata(Vanilla.access);
            CompoundTag mine = tag.copy();
            // Only says that the block entity isn't loaded yet.
            mine.remove("keepPacked");
            compare(kind, "", mine, back);
        } catch (Throwable t) {
            StackTraceElement[] s = t.getStackTrace();
            bad(kind + ": " + t, s.length > 1 ? s[0] + " " + s[1] : "");
        }
    }

    static List<SavedDataType<?>> types() throws Exception {
        List<SavedDataType<?>> out = new ArrayList<>();
        for (Class<?> c : List.of(net.minecraft.world.RandomSequences.class, net.minecraft.world.Stopwatches.class, net.minecraft.world.level.levelgen.WorldGenSettings.class,
            TicketStorage.class, net.minecraft.world.level.timers.TimerQueue.class, net.minecraft.world.level.border.WorldBorder.class,
            net.minecraft.world.level.dimension.end.EnderDragonFight.class, net.minecraft.world.level.gamerules.GameRuleMap.class, WeatherData.class,
            net.minecraft.world.level.saveddata.maps.MapIndex.class, WanderingTraderData.class, net.minecraft.world.clock.ServerClockManager.class,
            net.minecraft.world.scores.ScoreboardSaveData.class, net.minecraft.world.entity.raid.Raids.class, net.minecraft.server.bossevents.CustomBossEvents.class))
            out.add((SavedDataType<?>) c.getField("TYPE").get(null));
        return out;
    }

    static SavedDataType<?> storage(String namespace) throws Exception {
        for (Class<?> c : CommandStorage.class.getDeclaredClasses()) if (c.getSimpleName().equals("Container")) {
            var m = c.getDeclaredMethod("type", String.class);
            m.setAccessible(true);
            return (SavedDataType<?>) m.invoke(null, namespace);
        }
        throw new IllegalStateException("no container");
    }

    static <T extends SavedData> void data(SavedDataType<T> type, String name, CompoundTag file) {
        String kind = "data " + name;
        seen.merge(kind, 1, Integer::sum);
        // So that the report shows whether there was any.
        if (name.equals("minecraft:raids")) seen.merge("raid", file.getCompoundOrEmpty("data").getListOrEmpty("raids").size(), Integer::sum);
        if (file.getIntOr("DataVersion", 0) != net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version()) bad(kind + ": another version", file.toString());
        var ops = Vanilla.access.createSerializationContext(NbtOps.INSTANCE);
        Tag ours = file.get("data");
        if (ours == null) { bad(kind + ": no data", file.toString()); return; }
        if (name.equals("minecraft:world_clocks")) {
            // The manager writes the clocks of its server, and there is none.
            var codec = net.minecraft.world.clock.PackedClockStates.CODEC;
            var clocks = codec.parse(ops, ours);
            clocks.error().ifPresent(e -> bad(kind + ": vanilla complains", e.message()));
            clocks.result().ifPresent(c -> compare(kind, "", ours, codec.encodeStart(ops, c).getOrThrow()));
            return;
        }
        var read = type.codec().parse(ops, ours);
        read.error().ifPresent(e -> bad(kind + ": vanilla complains", e.message()));
        if (read.result().isEmpty()) return;
        // A level gives its border the settings of the file when it starts.
        if (read.result().get() instanceof net.minecraft.world.level.border.WorldBorder border) border.applyInitialSettings(1000);
        var back = type.codec().encodeStart(ops, read.result().get());
        back.error().ifPresent(e -> bad(kind + ": can't be written again", e.message()));
        back.result().ifPresent(b -> compare(kind, "", ours, b));
    }

    static List<Path> files(Path top, String ending) throws Exception {
        try (var all = Files.walk(top)) { return all.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(ending)).sorted().toList(); }
    }

    public static void main(String[] args) throws Exception {
        Vanilla.load();
        Played level = TickLevel.create(Played.class, 1, 1000);
        // Constants: no time of day and no weather, so no level is needed to work them out.
        level.attributes = net.minecraft.world.attribute.EnvironmentAttributeSystem.builder().build();
        PalettedContainerFactory containers = PalettedContainerFactory.create(Vanilla.access);
        Path world = Path.of(args[0]);
        // Raiders look for their raid when they are loaded. Raids are in the overworld here.
        Path raids = world.resolve("dimensions/minecraft/overworld/data/minecraft/raids.dat");
        level.raids = Files.exists(raids)
            ? net.minecraft.world.entity.raid.Raids.TYPE.codec().parse(Vanilla.access.createSerializationContext(NbtOps.INSTANCE), NbtIo.readCompressed(raids, NbtAccounter.unlimitedHeap()).get("data")).getOrThrow()
            : new net.minecraft.world.entity.raid.Raids();
        List<SavedDataType<?>> types = types();
        for (Path file : files(world, ".mca")) {
            String folder = file.getParent().getFileName().toString();
            if (folder.equals("poi")) continue; // VanillaReads has them.
            String[] n = file.getFileName().toString().split("\\.");
            int rx = Integer.parseInt(n[1]), rz = Integer.parseInt(n[2]);
            LevelHeightAccessor height = file.toString().contains("overworld") ? LevelHeightAccessor.create(-64, 384) : LevelHeightAccessor.create(0, 256);
            try (RegionFile r = new RegionFile(new RegionStorageInfo("w", Level.OVERWORLD, "chunk"), file, file.getParent(), false)) {
                for (int z = rz * 32; z < rz * 32 + 32; z++) for (int x = rx * 32; x < rx * 32 + 32; x++) {
                    CompoundTag tag = read(r, x, z);
                    if (tag == null) continue;
                    if (folder.equals("entities")) {
                        for (Tag e : tag.getListOrEmpty("Entities")) entity(level, (CompoundTag) e, "");
                        continue;
                    }
                    seen.merge("chunk " + tag.getStringOr("status", "?"), 1, Integer::sum);
                    ListTag list = tag.getListOrEmpty("block_entities");
                    for (Tag e : tag.getListOrEmpty("entities")) entity(level, (CompoundTag) e, "unfinished chunk's ");
                    SerializableChunkData chunk = SerializableChunkData.parse(height, containers, tag);
                    if (chunk == null) { bad("chunk: refused", tag.getStringOr("status", "no status")); continue; }
                    compare("chunk", "", tag, chunk.write());
                    if (list.isEmpty()) continue;
                    Map<Integer, SerializableChunkData.SectionData> sections = new HashMap<>();
                    for (var s : chunk.sectionData()) sections.put(s.y(), s);
                    for (Tag t : list) {
                        CompoundTag b = (CompoundTag) t;
                        BlockPos pos = new BlockPos(b.getIntOr("x", 0), b.getIntOr("y", 0), b.getIntOr("z", 0));
                        var s = sections.get(SectionPos.blockToSectionCoord(pos.getY()));
                        if (s == null || s.chunkSection() == null) { bad("block entity where no section is", b.toString()); continue; }
                        blockEntity(s.chunkSection().getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15), pos, b, tag.getStringOr("status", "").equals("minecraft:full"));
                    }
                }
            }
        }
        for (Path file : files(world, ".dat")) {
            String at = world.relativize(file).toString();
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            if (at.startsWith("players/data/")) player(level, file.getFileName().toString(), tag);
            else if (at.contains("/data/") || at.startsWith("data/")) {
                int i = at.lastIndexOf("data/");
                String id = at.substring(i + 5).replaceFirst("/", ":").replace(".dat", "");
                boolean known = false;
                for (SavedDataType<?> t : types) if (t.id().toString().equals(id)) { data(t, id, tag); known = true; }
                if (id.startsWith("minecraft:maps/") && !known) {
                    try { data(net.minecraft.world.level.saveddata.maps.MapItemSavedData.type(new net.minecraft.world.level.saveddata.maps.MapId(Integer.parseInt(id.replaceAll("\\D", "")))), "map", tag); known = true; } catch (NumberFormatException e) { known = false; }
                }
                if (id.endsWith(":command_storage")) { data(storage(id.split(":")[0]), "command storage", tag); known = true; }
                if (!known) bad("data vanilla has no such file for", at);
            } else if (at.equals("level.dat")) level(tag.getCompoundOrEmpty("Data"));
        }
        StringBuilder text = new StringBuilder();
        int things = 0;
        for (int c : seen.values()) things += c;
        for (var e : first.entrySet()) text.append(count.get(e.getKey())).append(" x ").append(e.getKey()).append("  e.g. ").append(e.getValue()).append('\n');
        text.append("read: ").append(seen).append('\n').append(things).append(" things of ").append(seen.size()).append(" kinds, ").append(first.size()).append(" differences\n");
        Files.writeString(Path.of(args[1]), text);
        System.exit(first.isEmpty() ? 0 : 1);
    }

    static void level(CompoundTag tag) {
        seen.merge("level.dat", 1, Integer::sum);
        try {
            var ops = Vanilla.access.createSerializationContext(NbtOps.INSTANCE);
            Dynamic<Tag> in = new Dynamic<>(ops, tag);
            // A server gives it the packs it found in the same tag.
            LevelSettings settings = LevelSettings.parse(in, WorldDataConfiguration.CODEC.parse(in).getOrThrow());
            PrimaryLevelData data = PrimaryLevelData.parse(in, settings, PrimaryLevelData.SpecialWorldProperty.NONE, com.mojang.serialization.Lifecycle.stable());
            CompoundTag back = data.createTag(null);
            CompoundTag mine = tag.copy();
            // When it was saved.
            mine.remove("LastPlayed");
            back.remove("LastPlayed");
            compare("level.dat", "", mine, back);
        } catch (Throwable t) {
            bad("level.dat: " + t, Arrays.toString(Arrays.copyOf(t.getStackTrace(), 3)));
        }
    }
}
