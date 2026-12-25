// order.mjs FOLDER PORT DIR: do commands sent right after a long /locate run after it, as in vanilla?
import net from 'node:net'; import fs from 'node:fs'; import path from 'node:path'; import { spawn } from 'node:child_process'
import { nobodyAsked } from '../play/nobody.mjs'
const [folder, port, dir] = [process.argv[2], +process.argv[3], process.argv[4]]
fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true })
fs.writeFileSync(path.join(dir, 'server.properties'), `server-ip=127.0.0.1\nserver-port=${port}\nonline-mode=false\nenable-rcon=true\nrcon.port=${port + 1}\nrcon.password=when\nlevel-seed=626\npause-when-empty-seconds=${process.argv[5] ?? -1}\n`)
const p = spawn(`${folder}/bmc`, [], { cwd: dir, env: { ...process.env, ...nobodyAsked(), BMC_DATA: `${folder}/bmc.dat` } }); let log = ''
p.stdout.on('data', d => { log += d }); p.stderr.on('data', d => { log += d })
const sleep = ms => new Promise(r => setTimeout(r, ms))
for (let i = 0; i < 100 && !/RCON running/.test(log); i++) await sleep(200)
const conn = async () => { const s = net.connect(port + 1, '127.0.0.1'); let buf = Buffer.alloc(0); const got = []
  s.on('error', () => {}); s.on('data', d => { buf = Buffer.concat([buf, d]); while (buf.length >= 4 && buf.length >= 4 + buf.readInt32LE(0)) { const n = buf.readInt32LE(0); got.push([buf.readInt32LE(4), buf.toString('utf8', 12, 4 + n - 2)]); buf = buf.subarray(4 + n) } })
  const send = (id, type, t) => { const b = Buffer.from(t), o = Buffer.alloc(14 + b.length); o.writeInt32LE(10 + b.length, 0); o.writeInt32LE(id, 4); o.writeInt32LE(type, 8); b.copy(o, 12); s.write(o) }
  await new Promise(r => s.on('connect', r)); send(1, 3, 'when'); await sleep(300); got.length = 0; return { send, got } }
const far = n => `execute in minecraft:overworld positioned ${n * 70001} 64 ${-n * 50021} run locate biome minecraft:mushroom_fields`
const a = await conn(), b = await conn(); let bad = 0, long = 0
const ok = (what, yes, more = '') => { if (!yes) bad++; console.log(yes ? 'ok  ' : 'BAD ', what, more) }
for (let n = 1; n <= 6; n++) {
  a.got.length = b.got.length = 0; const mark = log.length
  // One line each at a time over one connection, as clients do, or from the console, which waits for nothing.
  p.stdin.write(`${far(n)}\nsay after-console-${n}\nlocate biome minecraft:ice_spikes\nsay last-console-${n}\n`)
  await sleep(4000); const l = log.slice(mark)
  const i = ['mushroom_fields took', `after-console-${n}`, 'ice_spikes took', `last-console-${n}`].map(t => l.indexOf(t))
  const ms = +(/mushroom_fields took (\d+)/.exec(l)?.[1] ?? 0); if (ms > 60) long++
  ok(`console ${n}`, i.every((x, k) => x >= 0 && (k === 0 || x > i[k - 1])), `${i} (search ${ms} ms)`)
  a.send(10, 2, far(n + 20)); await sleep(15); b.send(20, 2, `say from-b-${n}`)
  const from = Date.now(); while (Date.now() - from < 8000 && !(a.got.length && b.got.length)) await sleep(20)
  ok(`rcon ${n}`, a.got[0]?.[0] === 10 && /nearest|Could not/.test(a.got[0][1]) && b.got[0]?.[0] === 20, JSON.stringify([a.got, b.got]).slice(0, 160))
}
p.stdin.write('stop\n'); await Promise.race([new Promise(r => p.on('exit', r)), sleep(15000)]); ok('stops in order', p.exitCode === 0); p.kill('SIGKILL')
console.log(`${bad} bad, ${long} long searches`); fs.writeFileSync(path.join(dir, 'log.txt'), log); process.exit(bad ? 1 : 0)
