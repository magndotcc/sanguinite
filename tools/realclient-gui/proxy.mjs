// node proxy.mjs BOT_DIR LISTEN_PORT SERVER_PORT CHUNK_ID [x,z ...] : sits between the real client and our own server on 127.0.0.1
// (no encryption, so online-mode=false) and reports every chunk packet: its heightmaps at the block columns asked for.
import net from 'node:net'
import zlib from 'node:zlib'
import path from 'node:path'
import { pathToFileURL } from 'node:url'
const [dir, listen, port, chunkId, ...cols] = process.argv.slice(2)
const { decodeLevelChunk } = await import(pathToFileURL(path.resolve(dir, 'lib/chunks.mjs')))
const want = cols.map(c => c.split(',').map(Number))
const varint = (b, o) => { let v = 0; let s = 0; for (let i = o; i < b.length && i < o + 5; i++) { v |= (b[i] & 127) << s; s += 7; if (!(b[i] & 128)) return [v, i + 1] } return null }
const height = (c, k, x, z) => { const m = c.heightmaps.find(m => m.kind === k); const i = (z & 15) << 4 | (x & 15); return Number(BigInt.asUintN(64, BigInt(m.data[Math.floor(i / 7)])) >> BigInt(i % 7 * 9) & 511n) - 65 }
net.createServer(client => {
  const server = net.connect(Number(port), '127.0.0.1')
  let buf = Buffer.alloc(0); let packed = false; let chunks = 0; let zero = 0; const t0 = Date.now()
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
      if (id !== Number(chunkId)) continue
      let c; try { c = decodeLevelChunk(body.subarray(at)) } catch { continue }
      chunks++
      if (c.heightmaps.every(h => h.data.every(v => BigInt(v) === 0n))) zero++
      for (const [x, z] of want) if (c.x === x >> 4 && c.z === z >> 4) console.log(`${Date.now() - t0} ms, column ${x},${z}: ${[1, 4, 5].map(k => height(c, k, x, z)).join('/')}`)
    }
  })
  client.on('data', d => server.write(d))
  const end = () => { client.destroy(); server.destroy(); console.log(`chunks ${chunks}, all heightmaps zero ${zero}`) }
  client.on('close', end).on('error', end); server.on('close', end).on('error', end)
}).listen(Number(listen), '127.0.0.1')
