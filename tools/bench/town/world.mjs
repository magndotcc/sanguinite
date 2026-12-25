// The world of the scene `town`: what people build on a server they live on. Only console commands that every server with vanilla's
// commands understands, always the same ones, so that all of them get the same towns. Used by ./scene.mjs.
//
// A town is 96 by 96 blocks, levelled. Its places count from its north-west corner, y 0 is where people stand.

/// The middles of the towns with the height of the land there, on fairly flat places of the seed measure.mjs uses.
export const TOWNS = [[600, 71, 200], [1300, 68, -300], [900, 66, 900]]
/// Where people live alone, far from everybody: on dry land those who wander about, on the water those who dig below it.
export const HUTS = [[300, 68, 1900], [-400, 65, -1800], [-2100, 75, -1500], [400, 81, -600]]
export const MINES = [[-1700, 63, 300], [2300, 63, 1200], [1300, 63, -2200], [-1200, 63, 2400]]
export const SIZE = 96

const items = (all) => `Items:[${all.map(([name, count], i) => `{Slot:${i}b,id:"minecraft:${name}",count:${count}}`).join(',')}]`
const full = (name, n = 27, count = 64) => items(Array.from({ length: n }, () => [name, count]))
export const SORTED = ['cobblestone', 'dirt', 'iron_ingot', 'gold_ingot', 'coal', 'redstone', 'wheat', 'oak_log', 'sand', 'bone']
const JOBS = [['farmer', 'composter'], ['librarian', 'lectern'], ['toolsmith', 'smithing_table'], ['cleric', 'brewing_stand'], ['butcher', 'smoker'], ['armorer', 'blast_furnace'], ['mason', 'stonecutter'], ['cartographer', 'cartography_table'], ['fletcher', 'fletching_table'], ['weaponsmith', 'grindstone']]
const ANIMALS = ['cow', 'sheep', 'pig', 'chicken']

