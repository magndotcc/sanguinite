// The management server on the running program: JSON-RPC over WebSocket, with and without TLS, and what it does to the game.
import assert from 'assert/strict'
import { execFileSync } from 'child_process'
import crypto from 'crypto'
import fs from 'fs'
import net from 'net'
import path from 'path'
import tls from 'tls'
import { ROOT, Server, freePort, sleep } from './server.mjs'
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

/** Data files of which `mcgen.dat` is a pipe: the server stops where it reads it, until `more` gives it the data. */
function held (name) {
  const dir = new Server(name + '-data').dir; fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true })
  for (const f of fs.readdirSync(path.join(ROOT, 'build'))) if (/\.(dat|pack)$/.test(f) && f !== 'mcgen.dat') fs.symlinkSync(path.join(ROOT, 'build', f), path.join(dir, f))
  const pipe = path.join(dir, 'mcgen.dat'); execFileSync('mkfifo', [pipe])
  return { env: { BMC_DATA: path.join(dir, 'bmc.dat') }, more: () => fs.promises.writeFile(pipe, fs.readFileSync(path.join(ROOT, 'build/mcgen.dat'))) }
}
/** The first client to get through, from before the port is open. */
async function first (port, options) {
  for (let i = 0; i < 1000; i++) { const m = await new Manager(port, options).open(); if (m.head) return m; await sleep(5) }
  throw new Error('nobody opened the management port')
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
    s.type('whitelist add Paul'); assert.equal((await m.news('allowlist/added')).name, 'paul')
    assert.deepEqual((await m.ask('allowlist')).map(p => p.name), ['paul'])
    s.type('ban-ip 10.1.2.3'); assert.equal((await m.news('ip_bans/added')).ip, '10.1.2.3')
    await m.ask('bans/add', [[{ player: { name: 'karl' }, reason: 'why' }]]); assert.equal((await m.news('bans/added')).reason, 'why')
    s.type('pardon Karl'); assert.equal((await m.news('bans/removed')).name, 'karl')
    await m.ask('players/kick', [[{ player: { name: 'Rita' }, message: { literal: 'out' } }]])
    await until_(() => b.closed, 3000, 'the kick'); assert.match(reason(b), /out/)
    await m.news('players/left'); await sleep(300)
    assert.equal(m.told('players/left').length, 1, 'gone twice'); assert.deepEqual(await m.ask('players'), [])
    assert.equal((await s.stop()).code, 0)
  },

  // Every way to change each of the four lists, what the files say then, and that logins go by it at once.
  async every_list () {
    // In offline mode a name nobody knows stands for the player of its small letters, as in vanilla.
    const s = await open('manage-lists', { 'white-list': 'true', 'enforce-whitelist': 'false' }), m = await new Manager(s.at).open()
    const file = f => { try { return JSON.parse(fs.readFileSync(path.join(s.dir, f), 'utf8')) } catch { return [] } }
    const names = l => l.map(p => (p.player ?? p).name).sort(), kept = (f, key, want) => until_(() => JSON.stringify(file(f).map(e => e[key]).sort()) === JSON.stringify(want), 3000, `${f} to hold ${want}`)
    const who = (...all) => [all.map(name => ({ name }))]
    const turned = async (name, why) => { const b = await join(s.port, name); assert.notEqual(b.state, 'play', name); assert.match(reason(b), why); b.close() }
    const comes = async name => { const b = await join(s.port, name); assert.equal(b.state, 'play', reason(b)); b.close() }
    await turned('ann', /not_whitelisted/)
    assert.deepEqual(names(await m.ask('allowlist/add', who('ann', 'ben'))), ['ann', 'ben']); await comes('ann'); await kept('whitelist.json', 'name', ['ann', 'ben'])
    assert.equal(m.told('allowlist/added').length, 2)
    assert.deepEqual(names(await m.ask('allowlist/remove', who('ann'))), ['ben']); await turned('ann', /not_whitelisted/); await comes('ben')
    assert.deepEqual(names(await m.ask('allowlist/set', who('cid', 'ben'))), ['ben', 'cid']); await kept('whitelist.json', 'name', ['ben', 'cid'])
    assert.deepEqual(await m.ask('allowlist/clear'), []); await kept('whitelist.json', 'name', []); await turned('ben', /not_whitelisted/)
    assert.equal(await m.ask('serversettings/use_allowlist/set', [false]), false); await until_(() => setting(s, 'white-list') === 'false', 3000, 'the setting'); await comes('ann')

    const op = (name, more) => ({ player: { name }, ...more })
    assert.deepEqual(names(await m.ask('operators/add', [[op('ann', { permissionLevel: 2, bypassesPlayerLimit: true }), op('ben', {})]])), ['ann', 'ben'])
    const all = await m.ask('operators'); assert.deepEqual([2, true], [all.find(o => o.player.name === 'ann').permissionLevel, all.find(o => o.player.name === 'ann').bypassesPlayerLimit])
    assert.deepEqual(names(await m.ask('operators/remove', who('ann'))), ['ben']); await kept('ops.json', 'name', ['ben'])
    assert.deepEqual(names(await m.ask('operators/set', [[op('cid', { permissionLevel: 1 })]])), ['cid']); assert.deepEqual(await m.ask('operators/clear'), []); await kept('ops.json', 'name', [])

    assert.deepEqual(names(await m.ask('bans/add', [[op('ann', { reason: 'loud', source: 'me' }), op('ben', { expires: '2099-01-02T03:04:05Z' })]])), ['ann', 'ben'])
    await turned('ann', /loud/); await turned('ben', /banned/); await kept('banned-players.json', 'name', ['ann', 'ben'])
    assert.equal((await m.ask('bans')).find(b => b.player.name === 'ben').expires, '2099-01-02T03:04:05Z')
    assert.deepEqual(names(await m.ask('bans/remove', who('ann'))), ['ben']); await comes('ann')
    assert.deepEqual(names(await m.ask('bans/set', [[op('cid', {})]])), ['cid']); await comes('ben'); await turned('cid', /banned/)
    assert.deepEqual(await m.ask('bans/clear'), []); await comes('cid')

    const ips = l => l.map(b => b.ip).sort()
    assert.deepEqual(ips(await m.ask('ip_bans/add', [[{ ip: '10.1.2.3', reason: 'far' }, { ip: '10.1.2.4' }]])), ['10.1.2.3', '10.1.2.4']); await kept('banned-ips.json', 'ip', ['10.1.2.3', '10.1.2.4'])
    assert.equal((await m.ask('ip_bans')).find(b => b.ip === '10.1.2.3').reason, 'far')
    assert.deepEqual(ips(await m.ask('ip_bans/remove', [['10.1.2.3']])), ['10.1.2.4']); assert.equal((await m.news('ip_bans/removed')), '10.1.2.3')
    assert.deepEqual(ips(await m.ask('ip_bans/set', [[{ ip: '10.9.9.9' }]])), ['10.9.9.9']); assert.deepEqual(await m.ask('ip_bans/clear'), []); await kept('banned-ips.json', 'ip', [])
    assert.equal((await s.stop()).code, 0)
  },

  async settings_and_rules () {
    const s = await open('manage-settings'), m = await new Manager(s.at).open()
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    const changed = [['max_players', 7, 'max-players', '7'], ['motd', 'New words', 'motd', 'New words'], ['view_distance', 4, 'view-distance', '4'], ['simulation_distance', 3, 'simulation-distance', '3'],
      ['difficulty', 'hard', 'difficulty', 'hard'], ['allow_flight', true, 'allow-flight', 'true'], ['spawn_protection_radius', 2, 'spawn-protection', '2'], ['player_idle_timeout', 5, 'player-idle-timeout', '5'],
      ['pause_when_empty_seconds', 30, 'pause-when-empty-seconds', '30'], ['entity_broadcast_range', 50, 'entity-broadcast-range-percentage', '50'], ['use_allowlist', false, 'white-list', 'false'],
      ['enforce_allowlist', true, 'enforce-whitelist', 'true'], ['status_heartbeat_interval', 7, 'status-heartbeat-interval', '7'], ['operator_user_permission_level', 3, 'op-permission-level', '3'],
      ['hide_online_players', true, 'hide-online-players', 'true'], ['accept_transfers', true, 'accepts-transfers', 'true']]
    for (const [name, value, key, text] of changed) {
      const param = await m.ask(`serversettings/${name}/set`, [value])
      assert.deepEqual(param, value, name); assert.deepEqual(await m.ask(`serversettings/${name}`), value, name)
      await until_(() => setting(s, key) === text, 3000, `${key}=${text} in server.properties`)
    }
    for (const name of ['set_chunk_cache_radius', 'set_simulation_distance', 'change_difficulty']) await until_(() => b.packets.some(p => p.name === name), 2000, name)
    await m.ask('serversettings/game_mode/set', ['creative']); await m.ask('serversettings/force_game_mode/set', [true])
    await until_(() => b.packets.some(p => p.name === 'game_event'), 2000, 'the forced game mode')
    assert.equal(await m.ask('serversettings/autosave/set', [false]), false); assert.equal(await m.ask('serversettings/autosave'), false); assert.equal(await m.ask('serversettings/autosave/set', [true]), true)
    assert.equal(await m.ask('serversettings/status_replies/set', [false]), false); assert.equal(await m.ask('serversettings/status_replies'), false); await until_(() => setting(s, 'enable-status') === 'false', 3000, 'enable-status')
    s.type('gamerule keep_inventory true'); const rule = await m.news('gamerules/updated'); assert.equal(rule.key, 'minecraft:keep_inventory'); assert.equal(rule.value, true)
    await m.ask('gamerules/update', [{ key: 'minecraft:random_tick_speed', value: 9 }])
    assert.equal((await m.ask('gamerules')).find(r => r.key === 'minecraft:random_tick_speed').value, 9)
    b.close(); assert.equal((await s.stop()).code, 0)
    // They are still so the next time.
    await s.start({ keep: true }); const again = await new Manager(s.at).open()
    for (const [name, value] of [...changed, ['game_mode', 'creative'], ['force_game_mode', true], ['status_replies', false]]) assert.deepEqual(await again.ask(`serversettings/${name}`), value, `${name} after a restart`)
    const rules = await again.ask('gamerules')
    for (const [key, value] of [['keep_inventory', true], ['random_tick_speed', 9]]) assert.equal(rules.find(r => r.key === `minecraft:${key}`).value, value, `${key} after a restart`)
    assert.equal((await s.stop()).code, 0)
  },

  // Vanilla opens the port before it looks at the world, refuses what needs a server until there is one, and lets it wait until the server ticks.
  async before_the_world () {
    const h = held('manage-early'), s = new Server('manage-early'), at = await freePort()
    const started = s.start({ env: h.env, props: { 'management-server-enabled': 'true', 'management-server-host': '127.0.0.1', 'management-server-port': at, 'management-server-secret': SECRET, 'management-server-tls-enabled': 'false', 'status-heartbeat-interval': 1 } })
    started.catch(() => {})
    const m = await first(at); assert.match(m.head, /^HTTP\/1\.1 101/)
    const no = await new Manager(at, { secret: 'b'.repeat(40) }).open(); assert.match(no.head, /^HTTP\/1\.1 401/)
    assert((await m.ask('rpc.discover')).methods.length > 50)
    const say = (id, method) => m.write(JSON.stringify({ jsonrpc: '2.0', id, method }))
    const answer = async id => { await until_(() => m.heard.some(x => x.id === id), 5000, `the answer ${id}`); return m.heard.find(x => x.id === id) }
    say('a', 'minecraft:players')
    assert.deepEqual((await answer('a')).error, { code: -32600, message: 'Invalid Request', data: 'Method cannot be dispatched pre server initialization: minecraft:players' })
    assert.equal((await m.news('server/status', 1)).started, false)
    assert.doesNotMatch(s.log, /Listening on/)
    // The packs are loaded: now there is a server, and it has no time yet.
    await h.more(); await sleep(400)
    say('b', 'minecraft:server/status'); say('c', 'minecraft:players')
    await sleep(300)
    assert(!m.heard.some(x => x.id === 'b' || x.id === 'c'), 'answered without a server')
    const other = await new Manager(at).open(); assert((await other.ask('rpc.discover')).methods.length > 50)
    assert.equal(m.told('server/started').length, 0)
    await h.more(); await started
    assert.equal((await answer('b')).result.started, true); assert.deepEqual((await answer('c')).result, [])
    for (const x of [m, other]) {
      await x.news('server/started'); const names = x.heard.map(n => n.method?.split('notification/')[1]).filter(n => /saving|saved|started/.test(n))
      assert.deepEqual(names, ['server/saving', 'server/saved', 'server/started'])
    }
    await until_(() => m.told('server/status').some(n => n.params[0].started), 3000, 'a heartbeat of the running server')
    assert.equal((await s.stop()).code, 0)
  },

  // Names for the host, and none; one that nobody knows stops the start, as in vanilla.
  async hosts () {
    for (const host of ['', 'localhost']) {
      const s = await open('manage-host-' + (host || 'none'), { 'management-server-host': host }), m = await new Manager(s.at).open()
      assert.equal((await m.ask('server/status')).started, true, host); assert.equal((await s.stop()).code, 0)
    }
    await assert.rejects(open('manage-host-unknown', { 'management-server-host': 'nobody.invalid' }), /did not start[^]*UnknownHostException: nobody\.invalid/)
    const taken = net.createServer().listen(0, '127.0.0.1'); await until_(() => taken.address(), 1000)
    await assert.rejects(open('manage-host-taken', { 'management-server-port': taken.address().port }), /did not start/); taken.close()
  },

  // More clients than there is room for: those within stay, and one who leaves makes room.
  async a_crowd () {
    const s = await open('manage-crowd'), most = 256
    const all = await Promise.all(Array.from({ length: most }, () => new Manager(s.at).open()))
    for (const m of all) assert.match(m.head ?? String(m.error), /101/)
    const late = await new Manager(s.at).open(); assert.equal(late.head, null); assert(late.closed || late.error)
    assert.equal((await all[0].ask('server/status')).started, true); assert.equal((await all.at(-1).ask('server/status')).started, true)
    all[1].s.destroy(); let again; for (let i = 0; i < 100; i++) { again = await new Manager(s.at).open(); if (again.head) break; await sleep(20) }
    assert.match(again.head, /101/)
    // One who asks and never reads does not hold up the others.
    const deaf = all[2]; deaf.s.pause(); for (let i = 0; i < 400; i++) deaf.write(JSON.stringify({ jsonrpc: '2.0', id: 1000 + i, method: 'rpc.discover' }))
    const from = performance.now(); assert.equal((await all[3].ask('server/status')).started, true); assert(performance.now() - from < 2000)
    assert.equal((await s.stop()).code, 0)
  },

  // A server that can't start closes the port again.
  async a_failed_start () {
    const s = new Server('manage-failed'), at = await freePort()
    const taken = net.createServer().listen(0, '127.0.0.1'); await until_(() => taken.address(), 1000)
    const started = s.start({ props: { 'server-port': taken.address().port, 'management-server-enabled': 'true', 'management-server-host': '127.0.0.1', 'management-server-port': at, 'management-server-secret': SECRET, 'management-server-tls-enabled': 'false' } })
    await assert.rejects(started, /did not start/); taken.close()
    assert(await refused(at)); assert.notEqual((await s.exited).code, 0)
  },

  async heartbeat_save_and_stop () {
    const s = await open('manage-stop', { 'status-heartbeat-interval': 1 }), m = await new Manager(s.at).open()
    await m.news('server/status', 2); assert.equal(m.told('server/status')[0].params[0].started, true)
    // Whoever comes early has heard of the start's saving, too.
    const had = m.told('server/saved').length
    assert.equal(await m.ask('server/save', [true]), true); await m.news('server/saving', had + 1); await m.news('server/saved', had + 1)
    assert.equal(await m.ask('server/stop'), true)
    await m.news('server/stopping'); await m.news('server/saving', had + 2); await m.news('server/saved', had + 2)
    await until_(() => m.closed, 5000, 'the end of the connection')
    assert.equal((await s.exited).code, 0)
  },

  async with_tls () {
    // openssl makes the key store; every test machine has it.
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
