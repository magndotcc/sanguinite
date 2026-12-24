#!/usr/bin/env node
// Texts nested as deep as commands, packets and files can carry them, on a real server: node pkg/bmc/testing/deep.mjs [test ...]
// The server refuses them or takes them, and goes on; what it took is the same after a restart. Prints how much of its
// stack each thread has used.
import assert from 'assert/strict'
import fs from 'fs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import * as ids from '../../../tools/bot/play/ids.mjs'
import { sleep } from './server.mjs'
import { runTests, until_ } from './client.mjs'
import { open, enter } from './field.mjs'

const DEPTHS = [16, 100, 160, 200, 240, 250, 254, 255, 256, 280, 320, 400, 600]
/** Vanilla would lose the chunk with the texts from 253 on, which nest deeper than 512 with the levels around them; our files hold 1100
 *  (mcnbt.FILE_MAX_DEPTH), which is more than a command can say. */
const LASTING = [16, 100, 160, 200, 240, 252, 253, 320, 400]
/** What /data copies nests no deeper than 512. */
const COPIED = 240
/** A text whose hover text has a hover text, `n` times. */
const text = n => '{text:"x",hover_event:{action:"show_text",value:'.repeat(n) + '{text:"end"}' + '}}'.repeat(n)

const str = s => { const b = Buffer.from(s), h = Buffer.alloc(2); h.writeUInt16BE(b.length); return Buffer.concat([h, b]) }
const field = (kind, name) => Buffer.concat([Buffer.from([kind]), str(name)])
/** The path of the innermost text, which is kept as a string: it is plain. */
const innermost = n => '.hover_event.value'.repeat(n)
/** The same as a client sends it: a compound without a name. */
function wire (n) {
  const level = Buffer.concat([field(8, 'text'), str('x'), field(10, 'hover_event'), field(8, 'action'), str('show_text'), field(10, 'value')])
  return Buffer.concat([Buffer.from([10]), ...Array(n).fill(level), field(8, 'text'), str('end'), Buffer.from([0]), Buffer.alloc(2 * n)])
}
/** ServerboundChatCommandPacket takes 32767 characters; only the chat's own window stops at 256. */
const long = line => { const w = new Writer(); w.string(line, 32767); return w }
const varint = v => { const out = []; do { out.push(v > 127 ? v & 127 | 128 : v); v >>>= 7 } while (v); return Buffer.from(out) }
/** A stone with such a name for creative mode, where each component comes with its length. */
function named (n) {
  const name = wire(n)
  return Buffer.concat([varint(1), varint(ids.items.indexOf('stone')), varint(1), varint(0), varint(ids.component('custom_name')), varint(name.length), name])
}

/** Memory in use, in KB, of every thread's stack: the regions of about 8 or 64 MB, and the first thread's. */
function stacks (s) {
  const out = []; let size = 0, name = '', guard = ''
  for (const line of fs.readFileSync(`/proc/${s.pid}/smaps`, 'utf8').split('\n')) {
    const head = /^([0-9a-f]+)-([0-9a-f]+) (\S+) \S+ \S+ \d+\s*(.*)$/.exec(line)
    if (head) { const own = guard === head[1]; guard = head[3].startsWith('---') ? head[2] : ''; size = (parseInt(head[2], 16) - parseInt(head[1], 16)) / 1024; name = head[3] !== 'rw-p' ? 'no' : head[4] || (own ? '' : 'no') }
    const rss = /^Rss:\s+(\d+)/.exec(line)
    if (rss && (name === '[stack]' || name === '' && (Math.abs(size - 65536) < 8 || Math.abs(size - 8192) < 8))) out.push([name || Math.round(size / 1024) + ' MB', Number(rss[1])])
  }
  return out.sort((a, b) => b[1] - a[1])
}
const report = (s, when) => { const l = stacks(s); console.log(`${when}: ${l.length} stacks, KB used: ${l.slice(0, 8).map(([n, k]) => `${n} ${k}`).join(', ')}; all memory ${s.rssKb()} KB`) }
const alive = async (s, what) => { try { assert.match(await s.say('list'), /players? online/i) } catch (e) { throw new Error(`gone after ${what}: code ${s.code} ${s.signal}, ${s.log.slice(-400)}`) } }
async function stop (s) { const r = await s.stop(); assert.equal(r.code, 0, 'the stop: ' + s.log.slice(-400)) }
/** On the console a line may have any length. */
const type = async (s, line) => { s.type(line); await alive(s, line.slice(0, 60)) }

