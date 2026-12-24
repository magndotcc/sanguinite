// Four who live together for an hour of the game. Everything they own is counted again and again: nothing may be lost or doubled.
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { stateOf } from '../ids.mjs'
import { readSnbt } from '../snbt.mjs'

const NORTH = 2, HOUR = 72000, ROUNDS = 3
const NAMES = ['Anna', 'Bert', 'Cleo', 'Dora']
const PACKED = { iron_block: 'iron_ingot', coal_block: 'coal', diamond_block: 'diamond' }
const THINGS = {
  Anna: [['iron_ingot', 64], ['iron_ingot', 41], ['diamond', 23], ['stick', 64], ['iron_boots', 1]],
  Bert: [['coal', 64], ['coal', 33], ['iron_ingot', 27], ['diamond_sword[enchantments={sharpness:5}]', 1], ['ender_pearl', 16]],
  Cleo: [['diamond', 45], ['iron_block', 12], ['egg', 16], ['golden_helmet', 1], ['stick', 7]],
  Dora: [['coal_block', 9], ['iron_ingot', 18], ['saddle', 1], ['shulker_box[container=[{slot:0,item:{id:"emerald",count:17}},{slot:5,item:{id:"diamond",count:3}}]]', 1]]
}

/// Adds what is in an answer of the console: whatever has a name and a count is a stack, also one within another.
/// Within a box a count of one is left out (`ItemStackTemplate.MAP_CODEC`).
function tally (v, sum, inBox = false) {
  if (Array.isArray(v)) { for (const e of v) tally(e, sum); return sum }
  if (typeof v !== 'object' || v === null) return sum
  if (typeof v.id === 'string' && (inBox || typeof v.count === 'number')) add(sum, v.id.replace('minecraft:', ''), v.count ?? 1)
  for (const [key, e] of Object.entries(v)) tally(e, sum, key === 'item')
  return sum
}
const add = (sum, name, n) => { const one = PACKED[name] ?? name; sum[one] = (sum[one] ?? 0) + n * (PACKED[name] ? 9 : 1) }
const sorted = sum => Object.keys(sum).sort().map(k => `${sum[k]} ${k}`).join(', ')

