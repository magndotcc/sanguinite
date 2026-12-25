// The server under test, in a folder of its own, with its console.
import { spawn } from 'child_process'
import fs from 'fs'
import path from 'path'
import { nobodyAsked } from './nobody.mjs'
import { sleep } from './player.mjs'

// A runner that falls over takes its servers with it: they would hold the ports of the next run.
const running = new Set()
process.on('exit', () => { for (const proc of running) proc.kill('SIGKILL') })
for (const signal of ['SIGINT', 'SIGTERM', 'SIGHUP']) process.on(signal, () => process.exit(130))

export class Server {
  /// `cpus`: the processors it may use, as `taskset` takes them.
  constructor ({ bin, data, dir, port, args = [], cpus }) { Object.assign(this, { bin, data, dir, port, args, cpus, log: '', asked: Promise.resolve() }) }

  async start (props = {}, { keep = false } = {}) {
    if (!keep) {
      fs.rmSync(this.dir, { recursive: true, force: true })
      fs.mkdirSync(this.dir, { recursive: true })
      const all = {
        'server-ip': '127.0.0.1', 'server-port': this.port, 'online-mode': 'false', 'white-list': 'false', 'spawn-protection': 0, gamemode: 'survival', difficulty: 'normal',
        'level-type': 'minecraft\\:flat', 'level-seed': 'playtest', 'generate-structures': 'false', 'view-distance': 5, 'simulation-distance': 5, 'pause-when-empty-seconds': 0, ...props
      }
      fs.writeFileSync(path.join(this.dir, 'server.properties'), Object.entries(all).map(([k, v]) => `${k}=${v}\n`).join(''))
    }
    this.log = ''; this.ended = null
    const proc = this.proc = spawn(...(this.cpus ? ['taskset', ['-c', this.cpus, this.bin, ...this.args]] : [this.bin, this.args]), { cwd: this.dir, env: { ...process.env, ...nobodyAsked(this.args), BMC_DATA: this.data, ...this.env } })
    running.add(proc); proc.on('exit', () => running.delete(proc))
    proc.on('error', e => { this.ended = { code: null, signal: e.message } })
    proc.stdin.on('error', () => {})
    this.exited = new Promise(resolve => proc.on('exit', (code, signal) => { this.ended = { code, signal }; resolve(this.ended) }))
    for (const s of [proc.stdout, proc.stderr]) s.on('data', d => { this.log += d; try { fs.appendFileSync(path.join(this.dir, 'out.log'), d) } catch (e) { if (e.code !== 'ENOENT') throw e } })
    const end = Date.now() + 60000
    while (!/started in|Done \(/.test(this.log)) {
      if (this.ended || Date.now() > end) throw new Error(`the server did not start: ${this.log.slice(-600)}`)
      await sleep(20)
    }
  }

  /// Types a command at the console and gives what was said to it, with the game time after it.
  run (command) {
    const work = this.asked.then(async () => {
      const from = this.log.length
      // Asked for the time itself, one answer is all: a second would be taken for that to the next command.
      this.proc.stdin.write(command === 'time query gametime' ? `${command}\n` : `${command}\ntime query gametime\n`)
      const end = Date.now() + 10000
      for (;;) {
        const m = /The game time is (\d+)/.exec(this.log.slice(from))
        if (m) return { text: this.log.slice(from, from + m.index).split('\n').map(l => l.replace(/^\[[^\]]*\] \[[^\]]*\]: /, '')).filter(l => l && !/joined the game|left the game|logged in with/.test(l) && !/^\[[^\]]*\] \[[^\]]*\]: $/.test(l)).join('\n'), tick: Number(m[1]) }
        if (this.ended) throw new Error(`the server has ended (${JSON.stringify(this.ended)}) at /${command}: ${this.log.slice(-800)}`)
        if (Date.now() > end) throw new Error(`the console did not answer /${command}: ${this.log.slice(from).slice(-300)}`)
        await sleep(4)
      }
    })
    this.asked = work.catch(() => {})
    return work
  }

  /// The game time in ticks.
  async tick () { return (await this.run('time query gametime')).tick }

  async stop () {
    if (this.ended) return this.ended
    this.proc.stdin.write('stop\n')
    const late = setTimeout(() => this.proc.kill('SIGKILL'), 20000)
    const how = await this.exited
    clearTimeout(late)
    const refused = this.refused()
    if (refused.length) throw Object.assign(new Error(`saved entities were refused: ${refused.join(' | ')}`), { how })
    return how
  }

  /// Saved entities that did not come since the last start because somebody had their UUID already: the mob or thing is lost.
  /// Pearls are saved with their thrower and with their chunk, as in vanilla, so one of the two is always refused. A scenario
  /// that rightly brings somebody twice says so in `mayRefuse`, a pattern for the line.
  refused () { return this.log.split('\n').filter(l => /UUID of added entity already exists/.test(l) && !/already exists: EnderPearl\[/.test(l) && !this.mayRefuse?.test(l)) }

  kill () { if (!this.ended) this.proc?.kill('SIGKILL') }
}
