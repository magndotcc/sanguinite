#!/usr/bin/env node
// The real server is killed again and again while people play on it, and afterwards has to be what they were told.
//   node pkg/mcsave/tools/live_kills.mjs vanilla|compact [--rounds 20] [--seed N] [--autosave] [--spoil]
// Three clients play at once: one places and digs where four chunks meet, one carries stacks between chests, one goes
// from dimension to dimension and leaves a block in each. In every round the server ends in one of four ways:
//   kill       `kill -9` at a random moment, with a `save-all` some time before
//   flush      `kill -9` right after `save-all flush` was answered, while the clients go on
//   stop       a normal stop while they play
//   autosave   (with --autosave, once) `kill -9` some seconds after the save the server makes by itself after five minutes
// With --spoil the files of one kind are put back to an earlier round's before each start: every such round must be found wrong.
// Each chunk must then be as it was at ONE moment: after the first k of the changes its players were told of, in
// their order, and k must reach at least to the last save. So must a pair of chests in one chunk, and each player.
// $BMC_BIN is the program, $BMC_SCRATCH where the world goes, $BMC_REPORTS vanilla's reports.
import fs from 'fs'
import path from 'path'
import { join, reason, until_ } from '../../bmc/testing/client.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'
import { Server, freePort, sleep } from '../../bmc/testing/server.mjs'
import { decodeLevelChunk } from '../../../tools/bot/lib/chunks.mjs'
import { Reader, Writer } from '../../../tools/bot/lib/wire.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'

const args = process.argv.slice(2)
const option = (name, or) => { const i = args.indexOf('--' + name); return i < 0 ? or : Number(args[i + 1]) }
const format = args[0]
if (format !== 'vanilla' && format !== 'compact') throw new Error('which format?')
const ROUNDS = option('rounds', 20)
const reports = process.env.BMC_REPORTS || '/tmp/mc-ref-26/generated/reports'
const ITEMS = JSON.parse(fs.readFileSync(path.join(reports, 'registries.json'), 'utf8'))['minecraft:item'].entries
const item = name => ITEMS['minecraft:' + name].protocol_id
const itemName = new Map(Object.entries(ITEMS).map(([name, e]) => [e.protocol_id, name]))
const WOOL = ['white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black'].map(c => item(c + '_wool'))
const CARGO = ['diamond', 'emerald', 'coal', 'stick', 'brick', 'flint', 'string', 'feather', 'leather', 'wheat', 'paper', 'clay_ball']
const DIMS = ['overworld', 'the_nether', 'the_end']
const LOWEST = { overworld: -64, the_nether: 0, the_end: 0 }

let seed = option('seed', Date.now() % 1e9)
console.log(`${format}, seed ${seed}`)
/** Mulberry32: the same choices for the same seed, though not the same moments. */
function rnd () { seed = (seed + 0x6D2B79F5) | 0; let t = Math.imul(seed ^ seed >>> 15, 1 | seed); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296 }
const pick = n => Math.floor(rnd() * n)

const problems = []
const wrong = text => { problems.push(text); console.log('  WRONG ' + text) }

/** What happened to one thing, in order: `state` after each step, when it was asked for and when its player was told. */
class History {
  constructor (what, first) { this.what = what; this.steps = [{ state: first, asked: 0, told: 0 }] }
  /** A step that was asked for now; call what it gives once the player is told. */
  step (state) { const s = { state, asked: performance.now(), told: Infinity }; this.steps.push(s); return () => { s.told = performance.now() } }
  /** Compares with what is there now. `saved`: all that was told by then must be there. Gives how old the state is that came back. */
  check (now, saved, ended) {
    const fits = this.steps.map((s, i) => s.state === now ? i : -1).filter(i => i >= 0)
    const least = this.steps.findLastIndex(s => s.told <= saved)
    if (!fits.length) { wrong(`${this.what} is as it never was: ${now.slice(0, 300)}; last ${this.steps.at(-1).state.slice(0, 300)}${this.explain(now)}`); return 0 }
    const k = fits.at(-1)
    if (k < least) wrong(`${this.what} went back to step ${k} of ${this.steps.length - 1}, saved was ${least}`)
    // The first change that is missing, if its player knew of it.
    const lost = this.steps[k + 1]
    return lost && lost.told < ended ? (ended - lost.told) / 1000 : 0
  }
}

