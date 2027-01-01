#!/usr/bin/env node
// kill -9 between two saves, in both formats: what the last save has is back once, and nothing is doubled or lost beyond it.
//   node pkg/bmc/testing/killed.mjs [test ...]
// Each time a player rides, throws pearls and has a chest open, and pistons are on their way.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { sleep } from './server.mjs'
import { runTests, until_ } from './client.mjs'
import { open, enter } from './field.mjs'

const again = async (s, format) => { await s.stop('SIGKILL'); const t = await open(path.basename(s.dir), format, true); assert.ok(!/ERROR|damaged|corrupt/i.test(t.log), t.log); return t }

/** The scene: a donkey with a chest that Rita rides, a pig in a boat, a chest, and a piston before a gold block. */
async function scene (name, format) {
  const s = await open(name, format)
  await s.all([['forceload add -16 -16 40 16', /./], ['gamerule spawn_mobs false', /./], ['setblock 2 -60 1 chest', /Changed/],
    ['data merge block 2 -60 1 {Items:[{Slot:0b,id:"minecraft:diamond",count:20}]}', /Modified/],
    ['setblock 10 -60 8 sticky_piston[facing=east]', /Changed/], ['setblock 11 -60 8 gold_block', /Changed/],
    ['summon oak_boat 6.5 -60 -6.5 {Tags:["boat"],Passengers:[{id:"minecraft:pig",Tags:["pig"],NoAI:1b}]}', /Summoned/]])
  const p = await enter(s, 'Rita')
  await s.all([['tp Rita 0.5 -60 0.5', /./], ['give Rita ender_pearl 4', /Gave/]])
  await sleep(300)
  return { s, p }
}
/** A pearl of the player's own that stays in the air. */
async function pearl (s, p) {
  await p.hold('ender_pearl'); await p.lookAt({ x: p.at.x + 1, y: p.at.y + 40, z: p.at.z }); await p.useItem()
  await until_(async () => await s.count('@e[type=ender_pearl,tag=!held]') === 1, 3000, 'the pearl')
  await s.all([['data merge entity @e[type=ender_pearl,tag=!held,limit=1] {NoGravity:1b,Motion:[0.0,0.0,0.0],Tags:["held"]}', /Modified/]])
}
async function mount (s) {
  await s.all([['summon donkey 0.5 -60 3.5 {Tame:1b,ChestedHorse:1b,NoAI:1b,Tags:["donkey"],Items:[{Slot:0b,id:"minecraft:emerald",count:5}]}', /Summoned/], ['ride Rita mount @e[tag=donkey,limit=1]', /./]])
  assert.match(await s.say('execute as Rita on vehicle if entity @s[tag=donkey]'), /passed/i)
}