/// The commands that make one town whose corner is at `ox`, `oy`, `oz`: [what, command] each.
export function town (ox, oy, oz) {
  const all = []; let what = ''
  const at = (x, y, z) => `${ox + x} ${oy + y} ${oz + z}`
  const say = c => all.push([what, c])
  const fill = (x0, y0, z0, x1, y1, z1, block, how = '') => say(`fill ${at(x0, y0, z0)} ${at(x1, y1, z1)} ${block}${how && ' ' + how}`)
  const set = (x, y, z, block) => say(`setblock ${at(x, y, z)} ${block}`)
  const summon = (x, y, z, kind, nbt = '') => say(`summon ${kind} ${ox + x} ${oy + y} ${oz + z}${nbt && ' ' + nbt}`)
  const E = SIZE - 1

  what = 'land'
  for (let y = 42; y >= 0; y -= 3) fill(0, y, 0, E, y + 2, E, 'air')
  for (let y = -19; y < -4; y += 3) for (const wet of ['air', 'water']) fill(0, y, 0, E, y + 2, E, 'dirt', 'replace ' + wet)
  fill(0, -4, 0, E, -2, E, 'dirt'); fill(0, -1, 0, E, -1, E, 'grass_block')
  for (let x = 6; x < SIZE; x += 12) for (let z = 6; z < SIZE; z += 12) set(x, -1, z, 'sea_lantern')
  fill(45, -1, 0, 50, -1, E, 'dirt_path'); fill(0, -1, 45, E, -1, 50, 'dirt_path')

  what = 'villagers'
  fill(4, -1, 4, 25, 5, 21, 'oak_planks', 'hollow'); fill(13, 0, 21, 14, 0, 21, 'oak_fence_gate[facing=south]'); fill(13, 1, 21, 14, 1, 21, 'glass_pane')
  for (let x = 6; x < 25; x += 6) for (const z of [8, 16]) set(x, 5, z, 'sea_lantern')
  JOBS.forEach(([job, block], i) => {
    const x = 5 + 2 * i
    set(x, 0, 7, 'red_bed[facing=north,part=foot]'); set(x, 0, 6, 'red_bed[facing=north,part=head]')
    set(x, 0, 19, block)
    summon(x + 0.5, 0, 16.5, 'villager', `{PersistenceRequired:1b,Xp:10,VillagerData:{profession:"minecraft:${job}",level:2,type:"minecraft:plains"}}`)
  })
  set(14, 0, 12, 'bell[attachment=floor]')

  what = 'storage'
  fill(28, -1, 4, 43, 5, 21, 'spruce_planks', 'hollow'); fill(35, 0, 21, 36, 1, 21, 'air')
  for (const x of [32, 39]) for (const z of [8, 16]) set(x, 5, z, 'sea_lantern')
  for (let i = 0; i < 6; i++) for (const z of [9, 12]) {
    set(30 + 2 * i, 0, z, `chest[facing=south,type=right]{${full(SORTED[i], 20)}}`); set(31 + 2 * i, 0, z, `chest[facing=south,type=left]{${full(SORTED[i + 3], 13, 32)}}`)
  }
  for (let x = 29; x <= 42; x++) for (let y = 1; y <= 4; y++) summon(x + 0.5, y + 0.5, 5.03, 'item_frame', `{Facing:3b,Item:{id:"minecraft:${SORTED[(x + y) % 10]}",count:1}}`)

  what = 'furnaces'
  for (let x = 28; x <= 43; x++) {
    set(x, -2, 24, 'chest'); set(x, -1, 24, 'hopper[facing=down]')
    set(x, 0, 24, `furnace[facing=south]{Items:[{Slot:1b,id:"minecraft:coal",count:64}]}`)
    set(x, 2, 24, `chest[type=single]{${full(x % 2 ? 'raw_iron' : 'sand', 27)}}`); set(x, 1, 24, 'hopper[facing=down]')
  }

  what = 'pens'
  ;[[54, 2], [75, 2], [54, 23], [75, 23]].forEach(([x, z], i) => {
    fill(x, 0, z, x + 17, 0, z, 'oak_fence'); fill(x, 0, z + 17, x + 17, 0, z + 17, 'oak_fence')
    fill(x, 0, z + 1, x, 0, z + 16, 'oak_fence'); fill(x + 17, 0, z + 1, x + 17, 0, z + 16, 'oak_fence')
    for (let k = 0; k < 15; k++) summon(x + 3.5 + k % 5 * 2.5, 0, z + 4.5 + Math.floor(k / 5) * 4, ANIMALS[i], '{PersistenceRequired:1b}')
  })

  what = 'fields'
  for (const [z, crop] of [[53, 'wheat[age=2]'], [59, 'carrots[age=1]'], [65, 'potatoes[age=3]']]) {
    fill(0, -1, z, 40, -1, z + 4, 'farmland[moisture=7]'); fill(0, 0, z, 40, 0, z + 4, crop)
    fill(0, 0, z + 2, 40, 0, z + 2, 'air'); fill(0, -1, z + 2, 40, -1, z + 2, 'water')
  }

  what = 'sorters'
  for (const x0 of [1, 23]) sorter(x0, 76)
  // A line of hoppers from a chest of mixed things; under it ten filters, each of which lets go of its own item when it holds more than 41.
  function sorter (x0, z) {
    fill(x0, -1, z, x0 + 20, -1, z + 5, 'stone')
    // A little of everything first: the first stack goes first, and an item takes 8 ticks.
    const mixed = Array.from({ length: 27 }, (_, i) => [SORTED[i % 10], i < 10 ? 2 : 14])
    set(x0 + 20, 3, z, 'chest')
    for (let i = 0; i < 9; i++) {
      const x = x0 + 1 + 2 * i
      set(x, 0, z, 'chest'); set(x, 1, z + 1, 'stone'); set(x, 1, z + 2, 'stone'); set(x, 1, z + 3, 'stone'); set(x, 0, z + 2, 'stone'); set(x, 0, z + 4, 'stone')
      set(x, 0, z + 3, 'repeater[facing=south]'); set(x, 0, z + 1, 'redstone_wall_torch[facing=north]')
      set(x, 1, z, 'hopper[facing=down]')
      set(x, 2, z, `hopper[facing=south]{Items:[{Slot:0b,id:"minecraft:${SORTED[i]}",count:41},${[1, 2, 3, 4].map(k => `{Slot:${k}b,id:"minecraft:stick",count:1,components:{"minecraft:custom_name":"filter"}}`).join(',')}]}`)
      set(x, 2, z + 1, 'comparator[facing=north]'); set(x, 2, z + 2, 'redstone_wire'); set(x, 2, z + 3, 'redstone_wire'); set(x, 1, z + 4, 'redstone_wire')
    }
    fill(x0, 3, z, x0 + 19, 3, z, 'hopper[facing=east]')
    set(x0, 4, z, `chest{${items(mixed)}}`)
  }

  what = 'clocks'
  for (const x of [2, 10, 18, 26]) { // two observers that watch each other: a lamp behind the one, a piston behind the other
    fill(x, -1, 90, x + 5, -1, 93, 'stone')
    set(x, 0, 91, 'redstone_lamp'); set(x + 3, 0, 91, 'sticky_piston[facing=up]'); set(x + 3, 1, 91, 'stone')
    set(x + 1, 0, 91, 'observer[facing=east]'); set(x + 2, 0, 91, 'observer[facing=west]')
  }
  for (const x of [34, 39]) { // one item that goes to and fro between two hoppers
    fill(x, -1, 90, x + 3, -1, 93, 'stone')
    set(x + 1, 0, 91, 'hopper[facing=west]'); set(x, 0, 91, 'hopper[facing=east]{Items:[{Slot:0b,id:"minecraft:stick",count:1}]}')
    set(x, 0, 92, 'comparator[facing=north]'); set(x, 0, 93, 'redstone_lamp')
  }

  what = 'rails'
  for (const c of loop(ox + 53, oy, oz + 53)) say(c)
  ;['minecart', 'chest_minecart', 'hopper_minecart', 'minecart'].forEach((kind, i) => summon(84.5 - 5 * i, 0.0625, 94.5, kind, '{Motion:[-0.4d,0d,0d]}'))

  what = 'spawner'
  fill(4, -1, 26, 14, 4, 36, 'cobblestone', 'hollow')
  set(9, 0, 31, 'spawner{Delay:40s,MinSpawnDelay:100s,MaxSpawnDelay:200s,SpawnCount:4s,MaxNearbyEntities:8s,RequiredPlayerRange:16s,SpawnRange:4s,SpawnData:{entity:{id:"minecraft:zombie"}}}')

  what = 'mob farm'
  // Two dark floors over a shaft; water carries what steps off them to the hole in the middle.
  fill(58, 22, 58, 77, 31, 77, 'cobblestone'); fill(66, 0, 66, 69, 21, 69, 'glass')
  for (const y of [24, 28]) {
    fill(59, y + 1, 59, 76, y + 2, 76, 'air')
    fill(59, y, 67, 76, y, 68, 'air'); fill(67, y, 59, 68, y, 76, 'air')
  }
  fill(67, 1, 67, 68, 28, 68, 'air'); fill(67, 1, 66, 68, 1, 66, 'air')
  set(66, 0, 68, 'chest'); set(67, 0, 67, 'hopper[facing=east]'); set(68, 0, 67, 'hopper[facing=south]'); set(68, 0, 68, 'hopper[facing=west]'); set(67, 0, 68, 'hopper[facing=west]')
  for (const y of [24, 28]) for (const k of [67, 68]) { set(59, y, k, 'water'); set(76, y, k, 'water'); set(k, y, 59, 'water'); set(k, y, 76, 'water') }
  return all
}

