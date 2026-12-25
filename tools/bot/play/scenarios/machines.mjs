// Redstone machines that players build from plans.
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { stateOf } from '../ids.mjs'
import { readSnbt } from '../snbt.mjs'

const held = async (s, at) => {
  const { text } = await s.server.run(`data get block ${at.x} ${at.y} ${at.z} Items`)
  const from = text.indexOf('['), out = {}
  if (from >= 0) for (const i of readSnbt(text.slice(from))) { const n = i.id.replace('minecraft:', ''); out[n] = (out[n] ?? 0) + i.count }
  return out
}

/// The usual sorter: a line of hoppers above, a filter below it with 41 of a kind and four strangers, and under the filter a hopper that is
/// locked until the comparator reads 3, which takes 46 things (`AbstractContainerMenu.getRedstoneSignalFromContainer`: 45 / 320 * 14 + 1 = 2).
/// The torch burns before the last hopper is placed, so that it has to be locked from its first tick (`HopperBlock.onPlace`).
async function sorter (s) {
  const p = await s.join(), o = await s.floor(8, 8), at = (x, y, z) => plus(o, x, y, z)
  const barrel = at(0, -1, 0), last = at(0, 0, 0), filter = at(0, 1, 0), line = at(0, 2, 0), source = at(0, 3, 0), rest = at(-1, 2, 0)
  await s.set(barrel, 'barrel'); await s.set(rest, 'barrel')
  for (let x = 1; x <= 4; x++) await s.set(at(x, 0, 0), 'stone')
  const stranger = (slot, name) => `{Slot:${slot}b,id:"minecraft:stick",count:1,components:{"minecraft:custom_name":"${name}"}}`
  await s.set(filter, `hopper[facing=east]{Items:[{Slot:0b,id:"minecraft:cobblestone",count:41},${['a', 'b', 'c', 'd'].map((n, i) => stranger(i + 1, n)).join(',')}]}`)
  // From the comparator along the dust: 2 dies out on the way, 3 reaches the block with the torch.
  for (const x of [2, 3, 4]) await s.set(at(x, 1, 0), 'redstone_wire')
  await s.set(at(4, 0, 1), 'redstone_wall_torch[facing=south]')
  for (const x of [4, 3, 2, 1, 0]) await s.set(at(x, 0, 2), 'redstone_wire')
  await s.set(at(0, 0, 1), 'redstone_wire')
  await s.set(at(1, 1, 0), 'comparator[facing=west]')
  await sleep(1000)
  await s.bring(p, at(0, 0, -2)); await s.give(p, 'hopper')
  await p.sees(at(4, 0, 1), stateOf('redstone_wall_torch', { facing: 'south', lit: 'true' }), 3000, 'the torch burns while the filter holds 45 things')
  p.sneak(true); await sleep(100)
  await p.hold('hopper'); await p.use(barrel, UP)
  await p.sees(last, stateOf('hopper', { facing: 'down', enabled: 'false' }), 3000, 'a hopper placed beside power is locked')
  p.sneak(false); await sleep(1000)
  const filled = await held(s, filter)
  assert(filled.cobblestone === 41 && filled.stick === 4, `a second after the last hopper was placed the filter has ${JSON.stringify(filled)}, it had 41 cobblestone and 4 sticks`)
  // 200 things, by turns 8 or 7 of the kind and of others.
  const others = ['dirt', 'sand', 'oak_log', 'arrow', 'bone', 'coal', 'string', 'granite', 'andesite', 'egg', 'cobblestone_wall', 'mossy_cobblestone', 'wheat_seeds'], things = []
  for (let i = 0; i < 27; i++) things.push(`{Slot:${i}b,id:"minecraft:${i % 2 ? others[i >> 1] : 'cobblestone'}",count:${i % 2 ? (i < 18 ? 8 : 7) : (i < 4 ? 8 : 7)}}`)
  await s.set(line, 'hopper[facing=west]')
  await s.must('tick rate 100')
  const start = await s.server.tick()
  await s.set(source, `barrel{Items:[${things.join(',')}]}`)
  const sum = o => Object.values(o).reduce((a, b) => a + b, 0)
  await until(async () => sum(await held(s, source)) + sum(await held(s, line)) === 0, 60000, 'the things never got through')
  // Eight ticks for each; a little more for the last ones to settle.
  const took = await s.server.tick() - start; await until(async () => await s.server.tick() > start + took + 60, 10000, 'time stands still')
  await s.must('tick rate 20')
  const f = await held(s, filter), l = await held(s, last), b = await held(s, barrel), r = await held(s, rest)
  const all = `filter ${JSON.stringify(f)}, last hopper ${JSON.stringify(l)}, sorted ${JSON.stringify(b)}, the rest ${JSON.stringify(r)}`
  assert(f.cobblestone === 41 && f.stick === 4 && Object.keys(f).length === 2, `the filter is not whole: ${all}`)
  same(`cobblestone sorted out (${all})`, (l.cobblestone ?? 0) + (b.cobblestone ?? 0), 100)
  assert(sum(l) + sum(b) === 100, `strangers among what was sorted: ${all}`)
  assert(!r.cobblestone && sum(r) === 100, `the rest should be 100 other things: ${all}`)
  assert(took >= 1550 && took < 1900, `200 things at one in 8 ticks take 1600 ticks, here ${took}`)
  return `200 things in ${took} ticks, 100 sorted out, the filter whole`
}

export default [
  { name: 'sorter', about: 'an item sorter whose last hopper is placed beside power, 200 mixed things', run: sorter, limit: 120, off: ['block_update', 'section_blocks_update'] }
]
