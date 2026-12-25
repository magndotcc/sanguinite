// The scene `town`, a server as people run one: three towns with twelve players each, eight who live alone far out, and four who fly
// with elytra, among villagers, farms, sorters, clocks and carts. This puts the world up and drives the players' workers; what is measured
// in it stands in ../measure.mjs.
import { Worker } from 'worker_threads'
import { TOWNS, HUTS, MINES, SIZE, town, beyond, home, pit } from './world.mjs'

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
/// What everybody must have reached in a minute, far below what they reach on a server that keeps up. One who did less has not played,
/// and a scene in which more than two did not is no measurement.
export const LEAST = { miner: 30, builder: 40, trader: 4, keeper: 5, farmer: 3, harvester: 15, fighter: 1, stroller: 100, wanderer: 12, flier: 500 }

const STONE = ['diamond_pickaxe', 'torch 64', 'cobblestone 64', 'bread 64']
const GEAR = {
  miner: STONE,
  builder: ['diamond_pickaxe', ...Array(6).fill('cobblestone 64')],
  trader: ['emerald 64', 'emerald 64', 'wheat 64', 'coal 64', 'paper 64', 'rotten_flesh 64', 'stick 64', 'clay_ball 64', 'string 64', 'flint 64', 'chicken 64', 'iron_ingot 64', 'glass_pane 64', 'potato 64', 'carrot 64'],
  keeper: ['bread 64', 'oak_log 64', 'stone 64'],
  farmer: ['wheat 64', 'wheat 64', 'wheat 64'],
  harvester: ['wheat_seeds 64', 'wheat_seeds 64'],
  fighter: ['diamond_sword'],
  stroller: ['bread 64'],
  wanderer: STONE,
  flier: Array(9).fill('firework_rocket 64')
}

/// Everybody: name, role, where they begin (`at`, blocks) and what they need to know.
export function cast () {
  const all = []; const add = (role, at, more = {}) => all.push({ name: `${role[0].toUpperCase()}${role.slice(1)}${all.length}`, role, at: { x: at[0], y: at[1], z: at[2] }, ...more })
  for (const [cx, y, cz] of TOWNS) {
    const x = cx - SIZE / 2; const z = cz - SIZE / 2
    for (const d of [62, 84]) add('miner', [x + d, 30, z + 40])
    for (const d of [62, 72, 82]) add('builder', [x + 86, y, z + d])
    for (const d of [10, 18]) add('trader', [x + d, y, z + 14])
    add('keeper', [x + 35, y, z + 11], { chests: Array.from({ length: 12 }, (_, i) => [x + 31 + 2 * (i % 6), z + (i < 6 ? 9 : 12)]) })
    add('farmer', [x + 62, y, z + 11], { beast: 'cow', food: 'wheat' })
    add('harvester', [x + 2, y, z + 54], { field: [x, z + 53, x + 40] })
    add('fighter', [x + 7, y, z + 29])
    add('stroller', [x + 47, y, z + 47], { way: [[x + 47.5, z + 2.5], [x + 47.5, z + 47.5], [x + 2.5, z + 47.5], [x + 47.5, z + 47.5], [x + 47.5, z + 92.5], [x + 47.5, z + 47.5]] })
  }
  for (const [x, y, z] of HUTS) add('wanderer', [x, y, z])
  for (const [x, , z] of MINES) add('miner', [x, -40, z])
  const round = TOWNS.map(([x, , z]) => [x, z])
  for (let i = 0; i < 3; i++) add('flier', [round[i][0], 240, round[i][1]], { way: [...round.slice(i + 1), ...round.slice(0, i + 1)], height: 230 })
  // High enough for every mountain. One flies straight on, into land nobody has seen.
  add('flier', [600, 240, 200], { way: [[600, 30000]], height: 230 })
  return all
}