/** Where a state that never was comes from: the step it is nearest to, and for each part that differs the steps that had it so. */
History.prototype.explain = function (now) {
  const parts = t => new Map(t.split(' ').filter(p => p.includes('=')).map(p => p.split('=')))
  const have = parts(now), steps = this.steps.map(s => parts(s.state))
  const differ = m => [...new Set([...m.keys(), ...have.keys()])].filter(k => m.get(k) !== have.get(k))
  let best = 0; steps.forEach((m, i) => { if (differ(m).length <= differ(steps[best]).length) best = i })
  const ranges = k => { const out = []; steps.forEach((m, i) => { if (m.get(k) !== have.get(k)) return; if (out.length && out.at(-1)[1] === i - 1) out.at(-1)[1] = i; else out.push([i, i]) }); return out.map(r => r.join('-')).join(',') || 'never' }
  return `\n    nearest is step ${best} of ${steps.length - 1}, but for ` + differ(steps[best]).map(k => `${k}: ${have.get(k) ?? 0} not ${steps[best].get(k) ?? 0}, as in steps ${ranges(k)}`).join('; ')
}

const key = p => `${p.x},${p.y},${p.z}`
const floor16 = v => v >> 4

/** A chunk the players change: its blocks at the places they touched, by what they were told. */
class Patch {
  constructor (dim, cx, cz) { this.dim = dim; this.cx = cx; this.cz = cz; this.cells = new Map(); this.history = null; this.begin() }
  text () { return [...this.cells].filter(([, v]) => v !== 0).map(([k, v]) => k + '=' + v).sort().join(' ') }
  begin () { this.history = new History(`chunk ${this.cx} ${this.cz} of ${this.dim}`, this.text()) }
  set (pos, state) { this.cells.set(key(pos), state); return this.history.step(this.text()) }
}

class World {
  constructor () { this.patches = new Map(); this.touched = new Set(); this.states = new Map() }
  patch (dim, pos) {
    const [cx, cz] = [floor16(pos.x), floor16(pos.z)]; const k = `${dim} ${cx} ${cz}`
    if (!this.patches.has(k)) this.patches.set(k, new Patch(dim, cx, cz))
    return this.patches.get(k)
  }
}

let server, say
async function open (keep, props = {}) {
  const s = new Server('live-' + format)
  const file = path.join(s.dir, 'server.properties')
  const port = keep ? Number(/^rcon.port=(\d+)/m.exec(fs.readFileSync(file, 'utf8'))[1]) : await freePort()
  await s.start({ keep, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'level-type': 'minecraft:normal', 'level-seed': '4711', 'view-distance': '4', gamemode: 'creative', 'spawn-protection': '0', 'chunk-format': format, 'sync-chunk-writes': 'false', ...props } })
  const r = new Rcon(port)
  if ((await r.ask(1, 3, 'pw')).id !== 1) throw new Error('no RCON')
  // One command at a time: the answers have no other order.
  let n = 10, last = Promise.resolve()
  say = line => { const mine = last.then(async () => { const a = await r.ask(++n, 2, line); if (!a) throw new Error('RCON is gone'); return a.text }); last = mine.catch(() => {}); return mine }
  server = s
}

/** The state of the block at `pos` by what the bot was told since `from`; undefined if nothing was said. */
function told (b, pos, from) {
  let now
  for (let i = from; i < b.packets.length; i++) {
    const p = b.packets[i]
    if (p.name === 'block_update' && p.decoded && key(p.decoded.pos) === key(pos)) now = p.decoded.state
    if (p.name !== 'section_blocks_update' || !p.decoded) continue
    const at = p.decoded.section
    if (BigInt.asIntN(22, at >> 42n) !== BigInt(pos.x >> 4) || BigInt.asIntN(22, at >> 20n) !== BigInt(pos.z >> 4) || BigInt.asIntN(20, at) !== BigInt(pos.y >> 4)) continue
    for (const c of p.decoded.blocks) if ((BigInt(c) & 4095n) === BigInt((pos.x & 15) << 8 | (pos.z & 15) << 4 | (pos.y & 15))) now = Number(BigInt(c) >> 12n)
  }
  return now
}

