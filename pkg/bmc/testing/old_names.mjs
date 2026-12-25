#!/usr/bin/env node
// Worlds of older versions whose folder is named in unusual ways in level-name: node pkg/bmc/testing/old_names.mjs [test ...]
// Up to 25 Dec 2026 `level-name=world/` lost the whole world: the upgraded one was put into the old one, and both were deleted.
// Each world must open upgraded with all that old_worlds.mjs asks for, twice, and no file of it may be gone.
// `w/.` may be refused instead, if every file stays as it was; the world must then open as `w`.
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import { runTests, until_ } from './client.mjs'
import { filesIn, plays, versions } from './old_worlds.mjs'

const here = dir => path.join(dir, 'w')
/** Beside the server's folder, not in it. */
const far = dir => { const at = dir + '-far'; fs.rmSync(at, { recursive: true, force: true }); fs.mkdirSync(at, { recursive: true }); return path.join(at, 'w') }
/** Every file of a world and what is in it. The lock is written at each start. */
const contents = (at, under = '') => fs.readdirSync(path.join(at, under), { withFileTypes: true }).flatMap(e => {
  const f = path.join(under, e.name); return e.isDirectory() ? contents(at, f) : f === 'session.lock' ? [] : [[f, crypto.createHash('sha256').update(fs.readFileSync(path.join(at, f))).digest('hex')]]
})

/** A first start that may be refused for the name: then nothing of the world has changed, and the name is put right. */
async function refusedOrOpened (s, world) {
  const before = contents(world), wrong = []
  try { await s.start({ keep: true }) } catch { await s.exited; await until_(() => s.proc.stdout.readableEnded && s.proc.stderr.readableEnded, 5000, 'the last of the log') }
  if (s.code === undefined) { if ((await s.stop()).code !== 0) wrong.push('it did not end well'); return wrong }
  if (s.code === 0 || !/no name of its own/.test(s.log)) wrong.push(`ended with ${s.code}, not refused for its name: ${s.log.slice(-600)}`)
  const now = new Map(contents(world)); for (const [f, sum] of before) if (now.get(f) !== sum) wrong.push(`refused, but ${f} is ${now.has(f) ? 'changed' : 'gone'}`)
  if (before.length < 4) wrong.push('the world had no files')
  const file = path.join(s.dir, 'server.properties'); fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replace(/^level-name=.*$/m, 'level-name=w')); console.log(`refused, all ${before.length} files unchanged: ${path.basename(s.dir)}`.replace('all', wrong.length ? 'NOT all' : 'all'))
  return wrong
}

const names = {
  plain: { named: () => 'w', ready: here },
  slash: { named: () => 'w/', ready: here },
  two_slashes: { named: () => 'w//', ready: here },
  dot_before_slash_after: { named: () => './w/', ready: here },
  dot_after: { named: () => 'w/.', ready: here, begin: refusedOrOpened },
  absolute: { named: dir => dir + '-far/w', ready: far },
  absolute_and_slash: { named: dir => dir + '-far/w/', ready: far },
  link: { named: () => 'w', ready: dir => { const to = far(dir); fs.mkdirSync(dir, { recursive: true }); fs.symlinkSync(to, here(dir)); return to } }
}

/** What is wrong with the files after a start. `before`: the names of the old world's. Where a link was, vanilla puts the new world in its place. */
function look ({ start, dir, world, before }) {
  const wrong = [], now = [...filesIn(world), ...filesIn(here(dir))]
  // Vanilla writes these anew.
  for (const f of new Set(before)) if (!/^(level\.dat|session\.lock)/.test(f) && !now.includes(f)) wrong.push(`${start}: ${f} is gone`)
  for (const at of new Set([path.dirname(world), dir])) for (const f of fs.readdirSync(at)) if (/ (upgraded|OUTDATED)/.test(f)) wrong.push(`${start}: ${f} was left`)
  return wrong
}

const tests = {}
for (const v of Object.keys(versions)) for (const [k, how] of Object.entries(names)) tests[`${k}_${v}`] = () => plays(v, { id: `names-${k}-${v}`, ...how, after: look })
runTests(tests, { limit: 90000 })
