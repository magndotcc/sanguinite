import com.mojang.authlib.GameProfile;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.RemoteChatSession;
import net.minecraft.util.SignatureValidator;
import net.minecraft.world.entity.player.ProfileKeyPair;
import net.minecraft.world.entity.player.ProfilePublicKey;

/** A made-up session service on this machine: it stands for Mojang's, and nothing leaves the machine. */
final class Keys implements Client.Sessions, AutoCloseable {
  /** The made-up service's key, as every client gets it from Mojang. */
  static SignatureValidator service;

  final KeyPair key = pair();
  final HttpServer http;
  final Map<String, UUID> accounts = new HashMap<>();
  final Map<String, String> joined = new ConcurrentHashMap<>();
  volatile int asked;

  Keys() throws Exception {
    http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    http.createContext("/session/minecraft/hasJoined", this::hasJoined);
    http.createContext("/discovery", x -> answer(x, 200, "{\"discovery\":{\"authentication\":{\"endpoints\":{\"getPublicKeys\":{\"uri\":\"" + url("/publickeys") + "\"}}}}}"));
    String k = Base64.getEncoder().encodeToString(key.getPublic().getEncoded());
    http.createContext("/publickeys", x -> answer(x, 200, "{\"profilePropertyKeys\":[{\"publicKey\":\"" + k + "\"}],\"playerCertificateKeys\":[{\"publicKey\":\"" + k + "\"}]}"));
    http.start();
    service = SignatureValidator.from(key.getPublic(), "SHA1withRSA");
  }

  static KeyPair pair() throws GeneralSecurityException {
    KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
    g.initialize(2048);
    return g.generateKeyPair();
  }

  String url(String path) {
    return "http://127.0.0.1:" + http.getAddress().getPort() + path;
  }

  private static void answer(HttpExchange x, int status, String text) throws IOException {
    byte[] b = text.getBytes(StandardCharsets.UTF_8);
    x.getResponseHeaders().add("Content-Type", "application/json");
    x.sendResponseHeaders(status, b.length == 0 ? -1 : b.length);
    if (b.length > 0) x.getResponseBody().write(b);
    x.close();
  }

  private void hasJoined(HttpExchange x) throws IOException {
    asked++;
    Map<String, String> q = new HashMap<>();
    for (String p : x.getRequestURI().getRawQuery().split("&")) {
      String[] kv = p.split("=", 2);
      q.put(kv[0], URLDecoder.decode(kv[1], StandardCharsets.UTF_8));
    }
    String name = q.get("username");
    if (name == null || !accounts.containsKey(name) || !String.valueOf(q.get("serverId")).equals(joined.get(name))) {
      answer(x, 204, "");
      return;
    }
    answer(x, 200, "{\"id\":\"" + accounts.get(name).toString().replace("-", "") + "\",\"name\":\"" + name + "\",\"properties\":[{\"name\":\"textures\",\"value\":\"" + textures(name) + "\",\"signature\":\"c2ln\"}]}");
  }

  static String textures(String name) {
    return Base64.getEncoder().encodeToString(("{\"profileName\":\"" + name + "\",\"textures\":{}}").getBytes(StandardCharsets.UTF_8));
  }

  @Override
  public void join(String name, String digest) {
    joined.put(name, digest);
  }

  /** The key pair for signed chat that Mojang gives a player. */
  ProfileKeyPair chatKeys(UUID player) throws GeneralSecurityException {
    KeyPair own = pair();
    Instant until = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS);
    byte[] pub = own.getPublic().getEncoded();
    Signature s = Signature.getInstance("SHA1withRSA");
    s.initSign(key.getPrivate());
    s.update(ByteBuffer.allocate(24 + pub.length).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).putLong(until.toEpochMilli()).put(pub).array());
    return new ProfileKeyPair(own.getPrivate(), new ProfilePublicKey(new ProfilePublicKey.Data(until, own.getPublic(), s.sign())), until);
  }

  static RemoteChatSession validate(RemoteChatSession.Data d, GameProfile p) {
    if (service == null) return null;
    try {
      return d.validate(p, service);
    } catch (ProfilePublicKey.ValidationException e) {
      return null;
    }
  }

  @Override
  public void close() {
    http.stop(0);
  }
}
