// AES-128-CFB8 stream cipher and the 26.4 X25519 SessionKeys derivation.
import crypto from 'crypto'

export class Cfb8 {
  constructor (key, iv, decrypt) {
    if (key.length !== 16 || iv.length !== 16) throw new Error('AES-128-CFB8 needs 16-byte key and IV')
    this.decrypt = decrypt
    try {
      const c = decrypt ? crypto.createDecipheriv('aes-128-cfb8', key, iv) : crypto.createCipheriv('aes-128-cfb8', key, iv)
      c.setAutoPadding(false)
      this.stream = c
      this.direct = true
    } catch {
      // Fallback: one AES-128-ECB block per byte.
      this.direct = false
      this.ecb = crypto.createCipheriv('aes-128-ecb', key, null)
      this.ecb.setAutoPadding(false)
      this.shift = Buffer.from(iv)
    }
  }
  update (data) {
    if (data.length === 0) return Buffer.alloc(0)
    if (this.direct) return this.stream.update(data)
    const out = Buffer.allocUnsafe(data.length)
    for (let i = 0; i < data.length; i++) {
      const ks = this.ecb.update(this.shift)
      const b = data[i] ^ ks[0]
      out[i] = b
      this.shift.copy(this.shift, 0, 1)
      this.shift[15] = this.decrypt ? data[i] : b
    }
    return out
  }
}

export function newX25519 () {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('x25519')
  const der = publicKey.export({ type: 'spki', format: 'der' })
  return { privateKey, publicKey, der: Buffer.from(der) }
}

export function x25519DerFromRaw (raw32) {
  const prefix = Buffer.from('302a300506032b656e032100', 'hex')
  return Buffer.concat([prefix, Buffer.from(raw32)])
}

export function x25519Shared (ownPrivateKey, peerDer44) {
  if (!Buffer.isBuffer(peerDer44) || peerDer44.length !== 44) throw new Error('X25519 public key must be 44-byte SPKI DER')
  const prefix = Buffer.from('302a300506032b656e032100', 'hex')
  if (!peerDer44.subarray(0, 12).equals(prefix)) throw new Error('bad X25519 SPKI header')
  const keyObj = crypto.createPublicKey({ key: peerDer44, format: 'der', type: 'spki' })
  return crypto.diffieHellman({ privateKey: ownPrivateKey, publicKey: keyObj })
}

function hkdfExtract (salt, ikm) {
  return crypto.createHmac('sha256', salt).update(ikm).digest()
}
function hkdfExpand (prk, info, len) {
  const infoBuf = Buffer.from(info, 'utf8')
  const out = []
  let prev = Buffer.alloc(0)
  let counter = 1
  while (Buffer.concat(out).length < len) {
    prev = crypto.createHmac('sha256', prk).update(Buffer.concat([prev, infoBuf, Buffer.from([counter++])])).digest()
    out.push(prev)
  }
  return Buffer.concat(out).subarray(0, len)
}
function be64 (v) {
  const b = Buffer.alloc(8); b.writeBigInt64BE(BigInt(v)); return b
}
function be32 (v) {
  const b = Buffer.alloc(4); b.writeInt32BE(Number(v) | 0); return b
}

export class SessionKeys {
  constructor (fields) { Object.assign(this, fields) }

  // Client side (side B) derivation from a server ClientboundKey packet.
  static deriveClient (protocolVersion, salt, shouldAuthenticate, clientKey, clientName, serverKeyDer, serverName) {
    const shared = x25519Shared(clientKey.privateKey, serverKeyDer)
    const hkdfSalt = Buffer.concat([
      be64(salt),
      be64(3195254534265565831n),
      be64(8302438179253405948n),
      be64(6794457759077931664n)
    ])
    const prk = hkdfExtract(hkdfSalt, shared)
    const aName = serverName
    const bName = clientName
    const connParams = `a=${aName};b=${bName};protocol=${protocolVersion}`
    const authParams = `a=${aName};b=${bName}`
    const streamAToB = hkdfExpand(prk, `a_to_b;${connParams}`, 16)
    const streamBToA = hkdfExpand(prk, `b_to_a;${connParams}`, 16)
    const authSignature = hkdfExpand(prk, `authenticate;${authParams}`, 32)
    const integritySignature = hkdfExpand(prk, `verify;${authParams}`, 32)
    return new SessionKeys({
      protocolVersion, salt, shouldAuthenticate,
      peerAName: aName, peerAKeyDer: Buffer.from(serverKeyDer),
      peerBName: bName, peerBKeyDer: Buffer.from(clientKey.der),
      streamAToB: Buffer.from(streamAToB), streamBToA: Buffer.from(streamBToA),
      authSignature: Buffer.from(authSignature), integritySignature: Buffer.from(integritySignature)
    })
  }

  integrityDigest () {
    const msg = Buffer.concat([
      be32(this.protocolVersion), Buffer.from([43]),
      be64(this.salt), Buffer.from([43]),
      Buffer.from([this.shouldAuthenticate ? 1 : 2]), Buffer.from([43]),
      Buffer.from(this.peerAName, 'utf8'), Buffer.from([43]),
      this.peerAKeyDer, Buffer.from([43]),
      Buffer.from(this.peerBName, 'utf8'), Buffer.from([43]),
      this.peerBKeyDer
    ])
    return crypto.createHmac('sha256', this.integritySignature).update(msg).digest()
  }
}

// Java Arrays.hashCode(byte[]) seeded into java.util.Random, then two 16-byte draws.
export function ivPair (seed) {
  let hash = 1
  for (const b of seed) {
    const signed = b < 128 ? b : b - 256
    hash = (Math.imul(hash, 31) + signed) | 0
  }
  const mask = (1n << 48n) - 1n
  let state = (BigInt.asUintN(64, BigInt(hash)) ^ 0x5DEECE66Dn) & mask
  const nextBytes = (len) => {
    const out = Buffer.alloc(len)
    let at = 0
    while (at < len) {
      state = (state * 0x5DEECE66Dn + 0xBn) & mask
      let rnd = Number((state >> 16n) & 0xffffffffn) >>> 0
      for (let k = 0; k < 4 && at < len; k++) {
        out[at++] = rnd & 0xff
        rnd >>>= 8
      }
    }
    return out
  }
  return { serverToClient: nextBytes(16), clientToServer: nextBytes(16) }
}

export function md5 (buf) { return crypto.createHash('md5').update(buf).digest() }
