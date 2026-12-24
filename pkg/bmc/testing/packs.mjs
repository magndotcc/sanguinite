// Data packs on a running server: what the world's packs define is there at the start, and /reload and /datapack change it.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

const META = '{"pack":{"description":"a pack","min_format":129,"max_format":129}}'
const pack = (dir, name, files) => {
  for (const [f, text] of Object.entries({ 'pack.mcmeta': META, ...files })) {
    const p = path.join(dir, 'world/datapacks', name, f); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, typeof text === 'string' ? text : JSON.stringify(text))
  }
}
async function start (s, { keep = true, args = [], type = 'flat' } = {}) {
  const port = await freePort(); const props = { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw' }
  if (keep) {
    s.port = await freePort()
    fs.writeFileSync(path.join(s.dir, 'server.properties'), Object.entries({ 'server-ip': '127.0.0.1', 'online-mode': 'false', 'white-list': 'false', 'level-type': `minecraft\\:${type}`, 'server-port': s.port, ...props }).map(([k, v]) => `${k}=${v}\n`).join(''))
  }
  await s.start({ keep, props, args })
  const r = new Rcon(port); assert.equal((await r.ask(1, 3, 'pw')).id, 1); let n = 10
  s.say = async line => (await r.ask(++n, 2, line)).text
  return s
}
const fresh = name => { const s = new Server(name); fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true }); return s }
const FIRST = {
  'data/minecraft/tags/function/load.json': { values: ['my:begin'] },
  'data/minecraft/tags/function/tick.json': { values: ['my:tick'] },
  'data/my/function/begin.mcfunction': 'scoreboard objectives add loads dummy\nscoreboard players add all loads 1\n',
  'data/my/function/tick.mcfunction': 'scoreboard players add all ticks 1\n',
  'data/my/recipe/odd.json': { type: 'minecraft:crafting_shapeless', ingredients: ['minecraft:dirt'], result: { id: 'minecraft:diamond' } },
  'data/my/tags/block/soft.json': { values: ['minecraft:dirt'] },
  'data/my/loot_table/gift.json': { type: 'minecraft:gift', pools: [{ rolls: 1, entries: [{ type: 'minecraft:item', name: 'minecraft:apple' }] }] }
}

