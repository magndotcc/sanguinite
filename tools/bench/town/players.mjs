// The players of the scene `town`: the playtest's player, each with one thing to do for as long as the scene lasts. Everybody counts
// what the server confirmed, not what they tried, so that a server on which nothing works anymore is no fast one. A worker thread
// drives its share of them; ../measure.mjs starts the workers.
import { parentPort, workerData } from 'worker_threads'
import { monitorEventLoopDelay } from 'perf_hooks'
import { Player, sleep, until, plus, UP } from '../../bot/play/player.mjs'
import * as ids from '../../bot/play/ids.mjs'
import { Writer } from '../../bot/lib/wire.mjs'

const { port, view, seed, cast } = workerData
/// The same numbers in every run: each player has their own.
function dice (n) { let a = (seed ^ Math.imul(n + 1, 0x9E3779B1)) >>> 0; return () => { a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296 } }

class Townsman extends Player {
  constructor (who, n) {
    super({ port, name: who.name, viewDistance: view, record: false })
    Object.assign(this, { who, dice: dice(n), done: 0, extra: {}, faults: {}, dropped: 0, received: 0 })
    this.patience = 60000
    const conn = this.conn; const hear = this._onPacket.bind(this)
    this._onPacket = p => { this.received += p.payload.length + 1; hear(p); this._forget() }
  }

  // The test client keeps every packet for its waiters. Here only the last ones: a scene has millions. Places in the list are
  // counted from its beginning all the same.
  _forget () { if (this.packets.length > 6000 && !this.waiters.length) { this.packets.splice(0, 4000); this.dropped += 4000; this.lastBlockUpdates.length = 0; this.keepAlives.length = 0; this.chunkBatchSizes.length = 0; this.healths.splice(0, this.healths.length - 1); this.gone.clear(); this.texts.splice(0, this.texts.length - 20) } }
  mark () { return this.dropped + this.packets.length }
  waitFor (ready, timeout, after = 0) { return super.waitFor(ready, timeout, Math.max(0, after - this.dropped)) }

  pick (all) { return all[Math.floor(this.dice() * all.length)] }
  extraDone (what, n = 1) { this.extra[what] = (this.extra[what] ?? 0) + n }
  /// One round of what they do. What goes wrong is counted and the next round begins: a zombie may stand in the way.
  async live () {
    while (!this.closed && !this.stopped) {
      const from = Date.now()
      try { await this[this.who.role]() } catch (e) {
        const why = e.message.replace(/-?\d+(\.\d+)?/g, '#').slice(0, 90); this.faults[why] = (this.faults[why] ?? 0) + 1
        this.goal = null; if (this.window) await this.shut().catch(() => {})
      }
      if (Date.now() - from < 50) await sleep(50)
    }
  }

  /// Breaks a block and waits until the server says it is gone; longer when it is a harder one.
  async clear (p, ticks) {
    const there = this.block(p)
    if (there === undefined || ids.isAir(there) || /water|lava/.test(ids.blockName(there))) return false
    for (const t of [ticks, ticks * 3, ticks * 8]) {
      await this.dig(p, t)
      const gone = await until(() => { const now = this.block(p); return now !== there && now !== undefined }, 600, '').catch(() => false)
      if (gone) { this.done++; return true }
    }
    throw new Error(`a block does not break: ${ids.blockName(there)}`)
  }

  // Two blocks high and straight on, a torch now and then; another way when water, lava or a hole is ahead.
  async miner () {
    this.way ??= this.pick([[1, 0], [-1, 0], [0, 1], [0, -1]])
    if (!/pickaxe/.test(this.cells[this.held]?.name ?? '')) await this.hold('diamond_pickaxe')
    const f = this.feet(); const [dx, dz] = this.way; const next = plus(f, dx, 0, dz)
    const name = p => this.blockName(p); const wet = p => /water|lava/.test(name(p))
    // Sand and gravel would fall in, and nobody opens a lake over their head: another way, and out of a corner by closing what is wet.
    if ([next, plus(next, 0, 1, 0), plus(next, 0, 2, 0), plus(next, dx, 0, dz), plus(next, dx, 1, dz)].some(p => wet(p) || /sand$|gravel/.test(name(p)))) {
      this.way = this.pick([[dz, dx], [-dz, -dx], [-dx, -dz]]); this.extraDone('turns')
      if (++this.lost < 7) return // else through it: they can breathe there and don't burn
    }
    this.lost = 0
    // Over a hole: a block against the side of the one they stand on.
    if ((ids.topOf(this.block(plus(next, 0, -1, 0)) ?? 0) < 1 || wet(plus(next, 0, -1, 0)))) {
      const side = dx > 0 ? 5 : dx < 0 ? 4 : dz > 0 ? 3 : 2; await this.place(plus(f, 0, -1, 0), side, 'cobblestone', 1500); this.extraDone('bridges'); await this.hold('diamond_pickaxe')
    }
    for (const p of [plus(next, 0, 1, 0), next]) await this.clear(p, /deepslate/.test(this.blockName(p)) ? 13 : 6)
    await this.walk(next.x + 0.5, next.z + 0.5, { timeout: 4000, within: 0.2 })
    if (++this.steps % 8 === 0) { await this.place(plus(this.feet(), 0, -1, 0), UP, 'torch', 1500).catch(() => {}); await this.hold('diamond_pickaxe') }
  }
  steps = 0; lost = 0

