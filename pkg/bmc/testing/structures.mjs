#!/usr/bin/env node
// Structures as players meet them, in generated worlds: node pkg/bmc/testing/structures.mjs [group or test ...]
// Groups: villages temples deep small camps nether end spawns visits animals search; each takes about a minute at most. What is in them is compared with what vanilla's
// own classes place there, recorded by record_structures.mjs and record_animals.mjs; with BMC_FOUND=DIR it is written there instead, for the recorder.
import assert from 'assert/strict'
import fs from 'fs'
import os from 'os'
import path from 'path'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { join, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { Server, freePort, sleep } from './server.mjs'
import { savedChunk } from './world_files.mjs'

const FIXTURES = path.join(process.env.BMC_FIXTURES || path.join(os.homedir(), '.cache/bmc-ref/fixtures'), 'bmc/structures')
const [SEED, W, N, E] = ['42', 'overworld', 'the_nether', 'the_end']
/** Name, structure, dimension, the chunk it starts in, whether it is looked for from there and not from the middle of the world, and the world's seed. */
const PLACES = {
  villages: [
    ['village_plains', 'village_plains', W, 41, -19], ['village_desert', 'village_desert', W, -100, -112], ['village_savanna', 'village_savanna', W, 14, 140],
    ['village_snowy', 'village_snowy', W, 364, -29, true], ['village_taiga', 'village_taiga', W, 53, -55], ['village_zombie', 'village_plains', W, 3, -368, true]],
  temples: [
    ['pillager_outpost', 'pillager_outpost', W, 86, -46], ['igloo', 'igloo', W, 306, -26], ['igloo_basement', 'igloo', W, 208, -305, true],
    ['swamp_hut', 'swamp_hut', W, -17, 22], ['desert_pyramid', 'desert_pyramid', W, -86, -110], ['jungle_pyramid', 'jungle_pyramid', W, -85, 180],
    ['monument', 'monument', W, 49, -11], ['mansion', 'mansion', W, -288, 436]],
  deep: [
    ['ancient_city', 'ancient_city', W, 51, -47], ['trial_chambers', 'trial_chambers', W, 17, 7], ['stronghold', 'stronghold', W, 107, 48],
    ['trail_ruins', 'trail_ruins', W, 2, -34], ['mineshaft', 'mineshaft', W, 4, 0], ['buried_treasure', 'buried_treasure', W, -39, -14]],
  small: [
    ['shipwreck', 'shipwreck', W, 12, 28], ['shipwreck_beached', 'shipwreck_beached', W, 40, 55], ['ocean_ruin_cold', 'ocean_ruin_cold', W, 3, 10],
    ['ocean_ruin_warm', 'ocean_ruin_warm', W, -54, -78], ['ruined_portal', 'ruined_portal', W, -19, -38], ['ruined_portal_desert', 'ruined_portal_desert', W, -99, -117],
    ['ruined_portal_jungle', 'ruined_portal_jungle', W, 47, 97], ['ruined_portal_mountain', 'ruined_portal_mountain', W, -79, -71],
    ['ruined_portal_ocean', 'ruined_portal_ocean', W, 16, 22], ['ruined_portal_swamp', 'ruined_portal_swamp', W, -19, 11], ['abandoned_camp_forest', 'abandoned_camp_forest', W, -73, 41]],
  nether: [
    ['fortress', 'fortress', N, 0, 0], ['nether_fossil', 'nether_fossil', N, -12, 0], ['ruined_portal_nether', 'ruined_portal_nether', N, 16, 22],
    ['bastion_housing', 'bastion_remnant', N, -21, 47], ['bastion_treasure', 'bastion_remnant', N, -26, 130, true], ['bastion_stable', 'bastion_remnant', N, -13, -203, true]],
  // Those that the first world has none of nearby.
  camps: [
    ['mineshaft_mesa', 'mineshaft_mesa', W, -71, -92, true, '3'], ['camp_bamboo_jungle', 'abandoned_camp_bamboo_jungle', W, 352, 160, true, '3'],
    ['camp_birch_forest', 'abandoned_camp_birch_forest', W, -13, -139, true, '3'], ['camp_cherry_grove', 'abandoned_camp_cherry_grove', W, 501, -403, true, '3'],
    ['camp_dappled_forest', 'abandoned_camp_dappled_forest', W, 97, -129, true, '3'], ['camp_flower_forest', 'abandoned_camp_flower_forest', W, 88, -102, true, '3'],
    ['camp_meadow', 'abandoned_camp_meadow', W, 62, 7, true, '3'], ['camp_old_growth_birch_forest', 'abandoned_camp_old_growth_birch_forest', W, 153, -87, true, '3'],
    ['camp_old_growth_pine_taiga', 'abandoned_camp_old_growth_pine_taiga', W, 224, 85, true, '3'], ['camp_old_growth_spruce_taiga', 'abandoned_camp_old_growth_spruce_taiga', W, 82, 4, true, '3'],
    ['camp_pale_garden', 'abandoned_camp_pale_garden', W, 15, 209, true, '3'], ['camp_savanna', 'abandoned_camp_savanna', W, -68, -73, true, '3'],
    ['camp_snowy_taiga', 'abandoned_camp_snowy_taiga', W, 120, 50, true, '3'], ['camp_sparse_jungle', 'abandoned_camp_sparse_jungle', W, -52, 7, true, '3'],
    ['camp_swamp', 'abandoned_camp_swamp', W, 10, -73, true, '3'], ['camp_taiga', 'abandoned_camp_taiga', W, 114, 170, true, '3'],
    ['camp_windswept_forest', 'abandoned_camp_windswept_forest', W, 27, -107, true, '3'], ['camp_wooded_badlands', 'abandoned_camp_wooded_badlands', W, 279, -163, true, '3']],
  end: [['end_city', 'end_city', E, -56, -35], ['end_city_ship', 'end_city', E, 8, 145, true]]
}

/** A generated world with RCON; `say` runs a command there and may take its time. */
async function open (name, { props = {}, keep = false, seed = SEED } = {}) {
  const s = new Server(name)
  const port = keep ? Number(/^rcon.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, props: { 'level-type': 'minecraft:normal', 'level-seed': seed, difficulty: 'normal', gamemode: 'creative', 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', ...props } })
  const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
  let n = 10
  s.say = async line => {
    const at = r.got.length; r.s.write(Rcon.packet(++n, 2, line))
    await until_(() => r.got.length > at || r.closed, 20000, 'an answer to ' + line)
    if (!r.got[at]) throw new Error(`the server is gone after ${line}: ${s.log.slice(-900)}`)
    return r.got[at].text
  }
  return s
}
const dimension = (s, dim) => path.join(s.dir, 'world/dimensions/minecraft', dim)
/** Has the chunks of `[x0, z0, x1, z1]` made and saved, and lets go of them again unless they are to stay. */
async function made (s, dim, [x0, z0, x1, z1], stay = false) {
  const area = [x0, z0, x1, z1].map(v => v * 16).join(' '), at = `execute in minecraft:${dim} `
  await s.say(`${at}run forceload add ${area}`)
  for (const [x, z] of [[x0, z0], [x1, z1], [x0, z1], [x1, z0]]) await until_(async () => /passed/.test(await s.say(`${at}if loaded ${x * 16} 64 ${z * 16}`)), 20000, `chunk ${x} ${z}`)
  await sleep(200); await s.say('save-all flush')
  if (!stay) await s.say(`${at}run forceload remove ${area}`)
}
/** Finds a structure with /locate and gives its start, as it is saved. */
async function found (s, [, id, dim, cx, cz, there]) {
  const from = there ? `${cx * 16} 64 ${cz * 16}` : '0 64 0'
  const answer = await s.say(`execute in minecraft:${dim} positioned ${from} run locate structure minecraft:${id}`)
  // Buried treasure is said to be in the middle of its chunk.
  const at = /is at \[(-?\d+), ~, (-?\d+)\]/.exec(answer); assert.deepEqual([at?.[1] >> 4, at?.[2] >> 4], [cx, cz], answer)
  await made(s, dim, [cx, cz, cx, cz])
  const start = savedChunk(path.join(dimension(s, dim), 'region'), cx, cz)?.structures?.starts?.['minecraft:' + id]
  assert.ok(start?.Children?.length, 'no start is saved')
  const boxes = start.Children.map(p => p.BB)
  return { boxes, box: [0, 1, 2].map(i => Math.min(...boxes.map(b => b[i]))).concat([3, 4, 5].map(i => Math.max(...boxes.map(b => b[i])))) }
}
const plain = v => JSON.parse(JSON.stringify(v, (k, x) => typeof x === 'bigint' ? x + 'L' : x))
/** The block entities and entities saved in chunks. */
function contents (s, dim, [x0, z0, x1, z1]) {
  const out = []
  for (let x = x0; x <= x1; x++) for (let z = z0; z <= z1; z++) {
    const c = savedChunk(path.join(dimension(s, dim), 'region'), x, z)
    assert.match(c?.status ?? c?.Status ?? 'none', /^(minecraft:)?full$/, `chunk ${x} ${z}`)
    out.push(plain({ x, z, tiles: c.block_entities ?? [], mobs: savedChunk(path.join(dimension(s, dim), 'entities'), x, z)?.Entities ?? [] }))
  }
  return out
}

/** What differs between vanilla's value and ours, as lines. */
function differ (want, got, at = '', out = []) {
  if (typeof want === 'number' && typeof got === 'number') { if (Math.abs(want - got) > 1e-6) out.push(`${at}: ${got}, not ${want}`); return out }
  if (want && got && typeof want === 'object' && typeof got === 'object' && Array.isArray(want) === Array.isArray(got)) {
    for (const k of new Set([...Object.keys(want), ...Object.keys(got)])) differ(want[k], got[k], `${at}.${k}`, out)
    return out
  }
  if (want !== got) out.push(`${at}: ${JSON.stringify(got)?.slice(0, 120)}, not ${JSON.stringify(want)?.slice(0, 120)}`)
  return out
}
/** Whom `Zombie.handleAttributes` gives bonuses from their own random, which starts from the clock. */
const ZOMBIES = new Set(['minecraft:zombie', 'minecraft:zombie_villager', 'minecraft:husk', 'minecraft:drowned', 'minecraft:zombified_piglin'])
/** An entity without what vanilla draws from the clock, its attributes by name. */
function known ({ UUID, attributes, ...e }) {
  const out = { ...e, Rotation: e.Rotation?.map(r => ((r % 360) + 360) % 360) }
  if (attributes && !ZOMBIES.has(e.id)) out.attributes = Object.fromEntries(attributes.map(a => [a.id, a]))
  // Vanilla was recorded before the chunk's mobs are read back, which leaves nobody more health than they can have.
  const most = attributes?.find(a => a.id === 'minecraft:max_health')
  if (most && !most.modifiers?.length && !ZOMBIES.has(e.id)) out.Health = Math.min(e.Health, most.base)
  // Nobody turns a new shulker: it keeps the way it was made with, from its own random.
  if (e.id === 'minecraft:shulker') delete out.Rotation
  return out
}
/** What features place besides structures: these are more than was recorded. */
const FEATURES = /^minecraft:(sculk_|potent_sulfur|bee_nest|beehive|mob_spawner|creaking_heart)|simple_dungeon/
/** Animals of a new chunk, which the recording lacks as well. */
const ANIMALS = new Set('cow pig sheep chicken horse donkey rabbit wolf fox goat llama camel strider frog turtle polar_bear mooshroom parrot ocelot panda armadillo'.split(' ').map(n => 'minecraft:' + n))
const kind = t => t.id + (t.LootTable ? ' ' + t.LootTable : '')

/** A desert pyramid's depth comes from the random of whichever of its chunks is made first, and with it the seeds of its chests and which sand
 *  is suspicious: the recording made each chunk first. Here the four chests stand where vanilla's do, all as deep, and 5 to 8 blocks of sand hide something. */
function comparePyramid (recorded, ours) {
  const all = l => l.flatMap(c => c.tiles), chests = l => all(l).filter(t => t.LootTable === 'minecraft:chests/desert_pyramid').sort((a, b) => a.x - b.x || a.z - b.z)
  const [want, got] = [chests(recorded), chests(ours)]
  assert.equal(got.length, 4); const by = got[0].y - want[0].y
  assert.ok(Math.abs(by) <= 2, `${by} blocks off`)
  for (const [i, t] of want.entries()) { const { LootTableSeed: a, ...x } = t, { LootTableSeed: b, ...y } = got[i]; assert.deepEqual(differ({ ...x, y: x.y + by, keepPacked: 0 }, y), []); assert.ok(b) }
  const sand = all(ours).filter(t => t.id === 'minecraft:brushable_block')
  assert.ok(sand.length >= 5 && sand.length <= 8, `${sand.length} suspicious blocks`); for (const t of sand) assert.equal(t.LootTable, 'minecraft:archaeology/desert_pyramid')
  return { tiles: all(recorded).length, mobs: 0 }
}

function compare (name, recorded, ours) {
  if (name === 'desert_pyramid') return comparePyramid(recorded, ours)
  const wrong = [], had = { tiles: 0, mobs: 0 }
  for (const want of recorded) {
    const got = ours.find(c => c.x === want.x && c.z === want.z)
    assert.ok(got, `chunk ${want.x} ${want.z} is missing`)
    const left = [...got.tiles]
    for (const t of want.tiles) {
      had.tiles++
      // Sculk spreads over what is in the chunks around, so it depends on which of them were made first.
      if (/:sculk_/.test(t.block ?? t.id)) continue
      const i = left.findIndex(o => o.x === t.x && o.y === t.y && o.z === t.z)
      if (i < 0) { wrong.push(`no ${t.block ?? kind(t)} at ${t.x} ${t.y} ${t.z}`); continue }
      // Vanilla puts a stand-in for a block entity nobody has asked for yet.
      if (t.id === 'DUMMY') { const [o] = left.splice(i, 1); if (o.id !== t.block) wrong.push(`${o.id} at ${t.x} ${t.y} ${t.z}, not ${t.block}`); continue }
      // A saved chunk says so of each, `LevelChunk.getBlockEntityNbtForSaving`; the recorded one was never saved.
      for (const line of differ({ ...t, keepPacked: 0 }, left.splice(i, 1)[0])) wrong.push(`${kind(t)} at ${t.x} ${t.y} ${t.z}${line}`)
    }
    // A banner on a wall in the next chunk stays only if that one was made first.
    for (const t of left) if (!FEATURES.test(t.id) && !FEATURES.test(t.LootTable ?? '') && !/banner/.test(t.id)) wrong.push(`${kind(t)} at ${t.x} ${t.y} ${t.z} is too much`)
    const others = got.mobs.map(known)
    for (const e of want.mobs.map(known)) {
      had.mobs++
      const i = others.findIndex(o => o.id === e.id && Math.hypot(...o.Pos.map((p, k) => p - e.Pos[k])) < 1e-6)
      if (i < 0) { wrong.push(`no ${e.id} at ${e.Pos}`); continue }
      for (const line of differ(e, others.splice(i, 1)[0])) wrong.push(`${e.id} at ${e.Pos}${line}`)
    }
    for (const e of others) if (!ANIMALS.has(e.id) && !/mineshaft/.test(e.LootTable ?? '')) wrong.push(`${e.id} at ${e.Pos} is too much`)
  }
  assert.deepEqual(wrong.slice(0, 12), [], `${name}: ${wrong.length} differences`)
  return had
}

/** One structure: found, made, compared with vanilla's, and the same after a restart. */
async function whole (place) {
  const [name, id, dim, cx, cz, , seed = SEED] = place
  let s = await open('structures-' + name, { seed }); await s.say('tick freeze')
  const { box } = await found(s, place)
  const area = [box[0], box[2], box[3], box[5]].map(v => v >> 4)
  await made(s, dim, area)
  const ours = contents(s, dim, area)
  if (process.env.BMC_FOUND) {
    fs.mkdirSync(process.env.BMC_FOUND, { recursive: true })
    fs.writeFileSync(path.join(process.env.BMC_FOUND, name + '.json'), JSON.stringify({ name, id, dim, seed, chunks: ours.map(({ x, z, tiles, mobs }) => ({ x, z, full: tiles.length + mobs.length > 0 })) }))
  } else {
    const file = path.join(FIXTURES, name + '.json')
    assert.ok(fs.existsSync(file), `${file} is missing: record_structures.mjs makes it`)
    const recorded = JSON.parse(fs.readFileSync(file, 'utf8')); assert.ok(recorded.chunks.length > 0)
    const had = compare(name, recorded.chunks, ours)
    assert.deepEqual(had, recorded.count, 'what was compared')
    console.log(`${name}: ${had.tiles} block entities and ${had.mobs} entities in ${recorded.chunks.length} chunks`)
  }
  assert.equal((await s.stop()).code, 0)
  s = await open('structures-' + name, { keep: true }); await s.say('tick freeze')
  await made(s, dim, area)
  const by = l => l.map(c => ({ ...c, tiles: [...c.tiles].sort((a, b) => a.y - b.y || a.z - b.z || a.x - b.x), mobs: [...c.mobs].sort((a, b) => String(a.UUID).localeCompare(String(b.UUID))) }))
  const lines = differ(by(ours), by(contents(s, dim, area)))
  assert.deepEqual(lines.slice(0, 12), [], `${name}: ${lines.length} differences after a restart`)
  assert.equal((await s.stop()).code, 0)
}

const inside = (p, b) => [0, 1, 2].every(i => p[i] >= b[i] && p[i] < b[i + 3] + 1)
/** Lets mobs come around a structure until `ready` or for so many seconds' worth of ticks at five times the speed, however long a busy machine takes for them, and gives those that did.
 *  `rare`: whoever comes needs the dark and has little room: it is night, and in every tick whoever is outside goes, or they would fill the level. */
async function comers (place, above, ready, seconds, rare = null) {
  const [name, , dim] = place
  const s = await open('structures-spawns-' + name, { props: { 'view-distance': '8', 'simulation-distance': '8' } })
  await s.say('gamerule spawn_mobs false'); await s.say('gamerule advance_time false'); await s.say(`time set ${rare ? 'midnight' : 'noon'}`)
  const { box, boxes } = await found(s, place)
  const b = await join(s.port, 'Anna', { until: b => b.joined }); b.record = false
  const mid = [0, 1, 2].map(i => (box[i] + box[i + 3]) >> 1)
  const area = [(mid[0] >> 4) - 8, (mid[2] >> 4) - 8, (mid[0] >> 4) + 8, (mid[2] >> 4) + 8]
  await s.say(`execute in minecraft:${dim} run tp Anna ${mid[0]} ${box[4] + above} ${mid[2]}`)
  await until_(async () => /passed/.test(await s.say(`execute in minecraft:${dim} if loaded ${mid[0]} 64 ${mid[2]}`)), 20000, 'the place'); await sleep(4000)
  // Whoever came with the structure doesn't count.
  await s.say('execute as @e[type=!player] run tag @s add old')
  if (rare) {
    const [x, y, z] = [mid[0], box[4] + above + 10, mid[2]]
    const block = (x, line) => s.say(`setblock ${x} ${y} ${z} repeating_command_block{auto:1b,Command:"${line}"}`)
    assert.match(await block(x, `tag @e[type=!player,x=${box[0]},y=${box[1]},z=${box[2]},dx=${box[3] - box[0]},dy=${box[4] - box[1]},dz=${box[5] - box[2]}] add came`), /Changed/)
    assert.match(await block(x + 1, 'kill @e[type=!player,tag=!old,tag=!came]'), /Changed/)
  }
  await s.say('gamerule spawn_mobs true'); await s.say('tick rate 100')
  const ticks = async () => Number(/\d+/.exec(await s.say('time query gametime'))[0]), end = await ticks() + seconds * 100; let mobs = []
  for (;;) {
    await sleep(2500)
    await s.say('tick freeze'); await s.say('save-all flush')
    for (let x = area[0]; x <= area[2]; x++) for (let z = area[1]; z <= area[3]; z++) for (const e of savedChunk(path.join(dimension(s, dim), 'entities'), x, z)?.Entities ?? []) if (!e.Tags?.includes('old')) mobs.push(e)
    if (ready(mobs, box, boxes) || await ticks() > end) break
    // Others would fill the level.
    await s.say(rare ? `kill @e[type=!player,type=!${rare},tag=!old]` : 'kill @e[type=!player,tag=!old]'); mobs = []; await s.say('tick unfreeze')
  }
  await s.stop(); b.close()
  return { mobs, box, boxes }
}
const spot = name => Object.values(PLACES).flat().find(p => p[0] === name)
const all = (mobs, id) => mobs.filter(e => e.id === 'minecraft:' + id)

const spawns = {
  async pillagers_come_to_an_outpost () {
    const { mobs, box } = await comers(spot('pillager_outpost'), 25, (m, b) => all(m, 'pillager').filter(e => inside(e.Pos, b)).length >= 5, 25)
    assert.ok(all(mobs, 'pillager').filter(e => inside(e.Pos, box)).length >= 5, `${all(mobs, 'pillager').length} pillagers of ${mobs.length}`)
    for (const e of all(mobs, 'pillager')) assert.ok(JSON.stringify(e.equipment ?? {}).includes('crossbow'), 'a pillager without a crossbow')
  },
  async guardians_come_to_a_monument () {
    const { mobs, box } = await comers(spot('monument'), 20, (m, b) => all(m, 'guardian').filter(e => inside(e.Pos, b)).length >= 10, 25)
    assert.ok(all(mobs, 'guardian').filter(e => inside(e.Pos, box)).length >= 10, `${all(mobs, 'guardian').length} guardians of ${mobs.length}`)
    assert.equal(all(mobs, 'elder_guardian').length, 0, 'elders come only with the monument')
  },
  async witches_come_to_a_hut () {
    // Rare, so it has time, and the others that come meanwhile are taken away: they would fill the level.
    const { mobs, box } = await comers(spot('swamp_hut'), 90, (m, b) => all(m, 'witch').some(e => inside(e.Pos, b)), 40, 'witch')
    assert.ok(all(mobs, 'witch').some(e => inside(e.Pos, box)), `no witch in the hut among ${mobs.length}`)
    assert.deepEqual(mobs.filter(e => inside(e.Pos, box) && !/:(witch|cat)$/.test(e.id)).map(e => e.id), [], 'others in the hut')
  },
  async a_fortress_has_its_own_mobs () {
    const kinds = ['wither_skeleton', 'blaze']
    const { mobs, boxes } = await comers(spot('fortress'), 25, (m, _, boxes) => kinds.every(k => all(m, k).length >= 2 && all(m, k).some(e => boxes.some(b => inside(e.Pos, b)))), 40)
    for (const k of kinds) {
      assert.ok(all(mobs, k).length >= 2, `${all(mobs, k).length} of ${k} among ${mobs.length}`)
      // They come in its pieces, or beside them on its nether bricks.
      assert.ok(all(mobs, k).some(e => boxes.some(b => inside(e.Pos, b))), `no ${k} in a piece`)
    }
  },
  async nobody_comes_to_an_ancient_city () {
    const { mobs, box } = await comers(spot('ancient_city'), 30, m => m.length > 60, 12)
    assert.ok(mobs.length > 20, `only ${mobs.length} around it`)
    assert.deepEqual(mobs.filter(e => inside(e.Pos, box)).map(e => `${e.id} ${e.Pos}`), [])
  },
  async nobody_comes_into_trial_chambers () {
    const { mobs, boxes } = await comers(spot('trial_chambers'), 30, m => m.length > 60, 12)
    assert.ok(mobs.length > 20, `only ${mobs.length} around them`)
    assert.deepEqual(mobs.filter(e => boxes.some(b => inside(e.Pos, b))).map(e => `${e.id} ${e.Pos}`), [])
  }
}

/** A structure with a player in it, who can reach the first thing `wanted` finds; `y` and `z` move them away from it. */
async function visit (name, wanted, { as = name, gamemode = 'survival', y = 0, z = 1, mobs = false } = {}) {
  const place = spot(name), dim = place[2]
  const s = await open('structures-visit-' + as, { props: { gamemode, 'view-distance': '6', 'simulation-distance': '6' } })
  await s.say('gamerule spawn_mobs false')
  const { box } = await found(s, place), area = [box[0], box[2], box[3], box[5]].map(v => v >> 4)
  await made(s, dim, area)
  const chunks = contents(s, dim, area), thing = chunks.flatMap(c => mobs ? c.mobs : c.tiles).find(wanted)
  assert.ok(thing, 'it is not there')
  const [tx, ty, tz] = mobs ? thing.Pos : [thing.x, thing.y, thing.z]
  const b = await join(s.port, 'Anna', { until: b => b.joined })
  await s.say('effect give Anna resistance infinite 4 true'); await s.say('gamerule fall_damage false')
  const mark = b.mark()
  await s.say(`execute in minecraft:${dim} run tp Anna ${mobs ? tx : tx + 0.5} ${ty + y} ${mobs ? tz + z : tz + 0.5 + z}`)
  await until_(() => b.packets.slice(mark).some(p => p.name === 'player_position'), 5000, 'the journey')
  await until_(async () => /passed/.test(await s.say(`execute in minecraft:${dim} if loaded ${Math.floor(tx)} 64 ${Math.floor(tz)}`)), 9000, 'the chunk'); await sleep(1500)
  const at = `execute in minecraft:${dim} `
  return {
    s, b, thing, at,
    data: async (path = '') => s.say(`${at}run data get block ${tx} ${ty} ${tz} ${path}`.trim()),
    use: () => b.send('play', 'use_item_on', P.useItemOn(0, { x: tx, y: ty, z: tz }, 3, 0.5, 0.5, 1, false, false, b.nextSequence())),
    near: async (what, r = 12) => Number(/count: (\d+)/i.exec(await s.say(`${at}positioned ${tx} ${ty} ${tz} if entity @e[type=${what},distance=..${r}]`))?.[1] ?? 0),
    done: async () => { b.close(); assert.equal((await s.stop()).code, 0) }
  }
}
const visits = {
  async a_treasure_chest_is_filled_when_opened () {
    const v = await visit('buried_treasure', t => t.LootTable === 'minecraft:chests/buried_treasure', { y: 1, z: 0 })
    // What it is buried under keeps the lid shut.
    assert.match(await v.data(), /buried_treasure/); await v.s.say(`${v.at}run fill ${v.thing.x} ${v.thing.y + 1} ${v.thing.z} ${v.thing.x} ${v.thing.y + 30} ${v.thing.z} air`)
    const mark = v.b.mark(); v.use()
    await v.b.waitFor(p => p.name === 'open_screen', 4000, mark); await v.b.waitFor(p => p.name === 'container_set_content', 4000, mark)
    const data = await v.data(); assert.match(data, /heart_of_the_sea/); assert.ok(data.split('Slot:').length > 4, data); assert.doesNotMatch(data, /LootTable/)
    await v.done()
  },
  async a_blaze_spawner_works () {
    const v = await visit('fortress', t => t.id === 'minecraft:mob_spawner', { gamemode: 'creative', y: 2, z: 3 })
    assert.match(await v.data(), /blaze/); await v.s.say('tick rate 60')
    await until_(async () => await v.near('blaze', 9) >= 2, 25000, 'two blazes')
    await v.done()
  },
  async a_trial_spawner_starts_with_a_player_and_pays () {
    const v = await visit('trial_chambers', t => t.id === 'minecraft:trial_spawner', { y: 1, z: 0 })
    await v.s.say('gamerule spawn_mobs true')
    let seen; await until_(async () => /current_mobs|registered_players/.test(seen = await v.data()), 12000, 'the trial to begin').catch(async e => { throw new Error(e.message + ' ' + seen + await v.s.say('data get entity Anna Pos')) })
    const kind = /entity: \{id: "minecraft:(\w+)"/.exec(await v.data('spawn_data'))?.[1]; assert.ok(kind, await v.data())
    await until_(async () => await v.near(kind, 16) >= 1, 12000, 'a ' + kind)
    // Whoever comes is beaten, until the reward is due.
    const mark = Date.now(); await v.s.say('tick rate 100')
    await until_(async () => { await v.s.say(`${v.at}run kill @e[type=${kind}]`); await sleep(100); return /passed/.test(await v.s.say(`${v.at}if block ${v.thing.x} ${v.thing.y} ${v.thing.z} trial_spawner[trial_spawner_state=cooldown]`)) || (await v.near('item', 6) > 0 && Date.now() - mark > 2000) }, 30000, 'the end of the trial')
    await v.done()
  },
  async a_vault_opens_once_with_a_key () {
    const v = await visit('trial_chambers', t => t.id === 'minecraft:vault' && !/ominous/.test(JSON.stringify(t)), { as: 'vault', y: 0, z: 1 })
    await v.s.say('give Anna trial_key 2'); await sleep(800); v.use()
    const keys = async () => Number(/count: (\d+)/.exec(await v.s.say('data get entity Anna Inventory[{id:"minecraft:trial_key"}]'))?.[1] ?? 0)
    await until_(async () => await keys() === 1, 4000, 'a key to be used')
    await until_(async () => await v.near('item', 6) > 0 || /rewarded_players/.test(await v.data()), 9000, 'something to come out')
    await sleep(3000); v.use(); await sleep(800); assert.equal(await keys(), 1, 'a second key was taken')
    await v.done()
  },
  async the_elytra_comes_off_its_frame () {
    const v = await visit('end_city_ship', e => e.id === 'minecraft:item_frame', { mobs: true, z: 1 })
    assert.equal(v.thing.Item.id, 'minecraft:elytra')
    const frame = () => [...v.b.entityById].find(([, e]) => e.uuid && Math.hypot(e.x - v.thing.Pos[0], e.y - v.thing.Pos[1], e.z - v.thing.Pos[2]) < 1.2 && !v.b.playerEntities.has(e.uuid))
    // Its packet tells the block it hangs in, not where in there.
    await until_(frame, 5000, 'the frame'); v.b.send('play', 'attack', new Writer().varint(frame()[0]))
    await until_(async () => /elytra/.test(await v.s.say(`${v.at}run data get entity @e[type=item,limit=1,sort=nearest] Item`)) || /elytra/.test(await v.s.say('data get entity Anna Inventory')), 5000, 'the elytra')
    await v.done()
  }
}

/** What a mob draws from its own random, which starts from the clock. */
const OWN = { 'minecraft:chicken': ['EggLayTime'], 'minecraft:turtle': [], 'minecraft:armadillo': ['scute_time'] }
/** A mob with its riders, as `known` gives them. */
const rides = e => { const out = known(e); for (const k of OWN[e.id] ?? []) delete out[k]; if (e.Passengers) out.Passengers = e.Passengers.map(rides); return out }
/** The animals of new chunks, only of those where vanilla makes the same whichever neighbour it decorates first (record_animals.mjs): who, where, and all they drew from the chunk's random: riders, gear, babies, looks, attributes. */
async function animals (name) {
  const file = path.join(FIXTURES, '../animals', name + '.json'); assert.ok(fs.existsSync(file), file + ' is missing')
  const recorded = JSON.parse(fs.readFileSync(file, 'utf8')); assert.ok(recorded.chunks.length > 0)
  const s = await open('animals-' + name, { seed: recorded.seed }); await s.say('tick freeze')
  const wrong = []; let had = 0
  for (const c of recorded.chunks) {
    await made(s, recorded.dim, [c.x, c.z, c.x, c.z])
    const left = contents(s, recorded.dim, [c.x, c.z, c.x, c.z])[0].mobs.map(rides)
    for (const e of c.mobs.map(rides)) {
      had++
      const i = left.findIndex(o => o.id === e.id && Math.hypot(...o.Pos.map((p, k) => p - e.Pos[k])) < 1e-6)
      if (i < 0) { wrong.push(`${c.x} ${c.z}: no ${e.id} at ${e.Pos}`); continue }
      for (const line of differ(e, left.splice(i, 1)[0])) wrong.push(`${c.x} ${c.z}: ${e.id} at ${e.Pos}${line}`)
    }
    for (const e of left) wrong.push(`${c.x} ${c.z}: ${e.id} at ${e.Pos} is too much`)
  }
  assert.equal((await s.stop()).code, 0)
  if (process.env.BMC_ALL) console.log(wrong.join('\n'))
  assert.equal(had, recorded.count); console.log(`${name}: ${had} mobs in ${recorded.chunks.length} chunks`)
  assert.deepEqual(wrong.slice(0, 12), [], `${name}: ${wrong.length} differences`)
}

const groups = Object.fromEntries(Object.entries(PLACES).map(([g, l]) => [g, Object.fromEntries(l.map(p => [p[0], () => whole(p)]))]))
groups.spawns = spawns; groups.visits = visits
/** One tool looks for structures and biomes in all levels: what it kept from one stopped the server in the next (25 December). */
groups.search = {
  async search_every_level () {
    const ask = [[W, 'structure', 'village_plains'], [W, 'biome', 'desert'], [N, 'structure', 'fortress'], [N, 'structure', 'bastion_remnant'], [N, 'biome', 'warped_forest'],
      [W, 'structure', 'mansion'], [E, 'structure', 'end_city'], [N, 'biome', 'basalt_deltas'], [W, 'biome', 'jungle']].map(([d, kind, name]) => `execute in minecraft:${d} run locate ${kind} minecraft:${name}`)
    // The same questions the other way round, to a server that was asked nothing yet: the answers don't depend on what was asked before.
    const answers = []
    for (const lines of [ask, ask.toReversed()]) {
      const s = await open('structures-search'), got = {}
      for (const l of lines) { got[l] = (await s.say(l)).replace(/ \([\d,.]+ blocks away\)/, ''); assert.match(got[l], /The nearest/, l) }
      assert.equal(s.code, undefined, s.log.slice(-800)); await s.stop(); answers.push(got)
    }
    for (const l of ask) assert.equal(answers[0][l], answers[1][l], l)
  }
}
groups.animals = Object.fromEntries(['overworld_a', 'overworld_b', 'overworld_c', 'overworld_d', 'overworld_e', 'the_nether', 'the_end'].map(n => ['animals_' + n, () => animals(n)]))
const names = process.argv.slice(2).flatMap(n => groups[n] ? Object.keys(groups[n]) : [n])
await runTests(Object.assign({}, ...Object.values(groups)), { names, limit: 180000 })
