#!/usr/bin/env node
// How often a kill in the middle of writing a chunk and its players parts them: node pkg/bmc/testing/killed_midway.mjs [seconds] [format] [ms]
// Ten diamonds are in the chest and ten on the player, half are moved, and the server dies up to 300 ms later, while it writes that.
// With 30000 as [ms] at any moment within half a minute; with `write` up to 100 ms after the chunk's region file is first written to. BMC_BIN may be a script that starts Mojang's server.
// Prints how many of the kills lost or doubled some. No pass or fail: several files are never written as one.
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { Player } from '../../../tools/bot/play/player.mjs'
import { Server, freePort, sleep } from './server.mjs'
import { until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

const [seconds, format] = [Number(process.argv[2] || 50), process.argv[3] || 'vanilla'], name = 'midway-' + format + '-' + process.pid
const CHEST = { x: 2, y: -60, z: 1 }
const writing = process.argv[4] === 'write'
let s, say
/** When the chest's region file was changed last, in either format. */
const written = () => { const d = path.join(s.dir, 'world'); let t = ''; for (const f of regions ??= find(d)) t += fs.statSync(f, { bigint: true }).mtimeNs + ' '; return t }
const find = d => fs.readdirSync(d, { recursive: true }).map(f => path.join(d, f)).filter(f => /overworld/.test(f) && /r\.0\.0\.[a-z]+$/.test(f) && !/entities|poi/.test(f))
let regions
async function open (keep) {
  s = new Server(name); const port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'difficulty': 'peaceful', 'spawn-protection': '0', 'chunk-format': format } })
  const r = new Rcon(port); await r.ask(1, 3, 'pw'); let n = 9; say = async l => { try { return (await r.ask(++n, 2, l)).text } catch (e) { throw new Error(l + ': ' + e.message) } }
}
process.on('uncaughtException', async e => {
  console.log(JSON.stringify({ format, ...seen, tornAfterMs: torn })); console.log('STALL', e.message)
  const look = () => { try { return fs.readdirSync(`/proc/${s.pid}/task`).map(t => { const f = `/proc/${s.pid}/task/${t}/`; return fs.readFileSync(f + 'comm', 'utf8').trim() + ':' + fs.readFileSync(f + 'stat', 'utf8').split(') ')[1][0] + ':' + fs.readFileSync(f + 'syscall', 'utf8').split(' ')[0] }).join(' ') } catch (x) { return String(x) } }
  const at = Date.now(); let alive = null
  for (let k = 0; k < 12; k++) { console.log(look()); const r = new Rcon(Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1])); try { await r.ask(1, 3, 'pw'); await r.ask(2, 2, 'time query gametime'); alive = Date.now() - at; break } catch {} }
  console.log('answers again after ms:', alive, s.log.slice(-600)); process.exit(1) })
await open(false); await say('forceload add 0 0'); await say('setblock 2 -60 1 chest')
const end = Date.now() + seconds * 1000, seen = { kills: 0, before: 0, after: 0, lost: 0, doubled: 0 }, torn = []
while (Date.now() < end) {
  const p = new Player({ host: '127.0.0.1', port: s.port, name: 'Rita' }); await p.join(); await say('tp Rita 0.5 -60 0.5')
  await say('item replace block 2 -60 1 container.0 with diamond 10'); await say('clear Rita'); await say('item replace entity Rita container.20 with diamond 10'); await sleep(150)
  await p.open(CHEST, 'generic_9x3'); await p.has('diamond', 10); await say('save-all flush')
  const out = crypto.randomInt(2) === 0, wait = crypto.randomInt(writing ? 400 : Number(process.argv[4] || 300))
  const old = written()
  p.cursor = null; p.shift(out ? 0 : p.slotOf(20)).catch(() => {})
  if (writing) { const at = performance.now(); while (written() === old && performance.now() - at < 3000) await new Promise(resolve => setImmediate(resolve)); if (written() === old) seen.unwritten = (seen.unwritten ?? 0) + 1; const from = performance.now(); while (performance.now() - from < wait / 4); } else await sleep(wait)
  await s.stop('SIGKILL'); p.close()
  await open(true); if (/Finished a save that/.test(s.log)) seen.finished = (seen.finished ?? 0) + 1; if (/stays as it is|without a note/.test(s.log)) seen.stayed = (seen.stayed ?? 0) + 1
  const inside = Number(/count: (\d+)/.exec(await say('data get block 2 -60 1 Items'))?.[1] ?? 0)
  const q = new Player({ host: '127.0.0.1', port: s.port, name: 'Rita' }); await q.join(); const own = Number(/(\d+)/.exec(await say('clear Rita diamond 0'))?.[1] ?? 0); await q.leave()
  seen.kills++
  if (inside + own < 20) { seen.lost++; torn.push(wait) } else if (inside + own > 20) { seen.doubled++; torn.push(wait) } else if (inside === 10) { seen.before++; seen.lastBefore = Math.max(seen.lastBefore ?? 0, wait) } else { seen.after++; seen.firstAfter = Math.min(seen.firstAfter ?? 999, wait) }
}
console.log(JSON.stringify({ format, ...seen, tornAfterMs: torn })); await s.stop(); process.exit(0)