/// Types lines at a server's console and gives what it said to them, line by line. `server` has `say`, `log` and `exit`.
export async function tell (server, lines) {
  const from = server.log.length
  for (const l of lines) server.say(l)
  server.say('time query gametime')
  for (const end = Date.now() + 60000; ;) {
    const said = server.log.slice(from); const m = /[^\n]*[Tt]he (game )?time is \d+[^\n]*\n/.exec(said)
    if (m) return said.slice(0, m.index).split('\n').filter(l => l.trim())
    if (server.exit !== undefined || Date.now() > end) throw new Error(`the console did not answer after "${lines[0]}": ${said.slice(-400)}`)
    await sleep(5)
  }
}
const GOOD = /Successfully filled|Changed the block|Summoned new|No blocks were filled/

/// Puts up the world. Every command has to have worked.
export async function raise (server) {
  await tell(server, ['difficulty normal', 'time set 1000', 'weather clear', 'gamerule send_command_feedback true', 'gamerule max_block_modifications 100000'])
  const places = [
    ...TOWNS.map(([x, y, z]) => ({ x, z, far: SIZE / 2, lines: [...town(x - SIZE / 2, y, z - SIZE / 2), ...[62, 84].flatMap(d => pit(x - SIZE / 2 + d, 30, z - SIZE / 2 + 40).map(c => ['pits', c]))] })),
    ...HUTS.map(([x, y, z]) => ({ x, z, far: 8, lines: home(x, y, z) })), ...MINES.map(([x, y, z]) => ({ x, z, far: 8, lines: home(x, y, z, -40) }))
  ]
  for (const [cx, y, cz] of TOWNS) { const b = beyond(cx - SIZE / 2, y, cz - SIZE / 2); places.push({ x: b.x + 20, z: b.z + 20, far: 24, lines: b.lines, where: 'execute in the_nether run ' }) }
  const corners = p => [[-p.far, -p.far], [p.far - 1, -p.far], [-p.far, p.far - 1], [p.far - 1, p.far - 1]].map(([a, b]) => `if loaded ${p.x + a} 0 ${p.z + b}`).join(' ')
  await tell(server, places.map(p => `${p.where ?? ''}forceload add ${p.x - p.far} ${p.z - p.far} ${p.x + p.far - 1} ${p.z + p.far - 1}`))
  const done = {}
  for (const p of places) {
    for (const end = Date.now() + 90000; ;) {
      if (/passed/i.test((await tell(server, [`execute ${p.where ? 'in the_nether ' : ''}${corners(p)}`])).join())) break
      if (Date.now() > end) throw new Error(`the land around ${p.x} ${p.z} never came`)
      await sleep(200)
    }
    // Not all at once: a tick that takes too long would stop some of the servers.
    for (let i = 0; i < p.lines.length; i += 25) {
      const some = p.lines.slice(i, i + 25); const said = await tell(server, some.map(l => l[1]))
      const good = said.filter(l => GOOD.test(l)).length
      if (good !== some.length) {
        for (const [what, line] of some) { const again = await tell(server, [line]); if (!again.some(l => GOOD.test(l) || /Could not set the block/.test(l))) throw new Error(`${what}: "${line.slice(0, 200)}" was answered with: ${again.join(' | ').slice(0, 300)}`) }
      }
      for (const [what] of some) done[what] = (done[what] ?? 0) + 1
    }
  }
  return { done, release: () => tell(server, ['forceload remove all', 'execute in the_nether run forceload remove all']) }
}

/// Gives everybody what they need and sends them to their places.
export async function equip (server, all) {
  const lines = []
  for (const p of all) {
    for (const what of GEAR[p.role]) lines.push(`give ${p.name} ${what}`)
    for (const e of ['resistance infinite 4', 'saturation infinite 0', 'fire_resistance infinite 0', 'water_breathing infinite 0']) lines.push(`effect give ${p.name} ${e} true`)
    if (p.role === 'flier') lines.push(`item replace entity ${p.name} armor.chest with elytra[unbreakable={}]`)
    lines.push(`tp ${p.name} ${p.at.x + 0.5} ${p.at.y} ${p.at.z + 0.5}`)
  }
  const bad = []
  for (let i = 0; i < lines.length; i += 40) bad.push(...(await tell(server, lines.slice(i, i + 40))).filter(l => /No (player|entity)|Unknown|Incorrect|Expected|unable|error/i.test(l)))
  if (bad.length) throw new Error(`the players were not equipped: ${bad.slice(0, 3).join(' | ')}`)
}

