// Light in the dark: what a player holds after digging, going away and coming back.
import { assert, same, until, sleep, plus, text } from '../stage.mjs'
import { UP } from '../player.mjs'
import * as ids from '../ids.mjs'
import { judgeLight, lightIsRight, lightAt } from '../light.mjs'

const loaded = async (s, x, z) => /passed/i.test((await s.server.run(`execute if loaded ${x} 0 ${z}`)).text)
/// The chunks around a player are all there, in a square of `n` to each side, and nothing has come for half a second.
async function seen (p, n, why) {
  const all = () => { const cx = Math.floor(p.at.x) >> 4, cz = Math.floor(p.at.z) >> 4; for (let a = -n; a <= n; a++) for (let b = -n; b <= n; b++) if (!p.world.has(`${cx + a},${cz + b}`)) return false; return true }
  await until(all, 30000, () => `${why}: only ${p.world.size} chunks came`)
  await sleep(500)
}

/// A hollow in rock that never saw the day, with whole sections of nothing. A block is set at the edge of what is loaded, and the chunk
/// beside it comes back from the disk only then: it was dark and is dark. Dark sections nobody ever lit are not saved, and the ground ends
/// with the highest row of a section, so that the lowest light that is saved is full daylight: a bad guess for what lies far below it.
async function dark_hollow (s) {
  const p = await s.join(); p.fly = true
  await s.must(`gamemode spectator ${p.name}`); await until(() => p.gameMode === 3, 3000, 'setting up: no spectator')
  const cx = 60, z = 968, x0 = (cx + 1) * 16 + 8, x1 = (cx + 7) * 16 + 7
  const goTo = async (x, y) => { p.at = { x: x + 0.5, y, z: z + 0.5 }; const from = p.moves; await s.must(`tp ${p.name} ${x + 0.5} ${y} ${z + 0.5}`); await until(() => p.moves > from, 5000, 'setting up: not teleported') }
  await goTo((x0 + x1) >> 1, 100); await seen(p, 4, 'setting up')
  same('the ground', p.blockName({ x: x0, y: 63, z }) + ' ' + p.blockName({ x: x0, y: 64, z }), 'stone air')
  for (let x = x0; x <= x1; x += 16) await s.untilRuns(`fill ${x} -48 960 ${x + 15} 31 975 air`)
  await sleep(1000)
  await s.must(`forceload add ${cx * 16 + 8} ${z}`)
  await goTo(-1000, 100)
  await until(async () => !await loaded(s, (cx + 6) * 16 + 8, z), 40000, 'the land behind them is never put away')
  let edge = cx; while (await loaded(s, (edge + 1) * 16 + 8, z)) edge++
  assert(edge > cx && edge < cx + 6, `setting up: loaded as far as ${edge - cx} chunks from the one that is held`)
  await sleep(1000)
  // One block only: more of them could set right what the first did.
  await s.must(`setblock ${edge * 16 + 15} -8 ${z} stone`)
  await sleep(500)
  await goTo((edge + 1) * 16 + 8, -8); await seen(p, 4, 'back at the hollow')
  const lit = []
  for (let c = cx + 2; c <= cx + 6; c++) for (const y of [-40, -24, -8, 8, 24]) { const l = lightAt(p, { x: c * 16 + 8, y, z }); if (l.sky || l.block) lit.push(`${c * 16 + 8} ${y} ${z}: ${l.sky} sky, ${l.block} block`) }
  assert(!lit.length, `daylight in a closed hollow, in the chunk that came back: ${lit.join('; ')}`)
  const f = await lightIsRight(p, 'the hollow after its neighbour came back')
  return `${f.chunks} chunks, ${f.cells} cells, all of the hollow dark`
}

