// node second.mjs BOT_DIR PORT SECONDS X Y Z : our own bot (tools/bot) as a second player on 127.0.0.1. Counts chunks whose
// heightmaps are all zero on the wire, then walks a circle of 3 blocks around X Y Z; the server's console has to teleport it there.
import { pathToFileURL } from 'node:url'
import path from 'node:path'
const [dir, port, seconds, X, Y, Z] = process.argv.slice(2)
const load = f => import(pathToFileURL(path.resolve(dir, f)))
const { Bot } = await load('bot.mjs')
const { decodeLevelChunk } = await load('lib/chunks.mjs')
const { movePlayerPosRot } = await load('lib/packets.mjs')
const bot = new Bot({ host: '127.0.0.1', port: Number(port), name: 'Second', viewDistance: 4, record: true })
await bot.login()
await new Promise(resolve => setTimeout(resolve, 5000))
const all = bot.chunks.map(c => decodeLevelChunk(c.payload))
const zero = all.filter(c => c.heightmaps.every(h => h.data.every(v => BigInt(v) === 0n)))
console.log(`chunks read: ${all.length}, with all heightmaps zero: ${zero.length}`, zero.slice(0, 6).map(c => `${c.x},${c.z}`).join(' '))
bot.record = false
const end = Date.now() + seconds * 1000
for (let t = 0; Date.now() < end && !bot.conn.ended; t++) {
  const a = t * 0.08
  bot.send('play', 'move_player_pos_rot', movePlayerPosRot(+X + Math.cos(a) * 3, +Y, +Z + Math.sin(a) * 3, (a * 180 / Math.PI) % 360, 0, 1))
  bot.send('play', 'client_tick_end')
  await new Promise(resolve => setTimeout(resolve, 50))
}
console.log('connection ended early:', !!bot.conn.ended)
process.exit(0)
