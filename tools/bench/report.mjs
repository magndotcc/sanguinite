// Turns the raw results of measure.mjs into tables: report.mjs RESULTS.jsonl[,MORE.jsonl] [docs/BENCHMARKS.md]
// Every cell is the median of the runs with the lowest and highest in brackets. With a document given, the
// part between its two "measured" marks is replaced. What bmc loses at comes first.
import fs from 'fs'
import { checked } from './valid.mjs'

const rows = process.argv[2].split(',').flatMap(f => fs.readFileSync(f, 'utf8').split('\n').filter(Boolean).map(l => checked(JSON.parse(l))))
const machine = rows.find(r => r.what === 'machine'); const servers = [...new Map(rows.filter(r => r.what === 'server').map(r => [r.name, r])).values()]
const names = [...new Set(servers.map(s => s.name))]; const US = 'bmc'
const median = v => { const s = [...v].sort((a, b) => a - b); const m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2 }
const digits = x => x === 0 ? '0' : Math.abs(x) >= 100 ? Math.round(x).toLocaleString('en-US') : Math.abs(x) >= 10 ? x.toFixed(1) : x.toFixed(2)

// [group, label, better ('less', 'more' or '' for neither), which rows, value, where it counts as a loss]
const MB = 1 << 20
const load = (n, mode) => r => r.what === 'load' && r.bots === n && r.mode === mode
const measures = [
  ['Size and start', 'Program and data files, MB', 'less', r => r.what === 'server', r => r.bytes / MB],
  ['Size and start', 'First start in an empty folder until it answers, ms', 'less', r => r.what === 'start', r => r.freshMs],
  ['Size and start', 'Start with the world there, ms', 'less', r => r.what === 'start', r => r.againMs],
  ['Nobody online', 'Memory (PSS), MB', 'less', r => r.what === 'idle', r => r.memory.pss],
  ['Nobody online', 'CPU, % of one processor', 'less', r => r.what === 'idle', r => r.cpuPercent],
  ['200 bots join at once', 'Joins per second', 'more', r => r.what === 'join', r => r.joinsPerSecond],
  ['200 bots join at once', 'Median time to be in the world, ms', 'less', r => r.what === 'join', r => r.joinMsMedian],
  ['200 bots join at once', 'Until the last one has every chunk, ms', 'less', r => r.what === 'join', r => r.allChunksMs],
  ['200 bots join at once', 'CPU per join with its chunks, ms', 'less', r => r.what === 'join', r => r.cpuMsPerJoin],
  ['200 bots join at once', 'KB sent per join with its chunks', 'less', r => r.what === 'join', r => r.kbEach],
  ['200 bots join at once', 'Peak memory, MB', 'less', r => r.what === 'join', r => r.peakMb],
  ['One chunk of the flat world on the wire', 'Bytes sent', 'less', r => r.what === 'packets', r => r.chunkBytes],
  ['One chunk of the flat world on the wire', 'Bytes before compression', '', r => r.what === 'packets', r => r.chunkWhole],
  ['One chunk of the flat world on the wire', 'Layers of sky light in it (2,048 bytes each)', '', r => r.what === 'packets', r => r.skyLayers],
  ['Three towns, 48 players who play', 'Time per tick, P50, ms', 'less', r => r.what === 'town' && !r.broke, r => r.tickP50],
  ['Three towns, 48 players who play', 'Time per tick, P95, ms', 'less', r => r.what === 'town' && !r.broke, r => r.tickP95],
  ['Three towns, 48 players who play', 'CPU, % of one processor', 'less', r => r.what === 'town' && !r.broke, r => r.cpuPercent],
  ['Three towns, 48 players who play', 'Memory (RSS), MB', 'less', r => r.what === 'town' && !r.broke, r => r.memory.rss],
  ['Three towns, 48 players who play', 'KB sent per player and second', 'less', r => r.what === 'town' && !r.broke, r => r.kbPerBotSecond],
  ['Generating normal terrain for one player, view 32', 'Chunks per second', 'more', r => r.what === 'chunks', r => r.perSecond],
  ['Generating normal terrain for one player, view 32', 'CPU per chunk, ms', 'less', r => r.what === 'chunks', r => r.cpuMsPerChunk],
  ['Generating normal terrain for one player, view 32', 'KB sent per chunk', 'less', r => r.what === 'chunks', r => r.kbPerChunk],
  ['Generating normal terrain for one player, view 32', 'Peak memory, MB', 'less', r => r.what === 'chunks', r => r.peakMb]
]
for (const kind of new Set(rows.filter(r => r.what === 'tiles' && r.kind).map(r => r.kind))) {
  const is = r => r.what === 'tiles' && r.kind === kind; const g = 'Block entities near one player: 2,000 hoppers in chains, 500 furnaces, 200 spawners, 300 hives'
  measures.push([g, `Tick with ${kind}, ms`, '', is, r => r.tickMs], [g, `Tick with ${kind}, 99th percentile, ms`, '', is, r => r.tickP99], [g, `CPU of all threads per tick with ${kind}, ms`, '', is, r => r.cpuMsPerTick])
}
const herd = r => r.what === 'herd'
measures.push(
  ['1,000 cows around one player', 'Tick by its own report, ms', 'less', herd, r => r.tickMs], ['1,000 cows around one player', 'Tick by its own report, 99th percentile, ms', 'less', herd, r => r.tickP99],
  ['1,000 cows around one player', 'CPU of all threads per tick, ms', 'less', herd, r => r.cpuMsPerTick], ['1,000 cows around one player', 'Memory (PSS), MB', 'less', herd, r => r.memory.pss])
