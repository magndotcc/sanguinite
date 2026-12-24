#!/usr/bin/env node
// Worlds of older versions on the real server: entered, their land unchanged, new land beside it that fits, played on, stopped,
// started, killed, and the same again.
//   node pkg/mcsave/tools/live_old.mjs WORLDS vanilla|compact
// WORLDS has what the test "old worlds for the running server" wrote:
//   old-1214  64 of vanilla's own chunks as 1.21.4 saved them, and in `from` as this version did, seed 20260: a second server
//             with those says what their blocks and biomes are
//   old-1122  5 by 5 chunks as 1.12.2 saved them, flat at y 63 with a tower of gold in each
//   old-115   some of 1.15
import fs from 'fs'
import path from 'path'
import { execFileSync } from 'child_process'
import { fileURLToPath } from 'url'
import { join, reason, until_ } from '../../bmc/testing/client.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'
import { Server, freePort, sleep } from '../../bmc/testing/server.mjs'
import { decodeLevelChunk } from '../../../tools/bot/lib/chunks.mjs'

const [worlds, format] = process.argv.slice(2)
if (format !== 'vanilla' && format !== 'compact') throw new Error('which format?')
const ROOT = path.join(path.dirname(fileURLToPath(import.meta.url)), '../../..')
const BIN = process.env.BMC_BIN || path.join(ROOT, 'build/bmc')
const reports = process.env.BMC_REPORTS || '/tmp/mc-ref-26/generated/reports'
const NAMES = [], PROPS = []
for (const [name, b] of Object.entries(JSON.parse(fs.readFileSync(path.join(reports, 'blocks.json'), 'utf8')))) for (const s of b.states) { NAMES[s.id] = name.slice(10); PROPS[s.id] = s.properties ?? {} }
const FLUID = /^(water|lava|bubble_column)$/, MADE = /^(cobblestone|stone|obsidian)$/, FALLS = /^(sand|red_sand|gravel)$/, AIR = /^(air|cave_air)$/
/** Whether the game itself may have made `now` of `before` by scheduled ticks, as in live_kills.mjs: fluids flow, sand and gravel fall, leaves settle. */
const grown = (before, now) => { const [a, b] = [NAMES[before], NAMES[now]]; return a === b || FLUID.test(b) || (FLUID.test(a) && (AIR.test(b) || MADE.test(b))) || ((FLUID.test(a) || AIR.test(a)) && FALLS.test(b)) || (FALLS.test(a) && AIR.test(b)) }

let wrongs = 0
const wrong = t => { wrongs++; console.log('  WRONG ' + t) }

async function start (name, prepare, chunkFormat = format) {
  const s = new Server(`old-${format}-${name}`)
  const keep = !prepare
  const file = path.join(s.dir, 'server.properties')
  const port = keep ? Number(/^rcon.port=(\d+)/m.exec(fs.readFileSync(file, 'utf8'))[1]) : await freePort()
  const props = { 'server-ip': '127.0.0.1', 'online-mode': 'false', 'white-list': 'false', 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'level-type': 'minecraft:normal', 'level-seed': '20260', 'level-name': 'w', 'view-distance': '8', gamemode: 'creative', 'spawn-protection': '0', 'chunk-format': chunkFormat }
  if (prepare) {
    fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true })
    prepare(s.dir)
    if (chunkFormat === 'compact') {
      // The server's own conversion brings an old world into the compact format.
      fs.writeFileSync(file, 'level-name=w\n')
      const said = execFileSync(BIN, ['convert', 'compact', 'w2'], { cwd: s.dir, encoding: 'utf8', env: { ...process.env, BMC_DATA: path.join(ROOT, 'build/bmc.dat') } })
      console.log('  ' + said.trim().split('\n').at(-1))
      fs.renameSync(path.join(s.dir, 'w'), path.join(s.dir, 'w-old')); fs.renameSync(path.join(s.dir, 'w2'), path.join(s.dir, 'w'))
    }
  }
  if (prepare) fs.writeFileSync(file, Object.entries({ ...props, 'server-port': await freePort() }).map(([k, v]) => `${k}=${v}\n`).join(''))
  await s.start({ keep: true })
  const r = new Rcon(port)
  // The door opens before the world is there, and an old world takes its time on a busy machine.
  const ask = async (id, kind, text) => {
    const at = r.got.length
    r.s.write(Rcon.packet(id, kind, text))
    await until_(() => r.got.length > at || r.closed, 90000, `an answer to ${kind === 3 ? 'the password' : text}; the log ends: ${s.log.split('\n').slice(-6).join(' | ')}`)
    if (r.got.length <= at) throw new Error('RCON closed: ' + s.log.split('\n').slice(-12).join(' | '))
    return r.got[at]
  }
  const began = Date.now()
  if ((await ask(1, 3, 'pw')).id !== 1) throw new Error('no RCON')
  let n = 10, last = Promise.resolve()
  s.say = line => { const mine = last.then(async () => (await ask(++n, 2, line)).text); last = mine.catch(() => {}); return mine }
  for (const line of ['gamerule random_tick_speed 0', 'gamerule spawn_mobs false', 'difficulty peaceful']) await s.say(line)
  console.log(`  ${name} answers ${Date.now() - began} ms after its door opened`)
  return s
}

