// Ten minutes in a real world. Only `--only long_stay` or `--long` plays this.
import fs from 'fs'
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { blockName, propsOf } from '../ids.mjs'

const megabytes = s => Number(/VmRSS:\s+(\d+)/.exec(fs.readFileSync(`/proc/${s.server.proc.pid}/status`, 'utf8'))[1]) / 1024
const MINUTES = 10
// Half a minute each: what the sky does, and the time of day it starts with.
// At dusk the caves are emptied: they hold as many monsters as there may be, and none would come above.
const MONSTERS = ['zombie', 'skeleton', 'creeper', 'spider', 'enderman', 'witch', 'zombie_villager', 'slime', 'drowned']
const PLAN = { 0: ['weather clear', 'time set 6000'], 3: ['weather rain'], 6: ['weather thunder', 'time set 12500', ...MONSTERS.map(t => `kill @e[type=${t}]`)], 10: ['weather clear'], 14: ['time set 22800'] }
const NIGHT = [7, 13] // the half minutes that are dark throughout
const BURNING = ['zombie', 'skeleton', 'zombie_villager']

async function long_stay (s) {
  const p = await s.join('Settler'), q = await s.join('Wanderer')
  for (const w of [p, q]) await s.must(`gamemode ${w === p ? 'creative' : 'spectator'} ${w.name}`)
  for (const rule of ['spawn_mobs true', 'advance_time true', 'random_tick_speed 3']) await s.must(`gamerule ${rule}`)
  const home = { ...q.at }
  const count = async (what = '') => Number(/count: (\d+)/i.exec((await s.server.run(`execute if entity @e[type=!player${what}]`)).text)?.[1] ?? 0)
  // Caves have undead at any hour. Only those under the open sky come with the night and burn in the morning.
  const open = async () => {
    let n = 0
    // One line for each that stands so.
    for (const t of BURNING) n += ((await s.must(`execute as @e[type=${t}] at @s if predicate {type:"minecraft:location_check",predicate:{can_see_sky:true}}`)).match(/Test passed/g) ?? []).length
    return n
  }
  const began = Date.now(), first = await s.server.tick(), rows = []
  for (let n = 0; n < MINUTES * 2; n++) {
    for (const c of PLAN[n] ?? []) if (c.startsWith('kill')) await s.server.run(c); else await s.must(c)
    // The wanderer goes to five places and home in between, and to the same five again: only the first five minutes bring new chunks.
    const far = n % 2 ? 0 : 160 + n % 10 * 32
    await s.must(`tp ${q.name} ${home.x + far} ${home.y + 40} ${home.z - far}`)
    p.look(n * 47 % 360, 0)
    await sleep(Math.max(0, began + (n + 1) * 30000 - Date.now()))
    for (const w of [p, q]) assert(!w.closed && !w.disconnectReason, `${w.name} was thrown out after ${(n + 1) / 2} minutes: ${JSON.stringify(w.disconnectReason)}`)
    rows.push({ n, all: await count(), open: await open(), seen: [...p.entities.values()].filter(e => e.type !== 'player').length, items: await count(',type=item'), rss: megabytes(s), ticks: await s.server.tick() - first, at: Date.now() - began })
    p.packets.length = 0; q.packets.length = 0 // ten minutes of them are more than the bot can keep
    if (s.opts.tapes) for (const w of [p, q]) if (w.tape.length > 60000) w.tape.length = 60000
  }
  const table = rows.map(r => `${(r.n + 1) / 2} min: ${r.all} entities, ${r.open} undead under the sky, ${r.seen} mobs in sight, ${r.items} items, ${r.rss.toFixed(0)} MB`).join('; ')
  const last = rows.at(-1), rate = last.ticks / (last.at / 50)
  assert(rate > 0.95 && rate < 1.02, `${last.ticks} ticks in ${(last.at / 1000).toFixed(0)} s, that is ${(rate * 20).toFixed(1)} a second. ${table}`)
  const most = (from, to, key) => Math.max(...rows.filter(r => r.n >= from && r.n <= to).map(r => r[key]))
  assert(most(0, 99, 'seen') > 0, `nobody ever saw a mob. ${table}`)
  const noon = most(0, 5, 'open'), night = most(...NIGHT, 'open')
  assert(night >= 3 && night > noon, `a night with a storm brings undead: ${night}, at noon there were ${noon}. ${table}`)
  // 70 monsters, 10 animals, 15 bats, 5 and 5 in the water, 20 fish for a full set of chunks, and what a group may go over.
  assert(most(0, 99, 'all') - rows[0].all < 140, `more than mobs may come. ${table}`)
  assert(last.open <= night / 2, `the sun burns no undead: ${last.open} of ${night} are left. ${table}`)
  // The second five minutes go where the first five went.
  const early = most(5, 9, 'rss'), late = most(15, 19, 'rss')
  assert(late < early * 1.1 + 8, `memory grows from ${early.toFixed(0)} to ${late.toFixed(0)} MB. ${table}`)
  return `${(rate * 20).toFixed(1)} ticks a second. ${table}`
}

