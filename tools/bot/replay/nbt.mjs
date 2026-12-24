// NBT with its number types kept: read from a packet or from SNBT, and written in one canonical form to be compared.
// A tag is [type, value]: b s i l f d (numbers), S (string), L (list), C (Map), B I J (arrays).
import { Reader } from '../lib/wire.mjs'

function readText (r) { const n = r.u16(); r.need(n); const b = r.buf.subarray(r.pos, r.pos + n); r.pos += n; return mutf(b) }
function mutf (b) {
  let s = ''
  for (let i = 0; i < b.length;) {
    const c = b[i]
    if (c < 0x80) { s += String.fromCharCode(c); i++ } else if ((c & 0xE0) === 0xC0) { s += String.fromCharCode((c & 31) << 6 | b[i + 1] & 63); i += 2 } else { s += String.fromCharCode((c & 15) << 12 | (b[i + 1] & 63) << 6 | b[i + 2] & 63); i += 3 }
  }
  return s
}

/// Reads network NBT: the type, then the value without a name.
export function readTag (r) {
  const value = type => {
    switch (type) {
      case 1: return ['b', r.i8()]
      case 2: return ['s', r.i16()]
      case 3: return ['i', r.i32()]
      case 4: return ['l', r.i64()]
      case 5: return ['f', r.f32()]
      case 6: return ['d', r.f64()]
      case 7: return ['B', Array.from({ length: r.i32() }, () => r.i8())]
      case 8: return ['S', readText(r)]
      case 9: { const kind = r.u8(); return ['L', Array.from({ length: r.i32() }, () => value(kind)).map(unwrap)] }
      case 10: { const m = new Map(); for (let kind; (kind = r.u8());) { const key = readText(r); m.set(key, value(kind)) } return ['C', m] }
      case 11: return ['I', Array.from({ length: r.i32() }, () => r.i32())]
      case 12: return ['J', Array.from({ length: r.i32() }, () => r.i64())]
      default: throw new Error(`NBT of type ${type}`)
    }
  }
  return value(r.u8())
}
/// Lists of mixed kinds travel as compounds with one nameless entry.
function unwrap (t) { return t[0] === 'C' && t[1].size === 1 && t[1].has('') ? t[1].get('') : t }

export const tagOf = payload => readTag(new Reader(payload))

/// Reads the SNBT that the recordings hold.
export function parse (s) {
  let i = 0
  const space = () => { while (s[i] === ' ' || s[i] === '\n') i++ }
  const quoted = () => {
    const q = s[i++]; let t = ''
    while (s[i] !== q) {
      if (i >= s.length) throw new Error(`no end of string in ${s.slice(0, 80)}`)
      if (s[i] !== '\\') { t += s[i++]; continue }
      const c = s[i + 1]; i += 2
      if (c === 'n') t += '\n'; else if (c === 't') t += '\t'; else if (c === 'r') t += '\r'; else if (c === 'b') t += '\b'; else if (c === 'f') t += '\f'; else if (c === 's') t += ' '
      else if (c === 'x') { t += String.fromCharCode(parseInt(s.slice(i, i + 2), 16)); i += 2 } else if (c === 'u') { t += String.fromCharCode(parseInt(s.slice(i, i + 4), 16)); i += 4 } else t += c
    }
    i++
    return t
  }
  const word = () => { const m = /[^,:{}[\]\s"';]*/y; m.lastIndex = i; const w = m.exec(s)[0]; i += w.length; return w }
  const plain = w => {
    const m = /^([-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?|[-+]?Infinity|NaN)([bslfdBSLFD]?)$/.exec(w)
    if (m) {
      const k = m[2].toLowerCase() || (/^[-+]?\d+$/.test(m[1]) ? 'i' : 'd')
      return [k, k === 'l' ? BigInt(m[1]) : k === 'f' ? Math.fround(Number(m[1])) : Number(m[1])]
    }
    return w === 'true' ? ['b', 1] : w === 'false' ? ['b', 0] : ['S', w]
  }
  const value = () => {
    space()
    if (s[i] === '{') {
      const m = new Map(); i++; space()
      while (s[i] !== '}') {
        if (i >= s.length) throw new Error(`no end of compound in ${s.slice(0, 80)}`)
        const key = s[i] === '"' || s[i] === "'" ? quoted() : word()
        space(); if (s[i++] !== ':') throw new Error(`no colon at ${i} in ${s.slice(0, 80)}`)
        m.set(key, value()); space()
        if (s[i] === ',') { i++; space() }
      }
      i++
      return ['C', m]
    }
    if (s[i] === '[') {
      const kind = /^\[([BIL]);/.exec(s.slice(i, i + 3))?.[1]
      const l = []; i += kind ? 3 : 1; space()
      while (s[i] !== ']') {
        if (i >= s.length) throw new Error(`no end of list in ${s.slice(0, 80)}`)
        l.push(value()); space()
        if (s[i] === ',') { i++; space() }
      }
      i++
      return kind ? [{ B: 'B', I: 'I', L: 'J' }[kind], l.map(x => x[1])] : ['L', l]
    }
    if (s[i] === '"' || s[i] === "'") return ['S', quoted()]
    return plain(word())
  }
  const v = value(); space()
  if (i !== s.length) throw new Error(`more after the end of ${s.slice(0, 80)}`)
  return v
}

const SUFFIX = { b: 'b', s: 's', i: '', l: 'L', f: 'f', d: 'd' }
/// One line that is equal for equal tags; names are sorted.
export function print (t) {
  switch (t[0]) {
    case 'S': return JSON.stringify(t[1])
    case 'L': return `[${t[1].map(print).join(',')}]`
    case 'C': return `{${[...t[1]].sort((a, b) => a[0] < b[0] ? -1 : 1).map(([k, v]) => `${/^[\w.+-]+$/.test(k) ? k : JSON.stringify(k)}:${print(v)}`).join(',')}}`
    case 'B': case 'I': case 'J': return `[${t[0] === 'J' ? 'L' : t[0]};${t[1].join(',')}]`
    default: return `${Object.is(t[1], -0) ? '-0' : t[1]}${SUFFIX[t[0]]}`
  }
}
