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

async function open (name, { trap, keep, format } = {}) {
  const s = new Server(name)
  const port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, env: trap ? { BMC_TEST_TRAP: `${trap}:${AFTER}` } : {}, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', ...(format ? { 'chunk-format': format } : {}) } })
  const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
  let n = 10
  s.say = async line => (await r.ask(++n, 2, line)).text
  return s
}
const all = async (s, list) => { for (const [line, want] of list) assert.match(await s.say(line), want, line) }
const enter = async s => { const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b)); await until_(() => b.packets.some(p => p.name === 'player_position'), 9000, 'a place'); return b }

/** `kind` traps; `old`: what must be as in the last save instead of as it was at the trap. */
async function crash (kind, format, old = []) {
  const name = `crash-${kind}-${format ?? 'vanilla'}`
  const s = await open(name, { trap: kind, format })
  const b = await enter(s)
  await all(s, [
    ['forceload add 0 0', /./], ['setblock 1 -50 1 gold_block', /Changed/], ['setblock 2 -50 1 chest', /Changed/],
    ['data merge block 2 -50 1 {Items:[{Slot:3b,id:"minecraft:diamond",count:7}]}', /Modified/],
    ['setblock 5 -50 1 furnace', /Changed/], ['summon pig 3.5 -60 3.5 {NoAI:1b,Tags:["first"]}', /Summoned/],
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
  assert.match(text, /Description: Exception in server tick loop\n\n.*\nblood trap: bounds_check in bmc\.trap_on_purpose.*index 7 out of bounds for len 0\nbacktrace:\n +#0 0x/s)
  if (kind === 'worker') assert.match(text, /Thread: not the tick's/); else assert.match(text, /Dimension: minecraft:overworld\n\tTick: \d+, at /)
  if (kind === 'entity') assert.match(text, /Entity: minecraft:[a-z_]+ at -?[\d.]+, /)
  if (kind === 'packet') assert.match(text, /Player: Rita/)
  assert.ok(!text.includes('127.0.0.1'), 'an address in the report')
  const kept = [...s.log.matchAll(/Kept as in the last save: (.*)/g)].map(m => m[1])
  assert.deepEqual(kept, old)
  // Again, as it is.
  const t = await open(name, { keep: true })
  const whole = !old.length
  await all(t, [
    ['execute if block 1 -50 1 diamond_block', /passed/], ['data get block 2 -50 1 Items', /count: 9/], ['scoreboard players get Rita kills', /43/],
    ['execute if entity @e[type=pig,tag=first]', /passed. Count: 1|passed, count: 1/i],
    ['execute if entity @e[type=cow,tag=second]', whole ? /passed/i : /failed/i]
  ])
  const c = await enter(t)
  await all(t, [['clear Rita diamond 0', /3/], ['clear Rita emerald 0', whole ? /5/ : /No items/]])
  c.close?.(); b.close?.()
  assert.equal((await t.stop()).code, 0)
}

const tests = {}
for (const format of [undefined, 'compact']) {
  const more = format ? '_compact' : ''
  for (const kind of ['tick', 'entity', 'tile', 'worker']) tests[kind + more] = () => crash(kind, format)
  tests['packet' + more] = () => crash('packet', format, ['player Rita', 'entities of minecraft:overworld'])
}
runTests(tests, { limit: 45000 })
