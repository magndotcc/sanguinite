// What goes on in dimensions of data packs: a day and a night, sleeping, maps, compasses, a raid, a dragon.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { Server, freePort, sleep } from './server.mjs'
import { runTests, until_ } from './client.mjs'
import { enter, open } from './field.mjs'

const TYPE = { ambient_light: 0, attributes: {}, coordinate_scale: 1, has_ceiling: false, has_ender_dragon_fight: false, has_skylight: true, min_y: 0, height: 256, logical_height: 256, infiniburn: '#minecraft:infiniburn_overworld', monster_spawn_block_light_limit: 0, monster_spawn_light_level: { type: 'minecraft:uniform', min_inclusive: 0, max_inclusive: 7 }, default_clock: 'minecraft:overworld', timelines: '#minecraft:in_overworld' }
const GRASS = { type: 'minecraft:flat', settings: { biome: 'minecraft:plains', layers: [{ block: 'minecraft:bedrock', height: 1 }, { block: 'minecraft:dirt', height: 2 }, { block: 'minecraft:grass_block', height: 1 }] } }
/** A server on a new flat world with these dimensions. */
async function world (name, dimensions, props = {}) {
  const dir = new Server(name).dir; fs.rmSync(dir, { recursive: true, force: true })
  const files = { 'pack.mcmeta': { pack: { description: 'a pack', min_format: 129, max_format: 129 } } }
  for (const [k, v] of Object.entries(dimensions)) files[`data/my/dimension/${k}.json`] = v
  for (const [f, v] of Object.entries(files)) { const p = path.join(dir, 'world/datapacks/first', f); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, JSON.stringify(v)) }
  const all = { 'server-ip': '127.0.0.1', 'server-port': await freePort(), 'online-mode': 'false', 'white-list': 'false', 'level-type': 'minecraft\\:flat', 'generate-structures': 'false', 'spawn-protection': '0', 'enable-rcon': 'true', 'rcon.port': await freePort(), 'rcon.password': 'pw', ...props }
  fs.writeFileSync(path.join(dir, 'server.properties'), Object.entries(all).map(([k, v]) => `${k}=${v}\n`).join(''))
  return open(name, null, true)
}
/** How many the selector finds in a level around its middle. */
const crowd = async (s, level, what, y = 4) => Number(/count: (\d+)/i.exec(await s.say(`execute in ${level} positioned 0 ${y} 0 if entity @e[${what},distance=..300]`))?.[1] ?? 0)
const go = async (s, p, level, x, y, z) => { await s.say(`execute in ${level} run tp ${p.name} ${x} ${y} ${z}`); await until_(() => String(p.dimension) === level, 8000, level); await sleep(1500) }
/** Gives a player something and waits until they hold it. */
const take = async (s, p, what) => { await s.say(`give ${p.name} ${what}`); await until_(async () => { try { await p.hold(what); return true } catch { return false } }, 4000, what) }

