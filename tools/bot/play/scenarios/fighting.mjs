// Fights with mobs and between players.
import { assert, same, near, until, sleep, plus } from '../stage.mjs'
import { Reader } from '../../lib/wire.mjs'
import * as P from '../../lib/packets.mjs'

const HEALTH = 9 // entity data of the living

/// Hits until the health told for `e` changes; the attack is at full strength.
async function strike (p, e) {
  await sleep(1000) // a sword needs 12.5 ticks
  // Hits push it back, and one from too far away counts for nothing: go after it.
  if (Math.hypot(e.x - p.at.x, e.z - p.at.z) > 3.5) await p.walk(e.x, e.z, { within: 2.5, timeout: 5000 })
  await p.lookAt({ x: e.x, y: e.y + 0.9, z: e.z })
  const before = e.data[HEALTH]
  p.hit(e)
  await until(() => e.data[HEALTH] !== before || !p.entities.has(e.id), 2000, `a hit does nothing to the ${e.type}`)
}

async function kill_cow (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o); await s.give(p, 'iron_sword'); await p.hold('iron_sword')
  const cow = await s.saved(p, 'cow', plus(o, 2, 0, 0))
  await until(() => cow.data[HEALTH] !== undefined, 2000, 'the health of the cow was not told')
  same('health of a cow', cow.data[HEALTH], 10)
  await s.sign('attacking mobs', () => { if (!s.tried) { s.tried = true; p.hit(cow) } return cow.data[HEALTH] < 10 || !p.entities.has(cow.id) }, 2000, 'an attack does nothing to a cow')
  const second = await s.saved(p, 'cow', plus(o, 0, 0, 2))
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

/// A zombie at night that has come and bitten: the player, who has an iron sword, and the zombie.
async function bitten (s) {
  await s.must('time set midnight'); await s.must('gamerule natural_health_regeneration false')
  const p = await s.join(), o = await s.floor(8, 8)
  await s.give(p, 'iron_sword'); await p.hold('iron_sword'); await s.bring(p, o)
  const z = await s.saved(p, 'zombie', plus(o, 14, 0, 0)), start = { x: z.x, z: z.z }
  await s.sign('mobs that move', () => Math.hypot(z.x - start.x, z.z - start.z) > 0.5, 6000, 'a zombie fourteen blocks away at night does not come')
  await s.sign('mobs that attack', () => p.health.health < 20, 15000, 'a zombie beside a player does nothing')
  near('health after a zombie on normal difficulty (3 damage)', p.health.health, 17)
  return [p, z]
}

async function zombie_bites (s) {
  const [p, z] = await bitten(s)
  const about = (name, id) => p.packets.some(x => x.name === name && new Reader(x.payload).varint() === id)
  await until(() => about('damage_event', p.id), 1000, 'no damage_event for the bitten player')
  await until(() => about('set_entity_motion', p.id), 1000, 'the bitten player is not pushed')
  await until(() => about('swing_animation', z.id), 1000, 'the zombie does not swing its arm')
  // Half a second nobody can be hurt again, and a zombie strikes once a second.
  await until(() => p.health.health < 17, 5000, 'it bites once and never again')
  near('health after the second bite', p.health.health, 14)
  return 'from 20 to 17 to 14'
}

