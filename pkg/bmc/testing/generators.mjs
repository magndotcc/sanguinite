#!/usr/bin/env node
// What new worlds are made of, `level-type` and `generator-settings`: node pkg/bmc/testing/generators.mjs [name...]
// The settings, the log and what is saved are compared with vanilla's own classes, recorded by pkg/mcgen/tools/Dimensions.java.
import assert from 'assert/strict'
import fs from 'fs'
import os from 'os'
import path from 'path'
import zlib from 'zlib'
import { Bot } from '../../../tools/bot/bot.mjs'
import { decodeLevelChunk, chunkBlock } from '../../../tools/bot/lib/chunks.mjs'
import { Server, sleep } from './server.mjs'

const FIXTURES = process.env.BMC_FIXTURES || path.join(os.homedir(), '.cache/bmc-ref/fixtures')
const lines = fs.readFileSync(path.join(FIXTURES, 'mcgen/dimensions.txt'), 'utf8').split('\n')
const recorded = []
for (let i = 0; i + 5 < lines.length; i += 6) {
  recorded.push({ height: Number(lines[i].split(' ')[0]), type: lines[i + 1], settings: lines[i + 2], log: lines[i + 3], dimensions: JSON.parse(lines[i + 4]) })
}
assert.equal(recorded.length, 417)
const blocks = JSON.parse(fs.readFileSync(process.env.BMC_BLOCKS || '/tmp/mc-ref-26/generated/reports/blocks.json'))
const state = name => blocks[name].states.find(x => x.default).id
const until = async (f, ms, what) => { const end = Date.now() + ms; while (!f()) { if (Date.now() > end) throw new Error('timed out waiting for ' + what); await sleep(5) } }

/** NBT as plain values; bytes are true and false. */
function readNbt (b) {
  let at = 0
  const text = () => { const n = b.readUInt16BE(at); at += 2 + n; return b.toString('utf8', at - n, at) }
  const read = t => {
    switch (t) {
      case 1: return b.readInt8(at++) !== 0
      case 2: at += 2; return b.readInt16BE(at - 2)
      case 3: at += 4; return b.readInt32BE(at - 4)
      case 4: at += 8; return b.readBigInt64BE(at - 8)
      case 5: at += 4; return b.readFloatBE(at - 4)
      case 6: at += 8; return b.readDoubleBE(at - 8)
      case 8: return text()
      case 9: { const k = b[at++]; const n = b.readInt32BE(at); at += 4; return Array.from({ length: n }, () => read(k)) }
      case 10: { const o = {}; for (;;) { const k = b[at++]; if (k === 0) return o; const name = text(); o[name] = read(k) } }
      default: throw new Error('tag ' + t)
    }
  }
  const t = b[at++]; text()
  return read(t)
}
const savedIn = s => readNbt(zlib.gunzipSync(fs.readFileSync(path.join(s.dir, 'world/data/minecraft/world_gen_settings.dat')))).data

/** The chunks a player is sent, and where the player stands. */
async function look (s, name, view) {
  const b = new Bot({ port: s.port, name, viewDistance: view })
  await b.login()
  await until(() => b.chunks.length >= (2 * view - 1) ** 2, 15000, 'chunks')
  const login = b.packets.find(p => p.name === 'login').decoded
  const chunks = b.chunks.map(c => ({ x: c.payload.readInt32BE(0), z: c.payload.readInt32BE(4), chunk: decodeLevelChunk(c.payload) }))
  const y = b.lastPosition.y
  b.close()
  return { chunks, login, y }
}
const complaints = s => s.log.split('\n').map(l => /\b(WARN|ERROR)\b\]?:? (.*)/.exec(l)).filter(Boolean).map(m => m[1] + ' ' + m[2]).filter(l => /biome, defaulting|level-type|MapLike|registry key|Not a|Sum of/.test(l))

