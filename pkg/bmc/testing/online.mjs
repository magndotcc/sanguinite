#!/usr/bin/env node
// Online mode against the real binary, with a stand-in for the session service on loopback:
//   node pkg/bmc/testing/online.mjs [test ...]
// Nothing outside this machine is asked: every server is started with --discovery-url or --session-server.
import assert from 'assert/strict'
import crypto from 'crypto'
import http from 'http'
import net from 'net'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { SessionKeys, newX25519 } from '../../../tools/bot/lib/crypto.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { join, reason, runTests, status, until_ } from './client.mjs'
import { Server, sleep } from './server.mjs'

const SKIN = { name: 'textures', value: 'dGV4dHVyZXM=', signature: 'c2lnbmVk' }
const idOf = name => crypto.createHash('md5').update('real ' + name).digest('hex')
const dashed = id => id.replace(/^(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-')
const fault = text => JSON.stringify({ translate: 'disconnect.genericReason', with: ['Internal Exception: ' + text] })
const kicked = key => JSON.stringify({ translate: key })
/** What the player was told, as JSON with its members in one order. */
const told = b => { const r = b.loginDisconnect?.data ?? b.disconnectReason?.reason; const o = typeof r === 'string' ? JSON.parse(r) : r; return JSON.stringify(o?.with ? { translate: o.translate, with: o.with } : { translate: o?.translate }) }

/** The discovery document and the session service in one; `answer(name, res, url)` replies, by default with a profile. */
async function service (answer = () => false, { verify = '/verify/here' } = {}) {
  const asked = []
  const s = http.createServer((req, res) => {
    const at = `http://127.0.0.1:${s.address().port}`; const u = new URL(req.url, at)
    if (u.pathname === '/discovery') {
      res.writeHead(200, { 'content-type': 'application/json' })
      return res.end(JSON.stringify({ environment: 'test', product: 'minecraft', discovery: { product: 'minecraft', session: { endpoints: { verify: { uri: at + verify } } } } }))
    }
    const name = u.searchParams.get('username')
    asked.push({ path: u.pathname, method: req.method, name, serverId: u.searchParams.get('serverId'), ip: u.searchParams.get('ip'), at: Date.now() })
    if (answer(name, res, u)) return
    res.writeHead(200, { 'content-type': 'application/json' })
    res.end(profile(name))
  })
  await new Promise(resolve => s.listen(0, '127.0.0.1', resolve))
  const base = `http://127.0.0.1:${s.address().port}`
  return { asked, base, discovery: base + '/discovery', close: () => { s.closeAllConnections(); s.close() } }
}
const profile = name => JSON.stringify({ id: idOf(name), name, properties: [SKIN], profileActions: [] })
const online = (name, args, props = {}, files = {}) => new Server(name).start({ props: { 'online-mode': 'true', ...props }, files, args })
const player = (s, name, more = {}) => join(s.port, name, { online: true, ...more })
const infos = b => b.packets.filter(p => p.name === 'player_info_update').flatMap(p => p.decoded.entries)
const plays = b => assert.equal(b.state, 'play', reason(b))

/** Types a command and waits for a line that `sign` fits. */
async function types (s, command, sign) { const from = s.log.length; s.type(command); await until_(() => sign.test(s.log.slice(from)), 5000, `${sign} after ${command}: ${s.log.slice(from)}`) }

const tests = {
  // `/fetchprofile`: where the discovery document says, once for each profile; and answers that are no good are none.
  async profiles_by_name_and_id () {
    const asked = [], id = idOf('Someone')
    const bad = { broken: '{"id":', noid: '{"name":"Noid"}', noname: `{"id":"${idOf('x')}"}`, list: '[]' }
    const service = http.createServer((req, res) => {
      asked.push(req.url); const at = `http://127.0.0.1:${service.address().port}`, say = (status, text) => { res.writeHead(status, { 'content-type': 'application/json' }); res.end(text) }
      if (req.url === '/discovery') return say(200, JSON.stringify({ discovery: { profiles: { endpoints: { getByName: { uri: at + '/name/{name}' } } }, session: { endpoints: { getProfileById: { uri: at + '/id/{profileId}' } } } } }))
      const [, kind, what] = /^\/(\w+(?:\/profile)?)\/([^?]*)/.exec(req.url) ?? []
      if (kind === 'name' && bad[what]) return say(200, bad[what])
      if (kind === 'name' && what === 'someone') return say(200, JSON.stringify({ id, name: 'Someone' }))
      if (kind === 'name' && what === 'halfway') return say(200, JSON.stringify({ id: idOf('Halfway'), name: 'Halfway' }))
      if (kind !== 'name' && what === id) return say(200, profile('Someone').replace(idOf('Someone'), id))
      if (kind !== 'name' && what === idOf('Halfway')) return say(200, '{"properties":[]')
      say(404, '{}')
    })
    await new Promise(resolve => service.listen(0, '127.0.0.1', resolve)); const base = `http://127.0.0.1:${service.address().port}`
    const s = await new Server('online-profiles').start({ args: ['--discovery-url', base + '/discovery'] })
    await types(s, 'fetchprofile name Someone', /Resolved profile for name Someone: /)
    assert.deepEqual(asked.splice(0), ['/discovery', '/name/someone', `/id/${id}?unsigned=false`])
    await types(s, 'fetchprofile name Someone', /Resolved profile for name Someone: /); await types(s, `fetchprofile id ${dashed(id)}`, /Resolved profile for ID /)
    assert.deepEqual(asked.splice(0), [], 'asked again for what is known')
    for (const name of ['Broken', 'Noid', 'Noname', 'List', 'Halfway', 'Nobody']) await types(s, `fetchprofile name ${name}`, new RegExp(`Failed to resolve profile for name ${name}`))
    asked.length = 0; await types(s, 'fetchprofile name Nobody', /Failed to resolve/); assert.deepEqual(asked, [], 'asked again for nobody')
    await types(s, `fetchprofile id ${dashed(idOf('stranger'))}`, /Failed to resolve profile for ID /)
    assert.equal((await s.stop()).code, 0)
    // Another session server without a discovery document has profiles beside it, and nobody to ask for names.
    asked.length = 0
    const t = await new Server('online-profiles-session').start({ args: ['--session-server', base + '/session'] })
    await types(t, `fetchprofile id ${dashed(id)}`, /Resolved profile for ID /); await types(t, 'fetchprofile name Someone', /Failed to resolve profile for name Someone/)
    assert.deepEqual(asked, [`/session/profile/${id}?unsigned=false`])
    assert.equal((await t.stop()).code, 0)
    // A document that is none, and one whose addresses are none.
    for (const text of ['nonsense', '{"discovery":{"profiles":{"endpoints":{"getByName":{"uri":5}}},"session":{"endpoints":{"getProfileById":{"uri":"file:///etc/passwd"}}}}}']) {
      const odd = http.createServer((req, res) => res.end(text)); await new Promise(resolve => odd.listen(0, '127.0.0.1', resolve))
      const u = await new Server('online-profiles-odd').start({ args: ['--discovery-url', `http://127.0.0.1:${odd.address().port}/`] })
      await types(u, 'fetchprofile name Someone', /Failed to resolve/); await types(u, `fetchprofile id ${dashed(id)}`, /Failed to resolve/)
      assert.equal((await u.stop()).code, 0); odd.close()
    }
    service.closeAllConnections(); service.close()
  },

  // No internet: a command with a new name is answered within vanilla's 5 seconds to connect and 5 to read, the next ones at
  // once, and nobody is thrown out meanwhile.
  async without_internet_names_are_answered () {
    const waits = net.createServer(c => c.on('error', () => {})); await new Promise(resolve => waits.listen(0, '127.0.0.1', resolve))
    // Refused at once; packets that vanish, as a connection nobody answers; the document there, the service for names gone.
    const f = http.createServer((req, res) => res.end(JSON.stringify({ discovery: { profiles: { endpoints: { getByName: { uri: `http://127.0.0.1:${waits.address().port}/{name}` } } } } })))
    await new Promise(resolve => f.listen(0, '127.0.0.1', resolve))
    const cases = { refused: ['http://127.0.0.1:1/', 0, 1500, 5000], silent: [`http://127.0.0.1:${waits.address().port}/`, 4500, 7000, 5000], half: [`http://127.0.0.1:${f.address().port}/`, 1900, 4000, 2000] }
    await Promise.all(Object.entries(cases).map(async ([kind, [url, least, most, limit]]) => {
      const s = await new Server(`online-without-${kind}`).start({ props: { 'max-tick-time': limit - 500 }, args: ['--discovery-url', url, '--session-timeout-ms', String(limit)] })
      const b = await join(s.port, 'Anna'); plays(b)
      const took = async (command, sign) => { const from = s.log.length, t = Date.now(); s.type(command); await until_(() => sign.test(s.log.slice(from)), 12000, `${kind}: ${sign} after ${command}: ${s.log.slice(from)}`); return Date.now() - t }
      const first = await took('op Newone', /Made newone a server operator/)
      assert.ok(first >= least && first <= most, `${kind}: the first name took ${first} ms`)
      const more = []
      for (const [c, sign] of [['whitelist add Other', /Added other to the whitelist/], ['ban Third', /Banned third/], ['op Newone', /Nothing changed/]]) more.push(await took(c, sign))
      // Where the document could be read, every new name is asked for, as in vanilla.
      if (kind !== 'half') assert.ok(more.every(ms => ms < 1500), `${kind}: the next took ${more} ms`)
      else assert.ok(more[0] <= most && more[1] <= most && more[2] < 1500, `${kind}: the next took ${more} ms`)
      // Several names, in one tick and one after the other: the watchdog, which allows less than one wait here, does not count them.
      const from = s.log.length; s.type('ban Fourth'); s.type('ban Fifth'); await until_(() => /Banned fifth/.test(s.log.slice(from)), 12000, `${kind}: both bans: ${s.log.slice(from)}`)
      console.log(`  ${kind}: ${first} ms, then ${more} ms`)
      assert.equal(b.state, 'play', `${kind}: ${reason(b)}`); assert.ok(!/A single server tick took/.test(s.log), 'the watchdog')
      assert.equal((await s.stop()).code, 0)
    }))
    waits.close(); f.closeAllConnections(); f.close()
  },

  async the_discovery_document_names_the_service () {
    const f = await service((name, res, u) => {
      if (u.pathname !== '/verify/here') return false
      res.writeHead(307, { location: '/moved' + u.search }); res.end(); return true
    })
    const s = await online('online-discovery', ['--discovery-url', f.discovery])
    const b = await player(s, 'Anna'); plays(b)
    assert.deepEqual(f.asked.map(a => a.path), ['/verify/here', '/moved'])
    assert.ok(f.asked.every(a => a.method === 'GET' && a.name === 'Anna' && /^[0-9A-V]{40}$/.test(a.serverId)), JSON.stringify(f.asked))
    // Addresses are only told with prevent-proxy-connections.
    assert.ok(f.asked.every(a => a.ip === null))
    await until_(() => s.log.includes(`UUID of player Anna is ${dashed(idOf('Anna'))}`), 1000)
    f.close(); await s.stop()
  },

  async a_key_service_that_fails_at_first () {
    const der = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 }).publicKey.export({ type: 'spki', format: 'der' }).toString('base64')
    const failed = 'Failed to request Minecraft Services public key'
    // Either the discovery document or the keys it leads to come only when asked a second time, five seconds later.
    await Promise.all(['/discovery', '/keys'].map(async late => {
      const count = { '/discovery': 0, '/keys': 0 }
      const h = http.createServer((req, res) => {
        const at = `http://127.0.0.1:${h.address().port}`; const { pathname } = new URL(req.url, at)
        if (pathname in count && ++count[pathname] === 1 && pathname === late) { res.writeHead(500); return res.end('{"error":"later"}') }
        const discovery = { authentication: { endpoints: { getPublicKeys: { uri: at + '/keys' } } }, session: { endpoints: { verify: { uri: at + '/verify' } } } }
        res.writeHead(200, { 'content-type': 'application/json' })
        res.end(pathname === '/discovery' ? JSON.stringify({ discovery }) : pathname === '/keys' ? JSON.stringify({ playerCertificateKeys: [{ publicKey: der }] }) : profile(new URL(req.url, at).searchParams.get('username')))
      })
      await new Promise(resolve => h.listen(0, '127.0.0.1', resolve))
      const s = await online('online-late' + late.replace('/', '-'), ['--discovery-url', `http://127.0.0.1:${h.address().port}/discovery`])
      await until_(() => s.log.includes(failed), 5000, 'the failure in the log')
      // Without the document nobody can be checked; without the keys only chat is unsigned.
      const early = await player(s, 'Early')
      if (late === '/discovery') assert.equal(told(early), kicked('multiplayer.disconnect.authservers_down')); else plays(early)
      await until_(() => count['/keys'] === (late === '/keys' ? 2 : 1), 9000, 'the second attempt')
      await sleep(500)
      plays(await player(s, 'Later'))
      await sleep(6000)
      assert.deepEqual(count, { '/discovery': 2, '/keys': late === '/keys' ? 2 : 1 }, 'asked again after it had the keys')
      assert.equal(s.log.split(failed).length, 2, 'said once')
      h.closeAllConnections(); h.close(); await s.stop()
    }))
  },

  async skins_reach_the_others () {
    const f = await service()
    const s = await online('online-skins', ['--session-server', f.base])
    const a = await player(s, 'Anna'); const b = await player(s, 'Bert'); plays(a); plays(b)
    assert.equal(b.profile.uuid.replaceAll('-', ''), idOf('Bert'))
    for (const [who, other] of [[a, 'Bert'], [b, 'Anna'], [a, 'Anna']]) {
      const seen = () => infos(who).find(e => e.name === other)
      await until_(() => seen(), 2000, `${other} in the tab list`)
      assert.equal(seen().id.replaceAll('-', ''), idOf(other)); assert.deepEqual(seen().properties, [SKIN])
    }
    f.close(); await s.stop()
  },

  async forged_keys_and_wrong_order () {
    const f = await service()
    const s = await online('online-forged', ['--session-server', f.base])
    const key = (der, sign) => ({ tweak: b => { b._answerEncryption = d => {
      const ck = newX25519(); const keys = SessionKeys.deriveClient(P.PROTOCOL, d.salt, d.shouldAuthenticate, ck, b.name, d.serverKey, d.serverId)
      const w = new Writer(); w.byteArray(der(ck.der)); w.raw(sign(keys.integrityDigest(), keys)); b._send('login', 'key', w)
    } } })
    const flip = x => { const y = Buffer.from(x); y[31] ^= 1; return y }
    const same = x => x
    const protocol = fault('java.lang.IllegalStateException: Protocol error')
    const decode = fault("io.netty.handler.codec.DecoderException: Failed to decode packet 'serverbound/minecraft:key'")
    const all = {
      // The wrong token: a signature that is not of these keys, or of another name.
      BadToken: [key(same, flip), protocol], NoToken: [key(same, () => Buffer.alloc(32)), protocol],
      // A key the shared secret does not come from, one that gives no secret, and what is no key.
      OtherKey: [key(() => newX25519().der, same), protocol],
      ZeroKey: [key(k => Buffer.concat([k.subarray(0, 12), Buffer.alloc(32)]), same), protocol],
      NoKey: [key(() => crypto.randomBytes(44), same), decode], ShortKey: [key(k => k.subarray(0, 40), same), decode],
      // The right packets at the wrong time.
      Early: [{ tweak: b => { b._answerEncryption = () => b._send('login', 'options_applied') } }, fault('java.lang.IllegalStateException: Unexpected acknowledgement packet')],
      Skipper: [{ tweak: b => { // The server compresses from here on, before it looks at the state, as vanilla does.
        b._answerEncryption = () => { b._send('login', 'login_acknowledged'); b.conn.setCompression(256) } } }, fault('java.lang.IllegalStateException: Unexpected login acknowledgement packet')],
      Twice: [{ tweak: b => { b._answerEncryption = () => b._send('login', 'hello', P.hello('Twice', Buffer.alloc(16))) } }, fault('java.lang.IllegalStateException: Unexpected hello packet')],
      'Bad Name': [{}, fault('java.lang.IllegalStateException: Invalid characters in username')]
    }
    await Promise.all(Object.entries(all).map(async ([name, [how, want]]) => assert.equal(told(await player(s, name, how)), want, name)))
    assert.deepEqual(f.asked, [], 'nobody is asked about a player who did not prove their key')
    plays(await player(s, 'Honest'))
    f.close(); await s.stop()
  },

  async refusals_and_outages () {
    const f = await service((name, res) => {
      const [, code] = /^S(\d+)/.exec(name) || []
      if (code) { res.writeHead(Number(code)); res.end(Number(code) === 204 ? undefined : '{"error":"x"}'); return true }
      if (name === 'Cut') { res.destroy(); return true }
      if (name === 'Banned') { res.writeHead(500); res.end('{"error":"multiplayer.access.banned"}'); return true }
      return name === 'Silent'
    })
    const s = await online('online-refused', ['--session-server', f.base, '--session-timeout-ms', '800'], { 'prevent-proxy-connections': 'true' })
    const no = kicked('multiplayer.disconnect.unverified_username'); const down = kicked('multiplayer.disconnect.authservers_down')
    const all = { S204: no, S403: no, S429: no, S500: down, S503: down, Banned: no, Cut: down, Silent: down }
    await Promise.all(Object.entries(all).map(async ([name, want]) => assert.equal(told(await player(s, name)), want, name)))
    assert.ok(f.asked.every(a => a.ip === '127.0.0.1'), 'the address is told')
    await until_(() => s.log.includes("Username 'S204' tried to join with an invalid session") && s.log.includes("Couldn't verify username because servers are unavailable"), 1000)
    f.close()
    assert.equal(told(await player(s, 'Nobody')), down)
    await s.stop()
    // Without even a discovery document nobody can be checked, and the server still starts.
    const t = await online('online-nowhere', ['--discovery-url', f.discovery, '--session-timeout-ms', '800'])
    assert.equal(told(await player(t, 'Nobody')), down)
    await t.stop()
  },

  async lists_go_by_the_real_uuid () {
    const f = await service()
    const s = await online('online-lists', ['--session-server', f.base], { 'white-list': 'true' }, {
      'whitelist.json': JSON.stringify(['Friend', 'Rascal'].map(name => ({ uuid: dashed(idOf(name)), name }))),
      'banned-players.json': JSON.stringify([{ uuid: dashed(idOf('Rascal')), name: 'Rascal', created: '2026-01-01 00:00:00 +0000', source: 'Server', expires: 'forever', reason: 'Griefing' }])
    })
    plays(await player(s, 'Friend'))
    assert.match(reason(await player(s, 'Rascal')), /banned\.reason.*Griefing/)
    assert.equal(told(await player(s, 'Stranger')), kicked('multiplayer.disconnect.not_whitelisted'))
    f.close(); await s.stop()
  },

  async slow_answers_hold_up_nobody_else () {
    const f = await service(name => name.startsWith('Slow'))
    const s = await online('online-slow', ['--session-server', f.base, '--session-timeout-ms', '4000'])
    const here = await player(s, 'Here'); plays(here)
    // Sixty logins from one address whose answers never come; half of the players give up.
    const slow = Array.from({ length: 60 }, (_, i) => player(s, 'Slow' + i, { from: '127.0.0.2', until: b => b.gaveUp, tweak: b => { b.conn.closedByUser = false; if (i % 2) setTimeout(() => { b.gaveUp = true; b.close() }, 400 + i * 5) } }).catch(e => e))
    await until_(() => f.asked.some(a => a.name.startsWith('Slow')), 3000)
    // The world's clock goes on at 20 ticks a second, and another player gets in at once.
    const time = () => Number(here.packets.filter(p => p.name === 'set_time').at(-1)?.decoded?.gameTime ?? -1)
    await until_(() => time() >= 0, 2000)
    const packets = () => here.packets.filter(p => p.name === 'set_time').length
    const [n0, g0, t0] = [packets(), time(), Date.now()]
    const quick = Date.now(); const other = await player(s, 'Quick', { from: '127.0.0.3' }); plays(other)
    const took = Date.now() - quick
    assert.ok(took < 1500, `the other player waited ${took} ms`)
    const asked = Date.now(); assert.equal((await status(s.port)).version.protocol, 779); assert.ok(Date.now() - asked < 500)
    await until_(() => packets() >= n0 + 2, 4000, 'the clock')
    const rate = (time() - g0) / (Date.now() - t0) * 1000
    assert.ok(rate > 15 && rate < 27, `${rate.toFixed(1)} ticks a second`)
    // Those who left are not asked about any more, and those who stayed are told.
    f.close()
    const ended = (await Promise.all(slow)).filter((b, i) => i % 2 === 0)
    assert.ok(ended.every(b => told(b) === kicked('multiplayer.disconnect.authservers_down')), ended.map(b => reason(b)).join(' '))
    assert.ok(f.asked.filter(a => a.name.startsWith('Slow')).length < 60, 'a lookup for everyone')
    assert.equal(here.closed, false)
    await s.stop()
  }
}
runTests(tests, { alone: ['slow_answers_hold_up_nobody_else'] })
