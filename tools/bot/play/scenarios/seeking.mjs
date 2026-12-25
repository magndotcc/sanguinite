// /locate in all dimensions, one after the other: what was asked before changes no answer.
import { assert, same, until } from '../stage.mjs'

const ASKED = [
  ['overworld', 'biome', 'jungle'], ['the_nether', 'biome', 'warped_forest'], ['overworld', 'biome', 'cherry_grove'], ['the_end', 'biome', 'end_highlands'], ['the_nether', 'biome', 'basalt_deltas'], ['overworld', 'biome', 'desert'],
  ['overworld', 'structure', 'village_plains'], ['the_nether', 'structure', 'fortress'], ['the_end', 'structure', 'end_city'], ['the_nether', 'structure', 'bastion_remnant'], ['overworld', 'structure', 'stronghold'], ['the_nether', 'structure', 'ruined_portal_nether'], ['overworld', 'structure', 'ancient_city']
]

async function ask (s, [dim, kind, name]) {
  const { text } = await s.server.run(`execute in minecraft:${dim} positioned 0 64 0 run locate ${kind} minecraft:${name}`)
  // `LocateCommand.showLocateResult`: the height is told for biomes only.
  const m = /\[(-?\d+), (-?\d+|~), (-?\d+)\] \((\d+) blocks away\)/.exec(text)
  assert(m && (kind === 'biome') === (m[2] !== '~'), `/locate ${kind} ${name} in ${dim} says: ${text || 'nothing'}`)
  const [x, y, z] = [Number(m[1]), Number(m[2]), Number(m[3])]
  same(`how far the ${name} is`, Number(m[4]), Math.floor(Math.fround(Math.hypot(x, kind === 'biome' ? y - 64 : 0, z))))
  return { x, y, z, said: m[0] }
}

async function locate_everywhere (s) {
  const first = []
  for (const a of ASKED) first.push(await ask(s, a))
  // What is told is there.
  for (const [i, [dim, kind, name]] of ASKED.entries()) {
    if (kind !== 'biome') continue
    const { x, y, z } = first[i], there = `execute in minecraft:${dim}`
    await s.must(`${there} run forceload add ${x} ${z}`)
    await until(async () => /passed/i.test((await s.server.run(`${there} if loaded ${x} ${y} ${z}`)).text), 20000, `setting up: no chunk at ${x} ${z} in ${dim}`)
    assert(/passed/i.test((await s.server.run(`${there} if biome ${x} ${y} ${z} minecraft:${name}`)).text), `/locate says ${name} is at ${first[i].said} in ${dim}, but it is not that there`)
    await s.must(`${there} run forceload remove all`)
  }
  // A player who asks reads the same.
  const p = await s.join(); await s.must(`op ${p.name}`); await until(() => p.heard('commands.op.success'), 3000, 'setting up: no operator')
  const told = await p.say('execute in minecraft:the_nether positioned 0 64 0 run locate biome minecraft:warped_forest', 10000)
  const words = JSON.stringify(told.content, (k, v) => typeof v === 'bigint' ? Number(v) : v)
  assert(words.includes('commands.locate.biome.success') && [first[1].x, first[1].z].every(n => words.includes(String(n))), `the player is told ${told.text}, the console ${first[1].said}`)
  p.close()
  // And the same in a server that is asked in the other order.
  await s.server.stop(); await s.server.start({}, { keep: true })
  for (const [i, a] of [...ASKED.entries()].reverse()) same(`where the nearest ${a[2]} is, asked in another order`, (await ask(s, a)).said, first[i].said)
  return first.map((f, i) => `${ASKED[i][2]} ${f.said}`).join(', ')
}

export default [
  { name: 'locate_everywhere', about: '/locate of biomes and structures in all three dimensions, by turns', run: locate_everywhere, props: { 'level-type': 'minecraft\\:normal', 'generate-structures': 'true' }, limit: 120, off: ['system_chat'] }
]
