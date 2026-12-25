// Powder snow: who sinks in, who freezes.
import { assert, near, until, sleep, plus } from '../stage.mjs'

const FROZEN = 7 // `Entity.DATA_TICKS_FROZEN`

/// `PowderSnowBlock.canEntityWalkOnPowderSnow`: only leather boots carry. `LivingEntity.canFreeze`: any piece of leather keeps the frost off.
async function powder_snow (s) {
  const p = await s.join(), o = await s.floor(8, 8), top = plus(o, 3, 2, 0)
  await s.untilRuns(`fill ${o.x - 5} ${o.y} ${o.z - 5} ${o.x + 5} ${o.y + 1} ${o.z + 5} powder_snow`)
  await s.untilRuns(`fill ${o.x - 5} ${o.y} ${o.z - 5} ${o.x - 3} ${o.y + 1} ${o.z - 3} stone`)
  // Seen from a stone beside the snow, three stands that differ by their boots.
  await s.bring(p, plus(o, -4, 2, -4))
  const stand = (at, boots) => s.summon(p, 'armor_stand', at, boots ? `{equipment:{feet:{id:"minecraft:${boots}",count:1}}}` : '')
  const worn = await stand(top, 'leather_boots'), iron = await stand(plus(top, 0, 0, 2), 'iron_boots'), bare = await stand(plus(top, 0, 0, -2))
  await until(() => Math.abs(iron.y - o.y) < 0.01 && Math.abs(bare.y - o.y) < 0.01, 5000, () => `stands without leather boots sink to ${o.y}: in iron ones at ${iron.y}, barefoot at ${bare.y}`)
  near('the height of the stand in leather boots', worn.y, top.y, 0.01)
  await sleep(1000); near('the height of the stand in leather boots, later', worn.y, top.y, 0.01)
  // Over the snow in leather boots: the server puts nobody back, and there is no frost on top.
  await s.must(`item replace entity ${p.name} armor.feet with leather_boots`); await until(() => p.cells[36]?.name === 'leather_boots', 2000, 'setting up: no boots')
  const moves = p.moves
  await p.walk(o.x + 0.5, o.z + 0.5); await p.walk(o.x + 0.5, o.z + 3.5); await sleep(500)
  assert(p.moves === moves, `on the snow in leather boots they were put back ${p.moves - moves} times`)
  const place = /\[(.*?)\]/.exec((await s.server.run(`data get entity ${p.name} Pos`)).text)?.[1].split(',').map(parseFloat)
  near('the height the server has them at', place?.[1], top.y, 0.01)
  const frost = () => p.self?.data[FROZEN] ?? 0
  assert(frost() === 0, `on top of the snow there is no frost, here ${frost()}`)
  await s.must(`item replace entity ${p.name} armor.feet with air`)
  // In the snow without anything the frost grows by one a tick; each piece of leather by itself drives it away, by two a tick.
  await s.bring(p, o)
  for (const [slot, item] of [['head', 'leather_helmet'], ['chest', 'leather_chestplate'], ['legs', 'leather_leggings'], ['feet', 'leather_boots']]) {
    await until(() => frost() >= 20, 4000, () => `in the snow for 4 s, and the frost is ${frost()}`)
    await s.must(`item replace entity ${p.name} armor.${slot} with ${item}`)
    await until(() => frost() === 0, 4000, () => `with ${item} the frost stays at ${frost()}`)
    await sleep(700); assert(frost() === 0, `with ${item} the frost comes back: ${frost()}`)
    await s.must(`item replace entity ${p.name} armor.${slot} with air`)
  }
  // `Entity.getTicksRequiredToFreeze` is 140; from then on 1 health every 40 ticks.
  const from = p.healths.length
  await until(() => frost() === 140, 10000, () => `the frost stops at ${frost()}, not at 140`)
  await until(() => p.healths.slice(from).some(h => h.health === 19), 4000, () => `frozen for 4 s, the health is ${p.health.health}`)
  return 'leather boots carry, each piece of leather warms, the bare freeze'
}

export default [
  { name: 'powder_snow', about: 'leather boots over powder snow, and no frost in leather', run: powder_snow, limit: 90, off: ['set_entity_data'] }
]
