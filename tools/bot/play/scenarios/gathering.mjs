// Wood, tools, stone, ore and the furnace.
import { assert, same, until, sleep, plus, text } from '../stage.mjs'
import { UP, EAST } from '../player.mjs'
import { isAir, blockName, stateOf } from '../ids.mjs'

/// How many server ticks a block lasts: the client says at once that it is done, and the server then waits until the
/// block has had its time (`ServerPlayerGameMode.tick` with `hasDelayedDestroy`).
/// Undefined when this program itself halted at either end: then nobody knows how long it was.
async function lasts (s, p, at, timeout) {
  await p.lookAt({ x: at.x + 0.5, y: at.y + 0.5, z: at.z + 0.5 })
  let clock = Date.now()
  const halts = [], watch = setInterval(() => { const now = Date.now(); if (now - clock > 60) halts.push(now); clock = now }, 10)
  try {
    // Asking the console would add the time its answer takes. Between two of the server's times the bot can only count
    // itself, so both ends are measured from a time that the server has just sent.
    await told(p)
    const began = p.gameTime, start = Date.now()
    p.startDig(at); await sleep(50); p.endDig(at)
    const sent = Date.now()
    await p.sees(at, 'air', timeout, `${p.stackOf('wooden_pickaxe') ? 'a tool' : 'a hand'} breaks the block`)
    const seen = Date.now()
    await told(p)
    const got = Math.round(p.gameTime - (Date.now() - seen) / 50 - began)
    await sleep(30)
    return halts.some(t => (t > start - 50 && t < sent + 50) || t > seen - 100) ? undefined : got
  } finally { clearInterval(watch) }
}

/// Waits for the server's next time: one comes every 20 ticks.
async function told (p) {
  const last = p.gameTime
  await until(() => p.gameTime !== last, 5000, () => `the server sends its time every second, but ${p.name} has none after ${last}`)
}

/// `ticks` is ceil(1 / progress), progress being speed / hardness / (30 with the right tool, else 100).
function took (what, got, ticks) { assert(got >= ticks - 3 && got <= ticks + 5, `${what} takes ${ticks} ticks in vanilla, here ${got}`) }

/// Picks up what lies around a place by walking over it.
export async function collect (p, name, from) {
  await until(() => p.lying(name, 4, from).length > 0, 3000, () => `no ${name} lies at ${text(from)}; there are ${p.near('item', 6, from).map(e => e.data[8]?.name).join(', ') || 'no items'}`)
  for (const e of p.lying(name, 4, from)) {
    // Things are taken from a block away: what lies in a hole under a trunk need not be reached.
    // It may still roll: the goal follows it.
    try { await until(() => { p.goal = { x: e.x, z: e.z }; return !p.entities.has(e.id) }, 4000, () => `${p.name} stands at ${p.at.x.toFixed(2)} ${p.at.y.toFixed(2)} ${p.at.z.toFixed(2)} and does not pick up ${name} at ${e.x.toFixed(2)} ${e.y.toFixed(2)} ${e.z.toFixed(2)}`) } finally { p.goal = null }
  }
}

async function tree (s) {
  const p = await s.join()
  const spot = await until(() => {
    // A trunk with open ground beside it.
    const { x: cx, y: cy, z: cz } = p.feet()
    for (let d = 0; d < 60; d++) for (let x = cx - d; x <= cx + d; x++) for (const z of Math.abs(x - cx) === d ? Array.from({ length: 2 * d + 1 }, (_, i) => cz - d + i) : [cz - d, cz + d]) {
      if (p.block({ x, y: cy, z }) === undefined) continue
      for (let y = cy - 12; y < cy + 20; y++) {
        const log = { x, y, z }
        if (!/^(oak|birch|spruce|jungle|acacia|cherry|dark_oak)_log$/.test(p.blockName(log)) || !/^(dirt|grass_block)$/.test(p.blockName(plus(log, 0, -1, 0)))) continue
        for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
          const at = plus(log, dx, 0, dz)
          if (isAir(p.block(at)) && isAir(p.block(plus(at, 0, 1, 0))) && /^(dirt|grass_block)$/.test(p.blockName(plus(at, 0, -1, 0)))) return { log, at }
        }
      }
    }
    return null
  }, 30000, 'no tree near the spawn of this world')
  await s.bring(p, spot.at)
  const kind = p.blockName(spot.log)
  // Hardness 2, by hand: 1 / 2 / 30 a tick, 60 ticks.
  await p.dig(spot.log, 60)
  await p.sees(spot.log, 'air', 3000, `${p.name} broke ${kind}`)
  // The one above too, or nobody can walk in where the first may lie.
  const above = plus(spot.log, 0, 1, 0)
  same('the block above the lowest log', p.blockName(above), kind)
  await p.dig(above, 60)
  await p.sees(above, 'air', 3000, `${p.name} broke the second ${kind}`)
  await until(() => p.count(kind) + p.lying(kind, 4, spot.log).reduce((n, e) => n + e.data[8].count, 0) === 2, 3000, () => `two logs give two ${kind}, here ${p.count(kind)} in the inventory and ${p.lying(kind, 4, spot.log).length} on the ground`)
  if (p.count(kind) < 2) await collect(p, kind, spot.log)
  await p.has(kind, 2)
  return `two ${kind} from a tree at ${text(spot.log)}`
}

