// A player of the playtest: the test client of ../bot.mjs with a body that walks and falls like vanilla's, and with
// everything the server has said about blocks, items, entities, health and experience.
import zlib from 'zlib'
import { AsyncLocalStorage } from 'async_hooks'
import { Bot } from '../bot.mjs'
import { Reader, Writer, ProtoError, readNbt, componentText, bytesToUuid } from '../lib/wire.mjs'
import * as P from '../lib/packets.mjs'
import { decodeLevelChunk } from '../lib/chunks.mjs'
import * as ids from './ids.mjs'

export const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
export const DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5
const STEP = [[0, -1, 0], [0, 1, 0], [0, 0, -1], [0, 0, 1], [-1, 0, 0], [1, 0, 0]]
const EYES = 1.62, HALF = 0.3, TALL = 1.8, WALK = 0.2158, SPRINT = 0.2806
export const beside = (p, face, n = 1) => ({ x: p.x + STEP[face][0] * n, y: p.y + STEP[face][1] * n, z: p.z + STEP[face][2] * n })
export const plus = (p, x, y, z) => ({ x: p.x + x, y: p.y + y, z: p.z + z })
export const text = p => `${p.x} ${p.y} ${p.z}`

/// The stage whose scenario is running: its `clock` is the last game time its players were told, once a second.
export const scene = new AsyncLocalStorage()

/// Waits for `ready`, for `timeout` milliseconds of a server that keeps its 20 ticks a second. One on a busy machine gets
/// as many ticks as that, in at most four times as long; `late` counts how often that was needed.
export async function until (ready, timeout, why) {
  const began = Date.now(), end = began + timeout, stage = scene.getStore(), first = stage?.clock
  const behind = () => first !== undefined && Date.now() < began + 4 * timeout && stage.clock - first < Math.max(20, timeout / 50 - 20)
  let late = false
  for (;;) {
    const got = await ready()
    if (got) return got
    if (Date.now() > end) {
      if (!behind()) throw new Error(typeof why === 'function' ? why() : why)
      if (!late) { late = true; stage.late++ }
    }
    await sleep(20)
  }
}

/// Something this client does not decode: no fault of the server.
class Unknown extends Error {}

/// A stack with the components this client knows. `parts` has them by name.
export function readStack (r) {
  const count = r.varint()
  if (count <= 0) return null
  const s = { count, id: r.varint(), parts: {} }
  s.name = ids.itemName(s.id)
  readParts(r, s)
  return s
}

function readParts (r, s) {
  const added = r.varint(), removed = r.varint()
  for (let i = 0; i < added; i++) {
    const name = ids.componentName(r.varint())
    if (['damage', 'max_damage', 'max_stack_size', 'repair_cost', 'map_id', 'rarity'].includes(name)) s.parts[name] = r.varint()
    else if (['enchantments', 'stored_enchantments'].includes(name)) {
      s.parts[name] = {}
      for (let n = r.count(256); n > 0; n--) { const e = r.varint(); s.parts[name][e] = r.varint() }
    } else if (['custom_name', 'item_name'].includes(name)) s.parts[name] = componentText(readNbt(r))
    else if (name === 'custom_data') s.parts[name] = readNbt(r)
    else if (name === 'unbreakable') s.parts[name] = true
    else if (name === 'potion_contents') {
      s.parts[name] = r.bool() ? ids.potions[r.varint()] : 'nothing'
      if (r.bool()) r.i32()
      if (r.varint()) throw new Unknown('a potion with effects of its own')
      if (r.bool()) r.string()
    } else if (name === 'container') {
      // What a shulker box holds: for each place whether anything is there, and there the item stands before its count.
      s.parts[name] = []
      for (let n = r.count(256); n > 0; n--) {
        if (!r.bool()) { s.parts[name].push(null); continue }
        const c = { id: r.varint(), count: r.varint(), parts: {} }
        c.name = ids.itemName(c.id); readParts(r, c); s.parts[name].push(c)
      }
    } else throw new Unknown(`component ${name}`)
  }
  for (let i = 0; i < removed; i++) s.parts[ids.componentName(r.varint())] = null
}

function readEntityValue (r) {
  const kind = r.varint()
  switch (kind) {
    case 0: return r.i8()
    case 1: case 12: case 14: case 15: case 19: case 20: return r.varint()
    case 2: return r.varlong()
    case 3: return r.f32()
    case 4: return r.string()
    case 5: return componentText(readNbt(r))
    case 6: return r.bool() ? componentText(readNbt(r)) : null
    case 7: return readStack(r)
    case 8: return r.bool()
    case 9: return [r.f32(), r.f32(), r.f32()]
    case 10: return r.instruction()
    case 11: return r.bool() ? r.instruction() : null
    case 13: return r.bool() ? bytesToUuid(r.uuid()) : null
    case 18: return [r.varint(), r.varint(), r.varint()]
    default: throw new Unknown(`entity data of kind ${kind}`)
  }
}

const readCost = r => {
  const c = { name: ids.itemName(r.varint()), count: r.varint() }
  if (r.varint() !== 0) throw new Unknown('a price with components')
  return c
}

