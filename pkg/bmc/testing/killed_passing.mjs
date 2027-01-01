#!/usr/bin/env node
// Whether a kill loses or doubles what passes from one saved place to another by itself: node pkg/bmc/testing/killed_passing.mjs [seconds] [format] [ways]
// Over the border at x = 0, which is one of region files too: hoppers hand diamonds to and fro, a hopper cart takes emeralds out of a
// chest and is moved to another, droppers throw gold into a hopper, armour stands go to the nether and back, a player gets on and off a
// horse. The two sides first change five seconds apart, so that each has its own time to be saved. The server dies at any moment; after
// the next start every kind must be there as often as ever. `hit` counts the kills after which the world was newer than the last
// `save-all flush`, for each way: without any the run has shown nothing about it, and fails.
import assert from 'assert/strict'
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import { Player } from '../../../tools/bot/play/player.mjs'
import { Server, freePort, sleep } from './server.mjs'
import { until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

const [seconds, format] = [Number(process.argv[2] || 120), process.argv[3] || 'vanilla'], ways = (process.argv[4] || 'hoppers,cart,dropper,nether,horse').split(',')
let s, say, p
async function open (keep) {
  s ??= new Server('passing-' + format + '-' + process.pid); const port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'difficulty': 'peaceful', 'spawn-protection': '0', 'chunk-format': format } })
  const r = new Rcon(port); await r.ask(1, 3, 'pw'); let n = 9
  say = async l => { const id = ++n; r.got.length = 0; r.s.write(Rcon.packet(id, 2, l)); await until_(() => r.closed || r.got.some(g => g.id === id), 30000, 'an RCON answer to ' + l); assert.ok(!r.closed, 'RCON closed at ' + l); return r.got.filter(g => g.id === id).map(g => g.text).join('') }
}
async function visit () { p = new Player({ host: '127.0.0.1', port: s.port, name: 'Rita' }); await p.join(); await say('gamemode creative Rita'); await sleep(700) }
const sum = (text, item) => [...text.matchAll(/\{[^{}]*\}/g)].filter(m => m[0].includes(item)).reduce((n, m) => n + Number(/count: (\d+)/.exec(m[0])?.[1] ?? 1), 0)
const block = async (x, z, item, y = -60) => sum(await say(`data get block ${x} ${y} ${z} Items`), item)
const count = async (sel, dim = 'overworld') => Number(/Count: (\d+)/.exec(await say(`execute in minecraft:${dim} if entity @e[${sel}]`))?.[1] ?? 0)
/** Item entities of a kind, one after the other. */
async function lying (item) { let n = 0; await say('tag @e[type=item] remove seen'); for (let k = 0; k < 70; k++) { const t = await say('data get entity @e[type=item,tag=!seen,limit=1] Item'); if (!t.includes('{')) break; n += sum(t, item); await say('tag @e[type=item,tag=!seen,limit=1] add seen') } return n }

const ALL = { hoppers: 8 * 7, cart: 64, dropper: 64, nether: 4, horse: 1 }
const now = {
  hoppers: async () => { let n = 0, at = ''; for (let z = 1; z < 9; z++) { const a = await block(0, z, 'diamond'), b = await block(-1, z, 'diamond'); n += a + b; at += a } return [n, at] },
  cart: async () => { const a = await block(4, 12, 'emerald', -58), c = sum(await say('data get entity @e[type=hopper_minecart,limit=1] Items'), 'emerald'), h = await block(-4, 12, 'emerald', -60), d = await block(-4, 12, 'emerald', -61); return [a + c + h + d, `${a}/${c}/${h + d}`] },
  dropper: async () => { const a = await block(0, 10, 'gold_ingot', -59), h = await block(-1, 10, 'gold_ingot', -60), l = await lying('gold_ingot'); return [a + h + l, `${a}/${l}/${h}`] },
  nether: async () => { const a = await count('tag=walks'), b = await count('tag=walks,distance=0..', 'the_nether'); return [b || a, String(a)] },
  horse: async () => { const n = await count('type=horse'); return [n, String((await say('data get entity @e[type=horse,limit=1] Pos')).split('[')[1])] }
}
/** Counts while the game stands still; after a start until all are there, five seconds at most. */
async function look (w) { let r; for (let k = 0; k < 10; k++) { await say('tick freeze'); r = await now[w](); await say('tick unfreeze'); if (r[0] === ALL[w]) break; await sleep(500) } return r }
await open(false); await visit(); await say('tp Rita 0.5 -56 20.5'); await sleep(500)
await say('execute in minecraft:the_nether run forceload add 0 0'); await say('forceload add -16 0 0 0'); await sleep(1500)
await say('gamerule random_tick_speed 0')
for (let z = 1; z < 9; z++) { await say(`setblock -1 -60 ${z} hopper[facing=east]`); await say(`setblock 0 -60 ${z} hopper[facing=west]{Items:[{Slot:0b,id:"minecraft:diamond",count:7}]}`) }
await say('setblock 4 -58 12 chest{Items:[{Slot:0b,id:"minecraft:emerald",count:64}]}'); await say('setblock -4 -61 12 chest'); await say('setblock -4 -60 12 hopper[facing=down]')
await say('summon hopper_minecart 4.5 -59 12.5 {NoGravity:1b}')
await say('setblock -1 -60 10 hopper[facing=down]'); await say('setblock 0 -59 10 dropper[facing=west]{Items:[{Slot:0b,id:"minecraft:gold_ingot",count:64}]}')
for (let k = 0; k < 4; k++) await say(`summon armor_stand ${2 + k}.5 -60 14.5 {NoGravity:1b,Tags:["walks"]}`)
await say('summon horse 3.5 -60 8.5 {NoAI:1b,Tame:1b,Tags:["mine"]}'); await sleep(300)

