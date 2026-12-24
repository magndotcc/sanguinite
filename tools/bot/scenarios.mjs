// Independent black-box scenarios for a Minecraft 26.4.1 (protocol 779) server.
import fs from 'fs'
import net from 'net'
import path from 'path'
import crypto from 'crypto'
import { Bot } from './bot.mjs'
import { Connection } from './lib/connection.mjs'
import { Reader, Writer, bytesToUuid, uuidToBytes } from './lib/wire.mjs'
import * as P from './lib/packets.mjs'
import { decodeLevelChunk, validateChunkSections, chunkBlock } from './lib/chunks.mjs'

const manifestPath = path.join(path.dirname(new URL(import.meta.url).pathname), 'expected-26.4.1.json')
const EXPECTED = JSON.parse(fs.readFileSync(manifestPath, 'utf8'))

export class Skip extends Error {}
function skip (reason) { throw new Skip(reason) }
function assert (cond, msg) { if (!cond) throw new Error(msg) }
const sleep = (ms) => new Promise(r => setTimeout(r, ms))
const uniqueName = (prefix) => (prefix + crypto.randomBytes(3).toString('hex')).slice(0, 16)

function makeBot (ctx, name, opts = {}) {
  const bot = new Bot({ host: ctx.host, port: ctx.port, name, signal: ctx.signal, ...opts })
  ctx.bots.push(bot)
  return bot
}
async function joinBot (ctx, name, opts = {}) {
  const bot = makeBot(ctx, name, opts)
  await bot.login()
  return bot
}

async function rawStatusExchange (ctx, { pong = false } = {}) {
  const conn = new Connection({ host: ctx.host, port: ctx.port, signal: ctx.signal, connectTimeout: 4000 })
  ctx.conns.push(conn)
  try {
    await conn.connect()
    conn.send(P.ID.handshake.c2s.intention, P.handshake(P.PROTOCOL, ctx.host, ctx.port, 1))
    conn.send(P.ID.status.c2s.status_request, P.statusRequest())
    const resp = await conn.next(4000, p => p.id === 0)
    const status = P.decodeStatusResponse(resp.payload)
    let pongResult = null
    if (pong) {
      const t = BigInt('0x123456789abcdef')
      conn.send(P.ID.status.c2s.ping_request, P.pingRequest(t))
      const pr = await conn.next(4000, p => p.id === 1)
      pongResult = P.decodePong(pr.payload)
      assert(pongResult.time === t, `pong echo mismatch: sent ${t}, got ${pongResult.time}`)
    }
    return { status, pongResult }
  } finally {
    conn.close()
  }
}

// ---------- scenarios ----------
async function status_ping (ctx) {
  const { status } = await rawStatusExchange(ctx, { pong: true })
  const data = status.data
  assert(data && typeof data === 'object', 'status JSON is not an object')
  assert(data.version && typeof data.version === 'object', 'status JSON missing version object')
  assert(typeof data.version.name === 'string' && data.version.name.length > 0, 'status JSON missing version.name')
  assert(data.version.name === P.VERSION, `status version.name is ${data.version.name}, expected ${P.VERSION}`)
  assert(data.version.protocol === 779, `status protocol is ${data.version.protocol}, expected 779`)
  assert(data.players && typeof data.players === 'object', 'status JSON missing players object')
  assert(Number.isInteger(data.players.max) && data.players.max > 0, `status players.max invalid: ${data.players.max}`)
  assert(Number.isInteger(data.players.online) && data.players.online >= 0, `status players.online invalid: ${data.players.online}`)
  assert(data.description !== undefined && data.description !== null, 'status JSON missing description')
  return `protocol=${data.version.protocol} version=${data.version.name} online=${data.players.online}/${data.players.max}`
}

function readLegacyString (buf) {
  if (buf.length < 3 || buf[0] !== 0xff) throw new Error('legacy response does not start with 0xFF')
  const len = buf.readUInt16BE(1)
  if (buf.length < 3 + len * 2) throw new Error(`legacy response short: ${buf.length} < ${3 + len * 2}`)
  const chars = []
  for (let i = 0; i < len; i++) chars.push(String.fromCharCode(buf.readUInt16BE(3 + i * 2)))
  return chars.join('')
}

function legacyExchange (ctx, payload, { v1 }) {
  return new Promise((resolve, reject) => {
    const sock = net.createConnection({ host: ctx.host, port: ctx.port })
    let buf = Buffer.alloc(0)
    let done = false
    const finish = (fn, arg) => {
      if (done) return
      done = true
      clearTimeout(timer)
      sock.destroy()
      fn(arg)
    }
    const timer = setTimeout(() => finish(reject, new Error(`legacy ping (${v1 ? 'FE 01' : 'FE'}) timed out`)), 4000)
    sock.on('connect', () => sock.write(payload))
    sock.on('data', (d) => {
      buf = Buffer.concat([buf, d])
      try {
        if (buf.length < 3) return
        const len = buf.readUInt16BE(1)
        const need = 3 + len * 2
        if (buf.length < need) return
        const text = readLegacyString(buf.subarray(0, need))
        finish(resolve, text)
      } catch (e) { finish(reject, e) }
    })
    sock.on('error', (e) => finish(reject, e))
    sock.on('close', () => { if (!done) finish(reject, new Error('legacy connection closed before response')) })
  })
}

