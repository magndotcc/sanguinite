// Very many entities lying or standing close together: how long a tick takes then, in our server and in Mojang's.
//   node crowds.mjs mojang|ours OUT.json [SCENE-PATTERN]     BIN=our program, HEAP=Mojang's memory (2G),
//   AWAY=1: also let the player leave and come back; PROBE=1: also with nothing ticking and with nobody near
// Run it in a network of its own (see crowds.sh): no server may ask anybody outside.
import { spawn } from 'child_process'; import fs from 'fs'; import os from 'os'; import path from 'path'; import { Worker } from 'worker_threads'
const ROOT = process.env.BMC_ROOT || path.join(os.homedir(), '.t3/projects/bmc')
const { Rcon } = await import(path.join(ROOT, 'pkg/bmc/testing/rcon.mjs'))
const [who, out, only] = process.argv.slice(2), H = os.homedir(), dir = `/dev/shm/crowds/run-${who}-${path.basename(out, '.json')}`
const sleep = ms => new Promise(r => setTimeout(r, ms)), port = 24301, SIDE = 96, FROM = [16, -60, -48]
const stone = (n, more = '') => `{Item:{id:"minecraft:stone",count:${n}${more}}}`
// What one entity of the k-th place is.
const KINDS = {
  same: k => ['item', stone(1)], full: k => ['item', stone(33)], kinds: k => ['item', stone(33, `,components:{"minecraft:custom_data":{n:${k % 1000}}}`)],
  orb: k => ['experience_orb', `{Value:${1 + k % 1000}}`], hover: k => ['falling_block', '{NoGravity:1b,Time:1,DropItem:0b,BlockState:{Name:"minecraft:sand"}}'],
  sand: k => ['falling_block', '{Time:1,BlockState:{Name:"minecraft:sand"}}'], tnt: k => ['tnt', '{fuse:32000}'],
  cow: k => ['cow', ''], zombie: k => ['zombie', '{PersistenceRequired:1b,CanPickUpLoot:0b}'], villager: k => ['villager', ''],
  cart: k => ['minecart', ''], stand: k => ['armor_stand', ''],
}
// scene: kind, how many, place (spread, heap, water, hole)
const S = []
for (const n of [1000, 10000, 100000]) for (const p of ['spread', 'heap', 'water']) for (const k of ['same', 'full', 'kinds']) if (!(k === 'full' && p !== 'heap')) S.push([k, n, p])
for (const n of [1000, 10000]) for (const p of ['spread', 'heap']) for (const k of ['orb', 'tnt', 'stand', 'hover']) S.push([k, n, p])
S.push(['orb', 1000, 'water'], ['orb', 10000, 'water'], ['tnt', 10000, 'water'], ['sand', 9216, 'spread'])
for (const n of [100, 500]) for (const k of ['cow', 'zombie', 'villager', 'cart']) S.push([k, n, 'hole'])
S.push(['cart', 1000, 'spread'], ['cow', 1000, 'spread'])
const list = S.filter(s => !only || new RegExp(only).test(s.join('-')))

