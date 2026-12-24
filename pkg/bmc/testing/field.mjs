// A flat world that is asked over RCON, and players with a body in it: for scripts that try the game's rules live.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { Player, sleep } from '../../../tools/bot/play/player.mjs'
import { Server, freePort } from './server.mjs'
import { bots, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

/** `format`: the chunk format, vanilla's without one; `keep`: the world that is there; `props`: more of server.properties. */
export async function open (name, format, keep = false, props = {}) {
  const s = new Server(name)
  const port = keep ? Number(/^rcon\.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : await freePort()
  await s.start({ keep, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'spawn-protection': '0', ...(format ? { 'chunk-format': format } : {}), ...props } })
  const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
  let n = 10
  // Several may be asked at once: each waits for the answer with its own number, not for the next that comes.
  s.say = async line => { const id = ++n; r.s.write(Rcon.packet(id, 2, line)); let a; await until_(() => (a = r.got.find(p => p.id === id)) || r.closed, 30000, 'the answer to ' + line); if (!a) throw new Error('RCON closed'); return a.text }
  s.all = async list => { for (const [line, want] of list) assert.match(await s.say(line), want, line) }
  s.count = async what => { const t = await s.say(`execute if entity ${what}`); return Number(/count: (\d+)/i.exec(t)?.[1] ?? 0) }
  s.items = async at => { const t = (await s.say(`data get block ${at} Items`)); return [...t.matchAll(/count: (\d+)/g)].reduce((a, m) => a + Number(m[1]), 0) }
  s.lying = async () => [...(await s.say('execute as @e[type=item] run data get entity @s Item.count')).matchAll(/: (\d+)/g)].reduce((a, m) => a + Number(m[1]), 0)
  s.has = async (who, item) => Number(/(\d+)/.exec(await s.say(`clear ${who} ${item} 0`))?.[1] ?? 0)
  /** How many of these blocks stand in a row along x. */
  s.row = async (block, x, to, y, z) => { let k = 0; for (; x <= to; x++) if (/passed/.test(await s.say(`execute if block ${x} ${y} ${z} ${block}`))) k++; return k }
  return s
}
export const enter = async (s, name) => {
  const p = new Player({ host: '127.0.0.1', port: s.port, name }); bots.push(p)
  // Who comes back on a donkey never stands on the ground.
  const settle = p.settle; p.settle = ms => p.riding ? null : Promise.race([settle.call(p, ms), until_(() => p.riding, ms ?? 8000)]).catch(e => { if (!p.riding) throw e })
  await p.join(); return p
}