async function legacy_ping (ctx) {
  // 1.3/1.4 ping: FE alone => "{motd}§{online}§{max}".
  const v0 = await legacyExchange(ctx, Buffer.from([0xfe]), { v1: false })
  const v0Parts = v0.split('§')
  assert(v0Parts.length >= 3, 'legacy FE response missing § separators')
  const max0 = v0Parts[v0Parts.length - 1]
  const online0 = v0Parts[v0Parts.length - 2]
  assert(/^\d+$/.test(online0) && /^\d+$/.test(max0), `legacy FE response has non-numeric counts: ${JSON.stringify(v0)}`)
  // 1.6 ping: FE 01 => §1 NUL protocol NUL version NUL motd NUL online NUL max.
  const v1 = await legacyExchange(ctx, Buffer.from([0xfe, 0x01]), { v1: true })
  assert(v1.startsWith('§1\0'), `legacy FE 01 response does not start with §1 NUL: ${JSON.stringify(v1.slice(0, 20))}`)
  const fields = v1.split('\0')
  assert(fields.length >= 6, `legacy FE 01 response has ${fields.length} fields, expected 6`)
  assert(/^\d+$/.test(fields[1]), `legacy protocol field not numeric: ${fields[1]}`)
  assert(fields[2] === P.VERSION, `legacy version field is ${fields[2]}, expected ${P.VERSION}`)
  assert(/^\d+$/.test(fields[4]) && /^\d+$/.test(fields[5]), 'legacy online/max fields not numeric')
  return `v0="${v0.slice(0, 40)}" v1 version=${fields[2]} protocol=${fields[1]}`
}

async function offline_login (ctx) {
  const bot = await joinBot(ctx, uniqueName('Log'))
  assert(bot.state === 'play', `state is ${bot.state}, expected play`)
  assert(bot.sawPlayLogin, 'no play login packet received')
  assert(bot.playLogin && bot.playLogin.playerId !== 0, 'play login has zero player_id')
  assert(Array.isArray(bot.playLogin.levels) && bot.playLogin.levels.length > 0, 'play login has no levels')
  assert(typeof bot.playLogin.spawn.dimension === 'string' && bot.playLogin.spawn.dimension.includes(':'), 'play login spawn dimension invalid')
  assert(bot.playLogin.onlineMode === false, `server sent online_mode=${bot.playLogin.onlineMode} in play login`)
  assert(bot.lastPosition && Number.isFinite(bot.lastPosition.x) && Number.isFinite(bot.lastPosition.y) && Number.isFinite(bot.lastPosition.z), 'no valid player_position after join')
  assert(bot.profile && bot.profile.name && bot.profile.name.length > 0, 'no login_finished profile')
  return `joined as ${bot.profile.name} ${bot.uuid} at ${bot.lastPosition.x.toFixed(2)},${bot.lastPosition.y.toFixed(2)},${bot.lastPosition.z.toFixed(2)}`
}

async function compression (ctx) {
  const bot = await joinBot(ctx, uniqueName('Cmp'))
  assert(bot.compressionThreshold !== null, 'server did not send setup_compression')
  assert(bot.compressionThreshold >= 0 && bot.compressionThreshold <= 8388608, `invalid compression threshold ${bot.compressionThreshold}`)
  // Give the server a moment to send registry/chunk packets through the compressed stream.
  const deadline = Date.now() + 2500
  while (Date.now() < deadline && bot.conn.compressedFramesIn === 0) await sleep(50)
  assert(bot.conn.compressedFramesIn > 0, `compression threshold ${bot.compressionThreshold} set but no compressed server frames were received`)
  assert(!bot.conn.ended, 'connection ended during compression check')
  // Send a large (but legal) custom payload to exercise the client's outgoing compression path.
  const probeLen = Math.min(32000, Math.max(512, bot.compressionThreshold + 128))
  const payload = Buffer.alloc(probeLen, 0x41)
  const beforeOut = bot.conn.compressedFramesOut
  bot.send('play', 'custom_payload', P.customPayload('conformance:compress_probe', payload))
  await sleep(150)
  assert(!bot.conn.ended, 'connection ended after outgoing compressed packet')
  const mark = bot.mark()
  const ping = BigInt(Date.now())
  bot.send('play', 'ping_request', P.pingRequest(ping))
  const pong = await bot.waitFor(p => p.state === 'play' && p.name === 'pong_response' && p.decoded?.time === ping, 2000, mark)
  assert(pong, 'no pong after compressed probe')
  return `threshold=${bot.compressionThreshold} compressedIn=${bot.conn.compressedFramesIn} out=${bot.conn.compressedFramesOut - beforeOut}`
}

async function encrypted_login (ctx) {
  const conn = new Connection({ host: ctx.host, port: ctx.port, signal: ctx.signal, connectTimeout: 4000 })
  ctx.conns.push(conn)
  try {
    await conn.connect()
    conn.send(P.ID.handshake.c2s.intention, P.handshake(P.PROTOCOL, ctx.host, ctx.port, 2))
    const name = uniqueName('Enc')
    conn.send(P.ID.login.c2s.hello, P.hello(name, crypto.randomBytes(16)))
    const deadline = Date.now() + 4000
    while (Date.now() < deadline) {
      const pkt = await conn.next(deadline - Date.now())
      if (pkt.id === P.ID.login.s2c.key) {
        const req = P.decodeKey(pkt.payload)
        assert(req.serverId === 'server', `encryption request server_id is ${JSON.stringify(req.serverId)}, expected "server"`)
        assert(Buffer.isBuffer(req.serverKey) && req.serverKey.length === 44, `encryption request key is ${req.serverKey.length} bytes, expected 44-byte X25519 SPKI DER`)
        const prefix = Buffer.from('302a300506032b656e032100', 'hex')
        assert(req.serverKey.subarray(0, 12).equals(prefix), 'encryption request key has wrong X25519 SPKI header')
        assert(typeof req.shouldAuthenticate === 'boolean', 'encryption request should_authenticate missing')
        assert(req.shouldAuthenticate === true, 'online-mode encryption request has should_authenticate=false')
        return `key=${req.serverKey.length}B salt=${req.salt} server_id=${req.serverId} auth=${req.shouldAuthenticate}`
      }
      if (pkt.id === P.ID.login.s2c.setup_compression || pkt.id === P.ID.login.s2c.login_finished) {
        skip('server is offline-mode (no encryption request)')
      }
      if (pkt.id === P.ID.login.s2c.login_disconnect) {
        const d = P.decodeLoginDisconnect(pkt.payload)
        throw new Error('login disconnected before encryption request: ' + d.text)
      }
    }
    throw new Error('timed out waiting for encryption request')
  } finally { conn.close() }
}

