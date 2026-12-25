// Villagers, enchanting, commands, and two players who see each other.
import { assert, same, near, until, sleep, plus, text, Waiting } from '../stage.mjs'
import { UP, EAST } from '../player.mjs'
import { effect, stateOf } from '../ids.mjs'
import { Reader, Writer } from '../../lib/wire.mjs'
import { decodeLevelChunk } from '../../lib/chunks.mjs'

// data/minecraft/villager_trade/farmer/1, of which a villager has two.
const FARMER = ['15 beetroot for 1 emerald', '22 carrot for 1 emerald', '1 emerald for 6 bread', '26 potato for 1 emerald', '20 wheat for 1 emerald']

async function trade (s) {
  const p = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o)
  const v = await s.saved(p, 'villager', plus(o, 2, 0, 0))
  await p.empty(); p.interact(v)
  await s.sign('trading with villagers', () => p.window, 3000, 'a click on a farmer opens nothing')
  await until(() => p.window?.offers, 3000, 'the menu came without offers')
  await p.opened('merchant')
  const offers = p.window.offers
  const known = offers.map(f => `${f.cost.count} ${f.cost.name} for ${f.gives.count} ${f.gives.name}`)
  same('offers of a new farmer', offers.length, 2)
  for (const f of known) assert(FARMER.includes(f), `a farmer of the first level never offers ${f}`)
  const f = offers[0]
  same('how often it can be done', f.most, 16)
  await s.give(p, f.cost.name, f.cost.count)
  const w = new Writer(); w.varint(0); p.send('play', 'select_trade', w)
  await p.inSlot(0, f.cost.name, f.cost.count, 2000, 'the price is laid out')
  await p.inSlot(2, f.gives.name, f.gives.count, 2000, 'the goods are laid out')
  await p.shift(2)
  await p.has(f.gives.name, f.gives.count); await p.has(f.cost.name, 0)
  await p.inSlot(0, null, 0, 2000, 'the price is paid')
  await until(() => p.xp?.total > 0 || p.near('experience_orb').length, 3000, 'a trade gives 3 to 6 experience, here none')
  return known[0]
}

/** What the three offers cost without bookshelves: three rolls of 1 to 8 from Java's generator, each with an empty roll for the shelves. */
function offersWithoutShelves (seed) {
  let x = (BigInt(seed) ^ 0x5DEECE66Dn) & 0xFFFFFFFFFFFFn
  const next = () => { x = (x * 0x5DEECE66Dn + 0xBn) & 0xFFFFFFFFFFFFn; return Number(x >> 17n) }
  return [0, 1, 2].map(i => {
    const roll = (next() >> 28) + 1; next()
    const cost = i === 0 ? Math.max(Math.floor(roll / 3), 1) : i === 1 ? Math.floor(roll * 2 / 3) + 1 : roll
    return cost > i ? cost : 0
  })
}

async function enchant (s) {
  const p = await s.join(), o = await s.floor(8, 8), at = plus(o, 2, 0, 0)
  await s.bring(p, o)
  await s.set(at, 'enchanting_table'); await p.sees(at, 'enchanting_table')
  await s.give(p, 'iron_sword'); await s.give(p, 'lapis_lazuli', 5)
  await s.must(`experience set ${p.name} 30 levels`)
  await s.sign('experience levels', () => p.xp?.level === 30, 2000, () => `/experience set 30 levels: the client was told ${JSON.stringify(p.xp)}`)
  await p.open(at, 'enchantment')
  await p.put('iron_sword', 0); await p.put('lapis_lazuli', 1, 5)
  // The seed decides what is offered; an offer below its place in the list is none (0), so the third may be missing.
  const seed = Number(/(-?\d+)\s*$/.exec(await s.must(`data get entity ${p.name} XpSeed`))?.[1] ?? NaN)
  // 0 is right for somebody new: vanilla rolls it only when it reads a saved player (Player.readAdditionalSaveData).
  assert(Number.isInteger(seed), 'the server does not know the seed of the enchantments')
  const costs = offersWithoutShelves(seed), best = costs.findLastIndex(c => c > 0)
  const d = await until(() => costs.every((c, i) => p.window.data[i] === c && (p.window.data[4 + i] >= 0) === c > 0) && p.window.data, 3000, () => `for the seed ${seed} the offers cost ${costs}, here: ${JSON.stringify(p.window.data)}`)
  const clue = [d[4 + best], d[7 + best]], price = best + 1
  const w = new Writer(); w.varint(p.window.id); w.varint(best); p.send('play', 'container_button_click', w)
  await until(() => p.slot(0)?.parts.enchantments, 3000, 'the sword was not enchanted')
  const got = p.slot(0).parts.enchantments
  same(`the level of the enchantment that was shown (${clue[0]})`, got[clue[0]], clue[1])
  await until(() => p.xp.level === 30 - price, 2000, () => `offer ${price} costs ${price} levels, 30 became ${p.xp.level}`)
  await p.inSlot(1, 'lapis_lazuli', 5 - price, 2000, 'the lapis was used')
  return `offers for ${costs} levels, enchantments ${JSON.stringify(got)}`
}

