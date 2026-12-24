// Reads the text the console prints for `data get`: numbers as numbers, lists as arrays.
export function readSnbt (t, i = 0) {
  const fail = why => { throw new Error(`${why} at ${i} of ${t.slice(Math.max(0, i - 30), i + 30)}`) }
  const space = () => { while (t[i] === ' ') i++ }
  const quoted = () => { const q = t[i++]; let s = ''; while (t[i] !== q) { if (i >= t.length) fail('no end of a text'); if (t[i] === '\\') i++; s += t[i++] } i++; return s }
  const bare = () => { const m = /^[^\s,:;{}[\]"']+/.exec(t.slice(i, i + 200)); if (!m) fail('no word'); i += m[0].length; return m[0] }
  const value = () => {
    space()
    if (t[i] === '{') {
      const v = {}; i++; space()
      while (t[i] !== '}') {
        const key = /["']/.test(t[i]) ? quoted() : bare(); space(); if (t[i++] !== ':') fail('no colon')
        v[key] = value(); space(); if (t[i] === ',') { i++; space() } else if (t[i] !== '}') fail('no end of a compound')
      }
      i++; return v
    }
    if (t[i] === '[') {
      const v = []; i++; const kind = /^[BIL]; ?/.exec(t.slice(i, i + 3)); if (kind) i += kind[0].length
      space(); while (t[i] !== ']') { v.push(value()); space(); if (t[i] === ',') { i++; space() } else if (t[i] !== ']') fail('no end of a list') }
      i++; return v
    }
    if (/["']/.test(t[i])) return quoted()
    const w = bare(), n = /^([-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?)[bBsSlLfFdD]?$/.exec(w)
    return n ? Number(n[1]) : w
  }
  return value()
}
