#!/usr/bin/env node
// What players meet seldom and no other test runs: node pkg/bmc/testing/seldom.mjs [test ...]
// Each expected value names the class of vanilla that says so.
import assert from 'assert/strict'
import { sleep } from './server.mjs'
import { runTests, until_ } from './client.mjs'
import { open, enter } from './field.mjs'

const yes = t => /passed/i.test(t)
/** A field nobody else changes: chunks around 0,0 are loaded, no mobs come by themselves. */
async function field (name, props = {}) {
  const s = await open('seldom-' + name, undefined, false, props)
  await s.all([['forceload add -32 -32 47 47', /./], ['gamerule spawn_mobs false', /./]])
  s.is = async (what, ms = 0) => { if (!ms) return yes(await s.say('execute if ' + what)); await until_(() => s.is(what), ms, what) }
  s.look = async (who, at) => (await s.say(`data get entity ${who} ${at}`)).replace(/^.*?data: /s, '')
  s.end = async () => { const t = Date.now(), r = await s.stop(); assert.equal(r.code, 0, `the stop, after ${Date.now() - t} ms: ${s.log.slice(-500)}`) }
  /** The game runs so many ticks as fast as it can. */
  s.sprint = async ticks => { await s.say('tick sprint ' + ticks); await until_(async () => !/sprinting/i.test(await s.say('tick query')), 20000, 'the end of the sprint') }
  return s
}
const at = (x, y, z) => ({ x, y, z })
/** ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM. */
const RELEASE = 6

