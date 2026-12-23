// Makes score_ops.tsv: random changes to vanilla's `ServerScoreboard`, the packets each sends, and at
// times all there is: the orders of names, what is saved, and what a new player gets.
// Run: tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" ScoreOps.java COUNT SEED OUT
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.numbers.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

public class ScoreOps {
    static Random r;
    static List<Packet<?>> sent = new ArrayList<>();
    static RegistryAccess access;

    static class Board extends ServerScoreboard {
        Board(MinecraftServer s) { super(s); }
        void changed() { setDirty(); }
        @Override public void startTrackingObjective(Objective o) { sent.addAll(getStartTrackingPackets(o)); super.startTrackingObjective(o); }
        @Override public void stopTrackingObjective(Objective o) { sent.addAll(getStopTrackingPackets(o)); super.stopTrackingObjective(o); }
    }

    static final String[] TEXTS = {"\"\"", "\"Kills\"", "{\"text\":\"Red\",\"color\":\"red\"}", "{\"translate\":\"a.b\",\"with\":[1,\"x\"]}", "{\"text\":\"a\",\"extra\":[\"b\",{\"text\":\"c\",\"bold\":true}]}"};
    static final String[] STYLES = {"{}", "{\"color\":\"yellow\"}", "{\"color\":\"#12ab34\",\"italic\":false,\"insertion\":\"q\"}"};
    static final String[] CRITERIA = {"dummy", "trigger", "deathCount", "health", "xp", "teamkill.red", "minecraft.mined:minecraft.stone"};

    static Component text(String json) { return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow(); }
    static String someText() { return TEXTS[r.nextInt(TEXTS.length)]; }
    static String someFormat() {
        return switch (r.nextInt(4)) { case 0 -> "none"; case 1 -> "blank"; case 2 -> "styled" + STYLES[r.nextInt(STYLES.length)]; default -> "fixed" + someText(); };
    }
    static NumberFormat format(String s) {
        if (s.equals("none")) return null;
        if (s.equals("blank")) return BlankFormat.INSTANCE;
        if (s.startsWith("fixed")) return new FixedFormat(text(s.substring(5)));
        return new StyledFormat(Style.Serializer.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(s.substring(6))).getOrThrow());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static String packets(List<Packet<?>> l) {
        StringBuilder b = new StringBuilder();
        for (Packet<?> p : l) {
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
            if (p instanceof ClientboundSetScorePacket s) ClientboundSetScorePacket.STREAM_CODEC.encode(buf, s);
            else if (p instanceof ClientboundResetScorePacket s) ((net.minecraft.network.codec.StreamCodec) ClientboundResetScorePacket.STREAM_CODEC).encode(buf, s);
            else if (p instanceof ClientboundSetObjectivePacket s) ClientboundSetObjectivePacket.STREAM_CODEC.encode(buf, s);
            else if (p instanceof ClientboundSetDisplayObjectivePacket s) ((net.minecraft.network.codec.StreamCodec) ClientboundSetDisplayObjectivePacket.STREAM_CODEC).encode(buf, s);
            else if (p instanceof ClientboundSetPlayerTeamPacket s) ClientboundSetPlayerTeamPacket.STREAM_CODEC.encode(buf, s);
            else throw new RuntimeException(p.toString());
            byte[] a = new byte[buf.readableBytes()];
            buf.readBytes(a);
            if (b.length() > 0) b.append(' ');
            b.append(p.type().id().getPath()).append(':').append(HexFormat.of().formatHex(a));
        }
        return b.toString();
    }

    static String names(Collection<String> c) { return String.join(" ", c); }

    static String name(int n) {
        int k = r.nextInt(n);
        return k % 5 == 0 ? new UUID(k * 0x9E3779B97F4A7C15L, k).toString() : k % 5 == 1 ? "#n" + k : k % 7 == 2 ? (k % 2 == 0 ? "AaAa" : "BBBB") + k : "p" + k;
    }

    static ScoreHolder holder(String n, String shown) {
        return new ScoreHolder() {
            public String getScoreboardName() { return n; }
            public Component getDisplayName() { return shown.equals("none") ? null : text(shown); }
        };
    }

