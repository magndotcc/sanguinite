#!/usr/bin/env node
// What players meet seldom and no other test runs: node pkg/bmc/testing/seldom.mjs [test ...]
// Each expected value names the class of vanilla that says so.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import zlib from 'zlib'
import { sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { open, enter } from './field.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'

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
    // Looked at often: it takes the melon up again some thousand ticks later.
    for (let i = 0; i < 120 && await melon(); i++) await s.sprint(200)
    await s.say('gamerule mob_griefing false')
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
    // Cato gets up beside the cat and may pick the gift up at once
    const gift = async () => await s.is('entity @e[type=item]') || await s.is('items entity Cato container.* *')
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

  /** ServerPlayer.findRespawnAndUseSpawnBlock asks for the rule of the player's own bed, where it stands: whoever slept comes back
   * beside it after a restart, after somebody used a bed with another rule, and from another level. */
  async bed_after_restart () {
    let s = await field('bed'), p
    const beside = async when => {
      p.dead = false; await s.say('kill Bea'); await until_(() => p.dead, 3000, `the end of Bea ${when}`); await p.respawn(); await sleep(1500)
      assert.ok(yes(await s.say('execute in overworld if entity @a[name=Bea,x=30,y=-60,z=4,distance=..4]')), `Bea is not back beside the bed ${when}: ${await s.look('Bea', 'Pos')}`)
      assert.match(await s.look('Bea', 'respawn'), /31, -60, 4/, `the bed is forgotten ${when}`)
    }
    const again = async () => { await p.leave(); await s.end(); const t = await open('seldom-bed', undefined, true); t.look = async (who, at) => (await t.say(`data get entity ${who} ${at}`)).replace(/^.*?data: /s, ''); t.end = async () => assert.equal((await t.stop()).code, 0); s = t; p = await enter(s, 'Bea') }
    await s.all([['gamerule spawn_mobs false', /./], ['setblock 31 -60 4 red_bed[facing=east,part=head]', /Changed/], ['setblock 30 -60 4 red_bed[facing=east,part=foot]', /Changed/]])
    p = await enter(s, 'Bea'); await s.all([['tp Bea 28.5 -60 4.5', /./], ['time set 14000', /./]]); await sleep(1200)
    await p.empty(); await p.use(at(30, -60, 4)); await until_(async () => /31, -60, 4/.test(await s.look('Bea', 'respawn')), 3000, 'the new spawn')
    await until_(async () => /31, -60, 4/.test(await s.look('Bea', 'sleeping_pos')), 3000, 'Bea asleep'); await until_(async () => !/31, -60, 4/.test(await s.look('Bea', 'sleeping_pos')), 15000, 'the morning')
    await again(); await s.say('tp Bea 0.5 -60 0.5'); await sleep(500); await beside('after a restart')
    // Straw is no place to come back to, and says nothing about Bea's bed.
    const q = await enter(s, 'Stan'); await s.all([['setblock -9 -60 4 straw_bed[facing=west,part=head]', /Changed/], ['setblock -8 -60 4 straw_bed[facing=west,part=foot]', /Changed/], ['tp Stan -6.5 -60 4.5', /./], ['time set 14000', /./]]); await sleep(1200)
    await q.empty(); await q.use(at(-8, -60, 4)); await until_(async () => /-9, -60, 4/.test(await s.look('Stan', 'sleeping_pos')), 3000, 'Stan asleep')
    await beside('after a click on straw'); await q.leave()
    // From the Nether, where a bed blows up and is no spawn point.
    await s.all([['execute in the_nether run forceload add 0 0', /./], ['execute in the_nether run fill 0 99 0 8 99 8 obsidian', /./], ['execute in the_nether run fill 0 100 0 8 104 8 air', /./],
      ['execute in the_nether run setblock 6 100 4 red_bed[facing=east,part=head]', /./], ['execute in the_nether run setblock 5 100 4 red_bed[facing=east,part=foot]', /./], ['effect give Bea resistance infinite 4 true', /./], ['execute in the_nether run tp Bea 2.5 100 4.5', /./]])
    await until_(() => /nether/.test(String(p.dimension)), 5000, 'the Nether'); await sleep(1200)
    await p.empty(); await p.use(at(5, 100, 4)); await until_(async () => yes(await s.say('execute in the_nether if block 5 100 4 #air')) || yes(await s.say('execute in the_nether if block 5 100 4 fire')), 3000, 'the bed blown up')
    await beside('from the Nether')
    await again(); await beside('after another restart'); await p.leave(); await s.end()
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
  },

  /** StructureTemplateManager.save and StructureTemplate.placeEntities: what a player saved is there after a restart, and turns with all that is in it. */
  async structure_file () {
    const s = await field('structure')
    const p = await enter(s, 'Stella')
    await s.all([['op Stella', /./], ['gamemode creative Stella', /./], ['tp Stella -2.5 -60 -2.5', /./],
      ['setblock 0 -60 0 stone', /Changed/], ['setblock 3 -60 1 oak_stairs[facing=east]', /Changed/], ['setblock 1 -60 3 chest[facing=north]{Items:[{Slot:0b,id:"minecraft:diamond",count:5}]}', /Changed/], ['setblock 2 -59 0 stone', /Changed/],
      ['summon item_frame 2 -59 1 {Facing:3b,Item:{id:"minecraft:apple",count:1}}', /Summoned/], ['summon pig 3.25 -60 3.5 {NoAI:1b,Rotation:[30f,0f],Tags:["p"]}', /Summoned/], ['setblock 0 -58 0 stone', /Changed/], ['summon painting 0 -58 1 {variant:"minecraft:kebab",facing:0b}', /Summoned/], ['setblock -1 -60 -1 structure_block[mode=save]', /Changed/]])
    await sleep(300)
    // Save the 5 x 4 x 5 blocks from 0 -60 0 on, with entities (no flag set).
    const w = new Writer().i64((BigInt.asUintN(26, -1n) << 38n | BigInt.asUintN(26, -1n) << 12n | BigInt.asUintN(12, -60n)) - (1n << 64n)).varint(1).varint(0).string('minecraft:house')
    for (const v of [1, 0, 1, 5, 4, 5]) w.i8(v)
    p.send('play', 'set_structure_block', w.varint(0).varint(0).string('').f32(1).varlong(0n).i8(0))
    const folder = path.join(s.dir, 'world/generated/minecraft/structure'); const file = path.join(folder, 'house.nbt')
    await until_(() => fs.existsSync(file), 5000, 'the file of the structure')
    await p.leave(); await s.end()
    const deep = path.join(s.dir, 'world/generated/my/structure/a/b'); fs.mkdirSync(deep, { recursive: true }); fs.copyFileSync(file, path.join(deep, 'c.nbt')); fs.writeFileSync(path.join(folder, 'bad.nbt'), 'no structure')
    const t = await open('seldom-structure', undefined, true)
    await t.all([['place template minecraft:house 20 -60 20 clockwise_90', /Generated|Placed|Loaded/i], ['place template my:a/b/c 40 -60 20 none front_back', /Generated|Placed|Loaded/i]])
    assert.match(await t.say('place template minecraft:bad 60 -60 20'), /no template|invalid|failed/i)
    const block = async what => assert.ok(yes(await t.say('execute if block ' + what)), what)
    await block('20 -60 20 stone'); await block('19 -60 23 oak_stairs[facing=south]'); await block('17 -60 21 chest[facing=east]'); assert.equal(await t.items('17 -60 21'), 5)
    await block('40 -60 20 stone'); await block('37 -60 21 oak_stairs[facing=west]'); await block('39 -60 23 chest[facing=north]'); assert.equal(await t.items('39 -60 23'), 5)
    const near = async (kind, x, y, z, at) => (await t.say(`data get entity @e[type=${kind},x=${x},y=${y},z=${z},distance=..0.6,limit=1] ${at}`)).replace(/^.*?data: /s, '')
    assert.match(await near('item_frame', 19.97, -58.5, 22.5, 'Facing'), /^4b/); assert.match(await near('item_frame', 38.5, -58.5, 21.03, 'Facing'), /^3b/)
    assert.match(await near('pig', 17.5, -60, 23.25, 'Rotation[0]'), /^120(\.0)?f/); assert.match(await near('pig', 37.75, -60, 23.5, 'Rotation[0]'), /^-30(\.0)?f/)
    // StructureTemplate.transform, Entity.rotate and mirror: the other turns, and the other mirror.
    await t.all([['place template minecraft:house 20 -60 -20 180', /Generated|Placed|Loaded/i], ['place template minecraft:house 40 -60 -20 counterclockwise_90', /Generated|Placed|Loaded/i], ['place template minecraft:house 0 -60 -20 none left_right', /Generated|Placed|Loaded/i]])
    await block('17 -60 -21 oak_stairs[facing=west]'); await block('19 -60 -23 chest[facing=south]'); await block('41 -60 -23 oak_stairs[facing=north]'); await block('43 -60 -21 chest[facing=west]')
    await block('3 -60 -21 oak_stairs[facing=east]'); await block('1 -60 -23 chest[facing=south]')
    assert.match(await near('item_frame', 18.5, -58.5, -20.03, 'Facing'), /^2b/); assert.match(await near('item_frame', 41.03, -58.5, -21.5, 'Facing'), /^5b/); assert.match(await near('item_frame', 2.5, -58.5, -20.03, 'Facing'), /^2b/)
    const yaw = async (x, z) => (parseFloat(await near('pig', x, -60, z, 'Rotation[0]')) + 720) % 360
    assert.deepEqual([await yaw(17.75, -22.5), await yaw(43.5, -22.25), await yaw(3.25, -22.5)], [210, 300, 150])
    // Paintings know their wall and their block by themselves, by quarter turns from the south: as saved, and the five times placed.
    for (const [x, z, facing] of [[0, 1, 0], [19, 20, 1], [40, 21, 0], [20, -21, 2], [41, -20, 3], [0, -21, 2]]) {
      const d = await t.say(`data get entity @e[type=painting,x=${x + 0.5},y=-57.5,z=${z + 0.5},distance=..0.7,limit=1]`)
      assert.match(d, new RegExp(`facing: ${facing}b`), `the painting at ${x}, ${z}`); assert.match(d, new RegExp(`block_pos: \\[I; ${x}, -58, ${z}\\]`))
    }
    // The six pigs are six, not one with the same UUID.
    assert.equal(await t.count('@e[type=pig,tag=p]'), 6)
    const r = await t.stop(); assert.equal(r.code, 0); assert.match(t.log, /Couldn't load structure/)
  },

  /** ServerStatsCounter and PlayerAdvancements: a file that can't be read keeps nobody out, and isn't lost by it. */
  async progress_unreadable () {
    const s = await field('unreadable'); let p = await enter(s, 'Uma')
    await s.say('advancement grant Uma only minecraft:story/root'); await sleep(500); await p.leave(); await s.end()
    const files = ['stats', 'advancements'].map(d => { const at = path.join(s.dir, 'world/players', d); return path.join(at, fs.readdirSync(at)[0]) })
    const before = files.map(f => fs.readFileSync(f, 'utf8')); assert.match(before[0], /minecraft:/); assert.match(before[1], /story\/root/)
    for (const f of files) fs.chmodSync(f, 0)
    const t = await open('seldom-unreadable', undefined, true)
    p = await enter(t, 'Uma'); await sleep(500); await p.leave(); assert.equal((await t.stop()).code, 0)
    assert.match(t.log, /Couldn't read statistics file/); assert.match(t.log, /Couldn't access player advancements/)
    // mcsave's set_aside: the file itself, under another name; the new one beside it is of this visit.
    const kept = files.map(f => f + '.unread1'); for (const f of kept) { assert.ok(t.log.includes(path.basename(f)), f); fs.chmodSync(f, 0o644) }
    assert.deepEqual(kept.map(f => fs.readFileSync(f, 'utf8')), before, 'what could not be read is lost')
  },

  /** Inventory.setSelectedHotbarSlot throws for a slot past 8, and so ServerPlayer's file is refused (ServerConfigurationPacketListenerImpl: invalid_player_data). They may not come in as somebody new: that would replace what they had. */
  async player_refused () {
    const s = await field('refused'); let p = await enter(s, 'Pam')
    await s.say('give Pam diamond 7'); await sleep(300); await p.leave(); await s.end()
    const dir = path.join(s.dir, 'world/players/data'), file = path.join(dir, fs.readdirSync(dir).find(f => f.endsWith('.dat')))
    const good = fs.readFileSync(file), raw = zlib.gunzipSync(good), slot = raw.indexOf('SelectedItemSlot'); assert.ok(slot > 0)
    raw.writeInt32BE(12, slot + 'SelectedItemSlot'.length); const bad = zlib.gzipSync(raw); fs.writeFileSync(file, bad)
    const t = await open('seldom-refused', undefined, true)
    for (let n = 0; n < 2; n++) { p = await join(t.port, 'Pam'); await until_(() => p.closed, 4000, 'the refusal'); assert.match(reason(p), /multiplayer\.disconnect\.invalid_player_data/) }
    assert.match(t.log, /ERROR.*The data of Pam/); p = await enter(t, 'Quin'); await p.leave(); assert.equal((await t.stop()).code, 0)
    assert.ok(fs.readFileSync(file).equals(bad), 'the file of who was refused was written')
    fs.writeFileSync(file, good); const u = await open('seldom-refused', undefined, true)
    p = await enter(u, 'Pam'); assert.equal(await u.has('Pam', 'diamond'), 7); await p.leave(); assert.equal((await u.stop()).code, 0)
  },

  /** The files of the points of interest can't be read: the world works by its blocks, and what is in the files is left as it is. Vanilla (PoiManager over SimpleRegionStorage) writes over it. */
  async points_unreadable () {
    const s = await field('points')
    await s.all([['setblock 4 -60 4 bell', /Changed/]]); assert.match(await s.say('execute positioned 4 -60 4 run locate poi minecraft:meeting'), /meeting/); await s.end()
    const dir = fs.globSync(path.join(s.dir, 'world/**/poi')).find(d => fs.readdirSync(d).some(f => f.endsWith('.mca'))); assert.ok(dir)
    const files = fs.readdirSync(dir).filter(f => f.endsWith('.mca')).map(f => path.join(dir, f)), before = files.map(f => fs.readFileSync(f)); assert.ok(before.some(b => b.length > 0))
    for (const f of files) fs.chmodSync(f, 0)
    const t = await open('seldom-points', undefined, true); await until_(async () => yes(await t.say('execute if block 4 -60 4 bell')), 5000, 'the chunk')
    await until_(async () => /\[4, -60, 4\]|4, .*, 4/.test(await t.say('execute positioned 4 -60 4 run locate poi minecraft:meeting')), 4000, 'the bell by its block')
    // The disk is well again: only that they weren't read keeps them from being written now.
    for (const f of files) fs.chmodSync(f, 0o644)
    assert.match(await t.say('setblock 6 -60 4 bell'), /Changed/); await t.say('save-all flush'); assert.equal((await t.stop()).code, 0)
    files.forEach((f, i) => assert.ok(fs.readFileSync(f).equals(before[i]), path.basename(f) + ' was written'))
    const u = await open('seldom-points', undefined, true); await until_(async () => /\[4, -60, 4\]|4, .*, 4/.test(await u.say('execute positioned 4 -60 4 run locate poi minecraft:meeting')), 4000, 'the bell'); assert.equal((await u.stop()).code, 0)
  },

  /** A chest and a cart with a treasure map in their table open once a worker has found where it leads; in the Nether nothing is found and vanilla's table drops the map (ExplorationMapFunction, chests/shipwreck_map). */
  async maps_in_containers () {
    const s = await open('seldom-boxes', undefined, false, { 'level-type': 'minecraft:normal', 'level-seed': '42', gamemode: 'creative' })
    const p = await enter(s, 'Theo'), loot = 'LootTable:"minecraft:chests/shipwreck_map",LootTableSeed:5L'
    const floor = async (dim, y) => {
      await s.all([[`execute in ${dim} run forceload add 0 0`, /./], [`execute in ${dim} run fill 0 ${y} 0 8 ${y} 8 stone`, /./], [`execute in ${dim} run fill 0 ${y + 1} 0 8 ${y + 4} 8 air`, /./], [`execute in ${dim} run setblock 4 ${y + 1} 2 chest{${loot}}`, /Changed/]])
      await s.say(`execute in ${dim} run tp Theo 2.5 ${y + 1} 2.5`); await until_(() => String(p.dimension).includes(dim), 5000, dim); await sleep(1200)
    }
    await floor('overworld', 200); await s.say('summon chest_minecart 2.5 201 4.5 {Tags:["mine"],' + loot + '}'); await p.empty()
    // The test's player can't read what a map says of its marks, so only the window counts here; the server is asked for the rest.
    const opens = async what => { p.window = null; await what(); await until_(() => p.window, 6000, 'the window'); assert.equal(p.window.type, 'generic_9x3') }
    const at0 = Date.now(); await opens(() => p.use(at(4, 201, 2))); const took = Date.now() - at0; await p.shut()
    const lead = t => ['x', 'z'].map(n => t.match(new RegExp(`\\b${n}: (-?[\\d.]+)`))?.[1]).join(' ')
    const chest = await s.say('data get block 4 201 2 Items[{id:"minecraft:buried_treasure_map"}].components."minecraft:map_decorations"'); assert.match(chest, /red_x/)
    await until_(() => p.near('chest_minecart').length, 3000, 'the cart'); await opens(() => p.interact(p.near('chest_minecart')[0])); await p.shut()
    const cart = await s.say('data get entity @e[tag=mine,limit=1] Items[{id:"minecraft:buried_treasure_map"}].components."minecraft:map_decorations"'); assert.match(cart, /red_x/)
    assert.equal(lead(cart), lead(chest), 'this table does not pass by what another map leads to'); assert.match(lead(chest), /^-?\d+\.0 -?\d+\.0$/)
    await floor('the_nether', 100); await opens(() => p.use(at(4, 101, 2))); await p.shut()
    assert.doesNotMatch(await s.say('data get block 4 101 2 Items'), /treasure_map/)
    console.log(`  the chest opened after ${took} ms`); assert.equal((await s.stop()).code, 0)
  },

  /** Dolphin.DolphinSwimToTreasureGoal: one that was fed swims towards the nearest of #dolphin_located, which a worker looks for. */
  async dolphin_leads () {
    const s = await open('seldom-dolphin', undefined, false, { 'level-type': 'minecraft:normal', 'level-seed': '42', gamemode: 'creative', difficulty: 'peaceful' })
    const p = await enter(s, 'Dora'); await s.all([['gamerule spawn_mobs false', /./], ['forceload add -32 -32 31 31', /./]]); await s.say('tp Dora 0.5 206 0.5')
    // A lake in the sky, 49 blocks wide.
    await s.all([['fill -25 199 -25 25 204 25 stone', /filled/i], ['fill -24 200 -24 24 204 24 water', /filled/i]])
    const [, x, z] = /\[(-?\d+), ~, (-?\d+)\]/.exec(await s.say('execute positioned 0 202 0 run locate structure #minecraft:dolphin_located')); const far = Math.hypot(x, z)
    // Five, all within ten seconds: one that wasn't fed gets as far by chance, but slower.
    const best = [0, 0, 0, 0, 0]; for (const k in best) await s.say(`summon dolphin 0.5 202 0.5 {Tags:["led${k}"],GotFish:1b}`)
    await until_(async () => {
      for (const k in best) { const m = /\[(-?[\d.E-]+)d, (-?[\d.E-]+)d, (-?[\d.E-]+)d\]/.exec(await s.say(`data get entity @e[tag=led${k},limit=1] Pos`)); if (m) best[k] = Math.max(best[k], (m[1] * x + m[3] * z) / far) }
      return best.every(b => b > 12)
    }, 10000, 'the dolphins on their way').catch(e => { throw new Error(`${e.message}: ${best} blocks towards ${x}, ${z}`) })
    assert.equal((await s.stop()).code, 0)
  },

  /** LivingEntity.baseTick and WorldBorder: damage per block beyond the border and its buffer; StrawBedBlock.destroyOnUse: straw falls apart in the Nether and hurts nobody. The border is there after a restart. */
  async border_and_straw () {
    const s = await field('border'), p = await enter(s, 'Bo'); await s.all([['gamemode survival Bo', /./]]).catch(() => {})
    await s.all([['worldborder center 0.0 0.0', /./], ['worldborder damage buffer 5', /./], ['worldborder damage amount 2', /./], ['worldborder set 10', /./], ['tp Bo 9.5 -60 0.5', /./]]); await sleep(1500)
    assert.equal(await s.look('Bo', 'Health'), '20.0f', 'within the buffer nobody is hurt')
    const from = p.mark(); await s.all([['worldborder warning distance 7', /./]]); await p.waitFor(q => q.name === 'set_border_warning_distance', 3000, from)
    // 4.5 blocks outside at 2 a block: 9 at once, and nothing for ten ticks.
    const n = p.healths.length; await s.say('worldborder damage buffer 0'); await until_(() => p.healths.length > n, 3000, 'the border hurts')
    const first = p.healths[n]; assert.equal(first.health ?? first, 11)
    await s.all([['worldborder set 1000', /./], ['effect give Bo instant_health 1 10', /./], ['execute in the_nether run forceload add 0 0', /./], ['execute in the_nether run fill 0 99 0 8 99 8 obsidian', /./], ['execute in the_nether run fill 0 100 0 8 104 8 air', /./],
      ['execute in the_nether run setblock 6 100 4 straw_bed[facing=east,part=head]', /./], ['execute in the_nether run setblock 5 100 4 straw_bed[facing=east,part=foot]', /./], ['execute in the_nether run tp Bo 2.5 100 4.5', /./]])
    await until_(() => /nether/.test(String(p.dimension)), 5000, 'the Nether'); await sleep(1200); await p.empty()
    const before = await s.look('Bo', 'Health'), mark = p.mark(); await p.use(at(5, 100, 4)); await p.waitFor(q => q.name === 'sound', 3000, mark); await sleep(300)
    for (const x of [5, 6]) assert.ok(yes(await s.say(`execute in the_nether if block ${x} 100 4 air`)), `straw at ${x}`)
    assert.ok(!p.packets.slice(mark).some(q => q.name === 'explode')); assert.equal(await s.look('Bo', 'Health'), before)
    // WorldBorder is saved per level: after a restart each command finds its value there already, and the Nether has its own.
    const same = [['worldborder center 3.0 -4.0', /./], ['worldborder set 640', /./], ['worldborder damage amount 1.5', /./], ['worldborder damage buffer 2.5', /./], ['worldborder warning distance 9', /./], ['worldborder warning time 11', /./]]
    for (const [line, want] of same) assert.match(await s.say(line), want); await s.say('execute in the_nether run worldborder set 320')
    await p.leave(); await s.end(); const t = await open('seldom-border', undefined, true)
    for (const [line] of same) assert.match(await t.say(line), /nothing changed/i, line)
    assert.match(await t.say('worldborder get'), /640/); assert.match(await t.say('execute in the_nether run worldborder get'), /320/)
    assert.equal((await t.stop()).code, 0)
  },

  /** TemplateSource.load: a structure file of an older game is brought up to date (blocks, items, signs, entities). This one is as 1.15.2 writes it. */
  async old_structure_file () {
    const u16 = n => Buffer.from([n >> 8, n & 255]), i32 = n => { const b = Buffer.alloc(4); b.writeInt32BE(n); return b }
    const str = s => Buffer.concat([u16(Buffer.byteLength(s)), Buffer.from(s)])
    const I = n => [3, i32(n)], B = n => [1, Buffer.from([n & 255])], S = s => [8, str(s)], D = n => { const b = Buffer.alloc(8); b.writeDoubleBE(n); return [6, b] }
    const L = all => [9, Buffer.concat([Buffer.from([all.length ? all[0][0] : 0]), i32(all.length), ...all.map(x => x[1])])]
    const C = o => [10, Buffer.concat([...Object.entries(o).map(([k, [id, b]]) => Buffer.concat([Buffer.from([id]), str(k), b])), Buffer.from([0])])]
    const block = (state, x, y, z, nbt) => C({ state: I(state), pos: L([I(x), I(y), I(z)]), ...(nbt && { nbt: C(nbt) }) })
    const whole = C({ DataVersion: I(2230), size: L([I(3), I(2), I(2)]),
      palette: L([C({ Name: S('minecraft:grass_path') }), C({ Name: S('minecraft:chest'), Properties: C({ facing: S('west'), type: S('single'), waterlogged: S('false') }) }), C({ Name: S('minecraft:oak_sign'), Properties: C({ rotation: S('4'), waterlogged: S('false') }) })]),
      blocks: L([block(0, 0, 0, 0), block(1, 1, 0, 0, { id: S('minecraft:chest'), Items: L([C({ Slot: B(3), id: S('minecraft:diamond_sword'), Count: B(1), tag: C({ Damage: I(7), display: C({ Name: S('{"text":"Oldie"}') }) }) }), C({ Slot: B(4), id: S('minecraft:apple'), Count: B(6) })]) }),
        block(2, 2, 0, 0, { id: S('minecraft:sign'), Text1: S('{"text":"Hello"}'), Text2: S('{"text":""}'), Text3: S('{"text":""}'), Text4: S('{"text":""}'), Color: S('red') })]),
      entities: L([C({ pos: L([D(0.5), D(1), D(1.5)]), blockPos: L([I(0), I(1), I(1)]), nbt: C({ id: S('minecraft:zombie_pigman'), NoAI: B(1), Tags: L([S('old')]) }) })]) })
    const s = await field('old-structure'); await s.end()
    const folder = path.join(s.dir, 'world/generated/minecraft/structure'); fs.mkdirSync(folder, { recursive: true })
    fs.writeFileSync(path.join(folder, 'old.nbt'), zlib.gzipSync(Buffer.concat([Buffer.from([10, 0, 0]), whole[1]])))
    const t = await open('seldom-old-structure', undefined, true)
    assert.match(await t.say('place template minecraft:old 4 -60 4'), /Generated|Placed|Loaded/i)
    const has = async what => assert.ok(yes(await t.say('execute if ' + what)), what)
    await has('block 4 -60 4 dirt_path'); await has('block 5 -60 4 chest[facing=west]'); await has('block 6 -60 4 oak_sign[rotation=4]')
    await has('items block 5 -60 4 container.3 diamond_sword[damage=7]'); await has('items block 5 -60 4 container.4 apple[count=6]')
    assert.match(await t.say('data get block 5 -60 4 Items[{Slot:3b}].components."minecraft:custom_name"'), /Oldie/)
    assert.match(await t.say('data get block 6 -60 4 front_text.messages[0]'), /Hello/); assert.match(await t.say('data get block 6 -60 4 front_text.color'), /red/)
    assert.equal(await t.count('@e[type=zombified_piglin,tag=old,x=4.5,y=-59,z=5.5,distance=..0.1]'), 1)
    assert.equal((await t.stop()).code, 0)
  },

  /** ExplorationMapFunction with skip_existing_chunks: a treasure that a map leads to is taken, after a restart too (StructureManager.addReference). */
  async maps_after_restart () {
    const props = { 'level-type': 'minecraft:normal', 'level-seed': '42', gamemode: 'creative' }
    const chart = '{pools:[{rolls:1,entries:[{type:"minecraft:item",name:"minecraft:buried_treasure_map",modifier:[{type:"minecraft:exploration_map",destination:"#minecraft:on_treasure_maps",decoration:"minecraft:red_x",zoom:1}]}]}]}'
    const ask = async (s, k) => {
      const p = await enter(s, 'Magda'); await s.say('clear Magda')
      const all = []
      for (let i = 0; i < k; i++) {
        assert.match(await s.say(`execute at Magda run loot replace entity Magda hotbar.${i} loot ${chart}`), /Dropped|Replaced|\d/)
        let said = ''
        await until_(async () => /red_x|"\+"|x: /.test(said = await s.say(`data get entity Magda Inventory[{Slot:${i}b}].components."minecraft:map_decorations"`)), 20000, `map ${i}`)
        const [x, z] = ['x', 'z'].map(n => said.match(new RegExp(`\\b${n}: (-?[\\d.]+)`))[1]); all.push(`${x} ${z}`)
      }
      await sleep(1500); await p.leave(); return all
    }
    const s = await open('seldom-maps', undefined, false, props)
    const first = await ask(s, 2); assert.equal((await s.stop()).code, 0)
    assert.notEqual(first[0], first[1], 'two maps to one treasure')
    assert.ok(fs.existsSync(path.join(s.dir, 'world/data/bmc/claimed_structures.dat')), 'the list of treasures taken')
    const t = await open('seldom-maps', undefined, true, props)
    const then = await ask(t, 2); assert.equal((await t.stop()).code, 0)
    assert.equal(new Set([...first, ...then]).size, 4, `after a restart ${then}, before it ${first}`)
  }
}
await runTests(tests, { limit: 70000 })
