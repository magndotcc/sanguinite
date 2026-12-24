// Health, falling, food, death and sleep.
import { assert, same, near, until, sleep, plus } from '../stage.mjs'
import { UP, EAST } from '../player.mjs'
import { effect } from '../ids.mjs'

const say = h => h && `${h.health}/${h.food}/${h.saturation.toFixed(2)}`

/// `FoodData.tick`, `ticks` long, from full food with a given saturation and some health lost: every (health, food,
/// saturation) the client may be told on the way.
export function healing (health, food, saturation, ticks) {
  const f = Math.fround
  let timer = 0, exhaustion = 0
  const out = []
  for (let t = 0; t < ticks; t++) {
    if (exhaustion > 4) { exhaustion = f(exhaustion - 4); if (saturation > 0) saturation = f(Math.max(saturation - 1, 0)); else food = Math.max(food - 1, 0) }
    const hurt = health > 0 && health < 20
    if (saturation > 0 && hurt && food >= 20) {
      if (++timer >= 10) { const spent = f(Math.min(saturation, 6)); health = f(Math.min(20, health + f(spent / 6))); exhaustion = f(Math.min(40, exhaustion + spent)); timer = 0 }
    } else if (food >= 18 && hurt) {
      if (++timer >= 80) { health = f(Math.min(20, health + 1)); exhaustion = f(Math.min(40, exhaustion + 6)); timer = 0 }
    } else timer = 0
    out.push({ t, health, food, saturation })
  }
  return out
}

async function joined_healthy (s) {
  const p = await s.join()
  await until(() => p.health, 3000, 'no set_health came')
  same('health of a new player', p.health.health, 20); same('food', p.health.food, 20); same('saturation', p.health.saturation, 5)
  await until(() => p.xp, 3000, 'no set_experience came')
  same('level', p.xp.level, 0); same('experience', p.xp.total, 0)
  return say(p.health)
}

/// Falls `blocks` and gives the health lost at once, 0 when nothing is said.
async function fall (s, p, o, blocks) {
  await s.bring(p, plus(o, 0, blocks, 0), { settle: false })
  const from = p.healths.length
  await p.settle(12000)
  await until(() => p.healths.length > from, 700, '').catch(() => {})
  return p.healths[from] ?? null
}

async function falling (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o)
  await s.must('gamerule natural_health_regeneration false')
  // 10 blocks: floor(10 - 3) is 7.
  const deep = await fall(s, p, o, 10)
  if (!deep) await s.sign('fall damage', () => p.healths.some(h => h.health < 20), 1000, 'after a fall of 10 blocks nothing was said about health')
  near('health after a fall of 10 blocks', deep.health, 13)
  const hurt = p.packets.find(x => x.name === 'damage_event')
  assert(hurt, 'no damage_event for the fall')
  same('health after a fall of 3 blocks', await fall(s, p, o, 3), null)
  near('health after a fall of 4 blocks', (await fall(s, p, o, 4))?.health, 12)
  await s.set(o, 'hay_block'); await sleep(200)
  // Hay takes four fifths of it: floor(9 - 3 = 6 blocks from its top, times 0.2) is 1.
  near('health after 9 blocks onto hay', (await fall(s, p, o, 10))?.health, 11)
  // Four deep: only the tick ends a fall in water, not the packet, so whoever is through it within one tick is hurt in vanilla too.
  await s.untilRuns(`fill ${o.x - 2} ${o.y} ${o.z - 2} ${o.x + 2} ${o.y + 3} ${o.z + 2} glass`); await s.untilRuns(`fill ${o.x - 1} ${o.y} ${o.z - 1} ${o.x + 1} ${o.y + 3} ${o.z + 1} water`); await p.sees(plus(o, 0, 3, 0), 'water')
  const wet = await fall(s, p, o, 20); assert(!wet, `vanilla says nothing about health after a fall into water, here ${say(wet)}`)
  return 'falls of 3, 4 and 10 blocks, onto hay and into water'
}

async function heal_from_food (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o)
  const first = p.healths.length
  const hurt = await fall(s, p, o, 15)
  if (!hurt) await s.sign('fall damage', () => p.healths.length > first, 1000, 'after a fall of 15 blocks nothing was said about health')
  near('health after a fall of 15 blocks', hurt.health, 8)
  const began = p.healths.indexOf(hurt)
  await sleep(12500)
  const want = healing(8, 20, 5, 260)
  let at = 0
  for (const h of p.healths.slice(began + 1)) {
    const found = want.findIndex((w, i) => i >= at && Math.abs(w.health - h.health) < 1e-3 && w.food === h.food && Math.abs(w.saturation - h.saturation) < 1e-3)
    assert(found >= 0, `${say(h)} (health/food/saturation) never comes in vanilla after ${say(want[at])}; there it goes ${[...new Set(want.slice(at).map(say))].slice(0, 5).join(', ')}`)
    at = found
  }
  const last = p.healths.at(-1)
  assert(last.health > 11, `after 12 s health should be past 11, it is ${last.health}`)
  return `from 8 to ${last.health.toFixed(2)} in vanilla's steps`
}

