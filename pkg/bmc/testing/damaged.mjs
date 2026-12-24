// Damaged worlds: numbers, texts and lengths in the NBT of a saved world are changed at random, then the server opens it, a
// player comes in and it stops. It may forget what makes no sense or refuse the world with a message, but never trap or hang.
//   node pkg/bmc/testing/damaged.mjs [SECONDS] [SEED] [vanilla | compact | FOLDER of a find, to open just that again]
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { Server, freePort, sleep } from './server.mjs'
import { join } from './client.mjs'

const [seconds, seed] = [Number(process.argv[2] ?? 60), Number(process.argv[3] ?? 1)]
const format = process.argv[4] === 'compact' ? 'compact' : 'vanilla'
const only = ['vanilla', 'compact', undefined].includes(process.argv[4]) ? undefined : process.argv[4]
const AT_ONCE = Number(process.env.BMC_AT_ONCE ?? 4)

function dice (n) {
  let s = (Math.imul(n, 0x9E3779B1) ^ seed * 7919) >>> 0
  const next = () => { s = s + 0x6D2B79F5 >>> 0; let t = Math.imul(s ^ s >>> 15, 1 | s); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296 }
  const below = k => Math.floor(next() * k)
  return { below, pick: list => list[below(list.length)] }
}

/** Where the values are: [type, offset, path] for each number, text and length in unpacked NBT. */
function places (b, named = true) {
  const out = []; let at = 0
  const text = () => { const n = b.readUInt16BE(at); at += 2 + n; return b.toString('utf8', at - n, at) }
  const size = { 1: 1, 2: 2, 3: 4, 4: 8, 5: 4, 6: 8 }
  const value = (type, name) => {
    if (size[type]) { out.push([type, at, name]); at += size[type]; return }
    if (type === 8) { out.push([8, at, name]); text(); return }
    if (type === 7 || type === 11 || type === 12) {
      const each = { 7: 1, 11: 3, 12: 4 }[type]; const n = b.readInt32BE(at); if (n * size[each] > b.length - at) throw new RangeError('damaged already'); out.push(['length', at, name + '#']); at += 4
      // One of a long row is as good as all of them.
      for (let i = 0; i < n; i++) { if (i < 8 || i % 97 === 0) out.push([each, at, `${name}[${i}]`]); at += size[each] }
      return
    }
    if (type === 9) { const of = b[at++]; const n = b.readInt32BE(at); if (n > b.length - at) throw new RangeError('damaged already'); out.push(['length', at, name + '#']); at += 4; for (let i = 0; i < n; i++) value(of, `${name}[${i}]`); return }
    if (type === 10) { for (;;) { const t = b[at++]; if (!t) return; const key = text(); value(t, `${name}.${key}`) } }
    throw new Error('type ' + type)
  }
  const type = b[at++]; if (named) text(); value(type, '')
  return out
}

const WHOLE = [0, 1, -1, 2147483647, -2147483648, 31, 32, 63, 64, 127, 128, 255, 256, 65535, -300, 30000000, -30000000]
const REAL = [0, -0, NaN, Infinity, -Infinity, 1e300, -1e300, 1e-310, 2147483648, 9.3e18, 30000000, -30000000, 1e10, -1]
function damage (b, d, list) {
  let [type, at, name] = d.pick(list)
  // Another version of the data only gets the world refused.
  while (/Version/.test(name) && list.length > 3 && d.below(30)) [type, at, name] = d.pick(list)
  if (type === 1) b.writeInt8(d.pick([0, 1, -1, 127, -128, 2, 31, 64]), at)
  else if (type === 2) b.writeInt16BE(d.pick([0, 1, -1, 32767, -32768, 255, 256]), at)
  else if (type === 3) b.writeInt32BE(d.pick(WHOLE), at)
  else if (type === 4) b.writeBigInt64BE(d.pick([0n, 1n, -1n, 2n ** 63n - 1n, -(2n ** 63n), 2n ** 32n, 0x5555555555555555n]), at)
  else if (type === 5) b.writeFloatBE(d.pick(REAL), at)
  else if (type === 6) b.writeDoubleBE(d.pick(REAL), at)
  else if (type === 8) { const n = b.readUInt16BE(at); if (n) b[at + 2 + d.below(n)] = d.pick([0x20, 0x3a, 0x41, 0x7a, 0x30, 0]) }
  // A wrong length makes the rest unreadable: seldom, or nothing else would be tried.
  else if (d.below(12) === 0) b.writeInt32BE(d.pick([-1, 2147483647, 1000, 0]), at)
  return `${name}@${at}`
}

