// Writes pkg/mcnbt/unicode_names.blood from the names Java 25 gives code points.
//   node tools/unicode-names/gen.mjs                writes the table
//   node tools/unicode-names/gen.mjs --cases DIR    writes DIR/unicode_names.tsv, the test's data
// Java: $JAVA, else /usr/lib/jvm/java-25*/bin/java.
import { execFileSync } from 'node:child_process'
import { mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const jdk = readdirSync('/usr/lib/jvm').find((d) => d.startsWith('java-25'))
const java = process.env.JAVA ?? `/usr/lib/jvm/${jdk}/bin/java`
const run = (what, out) => execFileSync(java, [join(here, 'Names.java'), what, out], { stdio: 'inherit' })

const cases = process.argv.indexOf('--cases')
if (cases > 0) {
  run('cases', join(process.argv[cases + 1], 'unicode_names.tsv'))
  process.exit(0)
}

const dir = mkdtempSync(join(tmpdir(), 'names-'))
run('names', join(dir, 'names.tsv'))
const named = readFileSync(join(dir, 'names.tsv'), 'utf8').trimEnd().split('\n').map((l) => l.split('\t'))
rmSync(dir, { recursive: true })

// Names that end in their own code point need only the range they cover.
const ranges = []
const rest = []
for (const [hex, name] of named) {
  const cp = parseInt(hex, 16)
  const tail = cp.toString(16).toUpperCase()
  const head = name.slice(0, -tail.length)
  if (!name.endsWith(tail) || !/[ -]$/.test(head)) { rest.push([cp, name.split(' ')]); continue }
  const last = ranges.at(-1)
  if (last?.head === head && last.last === cp - 1) last.last = cp
  else ranges.push({ head, first: cp, last: cp })
}

// Digits: printable ASCII without the quote.
const DIGITS = Array.from({ length: 95 }, (_, i) => String.fromCharCode(32 + i)).filter((c) => c !== '"').join('')
const BASE = DIGITS.length
const MAX_SHARED = 9

// Each name keeps the words it shares with the one before.
const entries = []
let before = []
let next = 0
for (const [cp, words] of rest) {
  let shared = 0
  while (shared < words.length - 1 && shared < MAX_SHARED && before[shared] === words[shared]) shared++
  entries.push({ skip: cp - next, shared, words: words.slice(shared) })
  before = words
  next = cp + 1
}
const uses = new Map()
for (const e of entries) for (const w of e.words) uses.set(w, (uses.get(w) ?? 0) + 1)
const common = [...uses].sort((a, b) => b[1] - a[1] || (a[0] < b[0] ? -1 : 1)).map(([w]) => w)

// How many first digits stand for a word alone, and how many begin a word of two digits.
let best = null
for (let one = 0; one < BASE; one++) {
  for (let two = 0; one + two < BASE; two++) {
    const room = one + two * BASE + (BASE - one - two) * BASE * BASE
    if (room < common.length) continue
    let size = 0
    common.forEach((w, i) => { size += uses.get(w) * (i < one ? 1 : i < one + two * BASE ? 2 : 3) })
    if (!best || size < best.size) best = { one, two, size }
  }
}
const { one, two } = best
const groups = [common.slice(0, one), common.slice(one, one + two * BASE), common.slice(one + two * BASE)]
const ids = new Map()
let id = 0
const dictionary = groups.map((group) => {
  let out = ''
  let prev = ''
  for (const w of group.sort()) {
    if (!/^[A-Z0-9()-]+$/.test(w)) throw new Error(`word ${w}`)
    let k = 0
    while (k < 25 && k < w.length && w[k] === prev[k]) k++
    out += String.fromCharCode(97 + k) + w.slice(k)
    prev = w
    ids.set(w, id++)
  }
  return out
})

const digits = (v, n) => (n === 0 ? '' : digits(Math.floor(v / BASE), n - 1) + DIGITS[v % BASE])
const word = (w) => {
  const v = ids.get(w)
  if (v < one) return digits(v, 1)
  if (v < one + two * BASE) return digits(one * BASE + (v - one), 2)
  return digits((one + two) * BASE * BASE + (v - one - two * BASE), 3)
}
const shapes = [...new Set(entries.map((e) => `${e.shared},${e.words.length}`))].sort()
if (shapes.length + 1 > BASE) throw new Error('too many shapes')
let packed = ''
for (const e of entries) {
  if (e.skip > 0) {
    if (e.skip >= BASE ** 3) throw new Error('gap')
    packed += DIGITS[BASE - 1] + digits(e.skip, 3)
  }
  packed += DIGITS[shapes.indexOf(`${e.shared},${e.words.length}`)] + e.words.map(word).join('')
}
for (const s of [...dictionary, packed]) if (s.includes('"')) throw new Error('quote')

const notice = readFileSync(join(here, 'UNICODE-LICENSE.txt'), 'utf8').trimEnd().split('\n').map((l) => `// ${l}`.trimEnd()).join('\n')
writeFileSync(join(here, '../../pkg/mcnbt/unicode_names.blood'), `// The names Java's \`Character.getName\` gives code points, from JDK 25, which has Unicode 16.0's.
// Written by tools/unicode-names/gen.mjs: don't edit it. \`unicode_lookup.blood\` reads it.
//
// The names are the Unicode Character Database's, under this notice:
//
${notice}
namespace mcnbt

/// Names that end in their own code point in hex: what stands before it, the first and the last.
priv const NAME_RANGES: [(str, u32, u32); ${ranges.length}] = [
${ranges.map((r) => `    ("${r.head}", ${r.first}, ${r.last}),`).join('\n')}
]

/// The words of all other names, in three groups by how often they are used, each group sorted. A
/// word is a letter from \`a\` for how much it shares with the one before, then its own rest.
priv const NAME_WORDS: [str; 3] = [
${dictionary.map((d) => `    r#"${d}"#,`).join('\n')}
]

/// Words below this number are written with one digit.
priv const NAME_ONE_DIGIT: u32 = ${one}

/// This many first digits after those begin a word of two digits, the others one of three.
priv const NAME_TWO_DIGITS: u32 = ${two}

/// What the first digit of a name means: how many words it shares with the name before, and how
/// many of its own follow.
priv const NAME_SHAPES: [(u8, u8); ${shapes.length}] = [
${shapes.map((s) => `(${s.replace(',', ', ')})`).reduce((lines, s) => {
  if (lines.at(-1).length + s.length > 100) lines.push('   ')
  lines[lines.length - 1] += ` ${s},`
  return lines
}, ['   ']).join('\n')}
]

/// The names in the order of their code points: a shape, then the words. The last digit there is
/// comes before a gap in the code points, with three digits for its size.
priv const NAMES: str = r#"${packed}"#
`)
console.log(`${ranges.length} ranges, ${rest.length} names, ${common.length} words, ${dictionary.join('').length} + ${packed.length} bytes`)
