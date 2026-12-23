#!/usr/bin/env node
// Regenerates expected-26.4.1.json from the vanilla 26.4.1 data reports and data files in
// /tmp/mc-ref-26/generated. Only the vanilla reports are authoritative for bmc; nothing here is
// hand-written except the list of synchronized registries, which is vanilla's
// RegistryDataLoader.SYNCHRONIZED_REGISTRIES order (also in Calcite's protocol docs).
import fs from 'fs'
import path from 'path'

const genRoot = process.env.MC_REF_GEN || '/tmp/mc-ref-26/generated'
const outPath = path.join(path.dirname(new URL(import.meta.url).pathname), 'expected-26.4.1.json')

const syncedOrder = [
  'worldgen/biome', 'chat_type', 'trim_pattern', 'trim_material', 'wolf_variant', 'wolf_sound_variant',
  'pig_variant', 'pig_sound_variant', 'frog_variant', 'cat_variant', 'cat_sound_variant', 'cow_variant',
  'cow_sound_variant', 'chicken_variant', 'chicken_sound_variant', 'zombie_nautilus_variant', 'painting_variant',
  'sulfur_cube_archetype', 'dimension_type', 'damage_type', 'banner_pattern', 'enchantment', 'jukebox_song',
  'instrument', 'test_environment', 'test_instance', 'dialog', 'world_clock', 'timeline',
  'decorated_pot_pattern', 'block_transformer', 'worldgen/block_state_provider', 'block_sound_set',
  'dispense_behavior'
]

const registriesReport = JSON.parse(fs.readFileSync(path.join(genRoot, 'reports/registries.json'), 'utf8'))
const idMaps = new Map()
const registries = {}

// Built-in registries, by their protocol IDs from registries.json.
for (const [reg, info] of Object.entries(registriesReport)) {
  if (info.protocol_id === undefined) continue
  const entries = Object.entries(info.entries)
    .sort((a, b) => a[1].protocol_id - b[1].protocol_id)
  for (let i = 0; i < entries.length; i++) {
    if (entries[i][1].protocol_id !== i) throw new Error(`${reg}: protocol ids not dense at ${i}`)
  }
  const keys = entries.map(([k]) => k)
  registries[reg] = keys
  idMaps.set(reg, new Map(keys.map((k, i) => [k, i])))
}

// Synchronized registries, by resource location order of their data files.
for (const name of syncedOrder) {
  const reg = 'minecraft:' + name
  const dir = path.join(genRoot, 'data/minecraft', name)
  if (!fs.existsSync(dir)) throw new Error(`missing synced registry data dir ${dir}`)
  const keys = fs.readdirSync(dir)
    .filter(f => f.endsWith('.json'))
    .sort()
    .map(f => 'minecraft:' + f.slice(0, -5))
  if (keys.length === 0) throw new Error(`synced registry ${name} is empty`)
  registries[reg] = keys
  idMaps.set(reg, new Map(keys.map((k, i) => [k, i])))
}

// Tags the client receives: every tag file whose longest path prefix is a client registry.
const clientRegs = new Set(idMaps.keys())
const rawTags = new Map()
function loadTagDir (dir, rel) {
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name)
    const r = rel ? rel + '/' + e.name : e.name
    if (e.isDirectory()) { loadTagDir(p, r); continue }
    if (!e.name.endsWith('.json')) continue
    const parts = r.slice(0, -5).split('/')
    let hit = null
    for (let n = parts.length - 1; n >= 1; n--) {
      const reg = 'minecraft:' + parts.slice(0, n).join('/')
      if (clientRegs.has(reg)) { hit = [reg, 'minecraft:' + parts.slice(n).join('/')]; break }
    }
    if (!hit) continue
    const [reg, tag] = hit
    const json = JSON.parse(fs.readFileSync(p, 'utf8'))
    if (!rawTags.has(reg)) rawTags.set(reg, new Map())
    rawTags.get(reg).set(tag, json.values)
  }
}
loadTagDir(path.join(genRoot, 'data/minecraft/tags'), '')

function entryName (v) {
  if (typeof v === 'string') return v.includes(':') ? v : 'minecraft:' + v
  if (v && typeof v === 'object' && typeof v.id === 'string') return v.id.includes(':') ? v.id : 'minecraft:' + v.id
  throw new Error('unexpected tag value ' + JSON.stringify(v))
}
function resolveTag (reg, tag, stack = []) {
  const vals = rawTags.get(reg)?.get(tag)
  if (!vals) throw new Error(`missing referenced tag ${tag} in ${reg}`)
  if (stack.includes(tag)) throw new Error(`tag cycle ${[...stack, tag].join(' -> ')}`)
  const ids = new Set()
  const map = idMaps.get(reg)
  for (const v of vals) {
    const name = entryName(v)
    if (name.startsWith('#')) {
      const ref = name.slice(1).includes(':') ? name.slice(1) : 'minecraft:' + name.slice(1)
      for (const id of resolveTag(reg, ref, [...stack, tag])) ids.add(id)
    } else {
      if (!map || !map.has(name)) throw new Error(`tag ${reg}/${tag}: unknown entry ${name}`)
      ids.add(map.get(name))
    }
  }
  return [...ids].sort((a, b) => a - b)
}

const tags = {}
for (const [reg, map] of [...rawTags.entries()].sort(([a], [b]) => a.localeCompare(b))) {
  tags[reg] = {}
  for (const tag of [...map.keys()].sort()) tags[reg][tag] = resolveTag(reg, tag)
}

const manifest = {
  minecraft_version: '26.4.1',
  protocol: 779,
  data_version: 5141,
  source: '/tmp/mc-ref-26/generated (vanilla 26.4.1 reports and data)',
  synced_registries: syncedOrder.map(n => 'minecraft:' + n),
  registries,
  tags
}
fs.writeFileSync(outPath, JSON.stringify(manifest))
let entries = 0
for (const v of Object.values(registries)) entries += v.length
let tagCount = 0
for (const v of Object.values(tags)) tagCount += Object.keys(v).length
console.log(`wrote ${outPath}: ${Object.keys(registries).length} registries (${entries} entries), ${Object.keys(tags).length} tag types (${tagCount} tags)`)
