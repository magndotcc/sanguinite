#!/usr/bin/env node
// Chat against the real binary, signed and unsigned: node pkg/bmc/testing/chat.mjs [test ...]
import assert from 'assert/strict'
import crypto from 'crypto'
import { ChatClient, certify, newRsa, verifyMessage } from '../../../tools/bot/lib/chat.mjs'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { join, reason, runTests, status, until_ } from './client.mjs'
import { Server, fakeKeys, fakeSessions, sleep } from './server.mjs'

const heard = (b, name = 'player_chat') => b.packets.filter(p => p.state === 'play' && p.name === name).map(p => p.decoded)
const system = b => heard(b, 'system_chat').map(m => JSON.stringify(m.content))
const say = (b, text) => b._send('play', 'chat', P.chatMessage(text))
const mojang = newRsa()

/** An online server that knows `mojang`'s key, and players with certified chat sessions. */
async function secure (name, props = {}) {
  const sessions = await fakeSessions(); const keys = await fakeKeys([newRsa().der, mojang.der])
  const s = await new Server(name).start({ props: { 'online-mode': 'true', ...props }, args: ['--session-server', sessions.base, '--discovery-url', keys.url] })
  for (const end = Date.now() + 5000; !(await status(s.port)).enforcesSecureChat;) { assert.ok(Date.now() < end, 'the keys never arrived'); await sleep(20) }
  const player = async (name, { certified = true } = {}) => {
    const b = await join(s.port, name, { online: true }); assert.equal(b.state, 'play', reason(b))
    b.talk = new ChatClient(b.profile.uuid); b.got = []
    b.hear = () => { const all = heard(b); while (b.got.length < all.length) b.got.push(b.talk.receive(all[b.got.length])); return b.got }
    if (certified) b._send('play', 'chat_session_update', b.talk.sessionUpdate(certify(mojang, b.profile.uuid, b.talk.key)))
    return b
  }
  return { s, player, stop: async () => { sessions.close(); keys.close(); assert.equal((await s.stop()).code, 0) } }
}

