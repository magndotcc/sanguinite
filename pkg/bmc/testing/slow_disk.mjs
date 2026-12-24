// A trap on another thread while thousands of chunks wait to be saved: however long the disk takes, all of them must reach it.
// BMC_SCRATCH should be on a disk slowed to a few MB/s, so that writing takes longer than the ten seconds a save may stand still.
//   node pkg/bmc/testing/slow_disk.mjs [vanilla|compact ...]       FIELDS=20: squares of 256 chunks   AT=900: the tick it traps in
import assert from 'assert/strict'
import { Server, freePort, sleep } from './server.mjs'
import { join, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

const FIELDS = Number(process.env.FIELDS || 20); const AT = Number(process.env.AT || 900)
/** The west end of a square of 16 times 16 chunks; they lie in several region files. */
const west = k => 1024 + k * 256
/** Places that are looked at in each square: its corners and its middle. */
const places = k => [[1, 1], [250, 1], [1, 250], [250, 250], [130, 130]].map(([x, z]) => `${west(k) + x} 200 ${z}`)

async function run (format) {
  const port = await freePort(); const s = new Server(`slow-${format}`)
  const open = async o => {
    await s.start({ props: { 'level-type': 'minecraft:normal', 'level-seed': '5', 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'chunk-format': format }, ...o })
    let r; const enter = async () => { r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1) }; await enter(); let n = 10
    // On a machine with much to do an answer may take long: the question is asked again on a new connection.
    return async line => { for (let i = 0; ; i++) { try { return (await r.ask(++n, 2, line)).text } catch (e) { if (i > 20 || s.code !== undefined) throw e; await enter().catch(() => {}) } } }
  }
  let say = await open({ env: { BMC_TEST_TRAP: `worker:${AT}` } })
  assert.match(await say('save-off'), /./)
  for (let k = 0; k < FIELDS; k++) assert.match(await say(`forceload add ${west(k)} 0 ${west(k) + 255} 255`), /Marked/)
  const began = Date.now()
  for (let k = 0; k < FIELDS; k++) {
    for (const p of places(k)) for (;;) { const got = await say(`setblock ${p} gold_block`); if (/Changed|Could not set/.test(got)) break; assert.match(got, /not loaded/); await sleep(100) }
  }
  console.log(`${format}: ${FIELDS * 256} chunks after ${((Date.now() - began) / 1000).toFixed(1)} s`)
  assert.equal(s.code, undefined, 'it trapped before all was there: a greater AT')
  // The thread that traps packs chunks for players.
  const b = await join(s.port, 'Rita'); const far = setInterval(() => say('tp Rita ~64 ~ ~').catch(() => {}), 200)
  await until_(() => /Encountered an unexpected exception/.test(s.log), 200000, 'the trap'); clearInterval(far); b.close(); const at = Date.now()
  await until_(() => s.code !== undefined, 600000, 'the end'); const took = (Date.now() - at) / 1000
  console.log(`${format}: ended ${took.toFixed(1)} s after the trap\n` + s.log.split('\n').filter(l => /Kept as|Still saving|not saved|Saved\.|Not everything|FATAL/.test(l)).join('\n'))
  assert.equal(s.code, 1)
  say = await open({ keep: true })
  // The squares come back by themselves. A mark that isn't there after a while never reached the disk.
  let gone = Array.from({ length: FIELDS }, (_, k) => places(k)).flat(); const all = gone.length; const until = Date.now() + 40000
  while (gone.length && Date.now() < until) { const still = []; for (const p of gone) if (!/passed/.test(await say(`execute if block ${p} gold_block`))) still.push(p); gone = still; await sleep(200) }
  const lost = gone.length; const there = all - lost
  console.log(`${format}: ${there} of ${all} marks are there`)
  assert.equal((await s.stop('SIGTERM', 300000)).code, 0)
  assert.equal(lost, 0)
}
runTests({ vanilla: () => run('vanilla'), compact: () => run('compact') }, { limit: 1200000 })
