// Is all light a player was sent possible? The rule of tools/realclient-gui/proxy.mjs (`audit`), in a thread of its own, so that the bots go on.
import { Worker, isMainThread, parentPort, workerData } from 'worker_threads'
import { fileURLToPath } from 'url'
import { Reader } from '../lib/wire.mjs'
import { decodeLevelChunk } from '../lib/chunks.mjs'
import * as ids from './ids.mjs'

/// Every lit cell needs a brighter neighbour, or full light above it; and between two cells of air a step costs one, no more. So stray
/// daylight and missing light are both found, without knowing how much each block swallows. Only for levels with a sky, and only for
/// chunks whose four neighbours are there. Within 16 blocks of a block that changed after its chunk was sent nothing is judged: a
/// client works that out itself. `spoil` first makes two cells wrong, which must be noticed.
export function judgeLight (p, { spoil = false } = {}) {
  const chunks = [...p.world].map(([key, c]) => ({ key, payload: c.payload, lights: c.lights, changed: [...c.changed.keys()].map(k => k.split(',').map(Number)) }))
  const work = new Worker(fileURLToPath(import.meta.url), { workerData: { chunks, spoil, low: p.dimension === 'minecraft:overworld' ? -64 : 0 } })
  return new Promise((resolve, reject) => { work.on('message', resolve); work.on('error', reject) })
}

/// Fails when any light a player holds is wrong. `least`: how many chunks have to be judged.
export async function lightIsRight (p, when, least = 40) {
  const f = await judgeLight(p)
  if (f.chunks < least) throw new Error(`${when}: only ${f.chunks} chunks have all their neighbours, ${least} were to be judged`)
  if (f.stray || f.dark) throw new Error(`${when}: ${f.stray} cells have light from nowhere and ${f.dark} too little, ${f.border} of them at the border of a chunk: ${f.some.join('; ')}`)
  return f
}

const bit = (m, i) => (m[i >> 3] >> (i & 7)) & 1

/// The light of one block as the player holds it: { sky, block }.
export function lightAt (p, { x, y, z }) {
  const c = p.world.get(`${x >> 4},${z >> 4}`)
  if (!c) return undefined
  const d = c.decoded ??= decodeLevelChunk(c.payload), low = p.dimension === 'minecraft:overworld' ? -64 : 0
  const s = y - low >> 4, at = (y - low & 15) << 8 | (z & 15) << 4 | (x & 15), lights = held(d, c.lights), top = d.sections.length
  const read = (kind, i, at) => { const l = layer(lights, kind, i); return l === null ? null : l === 0 ? 0 : l[at >> 1] >> (at & 1) * 4 & 15 }
  let sky = read('sky', s + 1, at)
  for (let i = s + 2; sky === null && i <= top + 1; i++) sky = read('sky', i, at & 255)
  return { sky: sky ?? 15, block: read('block', s + 1, at) ?? 0 }
}

/// What a chunk came with and what was told since, the newest first.
function held (decoded, updates) {
  const l = decoded.light, all = [{ sky: [l.skyMask, l.emptySkyMask, l.sky], block: [l.blockMask, l.emptyBlockMask, l.block] }]
  for (const payload of updates) {
    const r = new Reader(Buffer.from(payload)); r.varint(); r.varint()
    const masks = [0, 0, 0, 0].map(() => r.byteArray()), layers = [0, 0].map(() => { const out = []; for (let n = r.count(64); n > 0; n--) out.push(r.byteArray(2048)); return out })
    all.push({ sky: [masks[0], masks[2], layers[0]], block: [masks[1], masks[3], layers[1]] })
  }
  return all.reverse()
}

/// The light of a section, row 0 being the one under the world: its bytes, 0 for darkness, null when nothing was said.
function layer (lights, kind, i) {
  for (const l of lights) {
    const [mask, empty, layers] = l[kind]
    if (bit(mask, i)) { let n = 0; for (let j = 0; j < i; j++) n += bit(mask, j); return layers[n] }
    if (bit(empty, i)) return 0
  }
  return null
}