/** Changes some values of one file and says which. */
function damageFile (file, d) {
  const raw = fs.readFileSync(file)
  // Our own format: any byte, cut short, or a stretch of zeros as after a power cut.
  if (!/\.(dat|mca)$/.test(file)) {
    const how = d.below(8); const at = d.below(raw.length)
    if (how === 0) { fs.writeFileSync(file, raw.subarray(0, at)); return `cut at ${at} of ${raw.length}` }
    if (how === 1) { raw.fill(0, at, at + 4096); fs.writeFileSync(file, raw); return `zeros from ${at}` }
    const places = Array.from({ length: 1 + d.below(5) }, () => d.below(3) ? d.below(raw.length) : d.below(Math.min(raw.length, 8192)))
    for (const p of places) raw[p] = d.pick([0, 1, 127, 128, 255, raw[p] ^ 1 << d.below(8)])
    fs.writeFileSync(file, raw); return `bytes ${places}`
  }
  const some = (b, named) => { const list = places(b, named); const n = 1 + d.below(6); return Array.from({ length: n }, () => damage(b, d, list)).join(', ') }
  if (!file.endsWith('.mca')) {
    const packed = raw[0] === 31; const b = packed ? zlib.gunzipSync(raw) : raw
    const what = some(b); fs.writeFileSync(file, packed ? zlib.gzipSync(b) : b); return what
  }
  const chunks = []
  for (let i = 0; i < 1024 && raw.length >= 8192; i++) if (raw.readUInt32BE(i * 4)) chunks.push(i)
  if (!chunks.length) return ''
  const done = []; let end = Math.ceil(raw.length / 4096); const parts = [raw, Buffer.alloc(end * 4096 - raw.length)]
  for (let k = 0; k < 4; k++) {
    const i = d.pick(chunks); const from = (raw.readUInt32BE(i * 4) >>> 8) * 4096
    if (from >= raw.length || raw[from + 4] !== 2) continue
    const b = zlib.inflateSync(raw.subarray(from + 5, from + 4 + raw.readUInt32BE(from)))
    done.push(`chunk ${i}: ${some(b)}`)
    const z = zlib.deflateSync(b); const n = Math.ceil((z.length + 5) / 4096); const s = Buffer.alloc(n * 4096)
    s.writeUInt32BE(z.length + 1, 0); s[4] = 2; z.copy(s, 5); parts.push(s); raw.writeUInt32BE(end * 256 + n, i * 4); end += n
  }
  fs.writeFileSync(file, Buffer.concat(parts)); return done.join('; ')
}

const TILES = `chest barrel furnace[lit=true] blast_furnace smoker hopper dropper dispenser crafter brewing_stand beacon spawner trial_spawner vault jukebox lectern
 oak_sign oak_hanging_sign campfire[lit=true] conduit beehive bell enchanting_table ender_chest decorated_pot chiseled_bookshelf suspicious_sand sculk_sensor
 calibrated_sculk_sensor sculk_shrieker sculk_catalyst creaking_heart daylight_detector comparator command_block repeating_command_block structure_block jigsaw shulker_box
 red_banner player_head end_gateway end_portal moving_piston oak_shelf copper_golem_statue`.split(/\s+/)
const MOBS = `pig cow sheep wolf cat villager wandering_trader zombie zombie_villager skeleton creeper enderman bee fox panda llama trader_llama horse skeleton_horse camel goat axolotl frog
 tadpole allay warden piglin hoglin zoglin strider ghast phantom slime magma_cube shulker evoker vindicator pillager ravager witch vex guardian squid dolphin turtle cod pufferfish rabbit
 parrot chicken armadillo sniffer breeze bogged iron_golem snow_golem copper_golem creaking item experience_orb tnt falling_block arrow trident fireball small_fireball wither_skull splash_potion lingering_potion
 ender_pearl eye_of_ender firework_rocket fishing_bobber oak_boat oak_chest_boat minecart chest_minecart hopper_minecart furnace_minecart tnt_minecart spawner_minecart command_block_minecart armor_stand
 item_frame painting leash_knot area_effect_cloud lightning_bolt end_crystal block_display text_display item_display interaction marker evoker_fangs llama_spit shulker_bullet wind_charge
 ominous_item_spawner mannequin nautilus happy_ghast`.split(/\s+/)