async function registry_tags (ctx) {
  const bot = await joinBot(ctx, uniqueName('Reg'))
  assert(bot.registryOrder.length > 0, 'no registry_data packets received during configuration')
  assert(bot.tagsData.size > 0, 'no update_tags packet received during configuration')
  const expectedSynced = EXPECTED.synced_registries
  const seen = new Set()
  for (const reg of bot.registryOrder) {
    assert(!seen.has(reg), `duplicate registry_data for ${reg}`)
    seen.add(reg)
  }
  const missingRegs = expectedSynced.filter(r => !seen.has(r))
  assert(missingRegs.length === 0, `missing synchronized registries: ${missingRegs.join(', ')}`)
  const extraRegs = [...seen].filter(r => !expectedSynced.includes(r))
  assert(extraRegs.length === 0, `unexpected synchronized registries: ${extraRegs.join(', ')}`)
  let totalEntries = 0
  for (const reg of expectedSynced) {
    const got = bot.registryData.get(reg)
    const expected = EXPECTED.registries[reg]
    assert(got.entries.length === expected.length, `${reg}: ${got.entries.length} entries, expected ${expected.length}`)
    for (let i = 0; i < expected.length; i++) {
      const e = got.entries[i]
      assert(e.id === expected[i], `${reg}[${i}]: id ${e.id}, expected ${expected[i]}`)
      assert(e.hasData && e.data !== null && typeof e.data === 'object', `${reg}: entry ${e.id} has no inline data`)
      totalEntries++
    }
  }
  // Tags: exact set of registries, tags, and tag members (as sets of IDs).
  const expectedTagRegs = Object.keys(EXPECTED.tags).sort()
  const gotTagRegs = [...bot.tagsData.keys()].sort()
  assert(JSON.stringify(gotTagRegs) === JSON.stringify(expectedTagRegs), `tag registries mismatch: got ${gotTagRegs.length}, expected ${expectedTagRegs.length} (missing: ${expectedTagRegs.filter(r => !bot.tagsData.has(r)).join(',')}; extra: ${gotTagRegs.filter(r => !EXPECTED.tags[r]).join(',')})`)
  let totalTags = 0
  for (const reg of expectedTagRegs) {
    const expTags = EXPECTED.tags[reg]
    const gotTags = bot.tagsData.get(reg)
    const expNames = Object.keys(expTags).sort()
    const gotNames = [...gotTags.keys()].sort()
    assert(JSON.stringify(gotNames) === JSON.stringify(expNames), `${reg}: tag names mismatch (got ${gotNames.length}, expected ${expNames.length})`)
    for (const name of expNames) {
      const exp = expTags[name]
      const got = gotTags.get(name)
      const expSorted = [...exp].sort((a, b) => a - b)
      const gotSorted = [...got].sort((a, b) => a - b)
      assert(JSON.stringify(gotSorted) === JSON.stringify(expSorted), `${reg}/${name}: tag members differ (got ${got.length}, expected ${exp.length})`)
      totalTags++
    }
  }
  return `registries=${expectedSynced.length} entries=${totalEntries} tagTypes=${expectedTagRegs.length} tags=${totalTags}`
}

async function chunk_sections (ctx) {
  const bot = await joinBot(ctx, uniqueName('Chk'), { viewDistance: 4 })
  const deadline = Date.now() + 5000
  while (Date.now() < deadline) {
    if (bot.chunks.length >= 1 && bot.chunkBatchFinishes >= 1) break
    await sleep(50)
  }
  if (bot.chunkBatchFinishes >= 1) await sleep(120)
  assert(bot.chunkBatchStarts > 0, 'no chunk_batch_start received')
  assert(bot.chunkBatchFinishes > 0, 'no chunk_batch_finished received')
  assert(bot.chunkBatchStarts >= bot.chunkBatchFinishes, `chunk batch starts ${bot.chunkBatchStarts} < finishes ${bot.chunkBatchFinishes}`)
  assert(bot.chunkBatchReceivedSent > 0, 'client never sent chunk_batch_received')
  assert(bot.chunks.length > 0, 'no level_chunk_with_light packets received')
  // Check batch sizes against the chunks between start and finish in packet order.
  const starts = bot.packets.filter(p => p.state === 'play' && p.name === 'chunk_batch_start').length
  let inBatch = false
  let batchChunks = 0
  let finishIndex = 0
  let checkedBatches = 0
  for (const p of bot.packets) {
    if (p.state !== 'play') continue
    if (p.name === 'chunk_batch_start') { inBatch = true; batchChunks = 0 }
    else if (p.name === 'level_chunk_with_light') { if (inBatch) batchChunks++ }
    else if (p.name === 'chunk_batch_finished') {
      const size = p.decoded?.batchSize
      assert(p.decoded, `chunk_batch_finished decode failed: ${p.decodeError}`)
      if (finishIndex < bot.chunkBatchSizes.length) {
        const expected = bot.chunkBatchSizes[finishIndex]
        if (size !== batchChunks && !(size === 0 && batchChunks === 0)) {
          // Only enforce when there are chunks in the batch (idle batches may announce 0).
          if (batchChunks !== 0) throw new Error(`batch ${checkedBatches}: finished batch_size ${size} but saw ${batchChunks} chunks in it`)
        }
      }
      finishIndex++
      checkedBatches++
      inBatch = false
    }
  }
  assert(checkedBatches > 0, 'no completed chunk batches')
  let totalSections = 0
  let totalEntries = 0
  for (let i = 0; i < bot.chunks.length; i++) {
    const chunk = decodeLevelChunk(bot.chunks[i].payload)
    totalSections += chunk.sections.length
    totalEntries += validateChunkSections(chunk)
  }
  assert(totalSections > 0, 'no chunk sections decoded')
  return `chunks=${bot.chunks.length} batches=${checkedBatches}/${starts} sections=${totalSections} entries=${totalEntries} compressedIn=${bot.conn.compressedFramesIn}`
}

