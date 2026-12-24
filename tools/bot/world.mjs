#!/usr/bin/env node
// Two clients and the blocks between them: node tools/bot/world.mjs --port N [--only a,b] [--off]
// Needs a server with gamemode=creative. Everything is built in the air above the spawn, each scenario at its own height.
// `--off` runs every scenario against a server without its feature: the packets that would tell of it are thrown away
// on their way in. Each must then fail; one that passes checks nothing.
import crypto from 'crypto'
import { Bot } from './bot.mjs'
import { Reader, Writer } from './lib/wire.mjs'
import * as P from './lib/packets.mjs'

// Registry numbers of 26.4.1, from vanilla's reports/registries.json.
const ITEM = { stone: 1, dirt: 67, birch_sapling: 91, bone_meal: 1239, chest: 416, furnace: 419, piston: 852, hopper: 857, lever: 862, tnt: 876, flint_and_steel: 1028, coal: 1033, raw_iron: 1040, iron_ingot: 1041, oak_sign: 1125 }
const LEAVES = [323, 350], LOG = [145, 147] // birch, from reports/blocks.json
const ENTITY = { item: 74, tnt: 138 }
const UP = 1, SOUTH = 3, WEST = 4
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
function assert (ok, text) { if (!ok) throw new Error(text) }

/// A player who builds: in creative mode, in the air at a height of their own.
class Builder extends Bot {
  async arrive (level, side, meet) {
    if (this.gameMode !== 1) throw new Error(`the server is in game mode ${this.gameMode}, not in creative mode`)
    const start = { ...this.lastPosition }
    const w = new Writer(); w.u8(2); this.send('play', 'player_abilities', w) // flying
    const goal = { x: Math.floor(meet.x) + 0.5 + side, y: 200 + level * 8, z: Math.floor(meet.z) + 0.5 }
    // Up first and then across. Whoever goes more than ten blocks in a tick is sent back, and goes on from there; two
    // places in one of the client's ticks end the connection.
    let at = start, known = this.lastPosition
    const step = (from, to) => from + Math.max(-4, Math.min(4, to - from))
    while (at.y !== goal.y || at.x !== goal.x || at.z !== goal.z || this.lastPosition !== known) {
      if (this.lastPosition !== known) { known = this.lastPosition; at = { ...known } }
      if (at.y !== goal.y) at.y = step(at.y, goal.y); else { at.x = step(at.x, goal.x); at.z = step(at.z, goal.z) }
      this.go(at)
      await sleep(60)
    }
    this.at = goal
    this.floor = { x: Math.floor(goal.x) - side, y: goal.y, z: Math.floor(goal.z) }
    // The chunk they build in has to be there for them.
    await this.waitFor(p => p.name === 'level_chunk_with_light' && p.payload.readInt32BE(0) === Math.floor(goal.x / 16) && p.payload.readInt32BE(4) === Math.floor(goal.z / 16), 20000)
  }

  /// One client tick with a move in it.
  go (to, flags = 0) {
    this.send('play', 'move_player_pos', P.movePlayerPos(to.x, to.y, to.z, flags))
    this.send('play', 'client_tick_end')
  }

  hold (item, count = 1, cell = 0) {
    this.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36 + cell, P.encodeStack(item, count)))
    this.send('play', 'set_carried_item', P.setCarriedItem(cell))
  }

  look (yaw, pitch) { this.send('play', 'move_player_rot', P.movePlayerRot(yaw, pitch, 0)) }

  use (pos, face = UP, [x, y, z] = [0.5, 0.5, 0.5]) {
    this.send('play', 'use_item_on', P.useItemOn(0, pos, face, x, y, z, false, false, this.nextSequence()))
  }

  /// Puts a block right where `pos` is: air gives way to it.
  put (pos, item, face = UP, hit) { this.hold(item); this.use(pos, face, hit) }

  async open (pos) {
    // Another player may have put it there a moment ago.
    await until(() => this.stateOf(pos, 0) > 0, 4000, `${this.name} sees no block at ${text(pos)}`)
    const from = this.mark()
    this.hold(0, 0)
    this.use(pos)
    const p = await this.waitFor(p => p.name === 'open_screen', 4000, from).catch(() => { throw new Error(`no menu opened at ${text(pos)}`) })
    this.menu = new Reader(p.payload).varint()
    this.opened = from
    return this.menu
  }

  /// Shift-clicks a slot of the open menu.
  shift (slot) { this.send('play', 'container_click', P.containerClick(this.menu, 0, slot, 0, 1)) }

  /// What a slot of the open menu holds by all that was said since it opened.
  slot (n) {
    let now = null
    for (const p of this.packets.slice(this.opened)) {
      if (p.name === 'container_set_content' && p.decoded?.containerId === this.menu) now = p.decoded.slots[n]
      if (p.name === 'container_set_slot' && p.decoded?.containerId === this.menu && p.decoded.slot === n) now = p.decoded.stack
    }
    return now
  }

  async sees (n, item, count, timeout = 5000) {
    await until(() => { const s = this.slot(n); return s && s.item === item && s.count === count }, timeout, () => `${this.name} sees ${JSON.stringify(this.slot(n))} in slot ${n}, not ${count} of item ${item}`)
  }

  /// The state of a block by what was said since `from`.
  stateOf (pos, from) {
    let now
    for (const p of this.packets.slice(from)) {
      if (p.name === 'block_update' && p.decoded && p.decoded.pos.x === pos.x && p.decoded.pos.y === pos.y && p.decoded.pos.z === pos.z) now = p.decoded.state
      if (p.name !== 'section_blocks_update' || !p.decoded) continue
      const at = p.decoded.section
      if (BigInt.asIntN(22, at >> 42n) !== BigInt(pos.x >> 4) || BigInt.asIntN(22, at >> 20n) !== BigInt(pos.z >> 4) || BigInt.asIntN(20, at) !== BigInt(pos.y >> 4)) continue
      for (const b of p.decoded.blocks) if ((BigInt(b) & 4095n) === BigInt((pos.x & 15) << 8 | (pos.z & 15) << 4 | (pos.y & 15))) now = Number(BigInt(b) >> 12n)
    }
    return now
  }
}

