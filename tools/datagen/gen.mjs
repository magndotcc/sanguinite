#!/usr/bin/env node
// Generator for build/bmc.dat and build/en_us.dat (Minecraft Java 26.4.1, protocol 779, data version
// 5141) and the generated Blood constants in pkg/mcdata. Deterministic. `tools/datagen/all` runs it
// with the generators of the other data files.
//
// Sources:
//   --ref DIR: vanilla data generator output (reports/*.json, reports/minecraft/components/item,
//              data/minecraft/*). Sibling server.jar + libraries are used to run vanilla itself:
//              its network codecs (GenSynced.java) for synchronized registry contents, and its
//              block, state, item and entity classes (GenVanilla.java) for everything they answer.
//   --assets DIR: Pumpkin assets/blocks.json for the order of the sound types, and game_version.json.
//              Where Pumpkin and vanilla both have a value, vanilla's is used.
//   --lang FILE: where the English texts go, en_us.dat beside bmc.dat by default. They are Mojang's
//              text, so they have a file of their own that never enters the repository.
//   --vanilla-dump FILE: also write GenVanilla's JSON as the flat table the package's tests read, and
//              the English texts beside it as en_us.tsv and en_us.dat.
//
// The format is documented in pkg/mcdata/format.blood.

import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import zlib from 'node:zlib'
import crypto from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const ROOT = path.resolve(__dirname, '../..')

function parseArgs(argv) {
  const args = {
    ref: '/tmp/mc-ref-26/generated',
    assets: '/tmp/pumpkin-files/src/assets',
    out: 'build/bmc.dat',
    consts: path.join(ROOT, 'pkg/mcdata'),
    copy: true,
    dump: null,
    lang: null,
  }
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]
    if (a === '--ref') args.ref = argv[++i]
    else if (a === '--assets') args.assets = argv[++i]
    else if (a === '--out') args.out = argv[++i]
    else if (a === '--consts') args.consts = argv[++i]
    else if (a === '--no-copy') args.copy = false
    else if (a === '--lang') args.lang = path.resolve(process.cwd(), argv[++i])
    else if (a === '--vanilla-dump') args.dump = path.resolve(process.cwd(), argv[++i])
    else if (a === '--help' || a === '-h') {
      console.log('usage: gen.mjs [--ref DIR] [--assets DIR] [--out FILE] [--lang FILE] [--consts DIR] [--no-copy] [--vanilla-dump FILE]')
      process.exit(0)
    } else throw new Error(`unknown argument: ${a}`)
  }
  args.ref = path.resolve(process.cwd(), args.ref)
  args.assets = path.resolve(process.cwd(), args.assets)
  args.out = path.resolve(process.cwd(), args.out)
  args.lang ??= path.join(path.dirname(args.out), 'en_us.dat')
  args.consts = path.resolve(process.cwd(), args.consts)
  return args
}

function fail(msg) {
  console.error(`datagen: ${msg}`)
  process.exit(1)
}
function readJson(p) { return JSON.parse(fs.readFileSync(p, 'utf8')) }
function listFiles(base, ext) {
  const out = []
  function walk(dir) {
    if (!fs.existsSync(dir)) return
    for (const name of fs.readdirSync(dir).sort()) {
      const p = path.join(dir, name)
      const st = fs.statSync(p)
      if (st.isDirectory()) walk(p)
      else if (name.endsWith(ext)) out.push(p)
    }
  }
  walk(base)
  return out
}
function relNoExt(base, file) {
  const rel = path.relative(base, file).split(path.sep).join('/')
  return rel.slice(0, -'.json'.length)
}

// ---------------------------------------------------------------- binary writer
class Writer {
  constructor() { this.parts = []; this.len = 0 }
  bytes(b) { const x = Buffer.isBuffer(b) ? b : Buffer.from(b); this.parts.push(x); this.len += x.length; return this }
  u8(v) { const x = Buffer.alloc(1); x.writeUInt8(v & 0xff, 0); return this.bytes(x) }
  u16(v) { const x = Buffer.alloc(2); x.writeUInt16LE(v & 0xffff, 0); return this.bytes(x) }
  u32(v) { const x = Buffer.alloc(4); x.writeUInt32LE(v >>> 0, 0); return this.bytes(x) }
  i32(v) { const x = Buffer.alloc(4); x.writeInt32LE(v | 0, 0); return this.bytes(x) }
  u64(v) { const x = Buffer.alloc(8); x.writeBigUInt64LE(BigInt(v), 0); return this.bytes(x) }
  f32(v) { const x = Buffer.alloc(4); x.writeFloatLE(v, 0); return this.bytes(x) }
  f64(v) { const x = Buffer.alloc(8); x.writeDoubleLE(v, 0); return this.bytes(x) }
  buf() { return Buffer.concat(this.parts, this.len) }
}

class StrPool {
  constructor() { this.set = new Set() }
  add(s) {
    if (typeof s !== 'string') fail(`string expected, got ${typeof s}`)
    this.set.add(s)
    return s
  }
  freeze() {
    const list = [...this.set].sort((a, b) => Buffer.compare(Buffer.from(a, 'utf8'), Buffer.from(b, 'utf8')))
    const map = new Map()
    const bytes = list.map(s => Buffer.from(s, 'utf8'))
    for (let i = 0; i < list.length; i++) map.set(list[i], i)
    return { list, bytes, map }
  }
}

// ---------------------------------------------------------------- synced registry NBT (vanilla codec oracle)
const NBT = { End: 0, Byte: 1, Short: 2, Int: 3, Long: 4, Float: 5, Double: 6, ByteArray: 7, String: 8, List: 9, Compound: 10, IntArray: 11, LongArray: 12 }

function parseNbtPayload(buf, pos, type) {
  switch (type) {
    case NBT.End: return { node: { type }, pos }
    case NBT.Byte: case NBT.Short: case NBT.Float:
    case NBT.Long: case NBT.Double: case NBT.Int: {
      const n = [0, 1, 2, 4, 8, 4, 8, 0, 0, 0, 0, 0, 0][type]
      if (pos + n > buf.length) fail('NBT primitive truncated')
      return { node: { type, raw: buf.subarray(pos, pos + n) }, pos: pos + n }
    }
    case NBT.String: {
      if (pos + 2 > buf.length) fail('NBT string length truncated')
      const len = buf.readUInt16BE(pos)
      const end = pos + 2 + len
      if (end > buf.length) fail('NBT string truncated')
      return { node: { type, raw: buf.subarray(pos, end) }, pos: end }
    }
    case NBT.ByteArray: {
      if (pos + 4 > buf.length) fail('NBT byte array length truncated')
      const len = buf.readInt32BE(pos)
      if (len < 0) fail('NBT negative byte array length')
      const end = pos + 4 + len
      if (end > buf.length) fail('NBT byte array truncated')
      return { node: { type, raw: buf.subarray(pos, end) }, pos: end }
    }
    case NBT.IntArray: case NBT.LongArray: {
      if (pos + 4 > buf.length) fail('NBT array length truncated')
      const len = buf.readInt32BE(pos)
      if (len < 0) fail('NBT negative array length')
      const w = type === NBT.IntArray ? 4 : 8
      const end = pos + 4 + len * w
      if (end > buf.length) fail('NBT array truncated')
      return { node: { type, raw: buf.subarray(pos, end) }, pos: end }
    }
    case NBT.List: {
      if (pos + 5 > buf.length) fail('NBT list header truncated')
      const elemType = buf[pos]
      const len = buf.readInt32BE(pos + 1)
      if (len < 0) fail('NBT negative list length')
      let p = pos + 5
      const elems = []
      for (let i = 0; i < len; i++) {
        const r = parseNbtPayload(buf, p, elemType)
        elems.push(r.node); p = r.pos
      }
      return { node: { type, elemType, elems }, pos: p }
    }
    case NBT.Compound: {
      let p = pos
      const entries = []
      for (;;) {
        if (p >= buf.length) fail('NBT compound truncated')
        const t = buf[p]; p += 1
        if (t === NBT.End) break
        if (p + 2 > buf.length) fail('NBT compound key length truncated')
        const klen = buf.readUInt16BE(p); p += 2
        if (p + klen > buf.length) fail('NBT compound key truncated')
        const key = buf.subarray(p, p + klen); p += klen
        const r = parseNbtPayload(buf, p, t)
        entries.push([key, r.node]); p = r.pos
      }
      return { node: { type, entries }, pos: p }
    }
    default: fail(`NBT unknown tag type ${type}`)
  }
}
function writeNbtPayload(node, out) {
  switch (node.type) {
    case NBT.Compound: {
      const entries = node.entries.slice().sort((a, b) => Buffer.compare(a[0], b[0]))
      for (const [key, child] of entries) {
        out.push(Buffer.from([child.type]))
        const k = Buffer.alloc(2); k.writeUInt16BE(key.length, 0); out.push(k, key)
        writeNbtPayload(child, out)
      }
      out.push(Buffer.from([NBT.End]))
      break
    }
    case NBT.List: {
      const h = Buffer.alloc(5); h[0] = node.elemType; h.writeInt32BE(node.elems.length, 1); out.push(h)
      for (const el of node.elems) writeNbtPayload(el, out)
      break
    }
    default:
      out.push(node.raw)
  }
}
function canonicalNetworkNbt(buf) {
  if (buf.length === 0) fail('empty NBT entry')
  const type = buf[0]
  const r = parseNbtPayload(buf, 1, type)
  if (r.pos !== buf.length) fail('trailing bytes in network NBT entry')
  const out = [Buffer.from([type])]
  writeNbtPayload(r.node, out)
  return Buffer.concat(out)
}