async function keep_alive (ctx) {
  const bot = await joinBot(ctx, uniqueName('Ka'))
  const waitMs = ctx.keepAliveMs ?? 25000
  const start = Date.now()
  while (Date.now() - start < waitMs) {
    if (bot.connectionError || bot.protocolError || bot.conn.ended) {
      throw new Error(`connection ended during keep-alive wait: ${bot.connectionError?.message || bot.protocolError?.message || bot.disconnectReason?.text || 'closed'}`)
    }
    await sleep(Math.min(200, Math.max(20, waitMs - (Date.now() - start))))
  }
  assert(!bot.conn.ended && !bot.connectionError && !bot.protocolError, `connection not healthy after ${waitMs}ms: ${bot.connectionError?.message || bot.protocolError?.message || 'closed'}`)
  assert(bot.keepAlives.length > 0, `no play keep_alive received in ${waitMs}ms`)
  assert(bot.keepAliveReplies === bot.keepAlives.length, `answered ${bot.keepAliveReplies} of ${bot.keepAlives.length} keep_alives`)
  // Prove the connection still works after the keep-alive window.
  const mark = bot.mark()
  const token = BigInt(Date.now())
  bot.send('play', 'ping_request', P.pingRequest(token))
  await bot.waitFor(p => p.state === 'play' && p.name === 'pong_response' && p.decoded?.time === token, 2000, mark)
  return `survived=${Date.now() - start}ms keepAlives=${bot.keepAlives.length} replies=${bot.keepAliveReplies}`
}

async function two_clients (ctx) {
  const nameA = uniqueName('TwA'), nameB = uniqueName('TwB')
  const A = await joinBot(ctx, nameA)
  const markA0 = A.mark()
  const B = await joinBot(ctx, nameB)
  // A must learn of B in the tab list and see B's entity spawn.
  const deadline = Date.now() + 5000
  let bInfo = null, bEntity = null
  while (Date.now() < deadline) {
    bInfo = [...A.playerEntities.values()].find(e => e.name === nameB)
    if (bInfo && bInfo.entityId !== undefined) {
      bEntity = A.entityById.get(bInfo.entityId)
      if (bEntity) break
    }
    if (A.connectionError) throw new Error('client A connection error: ' + A.connectionError.message)
    await sleep(50)
  }
  assert(bInfo, `client A never saw player_info_update for B (${nameB})`)
  assert(bEntity, `client A never saw add_entity for B (entity ${bInfo?.entityId})`)
  assert(bEntity.uuid === bInfo.id, 'add_entity uuid does not match B player_info uuid')
  // B moves; A must receive an entity position update for B.
  const markMove = A.mark()
  const newPos = { x: B.lastPosition.x + 2.0, y: B.lastPosition.y, z: B.lastPosition.z + 1.0 }
  await B.moveTo(newPos.x, newPos.y, newPos.z)
  const movePkt = await A.waitFor(p => p.state === 'play' && ['move_entity_pos', 'move_entity_pos_rot', 'entity_position_sync', 'teleport_entity'].includes(p.name) && p.decoded?.entityId === bInfo.entityId, 4000, markMove)
  if (movePkt.name === 'entity_position_sync' && movePkt.decoded.kind === 0) {
    assert(Math.abs(movePkt.decoded.x - newPos.x) < 1.0 && Math.abs(movePkt.decoded.z - newPos.z) < 1.0, `A saw B move to ${movePkt.decoded.x},${movePkt.decoded.z}, expected near ${newPos.x},${newPos.z}`)
  }
  // B leaves; A must receive entity removal.
  const markLeave = A.mark()
  B.close()
  const removed = await A.waitFor(p => p.state === 'play' && ((p.name === 'remove_entities' && p.decoded?.entityIds.includes(bInfo.entityId)) || (p.name === 'player_info_remove' && p.decoded?.ids.includes(bInfo.id))), 5000, markLeave)
  return `A saw B entity ${bInfo.entityId}, move ${movePkt.name}, leave ${removed.name}`
}

async function chat (ctx) {
  const nameA = uniqueName('ChA'), nameB = uniqueName('ChB')
  const [A, B] = await Promise.all([joinBot(ctx, nameA), joinBot(ctx, nameB)])
  const text1 = 'conformance hello ' + crypto.randomBytes(3).toString('hex')
  let mark = B.mark()
  await A.chat(text1)
  const got1 = await B.waitFor(p => p.state === 'play' && ['player_chat', 'disguised_chat', 'system_chat'].includes(p.name) && p.decoded && (p.decoded.text?.includes(text1) || p.decoded.content === text1), 4000, mark)
  assert(got1, 'B did not receive chat from A')
  const text2 = 'conformance reply ' + crypto.randomBytes(3).toString('hex')
  mark = A.mark()
  await B.chat(text2)
  const got2 = await A.waitFor(p => p.state === 'play' && ['player_chat', 'disguised_chat', 'system_chat'].includes(p.name) && p.decoded && (p.decoded.text?.includes(text2) || p.decoded.content === text2), 4000, mark)
  assert(got2, 'A did not receive chat from B')
  return `A->B via ${got1.name}, B->A via ${got2.name}`
}

