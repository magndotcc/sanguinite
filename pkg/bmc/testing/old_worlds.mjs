#!/usr/bin/env node
// Worlds as older versions saved them, opened by the real server and played in: node pkg/bmc/testing/old_worlds.mjs [test ...]
// Run it twice: as it is (worlds made with structures switched off), and with STRUCTURES=1.
// Each holds the same: a gold block, a chest, a sign, a pig with a name, a player with things, a score, a changed rule and a
// block in the nether. They are written here by hand, in the form of their version, from what is known of it; no file is vanilla's.
import assert from 'assert/strict'
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { join, reason, runTests, until_ } from './client.mjs'
import { Server } from './server.mjs'

/** STRUCTURES=1: worlds with structures, whose generator has all of theirs; without, it is another way through the server. */
const STRUCTURES = Number(process.env.STRUCTURES ?? 0)

// ---- NBT ----
const tag = (t, v) => ({ t, v }); const byte = v => tag(1, v), short = v => tag(2, v), int = v => tag(3, v), long = v => tag(4, BigInt(v)), float = v => tag(5, v), double = v => tag(6, v)
const bytes = v => tag(7, v), str = v => tag(8, v), list = v => tag(9, v), ints = v => tag(11, v), longs = v => tag(12, v)
const of = v => v && typeof v === 'object' && 't' in v && 'v' in v ? v : typeof v === 'string' ? str(v) : Array.isArray(v) ? list(v) : tag(10, v)
function body ({ t, v }) {
  const n = (size, write) => { const b = Buffer.alloc(size); write(b); return b }; const many = (l, size, put) => n(4 + l.length * size, b => { b.writeInt32BE(l.length, 0); l.forEach((x, i) => put(b, x, 4 + i * size)) })
  const text = s => { const b = Buffer.from(s); return Buffer.concat([n(2, h => h.writeUInt16BE(b.length, 0)), b]) }
  switch (t) {
    case 1: return n(1, b => b.writeInt8(v, 0)); case 2: return n(2, b => b.writeInt16BE(v, 0)); case 3: return n(4, b => b.writeInt32BE(v, 0)); case 4: return n(8, b => b.writeBigInt64BE(v, 0))
    case 5: return n(4, b => b.writeFloatBE(v, 0)); case 6: return n(8, b => b.writeDoubleBE(v, 0)); case 7: return Buffer.concat([n(4, b => b.writeInt32BE(v.length, 0)), Buffer.from(v)]); case 8: return text(v)
    case 9: { const l = v.map(of); return Buffer.concat([Buffer.from([l[0]?.t ?? 0]), n(4, b => b.writeInt32BE(l.length, 0)), ...l.map(body)]) }
    case 10: return Buffer.concat([...Object.entries(v).flatMap(([k, x]) => [Buffer.from([of(x).t]), text(k), body(of(x))]), Buffer.from([0])])
    case 11: return many(v, 4, (b, x, at) => b.writeInt32BE(x, at)); case 12: return many(v, 8, (b, x, at) => b.writeBigInt64BE(BigInt.asIntN(64, x), at))
  }
}
const root = o => Buffer.concat([Buffer.from([10, 0, 0]), body(of(o))])
const put = (file, b) => { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, b) }
const dat = (file, o) => put(file, zlib.gzipSync(root(o)))
/** Region files of `chunks`: [x, z, NBT]. */
function regions (dir, chunks) {
  const files = new Map(); for (const c of chunks) { const f = `r.${c[0] >> 5}.${c[1] >> 5}.mca`; if (!files.has(f)) files.set(f, []); files.get(f).push(c) }
  for (const [f, all] of files) {
    const head = Buffer.alloc(8192), parts = [head]; let at = 2
    for (const [x, z, nbt] of all) { const p = zlib.deflateSync(root(nbt)), n = Math.ceil((p.length + 5) / 4096), b = Buffer.alloc(n * 4096); b.writeUInt32BE(p.length + 1, 0); b[4] = 2; p.copy(b, 5); parts.push(b); const i = (x & 31) + 32 * (z & 31); head.writeUInt32BE(at << 8 | n, 4 * i); head.writeUInt32BE(1700000000, 4096 + 4 * i); at += n }
    put(path.join(dir, f), Buffer.concat(parts))
  }
}
/** Numbers of `bits` bits in longs; before 1.16 one could reach from a long into the next. */
function packed (values, bits, over) {
  const out = []; let word = 0n, used = 0
  for (const v of values) {
    if (!over && used + bits > 64) { out.push(word); word = 0n; used = 0 }
    word |= BigInt(v) << BigInt(used); used += bits
    if (used >= 64) { out.push(word & 0xFFFFFFFFFFFFFFFFn); word >>= 64n; used -= 64 }
  }
  if (used) out.push(word); return longs(out)
}

