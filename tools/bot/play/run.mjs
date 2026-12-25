#!/usr/bin/env node
// Plays survival on the running server and says what is broken. See README.md; tools/playtest runs it on a rented machine.
//   node tools/bot/play/run.mjs --bin build/bmc --data build/bmc.dat --dir DIR [--ports 28000] [--only a,b] [--at-once 6] [--off] [--json FILE] [--tapes DIR]
import fs from 'fs'
import path from 'path'
import { Stage, Waiting } from './stage.mjs'
import { scene } from './player.mjs'

const arg = (name, other) => { const i = process.argv.indexOf(name); return i < 0 ? other : process.argv[i + 1] }
const has = name => process.argv.includes(name)
const here = path.dirname(new URL(import.meta.url).pathname)
const scenarios = []
for (const file of fs.readdirSync(path.join(here, 'scenarios')).filter(f => f.endsWith('.mjs')).sort()) {
  for (const s of (await import(`./scenarios/${file}`)).default) scenarios.push({ ...s, file })
}
if (has('--list')) { for (const s of scenarios) console.log(`${s.name}: ${s.about}`); process.exit(0) }
const only = arg('--only', '').split(',').filter(Boolean)
const strange = only.filter(n => !scenarios.some(s => s.name === n))
if (strange.length || !arg('--bin')) { console.error(strange.length ? `no scenario ${strange.join(', ')}` : 'usage: run.mjs --bin PROGRAM --data bmc.dat --dir DIR'); process.exit(2) }
// Long ones play only when they are named, or with --long.
const chosen = scenarios.filter(s => only.length ? only.includes(s.name) : !s.long || has('--long'))
const deaf = has('--off')
const firstPort = Number(arg('--ports', 28000)), atOnce = Number(arg('--at-once', 6))
const dir = path.resolve(arg('--dir', 'playtest'))
// What every player was sent, for tools/realclient to judge.
const tapes = arg('--tapes') && path.resolve(arg('--tapes'))
// Features that worked once: one that is missing again is a failure.
const landed = new Set(JSON.parse(fs.readFileSync(path.join(here, 'landed.json'), 'utf8')))

// When this program itself stands still, its bots answer nothing, and after 15 to 30 s every server throws them out, as vanilla does.
// The processor time spent meanwhile tells whether it was busy by itself or was not let run.
const stalls = [], playing = new Set()
let seen = Date.now(), spent = process.cpuUsage(), faults = process.resourceUsage().majorPageFault
setInterval(() => {
  const now = Date.now(), used = process.cpuUsage(spent), read = process.resourceUsage().majorPageFault
  if (now - seen > 3000) { stalls.push(`${((now - seen) / 1000).toFixed(1)} s until ${new Date(now).toISOString().slice(11, 19)}, ${((used.user + used.system) / 1e6).toFixed(1)} s of processor time, ${read - faults} pages read back, while ${[...playing].join(', ')} played`); console.log(`the bots stood still for ${stalls.at(-1)}`) }
  seen = now; spent = process.cpuUsage(); faults = read
}, 500).unref()

