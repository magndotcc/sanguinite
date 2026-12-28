// The world's folder: what a restart, a kill and a full stop leave of it, and which folders are refused.
import assert from 'assert/strict'
import { execFile, execFileSync } from 'child_process'
import crypto from 'crypto'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { fileURLToPath } from 'url'
import { promisify } from 'util'
import * as P from '../../../tools/bot/lib/packets.mjs'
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
  // The line about RCON, which `start` takes for the end of the start, comes before the world is opened, so a refused world is known only later.
  for (const t0 = Date.now(); !s.log.includes('Listening on'); await sleep(2)) if (s.code !== undefined || Date.now() - t0 > 10000) throw new Error('server did not start: ' + s.log)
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

/** The id an offline server gives a name. */
function offlineId (name) {
  const h = crypto.createHash('md5').update('OfflinePlayer:' + name).digest(); h[6] = h[6] & 15 | 48; h[8] = h[8] & 63 | 128
  return h.toString('hex').replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, '$1-$2-$3-$4-$5')
}
/** Who of an admin (3), a game master (2) and a guest is warned when everything is saved, and how often the log says it. */
async function warned (name) {
  const ops = [['Ada', 3], ['Gus', 2]].map(([name, level]) => ({ uuid: offlineId(name), name, level, bypassesPlayerLimit: false }))
  const s = await open(name, { files: { 'ops.json': JSON.stringify(ops) } })
  const all = []; for (const n of ['Ada', 'Gus', 'Zoe']) all.push(await player(s, n))
  const count = () => all.map(b => b.packets.filter(p => p.state === 'play' && p.name === 'low_disk_space_warning').length).join(' ')
  const before = count()
  await s.say('save-all'); await sleep(700); const one = count()
  await s.say('save-all flush'); await sleep(700); const two = count()
  const said = s.log.match(/WARN\]: Low disk space! Might not be able to save the world\./g)?.length ?? 0
  await s.stop()
  return [before, one, two, said]
}

