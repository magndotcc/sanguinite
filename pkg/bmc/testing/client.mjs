// Players for the end-to-end tests: tools/bot's client, up to the play state or the refusal.
import assert from 'assert/strict'
import crypto from 'crypto'
import net from 'net'
import { Bot } from '../../../tools/bot/bot.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Connection } from '../../../tools/bot/lib/connection.mjs'
import { sleep } from './server.mjs'

export const bots = []

/** `from`: the loopback address the player comes from; `tweak` may change the client before it speaks.
 *  Connects and logs in; resolves in the world or once the server ended it. */
export async function join (port, name, { online = false, protocol = P.PROTOCOL, intent = 2, host = '127.0.0.1', from = null, tweak = () => {}, until = b => b.state === 'play' && b.packets.some(p => p.name === 'login') } = {}) {
  const b = new Bot({ host, port, name, autoEncrypt: online })
  bots.push(b)
  if (from) b.conn.adoptedSocket = net.connect({ host, port, localAddress: from })
  tweak(b)
  await b.conn.connect()
  b.start()
  b._send('handshake', 'intention', P.handshake(protocol, '127.0.0.1', port, intent))
  b.state = 'login'
  b._send('login', 'hello', P.hello(name, crypto.randomBytes(16)))
  await until_(() => until(b) || b.loginDisconnect || b.disconnectReason || b.closed, 15000)
  if (b.loginDisconnect || b.disconnectReason) await until_(() => b.closed, 3000)
  return b
}
export async function until_ (f, ms, what = f.toString()) {
  const end = Date.now() + ms
  while (!await f()) { if (Date.now() > end) throw new Error('timed out waiting for ' + what); await sleep(5) }
}
export const reason = b => JSON.stringify(b.loginDisconnect ?? b.disconnectReason ?? null)

export async function status (port, host = '127.0.0.1') {
  const c = new Connection({ host, port })
  await c.connect()
  c.send(0, P.handshake(P.PROTOCOL, '127.0.0.1', port, 1))
  c.send(0, P.statusRequest())
  const answer = P.decodeStatusResponse((await c.next(5000)).payload)
  c.send(1, P.pingRequest(77n))
  assert.equal(P.decodePong((await c.next(5000)).payload).time, 77n)
  c.close()
  return answer.data
}

/** Runs the chosen tests of `tests` side by side, `BMC_AT_ONCE` (4) at a time since each starts servers, those named in `alone` afterwards, and exits. */
export async function runTests (tests, { alone = [], limit = 25000, names = process.argv.slice(2) } = {}) {
  const chosen = Object.entries(tests).filter(([n]) => !names.length || names.includes(n))
  const t0 = Date.now(); let failed = 0
  const within = work => Promise.race([work, sleep(limit).then(() => { throw new Error(`no answer within ${limit} ms`) })])
  const one = async ([name, run]) => {
    const at = Date.now()
    try { await within(run()); console.log(`PASS ${name} (${Date.now() - at} ms)`) } catch (e) { failed++; console.log(`FAIL ${name}: ${e.stack.split('\n').slice(0, 8).join(' ')}`) }
  }
  const waiting = chosen.filter(([n]) => !alone.includes(n))
  const next = async () => { while (waiting.length) await one(waiting.shift()) }
  await Promise.all(Array.from({ length: Number(process.env.BMC_AT_ONCE || 4) }, next))
  // Players of the tests before would fill the memory and slow the clients of the next one down.
  for (const t of chosen.filter(([n]) => alone.includes(n))) { for (const b of bots.splice(0)) b.close(); await one(t) }
  for (const b of bots) b.close()
  console.log(`${chosen.length - failed} / ${chosen.length} passed in ${Date.now() - t0} ms`)
  process.exit(failed ? 1 : 0)
}