/** Riding, pearls and pistons, killed right after a save or, with `later`, with more happening since. */
async function riding (format, later = false) {
  let { s, p } = await scene(`killed-riding${later ? '-later' : ''}-${format ?? 'vanilla'}`, format)
  await pearl(s, p); await mount(s)
  // The game stands still while the piston is on its way.
  await s.all([['tick freeze', /./], ['setblock 9 -60 8 redstone_block', /Changed/]])
  await until_(async () => { if (/passed/.test(await s.say('execute if block 12 -60 8 moving_piston'))) return true; await s.say('tick step 1'); await sleep(120) }, 4000, 'the moving block')
  await s.all([['save-all flush', /Saved/], ['execute if block 12 -60 8 moving_piston', /passed/]])
  // What only the time after the save knows.
  if (later) await s.all([['tick unfreeze', /./], ['ride Rita dismount', /./], ['tp @e[tag=donkey] 30.5 -60 3.5', /./], ['tp @e[tag=boat] 34.5 -60 -6.5', /./], ['kill @e[type=ender_pearl]', /./], ['setblock 9 -60 8 air', /Changed/]])
  if (later) await sleep(700)
  s = await again(s, format)
  // With `later` the donkey may be in its chunk, saved since, and still in the file of Rita, who rode it before: one comes.
  if (later) s.mayRefuse = /already exists: Donkey\[/
  if (!later) assert.equal(await s.count('@e[tag=donkey]'), 0, 'the donkey is there without its rider')
  // Vanilla has the pearl in its chunk (Entity.shouldBeSaved) and in its thrower's file, and ServerPlayer.loadAndSpawnEnderPearl
  // brings it only when ServerLevel.addWithUUID finds none with its UUID. So it may be there already, but never twice.
  assert.ok(await s.count('@e[type=ender_pearl]') <= 1, 'two pearls')
  p = await enter(s, 'Rita'); await sleep(600)
  // With `later` what belongs to Rita may have been saved by itself since, with the donkey they left: then they know of the pearl's end, too.
  const rides = /passed/i.test(await s.say('execute as Rita on vehicle if entity @s[tag=donkey]')), pearls = rides ? 1 : 0
  for (const [what, n] of [['@e[tag=donkey]', 1], ['@e[type=ender_pearl]', pearls], ['@e[tag=boat]', 1], ['@e[tag=pig]', 1]]) assert.equal(await s.count(what), n, `${what}, ${rides ? 'as saved' : 'saved since'}`)
  if (!rides) await s.all([['execute if entity @e[tag=donkey,x=30,y=-61,z=3,dx=1,dy=3,dz=1]', /passed/i]])
  await s.all([['execute as @e[tag=pig] on vehicle if entity @s[tag=boat]', /passed/i], ['data get entity @e[tag=donkey,limit=1] Items', /emerald.*count: 5|count: 5.*emerald/s]])
  // With `later` the piston may have been drawn back, too.
  assert.ok(rides || later, 'Rita does not ride the donkey')
  if (!later) await s.all([['execute if block 12 -60 8 gold_block', /passed/], ['execute if block 10 -60 8 sticky_piston[extended=true]', /passed/]])
  assert.equal(await s.row('gold_block', 8, 16, -60, 8), 1, 'gold blocks'); assert.equal(await s.has('Rita', 'ender_pearl'), 3)
  // Everything once more after a clean stop: nothing may have been left in two places on the disk.
  if (!rides) await s.say('ride Rita mount @e[tag=donkey,limit=1]')
  await p.leave(); assert.equal((await s.stop()).code, 0)
  s = await open(path.basename(s.dir), format, true)
  assert.equal(await s.count('@e[tag=donkey]'), 0); p = await enter(s, 'Rita'); await sleep(600)
  for (const [what, n] of [['@e[tag=donkey]', 1], ['@e[type=ender_pearl]', pearls], ['@e[tag=boat]', 1], ['@e[tag=pig]', 1]]) assert.equal(await s.count(what), n, what + ' after a stop')
  await p.leave(); assert.equal((await s.stop()).code, 0)
}

/** A chest that is open while the world is saved and when the server dies: both sides are as they were in that save. */
async function chest (format) {
  let { s, p } = await scene(`killed-chest-${format ?? 'vanilla'}`, format)
  await p.open({ x: 2, y: -60, z: 1 }, 'generic_9x3'); await p.inSlot(0, 'diamond', 20)
  await p.click(0, 1); await p.click(p.slotOf(20)); await p.has('diamond', 10)
  await s.all([['save-all flush', /Saved/]])
  s = await again(s, format); p = await enter(s, 'Rita')
  assert.deepEqual([await s.items('2 -60 1'), await s.has('Rita', 'diamond')], [10, 10])
  await p.leave(); assert.equal((await s.stop()).code, 0)
}
const CHEST = { x: 2, y: -60, z: 1 }
/** Ten diamonds in the chest and ten on Rita, saved so, and the chest open. */
async function halves (name, format) {
  const { s, p } = await scene(name, format)
  await p.open(CHEST, 'generic_9x3'); await p.inSlot(0, 'diamond', 20)
  await p.click(0, 1); await p.click(p.slotOf(20)); await p.has('diamond', 10); await s.all([['save-all flush', /Saved/]])
  return { s, p }
}
/** The same after a kill: what `moved` did in between is on both sides or on none. */
async function rounds (name, format, moved) {
  let { s, p } = await halves(name, format)
  const wrong = []
  for (const wait of [1500, 300, 700]) {
    await moved(s, p); await sleep(wait)
    s = await again(s, format); p = await enter(s, 'Rita')
    // Things on the ground count too.
    const now = [await s.items('2 -60 1'), await s.has('Rita', 'diamond'), await s.lying()]
    if (now[0] + now[1] + now[2] !== 20) wrong.push(`killed after ${wait} ms: chest ${now[0]}, player ${now[1]}, ground ${now[2]}`)
    await s.say('kill @e[type=item]')
    // As before, for the next round; the chunk may rest ten seconds after its last save.
    await s.say('item replace block 2 -60 1 container.0 with diamond 10'); await s.say('clear Rita diamond'); await s.say('item replace entity Rita container.20 with diamond 10')
    await s.all([['save-all flush', /Saved/]]); await p.open(CHEST, 'generic_9x3'); await p.inSlot(0, 'diamond', 10); await p.has('diamond', 10)
  }
  assert.deepEqual(wrong, [])
  await p.leave(); assert.equal((await s.stop()).code, 0)
}
const taken = (s, p) => p.shift(0).then(() => p.has('diamond', 20))
const put = (s, p) => p.shift(p.slotOf(20)).then(() => p.has('diamond', 0))
/** On the cursor, neither here nor there. */
const lifted = (s, p) => p.click(0)
/** The chest's chunk has just been saved, and is not again for ten seconds. */
const rest = async s => { for (const b of ['stone', 'dirt']) await s.say('setblock 5 -58 5 ' + b); await sleep(300) }
const leaving = act => async (s, p) => { await rest(s); await act(s, p); p.close() }
/** Dropped, and rolled into the next chunk before anything is saved there. */
async function thrown (s, p) {
  await p.click(p.slotOf(20)); await p.click(-999); await p.has('diamond', 0)
  await s.all([['tp @e[type=item,limit=1] 20.5 -60 1.5', /./], ['setblock 20 -58 5 stone', /./], ['setblock 20 -58 5 dirt', /Changed/]])
}
/** From one chest into another whose chunk was saved a moment ago. */
async function across (format) {
  let { s, p } = await halves(`killed-across-${format ?? 'vanilla'}`, format)
  await s.all([['setblock -2 -60 1 chest', /Changed/]]); await sleep(600)
  await p.shift(0); await p.has('diamond', 20); await p.shut()
  await p.open({ x: -2, y: -60, z: 1 }, 'generic_9x3'); await p.shift(p.slotOf(20)); await sleep(1500)
  s = await again(s, format); p = await enter(s, 'Rita')
  const now = [await s.items('2 -60 1'), await s.items('-2 -60 1'), await s.has('Rita', 'diamond')]
  assert.equal(now[0] + now[1] + now[2], 20, `chests ${now[0]} and ${now[1]}, player ${now[2]}`)
  await p.leave(); assert.equal((await s.stop()).code, 0)
}
/** Rita takes out, Tom puts in, Rita leaves. */
async function shared (format) {
  let { s, p } = await halves(`killed-shared-${format ?? 'vanilla'}`, format)
  let q = await enter(s, 'Tom'); await s.all([['tp Tom 1.5 -60 3.5', /./], ['give Tom emerald 7', /Gave/], ['save-all flush', /Saved/]])
  await rest(s); await q.open(CHEST, 'generic_9x3'); await p.shift(0); await p.has('diamond', 20)
  await q.shift(q.slotOf(q.cells.findIndex(c => c?.name === 'emerald'))); p.close(); await sleep(400)
  s = await again(s, format); p = await enter(s, 'Rita'); q = await enter(s, 'Tom')
  const n = async item => await s.has('Rita', item) + await s.has('Tom', item)
  const inside = await s.say('data get block 2 -60 1 Items'); const there = item => Number(new RegExp(`${item}"[^}]*count: (\\d+)|count: (\\d+)[^}]*${item}"`).exec(inside)?.slice(1).find(Boolean) ?? 0)
  assert.deepEqual([there('diamond') + await n('diamond'), there('emerald') + await n('emerald')], [20, 7], inside)
  await p.leave(); await q.leave(); assert.equal((await s.stop()).code, 0)
}

/** Killed at any moment, with `save-all` going on: things wander between chunks and between chest and player. */
async function anytime (format) {
  let { s, p } = await scene(`killed-anytime-${format ?? 'vanilla'}`, format)
  await mount(s); await s.all([['save-all flush', /Saved/]])
  const wrong = [], parted = []
  for (let round = 0; round < 8; round++) {
    await p.open({ x: 2, y: -60, z: 1 }, 'generic_9x3').catch(() => {})
    for (let i = 0; i < 4; i++) {
      const x = [30.5, 0.5][i % 2]
      await Promise.all([s.say(`tp @e[tag=boat] ${x + 4} -60 -6.5`), s.say(i % 2 ? 'item replace block 2 -60 1 container.0 with diamond 20' : 'item replace block 2 -60 1 container.0 with air'), s.say(i % 2 ? 'clear Rita diamond' : 'give Rita diamond 20')])
      await s.say(i === 2 ? 'save-all flush' : 'save-all')
    }
    // The last two rounds end with everything on the disk; the others are killed while save-all still writes, player files and
    // chunks by different threads, as in vanilla: there the diamonds may be parted, and it is said how often. Nothing else may.
    const whole = round >= 6
    if (whole) assert.match(await s.say('save-all flush'), /Saved the game/, 'the answer to save-all flush'); else await sleep(23 * round)
    s = await again(s, format); p = await enter(s, 'Rita'); await sleep(500)
    const now = [await s.count('@e[tag=donkey]'), await s.count('@e[tag=boat]'), await s.count('@e[tag=pig]'), await s.items('2 -60 1') + await s.has('Rita', 'diamond')]
    if (now.slice(0, 3).join() !== '1,1,1' || (whole && now[3] !== 20) || ![0, 20, 40].includes(now[3])) wrong.push(`round ${round}: donkeys, boats, pigs, diamonds ${now.join()}`)
    if (now[3] !== 20) parted.push(`${23 * round} ms: ${now[3]}`)
    // As it was, for the next round.
    await s.say('clear Rita diamond'); await s.say('item replace block 2 -60 1 container.0 with diamond 20')
  }
  console.log(`killed while save-all wrote: player and chest parted ${parted.length} of 6 times ${parted.join(', ')}`)
  assert.deepEqual(wrong, [])
  await p.leave(); assert.equal((await s.stop()).code, 0)
}

/** Block entities that work by themselves until the autosave has run by itself: no save-all, and nobody on the server. */
async function tiles (format) {
  let s = await open(`killed-tiles-${format ?? 'vanilla'}`, format)
  // Each in a chunk of its own, so that nothing else has its chunk saved.
  const B = {
    furnace: 'furnace{Items:[{Slot:0b,id:"minecraft:raw_iron",count:1},{Slot:1b,id:"minecraft:oak_planks",count:1}]}',
    brewing: 'brewing_stand{Items:[{Slot:0b,id:"minecraft:potion",count:1,components:{"minecraft:potion_contents":"minecraft:water"}},{Slot:3b,id:"minecraft:nether_wart",count:1},{Slot:4b,id:"minecraft:blaze_powder",count:1}]}',
    campfire: 'campfire{Items:[{Slot:0b,id:"minecraft:beef",count:1}],CookingTimes:[I;0,0,0,0],CookingTotalTimes:[I;100,0,0,0]}',
    hopper: 'hopper[facing=down]{Items:[{Slot:0b,id:"minecraft:stone",count:3}]}', filled: 'hopper[facing=down]', jukebox: 'jukebox',
    dropper: 'dropper[facing=up]{Items:[{Slot:0b,id:"minecraft:stone",count:3}]}', crafter: 'crafter[orientation=up_north]{Items:[{Slot:0b,id:"minecraft:oak_log",count:2}]}',
    command: 'command_block{Command:"time query gametime"}', shelf: 'chiseled_bookshelf', pot: 'decorated_pot'
  }
  const names = Object.keys(B), at = n => `${names.indexOf(n) % 4 * 16 + 5} -60 ${Math.floor(names.indexOf(n) / 4) * 16 + 5}`
  const beside = (n, y = -60) => { const [x, , z] = at(n).split(' ').map(Number); return y === -60 ? `${x + 1} -60 ${z}` : `${x} ${y} ${z}` }
  const look = async () => { const all = {}; for (const n of names) all[n] = (await s.say(`data get block ${at(n)}`)).replace(/^.*has the following block data: /s, '').trim(); return all }
  await s.all([['forceload add 0 0 63 47', /./], ['tick freeze', /./], [`setblock ${beside('hopper', -61)} barrel`, /Changed/], ...names.map(n => [`setblock ${at(n)} ${B[n]}`, /Changed/]), ['save-all flush', /Saved/]])
  const before = await look()
  // From here on nothing is saved until the autosave.
  await s.all([['save-off', /./], ['tick unfreeze', /./], ...['dropper', 'crafter', 'command'].map(n => [`setblock ${beside(n)} redstone_block`, /Changed/]),
    [`item replace block ${at('filled')} container.0 with stone 7`, /Replaced/], [`item replace block ${at('jukebox')} container.0 with music_disc_cat`, /Replaced/],
    [`item replace block ${at('shelf')} container.2 with book`, /Replaced/], [`item replace block ${at('pot')} container.0 with stick 3`, /Replaced/], ['tick rate 100', /./]])
  await until_(async () => /minecraft:awkward/.test(await s.say(`data get block ${at('brewing')}`)), 30000, 'the potion')
  await s.all([['tick freeze', /./], ['save-on', /./]])
  const after = await look()
  assert.deepEqual(names.filter(n => before[n] === after[n]), [], 'nothing happened to these')
  // The autosave comes after 300 seconds of ticks: at one tick a second 300 of them, which then go by quickly.
  await s.all([['tick rate 1', /./], ['tick rate 100', /./]]); await sleep(5000)
  s = await again(s, format)
  await s.say('tick freeze'); const kept = await look()
  // It ran for some ticks before it was frozen.
  const still = t => t.replace(/(ticks_since_song_started|TransferCooldown): -?\d+L?/g, '$1')
  assert.deepEqual(names.filter(n => still(kept[n]) !== still(after[n])).map(n => `${n}: ${after[n]} | ${kept[n]}`), [])
  assert.match(kept.jukebox, /ticks_since_song_started/, 'the song goes on')
  assert.equal((await s.stop()).code, 0)
}

const tests = {}
for (const format of [undefined, 'compact']) for (const f of [riding, chest, anytime, tiles]) tests[f.name + (format ? '_compact' : '')] = () => f(format)
for (const format of [undefined, 'compact']) tests['riding_later' + (format ? '_compact' : '')] = () => riding(format, true)
const moves = { taken, put, lifted, thrown, taken_and_left: leaving(taken), put_and_left: leaving(put) }
for (const format of [undefined, 'compact']) {
  const more = format ? '_compact' : ''
  for (const [name, act] of Object.entries(moves)) tests[name + more] = () => rounds(`killed-${name}${more}`, format, act)
  tests['across' + more] = () => across(format); tests['shared' + more] = () => shared(format)
}
await runTests(tests, { limit: 60000 })