async function crafting (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o)
  await s.give(p, 'oak_log', 3)
  // Planks in the player's own grid: 1 to 4 are its places, 0 the result.
  await p.put('oak_log', 1, 3)
  await p.inSlot(0, 'oak_planks', 4, 3000, 'one log gives four planks')
  await p.shift(0)
  await p.has('oak_planks', 12); await p.has('oak_log', 0)
  for (const slot of [1, 2, 3, 4]) await p.put('oak_planks', slot)
  await p.inSlot(0, 'crafting_table', 1, 3000, 'four planks give a table')
  await p.shift(0)
  await p.has('crafting_table', 1); await p.has('oak_planks', 8)
  await p.put('oak_planks', 1); await p.put('oak_planks', 3)
  await p.inSlot(0, 'stick', 4, 3000, 'two planks give four sticks')
  await p.shift(0)
  await p.has('stick', 4)
  await p.shut()
  const at = plus(o, 1, 0, 0)
  // It went into the first free place, which the hotbar has: /give and shift clicks fill from there or from its end.
  if (!p.cells.slice(0, 9).some(c => c?.name === 'crafting_table')) { await p.shift(p.slotOf(p.cells.findIndex(c => c?.name === 'crafting_table'))) }
  await p.place(plus(at, 0, -1, 0), UP, 'crafting_table')
  await p.has('crafting_table', 0)
  await p.open(at, 'crafting')
  for (const slot of [1, 2, 3]) await p.put('oak_planks', slot)
  for (const slot of [5, 8]) await p.put('stick', slot)
  await p.inSlot(0, 'wooden_pickaxe', 1, 3000, 'three planks over two sticks give a pickaxe')
  await p.shift(0)
  await p.has('wooden_pickaxe', 1); await p.has('oak_planks', 3); await p.has('stick', 2)
  for (const slot of [2, 5]) await p.put('oak_planks', slot)
  await p.put('stick', 8)
  await p.inSlot(0, 'wooden_sword', 1, 3000, 'two planks over a stick give a sword')
  // What lies in the grid comes back when the menu is closed.
  await p.shut()
  await p.has('oak_planks', 3, 3000, 'closing the table gives the planks back'); await p.has('stick', 2)
  await p.has('wooden_sword', 0)
  return 'planks, table, sticks and a pickaxe from three logs'
}

async function mines (s, rounds, after) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o)
  const at = plus(o, 2, 0, 0)
  const said = [], dug = {}
  const round = async (block, tool, ticks, gives) => {
    await s.set(at, block); await p.sees(at, block)
    if (tool) await p.hold(tool); else await p.empty()
    const had = gives ? p.count(gives) : 0
    const got = await lasts(s, p, at, ticks * 50 + 4000)
    if (tool) dug[tool] = (dug[tool] ?? 0) + 1
    if (got !== undefined) {
      took(`${block} with ${tool ?? 'an empty hand'}`, got, ticks)
      said.push(`${block} ${got}`)
    }
    const lies = () => p.near('item', 4, at).map(e => `${e.data[8]?.count} ${e.data[8]?.name}`).join(', ') || 'nothing'
    if (!gives) {
      const later = await s.server.tick() + 15
      while (await s.server.tick() < later) await sleep(50)
      assert(lies() === 'nothing', `${block} broken with ${tool ?? 'an empty hand'} gives nothing in vanilla, here ${lies()}`)
    } else {
      // It may be taken up at once: it hops up to a quarter of a block.
      await until(() => lies() === `1 ${gives}` || p.count(gives) === had + 1, 3000, () => `${block} with ${tool ?? 'an empty hand'} gives one ${gives}, here lies ${lies()}`)
      if (p.count(gives) === had) await collect(p, gives, at)
      await p.has(gives, had + 1)
      await p.walk(o.x + 0.5, o.z + 0.5)
    }
    return got !== undefined
  }
  for (const [block, tool, ticks, gives] of rounds) {
    if (tool && !p.count(tool)) await s.give(p, tool)
    let tries = 1
    while (!await round(block, tool, ticks, gives)) assert(++tries <= 4, `this program halted in each of 4 measurements of ${block}: the machine is too busy to say how long it lasts`)
    if (tries > 1) said.push(`(measured ${tries} times: this program halted)`)
  }
  await after?.(p, dug)
  return `ticks: ${said.join(', ')}`
}
const mining_by_hand = s => mines(s, [['dirt', null, 15, 'dirt'], /* 1 / 0.5 / 30 */ ['stone', null, 150, null] /* 1 / 1.5 / 100 */])
const mining = s => mines(s, [
  ['stone', 'wooden_pickaxe', 23, 'cobblestone'], // 2 / 1.5 / 30
  ['iron_ore', 'wooden_pickaxe', 150, null] // 2 / 3 / 100: wood is too soft
], (p, { wooden_pickaxe: n }) => until(() => p.stackOf('wooden_pickaxe')?.parts.damage === n, 3000, () => `${n} blocks wear the wooden pickaxe by ${n}, not ${p.stackOf('wooden_pickaxe')?.parts.damage}`))
const mining_ore = s => mines(s, [
  ['iron_ore', 'stone_pickaxe', 23, 'raw_iron'], // 4 / 3 / 30
  ['diamond_ore', 'stone_pickaxe', 75, null], // 4 / 3 / 100
  ['diamond_ore', 'iron_pickaxe', 15, 'diamond'] // 6 / 3 / 30
])

