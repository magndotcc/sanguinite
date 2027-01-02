#!/usr/bin/env node
// Whether a kill while a crowd that its only player left is still being saved loses or doubles anybody:
// node pkg/bmc/testing/killed_leaving.mjs [seconds] [format] [away]
// 4,096 stands in 64 chunks are saved; a quarter of them step into the next chunk, all get a mark, the player leaves and the server dies a
// moment later, while it saves them. After the next start each of them must be there exactly once, on the disk too, with the mark or without. Fails otherwise.
// `midway` counts the kills that found only a part of them saved: without any the run has shown nothing, and fails too. With `away` the player doesn't leave but jumps far away.
import assert from 'assert/strict'
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import { Player } from '../../../tools/bot/play/player.mjs'
import { Server, freePort, sleep } from './server.mjs'
import { until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

const [seconds, format] = [Number(process.argv[2] || 60), process.argv[3] || 'vanilla'], away = process.argv[4] === 'away', name = 'leaving-' + format + '-' + process.pid
const ALL = 4096
let s, say
async function open (keep) {
  s = new Server(name); const port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'difficulty': 'peaceful', 'spawn-protection': '0', 'chunk-format': format } })
  const r = new Rcon(port); await r.ask(1, 3, 'pw'); let n = 9
  // A long answer comes in several packets: it is whole when the next question is answered.
  const answer = async (id, l) => { r.s.write(Rcon.packet(id, 2, l)); await until_(() => r.closed || r.got.some(g => g.id === id), 30000, 'an RCON answer to ' + l); assert.ok(!r.closed, 'RCON closed at ' + l) }
  say = async l => { r.got.length = 0; const id = ++n; await answer(id, l); await answer(++n, 'time query gametime'); return r.got.filter(g => g.id === id).map(g => g.text).join('') }
}
const count = async sel => Number(/Count: (\d+)/.exec(await say(`execute if entity @e[${sel}]`))?.[1] ?? 0)
async function visit () { const p = new Player({ host: '127.0.0.1', port: s.port, name: 'Rita' }); await p.join(); await say('gamemode creative Rita'); await say('tp Rita 64.5 -60 64.5'); return p }
/** How many are there, once that number stays the same for a second or is the right one. */
async function here () { let old = -1, same = 0; for (let k = 0; k < 80; k++) { const n = await count('tag=crowd'); if (n > ALL || (n === old && n > 0)) { if (++same >= (n === ALL ? 3 : 20)) return n } else same = 0; old = n; await sleep(100) } return old }

await open(false); let p = await visit()
const stand = t => `{Marker:1b,NoGravity:1b,Invisible:1b,Tags:["crowd"${t}]}`
await sleep(1500); if (process.env.TALK) { const quiet = say; say = async l => { const t = await quiet(l); console.log(l.slice(0, 90), '=>', t.slice(0, 120)); return t } }
await sleep(1500); await say(`summon armor_stand 0.5 -60 0.5 ${stand('')}`)
for (const d of ['~16 ~ ~', '~32 ~ ~', '~64 ~ ~', '~ ~ ~16', '~ ~ ~32', '~ ~ ~64', '~1 ~ ~', '~2 ~ ~', '~4 ~ ~', '~ ~ ~1', '~ ~ ~2']) await say(`execute as @e[tag=crowd] at @s run summon armor_stand ${d} ${stand('')}`)
await say(`execute as @e[tag=crowd] at @s run summon armor_stand ~ ~ ~4 ${stand(',"steps"')}`)
// Nobody goes between the chunks of the other half: those may be saved one after the other.
await say('tag @e[tag=steps,x=-100,y=-70,z=63.9,dx=400,dy=50,dz=100] remove steps')
if (await count('tag=crowd') !== ALL || await count('tag=steps') !== ALL / 4) { console.log('FAILED: the crowd is not as it should be', await count('tag=crowd'), await count('tag=steps')); await s.stop(); process.exit(1) }
const end = Date.now() + seconds * 1000, seen = { kills: 0, before: 0, midway: 0, after: 0, lost: 0, doubled: 0 }, wrong = [], parts = []
let near = 150 // Milliseconds after the player left: goes to where the kills find a part saved.
while (Date.now() < end) {
  await say('save-all flush'); await say('execute as @e[tag=steps] at @s run tp @s ~16 ~ ~'); await say('tag @e[tag=crowd] add moved')
  const wait = Math.max(0, near + crypto.randomInt(-60, 61))
  if (away) await say('tp Rita 6000.5 -50 6000.5'); else p.close()
  await sleep(wait); await s.stop('SIGKILL'); p.close(); await open(true); p = await visit()
  const n = await here(), m = await count('tag=moved'), k = await count('tag=steps')
  seen.kills++; if (m === 0) { seen.before++; near += 40 } else if (m === ALL) { seen.after++; near = Math.max(0, near - 40) } else { seen.midway++; parts.push(m) }
  if (n < ALL) seen.lost++; const twice = s.refused().length; if (n > ALL || twice) seen.doubled++
  if (n !== ALL || k !== ALL / 4 || twice) { wrong.push({ wait, n, k, m, twice, one: s.refused()[0] }); break }
  await say('execute as @e[tag=steps,tag=moved] at @s run tp @s ~-16 ~ ~'); await say('tag @e[tag=crowd] remove moved')
}
const good = !wrong.length && seen.midway > 0
console.log(JSON.stringify({ format, ...seen, near, parts, wrong })); console.log(good ? 'all passed' : 'FAILED'); p.close(); await s.stop().catch(() => {}); process.exit(good ? 0 : 1)
