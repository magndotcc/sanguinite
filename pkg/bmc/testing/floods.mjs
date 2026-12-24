#!/usr/bin/env node
// Clients that cost the server more than they pay, against the real binary on loopback:
//   node pkg/bmc/testing/floods.mjs [test ...]
// FLOOD=sign_update,pong floods only those packets, FLOOD_AT_ONCE=1 one after another: a busy machine blurs the clock.
// Each test measures what a bystander notices: the world's clock, a status request, a login, and the memory.
// $BMC_FIXTURES/bmc/decode_errors.tsv gives a well-formed body of every play packet (fixtures/DecodeErrors.java).
import assert from 'assert/strict'
import fs from 'fs'
import net from 'net'
import { spawn } from 'child_process'
import { fileURLToPath } from 'url'
import os from 'os'
import path from 'path'
import zlib from 'zlib'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { join, reason, runTests, status, until_ } from './client.mjs'
import { Server, sleep } from './server.mjs'

const varint = v => { const w = new Writer(); w.varint(v); return w.bytes() }
const body = w => Buffer.isBuffer(w) ? w : w.bytes()
const sized = b => Buffer.concat([varint(b.length), b])
const plain = (id, w = Buffer.alloc(0)) => sized(Buffer.concat([varint(id), body(w)]))
const packed = (id, w = Buffer.alloc(0)) => sized(Buffer.concat([varint(0), varint(id), body(w)]))
const squeezed = (id, b) => { const all = Buffer.concat([varint(id), b]); return sized(Buffer.concat([varint(all.length), zlib.deflateSync(all, { level: 9 })])) }
const hello = (port, name) => Buffer.concat([plain(0, P.handshake(P.PROTOCOL, 'localhost', port, 2)), plain(0, P.hello(name, Buffer.alloc(16)))])
const mb = kb => (kb / 1024).toFixed(0) + ' MB'

/** A bare connection from a loopback address of its own choice. */
const raw = (port, from = '127.0.0.1') => { const c = net.connect({ port, host: '127.0.0.1', localAddress: from }); c.on('error', () => {}); c.gone = false; c.on('close', () => { c.gone = true }); c.resume(); return c }

/** The slowest answer to a status request within `ms`, and the most memory. Another process asks: this one is busy being hostile. */
async function ask (s, ms) {
  const p = spawn(process.execPath, [fileURLToPath(import.meta.url), '--ask', s.port, ms], { stdio: ['ignore', 'pipe', 'inherit'] })
  let out = ''; let most = 0; p.stdout.on('data', d => { out += d })
  const timer = setInterval(() => { most = Math.max(most, s.rssKb()) }, 25)
  const code = await new Promise(resolve => p.on('close', resolve)); clearInterval(timer)
  assert.equal(code, 0, 'a status request was not answered')
  return { slowest: Number(out), most }
}

/** Watches the server for `ms`: the ticks a second a player sees, the slowest status answer and the most memory. */
async function watch (s, here, ms) {
  const times = () => here.packets.filter(p => p.name === 'set_time')
  here.packets.length = 0
  const { slowest, most } = await ask(s, ms)
  const all = times(); const [a, b] = [all[0], all.at(-1)]
  const rate = all.length > 1 ? Number(b.decoded.gameTime - a.decoded.gameTime) / (b.time - a.time) * 1000 : 0
  return { rate, slowest, most, text: `${rate.toFixed(1)} ticks/s, slowest status ${slowest.toFixed(0)} ms, ${mb(most)}` }
}
const fine = (w, { status = 500 } = {}) => { assert.ok(w.rate > 18, w.text); assert.ok(w.slowest < status, w.text) }
const start = (name, props = {}) => new Server(name).start({ props: { 'max-players': 100000, ...props } })