/// Somebody who was made an operator before they came. In small letters: offline, that is whom a name nobody knows stands for.
async function operator (s, at = null) {
  const name = 'op' + Math.random().toString(36).slice(2, 9)
  await s.must(`op ${name}`)
  const p = await s.join(name)
  if (at) await s.bring(p, at)
  return p
}

async function command_op (s) {
  const p = await s.join()
  const names = () => { const t = p.commandsTree; return t ? t.nodes[t.root].children.map(i => t.nodes[i].literal) : [] }
  assert(!names().includes('gamemode'), 'who is no operator is offered /gamemode')
  const from = p.mark()
  await s.must(`op ${p.name}`)
  const tree = await p.waitFor(x => x.name === 'commands', 2000, from).catch(() => { throw new Error('a new operator is not sent the commands') })
  assert(tree.payload.length > 0, 'a new operator is sent an empty commands packet, which disconnects a real client')
  assert(names().includes('gamemode'), 'a new operator is not offered /gamemode')
  assert(p.packets.slice(from).some(x => x.name === 'entity_event' && x.payload.readInt32BE(0) === p.id && x.payload[4] === 28), 'no entity event 28, permission level 4')
  await p.say('gamemode creative'); await until(() => p.gameMode === 1 || p.packets.some(x => x.name === 'game_event' && x.decoded.event === 3), 2000, 'the new operator may not use /gamemode')
  await s.must(`deop ${p.name}`)
  await until(() => !names().includes('gamemode'), 2000, 'still offered /gamemode after /deop')
  return `${names().length} commands left after /deop`
}

async function commands_not_allowed (s) {
  const p = await s.join()
  const t = await p.say('give @s diamond')
  assert(JSON.stringify(t.content).includes('command.unknown.command'), `who is no operator is told ${t.text || JSON.stringify(t.content)}`)
  await sleep(300); same('diamonds', p.count('diamond'), 0)
  return 'an unknown command to those who may not'
}

async function command_give (s) {
  const p = await operator(s)
  const t = await p.say('give @s diamond_sword[enchantments={sharpness:5},damage=7]')
  assert(JSON.stringify(t.content).includes('commands.give.success.single'), `answer: ${JSON.stringify(t.content)}`)
  await p.has('diamond_sword', 1)
  const got = p.stackOf('diamond_sword').parts
  assert(got.damage === 7 && Object.values(got.enchantments ?? {})[0] === 5, `the sword has ${JSON.stringify(got)}`)
  await p.say('give @s cobblestone 130'); await p.has('cobblestone', 130)
  same('stacks of cobblestone', p.cells.filter(c => c?.name === 'cobblestone').map(c => c.count).sort((a, b) => b - a).join(' '), '64 64 2')
  await p.say('clear @s cobblestone 70'); await p.has('cobblestone', 60)
  return 'with components, in stacks, and cleared'
}

