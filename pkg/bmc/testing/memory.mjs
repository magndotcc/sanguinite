#!/usr/bin/env node
// What stays in memory after a rush of logins? node pkg/bmc/testing/memory.mjs [ROUNDS] [COUNT] [AT ONCE] [STAY]
// Ten seconds after the last one has left, the server may hold at most 30 MB more than before anybody came, every round.
// What waits for the disk counts: 3000 players have 9000 files, each made sure of, which a slow or busy disk takes longer than that for.
// With BMC_SCRATCH=/dev/shm/SOMETHING the disk is left out.
import fs from 'fs'
import { Server, sleep } from './server.mjs'
import { rawLogins } from './raw_login.mjs'

const MOST_MORE_KB = 30_000
const REST_MS = 10_000
const [rounds = 3, count = 3000, width = 256, stay = 100] = process.argv.slice(2).map(Number)
const s = await new Server('memory').start({ props: { 'max-players': 100000 } })
// What the system moved to its swap space is held all the same.
const heldKb = () => { const t = fs.readFileSync(`/proc/${s.pid}/status`, 'utf8'); return Number(/VmRSS:\s+(\d+)/.exec(t)[1]) + Number(/VmSwap:\s+(\d+)/.exec(t)[1]) }
// Starting leaves memory behind too, which goes back after some seconds.
await sleep(REST_MS + 2000)
const before = heldKb()
let failed = 0
for (let r = 0; r < rounds; r++) {
  const t = performance.now(); let peak = 0
  const watch = setInterval(() => { peak = Math.max(peak, heldKb()) }, 20)
  await rawLogins(s.port, r * count, count, width, stay)
  clearInterval(watch)
  const ms = performance.now() - t
  await sleep(REST_MS)
  const more = heldKb() - before; const ok = more <= MOST_MORE_KB
  if (!ok) failed++
  console.log(`${ok ? 'PASS' : 'FAIL'} round ${r + 1}: ${count} players, ${width} at a time, ${ms.toFixed(0)} ms, peak ${peak} kB, ${more} kB more than before after ${REST_MS / 1000} s`)
}
const r = await s.stop()
console.log(`before ${before} kB; exit code ${r.code}`)
process.exit(failed || r.code !== 0 ? 1 : 0)
