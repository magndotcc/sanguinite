// How a client turns to a place: `Entity.lookAt` with the game's own `Mth.atan2`, to the last bit.
const bits = new DataView(new ArrayBuffer(8))
const toBits = x => { bits.setFloat64(0, x); return bits.getBigInt64(0) }
const ofBits = i => { bits.setBigInt64(0, i); return bits.getFloat64(0) }
const BIAS = ofBits(4805340802404319232n), DEGREES = Math.fround(180 / Math.fround(Math.PI))
const ARCS = Array.from({ length: 257 }, (_, i) => Math.asin(i / 256)), COSINES = ARCS.map(a => Math.cos(a))

function atan2 (y, x) {
  const d2 = x * x + y * y, up = y < 0, left = x < 0
  y = Math.abs(y); x = Math.abs(x)
  const steep = y > x
  if (steep) [x, y] = [y, x]
  let r = ofBits(6910469410427058090n - (toBits(d2) >> 1n))
  r *= 1.5 - 0.5 * d2 * r * r
  x *= r; y *= r
  const yp = BIAS + y, i = Number(BigInt.asIntN(32, toBits(yp)))
  const sd = y * COSINES[i] - x * (yp - BIAS)
  let t = ARCS[i] + (6 + sd * sd) * sd * 0.16666666666666666
  if (steep) t = Math.PI / 2 - t
  if (left) t = Math.PI - t
  return up ? -t : t
}
function wrap (a) { a = Math.fround(a % 360); if (a >= 180) a -= 360; if (a < -180) a += 360; return Math.fround(a) }

/// The turn, `{ yaw, pitch }`, that looks from `from` to `to`, both `{ x, y, z }`.
export function lookAt (from, to) {
  const x = to.x - from.x, y = to.y - from.y, z = to.z - from.z
  return { yaw: wrap(Math.fround(Math.fround(atan2(z, x) * DEGREES) - 90)), pitch: wrap(Math.fround(-(atan2(y, Math.sqrt(x * x + z * z)) * DEGREES))) }
}