/** A player comes to `x`, `z`: every chunk they are sent within `far` chunks around. */
async function look (s, x, z, far, meanwhile = async () => {}) {
  const b = await join(s.port, 'Finder')
  if (b.state !== 'play') throw new Error("can't join: " + reason(b))
  await until_(() => b.lastPosition, 15000, 'a place')
  b._send('play', 'client_information', P.clientInformation({ viewDistance: 8 }))
  await s.say(`tp Finder ${x * 16 + 8.5} 200 ${z * 16 + 8.5}`)
  const seen = new Map()
  let read = 0
  const all = () => { for (; read < b.chunks.length; read++) { const c = decodeLevelChunk(b.chunks[read].payload); seen.set(`${c.x} ${c.z}`, c) } return seen }
  const want = []
  // A view is round.
  for (let dx = -far; dx <= far; dx++) for (let dz = -far; dz <= far; dz++) if (Math.max(0, Math.abs(dx) - 1) ** 2 + Math.max(0, Math.abs(dz) - 1) ** 2 < far * far) want.push(`${x + dx} ${z + dz}`)
  await until_(() => { all(); return b.closed || want.every(k => seen.has(k)) }, 90000, `the chunks around ${x} ${z}`).catch(e => wrong(`${e.message}, there are ${want.filter(k => seen.has(k)).length} of ${want.length}, not ${want.filter(k => !seen.has(k)).slice(0, 8).join(', ')}`))
  if (b.closed) wrong('the player was thrown out: ' + reason(b))
  // Only while somebody is there are the chunks loaded for commands.
  await meanwhile()
  b.close()
  return new Map(want.filter(k => seen.has(k)).map(k => [k, seen.get(k)]))
}
/** The same for two worlds that settle side by side: either may be the one that has lost its vine already. */
const eitherWay = (one, two) => { const [a, b] = [explained(one), explained(two)]; return (x, y, z, p, q) => b(x, y, z, p, q) || a(x, y, z, q, p) }

