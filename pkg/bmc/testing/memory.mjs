#!/usr/bin/env node
// Does memory grow with the number of players that came and went? node pkg/bmc/testing/memory.mjs
// The same rounds again and again on one server: a leak grows every round, buffers only the first.
import { Server, sleep } from './server.mjs'
import { rawLogins } from './raw_login.mjs'

const [rounds = 6, count = 3000, width = 256, stay = 100] = process.argv.slice(2).map(Number)
const s = await new Server('memory').start({ props: { 'max-players': 100000 } })
await sleep(300)
const seen = [s.rssKb()]
for (let r = 0; r < rounds; r++) {
  const t = performance.now(); let peak = 0
  const watch = setInterval(() => { peak = Math.max(peak, s.rssKb()) }, 20)
  await rawLogins(s.port, r * count, count, width, stay)
  clearInterval(watch); await sleep(400)
  seen.push(s.rssKb())
  console.log(`round ${r + 1}: ${count} players, ${width} at a time, ${(performance.now() - t).toFixed(0)} ms, peak ${peak} kB, ${seen.at(-1)} kB after`)
}
const r = await s.stop()
console.log(`before ${seen[0]} kB; exit code ${r.code}`)
process.exit(r.code)