async function play (s, port, tape = s.name) {
  const stood = stalls.length; playing.add(s.name)
  const stage = new Stage({ bin: path.resolve(arg('--bin')), data: path.resolve(arg('--data')), dir: path.join(dir, s.name), port, deaf: deaf ? s.off : null, tapes: deaf || !tapes ? null : path.join(tapes, tape) })
  const began = Date.now(); let timer
  const limit = (s.limit ?? 60) * 1000
  let r
  try {
    const late = new Promise((resolve, reject) => { timer = setTimeout(() => reject(new Error(`took more than ${limit / 1000} s`)), limit) })
    r = { status: 'PASS', say: await Promise.race([scene.run(stage, async () => { await stage.begin(s.props, s.saved); return s.run(stage) }), late]) }
  } catch (e) {
    if (e instanceof Waiting) r = landed.has(s.name) ? { status: 'FAIL', say: `${e.feature} is gone again: ${e.message}` } : { status: 'WAIT', feature: e.feature, say: e.message }
    else r = { status: 'FAIL', say: e.message, stack: e.stack, final: e.final }
  }
  clearTimeout(timer)
  const kicked = stage.players.map(p => p.disconnectReason).find(Boolean)
  if (kicked && r.status !== 'PASS') r.say += ` (kicked: ${kicked.text || JSON.stringify(kicked.reason)})`
  const broken = [...new Set(stage.players.flatMap(p => p.broken))]
  if (broken.length && !deaf) { r.say = `packets a client cannot read: ${broken.slice(0, 3).join('; ')}${r.status === 'PASS' ? '' : `; and ${r.say}`}`; r.status = 'FAIL' }
  const early = stage.server.ended
  const how = await stage.end().catch(e => e.how ?? { code: null, signal: e.message })
  if (/did not start/.test(r.say)) r.status = 'FAIL'
  else if (early || how.code !== 0) { r.status = 'FAIL'; r.say = `the server ended with ${JSON.stringify(how)}${early ? ' in the middle of it' : ' when it was stopped'}: ${stage.server.log.trim().split('\n').slice(-6).join(' | ').slice(0, 900)}; ${r.say}` }
  // Also after a crash, where nobody stopped it. Never excused by a slow machine: something is lost.
  const refused = stage.server.refused()
  if (refused.length && !r.say.includes('saved entities were refused')) { r.say = `saved entities were refused: ${refused.join(' | ').slice(0, 900)}; ${r.say}`; r.status = 'FAIL' }
  r.lost = r.say.includes('saved entities were refused')
  playing.delete(s.name)
  const behind = (stage.server.log.match(/Can't keep up/g) || []).length + stage.late + stalls.length - stood
  if (stalls.length > stood && r.status === 'FAIL') r.say += `; the bots themselves stood still for ${stalls.slice(stood).join(' and ')}`
  if (behind && r.status === 'FAIL') r.say += ` (the server was behind ${behind} times)`
  return { name: s.name, about: s.about, file: s.file, ms: Date.now() - began, behind, ...r }
}

function keep (r) {
  fs.mkdirSync(kept, { recursive: true })
  const log = path.join(dir, r.name, 'out.log')
  fs.writeFileSync(path.join(kept, `${r.name}.log`), `${r.say}\n${r.stack ?? ''}\n\n${fs.existsSync(log) ? fs.readFileSync(log, 'utf8') : 'the server wrote no log'}`)
  if (fs.existsSync(path.join(dir, r.name))) fs.renameSync(path.join(dir, r.name), path.join(kept, r.name))
}

// --profile FILE: what this program itself spends its time on, for Chrome's developer tools.
let profile = null
if (arg('--profile')) { const { Session } = await import('inspector/promises'); profile = new Session(); profile.connect(); await profile.post('Profiler.enable'); await profile.post('Profiler.setSamplingInterval', { interval: 5000 }); await profile.post('Profiler.start') }
fs.mkdirSync(dir, { recursive: true })
if (tapes) { fs.rmSync(tapes, { recursive: true, force: true }); fs.mkdirSync(tapes, { recursive: true }) }
// A machine that others use can stand still for seconds. Who failed on a server that could not keep up plays once more, alone
// and in the open: a second failure counts. One that passes then is counted apart from the others, for it may hide a fault that is
// rare: its reason, log and world stay in DIR/first until the next run, and what its players were sent is judged too.
const again = [], kept = path.join(dir, 'first')
fs.rmSync(kept, { recursive: true, force: true })
// What keeps this program itself busy would disturb the others, who count ticks: those play after them, one by one.
// The longest begin first, or the last of them would play alone for minutes while the other places stand empty.
const results = [], order = chosen.map((s, i) => [s, i]), left = order.filter(([s]) => !s.alone).sort(([a], [b]) => (b.limit ?? 60) - (a.limit ?? 60)), last = order.filter(([s]) => s.alone)
const began = Date.now()
const work = async left => {
  for (let next; (next = left.shift());) {
    const r = await play(next[0], firstPort + next[1] % 100)
    if (!deaf && r.status === 'FAIL' && r.behind && !r.lost && !r.final) { again.push([next, r]); keep(r); console.log(`slow ${r.name} (${(r.ms / 1000).toFixed(1)} s): ${r.say}; it plays again at the end`); continue }
    results.push(r)
    if (deaf) { r.right = r.status !== 'PASS'; console.log(`${r.right ? 'ok  ' : 'BAD '} ${r.name} ${r.right ? 'notices' : 'passes'} without ${next[0].off.join(', ')}${r.right ? `: ${r.say}`.slice(0, 200) : ''}`) } else console.log(`${r.status} ${r.name} (${(r.ms / 1000).toFixed(1)} s): ${r.status === 'WAIT' ? `waiting for ${r.feature}: ` : ''}${r.say}`)
  }
}
await Promise.all(Array.from({ length: atOnce }, () => work(left)))
await work(last)
for (const [[s, i], first] of again) {
  const r = await play(s, firstPort + i % 100, `${s.name}~2`)
  r.first = first.say
  results.push(r)
  console.log(`${r.status} ${r.name} (${(r.ms / 1000).toFixed(1)} s, second try): ${r.status === 'WAIT' ? `waiting for ${r.feature}: ` : ''}${r.say}`)
}
if (profile) fs.writeFileSync(arg('--profile'), JSON.stringify((await profile.post('Profiler.stop')).profile))
if (arg('--json')) fs.writeFileSync(arg('--json'), JSON.stringify(results, null, 1))
const n = status => results.filter(r => r.status === status)
if (deaf) {
  const bad = results.filter(r => !r.right)
  console.log(`\n${results.length} scenarios without their packets: ${results.length - bad.length} notice, ${bad.length} check nothing`)
  process.exit(bad.length ? 1 : 0)
}
const waits = {}, second = n('PASS').filter(r => r.first)
for (const r of n('WAIT')) (waits[r.feature] ??= []).push(r.name)
console.log(`\n${results.length} scenarios in ${((Date.now() - began) / 1000).toFixed(0)} s: ${n('PASS').filter(r => !r.first).length} passed, ${second.length} passed on the second try, ${n('FAIL').length} failed, ${n('WAIT').length} waiting`)
for (const r of second) console.log(`passed on the second try: ${r.name}, first failure: ${r.first}`)
if (n('FAIL').length) console.log(`failed: ${n('FAIL').map(r => r.name).join(', ')}`)
for (const [feature, names] of Object.entries(waits)) console.log(`waiting for ${feature}: ${names.join(', ')}`)
const fresh = n('PASS').filter(r => !landed.has(r.name)).map(r => r.name)
if (fresh.length) console.log(`new: ${fresh.join(', ')} (add to landed.json, so that they may never wait again)`)
process.exit(n('FAIL').length ? 1 : 0)