/// Digs and builds where it likes, in caves and at the borders of chunks, goes away, and comes back to what was saved.
async function cave_digger (s) {
  const p = await s.join(); p.fly = true
  let seed = Math.floor(Math.random() * 1e9); const began = seed
  const random = n => { seed = (Math.imul(seed, 1103515245) + 12345) >>> 0; return Math.floor(seed / 4294967296 * n) }
  await s.must(`gamemode creative ${p.name}`); await until(() => p.gameMode === 1, 3000, 'setting up: not creative')
  const fly = new (await import('../../lib/wire.mjs')).Writer(); fly.u8(2); p.send('play', 'player_abilities', fly)
  for (const [i, item] of ['glowstone', 'torch', 'stone', 'glass', 'oak_leaves', 'smooth_stone_slab'].entries()) await s.must(`item replace entity ${p.name} hotbar.${i} with ${item} 64`)
  const spot = [[400, -700], [-560, 310], [1210, 90], [-90, -1400]][random(4)], o = { x: spot[0], y: 200, z: spot[1] }
  const goTo = async (x, y, z) => { const from = p.moves; await s.must(`tp ${p.name} ${x + 0.5} ${y} ${z + 0.5}`); await until(() => p.moves > from, 5000, 'setting up: not teleported'); p.speed = 0 }
  await goTo(o.x, o.y, o.z); await seen(p, 4, 'new land')
  await until(async () => (await judgeLight(p)).chunks >= 40, 10000, 'new land: too few chunks')
  await lightIsRight(p, `new land at ${text(o)}`)
  let dug = 0, put = 0
  const solid = b => { const n = p.block(b); return n !== undefined && !ids.isAir(n) && !/water|lava|bedrock/.test(ids.blockName(n)) }
  for (let hole = 0; hole < 7; hole++) {
    // Straight up or down, or along, near the border of a chunk more often than not; three wide places in one shaft.
    const cx = (o.x >> 4) + random(5) - 2, cz = (o.z >> 4) + random(5) - 2, at = { x: cx * 16 + [0, 15, random(16)][random(3)], y: random(3) ? random(60) - 30 : 75, z: cz * 16 + [0, 15, random(16)][random(3)] }
    await goTo(at.x, at.y, at.z)
    const way = [[0, -1, 0], [0, 1, 0], [1, 0, 0], [0, 0, 1], [-1, 0, 0], [0, 0, -1]][random(6)]
    for (let n = 0; n < 24; n++) {
      const here = plus(at, way[0] * n, way[1] * n, way[2] * n)
      if (here.y < -58 || here.y > 120) break
      if (n % 4 === 3) await goTo(here.x, here.y, here.z)
      for (const b of [here, plus(here, 0, 1, 0)]) if (solid(b)) { p.startDig(b, UP); dug++ }
      await sleep(30)
      if (random(6) === 0) {
        const under = [[0, -1, 0], [1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1]].map(d => plus(here, ...d)).find(solid)
        if (under && under.y < here.y) { p.select(random(6)); await p.use(under, UP); put++ }
      }
    }
  }
  assert(dug > 60, `setting up: ${dug} blocks dug`)
  await sleep(700)
  await goTo(o.x + 2000, 200, o.z)
  await until(async () => !await loaded(s, o.x, o.z), 40000, 'the land behind them is never put away')
  await goTo(o.x, o.y, o.z); await seen(p, 4, 'back again')
  const f = await lightIsRight(p, `back where they had dug (random number ${began})`)
  const wrong = await judgeLight(p, { spoil: true })
  assert(wrong.stray && wrong.dark, `two cells made wrong are not noticed: ${JSON.stringify(wrong)}`)
  return `${dug} blocks dug, ${put} put, ${f.chunks} chunks and ${f.cells} cells of light right, ${f.dim} of them dim`
}

export default [
  { name: 'dark_hollow', about: 'a closed hollow stays dark when a chunk of it comes back beside a changed one', run: dark_hollow, props: { 'generator-settings': '{"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":127}],"biome":"minecraft:plains"}' }, limit: 120, off: ['level_chunk_with_light'] },
  { name: 'cave_digger', about: 'dig and build at random under ground, leave, come back: all light in view is possible', run: cave_digger, props: { 'level-type': 'minecraft\\:normal' }, limit: 150, off: ['level_chunk_with_light'] }
]