  // A ring of blocks around themselves, two high, and down again.
  async builder () {
    const o = this.who.at; const ring = [[-2, -1], [-2, 0], [-2, 1], [2, -1], [2, 0], [2, 1], [-1, 2], [0, 2], [1, 2], [-1, -2], [0, -2], [1, -2]]
    if (Math.hypot(this.at.x - o.x - 0.5, this.at.z - o.z - 0.5) > 0.3) await this.walk(o.x + 0.5, o.z + 0.5)
    for (const y of [0, 1]) for (const [x, z] of ring) {
      if (this.stopped) return
      const p = plus(o, x, y, z); if (this.block(p) !== 0) continue
      await this.place(plus(p, 0, -1, 0), UP, 'cobblestone', 2000); this.done++
    }
    await this.hold('diamond_pickaxe')
    for (const y of [1, 0]) for (const [x, z] of ring) { if (this.stopped) return; await this.clear(plus(o, x, y, z), 8) }
  }

  // From villager to villager, buying what the emeralds and goods in the pocket are enough for.
  async trader () {
    const all = this.near('villager', 24); if (!all.length) throw new Error('no villager in sight')
    const v = this.pick(all.slice(0, 10))
    await this.walk(v.x, v.z, { within: 2.2, timeout: 6000 })
    await this.empty().catch(() => {}); this.interact(v)
    await until(() => this.window?.offers && this.window.filled, 2500, 'a villager does not trade')
    const i = this.window.offers.findIndex(f => !f.out && f.uses < f.most && this.count(f.cost.name) >= f.cost.count && !f.also)
    if (i < 0) { this.extraDone('nothing to buy'); await this.shut(); return }
    const f = this.window.offers[i]; const had = this.count(f.gives.name); const w = new Writer(); w.varint(i); this.send('play', 'select_trade', w)
    await until(() => this.slot(2)?.name === f.gives.name, 2000, 'the goods are not laid out')
    await this.click(2); await until(() => this.cursor?.name === f.gives.name || this.count(f.gives.name) > had, 2000, 'the goods do not come'); this.done++
    await this.shut()
  }

  // Opens the chests of the store and the furnaces and moves things about.
  async keeper () {
    const [x, z] = this.pick(this.who.chests)
    await this.walk(x + 0.5, z + 1.6, { timeout: 8000, within: 0.3 })
    await this.open({ x, y: this.who.at.y, z }, this.who.menu ?? 'generic_9x6', UP)
    for (let k = 0; k < 4 && !this.stopped; k++) { const n = Math.floor(this.dice() * 54); if (this.slot(n)) await this.shift(n) }
    for (let k = 0; k < 4 && !this.stopped; k++) { const c = this.cells.findIndex((s, i) => s && i >= 9 && i < 36); if (c >= 0) await this.shift(this.slotOf(c)) }
    await this.shut(); this.done++
  }

  // Feeds the animals of a pen, whoever still takes something.
  async farmer () {
    const beast = this.pick(this.near(this.who.beast, 20).slice(0, 12)); if (!beast) throw new Error('no animals in sight')
    await this.hold(this.who.food); await this.walk(beast.x, beast.z, { within: 2, timeout: 5000 })
    const had = this.count(this.who.food); this.interact(beast)
    if (await until(() => this.count(this.who.food) < had, 700, '').catch(() => false)) this.done++; else this.extraDone('not hungry')
  }

  // Cuts the wheat of a field plant by plant and sows again.
  async harvester () {
    const [x0, z0, x1] = this.who.field; this.plant = ((this.plant ?? -1) + 1) % (x1 - x0 + 1); const p = { x: x0 + this.plant, y: this.who.at.y, z: z0 }
    await this.walk(p.x + 0.5, p.z + 1.5, { within: 0.4, timeout: 5000 })
    if (this.blockName(p) === 'wheat') { await this.dig(p, 0); await this.sees(p, 'air', 1500) }
    await this.hold('wheat_seeds'); await this.use(plus(p, 0, -1, 0), UP); await this.sees(p, 'wheat', 1500); this.done++
  }

  // Beside a spawner in a dark room: strikes whatever comes near.
  async fighter () {
    const foe = [...this.entities.values()].filter(e => FOES.has(e.type) && Math.hypot(e.x - this.at.x, e.y - this.at.y - 1, e.z - this.at.z) < 3.4)[0]
    if (!foe) { await sleep(200); return }
    await this.lookAt({ x: foe.x, y: foe.y + 0.8, z: foe.z }); this.hit(foe); this.extraDone('strikes'); await sleep(620)
    if (!this.entities.has(foe.id)) this.done++
  }

