#!/usr/bin/env node
// Plays vanilla's recorded commands on the running server, from the console, over RCON and as players, and compares what
// everyone is told and the blocks afterwards. See README.md; run.sh runs it on a rented machine.
//   replay.mjs --bin bmc --data bmc.dat --scenes live.json.gz --dir DIR [--ports 28100] [--only group,scene] [--at-once 8] [--off] [--show N] [--json FILE]
import crypto from 'crypto'
import fs from 'fs'
import net from 'net'
import path from 'path'
import zlib from 'zlib'
import { testFiles } from './tests.mjs'
import { Bot } from '../bot.mjs'
import * as P from '../lib/packets.mjs'
import { Reader, Writer } from '../lib/wire.mjs'
import { Server } from '../play/server.mjs'
import { parse, print, readTag } from './nbt.mjs'
import { plain, setWords } from './text.mjs'
import { lookAt } from './turn.mjs'
import { ending, unlike } from './unlike.mjs'

const arg = (name, other) => { const i = process.argv.indexOf(name); return i < 0 ? other : process.argv[i + 1] }
const has = name => process.argv.includes(name)
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
const { words, tests, scenes } = JSON.parse(zlib.gunzipSync(fs.readFileSync(arg('--scenes'))))
setWords(words)
const only = arg('--only', '').split(',').filter(Boolean)
const chosen = scenes.filter(s => !only.length || only.includes(s.group) || only.includes(s.name))
if (!chosen.length) { console.error('no such scene'); process.exit(2) }
const dir = path.resolve(arg('--dir', 'replay')), firstPort = Number(arg('--ports', 28100)), atOnce = Number(arg('--at-once', 8)), show = Number(arg('--show', 2))
// With --off one command in ten is left out, and every scene has to notice.
const off = has('--off')
const DIMS = ['overworld', 'the_nether', 'the_end'], MODES = ['survival', 'creative', 'adventure', 'spectator']
const FIRST_TIME = 5000
/// A place no scene looks at.
const BARREL = '100 -40 100'

/// Older servers cannot be told which numbers to draw.
const feeds = fs.readFileSync(arg('--bin')).includes('BMC_DRAWS')
/// A command as it is typed here.
const sent = r => named(r).replace(/\b10\.0\.0\.(?=\d)/g, '127.0.0.')
/// Two selectors take the first of several at one spot. Players in the air change places there in each tick, in vanilla too (see
/// unlike.mjs), in the recording there is none: so these say by name whom they mean, and the answer and all after it are compared.
const FIRST = new Map([['tag @n[x_rotation=..48,dx=1] add b', 'tag Alice add b'], ['tag @e[level=..9,nbt=!{Tags:["b"]},limit=1] add b', 'tag Bob add b']])
const named = r => FIRST.get(r.text) ?? r.text

/// The id of a player on a server in offline mode.
function offlineId (name) {
  const h = crypto.createHash('md5').update(`OfflinePlayer:${name}`).digest()
  h[6] = h[6] & 15 | 48; h[8] = h[8] & 63 | 128
  return h.toString('hex').replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, '$1-$2-$3-$4-$5')
}
const ints = id => { const b = Buffer.from(id.replace(/-/g, ''), 'hex'); return [0, 4, 8, 12].map(i => b.readInt32BE(i)) }
const idOf = list => { const b = Buffer.alloc(16); list.forEach((x, i) => b.writeInt32BE(x, 4 * i)); return b.toString('hex').replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, '$1-$2-$3-$4-$5') }

/// Coordinates that commands do not move to the middle of the block, as they do with whole numbers.
const exact = at => at.map(v => /[.e]/.test(String(v)) ? v : `${v}.0`).join(' ')

const sortedNames = t => t.replace(/(player\(s\): )([\w, ]+)/g, (_, a, b) => a + b.split(', ').sort().join(', '))
/// Waypoints go by the entities' numbers in vanilla's hash set, but by age in the recording's: the same ones, in any order.
const sortedWaypoints = t => t.replace(/(waypoint\(s\) in [\w:]+: )(.+)/g, (_, a, b) => a + b.split(', ').sort().join(', '))
  .replace(/(?<=commands\.waypoint\.list\.success",with:\[.*)\{click_event.*/s, l => l.replaceAll('{color:"gray",text:", "}', '').replace('],text:""}', '').split(/(?=\{click_event)/).map(e => e.replace(/[,\[\]{}" ]+$/, '')).sort().join('|'))
/// The setup keeps players off the locator bar by a range of 0, see `begin`.
const fullRange = t => t.replace(/(\{id: "minecraft:waypoint_transmit_range", (?:modifiers: \[[^\]]*\], )?base: )0\.0d/g, (_, a) => `${a}6.0E7d`)
const sortedAttributes = t => t.replace(/(?:\{id: "[^"]*", modifiers: \[[^\]]*\], base: [^,{}\]]*\}(?:, )?)+/g, all => all.match(/\{id: "[^"]*", modifiers: \[[^\]]*\], base: [^,{}\]]*\}/g).sort().join(', '))
const plainAttributes = t => t.replace(/\{id: "[^"]*", base: [^,{}\]]*\}(, )?/g, '').replace(/\}, \]/g, '}]')

/// How high a standing player's eyes are, a float.
const EYES = Math.fround(1.62)

/// What a mob got by lot when it came: how far it sees, its hand, its voice, whether it breaks doors; and the push and turn of an
/// item that falls, which has never moved here either.
const born = t => t.split(/(?<= has the following entity data: )/).map(e => /Item: \{/.test(e) && PUSHED.test(e) ? e.replace(PUSHED, 'Motion: <drawn>').replace(/Rotation: \[[^\]]*\]/, 'Rotation: <drawn>') : e).join('')
  .replace(/amount: [^,}]+(?=, id: "minecraft:random_spawn_bonus")/g, 'amount: <drawn>').replace(/(LeftHanded|CanBreakDoors): [01]b/g, '$1: <drawn>').replace(/sound_variant: "[^"]*"/g, 'sound_variant: <drawn>')
  // A summoned zombie comes with one of these in one of a hundred cases.
  .replace(/, equipment: \{mainhand: \{count: 1, id: "minecraft:iron_(sword|spear|shovel)"\}\}|equipment: \{mainhand: \{count: 1, id: "minecraft:iron_(sword|spear|shovel)"\}\}, /g, '')

