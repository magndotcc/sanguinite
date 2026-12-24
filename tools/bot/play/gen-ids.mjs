#!/usr/bin/env node
// Writes ids-26.4.1.json: the numbers of items, entities, menus, effects, components and block states, from vanilla's reports.
import fs from 'fs'
import path from 'path'

const reports = path.join(process.env.MC_REF_GEN || '/tmp/mc-ref-26/generated', 'reports')
const registries = JSON.parse(fs.readFileSync(path.join(reports, 'registries.json'), 'utf8'))
const short = name => name.replace(/^minecraft:/, '')
const list = name => {
  const out = []
  for (const [key, v] of Object.entries(registries[`minecraft:${name}`].entries)) out[v.protocol_id] = short(key)
  return out
}
const blocks = {}
for (const [name, b] of Object.entries(JSON.parse(fs.readFileSync(path.join(reports, 'blocks.json'), 'utf8')))) {
  // By name: the report lists a chest's type before its facing, but its states count the other way round.
  const props = Object.entries(b.properties || {}).sort(([a], [z]) => a < z ? -1 : 1)
  const first = b.states[0].id
  // The last property counts fastest; every state is checked against that.
  b.states.forEach((s, i) => {
    let rest = i; const want = {}
    for (const [key, values] of [...props].reverse()) { want[key] = values[rest % values.length]; rest = Math.floor(rest / values.length) }
    if (s.id !== first + i || props.some(([key]) => s.properties[key] !== want[key])) throw new Error(`the states of ${name} are in another order`)
  })
  blocks[short(name)] = [first, b.states.find(s => s.default).id - first, ...props.map(([key, values]) => [key, ...values])]
}
const out = { items: list('item'), entities: list('entity_type'), menus: list('menu'), effects: list('mob_effect'), components: list('data_component_type'), stats: list('stat_type'), customStats: list('custom_stat'), potions: list('potion'), blocks }
fs.writeFileSync(new URL('./ids-26.4.1.json', import.meta.url), JSON.stringify(out) + '\n')
