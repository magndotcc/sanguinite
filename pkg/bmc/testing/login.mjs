#!/usr/bin/env node
// Black-box tests of the network core over real TCP: node pkg/bmc/testing/login.mjs [name...]
import assert from 'assert/strict'
import crypto from 'crypto'
import fs from 'fs'
import net from 'net'
import path from 'path'
import { Bot } from '../../../tools/bot/bot.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { bots, join, reason, status, until_ } from './client.mjs'
import { Server, fakeSessions, freePort, sleep } from './server.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { Connection } from '../../../tools/bot/lib/connection.mjs'
import { SessionKeys } from '../../../tools/bot/lib/crypto.mjs'



const PACK = '01234567-89ab-cdef-0123-456789abcdef'
const tests = {
  async status_and_ping () {
    const s = await new Server('status').start({ props: { motd: 'Hello \\u00a7aworld', 'max-players': 7 }, files: { 'server-icon.png': icon() } })
    const a = await status(s.port)
    assert.deepEqual(a.version, { name: '26.4.1', protocol: 779 })
    assert.deepEqual(a.players, { max: 7, online: 0 })
    assert.equal(a.description, 'Hello §aworld')
    assert.equal(a.favicon, 'data:image/png;base64,' + icon().toString('base64'))
    const b = await join(s.port, 'Shown')
    await until_(() => /Shown joined/.test(s.log), 2000)
    const c = await status(s.port)
    assert.equal(c.players.online, 1)
    assert.equal(c.players.sample.length, 1)
    b.close()
    await until_(() => /Shown left/.test(s.log), 2000)
    assert.equal((await status(s.port)).players.online, 0)
    return s
  },
  async offline_login_and_configuration () {
    const s = await new Server('offline').start({ props: { 'network-compression-threshold': 256, 'bug-report-link': 'https://example.org/bugs' } })
    const b = await join(s.port, 'Tester')
    assert.equal(b.state, 'play')
    assert.equal(b.protocolError, null)
    assert.equal(b.compressionThreshold, 256)
    const md5 = crypto.createHash('md5').update('OfflinePlayer:Tester').digest()
    md5[6] = (md5[6] & 15) | 48; md5[8] = (md5[8] & 63) | 128
    assert.equal(b.profile.uuid.replaceAll('-', ''), md5.toString('hex'))
    const order = b.packets.filter(p => p.state === 'configuration').map(p => p.name)
    assert.deepEqual(order.slice(0, 4), ['custom_payload', 'server_links', 'update_enabled_features', 'select_known_packs'])
    assert.deepEqual(order.slice(-2), ['update_tags', 'finish_configuration'])
    assert.ok(order.slice(4, -2).every(n => n === 'registry_data'))
    assert.ok(b.registryOrder.length > 20, `${b.registryOrder.length} registries`)
    await until_(() => /Tester joined/.test(s.log), 2000)
    return s
  },
  async online_login_encrypted_and_compressed () {
    const f = await fakeSessions()
    const s = await new Server('online').start({ props: { 'online-mode': 'true', 'prevent-proxy-connections': 'true' }, args: ['--session-server', f.base, '--session-timeout-ms', '1500'] })
    let digest = null
    const derive = SessionKeys.deriveClient
    SessionKeys.deriveClient = (...a) => { const k = derive(...a); if (a[4] === 'Good') digest = authDigest(k); return k }
    const b = await join(s.port, 'Good', { online: true })
    SessionKeys.deriveClient = derive
    assert.equal(b.state, 'play', reason(b))
    assert.ok(b.compressionThreshold >= 0)
    assert.equal(b.profile.uuid.replaceAll('-', ''), '11112222333344445555666677778888')
    assert.deepEqual(b.profile.properties, [{ name: 'textures', value: 'dGV4dHVyZXM=', signature: 'c2ln' }])
    assert.equal(f.seen[0].path, '/session/minecraft/hasJoined')
    assert.equal(f.seen[0].ip, '127.0.0.1')
    assert.equal(f.seen[0].serverId, digest)
    // The rest fail while the net thread keeps answering others.
    const inherited = sleep(700).then(() => curlSockets(s))
    const [unknown, bad, broken, slow, live] = await Promise.all([
      join(s.port, 'Unknown1', { online: true }), join(s.port, 'BadJson1', { online: true }), join(s.port, 'Broken1', { online: true }),
      join(s.port, 'Slow1', { online: true }), sleep(300).then(() => status(s.port))
    ])
    assert.match(reason(unknown), /unverified_username/)
    assert.match(reason(bad), /unverified_username/) // authlib: unreadable JSON is "not joined"
    assert.match(reason(broken), /authservers_down/)
    assert.match(reason(slow), /authservers_down/)
    assert.equal(live.version.protocol, 779)
    // The lookup's child process holds none of the players' connections.
    // How many lookups still run by then depends on the machine; none of them may hold any.
    const held = await inherited
    assert.ok(held.length > 0, 'no lookup was running'); assert.deepEqual(held, held.map(() => 0))
    f.close()
    const down = await join(s.port, 'Good2', { online: true })
    assert.match(reason(down), /authservers_down/)
    return s
  },
  async ipv4_and_ipv6_without_server_ip () {
    const s = await new Server('dual').start({ props: { 'server-ip': '' } })
    assert.equal((await status(s.port)).version.protocol, 779)
    assert.equal((await status(s.port, '::1')).version.protocol, 779)
    const a = await join(s.port, 'Four'); const b = await join(s.port, 'Six', { host: '::1' })
    await until_(() => /Four\[\/127\.0\.0\.1:\d+\] logged in/.test(s.log) && /Six\[\/\[0:0:0:0:0:0:0:1\]:\d+\] logged in/.test(s.log), 2000)
    a.close(); b.close()
    await until_(() => /Four lost connection: Disconnected/.test(s.log) && /Six lost connection: Disconnected/.test(s.log), 2000)
    return s
  },
  async wrong_protocol () {
    const s = await new Server('protocol').start()
    assert.match(reason(await join(s.port, 'Old', { protocol: 47 })), /outdated_client.*26\.4\.1/)
    assert.match(reason(await join(s.port, 'New', { protocol: 780 })), /multiplayer\.disconnect\.incompatible.*26\.4\.1/)
    assert.match(reason(await join(s.port, 'Moved', { intent: 3 })), /transfers_disabled/)
    return s
  },
  async whitelist_and_bans () {
    const id = n => { const h = crypto.createHash('md5').update('OfflinePlayer:' + n).digest(); h[6] = (h[6] & 15) | 48; h[8] = (h[8] & 63) | 128; return h.toString('hex').replace(/^(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-') }
    const ban = (n, more) => ({ uuid: id(n), name: n, created: '2026-01-01 00:00:00 +0000', source: 'Server', expires: 'forever', reason: 'Griefing', ...more })
    const s = await new Server('lists').start({
      props: { 'white-list': 'true' },
      files: {
        'whitelist.json': JSON.stringify([{ uuid: id('Friend'), name: 'Friend' }, { uuid: id('Banned'), name: 'Banned' }, { uuid: id('Later'), name: 'Later' }]),
        'ops.json': JSON.stringify([{ uuid: id('Boss'), name: 'Boss', level: 4, bypassesPlayerLimit: false }]),
        'banned-players.json': JSON.stringify([ban('Banned'), ban('Later', { expires: '2099-01-02 03:04:05 +0000' }), ban('Friend', { expires: '2020-01-01 00:00:00 +0000' })])
      }
    })
    assert.match(reason(await join(s.port, 'Stranger')), /not_whitelisted/)
    assert.match(reason(await join(s.port, 'Banned')), /banned\.reason.*Griefing/)
    assert.match(reason(await join(s.port, 'Later')), /banned\.expiration.*2099-01-02 at 03:04:05 UTC/)
    assert.equal((await join(s.port, 'Friend')).state, 'play')
    assert.equal((await join(s.port, 'Boss')).state, 'play')
    await s.stop()
    const t = await new Server('lists-ip').start({ files: { 'banned-ips.json': JSON.stringify([{ ip: '127.0.0.1', created: '2026-01-01 00:00:00 +0000', source: 'Server', expires: 'forever', reason: 'Spam' }]) } })
    assert.match(reason(await join(t.port, 'Friend')), /banned_ip\.reason.*Spam/); await t.stop()
    const u = await new Server('lists-ip-until').start({ files: { 'banned-ips.json': JSON.stringify([{ ip: '127.0.0.1', expires: '2099-01-02 03:04:05 +0000' }]) } })
    assert.match(reason(await join(u.port, 'Friend')), /banned_ip\.reason.*reason\.default.*banned_ip\.expiration.*2099-01-02 at 03:04:05 UTC/)
    return u
  },
  async lists_with_mistakes () {
    const id = n => { const h = crypto.createHash('md5').update('OfflinePlayer:' + n).digest(); h[6] = (h[6] & 15) | 48; h[8] = (h[8] & 63) | 128; return h.toString('hex').replace(/^(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-') }
    const friend = n => `{"uuid":"${id(n)}","name":"${n}"}`
    // A comma forgotten, an entry without a name, a level that is none.
    const white = `[${friend('Ann')} ${friend('Ben')}]`, ops = `[{"uuid":"${id('Boss')}","name":"Boss","level":4},{"uuid":"${id('Cid')}"},{"uuid":"${id('Dan')}","name":"Dan","level":"high"}]`
    const bans = `[{"uuid":"nobody","name":"X"},{"uuid":"${id('Eva')}","name":"Eva","expires":"9999-12-31 23:59:59 +0000"},]`
    const s = await new Server('lists-broken').start({ props: { 'white-list': 'true' }, files: { 'whitelist.json': white, 'ops.json': ops, 'banned-players.json': bans.replace(',]', ']') } })
    const read = f => fs.readFileSync(path.join(s.dir, f), 'utf8'), names = f => JSON.parse(read(f)).map(e => e.name)
    // Who can't be read isn't let in; the operators before the mistake count.
    assert.match(reason(await join(s.port, 'Ann')), /not_whitelisted/); assert.equal((await join(s.port, 'Boss')).state, 'play')
    assert.match(reason(await join(s.port, 'Eva')), /9999-12-31 at 23:59:59 UTC/)
    assert.equal(read('ops.json.broken'), ops); assert.equal(read('whitelist.json.broken'), white); assert.equal(read('whitelist.json'), white)
    assert.deepEqual([names('ops.json'), names('banned-players.json'), names('banned-ips.json')], [['Boss'], ['Eva'], []])
    for (const said of [/WARN.*ops\.json could not be read to its end: entry 3: /, /ops\.json: entry 2 names nobody/, /whitelist\.json could not be read to its end/, /banned-players\.json: entry 1 names nobody/, /kept as whitelist\.json\.broken/]) assert.match(s.log, said)
    // Read again: the good entries count, and another broken file gets a copy of its own.
    fs.writeFileSync(path.join(s.dir, 'whitelist.json'), `[${friend('Ann')},{"uuid":"${id('Ben')}","name":null}]`)
    s.type('whitelist reload'); await until_(() => /kept as whitelist\.json\.broken2/.test(s.log), 5000)
    await until_(async () => (await join(s.port, 'Ann')).state === 'play', 5000, 'the new list'); assert.match(reason(await join(s.port, 'Ben')), /not_whitelisted/)
    // Without the file the list stays.
    fs.rmSync(path.join(s.dir, 'whitelist.json')); s.type('whitelist reload'); await until_(() => s.log.split('Reloaded the whitelist').length === 3, 5000)
    assert.equal((await join(s.port, 'Ann')).state, 'play'); assert.equal((await s.stop()).code, 0)
    // Bans that can't be read stop the start, and nothing is written.
    for (const [file, text] of [['banned-players.json', bans.replace(',]', '')], ['banned-ips.json', '[{"ip":["1.2.3.4","1.2.3.5"]}]']]) {
      const t = new Server('lists-refused'); await assert.rejects(t.start({ files: { [file]: text, 'ops.json': ops } }), new RegExp(`did not start[^]*${file.replace('.', '\\.')}, and without it banned players could get in`))
      assert.notEqual((await t.exited).code, 0); assert.equal(fs.readFileSync(path.join(t.dir, file), 'utf8'), text); assert.equal(fs.readFileSync(path.join(t.dir, 'ops.json'), 'utf8'), ops)
    }
    // A new server has all four.
    const n = await new Server('lists-new').start(); for (const f of ['ops', 'whitelist', 'banned-players', 'banned-ips']) assert.equal(fs.readFileSync(path.join(n.dir, f + '.json'), 'utf8'), '[]')
    return n
  },
  async duplicate_login_and_full_server () {
    const s = await new Server('duplicate').start({ props: { 'max-players': 2 } })
    const first = await join(s.port, 'Twin')
    await until_(() => /Twin joined/.test(s.log), 2000)
    const second = await join(s.port, 'Twin')
    assert.equal(second.state, 'play', reason(second))
    await until_(() => first.closed, 2000)
    assert.match(reason(first), /duplicate_login/)
    await join(s.port, 'Other')
    await until_(() => /Other joined/.test(s.log), 2000)
    assert.match(reason(await join(s.port, 'Third')), /server_full/)
    return s
  },
  async conduct_and_resource_pack () {
    const s = new Server('tasks')
    fs.mkdirSync(path.join(s.dir, 'codeofconduct'), { recursive: true })
    fs.writeFileSync(path.join(s.dir, 'codeofconduct/en_us.txt'), 'Be kind\n')
    const port = await freePort()
    fs.writeFileSync(path.join(s.dir, 'server.properties'), `server-ip=127.0.0.1\nserver-port=${port}\nonline-mode=false\nwhite-list=false\nenable-code-of-conduct=true\nresource-pack=http://127.0.0.1/p.zip\nresource-pack-id=${PACK}\nrequire-resource-pack=true\n`)
    await s.start({ keep: true, props: { 'server-port': port } })
    const b = await join(port, 'Decliner')
    const order = b.packets.filter(p => p.state === 'configuration').map(p => p.name)
    assert.deepEqual(order.slice(-4), ['update_tags', 'code_of_conduct', 'resource_pack_push', 'disconnect'])
    assert.match(reason(b), /requiredTexturePrompt/)
    return s
  },
  async clean_stops () {
    const out = []
    for (const how of ['console', 'SIGINT', 'SIGTERM']) {
      const s = await new Server('stop-' + how).start()
      const b = await join(s.port, 'Leaver')
      const half = net.connect(s.port, '127.0.0.1')
      half.on('error', () => {})
      const r = await s.stop(how)
      assert.deepEqual(r, { code: 0, signal: null }, how + ': ' + s.log)
      await until_(() => b.closed, 1000)
      assert.match(reason(b), /server_shutdown/)
      out.push(s)
    }
    return out[0]
  },
  async console_nobody_reads () {
    const s = await new Server('mute').start()
    s.proc.stdout.pause()
    // Every refused login is a log line; a pipe holds 64 kB, so these fill it several times over.
    const bytes = i => Buffer.concat([frame(0, P.handshake(47, '127.0.0.1', s.port, 2)), Buffer.from([i & 1])])
    const refuse = i => new Promise(resolve => { const c = net.connect(s.port, '127.0.0.1', () => c.write(bytes(i))); c.on('error', resolve); c.on('data', () => {}); c.on('close', resolve); c.on('end', () => c.end()) })
    await Promise.all(Array.from({ length: 64 }, async (_, w) => { for (let i = w; i < 9000; i += 64) await refuse(i) }))
    assert.equal((await status(s.port)).version.protocol, 779)
    assert.equal((await join(s.port, 'Heard')).state, 'play')
    s.proc.stdout.resume()
    await until_(() => /log lines were dropped/.test(s.log), 3000)
    return s
  },
  async first_start_writes_defaults () {
    const s = new Server('first')
    fs.rmSync(s.dir, { recursive: true, force: true })
    await s.start({ keep: true, props: { 'server-port': 25565 } })
    const text = fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8')
    for (const line of ['server-port=25565', 'online-mode=true', 'max-players=20', 'network-compression-threshold=256']) assert.ok(text.split('\n').includes(line), line)
    assert.ok(!fs.existsSync(path.join(s.dir, 'eula.txt')))
    return s
  }
}

function icon () { const b = Buffer.alloc(57); Buffer.from('89504e470d0a1a0a0000000d49484452000000400000004008060000', 'hex').copy(b); return b }

/** SessionKeys.computeKeysAuthenticationDigest, written from vanilla's: HMAC of both keys, base32hex. */
function authDigest (k) {
  const mac = crypto.createHmac('sha256', k.authSignature).update(Buffer.concat([k.peerAKeyDer, Buffer.from('+'), k.peerBKeyDer])).digest().subarray(0, 25)
  let bits = ''
  for (const b of mac) bits += b.toString(2).padStart(8, '0')
  return bits.match(/.{5}/g).map(x => '0123456789ABCDEFGHIJKLMNOPQRSTUV'[parseInt(x, 2)]).join('')
}

const frame = (id, w) => { const v = n => { const x = new Writer(); x.varint(n); return x.bytes() }; const b = Buffer.concat([v(id), w.bytes()]); return Buffer.concat([v(b.length), b]) }

/** How many connections on the server's own port each curl started by `s` has open. */
function curlSockets (s) {
  const port = ':' + s.port.toString(16).toUpperCase().padStart(4, '0'); const own = new Set()
  for (const f of ['tcp', 'tcp6']) for (const line of fs.readFileSync('/proc/net/' + f, 'utf8').trim().split('\n').slice(1)) { const c = line.trim().split(/\s+/); if (c[1].endsWith(port)) own.add(`socket:[${c[9]}]`) }
  assert.ok(own.size > 3, 'the listener and the players')
  const out = []
  for (const p of fs.readdirSync('/proc').filter(x => /^\d+$/.test(x))) {
    try {
      if (!new RegExp(`^${p} \\(curl\\) \\S+ ${s.pid} `).test(fs.readFileSync(`/proc/${p}/stat`, 'utf8'))) continue
      out.push(fs.readdirSync(`/proc/${p}/fd`).filter(f => { try { return own.has(fs.readlinkSync(`/proc/${p}/fd/${f}`)) } catch { return false } }).length)
    } catch {}
  }
  return out
}

const names = process.argv.slice(2)
const chosen = Object.entries(tests).filter(([n]) => !names.length || names.includes(n))
const t0 = Date.now()
let failed = 0
const within = (ms, work) => Promise.race([work, sleep(ms).then(() => { throw new Error(`no answer within ${ms} ms`) })])
const one = async ([name, run]) => {
  const at = Date.now()
  try {
    const s = await within(25000, run())
    if (s.code === undefined) assert.equal((await s.stop()).code, 0, 'exit code after SIGTERM\n' + s.log)
    console.log(`PASS ${name} (${Date.now() - at} ms)`)
  } catch (e) { failed++; console.log(`FAIL ${name}: ${e.message}`) }
}
// Every test has its own server, so they run side by side. The flood goes last, alone: it keeps this
// process so busy that the fake session server would answer the online test too late.
await Promise.all(chosen.filter(([n]) => n !== 'console_nobody_reads').map(one))
for (const t of chosen.filter(([n]) => n === 'console_nobody_reads')) await one(t)
for (const b of bots) b.close()
console.log(`${chosen.length - failed} / ${chosen.length} passed in ${Date.now() - t0} ms`)
process.exit(failed ? 1 : 0)
