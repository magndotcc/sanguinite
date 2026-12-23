// Whole logins as ready-made bytes: a client that decodes registries in JavaScript would only
// measure itself.
import net from 'net'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'

const varint = v => { const w = new Writer(); w.varint(v); return w.bytes() }
const frame = (id, w, compressed) => { const b = Buffer.concat([varint(id), w.bytes()]); const c = compressed ? Buffer.concat([varint(0), b]) : b; return Buffer.concat([varint(c.length), c]) }
const login = (port, i) => Buffer.concat([
  frame(0, P.handshake(P.PROTOCOL, '127.0.0.1', port, 2)), frame(0, P.hello('P' + String(i).padStart(7, '0'), Buffer.alloc(16))), frame(3, new Writer()),
  frame(0, P.clientInformation({}), true), frame(7, P.selectKnownPacks([]), true), frame(3, new Writer(), true)
])

/**
 * Logs in as player `i`, stays `stayMs` after the first packet of the play state and hangs up.
 * Resolves with the bytes received up to the end of the configuration.
 */
export function rawLogin (port, i, stayMs = 0) {
  return new Promise((resolve, reject) => {
    let rest = Buffer.alloc(0); let bytes = 0; let configured = 0; let done = false
    const c = net.connect({ port, host: '127.0.0.1', localAddress: `127.0.1.${1 + i % 250}` }, () => c.write(login(port, i)))
    c.on('error', reject)
    c.on('close', () => done || reject(new Error(`login ${i} was closed after ${bytes} bytes`)))
    c.on('data', d => {
      if (done) return
      rest = rest.length ? Buffer.concat([rest, d]) : d
      let at = 0
      while (true) {
        let n = 0; let p = at; let shift = 0; let b = 128
        while (b & 128 && p < rest.length) { b = rest[p++]; n |= (b & 127) << shift; shift += 7 }
        if (b & 128 || p + n > rest.length) break
        bytes += p + n - at
        if (configured) { done = true; setTimeout(() => { c.resetAndDestroy(); resolve(configured) }, stayMs); return }
        // finish_configuration: not compressed, id 3, no body.
        if (n === 2 && rest[p] === 0 && rest[p + 1] === 3) configured = bytes
        at = p + n
      }
      rest = rest.subarray(at)
    })
  })
}

/** `count` logins from number `first` on, `width` at a time. Returns the bytes of one. */
export async function rawLogins (port, first, count, width, stayMs = 0) {
  let bytes = 0
  await Promise.all(Array.from({ length: width }, async (_, w) => { for (let i = w; i < count; i += width) bytes = await rawLogin(port, first + i, stayMs) }))
  return bytes
}