export class Player extends Bot {
  constructor (opts) {
    super({ viewDistance: 4, ...opts })
    this.at = null // where the body is
    this.speed = 0 // up and down, blocks a tick
    this.ground = false
    this.yaw = 0; this.pitch = 0
    this.goal = null
    this.world = new Map() // chunks by "x,z"
    this.dimension = null
    this.entities = new Map()
    this.gone = new Map() // entities that were removed, as they were last
    this.cells = Array(43).fill(null) // 0-8 hotbar, 9-35 the rest, 36-39 feet to head, 40 off hand
    this.grid = Array(5).fill(null) // the player's own crafting: 0 is the result
    this.window = null // the open menu
    this.cursor = null
    this.held = 0
    this.health = null // the last set_health
    this.healths = []
    this.xp = null
    this.effects = new Map()
    this.clocks = new Map() // ticks by the clock's number; most packets name none
    this.maps = new Map()
    this.curses = 0 // how often an elder guardian showed itself
    this.bosses = new Map() // the bars at the top, by UUID: name, progress
    this.counted = new Map() // the statistics, by kind:name
    this.toldStats = 0
    this.texts = []
    this.broken = [] // packets that could not be read
    this.bar = new Map() // the locator bar, by UUID
    this.dialog = null
    this.riding = null
    this.camera = null // whose eyes these are, when not their own
    this.input = 0
    this.boat = null
    this.dead = false
    this.held_still = false
  }

  /// Keeps what goes to and fro for tools/realclient, which reads it as a real client does.
  keep () {
    this.tape = []
    const send = this.conn.send.bind(this.conn)
    this.conn.send = (id, w) => {
      if (this.state === 'play') this.tape.push([1, id, w === undefined ? Buffer.alloc(0) : Buffer.isBuffer(w) ? w : w.bytes()])
      return send(id, w)
    }
  }

  _onPacket (pkt) {
    this.tape?.push([0, pkt.id, pkt.payload])
    super._onPacket(pkt)
  }

  /// The tape as a file: for each packet its way (0 from the server), the length, the number and the contents.
  taped () {
    const all = []
    for (const [way, id, payload] of this.tape) {
      const n = new Writer(); n.varint(id); const number = n.bytes()
      const head = Buffer.alloc(5); head[0] = way; head.writeInt32BE(number.length + payload.length, 1)
      all.push(head, number, payload)
    }
    return zlib.gzipSync(Buffer.concat(all), { level: 1 })
  }

  get id () { return this.playLogin.playerId }

  /// The server's time in ticks: what it said last, once a second, and the own ticks since. Unlike a count of the own ticks alone
  /// it does not fall behind for good when this program is held up.
  get now () { return this.gameTime + Math.min(19, (this.ticks ?? 0) - this.timeAt) }

  async join () {
    await this.login()
    await until(() => this.at && this.block(this.feet()) !== undefined, this.patience ?? 20000, () => `${this.name} joined, but the chunk they stand in never came`)
    this.clock = Date.now()
    const beat = () => {
      if (this.closed) return
      this.clock += 50
      // A stalled process does not send its lost ticks in one burst.
      if (Date.now() - this.clock > 250) this.clock = Date.now()
      try { this._live() } catch (e) { this.connectionError ??= e }
      this.beat = setTimeout(beat, Math.max(0, this.clock + 50 - Date.now()))
    }
    beat()
    await this.settle()
    return this
  }

  close () { clearTimeout(this.beat); super.close() }

  async leave () { this.close(); await sleep(300) }

  // ---- what the server says

  _handle (state, name, decoded, entry, raw) {
    if (state === 'play') {
      if (name === 'player_position' && decoded) {
        // What is relative counts from where the client is.
        const from = this.at ?? { x: 0, y: 0, z: 0 }, r = decoded.relatives
        if (r & 1) decoded.x += from.x
        if (r & 2) decoded.y += from.y
        if (r & 4) decoded.z += from.z
        if (r & 8) decoded.yaw += this.yaw
        if (r & 16) decoded.pitch += this.pitch
        decoded.relatives = 0
        this.at = { x: decoded.x, y: decoded.y, z: decoded.z }
        this.yaw = decoded.yaw; this.pitch = decoded.pitch; this.speed = 0; this.ground = false; this.moves = (this.moves ?? 0) + 1
      }
      if (name === 'respawn' && decoded) {
        this.sentPlayerLoaded = false
        if (decoded.spawn.dimension !== this.dimension) { this.world.clear(); this.entities.clear() }
        this.dimension = decoded.spawn.dimension
        this.dead = false; this.riding = null; this.camera = null; this.goal = null; this.window = null
      }
      if (name === 'login' && decoded) this.dimension = decoded.spawn.dimension
      try { this._hear(name, new Reader(raw.payload), raw.payload) } catch (e) {
        if (!(e instanceof Unknown)) this.broken.push(`${name}: ${e.message}`)
      }
      if (entry.decodeError && !/component|trailing/.test(entry.decodeError)) this.broken.push(`${name}: ${entry.decodeError}`)
    }
    super._handle(state, name, decoded, entry, raw)
  }

