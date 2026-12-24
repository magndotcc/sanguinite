// The management server on the running program: JSON-RPC over WebSocket, with and without TLS, and what it does to the game.
import assert from 'assert/strict'
import crypto from 'crypto'
import fs from 'fs'
import net from 'net'
import path from 'path'
import tls from 'tls'
import { Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'

const SECRET = 'a'.repeat(40)
/** A WebSocket client (RFC 6455) that keeps what it hears. */
class Manager {
  constructor (port, { secret = SECRET, ca = null, headers = {} } = {}) {
    this.heard = []; this.buf = Buffer.alloc(0); this.closed = false; this.head = null; this.n = 0; this.parts = []
    this.key = crypto.randomBytes(16).toString('base64')
    const hello = () => this.s.write(['GET / HTTP/1.1', 'Host: localhost', 'Upgrade: websocket', 'Connection: Upgrade', `Sec-WebSocket-Key: ${this.key}`, 'Sec-WebSocket-Version: 13',
      ...(secret === null ? [] : [`Authorization: Bearer ${secret}`]), ...Object.entries(headers).map(([k, v]) => `${k}: ${v}`), '', ''].join('\r\n'))
    this.s = ca ? tls.connect({ port, host: '127.0.0.1', ca, checkServerIdentity: () => undefined }, hello) : net.connect(port, '127.0.0.1', hello)
    this.s.on('error', e => { this.error = e }); this.s.on('close', () => { this.closed = true }); this.s.on('data', d => this.feed(d))
  }
  feed (d) {
    this.buf = Buffer.concat([this.buf, d])
    if (!this.head) {
      const end = this.buf.indexOf('\r\n\r\n'); if (end < 0) return
      this.head = this.buf.subarray(0, end).toString(); this.buf = this.buf.subarray(end + 4)
    }
    while (this.buf.length >= 2) {
      const op = this.buf[0] & 15, fin = this.buf[0] >> 7; assert.equal(this.buf[1] & 128, 0, 'a server does not mask')
      let n = this.buf[1] & 127, at = 2
      if (n === 126) { if (this.buf.length < 4) return; n = this.buf.readUInt16BE(2); at = 4 } else if (n === 127) { if (this.buf.length < 10) return; n = Number(this.buf.readBigUInt64BE(2)); at = 10 }
      if (this.buf.length < at + n) return
      const body = Buffer.from(this.buf.subarray(at, at + n)); this.buf = this.buf.subarray(at + n)
      if (op === 8) { this.goodbye = true; continue }
      this.parts.push(body); if (fin) { this.heard.push(JSON.parse(Buffer.concat(this.parts).toString())); this.parts = [] }
    }
  }
  write (text) {
    const t = Buffer.from(text), mask = crypto.randomBytes(4), head = t.length < 126 ? Buffer.from([0x81, 128 | t.length]) : Buffer.from([0x81, 128 | 126, t.length >> 8, t.length & 255])
    for (let i = 0; i < t.length; i++) t[i] ^= mask[i & 3]
    this.s.write(Buffer.concat([head, mask, t]))
  }
  async open () { await until_(() => this.head || this.closed || this.error, 5000, 'an answer to the handshake'); return this }
  async ask (method, params) {
    const id = ++this.n
    this.write(JSON.stringify({ jsonrpc: '2.0', id, method: `minecraft:${method}`, ...(params ? { params } : {}) }))
    await until_(() => this.closed || this.heard.some(h => h.id === id), 5000, `an answer to ${method}`)
    const got = this.heard.find(h => h.id === id)
    assert(got, `the connection ended at ${method}`); assert(!got.error, `${method}: ${JSON.stringify(got.error)}`)
    return got.result
  }
  told (name) { return this.heard.filter(h => h.method === `minecraft:notification/${name}`) }
  async news (name, count = 1) { await until_(() => this.told(name).length >= count, 5000, `the notification ${name}`); return this.told(name).at(-1).params?.[0] }
}

async function open (name, props = {}, more = {}) {
  const s = new Server(name), at = await freePort()
  await s.start({ props: { 'management-server-enabled': 'true', 'management-server-host': '127.0.0.1', 'management-server-port': at, 'management-server-secret': SECRET, 'management-server-tls-enabled': 'false', ...props }, ...more })
  return Object.assign(s, { at })
}
const setting = (s, key) => new RegExp(`^${key}=(.*)$`, 'm').exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))?.[1]
const refused = port => new Promise(resolve => { const c = net.connect(port, '127.0.0.1', () => { c.destroy(); resolve(false) }); c.on('error', () => resolve(true)) })