// A ring of rails, 42 by 42, with a nether portal across its northern side. A round takes longer than the 300 ticks for which nothing goes
// through a portal twice, so every cart changes the dimension each time it comes by, and keeps the chunks on both sides loaded.
const PORTAL = 20
function loop (x0, y, z0) {
  const all = []; const E = 41; const at = (x, h, z) => `${x0 + x} ${y + h} ${z0 + z}`
  const fill = (a, b, c, d, e, f, block) => all.push(`fill ${at(a, b, c)} ${at(d, e, f)} ${block}`); const set = (x, h, z, block) => all.push(`setblock ${at(x, h, z)} ${block}`)
  fill(0, -1, 0, E, -1, 0, 'stone'); fill(0, -1, E, E, -1, E, 'stone'); fill(0, -1, 0, 0, -1, E, 'stone'); fill(E, -1, 0, E, -1, E, 'stone')
  const strong = i => i % 6 === 3
  for (let i = 1; i < E; i++) if (strong(i)) { set(i, -1, 0, 'redstone_block'); set(i, -1, E, 'redstone_block'); set(0, -1, i, 'redstone_block'); set(E, -1, i, 'redstone_block') }
  // They come in one block higher than they go out: a cart that leaves a portal on the ground would stop before the next rail.
  fill(12, -1, 0, 16, -1, 0, 'redstone_block'); set(PORTAL - 2, 0, 0, 'redstone_block'); set(PORTAL - 1, 0, 0, 'redstone_block')
  fill(PORTAL, -1, -1, PORTAL, 3, 2, 'obsidian'); fill(PORTAL, 0, 0, PORTAL, 2, 1, 'nether_portal[axis=z]')
  set(0, 0, 0, 'rail[shape=south_east]'); set(E, 0, 0, 'rail[shape=south_west]'); set(0, 0, E, 'rail[shape=north_east]'); set(E, 0, E, 'rail[shape=north_west]')
  for (let i = 1; i < E; i++) for (const [x, z, shape] of [[i, 0, 'east_west'], [i, E, 'east_west'], [0, i, 'north_south'], [E, i, 'north_south']]) {
    if (z === 0 && i <= PORTAL && i >= PORTAL - 3) { if (i < PORTAL) set(x, i === PORTAL - 3 ? 0 : 1, 0, i === PORTAL - 3 ? 'rail[shape=ascending_east]' : 'powered_rail[shape=east_west,powered=true]'); continue }
    set(x, 0, z, strong(i) || (z === 0 && i > 11 && i < PORTAL) ? `powered_rail[shape=${shape},powered=true]` : `rail[shape=${shape}]`)
  }
  return all
}
/// The nether's side of a town's rails: where, as the corner of its ring, and the commands.
export function beyond (ox, oy, oz) {
  const x = Math.floor((ox + 53 + PORTAL) / 8) - PORTAL; const z = Math.floor((oz + 53) / 8)
  const rock = [`fill ${x - 2} ${oy - 2} ${z - 3} ${x + 43} ${oy - 1} ${z + 43} netherrack`, `fill ${x - 2} ${oy} ${z - 3} ${x + 43} ${oy + 5} ${z + 43} air`]
  return { x, z, lines: [...rock, ...loop(x, oy, z)].map(c => ['the nether', `execute in the_nether run ${c}`]) }
}

/// A hut with a chest and a bed for somebody who lives alone, and the room their mine starts from at `mine`.
export function home (x, y, z, mine) {
  const all = [
    `fill ${x - 4} ${y} ${z - 4} ${x + 4} ${y + 5} ${z + 4} air`, `fill ${x - 4} ${y - 2} ${z - 4} ${x + 4} ${y - 1} ${z + 4} cobblestone`,
    `setblock ${x - 3} ${y} ${z - 3} chest`, `setblock ${x - 1} ${y} ${z - 3} furnace`, `setblock ${x + 1} ${y} ${z - 3} crafting_table`, `setblock ${x + 3} ${y} ${z - 3} torch`, `setblock ${x - 3} ${y} ${z + 3} torch`
  ]
  if (mine !== undefined) all.push(...pit(x, mine, z))
  return all.map(c => ['homes', c])
}
/// A small room in the rock.
export const pit = (x, y, z) => [`fill ${x - 1} ${y - 1} ${z - 1} ${x + 1} ${y - 1} ${z + 1} stone`, `fill ${x - 1} ${y} ${z - 1} ${x + 1} ${y + 2} ${z + 1} air`, `setblock ${x - 1} ${y} ${z - 1} torch`]
