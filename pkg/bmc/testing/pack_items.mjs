// What a data pack adds, on items and in the world: kept over a restart and over a kill, in both save formats; a client in
// creative mode may send it; and when the pack is gone, only what it added goes with it.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import * as P from '../../../tools/bot/lib/packets.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'
import { Server, freePort, sleep } from './server.mjs'
import { join, reason, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'

const text = s => ({ text: s })
const enchantment = { anvil_cost: 1, description: text('Greed'), effects: {}, max_cost: { base: 21, per_level_above_first: 11 }, max_level: 5, min_cost: { base: 1, per_level_above_first: 11 }, slots: ['mainhand'], supported_items: '#minecraft:enchantable/sharp_weapon', weight: 10 }
/** `aaa` comes before all of vanilla's and moves their numbers, `zzz` after them, with a number vanilla does not have. */
const KINDS = {
  enchantment, banner_pattern: { asset_id: 'minecraft:base', translation_key: 'x' }, painting_variant: { asset_id: 'minecraft:kebab', height: 1, width: 1 },
  jukebox_song: { comparator_output: 1, description: text('Song'), length_in_seconds: 100, sound_event: 'minecraft:music_disc.13' },
  trim_material: { description: text('Trim'), palette_id: 'minecraft:trim/gold' }, trim_pattern: { asset_id: 'minecraft:coast', decal: false, description: text('Trim') },
  instrument: { description: text('Horn'), range: 256, sound_event: 'minecraft:item.goat_horn.sound.0', use_duration: 7 }, damage_type: { exhaustion: 0, message_id: 'fall', scaling: 'never' },
  chicken_variant: { asset_id: 'minecraft:entity/chicken/chicken_cold', baby_asset_id: 'minecraft:entity/chicken/chicken_cold_baby', model: 'cold', spawn_conditions: [] },
}
const packDir = s => path.join(s.dir, 'world/datapacks/gt')
function addPack (s) {
  const put = (f, v) => { const p = path.join(packDir(s), f); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, JSON.stringify(v)) }
  put('pack.mcmeta', { pack: { description: 'greed', min_format: 129, max_format: 129 } })
  for (const [kind, v] of Object.entries(KINDS)) for (const n of ['aaa', 'zzz']) put(`data/gt/${kind}/${n}.json`, v)
}
async function start (s, format) {
  const old = s.ports; s.ports ??= [await freePort(), await freePort()]
  if (!old) {
    fs.mkdirSync(s.dir, { recursive: true })
    fs.writeFileSync(path.join(s.dir, 'server.properties'), Object.entries({ 'server-ip': '127.0.0.1', 'online-mode': 'false', 'white-list': 'false', 'level-type': 'minecraft\\:flat', 'generate-structures': 'false', 'chunk-format': format, gamemode: 'creative', 'server-port': s.ports[0], 'enable-rcon': 'true', 'rcon.port': s.ports[1], 'rcon.password': 'pw' }).map(([k, v]) => `${k}=${v}\n`).join(''))
  }
  await s.start({ keep: true })
  const r = new Rcon(s.ports[1]); assert.equal((await r.ask(1, 3, 'pw')).id, 1); let n = 10
  s.say = async line => (await r.ask(++n, 2, line)).text
}
const player = async s => { const b = await join(s.port, 'Rita'); assert.equal(b.state, 'play', reason(b)); await until_(async () => /Rita/.test(await s.say('list')), 9000, 'Rita'); return b }

