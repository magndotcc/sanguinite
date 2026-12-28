// Starts the real bmc binary on loopback in a scratch directory, and a fake session server.
import { spawn } from 'child_process'
import crypto from 'crypto'
import fs from 'fs'
import http from 'http'
import net from 'net'
import os from 'os'
import path from 'path'
import { fileURLToPath } from 'url'
import { nobodyAsked } from '../../../tools/bot/play/nobody.mjs'

export const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../..')
const BASE = process.env.BMC_SCRATCH || path.join(os.homedir(), '.cache/bmc-ws/e2e')
export const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))

const given = new Set()
/** A port nobody has: below those the system gives to outgoing connections, and never the same twice. */
export async function freePort () {
  for (;;) {
    const port = 12000 + crypto.randomInt(14000)
    if (given.has(port)) continue
    given.add(port)
    const free = await new Promise(resolve => { const s = net.createServer().once('error', () => resolve(false)).listen(port, () => s.close(() => resolve(true))) })
    if (free) return port
  }
}

export class Server {
  /** `mayRefuse`: what a test may bring twice, as a pattern for the line in the log. */
  constructor (name) { this.dir = path.join(BASE, name); this.log = ''; this.mayRefuse = null }

  /** Saved entities that did not come because somebody had their UUID already: lost mobs or items. Pearls are in the file of
   * their thrower and in their chunk, as in vanilla, so one of the two is always refused. */
  refused () { return this.log.split('\n').filter(l => /UUID of added entity already exists/.test(l) && !/already exists: EnderPearl\[/.test(l) && !this.mayRefuse?.test(l)) }

  /** props: server.properties lines, without them a flat world with nothing on it; files: other files; args: command line; bin: another program. */
  async start ({ props = {}, files = {}, args = [], env = {}, keep = false, bin = process.env.BMC_BIN || path.join(ROOT, 'build/bmc') } = {}) {
    if (!keep) fs.rmSync(this.dir, { recursive: true, force: true })
    fs.mkdirSync(this.dir, { recursive: true })
    // A folder used again keeps its settings, the port too.
    const kept = path.join(this.dir, 'server.properties')
    let old; try { old = keep && /^server-port=(\d+)/m.exec(fs.readFileSync(kept, 'utf8'))?.[1] } catch {}
    this.port = Number(old || props['server-port'] || await freePort())
    const all = { 'server-ip': '127.0.0.1', 'online-mode': 'false', 'white-list': 'false', 'level-type': 'minecraft:flat', ...(props['level-type'] ? {} : { 'generate-structures': 'false' }), ...props, 'server-port': this.port }
    if (!keep) fs.writeFileSync(path.join(this.dir, 'server.properties'), Object.entries(all).map(([k, v]) => `${k}=${v}\n`).join(''))
    for (const [k, v] of Object.entries(files)) fs.writeFileSync(path.join(this.dir, k), v)
    this.log = ''; this.code = undefined; this.signal = undefined
    this.startedAt = performance.now()
    this.proc = spawn(bin, args, { cwd: this.dir, env: { ...process.env, ...nobodyAsked(args), BMC_DATA: path.join(ROOT, 'build/bmc.dat'), ...env } })
    this.exited = new Promise(resolve => this.proc.on('exit', (code, signal) => { this.code = code; this.signal = signal; resolve({ code, signal }) }))
    const kill = () => this.proc.kill('SIGKILL')
    process.on('exit', kill)
    this.proc.on('exit', () => process.off('exit', kill))
    for (const s of [this.proc.stdout, this.proc.stderr]) s.on('data', d => { this.log += d })
    // Not the line about RCON: it comes before the packs are read and the world is open.
    while (!this.log.includes('Listening on')) {
      if (this.code !== undefined || performance.now() - this.startedAt > (process.env.BMC_START_MS || 10000)) throw new Error('server did not start: ' + this.log)
      await sleep(2)
    }
    this.startMs = performance.now() - this.startedAt
    return this
  }

  get pid () { return this.proc.pid }
  type (line) { this.proc.stdin.write(line + '\n') }

  /** Asks for a clean stop and gives the exit code; kills after `ms`. */
  async stop (how = 'SIGTERM', ms = 10000) {
    if (how === 'console') this.type('stop'); else this.proc.kill(how)
    const late = setTimeout(() => this.proc.kill('SIGKILL'), ms)
    const r = await this.exited
    clearTimeout(late)
    if (this.refused().length) throw new Error(`saved entities were refused: ${this.refused().join('\n')}`)
    return r
  }

  rssKb () { return Number(/VmRSS:\s+(\d+)/.exec(fs.readFileSync(`/proc/${this.pid}/status`, 'utf8'))[1]) }
  cpuMs () { const f = fs.readFileSync(`/proc/${this.pid}/stat`, 'utf8').split(') ')[1].split(' '); return (Number(f[11]) + Number(f[12])) * 10 }
  fds () { return fs.readdirSync(`/proc/${this.pid}/fd`).length }
}

/** authlib's discovery document and the keys it leads to; `keys` are DER public keys. */
export async function fakeKeys (keys) {
  const s = http.createServer((req, res) => {
    const at = `http://127.0.0.1:${s.address().port}/publickeys`
    res.writeHead(200, { 'content-type': 'application/json' })
    const list = keys.map(k => ({ publicKey: k.toString('base64') }))
    res.end(JSON.stringify(req.url === '/publickeys' ? { profilePropertyKeys: [], playerCertificateKeys: list } : { environment: 'test', product: 'minecraft', discovery: { product: 'minecraft', authentication: { endpoints: { getPublicKeys: { uri: at } } } } }))
  })
  await new Promise(resolve => s.listen(0, '127.0.0.1', resolve))
  return { url: `http://127.0.0.1:${s.address().port}/minecraft/client`, close: () => { s.closeAllConnections(); s.close() } }
}

/** hasJoined as the names say: Unknown* 204, BadJson* garbage, Slow* never answers, others join. */
export async function fakeSessions () {
  const seen = []
  const s = http.createServer((req, res) => {
    const u = new URL(req.url, 'http://x')
    const name = u.searchParams.get('username') || ''
    seen.push({ path: u.pathname, name, serverId: u.searchParams.get('serverId'), ip: u.searchParams.get('ip') })
    if (name.startsWith('Slow')) return
    if (name.startsWith('Unknown')) { res.writeHead(204); return res.end() }
    if (name.startsWith('Broken')) { res.writeHead(503); return res.end('{}') }
    res.writeHead(200, { 'content-type': 'application/json' })
    if (name.startsWith('BadJson')) return res.end('{"id": nonsense')
    const id = name === 'Good' ? '11112222333344445555666677778888' : crypto.createHash('md5').update(name).digest('hex')
    res.end(JSON.stringify({ id, name, properties: [{ name: 'textures', value: 'dGV4dHVyZXM=', signature: 'c2ln' }] }))
  })
  await new Promise(resolve => s.listen(0, '127.0.0.1', resolve))
  return { seen, base: `http://127.0.0.1:${s.address().port}/session/minecraft`, close: () => { s.closeAllConnections(); s.close() } }
}