// ---- What is in every world ----
const ID = (() => { const h = crypto.createHash('md5').update('OfflinePlayer:Anna').digest(); h[6] = h[6] & 15 | 48; h[8] = h[8] & 63 | 128; return h })()
const uuid = b => b.toString('hex').replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, '$1-$2-$3-$4-$5'), idInts = b => ints([0, 4, 8, 12].map(i => b.readInt32BE(i))), PIG = Buffer.from('00112233445546778899aabbccddeeff', 'hex')
const NEAR = []; for (let x = -4; x < 4; x++) for (let z = -4; z < 4; z++) NEAR.push([x, z])
const cell = (x, y, z) => (y & 15) << 8 | (z & 15) << 4 | x & 15
// In chunk 0,0, on stone up to y 63.
const GOLD = [3, 64, 3], CHEST = [5, 64, 5], SIGN = [7, 64, 7], WOOL = [9, 64, 9], STAIR = [11, 64, 11]

export const versions = {
  '1.12.2': {
    make (world) {
      const number = 1343; const sections = home => { const b = Buffer.alloc(4096), d = Buffer.alloc(2048), low = Buffer.alloc(4096, 1), full = Buffer.alloc(2048, 255), none = Buffer.alloc(2048); const all = [0, 1, 2, 3].map(y => ({ Y: byte(y), Blocks: bytes(low), Data: bytes(none), BlockLight: bytes(none), SkyLight: bytes(none) }))
        if (home) { const set = (p, id, meta = 0) => { const i = cell(...p); b[i] = id; d[i >> 1] |= meta << 4 * (i & 1) }; set(GOLD, 41); set(CHEST, 54, 3); set(SIGN, 63, 8); set(WOOL, 35, 14); set(STAIR, 53, 2); all.push({ Y: byte(4), Blocks: bytes(b), Data: bytes(d), BlockLight: bytes(none), SkyLight: bytes(full) }) } return all }
      const chunk = (x, z, s, more = {}) => ({ DataVersion: int(number), Level: { xPos: int(x), zPos: int(z), LastUpdate: long(1), InhabitedTime: long(0), TerrainPopulated: byte(1), LightPopulated: byte(1), V: byte(1), Biomes: bytes(Buffer.alloc(256, 1)), HeightMap: ints(Array(256).fill(64)), Sections: s, Entities: [], TileEntities: [], ...more } })
      const item = (id, n, slot, damage = 0, t) => ({ id, Count: byte(n), Slot: byte(slot), Damage: short(damage), ...(t ? { tag: t } : {}) }); const at = p => ({ x: int(p[0]), y: int(p[1]), z: int(p[2]) })
      const pig = { id: 'minecraft:pig', Pos: [double(12.5), double(64), double(3.5)], Motion: [double(0), double(0), double(0)], Rotation: [float(0), float(0)], UUIDMost: long(PIG.readBigInt64BE(0)), UUIDLeast: long(PIG.readBigInt64BE(8)), CustomName: 'Babe', Health: float(7), PersistenceRequired: byte(1), NoAI: byte(1), Saddle: byte(1), Attributes: [{ Name: 'generic.maxHealth', Base: double(10) }] }
      regions(path.join(world, 'region'), NEAR.map(([x, z]) => [x, z, x || z ? chunk(x, z, sections(false)) : chunk(x, z, sections(true), { Entities: [pig], TileEntities: [
        { id: 'minecraft:chest', ...at(CHEST), Items: [item('minecraft:dye', 5, 0, 4), item('minecraft:diamond_sword', 1, 13, 100, { ench: [{ id: short(16), lvl: short(5) }], display: { Name: 'Old Friend' } })] }, { id: 'minecraft:sign', ...at(SIGN), Text1: '{"text":"Hello"}', Text2: '{"text":"old world"}', Text3: '{"text":""}', Text4: '{"text":""}' }] })]))
      regions(path.join(world, 'DIM-1/region'), [[0, 0, chunk(0, 0, sections(true).slice(4))]])
      dat(path.join(world, 'playerdata', uuid(ID) + '.dat'), { DataVersion: int(number), UUIDMost: long(ID.readBigInt64BE(0)), UUIDLeast: long(ID.readBigInt64BE(8)), Pos: [double(1.5), double(64), double(1.5)], Motion: [double(0), double(0), double(0)], Rotation: [float(90), float(0)], Dimension: int(0), Health: float(13), foodLevel: int(15), foodSaturationLevel: float(2), XpLevel: int(12), XpTotal: int(200), XpP: float(0.5), playerGameType: int(0), OnGround: byte(1), SelectedItemSlot: int(2),
        Inventory: [item('minecraft:log', 32, 0, 2), item('minecraft:iron_pickaxe', 1, 1, 7, { ench: [{ id: short(32), lvl: short(3) }] }), item('minecraft:diamond_helmet', 1, 103, 0)], EnderItems: [item('minecraft:emerald', 9, 4)] })
      dat(path.join(world, 'data/scoreboard.dat'), { data: { Objectives: [{ Name: 'points', DisplayName: 'Points', CriteriaName: 'dummy', RenderType: 'integer' }], PlayerScores: [{ Name: 'Anna', Objective: 'points', Score: int(42), Locked: byte(0) }], Teams: [] } })
      dat(path.join(world, 'level.dat'), { Data: { DataVersion: int(number), Version: { Id: int(number), Name: '1.12.2', Snapshot: byte(0) }, version: int(19133), LevelName: 'old', generatorName: 'default', generatorVersion: int(1), generatorOptions: '', RandomSeed: long(1234), MapFeatures: byte(STRUCTURES), initialized: byte(1), GameType: int(0), hardcore: byte(0), allowCommands: byte(0), Difficulty: byte(2), DifficultyLocked: byte(0), SpawnX: int(2), SpawnY: int(64), SpawnZ: int(2), Time: long(5000), DayTime: long(6000), LastPlayed: long(1500000000000n), raining: byte(0), thundering: byte(0), rainTime: int(90000), thunderTime: int(90000), clearWeatherTime: int(0), GameRules: { keepInventory: 'true', doMobSpawning: 'false', randomTickSpeed: '3' } } })
    }, log: 'birch_log'
  },
  '1.16.5': {
    make (world) {
      const number = 2586; const chunk = (x, z, s, more = {}) => ({ DataVersion: int(number), Level: { xPos: int(x), zPos: int(z), Status: 'full', LastUpdate: long(1), InhabitedTime: long(0), isLightOn: byte(0), Biomes: ints(Array(1024).fill(1)), Sections: s, Heightmaps: {}, Structures: { References: {}, Starts: {} }, Entities: [], TileEntities: [], TileTicks: [], LiquidTicks: [], PostProcessing: Array(16).fill([]), ...more } })
      const stone = [0, 1, 2, 3].map(y => ({ Y: byte(y), Palette: [{ Name: 'minecraft:stone' }], BlockStates: longs(Array(256).fill(0n)) })); const cells = Array(4096).fill(0); [GOLD, CHEST, SIGN, WOOL, STAIR].forEach((p, i) => { cells[cell(...p)] = i + 1 })
      const top = { Y: byte(4), Palette: [{ Name: 'minecraft:air' }, { Name: 'minecraft:gold_block' }, { Name: 'minecraft:chest', Properties: { facing: 'south', type: 'single', waterlogged: 'false' } }, { Name: 'minecraft:oak_sign', Properties: { rotation: '8', waterlogged: 'false' } }, { Name: 'minecraft:red_wool' }, { Name: 'minecraft:oak_stairs', Properties: { facing: 'south', half: 'bottom', shape: 'straight', waterlogged: 'false' } }], BlockStates: packed(cells, 4) }
      const item = (id, n, slot, t) => ({ id: 'minecraft:' + id, Count: byte(n), Slot: byte(slot), ...(t ? { tag: t } : {}) }); const at = p => ({ x: int(p[0]), y: int(p[1]), z: int(p[2]) })
      const pig = { id: 'minecraft:pig', Pos: [double(12.5), double(64), double(3.5)], Motion: [double(0), double(0), double(0)], Rotation: [float(0), float(0)], UUID: idInts(PIG), CustomName: '{"text":"Babe"}', Health: float(7), PersistenceRequired: byte(1), NoAI: byte(1), Saddle: byte(1), Attributes: [{ Name: 'minecraft:generic.max_health', Base: double(10) }] }
      regions(path.join(world, 'region'), NEAR.map(([x, z]) => [x, z, x || z ? chunk(x, z, stone) : chunk(x, z, [...stone, top], { Entities: [pig], TileEntities: [
        { id: 'minecraft:chest', ...at(CHEST), Items: [item('lapis_lazuli', 5, 0), item('diamond_sword', 1, 13, { Damage: int(100), Enchantments: [{ id: 'minecraft:sharpness', lvl: short(5) }], display: { Name: '{"text":"Old Friend"}' } })] }, { id: 'minecraft:sign', ...at(SIGN), Color: 'black', Text1: '{"text":"Hello"}', Text2: '{"text":"old world"}', Text3: '{"text":""}', Text4: '{"text":""}' }] })]))
      regions(path.join(world, 'DIM-1/region'), [[0, 0, chunk(0, 0, [top])]])
      dat(path.join(world, 'playerdata', uuid(ID) + '.dat'), { DataVersion: int(number), UUID: idInts(ID), Pos: [double(1.5), double(64), double(1.5)], Motion: [double(0), double(0), double(0)], Rotation: [float(90), float(0)], Dimension: 'minecraft:overworld', Health: float(13), foodLevel: int(15), foodSaturationLevel: float(2), XpLevel: int(12), XpTotal: int(200), XpP: float(0.5), playerGameType: int(0), OnGround: byte(1), SelectedItemSlot: int(2),
        Inventory: [item('birch_log', 32, 0), item('iron_pickaxe', 1, 1, { Damage: int(7), Enchantments: [{ id: 'minecraft:efficiency', lvl: short(3) }] }), item('diamond_helmet', 1, 103)], EnderItems: [item('emerald', 9, 4)] })
      dat(path.join(world, 'data/scoreboard.dat'), { DataVersion: int(number), data: { Objectives: [{ Name: 'points', DisplayName: '{"text":"Points"}', CriteriaName: 'dummy', RenderType: 'integer' }], PlayerScores: [{ Name: 'Anna', Objective: 'points', Score: int(42), Locked: byte(0) }], Teams: [] } })
      const noise = (settings, source) => ({ type: 'minecraft:noise', seed: long(1234), settings, biome_source: source })
      dat(path.join(world, 'level.dat'), { Data: { DataVersion: int(number), Version: { Id: int(number), Name: '1.16.5', Snapshot: byte(0) }, version: int(19133), LevelName: 'old', initialized: byte(1), GameType: int(0), hardcore: byte(0), allowCommands: byte(0), Difficulty: byte(2), DifficultyLocked: byte(0), SpawnX: int(2), SpawnY: int(64), SpawnZ: int(2), SpawnAngle: float(0), Time: long(5000), DayTime: long(6000), LastPlayed: long(1600000000000n), raining: byte(0), thundering: byte(0), rainTime: int(90000), thunderTime: int(90000), clearWeatherTime: int(0), GameRules: { keepInventory: 'true', doMobSpawning: 'false', randomTickSpeed: '3' }, DataPacks: { Enabled: ['vanilla'], Disabled: [] },
        WorldGenSettings: { seed: long(1234), generate_features: byte(STRUCTURES), bonus_chest: byte(0), dimensions: { 'minecraft:overworld': { type: 'minecraft:overworld', generator: noise('minecraft:overworld', { type: 'minecraft:vanilla_layered', seed: long(1234), large_biomes: byte(0) }) }, 'minecraft:the_nether': { type: 'minecraft:the_nether', generator: noise('minecraft:nether', { type: 'minecraft:multi_noise', seed: long(1234), preset: 'minecraft:nether' }) }, 'minecraft:the_end': { type: 'minecraft:the_end', generator: noise('minecraft:end', { type: 'minecraft:the_end', seed: long(1234) }) } } } } })
    }, log: 'birch_log'
  },
  '1.21.4': {
    make (world) {
      const number = 4189; const plain = { palette: ['minecraft:plains'] }; const one = Name => ({ palette: [{ Name }] })
      const chunk = (x, z, s, low, more = {}) => ({ DataVersion: int(number), xPos: int(x), zPos: int(z), yPos: int(low), Status: 'minecraft:full', LastUpdate: long(1), InhabitedTime: long(0), sections: s, Heightmaps: {}, structures: { References: {}, starts: {} }, block_entities: [], block_ticks: [], fluid_ticks: [], PostProcessing: Array(24).fill([]), ...more })
      const cells = Array(4096).fill(0); [GOLD, CHEST, SIGN, WOOL, STAIR].forEach((p, i) => { cells[cell(...p)] = i + 1 })
      const top = { Y: byte(4), biomes: plain, block_states: { palette: [{ Name: 'minecraft:air' }, { Name: 'minecraft:gold_block' }, { Name: 'minecraft:chest', Properties: { facing: 'south', type: 'single', waterlogged: 'false' } }, { Name: 'minecraft:oak_sign', Properties: { rotation: '8', waterlogged: 'false' } }, { Name: 'minecraft:red_wool' }, { Name: 'minecraft:oak_stairs', Properties: { facing: 'south', half: 'bottom', shape: 'straight', waterlogged: 'false' } }], data: packed(cells, 4) } }
      const all = home => Array.from({ length: 24 }, (_, i) => home && i === 8 ? top : { Y: byte(i - 4), biomes: plain, block_states: one(i < 8 ? 'minecraft:stone' : 'minecraft:air') }); const item = (id, n, slot, components) => ({ id: 'minecraft:' + id, count: int(n), Slot: byte(slot), ...(components ? { components } : {}) }); const at = p => ({ x: int(p[0]), y: int(p[1]), z: int(p[2]), keepPacked: byte(0) })
      regions(path.join(world, 'region'), NEAR.map(([x, z]) => [x, z, x || z ? chunk(x, z, all(false), -4) : chunk(x, z, all(true), -4, { block_entities: [
        { id: 'minecraft:chest', ...at(CHEST), Items: [item('lapis_lazuli', 5, 0), item('diamond_sword', 1, 13, { 'minecraft:damage': int(100), 'minecraft:enchantments': { levels: { 'minecraft:sharpness': int(5) } }, 'minecraft:custom_name': '{"text":"Old Friend"}' })] }, { id: 'minecraft:sign', ...at(SIGN), is_waxed: byte(0), front_text: { has_glowing_text: byte(0), color: 'black', messages: ['"Hello"', '{"text":"old world"}', '""', '""'] }, back_text: { has_glowing_text: byte(0), color: 'black', messages: ['""', '""', '""', '""'] } }] })]))
      regions(path.join(world, 'DIM-1/region'), [[0, 0, chunk(0, 0, Array.from({ length: 16 }, (_, i) => i === 4 ? { ...top, biomes: { palette: ['minecraft:nether_wastes'] } } : { Y: byte(i), biomes: { palette: ['minecraft:nether_wastes'] }, block_states: one('minecraft:netherrack') }), 0)]])
      const pig = { id: 'minecraft:pig', Pos: [double(12.5), double(64), double(3.5)], Motion: [double(0), double(0), double(0)], Rotation: [float(0), float(0)], UUID: idInts(PIG), CustomName: '{"text":"Babe"}', Health: float(7), PersistenceRequired: byte(1), NoAI: byte(1), Saddle: byte(1), attributes: [{ id: 'minecraft:max_health', base: double(10) }] }
      regions(path.join(world, 'entities'), [[0, 0, { DataVersion: int(number), Position: ints([0, 0]), Entities: [pig] }]])
      dat(path.join(world, 'playerdata', uuid(ID) + '.dat'), { DataVersion: int(number), UUID: idInts(ID), Pos: [double(1.5), double(64), double(1.5)], Motion: [double(0), double(0), double(0)], Rotation: [float(90), float(0)], Dimension: 'minecraft:overworld', Health: float(13), foodLevel: int(15), foodSaturationLevel: float(2), XpLevel: int(12), XpTotal: int(200), XpP: float(0.5), playerGameType: int(0), OnGround: byte(1), SelectedItemSlot: int(2),
        Inventory: [item('birch_log', 32, 0), item('iron_pickaxe', 1, 1, { 'minecraft:damage': int(7), 'minecraft:enchantments': { levels: { 'minecraft:efficiency': int(3) } } }), item('diamond_helmet', 1, 103)], EnderItems: [item('emerald', 9, 4)] })
      dat(path.join(world, 'data/scoreboard.dat'), { DataVersion: int(number), data: { Objectives: [{ Name: 'points', DisplayName: '{"text":"Points"}', CriteriaName: 'dummy', RenderType: 'integer', display_auto_update: byte(0) }], PlayerScores: [{ Name: 'Anna', Objective: 'points', Score: int(42), Locked: byte(0) }], Teams: [], DisplaySlots: {} } })
      const noise = (settings, biome_source) => ({ type: 'minecraft:noise', settings, biome_source })
      dat(path.join(world, 'level.dat'), { Data: { DataVersion: int(number), Version: { Id: int(number), Name: '1.21.4', Series: 'main', Snapshot: byte(0) }, version: int(19133), LevelName: 'old', initialized: byte(1), GameType: int(0), hardcore: byte(0), allowCommands: byte(0), Difficulty: byte(2), DifficultyLocked: byte(0), SpawnX: int(2), SpawnY: int(64), SpawnZ: int(2), SpawnAngle: float(0), Time: long(5000), DayTime: long(6000), LastPlayed: long(1700000000000n), raining: byte(0), thundering: byte(0), rainTime: int(90000), thunderTime: int(90000), clearWeatherTime: int(0), GameRules: { keepInventory: 'true', doMobSpawning: 'false', randomTickSpeed: '3' }, DataPacks: { Enabled: ['vanilla'], Disabled: [] }, WasModded: byte(0), ServerBrands: ['vanilla'],
        WorldGenSettings: { seed: long(1234), generate_features: byte(STRUCTURES), bonus_chest: byte(0), dimensions: { 'minecraft:overworld': { type: 'minecraft:overworld', generator: noise('minecraft:overworld', { type: 'minecraft:multi_noise', preset: 'minecraft:overworld' }) }, 'minecraft:the_nether': { type: 'minecraft:the_nether', generator: noise('minecraft:nether', { type: 'minecraft:multi_noise', preset: 'minecraft:nether' }) }, 'minecraft:the_end': { type: 'minecraft:the_end', generator: noise('minecraft:end', { type: 'minecraft:the_end' }) } } } } })
    }, log: 'birch_log'
  }
}

