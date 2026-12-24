// What a text component says in English, as the console and RCON show it (`Component.getString`).
let words = {}
export const setWords = w => { words = w }
const get = (m, k) => m.get(k)
export function plain (t) {
  if (t[0] === 'S') return t[1]
  if (t[0] === 'L') return t[1].map(plain).join('')
  if (t[0] !== 'C') return t[0] === 'b' && false ? '' : number(t)
  const m = t[1]
  let s = ''
  if (get(m, 'text')) s = plain(get(m, 'text'))
  else if (get(m, 'translate')) {
    const key = get(m, 'translate')[1], given = (get(m, 'with')?.[1] ?? []).map(plain)
    s = filled(words[key] ?? get(m, 'fallback')?.[1] ?? key, given)
  } else if (get(m, 'keybind')) s = words[get(m, 'keybind')[1]] ?? get(m, 'keybind')[1]
  else if (get(m, 'selector')) s = get(m, 'selector')[1]
  for (const x of get(m, 'extra')?.[1] ?? []) s += plain(x)
  return s
}
const number = t => String(t[1])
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