async function command_tp (s) {
  const o = await s.floor(40, 8), p = await operator(s, o)
  let from = p.moves
  await p.say(`tp @s ${o.x + 3.25} ${o.y} ${o.z - 2.5} 90 10`)
  await until(() => p.moves > from, 2000, 'no player_position')
  near('x', p.at.x, 43.25, 0.01); near('z', p.at.z, 5.5, 0.01); near('yaw', p.yaw, 90); near('pitch', p.pitch, 10)
  from = p.moves; await p.settle()
  await p.say('tp ~-2 ~ ~1'); await until(() => p.moves > from, 2000, 'no player_position for ~ ~ ~')
  near('x', p.at.x, 41.25, 0.01); near('z', p.at.z, 6.5, 0.01)
  const q = await s.join(); from = q.moves
  await p.say(`tp ${q.name} @s`); await until(() => q.moves > from, 2000, 'the other player was not moved')
  near('x of the other', q.at.x, p.at.x, 0.01)
  return 'to a place, relative, and to a player'
}

async function command_time (s) {
  const p = await operator(s)
  const day = p.registryData.get('minecraft:world_clock').entries.findIndex(e => e.id === 'minecraft:overworld')
  const clock = () => p.clocks.get(day)
  await p.say('time set noon'); await until(() => clock() === 6000, 2500, () => `noon is 6000, the client has ${clock()}`)
  await p.say('time set 13000'); await until(() => clock() === 13000, 2500, () => `the client has ${clock()}`)
  await p.say('time add 500'); await until(() => clock() === 13500, 2500, () => `the client has ${clock()}`)
  await s.must('gamerule advance_time true'); await sleep(2500)
  const now = Number(/(\d+)/.exec(await s.must('time query time'))[1])
  assert(now >= 13540 && now <= 13575, `2.5 s later it should be about 13550, it is ${now}`)
  return `noon, 13000, 13500 and on to ${now}`
}

async function command_gamemode (s) {
  const o = await s.floor(8, 8), p = await operator(s, o)
  const flags = () => p.packets.filter(x => x.name === 'player_abilities').at(-1)?.decoded.flags
  for (const [mode, number, want] of [['creative', 1, 13], ['adventure', 2, 0], ['spectator', 3, 7], ['survival', 0, 0]]) {
    const from = p.mark()
    await p.say(`gamemode ${mode}`)
    await until(() => p.packets.slice(from).some(x => x.name === 'game_event' && x.decoded.event === 3 && x.decoded.param === number), 2000, `no game event for ${mode}`)
    await sleep(100)
    same(`abilities in ${mode}`, flags(), want)
  }
  // Survival means it: a block does not break at a touch, and falls hurt again.
  const at = plus(o, 1, 0, 1); await s.set(at, 'stone'); await p.sees(at, 'stone')
  p.startDig(at); await sleep(500); same('stone after one touch', p.blockName(at), 'stone')
  return 'all four'
}

async function command_kill (s) {
  const o = await s.floor(8, 8), p = await operator(s, o)
  await p.command('kill @s')
  await s.sign('death', () => p.dead, 2500, '/kill @s leaves them alive')
  await until(() => p.heard('commands.kill.success.single'), 1000, 'no answer to /kill')
  const kill = p.packets.find(x => x.name === 'player_combat_kill')
  assert(JSON.stringify(kill?.decoded.message ?? '').includes('death.attack.genericKill'), `the death message is ${JSON.stringify(kill?.decoded.message)}`)
  return 'dead by command'
}

async function command_summon (s) {
  const o = await s.floor(8, 8), p = await operator(s, o)
  const cow = await s.summon(p, 'cow', plus(o, 2, 0, 0), '{NoAI:1b,Health:4f}')
  near('its place', cow.x, o.x + 2.5, 0.01); near('its health', cow.data[9], 4)
  await p.say('kill @e[type=cow]')
  await until(() => !p.entities.has(cow.id), 3000, 'the killed cow stays')
  return 'a cow came and went'
}