/// What goes on with players, who tick here and not in the recording: they fall, learn recipes by what they hold and get used
/// to wardens, their effects run out, and their clients turn within one circle.
function lived (vanilla, ours) {
  const clean = t => t.split(/(?<= has the following entity data: )/).map(e => {
    if (/^\[-?[\dE.-]+f, -?[\dE.-]+f\]/.test(e)) e = e.replace(/^\[(\S+)f, (\S+)f\]/, (_, y, p) => `[${turn(y)}f, ${turn(p)}f]`)
    if (!/playerGameType: /.test(e)) return e
    return e.replace(/\bMotion: \[[^\]]*\]/, 'Motion: <lived>').replace(/fall_distance: [^,}]+/, 'fall_distance: <lived>').replace(/OnGround: [01]b/, 'OnGround: <lived>').replace(/\bFire: -?\d+s/, 'Fire: <lived>')
      // The setup's /gamemode leaves none behind where it was the same before, and its /tp into the Nether says where from.
      .replace(/previousPlayerGameType: \d+, /, '').replace(/(, )?entered_nether_pos: \[[^\]]*\]/, '')
      .replace(/ticks_since_last_warning: \d+/, 'ticks_since_last_warning: <lived>').replace(/(toBeDisplayed|recipes): \[[^\]]*\]/g, '$1: <lived>')
      .replace(/\bRotation: \[(\S+)f, (\S+)f\]/, (_, y, p) => `Rotation: [${turn(y)}f, ${turn(p)}f]`)
  }).join('')
  // Players who live on push what stands beside them, by 0.05 at most a time, and it adds up where time stands still; in the recording nobody pushes.
  const still = 'Motion: [0.0d, 0.0d, 0.0d]', parts = vanilla.split(/(?<= has the following entity data: )/)
  ours = ours.split(/(?<= has the following entity data: )/).map((e, i) => parts[i]?.includes(still) ? e.replace(/Motion: \[-?\d\.\d+(?:E-\d+)?d, 0\.0d, -?\d\.\d+(?:E-\d+)?d\]/, still) : e).join('')
  const v = clean(vanilla), left = [...v.matchAll(/duration: (\d+)/g)].map(m => Number(m[1]))
  let n = 0
  return [v, clean(ours).replace(/duration: (\d+)/g, (all, d) => { const was = left[n++]; return was >= d && was - d < 20000 ? `duration: ${was}` : all })]
}
const turn = a => { let x = Number(a) % 360; if (x >= 180) x -= 360; if (x < -180) x += 360; return Math.fround(x) + 0 }

/// What /give shows as thrown at somebody's feet (it can't be picked up) flies where they look, but for a push by lot: up to 0.02 to
/// the sides and 0.1 up or down. Where both are within that of one throw, ours is taken for vanilla's.
/// What did not fit flies the same way, and belongs to them.
const THROWN = /PickupDelay: 32767s|Owner: \[I; /
function thrown (vanilla, ours) {
  const v = vanilla.split(/(?<= has the following entity data: )/), o = ours.split(/(?<= has the following entity data: )/)
  if (v.length !== o.length) return ours
  const push = /Motion: \[(\S+)d, (\S+)d, (\S+)d\]/, turned = /Rotation: \[[^\]]*\]/
  return o.map((e, i) => {
    const a = push.exec(v[i]), b = push.exec(e)
    if (!a || !b || !THROWN.test(v[i]) || !THROWN.test(e)) return e
    if ([0.0401, 0.2001, 0.0401].some((most, k) => Math.abs(a[k + 1] - b[k + 1]) > most)) return e
    return e.replace(push, a[0]).replace(turned, turned.exec(v[i])[0])
  }).join('')
}

const PUSHED = /Motion: \[-?\d\.[\dE-]+d, 0\.2d, -?\d\.[\dE-]+d\]/

/// The scores of one name, in one order: as text, or as components of which each has its line.
const sortedScores = t => t.replace(/(?<= score\(s\):)(\n?\[.*?\]: -?\d+)+/g, all => all.match(/\[.*?\]: -?\d+/g).sort().join('\n'))
  .replace(/(^.*"commands\.scoreboard\.players\.list\.entity\.entry".*\n?)+/gm, all => all.split('\n').filter(Boolean).sort().join('\n') + '\n')

