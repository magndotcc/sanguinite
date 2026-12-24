// What is still there after leaving, and after the server was stopped and started again.
import { assert, same, near, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { stateOf } from '../ids.mjs'

const inventory = p => p.cells.map((c, i) => c && `${i}:${c.count} ${c.name}${JSON.stringify(c.parts)}`).filter(Boolean).join(', ')

/// A player with things, somewhere, turned somewhere.
async function settled (s, name) {
  const p = await s.join(name), o = await s.floor(24, 8)
  await s.bring(p, o)
  await s.give(p, 'oak_planks', 40); await s.give(p, 'iron_pickaxe[damage=5]'); await s.give(p, 'bread', 3)
  await p.hold('iron_pickaxe')
  await p.walk(o.x + 2.3, o.z - 1.7); p.look(33, -12); await sleep(300)
  return { p, o, had: inventory(p), at: { ...p.at } }
}

async function unchanged (s, was) {
  const q = await s.join(was.p.name)
  near('x', q.at.x, was.at.x, 0.01); near('y', q.at.y, was.at.y, 0.01); near('z', q.at.z, was.at.z, 0.01)
  near('yaw', q.yaw, 33, 0.01); near('pitch', q.pitch, -12, 0.01)
  await until(() => inventory(q) === was.had, 2000, () => `had ${was.had}; has ${inventory(q)}`)
  same('the cell in the hand', q.held, was.p.held)
  same('the entity is a new one or theirs', typeof q.id, 'number')
  return q
}

async function rejoin (s) {
  const was = await settled(s, 'Comeback')
  await was.p.leave()
  await unchanged(s, was)
  return was.had
}

async function rejoin_hurt (s) {
  const p = await s.join('Bruised'), o = await s.floor(24, 8)
  await s.must('gamerule natural_health_regeneration false')
  await s.must(`experience add ${p.name} 50`)
  await s.sign('experience', () => p.xp?.total === 50, 2000, () => `/experience add 50: the client was told ${JSON.stringify(p.xp)}`)
  // 7 + 9 + 11 + 13 = 40 for four levels, 10 of 15 for the next.
  same('level with 50 experience', p.xp.level, 4); near('bar', p.xp.bar, 10 / 15, 1e-3)
  await s.bring(p, plus(o, 0, 9, 0), { settle: false }); await p.settle()
  await s.sign('fall damage', () => p.health.health < 20, 1500, 'a fall of 9 blocks does not hurt')
  near('health', p.health.health, 14)
  await p.leave()
  const q = await s.join('Bruised')
  await until(() => q.health && q.xp, 2000, 'health and experience are not told on joining')
  near('health after joining again', q.health.health, 14); same('level', q.xp.level, 4); near('bar', q.xp.bar, 10 / 15, 1e-3); same('experience', q.xp.total, 50)
  return 'health 14, level 4'
}

async function restart (s) {
  const was = await settled(s, 'Comeback'), o = was.o, p = was.p
  await s.must('time set 4321'); await s.must('gamerule keep_inventory true')
  const chest = plus(o, 0, 0, 2), furnace = plus(o, 1, 0, 2), log = plus(o, -1, 0, 2)
  await s.set(chest, 'chest'); await s.set(furnace, 'furnace'); await s.set(log, 'oak_log[axis=x]')
  await p.sees(log, stateOf('oak_log', { axis: 'x' }))
  await p.walk(o.x + 0.5, o.z + 0.5)
  await p.open(chest, 'generic_9x3'); await p.put('bread', 5, 2); await p.inSlot(5, 'bread', 2); await p.shut()
  await s.give(p, 'raw_iron', 8); await s.give(p, 'coal', 1)
  await p.open(furnace, 'furnace'); await p.put('raw_iron', 0, 8); await p.put('coal', 1)
  await p.inSlot(2, 'iron_ingot', 1, 13000); await p.shut()
  await p.walk(o.x + 2.3, o.z - 1.7); await p.hold('iron_pickaxe'); p.look(33, -12); await sleep(300)
  was.had = inventory(p); was.at = { ...p.at }
  await p.leave()
  const how = await s.server.stop()
  same('the exit code of a stop', how.code, 0)
  await s.server.start({}, { keep: true })
  const time = Number(/(\d+)/.exec(await s.must('time query time'))[1])
  same('the time of day', time, 4321)
  assert(/true/.test(await s.must('gamerule keep_inventory')), 'the game rule is lost')
  const q = await unchanged(s, was)
  await q.sees(log, stateOf('oak_log', { axis: 'x' }), 3000, 'the log lies as it was')
  await q.walk(o.x + 0.5, o.z + 0.5)
  await q.open(chest, 'generic_9x3'); await q.inSlot(5, 'bread', 2, 2000, 'the bread in the chest'); await q.shut()
  await q.open(furnace, 'furnace')
  const done = q.slot(2)?.count ?? 0, left = q.slot(0)?.count ?? 0
  assert(done >= 1 && done + left === 8, `8 iron were in the furnace, now ${left} raw and ${done} ingots`)
  await q.inSlot(2, 'iron_ingot', done + 1, 12000, 'the furnace goes on')
  return 'player, blocks, chest, furnace, time and rules'
}

async function restart_mobs (s) {
  const p = await s.join('Shepherd'), o = await s.floor(24, 8)
  await s.bring(p, o)
  const cow = await s.summon(p, 'cow', plus(o, 2, 0, 1), '{NoAI:1b,Health:7f,CustomName:"Berta"}')
  await s.give(p, 'diamond', 2); await p.hold('diamond'); p.look(180, 0); await sleep(200); p.drop(true)
  await until(() => p.lying('diamond').length, 2000, 'nothing was thrown')
  await p.leave(); await s.server.stop(); await s.server.start({}, { keep: true })
  const q = await s.join('Shepherd')
  const again = await until(() => q.near('cow')[0], 4000, 'the cow is gone after a restart')
  same('her uuid', again.uuid, cow.uuid); near('her health', again.data[9], 7); same('her name', again.data[2], 'Berta')
  near('her place', again.x, cow.x, 0.01)
  await until(() => q.lying('diamond')[0]?.data[8].count === 2 || q.count('diamond') === 2, 3000, 'the thrown diamonds are gone after a restart')
  return 'cow and thrown diamonds'
}

export default [
  { name: 'rejoin', about: 'leave and join: place, look, inventory', run: rejoin, off: ['container_set_content'] },
  { name: 'rejoin_hurt', about: 'leave and join: health and experience', run: rejoin_hurt, off: ['set_experience'] },
  { name: 'restart', about: 'stop and start the server: player, chest, furnace, time', run: restart, limit: 100, off: ['container_set_content'] },
  { name: 'restart_mobs', about: 'stop and start the server: a cow and things on the ground', run: restart_mobs, off: ['add_entity'] }
]