/** The chunk as the bot has it since `from` in its list of chunks. */
function chunkOf (b, cx, cz, from = 0) {
  for (let i = b.chunks.length - 1; i >= from; i--) { const p = b.chunks[i].payload; if (p.readInt32BE(0) === cx && p.readInt32BE(4) === cz) return decodeLevelChunk(p) }
  return null
}
const blockAt = (c, dim, pos) => { const y = pos.y - LOWEST[dim]; return c.sections[y >> 4].blocks.valueAt((y & 15) << 8 | (pos.z & 15) << 4 | (pos.x & 15)) }

async function enter (name) {
  const b = await join(server.port, name)
  if (b.state !== 'play') throw new Error(`${name} can't join: ${reason(b)}`)
  await until_(() => b.lastPosition, 15000, name + "'s place")
  fly(b)
  return b
}
const fly = b => { const w = new Writer(); w.u8(2); b.send('play', 'player_abilities', w) }
/** Sends a player somewhere and waits for the chunks there. Gives where its new chunks begin. */
async function send (b, dim, x, y, z, chunks, fresh = false) {
  const mark = b.mark()
  await say(`execute in minecraft:${dim} run tp ${b.name} ${x} ${y} ${z}`)
  await until_(() => b.closed || b.packets.slice(mark).some(p => p.name === 'player_position'), 15000, `${b.name} in ${dim}`)
  fly(b)
  // A new level begins with `respawn`: chunks from before it are the old one's. A client says when it is ready in it.
  const moved = b.packets.slice(mark).findIndex(p => p.name === 'respawn')
  if (moved >= 0) { b.send('play', 'player_loaded'); b.levelFrom = b.packets.slice(0, mark + moved).filter(p => p.name === 'level_chunk_with_light').length } else b.levelFrom ??= 0
  const start = fresh ? b.levelFrom : 0
  await until_(() => b.closed || chunks.every(([cx, cz]) => b.chunks.slice(start).some(c => c.payload.readInt32BE(0) === cx && c.payload.readInt32BE(4) === cz)), 40000, `chunks of ${dim} for ${b.name}`)
  return start
}

// ----- the players -----

const HOME = { digger: [0, 0], carrier: [128, 0], traveller: [0, 160] }

/** Places and digs blocks around the corner of four chunks, 200 blocks up. */
async function digger (world, b, going) {
  const [bx, bz] = HOME.digger
  const air = new Map()
  while (going()) {
    // Some at once, as a fast hand in one tick.
    const some = 1 + pick(6), mark = b.mark(), done = []
    for (let i = 0; i < some; i++) {
      const pos = { x: bx + pick(7) - 3, y: 196 + pick(3), z: bz + pick(7) - 3 }
      if (done.some(d => key(d.pos) === key(pos))) continue
      const p = world.patch('overworld', pos)
      const now = p.cells.get(key(pos)) ?? 0
      if (now !== 0) {
        b.send('play', 'player_action', P.playerAction(0, pos, 1, b.nextSequence()))
        done.push({ pos, tell: p.set(pos, 0), want: 0 })
      } else {
        const wool = WOOL[pick(16)]
        b.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36, P.encodeStack(wool, 1)))
        b.send('play', 'set_carried_item', P.setCarriedItem(0))
        b.send('play', 'use_item_on', P.useItemOn(0, pos, 1, 0.5, 0.5, 0.5, false, false, b.nextSequence()))
        done.push({ pos, tell: p.set(pos, world.states.get(wool)), want: world.states.get(wool) })
      }
      world.touched.add('overworld ' + key(pos))
    }
    b.send('play', 'client_tick_end')
    for (const d of done) {
      await until_(() => b.closed || told(b, d.pos, mark) === d.want, 8000, `the server to say ${d.want} at ${key(d.pos)}, it says ${told(b, d.pos, mark)}`).catch(e => { if (going()) throw e })
      if (told(b, d.pos, mark) !== d.want) return
      d.tell()
    }
    world.count.blocks += done.length
    if (rnd() < 0.3) await sleep(pick(60))
  }
}

