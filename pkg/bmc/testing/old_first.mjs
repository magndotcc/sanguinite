// How long the first player of a large old world waits: old_first.mjs WORLD [bmc|calcite] [RUNS]. Login, first chunk, 9, 100
// and all 441 around the player, memory, and the stop. Calcite is taken from $CALCITE (its folders `app` and `first`).
import { spawn } from 'child_process'
import fs from 'fs'
import path from 'path'
import { join } from './client.mjs'
import { ROOT, freePort, sleep } from './server.mjs'
import { nobodyAsked } from '../../../tools/bot/play/nobody.mjs'

const WAIT = +(process.env.WAIT ?? 20000)
const [world, which = 'bmc', runs = '1'] = process.argv.slice(2)
const dir = path.join(process.env.BMC_SCRATCH, 'old-first-' + which)
for (let run = 0; run < +runs; run++) {
  fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true })
  fs.cpSync(world, path.join(dir, 'world'), { recursive: true })
  const port = await freePort()
  fs.writeFileSync(path.join(dir, 'server.properties'), `server-ip=127.0.0.1\nonline-mode=false\nwhite-list=false\nview-distance=10\nserver-port=${port}\n`)
  let bin = process.env.BMC_BIN || path.join(ROOT, 'build/bmc'); let env = { ...process.env, ...nobodyAsked([]), BMC_DATA: path.join(ROOT, 'build/bmc.dat') }
  if (which === 'calcite') {
    const C = process.env.CALCITE; bin = C + '/app/calcite'; env = process.env
    fs.writeFileSync(dir + '/eula.txt', 'eula=true\n'); fs.cpSync(C + '/first/cache', dir + '/cache', { recursive: true })
    fs.writeFileSync(dir + '/calcite.properties', 'console-dashboard=off\nrecord-inputs=false\nheartbeat=false\nauto-update=off\nprofile-upload=false\n')
  }
  let log = ''; let code; const began = Date.now()
  const proc = spawn(bin, [], { cwd: dir, env })
  for (const s of [proc.stdout, proc.stderr]) s.on('data', d => { log += d })
  const exited = new Promise(resolve => proc.on('exit', c => { code = c ?? 'killed'; resolve() }))
  process.on('exit', () => proc.kill('SIGKILL'))
  // Calcite's program is started by another one, so its children count too.
  const kb = pid => { try { return Number(/VmRSS:\s+(\d+)/.exec(fs.readFileSync(`/proc/${pid}/status`, 'utf8'))[1]) + fs.readFileSync(`/proc/${pid}/task/${pid}/children`, 'utf8').split(' ').filter(Boolean).reduce((n, c) => n + kb(c), 0) } catch { return 0 } }
  const rss = () => kb(proc.pid) >> 10
  let b; const out = []
  while (!b) {
    if (code !== undefined || Date.now() - began > 40000) break
    const { default: net } = await import('net')
    if (await new Promise(resolve => { const s = net.connect(port, '127.0.0.1', () => { s.destroy(); resolve(true) }).on('error', () => resolve(false)) })) {
      out.push(`open after ${Date.now() - began} ms`)
      const t = Date.now()
      try { b = await join(port, 'Anna', { until: b => b.packets.length > 0 || b.state === 'play' }) } catch (e) { out.push('no login: ' + e.message); break }
      out.push(`login ${Date.now() - t}`)
      const marks = [1, 9, 100, 300, 441]; let peak = 0
      while (Date.now() - t < WAIT && marks.length && code === undefined) {
        while (marks.length && b.chunks.length >= marks[0]) out.push(`${marks.shift()} chunks ${Date.now() - t}`)
        peak = Math.max(peak, rss()); await sleep(20)
      }
      if (!b.chunks.length) console.log(`state ${b.state}, closed ${b.closed}, ${b.loginDisconnect ?? ''} ${JSON.stringify(b.disconnectReason ?? null)}; packets ${[...new Set(b.packets.map(p => p.name))].join(' ').slice(0, 800)}; waited ${Date.now() - t}`)
      out.push(`${b.chunks.length} came`, `peak ${peak} MB`)
    } else await sleep(10)
  }
  b?.close()
  const q = Date.now(); if (code === undefined) proc.stdin.write('stop\n')
  await Promise.race([exited, sleep(20000)]); out.push(`stop ${Date.now() - q}, code ${code}`)
  console.log(`${which}: ${out.join(', ')}`)
  const odd = log.split('\n').filter(l => /error|warn|panic|fail/i.test(l)); if (odd.length) console.log(odd.slice(0, 6).join('\n').slice(0, 1200))
  if (!b || !b.chunks.length) console.log(log.slice(-1500))
  if (code === undefined) proc.kill('SIGKILL')
}
process.exit(0)
