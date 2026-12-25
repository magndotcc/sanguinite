// An RCON client for the end-to-end tests.
import assert from 'assert/strict'
import net from 'net'
import { until_ } from './client.mjs'

/** An RCON client that takes whole packets apart as Source's protocol says. */
export class Rcon {
  constructor (port) { this.got = []; this.buf = Buffer.alloc(0); this.closed = false; this.s = net.connect(port, '127.0.0.1'); this.s.setNoDelay(true); this.s.on('error', () => {}); this.s.on('close', () => { this.closed = true }); this.s.on('data', d => this.feed(d)) }
  feed (d) {
    this.buf = Buffer.concat([this.buf, d])
    while (this.buf.length >= 4 && this.buf.length >= 4 + this.buf.readInt32LE(0)) {
      const n = this.buf.readInt32LE(0)
      assert.equal(this.buf.readUInt16LE(2 + n), 0, 'two zero bytes at the end')
      this.got.push({ id: this.buf.readInt32LE(4), kind: this.buf.readInt32LE(8), text: this.buf.subarray(12, 2 + n).toString() })
      this.buf = this.buf.subarray(4 + n)
    }
  }
  static packet (id, kind, text) { const t = Buffer.from(text); const b = Buffer.alloc(14 + t.length); b.writeInt32LE(10 + t.length, 0); b.writeInt32LE(id, 4); b.writeInt32LE(kind, 8); t.copy(b, 12); return b }
  /** An answer comes within three seconds; only `save-all flush` waits for the disk, which others may keep busy. */
  async ask (id, kind, text) { const at = this.got.length; this.s.write(Rcon.packet(id, kind, text)); await until_(() => this.got.length > at || this.closed, /^\/?save-all flush/.test(text) ? 30000 : 3000, `an RCON answer to ${text}`); return this.got[at] }
}