  async stroller () {
    const from = { ...this.at }; this.corner = ((this.corner ?? -1) + 1) % this.who.way.length; const [x, z] = this.who.way[this.corner]
    await this.walk(x, z, { sprint: true, within: 0.5, timeout: 25000 }); this.done += Math.round(Math.hypot(this.at.x - from.x, this.at.z - from.z))
    if (this.dice() < 0.3) this.chat(this.pick(['hello', 'who has iron?', 'nice house', 'back in a minute']))
  }

  // Walks about in the wild around their hut.
  async wanderer () {
    this.swim = true
    const o = this.who.at; const from = { ...this.at }; const a = this.dice() * 2 * Math.PI; const far = 8 + this.dice() * 30
    try { await this.walk(o.x + Math.cos(a) * far, o.z + Math.sin(a) * far, { within: 1, timeout: 6000, sprint: this.dice() < 0.5 }) } catch (e) { // up against something: through it
      const f = this.feet(); const x = Math.round(Math.cos(a)); const z = Math.round(Math.sin(a)); await this.hold('diamond_pickaxe')
      for (const y of [2, 1]) for (const p of [plus(f, 0, y, 0), plus(f, x, y, z)]) await this.clear(p, 8).catch(() => {})
      throw e
    } finally { this.done += Math.round(Math.hypot(this.at.x - from.x, this.at.z - from.z)) }
    if (this.dice() < 0.4) { const f = this.feet(); await this.hold('diamond_pickaxe'); await this.clear(plus(f, 1, 0, 0), 8).catch(() => {}) }
  }

  // With elytra and rockets from town to town, high up.
  async flier () {
    const goals = this.who.way; this.leg ??= 0
    if (!this.gliding) {
      if (this.ground) { this.extraDone('landings'); this.jump(); await sleep(350) }
      this.gliding = { x: 0.1, y: Math.max(-0.5, this.speed), z: 0 }; this.act(6); this.flown = { ...this.at }
    }
    const [x, z] = goals[this.leg % goals.length]
    if (Math.hypot(x - this.at.x, z - this.at.z) < 60) this.leg++
    // Level flight sinks slowly; a rocket whenever they are slow or low.
    this.look(Math.atan2(-(x - this.at.x), z - this.at.z) * 180 / Math.PI, this.at.y < this.who.height ? -20 : 4)
    const pace = this.gliding ? Math.hypot(this.gliding.x, this.gliding.z) : 0
    if ((pace < 0.9 || this.at.y < this.who.height - 10) && !this.near('firework_rocket', 12).length) { await this.hold('firework_rocket'); await this.useItem(); this.extraDone('rockets'); await sleep(300) }
    await sleep(200)
    this.done += Math.hypot(this.at.x - this.flown.x, this.at.z - this.flown.z); this.flown = { ...this.at }
  }

  report () {
    return { name: this.who.name, role: this.who.role, done: Math.round(this.done), extra: this.extra, faults: this.faults, closed: this.closed, error: this.closed ? this.disconnectReason?.text ?? this.connectionError?.message ?? 'closed' : undefined, bytes: this.received, chunks: this.chunkBatchSizes.reduce((a, b) => a + b, 0), corrections: this.moves ?? 0, entities: this.entities.size, known: this.world.size, broken: this.broken.slice(0, 3), deaths: this.deaths ?? 0, waited: this.waited ?? 0, at: this.at, tick: this.gameTime, now: Date.now() }
  }
}
const FOES = new Set(['zombie', 'skeleton', 'creeper', 'spider', 'witch', 'zombie_villager', 'enderman', 'husk', 'stray', 'cave_spider', 'slime', 'drowned'])

let people = []; const lag = monitorEventLoopDelay({ resolution: 10 }); lag.enable()
parentPort.on('message', async m => {
  const answer = r => parentPort.postMessage({ id: m.id, ...r })
  try {
    if (m.do === 'join') {
      people = cast.map(([who, n]) => new Townsman(who, n))
      await Promise.all(people.map(async (p, i) => { await sleep(i * 100); await p.join() }))
    }
    if (m.do === 'begin') for (const p of people) {
      // Where they were sent, with the blocks around them there.
      await until(() => p.block(p.feet()) !== undefined, 60000, `${p.name}: the chunks around ${p.who.at.x} ${p.who.at.z} never came`)
      p.life = p.live()
    }
    if (m.do === 'zero') lag.reset()
    if (m.do === 'zero') for (const p of people) { p.done = 0; p.extra = {}; p.faults = {}; p.received = 0; p.moves = 0; p.waited = 0 }
    if (m.do === 'close') { for (const p of people) { p.stopped = true; p.close() } }
    answer({ lag: lag.percentile(99) / 1e6, people: people.map(p => p.report()) })
    if (m.do === 'close') process.exit(0)
  } catch (e) { answer({ failed: e.message, people: people.map(p => p.report()) }) }
})
