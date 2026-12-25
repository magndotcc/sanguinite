// Bots that cost little: they log in as a client does, then read only the frames they must answer.
// One worker thread drives its share of them; measure.mjs starts the workers and adds up what they saw.
import net from 'net'
import zlib from 'zlib'
import crypto from 'crypto'
import { parentPort, workerData } from 'worker_threads'
import { Writer, Reader } from '../bot/lib/wire.mjs'
import * as P from '../bot/lib/packets.mjs'

const C = P.ID.play.s2c
const WALK = 0.21585 // blocks a tick, vanilla's walking speed

function frame (id, writer, compressed) {
  const w = new Writer()
  if (compressed) w.varint(0)
  w.varint(id)
  if (writer) w.raw(writer.bytes())
  const body = w.bytes()
  const head = new Writer(); head.varint(body.length)
  return Buffer.concat([head.bytes(), body])
}

class LightBot {
  constructor (n, opts) {
    this.n = n; this.opts = opts
    this.state = 'login'; this.compress = false; this.noted = false
    this.rest = null
    this.bytes = 0; this.sent = 0; this.frames = 0; this.bigBytes = 0
    this.chunks = 0; this.corrections = 0
    this.at = null; this.home = null; this.age = 0
    this.joined = false; this.closed = false; this.error = null
    this.time0 = null; this.time1 = null
    this.kinds = new Float64Array(1024) // by packet: how many, and how many bytes; the last pair is of compressed ones, which stay unread
  }

  connect () {
    this.started = performance.now()
    return new Promise(resolve => {
      this.settle = resolve
      const s = this.socket = net.createConnection({ host: '127.0.0.1', port: this.opts.port })
      s.setNoDelay(true)
      s.on('connect', () => {
        this.send('handshake', 'intention', P.handshake(P.PROTOCOL, '127.0.0.1', this.opts.port, 2))
        this.send('login', 'hello', P.hello('B' + this.n, crypto.createHash('md5').update('bench' + this.n).digest()))
      })
      s.on('data', d => { try { this.data(d) } catch (e) { this.fail(e) } })
      s.on('error', e => this.fail(e))
      s.on('close', () => this.fail(new Error('closed by the server in ' + this.state)))
    })
  }

  fail (e) {
    if (this.closed) return
    this.closed = true; this.error = e.message
    this.socket.destroy(); this.settle()
  }

  send (state, name, w) {
    const b = frame(P.ID[state].c2s[name], w, this.compress)
    this.sent += b.length
    this.socket.write(b)
  }

  data (d) {
    this.bytes += d.length
    let b = this.rest ? Buffer.concat([this.rest, d]) : d
    let at = 0
    while (at < b.length) {
      // The frame's length, one to three bytes.
      let len = 0; let p = at; let shift = 0; let whole = false
      while (p < b.length && shift < 21) { const x = b[p++]; len |= (x & 127) << shift; shift += 7; if (x < 128) { whole = true; break } }
      if (!whole || p + len > b.length) break
      this.frame(b, p, p + len)
      at = p + len
    }
    this.rest = at < b.length ? Buffer.from(b.subarray(at)) : null
  }

  frame (b, p, end) {
    this.frames++; const whole = end - p
    if (this.compress) {
      if (b[p] === 0) p++
      else {
        this.bigBytes += end - p
        // In play, everything that matters is short, but for the first packet of all.
        if (this.state === 'play' && this.login) { this.kinds[1022]++; this.kinds[1023] += whole; return }
        while (b[p++] >= 128);
        b = zlib.inflateSync(b.subarray(p, end)); p = 0; end = b.length
      }
    }
    let id = b[p++]
    if (id >= 128) id = (id & 127) | b[p++] << 7
    if (this.state === 'play') { this.kinds[id * 2]++; this.kinds[id * 2 + 1] += whole }
    this.packet(id, b, p, end)
  }

