// Many new worlds at once: whoever joins one has to be in it within half a minute, however busy the machine is.
import fs from 'fs'
import os from 'os'
import path from 'path'
import { assert, sleep, until, Stage } from '../stage.mjs'

// Seeds whose players start far from 0 0, where the server has nothing ready, and some near it.
const SEEDS = [1234, 101, 104, 107, 108, 112, 204, 212, 216, 217, 77, 90210]
const PORT = 28080 // the last twenty of the playtest's own ports
/// The game itself gives up after 30 s.
const PATIENCE = 30
/// Seconds a world stands empty before its first player comes. Chunks around the start are made and given back meanwhile, and
/// then have to be there again: a fault in that shows after some seconds only, never to whoever joins at once.
const WAITS = [10, 8, 12, 0, 15, 6, 3]
/// All servers share these few processors, so that they are in each other's way and nobody else is.
const CPUS = 3

/// Some of the processors this program may use.
function few (n) {
  const list = /Cpus_allowed_list:\s*(\S+)/.exec(fs.readFileSync('/proc/self/status', 'utf8'))[1].split(',').flatMap(r => { const [a, b = a] = r.split('-').map(Number); return Array.from({ length: b - a + 1 }, (_, i) => a + i) })
  const from = Math.floor(Math.random() * list.length)
  return Array.from({ length: Math.min(n, list.length) }, (_, i) => list[(from + i) % list.length]).join(',')
}

async function world (s, seed, wait, port, cpus) {
  const one = new Stage({ ...s.opts, port, dir: path.join(s.opts.dir, `seed${seed}`), tapes: s.opts.tapes && `${s.opts.tapes}~seed${seed}`, cpus })
  s.also.push(one)
  await one.server.start({ 'level-type': 'minecraft\\:normal', 'level-seed': seed, 'generate-structures': 'true', 'view-distance': 10, 'simulation-distance': 10, 'pause-when-empty-seconds': 60 })
  await sleep(wait * 1000)
  const began = Date.now(), took = () => (Date.now() - began) / 1000
  // What the server says of chunks it cannot make is the reason, not only a sign that somebody waits.
  const broken = () => /^.*(cannot be made|neighbour is missing).*$/m.exec(one.server.log)?.[0]
  const joined = one.join(undefined, { patience: PATIENCE * 1000 }).then(p => ({ p }), e => ({ e }))
  let end
  await until(async () => { end ??= await Promise.race([joined, new Promise(resolve => setTimeout(resolve, 50))]); return end || broken() }, PATIENCE * 1000, () => `nobody is in the world of seed ${seed}, empty for ${wait} s, after ${PATIENCE} s`)
  if (broken()) throw new Error(`seed ${seed}, empty for ${wait} s, after ${took().toFixed(1)} s: ${broken()}`)
  if (end.e) throw new Error(`seed ${seed}, empty for ${wait} s, after ${took().toFixed(1)} s: ${end.e.message}`)
  const t = took(), p = end.p
  // Standing there is not enough: the chunks around have to come too.
  const x = Math.floor(p.at.x), y = Math.floor(p.at.y), z = Math.floor(p.at.z)
  for (const [dx, dz] of [[-16, 0], [16, 0], [0, -16], [0, 16]]) await until(() => p.block({ x: x + dx, y, z: z + dz }) !== undefined, Math.max(1, PATIENCE * 1000 - (Date.now() - began)), () => `seed ${seed}: the chunk beside the player never came${broken() ? `: ${broken()}` : ''}`)
  assert(!broken(), `seed ${seed}: ${broken()}`)
  return { seed, t, away: Math.hypot(x, z) }
}

async function fresh_worlds (s) {
  s.also = []
  const cpus = few(Number(process.env.FRESH_CPUS ?? CPUS))
  try {
    const all = await Promise.allSettled(SEEDS.map((seed, i) => world(s, seed, WAITS[i % WAITS.length], PORT + i, cpus)))
    const bad = all.filter(r => r.status === 'rejected').map(r => r.reason.message), good = all.filter(r => r.value).map(r => r.value)
    // A fault here comes and goes with the load, so a second try alone would hide it.
    if (bad.length) throw Object.assign(new Error(`${bad.length} of ${SEEDS.length} new worlds let nobody in: ${bad.slice(0, 4).join(' | ')}`), { final: true })
    const far = good.filter(g => g.away > 200).length
    assert(far >= SEEDS.length / 3, `only ${far} of these worlds start away from 0 0: the seeds no longer test it`)
    return `${good.length} worlds, ${far} of them start away from 0 0 (up to ${Math.max(...good.map(g => g.away)).toFixed(0)} blocks); in the game after ${Math.min(...good.map(g => g.t)).toFixed(1)} to ${Math.max(...good.map(g => g.t)).toFixed(1)} s`
  } finally {
    const ends = await Promise.allSettled(s.also.map(one => one.end()))
    const how = ends.find(e => e.status === 'rejected' || e.value.code !== 0)
    if (how) console.log(`fresh_worlds: a server ended with ${how.reason?.message ?? JSON.stringify(how.value)}`)
  }
}

export default [
  { name: 'fresh_worlds', about: `join ${SEEDS.length} new worlds side by side on ${CPUS} processors, at once or after up to ${Math.max(...WAITS)} s, many of them starting far from 0 0`, run: fresh_worlds, limit: 240, alone: true, off: ['level_chunk_with_light'] }
]
