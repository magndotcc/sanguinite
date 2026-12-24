// Longer ways, played through as people do, with what the game says about them afterwards.
import { assert, same, near, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { propsOf, stateOf } from '../ids.mjs'
import { collect } from './gathering.mjs'

const EAST = -90

/// On foot, by boat and by rail; the statistics have to say the same as the way did, also after a restart.
async function journey (s) {
  const o = await s.floor(8, 8, { wide: 26 }), p = await s.join('Traveller'), q = await s.join('Signalman')
  await s.must('gamerule fall_damage false')
  // Water for the boat in the north, a line in the south: a powered rail before a block, 14 rails, a block.
  await s.untilRuns(`fill ${o.x + 1} ${o.y - 1} ${o.z - 6} ${o.x + 22} ${o.y - 1} ${o.z - 2} water`)
  const start = plus(o, 0, 0, 6), lever = plus(start, 0, 0, 1)
  await s.set(plus(start, -1, 0, 0), 'stone'); await s.set(start, 'powered_rail[shape=east_west]')
  await s.untilRuns(`fill ${start.x + 1} ${o.y} ${start.z} ${start.x + 14} ${o.y} ${start.z} rail[shape=east_west]`)
  await s.set(plus(start, 15, 0, 0), 'stone'); await s.set(lever, 'lever[face=floor,facing=north]')
  await s.bring(p, plus(o, -8, 0, 0)); await s.bring(q, plus(lever, 0, 0, 1))
  const first = await p.stats()
  same('jumps at first', first('custom:jump'), 0); same('ways by boat at first', first('custom:boat_one_cm'), 0)

  // On foot: vanilla counts each tick's way in whole centimetres.
  await p.walk(o.x + 0.5, o.z + 0.5); await p.settle()
  let now = await p.stats()
  near('centimetres on foot', now('custom:walk_one_cm'), 800, 40)
  for (let k = 0; k < 3; k++) { p.jump(); await until(() => !p.ground, 1000, 'no jump'); await p.settle() }
  now = await p.stats(); same('jumps', now('custom:jump'), 3)

  // By boat.
  await p.walk(o.x + 0.4, o.z - 3.5)
  await s.give(p, 'oak_boat'); await p.hold('oak_boat')
  await p.useItem({ x: o.x + 2.5, y: o.y - 0.2, z: o.z - 3.5 })
  const boat = await until(() => p.near('oak_boat', 12)[0], 2500, 'no boat on the water')
  // It bobs up first: whoever sits down before it lies still is carried those centimetres.
  let lay = boat.y, calm = 0
  await until(() => { calm = boat.y === lay ? calm + 1 : 0; lay = boat.y; return calm > 40 }, 6000, 'the boat never lies still')
  p.interact(boat); await until(() => p.riding === boat.id, 2500, 'a click on the boat does not seat the player'); await sleep(300)
  now = await p.stats(); same('centimetres by boat after getting on', now('custom:boat_one_cm'), 0)
  const on = now('custom:walk_one_cm'), from = p.boat.x
  p.look(EAST, 0); p.boat.yaw = EAST; p.input = 1
  await until(() => p.boat.x - from >= 12, 8000, 'the boat does not go on'); p.input = 0; await sleep(300)
  const rowed = Math.round((p.boat.x - from) * 100)
  now = await p.stats()
  near('centimetres by boat', now('custom:boat_one_cm'), rowed, 2)
  same('centimetres on foot after rowing', now('custom:walk_one_cm'), on)
  p.input = 32; await until(() => p.riding === null, 3000, 'sneaking does not leave the boat'); p.input = 0
  await s.bring(p, plus(start, 0, 0, -1))

  // By rail: the line's switch is somebody else's work.
  await s.give(p, 'minecart'); await p.hold('minecart'); await p.use(start, UP)
  const cart = await until(() => p.near('minecart', 8)[0], 2500, 'no minecart on the rail')
  await p.empty(); p.interact(cart); await until(() => p.riding === cart.id, 2500, 'a click on the minecart does not seat the player'); await sleep(300)
  now = await p.stats(); same('centimetres by rail before leaving', now('custom:minecart_one_cm'), 0)
  const at = cart.x
  await q.empty(); await q.use(lever, UP)
  await until(() => cart.x - at > 1, 5000, () => `the powered rail does not start the cart: it is at ${cart.x}, was at ${at}`)
  let last = cart.x, still = 0
  await until(() => { still = cart.x === last ? still + 1 : 0; last = cart.x; return still > 40 }, 30000, 'the cart does not stop at the end of the line')
  assert(cart.x - at > 13.5, `the cart stops after ${(cart.x - at).toFixed(2)} blocks`)
  await sleep(300); now = await p.stats()
  // Whole centimetres a tick again, some 60 to 120 of them.
  near('centimetres by rail', now('custom:minecart_one_cm'), Math.round((cart.x - at) * 100), 60)
  p.input = 32; await until(() => p.riding === null, 3000, 'sneaking does not leave the minecart'); p.input = 0; await p.settle()

  // Nothing of it may be lost, and leaving is counted too.
  now = await p.stats()
  const want = ['boat_one_cm', 'minecart_one_cm', 'walk_one_cm', 'jump'].map(n => [n, now(`custom:${n}`)])
  same('boats used', now('used:oak_boat'), 1); same('minecarts used', now('used:minecart'), 1); same('leaving so far', now('custom:leave_game'), 0)
  // The first answer after joining has all of them: `PlayerList.placeNewPlayer`, `markAllDirty`.
  await p.leave(); let again = await s.join('Traveller'), then = await again.stats()
  for (const [n, count] of want) same(`${n} after joining again`, then(`custom:${n}`), count)
  same('leaving after joining again', then('custom:leave_game'), 1)
  await again.leave(); await q.leave(); await s.server.stop(); await s.server.start({}, { keep: true })
  again = await s.join('Traveller'); then = await again.stats()
  for (const [n, count] of want) same(`${n} after a restart`, then(`custom:${n}`), count)
  same('leaving after a restart', then('custom:leave_game'), 2)
  return want.map(([n, count]) => `${n} ${count}`).join(', ')
}

const BABY = 16

/// Cows bred and milked, a sheep shorn, honey made by a bee and taken without anger.
async function ranch (s) {
  const p = await s.join('Rancher'), o = await s.floor(8, 8, { block: 'grass_block', wide: 9 })
  await s.untilRuns(`fill ${o.x - 9} ${o.y} ${o.z - 9} ${o.x + 9} ${o.y + 1} ${o.z + 9} oak_fence outline`).catch(() => {})
  await s.untilRuns(`fill ${o.x - 8} ${o.y} ${o.z - 8} ${o.x + 8} ${o.y + 1} ${o.z + 8} air`)
  await s.bring(p, o)
  for (const [name, n] of [['wheat', 4], ['shears', 1], ['bucket', 2], ['glass_bottle', 1]]) await s.give(p, name, n)

  // Two cows next to each other: `Animal.finalizeSpawnChildFromBreeding`.
  const a = await s.summon(p, 'cow', plus(o, 2, 0, 1)), b = await s.summon(p, 'cow', plus(o, 2, 0, 3))
  await p.hold('wheat'); p.interact(a); await p.has('wheat', 3, 2000, 'a cow eats')
  p.interact(b); await p.has('wheat', 2, 2000, 'the other cow eats')
  const calf = await s.sign('breeding', () => p.near('cow', 24).find(e => e.id !== a.id && e.id !== b.id), 12000, 'two fed cows have no calf')
  await until(() => calf.data[BABY] === true, 1000, () => `the calf is no baby: ${JSON.stringify(calf.data)}`)
  // Their parents have a pause of 6000 ticks, and do not eat in it.
  p.interact(a); await sleep(400); same('wheat after offering more', p.count('wheat'), 2)
  // `Animal.mobInteract` of a calf: a tenth of its time less, and the wheat is gone.
  p.interact(calf); await p.has('wheat', 1, 2000, 'the calf eats')
  await p.hold('bucket'); p.interact(calf); await sleep(400); same('milk of a calf', p.count('milk_bucket'), 0)
  p.interact(a); await p.has('milk_bucket', 1, 2000, 'a cow gives milk'); same('buckets left', p.count('bucket'), 1)
  let now = await p.stats(); same('animals bred', now('custom:animals_bred'), 1)

  const sheep = await s.summon(p, 'sheep', plus(o, -2, 0, 1), '{Color:0b,NoAI:1b}')
  await p.hold('shears'); p.interact(sheep)
  await s.sign('shearing', () => Object.values(sheep.data).includes(16), 2000, 'the sheep keeps its wool')
  await until(() => p.stackOf('shears').parts.damage === 1, 2000, 'shearing does not wear the shears')
  await collect(p, 'white_wool', plus(o, -2, 0, 1)); const wool = p.count('white_wool')
  assert(wool >= 1 && wool <= 3, `a sheep gives 1 to 3 wool, here ${wool}`)
  p.interact(sheep); await sleep(400); same('wear after shearing a bare sheep', p.stackOf('shears').parts.damage, 1)

  // `BeehiveBlock.useItemOn` over a campfire: three combs or a bottle, the honey is gone, nobody is angry.
  const hive = plus(o, 0, 0, -4), full = 'beehive[honey_level=5,facing=south]'
  // It looks south: a bee does not come out where the front is blocked. The fire is in the ground. Closed on three sides, so that what it gives falls out in front.
  for (const [x, z] of [[-1, 0], [1, 0], [0, -1]]) for (const y of [0, 1]) await s.set(plus(hive, x, y, z), 'glass')
  await s.set(plus(hive, 0, 1, 0), 'glass')
  await s.set(plus(hive, 0, -1, 0), 'campfire[lit=true]'); await s.set(hive, full); await p.sees(hive, stateOf('beehive', { honey_level: 5, facing: 'south' }))
  await p.walk(o.x + 0.5, o.z - 1.5)
  await p.hold('shears'); await p.use(hive, 3)
  await s.sign('taking honey', () => propsOf(p.block(hive)).honey_level === '0', 2500, 'shears take no comb')
  await collect(p, 'honeycomb', plus(hive, 0, 0, 1)); await p.has('honeycomb', 3)
  await until(() => p.stackOf('shears').parts.damage === 2, 2000, 'the hive does not wear the shears')
  await p.walk(o.x + 0.5, o.z - 1.5)
  await s.set(hive, full); await p.sees(hive, stateOf('beehive', { honey_level: 5, facing: 'south' }))
  await p.hold('glass_bottle'); await p.use(hive, 3); await p.has('honey_bottle', 1, 2500, 'a bottle of honey')
  await p.sees(hive, stateOf('beehive', { honey_level: 0, facing: 'south' }))
  await p.hold('honey_bottle'); await p.useItem(); await p.has('glass_bottle', 1, 4000, 'the honey is drunk, the bottle stays')
  now = await p.stats(); same('honey drunk', now('used:honey_bottle'), 1)

  // A bee's own work: at least 400 ticks at a flower, 2400 in the hive, one step of honey.
  await s.set(plus(hive, 0, -1, 0), 'oak_planks'); await s.set(plus(o, 3, 0, -5), 'dandelion')
  // It lives there: one without a home may fly away before it looks for any.
  await s.must(`setblock ${hive.x} ${hive.y} ${hive.z} beehive[facing=south]{bees:[{entity_data:{id:"minecraft:bee"},ticks_in_hive:0,min_ticks_in_hive:1}]}`)
  const began = await s.server.tick()
  await s.sign('bees in hives', () => p.near('bee', 32)[0], 8000, 'no bee comes out of its hive')
  const trail = []
  for (let k = 0; k < 24 && propsOf(p.block(hive)).honey_level === '0'; k++) {
    // The time from before it: a quick server is through before anybody can ask.
    const till = await s.server.tick() + 495; await s.must('tick sprint 500')
    await until(async () => (await s.server.tick()) >= till, 15000, 'the ticks do not come')
    const seen = p.near('bee', 64)[0]
    trail.push(seen ? `${(seen.x - o.x).toFixed(0)},${(seen.y - o.y).toFixed(0)},${(seen.z - o.z).toFixed(0)}${Object.values(seen.data).includes(8) ? ' with nectar' : ''}` : 'unseen')
  }
  const took = await s.server.tick() - began
  const level = Number(propsOf(p.block(hive)).honey_level)
  assert(level >= 1 && level <= 2, `after ${took} ticks the hive has honey ${level}; the bee every 500: ${trail.join('; ')}; the hive says ${(await s.server.run(`data get block ${hive.x} ${hive.y} ${hive.z}`)).text.slice(0, 400)}`)
  assert(took >= 2800, `honey after ${took} ticks, vanilla needs 2800 at least`)
  await until(() => p.near('bee', 32).length === 1, 4000, 'the bee does not come out again')
  return `a calf, milk, ${wool} wool, honey after ${took} ticks`
}

/// Off a tower with an elytra and two rockets, and down again unhurt.
async function flight (s) {
  const p = await s.join('Icarus'), q = await s.join(), o = await s.floor(8, 8), up = plus(o, 0, 70, 0)
  await s.untilRuns(`fill ${up.x - 2} ${up.y - 1} ${up.z - 2} ${up.x + 2} ${up.y - 1} ${up.z + 2} stone`)
  await s.bring(q, plus(o, 0, 0, 2)); await s.bring(p, plus(up, 1, 0, 0))
  await s.give(p, 'elytra'); await p.hold('elytra'); await p.useItem()
  await until(() => p.cells[38]?.name === 'elytra', 2000, 'a click with an elytra does not put it on')
  await s.give(p, 'firework_rocket', 3); await p.hold('firework_rocket')
  p.look(EAST, 0); p.goal = { x: up.x + 5.5, z: up.z + 0.5 }
  await until(() => !p.ground && p.speed < -0.2, 5000, 'setting up: does not step off the tower'); p.goal = null
  const corrected = p.moves, from = { ...p.at }, began = await s.server.tick()
  let way = 0, fastest = 0, last = { ...p.at }, seen = q.entities.get(p.id)
  p.gliding = { x: 0.2, y: p.speed, z: 0 }; p.act(6)
  const watch = setInterval(() => { const d = Math.hypot(p.at.x - last.x, p.at.y - last.y, p.at.z - last.z); way += d; last = { ...p.at } }, 5)
  let push = 0
  const timer = setInterval(() => { if (p.gliding) fastest = Math.max(fastest, Math.hypot(p.gliding.x, p.gliding.y, p.gliding.z)) }, 20)
  try {
    await s.sign('gliding', () => seen && (seen.data[0] & 128) !== 0, 2000, 'the onlooker does not see them glide')
    await until(() => seen.data[6] === 1, 1000, () => `the pose of who glides is ${seen.data[6]}, not 1`)
    for (; push < 2; push++) {
      await p.useItem(); await p.has('firework_rocket', 2 - push, 2000, 'a rocket is used up')
      await until(() => p.near('firework_rocket', 16).length, 1500, 'the rocket does not fly along')
      await until(() => !p.near('firework_rocket', 32).length, 3000, 'the rocket never burns out'); await sleep(400)
    }
    p.look(EAST, 12)
    await until(() => !p.gliding, 60000, () => `still in the air at ${JSON.stringify(p.at)}`)
  } finally { clearInterval(watch); clearInterval(timer) }
  const ticks = await s.server.tick() - began
  await p.settle(); await sleep(300)
  same('corrections of the way by the server', p.moves - corrected, 0)
  assert(fastest > 1.4, `with rockets it goes ${fastest.toFixed(2)} blocks a tick, vanilla at least 1.4`)
  const far = p.at.x - from.x; assert(far > 100, `only ${far.toFixed(0)} blocks far`)
  same('health after landing', p.health.health, 20)
  const now = await p.stats(), flown = now('custom:aviate_one_cm')
  near('centimetres in the air', flown, Math.round(way * 100), way * 3)
  same('rockets used', now('used:firework_rocket'), 2)
  // One each twenty ticks in the air.
  near('the wear of the elytra', p.cells[38].parts.damage ?? 0, ticks / 20, 2)
  return `${far.toFixed(0)} blocks in ${ticks} ticks, ${fastest.toFixed(2)} a tick at most`
}

export default [
  { name: 'journey', about: 'on foot, by boat and by powered rail: the statistics say the same as the way, also after a restart', run: journey, limit: 120, off: ['award_stats'] },
  { name: 'flight', about: 'off a tower with an elytra and two rockets', run: flight, limit: 120, off: ['set_entity_data'] },
  { name: 'ranch', about: 'breed and milk cows, shear a sheep, take honey, and a bee that makes some', run: ranch, limit: 150, off: ['set_entity_data'] }
]