  _hear (name, r, payload) {
    switch (name) {
      case 'level_chunk_with_light': this.world.set(`${r.i32()},${r.i32()}`, { payload, changed: new Map(), lights: [] }); break
      case 'light_update': this.world.get(`${r.varint()},${r.varint()}`)?.lights.push(payload); break
      // Whose lead somebody is on, 0 for nobody's.
      case 'set_entity_link': { const e = this.entities.get(r.i32()); if (e) e.tied = r.i32(); break }
      case 'forget_level_chunk': { const v = r.i64(); this.world.delete(`${Number(BigInt.asIntN(32, v))},${Number(v >> 32n)}`); break }
      case 'block_update': { const p = r.instruction(); this._change(p, r.varint()); break }
      case 'section_blocks_update': {
        const s = r.i64()
        const x = Number(BigInt.asIntN(22, s >> 42n)) * 16, z = Number(BigInt.asIntN(22, s >> 20n)) * 16, y = Number(BigInt.asIntN(20, s)) * 16
        for (let n = r.count(4096); n > 0; n--) {
          const b = BigInt(r.varlong()), at = Number(b & 4095n)
          this._change({ x: x + (at >> 8), y: y + (at & 15), z: z + (at >> 4 & 15) }, Number(b >> 12n))
        }
        break
      }
      case 'add_entity': {
        const e = P.decodeAddEntity(payload)
        this.entities.set(e.entityId, { id: e.entityId, uuid: e.uuid, type: ids.entityName(e.typeId), x: e.x, y: e.y, z: e.z, data: {}, worn: {}, riders: [], came: Date.now() })
        break
      }
      case 'remove_entities': for (const id of P.decodeRemoveEntities(payload).entityIds) { if (this.entities.has(id)) this.gone.set(id, this.entities.get(id)); this.entities.delete(id) } break
      case 'move_entity_pos': case 'move_entity_pos_rot': {
        const e = this.entities.get(r.varint()), steps = r.varint() >>> 1
        if (steps) r.bool()
        for (let i = 0; i < Math.max(1, steps); i++) {
          if (steps) r.varint()
          const d = [r.i16(), r.i16(), r.i16()]
          if (e) { e.x += d[0] / 4096; e.y += d[1] / 4096; e.z += d[2] / 4096 }
        }
        break
      }
      case 'entity_position_sync': {
        const e = this.entities.get(r.varint()), kind = r.varint()
        let at
        // A path of steps ends where its last step does.
        if (kind === 0) at = [r.f64(), r.f64(), r.f64()]
        else { for (let n = r.count(1000); n > 0; n--) { at = [r.f64(), r.f64(), r.f64()]; r.varint() } r.bool() }
        r.f32(); r.f32(); r.f32(); r.bool()
        if (r.left()) throw new ProtoError(`${r.left()} bytes too many`)
        if (e) [e.x, e.y, e.z] = at
        break
      }
      case 'teleport_entity': { const d = P.decodeTeleportEntity(payload), e = this.entities.get(d.entityId); if (e) { e.x = d.x; e.y = d.y; e.z = d.z } break }
      case 'set_entity_data': {
        const id = r.varint(), e = id === this.playLogin?.playerId ? (this.self ??= { data: {} }) : this.entities.get(id)
        for (let at = r.u8(); at !== 255; at = r.u8()) { const v = readEntityValue(r); if (e) e.data[at] = v }
        break
      }
      case 'set_equipment': {
        const e = this.entities.get(r.varint())
        for (let more = true; more;) { const slot = r.u8(); more = (slot & 128) !== 0; const s = readStack(r); if (e) e.worn[slot & 127] = s }
        break
      }
      case 'waypoint': {
        // The locator bar: 0 shows somebody, 1 takes them off, 2 says where they went.
        const what = r.varint(), id = r.bool() ? bytesToUuid(r.uuid()) : r.string(), style = r.string()
        const color = r.bool() ? (r.u8() << 16) | (r.u8() << 8) | r.u8() : null
        const form = ['nothing', 'block', 'chunk', 'direction'][r.varint()], at = []
        if (form === 'direction') at.push(r.f32()); else for (let n = { block: 3, chunk: 2 }[form] ?? 0; n > 0; n--) at.push(r.varint())
        if (r.left()) throw new ProtoError(`${r.left()} bytes too many`)
        if (what === 1) this.bar.delete(id); else if (what === 2 && !this.bar.has(id)) throw new ProtoError('news of somebody who is not on the bar'); else this.bar.set(id, { style, color, form, at, news: what })
        break
      }
      case 'show_dialog': { const known = r.varint(); this.dialog = known > 0 ? { number: known - 1 } : { written: readNbt(r) }; if (r.left()) throw new ProtoError(`${r.left()} bytes too many`); break }
      case 'clear_dialog': this.dialog = null; break
      case 'game_event': { const what = r.u8(), v = r.f32(); if (what === 3) this.gameMode = v; if (what === 10) this.curses++; break }
      case 'boss_event': {
        const id = bytesToUuid(r.uuid()), what = r.varint(), b = this.bosses.get(id)
        if (what === 0) { this.bosses.set(id, { name: componentText(readNbt(r)), progress: r.f32(), color: r.varint(), overlay: r.varint(), flags: r.u8() }) } else if (!b) throw new ProtoError('news of a boss bar that is not there')
        else if (what === 1) this.bosses.delete(id); else if (what === 2) b.progress = r.f32(); else if (what === 3) b.name = componentText(readNbt(r))
        else if (what === 4) { b.color = r.varint(); b.overlay = r.varint() } else if (what === 5) b.flags = r.u8(); else throw new ProtoError(`a boss bar can't do ${what}`)
        if (r.left()) throw new ProtoError(`${r.left()} bytes too many`)
        break
      }
      case 'award_stats': {
        // Only what counts, by kind and value: `custom:jump`, `crafted:bread`.
        for (let n = r.count(20000); n > 0; n--) {
          const kind = ids.stats[r.varint()], value = r.varint(), count = r.varint()
          const name = kind === 'custom' ? ids.customStats[value] : kind === 'mined' ? ids.blockNames[value] : /^killed/.test(kind) ? ids.entities[value] : ids.items[value]
          if (!kind || !name) throw new ProtoError(`a statistic there is not: ${kind} ${value}`)
          this.counted.set(`${kind}:${name}`, count)
        }
        if (r.left()) throw new ProtoError(`${r.left()} bytes too many`)
        this.toldStats++
        break
      }
      case 'set_passengers': {
        const id = r.varint(), riders = []
        for (let n = r.count(1000); n > 0; n--) riders.push(r.varint())
        const e = this.entities.get(id)
        if (e) e.riders = riders
        if (riders.includes(this.playLogin?.playerId)) this.riding = id
        else if (this.riding === id) { this.riding = null; this.boat = null }
        break
      }
      case 'container_set_content': {
        const id = r.varint(); this.revision = r.varint()
        const slots = []
        for (let n = r.count(256); n > 0; n--) slots.push(readStack(r))
        this.cursor = readStack(r)
        if (this.window?.id === id) this.window.size = slots.length - 36
        slots.forEach((s, i) => this._slot(id, i, s))
        if (this.window?.id === id) this.window.filled = true
        break
      }
      case 'container_set_slot': { const id = r.varint(); this.revision = r.varint(); const slot = r.i16(); this._slot(id, slot, readStack(r)); break }
      case 'container_set_data': { const id = r.varint(), key = r.i16(), v = r.i16(); if (this.window?.id === id) this.window.data[key] = v; break }
      case 'set_player_inventory': { const cell = r.varint(); this.cells[cell] = readStack(r); break }
      case 'set_cursor_item': this.cursor = readStack(r); break
      case 'set_time': this.gameTime = Number(P.decodeSetTime(payload).gameTime); this.timeAt = this.ticks ?? 0; for (const c of P.decodeSetTime(payload).clocks) this.clocks.set(c.clock, Number(c.totalTicks)); break
      case 'set_held_slot': this.held = r.varint(); break
      case 'open_screen': { const id = r.varint(), type = ids.menuName(r.varint()); this.window = { id, type, title: componentText(readNbt(r)), own: [], data: {}, size: null }; break }
      case 'container_close': this.window = null; break
      case 'set_camera': this.camera = r.varint(); break
      case 'map_item_data': this._map(r); break
      case 'merchant_offers': {
        const id = r.varint(), offers = []
        for (let n = r.count(256); n > 0; n--) offers.push({ cost: readCost(r), gives: readStack(r), also: r.bool() ? readCost(r) : null, out: r.bool(), uses: r.i32(), most: r.i32(), xp: r.i32(), special: r.i32(), factor: r.f32(), demand: r.i32() })
        if (this.window?.id === id) { this.window.offers = offers; this.window.level = r.varint() }
        break
      }
      case 'set_health': {
        this.health = { health: r.f32(), food: r.varint(), saturation: r.f32(), time: Date.now() }
        this.healths.push(this.health)
        if (this.health.health <= 0) { this.dead = true; this.goal = null }
        break
      }
      case 'set_experience': this.xp = { bar: r.f32(), level: r.varint(), total: r.varint() }; break
      case 'update_mob_effect': {
        const id = r.varint(), v = { name: r.varint(), level: r.varint(), ticks: r.varint() }
        if (id === this.id) this.effects.set(v.name, v); else { const e = this.entities.get(id); if (e) (e.effects ??= new Map()).set(v.name, v) }
        break
      }
      case 'remove_mob_effect': { const id = r.varint(), kind = r.varint(); if (id === this.id) this.effects.delete(kind); break }
      case 'system_chat': { const c = P.decodeSystemChat(payload); this.texts.push({ ...c, time: Date.now() }); break }
      case 'player_rotation': { const y = r.f32(), a = r.bool(), x = r.f32(), b = r.bool(); this.yaw = a ? this.yaw + y : y; this.pitch = b ? this.pitch + x : x; break }
    }
  }