/** Two chests in one chunk and one in the next. */
const CHESTS = [[126, 197, 2], [126, 197, 5], [129, 197, 2]].map(([x, y, z]) => ({ x, y, z }))
const contents = slots => slots.map((s, i) => s && s.count > 0 ? `${i}:${s.item}x${s.count}` : null).filter(Boolean).join(' ')

/** What a menu's slots hold by all that was said since it opened. */
function menuSlots (b, menu, from) {
  let slots = null
  for (let i = from; i < b.packets.length; i++) {
    const p = b.packets[i]
    if (p.name === 'container_set_content' && p.decoded?.containerId === menu) slots = p.decoded.slots.slice()
    if (p.name === 'container_set_slot' && p.decoded?.containerId === menu && slots) slots[p.decoded.slot] = p.decoded.stack
  }
  return slots
}
/** The 36 cells of the inventory, the hotbar first, as a chest's menu lists them after its own 27. */
const carried = slots => [...slots.slice(54, 63), ...slots.slice(27, 54)]

/** Takes stacks out of one chest and puts them into another. */
async function carrier (world, b, going) {
  while (going()) {
    const n = pick(3), pos = CHESTS[n], mark = b.mark()
    b.send('play', 'use_item_on', P.useItemOn(0, pos, 1, 0.5, 0.5, 0.5, false, false, b.nextSequence()))
    let menu
    await until_(() => b.closed || (menu = b.packets.slice(mark).find(p => p.name === 'open_screen')), 8000, 'a chest to open').catch(e => { if (going()) throw e })
    if (!menu) return
    const id = new Reader(menu.payload).varint()
    await until_(() => b.closed || menuSlots(b, id, mark), 8000, "the chest's contents").catch(e => { if (going()) throw e })
    if (!menuSlots(b, id, mark)) return
    for (let moves = 1 + pick(4); moves > 0 && going(); moves--) {
      const slots = menuSlots(b, id, mark)
      const full = slots.map((s, i) => s.count > 0 ? i : -1).filter(i => i >= 0)
      if (!full.length) break
      const slot = full[pick(full.length)], stack = slots[slot], own = slot >= 27
      // What a shift-click does to whole stacks of different things: out of the chest from the end of the hotbar on, into it from the start.
      const to = own ? slots.slice(0, 27).findIndex(s => s.count === 0) : [...Array(9).keys()].map(i => 62 - i).concat([...Array(27).keys()].map(i => 53 - i)).find(i => slots[i].count === 0)
      const after = slots.slice(); after[to] = stack; after[slot] = { count: 0, item: 0 }
      world.chests[n] = contents(after.slice(0, 27)); world.bag = contents(carried(after))
      const tell = [world.chestHistory[n === 2 ? 1 : 0].step(n === 2 ? world.chests[2] : world.chests[0] + ' | ' + world.chests[1]), world.bagHistory.step(world.bag)]
      b.send('play', 'container_click', P.containerClick(id, 0, slot, 0, 1)); b.send('play', 'client_tick_end')
      const there = () => { const s = menuSlots(b, id, mark); return contents(s) === contents(after) }
      await until_(() => b.closed || there(), 8000, `the stack to go from ${slot} to ${to}`).catch(e => { if (going()) throw new Error(e.message + `: ${contents(menuSlots(b, id, mark))} and not ${contents(after)}`) })
      if (!there()) return
      for (const t of tell) t()
      world.count.stacks++
    }
    const w = new Writer(); w.varint(id); b.send('play', 'container_close', w)
    await sleep(pick(80))
  }
}

