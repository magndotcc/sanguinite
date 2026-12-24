// The world's folder: what a restart, a kill and a full stop leave of it, and which folders are refused.
import assert from 'assert/strict'
import { execFileSync } from 'child_process'
import fs from 'fs'
import path from 'path'
import { ROOT, Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

/** A server with RCON, and `say` that runs a command there. */
async function open (name, { props = {}, ...more } = {}) {
  const s = new Server(name)
  // A folder used again has its ports already.
  const old = key => Number(new RegExp(`^${key}=(\\d+)`, 'm').exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1])
  const port = more.keep ? old('rcon.port') : await freePort()
  await s.start({ props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', ...props }, ...more })
  const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
  let n = 10
  s.say = async line => (await r.ask(++n, 2, line)).text
  return s
}
/** The same folder again, as it is. */
const again = s => open(path.basename(s.dir), { keep: true })
const is = async (s, x, y, z, block) => assert.match(await s.say(`execute if block ${x} ${y} ${z} ${block}`), /passed/, `${block} at ${x} ${y} ${z}`)

const change = async s => {
  for (const [line, want] of [
    ['forceload add 0 0', /./], ['setblock 1 -50 1 gold_block', /Changed/], ['setblock 2 -50 1 chest', /Changed/],
    ['data merge block 2 -50 1 {Items:[{Slot:3b,id:"minecraft:diamond",count:7}]}', /Modified/],
    ['time set 5000', /5000/], ['weather thunder', /./], ['gamerule keep_inventory true', /true/],
    ['scoreboard objectives add kills dummy', /kills/], ['scoreboard players set Rita kills 42', /42/],
    ['data merge storage my:box {a:5}', /./], ['bossbar add my:bar "Bar"', /./], ['setworldspawn 4 -60 4', /4, -60, 4/],
  ]) assert.match(await s.say(line), want, line)
}
const unchanged = async s => {
  await is(s, 1, -50, 1, 'gold_block')
  assert.match(await s.say('data get block 2 -50 1 Items'), /Slot: 3b.*diamond|diamond.*Slot: 3b/)
  assert.match(await s.say('gamerule keep_inventory'), /true/)
  assert.match(await s.say('scoreboard players get Rita kills'), /42/)
  assert.match(await s.say('data get storage my:box a'), /5/)
  assert.match(await s.say('bossbar list'), /Bar/)
  const day = Number(/(\d+)/.exec(await s.say('time query day'))?.[1] ?? /(\d+)/.exec(await s.say('time query daytime'))[1])
  assert.ok(day >= 5000 && day < 7000, 'the time is ' + day)
}
const player = async (s, name) => { const b = await join(s.port, name); assert.equal(b.state, 'play', reason(b)); await until_(() => b.packets.some(p => p.name === 'player_position'), 9000, 'a place'); return b }
/** Whether the server has the player at this place. */
const stands = async (s, name, x, z) => {
  const at = /\[(-?[\d.]+)d, (-?[\d.]+)d, (-?[\d.]+)d\]/.exec(await s.say(`data get entity ${name} Pos`))
  if (at) { assert.ok(Math.abs(at[1] - x) < 1 && Math.abs(at[3] - z) < 1, `${name} is at ${at[0]}`); return }
  await is(s, 0, -61, 0, 'grass_block')
}

const tests = {
  async a_stop_keeps_everything () {
    const s = await open('save-stop'); await change(s)
    const b = await player(s, 'Rita')
    assert.match(await s.say('give Rita diamond 3'), /Gave 3/); await s.say('tp Rita 40.5 -60 24.5'); await s.say('gamemode creative Rita')
    await sleep(200); b.close?.(); await until_(() => /left the game/.test(s.log), 3000)
    assert.equal((await s.stop()).code, 0); assert.match(s.log, /Saving players[\s\S]*Saving worlds/)
    const t = await again(s); await unchanged(t)
    const c = await player(t, 'Rita'); const login = t.log.match(/Rita.* logged in with entity id \d+ at \(([-\d.]+), ([-\d.]+), ([-\d.]+)\)/)
    assert.deepEqual(login.slice(1).map(Number), [40.5, -60, 24.5])
    assert.match(await t.say('clear Rita diamond 0'), /3/); c.close?.()
    assert.equal((await t.stop('console')).code, 0)
  },

  async a_kill_after_save_all_flush_loses_nothing () {
    const s = await open('save-kill'); await change(s)
    assert.match(await s.say('save-all flush'), /Saved the game/)
    await s.stop('SIGKILL')
    const t = await again(s); await unchanged(t); assert.equal((await t.stop()).code, 0)
  },

  async kills_at_any_moment_leave_a_whole_world () {
    let s = await open('save-kills', { props: { 'level-seed': '7' } })
    await s.say('forceload add 0 0 40 40')
    for (let round = 0; round < 5; round++) {
      // Rows of blocks while chunks are being written; then dead in the middle of it.
      for (let i = 0; i < 40; i++) { await until_(async () => /Successfully/.test(await s.say(`fill 0 ${-50 + round} ${i} 40 ${-50 + round} ${i} gold_block`)), 9000, 'the chunks'); if (i === 20) await s.say('save-all flush'); else if (i % 7 === 0) await s.say('save-all') }
      await sleep(37 * round)
      await s.stop('SIGKILL')
      s = await again(s)
      assert.ok(!/ERROR|damaged|corrupt/i.test(s.log), s.log)
      for (let i = 0; i <= 20; i += 5) await is(s, 5, -50 + round, i, 'gold_block')
      for (let r = 0; r < round; r++) await is(s, 39, -50 + r, 20, 'gold_block')
    }
    assert.equal((await s.stop()).code, 0)
  },

  async terrain_comes_back () {
    const s = await open('save-terrain', { props: { 'level-type': 'minecraft:normal', 'level-seed': '12345', 'view-distance': '4' } })
    const b = await player(s, 'Tom'); await until_(() => b.packets.filter(p => p.name === 'level_chunk_with_light').length > 40, 20000, 'chunks')
    await s.say('forceload add 0 0'); await until_(async () => /Changed/.test(await s.say('setblock 0 200 0 gold_block')), 9000, 'the chunk'); b.close?.(); await sleep(100)
    assert.equal((await s.stop()).code, 0)
    const r = path.join(s.dir, 'world'); assert.ok(fs.existsSync(path.join(r, 'level.dat')))
    const t = await open('save-terrain', { keep: true })
    const c = await player(t, 'Tom'); await until_(() => c.packets.filter(p => p.name === 'level_chunk_with_light').length > 40, 9000, 'chunks')
    await is(t, 0, 200, 0, 'gold_block')
    assert.ok(!/ERROR/.test(t.log), t.log); assert.equal((await t.stop()).code, 0)
  },

  async the_compact_format_too () {
    const s = await open('save-compact', { props: { 'chunk-format': 'compact' } }); await change(s)
    assert.equal((await s.stop()).code, 0)
    const files = fs.readdirSync(path.join(s.dir, 'world'), { recursive: true })
    assert.ok(files.some(f => f.endsWith('.mcs')) && !files.some(f => /region.*\.mca$/.test(f) && !/entities|poi/.test(f)), files.join(' '))
    const t = await again(s); await unchanged(t); assert.equal((await t.stop()).code, 0)
    // In the other format it is refused and left alone.
    const p = path.join(s.dir, 'server.properties'); fs.writeFileSync(p, fs.readFileSync(p, 'utf8').replace(/chunk-format=compact/, 'chunk-format=vanilla'))
    await assert.rejects(again(s), /compact format/)
    // Converted, vanilla's format holds the same world; the source stays as it is.
    fs.writeFileSync(p, fs.readFileSync(p, 'utf8') + 'chunk-format=compact\n')
    const run = (...args) => execFileSync(process.env.BMC_BIN || path.join(ROOT, 'build/bmc'), args, { cwd: s.dir, encoding: 'utf8', env: { ...process.env, BMC_DATA: path.join(ROOT, 'build/bmc.dat') } })
    assert.match(run('convert', 'vanilla', 'world2'), /Converted \d+ chunks/)
    fs.writeFileSync(p, fs.readFileSync(p, 'utf8').replace(/chunk-format=.*\n/g, '') + 'level-name=world2\n')
    const u = await again(s); await unchanged(u); assert.equal((await u.stop()).code, 0)
  },

  async entities_live_on_and_none_twice () {
    const s = await open('save-mobs')
    const count = async (t, what) => { const m = /count: (\d+)/i.exec(await t.say(`execute if entity ${what}`)); return m ? Number(m[1]) : 0 }
    await s.say('forceload add 0 0 40 0'); await s.say('gamerule spawn_mobs false')
    const summon = async (kind, x, tag, more = '') => assert.match(await s.say(`summon ${kind} ${x} -60 4.5 {Tags:["${tag}"]${more}}`), /Summoned/)
    await summon('cow', 4.5, 'cow', ',NoAI:1b'); await summon('item', 5.5, 'item', ',Item:{id:"minecraft:diamond",count:3},PickupDelay:32767')
    await summon('skeleton_horse', 9.5, 'horse', ',NoAI:1b,Passengers:[{id:"minecraft:skeleton",Tags:["rider"],NoAI:1b}]')
    await summon('minecart', 12.5, 'cart'); await summon('armor_stand', 13.5, 'stand'); await summon('experience_orb', 14.5, 'orb', ',Value:7s')
    const tags = ['cow', 'item', 'horse', 'rider', 'cart', 'stand', 'orb']
    const all = async t => { for (const tag of tags) assert.equal(await count(t, `@e[tag=${tag}]`), 1, tag) }
    await all(s); await s.say('save-all flush')
    // Over the border of its chunk, and killed after the next save.
    await s.say('tp @e[tag=cow] 36.5 -60 4.5'); await s.say('save-all flush'); await s.stop('SIGKILL')
    let t = await again(s); await until_(async () => await count(t, '@e[tag=cow]') > 0, 5000, 'the cow'); await sleep(300); await all(t)
    assert.match(await t.say('execute if entity @e[tag=cow,x=36,y=-61,z=4,dx=1,dy=3,dz=1]'), /passed/)
    // Away with their chunks, and back.
    await t.say('forceload remove all'); await until_(async () => await count(t, '@e[tag=cow]') === 0, 9000, 'the chunks to go')
    await t.say('forceload add 0 0 40 0'); await until_(async () => await count(t, '@e[tag=cow]') > 0, 5000, 'the cow again'); await sleep(300); await all(t)
    await t.say('kill @e[tag=stand]'); assert.equal((await t.stop()).code, 0)
    t = await again(t); await until_(async () => await count(t, '@e[tag=cow]') > 0, 5000, 'the cow'); await sleep(300)
    assert.equal(await count(t, '@e[tag=stand]'), 0); tags.splice(tags.indexOf('stand'), 1); await all(t); assert.equal((await t.stop()).code, 0)
  },

  async an_unfinished_conversion_is_refused () {
    const s = await open('save-marker'); assert.equal((await s.stop()).code, 0)
    const mark = path.join(s.dir, 'world', 'mcstore-converting'); fs.writeFileSync(mark, '')
    await assert.rejects(again(s), /unfinished result of a conversion/)
    fs.rmSync(mark); const t = await again(s); assert.equal((await t.stop()).code, 0)
  },

  async two_servers_never_share_a_world () {
    const s = await open('save-lock'); await assert.rejects(open('save-lock', { keep: true, props: {} }), /did not start/)
    assert.equal(s.code, undefined); assert.equal((await s.stop()).code, 0)
  },

  async save_off_keeps_the_disk_still () {
    const s = await open('save-off'); await s.say('forceload add 0 0')
    assert.match(await s.say('save-off'), /disabled/i); assert.match(await s.say('save-off'), /already/)
    await s.say('setblock 1 -50 1 gold_block'); await s.say('forceload remove all'); await sleep(1500); await s.say('forceload add 0 0'); await sleep(300)
    await is(s, 1, -50, 1, 'gold_block')
    assert.match(await s.say('save-on'), /enabled/i); await s.say('save-all flush'); await s.stop('SIGKILL')
    const t = await again(s); await t.say('forceload add 0 0'); await sleep(300); await is(t, 1, -50, 1, 'gold_block'); assert.equal((await t.stop()).code, 0)
  }
}
await runTests(tests, { limit: 60000 })