/** `named`: what `level-name` says, from the server's folder; `ready` puts the world where that is and gives its folder; `after` looks at it after each start; `begin` comes before the first. */
export async function plays (version, { id = 'old-' + version, named, ready = dir => path.join(dir, 'world'), after = () => [], begin } = {}) {
  const v = versions[version], s = new Server(id); fs.rmSync(s.dir, { recursive: true, force: true }); const world = ready(s.dir); v.make(world); const wrong = []; const before = named && filesIn(world)
  if (named) fs.mkdirSync(s.dir, { recursive: true })
  if (named) fs.appendFileSync(path.join(s.dir, 'server.properties'), `level-name=${named(s.dir)}\n`)
  const says = async (line, want, what = line) => { const at = s.log.length; s.type(line); await until_(() => /\n/.test(s.log.slice(at)), 5000, `an answer to ${line}`); await until_(() => want.test(s.log.slice(at)), 1500, '').catch(() => wrong.push(`${what}: ${s.log.slice(at).trim().slice(0, 500)}, not ${want}`)) }
  const p = q => q.join(' ')
  for (const start of ['first', 'second']) {
    if (start === 'first') { for (const [k, x] of Object.entries({ 'server-ip': '127.0.0.1', 'online-mode': 'false', 'white-list': 'false' })) fs.appendFileSync(path.join(s.dir, 'server.properties'), `${k}=${x}\n`) }
    if (start === 'first') { const { freePort } = await import('./server.mjs'); fs.appendFileSync(path.join(s.dir, 'server.properties'), `server-port=${await freePort()}\n`) }
    if (begin && start === 'first') wrong.push(...await begin(s, world))
    await s.start({ keep: true }); const b = await join(s.port, 'Anna'); assert.equal(b.state, 'play', reason(b)); await until_(() => b.chunks.length > 40, 20000, 'chunks')
    await says('seed', /\[1234\]/); await says('data get entity Anna Pos', /\[1\.5d, 64\.0d, 1\.5d\]/)
    await says(`execute if block ${p(GOLD)} gold_block`, /Test passed/); await says(`execute if block ${p(WOOL)} red_wool`, /Test passed/); await says(`execute if block ${p(STAIR)} oak_stairs[facing=south,half=bottom]`, /Test passed/); await says(`execute if block ${p(SIGN)} oak_sign[rotation=8]`, /Test passed/); await says('execute if block 2 63 2 stone', /Test passed/); await says('execute if block 40 63 40 stone', /Test passed/)
    await says(`data get block ${p(CHEST)} Items`, /count: 5, .*lapis_lazuli|lapis_lazuli".*count: 5/); await says(`data get block ${p(CHEST)} Items[1].components`, /sharpness": 5/); await says(`data get block ${p(CHEST)} Items[1].components`, /damage": 100/); await says(`data get block ${p(CHEST)} Items[1].components`, /Old Friend/)
    await says(`data get block ${p(SIGN)} front_text.messages`, /Hello.*old world/)
    await says('data get entity 00112233-4455-4677-8899-aabbccddeeff CustomName', /Babe/); await says('data get entity 00112233-4455-4677-8899-aabbccddeeff Health', /7\.0f/); await says('data get entity 00112233-4455-4677-8899-aabbccddeeff equipment.saddle.id', /minecraft:saddle/); await says('attribute 00112233-4455-4677-8899-aabbccddeeff max_health base get', /10\.0/)
    await says('data get entity Anna Inventory', new RegExp(`${v.log}.*iron_pickaxe`)); await says('data get entity Anna Inventory[1].components', /efficiency": 3/); await says('data get entity Anna equipment.head.id', /diamond_helmet/); await says('data get entity Anna EnderItems', /emerald/); await says('data get entity Anna XpLevel', /12/); await says('data get entity Anna SelectedItemSlot', /: 2/)
    await says('scoreboard players get Anna points', /Anna has 42/); await says('gamerule keep_inventory', /true/); await says('gamerule spawn_mobs', /false/)
    await says('execute in minecraft:the_nether run forceload add 0 0', start === 'first' ? /to be force loaded/ : /No chunks were marked/); await says(`execute in minecraft:the_nether if block ${p(GOLD)} gold_block`, /Test passed/, 'the nether')
    b.close(); assert.equal((await s.stop()).code, 0); if (named) wrong.push(...after({ start, dir: s.dir, world, before }))
    for (const l of s.log.split('\n')) if (/(WARN|ERROR)\]/.test(l) && !/OFFLINE|no attempt to authenticate|start\.dat|Failed to delete directory/.test(l)) wrong.push(`${start} log: ${l.slice(0, 300)}`)
  }
  if (wrong.length) throw new Error(`${wrong.length} wrong:\n${wrong.join('\n')}`.replaceAll('\n', '\n  | '))
}

/** The names of all files in a folder and the folders in it. */
export const filesIn = dir => fs.existsSync(dir) ? fs.readdirSync(dir, { withFileTypes: true }).flatMap(e => e.isDirectory() ? filesIn(path.join(dir, e.name)) : [e.name]) : []

// Not when old_names.mjs takes the worlds from here.
if (fs.realpathSync(process.argv[1]) === fs.realpathSync(import.meta.filename)) runTests(Object.fromEntries(Object.keys(versions).map(v => ['a_world_of_' + v, () => plays(v)])), { limit: 60000 })