const tests = {
  async signed_talk () {
    const { s, player, stop } = await secure('chat-signed', { 'chat-spam-threshold-seconds': '0' })
    const a = await player('Anna'); const b = await player('Bert')
    await until_(() => a.packets.some(p => p.name === 'player_info_update' && JSON.stringify(p.decoded, (k, v) => typeof v === 'bigint' ? String(v) : v).includes('"chatSession":true')), 3000, 'a chat session in the tab list')
    // 200 messages: far more than the 128 signatures both sides remember and the window of 20.
    let said = 0; const from = { [a.profile.uuid]: 0, [b.profile.uuid]: 0 }
    for (let round = 0; round < 40; round++) {
      for (let k = 0; k < 5; k++) {
        const p = (round * 7 + k * k) % 3 ? a : b
        p._send('play', 'chat', p.talk.message(`message ${said++} – ${'ä漢😀'[k % 3]}`))
      }
      await until_(() => a.hear().length >= said && b.hear().length >= said, 5000, `message ${said}`)
      if (round % 9 === 4) b._send('play', 'chat_ack', b.talk.acknowledge())
    }
    // Two connections have no common order, but both players hear the same one, and each message once.
    assert.deepEqual(a.got.map(m => m.content), b.got.map(m => m.content))
    assert.deepEqual(a.got.map(m => Number(m.content.split(' ')[1])).sort((x, y) => x - y), Array.from({ length: said }, (_, i) => i))
    for (const p of [a, b]) {
      Object.keys(from).forEach(k => { from[k] = 0 })
      p.got.forEach((m, i) => {
        const who = m.sender === a.profile.uuid ? a : b
        assert.equal(m.globalIndex, i); assert.equal(m.unsignedContent, null)
        assert.equal(m.index, from[m.sender]++)
        assert.ok(verifyMessage(who.talk.key.publicKey, { ...m, session: who.talk.session, time: m.timestamp }), `signature of message ${i}`)
      })
    }
    assert.ok(a.got.at(-1).seen.length === 20 && heard(a).at(-1).seen.some(s => s.id >= 0), 'seen signatures go by number')
    await until_(() => s.log.includes(`> message ${said - 1} `), 2000, 'the log')
    assert.match(s.log, /\]: <(Anna|Bert)> message 7 /); assert.ok(!s.log.includes('Not Secure'))
    await stop()
  },

  async broken_chains () {
    const { player, stop } = await secure('chat-broken')
    const judge = await player('Judge')
    const refused = async (name, key, spoil) => {
      const p = await player(name); await spoil(p)
      await until_(() => system(p).some(t => t.includes(key)), 3000, `${name}: ${key}, got ${system(p)} ${reason(p)}`)
      // Red, only for the sender, and the chain stays broken.
      assert.match(system(p).find(t => t.includes(key)), /"color":"red"/); assert.ok(!system(judge).some(t => t.includes(key)))
      return p
    }
    const tampered = await refused('Tamper', 'chat.disabled.invalid_signature', p => p._send('play', 'chat', p.talk.message('good', { change: { content: 'evil' } })))
    tampered._send('play', 'chat', tampered.talk.message('fine again'))
    await until_(() => system(tampered).some(t => t.includes('chat.disabled.chain_broken')), 3000, 'chain_broken')
    await refused('Naked', 'chat.disabled.missingProfileKey', p => p._send('play', 'chat', p.talk.message('x', { sign: false })))
    await refused('Early', 'chat.disabled.out_of_order_chat', p => { p._send('play', 'chat', p.talk.message('now')); p._send('play', 'chat', p.talk.message('before', { time: Date.now() - 60000 })) })
    const without = await player('Without', { certified: false }); say(without, 'hello')
    await until_(() => system(without).some(t => t.includes('chat.disabled.missingProfileKey')), 3000, 'missingProfileKey without a session')
    await sleep(200)
    assert.deepEqual(judge.hear().map(m => m.content), ['now'])
    await stop()
  },

  async forged_keys () {
    const { player, stop } = await secure('chat-forged')
    const kicked = async (name, key, act) => { const p = await player(name, { certified: false }); act(p); await until_(() => p.closed, 4000, `${name} to be kicked`); assert.match(reason(p), key) }
    const session = (p, ...how) => p._send('play', 'chat_session_update', p.talk.sessionUpdate(certify(...how)))
    await Promise.all([
      kicked('Forger', /invalid_public_key_signature/, p => session(p, newRsa(), p.profile.uuid, p.talk.key)),
      kicked('Thief', /invalid_public_key_signature/, p => session(p, mojang, crypto.randomUUID(), p.talk.key)),
      kicked('Older', /expired_public_key/, p => { session(p, mojang, p.profile.uuid, p.talk.key); session(p, mojang, p.profile.uuid, newRsa(), Date.now() + 1000) })
    ])
    const late = await player('Late', { certified: false })
    session(late, mojang, late.profile.uuid, late.talk.key, Date.now() - 5000); late._send('play', 'chat', late.talk.message('x'))
    await until_(() => system(late).some(t => t.includes('chat.disabled.expiredProfileKey')), 3000, 'expiredProfileKey')
    await stop()
  },

  async never_acknowledged () {
    // A client that never says what it saw is dropped after 4096 messages, 20 of them empty places.
    const { player, stop } = await secure('chat-silent', { 'chat-spam-threshold-seconds': '0' })
    const talker = await player('Talker'); const silent = await player('Silent')
    for (let i = 0; i < 4100 && !silent.closed; i++) {
      talker._send('play', 'chat', talker.talk.message('m' + i))
      if (i % 50 === 49) { await until_(() => talker.hear().length > i, 5000, 'message ' + i) }
    }
    await until_(() => silent.closed, 4000, 'the silent player to be dropped')
    assert.match(reason(silent), /too_many_pending_chats/); assert.ok(!talker.closed)
    assert.equal(heard(silent).length, 4077)
    await stop()
  },

  async unsigned_talk () {
    const s = await new Server('chat-plain').start()
    const [a, b] = [await join(s.port, 'Anna'), await join(s.port, 'Bert')]
    assert.equal((await status(s.port)).enforcesSecureChat, undefined)
    say(a, 'hello <there> & "you"')
    await until_(() => heard(a).length && heard(b).length, 3000, 'the message')
    for (const p of [a, b]) {
      const [m] = heard(p)
      assert.equal(m.content, 'hello <there> & "you"'); assert.equal(m.sender, a.profile.uuid); assert.equal(m.signature, null); assert.equal(m.salt, 0n); assert.equal(m.index, 0)
      // The name offers a private message and shows who it is.
      const name = JSON.stringify(m.chatType.name, (k, v) => typeof v === 'bigint' ? String(v) : v)
      for (const part of ['"Anna"', '/tell Anna ', 'suggest_command', 'show_entity', 'minecraft:player']) assert.ok(name.includes(part), `${part} in ${name}`)
    }
    await until_(() => /\[INFO\]: \[Not Secure\] <Anna> hello <there> & "you"\n/.test(s.log), 2000, 'the log line')
    // Chat visibility: 1 only system messages, 2 nothing, and no talking either.
    const settings = v => P.clientInformation({ chatVisibility: v })
    b._send('play', 'client_information', settings(1)); await sleep(150); say(a, 'unseen'); await until_(() => heard(a).length === 2, 3000, 'the echo'); await sleep(100)
    assert.equal(heard(b).length, 1)
    b._send('play', 'client_information', settings(2)); await sleep(150); const before = system(b).length; const c = await join(s.port, 'Carl'); await sleep(150)
    assert.equal(system(b).length, before, 'join messages are hidden too')
    say(b, 'mute'); await until_(() => system(b).some(t => t.includes('chat.disabled.options')), 3000, 'the refusal'); assert.equal(heard(c).length, 0)
    assert.equal((await s.stop()).code, 0)
  },

  async kicks () {
    const s = await new Server('chat-kicks').start({ files: { 'ops.json': JSON.stringify([{ uuid: offline('Boss'), name: 'Boss', level: 4, bypassesPlayerLimit: false }]) } })
    const kicked = async (name, key, act) => { const p = await join(s.port, name); await act(p); await until_(() => p.closed, 4000, `${name} to be kicked`); assert.match(reason(p), key); return p }
    const raw = (offset, bits, sum) => { const w = new Writer(); w.string('x', 256); w.i64(0n); w.i64(0n); w.bool(false); w.varint(offset); w.raw(Buffer.from(bits)); w.i8(sum); return w }
    await Promise.all([
      kicked('Section', /illegal_characters/, p => say(p, 'a\u00a7cred')),
      kicked('Control', /illegal_characters/, p => say(p, 'a\nb')),
      kicked('Ahead', /chat_validation_failed/, p => p._send('play', 'chat', raw(1, [0, 0, 0], 0))),
      kicked('Unknown', /chat_validation_failed/, p => p._send('play', 'chat', raw(0, [1, 0, 0], 0))),
      kicked('Checksum', /chat_validation_failed/, p => p._send('play', 'chat', raw(0, [0, 0, 0], 5))),
      kicked('Backward', /chat_validation_failed/, p => { const w = new Writer(); w.varint(-1); p._send('play', 'chat_ack', w) })
    ])
    // Ten at once are a kick, and all ten are heard; nine are not. Operators may.
    const nine = await join(s.port, 'Nine'); for (let i = 0; i < 9; i++) say(nine, 'nine ' + i)
    const boss = await join(s.port, 'Boss'); for (let i = 0; i < 40; i++) say(boss, 'boss ' + i)
    await kicked('Ten', /disconnect.spam/, p => { for (let i = 0; i < 12; i++) say(p, 'ten ' + i) })
    await until_(() => heard(nine).filter(m => m.content.startsWith('boss')).length === 40, 3000, 'the operator')
    // Each message counts 20 of the 200 that are allowed, and each tick takes 1 away: when a tick falls among the messages, exactly one more fits. The rest would follow at once.
    const tens = () => heard(nine).filter(m => m.content.startsWith('ten')).length
    await until_(() => tens() >= 10, 3000, 'the ten'); await sleep(150); assert.ok(tens() === 10 || tens() === 11, `${tens()} heard`); assert.ok(!nine.closed && !boss.closed)
    assert.equal((await s.stop()).code, 0)
  }
}

function offline (name) {
  const h = crypto.createHash('md5').update('OfflinePlayer:' + name).digest(); h[6] = (h[6] & 15) | 48; h[8] = (h[8] & 63) | 128
  return h.toString('hex').replace(/(.{8})(.{4})(.{4})(.{4})(.{12})/, '$1-$2-$3-$4-$5')
}
await runTests(tests)
