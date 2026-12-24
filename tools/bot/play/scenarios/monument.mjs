// An ocean monument: its elder guardians, their curse and their beam, what one leaves, and the sponge.
import { assert, same, until, sleep, plus, text } from '../stage.mjs'
import { UP } from '../player.mjs'
import { effect } from '../ids.mjs'

const WET = /^(water|kelp|kelp_plant|seagrass|tall_seagrass|bubble_column)$/

async function monument (s) {
  const p = await s.join('Diver')
  await s.must('gamemode spectator Diver')
  const found = (await s.server.run('locate structure minecraft:monument')).text, at = /\[(-?\d+), [^,]*, (-?\d+)\]/.exec(found)
  assert(at, `no monument: ${found}`)
  const x = Number(at[1]), z = Number(at[2])
  await s.must(`tp Diver ${x + 0.5} 70 ${z + 0.5}`)
  await until(() => [-32, 0, 32].every(dx => [-32, 0, 32].every(dz => p.block({ x: x + dx, y: 50, z: z + dz }) !== undefined)), 60000, 'the sea there does not come')
  const has = {}
  for (let dx = -32; dx <= 32; dx++) for (let dz = -32; dz <= 32; dz++) for (let y = 36; y < 64; y++) { const n = p.blockName({ x: x + dx, y, z: z + dz }); if (/prismarine|sea_lantern|gold_block|sponge/.test(n)) has[n] = (has[n] ?? 0) + 1 }
  assert(has.prismarine > 500 && has.prismarine_bricks > 500 && has.sea_lantern > 10, `where the monument is said to be there are ${JSON.stringify(has)}`)
  // `MonumentCoreRoom`: two by two by two, inside dark prismarine.
  same('blocks of gold in the monument', has.gold_block, 8)
  const elders = await until(() => { const all = p.near('elder_guardian', 80); return all.length >= 3 && all }, 10000, () => `a monument has three elder guardians, here ${p.near('elder_guardian', 80).length}`)
  same('elder guardians', elders.length, 3)

  // `ElderGuardian.customServerAiStep`: every 1200 ticks, each at its own time, to whoever plays survival within 50 blocks.
  const wet = q => WET.test(p.blockName(q)), open = q => wet(q) && wet(plus(q, 0, 1, 0))
  /// A place in the water five or six blocks from the elder, with nothing between: a beam needs three.
  const before = e => {
    for (let dy = 0; dy <= 2; dy++) for (let dx = -6; dx <= 6; dx++) for (let dz = -6; dz <= 6; dz++) {
      const far = Math.hypot(dx, dz), q = { x: Math.floor(e.x) + dx, y: Math.floor(e.y) - dy + 1, z: Math.floor(e.z) + dz }
      if (far < 4.5 || far > 6.5 || !open(q)) continue
      const from = { x: q.x + 0.5, y: q.y + 1.6, z: q.z + 0.5 }, to = { x: e.x, y: e.y + 1, z: e.z }
      if (Array.from({ length: 25 }, (_, i) => i / 24).every(t => wet({ x: Math.floor(from.x + (to.x - from.x) * t), y: Math.floor(from.y + (to.y - from.y) * t), z: Math.floor(from.z + (to.z - from.z) * t) }))) return q
    }
    return null
  }
  await s.must('effect give Diver water_breathing infinite 0 true'); await s.must('effect give Diver night_vision infinite 0 true')
  await s.give(p, 'diamond_sword'); await p.hold('diamond_sword')
  const foe = await until(() => elders.find(before), 10000, 'no elder guardian has water around it')
  const spot = before(foe)
  await s.must(`tp Diver ${spot.x + 0.5} ${spot.y} ${spot.z + 0.5}`); await s.must('gamemode survival Diver')
  const full = p.health?.health ?? 20, told = p.healths.length
  same('health before', full, 20)
  await until(() => elders.some(e => e.data[17] === p.id), 15000, () => `no elder guardian aims at who swims before it: ${JSON.stringify(foe.data)}, ${text(p.feet())}`)
  const aimed = p.ticks
  await until(() => p.healths.slice(told).some(h => h.health < 20), 8000, 'the beam does not hurt')
  const beam = p.ticks - aimed
  await sleep(150)
  // Three by magic and, within the same tick, eight by the blow, of which only what is more than the three counts.
  same('health after the beam of an elder guardian', Math.min(...p.healths.slice(told).map(h => h.health)), 12)
  // 60 ticks from when it shows whom it aims at; the server counts them, the client's clock is about as fast.
  assert(beam >= 52 && beam <= 75, `the beam takes ${beam} ticks, vanilla 60`)
  await s.must('effect give Diver resistance infinite 10 true')

  if (!p.effects.has(effect('mining_fatigue'))) { await s.must('tick sprint 1200'); await until(() => p.effects.has(effect('mining_fatigue')), 20000, 'no curse within 1200 ticks') }
  const curse = p.effects.get(effect('mining_fatigue'))
  same('level of the curse', curse.level, 2); same('ticks of the curse', curse.ticks, 6000)
  assert(p.curses > 0, 'the elder guardian does not show itself')

  await s.must('effect give Diver strength infinite 40 true')
  const alive = () => p.near('elder_guardian', 80)
  const prey = alive()[0]
  await until(async () => {
    if (!p.entities.has(prey.id) || prey.data[9] <= 0) return true
    await s.server.run(`tp Diver ${prey.x.toFixed(2)} ${(prey.y + 0.2).toFixed(2)} ${prey.z.toFixed(2)}`); await sleep(100)
    await p.lookAt({ x: prey.x, y: prey.y + 1, z: prey.z }); p.hit(prey); await sleep(600)
    return false
  }, 20000, () => `the elder guardian does not die: health ${prey.data[9]}`)
  const sponge = await until(() => p.count('wet_sponge') || p.lying('wet_sponge', 16)[0], 5000, 'an elder guardian leaves a wet sponge')
  if (typeof sponge === 'object') await until(async () => { const e = p.lying('wet_sponge', 24)[0]; if (e) await s.server.run(`tp Diver ${e.x.toFixed(2)} ${e.y.toFixed(2)} ${e.z.toFixed(2)}`); await sleep(200); return p.count('wet_sponge') }, 10000, 'the wet sponge can not be taken')
  await p.has('wet_sponge', 1)
  let now = await p.stats(); same('elder guardians killed', now('killed:elder_guardian'), 1)
  await until(() => p.gone.has(prey.id), 3000, 'the dead elder guardian stays')
  same('elder guardians left', alive().length, 2)

  // On the roof, in the open sea: a furnace burns there too.
  const roof = (() => {
    for (let d = 0; d < 24; d++) for (let dx = -d; dx <= d; dx++) for (let dz = -d; dz <= d; dz++) for (let y = 62; y > 40; y--) {
      const q = { x: x + dx, y, z: z + dz }
      if (wet(q)) continue
      if (/prismarine/.test(p.blockName(q)) && y < 58 && [-1, 0, 1].every(a => [-1, 0, 1].every(b => /prismarine/.test(p.blockName(plus(q, a, 0, b))) && open(plus(q, a, 1, b))))) return plus(q, 0, 1, 0)
      break
    }
    return null
  })()
  assert(roof, 'the monument has no roof under water')
  await s.must(`tp Diver ${roof.x + 0.5} ${roof.y} ${roof.z + 0.5}`); await p.settle()
  await s.must('clear Diver diamond_sword'); await s.give(p, 'furnace'); await s.give(p, 'coal'); await s.give(p, 'bucket')
  const oven = plus(roof, 1, 0, 0)
  await p.place(plus(oven, 0, -1, 0), UP, 'furnace')
  await p.open(oven, 'furnace')
  await p.put('coal', 1); await p.put('wet_sponge', 0)
  await p.inSlot(1, null, 0, 3000, 'the coal burns')
  // `AbstractFurnaceBlockEntity.burn`: the water of the sponge goes into a bucket where the fuel lies.
  await p.put('bucket', 1); await p.inSlot(1, 'bucket', 1, 2000, 'a bucket in the place of the fuel')
  await s.must('tick sprint 180')
  await p.inSlot(2, 'sponge', 1, 12000, 'the sponge dries'); await p.inSlot(1, 'water_bucket', 1, 2000, 'its water fills the bucket')
  await p.shift(2); await p.has('sponge', 1); await p.shift(1); await p.has('water_bucket', 1); await p.shut()

  // Of a tall plant the other half goes too, and that is not counted: without plants the number is exact.
  for (const plant of ['tall_seagrass', 'seagrass', 'kelp_plant', 'kelp']) await s.server.run(`fill ${roof.x - 9} ${roof.y - 8} ${roof.z - 8} ${roof.x + 7} ${roof.y + 8} ${roof.z + 8} water replace ${plant}`)
  // Time stands still, so that the sea does not run back before it is counted.
  await s.must('tick freeze')
  const place = plus(roof, -1, 0, 0), sea = () => { const all = new Map(); for (let dx = -8; dx <= 8; dx++) for (let dy = -8; dy <= 8; dy++) for (let dz = -8; dz <= 8; dz++) all.set(`${dx} ${dy} ${dz}`, p.blockName(plus(place, dx, dy, dz))); return all }
  const was = sea(), changed = () => { const now = sea(); return [...was].filter(([k, n]) => n !== now.get(k)).map(([k, n]) => `${k}: ${n} to ${now.get(k)}`) }
  await p.hold('sponge'); await p.use(plus(place, 0, -1, 0), UP); await p.sees(place, 'wet_sponge', 3000, 'the sponge drinks'); await sleep(400)
  // The first water that goes wakes the sponge, which is still dry, a second time (`neighborChanged` runs at once, as no other
  // update is running). That one takes its 64 (`MAX_COUNT`) and is wet; the first then finds air all around. So 65, and its own place.
  const drunk = changed(); assert(drunk.length === 66, `vanilla's sponge takes 65 waters here and stands in the place of one, here changed ${drunk.length}: ${drunk.join(', ')}`)
  await s.must('tick unfreeze')
  await until(() => changed().length === 1, 20000, () => `the sea does not come back: ${changed().slice(0, 8).join(', ')}`)

  // `spawn_overrides`: nothing but guardians comes in the monument.
  await s.must('gamerule spawn_mobs true'); await s.must('tick sprint 1200')
  await until(() => p.near('guardian', 60).length, 25000, 'no guardian comes in 1200 ticks')
  const others = [...p.entities.values()].filter(e => /^(drowned|zombie|skeleton|creeper|spider|squid|glow_squid|axolotl)$/.test(e.type) && Math.abs(e.x - x) < 27 && Math.abs(e.z - z) < 27 && e.y > 40 && e.y < 60)
  // Squids are of the sea's own list, which the monument leaves as it is; they swim in and out.
  assert(!others.some(e => !/squid/.test(e.type)), `in the monument there came ${others.map(e => e.type).join(', ')}`)

  await s.give(p, 'milk_bucket'); await p.hold('milk_bucket'); await p.useItem()
  await until(() => !p.effects.size, 4000, 'milk does not take the curse')
  now = await p.stats(); same('buckets of milk drunk', now('used:milk_bucket'), 1)
  return `${JSON.stringify(has)}, a beam after ${beam} ticks, ${p.curses} curses, ${p.near('guardian', 60).length} guardians came`
}

export default [
  { name: 'monument', about: 'find an ocean monument, bear the beam and the curse of an elder guardian, kill it, dry its sponge and use it', run: monument, props: { 'level-type': 'minecraft\\:normal', 'generate-structures': 'true' }, limit: 170, off: ['update_mob_effect'] }
]