const end = Date.now() + seconds * 1000, seen = { kills: 0, finished: 0 }, hit = {}, wrong = []
for (const w of ways) { const [n] = await look(w); hit[w] = 0; if (n !== ALL[w]) { console.log('FAILED: at the start', w, n); await s.stop('SIGKILL').catch(() => {}); process.exit(1) } }
while (Date.now() < end && !wrong.length) {
  // All stands still and is filled anew, then is saved.
  await say('fill -1 -59 1 0 -59 8 redstone_block'); await say('setblock 1 -59 10 air'); await say('tp @e[type=hopper_minecart] -7.5 -50 12.5'); await sleep(600)
  if (ways.includes('cart')) { await say('data merge entity @e[type=hopper_minecart,limit=1] {Items:[]}'); await say('data merge block -4 -60 12 {Items:[]}'); await say('data merge block -4 -61 12 {Items:[]}'); await say('data merge block 4 -58 12 {Items:[{Slot:0b,id:"minecraft:emerald",count:64}]}') }
  if (ways.includes('dropper')) { await say('kill @e[type=item]'); await say('data merge block -1 -60 10 {Items:[]}'); await say('data merge block 0 -59 10 {Items:[{Slot:0b,id:"minecraft:gold_ingot",count:64}]}') }
  await say('save-all flush'); const was = {}; for (const w of ways) was[w] = (await look(w))[1]
  // The chunk on the right is saved now and rests for ten seconds; the other one is not touched before five of them are over, and is saved then.
  await say('setblock 8 -50 8 stone'); await say('setblock 8 -50 8 air'); await sleep(5000); await say('fill -1 -59 1 0 -59 8 air')
  const until = Date.now() + 500 + crypto.randomInt(7000); let far = false, k = 0
  while (Date.now() < until) {
    k++; far = !far
    if (ways.includes('cart')) await say(`tp @e[type=hopper_minecart] ${far ? '-4.5 -59' : '4.5 -59'} 12.5`.replace('-4.5', '-3.5'))
    if (ways.includes('dropper')) await say(`setblock 1 -59 10 ${far ? 'redstone_block' : 'air'}`)
    if (ways.includes('nether') && k % 3 === 0) await say(k % 2 ? 'execute in minecraft:the_nether run tp @e[tag=walks] 5.5 100 5.5' : 'execute in minecraft:overworld run tp @e[tag=walks] 5.5 -60 14.5')
    if (ways.includes('horse') && k % 5 === 0) await say(k % 2 ? 'ride Rita mount @e[type=horse,limit=1]' : 'ride Rita dismount')
    await sleep(150 + crypto.randomInt(250))
  }
  const kill = s.stop('SIGKILL'); p.close(); await kill; await open(true); await visit(); await sleep(1500)
  if (/unfinished|finished/i.test(s.log)) seen.finished++
  seen.kills++
  for (const w of ways) { const [n, at] = await look(w); if (at !== was[w]) hit[w]++; if (n !== ALL[w]) wrong.push({ kill: seen.kills, way: w, n, all: ALL[w], at }) }
  if (s.refused().length) wrong.push({ refused: s.refused()[0].slice(0, 200) })
}
const good = !wrong.length && ways.every(w => hit[w] > 0)
console.log(JSON.stringify({ format, ...seen, hit, wrong })); console.log(good ? 'all passed' : 'FAILED'); p.close(); await s.stop('SIGKILL').catch(() => {}); fs.rmSync(s.dir, { recursive: true, force: true }); process.exit(good ? 0 : 1)
