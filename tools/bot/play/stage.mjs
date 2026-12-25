// What scenarios are made of: a server of their own, players, and a floor to stand on.
import crypto from 'crypto'
import fs from 'fs'
import { Player, sleep, until, plus, text } from './player.mjs'
import { Server } from './server.mjs'
import { saveMobs } from './saved.mjs'

/// The server has nothing of a feature: not a failure, and never a success.
export class Waiting extends Error { constructor (feature, saw) { super(saw); this.feature = feature } }

export class Stage {
  constructor (opts) { this.opts = opts; this.players = []; this.late = 0; this.server = new Server(opts) }

  get clock () { const all = this.players.map(p => p.gameTime).filter(t => t !== undefined); return all.length ? Math.max(...all) : undefined }

  /// The usual place: a flat world, day, no mobs of its own, nothing that changes by itself.
  /// `saved` has mobs that are there from the start, for `saved()`.
  async begin (props = {}, saved = []) {
    await this.server.start(props)
    if (saved.length) {
      // Our server reads the mobs of a chunk only when the chunk itself was saved, so it has to be there first.
      const chunks = new Set(saved.map(m => `${Math.floor(m.x) >> 4 << 4} ${Math.floor(m.z) >> 4 << 4}`))
      for (const c of chunks) await this.must(`forceload add ${c}`)
      for (const m of saved) await until(async () => /passed/i.test((await this.server.run(`execute if loaded ${Math.floor(m.x)} ${m.y} ${Math.floor(m.z)}`)).text), 5000, 'setting up: a chunk for the mobs does not come')
      await this.must('forceload remove all')
      await this.server.stop()
      saveMobs(this.opts.dir, saved)
      await this.server.start({}, { keep: true })
    }
    for (const rule of ['spawn_mobs false', 'advance_time false', 'advance_weather false', 'random_tick_speed 0']) await this.must(`gamerule ${rule}`)
  }

  /// A console command that has to work: scenarios are set up with them.
  async must (command) {
    const { text } = await this.server.run(command)
    if (/<--\[HERE\]|Unknown or incomplete|Incorrect argument|^No |^Unable|not loaded|unexpected error|^Could not|^Expected|^Invalid|^Unknown/m.test(text)) throw new Error(`setting up: /${command} says: ${text}`)
    return text
  }

  /// `packAnswer`: what they say to the server's resource pack, 1 (no) unless told otherwise. `patience`: how many milliseconds
  /// the chunk they stand in may take.
  async join (name = 'P' + crypto.randomBytes(4).toString('hex'), { packAnswer, patience } = {}) {
    const p = new Player({ host: '127.0.0.1', port: this.server.port, name })
    p.packAnswer = packAnswer; p.patience = patience
    if (this.opts.deaf) {
      const hear = p._hear.bind(p), handle = p._handle.bind(p)
      p._hear = (kind, r, payload) => { if (!this.opts.deaf.includes(kind)) hear(kind, r, payload) }
      p._handle = (state, kind, decoded, entry, raw) => { if (state === 'play' && this.opts.deaf.includes(kind)) { entry.name = `lost ${kind}`; return } handle(state, kind, decoded, entry, raw) }
    }
    if (this.opts.tapes) p.keep()
    this.players.push(p)
    await p.join()
    return p
  }

  /// A stone floor with nothing above it, its middle at x z; gives the place on top of the middle.
  async floor (x, z, { y = -60, wide = 6, block = 'stone' } = {}) {
    await this.must(`forceload add ${x - wide} ${z - wide} ${x + wide} ${z + wide}`)
    await this.untilRuns(`fill ${x - wide} ${y} ${z - wide} ${x + wide} ${y + 6} ${z + wide} air`)
    await this.untilRuns(`fill ${x - wide} ${y - 1} ${z - wide} ${x + wide} ${y - 1} ${z + wide} ${block}`)
    return { x, y, z }
  }

  async untilRuns (command) {
    let said
    for (let i = 0; i < 100; i++) {
      said = (await this.server.run(command)).text
      if (/filled|Changed|No blocks were filled/.test(said)) return
      if (!/not loaded/.test(said)) break
      await sleep(100)
    }
    throw new Error(`setting up: /${command} says: ${said}`)
  }

  /// Puts a player on a place, who then has seen the blocks there.
  async bring (p, at, { dx = 0.5, dz = 0.5, settle = true } = {}) {
    const from = p.moves
    await this.must(`tp ${p.name} ${at.x + dx} ${at.y} ${at.z + dz}`)
    await until(() => p.moves > from, 3000, `setting up: ${p.name} was not teleported`)
    await until(() => p.block(plus(at, 0, -1, 0)) !== undefined, 10000, `setting up: no chunk at ${text(at)}`)
    if (settle) await p.settle()
  }

  async give (p, name, count = 1) {
    const had = p.count(name.replace(/\[.*/, ''))
    await this.must(`give ${p.name} ${name} ${count}`)
    await p.has(name.replace(/\[.*/, ''), had + count, 3000, `setting up: /give ${name}`)
  }

  async set (at, block) { await this.must(`setblock ${text(at)} ${block}`) }

  /// Waits for the first sign of a feature. Without any the scenario waits for it; wrong signs are for asserts.
  async sign (feature, ready, timeout, saw) {
    const none = {}
    try { return await until(ready, timeout, () => { throw none }) } catch (e) { if (e === none) throw new Waiting(feature, typeof saw === 'function' ? saw() : saw); throw e }
  }

  /// The mob of the scenario's `saved` list that stands nearest to `at`: scenarios about mobs need no /summon for them.
  async saved (p, type, at) {
    const away = e => Math.hypot(e.x - at.x - 0.5, e.z - at.z - 0.5)
    return until(() => p.near(type).sort((a, b) => away(a) - away(b))[0], 5000, `the ${type} that was saved in the world is not there`)
  }

  /// A mob or thing by /summon, as `p` sees it.
  async summon (p, type, at, nbt = '') {
    const known = new Set(p.entities.keys())
    const { text: said } = await this.server.run(`summon ${type} ${at.x + 0.5} ${at.y} ${at.z + 0.5} ${nbt}`.trim())
    return this.sign(`/summon ${type}`, () => p.near(type).find(e => !known.has(e.id)), 3000, `no ${type} came into sight; the console said: ${said || 'nothing'}`)
  }

  async end () {
    for (const p of this.players) p.close()
    if (this.opts.tapes) for (const p of this.players) fs.writeFileSync(`${this.opts.tapes}.${p.name}.rec.gz`, p.taped())
    return this.server.stop()
  }
}

export function assert (ok, why) { if (!ok) throw new Error(why) }
export function same (what, got, want) { if (got !== want) throw new Error(`${what}: vanilla has ${want}, the server ${got}`) }
export function near (what, got, want, off = 1e-4) { if (!(Math.abs(got - want) <= off)) throw new Error(`${what}: vanilla has ${want}, the server ${got}`) }
export { sleep, until, plus, text }