/** The limits of ServerGamePacketListenerImpl.handleChat; each ends the connection. */
async function chat_rules (ctx) {
  const kicked = async (tag, key, act) => {
    const bot = await joinBot(ctx, uniqueName(tag))
    act(bot)
    for (const end = Date.now() + 4000; !bot.disconnectReason && !bot.closed && Date.now() < end;) await sleep(20)
    const why = JSON.stringify(bot.disconnectReason, (k, v) => typeof v === 'bigint' ? String(v) : v) || 'no disconnect'
    assert(why.includes(key), `expected ${key}, got ${why}`)
  }
  await Promise.all([
    kicked('Sec', 'multiplayer.disconnect.illegal_characters', b => b.chat('a\u00a7cred')),
    kicked('Ack', 'multiplayer.disconnect.chat_validation_failed', b => { const w = new Writer(); w.varint(1); b._send('play', 'chat_ack', w) }),
    // A message costs 20 ticks of the 200 a player has: ten at once are one too many.
    kicked('Spm', 'disconnect.spam', b => { for (let i = 0; i < 12; i++) b.chat('spam ' + i) })
  ])
  return 'kicked for the section sign, a false acknowledgement and spam'
}

async function command_help (ctx) {
  const bot = await joinBot(ctx, uniqueName('Cmd'))
  if (!bot.commandsTree) {
    await bot.waitFor(p => p.name === 'commands' && p.decoded, 3000)
  }
  const tree = bot.commandsTree
  assert(tree, 'no commands packet received')
  const info = P.validateCommandTree(tree)
  const helpNode = tree.nodes.find(n => n.kind === 'literal' && n.literal === 'help')
  assert(helpNode, 'commands tree has no literal "help" command')
  const mark = bot.mark()
  await bot.command('help')
  const reply = await bot.waitFor(p => p.state === 'play' && ['system_chat', 'player_chat', 'disguised_chat'].includes(p.name) && p.decoded && /help/i.test(p.decoded.text || p.decoded.content || ''), 4000, mark)
  assert(reply, 'no chat answer to /help')
  return `nodes=${info.nodeCount} rootLiterals=${info.rootLiterals} /help via ${reply.name}`
}

async function ensureCreative (bot) {
  if (bot.gameMode === 1) return
  const m = bot.mark()
  try { await bot.command('gamemode creative') } catch {}
  try { await bot.waitFor(p => p.state === 'play' && p.name === 'player_info_update' && bot.gameMode === 1, 2500, m) } catch {}
  if (bot.gameMode !== 1) skip(`server is not in creative mode (game mode ${bot.gameMode}); configure gamemode=creative or op the test player`)
}

// The nearest ground block with air above; with `far` the farthest, so that scenarios which run at
// the same time do not dig and build in one place.
// A server that is still generating its spawn may take seconds before the first chunk comes, and may move the player
// meanwhile, so the wait is long and the position is read anew each time.
async function collectChunksNear (bot, { timeout = 15000, far = false } = {}) {
  const deadline = Date.now() + timeout
  let own = false
  while (Date.now() < deadline) {
    const pos = bot.lastPosition
    const cx = Math.floor(pos.x / 16), cz = Math.floor(pos.z / 16)
    const chunks = new Map()
    const newest = new Map()
    for (const c of bot.chunks) {
      const x = c.payload.readInt32BE(0), z = c.payload.readInt32BE(4)
      if (Math.abs(x - cx) <= 1 && Math.abs(z - cz) <= 1) newest.set(`${x},${z}`, c.payload)
    }
    for (const [key, payload] of newest) try { chunks.set(key, decodeLevelChunk(payload)) } catch {}
    if (chunks.has(`${cx},${cz}`)) {
      own = true
      const found = findGroundTarget(bot, chunks, pos, far)
      if (found) return { chunks, target: found.target, place: found.place, pos }
    }
    if (bot.connectionError) throw bot.connectionError
    await sleep(100)
  }
  const at = bot.lastPosition
  throw new Error(own ? `no solid ground block near ${at.x},${at.y},${at.z} in the received chunks` : `the chunk under the player did not come within ${timeout}ms`)
}

function minYFor (bot) {
  const dim = bot.playLogin?.spawn?.dimension || 'minecraft:overworld'
  return (dim === 'minecraft:the_nether' || dim === 'minecraft:the_end') ? 0 : -64
}

// The state a packet gives the block at `at`, or undefined. Several changes in one section in one tick come
// together as section_blocks_update, as when a snow layer goes and the grass below it changes too.
function stateSent (p, at) {
  if (p.state !== 'play' || !p.decoded) return undefined
  if (p.name === 'block_update') {
    const q = p.decoded.pos
    return q.x === at.x && q.y === at.y && q.z === at.z ? p.decoded.state : undefined
  }
  if (p.name !== 'section_blocks_update') return undefined
  const s = p.decoded.section
  if (Number(BigInt.asIntN(22, s >> 42n)) !== at.x >> 4 || Number(BigInt.asIntN(22, s >> 20n)) !== at.z >> 4 || Number(BigInt.asIntN(20, s)) !== at.y >> 4) return undefined
  const place = BigInt((at.x & 15) << 8 | (at.z & 15) << 4 | (at.y & 15))
  const b = p.decoded.blocks.map(BigInt).find(b => (b & 4095n) === place)
  return b === undefined ? undefined : Number(b >> 12n)
}

