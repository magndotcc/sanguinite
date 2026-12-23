// Prints the vanilla 26.4.1 packet-name table by state and direction from reports/packets.json
// as Blood consts (used to generate pkg/bmc/packets.blood).
import fs from 'node:fs'
const rep = JSON.parse(fs.readFileSync(process.argv[2] ?? '/tmp/mc-ref-26/generated/reports/packets.json', 'utf8'))
const out = []
for (const [state, dirs] of Object.entries(rep)) {
  for (const [dir, byName] of Object.entries(dirs)) {
    let max = -1
    for (const [name, v] of Object.entries(byName)) max = Math.max(max, v.protocol_id)
    const names = new Array(max + 1).fill(null)
    for (const [name, v] of Object.entries(byName)) names[v.protocol_id] = name.replace(/^minecraft:/, '')
    out.push(`priv const ${state.toUpperCase()}_${dir.toUpperCase()}: [str; ${max + 1}] = [${names.map(n => JSON.stringify(n ?? '')).join(', ')}]`)
  }
}
console.log(out.join('\n'))