async function command_effect (s) {
  const p = await operator(s)
  await p.say('effect give @s speed 30 1')
  const e = await s.sign('effects', () => p.effects.get(effect('speed')), 2000, `/effect give speed: ${p.lastText()}`)
  same('level', e.level, 1); assert(e.ticks > 560 && e.ticks <= 600, `30 s are 600 ticks, here ${e.ticks}`)
  await p.say('effect clear @s speed'); await until(() => !p.effects.has(effect('speed')), 2000, 'speed stays after /effect clear')
  await p.say('effect give @s poison 10')
  await until(() => p.health.health < 20, 3000, 'poison does not hurt')
  await p.say('effect clear @s'); await p.say('effect give @s instant_health'); await until(() => p.health.health === 20, 2000, () => `instant health leaves ${p.health.health}`)
  return 'speed, poison and health'
}

async function command_locate (s) {
  const p = await operator(s)
  const biomes = p.registryData.get('minecraft:worldgen/biome').entries.map(e => e.id)
  const t = await p.say('locate biome minecraft:forest', 25000)
  const said = JSON.stringify(t.content, (k, v) => typeof v === 'bigint' ? Number(v) : v)
  if (said.includes('locate.biome.not_found')) throw new Waiting('/locate biome', 'no forest within 6400 blocks')
  assert(said.includes('commands.locate.biome.success'), `answer: ${said.slice(0, 300)}`)
  // The coordinates are in the text's click event, `/tp @s x y z`.
  const m = /tp @s (-?\d+) (~|-?\d+) (-?\d+)/.exec(said)
  assert(m && m[2] !== '~', `no place to click on in ${said.slice(0, 300)}`)
  const at = { x: Number(m[1]), y: Number(m[2]), z: Number(m[3]) }
  await s.must(`gamemode spectator ${p.name}`)
  p.held_still = true
  await s.must(`tp ${p.name} ${at.x} ${at.y} ${at.z}`)
  const c = await until(() => p.world.get(`${at.x >> 4},${at.z >> 4}`), 25000, `no chunk at the place found, ${text(at)}`)
  const chunk = decodeLevelChunk(c.payload), section = chunk.sections[at.y + 64 >> 4]
  const found = new Set()
  for (let i = 0; i < 64; i++) found.add(biomes[section.biomes.valueAt(i)])
  assert(found.has('minecraft:forest'), `at ${text(at)} there is ${[...found].join(', ')}, no forest`)
  return `a forest at ${text(at)}`
}

