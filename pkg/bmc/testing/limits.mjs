#!/usr/bin/env node
// Limits of the system that a small machine, a container or a stranger can bring the server to, on the real program:
//   node pkg/bmc/testing/limits.mjs [test ...]
// Only the server meets them: threads and memory by a control group of its own (`systemd-run --user`), the full disk is a small
// memory disk in a namespace of its own (`unshare -rm`), and the clock is moved for it alone (a library, built with cc).
// The limit of open files is in floods.mjs, `few_descriptors`; a full disk under the world in pkg/mcsave/tools/live_disk.mjs.
import assert from 'assert/strict'
import { execFileSync, spawnSync } from 'child_process'
import fs from 'fs'
import os from 'os'
import path from 'path'
import { fileURLToPath } from 'url'
import { join, reason, runTests, status, until_ } from './client.mjs'
import { ROOT, Server, sleep } from './server.mjs'

const REAL = process.env.REAL_BMC || process.env.BMC_BIN || path.join(ROOT, 'build/bmc')
const TMP = fs.mkdtempSync(path.join(process.env.BMC_SCRATCH || os.tmpdir(), 'limits-')); process.on('exit', () => fs.rmSync(TMP, { recursive: true, force: true }))
process.env.REAL_BMC = REAL; process.env.XDG_RUNTIME_DIR ||= `/run/user/${process.getuid()}`
/** A server whose program is started by the shell line `how`, which ends in `exec ... "$REAL_BMC" "$@"`. */
async function under (name, how, options = {}) {
  const run = path.join(TMP, name); fs.writeFileSync(run, `#!/bin/sh\n${how}\n`, { mode: 0o755 }); process.env.BMC_BIN = run
  const s = new Server('limits-' + name); s.started = s.start(options); s.started.catch(() => {}); return s
}
const group = limits => `exec systemd-run --user --scope -q ${limits.map(l => '-p ' + l).join(' ')} "$REAL_BMC" "$@"`
/** Plays a little, saves and stops: all of it must work. */
async function works (s) {
  await s.started; const b = await join(s.port, 'Anna'); assert.equal(b.state, 'play', reason(b)); await until_(() => b.chunks.length > 20, 20000, 'chunks')
  const at = s.log.length; s.type('save-all flush'); await until_(() => /Saved the game/.test(s.log.slice(at)), 10000, 'a save'); assert.ok(!b.closed, reason(b)); b.close()
  const r = await s.stop(); assert.equal(r.code, 0, `ended by ${r.signal}: ${s.log.slice(-400)}`)
}
const inside = { props: { 'level-type': 'minecraft:normal', 'view-distance': 10 } }

