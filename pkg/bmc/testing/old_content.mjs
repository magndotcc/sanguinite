#!/usr/bin/env node
// Opens the worlds of OldContent.java on the real server and leaves what became of them for it to compare (old_content.sh):
//   node pkg/bmc/testing/old_content.mjs WORLDS OUT VERSION...
// OUT/forced has each after --forceUpgrade alone, OUT/played after a player walked through it, saved, came again and left.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { join, reason, runTests, until_ } from './client.mjs'
import { Server, freePort, sleep } from './server.mjs'

const [worlds, out, ...versions] = process.argv.slice(2)
async function lift (v) {
  const s = new Server('content-' + v); fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true }); fs.cpSync(path.join(worlds, v), path.join(s.dir, 'world'), { recursive: true })
  const port = await freePort(); fs.writeFileSync(path.join(s.dir, 'server.properties'), `server-ip=127.0.0.1\nonline-mode=false\nwhite-list=false\nview-distance=8\nenable-command-block=false\nserver-port=${port}\n`)
  const keep = what => { const to = path.join(out, what, v); fs.rmSync(to, { recursive: true, force: true }); fs.cpSync(path.join(s.dir, 'world'), to, { recursive: true }); fs.writeFileSync(to + '.log', s.log) }
  await s.start({ keep: true, args: ['--forceUpgrade'] }); assert.equal((await s.stop()).code, 0); keep('forced')
  // The played one is not the forced one: its chunks are lifted when somebody comes.
  fs.rmSync(path.join(s.dir, 'world'), { recursive: true }); fs.cpSync(path.join(worlds, v), path.join(s.dir, 'world'), { recursive: true }); let log = ''
  for (let visit = 0; visit < 2; visit++) {
    await s.start({ keep: true }); s.type('tick freeze'); const b = await join(port, 'Anna'); assert.equal(b.state, 'play', reason(b))
    for (const [x, z] of [[24, 8], [88, 24], [136, 8]]) { s.type(`tp Anna ${x} 200 ${z}`); await sleep(1200) }
    await until_(() => b.chunks.length > 80, 20000, 'chunks'); assert.ok(!b.closed, reason(b)); const at = s.log.length; s.type('save-all flush'); await until_(() => /Saved the game/.test(s.log.slice(at)), 15000, 'a save')
    b.close(); assert.equal((await s.stop()).code, 0); log += s.log
  }
  s.log = log; keep('played')
}
await runTests(Object.fromEntries(versions.map(v => [v, () => lift(v)])), { limit: 100000 })