/** Goes from dimension to dimension and leaves a block in each. */
async function traveller (world, b, going) {
  const [bx, bz] = HOME.traveller
  while (going()) {
    const dim = DIMS[world.trip++ % 3]
    const at = { x: bx + 0.5 + pick(3) * 16, y: 200, z: bz + 0.5 }
    const pos = { x: Math.floor(at.x) + pick(7) - 3, y: 197, z: Math.floor(at.z) + pick(7) - 3 }
    const tell = world.placeHistory.step(`${dim} ${at.x} ${at.y} ${at.z}`)
    try { await send(b, dim, at.x, at.y, at.z, [[floor16(at.x), floor16(at.z)], [floor16(pos.x), floor16(pos.z)]], true) } catch (e) { if (going()) throw e; return }
    if (b.closed) return
    tell()
    const p = world.patch(dim, pos)
    if ((p.cells.get(key(pos)) ?? 0) === 0) {
      const wool = WOOL[pick(16)], want = world.states.get(wool), mark = b.mark()
      b.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36, P.encodeStack(wool, 1)))
      b.send('play', 'set_carried_item', P.setCarriedItem(0))
      const ok = p.set(pos, want)
      world.touched.add(dim + ' ' + key(pos))
      b.send('play', 'use_item_on', P.useItemOn(0, pos, 1, 0.5, 0.5, 0.5, false, false, b.nextSequence())); b.send('play', 'client_tick_end')
      await until_(() => b.closed || told(b, pos, mark) === want, 8000, `the traveller's block in ${dim}`).catch(e => { if (going()) throw e })
      if (told(b, pos, mark) !== want) return
      ok()
      world.count.blocks++
    }
    world.count.trips++
    await sleep(pick(200))
  }
}

// ----- what came back -----

const items = text => {
  const out = []
  for (const m of text.matchAll(/\{[^{}]*\}/g)) {
    const [slot, id, count] = [/Slot: (\d+)b/, /id: "([^"]+)"/, /count: (\d+)/].map(r => r.exec(m[0])?.[1])
    if (slot === undefined || id === undefined || count === undefined) throw new Error('an odd stack: ' + m[0])
    out[Number(slot)] = { item: ITEMS[id].protocol_id, count: Number(count) }
  }
  return contents([...out])
}
const chest = async pos => { const t = await say(`data get block ${pos.x} ${pos.y} ${pos.z} Items`); return /no elements|Found no/.test(t) ? '' : items(t) }
/** Cells 0 to 35, the hotbar first. */
async function bagOf (name) { const t = await say(`data get entity ${name} Inventory`); return items(t) }
async function placeOf (name) {
  const at = /\[(-?[\d.]+)d, (-?[\d.]+)d, (-?[\d.]+)d\]/.exec(await say(`data get entity ${name} Pos`))
  const dim = /"minecraft:(\w+)"/.exec(await say(`data get entity ${name} Dimension`))
  return `${dim[1]} ${Number(at[1])} ${Number(at[2])} ${Number(at[3])}`
}

const NAMES = []
for (const [name, b] of Object.entries(JSON.parse(fs.readFileSync(path.join(reports, 'blocks.json'), 'utf8')))) for (const s of b.states) NAMES[s.id] = name.slice(10)
const FLUID = /^(water|lava|bubble_column)$/, MADE = /^(cobblestone|stone|obsidian)$/, FALLS = /^(sand|red_sand|gravel)$/
/** Whether the game itself may have made `now` of `before` by its scheduled ticks: fluids flow, sand and gravel fall (into them, and leave them behind), leaves find their distance, a leaf rises again. */
const grown = (before, now) => { const [a, b] = [NAMES[before], NAMES[now]]; return a === b || FLUID.test(b) || (FLUID.test(a) && (b === 'air' || b === 'cave_air' || MADE.test(b))) || ((FLUID.test(a) || a === 'air' || a === 'cave_air') && FALLS.test(b)) || (FALLS.test(a) && (b === 'air' || b === 'cave_air')) }

/** The natural part of a chunk, to be the same after a restart. */
function terrain (c, dim) { return c.sections.map(s => { const out = new Uint16Array(4096); for (let i = 0; i < 4096; i++) out[i] = s.blocks.valueAt(i); return out }) }

