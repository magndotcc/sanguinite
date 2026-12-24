#!/usr/bin/env node
// A player's own life: node tools/bot/life.mjs --port N --rcon PORT --password TEXT [--only a,b] [--off]
// Needs a server with gamemode=survival, allow-flight=false and RCON. Each scenario has a player and a place of its own.
// `--off` runs each against a server without its feature: the packets that would tell of it are thrown away on their
// way in. Each must then fail; one that passes checks nothing.
import net from 'net'
import crypto from 'crypto'
import { Bot } from './bot.mjs'
import * as P from './lib/packets.mjs'

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
function assert (ok, text) { if (!ok) throw new Error(text) }

/// A console over RCON.
class Console {
  constructor (host, port, password) { Object.assign(this, { host, port, password, left: Buffer.alloc(0), waiting: [], id: 0 }) }
  async open () {
    this.socket = net.connect(this.port, this.host)
    this.socket.on('data', d => {
      this.left = Buffer.concat([this.left, d])
      while (this.left.length >= 4 && this.left.length >= 4 + this.left.readInt32LE(0)) {
        const n = this.left.readInt32LE(0), f = this.left.subarray(4, 4 + n); this.left = this.left.subarray(4 + n)
        this.waiting.shift()?.({ id: f.readInt32LE(0), text: f.subarray(8, n - 2).toString() })
      }
    })
    await new Promise((resolve, reject) => { this.socket.once('connect', resolve); this.socket.once('error', reject) })
    assert((await this.ask(3, this.password)).id !== -1, 'RCON refuses the password')
  }

  ask (kind, text) {
    const body = Buffer.from(text), b = Buffer.alloc(14 + body.length)
    b.writeInt32LE(10 + body.length, 0); b.writeInt32LE(++this.id, 4); b.writeInt32LE(kind, 8); body.copy(b, 12)
    return new Promise(resolve => { this.waiting.push(resolve); this.socket.write(b) })
  }

  async run (command) { return (await this.ask(2, command)).text }
}

class Liver extends Bot {
  /// One client tick at a place.
  step (to, onGround = true) { return this.moveTo(to.x, to.y, to.z, { onGround }) }
  health (from) { const all = this.packets.slice(from).filter(p => p.name === 'set_health' && p.decoded); return all.length ? all[all.length - 1].decoded.health : null }
  async until (ready, timeout, why) { const end = Date.now() + timeout; while (!ready()) { if (Date.now() > end) throw new Error(typeof why === 'function' ? why() : why); await sleep(25) } }

  /// To a place of their own, standing on stone.
  async settle (rcon, level) {
    const p = { x: 8.5 + level * 48, y: 150, z: 8.5 }
    const seen = this.mark()
    await rcon.run(`tp ${this.name} ${p.x} ${p.y} ${p.z}`)
    await this.until(() => this.packets.slice(seen).some(q => q.name === 'level_chunk_with_light' && q.payload.readInt32BE(0) === Math.floor(p.x / 16) && q.payload.readInt32BE(4) === 0), 15000, 'their chunk does not come')
    const say = await rcon.run(`fill ${p.x - 3.5} 149 5 ${p.x + 3.5} 149 12 stone`)
    await rcon.run(`tp ${this.name} ${p.x} ${p.y} ${p.z}`)
    await sleep(300)
    assert(this.lastPosition.y === p.y, `not where the teleport led, after: ${say}`)
    return p
  }

  /// Up and down again without a chance to be sent back: the way up is no check of anything, the way down is the fall.
  async fall (at, high) {
    for (let y = 0; y <= high; y += 4) { this.step({ ...at, y: at.y + Math.min(y, high) }, false); await sleep(55) }
    for (let y = high; y > 0; y -= 3) { this.step({ ...at, y: at.y + Math.max(y, 0.2) }, false); await sleep(55) }
    this.step(at, true)
  }
}

async function wall_stops ({ a, at, rcon }) {
  await rcon.run(`fill ${at.x + 1.5} 150 8 ${at.x + 1.5} 151 8 stone`)
  await sleep(200)
  const from = a.mark()
  // Vanilla sends back who ends more than a quarter of a block from where they can get to.
  for (let n = 1; n <= 8; n++) { a.step({ ...at, x: at.x + n * 0.25 }); await sleep(55) }
  await a.until(() => a.packets.slice(from).some(p => p.name === 'player_position'), 2000, 'walked through a wall')
  assert(a.lastPosition.x < at.x + 1.25, `put back inside the wall, at ${a.lastPosition.x}`)
  return `sent back to ${a.lastPosition.x}`
}