/** A world with one of everything. */
async function made (format) {
  const s = new Server(`damaged-${format}`)
  await s.start({ props: { 'chunk-format': format, 'spawn-protection': '0', 'difficulty': 'normal' } })
  const b = await join(s.port, 'Rita')
  const say = async line => { s.type(line); await sleep(4) }
  await say('gamemode creative Rita'); await say('gamerule spawn_mobs false'); await say('forceload add -16 -16 31 31')
  let i = 0
  for (const t of TILES) { await say(`setblock ${i % 12 * 2 - 12} ${-59 + Math.floor(i / 12) * 2} 8 ${t}`); i++ }
  for (const m of MOBS) { await say(`summon ${m} ${i % 14 - 7} -60 ${i % 9 - 12} {NoAI:${i % 3 ? 0 : 1}b,Invulnerable:1b}`); i++ }
  for (const line of [
    'data merge block -12 -59 8 {Items:[{Slot:0b,id:"minecraft:diamond_sword",count:1,components:{"minecraft:damage":5,"minecraft:enchantments":{"minecraft:sharpness":3}}},{Slot:4b,id:"minecraft:bundle",count:1,components:{"minecraft:bundle_contents":[{id:"stone",count:5}]}}]}',
    'data merge block -8 -59 8 {Items:[{Slot:0b,id:"minecraft:iron_ore",count:9},{Slot:1b,id:"minecraft:coal",count:9}]}',
    'give Rita potion[potion_contents={potion:"strength",custom_effects:[{id:"speed",amplifier:3,duration:600}]}] 2', 'give Rita firework_rocket 5', 'give Rita filled_map 1', 'give Rita crossbow[charged_projectiles=[{id:"arrow"}]]',
    'effect give Rita speed 1000 3', 'effect give Rita absorption 1000 2', 'effect give @e[type=pig] poison 1000 1', 'xp add Rita 50 levels',
    'item replace entity Rita armor.head with diamond_helmet[enchantments={respiration:3}]', 'attribute Rita max_health base set 30',
    'time set 5000', 'weather thunder', 'scoreboard objectives add kills dummy', 'scoreboard players set Rita kills 42', 'bossbar add my:bar "Bar"', 'team add red', 'team join red Rita',
    'worldborder set 5000 100', 'data merge storage my:box {a:5}', 'schedule function a:b 100', 'spawnpoint Rita 1 -60 1', 'tick rate 20', 'setblock 6 -60 6 water', 'setblock 5 -60 6 redstone_wire', 'summon horse 0 -60 0 {Passengers:[{id:"pig"}],Tame:1b,SaddleItem:{id:"saddle",count:1}}',
  ]) await say(line)
  await sleep(1500); await say('save-all flush'); await sleep(500)
  b.close?.(); const r = await s.stop('SIGTERM', 40000)
  // A misspelt name would be missing from every world.
  const wrong = [...new Set(s.log.match(/(Can't find element|Unknown (item|block|entity)).*/g) ?? [])]; if (wrong.length) throw new Error(`not in the world: ${wrong.join('; ')}`)
  if (r.code !== 0) throw new Error(`the whole world could not be made: ${r.code}\n${s.log.slice(-3000)}`)
  return s.dir
}

const filesIn = dir => fs.readdirSync(dir, { withFileTypes: true }).flatMap(e => e.isDirectory() ? filesIn(path.join(dir, e.name)) : [path.join(dir, e.name)])
const wanted = f => /\.(dat|mca|mcs|json)$/.test(f) && fs.statSync(f).size > 0

async function round (n, from, format) {
  const d = dice(n); const s = new Server(`damaged-${format}-${n % AT_ONCE}`)
  fs.rmSync(s.dir, { recursive: true, force: true }); fs.cpSync(from, s.dir, { recursive: true }); fs.rmSync(path.join(s.dir, 'crash-reports'), { recursive: true, force: true })
  const props = path.join(s.dir, 'server.properties'); fs.writeFileSync(props, fs.readFileSync(props, 'utf8').replace(/^server-port=.*/m, `server-port=${await freePort()}`))
  const files = filesIn(s.dir).filter(wanted); const what = []
  // The rare kinds of files as often as the many of one kind.
  const kinds = [...new Set(files.map(f => path.basename(path.dirname(f)) + path.extname(f)))]
  if (!only) for (let k = 0; k < 3; k++) { const kind = format === 'compact' && d.below(2) ? 'region.mcs' : d.pick(kinds); const f = d.pick(files.filter(f => path.basename(path.dirname(f)) + path.extname(f) === kind)); try { what.push(`${path.relative(s.dir, f)}: ${damageFile(f, d)}`) } catch (e) { if (!(e instanceof RangeError) && !/type|incorrect|unexpected/.test(e.message)) throw e } }
  // The report knows where the program was loaded, which makes names of the addresses.
  const loaded = () => { try { const dir = path.join(s.dir, 'crash-reports'); return fs.readFileSync(path.join(dir, fs.readdirSync(dir)[0]), 'utf8').split('\n').find(l => l.includes('loaded at')) + '\n' } catch { return '' } }
  const bad = (how, at = s.log.indexOf('blood trap')) => ({ n, how, what, trap: at < 0 ? s.log.slice(-1500) : s.log.slice(at, at + 1200) + loaded() })
  try { await s.start({ keep: true }) } catch (e) { if (s.code === undefined) { s.proc.kill('SIGKILL'); return bad('no start in 10 s') }
    // Its last words may still be on their way.
    await sleep(100); return s.log.includes('blood trap') || s.signal ? bad('trapped at the start') : s.log.includes('FAILED TO BIND') ? bad('no port') : !/^bmc:/m.test(s.log) && !s.log.includes('incompatible version') ? bad('refused without a reason', 0) : { refused: (s.log.trim().split('\n').findLast(l => l.startsWith('bmc:')) ?? `no reason given, code ${s.code}`).replace(/^\[.*?\]: /, '').slice(0, 160) } }
  let much = ''
  try {
    const b = await join(s.port, 'Rita')
    for (let t = 0; t < 15 && !much; t++) { await sleep(100); if (b.packets.length > 100000) much = 'sends without end' }
    if (much) { const kinds = {}; for (const p of b.packets) kinds[p.name] = (kinds[p.name] ?? 0) + 1; much += ' ' + JSON.stringify(kinds).slice(0, 600) }
    b.close?.(); b.packets.length = 0
  } catch {}
  if (s.log.length > 3e6) much = 'logs without end'
  // What a server that will not stop is at, whoever is not just waiting first. A busy disk may take many seconds for the files.
  let threads = []
  const late = setTimeout(() => { try { for (const t of fs.readdirSync(`/proc/${s.pid}/task`)) { const at = `/proc/${s.pid}/task/${t}`; threads.push(`${fs.readFileSync(at + '/comm', 'utf8').trim()} ${fs.readFileSync(at + '/stat', 'utf8').split(') ')[1].split(' ').filter((_, i) => [0, 11, 12].includes(i)).join(' ')} ${fs.readFileSync(at + '/wchan', 'utf8')}\n`) } } catch {} }, 35000)
  const r = await s.stop('SIGTERM', 40000); clearTimeout(late); s.log += threads.sort((a, b) => /futex/.test(a) - /futex/.test(b)).join('')
  if (s.log.includes('blood trap')) return bad('trapped')
  if (much) return bad(much, Math.max(0, s.log.length - 1500))
  if (r.signal) return bad(`ended by ${r.signal}`)
  for (const l of new Set(s.log.split('\n').filter(l => /\] \[(WARN|ERROR)\]|\] \[(WARN|ERROR)\]:/.test(l) && !/INSECURE|no attempt|While this makes|To change this/.test(l)).map(l => l.replace(/^.*?\]: /, '').replace(/[-\d.]+/g, 'N').slice(0, 90)))) said.set(l, (said.get(l) ?? 0) + 1)
  return {}
}

/** Keeps the folder of a find, to open it again; nobody else has just that world. */
function keepFound (k, n) {
  if (found.length > 20) return
  const base = path.dirname(new Server('x').dir); const to = path.join(base, `found-${seed}-${n}`)
  fs.rmSync(to, { recursive: true, force: true }); fs.renameSync(path.join(base, `damaged-${format}-${k}`), to)
}

process.setMaxListeners(0)
const start = Date.now(); const found = []; const refused = new Map(); const said = new Map(); let rounds = 0
const world = only ? path.resolve(only) : await made(format)
if (only) { const r = await round(0, world, format); if (r.how) found.push(r); rounds++ } else {
  await Promise.all(Array.from({ length: AT_ONCE }, async (_, k) => {
    // Each has its own folder: k, k + AT_ONCE, ...
    for (let n = k; Date.now() - start < seconds * 1000; n += AT_ONCE) { const r = await round(n, world, format); rounds++; if (r.refused) refused.set(r.refused, (refused.get(r.refused) ?? 0) + 1); if (r.how) { found.push(r); keepFound(k, n) } }
  }))
}
const kinds = new Map()
for (const f of found) { const key = `${f.how}: ${f.trap.split('\n').find(l => l.startsWith('blood trap')) ?? ''}`.replace(/\d{2,}/g, 'N'); kinds.set(key, [...kinds.get(key) ?? [], f]) }
for (const [key, list] of kinds) console.log(`FOUND ${list.length} x ${key}\n  round ${list[0].n}: ${list[0].what.join('\n    ')}\n  ${list[0].trap.split('\n').slice(0, 40).join('\n  ')}`)
// What the server said about the damage: with nothing here the damage was not where it reads.
for (const [what, n] of [...said].sort((a, b) => b[1] - a[1]).slice(0, 12)) console.log(`SAID in ${n}: ${what}`)
for (const [why, n] of refused) console.log(`REFUSED ${n} x ${why}`)
console.log(`${rounds - found.length} / ${rounds} damaged worlds were opened or refused in order, seed ${seed}`)
process.exit(found.length || rounds < 1 ? 1 : 0)
