package mcexecfixtures;

import com.mojang.datafixers.util.Pair;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.flag.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.*;

/**
 * Stands in for what `place` and `locate` have done in a real world, for data packs, profilers and profiles: the answers are drawn
 * from a seed and written down like any other act. What is seen this way is the command, not the building or the search.
 */
public final class WorldRig {
    static Random draw = new Random(0);
    static boolean open;
    static CommandRig rig;
    static long seed;
    static StructureStart start;
    static Holder<?> building;
    static BoundingBox box;
    static boolean pieces;
    static int traces;
    // Whether a command is still running: its trace is written to the file only when it ends.
    static boolean running;
    static final java.util.Set<String> ended = new java.util.HashSet<>();

    static int near(int n) { return draw.nextInt(2 * n + 1) - n; }
    static String name(Holder<?> h) { return h.unwrapKey().map(k -> k.identifier().toString()).orElse("-"); }

    @SuppressWarnings("unchecked") public static Object answer(String name, Object self, Object[] a) {
        switch (name) {
            case "place": {
                String what = "-";
                for (var h : rig.access.lookupOrThrow(Registries.FEATURE).listElements().toList()) if (h.value() == self) what = name(h);
                boolean ok = draw.nextInt(3) > 0;
                Watch.act("feature\t" + what + "\t" + rig.dim((ServerLevel) a[0]) + "\t" + Watch.pos((BlockPos) a[3]), ok);
                return ok;
            }
            case "generateJigsaw": {
                boolean ok = draw.nextInt(3) > 0;
                Watch.act("jigsaw\t" + name((Holder<?>) a[1]) + "\t" + a[2] + "\t" + a[3] + "\t" + rig.dim((ServerLevel) a[0]) + "\t" + Watch.pos((BlockPos) a[4]), ok);
                return ok;
            }
            case "generate": {
                building = (Holder<?>) a[0];
                ChunkPos at = (ChunkPos) a[9];
                pieces = false;
                boolean ok = draw.nextInt(4) > 0;
                int x = at.getMinBlockX() + near(20), z = at.getMinBlockZ() + near(20);
                box = new BoundingBox(x, 0, z, x + draw.nextInt(60), 9, z + draw.nextInt(60));
                Watch.act("structure\t" + name(building) + "\t" + rig.dim((ServerLevel) a[10]) + "\t" + at.x() + "\t" + at.z(), ok ? new Text(box.minX() + "," + box.minZ() + "," + box.maxX() + "," + box.maxZ()) : null);
                return ok ? CommandRig.blank(StructureStart.class) : null;
            }
            case "getBoundingBox": return box;
            case "placeInChunk":
                if (!pieces) Watch.act("pieces", null);
                pieces = true;
                return null;
            case "start": return false;
            case "getFilenameFormattedDateTime": return "DATE" + traces++;
            case "createClimateSampler": return null;
            case "nonCriticalIoPool": return Watch.atOnce();
            case "createRandom": seed = (long) a[0]; return net.minecraft.util.RandomSource.create(1);
            case "get": {
                String id = a[0].toString();
                if (id.contains("bad")) { Watch.act("template\t" + id, null); return Optional.empty(); }
                var t = CommandRig.blank(net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.class);
                var size = new Vec3i(draw.nextInt(40), draw.nextInt(20), draw.nextInt(40));
                CommandRig.put(t.getClass(), "size", t, size);
                Watch.act("template\t" + id, new Text(size.getX() + "," + size.getY() + "," + size.getZ()));
                return Optional.of(t);
            }
            case "placeInWorld": {
                var s = (net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings) a[3];
                float whole = 1;
                for (var p : s.getProcessors()) whole = (float) Watch.get(p.getClass(), "integrity", p);
                boolean ok = draw.nextInt(4) > 0;
                Watch.act("puttemplate\t" + rig.dim((ServerLevel) a[0]) + "\t" + Watch.pos((BlockPos) a[1]) + "\t" + s.getRotation().ordinal() + "\t" + s.getMirror().ordinal() + "\t" + Watch.f(whole) + "\t" + seed + "\t" + (s.getKnownShape() ? 1 : 0) + "\t" + a[5], ok);
                return ok;
            }
            case "findNearestMapStructure": {
                HolderSet<?> of = (HolderSet<?>) a[1];
                String what = of.unwrapKey().map(k -> "#" + k.location()).orElseGet(() -> name(of.get(0)));
                return nearest("structure", (ServerLevel) a[0], (BlockPos) a[2], what, of.stream().toList());
            }
            case "findClosestWithType": {
                var r = (net.minecraft.commands.arguments.ResourceOrTagArgument.Result<?>) a[0];
                Pair<BlockPos, Holder<?>> p = nearest("poi", null, (BlockPos) a[1], r.asPrintable(), all(r));
                return p == null ? Optional.empty() : Optional.of(p.swap());
            }
            default: throw new IllegalStateException(name);
        }
    }
    static List<Holder<?>> all(net.minecraft.commands.arguments.ResourceOrTagArgument.Result<?> r) {
        return new ArrayList<>(r.unwrap().map(h -> List.of((Holder<?>) h), t -> List.<Holder<?>>copyOf(t.stream().toList())));
    }
    static ServerLevel asked;
    static Pair<BlockPos, Holder<?>> nearest(String kind, ServerLevel level, BlockPos from, String what, List<? extends Holder<?>> of) {
        Pair<BlockPos, Holder<?>> r = null;
        if (!of.isEmpty() && draw.nextInt(4) > 0) {
            int far = draw.nextInt(5) == 0 ? 30_000_000 : draw.nextInt(2) == 0 ? 2000 : 40;
            r = Pair.of(new BlockPos(near(far), near(60), near(far)), of.get(draw.nextInt(of.size())));
        }
        Watch.act("nearest\t" + kind + "\t" + (level == null ? asked == null ? "?" : rig.dim(asked) : rig.dim(level)) + "\t" + Watch.pos(from) + "\t" + what, r == null ? null : new Text(r.getFirst().getX() + "," + r.getFirst().getY() + "," + r.getFirst().getZ() + "," + name(r.getSecond())));
        return r;
    }
    /** An answer that is written as it is. */
    record Text(String of) {}

