// Deaths and journeys: what the dead still held, a pet that dies far from its owner, a led animal whose holder goes to the nether.
import { assert, same, until, sleep, plus } from '../stage.mjs'

const THERE = 'execute in minecraft:the_nether run'
const words = t => JSON.stringify(t.content, (k, v) => typeof v === 'bigint' ? Number(v) : v)
const lies = (q, o, want) => { const out = {}; for (const n of Object.keys(want)) out[n] = q.lying(n, 14, o).reduce((k, e) => k + e.data[8].count, 0); return out }

/// `Player.remove`: 20 ticks after a death the body goes, and what was on the cursor and in a grid falls to the ground there, as when one leaves.
async function holding_death (s) {
  const q = await s.join(), places = [await s.floor(40, 8), await s.floor(40, 40), await s.floor(72, 8)]
  await s.must(`gamemode spectator ${q.name}`)
  const said = []
  const play = async (at, name, { table = false, leave = false }) => {
    await s.bring(q, plus(at, 5, 0, 5), { settle: false })
    let p = await s.join(name)
    if (table) await s.set(plus(at, 2, 0, 0), 'crafting_table')
    await s.bring(p, at)
    await s.give(p, 'emerald', 5); await s.give(p, 'coal', 7); await s.give(p, 'bone', 2); await s.give(p, 'lapis_lazuli', 3)
    const want = { emerald: 5, coal: 7, bone: 2, lapis_lazuli: 3 }, how = `${table ? 'at a crafting table' : 'in the inventory'}${leave ? ', leaving at once' : ''}`
    if (table) await p.open(plus(at, 2, 0, 0), 'crafting')
    await p.put('coal', table ? 5 : 2, 7); await p.put('bone', 1, 1)
    await p.click(p.slotOf(p.cells.findIndex(c => c?.name === 'emerald')))
    await until(() => p.cursor?.name === 'emerald' && p.cursor.count === 5 && p.count('emerald') === 0, 2000, () => `setting up ${how}: on the cursor is ${JSON.stringify(p.cursor)}`)
    await s.must(`kill ${name}`); await until(() => p.dead, 3000, `${name} does not die`)
    if (leave) { await sleep(200); await p.leave() }
    // Three seconds on the death screen.
    const end = await s.server.tick() + 60
    await until(async () => await s.server.tick() >= end, 8000, 'time stands still')
    await until(() => JSON.stringify(lies(q, at, want)) === JSON.stringify(want), 1500, () => `${how}: 3 s after the death there should lie ${JSON.stringify(want)}, there lies ${JSON.stringify(lies(q, at, want))}`)
    if (leave) {
      // Whoever comes back is still dead, and has the choice to respawn.
      const again = s.join(name); again.catch(() => {}); p = s.players.at(-1)
      await until(() => p.dead, 8000, () => `${name} left dead and is back with ${p.health?.health} health`)
      await sleep(300); await p.respawn(); await again
    } else await p.respawn()
    await until(() => !p.dead && p.health?.health === 20, 5000, `${how}: no new life`)
    await sleep(600)
    assert(p.cells.every(c => !c) && p.grid.every(c => !c) && !p.cursor, `${how}: in the new life they have ${p.describe()}, on the cursor ${JSON.stringify(p.cursor)}`)
    same(`${how}: what lies there after the respawn`, JSON.stringify(lies(q, at, want)), JSON.stringify(want))
    p.close(); said.push(how)
  }
  await play(places[0], 'Holder', {}); await play(places[1], 'Crafter', { table: true }); await play(places[2], 'Leaver', { table: true, leave: true })
  return `died ${said.join('; ')}: everything lay there, once`
}

