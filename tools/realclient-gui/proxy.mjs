// node proxy.mjs BOT_DIR LISTEN_PORT SERVER_PORT [x,z ...] : sits between the real client and our own server on 127.0.0.1
// (no encryption, so online-mode=false) and tells what passes, so that a script can judge a session without looking at it.
//   FACTS=file  one JSON object a line for everything scenes.py asks about: joins, health, items, entities, riders, moves, clicks, chat.
//   NAMES=file  names.py's list, to say `zombie` instead of 156
//   stdin       `mobs` adds a fact with every living thing the client knows and all it was told of each;
//               `cell X Y Z` adds a fact with the biome and the light the client was sent for that block
//               `audit AIR ..` checks all light of the chunks the client has, given the states that are air; with `spoil` it breaks two cells first
//   x,z ...     prints, in order, every packet about the chunks of these block columns (kind:longs=height for the heightmaps)
import fs from 'node:fs'
import net from 'node:net'
import zlib from 'node:zlib'
import path from 'node:path'
import readline from 'node:readline'
import { pathToFileURL } from 'node:url'
const [dir, listen, port, ...cols] = process.argv.slice(2)
const load = f => import(pathToFileURL(path.resolve(dir, f)))
const { decodeLevelChunk } = await load('lib/chunks.mjs')
const P = await load('lib/packets.mjs')
const { Reader } = await load('lib/wire.mjs')
const facts = process.env.FACTS ? fs.openSync(process.env.FACTS, 'a') : null
const fact = (k, o = {}) => facts !== null && fs.writeSync(facts, JSON.stringify({ t: Date.now(), k, ...o }) + '\n')
// For every tick of the client one line in a file beside the facts: its ticks, what it did so far, how many of its clicks in a menu came
// without shift, and whether a menu of the server's is open. So rc.py can tell a click that is still to come from one that got lost.
const pulse = process.env.FACTS ? path.join(path.dirname(process.env.FACTS), 'pulse') : null
const IDLE = new Set(['accept_teleportation', 'chunk_batch_received', 'client_tick_end', 'client_information', 'custom_payload', 'keep_alive', 'pong', 'ping_request', 'resource_pack',
  'move_player_pos', 'move_player_pos_rot', 'move_player_rot', 'move_player_status_only', 'set_carried_item', 'recipe_book_seen_recipe', 'seen_advancements', 'player_abilities', 'move_vehicle', 'paddle_boat', 'player_input', 'player_command', 'player_loaded', 'chat_ack', 'chat_session_update', 'command_suggestion'])
const say = t => console.log(`${new Date().toISOString().slice(11, 23)} ${t}`)
const names = process.env.NAMES ? JSON.parse(fs.readFileSync(process.env.NAMES)) : {}
const named = (kind, id) => names[kind]?.[id] ?? id
const want = cols.map(c => c.split(',').map(Number))
const near = (cx, cz) => want.some(([x, z]) => cx === x >> 4 && cz === z >> 4)
const height = (c, k, x, z) => { const m = c.heightmaps.find(m => m.kind === k); const i = (z & 15) << 4 | (x & 15); return Number(BigInt.asUintN(64, BigInt(m.data[Math.floor(i / 7)])) >> BigInt(i % 7 * 9) & 511n) - 65 }

// Entity data: how to step over the plain kinds that can stand before the pose (index 6, serializer 20; 2 is sleeping).
const POSE = 20
const SIMPLE = {
  0: r => r.u8(), 1: r => r.varint(), 2: r => Number(r.varlong()), 3: r => r.f32(), 4: r => r.string(), 5: r => P.readNbt(r), 6: r => r.bool() && P.readNbt(r),
  7: r => { const s = stack(r); if (s.cut) throw new Error('cut'); return s }, 8: r => r.bool(), 11: r => r.bool() && r.instruction(), 12: r => r.varint(), 17: r => { if (r.varint()) throw new Error('cut'); return 0 },
  18: r => [r.varint(), r.varint(), r.varint()], 20: r => r.varint()
}
const sound = r => { const n = r.varint(); if (n) return named('sound_event', n - 1); const s = r.string(); if (r.bool()) r.f32(); return s }
/** Moves along a path: straight, or in steps with ticks. Gives the whole way and the longest step a tick. */
function delta (r, steps) {
  const one = () => [r.i16() / 4096, r.i16() / 4096, r.i16() / 4096]
  if (!steps) return [[...one(), 1]]
  r.bool(); const out = []
  for (; steps > 0; steps--) { const t = r.varint(); out.push([...one(), t]) }
  return out
}
const DAMAGE = 3 // data component `damage`, the only one read here
/** A stack, or null after one whose components cannot be read: what follows it in the packet is lost. */
function stack (r) {
  const n = r.varint()
  if (n <= 0) return { id: 0, n: 0 }
  const s = { id: r.varint(), n }
  let added = r.varint(); let removed = r.varint()
  for (; added > 0; added--) { if (r.varint() !== DAMAGE) { s.cut = true; return s } s.damage = r.varint() }
  for (; removed > 0; removed--) r.varint()
  return s
}
function lightData (r) {
  const masks = [0, 0, 0, 0].map(() => r.byteArray())
  const layers = [0, 0].map(() => { const out = []; for (let n = r.count(64); n > 0; n--) out.push(r.byteArray(2048)); return out })
  return { sky: [masks[0], masks[2], layers[0]], block: [masks[1], masks[3], layers[1]] }
}
/** A number out of a compound, however the reader of NBT gives it. */
const number = (tag, key) => { let v = tag?.value ?? tag; v = v instanceof Map ? v.get(key) : v?.[key]; v = v?.value ?? v; return v === undefined || v === null ? undefined : Number(v) }
const bit = (m, i) => (m[i >> 3] >> (i & 7)) & 1