const tests = {
  async the_dead_who_come_back_hear_of_it () {
    const s = await new Server('dead-again').start(); const lives = b => b.packets.filter(p => p.name === 'set_health').map(p => Buffer.from(p.payload).readFloatBE(0))
    const a = await join(s.port, 'Anna', { tweak: b => { b.record = true } }); assert.equal(a.state, 'play', reason(a))
    // "Killed Anna" is said of somebody whose client has not loaded yet, too, whom nothing can hurt (`isInvulnerableTo`): under load they lived on.
    for (let n = 0; n < 40 && lives(a).at(-1) !== 0; n++) { s.type('kill Anna'); await sleep(250) }
    assert.equal(lives(a).at(-1), 0, 'Anna is dead'); await sleep(1500)
    a.close(); assert.equal((await s.stop()).code, 0); await s.start({ keep: true })
    const b = await join(s.port, 'Anna', { tweak: b => { b.record = true } }); const health = () => lives(b); await until_(() => health().length, 5000, 'health'); await sleep(300)
    assert.deepEqual(health(), [0]); b.close(); assert.equal((await s.stop()).code, 0)
  },

  async a_whole_world_brought_to_this_version () {
    // 5140: older ones had other keys, so that ours would not be real with a lower number.
    const FROM = 5140, NOW = 5141, KEY = Buffer.from('\x03\x00\x0bDataVersion', 'latin1'); const s = new Server('force-upgrade'); const props = { 'level-type': 'minecraft:normal', 'level-seed': '5' }
    const base = path.join(s.dir, 'world/dimensions/minecraft'); const files = () => fs.readdirSync(base, { recursive: true }).filter(f => /(region|entities|poi)\/r\..*\.mca$/.test(f) && fs.statSync(path.join(base, f)).size > 8192).sort()
    /** Every chunk in the files: its file and place, version and whether height maps are saved; `to` writes another version into it. */
    const chunks = to => files().flatMap(f => {
      const file = path.join(base, f), b = fs.readFileSync(file), all = []
      for (let i = 0; i < 1024; i++) {
        const at = (b.readUInt32BE(4 * i) >>> 8) * 4096; if (!at) continue
        const room = b[4 * i + 3] * 4096, n = b.readUInt32BE(at); assert.equal(b[at + 4], 2, 'zlib'); const nbt = zlib.inflateSync(b.subarray(at + 5, at + 4 + n)); const v = nbt.indexOf(KEY) + KEY.length; assert.ok(v >= KEY.length, f)
        all.push(`${f} ${i} ${nbt.readInt32BE(v)}${nbt.includes('Heightmaps') ? ' maps' : ''}`)
        if (to) { nbt.writeInt32BE(to, v); const packed = zlib.deflateSync(nbt, { level: 9 }); assert.ok(packed.length + 5 <= room, 'it does not fit'); b.writeUInt32BE(packed.length + 1, at); packed.copy(b, at + 5) }
      }
      if (to) fs.writeFileSync(file, b); return all
    })
    const says = async (line, re) => { const at = s.log.length; s.type(line); await until_(() => re.test(s.log.slice(at)), 5000, `${re} for ${line} in ${s.log.slice(at)}`) }
    const there = async () => {
      const b = await join(s.port, 'Anna'); assert.equal(b.state, 'play', reason(b)); await until_(() => b.chunks.length > 20, 10000, 'chunks')
      await says('execute at Anna if block ~ ~5 ~ minecraft:gold_block run say gold', /gold$/m); await says('execute if entity @e[tag=kept] run say stand', /stand$/m); b.close(); assert.equal((await s.stop()).code, 0)
    }
    await s.start({ props }); const a = await join(s.port, 'Anna'); await until_(() => a.chunks.length > 100, 20000, 'chunks')
    await says('execute at Anna run setblock ~ ~5 ~ minecraft:gold_block', /Changed the block/); await says('execute at Anna run summon minecraft:armor_stand ~ ~ ~ {Tags:["kept"]}', /Summoned/); a.close(); assert.equal((await s.stop()).code, 0)
    const places = l => l.map(x => x.split(' ').slice(0, 2).join(' ')); const first = chunks(FROM); assert.ok(first.length > 100 && first.every(x => x.includes(' ' + NOW)), first[0]); assert.ok(chunks().every(x => x.includes(' ' + FROM)))
    // Without the option old chunks stay as they are until they are needed.
    await s.start({ keep: true }); assert.equal((await s.stop()).code, 0); assert.ok(chunks().some(x => x.includes(' ' + FROM)))
    const told = [/Forcing world upgrade!/, /Upgrading entities/, /Upgrading POIs/, /Upgrading blocks/, /World optimization finished after \d+ seconds/, /\d+ chunks were written anew, \d+ left as they were, 0 failed/]
    const inOrder = () => { let at = 0; for (const re of told) { const m = re.exec(s.log.slice(at)); assert.ok(m, `${re} in ${s.log}`); at += m.index } }
    await s.start({ keep: true, args: ['--forceUpgrade'] }); inOrder(); assert.equal((await s.stop()).code, 0)
    const after = chunks(); assert.deepEqual(places(after), places(first)); assert.ok(after.every(x => x.includes(' ' + NOW))); assert.ok(after.some(x => x.endsWith(' maps')))
    await s.start({ keep: true, args: ['--forceUpgrade'] }); assert.match(s.log, / 0 chunks were written anew/); await there()
    // Region files made anew, without height maps and light: they are smaller, nothing is lost and nothing left lying about.
    const size = () => files().filter(f => f.includes('region/')).reduce((n, f) => n + fs.statSync(path.join(base, f)).size, 0); const big = size()
    await s.start({ keep: true, args: ['--recreateRegionFiles', '--eraseCache'] }); inOrder(); assert.equal((await s.stop()).code, 0)
    const bare = chunks(); assert.ok(bare.length >= after.length); assert.ok(bare.filter(x => x.endsWith(' maps')).length < 60, 'height maps'); assert.ok(size() < big, `${size()} of ${big} bytes`); assert.ok(!fs.readdirSync(base, { recursive: true }).some(f => /new_/.test(f)))
    await s.start({ keep: true }); await there()
    // A signal ends it in order, and the next start goes on.
    chunks(FROM); s.start({ keep: true, args: ['--forceUpgrade'] }).catch(() => {}); await until_(() => /Forcing/.test(s.log), 10000, 'the start'); assert.equal((await s.stop()).code, 0); assert.doesNotMatch(s.log, /blood trap/)
    await s.start({ keep: true, args: ['--forceUpgrade'] }); await there()
  },

  async a_stop_keeps_everything () {
    const s = await open('save-stop'); await change(s)
    const b = await player(s, 'Rita')
    assert.match(await s.say('give Rita diamond 3'), /Gave 3/); await s.say('tp Rita 40.5 -60 24.5'); await s.say('gamemode creative Rita')
    await sleep(200); b.close?.(); await until_(() => /left the game/.test(s.log), 3000)
    assert.equal((await s.stop()).code, 0); assert.match(s.log, /Saving players[\s\S]*Saving worlds/)
    const t = await again(s); await unchanged(t)
    const c = await player(t, 'Rita'); await until_(() => /Rita.* logged in with entity id/.test(t.log), 3000, 'the line about her login'); const login = t.log.match(/Rita.* logged in with entity id \d+ at \(([-\d.]+), ([-\d.]+), ([-\d.]+)\)/)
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

  async nobody_takes_the_place_of_a_saved_mob () {
    // New mobs of another start of the server must have other UUIDs: of two with the same one only the first stays.
    let s = await open('save-uuids'); await s.say('gamerule spawn_mobs false')
    const ids = async (t, tag) => {
      const all = []
      for (let i = 0; i < 12; i++) all.push(/\[I; [-\d, ]+\]/.exec(await t.say(`data get entity @e[tag=${tag}${i},limit=1] UUID`))?.[0])
      return all
    }
    const herd = async (t, tag, x) => { for (let i = 0; i < 12; i++) assert.match(await t.say(`summon cow ${x + i}.5 -60 4.5 {Tags:["${tag}${i}"],NoAI:1b}`), /Summoned/) }
    await s.say('forceload add 200 0 216 0'); await until_(async () => /passed/.test(await s.say('execute if loaded 212 0 4')), 9000, 'the chunk'); await sleep(200)
    await herd(s, 'old', 200); const old = await ids(s, 'old'); assert.equal(new Set(old).size, 12)
    await s.say('forceload remove all'); assert.equal((await s.stop()).code, 0)
    for (let round = 1; round < 3; round++) {
      s = await again(s); await s.say('forceload add 0 0 16 0'); await until_(async () => /passed/.test(await s.say('execute if loaded 12 0 4')), 9000, 'the chunk'); await sleep(200)
      await herd(s, 'new' + round + '_', 0)
      await s.say('forceload add 200 0 216 0'); await until_(async () => await ids(s, 'old').then(l => l.some(Boolean)), 9000, 'the old herd'); await sleep(300)
      assert.deepEqual(await ids(s, 'old'), old); const fresh = await ids(s, 'new' + round + '_')
      assert.equal(new Set([...fresh, ...old]).size, 24)
      await s.say('forceload remove all'); assert.equal((await s.stop()).code, 0)
    }
  },
  async a_chunk_that_cannot_be_read_leaves_a_report () {
    const s = await open('save-report'); await s.say('forceload add 0 0'); await s.say('setblock 1 -50 1 gold_block')
    assert.equal((await s.stop()).code, 0)
    assert.ok(!fs.existsSync(path.join(s.dir, 'debug')), 'there is a report though nothing happened')
    // The chunk's bytes are made nonsense, its length and its place stay.
    const file = path.join(s.dir, 'world/dimensions/minecraft/overworld/region/r.0.0.mca'), bytes = fs.readFileSync(file)
    const at = (bytes.readUInt32BE(0) >> 8) * 4096
    assert.ok(at >= 8192, 'chunk 0 0 is not saved')
    bytes.fill(0x55, at + 5, at + 5 + 64); fs.writeFileSync(file, bytes)
    const t = await again(s)
    await t.say('forceload add 0 0')
    const reports = () => fs.existsSync(path.join(s.dir, 'debug')) ? fs.readdirSync(path.join(s.dir, 'debug')) : []
    await until_(() => reports().length > 0, 9000, 'the report')
    await until_(() => /Saved details to debug\/chunk-world-/.test(t.log), 3000, 'the line about it')
    assert.match(reports()[0], /^chunk-world-\d{4}-\d\d-\d\d_\d\d\.\d\d\.\d\d-server\.txt$/)
    const text = fs.readFileSync(path.join(s.dir, 'debug', reports()[0]), 'utf8')
    for (const part of ['---- Minecraft Chunk IO Error Report ----', 'Description: Chunk load failure', 'Level: world', 'Dimension: minecraft:overworld', 'Storage: chunk', 'Position: [0, 0]']) assert.ok(text.includes(part), part + ' is not in ' + text)
    assert.equal((await t.stop()).code, 0)
  },
  async a_mob_sent_where_nothing_is_loaded_is_kept () {
    for (const [name, props] of [['save-strays', {}], ['save-strays-new', { 'level-type': 'minecraft:normal', 'level-seed': '12345' }], ['save-strays-compact', { 'chunk-format': 'compact' }]]) {
      let s = await open(name, { props }); await s.say('gamerule spawn_mobs false')
      const there = async (t, tag) => /passed/.test(await t.say(`execute if entity @e[tag=${tag}]`))
      const loaded = (t, x) => until_(async () => /passed/.test(await t.say(`execute if loaded ${x} 0 4`)), 20000, 'the chunk at ' + x)
      // One is far away already; the others are sent there and where no chunk ever was.
      await s.say('forceload add 0 0'); await s.say('forceload add 1000 0'); await loaded(s, 4); await loaded(s, 1004)
      const summon = async (tag, x) => assert.match(await s.say(`summon pig ${x}.5 150 4.5 {Tags:["${tag}"],NoAI:1b,NoGravity:1b}`), /Summoned/)
      await summon('first', 1004); await summon('second', 4); await summon('third', 5); await s.say('save-all flush')
      await s.say('forceload remove 1000 0'); await until_(async () => !await there(s, 'first'), 9000, 'the far chunk to go')
      assert.match(await s.say('tp @e[tag=second] 1006.5 150 4.5'), /Teleported/); assert.match(await s.say('tp @e[tag=third] 3000.5 150 4.5'), /Teleported/)
      await s.say('save-all flush'); await s.stop('SIGKILL')
      for (let round = 0; round < 2; round++) {
        s = await again(s); await loaded(s, 4); await sleep(300)
        for (const tag of ['first', 'second', 'third']) assert.ok(!await there(s, tag), tag + ' is at home')
        await s.say('forceload add 1000 0'); await s.say('forceload add 3000 0'); await loaded(s, 1004); await loaded(s, 3000)
        for (const tag of ['first', 'second', 'third']) await until_(() => there(s, tag), 5000, `${tag} in ${name}, round ${round}`)
        await s.say('forceload remove 1000 0'); await s.say('forceload remove 3000 0'); assert.equal((await s.stop()).code, 0)
      }
    }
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

  async an_ender_chest_is_saved_with_its_player () {
    for (const [name, end] of [['save-ender', 'stop'], ['save-ender-kill', 'kill']]) {
      const s = await open(name, { props: { gamemode: 'creative' } })
      const b = await player(s, 'Rita')
      await s.say('forceload add 0 0'); await s.say('tp Rita 8.5 -60 8.5'); await s.say('setblock 8 -60 10 ender_chest'); await s.say('clear Rita')
      await s.say('give Rita diamond 7'); await s.say('give Rita emerald 9'); await sleep(300)
      const click = (slot, how) => { b.send('play', 'container_click', P.containerClick(menu.payload[0], 0, slot, 0, how)); b.send('play', 'client_tick_end') }
      const mark = b.mark()
      b.send('play', 'use_item_on', P.useItemOn(0, { x: 8, y: -60, z: 10 }, 1, 0.5, 0.5, 0.5, false, false, b.nextSequence()))
      const menu = await b.waitFor(p => p.name === 'open_screen', 3000, mark)
      // The diamonds go from the hotbar into its first free cell, the emeralds are carried to the sixth.
      click(54, 1); click(55, 0); click(5, 0)
      await until_(async () => /diamond[^]*emerald|emerald[^]*diamond/.test(await s.say('data get entity Rita EnderItems')), 3000, 'both in the ender chest')
      const items = await s.say('data get entity Rita EnderItems'); assert.match(items, /Slot: 0b/); assert.match(items, /Slot: 5b/)
      if (end === 'stop') assert.equal((await s.stop()).code, 0); else { await s.say('save-all flush'); await s.stop('SIGKILL') }
      const t = await again(s); const c = await player(t, 'Rita')
      assert.equal(await t.say('data get entity Rita EnderItems'), items)
      assert.doesNotMatch(await t.say('data get entity Rita Inventory'), /diamond|emerald/)
      const from = c.mark()
      c.send('play', 'use_item_on', P.useItemOn(0, { x: 8, y: -60, z: 10 }, 1, 0.5, 0.5, 0.5, false, false, c.nextSequence()))
      const seen = (await c.waitFor(p => p.name === 'container_set_content' && p.decoded?.containerId > 0, 3000, from)).decoded.slots
      assert.deepEqual([seen[0].count, seen[5].count, seen.filter(x => x.count > 0).length], [7, 9, 2])
      assert.equal((await t.stop()).code, 0)
    }
  },

  async admins_are_told_of_a_full_disk () {
    // With room there's nothing to say. A disk of 60 MB has never enough: a memory disk in a namespace of its own.
    assert.deepEqual(await warned('save-room'), ['0 0 0', '0 0 0', '0 0 0', 0])
    const dir = path.join(path.dirname(new Server('save-full').dir), 'save-full-disk'); fs.mkdirSync(dir, { recursive: true })
    const { stdout } = await promisify(execFile)('unshare', ['-rm', 'sh', '-c', 'mount -t tmpfs -o size=60m none "$0" && BMC_SCRATCH="$0" BMC_WARNED=1 exec node "$1"', dir, fileURLToPath(import.meta.url)])
    assert.deepEqual(JSON.parse(stdout), ['0 0 0', '1 0 0', '2 0 0', 2])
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
if (process.env.BMC_WARNED) { console.log(JSON.stringify(await warned('save-full'))); process.exit(0) }
// Rewriting a whole world keeps the disk so busy that the others beside it wait too long for their answers.
await runTests(tests, { limit: 60000, alone: ['a_whole_world_brought_to_this_version'] })