const tests = {
  /** SnowGolem.aiStep: SNOW_GOLEM_MELTS of the biome's attributes burns it for 1. */
  async golem_melts () {
    const s = await field('melts')
    await s.all([['fillbiome 16 -64 16 31 -50 31 desert', /./], ['summon snow_golem 24 -60 24 {Tags:["hot"],NoAI:1b}', /Summoned/], ['summon snow_golem 4 -60 4 {Tags:["cool"]}', /Summoned/]])
    await s.is('entity @e[tag=hot]'); await until_(async () => !await s.is('entity @e[tag=hot]'), 15000, 'the end of the golem in the desert')
    assert.ok(await s.is('entity @e[tag=cool]')); await s.end()
  },

  /** FallingBlockEntity.causeFallDamage: an anvil that falls 30 blocks is always damaged (0.05 + 30 * 0.05 > 1). */
  async anvil_wears () {
    const s = await field('anvil')
    await s.all([['setblock 8 -30 8 anvil', /Changed/]])
    await s.is('block 8 -60 8 chipped_anvil', 8000); await s.end()
  },

  /** VillagerType.byBiome in finalizeSpawn, for villagers and their zombies; Rabbit.getRandomRabbitVariant: white or splotched in snow, gold in the desert. */
  async kinds_by_biome () {
    const s = await field('kinds')
    await s.all([['fillbiome 16 -64 16 31 -50 31 desert', /./], ['fillbiome -32 -64 16 -17 -50 31 snowy_plains', /./]])
    for (const [x, name] of [[24, 'desert'], [-24, 'snow']]) for (const kind of ['villager', 'zombie_villager']) {
      // Without data only: SummonCommand leaves finalizeSpawn out for a mob that is described.
      await s.say(`summon ${kind} ${x} -60 24`)
      assert.match(await s.look(`@e[type=${kind},x=${x},y=-60,z=24,distance=..6,limit=1]`, 'VillagerData.type'), new RegExp(`minecraft:${name}`), `${kind} in ${name}`)
    }
    for (let i = 0; i < 12; i++) await s.all([['summon rabbit 24 -60 24', /Summoned/], ['summon rabbit -24 -60 24', /Summoned/]])
    const colours = async x => [...new Set([...(await s.say(`execute as @e[type=rabbit,x=${x},y=-60,z=24,distance=..12] run data get entity @s RabbitType`)).matchAll(/data: (\d+)/g)].map(m => Number(m[1])))].sort()
    assert.deepEqual(await colours(24), [4]); const w = await colours(-24)
    assert.ok(w.length && w.every(c => c === 1 || c === 3), 'rabbits in snow: ' + w)
    await s.end()
  },

  /** Wolf.actuallyHurt: armour of a wolf takes the blow, the wolf none. */
  async wolf_armour () {
    const s = await field('wolf')
    await s.all([['summon wolf 4 -60 4 {Tags:["w"],NoAI:1b,Health:8f,equipment:{body:{id:"minecraft:wolf_armor",count:1}}}', /Summoned/], ['damage @e[tag=w,limit=1] 5 mob_attack', /./]])
    await sleep(200)
    assert.match(await s.look('@e[tag=w,limit=1]', 'Health'), /^8(\.0)?f/)
    assert.match(await s.look('@e[tag=w,limit=1]', 'equipment.body'), /"minecraft:damage": 5/); await s.end()
  },

  /** Witch.aiStep: burning, it takes a potion of fire resistance into its hand (15 in 100 each tick). */
  async witch_drinks () {
    const s = await field('witch')
    await s.all([['summon witch 4 -60 4 {Tags:["w"],Fire:2000s}', /Summoned/]])
    // Hurt, it may take one of healing first (5 in 100).
    await until_(async () => /fire_resistance/.test(await s.look('@e[tag=w,limit=1]', 'equipment')), 15000, 'a bottle against fire in the hand of the witch'); await s.end()
  },

  /** Fox.FoxEatBerriesGoal: it goes to glow berries and picks them. */
  async fox_picks_berries () {
    const s = await field('fox')
    await s.all([['time set 13000', /./], ['setblock 4 -59 4 stone', /Changed/], ['setblock 4 -60 4 cave_vines[berries=true]', /Changed/], ['summon fox 3.5 -60 3.5 {Tags:["f"]}', /Summoned/]])
    // MoveToBlockGoal looks around every 200 to 400 ticks.
    for (let i = 0; i < 8 && !await s.is('block 4 -60 4 cave_vines[berries=false]'); i++) await s.sprint(500)
    assert.ok(await s.is('block 4 -60 4 cave_vines[berries=false]'), 'the berries are still there'); await s.end()
  },

  /** Bee.BeeEnterHiveGoal: with nectar a bee finds a hive by its point of interest and goes in. */
  async bee_goes_home () {
    const s = await field('bee')
    await s.all([['time set noon', /./], ['setblock 8 -59 8 beehive', /Changed/], ['summon bee 5 -58 5 {HasNectar:1b}', /Summoned/]])
    await until_(async () => await s.count('@e[type=bee]') === 0, 20000, 'the bee in its hive')
    assert.match(await s.say('data get block 8 -59 8 bees'), /minecraft:bee/); await s.end()
  },

  /** EnderMan.EndermanLeaveBlockGoal: it puts down what it carries (one in 2000 each tick). */
  async enderman_lays_down () {
    const s = await field('enderman')
    await s.all([['time set midnight', /./], ['gamerule advance_time false', /./], ['summon enderman 4 -60 4 {Tags:["e"],carriedBlockState:{id:"minecraft:melon"},PersistenceRequired:1b}', /Summoned/]])
    const melon = async () => /melon/.test(await s.look('@e[tag=e,limit=1]', 'carriedBlockState'))
    assert.ok(await melon(), 'it came without the melon')
    for (let i = 0; i < 12 && await melon(); i++) await s.sprint(3000)
    assert.ok(await s.is('entity @e[tag=e]') && !await melon(), 'it still has the melon')
    assert.match(await s.say('fill -32 -60 -32 47 -59 47 air replace melon'), /filled 1 block/); await s.end()
  },

  /** EyeblossomBlock.randomTick, TurtleEggBlock.randomTick, CauldronBlock.handlePrecipitation, DaylightDetectorBlock.updateSignalStrength. */
  async by_the_sky () {
    const s = await field('sky')
    await s.all([['fillbiome 16 -64 16 31 -50 31 snowy_plains', /./], ['setblock 24 -60 24 cauldron', /Changed/], ['setblock 2 -60 2 closed_eyeblossom', /Changed/], ['setblock 6 -61 6 sand', /Changed/], ['setblock 6 -60 6 turtle_egg[eggs=1]', /Changed/],
      ['setblock 10 -60 10 daylight_detector', /Changed/], ['time set noon', /./]])
    await s.is('block 10 -60 10 daylight_detector[power=15]', 5000)
    await s.all([['time set 14000', /./], ['weather rain', /./], ['gamerule random_tick_speed 400', /./]])
    await s.is('block 2 -60 2 open_eyeblossom', 8000)
    // One column in 256, 400 / 48 times a tick, and then one time in ten.
    for (let i = 0; i < 6 && !await s.is('block 24 -60 24 powder_snow_cauldron'); i++) await s.sprint(1000)
    assert.ok(await s.is('block 24 -60 24 powder_snow_cauldron'), 'no snow in the cauldron'); await s.say('time set 14000')
    // The timeline of the day: certain shortly before sunrise, one in 500 at other times.
    for (let i = 0; i < 3 && !await s.is('entity @e[type=turtle]'); i++) { await s.say('time set 21100'); await s.sprint(500) }
    assert.ok(await s.is('entity @e[type=turtle]'), 'no turtle came out')
    await s.all([['weather clear', /./], ['time set noon', /./]]); await s.is('block 2 -60 2 closed_eyeblossom', 8000)
    await s.end()
  },

  /** What a player does to blocks: DecoratedPotBlock, ComposterBlock, PumpkinBlock, SweetBerryBushBlock, HoeItem on rooted dirt, NoteBlock with a head. */
  async by_hand () {
    const s = await field('hand')
    await s.all([['setblock 2 -60 0 composter[level=6]', /Changed/], ['setblock -2 -60 0 pumpkin', /Changed/], ['setblock 0 -60 2 sweet_berry_bush[age=3]', /Changed/], ['setblock 0 -61 -2 rooted_dirt', /Changed/],
      ['setblock 2 -60 2 note_block', /Changed/], ['setblock 2 -59 2 player_head{note_block_sound:"minecraft:entity.cow.ambient"}', /Changed/], ['setblock -2 -60 2 potted_poppy', /Changed/], ['setblock -2 -60 -2 decorated_pot', /Changed/]])
    const p = await enter(s, 'Hanna'); await s.all([['tp Hanna 0.5 -60 0.5', /./], ['give Hanna pumpkin_pie 1', /Gave/], ['give Hanna shears', /Gave/], ['give Hanna iron_hoe', /Gave/], ['give Hanna wheat_seeds', /Gave/]]); await sleep(300)
    /** In Hanna's pockets or still on the ground. */
    const all = async item => await s.has('Hanna', item) + [...(await s.say(`execute as @e[type=item,nbt={Item:{id:"minecraft:${item}"}}] run data get entity @s Item.count`)).matchAll(/: (\d+)/g)].reduce((a, m) => a + Number(m[1]), 0)
    const got = (item, n, what) => until_(async () => await all(item) === n, 4000, what)
    // A pie always adds a layer; 20 ticks later the composter is ready, and gives a bone meal.
    await p.hold('pumpkin_pie'); await p.use(at(2, -60, 0)); await s.is('block 2 -60 0 composter[level=8]', 3000); assert.equal(await s.has('Hanna', 'pumpkin_pie'), 0)
    await p.empty(); await p.use(at(2, -60, 0)); await s.is('block 2 -60 0 composter[level=0]', 2000); await got('bone_meal', 1, 'the bone meal')
    await p.hold('shears'); await p.use(at(-2, -60, 0), 5); await s.is('block -2 -60 0 carved_pumpkin[facing=east]', 2000)
    await got('pumpkin_seeds', 4, 'four seeds')
    await p.empty(); await p.use(at(0, -60, 2)); await s.is('block 0 -60 2 sweet_berry_bush[age=1]', 2000)
    await until_(async () => [2, 3].includes(await all('sweet_berries')), 4000, 'two or three berries')
    await p.hold('iron_hoe'); await p.use(at(0, -61, -2)); await s.is('block 0 -61 -2 dirt', 2000); await got('hanging_roots', 1, 'the roots')
    const from = p.mark(); await p.empty(); await p.use(at(2, -60, 2), 2)
    await until_(() => p.packets.slice(from).some(k => k.name === 'sound' && k.payload.includes('entity.cow.ambient')), 2000, 'the sound of the head')
    await p.empty(); await p.use(at(-2, -60, 2), 2); await s.is('block -2 -60 2 flower_pot', 2000); assert.equal(await s.has('Hanna', 'poppy'), 1)
    // The pot takes a thing and wobbles.
    const then = p.mark(); await p.hold('wheat_seeds'); await p.use(at(-2, -60, -2))
    await until_(() => p.packets.slice(then).some(k => k.name === 'block_event'), 2000, 'the wobble')
    assert.match(await s.say('data get block -2 -60 -2 item'), /wheat_seeds/)
    await p.empty(); await p.use(at(-2, -60, -2)); await sleep(300); assert.match(await s.say('data get block -2 -60 -2 item'), /wheat_seeds/)
    await p.leave(); await s.end()
  },

  /** TridentItem.releaseUsing and Player.doAutoAttackOnTouch: who spins in water hits what they touch for 8. */
  async riptide () {
    const s = await field('riptide')
    await s.all([['fill 0 -60 0 2 -59 2 glass', /./], ['fill 1 -60 1 1 -59 1 water', /./]])
    const p = await enter(s, 'Rita'); await s.all([['tp Rita 1.5 -60 1.5', /./], ['summon cow 1.5 -60 1.5 {Tags:["c"],NoAI:1b,Health:10f}', /Summoned/], ['give Rita trident[enchantments={riptide:1}]', /Gave/]]); await sleep(400)
    await p.hold('trident'); await p.useItem(); await sleep(900); p._action(RELEASE, at(0, 0, 0), 0)
    await until_(async () => /^2(\.0)?f/.test(await s.look('@e[tag=c,limit=1]', 'Health')), 3000, 'a cow that lost 8'); await p.leave(); await s.end()
  },

  /** BoneMealItem.growWaterPlant: where corals grow, the first thing on the side of a block is a coral fan. */
  async corals () {
    const s = await field('corals')
    await s.all([['fillbiome -16 -64 -16 15 -50 15 warm_ocean', /./], ['fill -3 -60 -3 4 -57 3 glass outline', /./], ['fill -2 -60 -2 3 -57 2 water', /./], ['setblock 2 -60 0 stone', /Changed/]])
    const p = await enter(s, 'Cora'); await s.all([['tp Cora 0.5 -60 0.5', /./], ['effect give Cora water_breathing infinite 0 true', /./], ['give Cora bone_meal', /Gave/]]); await sleep(400)
    await p.hold('bone_meal'); await p.use(at(2, -60, 0), 4); await s.is('block 1 -60 0 #wall_corals[facing=west]', 3000); await p.leave(); await s.end()
  },

  /** Cat.CatRelaxOnOwnerGoal: whose cat lies beside them all night gets a gift in 7 of 10 mornings. */
  async cat_gift () {
    const s = await field('cat')
    await s.all([['setblock 0 -60 2 red_bed[part=foot,facing=south]', /Changed/], ['setblock 0 -60 3 red_bed[part=head,facing=south]', /Changed/]])
    const p = await enter(s, 'Cato'); await s.all([['tp Cato 0.5 -60 0.5', /./]])
    const id = await s.look('Cato', 'UUID')
    await s.all([[`summon cat 1.5 -60 1.5 {Owner:${id.trim()},Tags:["c"]}`, /Summoned/]])
    const gift = () => s.is('entity @e[type=item]')
    for (let i = 0; i < 8 && !await gift(); i++) {
      await s.say('time set 13000'); await sleep(400); await p.empty(); await p.use(at(0, -60, 2))
      await until_(async () => Number(/\d+/.exec(await s.look('Cato', 'SleepTimer'))?.[0] ?? 0) > 0, 3000, 'sleep'); await until_(async () => /^0/.test(await s.look('Cato', 'SleepTimer')), 9000, 'the morning'); await sleep(300)
    }
    assert.ok(await gift(), 'eight mornings without a gift'); await p.leave(); await s.end()
  },

  /** CatSitOnBlockGoal: a cat likes a chest nobody has open. */
  async cat_on_chest () {
    const s = await field('chest-cat')
    // Without its owner a tame animal only sits where it is (SitWhenOrderedToGoal).
    const p = await enter(s, 'Cleo'); await s.say('tp Cleo 0.5 -60 0.5'); const id = (await s.look('Cleo', 'UUID')).trim()
    await s.all([['setblock 4 -60 4 chest', /Changed/], [`summon cat 1.5 -60 1.5 {Owner:${id},Tags:["c"]}`, /Summoned/]])
    const up = async () => /-59\.125d/.test(await s.look('@e[tag=c,limit=1]', 'Pos'))
    for (let i = 0; i < 40 && !await up(); i++) await s.sprint(100)
    assert.ok(await up(), 'the cat never sat on the chest'); p.close(); await s.end()
  },

  /** DefendVillageTargetGoal: an iron golem goes for whom a villager nearby thinks worse of than -100. */
  async golem_defends () {
    const s = await field('golem')
    const p = await enter(s, 'Gwen'); await s.all([['tp Gwen 0.5 -60 0.5', /./]]); const id = (await s.look('Gwen', 'UUID')).trim()
    await s.all([['summon iron_golem 5.5 -60 0.5 {Tags:["g"]}', /Summoned/], ['summon villager 5.5 -60 3.5 {NoAI:1b,Tags:["v"]}', /Summoned/]]); await sleep(1500)
    assert.equal(p.health.health, 20)
    await s.all([[`data merge entity @e[tag=v,limit=1] {Gossips:[{Type:"major_negative",Target:${id},Value:25}]}`, /Modified/]])
    await until_(() => p.health.health < 20, 12000, 'a blow of the golem'); p.close(); await s.end()
  },

  /** RespawnAnchorBlock: charged with glowstone it is where one comes back in the Nether, for one charge; in the Overworld it blows up. */
  async anchor () {
    const s = await field('anchor')
    await s.all([['execute in the_nether run forceload add 0 0', /./], ['gamerule immediate_respawn true', /./]])
    const p = await enter(s, 'Anna'); await s.all([['give Anna glowstone 2', /Gave/], ['execute in the_nether run fill 0 99 0 8 99 8 stone', /./], ['execute in the_nether run fill 0 100 0 8 104 8 air', /./], ['execute in the_nether run setblock 4 100 4 respawn_anchor', /Changed/], ['execute in the_nether run tp Anna 2.5 100 2.5', /./]])
    await until_(() => /nether/.test(String(p.dimension)), 5000, 'the Nether'); await sleep(1200)
    await p.hold('glowstone'); await p.use(at(4, 100, 4)); await sleep(300); await p.use(at(4, 100, 4))
    await until_(async () => yes(await s.say('execute in the_nether if block 4 100 4 respawn_anchor[charges=2]')), 3000, 'two charges')
    await p.empty(); await p.use(at(4, 100, 4)); await until_(() => p.heard('block.minecraft.set_spawn'), 3000, 'the new spawn')
    await s.say('kill Anna'); await until_(() => p.dead, 3000, 'the end of Anna'); await p.respawn(); await sleep(1500)
    assert.ok(yes(await s.say('execute in the_nether if entity @a[name=Anna,x=4,y=100,z=4,distance=..5]')), 'Anna is not back at the anchor')
    assert.ok(yes(await s.say('execute in the_nether if block 4 100 4 respawn_anchor[charges=1]')), 'the charge was not used')
    p.dead = false
    await s.all([['setblock 4 -60 4 respawn_anchor[charges=1]', /Changed/], ['execute in overworld run tp Anna 2.5 -60 2.5', /./], ['effect give Anna resistance infinite 4 true', /./]]); await sleep(1200)
    await p.empty(); await p.use(at(4, -60, 4)); await s.is('block 4 -60 4 air', 3000)
    await p.leave(); await s.end()
  },

  /** ServerPlayer.respawn in a hardcore world: as a spectator. */
  async hardcore () {
    const s = await field('hardcore', { hardcore: 'true' })
    const p = await enter(s, 'Hardy'); await s.say('kill Hardy'); await until_(() => p.dead, 3000, 'the end'); await p.respawn()
    await until_(async () => /3/.test(await s.look('Hardy', 'playerGameType')), 4000, 'a spectator'); p.close(); await s.end()
  },

  /** EndPortalBlock from the End: the credits (game event 4), and only the client's word brings the player home. */
  async home_from_the_end () {
    const s = await field('end')
    const p = await enter(s, 'Enid'); await s.all([['execute in the_end run forceload add 96 0', /./], ['execute in the_end run fill 100 70 4 104 70 8 stone', /./], ['execute in the_end run tp Enid 102.5 71 6.5', /./]])
    await until_(() => /end/.test(String(p.dimension)), 5000, 'the End'); await sleep(1000)
    const from = p.mark(); await s.say('execute in the_end run setblock 102 71 6 end_portal')
    await until_(() => p.packets.slice(from).some(k => k.name === 'game_event' && k.payload[0] === 4), 5000, 'the credits')
    await p.respawn(); await until_(() => /overworld/.test(String(p.dimension)), 5000, 'home'); await sleep(800)
    assert.ok(await s.is('entity @a[name=Enid,x=0,y=-60,z=0,distance=..40]')); await p.leave(); await s.end()
  }
}
await runTests(tests, { limit: 70000 })
