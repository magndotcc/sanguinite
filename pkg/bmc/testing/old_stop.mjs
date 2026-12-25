// Stops the server while it makes land around an old world, with another seed each time: old_stop.mjs WORLD RUNS. Every stop must be
// quick; one that takes 5 s says what each thread is doing.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { join, reason, runTests } from './client.mjs'
import { Server, freePort, sleep } from './server.mjs'
const [world, runs] = process.argv.slice(2); const slowest = []
async function one (i) {
  const s = new Server('old-stop-' + i); fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true }); fs.cpSync(world, path.join(s.dir, 'world'), { recursive: true })
  const file = path.join(s.dir, 'world/level.dat'); const d = zlib.gunzipSync(fs.readFileSync(file)); const at = d.indexOf(Buffer.from('\x04\x00\x04seed', 'latin1')); assert.ok(at > 0); const seed = BigInt(Math.floor(Math.random() * 1e15)); d.writeBigInt64BE(seed, at + 7); fs.writeFileSync(file, zlib.gzipSync(d))
  const port = await freePort(); fs.writeFileSync(path.join(s.dir, 'server.properties'), `server-ip=127.0.0.1\nonline-mode=false\nwhite-list=false\nview-distance=${5 + i % 6}\nserver-port=${port}\n`)
  await s.start({ keep: true }); const b = await join(port, 'Anna'); assert.equal(b.state, 'play', reason(b)); const wait = Math.floor(Math.random() * 9000); await sleep(wait)
  const read = p => { try { return fs.readFileSync(p, 'utf8').trim() } catch { return '' } }
  const threads = () => Object.fromEntries(fs.readdirSync(`/proc/${s.pid}/task`).map(t => { const w = read(`/proc/${s.pid}/task/${t}/stat`).split(') ')[1]?.split(' ') ?? []; return [t, [w[0], +w[11]]] }))
  const from = s.log.length; const t = Date.now(); let early
  const looks = [setTimeout(() => { early = threads() }, 4000), setTimeout(() => { const now = threads(); console.log(`${i} (seed ${seed}, waited ${wait}) still stopping after 5 s: ${Object.entries(now).filter(([k, v]) => v[1] !== early[k]?.[1] || v[0] === 'D').map(([k, v]) => `${k} ${v[0]} +${(v[1] - (early[k]?.[1] ?? 0)) * 10} ms`)}; ${s.log.slice(from)}`) }, 5000)]
  b.close(); const { code } = await s.stop('SIGTERM', 60000); looks.forEach(clearTimeout); slowest.push([Date.now() - t, i, String(seed), b.chunks.length])
  assert.equal(code, 0); assert.ok(Date.now() - t < 5000, `the stop took ${Date.now() - t} ms`)
}
process.on('exit', () => console.log('slowest: ' + slowest.sort((a, b) => b[0] - a[0]).slice(0, 5).map(q => q.join(' ')).join(', ')))
await runTests(Object.fromEntries(Array.from({ length: +runs }, (_, i) => ['stop ' + i, () => one(i)])), { limit: 100000, names: [] })