const tests = {
  async too_few_threads_are_named () {
    // It used to stand still while loading, without a word.
    const s = await under('threads-8', group(['TasksMax=8'])); await assert.rejects(s.started, /did not start/)
    assert.equal(s.code, 1, s.log); const least = Number(/a limit of at least (\d+) processes/.exec(s.log)?.[1]); assert.ok(least > 8, s.log); assert.equal(fs.existsSync(path.join(s.dir, 'world')), false)
    // As many as it asks for are enough, and with one less it says so again.
    const few = await under('threads-less', group([`TasksMax=${least - 4}`])); await assert.rejects(few.started, /did not start/); assert.match(few.log, /too few threads/)
    const s2 = await under('threads-least', group([`TasksMax=${least}`]), inside); await s2.started; assert.match(s2.log, /1 of \d+ threads make chunks/); await works(s2)
  },
  async a_hundred_threads_in_online_mode () {
    // Sixteen threads more ask about players there; a container with 100 lets it run 25 in all.
    const s = await under('threads-online', group(['TasksMax=100']), { args: ['--session-server', 'http://127.0.0.1:1'], props: { 'online-mode': 'true' } })
    await s.started; assert.equal((await status(s.port)).version.protocol, 779); assert.equal((await s.stop()).code, 0)
  },
  async little_memory () {
    for (const [mb, warned] of [[190, true], [266, false]]) {
      const s = await under('memory-' + mb, group([`MemoryMax=${mb}000000`, 'MemorySwapMax=0']), inside); await works(s)
      assert.equal(/Only \d+ MB of memory are allowed/.test(s.log), warned, s.log); if (os.cpus().length >= 8) assert.match(s.log, new RegExp(`\\] ?:? ${mb < 212 ? 1 : 5} of \\d+ threads make chunks`))
    }
  },
  async a_clock_that_jumps () {
    const lib = path.join(TMP, 'clock.so'), off = path.join(TMP, 'off'); fs.writeFileSync(path.join(TMP, 'clock.c'), `#define _GNU_SOURCE
#include <fcntl.h>
#include <stdlib.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>
int clock_gettime(clockid_t c, struct timespec *t) {
  int r = syscall(SYS_clock_gettime, c, t); if (r || (c != CLOCK_REALTIME && c != CLOCK_REALTIME_COARSE)) return r;
  static int fd = -2; if (fd == -2) fd = open(getenv("CLOCK_OFF"), O_RDONLY | O_CLOEXEC);
  char b[32]; long n = fd < 0 ? 0 : pread(fd, b, 31, 0); if (n > 0) { b[n] = 0; t->tv_sec += atol(b); } return r;
}`); execFileSync('cc', ['-O2', '-shared', '-fPIC', '-o', lib, path.join(TMP, 'clock.c')]); fs.writeFileSync(off, '0'.padEnd(12))
    const s = await under('clock', 'exec "$REAL_BMC" "$@"', { env: { LD_PRELOAD: lib, CLOCK_OFF: off } }); await s.started; const b = await join(s.port, 'Anna')
    const time = async () => { const at = s.log.length; s.type('time query gametime'); await until_(() => /time is \d+/.test(s.log.slice(at)), 3000, 'the time'); return Number(/time is (\d+)/.exec(s.log.slice(at))[1]) }
    const hour = () => s.log.trimEnd().split('\n').pop().slice(1, 9)
    // An hour on and back, ten years on, and back to about 1970. Keep-alives come every 15 seconds.
    for (const by of [3600, -3600, 315360000, -1700000000]) {
      // The full save of the round before held the game for about half a second, and it makes up for those ticks first.
      await sleep(2000)
      const before = hour(); fs.writeFileSync(off, String(by).padEnd(12)); const [from, at] = [await time(), performance.now()]; assert.notEqual(hour(), before, 'the clock did not move')
      await sleep(8000); const rate = (await time() - from) / (performance.now() - at) * 1000; console.log(`clock ${by} s off: ${rate.toFixed(1)} ticks/s`); assert.ok(rate > 19 && rate < 21, `${rate} ticks/s`)
      const c = await join(s.port, 'New' + (by < 0 ? 'B' : 'F')); assert.equal(c.state, 'play', reason(c)); c.close()
      const said = s.log.length; s.type('save-all flush'); await until_(() => /Saved the game/.test(s.log.slice(said)), 5000, 'a save')
    }
    assert.ok(!b.closed, reason(b)); assert.doesNotMatch(s.log, /Timed out|Can't keep up/); assert.equal((await s.stop()).code, 0)
  },
  async full_disk_under_console_and_statistics () {
    const r = spawnSync('unshare', ['-rm', process.execPath, fileURLToPath(import.meta.url), '--full-disk'], { encoding: 'utf8', timeout: 90000 }); assert.equal(r.status, 0, r.stdout + r.stderr)
  }
}

if (process.argv[2] === '--full-disk') {
  const disk = path.join(TMP, 'disk'); fs.mkdirSync(disk); execFileSync('mount', ['-t', 'tmpfs', '-o', 'size=60m', 'none', disk]); process.env.BMC_SCRATCH = disk
  // The console goes to a file on the same disk, as with `bmc > log`.
  const { Server: Small } = await import('./server.mjs?small'); const out = path.join(disk, 'console'); fs.writeFileSync(out, '')
  const run = path.join(TMP, 'run'); fs.writeFileSync(run, `#!/bin/sh\ntail -n +1 -F --pid=$$ ${out} 2>/dev/null &\nexec "$REAL_BMC" "$@" > ${out}\n`, { mode: 0o755 }); process.env.BMC_BIN = run
  const s = await new Small('full').start(); const b = await join(s.port, 'Mona'); const dir = path.join(s.dir, 'world', 'players')
  const read = kind => { const d = path.join(dir, kind); return JSON.parse(fs.readFileSync(path.join(d, fs.readdirSync(d).find(f => f.endsWith('.json'))))) }
  const played = () => read('stats').stats['minecraft:custom']['minecraft:play_time']; const known = () => read('advancements')['minecraft:story/root']?.done === true
  const saves = async () => { const at = fs.statSync(out).size; s.type('save-all flush'); await until_(() => /Saved the game/.test(fs.readFileSync(out, 'utf8').slice(at)), 15000, 'a save') }
  await saves(); const first = played(); assert.ok(first > 0); assert.equal(known(), false)
  const fd = fs.openSync(path.join(disk, 'fill'), 'w'); for (const size of [1 << 16, 1 << 12]) { try { for (;;) fs.writeSync(fd, Buffer.alloc(size)) } catch (e) { assert.equal(e.code, 'ENOSPC') } }
  s.type('advancement grant Mona only minecraft:story/root'); for (let i = 0; i < 300; i++) s.type('say nobody can write this down'); s.type('save-all flush')
  await sleep(4000); assert.equal((await status(s.port)).players.online, 1); assert.ok(!b.closed, reason(b))
  assert.ok(played() >= first, 'the statistics on the disk were spoilt'); assert.equal(known(), false)
  fs.rmSync(path.join(disk, 'fill')); fs.closeSync(fd); await sleep(6000); await saves(); const last = played(); console.log(`play time saved: ${first} before, ${last} after`)
  assert.ok(last >= first + 180, `${first} ticks played before, ${last} after`); assert.equal(known(), true, 'the advancement was lost'); assert.ok(!b.closed)
  s.proc.kill('SIGTERM'); const code = await Promise.race([s.exited, sleep(10000)]); assert.equal(code?.code, 0); process.exit(0)
}
runTests(tests, { alone: Object.keys(tests), limit: 120000 })