async function ore_experience (s) {
  const p = await s.join(), o = await s.floor(8, 8), at = plus(o, 2, 0, 0)
  await s.bring(p, o)
  await s.give(p, 'iron_pickaxe'); await p.hold('iron_pickaxe')
  await s.set(at, 'diamond_ore'); await p.sees(at, 'diamond_ore')
  await p.dig(at, 15); await p.sees(at, 'air')
  await s.sign('experience orbs', () => p.near('experience_orb', 6, at).length || p.xp?.total > 0, 2000, 'no orb came out of diamond ore')
  await p.walk(at.x + 0.5, at.z + 0.5)
  await until(() => p.xp?.total > 0, 4000, 'the orbs of diamond ore were not taken up')
  await sleep(1500)
  assert(p.xp.total >= 3 && p.xp.total <= 7, `diamond ore gives 3 to 7 experience, here ${p.xp.total}`)
  return `${p.xp.total} experience`
}

async function smelting (s) {
  const p = await s.join(), o = await s.floor(8, 8), at = plus(o, 2, 0, 0)
  await s.bring(p, o)
  await s.give(p, 'furnace'); await s.give(p, 'raw_iron', 2); await s.give(p, 'coal', 2)
  await p.place(plus(at, 0, -1, 0), UP, 'furnace')
  await p.open(at, 'furnace')
  await p.put('raw_iron', 0, 2)
  const began = await s.server.tick()
  await p.put('coal', 1, 2)
  await p.sees(at, x => blockName(x) === 'furnace' && x === lit(x), 3000, 'the furnace burns')
  await p.inSlot(1, 'coal', 1, 2000, 'one coal is burning')
  await until(() => p.window.data[1] === 1600, 2000, () => `coal burns 1600 ticks, here ${p.window.data[1]}`)
  same('the ticks one ingot takes', p.window.data[3], 200)
  await p.inSlot(2, 'iron_ingot', 1, 14000, 'the first ingot')
  const one = await s.server.tick() - began
  assert(one >= 198 && one <= 212, `an ingot takes 200 ticks, here ${one}`)
  await p.inSlot(2, 'iron_ingot', 2, 14000, 'the second ingot')
  const two = await s.server.tick() - began
  assert(two >= 398 && two <= 412, `two ingots take 400 ticks, here ${two}`)
  await p.shift(2)
  await p.has('iron_ingot', 2)
  // 0.7 for each: 1.4, so one point and a chance of 0.4 for another.
  await s.sign('experience from the furnace', () => p.xp?.total > 0 || p.near('experience_orb', 6).length, 2500, 'the ingots were taken out, and no experience came')
  await until(() => p.xp?.total > 0, 4000, 'the orbs do not reach the player')
  await sleep(1000)
  assert(p.xp.total === 1 || p.xp.total === 2, `two ingots give 1 or 2 experience, here ${p.xp.total}`)
  return `ingots after ${one} and ${two} ticks, ${p.xp.total} experience`
}
const lit = state => stateOf('furnace', { ...propsLit(state) })
import { propsOf } from '../ids.mjs'
const propsLit = state => ({ ...propsOf(state), lit: 'true' })

export default [
  { name: 'tree', about: 'punch a tree of a real world and pick up the log', run: tree, props: { 'level-type': 'minecraft\\:normal' }, limit: 90, off: ['add_entity'] },
  { name: 'crafting', about: 'planks, a table and tools through the real menus', run: crafting, off: ['container_set_slot', 'container_set_content', 'set_player_inventory'] },
  { name: 'mining_by_hand', about: 'how long dirt and stone last without a tool', run: mining_by_hand, off: ['block_update', 'section_blocks_update'] },
  { name: 'mining', about: 'how long stone lasts with a wooden pickaxe, what it gives, and how that wears', run: mining, off: ['block_update', 'section_blocks_update'] },
  { name: 'mining_ore', about: 'iron and diamond ore with the right tool and a wrong one', run: mining_ore, off: ['block_update', 'section_blocks_update'] },
  { name: 'ore_experience', about: 'experience out of diamond ore', run: ore_experience, off: ['set_experience', 'add_entity'] },
  { name: 'smelting', about: 'two ingots in a furnace, and their experience', run: smelting, limit: 90, off: ['container_set_slot', 'container_set_content'] }
]