  _change (p, state) { this.world.get(`${p.x >> 4},${p.z >> 4}`)?.changed.set(`${p.x},${p.y},${p.z}`, state) }

  _slot (id, slot, stack) {
    if (id === 0) {
      if (slot < 5) this.grid[slot] = stack
      else if (slot < 9) this.cells[39 - (slot - 5)] = stack
      else if (slot < 36) this.cells[slot] = stack
      else if (slot < 45) this.cells[slot - 36] = stack
      else this.cells[40] = stack
    } else if (this.window?.id === id) {
      const k = slot - this.window.size
      if (this.window.size === null || k < 0) this.window.own[slot] = stack
      else this.cells[k < 27 ? k + 9 : k - 27] = stack
    } else if (!this.window && this.shutWindow?.id === id && this.shutWindow.size !== null) {
      const k = slot - this.shutWindow.size
      if (k >= 0) this.cells[k < 27 ? k + 9 : k - 27] = stack
    }
  }

  // ---- the world

  /// A map as this player was told: `scale`, `locked`, 128 rows of 128 `colors`, and `marks` in half pixels from the middle.
  _map (r) {
    const id = r.varint(), scale = r.i8(), locked = r.bool()
    const m = this.maps.get(id) ?? { colors: new Uint8Array(128 * 128), marks: [] }
    this.maps.set(id, m); m.scale = scale; m.locked = locked
    if (r.bool()) {
      m.marks = []
      for (let n = r.count(256); n > 0; n--) m.marks.push({ type: r.varint(), x: r.i8(), y: r.i8(), turn: r.i8(), name: r.bool() ? componentText(readNbt(r)) : null })
    }
    const wide = r.u8()
    if (wide) {
      const high = r.u8(), x0 = r.u8(), y0 = r.u8(), n = r.varint()
      if (n !== wide * high || x0 + wide > 128 || y0 + high > 128) throw new ProtoError(`a piece of a map, ${wide} by ${high} at ${x0} ${y0}, with ${n} colours`)
      for (let i = 0; i < n; i++) m.colors[x0 + i % wide + (y0 + Math.floor(i / wide)) * 128] = r.u8()
    }
    if (r.left()) throw new ProtoError(`${r.left()} bytes too many`)
  }

