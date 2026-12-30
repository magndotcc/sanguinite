#!/usr/bin/env node
// What saving costs: node pkg/bmc/testing/save_load.mjs SECONDS FORMAT CHUNKS [still]
// CHUNKS (at least 32) loaded chunks change every two seconds and three players move things in and out of chests, so everything is saved again and
// again. Prints the bytes written and the time of ticks, as the server says it itself. With `still` BMC_BIN is only run and stopped in order.
import fs from 'fs'
import { sleep } from './server.mjs'
import { open, enter } from './field.mjs'
const [seconds, format, chunks, still] = [Number(process.argv[2] || 40), process.argv[3] || 'vanilla', Number(process.argv[4] || 32), process.argv[5]]
const s = await open(`load-${format}-${process.pid}`, format, false, { difficulty: 'peaceful' }), rows = Math.ceil(chunks / 32), ps = []
for (let z = 0; z < rows; z += 8) await s.say(`forceload add 0 ${z * 16} 511 ${Math.min(rows, z + 8) * 16 - 1}`)
for (let i = 0; i < 3; i++) { await s.say(`setblock ${80 * i + 2} -60 1 chest{Items:[{Slot:0b,id:"minecraft:diamond",count:10}]}`); const p = await enter(s, 'Rita' + i); ps.push(p); await s.say(`tp Rita${i} ${80 * i + 0.5} -60 0.5`); await s.say(`give Rita${i} diamond 10`) }
await sleep(2000); await s.say('save-all flush')
const io = () => still ? {} : Object.fromEntries(fs.readFileSync(`/proc/${s.pid}/io`, 'utf8').trim().split('\n').map(l => { const [k, v] = l.split(': '); return [k, Number(v)] }))
/** Milliseconds each thread has worked. */
const threads = () => { const all = {}; if (!still) for (const t of fs.readdirSync(`/proc/${s.pid}/task`)) try { all[t] = Number(fs.readFileSync(`/proc/${s.pid}/task/${t}/schedstat`, 'utf8').split(' ')[0]) / 1e6 } catch {} return all }
const busy = threads(), before = io(), cpu = still ? 0 : s.cpuMs(), end = Date.now() + seconds * 1000, ticks = []; let moves = 0, dead = false
const work = ps.map(async (p, i) => { try { await p.open({ x: 80 * i + 2, y: -60, z: 1 }, 'generic_9x3'); for (let k = 0; !dead; k++) { const full = []; for (let j = 0; j < p.window.size + 36; j++) if (p.slot(j)?.name === 'diamond') full.push(j); if (full.length) { await p.shift(full[k % full.length]); moves++ } await sleep(200) } } catch (e) { if (!dead) console.log('player', e.message) } })
for (let k = 0; Date.now() < end; k++) {
  const from = Date.now(); for (let z = 0; z < rows; z++) await s.say(`fill 0 -50 ${z * 16 + 8} 511 -50 ${z * 16 + 8} ${k % 2 ? 'stone' : 'dirt'}`)
  if (k % 2 === 1) { const t = (await s.say('tick query')).replace(/\s+/g, ' '); const n = [...t.matchAll(/(\d+\.\d+) ?ms/g)].map(m => Number(m[1])); ticks.push(n) }
  await sleep(Math.max(0, 2000 - (Date.now() - from)))
}
dead = true; const now = threads(), after = io(), used = still ? 0 : s.cpuMs() - cpu; await Promise.all(work)
const mid = l => l.sort((a, b) => a - b)[l.length >> 1]
if (!still) { console.log(JSON.stringify({ format, chunks: rows * 32, seconds, moves, writtenMB: +((after.wchar - before.wchar) / 1e6).toFixed(2), diskMB: +((after.write_bytes - before.write_bytes) / 1e6).toFixed(2), calls: after.syscw - before.syscw, cpuMs: used, mean: mid(ticks.map(t => t[0])), median: mid(ticks.map(t => t[2])), p95: mid(ticks.map(t => t[3])), longest: ticks.map(t => t[4]), threads: Object.entries(now).map(([k, v]) => Math.round(v - (busy[k] ?? 0))).filter(x => x > 20) })); console.log((await s.say('tick query')).replace(/\s+/g, ' ')) }
for (const p of ps) p.close?.(); console.log('exit', (await s.stop('SIGTERM', 20000)).code, s.log.split('\n').filter(l => /WARN|ERROR/.test(l) && !/offline|usernames|online/i.test(l)).slice(0, 3).join(' | ')); process.exit(0)
