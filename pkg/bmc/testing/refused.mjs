#!/usr/bin/env node
// What the server refuses to start with, and says so in one line; and the doors of RCON and the query protocol:
//   node pkg/bmc/testing/refused.mjs [test ...]
import assert from 'assert/strict'
import { spawnSync } from 'child_process'
import dgram from 'dgram'
import fs from 'fs'
import net from 'net'
import path from 'path'
import zlib from 'zlib'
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
    for (const n of ['many', '-1', '100000', '99999999999999999999999']) await refused('chunk-threads=' + n, /chunk-threads must be 0 to \d+, not /, { props: { 'chunk-threads': n } })
    for (const [args, want] of [[['--prot', '25565'], /unknown option --prot/], [['--session-server'], /--session-server needs a value/], [['--port', 'x'], /--port: x is not a number/], [['--port', '70000'], /server-port 70000 is not a port/], [['--world', 'a', '--world', 'b'], /--world is given twice/]]) await refused(args.join(' '), want, { args })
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

  async vanillas_command_line () {
    // As many start scripts have it: `nogui` is accepted, and the port and the folders are others.
    const s = new Server('refused-options'); await folder(s); const [port, other] = [await freePort(), await freePort()]; fs.mkdirSync(path.join(s.dir, 'all'))
    fs.appendFileSync(path.join(s.dir, 'server.properties'), `white-list=false\nlevel-name=Named\nenable-query=true\nquery.port=${other}\n`)
    await s.start({ keep: true, args: ['--universe', 'all/worlds', '--world', 'home', '--port', String(port), '--pidFile', 'number', 'nogui'] })
    assert.equal(fs.readFileSync(path.join(s.dir, 'number'), 'latin1'), String(s.proc.pid)); assert.doesNotMatch(s.log, /WARN\]: .*(nogui|option)/)
    const b = await join(port, 'Anna'); assert.equal(b.state, 'play', reason(b)); b.close()
    const from = s.log.length; s.type('save-all flush'); await until_(() => /Saved the game/.test(s.log.slice(from)), 5000, 'a save')
    assert.equal((await s.stop()).code, 0)
    const at = f => path.join(s.dir, 'all/worlds', f); assert.equal(JSON.parse(fs.readFileSync(at('usercache.json')))[0].name, 'Anna'); assert.ok(fs.existsSync(at('home/level.dat')))
    assert.ok(zlib.gunzipSync(fs.readFileSync(at('home/level.dat'))).includes(Buffer.from('\0\x05Named', 'latin1')), 'the name of the world')
    for (const f of ['usercache.json', 'world', 'Named', 'home']) assert.ok(!fs.existsSync(path.join(s.dir, f)), f)
    assert.deepEqual(fs.readdirSync(s.dir).sort().filter(f => !/\.(json|properties)$/.test(f)), ['all', 'number'])
  },

  async reports_say_where_they_come_from () {
    const s = await new Server('refused-reports').start({ props: { 'level-seed': '77' }, args: ['--serverId', 'lobby-3'], env: { BMC_TEST_TRAP: 'tick:80' } })
    const only = d => { const dir = path.join(s.dir, d), all = fs.readdirSync(dir); assert.equal(all.length, 1); return fs.readFileSync(path.join(dir, all[0]), 'latin1') }
    s.type('perf start'); await sleep(500); s.type('perf stop'); await until_(() => /profiling/i.test(s.log.slice(s.log.indexOf('erf'))) && fs.existsSync(path.join(s.dir, 'debug/profiling')), 3000, 'the report of /perf'); await sleep(200)
    const lines = ['Minecraft Version: 26.4.1', 'Operating System: Linux \\d', 'CPUs: \\d', 'Data Packs at the Start: vanilla', 'World Seed: 77', 'Server Id: lobby-3'].map(l => '\t?' + l + '.*\n').join('')
    assert.match(only('debug/profiling'), new RegExp(lines.replace('Operating', 'Minecraft Version ID.*\n.*Software: bmc\n.*Operating')))
    await s.exited; const crash = only('crash-reports')
    assert.match(crash, new RegExp('System Details --\nDetails:\n' + lines.replace('Operating', 'Minecraft Version ID.*\n.*Software: bmc\n.*Operating') + '\tMemory: \\d+ kB, at most \\d+ kB\n'))
    assert.ok(!crash.includes('127.0.0.1') && !crash.includes(s.dir), 'an address or a folder in the report')
  },

  async bonus_chest_and_demo () {
    const says = async (s, line, re) => { const at = s.log.length; s.type(line); await until_(() => re.test(s.log.slice(at)), 5000, `${re} for ${line} in ${s.log.slice(at)}`); return re.exec(s.log.slice(at)) }
    /** Takes the chests away in the chunk of the spawn point and says how many there were. */
    const chests = async s => {
      const b = await join(s.port, 'Anna', { tweak: b => { b.record = true } }); assert.equal(b.state, 'play', reason(b)); await until_(() => b.chunks.length > 8, 10000, 'chunks')
      const p = Buffer.from(b.packets.find(p => p.name === 'set_default_spawn_position').payload); const at = p.readBigInt64BE(p.indexOf('minecraft:overworld') + 19); const [x, z] = [Number(at >> 38n) & ~15, Number(BigInt.asIntN(64, at << 26n) >> 38n) & ~15]
      let n = 0; for (const [low, high] of [[-60, 60], [61, 180]]) { const [, k] = await says(s, `fill ${x} ${low} ${z} ${x + 15} ${high} ${z + 15} minecraft:air replace minecraft:chest`, /(?:filled (\d+) block|No blocks were filled)/); n += Number(k || 0) }
      const events = b.packets.filter(p => p.name === 'game_event').map(p => Buffer.from(p.payload)).filter(p => p[0] === 5).map(p => p.readFloatBE(1)); b.close(); return { n, events }
    }
    const normal = { 'level-type': 'minecraft:normal', 'level-seed': '5', 'generate-structures': 'false' }
    for (const [args, want, seed] of [[['--bonusChest'], 1, '5'], [[], 0, '5'], [['--demo'], 1, '-343522682']]) {
      const s = await new Server('refused-bonus').start({ props: normal, args }); const [, is] = await says(s, 'seed', /Seed: \[(-?\d+)\]/); assert.equal(is, seed)
      assert.equal((await chests(s)).n, want, args.join()); assert.equal((await s.stop()).code, 0)
      // Only a new world gets one, and it stays that of the demo; the days are told only with the option.
      const t = await new Server('refused-bonus').start({ args, keep: true }); const [, still] = await says(t, 'seed', /Seed: \[(-?\d+)\]/); assert.equal(still, seed); await sleep(500); const again = await chests(t); assert.equal(again.n, 0); assert.equal((await t.stop()).code, 0)
    }
    const s = await new Server('refused-demo').start({ args: ['--demo'] }); const b = await join(s.port, 'Mona', { tweak: b => { b.record = true } }); await sleep(1600)
    const told = b.packets.filter(p => p.name === 'game_event').map(p => Buffer.from(p.payload)).filter(p => p[0] === 5).map(p => p.readFloatBE(1)); assert.ok(told.includes(0), `${told}`)
    b.close(); assert.equal((await s.stop()).code, 0)
  },

  async settings_alone_and_help () {
    const s = new Server('refused-init'); fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true })
    const run = (...args) => spawnSync(process.env.BMC_BIN || path.join(ROOT, 'build/bmc'), args, { cwd: s.dir, encoding: 'utf8', timeout: 20000, env: { ...process.env, BMC_DATA: path.join(ROOT, 'build/bmc.dat') } })
    const help = run('--help'); assert.equal(help.status, 0); assert.match(help.stderr, /--universe FOLDER/); assert.deepEqual(fs.readdirSync(s.dir), [])
    const init = run('--initSettings'); assert.equal(init.status, 0, init.stdout + init.stderr); assert.match(init.stdout, /Initialized 'server\.properties'/); assert.deepEqual(fs.readdirSync(s.dir), ['server.properties'])
    assert.match(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'), /^level-name=world$/m)
  },

  async icons () {
    const png = (w, h, more = 0) => { const b = Buffer.alloc(57 + more); Buffer.from('89504e470d0a1a0a0000000d49484452', 'hex').copy(b); b.writeUInt32BE(w, 16); b.writeUInt32BE(h, 20); b[24] = 8; b[25] = 6; return b }
    const good = png(64, 64); const uri = 'data:image/png;base64,' + good.toString('base64')
    // The world's own icon is taken when there is no file server-icon.png, and only then.
    for (const [what, files, sent, said] of [
      ['a folder', { 'server-icon.png': null }, undefined], ['the server\'s', { 'server-icon.png': good, 'world/icon.png': png(1, 1) }, uri], ['the world\'s', { 'world/icon.png': good }, uri],
      ['the world\'s beside a folder', { 'server-icon.png': null, 'world/icon.png': good }, uri], ['too large', { 'server-icon.png': png(128, 128), 'world/icon.png': good }, undefined, /ERROR\]: Couldn't load server icon server-icon\.png: Invalid world icon size \[128, 128\], but expected \[64, 64\]/],
      ['a photo', { 'world/icon.png': Buffer.from('ffd8ffe000104a464946', 'hex') }, undefined, /Couldn't load server icon world\/icon\.png: Bad PNG Signature/], ['nothing in it', { 'server-icon.png': Buffer.alloc(0) }, undefined, /server-icon\.png: it is cut short/]
    ]) {
      const s = new Server('refused-icon'); await folder(s); fs.mkdirSync(path.join(s.dir, 'world'))
      for (const [f, b] of Object.entries(files)) { if (b) fs.writeFileSync(path.join(s.dir, f), b); else fs.mkdirSync(path.join(s.dir, f)) }
      await s.start({ keep: true }); assert.equal((await status(s.port)).favicon, sent, what); if (said) assert.match(s.log, said, what); else assert.doesNotMatch(s.log, /icon/, what); assert.equal((await s.stop()).code, 0)
    }
    // The longest that fits, and one that does not, where vanilla gives no answer.
    for (const [more, fits] of [[23900, true], [25000, false]]) {
      const s = await new Server('refused-icon').start({ files: { 'server-icon.png': png(64, 64, more) } }); assert.equal(/server icon server-icon\.png is too big/.test(s.log), !fits)
      const got = await status(s.port).then(a => a.favicon.length > 30000, () => false); assert.equal(got, fits, `${more} bytes`)
      const b = await join(s.port, 'Anna'); assert.equal(b.state, 'play', reason(b)); b.close(); assert.equal((await s.stop()).code, 0)
    }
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