  feet () { return { x: Math.floor(this.at.x), y: Math.floor(this.at.y + 1e-6), z: Math.floor(this.at.z) } }

  /// The state of a block, undefined where no chunk is known.
  block (p) {
    const c = this.world.get(`${p.x >> 4},${p.z >> 4}`)
    if (!c) return undefined
    const now = c.changed.get(`${p.x},${p.y},${p.z}`)
    if (now !== undefined) return now
    c.decoded ??= decodeLevelChunk(c.payload)
    const low = this.dimension === 'minecraft:overworld' ? -64 : 0
    const s = p.y - low >> 4
    if (s < 0 || s >= c.decoded.sections.length) return 0
    return c.decoded.sections[s].blocks.valueAt((p.y - low & 15) << 8 | (p.z & 15) << 4 | (p.x & 15))
  }

  blockName (p) { return ids.blockName(this.block(p)) }

  async sees (p, want, timeout = 3000, why = '') {
    const ok = typeof want === 'function' ? want : typeof want === 'number' ? s => s === want : s => ids.blockName(s) === want
    return until(() => { const s = this.block(p); return s !== undefined && ok(s) && { state: s } }, timeout,
      () => `${why || `${this.name} should see ${typeof want === 'number' ? describe(want) : typeof want === 'function' ? 'another block' : want} at ${text(p)}`}: there is ${describe(this.block(p))}`)
  }

  near (type, distance = 64, from = this.at) {
    const far = e => Math.hypot(e.x - from.x, e.y - from.y, e.z - from.z)
    return [...this.entities.values()].filter(e => e.type === type && far(e) <= distance).sort((a, b) => far(a) - far(b))
  }

  /// Dropped items of a kind that are in sight.
  lying (name, distance = 64, from = this.at) { return this.near('item', distance, from).filter(e => e.data[8]?.name === name) }

  // ---- the body: one client tick every 50 ms

  _height (x, y, z) {
    // The highest thing to stand on under the feet, and whether anything here is unknown.
    let top = -Infinity
    for (const bx of new Set([Math.floor(x - HALF), Math.floor(x + HALF)])) for (const bz of new Set([Math.floor(z - HALF), Math.floor(z + HALF)])) {
      for (let by = Math.floor(y + 0.6); by >= Math.floor(y) - 5; by--) {
        const s = this.block({ x: bx, y: by, z: bz })
        if (s === undefined) return undefined
        const h = ids.topOf(s)
        if (h > 0 && by + h <= y + 0.6 + 1e-9) { top = Math.max(top, by + h); break }
      }
    }
    return top
  }

  _blocked (x, y, z) {
    for (const bx of new Set([Math.floor(x - HALF), Math.floor(x + HALF)])) for (const bz of new Set([Math.floor(z - HALF), Math.floor(z + HALF)])) {
      for (let by = Math.floor(y); by <= Math.floor(y + TALL - 1e-6); by++) {
        const h = ids.topOf(this.block({ x: bx, y: by, z: bz }) ?? 0)
        if (h > 0 && by + h > y + 0.6 + 1e-9 && by < y + TALL) return true
      }
    }
    return false
  }