async function eating (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o)
  await s.give(p, 'bread', 2)
  await p.hold('bread')
  await p.useItem(); await sleep(2200)
  same('bread left when full', p.count('bread'), 2)
  await s.server.run(`effect give ${p.name} hunger 30 255 true`)
  // 256 * 0.005 exhaustion a tick: a point of food, or before that of saturation, every three or four ticks.
  await s.sign('the hunger effect', () => p.health && p.health.food <= 12, 12000, `with the strongest hunger food stays at ${p.health?.food}`)
  await s.must(`effect clear ${p.name}`)
  await sleep(400)
  const before = p.health
  assert(before.saturation === 0, `hungry, but with ${before.saturation} saturation`)
  const began = await s.server.tick()
  await p.useItem()
  await s.sign('eating', () => p.count('bread') === 1, 5000, 'hungry, but holding the bread to the mouth does nothing')
  const took = await s.server.tick() - began
  assert(took >= 31 && took <= 37, `eating takes 32 ticks, here ${took}`)
  await until(() => p.health.food > before.food, 1000, 'eating did not fill')
  same('food after bread', p.health.food, before.food + 5)
  near('saturation after bread', p.health.saturation, 6, 1.01) // 5 * 0.6 * 2, a point may be gone by what hunger left
  return `${say(before)} to ${say(p.health)} in ${took} ticks`
}

async function starving (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o)
  await s.server.run(`effect give ${p.name} hunger 60 255 true`)
  await s.sign('the hunger effect', () => p.health?.food === 0, 14000, `with the strongest hunger food stays at ${p.health?.food}`)
  const from = p.healths.length
  await sleep(9000)
  const steps = p.healths.slice(from).map(h => h.health)
  assert(steps.length >= 2 && steps.length <= 3 && steps.every((h, i) => h === 19 - i), `one health every 80 ticks at food 0: 19, 18; here ${steps.join(', ') || 'nothing'}`)
  return `health ${steps.join(', ')}`
}

/// Dies by a fall, and gives where.
async function die (s, p, o) {
  const from = p.mark()
  await s.bring(p, plus(o, 0, 40, 0), { settle: false })
  await until(() => p.dead || (p.ground && p.speed === 0), 12000, 'the fall never ended')
  await sleep(500)
  await s.sign('death by falling', () => p.dead, 1000, `a fall of 40 blocks left ${p.health?.health ?? 'unknown'} health`)
  return from
}

async function dying (s) {
  const p = await s.join(), q = await s.join(), o = await s.floor(40, 8) // far from the spawn, or whoever comes back stands in their own orbs
  await s.bring(q, plus(o, 4, 0, 4)); await s.bring(p, o)
  // Some things roll as far as the onlooker, who must not pick them up.
  await s.must(`gamemode spectator ${q.name}`)
  await s.give(p, 'diamond', 3); await s.give(p, 'stone_sword'); await s.give(p, 'oak_planks', 64)
  await s.must(`experience add ${p.name} 3 levels`)
  await s.sign('experience levels', () => p.xp?.level === 3, 3000, () => `/experience add 3 levels, the client was told ${JSON.stringify(p.xp)}`)
  const from = await die(s, p, o)
  same('health when dead', p.health.health, 0)
  const kill = p.packets.slice(from).find(x => x.name === 'player_combat_kill')
  assert(kill, 'the death screen has no player_combat_kill')
  same('the player who died', kill.decoded.playerId, p.id)
  assert(JSON.stringify(kill.decoded.message).includes('death.fell.accident.generic') || JSON.stringify(kill.decoded.message).includes('death.attack.fall') || /fell from a high place|hit the ground too hard/.test(kill.decoded.text), `the death message is ${kill.decoded.text || JSON.stringify(kill.decoded.message)}`)
  await until(() => q.heard('death.attack.fall') || q.heard('death.fell'), 2000, () => `the other player was not told of the death; last heard: ${q.lastText()}`)
  await until(() => q.packets.some(x => x.name === 'entity_event' && x.payload.readInt32BE(0) === p.id && x.payload[4] === 3), 2000, 'the other player does not see them fall over (entity event 3)')
  // Everything lies around the place.
  for (const [name, count] of [['diamond', 3], ['stone_sword', 1], ['oak_planks', 64]]) {
    await until(() => q.lying(name, 12, o).reduce((n, e) => n + e.data[8].count, 0) === count, 3000, () => `${count} ${name} should lie where they died: ${q.near('item', 12, o).map(e => `${e.data[8]?.count} ${e.data[8]?.name}`).join(', ') || 'nothing'}`)
  }
  await until(() => q.near('experience_orb', 12, o).length > 0, 2000, '3 levels leave 21 experience, but no orb lies there')
  const mark = p.mark(), moves = p.moves
  await p.respawn()
  await p.waitFor(x => x.name === 'respawn', 4000, mark).catch(() => { throw new Error('asked to respawn, no respawn packet') })
  const { spawn, dataToKeep } = p.lastRespawn
  assert(spawn.lastDeath && spawn.lastDeath.dimension === 'minecraft:overworld' && Math.abs(spawn.lastDeath.pos.x - o.x) <= 1 && spawn.lastDeath.pos.y === o.y, `the place of the last death is ${JSON.stringify(spawn.lastDeath)}, it was ${o.x} ${o.y} ${o.z}`)
  same('what a death keeps', dataToKeep, 0)
  await until(() => p.moves > moves && p.health?.health === 20 && p.health.food === 20, 4000, () => `alive again with ${say(p.health)}`)
  await until(() => p.cells.every(c => !c), 2000, () => `after death they still have ${p.describe()}`)
  await until(() => p.xp?.level === 0, 2000, () => `after death the level is ${p.xp?.level}`)
  await until(() => p.block(p.feet()) !== undefined, 8000, 'no chunks after the respawn'); await p.settle()
  // Back for the things.
  await s.bring(p, plus(o, 0, 0, -5))
  // They still roll while one walks, and nobody can pick them up in the first 40 ticks: to where they are now, until they are taken.
  for (const name of ['diamond', 'stone_sword', 'oak_planks']) {
    for (const end = Date.now() + 8000; !p.count(name) && Date.now() < end; await sleep(100)) {
      const e = p.lying(name, 16, o)[0]
      if (e) await p.walk(e.x, e.z, { within: 0.4 })
    }
  }
  await p.has('diamond', 3); await p.has('stone_sword', 1); await p.has('oak_planks', 64)
  return 'dead, buried and dug up again'
}

