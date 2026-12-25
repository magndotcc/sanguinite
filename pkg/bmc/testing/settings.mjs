#!/usr/bin/env node
// Settings of server.properties that show only in a running server: node pkg/bmc/testing/settings.mjs [test ...]
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { join, reason, runTests, until_ } from './client.mjs'
import { Server, sleep } from './server.mjs'

const line = (s, re, ms = 3000) => until_(() => re.test(s.log), ms, `${re} in ${s.log.slice(-900)}`)
const tests = {
  async log_ips () {
    const s = await new Server('settings-ips').start({ props: { 'white-list': 'true' } })
    await join(s.port, 'Stranger', { from: '127.0.0.9' })
    await line(s, /\]: Stranger \(\/127\.0\.0\.9:\d+\) lost connection: You are not white-listed on this server!/)
    s.type('whitelist add friend'); await line(s, /Added friend/)
    const b = await join(s.port, 'friend', { from: '127.0.0.9' }); assert.equal(b.state, 'play', reason(b))
    await line(s, /\]: friend\[\/127\.0\.0\.9:\d+\] logged in with entity id \d+ at \(/)
    b.close(); await line(s, /\]: friend lost connection: Disconnected/)
    await s.stop()
    const t = await new Server('settings-no-ips').start({ props: { 'white-list': 'true', 'log-ips': 'false' } })
    await join(t.port, 'Stranger', { from: '127.0.0.9' }); await line(t, /\]: Stranger \(IP hidden\) lost connection: /)
    t.type('whitelist add friend'); await line(t, /Added friend/)
    const c = await join(t.port, 'friend', { from: '127.0.0.9' }); await line(t, /\]: friend\[IP hidden\] logged in/)
    c.close(); await line(t, /friend lost connection/)
    await t.stop()
    assert.ok(!t.log.includes('127.0.0.9'), t.log)
  },

  async max_world_size () {
    const s = await new Server('settings-size').start({ props: { 'max-world-size': '100' } })
    const b = await join(s.port, 'Walker'); assert.equal(b.state, 'play')
    const border = () => b.packets.find(p => p.name === 'initialize_border')
    await until_(border, 3000)
    const p = border().payload; const size = p.readDoubleBE(24)
    // The border itself keeps its size; its edges are what the setting holds back, and clients are told it as the last-but-two number.
    assert.equal(size, 59999968)
    let at = 32; const varint = () => { let v = 0; for (let k = 0; ; k++) { const x = p[at++]; v |= (x & 127) << (7 * k); if (x < 128) return v } }
    varint(); assert.equal(varint(), 100)
    b.close(); await s.stop()
  },

  async slow_ticks () {
    // Ticks of 400 ms: after three of them they are later together than one may be, and by the end twenty times that. It goes on, and says so.
    const s = await new Server('settings-slow').start({ env: { BMC_TEST_TRAP: 'slow:40' }, props: { 'max-tick-time': '1000' } })
    const b = await join(s.port, 'Load'); await sleep(12000)
    assert.equal(s.code, undefined, s.log.slice(-1500)); assert.ok(!s.log.includes('FATAL'))
    assert.match(s.log, /WARN\]: Can't keep up! Is the server overloaded\? Running \d+ms or \d+ ticks behind/)
    assert.ok(!b.closed); b.close(); assert.equal((await s.stop()).code, 0)
  },

  async max_tick_time () {
    // One tick takes three seconds.
    const s = await new Server('settings-watchdog').start({ env: { BMC_TEST_TRAP: 'stall:40' }, props: { 'max-tick-time': '1000' } })
    const players = [await join(s.port, 'Load')]
    const at = Date.now(); while (s.code === undefined && Date.now() - at < 15000) await sleep(20)
    assert.equal(s.code, 1, s.log.slice(-1500))
    assert.match(s.log, /FATAL\]: A single server tick took 1\.\d\d seconds \(should be max 0\.05\)/)
    assert.match(s.log, /Considering it to be crashed, server will forcibly shutdown\./)
    const dir = path.join(s.dir, 'crash-reports'); const files = fs.readdirSync(dir); assert.equal(files.length, 1)
    assert.match(files[0], /^crash-\d{4}-\d\d-\d\d_\d\d\.\d\d\.\d\d-server\.txt$/)
    const text = fs.readFileSync(path.join(dir, files[0]), 'utf8')
    assert.match(text, /No tick ended: for 1\.\d\d seconds/)
    assert.match(text, /^---- Minecraft Crash Report ----/); assert.match(text, /Description: Watching Server/); assert.match(text, /Threads: \n\t\t\d+ \(/)
    // The tick did end, so the world was saved all the same.
    assert.ok(!s.log.includes('The world was not saved')); assert.match(s.log, /Saving chunks for level/)
    for (const p of players) p.close?.()
    // Off means off.
    const t = await new Server('settings-no-watchdog').start({ env: { BMC_TEST_TRAP: 'stall:40' }, props: { 'max-tick-time': '-1' } })
    const b = await join(t.port, 'Load'); await sleep(6000); assert.equal(t.code, undefined); b.close()
    assert.equal((await t.stop()).code, 0)
  }
}
runTests(tests, { limit: 40000 })
