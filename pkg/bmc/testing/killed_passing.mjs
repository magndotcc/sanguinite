#!/usr/bin/env node
// Whether a kill loses or doubles what passes from one saved place to another by itself: node pkg/bmc/testing/killed_passing.mjs [seconds] [format] [ways] [least] [away]
// Over the border at x = 0, which is one of region files too: hoppers hand diamonds on into barrels, a hopper cart takes emeralds out of a
// chest and is moved to a hopper, droppers throw gold into a hopper, armour stands go to the nether or back, a player gets on or off a
// horse. The two sides are saved five seconds apart at first. Then something passes, until a file of theirs is written: the server dies a
// moment after that, between the writes of one save: `near` goes to where about two kills in three find the new state. After the next start every kind must be there as often as ever, and nobody
// may have been refused. `hit` counts the kills after which the world was newer than the last `save-all flush`, for each way: fewer than
// `least` show nothing about it, and the run fails. Each way changes its mark with a save that is whole, too. `finished`: starts that had to
// finish a save which the kill had cut in two. With `away` as the sixth argument the player jumps away as soon as something has passed, so
// that the chunks leave the world, some in each tick, and the server dies meanwhile: a row in each of 256 chunks is changed before, and
// `midway` counts the kills that found a part of those saved. Fewer than `least` of them fail the run as well. Other ways, for which they have to be named, are in passing_ways.mjs.
import assert from 'assert/strict'
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import { Player } from '../../../tools/bot/play/player.mjs'
import { Server, freePort, sleep } from './server.mjs'
import { until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { more, pack } from './passing_ways.mjs'

const [seconds, format] = [Number(process.argv[2] || 120), process.argv[3] || 'vanilla'], ways = (process.argv[4] || 'hoppers,cart,dropper,nether,horse').split(','), least = Number(process.argv[5] || 1), away = process.argv[6] === 'away'
let s, say, p
async function open (keep) {
  s ??= new Server('passing-' + format + '-' + process.pid); const port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'difficulty': 'peaceful', 'spawn-protection': '0', 'chunk-format': format, ...(away ? { 'view-distance': '12' } : {}) } })
  const r = new Rcon(port); await r.ask(1, 3, 'pw'); let n = 9
  say = async l => { const id = ++n; r.got.length = 0; r.s.write(Rcon.packet(id, 2, l)); await until_(() => r.closed || r.got.some(g => g.id === id), 30000, 'an RCON answer to ' + l); assert.ok(!r.closed, 'RCON closed at ' + l); return r.got.filter(g => g.id === id).map(g => g.text).join('') }
}
async function visit () { p = new Player({ host: '127.0.0.1', port: s.port, name: 'Rita', ...(away ? { viewDistance: 12 } : {}) }); if (ways.includes('horse')) p.settle = () => sleep(500); /* Who rides never stands. */ await p.join(); await say('gamemode creative Rita'); await sleep(700) }
const sum = (text, item) => [...text.matchAll(/\{[^{}]*\}/g)].filter(m => m[0].includes(item)).reduce((n, m) => n + Number(/count: (\d+)/.exec(m[0])?.[1] ?? 1), 0)
const block = async (x, z, item, y = -60) => sum(await say(`data get block ${x} ${y} ${z} Items`), item)
const count = async (sel, dim = 'overworld') => Number(/Count: (\d+)/.exec(await say(`execute in minecraft:${dim} if entity @e[${sel}]`))?.[1] ?? 0)
/** Item entities of a kind, one after the other. */
async function lying (item) { let n = 0; await say('tag @e[type=item] remove seen'); for (let k = 0; k < 70; k++) { const t = await say('data get entity @e[type=item,tag=!seen,limit=1] Item'); if (!t.includes('{')) break; n += sum(t, item); await say('tag @e[type=item,tag=!seen,limit=1] add seen') } return n }

