// Runs on the test machine, inside a namespace without internet (tools/bench/run makes it): starts each
// server the same way, on the same processors, one at a time, and writes one JSON object a line per result.
import fs from 'fs'
import net from 'net'
import path from 'path'
import { spawn, execSync } from 'child_process'
import { Worker } from 'worker_threads'
import { Writer, Reader } from '../bot/lib/wire.mjs'
import * as P from '../bot/lib/packets.mjs'
import { Bot } from '../bot/bot.mjs'
import { checked } from './valid.mjs'
import * as Town from './town/scene.mjs'
import { decodeLevelChunk } from '../bot/lib/chunks.mjs'

const opt = { servers: 'bmc,pumpkin,calcite', runs: 3, first: 1, bots: '1,50,200,500', seconds: 25, only: 'start,idle,join,packets,load,chunks', modes: 'spread,crowd', walkers: 50, apart: '25,100', rest: 0, out: '/dev/stdout' }
for (let i = 2; i < process.argv.length; i += 2) opt[process.argv[i].slice(2)] = process.argv[i + 1]
const ROOT = process.env.BENCH_ROOT ?? '/data/workspace/bench'
const PORT = 25571
const SERVER_CPUS = process.env.BENCH_CPUS ?? '0-3'; const BOT_WORKERS = 4 // the bots have processors 4 to 7
const SEED = '114862964781274189'
const VIEW = 10
const HZ = 100
const sleep = ms => new Promise(r => setTimeout(r, ms))
const median = v => { const s = [...v].sort((a, b) => a - b); return s.length ? s[Math.floor(s.length / 2)] : null }
const at = (v, q) => { const s = [...v].sort((a, b) => a - b); return s.length ? s[Math.min(s.length - 1, Math.floor(s.length * q))] : null }

// ---- the servers
const properties = (flat, view) => `online-mode=false\nwhite-list=false\nserver-ip=127.0.0.1\nserver-port=${PORT}\nmax-players=1000\nview-distance=${view}\nsimulation-distance=${VIEW}\ndifficulty=peaceful\nlevel-seed=${SEED}\ngenerate-structures=${!flat}\nnetwork-compression-threshold=256\nspawn-protection=0\n${flat ? 'level-type=minecraft:flat\n' : ''}`

const servers = {
  bmc: {
    terrain: true,
    prepare (dir, flat, view) { fs.writeFileSync(dir + '/server.properties', properties(flat, view)) },
    command: () => [`${ROOT}/bmc/bmc`],
    files: () => fs.readdirSync(ROOT + '/bmc').filter(f => !['run', 'version', 'last.log'].includes(f)).map(f => `${ROOT}/bmc/${f}`),
    tickThread: true, console: true
  },
  // Mojang's own: BENCH_ROOT/vanilla/server.jar, JAVA25 is the java to use, JVM its options. Only for who accepted Mojang's EULA.
  vanilla: {
    terrain: true,
    prepare (dir, flat, view) { fs.writeFileSync(dir + '/server.properties', properties(flat, view)); fs.writeFileSync(dir + '/eula.txt', 'eula=true\n') },
    command: () => [process.env.JAVA25, ...(process.env.JVM ?? '-Xmx1024M -Xms1024M').split(' '), '-jar', `${ROOT}/vanilla/server.jar`, 'nogui'],
    files: () => [`${ROOT}/vanilla/server.jar`], console: true
  },
  pumpkin: {
    terrain: true,
    prepare (dir, flat, view) {
      fs.writeFileSync(dir + '/pumpkin.toml', `seed = "${SEED}"
default_difficulty = "Peaceful"
allow_nether = false
allow_end = false
spawn_protection = 0
[networking.java]
address = "127.0.0.1:${PORT}"
online_mode = false
encryption = false
max_players = 1000
view_distance = ${view}
simulation_distance = ${VIEW}
[networking.java.compression]
enabled = true
threshold = 256
level = 4
[networking.bedrock]
enabled = false
[commands]
use_tty = false
[update_checker]
enabled = false
[telemetry]
enabled = false
`)
      if (flat) fs.cpSync(`${ROOT}/pumpkin/flat-world`, dir + '/world', { recursive: true })
    },
    command: () => [`${ROOT}/pumpkin/glibc/ld-linux-x86-64.so.2`, '--library-path', `${ROOT}/pumpkin/glibc`, `${ROOT}/pumpkin/dl/server`],
    files: () => [`${ROOT}/pumpkin/dl/server`], console: true
  },
  calcite: {
    terrain: true,
    prepare (dir, flat, view) {
      fs.writeFileSync(dir + '/server.properties', properties(flat, view))
      fs.writeFileSync(dir + '/eula.txt', 'eula=true\n')
      fs.writeFileSync(dir + '/calcite.properties', 'console-dashboard=off\nrecord-inputs=false\nheartbeat=false\nauto-update=off\nprofile-upload=false\n')
      fs.cpSync(`${ROOT}/calcite/first/cache`, dir + '/cache', { recursive: true })
    },
    command: () => [`${ROOT}/calcite/app/calcite`],
    files: () => ['calcite', 'libwasmtime.so'].map(f => `${ROOT}/calcite/app/${f}`).concat(fs.readdirSync(`${ROOT}/calcite/first/cache`).map(f => `${ROOT}/calcite/first/cache/${f}`)),
    console: true
  }
}

