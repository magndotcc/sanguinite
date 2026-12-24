#!/usr/bin/env node
// What the server refuses to start with, and says so in one line; and the doors of RCON and the query protocol:
//   node pkg/bmc/testing/refused.mjs [test ...]
import assert from 'assert/strict'
import dgram from 'dgram'
import fs from 'fs'
import net from 'net'
import path from 'path'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { join, reason, runTests, status, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { ROOT, Server, freePort, sleep } from './server.mjs'

let count = 0
/** An empty folder for a server, with settings of its own port. */
async function folder (s) {
  fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true })
  fs.writeFileSync(path.join(s.dir, 'server.properties'), `server-ip=127.0.0.1\nonline-mode=false\nlevel-type=minecraft:flat\nserver-port=${await freePort()}\n`)
}
/** Starts a server that must not start: it says `want` in its last line and ends with an error, not by a trap. `before` prepares its folder and may give more options. */
async function refused (what, want, { before, ...options }) {
  const s = new Server(`refused-${count++}`)
  if (before) { await folder(s); Object.assign(options, { keep: true }, before(s.dir)) }
  await assert.rejects(s.start(options), /did not start/, `${what}: it started`)
  await s.exited; await sleep(20)
  assert.equal(s.signal, null, `${what}: ${s.signal}`); assert.notEqual(s.code, 0, what)
  assert.match(s.log.trim().split('\n').at(-1), want, `${what}: ${s.log.slice(-600)}`); assert.ok(!s.log.includes('blood trap'), s.log.slice(-1500))
  return s
}
/** A folder with the data files, each a link to the real one but for `changed`: name to bytes, or null for none. */
function data (dir, changed = {}) {
  const to = path.join(dir, 'data'); fs.mkdirSync(to, { recursive: true }); const from = path.join(ROOT, 'build')
  for (const f of fs.readdirSync(from)) if (/\.(dat|pack)$/.test(f) && !(f in changed)) fs.symlinkSync(path.join(from, f), path.join(to, f))
  for (const [f, bytes] of Object.entries(changed)) if (bytes) fs.writeFileSync(path.join(to, f), bytes)
  return to
}
const original = f => fs.readFileSync(path.join(ROOT, 'build', f))
const line = (s, re, ms = 3000) => until_(() => re.test(s.log), ms, `${re} in ${s.log.slice(-900)}`)
const rcon = (port, more = {}) => ({ 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', ...more })
const query = port => ({ 'enable-query': 'true', 'query.port': port })

/** Makes a test client say that it speaks `locale`. */
const speaks = locale => b => { b.record = true; const send = b._send.bind(b); b._send = (state, name, body) => send(state, name, name === 'client_information' ? P.clientInformation({ language: locale }) : body) }

const tests = {
  async bad_settings () {
    const all = [
      [{ 'server-port': '70000' }, /server-port 70000 is not a port/], [{ 'server-port': '-5' }, /server-port -5 is not a port/],
      [{ 'server-ip': 'nowhere.example' }, /server-ip nowhere\.example is not an IP address/],
      [{ 'chunk-format': 'tiny' }, /chunk-format must be vanilla or compact, not tiny/],
      [{ 'region-file-compression-level': '0' }, /region-file-compression-level must be 1 to 9, not 0/], [{ 'region-file-compression-level': '10' }, /1 to 9, not 10/],
      [{ 'region-file-compression-level': 'much' }, /1 to 9, not much/], [{ 'region-file-compression-level': '99999999999999999999999' }, /1 to 9, not 9+/]
    ]
    for (const [props, want] of all) await refused(JSON.stringify(props), want, { props })
    for (const n of ['1', '9']) { const s = await new Server('refused-level').start({ props: { 'region-file-compression-level': n } }); assert.equal((await s.stop()).code, 0) }
    for (const ms of ['soon', '99999999999999999999999']) await refused('--session-timeout-ms ' + ms, /session timeout must be 100 to 25000 ms/, { args: ['--session-timeout-ms', ms] })
  },

  async a_settings_file_that_cannot_be_read () {
    if (process.getuid() === 0) throw new Error('root reads everything: run this as another user')
    const s = await refused('no right to read', /server\.properties: cannot be read: .*[Pp]ermission/, { before: dir => fs.chmodSync(path.join(dir, 'server.properties'), 0) })
    fs.chmodSync(path.join(s.dir, 'server.properties'), 0o600)
    const t = await refused('no right to write', /server\.properties/, { before: dir => { fs.rmSync(path.join(dir, 'server.properties')); fs.chmodSync(dir, 0o500) } }); fs.chmodSync(t.dir, 0o700)
  },

  async codes_of_conduct () {
    const on = { 'enable-code-of-conduct': 'true' }
    const with_ = make => ({ before: dir => { fs.appendFileSync(path.join(dir, 'server.properties'), 'enable-code-of-conduct=true\n'); make(dir, path.join(dir, 'codeofconduct')) } })
    const texts = files => with_((dir, to) => { fs.mkdirSync(to); for (const [n, b] of Object.entries(files)) fs.writeFileSync(path.join(to, n), b) })
    await refused('no folder', /folder codeofconduct cannot be read/, { props: on })
    await refused('a file for a folder', /codeofconduct is no folder/, with_((dir, to) => fs.writeFileSync(to, 'x')))
    await refused('a link for a folder', /codeofconduct is no folder/, with_((dir, to) => { fs.mkdirSync(dir + '/other'); fs.symlinkSync('other', to) }))
    await refused('a link out of it', /en_us\.txt is a link to a file outside/, with_((dir, to) => { fs.mkdirSync(to); fs.symlinkSync('../server.properties', to + '/en_us.txt') }))
    await refused('a link in circles', /en_us\.txt is a link to a file outside/, with_((dir, to) => { fs.mkdirSync(to); fs.symlinkSync('en_us.txt', to + '/en_us.txt') }))
    await refused('two for a language', /two codes of conduct for the language en_us/, texts({ 'en_us.txt': 'a', 'EN_us.txt': 'b' }))
    await refused('no text', /cannot read the code of conduct en_us\.txt/, texts({ 'en_us.txt': Buffer.from([0xff, 0xfe, 0x41]) }))
    await refused('a long text', /code of conduct en_us\.txt is too long/, texts({ 'en_us.txt': 'x'.repeat(40000) }))
    // Other files are left alone, and a link to a text beside it is good.
    const s = new Server('refused-conduct'); await folder(s); fs.appendFileSync(path.join(s.dir, 'server.properties'), 'white-list=false\nenable-code-of-conduct=true\n')
    const to = path.join(s.dir, 'codeofconduct'); fs.mkdirSync(to); fs.writeFileSync(to + '/README', Buffer.from([0xff])); fs.writeFileSync(to + '/en_us.txt', '\u00a7cBe kind\r\nplease\n'); fs.symlinkSync('./en_us.txt', to + '/de_de.txt')
    await s.start({ keep: true })
    for (const locale of ['en_us', 'de_de', 'fr_fr']) { const b = await join(s.port, 'Reads' + locale.slice(0, 2), { tweak: speaks(locale) }); assert.equal(b.state, 'play', reason(b)); assert.deepEqual(b.packets.filter(p => p.name === 'code_of_conduct').map(p => Buffer.from(p.payload).subarray(1).toString()), ['Be kind\nplease'], locale); b.close() }
    assert.equal((await s.stop()).code, 0)
  },

  async data_files () {
    const with_ = changed => ({ before: dir => ({ env: { BMC_DATA: path.join(data(dir, changed), 'bmc.dat') } }) })
    const cut = f => original(f).subarray(0, 5000)
    await refused('no data', /data file not found: .*bmc\.dat/, with_({ 'bmc.dat': null })); await refused('data cut short', /bmc\.dat is unreadable or corrupt/, with_({ 'bmc.dat': cut('bmc.dat') }))
    const turned = original('bmc.dat'); turned[turned.length >> 1] ^= 1; await refused('one bit of the data', /bmc\.dat is unreadable or corrupt/, with_({ 'bmc.dat': turned }))
    // The header's numbers: format, data version, protocol.
    for (const at of [8, 16, 20]) { const b = original('bmc.dat'); b[at] ^= 1; await refused(`header byte ${at}`, /bmc\.dat (has format version|is for data version|is unreadable or corrupt)/, with_({ 'bmc.dat': b })) }
    await refused('no generator', /cannot read .*mcgen\.dat/, with_({ 'mcgen.dat': null })); await refused('generator cut short', /mcgen\.dat is damaged/, with_({ 'mcgen.dat': cut('mcgen.dat') }))
    for (const [at, want] of [[0, /mcgen\.dat is not a world generation data file/], [8, /mcgen\.dat has format \d+, not \d+: make it again/], [12, /mcgen\.dat is made from data version \d+, not 5141/]]) {
      const b = original('mcgen.dat'); b[at] ^= 1; await refused(`generator byte ${at}`, want, with_({ 'mcgen.dat': b }))
    }
    await refused('no structures', /cannot read .*structures\.dat/, with_({ 'structures.dat': null }))
    await refused('structures cut short', /structures/, with_({ 'structures.dat': cut('structures.dat') }))
    // Without the texts the console shows keys.
    const s = new Server('refused-texts'); await folder(s); const to = data(s.dir, { 'en_us.dat': null })
    await s.start({ keep: true, env: { BMC_DATA: path.join(to, 'bmc.dat') } }); assert.match(s.log, /WARN\]: No .*en_us\.dat: the console shows the keys of messages/); s.type('seed'); await line(s, /commands\.seed\.success/); assert.equal((await s.stop()).code, 0)
  },

  async data_beside_the_program () {
    const s = new Server('refused-beside'); await folder(s); const to = data(s.dir); const bin = path.join(to, 'bmc'); fs.copyFileSync(process.env.BMC_BIN || path.join(ROOT, 'build/bmc'), bin)
    await s.start({ keep: true, bin, env: { BMC_DATA: '' } }); assert.equal((await status(s.port)).version.protocol, 779); assert.equal((await s.stop()).code, 0)
    // And without any there it looks in the working directory.
    const t = await refused('nowhere', /data file not found: bmc\.dat /, { before: dir => { fs.copyFileSync(bin, path.join(dir, 'bmc')); return { bin: path.join(dir, 'bmc'), env: { BMC_DATA: '' } } } }); fs.rmSync(t.dir, { recursive: true, force: true }); fs.rmSync(bin)
  },

  async an_icon_that_is_none () {
    const s = new Server('refused-icon'); await folder(s); fs.mkdirSync(path.join(s.dir, 'server-icon.png'))
    await s.start({ keep: true }); assert.equal((await status(s.port)).favicon, undefined); assert.equal((await s.stop()).code, 0)
  },

  async doors_that_cannot_open_are_only_a_warning () {
    const tcp = net.createServer(); await new Promise(resolve => tcp.listen(0, '127.0.0.1', resolve)); const udp = dgram.createSocket('udp4'); await new Promise(resolve => udp.bind(0, '127.0.0.1', resolve))
    const [r, q] = [tcp.address().port, udp.address().port]
    for (const [props, want] of [
      [{ ...rcon(r), ...query(q) }, [`Unable to initialise RCON on 127.0.0.1:${r}`, `Unable to initialise query system on 127.0.0.1:${q}`]],
      [{ ...rcon(70000), ...query(0) }, ['Invalid rcon port 70000 found in server.properties, rcon disabled!', 'Invalid query port 0 found in server.properties (queries disabled)']],
      [{ ...rcon(-1), ...query(70000) }, ['Invalid rcon port -1 found', 'Invalid query port 70000 found']]
    ]) {
      const s = await new Server('refused-doors').start({ props })
      for (const w of want) assert.ok(s.log.includes(w), `${w} in ${s.log}`)
      const b = await join(s.port, 'Anna'); assert.equal(b.state, 'play', reason(b)); b.close(); assert.equal((await s.stop()).code, 0)
    }
    tcp.close(); udp.close()
  },

  async rcon_clients_that_misbehave () {
    const port = await freePort(); const s = await new Server('refused-rcon').start({ props: rcon(port) }); const all = []
    const come = async () => { const r = new Rcon(port); all.push(r); await sleep(3); return r }
    const known = await come(); assert.equal((await known.ask(1, 3, 'pw')).id, 1)
    // 64 places: whoever comes then takes that of one who never said the password.
    const silent = []; for (let k = 0; k < 63; k++) silent.push(await come())
    const late = await come(); assert.equal((await late.ask(5, 3, 'pw')).id, 5); await until_(() => silent.some(r => r.closed), 2000, 'a silent client to go'); assert.equal(silent.filter(r => r.closed).length, 1); assert.ok(!known.closed)
    // All who have a place said it: nobody new gets in.
    for (const r of silent) if (!r.closed) assert.equal((await r.ask(9, 3, 'pw')).id, 9)
    const more = await come(); await until_(() => more.closed, 2000, 'the 65th to be turned away'); assert.equal((await known.ask(2, 2, 'seed')).id, 2)
    // Gone before its answer, by a reset too: the others still get theirs.
    for (let k = 0; k < 20; k++) { const r = silent.filter(r => !r.closed)[k]; r.s.write(Rcon.packet(3, 2, 'help')); if (k % 2) r.s.resetAndDestroy(); else r.s.destroy() }
    assert.match((await known.ask(4, 2, 'seed')).text, /Seed/)
    // Half a packet, then the end.
    const half = silent.filter(r => !r.closed && !r.s.destroyed)[0]; half.s.end(Rcon.packet(6, 2, 'seed').subarray(0, 9)); await until_(() => half.closed, 2000, 'the half packet to end')
    // One that asks and never reads: its answers wait, then it is thrown out. The others don't notice.
    await known.ask(8, 2, `data modify storage my:big l set value ["${'x'.repeat(900)}"]`)
    for (let k = 0; k < 9; k++) { await known.ask(8, 2, 'data modify storage my:big m set from storage my:big l'); await known.ask(8, 2, 'data modify storage my:big l append from storage my:big m[]') }
    const deaf = silent.filter(r => !r.closed && !r.s.destroyed)[0]; deaf.s.pause(); const ask = Buffer.concat(Array.from({ length: 10 }, (_, i) => Rcon.packet(i + 10, 2, 'data get storage my:big l')))
    const before = s.rssKb(); let gone = false; const shut = () => (s.log.match(/RCON Client .* shutting down/g) ?? []).length; const were = shut()
    for (let t = 0; t < 300 && !gone; t++) { if (!deaf.s.destroyed) deaf.s.write(ask); await sleep(50); gone = shut() > were }
    assert.ok(gone, 'the deaf client is still there'); assert.ok(s.rssKb() < before + 60000, `${before} kB before, ${s.rssKb()} after`); assert.match((await known.ask(7, 2, 'seed')).text, /Seed/)
    // Slow is not deaf: it gets everything in the end.
    const slow = await come(); assert.equal((await slow.ask(1, 3, 'pw')).id, 1); const at = slow.got.length; slow.s.pause(); for (let k = 0; k < 300; k++) slow.s.write(Rcon.packet(100, 2, 'help')); await sleep(700); slow.s.write(Rcon.packet(101, 2, 'seed')); slow.s.resume()
    await until_(() => slow.got.at(-1)?.id === 101 || slow.closed, 15000, 'the slow client\'s last answer'); assert.ok(!slow.closed && slow.got.length > at + 300)
    for (const r of all) r.s.destroy(); assert.equal((await s.stop()).code, 0); assert.ok(!s.log.includes('blood trap'))
  }
}
await runTests(tests, { limit: 60000 })
