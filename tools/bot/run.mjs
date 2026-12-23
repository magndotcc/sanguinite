#!/usr/bin/env node
// Black-box conformance runner for a Minecraft 26.4.1 (protocol 779) server.
import { scenarios, Skip } from './scenarios.mjs'

function parseArgs (argv) {
  const opts = { host: '127.0.0.1', port: 25565, only: [], json: false, timeout: 25000, keepAliveMs: 25000, list: false }
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]
    if (a === '--host') opts.host = argv[++i]
    else if (a === '--port') opts.port = Number(argv[++i])
    else if (a === '--only') {
      for (const s of argv[++i].split(',')) if (s.trim()) opts.only.push(s.trim())
    } else if (a === '--json') opts.json = true
    else if (a === '--timeout') opts.timeout = Number(argv[++i])
    else if (a === '--keepalive-ms') opts.keepAliveMs = Number(argv[++i])
    else if (a === '--list') opts.list = true
    else if (a === '--help' || a === '-h') opts.help = true
    else throw new Error(`unknown argument ${a}`)
  }
  if (!opts.host || !Number.isFinite(opts.port) || opts.port <= 0 || opts.port > 65535) throw new Error('invalid host/port')
  if (!Number.isFinite(opts.timeout) || opts.timeout <= 0) throw new Error('invalid --timeout')
  if (!Number.isFinite(opts.keepAliveMs) || opts.keepAliveMs <= 0) throw new Error('invalid --keepalive-ms')
  return opts
}

function usage () {
  return `Usage: node tools/bot/run.mjs --host 127.0.0.1 --port 25565 [--only name[,name]] [--json] [--timeout ms]
Scenarios: ${scenarios.map(s => s.name).join(', ')}`
}

export async function runScenario (sc, opts) {
  const ac = new AbortController()
  const ctx = {
    host: opts.host,
    port: opts.port,
    signal: ac.signal,
    keepAliveMs: opts.keepAliveMs,
    bots: [],
    conns: []
  }
  const limit = sc.keepAlive ? Math.max(opts.timeout, opts.keepAliveMs + 5000) : opts.timeout
  const started = Date.now()
  let timer = null
  const timeoutPromise = new Promise(resolve => {
    timer = setTimeout(() => {
      ac.abort()
      resolve({ status: 'FAIL', reason: `timed out after ${limit}ms` })
    }, limit)
  })
  const work = (async () => {
    try {
      const details = await sc.run(ctx)
      return { status: 'PASS', details: details || undefined }
    } catch (e) {
      if (e instanceof Skip) return { status: 'SKIP', reason: e.message }
      return { status: 'FAIL', reason: e && e.message ? e.message : String(e) }
    }
  })()
  const result = await Promise.race([work, timeoutPromise])
  clearTimeout(timer)
  ac.abort()
  for (const b of ctx.bots) { try { b.close() } catch {} }
  for (const c of ctx.conns) { try { c.close() } catch {} }
  // Let aborted work settle without affecting the result.
  await Promise.race([work.catch(() => {}), new Promise(r => setTimeout(r, 100))])
  result.ms = Date.now() - started
  return result
}

async function main () {
  let opts
  try { opts = parseArgs(process.argv.slice(2)) } catch (e) { console.error(e.message); console.error(usage()); process.exit(2) }
  if (opts.help) { console.log(usage()); return }
  if (opts.list) { console.log(scenarios.map(s => s.name).join('\n')); return }
  let selected = scenarios
  if (opts.only.length) {
    const names = new Set(opts.only)
    selected = scenarios.filter(s => names.has(s.name))
    const unknown = opts.only.filter(n => !scenarios.some(s => s.name === n))
    if (unknown.length) { console.error(`unknown scenario(s): ${unknown.join(', ')}`); process.exit(2) }
  }
  const t0 = Date.now()
  // Scenarios are independent and run concurrently, each with its own timeout.
  const results = await Promise.all(selected.map(sc => runScenario(sc, opts).then(r => ({ name: sc.name, ...r }))))
  const durationMs = Date.now() - t0
  const failed = results.some(r => r.status === 'FAIL')
  if (opts.json) {
    console.log(JSON.stringify({ host: opts.host, port: opts.port, durationMs, results }, null, 2))
  } else {
    for (const r of results) {
      const detail = r.status === 'PASS'
        ? (r.details ? `: ${r.details}` : '')
        : `: ${r.reason}`
      console.log(`${r.status} ${r.name} (${r.ms}ms)${detail}`)
    }
    const counts = results.reduce((m, r) => { m[r.status] = (m[r.status] || 0) + 1; return m }, {})
    console.log(`\n${results.length} scenarios in ${durationMs}ms: ${counts.PASS || 0} PASS, ${counts.FAIL || 0} FAIL, ${counts.SKIP || 0} SKIP`)
  }
  process.exitCode = failed ? 1 : 0
}

if (import.meta.url === `file://${process.argv[1]}`) {
  main().catch(e => { console.error(e); process.exit(1) })
}