async function look (world, saved, ended, again) {
  const ages = []
  const [d, c, t] = await Promise.all(['Digger', 'Carrier', 'Traveller'].map(enter))
  if (again) {
    ages.push(world.placeHistory.check(await placeOf('Traveller'), saved, ended))
    ages.push(world.bagHistory.check(await bagOf('Carrier'), saved, ended))
    const now = await scores()
    ages.push(world.scoreHistory.check(now, saved, ended))
  }
  const seen = new Map()
  const collect = (b, dim, from) => { for (const one of b.chunks.slice(from)) { const x = decodeLevelChunk(one.payload); seen.set(`${dim} ${x.x} ${x.z}`, x) } }
  await send(d, 'overworld', 0.5, 200, 0.5, [[0, 0], [-1, 0], [0, -1], [-1, -1]])
  await send(c, 'overworld', 128.5, 198, 3.5, [[7, 0], [8, 0]])
  collect(d, 'overworld', 0)
  // Its own level last: only a level newly entered is sent from the start.
  const own = (await placeOf('Traveller')).split(' ')[0], order = [...DIMS.filter(d => d !== own), own]
  for (const dim of order) {
    const start = await send(t, dim, HOME.traveller[0] + 16.5, 200, HOME.traveller[1] + 0.5, [[-1, 9], [0, 9], [1, 9], [2, 9], [-1, 10], [0, 10], [1, 10], [2, 10]], true)
    for (const one of t.chunks.slice(start)) { const x = decodeLevelChunk(one.payload); seen.set(`${dim} ${x.x} ${x.z}`, x) }
  }
  if (again) {
    ages.push(world.chestHistory[0].check(await chest(CHESTS[0]) + ' | ' + await chest(CHESTS[1]), saved, ended))
    ages.push(world.chestHistory[1].check(await chest(CHESTS[2]), saved, ended))
  }
  for (const p of world.patches.values()) {
    const chunk = seen.get(`${p.dim} ${p.cx} ${p.cz}`)
    if (!chunk) { wrong(`chunk ${p.cx} ${p.cz} of ${p.dim} wasn't sent`); continue }
    for (const k of p.cells.keys()) { const [x, y, z] = k.split(',').map(Number); p.cells.set(k, blockAt(chunk, p.dim, { x, y, z })) }
    ages.push(p.history.check(p.text(), saved, ended))
    p.begin()
  }
  // The land: whatever nobody touched is as it was.
  let same = 0
  for (const [k, chunk] of seen) {
    const dim = k.split(' ')[0], land = terrain(chunk, dim), before = world.land.get(k)
    let differ = 0, first = ''
    if (before) {
      for (let s = 0; s < land.length; s++) for (let i = 0; i < 4096; i++) {
        if (land[s][i] === before[s][i]) continue
        const pos = { x: chunk.x * 16 + (i & 15), y: LOWEST[dim] + s * 16 + (i >> 8), z: chunk.z * 16 + (i >> 4 & 15) }
        if (world.touched.has(dim + ' ' + key(pos))) continue
        // The half of a tall plant whose other half was washed away.
        const at = (y, of) => of[s + (y >> 4)]?.[(y & 15) << 8 | (i & 255)], y = i >> 8
        const washed = NAMES[land[s][i]] === 'air' && [y - 1, y + 1].some(o => NAMES[at(o, before)] === NAMES[before[s][i]] && FLUID.test(NAMES[at(o, land)]))
        // Lava and water that met, in the place of something they washed away first.
        const met = MADE.test(NAMES[land[s][i]]) && [i - 256, i + 256, i - 16, i + 16, i - 1, i + 1].some(o => [before, land].some(of => FLUID.test(NAMES[of[s + (o >> 12)]?.[o & 4095]])))
        if (washed || met || grown(before[s][i], land[s][i])) { world.count.grown++; continue }
        differ++; first ||= `${key(pos)}: ${before[s][i]} is ${land[s][i]}, ${NAMES[before[s][i]]} is ${NAMES[land[s][i]]}`
      }
      if (differ) wrong(`${differ} blocks nobody touched changed in chunk ${k}, first ${first}`); else same++
    }
    world.land.set(k, land)
  }
  world.count.land += same
  return { players: [d, c, t], age: Math.max(0, ...ages) }
}
const scores = async () => /(\d+)/.exec(await say('scoreboard players get round moves').then(t => t.replace(/^\D*/, '')))?.[1] ?? 'none'

