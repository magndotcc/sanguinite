#!/usr/bin/env node
// Packs vanilla's recorded scenes for replay.mjs: prepare.mjs SCENES_DIR RECORDINGS_DIR BLOCKS_JSON OUT.json.gz
// SCENES_DIR has what gen_scenes.py wrote with LIVE=1, RECORDINGS_DIR what CommandOps made of it.
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { parse, print } from './nbt.mjs'

const [scenesDir, logsDir, blocksFile, out] = process.argv.slice(2)
const states = []
for (const [name, b] of Object.entries(JSON.parse(fs.readFileSync(blocksFile, 'utf8')))) {
  for (const s of b.states) states[s.id] = name + (s.properties ? `[${Object.entries(s.properties).map(([k, v]) => `${k}=${v}`).join(',')}]` : '')
}
const unescape = s => s.replace(/\\([\\tnr])/g, (_, c) => ({ '\\': '\\', t: '\t', n: '\n', r: '\r' })[c])
const words = {}
const tests = []
for (const l of fs.readFileSync(path.join(logsDir, 'names.tsv'), 'utf8').split('\n')) {
  const f = l.split('\t')
  if (f[0] === 'text') words[f[1]] = unescape(f[2] ?? '')
  if (f[0] === 'gametest' || f[0] === 'environment') tests.push([f[0], f[1], unescape(f[2])])
}

/// `Inventory` and `getSlot` numbers as /item calls them.
function slotName (n) {
  if (n < 36) return `container.${n}`
  if (n >= 200 && n < 227) return `enderchest.${n - 200}`
  return { 98: 'weapon.mainhand', 99: 'weapon.offhand', 100: 'armor.feet', 101: 'armor.legs', 102: 'armor.chest', 103: 'armor.head', 105: 'armor.body', 106: 'saddle', 499: 'player.cursor', 500: 'player.crafting.0', 501: 'player.crafting.1', 502: 'player.crafting.2', 503: 'player.crafting.3' }[n]
}
/// `{id, count, components}` as an argument of /item: `id[component=value] count`.
function itemArgument (snbt) {
  const m = parse(snbt)[1]
  const parts = [...(m.get('components')?.[1] ?? [])].map(([k, v]) => k.startsWith('!') ? k : `${k}=${print(v)}`)
  return `${m.get('id')[1]}${parts.length ? `[${parts.join(',')}]` : ''} ${m.get('count')?.[1] ?? 1}`
}

