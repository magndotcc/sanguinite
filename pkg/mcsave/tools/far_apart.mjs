// How long ticks take with players who share no land, while it is made and once it is there:
//   node pkg/mcsave/tools/far_apart.mjs FORMAT PLAYERS [SECONDS]
// They stand 400 blocks apart in new land. Every five seconds `tick query` says what the last 100 ticks took. Ends when all have
// their land and it has been still for 15 seconds, when the server stops, or after SECONDS (150). Prints one line of JSON,
// and before it the last lines of the server's log that LINES, a regular expression, matches. VIEW is the view distance, 8 or 10.
// STOP=1 stops the server at the end and tells how long that took.
import { execFileSync } from 'child_process'
import { Server, freePort, sleep } from '../../bmc/testing/server.mjs'
import { join, until_ } from '../../bmc/testing/client.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'

const [format = 'compact', count = '50', most = '150'] = process.argv.slice(2)
const N = Number(count), DISTANCE = Number(process.env.VIEW ?? 8), VIEW = { 8: 257, 10: 385 }[DISTANCE] // the least number of chunks that is all of one's land
const s = new Server(`apart-${format}-${N}`)
const port = await freePort()
await s.start({ props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'region-file-compression': 'deflate', 'max-players': '1000', gamemode: 'creative', 'view-distance': String(DISTANCE), 'level-seed': '5', 'chunk-format': format, 'spawn-protection': '0', 'level-type': 'minecraft:normal' } })
const r = new Rcon(port); await r.ask(1, 3, 'pw')
let n = 10
/** The answer, or null when the server is gone. */
const say = async line => { const id = ++n; r.s.write(Rcon.packet(id, 2, line)); let a; await until_(() => r.closed || (a = r.got.find(p => p.id === id)), 90000, 'the answer to ' + line); r.got.length = 0; return a?.text ?? null }
const side = Math.ceil(Math.sqrt(N)), place = i => [(i % side) * 400 + 200, Math.floor(i / side) * 400 + 200]
const bots = [], seen = []
for (let i = 0; i < N; i += 5) bots.push(...await Promise.all([...Array(Math.min(5, N - i)).keys()].map(k => join(s.port, 'P' + (i + k), { tweak: b => { b.viewDistance = DISTANCE }, until: b => b.joined }))))
for (const b of bots) { b.packets.length = 0; b.packets.push = () => 0 }
const land = () => bots.map((b, i) => {
  const [x, z] = place(i).map(v => v >> 4), own = seen[i] ??= new Set()
  for (const c of b.chunks) { const cx = c.payload.readInt32BE(0), cz = c.payload.readInt32BE(4); if (Math.abs(cx - x) <= DISTANCE + 1 && Math.abs(cz - z) <= DISTANCE + 1) own.add(cx + ',' + cz) }
  b.chunks.length = 0; return own.size
})
for (let i = 0; i < N; i++) await say(`tp P${i} ${place(i)[0]} 205 ${place(i)[1]}`)
const t0 = Date.now(), at = [], secs = () => Math.round((Date.now() - t0) / 1000)
let whole = null, asked = Date.now(), raw = ''
while (secs() < Number(most)) {
  await sleep(200)
  const each = land(); if (r.closed || bots.some(b => b.closed)) break
  if (whole === null && each.every(v => v >= VIEW)) whole = secs()
  if (whole !== null && secs() >= whole + Number(process.env.STILL ?? 15)) break
  if (Date.now() - asked < 5000) continue
  asked = Date.now(); raw = await say('tick query') ?? raw
  const ms = [...raw.matchAll(/([\d.]+) ?ms/g)].map(m => Number(m[1]))
  at.push([secs(), Math.round(each.reduce((a, b) => a + b, 0) / N), ...ms.slice(0, 6)])
}
const last = r.closed ? null : await say('tick query')
// How long the end takes, when the server gave up or with STOP=1: every five seconds the size of the world in MB, until the process is gone.
const ending = []
if (r.closed || process.env.STOP) {
  if (!r.closed) s.proc.kill('SIGTERM')
  let over = false; s.exited.then(() => { over = true }); const from = Date.now()
  while (!over && Date.now() - from < 600000) {
    ending.push([Math.round((Date.now() - from) / 1000), Math.round(Number(execFileSync('du', ['-s', s.dir]).toString().split(/\s/)[0]) / 1024)])
    for (let i = 0; i < 50 && !over; i++) await sleep(100)
  }
  ending.push([Math.round((Date.now() - from) / 1000), over ? 'gone' : 'still there'])
}
const late = s.log.split('\n').filter(l => /Can't keep up|FATAL/.test(l)).map(l => l.replace(/Is the server overloaded\? /, '').slice(0, 110))
if (process.env.LINES) console.log(s.log.split('\n').filter(l => new RegExp(process.env.LINES).test(l)).slice(-30).join('\n'))
console.log(JSON.stringify({ format, players: N, whole_after_s: whole, stopped: /FATAL/.test(s.log) ? secs() : null, second_chunks_ms: at, last, late, ending, exit: s.code ?? s.signal ?? null }))
s.proc.kill('SIGKILL'); process.exit(0)
