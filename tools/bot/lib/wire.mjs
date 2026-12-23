// Hand-written binary helpers for Minecraft Java 26.4.1 (protocol 779).
// No npm dependencies.

export class ProtoError extends Error {}

export class Writer {
  constructor () { this.parts = [] ; this.size = 0 }
  raw (buf) {
    if (typeof buf === 'string') buf = Buffer.from(buf, 'utf8')
    if (!Buffer.isBuffer(buf)) buf = Buffer.from(buf)
    if (buf.length === 0) return this
    this.parts.push(buf); this.size += buf.length; return this
  }
  u8 (v) { const b = Buffer.allocUnsafe(1); b.writeUInt8(Number(v) & 0xff); return this.raw(b) }
  i8 (v) { const b = Buffer.allocUnsafe(1); b.writeInt8(Number(v)); return this.raw(b) }
  bool (v) { return this.u8(v ? 1 : 0) }
  u16 (v) { const b = Buffer.allocUnsafe(2); b.writeUInt16BE(Number(v) & 0xffff); return this.raw(b) }
  i16 (v) { const b = Buffer.allocUnsafe(2); b.writeInt16BE(Number(v)); return this.raw(b) }
  u32 (v) { const b = Buffer.allocUnsafe(4); b.writeUInt32BE(Number(v) >>> 0); return this.raw(b) }
  i32 (v) { const b = Buffer.allocUnsafe(4); b.writeInt32BE(Number(v) | 0); return this.raw(b) }
  i64 (v) { const b = Buffer.allocUnsafe(8); b.writeBigInt64BE(BigInt(v)); return this.raw(b) }
  f32 (v) { const b = Buffer.allocUnsafe(4); b.writeFloatBE(Number(v)); return this.raw(b) }
  f64 (v) { const b = Buffer.allocUnsafe(8); b.writeDoubleBE(Number(v)); return this.raw(b) }
  varint (v) {
    let u = BigInt.asUintN(32, BigInt(Math.trunc(Number(v))))
    while (u >= 0x80n) { this.u8(Number(u & 0x7fn) | 0x80); u >>= 7n }
    this.u8(Number(u))
    return this
  }
  varlong (v) {
    let u = BigInt.asUintN(64, BigInt(v))
    while (u >= 0x80n) { this.u8(Number(u & 0x7fn) | 0x80); u >>= 7n }
    this.u8(Number(u))
    return this
  }
  string (s, max = 32767) {
    const buf = Buffer.from(String(s), 'utf8')
    if (buf.length > max * 3) throw new ProtoError(`string too long (${buf.length} bytes)`)
    const units = countUtf16(String(s))
    if (units > max) throw new ProtoError(`string too long (${units} > ${max})`)
    this.varint(buf.length); return this.raw(buf)
  }
  byteArray (buf) { this.varint(buf.length); return this.raw(buf) }
  uuid (buf) {
    if (typeof buf === 'string') buf = uuidToBytes(buf)
    if (!Buffer.isBuffer(buf) || buf.length !== 16) throw new ProtoError('uuid must be 16 bytes')
    return this.raw(buf)
  }
  instruction (x, y, z) { return this.i64(packBlockPos(x, y, z)) }
  bytes () { return Buffer.concat(this.parts, this.size) }
}