const tests = {
  async off_by_default () {
    const s = new Server('manage-off'), at = await freePort()
    await s.start({ props: { 'management-server-port': at } })
    assert(await refused(at), 'something listens though nobody turned it on')
    assert.doesNotMatch(s.log, /Json-RPC/)
    assert.equal((await s.stop()).code, 0)
  },

  async only_with_the_secret () {
    const s = await open('manage-secret')
    assert.match(s.log, /Json-RPC Management connection listening on 127\.0\.0\.1:\d+/)
    const no = await new Manager(s.at, { secret: 'b'.repeat(40) }).open(); assert.match(no.head, /^HTTP\/1\.1 401/)
    const none = await new Manager(s.at, { secret: null }).open(); assert.match(none.head, /^HTTP\/1\.1 401/)
    const m = await new Manager(s.at).open(); assert.match(m.head, /^HTTP\/1\.1 101/)
    assert(m.head.includes(crypto.createHash('sha1').update(m.key + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64')))
    const all = await m.ask('server/status'); assert.equal(all.started, true); assert.equal(all.version.protocol, 779)
    // Nonsense ends or answers, and never the server.
    const bad = await new Manager(s.at).open(); bad.write('{"jsonrpc"'); bad.s.write(crypto.randomBytes(300)); await sleep(200)
    net.connect(s.at, '127.0.0.1').write(crypto.randomBytes(5000))
    assert.equal((await m.ask('server/status')).started, true)
    assert.equal((await s.stop()).code, 0)
  },

  async players_and_lists () {
    const s = await open('manage-players'), m = await new Manager(s.at).open()
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    assert.equal((await m.news('players/joined')).name, 'Rita')
    assert.deepEqual((await m.ask('players')).map(p => p.name), ['Rita'])
    const said = b.packets.length
    assert.equal(await m.ask('server/system_message', [{ message: { literal: 'hello all' }, overlay: false }]), true)
    await until_(() => b.packets.slice(said).some(p => p.name === 'system_chat'), 3000, 'the message')
    await m.ask('operators/add', [[{ player: { name: 'Rita' }, permissionLevel: 3 }]])
    assert.equal((await m.news('operators/added')).permissionLevel, 3)
    await until_(() => /Rita/.test(fs.existsSync(path.join(s.dir, 'ops.json')) && fs.readFileSync(path.join(s.dir, 'ops.json'), 'utf8')), 3000, 'ops.json')
    // The console's commands are told, too.
    s.type('deop Rita'); await m.news('operators/removed')
    s.type('whitelist add Paul'); assert.equal((await m.news('allowlist/added')).name, 'Paul')
    assert.deepEqual((await m.ask('allowlist')).map(p => p.name), ['Paul'])
    s.type('ban-ip 10.1.2.3'); assert.equal((await m.news('ip_bans/added')).ip, '10.1.2.3')
    await m.ask('bans/add', [[{ player: { name: 'Karl' }, reason: 'why' }]]); assert.equal((await m.news('bans/added')).reason, 'why')
    s.type('pardon Karl'); assert.equal((await m.news('bans/removed')).name, 'Karl')
    await m.ask('players/kick', [[{ player: { name: 'Rita' }, message: { literal: 'out' } }]])
    await until_(() => b.closed, 3000, 'the kick'); assert.match(reason(b), /out/)
    await m.news('players/left'); await sleep(300)
    assert.equal(m.told('players/left').length, 1, 'gone twice'); assert.deepEqual(await m.ask('players'), [])
    assert.equal((await s.stop()).code, 0)
  },

  async settings_and_rules () {
    const s = await open('manage-settings'), m = await new Manager(s.at).open()
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    for (const [name, value, key, text] of [['max_players', 7, 'max-players', '7'], ['motd', 'New words', 'motd', 'New words'], ['view_distance', 4, 'view-distance', '4'], ['simulation_distance', 3, 'simulation-distance', '3'],
      ['difficulty', 'hard', 'difficulty', 'hard'], ['allow_flight', true, 'allow-flight', 'true'], ['spawn_protection_radius', 2, 'spawn-protection', '2'], ['player_idle_timeout', 5, 'player-idle-timeout', '5'],
      ['pause_when_empty_seconds', 30, 'pause-when-empty-seconds', '30'], ['entity_broadcast_range', 50, 'entity-broadcast-range-percentage', '50'], ['use_allowlist', false, 'white-list', 'false'],
      ['hide_online_players', true, 'hide-online-players', 'true'], ['accept_transfers', true, 'accepts-transfers', 'true']]) {
      const param = await m.ask(`serversettings/${name}/set`, [value])
      assert.deepEqual(param, value, name); assert.deepEqual(await m.ask(`serversettings/${name}`), value, name)
      await until_(() => setting(s, key) === text, 3000, `${key}=${text} in server.properties`)
    }
    for (const name of ['set_chunk_cache_radius', 'set_simulation_distance', 'change_difficulty']) await until_(() => b.packets.some(p => p.name === name), 2000, name)
    await m.ask('serversettings/game_mode/set', ['creative']); await m.ask('serversettings/force_game_mode/set', [true])
    await until_(() => b.packets.some(p => p.name === 'game_event'), 2000, 'the forced game mode')
    s.type('gamerule keep_inventory true'); const rule = await m.news('gamerules/updated'); assert.equal(rule.key, 'minecraft:keep_inventory'); assert.equal(rule.value, true)
    await m.ask('gamerules/update', [{ key: 'minecraft:random_tick_speed', value: 9 }])
    assert.equal((await m.ask('gamerules')).find(r => r.key === 'minecraft:random_tick_speed').value, 9)
    b.close(); assert.equal((await s.stop()).code, 0)
    // They are still so the next time.
    await s.start({ keep: true }); const again = await new Manager(s.at).open()
    assert.equal(await again.ask('serversettings/max_players'), 7); assert.equal(await again.ask('serversettings/motd'), 'New words')
    assert.equal((await s.stop()).code, 0)
  },

  async heartbeat_save_and_stop () {
    const s = await open('manage-stop', { 'status-heartbeat-interval': 1 }), m = await new Manager(s.at).open()
    await m.news('server/status', 2); assert.equal(m.told('server/status')[0].params[0].started, true)
    assert.equal(await m.ask('server/save', [true]), true); await m.news('server/saving'); await m.news('server/saved')
    assert.equal(await m.ask('server/stop'), true)
    await m.news('server/stopping'); await m.news('server/saving', 2); await m.news('server/saved', 2)
    await until_(() => m.closed, 5000, 'the end of the connection')
    assert.equal((await s.exited).code, 0)
  },

  async with_tls () {
    // openssl makes the key store; every test machine has it.
    const { execFileSync } = await import('child_process')
    const tmp = path.join(new Server('manage-keys').dir); fs.rmSync(tmp, { recursive: true, force: true }); fs.mkdirSync(tmp, { recursive: true })
    const run = (...a) => execFileSync('openssl', a, { cwd: tmp, stdio: 'pipe' })
    run('req', '-x509', '-newkey', 'ec', '-pkeyopt', 'ec_paramgen_curve:prime256v1', '-nodes', '-keyout', 'key.pem', '-out', 'cert.pem', '-days', '30', '-subj', '/CN=localhost', '-addext', 'basicConstraints=critical,CA:FALSE')
    run('pkcs12', '-export', '-inkey', 'key.pem', '-in', 'cert.pem', '-out', 'keys.p12', '-passout', 'pass:pw')
    const s = await open('manage-tls', { 'management-server-tls-enabled': 'true', 'management-server-tls-keystore': path.join(tmp, 'keys.p12'), 'management-server-tls-keystore-password': 'pw' })
    const ca = fs.readFileSync(path.join(tmp, 'cert.pem'))
    const all = await Promise.all(Array.from({ length: 8 }, () => new Manager(s.at, { ca }).open()))
    for (const m of all) { assert.match(m.head ?? String(m.error), /^HTTP\/1\.1 101/); assert.equal((await m.ask('server/status')).started, true) }
    assert((await all[0].ask('gamerules')).length > 50)
    const plain = await new Manager(s.at).open(); assert.doesNotMatch(plain.head ?? '', /101/)
    all[1].s.destroy(); await sleep(100); assert.equal((await all[0].ask('server/status')).started, true)
    assert.equal((await s.stop()).code, 0)
    // As in vanilla the server does not start without its keys.
    await assert.rejects(open('manage-nokeys', { 'management-server-tls-enabled': 'true' }), /did not start/)
  },

  async idle_players_go () {
    const s = await open('manage-idle', { 'player-idle-timeout': 1 })
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    const from = performance.now(); await until_(() => b.closed, 75000, 'the end of the idle one')
    assert(performance.now() - from > 55000, 'too soon'); assert.match(reason(b), /idling/)
    assert.equal((await s.stop()).code, 0)
  }
}
await runTests(tests, { limit: 85000 })
