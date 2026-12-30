#!/usr/bin/env node
// Clients that cost the server more than they pay, against the real binary on loopback:
//   node pkg/bmc/testing/floods.mjs [test ...]
// FLOOD=sign_update,pong floods only those packets, FLOOD_AT_ONCE=1 one after another: a busy machine blurs the clock.
// Each test measures what a bystander notices: the world's clock, a status request, a login, and the memory.
// $BMC_FIXTURES/bmc/decode_errors.tsv gives a well-formed body of every play packet (fixtures/DecodeErrors.java).
import assert from 'assert/strict'
import fs from 'fs'
import net from 'net'
import { execFileSync, spawn } from 'child_process'
import { fileURLToPath } from 'url'
import os from 'os'
import path from 'path'
import zlib from 'zlib'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { join, reason, runTests, status, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { ROOT, Server, freePort, sleep } from './server.mjs'

const varint = v => { const w = new Writer(); w.varint(v); return w.bytes() }
const body = w => Buffer.isBuffer(w) ? w : w.bytes()
const sized = b => Buffer.concat([varint(b.length), b])
const plain = (id, w = Buffer.alloc(0)) => sized(Buffer.concat([varint(id), body(w)]))
const packed = (id, w = Buffer.alloc(0)) => sized(Buffer.concat([varint(0), varint(id), body(w)]))
const squeezed = (id, b) => { const all = Buffer.concat([varint(id), b]); return sized(Buffer.concat([varint(all.length), zlib.deflateSync(all, { level: 9 })])) }
const hello = (port, name) => Buffer.concat([plain(0, P.handshake(P.PROTOCOL, 'localhost', port, 2)), plain(0, P.hello(name, Buffer.alloc(16)))])
/** The numbers of chickens, cows and sheep among the entity types (registries.json of the data reports). */
const BEASTS = new Set([26, 30, 116])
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

/** A well-formed body of every play packet vanilla takes: its name and recorded frames. */
function recordedBodies () {
  const file = path.join(process.env.BMC_FIXTURES || path.join(os.homedir(), '.cache/bmc-ref/fixtures'), 'bmc/decode_errors.tsv')
  const bodies = new Map()
  for (const l of fs.readFileSync(file, 'utf8').split('\n')) {
    const [state, threshold, hex, said] = l.split('\t')
    if (state !== 'play' || threshold !== '-1' || !said.startsWith('ok')) continue
    const name = said.slice(3); if (!bodies.has(name)) bodies.set(name, new Set())
    if (bodies.get(name).size < 40) bodies.get(name).add(hex)
  }
  assert.ok(bodies.size > 60, `${bodies.size} packets with a body`)
  return bodies
}
/** The frames were recorded without compression: length, id, body. Here one byte says "not compressed". */
const recompress = hex => { const b = Buffer.from(hex, 'hex'); let i = 0; while (b[i] & 128) i++; return sized(Buffer.concat([Buffer.from([0]), b.subarray(i + 1)])) }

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

  async half_logged_in () {
    const s = await start('flood-login'); const here = await join(s.port, 'Here')
    // From four addresses everything the server keeps open, each stopped where it says that it wants to log in.
    const begin = plain(0, P.handshake(P.PROTOCOL, 'localhost', s.port, 2)); const all = []
    for (let i = 0; i < 4096; i++) { const c = raw(s.port, `127.0.2.${1 + i % 4}`); c.on('connect', () => c.write(begin)); all.push(c); if (i % 200 === 199) await sleep(30) }
    await sleep(1000)
    const gone = () => all.filter(c => c.gone).length; const before = gone()
    const late = []; for (let i = 0; i < 5; i++) late.push((await join(s.port, 'Late' + i, { from: '127.0.4.1' }).catch(e => ({ state: String(e) }))).state)
    console.log(`half logged in: ${all.length - before} open, then five players: ${late.join(' ')}; ${gone() - before} were let go for them`)
    assert.ok(before < 10, `${before} were gone too early`); assert.deepEqual(late, Array(5).fill('play')); assert.ok(gone() - before < 20); assert.equal(here.closed, false)
    for (const c of all) c.destroy()
    await s.stop()
  },

  async few_descriptors () {
    // A system that lets a process open few files: silent connections must neither keep players out nor stop the world from being saved.
    const run = path.join(ROOT, 'build', 'few-files'); fs.writeFileSync(run, '#!/bin/sh\nulimit -n 200\nexec "$REAL_BMC" "$@"\n', { mode: 0o755 })
    const real = process.env.BMC_BIN || path.join(ROOT, 'build/bmc'), was = process.env.BMC_BIN
    process.env.REAL_BMC = real; process.env.BMC_BIN = run
    let s; try { s = await start('flood-files') } finally { if (was === undefined) delete process.env.BMC_BIN; else process.env.BMC_BIN = was }
    const here = await join(s.port, 'Here'); const all = [], quiet = s.log.length
    for (let i = 0; i < 400; i++) { all.push(raw(s.port, `127.0.10.${1 + i % 4}`)); if (i % 50 === 49) await sleep(20) }
    await sleep(500)
    const from = Date.now(); const late = await join(s.port, 'Late', { from: '127.0.4.1' }).catch(e => ({ state: String(e) })); const took = Date.now() - from
    s.type('setblock 3 -50 3 stone'); s.type('save-all flush'); await until_(() => /Saved the game/.test(s.log.slice(quiet)), 8000, 'the world to be saved').catch(() => {})
    const files = fs.readdirSync(`/proc/${s.pid}/fd`).length
    console.log(`few descriptors: ${files} open of 200, ${all.filter(c => c.gone).length} of 400 silent ones dropped; a player who came then: ${late.state} after ${took} ms`)
    const said = s.log.slice(quiet).split('\n').filter(l => /WARN|ERROR/.test(l)); console.log(said.slice(0, 6).join('\n'))
    assert.equal(late.state, 'play'); assert.ok(took < 5000, `${took} ms`); assert.ok(!here.closed, 'a player was dropped'); assert.match(s.log.slice(quiet), /Saved the game/); assert.deepEqual(said, [])
    for (const c of all) c.destroy()
    await s.stop()
  },

  async crowd_from_one_place () {
    // One address may hold 1024 connections. More are closed at once, and whoever comes from elsewhere notices nothing.
    const MOST = 1024, s = await start('flood-one-place'), here = await join(s.port, 'Here', { from: '127.0.6.1' }), all = [], gone = () => all.filter(c => c.gone).length
    for (let i = 0; i < MOST + 100; i++) { all.push(raw(s.port, '127.0.5.1')); if (i % 50 === 49) await sleep(10) }
    await until_(() => gone() >= 100, 3000, 'the refusals').catch(() => {}); console.log(`one place: ${gone()} of ${all.length} refused`); assert.equal(gone(), 100)
    const late = await join(s.port, 'Late', { from: '127.0.5.2' }); assert.equal(late.state, 'play', reason(late)); assert.ok(!here.closed, reason(here))
    // One goes, one may come.
    all.find(c => !c.gone).destroy(); await sleep(200); const next = raw(s.port, '127.0.5.1'), over = raw(s.port, '127.0.5.1'); await until_(() => next.gone || over.gone, 2000, 'the one too many'); await sleep(200); assert.equal(Number(next.gone) + Number(over.gone), 1)
    for (const c of [...all, next, over]) c.destroy(); await sleep(300)
    const back = await join(s.port, 'Back', { from: '127.0.5.1' }); assert.equal(back.state, 'play', reason(back)); assert.equal((await s.stop()).code, 0)
  },

  async no_files_left () {
    // The system gives the server no more files while only players are connected: it must not spin, players stay, and who knocked gets in once there are some.
    const s = await start('flood-no-files'), here = await join(s.port, 'Here'), limit = to => execFileSync('prlimit', ['--pid', String(s.pid), `--nofile=${to}`])
    s.type('save-all flush'); await until_(() => /Saved the game/.test(s.log), 8000, 'the first save'); await sleep(500)
    const was = /open files\s+(\S+)/i.exec(fs.readFileSync(`/proc/${s.pid}/limits`, 'utf8'))[1], open = () => new Set(fs.readdirSync(`/proc/${s.pid}/fd`).map(Number))
    const cpu = () => { const f = fs.readFileSync(`/proc/${s.pid}/stat`, 'utf8').split(') ')[1].split(' '); return (Number(f[11]) + Number(f[12])) * 10 }
    await sleep(1000); const calm0 = cpu(); await sleep(3000); const calm = cpu() - calm0
    let used = open(), free = 0
    // Only what stays open: a number given back later would be a file for whoever knocks.
    for (let i = 0; i < 20; i++) { await sleep(50); used = used.intersection(open()) } while (used.has(free)) free++
    // One file left: whoever comes gets it, and isn't dropped because there is none for the next.
    limit(`${free + 1}:`); for (let i = 0; i < 3; i++) { assert.ok((await status(s.port).catch(e => e))?.version, 'the last file was of no use'); await sleep(200) }
    limit(`${free}:`); const quiet = s.log.length, from = cpu(); let answer = null; const asked = status(s.port).then(r => { answer = r }, e => { answer = e }); here.packets.length = 0
    await sleep(3000); const busy = cpu() - from; console.log(`no files left above ${free}: ${busy} ms of processor time in 3 s, ${calm} before`)
    assert.equal(answer, null, 'it was served without a file'); assert.ok(!here.closed, reason(here)); assert.ok(here.packets.some(p => p.name === 'set_time'), 'the world stands still'); assert.ok(busy < calm + 600, `${busy} ms in 3 s, ${calm} before`)
    limit(`${was}:`); const at = performance.now(); await Promise.race([asked, sleep(4000)]); console.log(`answered ${(performance.now() - at).toFixed(0)} ms after there were files again`); assert.ok(answer?.version, String(answer))
    const late = await join(s.port, 'Late', { from: '127.0.4.1' }); assert.equal(late.state, 'play', reason(late)); assert.ok(!here.closed, reason(here)); assert.doesNotMatch(s.log.slice(quiet), /ERROR/)
    assert.equal((await s.stop()).code, 0)
  },

  async full_house () {
    // Every place taken by somebody who says nothing, or stops after 3 bytes: each newcomer takes the place of the one who came first.
    const PLACES = 4096; const s = await start('flood-full'); const here = await join(s.port, 'Here')
    const all = []; const dropped = () => all.filter(c => c.gone).length
    for (let i = 0; i < PLACES - 1; i++) { const c = raw(s.port, `127.0.9.${1 + i % 8}`); if (i % 2) c.on('connect', () => c.write(Buffer.from([255, 255, 127]))); all.push(c); if (i % 50 === 49) await sleep(10) }
    await until_(() => all.every(c => !c.connecting), 5000, 'all to be connected'); await status(s.port).catch(() => {})
    // The status request itself was one too many, unless it was gone before the next came.
    const early = dropped(); assert.ok(early <= 1, `${early} dropped while there was room`)
    const more = []; for (let i = 0; i < 5; i++) { more.push(raw(s.port, '127.0.9.9')); await sleep(20) }
    await until_(() => dropped() >= 5, 3000, 'the first to be dropped')
    const gone = all.flatMap((c, i) => c.gone ? [i] : []); const late = await join(s.port, 'Late', { from: '127.0.4.1' }).catch(e => ({ state: String(e) }))
    console.log(`full house: ${gone.length} dropped for 5 newcomers, numbers ${gone.join(' ')}; a player who came then: ${late.state}`)
    assert.ok(Math.max(...gone) < 40, 'those who came first go first'); assert.ok(gone.length <= 6, `${gone.length} dropped`)
    assert.ok(more.every(c => !c.gone), 'a newcomer was dropped'); assert.equal(late.state, 'play'); assert.ok(!here.closed, 'a player was dropped')
    for (const c of [...all, ...more]) c.destroy()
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

  async deep_in_the_game () {
    // Three players with full inventories, an open chest each and 200 animals, 100 items and 60 arrows around them. What is cheap
    // for somebody alone in a field may not be so here.
    const rcon = await freePort()
    const s = await start('flood-deep', { 'enable-rcon': 'true', 'rcon.port': rcon, 'rcon.password': 'pw' })
    const r = new Rcon(rcon); assert.equal((await r.ask(1, 3, 'pw')).id, 1); let n = 10
    const say = async (line, want) => { const text = (await r.ask(++n, 2, line)).text; if (want) assert.match(text, want, `${line}: ${text}`); return text }
    const here = await join(s.port, 'Here')
    const bad = await Promise.all([1, 2, 3].map(i => join(s.port, 'Deep' + i, { from: '127.0.6.' + i })))
    await say('gamerule spawn_mobs false')
    for (let i = 0; i < 3; i++) await say(`setblock ${i} -60 3 chest`, /Changed/)
    const goods = ['diamond_sword', 'written_book', 'filled_map', 'shulker_box', 'firework_rocket', 'cobblestone', 'oak_log', 'stick', 'bundle']
    for (const [i, b] of bad.entries()) {
      await say(`tp ${b.name} ${i}.5 -60 1.5`)
      for (let k = 0; k < 40; k++) await say(`give ${b.name} ${goods[k % goods.length]} ${k % 9 === 5 ? 64 : 1}`)
      for (let k = 0; k < 27; k++) await say(`item replace block ${i} -60 3 container.${k} with ${goods[(k + i) % goods.length]}`)
    }
    await say('tp Here 8.5 -60 1.5')
    const kinds = [['cow', 100], ['chicken', 60], ['sheep', 40], ['item', 100, ',Item:{id:"minecraft:stone",count:1},PickupDelay:32767'], ['arrow', 60]]
    for (const [kind, count, more = ''] of kinds) for (let k = 0; k < count; k++) await say(`summon ${kind} ${(k * 7 % 80) / 10 - 3} -60 ${(k * 13 % 60) / 10 - 4} {Tags:["crowd"]${more}}`, /Summoned/)
    const crowd = async () => Number(/count: (\d+)/i.exec(await say('execute if entity @e[tag=crowd]'))?.[1])
    assert.ok(await crowd() >= 350, `${await crowd()} entities`)
    const open = async (b, i) => {
      b._send('play', 'use_item_on', P.useItemOn(0, { x: i, y: -60, z: 3 }, 2, 0.5, 0.5, 0, false, false, b.nextSequence()))
      await until_(() => b.packets.some(p => p.name === 'open_screen'), 3000, `${b.name}'s chest`)
      const w = b.packets.filter(p => p.name === 'open_screen').at(-1).payload; let v = 0; for (let k = 0; ; k++) { v |= (w[k] & 127) << (7 * k); if (w[k] < 128) return v }
    }
    const menus = await Promise.all(bad.map(open))
    const near = () => { const all = [...here.entityById.keys()]; assert.ok(all.length > 150, `${all.length} entities seen`); return all }
    const entities = near(); const some = k => entities[k * 31 % entities.length]; // Whoever strikes an item, an arrow or themselves is thrown out, as in vanilla: strike the animals only.
    const animals = [...here.entityById].filter(([, e]) => !here.playerEntities.has(e.uuid) && BEASTS.has(e.typeId)).map(([id]) => id); assert.ok(animals.length > 100, `${animals.length} animals seen`)
    const id = k => { const w = new Writer(); w.varint(animals[k * 31 % animals.length]); return w }
    const click = (b, slot, button, input) => packed(18, P.containerClick(menus[bad.indexOf(b)], 0, slot, button, input))
    // Some packets end their sender's stay, as in vanilla: one player tries each alone, and the mixture is made of the others.
    const all = []; const fatal = []; let probe = await join(s.port, 'Probe', { from: '127.0.6.9' })
    for (const [name, set] of recordedBodies()) {
      if (name === 'configuration_acknowledged' || name === 'container_close' || name === 'accept_teleportation' || name === 'attack' || name.startsWith('move_')) continue
      const frames = [...set].slice(0, 6).map(recompress); for (const f of [...frames, ...frames]) if (!probe.conn.socket.destroyed) probe.conn.socket.write(f)
      // Two answers from the console: by then its packets were read, however slow the machine is.
      await sleep(150); await say('list'); await say('list'); await sleep(50)
      if (probe.closed || probe.disconnectReason) { fatal.push(name); probe.close(); probe = await join(s.port, 'Probe', { from: '127.0.6.9' }) } else all.push(...frames)
    }
    probe.close(); console.log(`deep: ${all.length} frames to mix; thrown out for ${fatal.join(', ')}`); assert.ok(all.length > 200 && fatal.length < 15, `${all.length} frames, ${fatal.length} fatal`)
    const scenes = {
      nothing: null,
      'clicks on every slot': (b, k) => click(b, k % 63, 0, 0),
      'shift clicks': (b, k) => click(b, k % 63, 0, 1),
      'double clicks': (b, k) => click(b, k % 63, 0, k % 2 ? 6 : 0),
      'dragging': (b, k) => click(b, k % 65 === 0 || k % 65 === 64 ? -999 : k % 65 - 1, k % 65 === 0 ? 0 : k % 65 === 64 ? 2 : 1, 5),
      'throwing and swapping': (b, k) => click(b, k % 63, k % 9, k % 2 ? 4 : 2),
      'attacks on the crowd': (b, k) => packed(1, id(k)),
      'questions about entities': (b, k) => { const w = new Writer(); w.varint(k); w.varint(some(k)); return packed(25, w) },
      'using what is held': (b, k) => { const w = new Writer(); w.varint(0); w.varint(b.nextSequence()); w.f32(k % 360); w.f32(0); return k % 9 ? packed(67, w) : packed(54, P.setCarriedItem(k / 9 % 9 | 0)) },
      'every packet mixed': (b, k) => all[(k * 7919 + bad.indexOf(b)) % all.length]
    }
    const scene = async (name, make) => {
      let k = 0; let sent = 0
      const timer = make && setInterval(() => { for (const b of bad) if (!b.closed && !b.conn.socket.destroyed) { b.conn.socket.write(Buffer.concat(Array.from({ length: 400 }, () => make(b, k++)))); sent += 400 } }, 60)
      const w = await watch(s, here, 4000); clearInterval(timer)
      assert.equal(s.code, undefined, `${name} ended the server: ${s.log.slice(-600)}`)
      if (make && sent < 20000) idle.push(`${name}: ${sent} sent, ${reason(bad.find(b => b.disconnectReason) ?? {}).slice(0, 200)}`)
      console.log(`deep, ${name}: ${sent} sent; ${w.text}; ${bad.filter(b => b.closed || b.disconnectReason).length} of 3 thrown out ${reason(bad.find(b => b.disconnectReason) ?? {}).slice(0, 90)}`)
      return w
    }
    const slow = []; const idle = []
    const back = async () => { for (const [i, b] of bad.entries()) if (b.closed || b.disconnectReason) { bad[i] = await join(s.port, b.name, { from: '127.0.6.' + (i + 1) }); await say(`tp ${b.name} ${i}.5 -60 1.5`); await sleep(300); menus[i] = await open(bad[i], i) } }
    for (const [name, make] of Object.entries(scenes)) {
      if (make) await back()
      let w = await scene(name, make); if (w.rate <= 18 || w.slowest >= 500) w = await scene(name + ', once more', make)
      if (w.rate <= 18 || w.slowest >= 500) slow.push(`${name}: ${w.text}`)
    }
    // Creative players may make items out of nothing; vanilla lets them drop only so many.
    await back(); for (const b of bad) await say(`gamemode creative ${b.name}`)
    const w = await scene('creative drops', () => packed(57, P.setCreativeModeSlot(-1, P.encodeStack(1, 64)))); if (w.rate <= 18) slow.push('creative drops: ' + w.text)
    const items = Number(/count: (\d+)/i.exec(await say('execute if entity @e[type=item]'))?.[1])
    console.log(`deep: ${await crowd()} of the crowd left, ${items} items lie around`)
    assert.ok(items < 2000, `${items} items`)
    assert.deepEqual(idle, [], 'a scene in which nobody could send tests nothing'); assert.deepEqual(slow, []); await s.stop()
  },

  async packet_floods () {
    const bodies = recordedBodies()
    // Never leave the world: these end the player's stay, or are the flood's own frame.
    const names = [...bodies.keys()].filter(n => n !== 'configuration_acknowledged' && (!process.env.FLOOD || process.env.FLOOD.split(',').includes(n)))
    /** Three players send nothing but `name` for three seconds. */
    const flood = async (s, name) => {
      const here = await join(s.port, 'Here')
      const frames = [...bodies.get(name)].map(recompress)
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
