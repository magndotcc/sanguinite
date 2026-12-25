// node second.mjs BOT_DIR PORT : our own bot (tools/bot) as a second player, "Second", on 127.0.0.1. Lines on stdin tell it what to do:
//   circle X Y Z   walks round that point, 3 blocks away (the server's console has to teleport it near first)
//   stand          stops walking
//   use X Y Z      right-clicks the top of that block, a bed for example
//   creative SLOT ITEM COUNT   puts an item, by its number, into a slot as a creative client does
//   bundle SLOT CHOICE   chooses in the bundle in that slot of the inventory window, then uses what the hand holds
//   quit
import { pathToFileURL } from 'node:url'
import path from 'node:path'
import readline from 'node:readline'
const [dir, port] = process.argv.slice(2)
const load = f => import(pathToFileURL(path.resolve(dir, f)))
const { Bot } = await load('bot.mjs')
const P = await load('lib/packets.mjs')
const { Writer } = await load('lib/wire.mjs')
const bot = new Bot({ host: '127.0.0.1', port: Number(port), name: 'Second', viewDistance: Number(process.env.VIEW ?? 4), record: false })
await bot.login()
console.log('joined')
let circle = null; let t = 0; let sequence = 0
readline.createInterface({ input: process.stdin }).on('line', l => {
  const [cmd, ...a] = l.trim().split(/\s+/); const [x, y, z] = a.map(Number)
  if (cmd === 'circle') circle = { x, y, z }
  if (cmd === 'stand') circle = null
  if (cmd === 'use') { bot.send('play', 'use_item_on', P.useItemOn(0, { x, y, z }, 1, 0.5, 0.5, 0.5, false, false, ++sequence)); bot.send('play', 'punch') }
  if (cmd === 'creative') bot.send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(x, P.encodeStack(y, z)))
  if (cmd === 'bundle') {
    const pick = new Writer(); pick.varint(x); pick.varint(y); bot.send('play', 'bundle_item_selected', pick)
    const use = new Writer(); use.varint(0); use.varint(++sequence); use.f32(0); use.f32(0); bot.send('play', 'use_item', use)
  }
  if (cmd === 'quit') process.exit(0)
  console.log('did', l)
}).on('close', () => process.exit(0))
setInterval(() => {
  if (bot.conn.ended || bot.closed) { console.log('the server closed the connection', JSON.stringify(bot.disconnectReason?.text ?? null)); process.exit(1) }
  if (circle) {
    const a = t++ * 0.08
    const p = bot.lastPosition = { ...bot.lastPosition, x: circle.x + Math.cos(a) * 3, y: circle.y, z: circle.z + Math.sin(a) * 3 }
    bot.send('play', 'move_player_pos_rot', P.movePlayerPosRot(p.x, p.y, p.z, (a * 180 / Math.PI) % 360, 0, 1))
  }
  bot.send('play', 'client_tick_end')
}, 50)