// ---- processes
function tree (pid) {
  const kids = {}
  for (const d of fs.readdirSync('/proc')) {
    if (!/^\d+$/.test(d)) continue
    try { const s = fs.readFileSync(`/proc/${d}/stat`, 'utf8'); (kids[s.slice(s.lastIndexOf(')') + 2).split(' ')[1]] ??= []).push(+d) } catch {}
  }
  const all = [pid]
  for (let i = 0; i < all.length; i++) all.push(...(kids[all[i]] ?? []))
  return all
}
function cpuMs (pids) {
  let t = 0
  for (const p of pids) try { const s = fs.readFileSync(`/proc/${p}/stat`, 'utf8'); const f = s.slice(s.lastIndexOf(')') + 2).split(' '); t += +f[11] + +f[12] } catch {}
  return t * 1000 / HZ
}
function memory (pids) {
  const m = { rss: 0, pss: 0, own: 0, peak: 0 }
  for (const p of pids) {
    try {
      const st = fs.readFileSync(`/proc/${p}/status`, 'utf8'); const ro = fs.readFileSync(`/proc/${p}/smaps_rollup`, 'utf8')
      const v = (t, k) => +(t.match(new RegExp(`^${k}:\\s+(\\d+)`, 'm'))?.[1] ?? 0) / 1024
      m.rss += v(st, 'VmRSS'); m.peak += v(st, 'VmHWM'); m.own += v(st, 'RssAnon'); m.pss += v(ro, 'Pss')
    } catch {}
  }
  return m
}
const threadTimes = pid => Object.fromEntries(fs.readdirSync(`/proc/${pid}/task`).map(t => {
  try { const [run, , n] = fs.readFileSync(`/proc/${pid}/task/${t}/schedstat`, 'utf8').split(' ').map(Number); return [t, [run, n]] } catch { return [t, [0, 0]] }
}))

function status (port) {
  return new Promise(resolve => {
    const s = net.createConnection({ host: '127.0.0.1', port }); let got = Buffer.alloc(0)
    const end = v => { s.destroy(); resolve(v) }
    s.setTimeout(3000, () => end(null)); s.on('error', () => end(null)); s.on('close', () => resolve(null))
    const framed = (id, w) => { const b = Buffer.concat([Buffer.from([id]), w ? w.bytes() : Buffer.alloc(0)]); return Buffer.concat([Buffer.from([b.length]), b]) }
    s.on('connect', () => s.write(Buffer.concat([framed(0, P.handshake(P.PROTOCOL, '127.0.0.1', port, 1)), framed(0)])))
    s.on('data', d => {
      got = Buffer.concat([got, d])
      try { const r = new Reader(got); const n = r.varint(); if (got.length < n) return; r.varint(); end(JSON.parse(r.string(1 << 20))) } catch {}
    })
  })
}

let started = 0
class Server {
  constructor (name) { this.name = name; this.s = servers[name]; this.log = '' }
  // A folder with nothing of the last run in it, unless `keep`.
  async start ({ flat = true, view = VIEW, keep = false, mobs = opt.mobs === 'on' } = {}) {
    const dir = this.dir = `${ROOT}/${this.name}/run`
    if (!keep) { fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true }); this.s.prepare(dir, flat, view) }
    const hidden = Object.keys(servers).filter(n => n !== this.name).map(n => `${ROOT}/${n}`).concat(`${ROOT}/tool`, '/data/home').filter(d => fs.existsSync(d))
    const line = hidden.map(d => `mount -t tmpfs none ${d}`).join(' && ') + ` && cd ${dir} && exec taskset -c ${SERVER_CPUS} "$@"`
    this.exit = undefined; this.log = ''
    const t0 = performance.now()
    this.p = spawn('unshare', ['-m', 'sh', '-c', line, 'sh', ...this.s.command()], { stdio: ['pipe', 'pipe', 'pipe'], env: { PATH: process.env.PATH, HOME: dir, LANG: 'C.UTF-8', BMC_SESSION_SERVER: 'http://127.0.0.1:1' } })
    this.p.stdin.on('error', () => {})
    this.p.stdout.on('data', d => { this.log += d }); this.p.stderr.on('data', d => { this.log += d })
    this.asked = false; const nth = ++started
    this.gone = new Promise(resolve => this.p.on('exit', (c, sig) => { this.exit = c ?? sig; this.keep(nth, t0); resolve() }))
    for (;;) {
      const s = await status(PORT)
      if (s) { this.info = s; break }
      if (this.exit !== undefined || performance.now() - t0 > 60000) throw new Error(`${this.name} did not start (exit ${this.exit}): ${this.log.slice(-1500)}`)
      await sleep(2)
    }
    this.startMs = performance.now() - t0
    if (opt.bar === 'off') { await sleep(500); this.say('gamerule locator_bar false') } // without the locator bar, to see what it costs
    if (!mobs) { await sleep(500); this.say('gamerule spawn_mobs false') } // --mobs on: as a player would run it, all of them
  }

  // Its whole log beside the results, and how it ended: a server that is gone in the middle has to say why.
  keep (nth, t0) {
    if (!opt.out.endsWith('.jsonl')) return
    const dir = opt.out.replace(/\.jsonl$/, '-logs'); fs.mkdirSync(dir, { recursive: true }); const file = `${String(nth).padStart(3, '0')}-${this.name}.log`
    fs.writeFileSync(`${dir}/${file}`, this.log)
    put({ what: 'end', name: this.name, log: file, code: this.exit, asked: this.asked, seconds: (performance.now() - t0) / 1000, ...(this.asked ? {} : { said: this.log.split('\n').filter(l => /FATAL|ERROR|WARN|rror|panic/.test(l)).slice(-6).map(l => l.slice(0, 200)) }) })
  }

  say (line) { this.p.stdin.write(line + '\n') }
  // How many entities but players there are: whether a server really has the mobs it is said to run with. null: it can't say.
  async mobs () {
    const from = this.log.length; this.say('execute if entity @e[type=!player]')
    for (let i = 0; i < 40; i++) { await sleep(50); const said = this.log.slice(from); const m = said.match(/[Tt]est passed[^\n]*?[Cc]ount:? *(\d+)/); if (m) return +m[1]; if (/[Tt]est failed/.test(said)) return 0 }
    return null
  }
  pids () { return tree(this.p.pid) }
  async stop () {
    if (this.exit === undefined) this.asked = true
    this.p.kill('SIGTERM')
    const late = setTimeout(() => { for (const p of this.pids()) try { process.kill(p, 'SIGKILL') } catch {} }, 30000)
    await this.gone; clearTimeout(late)
    fs.writeFileSync(`${ROOT}/${this.name}/last.log`, this.log)
  }

  // The thread that wakes twenty times a second while nobody is here.
  async findTick () {
    if (!this.s.tickThread) return
    const a = threadTimes(this.p.pid); await sleep(3000); const b = threadTimes(this.p.pid)
    this.tick = Object.keys(b).map(t => [t, Math.abs((b[t][1] - (a[t]?.[1] ?? 0)) / 3 - 20)]).sort((x, y) => x[1] - y[1])[0][0]
  }
}

