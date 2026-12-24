#!/usr/bin/env node
// Letters beyond ASCII in every place a player can type: node pkg/bmc/testing/letters.mjs
// On 24 Dec 2026 `/me é` of an ordinary player stopped the server: the parser counts in UTF-16 units, the text was cut by bytes.
import assert from 'assert/strict'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { seenChecksum } from '../../../tools/bot/lib/chat.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { Server } from './server.mjs'

const TEXTS = ['é', 'éa', 'aé b', 'ä漢😀', '😀', '😀 😀x', 'x\u0301', '\u00a0é', '漢 "é', "'é", 'é\\', '\u{1F468}\u200D\u{1F469}', 'ß'.repeat(200),
  // An unknown selector, a wrong escape in quotes, and letters inside a selector's options.
  '@é', '@😀', '"\\é', "'\\😀'", '@a[é', '@a[name=é]', '@e[type=é', '@a[name="\\é', 'é:é', '{é:"\\é', '[é', '~é ~ ~', '^😀']
const system = b => b.packets.filter(p => p.state === 'play' && /chat/.test(p.name)).map(p => JSON.stringify(p.decoded, (k, v) => typeof v === 'bigint' ? String(v) : v))

const tests = {
  async an_ordinary_player_types_letters () {
    const s = await new Server('letters').start({ props: { 'chat-spam-threshold-seconds': '0', 'command-spam-threshold-seconds': '0' } })
    const a = await join(s.port, 'Anna', { until: b => b.joined }); const b = await join(s.port, 'Bert', { until: b => b.joined })
    // Commands with a message, as the client sends them without a chat session: signed, with no signatures.
    const run = line => {
      if (line.length > 256) return
      const w = new Writer(); w.string(line, 256); w.i64(BigInt(Date.now())); w.i64(0n); w.varint(0)
      w.varint(0); w.raw(Buffer.alloc(3)); w.i8(seenChecksum([])); a._send('play', 'chat_command_signed', w)
      a._send('play', 'chat_command', P.chatCommand(line))
    }
    run('msg Bert first'); await until_(() => system(b).some(m => m.includes('first')), 5000, 'plain letters')
    for (const [i, t] of TEXTS.entries()) {
      for (const line of [`me ${t}`, `msg Bert ${t}`, `tell Bert ${t}`, `teammsg ${t}`, `trigger ${t}`, `help ${t}`, `random roll 1..${t}`, `${t}`, `${t} ${t}`, `msg ${t} hello`]) run(line)
      a._send('play', 'chat', P.chatMessage(t))
      run(`msg Bert done ${i}`)
      await until_(() => system(b).some(m => m.includes(`done ${i}`)), 5000, `an answer after ${JSON.stringify(t)} (server ended: ${s.signal ?? s.code ?? 'no'}, player: ${reason(a)})`).catch(e => { console.log(s.log.split('\n').slice(-12).join('\n')); throw e })
    }
    assert(system(b).some(m => m.includes('ä漢😀')), 'the letters arrive whole')
    for (const t of TEXTS) s.type(`tellraw Bert {"text":"${t.replace(/["\\]/g, '')}"}`)
    s.type('say é😀 end'); await until_(() => system(b).some(m => m.includes('é😀 end')), 5000, 'the console too')
    assert.equal((await s.stop()).code, 0)
  }
}
await runTests(tests)
