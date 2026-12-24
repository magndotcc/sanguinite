// Maps from the empty sheet to the restarted server. Colours are vanilla's `MapColor` numbers times four plus the shade:
// level ground has shade 1. Marks are in half pixels from the middle, `MapItemSavedData.addDecoration`.
import { assert, same, until, plus } from '../stage.mjs'

const NORTH = 2 // the side of a block
const GRASS = 1 * 4 + 1, STONE = 11 * 4 + 1, GOLD = 30 * 4 + 1
const MARK_PLAYER = 0, MARK_FRAME = 1 // `MapDecorationTypes`, in the order they are registered

const at = (m, x, y) => m?.colors[x + y * 128]
const shows = (maps, id, x, y, color, why) => until(() => at(maps.get(id), x, y) === color, 6000, () => `${why}: vanilla has colour ${color} at ${x} ${y} of map ${id}, the server ${at(maps.get(id), x, y) ?? 'told nothing of it'}`)
const marked = (maps, id, want, why) => until(() => maps.get(id)?.marks.some(k => Object.entries(want).every(([key, v]) => k[key] === v)), 4000, () => `${why}: vanilla has a mark ${JSON.stringify(want)}, the server ${JSON.stringify(maps.get(id)?.marks)}`)
const numbers = p => p.cells.filter(c => c?.name === 'filled_map').map(c => c.parts.map_id)

async function maps (s) {
  const p = await s.join('Surveyor'), told = p.maps, o = await s.floor(24, 8)
  const gold = plus(o, 2, -1, -3), wall = plus(o, 0, 1, 3), table = plus(o, -2, 0, 0)
  await s.set(gold, 'gold_block'); await s.set(wall, 'stone'); await s.set(table, 'cartography_table')
  await s.bring(p, o); await p.sees(wall, 'stone')
  // Draw one. Its middle is block 0 0, so a block is 64 further on the map.
  await s.give(p, 'map'); await p.hold('map'); p.useItem()
  await s.sign('drawing maps', () => p.count('filled_map'), 2500, 'an empty map stays empty')
  await p.has('map', 0)
  same('the number of the first map', numbers(p)[0], 0)
  await p.hold('filled_map')
  await shows(told, 0, 24 + 64, 5 + 64, STONE, 'the floor')
  await shows(told, 0, 26 + 64, 5 + 64, GOLD, 'the gold in it')
  await shows(told, 0, 36 + 64, 5 + 64, GRASS, 'the grass beside it')
  same('its scale', told.get(0).scale, 0)
  await marked(told, 0, { type: MARK_PLAYER, x: 49, y: 17 }, 'who carries it')
  // Frame it. A frame doesn't draw, so what changes from here on must not show on this map.
  await s.give(p, 'item_frame'); await p.hold('item_frame'); await p.use(wall, NORTH)
  const frame = await until(() => p.near('item_frame', 8)[0], 2500, 'no frame hangs on the wall')
  await p.hold('filled_map'); p.interact(frame)
  await p.has('filled_map', 0)
  const mark = { type: MARK_FRAME, x: 48, y: 20, turn: 8 }
  await marked(told, 0, mark, 'the frame')
  await s.set(gold, 'stone')
  // Somebody who never held it sees it in the frame.
  const q = await s.join('Visitor'), seen = q.maps
  await s.bring(q, plus(o, 1, 0, -1))
  await shows(seen, 0, 26 + 64, 5 + 64, GOLD, 'the map in the frame, for somebody else')
  await marked(seen, 0, mark, 'the frame, for somebody else')
  await q.leave()
  // Extend another one at the table: a new map of twice the size, whose middle is block 64 64.
  await s.give(p, 'map'); await p.hold('map'); p.useItem()
  await p.has('filled_map', 1); same('the number of the second map', numbers(p)[0], 1)
  await s.give(p, 'paper')
  await p.open(table, 'cartography_table'); await p.put('filled_map', 0); await p.put('paper', 1)
  await p.shift(2)
  await until(() => numbers(p)[0] === 2, 3000, () => `the table gives map 2, the player has ${numbers(p)}`)
  await p.has('paper', 0); await p.shut()
  await p.hold('filled_map')
  await shows(told, 2, (24 - 64) / 2 + 64, (6 - 64) / 2 + 64, STONE, 'the floor at half the size')
  same('the scale of the extended map', told.get(2).scale, 1)
  await p.leave(); await s.server.stop(); await s.server.start({}, { keep: true })
  const back = await s.join('Surveyor'), again = back.maps
  same('the map in the bag', numbers(back)[0], 2)
  await back.hold('filled_map')
  await shows(again, 2, (24 - 64) / 2 + 64, (6 - 64) / 2 + 64, STONE, 'the extended map after a restart')
  same('its scale after a restart', again.get(2).scale, 1)
  await shows(again, 0, 26 + 64, 5 + 64, GOLD, 'the framed map after a restart, with the gold that is gone')
  await marked(again, 0, mark, 'the frame after a restart')
  await s.give(back, 'map'); await back.hold('map'); back.useItem()
  await until(() => numbers(back).includes(3), 3000, () => `the next map is number 3, the player has ${numbers(back)}`)
  return 'drawn, framed, extended, and all there after a restart'
}

export default [
  { name: 'maps', about: 'draw a map, frame it, extend one at the table, restart', run: maps, limit: 100, off: ['map_item_data'] }
]
