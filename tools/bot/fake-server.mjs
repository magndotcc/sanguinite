// Tiny fake Minecraft 26.4.1 server that replays correct and deliberately wrong packets for
// tools/bot/selftest.mjs. Not a game server: just enough protocol to exercise every scenario.
import fs from 'fs'
import net from 'net'
import path from 'path'
import crypto from 'crypto'
import { Connection } from './lib/connection.mjs'
import { Writer, Reader, readNbt, writeNbt, packBlockPos, unpackBlockPos, uuidToBytes, bytesToUuid } from './lib/wire.mjs'
import * as P from './lib/packets.mjs'

const manifestPath = path.join(path.dirname(new URL(import.meta.url).pathname), 'expected-26.4.1.json')
const EXPECTED = JSON.parse(fs.readFileSync(manifestPath, 'utf8'))

function utf16be (text) {
  const units = []
  for (const ch of text) {
    const cp = ch.codePointAt(0)
    if (cp <= 0xffff) units.push(cp)
    else { const v = cp - 0x10000; units.push(0xd800 + (v >> 10), 0xdc00 + (v & 0x3ff)) }
  }
  const b = Buffer.alloc(2 * units.length)
  for (let i = 0; i < units.length; i++) b.writeUInt16BE(units[i], i * 2)
  return b
}
function legacyResponse (kind, version, motd, online, max) {
  const text = kind === 'v0' ? `${motd}\u00a7${online}\u00a7${max}` : `\u00a71\0` + `127\0${version}\0${motd}\0${online}\0${max}`
  const body = utf16be(text)
  const out = Buffer.alloc(3 + body.length)
  out[0] = 0xff
  out.writeUInt16BE(body.length / 2, 1)
  body.copy(out, 3)
  return out
}

function buildChunkPacket () {
  const sections = []
  for (let i = 0; i < 24; i++) {
    const w = new Writer()
    if (i === 8) {
      w.i16(256); w.i16(0)
      // 4-bit block palette [air=0, stone=1], bottom layer (local y=0) stone.
      w.u8(4); w.varint(2); w.varint(0); w.varint(1)
      for (let j = 0; j < 256; j++) w.i64(j < 16 ? 0x1111111111111111n : 0n)
      w.u8(0); w.varint(0) // single biome 0
    } else {
      w.i16(0); w.i16(0)
      w.u8(0); w.varint(0) // air
      w.u8(0); w.varint(0) // biome
    }
    sections.push(w.bytes())
  }
  const allSections = Buffer.concat(sections)
  const pw = new Writer()
  pw.i32(0); pw.i32(0)
  // 3 heightmaps, 37 longs each for 24 sections (-64..320).
  pw.varint(3)
  for (const kind of [1, 4, 5]) {
    pw.varint(kind); pw.varint(37)
    for (let i = 0; i < 37; i++) pw.i64(0n)
  }
  pw.byteArray(allSections)
  pw.varint(0) // block entities
  // Light: sky mask with 2 layers, no block light.
  pw.byteArray(Buffer.from([0x03]))
  pw.byteArray(Buffer.alloc(0))
  pw.byteArray(Buffer.alloc(0))
  pw.byteArray(Buffer.alloc(0))
  pw.varint(2)
  pw.byteArray(Buffer.alloc(2048))
  pw.byteArray(Buffer.alloc(2048))
  pw.varint(0)
  return pw.bytes()
}

// The block at `pos` turned into `state` and the one below into dirt, in one packet.
function sectionUpdate (pos, state) {
  const w = new Writer()
  const at = v => BigInt(Math.floor(v / 16))
  w.i64((at(pos.x) & 0x3fffffn) << 42n | (at(pos.z) & 0x3fffffn) << 20n | (at(pos.y) & 0xfffffn))
  const entry = (y, s) => w.varlong(BigInt(s) << 12n | BigInt((pos.x & 15) << 8 | (pos.z & 15) << 4 | (y & 15)))
  const both = (pos.y & 15) > 0
  w.varint(both ? 2 : 1)
  entry(pos.y, state)
  if (both) entry(pos.y - 1, 10)
  return w
}

function buildChunkPacketBad () {
  const pw = new Writer()
  pw.i32(0); pw.i32(0); pw.varint(0) // no heightmaps also invalid
  pw.byteArray(Buffer.from([0x00, 0x00, 0x00])) // truncated section bytes
  pw.varint(0)
  pw.byteArray(Buffer.alloc(0)); pw.byteArray(Buffer.alloc(0)); pw.byteArray(Buffer.alloc(0)); pw.byteArray(Buffer.alloc(0))
  pw.varint(0); pw.varint(0)
  return pw.bytes()
}

