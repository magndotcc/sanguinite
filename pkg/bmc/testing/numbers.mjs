#!/usr/bin/env node
// Size, start time, idle memory and CPU, logins per second: node pkg/bmc/testing/numbers.mjs
import fs from 'fs'
import os from 'os'
import path from 'path'
import { Server, ROOT, sleep } from './server.mjs'
import { rawLogins } from './raw_login.mjs'

const starts = []
for (let i = 0; i < 10; i++) { const s = await new Server('start').start(); starts.push(s.startMs); await s.stop() }
starts.sort((a, b) => a - b)
const s = await new Server('numbers').start({ props: { 'max-players': 100000 } })
await sleep(500)
const rss = s.rssKb(); const c0 = s.cpuMs(); await sleep(10000); const idleCpu = s.cpuMs() - c0

const COUNT = 20000; const WIDTH = 64
const want = await rawLogins(s.port, COUNT, 1, 1)
const c1 = s.cpuMs(); const t = performance.now()
await rawLogins(s.port, 0, COUNT, WIDTH)
const ms = performance.now() - t; const cpu = s.cpuMs() - c1
await sleep(300)
const ok = (s.log.match(/ joined the game/g) || []).length - 1
await sleep(1000)
const after = s.rssKb()
const r = await s.stop()
console.log(`machine: ${os.hostname()}, ${os.cpus().length} threads, ${os.cpus()[0].model}`)
console.log(`binary: ${fs.statSync(process.env.BMC_BIN || path.join(ROOT, 'build/bmc')).size} bytes; bmc.dat: ${fs.statSync(path.join(ROOT, 'build/bmc.dat')).size} bytes`)
console.log(`start to listening, seen from outside: median ${starts[5].toFixed(0)} ms (${starts[0].toFixed(0)} to ${starts[9].toFixed(0)}), 10 runs`)
console.log(`idle: ${rss} kB resident, ${idleCpu} ms CPU in 10 s`)
console.log(`logins: ${ok} / ${COUNT} through configuration and into the world in ${(ms / 1000).toFixed(2)} s = ${Math.round(ok / ms * 1000)}/s with ${WIDTH} at a time, ${want} bytes each; server CPU ${(cpu / COUNT).toFixed(2)} ms each; ${after} kB after`)
console.log(`stop: exit code ${r.code}`)
process.exit(ok === COUNT && r.code === 0 ? 0 : 1)