const same = rows.every(r => r.what !== 'load' || r.broke || r.tickFrom === 'its own')
for (const n of new Set(rows.filter(r => r.what === 'apart' && r.bots).map(r => r.bots))) {
  const is = r => r.what === 'apart' && r.bots === n; const g = `${n} players 400 blocks from one another in normal land, at rest, mobs on`
  measures.push([g, 'Tick by its own report, ms', 'less', is, r => r.tickMs], [g, 'Tick by its own report, 99th percentile, ms', 'less', is, r => r.tickP99], [g, 'Ticks per second (20 is right)', '', is, r => r.tps],
    [g, 'CPU of the busiest thread per tick, ms', '', is, r => r.busiestThreadMs], [g, 'CPU of all threads per tick, ms', 'less', is, r => r.cpuMsPerTick], [g, 'Mobs and other entities', '', is, r => r.mobs], [g, 'Until all have their land, s', 'less', is, r => r.landMs / 1000], [g, 'Memory, MB', 'less', is, r => r.rssMb])
}
const loads = [...new Map(rows.filter(r => r.what === 'load' && !r.broke).map(r => [`${r.bots} ${r.mode}`, r])).values()].sort((a, b) => a.bots - b.bots || b.mode.localeCompare(a.mode))
for (const { bots, mode } of loads) {
  const g = `${bots} bot${bots > 1 ? 's' : ''} ${mode === 'spread' ? 'walking away from each other' : 'walking in one crowd'}`
  const is = load(bots, mode)
  // Below 19 ticks a second a server does less for everyone, so its use per tick and its traffic say nothing good.
  const keeps = r => is(r) && r.tps >= 19
  measures.push(
    [g, 'CPU, % of one processor', 'less', is, r => r.cpuPercent],
    [g, 'CPU of all threads per tick, ms', 'less', keeps, r => r.cpuMsPerTick],
    // Only when every server timed its own ticks can one of them be called better.
    [g, same ? 'Tick by its own report, ms' : 'Tick, ms (not the same measure, see below)', same ? 'less' : '', is, r => r.tickMs],
    [g, same ? 'Tick by its own report, 99th percentile, ms' : 'Tick, 99th percentile, ms (same)', same ? 'less' : '', is, r => r.tickP99],
    [g, 'Ticks per second', 'tps', is, r => r.tps],
    [g, 'Memory (PSS), MB', 'less', is, r => r.memory.pss],
    [g, 'KB per second per bot, of servers that keep up', 'less', keeps, r => r.kbPerBotSecond],
    [g, 'Packets per second per bot, of servers that keep up', '', keeps, r => r.framesPerBotSecond],
    [g, 'Entities but players at the end', '', is, r => r.mobs],
    [g, 'Bots thrown out', '', is, r => r.failed])
}