const HOSTILE = [...MONSTERS, 'husk', 'phantom']
const things = p => p.cells.map((c, i) => c && `${i}: ${c.count} ${c.name}${JSON.stringify(c.parts)}`).filter(Boolean).join(', ')

/// Lives on a platform of its own for some rounds and works there. After each round the server is stopped and started,
/// and everything has to be as it was: what the bot has, its chest and furnace, its fields, its cow.
async function survive (s, rounds, seconds) {
  for (const rule of ['advance_time true', 'random_tick_speed 40', 'mob_griefing false', 'keep_inventory true']) await s.must(`gamerule ${rule}`)
  let p = await s.join('Robinson')
  const o = await s.floor(8, 8, { y: 140, wide: 7 })
  await s.untilRuns(`fill ${o.x - 7} ${o.y - 2} ${o.z - 7} ${o.x + 7} ${o.y - 2} ${o.z + 7} stone`)
  const chest = plus(o, 4, 0, 1), furnace = plus(o, 4, 0, -1), table = plus(o, 4, 0, 3), bed = plus(o, -4, 0, 0)
  const ores = [-3, -2, -1, 0, 1, 2, 3].map(x => plus(o, x, 0, -4)), soil = [-3, -2, -1, 0, 1, 2, 3].map(x => plus(o, x, -1, 4))
  await s.set(chest, 'chest'); await s.set(furnace, 'furnace'); await s.set(table, 'crafting_table')
  await s.set(bed, 'red_bed[facing=west,part=foot]'); await s.set(plus(bed, -1, 0, 0), 'red_bed[facing=west,part=head]')
  await s.untilRuns(`fill ${o.x - 3} ${o.y - 1} ${o.z + 5} ${o.x + 3} ${o.y - 1} ${o.z + 5} water`)
  for (const at of soil) await s.set(at, 'farmland[moisture=7]')
  await s.bring(p, o)
  for (const [name, n] of [['diamond_pickaxe', 1], ['diamond_sword', 1], ['wheat_seeds', 14], ['bread', 3], ['coal', 4]]) await s.give(p, name, n)
  const cow = await s.summon(p, 'cow', plus(o, -4, 0, -2), '{NoAI:1b,CustomName:"Berta"}')
  const done = { mined: 0, smelted: 0, harvested: 0, baked: 0, eaten: 0, slept: 0, struck: 0, died: 0 }, log = []

  const alive = async () => {
    if (!p.dead) return
    done.died++
    await p.respawn(); await until(() => !p.dead && p.health?.health > 0, 5000, 'dead for good')
    await s.bring(p, o)
  }
  const go = async (x, z, within = 0.35) => { await alive(); await p.walk(x, z, { within, timeout: 8000 }).catch(async () => { await alive(); await s.bring(p, o) }) }
  const collect = async (name) => { for (const e of p.lying(name, 9)) if (p.entities.has(e.id) && Math.abs(e.y - o.y) < 1) await go(e.x, e.z) }
  const cellOf = name => p.cells.findIndex((c, i) => i < 36 && c?.name === name)
  const move = async name => { for (let k = 0; k < 9 && cellOf(name) >= 0; k++) await p.shift(p.slotOf(cellOf(name))) }
  /// Something for the hand, from wherever it is: by the number keys in the own inventory.
  const take = async name => {
    const c = cellOf(name)
    if (c < 0) return false
    if (c >= 9) await p.click(c, 0, 2)
    await p.hold(name).catch(() => {}); return p.cells[p.held]?.name === name
  }

  const defend = async () => {
    for (let k = 0; k < 14; k++) {
      await alive()
      const foe = HOSTILE.flatMap(t => p.near(t, 3.4))[0]
      if (!foe) return
      if (!await take('diamond_sword')) return
      await p.lookAt({ x: foe.x, y: foe.y + 0.8, z: foe.z }); await sleep(550)
      if (p.entities.has(foe.id)) { p.hit(foe); done.struck++ }
    }
  }
  const mine = async () => {
    for (const [i, at] of ores.entries()) if (blockName(p.block(at)) === 'air') await s.set(at, ['stone', 'iron_ore', 'coal_ore'][i % 3])
    for (const at of ores) {
      await go(at.x + 0.5, at.z + 2.5); await defend()
      const kind = p.blockName(at)
      if (kind === 'air' || !await take('diamond_pickaxe')) continue
      await p.dig(at, kind === 'stone' ? 8 : 14)
      await p.sees(at, 'air', 2500, `${kind} does not break under a diamond pickaxe`); done.mined++
    }
    for (const name of ['cobblestone', 'raw_iron', 'coal']) await collect(name)
  }
  const smelt = async () => {
    await go(furnace.x - 1.5, furnace.z + 0.5); await alive()
    await p.open(furnace, 'furnace')
    if (p.slot(2)) { const n = p.slot(2).count; await p.shift(2); done.smelted += n }
    await move('raw_iron')
    if (!p.slot(1) || p.slot(1).count < 3) await move('coal')
    await p.shut()
  }
  const farm = async () => {
    for (const at of soil) {
      const crop = plus(at, 0, 1, 0), state = p.block(crop)
      await go(crop.x + 0.5, crop.z - 1.2)
      if (blockName(state) === 'wheat' && Number(propsOf(state).age) === 7) { await p.empty().catch(() => p.hold('diamond_sword')); await p.dig(crop, 0); await p.sees(crop, 'air', 2500, 'ripe wheat does not break'); done.harvested++; await sleep(200) }
      if (blockName(p.block(at)) !== 'farmland') await s.set(at, 'farmland[moisture=7]') // trampled
      if (blockName(p.block(crop)) === 'air' && await take('wheat_seeds')) { await p.use(at, UP); await sleep(100) }
    }
    await collect('wheat'); await collect('wheat_seeds')
  }
  const bake = async () => {
    if (p.count('wheat') < 3) return
    await go(table.x - 1.5, table.z + 0.5)
    await p.open(table, 'crafting')
    const had = p.count('bread'), n = Math.min(4, Math.floor(p.count('wheat') / 3))
    if (p.cells.some((c, i) => i < 36 && c?.name === 'wheat' && c.count >= 3)) {
      for (let k = 0; k < n && p.cells.some((c, i) => i < 36 && c?.name === 'wheat' && c.count >= 3); k++) {
        for (const slot of [4, 5, 6]) await p.put('wheat', slot)
        await p.inSlot(0, 'bread', 1, 3000, 'three wheat give a bread'); await p.shift(0)
        await p.has('bread', had + k + 1); done.baked++
      }
    }
    await p.shut()
  }
  const eat = async () => {
    if (p.health.food > 14 || !p.count('bread') || !await take('bread')) return
    const had = p.count('bread')
    await p.useItem(); await until(() => p.count('bread') < had || p.dead, 4000, 'hungry with bread in the hand, and it is not eaten'); done.eaten++
  }
  const store = async () => {
    await go(chest.x - 1.5, chest.z + 0.5)
    await p.open(chest, 'generic_9x3')
    for (const name of ['cobblestone', 'iron_ingot']) await move(name)
    await p.shut()
  }
  const sleepNow = async () => {
    await go(bed.x + 1.6, bed.z + 0.5); await defend(); await alive()
    const from = p.texts.length; await p.use(bed, UP)
    if (await until(() => p.self?.data[6] === 2, 1500, '').catch(() => false)) {
      await until(() => p.self.data[6] !== 2 || p.dead, 15000, 'alone in the world, and the night does not pass'); done.slept++
    } else assert(p.heard('block.minecraft.bed', from) || p.heard('sleep.', from), `a click on a bed at night does nothing; last heard: ${p.lastText()}`)
  }
  const inside = async (at, type, n) => { await p.open(at, type); const all = Array.from({ length: n }, (_, k) => p.slot(k) && `${k}: ${p.slot(k).count} ${p.slot(k).name}`).filter(Boolean).join(', '); await p.shut(); return all }
  const names = () => { const all = []; for (let x = -7; x <= 7; x++) for (let z = -7; z <= 7; z++) for (let y = -1; y <= 1; y++) all.push(p.blockName(plus(o, x, y, z))); return all.join(' ') }
  const iron = all => all.split(', ').filter(Boolean).filter(x => /iron/.test(x)).reduce((n, x) => n + Number(/: (\d+)/.exec(x)[1]), 0)

  for (let round = 1; round <= rounds; round++) {
    await s.must('time set 11500'); await s.must('gamerule spawn_mobs true')
    const end = Date.now() + seconds * 1000
    let slept = round % 2 === 0
    // Work alone makes nobody hungry in five minutes, and the caves below keep the monsters to themselves.
    await s.must(`effect give ${p.name} hunger 8 60`)
    await s.must(`summon zombie ${o.x + 0.5} ${o.y} ${o.z + 0.5} {IsBaby:0b}`)
    // A slow machine or a death may take the time for a second visit to the furnace, which is when the iron counts.
    while (Date.now() < end || (round === rounds && !done.smelted && Date.now() < end + seconds * 2000)) {
      for (const job of [mine, eat, smelt, farm, bake, store]) { await defend(); await job(); if (Date.now() > end && (round < rounds || done.smelted)) break }
      // Every other night it sleeps, the others it fights through.
      if (!slept && await s.server.run('time query time').then(t => Number(/(\d+)/.exec(t.text)?.[1]) % 24000 > 12600)) { slept = true; await sleepNow() }
      p.packets.length = 0
      if (s.opts.tapes && p.tape.length > 60000) p.tape.length = 60000
    }
    // Quiet, so that nothing changes while nobody looks.
    await s.must('gamerule spawn_mobs false'); for (const t of HOSTILE) await s.server.run(`kill @e[type=${t}]`)
    await alive(); await s.must('gamerule random_tick_speed 0'); await s.must('gamerule natural_health_regeneration false')
    await go(o.x + 2.5, o.z + 0.5); await p.settle(); await sleep(1500)
    const rss = megabytes(s), wrong = s.server.log.split(/started in|Done \(/).slice(1).join('').split('\n').filter(l => /ERROR|WARN|panic|trap/.test(l) && !/Can't keep up/.test(l))
    assert(!wrong.length, `the server complained in round ${round}: ${wrong.slice(0, 3).join(' | ')}`)
    const was = { chest: await inside(chest, 'generic_9x3', 27), has: things(p), xp: JSON.stringify([p.xp?.level ?? 0, p.xp?.total ?? 0]), health: p.health.health, food: p.health.food, blocks: names(), at: { ...p.at } }
    const melt = await inside(furnace, 'furnace', 3)
    await p.leave()
    const how = await s.server.stop(); same('the exit code of a stop', how.code, 0)
    await s.server.start({}, { keep: true })
    p = await s.join('Robinson')
    await until(() => things(p) === was.has, 3000, () => `round ${round}: had ${was.has}; has ${things(p)}`)
    await until(() => p.health && JSON.stringify([p.xp?.level ?? 0, p.xp?.total ?? 0]) === was.xp, 3000, () => `round ${round}: experience was ${was.xp}, is ${JSON.stringify(p.xp)}`)
    same(`health after round ${round}`, p.health.health, was.health); same(`food after round ${round}`, p.health.food, was.food)
    assert(Math.hypot(p.at.x - was.at.x, p.at.y - was.at.y, p.at.z - was.at.z) < 0.01, `round ${round}: stood at ${JSON.stringify(was.at)}, stands at ${JSON.stringify(p.at)}`)
    await until(() => !names().includes('undefined'), 5000, 'the platform does not come')
    const now = names()
    assert(now === was.blocks, `round ${round}: blocks of the platform changed: ${was.blocks.split(' ').map((b, i) => b !== now.split(' ')[i] && `${b} to ${now.split(' ')[i]}`).filter(Boolean).slice(0, 4).join(', ')}`)
    same(`the chest after round ${round}`, await inside(chest, 'generic_9x3', 27), was.chest)
    same(`the iron in the furnace after round ${round}`, iron(await inside(furnace, 'furnace', 3)), iron(melt))
    const cows = p.near('cow', 30).filter(e => e.data[2] === 'Berta')
    same('cows called Berta', cows.length, 1); same('her uuid', cows[0].uuid, cow.uuid)
    await s.must('gamerule random_tick_speed 40'); await s.must('gamerule natural_health_regeneration true')
    log.push(rss)
  }
  assert(done.mined >= 7 * rounds, `only ${done.mined} blocks mined in ${rounds} rounds`)
  for (const what of ['smelted', 'eaten', 'struck']) assert(done[what] > 0, `nothing ${what}: ${JSON.stringify(done)}`)
  if (seconds >= 120) {
    for (const what of ['harvested', 'baked']) assert(done[what] > 0, `in ${rounds * seconds} s nothing ${what}: ${JSON.stringify(done)}`)
    assert(log.at(-1) < log[0] * 1.15 + 8, `memory at the end of the rounds: ${log.map(m => m.toFixed(0)).join(', ')} MB`)
  }
  return `${rounds} rounds: ${Object.entries(done).map(([k, n]) => `${n} ${k}`).join(', ')}; ${log.map(m => m.toFixed(0)).join(', ')} MB`
}

export default [
  { name: 'survive', about: 'live and work for two short rounds with a restart after each', run: s => survive(s, 2, 22), limit: 160, props: { 'level-type': 'minecraft\\:normal' }, off: ['container_set_content', 'container_set_slot'] },
  { name: 'long_survival', about: 'the same for 25 minutes: five rounds, five restarts', run: s => survive(s, 5, 300), long: true, limit: 1900, props: { 'level-type': 'minecraft\\:normal' }, off: ['container_set_content', 'container_set_slot'] },
  { name: 'long_stay', about: 'ten minutes with day, storm, night and morning: mobs, memory and the clock', run: long_stay, long: true, limit: 60 * MINUTES + 120, props: { 'level-type': 'minecraft\\:normal' }, off: ['add_entity'] }
]
