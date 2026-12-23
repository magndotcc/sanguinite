import fs from 'node:fs'
import { createHash } from 'node:crypto'
const GOLD = process.env.BMC_GOLDENS
if (!GOLD) {
  console.log('mcdata goldens: BMC_GOLDENS unset; skipping golden verification')
  process.exit(0)
}
const DATA = process.argv[2] ?? new URL('../../build/bmc.dat', import.meta.url).pathname
const file = fs.readFileSync(DATA)
const u16 = (b, o) => b.readUInt16LE(o)
const u32 = (b, o) => b.readUInt32LE(o)
const offs = new Array(16).fill(0), lens = new Array(16).fill(0)
const sectionCount = u16(file, 10)
let toff = 40
for (let i = 0; i < sectionCount; i++) {
  const id = u16(file, toff), off = u32(file, toff + 4), len = u32(file, toff + 8)
  offs[id] = off; lens[id] = len; toff += 12
}
const sec = (id) => file.subarray(offs[id], offs[id] + lens[id])
const strSec = sec(1)
const strCount = u32(strSec, 0)
const strOff = 8
const strBytesOff = 8 + (strCount + 1) * 4
const strBytes = strSec.subarray(strBytesOff)
function string(sid) {
  if (sid >= strCount) return ''
  const a = u32(strSec, strOff + sid * 4), b = u32(strSec, strOff + (sid + 1) * 4)
  return strBytes.subarray(a, b).toString('utf8')
}
const ITEM_RECORD = 28
const meta = sec(2)
const M = (i) => u32(meta, i * 4)
const blockCount = M(0), stateCount = M(1), registryCount = M(3), tagCount = M(4), syncedCount = M(10), propDefCount = M(14)
// blocks
const blkSec = sec(5)
const blocksRecords = 12, blocksSlots = 12 + blockCount * 20
const blocksLookup = blocksSlots + u32(blkSec, 8) * 4
const blocksStateBlock = blocksLookup + blockCount * 6
function blockRecord(b) { return blocksRecords + b * 20 }
function blockName(b) { return string(u32(blkSec, blockRecord(b))) }
function blockMin(b) { return u32(blkSec, blockRecord(b) + 4) }
function blockCountStates(b) { return u16(blkSec, blockRecord(b) + 8) }
function blockDefault(b) { return blockMin(b) + u16(blkSec, blockRecord(b) + 10) }
function blockPropCount(b) { return blkSec[blockRecord(b) + 16] }
function blockPropOff(b) { return u32(blkSec, blockRecord(b) + 12) }
function stateBlock(s) { return u16(blkSec, blocksStateBlock + s * 2) }
const propsSec = sec(6)
const propDefsOff = 8, propValsOff = 8 + propDefCount * 12
function propDef(def) { return { name: string(u32(propsSec, propDefsOff + def * 12)), voff: u32(propsSec, propDefsOff + def * 12 + 4), vcount: u16(propsSec, propDefsOff + def * 12 + 8) } }
function propSlot(b, p) {
  const o = blocksSlots + (blockPropOff(b) + p) * 4
  return { def: u16(blkSec, o), stride: u16(blkSec, o + 2) }
}
function propName(b, p) { return propDef(propSlot(b, p).def).name }
function propValues(b, p) { const d = propDef(propSlot(b, p).def); const a = []; for (let i = 0; i < d.vcount; i++) a.push(string(u32(propsSec, propValsOff + (d.voff + i) * 4))); return a }
function statePropIndex(state, p) {
  const b = stateBlock(state); const slot = propSlot(b, p); const def = propDef(slot.def)
  const ordinal = state - blockMin(b)
  return Math.floor(ordinal / slot.stride) % def.vcount
}
function commandText(state) {
  const b = stateBlock(state)
  const pc = blockPropCount(b)
  if (pc === 0) return blockName(b)
  const order = []
  for (let p = 0; p < pc; p++) order.push(p)
  order.sort((x, y) => Buffer.compare(Buffer.from(propName(b, x)), Buffer.from(propName(b, y))))
  return blockName(b) + '[' + order.map(p => `${propName(b, p)}=${propValues(b, p)[statePropIndex(state, p)]}`).join(',') + ']'
}
function parseJsonFile(path) { return fs.readFileSync(path, 'utf8').trim().split('\n').filter(l => l).map(l => JSON.parse(l)) }
// block_state golden
let bsCovered = 0, bsTotal = 0, bsBad = 0
for (const o of parseJsonFile(`${GOLD}/block_state.jsonl`)) {
  bsTotal++
  const op = o.input.op
  if (op === 'blocks') {
    const from = o.input.from, count = o.input.count
    const g = o.output.blocks
    if (!Array.isArray(g) || g.length !== count) { bsBad++; console.log('bs bad len', o.id); continue }
    let ok = true
    for (let k = 0; k < count; k++) {
      const id = from + k
      const gi = g[k]
      if (id < 0 || id >= blockCount) { if (gi !== null) { ok = false; console.log('bs expected null', o.id, id, gi); break } continue }
      if (gi === null) { ok = false; console.log('bs unexpected null', o.id, id); break }
      const exp = {
        name: blockName(id), first_state: blockMin(id), state_count: blockCountStates(id), default_state: blockDefault(id),
        properties: Array.from({ length: blockPropCount(id) }, (_, p) => ({ name: propName(id, p), values: propValues(id, p) }))
          .sort((a, b) => Buffer.compare(Buffer.from(a.name), Buffer.from(b.name))),
      }
      if (JSON.stringify(gi) !== JSON.stringify(exp)) { ok = false; console.log('bs diff', o.id, id, JSON.stringify(gi).slice(0, 400), JSON.stringify(exp).slice(0, 400)); break }
    }
    if (!ok) bsBad++; else bsCovered++
  } else if (op === 'by_id') {
    const from = o.input.from, count = o.input.count
    const out = o.output
    let ok = true
    if (!Array.isArray(out.states) || out.states.length !== count) { ok = false }
    const expectedDefaults = []
    if (ok) for (let k = 0; k < count; k++) {
      const id = from + k
      if (id < 0 || id >= stateCount) { if (out.states[k] !== null) { ok = false; console.log('byid null diff', o.id, id, out.states[k]); break } continue }
      const text = commandText(id)
      if (out.states[k] !== text) { ok = false; console.log('byid state diff', o.id, id, out.states[k], text); break }
      const b = stateBlock(id)
      if (id === blockDefault(b)) expectedDefaults.push(id)
    }
    if (ok && JSON.stringify(out.defaults) !== JSON.stringify(expectedDefaults)) { ok = false; console.log('byid defaults diff', o.id) }
    if (ok && (!Array.isArray(out.round_trip_mismatches) || out.round_trip_mismatches.length !== 0)) { ok = false; console.log('byid mismatches', o.id) }
    if (!ok) bsBad++; else bsCovered++
  }
}
console.log(`block_state goldens: ${bsCovered}/${bsTotal} covered+passed (${bsBad} bad); parse/nbt cases not covered by mcdata`)
// registries
const regSec = sec(3)
const regEntries = 8 + registryCount * 22
const regSorted = regEntries + u32(regSec, 4) * 6
function regRecord(id) { return 8 + id * 22 }
function regName(id) { return string(u32(regSec, regRecord(id))) }
function regEntryStart(id) { return u32(regSec, regRecord(id) + 4) }
function regEntryCount(id) { return u16(regSec, regRecord(id) + 12) }
function regEntryName(id, e) { return string(u32(regSec, regEntries + (regEntryStart(id) + e) * 6)) }
function regIdByName(name) { for (let i = 0; i < registryCount; i++) if (regName(i) === name) return i; return -1 }
function regEntryByName(reg, name) {
  const c = regEntryCount(reg), st = regEntryStart(reg)
  for (let i = 0; i < c; i++) if (regEntryName(reg, i) === name) return i
  return -1
}
const tagsSec = sec(10)
const tagsEntries = 8 + tagCount * 16
function tagRecord(i) { return { sid: u32(tagsSec, 8 + i * 16), off: u32(tagsSec, 8 + i * 16 + 4), count: u32(tagsSec, 8 + i * 16 + 8), reg: u16(tagsSec, 8 + i * 16 + 12) } }
function tagsOfReg(reg) {
  const out = []
  for (let i = 0; i < tagCount; i++) { const t = tagRecord(i); if (t.reg === reg) { const vals = []; for (let j = 0; j < t.count; j++) vals.push(u16(tagsSec, tagsEntries + (t.off + j) * 2)); out.push([string(t.sid), vals]) } }
  return out
}
const syncSec = sec(4)
const syncRegs = 12, syncEntries = 12 + syncedCount * 12, syncBlob = syncEntries + u32(syncSec, 4) * 12
function syncRegRecord(i) { return { sid: u32(syncSec, syncRegs + i * 12), start: u32(syncSec, syncRegs + i * 12 + 4), count: u32(syncSec, syncRegs + i * 12 + 8) } }
function syncEntry(i, k) { const r = syncRegRecord(i); const o = syncEntries + (r.start + k) * 12; const off = u32(syncSec, o + 4), len = u32(syncSec, o + 8); return { name: string(u32(syncSec, o)), nbt: syncSec.subarray(syncBlob + off, syncBlob + off + len) } }
function canonicalNbt(buf) {
  function parse(buf, pos, type) {
    switch (type) {
      case 1: return { node: { type, raw: buf.subarray(pos, pos + 1) }, pos: pos + 1 }
      case 2: return { node: { type, raw: buf.subarray(pos, pos + 2) }, pos: pos + 2 }
      case 3: return { node: { type, raw: buf.subarray(pos, pos + 4) }, pos: pos + 4 }
      case 4: return { node: { type, raw: buf.subarray(pos, pos + 8) }, pos: pos + 8 }
      case 5: return { node: { type, raw: buf.subarray(pos, pos + 4) }, pos: pos + 4 }
      case 6: return { node: { type, raw: buf.subarray(pos, pos + 8) }, pos: pos + 8 }
      case 7: { const n = buf.readInt32BE(pos); return { node: { type, raw: buf.subarray(pos, pos + 4 + n) }, pos: pos + 4 + n } }
      case 11: { const n = buf.readInt32BE(pos); return { node: { type, raw: buf.subarray(pos, pos + 4 + n * 4) }, pos: pos + 4 + n * 4 } }
      case 12: { const n = buf.readInt32BE(pos); return { node: { type, raw: buf.subarray(pos, pos + 4 + n * 8) }, pos: pos + 4 + n * 8 } }
      case 8: { const n = buf.readUInt16BE(pos); return { node: { type, raw: buf.subarray(pos, pos + 2 + n) }, pos: pos + 2 + n } }
      case 9: { const et = buf[pos], n = buf.readInt32BE(pos + 1); let p = pos + 5; const elems = []; for (let i = 0; i < n; i++) { const r = parse(buf, p, et); elems.push(r.node); p = r.pos } return { node: { type, et, elems }, pos: p } }
      case 10: { let p = pos; const entries = []; for (;;) { const t = buf[p]; p++; if (t === 0) break; const kl = buf.readUInt16BE(p); p += 2; const key = buf.subarray(p, p + kl); p += kl; const r = parse(buf, p, t); entries.push([key, r.node]); p = r.pos } return { node: { type, entries }, pos: p } }
    }
    throw new Error('bad NBT type ' + type)
  }
  function write(node, out) {
    if (node.type === 10) { for (const [k, c] of node.entries.slice().sort((a, b) => Buffer.compare(a[0], b[0]))) { out.push(Buffer.from([c.type])); const l = Buffer.alloc(2); l.writeUInt16BE(k.length); out.push(l, k); write(c, out) } out.push(Buffer.from([0])) }
    else if (node.type === 9) { const h = Buffer.alloc(5); h[0] = node.et; h.writeInt32BE(node.elems.length, 1); out.push(h); for (const el of node.elems) write(el, out) }
    else out.push(node.raw)
  }
  const r = parse(buf, 1, buf[0]); const out = [Buffer.from([buf[0]])]; write(r.node, out); return Buffer.concat(out)
}
let rgCovered = 0, rgTotal = 0, rgBad = 0, rgUncovered = []
const UNORDERED = new Set(['minecraft:worldgen/biome', 'minecraft:dimension_type', 'minecraft:timeline'])
for (const o of parseJsonFile(`${GOLD}/registries.jsonl`)) {
  rgTotal++
  const op = o.input.op
  if (op === 'known_packs') { rgUncovered.push(o.id); continue }
  let ok = true
  if (op === 'synced') {
    const out = o.output.registries
    if (out.length !== syncedCount) ok = false
    for (let i = 0; ok && i < syncedCount; i++) {
      const r = syncRegRecord(i)
      if (out[i].name !== string(r.sid)) { ok = false; console.log('synced name diff', i, out[i].name, string(r.sid)); break }
      if (out[i].entries.length !== r.count) { ok = false; console.log('synced count diff', i); break }
      for (let k = 0; k < r.count; k++) {
        const a = out[i].entries[k], b = [syncEntry(i, k).name, false]
        if (a[0] !== b[0] || a[1] !== b[1]) { ok = false; console.log('synced entry diff', i, k, a, b); break }
      }
    }
  } else if (op === 'tags') {
    const regName = o.input.registry
    const reg = regIdByName(regName)
    if (reg < 0) { console.log('missing reg', regName); ok = false }
    else {
      const ours = tagsOfReg(reg)
      if (JSON.stringify(ours) !== JSON.stringify(o.output.tags)) { ok = false; console.log('tags diff', o.id, 'lens', ours.length, o.output.tags.length); for (let i = 0; i < Math.min(ours.length, o.output.tags.length); i++) if (JSON.stringify(ours[i]) !== JSON.stringify(o.output.tags[i])) { console.log(' first diff', i, JSON.stringify(ours[i]).slice(0, 200), JSON.stringify(o.output.tags[i]).slice(0, 200)); break } }
    }
  } else if (op === 'contents') {
    const regName = o.input.registry
    let idx = -1
    for (let i = 0; i < syncedCount; i++) if (string(syncRegRecord(i).sid) === regName) idx = i
    if (idx < 0) { console.log('missing synced reg', regName); ok = false }
    else {
      const r = syncRegRecord(idx)
      const parts = []; const c = Buffer.alloc(4); c.writeUInt32BE(r.count, 0); parts.push(c)
      for (let k = 0; k < r.count; k++) {
        const e = syncEntry(idx, k); const nb = Buffer.from(e.name, 'utf8'); const l = Buffer.alloc(4); l.writeUInt32BE(nb.length, 0); parts.push(l, nb, e.nbt)
      }
      const ours = Buffer.concat(parts)
      const golden = Buffer.from(o.out[0], 'hex')
      let cmpA = ours, cmpB = golden
      if (UNORDERED.has(regName)) {
        // canonicalize both entries' NBT; compare blob after replacing each entry's NBT with canonical
        const canonBlob = (blob) => {
          let p = 4; const out = [blob.subarray(0, 4)]; const cnt = blob.readUInt32BE(0)
          for (let k = 0; k < cnt; k++) { const n = blob.readUInt32BE(p); out.push(blob.subarray(p, p + 4 + n)); p += 4 + n; const r2 = parseFrom(blob, p); out.push(canonicalNbt(blob.subarray(p, r2))); p = r2 }
          return Buffer.concat(out)
        }
        cmpA = ours; cmpB = canonBlob(golden)
        if (!cmpA.equals(cmpB)) { ok = false; console.log('contents unordered blob diff', o.id) }
      } else if (!cmpA.equals(cmpB)) { ok = false; console.log('contents blob diff', o.id, cmpA.length, cmpB.length) }
      if (ok && JSON.stringify(o.output) !== '{}') { ok = false; console.log('contents output not {}', o.id) }
    }
  }
  if (!ok) rgBad++; else rgCovered++
}
function parseFrom(buf, pos) {
  const t = buf[pos]
  function skip(ptype, p) {
    switch (ptype) {
      case 1: return p + 1; case 2: return p + 2; case 3: return p + 4; case 4: return p + 8; case 5: return p + 4; case 6: return p + 8
      case 7: { const n = buf.readInt32BE(p); return p + 4 + n }
      case 11: { const n = buf.readInt32BE(p); return p + 4 + n * 4 }
      case 12: { const n = buf.readInt32BE(p); return p + 4 + n * 8 }
      case 8: { const n = buf.readUInt16BE(p); return p + 2 + n }
      case 9: { const et = buf[p], n = buf.readInt32BE(p + 1); let q = p + 5; for (let i = 0; i < n; i++) q = skip(et, q); return q }
      case 10: { let q = p; for (;;) { const t2 = buf[q]; q++; if (t2 === 0) break; const n = buf.readUInt16BE(q); q += 2 + n; q = skip(t2, q) } return q }
    }
    throw new Error('bad')
  }
  return skip(t, pos + 1)
}
console.log(`registries goldens: ${rgCovered}/${rgTotal} passed, ${rgBad} bad, uncovered: ${rgUncovered.join(',')}`)