const tests = {
  async packs_of_the_world_are_loaded () {
    const s = fresh('packs-start'); pack(s.dir, 'first', FIRST); await start(s)
    assert.match(await s.say('datapack list'), /2 data pack\(s\) enabled: .*vanilla.*first/)
    await sleep(200); assert.match(await s.say('scoreboard players get all loads'), /\b1\b/)
    assert.match(await s.say('forceload add 0 0'), /./); assert.match(await s.say('execute if block 1 -62 1 #my:soft'), /passed/)
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    // Whether the command teaches it is recipes.blood's; here it must know the packs' recipes, and only those.
    assert.doesNotMatch(await s.say('recipe give Rita my:odd'), /Can't find element/); assert.match(await s.say('recipe give Rita my:even'), /Can't find element/)
    // Loot by name and written out: what vanilla's parser takes and refuses.
    assert.doesNotMatch(await s.say('loot give Rita loot my:gift'), /Can't find|not found|HERE/); assert.match(await s.say('loot give Rita loot my:none'), /HERE/)
    assert.match(await s.say('loot give Rita loot {pools:[{rolls:1,entries:[{type:"minecraft:nonsense"}]}]}'), /HERE|Failed to parse|nonsense/)
    b.close(); assert.equal((await s.stop()).code, 0)
  },

  async reload_takes_what_changed () {
    const s = fresh('packs-reload'); pack(s.dir, 'first', FIRST); await start(s)
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b)); await s.say('forceload add 0 0')
    const seen = name => b.packets.filter(p => p.name === name).length
    const [tags, recipes, book] = ['update_tags', 'update_recipes', 'recipe_book_add'].map(seen)
    pack(s.dir, 'first', { 'data/my/tags/block/soft.json': { values: ['minecraft:grass_block'] }, 'data/my/function/new.mcfunction': 'say it is new\n' })
    pack(s.dir, 'second', { 'data/my/function/more.mcfunction': 'say more\n' })
    assert.match(await s.say('reload'), /Reloading/)
    await until_(() => seen('update_tags') > tags && seen('recipe_book_add') > book, 5000, 'tags and recipes')
    assert.equal(seen('update_tags'), tags + 1)
    assert.match(await s.say('datapack list enabled'), /3 data pack.*first.*second/)
    assert.match(await s.say('execute if block 1 -61 1 #my:soft'), /passed/); assert.match(await s.say('execute if block 1 -62 1 #my:soft'), /failed/)
    assert.match(await s.say('function my:new'), /./); assert.match(await s.say('function my:more'), /./)
    await sleep(200); assert.match(await s.say('scoreboard players get all loads'), /\b2\b/)
    // Off, on again, and what is off stays off after a restart.
    assert.match(await s.say('datapack disable "file/second"'), /Disabling/)
    assert.match(await s.say('function my:more'), /Unknown function/)
    assert.match(await s.say('datapack enable "file/second" first'), /Enabling/); assert.match(await s.say('datapack list enabled'), /second.*vanilla.*first/)
    assert.match(await s.say('datapack disable "file/second"'), /Disabling/)
    assert.equal(b.closed, false); b.close(); assert.equal((await s.stop()).code, 0)
    await start(s); assert.match(await s.say('datapack list'), /2 data pack[\s\S]*1 data pack/); assert.match(await s.say('function my:more'), /Unknown function/)
    // Somebody who comes after a reload gets the tags of now.
    const c = await join(s.port, 'Late'); assert.equal(c.state, 'play', reason(c)); c.close(); assert.equal((await s.stop()).code, 0)
  },

  async a_broken_pack_changes_nothing () {
    const s = fresh('packs-broken'); pack(s.dir, 'first', FIRST); await start(s)
    pack(s.dir, 'first', { 'data/my/recipe/bad.json': '{' }); await s.say('reload')
    await until_(() => /Failed to execute reload/.test(s.log), 5000, 'the warning'); assert.match(await s.say('function my:begin'), /./)
    assert.match(await s.say('list'), /There are 0/); assert.equal((await s.stop()).code, 0)
  },

  async a_start_with_a_broken_registry_is_refused () {
    const s = fresh('packs-refused'); pack(s.dir, 'first', { 'data/my/enchantment/bad.json': '{}' })
    await assert.rejects(start(s), /Failed to load datapacks, can't proceed with server load/)
    // The folder is not locked any more, and --safeMode leaves the packs out.
    await start(s, { args: ['--safeMode'] }); assert.match(await s.say('datapack list enabled'), /1 data pack/); assert.equal((await s.stop()).code, 0)
  },

  async structures_of_a_pack_are_built () {
    // A hut high above every chunk, where nothing else is.
    const s = fresh('packs-structures'); pack(s.dir, 'huts', {
      'data/my/worldgen/structure/hut.json': { type: 'minecraft:jigsaw', biomes: '#minecraft:is_overworld', step: 'surface_structures', spawn_overrides: {}, start_pool: 'my:hut', size: 1, start_height: { absolute: 200 }, max_distance_from_center: 80, use_expansion_hack: false },
      'data/my/worldgen/template_pool/hut.json': { fallback: 'minecraft:empty', elements: [{ weight: 1, element: { element_type: 'minecraft:single_pool_element', location: 'minecraft:igloo/top', projection: 'rigid', processors: 'minecraft:empty' } }] },
      'data/my/worldgen/structure_set/huts.json': { structures: [{ structure: 'my:hut', weight: 1 }], placement: { type: 'minecraft:random_spread', spacing: 1, separation: 0, salt: 5 } }
    }); await start(s, { type: 'normal' })
    await s.say('forceload add 0 0'); let told
    await until_(async () => { told = await s.say('fill 0 200 0 15 212 15 minecraft:air'); return /filled \d+ block/.test(told) }, 40000, 'a hut').catch(e => { throw new Error(`${e.message}: ${told}`) })
    assert.equal((await s.stop()).code, 0)
  },

  /** In one function the line after `/forceload` finds the chunk, and what comes after it still runs in order. */
  async a_function_finds_what_it_forced () {
    const s = fresh('packs-forced')
    pack(s.dir, 'first', { 'data/my/function/far.mcfunction': 'forceload add 6400 0\nsetblock 6401 100 1 gold_block\nexecute if block 6401 100 1 gold_block run scoreboard players add far seen 1\nforceload add 9600 0\nexecute if loaded 9601 100 1 run scoreboard players add far seen 1\n' }); await start(s)
    await s.say('scoreboard objectives add seen dummy'); await s.say('function my:far')
    assert.match(await s.say('scoreboard players get far seen'), /\b2\b/); assert.equal((await s.stop()).code, 0)
  },

  async a_pack_can_be_made () {
    const s = fresh('packs-made'); await start(s)
    assert.match(await s.say('datapack create mine "My pack"'), /Created/)
    assert.ok(fs.existsSync(path.join(s.dir, 'world/datapacks/mine/data'))); assert.equal(JSON.parse(fs.readFileSync(path.join(s.dir, 'world/datapacks/mine/pack.mcmeta'))).pack.description, 'My pack')
    assert.match(await s.say('datapack create mine "Again"'), /already/)
    assert.match(await s.say('datapack list available'), /mine/); assert.equal((await s.stop()).code, 0)
  }
}
await runTests(tests)