const uuidOf = (hi, lo) => { const h = (BigInt(`0x${hi}`) << 64n | BigInt(`0x${lo}`)).toString(16).padStart(32, '0'); return h.replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, '$1-$2-$3-$4-$5') }
const scenes = []
for (const file of fs.readdirSync(scenesDir).filter(f => f.endsWith('.txt')).sort()) {
  const group = file.replace('.txt', '')
  const log = fs.readFileSync(path.join(logsDir, `${group}.log`), 'utf8').split('\n')
  const texts = fs.readFileSync(path.join(scenesDir, file), 'utf8').split('\n')
  const told = []
  for (const l of log) {
    if (/^scene /.test(l)) { told.push({ beings: [], runs: [], blocks: new Map() }); continue }
    const s = told.at(-1), f = l.split('\t'), kind = f[0]
    if (!s) continue
    if (/^[:~]e$/.test(kind) && f[2] !== '-' && !s.beings[f[1]]) s.beings[f[1]] = uuidOf(f[16], f[17])
    else if (/^[:~]b$/.test(kind)) s.blocks.set(f.slice(1, 5).join(' '), { state: Number(f[5]), during: s.runs.length > 0 })
    else if (kind === 'run') s.runs.push({ who: f[1], text: unescape(f[3]), tell: [], chat: [], draws: [], end: null })
    else if (kind === 'tell' && s.runs.length) s.runs.at(-1).tell.push([f[1], unescape(f[2]), f[3] === 'overlay'])
    else if (kind === 'chat' && s.runs.length) s.runs.at(-1).chat.push(f.slice(1, 7).map(unescape))
    else if (kind === 'rand' && s.runs.length) s.runs.at(-1).draws.push(`below ${f[1]} ${f[2].slice(2)}`)
    else if (kind === 'randlong' && s.runs.length) s.runs.at(-1).draws.push(`long ${f[1].slice(2)}`)
    else if (kind === 'randseed' && s.runs.length && /(^|run )spreadplayers /.test(s.runs.at(-1).text)) s.runs.at(-1).draws.push(`seed ${f[1].slice(2)}`)
    // The stand-in for a world says at random whether a feature found its place.
    else if (kind === 'feature' && f.at(-1) === '= 0' && s.runs.length) s.runs.at(-1).refused = true
    else if (kind === 'end' && s.runs.length) s.runs.at(-1).end ??= f[1]
  }
  let n = -1, scene
  for (const l of texts) {
    const w = l.split(' ')
    if (w[0] === 'scene') {
      const r = told[++n]
      scene = { name: w[1], group, players: [], beings: r.beings, setup: [], functions: {}, tags: {}, flags: {}, runs: r.runs }
      scene.blocks = [...r.blocks].filter(([, b]) => b.during).map(([at, b]) => [at, states[b.state]])
      scenes.push(scene)
    } else if (w[0] === 'player') scene.players.push({ name: w[1], dim: Number(w[2]), at: w.slice(3, 6).map(Number), turn: w.slice(6, 8).map(Number), mode: Number(w[8]), level: Number(w[9]) })
    else if (w[0] === 'entity') scene.setup.push({ do: 'entity', type: w[1], dim: Number(w[2]), at: w.slice(3, 6).map(Number), nbt: w.slice(6).join(' '), being: scene.players.length + scene.setup.filter(s => s.do === 'entity').length })
    else if (w[0] === 'block') scene.setup.push({ do: 'block', dim: Number(w[1]), at: w.slice(2, 5).join(' '), state: w[5] })
    else if (w[0] === 'floor') scene.setup.push({ do: 'fill', dim: Number(w[1]), box: `${w[2]} ${w[6]} ${w[3]} ${w[4]} ${w[6]} ${w[5]}`, state: w[7] })
    else if (w[0] === 'slot') scene.setup.push({ do: 'slot', being: Number(w[1]), slot: slotName(Number(w[2])), item: itemArgument(w.slice(3).join(' ')), stack: w.slice(3).join(' ') })
    else if (w[0] === 'put') scene.setup.push({ do: 'put', at: w.slice(1, 4).join(' '), slot: `container.${w[4]}`, item: itemArgument(w.slice(5).join(' ')), stack: w.slice(5).join(' ') })
    else if (w[0] === 'function') scene.functions[w[1]] = w.slice(2).join(' ').split('|')
    else if (w[0] === 'functiontag') scene.tags[w[1]] = w.slice(2)
    else if (w[0] === 'set') scene.flags[w[1]] = w[2]
  }
  // What a step between commands changed is told with the setup: such scenes have it before the first command that follows.
  for (const s of scenes.filter(s => s.group === group)) for (const r of s.runs) if (r.end === null) throw new Error(`${s.name}: no end of ${r.text}`)
}
// Steps between the commands keep their place.
for (const file of new Set(scenes.map(s => s.group))) {
  const texts = fs.readFileSync(path.join(scenesDir, `${file}.txt`), 'utf8').split('\n')
  let scene, runs = 0, steps = 0
  for (const l of texts) {
    if (l.startsWith('scene ')) { scene = scenes.find(s => s.name === l.split(' ')[1]); runs = steps = 0 } else if (l.startsWith('as ')) runs++
    else if (/^(entity|block|floor|slot|put) /.test(l)) scene.setup[steps++].before = runs
  }
}
fs.writeFileSync(out, zlib.gzipSync(JSON.stringify({ words, tests, scenes })))
console.log(`${scenes.length} scenes, ${scenes.reduce((n, s) => n + s.runs.length, 0)} commands -> ${out}`)