const tests = {
  async a_day_and_a_night_where_the_type_is_written_out () {
    const name = 'dimensions-day'
    const s = await world(name, { field: { type: TYPE, generator: GRASS } }, { gamemode: 'creative', difficulty: 'normal' }), f = 'execute in my:field run '
    const p = await enter(s, 'Rita')
    await s.say('gamerule advance_time false'); await s.say('time set noon'); await s.say('gamerule spawn_patrols false')
    await go(s, p, 'my:field', 0.5, 4, 0.5); await sleep(2000)
    // The rule for slimes in flat worlds knows no light.
    const monsters = async () => { let n = 0; for (const k of ['zombie', 'skeleton', 'creeper', 'spider', 'enderman']) n += await crowd(s, 'my:field', `type=${k}`); return n }
    assert.equal(await monsters(), 0, 'monsters at noon')
    // By now slimes may be as many as monsters can be, and killed ones leave smaller ones.
    await s.say('gamerule spawn_mobs false'); await until_(async () => { await s.say('kill @e[type=!player]'); await sleep(1300); return await crowd(s, 'my:field', 'type=!player') === 0 }, 15000, 'nobody')
    await s.say('time set midnight'); await s.say('gamerule spawn_mobs true'); await until_(async () => await monsters() > 5, 20000, 'monsters at midnight')
    await s.say('difficulty peaceful'); await s.say('gamerule spawn_mobs false'); await s.say('kill @e[type=!player]')
    // A map is drawn, and a compass follows a lodestone, in this level.
    await take(s, p, 'map'); await p.useItem()
    let map; await until_(async () => (map = /map_id": (\d+)/.exec(await s.say('data get entity Rita Inventory'))), 5000, 'a map with a number')
    await take(s, p, 'compass'); await s.say(f + 'setblock 2 4 0 lodestone'); await sleep(500); await p.use({ x: 2, y: 4, z: 0 })
    await until_(async () => /lodestone_tracker.*dimension: "my:field"/.test(await s.say('data get entity Rita Inventory')), 5000, 'a compass that follows')
    // Sleeping there ends the night of the clock they share, and they come back to that bed.
    await s.say('gamerule advance_time true'); await s.say(f + 'setblock 2 4 2 red_bed[facing=east,part=foot] strict'); await s.say(f + 'setblock 3 4 2 red_bed[facing=east,part=head] strict')
    await s.say('time set midnight'); await p.use({ x: 2, y: 4, z: 2 })
    await until_(async () => { const t = Number(/(\d+)/.exec((await s.say('time query day')).replace(/.*?(?=\d)/, ''))?.[1]); return t < 2000 }, 12000, 'the morning')
    assert.match(await s.say('data get entity Rita respawn'), /my:field/)
    p.close(); assert.equal((await s.stop()).code, 0)
    const maps = fs.readdirSync(path.join(s.dir, 'world'), { recursive: true }).filter(x => /maps\/0\.dat$|map_0\.dat$/.test(x)); assert.equal(maps.length, 1, 'the map is saved')
    // The world says itself which types it knows, and comes back.
    const again = await open(name, null, true); assert.match(await again.say('execute in my:field run seed'), /Seed/); const q = await enter(again, 'Rita'); await until_(() => String(q.dimension) === 'my:field', 5000, 'where they were')
    q.close(); assert.equal((await again.stop()).code, 0)
  },
  async a_raid_in_a_dimension_of_a_pack () {
    const name = 'dimensions-raid'
    const s = await world(name, { field: { type: TYPE, generator: GRASS } }, { gamemode: 'creative', difficulty: 'normal' }), f = 'execute in my:field run '
    const p = await enter(s, 'Rita'); await s.say('time set noon'); await s.say('gamerule spawn_monsters false')
    await go(s, p, 'my:field', 10, 4, 8)
    await s.say(f + 'setblock 12 4 10 red_bed[part=head] strict'); await s.say(f + 'setblock 10 4 10 bell'); await s.say(f + 'summon villager 11 4 12'); await sleep(3000)
    await s.say('gamemode survival Rita'); await s.say('effect give Rita resistance infinite 4'); await s.say('effect give Rita bad_omen 1000 0'); await sleep(1000)
    assert.match(await s.say('data get entity Rita raid_omen_position'), /\[I;/)
    // Half a minute until the omen comes true, a quarter until the first wave: both faster here.
    const from = p.mark(); await s.say('tick sprint 1000')
    await until_(async () => await crowd(s, 'my:field', 'type=#minecraft:raiders') > 0, 40000, 'raiders')
    assert.equal(await crowd(s, 'minecraft:overworld', 'type=#minecraft:raiders'), 0)
    assert(p.packets.slice(from).some(k => k.name === 'boss_event'), 'a bar'); p.close(); assert.equal((await s.stop()).code, 0)
    assert(fs.readdirSync(path.join(s.dir, 'world/dimensions/my/field'), { recursive: true }).some(x => /raids\.dat$/.test(x)), 'the raid is saved with its level')
  },
  async a_dragon_in_a_dimension_of_a_pack () {
    const name = 'dimensions-lair', lair = 'my:lair'
    const s = await world(name, { lair: { type: { ...TYPE, has_ender_dragon_fight: true }, generator: { type: 'minecraft:noise', settings: 'minecraft:end', biome_source: { type: 'minecraft:the_end' } } } }, { gamemode: 'creative' }), p = await enter(s, 'Rita')
    const from = p.mark(); await go(s, p, lair, 0, 90, 0)
    await until_(async () => await crowd(s, lair, 'type=ender_dragon', 90) === 1, 15000, 'the dragon'); await until_(async () => await crowd(s, lair, 'type=end_crystal', 90) === 10, 10000, 'its crystals')
    assert(p.packets.slice(from).some(k => k.name === 'boss_event'), 'a bar')
    await s.say('kill @e[type=ender_dragon]')
    const open_ = async () => { for (let y = 40; y < 80; y++) if (/passed/.test(await s.say(`execute in ${lair} if block 1 ${y} 1 end_portal`))) return true; return false }
    await until_(open_, 10000, 'the way home'); p.close(); assert.equal((await s.stop()).code, 0)
    // Dead for good.
    const again = await open(name, null, true), q = await enter(again, 'Rita'); await sleep(3000); assert.equal(q.dimension, lair); assert.equal(await crowd(again, lair, 'type=ender_dragon', 90), 0)
    q.close(); assert.equal((await again.stop()).code, 0)
  }
}
await runTests(tests, { limit: 60000 })