const blockAt = (c, x, y, z) => c.sections[(y + 64) >> 4].blocks.valueAt(((y + 64) & 15) << 8 | z << 4 | x)
/** What differs of two chunks: blocks that can't have changed by themselves, those that can, and biomes. */
function compare (a, b, skip = new Set(), low = -64, edge = () => false, loose = () => false) {
  const out = { blocks: 0, grown: 0, biomes: 0, edge: 0, first: '' }
  for (let s = 0; s < a.sections.length; s++) for (let i = 0; i < 4096; i++) {
    const y = s * 16 - 64 + (i >> 8)
    if (y < low) continue
    const [p, q] = [a.sections[s].blocks.valueAt(i), b.sections[s].blocks.valueAt(i)]
    if (p !== q && !skip.has(`${a.x * 16 + (i & 15)} ${y} ${a.z * 16 + (i >> 4 & 15)}`)) { if (grown(p, q) || loose(a.x * 16 + (i & 15), y, a.z * 16 + (i >> 4 & 15), p, q)) out.grown++; else { out.blocks++; out.first ||= `${i & 15} ${y} ${i >> 4 & 15}: ${NAMES[p]} is ${NAMES[q]}` } }
    if (a.sections[s].biomes.valueAt(i) !== b.sections[s].biomes.valueAt(i)) { if (edge(a.x * 16 + (i & 15), a.z * 16 + (i >> 4 & 15))) out.edge++; else out.biomes++ }
  }
  return out
}
const SIDES = [[1, 0, 0], [-1, 0, 0], [0, 0, 1], [0, 0, -1], [0, 1, 0], [0, -1, 0]]
/** The block at a place of the world in `seen`, or none where nothing was seen. */
const stateAt = (seen, x, y, z) => { const c = seen.get(`${x >> 4} ${z >> 4}`); return c && y >= -64 && y < 320 ? blockAt(c, x & 15, y, z & 15) : undefined }
const nameAt = (seen, x, y, z) => NAMES[stateAt(seen, x, y, z)]
const FACES = { east: [1, 0, 0], west: [-1, 0, 0], south: [0, 0, 1], north: [0, 0, -1], up: [0, 1, 0] }
/** Changes that what is beside them explains, in `now`: a vine falls where nothing holds it, and lava that ran into a place became stone at water. */
const explained = now => (x, y, z, p, q) => {
  const [a, b] = [NAMES[p], NAMES[q]]
  // It hangs on the blocks at its faces, or on a vine above with the same face.
  if (a === 'vine' && AIR.test(b)) return Object.entries(FACES).filter(([f]) => PROPS[p][f] === 'true').every(([f, [dx, dy, dz]]) => {
    const n = nameAt(now, x + dx, y + dy, z + dz), up = stateAt(now, x, y + 1, z)
    return n !== undefined && (AIR.test(n) || FLUID.test(n) || n === 'vine') && !(f !== 'up' && NAMES[up] === 'vine' && PROPS[up][f] === 'true')
  })
  if (AIR.test(a) && MADE.test(b)) return SIDES.some(([dx, dy, dz]) => FLUID.test(nameAt(now, x + dx, y + dy, z + dz) ?? ''))
  return false
}
const SOFT = /air|water|lava|leaves|_log$|grass$|fern|flower|bush|snow$|vine|kelp|seagrass|mushroom|poppy|dandelion|tulip|daisy|cornflower|orchid|bluet|allium|lilac|rose|peony|petals|litter|sugar_cane|pumpkin|gold_block|bee_nest|cocoa|propagule|roots|bamboo|cactus/
/** The highest ground of a column. */
function ground (c, x, z) { for (let y = 319; y >= -64; y--) if (!SOFT.test(NAMES[blockAt(c, x, y, z)])) return y; return -64 }
/** Mean step of the ground over the border between old chunks and new ones; `other` gives the new side from another world. */
function seam (seen, old, other = seen) {
  let sum = 0, n = 0, most = 0
  for (const k of old) {
    const [cx, cz] = k.split(' ').map(Number), a = seen.get(k)
    if (!a) continue
    for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
      const there = `${cx + dx} ${cz + dz}`, b = other.get(there)
      if (old.has(there) || !b) continue
      for (let i = 0; i < 16; i++) {
        const [x, z, u, v] = dx ? [dx > 0 ? 15 : 0, i, dx > 0 ? 0 : 15, i] : [i, dz > 0 ? 15 : 0, i, dz > 0 ? 0 : 15]
        const step = Math.abs(ground(a, x, z) - ground(b, u, v)); sum += step; n++; most = Math.max(most, step)
      }
    }
  }
  return { mean: sum / n, most, n }
}
/** `known` are errors that belong to what is in the world: vanilla logs them for it too. */
const clean = (s, what, known) => {
  const bad = s.log.split('\n').filter(l => /ERROR|WARN.*(damaged|stays as it is)|panic|trap/.test(l)), left = known ? bad.filter(l => !known.test(l)) : bad
  if (left.length) wrong(`${what}: ${left[0]}`)
  if (known && bad.length === left.length) wrong(`${what}: nothing was said about what the world has that nobody knows`)
}

/** Plays on in an old world: a block and a chest in its middle, new land, a stop, a flush and a kill; everything stays. */
async function playOn (name, prepare, mid, far, check, known) {
  console.log(`${name}, ${format} format`)
  let s = await start(name, prepare)
  const [bx, bz] = [mid[0] * 16 + 3, mid[1] * 16 + 3]
  const first = await look(s, ...mid, far, async () => {
    for (const [line, answer] of [[`setblock ${bx} 180 ${bz} red_wool`, /Changed the block/], [`setblock ${bx} 181 ${bz} chest`, /Changed the block/], [`data merge block ${bx} 181 ${bz} {Items:[{Slot:3b,id:"minecraft:diamond",count:5}]}`, /Modified block data/]]) {
      const said = await s.say(line)
      if (!answer.test(said)) wrong(`${line}: ${said}`)
    }
  })
  clean(s, 'the first start', known)
  await check(first)
  const skip = new Set([`${bx} 180 ${bz}`, `${bx} 181 ${bz}`])
  if ((await s.stop()).code !== 0) wrong('the stop')
  for (const how of ['a stop', 'a kill']) {
    s = await start(name)
    let chest = ''
    const now = await look(s, ...mid, far, async () => { chest = await s.say(`data get block ${bx} 181 ${bz} Items`) })
    let grew = 0
    for (const [k, a] of first) {
      const b = now.get(k); if (!b) continue
      const d = compare(a, b, skip, -64, undefined, explained(now)); grew += d.grown
      if (d.blocks || d.biomes) wrong(`chunk ${k} after ${how}: ${d.blocks} blocks and ${d.biomes} biomes differ, first ${d.first}`)
    }
    if (NAMES[blockAt(now.get(mid.join(' ')), 3, 180, 3)] !== 'red_wool') wrong('the wool is gone after ' + how)
    if (!/diamond/.test(chest)) wrong(`the diamonds are gone after ${how}: ${chest}`)
    clean(s, 'the start after ' + how)
    console.log(`  after ${how} ${now.size} chunks are the same, ${grew} blocks flowed or settled`)
    if (how === 'a stop') { if (!/Saved the game/.test(await s.say('save-all flush'))) wrong('the flush'); await s.stop('SIGKILL') } else if ((await s.stop()).code !== 0) wrong('the last stop')
  }
}