const tests = {
  async bombs () {
    const s = await start('flood-bombs')
    const here = await join(s.port, 'Here'); const before = s.rssKb()
    const bomb = squeezed(2, Buffer.concat([sized(Buffer.from('a:b')), Buffer.alloc(8388000)]))
    const bad = Array.from({ length: 100 }, (_, i) => { const c = raw(s.port, `127.0.1.${1 + i}`); c.write(Buffer.concat([hello(s.port, 'Bomb' + i), plain(3)])); return c })
    await sleep(500)
    const w = watch(s, here, 4000)
    for (let k = 0; k < 20; k++) { for (const c of bad) if (!c.gone) c.write(Buffer.concat([bomb, bomb])); await sleep(150) }
    const r = await w; await sleep(1500)
    console.log(`bombs: ${bomb.length} bytes each; ${r.text}; ${bad.filter(c => c.gone).length} of 100 dropped; ${mb(before)} before, ${mb(s.rssKb())} after`)
    fine(r); assert.ok(bad.every(c => c.gone), 'a bomb is no packet'); assert.ok(r.most < before + 120000, r.text)
    await s.stop()
  },

  async half_open () {
    const s = await start('flood-half'); const here = await join(s.port, 'Here'); const before = s.rssKb()
    // Four thousand that stop in the middle of a frame of 2 MB, after 200 kB of it.
    const part = Buffer.concat([varint(2097151), Buffer.alloc(200000)])
    const all = []; for (let i = 0; i < 4000; i++) { const c = raw(s.port, `127.0.2.${1 + i % 4}`); c.on('connect', () => c.write(i % 2 ? part : part.subarray(0, 3))); all.push(c); if (i % 200 === 199) await sleep(30) }
    const r = await watch(s, here, 4000)
    // Two more thousand: whoever comes now finds the server full of people who say nothing.
    const more = []; for (let i = 0; i < 1000; i++) { more.push(raw(s.port, '127.0.3.' + (1 + i % 4))); if (i % 200 === 199) await sleep(30) }
    await sleep(300)
    const late = await join(s.port, 'Late', { from: '127.0.4.1' }).catch(e => ({ state: String(e) }))
    console.log(`half open: ${r.text}; ${mb(before)} before; a player among 5000 silent ones: ${late.state}`)
    for (const c of [...all, ...more]) c.destroy()
    await sleep(1500); console.log(`half open: ${mb(s.rssKb())} after`)
    fine(r, { status: 1000 }); assert.equal(late.state, 'play'); assert.ok(r.most < before + 700000, r.text)
    await s.stop()
  },

  async key_floods () {
    // Online: every hello costs the server a key pair, and nobody goes on. The service is a closed port.
    const t = await new Server('flood-keys-online').start({ props: { 'online-mode': 'true', 'max-players': 100000 }, args: ['--session-server', 'http://127.0.0.1:9'] })
    const before = t.rssKb(); let made = 0; let running = true
    const one = async i => { while (running) { const c = raw(t.port, `127.0.7.${1 + i % 250}`); c.on('connect', () => c.write(hello(t.port, 'Key' + i))); await new Promise(resolve => { c.once('data', () => { made++; resolve() }); c.once('close', resolve); setTimeout(resolve, 1000) }); c.destroy() } }
    const all = Array.from({ length: 200 }, (_, i) => one(i))
    const { slowest, most } = await ask(t, 4000)
    running = false; await Promise.all(all)
    console.log(`key floods: ${Math.round(made / 4)} exchanges/s, slowest status ${slowest.toFixed(0)} ms, ${mb(before)} before, ${mb(most)} at most`)
    assert.ok(made > 500, `${made} exchanges`); assert.ok(slowest < 500, `${slowest} ms`); assert.ok(most < before + 100000, mb(most))
    await t.stop()
  },

  async comings_and_goings () {
    // Players who join and leave as fast as they can: each costs chunks, a player file and a place in the lists.
    const s = await start('flood-joins'); const here = await join(s.port, 'Here'); const before = s.rssKb(); let joined = 0; let running = true
    const all = Array.from({ length: 24 }, async (_, i) => { for (let k = 0; running; k++) { const b = await join(s.port, `J${i}x${k}`, { from: `127.0.8.${1 + i}` }); if (b.state === 'play') joined++; b.close() } })
    const r = await watch(s, here, 6000); running = false; await Promise.all(all)
    await sleep(1500); const now = (await status(s.port)).players.online
    console.log(`comings and goings: ${Math.round(joined / 6)} joins/s, ${r.text}; ${mb(before)} before, ${mb(s.rssKb())} after`)
    assert.ok(joined > 50, `${joined} joins`); fine(r); assert.equal(now, 1)
    await s.stop()
  },

  async slow_readers () {
    const s = await start('flood-deaf'); const here = await join(s.port, 'Here'); const before = s.rssKb()
    const deaf = await Promise.all(Array.from({ length: 60 }, async (_, i) => { const b = await join(s.port, 'Deaf' + i, { from: `127.0.5.${1 + i}` }); b.conn.socket.pause(); return b }))
    // They go on asking for things whose answers they never read.
    const ask = Buffer.concat(Array.from({ length: 40 }, () => packed(15, (() => { const w = new Writer(); w.varint(1); w.string('/'); return w })())))
    const timer = setInterval(() => { for (const b of deaf) if (!b.conn.socket.destroyed) b.conn.socket.write(ask) }, 50)
    const r = await watch(s, here, 6000); clearInterval(timer)
    console.log(`slow readers: ${r.text}; ${mb(before)} before`)
    fine(r); assert.ok(r.most < before + 600000, r.text)
    for (const b of deaf) b.close()
    await s.stop()
  },

  async packet_floods () {
    const file = path.join(process.env.BMC_FIXTURES || path.join(os.homedir(), '.cache/bmc-ref/fixtures'), 'bmc/decode_errors.tsv')
    const bodies = new Map()
    for (const l of fs.readFileSync(file, 'utf8').split('\n')) {
      const [state, threshold, hex, said] = l.split('\t')
      if (state !== 'play' || threshold !== '-1' || !said.startsWith('ok')) continue
      const name = said.slice(3); if (!bodies.has(name)) bodies.set(name, new Set())
      if (bodies.get(name).size < 40) bodies.get(name).add(hex)
    }
    assert.ok(bodies.size > 60, `${bodies.size} packets with a body`)
    // Never leave the world: these end the player's stay, or are the flood's own frame.
    const names = [...bodies.keys()].filter(n => n !== 'configuration_acknowledged' && (!process.env.FLOOD || process.env.FLOOD.split(',').includes(n)))
    /** Three players send nothing but `name` for three seconds. */
    const flood = async (s, name) => {
      const here = await join(s.port, 'Here')
      // The frames were recorded without compression: length, id, body. Here one byte says "not compressed".
      const frames = [...bodies.get(name)].map(h => { const b = Buffer.from(h, 'hex'); let i = 0; while (b[i] & 128) i++; return sized(Buffer.concat([Buffer.from([0]), b.subarray(i + 1)])) })
      const burst = Buffer.concat(Array.from({ length: 400 }, (_, i) => frames[i % frames.length]))
      const bad = await Promise.all([1, 2, 3].map(i => join(s.port, 'Flood' + i, { from: '127.0.6.' + i }))); let sent = 0
      const timer = setInterval(() => { for (const b of bad) if (!b.closed && !b.conn.socket.destroyed) { b.conn.socket.write(burst); sent += 400 } }, 60)
      const r = await watch(s, here, 3000); clearInterval(timer)
      assert.equal(s.code, undefined, `${name} ended the server: ${s.log.slice(-600)}`)
      for (const b of [here, ...bad]) b.close()
      return { name, ...r, sent, why: reason(bad[0]).slice(0, 90) }
    }
    const rows = []; const groups = Number(process.env.FLOOD_AT_ONCE || 4)
    await Promise.all(Array.from({ length: groups }, async (_, g) => {
      const s = await start('flood-packets-' + g)
      for (let k = g; k < names.length; k += groups) rows.push(await flood(s, names[k]))
      await s.stop()
    }))
    // Several servers at once slow each other down, and so does whoever else uses the machine. What really stalls the tick
    // does it again with nothing beside it.
    const again = await start('flood-packets-again')
    for (const [k, r] of rows.entries()) if (r.rate <= 18) { console.log(`flood of ${r.name}: ${r.text}; once more, alone`); rows[k] = await flood(again, r.name) }
    await again.stop()
    rows.sort((a, b) => a.rate - b.rate)
    for (const r of rows.slice(0, 15)) console.log(`flood of ${r.name}: ${r.sent} sent; ${r.text}; ${r.why}`)
    const bad = rows.filter(r => r.rate <= 18)
    console.log(`${rows.length - bad.length} of ${rows.length} packets can be flooded without slowing the world`)
    assert.deepEqual(bad.map(r => r.name), [])
  }
}
if (process.argv[2] === '--ask') {
  const [port, ms] = process.argv.slice(3).map(Number); let slowest = 0; const end = Date.now() + ms
  while (Date.now() < end) { const t = performance.now(); await status(port); slowest = Math.max(slowest, performance.now() - t); await sleep(25) }
  console.log(slowest); process.exit(0)
}
runTests(tests, { alone: Object.keys(tests), limit: 200000 })