/** Items by what they have of the pack and of vanilla, which must both be there again. */
const ITEMS = [
  ['diamond_sword', 'enchantments:{"gt:aaa":2,"gt:zzz":1,"minecraft:sharpness":3}', ['gt:aaa', 'gt:zzz', 'minecraft:sharpness']],
  ['enchanted_book', 'stored_enchantments:{"gt:zzz":1,"minecraft:mending":1}', ['gt:zzz', 'minecraft:mending']],
  ['stone', 'jukebox_playable:"gt:aaa"', ['gt:aaa']], ['music_disc_cat', 'jukebox_playable:"minecraft:cat"', ['music_disc_cat']],
  ['diamond_helmet', 'trim:{material:"gt:zzz",pattern:"gt:aaa"}', ['gt:zzz', 'gt:aaa']], ['iron_helmet', 'trim:{material:"minecraft:gold",pattern:"minecraft:coast"}', ['minecraft:gold', 'minecraft:coast']],
  ['white_banner', 'banner_patterns:[{color:"red",pattern:"gt:aaa"},{color:"blue",pattern:"minecraft:creeper"}]', ['gt:aaa', 'minecraft:creeper']],
  ['goat_horn', 'instrument:"gt:zzz"', ['gt:zzz']], ['goat_horn', 'instrument:"minecraft:sing_goat_horn"', ['minecraft:sing_goat_horn']],
  ['painting', '"painting/variant":"gt:aaa"', ['gt:aaa']], ['painting', '"painting/variant":"minecraft:bomb"', ['minecraft:bomb']], ['stick', 'damage_type:"gt:zzz"', ['gt:zzz']],
]
const nbt = ([id, more]) => `{id:"minecraft:${id}",count:1,components:{${more.replace(/(^|[{,])([a-z_]+):/, '$1"minecraft:$2":').replace('"painting/', '"minecraft:painting/')}}}`
const [SWORD, BOOK, , , , , BANNER] = ITEMS
const slots = ITEMS.map((x, k) => nbt(x).replace('{', `{Slot:${k}b,`)).join(',')
const both = SWORD[2]
/** Who has what: the line that makes it, how it is asked for, and the names that must be in the answer. */
const PLACES = [
  ['setblock 1 -50 1 ' + `chest{Items:[${slots},{Slot:20b,id:"minecraft:diamond",count:7}]}`, 'block 1 -50 1 Items', ITEMS.flatMap(x => x[2])],
  [`setblock 3 -50 1 shulker_box{Items:[{Slot:0b,id:"minecraft:bundle",count:1,components:{"minecraft:bundle_contents":[${nbt(SWORD)}]}}]}`, 'block 3 -50 1 Items', both],
  [`setblock 5 -50 1 white_banner{patterns:[{color:"red",pattern:"gt:aaa"},{color:"blue",pattern:"minecraft:creeper"}]}`, 'block 5 -50 1 patterns', BANNER[2]],
  [`setblock 7 -50 1 jukebox[has_record=true]{RecordItem:${nbt(ITEMS[2])}}`, 'block 7 -50 1 RecordItem', ['gt:aaa']],
  [`setblock 9 -50 1 lectern[has_book=true]{Book:{id:"minecraft:writable_book",count:1,components:{"minecraft:enchantments":{"gt:zzz":1,"minecraft:mending":1}}}}`, 'block 9 -50 1 Book', BOOK[2]],
  [`summon item 1.5 -59 3.5 {Item:${nbt(SWORD)},Age:-32768,Tags:["lying"]}`, 'lying Item', both],
  [`summon item_frame 1 -55 6 {Item:${nbt(SWORD)},Fixed:1b,Tags:["framed"]}`, 'framed Item', both],
  [`summon armor_stand 5 -60 5 {equipment:{head:${nbt(ITEMS[4])},mainhand:${nbt(SWORD)}},Tags:["stand"]}`, 'stand equipment', both],
  [`summon zombie 7 -60 5 {equipment:{mainhand:${nbt(SWORD)}},NoAI:1b,PersistenceRequired:1b,Tags:["zombie"]}`, 'zombie equipment', both],
  [`summon chest_minecart 9 -60 5 {Items:[${slots}],Tags:["cart"]}`, 'cart Items', ITEMS.flatMap(x => x[2])],
  [`summon item_display 11 -58 5 {item:${nbt(SWORD)},Tags:["shown"]}`, 'shown item', both],
  [`summon donkey 13 -60 5 {ChestedHorse:1b,Tame:1b,NoAI:1b,Items:[{Slot:1b,${nbt(SWORD).slice(1)}],Tags:["donkey"]}`, 'donkey Items', both],
  ['summon painting 1 -50 9 {variant:"gt:zzz",Tags:["picture"]}', 'picture variant', ['gt:zzz']],
  ['summon chicken 11 -60 9 {variant:"gt:aaa",NoAI:1b,Tags:["chicken"]}', 'chicken variant', ['gt:aaa']], ['summon chicken 13 -60 9 {variant:"minecraft:cold",NoAI:1b,Tags:["cold"]}', 'cold variant', ['minecraft:cold']],
]
const asked = q => q.startsWith('block ') ? `data get ${q}` : `data get entity @e[tag=${q.split(' ')[0]},limit=1] ${q.split(' ')[1]}`
async function look (s, names, note) {
  const wrong = []
  for (const [, q, want] of PLACES) {
    const told = await s.say(asked(q)); const missing = names(want).filter(w => !told.includes(w))
    if (missing.length) wrong.push(`${note}: ${q} has no ${missing}: ${told.slice(0, 500)}`)
  }
  return wrong
}
const own = async s => await s.say('data get entity Rita Inventory') + await s.say('data get entity Rita EnderItems') + await s.say('data get entity Rita equipment')
const OWN = [['hotbar.3', SWORD], ['enderchest.2', BOOK], ['armor.head', ITEMS[4]], ['weapon.offhand', ITEMS[7]], ['inventory.5', BANNER]]