export class FakeServer {
  constructor (opts = {}) {
    this.opts = { host: '127.0.0.1', port: 0, fault: null, threshold: 256, compression: true, onlineMode: false, keepAliveIntervalMs: 100, ...opts }
    this.clients = new Set()
    this.nextEntityId = 1
    this.server = null
    this.port = 0
    this.gameTime = 1000n
    this.crashed = false
  }

  async start () {
    this.server = net.createServer((sock) => this._onSocket(sock))
    await new Promise((resolve, reject) => {
      this.server.once('error', reject)
      this.server.listen(this.opts.port, this.opts.host, () => { this.port = this.server.address().port; resolve() })
    })
    return this
  }

  crash () {
    if (this.crashed) return
    this.crashed = true
    for (const c of [...this.clients]) { try { c.conn.destroy(new Error('fake server crashed')) } catch {} }
    try { this.server.close() } catch {}
  }

  async close () {
    for (const c of [...this.clients]) { try { c.cleanup(true) } catch {} }
    await new Promise(resolve => { try { this.server.close(() => resolve()) } catch { resolve() } })
  }

  _onSocket (sock) {
    const onFirst = (chunk) => {
      if (chunk.length > 0 && chunk[0] === 0xfe) {
        // Legacy ping.
        const v1 = chunk.length >= 2 && chunk[1] === 1
        const version = this.opts.fault === 'legacy_ping' ? '1.20.4' : P.VERSION
        const motd = this.opts.fault === 'legacy_ping' ? 'Wrong' : 'Fake Minecraft Server'
        sock.write(legacyResponse(v1 ? 'v1' : 'v0', version, motd, this.clients.size, 20))
        setTimeout(() => sock.destroy(), 20)
        return
      }
      const conn = new Connection({ socket: sock })
      const origDestroy = conn.destroy.bind(conn)
      conn.destroy = (err) => {
        if (err && this.opts.fault === 'malformed_input') this.crash()
        origDestroy(err)
      }
      conn.connect().then(() => {
        if (chunk.length > 0) {
          try { conn.onData(chunk) } catch (e) { conn.destroy(e) }
        }
        const client = new FakeClient(this, conn)
        this.clients.add(client)
        client.run().finally(() => this._removeClient(client))
      }).catch(() => {})
    }
    sock.once('data', onFirst)
    sock.on('error', () => {})
  }

  _removeClient (client) {
    if (!this.clients.has(client)) return
    this.clients.delete(client)
    client.cleanup(false)
    const others = [...this.clients].filter(c => c.phase === 'play')
    for (const o of others) o.sendPlayerLeave(client)
  }

  broadcast (payloadId, payload, except = null) {
    for (const c of this.clients) {
      if (c.phase !== 'play' || c === except || c.dead) continue
      try { c.conn.send(payloadId, payload) } catch {}
    }
  }
}

class FakeClient {
  constructor (server, conn) {
    this.server = server
    this.conn = conn
    this.fault = server.opts.fault
    this.phase = 'handshake'
    this.name = null
    this.uuid = null
    this.entityId = server.nextEntityId++
    this.x = 8.5; this.y = 65.0; this.z = 8.5
    this.yaw = 0; this.pitch = 0
    this.gameMode = 1 // creative
    this.dead = false
    this.teleportId = 1
    this.imprisoned = []
    this.slots = new Map()
    this.keepAlive = null
    this.keepAliveTimer = null
    this.timeTimer = null
    this.writeTimer = null
    this.closed = false
    this.known = new Set()
  }

  send (id, writerOrBuf) {
    if (this.closed || this.conn.ended) return
    try { this.conn.send(id, writerOrBuf) } catch {}
  }

  cleanup (byServer) {
    if (this.closed) return
    this.closed = true
    for (const t of [this.keepAliveTimer, this.timeTimer]) if (t) clearInterval(t)
    this.keepAliveTimer = null; this.timeTimer = null
    if (!byServer) { try { this.conn.close() } catch {} }
  }

  async run () {
    try {
      while (!this.closed && !this.conn.ended) {
        const pkt = await this.conn.next(60000)
        await this.dispatch(pkt)
      }
    } catch {}
  }

