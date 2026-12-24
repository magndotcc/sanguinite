#!/usr/bin/env node
// The Nether and the End on the real binary, with terrain made by the server: node pkg/bmc/testing/travel.mjs [test ...]
import assert from 'assert/strict'
import fs from 'fs'
import { decodeLevelChunk, chunkBlock, validateChunkSections } from '../../../tools/bot/lib/chunks.mjs'
import { join, runTests, until_ } from './client.mjs'
import { Server, sleep } from './server.mjs'

const BLOCKS = JSON.parse(fs.readFileSync(process.env.BMC_BLOCKS || '/tmp/mc-ref-26/generated/reports/blocks.json', 'utf8'))
/** The states of a block, by its name. */
const states = name => new Set(BLOCKS['minecraft:' + name].states.map(s => s.id))
const [NETHERRACK, BEDROCK, END_STONE, PORTAL, OBSIDIAN] = ['netherrack', 'bedrock', 'end_stone', 'nether_portal', 'obsidian'].map(states)
const MUSHROOMS = states('brown_mushroom').union(states('red_mushroom'))
const props = { 'level-type': 'minecraft:normal', 'level-seed': '42', 'view-distance': '6', gamemode: 'creative' }

const isRespawn = p => p.state === 'play' && p.name === 'respawn'
const respawned = (b, mark) => b.packets.slice(mark).find(isRespawn)?.decoded
/** How many chunks a player had before the last journey: `chunks` from there on are of the new level. */
const chunksBefore = b => b.packets.slice(0, b.packets.findLastIndex(isRespawn)).filter(p => p.state === 'play' && p.name === 'level_chunk_with_light').length
/** The chunks a player got since `from`, decoded, by place. */
function chunksOf (b, from = 0) {
  const out = new Map()
  for (const c of b.chunks.slice(from)) { const d = decodeLevelChunk(c.payload); validateChunkSections(d); out.set(`${d.x},${d.z}`, d) }
  return out
}
function count (chunk, set, sections = chunk.sections) {
  let n = 0
  for (const s of sections) for (let i = 0; i < 4096; i++) if (set.has(s.blocks.valueAt(i))) n++
  return n
}
/** Sends a player somewhere with the console and gives the chunks of that place. */
async function go (s, b, dim, x, y, z, least) {
  const mark = b.mark()
  s.type(`execute in minecraft:${dim} run tp ${b.name} ${x} ${y} ${z}`)
  await until_(() => respawned(b, mark), 5000, 'the respawn packet')
  assert.equal(respawned(b, mark).spawn.dimension, 'minecraft:' + dim)
  const had = chunksBefore(b)
  await until_(() => b.chunks.length - had >= least, 30000, `${least} chunks of ${dim}`)
  assert.deepEqual([b.lastPosition.x, b.lastPosition.y, b.lastPosition.z], [x, y, z])
  return chunksOf(b, had)
}

const tests = {
  async terrain () {
    const s = await new Server('travel-terrain').start({ props })
    const b = await join(s.port, 'Walker', { until: b => b.joined })
    const nether = await go(s, b, 'the_nether', 8.5, 70, 8.5, 100)
    for (const c of nether.values()) {
      assert.equal(c.sections.length, 16)
      // Floor and roof are bedrock.
      const [floor, roof] = [count(c, BEDROCK, [c.sections[0]]), count(c, BEDROCK, [c.sections[7]])]
      assert(floor > 256 && floor < 5 * 256 && roof > 256 && roof < 5 * 256, `bedrock ${floor} and ${roof}`)
      // Mushrooms grow on it, and in vanilla too.
      const over = c.sections.slice(8)
      assert.equal(count(c, MUSHROOMS, over), over.reduce((n, x) => n + x.nonEmpty, 0), 'something over the roof')
    }
    assert([...nether.values()].reduce((n, c) => n + count(c, NETHERRACK), 0) > 100 * 10000)
    const end = await go(s, b, 'the_end', 8.5, 100, 8.5, 100)
    for (const c of end.values()) assert.equal(c.sections.length, 16)
    assert(count(end.get('0,0'), END_STONE) > 1000 && [...end.values()].every(c => count(c, NETHERRACK) === 0))
    const home = await go(s, b, 'overworld', 8.5, 120, 8.5, 100)
    for (const c of home.values()) assert.equal(c.sections.length, 24)
    assert(!/WARN|ERROR/.test(s.log.replace(/.*(OFFLINE|authenticate|hacker|online-mode).*/g, '')), s.log)
    assert.equal((await s.stop()).code, 0)
  },

  /** Many mobs on every kind of ground: on 24 Dec one that stood on a block without sounds stopped the whole server. */
  async crowd () {
    const s = await new Server('travel-crowd').start({ props })
    const b = await join(s.port, 'Walker', { until: b => b.joined })
    await go(s, b, 'the_nether', 8.5, 100, 8.5, 60)
    for (let k = 0; k < 3; k++) {
      await sleep(4000)
      const x = 8 + k * 60
      s.type(`execute in minecraft:the_nether run tp Walker ${x} 100 8`)
      for (let i = 0; i < 40; i++) s.type(`execute in minecraft:the_nether run summon ${['zombified_piglin', 'zombie', 'cow', 'piglin'][i % 4]} ${x + i % 9 - 4} ${70 + i % 5 * 8} ${8 + i % 7}`)
    }
    await sleep(4000)
    assert.equal((await s.stop()).code, 0, s.log.slice(-1500))
  },

  async portal () {
    const s = await new Server('travel-portal').start({ props })
    const b = await join(s.port, 'Walker', { until: b => b.joined })
    await go(s, b, 'the_end', 8.5, 100, 8.5, 20)
    await go(s, b, 'overworld', 100.5, 150, 100.5, 60)
    s.type('fill 99 149 100 102 153 100 minecraft:obsidian')
    s.type('fill 100 150 100 101 152 100 minecraft:air')
    s.type('setblock 100 150 100 minecraft:fire')
    const [mark, since] = [b.mark(), Date.now()]
    await until_(() => respawned(b, mark), 20000, 'the way through the portal')
    const took = Date.now() - since
    const r = respawned(b, mark)
    assert.equal(r.spawn.dimension, 'minecraft:the_nether')
    const had = chunksBefore(b)
    await until_(() => b.chunks.length - had >= 60, 20000, 'chunks')
    // The new portal is in the chunk that is sent, and the player in it.
    const p = b.lastPosition
    assert(Math.abs(p.x) < 40 && Math.abs(p.z) < 40, `${p.x} ${p.z}`)
    const c = chunksOf(b, had).get(`${Math.floor(p.x / 16)},${Math.floor(p.z / 16)}`)
    const [x, y, z] = [Math.floor(p.x), Math.floor(p.y), Math.floor(p.z)]
    assert(PORTAL.has(chunkBlock(c, x, y, z, 0)) && OBSIDIAN.has(chunkBlock(c, x, y - 1, z, 0)), 'no portal where the player is')
    console.log(`  through the portal in ${took} ms, terrain and all`)
    assert.equal((await s.stop()).code, 0)
  }
}
await runTests(tests)
