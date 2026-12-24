// Runs on the test machine (tools/bench/start-check sends it): node start.mjs PORT ROUNDS FOLDER...
// Milliseconds from starting FOLDER/bmc until the first status answer and until the world is ready ("Listening on"), each time
// with a new world and once more with the kept one. The folders take turns. Prints one JSON object a folder.
import { spawn } from 'child_process'; import fs from 'fs'; import net from 'net'; import path from 'path'
const [port, rounds, ...folders] = [Number(process.argv[2]), Number(process.argv[3]), ...process.argv.slice(4)]
const vi = n => { const o = []; do { let b = n & 127; n >>>= 7; if (n) b |= 128; o.push(b) } while (n); return Buffer.from(o) }
const framed = b => Buffer.concat([vi(b.length), b])
const ask = Buffer.concat([framed(Buffer.concat([vi(0), vi(779), vi(9), Buffer.from('127.0.0.1'), Buffer.from([port >> 8, port & 255]), vi(1)])), framed(vi(0))])
const answered = () => new Promise(r => { const s = net.connect(port, '127.0.0.1', () => s.write(ask)); s.on('data', () => { s.destroy(); r(true) }); s.on('error', () => r(false)); s.on('close', () => r(false)) })
const wait = () => new Promise(r => setTimeout(r, 1))
const quit = (why, log) => { console.error(`${why}\n${log}`); process.exit(2) }
async function once (from, dir) {
  const t0 = performance.now(); let log = ''; let ready; let code
  const p = spawn(path.resolve(from, 'bmc'), [], { cwd: dir, env: { ...process.env, BMC_SESSION_SERVER: 'http://127.0.0.1:1', BMC_DATA: path.resolve(from, 'bmc.dat') } }); const end = new Promise(r => p.on('exit', c => { code = c; r(c) }))
  for (const o of [p.stdout, p.stderr]) o.on('data', d => { log += d; if (!ready && log.includes('Listening on')) ready = performance.now() - t0 })
  const late = () => { if (code !== undefined || performance.now() - t0 > 10000) { p.kill('SIGKILL'); quit(`${from} did not start`, log) } }
  while (!(await answered())) { late(); await wait() }
  const status = performance.now() - t0
  while (!ready) { late(); await wait() }
  p.kill('SIGTERM'); if (await end !== 0) quit(`${from} ended with ${code}`, log)
  return { status, ready }
}
const all = folders.map(() => ({ new: [], kept: [] }))
for (let i = 0; i < rounds; i++) {
  for (const [k, from] of folders.entries()) {
    const dir = fs.mkdtempSync(path.join(process.cwd(), 'start-'))
    fs.writeFileSync(path.join(dir, 'server.properties'), `online-mode=false\nwhite-list=false\nserver-ip=127.0.0.1\nserver-port=${port}\nlevel-seed=1\n`)
    all[k].new.push(await once(from, dir)); all[k].kept.push(await once(from, dir)); fs.rmSync(dir, { recursive: true })
  }
}
const mid = (v, f) => { const s = v.map(f).sort((a, b) => a - b); return Math.round(s[s.length >> 1] * 10) / 10 }
for (const [k, from] of folders.entries()) console.log(JSON.stringify({ folder: from, ...Object.fromEntries(['new', 'kept'].map(w => [w, { status: mid(all[k][w], r => r.status), ready: mid(all[k][w], r => r.ready) }])) }))