class Listener extends Bot {
  constructor (o) { super({ viewDistance: 7, ...o }); this.patience = 30000; this.heard = []; this.pongs = new Set() }
  _handle (state, name, decoded, entry, raw) {
    if (state === 'play') {
      if (name === 'system_chat') { const r = new Reader(raw.payload); const t = readTag(r); this.heard.push({ text: t, overlay: r.bool() }) }
      else if (name === 'disguised_chat') { const r = new Reader(raw.payload); const t = readTag(r); this.heard.push({ chat: r.varint() - 1, text: t, sender: readTag(r), target: r.bool() ? readTag(r) : null }) }
      else if (name === 'player_chat' && decoded) this.heard.push({ chat: decoded.chatType.chatType, text: chatText(raw.payload), sender: chatNames(raw.payload)[0], target: chatNames(raw.payload)[1] })
      else if (name === 'set_health' && decoded) this.health = decoded.health
      else if (name === 'pong_response') this.pongs.add(decoded.time)
      else if (name === 'player_look_at' && this.lastPosition) {
        const r = new Reader(raw.payload), eyes = r.varint() === 1, at = this.lastPosition
        Object.assign(at, lookAt({ x: at.x, y: at.y + (eyes ? EYES : 0), z: at.z }, { x: r.f64(), y: r.f64(), z: r.f64() }))
        // A client tells where it looks now with its next tick.
        this.send('play', 'move_player_rot', P.movePlayerRot(at.yaw, at.pitch, 0))
        this.answered = true
      } else if (name === 'player_rotation' && this.lastPosition) {
        const r = new Reader(raw.payload), at = this.lastPosition, yaw = r.f32(), turns = r.bool(), pitch = r.f32(), tilts = r.bool()
        at.yaw = Math.fround(turns ? at.yaw + yaw : yaw)
        at.pitch = Math.max(-90, Math.min(90, Math.fround(tilts ? at.pitch + pitch : pitch)))
        this.send('play', 'move_player_rot', P.movePlayerRot(at.yaw, at.pitch, 0))
        this.answered = true
      }
    }
    super._handle(state, name, decoded, entry, raw)
    if (this.settled) this.packets.length = 0
  }
  async fence () {
    const at = BigInt(crypto.randomInt(2 ** 47))
    this.send('play', 'ping_request', P.pingRequest(at))
    const end = Date.now() + 30000
    while (!this.pongs.delete(at)) { if (this.closed) return false; if (Date.now() > end) throw new Error(`${this.name} gets no answer`); await sleep(1) }
    return true
  }
  run (text) { const w = new Writer(); w.string(text, 32767); this.send('play', 'chat_command', w) }
}
/// The text and the names in a `player_chat` with their number types.
function chatParts (payload) {
  const r = new Reader(payload)
  r.varint(); r.uuid(); r.varint(); if (r.bool()) r.pos += 256
  const said = r.string(256); r.i64(); r.i64()
  for (let n = r.varint(); n > 0; n--) if (r.varint() === 0) r.pos += 256
  const shown = r.bool() ? readTag(r) : ['S', said]
  if (r.varint() === 2) r.byteArray()
  r.varint()
  return { shown, sender: readTag(r), target: r.bool() ? readTag(r) : null }
}
const chatText = p => chatParts(p).shown
const chatNames = p => { const c = chatParts(p); return [c.sender, c.target] }

class Rcon {
  constructor (port) { this.waiting = []; this.buf = Buffer.alloc(0); this.s = net.connect(port, '127.0.0.1'); this.s.setNoDelay(true); this.s.on('error', () => {}); this.s.on('data', d => this.feed(d)); this.s.on('close', () => { for (const w of this.waiting) w.no(new Error('RCON was closed')) }) }
  feed (d) {
    this.buf = Buffer.concat([this.buf, d])
    while (this.buf.length >= 4 && this.buf.length >= 4 + this.buf.readInt32LE(0)) {
      const n = this.buf.readInt32LE(0), id = this.buf.readInt32LE(4), text = this.buf.subarray(12, 2 + n)
      this.buf = this.buf.subarray(4 + n)
      // An answer comes in pieces of 4096 bytes; a second command sent with it marks the end.
      const w = this.waiting[0]
      if (w && id === w.end) { this.waiting.shift(); w.yes(Buffer.concat(w.got).toString()) } else w?.got.push(text)
    }
  }
  send (id, kind, text) { const t = Buffer.from(text), b = Buffer.alloc(14 + t.length); b.writeInt32LE(10 + t.length, 0); b.writeInt32LE(id, 4); b.writeInt32LE(kind, 8); t.copy(b, 12); this.s.write(b) }
  ask (text, kind = 2) {
    this.next = (this.next ?? 0) + 2
    const id = this.next
    return new Promise((yes, no) => {
      const late = setTimeout(() => no(new Error(`RCON does not answer /${text}`)), 120000)
      this.waiting.push({ end: id + 1, got: [], yes: v => { clearTimeout(late); yes(v) }, no: e => { clearTimeout(late); no(e) } })
      this.send(id, kind, text); this.send(id + 1, 2, 'zz')
    })
  }
}

/// Ids drawn at random are bound to vanilla's as they turn up: the same one must then always be meant.
class Ids {
  constructor () { this.there = new Map(); this.here = new Map() }
  bind (vanilla, ours) { this.there.set(vanilla, ours); this.here.set(ours, vanilla) }
  static split (s) {
    const ids = []
    const shape = s.replace(/\[I; ?(-?\d+), ?(-?\d+), ?(-?\d+), ?(-?\d+)\]|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/g, (m, a, b, c, d) => { ids.push(a === undefined ? m : idOf([a, b, c, d].map(Number))); return '<id>' })
    return { ids, shape }
  }
  same (vanilla, ours) {
    if (vanilla === ours) return true
    const v = Ids.split(vanilla), o = Ids.split(ours)
    if (v.shape !== o.shape || v.ids.length !== o.ids.length) return false
    for (let i = 0; i < v.ids.length; i++) if ((this.there.get(v.ids[i]) ?? o.ids[i]) !== o.ids[i] || (this.here.get(o.ids[i]) ?? v.ids[i]) !== v.ids[i]) return false
    for (let i = 0; i < v.ids.length; i++) this.bind(v.ids[i], o.ids[i])
    return true
  }
}

class Play {
  constructor (scene, port) { this.scene = scene; this.port = port; this.ids = new Ids(); this.right = 0; this.wrong = []; this.left = new Map() }

