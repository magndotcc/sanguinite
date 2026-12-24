import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.RootCommandNode;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import javax.crypto.Cipher;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.commands.suggestions.CustomSuggestion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.HashedPatchMap;
import net.minecraft.network.HashedStack;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.LastSeenMessagesTracker;
import net.minecraft.network.chat.MessageSignatureCache;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.chat.RemoteChatSession;
import net.minecraft.network.chat.SignedMessageBody;
import net.minecraft.network.chat.SignedMessageLink;
import net.minecraft.network.chat.SignedMessageValidator;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.configuration.*;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.handshake.ClientIntent;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.handshake.HandshakeProtocols;
import net.minecraft.network.protocol.login.*;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.util.crypto.PublicPeerInfo;
import net.minecraft.util.crypto.SessionKeyExchange;
import net.minecraft.util.crypto.SessionKeys;
import net.minecraft.util.crypto.StreamCryptoUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One player. Reads everything with vanilla's codecs, checks it against what it knows, and answers in the
 * order the real client does. {@link #receive} doesn't need a connection, so a recorded session can be played again.
 */
final class Client {
  enum State { LOGIN, CONFIGURATION, PLAY }

  /** Where the client tells the session service that it joins; stands for the call to Mojang. */
  interface Sessions {
    void join(String name, String digest);
  }

  record Frame(byte[] bytes) {}

  final String name;
  final UUID offlineId;
  Report report;
  Wire wire;
  Sessions sessions;
  /** True: answers that it has the vanilla pack. False: that it has none. */
  boolean knowsPack = true;
  /** Keeps every packet for a replay. */
  List<Frame> recording;
  boolean acceptResourcePack = true;

  State state = State.LOGIN;
  private ProtocolInfo<?> in = LoginProtocols.CLIENTBOUND;
  private ProtocolInfo<?> out = LoginProtocols.SERVERBOUND;
  private byte[] now;
  private String nowType = "";
  int threshold = -1;
  private SessionKeys keys;
  UUID id;
  String profileName;
  String disconnected;
  private Game.Collected collected = new Game.Collected();
  RegistryAccess.Frozen access;
  boolean brandSeen;
  boolean featuresSeen;
  net.minecraft.world.flag.FeatureFlagSet features = net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS;
  final List<KnownPack> serverPacks = new ArrayList<>();

  // --- play
  World world;
  private Set<?> levels = Set.of();
  int me;
  boolean onlineServer;
  boolean secureChat;
  Vec3 pos = Vec3.ZERO;
  float yaw;
  float pitch;
  double fall;
  boolean onGround;
  private Vec3 sentPos = Vec3.ZERO;
  private float sentYaw;
  private float sentPitch;
  private boolean sentGround;
  private int sincePos;
  boolean positioned;
  boolean chunksStarted;
  boolean loaded;
  final Abilities abilities = new Abilities();
  int gameMode = -1;
  float health = -1;
  boolean dead;
  int ticks;
  boolean inBatch;
  private int batchChunks;
  private long batchStart;
  private double nanosPerChunk = 2_000_000;
  private int batchWeight = 1;
  int chunksSeen;
  private boolean inBundle;
  private int bundled;
  int sequence;
  int acked;
  int menu;
  MenuType<?> menuType;
  int menuState;
  ItemStack[] menuItems = new ItemStack[46];
  final ItemStack[] inventory = new ItemStack[46];
  int inventoryState;
  ItemStack cursor = ItemStack.EMPTY;
  int heldSlot;
  int opLevel;
  RootCommandNode<Object> commands;
  private AdvancementTree advancements = new AdvancementTree();
  final Set<Integer> recipeIds = new HashSet<>();
  final Map<UUID, String> players = new HashMap<>();
  final Map<UUID, RemoteChatSession> chatSessions = new HashMap<>();
  private final Map<UUID, SignedMessageValidator> validators = new HashMap<>();
  private final Set<UUID> bosses = new HashSet<>();
  private final Map<String, Set<String>> teams = new HashMap<>();
  private final Set<String> objectives = new HashSet<>();
  private int nextChat;
  private MessageSignatureCache signatures = MessageSignatureCache.createDefault();
  private LastSeenMessagesTracker lastSeen = new LastSeenMessagesTracker(20);
  /** Text of every chat and system message, newest last. */
  final List<String> messages = new ArrayList<>();
  final Map<String, Integer> received = new HashMap<>();
  int reconfigured;
  int respawns;
  /** The bytes of the packet at hand. */
  private byte[] nowRaw;
  /** Kinds of entities that were ever added. */
  final Set<EntityType<?>> shown = new HashSet<>();
  /** Entities of the level that was left: vanilla takes them away after the packet that brings the client to the new one. */
  private final Set<Integer> leftBehind = new HashSet<>();

  Client(String name, Report report) {
    this.name = name;
    this.report = report;
    this.offlineId = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    Arrays.fill(inventory, ItemStack.EMPTY);
    Arrays.fill(menuItems, ItemStack.EMPTY);
  }

  // ------------------------------------------------------------------ sending

  void connect(String host, int port) throws Exception {
    wire = new Wire(host, port);
    ByteBuf b = Unpooled.buffer();
    encode(HandshakeProtocols.SERVERBOUND, b, new ClientIntentionPacket(779, host, port, ClientIntent.LOGIN));
    wire.send(bytes(b));
    send(new ServerboundHelloPacket(name, offlineId));
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static void encode(ProtocolInfo<?> p, ByteBuf b, Packet<?> packet) {
    ((net.minecraft.network.codec.StreamCodec) p.codec()).encode(b, packet);
  }

  private static byte[] bytes(ByteBuf b) {
    byte[] d = new byte[b.readableBytes()];
    b.getBytes(b.readerIndex(), d);
    return d;
  }

  /** What went to and fro, for reading afterwards. */
  java.io.PrintWriter trace;
  private static final Set<String> SILENT = Set.of("level_chunk_with_light", "light_update", "chunk_batch_start", "chunk_batch_finished", "registry_data", "update_tags", "commands", "bundle_delimiter", "set_entity_motion", "forget_level_chunk");

  private void note(String s) {
    trace.println(ticks + " " + s);
    trace.flush();
  }

  private static String brief(Packet<?> p) {
    String s = p.toString();
    return s.startsWith("net.minecraft") ? "" : s.length() > 400 ? s.substring(0, 400) + "..." : s;
  }

  void send(Packet<?> p) {
    if (wire == null) return;
    if (trace != null && p != ServerboundClientTickEndPacket.INSTANCE && !(p instanceof ServerboundMovePlayerPacket)) note("> " + p.type().id().getPath() + " " + brief(p));
    ByteBuf b = Unpooled.buffer();
    encode(out, b, p);
    try {
      wire.send(bytes(b));
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  // ------------------------------------------------------------------ reporting

  private final World.Say say = new World.Say() {
    @Override
    public void error(String kind, String detail) {
      Client.this.error(kind, detail);
    }

    @Override
    public void odd(String kind, String detail) {
      Client.this.odd(kind, detail);
    }
  };

  void error(String kind, String detail) {
    report.add(Report.Level.ERROR, nowType, kind, name + ": " + detail, now);
  }

  void odd(String kind, String detail) {
    report.add(Report.Level.ODD, nowType, kind, name + ": " + detail, now);
  }

  /** A real client would leave here. */
  static final class Left extends RuntimeException {
    Left(String m) {
      super(m, null, false, false);
    }
  }

  // ------------------------------------------------------------------ receiving

  /** Reads what has arrived. False once the connection is over. */
  boolean poll() throws Exception {
    if (disconnected != null) return false;
    byte[] p;
    try {
      while ((p = wire.next()) != null) {
        receive(p);
        if (disconnected != null) return false;
      }
    } catch (Wire.Broken e) {
      now = null;
      nowType = "(framing)";
      error("broken frame", e.getMessage());
      disconnected = "broken frame: " + e.getMessage();
    }
    if (disconnected == null && wire.ended()) {
      if (wire.unread() > 0) {
        now = null;
        nowType = "(framing)";
        error("connection ended inside a packet", wire.unread() + " bytes left");
      }
      disconnected = "closed without a reason";
    }
    return disconnected == null;
  }

  /** One packet as it came, id first. */
  void receive(byte[] raw) {
    if (recording != null) recording.add(new Frame(raw));
    now = raw;
    ByteBuf b = Game.buf(raw);
    nowType = state.name().toLowerCase() + " packet " + firstVarInt(raw);
    Packet<?> p;
    try {
      p = (Packet<?>) in.codec().decode(b);
    } catch (Throwable e) {
      error("cannot be read: " + cause(e), trace(e));
      if (state != State.PLAY) disconnected = "unreadable packet";
      return;
    }
    nowType = state.name().toLowerCase() + " " + p.type().id();
    received.merge(nowType, 1, Integer::sum);
    Report.Seen seen = report.seen.computeIfAbsent(nowType, k -> new Report.Seen());
    seen.count++;
    seen.bytes += raw.length;
    if (trace != null && !SILENT.contains(p.type().id().getPath())) note("< " + p.type().id().getPath() + " " + (raw.length <= 200 ? Report.hex(raw) + " " : "") + brief(p));
    if (b.isReadable()) error("bytes left over", b.readableBytes() + " of " + raw.length);
    again(raw, p, seen);
    if (inBundle && p.isTerminal()) error("terminal packet in a bundle", "");
    if (inBundle && !(p instanceof ClientboundBundleDelimiterPacket) && ++bundled > 4096) error("bundle of more than 4096 packets", "");
    try {
      handle(p);
    } catch (Left e) {
      disconnected = e.getMessage();
    } catch (Throwable e) {
      error("the client fails on it: " + cause(e), trace(e));
      if (state != State.PLAY) disconnected = "failed on " + nowType;
    }
    for (String w : Main.warned()) error("vanilla warns: " + (w.length() > 120 ? w.substring(0, 120) + "..." : w), w);
  }

  /** A packet the recorded client sent: what it changes in what is expected of the server. */
  void sent(byte[] raw) {
    if (state != State.PLAY) return;
    Packet<?> p;
    try {
      p = (Packet<?>) out.codec().decode(Game.buf(raw));
    } catch (Throwable e) {
      throw new IllegalStateException("the recorded client sent something unreadable: " + cause(e));
    }
    switch (p) {
      case ServerboundPlayerActionPacket a -> sequence = Math.max(sequence, a.getSequence());
      case ServerboundUseItemOnPacket u -> sequence = Math.max(sequence, u.sequence());
      case ServerboundUseItemPacket u -> sequence = Math.max(sequence, u.sequence());
      case ServerboundContainerClosePacket c -> {
        menu = 0;
        menuType = null;
      }
      default -> {
        // nothing the checks depend on
      }
    }
  }

  /** The name of a packet's type, without taking it. */
  String typeOf(byte[] raw) {
    try {
      return state.name().toLowerCase() + " " + ((Packet<?>) in.codec().decode(Game.buf(raw))).type().id();
    } catch (Throwable e) {
      return state.name().toLowerCase() + " packet " + firstVarInt(raw);
    }
  }

  /** Only packets that leave the client's state in place can be tried in a changed form. */
  boolean canProbe(byte[] raw) {
    if (state != State.PLAY) return false;
    String t = typeOf(raw);
    return !t.endsWith(":login") && !t.endsWith(":respawn") && !t.endsWith(":start_configuration") && !t.endsWith(":bundle_delimiter");
  }

  /** Takes a changed packet; true when the client noticed something that the unchanged session doesn't show ({@code expected}). Its report and its state of connection stay as they were. */
  boolean probe(byte[] bad, Set<String> expected) {
    // Another type now, and one that would end the state: seen as a wrong packet, not taken.
    String t = typeOf(bad);
    if (t.contains(" packet ")) return true;
    if (t.endsWith(":login") || t.endsWith(":respawn") || t.endsWith(":start_configuration") || t.endsWith(":bundle_delimiter")) return true;
    Report was = report;
    World w = world;
    int[] ints = {menu, menuState, gameMode, sequence, acked, nextChat};
    MenuType<?> mt = menuType;
    ItemStack[] mi = menuItems;
    boolean[] flags = {inBatch, positioned, chunksStarted, dead};
    int batch = batchChunks;
    Vec3 p = pos;
    int cx = w.centerX, cz = w.centerZ, radius = w.radius;
    report = new Report();
    receive(bad);
    boolean noticed = !expected.containsAll(report.keys()) || disconnected != null;
    report = was;
    disconnected = null;
    menu = ints[0];
    menuState = ints[1];
    gameMode = ints[2];
    sequence = ints[3];
    acked = ints[4];
    nextChat = ints[5];
    menuType = mt;
    menuItems = mi;
    inBatch = flags[0];
    positioned = flags[1];
    chunksStarted = flags[2];
    dead = flags[3];
    batchChunks = batch;
    pos = p;
    world = w;
    w.centerX = cx;
    w.centerZ = cz;
    w.radius = radius;
    return noticed;
  }

  static int firstVarInt(byte[] b) {
    int v = 0;
    for (int i = 0; i < b.length && i < 5; i++) {
      v |= (b[i] & 127) << 7 * i;
      if (b[i] >= 0) break;
    }
    return v;
  }

  private static String cause(Throwable e) {
    while (e.getCause() != null) e = e.getCause();
    String m = String.valueOf(e.getMessage());
    return e.getClass().getSimpleName() + ": " + (m.length() > 160 ? m.substring(0, 160) + "..." : m);
  }

  private static String trace(Throwable e) {
    StringBuilder s = new StringBuilder(cause(e));
    while (e.getCause() != null) e = e.getCause();
    StackTraceElement[] t = e.getStackTrace();
    for (int i = 0, n = 0; i < t.length && n < 6; i++) {
      if (!t[i].getClassName().startsWith("net.minecraft") && !t[i].getClassName().startsWith("World") && !t[i].getClassName().startsWith("Client")) continue;
      s.append(" < ").append(t[i].getClassName().replaceAll(".*\\.", "")).append('.').append(t[i].getMethodName());
      n++;
    }
    return s.toString();
  }

  /** Writes the packet again with vanilla's codec: the same bytes, or the same in another order where vanilla uses hash maps. */
  private void again(byte[] raw, Packet<?> p, Report.Seen seen) {
    byte[] mine;
    nowRaw = raw;
    try {
      ByteBuf b = Unpooled.buffer(raw.length);
      encode(in, b, p);
      mine = bytes(b);
    } catch (Throwable e) {
      error("vanilla cannot write it again: " + cause(e), trace(e));
      return;
    }
    if (Arrays.equals(raw, mine)) {
      seen.same++;
      return;
    }
    byte[] a = raw.clone();
    byte[] c = mine.clone();
    Arrays.sort(a);
    Arrays.sort(c);
    if (Arrays.equals(a, c)) {
      seen.reordered++;
      return;
    }
    if (sameMotion(p)) {
      seen.same++;
      return;
    }
    int at = Arrays.mismatch(raw, mine);
    error("vanilla writes other bytes", "first at " + at + " of " + raw.length + ", vanilla " + mine.length + " bytes: " + Report.hex(mine));
  }

  /**
   * A motion is rounded when it is written, so that one just above a whole number is read as that number, and written again
   * with the next smaller scale. Then the bytes differ and both servers are right: all else has to be the same, and the
   * motion as near as the rounding.
   */
  private boolean sameMotion(Packet<?> p) {
    Vec3 v;
    if (p instanceof ClientboundSetEntityMotionPacket m) v = m.movement();
    else if (p instanceof ClientboundAddEntityPacket a) v = a.getMovement();
    else return false;
    double most = Math.max(Math.abs(v.x), Math.max(Math.abs(v.y), Math.abs(v.z)));
    double whole = Math.rint(most);
    if (whole < 1 || Math.abs(most - whole) > 2 * (whole + 1) / 32766) return false;
    // As the server had it: a little faster along that axis.
    double up = whole + 1e-7;
    Vec3 had = new Vec3(Math.abs(v.x) == most ? Math.copySign(up, v.x) : v.x, Math.abs(v.y) == most ? Math.copySign(up, v.y) : v.y, Math.abs(v.z) == most ? Math.copySign(up, v.z) : v.z);
    Packet<?> q = p instanceof ClientboundAddEntityPacket a
      ? new ClientboundAddEntityPacket(a.getId(), a.getUUID(), a.getX(), a.getY(), a.getZ(), a.getXRot(), a.getYRot(), a.getType(), a.getData(), had, a.getYHeadRot())
      : new ClientboundSetEntityMotionPacket(((ClientboundSetEntityMotionPacket) p).id(), had);
    ByteBuf b = Unpooled.buffer(32);
    encode(in, b, q);
    return Arrays.equals(nowRaw, bytes(b));
  }

  // ------------------------------------------------------------------ login and configuration

  private void handle(Packet<?> p) throws Exception {
    switch (state) {
      case LOGIN -> login(p);
      case CONFIGURATION -> {
        if (!common(p)) configuration(p);
      }
      case PLAY -> {
        if (!common(p)) play(p);
      }
    }
  }

  private void login(Packet<?> p) throws Exception {
    switch (p) {
      case ClientboundKeyPacket k -> {
        SessionKeyExchange x = SessionKeyExchange.createClientSide(name, 779, k.salt(), k.shouldAuthenticate());
        keys = x.createSessionKeys(new PublicPeerInfo(k.serverKey(), k.serverId()));
        if (k.shouldAuthenticate() && sessions != null) sessions.join(name, keys.computeKeysAuthenticationDigest());
        send(new ServerboundKeyPacket(x.publicKey(), keys.computeIntegrityDigest()));
      }
      case ClientboundApplyOptionsPacket o -> {
        if (o.options() != 1) error("options other than encryption", "" + o.options());
        send(ServerboundOptionsAppliedPacket.INSTANCE);
        if ((o.options() & 1) != 0 && wire != null) {
          if (keys == null) throw new IllegalStateException("encryption without a key exchange");
          StreamCryptoUtils.IVPair iv = new StreamCryptoUtils.IVGenerator(keys.computeIntegrityDigest()).generatePair();
          SessionKeyExchange.Side side = SessionKeyExchange.DEFAULT_CLIENT_SIDE;
          wire.encryption(
              StreamCryptoUtils.getCipher(Cipher.DECRYPT_MODE, keys.inboundStreamKey(side), iv.serverToClient()),
              StreamCryptoUtils.getCipher(Cipher.ENCRYPT_MODE, keys.outboundStreamKey(side), iv.clientToServer()));
        }
      }
      case ClientboundSetupCompressionPacket c -> threshold = c.compressionThreshold();
      case ClientboundLoginFinishedPacket f -> {
        id = f.gameProfile().id();
        profileName = f.gameProfile().name();
        if (!profileName.equals(name)) error("another name than asked for", profileName);
        if (keys == null && !id.equals(offlineId)) error("another id than the offline one", id + " wants " + offlineId);
        send(ServerboundLoginAcknowledgedPacket.INSTANCE);
        boolean compress = (f.options() & 2) != 0;
        if (compress != threshold >= 0) error("compression option does not match", f.options() + " threshold " + threshold);
        if (compress && wire != null) wire.compression(threshold);
        state = State.CONFIGURATION;
        in = ConfigurationProtocols.CLIENTBOUND;
        out = ConfigurationProtocols.SERVERBOUND;
        send(new ServerboundCustomPayloadPacket(new BrandPayload("vanilla")));
        send(new ServerboundClientInformationPacket(information()));
      }
      case ClientboundLoginDisconnectPacket d -> disconnected = "login: " + d.reason().getString();
      case ClientboundCustomQueryPacket q -> send(new ServerboundCustomQueryAnswerPacket(q.transactionId(), null));
      case ClientboundCookieRequestPacket c -> send(new ServerboundCookieResponsePacket(c.key(), null));
      default -> error("not handled", p.toString());
    }
  }

  int viewDistance = 8;

  ClientInformation information() {
    return new ClientInformation("en_us", viewDistance, ChatVisiblity.FULL, true, 127, HumanoidArm.RIGHT, false, true, ParticleStatus.ALL);
  }

  /** Packets that both configuration and play have. */
  private boolean common(Packet<?> p) {
    switch (p) {
      case ClientboundKeepAlivePacket k -> send(new ServerboundKeepAlivePacket(k.getId()));
      case ClientboundPingPacket k -> send(new ServerboundPongPacket(k.getId()));
      case ClientboundCustomPayloadPacket c -> {
        if (c.payload() instanceof BrandPayload b) {
          brandSeen = true;
          if (b.brand().isEmpty()) error("empty brand", "");
        }
      }
      case ClientboundDisconnectPacket d -> disconnected = state.name().toLowerCase() + ": " + d.reason().getString();
      case ClientboundResourcePackPushPacket r -> {
        // The real client asks the player, downloads and applies; nothing is loaded from elsewhere here.
        if (!acceptResourcePack) {
          send(new ServerboundResourcePackPacket(r.id(), ServerboundResourcePackPacket.Action.DECLINED));
        } else {
          send(new ServerboundResourcePackPacket(r.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
          send(new ServerboundResourcePackPacket(r.id(), ServerboundResourcePackPacket.Action.DOWNLOADED));
          send(new ServerboundResourcePackPacket(r.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
        }
      }
      case ClientboundUpdateTagsPacket t -> {
        if (state == State.CONFIGURATION) {
          if (collected.tags != null) error("tags sent twice", "");
          collected.tags = t.tags();
        } else {
          collected.tags = t.tags();
          t.tags().forEach((k, v) -> Game.resolve(access, k, v).apply());
          Game.compare(collected, knowsPack, access, report);
        }
      }
      case ClientboundCookieRequestPacket c -> send(new ServerboundCookieResponsePacket(c.key(), null));
      case ClientboundServerLinksPacket l -> {
        for (var e : l.links()) {
          try {
            net.minecraft.util.Util.parseAndValidateUntrustedUri(e.link());
          } catch (java.net.URISyntaxException x) {
            error("a link the client refuses", e.toString());
          }
        }
      }
      default -> {
        return false;
      }
    }
    return true;
  }

  private void configuration(Packet<?> p) {
    switch (p) {
      case ClientboundUpdateEnabledFeaturesPacket f -> {
        featuresSeen = true;
        features = net.minecraft.world.flag.FeatureFlags.REGISTRY.fromNames(f.features(), i -> error("a feature vanilla does not know", i.toString()));
        if (!f.features().contains(Identifier.withDefaultNamespace("vanilla"))) error("vanilla's features not enabled", f.features().toString());
      }
      case ClientboundSelectKnownPacks k -> {
        serverPacks.clear();
        serverPacks.addAll(k.knownPacks());
        List<KnownPack> both = new ArrayList<>(k.knownPacks());
        both.retainAll(knowsPack ? Game.clientPacks : List.of());
        if (knowsPack && both.isEmpty()) error("vanilla's pack is not offered", "offered " + k.knownPacks() + " have " + Game.clientPacks);
        send(new ServerboundSelectKnownPacks(both));
      }
      case ClientboundRegistryDataPacket r -> collected.elements.computeIfAbsent(r.registry(), k -> new ArrayList<>()).addAll(r.entries());
      case ClientboundCodeOfConductPacket c -> send(ServerboundAcceptCodeOfConductPacket.INSTANCE);
      case ClientboundResetChatPacket c -> {}
      case ClientboundFinishConfigurationPacket f -> {
        if (!brandSeen) error("no brand sent", "");
        if (!featuresSeen) error("no enabled features sent", "");
        if (!collected.elements.isEmpty() || access == null) {
          if (collected.tags == null) throw new IllegalStateException("no tags sent");
          access = Game.build(collected);
          Game.compare(collected, knowsPack, access, report);
        }
        send(ServerboundFinishConfigurationPacket.INSTANCE);
        state = State.PLAY;
        in = GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(access));
        out = GameProtocols.SERVERBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(access), new GameProtocols.Context() {
          @Override
          public boolean hasInfiniteMaterials() {
            return abilities.instabuild;
          }

          @Override
          public boolean canUseCommandBlocks() {
            return abilities.instabuild;
          }
        });
      }
      default -> odd("not modelled", p.toString());
    }
  }

  // ------------------------------------------------------------------ play

  private void enter(CommonPlayerSpawnInfo s, int radius) {
    String level = s.dimension().identifier().toString();
    if (!levels.contains(s.dimension())) error("dimension that is not in the list of levels", level + " " + levels);
    int r = world == null ? radius : world.radius;
    if (world != null && world.name.equals(level)) {
      // Who is dead is not told to forget the chunks (`PlayerChunkSender.dropChunk`).
      if (dead) world.again.addAll(world.chunks.keySet());
    } else {
      leftBehind.clear();
      if (world != null) leftBehind.addAll(world.entities.keySet());
      world = new World(access, level, s.dimensionType(), r);
      loaded = false;
      chunksStarted = false;
    }
    gameMode = s.gameType().getId();
    World.Seen self = new World.Seen();
    self.type = EntityTypes.PLAYER;
    self.uuid = id;
    self.pos = pos;
    try {
      self.fields = Game.fieldsOf(Game.entityClass.get(EntityTypes.PLAYER));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    world.entities.put(me, self);
    positioned = false;
    dead = false;
  }

  private void play(Packet<?> p) throws Exception {
    if (world == null && !(p instanceof ClientboundLoginPacket)) error("sent before login", nowType);
    switch (p) {
      case ClientboundBundleDelimiterPacket b -> {
        inBundle = !inBundle;
        bundled = 0;
      }
      case ClientboundLoginPacket l -> {
        if (world != null && reconfigured == 0) error("login sent twice", "");
        me = l.playerId();
        levels = l.levels();
        onlineServer = l.onlineMode();
        secureChat = l.enforcesSecureChat();
        world = null;
        players.clear();
        validators.clear();
        nextChat = 0;
        signatures = MessageSignatureCache.createDefault();
        lastSeen = new LastSeenMessagesTracker(20);
        advancements = new AdvancementTree();
        recipeIds.clear();
        teams.clear();
        objectives.clear();
        bosses.clear();
        enter(l.commonPlayerSpawnInfo(), l.chunkRadius());
        startChatSession();
      }
      case ClientboundRespawnPacket r -> {
        respawns++;
        enter(r.commonPlayerSpawnInfo(), 0);
      }
      case ClientboundStartConfigurationPacket s -> {
        reconfigured++;
        send(ServerboundConfigurationAcknowledgedPacket.INSTANCE);
        state = State.CONFIGURATION;
        in = ConfigurationProtocols.CLIENTBOUND;
        out = ConfigurationProtocols.SERVERBOUND;
        collected = new Game.Collected();
      }
      case ClientboundPlayerPositionPacket t -> {
        PositionMoveRotation to = PositionMoveRotation.calculateAbsolute(new PositionMoveRotation(pos, Vec3.ZERO, yaw, pitch), t.change(), t.relatives());
        pos = to.position();
        yaw = to.yRot();
        pitch = to.xRot();
        fall = 0;
        if (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)) error("position that is no number", pos.toString());
        send(new ServerboundAcceptTeleportationPacket(t.id(), pos.x, pos.y, pos.z, yaw, pitch));
        sentPos = pos;
        sentYaw = yaw;
        sentPitch = pitch;
        positioned = true;
      }
      case ClientboundPlayerRotationPacket r -> {
        yaw = r.relativeY() ? yaw + r.yRot() : r.yRot();
        pitch = Math.clamp(r.relativeX() ? pitch + r.xRot() : r.xRot(), -90f, 90f);
        send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, false, false));
      }
      case ClientboundGameEventPacket g -> {
        if (g.getEvent() == ClientboundGameEventPacket.LEVEL_CHUNKS_LOAD_START) chunksStarted = true;
        if (g.getEvent() == ClientboundGameEventPacket.CHANGE_GAME_MODE) gameMode = (int) g.getParam();
        if (g.getEvent() == ClientboundGameEventPacket.WIN_GAME)
          send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
      }
      case ClientboundPlayerAbilitiesPacket a -> {
        abilities.invulnerable = a.isInvulnerable();
        abilities.flying = a.isFlying();
        abilities.mayfly = a.canFly();
        abilities.instabuild = a.canInstabuild();
      }
      case ClientboundSetHealthPacket h -> {
        health = h.getHealth();
        dead = health <= 0;
      }
      case ClientboundSetHeldSlotPacket h -> {
        if (h.slot() < 0 || h.slot() > 8) error("held slot out of range, the client ignores it", "" + h.slot());
        else heldSlot = h.slot();
      }
      case ClientboundSetChunkCacheCenterPacket c -> {
        world.centerX = c.getX();
        world.centerZ = c.getZ();
      }
      case ClientboundSetChunkCacheRadiusPacket r -> world.radius = r.getRadius();
      case ClientboundChunkBatchStartPacket b -> {
        if (inBatch) error("batch started inside a batch", "");
        if (!chunksStarted) error("chunks before the event that announces them", "the client waits 30 s on its loading screen");
        inBatch = true;
        batchChunks = 0;
        batchStart = System.nanoTime();
      }
      case ClientboundChunkBatchFinishedPacket b -> {
        if (!inBatch) error("batch finished without a start", "");
        if (b.batchSize() != batchChunks) error("batch size does not match", b.batchSize() + " said, " + batchChunks + " chunks");
        inBatch = false;
        if (b.batchSize() > 0) {
          double each = (double) (System.nanoTime() - batchStart) / b.batchSize();
          each = Math.clamp(each, nanosPerChunk / 3, nanosPerChunk * 3);
          nanosPerChunk = (nanosPerChunk * batchWeight + each) / (batchWeight + 1);
          batchWeight = Math.min(49, batchWeight + 1);
        }
        send(new ServerboundChunkBatchReceivedPacket((float) (7_000_000 / nanosPerChunk)));
      }
      case ClientboundLevelChunkWithLightPacket c -> {
        if (!inBatch) odd("chunk outside a batch", c.x() + "," + c.z());
        batchChunks++;
        chunksSeen++;
        world.load(c.x(), c.z(), c.chunkData(), c.lightData(), say);
      }
      case ClientboundForgetLevelChunkPacket f -> {
        if (world.chunks.remove(World.key(f.pos().x(), f.pos().z())) == null) odd("forgets a chunk that was never sent", f.pos().toString());
      }
      case ClientboundLightUpdatePacket l -> {
        if (!world.chunks.containsKey(World.key(l.x(), l.z()))) odd("light for a chunk the client does not have", l.x() + "," + l.z());
        world.light("chunk " + l.x() + "," + l.z(), l.lightData(), say);
      }
      case ClientboundChunksBiomesPacket c -> {
        for (var d : c.chunkBiomeData()) {
          World.Chunk k = world.chunks.get(World.key(d.pos().x(), d.pos().z()));
          if (k == null) {
            odd("biomes for a chunk the client does not have", d.pos().toString());
            continue;
          }
          net.minecraft.network.FriendlyByteBuf b = new net.minecraft.network.FriendlyByteBuf(Unpooled.wrappedBuffer(d.buffer()));
          for (var s : k.sections) s.readBiomes(b);
          if (b.isReadable()) error("bytes left after the biomes", "" + b.readableBytes());
        }
      }
      case ClientboundBlockUpdatePacket b -> block(b.getPos(), b.getBlockState());
      case ClientboundSectionBlocksUpdatePacket s -> s.runUpdates((q, b) -> block(q.immutable(), b));
      case ClientboundBlockEntityDataPacket b -> {
        if (!has(b.getPos())) {
          odd("block entity in a chunk the client does not have", b.getPos().toShortString());
          break;
        }
        world.chunks.get(World.key(b.getPos().getX() >> 4, b.getPos().getZ() >> 4)).tiles.put(b.getPos(), b.getType());
        world.tile(b.getPos(), b.getType(), b.getTag(), say);
      }
      case ClientboundBlockEventPacket b -> {
        if (has(b.getPos()) && !world.getBlockState(b.getPos()).is(b.getBlock()))
          odd("block event for another block than there is", b.getPos().toShortString() + " " + b.getBlock() + ", there is " + world.getBlockState(b.getPos()));
      }
      case ClientboundBlockChangedAckPacket a -> {
        if (a.sequence() > sequence) error("acknowledges a change never made", a.sequence() + " of " + sequence);
        // Digging that stops has the number 0.
        if (a.sequence() != 0 && a.sequence() < acked) odd("acknowledges backwards", a.sequence() + " after " + acked);
        acked = Math.max(acked, a.sequence());
      }
      case ClientboundCommandsPacket c -> commands(c);
      case ClientboundUpdateAdvancementsPacket a -> advancements(a);
      case ClientboundUpdateRecipesPacket r -> {
        Expected.compare(r, say);
        for (var e : r.stonecutterRecipes().entries()) if (e.input().items().findAny().isEmpty()) error("stonecutter recipe without an input", e.toString());
      }
      case ClientboundRecipeBookAddPacket r -> {
        if (r.replace()) recipeIds.clear();
        for (var e : r.entries()) {
          if (!recipeIds.add(e.contents().id().index()) && r.replace()) error("a recipe twice in one list", "" + e.contents().id());
        }
      }
      case ClientboundRecipeBookRemovePacket r -> r.recipes().forEach(i -> {
        if (!recipeIds.remove(i.index())) odd("removes a recipe the client does not have", i.toString());
      });
      case ClientboundOpenScreenPacket o -> {
        menu = o.getContainerId();
        menuType = o.getType();
        if (menu < 1 || menu > 100) error("container id out of range", "" + menu);
        menuItems = new ItemStack[Menus.slots(menuType)];
        Arrays.fill(menuItems, ItemStack.EMPTY);
      }
      case ClientboundMountScreenOpenPacket m -> {
        known(m.getEntityId());
        menu = m.getContainerId();
        menuType = null;
        if (menu < 1 || menu > 100) error("container id out of range", "" + menu);
        // Saddle and armour, what a chest on its back holds, and the player's own.
        menuItems = new ItemStack[2 + 3 * m.getInventoryColumns() + 36];
        Arrays.fill(menuItems, ItemStack.EMPTY);
      }
      case ClientboundContainerClosePacket c -> {
        menu = 0;
        menuType = null;
      }
      case ClientboundContainerSetContentPacket c -> content(c);
      case ClientboundContainerSetSlotPacket s -> {
        item(s.getItem(), "slot " + s.getSlot());
        state(s.getStateId());
        ItemStack[] into = s.getContainerId() == 0 ? inventory : s.getContainerId() == menu ? menuItems : null;
        if (into == null) {
          odd("slot of a container that is not open", s.getContainerId() + ", open is " + menu);
          break;
        }
        if (s.getSlot() < 0 || s.getSlot() >= into.length) error("slot that the menu does not have, the client crashes", s.getSlot() + " of " + into.length);
        else into[s.getSlot()] = s.getItem();
        if (s.getContainerId() == 0) inventoryState = s.getStateId();
        else menuState = s.getStateId();
      }
      case ClientboundContainerSetDataPacket d -> {
        if (d.getContainerId() != menu || menuType == null) odd("data of a container that is not open", d.getContainerId() + ", open is " + menu);
        else if (d.getId() < 0 || d.getId() >= Menus.data(menuType)) error("data value that the menu does not have, the client crashes", d.getId() + " of " + Menus.data(menuType));
      }
      case ClientboundSetCursorItemPacket c -> {
        item(c.contents(), "cursor");
        cursor = c.contents();
      }
      case ClientboundSetPlayerInventoryPacket s -> {
        item(s.contents(), "inventory " + s.slot());
        if (s.slot() < 0 || s.slot() > 42) error("inventory slot out of range", "" + s.slot());
      }
      case ClientboundPlayerInfoUpdatePacket i -> playerInfo(i);
      case ClientboundPlayerInfoRemovePacket r -> r.profileIds().forEach(u -> {
        if (players.remove(u) == null) odd("removes a player who is not listed", u.toString());
        chatSessions.remove(u);
        validators.remove(u);
      });
      case ClientboundPlayerChatPacket c -> chat(c);
      case ClientboundDisguisedChatPacket c -> messages.add(c.chatType().decorate(c.message()).getString());
      case ClientboundSystemChatPacket c -> messages.add(c.content().getString());
      case ClientboundDeleteChatPacket d -> {
        if (d.messageSignature().unpack(signatures).isEmpty()) error("deletes a message the client does not know, it disconnects", "");
      }
      case ClientboundBossEventPacket b -> boss(b);
      case ClientboundSetObjectivePacket o -> {
        if (o.getMethod() == ClientboundSetObjectivePacket.METHOD_ADD) {
          if (!objectives.add(o.getObjectiveName())) error("adds an objective twice, the client fails", o.getObjectiveName());
        } else if (!objectives.contains(o.getObjectiveName())) odd("changes an objective the client does not have", o.getObjectiveName());
        if (o.getMethod() == ClientboundSetObjectivePacket.METHOD_REMOVE) objectives.remove(o.getObjectiveName());
      }
      case ClientboundSetScorePacket s -> {
        if (!objectives.contains(s.objectiveName())) error("score for an objective the client does not have", s.objectiveName());
      }
      case ClientboundSetDisplayObjectivePacket d -> {
        String n = d.getObjectiveName();
        if (n != null && !n.isEmpty() && !objectives.contains(n)) error("displays an objective the client does not have", n);
      }
      case ClientboundSetPlayerTeamPacket t -> team(t);
      default -> entity(p);
    }
  }

  private boolean has(BlockPos q) {
    return world.chunks.containsKey(World.key(q.getX() >> 4, q.getZ() >> 4));
  }

  private void block(BlockPos q, net.minecraft.world.level.block.state.BlockState b) {
    if (!has(q)) odd("block in a chunk the client does not have", q.toShortString() + " " + b);
    else if (!world.set(q, b)) error("block outside the world's height", q.toShortString() + " " + b);
  }

  private void state(int s) {
    if (s < 0 || s > 32767) error("state id out of range", "" + s);
  }

  private void item(ItemStack s, String where) {
    if (s.isEmpty()) return;
    // `Mob.dropCustomDeathLoot` drops things worn to their very maximum now and then: `getMaxDamage() - nextInt(1 + nextInt(..))`.
    ItemStack judged = s;
    if (s.isDamageableItem() && s.getOrDefault(net.minecraft.core.component.DataComponents.DAMAGE, 0) == s.getMaxDamage()) { judged = s.copy(); judged.setDamageValue(0); }
    ItemStack.validateStrict(judged).error().ifPresent(e -> error("item vanilla refuses", where + " " + s + ": " + e.message()));
  }

  private void content(ClientboundContainerSetContentPacket c) {
    state(c.stateId());
    int i = 0;
    for (ItemStack s : c.items()) item(s, "slot " + i++);
    item(c.carriedItem(), "carried");
    ItemStack[] into = c.containerId() == 0 ? inventory : c.containerId() == menu ? menuItems : null;
    if (into == null) {
      odd("content of a container that is not open", c.containerId() + ", open is " + menu);
      return;
    }
    if (c.items().size() != into.length)
      error(c.items().size() > into.length ? "more slots than the menu has, the client crashes" : "fewer slots than the menu has", c.items().size() + " of " + into.length + " " + menuType);
    for (i = 0; i < into.length && i < c.items().size(); i++) into[i] = c.items().get(i);
    cursor = c.carriedItem();
    if (c.containerId() == 0) inventoryState = c.stateId();
    else menuState = c.stateId();
  }

  private void commands(ClientboundCommandsPacket c) {
    commands = c.getRoot(new ClientboundCommandsPacket.NodeBuilder<Object>() {
      @Override
      public ArgumentBuilder<Object, ?> createLiteral(String id) {
        return LiteralArgumentBuilder.literal(id);
      }

      @Override
      public ArgumentBuilder<Object, ?> createArgument(String id, ArgumentType<?> type, CustomSuggestion s) {
        RequiredArgumentBuilder<Object, ?> b = RequiredArgumentBuilder.argument(id, type);
        if (s != null) b.suggests((x, y) -> y.buildFuture());
        return b;
      }

      @Override
      public ArgumentBuilder<Object, ?> configure(ArgumentBuilder<Object, ?> b, boolean executable, boolean restricted) {
        if (executable) b.executes(x -> 0);
        return b;
      }
    });
    if (commands.getChildren().isEmpty()) error("no commands", "");
    Expected.compare(c, opLevel, features, say);
  }

  private static String few(String s) {
    return s.length() > 300 ? s.substring(0, 300) + "..." : s;
  }

  private void advancements(ClientboundUpdateAdvancementsPacket a) {
    if (a.shouldReset()) advancements.clear();
    a.removed().forEach(i -> {
      if (advancements.get(i) == null) odd("removes an advancement the client does not have", i.toString());
    });
    // Vanilla's server lists them as a HashSet does.
    Set<Identifier> listed = new HashSet<>();
    a.removed().forEach(listed::add);
    if (!new ArrayList<>(listed).equals(new ArrayList<>(a.removed()))) odd("removes advancements in another order than vanilla", few(a.removed().toString()));
    // With an advancement go those below it. Vanilla's client then warns of each that is named later, with its own server too.
    a.removed().forEach(i -> {
      if (advancements.get(i) != null) advancements.remove(Set.of(i));
    });
    int before = advancements.nodes().size();
    Set<Identifier> added = new HashSet<>();
    a.added().forEach(x -> {
      if (!added.add(x.advancement().id())) error("an advancement twice", x.advancement().id().toString());
    });
    int known = 0;
    for (Identifier i : added) if (advancements.get(i) != null) known++;
    advancements.addAll(a.added().stream().map(ClientboundUpdateAdvancementsPacket.PositionedAdvancement::advancement).toList());
    if (advancements.nodes().size() != before - known + added.size()) error("advancements whose parent the client does not have", a.added().size() + " sent, " + (advancements.nodes().size() - before) + " new");
    a.progress().forEach((i, g) -> {
      var n = advancements.get(i);
      if (n == null) {
        error("progress for an advancement the client does not have", i.toString());
        return;
      }
      Set<String> known2 = new HashSet<>();
      n.advancement().requirements().requirements().forEach(known2::addAll);
      for (String s : g.getCompletedCriteria()) if (!known2.contains(s)) error("progress for a criterion the advancement does not have", i + " " + s);
    });
  }

  private void playerInfo(ClientboundPlayerInfoUpdatePacket i) throws Exception {
    boolean add = i.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER);
    for (ClientboundPlayerInfoUpdatePacket.Entry e : i.entries()) {
      if (add) {
        players.put(e.profileId(), e.profile().name());
        e.profile().properties().get("textures").forEach(x -> skins.put(e.profileId(), x.value()));
        validators.putIfAbsent(e.profileId(), secureChat ? SignedMessageValidator.REJECT_ALL : SignedMessageValidator.ACCEPT_UNSIGNED);
      } else if (!players.containsKey(e.profileId())) {
        error("info on a player who is not listed, the client ignores it", e.toString());
        continue;
      }
      if (i.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.INITIALIZE_CHAT)) {
        if (e.chatSession() == null) {
          chatSessions.remove(e.profileId());
          validators.put(e.profileId(), secureChat ? SignedMessageValidator.REJECT_ALL : SignedMessageValidator.ACCEPT_UNSIGNED);
        } else {
          RemoteChatSession s = Keys.validate(e.chatSession(), new com.mojang.authlib.GameProfile(e.profileId(), players.get(e.profileId())));
          if (s == null) {
            error("chat session whose key is not signed for the player", e.toString());
          } else {
            chatSessions.put(e.profileId(), s);
            validators.put(e.profileId(), s.createMessageValidator(Duration.ofMinutes(2)));
          }
        }
      }
    }
  }

  private void chat(ClientboundPlayerChatPacket c) {
    if (c.globalIndex() != nextChat++) {
      error("chat message out of order, the client disconnects", "got " + c.globalIndex() + " wants " + (nextChat - 1));
      nextChat = c.globalIndex() + 1;
    }
    Optional<SignedMessageBody> body = c.body().unpack(signatures);
    if (body.isEmpty()) {
      error("chat message with a last-seen message the client does not know, it disconnects", c.toString());
      return;
    }
    signatures.push(body.get(), c.signature().orElse(null));
    if (!players.containsKey(c.sender())) {
      error("chat of a player who is not listed", c.sender().toString());
      return;
    }
    RemoteChatSession s = chatSessions.get(c.sender());
    SignedMessageLink link = s != null ? new SignedMessageLink(c.index(), c.sender(), s.sessionId()) : SignedMessageLink.unsigned(c.sender());
    PlayerChatMessage m = new PlayerChatMessage(link, c.signature().orElse(null), body.get(), c.unsignedContent().orElse(null), c.filterMask());
    PlayerChatMessage ok = validators.get(c.sender()).updateAndValidate(m);
    if (ok == null) error("chat message that fails the client's check", PlayerChatMessage.describeSigned(m));
    messages.add(c.chatType().decorate(m.decoratedContent()).getString());
    if (c.signature().isPresent() && lastSeen.addPending(c.signature().get(), true) && lastSeen.offset() > 64) {
      int n = lastSeen.getAndClearOffset();
      if (n > 0) send(new ServerboundChatAckPacket(n));
    }
  }

  private void boss(ClientboundBossEventPacket b) {
    b.dispatch(new ClientboundBossEventPacket.Handler() {
      private void known(UUID u) {
        if (!bosses.contains(u)) error("changes a boss bar the client does not have, it fails", u.toString());
      }

      @Override
      public void add(UUID u, Component n, float f, net.minecraft.world.BossEvent.BossBarColor c, net.minecraft.world.BossEvent.BossBarOverlay o, boolean d, boolean m, boolean g) {
        bosses.add(u);
      }

      @Override
      public void remove(UUID u) {
        if (!bosses.remove(u)) odd("removes a boss bar the client does not have", u.toString());
      }

      @Override
      public void updateProgress(UUID u, float f) {
        known(u);
      }

      @Override
      public void updateName(UUID u, Component n) {
        known(u);
      }

      @Override
      public void updateStyle(UUID u, net.minecraft.world.BossEvent.BossBarColor c, net.minecraft.world.BossEvent.BossBarOverlay o) {
        known(u);
      }

      @Override
      public void updateProperties(UUID u, boolean d, boolean m, boolean g) {
        known(u);
      }
    });
  }

  private void team(ClientboundSetPlayerTeamPacket t) {
    boolean add = t.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.ADD;
    if (add) teams.computeIfAbsent(t.getName(), k -> new HashSet<>());
    Set<String> have = teams.get(t.getName());
    if (have == null) {
      error("a team the client does not have, it ignores the packet", t.getName());
      return;
    }
    if (t.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.ADD) have.addAll(t.getPlayers());
    if (t.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.REMOVE)
      for (String s : t.getPlayers()) if (!have.remove(s)) error("removes someone who is not in the team, the client fails", t.getName() + " " + s);
    if (t.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.REMOVE) teams.remove(t.getName());
  }

  // ------------------------------------------------------------------ entities

  private World.Seen known(int id) {
    World.Seen e = world.entities.get(id);
    if (e == null) odd("about an entity the client does not have", "id " + id);
    return e;
  }

  private void living(World.Seen e, String kind) {
    if (e != null && !LivingEntity.class.isAssignableFrom(Game.entityClass.get(e.type))) odd(kind, e.type.toString());
  }

  static int number(Object o, String field) {
    for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
      try {
        Field f = c.getDeclaredField(field);
        f.setAccessible(true);
        return f.getInt(o);
      } catch (NoSuchFieldException e) {
        continue;
      } catch (IllegalAccessException e) {
        throw new IllegalStateException(e);
      }
    }
    throw new IllegalStateException("no field " + field + " in " + o.getClass());
  }

  private void entity(Packet<?> p) throws Exception {
    switch (p) {
      case ClientboundAddEntityPacket a -> {
        World.Seen old = world.entities.get(a.getId());
        if (old != null) error("adds an entity whose id is in use", a.getId() + " " + a.getType() + ", was " + old.type);
        for (World.Seen s : world.entities.values()) if (s.uuid.equals(a.getUUID())) error("adds an entity whose uuid is in use, the client drops it", a.getUUID() + " " + a.getType());
        if (a.getType() == EntityTypes.PLAYER && !players.containsKey(a.getUUID())) error("adds a player who is not listed, the client ignores it", a.getUUID().toString());
        World.Seen s = new World.Seen();
        s.type = a.getType();
        s.uuid = a.getUUID();
        s.pos = new Vec3(a.getX(), a.getY(), a.getZ());
        s.fields = Game.fieldsOf(Game.entityClass.get(a.getType()));
        world.entities.put(a.getId(), s);
        shown.add(a.getType());
        if (a.getType() == EntityTypes.FALLING_BLOCK && Block.BLOCK_STATE_REGISTRY.byId(a.getData()) == null) error("falling block without a block", "" + a.getData());
        if ((a.getType() == EntityTypes.ITEM_FRAME || a.getType() == EntityTypes.GLOW_ITEM_FRAME || a.getType() == EntityTypes.PAINTING) && (a.getData() < 0 || a.getData() > 5))
          error("hanging entity without a side", "" + a.getData());
      }
      case ClientboundRemoveEntitiesPacket r -> r.entityIds().forEach(i -> {
        if (i == me) error("removes the player themself", "");
        else if (!world.entities.containsKey(i) && leftBehind.remove(i)) return;
        else if (known(i) != null) world.entities.remove(i);
      });
      case ClientboundSetEntityDataPacket d -> data(d);
      case ClientboundMoveEntityPacket m -> {
        World.Seen e = known(number(m, "entityId"));
        if (e != null && m.hasPosition()) {
          net.minecraft.network.protocol.game.VecDeltaCodec k = new net.minecraft.network.protocol.game.VecDeltaCodec();
          k.setBase(e.pos);
          e.pos = m.getPositionDelta().decode(k).endPosition();
        }
      }
      case ClientboundEntityPositionSyncPacket s -> {
        World.Seen e = known(s.id());
        if (e != null) e.pos = s.position().endPosition();
      }
      case ClientboundTeleportEntityPacket t -> {
        World.Seen e = known(t.id());
        if (e != null) e.pos = PositionMoveRotation.calculateAbsolute(new PositionMoveRotation(e.pos, Vec3.ZERO, 0, 0), t.change(), t.relatives()).position();
      }
      case ClientboundRotateHeadPacket h -> known(number(h, "entityId"));
      case ClientboundEntityEventPacket e -> {
        int n = number(e, "entityId");
        known(n);
        if (n == me && e.getEventId() >= 24 && e.getEventId() <= 28) opLevel = e.getEventId() - 24;
      }
      case ClientboundSetEntityMotionPacket m -> known(m.id());
      case ClientboundAddEntityMotionPacket m -> known(m.id());
      case ClientboundAnimatePacket a -> {
        World.Seen e = known(a.getId());
        if (a.getAction() > ClientboundAnimatePacket.MAGIC_CRITICAL_HIT) odd("an animation that does not exist, the client ignores it", "" + a.getAction());
        // The client casts to Player before it wakes one up.
        if (e != null && a.getAction() == ClientboundAnimatePacket.WAKE_UP && e.type != EntityTypes.PLAYER) error("wakes up something that is no player, the client disconnects", e.type.toString());
      }
      case ClientboundSwingAnimationPacket a -> living(known(a.entityId()), "swings the arm of something that has none");
      case ClientboundDamageEventPacket d -> known(d.entityId()); // who did it may be out of sight
      case ClientboundProjectilePowerPacket q -> known(q.getId());
      case ClientboundMoveMinecartPacket m -> {
        World.Seen e = known(m.entityId());
        if (e != null && !net.minecraft.world.entity.vehicle.minecart.AbstractMinecart.class.isAssignableFrom(Game.entityClass.get(e.type))) odd("moves something as a minecart", e.type.toString());
      }
      case ClientboundSoundEntityPacket q -> known(q.getId());
      case ClientboundSetCameraPacket q -> known(number(q, "cameraId"));
      case ClientboundHurtAnimationPacket a -> known(a.id());
      case ClientboundSetEquipmentPacket q -> {
        World.Seen e = known(q.getEntity());
        if (e != null && !LivingEntity.class.isAssignableFrom(Game.entityClass.get(e.type))) error("equipment of something that wears none", e.type.toString());
        q.getSlots().forEach(s -> item(s.getSecond(), s.getFirst().getName()));
      }
      case ClientboundUpdateAttributesPacket u -> {
        World.Seen e = known(u.getEntityId());
        if (e == null) break;
        if (!DefaultAttributes.hasSupplier(e.type)) {
          error("attributes of something without them, the client fails", e.type.toString());
          break;
        }
        @SuppressWarnings("unchecked")
        var supplier = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) e.type);
        for (var s : u.getValues()) {
          if (!supplier.hasAttribute(s.attribute())) error("attribute the entity does not have", e.type + " " + s.attribute().getRegisteredName());
          Set<Identifier> ids = new HashSet<>();
          s.modifiers().forEach(m -> {
            if (!ids.add(m.id())) error("a modifier twice, the client fails", e.type + " " + m.id());
          });
        }
      }
      case ClientboundUpdateMobEffectPacket u -> {
        World.Seen e = known(u.getEntityId());
        if (e != null && !LivingEntity.class.isAssignableFrom(Game.entityClass.get(e.type))) error("effect on something not living", e.type.toString());
      }
      case ClientboundRemoveMobEffectPacket r -> known(r.entityId());
      case ClientboundSetPassengersPacket s -> {
        // ServerEntity.sendPairingData tells of both ends as each comes into sight, so either may not be there yet.
        if (!world.entities.containsKey(s.getVehicle())) {
          odd("riders of something the client does not have", "id " + s.getVehicle());
          break;
        }
        world.entities.values().forEach(e -> {
          if (e.vehicle == s.getVehicle()) e.vehicle = -1;
        });
        for (int i : s.getPassengers()) {
          World.Seen e = world.entities.get(i);
          if (e != null) e.vehicle = s.getVehicle();
        }
      }
      case ClientboundTakeItemEntityPacket t -> {
        known(t.itemId()); // for a collector out of sight the client takes its own player
      }
      case ClientboundSetEntityLinkPacket l -> {
        known(l.getSourceId()); // who holds the lead may come into sight later
      }
      default -> {
        // read and written again above; nothing more that a client could notice
      }
    }
  }

  private void data(ClientboundSetEntityDataPacket d) {
    World.Seen e = known(d.id());
    if (e == null) return;
    Set<Integer> ids = new HashSet<>();
    if (d.packedItems().isEmpty()) odd("entity data without a value", e.type.toString());
    for (SynchedEntityData.DataValue<?> v : d.packedItems()) {
      if (!ids.add(v.id())) error("entity data field twice", e.type + " field " + v.id());
      if (v.id() >= e.fields.length) {
        error("entity data field the entity does not have, the client fails", e.type + " field " + v.id() + " of " + e.fields.length);
        continue;
      }
      EntityDataSerializer<?> want = e.fields[v.id()];
      if (v.serializer() != want) {
        error("entity data field of the wrong type, the client fails", e.type + " field " + v.id() + " value " + v.value());
        continue;
      }
      if (v.value() instanceof ItemStack s) item(s, e.type + " field " + v.id());
      e.data.put(v.id(), v.value());
    }
  }

  // ------------------------------------------------------------------ the client's tick

  /** One twentieth of a second as the client does it: load, move, end of tick. */
  void tick() {
    if (state != State.PLAY || world == null || disconnected != null) return;
    ticks++;
    if (!loaded && chunksStarted && positioned && world.chunks.containsKey(World.key((int) Math.floor(pos.x) >> 4, (int) Math.floor(pos.z) >> 4))) {
      loaded = true;
      send(new ServerboundPlayerLoadedPacket());
    }
    if (positioned && !dead) sendPosition();
    send(ServerboundClientTickEndPacket.INSTANCE);
  }

  private void sendPosition() {
    boolean moved = pos.distanceToSqr(sentPos) > 4.0E-8 || ++sincePos >= 20;
    boolean turned = yaw != sentYaw || pitch != sentPitch;
    if (moved && turned) send(new ServerboundMovePlayerPacket.PosRot(pos, yaw, pitch, onGround, false));
    else if (moved) send(new ServerboundMovePlayerPacket.Pos(pos, onGround, false));
    else if (turned) send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, onGround, false));
    else if (onGround != sentGround) send(new ServerboundMovePlayerPacket.StatusOnly(onGround, false));
    if (moved) {
      sentPos = pos;
      sincePos = 0;
    }
    if (turned) {
      sentYaw = yaw;
      sentPitch = pitch;
    }
    sentGround = onGround;
  }

  /** Moves the body with vanilla's collision against the blocks received; falls unless flying. */
  void move(double dx, double dz, double up) {
    double dy;
    if (abilities.flying) {
      dy = up;
      fall = 0;
    } else {
      fall = onGround && up > 0 ? 0.42 : (fall - 0.08) * 0.98;
      dy = fall;
    }
    AABB box = new AABB(pos.x - 0.3, pos.y, pos.z - 0.3, pos.x + 0.3, pos.y + 1.8, pos.z + 0.3);
    double wantY = dy;
    List<VoxelShape> near = shapes(box.expandTowards(dx, dy, dz).inflate(1.0E-7));
    dy = Shapes.collide(Direction.Axis.Y, box, near, dy);
    box = box.move(0, dy, 0);
    double x = Shapes.collide(Direction.Axis.X, box, near, dx);
    box = box.move(x, 0, 0);
    double z = Shapes.collide(Direction.Axis.Z, box, near, dz);
    onGround = wantY < 0 && dy > wantY;
    if (dy != wantY) fall = 0;
    pos = pos.add(x, dy, z);
  }

  private List<VoxelShape> shapes(AABB a) {
    List<VoxelShape> out = new ArrayList<>();
    for (BlockPos q : BlockPos.betweenClosed((int) Math.floor(a.minX), (int) Math.floor(a.minY) - 1, (int) Math.floor(a.minZ), (int) Math.floor(a.maxX), (int) Math.floor(a.maxY), (int) Math.floor(a.maxZ))) {
      VoxelShape s = world.getBlockState(q).getCollisionShape(world, q);
      if (!s.isEmpty()) out.add(s.move(q.getX(), q.getY(), q.getZ()));
    }
    return out;
  }

  void look(Vec3 at) {
    Vec3 d = at.subtract(pos.add(0, 1.62, 0));
    yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
    pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
  }

  void command(String c) {
    send(new ServerboundChatCommandPacket(c));
  }

  /** The player's keys for signed chat; none in offline mode, as with the real client. */
  net.minecraft.world.entity.player.ProfileKeyPair chatKeys;
  private net.minecraft.network.chat.SignedMessageChain.Encoder signer;
  final Map<UUID, String> skins = new HashMap<>();

  private void startChatSession() {
    signer = null;
    if (chatKeys == null) return;
    var s = net.minecraft.network.chat.LocalChatSession.create(chatKeys);
    signer = s.createMessageEncoder(id);
    send(new ServerboundChatSessionUpdatePacket(s.asRemote().asData()));
  }

  private net.minecraft.network.chat.MessageSignature sign(String text, Instant now, long salt, net.minecraft.network.chat.LastSeenMessages seen) {
    return signer == null ? null : signer.pack(new SignedMessageBody(text, now, salt, seen));
  }

  void say(String text) {
    var u = lastSeen.generateAndApplyUpdate();
    Instant now = Instant.now();
    long salt = signer == null ? 0 : java.util.concurrent.ThreadLocalRandom.current().nextLong();
    send(new ServerboundChatPacket(text, now, salt, Optional.ofNullable(sign(text, now, salt, u.lastSeen())), u.update()));
  }

  /** A command with one message argument, signed as the real client does it. */
  void signedCommand(String command, String argument, String text) {
    var u = lastSeen.generateAndApplyUpdate();
    Instant now = Instant.now();
    long salt = java.util.concurrent.ThreadLocalRandom.current().nextLong();
    var s = sign(text, now, salt, u.lastSeen());
    var all = new net.minecraft.commands.arguments.ArgumentSignatures(s == null ? List.of() : List.of(new net.minecraft.commands.arguments.ArgumentSignatures.Entry(argument, s)));
    send(new ServerboundChatCommandSignedPacket(command, now, salt, all, u.update()));
  }

  void dig(BlockPos q, ServerboundPlayerActionPacket.Action a) {
    send(new ServerboundPlayerActionPacket(a, q, Direction.UP, a == ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK ? 0 : ++sequence));
  }

  void use(BlockPos q, Direction side) {
    Vec3 hit = Vec3.atCenterOf(q).add(side.getStepX() * 0.5, side.getStepY() * 0.5, side.getStepZ() * 0.5);
    look(hit);
    send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, q, false), ++sequence));
    send(ServerboundPunchPacket.INSTANCE);
  }

  HashedStack hashed(ItemStack s) {
    var ops = access.createSerializationContext(net.minecraft.util.HashOps.CRC32C_INSTANCE);
    HashedPatchMap.HashGenerator g = c -> c.encodeValue(ops).getOrThrow().asInt();
    return HashedStack.create(s, g);
  }

  void close() {
    if (wire != null) wire.close();
  }
}