  async dispatch (pkt) {
    const id = pkt.id
    const r = new Reader(pkt.payload)
    if (this.phase === 'handshake') {
      if (id !== 0) return
      const protocol = r.varint(); r.string(1024); r.u16(); const intent = r.varint()
      if (intent === 1) this.phase = 'status'
      else if (intent === 2) this.phase = 'login'
      return
    }
    if (this.phase === 'status') {
      if (id === 0) {
        const protocol = this.fault === 'status_ping' ? 778 : 779
        const json = JSON.stringify({
          version: { name: P.VERSION, protocol },
          players: { max: 20, online: [...this.server.clients].filter(c => c.phase === 'play').length },
          description: { text: 'Fake Minecraft Server' },
          enforcesSecureChat: false
        })
        const w = new Writer(); w.string(json)
        this.send(0, w)
      } else if (id === 1) {
        const time = r.i64()
        const w = new Writer()
        w.i64(this.fault === 'status_ping' ? time + 1n : time)
        this.send(1, w)
      }
      return
    }
    if (this.phase === 'login') {
      if (id === 0) {
        this.name = r.string(16)
        const ub = r.uuid(); this.uuid = ub
        if (this.fault === 'offline_login') {
          const w = new Writer(); w.string(JSON.stringify({ text: 'fake login refusal' }))
          this.send(0, w)
          setTimeout(() => this.conn.close(), 20)
          return
        }
        if (this.server.opts.onlineMode || this.fault === 'encrypted_login') {
          const w = new Writer()
          w.i64(0x1122334455667788n)
          w.string('server')
          if (this.fault === 'encrypted_login') {
            w.byteArray(Buffer.alloc(10, 1))
          } else {
            const prefix = Buffer.from('302a300506032b656e032100', 'hex')
            w.byteArray(Buffer.concat([prefix, crypto.randomBytes(32)]))
          }
          w.bool(true)
          this.send(1, w)
          return
        }
        if (this.server.opts.compression) {
          const w = new Writer(); w.varint(this.server.opts.threshold)
          this.send(3, w)
        }
        const w = new Writer()
        w.uuid(this.uuid); w.string(this.name, 16); w.varint(0); w.uuid(crypto.randomBytes(16)); w.u8(this.server.opts.compression ? 2 : 0)
        this.send(2, w)
        this.phase = 'login_ack'
      }
      return
    }
    if (this.phase === 'login_ack') {
      if (id === 3) {
        // As 26.4.1 does: compression starts once the client has acknowledged the login.
        if (this.server.opts.compression && this.fault !== 'compression') this.conn.setCompression(this.server.opts.threshold)
        this.phase = 'config'
        this.sendConfiguration()
      }
      return
    }
    if (this.phase === 'config') {
      if (id === 3) {
        this.phase = 'play'
        this.enterPlay()
      }
      return
    }
    if (this.phase === 'play') {
      await this.dispatchPlay(id, r, pkt.payload)
    }
  }

  sendConfiguration () {
    // Brand
    {
      const w = new Writer(); w.string('minecraft:brand'); w.string('fake')
      this.send(1, w)
    }
    // Enabled features
    {
      const w = new Writer(); w.varint(1); w.string('minecraft:vanilla')
      this.send(13, w)
    }
    // Known packs offer (client replies with empty list)
    {
      const w = new Writer(); w.varint(0)
      this.send(15, w)
    }
    // Registry data
    const regs = EXPECTED.synced_registries
    for (let ri = 0; ri < regs.length; ri++) {
      if (this.fault === 'registry_tags' && ri === regs.length - 1) continue
      const reg = regs[ri]
      const entries = EXPECTED.registries[reg]
      const w = new Writer()
      w.string(reg)
      w.varint(entries.length)
      for (const id of entries) {
        w.string(id)
        w.bool(true)
        w.u8(10); w.u8(0) // empty compound NBT
      }
      this.send(7, w)
    }
    // Tags
    {
      const w = new Writer()
      const regsWithTags = Object.keys(EXPECTED.tags)
      w.varint(regsWithTags.length)
      for (let i = 0; i < regsWithTags.length; i++) {
        const reg = regsWithTags[i]
        w.string(reg)
        const tags = EXPECTED.tags[reg]
        const names = Object.keys(tags)
        const useNames = (this.fault === 'registry_tags' && i === regsWithTags.length - 1) ? names.slice(0, -1) : names
        w.varint(useNames.length)
        for (const name of useNames) {
          w.string(name)
          const ids = tags[name]
          w.varint(ids.length)
          for (const id of ids) w.varint(id)
        }
      }
      this.send(14, w)
    }
    // Commands tree (config variant)
    this.send(21, this.buildCommands())
    // Finish configuration
    this.send(3, new Writer())
  }

