#!/usr/bin/env node
// The longest tick of one save-all: node pkg/bmc/testing/save_tick.mjs FORMAT PLAYERS CHUNKS ROUNDS
// All CHUNKS (a multiple of 32) differ from their save and rest, and each player has just moved items in a chest of their own.
// `tick query` knows the last 100 ticks, and its P99 is the longest of them.
import { sleep } from './server.mjs'
import { open, enter } from './field.mjs'
const [format, players, chunks, rounds] = [process.argv[2] || 'vanilla', Number(process.argv[3] || 40), Number(process.argv[4] || 1024), Number(process.argv[5] || 3)]
const s = await open(`tick-${format}-${process.pid}`, format, false, { difficulty: 'peaceful', 'max-players': String(players + 5) }), rows = chunks / 32, ps = [], place = i => [16 * (i % 30) + 2, 16 * Math.floor(i / 30) + 1]
for (let z = 0; z < rows; z += 8) await s.say(`forceload add 0 ${z * 16} 511 ${Math.min(rows, z + 8) * 16 - 1}`)
for (let i = 0; i < players; i++) { const [x, z] = place(i); await s.say(`setblock ${x} -60 ${z} chest{Items:[{Slot:0b,id:"minecraft:diamond",count:10}]}`) }
for (let i = 0; i < players; i += 10) await Promise.all(Array.from({ length: Math.min(10, players - i) }, async (_, k) => { const n = i + k, [x, z] = place(n); ps[n] = await enter(s, 'Rita' + n); await s.say(`tp Rita${n} ${x - 1.5} -60 ${z - 0.5}`) }))
for (let i = 0; i < 40; i++) await s.say(`summon pig ${(i * 37) % 500 + 5} -60 ${(i * 53) % (rows * 16)} {NoAI:1b}`)
await sleep(3000); const change = async b => { for (let z = 0; z < rows; z++) await s.say(`fill 0 -50 ${z * 16 + 8} 511 -50 ${z * 16 + 8} ${b}`) }
const query = async () => { const n = [...(await s.say('tick query')).matchAll(/(\d+\.\d+) ?ms/g)].map(m => Number(m[1])); return { mean: n[0], median: n[2], longest: n[4] } }
const got = []
for (let k = 0; k < rounds; k++) {
  await sleep(10500); await change('stone'); await sleep(3500); await change('dirt')
  let moved = 0; await Promise.all(ps.map(async (p, i) => { const [x, z] = place(i); try { await p.open({ x, y: -60, z }, 'generic_9x3'); for (let j = 0; j < p.window.size + 36; j++) if (p.slot(j)?.name === 'diamond') { await p.shift(j); moved++; break } await p.shut() } catch (e) { console.log(e.message.slice(0, 100)) } }))
  const before = await query(), at = performance.now(); await s.say('save-all'); const answer = performance.now() - at
  await sleep(1500); const after = await query(); got.push({ moved, before: before.longest, answerMs: Math.round(answer), median: after.median, longest: after.longest }); console.log(JSON.stringify(got.at(-1)))
}
console.log(JSON.stringify({ format, players, chunks, got })); await s.stop('SIGTERM', 20000); process.exit(0)
