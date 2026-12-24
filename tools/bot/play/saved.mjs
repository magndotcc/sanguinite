// Mobs that are in the world before the server starts, as vanilla saves them: `entities/r.X.Z.mca`.
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { Writer } from '../lib/wire.mjs'
import { parse } from '../replay/nbt.mjs'

const DATA_VERSION = 5141
const KIND = { b: 1, s: 2, i: 3, l: 4, f: 5, d: 6, B: 7, S: 8, L: 9, C: 10, I: 11, J: 12 }

function writeText (w, s) { const b = Buffer.from(s, 'utf8'); w.u16(b.length); w.raw(b) }

function writeTag (w, [kind, v]) {
  switch (kind) {
    case 'b': w.i8(v); break
    case 's': w.i16(v); break
    case 'i': w.i32(v); break
    case 'l': w.i64(v); break
    case 'f': w.f32(v); break
    case 'd': w.f64(v); break
    case 'S': writeText(w, v); break
    case 'B': w.i32(v.length); for (const x of v) w.i8(x); break
    case 'I': w.i32(v.length); for (const x of v) w.i32(x); break
    case 'J': w.i32(v.length); for (const x of v) w.i64(x); break
    case 'L':
      if (v.some(x => x[0] !== v[0][0])) throw new Error('a list of mixed kinds')
      w.u8(v.length ? KIND[v[0][0]] : 0); w.i32(v.length); for (const x of v) writeTag(w, x); break
    case 'C': for (const [name, x] of v) { w.u8(KIND[x[0]]); writeText(w, name); writeTag(w, x) } w.u8(0); break
    default: throw new Error(`no kind ${kind}`)
  }
}

/// Writes `mobs`, each `{ id, x, y, z, nbt }` with SNBT, into the overworld of a new world in the server's folder.
export function saveMobs (dir, mobs) {
  const regions = new Map()
  for (const m of mobs) {
    const cx = Math.floor(m.x) >> 4, cz = Math.floor(m.z) >> 4, at = `${cx >> 5}.${cz >> 5}`
    if (!regions.has(at)) regions.set(at, new Map())
    const chunks = regions.get(at), key = `${cx},${cz}`
    if (!chunks.has(key)) chunks.set(key, [])
    const own = parse(m.nbt ?? '{}')[1]
    const uuid = Array.from({ length: 4 }, () => crypto.randomBytes(4).readInt32BE(0))
    chunks.get(key).push(['C', new Map([
      ['id', ['S', `minecraft:${m.id}`]], ['Pos', ['L', [['d', m.x], ['d', m.y], ['d', m.z]]]], ['Motion', ['L', [['d', 0], ['d', 0], ['d', 0]]]],
      ['Rotation', ['L', [['f', 0], ['f', 0]]]], ['UUID', ['I', uuid]], ['OnGround', ['b', 1]], ['PersistenceRequired', ['b', 1]], ...own
    ])])
  }
  const folder = path.join(dir, 'world/dimensions/minecraft/overworld/entities')
  fs.mkdirSync(folder, { recursive: true })
  for (const [at, chunks] of regions) {
    const head = Buffer.alloc(8192), parts = [head]
    let sector = 2
    for (const [key, list] of chunks) {
      const [cx, cz] = key.split(',').map(Number), w = new Writer()
      w.u8(10); writeText(w, '')
      writeTag(w, ['C', new Map([['DataVersion', ['i', DATA_VERSION]], ['Position', ['I', [cx, cz]]], ['Entities', ['L', list]]])])
      const body = zlib.deflateSync(w.bytes()), size = Math.ceil((body.length + 5) / 4096), block = Buffer.alloc(size * 4096)
      block.writeInt32BE(body.length + 1, 0); block[4] = 2; body.copy(block, 5)
      const slot = (cx & 31) + (cz & 31) * 32
      head.writeUInt32BE(sector << 8 | size, slot * 4); head.writeUInt32BE(Math.floor(Date.now() / 1000), 4096 + slot * 4)
      parts.push(block); sector += size
    }
    fs.writeFileSync(path.join(folder, `r.${at}.mca`), Buffer.concat(parts))
  }
}
