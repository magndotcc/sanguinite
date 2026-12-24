#!/usr/bin/env node
// Black-box tests of the flat world: node pkg/bmc/testing/world.mjs [name...]
import assert from 'assert/strict'
import fs from 'fs'
import { Bot } from '../../../tools/bot/bot.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Server, sleep } from './server.mjs'
import { decodeLevelChunk, chunkBlock } from '../../../tools/bot/lib/chunks.mjs'

const until = async (f, ms, what) => { const end = Date.now() + ms; while (!f()) { if (Date.now() > end) throw new Error('timed out waiting for ' + what); await sleep(5) } }
const bots = []
async function join (port, name, viewDistance = 10) {
  const b = new Bot({ port, name, viewDistance })
  bots.push(b)
  await b.login()
  return b
}
const names = b => b.packets.filter(p => p.state === 'play').map(p => p.name)
const at = c => [c.payload.readInt32BE(0), c.payload.readInt32BE(4)]
/** Vanilla's ChunkTrackingView.Positioned.contains with its neighbours. */
function inView (cx, cz, view, x, z) {
  if (Math.abs(x - cx) > view + 1 || Math.abs(z - cz) > view + 1) return false
  const dx = Math.max(0, Math.abs(x - cx) - 2), dz = Math.max(0, Math.abs(z - cz) - 2)
  return dx * dx + dz * dz < view * view
}
function expected (cx, cz, view) {
  const out = []
  for (let x = cx - view - 2; x <= cx + view + 2; x++) for (let z = cz - view - 2; z <= cz + view + 2; z++) if (inView(cx, cz, view, x, z)) out.push(`${x},${z}`)
  return out.sort()
}
/** The chunks a client has after everything it was sent. */
function held (b) {
  const have = new Set()
  for (const p of b.packets) {
    if (p.state !== 'play') continue
    if (p.name === 'level_chunk_with_light') have.add(`${p.payload.readInt32BE(0)},${p.payload.readInt32BE(4)}`)
    if (p.name === 'forget_level_chunk') {
      // A packed long: z in the high half.
      const v = p.payload.readBigInt64BE(0)
      const key = `${Number(BigInt.asIntN(32, v))},${Number(v >> 32n)}`
      assert.ok(have.delete(key), 'forgot a chunk it never had: ' + key)
    }
  }
  return [...have].sort()
}
const blocks = JSON.parse(fs.readFileSync('/tmp/mc-ref-26/generated/reports/blocks.json'))
const state = name => blocks['minecraft:' + name].states.find(x => x.default).id

/** Where a player appeared, which must be a place vanilla's PlayerSpawnFinder may pick: the middle of a block on the
 *  ground, at most `respawn_radius` (10) blocks from the world's spawn point 0, 0. */
function start (b) {
  const { x, y, z } = b.packets.find(p => p.state === 'play' && p.name === 'player_position').decoded
  assert.equal(y, -60)
  for (const v of [x, z]) assert.ok(v - Math.floor(v) === 0.5 && Math.abs(Math.floor(v)) <= 10, `appeared at ${x} ${z}`)
  return { x, y, z, cx: Math.floor(x / 16), cz: Math.floor(z / 16) }
}