/** What one client has been told: decides which facts a packet makes. */
class Session {
  constructor () { this.chunks = new Map(); this.lights = new Map(); this.biomes = []; this.damages = []; this.size = new Map(); this.floors = []; this.changed = []; this.minY = -64; this.mobs = new Map() }

  /** The lowest height of the level the client is in: by its dimension type, whose data comes along when it is not vanilla's own. */
  floor (spawn) { const f = this.floors[spawn.dimensionType]; this.minY = f?.minY ?? (f?.id.startsWith('minecraft:overworld') ? -64 : 0) }

  /** Something moved: how far in all, the fastest in blocks a tick, and how far its body looks away from where it walks. */
  step (m, x, y, z, ticks) {
    const dx = x - m.x; const dz = z - m.z; const flat = Math.hypot(dx, dz)
    m.way += Math.hypot(flat, y - m.y); m.fastest = Math.max(m.fastest, flat / Math.max(1, ticks)); m.moves++
    if (flat > 0.03 * ticks) { const off = Math.abs(((Math.atan2(-dx, dz) * 180 / Math.PI - m.yaw) % 360 + 540) % 360 - 180); m.off += off; m.offs++ }
    m.x = x; m.y = y; m.z = z
  }

  /** An item in the player's inventory (0-8 hotbar, 9-35 the rest) or in an open menu. */
  item (menu, slot, s) {
    if (menu === 0) return fact('item', { at: slot >= 36 && slot < 45 ? slot - 36 : slot < 9 ? 100 + slot : slot, ...s })
    const own = this.size.get(menu) - 36
    if (slot >= own) return fact('item', { at: slot - own < 27 ? slot - own + 9 : slot - own - 27, ...s })
    fact('box', { menu, at: slot, ...s })
  }

  cell (x, y, z) {
    const key = `${x >> 4},${z >> 4}`
    const raw = this.chunks.get(key)
    if (!raw) return fact('cell', { x, y, z, missing: true })
    const c = decodeLevelChunk(raw)
    const sec = (y - this.minY) >> 4; const at = (y & 15) << 8 | (z & 15) << 4 | (x & 15)
    const stored = (kind, i, at) => {
      for (const l of [...(this.lights.get(key) || [])].reverse()) {
        const [mask, empty, layers] = l[kind]
        if (bit(mask, i)) { let n = 0; for (let j = 0; j < i; j++) n += bit(mask, j); return layers[n][at >> 1] >> (at & 1) * 4 & 15 }
        if (bit(empty, i)) return 0
      }
      return null
    }
    // A section without data: no block light, and the sky light of the lowest row above it that has some, or full light.
    const light = kind => {
      let v = stored(kind, sec + 1, at)
      if (kind === 'block') return v ?? 0
      for (let i = sec + 2; v === null && i <= c.sections.length + 1; i++) v = stored(kind, i, at & 255)
      return v ?? 15
    }
    const biome = c.sections[sec].biomes.valueAt(at)
    fact('cell', { x, y, z, biome: this.biomes[biome] ?? biome, sky: light('sky'), block: light('block') })
  }

