#!/usr/bin/env node
// Black-box tests of the flat world: node pkg/bmc/testing/world.mjs [name...]
import assert from 'assert/strict'
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { Bot } from '../../../tools/bot/bot.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Reader } from '../../../tools/bot/lib/wire.mjs'
import { Server, sleep } from './server.mjs'
import { readNbt } from './world_files.mjs'
import { decodeLevelChunk, chunkBlock } from '../../../tools/bot/lib/chunks.mjs'

const until = async (f, ms, what) => { const end = Date.now() + ms; while (!f()) { if (Date.now() > end) throw new Error('timed out waiting for ' + what); await sleep(5) } }
const bots = []
async function join (port, name, viewDistance = 10) {
  const b = new Bot({ port, name, viewDistance })
  bots.push(b)
  await b.login()
  return b
}
/** Waits until a player has their chunks and the server has given back what making them took. */
async function rested (s, b) {
  let n = -1; while (n !== b.chunks.length || !n) { n = b.chunks.length; await sleep(1000) }
  await sleep(14000)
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
// `minecraft:attribute` in vanilla's registries report.
const attributeNames = { 8: 'block_interaction_range', 13: 'entity_interaction_range', 26: 'movement_speed' }
/** Name, base and number of modifiers of each attribute in an update_attributes packet. */
/** The attributes `b` was sent of their own player: a slime that comes by has some too. */
const ownAttributes = b => { const me = new Reader(b.packets.find(p => p.name === 'login').payload).i32(); return b.packets.filter(p => p.name === 'update_attributes' && new Reader(p.payload).varint() === me).map(p => attributes(p.payload)) }
function attributes (payload) {
  const r = new Reader(payload); r.varint()
  const out = []
  for (let n = r.varint(); n > 0; n--) {
    const id = r.varint(); const base = r.f64(); const count = r.varint()
    for (let k = 0; k < count; k++) { r.string(); r.f64(); r.varint() }
    out.push([attributeNames[id] ?? id, base, count])
  }
  return out
}
const blocks = JSON.parse(fs.readFileSync(process.env.BMC_BLOCKS || '/tmp/mc-ref-26/generated/reports/blocks.json'))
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
    // The first chunks may go out some ticks after the join. Between them and the join only two things may stand: vanilla's
    // 20-tick time sync, which has no clocks, and the speed, an attribute their first `doTick` asked for.
    const [reach, speed] = ownAttributes(b)
    const late = got.splice(28, got.indexOf('chunk_batch_start') - 28)
    if (late.includes('set_time')) assert.equal(b.packets.filter(p => p.name === 'set_time')[1].decoded.clocks.length, 0)
    if (late.includes('update_attributes')) assert.deepEqual(speed, [['movement_speed', Math.fround(0.1), 0]])
    assert.ok(late.every((n, k) => ['set_time', 'update_attributes'].includes(n) && late.indexOf(n) === k), 'before the chunks: ' + late)
    // PlayerList.placeNewPlayer, line by line, for a player who is alone.
    assert.deepEqual(got.slice(0, 29), [
      'login', 'change_difficulty', 'player_abilities', 'set_held_slot', 'update_recipes', 'entity_event', 'commands', 'recipe_book_settings', 'recipe_book_add',
      'player_position', 'server_data', 'player_info_update', 'player_info_update',
      'initialize_border', 'set_time', 'set_default_spawn_position', 'game_event', 'ticking_state', 'ticking_step',
      'set_chunk_cache_center', 'post_effects', 'container_set_content',
      // The order is from vanilla's code. `PlayerList.placeNewPlayer` ends with the effects, `sendPostEffects` and
      // `initInventoryMenu`. In the tick after it `MinecraftServer.tickChildren` ticks first the levels: the player ticks
      // with the entities (`ServerPlayer.tick`), which unlocks the crafting table's recipe, sends the advancements and
      // makes the attributes of their reach; after the entities `ChunkMap.sendEntityChanges` has
      // `ServerEntity.sendDirtyEntityData` send them their own changed data (a new one's health is no longer the
      // default) and attributes. Then come the connections, where `ServerPlayer.doTick` sends health and experience, and
      // last the chunks.
      'recipe_book_add', 'update_advancements', 'set_entity_data', 'update_attributes', 'set_health', 'set_experience', 'chunk_batch_start'])
    assert.deepEqual(reach.sort(), [['block_interaction_range', 4.5, 0], ['entity_interaction_range', 3, 0]])
    b.close()
    // Whoever has a file gets the speed with their reach: `Player.readAdditionalSaveData` sets it from the abilities. And somebody
    // new has the enchanting seed 0 till then, when a 0 that was read becomes a random one.
    await until(() => /First left the game/.test(s.log), 5000, 'the first one gone')
    const file = () => { const d = path.join(s.dir, 'world/players/data'); const f = fs.existsSync(d) && fs.readdirSync(d).find(n => /^[0-9a-f-]{36}\.dat$/.test(n)); /* not the half-written `<uuid>-<number>.dat` */ return f && readNbt(zlib.gunzipSync(fs.readFileSync(path.join(d, f)))) }
    await until(file, 5000, 'their file'); assert.equal(file().XpSeed, 0)
    const c = await join(s.port, 'First'); await until(() => ownAttributes(c).length > 0, 5000, 'the attributes')
    assert.deepEqual(ownAttributes(c)[0].sort(), [['block_interaction_range', 4.5, 0], ['entity_interaction_range', 3, 0], ['movement_speed', Math.fround(0.1), 0]])
    c.close()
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
    // A player who stops reading is dropped as soon as more waits for them than `MAX_OUTBOUND_BACKLOG`, by the server's own count
    // of the bytes, and the process never holds much more than that; what one who reads costs is measured beside it.
    // `Busy` lets the world come to rest first: making chunks takes memory of its own (`few_new_chunks_take_little_memory`).
    const BACKLOG = 16777216
    const cost = async (s, deaf) => {
      // Both appear at the same place, so that the second one needs no new chunk.
      s.type('gamerule respawn_radius 0'); await sleep(100)
      const busy = await join(s.port, 'Busy', 32); await rested(s, busy)
      const from = s.rssKb()
      const late = await join(s.port, 'Late', 32)
      for (const b of [busy, late]) { b.record = false; b.packets.push = () => 0 } // Half a gigabyte of text otherwise.
      if (deaf) late.conn.socket.pause()
      // Many mobs around, and then far more text than may wait for anybody.
      for (let i = 0; i < 200; i++) s.type(`summon pig ${Math.floor(busy.lastPosition.x) + i % 20 - 10} -60 ${Math.floor(busy.lastPosition.z) + Math.floor(i / 20) - 5}`)
      await sleep(3000)
      for (let k = 0; k < 24; k++) s.type(`data modify storage t:t l append value "${crypto.randomBytes(1500).toString('base64')}"`)
      let most = 0; const before = s.rssKb() - from
      const watch = setInterval(() => { most = Math.max(most, s.rssKb() - from) }, 10)
      for (let k = 0; k < 1000; k++) { s.type('tellraw @a {"storage":"t:t","nbt":"l[]"}'); if (k % 5 === 4) await sleep(50) }
      const gone = () => /Late left the game/.test(s.log)
      if (deaf) await until(gone, 9000, 'the deaf player to be dropped')
      s.type('say that was all'); await until(() => s.log.includes('that was all'), 9000, 'the end of the commands')
      await sleep(300); clearInterval(watch)
      assert.equal(gone(), deaf); assert.equal(busy.closed, false)
      const unread = [...s.log.matchAll(/(\w+) did not read what was sent: (\d+) bytes waited/g)].map(m => [m[1], Number(m[2])])
      assert.deepEqual(unread.map(u => u[0]), deaf ? ['Late'] : [])
      // One packet is what goes over it; the texts here take less than 64 KB each.
      if (deaf) assert.ok(unread[0][1] > BACKLOG && unread[0][1] <= BACKLOG + 65536, `${unread[0][1]} bytes waited`)
      busy.close(); late.close()
      console.log(`${deaf ? 'deaf' : 'reads'}: ${before} kB before the text, at most ${most}, ${s.rssKb() - from} at the end`)
      return most
    }
    const other = await new Server('world-reader').start()
    const [deaf, reads] = await Promise.all([cost(s, true), cost(other, false)])
    await other.stop()
    // Only roughly: twice the backlog, for what is on its way between the threads, for texts that still came and for what the
    // allocator keeps, which differs by machine (16 to 23 MB were seen). Without the limit all 36 MB of text would wait.
    assert.ok(deaf <= reads + 2 * 16384, `a deaf player cost ${deaf} kB, one who reads ${reads} kB`)
  },

  async few_new_chunks_take_little_memory (s) {
    // One step into the next chunk, once the world is at rest.
    const b = await join(s.port, 'Walker', 32); await rested(s, b)
    const [from, had] = [s.rssKb(), b.chunks.length]
    let most = 0
    const { x, y, z } = b.lastPosition, end = Date.now() + 3000
    for (let i = 0; Date.now() < end; i++) { await b.moveTo(x + Math.min(i, 16), y, z, { yaw: 0 }); await sleep(20); most = Math.max(most, s.rssKb() - from) }
    const came = b.chunks.length - had
    assert.ok(came > 0, 'no new chunk'); b.close()
    console.log(`${came} new chunks took ${most} kB`)
    assert.ok(most < 60000, `memory grew ${most} kB for ${came} chunks`)
  },
  /** The chunks looked at for the spawn point have gone to the disk by then, and must come back. */
  async a_first_player_who_comes_late (s) {
    const normal = await new Server('world-late-normal').start({ props: { 'level-type': 'minecraft:normal', 'level-seed': '5' } }); await sleep(6000)
    for (const one of [s, normal]) { const b = await join(one.port, 'Late'); await until(() => names(b).includes('chunk_batch_finished'), 20000, 'chunks'); b.close(); assert.doesNotMatch(one.log, /cannot be made/) }
    assert.equal((await normal.stop()).code, 0)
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