async function whole (format) {
  const s = new Server(`pack-items-${format}`); fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true }); addPack(s)
  await start(s, format); await s.say('gamerule spawn_mobs false'); await s.say('forceload add 0 0'); let b = await player(s)
  // The number after all of vanilla's: a stone with it, as a client's creative menu sends it.
  const value = new Writer(); value.varint(1); value.varint(44); value.varint(1); const w = new Writer(); for (const v of [1, 1, 1, 0, 13, value.bytes().length]) w.varint(v); w.raw(value.bytes())
  b._send('play', 'set_creative_mode_slot', P.setCreativeModeSlot(36, w.bytes())); await sleep(500)
  const wrong = []
  if (b.closed) { wrong.push(`a creative client was thrown out: ${b.disconnectReason?.text}`); b = await player(s) } else if (!/gt:zzz/.test(await s.say('data get entity Rita Inventory'))) wrong.push('what a creative client sent is not there')
  for (const [line] of PLACES) { const told = await s.say(line); assert.match(told, /Changed|Summoned/, `${told}: ${line}`) }
  for (const [slot, item] of OWN) { const told = await s.say(`item replace entity Rita ${slot} with ${item[0]}[${item[1].replace(':', '=')}]`); assert.match(told, /Replaced/, `${told}: ${item[1]}`) }
  const mine = OWN.flatMap(x => x[1][2]); const lacks = async note => { const told = await own(s); return mine.filter(x => !told.includes(x)).map(x => `${note}: the player has no ${x}: ${told.slice(0, 500)}`) }
  wrong.push(...await look(s, x => x, 'made'), ...await lacks('made'))
  b.close(); await sleep(300); assert.equal((await s.stop()).code, 0)
  await start(s); await until_(async () => /passed/.test(await s.say('execute if entity @e[tag=cold]')), 9000, 'the entities'); b = await player(s)
  wrong.push(...await look(s, x => x, 'after a restart'), ...await lacks('after a restart'))
  await s.say('save-all flush'); await s.stop('SIGKILL')
  await start(s); await until_(async () => /passed/.test(await s.say('execute if entity @e[tag=cold]')), 9000, 'the entities'); b = await player(s)
  wrong.push(...await look(s, x => x, 'after a kill'), ...await lacks('after a kill'))
  b.close(); await sleep(300); assert.equal((await s.stop()).code, 0)
  // Without the pack: nothing of it is left, and what is vanilla's beside it is as it was.
  fs.rmSync(packDir(s), { recursive: true }); await start(s); await until_(async () => /passed/.test(await s.say('execute if entity @e[tag=cold]')), 9000, 'the entities'); b = await player(s)
  assert.match(await s.say('data get block 1 -50 1 Items'), /diamond", count: 7|count: 7[^}]*diamond"/, 'the diamonds beside them')
  for (const [k, item] of ITEMS.entries()) if (!item[2].some(x => x.startsWith('gt:'))) for (const x of item[2]) assert.ok((await s.say('data get block 1 -50 1 Items')).includes(x), `${k}: ${x}`)
  assert.match(await s.say(asked('cold variant')), /minecraft:cold/)
  for (const [, q] of PLACES) { const told = await s.say(asked(q)); if (/gt:/.test(told)) wrong.push(`without the pack: ${q}: ${told}`); if (process.env.SHOW) console.log(q, told.slice(0, 700)) }
  const told = await own(s); if (/gt:/.test(told)) wrong.push(`without the pack: the player: ${told}`); if (process.env.SHOW) console.log(told, s.log.split('\n').filter(l => /WARN|ERROR/.test(l)).join('\n').slice(0, 6000))
  b.close(); assert.equal((await s.stop()).code, 0); assert.equal(wrong.length, 0, `${wrong.length} faults:\n${wrong.join('\n')}`)
}
const tests = {
  async what_a_pack_adds_is_kept () { await whole('vanilla') },
  async what_a_pack_adds_is_kept_in_the_compact_format () { await whole('compact') },
}
await runTests(tests)
