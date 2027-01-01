// More ways for killed_passing.mjs, which says what they are for: what commands and functions move, and what goes through a player's or a mob's hands.
// Each has `all`, how much there is of it; `setup`, once; `reset`, before everything is saved, puts it on its first side; `pass`, which moves it;
// and `now`: how much there is and where. All stands right of x = 0 first, and mobs carry what they took to the left.
import fs from 'fs'
import path from 'path'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { sleep } from './server.mjs'

export const FUNCTIONS = {
  bank: ['data modify storage t:bank Items set from block 6 -60 2 Items', 'data remove block 6 -60 2 Items', 'scoreboard players set #bank t 1'],
  trade: ['data modify block -6 -60 4 Items set from block 6 -60 4 Items', 'data remove block 6 -60 4 Items'],
  pay: ['item replace block 4 -60 20 container.0 from entity Rita hotbar.8', 'item replace entity Rita hotbar.8 with air', 'scoreboard players add #paid t 1']
}
/** A pack with the functions, for `/reload`. */
export function pack (world) {
  const dir = path.join(world, 'datapacks/ways'), into = path.join(dir, 'data/t/function'); fs.mkdirSync(into, { recursive: true })
  fs.writeFileSync(path.join(dir, 'pack.mcmeta'), JSON.stringify({ pack: { description: 'ways', min_format: 1, max_format: 9999, pack_format: 100, supported_formats: [1, 9999] } }))
  for (const [name, lines] of Object.entries(FUNCTIONS)) fs.writeFileSync(path.join(into, name + '.mcfunction'), lines.join('\n') + '\n')
}