// Blocks that changed after the chunk they are in came, as a client would have them now.
function changedBlocks (bot) {
  const changed = new Map()
  const set = (x, y, z, state) => {
    const chunk = `${Math.floor(x / 16)},${Math.floor(z / 16)}`
    if (!changed.has(chunk)) changed.set(chunk, new Map())
    changed.get(chunk).set(`${x},${y},${z}`, state)
  }
  for (const p of bot.packets) {
    if (p.state !== 'play') continue
    if (p.name === 'level_chunk_with_light') changed.delete(`${p.payload.readInt32BE(0)},${p.payload.readInt32BE(4)}`)
    if (p.name === 'block_update' && p.decoded) set(p.decoded.pos.x, p.decoded.pos.y, p.decoded.pos.z, p.decoded.state)
    if (p.name === 'section_blocks_update' && p.decoded) {
      const at = p.decoded.section
      const sx = Number(BigInt.asIntN(22, at >> 42n)), sz = Number(BigInt.asIntN(22, at >> 20n)), sy = Number(BigInt.asIntN(20, at))
      for (const b of p.decoded.blocks) {
        const place = Number(BigInt(b) & 4095n)
        set(sx * 16 + (place >> 8), sy * 16 + (place & 15), sz * 16 + (place >> 4 & 15), Number(BigInt(b) >> 12n))
      }
    }
  }
  return changed
}

// A direction in which a player can walk 1.25 blocks (and the body's half width) level: only air at feet and head.
function freeWay (bot, chunks, pos) {
  const changed = changedBlocks(bot), minY = minYFor(bot), y = Math.floor(pos.y)
  const air = (x, y, z) => {
    const key = `${Math.floor(x / 16)},${Math.floor(z / 16)}`
    const now = changed.get(key)?.get(`${x},${y},${z}`)
    if (now !== undefined) return now === 0
    try { return chunks.has(key) && chunkBlock(chunks.get(key), x, y, z, minY) === 0 } catch { return false }
  }
  const free = ([dx, dz]) => {
    for (let step = 0; step <= 1.25; step += 0.25) {
      for (const [ax, az] of [[-0.3, -0.3], [-0.3, 0.3], [0.3, -0.3], [0.3, 0.3]]) {
        const x = Math.floor(pos.x + dx * step + ax), z = Math.floor(pos.z + dz * step + az)
        if (!air(x, y, z) || !air(x, y + 1, z)) return false
      }
    }
    return true
  }
  return [[1, 1], [1, 0], [0, 1], [-1, 0], [0, -1], [-1, -1], [1, -1], [-1, 1]].find(free)
}

function findGroundTarget (bot, chunks, pos, far) {
  const changed = changedBlocks(bot)
  const minY = minYFor(bot)
  const fx = Math.floor(pos.x), fy = Math.floor(pos.y), fz = Math.floor(pos.z)
  const candidates = []
  for (let dx = -3; dx <= 3; dx++) {
    for (let dz = -3; dz <= 3; dz++) {
      const d2 = dx * dx + dz * dz
      if (d2 === 0 || d2 > 9) continue
      candidates.push([dx, dz, d2])
    }
  }
  candidates.sort((a, b) => far ? b[2] - a[2] : a[2] - b[2])
  const blockAt = (x, y, z) => {
    const cx = Math.floor(x / 16), cz = Math.floor(z / 16)
    const ch = chunks.get(`${cx},${cz}`)
    if (!ch) return null
    const now = changed.get(`${cx},${cz}`)?.get(`${x},${y},${z}`)
    if (now !== undefined) return now
    try { return chunkBlock(ch, x, y, z, minY) } catch { return null }
  }
  for (const [dx, dz] of candidates) {
    const x = fx + dx, z = fz + dz
    for (let y = Math.min(fy, fy + 1); y >= fy - 4; y--) {
      const state = blockAt(x, y, z)
      if (state === null) continue
      if (state !== 0) {
        const above = blockAt(x, y + 1, z)
        if (above === 0) return { target: { x, y, z }, place: { x, y: y + 1, z } }
        break
      }
    }
  }
  return null
}

async function dig_block (ctx) {
  const nameA = uniqueName('DigA'), nameB = uniqueName('DigB')
  const [A, B] = await Promise.all([joinBot(ctx, nameA), joinBot(ctx, nameB)])
  const { target } = await collectChunksNear(A)
  const seq1 = A.nextSequence(), seq2 = A.nextSequence()
  const markB = B.mark(), markA = A.mark()
  A.send('play', 'player_action', P.playerAction(0, target, 1, seq1)) // START_DESTROY_BLOCK
  if (A.gameMode === 1) {
    // Creative breaks on start; give the server a moment, then stop as a real client would.
    await sleep(150)
  } else {
    await sleep(2200)
  }
  A.send('play', 'player_action', P.playerAction(3, target, 1, seq2)) // STOP_DESTROY_BLOCK
  // In survival also nudge again after the delay if needed.
  const deadline = Date.now() + 3500
  let seenB = null
  while (Date.now() < deadline) {
    seenB = B.packets.find((p, n) => n >= markB && stateSent(p, target) === 0)
    if (seenB) break
    await sleep(50)
  }
  if (!seenB && A.gameMode !== 1) {
    // One more attempt with a longer survival dig window.
    const seq3 = A.nextSequence(), seq4 = A.nextSequence()
    A.send('play', 'player_action', P.playerAction(0, target, 1, seq3))
    await sleep(3200)
    A.send('play', 'player_action', P.playerAction(3, target, 1, seq4))
    const deadline2 = Date.now() + 2000
    while (Date.now() < deadline2 && !seenB) {
      seenB = B.packets.find((p, n) => n >= markB && stateSent(p, target) === 0)
      if (!seenB) await sleep(50)
    }
  }
  assert(seenB, `second client was never told of air at ${target.x},${target.y},${target.z}`)
  return `broke ${target.x},${target.y},${target.z} in mode ${A.gameMode}; B saw air`
}