const text = p => `${p.x},${p.y},${p.z}`
const plus = (p, x, y, z) => ({ x: p.x + x, y: p.y + y, z: p.z + z })

async function until (ready, timeout, why) {
  const end = Date.now() + timeout
  while (!ready()) {
    if (Date.now() > end) throw new Error(typeof why === 'function' ? why() : why)
    await sleep(40)
  }
}

function blockEvents (bot, pos, from) {
  const out = []
  for (const p of bot.packets.slice(from)) {
    if (p.name !== 'block_event') continue
    const r = new Reader(p.payload); const at = r.instruction()
    if (at.x === pos.x && at.y === pos.y && at.z === pos.z) out.push([r.u8(), r.u8()])
  }
  return out
}

/// Entities of a type that came into sight since `from`.
const came = (bot, type, from) => bot.packets.slice(from).filter(p => p.name === 'add_entity' && p.decoded?.typeId === type)

async function chest_shared ({ a, b }) {
  const pos = plus(a.floor, 1, 0, 1)
  a.put(pos, ITEM.chest)
  const from = b.mark()
  await a.open(pos)
  await b.open(pos)
  await until(() => blockEvents(b, pos, from).some(([kind, n]) => kind === 1 && n === 2), 3000, 'the lid does not know of two who look in')
  a.hold(ITEM.dirt, 5)
  await sleep(100)
  a.shift(27 + 27) // the first cell of the hotbar
  await b.sees(0, ITEM.dirt, 5)
  b.shift(0)
  await until(() => a.slot(0)?.count === 0, 3000, 'the first player still sees what the second took')
  return 'five dirt went through a chest from one player to the other'
}

async function sign_edited ({ a, b }) {
  const pos = plus(a.floor, 1, 0, 1)
  a.put(plus(pos, 0, -1, 0), ITEM.stone)
  const from = a.mark()
  a.put(plus(pos, 0, -1, 0), ITEM.oak_sign)
  await a.waitFor(p => p.name === 'open_sign_editor', 4000, from).catch(() => { throw new Error('the sign did not open for its writer') })
  const words = 'w' + crypto.randomBytes(6).toString('hex')
  const w = new Writer(); w.i64(P.packBlockPos(pos.x, pos.y, pos.z)); w.string(words); w.string(''); w.string(''); w.string(''); w.varint(0)
  const mark = b.mark()
  a.send('play', 'sign_update', w)
  await b.waitFor(p => p.name === 'block_entity_data' && p.payload.includes(words), 4000, mark).catch(() => { throw new Error('the other player was not shown the words') })
  return 'the other player reads what was written'
}

async function furnace_smelts ({ a, b }) {
  const pos = plus(a.floor, 1, 0, 1)
  a.put(pos, ITEM.furnace)
  await a.open(pos)
  a.hold(ITEM.raw_iron, 1); await sleep(100); a.shift(3 + 27)
  await a.sees(0, ITEM.raw_iron, 1)
  a.hold(ITEM.coal, 1); await sleep(100)
  const from = b.mark()
  a.shift(3 + 27)
  const began = Date.now()
  await until(() => b.stateOf(pos, from) > 0, 3000, 'the other player does not see the furnace burn')
  await a.sees(2, ITEM.iron_ingot, 1, 14000)
  const took = Date.now() - began
  assert(took > 8500, `smelted in ${took} ms, not in 200 ticks`)
  return `one ingot after ${took} ms`
}

