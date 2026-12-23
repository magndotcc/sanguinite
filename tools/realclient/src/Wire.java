import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.Arrays;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import javax.crypto.Cipher;

/** One TCP connection as the game frames it: length, compression, encryption. Never blocks on reading. */
final class Wire implements AutoCloseable {
  /** What came in does not follow the framing. A real client drops the connection here. */
  static final class Broken extends RuntimeException {
    Broken(String m) {
      super(m);
    }
  }

  /** Changes the raw bytes of the TCP stream on their way in; used to prove that the client notices. */
  interface Tamper {
    void change(byte[] data, int from, int to, long streamOffset);
  }

  private final SocketChannel channel;
  private byte[] buf = new byte[1 << 16];
  private int start;
  private int end;
  private boolean eof;
  private int threshold = -1;
  private Cipher decrypt;
  private Cipher encrypt;
  private final Inflater inflater = new Inflater();
  private final Deflater deflater = new Deflater();
  private final ByteBuffer chunk = ByteBuffer.allocate(1 << 16);
  long bytesIn;
  long framesCompressed;
  long framesPlain;
  Tamper tamper;

  Wire(String host, int port) throws IOException {
    channel = SocketChannel.open(new InetSocketAddress(host, port));
    channel.setOption(StandardSocketOptions.TCP_NODELAY, true);
    channel.configureBlocking(false);
  }

  void compression(int threshold) {
    this.threshold = threshold;
  }

  /** From here on both directions are encrypted. Bytes already here but not yet read are decrypted too. */
  void encryption(Cipher decrypt, Cipher encrypt) {
    this.decrypt = decrypt;
    this.encrypt = encrypt;
    if (end > start) {
      byte[] left = decrypt.update(buf, start, end - start);
      System.arraycopy(left, 0, buf, start, left.length);
    }
  }

  boolean encrypted() {
    return decrypt != null;
  }

  int unread() {
    return end - start;
  }

  private void fill() throws IOException {
    while (!eof) {
      chunk.clear();
      int n;
      try {
        n = channel.read(chunk);
      } catch (IOException e) {
        eof = true; // reset by the server
        return;
      }
      if (n < 0) eof = true;
      if (n <= 0) return;
      byte[] d = chunk.array();
      if (tamper != null) tamper.change(d, 0, n, bytesIn);
      bytesIn += n;
      if (decrypt != null) {
        d = decrypt.update(d, 0, n);
        n = d.length;
      }
      if (end + n > buf.length) {
        int have = end - start;
        byte[] to = have + n > buf.length ? new byte[Math.max(buf.length * 2, have + n)] : buf;
        System.arraycopy(buf, start, to, 0, have);
        buf = to;
        start = 0;
        end = have;
      }
      System.arraycopy(d, 0, buf, end, n);
      end += n;
      if (end - start > 1 << 22) return;
    }
  }

  /** The next packet (id and body), or null when none is complete yet. */
  byte[] next() throws IOException {
    byte[] f = frame();
    if (f != null) return f;
    fill();
    return frame();
  }

  /** True when the server closed the connection and everything it sent has been read. */
  boolean ended() {
    return eof;
  }

  private byte[] frame() {
    int p = start;
    int len = 0;
    for (int i = 0; ; i++) {
      if (i == 3) throw new Broken("length wider than 21-bit");
      if (p == end) return null;
      byte b = buf[p++];
      len |= (b & 127) << 7 * i;
      if (b >= 0) {
        if (i > 0 && b == 0) throw new Broken("frame length written with more bytes than needed");
        break;
      }
    }
    if (len == 0) throw new Broken("frame of length 0");
    if (end - p < len) return null;
    int stop = p + len;
    start = stop;
    if (threshold < 0) {
      framesPlain++;
      return Arrays.copyOfRange(buf, p, stop);
    }
    int size = 0;
    for (int i = 0; ; i++) {
      if (i == 5 || p == stop) throw new Broken("bad uncompressed size");
      byte b = buf[p++];
      size |= (b & 127) << 7 * i;
      if (b >= 0) break;
    }
    if (size == 0) {
      if (stop - p >= threshold) throw new Broken("a packet of " + (stop - p) + " bytes was not compressed, threshold " + threshold);
      framesPlain++;
      return Arrays.copyOfRange(buf, p, stop);
    }
    framesCompressed++;
    if (size < threshold) throw new Broken("compressed a packet of " + size + " bytes, below the threshold " + threshold);
    if (size > 8388608) throw new Broken("packet of " + size + " bytes, more than 8388608");
    byte[] out = new byte[size];
    try {
      inflater.reset();
      inflater.setInput(buf, p, stop - p);
      int n = 0;
      while (n < size) {
        int k = inflater.inflate(out, n, size - n);
        if (k == 0) break;
        n += k;
      }
      if (n == size && !inflater.finished()) inflater.inflate(new byte[1]);
      if (n != size || !inflater.finished() || inflater.getRemaining() != 0)
        throw new Broken("compressed packet: got " + n + " of " + size + " bytes, finished " + inflater.finished() + ", left over " + inflater.getRemaining());
    } catch (java.util.zip.DataFormatException e) {
      throw new Broken("compressed packet: " + e.getMessage());
    }
    return out;
  }

  private static void varInt(ByteArrayOutputStream o, int v) {
    while ((v & ~127) != 0) {
      o.write(v & 127 | 128);
      v >>>= 7;
    }
    o.write(v);
  }

  void send(byte[] packet) throws IOException {
    ByteArrayOutputStream body = new ByteArrayOutputStream(packet.length + 8);
    if (threshold < 0) {
      body.write(packet);
    } else if (packet.length < threshold) {
      varInt(body, 0);
      body.write(packet);
    } else {
      varInt(body, packet.length);
      deflater.reset();
      deflater.setInput(packet);
      deflater.finish();
      byte[] tmp = new byte[8192];
      while (!deflater.finished()) body.write(tmp, 0, deflater.deflate(tmp));
    }
    ByteArrayOutputStream all = new ByteArrayOutputStream(body.size() + 5);
    varInt(all, body.size());
    body.writeTo(all);
    byte[] d = all.toByteArray();
    if (encrypt != null) d = encrypt.update(d);
    ByteBuffer b = ByteBuffer.wrap(d);
    try {
      long limit = System.nanoTime() + 5_000_000_000L;
      while (b.hasRemaining()) {
        if (channel.write(b) == 0) {
          if (System.nanoTime() > limit) throw new Broken("the server stopped reading");
          Thread.onSpinWait();
        }
      }
    } catch (IOException e) {
      if (!eof) fill();
      eof = true;
    }
  }

  @Override
  public void close() {
    try {
      channel.close();
    } catch (IOException e) {
      // nothing left to close
    }
    inflater.end();
    deflater.end();
  }
}