async function command_locate_structure (s) {
  const p = await operator(s)
  const t = await p.say('locate structure #minecraft:village', 40000)
  const said = JSON.stringify(t.content, (k, v) => typeof v === 'bigint' ? Number(v) : v)
  if (said.includes('locate.structure.not_found')) throw new Waiting('/locate structure', 'no village within 100 chunks')
  assert(said.includes('commands.locate.structure.success'), `answer: ${said.slice(0, 300)}`)
  return said.match(/tp @s [^"]*/)?.[0] ?? ''
}

async function two_players (s) {
  const a = await s.join(), b = await s.join(), o = await s.floor(8, 8)
  await s.bring(a, o); await s.bring(b, plus(o, 0, 0, 4))
  const seen = await until(() => b.entities.get(a.id), 3000, 'the second player does not see the first')
  await a.walk(o.x + 3.5, o.z + 1.5)
  await until(() => Math.hypot(seen.x - a.at.x, seen.y - a.at.y, seen.z - a.at.z) < 0.01, 2000, () => `after a walk they stand at ${a.at.x.toFixed(3)} ${a.at.z.toFixed(3)}, for the other at ${seen.x.toFixed(3)} ${seen.z.toFixed(3)}`)
  a.sneak(true); await until(() => seen.data[6] === 5, 2000, 'sneaking is not seen (pose 5)')
  a.sneak(false); await until(() => seen.data[6] === 0, 2000, 'standing up again is not seen')
  await s.give(a, 'stone', 5); await s.give(a, 'iron_pickaxe'); await s.give(a, 'diamond_helmet')
  await a.hold('stone'); await until(() => seen.worn[0]?.name === 'stone', 2000, () => `the stone in the hand is not seen: ${JSON.stringify(seen.worn[0])}`)
  const cell = a.cells.findIndex(c => c?.name === 'diamond_helmet')
  await a.shift(a.slotOf(cell))
  await until(() => Object.values(seen.worn).some(w => w?.name === 'diamond_helmet'), 2000, 'the helmet is not seen')
  const from = b.mark(); a.swing()
  await until(() => b.packets.slice(from).some(x => x.name === 'swing_animation'), 2000, 'the swing is not seen')
  const at = plus(o, 3, 0, 3)
  await a.place(plus(at, 0, -1, 0), UP, 'stone'); await b.sees(at, 'stone', 2000, 'the other sees the stone')
  await a.hold('iron_pickaxe'); const mark = b.mark(); await a.dig(at, 8)
  await b.sees(at, 'air', 2000, 'the other sees it go')
  assert(b.packets.slice(mark).some(x => x.name === 'block_destruction'), 'the cracks in the stone are not seen')
  assert(b.packets.slice(mark).some(x => x.name === 'level_event' && x.payload.readInt32BE(0) === 2001), 'the other does not hear the block break (level event 2001)')
  // Something thrown to the other.
  await a.hold('stone'); await a.lookAt({ x: b.at.x, y: b.at.y + 1, z: b.at.z }); a.drop(true)
  const item = await until(() => b.lying('stone', 10)[0], 2000, 'the thrown stack is not seen')
  same('stones thrown', item.data[8].count, 4); await a.has('stone', 0)
  await sleep(2200)
  if (b.entities.has(item.id)) await b.walk(item.x, item.z, { within: 0.3 })
  await b.has('stone', 4, 3000, 'thrown by one, picked up by the other')
  await a.chat('hello there')
  await until(() => b.packets.some(x => /_chat$/.test(x.name ?? '') && x.decoded?.text?.includes('hello there')), 2000, 'the chat does not arrive')
  const id = a.id
  await a.leave()
  await until(() => !b.entities.has(id), 3000, 'who left still stands there')
  await until(() => b.heard('multiplayer.player.left'), 2000, 'nobody says that they left')
  return 'walk, sneak, hold, wear, swing, build, dig, throw, talk, leave'
}

async function advancements (s) {
  const p = await s.join('Miner'), q = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o); await s.bring(q, plus(o, 3, 0, 0))
  const told = (who, id, from = 0) => who.packets.slice(from).find(x => x.name === 'update_advancements' && x.payload.includes(id))
  await until(() => p.packets.some(x => x.name === 'update_advancements' && x.payload[0] === 1), 2000, 'nobody is told their advancements on joining (the first packet starts anew)')
  const from = p.mark()
  await s.give(p, 'crafting_table')
  await s.sign('advancements', () => told(p, 'minecraft:story/root', from), 2500, 'a crafting table in the inventory reaches nothing')
  await sleep(300)
  assert(!q.heard('chat.type.advancement'), 'the root of a tree is announced')
  await s.give(p, 'cobblestone')
  await until(() => told(p, 'minecraft:story/mine_stone', from), 2500, 'cobblestone in the inventory does not reach "Stone Age"')
  for (const who of [p, q]) await until(() => who.heard('chat.type.advancement.task') && who.heard('advancements.story.mine_stone.title'), 2000, () => `${who === p ? 'who reached it' : 'the other player'} does not read of it; last heard: ${who.lastText()}`)
  const said = q.texts.length
  await s.must('gamerule show_advancement_messages false')
  await s.give(p, 'iron_ingot')
  await until(() => told(p, 'minecraft:story/smelt_iron', from), 2500, 'an iron ingot does not reach "Acquire Hardware"')
  await sleep(300)
  assert(!q.heard('chat.type.advancement', said), 'announced although the rule forbids it')
  await s.must('gamerule show_advancement_messages true')
  // It is kept, told on joining and not reached a second time.
  await p.leave()
  const again = await s.join('Miner'), heard = q.texts.length
  await until(() => again.packets.some(x => x.name === 'update_advancements' && x.payload[0] === 1 && x.payload.includes('minecraft:story/mine_stone')), 3000, 'after joining again "Stone Age" is not among their advancements')
  await s.give(again, 'cobblestone'); await sleep(500)
  assert(!q.heard('chat.type.advancement', heard), 'reached and announced a second time')
  return 'Stone Age, told to both; Acquire Hardware in silence'
}

async function spectating (s) {
  const p = await s.join(), q = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o); await s.bring(q, plus(o, -4, 0, 0))
  const cow = await s.summon(p, 'cow', plus(o, 2, 0, 0), '{NoAI:1b}')
  await s.must(`gamemode spectator ${p.name}`); await sleep(200)
  p.hit(cow); await sleep(500)
  assert(!p.packets.some(x => x.name === 'damage_event'), 'a spectator hurts a cow')
  const camera = () => { const c = p.packets.filter(x => x.name === 'set_camera').at(-1); return c && new Reader(c.payload).varint() }
  const watch = e => { const w = new Writer(); w.varint(e.id + 1); p.send('play', 'spectator_action', w) }
  watch(cow)
  await s.sign('looking through the eyes of others', () => camera() === cow.id, 2500, 'a click on a cow does not take a spectator into it')
  const place = async who => (await s.must(`data get entity ${who} Pos`)).match(/\[(.*)\]/)[1].split(',').map(parseFloat)
  await s.must(`tp @e[type=cow] ${o.x + 3.5} ${o.y} ${o.z + 2.5}`); await sleep(300)
  const [x, , z] = await place(p.name)
  near('x of a spectator in a cow that went away', x, o.x + 3.5, 0.01); near('z of it', z, o.z + 2.5, 0.01)
  p.sneak(true)
  await until(() => camera() === p.id, 2000, 'sneaking does not leave the cow')
  p.sneak(false); await sleep(200)
  // Out of the list of players: straight to somebody.
  const w = new Writer(), from = p.moves; w.uuid(p.entities.get(q.id).uuid); p.send('play', 'teleport_to_entity', w)
  await until(() => p.moves > from && Math.hypot(p.at.x - q.at.x, p.at.z - q.at.z) < 0.1, 2500, 'the list of players takes a spectator nowhere')
  // No camera for those who play.
  const seen = p.mark()
  await s.must(`gamemode survival ${p.name}`); await s.bring(p, o); watch(cow); await sleep(500)
  assert(!p.packets.slice(seen).some(x => x.name === 'set_camera'), 'a survival player looks through the eyes of a cow')
  return 'into a cow, along with it, out again and to another player'
}