const FIVE = [0, 1, 2, 3, 4].map(n => `{Slot:${n}b,id:"minecraft:emerald",count:64}`).join(',')
const ALL = { hoppers: 8 * 64, cart: 320, dropper: 64, nether: 4, horse: 1 }
const now = {
  hoppers: async () => { let n = 0, at = 0; for (let z = 1; z < 9; z++) { const a = await block(0, z, 'diamond'); n += a + await block(-1, z, 'diamond') + await block(-1, z, 'diamond', -61); at += a } return [n, String(at)] },
  cart: async () => { const a = await block(4, 12, 'emerald', -58), c = sum(await say('data get entity @e[type=hopper_minecart,limit=1] Items'), 'emerald'), h = await block(-4, 12, 'emerald', -60), d = await block(-4, 12, 'emerald', -61); return [a + c + h + d, `${a}/${c}/${h + d}`] },
  dropper: async () => { const a = await block(0, 10, 'gold_ingot', -59), h = await block(-1, 10, 'gold_ingot', -60), l = await lying('gold_ingot'); return [a + h + l, `${a}/${l}/${h}`] },
  // Without a distance `@e` means all levels.
  nether: async () => { const a = await count('tag=walks,distance=0..'), b = await count('tag=walks,distance=0..', 'the_nether'); return [a + b, String(a)] },
  horse: async () => [await count('type=horse,tag=mine'), /passed/i.test(await say('execute as @e[type=horse,tag=mine] on passengers if entity @s')) ? 'ridden' : 'free']
}
const MORE = more({ say: l => say(l), sum, block, count, lying, p: () => p })
for (const w of ways) if (MORE[w]) { ALL[w] = MORE[w].all; now[w] = MORE[w].now }
/** Counts while the game stands still; after a start until all are there, five seconds at most. */
async function look (w) { let r; for (let k = 0; k < 10; k++) { await say('tick freeze'); r = await now[w](); await say('tick unfreeze'); if (r[0] === ALL[w]) break; await sleep(500) } return r }
await open(false); await visit(); await say('tp Rita 0.5 -56 20.5'); await sleep(500)
await say('execute in minecraft:the_nether run forceload add 0 0'); await say('forceload add -16 0 0 0'); await sleep(1500)
// Wild horses would be counted, and others push things about.
await say('gamerule random_tick_speed 0'); await say('gamerule spawn_mobs false')
for (let z = 1; z < 9; z++) { await say(`setblock -1 -61 ${z} barrel`); await say(`setblock -1 -60 ${z} hopper[facing=down]`); await say(`setblock 0 -60 ${z} hopper[facing=west]{Items:[{Slot:0b,id:"minecraft:diamond",count:64}]}`) }
await say(`setblock 4 -58 12 chest{Items:[${FIVE}]}`); await say('setblock -4 -61 12 chest'); await say('setblock -4 -60 12 hopper[facing=down]')
await say('summon hopper_minecart 4.5 -59 12.5 {NoGravity:1b}')
await say('setblock -1 -60 10 hopper[facing=down]'); await say('setblock 0 -59 10 dropper[facing=west]{Items:[{Slot:0b,id:"minecraft:gold_ingot",count:64}]}')
for (let k = 0; k < 4; k++) await say(`summon armor_stand ${2 + k}.5 -60 14.5 {NoGravity:1b,Tags:["walks"]}`)
await say('summon horse 3.5 -60 8.5 {NoAI:1b,Tame:1b,Tags:["mine"]}'); await sleep(300)

if (ways.some(w => MORE[w])) { pack(path.join(s.dir, 'world')); await say('reload'); await sleep(1500) }
for (const w of ways) if (MORE[w]) { await MORE[w].setup(); await MORE[w].reset() }