async function household (s) {
  const o = await s.floor(8, 8, { wide: 10 })
  for (const rule of ['spawn_wandering_traders false', 'spawn_phantoms false', 'spawn_patrols false', 'mob_griefing false', 'natural_health_regeneration true']) await s.must(`gamerule ${rule}`)
  const boxes = { chest_a: plus(o, -3, 0, -3), chest_b: plus(o, -3, 0, 0), chest_c: plus(o, -3, 0, 3), barrel: plus(o, 3, 0, 0), below: plus(o, 2, -1, 0) }
  const table = plus(o, 3, 0, 3), wall = plus(o, 0, 1, 4), spot = plus(o, 0, 0, -3), stand = plus(o, 3, 0, -3)
  for (const k of ['chest_a', 'chest_b', 'chest_c', 'below']) await s.set(boxes[k], 'chest')
  await s.set(boxes.barrel, 'barrel[facing=up]'); await s.set(table, 'crafting_table'); await s.set(wall, 'stone'); await s.set(plus(wall, 1, 0, 0), 'stone')
  // What is put in the barrel runs into the chest under the floor while others reach in.
  await s.set(plus(boxes.barrel, 0, -1, 0), 'hopper[facing=west]')
  // Four hoppers in a ring: their things never rest.
  const ring = [[-6, 6, 'east'], [-5, 6, 'north'], [-5, 5, 'west'], [-6, 5, 'south']].map(([x, z, to]) => [plus(o, x, 0, z), to])
  for (const [i, [at, to]] of ring.entries()) await s.set(at, `hopper[facing=${to}]${i % 2 ? '' : '{Items:[{Slot:0b,id:"minecraft:gold_nugget",count:7},{Slot:3b,id:"minecraft:clock",count:1}]}'}`)
  // Rails around it all, over the borders of chunks at 0 and 16, and a cart with a chest on them.
  for (let k = -7; k <= 7; k++) for (const [x, z, way] of [[k, -8, 'east_west'], [k, 8, 'east_west'], [-8, k, 'north_south'], [8, k, 'north_south']]) {
    const fast = k % 3 === 0
    if (fast) await s.set(plus(o, x, -1, z), 'redstone_block')
    await s.set(plus(o, x, 0, z), fast ? `powered_rail[shape=${way},powered=true]` : `rail[shape=${way}]`)
  }
  for (const [x, z, way] of [[-8, -8, 'south_east'], [8, -8, 'south_west'], [-8, 8, 'north_east'], [8, 8, 'north_west']]) await s.set(plus(o, x, 0, z), `rail[shape=${way}]`)
  await s.must(`summon chest_minecart ${o.x + 0.5} ${o.y} ${o.z - 7.5} {Motion:[0.4d,0d,0d],Items:[{Slot:2b,id:"minecraft:apple",count:11},{Slot:20b,id:"minecraft:music_disc_cat",count:1}]}`)
  await s.must(`summon armor_stand ${stand.x + 0.5} ${stand.y} ${stand.z + 0.5}`)
  await s.must(`spawnpoint @a ${o.x} ${o.y} ${o.z}`).catch(() => {})

  let all = []
  const come = async () => { all = []; for (const name of NAMES) all.push(await s.join(name)) }
  await come()
  for (const [i, p] of all.entries()) await s.bring(p, plus(o, i % 2 ? 1 : -1, 0, i < 2 ? -1 : 1))
  await all[0].sees(plus(o, 8, 0, 8), stateOf('rail', { shape: 'north_west' }), 3000, 'the rails do not close')
  const want = { gold_nugget: 14, clock: 2, apple: 11, music_disc_cat: 1, emerald: 17, diamond: 3, item_frame: 2 }
  for (const p of all) for (const [name, n] of THINGS[p.name]) { await s.give(p, name, n); add(want, name.replace(/\[.*/, ''), n) }
  await s.give(all[0], 'item_frame', 2); await all[0].hold('item_frame')
  for (const dx of [0, 1]) { await all[0].use(plus(wall, dx, 0, 0), NORTH); await sleep(200) }
  await until(() => all[0].near('item_frame', 8).length === 2, 3000, 'setting up: no frames')

  // ---- counting: by what the server says it has, and each one's own things also by what they were told

  const at = p => `${p.x} ${p.y} ${p.z}`
  const said = async command => (await s.server.run(command)).text.split('\n').map(l => /(entity|block) data: (?=\{)/.exec(l)).filter(Boolean).map(m => readSnbt(m.input, m.index + m[0].length))
  const own = p => { const sum = {}; const put = c => { if (!c) return; add(sum, c.name, c.count); for (const e of c.parts.container ?? []) put(e) }; p.cells.forEach(put); return sorted(sum) }
  const entities = async type => Number(/count: (\d+)/i.exec((await s.server.run(`execute if entity @e[type=${type}]`)).text)?.[1] ?? 0)
  const count = async when => {
    // Nothing moves while it is counted.
    await s.must('tick freeze'); await sleep(300)
    const sum = {}
    for (const b of [...Object.values(boxes), ...ring.map(r => r[0]), plus(boxes.barrel, 0, -1, 0)]) { const [v] = await said(`data get block ${at(b)}`); assert(v, `${when}: no data of the block at ${at(b)}`); tally(v, sum) }
    if (all[0].blockName(spot) === 'shulker_box') { tally(await said(`data get block ${at(spot)}`), sum); add(sum, 'shulker_box', 1) }
    tally(await said('execute as @e[type=!player] run data get entity @s'), sum)
    for (const p of all) {
      const [v] = await said(`data get entity ${p.name}`); delete v.SelectedItem // it stands among the others too
      const its = sorted(tally(v, {})); tally(v, sum)
      await until(() => own(p) === its, 3000, () => `${when}: ${p.name} was told of ${own(p)}, and has ${its}`)
    }
    for (const type of ['chest_minecart', 'armor_stand']) same(`${when}: ${type}`, await entities(type), 1)
    // Two who hit a frame at once take it off the wall.
    add(sum, 'item_frame', await entities('item_frame'))
    const got = sorted(sum)
    if (got !== sorted(want)) {
      const off = [...new Set([...Object.keys(want), ...Object.keys(sum)])].filter(k => want[k] !== sum[k]).map(k => `${sum[k] ?? 0} ${k} instead of ${want[k] ?? 0}`)
      throw new Error(`${when}: ${off.join(', ')}. Done: ${JSON.stringify(done)}; last: ${steps.slice(-14).join(' | ')}; the first hopper: ${(await s.server.run(`data get block ${at(ring[0][0])}`)).text}`)
    }
    await s.must('tick unfreeze'); counts++
  }

  // ---- what they do

  const done = {}, steps = []; let counts = 0, seed = 5
  const any = n => { seed = (Math.imul(seed, 1103515245) + 12345) >>> 0; return (seed >>> 8) % n }
  const full = p => p.cells.map((c, i) => c && i < 36 ? i : -1).filter(i => i >= 0)
  const near = async (p, b) => { if (Math.hypot(b.x + 0.5 - p.at.x, b.z + 0.5 - p.at.z) > 2.9) await p.walk(o.x + 0.5 + Math.sign(b.x - o.x) * 1.1, o.z + 0.5 + Math.sign(b.z - o.z) * 1.1, { within: 0.4, timeout: 4000 }) }
  const inside = p => p.window?.filled && p.window.size !== null
  const box = async p => { const k = Object.keys(boxes)[any(5)]; await near(p, boxes[k]); await p.open(boxes[k], 'generic_9x3'); return k }
  const jobs = {
    async store (p) { await box(p); for (let n = 2 + any(3); n > 0 && inside(p); n--) { const mine = full(p); if (mine.length > 2) await p.shift(p.slotOf(mine[any(mine.length)])) } await p.shut() },
    async fetch (p) { await box(p); for (let n = 2 + any(3); n > 0 && inside(p); n--) { const k = Array.from({ length: 27 }, (_, i) => i).filter(i => p.slot(i)); if (k.length) await p.shift(k[any(k.length)]) } await p.shut() },
    async pack (p) {
      const [block, one] = Object.entries(PACKED)[any(3)]
      await near(p, table); await p.open(table, 'crafting')
      if (p.cells.some((c, i) => i < 36 && c?.name === one && c.count >= 9)) { for (let k = 1; k <= 9; k++) if (inside(p) && p.cells.some((c, i) => i < 36 && c?.name === one)) await p.put(one, k) } else if (p.cells.some((c, i) => i < 36 && c?.name === block)) await p.put(block, 5)
      // Some ingots make other things too, such as a pressure plate of two: those can't be turned back.
      if ([block, one].includes(p.slot(0)?.name)) { await p.shift(0); done.crafted = (done.crafted ?? 0) + 1 }
      await p.shut()
    }
  }
  const loud = {
    /// Any click there is, in a box that somebody else may have open too.
    async fumble (p) {
      await box(p)
      for (let n = 7; n > 0 && inside(p); n--) {
        const slot = any(63), [button, input] = [[0, 0], [1, 0], [0, 0], [1, 0], [any(9), 2], [40, 2], [0, 6], [0, 4], [1, 4], [0, 1]][any(10)]
        await p.click(slot, button, input)
      }
      await p.shut()
    },
    async throw (p) { const mine = full(p).filter(i => i < 9); if (!mine.length) return; p.select(mine[any(mine.length)]); const to = all[any(4)]; if (to !== p) await p.lookAt({ x: to.at.x, y: to.at.y + 1, z: to.at.z }); p.drop(any(2) === 1); await sleep(300) },
    async frame (p) { const f = p.near('item_frame', 9)[any(2)]; if (!f) return; await near(p, wall); const its = Object.values(f.data).some(v => v?.name); if (its) p.hit(f); else { const mine = full(p).filter(i => i < 9); if (mine.length) { p.select(mine[any(mine.length)]); await sleep(60); p.interact(f) } } await sleep(200) },
    async dress (p) { const f = p.near('armor_stand', 9)[0]; if (!f) return; await near(p, stand); const it = ['iron_boots', 'golden_helmet'].find(n => p.cells.slice(0, 9).some(c => c?.name === n)); if (it) await p.hold(it); else await p.empty().catch(() => {}); p.interact(f); await sleep(200) },
    async carry (p) {
      if (p.blockName(spot) === 'shulker_box') { await near(p, spot); if (any(3)) await p.dig(spot, 62); else { await p.open(spot, 'shulker_box'); await p.click(any(63), 0, 1); await p.shut() } } else if (p.cells.slice(0, 9).some(c => c?.name === 'shulker_box') && p.blockName(spot) === 'air') { await near(p, spot); await p.hold('shulker_box'); await p.use(plus(spot, 0, -1, 0), UP); await sleep(200) }
    }
  }
  const troubles = {}
  const work = async (what, seconds) => {
    const end = Date.now() + seconds * 1000, list = Object.entries(what)
    await Promise.all(all.map(async p => {
      while (Date.now() < end) {
        const [name, job] = list[any(list.length)]
        try { await job(p); done[name] = (done[name] ?? 0) + 1; steps.push(`${p.name} ${name}`) } catch (e) {
          // Another may have been quicker. Whether anything was lost is counted later; what never works is seen at the end.
          if (p.closed || p.disconnectReason || s.server.ended) throw e
          troubles[`${name}: ${e.message.replace(/-?\d+(\.\d+)?/g, 'N').slice(0, 90)}`] = (troubles[`${name}: ${e.message.replace(/-?\d+(\.\d+)?/g, 'N').slice(0, 90)}`] ?? 0) + 1
          if (p.window) await p.shut()
        }
        p.packets.length = 0
      }
      if (p.window) await p.shut()
    }))
  }
  const die = async p => {
    await s.must(`kill ${p.name}`); await until(() => p.dead, 3000, `${p.name} does not die`); await p.respawn(); await until(() => !p.dead && p.health?.health > 0, 5000, 'dead for good')
    await s.bring(p, o); done.died = (done.died ?? 0) + 1
  }
  /// Whoever is nearest and has room takes up what lies there: in five minutes it would be gone.
  const tidy = async () => {
    const lying = () => all[0].near('item', 40)
    await until(async () => {
      if (!lying().length) return !(await entities('item'))
      await Promise.all(all.map(async (p, i) => {
        if (full(p).length > 34) { await jobs.store(p).catch(() => p.shut()); return }
        const e = lying()[i % Math.max(1, lying().length)]
        if (e) await p.walk(e.x, e.z, { within: 0.02, timeout: 2500 }).catch(() => s.server.run(`tp ${p.name} ${e.x.toFixed(2)} ${o.y} ${e.z.toFixed(2)}`))
      }))
      return false
    }, 40000, () => `these are never taken up: ${lying().map(e => `${e.data[8]?.count} ${e.data[8]?.name} at ${e.x.toFixed(1)} ${e.y.toFixed(1)} ${e.z.toFixed(1)}`).join(', ')}`)
    for (const p of all) await s.bring(p, plus(o, NAMES.indexOf(p.name) % 2 ? 1 : -1, 0, NAMES.indexOf(p.name) < 2 ? -1 : 1))
  }
  const again = async when => {
    // Two leave with an open box and something on the cursor.
    for (const p of all.slice(0, 2)) { await near(p, boxes.chest_b); await p.open(boxes.chest_b, 'generic_9x3'); const mine = full(p); if (mine.length) await p.click(p.slotOf(mine[0])); }
    for (const p of all) p.close()
    await sleep(400)
    const how = await s.server.stop(), log = s.server.log; same(`the exit code of ${when}`, how.code, 0)
    await s.server.start({}, { keep: true }); await come()
    await until(() => all.every(p => p.near('chest_minecart', 40).length === 1), 5000, `${when}: the cart does not come`)
    await sleep(500)
    const twice = `${log}\n${s.server.log}`.split('\n').filter(l => /already exists/.test(l))
    assert(!twice.length, `${when}: ${twice[0]}`)
  }

  const began = await s.server.tick(), quick = []
  await count('at the start')
  for (let round = 1; round <= ROUNDS; round++) {
    await work({ ...jobs, ...loud }, 13)
    await die(all[round % 4])
    await count(`after the work of round ${round}`)
    if (round < ROUNDS) { await again(`restart ${round}`); await count(`after restart ${round}`) }
    await tidy(); await count(`before the long time of round ${round}`)
    // A third of the hour as fast as it goes, while they go on with what throws nothing about.
    const from = await s.server.tick(), clock = Date.now(), ends = began + HOUR / ROUNDS * round
    await s.must(`tick sprint ${ends - from}`)
    await until(async () => { await work(jobs, 1.5); return await s.server.tick() >= ends }, 60000, 'the long time does not end')
    quick.push(Math.round((ends - from) / (Date.now() - clock) * 1000))
    await tidy(); await count(`after the long time of round ${round}`)
  }
  const hour = await s.server.tick() - began
  assert(hour >= HOUR, `only ${hour} ticks`)
  for (const what of [...Object.keys(jobs), ...Object.keys(loud), 'crafted', 'died']) assert(done[what] >= 2, `they never got to ${what}: ${JSON.stringify(done)}; ${JSON.stringify(troubles)}`)
  return `${hour} ticks, ${ROUNDS - 1} restarts, counted ${counts} times: ${sorted(want)}. ${JSON.stringify(done)}; ${quick.join(', ')} ticks a second; troubles ${JSON.stringify(troubles)}`
}

export default [
  { name: 'household', about: 'four in one house for an hour of the game, with two restarts: everything they own is counted, and nothing is lost or double', run: household, limit: 280, off: ['container_set_slot', 'set_player_inventory'] }
]