// Eight blocks up: the server lets a body fall for itself each tick, from where the client says it is. By the eighty
// ticks it falls three blocks in one, and within that of a floor it stands on something and the count starts again.
async function hovering_ends ({ a, at }) {
  let y = at.y
  for (let n = 0; n < 200 && !a.disconnectReason; n++) { y = Math.min(y + 1, at.y + 8); try { await a.step({ ...at, y }, false) } catch { break } await sleep(50) }
  assert(a.disconnectReason, 'may stay in the air for ten seconds')
  assert(JSON.stringify(a.disconnectReason).includes('flying'), `kicked for another reason: ${JSON.stringify(a.disconnectReason)}`)
  return 'kicked for flying'
}

async function fall_hurts ({ a, at }) {
  const from = a.mark()
  await a.fall(at, 10)
  await a.until(() => a.health(from) !== null, 2000, 'nothing hurt')
  // Ten blocks, of which three are safe.
  const least = Math.min(...a.packets.slice(from).filter(p => p.name === 'set_health').map(p => p.decoded.health))
  assert(least === 13, `health went to ${least}, not to 13`)
  return 'ten blocks cost seven points'
}

async function death_and_back ({ a, at }) {
  const from = a.mark()
  await a.fall(at, 40)
  await a.until(() => a.packets.slice(from).some(p => p.name === 'player_combat_kill'), 3000, 'does not die of forty blocks')
  assert(a.health(from) === 0, 'dead with health left')
  assert(a.packets.slice(from).some(p => p.name === 'system_chat'), 'nobody is told')
  const dead = a.mark()
  await sleep(200)
  a.send('play', 'client_command', P.clientCommand(0))
  await a.until(() => a.packets.slice(dead).some(p => p.name === 'respawn'), 3000, 'does not come back')
  await a.until(() => a.health(dead) === 20, 3000, () => `came back with health ${a.health(dead)}`)
  return 'died, came back whole'
}

async function water_drowns ({ a, at, rcon }) {
  await rcon.run(`fill ${at.x - 1.5} 150 7 ${at.x + 1.5} 154 10 glass`)
  const say = await rcon.run(`fill ${at.x - 0.5} 150 8 ${at.x - 0.5} 153 8 water`)
  await sleep(200)
  const from = a.mark(), began = Date.now()
  while (a.health(from) === null || a.health(from) >= 20) {
    if (Date.now() - began > 25000) throw new Error(`can breathe water; fill said: ${say}`)
    a.step(at); await sleep(50)
  }
  const took = Date.now() - began
  assert(took > 12000, `out of air after ${took} ms, not after fifteen seconds`)
  return `out of air after ${took} ms`
}

// `off`: what a server without the feature would never say.
const scenarios = [
  { run: wall_stops, off: ['player_position'] },
  { run: hovering_ends, off: ['disconnect'] },
  { run: fall_hurts, off: ['set_health'] },
  { run: death_and_back, off: ['player_combat_kill', 'set_health'] },
  { run: water_drowns, off: ['set_health'] }
]

async function play (sc, level, opts, rcon) {
  const a = new Liver({ host: opts.host, port: opts.port, name: `L${crypto.randomBytes(5).toString('hex')}` })
  let timer; const began = Date.now()
  try {
    const late = new Promise((resolve, reject) => { timer = setTimeout(() => reject(new Error('took more than 50 s')), 50000) })
    const work = (async () => {
      await a.login()
      const at = await a.settle(rcon, level)
      if (opts.off) {
        const hear = a._onPacket.bind(a)
        a._onPacket = p => { if (a.state === 'play' && sc.off.includes(P.packetName('play', 's2c', p.id))) return; hear(p) }
      }
      return sc.run({ a, at, rcon })
    })()
    return { ok: true, say: await Promise.race([work, late]), ms: Date.now() - began }
  } catch (e) {
    return { ok: false, say: e.message + (a.disconnectReason ? ` (kicked: ${JSON.stringify(a.disconnectReason)})` : ''), ms: Date.now() - began }
  } finally { clearTimeout(timer); a.close() }
}

const arg = (name, other) => { const i = process.argv.indexOf(name); return i < 0 ? other : process.argv[i + 1] }
const opts = { host: arg('--host', '127.0.0.1'), port: Number(arg('--port', 25565)), off: process.argv.includes('--off') }
const only = arg('--only', '').split(',').filter(Boolean)
const chosen = scenarios.filter(s => !only.length || only.includes(s.run.name))
if (!chosen.length || only.some(n => !scenarios.some(s => s.run.name === n))) { console.error(`scenarios: ${scenarios.map(s => s.run.name).join(', ')}`); process.exit(2) }
const rcon = new Console(opts.host, Number(arg('--rcon', 25575)), arg('--password', ''))
await rcon.open()
const results = await Promise.all(chosen.map(sc => play(sc, scenarios.indexOf(sc), opts, rcon)))
let bad = 0
results.forEach((r, i) => {
  const right = r.ok !== opts.off
  if (!right) bad++
  console.log(`${right ? 'PASS' : 'FAIL'} ${chosen[i].run.name}${opts.off ? ' without its feature' : ''} (${r.ms} ms): ${r.say}`)
})
process.exit(bad ? 1 : 0)