function judge ({ chunks, spoil, low }) {
  const maps = new Map(), changed = chunks.flatMap(c => c.changed); let H = 0
  for (const { key, payload, lights: updates } of chunks) {
    const c = decodeLevelChunk(Buffer.from(payload)), S = c.sections.length, lights = held(c, updates); H = S * 16
    const m = { air: new Uint8Array(H * 256), sky: new Uint8Array(H * 256), block: new Uint8Array(H * 256) }
    const above = layer(lights, 'sky', S + 1)
    let row = above ? above.subarray(0, 128) : above === 0 ? new Uint8Array(128) : null // the lowest row of the section above, for those without data
    for (let i = S - 1; i >= 0; i--) {
      const sky = layer(lights, 'sky', i + 1), block = layer(lights, 'block', i + 1), o = i * 4096, b = c.sections[i].blocks
      // The palette tells once which numbers are air.
      const only = b.bits === 0 ? (ids.isAir(b.palette[0]) ? 1 : 0) : null
      for (let at = 0; at < 4096; at++) {
        m.air[o + at] = only ?? (ids.isAir(b.valueAt(at)) ? 1 : 0)
        m.sky[o + at] = sky === 0 ? 0 : sky ? sky[at >> 1] >> (at & 1) * 4 & 15 : row ? row[(at & 255) >> 1] >> (at & 1) * 4 & 15 : 15
        m.block[o + at] = block ? block[at >> 1] >> (at & 1) * 4 & 15 : 0
      }
      if (sky === 0) row = new Uint8Array(128); else if (sky) row = sky.subarray(0, 128)
    }
    maps.set(key, m)
  }
  if (spoil) {
    // One dark cell at the border of a chunk in the middle gets daylight, one lit cell loses its light.
    const [x, z] = chunks.map(c => c.key.split(',').map(Number)).sort((a, b) => a[0] - b[0] || a[1] - b[1])[chunks.length >> 1], m = maps.get(`${x},${z}`)
    const first = f => { for (let i = 512; i < H * 256 - 512; i++) if ((i & 15) === 15 && f(i)) return i }
    m.sky[first(i => m.air[i] && !m.sky[i])] = 15; m.sky[first(i => m.air[i] && m.sky[i] === 15 && m.sky[i - 256] === 15 && m.air[i - 1])] = 0
  }
  const out = { stray: 0, dark: 0, border: 0, skipped: 0, cells: 0, dim: 0, chunks: 0, some: [] }
  for (const [key, m] of maps) {
    const [cx, cz] = key.split(',').map(Number), side = [[-1, 0], [1, 0], [0, -1], [0, 1]].map(([a, b]) => maps.get(`${cx + a},${cz + b}`))
    if (side.some(v => !v)) continue
    out.chunks++
    const near = changed.filter(([x, , z]) => Math.abs((x >> 4) - cx) <= 1 && Math.abs((z >> 4) - cz) <= 1)
    for (let y = 0; y < H; y++) for (let z = 0; z < 16; z++) for (let x = 0; x < 16; x++) {
      const at = y << 8 | z << 4 | x, air = m.air[at]
      for (const kind of ['sky', 'block']) {
        const v = m[kind][at], mine = m[kind]; if (kind === 'block' && !air) continue
        out.cells++; if (kind === 'sky' && v > 0 && v < 15) out.dim++
        let most = 0, open = 0
        const look = (n, i) => { const w = n[kind][i]; if (w > most) most = w; if (w > open && n.air[i]) open = w }
        if (x > 0) look(m, at - 1); else look(side[0], at + 15)
        if (x < 15) look(m, at + 1); else look(side[1], at - 15)
        if (z > 0) look(m, at - 16); else look(side[2], at + 240)
        if (z < 15) look(m, at + 16); else look(side[3], at - 240)
        if (y > 0) look(m, at - 256); if (y < H - 1) look(m, at + 256)
        const top = kind === 'sky' && (y === H - 1 || mine[at + 256] === 15)
        const stray = v > 0 && most <= v && !(v === 15 && top)
        const dark = air && (v < open - 1 || (kind === 'sky' && v < 15 && y < H - 1 && m.air[at + 256] && mine[at + 256] === 15))
        if (!stray && !dark) continue
        const X = cx * 16 + x, Y = y + low, Z = cz * 16 + z
        if (near.some(([a, b, c]) => Math.abs(a - X) + Math.abs(b - Y) + Math.abs(c - Z) <= 16)) { out.skipped++; continue }
        out[stray ? 'stray' : 'dark']++; if (x === 0 || x === 15 || z === 0 || z === 15) out.border++
        if (out.some.length < 8) out.some.push(`${kind} light ${v} at ${X} ${Y} ${Z}, the brightest beside it ${most}`)
      }
    }
  }
  return out
}

if (!isMainThread && workerData?.chunks) parentPort.postMessage(judge(workerData))