  buildCommands () {
    const w = new Writer()
    if (this.fault === 'command_help') {
      // Malformed: root index out of range.
      w.varint(1)
      w.u8(0); w.varint(0)
      w.varint(99)
      return w
    }
    w.varint(4)
    // node 0: root, children 1,2,3
    w.u8(0); w.varint(3); w.varint(1); w.varint(2); w.varint(3)
    // node 1: literal help, executable
    w.u8(1 | 4); w.varint(0); w.string('help')
    // node 2: literal kill, executable
    w.u8(1 | 4); w.varint(0); w.string('kill')
    // node 3: literal gamemode, executable
    w.u8(1 | 4); w.varint(0); w.string('gamemode')
    w.varint(0)
    return w
  }

  enterPlay () {
    // Play login
    {
      const w = new Writer()
      w.i32(this.entityId)
      w.bool(false)
      w.varint(1); w.string('minecraft:overworld')
      w.varint(20)
      w.varint(4)
      w.varint(4)
      w.bool(false) // reduced debug
      w.bool(true)  // show death screen
      w.bool(false) // limited crafting
      // SpawnInfo
      w.varint(0); w.string('minecraft:overworld'); w.varint(this.gameMode); w.varint(0)
      w.bool(true) // flat
      w.bool(false) // no death location
      w.varint(0); w.varint(63)
      w.bool(false) // online mode
      w.bool(false) // secure chat
      this.send(51, w)
    }
    { const w = new Writer(); w.varint(0); w.varint(0); this.send(97, w) } // chunk cache center
    { const w = new Writer(); w.string('minecraft:overworld'); w.i64(packBlockPos(8, 64, 8)); w.f32(0); w.f32(0); this.send(100, w) }
    { const w = new Writer(); w.u8(1); w.bool(false); this.send(11, w) } // difficulty
    { const w = new Writer(); w.u8(0x0d); w.f32(0.05); w.f32(0.1); this.send(66, w) } // abilities creative
    { const w = new Writer(); w.f32(20); w.varint(20); w.f32(5); this.send(107, w) } // health
    this.sendSetTime(this.server.gameTime, true)
    // Player info: all current players (self + others)
    const all = [...this.server.clients].filter(c => c.phase !== 'handshake' && c.phase !== 'status' && c.name)
    for (const c of all) this.sendPlayerInfo(c)
    // Entities for other players
    for (const c of all) {
      if (c === this) continue
      if (this.fault !== 'two_clients') this.sendAddEntity(c)
    }
    // Initial position
    this.sendPosition()
    this.sendInventory()
    // Chunk batch
    const chunks = () => {
    this.send(13, new Writer())
    this.send(47, this.fault === 'chunk_sections' ? buildChunkPacketBad() : buildChunkPacket())
    { const w = new Writer(); w.varint(1); this.send(12, w) }
    }
    if (this.server.opts.chunkDelay) setTimeout(chunks, this.server.opts.chunkDelay).unref(); else chunks()
    // Notify earlier players about this player
    for (const c of this.server.clients) {
      if (c === this || c.phase !== 'play') continue
      c.sendPlayerInfo(this)
      if (this.fault !== 'two_clients') c.sendAddEntity(this)
    }
    // Time updates
    if (this.fault === 'time_updates') {
      this.sendSetTime(this.server.gameTime + 100n)
      this.sendSetTime(this.server.gameTime + 50n) // wrong: backwards
    } else {
      this.timeTimer = setInterval(() => { this.server.gameTime += 1n; this.sendSetTime(this.server.gameTime, this.fault === 'time_clocks') }, 150)
    }
    // Keep-alives
    if (this.fault === 'keep_alive') {
      this.sendKeepAlive()
      setTimeout(() => { try { this.conn.close() } catch {} }, 120)
    } else {
      this.sendKeepAlive()
      this.keepAliveTimer = setInterval(() => this.sendKeepAlive(), this.server.opts.keepAliveIntervalMs)
    }
  }