  /** Is all light the client was sent possible? Every lit cell needs a brighter neighbour (or sky above), and between two cells of air a step
   *  costs one, no more: so stray daylight and missing light are both found, without knowing how much each block swallows. Only for levels with
   *  a sky. Near blocks changed since then nothing is judged: the client works those out itself. */
  async audit (airs, spoil) { // bit by bit, so that the connection goes on meanwhile
    const maps = new Map(); let H = 0; const held = new Map([...this.lights].map(([k, l]) => [k, [...l]])); const { minY } = this; const all = [...this.changed]
    const rest = () => new Promise(resolve => setImmediate(resolve))
    for (const [key, raw] of [...this.chunks]) {
      await rest()
      const c = decodeLevelChunk(raw); const S = c.sections.length; H = S * 16
      const m = { air: new Uint8Array(H * 256), sky: new Uint8Array(H * 256), block: new Uint8Array(H * 256) }
      const lights = held.get(key).reverse()
      const layer = (kind, i) => { for (const l of lights) { const [mask, empty, layers] = l[kind]; if (bit(mask, i)) { let n = 0; for (let j = 0; j < i; j++) n += bit(mask, j); return layers[n] } if (bit(empty, i)) return 0 } return null }
      let row = null // the lowest row of the section above, for sections without sky data
      const above = layer('sky', S + 1); if (above) row = above.subarray(0, 128)
      if (above === 0) row = new Uint8Array(128)
      for (let i = S - 1; i >= 0; i--) {
        const sky = layer('sky', i + 1); const block = layer('block', i + 1); const o = i * 4096; const blocks = c.sections[i].blocks
        for (let at = 0; at < 4096; at++) {
          m.air[o + at] = airs.includes(blocks.valueAt(at)) ? 1 : 0
          m.sky[o + at] = sky === 0 ? 0 : sky ? sky[at >> 1] >> (at & 1) * 4 & 15 : row ? row[(at & 255) >> 1] >> (at & 1) * 4 & 15 : 15
          m.block[o + at] = block ? block[at >> 1] >> (at & 1) * 4 & 15 : 0
        }
        if (sky === 0) row = new Uint8Array(128); else if (sky) row = sky.subarray(0, 128)
      }
      maps.set(key, m)
    }
    if (spoil) { // does this notice anything? one dark cell at a chunk's border is given daylight, one lit cell loses its light
      const m = [...maps.values()][maps.size >> 1]; const first = f => { for (let i = 512; i < H * 256 - 512; i++) if ((i & 15) === 15 && f(i)) return i }
      m.sky[first(i => m.air[i] && !m.sky[i])] = 15; m.sky[first(i => m.air[i] && m.sky[i] === 15 && m.sky[i - 256] === 15 && m.air[i - 1])] = 0
    }
    const out = { stray: 0, dark: 0, border: 0, skipped: 0, cells: 0, dim: 0, chunks: 0, some: [] }
    for (const [key, m] of maps) {
      await rest()
      const [cx, cz] = key.split(',').map(Number); const side = [[-1, 0], [1, 0], [0, -1], [0, 1]].map(([a, b]) => maps.get(`${cx + a},${cz + b}`))
      if (side.some(v => !v)) continue
      out.chunks++
      const changed = all.filter(([x, , z]) => Math.abs((x >> 4) - cx) <= 1 && Math.abs((z >> 4) - cz) <= 1)
      for (let y = 0; y < H; y++) for (let z = 0; z < 16; z++) for (let x = 0; x < 16; x++) {
        const at = y << 8 | z << 4 | x; const air = m.air[at]
        const round = [x > 0 ? [m, at - 1] : [side[0], at + 15], x < 15 ? [m, at + 1] : [side[1], at - 15], z > 0 ? [m, at - 16] : [side[2], at + 240], z < 15 ? [m, at + 16] : [side[3], at - 240]]
        if (y > 0) round.push([m, at - 256]); if (y < H - 1) round.push([m, at + 256])
        for (const kind of ['sky', 'block']) {
          const v = m[kind][at]; if (kind === 'block' && !air) continue
          out.cells++; if (kind === 'sky' && v > 0 && v < 15) out.dim++
          let most = 0; let open = 0
          for (const [n, i] of round) { const w = n[kind][i]; if (w > most) most = w; if (n.air[i] && w > open) open = w }
          const top = kind === 'sky' && (y === H - 1 || m.sky[at + 256] === 15)
          const stray = v > 0 && most <= v && !(v === 15 && top)
          const dark = air && (v < open - 1 || (kind === 'sky' && v < 15 && y < H - 1 && m.air[at + 256] && m.sky[at + 256] === 15))
          if (!stray && !dark) continue
          const [X, Y, Z] = [cx * 16 + x, y + minY, cz * 16 + z]
          if (changed.some(([a, b, c]) => Math.abs(a - X) + Math.abs(b - Y) + Math.abs(c - Z) <= 16)) { out.skipped++; continue }
          out[stray ? 'stray' : 'dark']++; if (x === 0 || x === 15 || z === 0 || z === 15) out.border++
          if (out.some.length < 12) out.some.push([kind, stray ? 'stray' : 'dark', X, Y, Z, v, most])
        }
      }
    }
    fact('audit', out)
  }

