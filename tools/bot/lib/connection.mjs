// TCP connection with Minecraft framing, compression and AES-128-CFB8 encryption.
import net from 'net'
import zlib from 'zlib'
import { Cfb8 } from './crypto.mjs'
import { Writer, Reader, ProtoError } from './wire.mjs'

export const MAX_FRAME = 2097151
export const MAX_UNCOMPRESSED = 8388608

export class Connection {
  constructor ({ host, port, signal, connectTimeout = 5000, localAddress, socket = null }) {
    this.host = host
    this.port = port
    this.socket = null
    this.adoptedSocket = socket
    this.buf = Buffer.alloc(0)
    this.queue = []
    this.waiters = []
    this.error = null
    this.ended = false
    this.compression = -1
    this.decrypt = null
    this.encrypt = null
    this.closedByUser = false
    this.bytesRead = 0
    this.bytesWritten = 0
    this.packetsRead = 0
    this.packetsWritten = 0
    this.compressedFramesIn = 0
    this.compressedFramesOut = 0
    this.uncompressedFramesIn = 0
    this.uncompressedFramesOut = 0
    this.connectTimeout = connectTimeout
    this.localAddress = localAddress
    if (signal) {
      if (signal.aborted) this.destroy(new Error('aborted'))
      else signal.addEventListener('abort', () => this.destroy(new Error('aborted')), { once: true })
    }
  }

  _attach (sock) {
    try { sock.setNoDelay(true) } catch {}
    sock.on('data', (chunk) => {
      try {
        this.bytesRead += chunk.length
        this.onData(chunk)
      } catch (e) { this.destroy(e) }
    })
    sock.on('error', (err) => { this.destroy(err) })
    sock.on('close', () => { this.onClosed() })
  }

  connect () {
    if (this.adoptedSocket) {
      this.socket = this.adoptedSocket
      this._attach(this.socket)
      return Promise.resolve()
    }
    return new Promise((resolve, reject) => {
      if (this.ended) return reject(this.error || new Error('closed'))
      let settled = false
      const sock = net.createConnection({ host: this.host, port: this.port, localAddress: this.localAddress })
      this.socket = sock
      const timer = setTimeout(() => {
        if (!settled) { settled = true; const e = new Error(`connect timeout to ${this.host}:${this.port}`); this.destroy(e); reject(e) }
      }, this.connectTimeout)
      sock.on('connect', () => {
        clearTimeout(timer)
        if (!settled) { settled = true; resolve() }
      })
      sock.on('data', (chunk) => {
        try {
          this.bytesRead += chunk.length
          this.onData(chunk)
        } catch (e) { this.destroy(e) }
      })
      sock.on('error', (err) => {
        clearTimeout(timer)
        if (!settled) { settled = true; reject(err) }
        this.destroy(err)
      })
      sock.on('close', () => {
        clearTimeout(timer)
        if (!settled) { settled = true; reject(new Error('connection closed before connect')) }
        this.onClosed()
      })
    })
  }

  onClosed () {
    if (this.ended) return
    this.ended = true
    const err = this.error || new Error('connection closed')
    const waiters = this.waiters.splice(0)
    for (const w of waiters) { clearTimeout(w.timer); w.reject(err) }
  }

  destroy (err) {
    if (err && !this.error) this.error = err
    if (this.socket && !this.socket.destroyed) this.socket.destroy()
    this.onClosed()
  }

  close () {
    this.closedByUser = true
    this.destroy()
  }

  setCompression (threshold) {
    this.compression = threshold
  }

  startEncryption (key, iv, decrypt) {
    if (decrypt) this.decrypt = new Cfb8(key, iv, true)
    else this.encrypt = new Cfb8(key, iv, false)
  }

  onData (chunk) {
    if (this.decrypt) chunk = this.decrypt.update(chunk)
    this.buf = this.buf.length ? Buffer.concat([this.buf, chunk]) : chunk
    this.flushWaiters()
  }

  // Parse at most one complete frame from the buffer and return it, or null if incomplete.
  parseOneFrame () {
    if (this.buf.length === 0) return null
    let length, header
    const b0 = this.buf[0]
    if (b0 < 0x80) {
      if (b0 === 0) throw new ProtoError('frame length cannot be zero')
      length = b0; header = 1
    } else {
      if (this.buf.length < 2) return null
      const b1 = this.buf[1]
      if (b1 < 0x80) {
        length = (b0 & 0x7f) | (b1 << 7); header = 2
        if (length === 0) throw new ProtoError('frame length cannot be zero')
      } else {
        if (this.buf.length < 3) return null
        const b2 = this.buf[2]
        if (b2 >= 0x80) throw new ProtoError('frame length wider than 21-bit')
        length = (b0 & 0x7f) | ((b1 & 0x7f) << 7) | (b2 << 14); header = 3
        if (length === 0) throw new ProtoError('frame length cannot be zero')
      }
    }
    if (length > MAX_FRAME) throw new ProtoError(`frame too large: ${length}`)
    if (this.buf.length < header + length) return null
    let body = this.buf.subarray(header, header + length)
    this.buf = this.buf.subarray(header + length)
    if (this.buf.length === 0) this.buf = Buffer.alloc(0)
    if (this.compression >= 0) body = this.decompress(body)
    const r = new Reader(body)
    const id = r.varint()
    const payload = r.rest()
    this.packetsRead++
    return { id, payload }
  }

