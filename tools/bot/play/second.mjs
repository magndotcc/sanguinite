// Remembers who needed a second try: node second.mjs LAST.json LEDGER.jsonl MACHINE BUILD full|part
// Who needed one in two full runs is open until its cause is known, and then the run has failed.
// To close one, add a line {"closed":"NAME","cause":"..."} to the ledger: what stood before it counts no more.
import fs from 'fs'

const [last, ledger, machine, build, kind] = process.argv.slice(2)
const now = JSON.parse(fs.readFileSync(last, 'utf8')).filter(r => r.first && r.status === 'PASS')
const when = new Date().toISOString()
for (const r of now) fs.appendFileSync(ledger, JSON.stringify({ name: r.name, when, machine, build, full: kind === 'full', first: r.first }) + '\n')
const lines = fs.existsSync(ledger) ? fs.readFileSync(ledger, 'utf8').split('\n').filter(Boolean).map(l => JSON.parse(l)) : []
const runs = new Map()
for (const l of lines) if (l.closed) runs.delete(l.closed); else if (l.full) runs.set(l.name, [...runs.get(l.name) ?? [], l])
let open = false
for (const [name, all] of runs) if (all.length > 1) { open ||= kind === 'full' && now.some(r => r.name === name); console.log(`OPEN, cause not known: ${name} needed a second try in ${all.length} full runs; first failures: ${[...new Set(all.map(l => l.first))].join(' | ').slice(0, 600)}`) }
process.exit(open ? 1 : 0)