async function hopper_line ({ a, b }) {
  const low = plus(a.floor, 1, 0, 1)
  a.put(low, ITEM.chest)
  // Hoppers placed against a block's top point down into it.
  a.put(plus(low, 0, 1, 0), ITEM.hopper)
  a.put(plus(low, 0, 2, 0), ITEM.hopper)
  await b.open(low)
  await a.open(plus(low, 0, 2, 0))
  a.hold(ITEM.dirt, 4); await sleep(100)
  a.shift(5 + 27)
  const began = Date.now()
  await b.sees(0, ITEM.dirt, 4, 8000)
  const took = Date.now() - began
  assert(took > 1000, `four items in ${took} ms: faster than one in eight ticks`)
  return `four dirt through two hoppers in ${took} ms`
}

async function piston_door ({ a, b }) {
  const pos = plus(a.floor, 1, 0, 1)
  a.put(plus(pos, 0, -1, 0), ITEM.stone)
  a.look(0, 90) // looking down makes it push up
  await sleep(100)
  a.put(pos, ITEM.piston)
  a.put(plus(pos, 0, 1, 0), ITEM.stone)
  a.put(plus(pos, -1, -1, 0), ITEM.lever, WEST)
  await until(() => a.stateOf(plus(pos, -1, -1, 0), 0) > 0, 3000, 'there is no lever')
  const from = [a.mark(), b.mark()]
  a.hold(0, 0)
  a.use(plus(pos, -1, -1, 0), WEST)
  for (const [bot, mark] of [[a, from[0]], [b, from[1]]]) {
    await until(() => blockEvents(bot, pos, mark).some(([kind]) => kind === 0), 3000, `${bot.name} is not told that the piston pushes`)
    await until(() => bot.stateOf(plus(pos, 0, 2, 0), mark) === ITEM.stone, 3000, `${bot.name} does not see the stone one higher: ${bot.stateOf(plus(pos, 0, 2, 0), mark)}`)
  }
  return 'both saw the piston lift the stone'
}

async function tree_grows ({ a, b }) {
  const pos = plus(a.floor, 2, 0, 2)
  a.put(plus(pos, 0, -1, 0), ITEM.dirt)
  a.put(pos, ITEM.birch_sapling)
  await until(() => b.stateOf(pos, 0) > 0, 3000, 'there is no sapling')
  const from = [a.mark(), b.mark()]
  const within = (state, [low, high]) => state >= low && state <= high
  a.hold(ITEM.bone_meal)
  let meals = 0
  // Each meal works with a chance of 0.45, and it takes two.
  while (meals < 60 && !within(a.stateOf(pos, from[0]), LOG)) { a.use(pos, UP); meals++; await sleep(100) }
  for (const [bot, mark] of [[a, from[0]], [b, from[1]]]) {
    await until(() => within(bot.stateOf(plus(pos, 0, 3, 0), mark), LOG), 2000, `${bot.name} sees no trunk after ${meals} meals`)
    await until(() => within(bot.stateOf(plus(pos, 1, 4, 0), mark), LEAVES) || within(bot.stateOf(plus(pos, 1, 5, 0), mark), LEAVES), 2000, `${bot.name} sees no leaves`)
  }
  return `both see a birch after ${meals} meals`
}

async function tnt_explodes ({ a, b }) {
  const pos = plus(a.floor, 3, 0, 2)
  // Something to stand on, or it falls out of earshot.
  for (let x = -1; x <= 1; x++) for (let z = -1; z <= 1; z++) a.put(plus(pos, x, -1, z), ITEM.stone)
  a.put(plus(pos, 1, 0, 0), ITEM.dirt)
  a.put(pos, ITEM.tnt)
  const from = [a.mark(), b.mark()]
  a.hold(ITEM.flint_and_steel)
  a.use(pos, SOUTH)
  await until(() => came(a, ENTITY.tnt, from[0]).length === 1 && came(b, ENTITY.tnt, from[1]).length === 1, 3000, 'not both see lit TNT')
  const began = Date.now()
  await until(() => a.packets.slice(from[0]).some(p => p.name === 'explode') && b.packets.slice(from[1]).some(p => p.name === 'explode'), 6000, 'not both heard it explode')
  const took = Date.now() - began
  assert(took > 3000, `exploded after ${took} ms, not after 80 ticks`)
  await until(() => b.stateOf(plus(pos, 1, 0, 0), from[1]) === 0, 2000, 'the dirt beside it still stands')
  return `both saw it go after ${took} ms, and the block beside it with it`
}

