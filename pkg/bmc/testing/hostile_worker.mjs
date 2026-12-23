// One process of hostile.mjs: opens `count` connections, each with one bad input, `width` at a time.
import net from 'net'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'

const [port, count, width, seed] = process.argv.slice(2).map(Number)
let state = BigInt(seed) * 0x9E3779B97F4A7C15n
function rnd (n) { state = BigInt.asUintN(64, state * 6364136223846793005n + 1442695040888963407n); return Number((state >> 33n) % BigInt(n)) }
const bytes = n => { const b = Buffer.alloc(n); for (let i = 0; i < n; i++) b[i] = rnd(256); return b }

const varint = v => { const w = new Writer(); w.varint(v); return w.bytes() }
const body = w => Buffer.isBuffer(w) ? w : w.bytes()
/** A frame before compression, and after it (as an uncompressed packet). */
const plain = (id, w) => { const b = Buffer.concat([varint(id), body(w)]); return Buffer.concat([varint(b.length), b]) }
const packed = (id, w) => { const b = Buffer.concat([varint(0), varint(id), body(w)]); return Buffer.concat([varint(b.length), b]) }

const start = Buffer.concat([plain(0, P.handshake(P.PROTOCOL, 'localhost', port, 2)), plain(0, P.hello('Fuzz', Buffer.alloc(16)))])
const ack = plain(3, new Writer())
const config = Buffer.concat([packed(0, P.clientInformation({})), packed(7, P.selectKnownPacks([]))])
const finish = packed(3, new Writer())
const play = Buffer.concat([packed(0, P.acceptTeleportation(1, 0, 0, 0, 0, 0)), packed(8, P.chatCommand('help'))])
const whole = Buffer.concat([start, ack, config, finish, play])

const kinds = [
  () => bytes(1 + rnd(400)),
  () => whole.subarray(0, 1 + rnd(whole.length)),
  // Sizes that lie: frames, strings and arrays far longer than what follows.
  () => Buffer.concat([varint([2097151, 2097152, 0x7fffffff, -1, 0][rnd(5)]), bytes(rnd(64))]),
  () => plain(0, Buffer.concat([varint(779), varint([255, 256, 32768, 0x7fffffff, -1][rnd(5)]), bytes(rnd(80))])),
  () => { const b = Buffer.from(whole); for (let i = 0; i < 1 + rnd(6); i++) b[rnd(b.length)] = rnd(256); return b },
  // Any packet with any body, in login, configuration and play.
  () => Buffer.concat([start, plain(rnd(8), bytes(rnd(120)))]),
  () => Buffer.concat([start, ack, packed(rnd(12), bytes(rnd(200)))]),
  () => Buffer.concat([start, ack, config, finish, packed(rnd(80), bytes(rnd(200))), packed(rnd(80), bytes(rnd(200)))]),
  // Compressed frames whose stream is junk or whose size is a lie.
  () => { const b = Buffer.concat([varint([256, 8388608, 8388609, 0x7fffffff, 1][rnd(5)]), bytes(rnd(100))]); return Buffer.concat([start, ack, varint(b.length), b]) },
  () => Buffer.concat([start, bytes(rnd(300))]),
  () => Buffer.concat([Buffer.from([0xfe, 0x01]), bytes(rnd(40))])
]

let sent = 0; let failed = 0
function one () {
  return new Promise(resolve => {
    const s = net.connect({ port, host: '127.0.0.1', localAddress: `127.0.${1 + rnd(250)}.${1 + rnd(250)}` })
    let timer = null
    const end = () => { clearTimeout(timer); s.resetAndDestroy(); resolve() }
    s.on('error', () => { failed += s.connecting ? 1 : 0; end() })
    s.on('close', end)
    s.on('end', end)
    s.on('data', () => {})
    s.on('connect', () => { s.write(kinds[rnd(kinds.length)]()); sent++; timer = setTimeout(end, 25) })
  })
}
await Promise.all(Array.from({ length: width }, async (_, i) => { for (let n = i; n < count; n += width) await one() }))
console.log(JSON.stringify({ sent, failed }))