  toClient (name, p) {
    const r = new Reader(p)
    if (name === 'login') this.came = []
    if (this.came) { // everything told from joining till the first chunk, by its name
      this.came.push(name === 'game_event' ? `game_event ${p[0]}` : name === 'entity_event' ? `entity_event ${p[4]}` : name)
      if (name === 'level_chunk_with_light' || this.came.length > 400) { fact('came', { names: this.came }); this.came = null }
    }
    switch (name) {
      case 'login': { const d = P.decodeLogin(p); this.me = d.playerId; this.mobs.clear(); this.chunks.clear(); this.lights.clear(); this.changed = []; this.floor(d.spawn); return fact('join', { me: d.playerId, dim: d.spawn.dimension, mode: d.spawn.gameType }) }
      case 'respawn': { const d = P.decodeRespawn(p); this.mobs.clear(); this.chunks.clear(); this.lights.clear(); this.changed = []; this.floor(d.spawn); return fact('respawn', { dim: d.spawn.dimension, keep: d.dataToKeep, death: d.spawn.lastDeath }) }
      case 'player_position': { const d = P.decodePlayerPosition(p); return fact('put', { x: d.x, y: d.y, z: d.z, relatives: d.relatives }) }
      case 'set_health': return fact('health', P.decodeSetHealth(p))
      case 'update_attributes': {
        if (r.varint() !== this.me) return
        const all = {}
        for (let n = r.count(200); n > 0; n--) { const k = r.varint(); const base = r.f64(); const mods = []; for (let m = r.count(200); m > 0; m--) mods.push([r.string(), r.f64(), r.u8()]); all[k] = { base, mods } }
        return fact('attrs', { all, tick: this.tick ?? 0 })
      }
      case 'set_experience': return fact('xp', { bar: r.f32(), level: r.varint(), total: r.varint() })
      case 'player_combat_kill': { const d = P.decodePlayerCombatKill(p); return fact('died', { who: d.playerId, text: d.text }) }
      case 'open_screen': this.menu = true; return fact('open', { menu: r.varint(), type: r.varint() })
      case 'container_close': this.menu = false; return fact('shut')
      case 'player_abilities': { const f = r.i8(); return fact('abilities', { flying: !!(f & 2), may: !!(f & 4) }) }
      case 'container_set_content': {
        const menu = r.varint(); r.varint(); const n = r.count(256); this.size.set(menu, n)
        for (let i = 0; i < n; i++) { const s = stack(r); this.item(menu, i, s); if (s.cut) return fact('cut', { menu, from: i + 1 }) }
        return
      }
      case 'container_set_slot': { const menu = r.varint(); r.varint(); const slot = r.i16(); return this.item(menu, slot, stack(r)) }
      case 'set_player_inventory': { const at = r.varint(); return fact('item', { at, ...stack(r) }) }
      case 'add_entity': { const d = P.decodeAddEntity(p); 
        const type = named('entity_type', d.typeId)
        this.mobs.set(d.entityId, { id: d.entityId, uuid: d.uuid, type, x: d.x, y: d.y, z: d.z, yaw: d.yaw * 360 / 256, born: Date.now(), way: 0, fastest: 0, moves: 0, off: 0, offs: 0, data: {}, wears: {}, sounds: {} })
        return fact('add', { id: d.entityId, type: d.typeId, name: type, x: d.x, y: d.y, z: d.z })
      }
      case 'remove_entities': { const ids = P.decodeRemoveEntities(p).entityIds; const types = ids.map(i => this.mobs.get(i)?.type); ids.forEach(i => this.mobs.delete(i)); return fact('gone', { ids, types }) }
      case 'entity_event': return fact('event', { id: r.i32(), event: r.u8() })
      case 'animate': { const id = r.varint(); return fact('animate', { id, action: r.u8(), type: id === this.me ? 'player' : this.mobs.get(id)?.type }) }
      case 'swing_animation': { const id = r.varint(); const m = this.mobs.get(id); return fact('swing', { id, type: id === this.me ? 'player' : m?.type, holds: m?.wears[0], rest: p.subarray(r.pos).toString('hex') }) }
      case 'damage_event': { const id = r.varint(); const by = this.damages[r.varint()]; const from = r.varint() - 1; return fact('hurt', { id, by, from, type: this.mobs.get(id)?.type, source: this.mobs.get(from)?.type }) }
      case 'take_item_entity': return fact('take', { item: r.varint(), by: r.varint(), n: r.varint() })
      case 'set_passengers': { const v = r.varint(); const ids = []; for (let n = r.count(1000); n > 0; n--) ids.push(r.varint()); return fact('riders', { on: v, ids }) }
      case 'move_vehicle': return fact('vehicle', { from: 'server', x: r.f64(), y: r.f64(), z: r.f64(), yaw: r.f32() })
      case 'update_mob_effect': return fact('effect', { id: r.varint(), effect: named('mob_effect', r.varint()), level: r.varint(), ticks: r.varint() })
      case 'remove_mob_effect': return fact('uneffect', { id: r.varint(), effect: named('mob_effect', r.varint()) })
      case 'set_entity_motion': return fact('push', { id: r.varint() })
      case 'set_entity_link': return fact('leash', { id: r.i32(), to: r.i32() })
      case 'boss_event': { r.i64(); r.i64(); const op = r.varint(); return fact('boss', { op, ...(op === 2 ? { left: r.f32() } : {}), ...(op === 0 || op === 3 ? { name: p.toString('latin1').match(/[a-z]+(?:\.[a-z_]+)+/g)?.join(' ') } : {}) }) }
      case 'mount_screen_open': this.menu = true; return fact('mount', { menu: r.varint(), columns: r.varint(), id: r.i32() })
      case 'map_item_data': {
        const f = { id: r.varint(), scale: r.u8(), locked: r.bool() }
        if (r.bool()) {
          f.marks = []
          for (let n = r.count(1000); n > 0; n--) {
            f.marks.push([named('map_decoration_type', r.varint()), r.i8(), r.i8(), r.u8()])
            if (r.bool()) return fact('map', { ...f, cut: true }) // a mark with a name: what follows it is not read
          }
        }
        const w = r.u8()
        if (w) { const h = r.u8(); const x = r.u8(); const z = r.u8(); const n = r.varint(); const c = p.subarray(r.pos, r.pos + n); f.patch = [x, z, w, h]; f.drawn = c.filter(v => v > 3).length; f.colours = new Set([...c].map(v => v >> 2)).size }
        return fact('map', f)
      }
      case 'waypoint': {
        const f = { op: r.varint() }
        if (r.bool()) { f.who = p.subarray(r.pos, r.pos + 16).toString('hex'); r.i64(); r.i64() } else f.who = r.string()
        f.style = r.string(); if (r.bool()) f.colour = [r.u8(), r.u8(), r.u8()].map(v => v.toString(16).padStart(2, '0')).join('')
        f.kind = ['empty', 'place', 'chunk', 'way'][r.varint()]
        if (f.kind === 'place') f.at = [r.varint() | 0, r.varint() | 0, r.varint() | 0]
        if (f.kind === 'chunk') f.at = [r.varint() | 0, r.varint() | 0]
        if (f.kind === 'way') f.at = [r.f32()]
        return fact('waypoint', f)
      }
      case 'game_rule_values': { const f = {}; for (let n = r.count(1000); n > 0; n--) { const k = r.string(); f[k.replace('minecraft:', '')] = r.string() } return fact('rules', { rules: f }) }
      case 'award_stats': { const n = r.varint(); const all = {}; for (let i = 0; i < n; i++) { const k = `${r.varint()}:${r.varint()}`; all[k] = r.varint() } return fact('stats', { all }) }
      case 'block_update': { const { x, y, z } = r.instruction(); this.changed.push([x, y, z]); return fact('laid', { cells: [[x, y, z, r.varint()]] }) }
      case 'section_blocks_update': {
        const v = r.i64(); const [cx, cy, cz] = [Number(v >> 42n), Number(BigInt.asIntN(20, v)), Number(BigInt.asIntN(22, v >> 20n))]
        const n = r.varint(); if (n > 12) { for (let a = 0; a < 4096; a += 273) this.changed.push([cx * 16 + (a >> 8), cy * 16 + (a & 15), cz * 16 + (a >> 4 & 15)]); return fact('laid', { many: n, at: [cx, cy, cz] }) }
        const cells = Array.from({ length: n }, () => { const c = BigInt(r.varlong()); const k = Number(c & 4095n); return [cx * 16 + (k >> 8), cy * 16 + (k & 15), cz * 16 + (k >> 4 & 15), Number(c >> 12n)] })
        this.changed.push(...cells); return fact('laid', { cells })
      }
      case 'block_entity_data': { const v = r.i64(); return fact('tile', { x: Number(v >> 38n), y: Number(BigInt.asIntN(12, v)), z: Number(BigInt.asIntN(26, v >> 12n)), text: p.toString('latin1').replace(/[^ -~]+/g, ' ').slice(0, 400) }) }
      case 'open_book': return fact('book', { hand: r.varint() })
      case 'show_dialog': return fact('dialog', { bytes: p.length })
      case 'clear_dialog': return fact('undialog')
      case 'level_particles': { const what = named('particle_type', r.varint()); return ['squid_ink', 'glow_squid_ink', 'crit', 'enchanted_hit', 'dust', 'dust_color_transition'].includes(what) && fact('particles', { what }) }
      case 'block_destruction': return fact('crack', { id: r.varint(), at: String(r.i64()), stage: r.u8() })
      case 'level_event': return fact('level', { event: r.i32() })
      case 'set_camera': return fact('camera', { id: r.varint() })
      case 'update_advancements': return fact('awards', { bytes: p.length, reset: r.bool(), names: [...new Set(p.toString('latin1').match(/(?:(?:story|adventure|nether|end|husbandry)\/|tour:)[a-z_]+/g) ?? [])] })
      case 'cooldown': return fact('cooldown', { group: r.string(), ticks: r.varint() })
      case 'merchant_offers': {
        const f = { menu: r.varint(), offers: [] }
        const cost = () => { const c = { id: r.varint(), n: r.varint() }; if (r.varint()) throw new Error('a trade that asks for components'); return c }
        for (let n = r.count(256); n > 0; n--) {
          const o = { buy: cost(), sell: stack(r) }
          if (o.sell.cut) { f.offers.push(o); return fact('offers', f) } // the rest cannot be read
          if (r.bool()) o.also = cost()
          o.out = r.bool(); o.uses = r.i32(); o.max = r.i32(); o.xp = r.i32(); r.i32(); r.f32(); r.i32(); f.offers.push(o)
        }
        return fact('offers', { ...f, level: r.varint(), xp: r.varint() })
      }
      case 'system_chat': { const d = P.decodeSystemChat(p); return fact('chat', { text: d.text, bar: d.overlay }) }
      case 'set_time': { const d = P.decodeSetTime(p); return fact('time', { game: Number(d.gameTime), clocks: d.clocks.map(c => [c.clock, Number(c.totalTicks) + c.partialTick, c.rate]) }) }
      case 'initialize_border': { const x = r.f64(); const z = r.f64(); r.f64(); return fact('border', { x, z, size: r.f64() }) }
      case 'set_border_size': return fact('border', { size: r.f64() })
      case 'set_border_lerp_size': r.f64(); return fact('border', { size: r.f64() })
      case 'game_event': return fact('game', P.decodeGameEvent(p))
      case 'set_entity_data': {
        const id = r.varint(); const m = this.mobs.get(id)
        try {
          for (let i = r.u8(); i !== 255; i = r.u8()) {
            const kind = r.varint()
            const raw = () => { if (m) (m.raw ??= {})[i] = `${kind}:${p.subarray(r.pos, r.pos + 60).toString('hex')}` } // seen, but not understood
            const from = r.pos
            if (!SIMPLE[kind]) { raw(); break }
            let v
            try { v = SIMPLE[kind](r) } catch (e) { r.pos = from; raw(); throw e }
            if (id === this.me && i === 1) fact('air', { air: v })
            if (id === this.me && i === 6 && kind === POSE) fact('pose', { pose: v })
            if (m) { if (i === 0 && v & 1 && !(m.data[0] & 1)) { m.burned = Date.now(); fact('burns', { id, type: m.type }) } m.data[i] = v }
          }
        } catch {} // a kind of data that cannot be stepped over: what follows it is not read
        return
      }
      case 'move_entity_pos': case 'move_entity_pos_rot': {
        const m = this.mobs.get(r.varint()); const properties = r.varint(); const path = delta(r, properties >>> 1)
        if (!m) return
        m.ground = !!(properties & 1)
        const turned = name === 'move_entity_pos_rot'
        if (turned) { m.yaw = r.i8() * 360 / 256; m.pitch = r.i8() * 360 / 256 }
        for (const [x, y, z, t] of path) this.step(m, m.x + x, m.y + y, m.z + z, t)
        return
      }
      case 'move_entity_rot': { const m = this.mobs.get(r.varint()); r.bool(); if (m) { m.yaw = r.i8() * 360 / 256; m.pitch = r.i8() * 360 / 256 } return }
      case 'rotate_head': { const m = this.mobs.get(r.varint()); if (m) { m.head = r.i8() * 360 / 256; m.heads = (m.heads || 0) + 1 } return }
      case 'entity_position_sync': { const d = P.decodeEntityPositionSync(p); const m = this.mobs.get(d.entityId); if (m && d.kind === 0) { this.step(m, d.x, d.y, d.z, 60); m.syncs = (m.syncs || 0) + 1 } return }
      case 'teleport_entity': { const d = P.decodeTeleportEntity(p); const m = this.mobs.get(d.entityId); if (m) { m.x = d.x; m.y = d.y; m.z = d.z; m.jumps = (m.jumps || 0) + 1 } return }
      case 'set_equipment': {
        const m = this.mobs.get(r.varint())
        for (let more = true; more;) { const slot = r.u8(); more = !!(slot & 128); const s = stack(r); if (m) { if (s.n) m.wears[slot & 127] = named('item', s.id); else delete m.wears[slot & 127] } if (s.cut) return }
        return
      }
      case 'sound_entity': { const s = sound(r); r.varint(); const m = this.mobs.get(r.varint()); if (m) m.sounds[s] = (m.sounds[s] || 0) + 1; return fact('sound', { name: s, of: m?.type }) }
      case 'sound': { const s = sound(r); r.varint(); return fact('sound', { name: s, x: r.i32() / 8, y: r.i32() / 8, z: r.i32() / 8 }) }
      case 'explode': return fact('boom', { x: r.f64(), y: r.f64(), z: r.f64() })
      case 'command_suggestions': return fact('suggest', { n: (r.varint(), r.varint(), r.varint(), r.varint()) })
      case 'commands': return fact('tree', { bytes: p.length })
      case 'disconnect': return fact('kicked', { text: P.decodeDisconnect(p).text })
      case 'level_chunk_with_light': return this.chunk(p)
      case 'light_update': {
        const cx = r.varint(); const cz = r.varint()
        this.lights.get(`${cx},${cz}`)?.push(lightData(r))
        return near(cx, cz) && say(`light ${cx},${cz}`)
      }
      case 'forget_level_chunk': { const cz = r.i32(); const cx = r.i32(); this.chunks.delete(`${cx},${cz}`); this.lights.delete(`${cx},${cz}`); return near(cx, cz) && say(`forget ${cx},${cz}`) }
      case 'block_update': { const { x, y, z } = r.instruction(); return near(x >> 4, z >> 4) && say(`block ${x},${y},${z} = state ${r.varint()}`) }
      case 'section_blocks_update': {
        const v = r.i64(); const cx = Number(v >> 42n); const cz = Number(BigInt.asIntN(22, v >> 20n))
        return near(cx, cz) && say(`section ${cx},${Number(BigInt.asIntN(20, v))},${cz}: ${r.varint()} blocks`)
      }
    }
  }