export class Reader {
  constructor (buf) {
    this.buf = Buffer.isBuffer(buf) ? buf : Buffer.from(buf)
    this.pos = 0
  }
  left () { return this.buf.length - this.pos }
  need (n) {
    if (n < 0 || this.pos + n > this.buf.length) {
      throw new ProtoError(`not enough bytes: wanted ${n}, have ${this.left()}`)
    }
  }
  u8 () { this.need(1); return this.buf[this.pos++] }
  i8 () { this.need(1); return this.buf.readInt8(this.pos++) }
  bool () { return this.u8() !== 0 }
  u16 () { this.need(2); const v = this.buf.readUInt16BE(this.pos); this.pos += 2; return v }
  i16 () { this.need(2); const v = this.buf.readInt16BE(this.pos); this.pos += 2; return v }
  u32 () { this.need(4); const v = this.buf.readUInt32BE(this.pos); this.pos += 4; return v }
  i32 () { this.need(4); const v = this.buf.readInt32BE(this.pos); this.pos += 4; return v }
  i64 () { this.need(8); const v = this.buf.readBigInt64BE(this.pos); this.pos += 8; return v }
  f32 () { this.need(4); const v = this.buf.readFloatBE(this.pos); this.pos += 4; return v }
  f64 () { this.need(8); const v = this.buf.readDoubleBE(this.pos); this.pos += 8; return v }
  varint () {
    let out = 0, shift = 0
    for (let i = 0; i < 5; i++) {
      const b = this.u8()
      out |= (b & 0x7f) << shift
      if ((b & 0x80) === 0) return out | 0
      shift += 7
    }
    // Vanilla reads a sixth byte before failing.
    this.u8()
    throw new ProtoError('VarInt too big')
  }
  varlong () {
    let out = 0n, shift = 0n
    for (let i = 0; i < 10; i++) {
      const b = this.u8()
      out |= BigInt(b & 0x7f) << shift
      if ((b & 0x80) === 0) return BigInt.asIntN(64, out)
      shift += 7n
    }
    this.u8()
    throw new ProtoError('VarLong too big')
  }
  string (max = 32767) {
    const n = this.varint()
    if (n < 0) throw new ProtoError('negative string length')
    if (n > max * 3) throw new ProtoError(`string length ${n} > ${max * 3}`)
    this.need(n)
    const s = this.buf.toString('utf8', this.pos, this.pos + n)
    this.pos += n
    if (countUtf16(s) > max) throw new ProtoError(`string UTF-16 length > ${max}`)
    return s
  }
  identifier () { return this.string(32767) }
  byteArray (max = 8 * 1024 * 1024) {
    const n = this.varint()
    if (n < 0) throw new ProtoError('negative byte array length')
    if (n > max) throw new ProtoError(`byte array ${n} > ${max}`)
    this.need(n)
    const b = this.buf.subarray(this.pos, this.pos + n)
    this.pos += n
    return Buffer.from(b)
  }
  rest () { const b = this.buf.subarray(this.pos); this.pos = this.buf.length; return Buffer.from(b) }
  uuid () {
    this.need(16)
    const b = Buffer.from(this.buf.subarray(this.pos, this.pos + 16)); this.pos += 16
    return b
  }
  count (max = 1000000) {
    const n = this.varint()
    if (n < 0) throw new ProtoError('negative count')
    if (n > max) throw new ProtoError(`count ${n} > ${max}`)
    return n
  }
  instruction () { return unpackBlockPos(this.i64()) }
}

export function countUtf16 (s) {
  let n = 0
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i)
    if (c >= 0xd800 && c <= 0xdbff && i + 1 < s.length) { const d = s.charCodeAt(i + 1); if (d >= 0xdc00 && d <= 0xdfff) { n++; i++ } else n++ } else n++
  }
  return n
}