  packet (id, b, p, end) {
    if (this.state === 'play') {
      switch (id) {
        case C.login: this.login = true; break
        case C.keep_alive: this.send('play', 'keep_alive', raw(b, p, end)); break
        case C.ping: this.send('play', 'pong', raw(b, p, end)); break
        case C.chunk_batch_finished: {
          this.chunks += new Reader(b.subarray(p, end)).varint()
          this.lastChunk = performance.now()
          this.send('play', 'chunk_batch_received', P.chunkBatchReceived(this.opts.batch))
          break
        }
        case C.player_position: {
          const m = P.decodePlayerPosition(b.subarray(p, end))
          this.send('play', 'accept_teleportation', P.acceptTeleportation(m.teleportId, m.x, m.y, m.z, m.yaw, m.pitch))
          if (this.joined) this.corrections++
          else { this.send('play', 'player_loaded'); this.joined = true; this.joinMs = performance.now() - this.started; this.settle() }
          this.at = { x: m.x, y: m.y, z: m.z }; this.home = { ...this.at }
          break
        }
        case C.set_time: {
          const now = performance.now(); const t = Number(b.readBigInt64BE(p))
          if (this.time0 === null) this.time0 = [t, now]
          this.time1 = [t, now]
          break
        }
        case C.disconnect: this.fail(new Error('kicked: ' + b.subarray(p, end).toString('latin1').replace(/[^ -~]+/g, ' ').slice(0, 120))); break
      }
      return
    }
    const name = P.packetName(this.state, 's2c', id)
    const body = b.subarray(p, end)
    if (this.state === 'login') {
      if (name === 'setup_compression') this.noted = true
      else if (name === 'apply_options') this.send('login', 'options_applied')
      else if (name === 'login_finished') {
        const f = P.decodeLoginFinished(body)
        this.send('login', 'login_acknowledged')
        if (this.noted && f.options & 2) this.compress = true
        this.state = 'configuration'
        this.send('configuration', 'client_information', P.clientInformation({ viewDistance: this.opts.view }))
      } else if (name === 'login_disconnect') this.fail(new Error('login refused: ' + body.toString('latin1').replace(/[^ -~]+/g, ' ').slice(0, 120)))
      else if (name === 'key') this.fail(new Error('the server wants an account'))
      return
    }
    if (name === 'select_known_packs') this.send('configuration', 'select_known_packs', P.selectKnownPacks(P.decodeSelectKnownPacks(body).packs)) // as a real client: it has them
    else if (name === 'keep_alive') this.send('configuration', 'keep_alive', raw(b, p, end))
    else if (name === 'ping') this.send('configuration', 'pong', raw(b, p, end))
    else if (name === 'code_of_conduct') this.send('configuration', 'accept_code_of_conduct')
    else if (name === 'finish_configuration') { this.send('configuration', 'finish_configuration'); this.state = 'play' } else if (name === 'disconnect') this.fail(new Error('kicked: ' + body.toString('latin1').replace(/[^ -~]+/g, ' ').slice(0, 120)))
  }

  // One client tick: `spread` walks straight away from the others, `crowd` walks a small circle.
  step (mode) {
    if (!this.joined || this.closed) return
    if (mode !== 'stand') {
      this.age++
      if (mode === 'spread') {
        const a = this.n * 2.399963229728653 // the golden angle
        this.at.x += Math.cos(a) * WALK; this.at.z += Math.sin(a) * WALK
      } else {
        const a = this.age * WALK / 3 + this.n
        this.at.x = this.home.x + Math.cos(a) * 3; this.at.z = this.home.z + Math.sin(a) * 3
      }
      this.send('play', 'move_player_pos_rot', P.movePlayerPosRot(this.at.x, this.at.y, this.at.z, this.age % 360, 0, 1))
    }
    this.send('play', 'client_tick_end')
  }

  count () { return { bytes: this.bytes, sent: this.sent, frames: this.frames, bigBytes: this.bigBytes, chunks: this.chunks, corrections: this.corrections } }
}
function raw (b, p, end) { const w = new Writer(); w.raw(b.subarray(p, end)); return w }

// ---- the worker
const { ids, opts } = workerData
const bots = ids.map(n => new LightBot(n, opts))
let mode = 'stand'; let lags = []; let due = performance.now() + 50
function tick () {
  const now = performance.now()
  lags.push(now - due)
  due = Math.max(due + 50, now - 200)
  for (const b of bots) b.step(mode)
  setTimeout(tick, Math.max(0, due - performance.now()))
}
setTimeout(tick, 50)
parentPort.on('message', async m => {
  if (m.do === 'join') {
    const all = bots.map((b, i) => new Promise(r => setTimeout(r, m.gap * (m.stride * i + m.first))).then(() => b.connect()))
    await Promise.all(all)
  }
  if (m.do === 'mode') mode = m.mode
  if (m.do === 'mark') { lags = []; for (const b of bots) { b.time0 = null; b.kinds.fill(0); b.before = b.count() } }
  if (m.do === 'close') { for (const b of bots) { b.closed = true; b.socket?.destroy() } parentPort.postMessage({ id: m.id }); process.exit(0) }
  lags.sort((a, b) => a - b)
  parentPort.postMessage({
    id: m.id, lagP99: lags[Math.floor(lags.length * 0.99)] ?? 0, kinds: bots.reduce((a, b) => a.map((v, i) => v + b.kinds[i]), new Float64Array(1024)),
    bots: bots.map(b => {
      const c = b.count(); const o = b.before ?? {}
      const during = Object.fromEntries(Object.entries(c).map(([k, v]) => [k, v - (o[k] ?? 0)]))
      const tps = b.time0 && b.time1[1] - b.time0[1] > 3000 ? (b.time1[0] - b.time0[0]) / (b.time1[1] - b.time0[1]) * 1000 : null
      return { n: b.n, joined: b.joined, closed: b.closed, error: b.error, joinMs: b.joinMs, started: b.started + performance.timeOrigin, lastChunk: b.lastChunk && b.lastChunk + performance.timeOrigin, at: b.at, total: c, during, tps }
    })
  })
})
