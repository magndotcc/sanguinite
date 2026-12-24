// The nether: a fortress, its blazes, and a brew that keeps one alive in lava.
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { effect } from '../ids.mjs'
import { collect } from './gathering.mjs'

const THERE = 'execute in minecraft:the_nether run'

async function fortress (s) {
  const p = await s.join('Alchemist')
  await s.must('gamemode spectator Alchemist')
  const found = (await s.server.run(`${THERE} locate structure minecraft:fortress`)).text, at = /\[(-?\d+), [^,]*, (-?\d+)\]/.exec(found)
  assert(at, `no fortress: ${found}`)
  const x = Number(at[1]), z = Number(at[2]), o = { x, y: 100, z }
  await s.must(`${THERE} tp Alchemist ${x + 0.5} 80 ${z + 0.5}`)
  await until(() => p.dimension === 'minecraft:the_nether' && [-40, 0, 40].every(dx => [-40, 0, 40].every(dz => p.block({ x: x + dx, y: 60, z: z + dz }) !== undefined)), 30000, 'the nether does not come')
  const has = {}
  for (let dx = -48; dx <= 48; dx++) for (let dz = -48; dz <= 48; dz++) for (let y = 40; y < 90; y++) { const n = p.blockName({ x: x + dx, y, z: z + dz }); if (/^nether_brick|spawner|nether_wart$/.test(n)) has[n] = (has[n] ?? 0) + 1 }
  assert(has.nether_bricks > 300, `where the fortress is said to be there are ${JSON.stringify(has)}`)

  // A room of its own above, with one of a fortress's spawners in it.
  await s.untilRuns(`${THERE} fill ${x - 5} 99 ${z - 5} ${x + 5} 104 ${z + 5} nether_bricks hollow`)
  await s.must(`${THERE} tp Alchemist ${x + 0.5} 100 ${z + 0.5}`); await s.must('gamemode survival Alchemist')
  await until(() => p.gameMode === 0 && Math.abs(p.at.y - 100) < 0.1, 3000, () => `setting up: not in the room: mode ${p.gameMode}, ${JSON.stringify(p.at)}, on ${p.blockName(plus(o, 0, -1, 0))}`); await p.settle()
  await s.must('effect give Alchemist resistance infinite 10 true'); await s.must('effect give Alchemist strength infinite 20 true')
  await s.give(p, 'diamond_sword'); await p.hold('diamond_sword')
  // In the middle: it reaches four blocks far, and the walls are five away.
  await s.must(`${THERE} tp Alchemist ${x + 0.5} 100 ${z + 3.5}`)
  await s.must(`${THERE} setblock ${x} 100 ${z} spawner{SpawnData:{entity:{id:"minecraft:blaze"}},Delay:20s,MinSpawnDelay:100s,MaxSpawnDelay:200s}`)
  await s.sign('spawners', () => p.near('blaze', 12).length, 15000, 'a spawner makes no blaze')
  let killed = 0
  await until(async () => {
    const e = p.near('blaze', 12)[0]
    if (e) {
      await s.server.run(`${THERE} tp Alchemist ${e.x.toFixed(2)} 100 ${Math.min(z + 4.5, Math.max(z - 3.5, e.z - 1.2)).toFixed(2)}`); await sleep(120)
      await p.lookAt({ x: e.x, y: e.y + 0.9, z: e.z }); p.hit(e); await sleep(600); if (!p.entities.has(e.id) || e.data[9] <= 0) killed++
    }
    return p.lying('blaze_rod', 12).length || p.count('blaze_rod')
  }, 45000, () => `${killed} blazes killed, and no rod`)
  await s.must(`${THERE} setblock ${x} 100 ${z} air`); await s.server.run('kill @e[type=blaze]')
  if (!p.count('blaze_rod')) await collect(p, 'blaze_rod', p.lying('blaze_rod', 12)[0])
  let now = await p.stats(); assert(now('killed:blaze') >= 1, 'killing blazes is not counted')
  // One rod is two powders, in the hands' own grid.
  await p.put('blaze_rod', 1, 1); await p.inSlot(0, 'blaze_powder', 2, 2000, 'a rod in the grid'); await p.shift(0); await p.has('blaze_powder', 2)

  // Three bottles of water from a cauldron; `minecraft:brewing` of 400 ticks each.
  await s.must('clear Alchemist diamond_sword'); await s.server.run('kill @e[type=item]')
  await s.must(`${THERE} tp Alchemist ${x + 0.5} 100 ${z + 0.5}`); await sleep(300); await p.settle()
  const cauldron = plus(o, 2, 0, 0), stand = plus(o, -2, 0, 0)
  await s.must(`${THERE} setblock ${cauldron.x} 100 ${cauldron.z} water_cauldron[level=3]`); await p.sees(cauldron, 'water_cauldron')
  for (const [name, n] of [['glass_bottle', 3], ['brewing_stand', 1], ['nether_wart', 1], ['magma_cream', 1]]) await s.give(p, name, n)
  await p.hold('glass_bottle')
  for (let k = 1; k <= 3; k++) { await p.use(cauldron, UP); await p.has('potion', k, 2000, 'a bottle of water out of the cauldron') }
  await p.sees(cauldron, 'cauldron', 2000, 'the cauldron is empty')
  await p.place(plus(stand, 0, -1, 0), UP, 'brewing_stand')
  await p.open(stand, 'brewing_stand')
  for (const k of [0, 1, 2]) await p.put('potion', k)
  await p.put('blaze_powder', 4, 1)
  const brew = async (what, into) => {
    const began = await s.server.tick(); await p.put(what, 3)
    await until(() => p.window.data[0] > 0, 3000, `${what} does not begin to brew`)
    await s.must('tick sprint 370')
    await until(() => [0, 1, 2].every(k => p.slot(k)?.parts.potion_contents === into), 12000, () => `${what} makes ${[0, 1, 2].map(k => p.slot(k)?.parts.potion_contents)}, not ${into}`)
    const took = await s.server.tick() - began
    assert(took >= 400 && took <= 440, `${what} brews ${took} ticks, vanilla 400`)
    await p.inSlot(3, null, 0, 1000, `${what} is used up`)
  }
  await brew('nether_wart', 'awkward')
  // `DATA_FUEL_USES`: twenty brews a powder, one is done.
  same('brews left of the powder', p.window.data[1], 19)
  await brew('magma_cream', 'fire_resistance')
  same('brews left of the powder', p.window.data[1], 18)
  await p.shift(0); await p.has('potion', 1); await p.shut()
  await s.must('effect clear Alchemist'); await until(() => !p.effects.size, 2000, 'setting up: /effect clear')
  await p.hold('potion'); await p.useItem()
  const e = await until(() => p.effects.get(effect('fire_resistance')), 4000, 'the potion does nothing')
  const lasts = e.ticks; await p.has('glass_bottle', 1)
  const health = p.health.health
  await s.must(`${THERE} setblock ${p.feet().x} 100 ${p.feet().z} lava`); await sleep(2000)
  same('health after two seconds in lava', p.health.health, health)
  await s.must('effect clear Alchemist'); await until(() => p.health.health < health, 3000, 'lava does nothing without the potion')
  now = await p.stats(); same('potions drunk', now('used:potion'), 1); same('brewing stands opened', now('custom:interact_with_brewingstand'), 1)
  // `LivingEntity.tick`: the item is used up after the effects have ticked, so none of it is gone when the client is told.
  same('ticks of fire resistance', lasts, 3600)
  return `${JSON.stringify(has)}, ${killed} blazes, three potions, one drunk in lava`
}

export default [
  { name: 'fortress', about: 'find a nether fortress, kill blazes, brew fire resistance, drink it and stand in lava', run: fortress, props: { 'level-type': 'minecraft\\:normal', 'generate-structures': 'true' }, limit: 170, off: ['container_set_data'] }
]
