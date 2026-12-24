#!/usr/bin/env node
// Hostile run against the real binary: node pkg/bmc/testing/hostile.mjs [inputs]
// Bad connections by the hundred thousand, next to 500 idle ones, slow writers and clients that
// never read. The server must answer a status request all the time, and give its memory back.
import assert from 'assert/strict'
import { spawn } from 'child_process'
import fs from 'fs'
import net from 'net'
import { fileURLToPath } from 'url'
import { Bot } from '../../../tools/bot/bot.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Server, sleep } from './server.mjs'
import { Connection } from '../../../tools/bot/lib/connection.mjs'

const INPUTS = Number(process.argv[2] || 100000)
const WORKERS = 3
const s = await new Server('hostile').start({ props: { 'max-players': 100000 } })
const settled = async () => { await sleep(500); return s.rssKb() }
const before = await settled()

let connectMs = 0
async function status () {
  try { return await ask() } catch (e) { throw new Error(`a status request failed: ${e.message}; ${s.fds()} descriptors open, exit code ${s.code}; the log ends with ${s.log.slice(-400)}`) }
}
async function ask () {
  const t = performance.now()
  const c = new Connection({ host: '127.0.0.1', port: s.port })
  await c.connect()
  connectMs = performance.now() - t
  c.send(0, P.handshake(P.PROTOCOL, '127.0.0.1', s.port, 1))
  c.send(0, P.statusRequest())
  assert.equal(P.decodeStatusResponse((await c.next(5000)).payload).data.version.protocol, 779)
  c.close()
  return performance.now() - t
}

// 500 connections that say nothing; they must be gone after vanilla's 30 seconds.
let idleClosed = 0
const idle = Array.from({ length: 500 }, () => { const c = net.connect(s.port, '127.0.0.1'); c.on('error', () => {}); c.on('close', () => idleClosed++); c.resume(); return c })
const idleFrom = Date.now()
await sleep(300)
const withIdle = s.rssKb()
await status()

// 100 that write one byte every 100 ms.
const words = Buffer.from('ffffff7f' + '00'.repeat(500), 'hex')
const slow = Array.from({ length: 100 }, (_, i) => { const c = net.connect(s.port, '127.0.0.1'); c.on('error', () => {}); let at = 0; c.timer = setInterval(() => { if (!c.destroyed) c.write(i % 2 ? words.subarray(at, ++at) : Buffer.from([200, 1, 0][at++] === undefined ? [0] : [[200, 1, 0][at - 1]])) }, 100); return c })

// 20 players that join and never read again.
const deaf = []
for (let i = 0; i < 20; i++) {
  const b = new Bot({ port: s.port, name: 'Deaf' + i })
  deaf.push(b)
  await b.conn.connect()
  b.start()
  b._send('handshake', 'intention', P.handshake(P.PROTOCOL, '127.0.0.1', s.port, 2))
  b.state = 'login'
  b._send('login', 'hello', P.hello(b.name, Buffer.alloc(16)))
}
await sleep(1000)
for (const b of deaf) (b.conn.socket ?? b.conn.sock)?.pause()

const t0 = Date.now()
let worst = 0; let worstConnect = 0; let asked = 0; let running = true
const took = []; const memory = []
const watch = (async () => {
  while (running) {
    const ms = await status()
    took.push(ms)
    if (ms > worst) { worst = ms; worstConnect = connectMs }
    asked++
    memory.push(s.rssKb())
    await sleep(100)
  }
})()
const file = fileURLToPath(new URL('./hostile_worker.mjs', import.meta.url))
const results = await Promise.all(Array.from({ length: WORKERS }, (_, i) => new Promise((resolve, reject) => {
  const p = spawn(process.execPath, [file, s.port, Math.ceil(INPUTS / WORKERS), 150, i + 1], { stdio: ['ignore', 'pipe', 'inherit'] })
  let out = ''
  p.stdout.on('data', d => { out += d })
  p.on('exit', c => c === 0 ? resolve(JSON.parse(out)) : reject(new Error('worker exit ' + c)))
})))
const fuzzMs = Date.now() - t0
running = false
await watch
const sent = results.reduce((n, r) => n + r.sent, 0)
assert.equal(s.code, undefined, 'the server is still running')
await sleep(Math.max(0, 31500 - (Date.now() - idleFrom)))
const idleGone = idleClosed
for (const c of [...idle, ...slow]) { clearInterval(c.timer); c.destroy() }
for (const b of deaf) b.close()
await sleep(1500)
const answer = await status()
const after = await settled()
const fds = s.fds()
const r = await s.stop()
console.log(`inputs: ${sent} in ${(fuzzMs / 1000).toFixed(1)} s (${Math.round(sent / fuzzMs * 1000)}/s), ${results.reduce((n, x) => n + x.failed, 0)} connects failed`)
console.log(`status during it: ${asked} asked, all answered, median ${took.sort((a, b) => a - b)[took.length >> 1].toFixed(1)} ms, slowest ${worst.toFixed(1)} ms (${worstConnect.toFixed(1)} of it to connect); after it ${answer.toFixed(1)} ms`)
console.log(`idle: 500 held with ${withIdle - before} kB more memory, ${idleGone} closed by the server after 30 s`)
console.log(`memory: ${before} kB before, ${[1, 2, 3, 4].map(q => memory[Math.floor(memory.length * q / 4) - 1]).join(' / ')} kB after each quarter, ${after} kB after; ${fds} descriptors open at the end`)
console.log(`stop: exit code ${r.code}`)
assert.ok(sent >= INPUTS, 'every input was sent')
assert.equal(idleGone, 500)
assert.equal(r.code, 0)
fs.writeFileSync(s.dir + '/out.log', s.log)
process.exit(0)