async function place_block (ctx) {
  const bot = await joinBot(ctx, uniqueName('Plc'))
  await ensureCreative(bot)
  const { target, place } = await collectChunksNear(bot, { far: true })
  const mark = bot.mark()
  bot.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36, P.encodeStack(1, 64))) // stone
  bot.send('play', 'set_carried_item', P.setCarriedItem(0))
  await sleep(100)
  const seq = bot.nextSequence()
  bot.send('play', 'use_item_on', P.useItemOn(0, target, 1, 0.5, 0.5, 0.5, false, false, seq))
  // Snow layers and plants are replaced by the block; on others it goes on top.
  const upd = await bot.waitFor(p => stateSent(p, place) === 1 || stateSent(p, target) === 1, 4000, mark)
  assert(upd, 'no block_update for placed block')
  return `placed stone ${stateSent(upd, place) === 1 ? 'on top of' : 'in place of'} ${target.x},${target.y},${target.z}`
}

async function creative_slot (ctx) {
  const bot = await joinBot(ctx, uniqueName('CrS'))
  await ensureCreative(bot)
  const count = 17, item = 1, slot = 36
  const content = p => p.state === 'play' && p.name === 'container_set_content' && p.decoded && p.decoded.containerId === 0
  await bot.waitFor(content, 4000, 0) // the one of the join
  // handleSetCreativeModeSlot marks the slot as known to the client and sends nothing back. A click
  // outside with a state id that is not the server's makes it send the whole menu (broadcastFullState).
  bot.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(slot, P.encodeStack(item, count)))
  bot.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(slot + 1, P.encodeStack(item, 65))) // more than fit: ignored
  const mark = bot.mark()
  bot.send('play', 'container_click', P.containerClick(0, 32767, -999, 0, 0))
  const all = await bot.waitFor(content, 4000, mark)
  assert(all, 'no container_set_content after a click with a stale state id')
  const { slots } = all.decoded
  assert(slots.length === 46, `the inventory menu has ${slots.length} slots, not 46`)
  assert(slots[slot].item === item && slots[slot].count === count, `slot ${slot} holds ${JSON.stringify(slots[slot])}`)
  assert(slots[slot].added === 0 && slots[slot].removed === 0, 'the stack had unexpected component patches')
  assert(slots[slot + 1].count === 0, `a stack of 65 was accepted: ${JSON.stringify(slots[slot + 1])}`)
  return `slot ${slot} = ${item} x${count}, a stack of 65 refused`
}

async function time_update (ctx) {
  const bot = await joinBot(ctx, uniqueName('Tim'))
  // PlayerList.sendLevelInfo sends every clock (ServerClockManager.createFullSyncPacket); after that
  // MinecraftServer.forceGameTimeSynchronization sends the game time alone, every 20 ticks.
  const times = () => bot.packets.filter(p => p.state === 'play' && p.name === 'set_time' && p.decoded).map(p => p.decoded)
  const deadline = Date.now() + 6000
  while (times().length < 3 && Date.now() < deadline) {
    if (bot.connectionError) throw bot.connectionError
    await sleep(50)
  }
  const [join, ...periodic] = times()
  assert(periodic.length >= 2, `did not see the join's set_time and two periodic ones (got ${times().map(t => t.gameTime).join(', ') || 'none'})`)
  assert(join.clocks.length > 0, 'the set_time of the join carried no world clocks')
  for (const c of join.clocks) {
    assert(c.clock >= 0 && c.totalTicks >= 0n && Number.isFinite(c.rate), `invalid clock update ${JSON.stringify({ clock: c.clock, totalTicks: c.totalTicks.toString(), rate: c.rate })}`)
  }
  let last = join.gameTime
  for (const t of periodic) {
    assert(t.clocks.length === 0, 'a periodic set_time carried world clocks')
    assert(t.gameTime >= last, `set_time went backwards: ${last} -> ${t.gameTime}`)
    last = t.gameTime
  }
  assert(last > periodic[0].gameTime, `the game time stands still at ${last}`)
  return `gameTime ${join.gameTime} -> ${last}, clocks=${join.clocks.length} at the join, none later`
}

async function respawn (ctx) {
  const bot = await joinBot(ctx, uniqueName('Rsp'))
  const preHealthPackets = bot.packets.filter(p => p.name === 'set_health')
  const markKill = bot.mark()
  await bot.command('kill @s')
  const death = await bot.waitFor(p => p.state === 'play' && (p.name === 'player_combat_kill' || (p.name === 'set_health' && p.decoded && p.decoded.health <= 0)), 2500, markKill).catch(() => null)
  if (!death) {
    skip('could not kill the test player with /kill (needs op or damage command); respawn precondition unavailable')
  }
  const markRespawn = bot.mark()
  bot.send('play', 'client_command', P.clientCommand(0)) // PERFORM_RESPAWN
  const resp = await bot.waitFor(p => p.state === 'play' && p.name === 'respawn' && p.decoded, 4000, markRespawn)
  assert(resp, 'no respawn packet after PERFORM_RESPAWN')
  const sp = resp.decoded.spawn
  assert(typeof sp.dimension === 'string' && sp.dimension.includes(':'), 'respawn spawn dimension invalid')
  assert(sp.gameType >= 0 && sp.gameType <= 3, 'respawn game type invalid')
  assert(resp.decoded.dataToKeep >= 0 && resp.decoded.dataToKeep <= 3, 'respawn data_to_keep invalid')
  const pos = await bot.waitFor(p => p.state === 'play' && p.name === 'player_position' && p.decoded, 4000, markRespawn)
  assert(pos, 'no player_position after respawn')
  return `death=${death.name} respawn dimension=${sp.dimension} pos=${pos.decoded.x.toFixed(1)},${pos.decoded.y.toFixed(1)},${pos.decoded.z.toFixed(1)}`
}

