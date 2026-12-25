// The memory of a server nobody plays on, with idle-memory-to-disk: it goes, comes back before anybody is let in, nothing of the
// world is lost by it, and whatever step fails, the server goes on (or, when the disk doesn't give it back, ends with the world saved).
// node pkg/bmc/testing/idle_memory.mjs
import crypto from 'crypto'
import fs from 'fs'
import net from 'net'
import path from 'path'
import { Bot } from '../../../tools/bot/bot.mjs'
import { Server, sleep } from './server.mjs'

let failed = 0
const check = (ok, what) => { console.log(ok ? 'ok  ' : 'FAIL', what); if (!ok) failed++ }
const own = s => Number(/RssAnon:\s+(\d+)/.exec(fs.readFileSync(`/proc/${s.pid}/status`, 'utf8'))[1]) / 1024
const mapped = s => fs.readFileSync(`/proc/${s.pid}/maps`, 'utf8').split('\n').filter(l => l.includes('(deleted)')).length
const until = async (f, ms) => { const end = Date.now() + ms; while (Date.now() < end) { if (await f()) return true; await sleep(50) } return false }
const props = { 'level-type': 'minecraft:normal', 'level-seed': '7', 'view-distance': '4', 'idle-memory-to-disk': 'true', 'pause-when-empty-seconds': '1' }
const chunks = b => b.packets.filter(p => p.name === 'level_chunk_with_light').length

async function visit (s, name) {
  const b = new Bot({ port: s.port, name, viewDistance: 4 })
  try { await b.login() } catch (e) { return { why: String(e) } }
  const all = await until(() => chunks(b) >= 60, 20000)
  return { b, all }
}

/** A hash of every file of the world. */
const saved = s => { const h = crypto.createHash('sha256'); const dir = path.join(s.dir, 'world'); for (const f of fs.readdirSync(dir, { recursive: true }).sort()) { const p = path.join(dir, f); if (fs.statSync(p).isFile()) h.update(f).update(fs.readFileSync(p)) } return h.digest('hex') }
/** Whether the server list is answered. */
const listed = s => new Promise(resolve => {
  const c = net.connect(s.port, '127.0.0.1'); let got = ''
  c.on('connect', () => c.write(Buffer.from([0x10, 0, 0x8b, 6, 9, ...Buffer.from('127.0.0.1'), 0x30, 0x39, 1, 1, 0]))); c.on('data', d => { got += d; if (got.includes('26.4.1')) { c.destroy(); resolve(true) } }); c.on('error', () => resolve(false)); c.on('close', () => resolve(false)); setTimeout(() => c.destroy(), 3000)
})

/** Nobody is here: what was loaded goes, a login, a command and /reload work, and it goes again. */
async function lives (label, step, goes) {
  const s = await new Server('idle-memory-' + label).start({ props, env: { BMC_TEST_REST: `${step}:60` } })
  const before = own(s)
  const went = await until(() => mapped(s) > 0 && own(s) < 25, goes ? 25000 : 6000)
  if (goes) check(went, `${label}: at rest the server has ${own(s).toFixed(1)} MB of its own, before ${before.toFixed(1)}`)
  else check(!went && s.code === undefined, `${label}: nothing is let go, and the server runs (${own(s).toFixed(1)} MB)`)
  const low = own(s); let pings = 0; for (let k = 0; k < 20; k++) pings += await listed(s)
  check(pings === 20 && (!goes || own(s) < low + 3), `${label}: 20 server list pings are answered and fetch nothing (${low.toFixed(1)}, then ${own(s).toFixed(1)} MB)`)
  const v = await visit(s, 'Guest')
  check(v.all, `${label}: a player gets in and has their chunks ${v.why ?? ''}`)
  s.type('setblock ~ 200 ~ minecraft:diamond_block'); s.type('save-all flush'); await until(() => s.log.includes('Saved the game'), 5000)
  v.b?.close()
  if (goes) {
    check(await until(() => own(s) < before + 60 && mapped(s) > 0, 30000), `${label}: and again after they left (${own(s).toFixed(1)} MB)`)
    await sleep(5000)
    const away = own(s)
    s.log = ''; s.type('reload'); check(await until(() => /Reloading/.test(s.log), 8000), `${label}: /reload from the console (${away.toFixed(1)} MB before)`)
    await sleep(1500)
    const w = await visit(s, 'Second'); check(w.all, `${label}: a player after that ${w.why ?? ''}`); w.b?.close()
  }
  const { code } = await s.stop()
  check(code === 0 && /Stopped/.test(s.log), `${label}: it ends well (${code})`)
  check(!/ERROR|trap/.test(s.log), `${label}: no error is logged`)
  const again = await new Server('idle-memory-' + label).start({ keep: true })
  const x = await visit(again, 'Guest'); check(x.all, `${label}: the world opens again`); x.b?.close(); await again.stop()
}