async function exchange (s) {
  const a = await s.join(), b = await s.join(), o = await s.floor(8, 8)
  const chest = plus(o, 2, 0, 0); await s.set(chest, 'chest')
  await s.bring(a, plus(o, 2, 0, -1)); await s.bring(b, plus(o, 2, 0, 1)); await a.sees(chest, 'chest'); await b.sees(chest, 'chest')
  await s.give(a, 'diamond', 6); await s.give(b, 'emerald', 9)
  // Both look into the same chest: what one does the other sees.
  await a.open(chest, 'generic_9x3'); await b.open(chest, 'generic_9x3')
  await a.put('diamond', 4, 6); await b.inSlot(4, 'diamond', 6, 2000, 'what one puts into the chest the other does not see')
  await b.put('emerald', 5, 9); await a.inSlot(5, 'emerald', 9, 2000, 'what one puts into the chest the other does not see')
  await b.shift(4); await a.shift(5)
  await b.has('diamond', 6); await a.has('emerald', 9)
  await a.inSlot(4, null, 0, 2000, 'what the other took is still shown'); await b.inSlot(5, null, 0, 2000, 'what the other took is still shown')
  // Both grab the same stack at once, over and over: there is never more or less of it.
  let last = b, to = a
  for (let n = 0; n < 6; n++) {
    await last.shift(last.slotOf(last.cells.findIndex(c => c?.name === 'diamond')))
    const slot = await until(() => { const i = a.window.own.findIndex(c => c?.name === 'diamond'); return i >= 0 && i + 1 }, 2000, 'the diamonds are not in the chest') - 1
    await Promise.all([a.shift(slot), b.shift(slot)]); await sleep(250)
    const has = [a.count('diamond'), b.count('diamond')]
    assert(has[0] + has[1] === 6 && has.includes(0), `both grabbed the 6 diamonds: ${has[0]} and ${has[1]}`)
    ;[last, to] = has[0] ? [a, b] : [b, a]
  }
  await a.shut(); await b.shut()
  // The server says so too, not only the pictures of the two.
  const all = async (who, item) => Number(/(\d+)/.exec((await s.server.run(`clear ${who.name} ${item} 0`)).text.replace(who.name, ''))?.[1] ?? 0)
  same('diamonds of both by the server', await all(a, 'diamond') + await all(b, 'diamond'), 6)
  // From hand to hand.
  await last.hold('diamond').catch(async () => { await s.must(`clear ${last.name} diamond`); await s.give(last, 'diamond', 6); await last.hold('diamond') })
  await last.lookAt({ x: to.at.x, y: to.at.y + 1, z: to.at.z }); last.drop(true)
  await last.has('diamond', 0)
  const item = await until(() => to.lying('diamond', 10)[0], 2000, 'the thrown diamonds are not seen')
  // They land between the two, within reach of both: whoever threw steps back before they can be picked up.
  await last.walk(last.at.x, last.at.z + (last === a ? -2 : 2))
  await sleep(2200)
  if (to.entities.has(item.id)) await to.walk(item.x, item.z, { within: 0.4 })
  await to.has('diamond', 6, 3000, 'thrown by one, picked up by the other')
  return 'by the chest, six fights over a stack, and by hand'
}

