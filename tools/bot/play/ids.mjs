// Names and numbers of 26.4.1. A name that does not exist is an error, not undefined.
import fs from 'fs'

const data = JSON.parse(fs.readFileSync(new URL('./ids-26.4.1.json', import.meta.url), 'utf8'))
const numbers = {}
for (const kind of ['items', 'entities', 'menus', 'effects', 'components']) numbers[kind] = new Map(data[kind].map((name, i) => [name, i]))
const number = kind => name => {
  if (!numbers[kind].has(name)) throw new Error(`no ${name} among the ${kind}`)
  return numbers[kind].get(name)
}
export const item = number('items')
export const entity = number('entities')
export const menu = number('menus')
export const effect = number('effects')
export const component = number('components')
export const itemName = id => data.items[id] ?? `item ${id}`
export const entityName = id => data.entities[id] ?? `entity ${id}`
export const menuName = id => data.menus[id] ?? `menu ${id}`
export const componentName = id => data.components[id] ?? `component ${id}`

export const { stats, customStats, items, entities, potions } = data
/// Blocks in the order of their registry, which is that of their states.
export const blockNames = Object.entries(data.blocks).sort(([, a], [, b]) => a[0] - b[0]).map(([name]) => name)

const byState = []
for (const [name, [first, , ...props]] of Object.entries(data.blocks)) {
  const count = props.reduce((n, p) => n * (p.length - 1), 1)
  for (let i = 0; i < count; i++) byState[first + i] = name
}
export const blockName = state => state === undefined ? 'nothing known' : byState[state] ?? `state ${state}`

/// The properties of a state, such as { age: '7' }.
export function propsOf (state) {
  const [first, , ...props] = data.blocks[blockName(state)]
  let rest = state - first; const out = {}
  for (const [key, ...values] of [...props].reverse()) { out[key] = values[rest % values.length]; rest = Math.floor(rest / values.length) }
  return out
}

/// The state of a block with these properties, the others as they are by default.
export function stateOf (name, want = {}) {
  if (!data.blocks[name]) throw new Error(`no block ${name}`)
  const [first, usual, ...props] = data.blocks[name]
  const all = { ...propsOf(first + usual), ...want }
  let i = 0
  for (const [key, ...values] of props) {
    const at = values.indexOf(String(all[key]))
    if (at < 0) throw new Error(`${name} has no ${key}=${all[key]}`)
    i = i * values.length + at
  }
  return first + i
}

export const isAir = state => /^(cave_|void_)?air$/.test(blockName(state))
const OPEN = /^(.*air|water|lava|.*sapling|.*_propagule|short_grass|tall_grass|fern|large_fern|bush|firefly_bush|dead_bush|.*tulip|dandelion|golden_dandelion|poppy|cornflower|azure_bluet|oxeye_daisy|allium|blue_orchid|lily_of_the_valley|sunflower|lilac|rose_bush|peony|.*torch|wheat|carrots|potatoes|beetroots|vine|sugar_cane|nether_portal|fire|soul_fire|seagrass|tall_seagrass|kelp.*|brown_mushroom|red_mushroom|.*button|lever|.*sign|.*rail|redstone_wire|leaf_litter|pink_petals|wildflowers|.*_grass|crimson_roots|warped_roots|nether_sprouts|crimson_fungus|warped_fungus|nether_wart|cobweb|end_portal|glow_lichen|weeping_vines.*|twisting_vines.*|hanging_roots)$/
/// How high one stands on a block, 0 for those one walks through.
export function topOf (state) {
  const name = blockName(state)
  if (OPEN.test(name)) return 0
  if (name === 'snow') return (Number(propsOf(state).layers) - 1) / 8
  if (name === 'farmland' || name === 'dirt_path') return 0.9375
  if (/chest$/.test(name)) return 0.875
  if (/_bed$/.test(name)) return 0.5625
  if (/_carpet$/.test(name)) return 0.0625
  if (name === 'enchanting_table') return 0.75
  if (/_slab$/.test(name) && propsOf(state).type === 'bottom') return 0.5
  return 1
}
