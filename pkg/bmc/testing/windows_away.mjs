// Players whose window stays open while the chunk of its block or cart unloads: they are sent away and click on, in the same
// tick and until long after. Whatever they click, their 64 diamonds are all there afterwards, once.
//   BMC_BIN=... node pkg/bmc/testing/windows_away.mjs [blocks | carts]
import assert from 'assert/strict'
import { Server, sleep } from './server.mjs'
import { join, runTests, until_ } from './client.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'

const any = n => Math.floor(Math.random() * n)
const touch = id => { const w = new Writer(); w.varint(id); w.varint(0); w.u8(0); w.bool(false); return w }

/** What the console answers to `line`, as `pattern` finds it; answers name their player or place, so many may ask at once. */
async function ask (s, line, pattern) {
  const at = s.log.length; s.type(line)
  await until_(() => pattern.test(s.log.slice(at)), 15000, line)
  return pattern.exec(s.log.slice(at))
}

/** One player at a window of `kind` with `cells` cells before the player's own, far from everybody else. */
async function windowAway (s, name, n, kind, cells, cart) {
  const x = 2008 + 400 * n, home = -2000 - 400 * n
  const b = await join(s.port, name, { tweak: b => { b.record = true } })
  // Whether the window's chunk is there: with a mark of their own, since others ask at the same time.
  const either = async (yes, no) => {
    for (;;) {
      // What is asked may change between the two lines: then neither answers, and they are asked again.
      const y = `${name}-${any(1e9)}-yes`, n = `${name}-${any(1e9)}-no`, end = `${name}-${any(1e9)}-end`
      s.type(`${yes} run say ${y}`); s.type(`${no} run say ${n}`)
      const text = (await ask(s, `say ${end}`, new RegExp(`[^]*${end}`)))[0]
      if (text.includes(y) !== text.includes(n)) return text.includes(y)
    }
  }
  const isThere = (at = x) => either(`execute if loaded ${at} -60 8`, `execute unless loaded ${at} -60 8`)
  const loaded = (at = x) => until_(() => isThere(at), 20000, `${name}'s ground`)
  const away = async () => { await sleep(50); return !await isThere() }
  // Everything that lies around them comes to them, until nothing lies there any more: what was thrown can't be picked up for 40 ticks.
  const gather = async at => {
    // Commands find nothing over ground that isn't there yet.
    await loaded(at)
    const near = `execute at ${name}`, items = 'entity @e[type=item,distance=..60]'
    const lies = () => { s.type(`${near} as @e[type=item,distance=..60] run tp @s ${name}`); return either(`${near} if ${items}`, `${near} unless ${items}`) }
    await sleep(300)
    for (let clean = 0, end = Date.now() + 15000; clean < 4;) { clean = await lies() ? 0 : clean + 1; assert(Date.now() < end, `${kind}: something lies there and can't be picked up`); await sleep(150) }
  }
  await sleep(400); s.type(`tp ${name} ${x}.5 -60 10.5`); await sleep(600); await loaded()
  const before = b.mark()
  s.type(cart ? `summon ${kind} ${x}.5 -60 8.5` : `setblock ${x} -60 8 ${kind}`)
  await ask(s, `give ${name} minecraft:diamond 64`, new RegExp(`Gave 64 .* to ${name}`)); await sleep(150)
  const mark = b.mark()
  if (cart) b.send('play', 'interact', touch((await b.waitFor(p => p.name === 'add_entity' && p.decoded, 4000, before)).decoded.entityId))
  else b.send('play', 'use_item_on', P.useItemOn(0, { x, y: -60, z: 8 }, 1, 0.5, 0.5, 0.5, false, false, b.nextSequence()))
  const id = (await b.waitFor(p => p.name === 'open_screen', 4000, mark)).payload[0]
  const said = []
  const click = (slot, button, how, window = id) => said.push(`${window}:${slot}/${button}/${how}`) && b.send('play', 'container_click', P.containerClick(window, 0, slot, button, how))
  const anything = () => {
    const window = any(6) ? id : 0, slot = any(cells + 36)
    switch (any(5)) { case 0: return click(-999, any(2), 0, window); case 1: return click(slot, 0, 1, window); case 2: return click(slot, any(9), 2, window); default: return click(slot, any(2), 0, window) }
  }
  // Half of them into the first cell, one into the second, the rest stays on the cursor.
  click(cells + 27, 0, 0); click(0, 1, 0); click(1, 1, 0); await sleep(120)
  for (let i = 0; i < 4; i++) anything()
  s.type(`tp ${name} ${home}.5 -60 0.5`); said.push("AWAY")
  for (let i = 0; i < 12; i++) anything()
  let gone = false
  for (const end = Date.now() + 12000; !gone && Date.now() < end;) { for (let i = 0; i < 3; i++) anything(); gone = await away() }
  said.push("GONE"); assert(gone, `${kind}: its chunk never unloaded`)
  for (let i = 0; i < 10; i++) anything()
  await sleep(150); b.send('play', 'container_close', P.clientCommand(id)); await sleep(150)
  await gather(home)
  s.type(`tp ${name} ${x}.5 -60 10.5`); await sleep(600); await loaded(); await sleep(400)
  s.type(cart ? `execute at ${name} run kill @e[type=${kind},distance=..60]` : `setblock ${x} -60 8 air destroy`); await sleep(300)
  await gather(x)
  assert(!b.closed, `${kind}: its player was thrown out`)
  const found = await ask(s, `clear ${name} minecraft:diamond 0`, new RegExp(`Found (\\d+) .*${name}|No items were found on player ${name}`))
  const held = Number(found[1] ?? 0)
  if (held !== 64) {
    const again = async () => { const r = await ask(s, `clear ${name} minecraft:diamond 0`, new RegExp(`Found (\\d+) .*${name}|No items were found on player ${name}`)); return Number(r[1] ?? 0) }
    const later = []
    await sleep(3000); await gather(x); later.push('here 3 s later ' + await again())
    s.type(`tp ${name} ${home}.5 -60 0.5`); await sleep(3000); await gather(home); later.push('at home ' + await again())
    s.type(`tp ${name} ${x}.5 -60 10.5`); await sleep(3000); await gather(x); later.push('here again ' + await again())
    const at = s.log.length
    for (const line of [`execute as @e[type=item] run data get entity @s`, `data get entity ${name} Pos`, `execute in minecraft:overworld run data get block ${x} -60 8`]) s.type(line)
    await sleep(500)
    assert.fail(`${kind}: ${held} of 64 diamonds at the end; ${later.join(', ')}; clicked ${said.slice(-40).join(' ')}; what lies about: ${s.log.slice(at).slice(0, 1500)}`)
  }
}

async function all (folder, kinds, cart) {
  const s = await new Server(folder).start(); s.type('gamerule spawn_mobs false')
  await Promise.all(kinds.map(([kind, cells], n) => windowAway(s, `Away${n}`, n, kind, cells, cart)))
  const at = s.log.length, since = Date.now(), end = await s.stop('SIGTERM', 30000)
  console.log(`stopped after ${Date.now() - since} ms`)
  assert.equal(end.code, 0, `the stop: ${JSON.stringify(end)} after ${Date.now() - since} ms, ${s.log.slice(at).slice(-1200)}`)
}

await runTests({
  blocks: () => all('away-blocks', [['chest', 27], ['barrel', 27], ['hopper', 5], ['crafting_table', 10], ['anvil', 3], ['dispenser', 9], ['trapped_chest', 27], ['furnace', 3], ['loom', 4]], false),
  carts: () => all('away-carts', [['chest_minecart', 27], ['hopper_minecart', 5], ['chest_minecart', 27], ['hopper_minecart', 5]], true),
}, { limit: 50000 })
