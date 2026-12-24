// node proxy.mjs BOT_DIR LISTEN_PORT SERVER_PORT [x,z ...] : sits between the real client and our own server on 127.0.0.1
// (no encryption, so online-mode=false) and reports, in order, every packet about the chunks of the block columns asked for: chunks with
// their heightmaps (kind:longs=height), forgotten chunks, block and section updates, light.
import net from 'node:net'
import zlib from 'node:zlib'
import path from 'node:path'
import { pathToFileURL } from 'node:url'
const [dir, listen, port, ...cols] = process.argv.slice(2)
const { decodeLevelChunk } = await import(pathToFileURL(path.resolve(dir, 'lib/chunks.mjs')))
// Protocol 779, from vanilla's packets report.
const IDS = { block_update: 9, forget_level_chunk: 39, level_chunk_with_light: 47, light_update: 50, section_blocks_update: 87 }
const want = cols.map(c => c.split(',').map(Number))
const varint = (b, o) => { let v = 0; let s = 0; for (let i = o; i < b.length && i < o + 5; i++) { v |= (b[i] & 127) << s; s += 7; if (!(b[i] & 128)) return [v, i + 1] } return null }
const height = (c, k, x, z) => { const m = c.heightmaps.find(m => m.kind === k); const i = (z & 15) << 4 | (x & 15); return Number(BigInt.asUintN(64, BigInt(m.data[Math.floor(i / 7)])) >> BigInt(i % 7 * 9) & 511n) - 65 }
net.createServer(client => {
  const server = net.connect(Number(port), '127.0.0.1')
  let buf = Buffer.alloc(0); let packed = false; let chunks = 0; let zero = 0
  server.on('data', d => {
    client.write(d)
    buf = Buffer.concat([buf, d])
    for (;;) {
      const head = varint(buf, 0)
      if (!head || buf.length < head[1] + head[0]) break
      let body = buf.subarray(head[1], head[1] + head[0]); buf = buf.subarray(head[1] + head[0])
      if (packed) { const [n, o] = varint(body, 0); body = n ? zlib.inflateSync(body.subarray(o)) : body.subarray(o) }
      const [id, at] = varint(body, 0)
      if (!packed) { if (id === 2) packed = true; continue } // login_finished switches compression on
      const near = (cx, cz) => want.some(([x, z]) => cx === x >> 4 && cz === z >> 4)
      const say = t => console.log(`${new Date().toISOString().slice(11, 23)} ${t}`)
      const p = body.subarray(at)
      if (id === IDS.forget_level_chunk) { const cz = p.readInt32BE(0); const cx = p.readInt32BE(4); if (near(cx, cz)) say(`forget ${cx},${cz}`); continue }
      if (id === IDS.block_update) {
        const v = p.readBigInt64BE(0); const x = Number(v >> 38n); const z = Number(BigInt.asIntN(26, v >> 12n)); const y = Number(BigInt.asIntN(12, v))
        if (near(x >> 4, z >> 4)) say(`block ${x},${y},${z} = state ${varint(p, 8)[0]}`)
        continue
      }
      if (id === IDS.section_blocks_update) {
        const v = p.readBigInt64BE(0); const cx = Number(v >> 42n); const cz = Number(BigInt.asIntN(22, v >> 20n)); const cy = Number(BigInt.asIntN(20, v))
        if (near(cx, cz)) say(`section ${cx},${cy},${cz}: ${varint(p, 8)[0]} blocks`)
        continue
      }
      if (id === IDS.light_update) { const [cx, o] = varint(p, 0); const [cz] = varint(p, o); if (near(cx, cz)) say(`light ${cx},${cz}`); continue }
      if (id !== IDS.level_chunk_with_light) continue
      let c; try { c = decodeLevelChunk(p) } catch { continue }
      chunks++
      if (c.heightmaps.every(h => h.data.every(v => BigInt(v) === 0n))) zero++
for (const [x, z] of want) if (c.x === x >> 4 && c.z === z >> 4) say(`chunk ${c.x},${c.z} column ${x},${z}: ${c.heightmaps.map(m => `${m.kind}:${m.data.length}=${height(c, m.kind, x, z)}`).join(' ')}`)
    }
  })
  client.on('data', d => server.write(d))
  const end = () => { client.destroy(); server.destroy(); console.log(`chunks ${chunks}, all heightmaps zero ${zero}`) }
  client.on('close', end).on('error', end); server.on('close', end).on('error', end)
}).listen(Number(listen), '127.0.0.1')