const world = { 'level-type': 'minecraft\\:normal' }
export default [
  { name: 'trade', about: 'buy or sell with a farmer', run: trade, saved: [{ id: 'villager', x: 10.5, y: -60, z: 8.5, nbt: '{NoAI:1b,VillagerData:{profession:"minecraft:farmer",level:1,type:"minecraft:plains"}}' }], off: ['merchant_offers'] },
  { name: 'enchant', about: 'a sword on the enchanting table', run: enchant, off: ['container_set_data'] },
  { name: 'commands_not_allowed', about: 'players who are no operators', run: commands_not_allowed, off: ['system_chat'] },
  { name: 'command_op', about: '/op and /deop of somebody who is here', run: command_op, off: ['entity_event'] },
  { name: 'command_give', about: '/give and /clear', run: command_give, off: ['container_set_slot', 'set_player_inventory', 'container_set_content'] },
  { name: 'command_tp', about: '/tp to places and players', run: command_tp, off: ['system_chat'] },
  { name: 'command_time', about: '/time set and add', run: command_time, off: ['set_time'] },
  { name: 'command_gamemode', about: '/gamemode', run: command_gamemode, off: ['game_event'] },
  { name: 'command_kill', about: '/kill of a player', run: command_kill, off: ['set_health'] },
  { name: 'command_summon', about: '/summon and /kill of a mob', run: command_summon, off: ['add_entity'] },
  { name: 'command_effect', about: '/effect', run: command_effect, off: ['update_mob_effect'] },
  { name: 'command_locate', about: '/locate biome, and what is there', run: command_locate, props: world, limit: 90, off: ['level_chunk_with_light'] },
  { name: 'command_locate_structure', about: '/locate structure', run: command_locate_structure, props: { ...world, 'generate-structures': 'true' }, limit: 90, off: ['system_chat'] },
  { name: 'two_players', about: 'what one does the other sees', run: two_players, limit: 90, off: ['set_equipment'] },
  { name: 'advancements', about: 'reach two, be told, and have them after joining again', run: advancements, off: ['update_advancements'] },
  { name: 'spectating', about: 'look through the eyes of a cow and go to a player', run: spectating, off: ['set_camera'] },
  { name: 'exchange', about: 'two players at one chest, both grabbing the same stack, and from hand to hand', run: exchange, limit: 90, off: ['container_set_slot', 'container_set_content'] }
]