class Swarm {
  constructor (n, { view = VIEW, batch = 25, from = 0 } = {}) {
    this.n = n; this.next = 1
    const k = Math.min(BOT_WORKERS, n)
    this.workers = Array.from({ length: k }, (_, i) => ({ first: i, w: new Worker(new URL('./swarm.mjs', import.meta.url), { workerData: { ids: Array.from({ length: n }, (_, j) => j).filter(j => j % k === i).map(j => j + from), opts: { port: PORT, view, batch } } }) }))
  }

  async ask (m) {
    const id = this.next++
    const got = await Promise.all(this.workers.map(({ w, first }) => new Promise((resolve, reject) => {
      const f = r => { if (r.id === id) { w.off('message', f); w.off('error', reject); resolve(r) } }
      w.on('message', f); w.once('error', reject)
      w.postMessage({ ...m, id, first, stride: this.workers.length })
    })))
    return { bots: got.flatMap(g => g.bots ?? []), lag: Math.max(...got.map(g => g.lagP99 ?? 0)), kinds: got.reduce((a, g) => g.kinds ? a.map((v, i) => v + g.kinds[i]) : a, new Float64Array(1024)) }
  }

  // Every bot has the `want` chunks its view holds and none came for 1.5 s. A server that sends nothing for
  // 10 s before that has stalled.
  async settled (want = 473, limit = 30000) {
    const t0 = Date.now(); let pause = 0
    for (;;) {
      const r = await this.ask({ do: 'look' })
      const last = Math.max(...r.bots.map(b => b.lastChunk ?? 0))
      const fewest = Math.min(...r.bots.map(b => b.total.chunks)); const quiet = last ? Date.now() - last : 0
      if (fewest < want) pause = Math.max(pause, quiet)
      if (fewest >= want && quiet > 1500) return { ...r, last, pause }
      if (quiet > 10000 || Date.now() - t0 > limit) return { ...r, last, pause, fewest, unfinished: true }
      await sleep(250)
    }
  }
}

// ---- the measurements
const out = fs.openSync(opt.out, 'a')
// Processor time the host gave to others while we wanted it, in % of all we had, since the last result.
const cpuLine = () => fs.readFileSync('/proc/stat', 'utf8').split('\n')[0].split(/\s+/).slice(1, 9).map(Number)
let line0 = cpuLine()
function stolen () { const now = cpuLine(); const d = now.map((v, i) => v - line0[i]); line0 = now; return d[7] / Math.max(1, d.reduce((a, b) => a + b)) * 100 }
let refused = 0 // how many results are none: then this ends with exit code 2
const put = raw => {
  if (raw.run) raw.stolenPercent = stolen()
  const r = checked(raw)
  if (r.broke) { refused++; process.stderr.write(`\n!!!! ${r.name}, ${r.what}${r.bots ? ` with ${r.bots} players` : ''}, run ${r.run}: ${r.broke}\n\n`) }
  fs.writeSync(out, JSON.stringify(r) + '\n'); process.stderr.write(JSON.stringify(r).slice(0, 260) + '\n') }
const only = new Set(opt.only.split(','))
const problems = bots => { const e = bots.filter(b => b.error); return e.length ? { failed: e.length, why: [...new Set(e.map(b => b.error))].slice(0, 3) } : { failed: 0 } }