/** Starts a world with recorded settings and again with others, and compares both with what vanilla makes of them. */
async function play (name, r) {
  const s = new Server('generators-' + name)
  await s.start({ props: { 'level-type': r.type, 'generator-settings': r.settings, 'generate-structures': 'false', 'view-distance': 3 } })
  assert.deepEqual(complaints(s), r.log ? r.log.split('\t') : [], 'the log')
  const first = await look(s, 'First', 3)
  assert.equal((await s.stop()).code, 0)
  const saved = savedIn(s)
  assert.deepEqual(saved.dimensions, r.dimensions, 'what is saved')
  assert.equal(saved.generate_structures, false)
  assert.equal(saved.bonus_chest, false)
  // The settings no longer matter to a world that is there.
  const file = path.join(s.dir, 'server.properties')
  fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replace(/^level-type=.*/m, 'level-type=minecraft:amplified').replace(/^generator-settings=.*/m, 'generator-settings={}').replace(/^view-distance=.*/m, 'view-distance=6'))
  await s.start({ keep: true })
  assert.deepEqual(complaints(s), [], 'the log of the second start')
  const second = await look(s, 'Second', 6)
  assert.equal((await s.stop()).code, 0)
  assert.deepEqual(savedIn(s), saved, 'saved again')
  return { first, second, saved }
}

/** Every layer of every chunk there is, which only works for worlds without features. */
function checkLayers (r, seen) {
  const settings = r.dimensions['minecraft:overworld'].generator.settings
  const layers = settings.layers.flatMap(l => Array(l.height).fill(state(l.block))).slice(0, 384)
  for (const { x, z, chunk } of seen.chunks) {
    for (let y = -64; y < 320; y++) assert.equal(chunkBlock(chunk, x * 16 + (y & 15), y, z * 16 + 5), layers[y + 64] ?? 0, `chunk ${x} ${z}, y ${y}`)
  }
}

const own = text => recorded.find(r => r.type === 'minecraft:flat' && r.settings === text) ?? assert.fail('not recorded: ' + text)
const presets = recorded.slice(60, 69)
const plain = r => { const g = r.dimensions['minecraft:overworld'].generator.settings; return !g.features && !g.lakes }
const tests = {
  async no_settings () {
    const r = own('{}')
    const { first, second } = await play('none', r)
    checkLayers(r, first); checkLayers(r, second)
    assert.equal(first.y, -60)
    assert.equal(first.login.spawn.isFlat, true)
  },
  async wrong_layer_is_left_out () {
    const r = own('{"layers":[{"block":"stone","height":1},{"block":"stoned","height":2},{"block":"dirt","height":3}]}')
    const { first, second } = await play('wrong', r)
    checkLayers(r, first); checkLayers(r, second)
  },
  async nothing_at_all () {
    // No ground: players start at the height the generator says.
    const r = own('{"layers":[]}')
    const { first } = await play('empty', r)
    checkLayers(r, first)
  },
  async flat_in_all_dimensions () {
    const r = recorded.find(r => r.type === 'flat_all_dimensions')
    const { first, second } = await play('all', r)
    checkLayers(r, first); checkLayers(r, second)
  },
  async a_world_that_is_not_flat_stays_so () {
    const { first } = await play('normal', recorded.find(r => r.type === 'large_biomes'))
    assert.equal(first.login.spawn.isFlat, false)
  }
}
for (let i = 0; i < presets.length; i++) {
  tests['preset_' + (i + 1)] = async () => {
    const r = presets[i]
    const { first, second } = await play('preset-' + (i + 1), r)
    if (plain(r)) { checkLayers(r, first); checkLayers(r, second) }
    // With features the ground's lowest layers are still as they were laid.
    const lowest = state(r.dimensions['minecraft:overworld'].generator.settings.layers[0].block)
    for (const seen of [first, second]) for (const { x, z, chunk } of seen.chunks) if (lowest) assert.equal(chunkBlock(chunk, x * 16 + 3, -64, z * 16 + 9), lowest)
  }
}

const pick = process.argv.slice(2)
const chosen = Object.entries(tests).filter(([n]) => !pick.length || pick.includes(n))
const t0 = Date.now()
let failed = 0
const left = [...chosen]
await Promise.all(Array.from({ length: Number(process.env.BMC_AT_ONCE || 4) }, async () => {
  while (left.length) {
    const [name, run] = left.shift()
    const from = Date.now()
    try { await run(); console.log(`PASS ${name} (${Date.now() - from} ms)`) } catch (e) { failed++; console.log(`FAIL ${name}: ${String(e.message).slice(0, 700)}`) }
  }
}))
console.log(`${chosen.length - failed} / ${chosen.length} passed in ${Date.now() - t0} ms`)
process.exit(failed ? 1 : 0)