// What holds for the numbers of a table, written above it: a number without its conditions says nothing.
const spawning = machine.options.mobs === 'on' ? 'natural spawning on (peaceful: animals only)' : 'natural spawning off'
const FLAT = `flat world without structures, view and simulation distance 10, ${spawning}`
function conditions (g) {
  if (g === 'Size and start') return `Until a status ping is answered, in a new folder and again in the same one; ${FLAT}. Pumpkin gets its flat world ready-made. bmc answers before its world is loaded, so this is not how soon players can join.`
  if (g === 'Nobody online') return `15 s, beginning 10 s after the start; ${FLAT}.`
  if (g === '200 bots join at once') return `200 connections in the same moment, 3 s after the start, into a new world; ${FLAT}.`
  if (g === 'One chunk of the flat world on the wire') return `Median of the chunks around the spawn point; compression from 256 bytes; ${FLAT}.`
  if (g.startsWith('Generating')) return `New normal world with structures, seed 114862964781274189, view distance 32, simulation distance 10, one bot that stands still, ${spawning}.`
  if (g.startsWith('1,000 cows')) return `Summoned two blocks apart, the bot stands among them; flat world without structures, view and simulation distance 10, natural spawning off.`
  if (g.includes('400 blocks from one another')) return `New normal world with structures, seed 114862964781274189, view and simulation distance 10; every player in creative mode in a place of their own, 205 high, with land nobody else sees; natural spawning on, normal difficulty, night; ${+(machine.options.seconds ?? 25)} s, beginning 10 s after the last one has their land.`
  if (g.startsWith('Block entities')) return `One bot that stands still; ${FLAT}.`
  if (g === 'Three towns, 48 players who play') return `Normal land, difficulty normal, mobs on (tools/bench/town), ${Math.round(rows.find(r => r.what === 'town' && !r.broke).seconds)} s a run. A run in which players or sorters did too little is refused.`
  const r = rows.find(r => r.what === 'load' && !r.broke && g.startsWith(`${r.bots} bot`) && g.includes('crowd') === (r.mode === 'crowd'))
  return `${Math.round(r.seconds)} s, beginning 3 s after the last bot has its chunks; ${FLAT}.`
}

const lost = []; const won = []; let group; const body = []
for (const [g, label, better, is, value] of measures) {
  const of = Object.fromEntries(names.map(n => [n, rows.filter(r => r.name === n && !r.broke && !r.skipped && is(r)).map(value).filter(x => x !== null && x !== undefined && Number.isFinite(x))]))
  if (!names.some(n => of[n].length)) continue
  if (g !== group) { body.push('', `### ${g}`, '', conditions(g), '', `| | ${names.join(' | ')} |`, `|---|${names.map(() => '---:|').join('')}`); group = g }
  const show = v => !v.length ? '–' : v.length === 1 || Math.min(...v) === Math.max(...v) ? digits(median(v)) : `${digits(median(v))} (${digits(Math.min(...v))}–${digits(Math.max(...v))})`
  body.push(`| ${label} | ${names.map(n => show(of[n])).join(' | ')} |`)
  if (!better || !of[US]?.length) continue
  for (const n of names) {
    if (n === US || !of[n].length) continue
    const a = median(of[US]); const b = median(of[n])
    if (better === 'tps' ? Math.abs(a - b) < 0.2 : a === b) continue
    const worse = better === 'less' ? a > b : a < b
    const apart = better === 'less' ? Math.min(...of[US]) > Math.max(...of[n]) : Math.max(...of[US]) < Math.min(...of[n])
    const line = { text: `${g}: ${/^[A-Z][a-z]/.test(label) ? label[0].toLowerCase() + label.slice(1) : label}: ${US} ${digits(a)}, ${n} ${digits(b)}`, by: worse ? (better === 'less' ? a / b : b / a) : 0, apart }
    ;(worse ? lost : won).push(line)
  }
}
lost.sort((a, b) => b.by - a.by)

