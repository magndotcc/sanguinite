// Trouble with the disk under a running server: full, read-only, damaged behind its back, not readable for a while, very slow. What was saved well stays, players
// go on, the console says what is wrong, and all is saved once the disk works again.
//   node pkg/mcsave/tools/live_disk.mjs [vanilla|compact] [TEST...]
// Every test has a small memory disk in a namespace of its own (`unshare -rm`), never a real one. They run at the same time.
import assert from 'assert/strict'
import { execFileSync, spawn } from 'child_process'
import fs from 'fs'
import path from 'path'
import { fileURLToPath } from 'url'
import { Server, freePort, sleep } from '../../bmc/testing/server.mjs'
import { join, until_ } from '../../bmc/testing/client.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'

const SELF = fileURLToPath(import.meta.url)
const [format = 'vanilla', ...names] = process.argv.slice(2)
const DISK = process.env.LIVE_DISK
let last

async function open (name, keep = false, env = {}) {
  const s = new Server(name); last = s
  const port = keep ? Number(/^rcon.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start(keep ? { keep: true, env } : { env, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'chunk-format': format, gamemode: 'creative', 'view-distance': '4' } })
  const r = new Rcon(port); await r.ask(1, 3, 'pw')
  let n = 10
  s.slowest = 0
  s.say = async (line, limit = 60000) => {
    const id = ++n, t = performance.now(); let a
    r.s.write(Rcon.packet(id, 2, line)); await until_(() => (a = r.got.find(p => p.id === id)) || r.closed, limit, 'the answer to ' + line)
    if (!a) throw new Error('RCON closed: ' + s.log.slice(-600))
    s.slowest = Math.max(s.slowest, performance.now() - t)
    return a.text
  }
  return s
}
const X = [1, 20, 40, 60, 1 + 512, 20 + 512]
const put = async (s, y, block) => { for (const x of X) assert.match(await s.say(`setblock ${x} ${y} 5 ${block}`), /Changed/) }
const there = async (s, y, block) => { for (const x of X) assert.match(await s.say(`execute if block ${x} ${y} 5 ${block}`), /passed/, `${block} at ${x} ${y} 5`) }
const load = async s => { for (const x of X) await s.say(`forceload add ${x} 5`); await until_(async () => (await Promise.all(X.map(x => s.say(`execute if loaded ${x} 0 5`)))).every(t => /passed/.test(t)), 20000, 'the chunks') }
const world = s => path.join(s.dir, 'world')
const FILL = () => path.join(DISK, 'filler')
/** Not a byte is left. */
const fill = () => { const f = fs.openSync(FILL(), 'a'); for (const size of [1 << 20, 4096, 1]) { const b = Buffer.alloc(size); try { for (;;) if (fs.writeSync(f, b) < size) break } catch (e) { assert.equal(e.code, 'ENOSPC') } } fs.closeSync(f) }
const wrong = s => s.log.split('\n').filter(l => /\b(WARN|ERROR)\b/.test(l) && !/OFFLINE|authenticate|hacker|online-mode|start\.dat|No key layers/.test(l))
/** Players notice nothing: they can come, act, and are answered. */
async function goes_on (s, bot) {
  s.slowest = 0
  assert.match(await s.say('setblock 30 -40 30 stone'), /Changed/); assert.match(await s.say('setblock 30 -40 30 air'), /Changed/)
  const other = await join(s.port, 'Newcomer'); await until_(() => other.chunks.length > 20, 10000, 'land for a newcomer'); other.close()
  assert(!bot.closed, 'the player was thrown out'); assert(s.code === undefined && !s.signal, 'the server ended: ' + s.log.slice(-800))
  assert(s.slowest < 1000, `an answer took ${Math.round(s.slowest)} ms`)
}
/** The world as it is on the disk now, opened by another server, has everything of the last good save. */
async function copy_has (s, name, check) {
  const c = new Server(name); fs.mkdirSync(c.dir, { recursive: true })
  fs.cpSync(s.dir, c.dir, { recursive: true })
  const props = path.join(c.dir, 'server.properties'); let text = fs.readFileSync(props, 'utf8')
  text = text.replace(/^server-port=.*/m, 'server-port=' + await freePort()).replace(/^rcon.port=.*/m, 'rcon.port=' + await freePort()); fs.writeFileSync(props, text)
  const t = await open(name, true); await load(t); await check(t); assert.equal((await t.stop()).code, 0)
  assert.deepEqual(wrong(t), [])
}
async function begun (name, env) {
  const s = await open(name, false, env); const bot = await join(s.port, 'Mona'); await until_(() => bot.chunks.length > 20, 20000, 'land')
  await load(s); await put(s, -50, 'gold_block'); await s.say('give Mona minecraft:diamond 7'); assert.match(await s.say('save-all flush'), /Saved the game/)
  // `save-all flush` holds the game until the disk has everything, as vanilla's does, so a very slow disk is felt there.
  assert.deepEqual(wrong(s).filter(l => name !== 'slow' || !/Can't keep up/.test(l)), [])
  return [s, bot]
}
const old_state = async t => { await there(t, -50, 'gold_block'); assert.match(await with_mona(t), /diamond/) }
const new_state = async t => { await old_state(t); await there(t, -48, 'diamond_block'); assert.match(await with_mona(t), /emerald/) }
async function with_mona (t) { const b = await join(t.port, 'Mona'); await until_(() => b.joined, 10000, 'Mona'); const text = await t.say('data get entity Mona Inventory'); b.close(); await sleep(100); return text }
const change = async s => { await put(s, -48, 'diamond_block'); await s.say('give Mona minecraft:emerald 9') }

/** Trouble begins and ends; in between something is to be saved. */
async function through (name, trouble, better, says) {
  const [s, bot] = await begun(name)
  await trouble(s); await change(s)
  const said = await s.say('save-all flush')
  await sleep(500)
  await goes_on(s, bot)
  const lines = wrong(s)
  console.log(`  ${name}: "${said.trim()}"; ${lines.length} lines, such as: ${[...new Set(lines.map(l => l.slice(11).replace(/-?\d+,-?\d+|\[-?\d+, -?\d+\]/g, 'X').slice(0, 170)))].slice(0, 6).join(' | ')}`)
  assert(lines.some(l => says.test(l)), 'the console does not say what is wrong')
  assert(!/Saved the game/.test(said), 'it says that the game was saved')
  // Whoever reads the disk now, as after a power cut, finds the last good save.
  await copy_has(s, '../../elsewhere/' + name + '-copy', old_state)
  await better(s)
  // By itself, without anybody asking.
  await until_(async () => { await sleep(500); return /Saved the game/.test(await s.say('save-all flush')) }, 20000, 'a save that works again')
  await s.stop('SIGKILL')
  const t = await open(name, true); await load(t); await new_state(t); assert.equal((await t.stop()).code, 0); assert.deepEqual(wrong(t), [])
}
/** The trouble is there while the server stops. */
async function stopped_in (name, trouble, better, says) {
  const [s] = await begun(name)
  await trouble(s); await change(s)
  const t0 = performance.now(); const end = await s.stop(); const ms = Math.round(performance.now() - t0)
  const lines = wrong(s); console.log(`  ${name}: ${ms} ms, exit code ${end.code}, last words: ${lines.slice(-2).map(l => l.slice(11, 180)).join(' | ')}`)
  if (end.signal) console.log('  the log ends:\n' + s.log.split('\n').slice(-25).map(l => '    ' + l.slice(0, 160)).join('\n') + `\n  ${s.log.split('\n').length} lines`)
  assert.equal(end.signal, null, 'it had to be killed'); assert(lines.some(l => says.test(l)) && lines.some(l => /saves are lost/.test(l)), 'the console does not say what is wrong')
  await better(s)
  const t = await open(name, true); await load(t); await old_state(t); assert.equal((await t.stop()).code, 0); assert.deepEqual(wrong(t), [])
}
/** The trouble is there as the server starts: it says why it doesn't, and nothing in the world is touched. */
async function not_started (name, trouble, better, says) {
  const [first] = await begun(name); assert.equal((await first.stop()).code, 0)
  // level.dat is written at every start; those before it are what counts then.
  const all = () => fs.readdirSync(world(first), { recursive: true }).filter(f => fs.statSync(path.join(world(first), f)).isFile() && !/session\.lock$/.test(f)).sort().map(f => f + ' ' + fs.readFileSync(path.join(world(first), f)).toString('base64'))
  const before = all(); await trouble(first)
  let why = ''; const t0 = performance.now()
  try { const s = await open(name, true); why = 'it started'; await s.stop() } catch (e) { why = String(e.message) }
  console.log(`  ${name}: ${Math.round(performance.now() - t0)} ms, ${why.trim().split('\n').slice(-2).join(' | ').slice(0, 300)}`)
  assert.match(why, says); assert.deepEqual(all(), before, 'the world was changed')
  await better(first)
  const t = await open(name, true); await load(t); await old_state(t); assert.equal((await t.stop()).code, 0); assert.deepEqual(wrong(t), [])
}
const mount = (...a) => execFileSync('mount', a)
const locked = s => { mount('--bind', world(s), world(s)); mount('-o', 'remount,bind,ro', world(s)) }
const unlocked = s => { mount('-o', 'remount,bind,rw', world(s)) }
const regions = s => path.join(world(s), 'dimensions/minecraft/overworld/region')

const tests = {
  full: () => through('full', async () => fill(), async () => fs.rmSync(FILL()), /No space left on device/),
  full_stop: () => stopped_in('full_stop', async () => fill(), async () => fs.rmSync(FILL()), /No space left on device/),
  read_only: () => through('read_only', async s => locked(s), async s => unlocked(s), /Read-only file system/),
  read_only_stop: () => stopped_in('read_only_stop', async s => locked(s), async s => unlocked(s), /Read-only file system/),

  async damaged () {
    const [s, bot] = await begun('damaged')
    // The chunks far away are let go, then their region file is spoilt from the second third on.
    for (const x of X.slice(4)) await s.say(`forceload remove ${x} 5`)
    await until_(async () => !/passed/.test(await s.say(`execute if loaded ${X[4]} 0 5`)), 20000, 'the chunk to go'); await sleep(500)
    const far = fs.readdirSync(regions(s)).find(f => /^r\.1\.0\./.test(f)); const file = path.join(regions(s), far); const b = fs.readFileSync(file)
    b.fill(0xab, format === 'compact' ? Math.floor(b.length / 3) : 8192); fs.writeFileSync(file, b)
    for (const x of X.slice(4)) await s.say(`forceload add ${x} 5`, 15000)
    await until_(async () => /passed/.test(await s.say(`execute if loaded ${X[4]} 0 5`)), 20000, 'the chunk again')
    await goes_on(s, bot)
    const lines = wrong(s); console.log(`  damaged: ${lines.length} lines, such as: ${lines.slice(0, 4).map(l => l.slice(11, 200)).join(' | ')}`)
    assert(lines.some(l => /1\.0|32|33/.test(l)), 'the console does not say what is wrong')
    // The header of the near one, which the server knows by heart, is spoilt as well; the next save puts it right.
    const near = path.join(regions(s), fs.readdirSync(regions(s)).find(f => /^r\.0\.0\./.test(f)))
    if (format === 'vanilla') { const h = fs.openSync(near, 'r+'); fs.writeSync(h, Buffer.alloc(8192, 0x55), 0, 8192, 0); fs.closeSync(h) }
    await change(s); assert.match(await s.say('save-all flush'), /Saved the game/); await s.stop('SIGKILL')
    const t = await open('damaged', true); await load(t)
    for (const x of X.slice(0, 4)) assert.match(await t.say(`execute if block ${x} -50 5 gold_block`), /passed/, 'gold at ' + x)
    await there(t, -48, 'diamond_block'); assert.match(await with_mona(t), /diamond[^]*emerald|emerald[^]*diamond/)
    assert.equal((await t.stop()).code, 0)
    // Nothing of what was there is thrown away: a copy is kept.
    const all = fs.readdirSync(world(s), { recursive: true }); assert(all.some(f => /damaged|corrupt/.test(f)), 'no copy of the damaged bytes')
  },

  start_full: () => not_started('start_full', async () => fill(), async () => fs.rmSync(FILL()), /No space left on device|nothing can be saved/),
  start_read_only: () => not_started('start_read_only', async s => locked(s), async s => unlocked(s), /Read-only file system|nothing can be saved/),

  /** Files that can't be opened: their chunks don't come, not empty and not made anew, until they can. */
  async unreadable () {
    const [first] = await begun('unreadable')
    for (const x of X.slice(4)) assert.match(await first.say(`summon armor_stand ${x} -49 5 {Tags:["far${x}"],NoGravity:1b}`), /Summoned/)
    for (const x of X.slice(4)) await first.say(`forceload remove ${x} 5`)
    assert.equal((await first.stop()).code, 0)
    const s = await open('unreadable', true), bot = await join(s.port, 'Mona'); await until_(() => bot.chunks.length > 20, 20000, 'land')
    const entities = path.join(world(s), 'dimensions/minecraft/overworld/entities')
    const files = [[regions(s), fs.readdirSync(regions(s)).find(f => /^r\.1\.0\./.test(f))], [entities, 'r.1.0.mca']].map(([d, f]) => path.join(d, f))
    const far = async () => /passed/.test(await s.say(`execute if loaded ${X[4]} 0 5`))
    // First the blocks can't be read, then only the entities, then all can.
    for (const f of files) { fs.renameSync(f, f + '.away'); fs.mkdirSync(f) }
    for (const x of X.slice(4)) await s.say(`forceload add ${x} 5`, 15000)
    await sleep(6000); assert(!await far(), 'a chunk came that could not be read'); await goes_on(s, bot)
    const say = async () => { const t = await s.say('save-all flush'); return /Saved the game/.test(t) }
    assert(await say(), 'nothing else can be saved')
    fs.rmdirSync(files[0]); fs.renameSync(files[0] + '.away', files[0])
    await sleep(8000); assert(!await far(), 'a chunk came without its entities')
    fs.rmdirSync(files[1]); fs.renameSync(files[1] + '.away', files[1])
    await until_(far, 30000, 'the chunk, once it can be read')
    const lines = wrong(s); console.log(`  unreadable: ${lines.length} lines, such as: ${[...new Set(lines.map(l => l.slice(11, 200)))].slice(0, 4).join(' | ')}`)
    assert(lines.length > 0, 'the console does not say what is wrong'); assert(lines.length < 60, 'the console says it over and over')
    for (const x of X) assert.match(await s.say(`execute if block ${x} -50 5 gold_block`), /passed/, 'gold at ' + x)
    for (const x of X.slice(4)) assert.match(await s.say(`execute if entity @e[tag=far${x}]`), /count: 1|passed/, 'the stand at ' + x)
    assert.equal((await s.stop()).code, 0)
    const t = await open('unreadable', true); await load(t); await old_state(t)
    for (const x of X.slice(4)) assert.match(await t.say(`execute if entity @e[tag=far${x}]`), /count: 1\b|passed/, 'the stand at ' + x + ' afterwards')
    assert.equal((await t.stop()).code, 0); assert.deepEqual(wrong(t), [])
  },

  async slow () {
    // Every write, wait and new name takes a tenth of a second: some ten saves a second at best.
    const slow = path.join(DISK, 'slow'); fs.writeFileSync(slow, `#!/bin/sh\nexec strace -f -qq --seccomp-bpf -o /dev/null -e trace=fsync,fdatasync,pwrite64,rename,renameat,renameat2 -e inject=fsync,fdatasync,pwrite64,rename,renameat,renameat2:delay_enter=100000 ${process.env.BMC_REAL} "$@"\n`, { mode: 0o755 })
    process.env.BMC_BIN = slow
    const [s, bot] = await begun('slow')
    await change(s)
    // A stretch of new land meanwhile.
    s.slowest = 0; let most = 0; const from = Date.now()
    for (let k = 1; k <= 20; k++) { await s.say(`tp Mona ${k * 150} 100 0`); await sleep(400); most = Math.max(most, s.slowest) }
    const asked = performance.now(); assert.match(await s.say('save-all', 5000), /./); const answer = performance.now() - asked
    await goes_on(s, bot)
    const late = wrong(s); console.log(`  slow: the slowest answer took ${Math.round(most)} ms, save-all ${Math.round(answer)} ms, ${late.length} warnings: ${late.slice(0, 2).map(l => l.slice(11, 160)).join(' | ')}`)
    assert(most < 1000, 'the game waits for the disk')
    const t0 = performance.now(); s.type('stop'); const end = await Promise.race([s.exited, sleep(120000)]); assert(end, 'it does not stop')
    console.log(`  slow: stopped in ${Math.round(performance.now() - t0)} ms, exit code ${end.code}, after ${Math.round((Date.now() - from) / 1000)} s`)
    assert.equal(end.code, 0)
    process.env.BMC_BIN = process.env.BMC_REAL
    const t = await open('slow', true); await load(t); await new_state(t); assert.equal((await t.stop()).code, 0); assert.deepEqual(wrong(t), [])
  }
}

if (DISK) {
  const name = names[0]
  try { mount('-t', 'tmpfs', '-o', `size=${name === 'slow' ? 600 : 150}m`, 'none', DISK); fs.mkdirSync(path.join(DISK, 'w')); await tests[name](); console.log('PASS ' + name); process.exit(0) } catch (e) { console.log(`FAIL ${name}: ${e.stack.slice(0, 1200)}\n  the log ends:\n${(last?.log ?? '').split('\n').slice(-60).map(l => '    ' + l.slice(0, 200)).join('\n')}`); process.exit(1) }
} else {
  const base = process.env.BMC_SCRATCH || path.join(process.cwd(), 'scratch'); const list = names.length ? names : Object.keys(tests)
  const ok = await Promise.all(list.map(name => new Promise(resolve => {
    const dir = path.join(base, `disk-${format}-${name}`); fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(path.join(dir, 'disk'), { recursive: true })
    // The copies stand beside the small disk, not on it.
    fs.mkdirSync(path.join(dir, 'elsewhere'))
    const real = process.env.BMC_BIN || path.join(path.dirname(SELF), '../../../build/bmc')
    const p = spawn('unshare', ['-rm', process.execPath, SELF, format, name], { env: { ...process.env, BMC_BIN: real, BMC_REAL: real, LIVE_DISK: path.join(dir, 'disk'), BMC_SCRATCH: path.join(dir, 'disk/w') } })
    let text = ''; for (const o of [p.stdout, p.stderr]) o.on('data', d => { text += d })
    const late = setTimeout(() => { text += `FAIL ${name}: no end after 200 s\n`; p.kill('SIGKILL') }, 200000)
    p.on('exit', code => { clearTimeout(late); process.stdout.write(text); fs.rmSync(dir, { recursive: true, force: true }); resolve(code === 0) })
  })))
  console.log(`${format}: ${ok.filter(Boolean).length} / ${ok.length} passed`); process.exit(ok.every(Boolean) ? 0 : 1)
}
