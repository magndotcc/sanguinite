// Decoder for ClientboundLevelChunkWithLight (26.4.1 wire layout).
import { Reader, ProtoError, readNbt } from './wire.mjs'

export const HEIGHTMAPS = 256

function popcountBytes (buf) {
  let n = 0
  for (const b of buf) {
    let x = b
    while (x) { x &= x - 1; n++ }
  }
  return n
}

function ceilLog2 (n) { let b = 0; while ((1 << b) < n) b++; return b }

function readContainer (r, size, maxLocal, label) {
  const bits = r.u8()
  if (bits === 0) {
    const only = r.varint()
    if (only < 0) throw new ProtoError(`${label}: negative single value`)
    return { bits: 0, palette: [only], longs: [], local: true, valueAt: () => only }
  }
  if (bits > 32) throw new ProtoError(`${label}: unreasonable bits ${bits}`)
  const local = bits <= maxLocal
  let palette = null
  if (local) {
    const n = r.varint()
    if (n <= 0 || n > (1 << Math.min(bits, 30))) throw new ProtoError(`${label}: bad palette size ${n} for ${bits} bits`)
    palette = new Array(n)
    for (let i = 0; i < n; i++) {
      const v = r.varint()
      if (v < 0) throw new ProtoError(`${label}: negative palette value`)
      palette[i] = v
    }
  }
  const per = Math.floor(64 / bits)
  if (per === 0) throw new ProtoError(`${label}: bits ${bits} too wide`)
  const nlongs = Math.ceil(size / per)
  const longs = new Array(nlongs)
  for (let i = 0; i < nlongs; i++) longs[i] = r.i64()
  const mask = (1n << BigInt(bits)) - 1n
  const valueAt = (idx) => {
    const li = Math.floor(idx / per)
    const j = idx - li * per
    const raw = Number((longs[li] >> BigInt(j * bits)) & mask)
    const v = local ? palette[raw] : raw
    if (v === undefined) throw new ProtoError(`${label}: index ${raw} out of palette ${palette.length}`)
    return v
  }
  return { bits, palette, longs, local, valueAt }
}

function readSection (r, label) {
  const nonEmpty = r.i16()
  const fluid = r.i16()
  const blocks = readContainer(r, 4096, 8, label + ' blocks')
  const biomes = readContainer(r, 4096, 8, label + ' biomes')
  return { nonEmpty, fluid, blocks, biomes }
}

export function decodeLevelChunk (payload) {
  const r = new Reader(payload)
  const x = r.i32()
  const z = r.i32()
  const hmCount = r.count(1000)
  if (hmCount === 0) throw new ProtoError('chunk has no heightmaps')
  const heightmaps = []
  for (let i = 0; i < hmCount; i++) {
    const kind = r.varint()
    const n = r.count(100000)
    const data = new Array(n)
    for (let j = 0; j < n; j++) data[j] = r.i64()
    heightmaps.push({ kind, data })
  }
  const sectionBytes = r.byteArray(2097152)
  const beCount = r.count(100000)
  const blockEntities = []
  for (let i = 0; i < beCount; i++) {
    const packedXZ = r.u8()
    const y = r.i16()
    const kind = r.varint()
    const tag = readNbt(r)
    blockEntities.push({ packedXZ, y, kind, data: tag })
  }
  const light = readLightData(r)
  if (r.left() !== 0) throw new ProtoError(`level_chunk_with_light: ${r.left()} trailing bytes`)

  const sr = new Reader(sectionBytes)
  const sections = []
  let si = 0
  while (sr.left() > 0) {
    sections.push(readSection(sr, `section ${si}`))
    si++
  }
  if (sections.length === 0) throw new ProtoError('chunk has no sections')
  // Heightmap length check from section count.
  const height = sections.length * 16
  const bits = ceilLog2(height + 1)
  const per = Math.floor(64 / bits)
  const wantLongs = Math.ceil(HEIGHTMAPS / per)
  for (const hm of heightmaps) {
    if (hm.data.length !== wantLongs) throw new ProtoError(`heightmap ${hm.kind}: ${hm.data.length} longs, expected ${wantLongs}`)
  }
  // Validate light masks match layer counts and layer sizes.
  for (const [mask, layers, name] of [
    [light.skyMask, light.sky, 'sky'], [light.blockMask, light.block, 'block'],
    [light.emptySkyMask, null, 'empty_sky'], [light.emptyBlockMask, null, 'empty_block']
  ]) {
    if (layers) {
      const bitsSet = popcountBytes(mask)
      if (bitsSet !== layers.length) throw new ProtoError(`${name} mask popcount ${bitsSet} != ${layers.length} layers`)
      for (const layer of layers) if (layer.length !== 2048) throw new ProtoError(`${name} light layer is ${layer.length} bytes, expected 2048`)
    }
  }
  return { x, z, heightmaps, sections, blockEntities, light, sectionBytes: sectionBytes.length }
}

function readLightData (r) {
  const skyMask = r.byteArray()
  const blockMask = r.byteArray()
  const emptySkyMask = r.byteArray()
  const emptyBlockMask = r.byteArray()
  const skyCount = r.count(10000)
  const sky = new Array(skyCount)
  for (let i = 0; i < skyCount; i++) sky[i] = r.byteArray(2048)
  const blockCount = r.count(10000)
  const block = new Array(blockCount)
  for (let i = 0; i < blockCount; i++) block[i] = r.byteArray(2048)
  return { skyMask, blockMask, emptySkyMask, emptyBlockMask, sky, block }
}

export function validateChunkSections (chunk) {
  let entries = 0
  for (let s = 0; s < chunk.sections.length; s++) {
    const sec = chunk.sections[s]
    if (sec.nonEmpty < 0 || sec.nonEmpty > 4096) throw new ProtoError(`section ${s}: non_empty ${sec.nonEmpty} out of range`)
    if (sec.fluid < 0 || sec.fluid > 4096) throw new ProtoError(`section ${s}: fluid ${sec.fluid} out of range`)
    for (const [c, label] of [[sec.blocks, 'blocks'], [sec.biomes, 'biomes']]) {
      if (c.bits === 0) continue
      for (let i = 0; i < 4096; i++) { c.valueAt(i); entries++ }
    }
  }
  return entries
}

export function chunkBlock (chunk, x, y, z, minY = -64) {
  const cx = Math.floor(x / 16), cz = Math.floor(z / 16)
  if (chunk.x !== cx || chunk.z !== cz) return null
  const si = Math.floor((y - minY) / 16)
  if (si < 0 || si >= chunk.sections.length) return null
  const lx = ((x % 16) + 16) % 16
  const ly = ((y - minY) % 16 + 16) % 16
  const lz = ((z % 16) + 16) % 16
  return chunk.sections[si].blocks.valueAt((ly << 8) | (lz << 4) | lx)
}

export { readNbt }
