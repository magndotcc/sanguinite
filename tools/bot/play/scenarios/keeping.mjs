// What is still there after leaving, and after the server was stopped and started again.
import { assert, same, near, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { stateOf } from '../ids.mjs'

const NORTH = 2 // the side of a block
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

const held = (e, name) => Object.values(e.data).find(v => v?.name === name)

async function restart_things (s) {
  const p = await s.join('Collector'), o = await s.floor(24, 8)
  await s.bring(p, o)
  const wall = plus(o, 0, 1, 3), rail = plus(o, 2, 0, 0)
  await s.set(wall, 'stone'); await s.set(rail, 'rail'); await p.sees(wall, 'stone'); await p.sees(rail, 'rail')
  await s.give(p, 'item_frame'); await s.give(p, 'diamond'); await s.give(p, 'chest_minecart'); await s.give(p, 'bread', 9)
  await p.hold('item_frame'); await p.use(wall, NORTH)
  const frame = await s.sign('placing item frames', () => p.near('item_frame', 8)[0], 2500, 'no frame hangs on the wall')
  await p.hold('diamond'); p.interact(frame)
  await until(() => held(frame, 'diamond'), 2000, 'the diamond is not shown in the frame')
  await p.has('diamond', 0)
  await p.hold('chest_minecart'); await p.use(rail)
  const cart = await s.sign('placing minecarts', () => p.near('chest_minecart', 8)[0], 2500, 'no minecart on the rail')
  await p.empty(); p.interact(cart)
  await s.sign('opening chest minecarts', () => p.window, 2500, 'a click on the minecart opens nothing')
  await p.opened('generic_9x3'); await p.put('bread', 7, 5); await p.inSlot(7, 'bread', 5); await p.shut()
  await p.leave(); await s.server.stop(); await s.server.start({}, { keep: true })
  const q = await s.join('Collector')
  const frames = await until(() => { const all = q.near('item_frame', 12); return all.length && all }, 4000, 'the frame is gone after a restart')
  same('frames on the wall', frames.length, 1); same('its uuid', frames[0].uuid, frame.uuid)
  await until(() => held(frames[0], 'diamond'), 2000, 'the frame has lost its diamond')
  const carts = await until(() => { const all = q.near('chest_minecart', 12); return all.length && all }, 4000, 'the minecart is gone after a restart')
  same('minecarts', carts.length, 1); same('its uuid', carts[0].uuid, cart.uuid)
  await q.has('bread', 4)
  await q.empty(); q.interact(carts[0])
  await until(() => q.window, 2500, 'the minecart opens no more')
  await q.opened('generic_9x3'); await q.inSlot(7, 'bread', 5, 2000, 'the bread in the minecart')
  return 'a diamond in its frame, five bread in the minecart'
}

async function restart_twice (s) {
  const p = await s.join('Counter'), o = await s.floor(24, 8)
  await s.bring(p, o)
  const kinds = [['cow', '{NoAI:1b}'], ['pig', '{NoAI:1b,CustomName:"Rosa"}'], ['husk', '{NoAI:1b,PersistenceRequired:1b}'], ['villager', '{NoAI:1b}'], ['armor_stand', ''], ['oak_boat', '{Passengers:[{id:"minecraft:sheep",NoAI:1b}]}']]
  for (const [i, [type, nbt]] of kinds.entries()) await s.summon(p, type, plus(o, i % 3 * 2 - 2, 0, i < 3 ? 3 : -3), nbt)
  const all = q => [...q.entities.values()].filter(e => e.type === 'sheep' || kinds.some(([type]) => type === e.type)).map(e => `${e.type} ${e.uuid}`).sort().join(', ')
  await until(() => p.near('sheep').length, 2000, 'nobody sits in the boat')
  const had = all(p)
  same('mobs and things to keep', had.split(', ').length, 7)
  let last = p
  for (const round of ['the first', 'the second']) {
    await last.leave(); await s.server.stop(); await s.server.start({}, { keep: true })
    const q = last = await s.join('Counter')
    await until(() => all(q).split(', ').length >= 7, 4000, () => `after ${round} restart there is only ${all(q)}`)
    await sleep(500)
    assert(all(q) === had, `after ${round} restart: had ${had}; has ${all(q)}`)
    const boat = q.near('oak_boat')[0]
    await until(() => boat.riders.includes(q.near('sheep')[0].id), 2000, `after ${round} restart the sheep does not sit in its boat`)
  }
  return 'seven with their uuids, twice'
}

/// Mobs that fly over chunk borders while chunks come and go, and the server stops in the middle of it. Each stays one.
async function borders (s) {
  let p = await s.join('Ranger')
  const many = 60, places = [[8, 8], [104, 8], [56, 72], [8, 104], [152, 56]]
  const there = async ([x, z]) => { await s.must(`tp Ranger ${x + 0.5} -40 ${z + 0.5}`); await until(() => Math.hypot(p.at.x - x, p.at.z - z) < 30, 3000, 'setting up: not teleported') }
  await s.must('gamemode spectator Ranger')
  const counted = async () => Number(/count: (\d+)/i.exec((await s.server.run('execute if entity @e[type=bat]')).text)?.[1] ?? 0)
  const square = ['-72 -72 55 55', '56 -72 183 55', '-72 56 55 183', '56 56 183 183']
  const load = async () => { for (const part of square) await s.must(`forceload add ${part}`) }
  await load()
  for (let i = 0; i < many; i++) {
    const at = `${i % 10 * 16 - 8} ${-52 + i % 3} ${Math.floor(i / 10) * 32 - 40}`
    await until(async () => !/not loaded/.test((await s.server.run(`summon bat ${at} {PersistenceRequired:1b}`)).text), 10000, `setting up: no bat at ${at}`)
  }
  same('bats', await counted(), many)
  let rounds = 0
  for (; rounds < 4; rounds++) {
    await s.must('forceload remove all')
    // Never at the same moment of a chunk's coming and going.
    for (let k = 0; k < 6; k++) { await there(places[(rounds + k) % places.length]); await sleep(250 + (rounds * 6 + k) * 37 % 700) }
    if (rounds % 2) await p.leave()
    await s.server.stop(); const said = s.server.log
    await s.server.start({}, { keep: true })
    await load()
    let had = -1; await until(async () => { const n = await counted(), still = n === had && n >= many; had = n; return still }, 8000, () => `after restart ${rounds + 1} there are ${had} of ${many} bats`)
    await sleep(500)
    const twice = `${said}\n${s.server.log}`.split('\n').filter(l => /already exists/.test(l))
    assert(!twice.length, `after restart ${rounds + 1} ${twice.length} are saved twice: ${twice[0]}`)
    same(`bats after restart ${rounds + 1}`, await counted(), many)
    p = await s.join('Ranger')
  }
  return `${many} bats, ${rounds} restarts`
}

export default [
  { name: 'rejoin', about: 'leave and join: place, look, inventory', run: rejoin, off: ['container_set_content'] },
  { name: 'rejoin_hurt', about: 'leave and join: health and experience', run: rejoin_hurt, off: ['set_experience'] },
  { name: 'restart', about: 'stop and start the server: player, chest, furnace, time', run: restart, limit: 100, off: ['container_set_content'] },
  { name: 'restart_mobs', about: 'stop and start the server: a cow and things on the ground', run: restart_mobs, off: ['add_entity'] },
  { name: 'restart_things', about: 'stop and start: an item frame and a chest minecart keep what is in them', run: restart_things, limit: 90, off: ['set_entity_data'] },
  { name: 'borders', about: 'sixty bats over chunk borders, chunks come and go, four restarts: nobody is lost or double', run: borders, limit: 150, off: ['player_position'] },
  { name: 'restart_twice', about: 'stop and start twice: mobs keep their uuids, and none is there double', run: restart_twice, limit: 90, off: ['add_entity'] }
]