/** When each file was written last that something of these ways is saved in. */
/** One row of blocks through each of 16 by 16 chunks. Gives how many chunks had `old` in it. */
const rows = async (to, old) => { let n = 0; for (let z = -8; z < 8; z++) { const t = await say(`fill -128 -40 ${z * 16 + 8} 127 -40 ${z * 16 + 8} ${to}${old ? ' replace ' + old : ''}`); n += Number(/filled (\d+)/.exec(t)?.[1] ?? 0) } return n / 16 }
/** All the chunks around are held, or only as long as somebody is near. */
const held = on => say(`forceload ${on ? 'add' : 'remove'} -128 -128 127 127`)
const world = () => path.join(s.dir, 'world'), level = d => path.join(world(), 'dimensions/minecraft', d), ext = format === 'compact' ? 'mcs' : 'mca'
const FILES = () => [...['r.0.0', 'r.-1.0'].flatMap(r => [path.join(level('overworld'), 'region', `${r}.${ext}`), path.join(level('overworld'), 'entities', `${r}.mca`)]), ...(ways.includes('nether') ? [path.join(level('the_nether'), 'entities/r.0.0.mca')] : []), ...(ways.some(w => ['horse', 'pay', 'trade', 'lead', 'pearl'].includes(w)) ? [path.join(world(), 'players/data')] : [])]
const written = () => FILES().map(f => { try { return fs.statSync(f).mtimeMs } catch { return 0 } }).join()
if (away) { await held(true); await sleep(3000) }
const end = Date.now() + seconds * 1000, seen = { kills: 0, finished: 0, quiet: 0, ...(away ? { midway: 0 } : {}) }, hit = {}, wrong = []
let near = away ? 300 : 150 // Milliseconds after a file of theirs was touched: goes to where the save becomes valid. At first it is only laid ready beside the old one.
for (const w of ways) { const [n] = await look(w); hit[w] = 0; if (n !== ALL[w]) { console.log('FAILED: at the start', w, n); await s.stop('SIGKILL').catch(() => {}); process.exit(1) } }
while ((Date.now() < end || (ways.some(w => hit[w] < least) || seen.midway < least) && Date.now() < end + seconds * 1000) && !wrong.length) {
  // All stands still and is filled anew, then is saved.
  await say('fill -1 -59 1 0 -59 8 redstone_block'); await say('setblock 1 -59 10 air'); await say('tp @e[type=hopper_minecart] -7.5 -50 12.5'); await sleep(600)
  if (ways.includes('hoppers')) for (let z = 1; z < 9; z++) { await say(`data merge block -1 -61 ${z} {Items:[]}`); await say(`data merge block -1 -60 ${z} {Items:[]}`); await say(`data merge block 0 -60 ${z} {Items:[{Slot:0b,id:"minecraft:diamond",count:64}]}`) }
  if (ways.includes('cart')) { await say('data merge entity @e[type=hopper_minecart,limit=1] {Items:[]}'); await say('data merge block -4 -60 12 {Items:[]}'); await say('data merge block -4 -61 12 {Items:[]}'); await say(`data merge block 4 -58 12 {Items:[${FIVE}]}`) }
  if (ways.includes('dropper')) { await say('kill @e[type=item]'); await say('data merge block -1 -60 10 {Items:[]}'); await say('data merge block 0 -59 10 {Items:[{Slot:0b,id:"minecraft:gold_ingot",count:64}]}') }
  for (const w of ways) if (MORE[w]) await MORE[w].reset()
  if (away) assert.equal(await rows('air') >= 0 && await rows('stone'), 256)
  await say('save-all flush'); const was = {}; for (const w of ways) was[w] = (await look(w))[1]
  // The chunk on the right is saved now and rests for ten seconds; the other one is not touched before five of them are over, and is saved then.
  await say('setblock 8 -50 8 stone'); await say('setblock 8 -50 8 air'); 
  // All the others get one save by themselves as well, and rest then: what is changed next is saved when they leave.
  if (away) { await rows('andesite', 'stone'); await sleep(1500) } else await sleep(5000)
  await say('fill -1 -59 1 0 -59 8 air')
  const since = Date.now(), turn = since + 1000 + crypto.randomInt(away ? 500 : 2500); let far = false, done = false, over = false, last
  // Looks for the write beside the commands, or it would be over before the answer to one.
  const dies = away ? null : (async () => {
    while (Date.now() < turn + 600) await sleep(5)
    last = written(); while (written() === last && Date.now() < since + 25000) await sleep(1)
    if (written() === last) seen.quiet++
    await sleep(Math.max(0, near + crypto.randomInt(-60, 61))); over = true; await s.stop('SIGKILL')
  })()
  try {
    while (!over && !(away && done)) {
      far = !far
      if (ways.includes('cart')) await say(`tp @e[type=hopper_minecart] ${far ? '-3.5 -59' : '4.5 -59'} 12.5`)
      if (ways.includes('dropper')) await say(`setblock 1 -59 10 ${far ? 'redstone_block' : 'air'}`)
      if (!done && Date.now() > turn) {
        done = true; if (away) await rows('dirt')
        if (ways.includes('nether')) await say(was.nether === '0' ? 'execute in minecraft:overworld run tp @e[tag=walks] 5.5 -60 14.5' : 'execute in minecraft:the_nether run tp @e[tag=walks] 5.5 100 5.5')
        for (const w of ways) if (MORE[w]) await MORE[w].pass()
        if (ways.includes('horse')) await say(was.horse === 'free' ? 'ride Rita mount @e[type=horse,tag=mine,limit=1]' : 'ride Rita dismount')
      }
      if (!away || !done) await sleep(150 + crypto.randomInt(250))
    }
    if (away) {
      await held(false); await say('tp Rita 6000.5 -50 6000.5')
      await sleep(Math.max(0, near + crypto.randomInt(-60, 61))); over = true; await s.stop('SIGKILL')
    }
  } catch (e) { if (!over) throw e }
  await dies; p.close(); await open(true); await visit()
  if (away) { await held(true); await say('tp Rita 0.5 -56 20.5'); await sleep(1500) }
  await sleep(1500)
  if (/unfinished|finished/i.test(s.log)) seen.finished++
  seen.kills++
  let newer = false
  for (const w of ways) { const [n, at] = await look(w); if (at !== was[w]) { hit[w]++; newer = true } if (n !== ALL[w]) wrong.push({ kill: seen.kills, way: w, n, all: ALL[w], was: was[w], at }) }
  if (away) { const n = await rows('air', 'dirt'), old = await rows('air', '#base_stone_overworld'); if (n + old !== 256) wrong.push({ rows: [n, old] }); if (n > 0 && n < 256) seen.midway++; (seen.parts ??= []).push(n); near = Math.min(2000, Math.max(0, near + (newer ? -40 : 40))) } else near = newer ? Math.max(0, near - 25) : Math.min(1000, near + 50)
  if (s.refused().length) wrong.push({ refused: s.refused()[0].slice(0, 200) })
}
const good = !wrong.length && ways.every(w => hit[w] >= least) && !(seen.midway < least)
console.log(JSON.stringify({ format, ...seen, near, hit, wrong })); console.log(good ? 'all passed' : 'FAILED'); p.close(); await s.stop('SIGKILL').catch(() => {}); fs.rmSync(s.dir, { recursive: true, force: true }); process.exit(good ? 0 : 1)
