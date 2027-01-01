// A trap on purpose in a running server (BMC_TEST_TRAP): it must save what is whole, write a crash report, end with 1, and
// the world must be as it was then. What was lent out when it trapped must be as in the save before, never empty.
//   node pkg/bmc/testing/crash.mjs [NAME ...]
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

/** Ticks until the trap: everything is changed by then. */
const AFTER = 160

async function open (name, { trap, again, keep, format, after = AFTER } = {}) {
  const s = new Server(name)
  const port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, env: trap ? { BMC_TEST_TRAP: [trap, after, again].filter(Boolean).join(':') } : {}, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', ...(format ? { 'chunk-format': format } : {}) } })
  const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
  let n = 10
  s.say = async line => (await r.ask(++n, 2, line)).text
  return s
}
const all = async (s, list) => { for (const [line, want] of list) { const got = (await s.say(line)).trim(); assert.match(got, want, `${line}: ${got}`) } }
const enter = async s => { const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b)); await until_(() => b.packets.some(p => p.name === 'player_position'), 9000, 'a place'); return b }

/** `kind` traps; `old`: what must be as in the last save instead of as it was at the trap. */
async function crash (kind, format, old = []) {
  const name = `crash-${kind}-${format ?? 'vanilla'}`
  const s = await open(name, { trap: kind, format })
  const b = await enter(s)
  await all(s, [
    // Near the spawner, which works only within 16 blocks of a player, and safe from the slimes of a flat world.
    ['tp Rita 4.5 -60 1.5', /Teleported/], ['effect give Rita resistance infinite 4', /Applied/],
    ['forceload add 0 0', /./], ['setblock 1 -50 1 gold_block', /Changed/], ['setblock 2 -50 1 chest', /Changed/],
    ['data merge block 2 -50 1 {Items:[{Slot:3b,id:"minecraft:diamond",count:7}]}', /Modified/],
    ['setblock 5 -50 1 furnace', /Changed/], ['setblock 8 -50 1 spawner{SpawnData:{entity:{id:"minecraft:pig"}},Delay:1,MinSpawnDelay:1,MaxSpawnDelay:1}', /Changed/], ['summon pig 3.5 -60 3.5 {NoAI:1b,Tags:["first"]}', /Summoned/],
    ['scoreboard objectives add kills dummy', /kills/], ['scoreboard players set Rita kills 42', /42/], ['give Rita diamond 3', /Gave 3/],
    ['save-all flush', /Saved/]
  ])
  await all(s, [
    ['setblock 1 -50 1 diamond_block', /Changed/], ['data merge block 2 -50 1 {Items:[{Slot:3b,id:"minecraft:diamond",count:9}]}', /Modified/],
    ['summon cow 4.5 -60 4.5 {NoAI:1b,Tags:["second"]}', /Summoned/], ['scoreboard players set Rita kills 43', /43/], ['give Rita emerald 5', /Gave 5/]
  ])
  assert.equal(s.code, undefined, 'it trapped before everything was changed')
  // Packets, and frames for the chunk workers.
  const at = Date.now()
  while (s.code === undefined && Date.now() - at < 20000) { if (!b.closed) try { b._send('play', 'punch') } catch {}; if (kind === 'worker') await s.say('tp Rita ~64 ~ ~').catch(() => {}); await sleep(100) }
  assert.equal(s.code, 1, `exit code ${s.code} ${s.signal}: ${s.log.slice(-1500)}`)
  const took = /\[(\d\d):(\d\d):(\d\d)\] \[ERROR\]: Encountered/.exec(s.log); assert.ok(took, 'no word of the trap')
  const dir = path.join(s.dir, 'crash-reports'); const files = fs.readdirSync(dir); assert.equal(files.length, 1)
  const text = fs.readFileSync(path.join(dir, files[0]), 'utf8')
  assert.match(text, /Description: Exception in server tick loop\n\n.*\nblood trap: bounds_check in (?:bmc:)?bmc\.trap_on_purpose.*index 7 out of bounds for len 0\nbacktrace:\n +#0 \S/s)
  if (kind === 'worker') assert.match(text, /Thread: not the tick's/); else assert.match(text, /Dimension: minecraft:overworld\n\tTick: \d+, at /)
  if (kind === 'entity') assert.match(text, /Entity: minecraft:[a-z_]+ at -?[\d.]+, /)
  if (kind === 'packet') assert.match(text, /Player: Rita/)
  if (kind === 'players' || kind === 'engine') assert.match(text, /, at players\n/)
  assert.ok(!text.includes('127.0.0.1'), 'an address in the report')
  const kept = [...s.log.matchAll(/Kept as in the last save: (.*)/g)].map(m => m[1])
  assert.deepEqual(kept, old)
  // Again, as it is.
  const t = await open(name, { keep: true })
  const whole = kind === 'engine' || !old.length
  await all(t, [
    ['execute if block 1 -50 1 diamond_block', /passed/], ['data get block 2 -50 1 Items', /count: 9/], ['scoreboard players get Rita kills', kind === 'engine' ? /42/ : /43/],
    ['execute if entity @e[type=pig,tag=first]', /passed\. Count: 1$/i],
    // `save-all flush` ends the rest of a chunk, so the first change after it is saved in the next tick, with the cow if she
    // was there by then. So she may be in the last save or not, but never twice.
    ['execute if entity @e[type=cow,tag=second]', whole ? /passed\. Count: 1$/i : /failed$|passed\. Count: 1$/i]
  ])
  const c = await enter(t)
  await all(t, [['clear Rita diamond 0', /3/]])
  // Like the cow, the emeralds given after the flush may be in Rita's last save or not. But all five or none, on her, in the
  // chest and on the ground together: another number would be things doubled or lost.
  const numbers = (text, what) => [...text.matchAll(what)].reduce((n, m) => n + Number(m[1]), 0)
  const hers = await t.say('clear Rita emerald 0'); assert.match(hers, /No items|Found \d+/i)
  const emeralds = numbers(hers, /Found (\d+)/gi)
    + numbers(await t.say('data get block 2 -50 1 Items[{id:"minecraft:emerald"}].count'), /: (\d+)/g)
    + numbers(await t.say('execute as @e[type=item] if items entity @s contents emerald run data get entity @s Item.count'), /: (\d+)/g)
  assert.ok(emeralds === 5 || !whole && emeralds === 0, `${emeralds} emeralds: ${hers}`)
  c.close?.(); b.close?.()
  assert.equal((await t.stop()).code, 0)
}

const tests = {}
for (const format of [undefined, 'compact']) {
  const more = format ? '_compact' : ''
  for (const kind of ['tick', 'entity', 'tile', 'mobs', 'players', 'worker']) tests[kind + more] = () => crash(kind, format)
  tests['packet' + more] = () => crash('packet', format, ['player Rita', 'entities of minecraft:overworld'])
}
/** Saving fails as well, at `again`: what is `lost` is as in the save before, the rest as at the trap, and the world opens. */
async function twice (again, lost, blocks, scores) {
  const name = `crash-again-${again}`; const s = await open(name, { trap: 'tick', again })
  await all(s, [['forceload add 0 0', /./], ['setblock 1 -50 1 gold_block', /Changed/], ['scoreboard objectives add kills dummy', /kills/], ['scoreboard players set Rita kills 42', /42/], ['save-all flush', /Saved/]])
  // The pig first: the block may be saved in the next tick, and then its chunk rests.
  await all(s, [['summon pig 3.5 -60 3.5 {NoAI:1b,Tags:["first"]}', /Summoned/], ['setblock 1 -50 1 diamond_block', /Changed/], ['scoreboard players set Rita kills 43', /43/]])
  assert.equal(s.code, undefined, 'it trapped before everything was changed')
  await until_(() => s.code !== undefined, 40000, 'the end'); assert.equal(s.code, 1, s.log.slice(-1500))
  for (const l of lost) assert.ok(s.log.includes(l), `${l} in ${s.log.slice(-1500)}`)
  const t = await open(name, { keep: true })
  // The chunk may have been saved as usual before the trap: without `blocks` either is right.
  await all(t, [[blocks ? `execute if block 1 -50 1 ${blocks}` : 'execute unless block 1 -50 1 air', /passed/], ['scoreboard players get Rita kills', scores]])
  // Entities are saved with the changed blocks of their chunk: where those are as at the trap the pig is there, though the save of all entities failed.
  const fresh = /passed/i.test(await t.say('execute if block 1 -50 1 diamond_block')), pig = /passed/i.test(await t.say('execute if entity @e[type=pig,tag=first]'))
  assert.equal(pig, lost.some(l => /entities|levels/.test(l)) ? fresh : true, `the pig, with the blocks ${fresh ? 'as at the trap' : 'as in the last save'}`)
  assert.equal((await t.stop()).code, 0)
}
const kept = what => 'Kept as in the last save: ' + what
Object.assign(tests, {
  engine: () => crash('engine', undefined, ['scores, boss bars and command storage']),
  again_level: () => twice('level', [kept('a part of the world\'s data')], 'diamond_block', /42|43/),
  // One level cannot be reached: the one after it and the one that trapped are saved all the same.
  async again_visit () {
    const name = 'crash-again-visit'; const s = await open(name, { trap: 'tick', again: 'visit', after: 400 }); // three levels take longer to prepare
    const levels = ['overworld', 'the_nether', 'the_end']
    for (const l of levels) await all(s, [[`execute in ${l} run forceload add 0 0`, /./]])
    // One after another: the answers come back in order.
    for (const l of levels) { let got; for (let k = 0; k < 50 && !/Changed/.test(got); k++) { got = await s.say(`execute in ${l} run setblock 1 70 1 gold_block`); if (!/Changed/.test(got)) await sleep(100) } assert.match(got, /Changed/, l) }
    await all(s, [['save-all flush', /Saved/]]); for (const l of levels) await all(s, [[`execute in ${l} run setblock 1 70 1 diamond_block`, /Changed/]])
    assert.equal(s.code, undefined, 'it trapped before everything was changed'); await until_(() => s.code !== undefined, 40000, 'the end'); assert.equal(s.code, 1)
    assert.deepEqual([...s.log.matchAll(/Kept as in the last save: (.*)/g)].map(m => m[1]), ['minecraft:the_nether'])
    const t = await open(name, { keep: true }); for (const l of ['overworld', 'the_end']) await all(t, [[`execute in ${l} if block 1 70 1 diamond_block`, /passed/]])
    await all(t, [['execute in the_nether unless block 1 70 1 air', /passed/]]); assert.equal((await t.stop()).code, 0)
  },
  again_chunks: () => twice('chunks', [kept('some chunks of minecraft:the_nether'), kept('some chunks of minecraft:overworld')], null, /43/),
  again_entities: () => twice('entities', [kept('some entities of minecraft:overworld')], 'diamond_block', /43/),
  again_hang: () => twice('hang', ['The world was not saved: nothing was written for 10 seconds. As in the last save: the world\'s data, chunks and entities.'], null, /42/),
  // One of the threads that write is lost: the others write everything.
  again_writer: () => twice('writer', ['Saved. Stopping after a crash'], 'diamond_block', /43/),
  async a_report_that_cannot_be_written () {
    const s = await new Server('crash-no-report').start({ files: { 'crash-reports': 'a file, not a folder' }, env: { BMC_TEST_TRAP: 'tick:20' } })
    await until_(() => s.code !== undefined, 20000, 'the end'); assert.equal(s.code, 1)
    assert.match(s.log, /We were unable to save this crash report to disk\./); assert.match(s.log, /Description: Exception in server tick loop/); assert.ok(!s.log.includes('Kept as in the last save'), s.log.slice(-900))
  }
})
runTests(tests, { limit: 60000 })
