// The game tests of the recording as a data pack: entries of `test_instance` and `test_environment`, and structures.
import zlib from 'zlib'
import path from 'path'
import { parse } from './nbt.mjs'

/// A value read from SNBT as JSON; bytes are all true or false here.
const json = t => t[0] === 'C' ? Object.fromEntries([...t[1]].map(([k, v]) => [k, json(v)])) : Array.isArray(t[1]) ? t[1].map(json) : t[0] === 'B' || t[0] === 'b' ? Boolean(Number(t[1])) : t[0] === 'S' || t[0] === 's' && typeof t[1] === 'string' ? t[1] : Number(t[1])

// As much NBT as a structure needs: numbers are ints, booleans bytes.
const short = n => { const b = Buffer.alloc(2); b.writeUInt16BE(n); return b }, int = n => { const b = Buffer.alloc(4); b.writeInt32BE(n); return b }
const text = s => Buffer.concat([short(Buffer.byteLength(s)), Buffer.from(s)])
const kind = v => typeof v === 'boolean' ? 1 : typeof v === 'number' ? 3 : typeof v === 'string' ? 8 : Array.isArray(v) ? 9 : 10
const body = v => typeof v === 'boolean' ? Buffer.from([v ? 1 : 0]) : typeof v === 'number' ? int(v) : typeof v === 'string' ? text(v)
  : Array.isArray(v) ? Buffer.concat([Buffer.from([v.length ? kind(v[0]) : 0]), int(v.length), ...v.map(body)])
  : Buffer.concat([...Object.entries(v).flatMap(([k, x]) => [Buffer.from([kind(x)]), text(k), body(x)]), Buffer.from([0])])

const MODES = { s: 'start', a: 'accept', f: 'fail', l: 'log' }
/// The structure `gt:X_Y_Z/BLOCKS`: test blocks in a row, a letter each. The recording's failing blocks say where they are.
function structure (name) {
  const [size, letters] = name.slice(3).split('/'), palette = [], blocks = []
  ;[...letters].forEach((c, i) => {
    const mode = MODES[c]
    if (!mode) return
    let state = palette.findIndex(p => p.Properties.mode === mode)
    if (state < 0) state = palette.push({ Name: 'minecraft:test_block', Properties: { mode } }) - 1
    blocks.push({ pos: [i, 0, 0], state, nbt: { id: 'minecraft:test_block', mode, message: c === 'f' ? `It broke at ${i + 1}` : '', powered: false } })
  })
  // A structure with nothing in it is not placed at all.
  if (!blocks.length) blocks.push({ pos: [0, 0, 0], state: palette.push({ Name: 'minecraft:air' }) - 1 })
  const all = { DataVersion: 5141, size: size.split('_').map(Number), palette, blocks, entities: [] }
  return zlib.gzipSync(Buffer.concat([Buffer.from([10]), text(''), body(all)]))
}

/// [file in the pack, contents] for all of them; `lines` are `[gametest or environment, id, SNBT]`.
export function testFiles (lines) {
  const files = new Map()
  for (const [what, id, snbt] of lines) {
    if (id.startsWith('minecraft:')) continue
    const [space, name] = id.split(':'), about = json(parse(snbt))
    files.set(path.join('data', space, what === 'gametest' ? 'test_instance' : 'test_environment', `${name}.json`), JSON.stringify(about))
    const of = about.structure
    if (of?.startsWith('gt:') && !of.includes('missing')) files.set(path.join('data/gt/structure', `${of.slice(3)}.nbt`), structure(of))
  }
  return [...files]
}
