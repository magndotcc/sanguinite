// Plays a world with a bit of everything in it, for vanilla's classes to read (played.sh):
//   node pkg/mcsave/tools/played.mjs NAMES.json [SECONDS] [compact]
// NAMES.json has the registries' names, {entity_type, block, block_entity_type}, from vanilla's reports. The world stays in
// $BMC_SCRATCH/played/world, in vanilla's format; with `compact` it is played in ours and then converted.
import { execFileSync } from 'child_process'
import fs from 'fs'
import path from 'path'
import { fileURLToPath } from 'url'
import { Server, freePort, sleep } from '../../bmc/testing/server.mjs'
import { join, until_ } from '../../bmc/testing/client.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'

const names = JSON.parse(fs.readFileSync(process.argv[2])), seconds = Number(process.argv[3] ?? 40), format = process.argv[4] ?? 'vanilla'
const s = new Server('played'); const port = await freePort()
await s.start({ props: { 'chunk-format': format, 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'level-type': 'minecraft:normal', 'level-seed': '5', gamemode: 'creative', 'view-distance': '6', 'enable-command-block': 'true', 'generate-structures': 'true', difficulty: 'normal' } })
const r = new Rcon(port); await r.ask(1, 3, 'pw'); let n = 10
const say = async line => { const id = ++n; r.s.write(Rcon.packet(id, 2, line)); let a; await until_(() => r.closed || (a = r.got.find(p => p.id === id)), 150000, 'the answer to ' + line); if (!a) throw new Error('RCON closed: ' + s.log.slice(-600)); return a.text }
const failed = []
const must = async (line, want = null) => { const t = await say(line); if (/<--\[HERE\]|Unknown|Unable|Could not|Invalid|No .* (was|were) found|cannot/i.test(t) || (want && !want.test(t))) failed.push(line.slice(0, 120) + ' => ' + t.slice(0, 160)); return t }
const bots = {}
for (const who of ['Ada', 'Ben', 'Cleo', 'Dan']) bots[who] = await join(s.port, who, { until: b => b.joined })
await must('gamerule mob_griefing false'); await must('forceload add 0 0 160 160'); await must('tp Ada 80 215 80')
await until_(async () => /passed/.test(await say('execute if loaded 150 200 150')), 60000, 'the land')
// A place of its own in the sky, so that nothing of the land is in the way.
for (let x = 0; x < 160; x += 32) for (let z = 0; z < 160; z += 32) await must(`fill ${x} 199 ${z} ${x + 31} 199 ${z + 31} stone`)
// Every block, each on its own; those that need others may fall.
let i = 0
const cell = (k, y) => [2 + (k % 50) * 3, y, 2 + Math.floor(k / 50) * 3]
for (const b of names.block) { if (/fire$|lava$|water$|tnt|portal|gateway|_bed$/.test(b)) { i++; continue } const [x, y, z] = cell(i++, 200); r.s.write(Rcon.packet(++n, 2, `setblock ${x} ${y} ${z} ${b}`)) }
await say('list')
// Things in and on them.
await must('fill 2 220 2 60 220 40 stone')
const at = k => `${3 + (k % 14) * 4} 221 ${3 + Math.floor(k / 14) * 4}`
const tiles = [
  'chest[facing=east]{Items:[{Slot:0b,id:"minecraft:diamond_sword",count:1,components:{"minecraft:enchantments":{"minecraft:sharpness":5},"minecraft:custom_name":"Edge"}},{Slot:5b,id:"minecraft:shulker_box",count:1,components:{"minecraft:container":[{slot:3,item:{id:"minecraft:apple",count:4}}]}}],CustomName:"Loot",lock:{items:"minecraft:stick"}}',
  'barrel{LootTable:"minecraft:chests/simple_dungeon",LootTableSeed:5L}', 'furnace{Items:[{Slot:0b,id:"minecraft:iron_ore",count:9},{Slot:1b,id:"minecraft:coal",count:3}]}', 'smoker{Items:[{Slot:0b,id:"minecraft:beef",count:9},{Slot:1b,id:"minecraft:coal",count:3}]}',
  'brewing_stand{Items:[{Slot:3b,id:"minecraft:nether_wart",count:2},{Slot:0b,id:"minecraft:potion",count:1,components:{"minecraft:potion_contents":{potion:"minecraft:water"}}},{Slot:4b,id:"minecraft:blaze_powder",count:2}]}',
  'campfire{Items:[{Slot:0b,id:"minecraft:cod",count:1}]}', 'oak_sign{front_text:{messages:["one",{text:"two",color:"red"},"",""],color:"blue",has_glowing_text:1b},is_waxed:1b}', 'oak_hanging_sign{back_text:{messages:["","x","",""]}}',
  'jukebox{RecordItem:{id:"minecraft:music_disc_cat",count:1}}', 'lectern[has_book=true]{Book:{id:"minecraft:written_book",count:1,components:{"minecraft:written_book_content":{title:"T",author:"A",pages:["p1","p2"]}}},Page:1}',
  'player_head{profile:{name:"Somebody"}}', 'white_banner{patterns:[{pattern:"minecraft:cross",color:"red"}]}', 'beehive{bees:[{entity_data:{id:"minecraft:bee"},ticks_in_hive:5,min_ticks_in_hive:600}],flower_pos:[I;3,221,3]}',
  'spawner{SpawnData:{entity:{id:"minecraft:zombie"}},Delay:200s}', 'trial_spawner', 'vault', 'command_block{Command:"say hi",CustomName:"Cmd"}', 'repeating_command_block{Command:"scoreboard players add #loop kills 1",auto:1b}',
  'structure_block{name:"a:b",mode:"SAVE",sizeX:3}', 'jigsaw{name:"a:n",pool:"minecraft:empty",target:"a:t"}', 'beacon{primary_effect:"minecraft:speed"}', 'conduit', 'decorated_pot{sherds:["minecraft:brick","minecraft:angler_pottery_sherd","minecraft:brick","minecraft:brick"],item:{id:"minecraft:emerald",count:3}}',
  'chiseled_bookshelf{Items:[{Slot:2b,id:"minecraft:book",count:1}],last_interacted_slot:2}', 'suspicious_sand{LootTable:"minecraft:archaeology/desert_well",LootTableSeed:7L}', 'hopper{Items:[{Slot:0b,id:"minecraft:stone",count:30}]}', 'dispenser{Items:[{Slot:0b,id:"minecraft:arrow",count:30}]}',
  'dropper', 'crafter{Items:[{Slot:0b,id:"minecraft:oak_log",count:3}],disabled_slots:[I;4,5]}', 'sculk_catalyst', 'sculk_sensor', 'calibrated_sculk_sensor', 'sculk_shrieker', 'comparator', 'daylight_detector', 'enchanting_table{CustomName:"E"}', 'ender_chest', 'bell', 'creaking_heart', 'shulker_box{Items:[{Slot:1b,id:"minecraft:egg",count:3}]}', 'end_gateway{Age:5L}', 'flower_pot',
]
for (let k = 0; k < tiles.length; k++) await must(`setblock ${at(k)} ${tiles[k]}`, /Changed/)
// Everybody, alone and in towers. The dragon has its own fight.
await must('fill 70 220 2 158 220 70 stone'); await must('fill 70 221 2 158 221 2 glass')
i = 0
for (const e of names.entity_type) { if (/ender_dragon|minecraft:player|wither$|fishing_bobber|warden|minecraft:item$/.test(e)) continue; const x = 74 + (i % 20) * 4, z = 6 + Math.floor(i / 20) * 5; i++; const t = await say(`summon ${e} ${x} 222 ${z}`); if (!/Summoned/.test(t)) failed.push(e + ' => ' + t) }
for (const line of [
  'summon pig 20 222 60 {Passengers:[{id:"minecraft:zombie",Passengers:[{id:"minecraft:chicken"}]}]}', 'summon oak_boat 24 222 60 {Passengers:[{id:"minecraft:cow"},{id:"minecraft:villager"}]}', 'summon chest_minecart 28 222 60 {Items:[{Slot:4b,id:"minecraft:gold_ingot",count:9}]}',
  'summon horse 32 222 60 {Tame:1b,equipment:{saddle:{id:"minecraft:saddle",count:1},body:{id:"minecraft:iron_horse_armor",count:1}}}', 'summon donkey 36 222 60 {Tame:1b,ChestedHorse:1b,Items:[{Slot:1b,id:"minecraft:apple",count:2}]}', 'summon armor_stand 40 222 60 {ShowArms:1b,Pose:{Head:[10f,0f,0f]},equipment:{mainhand:{id:"minecraft:bow",count:1}}}',
  'summon item_frame 44 222 60 {Facing:1b,Item:{id:"minecraft:clock",count:1},ItemRotation:3b}', 'summon text_display 48 222 60 {text:{text:"Hi",bold:true},billboard:"center"}', 'summon block_display 48 224 60 {block_state:{Name:"minecraft:oak_stairs",Properties:{facing:"east"}}}', 'summon item_display 48 226 60 {item:{id:"minecraft:stick",count:1}}',
  'summon area_effect_cloud 52 222 60 {Radius:3f,Duration:9000,potion_contents:{potion:"minecraft:healing"}}', 'summon villager 56 222 60 {VillagerData:{profession:"minecraft:librarian",level:3,type:"minecraft:plains"}}', 'summon zombie_villager 60 222 60 {ConversionTime:9000}', 'summon wolf 64 222 60 {Owner:"Ada",Sitting:1b}', 'summon interaction 66 222 60 {width:2f}',
  'summon falling_block 20 240 66 {BlockState:{Name:"minecraft:anvil"},Time:1}', 'summon tnt 24 222 66 {fuse:30000s}', 'summon item 28 222 66 {Item:{id:"minecraft:nether_star",count:1},Age:-32768s}', 'summon experience_orb 32 222 66 {Value:20s}', 'summon wandering_trader 36 222 66',
]) await must(line, /Summoned/)
// What the world keeps beside its chunks.
for (const line of ['scoreboard objectives add kills dummy "Kills"', 'scoreboard objectives setdisplay sidebar kills', 'scoreboard players set Ada kills 7', 'team add red "Reds"', 'team join red Ada', 'team modify red color red', 'bossbar add my:bar "Bar"', 'bossbar set my:bar players Ada', 'data merge storage my:box {a:5,b:[1,2]}', 'worldborder set 20000 600', 'weather thunder 9000', 'time set 13000', 'stopwatch create my:watch', 'random reset my:seq 5', 'gamerule keep_inventory true', 'setworldspawn 8 200 8', 'loot give Ada loot minecraft:chests/simple_dungeon']) await must(line)
// Players with things, effects and places of their own.
await must('give Ada minecraft:filled_map'); await must('give Ada minecraft:bundle[bundle_contents=[{id:"minecraft:egg",count:3}]]'); await must('effect give Ada minecraft:speed 900 2'); await must('xp add Ada 77 levels'); await must('attribute Ada minecraft:scale base set 1.2')
await must('advancement grant Ada only minecraft:story/mine_stone'); await must('spawnpoint Ada 80 221 80'); await must('damage Ada 3'); await must('item replace entity Ada armor.head with minecraft:diamond_helmet[trim={material:"minecraft:gold",pattern:"minecraft:coast"}]')
await must('tp Ben 80 222 85'); await must('ride Ben mount @e[type=horse,limit=1]')
await must('execute in minecraft:the_nether run tp Cleo 8 80 8'); await must('execute in minecraft:the_end run tp Dan 0 90 30')
await must('execute in minecraft:the_nether run forceload add 0 0 48 48'); await must('execute in minecraft:the_end run forceload add -32 -32 32 32')
// Structures begun, and a village with a raid.
for (const [w, x, z] of [['village_plains', 600, 600], ['pillager_outpost', 900, 600], ['mineshaft', 600, 900], ['ocean_ruin_cold', 900, 900], ['trial_chambers', 1200, 600]]) { 
  await must(`forceload add ${x - 96} ${z - 96} ${x + 144} ${z + 144}`)
  for (const [a, b] of [[-96, -96], [144, -96], [-96, 144], [144, 144], [24, 24]]) await until_(async () => /passed/.test(await say(`execute if loaded ${x + a} 100 ${z + b}`)), 90000, 'land for ' + w)
  await must(`place structure minecraft:${w} ${x + 20} 100 ${z + 20}`, /Generated/); await must(`forceload remove ${x - 96} ${z - 96} ${x + 144} ${z + 144}`); await must(`forceload add ${x} ${z} ${x + 60} ${z + 60}`)
}
await must('gamemode survival Ben'); await must('ride Ben dismount'); await must('spreadplayers 620 620 0 8 false Ben', /Spread/); await must('effect give Ben minecraft:resistance 900 4'); await must('effect give Ben minecraft:bad_omen 900 1')
// The omen takes half a minute to become a raid; the game runs ahead meanwhile.
await must('tick sprint 45s'); await until_(() => /Sprint completed/.test(s.log), 150000, 'the sprint')
// The dragon's fight begins by itself; it is hurt, and one of its crystals is gone.
await must('execute in minecraft:the_end run damage @e[type=ender_dragon,limit=1] 30', /damage/); await must('execute in minecraft:the_end run kill @e[type=end_crystal,limit=1]')
for (let k = 0; k < seconds; k++) { await sleep(1000); if (k % 5 === 0) await say('execute as @a at @s run tp @s ~ ~ ~ ~20 ~') }
await say('save-all flush'); const from = performance.now(), told = s.log.length, end = await s.stop('SIGTERM', 60000), took = performance.now() - from
console.log(`played ${seconds} s, exit code ${end.code}, stopped in ${Math.round(took)} ms`)
if (took > 5000 || end.code !== 0) console.log(s.log.slice(told).split('\n').map(l => '  stop: ' + l.slice(0, 200)).join('\n'))
for (const f of failed.slice(0, 40)) console.log('  not done: ' + f)
console.log(s.log.split('\n').filter(l => /\b(WARN|ERROR)\b/.test(l) && !/OFFLINE|authenticate|hacker|online-mode|start\.dat|No key layers/.test(l)).slice(0, 12).map(l => '  ' + l.slice(0, 220)).join('\n'))
if (format === 'compact') {
  const root = path.join(path.dirname(fileURLToPath(import.meta.url)), '../../..')
  console.log('  ' + execFileSync(process.env.BMC_BIN || path.join(root, 'build/bmc'), ['convert', 'vanilla', 'converted'], { cwd: s.dir, encoding: 'utf8', env: { ...process.env, BMC_DATA: path.join(root, 'build/bmc.dat') } }).trim().split('\n').at(-1))
  fs.renameSync(path.join(s.dir, 'world'), path.join(s.dir, 'ours')); fs.renameSync(path.join(s.dir, 'converted'), path.join(s.dir, 'world'))
}
process.exit(end.code)