  _live () {
    if (this.state !== 'play') return
    this.ticks = (this.ticks ?? 0) + 1
    if (this.dead || !this.at || !this.sentPlayerLoaded) { this.send('play', 'client_tick_end'); return }
    // `LocalPlayer.sendPosition`: who looks through the eyes of another does not say where they are.
    if (this.camera !== null && this.camera !== this.id) { this.send('play', 'client_tick_end'); return }
    if (this.riding !== null) {
      this._ride(); this.send('play', 'client_tick_end'); return
    }
    const old = { ...this.at }, wasGround = this.ground
    const here = this.block(this.feet())
    if (here !== undefined && !this.held_still) {
      const wet = /water|lava/.test(ids.blockName(here))
      let bumped = false
      if (this.goal) {
        const dx = this.goal.x - this.at.x, dz = this.goal.z - this.at.z, d = Math.hypot(dx, dz)
        const pace = Math.min(d, (this.goal.sprint ? SPRINT : WALK) * (wet ? 0.4 : 1))
        if (d > 1e-9) {
          const nx = d === pace ? this.goal.x : this.at.x + dx / d * pace, nz = d === pace ? this.goal.z : this.at.z + dz / d * pace
          if (!this._blocked(nx, this.at.y, nz)) { this.at.x = nx; this.at.z = nz }
          else { bumped = true; if (this.ground && !this._blocked(this.at.x, this.at.y + 1.2, this.at.z)) { this.speed = 0.42; this.ground = false } }
        }
      }
      if (this.gliding) this._glide()
      if (this.leap && this.ground) { this.speed = 0.42; this.ground = false }
      this.leap = false
      if (!this.gliding && !(this.fly && this.gameMode !== 0)) {
        const top = this._height(this.at.x, this.at.y, this.at.z)
        if (top !== undefined) {
          if (this.ground && top <= this.at.y + 0.6 && top >= this.at.y - 1e-9) this.at.y = top
          else {
            if (wet) this.speed = this.swim ? 0.1 : Math.max(-0.12, this.speed * 0.8 - 0.02)
            else if (this.ground) this.speed = (0 - 0.08) * 0.98
            const next = this.at.y + this.speed
            if (this.speed <= 0 && next <= top) { this.at.y = top; this.ground = true; this.speed = 0 } else {
              this.at.y = next; this.ground = false
              if (!wet) this.speed = (this.speed - 0.08) * 0.98
            }
          }
        }
      }
      this.bumped = bumped
    }
    const flags = (this.ground ? 1 : 0) | (this.bumped ? 2 : 0)
    const moved = old.x !== this.at.x || old.y !== this.at.y || old.z !== this.at.z || this.moves !== this.sent?.moves
    const turned = this.sent?.yaw !== this.yaw || this.sent?.pitch !== this.pitch
    if (moved || turned || this.ticks % 20 === 0) this.send('play', 'move_player_pos_rot', P.movePlayerPosRot(this.at.x, this.at.y, this.at.z, this.yaw, this.pitch, flags))
    else if (wasGround !== this.ground) this.send('play', 'move_player_status_only', P.movePlayerStatusOnly(flags))
    this.sent = { yaw: this.yaw, pitch: this.pitch, moves: this.moves }
    this.send('play', 'client_tick_end')
  }

  /// `LivingEntity.updateFallFlyingMovement`, and the push of `FireworkRocketEntity.tick` while one is burning. Ends on the ground.
  _glide () {
    const m = this.gliding, lean = this.pitch * Math.PI / 180, yaw = this.yaw * Math.PI / 180
    const look = { x: -Math.sin(yaw) * Math.cos(lean), y: -Math.sin(lean), z: Math.cos(yaw) * Math.cos(lean) }
    if (this.near('firework_rocket', 12).length) for (const k of ['x', 'y', 'z']) m[k] += look[k] * 0.1 + (look[k] * 1.5 - m[k]) * 0.5
    const flat = Math.hypot(look.x, look.z), went = Math.hypot(m.x, m.z), lift = Math.cos(lean) ** 2
    m.y += 0.08 * (-1 + lift * 0.75)
    if (m.y < 0 && flat > 0) { const c = m.y * -0.1 * lift; m.x += look.x * c / flat; m.y += c; m.z += look.z * c / flat }
    if (lean < 0 && flat > 0) { const c = went * -Math.sin(lean) * 0.04; m.x -= look.x * c / flat; m.y += c * 3.2; m.z -= look.z * c / flat }
    if (flat > 0) { m.x += (look.x / flat * went - m.x) * 0.1; m.z += (look.z / flat * went - m.z) * 0.1 }
    m.x *= 0.99; m.y *= 0.98; m.z *= 0.99
    // Not into what has not come yet: a client waits at the edge of its world.
    if (this.block({ x: Math.floor(this.at.x + m.x), y: 0, z: Math.floor(this.at.z + m.z) }) === undefined) { this.waited = (this.waited ?? 0) + 1; return }
    const top = this._height(this.at.x, this.at.y, this.at.z)
    this.at.x += m.x; this.at.z += m.z
    if (top !== undefined && this.at.y + m.y <= top) { this.at.y = top; this.ground = true; this.speed = 0; this.gliding = null } else { this.at.y += m.y; this.ground = false }
  }

