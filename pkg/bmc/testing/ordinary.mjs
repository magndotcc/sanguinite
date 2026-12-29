// An ordinary world: normal land at night, one player, 300 mobs of 20 kinds within 64 blocks; what a tick costs.
//   node ordinary.mjs mojang|ours NAME OUT.jsonl     BIN=our program, SECS=40 how long, HEAP=Mojang's memory (2G), NATURAL=1: also mobs that come by themselves
// Run it without a network, as crowds.sh does (BED=ordinary.mjs ./crowds.sh ...): no server may ask anybody outside.
import { spawn } from 'child_process'; import fs from 'fs'; import os from 'os'; import path from 'path'; import { Worker } from 'worker_threads'
const ROOT = process.env.BMC_ROOT || path.join(os.homedir(), '.t3/projects/bmc'), H = os.homedir()
const { Rcon } = await import(path.join(ROOT, 'pkg/bmc/testing/rcon.mjs'))
const [who, name, out] = process.argv.slice(2), dir = `/dev/shm/crowds/ordinary-${name}`, port = 24311, SECS = Number(process.env.SECS || 40)
const sleep = ms => new Promise(r => setTimeout(r, ms))
const KINDS = ['cow', 'pig', 'sheep', 'chicken', 'horse', 'wolf', 'rabbit', 'zombie', 'skeleton', 'spider', 'creeper', 'witch', 'villager', 'iron_golem', 'cat', 'fox', 'goat', 'slime', 'enderman', 'bat']
fs.rmSync(dir, { recursive: true, force: true }); const fdir = dir + '/world/datapacks/c/data/c/function'; fs.mkdirSync(fdir, { recursive: true })
fs.writeFileSync(dir + '/eula.txt', 'eula=true\n'); fs.writeFileSync(dir + '/world/datapacks/c/pack.mcmeta', JSON.stringify({ pack: { description: 'c', min_format: 1, max_format: 9999, pack_format: 100, supported_formats: [1, 9999] } }))
const lines = []; for (let i = 0; i < 300; i++) { const a = i * 2.399963, r = 6 + 58 * Math.sqrt(i / 300); lines.push(`execute positioned ${(8 + r * Math.cos(a)).toFixed(1)} 0 ${(8 + r * Math.sin(a)).toFixed(1)} positioned over motion_blocking_no_leaves run summon ${KINDS[i % 20]} ~ ~ ~ {PersistenceRequired:1b}`) }
fs.writeFileSync(fdir + '/mobs.mcfunction', lines.join('\n') + '\n')
fs.writeFileSync(dir + '/server.properties', Object.entries({ 'server-port': port, 'server-ip': '127.0.0.1', 'online-mode': false, 'enable-rcon': true, 'rcon.port': port + 1, 'rcon.password': 'x', 'pause-when-empty-seconds': 0, 'max-tick-time': -1, 'view-distance': 10, 'simulation-distance': 10, 'level-seed': '114862964781274189', 'white-list': false, 'enforce-whitelist': false, 'spawn-protection': 0, difficulty: 'normal' }).map(e => e.join('=')).join('\n') + '\n')
let log = ''; const J = fs.readdirSync('/usr/lib/jvm').find(x => /^java-25/.test(x))
const proc = who === 'mojang' ? spawn(`/usr/lib/jvm/${J}/bin/java`, [`-Xmx${process.env.HEAP || '2G'}`, '-jar', H + '/.cache/bmc-ws/vbench/vanilla/server.jar', 'nogui'], { cwd: dir }) : spawn(process.env.BIN, [], { cwd: dir })
process.on('exit', () => proc.kill('SIGKILL')); for (const s of [proc.stdout, proc.stderr]) s.on('data', d => { log += d })
for (let i = 0; !/RCON running on/.test(log) || !/Done \(|Listening on/.test(log); i++) { if (i > 900 || proc.exitCode !== null) throw new Error('no start ' + log.slice(-2000)); await sleep(100) }
const rc = new Rcon(port + 1); let id = 2; await sleep(300)
const ask = async (k, t) => { const at = rc.got.length; rc.s.write(Rcon.packet(id++, k, t)); const end = Date.now() + 60000; while (rc.got.length === at) { if (rc.closed || Date.now() > end) throw new Error('no answer to ' + t + log.slice(-1500)); await sleep(1) } return rc.got[at].text }, cmd = t => ask(2, t)
await ask(3, 'x'); for (const c of ['gamerule advance_time false', 'time set midnight', ...(process.env.NATURAL ? [] : ['gamerule spawn_mobs false'])]) await cmd(c)
const bot = new Worker(path.join(ROOT, 'tools/bench/swarm.mjs'), { workerData: { ids: [1], opts: { port, batch: 64, view: 10 } } })
const tell = m => new Promise(r => { bot.once('message', r); bot.postMessage({ id: 1, ...m }) })
await tell({ do: 'join', gap: 0, stride: 1, first: 0 }); await cmd('gamemode creative @a'); await cmd('execute positioned 8 0 8 positioned over motion_blocking_no_leaves run tp @a ~ ~ ~')
await sleep(who === 'mojang' ? 25000 : 10000)
await cmd('execute positioned 8 0 8 positioned over motion_blocking_no_leaves run tp @a ~ ~ ~'); await cmd('kill @e[type=!player]'); await sleep(500); await cmd('function c:mobs')
const threads = () => { const m = new Map(); for (const t of fs.readdirSync(`/proc/${proc.pid}/task`)) try { m.set(t, Number(fs.readFileSync(`/proc/${proc.pid}/task/${t}/schedstat`, 'utf8').split(' ')[0]) / 1e6) } catch {} return m }
const time = async () => Number(/(\d+)(?!.*\d)/.exec(await cmd('time query gametime'))[1])
await sleep(who === 'mojang' ? 30000 : 10000)
await tell({ do: 'mark' }); const t0 = await time(), c0 = threads(), qs = []
for (let s = 0; s < SECS; s += 5) { await sleep(5000); qs.push([...(await cmd('tick query')).matchAll(/(\d+\.\d+) ?ms/g)].map(m => Number(m[1]))) }
const n = await time() - t0, c1 = threads(); let all = 0, top = 0; for (const [t, v] of c1) { const d = v - (c0.get(t) ?? 0); all += d; top = Math.max(top, d) }
const med = k => qs.map(q => q[k]).sort((a, b) => a - b)[qs.length >> 1], b = await tell({ do: 'look' }), left = Number(/count: (\d+)/i.exec(await cmd('execute if entity @e[type=!player]'))?.[1] ?? 0)
const rss = Number(/VmRSS:\s+(\d+)/.exec(fs.readFileSync(`/proc/${proc.pid}/status`, 'utf8'))[1]) / 1024
const r = { name, ticks: n, main: top / n, cpu: all / n, avg: med(0), p50: med(2), p95: med(3), p99: med(4), rss, sent: b.bots[0].during.bytes / n, left, bot: b.bots[0].error }
console.log(JSON.stringify(r, (k, v) => typeof v === 'number' ? Math.round(v * 100) / 100 : v)); fs.appendFileSync(out, JSON.stringify(r) + '\n')
proc.kill('SIGKILL'); fs.rmSync(dir, { recursive: true, force: true }); process.exit(0)
