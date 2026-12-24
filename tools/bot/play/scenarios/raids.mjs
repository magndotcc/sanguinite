// A village and its raids: one won, one lost, with a shield in the hand.
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { effect } from '../ids.mjs'
import * as P from '../../lib/packets.mjs'

const RAIDERS = ['pillager', 'vindicator', 'evoker', 'witch', 'ravager']
// `Raid.RaiderType.spawnsPerWaveBeforeBonus`, waves 1 to 5 of normal difficulty; the bonus comes on top.
const LEAST = [4, 5, 4, 8, 10]

async function raids (s) {
  const p = await s.join('Defender'), o = await s.floor(8, 8, { wide: 14, block: 'grass_block' })
  await s.bring(p, o)
  // `BlocksAttacks`: all of 6 is held off from the front, and the shield wears by 1 and 6.
  const foe = await s.summon(p, 'zombie', plus(o, 0, 0, 3), '{NoAI:1b,IsBaby:0b,PersistenceRequired:1b}')
  await s.give(p, 'shield'); await p.hold('shield'); await p.useItem({ x: foe.x, y: foe.y + 1.6, z: foe.z }); await sleep(600)
  const health = p.health.health
  await s.must('damage Defender 6 minecraft:mob_attack by @e[type=zombie,limit=1]')
  await until(() => p.stackOf('shield').parts.damage > 0, 2000, 'the shield does not wear'); same('the wear of the shield', p.stackOf('shield').parts.damage, 7)
  same('health behind the shield', p.health.health, health)
  let now = await p.stats(); same('damage blocked', now('custom:damage_blocked_by_shield'), 60)
  p.send('play', 'player_action', P.playerAction(6, { x: 0, y: 0, z: 0 }, 0, 0)); await s.must('kill @e[type=zombie]')

  // Two villagers behind glass with their beds: a village as soon as they have claimed them.
  const home = plus(o, 8, 0, 8)
  await s.untilRuns(`fill ${home.x - 3} ${o.y - 1} ${home.z - 3} ${home.x + 3} ${o.y + 3} ${home.z + 3} glass hollow`)
  const settle = async () => {
    for (const x of [-1, 1]) { await s.set(plus(home, x, 0, 1), 'red_bed[facing=south,part=head]'); await s.set(plus(home, x, 0, 0), 'red_bed[facing=south,part=foot]') }
    for (const x of [-1, 1]) await s.must(`summon villager ${home.x + x + 0.5} ${o.y} ${home.z - 1.5} {PersistenceRequired:1b}`)
    await until(async () => { await run(40); return /passed/i.test((await s.server.run('execute if entity @e[type=villager,nbt={Brain:{memories:{"minecraft:home":{}}}}]')).text) }, 20000, 'no villager takes a bed for its own')
  }
  const run = async n => { const till = await s.server.tick() + n; await s.must(`tick sprint ${n}`); await until(async () => await s.server.tick() >= till, 20000, `${n} ticks do not pass`) }
  const count = async () => Number(/count: (\d+)/i.exec((await s.server.run('execute if entity @e[type=#minecraft:raiders]')).text)?.[1] ?? 0)
  const bar = () => [...p.bosses.values()].find(b => /raid/i.test(b.name))
  const omen = async () => {
    await s.give(p, 'ominous_bottle'); await p.hold('ominous_bottle'); await p.useItem()
    // Bad omen turns into the raid's in a village, for 600 ticks.
    await s.sign('raids', () => p.effects.has(effect('raid_omen')), 6000, `an ominous bottle in a village does nothing: ${[...p.effects.keys()]}`)
    await until(async () => { await run(100); return bar() }, 20000, 'the omen ends without a raid')
  }
  const wave = async n => { await until(async () => { const c = await count(); if (!c) await run(20); return c }, 25000, `wave ${n} does not come`); await sleep(150); return count() }

  await settle()
  await s.must('effect give Defender resistance infinite 10 true'); await s.must('effect give Defender strength infinite 120 true')
  await p.empty(); await omen()
  now = await p.stats(); same('raids called', now('custom:raid_trigger'), 1); same('raids won so far', now('custom:raid_win'), 0)
  const waves = []
  for (let n = 1; n <= 5; n++) {
    const many = await wave(n); waves.push(many)
    assert(many >= LEAST[n - 1], `wave ${n} has ${many} raiders, vanilla at least ${LEAST[n - 1]}`)
    // Everybody to the front; the blows are the defender's own.
    await until(async () => {
      await s.server.run(`tp @e[type=#minecraft:raiders] ${o.x + 0.5} ${o.y} ${o.z + 2.5}`); await s.server.run(`tp Defender ${o.x + 0.5} ${o.y} ${o.z + 0.5}`); await sleep(120)
      for (const e of RAIDERS.flatMap(t => p.near(t, 5))) { p.hit(e); await sleep(30) }
      await sleep(550)
      return await count() === 0
    }, 25000, () => `the raiders of wave ${n} do not die`)
    assert(n === 5 || bar(), `the raid is over after wave ${n}`)
  }
  await until(() => p.effects.has(effect('hero_of_the_village')), 8000, 'nobody is a hero after five waves')
  await until(() => /victory/i.test(bar()?.name ?? ''), 4000, () => `the bar says ${bar()?.name}`)
  now = await p.stats(); same('raids won', now('custom:raid_win'), 1)
  await until(async () => { await run(100); return !bar() }, 15000, 'the bar of a won raid stays')

  // The second is lost: the first wave is there, and the village is no more. The booty of the first makes room.
  await s.must('kill @e[type=item]'); await s.must('clear Defender'); await until(() => p.cells.every(c => !c), 2000, 'setting up: /clear')
  await omen(); await wave(1)
  await s.must('kill @e[type=villager]')
  for (const x of [-1, 1]) await s.set(plus(home, x, 0, 0), 'air') // the other half goes with it
  await until(async () => { await run(10); return /defeat/i.test(bar()?.name ?? '') }, 10000, () => `the village is gone, and the bar says ${bar()?.name}`)
  now = await p.stats(); same('raids called', now('custom:raid_trigger'), 2); same('raids won in the end', now('custom:raid_win'), 1)
  return `waves of ${waves.join(', ')}; one won, one lost`
}

export default [
  { name: 'raids', about: 'a shield, a village, a raid won against five waves and one lost', run: raids, limit: 150, off: ['boss_event'] }
]