  _ride () {
    this.send('play', 'move_player_rot', P.movePlayerRot(this.yaw, this.pitch, 0))
    const w = new Writer(); w.u8(this.input); this.send('play', 'player_input', w)
    const v = this.entities.get(this.riding)
    if (!v || !/boat|raft/.test(v.type)) return
    // Whoever steers a boat says where it is.
    this.boat ??= { x: v.x, y: v.y, z: v.z, yaw: this.yaw }
    if (this.input & 1) {
      const a = this.boat.yaw * Math.PI / 180, pace = 0.2
      this.boat.x -= Math.sin(a) * pace; this.boat.z += Math.cos(a) * pace
    }
    const p = new Writer(); p.bool((this.input & 1) !== 0); p.bool((this.input & 1) !== 0); this.send('play', 'paddle_boat', p)
    const m = new Writer(); m.f64(this.boat.x); m.f64(this.boat.y); m.f64(this.boat.z); m.f32(this.boat.yaw); m.f32(0); m.bool(false)
    this.send('play', 'move_vehicle', m)
    this.at = { x: this.boat.x, y: this.boat.y, z: this.boat.z }
  }

  /// Until the body stands still on something.
  async settle (timeout = 8000) { await until(() => this.ground && this.speed === 0, timeout, () => `${this.name} still falls at ${JSON.stringify(this.at)}`); await sleep(100) }

  async walk (x, z, { sprint = false, within = 0.05, timeout = 15000 } = {}) {
    if (sprint) this.act(1)
    this.goal = { x, z, sprint }
    try {
      await until(() => this.dead || Math.hypot(x - this.at.x, z - this.at.z) <= within, timeout, () => `${this.name} could not walk to ${x.toFixed(1)} ${z.toFixed(1)}: stuck at ${this.at.x.toFixed(2)} ${this.at.y.toFixed(2)} ${this.at.z.toFixed(2)}`)
    } finally { this.goal = null; if (sprint) this.act(2) }
    if (this.dead) throw new Error(`${this.name} died on the way: ${this.lastText()}`)
  }

  jump () { this.leap = true }

  look (yaw, pitch) { this.yaw = yaw; this.pitch = pitch }

  async lookAt (p) {
    const dx = p.x - this.at.x, dy = p.y - (this.at.y + EYES), dz = p.z - this.at.z
    this.look(Math.atan2(-dx, dz) * 180 / Math.PI, -Math.atan2(dy, Math.hypot(dx, dz)) * 180 / Math.PI)
    await sleep(120)
  }

  // ---- hands

  /// 0 wake up, 1 and 2 sprinting on and off.
  act (action) { const w = new Writer(); w.varint(this.id); w.varint(action); w.varint(0); this.send('play', 'player_command', w) }

  sneak (on) { this.input = on ? 32 : 0; const w = new Writer(); w.u8(this.input); this.send('play', 'player_input', w) }

  swing () { this.send('play', 'punch') }

  select (cell) { this.held = cell; this.send('play', 'set_carried_item', P.setCarriedItem(cell)) }

  stackOf (name) { return this.cells.find(s => s?.name === name) ?? null }
  count (name) { return this.cells.reduce((n, s) => n + (s?.name === name ? s.count : 0), 0) }
  describe () { return this.cells.map((s, i) => s && `${i}: ${s.count} ${s.name}`).filter(Boolean).join(', ') || 'nothing' }

  async has (name, count, timeout = 3000, why = '') {
    await until(() => this.count(name) === count, timeout, () => `${why || `${this.name} should have ${count} ${name}`}: has ${this.count(name)} (${this.describe()})`)
  }

  /// Takes an item of the hotbar in the hand.
  async hold (name) {
    const cell = this.cells.findIndex((s, i) => i < 9 && s?.name === name)
    if (cell < 0) throw new Error(`${this.name} has no ${name} in the hotbar: ${this.describe()}`)
    this.select(cell)
    await sleep(60)
  }

  /// A free place of the hotbar in the hand, or whatever is there.
  async empty () { const cell = this.cells.findIndex((s, i) => i < 9 && !s); if (cell < 0) throw new Error('no free hand'); this.select(cell); await sleep(60) }

  _action (action, pos, face) { const n = this.nextSequence(); this.send('play', 'player_action', P.playerAction(action, pos, face, n)); return n }

  startDig (pos, face = UP) { this._action(0, pos, face); this.swing() }
  endDig (pos, face = UP) { this._action(3, pos, face) }

  /// Breaks a block as a client does that needs `ticks` for it; 0 for those that go at once.
  async dig (pos, ticks, face = UP) {
    await this.lookAt({ x: pos.x + 0.5, y: pos.y + 0.5, z: pos.z + 0.5 })
    this.startDig(pos, face)
    if (!ticks) return
    const end = this.ticks + ticks
    while (this.ticks < end) { await sleep(10); if (this.ticks % 4 === 0) this.swing() }
    this.endDig(pos, face)
  }

  drop (whole = false) { this.send('play', 'player_action', P.playerAction(whole ? 4 : 5, { x: 0, y: 0, z: 0 }, 0, 0)) }

  /// Right click on a block.
  async use (pos, face = UP, hand = 0) {
    const [x, y, z] = STEP[face]
    const hit = [0.5 + x / 2, 0.5 + y / 2, 0.5 + z / 2]
    await this.lookAt({ x: pos.x + hit[0], y: pos.y + hit[1], z: pos.z + hit[2] })
    this.send('play', 'use_item_on', P.useItemOn(hand, pos, face, ...hit, false, false, this.nextSequence()))
    this.swing()
  }