  async begin () {
    const { scene } = this, home = path.join(dir, scene.name), flags = scene.flags
    fs.rmSync(home, { recursive: true, force: true })
    const pack = path.join(home, 'world/datapacks/live')
    const write = (file, text) => { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, text) }
    write(path.join(pack, 'pack.mcmeta'), JSON.stringify({ pack: { description: 'live', min_format: [100, 0], max_format: [200, 0] } }))
    for (const [id, lines] of Object.entries(scene.functions)) write(path.join(pack, `data/${id.replace(':', '/function/')}.mcfunction`), lines.join('\n'))
    for (const [id, of] of Object.entries(scene.tags)) write(path.join(pack, `data/${id.replace(':', '/tags/function/')}.json`), JSON.stringify({ values: of }))
    if (scene.runs.some(r => /\btest /.test(r.text))) for (const [file, what] of testFiles(tests)) write(path.join(pack, file), what)
    write(path.join(home, 'ops.json'), JSON.stringify(scene.players.filter(p => p.level > 0).map(p => ({ uuid: offlineId(p.name), name: p.name, level: p.level, bypassesPlayerLimit: false }))))
    write(path.join(home, 'eula.txt'), 'eula=true\n')
    // Who is not here was here before, as in the recording: nobody outside is asked for them, and their names keep their capitals.
    const named = new Set(scene.runs.flatMap(r => [...r.text.matchAll(/\b(?:op|deop|ban|pardon|whitelist add|whitelist remove) ([A-Z]\w*)/g)].map(m => m[1])))
    write(path.join(home, 'usercache.json'), JSON.stringify([...named].map(name => ({ uuid: offlineId(name), name, expiresOn: '2099-01-01 00:00:00 +0000' }))))
    const props = {
      'server-ip': '127.0.0.1', ...(has('--slow') ? { 'max-tick-time': -1 } : {}), 'server-port': this.port, 'online-mode': false, 'white-list': false, 'spawn-protection': 0, gamemode: flags.forced ? MODES[flags.forced] : 'survival', difficulty: 'normal', 'allow-flight': true, 'enforce-secure-profile': false,
      'level-type': 'minecraft\\:flat', 'level-seed': '1234567890123', 'generate-structures': false, 'view-distance': 7, 'simulation-distance': 4, 'pause-when-empty-seconds': 0, 'force-gamemode': !!flags.forced, 'enable-rcon': true, 'rcon.port': this.port + 100, 'rcon.password': 'x',
      'broadcast-rcon-to-ops': flags.rconops === 'true', 'broadcast-console-to-ops': flags.tellops === 'true', 'command-spam-threshold-seconds': 0, 'chat-spam-threshold-seconds': 0, 'max-players': 20
    }
    write(path.join(home, 'server.properties'), Object.entries(props).map(([k, v]) => `${k}=${v}\n`).join(''))
    // The numbers commands drew in the recording. Every command that has some is there each time, with or without.
    const drew = new Set(scene.runs.filter(r => r.draws?.length).map(r => r.text))
    write(path.join(home, 'draws.txt'), scene.runs.filter(r => drew.has(r.text)).map(r => [`run ${sent(r)}`, ...(r.draws ?? [])].join('\n')).join('\n'))
    this.server = new Server({ bin: path.resolve(arg('--bin')), data: path.resolve(arg('--data')), dir: home, port: this.port })
    this.server.args = ['--session-server', 'http://127.0.0.1:1']
    if (feeds) this.server.env = { BMC_DRAWS: path.join(home, 'draws.txt') }
    await this.server.start({}, { keep: true })
    this.rcon = new Rcon(this.port + 100)
    await this.rcon.ask('x', 3)
    const must = async (text, but) => { const from = Date.now(), said = await this.rcon.ask(text); if (has('--talk')) console.log(`${Date.now() - from} ms ${text} => ${said}`); if (/<--\[HERE\]|^(Unknown|Incorrect|No |Too many|Unable|Could not|Expected|Invalid|That |An unexpected|Can't|Cannot|Failed|Not )/m.test(said) && !but?.test(said)) throw new Error(`setting up: /${text.slice(0, 200)} says: ${said.slice(0, 300)}`); return said }
    this.must = must
    // Before anyone is here no mob comes, and none may come later.
    await must('gamerule spawn_mobs false')
    // A mob goes on living under a player although time stands still, in vanilla too: a zombie would burn in the sun.
    if (scene.runs.some(r => /\bride (@[aps]\S*|\w+) mount @\S*zombie/.test(r.text)) && !/weather|thunder/.test(JSON.stringify(scene.runs))) {
      await must('weather rain 1000000'); await sleep(2500)
    }
    await must('tick freeze')
    // What has its place in the End, and what falls from blocks that go, is not in the recording.
    if (!scene.runs.some(r => /gamerule (minecraft:)?block_drops/.test(r.text))) await must('gamerule block_drops false')
    this.bots = []
    for (const p of scene.players) {
      const b = new Listener({ host: '127.0.0.1', port: this.port, name: p.name, localAddress: `127.0.0.${7 + this.bots.length}` })
      this.bots.push(b)
      await b.login()
      b.settled = true
      await b.fence()
    }
    // Where the ticks themselves are asked about they go on, as in the recording, and no mob may come.
    if (scene.runs.some(r => /\btick /.test(r.text))) { await must('gamerule advance_time false'); await must('tick unfreeze') }
    // The recording's world is made without generation, so nothing lives in it. Here new chunks bring their first animals, as
    // they should (striders in the Nether), also after the setup's /kill: the rule stays off, and where a scene uses it until the end.
    else { await must('tick rate 200'); this.fast = true }
    await must('gamerule mob_drops false')
    // Players live on while the rest stands still; in the recording nobody does.
    if (!JSON.stringify(scene.runs).includes('natural_health_regeneration')) await must('gamerule natural_health_regeneration false')
    await must('gamerule max_block_modifications 2000000')
    await must('setworldspawn 0 0 0')
    for (const d of [1, 2]) { await must(`execute in ${DIMS[d]} run forceload add -64 -64 79 79`); await this.until(`execute in ${DIMS[d]} if loaded -64 0 -64 if loaded 79 0 79 if loaded 0 0 0`) }
    // The chunks -7 to 7 are there, in the recording -8 to 7, of which /execute if loaded sees those that tick, -4 to 4.
    await this.until('fill -112 -64 -112 127 -61 127 air strict', /Successfully|No blocks/)
    for (const d of [1, 2]) await must(`execute in ${DIMS[d]} run fill -32 0 -32 47 90 47 air strict`, /No blocks/)
    // The recording has plains everywhere, and desert from x = 64 on.
    for (let y = -64; y < 320; y += 64) await must(`fillbiome 64 ${y} -112 127 ${y + 63} 127 minecraft:desert`)
    for (const d of [1, 2]) for (const [a, b, what] of [[-64, 63, 'plains'], [64, 79, 'desert']]) for (let y = 0; y < 256; y += 64) await must(`execute in ${DIMS[d]} run fillbiome ${a} ${y} -64 ${b} ${y + 63} 79 minecraft:${what}`)
    await must('gamerule max_block_modifications 32768')
    await must('kill @e[type=!player]', /No entity/)
    for (const clock of ['overworld', 'the_end']) await must(`time of ${clock} set 0`)
    for (const p of scene.players) {
      await must(`execute in ${DIMS[p.dim]} run tp ${p.name} ${exact(p.at)} ${p.turn.join(' ')}`)
      await must(`gamemode ${MODES[p.mode]} ${p.name}`)
      // In the recording players came without the server noticing that they transmit; /waypoint modify put them on the list.
      await must(`attribute ${p.name} minecraft:waypoint_transmit_range base set 0`)
    }
    scene.players.forEach((p, i) => this.ids.bind(scene.beings[i], offlineId(p.name)))
    for (const s of scene.setup) if (s.before === 0) await this.step(s)
    if (this.fast && JSON.stringify(scene.runs).includes('spawn_mobs')) await must('gamerule spawn_mobs true')
    const now = await must('time query gametime', /game time/)
    this.time = Number(/\d+/.exec(now)?.[0])
    this.begun = Date.now()
    if (!this.time) throw new Error(`setting up: /time query gametime says: ${now}`)
    await this.shield(true)
    await this.quiet()
    // The setup's /tp has put them on the ground; in the recording nobody has stood anywhere yet.
    scene.players.forEach((p, i) => this.bots[i].send('play', 'move_player_rot', P.movePlayerRot(p.turn[0], p.turn[1], 0)))
    await this.quiet()
  }
  async until (test, sign = /Test passed/) { const end = Date.now() + 60000; for (;;) { const said = await this.rcon.ask(test); if (sign.test(said)) return; if (Date.now() > end) throw new Error(`setting up: /${test} says: ${said}`); await sleep(20) } }

  async step (s) {
    const inside = s.dim ? `execute in ${DIMS[s.dim]} run ` : ''
    const who = i => i < this.scene.players.length ? this.scene.players[i].name : this.scene.beings[i]
    if (s.do === 'entity') {
      // It gets the id it has in the recording; those that commands summon have others here.
      this.ids.bind(this.scene.beings[s.being], this.scene.beings[s.being])
      const id = `UUID:[I;${ints(this.scene.beings[s.being]).join(',')}]`
      await this.must(`${inside}summon ${s.type} ${exact(s.at)} {${id}${s.nbt === '{}' ? '' : `,${s.nbt.slice(1)}`}${s.nbt === '{}' ? '}' : ''}`)
    } else if (s.do === 'block') await this.must(`${inside}setblock ${s.at} ${s.state} strict`)
    else if (s.do === 'fill') await this.must(`${inside}fill ${s.box} ${s.state} strict`)
    // Things that are gone or have no such slot were left out in the recording too.
    else if (s.slot) {
      const to = `item replace ${s.do === 'slot' ? `entity ${who(s.being)}` : `block ${s.at}`} ${s.slot}`
      // More than fit on one stack no command gives, but a barrel can have them, and they can be taken from there.
      if (/can only stack up to/.test(await this.rcon.ask(`${to} with ${s.item}`))) {
        await this.must(`setblock ${BARREL} barrel{Items:[{Slot:0b,${s.stack.slice(1)}]} strict`)
        // Refused where the recording put something that has no place there.
        await this.rcon.ask(`${to} from block ${BARREL} container.0`)
        await this.must(`setblock ${BARREL} air strict`)
      }
    }
  }

  /// Everything said so far has arrived.
  async quiet () {
    const mark = `mark${crypto.randomInt(2 ** 40)}`
    this.server.proc.stdin.write(`${mark}\n`)
    await Promise.all(this.bots.map(async b => {
      if (b.closed) return
      await b.fence()
      if (b.answered) { b.answered = false; await b.fence() }
    }))
    const end = Date.now() + 30000
    while (!this.server.log.includes(`${mark}<--[HERE]`)) {
      if (this.server.ended) throw new Error(`the server has ended: ${this.server.log.slice(-700)}`)
      if (Date.now() > end) throw new Error('the console does not answer')
      await sleep(1)
    }
    const said = this.server.log; this.server.log = ''
    for (const l of said.split('\n')) if (/lost connection|disconnect|kicked/i.test(l)) (this.lost ??= []).push(l.trim())
    for (const b of this.bots) { b.old = b.heard; b.heard = [] }
    const lines = said.split('\n'), i = lines.findIndex(l => l.includes(mark))
    lines.splice(Math.max(0, i - 1), i > 0 ? 2 : 1)
    return lines
  }

  /// Whether two texts are the same; the game time counts from another start here. Attributes that a mob only has because
  /// something looked at them (vanilla makes them when asked) are left out: in the recording no mob ever ticked.
  same (vanilla, ours) {
    vanilla = vanilla.replace(/\b10\.0\.0\.(?=\d)/g, '127.0.0.')
    // All of a player, as they are told it in chat: judged as the same text on the console. How such text is coloured, other entities show.
    if ([vanilla, ours].every(t => /^\{translate:"commands\.data\.entity\.query"/.test(t) && t.includes('"playerGameType"'))) { vanilla = plain(parse(vanilla)); ours = plain(parse(ours)) }
    // Lists of names go by a hash of the ids, and those are others here.
    if (/ (whitelisted player|ban)\(s\): ?/.test(vanilla)) { vanilla = sortedNames(vanilla); ours = sortedNames(ours) }
    // Scores of one name go by a hash of addresses in vanilla, and all names by a hash that holds other ids here.
    if (/^There are \d+ tracked entity/.test(vanilla)) { [vanilla, ours] = this.namesApart(vanilla, ours) }
    if (/ has \d+ score\(s\):|players\.list\.entity\.entry/.test(vanilla)) { vanilla = sortedScores(vanilla); ours = sortedScores(ours) }
    if (/\/gamerule \(/.test(vanilla)) {
      // The recording has the experiments' rules too.
      vanilla = vanilla.replace(/max_minecart_speed\|minecraft:max_minecart_speed\|?/, '')
      vanilla = anyOrder(vanilla); ours = anyOrder(ours) }
    if (/waypoint\(s\) in |commands\.waypoint\.list\.success/.test(vanilla)) { vanilla = sortedWaypoints(vanilla); ours = sortedWaypoints(ours) }
    ours = fullRange(ours).replace('[{id: "minecraft:waypoint_transmit_range", base: 6.0E7d}]', '[]')
    if (/\{id: "[^"]*", base: /.test(vanilla + ours)) { vanilla = plainAttributes(vanilla); ours = plainAttributes(ours) }
    // They go by the addresses of vanilla's objects (`AttributeMap`), another order in each run.
    if (/\{id: "[^"]*", modifiers: \[/.test(vanilla)) { vanilla = sortedAttributes(vanilla); ours = sortedAttributes(ours) }
    if (THROWN.test(vanilla)) ours = thrown(vanilla, ours)
    if (this.ids.same(vanilla, ours)) return true
    if (/has the following entity data: \{/.test(vanilla) && this.ids.same(born(vanilla), born(ours))) { this.drawn = (this.drawn ?? 0) + 1; return true }
    if (/has the following entity data: [\[{]/.test(vanilla)) {
      const [v, o] = lived(vanilla, ours)
      if (this.ids.same(born(v), born(o))) { this.alive = (this.alive ?? 0) + 1; return true }
    }
    const moved = vanilla.replace(/(?<=\bgametime )\d+/g, n => String(Number(n) - FIRST_TIME + this.time)).replace(/\b5\d{3}(?=L?\b)/g, n => String(Number(n) - FIRST_TIME + this.time))
    return moved !== vanilla && this.ids.same(moved, ours)
  }

  /// Two lists of names with what is in both in one order, and the rest, ids not met before, as it comes.
  namesApart (vanilla, ours) {
    const names = s => { const at = s.indexOf(': '); return [s.slice(0, at), s.slice(at + 2).split(', ')] }
    const [a, there] = names(vanilla), [b, here] = names(ours)
    const known = here.map(n => this.ids.here.get(n) ?? n), rest = there.filter(n => !known.includes(n))
    return [`${a}: ${there.filter(n => known.includes(n)).sort().concat(rest).join(', ')}`, `${b}: ${known.filter(n => there.includes(n)).sort().concat(here.filter((_, i) => !there.includes(known[i]))).join(', ')}`]
  }

  /// The world here goes on between the commands, and a block set on a player hurts until it kills. In the recording nobody is hurt.
  async heal () {
    const low = this.bots.filter(b => !b.closed && b.health < 20)
    if (!low.length) return
    this.hurt = true
    if (has('--talk')) for (const b of low) console.log(`${this.scene.name}: ${b.name} has ${b.health} health: ${b.old.concat(b.heard).map(h => print(h.text)).filter(t => /death\./.test(t)).join(' ').slice(0, 300)}`)
    for (const b of low) { await this.rcon.ask(`effect give ${b.name} minecraft:instant_health 1 4`); b.health = 20 }
    const kept = this.bots.map(b => b.old)
    await this.quiet()
    this.bots.forEach((b, i) => { b.old = kept[i] })
  }

  /// Nothing in the world hurts the players between the commands, but a command that could notice why finds them without that.
  async shield (on) {
    if (this.shielded === on) return
    this.shielded = on
    // Without it a block they stand in takes half a heart every ten ticks: at 200 a second a busy machine heals too late.
    if (this.fast) await this.rcon.ask(`tick rate ${on ? 200 : 20}`)
    for (const b of this.bots) if (!b.closed) await this.rcon.ask(on ? `effect give ${b.name} minecraft:resistance infinite 255 true` : `effect clear ${b.name} minecraft:resistance`)
    await this.quiet()
  }

  /// In the recording nothing that is hurt goes away. What `/damage` destroyed here comes back; its teams
  /// and scores do not, which the recording forgets too.
  async restore (r, i) {
    const kind = /^damage @e\[type=(\w+)/.exec(r.text)?.[1]
    // Only those with a body that falls over stay in the recording; items and carts are gone there too.
    if (!kind || /^(item|minecart)$/.test(kind) || !r.tell.some(t => /damage\.success/.test(t[1]))) return
    const before = this.scene.runs.slice(0, i), from = before.findLastIndex(b => b.text.startsWith(`summon ${kind} `))
    if (from < 0) return
    for (const b of before.slice(from)) if (b.text.startsWith(`summon ${kind} `)) await this.rcon.ask(b.text)
    await this.quiet()
  }

  async one (r, i) {
    await this.compare(r, i)
    await this.restore(r, i)
    // The recording has these places without anybody asking for them.
    if (/the_(nether|end) run forceload (add|remove)/.test(r.text)) { for (const d of [1, 2]) await this.rcon.ask(`execute in ${DIMS[d]} run forceload add -64 -64 79 79`); await this.quiet() }
    if (/(^|run )setworldspawn/.test(r.text)) { await this.must('setworldspawn 0 0 0'); await this.quiet() }
  }
  /// The console and RCON stand at the world's spawn; in the recording they never move, so that is put back.
  async compare (r, i) {
    const late = this.scene.setup.filter(s => s.before === i && i > 0)
    for (const s of late) await this.step(s)
    if (late.length) await this.quiet()
    // Left out, but its answers are expected all the same. One that ends the scene would leave both sides apart.
    const missing = off && i % 10 === 5
    if (missing && ending(r, feeds)) return
    if (!this.over) await this.shield(!NOTICES.test(r.text))
    if (/(^|run )stop$/.test(r.text)) this.stopping = true
    let answer = null
    const text = sent(r)
    if (missing) answer = ''
    else if (r.who === 'rcon') answer = await this.rcon.ask(text)
    else if (r.who === 'server') this.server.proc.stdin.write(`${text}\n`)
    else {
      const b = this.bots[Number(r.who)]
      if (b.closed) { this.skip('the player who runs it has been thrown out'); return }
      b.run(text)
      await b.fence()
    }
    const lines = await this.quiet()
    // Nobody leaves unless a command throws them out.
    for (const b of this.bots) if (b.closed && !b.missed) { b.missed = true; if (!this.over && !ending(r, feeds)) this.wrong.push({ at: i, who: r.who, text: `(a player has gone) ${r.text}`, bad: [{ who: b.name, want: 'still here', got: `${JSON.stringify(b.disconnectReason ?? b.connectionError?.message ?? 'the connection was closed')} ${(this.lost ?? []).filter(l => l.includes(b.name)).join(' / ')}` }] }) }
    const why = this.over ?? unlike(r, this.scene, feeds)
    this.over ??= ending(r, feeds)
    if (!this.over) await this.heal()
    if (r.tell.some(t => t[1].includes('argument.pos.unloaded')) && /\b127\b/.test(r.text)) { this.skip('a place beside the edge of the recording\'s world: here more is loaded'); return }
    if (why || (this.hurt && /Health|HurtTime|run data get entity @[as]$|health/.test(r.text))) { this.skip(why ?? 'health of players who were hurt by the world, a block or hunger: the recording has no such ticks'); return }
    const bad = []
    if (r.who === 'rcon') this.check(bad, 'RCON', r.tell.filter(t => t[0] === 'rcon').map(t => plain(parse(t[1]))).join(''), answer)
    // `ValidationWrapper.validateStandAlone` logs once why loot does not fit its command. The recorder keeps no log lines: that there is
    // one when the command is refused for it, and none else, is compared here; the words are compared by mcload's tests.
    const warned = l => /^\[[^\]]*\] \[[^\]]*WARN\]: Failed to validate /.test(l)
    const refused = r.tell.some(t => t[1].includes('argument.resource.validation_failed'))
    this.check(bad, 'warnings about loot', refused ? '1' : '0', String(lines.filter(warned).length))
    let inside = false
    const rest = lines.filter(l => { inside = warned(l) || (inside && !l.startsWith('[')); return !inside })
    const log = rest.map(l => l.replace(/^\[[^\]]*\] \[[^\]]*\]: /, ''))
    const console = r.tell.filter(t => t[0] === 'server').map(t => plain(parse(t[1]))).join('\n').split('\n').filter(Boolean)
    this.check(bad, 'console', console.join('\n'), log.filter(l => l && !noise(l, r)).join('\n'))
    this.bots.forEach((b, n) => {
      if (b.closed) return
      const want = r.tell.filter(t => t[0] === String(n)).map(t => print(parse(t[1])) + (t[2] ? ' (overlay)' : ''))
      const got = b.old.filter(h => h.chat === undefined && !ownDeath(h.text, want)).map(h => print(h.text) + (h.overlay ? ' (overlay)' : ''))
      this.check(bad, b.name, want.join('\n'), got.join('\n'))
      const talk = r.chat.filter(c => c[0] === '*' || c[0] === String(n)).map(c => `${c[1]} ${print(parse(c[2]))} ${c[3] === '-' ? '-' : print(parse(c[3]))} ${print(parse(c[5]))}`)
      const talked = b.old.filter(h => h.chat !== undefined).map(h => `${CHATS[h.chat] ?? h.chat} ${print(h.sender)} ${h.target ? print(h.target) : '-'} ${print(h.text)}`)
      this.check(bad, `${b.name}'s chat`, talk.join('\n'), talked.join('\n'))
    })
    // Players' effects run out by the ticks that passed, also while time stands still; a slow machine takes longer for a scene.
    const passed = (Date.now() - this.begun) / 50
    if (bad.length && / active_effects$/.test(r.text) && bad.every(b => !/duration/.test(b.got ?? '') && [...b.want.matchAll(/duration: (\d+)/g)].every(m => Number(m[1]) <= passed))) { this.skip('effects of less time than the scene took: here they have run out'); return }
    if (bad.length && / active_effects$/.test(r.text) && bad.every(b => /duration: 1[,}]/.test(b.want))) { this.skip('effects that last a single tick: here that tick is over'); return }
    // Players who live earn the biome they stand in within a second.
    if (bad.length && (/advancement revoke \S+ everything|adventuring_time minecraft:plains/.test(r.text) || (/advancement grant \S+ everything/.test(r.text) && this.scene.runs.slice(0, i).some(q => /revoke .*adventuring_time minecraft:plains/.test(q.text))))) { this.skip('the criterion for standing in plains, which players here have earned by the time'); return }
    if (bad.length && /recipe (give|take) \S+ (minecraft:)?(stone_bricks_from_stone_stonecutting|oak_planks)$/.test(r.text)) { this.skip('a recipe that players here have already earned by the stone or log they hold'); return }
    if (bad.length) this.wrong.push({ at: i, who: r.who, text: r.text, bad }); else this.right++
  }
  check (bad, who, want, got) { if (!this.same(want, got)) bad.push({ who, want, got }) }
  skip (why) { this.left.set(why, (this.left.get(why) ?? 0) + 1) }

  async blocks () {
    if (this.over) { for (const _ of this.scene.blocks) this.skip(this.over); return }
    for (const _ of this.scene.blocks.slice(200)) this.skip('more than 200 changed blocks in one scene')
    for (const [at, state] of this.scene.blocks.slice(0, 200)) {
      const [d, x, y, z] = at.split(' ')
      const said = await this.rcon.ask(`execute in ${DIMS[d]} if block ${x} ${y} ${z} ${state}`)
      if (/Test passed/.test(said)) this.right++
      else if (/not loaded/.test(said)) this.skip('the place is not loaded here')
      else if (/leaf_litter/.test(state) && await this.passes(d, x, y, z, 'air') && await this.passes(d, x, y - 1, z, 'air')) this.skip('leaf litter over nothing: it breaks when a block beside it changes, but the world of the recording tells no neighbours')
      else this.wrong.push({ at: this.scene.runs.length, who: 'the world', text: `block at ${at}`, bad: [{ who: 'the world', want: state, got: said }] })
    }
  }
  async passes (d, x, y, z, block) { return /Test passed/.test(await this.rcon.ask(`execute in ${DIMS[d]} if block ${x} ${y} ${z} ${block}`)) }
  async end () { for (const b of this.bots ?? []) b.close(); this.rcon?.s.destroy(); return this.server ? this.server.stop() : { code: 0 } }
}
/// Chat types by their number in the registry, which goes by name.
const CHATS = ['chat', 'emote_command', 'msg_command_incoming', 'msg_command_outgoing', 'say_command', 'team_msg_command_incoming', 'team_msg_command_outgoing'].map(n => `minecraft:${n}`)
/// Lines of the log that are no messages of commands.
const noise = (l, r) => (/^kill /.test(r.text) && / was killed$/.test(l)) || /joined the game|left the game|lost connection|logged in with entity id|^UUID of player|^Named entity|Can't keep up|^Saving (players|worlds|chunks|everything)|^ThreadedAnvil|^Loaded \d+|^Alice\[|Disconnecting/.test(l) || (r.chat.length > 0 && /^(\[Not Secure\] )?(\[[^\]]*\] |\* |<)/.test(l))
/// The rig's players die without a word.
const ownDeath = (t, want) => t[0] === 'C' && /^(death\.|chat\.type\.advancement\.|multiplayer\.player\.)/.test(t[1].get('translate')?.[1] ?? '') && !want.some(w => w.includes(t[1].get('translate')[1]))

/// `help` lists the names of game rules in the order of a hash map of addresses, another one each time.
const anyOrder = s => s.split(/[(|)]/).sort().join('|')

/// Commands that can notice an effect on a player, or hurt them.
const NOTICES = /effect|nbt|\bdata\b|predicate|damage|function|attribute|schedule|reload|\btest\b|\bkill\b|advancement/

const results = []
const left = chosen.map((s, i) => [s, i])
const began = Date.now()
fs.mkdirSync(dir, { recursive: true })
await Promise.all(Array.from({ length: atOnce }, async (_, lane) => {
  for (let next; (next = left.shift());) {
    const p = new Play(next[0], firstPort + lane)
    let trouble = null
    try {
      await p.begin()
      for (const [i, r] of next[0].runs.entries()) await p.one(r, i)
      await p.blocks()
    } catch (e) {
      // A server that was told to stop has nothing more to say.
      if (p.stopping) { const done = p.right + p.wrong.length + [...p.left.values()].reduce((a, b) => a + b, 0); for (let n = done; n < next[0].runs.length + Math.min(200, next[0].blocks.length); n++) p.skip('after /stop') } else trouble = e.stack.split('\n').slice(0, 3).join(' ')
    }
    const how = await p.end().catch(e => ({ code: null, signal: e.message }))
    if (trouble) { const gone = [...(p.lost ?? []), ...(p.server?.log ?? '').split('\n').filter(l => /lost connection|left the game/.test(l))]; if (gone.length) trouble += ` (${gone.slice(0, 6).join(' / ')})` }
    if (how.code !== 0) trouble = `${trouble ?? ''} the server ended with ${JSON.stringify(how)}: ${p.server?.log.slice(-500)}`
    // Why it stopped by itself, if it did.
    const reports = path.join(dir, next[0].name, 'crash-reports')
    if (fs.existsSync(reports)) for (const f of fs.readdirSync(reports)) trouble = `${trouble ?? ''}\n${fs.readFileSync(path.join(reports, f), 'utf8').slice(0, 4000)}`
    results.push({ name: next[0].name, group: next[0].group, right: p.right, wrong: p.wrong, drawn: p.drawn ?? 0, alive: p.alive ?? 0, left: Object.fromEntries(p.left), trouble })
    // What a run that is stopped has done so far is kept.
    if (arg('--json')) fs.writeFileSync(arg('--json'), JSON.stringify(results, null, 1))
    if (trouble) console.log(`${next[0].name}: ${trouble}`)
    // 204 worlds are too much for a small disk.
    else fs.rmSync(path.join(dir, next[0].name), { recursive: true, force: true })
  }
}))
const sum = f => results.reduce((n, r) => n + f(r), 0)
const kinds = new Map(), skipped = new Map()
for (const r of results) {
  for (const w of r.wrong) { const k = kindOf(w.text); if (!kinds.has(k)) kinds.set(k, []); kinds.get(k).push({ scene: r.name, ...w }) }
  for (const [why, n] of Object.entries(r.left)) skipped.set(why, (skipped.get(why) ?? 0) + n)
}
function kindOf (text) { const w = text.split(' '); if (w[0] === 'execute') { const i = w.lastIndexOf('run'); return i > 0 && w[i + 1] ? `execute … ${w[i + 1]}` : 'execute' } return ['scoreboard', 'team', 'data', 'bossbar', 'time', 'worldborder', 'experience', 'item', 'loot', 'datapack', 'waypoint'].includes(w[0]) ? w.slice(0, 2).join(' ') : w[0] }
for (const [k, all] of [...kinds].sort((a, b) => b[1].length - a[1].length)) {
  console.log(`\n${k}: ${all.length} differ`)
  for (const w of all.slice(0, show)) { console.log(`  ${w.scene} #${w.at} ${w.who}: /${w.text.slice(0, 260)}`); for (const b of w.bad.slice(0, 2)) console.log(`    ${b.who}\n      vanilla ${b.want.slice(0, 500) || 'nothing'}\n      here    ${b.got.slice(0, 500) || 'nothing'}`) }
}
const drawn = sum(r => r.drawn)
if (drawn) console.log(`\n${drawn} answers are the same but for what mobs got by lot when they came: sight, hand, voice, doors, and which way items fell`)
const alive = sum(r => r.alive)
if (alive) console.log(`${alive} are the same but for what goes on with living players: falling, recipes earned, wardens, effects running out, full turns`)
if (skipped.size) console.log('\nnot compared:')
for (const [why, n] of [...skipped].sort((a, b) => b[1] - a[1])) console.log(`  ${n}: ${why}`)
const wrong = sum(r => r.wrong.length), troubled = results.filter(r => r.trouble)
if (arg('--json')) fs.writeFileSync(arg('--json'), JSON.stringify(results, null, 1))
if (off) {
  const blind = results.filter(r => !r.wrong.length)
  console.log(`\nwith every tenth command left out: ${results.length - blind.length} / ${results.length} scenes notice`)
  process.exit(blind.length ? 1 : 0)
}
console.log(`\n${results.length} scenes in ${((Date.now() - began) / 1000).toFixed(0)} s: ${sum(r => r.right)} / ${sum(r => r.right) + wrong} the same, ${wrong} differ, ${sum(r => Object.values(r.left).reduce((a, b) => a + b, 0))} not compared, ${troubled.length} scenes broke off`)
process.exit(wrong || troubled.length ? 1 : 0)
