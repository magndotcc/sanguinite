// Faults that depend on when something happens: plays timetables drawn from seeds, many at once, and makes those that fail smaller.
//   node run.mjs --bin BMC --data BMC.DAT --dir FOLDER [--seeds 1-100] [--at-once 24] [--repeat 3] [--minutes 30] [--no-shrink]
//   node run.mjs ... --plan FILE.json [--repeat 10]        the same plan again
import fs from 'fs'
import os from 'os'
import path from 'path'
import { spawn } from 'child_process'
import { fileURLToPath } from 'url'
import { draw, say, size, lasts, smaller } from './plan.mjs'

const arg = (k, or) => { const i = process.argv.indexOf(`--${k}`); return i < 0 ? or : process.argv[i + 1] }
const has = k => process.argv.includes(`--${k}`)
const HERE = path.dirname(fileURLToPath(import.meta.url))
const dir = path.resolve(arg('dir', 'when-runs')), atOnce = Number(arg('at-once', 24)), repeat = Number(arg('repeat', 3)), firstPort = Number(arg('port', 28300))
const until = Date.now() + Number(arg('minutes', 30)) * 60000
fs.mkdirSync(path.join(dir, 'failed'), { recursive: true })

// --- One plan on one server ---

const free = Array.from({ length: atOnce }, (_, i) => i), queue = []
async function slot (use) {
  if (!free.length) await new Promise(resolve => queue.push(resolve))
  const n = free.pop()
  try { return await use(n) } finally { free.push(n); queue.shift()?.() }
}
let played = 0
const play = (plan, keep, spoil) => slot(async n => {
  const at = path.join(dir, `s${n}`), file = path.join(dir, `s${n}.json`), out = path.join(dir, `s${n}.out.json`)
  fs.writeFileSync(file, JSON.stringify(plan)); fs.rmSync(out, { force: true })
  const all = os.cpus().length, first = Math.floor(Math.random() * all), cpus = Array.from({ length: Math.min(plan.cpus, all) }, (_, i) => (first + i) % all)
  const c = spawn(process.execPath, [path.join(HERE, 'play.mjs'), file, '--bin', arg('bin'), '--data', arg('data'), '--dir', at, '--port', String(firstPort + n * 2), '--cpus', cpus.join(','), ...(spoil ? ['--spoil', spoil] : []), ...(has('keep-worlds') ? ['--keep-worlds'] : [])], { stdio: ['ignore', 'ignore', 'pipe'] })
  let err = ''; c.stderr.on('data', d => { err += d })
  const late = setTimeout(() => c.kill('SIGKILL'), lasts(plan) + 900000)
  await new Promise(resolve => c.on('exit', resolve)); clearTimeout(late)
  played++
  let r; try { r = JSON.parse(fs.readFileSync(out, 'utf8')) } catch { r = { faults: [{ kind: 'tool', text: `the player of the plan ended without a word: ${err.slice(-500)}`, at: 0 }], story: [] } }
  if (keep && (r.faults.length || has('check'))) save(keep, plan, r, at)
  fs.rmSync(at, { recursive: true, force: true })
  return r
})

/** Everything needed to look at a failure later. */
function save (name, plan, r, at) {
  const to = path.join(dir, 'failed', name)
  fs.rmSync(to, { recursive: true, force: true }); fs.mkdirSync(to, { recursive: true })
  fs.writeFileSync(path.join(to, 'plan.json'), JSON.stringify(plan))
  fs.writeFileSync(path.join(to, 'story.txt'), `${say(plan)}\n\n${r.faults.map(f => `${f.kind}: ${f.text}`).join('\n')}\n\n${r.story.join('\n')}\n`)
  try { fs.copyFileSync(path.join(at, 'whole.log'), path.join(to, 'server.log')) } catch {}
  if (has('keep-worlds')) for (const f of fs.readdirSync(at)) if (f.startsWith('world')) fs.cpSync(path.join(at, f), path.join(to, f), { recursive: true })
  try { for (const f of fs.readdirSync(path.join(at, 'crash-reports'))) fs.copyFileSync(path.join(at, 'crash-reports', f), path.join(to, f)) } catch {}
}

/** Two faults are the same one when their words agree but for numbers, ids and names. */
export const kindOf = f => f.kind === 'error-line' || f.kind === 'thrown-out' ? `${f.kind}: ${f.text.replace(/-?\d+(\.\d+)?/g, 'N').replace(/\b(Ada|Ben|Cid|Dot)\b/g, 'P').slice(0, 110)}` : f.kind

// --- Smaller ---