fs.rmSync(dir, { recursive: true, force: true }); const fdir = dir + '/world/datapacks/c/data/c/function'; fs.mkdirSync(fdir, { recursive: true })
fs.writeFileSync(dir + '/eula.txt', 'eula=true\n'); fs.writeFileSync(dir + '/world/datapacks/c/pack.mcmeta', JSON.stringify({ pack: { description: 'c', min_format: 1, max_format: 9999, pack_format: 100, supported_formats: [1, 9999] } }))
fs.writeFileSync(dir + '/server.properties', Object.entries({ 'server-port': port, 'server-ip': '127.0.0.1', 'online-mode': false, 'level-type': 'minecraft\\:flat', 'generate-structures': false, 'enable-rcon': true, 'rcon.port': port + 1, 'rcon.password': 'x', 'pause-when-empty-seconds': 0, 'max-tick-time': -1, 'view-distance': 10, 'simulation-distance': 10, 'level-seed': 1, 'white-list': false, 'enforce-whitelist': false, 'spawn-protection': 0, difficulty: 'normal' }).map(e => e.join('=')).join('\n') + '\n')
for (const [k, n, p] of list) {
  const each = Math.min(n, 10000), wide = Math.ceil(Math.sqrt(each)), lines = []
  for (let i = 0; i < each; i++) {
    const [type, nbt] = KINDS[k](i)
    let x, z
    if (p === 'spread' || p === 'water') { x = k === 'sand' ? i % SIDE + 0.5 : (i % wide + 0.5) * SIDE / wide; z = k === 'sand' ? Math.floor(i / SIDE) + 0.5 : (Math.floor(i / wide) + 0.5) * SIDE / wide } else { x = SIDE / 2 + 0.3 + i % 20 * 0.02; z = SIDE / 2 + 0.3 + Math.floor(i / 20) % 20 * 0.02 }
    lines.push(`summon ${type} ~${x.toFixed(3)} ~ ~${z.toFixed(3)} ${nbt}`.trim())
  }
  fs.writeFileSync(`${fdir}/${k}_${n}_${p}.mcfunction`, lines.join('\n') + '\n')
}
let log = ''; const J = fs.readdirSync('/usr/lib/jvm').find(x => /^java-25/.test(x)), BIN = process.env.BIN || H + '/.cache/bmc-ws/lead-out29c/bmc'
const proc = who === 'mojang' ? spawn(`/usr/lib/jvm/${J}/bin/java`, [`-Xmx${process.env.HEAP || '2G'}`, '-jar', H + '/.cache/bmc-ws/vbench/vanilla/server.jar', 'nogui'], { cwd: dir }) : spawn(BIN, [], { cwd: dir })
process.on('exit', () => proc.kill('SIGKILL')); for (const s of [proc.stdout, proc.stderr]) s.on('data', d => { log += d; fs.appendFileSync(dir + '/out.log', d) })
for (let i = 0; !/RCON running on/.test(log) || !/Done \(|Listening on/.test(log); i++) { if (i > 900 || proc.exitCode !== null) throw new Error('no start ' + log.slice(-2000)); await sleep(100) }
const rc = new Rcon(port + 1); let id = 2; await sleep(300)
const ask = async (k, t) => { const at = rc.got.length; rc.s.write(Rcon.packet(id++, k, t)); const end = Date.now() + 240000; while (rc.got.length === at) { if (rc.closed || Date.now() > end) throw new Error('no answer to ' + t + '\n' + log.slice(-1500)); await sleep(1) } return rc.got[at].text }, cmd = t => ask(2, t)
await ask(3, 'x')
for (const c of ['gamerule max_command_sequence_length 10000000', 'gamerule max_block_modifications 1000000', 'gamerule spawn_mobs false', 'gamerule advance_weather false', 'gamerule random_tick_speed 0', 'gamerule advance_time false', 'gamerule max_entity_cramming 0', 'gamerule mob_griefing false', 'time set midnight']) { const a = await cmd(c); if (/Incorrect|Unknown/.test(a)) console.error(c, a) }
const bot = new Worker(path.join(ROOT, 'tools/bench/swarm.mjs'), { workerData: { ids: [1], opts: { port, batch: 64, view: 10 } } })
let seen; const tell = m => new Promise(r => { bot.once('message', r); bot.postMessage({ id: 1, ...m }) })
await tell({ do: 'join', gap: 0, stride: 1, first: 0 }); await cmd('gamemode creative @a'); await cmd('tp @a 8 -60 0'); await sleep(3000)
const time = async () => Number(/(\d+)(?!.*\d)/.exec(await cmd('time query gametime'))[1])
// The processor time of every thread, in ms, by its number.
const threads = () => { const m = new Map(); for (const t of fs.readdirSync(`/proc/${proc.pid}/task`)) try { m.set(t, Number(fs.readFileSync(`/proc/${proc.pid}/task/${t}/schedstat`, 'utf8').split(' ')[0]) / 1e6) } catch {} return m }
const rss = () => Number(/VmRSS:\s+(\d+)/.exec(fs.readFileSync(`/proc/${proc.pid}/status`, 'utf8'))[1]) / 1024
const at = FROM.join(' '), area = `${FROM[0]} -60 ${FROM[2]} ${FROM[0] + SIDE - 1}`, res = {}
const clean = async () => { await cmd('kill @e[type=!player]'); await sleep(200); await cmd('kill @e[type=!player]'); for (let y = -60; y < -56; y += 4) await cmd(`fill ${area} ${y + 3} ${FROM[2] + SIDE - 1} air`); await sleep(700) }
/** Lets the crowd be for `ticks` or `most` ms and says what a tick took. */
const watch = async (ticks, most) => {
  await tell({ do: 'mark' }); const t0 = await time(), w0 = performance.now(), c0 = threads()
  while (performance.now() - w0 < most && performance.now() - w0 < ticks * 50) await sleep(Math.min(500, ticks * 10))
  const t1 = await time(), w1 = performance.now(), c1 = threads(), n = t1 - t0, q = await cmd('tick query'), b = await tell({ do: 'look' })
  let all = 0, top = 0; for (const [t, v] of c1) { const d = v - (c0.get(t) ?? 0); all += d; top = Math.max(top, d) }
  const [avg, , p50, p95, p99] = [...q.replace(/\n/g, ' ').matchAll(/(\d+\.\d+) ?ms/g)].map(m => Number(m[1]))
  return { ticks: n, wall: (w1 - w0) / n, avg, q: q.replace(/\n/g, ' '), main: top / n, cpu: all / n, rss: rss(), sent: b.bots[0].during.bytes / n, bot: b.bots[0].error }
}
const run = async ([k, n, p]) => {
  const p0 = p
  await clean()
  if (p === 'water') { for (let x = 0; x < SIDE; x += 8) await cmd(`fill ${FROM[0] + x} -60 ${FROM[2]} ${FROM[0] + x} -60 ${FROM[2] + SIDE - 1} water`); await sleep(2000) }
  const mid = [FROM[0] + SIDE / 2, FROM[2] + SIDE / 2]
  if (p === 'hole') { await cmd(`fill ${mid[0] - 1} -60 ${mid[1] - 1} ${mid[0] + 1} -57 ${mid[1] + 1} glass`); await cmd(`fill ${mid[0]} -60 ${mid[1]} ${mid[0]} -57 ${mid[1]} air`) }
  const w = performance.now(); let r
  for (let i = 0; i < n; i += 10000) { r = await cmd(`execute positioned ${FROM[0] + (i / 10000 % 4) * 0.2} ${k === 'sand' ? -20 : k === 'hover' ? -55 : FROM[1]} ${FROM[2] + Math.floor(i / 40000) * 0.2} run function c:${k}_${n}_${p}`) }
  const load = performance.now() - w, first = await watch(40, 8000), then = await watch(100, 10000)
  // A save holds the tick up: how long until the server answers again.
  const s0 = performance.now(); await cmd('save-all'); await cmd('time query gametime'); const save = performance.now() - s0
  if (process.env.PROBE) { // where the time goes: nobody ticks; nobody sees them; every thread's program counter
    const secs = async () => { const c0 = threads(); await sleep(3000); const c1 = threads(); let top = 0; for (const [t, v] of c1) top = Math.max(top, v - (c0.get(t) ?? 0)); return (top / 60).toFixed(2) }
    const parts = { all: await secs() }
    if (process.env.SAMPLER) { const c0 = threads(); await sleep(500); let top = 0, tid; for (const [t, v] of threads()) if (v - (c0.get(t) ?? 0) > top) { top = v - (c0.get(t) ?? 0); tid = t }
      const s = spawn(process.env.SAMPLER, [String(proc.pid), tid, `${out}.${k}-${n}-${p0}.ips`, '6000'], { stdio: 'inherit' }); await new Promise(r => s.on('exit', r)) }
    await cmd('tick freeze'); await sleep(300); parts.frozen = await secs(); await cmd('tick unfreeze')
    await cmd('tp @a -130 -60 0'); await sleep(1500); parts.unseen = await secs(); await cmd('tp @a 8 -60 0'); await sleep(1500)
    console.log(who, [k, n, p].join('-'), 'ms of the main thread in 50 ms:', JSON.stringify(parts))
  }
  let away // The only player leaves the crowd and comes back: the longest time without an answer, in ms.
  if (process.env.AWAY) {
    const worst = async (to, ms) => { let most = 0; const end = performance.now() + ms; await cmd(`tp @a ${to}`); while (performance.now() < end) { const a = performance.now(); await cmd('time query gametime'); most = Math.max(most, performance.now() - a); await sleep(5) } return Math.round(most) }
    away = { leaving: await worst('5000 -60 0', 8000), back: await worst('8 -60 0', 8000), here: 0 }
    away.here = Number(/count: (\d+)/i.exec(await cmd('execute if entity @e[type=!player]'))?.[1] ?? 0); console.log(who, [k, n, p].join('-'), 'longest silence in ms:', JSON.stringify(away))
  }
  const left = /count: (\d+)/i.exec(await cmd('execute if entity @e[type=!player]'))?.[1] ?? 0
  res[[k, n, p].join('-')] = { load, save, away, first, then, left: Number(left) }
  const f = v => v.toFixed(1).padStart(8); console.log(who.padEnd(6), [k, n, p].join('-').padEnd(20), 'load', f(load), 'first 40', f(first.wall), f(first.main), 'then', f(then.ticks > 40 && then.wall < 51 ? then.avg : then.wall), 'main', f(then.main), 'cpu', f(then.cpu), 'MB', f(then.rss), 'save', f(save), 'sent', f(then.sent), 'left', left, then.bot ?? '')
  fs.writeFileSync(out, JSON.stringify(res, null, 1))
}
if (who === 'mojang') { const [k, n, p] = list[0]; await run(list[0]); await run(list[0]) } // warm
for (const s of list) try { await run(s) } catch (e) { console.log(who, s.join('-'), 'FAILED', e.message.slice(0, 600)); break }
proc.kill('SIGKILL'); fs.rmSync(dir, { recursive: true, force: true }); process.exit(0)