  sendPlayerInfo (c) {
    const w = new Writer()
    w.u8(1 | 4 | 8 | 16)
    w.varint(1)
    w.uuid(c.uuid)
    w.string(c.name, 16)
    w.varint(0) // properties
    w.varint(c.gameMode)
    w.bool(true)
    w.varint(0)
    this.send(72, w)
  }
  sendAddEntity (c) {
    const w = new Writer()
    w.varint(c.entityId)
    w.uuid(c.uuid)
    w.varint(0)
    w.f64(c.x); w.f64(c.y); w.f64(c.z)
    w.u8(0) // zero motion LpVec3
    w.i8(0); w.i8(0); w.i8(0)
    w.varint(0)
    this.send(1, w)
  }
  sendPlayerLeave (c) {
    if (this.fault === 'two_clients') return
    const w = new Writer(); w.varint(1); w.varint(c.entityId); this.send(79, w)
    const w2 = new Writer(); w2.varint(1); w2.uuid(c.uuid); this.send(71, w2)
  }
  sendPosition (faultSpawn = false) {
    const w = new Writer()
    w.varint(this.teleportId++)
    const x = faultSpawn ? -30.5 : 8.5, y = faultSpawn ? 100 : 65, z = faultSpawn ? -30.5 : 8.5
    w.f64(x); w.f64(y); w.f64(z)
    w.f64(0); w.f64(0); w.f64(0)
    w.f32(this.yaw); w.f32(this.pitch)
    w.i32(0)
    this.send(74, w)
  }
  // With every clock for a player who joins, without any in the periodic sync, as vanilla does.
  sendSetTime (time, clocks = false) {
    const w = new Writer()
    w.i64(time)
    w.varint(clocks ? 1 : 0)
    if (clocks) { w.varint(0); w.varlong(time); w.f32(0); w.f32(1) }
    this.send(116, w)
  }

  sendKeepAlive () {
    const challenge = BigInt(Date.now())
    this.keepAlive = challenge
    const w = new Writer(); w.i64(challenge)
    this.send(46, w)
  }

