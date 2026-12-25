// Data packs on a running server: what the world's packs define is there at the start, and /reload and /datapack change it.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { enter } from './field.mjs'

const META = '{"pack":{"description":"a pack","min_format":129,"max_format":129}}'
const pack = (dir, name, files) => {
  for (const [f, text] of Object.entries({ 'pack.mcmeta': META, ...files })) {
    const p = path.join(dir, 'world/datapacks', name, f); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, typeof text === 'string' || Buffer.isBuffer(text) ? text : JSON.stringify(text))
  }
}
async function start (s, { keep = true, args = [], type = 'flat', more = {} } = {}) {
  const port = await freePort(); const props = { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw' }
  if (keep) {
    s.port = await freePort()
    fs.writeFileSync(path.join(s.dir, 'server.properties'), Object.entries({ 'server-ip': '127.0.0.1', 'online-mode': 'false', 'white-list': 'false', 'level-type': `minecraft\\:${type}`, 'server-port': s.port, ...props, ...more }).map(([k, v]) => `${k}=${v}\n`).join(''))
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

// NBT as a template needs it: numbers are ints, a list's parts are all of one kind.
const u16 = n => { const b = Buffer.alloc(2); b.writeUInt16BE(n); return b }
const i32 = n => { const b = Buffer.alloc(4); b.writeInt32BE(n); return b }
const text = s => Buffer.concat([u16(Buffer.byteLength(s)), Buffer.from(s)])
const kind = v => typeof v === 'number' ? 3 : typeof v === 'string' ? 8 : Array.isArray(v) ? 9 : 10
const payload = v => typeof v === 'number' ? i32(v) : typeof v === 'string' ? text(v)
  : Array.isArray(v) ? Buffer.concat([Buffer.from([v.length ? kind(v[0]) : 0]), i32(v.length), ...v.map(payload)])
    : Buffer.concat([...Object.entries(v).map(([k, x]) => Buffer.concat([Buffer.from([kind(x)]), text(k), payload(x)])), Buffer.from([0])])
const template = v => zlib.gzipSync(Buffer.concat([Buffer.from([10, 0, 0]), payload(v)]))
// A diamond block in the corner of every chunk, 199 up (one below the start height, as a pool's first piece stands), with what was `grass` when the template was saved in 1.20.1.
const TOWERS = {
  'data/my/structure/tower.nbt': template({
    DataVersion: 3465, size: [1, 2, 1], entities: [], palette: [{ Name: 'minecraft:diamond_block' }, { Name: 'minecraft:grass' }], blocks: [{ pos: [0, 0, 0], state: 0 }, { pos: [0, 1, 0], state: 1 }]
  }),
  'data/my/worldgen/template_pool/towers.json': { fallback: 'minecraft:empty', elements: [{ weight: 1, element: { element_type: 'minecraft:single_pool_element', location: 'my:tower', processors: { processors: [] }, projection: 'rigid' } }] },
  'data/my/tags/worldgen/biome/anywhere.json': { values: ['#minecraft:is_overworld'] },
  'data/my/worldgen/structure/tower.json': {
    type: 'minecraft:jigsaw', biomes: '#my:anywhere', max_distance_from_center: 80, size: 1, spawn_overrides: {}, start_height: { absolute: 200 }, start_pool: 'my:towers', step: 'surface_structures', use_expansion_hack: false
  },
  'data/my/worldgen/structure_set/towers.json': { placement: { type: 'minecraft:random_spread', salt: 1, separation: 0, spacing: 1 }, structures: [{ structure: 'my:tower', weight: 1 }] }
}

// A flat world without settings of its own says "No key layers", as vanilla's does.
const clean = s => assert.deepEqual(s.log.split('\n').filter(l => /ERROR\]|blood trap/.test(l) && !/No key layers in MapLike/.test(l)), [])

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

  async features_too_far_from_their_chunk_are_refused () {
    // One offset reaches 16 blocks at most, so that only two of them leave the chunk's neighbours.
    const placed = (...far) => ({ feature: 'minecraft:flower_default', placement: [{ type: 'minecraft:in_square' }, ...far.map(x => ({ type: 'minecraft:offset', x, y: 0, z: 0 })), { type: 'minecraft:heightmap', heightmap: 'MOTION_BLOCKING' }, { type: 'minecraft:biome' }] })
    const s = fresh('packs-far'); pack(s.dir, 'first', { 'data/minecraft/worldgen/placed_feature/flower_default.json': placed(16, { type: 'minecraft:uniform', min_inclusive: 0, max_inclusive: 1 }) })
    await assert.rejects(start(s), /flower_default \(features\[\d+\]\[\d+\]\) has \[0, 32\]/)
    const t = fresh('packs-near'); pack(t.dir, 'first', { 'data/minecraft/worldgen/placed_feature/flower_default.json': placed({ type: 'minecraft:uniform', min_inclusive: 0, max_inclusive: 16 }) })
    await start(t); assert.equal((await t.stop()).code, 0)
  },

  async templates_of_a_pack_are_placed_and_reloaded () {
    const box = (name, more = {}) => template({ DataVersion: 5141, size: [1, 1, 1], entities: [], palette: [{ id: name }], blocks: [{ pos: [0, 0, 0], state: 0, ...more }] })
    const s = fresh('packs-place'); pack(s.dir, 'first', { 'data/my/structure/one.nbt': box('minecraft:gold_block'), 'data/my/structure/deep/chest.nbt': box('minecraft:chest', { nbt: { id: 'minecraft:chest', Items: [{ id: 'minecraft:apple', count: 7 }] } }) }); await start(s)
    const PLACED = /^Loaded template/; for (let n = 0; n < 200 && !/passed/.test(await s.say('execute if loaded 1 -50 1')); n++) { if (!n) await s.say('forceload add 0 0'); await sleep(50) }
    const all = async (...lines) => { for (const [line, want] of lines) { const said = await s.say(line); assert.match(said, want, `${line}: ${said}`) } }
    await all(['place template my:one 1 -50 1', PLACED], ['execute if block 1 -50 1 gold_block', /passed/], ['place template my:deep/chest 3 -50 3', PLACED], ['data get block 3 -50 3 Items', /count: 7/], ['place template my:two 5 -50 5', /no template|invalid/i])
    // Changed, new and gone after /reload, not before.
    pack(s.dir, 'first', { 'data/my/structure/one.nbt': box('minecraft:iron_block'), 'data/my/structure/two.nbt': box('minecraft:sponge') }); fs.unlinkSync(path.join(s.dir, 'world/datapacks/first/data/my/structure/deep/chest.nbt')); await s.say('reload')
    let said = ''; const till = Date.now() + 10000; while (!PLACED.test(said = await s.say('place template my:two 5 -50 5'))) { assert.ok(Date.now() < till, said); await sleep(50) }
    await all(['execute if block 5 -50 5 sponge', /passed/], ['place template my:one 1 -48 1', PLACED], ['execute if block 1 -48 1 iron_block', /passed/], ['execute if block 1 -50 1 gold_block', /passed/], ['place template my:deep/chest 3 -48 3', /no template|invalid/i])
    assert.equal((await s.stop()).code, 0); clean(s)
  },

  async a_world_as_high_as_it_gets () {
    // 254 sections, the most a pack may ask for. What grows, shines, is lived at and moves is right at the top as well.
    const high = { ambient_light: 0, coordinate_scale: 1, has_ceiling: false, has_skylight: true, has_ender_dragon_fight: false, height: 4064, logical_height: 4064, min_y: -2032, infiniburn: '#minecraft:infiniburn_overworld', monster_spawn_block_light_limit: 0, monster_spawn_light_level: 0, attributes: {}, timelines: '#minecraft:in_overworld', default_clock: 'minecraft:overworld' }
    const s = fresh('packs-high'); pack(s.dir, 'first', { 'data/minecraft/dimension_type/overworld.json': high }); await start(s)
    const all = async (...lines) => { for (const [line, want] of lines) assert.match(await s.say(line), want, line) }; const b = await join(s.port, 'Anna'); assert.equal(b.state, 'play', reason(b)); await until_(() => b.chunks.length > 30, 15000, 'chunks')
    await all(['gamerule random_tick_speed 4000', /4000/], ['forceload add 0 0', /./], ['setblock 1 2030 1 glowstone', /Changed/], ['setblock 5 2000 5 farmland[moisture=7]', /Changed/], ['setblock 5 2001 5 wheat', /Changed/], ['setblock 5 2003 5 glowstone', /Changed/], ['setblock 5 2000 6 water', /Changed/], ['setblock 9 1500 9 lodestone', /Changed/], ['setblock 9 -2032 10 gold_block', /Changed/], ['summon pig 3.5 2020 3.5 {NoGravity:1b,NoAI:1b,Tags:["high"]}', /Summoned/], ['setblock 1 2032 1 stone', /not loaded|outside|out of/i])
    const till = Date.now() + 10000; while (!/passed/.test(await s.say('execute if block 5 2001 5 wheat[age=7]'))) { assert.ok(Date.now() < till, 'the wheat does not grow'); await sleep(100) }
    b.close(); assert.equal((await s.stop()).code, 0); await start(s); const c = await join(s.port, 'Anna'); assert.equal(c.state, 'play', reason(c)); await until_(() => c.chunks.length > 30, 15000, 'chunks')
    await all(['execute if block 1 2030 1 glowstone', /passed/], ['execute if block 5 2001 5 wheat[age=7]', /passed/], ['execute if block 9 1500 9 lodestone', /passed/], ['execute if block 9 -2032 10 gold_block', /passed/], ['execute if entity @e[type=pig,tag=high]', /passed/], ['execute positioned 9 1400 9 run locate poi minecraft:lodestone', /\[9, /])
    c.close(); assert.equal((await s.stop()).code, 0); clean(s)
  },

  async a_start_with_a_broken_registry_is_refused () {
    const s = fresh('packs-refused'); pack(s.dir, 'first', { 'data/my/enchantment/bad.json': '{}' })
    await assert.rejects(start(s), /Failed to load datapacks, can't proceed with server load/)
    // The folder is not locked any more, and --safeMode leaves the packs out.
    await start(s, { args: ['--safeMode'] }); assert.match(await s.say('datapack list enabled'), /1 data pack/); assert.equal((await s.stop()).code, 0)
  },

  async a_packs_biome_brings_its_animals_and_monsters () {
    // One kind of animal for each form a number may have in a pack, and one monster.
    const COUNTS = {
      pig: { type: 'minecraft:constant', value: 2 }, sheep: { type: 'minecraft:uniform', min_inclusive: 1, max_inclusive: 3 }, cow: { type: 'minecraft:biased_to_bottom', min_inclusive: 1, max_inclusive: 4 },
      chicken: { type: 'very_biased_to_bottom', min_inclusive: 1, max_inclusive: 5 }, horse: { type: 'clamped', source: { type: 'uniform', min_inclusive: -2, max_inclusive: 9 }, min_inclusive: 1, max_inclusive: 3 },
      donkey: { type: 'clamped_normal', mean: 2, deviation: 1.5, min_inclusive: 1, max_inclusive: 4 }, llama: { type: 'trapezoid', min: 1, max: 5, plateau: 1 },
      rabbit: { type: 'weighted_list', distribution: [{ data: 1, weight: 1 }, { data: { type: 'uniform', min_inclusive: 2, max_inclusive: 4 }, weight: 2 }] }
    }
    const kinds = Object.keys(COUNTS); const MONSTERS = ['husk', 'camel_husk', 'parched']
    const s = fresh('packs-biome'); pack(s.dir, 'plains', {
      'data/minecraft/worldgen/biome/plains.json': {
        has_precipitation: true, temperature: 0.8, downfall: 0.4, effects: { water_color: '#3f76e4' }, carvers: [], features: [],
        attributes: { 'minecraft:gameplay/natural_mob_spawns': { spawn_costs: {}, spawns_by_category: { creature: kinds.map(type => ({ type, weight: 10, count: COUNTS[type] })), monster: [{ type: 'husk', weight: 1, count: { type: 'trapezoid', min: 1, max: 4, plateau: 1 } }] } } }
      }
    })
    const more = { 'level-seed': '1', 'generate-structures': 'false', 'view-distance': 12, 'simulation-distance': 12, gamemode: 'creative' }; await start(s, { type: 'single_biome_surface', more })
    const count = async what => Number(/Count: (\d+)/.exec(await s.say(`execute if entity @e[${what}]`))?.[1] ?? 0)
    // Only the pack's own: no other animal, no other monster.
    const strangers = () => count('type=!player,type=!item,type=!experience_orb,' + [...kinds, ...MONSTERS].map(k => `type=!${k}`).join(','))
    // The animals that come with new chunks. Which ones is a matter of the seed alone, and time stands still while they are counted:
    // once every chunk around a place is there, each run finds the same.
    const animals = async (who, x) => {
      const seen = {}; await s.say('tick freeze')
      for (let i = 0; i < 12 && Object.keys(seen).length < kinds.length; i++) {
        const at = x + i * 512; await s.say(`tp ${who} ${at} 120 0`)
        for (const dx of [-160, 0, 160]) for (const dz of [-160, 0, 160]) await until_(async () => /passed/.test(await s.say(`execute if loaded ${at + dx} 64 ${dz}`)), 30000, `the chunk at ${at + dx} ${dz}`)
        for (const kind of kinds) { const n = await count(`type=${kind},tag=!old,x=${at - 160},y=-64,z=-160,dx=320,dy=384,dz=320`); if (n) seen[kind] = (seen[kind] ?? 0) + n }
      }
      if (process.env.BMC_SHOW) console.log(x, JSON.stringify(seen))
      await s.say('tick unfreeze'); assert.deepEqual(kinds.filter(k => !seen[k]), [], 'kinds that never came'); assert.equal(await strangers(), 0)
    }
    // Nothing comes about a spectator.
    const night = async () => {
      await s.say('gamemode creative Paula'); await s.say('time set 18000'); await until_(async () => await count('type=husk') >= 3, 20000, 'husks')
      assert.equal(await strangers(), 0); await s.say('time set 1000'); await s.say('gamemode spectator Paula')
    }
    await s.say('gamerule advance_time false'); await s.say('time set 1000')
    const a = await join(s.port, 'Paula'); assert.equal(a.state, 'play', reason(a)); await s.say('gamemode spectator Paula')
    await animals('Paula', 1000); await night()
    for (const m of MONSTERS) await s.say(`kill @e[type=${m}]`)
    await s.say('tick freeze'); await sleep(200); await s.say('execute at Paula run tag @e[type=!player,type=!item,distance=..150] add old'); const old = await count('tag=old'); assert.ok(old > 0, 'nobody to keep')
    a.close(); assert.equal((await s.stop()).code, 0)
    await start(s); const b = await join(s.port, 'Paula'); assert.equal(b.state, 'play', reason(b))
    await until_(async () => await count('tag=old') >= old, 6000, `the ${old} of before`).catch(async e => { throw new Error(`${e.message}, ${await count('tag=old')} are there`) })
    assert.equal(await count('tag=old'), old); await animals('Paula', -9000); await night()
    b.close(); assert.equal((await s.stop()).code, 0)
  },

  async structures_of_a_pack_are_built () {
    // A hut high above every chunk, where nothing else is.
    const s = fresh('packs-structures'); pack(s.dir, 'huts', {
      'data/my/worldgen/structure/hut.json': { type: 'minecraft:jigsaw', biomes: '#minecraft:is_overworld', step: 'surface_structures', spawn_overrides: {}, start_pool: 'my:hut', size: 1, start_height: { absolute: 200 }, max_distance_from_center: 80, use_expansion_hack: false },
      'data/my/worldgen/template_pool/hut.json': { fallback: 'minecraft:empty', elements: [{ weight: 1, element: { element_type: 'minecraft:single_pool_element', location: 'minecraft:igloo/top', projection: 'rigid', processors: 'minecraft:empty' } }] },
      'data/my/worldgen/structure_set/huts.json': { structures: [{ structure: 'my:hut', weight: 1 }], placement: { type: 'minecraft:random_spread', spacing: 1, separation: 0, salt: 5 } }
    }); await start(s, { type: 'normal' })
    // Turned at random around its chunk's corner, a hut may stand in the next chunk: four chunks have all of the one between them.
    await s.say('forceload add 0 0 31 31'); let told
    await until_(async () => { told = await s.say('fill 0 200 0 31 212 31 minecraft:air'); return /filled \d+ block/.test(told) }, 40000, 'a hut').catch(e => { throw new Error(`${e.message}: ${told}`) })
    assert.equal((await s.stop()).code, 0)
  },

  /** Half a million blocks in templates take some 200 MB to read. With players there from the beginning, nothing else gives that back. */
  async what_reading_templates_took_is_given_back () {
    const held = s => Number(/VmRSS:\s+(\d+)/.exec(fs.readFileSync(`/proc/${s.pid}/status`, 'utf8'))[1]) / 1024
    const blocks = []; for (let k = 0; k < 20480; k++) blocks.push({ pos: [k % 32, Math.floor(k / 1024), Math.floor(k / 32) % 32], state: k * 7 % 3 % 2 })
    const big = template({ DataVersion: 5141, size: [32, 20, 32], entities: [], palette: [{ Name: 'minecraft:stone' }, { Name: 'minecraft:dirt' }], blocks }), files = { ...TOWERS }
    for (let k = 0; k < 25; k++) files[`data/my/structure/big_${k}.nbt`] = big
    const bare = fresh('packs-small'); pack(bare.dir, 'towers', TOWERS); const s = fresh('packs-big'); pack(s.dir, 'towers', files)
    await start(bare); const least = held(bare); await start(s); const much = held(s)
    assert.ok(much < least + 40, `${Math.round(much)} MB after the start, ${Math.round(least)} MB with one small template`)
    assert.equal((await s.stop()).code, 0); assert.equal((await bare.stop()).code, 0)
  },

  /** In one function the line after `/forceload` finds the chunk, and what comes after it still runs in order. */
  async a_function_finds_what_it_forced () {
    const s = fresh('packs-forced')
    // The blocks are there at once. The chunk only ticks later: vanilla's `if loaded` waits for the entities, which
    // `PersistentEntitySectionManager.tick` takes in, so within the function the answer is no.
    pack(s.dir, 'first', { 'data/my/function/far.mcfunction': 'forceload add 6400 0\nsetblock 6401 100 1 gold_block\nexecute if block 6401 100 1 gold_block run scoreboard players add gold seen 1\nforceload add 9600 0\nexecute if loaded 9601 100 1 run scoreboard players add early seen 1\nsetblock 9601 100 1 gold_block\nexecute if block 9601 100 1 gold_block run scoreboard players add gold seen 1\nscoreboard players add end seen 1\n' }); await start(s)
    await s.say('scoreboard objectives add seen dummy'); await s.say('function my:far')
    assert.match(await s.say('scoreboard players get end seen'), /\b1\b/); assert.match(await s.say('scoreboard players get gold seen'), /\b2\b/)
    assert.match(await s.say('scoreboard players get early seen'), /none is set|Can't get/)
    await until_(async () => /passed/.test(await s.say('execute if loaded 9601 100 1')), 10000, 'the chunk to tick'); assert.equal((await s.stop()).code, 0)
  },

  /** A pack's own advancements are earned by what a player does, once, with their reward; `/reload` brings new ones into play. */
  async advancements_of_a_pack_are_earned () {
    const holds = item => ({ criteria: { it: { trigger: 'minecraft:inventory_changed', conditions: { items: [{ items: `minecraft:${item}` }] } } }, rewards: { function: `my:for_${item}` } })
    const files = item => ({ [`data/my/advancement/${item}.json`]: holds(item), [`data/my/function/for_${item}.mcfunction`]: `scoreboard players add @s ${item} 1\n` })
    const s = fresh('packs-earned'); pack(s.dir, 'first', files('apple')); await start(s)
    for (const o of ['apple', 'carrot']) await s.say(`scoreboard objectives add ${o} dummy`)
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    const paid = async (item, times) => { const said = await s.say(`scoreboard players get Rita ${item}`); return times ? new RegExp(`\\b${times}\\b`).test(said) : /none|Can't get/.test(said) }
    const has = async (id, yes) => assert.match(await s.say(`execute if entity @a[advancements={my:${id}=true}]`), yes ? /passed/ : /failed/, id)
    await s.say('give Rita carrot'); await sleep(300); await has('apple', false); assert.ok(await paid('apple', 0), 'nothing for a carrot')
    await s.say('give Rita apple'); await until_(() => paid('apple', 1), 3000, 'the reward for an apple'); await has('apple', true)
    pack(s.dir, 'first', files('carrot')); await s.say('clear Rita'); await s.say('reload')
    await until_(async () => /passed|failed/.test(await s.say('execute if entity @a[advancements={my:carrot=false}]')), 5000, 'the new one')
    // Taken again after the reload: the new one is earned, the old one is done and pays nothing more.
    await s.say('give Rita apple'); await s.say('give Rita carrot'); await until_(() => paid('carrot', 1), 3000, 'the reward for a carrot')
    await sleep(300); await has('carrot', true); await has('apple', true); assert.ok(await paid('apple', 1), 'the apple pays once'); assert.ok(await paid('carrot', 1), 'the carrot pays once')
    b.close(); assert.equal((await s.stop()).code, 0)
    // Vanilla too says this of a flat world without settings.
    assert.doesNotMatch(s.log.replace(/.*No key layers in MapLike.*/g, ''), /ERROR/)
  },

  /** A pack's own advancement: given by command with its reward, asked for by a selector, kept over `/reload`, which knows new ones, and over a restart. */
  async advancements_of_a_pack () {
    // Roots must have a background, others may not.
    const one = (title, more = {}) => ({ display: { title, description: 'x', icon: { id: 'minecraft:stone' }, ...(more.parent ? {} : { background: 'minecraft:gui/advancements/backgrounds/stone' }) }, criteria: { hand: { trigger: 'minecraft:impossible' } }, ...more })
    const s = fresh('packs-advancements'); const files = { 'data/my/advancement/one.json': one('First', { rewards: { experience: 7, function: 'my:prize' } }), 'data/my/function/prize.mcfunction': 'scoreboard players add @s prize 1\n' }
    pack(s.dir, 'first', files); await start(s); await s.say('scoreboard objectives add prize dummy')
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    const has = async (id, yes = true) => assert.match(await s.say(`execute if entity @a[advancements={${id}=true}]`), yes ? /passed/ : /failed/, id)
    await has('my:one', false); assert.match(await s.say('advancement grant Rita only my:one'), /Granted the advancement \[First\] to Rita/); await has('my:one')
    await until_(async () => /\b1\b/.test(await s.say('scoreboard players get Rita prize')), 3000, 'the reward')
    assert.match(await s.say('advancement grant Rita only my:one'), /already|Couldn't/); assert.match(await s.say('advancement grant Rita only my:two'), /Unknown|Can't find|HERE/)
    pack(s.dir, 'first', { ...files, 'data/my/advancement/two.json': one('Second', { parent: 'my:one' }) }); await s.say('reload')
    await until_(async () => /Granted/.test(await s.say('advancement grant Rita only my:two')), 5000, 'the new one'); await has('my:one'); await has('my:two')
    assert.match(await s.say('scoreboard players get Rita prize'), /\b1\b/); b.close(); assert.equal((await s.stop()).code, 0)
    await start(s); const c = await join(s.port, 'Rita'); await until_(async () => /passed/.test(await s.say('execute if entity @a')), 3000, 'Rita'); await has('my:one'); await has('my:two')
    assert.match(await s.say('advancement revoke Rita everything'), /Revoked/); await has('my:one', false); c.close(); assert.equal((await s.stop()).code, 0)
  },

  /** Slot sources of a pack by name and by tag, and its predicates in item predicates of commands. */
  async slot_sources_of_a_pack () {
    const range = (slots, source = 'this') => ({ type: 'minecraft:slot_range', source, slots })
    const s = fresh('packs-slots'); pack(s.dir, 'first', {
      'data/my/slot_source/second.json': range('hotbar.1'), 'data/my/slot_source/third.json': range('hotbar.2'), 'data/my/slot_source/theirs.json': range('hotbar.1', 'container'), 'data/my/tags/slot_source/both.json': { values: ['my:second', 'my:third'] },
      'data/my/tags/item/gems.json': { values: ['minecraft:diamond'] }
    }); await start(s)
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b)); await until_(async () => /passed/.test(await s.say('execute if entity @a')), 3000, 'Rita')
    await s.say('item replace entity Rita hotbar.1 with diamond 5')
    const count = async (source, what = '*') => await s.say(`execute as Rita if items entity Rita ${source} ${what}`)
    // What fails under `execute as` says nothing.
    // `this` is who runs the command, and the console is nobody.
    assert.match(await s.say('execute if items entity Rita my:second *'), /failed/); assert.match(await s.say('execute if items entity Rita my:theirs *'), /passed.*5/)
    assert.match(await count('hotbar.1'), /passed.*5/); assert.match(await count('my:second'), /passed.*5/); assert.equal(await count('my:third'), '')
    assert.match(await count('my:second', '#my:gems'), /passed/); assert.equal(await count('my:second', 'stone'), '')
    assert.match(await count('{type:"minecraft:group",terms:["my:third","my:second"]}'), /passed/); assert.match(await count('my:none'), /HERE/)
    // Those of a tag, one after the other; alone a tag is no source.
    const both = '{type:"minecraft:group",terms:"#my:both"}'
    assert.match(await count(both), /passed.*5/); assert.equal(await count(both, 'stone'), ''); assert.match(await count('#my:both'), /HERE/)
    pack(s.dir, 'first', { 'data/my/slot_source/second.json': range('hotbar.2'), 'data/my/slot_source/third.json': range('hotbar.1') }); await s.say('reload')
    await until_(async () => /passed.*5/.test(await count('my:third')), 5000, 'the new sources'); assert.equal(await count('my:second'), '')
    b.close(); assert.equal((await s.stop()).code, 0)
  },

  // Vanilla's enchantments change nobody's waypoint range; those of a pack may.
  async an_enchantment_hides_from_the_locator_bar () {
    const hide = { 'data/my/enchantment/hide.json': {
      description: 'Hide', supported_items: '#minecraft:enchantable/armor', weight: 1, max_level: 1, min_cost: { base: 1, per_level_above_first: 0 }, max_cost: { base: 9, per_level_above_first: 0 }, anvil_cost: 1, slots: ['armor'],
      effects: { 'minecraft:attributes': [{ id: 'my:hide', attribute: 'minecraft:waypoint_transmit_range', amount: -1, operation: 'add_multiplied_total' }] }
    } }
    const s = fresh('packs-hide'); pack(s.dir, 'first', hide); await start(s)
    const [ann, ben] = [await join(s.port, 'Ann'), await join(s.port, 'Ben')]
    // The first byte: 0 there, 1 gone, 2 elsewhere.
    const bar = () => ann.packets.filter(p => p.state === 'play' && p.name === 'waypoint').map(p => p.payload[0]).filter(k => k !== 2)
    await until_(async () => /passed/.test(await s.say('execute if entity Ben')), 5000, 'Ben')
    await until_(async () => { await s.say('tp Ben ~ ~ ~1'); await s.say('execute at Ben run tp Ben ~ ~ ~0.5'); return bar().join() === '0' }, 5000, 'Ben on the bar')
    await s.say('item replace entity Ben armor.head with leather_helmet'); await sleep(200); assert.equal(bar().join(), '0')
    await s.say('item replace entity Ben armor.head with leather_helmet[enchantments={"my:hide":1}]'); await until_(() => bar().join() === '0,1', 3000, 'Ben to be hidden')
    // In the hand it does nothing.
    await s.say('item replace entity Ben armor.head with air'); await until_(() => bar().join() === '0,1,0', 3000, 'Ben again')
    await s.say('item replace entity Ben weapon.mainhand with leather_helmet[enchantments={"my:hide":1}]'); await sleep(200); assert.equal(bar().join(), '0,1,0')
    ann.close(); ben.close(); assert.equal((await s.stop()).code, 0)
  },

  /** A dimension type of a pack: another height, other blocks that burn for ever (a tag, a list or one block) and a fixed light for monsters. */
  async a_dimension_type_of_a_pack () {
    const kind = burns => ({ 'data/minecraft/dimension_type/overworld.json': {
      ambient_light: 0, attributes: {}, coordinate_scale: 1, default_clock: 'minecraft:overworld', has_ceiling: false, has_ender_dragon_fight: false, has_skylight: true, min_y: 0, height: 256, logical_height: 256,
      infiniburn: burns, monster_spawn_block_light_limit: 15, monster_spawn_light_level: { type: 'minecraft:constant', value: 15 }, timelines: '#minecraft:in_overworld'
    } })
    await Promise.all([['tag', '#my:soft'], ['list', ['minecraft:clay', 'minecraft:stone']], ['one', 'minecraft:stone']].map(async ([name, burns]) => {
      const s = fresh(`packs-kind-${name}`); pack(s.dir, 'first', { ...kind(burns), 'data/my/tags/block/soft.json': { values: ['minecraft:stone'] } }); await start(s)
      await s.say('forceload add 0 0'); await s.say('gamerule minecraft:fire_spread_radius_around_player -1')
      await until_(async () => /passed/.test(await s.say('execute if loaded 1 100 1')), 5000, 'the chunk')
      assert.match(await s.say('setblock 1 -1 1 stone'), /not loaded|outside|Could not|out of/i); assert.match(await s.say('setblock 1 255 1 stone'), /Changed/); assert.match(await s.say('setblock 1 256 1 stone'), /not loaded|outside|Could not|out of/i)
      // Old fire goes out within 40 ticks, except on what burns for ever; netherrack does not here.
      for (const [x, what] of [[1, 'stone'], [5, 'netherrack']]) { await s.say(`setblock ${x} 99 1 ${what}`); assert.match(await s.say(`setblock ${x} 100 1 fire[age=10]`), /Changed/) }
      await until_(async () => /passed/.test(await s.say('execute if block 5 100 1 air')), 5000, 'the fire on netherrack to go out')
      await sleep(2200); assert.match(await s.say('execute if block 1 100 1 fire'), /passed/, name)
      assert.equal((await s.stop()).code, 0)
    }))
  },

  /** The three dimensions with types of a pack under names of their own: heights, scale and what is said of them are the type's, their names stay. After a restart too. */
  async the_three_with_types_of_a_pack () {
    const type = (min_y, height, more = {}) => ({ ambient_light: 0, attributes: {}, coordinate_scale: 1, has_ceiling: false, has_ender_dragon_fight: false, has_skylight: true, min_y, height, logical_height: height,
      infiniburn: '#minecraft:infiniburn_overworld', monster_spawn_block_light_limit: 0, monster_spawn_light_level: 7, ...more })
    const flat = (type, block) => ({ type, generator: { type: 'minecraft:flat', settings: { biome: 'minecraft:plains', layers: [{ block, height: 3 }] } } })
    const s = fresh('packs-types'); pack(s.dir, 'first', {
      'data/my/dimension_type/high.json': type(32, 512, { default_clock: 'minecraft:overworld' }), 'data/my/dimension_type/low.json': type(-128, 64, { coordinate_scale: 4 }),
      'data/minecraft/dimension/overworld.json': flat('my:high', 'minecraft:gold_block'), 'data/minecraft/dimension/the_nether.json': flat('my:low', 'minecraft:iron_block')
    }); await start(s)
    const holds = async () => {
      for (const [level, low, high, block] of [['overworld', 32, 543, 'gold_block'], ['the_nether', -128, -65, 'iron_block'], ['the_end', 0, 255, null]]) {
        const at = async line => await s.say(`execute in minecraft:${level} run ${line}`)
        await at('forceload add 0 0'); await until_(async () => /passed/.test(await at(`execute if loaded 1 ${low} 1`)), 8000, level)
        if (block) { assert.match(await at(`execute if block 1 ${low} 1 ${block}`), /passed/, level); assert.match(await at(`execute if block 1 ${low + 3} 1 air`), /passed/, level) }
        assert.match(await at(`setblock 1 ${high} 1 stone`), /Changed|Could not set/); assert.match(await at(`execute if block 1 ${high} 1 stone`), /passed/, level)
        for (const y of [low - 1, high + 1]) assert.match(await at(`setblock 1 ${y} 1 stone`), /not loaded|outside|out of/i, `${level} ${y}`)
      }
    }
    await holds()
    const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b)); await until_(async () => /passed/.test(await s.say('execute if entity @a')), 5000, 'Rita')
    assert.match(await s.say('execute as Rita at Rita if dimension minecraft:overworld'), /passed/)
    await s.say('execute in minecraft:the_nether run tp Rita 5 -100 5'); await until_(async () => /passed/.test(await s.say('execute as Rita at Rita if dimension minecraft:the_nether')), 5000, 'the nether')
    b.close(); await until_(async () => /failed/.test(await s.say('execute if entity @a')), 5000, 'Rita to go')
    assert.equal((await s.stop()).code, 0); await start(s, { keep: true }); await holds()
    const c = await join(s.port, 'Rita'); await until_(async () => /passed/.test(await s.say('execute as Rita at Rita if dimension minecraft:the_nether')), 5000, 'Rita where they left')
    c.close(); assert.equal((await s.stop()).code, 0)
  },

  /** ClampedInt with a source beside its ends: mcpack hands it on as vanilla writes it, with the ends the wrong way round (9 to 4). It is a 4 all the same. */
  async a_spawn_count_beside_its_ends () {
    const s = fresh('packs-beside'); const of = (type, count) => [{ type, weight: 1, count }]
    pack(s.dir, 'counts', { 'data/minecraft/worldgen/biome/plains.json': {
      temperature: 0.8, downfall: 0.4, has_precipitation: true, effects: { water_color: '#3f76e4' }, carvers: [], features: [],
      attributes: { 'minecraft:gameplay/natural_mob_spawns': { modifier: 'overlay', argument: { spawn_costs: {}, spawns_by_category: {
        monster: of('minecraft:husk', { type: 'minecraft:weighted_list', distribution: [{ weight: 1, data: { type: 'minecraft:clamped', source: 9, min_inclusive: 2, max_inclusive: 4 } }] }) } } } } } })
    await start(s); await s.say('time set midnight'); await s.say('difficulty normal'); const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    const count = async type => Number(/count: (\d+)/i.exec(await s.say(`execute if entity @e[type=${type}]`))?.[1] ?? 0)
    await until_(async () => await count('husk') >= 4, 20000, 'the husks'); assert.equal(await count('zombie') + await count('spider') + await count('creeper'), 0)
    b.close(); assert.equal((await s.stop()).code, 0)
  },

  /** Dimensions of a pack beside the three: commands, players, saving, a kill, and the pack gone and back. */
  async dimensions_of_a_pack () {
    const flat = (type, block) => ({ type, generator: { type: 'minecraft:flat', settings: { biome: 'minecraft:plains', layers: [{ block, height: 3 }] } } })
    const s = fresh('packs-dimensions'); pack(s.dir, 'first', {
      'data/my/dimension_type/deep.json': { ambient_light: 0, attributes: {}, coordinate_scale: 2, has_ceiling: false, has_ender_dragon_fight: false, has_skylight: true, min_y: -320, height: 640, logical_height: 640,
        infiniburn: '#minecraft:infiniburn_overworld', monster_spawn_block_light_limit: 0, monster_spawn_light_level: 7 },
      'data/my/dimension/hall.json': flat('my:deep', 'minecraft:gold_block'),
      'data/my/dimension/far/noise.json': { type: 'minecraft:overworld', generator: { type: 'minecraft:noise', settings: 'minecraft:overworld', biome_source: { type: 'minecraft:multi_noise', preset: 'minecraft:overworld' } } }
    }); await start(s)
    const at = async (level, line) => await s.say(`execute in ${level} run ${line}`), is = async (level, what, want = /passed/) => assert.match(await at(level, `execute if block ${what}`), want, `${level} ${what}`)
    const opened = async () => { for (const l of ['my:hall', 'my:far/noise']) await until_(async () => /passed/.test(await at(l, 'execute if loaded 1 0 1')), 15000, l) }
    for (const l of ['my:hall', 'my:far/noise']) assert.match(await at(l, 'forceload add 0 0'), /chunk/, l)
    await opened()
    await is('my:hall', '1 -320 1 gold_block'); await is('my:hall', '1 -317 1 air'); await is('my:far/noise', '1 -64 1 bedrock'); await is('minecraft:overworld', '1 -61 1 grass_block', /passed|not loaded|failed/)
    assert.match(await at('my:hall', 'setblock 1 319 1 diamond_block'), /Changed/); assert.match(await at('my:far/noise', 'setblock 1 200 1 emerald_block'), /Changed/)
    assert.match(await at('my:hall', 'summon armor_stand 3 -316 3 {Tags:["kept"]}'), /Summoned/)
    // A player hears of all of them, goes there, and is there again after a restart.
    let b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b))
    const there = async level => await until_(async () => /passed/.test(await s.say(`execute as Rita at Rita if dimension ${level}`)), 8000, level)
    await there('minecraft:overworld'); await at('my:hall', 'tp Rita 5 -316 5'); await there('my:hall')
    assert.match(await s.say('execute as Rita at Rita if block ~ -320 ~ gold_block'), /passed/)
    await s.say('gamemode creative Rita'); await at('my:hall', 'spawnpoint Rita 7 -317 7')
    const gone = async () => { b.close(); await until_(async () => /failed/.test(await s.say('execute if entity @a')), 5000, 'Rita to go') }
    await gone(); assert.equal((await s.stop()).code, 0)
    const folder = l => path.join(s.dir, 'world/dimensions', l), regions = l => fs.readdirSync(path.join(folder(l), 'region')).filter(f => f.endsWith('.mca')).map(f => fs.statSync(path.join(folder(l), 'region', f)).size)
    assert(regions('my/hall').length && regions('my/far/noise').length)
    const kept = async () => {
      await opened(); await is('my:hall', '1 319 1 diamond_block'); await is('my:far/noise', '1 200 1 emerald_block'); await is('my:hall', '1 -320 1 gold_block')
      await until_(async () => /passed/.test(await at('my:hall', 'execute positioned 3 -316 3 if entity @e[tag=kept,distance=..3]')), 5000, 'the armor stand')
    }
    await start(s, { keep: true }); await kept(); b = await join(s.port, 'Rita'); await there('my:hall')
    // Killed: what was saved is there.
    assert.match(await at('my:far/noise', 'setblock 2 201 2 emerald_block'), /Changed/); assert.match(await s.say('save-all flush'), /Saved/)
    s.proc.kill('SIGKILL'); await s.exited; b.close(); await start(s, { keep: true }); await kept(); await is('my:far/noise', '2 201 2 emerald_block'); assert.equal((await s.stop()).code, 0)
    // Without the pack: no such dimension, whoever was there comes to the overworld, and the folders stay as they are.
    const all = d => fs.readdirSync(d, { recursive: true, withFileTypes: true }).filter(e => e.isFile()).map(e => path.join(e.parentPath ?? e.path, e.name)).sort().map(f => f + ' ' + fs.readFileSync(f).toString('base64').length + ' ' + fs.statSync(f).mtimeMs).join('\n')
    const before = all(folder('my')), home = path.join(s.dir, 'world/datapacks/first'), away = path.join(s.dir, 'first-away')
    fs.renameSync(home, away); await start(s, { keep: true })
    assert.match(await at('my:hall', 'seed'), /Unknown dimension/); b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b)); await there('minecraft:overworld'); await gone(); assert.equal((await s.stop()).code, 0)
    assert.equal(all(folder('my')), before)
    // And back.
    fs.renameSync(away, home); await start(s, { keep: true }); await s.say('datapack enable "file/first"'); assert.equal((await s.stop()).code, 0)
    await start(s, { keep: true }); await kept()
    // Where they come back to was kept while the level was away.
    b = await join(s.port, 'Rita'); await until_(async () => /my:hall/.test(await s.say('data get entity Rita respawn')), 5000, 'their spawn in the hall'); await gone(); assert.equal((await s.stop()).code, 0)
  },

  /** Portals, the border, weather and a new life in a dimension of a pack; /reload adds none, and a damaged one stops the start. */
  async life_in_a_dimension_of_a_pack () {
    const flat = { type: 'minecraft:overworld', generator: { type: 'minecraft:flat', settings: { biome: 'minecraft:plains', layers: [{ block: 'minecraft:gold_block', height: 3 }] } } }
    const s = fresh('packs-life'); pack(s.dir, 'first', { 'data/my/dimension/hall.json': flat }); await start(s)
    const at = async (level, line) => await s.say(`execute in ${level} run ${line}`), yes = async (level, what) => /passed/.test(await at(level, `execute if ${what}`))
    // Only at the start, as in vanilla.
    pack(s.dir, 'first', { 'data/my/dimension/later.json': flat }); await s.say('reload'); await sleep(1500); assert.match(await at('my:later', 'seed'), /Unknown dimension/)
    // Each level has a border of its own; the weather is the world's.
    await at('my:hall', 'worldborder set 1000'); assert.match(await at('my:hall', 'worldborder get'), /1000 /); assert.match(await at('minecraft:overworld', 'worldborder get'), /59999968/)
    await at('my:hall', 'weather rain'); for (const l of ['my:hall', 'minecraft:overworld']) await until_(() => yes(l, 'predicate {type:"minecraft:weather_check",raining:true}'), 8000, `rain in ${l}`)
    const p = await enter(s, 'Rita'), inside = async level => { await until_(() => String(p.dimension).includes(level), 8000, level); await until_(async () => /passed/.test(await s.say(`execute as Rita at Rita if dimension ${level}`)), 3000, level) }
    await s.say('gamerule immediate_respawn false'); await s.say('gamemode creative Rita'); await at('my:hall', 'forceload add 0 0'); await until_(() => yes('my:hall', 'loaded 8 0 8'), 8000, 'the hall')
    const hall = async () => { await at('my:hall', 'tp Rita 8.5 -61 8.5'); await inside('my:hall'); await sleep(1000) }
    await hall(); await at('my:hall', 'spawnpoint Rita 8 -61 8')
    // Killed, they come back where their spawn is.
    await at('minecraft:overworld', 'tp Rita 0 -60 0'); await inside('minecraft:overworld'); await s.say('kill Rita'); await until_(() => p.dead, 3000, 'the end'); await p.respawn(); await inside('my:hall'); await sleep(1000)
    // A nether portal leads to the Nether, one to the End there.
    await at('my:hall', 'fill 2 -62 2 5 -58 2 obsidian'); await at('my:hall', 'fill 3 -61 2 4 -59 2 nether_portal[axis=x] strict'); assert(await yes('my:hall', 'block 3 -60 2 nether_portal'))
    await at('my:hall', 'tp Rita 4.0 -61 2.5'); await inside('minecraft:the_nether')
    await hall(); await at('my:hall', 'setblock 8 -61 8 end_portal'); await inside('minecraft:the_end')
    p.close(); assert.equal((await s.stop()).code, 0)
    await start(s, { keep: true }); assert.match(await at('my:hall', 'worldborder get'), /1000 /); assert.match(await at('minecraft:overworld', 'worldborder get'), /59999968/); assert.match(await at('my:later', 'seed'), /Seed/)
    await until_(() => yes('my:hall', 'loaded 8 0 8'), 8000, 'what was forced'); assert.equal((await s.stop()).code, 0)
    // Damaged: the start stops with a reason, and nothing in the level's folder is touched.
    const region = path.join(s.dir, 'world/dimensions/my/hall/region'), sizes = () => fs.readdirSync(region).map(f => f + fs.statSync(path.join(region, f)).mtimeMs).join()
    const before = sizes(); assert(before)
    for (const bad of ['{', { type: 'my:nowhere', generator: flat.generator }, { type: 'minecraft:overworld', generator: { type: 'minecraft:nothing' } }]) {
      pack(s.dir, 'first', { 'data/my/dimension/hall.json': bad }); await assert.rejects(start(s, { keep: true }), /Failed to load datapacks|my:hall|my:nowhere/); assert.equal(sizes(), before)
    }
    pack(s.dir, 'first', { 'data/my/dimension/hall.json': flat }); await start(s, { keep: true }); assert.match(await at('my:hall', 'seed'), /Seed/); assert.equal((await s.stop()).code, 0)
  },

  async a_pack_can_be_made () {
    const s = fresh('packs-made'); await start(s)
    assert.match(await s.say('datapack create mine "My pack"'), /Created/)
    assert.ok(fs.existsSync(path.join(s.dir, 'world/datapacks/mine/data'))); assert.equal(JSON.parse(fs.readFileSync(path.join(s.dir, 'world/datapacks/mine/pack.mcmeta'))).pack.description, 'My pack')
    assert.match(await s.say('datapack create mine "Again"'), /already/)
    assert.match(await s.say('datapack list available'), /mine/); assert.equal((await s.stop()).code, 0)
  },

  async structures_and_templates_of_packs_are_in_the_world () {
    const s = fresh('packs-towers'); pack(s.dir, 'towers', TOWERS)
    const at = async (x, y, z, block, there, on = s) => {
      await on.say(`forceload add ${x} ${z}`); let said = ''
      for (let n = 0; n < 200 && !/passed|failed/.test(said); n++) { said = await on.say(`execute if block ${x} ${y} ${z} minecraft:${block}`); if (/not loaded/.test(said)) await sleep(50) }
      assert.match(said, there ? /passed/ : /failed/, `${block} at ${x} ${y} ${z}`)
    }
    const more = { 'level-type': 'minecraft\\:normal' }; await start(s, { more })
    for (const [x, z] of [[0, 0], [16, 0], [-32, 48]]) { await at(x, 199, z, 'diamond_block', true); await at(x, 200, z, 'short_grass', true); await at(x + 1, 199, z, 'air', true) }
    assert.equal((await s.stop()).code, 0)
    // What is saved is read again, and new chunks have theirs.
    await start(s, { more }); await at(0, 199, 0, 'diamond_block', true); await at(160, 199, 160, 'diamond_block', true); assert.equal((await s.stop()).code, 0)
    // `generate-structures` is for new worlds: this one keeps what it was made with, and one made without has none.
    const none = { ...more, 'generate-structures': 'false' }
    await start(s, { more: none }); await at(160, 199, 160, 'diamond_block', true); await at(320, 199, 320, 'diamond_block', true)
    assert.doesNotMatch(s.log, /ERROR/); assert.equal((await s.stop()).code, 0)
    const bare = fresh('packs-no-towers'); pack(bare.dir, 'towers', TOWERS); await start(bare, { more: none }); await at(0, 199, 0, 'diamond_block', false, bare)
    assert.doesNotMatch(bare.log, /ERROR/); assert.equal((await bare.stop()).code, 0)
  }
}
await runTests(tests, { limit: 60000 })