async function zombie (s) {
  const [p, z] = await bitten(s)
  same('health of a zombie', z.data[HEALTH] ?? 20, 20)
  await p.lookAt({ x: z.x, y: z.y + 0.9, z: z.z }); await sleep(700); p.hit(z)
  await s.sign('attacking mobs', () => z.data[HEALTH] < 20 || !p.entities.has(z.id), 2000, 'an attack does nothing to a zombie')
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

// What the biome plains has at night, data/minecraft/worldgen/biome/plains.json, and slimes of flat worlds.
const NIGHT = ['zombie', 'zombie_villager', 'skeleton', 'creeper', 'spider', 'enderman', 'witch', 'slime', 'zombie_horse', 'chicken']

async function night (s) {
  await s.must('time set midnight')
  const p = await s.join()
  await s.must(`gamemode creative ${p.name}`)
  await s.must('gamerule spawn_mobs true')
  const seen = () => [...p.entities.values()].filter(e => NIGHT.includes(e.type) && e.type !== 'chicken')
  await s.sign('mobs that come by themselves', () => seen().length, 20000, 'twenty seconds of night on a plain, and nobody came')
  await until(() => new Set(seen().map(e => e.type)).size > 1 || seen().length > 4, 20000, `only ${seen().length} came`)
  for (const e of seen()) assert(Math.hypot(e.x - p.at.x, e.z - p.at.z) > 0 && e.y >= -61, `a ${e.type} at ${e.x} ${e.y} ${e.z}`)
  await sleep(6000) // they walk, turn and make sounds: food for the strict client
  return [...new Set(seen().map(e => e.type))].join(', ')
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

/// What is worn counts from the first blow on: 10 damage against a diamond chestplate (armour 8, toughness 2).
async function armour (s) {
  const p = await s.join('Knight'), o = await s.floor(8, 8)
  await s.bring(p, o); await s.must('gamerule natural_health_regeneration false')
  await s.give(p, 'diamond_chestplate'); await p.hold('diamond_chestplate')
  await p.useItem()
  await s.sign('putting on armour', () => p.cells[38]?.name === 'diamond_chestplate', 2000, 'a right click does not put the chestplate on')
  await s.must(`damage ${p.name} 10 minecraft:mob_attack`)
  // 10 / (2 + 2 / 4) = 4 off the armour of 8 leaves 4 of 25.
  await until(() => p.health.health < 20, 2000, 'ten damage do nothing')
  near('health after the first blow', p.health.health, 11.6, 1e-3)
  await until(() => p.cells[38]?.parts.damage === 2, 1000, () => `10 damage wear armour by 2, here ${p.cells[38]?.parts.damage ?? 0}`)
  await s.must(`effect give ${p.name} instant_health 1 5`)
  await until(() => p.health.health === 20, 2000, 'not healed')
  // Loaded armour counts at once, too.
  await p.leave()
  const q = await s.join('Knight')
  await s.must(`damage ${q.name} 10 minecraft:mob_attack`)
  await until(() => q.health.health < 20, 2000, 'ten damage do nothing after joining again')
  near('health after the first blow of a player who joined again', q.health.health, 11.6, 1e-3)
  // A husk has 2 of its own: 10 - 4 = 6 of 25.
  const husk = await s.summon(q, 'husk', plus(o, 3, 0, 0), '{NoAI:1b,IsBaby:0b,equipment:{chest:{id:"minecraft:diamond_chestplate"}}}')
  await until(() => husk.worn[4]?.name === 'diamond_chestplate' || Object.values(husk.worn).some(w => w?.name === 'diamond_chestplate'), 2000, 'the chestplate of the husk is not seen')
  await s.must('damage @e[type=husk,limit=1] 10 minecraft:mob_attack')
  await until(() => husk.data[HEALTH] < 20, 2000, 'ten damage do nothing to a husk')
  near('health of a husk in a chestplate', husk.data[HEALTH], 12.4, 1e-3)
  return '20 to 11.6 at the first blow, twice, and a husk to 12.4'
}

/// Draws the bow for so long, aimed at `at`, and lets go.
async function shoot (p, at, ms) {
  await p.lookAt(at)
  await p.useItem(at); await sleep(ms)
  p.send('play', 'player_action', P.playerAction(6, { x: 0, y: 0, z: 0 }, 0, 0))
}

async function bow (s) {
  await s.must('time set midnight'); await s.must('gamerule natural_health_regeneration false')
  const p = await s.join('Archer'), q = await s.join(), o = await s.floor(8, 8, { wide: 10 })
  await s.bring(p, o); await s.bring(q, plus(o, -5, 0, 0))
  await s.give(p, 'bow'); await s.give(p, 'arrow', 8); await p.hold('bow')
  const cow = await s.summon(p, 'cow', plus(o, 7, 0, 0), '{NoAI:1b}')
  await shoot(p, { x: cow.x, y: cow.y + 1, z: cow.z }, 1300)
  const arrow = await s.sign('shooting with a bow', () => q.near('arrow', 30)[0] ?? [...q.gone.values()].find(e => e.type === 'arrow'), 2000, 'a drawn bow shoots nothing')
  assert(arrow.uuid, 'an arrow without a uuid')
  await p.has('arrow', 7); await until(() => p.stackOf('bow').parts.damage === 1, 1000, 'a shot does not wear the bow')
  // Three blocks a tick, two damage for each: 6, and 0 to 4 more for a full draw.
  await until(() => cow.data[HEALTH] < 10 || !p.entities.has(cow.id), 2000, 'the arrow does nothing to the cow')
  assert(cow.data[HEALTH] >= 0 && cow.data[HEALTH] <= 4, `a cow of 10 has 0 to 4 health left after a full draw, here ${cow.data[HEALTH]}`)
  const full = 10 - cow.data[HEALTH]
  // The best shot has killed it already.
  if (full < 10) await s.must('kill @e[type=cow]')
  const other = await s.summon(p, 'cow', plus(o, 0, 0, 6), '{NoAI:1b}')
  await shoot(p, { x: other.x, y: other.y + 1.3, z: other.z }, 500)
  await until(() => other.data[HEALTH] < 10, 2000, 'half a draw does nothing to the cow')
  assert(other.data[HEALTH] >= 6 && other.data[HEALTH] <= 8, `half a draw takes 2 to 4 of 10 health, ${other.data[HEALTH]} are left`)
  const half = 10 - other.data[HEALTH]
  await s.must('kill @e[type=cow]')
  // Into a wall, and out of it again.
  const wall = plus(o, 0, 1, -5); await s.set(wall, 'stone'); await p.sees(wall, 'stone')
  const had = p.count('arrow')
  await shoot(p, { x: wall.x + 0.5, y: wall.y + 0.6, z: wall.z + 1 }, 1300)
  await p.has('arrow', had - 1)
  const stuck = await until(() => p.near('arrow', 12)[0], 2000, 'no arrow in the wall')
  await sleep(700)
  await p.walk(stuck.x, wall.z + 1.4, { within: 0.2 })
  await p.has('arrow', had, 3000, 'the arrow in the wall is not picked up')
  // The other way round.
  await s.bring(p, o)
  await s.summon(p, 'skeleton', plus(o, 7, 0, 0), '{equipment:{mainhand:{id:"minecraft:bow"}}}')
  await until(() => p.health.health < 20 || q.health.health < 20, 20000, 'a skeleton with a bow hits nobody')
  assert([p, q].some(w => w.near('arrow', 40).length || [...w.gone.values()].some(e => e.type === 'arrow')), 'hurt, but not by an arrow')
  return `${full} damage by a full draw, ${half} by half of one, and a skeleton hits back`
}

const ZOMBIE = [{ id: 'zombie', x: 22.5, y: -60, z: 8.5, nbt: '{IsBaby:0b}' }]

export default [
  { name: 'kill_cow', about: 'a cow by the sword: its health, loot and experience', run: kill_cow, saved: [{ id: 'cow', x: 10.5, y: -60, z: 8.5, nbt: '{NoAI:1b}' }, { id: 'cow', x: 8.5, y: -60, z: 10.5, nbt: '{NoAI:1b}' }], off: ['set_entity_data', 'set_experience'] },
  { name: 'zombie_bites', about: 'a zombie comes at night and bites', run: zombie_bites, saved: ZOMBIE, off: ['set_health'] },
  { name: 'night', about: 'a night on a plain, with the mobs that come', run: night, off: ['add_entity'] },
  { name: 'zombie', about: 'be bitten by a zombie, then kill it', run: zombie, limit: 75, saved: ZOMBIE, off: ['set_health', 'set_entity_data'] },
  { name: 'players_fight', about: 'one player hits another', run: players_fight, off: ['set_health'] },
  { name: 'armour', about: 'armour counts from the first blow on, also after joining again and on mobs', run: armour, off: ['set_health'] },
  { name: 'bow', about: 'full and half draws, an arrow out of a wall, and a skeleton that shoots back', run: bow, off: ['set_entity_data'] }
]
