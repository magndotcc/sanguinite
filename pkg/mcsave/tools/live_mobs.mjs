// Mobs of many kinds in a village of a running server, walking over chunk borders, through stops, kills and
// chunks that go and come: who was there is there again, once, by UUID.
//   node pkg/mcsave/tools/live_mobs.mjs FORMAT [--rounds N] [--seed N] [--mortal]
// With --mortal they can die, which looks like getting lost: the last health of those missing is told.
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { ROOT, Server, freePort, sleep } from '../../bmc/testing/server.mjs'
import { join, until_ } from '../../bmc/testing/client.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'

const [format = 'vanilla', ...rest] = process.argv.slice(2)
const option = (name, or) => { const i = rest.indexOf('--' + name); return i < 0 ? or : Number(rest[i + 1]) }
const MORTAL = rest.includes('--mortal')
const ROUNDS = option('rounds', 8), SEED = option('seed', 1)
let state = SEED
const random = n => { state = (Math.imul(state, 1103515245) + 12345) >>> 0; return (state >>> 8) % n }
const KINDS = ['rabbit', 'villager', 'cow', 'sheep', 'pig', 'chicken', 'horse', 'wolf', 'cat', 'fox', 'iron_golem', 'goat', 'llama', 'donkey', 'parrot', 'bee', 'panda', 'turtle', 'camel', 'armadillo'].filter(k => !MORTAL || !['wolf', 'fox', 'cat', 'panda'].includes(k))

let s, r, bot, n = 10, wrong = 0
const bad = text => { wrong++; console.log('WRONG ' + text) }