/** What the world is asked about; the same before and after, whatever happened between. */
const QUESTIONS = ['time query gametime', 'time query day', 'data get block 1 100 1', 'data get storage idle:box', 'scoreboard players get Rita kills', 'gamerule keep_inventory', 'weather query', 'data get entity @e[type=cow,limit=1] Pos', 'data get entity @e[type=cow,limit=1] CustomName', 'execute if block 2 100 2 minecraft:gold_block', 'difficulty', 'bossbar list', 'worldborder get', 'team list', 'random value 1..1000000 idle:seq']
async function asked (s, line) { const from = s.log.length; s.type(line); s.type('say end-of-answer'); await until(() => s.log.slice(from).includes('end-of-answer'), 8000); return s.log.slice(from).split('\n').filter(l => l && !/end-of-answer|joined the game|left the game|logged in|lost connection/.test(l)).map(l => l.replace(/^\[[^\]]*\] \[[^\]]*\]: /, '')).join('\n') }
/** Something of every kind that is saved, then a rest. Gives a hash of the files as they are while everything is away. */
async function filled (name, env, more = {}) {
  const s = await new Server('idle-memory-' + name).start({ props: { ...props, ...more }, env })
  const v = await visit(s, 'Guest'); check(v.all, `${name}: a player plays`)
  await asked(s, 'gamemode creative Guest'); await asked(s, 'tp Guest 1 101 1')
  let there = ''; check(await until(async () => /passed/.test(there = await asked(s, 'execute if loaded 1 100 1')), 15000), `${name}: the place is loaded ${there}`)
  for (const c of ['setblock 1 100 1 minecraft:chest{Items:[{Slot:3b,id:"minecraft:diamond",count:7}]}', 'setblock 2 100 2 minecraft:gold_block', 'fill 3 99 3 8 99 8 minecraft:stone', 'summon cow 5 100 5 {NoAI:1b,CustomName:"Idle",PersistenceRequired:1b}', 'data merge storage idle:box {a:5}', 'scoreboard objectives add kills dummy', 'scoreboard players set Rita kills 42', 'gamerule keep_inventory true', 'give Guest minecraft:emerald 9', 'bossbar add idle:bar "Bar"', 'team add idle']) { const a = await asked(s, c); if (/<--\[HERE\]|not loaded|[Uu]nknown|Could not|Incorrect|Expected/.test(a) || !a) check(false, `${name}: ${c}: ${a}`) }
  check(/passed/.test(await asked(s, 'execute if block 2 100 2 minecraft:gold_block')), `${name}: the gold block is placed`)
  await sleep(500); v.b?.close()
  return s
}
const away = async (s, name) => { check(await until(() => mapped(s) > 0 && own(s) < 60, 40000), `${name}: everything is away (${own(s).toFixed(1)} MB)`); await sleep(1500) }
/** Opens the world again with somebody in it and answers the questions; the chest, the cow and what the player had must be there. */
async function whole (name, want = {}) {
  const s = await new Server('idle-memory-' + name).start({ keep: true, env: {} })
  const v = await visit(s, 'Guest'); check(v.all, `${name}: the world opens again`)
  const all = {}; for (const q of QUESTIONS) all[q] = await asked(s, q)
  check(/diamond/.test(all['data get block 1 100 1']) && /7/.test(all['data get block 1 100 1']), `${name}: the chest has its diamonds (${all['data get block 1 100 1'].slice(0, 120)})`)
  check(/Idle/.test(all[QUESTIONS[8]]), `${name}: the cow is there`); check(/42/.test(all[QUESTIONS[4]]) && /a: 5/.test(all[QUESTIONS[3]]), `${name}: scores and storage are there`)
  check(/passed/.test(all[QUESTIONS[9]]), `${name}: the gold block is there (${all[QUESTIONS[9]].slice(0, 90)})`); check(/true/.test(all[QUESTIONS[5]]), `${name}: the game rule is there`)
  check(/emerald/.test(await asked(s, 'data get entity Guest Inventory')), `${name}: the player has their emeralds`); check(/Bar/.test(all['bossbar list']) && /idle/.test(all['team list']), `${name}: bossbar and team are there`)
  for (const [q, re] of Object.entries(want)) { const got = await asked(s, q); check(re.test(got), `${name}: ${q} says ${re} (${got.slice(0, 100)})`) }
  v.b?.close(); const e = await s.stop(); check(e.code === 0, `${name}: and ends well`)
}

