// Fights with mobs and between players.
import { assert, same, near, until, sleep, plus } from '../stage.mjs'

const HEALTH = 9 // entity data of the living

/// Hits until the health told for `e` changes; the attack is at full strength.
async function strike (p, e) {
  await p.lookAt({ x: e.x, y: e.y + 0.9, z: e.z })
  await sleep(1000) // a sword needs 12.5 ticks
  const before = e.data[HEALTH]
  p.hit(e)
  await until(() => e.data[HEALTH] !== before || !p.entities.has(e.id), 2000, `a hit does nothing to the ${e.type}`)
}

async function kill_cow (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o); await s.give(p, 'iron_sword'); await p.hold('iron_sword')
  const cow = await s.summon(p, 'cow', plus(o, 2, 0, 0), '{NoAI:1b}')
  await until(() => cow.data[HEALTH] !== undefined, 2000, 'the health of the cow was not told')
  same('health of a cow', cow.data[HEALTH], 10)
  await s.sign('attacking mobs', () => { if (!s.tried) { s.tried = true; p.hit(cow) } return cow.data[HEALTH] < 10 || !p.entities.has(cow.id) }, 2000, 'an attack does nothing to a cow')
  await s.must('kill @e[type=cow]'); await until(() => !p.entities.has(cow.id), 4000, 'the cow does not go'); await s.must('kill @e[type=item]'); await sleep(500)
  const second = await s.summon(p, 'cow', plus(o, 2, 0, 0), '{NoAI:1b}')
  await until(() => second.data[HEALTH] === 10, 2000, 'the second cow has not 10 health')
  await strike(p, second)
  near('health of a cow after an iron sword (6 damage)', second.data[HEALTH], 4)
  assert(p.packets.some(x => x.name === 'damage_event'), 'no damage_event for the hit')
  const at = { x: second.x, y: second.y, z: second.z }
  await strike(p, second)
  same('health of the dead cow', second.data[HEALTH], 0)
  await until(() => p.packets.some(x => x.name === 'entity_event' && x.payload.readInt32BE(0) === second.id && x.payload[4] === 3), 1000, 'nobody is told that the cow dies (entity event 3)')
  await until(() => !p.entities.has(second.id), 3000, 'the dead cow stays')
  const amount = name => p.lying(name, 5, at).reduce((n, e) => n + e.data[8].count, 0) + p.count(name)
  await until(() => amount('beef') > 0, 1500, 'a cow leaves 1 to 3 beef, here none')
  assert(amount('beef') <= 3, `a cow leaves 1 to 3 beef, here ${amount('beef')}`); assert(amount('leather') <= 2, `a cow leaves 0 to 2 leather, here ${amount('leather')}`)
  await p.walk(at.x, at.z, { within: 0.3 })
  await until(() => p.count('beef') > 0, 3000, 'the beef is not picked up')
  await until(() => p.xp?.total > 0, 4000, 'a cow killed by a player gives 1 to 3 experience, here none')
  await sleep(1000)
  assert(p.xp.total <= 3, `a cow gives 1 to 3 experience, here ${p.xp.total}`)
  await until(() => p.stackOf('iron_sword').parts.damage >= 2, 1000, () => `hits wear a sword by 1 each, it has ${p.stackOf('iron_sword').parts.damage ?? 0}`)
  return `${p.count('beef')} beef, ${p.xp.total} experience`
}

async function zombie (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.must('time set midnight')
  await s.bring(p, o); await s.give(p, 'iron_sword'); await p.hold('iron_sword')
  await s.must('gamerule natural_health_regeneration false')
  const z = await s.summon(p, 'zombie', plus(o, 5, 0, 0), '{IsBaby:0b}')
  const start = { x: z.x, z: z.z }
  await s.sign('mobs that move', () => Math.hypot(z.x - start.x, z.z - start.z) > 0.5, 5000, 'a zombie five blocks away at night does not come')
  await s.sign('mobs that attack', () => p.health.health < 20, 8000, 'a zombie beside a player does nothing')
  near('health after a zombie on normal difficulty (3 damage)', p.health.health, 17)
  assert(p.packets.some(x => x.name === 'damage_event') && p.packets.some(x => x.name === 'set_entity_motion' || x.name === 'hurt_animation'), 'no damage_event with a push for the bitten player')
  same('health of a zombie', z.data[HEALTH] ?? 20, 20)
  await strike(p, z)
  // Armour 2 against 6 damage: 6 * (1 - 0.4 / 25).
  near('health of a zombie after an iron sword', z.data[HEALTH], 14.096, 1e-3)
  for (let i = 0; i < 4 && p.entities.has(z.id) && z.data[HEALTH] > 0; i++) await strike(p, z)
  await until(() => !p.entities.has(z.id), 3000, `the zombie does not die: ${z.data[HEALTH]}`)
  await p.walk(z.x, z.z, { within: 0.4 })
  await until(() => p.xp?.total > 0, 5000, 'no experience for the zombie')
  await sleep(2500)
  same('experience for a zombie', p.xp.total, 5)
  return `bitten to ${p.health.health}, 5 experience`
}

async function players_fight (s) {
  const p = await s.join(), q = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o); await s.bring(q, plus(o, 2, 0, 0))
  await s.must('gamerule natural_health_regeneration false')
  await s.give(p, 'iron_sword'); await p.hold('iron_sword'); await sleep(1000)
  const e = await until(() => p.entities.get(q.id), 3000, 'the players do not see each other')
  await p.lookAt({ x: e.x, y: e.y + 1, z: e.z })
  p.hit(e)
  await s.sign('attacking players', () => q.health.health < 20, 2000, 'an attack does nothing to a player')
  near('health after an iron sword', q.health.health, 14)
  await until(() => q.packets.some(x => x.name === 'damage_event') && p.packets.some(x => x.name === 'damage_event'), 1000, 'not both were sent the damage_event')
  await until(() => q.packets.some(x => x.name === 'set_entity_motion'), 1000, 'the player who was hit is not pushed')
  // Half a second nobody can be hurt again by as much.
  p.hit(e); await sleep(300)
  near('health after a second hit at once', q.health.health, 14)
  return '20 to 14, pushed'
}

export default [
  { name: 'kill_cow', about: 'a cow by the sword: its health, loot and experience', run: kill_cow, off: ['set_entity_data', 'set_experience'] },
  { name: 'zombie', about: 'be bitten by a zombie, then kill it', run: zombie, off: ['set_health', 'set_entity_data'] },
  { name: 'players_fight', about: 'one player hits another', run: players_fight, off: ['set_health'] }
]