/** The whole answer to a command, however many packets it takes. */
async function say (line) {
  const id = ++n; const at = r.got.length
  r.s.write(Rcon.packet(id, 2, line)); r.s.write(Rcon.packet(++n, 99, ''))
  const end = n
  await until_(() => r.closed || r.got.slice(at).some(p => p.id === end), 20000, 'the answer to ' + line)
  return r.got.slice(at).filter(p => p.id === id).map(p => p.text).join('')
}
async function start (name, props) {
  s = new Server(name)
  const port = props ? await freePort() : Number(/^rcon.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1])
  await s.start(props ? { props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', ...props } } : { keep: true })
  r = new Rcon(port); await r.ask(1, 3, 'pw')
}
async function enter () { bot = await join(s.port, 'Mona'); await until_(() => bot.packets.some(p => p.name === 'player_position'), 9000, 'a place') }

/** Everybody in the loaded chunks: UUID, kind and place. */
async function everybody () {
  const all = new Map(); const twice = []
  // Then nobody can die, so whoever is missing was lost.
  if (!MORTAL) await say('execute as @e[type=!player] run data merge entity @s {Invulnerable:1b}')
  const text = await say('execute as @e[type=!player,type=!item,type=!experience_orb] run data get entity @s')
  const heads = [...text.matchAll(/([A-Z][A-Za-z ]*?) has the following entity data: /g)]
  heads.forEach((h, k) => {
    const line = text.slice(h.index, heads[k + 1]?.index)
    const ids = [...line.matchAll(/UUID: \[I; ([-\d, ]+)\]/g)].map(m => m[1]); const where = /Pos: \[(-?[\d.E-]+)d, (-?[\d.E-]+)d, (-?[\d.E-]+)d\]/.exec(line)
    if (!ids.length || !where) return bad('not understood: ' + line.slice(0, 200))
    // Riders are told of in what they ride too; the last one is its own.
    const me = ids[ids.length - 1]
    if (all.has(me)) twice.push(me)
    all.set(me, { kind: h[1], health: /Health: ([\d.]+)f/.exec(line)?.[1], at: where.slice(1).map(Number) })
  })
  if (twice.length) bad(`${twice.length} are there twice`)
  return all
}
/** Once their number stays the same for two seconds. */
/** The UUIDs in the entity files of the world, and in how many chunks each is; the files are vanilla's in both formats. */
function on_disk () {
  const out = new Map(); const dir = path.join(s.dir, 'world')
  for (const f of fs.readdirSync(dir, { recursive: true })) {
    if (!/entities[/\\]r\.[-\d]+\.[-\d]+\.mca$/.test(f) || !/overworld|^entities/.test(f)) continue
    const b = fs.readFileSync(path.join(dir, f))
    for (let i = 0; i < 1024 && b.length >= 8192; i++) {
      const at = b.readUInt32BE(i * 4) >>> 8; if (!at) continue
      const n = b.readUInt32BE(at * 4096); const kind = b[at * 4096 + 4]; const raw = b.subarray(at * 4096 + 5, at * 4096 + 4 + n)
      const d = kind === 2 ? zlib.inflateSync(raw) : kind === 1 ? zlib.gunzipSync(raw) : raw
      const mark = Buffer.from([11, 0, 4, 85, 85, 73, 68, 0, 0, 0, 4]); const here = new Set()
      for (let k = d.indexOf(mark); k >= 0; k = d.indexOf(mark, k + 1)) here.add([0, 4, 8, 12].map(o => d.readInt32BE(k + 11 + o)).join(', '))
      const [, rx, rz] = /r\.(-?\d+)\.(-?\d+)\.mca/.exec(f).map(Number)
      const when = b.readUInt32BE(4096 + i * 4)
      for (const id of here) out.set(id, [...(out.get(id) ?? []), `${rx * 32 + i % 32},${rz * 32 + (i >> 5)} saved ${new Date(when * 1000).toISOString().slice(14, 19)}`])
    }
  }
  return out
}
/** What became of everybody since the start, by the last they were seen. */
let last = new Map()
async function watch (ms) { last = new Map(); const end = Date.now() + ms; while (Date.now() < end) { for (const [id, p] of await everybody()) last.set(id, p); await sleep(60) } }
async function looked_for (before, after) {
  const gone = [...before].filter(([id]) => !after.has(id))
  if (!gone.length) return after
  for (const [, p] of gone) await say(`forceload add ${Math.floor(p.at[0]) - 32} ${Math.floor(p.at[2]) - 32} ${Math.floor(p.at[0]) + 32} ${Math.floor(p.at[2]) + 32}`)
  await sleep(4000); const more = await everybody()
  console.log(`  ${gone.length} not seen at first: ` + gone.map(([id, p]) => `${p.kind} (health ${p.health}) at ${p.at.map(v => v.toFixed(1)).join(' ')}${more.has(id) ? ', now at ' + more.get(id).at.map(v => v.toFixed(1)).join(' ') : `, LOST${last.has(id) ? `, seen after the start with health ${last.get(id).health} at ${last.get(id).at.map(v => v.toFixed(1)).join(' ')}` : ', never seen after the start'}`}`).join('; '))
  await say('forceload remove all')
  return more
}
async function settled () {
  let last = -1, since = Date.now()
  for (;;) {
    const m = /count: (\d+)/i.exec(await say('execute if entity @e[type=!player,type=!item,type=!experience_orb]')); const count = m ? Number(m[1]) : 0
    if (count !== last) { last = count; since = Date.now() }
    if (Date.now() - since > 2000 && count > 0) return await everybody()
    if (Date.now() - since > 15000) return new Map()
    await sleep(100)
  }
}
const chunk = p => `${Math.floor(p.at[0] / 16)},${Math.floor(p.at[2] / 16)}`
function compare (what, before, after) {
  const gone = [...before].filter(([id]) => !after.has(id))
  const moved = [...before].filter(([id, p]) => after.has(id) && chunk(after.get(id)) !== chunk(p)).length
  console.log(`${what}: ${before.size} before, ${after.size} after, ${gone.length} missing, ${moved} in another chunk`)
  // A chunk of the edge may have left with them: whoever is still missing once their own chunk is there is lost.
  if (gone.length) bad(`${what}: ` + gone.map(([id, p]) => `${p.kind} at ${p.at.map(v => v.toFixed(1)).join(' ')} (${id})`).join('; '))
  return gone.length
}

await start('mobs-' + format, { 'level-type': 'minecraft:normal', 'level-seed': String(option('world', 12345)), 'view-distance': '8', 'simulation-distance': '8', gamemode: 'creative', difficulty: 'peaceful', ...(format === 'compact' ? { 'chunk-format': 'compact' } : {}) })
await enter()
const found = /\[(-?\d+), [~\d-]+, (-?\d+)\]/.exec(await say('locate structure #minecraft:village'))
if (!found) throw new Error('no village')
const home = found.slice(1).map(Number)
const go = async (x, z) => { await say(`tp Mona ${x}.5 160 ${z}.5`) }
await say('gamerule spawn_mobs false'); await say('gamemode spectator Mona')
await go(...home); await sleep(6000)
let here = await settled()
console.log(`the village at ${home}: ${here.size} mobs and things`)
let made = 0
for (let i = 0; i < 60; i++) {
  // Beside the borders of chunks, where a step leads into the next one.
  const x = (Math.floor(home[0] / 16) + random(9) - 4) * 16 + [0.4, 15.6][random(2)], z = (Math.floor(home[1] / 16) + random(9) - 4) * 16 + [0.4, 15.6, 8][random(3)]
  if (/Summoned/.test(await say(`execute positioned ${x} 0 ${z} positioned over motion_blocking_no_leaves run summon ${KINDS[i % KINDS.length]} ~ ~ ~ {PersistenceRequired:1b}`))) made++
}
console.log(`${made} summoned`)
await sleep(3000)
for (let round = 0; round < ROUNDS; round++) {
  const how = ['stop', 'away', 'frozen stop', 'flush and kill', 'kill', 'far stop'][round % 6]
  for (let k = random(4); k >= 0; k--) { await sleep(random(900)); if (random(2)) await say('save-all') }
  if (how === 'away') {
    await everybody(); await say('tick freeze'); const still = await everybody(); await go(home[0] + 1000, home[1]); await sleep(3000); await go(...home)
    compare('away and back', still, await looked_for(still, await settled())); await say('tick unfreeze')
    continue
  }
  if (how === 'frozen stop') await say('tick freeze')
  let before = await everybody()
  if (how === 'far stop') { await go(home[0] + 1000, home[1]); await sleep(random(1500)) }
  if (how === 'flush and kill') { await say('tick freeze'); before = await everybody(); await say('save-all flush') }
  if (how === 'kill') {
    await say('save-all flush'); const at = await everybody(); await sleep(500 + random(1500)); await say('save-all'); await sleep(random(400))
    // Who died in between is not looked for.
    const last = await everybody(); before = new Map([...at].filter(([id]) => last.has(id)))
  }
  if (/kill/.test(how)) await s.stop('SIGKILL'); else { const e = await s.stop(); if (e.code !== 0) bad('it ended with ' + JSON.stringify(e)) }
  const said = s.log.split('\n').filter(l => /ERROR|WARN/.test(l) && !/OFFLINE|Beware/.test(l)); if (said.length) console.log(said.slice(0, 5).join('\n'))
  const there = on_disk(); const unsaved = [...before].filter(([id]) => !there.has(id)); const doubled = [...there].filter(([, n]) => n.length > 1)
  if (unsaved.length) bad(`${how}: not in the files: ` + unsaved.map(([id, p]) => `${p.kind} (health ${p.health}) at ${p.at.map(v => v.toFixed(1)).join(' ')}`).join('; '))
  if (doubled.length) console.log(`  in the files of two chunks: ` + doubled.map(([id, n]) => `${before.get(id)?.kind} at ${before.has(id) ? chunk(before.get(id)) : '?'}, in ${n.join(' and ')}`).join('; '))
  await start('mobs-' + format); await enter(); await go(...home); await watch(5000)
  compare(how, before, await looked_for(before, await settled()))
}
await s.stop()
console.log(wrong ? `${wrong} things wrong` : 'nothing wrong')
process.exit(wrong ? 1 : 0)