/** `c`: say, sum, block, count, lying and p(), the player. */
export function more (c) {
  const { say, sum, block, count, lying } = c
  const has = async item => sum(await say('data get entity Rita Inventory'), item)
  const score = async who => Number(/has (-?\d+)/.exec(await say(`scoreboard players get ${who} t`))?.[1] ?? 0)
  const number = async what => Number(/: (-?\d+)/.exec(await say(what))?.[1] ?? 0)
  const spot = { x: 0.5, y: -60, z: 20.5 }
  const home = async () => { await say(`tp Rita ${spot.x} ${spot.y} ${spot.z} 0 0`); await sleep(300) }
  const near = async type => { for (let k = 0; k < 40; k++) { const e = c.p().near(type, 8)[0]; if (e) return e; await sleep(50) } throw new Error('no ' + type + ' beside Rita') }
  /** Neither a trade nor a lead changes a block: this does, so that the chunk where they stand is saved, and not only at the next autosave. */
  const wake = async () => { await say('setblock 9 -50 20 stone'); await say('setblock 9 -50 20 air') }
  /** A mob that takes an item: what lies there, or is in its hands or pockets. */
  const taker = (kind, item, data, z, all = 1) => ({
    all,
    setup: async () => { await say('gamerule mob_griefing true') },
    reset: async () => {
      await say(`kill @e[type=${kind},tag=takes]`); await say('kill @e[type=item]')
      await say(`summon ${kind} 4.5 -60 ${z}.5 {Tags:["takes"],PersistenceRequired:1b,NoAI:1b,${data}}`)
      await say(`summon item 9.5 -50 ${z}.5 {NoGravity:1b,Age:-32768s,PickupDelay:32767s,Tags:["goods"],Item:{id:"minecraft:${item}",count:1,components:{"minecraft:custom_data":{mine:1b}}}}`)
    },
    pass: async () => {
      await say(`data merge entity @e[type=${kind},tag=takes,limit=1] {NoAI:0b}`); await say('data merge entity @e[type=item,tag=goods,limit=1] {PickupDelay:0s,NoGravity:0b}'); await say(`execute at @e[type=${kind},tag=takes] run tp @e[type=item,tag=goods] ~ ~ ~`)
      for (let k = 0; k < 40 && await count('type=item,tag=goods'); k++) await sleep(50)
      await say(`tp @e[type=${kind},tag=takes] -4.5 -60 ${z}.5`); await say(`data merge entity @e[type=${kind},tag=takes,limit=1] {NoAI:1b}`)
    },
    now: async () => { const mine = t => (t.match(/mine: ?1b/g) ?? []).length, l = await count('type=item,tag=goods'), m = mine(await say(`data get entity @e[type=${kind},tag=takes,limit=1]`)); return [l + m, `${l}/${m}`] }
  })
  return {
    // A command that moves by itself.
    clone: {
      all: 64, setup: async () => {},
      reset: async () => { await say('setblock -6 -60 6 air'); await say('setblock 6 -60 6 air'); await say('setblock 6 -60 6 chest{Items:[{Slot:0b,id:"minecraft:lapis_lazuli",count:64}]}') },
      pass: () => say('clone 6 -60 6 6 -60 6 -6 -60 6 replace move'),
      now: async () => { const a = await block(6, 6, 'lapis_lazuli'), b = await block(-6, 6, 'lapis_lazuli'); return [a + b, `${a}/${b}`] }
    },
    // Functions: from chest to chest; into storage, with a score that says so; out of a player's hand, and counted.
    function: {
      all: 64, setup: async () => {},
      reset: async () => { await say('setblock -6 -60 4 air'); await say('setblock -6 -60 4 chest'); await say('setblock 6 -60 4 air'); await say('setblock 6 -60 4 chest{Items:[{Slot:0b,id:"minecraft:quartz",count:64}]}') },
      pass: () => say('function t:trade'),
      now: async () => { const a = await block(6, 4, 'quartz'), b = await block(-6, 4, 'quartz'); return [a + b, `${a}/${b}`] }
    },
    storage: {
      all: 65, setup: async () => { await say('scoreboard objectives add t dummy') },
      reset: async () => { await say('data remove storage t:bank Items'); await say('scoreboard players set #bank t 0'); await say('setblock 6 -60 2 air'); await say('setblock 6 -60 2 chest{Items:[{Slot:0b,id:"minecraft:redstone",count:64}]}') },
      pass: () => say('function t:bank'),
      now: async () => { const a = await block(6, 2, 'redstone'), b = sum(await say('data get storage t:bank Items'), 'redstone'), n = await score('#bank'); return [a + b + ((b > 0) === (n === 1) ? 1 : 0), `${a}/${b}/${n}`] }
    },
    pay: {
      all: 2, setup: async () => { await say('scoreboard objectives add t dummy'); await say('setblock 4 -60 20 barrel') },
      reset: async () => { await say('data merge block 4 -60 20 {Items:[]}'); await say('scoreboard players set #paid t 0'); await say('item replace entity Rita hotbar.8 with amethyst_shard') },
      pass: () => say('function t:pay'),
      now: async () => { const a = await has('amethyst_shard'), b = await block(4, 20, 'amethyst_shard'), n = await score('#paid'); return [a + b + (b === n ? 1 : 0), `${a}/${b}/${n}`] }
    },
    // The villager knows how often it sold what Rita has.
    trade: {
      all: 100,
      setup: async () => { await say('summon villager 2.5 -60 21.5 {NoAI:1b,Tags:["sells"],VillagerData:{type:"minecraft:plains",profession:"minecraft:cleric",level:5},Xp:250,Offers:{Recipes:[{buy:{id:"minecraft:dirt",count:1},sell:{id:"minecraft:prismarine_shard",count:1},maxUses:999,rewardExp:0b,xp:0}]}}') },
      reset: async () => { await home(); await say('clear Rita dirt'); await say('clear Rita prismarine_shard'); await say('data modify entity @e[tag=sells,limit=1] Offers.Recipes[0].uses set value 0'); await say('give Rita dirt 7'); await sleep(300) },
      pass: async () => {
        const p = c.p(); p.interact(await near('villager')); for (let k = 0; k < 40 && p.window?.type !== 'merchant'; k++) await sleep(50)
        const w = new Writer(); w.varint(0); p.send('play', 'select_trade', w); await sleep(150); await p.shift(2); await p.shut(); await wake()
      },
      now: async () => { const a = await has('prismarine_shard'), d = await has('dirt'), u = await number('data get entity @e[tag=sells,limit=1] Offers.Recipes[0].uses'); return [a === u && a + d === 7 ? 100 : 0, `${d}/${a}/${u}`] }
    },
    // A lead: in Rita's hand, on a cow, or on the ground.
    lead: {
      all: 1, setup: async () => {},
      reset: async () => { await home(); await say('gamemode survival Rita'); await say('kill @e[type=cow,tag=led]'); await sleep(200); await say('kill @e[type=item]'); await say('clear Rita lead'); await say('summon cow 2.5 -60 19.5 {NoAI:1b,Tags:["led"]}'); await say('item replace entity Rita hotbar.0 with lead'); await sleep(300) },
      pass: async () => { const p = c.p(); await p.hold('lead'); p.interact(await near('cow')); await sleep(150); await wake() },
      now: async () => { const a = await has('lead'), l = await lying('lead'), m = /leash/i.test(await say('data get entity @e[type=cow,tag=led,limit=1]')) ? 1 : 0; return [a + l + m, `${a}/${l}/${m}`] }
    },
    // An ender pearl: in the hand, in the air, or it has brought Rita elsewhere.
    pearl: {
      all: 1, setup: async () => {},
      reset: async () => { await say('kill @e[type=ender_pearl]'); await say('gamemode survival Rita'); await say('effect give Rita resistance infinite 4'); await home(); await say('clear Rita ender_pearl'); await say('item replace entity Rita hotbar.0 with ender_pearl'); await sleep(300) },
      pass: async () => { const p = c.p(); await p.hold('ender_pearl'); await p.useItem({ x: -12, y: -52, z: 20.5 }) },
      now: async () => { const a = await has('ender_pearl'), f = await count('type=ender_pearl'), x = Number(/\[(-?[\d.]+)d/.exec(await say('data get entity Rita Pos'))?.[1]), far = Math.abs(x - spot.x) > 2 ? 1 : 0; return [a + f + far, `${a}/${f}/${far}`] }
    },
    allay: taker('allay', 'wheat_seeds', 'equipment:{mainhand:{id:"minecraft:wheat_seeds",count:1,components:{"minecraft:custom_data":{mine:1b}}}},Brain:{memories:{}}', 9, 2), // The one in its hand counts, too.
    villager: taker('villager', 'wheat', 'CanPickUpLoot:1b,VillagerData:{type:"minecraft:plains",profession:"minecraft:farmer",level:1}', 11),
    fox: taker('fox', 'sweet_berries', 'CanPickUpLoot:1b', 15)
  }
}