// items probe: recorded answers test ItemStack codecs (mcslot); cross-check golden inputs'
// item and component ids against mcdata's tables.
{
  const regSec = sec(3)
  const regEntriesOff = 8 + registryCount * 22
  const regRecord = (id) => 8 + id * 22
  const regNameOf = (id) => string(u32(regSec, regRecord(id)))
  const regCount = (id) => u16(regSec, regRecord(id) + 12)
  const regEntryStart = (id) => u32(regSec, regRecord(id) + 4)
  const regEntryName = (id, e) => string(u32(regSec, regEntriesOff + (regEntryStart(id) + e) * 6))
  const remap = (name) => { for (let i = 0; i < registryCount; i++) if (regNameOf(i) === name) return i; return -1 }
  const itemReg = remap('minecraft:item'), compReg = remap('minecraft:data_component_type')
  const hasEntry = (reg, name) => {
    if (reg < 0) return false
    for (let i = 0; i < regCount(reg); i++) if (regEntryName(reg, i) === name) return true
    return false
  }
  const itemsLines = parseJsonFile(`${GOLD}/items.jsonl`)
  let jsonChecked = 0, inputBad = 0
  for (const o of itemsLines) {
    if (o.input?.from !== 'json') continue
    let v
    try { v = JSON.parse(o.input.value) } catch { continue }
    if (!v || typeof v !== 'object' || Array.isArray(v)) continue
    const hasError = !!(o.output && o.output.error)
    if (typeof v.id === 'string') {
      const full = v.id.includes(':') ? v.id : 'minecraft:' + v.id
      if (!hasEntry(itemReg, full) && !hasError) { inputBad++; console.log('items golden unknown id without error:', o.id, full) }
    }
    if (v.components && typeof v.components === 'object' && !Array.isArray(v.components)) {
      for (const k of Object.keys(v.components)) {
        const kk = k.startsWith('!') ? k.slice(1) : k
        const full = kk.includes(':') ? kk : 'minecraft:' + kk
        if (!hasEntry(compReg, full) && !hasError) { inputBad++; console.log('items golden unknown component without error:', o.id, full) }
      }
    }
    if (o.id === 'defaults-same' && v.id === 'minecraft:paper' && v.components) {
      const paperId = (() => { for (let i = 0; i < regCount(itemReg); i++) if (regEntryName(itemReg, i) === 'minecraft:paper') return i; return -1 })()
      // items section: compressed; decode via zlib for the defaults check
      const zlib = await import('node:zlib')
      const itemSec = sec(9)
      const rawLen = u32(itemSec, 0)
      const raw = zlib.inflateSync(itemSec.subarray(4))
      if (raw.length !== rawLen) { inputBad++; console.log('items section raw length mismatch') }
      let js = null
      if (paperId >= 0) {
        const at = 8 + paperId * ITEM_RECORD
        const off = u32(raw, at + 4), len = u32(raw, at + 8)
        const blobStart = 8 + M(2) * ITEM_RECORD
        js = JSON.parse(raw.subarray(blobStart + off, blobStart + off + len).toString('utf8'))
      }
      if (!js) { inputBad++; console.log('paper default components missing') }
      else {
        const eq = (a, b) => JSON.stringify(a) === JSON.stringify(b)
        for (const [k, val] of Object.entries(v.components)) {
          const full = k.includes(':') ? k : 'minecraft:' + k
          if (!(full in js) || !eq(js[full], val)) { inputBad++; console.log('paper default component differs from golden defaults-same:', full) }
        }
      }
    }
    jsonChecked++
  }
  console.log(`items goldens: 0/${itemsLines.length} recorded answers covered by mcdata (ItemStack codecs belong to mcslot); ${jsonChecked - inputBad}/${jsonChecked} json-input item/component id checks passed; defaults-same components cross-checked`)
}
