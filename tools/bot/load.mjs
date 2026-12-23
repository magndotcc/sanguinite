#!/usr/bin/env node
// Loopback-only load generator: N bots join, walk around for T seconds, then report joins/s,
// bytes per bot, and server CPU/RSS from /proc for --pid.
import net from 'net'
import fs from 'fs'
import crypto from 'crypto'
import { execSync } from 'child_process'
import { Bot } from './bot.mjs'
import { movePlayerPosRot } from './lib/packets.mjs'

function parseArgs (argv) {
  const opts = { host: '127.0.0.1', port: 25565, bots: 50, seconds: 10, pid: null, viewDistance: 2 }
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]
    if (a === '--host') opts.host = argv[++i]
    else if (a === '--port') opts.port = Number(argv[++i])
    else if (a === '--bots') opts.bots = Number(argv[++i])
    else if (a === '--seconds') opts.seconds = Number(argv[++i])
    else if (a === '--pid') opts.pid = Number(argv[++i])
    else if (a === '--view-distance') opts.viewDistance = Number(argv[++i])
    else if (a === '--help' || a === '-h') opts.help = true
    else throw new Error(`unknown argument ${a}`)
  }
  if (!opts.host || opts.port <= 0 || opts.port > 65535) throw new Error('invalid host/port')
  if (!Number.isInteger(opts.bots) || opts.bots <= 0) throw new Error('invalid --bots')
  if (!Number.isFinite(opts.seconds) || opts.seconds <= 0) throw new Error('invalid --seconds')
  if (opts.pid !== null && (!Number.isInteger(opts.pid) || opts.pid <= 0)) throw new Error('invalid --pid')
  return opts
}

export function isLoopbackHost (host) {
  if (!host) return false
  const h = host.startsWith('[') && host.endsWith(']') ? host.slice(1, -1) : host
  if (h === 'localhost' || h.toLowerCase() === 'localhost.') return true
  const v = net.isIP(h)
  if (v === 4) return h.split('.')[0] === '127'
  if (v === 6) return h === '::1' || h === '0:0:0:0:0:0:0:1'
  return false
}

function readProcStat (pid) {
  const raw = fs.readFileSync(`/proc/${pid}/stat`, 'utf8')
  // Fields after the command name in parentheses.
  const rest = raw.slice(raw.lastIndexOf(')') + 2).split(' ')
  // rest[11] = utime (field 14), rest[12] = stime (field 15), rest[21] = rss pages (field 24)
  const utime = Number(rest[11]), stime = Number(rest[12])
  const rssPages = Number(rest[21])
  return { cpuTicks: utime + stime, rssKb: rssPages * 4 }
}
function readProcStatus (pid) {
  try {
    const txt = fs.readFileSync(`/proc/${pid}/status`, 'utf8')
    const m = txt.match(/VmRSS:\s+(\d+)\s+kB/)
    if (m) return Number(m[1])
  } catch {}
  return null
}
function clockTicks () {
  try {
    const out = execSync('getconf CLK_TCK', { encoding: 'utf8' })
    const n = Number(out.trim())
    if (Number.isInteger(n) && n > 0) return n
  } catch {}
  return 100
}