/** Reads what the world is now, as the first state of the next round. */
async function begin (world) {
  world.chests = [await chest(CHESTS[0]), await chest(CHESTS[1]), await chest(CHESTS[2])]
  world.bag = await bagOf('Carrier')
  world.chestHistory = [new History('the two chests of one chunk', world.chests[0] + ' | ' + world.chests[1]), new History('the third chest', world.chests[2])]
  world.bagHistory = new History("the carrier's inventory", world.bag)
  world.placeHistory = new History("the traveller's place", await placeOf('Traveller'))
  world.scoreHistory = new History('a score', await scores())
}

/** Twelve different stacks in the three chests and nothing else, as every round starts. */
async function fill () {
  for (const [i, pos] of CHESTS.entries()) {
    await say(`setblock ${key(pos).replaceAll(',', ' ')} chest`)
    const stacks = [0, 1, 2, 3].map(k => `{Slot:${k * 5}b,id:"minecraft:${CARGO[i * 4 + k]}",count:${i * 4 + k + 2}}`)
    const a = await say(`data merge block ${key(pos).replaceAll(',', ' ')} {Items:[${stacks}]}`); if (!/Modified|already have/.test(a)) throw new Error('data merge: ' + a)
  }
  await say('clear Carrier')
}

/** Every stack that exists, wherever it is. */
const cargo = world => [...world.chests, world.bag].flatMap(t => t.split(' ').filter(Boolean)).map(t => t.split(':')[1]).sort().join(' ')

/** How the server ends in a round. */
const ends = i => SPOIL ? 'stop' : ONE_LONG && i === 0 ? 'autosave' : ['kill', 'kill', 'flush', 'kill', 'stop'][i % 5]
const ONE_LONG = args.includes('--autosave')

/** What --spoil puts back, one kind a round. The files of a round before are missing nothing but that round. */
const SPOILS = ['dimensions/minecraft/overworld', 'dimensions/minecraft/the_nether', 'dimensions/minecraft/the_end', 'players', 'data']
const SPOIL = args.includes('--spoil')

const world = new World()
Object.assign(world, { trip: 0, land: new Map(), count: { blocks: 0, stacks: 0, trips: 0, land: 0, grown: 0 } })
const tally = {}

await open(false)
for (const line of ['gamerule random_tick_speed 0', 'gamerule spawn_mobs false', 'gamerule fire_spread_radius_around_player 0', 'scoreboard objectives add moves dummy', 'scoreboard players set round moves 0', 'difficulty peaceful']) await say(line)
let { players } = await look(world, 0, 0, false)
// What each colour's block is called on the wire, by placing one.
for (const [i, wool] of WOOL.entries()) {
  const pos = { x: 40, y: 150, z: 40 }, mark = players[0].mark()
  await say(`setblock ${pos.x} ${pos.y} ${pos.z} ${itemName.get(wool)}`)
  await until_(() => told(players[0], pos, mark) > 0, 5000, 'wool ' + i)
  world.states.set(wool, told(players[0], pos, mark))
}
await say('setblock 40 150 40 air')
await fill()
const flushed = async () => { const t = await say('save-all flush'); if (!/Saved the game/.test(t)) { console.log(t, server.log.slice(-3000)); return false } return true }
if (!await flushed()) throw new Error('save-all flush failed')
await begin(world)
let all = cargo(world)
if (all.split(' ').length !== 12) throw new Error('the chests were not filled: ' + all + '; ' + await say(`data get block ${key(CHESTS[0]).replaceAll(',', ' ')}`) + server.log.slice(-1500))

async function keepBefore () { if (!await flushed()) throw new Error('save-all flush failed'); fs.rmSync(path.join(server.dir, 'before'), { recursive: true, force: true }); fs.cpSync(path.join(server.dir, 'world'), path.join(server.dir, 'before'), { recursive: true }) }
if (SPOIL) await keepBefore()

