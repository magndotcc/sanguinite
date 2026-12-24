// Reads saved chunks and entities out of a world's region files.
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'

/** NBT as plain values: lists and arrays are arrays, longs BigInts. `named`: whether the root has a name. */
export function readNbt (b, named = true) {
  let at = 0
  const text = () => { const n = b.readUInt16BE(at); at += 2 + n; return b.toString('utf8', at - n, at) }
  const many = f => { const n = b.readInt32BE(at); at += 4; return Array.from({ length: n }, f) }
  const read = t => {
    switch (t) {
      case 1: return b.readInt8(at++)
      case 2: at += 2; return b.readInt16BE(at - 2)
      case 3: at += 4; return b.readInt32BE(at - 4)
      case 4: at += 8; return b.readBigInt64BE(at - 8)
      case 5: at += 4; return b.readFloatBE(at - 4)
      case 6: at += 8; return b.readDoubleBE(at - 8)
      case 7: return many(() => read(1))
      case 8: return text()
      case 9: { const k = b[at++]; return many(() => read(k)) }
      case 10: { const o = {}; for (;;) { const k = b[at++]; if (k === 0) return o; const name = text(); o[name] = read(k) } }
      case 11: return many(() => read(3))
      case 12: return many(() => read(4))
      default: throw new Error('tag ' + t)
    }
  }
  const t = b[at++]; if (named) text()
  return read(t)
}

/** One chunk of a folder of region files (`region`, `entities`), or null. */
export function savedChunk (dir, x, z) {
  const file = path.join(dir, `r.${x >> 5}.${z >> 5}.mca`)
  if (!fs.existsSync(file)) return null
  const fd = fs.openSync(file)
  try {
    const at = Buffer.alloc(4); fs.readSync(fd, at, 0, 4, 4 * ((x & 31) + 32 * (z & 31)))
    const sector = at.readUInt32BE(0) >>> 8
    if (!sector) return null
    const head = Buffer.alloc(5); fs.readSync(fd, head, 0, 5, sector * 4096)
    const body = Buffer.alloc(head.readUInt32BE(0) - 1); fs.readSync(fd, body, 0, body.length, sector * 4096 + 5)
    const how = head[4] & 127
    return readNbt(how === 1 ? zlib.gunzipSync(body) : how === 2 ? zlib.inflateSync(body) : body)
  } finally { fs.closeSync(fd) }
}