  chunk (p) {
    const x = p.readInt32BE(0); const z = p.readInt32BE(4); const key = `${x},${z}`
    this.chunks.set(key, Buffer.from(p))
    this.changed = this.changed.filter(([a, , b]) => a >> 4 !== x || b >> 4 !== z)
    // The light stands at the end, behind the block entities, so this needs the whole chunk read.
    const c = decodeLevelChunk(p); const l = c.light
    this.lights.set(key, [{ sky: [l.skyMask, l.emptySkyMask, l.sky], block: [l.blockMask, l.emptyBlockMask, l.block] }])
    for (const [bx, bz] of want) if (x === bx >> 4 && z === bz >> 4) say(`chunk ${key} column ${bx},${bz}: ${c.heightmaps.map(m => `${m.kind}:${m.data.length}=${height(c, m.kind, bx, bz)}`).join(' ')}`)
  }

  toServer (name, p) {
    const r = new Reader(p)
    if (!IDLE.has(name)) this.acts = (this.acts ?? 0) + 1
    switch (name) {
      case 'move_player_pos': case 'move_player_pos_rot': return fact('at', { x: r.f64(), y: r.f64(), z: r.f64(), tick: this.tick ?? 0 })
      case 'client_tick_end': this.tick = (this.tick ?? 0) + 1; if (pulse) { fs.writeFileSync(`${pulse}.new`, `${this.tick} ${this.acts ?? 0} ${this.shiftless ?? 0} ${this.menu ? 1 : 0}`); fs.renameSync(`${pulse}.new`, pulse) } return
      case 'move_vehicle': return fact('vehicle', { from: 'client', x: r.f64(), y: r.f64(), z: r.f64(), yaw: r.f32() })
      case 'paddle_boat': return fact('paddle', { left: r.bool(), right: r.bool() })
      case 'attack': return fact('attack', { id: r.varint() })
      case 'container_click': { const menu = r.varint(); r.varint(); const slot = r.i16(); const button = r.i8(); const mode = r.varint(); if (mode !== 1) this.shiftless = (this.shiftless ?? 0) + 1; return fact('clicks', { menu, slot, button, mode }) }
      case 'container_close': this.menu = false; return fact('closes')
      case 'bundle_item_selected': return fact('chooses', { slot: r.varint(), at: r.varint() })
      case 'jigsaw_generate': return fact('generate', { at: String(r.i64()), levels: r.varint(), keep: r.bool() })
      case 'set_game_rule': return fact('setsrule', { text: p.toString('latin1') })
      case 'change_game_mode': return fact('asksmode', { mode: r.varint() })
      case 'client_command': return fact('asks', { action: r.varint() })
      case 'use_item': case 'use_item_on': case 'interact': case 'player_action': return fact(name)
      case 'player_command': { r.varint(); return fact(name, { action: ['wake', 'sprint', 'nosprint', 'jump', 'nojump', 'inventory', 'glide'][r.varint()], tick: this.tick ?? 0 }) }
    }
  }
}

