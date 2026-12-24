// The port while the world loads: the server list is answered, players wait, and every way out leaves nothing behind.
import assert from 'assert/strict'
import fs from 'fs'
import net from 'net'
import path from 'path'
import { Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, status, until_ } from './client.mjs'

const early = s => !s.log.includes('Listening on')
/** Starts without waiting for the world; resolves with the first status answer. */
async function opening (s, options = {}) {
  s.port = await freePort(); const started = s.start({ ...options, props: { 'server-port': s.port, ...options.props } }).then(() => null, e => e)
  let first; await until_(async () => { first = await status(s.port).catch(() => null); return first || s.code !== undefined }, 8000, 'the first status')
  return { first, started }
}

const tests = {
  async status_comes_before_the_world () {
    const s = new Server('start-status'); const { first, started } = await opening(s, { props: { motd: 'Soon', 'max-players': 7 } })
    assert.ok(early(s), 'the world was there first'); assert.equal(first.version.protocol, 779); assert.equal(first.players.max, 7); assert.equal(first.players.online, 0)
    assert.equal(await started, null); assert.equal((await status(s.port)).players.max, 7); assert.equal((await s.stop()).code, 0)
  },

  async who_comes_too_early_waits_and_plays () {
    const s = new Server('start-early'); const { started } = await opening(s)
    const joins = ['Ann', 'Ben', 'Cleo'].map(n => join(s.port, n)); await sleep(20)
    const old = join(s.port, 'Old', { protocol: 778 }); assert.ok(early(s), 'the world was there first')
    for (const b of await Promise.all(joins)) assert.equal(b.state, 'play', reason(b))
    assert.match(reason(await old), /incompatible|outdated/); assert.equal(await started, null)
    assert.equal((await status(s.port)).players.online, 3); assert.equal((await s.stop()).code, 0)
  },

  async a_signal_while_loading_stops_cleanly () {
    const s = new Server('start-signal'); const { started } = await opening(s); assert.ok(early(s), 'the world was there first')
    const held = join(s.port, 'Held').catch(() => null); await sleep(10)
    const { code } = await s.stop(); assert.equal(code, 0, s.log); assert.match(s.log, /Stopped/); await started; await held
    await s.start({ keep: true }); assert.equal((await status(s.port)).players.online, 0); assert.equal((await s.stop()).code, 0)
  },

  async a_console_line_while_loading_is_kept () {
    const s = new Server('start-console'); const { started } = await opening(s); s.type('say here I am'); assert.ok(early(s), 'the world was there first')
    assert.equal(await started, null); await until_(() => s.log.includes('here I am'), 3000, 'the line'); assert.equal((await s.stop('console')).code, 0)
  },

  async a_taken_port_is_refused_before_anything_is_written () {
    const other = net.createServer(); await new Promise(resolve => other.listen(0, '127.0.0.1', resolve))
    const s = new Server('start-taken'); await assert.rejects(s.start({ props: { 'server-port': other.address().port } }), /did not start/)
    assert.match(s.log, /FAILED TO BIND TO PORT/); assert.notEqual(s.code, 0); assert.equal(fs.existsSync(path.join(s.dir, 'world/level.dat')), false)
    other.close(); await s.start({ keep: true }); assert.equal((await s.stop()).code, 0)
  },

  async damaged_settings_are_named () {
    // Java's `Properties.load` throws at this escape, so vanilla doesn't start either.
    const s = new Server('start-settings'); fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true })
    const text = 'motd=\\u12\nserver-ip=127.0.0.1\n'; fs.writeFileSync(path.join(s.dir, 'server.properties'), text)
    await assert.rejects(s.start({ keep: true }), /did not start/)
    assert.equal(s.code, 1, s.log); assert.match(s.log, /server\.properties: .+/, 'the file and what is wrong with it')
    assert.equal(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'), text, 'the owner\'s file was changed'); assert.equal(fs.existsSync(path.join(s.dir, 'world')), false)
  },

  async what_cannot_load_lets_everybody_go () {
    const s = new Server('start-broken'); fs.rmSync(s.dir, { recursive: true, force: true })
    const pack = path.join(s.dir, 'world/datapacks/bad'); fs.mkdirSync(path.join(pack, 'data/my/dimension_type'), { recursive: true })
    fs.writeFileSync(path.join(pack, 'pack.mcmeta'), '{"pack":{"description":"a pack","min_format":129,"max_format":129}}'); fs.writeFileSync(path.join(pack, 'data/my/dimension_type/bad.json'), '{')
    s.port = await freePort(); fs.writeFileSync(path.join(s.dir, 'server.properties'), `server-ip=127.0.0.1\nonline-mode=false\nserver-port=${s.port}\n`)
    const started = s.start({ keep: true }).then(() => null, e => e)
    let ended = 0; let opened = 0
    while (s.code === undefined) { const c = net.connect(s.port, '127.0.0.1', () => opened++); c.on('error', () => {}); c.on('close', () => ended++); await sleep(5) }
    assert.ok(await started, 'it started'); assert.notEqual(s.code, 0); assert.ok(opened > 0, 'nobody got in'); await until_(() => ended >= opened, 3000, 'the sockets to close')
    const again = net.createServer(); await new Promise((resolve, reject) => again.once('error', reject).listen(s.port, '127.0.0.1', resolve)); again.close()
  }
}
await runTests(tests)