export function uuidToBytes (str) {
  const hex = str.replace(/-/g, '')
  if (!/^[0-9a-fA-F]{32}$/.test(hex)) throw new ProtoError('bad uuid ' + str)
  return Buffer.from(hex, 'hex')
}
export function bytesToUuid (b) {
  const h = Buffer.from(b).toString('hex')
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`
}
export function offlineUuid (name) { return Buffer.byteLength('OfflinePlayer:' + name) }

export function packBlockPos (x, y, z) {
  const xx = BigInt.asUintN(26, BigInt(x))
  const yy = BigInt.asUintN(12, BigInt(y))
  const zz = BigInt.asUintN(26, BigInt(z))
  return BigInt.asIntN(64, (xx << 38n) | (zz << 12n) | yy)
}
export function unpackBlockPos (v) {
  return {
    x: Number(BigInt.asIntN(26, v >> 38n)),
    y: Number(BigInt.asIntN(12, v)),
    z: Number(BigInt.asIntN(26, v >> 12n))
  }
}
export function packChunkPos (x, z) {
  return BigInt.asIntN(64, (BigInt(x | 0) << 32n) | BigInt(z >>> 0))
}
export function unpackChunkPos (v) {
  return { x: Number(BigInt.asIntN(32, v >> 32n)), z: Number(BigInt.asIntN(32, v)) }
}

// Java's DataInput modified UTF-8: unsigned short length then bytes, NUL as C0 80.
function readMutf (r) {
  const n = r.u16()
  r.need(n)
  const b = r.buf.subarray(r.pos, r.pos + n)
  r.pos += n
  let out = ''
  let i = 0
  while (i < b.length) {
    const c = b[i++]
    if (c < 0x80) { out += String.fromCharCode(c); continue }
    if ((c & 0xe0) === 0xc0) {
      if (i >= b.length) throw new ProtoError('bad modified UTF-8')
      const c2 = b[i++]
      if (c === 0xc0 && c2 === 0x80) { out += '\0'; continue }
      out += String.fromCharCode(((c & 0x1f) << 6) | (c2 & 0x3f)); continue
    }
    if ((c & 0xf0) === 0xe0) {
      if (i + 1 >= b.length) throw new ProtoError('bad modified UTF-8')
      const c2 = b[i++], c3 = b[i++]
      out += String.fromCharCode(((c & 0x0f) << 12) | ((c2 & 0x3f) << 6) | (c3 & 0x3f)); continue
    }
    throw new ProtoError('bad modified UTF-8 lead byte')
  }
  return out
}
function writeMutf (w, s) {
  const bytes = []
  for (const ch of String(s)) {
    const cp = ch.codePointAt(0)
    if (cp >= 0x10000) {
      const v = cp - 0x10000
      const hi = 0xd800 + (v >> 10), lo = 0xdc00 + (v & 0x3ff)
      bytes.push(0xe0 | (hi >> 12), 0x80 | ((hi >> 6) & 0x3f), 0x80 | (hi & 0x3f))
      bytes.push(0xe0 | (lo >> 12), 0x80 | ((lo >> 6) & 0x3f), 0x80 | (lo & 0x3f))
    } else if (cp === 0) bytes.push(0xc0, 0x80)
    else if (cp < 0x80) bytes.push(cp)
    else if (cp < 0x800) bytes.push(0xc0 | (cp >> 6), 0x80 | (cp & 0x3f))
    else bytes.push(0xe0 | (cp >> 12), 0x80 | ((cp >> 6) & 0x3f), 0x80 | (cp & 0x3f))
  }
  if (bytes.length > 65535) throw new ProtoError('modified UTF string too long')
  w.u16(bytes.length); w.raw(Buffer.from(bytes))
}

// Network NBT (root has no name), matching NbtIo.readAnyTag / writeAnyTag.
export function readNbt (r, quota = 2 * 1024 * 1024, maxDepth = 512) {
  let used = 0
  let depth = 0
  function account (n) { used += n; if (used > quota) throw new ProtoError('NBT quota exceeded') }
  function payload (type) {
    switch (type) {
      case 0: account(8); return null
      case 1: account(9); return r.i8()
      case 2: account(10); return r.i16()
      case 3: account(12); return r.i32()
      case 4: account(16); return r.i64()
      case 5: account(12); return r.f32()
      case 6: account(16); return r.f64()
      case 7: { account(24); const n = r.i32(); if (n < 0) throw new ProtoError('negative byte array'); account(n); r.need(n); const b = Buffer.from(r.buf.subarray(r.pos, r.pos + n)); r.pos += n; return b }
      case 8: { account(36); const s = readMutf(r); account(s.length * 2); return s }
      case 9: {
        if (++depth > maxDepth) throw new ProtoError('NBT too deep')
        account(36)
        const kind = r.u8(); const n = r.i32()
        if (n < 0) throw new ProtoError('negative list length')
        if (kind === 0 && n > 0) throw new ProtoError('missing list type')
        account(4 * n)
        const arr = new Array(n)
        for (let i = 0; i < n; i++) arr[i] = payload(kind)
        depth--
        return arr
      }
      case 10: {
        if (++depth > maxDepth) throw new ProtoError('NBT too deep')
        account(48)
        const obj = Object.create(null)
        while (true) {
          const kind = r.u8()
          if (kind === 0) break
          const key = readMutf(r)
          account(28 + key.length * 2)
          obj[key] = payload(kind)
          account(36)
        }
        depth--
        return obj
      }
      case 11: { account(24); const n = r.i32(); if (n < 0) throw new ProtoError('negative int array'); account(4 * n); r.need(4 * n); const a = new Array(n); for (let i = 0; i < n; i++) a[i] = r.i32(); return a }
      case 12: { account(24); const n = r.i32(); if (n < 0) throw new ProtoError('negative long array'); account(8 * n); r.need(8 * n); const a = new Array(n); for (let i = 0; i < n; i++) a[i] = r.i64(); return a }
      default: throw new ProtoError('invalid NBT tag id ' + type)
    }
  }
  const type = r.u8()
  if (type === 0) return null
  return payload(type)
}

export function writeNbt (w, value) {
  if (value === null || value === undefined) { w.u8(0); return }
  if (typeof value === 'string') { w.u8(8); writeMutf(w, value); return }
  if (typeof value === 'number') { w.u8(3); w.i32(value); return }
  if (typeof value === 'boolean') { w.u8(1); w.i8(value ? 1 : 0); return }
  if (Buffer.isBuffer(value)) { w.u8(7); w.i32(value.length); w.raw(value); return }
  if (Array.isArray(value)) {
    if (value.length === 0) { w.u8(9); w.u8(0); w.i32(0); return }
    if (typeof value[0] === 'string') {
      w.u8(9); w.u8(8); w.i32(value.length)
      for (const s of value) writeMutf(w, s)
      return
    }
    w.u8(9); w.u8(10); w.i32(value.length)
    for (const v of value) {
      if (v && typeof v === 'object') {
        for (const [k, val] of Object.entries(v)) { writeNamedPayload(w, typeOf(val), k, val) }
      }
      w.u8(0)
    }
    return
  }
  if (typeof value === 'object') {
    w.u8(10)
    for (const [k, v] of Object.entries(value)) {
      if (v === undefined) continue
      const t = typeOf(v)
      w.u8(t); writeMutf(w, k); writePayload(w, t, v)
    }
    w.u8(0); return
  }
  throw new ProtoError('cannot encode NBT value')
}
function typeOf (v) {
  if (v === null || v === undefined) return 0
  if (typeof v === 'string') return 8
  if (typeof v === 'boolean') return 1
  if (typeof v === 'number') return Number.isInteger(v) ? 3 : 6
  if (typeof v === 'bigint') return 4
  if (Buffer.isBuffer(v)) return 7
  if (Array.isArray(v)) return 9
  if (typeof v === 'object') return 10
  throw new ProtoError('cannot type NBT value')
}
function writeNamedPayload (w, t, k, v) { w.u8(t); writeMutf(w, k); writePayload(w, t, v) }
function writePayload (w, t, v) {
  switch (t) {
    case 1: w.i8(v ? 1 : 0); break
    case 3: w.i32(v); break
    case 4: w.i64(BigInt(v)); break
    case 6: w.f64(v); break
    case 7: w.i32(v.length); w.raw(v); break
    case 8: writeMutf(w, v); break
    case 9: {
      if (v.length === 0) { w.u8(0); w.i32(0); break }
      const et = typeOf(v[0])
      w.u8(et); w.i32(v.length)
      for (const x of v) writePayload(w, et, x)
      break
    }
    case 10: {
      for (const [k, x] of Object.entries(v)) {
        if (x === undefined) continue
        const et = typeOf(x); w.u8(et); writeMutf(w, k); writePayload(w, et, x)
      }
      w.u8(0); break
    }
    case 11: w.i32(v.length); for (const x of v) w.i32(x); break
    case 12: w.i32(v.length); for (const x of v) w.i64(BigInt(x)); break
    default: throw new ProtoError('cannot write NBT type ' + t)
  }
}

// Text from a parsed NBT component.
export function componentText (tag) {
  if (tag === null || tag === undefined) return ''
  if (typeof tag === 'string' || typeof tag === 'number' || typeof tag === 'boolean') return String(tag)
  if (Array.isArray(tag)) return tag.map(componentText).join('')
  if (typeof tag === 'object') {
    let out = ''
    if (typeof tag.text === 'string') out += tag.text
    else if (typeof tag.translate === 'string') out += tag.translate
    else if (tag.content !== undefined) out += componentText(tag.content)
    if (Array.isArray(tag.extra)) out += tag.extra.map(componentText).join('')
    if (Array.isArray(tag.with)) out += ' ' + tag.with.map(componentText).join(' ')
    return out
  }
  return ''
}

export function readComponent (r) { return readNbt(r) }
export function writeComponent (w, tag) { writeNbt(w, tag) }
