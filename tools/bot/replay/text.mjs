// What a text component says in English, as the console and RCON show it (`Component.getString`).
let words = {}
export const setWords = w => { words = w }
const get = (m, k) => m.get(k)
export function plain (t) {
  if (t[0] === 'S') return t[1]
  if (t[0] === 'L') return t[1].map(plain).join('')
  if (t[0] !== 'C') return number(t)
  const m = t[1]
  let s = ''
  if (get(m, 'text')) s = plain(get(m, 'text'))
  else if (get(m, 'translate')) {
    const key = get(m, 'translate')[1], given = (get(m, 'with')?.[1] ?? []).map(plain)
    s = filled(words[key] ?? get(m, 'fallback')?.[1] ?? key, given)
  } else if (get(m, 'keybind')) s = get(m, 'keybind')[1] // `KeybindResolver`: only a client knows the keys
  else if (get(m, 'selector')) s = get(m, 'selector')[1]
  for (const x of get(m, 'extra')?.[1] ?? []) s += plain(x)
  return s
}
/// As Java's `toString` of the number: fractions always have a point, and an exponent from ten million on.
function number (t) {
  const v = t[1]
  if (t[0] !== 'f' && t[0] !== 'd') return String(v)
  if (!Number.isFinite(v)) return Number.isNaN(v) ? 'NaN' : v < 0 ? '-Infinity' : 'Infinity'
  if (v === 0) return Object.is(v, -0) ? '-0.0' : '0.0'
  let s = String(v)
  if (t[0] === 'f') for (let n = 1; n < 10; n++) { const x = Number(v.toPrecision(n)); if (Math.fround(x) === v) { s = String(x); break } }
  const size = Math.abs(v)
  if (size >= 1e-3 && size < 1e7) return s.includes('.') ? s : `${s}.0`
  const [m, e] = Number(s).toExponential().split('e')
  return `${m.includes('.') ? m : `${m}.0`}E${Number(e)}`
}
/// `TranslatableContents.decompose`; a form it does not know shows the text as it is.
function filled (form, given) {
  let out = '', next = 0, at = 0
  const part = /%(?:(\d+)\$)?([A-Za-z%]|$)/g
  for (let m; (m = part.exec(form));) {
    out += form.slice(at, m.index); at = part.lastIndex
    if (m[2] === '%' && m[0] === '%%') { out += '%'; continue }
    if (m[2] !== 's') return form
    const i = m[1] ? Number(m[1]) - 1 : next++
    if (i < 0 || i >= given.length) return form
    out += given[i]
  }
  const rest = form.slice(at)
  return rest.includes('%') ? form : out + rest
}
