#!/usr/bin/env node
// long_kills.mjs SECONDS FORMAT [alone|auto]: three players move stacks between themselves and chests in three regions, and pigs go to and fro between
// two regions, while everything is saved again and again; the server is killed at any moment, and the same world goes on. Nothing may be lost or doubled over the whole run.
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import { Player } from '../../../tools/bot/play/player.mjs'
import { Server, freePort, sleep } from './server.mjs'
import { Rcon } from './rcon.mjs'
import { until_ } from './client.mjs'
const [seconds, format] = [Number(process.argv[2] || 60), process.argv[3] || 'vanilla'], N = 3, PIGS = 3, auto = process.argv[4] === 'auto', alone = auto || process.argv[4] === 'alone', // alone: nobody says save-all, only the server itself saves. auto: killed while the autosave of every five minutes runs, which comes early here
  dice = n => crypto.randomInt(n)
const at = i => ({ x: 600 * i + 2, y: -60, z: 1 })
let s, say
async function open (keep) {
  s = keep ? s : new Server('long-' + format + '-' + process.pid)
  // A pig that was saved in two chunks comes once: counted below, and no reason to stop.
  s.mayRefuse = /already exists: Pig\[/
  const port = keep ? s.rconPort : await freePort(); s.rconPort = port
  await s.start({ keep, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'spawn-protection': '0', 'spawn-animals': 'false', 'chunk-format': format } })
  const r = new Rcon(port); await r.ask(1, 3, 'pw'); let n = 9; // Several ask at once: each waits for the answer with its own number.
  say = async l => { const id = ++n; r.s.write(Rcon.packet(id, 2, l)); let a; await until_(() => (a = r.got.find(p => p.id === id)) || r.closed, 30000, 'the answer to ' + l); if (!a) throw new Error('RCON closed'); return a.text }
}
const seen = { format, alone, kills: 0, notes: 0, voided: 0, finished: 0, refused: 0, items: [], pigs: [], odd: [], moves: 0 }
const note = () => { try { return fs.readdirSync(path.join(s.dir, 'world/bmc_unfinished_saves')).filter(f => fs.readFileSync(path.join(s.dir, 'world/bmc_unfinished_saves', f)).subarray(0, 8).toString() === 'BMCNOTE2').length } catch { return 0 } }
async function join (i) { const p = new Player({ host: '127.0.0.1', port: s.port, name: 'Rita' + i }); await p.join(); return p }
await open(false); await say('gamerule spawn_mobs false')
for (let i = 0; i < N; i++) { const c = at(i); await say(`forceload add ${c.x} ${c.z}`); await sleep(300); await say(`setblock ${c.x} ${c.y} ${c.z} chest`); const p = await join(i); await say(`tp Rita${i} ${c.x - 1.5} -60 0.5`); await say(`item replace block ${c.x} ${c.y} ${c.z} container.0 with diamond 10`); await say(`item replace entity Rita${i} container.20 with diamond 10`); await sleep(200); await p.leave() }
await say('forceload add 0 40'); await say('forceload add 1200 40'); await sleep(500)
for (let i = 0; i < PIGS; i++) await say(`summon pig ${4 + i} -60 44 {Tags:[p${i}],NoAI:1b,Invulnerable:1b,PersistenceRequired:1b}`)
await say('save-all flush')
const end = Date.now() + seconds * 1000
try {
  while (Date.now() < end) {
    let dead = false; const ps = []
    for (let i = 0; i < N; i++) { const p = await join(i); ps.push(p) }
    await sleep(200)
    for (let i = 0; i < N; i++) { const c = at(i); await say(`tp Rita${i} ${c.x - 1.5} -60 0.5`) }
    await sleep(300)
    const quiet = f => f.catch(() => {})
    const work = ps.map((p, i) => quiet((async () => {
      await p.open(at(i), 'generic_9x3')
      while (!dead) { const full = []; for (let k = 0; k < p.window.size + 36; k++) if (p.slot(k)?.name === 'diamond') full.push(k); if (full.length) { await p.shift(full[dice(full.length)]); seen.moves++ } else await sleep(50) }
    })()))
    const admin = quiet((async () => { while (!dead) { await say(`tp @e[tag=p${dice(PIGS)}] ${dice(2) ? 1204 : 4} -60 ${40 + dice(8)}`); if (!alone && dice(4) === 0) await say(dice(3) ? 'save-all' : 'save-all flush'); await sleep(dice(60)) } })())
    if (auto) {
      // Its 300 seconds are 300 ticks at one tick a second, which then go by quickly.
      const d = path.join(s.dir, 'world/players/data'), last = () => fs.statSync(d, { bigint: true }).mtimeNs
      await say('tick rate 1'); await say('tick rate 100'); await sleep(2600)
      const was = last(), from = performance.now(); while (last() === was && performance.now() - from < 4000) await new Promise(resolve => setImmediate(resolve))
      if (last() !== was) seen.auto = (seen.auto ?? 0) + 1
      await sleep(dice(150))
    } else await sleep(200 + dice(1800))
    dead = true; await s.stop('SIGKILL'); for (const p of ps) p.close()
    await Promise.race([Promise.all([...work, admin]), sleep(1500)])
    const left = note(); if (left) seen.notes++
    // The world as the killed server left it: kept if something is wrong with it.
    fs.rmSync(s.dir + '-before', { recursive: true, force: true }); fs.cpSync(path.join(s.dir, 'world'), s.dir + '-before', { recursive: true, preserveTimestamps: true })
    await open(true); seen.kills++
    seen.refused += s.log.split('\n').filter(l => /already exists: Pig\[/.test(l)).length
    if (/The world stays as it is/.test(s.log)) seen.voided++; if (/Finished a save that/.test(s.log)) seen.finished++
    const odd = s.log.split('\n').filter(l => /WARN|ERROR/.test(l) && !/offline|insecure|OFFLINE|usernames|online-mode|warned/i.test(l)); if (odd.length && seen.odd.length < 12) seen.odd.push(odd[0].slice(0, 200))
    for (let i = 0; i < N; i++) {
      const c = at(i); const q = await join(i); await sleep(100)
      const look = async () => { const a = await say(`data get block ${c.x} ${c.y} ${c.z} Items`), b = await say(`clear Rita${i} diamond 0`); return { inside: [...a.matchAll(/count: (\d+)/g)].reduce((n, m) => n + +m[1], 0), own: Number(/(\d+)/.exec(b.replace(/Rita\d/g, ''))?.[1] ?? 0), a, b } }
      let now = await look(); for (let k = 0; k < 20 && /not loaded/i.test(now.a); k++) { await sleep(100); now = await look() }
      const { inside, own } = now
if (inside + own !== 20) {
        await sleep(1000); const later = await look(); seen.items.push({ kill: seen.kills, i, inside, own, notes: left, a: now.a, b: now.b, later: [later.inside, later.own], log: s.log.split('\n').filter(l => /save/i.test(l)).slice(0, 3) })
        fs.cpSync(s.dir + '-before', `${s.dir}-bad-${seen.kills}`, { recursive: true, preserveTimestamps: true })
        await say(`clear Rita${i}`); await say(`data merge block ${c.x} ${c.y} ${c.z} {Items:[{Slot:0b,id:"minecraft:diamond",count:20}]}`)
      }
      await q.leave()
    }
    for (let i = 0; i < PIGS; i++) {
      const n = Number(/count: (\d+)/i.exec(await say(`execute if entity @e[tag=p${i}]`))?.[1] ?? 0)
      if (n !== 1) { seen.pigs.push({ kill: seen.kills, i, n, notes: left }); await say(`kill @e[tag=p${i}]`); await say(`summon pig ${4 + i} -60 44 {Tags:[p${i}],NoAI:1b,Invulnerable:1b,PersistenceRequired:1b}`) }
    }
    if (seen.kills % 10 === 0) console.log(JSON.stringify(seen))
  }
} catch (e) { seen.broke = e.stack.slice(0, 500); seen.log = s.log.slice(-500) }
console.log('END', JSON.stringify(seen)); try { await s.stop('SIGKILL') } catch {} process.exit(0)