async function measureStart (name, run) {
  const s = new Server(name); await s.start()
  const fresh = s.startMs; await sleep(1000); await s.stop()
  await s.start({ keep: true }); const again = s.startMs
  await s.stop()
  put({ what: 'start', name, run, freshMs: fresh, againMs: again })
}
// From the launch until the first player is in the world with every chunk: --only ready --mobs on.
async function measureReady (name, run) {
  for (const keep of [false, true]) {
    const s = new Server(name); const t0 = Date.now(); await s.start({ keep }); const answers = Date.now() - t0
    let r, w
    for (;;) { w = new Swarm(1); r = await w.ask({ do: 'join', gap: 0 }); if (r.bots[0].joined) break; await w.ask({ do: 'close' }).catch(() => {}); await sleep(20); if (Date.now() - t0 > 90000) throw new Error('nobody could join: ' + r.bots[0].error) }
    const joined = Date.now() - t0; const done = await w.settled()
    put({ what: 'ready', name, run, keep, answersMs: answers, joinedMs: joined, chunksMs: done.last - t0, unfinished: done.unfinished })
    await w.ask({ do: 'close' }); await s.stop()
  }
}
async function measureIdle (name, run) {
  const s = new Server(name); await s.start(); await sleep(10000)
  const c0 = cpuMs(s.pids()); const t0 = performance.now(); await sleep(15000)
  const c1 = cpuMs(s.pids()); const t1 = performance.now()
  put({ what: 'idle', name, run, cpuPercent: (c1 - c0) / (t1 - t0) * 100, memory: memory(s.pids()), threads: s.pids().reduce((n, p) => n + fs.readdirSync(`/proc/${p}/task`).length, 0) })
  await s.stop()
}
// With `made` somebody is there already and every chunk made, so that only what each player costs is measured: --only joinmade.
async function measureJoin (name, run, made = false) {
  const n = 200; const s = new Server(name); await s.start(); await sleep(3000)
  const host = made && new Swarm(1, { from: n }); if (host) { await host.ask({ do: 'join', gap: 0 }); await host.settled() }
  const w = new Swarm(n); const c0 = cpuMs(s.pids())
  const r = await w.ask({ do: 'join', gap: 0 })
  const ok = r.bots.filter(b => b.joined)
  const first = Math.min(...r.bots.map(b => b.started)); const last = Math.max(...ok.map(b => b.started + b.joinMs))
  const done = await w.settled()
  put({ what: made ? 'joinmade' : 'join', name, run, bots: n, ...problems(done.bots), joinsPerSecond: ok.length / (last - first) * 1000, joinMsMedian: median(ok.map(b => b.joinMs)), allChunksMs: done.last - first, unfinished: done.unfinished, fewestChunks: done.fewest, longestPauseMs: done.pause, chunksEach: median(done.bots.map(b => b.total.chunks)), kbEach: median(done.bots.map(b => b.total.bytes)) / 1024, cpuMsPerJoin: (cpuMs(s.pids()) - c0) / n, peakMb: memory(s.pids()).peak })
  await w.ask({ do: 'close' }); if (host) await host.ask({ do: 'close' }); await s.stop()
}
// What each player is sent in a second, by packet: how many and how many bytes of it.
function kinds (k, per) {
  const names = Object.fromEntries(Object.entries(P.ID.play.s2c).map(([n, id]) => [id, n]))
  return Object.fromEntries(Array.from({ length: 512 }, (_, i) => [i === 511 ? 'compressed' : names[i] ?? i, [+(k[i * 2] / per).toFixed(2), Math.round(k[i * 2 + 1] / per)]]).filter(([, [n]]) => n > 0).sort((a, b) => b[1][1] - a[1][1]))
}
async function measureLoad (name, run, n, mode) {
  const s = new Server(name); await s.start(); await sleep(2000); await s.findTick()
  const w = new Swarm(n)
  await w.ask({ do: 'join', gap: 20 })
  const ready = await w.settled()
  await w.ask({ do: 'mode', mode }); await sleep(3000)
  await w.ask({ do: 'mark' })
  const seconds = +opt.seconds; const own = []; const slices = []
  const every = threadTimes(s.p.pid); const pids = s.pids(); const c0 = cpuMs(pids); const b0 = process.cpuUsage(); const t0 = performance.now()
  let last = s.tick && [threadTimes(s.p.pid)[s.tick][0], t0]
  const mark = s.log.length
  let asked = 0
  while (performance.now() - t0 < seconds * 1000) {
    await sleep(50)
    if (s.tick) { const now = [threadTimes(s.p.pid)[s.tick][0], performance.now()]; slices.push((now[0] - last[0]) / 1e6 / (now[1] - last[1]) * 50); last = now }
    if (s.s.console && performance.now() - t0 > (asked + 1) * 5000) { asked++; s.say('tick query') }
  }
  const later = threadTimes(s.p.pid); const others = new Map()
  for (const t of Object.keys(later)) { let n = 'gone'; try { n = fs.readFileSync(`/proc/${s.p.pid}/task/${t}/comm`, 'utf8').trim() } catch {} const ms = (later[t][0] - (every[t]?.[0] ?? 0)) / 1e6 / seconds / 20; if (ms > 0.02) others.set(n + ' ' + t, +ms.toFixed(2)) }
  const c1 = cpuMs(pids); const t1 = performance.now(); const bu = process.cpuUsage(b0); const m = memory(pids)
  const r = await w.ask({ do: 'look' })
  const said = s.log.slice(mark); const mobs = await s.mobs()
  for (const x of said.matchAll(/verage time per tick: ([\d.]+) ?ms/g)) own.push(+x[1])
  const p99 = [...said.matchAll(/P99: ([\d.]+) ?ms/g)].map(x => +x[1])
  const secs = (t1 - t0) / 1000; const alive = r.bots.filter(b => b.joined && !b.closed)
  const sum = k => alive.reduce((a, b) => a + b.during[k], 0)
  const tps = median(alive.map(b => b.tps).filter(x => x))
  put({
    what: 'load', name, run, bots: n, mode, mobs, unfinished: ready.unfinished, fewestChunks: ready.fewest, seconds: secs, ...problems(r.bots),
    cpuPercent: (c1 - c0) / (t1 - t0) * 100, tps, cpuMsPerTick: (c1 - c0) / secs / (tps ?? 20),
    tickMs: own.length ? median(own) : slices.length ? slices.reduce((a, b) => a + b) / slices.length : null,
    tickP99: p99.length ? median(p99) : slices.length ? at(slices, 0.99) : null, tickFrom: own.length ? 'its own' : 'thread',
    threadMs: slices.length ? slices.reduce((a, b) => a + b) / slices.length : undefined, threadP99: slices.length ? at(slices, 0.99) : undefined,
    memory: m, kbPerBotSecond: alive.length ? sum('bytes') / 1024 / alive.length / secs : null, framesPerBotSecond: sum('frames') / alive.length / secs,
    chunksPerBotSecond: sum('chunks') / alive.length / secs, corrections: sum('corrections'), spawnY: alive[0]?.at.y,
    kinds: kinds(r.kinds, alive.length * secs), bar: opt.bar ?? 'on', others: Object.fromEntries(others),
    botLagP99: r.lag, botCpuPercent: (bu.user + bu.system) / 1000 / (t1 - t0) * 100
  })
  await w.ask({ do: 'close' }); await s.stop()
}
// Players who live on a server: three towns with their machines, people far out and in the air (town/). Everybody has something to do,
// and the result counts only when they did it and the machines ran.
async function measureTown (name, run) {
  const s = new Server(name); await s.start({ flat: false, mobs: true }); await sleep(1000); await s.findTick()
  const t0 = performance.now(); const world = await Town.raise(s); const raised = (performance.now() - t0) / 1000
  const all = Town.cast(); const w = new Town.People(all, { port: PORT, view: VIEW, seed: 26401 })
  await w.ask('join'); await Town.equip(s, all); await sleep(3000); const ready = await w.settled(400)
  await world.release(); await Town.lift(s, all); await sleep(300); await w.ask('begin'); await sleep(+(opt.warm ?? 20) * 1000); await w.ask('zero')
  if (opt.signal) process.kill(s.p.pid, opt.signal) // for a profiler that waits for it
  const seconds = +opt.seconds; const pids = s.pids(); const every = threadTimes(s.p.pid); const c0 = cpuMs(pids); const b0 = process.cpuUsage(); const mark = s.log.length
  const slices = []; const began = performance.now(); let last = s.tick && [every[s.tick][0], began]; let asked = 0
  while (performance.now() - began < seconds * 1000) {
    await sleep(50)
    if (s.tick) { const now = [threadTimes(s.p.pid)[s.tick][0], performance.now()]; slices.push((now[0] - last[0]) / 1e6 / (now[1] - last[1]) * 50); last = now }
    if (performance.now() - began > (asked + 1) * 5000) { asked++; s.say('tick query') }
  }
  const secs = (performance.now() - began) / 1000; const cpu = cpuMs(pids) - c0; const bu = process.cpuUsage(b0); const later = threadTimes(s.p.pid); const m = memory(pids)
  const { people, lag } = await w.ask('look'); const said = s.log.slice(mark); const mobs = await s.mobs(); const worked = await Town.machines(s); const kinds = opt.count && await Town.census(s, opt.count.split(','))
  const others = {}; for (const t of Object.keys(later)) { const ms = (later[t][0] - (every[t]?.[0] ?? 0)) / 1e6 / secs / 20; if (ms > 0.02) try { others[fs.readFileSync(`/proc/${s.p.pid}/task/${t}/comm`, 'utf8').trim() + ' ' + t] = +ms.toFixed(2) } catch {} }
  const own = k => median([...said.matchAll(k)].map(x => +x[1])); const sum = k => people.reduce((a, p) => a + p[k], 0)
  const lazy = Town.idle(people, secs); const roles = {}; for (const p of people) (roles[p.role] ??= []).push(p.done)
  const broke = lazy.length > 2 ? `${lazy.length} players did not play: ${lazy.join('; ')}` : worked.sorted[0] < worked.sorted[1] * 0.8 || worked.filters[0] < worked.filters[1] ? `the sorters did not sort: ${worked.sorted.join(' of ')} chests, ${worked.filters.join(' of ')} filters` : undefined
  put({ what: 'town', name, run, bots: all.length, ...problems(people), unfinished: ready.unfinished, fewestChunks: ready.fewest, seconds: secs, raisedSeconds: raised, mobs, kinds, worked, lazy, roles,
    cpuPercent: cpu / secs / 10, tickMs: own(/verage time per tick: ([\d.]+) ?ms/g), tickP50: own(/P50: ([\d.]+) ?ms/g), tickP95: own(/P95: ([\d.]+) ?ms/g), tickP99: own(/P99: ([\d.]+) ?ms/g), threadMs: slices.length ? slices.reduce((a, b) => a + b) / slices.length : undefined, threadP50: median(slices), threadP99: slices.length ? at(slices, 0.99) : undefined,
    // `threadMs` is per 50 ms of the clock: a server that can't keep up always shows about 50 there, less what the host takes. This is per tick.
    threadPerTickMs: slices.length ? slices.reduce((a, b) => a + b) / slices.length / 50 * Math.max(50, own(/verage time per tick: ([\d.]+) ?ms/g)) : undefined,
    memory: m, kbPerBotSecond: sum('bytes') / 1024 / people.length / secs, chunks: sum('chunks'), corrections: sum('corrections'), corrected: Object.fromEntries(people.filter(p => p.corrections).map(p => [p.name, p.corrections])), waited: Object.fromEntries(people.filter(p => p.waited).map(p => [p.name, p.waited])), others, botLagP99: lag, botCpuPercent: (bu.user + bu.system) / 1000 / secs / 10,
    faults: Object.fromEntries(people.filter(p => Object.keys(p.faults).length).map(p => [p.name, p.faults])), extra: Object.fromEntries(people.map(p => [p.name, p.extra])), broken: [...new Set(people.flatMap(p => p.broken))].slice(0, 5), broke })
  await w.ask('close').catch(() => {}); await s.stop()
}
async function measureChunks (name, run) { // one player with the widest view, in terrain nobody has seen
  if (!servers[name].terrain) { put({ what: 'chunks', name, run, skipped: 'its world is flat' }); return }
  const s = new Server(name); await s.start({ flat: false, view: 32 }); await sleep(5000)
  const w = new Swarm(1, { view: 32, batch: 64 }); const c0 = cpuMs(s.pids())
  const r = await w.ask({ do: 'join', gap: 0 }); const done = await w.settled(3725, 120000); const b = done.bots[0]
  put({ what: 'chunks', name, run, ...problems(r.bots), chunks: b.total.chunks, seconds: (done.last - b.started) / 1000, perSecond: b.total.chunks / (done.last - b.started) * 1000, kbPerChunk: b.total.bytes / 1024 / b.total.chunks, cpuMsPerChunk: (cpuMs(s.pids()) - c0) / b.total.chunks, peakMb: memory(s.pids()).peak, unfinished: done.unfinished, fewestChunks: done.fewest })
  // With --rest N: what it holds N seconds later, the player standing still.
  if (+opt.rest) { await sleep(+opt.rest * 1000); const m = memory(s.pids()); put({ what: 'rest', name, run, seconds: +opt.rest, rssMb: m.rss, ownMb: m.own }) }
  await w.ask({ do: 'close' }); await s.stop()
}
// A herd of 1,000 cows around one player, all of them awake, without natural spawning: what a mob costs.
async function measureHerd (name, run) {
  const s = new Server(name); await s.start(); await sleep(1500); s.say('gamerule spawn_mobs false'); await s.findTick()
  const w = new Swarm(1); await w.ask({ do: 'join', gap: 0 }); await w.settled()
  for (let i = 0; i < 1000; i++) { s.say(`summon cow ${(i % 32) * 2 - 31}.5 -60 ${(i >> 5) * 2 - 31}.5`); if (i % 50 === 49) await sleep(50) }
  await sleep(5000)
  const pids = s.pids(); const mark = s.log.length; const time = () => s.tick ? threadTimes(s.p.pid)[s.tick][0] : 0
  const c0 = cpuMs(pids); const h0 = time(); const t0 = performance.now()
  for (let i = 1; i <= +opt.seconds / 5; i++) { await sleep(t0 + i * 5000 - performance.now()); s.say('tick query') }
  const secs = (performance.now() - t0) / 1000; const cpu = cpuMs(pids) - c0; const thread = time() - h0; await sleep(300)
  const said = s.log.slice(mark); const all = k => [...said.matchAll(k)].map(x => +x[1]); const mobs = await s.mobs()
  put({ what: 'herd', name, run, mobs, seconds: secs, tickMs: median(all(/verage time per tick: ([\d.]+) ?ms/g)), tickP99: median(all(/P99: ([\d.]+) ?ms/g)), threadMs: s.tick ? thread / 1e6 / secs / 20 : undefined, cpuMsPerTick: cpu / secs / 20, memory: memory(pids), ...(mobs >= 900 ? {} : { broke: `only ${mobs} of 1,000 cows are there` }) })
  await w.ask({ do: 'close' }); await s.stop()
}
// Players in the air above terrain nobody has seen, each walking its own way: the makers of chunks and the tick want
// the same processors. Not among the usual measurements: --only walk. bmc only, it talks to its console.
async function measureWalk (name, run) {
  const n = +opt.walkers; const s = new Server(name); await s.start({ flat: false }); await sleep(3000)
  const w = new Swarm(n); await w.ask({ do: 'join', gap: 40 }); await w.settled(400, 60000)
  s.say('gamerule locator_bar false') // with many players it takes most of a tick and hides what is measured here
  s.say('gamemode creative @a'); s.say('execute as @a at @s run tp @s ~ 220 ~'); await sleep(2000)
  await w.ask({ do: 'mode', mode: 'spread' }); await sleep(5000)
  await w.ask({ do: 'mark' }); const pids = s.pids(); const c0 = cpuMs(pids); const t0 = performance.now(); const mark = s.log.length
  for (let i = 1; i <= +opt.seconds / 5; i++) { await sleep(t0 + i * 5000 - performance.now()); s.say('tick query') }
  await sleep(300); const cpu = cpuMs(pids) - c0; const secs = (performance.now() - t0) / 1000
  const r = await w.ask({ do: 'look' }); const said = s.log.slice(mark); const alive = r.bots.filter(b => b.joined && !b.closed)
  const all = k => [...said.matchAll(k)].map(x => +x[1])
  const p99 = all(/P99: ([\d.]+) ?ms/g); const chunks = alive.reduce((a, b) => a + b.during.chunks, 0)
  put({ what: 'walk', name, run, bots: n, locatorBar: false, ...problems(r.bots), seconds: secs, tickMs: median(all(/verage time per tick: ([\d.]+) ?ms/g)), tickP99: median(p99), worstP99: Math.max(...p99), p99, tps: median(alive.map(b => b.tps).filter(x => x)), chunksPerSecond: chunks / secs, cpuPercent: cpu / secs / 10, corrections: alive.reduce((a, b) => a + b.during.corrections, 0), peakMb: memory(pids).peak, botLagP99: r.lag })
  await w.ask({ do: 'close' }); await s.stop()
}
// Players 400 blocks from one another in normal land, so that nobody shares a chunk, standing still with mobs coming: a small
// server on an ordinary evening. The walkers of `load` start from one place on flat land and share most of theirs. Every server is
// told the same at its console. `--apart 25,100`: how many.
async function measureApart (name, run, n) {
  const s = new Server(name); await s.start({ flat: false }); await sleep(3000); await s.findTick()
  const w = new Swarm(n); await w.ask({ do: 'join', gap: 40 }); const here = await w.settled(400, 60000)
  for (const l of ['difficulty normal', 'gamerule spawn_mobs true', 'time set 18000', 'gamemode creative @a', ...(opt.bar === 'off' ? ['gamerule locator_bar false'] : [])]) s.say(l)
  const side = Math.ceil(Math.sqrt(n)); const t = performance.now()
  for (let i = 0; i < n; i++) s.say(`tp B${i} ${(i % side) * 400 + 200} 205 ${Math.floor(i / side) * 400 + 200}`)
  const there = await w.settled(Math.max(...here.bots.map(b => b.total.chunks)) + 380, 240000); const landMs = performance.now() - t
  // Fewer players make a quick server: without all of them, or their land, there is no result.
  const whole = (bots, when) => { const p = problems(bots); if (p.failed) throw new Error(`no result: ${p.failed} of ${n} players were gone ${when}: ${p.why.join('; ')}`) }
  whole(there.bots, 'before it began'); if (there.unfinished && there.fewest < 800) throw new Error(`no result: a player had only ${there.fewest} chunks, of here and there together`)
  await sleep(10000) // the light and water of new land
  await w.ask({ do: 'mark' }); const pids = s.pids(); const c0 = cpuMs(pids); const a = Object.fromEntries(pids.map(p => [p, threadTimes(p)])); const t0 = performance.now(); const mark = s.log.length
  const ticked = () => { const v = threadTimes(s.p.pid)[s.tick]; if (!v) throw new Error('the server stopped'); return v[0] }
  let last = s.tick && [ticked(), t0]; let asked = 0
  while (performance.now() - t0 < +opt.seconds * 1000) {
    await sleep(50)
    if (s.tick) { last = [ticked(), performance.now()] }
    if (performance.now() - t0 > (asked + 1) * 5000) { asked++; s.say('tick query') }
  }
  await sleep(500); const secs = (performance.now() - t0) / 1000; const cpu = cpuMs(pids) - c0
  // The thread that worked most, as not every server says which one is its tick's.
  const most = Math.max(...pids.flatMap(p => Object.entries(threadTimes(p)).map(([k, v]) => (v[0] - (a[p]?.[k]?.[0] ?? 0)) / 1e6)))
  const mobs = await s.mobs()
  const r = await w.ask({ do: 'look' }); const said = s.log.slice(mark); const all = k => [...said.matchAll(k)].map(x => +x[1])
  const tps = median(r.bots.filter(b => b.joined && !b.closed).map(b => b.tps).filter(x => x)); const m = memory(pids)
  whole(r.bots, 'at the end')
  put({
    what: 'apart', name, run, bots: n, ...problems(r.bots), unfinished: there.unfinished, fewestChunks: there.fewest, landMs, seconds: secs, tps, tickMs: median(all(/verage time per tick: ([\d.]+) ?ms/g)), tickP99: median(all(/P99: ([\d.]+) ?ms/g)),
    busiestThreadMs: most / secs / (tps ?? 20), threadMs: last ? (last[0] - a[s.p.pid][s.tick][0]) / 1e6 / secs / (tps ?? 20) : undefined, cpuMsPerTick: cpu / secs / (tps ?? 20), mobs, bar: opt.bar ?? 'on', botLagP99: r.lag, rssMb: m.rss
  })
  await w.ask({ do: 'close' }); await s.stop()
}