const packets = Object.fromEntries(['configuration', 'play'].map(s => [s, Object.fromEntries(['s2c', 'c2s'].map(d => [d, Object.fromEntries(Object.entries(P.ID[s][d]).map(([n, i]) => [i, n]))]))]))
/** Cuts one direction into packets, follows the protocol's phases and hands every packet to `see`. */
function reader (side, session) {
  let buf = Buffer.alloc(0); let phase = side === 'c2s' ? 'handshake' : 'login'
  return d => {
    buf = Buffer.concat([buf, d])
    for (;;) {
      const r = new Reader(buf); let size
      try { size = r.varint(); r.need(size) } catch { return }
      let body = buf.subarray(r.pos, r.pos + size); buf = buf.subarray(r.pos + size)
      if (phase === 'configuration' || phase === 'play') { const h = new Reader(body); const n = h.varint(); body = n ? zlib.inflateSync(body.subarray(h.pos)) : body.subarray(h.pos) }
      const h = new Reader(body); const id = h.varint(); const p = body.subarray(h.pos)
      if (phase === 'handshake') { phase = 'login'; continue }
      // Compression starts behind login_finished on one side and behind login_acknowledged on the other.
      if (phase === 'login') { if (id === (side === 's2c' ? P.ID.login.s2c.login_finished : P.ID.login.c2s.login_acknowledged)) phase = 'configuration'; continue }
      const name = packets[phase][side][id]
      if (phase === 'configuration') {
        if (name === 'finish_configuration') phase = 'play'
        if (name === 'resource_pack_push') { h.i64(); h.i64(); fact('pack', { url: h.string(), hash: h.string(), required: h.bool() }) }
        if (name === 'resource_pack') { h.i64(); h.i64(); fact('answer', { action: ['loaded', 'declined', 'failed', 'accepted', 'downloaded', 'invalid', 'reloadfailed', 'discarded'][h.varint()] }) }
        if (name === 'server_links') fact('links', { text: p.toString('latin1').match(/https?:[!-~]+/g) ?? [] })
        if (name === 'disconnect') fact('kicked', { text: p.toString('latin1').replace(/[^ -~]+/g, ' ') })
        if (name === 'registry_data') { const d = P.decodeRegistryData(p); if (d.registry === 'minecraft:damage_type') session.damages = d.entries.map(e => e.id.replace('minecraft:', '')); if (d.registry === 'minecraft:dimension_type') session.floors = d.entries.map(e => ({ id: e.id, minY: number(e.data, 'min_y') })); if (d.registry === 'minecraft:worldgen/biome') session.biomes = d.entries.map(e => e.id) }
        continue
      }
      if (name === 'start_configuration' || name === 'configuration_acknowledged') phase = 'configuration'
      try { side === 's2c' ? session.toClient(name, p) : session.toServer(name, p) } catch (e) { fact('unread', { name, why: String(e.message) }) }
    }
  }
}