async function malformed_input (ctx) {
  const attacks = []
  const open = () => new Promise((resolve, reject) => {
    const s = net.createConnection({ host: ctx.host, port: ctx.port })
    s.once('connect', () => resolve(s))
    s.once('error', reject)
    setTimeout(() => reject(new Error('attack connect timeout')), 2000)
  })
  const sendAndClose = async (bytes, wait = 80) => {
    try {
      const s = await open()
      s.on('error', () => {})
      s.write(Buffer.from(bytes))
      await sleep(wait)
      s.destroy()
    } catch {}
  }
  // Oversized frame: 4-byte VarInt length header (wider than 21 bits).
  attacks.push(sendAndClose([0xff, 0xff, 0xff, 0x7f]))
  // Declared frame longer than MAX_FRAME.
  attacks.push(sendAndClose([0x80, 0x80, 0x80, 0x04]))
  // Bad VarInt: 5-byte frame whose packet id continues past 5 bytes.
  attacks.push(sendAndClose([0x06, 0xff, 0xff, 0xff, 0xff, 0xff, 0x01]))
  // Bad VarInt inside handshake string length.
  attacks.push(sendAndClose([0x7f, 0x00, 0xff, 0xff, 0xff, 0xff, 0xff]))
  // Garbage bytes.
  for (let i = 0; i < 8; i++) attacks.push(sendAndClose(crypto.randomBytes(1 + Math.floor(Math.random() * 80))))
  // Half-open sockets: send partial frame, then drop; and leave one open a moment.
  for (let i = 0; i < 4; i++) {
    try {
      const s = await open()
      s.on('error', () => {})
      s.write(Buffer.from([0x30, 0x00, 0xfe, 0x01, 0x02]))
      setTimeout(() => s.destroy(), 250)
    } catch {}
  }
  // One half-open socket kept open across the check.
  let lingering = null
  try {
    lingering = await open()
    lingering.on('error', () => {})
    lingering.write(Buffer.from([0x20, 0x00]))
  } catch {}
  await Promise.all(attacks)
  await sleep(350)
  try {
    const { status } = await rawStatusExchange(ctx, { pong: true })
    assert(status.data?.version?.protocol === 779, `post-malformed status protocol is ${status.data?.version?.protocol}`)
    assert(status.data?.version?.name === P.VERSION, `post-malformed status version is ${status.data?.version?.name}`)
    return `sent ${attacks.length + 5} malformed/half-open connections; server still answered status ping`
  } finally {
    if (lingering) lingering.destroy()
  }
}

// Replace the movement placeholder with the real implementation.
async function movement_real (ctx) {
  const bot = await joinBot(ctx, uniqueName('Mov'))
  const { chunks } = await collectChunksNear(bot)
  assert(bot.lastPosition, 'no start position')
  const all = [[1, 1], [1, 0], [0, 1], [-1, 0], [0, -1], [-1, -1], [1, -1], [-1, 1]]
  // Through air it has to work. Plants are in the way of nothing, but slopes and trees are, so without a way through
  // air the other directions are tried: one of them without a correction is enough.
  const sure = freeWay(bot, chunks, bot.lastPosition)
  let refused = ''
  for (const way of sure ? [sure] : all) {
    const start = { ...bot.lastPosition }
    const mark = bot.mark()
    const target = { x: start.x + way[0] * 1.25, y: start.y, z: start.z + way[1] * 1.25 }
    for (let i = 1; i <= 5; i++) {
      const t = i / 5
      await bot.moveTo(start.x + (target.x - start.x) * t, start.y, start.z + (target.z - start.z) * t, { yaw: 30, pitch: 10 })
      await sleep(40)
    }
    // Wait a couple of server ticks; a correcting teleport to somewhere else means rubber-banding.
    await sleep(1200)
    assert(!bot.conn.ended && !bot.connectionError, 'connection ended after movement')
    const corrections = bot.packets.slice(mark).filter(p => p.state === 'play' && p.name === 'player_position' && p.decoded)
    // Accept a tiny tolerance snap near the requested position.
    const back = corrections.map(c => c.decoded).find(d => Math.abs(d.x - target.x) > 0.5 || Math.abs(d.z - target.z) > 0.5)
    if (!back) return `moved ${(target.x - start.x).toFixed(2)},0,${(target.z - start.z).toFixed(2)}; corrections=${corrections.length}${sure ? '' : ', past plants'}`
    refused = `server rubber-banded player to ${back.x},${back.y},${back.z} (target ${target.x},${target.y},${target.z})`
    if (sure) throw new Error(refused)
  }
  throw new Error(`no direction works: ${refused}`)
}

export const scenarios = [
  { name: 'status_ping', run: status_ping },
  { name: 'legacy_ping', run: legacy_ping },
  { name: 'offline_login', run: offline_login },
  { name: 'compression', run: compression },
  { name: 'encrypted_login', run: encrypted_login },
  { name: 'registry_tags', run: registry_tags },
  { name: 'chunk_sections', run: chunk_sections },
  { name: 'keep_alive', run: keep_alive, keepAlive: true },
  { name: 'movement', run: movement_real },
  { name: 'two_clients', run: two_clients },
  { name: 'chat', run: chat },
  { name: 'chat_rules', run: chat_rules },
  { name: 'command_help', run: command_help },
  { name: 'dig_block', run: dig_block },
  { name: 'place_block', run: place_block },
  { name: 'creative_slot', run: creative_slot },
  { name: 'time_updates', run: time_update },
  { name: 'respawn', run: respawn },
  { name: 'malformed_input', run: malformed_input }
]