// Players among mobs that fight, think and breed, in normal terrain and in the nether, with saving meanwhile; then the same world
// again from the disk. It is there for tools/size/profile, which needs to see all of this run: --only life. bmc only.
async function measureLife (name, run) {
  if (name !== 'bmc') return
  const n = 12; const s = new Server(name); await s.start({ flat: false }); await sleep(1000)
  let w = new Swarm(n); await w.ask({ do: 'join', gap: 40 }); await w.settled(400, 60000)
  const mark = s.log.length
  for (const l of ['difficulty normal', 'time set 18000', 'effect give @a resistance 1000 4', 'gamerule spawn_mobs true']) s.say(l)
  const around = (mob, x, z, more = '') => s.say(`execute at @a run summon ${mob} ~${x} ~1 ~${z} ${more}`.trim())
  for (let i = 0; i < 3; i++) {
    for (const m of ['zombie', 'skeleton', 'spider', 'creeper', 'piglin{IsImmuneToZombification:1b}', 'pillager']) { const [id, tag] = m.split(/(?=\{)/); around(id, 4 + i, -4 + i, tag) }
    for (const m of ['villager', 'villager', 'iron_golem', 'cow', 'wolf', 'axolotl', 'item', 'hoglin']) if (m !== 'item') around(m, -4 - i, 4 + i)
  }
  await w.ask({ do: 'mode', mode: 'spread' }); await sleep(8000); s.say('save-all'); await sleep(2000)
  s.say('execute in the_nether run tp @a 0 90 0'); await sleep(8000); s.say('save-all flush'); await sleep(1500)
  const said = s.log.slice(mark); const summoned = [...said.matchAll(/Summoned new/g)].length
  await w.ask({ do: 'close' }); await s.stop()
  await s.start({ flat: false, keep: true }); w = new Swarm(n); await w.ask({ do: 'join', gap: 40 }); await w.settled(400, 60000)
  await w.ask({ do: 'mode', mode: 'spread' }); await sleep(4000); s.say('tick query'); await sleep(300)
  put({ what: 'life', name, run, bots: n, summoned, tickP99: +(s.log.match(/P99: ([\d.]+) ?ms/)?.[1] ?? 0) })
  await w.ask({ do: 'close' }); await s.stop()
  if (summoned < 30 * n) throw new Error(`only ${summoned} mobs were summoned: ${said.slice(0, 1500)}`)
}
// Block entities at work beside one player, each kind by itself and all together, against the same world without them. Not among
// the usual measurements: --only tiles. bmc only: the others are not told what to do at their consoles in this way.
// Every hopper of a chain passes items on for the whole time; those at rest are the same chains without an item.
const stacks = (n, item, count) => `Items:[${Array.from({ length: n }, (_, i) => `{Slot:${i}b,id:"minecraft:${item}",count:${count}}`)}]`
const rows = Array.from({ length: 40 }, (_, i) => i * 2 - 40)
const bee = '{entity_data:{id:"minecraft:bee"},min_ticks_in_hive:1000000,ticks_in_hive:0}'
const spawner = (rules, y) => `fill -30 ${y} -5 -11 ${y} 4 spawner{Delay:20s,MinSpawnDelay:200s,MaxSpawnDelay:800s,MaxNearbyEntities:0s,RequiredPlayerRange:100s,SpawnData:{${rules}entity:{id:"minecraft:pig"}}}`
const TILES = {
  nothing: [],
  'hoppers at rest': rows.map(z => `fill -25 -58 ${z} 24 -58 ${z} hopper[facing=east]`),
  hoppers: rows.flatMap(z => [`setblock 25 -58 ${z} chest`, `fill -25 -58 ${z} 24 -58 ${z} hopper[facing=east]{${stacks(1, 'stone', 8)}}`, `setblock -25 -57 ${z} chest{${stacks(27, 'stone', 64)}}`]),
  furnaces: [`fill -30 -55 -12 -11 -55 12 furnace[lit=true]{lit_time_remaining:20000s,lit_total_time:20000s,cooking_total_time:200s,Items:[{Slot:0b,id:"minecraft:sand",count:64}]}`],
  spawners: [spawner('custom_spawn_rules:{},', -53)],
  // Pigs need grass below: nothing ever comes, and as in vanilla these try again in every tick.
  'spawners without a place for their mobs': [spawner('', -53)],
  hives: [`fill -30 -51 -7 -11 -51 7 beehive{bees:[${bee},${bee},${bee}]}`]
}
TILES['everything at work'] = ['hoppers', 'furnaces', 'spawners', 'hives'].flatMap(k => TILES[k])
async function measureTiles (name, run) {
  if (name !== 'bmc') return
  for (const [kind, lines] of Object.entries(TILES)) {
    const s = new Server(name); await s.start(); await sleep(500); await s.findTick()
    const w = new Swarm(1); await w.ask({ do: 'join', gap: 0 }); await w.settled()
    // Since 25 Dec 2026: the chunks have to be there before the blocks, which else sometimes met "That position is not loaded". These 64
    // chunks stay loaded in every kind, `nothing` too, so results from before cannot be compared with those from after.
    s.say('forceload add -64 -64 63 63'); await sleep(4000)
    const before = s.log.length; for (const l of lines) s.say(l)
    await sleep(6000)
    // Every line has to have worked, or this would measure an empty world.
    const done = [...s.log.slice(before).matchAll(/Successfully filled \d+ block|Changed the block at/g)].length
    if (done !== lines.length) { await w.ask({ do: 'close' }); await s.stop(); throw new Error(`${kind}: ${done} of ${lines.length} commands worked: ${s.log.slice(before, before + 400)}`) }
    // `tick query` rounds to 0.1 ms, too coarse here: the time the tick's own thread ran, in slices of a tick.
    const pids = s.pids(); const c0 = cpuMs(pids); const t0 = performance.now(); const slices = []
    const first = threadTimes(s.p.pid)[s.tick][0]; let last = [first, t0]
    while (performance.now() - t0 < +opt.seconds * 1000) {
      await sleep(50); const now = [threadTimes(s.p.pid)[s.tick][0], performance.now()]
      slices.push((now[0] - last[0]) / 1e6 / (now[1] - last[1]) * 50); last = now
    }
    const secs = (last[1] - t0) / 1000
    put({ what: 'tiles', name, run, kind, tickMs: (last[0] - first) / 1e6 / secs / 20, tickP99: at(slices, 0.99), cpuMsPerTick: (cpuMs(pids) - c0) / secs / 20, memory: memory(pids) })
    await w.ask({ do: 'close' }); await s.stop()
  }
}
// What one chunk costs on the wire, and which part of it: the same place in the flat world for everyone.
async function measurePackets (name, run) {
  const s = new Server(name); await s.start(); await sleep(1000)
  const b = new Bot({ port: PORT, name: 'Prober', viewDistance: VIEW }); const seen = []
  const inflate = b.conn.decompress.bind(b.conn)
  b.conn.decompress = body => {
    const raw = inflate(body); const r = new Reader(raw)
    if (b.state === 'play' && r.varint() === P.ID.play.s2c.level_chunk_with_light) {
      const c = decodeLevelChunk(r.rest())
      seen.push({ sent: body.length, whole: raw.length, sections: c.sectionBytes, sky: c.light.sky.length, block: c.light.block.length, heightmaps: c.heightmaps.length, bits: c.sections.map(x => `${x.blocks.bits}/${x.biomes.bits}`).join(' '), header: body.subarray(2, 6).toString('hex') })
    }
    return raw
  }
  await b.login(); const t0 = Date.now()
  while (Date.now() - t0 < 4000) await sleep(100)
  const mid = k => median(seen.map(c => c[k]))
  put({ what: 'packets', name, run, chunks: seen.length, chunkBytes: mid('sent'), chunkWhole: mid('whole'), sectionBytes: mid('sections'), skyLayers: mid('sky'), blockLayers: mid('block'), heightmaps: mid('heightmaps'), bits: seen[0]?.bits, header: seen[0]?.header })
  b.close(); await s.stop()
}

const size = f => fs.statSync(f).isDirectory() ? fs.readdirSync(f).reduce((a, x) => a + size(path.join(f, x)), 0) : fs.statSync(f).size
put({ what: 'machine', time: new Date().toISOString(), cpu: execSync('lscpu').toString().match(/Model name:\s+(.*)/)[1], cpus: +execSync('nproc'), memoryMb: Math.round(+fs.readFileSync('/proc/meminfo', 'utf8').match(/\d+/)[0] / 1024), kernel: execSync('uname -r').toString().trim(), node: process.version, load: fs.readFileSync('/proc/loadavg', 'utf8').split(' ')[0], options: opt })
const names = opt.servers.split(',')
for (const name of names) {
  const s = new Server(name); await s.start(); const info = s.info; await sleep(500); await s.stop()
  const files = servers[name].files().map(f => [path.basename(f), size(f)])
  put({ what: 'server', name, version: fs.existsSync(`${ROOT}/${name}/version`) ? fs.readFileSync(`${ROOT}/${name}/version`, 'utf8').trim() : '', says: info.version, files, bytes: files.reduce((a, f) => a + f[1], 0) })
}
const attempt = async (what, name, run, f) => { try { await f() } catch (e) { put({ what, name, run, broke: e.message.slice(0, 600) }); try { execSync(`pkill -9 -f ${ROOT}/${name}/`) } catch {} await sleep(1000) } }
// `--first 2 --runs 1` is the second of several runs that are measured one by one: whose turn it is goes by the number.
for (let run = +opt.first; run < +opt.first + +opt.runs; run++) {
  // The servers take turns, so that a change of the machine's mood hits all of them.
  const turn = names.map((_, i) => names[(i + run - 1) % names.length])
  for (const [what, f] of [['start', measureStart], ['ready', measureReady], ['idle', measureIdle], ['join', measureJoin], ['joinmade', (a, b) => measureJoin(a, b, true)], ['packets', measurePackets], ['chunks', measureChunks], ['walk', measureWalk], ['herd', measureHerd], ['tiles', measureTiles], ['life', measureLife], ['town', measureTown]]) {
    if (only.has(what)) for (const name of turn) await attempt(what, name, run, () => f(name, run))
  }
  if (only.has('apart')) for (const n of opt.apart.split(',').map(Number)) for (const name of turn) await attempt('apart', name, run, () => measureApart(name, run, n))
  if (only.has('load')) {
    for (const n of opt.bots.split(',').map(Number)) for (const mode of n === 1 ? ['spread'] : opt.modes.split(',')) for (const name of turn) await attempt('load', name, run, () => measureLoad(name, run, n, mode))
  }
}
if (refused) process.stderr.write(`\n!!!! ${refused} of the results above are NO measurements\n`)
process.exit(refused ? 2 : 0)