/// Sends the fliers up again: they fell to the ground while everybody waited for their chunks.
export const lift = (server, all) => tell(server, all.filter(p => p.role === 'flier').map(p => `tp ${p.name} ${p.at.x + 0.5} ${p.at.y} ${p.at.z + 0.5}`))

/// The players, on `threads` workers.
export class People {
  constructor (all, { port, view, seed, threads = 4 }) {
    this.all = all; this.next = 1
    this.workers = Array.from({ length: threads }, (_, k) => new Worker(new URL('./players.mjs', import.meta.url), { workerData: { port, view, seed, cast: all.map((p, n) => [p, n]).filter(([, n]) => n % threads === k) } }))
  }

  async ask (what) {
    const id = this.next++
    const got = await Promise.all(this.workers.map(w => new Promise((resolve, reject) => {
      const f = r => { if (r.id === id) { w.off('message', f); w.off('error', reject); resolve(r) } }
      w.on('message', f); w.once('error', reject); w.postMessage({ id, do: what })
    })))
    const failed = got.find(g => g.failed); if (failed) throw new Error(failed.failed)
    return { people: got.flatMap(g => g.people), lag: Math.max(...got.map(g => g.lag ?? 0)) }
  }

  /// Until everybody but the fliers has the chunks around them.
  async settled (want, limit = 90000) {
    for (const end = Date.now() + limit; ;) {
      const { people } = await this.ask('look'); const fewest = Math.min(...people.filter(p => p.role !== 'flier').map(p => p.known))
      if (fewest >= want) return { fewest }
      if (Date.now() > end) return { fewest, unfinished: true }
      await sleep(300)
    }
  }
}

/// Who did not play in `seconds`: one line each.
export const idle = (people, seconds) => people.filter(p => p.closed || p.done < LEAST[p.role] * seconds / 60).map(p => `${p.name} ${p.closed ? `is gone (${p.error})` : `did ${p.done} of ${Math.ceil(LEAST[p.role] * seconds / 60)}`} ${JSON.stringify(p.faults).slice(0, 200)}`)

/// What the towns' machines have done: how many of the sorters' chests hold something and how many of their filters still have all they
/// were given (one whose lower hopper does not stay shut runs dry), and the same of the farms' chests and of the furnaces'.
export async function machines (server) {
  const r = {}
  const slices = y => [1, 23].flatMap(x => Array.from({ length: 9 }, (_, i) => [x + 1 + 2 * i, y, 76]))
  for (const [what, places] of Object.entries({ sorted: slices(0), filters: slices(2), smelted: Array.from({ length: 16 }, (_, i) => [28 + i, -2, 24]), farmed: [[66, 0, 68]] })) {
    const lines = TOWNS.flatMap(([cx, y, cz]) => places.map(([x, dy, z]) => `execute if data block ${cx - SIZE / 2 + x} ${y + dy} ${cz - SIZE / 2 + z} Items[${what === 'filters' ? 4 : 0}]`))
    r[what] = [(await tell(server, lines)).filter(l => /passed/i.test(l)).length, lines.length]
  }
  return r
}

/// How many entities there are of some kinds.
export async function census (server, kinds) {
  const r = {}
  for (const k of kinds) r[k] = +(/[Cc]ount:? *(\d+)/.exec((await tell(server, [`execute if entity @e[type=${k}]`])).join())?.[1] ?? 0)
  return r
}

