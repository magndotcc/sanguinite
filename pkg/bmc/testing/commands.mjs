#!/usr/bin/env node
// Commands from everywhere, against the real binary: node pkg/bmc/testing/commands.mjs [test ...]
import assert from 'assert/strict'
import crypto from 'crypto'
import dgram from 'dgram'
import fs from 'fs'
import net from 'net'
import path from 'path'
import { ChatClient, certify, newRsa, seenChecksum, signedBytes } from '../../../tools/bot/lib/chat.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { join, reason, runTests, status, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { Server, fakeKeys, fakeSessions, freePort, sleep } from './server.mjs'

const system = b => b.packets.filter(p => p.state === 'play' && p.name === 'system_chat').map(p => JSON.stringify(p.decoded.content))

const tests = {
  async rcon () {
    const port = await freePort()
    const s = await new Server('rcon').start({ props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'correct horse' } })
    assert.match(s.log, new RegExp(`RCON running on 127.0.0.1:${port}`))
    const r = new Rcon(port)
    assert.deepEqual(await r.ask(5, 2, 'help'), { id: -1, kind: 2, text: '' })
    assert.deepEqual(await r.ask(6, 3, 'wrong'), { id: -1, kind: 2, text: '' })
    assert.deepEqual(await r.ask(7, 3, 'correct horse'), { id: 7, kind: 2, text: '' })
    assert.deepEqual(await r.ask(8, 9, ''), { id: 8, kind: 0, text: 'Unknown request 9' })
    // sendFailure twice, one text, in vanilla's English.
    assert.deepEqual(await r.ask(9, 2, 'nosuchcommand'), { id: 9, kind: 0, text: 'Unknown or incomplete command. See below for errornosuchcommand<--[HERE]' })
    // In single bytes, and 50 at once in order.
    for (const b of Rcon.packet(10, 2, '/x')) { r.s.write(Buffer.from([b])); await sleep(1) }
    await until_(() => r.got.length === 6, 3000); assert.equal(r.got[5].id, 10)
    r.s.write(Buffer.concat(Array.from({ length: 50 }, (_, i) => Rcon.packet(100 + i, 2, 'x'))))
    await until_(() => r.got.length === 56, 5000); assert.deepEqual(r.got.slice(6).map(m => m.id), Array.from({ length: 50 }, (_, i) => 100 + i))
    // Nonsense right behind a command marks the end of its answer: it is answered after it, as in vanilla.
    r.s.write(Buffer.concat([Rcon.packet(201, 2, 'help'), Rcon.packet(202, 9, ''), Rcon.packet(203, 2, 'x'), Rcon.packet(204, 9, '')]))
    await until_(() => r.got.some(m => m.id === 204), 5000)
    assert.deepEqual([...new Set(r.got.slice(56).map(m => m.id))], [201, 202, 203, 204]); assert.equal(r.got.at(-1).text, 'Unknown request 9')
    // A length out of bounds ends only that connection.
    const bad = new Rcon(port); bad.s.write(Buffer.from([255, 255, 255, 127, 0, 0])); await until_(() => bad.closed, 3000)
    // 70 strangers cannot lock out who knows the password.
    const strangers = Array.from({ length: 70 }, () => new Rcon(port)); await sleep(200)
    const late = new Rcon(port); assert.equal((await late.ask(1, 3, 'correct horse')).id, 1)
    assert.equal((await r.ask(11, 2, 'x')).id, 11)
    for (const c of [r, late, ...strangers]) c.s.destroy()
    assert.equal((await s.stop()).code, 0)
  },

  async rcon_needs_a_password () {
    const port = await freePort()
    const s = await new Server('rcon-off').start({ props: { 'enable-rcon': 'true', 'rcon.port': port } })
    assert.match(s.log, /No rcon password set in server.properties, rcon disabled!/)
    const r = new Rcon(port); await until_(() => r.closed, 2000); assert.equal((await s.stop()).code, 0)
  },

  async query () {
    const port = await freePort()
    const s = await new Server('query').start({ props: { 'enable-query': 'true', 'query.port': port, motd: 'Hello there', 'level-name': 'myworld', 'max-players': '7' } })
    const b = await join(s.port, 'Quentin'); assert.equal(b.state, 'play', reason(b))
    const u = dgram.createSocket('udp4'); const got = []; u.on('message', m => got.push(m))
    const ask = async (...bytes) => { const at = got.length; u.send(Buffer.from(bytes), port, '127.0.0.1'); await until_(() => got.length > at, 2000, 'a query answer'); return got[at] }
    const hello = await ask(0xFE, 0xFD, 9, 1, 2, 3, 4)
    assert.deepEqual([...hello.subarray(0, 5)], [9, 1, 2, 3, 4])
    const token = Buffer.alloc(4); token.writeInt32BE(Number(hello.subarray(5, -1).toString()))
    const basic = (await ask(0xFE, 0xFD, 0, 1, 2, 3, 4, ...token)).subarray(5)
    assert.deepEqual(basic.subarray(0, 32).toString('latin1').split('\0').slice(0, 5), ['Hello there', 'SMP', 'myworld', '1', '7'])
    const full = (await ask(0xFE, 0xFD, 0, 1, 2, 3, 4, ...token, 0, 0, 0, 0)).toString('latin1')
    assert.ok(full.includes('version\x0026.4.1\0') && full.includes('player_\0\0Quentin\0'), full)
    // A wrong token gets nothing.
    const n = got.length; u.send(Buffer.from([0xFE, 0xFD, 0, 1, 2, 3, 4, 0, 0, 0, 0]), port, '127.0.0.1'); await sleep(200); assert.equal(got.length, n)
    u.close(); b.close(); assert.equal((await s.stop()).code, 0)
  },

  async console () {
    const s = await new Server('console').start()
    s.type('/nosuchcommand and more')
    await until_(() => s.log.includes('nosuchcommand and more<--[HERE]'), 3000)
    assert.match(s.log, /Unknown or incomplete command\. See below for error/)
    assert.equal((await s.stop('console')).code, 0)
  },

  async completions () {
    const s = await new Server('completions').start()
    const b = await join(s.port, 'Tabby'); assert.equal(b.state, 'play', reason(b))
    const ask = async (id, line) => {
      const w = new Writer(); w.varint(id); w.string(line, 32500); b._send('play', 'command_suggestion', w)
      const mine = p => p.name === 'command_suggestions' && p.payload[0] === id
      await until_(() => b.packets.some(mine), 3000, line); return [...b.packets.find(mine).payload]
    }
    assert.deepEqual(await ask(77, '/hel'), [77, 1, 3, 1, 4, ...Buffer.from('help'), 0])
    // Nothing to add to a whole word: Brigadier's empty answer.
    assert.deepEqual(await ask(78, '/help'), [78, 0, 0, 0])
    b.close(); assert.equal((await s.stop()).code, 0)
  },

  async signed_commands () {
    const mojang = newRsa(); const sessions = await fakeSessions(); const keys = await fakeKeys([mojang.der])
    const s = await new Server('signed-commands').start({ props: { 'online-mode': 'true' }, args: ['--session-server', sessions.base, '--discovery-url', keys.url] })
    for (const end = Date.now() + 5000; !(await status(s.port)).enforcesSecureChat;) { assert.ok(Date.now() < end, 'the keys never arrived'); await sleep(20) }
    const player = async name => {
      const b = await join(s.port, name, { online: true }); assert.equal(b.state, 'play', reason(b))
      b.talk = new ChatClient(b.profile.uuid); b._send('play', 'chat_session_update', b.talk.sessionUpdate(certify(mojang, b.profile.uuid, b.talk.key)))
      return b
    }
    const command = (b, line, args, { sign = v => v } = {}) => {
      const t = b.talk; const seen = t.window.filter(x => x); const salt = crypto.randomBytes(8).readBigInt64BE(); const time = Date.now()
      const w = new Writer(); w.string(line, 32767); w.i64(BigInt(time)); w.i64(salt); w.varint(args.length)
      for (const [name, value] of args) { w.string(name, 16); w.raw(crypto.sign('sha256', signedBytes({ sender: t.player, session: t.session, index: t.index++, salt, time, content: sign(value), seen }), t.key.privateKey)) }
      w.varint(0); w.raw(Buffer.alloc(3)); w.i8(seenChecksum(seen)); b._send('play', 'chat_command_signed', w)
    }
    const refused = 'chat.disabled.invalid_command_signature'
    const heard = async (b, n) => { await until_(() => system(b).length >= n, 3000, `answer ${n}`); return system(b)[n - 1] }
    const start = async name => { const b = await player(name); await sleep(150); return [b, system(b).length] }
    // Well signed: everybody gets it with the signature, and the next one too, for the chain holds.
    const said = (b, n) => until_(() => b.packets.filter(p => p.name === 'player_chat').length >= n, 3000, `chat ${n}`).then(() => b.packets.filter(p => p.name === 'player_chat')[n - 1].decoded)
    let [a, n] = await start('Anna')
    command(a, 'me waves', [['action', 'waves']]); const first = await said(a, 1)
    assert.equal(first.content, 'waves'); assert.ok(first.signature)
    command(a, 'me waves again', [['action', 'waves again']]); assert.equal((await said(a, 2)).content, 'waves again')
    await until_(() => /\* Anna waves\n/.test(s.log), 3000, 'the line')
    // A selector: what was signed stays, and beside it goes what it stands for.
    s.type('op Anna'); await until_(() => /Made Anna a server operator/.test(s.log), 3000, 'the operator')
    command(a, 'me sees @s', [['action', 'sees @s']]); const third = await said(a, 3), whole = JSON.stringify(third.unsignedContent, (k, v) => typeof v === 'bigint' ? String(v) : v)
    assert.equal(third.content, 'sees @s'); assert.ok(third.signature); assert.match(whole, /sees /); assert.match(whole, /Anna/); assert.doesNotMatch(whole, /@s/)
    await until_(() => /\* Anna sees Anna/.test(s.log), 3000, 'the line'); s.type('deop Anna'); await until_(() => /no longer a server operator/.test(s.log), 3000, 'the end of it')
    n = system(a).length
    // Unsigned where a signature is needed.
    a._send('play', 'chat_command', P.chatCommand('me hi')); assert.ok((await heard(a, n + 1)).includes(refused))
    await until_(() => /Received unsigned command packet from Anna, but the command requires signable arguments: me hi/.test(s.log), 3000, 'the warning')
    // An argument the command does not have.
    const [b, m] = await start('Bert'); command(b, 'me waves', [['other', 'waves']]); assert.ok((await heard(b, m + 1)).includes(refused))
    // Signed for other words: refused like a chat message.
    const [c, k] = await start('Carl'); command(c, 'me waves', [['action', 'waves']], { sign: () => 'cries' })
    await until_(() => system(c).length > k || c.disconnectReason, 3000); await until_(() => /Failed to update secure chat state for Carl/.test(s.log), 3000, 'the reason')
    for (const x of [a, b, c]) x.close()
    sessions.close(); keys.close(); assert.equal((await s.stop()).code, 0)
  },

  /** Commands that really run, what they leave on the disk, and `stop` from RCON. */
  async running () {
    const port = await freePort(); const server = new Server('running')
    const props = { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw' }
    const s = await server.start({ props })
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
    await until_(() => b.packets.some(p => p.name === 'login'), 3000, 'the world')
    const say = async line => (await r.ask(2, 2, line)).text
    assert.equal(await say('list'), 'There are 1 of a max of 20 players online: Rita')
    assert.equal(await say('op Rita'), 'Made Rita a server operator')
    assert.equal(await say('gamemode creative Rita'), "Set Rita's game mode to Creative Mode")
    assert.equal(await say('setblock 0 -50 0 minecraft:gold_block'), 'Changed the block at 0, -50, 0')
    assert.equal(await say('execute if block 0 -50 0 gold_block run time set noon'), 'Set minecraft:overworld to time marker minecraft:noon')
    assert.match(await say('give Rita diamond 3'), /^Gave 3 \[Diamond\] to Rita$/)
    assert.equal(await say('whitelist add Rita'), 'Added Rita to the whitelist')
    assert.equal(await say('ban Nobody_Here noise'), 'Banned nobody_here: noise') // Offline, an unknown name stands for the player of its small letters.
    assert.equal(await say('whitelist on'), 'Whitelist is now turned on')
    s.type('say from the console')
    await until_(() => s.log.includes('[Not Secure] [Server] from the console'), 3000, 'the console says it')
    await until_(() => b.packets.some(p => p.name === 'disguised_chat'), 3000, 'the player hears it')
    r.s.write(Rcon.packet(9, 2, 'stop'))
    assert.equal((await s.exited).code, 0); b.close()
    const read = f => JSON.parse(fs.readFileSync(path.join(s.dir, f), 'utf8'))
    assert.equal(read('ops.json')[0].name, 'Rita'); assert.equal(read('ops.json')[0].level, 4)
    assert.equal(read('whitelist.json')[0].name, 'Rita')
    assert.deepEqual([read('banned-players.json')[0].name, read('banned-players.json')[0].reason, read('banned-players.json')[0].source], ['nobody_here', 'noise', 'Rcon'])
    assert.match(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'), /^white-list=true$/m)
    // Started again, the lists count: the banned and the unlisted stay out.
    const again = await server.start({ keep: true })
    assert.match(reason(await join(again.port, 'nobody_here')), /banned/)
    assert.match(reason(await join(again.port, 'Stranger')), /not_whitelisted/)
    const back = await join(again.port, 'Rita'); assert.equal(back.state, 'play', reason(back)); back.close()
    assert.equal((await again.stop()).code, 0)
  },

  /** The client's game rule screen: an operator asks for the values and changes some; others get and change nothing. */
  async game_rule_screen () {
    const port = await freePort(); const server = new Server('rules')
    const s = await server.start({ props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw' } })
    const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1); const say = async line => (await r.ask(2, 2, line)).text
    const [boss, guest] = [await join(s.port, 'Boss'), await join(s.port, 'Guest')]; await say('op Boss')
    // Their numbers in vanilla's report `registries.json`, which has 59 rules.
    const ids = { keep_inventory: 18, mob_drops: 29, random_tick_speed: 40, nonsense: 59 }
    const answers = b => b.packets.filter(p => p.state === 'play' && p.name === 'game_rule_values')
    const values = p => {
      const out = {}; let at = 0; const varint = () => { let v = 0; for (let k = 0; ; k += 7) { const x = p.payload[at++]; v |= (x & 127) << k; if (x < 128) return v } }
      const text = () => { const n = varint(); at += n; return p.payload.toString('utf8', at - n, at) }
      for (let n = varint(); n > 0; n--) { const id = text(); out[id] = text() }
      assert.equal(at, p.payload.length); return out
    }
    const ask = b => { const w = new Writer(); w.varint(2); b._send('play', 'client_command', w) }
    const set = (b, all) => { const w = new Writer(); w.varint(all.length); for (const [name, value] of all) { w.varint(ids[name]); w.string(value, 64) } b._send('play', 'set_game_rule', w) }
    ask(guest); set(guest, [['keep_inventory', 'true']]); ask(boss); await until_(() => answers(boss).length === 1, 3000, 'the values')
    const before = values(answers(boss)[0]); assert.equal(Object.keys(before).length, 58)
    assert.equal(before['minecraft:keep_inventory'], 'false'); assert.equal(before['minecraft:random_tick_speed'], '3'); assert.ok(!('minecraft:max_minecart_speed' in before))
    set(boss, [['keep_inventory', 'true'], ['random_tick_speed', '9'], ['mob_drops', 'maybe']]); ask(boss); await until_(() => answers(boss).length === 2, 3000, 'the new values')
    assert.deepEqual(values(answers(boss)[1]), { ...before, 'minecraft:keep_inventory': 'true', 'minecraft:random_tick_speed': '9' })
    assert.match(await say('gamerule keep_inventory'), /true/); assert.equal(answers(guest).length, 0); assert.ok(!guest.closed)
    assert.equal(system(boss).filter(t => t.includes('commands.gamerule.set')).length, 2); assert.equal(system(guest).filter(t => t.includes('commands.gamerule.set')).length, 0)
    set(boss, [['nonsense', 'true']]); await until_(() => boss.closed, 3000, 'the disconnect'); assert.match(reason(boss), /genericReason/)
    guest.close(); assert.equal((await s.stop()).code, 0)
  },

  /** `/forceload` answers when its chunks are there: the next command finds them, in a world still to be made too. */
  async forced_chunks_are_there () {
    const port = await freePort(); const server = new Server('forced')
    const s = await server.start({ props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'level-type': 'minecraft:normal', 'level-seed': '11' } })
    const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
    const say = async line => (await r.ask(2, 2, line)).text
    for (const [i, level] of ['overworld', 'the_nether', 'the_end'].entries()) {
      const x = 3200 * (i + 1)
      assert.match(await say(`execute in ${level} run forceload add ${x} 0 ${x + 47} 47`), /9 chunks|Marked/)
      for (const [dx, dz] of [[0, 0], [47, 0], [0, 47], [47, 47]]) assert.match(await say(`execute in ${level} run setblock ${x + dx} 100 ${dz} gold_block`), /Changed/, `${level} ${dx} ${dz}`)
      assert.match(await say(`execute in ${level} run setblock ${x + 800} 100 0 gold_block`), /not loaded/)
    }
    assert.equal((await s.stop()).code, 0)
  }
}
await runTests(tests)
