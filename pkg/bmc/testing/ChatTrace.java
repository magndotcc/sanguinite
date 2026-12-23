// Records what vanilla's own chat classes answer to random input, for pkg/bmc/chat_tests.blood.
// java -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/bmc/testing/ChatTrace.java OUT.tsv
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Instant;
import java.util.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.*;
import net.minecraft.world.entity.player.ProfilePublicKey;

public class ChatTrace {
  static final HexFormat HEX = HexFormat.of();
  static final Random R = new Random(2641);
  static PrintWriter out;

  /** Signature number k: any fixed bytes will do, as only equality and the checksum count. */
  static MessageSignature sig(int k) {
    byte[] b = new byte[256];
    for (int j = 0; j < 256; j++) b[j] = (byte) (k * 131 + j * 17 + (k >> 3) * j);
    return new MessageSignature(b);
  }

  static String ids(List<Integer> l) { return l.isEmpty() ? "-" : String.join(",", l.stream().map(String::valueOf).toList()); }

  static void windows() {
    for (int run = 0; run < 400; run++) {
      out.println("window");
      var v = new LastSeenMessagesValidator(20);
      var all = new ArrayList<Integer>(Collections.nCopies(20, -1)); // what the client was sent, by place
      var acked = new HashSet<Integer>();
      int next = 0, last = -1;
      for (int step = 0; step < 40; step++) {
        int kind = R.nextInt(10);
        if (kind < 5) {
          int k = R.nextInt(8) == 0 && last >= 0 ? last : next++;
          v.addPending(sig(k));
          if (k != last) { all.add(k); last = k; }
          out.println("add\t" + k + "\t" + v.trackedMessagesCount());
          continue;
        }
        int room = all.size() - 20;
        int offset = R.nextInt(12) == 0 ? room + 1 + R.nextInt(3) : R.nextInt(25) == 0 ? -1 : R.nextInt(room + 1);
        if (kind == 5) {
          boolean ok = true;
          try { v.applyOffset(offset); } catch (LastSeenMessagesValidator.ValidationException e) { ok = false; }
          out.println("offset\t" + offset + "\t" + (ok ? "ok" : "bad"));
          if (!ok) break;
          all.subList(0, offset).clear();
          continue;
        }
        var bits = new BitSet();
        var seen = new ArrayList<Integer>();
        for (int i = 0; i < 20; i++) {
          int at = i + Math.max(0, Math.min(offset, room));
          int k = all.get(at);
          boolean set = k >= 0 && (acked.contains(k) || R.nextInt(3) > 0);
          if (R.nextInt(400) == 0) set = !set;
          if (set) { bits.set(i); if (k >= 0) seen.add(k); }
        }
        if (R.nextInt(60) == 0) bits.set(20 + R.nextInt(4));
        byte sum = new LastSeenMessages(seen.stream().map(ChatTrace::sig).toList()).computeChecksum();
        if (R.nextInt(5) == 0) sum = 0; else if (R.nextInt(40) == 0) sum++;
        String got;
        try {
          var r = v.applyUpdate(new LastSeenMessages.Update(offset, bits, sum));
          var back = new ArrayList<Integer>();
          for (var e : r.entries()) for (int k : all) if (k >= 0 && sig(k).equals(e)) { back.add(k); break; }
          got = "ok\t" + ids(back);
        } catch (LastSeenMessagesValidator.ValidationException e) { got = "bad\t-"; }
        byte[] raw = Arrays.copyOf(bits.toByteArray(), 3);
        out.println("update\t" + offset + "\t" + HEX.formatHex(raw) + "\t" + sum + "\t" + got);
        if (got.startsWith("bad")) break;
        all.subList(0, offset).clear();
        for (int i = 0; i < 20; i++) if (bits.get(i)) acked.add(all.get(i)); else all.set(i, -1);
      }
    }
  }

  static void caches() {
    for (int run = 0; run < 30; run++) {
      out.println("cache");
      var c = MessageSignatureCache.createDefault();
      int next = 0;
      for (int step = 0; step < 60; step++) {
        var seen = new LinkedHashSet<Integer>();
        for (int i = R.nextInt(21); i > 0 && next > 0; i--) seen.add(Math.max(0, next - 1 - R.nextInt(R.nextInt(4) == 0 ? 200 : 25)));
        int k = R.nextInt(6) == 0 && next > 0 ? R.nextInt(next) : next++;
        seen.remove(k);
        var body = new SignedMessageBody("", Instant.EPOCH, 0, new LastSeenMessages(seen.stream().map(ChatTrace::sig).toList()));
        c.push(body, sig(k));
        var places = new ArrayList<Integer>();
        for (int j = Math.max(0, next - 150); j < next; j++) places.add(c.pack(sig(j)));
        out.println("push\t" + ids(new ArrayList<>(seen)) + "\t" + k + "\t" + Math.max(0, next - 150) + "\t" + ids(places));
      }
    }
  }