async function shrink (plan, kind, name) {
  let steps = 0
  const again = async p => { const all = await Promise.all(Array.from({ length: repeat }, () => play(p))); return all.filter(r => r.faults.some(f => kindOf(f) === kind)).length }
  const often = await again(plan)
  console.log(`${name}: the same plan fails ${often} of ${repeat} times more`)
  if (!often) return { plan, often }
  for (let better = true; better && Date.now() < until;) {
    better = false
    const all = [...smaller(plan)].filter(p => JSON.stringify(p) !== JSON.stringify(plan)), side = Math.max(1, Math.floor(atOnce / repeat))
    for (let i = 0; i < all.length && !better && Date.now() < until; i += side) {
      const some = all.slice(i, i + side), told = await Promise.all(some.map(again))
      const k = told.findIndex(n => n > 0)
      if (k >= 0) { plan = some[k]; better = true; steps++; console.log(`${name}: smaller, ${size(plan)} events, ${(lasts(plan) / 1000).toFixed(1)} s (${told[k]} of ${repeat})`) }
    }
  }
  const r = await play(plan, `${name}-small`), last = r.faults.some(f => kindOf(f) === kind) ? 1 : 0
  fs.writeFileSync(path.join(dir, 'failed', `${name}-small.json`), JSON.stringify(plan))
  console.log(`${name}: after ${steps} steps, fails ${last ? 'again' : 'not every time'}:\n${say(plan)}`)
  return { plan, often }
}

// --- All ---

const known = new Map() // kind -> [names]
async function one (name, plan) {
  const r = await play(plan, name)
  if (!r.faults.length) return
  const kinds = [...new Set(r.faults.map(kindOf))]
  console.log(`${name}: ${r.faults.map(f => `${f.kind}: ${f.text.slice(0, 260)}`).slice(0, 4).join('\n    ')}`)
  const fresh = kinds.filter(k => !known.has(k))
  for (const k of kinds) known.set(k, [...(known.get(k) ?? []), name])
  if (fresh.length && !has('no-shrink')) await shrink(plan, fresh[0], name)
}
if (has('check')) {
  // One plan that has everything in it: whole it passes, and with one condition broken on purpose that one is noticed.
  const o = 'minecraft:overworld', plan = { seed: 0, cpus: 4, props: { 'level-type': 'minecraft:flat', 'level-seed': '1', 'view-distance': 8, 'simulation-distance': 5, 'pause-when-empty-seconds': 5 }, boots: [{ events: [
    { wait: 0, do: 'join', who: 'Ada', view: 8 }, { wait: 5000, do: 'give', who: 'Ada', id: 'w1', n: 5 }, { wait: 0, do: 'block', who: 'Ada', id: 'w2', dx: 3, dz: 3 }, { wait: 0, do: 'stand', who: 'Ada', id: 'w3', dx: 5, dz: 3 },
    { wait: 0, do: 'note', id: 'w4' }, { wait: 0, do: 'stand_far', id: 'w5', dim: o, x: 3000, z: 3000, stays: true }, { wait: 500, do: 'save' }, { wait: 3000, do: 'leave', who: 'Ada' }], stop: { wait: 9000, how: 'console' } }] }
  const kinds = ['late-join', 'late-chunks', 'view-stands-still', 'thrown-out', 'other-place', 'refused', 'lost-block', 'lost-stand', 'doubled-stand', 'gone-for-a-moment', 'lost-item', 'doubled-item', 'lost-note', 'doubled-note', 'no-answer', 'error-line', 'no-stop', 'bad-end', 'died']
  const told = await Promise.all([undefined, ...kinds].filter(k => !arg('only') || k === arg('only')).map(async k => { const r = await play(plan, `check-${k ?? 'whole'}`, k); return { k, ok: k ? r.faults.some(f => f.kind === k) : !r.faults.length, got: r.faults.map(f => `${f.kind}: ${f.text.slice(0, 200)}`) } }))
  for (const t of told) console.log(`${t.ok ? 'ok  ' : 'FAIL'} ${t.k ?? 'the plan as it is'}${t.ok ? '' : `: ${t.got.join('; ') || 'nothing noticed'}`}`)
  console.log(`${told.filter(t => t.ok).length} of ${told.length}`)
  process.exit(told.every(t => t.ok) ? 0 : 1)
}
if (arg('plan')) {
  // One plan, or a list of them to compare.
  const given = [JSON.parse(fs.readFileSync(arg('plan'), 'utf8'))].flat()
  await Promise.all(given.map(async (plan, k) => {
    const all = await Promise.all(Array.from({ length: repeat }, (_, i) => play(plan, `again-${plan.name ?? k}-${i}`))), bad = all.filter(r => r.faults.length)
    for (const r of bad) for (const f of new Set(r.faults.map(kindOf))) known.set(f, [...(known.get(f) ?? []), plan.name ?? String(k)])
    console.log(`${given.length > 1 ? '' : say(plan) + '\n'}${plan.name ?? 'the plan'}: ${bad.length} of ${repeat} fail${bad.length ? `: ${bad[0].faults[0].text.slice(0, 200)}` : ''}`)
  }))
} else {
  const [a, b] = arg('seeds', '1-100').split('-').map(Number)
  let next = a
  const last = b ?? a
  await Promise.all(Array.from({ length: atOnce }, async () => { while (next <= last && Date.now() < until) { const s = next++; await one(`seed-${s}`, draw(s)) } }))
  console.log(`seeds ${a} to ${next - 1}, ${played} plans played`)
}
for (const [k, names] of [...known].sort((x, y) => y[1].length - x[1].length)) console.log(`${String(names.length).padStart(4)}  ${k}   ${names.slice(0, 5).join(' ')}`)
if (!known.size) console.log('nothing went wrong')
process.exit(known.size ? 1 : 0)