/** The disk fails while everything is away: whoever comes finds nobody, and the world is the saved one, byte for byte. */
async function lost () {
  for (const [name, come] of [['lost-login', s => visit(s, 'Guest').then(v => v.b?.close())], ['lost-console', async s => s.type('setblock 2 100 2 minecraft:air')], ['lost-stop', async s => { s.proc.kill('SIGTERM') }], ['lost-forceload', async s => s.type('forceload add 0 0')]]) {
    const s = await filled(name, { BMC_TEST_REST: '11:60' }); await away(s, name)
    const had = saved(s); await sleep(3000); check(saved(s) === had, `${name}: nothing is written while everything is away`)
    await come(s)
    check(await until(() => s.code !== undefined, 5000) && s.code === 74, `${name}: the server ends (${s.code})`)
    check(saved(s) === had, `${name}: the saved world is the same, byte for byte`); check(/world was saved before/.test(s.log), `${name}: and it says why`)
    await whole(name)
  }
}

/** A change after everything was away: fetched first, then the change, then a save before anything goes again, and only then the disk fails. */
async function changed () {
  const s = await filled('changed', { BMC_TEST_REST: '0:60' }); await away(s, 'changed')
  for (const [n, c, q, re] of [[1, 'scoreboard players set Rita kills 42', 'scoreboard players get Rita kills', /42/], [2, 'data merge storage idle:box {b:77}', 'data get storage idle:box b', /77/], [3, 'gamerule keep_inventory true', 'gamerule keep_inventory', /true/], [4, 'time set 5000', 'time query day', /\d/]]) {
    await asked(s, c); check(re.test(await asked(s, q)), `changed: ${c} works out of the rest`); await until(() => own(s) > 30, 1000); await away(s, `changed ${n}`)
  }
  s.type('save-off'); await sleep(200); s.type('data merge storage idle:box {c:88}'); await sleep(9000)
  check(own(s) > 25, `changed: with /save-off nothing is let go (${own(s).toFixed(1)} MB)`); s.type('save-on'); await away(s, 'changed after /save-on')
  s.proc.kill('SIGKILL'); await s.exited
  await whole('changed', { 'data get storage idle:box b': /77/, 'data get storage idle:box c': /88/ })
}

/** Stopped and killed while everything is away. */
async function ended () {
  for (const how of ['SIGTERM', 'SIGINT', 'console', 'SIGKILL']) {
    const name = 'ended-' + how, s = await filled(name, { BMC_TEST_REST: '0:60' }); await away(s, name)
    if (how === 'SIGKILL') { s.proc.kill(how); await s.exited } else { const e = await s.stop(how); check(e.code === 0 && /Stopped/.test(s.log), `${name}: it ends well (${e.code})`) }
    await whole(name)
  }
}

/** Without a pause the world goes on by itself, so nothing may be let go. */
async function unpaused () { const s = await filled('unpaused', { BMC_TEST_REST: '0:60' }, { 'pause-when-empty-seconds': '0' }); await sleep(12000); check(mapped(s) === 0, 'unpaused: nothing is let go while ticks run'); await s.stop() }

const off = async () => {
  const s = await new Server('idle-memory-off').start({ props: { ...props, 'idle-memory-to-disk': 'false' }, env: { BMC_TEST_REST: '0:60' } })
  await sleep(8000); check(mapped(s) === 0 && own(s) > 25, `off: nothing happens without the setting (${own(s).toFixed(1)} MB)`); await s.stop()
}
const only = process.argv[2]
const all = { good: () => lives('good', 0, true), lost, changed, ended, unpaused, off }
for (const k of [1, 2, 3, 4, 5, 6, 7, 8, 9, 12]) all['step' + k] = () => lives('step' + k, k, false)
for (const [name, f] of Object.entries(all)) if (!only || only.split(',').includes(name)) try { await f() } catch (e) { check(false, `${name}: ${e.stack}`) }
console.log(failed ? `${failed} FAILED` : 'all ok')
process.exit(failed ? 1 : 0)