  decompress (body) {
    const r = new Reader(body)
    const declared = r.varint()
    if (declared === 0) { this.uncompressedFramesIn++; return r.rest() }
    this.compressedFramesIn++
    if (declared < 0) throw new ProtoError('negative decompressed length')
    if (declared < this.compression) throw new ProtoError(`badly compressed packet: ${declared} < threshold ${this.compression}`)
    if (declared > MAX_UNCOMPRESSED) throw new ProtoError('declared packet larger than protocol maximum')
    const compressed = r.rest()
    let out
    try {
      out = zlib.inflateSync(compressed, { maxOutputLength: MAX_UNCOMPRESSED })
    } catch (e) {
      throw new ProtoError('zlib inflate failed: ' + e.message)
    }
    if (out.length !== declared) throw new ProtoError(`decompressed length ${out.length} != declared ${declared}`)
    return out
  }

  flushWaiters () {
    while (this.waiters.length) {
      // A waiter that wants any packet can take one already queued.
      let matched = false
      for (let i = 0; i < this.waiters.length; i++) {
        const w = this.waiters[i]
        if (!w.filter && this.queue.length) {
          const pkt = this.queue.shift()
          this.waiters.splice(i, 1)
          clearTimeout(w.timer)
          w.resolve(pkt)
          matched = true
          break
        }
        if (w.filter) {
          const idx = this.queue.findIndex(w.filter)
          if (idx !== -1) {
            const pkt = this.queue.splice(idx, 1)[0]
            this.waiters.splice(i, 1)
            clearTimeout(w.timer)
            w.resolve(pkt)
            matched = true
            break
          }
        }
      }
      if (matched) continue
      // Parse one more frame, if there is one, using the current compression state.
      let pkt
      try { pkt = this.parseOneFrame() } catch (e) { this.destroy(e); return }
      if (!pkt) return
      let consumed = false
      for (let i = 0; i < this.waiters.length; i++) {
        const w = this.waiters[i]
        if (!w.filter || w.filter(pkt)) {
          this.waiters.splice(i, 1)
          clearTimeout(w.timer)
          w.resolve(pkt)
          consumed = true
          break
        }
      }
      if (!consumed) this.queue.push(pkt)
    }
  }

  // Wait for the next packet, optionally matching a predicate. Predicate packets are removed
  // from the queue; others are kept for later.
  next (timeout = 5000, filter = null) {
    while (true) {
      if (this.queue.length) {
        if (!filter) return Promise.resolve(this.queue.shift())
        const idx = this.queue.findIndex(filter)
        if (idx !== -1) return Promise.resolve(this.queue.splice(idx, 1)[0])
      }
      let pkt
      try { pkt = this.parseOneFrame() } catch (e) {
        this.destroy(e)
        return Promise.reject(e)
      }
      if (pkt) {
        if (!filter || filter(pkt)) return Promise.resolve(pkt)
        this.queue.push(pkt)
        continue
      }
      break
    }
    if (this.ended) return Promise.reject(this.error || new Error('connection closed'))
    return new Promise((resolve, reject) => {
      const waiter = { resolve, reject, filter, timer: null }
      waiter.timer = setTimeout(() => {
        const i = this.waiters.indexOf(waiter)
        if (i !== -1) this.waiters.splice(i, 1)
        reject(new Error('packet timeout'))
      }, timeout)
      this.waiters.push(waiter)
    })
  }

  encodeFrame (packetBuf) {
    let body = packetBuf
    if (this.compression >= 0) {
      if (this.compression > 0 && packetBuf.length < this.compression) {
        body = Buffer.concat([Buffer.from([0]), packetBuf])
        this.uncompressedFramesOut++
      } else {
        if (packetBuf.length > MAX_UNCOMPRESSED) throw new ProtoError('packet too large to compress')
        const w = new Writer()
        w.varint(packetBuf.length)
        const deflated = zlib.deflateSync(packetBuf)
        body = Buffer.concat([w.bytes(), deflated])
        this.compressedFramesOut++
      }
    }
    if (body.length > MAX_FRAME) throw new ProtoError(`frame body too large: ${body.length}`)
    const head = new Writer()
    head.varint(body.length)
    return Buffer.concat([head.bytes(), body])
  }

  sendPacketBuf (packetBuf) {
    if (this.ended) throw this.error || new Error('connection closed')
    if (packetBuf.length > MAX_UNCOMPRESSED) throw new ProtoError('packet too large')
    let frame = this.encodeFrame(packetBuf)
    if (this.encrypt) frame = this.encrypt.update(frame)
    this.bytesWritten += frame.length
    this.packetsWritten++
    this.socket.write(frame)
    return true
  }

  send (id, payloadWriterOrBuf) {
    let payload
    if (Buffer.isBuffer(payloadWriterOrBuf)) payload = payloadWriterOrBuf
    else if (payloadWriterOrBuf instanceof Writer) payload = payloadWriterOrBuf.bytes()
    else if (payloadWriterOrBuf === undefined) payload = Buffer.alloc(0)
    else throw new Error('bad payload')
    const w = new Writer()
    w.varint(id)
    if (payload.length) w.raw(payload)
    return this.sendPacketBuf(w.bytes())
  }
}
