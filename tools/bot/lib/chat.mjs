// Signed chat as the 26.4.1 client does it: a session with a key Mojang signed, a chain of
// signatures, and the account of the messages it has seen.
import crypto from 'crypto'
import { Writer } from './wire.mjs'

const i64 = v => { const b = Buffer.alloc(8); b.writeBigInt64BE(BigInt(v)); return b }
const i32 = v => { const b = Buffer.alloc(4); b.writeInt32BE(v); return b }
const uuid = s => Buffer.from(s.replaceAll('-', ''), 'hex')

/** A pair of RSA keys: `der` is what goes over the wire. */
export function newRsa () {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 })
  return { privateKey, publicKey, der: publicKey.export({ type: 'spki', format: 'der' }) }
}

/** `ProfilePublicKey.Data` for `player`, signed by `services`. */
export function certify (services, player, key, expires = Date.now() + 86400000) {
  const payload = Buffer.concat([uuid(player), i64(expires), key.der])
  return { expires, der: key.der, signature: crypto.sign('sha1', payload, services.privateKey) }
}

/** The bytes under a message's signature, `PlayerChatMessage.updateSignature`. */
export function signedBytes ({ sender, session, index, salt, time, content, seen }) {
  const text = Buffer.from(content, 'utf8')
  return Buffer.concat([i32(1), uuid(sender), uuid(session), i32(index), i64(salt), i64(Math.floor(Number(time) / 1000)), i32(text.length), text, i32(seen.length), ...seen])
}

export function verifyMessage (publicKey, m) { return crypto.verify('sha256', signedBytes(m), publicKey, m.signature) }

/** `LastSeenMessages.computeChecksum`. */
export function seenChecksum (seen) {
  let sum = 1
  for (const s of seen) {
    let one = 1
    for (const b of s) one = (Math.imul(31, one) + (b << 24 >> 24)) | 0
    sum = (Math.imul(31, sum) + one) | 0
  }
  return (sum << 24 >> 24) || 1
}

/** One client's chat state. `receive` every decoded player_chat, in order. */
export class ChatClient {
  constructor (player, key = newRsa()) {
    this.player = player; this.key = key; this.session = crypto.randomUUID(); this.index = 0
    this.window = Array(20).fill(null); this.offset = 0; this.last = null
    this.cache = Array(128).fill(null)
  }

  sessionUpdate (certificate) {
    const w = new Writer(); w.raw(uuid(this.session)); w.i64(BigInt(certificate.expires)); w.byteArray(certificate.der); w.byteArray(certificate.signature)
    return w
  }

  /** Returns the message with its last-seen numbers resolved; throws when one is unknown. */
  receive (m) {
    const seen = m.seen.map(s => {
      const full = s.full ?? this.cache[s.id]
      if (!full) throw new Error(`the server used signature number ${s.id}, which this client doesn't have`)
      return full
    })
    if (m.signature) {
      const queue = [...seen, m.signature]; const fresh = new Set(queue.map(s => s.toString('latin1')))
      for (let i = 0; queue.length && i < 128; i++) {
        const old = this.cache[i]; this.cache[i] = queue.pop()
        if (old && !fresh.has(old.toString('latin1'))) queue.unshift(old)
      }
      if (!this.last?.equals(m.signature)) { this.window.shift(); this.window.push(m.signature); this.offset++; this.last = m.signature }
    }
    return { ...m, seen }
  }

  /** The body of a chat packet. `change` may spoil it after signing. */
  message (content, { time = Date.now(), change = {}, sign = true } = {}) {
    const seen = this.window.filter(s => s); const salt = crypto.randomBytes(8).readBigInt64BE()
    const signature = sign ? crypto.sign('sha256', signedBytes({ sender: this.player, session: this.session, index: this.index++, salt, time, content, seen }), this.key.privateKey) : null
    const bits = Buffer.alloc(3); this.window.forEach((s, i) => { if (s) bits[i >> 3] |= 1 << (i & 7) })
    const m = { content, time, salt, signature, offset: this.offset, bits, checksum: seenChecksum(seen), ...change }
    this.offset = 0
    const w = new Writer(); w.string(m.content, 256); w.i64(BigInt(m.time)); w.i64(m.salt); w.bool(!!m.signature); if (m.signature) w.raw(m.signature)
    w.varint(m.offset); w.raw(m.bits); w.i8(m.checksum)
    return w
  }

  /** The body of chat_ack for everything received since the last message. */
  acknowledge () { const w = new Writer(); w.varint(this.offset); this.offset = 0; return w }
}
