// Records what vanilla's own SavedDataStorage does with files of every saved data type:
//   saved_data.tsv  id, file (gzipped, hex), what it logged (level and message, hex; `,` between),
//                   then `none` or what it saves again (gzipped, hex)
//   saved_defaults.tsv  id, what vanilla saves where there was no file (gzipped, hex)
//   game_rules.tsv  name, `bool` or `int`, default, least, most
// Run it with fixtures/run.sh saved. Nothing starts a server.
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import java.util.zip.GZIPOutputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.bossevents.CustomBossEvents;
import net.minecraft.util.Util;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.*;
import net.minecraft.world.clock.*;
import net.minecraft.world.entity.raid.Raids;
import net.minecraft.world.level.TicketStorage;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.world.level.saveddata.maps.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.timers.TimerQueue;
import net.minecraft.world.scores.ScoreboardSaveData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.*;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

public class SavedDataFixture {
    static final HexFormat HEX = HexFormat.of();
    static final Random R = new Random(2641);
    static final String UUID1 = "[I;1,-2,3,-4]", UUID2 = "[I;305419896,-19088744,7,1985229328]";

    record Kind(SavedDataType<?> type, Function<Object, Object> packed, Codec<?> codec, int depth, String... samples) {
        Kind(SavedDataType<?> type, int depth, String... samples) { this(type, x -> x, type.codec(), depth, samples); }
    }

    static final List<LogEvent> LOGGED = new ArrayList<>();

    static Object field(Object of, String name) {
        try {
            Field f = of.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(of);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    @SuppressWarnings("unchecked")
    static SavedDataType<?> container(String namespace) throws Exception {
        Class<?> c = Class.forName("net.minecraft.world.level.storage.CommandStorage$Container");
        Method m = c.getDeclaredMethod("type", String.class);
        m.setAccessible(true);
        return (SavedDataType<?>) m.invoke(null, namespace);
    }

    static byte[] gz(CompoundTag tag) throws IOException {
        var raw = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new GZIPOutputStream(raw))) { NbtIo.write(tag, out); }
        return raw.toByteArray();
    }

    static String text(String s) { return HEX.formatHex(s.getBytes(StandardCharsets.UTF_8)); }

