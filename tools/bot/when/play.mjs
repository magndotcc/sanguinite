// Plays one plan against a server of its own and says what went wrong: node play.mjs PLAN.json --bin BMC --data BMC.DAT --dir FOLDER --port N
// Prints one line of JSON: { faults: [{ kind, text, at }], story }.
import fs from 'fs'
import net from 'net'
import path from 'path'
import { spawn } from 'child_process'
import { Bot } from '../bot.mjs'
import * as P from '../lib/packets.mjs'
import { nobodyAsked } from '../play/nobody.mjs'
import { DIMS } from './plan.mjs'

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
const IN = P.ID.play.s2c
const SPOILT = process.argv.includes('--spoil')
/** Everybody is in within this time and has the chunks around them. */
const IN_TIME = SPOILT ? 8000 : 30000
/** The rest of the view may take longer, but not stand still for so long. */
const NO_PROGRESS = SPOILT ? 8000 : 30000

export async function play (plan, opts) {
  const began = performance.now()
  let held = 0
  /** The server's own time: what it stood still by our hand does not count. */
  const now = () => performance.now() - began - held
  const story = [], faults = []
  const note = text => story.push(`${(performance.now() - began).toFixed(0).padStart(7)}  ${text}`)
  const fault = (kind, text) => { faults.push({ kind, text, at: Math.round(performance.now() - began) }); note(`FAULT ${kind}: ${text}`) }
  const things = new Map() // id -> { kind, dim, x, y, z, who, n, sure }
  const forced = new Set()
  const last = new Map() // name -> where they were, when that is known
  const online = new Map()
  /** Breaks one condition on purpose, to see that it is noticed (`run.mjs --check`). */
  const spoil = opts.spoil
  let server, rcon, boot = 0, stopping = false, notes = []

  // --- The server ---

  class Console {
    constructor () { this.left = Buffer.alloc(0); this.waiting = new Map(); this.id = 0; this.gone = false }
    async open () {
      this.s = net.connect(opts.port + 1, '127.0.0.1'); this.s.setNoDelay(true)
      this.s.on('error', () => {})
      this.s.on('close', () => { this.gone = true; for (const w of this.waiting.values()) w(null); this.waiting.clear() })
      this.s.on('data', d => {
        this.left = Buffer.concat([this.left, d])
        while (this.left.length >= 4 && this.left.length >= 4 + this.left.readInt32LE(0)) {
          const n = this.left.readInt32LE(0), id = this.left.readInt32LE(4), text = this.left.subarray(12, 2 + n).toString(); this.left = this.left.subarray(4 + n)
          this.waiting.get(id)?.(text); this.waiting.delete(id)
        }
      })
      await this.send(3, 'when')
    }

    send (kind, text) {
      if (this.gone) return Promise.resolve(null)
      const t = Buffer.from(text), b = Buffer.alloc(14 + t.length), id = ++this.id
      b.writeInt32LE(10 + t.length, 0); b.writeInt32LE(id, 4); b.writeInt32LE(kind, 8); t.copy(b, 12)
      return new Promise(resolve => { this.waiting.set(id, resolve); this.s.write(b) })
    }

    /** The answer, or null when the server went first. */
    async run (line) {
      const from = now(), me = this
      let done = false
      const late = (async () => { while (!done) { await sleep(500); if (now() - from > (SPOILT ? 8000 : 60000) && !done && !stopping && !me.gone) { fault('no-answer', `/${line} has no answer after 60 s`); return null } } return null })()
      const say = await Promise.race([spoil === 'no-answer' && line.startsWith('save-all') ? new Promise(() => {}) : this.send(2, line), late])
      done = true
      const took = now() - from
      if (took > 1000) note(`SLOW ${Math.round(took)} ms for /${line.slice(0, 60)}${say === null ? ' (no answer before the end)' : ''}`)
      return say
    }
  }

  async function start () {
    boot++; stopping = false
    const s = server = { log: '', code: undefined, scanned: 0 }
    const cpus = opts.cpus?.length ? opts.cpus : null
    const cmd = cpus ? ['taskset', '-c', cpus.join(','), opts.bin] : [opts.bin]
    s.proc = spawn(cmd[0], cmd.slice(1), { cwd: opts.dir, env: { ...process.env, ...nobodyAsked(), BMC_DATA: opts.data } })
    s.exited = new Promise(resolve => s.proc.on('exit', (code, signal) => { s.code = code ?? signal; resolve() }))
    for (const o of [s.proc.stdout, s.proc.stderr]) o.on('data', d => { s.log += d })
    s.proc.stdin.on('error', () => {})
    const from = now()
    while (!s.log.includes('Listening on') || !s.log.includes('RCON running')) {
      if (s.code !== undefined) { fault('no-start', `the server ended with ${s.code} while starting: ${s.log.slice(-400)}`); return false }
      if (now() - from > 120000) { fault('no-start', 'the server does not listen after 120 s'); return false }
      await sleep(5)
    }
    if (spoil === 'died' && boot === 1) setTimeout(() => s.proc.kill('SIGSEGV'), 3000)
    note(`start ${boot}: listens after ${Math.round(now() - from)} ms`)
    rcon = new Console(); await rcon.open()
    // Only once: the rules are kept with the world.
    if (boot === 1) rcon.run('gamerule keep_inventory true')
    s.proc.on('exit', () => { if (!stopping) fault('died', `the server ended by itself with ${s.code}`) })
    return true
  }

  const say = (kind, line) => line.replace(/^\[[\d:]+\] /, '').slice(0, 300)
  function readLog (s) {
    for (const line of s.log.split('\n')) if (/\[ERROR\]|\[FATAL\]|panicked|Segmentation|trapped/.test(line)) fault('error-line', say('', line))
  }

  async function stop (how) {
    stopping = true
    note(`stop by ${how}`)
    const s = server, from = now()
    const killed = how === 'kill' // a plan may ask for it: then the next start shows what the disk had
    if (spoil === 'no-stop') how = 'nobody'
    if (spoil === 'bad-end') how = 'kill'
    if (spoil === 'error-line') s.log += '[00:00:00] [ERROR]: made up\n'
    if (how === 'nobody') {} else if (how === 'kill') s.proc.kill('SIGKILL'); else if (how === 'console') s.proc.stdin.write('stop\n'); else if (how === 'rcon') rcon.send(2, 'stop'); else s.proc.kill('SIGTERM')
    while (s.code === undefined && now() - from < (spoil ? 10000 : 120000)) await Promise.race([s.exited, sleep(200)])
    if (s.code === undefined) { fault('no-stop', `the server has not stopped 120 s after ${how}; its last lines: ${s.log.slice(-300)}`); s.proc.kill('SIGKILL'); await s.exited } else if (s.code !== 0 && !killed) fault('bad-end', `the server ended with ${s.code}: ${s.log.slice(-300)}`)
    note(`ended after ${Math.round(now() - from)} ms`)
    for (const p of [...online.values()]) { p.keep(); p.away() }
    online.clear()
    fs.appendFileSync(path.join(opts.dir, 'whole.log'), `=== start ${boot}\n${s.log}`)
    readLog(s)
  }

  // --- The players ---

  class Player extends Bot {
    constructor (name, view) {
      super({ port: opts.port, name, viewDistance: view, record: false, connectTimeout: 30000 })
      this.seen = new Set(); this.dim = null; this.turn = 0; this.mine = false; this.heading = null; this.settled = false
    }

    _onPacket (p) {
      if (this.state === 'play') {
        if (p.id === IN.level_chunk_with_light) { this.seen.add(`${p.payload.readInt32BE(0)},${p.payload.readInt32BE(4)}`); if (spoil === 'late-chunks' && this.settled !== null && p.payload.readInt32BE(0) === Math.floor((this.lastPosition?.x ?? 0) / 16)) this.seen.clear(); if (spoil === 'view-stands-still' && this.seen.size > 40) this.seen.delete(`${p.payload.readInt32BE(0)},${p.payload.readInt32BE(4)}`); return }
        if (p.id === IN.forget_level_chunk) { this.seen.delete(`${p.payload.readInt32BE(4)},${p.payload.readInt32BE(0)}`); return }
        if (![IN.login, IN.respawn, IN.player_position, IN.keep_alive, IN.ping, IN.chunk_batch_start, IN.chunk_batch_finished, IN.disconnect, IN.start_configuration, IN.player_combat_kill, IN.set_chunk_cache_radius].includes(p.id)) return
      }
      super._onPacket(p)
      const top = this.packets[this.packets.length - 1]
      if (top?.name === 'login' && top.decoded?.spawn) { this.seen.clear(); this.dim = top.decoded.spawn.dimension; this.radius = top.decoded.chunkRadius }
      if (top?.name === 'respawn') { this.seen.clear(); this.dim = top.decoded.spawn.dimension }
      if (top?.name === 'player_position') this.moved = (this.moved ?? 0) + 1
      if (top?.name === 'player_combat_kill') { this.dead = true; this.send('play', 'client_command', P.clientCommand(0)) }
      if (this.packets.length > 400 && !this.waiters.length) this.packets.length = 0
    }

    beat () {
      this.clock = setInterval(() => {
        if (this.closed || this.state !== 'play' || !this.joined) return
        try {
          this.count = (this.count ?? 0) + 1
          const p = this.lastPosition
          if (this.heading && this.count) { p.x += this.heading.x; p.z += this.heading.z }
          if (this.heading || this.count % 20 === 0) this.send('play', 'move_player_pos', P.movePlayerPos(p.x, p.y, p.z, 0))
          this.send('play', 'client_tick_end')
        } catch {}
      }, 50)
    }

    away () { this.mine = true; this.turn++; clearInterval(this.clock); this.close() }

    /** What vanilla shows somebody here (`ChunkTrackingView`), and is therefore owed. */
    owed (radius) {
      const cx = Math.floor(this.lastPosition.x / 16), cz = Math.floor(this.lastPosition.z / 16), out = []
      for (let x = -radius; x <= radius; x++) for (let z = -radius; z <= radius; z++) {
        const a = Math.max(0, Math.abs(x) - 1), b = Math.max(0, Math.abs(z) - 1)
        if (a * a + b * b < radius * radius) { const k = `${cx + x},${cz + z}`; if (!this.seen.has(k)) out.push(k) }
      }
      return out
    }

    /** Waits for the chunks around them, unless something else happens to them meanwhile. */
    async look (why, from) {
      const turn = ++this.turn
      const near = () => this.owed(1)
      while (near().length) {
        await sleep(50)
        if (turn !== this.turn || stopping || this.mine || this.closed) return false
        if (now() - from > IN_TIME) { fault('late-chunks', `${this.name} has not the chunks around them 30 s after ${why}, at ${this.where()}: ${near().length} of 9 are missing`); return false }
      }
      note(`${this.name}: stands after ${Math.round(now() - from)} ms (${why})`)
      this.settled = true
      this.keep()
      const radius = Math.min(Math.max(2, this.viewDistance), Number(plan.props['view-distance']))
      let left = Infinity, best = now()
      for (;;) {
        const n = this.owed(radius).length
        if (!n) { note(`${this.name}: sees all after ${Math.round(now() - from)} ms (${why})`); return true }
        if (n < left) { left = n; best = now() }
        if (now() - best > NO_PROGRESS) { fault('view-stands-still', `${this.name} waits for ${n} chunks of their view, and none came for 30 s, after ${why}, at ${this.where()}: ${this.owed(radius).slice(0, 6).join(' ')}`); return false }
        await sleep(100)
        if (turn !== this.turn || stopping || this.mine || this.closed) return false
      }
    }

    where () { const p = this.lastPosition; return p ? `${this.dim} ${p.x.toFixed(1)} ${p.y.toFixed(1)} ${p.z.toFixed(1)}` : 'nowhere yet' }
    /** Notes where they are, for when they come back. */
    keep () {
      if (this.unsure) return last.delete(this.name)
      // Who is cut off right after a walk may have steps on the way that the server never reads.
      if (now() - (this.walked ?? -1e9) < 5000) return last.delete(this.name)
      if (this.lastPosition && this.settled && !this.dead) last.set(this.name, { dim: this.dim, x: this.lastPosition.x, z: this.lastPosition.z })
    }
  }

  async function join (name, view, stay) {
    const old = online.get(name)
    if (old) { old.keep(); old.away2 = true; old.mine = true; old.turn++; clearInterval(old.clock) }
    const p = new Player(name, view), rival = old && !old.joined ? old : null, from = now(), inBoot = boot
    online.set(name, p)
    note(`${name} comes`)
    const gone = () => stopping || p.mine || boot !== inBoot
    p.beat()
    // `login` gives up after six seconds; what counts here is thirty.
    p.login().catch(() => {})
    if (spoil === 'late-join') p._checkJoined = () => {}
    if (spoil === 'thrown-out') setTimeout(() => { if (!stopping) rcon.run(`kick ${name}`) }, 3000)
    while (!p.joined) {
      await sleep(20)
      if (gone()) return
      // Two on their way in at once: whoever the server hears last stays, and the other is told.
      if (rival && p.closed && /duplicate_login/.test(JSON.stringify(p.disconnectReason?.text ?? ''))) { rival.close(); online.delete(name); return note(`${name}: the first of the two stays`) }
      if (p.closed || p.loginDisconnect) { fault('thrown-out', `${name} is refused: ${JSON.stringify(p.loginDisconnect?.text ?? p.disconnectReason ?? p.connectionError?.message)}`); return }
      if (now() - from > IN_TIME) { fault('late-join', `${name} is not in after 30 s; they are at ${p.state}`); return }
    }
    p.kept = last.get(name)
    if (spoil === 'other-place' && p.kept) p.kept.x += 100
    if (p.kept) {
      const off = Math.hypot(p.kept.x - p.lastPosition.x, p.kept.z - p.lastPosition.z)
      if (p.kept.dim !== p.dim || off > 24) fault('other-place', `${name} left at ${p.kept.dim} ${p.kept.x.toFixed(1)} ${p.kept.z.toFixed(1)} and came back at ${p.where()}`)
    }
    watchLine(p)
    if (stay === undefined) await p.look('coming', from)
  }

  async function watchLine (p) {
    while (!p.closed) await sleep(100)
    if (!p.mine && !stopping) fault('thrown-out', `${p.name} lost the connection: ${JSON.stringify(p.disconnectReason ?? p.connectionError?.message)}; at ${p.where()}`)
    clearInterval(p.clock)
  }

  function leave (name, clean) {
    const p = online.get(name)
    if (!p) return
    p.keep(); online.delete(name); note(`${name} ${clean ? 'leaves' : 'is cut off'}`)
    p.mine = true; p.turn++; clearInterval(p.clock)
    if (clean) p.close(); else { p.closedByUser = true; p.closed = true; p.conn.destroy(new Error('cut')) }
  }

  // --- What is put into the world ---

  const chunk = t => `${Math.floor(t.x / 16)},${Math.floor(t.z / 16)}`
  const force = (what, t, size = 0) => rcon.run(`execute in ${t.dim} run forceload ${what} ${t.x} ${t.z}${size ? ` ${t.x + size * 16} ${t.z + size * 16}` : ''}`)
  const forcedAt = t => forced.has(`${t.dim} ${chunk(t)}`)

  async function put (id, t) {
    let line = t.kind === 'block'
      ? `execute in ${t.dim} run setblock ${t.x} ${t.y} ${t.z} barrel{Items:[{Slot:0b,id:"minecraft:stick",count:1,components:{"minecraft:custom_data":{w:"${id}"}}}]}`
      : `execute in ${t.dim} run summon armor_stand ${t.x + 0.5} ${t.y} ${t.z + 0.5} {Tags:["${id}"],NoGravity:1b,Invulnerable:1b}`
    const from = now(), inBoot = boot
    for (;;) {
      things.set(id, { ...t, sure: false })
      if (spoil === 'refused') line = line.replace('execute in', 'exicute in')
      const said = await rcon.run(line)
      if (said === null) return note(`${id}: no answer before the end, so it may be there or not`)
      if (/^(Changed the block|Summoned new)/.test(said)) {
        things.set(id, { ...t, sure: true })
        if (spoil === 'lost-block' && t.kind === 'block') await rcon.run(`execute in ${t.dim} run setblock ${t.x} ${t.y} ${t.z} air`)
        if (spoil === 'lost-stand' && t.kind === 'stand') await rcon.run(`execute in ${t.dim} run kill @e[tag=${id}]`)
        if (spoil === 'gone-for-a-moment' && t.force) setTimeout(() => rcon.run(`execute in ${t.dim} run kill @e[tag=${id}]`), 1500)
        if (spoil === 'doubled-stand' && t.kind === 'stand') await rcon.run(line)
        return note(`${id}: a ${t.kind} at ${t.dim} ${t.x} ${t.y} ${t.z}`)
      }
      things.delete(id)
      if (!/not loaded/.test(said)) return fault('refused', `/${line}: ${said}`)
      if (!t.force) return note(`${id}: not loaded there`)
      if (now() - from > IN_TIME) return fault('late-force', `${t.dim} ${t.x} ${t.z} is not loaded 30 s after /forceload`)
      await sleep(150)
      if (stopping || boot !== inBoot) return
    }
  }

  /** Whether a thing is there, once. */
  async function look (id, t) {
    const inBoot = boot, gone = () => stopping || boot !== inBoot
    if (t.kind === 'item') {
      if (!online.get(t.who)?.joined) return
      const said = await rcon.run(`clear ${t.who} *[custom_data~{w:"${id}"}] 0`)
      if (said === null || gone() || !online.get(t.who)?.joined) return
      const n = Number(/Found (\d+) /.exec(said)?.[1] ?? 0)
      if (n > t.n) fault('doubled-item', `${t.who} has ${n} of ${id} and was given ${t.n}`); else if (t.sure && n < t.n) fault('lost-item', `${t.who} has ${n} of ${id} and was given ${t.n}: ${said}`)
      return
    }
    await force('add', t)
    const from = now()
    for (;;) {
      if (gone()) return
      const said = await rcon.run(t.kind === 'block' ? `execute in ${t.dim} run data get block ${t.x} ${t.y} ${t.z} Items` : `execute in ${t.dim} if entity @e[type=armor_stand,tag=${id}]`)
      if (said === null) return
      if (t.kind === 'block') {
        if (said.includes(`"${id}"`)) break
        if (!/not loaded/.test(said) && !(now() - from < 1000)) { if (t.sure) fault('lost-block', `${id} at ${t.dim} ${t.x} ${t.y} ${t.z}: ${said}`); break }
      } else {
        const n = Number(/count: (\d+)/i.exec(said)?.[1] ?? (/passed/.test(said) ? 1 : 0))
        if (n > 1) { fault('doubled-stand', `${id} is there ${n} times, at ${t.dim} ${t.x} ${t.z}`); break }
        if (n === 1) break
      }
      if (now() - from > IN_TIME) { if (t.sure || t.kind === 'block') fault(`lost-${t.kind}`, `${id} is not at ${t.dim} ${t.x} ${t.y} ${t.z} after 30 s: ${said}`); break }
      await sleep(200)
      // Somebody else who looked here, or an event, may have let go of the chunk meanwhile.
      if (!gone()) await force('add', t)
    }
    if (!forcedAt(t) && !gone()) await force('remove', t)
  }

  /** What is seen in a chunk that stays loaded may not go away, not even for a moment. */
  async function guard (id, t) {
    const inBoot = boot; let seen = false
    while (!stopping && boot === inBoot && forcedAt(t) && faults.length < 20) {
      const said = await rcon.run(`execute in ${t.dim} if entity @e[type=armor_stand,tag=${id}]`)
      if (said === null) return
      if (/passed/.test(said)) seen = true; else if (seen && forcedAt(t)) return fault('gone-for-a-moment', `${id} at ${t.dim} ${t.x} ${t.z} was there and is not, in a chunk that stays loaded`)
      await sleep(250)
    }
  }

  async function lookAll () {
    const all = [...things], inBoot = boot
    note(`looks for ${all.length} things`)
    if (notes.length) {
      const said = await rcon.run('data get storage when:notes ids')
      if (said !== null) for (const n of notes) { const count = said.split(`"${n.id}"`).length - 1; if (count > 1) fault('doubled-note', `${n.id} is in the storage ${count} times`); else if (!count && n.sure) fault('lost-note', `${n.id} is not in the storage: ${said.slice(0, 200)}`) }
    }
    while (all.length && boot === inBoot && !stopping) await Promise.all(all.splice(0, 8).map(([id, t]) => look(id, t)))
  }

  // --- The events ---

  const does = {
    join: e => { if (!online.has(e.who)) return join(e.who, e.view) },
    twice: e => join(e.who, e.view),
    dash: async e => { if (online.has(e.who)) return; join(e.who, e.view, e.stay); const p = online.get(e.who); await sleep(e.stay); if (online.get(e.who) === p) leave(e.who, e.clean) },
    leave: e => leave(e.who, true),
    cut: e => leave(e.who, false),
    tp: async e => {
      const p = online.get(e.who); if (!p?.joined || p.heading) return
      const from = now(); p.turn++; p.settled = false
      last.delete(e.who)
      const before = p.moved, n = p.trips = (p.trips ?? 0) + 1
      const said = await rcon.run(`execute in ${e.dim} run tp ${e.who} ${e.x} ${DIMS[e.dim]} ${e.z}`)
      // Told nothing, nobody knows where they are; and of two at once the later counts.
      if (said === null) { p.unsure = true; last.delete(e.who); return }
      if (n !== p.trips || p.unsure) return
      if (!/^Teleported/.test(said)) return note(`${e.who} is not teleported: ${said}`)
      last.set(e.who, { dim: e.dim, x: e.x, z: e.z })
      while (p.moved === before || p.dim !== e.dim) { if (p.mine || p.closed || stopping) return; if (now() - from > IN_TIME) return fault('late-chunks', `${e.who} is not told of their teleport after 30 s`); await sleep(20) }
      await p.look(`a teleport to ${e.dim} ${e.x} ${e.z}`, from)
    },
    walk: async e => {
      const p = online.get(e.who); if (!p?.settled || p.heading) return
      p.turn++; p.settled = false; last.delete(e.who); p.heading = { x: e.dx / 20, z: e.dz / 20 }
      await sleep(e.ms); p.heading = null; p.walked = now()
      if (p.mine || p.closed || stopping) return
      p.settled = true
      await p.look('a walk', now())
    },
    die: async e => {
      const p = online.get(e.who); if (!p?.settled || p.heading) return
      p.turn++; p.settled = false; last.delete(e.who)
      const from = now(), before = p.moved
      const said = await rcon.run(`kill ${e.who}`)
      if (said === null) return
      while (p.moved === before) { if (p.mine || p.closed || stopping) return; if (now() - from > IN_TIME) return fault('late-chunks', `${e.who} died and is not back after 30 s`); await sleep(20) }
      p.dead = false
      await p.look('a death', from)
    },
    give: async e => {
      if (!online.get(e.who)?.joined) return
      things.set(e.id, { kind: 'item', who: e.who, n: e.n, sure: false })
      const said = await rcon.run(`give ${e.who} stick[custom_data={w:"${e.id}"}] ${e.n}`)
      if (said !== null && !/^Gave/.test(said)) { things.delete(e.id); return note(`${e.id}: ${said}`) }
      if (said !== null) things.get(e.id).sure = true
      if (spoil === 'lost-item') await rcon.run(`clear ${e.who} stick 1`)
      if (spoil === 'doubled-item') await rcon.run(`give ${e.who} stick[custom_data={w:"${e.id}"}] 1`)
      note(`${e.id}: ${e.n} for ${e.who}${said === null ? ', perhaps' : ''}`)
    },
    note: async e => { const n = { id: e.id, sure: false }; notes.push(n); const said = await rcon.run(`data modify storage when:notes ids append value "${e.id}"`); n.sure = said !== null; if (spoil === 'lost-note') await rcon.run('data remove storage when:notes ids[-1]'); if (spoil === 'doubled-note') await rcon.run(`data modify storage when:notes ids append value "${e.id}"`) },
    forceload: async e => { for (let a = 0; a <= e.size; a++) for (let b = 0; b <= e.size; b++) forced.add(`${e.dim} ${Math.floor(e.x / 16) + a},${Math.floor(e.z / 16) + b}`); await force('add', e, e.size) },
    unforce: async e => { for (let a = 0; a <= e.size; a++) for (let b = 0; b <= e.size; b++) forced.delete(`${e.dim} ${Math.floor(e.x / 16) + a},${Math.floor(e.z / 16) + b}`); await force('remove', e, e.size) },
    save: () => rcon.run('save-all'), flush: () => rcon.run('save-all flush'), save_off: () => rcon.run('save-off'), save_on: () => rcon.run('save-on'), reload: () => rcon.run('reload'),
    sprint: e => rcon.run(`tick sprint ${e.ticks}`),
    spawn: e => rcon.run(`setworldspawn ${e.x} 100 ${e.z}`),
    // Only between commands, so that nobody waits for the clock in vain.
    hold: async e => { const from = performance.now(); server.proc.kill('SIGSTOP'); await sleep(e.ms); server.proc.kill('SIGCONT'); held += performance.now() - from },
    // A player types it, and may be gone, dead or elsewhere when the answer comes; "Locating element" in the log says that it came.
    ask: async e => { const p = online.get(e.who); if (!p?.joined) return; if (await rcon.run(`op ${e.who}`) !== null && !p.closed) await p.command(`locate ${e.what}`) },
    locate: async e => {
      const line = `execute in ${e.dim} positioned ${e.x} 64 ${e.z} run locate ${e.what}`, said = await rcon.run(line)
      if (said === null) return
      if (!/^(The nearest|Could not find)/.test(said)) return fault('refused', `/${line}: ${said}`)
      // The same place must give the same answer every time, whatever else goes on.
      const before = found.get(line); if (before !== undefined && before !== said) fault('other-place', `/${line}: ${said}; before: ${before}`)
      found.set(line, said); note(said.slice(0, 120))
    },
    check: async () => { if (plan.pack) await askPack(); await lookAll() }
  }
  does.block = does.stand = async e => {
    const p = online.get(e.who); if (!p?.settled || !p.lastPosition || p.heading) return
    const at = p.lastPosition
    await put(e.id, { kind: e.do, dim: p.dim, x: Math.floor(at.x) + e.dx, y: DIMS[p.dim] + 3, z: Math.floor(at.z) + e.dz })
  }
  does.block_far = does.stand_far = async e => {
    const t = { kind: e.do.slice(0, -4), dim: e.dim, x: e.x, y: DIMS[e.dim] + 3, z: e.z, force: true }
    if (e.stays) forced.add(`${t.dim} ${chunk(t)}`)
    if (await force('add', t) === null) return
    await put(e.id, t)
    if (e.stays) { if (t.kind === 'stand' && things.has(e.id)) guard(e.id, t); return }
    if (!stopping && !forcedAt(t)) await force('remove', t)
  }

  const found = new Map()
  /** The pack's function runs every tick and says that it is there, also after every /reload. */
  async function askPack () {
    const said = await rcon.run('function when:hello')
    if (said !== null && !/when:hello/.test(said)) fault('refused', `/function when:hello: ${said}`)
  }

  // --- The plan ---

  fs.rmSync(opts.dir, { recursive: true, force: true }); fs.mkdirSync(opts.dir, { recursive: true })
  const props = { 'server-ip': '127.0.0.1', 'server-port': opts.port, 'online-mode': false, 'white-list': false, gamemode: 'creative', 'allow-flight': true, 'spawn-protection': 0, difficulty: 'normal', 'enable-rcon': true, 'rcon.port': opts.port + 1, 'rcon.password': 'when', ...plan.props }
  // Without layers vanilla and bmc both log an error of their own.
  if (plan.props['level-type'] === 'minecraft:flat') props['generator-settings'] = '{"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}'
  fs.writeFileSync(path.join(opts.dir, 'server.properties'), Object.entries(props).map(([k, v]) => `${k}=${v}\n`).join(''))
  if (plan.pack) {
    const files = {
      'pack.mcmeta': { pack: { description: 'when', min_format: 129, max_format: 129 } },
      'data/when/dimension/land.json': { type: 'minecraft:overworld', generator: { type: 'minecraft:noise', settings: 'minecraft:overworld', biome_source: { type: 'minecraft:multi_noise', preset: 'minecraft:overworld' } } },
      'data/when/function/hello.mcfunction': 'scoreboard players get hello when\n',
      'data/when/function/load.mcfunction': 'scoreboard objectives add when dummy\nscoreboard players set hello when 1\n',
      'data/when/function/tick.mcfunction': 'scoreboard players add ticks when 1\n',
      'data/minecraft/tags/function/load.json': { values: ['when:load'] }, 'data/minecraft/tags/function/tick.json': { values: ['when:tick'] }
    }
    for (const [f, v] of Object.entries(files)) { const p = path.join(opts.dir, 'world/datapacks/when', f); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, typeof v === 'string' ? v : JSON.stringify(v)) }
  }
  process.on('exit', () => { try { server?.proc.kill('SIGKILL') } catch {} })
  const settle = async list => { for (const x of await Promise.allSettled(list)) if (x.status === 'rejected') fault('tool', String(x.reason?.stack ?? x.reason)) }
  let left = 0
  for (const b of plan.boots) {
    if (!await start()) return { faults, story }
    const work = []
    for (const e of b.events) {
      await sleep(e.wait)
      if (server.code !== undefined) break
      const { wait, do: what, ...rest } = e
      note(`-- ${what} ${JSON.stringify(rest)}`)
      const w = does[what](e)
      if (what === 'hold') await w; else if (w?.then) work.push(w)
    }
    await sleep(b.stop.wait)
    if (b.stop.patient) await settle(work)
    await stop(b.stop.how)
    await settle(work)
    if (opts.worlds) fs.cpSync(path.join(opts.dir, 'world'), path.join(opts.dir, `world-${++left}`), { recursive: true })
    if (faults.length && !plan.goes_on) return { faults, story } // `goes_on`: also after a fault the next start is looked at
  }
  // Everything is looked for on a server started once more, and everybody comes back.
  if (!await start()) return { faults, story }
  const names = new Set([...last.keys(), ...[...things.values()].filter(t => t.kind === 'item').map(t => t.who)])
  await settle([...names].map(n => join(n, 5)))
  await settle([does.check()])
  await stop('console')
  return { faults, story }
}

if (process.argv[1]?.endsWith('play.mjs')) {
  const arg = k => { const i = process.argv.indexOf(`--${k}`); return i < 0 ? undefined : process.argv[i + 1] }
  const plan = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'))
  const r = await play(plan, { bin: path.resolve(arg('bin')), data: path.resolve(arg('data')), dir: path.resolve(arg('dir')), port: Number(arg('port')), spoil: arg('spoil'), worlds: process.argv.includes('--keep-worlds'), cpus: arg('cpus')?.split(',') }).catch(e => ({ faults: [{ kind: 'tool', text: e.stack, at: 0 }], story: [] }))
  fs.writeFileSync(process.argv[2].replace(/\.json$/, '.out.json'), JSON.stringify(r))
  process.exit(0)
}