/** No chunk or player was set aside as damaged, and nothing was cut. */
function nothing_lost (s) {
  const aside = fs.readdirSync(s.dir + '/world', { recursive: true }).filter(f => /damaged|corrupted/.test(f))
  assert.deepEqual(aside, []); assert.ok(!/was not saved|Failed to load/.test(s.log), 'nothing was lost')
}
const tests = {
  async by_command () {
    const s = await open('deep-command'), p = await enter(s, 'Deep')
    await s.all([['op Deep', /./]])
    const got = { console: [], player: [] }
    for (const n of DEPTHS) {
      for (const by of ['console', 'player']) {
        await s.say('clear Deep')
        const run = async line => by === 'console' ? type(s, line) : (p.send('play', 'chat_command', long(line)), await sleep(60), await alive(s, `${by}: ${n} levels`))
        await run('tellraw @a ' + text(n))
        await run(`give Deep stone[custom_name=${text(n)}]`)
        if (await s.has('Deep', 'stone')) got[by].push(n)
      }
    }
    console.log(`taken from the console: ${got.console}; from a player: ${got.player}`)
    assert.ok(got.console.includes(200) && got.player.includes(200), 'depths vanilla takes')
    assert.ok(!p.closed); report(s, 'after commands'); await stop(s)
  },

  async by_packet () {
    const s = await open('deep-packet')
    const got = []
    for (const n of [...DEPTHS, 2000, 20000]) {
      const p = await enter(s, 'Deep' + n)
      await s.say(`gamemode creative Deep${n}`); await until_(async () => /1/.test(await s.say(`execute if entity @a[name=Deep${n},gamemode=creative]`)), 3000)
      p.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36, named(n)))
      await sleep(100); await alive(s, `a packet with ${n} levels`)
      if (!p.closed && await s.has('Deep' + n, 'stone')) got.push(n)
      await p.leave(); await alive(s, `leaving with ${n} levels`)
    }
    console.log(`taken from packets: ${got}`); assert.ok(got.includes(200))
    report(s, 'after packets'); await stop(s)
  },

  async over_a_restart (format, folder = 'deep-saved') {
    let s = await open(folder, format)
    await s.all([['forceload add 0 0 15 15', /./]])
    const taken = []
    for (const [i, n] of LASTING.entries()) {
      await type(s, `setblock ${i} -60 2 chest{Items:[{Slot:0b,id:"minecraft:stone",count:1,components:{"minecraft:custom_name":${text(n)}}}]}`)
      await type(s, `setblock ${i} -60 6 oak_sign{front_text:{messages:[${text(n)},"","",""]}}`)
      const has = async (z, path) => /passed/i.test(await s.say(`execute if data block ${i} -60 ${z} ${path}`))
      const [chest, sign] = [await has(2, 'Items[0].components."minecraft:custom_name".hover_event'), await has(6, 'front_text.messages[0].hover_event')]
      if (chest && n <= COPIED) await s.say(`data modify storage deep:t chest${n} set from block ${i} -60 2 Items[0]`)
      if (sign && n <= COPIED) await s.say(`data modify storage deep:t sign${n} set from block ${i} -60 6 front_text`)
      await alive(s, `copying ${n} levels`)
      taken.push({ i, n, chest, sign })
    }
    console.log(`in chests: ${taken.filter(t => t.chest).map(t => t.n)}; on signs: ${taken.filter(t => t.sign).map(t => t.n)}`)
    assert.ok(taken.every(t => t.chest && t.sign), 'every text is taken')
    report(s, 'before the restart'); await stop(s)
    s = await open(folder, format, true)
    const p = await enter(s, 'Reader')
    await s.say('tp Reader 4.5 -60 4.5'); await sleep(300)
    for (const { i, n, chest, sign } of taken) {
      if (process.env.DEEP_SHOW && n === 16) for (const q of [`data get block ${i} -60 2 Items[0]`, `data get storage deep:t chest${n}`, `data get block ${i} -60 6 front_text`, `data get storage deep:t sign${n}`]) console.log(q, '=>', (await s.say(q)).slice(0, 260), '...', (await s.say(q)).slice(-150))
      // A copy that changes nothing is of the same.
      if (n <= COPIED) assert.match(await s.say(`data modify storage deep:t chest${n} set from block ${i} -60 2 Items[0]`), /nothing changed/i, `the chest with ${n}`)
      if (n <= COPIED) assert.match(await s.say(`data modify storage deep:t sign${n} set from block ${i} -60 6 front_text`), /nothing changed/i, `the sign with ${n}`)
      for (const [z, path] of [[2, 'Items[0].components."minecraft:custom_name"'], [6, 'front_text.messages[0]']]) {
        await s.say('data modify storage deep:t end set value 0')
        await type(s, `execute if data block ${i} -60 ${z} ${path}${innermost(n)} run data modify storage deep:t end set value 1`)
        // The console and RCON are two ways in: the answer may take a tick.
        await until_(async () => /: 1$/m.test(await s.say('data get storage deep:t end')), 3000, `the innermost of ${n} texts at ${i} ${z}`)
      }
      if (n <= 252) { await p.open({ x: i, y: -60, z: 2 }, 'generic_9x3'); await until_(() => p.slot(0)?.name === 'stone', 3000, `the stone with ${n} levels`); await p.shut() }
    }
    await alive(s, 'reading'); assert.ok(!p.closed); nothing_lost(s) // The bot reads NBT no deeper than 512, as clients do: the deeper signs did not throw it out.
    report(s, 'after the restart'); await stop(s)
  },

  /** `/data` joins data, but what comes out may not nest deeper than 512: NbtPathArgument.isTooDeep. */
  async joined () {
    let s = await open('deep-joined')
    await s.all([['forceload add 0 0 15 15', /./], ['data modify storage deep:safe a set value 7', /./], ['setblock 0 -60 2 chest', /Changed/]])
    await type(s, `data modify storage deep:joined v set value ${text(200)}`)
    const has = async what => /passed/i.test(await s.say('execute if data ' + what))
    assert.ok(await has('storage deep:joined v.hover_event'))
    const end = 'v' + '.hover_event.value'.repeat(200)
    await type(s, `data modify storage deep:joined ${end} set value ${text(200)}`)
    await until_(() => /too deeply nested/.test(s.log), 3000, 'the refusal')
    await type(s, `data modify storage deep:joined ${end} set value ${text(40)}`)
    await type(s, `execute if data storage deep:joined ${end}.hover_event run data modify storage deep:safe joined set value 1`)
    assert.ok(await has('storage deep:safe joined'), 'what fits is joined')
    report(s, 'after joining'); await stop(s)
    s = await open('deep-joined', undefined, true)
    assert.match(await s.say('data get storage deep:safe a'), /7/); assert.ok(await has('storage deep:joined v.hover_event')); assert.match(await s.say('execute if block 0 -60 2 chest'), /passed/i)
    await stop(s)
  },

  /** The most a creative client can send, put into a chest by hand: with the chunk around it, it nests deeper than 512. Vanilla loses the chunk and the player. */
  async by_hand (format, folder = 'deep-hand') {
    let s = await open(folder, format)
    await s.all([['forceload add 0 0 15 15', /./], ['setblock 2 -60 2 chest', /Changed/], ['setblock 6 -60 2 gold_block', /Changed/]])
    const p = await enter(s, 'Hand')
    await s.say('gamemode creative Hand'); await s.say('tp Hand 2.5 -60 4.5'); await sleep(400)
    p.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36, named(255)))
    await until_(async () => await s.has('Hand', 'stone') === 1, 3000, 'the stone')
    await p.open({ x: 2, y: -60, z: 2 }, 'generic_9x3'); await p.shift(p.slotOf(0))
    await until_(async () => /passed/i.test(await s.say('execute if data block 2 -60 2 Items[0].components."minecraft:custom_name"')), 3000, 'the stone in the chest')
    await p.shut(); p.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36, named(255))); await sleep(200)
    await s.say('give Hand diamond 5'); assert.equal(await s.has('Hand', 'diamond'), 5)
    await p.leave(); await stop(s)
    s = await open(folder, format, true)
    const there = async what => /passed/i.test(await s.say('execute if ' + what))
    const q = await enter(s, 'Hand')
    console.log(`after the restart: the gold block ${await there('block 6 -60 2 gold_block')}, the chest ${await there('block 2 -60 2 chest')}, its stone ${await there('data block 2 -60 2 Items[0]')}, the stone in the hand ${await s.has('Hand', 'stone')}, five diamonds beside it ${await s.has('Hand', 'diamond')}`)
    console.log(s.log.split('\n').filter(l => /WARN|ERROR/.test(l) && !/OFFLINE|authenticate|key layers/.test(l)).slice(0, 5).map(l => l.slice(0, 220)).join('\n')); await alive(s, 'coming back')
    for (const what of ['block 6 -60 2 gold_block', 'block 2 -60 2 chest', 'data block 2 -60 2 Items[0].components."minecraft:custom_name"']) assert.ok(await there(what), what)
    assert.equal(await s.has('Hand', 'stone'), 1); assert.equal(await s.has('Hand', 'diamond'), 5); nothing_lost(s)
    await q.leave(); await stop(s)
  },

  /** What a server costs that nobody asks anything. */
  async idle () {
    const s = await open('deep-idle'); await sleep(8000); report(s, 'idle'); await stop(s)
  }
}
// The same in the other format.
for (const name of ['over_a_restart', 'by_hand']) tests[name + '_compact'] = () => tests[name]('compact', `deep-${name}-compact`)
await runTests(tests, { limit: 60000 })
