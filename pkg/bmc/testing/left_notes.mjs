#!/usr/bin/env node
// A note that a killed server left (docs/ARCHITECTURE.md, saving), and what happens to the world before the next start:
//   BMC_OLD=FOLDER node pkg/bmc/testing/left_notes.mjs ROUNDS FORMAT      FOLDER: an older version of bmc and its data
// By turns: the older version runs on the world and changes it; the world is a copy; it is converted. Only a start on the untouched world
// may finish the save. BMC_OLD may be left away, then the first is left out.
import assert from 'assert/strict'
import { spawnSync } from 'child_process'
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import { Player } from '../../../tools/bot/play/player.mjs'
import { ROOT, Server, freePort, sleep } from './server.mjs'
import { Rcon } from './rcon.mjs'
const [rounds, format, old] = [Number(process.argv[2] || 6), process.argv[3] || 'vanilla', process.env.BMC_OLD]
const NEW = process.env.BMC_BIN || path.join(ROOT, 'build/bmc'), other = format === 'vanilla' ? 'compact' : 'vanilla'
let say
async function start (name, { keep = true, bin = NEW, data = path.join(ROOT, 'build/bmc.dat') } = {}) {
  const s = new Server(name), port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, bin, env: { BMC_DATA: data }, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', difficulty: 'peaceful', 'spawn-protection': '0', 'chunk-format': format } })
  const r = new Rcon(port); await r.ask(1, 3, 'pw'); let n = 9; say = async l => (await r.ask(++n, 2, l)).text; return s
}
const enter = async s => { const p = new Player({ host: '127.0.0.1', port: s.port, name: 'Rita' }); await p.join(); return p }
const folder = s => path.join(s.dir, 'world/bmc_unfinished_saves')
const live = s => { try { return fs.readdirSync(folder(s)).filter(f => fs.readFileSync(path.join(folder(s), f)).subarray(0, 8).toString() === 'BMCNOTE2').length } catch { return 0 } }
const count = async s => { const q = await enter(s); const inside = Number(/count: (\d+)/.exec(await say('data get block 2 -60 1 Items'))?.[1] ?? 0), own = Number(/(\d+)/.exec(await say('clear Rita diamond 0'))?.[1] ?? 0); await q.leave(); return [inside, own] }
/** Moves ten diamonds and kills the server as soon as there is a note, until one is left. */
async function half (name) {
  let s = await start(name, { keep: false }); await say('forceload add 0 0'); await say('setblock 2 -60 1 chest')
  for (let tries = 1; ; tries++) {
    const p = await enter(s); await say('tp Rita 0.5 -60 0.5'); await say('item replace block 2 -60 1 container.0 with diamond 10'); await say('clear Rita'); await say('item replace entity Rita container.20 with diamond 10'); await sleep(150)
    await p.open({ x: 2, y: -60, z: 1 }, 'generic_9x3'); await p.has('diamond', 10); await say('save-all flush')
    p.cursor = null; p.shift(0).catch(() => {}); const at = performance.now()
    // Only a stat until something is written: reading the notes all the time would come too late.
    const f = () => { let t = ''; try { for (const n of fs.readdirSync(folder(s))) t += fs.statSync(path.join(folder(s), n), { bigint: true }).mtimeNs } catch {} return t }, was = f()
    while (f() === was && performance.now() - at < 3000) await new Promise(resolve => setImmediate(resolve))
    await s.stop('SIGKILL'); p.close(); if (live(s)) return { s, tries }
    assert.ok(tries < 60, 'no note is ever left'); s = await start(name)
  }
}
const seen = { format, older: 0, foreign: 0, copies: 0, copyWhole: 0, refused: 0, converted: 0, finished: 0, tries: 0 }, wrong = []
for (let k = 0; k < rounds; k++) for (const way of ['older', 'copy', 'convert']) {
  if (way === 'older' && !old) continue
  const name = `left-${way}-${format}-${process.pid}`; let { s, tries } = await half(name); seen.tries += tries
  if (way === 'older') {
    s = await start(name, { bin: path.join(old, 'bmc'), data: path.join(old, 'bmc.dat') }); const p = await enter(s)
    // Half of the rounds only start the older one and kill it at once, which leaves the world as it was. Then the save may be parted, as ever.
    const change = k % 2 === 0
    if (change) { await say('item replace block 2 -60 1 container.0 with diamond 3'); await say('clear Rita'); await say('item replace entity Rita container.20 with diamond 4'); await say('save-all flush') }
    const was = [Number(/count: (\d+)/.exec(await say('data get block 2 -60 1 Items'))?.[1] ?? 0), Number(/(\d+)/.exec(await say('clear Rita diamond 0'))?.[1] ?? 0)]
    if (change) await p.leave(); else p.close(); await s.stop(change ? 'SIGTERM' : 'SIGKILL')
    const left = live(s); s = await start(name); seen.older++
    if (left && /not of this world as it is now/.test(s.log)) seen.foreign++; else wrong.push(`older ${k}: ${left} notes, ${s.log.slice(-300)}`)
    const now = await count(s); if (now.join() !== was.join()) wrong.push(`older ${k}: ${was} became ${now}`)
  } else if (way === 'copy') {
    const world = path.join(s.dir, 'world'), t = world + '-copy'; fs.cpSync(world, t, { recursive: true, preserveTimestamps: true }); fs.renameSync(world, world + '-was'); fs.renameSync(t, world)
    s = await start(name); seen.copies++; if (!/not of this world as it is now/.test(s.log)) wrong.push('copy: ' + s.log.slice(-300))
    const [a, b] = await count(s); if (a + b === 20) seen.copyWhole++
    // The world itself is still finished.
    await s.stop(); fs.renameSync(world, t); fs.renameSync(world + '-was', world); s = await start(name)
    const now = await count(s); if (now[0] + now[1] !== 20) wrong.push(`the world after its copy: ${now}`); if (/Finished a save that/.test(s.log)) seen.finished++
  } else {
    const run = () => spawnSync(NEW, ['convert', other, 'converted'], { cwd: s.dir, encoding: 'utf8', env: { ...process.env, BMC_DATA: path.join(ROOT, 'build/bmc.dat') } }), note = live(s)
    let r = run(); const said = r.stdout + r.stderr
    if (/killed while it saved this world/.test(said)) { seen.refused++; if (r.status === 0 || live(s) !== note || fs.existsSync(path.join(s.dir, 'converted'))) wrong.push('refused, but something was done: ' + r.status) } else if (r.status !== 0) wrong.push('convert: ' + said.slice(-300)); else fs.renameSync(path.join(s.dir, 'converted'), path.join(s.dir, 'converted-1'))
    s = await start(name); if (/Finished a save that/.test(s.log)) seen.finished++; const now = await count(s); await s.stop()
    if (now[0] + now[1] !== 20) wrong.push(`after a refused conversion: ${now}`)
    r = run(); if (r.status !== 0) { wrong.push('convert afterwards: ' + (r.stdout + r.stderr).slice(-300)); continue }
    if (fs.existsSync(path.join(s.dir, 'converted/bmc_unfinished_saves'))) wrong.push('the notes came along')
    const f = path.join(s.dir, 'server.properties'); fs.writeFileSync(f, fs.readFileSync(f, 'utf8').replace(/^chunk-format=.*$/m, 'chunk-format=' + other) + 'level-name=converted\n')
    s = await start(name); const then = await count(s); if (then.join() !== now.join()) wrong.push(`converted: ${now} became ${then}`); else seen.converted++
  }
  await s.stop(); console.log(way, JSON.stringify({ ...seen, wrong }))
}
console.log(JSON.stringify({ ...seen, wrong })); process.exit(wrong.length ? 1 : 0)
