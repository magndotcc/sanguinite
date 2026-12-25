// Farming, buckets and water, boats, and the nether portal.
import { assert, same, until, sleep, plus, text } from '../stage.mjs'
import { UP, WEST, EAST } from '../player.mjs'
import { blockName, propsOf, stateOf, isAir } from '../ids.mjs'
import { collect } from './gathering.mjs'

async function farm (s) {
  const p = await s.join(), o = await s.floor(8, 8, { block: 'dirt' })
  await s.bring(p, o)
  const soil = plus(o, 2, -1, 0), crop = plus(o, 2, 0, 0)
  await s.give(p, 'wooden_hoe'); await s.give(p, 'wheat_seeds', 1); await s.give(p, 'bone_meal', 10); await s.give(p, 'wheat', 2)
  await p.hold('wooden_hoe'); await p.use(soil, UP)
  await p.sees(soil, 'farmland', 3000, 'a hoe makes farmland of dirt')
  await until(() => p.stackOf('wooden_hoe').parts.damage === 1, 2000, 'tilling does not wear the hoe')
  await p.hold('wheat_seeds'); await p.use(soil, UP)
  await p.sees(crop, stateOf('wheat', { age: 0 }), 3000)
  await p.has('wheat_seeds', 0)
  await p.hold('bone_meal')
  let age = 0, meals = 0
  while (age < 7) {
    await p.use(crop, UP); meals++
    const { state } = await p.sees(crop, x => blockName(x) === 'wheat' && propsOf(x).age > age, 2000, `bone meal grows wheat of age ${age}`)
    const now = Number(propsOf(state).age)
    assert(now - age >= 2 && now - age <= 5 || now === 7, `a bone meal grows wheat by 2 to 5, here from ${age} to ${now}`)
    age = now
  }
  await p.has('bone_meal', 10 - meals)
  await p.empty(); await p.dig(crop, 0)
  await p.sees(crop, 'air', 2000, 'ripe wheat is harvested at once')
  await collect(p, 'wheat', crop); await p.has('wheat', 3)
  await collect(p, 'wheat_seeds', crop).catch(() => {}) // the walk for the wheat may have taken them already
  await sleep(500)
  assert(p.count('wheat_seeds') >= 1 && p.count('wheat_seeds') <= 4, `ripe wheat gives 1 to 4 seeds, here ${p.count('wheat_seeds')}`)
  await s.set(plus(o, 0, 0, 2), 'crafting_table'); await p.sees(plus(o, 0, 0, 2), 'crafting_table')
  await p.walk(o.x + 0.5, o.z + 0.5)
  await p.open(plus(o, 0, 0, 2), 'crafting')
  for (const slot of [4, 5, 6]) await p.put('wheat', slot)
  await p.inSlot(0, 'bread', 1); await p.shift(0); await p.has('bread', 1)
  return `ripe after ${meals} bone meals, ${p.count('wheat_seeds')} seeds, a bread`
}

async function water (s) {
  const p = await s.join(), o = await s.floor(8, 8, { wide: 10 })
  await s.bring(p, o)
  const spring = plus(o, 2, 0, 0)
  await s.set(plus(o, 2, -1, 0), 'water'); await p.sees(plus(o, 2, -1, 0), 'water')
  await s.give(p, 'bucket'); await p.hold('bucket')
  await p.useItem({ x: spring.x + 0.5, y: spring.y - 0.3, z: spring.z + 0.5 })
  await s.sign('buckets', () => p.count('water_bucket') === 1, 2500, 'an empty bucket takes no water')
  await p.has('bucket', 0)
  await p.sees(plus(o, 2, -1, 0), 'air', 2000, 'the water is in the bucket')
  await s.set(plus(o, 2, -1, 0), 'stone'); await p.sees(plus(o, 2, -1, 0), 'stone')
  p.held_still = true // the water would push them
  // The world stands still and goes on tick by tick, so that a busy machine does not blur the count.
  await s.must('tick freeze')
  const step = async n => { const to = await s.server.tick() + n; await s.must(`tick step ${n}`); await until(async () => await s.server.tick() === to, 5000, `the world does not go on by ${n} ticks`); await sleep(150) }
  await p.useItem({ x: spring.x + 0.5, y: spring.y, z: spring.z + 0.5 })
  await p.sees(spring, stateOf('water', { level: 0 }), 2000, 'the bucket is emptied')
  await p.has('bucket', 1); await p.has('water_bucket', 0)
  for (let n = 1; n <= 7; n++) {
    await step(4); assert(isAir(p.block(plus(spring, 0, 0, n))), `water needs 5 ticks for a block, but block ${n} is wet after ${n * 5 - 1}`)
    await step(1); await p.sees(plus(spring, 0, 0, n), stateOf('water', { level: n }), 2000, `water runs ${n} blocks in ${n * 5} ticks`)
  }
  await step(10); await s.must('tick unfreeze')
  assert(isAir(p.block(plus(spring, 0, 0, 8))), 'water runs further than 7 blocks')
  // Two springs make a third between them.
  await s.set(plus(spring, 0, 0, 2), 'water')
  await p.sees(plus(spring, 0, 0, 1), stateOf('water', { level: 0 }), 3000, 'a new spring between two')
  await p.hold('bucket'); await p.useItem({ x: spring.x + 0.5, y: spring.y + 0.5, z: spring.z + 0.5 })
  await p.has('water_bucket', 1, 3000, 'the spring is taken up again')
  return 'seven blocks in exactly 35 ticks'
}