for (let round = 0; round < ROUNDS; round++) {
  const how = ends(round)
  let going = true, stopping = false
  const work = [digger, carrier, traveller].map((play, i) => play(world, players[i], () => going).catch(e => { if (going && !stopping) wrong(`round ${round}: ${e.message}`) }))
  // A number the server keeps in its saved data, as the clients' things go on.
  const count = (async () => { for (let n = round * 1000 + 1; going; n++) { const tell = world.scoreHistory.step(String(n)); try { await say(`scoreboard players set round moves ${n}`); tell() } catch { return } await sleep(30) } })()
  let saved = 0
  const began = performance.now()
  if (how === 'autosave') {
    // Five minutes of ticks. All of it is said to be saved some seconds later.
    await sleep(299000 - (performance.now() - server.startedAt)); saved = performance.now(); await sleep(9000 + pick(3000))
  } else {
    await sleep(300 + pick(4000))
    if (how === 'kill') {
      // Told before `save-all` is asked for, and three seconds to write it: that must be there. Sometimes there's no time.
      const at = performance.now()
      await say('save-all'); await sleep(rnd() < 0.7 ? 3000 + pick(3000) : pick(1500))
      if (performance.now() - at >= 3000) saved = at
    } else if (how === 'flush') {
      saved = performance.now()
      if (!await flushed()) wrong('save-all flush failed')
      await sleep(pick(30))
    }
  }
  const asked = performance.now()
  if (how === 'stop') saved = asked
  stopping = true
  const { code } = await server.stop(how === 'stop' ? 'SIGTERM' : 'SIGKILL')
  const ended = performance.now()
  going = false
  if (how === 'stop' && code !== 0) wrong(`round ${round}: the stop gave ${code}`)
  await Promise.all([...work, count])
  for (const b of players) b.close()
  if (/ERROR|[Dd]amaged|panic|trap/.test(server.log)) wrong(`round ${round}: ${/.*(ERROR|[Dd]amaged|panic|trap).*/.exec(server.log)[0]}`)
  const known = problems.length
  if (SPOIL) { const at = path.join(server.dir, 'world', SPOILS[round % 5]); fs.rmSync(at, { recursive: true }); fs.cpSync(path.join(server.dir, 'before', SPOILS[round % 5]), at, { recursive: true }) }
  await open(true)
  const back = await look(world, saved, how === 'stop' ? asked : ended, true)
  players = back.players
  if (/ERROR|[Dd]amaged|panic|trap/.test(server.log)) wrong(`round ${round}: after the start: ${/.*(ERROR|[Dd]amaged|panic|trap).*/.exec(server.log)[0]}`)
  await begin(world)
  // Chunks and players are saved at different moments, in vanilla too, so that a kill between them may lose or double a stack
  // on its way. After a stop there's no such excuse.
  const now = cargo(world)
  const moved = now !== all
  if (moved && how === 'stop') wrong(`round ${round}: the stacks are ${now} and were ${all}`)
  tally[how] ??= { rounds: 0, stacks: 0, oldest: 0 }
  tally[how].rounds++; tally[how].stacks += moved ? 1 : 0; tally[how].oldest = Math.max(tally[how].oldest, back.age)
  console.log(`round ${round} ${how} after ${((asked - began) / 1000).toFixed(1)} s: ${world.count.blocks} blocks, ${world.count.stacks} stacks, ${world.count.trips} trips so far; the oldest thing lost was ${back.age.toFixed(1)} s old${moved ? '; a stack on its way between chunk and player was lost or doubled' : ''}`)
  if (moved) { await fill(); await begin(world) }
  all = cargo(world)
  if (SPOIL) {
    if (problems.length === known) throw new Error(`the checker says nothing though ${SPOILS[round % 5]} is from the round before`)
    problems.length = known
    await keepBefore()
  }
}
for (const b of players) b.close()
const last = await server.stop()
if (last.code !== 0) wrong(`the last stop gave ${last.code}`)
const folder = path.join(server.dir, 'world')
const damaged = fs.readdirSync(folder, { recursive: true }).filter(f => /damaged|\.tmp|corrupt/.test(f))
if (damaged.length) wrong('left behind: ' + damaged.join(' '))
console.log(`${format}: ${ROUNDS} rounds ${JSON.stringify(tally)}, ${JSON.stringify(world.count)}; ${problems.length} wrong; the world is ${folder}`)
process.exit(problems.length ? 1 : 0)