    // --- Data packs ---

    static List<Pack> packs = new ArrayList<>();
    static PackRepository repository;
    static List<String> disabled = new ArrayList<>();
    static Map<String, PackSource> SOURCES = Map.of("usual", PackSource.DEFAULT, "builtin", PackSource.BUILT_IN, "feature", PackSource.FEATURE, "world", PackSource.WORLD, "server", PackSource.SERVER);

    /** pack ID SOURCE FEATURES|- FIXED TOP TITLE DESCRIPTION */
    static void pack(String[] w) {
        FeatureFlagSet needs = FeatureFlagSet.of();
        if (!w[3].equals("-")) needs = FeatureFlags.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, com.google.gson.JsonParser.parseString("[\"" + w[3].replace(",", "\",\"") + "\"]")).getOrThrow();
        packs.add(new Pack(new PackLocationInfo(w[1].replace("_SP_", " "), Component.literal(w[6]), SOURCES.get(w[2]), Optional.empty()), null,
            new Pack.Metadata(Component.literal(w[7]), PackCompatibility.COMPATIBLE, needs, List.of()), new PackSelectionConfig(false, w[5].equals("1") ? Pack.Position.TOP : Pack.Position.BOTTOM, w[4].equals("1"))));
    }
    static void reset(CommandRig r, long s) {
        rig = r;
        open = false;
        draw = new Random(s);
        packs = new ArrayList<>();
        disabled = new ArrayList<>();
        repository = new PackRepository(put -> packs.forEach(put));
        profiling = metrics = false;
        traces = 0;
        ended.clear();
    }
    static void state(java.util.function.BiConsumer<String, String> put) {
        if (!open) return;
        for (Pack p : packs) {
            var c = p.selectionConfig();
            String from = SOURCES.entrySet().stream().filter(e -> e.getValue() == p.getPackSource()).findFirst().get().getKey();
            put.accept("q\t" + Watch.esc(p.getId()), from + "\t" + String.join(",", FeatureFlags.REGISTRY.toNames(p.getRequestedFeatures()).stream().map(Object::toString).toList()) + "\t" + (c.fixedPosition() ? 1 : 0) + "\t" + (c.defaultPosition() == Pack.Position.TOP ? 1 : 0) + "\t" + Watch.text(p.getTitle()) + "\t" + Watch.text(p.getDescription()));
        }
        put.accept("p", String.join(",", repository.getAvailableIds()) + "\t" + String.join(",", repository.getSelectedPacks().stream().map(Pack::getId).toList()) + "\t" + String.join(",", disabled) + "\t" + String.join(",", FeatureFlags.REGISTRY.toNames(rig.server.overworld().enabledFeatures()).stream().map(Object::toString).toList()));
        var made = rig.files.resolve("datapacks").toFile().listFiles();
        if (made != null) for (var f : made) {
            try { put.accept("m\t" + Watch.esc(f.getName()), new java.io.File(f, "data").isDirectory() + "\t" + Watch.esc(java.nio.file.Files.readString(f.toPath().resolve("pack.mcmeta")))); }
            catch (java.io.IOException e) { put.accept("m\t" + Watch.esc(f.getName()), "-"); }
        }
        var traced = rig.files.resolve("debug").toFile().listFiles();
        if (traced != null) for (var f : traced) {
            if (!running) ended.add(f.getName());
            if (!ended.contains(f.getName())) continue;
            try { put.accept("t\t" + f.getName(), Watch.esc(java.nio.file.Files.readString(f.toPath()))); }
            catch (java.io.IOException e) { throw new IllegalStateException(e); }
        }
        for (var e : rig.all) if (e instanceof net.minecraft.world.entity.Avatar a)
            put.accept("f\t" + Watch.who(e), Watch.nbt(net.minecraft.world.item.component.ResolvableProfile.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, a.getProfile()).getOrThrow()));
    }

    // --- Profilers and profiles ---

    static boolean profiling, metrics;
    static java.util.function.Consumer<net.minecraft.util.profiling.ProfileResults> told;
    static net.minecraft.util.profiling.ProfileResults results(String of) {
        long nanos = 1 + (long) (draw.nextDouble() * (draw.nextBoolean() ? 9e9 : 9e11));
        int ticks = draw.nextInt(20000);
        Watch.act(of, new Text(nanos + "," + ticks));
        return (net.minecraft.util.profiling.ProfileResults) java.lang.reflect.Proxy.newProxyInstance(WorldRig.class.getClassLoader(), new Class<?>[] {net.minecraft.util.profiling.ProfileResults.class}, (p, m, a) -> switch (m.getName()) {
            case "getNanoDuration", "getEndTimeNano" -> nanos;
            case "getTickDuration", "getEndTimeTicks" -> ticks;
            case "getStartTimeNano" -> 0L;
            case "getStartTimeTicks" -> 0;
            default -> null;
        });
    }
    static final net.minecraft.server.players.ProfileResolver PROFILES = new net.minecraft.server.players.ProfileResolver() {
        Optional<com.mojang.authlib.GameProfile> find(String ask, UUID id, String name) {
            com.mojang.authlib.GameProfile p = null;
            if (draw.nextInt(3) > 0) {
                var m = com.google.common.collect.ImmutableMultimap.<String, com.mojang.authlib.properties.Property>builder();
                if (draw.nextBoolean()) m.put("textures", draw.nextBoolean() ? new com.mojang.authlib.properties.Property("textures", "ab+/=", "sig") : new com.mojang.authlib.properties.Property("textures", "x"));
                p = new com.mojang.authlib.GameProfile(id, name, new com.mojang.authlib.properties.PropertyMap(m.build()));
            }
            Watch.act("profile\t" + ask, p == null ? null : new Text(Watch.nbt(net.minecraft.world.item.component.ResolvableProfile.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, net.minecraft.world.item.component.ResolvableProfile.createResolved(p)).getOrThrow())));
            return Optional.ofNullable(p);
        }
        @Override public Optional<com.mojang.authlib.GameProfile> fetchByName(String n) { return find("name\t" + Watch.esc(n), new UUID(5, n.hashCode()), n.length() > 16 || n.contains(" ") ? "Long" : n); }
        @Override public Optional<com.mojang.authlib.GameProfile> fetchById(UUID u) { return find("id\t" + u, u, "Found"); }
    };
}