async function boat (s) {
  const p = await s.join(), q = await s.join(), o = await s.floor(8, 8, { wide: 10 })
  await s.untilRuns(`fill ${o.x + 1} ${o.y - 1} ${o.z - 4} ${o.x + 9} ${o.y - 1} ${o.z + 4} water`)
  await s.bring(p, o); await s.bring(q, plus(o, -2, 0, 3))
  await s.give(p, 'oak_boat'); await p.hold('oak_boat')
  await p.useItem({ x: o.x + 3, y: o.y - 0.2, z: o.z + 0.5 })
  const b = await s.sign('placing boats', () => q.near('oak_boat', 12)[0], 2500, 'no boat on the water')
  await p.has('oak_boat', 0)
  p.interact(p.entities.get(b.id))
  await s.sign('riding boats', () => p.riding === b.id, 2500, 'a click on the boat does not seat the player')
  await until(() => q.entities.get(b.id)?.riders.includes(p.id), 2000, 'the other player does not see them in the boat')
  const from = b.x
  p.look(-90, 0); p.input = 1
  await sleep(1200)
  p.input = 0
  await until(() => b.x - from > 2, 2000, () => `the boat went ${(b.x - from).toFixed(2)} blocks for the other player, not about 4`)
  p.input = 32
  await until(() => p.riding === null, 3000, 'sneaking does not leave the boat')
  p.input = 0
  await until(() => q.entities.get(b.id)?.riders.length === 0, 2000, 'the other player still sees them in the boat')
  return `rowed ${(b.x - from).toFixed(1)} blocks`
}

async function through (s, p, into) {
  const moves = p.moves, mark = p.mark(), began = await s.server.tick()
  p.held_still = true
  await s.sign('nether portals', () => p.packets.slice(mark).some(x => x.name === 'respawn'), 15000, 'in the portal for 15 s, and nothing happens')
  const took = await s.server.tick() - began
  same('the dimension behind the portal', p.dimension, into)
  await until(() => p.moves > moves && p.block(p.feet()) !== undefined, 20000, `no chunks in ${into}`)
  p.held_still = false
  await sleep(400)
  assert([p.feet(), plus(p.feet(), 0, 0, 1), plus(p.feet(), 1, 0, 0), plus(p.feet(), -1, 0, 0), plus(p.feet(), 0, 0, -1)].some(at => p.blockName(at) === 'nether_portal'), `came out at ${text(p.feet())}, where there is no portal but ${p.blockName(p.feet())}`)
  return took
}

async function portal (s) {
  const p = await s.join(), o = await s.floor(8, 8, { y: 180 })
  await s.bring(p, o)
  await s.give(p, 'obsidian', 14); await s.give(p, 'flint_and_steel')
  const z = 2
  for (const x of [-1, 0, 1, 2]) await p.place(plus(o, x, -1, z), UP, 'obsidian')
  for (const x of [-1, 2]) for (let y = 0; y < 4; y++) await p.place(plus(o, x, y, z), UP, 'obsidian')
  await p.place(plus(o, -1, 4, z), EAST, 'obsidian'); await p.place(plus(o, 2, 4, z), WEST, 'obsidian')
  await p.hold('flint_and_steel'); await p.use(plus(o, 0, 0, z), UP)
  for (const x of [0, 1]) for (const y of [1, 2, 3]) await p.sees(plus(o, x, y, z), stateOf('nether_portal', { axis: 'x' }), 3000, 'the portal is lit')
  await until(() => p.stackOf('flint_and_steel').parts.damage === 1, 2000, 'lighting does not wear the flint and steel')
  await s.set(plus(o, 0, 0, z - 1), 'stone') // a step up to the frame
  await p.sees(plus(o, 0, 0, z - 1), 'stone')
  await s.bring(p, plus(o, 0, 1, z - 1))
  await p.walk(o.x + 0.5, o.z + z + 0.5)
  const there = await through(s, p, 'minecraft:the_nether')
  assert(there >= 76 && there <= 110, `a portal takes 80 ticks, here ${there}`)
  assert(Math.abs(p.at.x - o.x / 8) < 20 && Math.abs(p.at.z - o.z / 8) < 20, `in the nether at ${text(p.feet())}, an eighth of ${text(o)} is far from it`)
  // Out of it and in again: whoever stays in a portal stays where they are.
  const { x, z: back } = p.at, step = [[0, 1], [0, -1], [1, 0], [-1, 0]].find(([dx, dz]) => { const at = plus(p.feet(), dx * 1, 0, dz * 1); return isAir(p.block(at)) && !isAir(p.block(plus(at, 0, -1, 0))) })
  assert(step, `no place to stand beside the portal at ${text(p.feet())}`)
  await p.walk(x + step[0], back + step[1]); await sleep(900); await p.walk(x, back)
  await through(s, p, 'minecraft:overworld')
  assert(Math.hypot(p.at.x - o.x - 1, p.at.z - o.z - z - 0.5) < 3 && Math.abs(p.at.y - o.y - 1) < 2, `back at ${text(p.feet())}, not at the portal at ${text(plus(o, 0, 1, z))}`)
  return `through after ${there} ticks and back`
}

export default [
  { name: 'farm', about: 'till, sow, bone meal, harvest, bread', run: farm, off: ['block_update', 'section_blocks_update'] },
  { name: 'water', about: 'a bucket of water, how it runs, springs', run: water, off: ['block_update', 'section_blocks_update'] },
  { name: 'boat', about: 'place a boat, row and leave it, seen by another', run: boat, off: ['set_passengers'] },
  { name: 'portal', about: 'build and light a nether portal, go through and return', run: portal, props: { 'level-type': 'minecraft\\:normal' }, limit: 120, off: ['respawn'] }
]
