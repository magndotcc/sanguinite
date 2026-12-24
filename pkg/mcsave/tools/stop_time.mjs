// How long the server takes to stop, and that nothing changed before it is lost:
//   node pkg/mcsave/tools/stop_time.mjs FORMAT PLAYERS [settled|fresh] [flat|normal]
// Players stand 400 blocks apart. "settled": everything around them is saved and rested, then 25 chunks around each are changed in
// 20 places right before the stop. "fresh": they have just come into new land. Prints one line of JSON.
import fs from 'fs'
import path from 'path'
import { Server, freePort, sleep } from '../../bmc/testing/server.mjs'
import { join, until_ } from '../../bmc/testing/client.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'

const [format = 'vanilla', count = '1', how = 'settled', land = 'normal'] = process.argv.slice(2)
const N = Number(count)
const FLAT = land === 'flat'
const s = new Server(`stop-${format}-${N}-${how}`)
const port = await freePort()
const start = keep => s.start(keep ? { keep: true } : { props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'region-file-compression': 'deflate', 'max-players': '1000', gamemode: 'creative', 'view-distance': '8', 'level-seed': '5', 'chunk-format': format, 'spawn-protection': '0', 'level-type': FLAT ? 'minecraft:flat' : 'minecraft:normal' } })
let r, n = 10
const say = async line => { const id = ++n; r.s.write(Rcon.packet(id, 2, line)); let a; await until_(() => r.closed || (a = r.got.find(p => p.id === id)), 120000, 'the answer to ' + line); if (!a) throw new Error('RCON closed'); return a.text }
const side = Math.ceil(Math.sqrt(N))
const place = i => [(i % side) * 400 + 200, Math.floor(i / side) * 400 + 200]
// 500 blocks a player, 20 in each of 25 chunks; with a hundred players or more 4 in each, or the commands take many minutes.
const spots = i => { const [x, z] = place(i), out = []; for (let k = 0; k < (N < 100 ? 500 : 100); k++) out.push([((x >> 4) + k % 5 - 2) * 16 + (k * 7) % 16, 200 + k % 3, ((z >> 4) + Math.floor(k / 5) % 5 - 2) * 16 + (k * 11) % 16]); return out }

// The players see as far as the server lets them.
const far = b => { b.viewDistance = 8 }, VIEW = 257

await start(false)
r = new Rcon(port); await r.ask(1, 3, 'pw')
const bots = []
const place_all = async () => { for (let i = 0; i < N; i++) await say(`tp P${i} ${place(i)[0]} 205 ${place(i)[1]}`) }
for (let i = 0; i < N; i += 20) bots.push(...await Promise.all([...Array(Math.min(20, N - i)).keys()].map(k => join(s.port, 'P' + (i + k), { tweak: far, until: b => b.joined }))))
await place_all()
const loaded = Date.now()
// When none has come for a minute, say how many there are instead of keeping the machine.
let had = 0, grew = Date.now()
await until_(async () => { await sleep(500); const all = bots.reduce((a, b) => a + b.chunks.length, 0); if (all !== had) { had = all; grew = Date.now() } if (Date.now() - grew > 60000) throw new Error('no more land comes: ' + bots.map(b => b.chunks.length).slice(0, 20)); return bots.every(b => b.closed || b.chunks.length >= VIEW) }, 600000, 'the land')
const land_ms = Date.now() - loaded
if (bots.some(b => b.closed)) throw new Error('a player was thrown out')
if (how === 'settled') { await sleep(12000); await say('save-all flush'); await sleep(11000) }
for (let i = 0; i < N; i++) await say(`give P${i} minecraft:diamond ${1 + i % 60}`)
// One connection each: the server answers one command after the other on each of them.
if (how === 'settled') {
  await Promise.all(bots.map(async (_, i) => {
    const own = new Rcon(port); await own.ask(1, 3, 'pw'); const all = spots(i)
    all.forEach(([x, y, z], k) => own.s.write(Rcon.packet(10 + k, 2, `setblock ${x} ${y} ${z} minecraft:gold_block`)))
    await until_(() => own.closed || own.got.some(p => p.id === 9 + all.length), 300000, 'the blocks of ' + i)
    if (own.closed) throw new Error('RCON closed'); own.s.destroy()
  }))
}
await say('list')
await say('list')
const [log0, cpu0, t0] = [s.log.length, s.cpuMs(), performance.now()]
const marks = []
const watch = setInterval(() => { const text = s.log.slice(log0); const lines = text.split('\n').length; if (lines !== marks.at(-1)?.lines) marks.push({ lines, ms: Math.round(performance.now() - t0) }) }, 1)
let cpu = 0
const cpus = setInterval(() => { try { cpu = s.cpuMs() - cpu0 } catch {} }, 5)
s.proc.kill('SIGTERM')
const end = await s.exited
clearInterval(watch); clearInterval(cpus)
const ms = Math.round(performance.now() - t0)
const said = s.log.slice(log0).split('\n').filter(l => !/lost connection|left the game/.test(l))
const bad = s.log.split('\n').filter(l => /\b(WARN|ERROR)\b/.test(l) && !/OFFLINE|authenticate|hacker|online-mode|start\.dat|Can't keep up/.test(l))
const size = dir => fs.existsSync(dir) ? fs.readdirSync(dir, { withFileTypes: true }).reduce((a, e) => a + (e.isDirectory() ? size(path.join(dir, e.name)) : fs.statSync(path.join(dir, e.name)).size), 0) : 0
// Started again: everything is there.
let lost = 0
if (process.env.STOP_CHECK !== '0') {
  await start(true)
  r = new Rcon(port); await r.ask(1, 3, 'pw')
  for (let i = 0; i < N; i += Math.max(1, Math.floor(N / 10))) {
    const b = await join(s.port, 'P' + i, { tweak: far, until: b => b.joined })
    await until_(async () => { await sleep(300); return b.chunks.length >= VIEW }, 60000, 'the land again')
    if (how === 'settled') for (const [x, y, z] of spots(i)) if (!/passed/i.test(await say(`execute if block ${x} ${y} ${z} minecraft:gold_block`))) lost++
    if (!/diamond/.test(await say(`data get entity P${i} Inventory`))) lost++
    b.close()
  }
  await s.stop()
}
console.log(JSON.stringify({ format, players: N, how, land, land_ms, stop_ms: ms, cpu_ms: cpu, code: end.code, lost, bad: bad.slice(0, 3), world_mb: Math.round(size(path.join(s.dir, 'world')) / 1e6), log: said.slice(0, 14).map(l => l.slice(0, 90)), marks }))
process.exit(lost || bad.length || end.code !== 0 ? 1 : 0)
