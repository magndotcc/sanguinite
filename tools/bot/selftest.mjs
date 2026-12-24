#!/usr/bin/env node
// Selftest: runs every scenario against a correct fake server (must PASS) and against a fake
// server replaying deliberately wrong packets for that scenario (must FAIL).
import { spawn, spawnSync } from 'child_process'
import fs from 'fs'
import path from 'path'
import { scenarios } from './scenarios.mjs'
import { runScenario } from './run.mjs'
import { startFakeServer } from './fake-server.mjs'
import { Cfb8, newX25519, x25519Shared, ivPair } from './lib/crypto.mjs'

const dir = path.dirname(new URL(import.meta.url).pathname)

/** Every line that starts the server names a session service nobody is, so that no test asks Mojang: those that don't. */
function unguarded () {
  const root = path.join(dir, '../..'), packages = path.join(root, 'pkg'), wrong = []
  const places = [path.join(root, 'tools'), ...(fs.existsSync(packages) ? fs.readdirSync(packages).flatMap(p => ['testing', 'tools'].map(d => path.join(packages, p, d))) : [])].filter(d => fs.existsSync(d))
  let starts = 0
  for (const place of places) {
    for (const name of fs.readdirSync(place, { recursive: true }).filter(f => /\.(mjs|py)$/.test(f) && !f.includes('node_modules') && !f.endsWith('selftest.mjs'))) {
      for (const [i, line] of fs.readFileSync(path.join(place, name), 'utf8').split('\n').entries()) {
        if (!/\bspawn\(|os\.environ/.test(line) || !/BMC_DATA|\.command\(\)/.test(line)) continue
        starts++
        if (!/nobodyAsked|BMC_SESSION_SERVER/.test(line)) wrong.push(`${path.relative(root, path.join(place, name))}:${i + 1}`)
      }
    }
  }
  return { starts, wrong }
}

async function checkScenario (sc) {
  const out = []
  // Correct server.
  const good = await startFakeServer({ onlineMode: sc.name === 'encrypted_login' })
  let goodRes
  try {
    goodRes = await runScenario(sc, { host: '127.0.0.1', port: good.port, timeout: 8000, keepAliveMs: 400 })
  } finally { await good.close() }
  const goodOk = goodRes.status === 'PASS'
  out.push({ label: `${sc.name} pass`, ok: goodOk, expected: 'PASS', got: goodRes.status, ms: goodRes.ms, detail: goodRes.reason || goodRes.details })

  // Wrong server for this scenario type.
  const bad = await startFakeServer({ fault: sc.name })
  let badRes
  try {
    badRes = await runScenario(sc, { host: '127.0.0.1', port: bad.port, timeout: 9000, keepAliveMs: 400 })
  } finally { await bad.close() }
  const badOk = badRes.status === 'FAIL'
  out.push({ label: `${sc.name} fail`, ok: badOk, expected: 'FAIL', got: badRes.status, ms: badRes.ms, detail: badRes.reason || badRes.details })
  return out
}

async function main () {
  const t0 = Date.now()
  const all = []
  // Each scenario's good and bad runs are independent and run concurrently.
  const lists = await Promise.all(scenarios.map(sc => checkScenario(sc)))
  for (const l of lists) all.push(...l)
  let failed = 0
  for (const r of all) {
    if (r.ok) {
      console.log(`PASS ${r.label} (${r.ms}ms): expected ${r.expected}, got ${r.got}${r.got === 'PASS' ? ' ' + (r.detail || '') : ' (' + (r.detail || '') + ')'}`)
    } else {
      failed++
      console.log(`FAIL ${r.label} (${r.ms}ms): expected ${r.expected}, got ${r.got}: ${r.detail || ''}`)
    }
  }

  // time_updates has a second way to be wrong: world clocks in the periodic set_time.
  {
    const srv = await startFakeServer({ fault: 'time_clocks' })
    const res = await runScenario(scenarios.find(sc => sc.name === 'time_updates'), { host: '127.0.0.1', port: srv.port, timeout: 8000, keepAliveMs: 400 }).finally(() => srv.close())
    if (res.status === 'FAIL' && /carried world clocks/.test(res.reason)) console.log('PASS time_updates clocks: refused')
    else { failed++; console.log(`FAIL time_updates clocks: got ${res.status} ${res.reason || res.details}`) }
  }

  // Digging where the change comes with another one in its section, and where the chunks come late.
  await Promise.all([['section update', { sectionUpdates: true }], ['late chunks', { chunkDelay: 5000 }]].map(async ([label, opts]) => {
    const srv = await startFakeServer(opts)
    const res = await runScenario(scenarios.find(sc => sc.name === 'dig_block'), { host: '127.0.0.1', port: srv.port, timeout: 14000, keepAliveMs: 400 }).finally(() => srv.close())
    if (res.status === 'PASS') console.log(`PASS dig_block ${label}: ${res.details}`)
    else { failed++; console.log(`FAIL dig_block ${label}: ${res.reason}`) }
  }))

  // Crypto primitives used by the protocol layer (AES-128-CFB8 and X25519).
  {
    const a = newX25519(), b = newX25519()
    const sharedAB = x25519Shared(a.privateKey, b.der), sharedBA = x25519Shared(b.privateKey, a.der)
    const key = Buffer.from('00112233445566778899aabbccddeeff', 'hex')
    const iv = Buffer.from('ffeeddccbbaa99887766554433221100', 'hex')
    const enc = new Cfb8(key, iv, false), dec = new Cfb8(key, iv, true)
    const plain = Buffer.from('Minecraft 26.4.1 AES-128-CFB8 stream test'.repeat(4))
    const ct = enc.update(plain)
    const pt = dec.update(ct)
    const ivs = ivPair(Buffer.from([1, 2, 3]))
    const cryptoOk = a.der.length === 44 && b.der.length === 44 && sharedAB.equals(sharedBA) && ct.length === plain.length && !ct.equals(plain) && pt.equals(plain) && ivs.serverToClient.length === 16 && ivs.clientToServer.length === 16
    if (cryptoOk) console.log('PASS crypto_roundtrip: X25519 shared secret and AES-128-CFB8 stream agree')
    else { failed++; console.log('FAIL crypto_roundtrip') }
  }

  // load.mjs must refuse any non-loopback host.
  const refuse = spawnSync(process.execPath, [path.join(dir, 'load.mjs'), '--host', 'example.com', '--port', '25565', '--bots', '1', '--seconds', '1'], { encoding: 'utf8' })
  const refuseOk = refuse.status === 2 && /refusing non-loopback host/.test(refuse.stderr || '')
  if (refuseOk) console.log('PASS load_refuses_non_loopback: exit 2 with refusal message')
  else { failed++; console.log(`FAIL load_refuses_non_loopback: exit ${refuse.status}, stderr ${JSON.stringify((refuse.stderr || '').trim())}`) }

  // load.mjs smoke test against the fake server, including --pid /proc metrics.
  const loadSrv = await startFakeServer({ keepAliveIntervalMs: 500 })
  let load
  try {
    load = await new Promise((resolve, reject) => {
      const child = spawn(process.execPath, [path.join(dir, 'load.mjs'), '--host', '127.0.0.1', '--port', String(loadSrv.port), '--bots', '4', '--seconds', '1', '--pid', String(process.pid)], { stdio: ['ignore', 'pipe', 'pipe'] })
      let stdout = '', stderr = ''
      child.stdout.on('data', d => { stdout += d })
      child.stderr.on('data', d => { stderr += d })
      const timer = setTimeout(() => { child.kill('SIGKILL'); reject(new Error('load smoke timeout')) }, 15000)
      child.on('close', code => { clearTimeout(timer); resolve({ status: code, stdout, stderr }) })
      child.on('error', e => { clearTimeout(timer); reject(e) })
    })
  } finally { await loadSrv.close() }
  let loadReport = null
  try { loadReport = JSON.parse(load.stdout) } catch {}
  const loadOk = load.status === 0 && loadReport && loadReport.botsJoined === 4 && loadReport.bytesPerBot > 0 && loadReport.server && typeof loadReport.server.cpuMs === 'number' && typeof loadReport.server.rssMb === 'number'
  if (loadOk) console.log(`PASS load_smoke: joined=${loadReport.botsJoined} joinsPerSecond=${loadReport.joinsPerSecond} bytesPerBot=${loadReport.bytesPerBot} cpuPercent=${loadReport.server.cpuPercent} rssMb=${loadReport.server.rssMb}`)
  else { failed++; console.log(`FAIL load_smoke: status=${load.status} stdout=${JSON.stringify((load.stdout || '').slice(0, 300))} stderr=${JSON.stringify((load.stderr || '').slice(0, 300))}`) }

  const { starts, wrong } = unguarded()
  if (starts >= 2 && !wrong.length) console.log(`PASS nobody_asks_mojang: ${starts} places start the server`)
  else { failed++; console.log(`FAIL nobody_asks_mojang: of ${starts} places these start it without nobodyAsked: ${wrong.join(', ')}`) }

  const checks = all.length + 5
  console.log(`\nselftest: ${checks - failed}/${checks} checks passed in ${Date.now() - t0}ms`)
  if (failed > 0) process.exitCode = 1
}

main().catch(e => { console.error(e); process.exit(1) })