  async dispatchPlay (id, r, rawPayload) {
    if (id === 28) { // keep_alive reply
      const challenge = r.i64()
      if (this.fault === 'keep_alive' && challenge !== this.keepAlive) { this.conn.close() }
      return
    }
    if (id === 11) return // chunk batch received
    if (id === 0) return // accept teleportation
    if (id === 44) return // player loaded
    if (id === 14) return // client information
    if (id === 38) { // ping_request (play)
      const time = r.i64()
      const w = new Writer(); w.i64(time)
      this.send(64, w)
      return
    }
    if (id === 30 || id === 31 || id === 32 || id === 33) {
      if (id === 30) { this.x = r.f64(); this.y = r.f64(); this.z = r.f64(); r.u8() }
      else if (id === 31) { this.x = r.f64(); this.y = r.f64(); this.z = r.f64(); this.yaw = r.f32(); this.pitch = r.f32(); r.u8() }
      else if (id === 32) { this.yaw = r.f32(); this.pitch = r.f32(); r.u8() }
      else r.u8()
      if (this.fault === 'movement') {
        // Rubber-band to a far spot.
        this.sendPosition(true)
        return
      }
      if (this.fault !== 'two_clients') {
        const w = new Writer()
        w.varint(this.entityId); w.varint(0)
        w.f64(this.x); w.f64(this.y); w.f64(this.z)
        w.f32(this.yaw); w.f32(this.pitch); w.f32(this.yaw)
        w.bool(true)
        this.server.broadcast(36, w, this)
      }
      return
    }
    const kick = key => { if (this.fault === 'chat_rules') return; const w = new Writer(); writeNbt(w, { translate: key }); this.send(P.ID.play.s2c.disconnect, w); setTimeout(() => this.conn.close(), 30) }
    if (id === P.ID.play.c2s.chat_ack) { if (r.varint() !== 0) kick('multiplayer.disconnect.chat_validation_failed'); return }
    if (id === 9) { // chat
      const text = r.string(256)
      this.spam = (this.spam || 0) + 1
      if (text.includes('\u00a7')) return kick('multiplayer.disconnect.illegal_characters')
      if (this.spam >= 10) return kick('disconnect.spam')
      const timestamp = r.i64(); const salt = r.i64()
      if (r.bool()) { r.need(256); r.pos += 256 }
      r.varint(); r.need(3); r.pos += 3; r.i8()
      if (this.fault === 'chat') return
      for (const c of this.server.clients) {
        if (c === this || c.phase !== 'play' || c.dead) continue
        const w = new Writer()
        w.varint(0) // global index
        w.uuid(this.uuid)
        w.varint(0) // index
        w.bool(false) // no signature
        w.string(text, 256)
        w.i64(timestamp)
        w.i64(salt)
        w.varint(0) // last seen count
        w.bool(false) // unsigned content
        w.varint(0) // filter pass-through
        w.varint(1) // chat type id 0 holder+1
        writeNbt(w, { text: this.name })
        w.bool(false)
        c.send(67, w)
      }
      return
    }
    if (id === 7) { // chat_command
      const cmd = r.string(256).trim()
      if (cmd === 'help') {
        if (this.fault !== 'command_help') this.sendSystemChat('Usage: /help')
        return
      }
      if (cmd === 'kill @s' || cmd === 'kill') {
        this.dead = true
        const w = new Writer(); w.varint(this.entityId); writeNbt(w, { text: 'killed' })
        this.send(70, w)
        const h = new Writer(); h.f32(0); h.varint(0); h.f32(0); this.send(107, h)
        return
      }
      if (cmd === 'gamemode creative') {
        this.gameMode = 1
        const w = new Writer(); w.u8(4); w.varint(1); w.uuid(this.uuid); w.varint(1)
        this.send(72, w)
        return
      }
      return
    }
    if (id === 12) { // client command
      const action = r.varint()
      if (action === 0 && this.dead) {
        if (this.fault === 'respawn') {
          // Invalid respawn (dimension without namespace) to fail fast.
          const w = new Writer()
          w.varint(0); w.string('invalid'); w.varint(0); w.varint(0); w.bool(true); w.bool(false); w.varint(0); w.varint(63)
          w.u8(0)
          this.send(85, w)
          this.sendPosition()
          return
        }
        this.dead = false
        const w = new Writer()
        w.varint(0); w.string('minecraft:overworld'); w.varint(1); w.varint(0); w.bool(true); w.bool(false); w.varint(0); w.varint(63)
        w.u8(0)
        this.send(85, w)
        const h = new Writer(); h.f32(20); h.varint(20); h.f32(5); this.send(107, h)
        this.sendPosition()
      }
      return
    }
    if (id === 41) { // player action
      const action = r.varint(); const pos = r.instruction(); r.u8(); const seq = r.varint()
      if (action === 0 || action === 3) {
        const w = new Writer(); w.i64(packBlockPos(pos.x, pos.y, pos.z)); w.varint(0)
        if (this.fault === 'dig_block') this.send(9, w) // only actor
        else if (this.server.opts.sectionUpdates) this.server.broadcast(87, sectionUpdate(pos, 0))
        else this.server.broadcast(9, w)
        const ack = new Writer(); ack.varint(seq)
        this.send(5, ack)
      }
      return
    }
    if (id === 66) { // use_item_on
      r.varint(); const pos = r.instruction(); const dir = r.varint()
      r.f32(); r.f32(); r.f32(); r.bool(); r.bool(); const seq = r.varint()
      const place = { x: pos.x, y: pos.y + (dir === 1 ? 1 : 0), z: pos.z }
      if (this.fault !== 'place_block') {
        const w = new Writer(); w.i64(packBlockPos(place.x, place.y, place.z)); w.varint(1)
        this.server.broadcast(9, w)
      }
      const ack = new Writer(); ack.varint(seq); this.send(5, ack)
      return
    }
    if (id === 57) { // set_creative_mode_slot
      const slot = r.i16()
      const stack = this.readStack(r)
      if (stack.count > 64) return
      this.slots.set(slot, this.fault === 'creative_slot' ? { ...stack, count: stack.count + 1 } : stack)
      return
    }
    if (id === 18) return this.sendInventory() // container_click: always a stale state id
    if (id === 54) { // set carried item
      r.i16()
      return
    }
  }

  sendInventory () {
    const w = new Writer(); w.varint(0); w.varint(2); w.varint(46)
    for (let i = 0; i < 46; i++) { const s = this.slots.get(i); w.raw(P.encodeStack(s?.item ?? 0, s?.count ?? 0)) }
    w.raw(P.encodeStack(0, 0))
    this.send(19, w)
  }

  readStack (r) {
    const count = r.varint()
    if (count <= 0) return { count: 0, item: 0 }
    const item = r.varint()
    const added = r.varint(); const removed = r.varint()
    return { count, item, added, removed }
  }

  sendSystemChat (text) {
    const w = new Writer(); writeNbt(w, { text }); w.bool(false)
    this.send(125, w)
  }
}

export async function startFakeServer (opts = {}) {
  const s = new FakeServer(opts)
  await s.start()
  return s
}

// Login / serverbound helpers used by Connection in this file.
export { EXPECTED }