const slow = loads.flatMap(({ bots, mode }) => names.flatMap(n => {
  const v = rows.filter(r => load(bots, mode)(r) && r.name === n && !r.broke && !(r.tps >= 19))
  return v.length ? [`- ${n} did not keep up with ${bots} bots (${mode}) in ${v.length} runs: ${v[0].tps ? digits(median(v.map(r => r.tps ?? 0))) + ' ticks a second' : 'too few time packets reached the bots to count its ticks'}, ${digits(median(v.map(r => r.tickMs)))} ms a tick by ${v[0].tickFrom === 'thread' ? 'its thread' : 'its own report'}`] : []
}))
const limits = loads.map(({ bots, mode }) => { const v = rows.filter(r => load(bots, mode)(r) && !r.broke); return [bots, mode, Math.max(...v.map(r => r.botCpuPercent)), Math.max(...v.map(r => r.botLagP99))] })
const stolen = rows.map(r => r.stolenPercent).filter(x => x !== undefined)
const broke = rows.filter(r => r.broke)
const text = [
  ...(broke.length ? [`**${broke.length} results are no measurements and are left out of the tables:** ${broke.map(r => `${r.name}, ${r.what}${r.bots ? ` with ${r.bots} players` : ''}, run ${r.run}`).join('; ')}. See "What went wrong".`, ''] : []),
  `All: offline mode, peaceful, compression from 256 bytes, 1,000 places, processors 0 to 3 for the server and 4 to 7 for the bots, ${spawning}. Measured ${machine.time.slice(0, 16).replace('T', ' ')} UTC on ${machine.cpu}, server on 4 processors, ${Math.round(machine.memoryMb / 1024)} GB, Linux ${machine.kernel}; ${Math.max(...rows.map(r => r.run ?? 1))} runs each, ${rows.filter(r => r.what === 'machine').at(-1).options.seconds} s per load.`,
  '', '| Server | Version | Files, MB |', '|---|---|---|',
  ...servers.map(s => `| ${s.name} | ${s.version} (says ${s.says?.name}, protocol ${s.says?.protocol}) | ${s.files.map(([f, b]) => `${f} ${digits(b / MB)}`).join(', ')} |`),
  '', '### Where bmc is behind', '',
  ...(lost.length ? lost.map(l => `- ${l.text} (${l.by.toFixed(2)} times worse${l.apart ? '' : '; the runs overlap'})`) : ['- nothing measured here']),
  '', `Against ${names.filter(n => n !== US).join(' and ')} bmc is ahead in ${won.length} of ${won.length + lost.length} comparisons that have a better side.`,
  ...body,
  '', '### Were the bots the limit?', '',
  '| Bots | | Highest CPU of the bots, % (of 400) | 99th percentile of their lateness, ms |', '|---:|---|---:|---:|',
  ...limits.map(([n, m, c, l]) => `| ${n} | ${m} | ${digits(c)} | ${digits(l)} |`),
  ...(stolen.length ? ['', `The host took ${digits(median(stolen))}% (${digits(Math.min(...stolen))}–${digits(Math.max(...stolen))}) of this rented machine's processor time for others while it measured, which moves every time and rate in here.`] : []),
  '', '### What went wrong', '',
  ...slow, ...(broke.length ? broke.map(r => `- ${r.name}, ${r.what}${r.bots ? ` with ${r.bots} bots${r.mode ? ' ' + r.mode : ''}` : ''}, run ${r.run}: ${r.broke.replace(/\s+/g, ' ').slice(0, 220)}`) : slow.length ? [] : ['- nothing'])
].join('\n')

console.log(text)
if (process.argv[3]) {
  const doc = fs.readFileSync(process.argv[3], 'utf8'); const [a, b] = ['<!-- measured: written by tools/bench/run -->', '<!-- end of measured -->']
  if (!doc.includes(a) || !doc.includes(b)) { console.error('the document has no marks for the measured part'); process.exit(1) }
  fs.writeFileSync(process.argv[3], doc.slice(0, doc.indexOf(a) + a.length) + '\n' + text + '\n' + doc.slice(doc.indexOf(b)))
}
if (broke.length) { console.error(`\n!!!! ${broke.length} results are NO measurements, see "What went wrong"`); process.exitCode = 2 }