  static String text() {
    var s = new StringBuilder();
    for (int i = R.nextInt(40); i > 0; i--) s.append(R.nextInt(4) == 0 ? new String[] {"é", "ß", "漢", "😀", "\u2028"}[R.nextInt(5)] : String.valueOf((char) (32 + R.nextInt(95))));
    return s.toString();
  }

  static void chains() throws Exception {
    var gen = KeyPairGenerator.getInstance("RSA"); gen.initialize(2048);
    KeyPair mojang = gen.generateKeyPair(), other = gen.generateKeyPair();
    for (int run = 0; run < 24; run++) {
      KeyPair own = gen.generateKeyPair();
      UUID player = new UUID(R.nextLong(), R.nextLong()), session = new UUID(R.nextLong(), R.nextLong());
      long expires = run % 8 == 7 ? 1_000_000L : 4_000_000_000_000L + R.nextInt(100000);
      var payload = java.nio.ByteBuffer.allocate(24 + own.getPublic().getEncoded().length).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).putLong(expires).put(own.getPublic().getEncoded()).array();
      var signer = Signature.getInstance("SHA1withRSA"); signer.initSign((run % 6 == 5 ? other : mojang).getPrivate()); signer.update(payload);
      var data = new ProfilePublicKey.Data(Instant.ofEpochMilli(expires), own.getPublic(), signer.sign());
      SignatureValidator services = SignatureValidator.from(mojang.getPublic(), "SHA1withRSA");
      ProfilePublicKey key = null;
      try { key = ProfilePublicKey.createValidated(services, player, data); } catch (ProfilePublicKey.ValidationException e) { }
      out.println("chain\t" + HEX.formatHex(mojang.getPublic().getEncoded()) + "\t" + player.toString().replace("-", "") + "\t" + session.toString().replace("-", "") + "\t" + expires + "\t"
        + HEX.formatHex(own.getPublic().getEncoded()) + "\t" + HEX.formatHex(data.keySignature()) + "\t" + (key != null ? "ok" : "bad"));
      if (key == null) continue;
      var encoder = new SignedMessageChain(player, session).encoder(Signer.from(own.getPrivate(), "SHA256withRSA"));
      var decoder = new SignedMessageChain(player, session).decoder(key);
      long time = 1_700_000_000_000L + R.nextInt(1_000_000);
      for (int step = 0; step < 14; step++) {
        time += R.nextInt(3) == 0 ? 0 : R.nextInt(5000);
        var seen = new ArrayList<Integer>();
        for (int i = R.nextInt(4) == 0 ? 20 : R.nextInt(4); i > 0; i--) seen.add(R.nextInt(1000));
        var last = new LastSeenMessages(seen.stream().map(ChatTrace::sig).toList());
        long at = R.nextInt(40) == 0 ? time - 1 - R.nextInt(5000) : time;
        var body = new SignedMessageBody(text(), Instant.ofEpochMilli(at), R.nextLong(), last);
        MessageSignature s = encoder.pack(body);
        String said = body.content();
        int wrong = R.nextInt(60);
        if (wrong == 0) said = said + "!";
        if (wrong == 1) s = null;
        if (wrong == 2) encoder.pack(body); // the client skipped a link
        var sent = new SignedMessageBody(said, body.timeStamp(), body.salt(), last);
        String got;
        try { got = String.valueOf(decoder.unpack(s, sent).link().index()); }
        catch (SignedMessageChain.DecodeException e) { got = ((TranslatableContents) e.getComponent().getContents()).getKey(); }
        out.println("message\t" + (s == null ? "-" : HEX.formatHex(s.bytes())) + "\t" + HEX.formatHex(said.getBytes(StandardCharsets.UTF_8)) + "\t" + at + "\t" + body.salt() + "\t" + ids(seen) + "\t" + got);
      }
    }
  }

  public static void main(String[] a) throws Exception {
    out = new PrintWriter(a[0], StandardCharsets.UTF_8);
    windows(); caches(); chains();
    out.close();
  }
}