let last = null
let delay = 0 // each way, in ms; `delay N` on stdin changes it
net.createServer(client => {
  const server = net.connect(Number(port), '127.0.0.1')
  const session = last = new Session()
  const see = { s2c: reader('s2c', session), c2s: reader('c2s', session) }
  const watch = (side, d) => { try { see[side](d) } catch (e) { fact('unread', { name: side, why: String(e.message) }); see[side] = () => {} } }
  const later = to => { // passes bytes on, `delay` ms later and never out of turn
    const queue = [] // one timer for all: timers of their own fire out of turn when a millisecond passes between two of them
    const run = () => {
      while (queue.length && queue[0].due <= Date.now()) { const { d } = queue.shift(); if (!to.destroyed) to.write(d) }
      if (queue.length) setTimeout(run, Math.max(1, queue[0].due - Date.now()))
    }
    return d => {
      if (!delay && !queue.length) return to.write(d)
      queue.push({ due: Math.max(queue.at(-1)?.due ?? 0, Date.now() + delay), d })
      if (queue.length === 1) setTimeout(run, delay)
    }
  }
  const down = later(client); const up = later(server)
  server.on('data', d => { down(d); watch('s2c', d) })
  client.on('data', d => { up(d); watch('c2s', d) })
  let over = false
  const end = () => { client.destroy(); server.destroy(); if (!over) { over = true; fact('left') } }
  client.on('close', end).on('error', end); server.on('close', end).on('error', end)
}).listen(Number(listen), '127.0.0.1', () => say(`listening on ${listen}`))
readline.createInterface({ input: process.stdin }).on('line', l => {
  const [cmd, ...a] = l.split(' ')
  if (cmd === 'delay') delay = Number(a[0]) || 0
  if (cmd === 'mobs' && last) fact('mobs', { all: [...last.mobs.values()] })
  if (cmd === 'audit' && last) last.audit(a.map(Number), a.includes('spoil')).catch(e => fact('audit', { why: String(e.stack) }))
  if (cmd === 'cell' && last) try { last.cell(...a.map(Number)) } catch (e) { fact('cell', { missing: true, why: String(e.message) }) }
})