const tests = {
  async join_order (s) {
    const b = await join(s.port, 'First')
    await until(() => names(b).includes('chunk_batch_finished'), 5000, 'chunks')
    const got = names(b).filter(n => n !== 'level_chunk_with_light')
    // The first chunks go out a tick or more after the join. Vanilla's 20-tick time sync runs before
    // them in a tick, so one such packet (it has no clocks) may stand between the two.
    const sync = b.packets.filter(p => p.name === 'set_time')[1]
    if (got[25] === 'set_time' && sync.decoded.clocks.length === 0) got.splice(25, 1)
    // Their first tick as an entity unlocks the crafting table's recipe. It waits for their chunk, so it may come before
    // the first batch or after it, but always as these two in a row.
    const first = got.indexOf('chunk_batch_start'); const early = first < 0 ? [] : got.splice(25, first - 25)
    assert.ok(early.length === 0 || JSON.stringify(early) === '["recipe_book_add","update_advancements"]', 'before the chunks: ' + early)
    await until(() => names(b).includes('update_advancements'), 3000, 'the advancements')
    // PlayerList.placeNewPlayer, line by line, for a player who is alone.
    assert.deepEqual(got.slice(0, 26), [
      'login', 'change_difficulty', 'player_abilities', 'set_held_slot', 'update_recipes', 'entity_event', 'commands', 'recipe_book_settings', 'recipe_book_add',
      'player_position', 'server_data', 'player_info_update', 'player_info_update',
      'initialize_border', 'set_time', 'set_default_spawn_position', 'game_event', 'ticking_state', 'ticking_step',
      'set_chunk_cache_center', 'post_effects', 'container_set_content',
      // The order is from vanilla's code. `PlayerList.placeNewPlayer` ends with the effects, `sendPostEffects` and
      // `initInventoryMenu`. In the tick after it `MinecraftServer.tickChildren` ticks first the levels, where
      // `ChunkMap.tick` has `ServerEntity.sendDirtyEntityData` send players their own changed data (a new one's health is
      // no longer the default), then the connections, where `ServerPlayer.doTick` sends health and experience, and
      // last sends chunks.
      'set_entity_data', 'set_health', 'set_experience', 'chunk_batch_start'])
    b.close()
  },
  async every_chunk_of_the_view (s) {
    const b = await join(s.port, 'Viewer', 10)
    const { cx, cz } = start(b)
    const want = expected(cx, cz, 10)
    await until(() => b.chunks.length >= want.length, 15000, want.length + ' chunks').catch(e => { throw new Error(e.message + ', got ' + b.chunks.length + ' in ' + b.chunkBatchFinishes + ' batches') })
    await sleep(300)
    assert.deepEqual(held(b), want)
    const [bedrock, dirt, grass] = [state('bedrock'), state('dirt'), state('grass_block')]
    for (const c of b.chunks) {
      const [x, z] = at(c)
      const chunk = decodeLevelChunk(c.payload)
      // The surface is 4 above the bottom in every heightmap, 9 bits a column, 7 to a long.
      assert.ok(chunk.heightmaps.length >= 3)
      for (const h of chunk.heightmaps) for (let i = 0; i < 256; i++) assert.equal(Number((BigInt.asUintN(64, h.data[Math.floor(i / 7)]) >> BigInt(i % 7 * 9)) & 511n), 4)
      // Sky light: section 0 of the mask lies below the world. The one with the ground is dark up to
      // the grass and full above; what is sent above it is full.
      const L = chunk.light; const has = n => (L.skyMask[n >> 3] >> (n & 7)) & 1
      assert.equal(has(0), 0); assert.equal(has(1), 1)
      const level = (y, i) => (L.sky[0][(y * 256 + i) >> 1] >> (i & 1 ? 4 : 0)) & 15
      for (let y = 0; y < 16; y++) for (let i = 0; i < 256; i++) assert.equal(level(y, i), y < 4 ? 0 : 15)
      for (const layer of L.sky.slice(1)) assert.ok(layer.every(v => v === 255))
      assert.equal(L.block.length, 0)
      for (const [dx, dz] of [[0, 0], [15, 15], [7, 3]]) {
        assert.deepEqual([-64, -63, -62, -61, -60, 319].map(y => chunkBlock(chunk, x * 16 + dx, y, z * 16 + dz)), [bedrock, dirt, dirt, grass, 0, 0])
      }
    }
    b.close()
  },
  async view_follows_the_player (s) {
    const b = await join(s.port, 'Walker', 4)
    const from = start(b)
    await until(() => b.chunks.length >= expected(from.cx, from.cz, 4).length, 8000, 'first chunks').catch(e => { throw new Error(e.message + ', got ' + b.chunks.length + ' of ' + expected(from.cx, from.cz, 4).length) })
    const y = b.lastPosition.y
    for (let i = 1; i <= 24; i++) { await b.moveTo(from.x + (96.5 - from.x) * i / 24, y, from.z + (-95.5 - from.z) * i / 24); await sleep(50) }
    // 96.5, -95.5 is chunk 6, -6.
    await until(() => JSON.stringify(held(b)) === JSON.stringify(expected(6, -6, 4)), 8000, 'the view to arrive').catch(e => { assert.deepEqual(held(b), expected(6, -6, 4)); throw e })
    assert.equal(b.closed, false)
    b.close()
  },
  async too_fast_is_sent_back (s) {
    const b = await join(s.port, 'Racer', 2)
    await sleep(100)
    const from = start(b)
    const mark = b.mark()
    await b.moveTo(500, b.lastPosition.y, 0)
    const back = await b.waitFor(p => p.name === 'player_position', 2000, mark)
    assert.deepEqual([back.decoded.x, back.decoded.z], [from.x, from.z])
    // A second position in one client tick is refused.
    const w = P.movePlayerPos(1, -60, 1); b._send('play', 'move_player_pos', w); b._send('play', 'move_player_pos', w)
    await until(() => b.closed, 2000, 'the disconnect')
    assert.match(JSON.stringify(b.disconnectReason.reason), /invalid_player_movement/)
  },
  async players_appear_around_the_spawn_point (s) {
    const places = new Set()
    for (let i = 0; i < 12; i++) {
      const b = await join(s.port, 'New' + i, 2)
      const { x, z } = start(b)
      places.add(`${x} ${z}`)
      b.close()
    }
    // Of 441 places: that twelve players share fewer than eight happens once in a billion times.
    assert.ok(places.size >= 8, `only ${places.size} places: ${[...places].join(', ')}`)
  },
  async time_runs (s) {
    const b = await join(s.port, 'Clock', 2)
    await sleep(3200)
    const t = b.packets.filter(p => p.name === 'set_time').map(p => p.decoded)
    assert.ok(t.length >= 4, t.length + ' set_time packets')
    // The first has the clocks, the periodic ones only the time: forceGameTimeSynchronization.
    assert.equal(t[0].clocks.length, 2)
    for (const c of t[0].clocks) { assert.equal(Number(c.totalTicks), Number(t[0].gameTime)); assert.equal(c.rate, 1) }
    for (const x of t.slice(1)) assert.equal(x.clocks.length, 0)
    for (let i = 2; i < t.length; i++) assert.equal(Number(t[i].gameTime) - Number(t[i - 1].gameTime), 20)
    b.close()
  },
  async empty_server_stands_still () {
    // The world stops a second after the last player left, and goes on for the next one.
    const s = await new Server('pause').start({ props: { 'pause-when-empty-seconds': '1' } })
    const age = async name => { const b = await join(s.port, name, 2); const find = () => b.packets.find(p => p.name === 'set_time'); await until(find, 3000, 'the time'); b.close(); return Number(find().decoded.gameTime) }
    const first = await age('Early')
    await until(() => /Server empty for 1 seconds, pausing/.test(s.log), 4000, 'the pause')
    await sleep(2000)
    const later = await age('Later')
    assert.ok(later - first >= 19 && later - first < 32, `${later - first} ticks passed`)
    assert.equal((await s.stop()).code, 0)
  },
  async deaf_player_is_dropped (s) {
    // One player stops reading while another makes the server send to both.
    const deaf = await join(s.port, 'Deaf', 32)
    ;(deaf.conn.socket).pause()
    const other = await join(s.port, 'Busy', 32)
    const from = s.rssKb()
    const y = other.lastPosition.y
    let i = 0
    const end = Date.now() + 5000
    while (Date.now() < end) { await other.moveTo(0.5 + (i++ % 2), y, 0.5, { yaw: i * 7 % 360 }); await sleep(20) }
    assert.equal(other.closed, false)
    assert.ok(s.rssKb() - from < 60000, `memory grew ${s.rssKb() - from} kB`)
    deaf.close(); other.close()
  }
}

const pick = process.argv.slice(2)
const chosen = Object.entries(tests).filter(([n]) => !pick.length || pick.includes(n))
const t0 = Date.now()
let failed = 0
await Promise.all(chosen.map(async ([name, run]) => {
  const from = Date.now()
  try {
    const s = await new Server('world-' + name).start()
    await run(s)
    const r = await s.stop()
    assert.equal(r.code, 0, 'exit code\n' + s.log.slice(-500))
    console.log(`PASS ${name} (${Date.now() - from} ms)`)
  } catch (e) { failed++; console.log(`FAIL ${name}: ${e.message}`) }
}))
for (const b of bots) b.close()
console.log(`${chosen.length - failed} / ${chosen.length} passed in ${Date.now() - t0} ms`)
process.exit(failed ? 1 : 0)