async function main () {
  let opts
  try { opts = parseArgs(process.argv.slice(2)) } catch (e) { console.error(e.message); process.exit(2) }
  if (opts.help) {
    console.log('Usage: node tools/bot/load.mjs --host 127.0.0.1 --port 25565 [--bots 50] [--seconds 10] [--pid PID]')
    return
  }
  if (!isLoopbackHost(opts.host)) {
    console.error(`refusing non-loopback host "${opts.host}": load.mjs only connects to loopback addresses (127.0.0.0/8, localhost, ::1)`)
    process.exit(2)
  }
  const tck = clockTicks()
  let proc0 = null
  if (opts.pid !== null) {
    try {
      const s = readProcStat(opts.pid)
      const rss = readProcStatus(opts.pid) ?? s.rssKb
      proc0 = { ticks: s.cpuTicks, rssKb: rss }
    } catch (e) {
      console.error(`cannot read /proc/${opts.pid}: ${e.message}`)
      process.exit(2)
    }
  }
  const wall0 = Date.now()
  const bots = []
  const joinResults = []
  const names = new Set()
  const joinStart = Date.now()
  const joinTasks = []
  for (let i = 0; i < opts.bots; i++) {
    let name = 'L' + (i + 1) + crypto.randomBytes(2).toString('hex')
    while (names.has(name)) name = 'L' + (i + 1) + crypto.randomBytes(2).toString('hex')
    names.add(name)
    const bot = new Bot({ host: opts.host, port: opts.port, name: name.slice(0, 16), viewDistance: opts.viewDistance, record: false, minimal: true })
    bots.push(bot)
    joinTasks.push(bot.login().then(() => {
      joinResults.push({ ok: true, bot })
    }).catch(e => {
      joinResults.push({ ok: false, bot, error: e.message })
    }))
  }
  await Promise.all(joinTasks)
  const joinDurationMs = Date.now() - joinStart
  const joined = joinResults.filter(r => r.ok).map(r => r.bot)
  const failed = joinResults.filter(r => !r.ok)
  const joinErrors = failed.slice(0, 5).map(r => `${r.bot.name}: ${r.error}`)

  // Walk around for T seconds.
  const bytesAtStart = new Map(joined.map(b => [b.conn, b.conn.bytesRead + b.conn.bytesWritten]))
  const moveStart = Date.now()
  const startPos = new Map(joined.map(b => [b, b.lastPosition ? { ...b.lastPosition } : { x: 0, y: 70, z: 0 }]))
  let movesSent = 0
  let moveErrors = 0
  let peakRssKb = proc0?.rssKb ?? 0
  let lastProcTicks = proc0?.ticks ?? 0
  const sampleProc = () => {
    if (opts.pid === null) return
    try {
      const s = readProcStat(opts.pid)
      const rss = readProcStatus(opts.pid) ?? s.rssKb
      if (rss > peakRssKb) peakRssKb = rss
      lastProcTicks = s.cpuTicks
    } catch {}
  }
  const walk = (async () => {
    let tick = 0
    while (Date.now() - moveStart < opts.seconds * 1000) {
      tick++
      for (const bot of joined) {
        if (bot.conn.ended || bot.connectionError) { moveErrors++; continue }
        const p = startPos.get(bot)
        const phase = tick * 0.12 + (bot.name.charCodeAt(2) % 7)
        const x = p.x + Math.cos(phase) * 3.0
        const z = p.z + Math.sin(phase) * 3.0
        try {
          bot.send('play', 'move_player_pos_rot', movePlayerPosRot(x, p.y, z, (phase * 180 / Math.PI) % 360, 0, 1))
          bot.send('play', 'client_tick_end')
          movesSent++
        } catch { moveErrors++ }
      }
      if (tick % 10 === 0) sampleProc()
      await new Promise(r => setTimeout(r, 50))
    }
  })()
  await walk
  const moveMs = Date.now() - moveStart
  await new Promise(r => setTimeout(r, 100))
  const wallMs = Date.now() - wall0
  const botStats = joined.map(b => {
    const total = b.conn.bytesRead + b.conn.bytesWritten
    const start = bytesAtStart.get(b.conn) || 0
    return { name: b.name, bytes: total, bytesDuring: total - start, read: b.conn.bytesRead, written: b.conn.bytesWritten, packetsRead: b.conn.packetsRead, packetsWritten: b.conn.packetsWritten, connected: !b.conn.ended }
  })
  for (const b of bots) { try { b.close() } catch {} }

  let server = null
  if (opts.pid !== null) {
    try {
      const s = readProcStat(opts.pid)
      const rss = readProcStatus(opts.pid) ?? s.rssKb
      const rssAtStartKb = proc0.rssKb
      const cpuMs = (s.cpuTicks - proc0.ticks) * 1000 / tck
      server = {
        pid: opts.pid,
        cpuMs: Math.round(cpuMs),
        cpuPercent: Math.round(cpuMs / wallMs * 1000) / 10,
        rssKb: rss,
        rssMb: Math.round(rss / 1024 * 10) / 10,
        peakRssMb: Math.round(peakRssKb / 1024 * 10) / 10,
        rssDeltaMb: Math.round((rss - rssAtStartKb) / 1024 * 10) / 10
      }
    } catch (e) { server = { error: e.message } }
  }
  const sumBytes = botStats.reduce((a, b) => a + b.bytes, 0)
  const avgBytes = botStats.length ? sumBytes / botStats.length : 0
  const report = {
    host: opts.host,
    port: opts.port,
    botsRequested: opts.bots,
    botsJoined: joined.length,
    botsFailed: failed.length,
    joinErrors,
    joinDurationMs,
    joinsPerSecond: joined.length > 0 ? Math.round((joined.length / Math.max(joinDurationMs, 1)) * 1000 * 100) / 100 : 0,
    seconds: opts.seconds,
    movementMs: moveMs,
    movesSent,
    moveErrors,
    bytesPerBot: Math.round(avgBytes),
    bytesPerBotMin: botStats.length ? Math.min(...botStats.map(b => b.bytes)) : 0,
    bytesPerBotMax: botStats.length ? Math.max(...botStats.map(b => b.bytes)) : 0,
    bytesDuringWalkPerBot: botStats.length ? Math.round(botStats.reduce((a, b) => a + b.bytesDuring, 0) / botStats.length) : 0,
    totalBytes: sumBytes,
    server
  }
  console.log(JSON.stringify(report, null, 2))
  if (failed.length > 0 || moveErrors > 0) process.exitCode = 1
}

if (import.meta.url === `file://${process.argv[1]}`) {
  main().catch(e => { console.error(e); process.exit(1) })
}