async function item_dropped ({ a, b }) {
  // A floor, so that it lies.
  for (let x = -1; x <= 1; x++) for (let z = 0; z <= 2; z++) a.put(plus(a.floor, x, -1, z), ITEM.stone)
  a.look(0, 60)
  a.hold(ITEM.dirt, 3)
  await sleep(100)
  const from = b.mark()
  a.send('play', 'player_action', P.playerAction(4, a.floor, 0, 0))
  await until(() => came(b, ENTITY.item, from).length === 1, 3000, 'the other player does not see the item')
  const item = came(b, ENTITY.item, from)[0].decoded
  // Out of reach, or the thrower has it back after the two seconds nobody may take it.
  a.go({ x: a.floor.x + 0.5, y: a.floor.y, z: a.floor.z - 4.5 }, 1)
  await sleep(2500)
  const mark = [a.mark(), b.mark()]
  for (const [x, z] of [[0, 1], [0, 2], [-1, 1], [1, 1], [0, 0]]) {
    b.go({ x: a.floor.x + x + 0.5, y: a.floor.y, z: a.floor.z + z + 0.5 }, 1)
    await sleep(150)
  }
  for (const [bot, from] of [[a, mark[0]], [b, mark[1]]]) {
    await until(() => bot.packets.slice(from).some(p => p.name === 'take_item_entity' && new Reader(p.payload).varint() === item.entityId), 3000, `${bot.name} does not see it picked up`)
  }
  return 'thrown by one, picked up by the other'
}

// `off`: what a server without the feature would never say.
const scenarios = [
  { run: chest_shared, off: ['container_set_slot', 'container_set_content'] },
  { run: sign_edited, off: ['block_entity_data'] },
  { run: furnace_smelts, off: ['container_set_slot', 'container_set_content'] },
  { run: hopper_line, off: ['container_set_slot', 'container_set_content'] },
  { run: piston_door, off: ['block_event'] },
  { run: tree_grows, off: ['section_blocks_update'] },
  { run: tnt_explodes, off: ['explode'] },
  { run: item_dropped, off: ['take_item_entity'] }
]

async function play (sc, level, opts) {
  const make = side => {
    const bot = new Builder({ host: opts.host, port: opts.port, name: `${side}${crypto.randomBytes(5).toString('hex')}` })
    if (opts.off) {
      const hear = bot._onPacket.bind(bot)
      bot._onPacket = p => { if (bot.state === 'play' && sc.off.includes(P.packetName('play', 's2c', p.id))) return; hear(p) }
    }
    return bot
  }
  const a = make('A'), b = make('B'); let timer
  const began = Date.now()
  let there = false // both are in the world; what goes wrong before says nothing about the feature
  try {
    const late = new Promise((resolve, reject) => { timer = setTimeout(() => reject(new Error('took more than 45 s')), 45000) })
    const work = (async () => { await Promise.all([a.login(), b.login()]); const meet = { ...a.lastPosition }; await Promise.all([a.arrive(level, 0, meet), b.arrive(level, 2, meet)]); there = true; return sc.run({ a, b }) })()
    return { ok: true, there, say: await Promise.race([work, late]), ms: Date.now() - began }
  } catch (e) {
    return { ok: false, there, say: e.message + (a.disconnectReason || b.disconnectReason ? ` (kicked: ${JSON.stringify(a.disconnectReason || b.disconnectReason)})` : ''), ms: Date.now() - began }
  } finally { clearTimeout(timer); a.close(); b.close() }
}

const arg = (name, other) => { const i = process.argv.indexOf(name); return i < 0 ? other : process.argv[i + 1] }
const opts = { host: arg('--host', '127.0.0.1'), port: Number(arg('--port', 25565)), off: process.argv.includes('--off') }
const only = arg('--only', '').split(',').filter(Boolean)
const chosen = scenarios.filter(s => !only.length || only.includes(s.run.name))
if (!chosen.length || only.some(n => !scenarios.some(s => s.run.name === n))) { console.error(`scenarios: ${scenarios.map(s => s.run.name).join(', ')}`); process.exit(2) }
const results = await Promise.all(chosen.map(sc => play(sc, scenarios.indexOf(sc), opts)))
let bad = 0
results.forEach((r, i) => {
  const right = opts.off ? r.there && !r.ok : r.ok
  if (!right) bad++
  console.log(`${right ? 'PASS' : 'FAIL'} ${chosen[i].run.name}${opts.off ? ' without its feature' : ''} (${r.ms} ms): ${r.say}`)
})
process.exit(bad ? 1 : 0)