    public static void main(String[] args) {
        try { run(args); } catch (Throwable t) { t.printStackTrace(); }
        System.exit(0);
    }

    static void run(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        r = new Random(Long.parseLong(args[1]));
        Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) f.get(null);
        MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(net.minecraft.server.dedicated.DedicatedServer.class);
        Field list = MinecraftServer.class.getDeclaredField("playerList");
        unsafe.putObject(server, unsafe.objectFieldOffset(list), unsafe.allocateInstance(PlayersOf.class));
        PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[2])));
        int count = Integer.parseInt(args[0]);
        Board b = null;
        int left = 0, objectives = 0, holders = 0;
        for (int i = 0; i < count; i++) {
            if (left-- <= 0) {
                b = new Board(server) { @Override public void onTeamChanged(PlayerTeam t) { sent.add(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(t, false)); setDirty(); }
                    @Override public void onTeamRemoved(PlayerTeam t) { sent.add(ClientboundSetPlayerTeamPacket.createRemovePacket(t)); setDirty(); } };
                left = 30 + r.nextInt(400);
                objectives = 3 + r.nextInt(40);
                holders = 4 + r.nextInt(120);
                out.println("new");
            }
            sent.clear();
            String o = "o" + r.nextInt(objectives), h = name(holders), t = "t" + r.nextInt(12);
            Objective oo = b.getObjective(o);
            PlayerTeam tt = b.getPlayerTeam(t);
            List<String> row = new ArrayList<>();
            int k = r.nextInt(100);
            if (k < 12 || oo == null && k < 60) {
                if (oo != null) continue;
                String c = CRITERIA[r.nextInt(CRITERIA.length)], d = someText();
                b.addObjective(o, ObjectiveCriteria.byName(c).orElseThrow(), text(d), ObjectiveCriteria.byName(c).orElseThrow().getDefaultRenderType(), false, null);
                row.addAll(List.of("add", o, c, d));
            } else if (k < 14) { b.removeObjective(oo); row.addAll(List.of("remove", o)); }
            else if (k < 16) { String d = someText(); oo.setDisplayName(text(d)); row.addAll(List.of("title", o, d)); }
            else if (k < 18) { boolean x = r.nextBoolean(); oo.setRenderType(x ? ObjectiveCriteria.RenderType.HEARTS : ObjectiveCriteria.RenderType.INTEGER); row.addAll(List.of("hearts", o, "" + x)); }
            else if (k < 20) { boolean x = r.nextBoolean(); oo.setDisplayAutoUpdate(x); row.addAll(List.of("auto", o, "" + x)); }
            else if (k < 22) { String x = someFormat(); oo.setNumberFormat(format(x)); row.addAll(List.of("format", o, x)); }
            else if (k < 27) { DisplaySlot s = DisplaySlot.values()[r.nextInt(r.nextInt(3) == 0 ? 19 : 4)]; boolean x = r.nextInt(4) == 0; b.setDisplayObjective(s, x ? null : oo); row.addAll(List.of("show", s.getSerializedName(), x ? "-" : o)); }
            else if (k < 48) { String x = r.nextInt(3) == 0 ? someText() : "none"; int v = r.nextInt(5) == 0 ? r.nextInt() : r.nextInt(3); b.getOrCreatePlayerScore(holder(h, x), oo, true).set(v); row.addAll(List.of("set", h, o, x, "" + v)); }
            else if (k < 51) { String x = r.nextBoolean() ? someText() : "none"; b.getOrCreatePlayerScore(holder(h, "none"), oo).display(x.equals("none") ? null : text(x)); row.addAll(List.of("name", h, o, x)); }
            else if (k < 54) { String x = someFormat(); b.getOrCreatePlayerScore(holder(h, "none"), oo).numberFormatOverride(format(x)); row.addAll(List.of("numbers", h, o, x)); }
            else if (k < 57) { boolean x = r.nextBoolean(); ScoreAccess a = b.getOrCreatePlayerScore(holder(h, "none"), oo); if (x) a.lock(); else a.unlock(); row.addAll(List.of("lock", h, o, "" + x)); }
            else if (k < 60) { b.resetSinglePlayerScore(holder(h, "none"), oo); row.addAll(List.of("reset", h, o)); }
            else if (k < 64) { b.resetAllPlayerScores(holder(h, "none")); row.addAll(List.of("forget", h)); }
            else if (k < 72) { if (tt != null) continue; b.addPlayerTeam(t); row.addAll(List.of("team", t)); }
            else if (tt == null) continue;
            else if (k < 74) { b.removePlayerTeam(tt); row.addAll(List.of("disband", t)); }
            else if (k < 84) { b.addPlayerToTeam(h, tt); row.addAll(List.of("join", h, t)); }
            else if (k < 88) { b.removePlayerFromTeam(h); row.addAll(List.of("leave", h)); }
            else if (k < 97) {
                int w = r.nextInt(8);
                String x = switch (w) { case 0, 1, 2 -> someText(); case 3 -> r.nextInt(4) == 0 ? "none" : "" + r.nextInt(16); case 4, 5 -> "" + r.nextInt(2); default -> "" + r.nextInt(4); };
                switch (w) {
                    case 0: tt.setDisplayName(text(x)); break;
                    case 1: tt.setPlayerPrefix(text(x)); break;
                    case 2: tt.setPlayerSuffix(text(x)); break;
                    case 3: tt.setColor(x.equals("none") ? Optional.empty() : Optional.of(TeamColor.VALUES.get(Integer.parseInt(x)))); break;
                    case 4: tt.setAllowFriendlyFire(x.equals("1")); break;
                    case 5: tt.setSeeFriendlyInvisibles(x.equals("1")); break;
                    case 6: tt.setNameTagVisibility(Team.Visibility.values()[Integer.parseInt(x)]); break;
                    default: tt.setCollisionRule(Team.CollisionRule.values()[Integer.parseInt(x)]);
                }
                row.addAll(List.of("change", t, "" + w, x));
            } else {
                b.changed();
                ScoreboardSaveData data = new ScoreboardSaveData(ScoreboardSaveData.Packed.EMPTY);
                b.storeToSaveDataIfDirty(data);
                Tag saved = ScoreboardSaveData.Packed.CODEC.encodeStart(NbtOps.INSTANCE, data.getData()).getOrThrow();
                List<Packet<?>> join = new ArrayList<>();
                for (PlayerTeam team : b.getPlayerTeams()) join.add(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true));
                Set<Objective> seen = new HashSet<>();
                for (DisplaySlot s : DisplaySlot.values()) { Objective x = b.getDisplayObjective(s); if (x != null && seen.add(x)) join.addAll(b.getStartTrackingPackets(x)); }
                List<String> os = new ArrayList<>(), hs = new ArrayList<>(), texts = new ArrayList<>();
                for (Objective x : b.getObjectives()) os.add(x.getName());
                for (ScoreHolder x : b.getTrackedPlayers()) hs.add(x.getScoreboardName());
                texts.add(json(tt.getFormattedDisplayName()));
                texts.add(json(PlayerTeam.formatNameForTeam(tt, Component.literal("me"))));
                texts.add(oo == null ? "" : json(oo.getFormattedDisplayName()));
                row.addAll(List.of("dump", t, o, names(os), names(hs), names(tt.getPlayers()), texts.get(0), texts.get(1), texts.get(2), saved.toString(), packets(join)));
                out.println(String.join("\t", row));
                continue;
            }
            row.add(packets(sent));
            out.println(String.join("\t", row));
        }
        out.close();
    }

    static String json(Component c) { return ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, c).getOrThrow().toString(); }

    public static class PlayersOf extends net.minecraft.server.dedicated.DedicatedPlayerList {
        PlayersOf() { super(null, null, null); }
        @Override public void broadcastAll(Packet<?> p) { sent.add(p); }
        @Override public List<ServerPlayer> getPlayers() { return List.of(); }
        @Override public ServerPlayer getPlayerByName(String n) { return null; }
    }
}
