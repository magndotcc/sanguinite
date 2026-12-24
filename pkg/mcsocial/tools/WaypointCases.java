import com.mojang.authlib.GameProfile;
import io.netty.buffer.*;
import java.io.BufferedWriter;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundTrackedWaypointPacket;
import net.minecraft.resources.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.server.waypoints.ServerWaypointManager;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.*;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.gamerules.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.*;
import net.minecraft.world.waypoints.*;

/**
 * Vanilla's ServerWaypointManager at work on made-up players and pigs: args OUT SCENES SEED. No server is started: the
 * objects are made without their constructors and have only the fields that the manager and its connections read.
 */
public class WaypointCases {
    static final sun.misc.Unsafe UNSAFE;
    static {
        try { Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true); UNSAFE = (sun.misc.Unsafe) f.get(null); } catch (Exception e) { throw new RuntimeException(e); }
    }
    static List<String> sent = new ArrayList<>();
    static RegistryAccess access;

    static class World extends ServerLevel {
        GameRules rules; ServerWaypointManager manager;
        World() { super(null, null, null, null, null, null, null, false); }
        @Override public GameRules getGameRules() { return rules; }
        @Override public ServerWaypointManager getWaypointManager() { return manager; }
    }

    static class Someone extends ServerPlayer {
        World world; PlayerTeam team; boolean ghost; ChunkTrackingView view;
        Someone() { super(null, null, null, null); }
        @Override public ServerLevel level() { return world; }
        @Override public PlayerTeam getTeam() { return team; }
        @Override public boolean isSpectator() { return ghost; }
        @Override public ChunkTrackingView getChunkTrackingView() { return view; }
    }

    static class Beast extends Pig {
        World world; PlayerTeam team;
        Beast() { super(null, null); }
        @Override public Level level() { return world; }
        @Override public PlayerTeam getTeam() { return team; }
    }

    static class Wire extends ServerGamePacketListenerImpl {
        int who;
        Wire() { super(null, null, null, null); }
        @Override public void send(Packet<?> packet) {
            var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
            ClientboundTrackedWaypointPacket.STREAM_CODEC.encode(b, (ClientboundTrackedWaypointPacket) packet);
            sent.add(who + ":" + ByteBufUtil.hexDump(b));
        }
    }

    static void set(Object o, Class<?> in, String field, Object value) throws Exception { Field f = in.getDeclaredField(field); f.setAccessible(true); f.set(o, value); }

    static void place(Entity e, double x, double y, double z) throws Exception {
        // As setPosRaw, but for the manager's part, which is called for itself.
        set(e, Entity.class, "position", new Vec3(x, y, z));
        BlockPos p = BlockPos.containing(x, y, z);
        set(e, Entity.class, "blockPosition", p);
        set(e, Entity.class, "chunkPosition", ChunkPos.containing(p));
    }

    // Half of the scenes stay close together, where blocks and chunks are sent.
    static boolean near;

    static double number(Random r) {
        if (near && r.nextInt(10) != 0) return r.nextDouble() * 160 - 80;
        return switch (r.nextInt(12)) {
            case 0 -> 0.0;
            case 1 -> r.nextInt(64) * 16.0;
            case 2 -> -r.nextInt(64) * 16.0;
            case 3 -> r.nextGaussian() * 2000;
            case 4 -> r.nextDouble() * 60000000 - 30000000;
            default -> r.nextDouble() * 700 - 350;
        };
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        Random r = new Random(Long.parseLong(args[2]));
        AttributeSupplier forPlayers = Player.createAttributes().build(), forPigs = Pig.createAttributes().build();
        Scoreboard board = new Scoreboard();
        List<PlayerTeam> teams = new ArrayList<>();
        for (int i = 0; i < 17; i++) {
            PlayerTeam t = new PlayerTeam(board, "t" + i);
            Field c = Arrays.stream(PlayerTeam.class.getDeclaredFields()).filter(f -> f.getName().equals("color")).findFirst().get();
            c.setAccessible(true);
            c.set(t, i == 16 ? Optional.empty() : Optional.of(TeamColor.VALUES.get(i)));
            teams.add(t);
        }
        long packets = 0, steps = 0;
        try (BufferedWriter w = Files.newBufferedWriter(Path.of(args[0]))) {
            for (int scene = 0; scene < Integer.parseInt(args[1]); scene++) {
                near = r.nextBoolean();
                World world = (World) UNSAFE.allocateInstance(World.class);
                world.manager = new ServerWaypointManager();
                world.rules = new GameRules(FeatureFlags.DEFAULT_FLAGS);
                int players = 1 + r.nextInt(6), beasts = r.nextInt(5);
                List<LivingEntity> all = new ArrayList<>();
                Set<Integer> ids = new HashSet<>();
                for (int i = 0; i < players + beasts; i++) {
                    LivingEntity e = (LivingEntity) UNSAFE.allocateInstance(i < players ? Someone.class : Beast.class);
                    int id;
                    do id = r.nextInt(3) == 0 ? 1 + r.nextInt(5000000) : r.nextInt(3) == 0 ? 16 * (1 + r.nextInt(40)) : 1 + r.nextInt(60); while (!ids.add(id));
                    set(e, Entity.class, "id", id);
                    set(e, Entity.class, "uuid", new UUID(r.nextLong(), r.nextLong()));
                    set(e, Entity.class, "passengers", com.google.common.collect.ImmutableList.of());
                    set(e, LivingEntity.class, "attributes", new AttributeMap(i < players ? forPlayers : forPigs));
                    set(e, LivingEntity.class, "locatorBarIcon", new Waypoint.Icon());
                    place(e, number(r), r.nextInt(300), number(r));
                    if (e instanceof Someone s) {
                        s.world = world;
                        s.view = ChunkTrackingView.EMPTY;
                        Wire wire = (Wire) UNSAFE.allocateInstance(Wire.class);
                        wire.who = id;
                        s.connection = wire;
                    } else ((Beast) e).world = world;
                    all.add(e);
                }
                Set<LivingEntity> known = new LinkedHashSet<>();
                int count = 20 + r.nextInt(60);
                for (int n = 0; n < count; n++) {
                    LivingEntity e = all.get(r.nextInt(all.size()));
                    ServerWaypointManager m = world.manager;
                    sent = new ArrayList<>();
                    // Something about the entity changes first.
                    switch (known.contains(e) ? near && r.nextInt(3) != 0 ? 1 : r.nextInt(14) : 0) {
                        case 0 -> place(e, number(r), e.position().y, number(r));
                        case 1, 2, 3, 4 -> place(e, e.position().x + r.nextGaussian(), e.position().y + r.nextInt(3) - 1, e.position().z + r.nextGaussian());
                        case 5 -> place(e, e.position().x + r.nextGaussian() * 20, e.position().y, e.position().z + r.nextGaussian() * 20);
                        case 6 -> place(e, e.position().x + r.nextInt(3) * 16 - 16, e.position().y, e.position().z);
                        case 7 -> { if (e instanceof Someone s) s.ghost = !s.ghost; }
                        case 8 -> { if (e instanceof Someone s) s.team = r.nextInt(3) == 0 ? null : teams.get(r.nextInt(17)); else ((Beast) e).team = r.nextInt(3) == 0 ? null : teams.get(r.nextInt(17)); }
                        case 9 -> {
                            e.waypointIcon().color = r.nextInt(3) == 0 ? Optional.empty() : Optional.of(r.nextInt());
                            e.waypointIcon().style = r.nextInt(3) == 0 ? WaypointStyleAssets.DEFAULT : r.nextBoolean() ? WaypointStyleAssets.BOWTIE : WaypointStyleAssets.createId("my_style" + r.nextInt(3));
                        }
                        case 10 -> {
                            LivingEntity ridden = all.get(r.nextInt(all.size()));
                            boolean round = false;
                            for (Entity v = ridden; v != null; v = v.getVehicle()) round |= v == e;
                            set(e, Entity.class, "vehicle", round || r.nextInt(3) == 0 ? null : ridden);
                        }
                        default -> { }
                    }
                    if (r.nextInt(near ? 30 : 6) == 0) e.getAttribute(Attributes.WAYPOINT_TRANSMIT_RANGE).setBaseValue(r.nextInt(4) == 0 ? 0 : r.nextBoolean() ? 6.0E7 : r.nextDouble() * 500);
                    else if (e instanceof Beast && !known.contains(e) && r.nextInt(4) != 0) e.getAttribute(Attributes.WAYPOINT_TRANSMIT_RANGE).setBaseValue(6.0E7);
                    if (e instanceof Someone && r.nextInt(8) == 0) e.getAttribute(Attributes.WAYPOINT_RECEIVE_RANGE).setBaseValue(r.nextInt(4) == 0 ? 0 : r.nextBoolean() ? 6.0E7 : r.nextDouble() * 500);
                    set(e, Entity.class, "firstTick", r.nextInt(25) == 0);
                    if (e instanceof Someone s && r.nextInt(3) != 0) {
                        int radius = 2 + r.nextInt(12);
                        ChunkPos c = r.nextInt(near ? 30 : 5) == 0 ? new ChunkPos(r.nextInt(40) - 20, r.nextInt(40) - 20) : e.chunkPosition();
                        s.view = ChunkTrackingView.of(c, radius);
                    }
                    // And then what vanilla's level, entity, scoreboard and game rules do about it.
                    boolean transmits = e.isTransmittingWaypoint(), receives = e instanceof Someone s && s.isReceivingWaypoints();
                    String op;
                    if (known.add(e)) {
                        op = "appear";
                        if (receives) m.addPlayer((Someone) e);
                        if (transmits) m.trackWaypoint(e);
                    } else switch (r.nextInt(20)) {
                        case 0 -> { op = "vanish"; known.remove(e); if (e instanceof Someone s) m.removePlayer(s); m.untrackWaypoint(e); }
                        case 1, 2 -> { op = "range"; if (transmits) m.trackWaypoint(e); else m.untrackWaypoint(e); }
                        case 3 -> { op = "receive"; if (e instanceof Someone s) { if (receives) m.addPlayer(s); else m.removePlayer(s); } }
                        case 4 -> { op = "remake"; m.remakeConnections(e); }
                        case 5 -> {
                            boolean on = r.nextInt(3) != 0;
                            op = on ? "on" : "off";
                            world.rules.set(GameRules.LOCATOR_BAR, on, null);
                            if (on) { for (LivingEntity x : known) if (x instanceof Someone s) m.updatePlayer(s); } else m.breakAllConnections();
                        }
                        case 6 -> { op = "list"; for (WaypointTransmitter t : m.transmitters()) sent.add("" + ((Entity) t).getId()); }
                        default -> { op = "move"; if (transmits) m.updateWaypoint(e); if (receives) m.updatePlayer((Someone) e); }
                    }
                    // One step a line, its fields between tabs; numbers with fractions as the hex of their bits.
                    StringJoiner o = new StringJoiner("\t");
                    o.add(op).add("" + e.getId()).add(e instanceof Someone ? "player" : "beast");
                    o.add(String.format("%016x", e.getUUID().getMostSignificantBits())).add(String.format("%016x", e.getUUID().getLeastSignificantBits()));
                    for (double d : new double[] {e.position().x, e.position().y, e.position().z, e.getAttributeValue(Attributes.WAYPOINT_TRANSMIT_RANGE), e instanceof Someone ? e.getAttributeValue(Attributes.WAYPOINT_RECEIVE_RANGE) : 0}) o.add(String.format("%016x", Double.doubleToRawLongBits(d)));
                    Field first = Entity.class.getDeclaredField("firstTick");
                    first.setAccessible(true);
                    o.add(e.isSpectator() ? "1" : "0").add(first.getBoolean(e) ? "1" : "0");
                    o.add(e.waypointIcon().style.identifier().toString()).add(e.waypointIcon().color.map(c -> "" + c).orElse("-"));
                    PlayerTeam team = e instanceof Someone s ? s.team : ((Beast) e).team;
                    o.add(team != null && team.getColor().isPresent() ? "" + team.getColor().get().rgb() : "-");
                    o.add(e.getVehicle() != null ? "" + e.getVehicle().getId() : "-");
                    o.add(e instanceof Someone s && s.view instanceof ChunkTrackingView.Positioned v ? v.center().x() + "," + v.center().z() + "," + v.viewDistance() : "-");
                    o.add(String.join(" ", sent));
                    w.write(o.toString()); w.newLine();
                    packets += sent.size(); steps++;
                }
                w.newLine();
            }
        }
        System.err.println("waypoints: steps " + steps + ", packets " + packets);
        System.exit(0);
    }
}