    static HolderLookup.Provider lookup;
    static Path folder;
    static BufferedWriter out;
    static final Set<String> SEEN = new HashSet<>();
    static int rows;

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void run(Kind kind, CompoundTag file) throws Exception {
        if (!SEEN.add(kind.type.id() + file.toString())) return;
        byte[] bytes = gz(file);
        Path path = kind.type.id().withSuffix(".dat").resolveAgainst(folder);
        Files.createDirectories(path.getParent());
        Files.write(path, bytes);
        LOGGED.clear();
        Object data;
        try (var storage = new SavedDataStorage(folder, DataFixers.getDataFixer(), lookup)) {
            data = storage.get((SavedDataType) kind.type);
            if (data != null) ((SavedData) data).setDirty(false);
        } catch (Exception e) { throw new IllegalStateException(kind.type.id() + " " + file, e); }
        var lines = new StringJoiner(",");
        for (LogEvent e : LOGGED) lines.add(e.getLevel().name().charAt(0) + text(e.getMessage().getFormattedMessage()));
        String saved = "none";
        if (data != null) saved = HEX.formatHex(gz(encode(kind, data)));
        out.write(kind.type.id() + "\t" + HEX.formatHex(bytes) + "\t" + lines + "\t" + saved + "\n");
        rows++;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static CompoundTag encode(Kind kind, Object data) {
        var tag = new CompoundTag();
        DynamicOps<Tag> ops = lookup.createSerializationContext(NbtOps.INSTANCE);
        tag.put("data", ((Codec<Object>) kind.codec).encodeStart(ops, kind.packed.apply(data)).getOrThrow());
        NbtUtils.addCurrentDataVersion(tag);
        return tag;
    }

    static List<Tag> bad() throws Exception {
        var list = new ArrayList<Tag>();
        for (String s : new String[] {"1b", "0b", "-1", "7", "3000000000L", "1.5f", "-2.75d", "NaNd", "4.0E7d", "\"\"", "\"nope\"", "\"Bad ID!\"", "\"minecraft:stone\"", "\"a:b\"",
            "[]", "[1,2]", "[\"x\",{a:1}]", "[1,2,3,4,5]", "[I;1,2,3]", "[I;1,2]", "[I;1,2,3,4]", "[L;1L,2L]", "[B;1b,2b,3b]", "{}", "{a:1,b:\"x\"}", "{\"minecraft:x\":{y:2}}", "[{},{}]", "[[1],[]]"})
            list.add(NbtOps.INSTANCE.convertTo(NbtOps.INSTANCE, TagParser.create(NbtOps.INSTANCE).parseFully(s)));
        return list;
    }

    static List<Tag> BAD;

    /** A place in a tag: its holder, and its key or index. */
    record Spot(Tag holder, String key, int index) {
        void put(Tag value) {
            if (holder instanceof CompoundTag c) c.put(key, value);
            else ((ListTag) holder).set(index, value);
        }
        void drop() {
            if (holder instanceof CompoundTag c) c.remove(key);
            else ((ListTag) holder).remove(index);
        }
        Tag get() { return holder instanceof CompoundTag c ? c.get(key) : ((ListTag) holder).get(index); }
    }

    /** Texts are mctext's business: they are changed as a whole. */
    static final Set<String> WHOLE = Set.of("Name#boss", "DisplayName", "MemberNamePrefix", "MemberNameSuffix", "display", "name", "format");

    static void spots(Tag tag, int depth, List<Spot> into) {
        if (depth == 0) return;
        if (tag instanceof CompoundTag c) {
            for (String key : new TreeSet<>(c.keySet())) {
                into.add(new Spot(c, key, 0));
                if (!WHOLE.contains(key)) spots(c.get(key), depth - 1, into);
            }
        } else if (tag instanceof ListTag l) {
            for (int i = 0; i < l.size(); i++) {
                into.add(new Spot(l, null, i));
                spots(l.get(i), depth - 1, into);
            }
        }
    }

    static void change(Spot s) {
        int how = R.nextInt(12);
        if (how < 3) s.drop();
        else if (how == 3 && s.holder instanceof ListTag l) l.add(s.get().copy());
        else if (how == 4 && s.holder instanceof CompoundTag c) c.put(R.nextBoolean() ? "extra" : "minecraft:extra", s.get().copy());
        else s.put(BAD.get(R.nextInt(BAD.size())).copy());
    }

    static CompoundTag file(Tag data) {
        var file = new CompoundTag();
        if (data != null) file.put("data", data);
        NbtUtils.addCurrentDataVersion(file);
        return file;
    }

    static void all(Kind kind, int random) throws Exception {
        run(kind, file(null));
        for (Tag t : BAD) run(kind, file(t.copy()));
        for (String sample : kind.samples) {
            CompoundTag good = TagParser.parseCompoundFully(sample);
            run(kind, file(good.copy()));
            var count = new ArrayList<Spot>();
            spots(good.copy(), kind.depth, count);
            for (int at = 0; at < count.size(); at++) {
                for (int b = -1; b < BAD.size(); b++) {
                    // Everything for the first of a list, and a few for the rest.
                    if (count.size() > 30 && b >= 0 && R.nextInt(4) != 0) continue;
                    CompoundTag copy = good.copy();
                    var spots = new ArrayList<Spot>();
                    spots(copy, kind.depth, spots);
                    if (b < 0) spots.get(at).drop(); else spots.get(at).put(BAD.get(b).copy());
                    run(kind, file(copy));
                }
            }
            for (int i = 0; i < random; i++) {
                CompoundTag copy = good.copy();
                for (int k = 1 + R.nextInt(5); k > 0; k--) {
                    var spots = new ArrayList<Spot>();
                    spots(copy, kind.depth, spots);
                    if (!spots.isEmpty()) change(spots.get(R.nextInt(spots.size())));
                }
                run(kind, file(copy));
            }
        }
    }

    static String many(int n, java.util.function.IntFunction<String> f) {
        var s = new StringJoiner(",");
        for (int i = 0; i < n; i++) s.add(f.apply(i));
        return s.toString();
    }

    public static void main(String[] a) {
        int code = 0;
        try { record(a); } catch (Throwable e) { e.printStackTrace(); code = 1; }
        // Vanilla's own threads would keep Java running.
        System.exit(code);
    }

    @SuppressWarnings("unchecked")
    static void record(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        lookup = VanillaRegistries.createWorldLookup();
        DataFixers.getDataFixer();
        Field time = Util.class.getDeclaredField("timeSource");
        time.setAccessible(true);
        time.set(null, (net.minecraft.util.TimeSource.NanoTimeSource) () -> 5_000_000_000L);
        BAD = bad();
        folder = Files.createTempDirectory("mcanvil-saved");
        var root = (org.apache.logging.log4j.core.Logger) LogManager.getRootLogger();
        var lines = new AbstractAppender("saved-data", null, null, true, Property.EMPTY_ARRAY) {
            @Override public void append(LogEvent e) { LOGGED.add(e.toImmutable()); }
        };
        lines.start();
        root.addAppender(lines);

        String clock = "{total_ticks:123456789L,partial_tick:0.25f,rate:2.0f,paused:1b}";
        String raid = "{started:1b,active:1b,ticks_active:4000L,raid_omen_level:2,groups_spawned:3,cooldown_ticks:0,post_raid_ticks:0,total_health:120.5f,group_count:7,status:\"ongoing\",center:[I;10,64,-20],heroes_of_the_village:[" + UUID1 + "],id:";
        String team = "{Name:\"red\",DisplayName:\"Red\",TeamColor:\"red\",AllowFriendlyFire:0b,SeeFriendlyInvisibles:0b,MemberNamePrefix:\"[\",MemberNameSuffix:{text:\"]\",color:\"gold\"},NameTagVisibility:\"never\",DeathMessageVisibility:\"hideForOtherTeams\",CollisionRule:\"pushOwnTeam\",Players:[\"Notch\",\"x\"]}";
        String xoro = "{source:[L;1234567890123L,-9L]}";
        var settings = Class.forName("net.minecraft.world.level.border.WorldBorder$Settings");
        var borderCodec = (Codec<?>) settings.getField("CODEC").get(null);
        var rules = new StringJoiner(",", "{", "}");
        int[] n = {0};
        BuiltInRegistries.GAME_RULE.entrySet().stream().map(e -> e.getKey().identifier().toString()).sorted().forEach(id -> {
            var rule = BuiltInRegistries.GAME_RULE.getValue(Identifier.parse(id));
            rules.add("\"" + id + "\":" + (rule.defaultValue() instanceof Boolean ? (n[0]++ % 2) + "b" : "5"));
        });
        String dims = "{\"minecraft:overworld\":{type:\"minecraft:overworld\",generator:{type:\"minecraft:noise\",settings:\"minecraft:overworld\",biome_source:{type:\"minecraft:multi_noise\",preset:\"minecraft:overworld\"}}},"
            + "\"minecraft:the_end\":{type:\"minecraft:the_end\",generator:{type:\"minecraft:noise\",settings:\"minecraft:end\",biome_source:{type:\"minecraft:the_end\"}}}}";

        List<Kind> kinds = List.of(
            new Kind(ServerClockManager.TYPE, d -> field(d, "packedClockStates"), PackedClockStates.CODEC, 9,
                "{\"minecraft:overworld\":" + clock + ",\"minecraft:the_end\":{total_ticks:5L}}", "{\"minecraft:the_nether\":{total_ticks:-1L,partial_tick:0.0f,rate:1.0f,paused:0b}}"),
            new Kind(WeatherData.TYPE, 9, "{clear_weather_time:1,rain_time:2000,thunder_time:-3,raining:1b,thundering:0b}"),
            new Kind(WanderingTraderData.TYPE, 9, "{spawn_delay:1200,spawn_chance:50}"),
            new Kind(MapIndex.TYPE, 9, "{map:12}", "{}", "{map:-1}"),
            new Kind(WorldBorder.TYPE, d -> field(d, "settings"), borderCodec, 9,
                "{center_x:0.5d,center_z:-100.25d,damage_per_block:0.2d,safe_zone:5.0d,warning_blocks:5,warning_time:300,size:1000.0d,lerp_time:20L,lerp_target:50.0d}"),
            new Kind(RandomSequences.TYPE, 9, "{salt:3,include_world_seed:0b,include_sequence_id:1b,sequences:{\"minecraft:blocks/stone\":" + xoro + ",\"a:b\":{source:[L;0L,0L]}}}", "{salt:0,sequences:{}}"),
            new Kind(Stopwatches.TYPE, 9, "{stopwatches:{\"minecraft:a\":5000L,\"x:y/z\":-1L}}"),
            new Kind(GameRuleMap.TYPE, 2, "{\"minecraft:keep_inventory\":1b,\"minecraft:random_tick_speed\":3,\"minecraft:max_entity_cramming\":24}", rules.toString()),
            new Kind(TimerQueue.TYPE, 9, "{events:[{trigger_time:100L,id:\"b\",callback:{type:\"minecraft:function\",id:\"a:late\"}},{trigger_time:5L,id:\"a\",callback:{type:\"minecraft:function_tag\",id:\"minecraft:tick\"}},"
                + "{trigger_time:100L,id:\"a\",callback:{type:\"function\",id:\"x\"}},{trigger_time:100L,id:\"b\",callback:{type:\"minecraft:function\",id:\"a:twice\"}}]}"),
            new Kind(container("minecraft"), 4, "{contents:{\"a/b\":{x:1,y:[1b,2b]},c:{}}}"),
            new Kind(container("my_pack"), 3, "{contents:{z:{deep:{er:\"1\"}}}}"),
            new Kind(TicketStorage.TYPE, 9, "{tickets:[{chunk_pos:[I;3,-4],type:\"minecraft:forced\",level:31},{chunk_pos:[I;3,-4],type:\"minecraft:portal\",level:30,ticks_left:250L},{chunk_pos:[I;-900,17],type:\"minecraft:player_loading\",level:2}]}",
                "{tickets:[" + many(40, i -> "{chunk_pos:[I;" + (i * 37 % 101 - 50) + "," + (i * 13 % 29) + "],type:\"minecraft:forced\",level:" + i % 33 + ",ticks_left:" + i % 2 + "L}") + "]}"),
            new Kind(EnderDragonFight.TYPE, 9, "{needs_state_scanning:0b,dragon_killed:1b,previously_killed:1b,respawn_stage:\"summoning_pillars\",respawn_time:40,dragon_uuid:" + UUID1
                + ",exit_portal_location:[I;0,60,0],gateways:[3,1,19],respawn_crystals:[" + UUID1 + "," + UUID2 + "]}", "{}"),
            new Kind(Raids.TYPE, 9, "{next_id:4,tick:200,raids:[" + raid + "3}," + raid + "1}]}",
                "{next_id:90,tick:-1,raids:[" + many(30, i -> raid + (i * 7919 % 1000 - 300) + "}") + "]}"),
            new Kind(ScoreboardSaveData.TYPE, 9, "{Objectives:[{Name:\"kills\",CriteriaName:\"minecraft.killed:minecraft.creeper\",DisplayName:{text:\"Kills\",bold:1b},RenderType:\"hearts\",display_auto_update:1b,format:{type:\"fixed\",value:\"-\"}},"
                + "{Name:\"d\",CriteriaName:\"dummy\",DisplayName:\"d\",RenderType:\"integer\"}],PlayerScores:[{Name:\"Notch\",Objective:\"kills\",Score:12,Locked:1b,display:\"twelve\",format:{type:\"blank\"}},{Name:\"x\",Objective:\"d\"}],"
                + "DisplaySlots:{sidebar:\"kills\",\"sidebar.team.red\":\"d\",list:\"d\"},Teams:[" + team + ",{Name:\"plain\"}]}",
                "{PlayerScores:[{Name:\"n\",Objective:\"o\",format:{type:\"styled\",color:\"red\",italic:1b}}],Teams:[{Name:\"t\",TeamColor:\"dark_purple\",DisplayName:{translate:\"team.x\",with:[\"a\",{keybind:\"key.jump\"}]}}]}"),
            new Kind(CustomBossEvents.TYPE, 9, "{\"minecraft:bar\":{Name:\"Bar\",Visible:1b,Value:30,Max:50,Color:\"purple\",Overlay:\"notched_10\",DarkenScreen:1b,PlayBossMusic:1b,CreateWorldFog:1b,Players:[" + UUID1 + "]},"
                + "\"a:b\":{Name:{text:\"x\",color:\"#ff00aa\"}}}"),
            new Kind(MapItemSavedData.type(new MapId(7)), 9, "{dimension:\"minecraft:overworld\",xCenter:64,zCenter:-64,scale:2b,colors:[B;1b,2b],trackingPosition:0b,unlimitedTracking:1b,locked:1b,"
                + "banners:[{pos:[I;10,64,20],color:\"red\",name:\"Home\"},{pos:[I;1,2,3]},{pos:[I;-100,5,7],color:\"lime\"}],frames:[{pos:[I;4,5,6],rotation:90,entity_id:12},{pos:[I;8,5,6],rotation:-1,entity_id:13}]}"),
            new Kind(WorldGenSettings.TYPE, 2, "{seed:-42L,generate_structures:1b,bonus_chest:0b,legacy_custom_options:\"old\",dimensions:" + dims + "}", "{seed:7L,generate_structures:0b,dimensions:" + dims + "}"));

        // `rules` alone writes only the table of game rules and the defaults.
        if (a.length < 2) write(a, kinds);
        rules(a);
        defaults(a, kinds);
    }

    // A map is never made of nothing, and new world settings have a random seed and no dimensions.
    static void defaults(String[] a, List<Kind> kinds) throws Exception {
        try (var w = Files.newBufferedWriter(Path.of(a[0], "saved_defaults.tsv"))) {
            for (Kind k : kinds) {
                if (k.type.id().getPath().equals("maps/7") || k.type == WorldGenSettings.TYPE) continue;
                w.write(k.type.id() + "\t" + HEX.formatHex(gz(encode(k, k.type.constructor().get()))) + "\n");
            }
        }
    }

    static void write(String[] a, List<Kind> kinds) throws Exception {
        out = Files.newBufferedWriter(Path.of(a[0], "saved_data.tsv"));
        for (Kind k : kinds) {
            int before = rows;
            all(k, 260);
            System.err.println("SAVED " + k.type.id() + " " + (rows - before));
        }
        // A whole map: the colors are kept only at their full length.
        var map = TagParser.parseCompoundFully("{dimension:\"minecraft:the_nether\",xCenter:0,zCenter:0}");
        byte[] colors = new byte[16384];
        new Random(1).nextBytes(colors);
        map.put("colors", new ByteArrayTag(colors));
        run(kinds.get(16), file(map));
        out.close();
    }

    @SuppressWarnings("unchecked")
    static void rules(String[] a) throws IOException {
        try (var w = Files.newBufferedWriter(Path.of(a[0], "game_rules.tsv"))) {
            for (var rule : BuiltInRegistries.GAME_RULE) {
                boolean bool = rule.defaultValue() instanceof Boolean;
                String least = "", most = "";
                if (!bool) {
                    var range = ((net.minecraft.advancements.predicates.MinMaxBounds.Bounds<Integer>) field(field(rule, "argument"), "bounds")).asRange();
                    least = range.hasLowerBound() ? "" + range.lowerEndpoint() : "";
                    most = range.hasUpperBound() ? "" + range.upperEndpoint() : "";
                }
                w.write(rule.getIdentifier() + "\t" + (bool ? "bool" : "int") + "\t" + rule.defaultValue() + "\t" + least + "\t" + most + "\n");
            }
        }
    }
}