function shellQuote(s) { return "'" + s.replace(/'/g, "'\\''") + "'" }

function latestMtime(dir) {
  let max = 0, count = 0
  function walk(d) {
    for (const e of fs.readdirSync(d, { withFileTypes: true })) {
      const p = path.join(d, e.name)
      if (e.isDirectory()) walk(p)
      else { const st = fs.statSync(p); if (st.mtimeMs > max) max = st.mtimeMs; count++ }
    }
  }
  if (fs.existsSync(dir)) walk(dir)
  return `${count}:${Math.floor(max)}`
}

// Runs one of the Java programs beside this file against vanilla's classes; its output is cached.
function runVanilla(program, ref) {
  const cacheRoot = path.join(os.homedir(), '.cache/bmc-ws/datagen-cache')
  fs.mkdirSync(cacheRoot, { recursive: true })
  const srcJava = path.join(__dirname, `${program}.java`)
  if (!fs.existsSync(srcJava)) fail(`missing ${srcJava}`)
  const refParent = path.dirname(ref)
  const serverJar = path.join(refParent, 'server.jar')
  if (!fs.existsSync(serverJar)) fail(`cannot find ${serverJar} for the vanilla classes`)
  const srcHash = crypto.createHash('sha256').update(fs.readFileSync(srcJava)).update(fs.readFileSync(serverJar)).digest('hex').slice(0, 16)
  const dataStamp = latestMtime(path.join(ref, 'data'))
  const key = crypto.createHash('sha256').update(`${ref}|${srcHash}|${dataStamp}`).digest('hex').slice(0, 16)
  const cached = path.join(cacheRoot, `${program}-${key}.bin`)
  if (fs.existsSync(cached)) return fs.readFileSync(cached)

  const innerJar = path.join(cacheRoot, `server-${srcHash}.jar`)
  if (!fs.existsSync(innerJar)) {
    const r = spawnSync('unzip', ['-p', serverJar, 'META-INF/versions/26.4.1/server-26.4.1.jar'], { maxBuffer: 256 * 1024 * 1024 })
    if (r.status !== 0 || !r.stdout || r.stdout.length < 1000) fail('failed to extract inner server jar')
    fs.writeFileSync(innerJar, r.stdout)
  }
  let libsDir = path.join(refParent, 'libraries')
  let libJars = []
  if (fs.existsSync(libsDir)) libJars = listJars(libsDir)
  if (libJars.length === 0) {
    const libsOut = path.join(cacheRoot, `libs-${srcHash}`)
    if (!fs.existsSync(libsOut)) {
      fs.mkdirSync(libsOut, { recursive: true })
      const lst = spawnSync('unzip', ['-Z1', serverJar], { encoding: 'utf8', maxBuffer: 32 * 1024 * 1024 })
      if (lst.status !== 0) fail('failed to list server jar libraries')
      const wanted = lst.stdout.split('\n').filter(l => l.startsWith('META-INF/libraries/') && l.endsWith('.jar'))
      for (const entry of wanted) {
        const dst = path.join(libsOut, path.basename(entry))
        const r = spawnSync('unzip', ['-p', serverJar, entry], { maxBuffer: 128 * 1024 * 1024 })
        if (r.status !== 0) fail(`failed to extract ${entry}`)
        fs.writeFileSync(dst, r.stdout)
      }
    }
    libJars = fs.readdirSync(libsOut).filter(f => f.endsWith('.jar')).sort().map(f => path.join(libsOut, f))
  }
  const cp = [innerJar, ...libJars].join(path.delimiter)
  const classes = path.join(cacheRoot, `classes-${srcHash}`)
  fs.mkdirSync(classes, { recursive: true })
  const java = path.join(__dirname, '../java') // waits its turn: many programs share this machine
  if (!fs.existsSync(path.join(classes, `${program}.class`))) {
    const c = spawnSync(java, ['-Xmx1g', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-cp', cp, '-d', classes, srcJava], { encoding: 'utf8' })
    if (c.status !== 0) fail(`compiling ${program}.java failed:\n${c.stdout}\n${c.stderr}`)
  }
  const tmpOut = cached + '.tmp'
  const run = spawnSync(java, ['-Xmx1g', '-cp', `${classes}${path.delimiter}${cp}`, program, ref, tmpOut], { encoding: 'utf8', maxBuffer: 32 * 1024 * 1024, cwd: cacheRoot })
  if (run.status !== 0 || !fs.existsSync(tmpOut)) fail(`${program} failed (${run.status}):\n${run.stdout}\n${run.stderr}`)
  fs.renameSync(tmpOut, cached)
  return fs.readFileSync(cached)
}
function listJars(dir) {
  const out = []
  function walk(d) {
    for (const e of fs.readdirSync(d, { withFileTypes: true }).sort((a, b) => a.name < b.name ? -1 : 1)) {
      const p = path.join(d, e.name)
      if (e.isDirectory()) walk(p)
      else if (e.name.endsWith('.jar')) out.push(p)
    }
  }
  walk(dir)
  return out
}

// ---------------------------------------------------------------- sections
const SEC = {
  STRINGS: 1, META: 2, REGISTRIES: 3, SYNCED: 4, BLOCKS: 5, PROPS: 6,
  BLOCK_ATTRS: 7, SHAPES: 8, ITEMS: 9, TAGS: 10, RECIPES: 11,
  LOOT_TABLES: 12, ADVANCEMENTS: 13, PACKETS: 14, ENTITIES: 15, TYPES: 16, ENVIRONMENT: 17, FILES: 18,
}
const SEC_NAMES = Object.fromEntries(Object.entries(SEC).map(([k, v]) => [v, k]))
const SEC_COUNT = 18
const SEC_FLAG_ZLIB = 1
const FORMAT_VERSION = 5
const HEADER_LEN = 40
const SECTION_ENTRY_LEN = 12
const MAGIC = Buffer.from('BMCDATA\0', 'ascii')

// The registries whose files FILES holds. Vanilla has no item_modifier or slot_source.
const FILE_REGISTRIES = [
  'context_float_provider', 'context_int_provider', 'dimension_type', 'enchantment', 'enchantment_provider', 'item_modifier',
  'predicate', 'slot_source', 'timeline', 'trade_set', 'trial_spawner', 'villager_trade', 'worldgen/biome',
]

// JSON.parse, but numbers keep the text they were written in, so JSON.stringify gives 1.0 back as 1.0.
const parseExact = text => JSON.parse(text, (_, v, c) => (typeof v === 'number' ? JSON.rawJSON(c.source) : v))

// JSON text without the blanks between its tokens; the tokens stay as they are.
const withoutBlanks = text => text.replace(/("(?:[^"\\]|\\.)*")|\s+/g, '$1')

function fnv1a64(bytes) {
  let h = 0xcbf29ce484222325n
  const p = 0x100000001b3n
  for (let i = 0; i < bytes.length; i++) {
    h ^= BigInt(bytes[i])
    h = (h * p) & 0xffffffffffffffffn
  }
  return h
}
function zlibSection(raw) {
  const w = new Writer().u32(raw.length).bytes(zlib.deflateSync(raw, { level: 9 }))
  return w.buf()
}

const COMMON_BLOCKS = [
  'air', 'stone', 'granite', 'polished_granite', 'diorite', 'polished_diorite',
  'andesite', 'polished_andesite', 'deepslate', 'cobbled_deepslate', 'bedrock',
  'dirt', 'coarse_dirt', 'grass_block', 'dirt_path', 'sand', 'red_sand', 'gravel',
  'gold_ore', 'iron_ore', 'coal_ore', 'copper_ore', 'lapis_ore', 'diamond_ore',
  'redstone_ore', 'emerald_ore', 'oak_log', 'oak_leaves', 'oak_planks', 'oak_slab',
  'oak_stairs', 'oak_door', 'oak_fence', 'oak_trapdoor', 'glass', 'water', 'lava',
  'sandstone', 'white_wool', 'obsidian', 'netherrack', 'soul_sand', 'glowstone',
  'ice', 'snow_block', 'clay', 'torch', 'chest', 'crafting_table', 'furnace',
  'farmland', 'wheat', 'cactus', 'sugar_cane', 'short_grass', 'stone_bricks',
  'mossy_cobblestone', 'bricks', 'bookshelf', 'spawner', 'enchanting_table',
  'end_stone', 'emerald_block', 'diamond_block', 'gold_block', 'iron_block',
  'beacon', 'barrel', 'smoker', 'blast_furnace', 'lectern',
  'composter', 'cauldron', 'brewing_stand', 'anvil', 'lantern', 'campfire',
]

const SYNCED_NAME_ORDER = [
  'worldgen/biome', 'chat_type', 'trim_pattern', 'trim_material', 'wolf_variant', 'wolf_sound_variant',
  'pig_variant', 'pig_sound_variant', 'frog_variant', 'cat_variant', 'cat_sound_variant', 'cow_variant',
  'cow_sound_variant', 'chicken_variant', 'chicken_sound_variant', 'zombie_nautilus_variant', 'painting_variant',
  'sulfur_cube_archetype', 'dimension_type', 'damage_type', 'banner_pattern', 'enchantment', 'jukebox_song',
  'instrument', 'test_environment', 'test_instance', 'dialog', 'world_clock', 'timeline',
  'decorated_pot_pattern', 'block_transformer', 'worldgen/block_state_provider', 'block_sound_set',
  'dispense_behavior',
]

function main() {
  const args = parseArgs(process.argv.slice(2))
  const ref = args.ref
  const assets = args.assets
  const reports = path.join(ref, 'reports')
  const dataBase = path.join(ref, 'data', 'minecraft')
  const blocksReport = readJson(path.join(reports, 'blocks.json'))
  const registriesReport = readJson(path.join(reports, 'registries.json'))
  const packetsReport = readJson(path.join(reports, 'packets.json'))
  const gameVersion = readJson(path.join(assets, 'game_version.json'))
  const blockAssets = readJson(path.join(assets, 'blocks.json'))
  const vanillaText = runVanilla('GenVanilla', ref).toString('utf8')
  const vanilla = JSON.parse(vanillaText)
  const COL = Object.fromEntries(vanilla.state_columns.map((n, i) => [n, i]))
  const VF = Object.fromEntries(vanilla.state_flags.map((n, i) => [n, 2 ** i]))

  if (gameVersion.id !== '26.4.1' || gameVersion.world_version !== 5141 || gameVersion.protocol_version !== 779) {
    fail(`unexpected game_version.json: ${JSON.stringify(gameVersion)}`)
  }
  const DATA_VERSION = gameVersion.world_version
  const PROTOCOL_VERSION = gameVersion.protocol_version

  const pool = new StrPool()
  pool.add('BMCDATA')
  pool.add(gameVersion.id)

  // ------------------------------------------------------------ synced registry contents (vanilla codecs)
  const syncedRaw = runVanilla('GenSynced', ref)
  const syncedRegs = []
  {
    let off = 0
    const regCount = syncedRaw.readUInt32BE(off); off += 4
    for (let r = 0; r < regCount; r++) {
      const nlen = syncedRaw.readUInt16BE(off); off += 2
      const name = syncedRaw.subarray(off, off + nlen).toString('utf8'); off += nlen
      const count = syncedRaw.readUInt32BE(off); off += 4
      const entries = []
      const unordered = name === 'minecraft:worldgen/biome' || name === 'minecraft:dimension_type' || name === 'minecraft:timeline'
      for (let i = 0; i < count; i++) {
        const ilen = syncedRaw.readUInt16BE(off); off += 2
        const ename = syncedRaw.subarray(off, off + ilen).toString('utf8'); off += ilen
        const dlen = syncedRaw.readInt32BE(off); off += 4
        if (dlen < 0) fail(`synced registry ${name} entry ${ename} has no network data`)
        const data = syncedRaw.subarray(off, off + dlen); off += dlen
        // Ordered registries already have deterministic vanilla codec order; the three whose
        // vanilla codecs encode identity-hashed maps (Calcite's unordered cases) are sorted by
        // compound key, matching rig/runner/unordered.calx's sorted_contents.
        entries.push({ name: ename, nbt: unordered ? canonicalNetworkNbt(data) : Buffer.from(data) })
      }
      syncedRegs.push({ name, entries })
    }
    if (off !== syncedRaw.length) fail('trailing bytes in synced oracle output')
  }
  if (syncedRegs.length !== SYNCED_NAME_ORDER.length) fail(`synced registry count ${syncedRegs.length} != ${SYNCED_NAME_ORDER.length}`)
  for (let i = 0; i < syncedRegs.length; i++) {
    if (syncedRegs[i].name !== 'minecraft:' + SYNCED_NAME_ORDER[i]) {
      fail(`synced registry order mismatch at ${i}: ${syncedRegs[i].name}`)
    }
    if (syncedRegs[i].entries.length === 0) fail(`synced registry ${syncedRegs[i].name} is empty`)
    for (const e of syncedRegs[i].entries) {
      if (!e.name.startsWith('minecraft:')) fail(`unexpected synced entry namespace ${e.name}`)
    }
  }

  // ------------------------------------------------------------ registries (static from reports, synced, world/tag-only)
  const regs = []
  const regByPath = new Map()
  function addRegistry(desc) {
    const key = desc.name.slice('minecraft:'.length)
    if (regByPath.has(key)) fail(`duplicate registry ${desc.name}`)
    desc.path = key
    desc.regIndex = regs.length
    regs.push(desc)
    regByPath.set(key, desc)
    pool.add(desc.name)
    for (const e of desc.entries) pool.add(e.name)
  }
  for (const name of Object.keys(registriesReport).sort()) {
    const r = registriesReport[name]
    const entries = Object.entries(r.entries || {})
      .map(([ename, e]) => ({ name: ename, id: e.protocol_id }))
      .sort((a, b) => a.id - b.id)
    for (let i = 0; i < entries.length; i++) {
      if (entries[i].id !== i) fail(`registry ${name} has non-dense protocol ids at ${entries[i].name}`)
      if (entries[i].id > 0xffff) fail(`registry ${name} id exceeds u16`)
    }
    let defaultId = 0xffff
    if (r.default !== undefined && r.default !== null) {
      const d = entries.find(e => e.name === r.default)
      if (!d) fail(`registry ${name} default ${r.default} not in entries`)
      defaultId = d.id
    }
    addRegistry({
      name, kind: 0, protocolId: r.protocol_id === undefined ? 0xffff : r.protocol_id,
      defaultId, entries, aux: 0xffff, blobs: null,
    })
  }
  for (let i = 0; i < syncedRegs.length; i++) {
    const sr = syncedRegs[i]
    let defaultId = sr.name === 'minecraft:worldgen/biome' ? 0xffff : 0xffff
    addRegistry({
      name: sr.name, kind: 1, protocolId: 0xffff, defaultId,
      entries: sr.entries.map((e, j) => ({ name: e.name, id: j })), aux: i,
      blobs: sr.entries.map(e => e.nbt),
    })
  }
  // Discover world registries needed by tags: worldgen/<dir> and top-level data dirs used in tags.
  const dataTagDirs = new Set()
  const tagBase = path.join(dataBase, 'tags')
  for (const f of listFiles(tagBase, '.json')) {
    const rel = relNoExt(tagBase, f)
    const parts = rel.split('/')
    let regPath
    if (parts[0] === 'worldgen') {
      if (parts.length < 3) fail(`bad worldgen tag path ${rel}`)
      regPath = `worldgen/${parts[1]}`
    } else {
      if (parts.length < 2) fail(`bad tag path ${rel}`)
      regPath = parts[0]
    }
    dataTagDirs.add(regPath)
  }
  // Commands name these too, though no tag does; last, so that the other registries keep their numbers.
  dataTagDirs.add('worldgen/template_pool')
  const worldRegPaths = new Set()
  for (const regPath of dataTagDirs) {
    const changedBefore = regs.length
    if (regByPath.has(regPath)) continue
    const dir = path.join(dataBase, regPath)
    if (!fs.existsSync(dir) || !fs.statSync(dir).isDirectory()) {
      // Tag registry with no data files (e.g. static registry that has tags)
      fail(`tag directory ${regPath} has no registry in reports or generated data`)
    }
    worldRegPaths.add(regPath)
    const files = listFiles(dir, '.json')
    const entries = files.map(f => ({ name: 'minecraft:' + relNoExt(dir, f), id: 0 }))
      .sort((a, b) => Buffer.compare(Buffer.from(a.name), Buffer.from(b.name)))
    entries.forEach((e, i) => { e.id = i })
    addRegistry({ name: 'minecraft:' + regPath, kind: 2, protocolId: 0xffff, defaultId: 0xffff, entries, aux: 0xffff, blobs: null })
  }

  const entryLookup = new Map()
  for (const reg of regs) entryLookup.set(reg.name, new Map(reg.entries.map(e => [e.name, e.id])))

  // ------------------------------------------------------------ tags
  const rawTags = new Map()
  for (const file of listFiles(tagBase, '.json')) {
    const rel = relNoExt(tagBase, file)
    const parts = rel.split('/')
    let regPath, tagName
    if (parts[0] === 'worldgen') {
      regPath = `worldgen/${parts[1]}`
      tagName = parts.slice(2).join('/')
    } else {
      regPath = parts[0]
      tagName = parts.slice(1).join('/')
    }
    const reg = regByPath.get(regPath)
    if (!reg) fail(`tag ${rel} has unknown registry ${regPath}`)
    const key = reg.name + '\u0000' + 'minecraft:' + tagName
    if (rawTags.has(key)) fail(`duplicate tag ${rel}`)
    const obj = readJson(file)
    if (!Array.isArray(obj.values)) fail(`tag ${rel} missing values array`)
    rawTags.set(key, { regName: reg.name, name: 'minecraft:' + tagName, values: obj.values })
  }
  const resolvedCache = new Map()
  const resolving = new Set()
  function qualify(id) { return id.includes(':') ? id : 'minecraft:' + id }
  function resolveTag(regName, tagName) {
    const key = regName + '\u0000' + tagName
    const cached = resolvedCache.get(key)
    if (cached) return cached
    const raw = rawTags.get(key)
    if (!raw) fail(`missing referenced tag ${tagName} in ${regName}`)
    if (resolving.has(key)) fail(`tag cycle at ${key}`)
    resolving.add(key)
    const map = entryLookup.get(regName)
    const ids = []
    const seen = new Set()
    const addId = (id) => { if (!seen.has(id)) { seen.add(id); ids.push(id) } }
    for (const v of raw.values) {
      let idName, required = true
      if (typeof v === 'string') idName = v
      else if (v && typeof v === 'object') { idName = v.id; required = v.required !== false }
      else fail(`bad tag value in ${regName} ${tagName}`)
      if (typeof idName !== 'string') fail(`bad tag value id in ${regName} ${tagName}`)
      if (idName.startsWith('#')) {
        const ref = qualify(idName.slice(1))
        if (!rawTags.has(regName + '\u0000' + ref)) {
          if (required) fail(`tag ${regName} ${tagName} references missing tag ${ref}`)
          continue
        }
        for (const id of resolveTag(regName, ref)) addId(id)
      } else {
        const entryName = qualify(idName)
        const id = map.get(entryName)
        if (id === undefined) {
          if (required) fail(`tag ${regName} ${tagName} references missing entry ${entryName}`)
        } else addId(id)
      }
    }
    resolving.delete(key)
    // Vanilla preserves tag entry order (and nested tag expansion order); do not sort.
    resolvedCache.set(key, ids)
    return ids
  }
  const tags = []
  for (const [key, raw] of rawTags) {
    const ids = resolveTag(raw.regName, raw.name)
    if (ids.length > 0xffff) fail('tag entry count exceeds u16')
    tags.push({ regName: raw.regName, regIndex: regByPath.get(raw.regName.slice('minecraft:'.length)).regIndex, name: raw.name, ids })
  }
  for (const t of tags) pool.add(t.name)

  // ------------------------------------------------------------ blocks: report properties/states + assets state behavior
  const blockReg = regByPath.get('block')
  const itemReg = regByPath.get('item')
  if (!blockReg || !itemReg) fail('block/item registries missing')
  const assetBlocksByName = new Map()
  for (const b of blockAssets.blocks) {
    if (assetBlocksByName.has(b.name)) fail(`duplicate pumpkin block ${b.name}`)
    assetBlocksByName.set(b.name, b)
  }
  const assetStateById = []
  let assetStateCount = 0
  for (const b of blockAssets.blocks) {
    for (const st of b.states) {
      if (assetStateById[st.id] !== undefined) fail(`duplicate pumpkin state id ${st.id}`)
      assetStateById[st.id] = { block: b, state: st }
      assetStateCount++
    }
  }
  if (assetStateCount !== assetStateById.length) fail('pumpkin state ids are not dense')

  // shapes: global box table + interned shape index lists
  const shapeBoxes = []
  const exactDoubles = new Map() // f32 -> the vanilla double it stands for, where they differ
  const boxIds = new Map()
  function internBox(coords) {
    const key = coords.join(',')
    let id = boxIds.get(key)
    if (id === undefined) {
      id = shapeBoxes.length
      if (id > 0xffff) fail('too many shape boxes')
      boxIds.set(key, id)
      shapeBoxes.push(coords)
      for (const c of coords) {
        const single = Math.fround(c)
        if (single === c) continue
        if ((exactDoubles.get(single) ?? c) !== c) fail(`two shape coordinates share the f32 ${single}`)
        exactDoubles.set(single, c)
      }
    }
    return id
  }
  internBox([0, 0, 0, 1, 1, 1]) // 0 = the unit cube
  const shapeListMap = new Map()
  const shapeLists = []
  const shapeLines = [] // [list, [x, y, z lines]] where they aren't those of the joined boxes
  function internShapeList(indices, lines = null) {
    for (const i of indices) if (!Number.isInteger(i) || i < 0 || i >= shapeBoxes.length) fail(`bad shape index ${i}`)
    const key = indices.join(',') + (lines ? JSON.stringify(lines) : '')
    let id = shapeListMap.get(key)
    if (id === undefined) {
      id = shapeLists.length
      if (id > 0xffff) fail('too many shape lists')
      shapeLists.push(indices.slice())
      if (lines) shapeLines.push([id, lines])
      shapeListMap.set(key, id)
    }
    return id
  }
  internShapeList([]) // 0 = empty
  const vanillaShapes = vanilla.shapes.map((flat, n) => {
    const ids = []
    for (let i = 0; i < flat.length; i += 6) ids.push(internBox(flat.slice(i, i + 6)))
    return internShapeList(ids, vanilla.shape_lines[n])
  })
  for (const c of vanilla.shapes.flat()) {
    if (Math.fround(c) === c && (exactDoubles.get(c) ?? c) !== c) fail(`shape coordinate ${c} is also the f32 of another`)
  }

  // sound types
  const soundTypes = blockAssets.sound_types.map(st => ({
    name: st.name, volume: Number(st.volume), pitch: Number(st.pitch),
    breakSound: st.break_sound ?? null, stepSound: st.step_sound ?? null,
    placeSound: st.place_sound ?? null, hitSound: st.hit_sound ?? null,
    fallSound: st.fall_sound ?? null,
  }))
  for (const st of soundTypes) {
    pool.add(st.name)
    for (const k of ['breakSound', 'stepSound', 'placeSound', 'hitSound', 'fallSound']) if (st[k] !== null) pool.add(st[k])
  }

  const blockNamesById = blockReg.entries.map(e => e.name)
  if (new Set(Object.keys(blocksReport)).size !== blockNamesById.length) fail('blocks report/registry count mismatch')

  // determine per-block property order/values from report states, verify mixed-radix
  const blockPlans = []
  let totalStates = 0
  for (let blockId = 0; blockId < blockNamesById.length; blockId++) {
    const name = blockNamesById[blockId]
    const full = name
    const rep = blocksReport[full]
    if (!rep) fail(`block ${full} missing from blocks.json`)
    const short = full.slice('minecraft:'.length)
    const ab = assetBlocksByName.get(short)
    if (!ab) fail(`block ${short} missing from Pumpkin assets/blocks.json`)
    if (ab.id !== blockId) fail(`pumpkin block id mismatch ${short}: ${ab.id} != ${blockId}`)
    if (ab.name !== short) fail(`pumpkin block name mismatch ${short}`)
    const repStates = rep.states.slice().sort((a, b) => a.id - b.id)
    if (repStates.length !== rep.states.length) fail(`duplicate state id in ${full}`)
    if (repStates.length === 0) fail(`block ${full} has no states`)
    if (repStates[0].id !== totalStates) fail(`block ${full} state range not contiguous: ${repStates[0].id} != ${totalStates}`)
    for (let i = 1; i < repStates.length; i++) {
      if (repStates[i].id !== repStates[i - 1].id + 1) fail(`non-contiguous state ids in ${full}`)
    }
    if (ab.states.length !== repStates.length) fail(`pumpkin state count mismatch ${short}`)
    const defs = repStates.filter(s => s.default === true)
    if (defs.length !== 1) fail(`block ${full} has ${defs.length} default states`)
    const defaultState = defs[0].id
    if (ab.default_state_id !== defaultState) fail(`pumpkin default state mismatch ${short}: ${ab.default_state_id} != ${defaultState}`)
    for (let i = 0; i < repStates.length; i++) {
      const rs = repStates[i]
      const ast = ab.states[i]
      if (ast.id !== rs.id) fail(`pumpkin state id mismatch ${short}: ${ast.id} != ${rs.id}`)
      if (assetStateById[rs.id].state !== ast) fail(`pumpkin state id duplicate ${rs.id}`)
    }
    const props = rep.properties || {}
    const propNames = Object.keys(props)
    if (propNames.length > 255) fail(`too many properties on ${full}`)
    let plan
    if (propNames.length === 0) {
      if (repStates.length !== 1) fail(`propertyless block ${full} has ${repStates.length} states`)
      plan = { order: [], strides: [], values: [], counts: [] }
    } else {
      const first = repStates[0].properties || {}
      const strideOf = new Map()
      for (const pn of propNames) {
        if (!Array.isArray(props[pn]) || props[pn].length === 0) fail(`bad property ${pn} on ${full}`)
        let stride = 0
        for (let o = 1; o < repStates.length; o++) {
          if ((repStates[o].properties || {})[pn] !== first[pn]) { stride = o; break }
        }
        if (stride === 0) fail(`property ${pn} never changes on ${full}`)
        strideOf.set(pn, stride)
      }
      const order = propNames.slice().sort((a, b) => strideOf.get(b) - strideOf.get(a) || (a < b ? -1 : 1))
      const strides = order.map(pn => strideOf.get(pn))
      let mult = 1
      for (let i = order.length - 1; i >= 0; i--) {
        if (strides[i] !== mult) fail(`property stride mismatch on ${full} property ${order[i]}: ${strides[i]} != ${mult}`)
        mult *= props[order[i]].length
      }
      if (mult !== repStates.length) fail(`property product ${mult} != states ${repStates.length} on ${full}`)
      const values = order.map((pn, pi) => {
        const stride = strides[pi]
        const count = props[pn].length
        const vals = []
        for (let vi = 0; vi < count; vi++) {
          const s = repStates[vi * stride]
          if (!s) fail(`state index out of range deriving values of ${pn} on ${full}`)
          vals.push(s.properties[pn])
        }
        return vals
      })
      // verify all states match mixed radix
      for (let o = 0; o < repStates.length; o++) {
        const sp = repStates[o].properties || {}
        for (let pi = 0; pi < order.length; pi++) {
          const idx = Math.floor(o / strides[pi]) % values[pi].length
          if (sp[order[pi]] !== values[pi][idx]) {
            fail(`state ${repStates[o].id} property ${order[pi]} does not match mixed-radix enumeration for ${full}`)
          }
        }
      }
      plan = { order, strides, values, counts: values.map(v => v.length) }
    }
    // verify asset state ids globally dense and map
    blockPlans.push({
      name: full, short, blockId, minState: repStates[0].id, stateCount: repStates.length,
      defaultOffset: defaultState - repStates[0].id, plan, repStates, ab,
    })
    totalStates += repStates.length
  }
  if (totalStates !== assetStateById.length) fail(`states: report ${totalStates} vs pumpkin ${assetStateById.length}`)
  if (totalStates > 0xffff_ffff) fail('too many states')

  // property definition table (deduped by name + ordered values)
  const propDefMap = new Map()
  const propDefs = []
  function internPropDef(name, values) {
    const key = name + '\u0000' + values.join('\u0001')
    let id = propDefMap.get(key)
    if (id === undefined) {
      id = propDefs.length
      if (id > 0xffff) fail('too many property definitions')
      propDefs.push({ name, values: values.slice() })
      propDefMap.set(key, id)
    }
    return id
  }
  for (const bp of blockPlans) {
    bp.slots = []
    const plan = bp.plan
    for (let i = 0; i < plan.order.length; i++) {
      const defId = internPropDef(plan.order[i], plan.values[i])
      bp.slots.push({ defId, stride: plan.strides[i] })
      pool.add(plan.order[i])
      for (const v of plan.values[i]) pool.add(v)
    }
  }

  // State attribute records. States share a record where every answer is the same: there are about
  // 2,300 records for 37,840 states.
  if (vanilla.states.length !== totalStates) fail(`states: report ${totalStates} vs vanilla ${vanilla.states.length}`)
  const FLAGS = ['air', 'ignited_by_lava', 'requires_tool', 'skylight_down', 'replaceable', null, 'solid', 'collision_full_block',
    'redstone_conductor', 'random_ticks', 'solid_render', 'can_occlude', 'analog_output', 'shape_for_light'] // STATE_FLAG_*, then waterlogged; null: holds a fluid
  const FLAGS2 = ['signal_source', 'block_entity', 'large_collision', 'suffocating', 'path_land', 'path_water', 'path_air',
    'terrain_particles', 'post_process', 'light_permeable', 'burning', 'liquid', null, 'entity_inside', 'own_visual'] // STATE_FLAG2_*; null: inside_by_entity
  const packFlags = (bits, names) => names.reduce((acc, n, i) => n === null ? acc : acc | (Math.floor(bits / VF[n]) % 2 << i), 0)
  const stateFlags = (v) => packFlags(v[COL.flags], FLAGS) | (v[COL.fluid] > 0 ? 1 << 5 : 0)
  const soundIndex = new Map(soundTypes.map((st, i) => [st.name, i]))
  soundIndex.set('', 255)
  const stateRecords = []
  const stateRecordIds = new Map()
  const stateRefs = []
  const stateOverrides = [] // states whose map colour or sound differs from their block's default state
  const blockFirst = [] // per block: the default state's map colour and sound, and its flags
  for (const bp of blockPlans) {
    const main = vanilla.states[bp.minState + bp.defaultOffset]
    const first = { mapColor: main[COL.map_color], sound: soundIndex.get(main[COL.sound_set]), overrides: 0, flags: stateFlags(main), common: 0xffff }
    blockFirst.push(first)
    for (let i = 0; i < bp.stateCount; i++) {
      const sid = bp.minState + i
      const v = vanilla.states[sid]
      const same = (col) => { if (v[COL[col]] !== main[COL[col]]) fail(`${col} differs between states of ${bp.name}`) }
      same('destroy_speed'); same('push_reaction'); same('instrument')
      let flags = stateFlags(v)
      first.common &= ~(flags ^ first.flags)
      if ((bp.repStates[i].properties || {}).waterlogged === 'true') flags |= 1 << 14
      let flags2 = packFlags(v[COL.flags], FLAGS2)
      // The one shape vanilla cannot give without an entity (powder snow): its collision shape.
      const inside = v[COL.inside] < 0 ? v[COL.collision] : v[COL.inside]
      if (v[COL.inside] < 0) flags2 |= 1 << 12
      const sound = soundIndex.get(v[COL.sound_set])
      if (sound === undefined) fail(`unknown sound type ${v[COL.sound_set]}`)
      if (sound !== first.sound || v[COL.map_color] !== first.mapColor) {
        first.overrides = 1
        stateOverrides.push([sid, v[COL.map_color], sound])
      }
      const sturdy = v[COL.sturdy]
      const w = new Writer()
      w.u16(flags).u16(flags2).u32(sturdy)
      w.u8(v[COL.light_emission]).u8(v[COL.light_dampening]).u8(v[COL.path_type]).u8(v[COL.fluid])
      w.u8(v[COL.fluid_amount] | (v[COL.fluid_falling] ? 16 : 0)).u8(v[COL.valid_spawn])
      // Six FULL faces, then CENTER down and up.
      w.u8((sturdy & 0x3f) | (sturdy >> 6 & 1) << 6 | (sturdy >> 7 & 1) << 7).u8(v[COL.occluded_faces])
      for (const col of ['collision_at_origin', 'outline_at_origin', 'support', 'occlusion', 'interaction']) w.u16(vanillaShapes[v[COL[col]]])
      w.u16(vanillaShapes[inside]).u16(vanillaShapes[v[COL.collision]]).u16(vanillaShapes[v[COL.outline]])
      w.u16(vanillaShapes[v[COL.visual]])
      const buf = w.buf()
      const key = buf.toString('latin1')
      let id = stateRecordIds.get(key)
      if (id === undefined) { id = stateRecords.length; stateRecordIds.set(key, id); stateRecords.push(buf) }
      stateRefs.push(id)
    }
  }
  if (stateRecords.length > 0xffff) fail('too many state records')

  // block attribute records (all asset block fields)
  const blockAttrRecords = []
  for (const bp of blockPlans) {
    const ab = bp.ab
    const vb = vanilla.blocks[bp.blockId]
    if (vb.name !== bp.name) fail(`vanilla block order: ${vb.name} != ${bp.name}`)
    const first = blockFirst[bp.blockId]
    const main = vanilla.states[bp.minState + bp.defaultOffset]
    const finite = (v, what) => { if (typeof v !== 'number' || !Number.isFinite(v)) fail(`bad ${what} on ${ab.name}`); return v }
    const hardness = finite(vb.destroy_time, 'destroy_time')
    const resistance = finite(vb.explosion_resistance, 'explosion_resistance')
    const slipperiness = finite(vb.friction, 'friction')
    const velocity = finite(vb.speed_factor, 'speed_factor')
    const jump = finite(vb.jump_factor, 'jump_factor')
    const bounce = finite(vb.bounce_restitution, 'bounce_restitution')
    const fallRed = finite(vb.fall_distance_reduction, 'fall_distance_reduction')
    const instrument = main[COL.instrument]
    pool.add(instrument)
    if (vb.loot_table) pool.add(vb.loot_table)
    const push = main[COL.push_reaction]
    const pistonMap = { PUSH_PULL: 0, POPPED: 1, BLOCK: 2, IMMOVEABLE: 3, PUSH: 4 }
    if (!(push in pistonMap)) fail(`unknown push reaction ${push} on ${ab.name}`)
    let expType = 0, expMin = 0, expMax = 0
    if (ab.experience !== undefined) {
      const e = ab.experience.experience
      if (typeof e === 'number') { expType = 1; expMin = e; expMax = e }
      else if (e && typeof e === 'object' && e.type === 'minecraft:uniform') {
        expType = 2; expMin = e.min_inclusive; expMax = e.max_inclusive
      } else fail(`unknown experience shape on ${ab.name}: ${JSON.stringify(ab.experience)}`)
    }
    if (vb.xp_min !== undefined) {
      expMin = vb.xp_min
      expMax = vb.xp_max
      expType = expMin === expMax ? 1 : 2
    } else if (expType !== 0) fail(`experience of ${ab.name} is not in vanilla's block`)
    const spread = vb.ignite_odds, burn = vb.burn_odds
    const hasFlammable = spread > 0 || burn > 0 ? 1 : 0
    if (spread > 255 || burn > 255) fail(`bad fire odds on ${ab.name}`)
    const shapeOffsetType = vb.offset
    const shapeMaxH = shapeOffsetType ? finite(vb.max_horizontal_offset, 'max_horizontal_offset') : 0
    const shapeMaxV = shapeOffsetType === 2 ? finite(vb.max_vertical_offset, 'max_vertical_offset') : 0
    const beType = vb.block_entity_type < 0 ? 0xffff : vb.block_entity_type
    if (vb.item > 0xffff) fail(`bad item on ${ab.name}`)
    // block_flags names flags all states of the block share: check it against vanilla's.
    if ((ab.block_flags & ~(first.flags & first.common)) !== 0) fail(`block flags of ${ab.name}: ${ab.block_flags}, vanilla ${first.flags & first.common}`)
    const flags8 = hasFlammable | first.overrides << 1 | (vb.dynamic_shape ? 4 : 0)
    blockAttrRecords.push({
      hardness, resistance, slipperiness, velocity, jump, bounce, fallRed,
      lootTable: vb.loot_table, itemId: vb.item, mapColor: first.mapColor, sound: first.sound,
      piston: pistonMap[push], blockFlags: ab.block_flags,
      beType, instrument, expMin: expMin | 0, expMax: expMax | 0, expType,
      spread, burn, shapeOffsetType, shapeMaxH, shapeMaxV,
      flags8,
      setType: vb.set_type === null ? 0xff : vanilla.set_types.findIndex(t => t.name === vb.set_type),
      woodType: vb.wood_type === null ? 0xff : vanilla.wood_types.findIndex(t => t.name === vb.wood_type),
    })
  }

  // Door, button and plate families, wood families, and the other small tables of vanilla's own.
  for (const t of vanilla.set_types) for (const n of [t.name, t.sound_set, ...t.sounds]) pool.add(n)
  for (const t of vanilla.wood_types) for (const n of [t.name, t.sound_set, t.hanging_sign_sound_set, t.fence_gate_close, t.fence_gate_open]) pool.add(n)
  for (const t of vanilla.path_types) pool.add(t.name)
  for (const n of vanilla.known_pack) pool.add(n)
  if (vanilla.valid_spawns.length > 255) fail('too many spawn rules')

  // ------------------------------------------------------------ items
  const itemDir = path.join(reports, 'minecraft', 'components', 'item')
  const itemNames = itemReg.entries.map(e => e.name)
  if (itemNames.length !== fs.readdirSync(itemDir).filter(f => f.endsWith('.json')).length) fail('items report/registry count mismatch')
  const itemRecords = []
  for (let id = 0; id < itemNames.length; id++) {
    const name = itemNames[id]
    const short = name.slice('minecraft:'.length)
    const f = path.join(itemDir, short + '.json')
    if (!fs.existsSync(f)) fail(`item ${name} missing components report`)
    const rep = readJson(f)
    if (!rep.components || typeof rep.components !== 'object') fail(`item ${name} missing components`)
    pool.add(name)
    const v = vanilla.items[id]
    if (v.name !== name) fail(`vanilla item order: ${v.name} != ${name}`)
    let remainder = 0xffff
    if (v.crafting_remainder) {
      if (Object.keys(v.crafting_remainder).join() !== 'id') fail(`crafting remainder of ${name} is more than an item`)
      remainder = itemNames.indexOf(v.crafting_remainder.id)
      if (remainder < 0) fail(`crafting remainder of ${name} is unknown`)
    }
    pool.add(v.use_animation)
    if (v.use_duration < 0) fail(`use duration of ${name} needs an entity`)
    itemRecords.push({
      name, json: JSON.stringify(rep.components), remainder, block: v.block ?? 0xffff, wallBlock: v.wall_block ?? 0xffff,
      flags: (v.fits_in_containers ? 1 : 0) | (v.use_on_release ? 2 : 0), animation: v.use_animation, duration: v.use_duration,
    })
  }
  // dedupe component JSON strings
  const itemBlobMap = new Map()
  const itemBlobParts = []
  let itemBlobLen = 0
  for (const it of itemRecords) {
    let pos = itemBlobMap.get(it.json)
    if (pos === undefined) {
      const b = Buffer.from(it.json, 'utf8')
      pos = itemBlobLen
      itemBlobMap.set(it.json, pos)
      itemBlobParts.push(b)
      itemBlobLen += b.length
    }
    it.offset = pos
    it.length = Buffer.byteLength(it.json, 'utf8')
  }
  const itemBlob = Buffer.concat(itemBlobParts, itemBlobLen)

  // ------------------------------------------------------------ content: recipes, loot tables, advancements
  function loadContent(dirRel, needType, noTypeField) {
    const base = path.join(dataBase, dirRel)
    const files = listFiles(base, '.json')
    const recs = []
    for (const f of files) {
      const name = 'minecraft:' + relNoExt(base, f)
      const obj = readJson(f)
      let type = noTypeField ? null : obj.type
      if (!noTypeField && (typeof type !== 'string' || type.length === 0)) fail(`missing type in ${f}`)
      if (type !== null) pool.add(type)
      pool.add(name)
      recs.push({ name, type, json: JSON.stringify(obj) })
    }
    recs.sort((a, b) => Buffer.compare(Buffer.from(a.name), Buffer.from(b.name)))
    return recs
  }
  const recipeRecords = loadContent('recipe', true, false)
  const lootRecords = loadContent('loot_table', true, false)
  const advRecords = loadContent('advancement', false, true)

  // Files that only code which needs them reads. Numbers keep the text they were written in.
  const fileGroups = FILE_REGISTRIES.filter(dir => fs.existsSync(path.join(dataBase, dir))).map(dir => {
    const base = path.join(dataBase, dir)
    const files = listFiles(base, '.json').map(f => ({ name: 'minecraft:' + relNoExt(base, f), json: JSON.stringify(parseExact(fs.readFileSync(f, 'utf8'))) }))
    files.sort((a, b) => Buffer.compare(Buffer.from(a.name), Buffer.from(b.name)))
    pool.add('minecraft:' + dir)
    for (const f of files) pool.add(f.name)
    return { name: 'minecraft:' + dir, files }
  }).sort((a, b) => Buffer.compare(Buffer.from(a.name), Buffer.from(b.name)))

  // ------------------------------------------------------------ packets
  const phaseOrder = ['handshake', 'status', 'login', 'configuration', 'play']
  const dirOrder = ['serverbound', 'clientbound']
  const packetRecords = []
  const packetConsts = []
  for (let pi = 0; pi < phaseOrder.length; pi++) {
    const phase = phaseOrder[pi]
    const ph = packetsReport[phase]
    if (!ph) fail(`missing packet phase ${phase}`)
    for (const other of Object.keys(ph)) if (!dirOrder.includes(other)) fail(`unknown packet direction ${other}`)
    for (let di = 0; di < dirOrder.length; di++) {
      const dir = dirOrder[di]
      const pkts = ph[dir]
      if (!pkts) continue
      const list = Object.entries(pkts).map(([pname, v]) => ({ name: pname, id: v.protocol_id }))
        .sort((a, b) => a.id - b.id)
      for (let i = 0; i < list.length; i++) {
        const p = list[i]
        if (p.id !== i) fail(`packet ids not dense in ${phase}/${dir}`)
        if (typeof p.name !== 'string' || !p.name.startsWith('minecraft:')) fail(`bad packet name ${p.name}`)
        if (p.id > 0xffff) fail(`packet id exceeds u16 ${p.name}`)
        pool.add(p.name)
        packetRecords.push({ phase: pi, dir: di, name: p.name, id: p.id })
        const short = p.name.slice('minecraft:'.length)
        const cname = `PACKET_${phase.toUpperCase()}_${dir.toUpperCase()}_${short.toUpperCase().replace(/[^A-Z0-9]/g, '_')}`
        packetConsts.push({ cname, id: p.id, phase, dir, name: p.name })
      }
    }
  }
  packetConsts.sort((a, b) => phaseOrder.indexOf(a.phase) - phaseOrder.indexOf(b.phase) ||
    dirOrder.indexOf(a.dir) - dirOrder.indexOf(b.dir) || a.id - b.id)
  const seenConsts = new Set()
  for (const c of packetConsts) {
    if (seenConsts.has(c.cname)) fail(`duplicate packet constant ${c.cname}`)
    seenConsts.add(c.cname)
  }

  // ------------------------------------------------------------ entities
  const entityReg = regByPath.get('entity_type')
  const attrReg = regByPath.get('attribute')
  if (!entityReg || !attrReg) fail('entity_type/attribute registry missing')
  const entityNames = entityReg.entries.map(e => e.name)
  const attrNames = attrReg.entries.map(e => e.name)
  if (attrNames.length > 255 || attrNames.join() !== vanilla.attributes.map(a => a.name).join()) fail('attribute registry mismatch')
  if (entityNames.join() !== vanilla.entities.map(e => e.name).join()) fail('entity registry mismatch')
  // Sizes are shared: 163 types with 18 poses, grown and baby, have fewer than 200 distinct ones.
  const dimRecords = []
  const dimIds = new Map()
  const attachPoints = []
  function internDims(d) {
    const key = JSON.stringify(d)
    let id = dimIds.get(key)
    if (id === undefined) {
      id = dimRecords.length
      if (id > 254) fail('too many entity sizes for u8')
      dimIds.set(key, id)
      const counts = d.slice(4).map(l => l.length / 3)
      dimRecords.push({ width: d[0], height: d[1], eye: d[2], fixed: d[3] ? 1 : 0, counts, at: attachPoints.length })
      for (const l of d.slice(4)) for (let i = 0; i < l.length; i += 3) attachPoints.push(l.slice(i, i + 3))
    }
    return id
  }
  const poseNames = Object.keys(vanilla.entities[0].poses)
  for (const n of poseNames) pool.add(n)
  const entityRecords = []
  const entityAttrPairs = []
  for (let id = 0; id < entityNames.length; id++) {
    const v = vanilla.entities[id]
    for (const n of [v.name, v.category, v.immune_to]) pool.add(n)
    if (v.loot_table !== null) pool.add(v.loot_table)
    const attrs = Object.entries(v.attributes ?? {}).map(([n, value]) => ({ id: attrNames.indexOf(n), value })).sort((x, y) => x.id - y.id)
    const baby = v.baby_poses?.standing ?? [0, 0, 0]
    const flags = ['serialize', 'summon', 'fire_immune', 'spawn_far_from_player', 'allowed_in_peaceful', 'track_deltas', 'op_only_nbt', 'living']
      .reduce((acc, n, i) => acc | (v[n] ? 1 << i : 0), v.attributes ? 256 : 0)
    if (v.tracking_range > 255) fail(`tracking range of ${v.name}`)
    entityRecords.push({
      name: v.name, id, attrOffset: entityAttrPairs.length, attrCount: attrs.length, hasBaby: v.baby_poses ? 1 : 0,
      width: v.dimensions[0], height: v.dimensions[1], eye: v.dimensions[2], scale: v.spawn_dimensions_scale,
      maxHealth: v.attributes?.['minecraft:max_health'] ?? 0, babyW: baby[0], babyH: baby[1], babyEye: baby[2],
      category: v.category, flags, trackingRange: v.tracking_range, updateInterval: v.update_interval,
      lootTable: v.loot_table, immuneTo: v.immune_to, dims: internDims(v.dimensions),
      poses: poseNames.map(n => internDims(v.poses[n])),
      babyPoses: poseNames.map(n => v.baby_poses ? internDims(v.baby_poses[n]) : 0xff),
    })
    entityAttrPairs.push(...attrs)
  }

  // ------------------------------------------------------------ freeze strings
  const stringsFrozen = pool.freeze()
  const SID = (s) => {
    const id = stringsFrozen.map.get(s)
    if (id === undefined) fail(`string not interned: ${s}`)
    return id
  }
  const strings = stringsFrozen.list
  if (strings.length > 0xffff_ffff) fail('string table too large')

  // ------------------------------------------------------------ encode sections
  const sections = new Map()

  // STRINGS
  {
    const w = new Writer()
    const offsets = new Array(strings.length + 1)
    let off = 0
    const chunks = []
    for (let i = 0; i < strings.length; i++) {
      offsets[i] = off
      const b = stringsFrozen.bytes[i]
      chunks.push(b)
      off += b.length
    }
    offsets[strings.length] = off
    w.u32(strings.length).u32(off)
    for (const o of offsets) w.u32(o)
    for (const c of chunks) w.bytes(c)
    sections.set(SEC.STRINGS, { raw: w.buf(), flags: 0 })
  }

  // registries: build sorted entry lookup arrays by name sid
  const regRecordsOut = []
  let regEntryTotal = 0
  for (const reg of regs) {
    const entries = reg.entries.map(e => ({ name: e.name, sid: SID(e.name), id: e.id }))
    entries.sort((a, b) => a.id - b.id)
    for (let i = 0; i < entries.length; i++) if (entries[i].id !== i) fail(`non-dense entries in ${reg.name}`)
    const sorted = entries.slice().sort((a, b) => a.sid - b.sid)
    regRecordsOut.push({ reg, entries, sorted, entryStart: regEntryTotal, sortedStart: regEntryTotal })
    regEntryTotal += entries.length
  }
  {
    const w = new Writer()
    w.u32(regs.length).u32(regEntryTotal)
    for (const r of regRecordsOut) {
      w.u32(SID(r.reg.name))
      w.u32(r.entryStart)
      w.u32(r.entryStart) // sorted ids occupy the same slot count in a parallel array
      w.u16(r.entries.length)
      w.u16(r.reg.defaultId)
      w.u16(r.reg.protocolId)
      w.u8(r.reg.kind)
      w.u8(0)
      w.u16(r.reg.aux)
    }
    for (const r of regRecordsOut) for (const e of r.entries) { w.u32(e.sid); w.u16(e.id) }
    for (const r of regRecordsOut) for (const e of r.sorted) { w.u16(e.id) }
    sections.set(SEC.REGISTRIES, { raw: w.buf(), flags: 0 })
  }

  // SYNCED
  {
    const w = new Writer()
    let entryTotal = 0, blobLen = 0
    for (const sr of syncedRegs) { entryTotal += sr.entries.length; for (const e of sr.entries) blobLen += e.nbt.length }
    w.u32(syncedRegs.length).u32(entryTotal).u32(blobLen)
    let entryCursor = 0
    for (const sr of syncedRegs) {
      w.u32(SID(sr.name)).u32(entryCursor).u32(sr.entries.length)
      entryCursor += sr.entries.length
    }
    const blobs = []
    let boff = 0
    for (const sr of syncedRegs) {
      for (const e of sr.entries) {
        w.u32(SID(e.name)).u32(boff).u32(e.nbt.length)
        blobs.push(e.nbt)
        boff += e.nbt.length
      }
    }
    for (const b of blobs) w.bytes(b)
    const raw = w.buf()
    if (raw.length > 0xffff_ffff) fail('synced section too large')
    sections.set(SEC.SYNCED, { raw, flags: 0 })
  }

  // PROPS
  {
    const w = new Writer()
    let valueTotal = 0
    for (const d of propDefs) valueTotal += d.values.length
    w.u32(propDefs.length).u32(valueTotal)
    let cursor = 0
    for (const d of propDefs) {
      w.u32(SID(d.name)).u32(cursor).u16(d.values.length).u16(0)
      cursor += d.values.length
    }
    for (const d of propDefs) for (const v of d.values) w.u32(SID(v))
    sections.set(SEC.PROPS, { raw: w.buf(), flags: 0 })
  }

  // BLOCKS
  {
    const w = new Writer()
    let propSlotTotal = 0
    for (const bp of blockPlans) propSlotTotal += bp.slots.length
    w.u32(blockPlans.length).u32(totalStates).u32(propSlotTotal)
    let slotCursor = 0
    for (const bp of blockPlans) {
      w.u32(SID(bp.name))
      w.u32(bp.minState)
      w.u16(bp.stateCount)
      w.u16(bp.defaultOffset)
      w.u32(slotCursor)
      w.u8(bp.slots.length)
      w.u8(0).u8(0).u8(0)
      slotCursor += bp.slots.length
    }
    for (const bp of blockPlans) for (const s of bp.slots) { w.u16(s.defId); w.u16(s.stride) }
    // sorted block lookup by name sid
    const lookup = blockPlans.map((bp, i) => ({ sid: SID(bp.name), id: i })).sort((a, b) => a.sid - b.sid)
    for (const l of lookup) { w.u32(l.sid); w.u16(l.id) }
    // state -> block id
    for (const bp of blockPlans) for (let i = 0; i < bp.stateCount; i++) w.u16(bp.blockId)
    sections.set(SEC.BLOCKS, { raw: w.buf(), flags: 0 })
  }

  // BLOCK_ATTRS
  {
    const w = new Writer()
    w.u32(blockAttrRecords.length).u32(totalStates).u32(soundTypes.length).u32(stateRecords.length).u32(stateOverrides.length)
    for (const st of soundTypes) {
      w.u32(SID(st.name)).f32(st.volume).f32(st.pitch)
      w.u32(st.breakSound === null ? 0xffff_ffff : SID(st.breakSound))
      w.u32(st.stepSound === null ? 0xffff_ffff : SID(st.stepSound))
      w.u32(st.placeSound === null ? 0xffff_ffff : SID(st.placeSound))
      w.u32(st.hitSound === null ? 0xffff_ffff : SID(st.hitSound))
      w.u32(st.fallSound === null ? 0xffff_ffff : SID(st.fallSound))
    }
    for (const b of blockAttrRecords) {
      w.f32(b.hardness).f32(b.resistance).f32(b.slipperiness).f32(b.velocity).f32(b.jump).f32(b.bounce).f32(b.fallRed)
      w.u32(b.lootTable === null ? 0xffff_ffff : SID(b.lootTable))
      w.u16(b.itemId).u8(b.mapColor).u8(b.piston)
      w.u16(b.blockFlags).u16(b.beType)
      w.u32(SID(b.instrument))
      w.i32(b.expMin).i32(b.expMax).u8(b.expType)
      w.u8(b.spread).u8(b.burn).u8(b.flags8)
      w.u8(b.shapeOffsetType).u8(b.setType).u8(b.woodType).u8(b.sound)
      w.f32(b.shapeMaxH).f32(b.shapeMaxV)
    }
    for (const r of stateRecords) w.bytes(r)
    for (const [sid, color, sound] of stateOverrides) w.u16(sid).u8(color).u8(sound)
    for (const id of stateRefs) w.u16(id)
    sections.set(SEC.BLOCK_ATTRS, { raw: w.buf(), flags: 0 })
  }

  // SHAPES
  {
    const w = new Writer()
    w.u32(shapeBoxes.length)
    let indexTotal = 0
    for (const l of shapeLists) indexTotal += l.length
    w.u32(shapeLists.length).u32(indexTotal).u32(shapeLines.length)
    let cursor = 0
    for (const l of shapeLists) {
      w.u32(cursor).u16(l.length).u16(0)
      cursor += l.length
    }
    for (const b of shapeBoxes) for (const v of b) w.f32(v)
    for (const l of shapeLists) for (const i of l) w.u16(i)
    let lineAt = 0
    for (const [id, axes] of shapeLines) {
      w.u16(id).u16(lineAt)
      for (const a of axes) w.u8(a.length)
      w.u8(0)
      lineAt += axes.flat().length
    }
    for (const [, axes] of shapeLines) for (const c of axes.flat()) w.f64(c)
    sections.set(SEC.SHAPES, { raw: w.buf(), flags: 0 })
  }

  // ITEMS (compressed)
  {
    const w = new Writer()
    w.u32(itemRecords.length).u32(itemBlob.length)
    for (const it of itemRecords) {
      w.u32(SID(it.name)).u32(it.offset).u32(it.length)
      w.u16(it.block).u16(it.wallBlock).u16(it.remainder).u16(it.flags).u32(SID(it.animation)).u32(it.duration)
    }
    w.bytes(itemBlob)
    sections.set(SEC.ITEMS, { raw: w.buf(), flags: SEC_FLAG_ZLIB })
  }

  // TAGS
  {
    const sortedTags = tags.slice().sort((a, b) => a.regIndex - b.regIndex || Buffer.compare(Buffer.from(a.name), Buffer.from(b.name)))
    const w = new Writer()
    let entryTotal = 0
    for (const t of sortedTags) entryTotal += t.ids.length
    w.u32(sortedTags.length).u32(entryTotal)
    let cursor = 0
    for (const t of sortedTags) {
      w.u32(SID(t.name)).u32(cursor).u32(t.ids.length).u16(t.regIndex).u16(0)
      cursor += t.ids.length
    }
    for (const t of sortedTags) for (const id of t.ids) w.u16(id)
    sections.set(SEC.TAGS, { raw: w.buf(), flags: 0 })
  }

  // content sections
  function encodeContent(recs, withType) {
    const w = new Writer()
    let blobLen = 0
    for (const r of recs) blobLen += Buffer.byteLength(r.json, 'utf8')
    w.u32(recs.length).u32(blobLen)
    let cursor = 0
    for (const r of recs) {
      const len = Buffer.byteLength(r.json, 'utf8')
      w.u32(SID(r.name))
      w.u32(withType && r.type !== null ? SID(r.type) : 0xffff_ffff)
      w.u32(cursor).u32(len)
      cursor += len
    }
    for (const r of recs) w.bytes(Buffer.from(r.json, 'utf8'))
    return w.buf()
  }
  sections.set(SEC.RECIPES, { raw: encodeContent(recipeRecords, true), flags: SEC_FLAG_ZLIB })
  sections.set(SEC.LOOT_TABLES, { raw: encodeContent(lootRecords, true), flags: SEC_FLAG_ZLIB })
  sections.set(SEC.ADVANCEMENTS, { raw: encodeContent(advRecords, true), flags: SEC_FLAG_ZLIB })

  // PACKETS
  {
    const sorted = packetRecords.slice().sort((a, b) => a.phase - b.phase || a.dir - b.dir || a.id - b.id)
    const w = new Writer()
    w.u32(sorted.length)
    for (const p of sorted) {
      w.u8(p.phase).u8(p.dir).u16(p.id).u32(SID(p.name))
    }
    sections.set(SEC.PACKETS, { raw: w.buf(), flags: 0 })
  }

  // ENTITIES
  {
    const w = new Writer()
    w.u32(entityRecords.length).u32(entityAttrPairs.length)
    w.u16(poseNames.length).u16(dimRecords.length).u16(attachPoints.length).u16(attrNames.length)
    for (const e of entityRecords) {
      w.u32(SID(e.name))
      w.u16(e.id).u16(e.attrCount)
      w.u8(e.hasBaby).u8(0).u8(0).u8(0)
      w.f32(e.width).f32(e.height).f32(e.eye).f32(e.scale).f32(e.maxHealth)
      w.u32(e.attrOffset)
      w.f32(e.babyW).f32(e.babyH).f32(e.babyEye)
      w.u32(SID(e.category)).u32(e.lootTable === null ? 0xffff_ffff : SID(e.lootTable)).u32(SID(e.immuneTo))
      w.i32(e.updateInterval).u16(e.flags).u8(e.trackingRange).u8(e.dims)
    }
    for (const pr of entityAttrPairs) { w.u8(pr.id).f64(pr.value) }
    for (const e of entityRecords) for (const id of [...e.poses, ...e.babyPoses]) w.u8(id)
    for (const n of poseNames) w.u32(SID(n))
    for (const d of dimRecords) {
      w.f32(d.width).f32(d.height).f32(d.eye).u16(d.fixed).u16(d.at)
      for (const c of d.counts) w.u8(c)
    }
    for (const p of attachPoints) for (const c of p) w.f64(c)
    for (const a of vanilla.attributes) w.f64(a.default).f64(a.min ?? -Infinity).f64(a.max ?? Infinity).u8(a.synced ? 1 : 0)
    sections.set(SEC.ENTITIES, { raw: w.buf(), flags: 0 })
  }

  // TYPES: the small tables of vanilla's own
  {
    const w = new Writer()
    const spawnBytes = Math.ceil(entityNames.length / 8)
    w.u16(vanilla.set_types.length).u16(vanilla.wood_types.length).u16(vanilla.path_types.length)
    w.u16(vanilla.valid_spawns.length).u16(spawnBytes).u16(exactDoubles.size)
    for (const n of vanilla.known_pack) w.u32(SID(n))
    for (const t of vanilla.set_types) {
      w.u32(SID(t.name)).u32(SID(t.sound_set))
      for (const n of t.sounds) w.u32(SID(n))
      w.u32((t.open_by_hand ? 1 : 0) | (t.open_by_wind_charge ? 2 : 0) | (t.button_by_arrows ? 4 : 0) | (t.plate_mobs_only ? 8 : 0))
    }
    for (const t of vanilla.wood_types) {
      w.u32(SID(t.name)).u32(SID(t.sound_set)).u32(SID(t.hanging_sign_sound_set)).u32(SID(t.fence_gate_close)).u32(SID(t.fence_gate_open))
      w.u32(vanilla.set_types.findIndex(x => x.name === t.set_type))
    }
    for (const t of vanilla.path_types) w.u32(SID(t.name)).f32(t.malus)
    for (const [single, double] of [...exactDoubles].sort((a, b) => a[0] - b[0])) w.f32(single).f64(double)
    for (const bits of vanilla.valid_spawns) {
      const b = Buffer.alloc(spawnBytes)
      for (let i = 0; i < bits.length; i++) if (bits[i] === '1') b[i >> 3] |= 1 << (i & 7)
      w.bytes(b)
    }
    sections.set(SEC.TYPES, { raw: w.buf(), flags: 0 })
  }

  // ENVIRONMENT: what vanilla's code says about environment attributes; the data files say the rest
  {
    const { defaults, rain, thunder } = parseExact(vanillaText).environment
    sections.set(SEC.ENVIRONMENT, { raw: Buffer.from(JSON.stringify({ defaults, rain, thunder }), 'utf8'), flags: SEC_FLAG_ZLIB })
  }

  // FILES: JSON files by registry
  {
    const all = fileGroups.flatMap(g => g.files.map(f => ({ sid: SID(f.name), json: Buffer.from(f.json, 'utf8') })))
    const w = new Writer()
    w.u32(fileGroups.length).u32(all.length).u32(all.reduce((n, f) => n + f.json.length, 0))
    let cursor = 0
    for (const g of fileGroups) {
      w.u32(SID(g.name)).u32(cursor).u32(g.files.length)
      cursor += g.files.length
    }
    cursor = 0
    for (const f of all) {
      w.u32(f.sid).u32(cursor).u32(f.json.length)
      cursor += f.json.length
    }
    for (const f of all) w.bytes(f.json)
    sections.set(SEC.FILES, { raw: w.buf(), flags: SEC_FLAG_ZLIB })
  }

  // META
  {
    const w = new Writer()
    w.u32(blockPlans.length)
    w.u32(totalStates)
    w.u32(itemRecords.length)
    w.u32(regs.length)
    w.u32(tags.length)
    w.u32(recipeRecords.length)
    w.u32(lootRecords.length)
    w.u32(advRecords.length)
    w.u32(entityRecords.length)
    w.u32(packetRecords.length)
    w.u32(syncedRegs.length)
    w.u32(shapeBoxes.length)
    w.u32(strings.length)
    w.u32(shapeLists.length)
    w.u32(propDefs.length)
    w.u32(soundTypes.length)
    sections.set(SEC.META, { raw: w.buf(), flags: 0 })
  }

  // ------------------------------------------------------------ assemble file
  const sectionIds = Object.keys(SEC).map(k => SEC[k]).sort((a, b) => a - b)
  if (sectionIds.length !== SEC_COUNT) fail('section count mismatch')
  const tableLen = HEADER_LEN + SEC_COUNT * SECTION_ENTRY_LEN
  const layout = []
  let cursor = tableLen
  for (const id of sectionIds) {
    const s = sections.get(id)
    if (!s) fail(`missing section ${id}`)
    const payload = s.flags & SEC_FLAG_ZLIB ? zlibSection(s.raw) : s.raw
    const aligned = (cursor + 7) & ~7
    layout.push({ id, name: SEC_NAMES[id], offset: aligned, flags: s.flags, data: payload, rawLen: s.raw.length })
    cursor = aligned + payload.length
  }
  const fileSize = cursor
  if (fileSize > 0xffff_ffff) fail('output exceeds 4 GiB')
  const file = Buffer.alloc(fileSize)
  MAGIC.copy(file, 0)
  file.writeUInt16LE(FORMAT_VERSION, 8)
  file.writeUInt16LE(SEC_COUNT, 10)
  file.writeUInt32LE(fileSize, 12)
  file.writeUInt32LE(DATA_VERSION, 16)
  file.writeUInt32LE(PROTOCOL_VERSION, 20)
  file.writeUInt32LE(SID(gameVersion.id), 24)
  file.writeUInt32LE(0, 28)
  file.writeBigUInt64LE(0n, 32)
  let toff = HEADER_LEN
  for (const s of layout) {
    file.writeUInt16LE(s.id, toff)
    file.writeUInt16LE(s.flags, toff + 2)
    file.writeUInt32LE(s.offset, toff + 4)
    file.writeUInt32LE(s.data.length, toff + 8)
    toff += SECTION_ENTRY_LEN
  }
  for (const s of layout) s.data.copy(file, s.offset)
  const checksum = fnv1a64(file.subarray(HEADER_LEN))
  file.writeBigUInt64LE(checksum, 32)

  fs.mkdirSync(path.dirname(args.out), { recursive: true })
  fs.writeFileSync(args.out, file)
  if (args.copy) {
    const dst = path.join(args.consts, 'testdata')
    fs.mkdirSync(dst, { recursive: true })
    fs.writeFileSync(path.join(dst, 'bmc.dat'), file)
  }

  const lang = languageFile(vanilla.language)
  fs.mkdirSync(path.dirname(args.lang), { recursive: true })
  fs.writeFileSync(args.lang, lang)
  if (args.dump) {
    writeVanillaDump(args.dump, vanilla)
    // Straight from the files, by a way of its own: registry, name, and the JSON without its blanks.
    const rows = FILE_REGISTRIES.flatMap(dir => fs.globSync(`**/*.json`, { cwd: path.join(dataBase, dir) }).map(f =>
      `minecraft:${dir}\tminecraft:${f.slice(0, -5)}\t${withoutBlanks(fs.readFileSync(path.join(dataBase, dir, f), 'utf8'))}\n`))
    fs.writeFileSync(path.join(path.dirname(args.dump), 'files.tsv'), rows.join(''))
    fs.writeFileSync(path.join(path.dirname(args.dump), 'en_us.dat'), lang)
  }

  // ------------------------------------------------------------ generated constants
  fs.mkdirSync(args.consts, { recursive: true })
  const commonNames = [...new Set(COMMON_BLOCKS)]
  const idsLines = []
  idsLines.push('// GENERATED by tools/datagen/gen.mjs -- do not edit.')
  idsLines.push('namespace mcdata')
  idsLines.push('')
  idsLines.push(`pub const FORMAT_VERSION: u16 = ${FORMAT_VERSION}`)
  idsLines.push(`pub const DATA_VERSION: u32 = ${DATA_VERSION}`)
  idsLines.push(`pub const PROTOCOL_VERSION: u32 = ${PROTOCOL_VERSION}`)
  idsLines.push('')
  idsLines.push('')
  for (const short of commonNames) {
    const full = 'minecraft:' + short
    const e = blockReg.entries.find(x => x.name === full)
    if (!e) fail(`common block missing: ${full}`)
    idsLines.push(`pub const BLOCK_${short.toUpperCase()}: u32 = ${e.id}`)
  }
  idsLines.push('')
  fs.writeFileSync(path.join(args.consts, 'ids.blood'), idsLines.join('\n'))

  const pktLines = []
  pktLines.push('// GENERATED by tools/datagen/gen.mjs -- do not edit.')
  pktLines.push('namespace mcdata')
  pktLines.push('')
  pktLines.push('pub const PHASE_HANDSHAKE: u8 = 0')
  pktLines.push('pub const PHASE_STATUS: u8 = 1')
  pktLines.push('pub const PHASE_LOGIN: u8 = 2')
  pktLines.push('pub const PHASE_CONFIGURATION: u8 = 3')
  pktLines.push('pub const PHASE_PLAY: u8 = 4')
  pktLines.push('pub const DIR_SERVERBOUND: u8 = 0')
  pktLines.push('pub const DIR_CLIENTBOUND: u8 = 1')
  pktLines.push('')
  for (const c of packetConsts) pktLines.push(`pub const ${c.cname}: u32 = ${c.id}`)
  pktLines.push('')
  fs.writeFileSync(path.join(args.consts, 'packets.blood'), pktLines.join('\n'))

  // ------------------------------------------------------------ report
  console.log(`wrote ${args.lang} (${lang.length} bytes, ${Object.keys(vanilla.language).length} texts, ${lang.readUInt32LE(32)} bytes unpacked)`)
  console.log(`wrote ${args.out} (${fileSize} bytes, ${strings.length} strings, checksum 0x${checksum.toString(16)})`)
  for (const s of layout) console.log(`  ${String(s.id).padStart(2)} ${s.name.padEnd(14)} offset ${String(s.offset).padStart(8)} len ${String(s.data.length).padStart(9)} raw ${String(s.rawLen).padStart(9)}${s.flags ? ' zlib' : ''}`)
  console.log(`constants: ${path.join(args.consts, 'ids.blood')} (${idsLines.length} lines), ${path.join(args.consts, 'packets.blood')} (${pktLines.length} lines)`)
  console.log(`counts: blocks=${blockPlans.length} states=${totalStates} prop_defs=${propDefs.length} shape_lists=${shapeLists.length} boxes=${shapeBoxes.length} items=${itemRecords.length} registries=${regs.length} (static=${regs.filter(r=>r.kind===0).length}, synced=${syncedRegs.length}, world=${regs.filter(r=>r.kind===2).length}) tags=${tags.length} recipes=${recipeRecords.length} loot=${lootRecords.length} advancements=${advRecords.length} entities=${entityRecords.length} packets=${packetRecords.length}`)
  console.log(`states share ${stateRecords.length} records, ${stateOverrides.length} have their own map colour or sound; entity sizes ${dimRecords.length}`)
}

// The English texts, sorted by the UTF-8 bytes of their keys; pkg/mcdata/language.blood says how the file is laid out.
function languageFile(language) {
  const rows = Object.entries(language).map(([k, v]) => [Buffer.from(k, 'utf8'), Buffer.from(v, 'utf8')])
  rows.sort((a, b) => Buffer.compare(a[0], b[0]))
  const body = new Writer()
  for (const [k, v] of rows) {
    if (k.length === 0 || k.includes(0) || v.includes(0)) fail(`a translation holds a NUL: ${k}`)
    body.bytes(k).u8(0).bytes(v).u8(0)
  }
  const packed = zlibSection(body.buf())
  return new Writer().bytes(Buffer.from('BMCLANG\0', 'ascii')).u32(1).u32(5141).u32(rows.length).u32(0)
    .u64(fnv1a64(packed)).bytes(packed).buf()
}

// Vanilla's answers as one line a thing, for the package's own tests: `KIND field field ...`, tab
// separated, with shapes written out as their boxes. It says nothing about bmc.dat's layout.
function writeVanillaDump(file, v) {
  const out = []
  const col = Object.fromEntries(v.state_columns.map((n, i) => [n, i]))
  v.shapes.forEach((s, i) => out.push(['shape', i, s.length / 6, ...s].join('\t')))
  for (const [i, axes] of Object.entries(v.shape_lines)) out.push(['lines', i, ...axes.map(a => a.join(','))].join('\t'))
  v.valid_spawns.forEach((s, i) => out.push(['spawn', i, s].join('\t')))
  for (const b of v.blocks) {
    out.push(['block', b.name, b.friction, b.speed_factor, b.jump_factor, b.bounce_restitution, b.fall_distance_reduction, b.explosion_resistance,
      b.destroy_time, b.dynamic_shape, b.item, b.loot_table ?? '-', b.offset, b.max_horizontal_offset, b.max_vertical_offset, b.ignite_odds, b.burn_odds,
      b.set_type ?? '-', b.wood_type ?? '-', b.block_entity_type].join('\t'))
  }
  for (const s of v.states) out.push(['state', ...s.map((x, i) => i === col.sound_set && x === '' ? '-' : x)].join('\t'))
  for (const i of v.items) {
    out.push(['item', i.name, i.crafting_remainder?.id ?? '-', i.block ?? -1, i.wall_block ?? -1, i.fits_in_containers, i.use_on_release, i.use_animation, i.use_duration].join('\t'))
  }
  const dims = (d) => [d[0], d[1], d[2], d[3], ...d.slice(4).map(l => l.join(',') || '-')]
  for (const e of v.entities) {
    out.push(['entity', e.name, e.category, e.serialize, e.summon, e.fire_immune, e.spawn_far_from_player, e.allowed_in_peaceful, e.track_deltas, e.op_only_nbt,
      e.living, e.tracking_range, e.update_interval, e.spawn_dimensions_scale, e.immune_to, e.loot_table ?? '-', e.attributes ? Object.keys(e.attributes).length : -1,
      ...dims(e.dimensions)].join('\t'))
    for (const [n, x] of Object.entries(e.attributes ?? {})) out.push(['attribute', e.name, n, x].join('\t'))
    for (const set of ['poses', 'baby_poses']) for (const [n, d] of Object.entries(e[set] ?? {})) out.push([set, e.name, n, ...dims(d)].join('\t'))
  }
  for (const a of v.attributes) out.push(['attribute_type', a.name, a.default, a.min, a.max, a.synced].join('\t'))
  for (const t of v.set_types) out.push(['set_type', t.name, t.open_by_hand, t.open_by_wind_charge, t.button_by_arrows, t.plate_mobs_only, t.sound_set, ...t.sounds].join('\t'))
  for (const t of v.wood_types) out.push(['wood_type', t.name, t.set_type, t.sound_set, t.hanging_sign_sound_set, t.fence_gate_close, t.fence_gate_open].join('\t'))
  for (const t of v.path_types) out.push(['path_type', t.name, t.malus].join('\t'))
  for (const [unit, value] of v.digits) out.push(['digit', unit, value].join('\t'))
  for (const [text, n] of Object.entries(v.int_values)) out.push(['int', Buffer.from(text, 'utf8').toString('hex') || '-', n].join('\t'))
  fs.mkdirSync(path.dirname(file), { recursive: true })
  fs.writeFileSync(file, out.join('\n') + '\n')
  const plain = t => t.replaceAll('\\', '\\\\').replaceAll('\n', '\\n').replaceAll('\t', '\\t').replaceAll('\r', '\\r')
  fs.writeFileSync(path.join(path.dirname(file), 'en_us.tsv'), Object.entries(v.language).map(([k, t]) => `${plain(k)}\t${plain(t)}\n`).join(''))
}

main()
