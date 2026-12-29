// Mobs that come by themselves, as two real clients see them.
import assert from 'assert/strict'
import { Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

/** So many may stay when all monsters are gone. */
const FEW = 2
const MOVES = new Set(['move_entity_pos', 'move_entity_pos_rot', 'move_entity_rot', 'entity_position_sync', 'rotate_head', 'set_entity_motion', 'set_entity_data', 'set_equipment'])

/** A flat world in the middle of the night, the clock standing still, with two players side by side. */
async function night (name, props = {}) {
  const s = new Server(name)
  const port = await freePort()
  await s.start({ props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', gamemode: 'creative', difficulty: 'normal', 'view-distance': '10', 'simulation-distance': '10', ...props } })
  const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1)
  let n = 10
  s.say = async line => (await r.ask(++n, 2, line)).text
  await s.say('gamerule advance_time false'); await s.say('time set 18000')
  const two = []
  for (const who of ['Anna', 'Bert']) {
    const b = await join(s.port, who, {}); assert.equal(b.state, 'play', reason(b)); b.record = true
    await until_(() => b.packets.some(p => p.name === 'player_position'), 9000, 'a place'); two.push(b)
  }
  return [s, ...two]
}
/** Everybody a client knows of but the players, by network id. */
const crowd = b => new Map([...b.entityById].filter(([, e]) => !b.playerEntities.has(e.uuid)))
/** The same from up close, by where they appeared: at the edge of what is tracked, one step apart makes a difference, and the bot asks for five chunks only. */
const near = (b, r = 45) => new Map([...crowd(b)].filter(([, e]) => Math.hypot(e.x - b.lastPosition.x, e.z - b.lastPosition.z) < r))
const keys = m => [...m.keys()].sort((x, y) => x - y)
/** The last packets about somebody, with the time in ms. */
const history = (b, id) => b.packets.filter(p => p.name === 'add_entity' ? p.decoded.entityId === id : p.name === 'remove_entities' ? p.decoded.entityIds.includes(id) : MOVES.has(p.name) && about(p.payload) === id).slice(-4).map(p => `${p.name}@${p.time}`).join(' ') || 'nothing'
/** Fails unless each knows whoever is near the other, once their chunks have come: nobody is shown in one that has not. */
const agree = async (a, b) => { let why; for (let i = 0; i < 50; i++) { try { return same(a, b) } catch (e) { why = e; await sleep(100) } } throw why }
const same = (a, b) => { for (const [one, two] of [[a, b], [b, a]]) for (const [id, e] of near(one)) assert.ok(crowd(two).has(id), `${two.name} misses ${id}, type ${e.typeId}, at ${e.x} ${e.z}; ${two.name}, with ${two.chunks.length} chunks, at ${two.lastPosition.x} ${two.lastPosition.z}: ${history(two, id)}; ${one.name}, with ${one.chunks.length}: ${history(one, id)}`) }
/** The first number of a packet: whom it is about. */
const about = bytes => { let v = 0; for (let i = 0; i < 5; i++) { v |= (bytes[i] & 127) << (7 * i); if (bytes[i] < 128) break } return v }
/** What a client was told of each entity from its packet `from` on. */
const told = (b, from) => {
  const all = new Map()
  for (const p of b.packets.slice(from)) {
    if (!MOVES.has(p.name)) continue
    const id = about(p.payload)
    all.set(id, (all.get(id) ?? '') + p.name + Buffer.from(p.payload).toString('hex') + ';')
  }
  return all
}

const tests = {
  async two_players_see_the_same_monsters_come_and_walk () {
    const [s, a, b] = await night('mobs-two')
    // There are 70 at most in all the chunks together, wherever chance puts them: again until some are near.
    for (let i = 0; i < 30; i++) {
      await until_(() => crowd(a).size >= 8 && crowd(b).size >= 8, 5000, '8 monsters').catch(() => {}); if (crowd(a).size >= 8 && near(a).size >= 3) break
      await s.say('kill @e[type=!player]'); await until_(() => crowd(a).size < 8, 3000, 'their end').catch(() => {})
    }
    // Standing still they have the same ones, by number, name and kind.
    await s.say('tick freeze'); await sleep(400)
    await agree(a, b); const mine = near(a); const theirs = crowd(b)
    assert.ok(mine.size >= 3, `only ${mine.size} near`)
    for (const [id, e] of mine) { assert.equal(theirs.get(id).uuid, e.uuid); assert.equal(theirs.get(id).typeId, e.typeId) }
    const [from, to] = [a.packets.length, b.packets.length]
    await s.say('tick unfreeze'); await sleep(4000); await s.say('tick freeze'); await sleep(400)
    // Whoever both knew all the time did the same before both, to the byte.
    const [x, y] = [told(a, from), told(b, to)]
    let walked = 0
    for (const id of mine.keys()) {
      if (!crowd(a).has(id) || !crowd(b).has(id)) continue
      assert.equal(x.get(id), y.get(id), `entity ${id}`)
      if (x.get(id)?.includes('move_entity_pos')) walked++
    }
    assert.ok(walked >= 3, `only ${walked} walked`)
    assert.equal((await s.stop()).code, 0)
  },

  async who_goes_away_forgets_them_and_the_other_does_not () {
    const [s, a, b] = await night('mobs-away')
    await until_(() => crowd(a).size >= 8 && crowd(b).size >= 8, 20000, '8 monsters')
    await s.say('tick freeze'); await sleep(400)
    const before = [...crowd(b).keys()]
    // Frozen, the game still follows its players.
    await s.say('gamerule spawn_mobs false'); await s.say('tp Anna 5000.5 -60 0.5'); await s.say('tick unfreeze')
    await until_(() => crowd(a).size === 0, 5000, 'Anna to forget them')
    assert.ok(crowd(b).size >= before.length / 2, `Bert has ${crowd(b).size} of ${before.length}`)
    await s.say('tp Anna 0.5 -60 0.5'); await until_(() => crowd(a).size > 0, 5000, 'Anna to see them again')
    await s.say('tick freeze'); await sleep(400)
    await agree(a, b)
    // In peace they are gone at once, but for a chicken that one of them rode.
    await s.say('tick unfreeze'); await s.say('difficulty peaceful'); await until_(() => crowd(a).size <= FEW && crowd(b).size <= FEW, 5000, 'peace')
    assert.equal((await s.stop()).code, 0)
  },

  async nobody_comes_when_the_rule_says_so () {
    const [s, a] = await night('mobs-none')
    await s.say('gamerule spawn_mobs false')
    // Peace takes away the monsters that are here; a chicken one of them rode stays.
    await s.say('difficulty peaceful'); await until_(() => crowd(a).size <= FEW, 5000, 'peace'); await s.say('difficulty normal'); await sleep(300)
    const come = list => list.filter(p => p.name === 'add_entity').map(p => p.decoded)
    const from = a.packets.length; const known = new Set(come(a.packets).map(e => e.entityId)); await sleep(4000)
    assert.deepEqual(come(a.packets.slice(from)).filter(e => !known.has(e.entityId)), [])
    // The rule alone doesn't bring them back: vanilla asked it when the difficulty was set, and asks again only for `spawn_monsters` or another
    // difficulty (`MinecraftServer.updateMobSpawningFlags`).
    const beasts = async () => { let n = 0; for (const k of ['zombie', 'skeleton', 'creeper', 'spider']) n += Number(/count: (\d+)/i.exec(await s.say(`execute if entity @e[type=${k}]`))?.[1] ?? 0); return n }
    await s.say('gamerule spawn_mobs true'); await sleep(4000); assert.equal(await beasts(), 0, 'monsters although nothing asked for the rule again')
    await s.say('gamerule spawn_monsters false'); await s.say('gamerule spawn_monsters true'); await until_(async () => await beasts() >= 5, 20000, 'monsters after all')
    assert.equal((await s.stop()).code, 0)
  },
  /** The light of new land is there before anybody is chosen for it. Slimes come by day too. */
  async nobody_comes_at_noon_where_somebody_arrives () {
    const [s, a] = await night('mobs-noon'); await s.say('gamerule spawn_patrols false'); await s.say('time set noon')
    for (const x of [3000, 6000, 9000]) {
      await s.say('kill @e[type=!player]'); await s.say(`tp Anna ${x}.5 -60 0.5`); await until_(async () => /passed/.test(await s.say(`execute if loaded ${x + 64} -60 64`)), 9000, 'new land'); await sleep(1000)
      assert.match(await s.say(`execute positioned ${x} -60 0 if entity @e[type=!player,type=!slime,distance=..200]`), /failed/, `at ${x}`)
    }
    assert.equal((await s.stop()).code, 0)
  }
}
await runTests(tests, { limit: 60000 })