const square = (from, to) => { const out = new Set(); for (let x = from; x <= to; x++) for (let z = from; z <= to; z++) out.add(`${x} ${z}`); return out }
/** The world as its version had it: its chunks right in its folder. */
const as_it_was = from => dir => {
  fs.cpSync(path.join(worlds, from, 'w'), path.join(dir, 'w'), { recursive: true })
  const inside = path.join(dir, 'w/dimensions/minecraft/overworld/region')
  fs.renameSync(inside, path.join(dir, 'w/region')); fs.rmSync(path.join(dir, 'w/dimensions'), { recursive: true })
}

// Vanilla's chunks, by a server that has them as they are.
const plain = await start('reference', dir => fs.cpSync(path.join(worlds, 'old-1214/from/w'), path.join(dir, 'w'), { recursive: true }), 'vanilla')
const reference = await look(plain, 4, 4, 7)
clean(plain, 'the reference')
await plain.stop()
// The same land with nothing old in it.
const wild = await start('wild', () => {}, 'vanilla')
const natural = await look(wild, 2, 2, 5)
await wild.stop()

await playOn('1.21.4', as_it_was('old-1214'), [4, 4], 7, seen => {
  const old = square(0, 7)
  let grew = 0, edge = 0, kinds = new Set()
  for (const k of old) {
    // The two outer rows of a chunk take the biome of quarters beside it. Those are blended at new land, and vanilla takes them from the
    // blocks of a neighbour that is finished already: which one is, the order of loading decides. mcsave's own test has them in the recorder's order.
    const d = compare(reference.get(k), seen.get(k), new Set(), -64, (x, z) => [x, z].some(v => (v & 15) < 2 || (v & 15) > 13), eitherWay(reference, seen)); grew += d.grown; edge += d.edge; kinds.add(seen.get(k).sections[8].biomes.valueAt(0))
    if (d.blocks || d.biomes) wrong(`old chunk ${k}: ${d.blocks} blocks and ${d.biomes} biomes aren't vanilla's, first ${d.first}`)
  }
  const [ours, theirs] = [seam(seen, old), seam(reference, old)]
  console.log(`  64 old chunks compared with vanilla's, ${kinds.size} biomes, ${grew} blocks flowed or settled, ${edge} blocks beside another chunk with another biome; the ground steps ${ours.mean.toFixed(2)} at the border, ${theirs.mean.toFixed(2)} where nothing is old`)
  if (ours.mean > theirs.mean + 0.5) wrong('the new land does not fit')
})
await playOn('1.12.2', as_it_was('old-1122'), [2, 2], 5, seen => {
  const old = square(0, 4)
  for (const k of old) {
    const c = seen.get(k); let bad = 0
    for (let y = 5; y < 80; y++) for (let x = 0; x < 16; x++) for (let z = 0; z < 16; z++) {
      const want = y < 60 ? 'stone' : y < 63 ? 'dirt' : y === 63 ? 'grass_block' : x === 8 && z === 8 ? 'gold_block' : 'air'
      if (NAMES[blockAt(c, x, y, z)] !== want) bad++
    }
    if (bad) wrong(`old chunk ${k}: ${bad} blocks aren't what 1.12.2 had`)
    if (NAMES[blockAt(c, 1, -30, 1)] === 'air') wrong(`old chunk ${k} has nothing below zero`)
  }
  const [ours, torn] = [seam(seen, old), seam(seen, old, natural)]
  console.log(`  25 old chunks compared; the ground steps ${ours.mean.toFixed(2)} at the border (${ours.most} at most), and would ${torn.mean.toFixed(2)} (${torn.most}) if it were as without them`)
  if (torn.mean < 3) wrong('the land is as flat as the old one: this place proves nothing')
  if (ours.mean > torn.mean / 2) wrong('the new land does not fit')
})
const there = fs.readdirSync(path.join(worlds, 'old-115/w/dimensions/minecraft/overworld/region'))
await playOn('1.15', as_it_was('old-115'), [0, 0], 5, seen => console.log(`  ${there.length} old region files, ${seen.size} chunks entered`),
  // This recorded world has blocks of a mod that isn't there; what is lost of a chunk is kept in a copy.
  /unknown registry key in .*test:block_|A copy of the damaged chunk/i)
console.log(`${format}: ${wrongs} wrong`)
process.exit(wrongs ? 1 : 0)