/// `TamableAnimal.die`: the owner is told in whatever level they are, and nobody else.
async function pet_mourned (s) {
  const p = await s.join(), q = await s.join(), o = await s.floor(8, 8)
  await s.bring(p, o); await s.bring(q, plus(o, 0, 0, 3)); await s.give(q, 'diamond_sword'); await q.hold('diamond_sword')
  await s.must(`${THERE} forceload add 8 8`)
  await until(async () => /filled/.test((await s.server.run(`${THERE} fill 4 100 4 12 100 12 stone`)).text), 20000, 'setting up: no floor in the nether')
  await s.server.run(`${THERE} fill 4 101 4 12 104 12 air`)
  // Offline a server makes its own UUID from the name, whatever the client says.
  const owner = /\[I; ?[-\d, ]+\]/.exec((await s.server.run(`data get entity ${p.name} UUID`)).text)?.[0]
  assert(owner, 'setting up: no UUID')
  for (const far of [false, true]) {
    const wolf = await s.summon(q, 'wolf', plus(o, 0, 0, 1), `{Owner:${owner},Sitting:1b,Health:1f,PersistenceRequired:1b}`)
    if (far) { await s.must(`${THERE} tp ${p.name} 8.5 101 8.5`); await until(() => p.dimension === 'minecraft:the_nether' && p.block(p.feet()) !== undefined, 20000, 'setting up: not in the nether') }
    assert(/\[I/.test((await s.server.run(`data get entity @e[type=wolf,limit=1] Owner`)).text), 'setting up: the wolf has no owner')
    await sleep(700)
    const mine = p.texts.length, theirs = q.texts.length
    q.hit(wolf)
    await until(() => !q.entities.has(wolf.id) || wolf.data[9] <= 0, 3000, () => `the wolf does not die: health ${wolf.data[9]}`)
    await until(() => p.heard('death.attack.player', mine), 2000, () => `its owner, ${far ? 'in the nether' : 'beside it'}, is not told that the wolf died; last heard: ${p.lastText()}`)
    const read = words(p.heard('death.attack.player', mine))
    assert(read.includes('entity.minecraft.wolf') && read.includes(q.name), `the owner reads ${read}`)
    await sleep(300)
    same('how often the owner is told', p.texts.slice(mine).filter(t => words(t).includes('death.attack')).length, 1)
    assert(!q.heard('death.attack', theirs), 'whoever does not own the wolf is told too')
  }
  return 'told beside it and in the nether, once each'
}

/// `Leashable.tickLeash`: a lead holds while its holder is in another level, and is looked at again when they are back.
async function lead_portal (s) {
  const p = await s.join(), q = await s.join(), o = await s.floor(8, 8), z = 2
  await s.must(`gamemode spectator ${q.name}`); await s.bring(q, plus(o, 4, 0, -4), { settle: false }); await s.bring(p, o)
  await s.untilRuns(`fill ${o.x - 1} ${o.y - 1} ${o.z + z} ${o.x + 2} ${o.y + 3} ${o.z + z} obsidian`)
  await s.untilRuns(`fill ${o.x} ${o.y} ${o.z + z} ${o.x + 1} ${o.y + 2} ${o.z + z} air`)
  await s.set(plus(o, 0, 0, z), 'fire'); await p.sees(plus(o, 1, 2, z), 'nether_portal')
  const cow = await s.summon(p, 'cow', plus(o, -2, 0, 0), '{NoAI:1b,PersistenceRequired:1b}')
  await s.give(p, 'lead'); await p.hold('lead')
  await p.lookAt({ x: cow.x, y: cow.y + 0.7, z: cow.z }); p.interact(cow)
  const forQ = () => q.entities.get(cow.id)?.tied
  await until(() => p.count('lead') === 0 && cow.tied === p.id && forQ() === p.id, 3000, () => `the cow is not on the lead: tied to ${cow.tied}, for the other player ${forQ()}`)
  const through = async into => {
    const moves = p.moves; p.held_still = true
    await until(() => p.dimension === into, 20000, `the portal does not lead to ${into}`)
    await until(() => p.moves > moves && p.block(p.feet()) !== undefined, 20000, `no chunks in ${into}`)
    p.held_still = false; await sleep(400)
  }
  await p.walk(o.x + 0.5, o.z + z + 0.5); await through('minecraft:the_nether')
  await sleep(2000)
  const near = () => q.near('item', 16, o).map(e => e.data[8]?.name).concat(q.near('leash_knot', 16, o).map(() => 'a knot'))
  assert(forQ() === p.id && !near().length, `with the holder in the nether the cow is tied to ${forQ()}, not to ${p.id}, and there lies ${near().join(', ') || 'nothing'}`)
  // Back the same way: out of the portal and in again.
  const at = { ...p.at }, step = [[0, 1], [0, -1], [1, 0], [-1, 0]].find(([dx, dz]) => { const b = plus(p.feet(), dx, 0, dz); return p.blockName(b) === 'air' && p.blockName(plus(b, 0, -1, 0)) !== 'air' })
  assert(step, 'no place to stand beside the portal in the nether')
  await p.walk(at.x + step[0], at.z + step[1]); await sleep(900); await p.walk(at.x, at.z); await through('minecraft:overworld')
  const now = await until(() => p.near('cow', 12)[0], 5000, 'back, and the cow is not there')
  await until(() => now.tied === p.id, 3000, () => `back from the nether the cow is tied to ${now.tied}, not to them (${p.id})`)
  await sleep(1000)
  assert(now.tied === p.id && !near().length, `a second after the return the cow is tied to ${now.tied}, and there lies ${near().join(', ') || 'nothing'}`)
  // And it is a lead still: over more than 12 blocks it breaks, and lies there.
  await s.bring(p, plus(o, 0, 0, -5)); assert(now.tied === p.id, 'the lead broke at 6 blocks')
  await s.must(`tp ${p.name} ${o.x + 0.5} ${o.y} ${o.z - 25.5}`)
  await until(() => near().includes('lead'), 3000, 'over more than 12 blocks the lead does not break and fall')
  return 'tied while in the nether, and after the return'
}

export default [
  { name: 'holding_death', about: 'die with things on the cursor, in the grid and in a crafting table, wait, respawn or leave', run: holding_death, limit: 120, off: ['set_entity_data'] },
  { name: 'pet_mourned', about: 'a tamed wolf dies, its owner beside it and in the nether', run: pet_mourned, limit: 90, off: ['system_chat'] },
  { name: 'lead_portal', about: 'a cow on a lead while its holder goes through a portal and back', run: lead_portal, limit: 120, off: ['set_entity_link'] }
]