async function sleeping (s) {
  const p = await s.join(), q = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o); await s.bring(q, plus(o, 0, 0, 5))
  await s.must('gamerule advance_time true'); await s.must('time set 13000')
  await s.give(p, 'red_bed')
  p.look(-90, 0) // east: the foot here, the head one further
  await p.hold('red_bed'); await sleep(100)
  const foot = plus(o, 1, 0, 0)
  await p.use(plus(foot, 0, -1, 0), UP)
  await p.sees(foot, 'red_bed', 3000); await p.sees(plus(foot, 1, 0, 0), 'red_bed')
  await sleep(300)
  await p.use(foot, UP)
  await s.sign('sleeping in beds', () => p.self?.data[6] === 2 || p.heard('sleep.') || p.heard('block.minecraft.set_spawn'), 2500, () => `after a click on a bed at night nothing happened; last heard: ${p.lastText()}`)
  await until(() => q.entities.get(p.id)?.data[6] === 2, 2000, 'the other player does not see them lie (pose 2)')
  await until(() => p.heard('block.minecraft.set_spawn'), 2000, 'not told that the respawn point was set')
  await until(() => q.heard('sleep.players_sleeping'), 2000, 'the other player was not told "1/2 players sleeping"')
  await sleep(6000)
  same('the pose with one of two asleep', p.self?.data[6], 2)
  const began = await s.server.tick(), woke = p.mark()
  await s.must('gamerule players_sleeping_percentage 50')
  await until(() => p.self?.data[6] !== 2, 8000, 'the night does not pass with half of the players asleep')
  assert(await s.server.tick() - began < 60, 'slept for more than 100 ticks, so the night should be over at once')
  assert(p.packets.slice(woke).some(x => x.name === 'animate' && x.payload.at(-1) === 0) /* ClientboundAnimatePacket.WAKE_UP */, 'no animation of waking up')
  const time = Number(/(\d+)/.exec(await s.must('time query time'))?.[1])
  assert(time >= 24000 && time < 24200, `the next morning is at 24000, it is ${time}`)
  return 'one of two slept; with half enough the sun rose'
}

export default [
  { name: 'joined_healthy', about: 'health, food and experience of a new player', run: joined_healthy, off: ['set_health'] },
  { name: 'falling', about: 'the right damage for falls, on stone, hay and water', run: falling, off: ['set_health'] },
  { name: 'heal_from_food', about: "health comes back in vanilla's steps", run: heal_from_food, off: ['set_health'] },
  { name: 'eating', about: 'get hungry, eat bread', run: eating, off: ['set_health'] },
  { name: 'starving', about: 'no food costs health', run: starving, off: ['set_health'] },
  { name: 'dying', about: 'the death screen, the respawn and the things left behind', run: dying, limit: 90, off: ['player_combat_kill'] },
  { name: 'sleeping', about: 'one of two sleeps, then the night passes', run: sleeping, limit: 90, off: ['set_entity_data', 'system_chat'] }
]