  /// Right click into the air, or towards `at`.
  async useItem (at = null, hand = 0) {
    if (at) await this.lookAt(at)
    const w = new Writer(); w.varint(hand); w.varint(this.nextSequence()); w.f32(this.yaw); w.f32(this.pitch)
    this.send('play', 'use_item', w)
  }

  /// Puts the block in the hand against `pos`, and waits until it is there.
  async place (pos, face, name, timeout = 3000) {
    await this.hold(name)
    await this.use(pos, face)
    return this.sees(beside(pos, face), name, timeout, `${this.name} placed ${name} at ${text(beside(pos, face))}`)
  }

  hit (e) { const w = new Writer(); w.varint(e.id); this.send('play', 'attack', w); this.swing() }

  /// Right click on an entity, at its feet.
  interact (e, { hand = 0, sneaking = false } = {}) {
    const w = new Writer(); w.varint(e.id); w.varint(hand); w.u8(0); w.bool(sneaking)
    this.send('play', 'interact', w)
  }

  // ---- menus

  async open (pos, type, face = UP) {
    const from = this.mark()
    await this.use(pos, face)
    await this.waitFor(p => p.name === 'open_screen', 4000, from).catch(() => { throw new Error(`no menu opened at ${text(pos)} (${this.blockName(pos)})`) })
    return this.opened(type)
  }

  async opened (type) {
    if (this.window.type !== type) throw new Error(`the menu is ${this.window.type}, not ${type}`)
    await until(() => this.window?.filled, 3000, `the ${type} menu came without its contents`)
    return this.window
  }

  async shut () {
    const w = new Writer(); w.varint(this.window?.id ?? 0); this.send('play', 'container_close', w)
    // A late answer to the last click still counts: a client has worked out what that does by itself, this one has not.
    this.shutWindow = this.window && { id: this.window.id, size: this.window.size }; this.window = null
    await sleep(150)
  }

  /// What a slot of the open menu holds.
  slot (n) {
    if (!this.window) return n < 5 ? this.grid[n] : n < 9 ? this.cells[44 - n] : n < 36 ? this.cells[n] : n < 45 ? this.cells[n - 36] : this.cells[40]
    const k = n - this.window.size
    return k < 0 ? this.window.own[n] ?? null : this.cells[k < 27 ? k + 9 : k - 27]
  }

  /// The slot of the open menu that shows an inventory cell.
  slotOf (cell) { return this.window ? this.window.size + (cell < 9 ? cell + 27 : cell - 9) : cell < 9 ? cell + 36 : cell }

  async click (slot, button = 0, input = 0) {
    // The click says that nothing is on the cursor, so that the server tells what is.
    this.cursor = null
    this.send('play', 'container_click', P.containerClick(this.window?.id ?? 0, this.revision ?? 0, slot, button, input))
    await sleep(150)
  }

  shift (slot) { return this.click(slot, 0, 1) }

  /// Carries `count` of an item from the inventory to a slot, one right click each.
  async put (name, slot, count = 1) {
    // On a busy machine the answer to the click before may still be on its way.
    const find = () => this.cells.findIndex((s, i) => i < 36 && s?.name === name && s.count >= count)
    await until(() => find() >= 0, 2000, '').catch(() => {})
    const cell = find()
    if (cell < 0) throw new Error(`${this.name} has not ${count} ${name} to put in slot ${slot}: ${this.describe()}`)
    const all = this.cells[cell].count === count
    await this.click(this.slotOf(cell))
    if (all) { await this.click(slot); return }
    for (let i = 0; i < count; i++) await this.click(slot, 1)
    await this.click(this.slotOf(cell))
  }

  async inSlot (n, name, count, timeout = 3000, why = '') {
    await until(() => { const s = this.slot(n); return name ? s?.name === name && s.count === count : !s }, timeout,
      () => `${why || `slot ${n}`}: should hold ${name ? `${count} ${name}` : 'nothing'}, holds ${this.slot(n) ? `${this.slot(n).count} ${this.slot(n).name}` : 'nothing'}`)
  }

  // ---- words

  lastText () { return this.texts.at(-1)?.text ?? 'nothing was said' }
  /// A text of the server's by its key and what is in it.
  heard (key, from = 0) { return this.texts.slice(from).find(t => JSON.stringify(t.content, (k, v) => typeof v === 'bigint' ? Number(v) : v).includes(key)) }

  /// Types a command and gives the first answer.
  async say (command, timeout = 3000) {
    const from = this.texts.length
    await this.command(command)
    await until(() => this.texts.length > from, timeout, `/${command} was not answered`)
    return this.texts[from]
  }

  /// The statistics, asked for as the client's screen does; gives what stands for a name, 0 for one that never counted.
  async stats () {
    const from = this.toldStats, w = new Writer(); w.varint(1); this.send('play', 'client_command', w)
    await until(() => this.toldStats > from, 3000, 'no answer to the request for statistics')
    return name => this.counted.get(name) ?? 0
  }

  async respawn () { const w = new Writer(); w.varint(0); this.send('play', 'client_command', w) }
}

export function describe (state) {
  if (state === undefined) return 'nothing known'
  const props = Object.entries(ids.propsOf(state)).map(([k, v]) => `${k}=${v}`).join(',')
  return ids.blockName(state) + (props && `[${props}]`)
}
