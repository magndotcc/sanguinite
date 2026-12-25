// From an empty hand to a full set of enchanted diamond things, with the help of a village's traders.
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { UP } from '../player.mjs'
import { Writer } from '../../lib/wire.mjs'

/// Which piece an enchantment is for; the others take any of the piece's own.
const FOR = {
  sword: ['sharpness', 'smite', 'bane_of_arthropods', 'knockback', 'fire_aspect', 'looting', 'sweeping_edge', 'unbreaking', 'mending'],
  helmet: ['respiration', 'aqua_affinity'], boots: ['feather_falling', 'depth_strider', 'frost_walker'], leggings: ['swift_sneak'],
  chestplate: ['protection', 'fire_protection', 'blast_protection', 'projectile_protection', 'thorns'], pickaxe: ['efficiency', 'fortune', 'silk_touch']
}

async function career (s) {
  const o = await s.floor(8, 8, { wide: 12 })
  // Five times as fast: the server's ticks count, not the seconds.
  await s.must('gamerule advance_time true'); await s.must('time set 1000'); await s.must('tick rate 100')
  await s.must(`setworldspawn ${o.x} ${o.y} ${o.z}`)
  const p = await s.join('Beginner')
  await s.bring(p, o)
  same('what a beginner has', p.describe(), 'nothing')
  const enchantments = p.registryData.get('minecraft:enchantment').entries.map(e => (e.id ?? e.key ?? e.name).replace('minecraft:', ''))

  // The land: two walls of what a mine has, three high, and beyond the second a hall for traders.
  const PLAN = [['oak_log', 7], ['stone', 11], ['coal_ore', 3], ['iron_ore', 3], ['lapis_ore', 2], ['diamond_ore', 31], ['obsidian', 4], ['coal_block', 53]]
  const places = [], land = {}
  for (const z of [-4, 4]) for (let x = -9; x <= 9; x++) for (const y of [2, 1, 0]) places.push(plus(o, x, y, z))
  for (const [name, n] of PLAN) land[name] = places.splice(0, n)
  for (const [name, all] of Object.entries(land)) for (const at of all) await s.set(at, name)
  const hall = [['armorer', 'blast_furnace', -4], ['librarian', 'lectern', 4]].map(([job, block, x]) => ({ job, block, at: plus(o, x, 0, 8), work: plus(o, x, 0, 7) }))
  for (const { at } of hall) {
    for (const [dx, dz] of [[-1, 0], [1, 0], [0, 1]]) for (const y of [0, 1]) await s.set(plus(at, dx, y, dz), 'glass')
    await s.set(plus(at, 0, 1, -1), 'glass')
    await s.must(`summon villager ${at.x + 0.5} ${at.y} ${at.z + 0.5}`)
  }
  const anvil = plus(o, 0, 0, 7), chest = plus(o, 9, 0, 0)
  await s.set(anvil, 'anvil')
  // What a village keeps: books, and the tools of its trades.
  await s.set(chest, 'chest{Items:[{Slot:0b,id:"minecraft:book",count:3},{Slot:1b,id:"minecraft:lectern",count:1},{Slot:2b,id:"minecraft:blast_furnace",count:1}]}')
  await p.sees(land.oak_log[0], 'oak_log')

  const fetched = []
  const fetch = async name => fetched.push((await s.server.run(`execute as @e[type=item,nbt={Item:{id:"minecraft:${name}"}}] at ${p.name} run tp @s ~ ~ ~`)).text)
  /// Breaks all of a kind, `ticks` each (`took` in gathering.mjs), and picks up what comes out.
  const mine = async (name, tool, ticks, gives, least) => {
    const had = p.count(gives)
    if (tool) await grab(tool); else await p.empty()
    const side = at => at.z + 0.5 + (at.z < o.z ? 2 : -2)
    const order = [...land[name]].sort((a, b) => a.z - b.z || a.x - b.x || b.y - a.y)
    for (const at of order) {
      if (Math.abs(p.at.x - at.x - 0.5) > 1.6 || Math.abs(p.at.z - side(at)) > 0.4) await p.walk(at.x + 0.5, side(at), { within: 0.3 })
      p.look(at.z < o.z ? 180 : 0, 0); p.startDig(at); p.endDig(at)
      await p.sees(at, 'air', ticks * 10 + 4000, `${name} breaks under ${tool ?? 'the hand'}`)
    }
    const lying = () => p.lying(gives, 40) // the widest vein has 17 blocks, and things roll
    await until(async () => {
      if (p.count(gives) - had >= least && !lying().length) return true
      const e = lying()[0]
      // Right to it: who stops on the edge of the block before it stands half a block too high to take it.
      // What lies on or in the wall is out of reach for this body, which can't climb: it is brought.
      if (e && (e.y > o.y + 1.5 || !await p.walk(e.x, e.z, { within: 0.02, timeout: 2000 }).then(() => true, () => false))) { await fetch(gives); await sleep(250) }
      return false
    }, 60000, () => `${order.length} ${name} give ${p.count(gives) - had} ${gives}, at least ${least} are due; there lie ${p.near('item', 40).map(e => `${e.data[8]?.count} ${e.data[8]?.name} at ${e.x.toFixed(1)} ${e.y.toFixed(1)} ${e.z.toFixed(1)}`).join(', ') || 'none'}; the ores were at ${order.slice(0, 3).map(a => `${a.x} ${a.y} ${a.z}`).join(', ')}; ${p.name} at ${JSON.stringify(p.at)}; brought: ${fetched.slice(-4).join(' / ') || 'nothing'}; ${p.describe()}`)
    // Things may have rolled behind the wall: back out through the hole that was made.
    const gap = order.find(at => at.y === o.y && at.x === Math.floor(p.at.x)) ?? order.find(at => at.y === o.y) ?? order[0]
    try { await p.walk(gap.x + 0.5, p.at.z, { within: 0.15, timeout: 3000 }); await p.walk(gap.x + 0.5, side(gap), { within: 0.3, timeout: 3000 }) } catch { await s.bring(p, plus(gap, 0, o.y - gap.y, gap.z < o.z ? 2 : -2)) }
  }
  /// Into the hand from anywhere, by the number key.
  const grab = async name => {
    const c = p.cells.findIndex((v, i) => i < 36 && v?.name === name); assert(c >= 0, `no ${name}: ${p.describe()}`)
    if (c >= 9) { await p.click(c, 8, 2); await sleep(50) }
    await p.hold(name)
  }
  const table = plus(o, 0, 0, 0), furnace = plus(o, 2, 0, 0), magic = plus(o, -2, 0, 0)
  const approach = async at => { if (Math.hypot(at.x + 0.5 - p.at.x, at.z + 0.5 - p.at.z) > 3) await p.walk(at.x + 0.5, at.z + 0.5 + (at.z < o.z + 5 ? 1.6 : -1.6), { within: 0.4 }) }
  /// `where`: the item for each place of the table.
  const craft = async (gives, n, where) => {
    await approach(table); await p.open(table, 'crafting')
    const had = p.count(gives)
    for (const [slot, name] of Object.entries(where)) await p.put(name, Number(slot))
    await p.inSlot(0, gives, n, 3000, `the table should make ${gives}`); await p.shift(0); await p.has(gives, had + n); await p.shut()
  }
  const all = (name, ...slots) => Object.fromEntries(slots.map(k => [k, name]))

  // Wood, stone, iron, diamonds: each tool for the next.
  await mine('oak_log', null, 60, 'oak_log', 7)
  await p.put('oak_log', 1, 7); await p.inSlot(0, 'oak_planks', 4); await p.shift(0); await p.has('oak_planks', 28)
  for (const slot of [1, 2, 3, 4]) await p.put('oak_planks', slot)
  await p.inSlot(0, 'crafting_table', 1); await p.shift(0); await p.has('crafting_table', 1)
  await p.walk(table.x + 0.5, table.z + 2.1, { within: 0.3 })
  await grab('crafting_table'); await p.place(plus(table, 0, -1, 0), UP, 'crafting_table')
  for (let k = 0; k < 3; k++) await craft('stick', 4, all('oak_planks', 1, 4))
  const pick = (what, gives) => craft(gives, 1, { ...all(what, 1, 2, 3), ...all('stick', 5, 8) })
  await pick('oak_planks', 'wooden_pickaxe')
  await mine('stone', 'wooden_pickaxe', 23, 'cobblestone', 11)
  await pick('cobblestone', 'stone_pickaxe')
  await craft('furnace', 1, all('cobblestone', 1, 2, 3, 4, 6, 7, 8, 9))
  await mine('coal_ore', 'stone_pickaxe', 23, 'coal', 3); await mine('iron_ore', 'stone_pickaxe', 23, 'raw_iron', 3)
  await p.walk(furnace.x + 0.5, furnace.z + 2.1, { within: 0.3 })
  await grab('furnace'); await p.place(plus(furnace, 0, -1, 0), UP, 'furnace')
  await p.open(furnace, 'furnace'); await p.put('raw_iron', 0, 3); await p.put('coal', 1)
  await p.inSlot(2, 'iron_ingot', 3, 15000, 'three iron in 600 ticks'); await p.shift(2); await p.shut()
  await pick('iron_ingot', 'iron_pickaxe')
  await mine('lapis_ore', 'iron_pickaxe', 15, 'lapis_lazuli', 8); await mine('diamond_ore', 'iron_pickaxe', 15, 'diamond', 31)
  await pick('diamond', 'diamond_pickaxe')
  await mine('obsidian', 'diamond_pickaxe', 188, 'obsidian', 4); await mine('coal_block', 'diamond_pickaxe', 19, 'coal_block', 53)
  await approach(chest); await p.open(chest, 'generic_9x3'); for (const k of [0, 1, 2]) await p.shift(k); await p.has('book', 3); await p.shut()
  await craft('enchanting_table', 1, { 2: 'book', ...all('diamond', 4, 6), ...all('obsidian', 5, 7, 8, 9) })
  await craft('diamond_helmet', 1, all('diamond', 1, 2, 3, 4, 6)); await craft('diamond_chestplate', 1, all('diamond', 1, 3, 4, 5, 6, 7, 8, 9))
  await craft('diamond_leggings', 1, all('diamond', 1, 2, 3, 4, 6, 7, 9)); await craft('diamond_boots', 1, all('diamond', 1, 3, 4, 6))
  await craft('diamond_sword', 1, { ...all('diamond', 2, 5), 8: 'stick' })
  await p.has('diamond', 0, 1000, 'all diamonds are used')
  const mined = p.xp.total; assert(!p.healths.some(h => h.health <= 0), 'the beginner died in the mine')

  // ---- the hall

  const trades = async v => {
    await p.empty().catch(() => p.hold('diamond_pickaxe')); p.interact(v)
    await until(() => p.window?.offers, 2000, 'the trader opens nothing'); return p.window.offers
  }
  const buy = async (index, from, once = false) => {
    const f = p.window.offers[index], had = p.count(f.gives.name), w = new Writer(); w.varint(index); p.send('play', 'select_trade', w)
    await until(() => p.slot(2)?.name === f.gives.name, 2000, () => `offer ${index} of the ${from}: ${f.cost.count} ${f.cost.name}${f.also ? ` and ${f.also.count} ${f.also.name}` : ''} for ${f.gives.name}, laid out ${[0, 1, 2].map(k => p.slot(k) && `${p.slot(k).count} ${p.slot(k).name}`).join(', ')}`)
    if (once) { await p.click(2); await p.click(p.slotOf(p.cells.findIndex((c, i) => i < 36 && !c))) } else await p.shift(2)
    return p.count(f.gives.name) - had
  }
  const villager = place => p.near('villager', 30).sort((a, b) => Math.hypot(a.x - place.at.x - 0.5, a.z - place.at.z - 0.5) - Math.hypot(b.x - place.at.x - 0.5, b.z - place.at.z - 0.5))[0]
  let tries = 0
  /// Gives the villager their trade by setting its block before them, and again until they offer what is wanted.
  const employ = async (place, wanted) => {
    const v = villager(place), seen = []
    await approach(place.work)
    for (let k = 0; k < 40; k++) {
      tries++
      await grab(place.block); await p.place(plus(place.work, 0, -1, 0), UP, place.block); await sleep(150)
      const offers = await until(async () => { try { const f = await trades(v); return f.length && f } catch { return false } }, 20000, () => `the villager never becomes ${place.job}: ${JSON.stringify(v.data)}`)
      const said = offers.map(f => `${f.cost.count} ${f.cost.name} for ${f.gives.name}${JSON.stringify(f.gives.parts.stored_enchantments ?? '')}`); seen.push(said.join(' or '))
      same(`offers of a new ${place.job}`, offers.length, 2)
      const index = offers.findIndex(wanted); await p.shut()
      if (index >= 0) return { v, index }
      // Who has traded with nobody yet loses the trade with the block.
      await grab('diamond_pickaxe'); p.startDig(place.work); p.endDig(place.work); await p.sees(place.work, 'air', 4000)
      // It may have rolled to the villager's feet.
      await until(async () => { if (!p.count(place.block)) { await sleep(300); await fetch(place.block); await sleep(200) } return p.count(place.block) }, 6000, `the ${place.block} does not come back`)
      await approach(place.work); await sleep(300)
    }
    throw new Error(`${seen.length} times a new ${place.job}, and never the right offer: ${seen.slice(-8).join('; ')}`)
  }
  // Coal for emeralds, 16 times; then the smith has to work before there is more.
  const [smith, scribe] = hall
  const unpack = async () => { const n = Math.min(7, p.count('coal_block')); if (!n) return; await p.put('coal_block', 1, n); await p.shift(0); await until(() => !p.slot(0), 2000, 'coal stays in the grid') }
  const armorer = await employ(smith, f => f.cost.name === 'coal')
  const sell = async times => {
    let made = 0
    while (made < times) {
      if (p.count('coal') < 64) await unpack()
      if (p.count('coal') < 15) break
      await approach(smith.work); const offers = await trades(armorer.v), i = offers.findIndex(f => f.cost.name === 'coal')
      if (offers[i].out) { await p.shut(); break }
      made += await buy(i, 'armorer'); await sleep(100); await p.shut()
    }
    return made
  }
  const first = await sell(99)
  same('emeralds before the armorer has to work', first, 16)
  // Five trades are ten points, and that is the second level; the menu says so once the villager has thought about it.
  await until(async () => { await trades(armorer.v); const level = p.window.level, n = p.window.offers.length; await p.shut(); await sleep(200); return level === 2 && n === 4 }, 10000, 'the armorer does not rise to the second level')
  await s.must('time set 2500')
  await until(async () => { const f = (await trades(armorer.v))[armorer.index]; await p.shut(); await sleep(400); return f.uses === 0 }, 40000, 'the armorer never works at the blast furnace again')
  const second = await sell(16)
  assert(second >= 14, `after work the armorer buys ${second} times; the coal is enough for 15, for fewer if the price rose`)

  // A book that goes on one of the pieces, for what there is.
  const money = p.count('emerald')
  const piece = name => Object.keys(FOR).find(k => FOR[k].includes(name))
  const librarian = await employ(scribe, f => f.gives.name === 'enchanted_book' && f.cost.count <= money && piece(enchantments[Object.keys(f.gives.parts.stored_enchantments)[0]]))
  await approach(scribe.work); const [offer] = (await trades(librarian.v)).slice(librarian.index)
  const [[number, level]] = Object.entries(offer.gives.parts.stored_enchantments), spell = enchantments[number], target = `diamond_${piece(spell)}`
  same('a book costs one book more', `${offer.also?.count} ${offer.also?.name}`, '1 book')
  // With shift it would go on as long as books and emeralds last.
  await buy(librarian.index, 'librarian', true); await p.shut(); await p.has('enchanted_book', 1); await p.has('emerald', money - offer.cost.count); await p.has('book', 1)

  // The other five on the table, one level and one lapis each.
  await p.walk(magic.x + 0.5, magic.z + 2.1, { within: 0.3 }); await grab('enchanting_table'); await p.place(plus(magic, 0, -1, 0), UP, 'enchanting_table')
  const set = Object.keys(FOR).map(k => `diamond_${k}`)
  for (const name of set.filter(n => n !== target)) {
    await p.open(magic, 'enchantment'); await p.put(name, 0); await p.put('lapis_lazuli', 1, 1)
    const was = p.xp.level, cost = await until(() => p.window.data[0] > 0 && p.window.data[0], 3000, `no offers for ${name}`)
    assert(was >= cost, `${was} levels from ${mined} points are not enough for ${cost}`)
    const w = new Writer(); w.varint(p.window.id); w.varint(0); p.send('play', 'container_button_click', w)
    await until(() => p.slot(0)?.parts.enchantments, 3000, `${name} was not enchanted`); await until(() => p.xp.level === was - 1, 2000, () => `one level is the price, ${was} became ${p.xp.level}`)
    await p.shift(0); await p.shut()
  }
  // The last by the book on the anvil.
  await p.walk(anvil.x + 0.5, anvil.z - 1.6, { within: 0.4 }); await p.open(anvil, 'anvil')
  await p.put(target, 0); await p.put('enchanted_book', 1); await p.inSlot(2, target, 1, 3000, `${spell} on ${target}`)
  const price = p.window.data[0], before = p.xp.level
  assert(price > 0 && price <= before, `the anvil wants ${price} levels, there are ${before}`)
  same(`${spell} on ${target}`, p.slot(2).parts.enchantments?.[number], level)
  await p.shift(2); await until(() => p.stackOf(target)?.parts.enchantments, 2000, 'nothing came from the anvil'); await until(() => p.xp.level === before - price, 2000, () => `the anvil costs ${price}, ${before} became ${p.xp.level}`); await p.shut()

  for (const [k, name] of ['boots', 'leggings', 'chestplate', 'helmet'].entries()) {
    await p.shift(p.slotOf(p.cells.findIndex(c => c?.name === `diamond_${name}`)))
    await until(() => p.cells[36 + k]?.name === `diamond_${name}`, 2000, `diamond_${name} is not put on`)
  }
  const bare = set.filter(n => !Object.keys(p.stackOf(n)?.parts.enchantments ?? {}).length)
  assert(!bare.length, `without an enchantment: ${bare.join(', ')}`)
  const now = await p.stats()
  same('trades counted', now('custom:traded_with_villager'), first + second + 1); same('things enchanted', now('custom:enchant_item'), 5)
  same('diamond ores counted', now('mined:diamond_ore'), 31); same('helmets made', now('crafted:diamond_helmet'), 1)
  for (const key of ['story.mine_stone', 'story.iron_tools', 'story.mine_diamond', 'story.shiny_gear', 'story.enchant_item', 'adventure.trade']) assert(p.heard(`advancements.${key}.title`), `the advancement ${key} was not told`)
  return `${mined} experience from the mine, ${first} and ${second} emeralds, ${tries} tries at the workplaces, ${spell} ${level} for ${offer.cost.count} emeralds on ${target}, then ${p.xp.level} levels left`
}

export default [
  { name: 'career', about: 'from an empty hand to a full set of enchanted diamond things, with an armorer and a librarian who get their trade', run: career, limit: 280, off: ['merchant_offers'] }
]
