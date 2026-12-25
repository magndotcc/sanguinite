// Timetables drawn from a seed: what happens on a server, and when. The same seed gives the same plan for ever.
// A plan is { seed, cpus, props, boots: [{ events: [{ wait, do, ... }], stop }] }; `wait` counts from the event before it.

/** mulberry32. */
export function dice (seed) {
  let a = seed >>> 0
  const next = () => { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296 }
  const d = { next, whole: (lo, hi) => lo + Math.floor(next() * (hi - lo + 1)), chance: p => next() < p, one: list => list[Math.floor(next() * list.length)] }
  /** [[weight, value], ...] */
  d.weighed = list => { let at = next() * list.reduce((s, [w]) => s + w, 0); for (const [w, v] of list) { at -= w; if (at < 0) return v } return list[list.length - 1][1] }
  return d
}

const NAMES = ['Ada', 'Ben', 'Cid', 'Dot']
export const DIMS = { 'minecraft:overworld': 200, 'minecraft:the_nether': 140, 'minecraft:the_end': 100, 'when:land': 200 }

/** The first seed whose plans have more: a data pack with a level of its own, and `/locate`. Plans of smaller seeds stay as they were. */
export const MORE_FROM = 10000
const TO_FIND = {
  'minecraft:overworld': ['structure #minecraft:village', 'structure minecraft:trial_chambers', 'structure minecraft:mineshaft', 'structure minecraft:ancient_city', 'structure minecraft:monument', 'structure minecraft:stronghold', 'structure minecraft:mansion', 'biome minecraft:desert', 'biome minecraft:cherry_grove', 'biome minecraft:mushroom_fields'],
  'minecraft:the_nether': ['structure minecraft:fortress', 'structure minecraft:bastion_remnant', 'structure minecraft:nether_fossil', 'biome minecraft:warped_forest', 'biome minecraft:soul_sand_valley'],
  'minecraft:the_end': ['structure minecraft:end_city', 'biome minecraft:end_highlands', 'biome minecraft:small_end_islands']
}
/** `/locate`, sometimes several at once, and work in the pack's level, at drawn moments. */
function addMore (plan) {
  const d = dice(plan.seed ^ 0x5bd1e995)
  plan.pack = d.chance(0.6)
  if (plan.pack) TO_FIND['when:land'] = TO_FIND['minecraft:overworld']
  const levels = Object.keys(TO_FIND).filter(l => plan.pack || l !== 'when:land')
  let last = 0
  for (const b of plan.boots) for (let n = d.whole(2, 7); n > 0; n--) {
    const at = d.whole(0, b.events.length), dim = d.one(levels), far = d.one([500, 5000, 200000])
    const e = plan.pack && d.chance(0.35)
      ? { do: d.one(['block_far', 'stand_far']), id: `p${++last}`, dim: 'when:land', x: d.whole(-far, far), z: d.whole(-far, far), stays: d.chance(0.4) }
      : { do: 'locate', dim, what: d.one(TO_FIND[dim]), x: d.whole(-far, far), z: d.whole(-far, far) }
    b.events.splice(at, 0, { wait: d.one([0, 0, 40, 500, 3000]), ...e })
  }
  return plan
}

const gap = d => d.weighed([[35, () => d.whole(0, 200)], [30, () => d.whole(200, 2000)], [27, () => d.whole(2000, 9000)], [8, () => d.whole(9000, 40000)]])()

function place (d) {
  const dim = d.weighed([[6, 'minecraft:overworld'], [2, 'minecraft:the_nether'], [2, 'minecraft:the_end']])
  const far = d.weighed([[3, 200], [4, 3000], [2, 60000], [1, 9000000]])
  return { dim, x: d.whole(-far, far), z: d.whole(-far, far) }
}

/** `st.on`: who should be there by the plan. Mostly those are meant who can do it; now and then anybody. */
function event (d, st) {
  const e = anything(d, st)
  if (!e.who) return e
  const here = NAMES.filter(n => st.on.has(n)), away = NAMES.filter(n => !st.on.has(n))
  const fits = ['join', 'dash'].includes(e.do) ? away : here
  // Nobody to do it with: somebody comes instead.
  if (!fits.length) { if (e.do === 'join' || e.do === 'dash') return { do: 'check' }; e.who = d.one(NAMES); st.on.add(e.who); return { do: 'join', who: e.who, view: 10 } }
  e.who = d.one(fits)
  if (e.do === 'join') st.on.add(e.who)
  if (e.do === 'leave' || e.do === 'cut') st.on.delete(e.who)
  return e
}

function anything (d, st) {
  const who = d.one(NAMES)
  const id = () => `w${++st.last}`
  const what = d.weighed([
    [14, 'join'], [6, 'leave'], [5, 'cut'], [6, 'dash'], [2, 'twice'], [7, 'tp'], [4, 'walk'], [2, 'die'],
    [7, 'give'], [6, 'block'], [6, 'stand'], [3, 'block_far'], [3, 'stand_far'], [3, 'note'],
    [3, 'forceload'], [2, 'unforce'], [3, 'save'], [2, 'flush'], [2, 'save_off'], [2, 'save_on'], [2, 'reload'], [2, 'hold'], [1, 'spawn'], [2, 'check'], [1, 'sprint']])
  switch (what) {
    case 'join': case 'twice': return { do: what, who, view: d.weighed([[2, 2], [3, 5], [4, 10], [1, 16], [1, 32]]) }
    // Gone again in the middle of coming.
    case 'dash': return { do: what, who, view: 10, stay: d.weighed([[1, d.whole(0, 60)], [2, d.whole(60, 1500)], [1, d.whole(1500, 6000)]]), clean: d.chance(0.5) }
    case 'tp': return { do: what, who, ...place(d) }
    case 'walk': return { do: what, who, dx: d.whole(-10, 10), dz: d.whole(-10, 10), ms: d.whole(500, 8000) }
    case 'give': return { do: what, who, id: id(), n: d.whole(1, 64) }
    case 'block': case 'stand': return { do: what, who, id: id(), dx: d.whole(-20, 20), dz: d.whole(-20, 20) }
    case 'block_far': case 'stand_far': return { do: what, id: id(), ...place(d), stays: d.chance(0.4) }
    case 'note': return { do: what, id: id() }
    case 'forceload': case 'unforce': { const p = d.chance(0.5) && st.forced.length ? d.one(st.forced) : place(d); st.forced.push(p); return { do: what, ...p, size: d.whole(0, 3) } }
    case 'hold': return { do: what, ms: d.whole(300, 6000) }
    case 'spawn': return { do: what, x: d.whole(-2000, 2000), z: d.whole(-2000, 2000) }
    // So many ticks as fast as they go; the autosave comes every 6000.
    case 'sprint': return { do: what, ticks: d.one([200, 1200, 5000, 6000]) }
    default: return ['leave', 'cut', 'die'].includes(what) ? { do: what, who } : { do: what }
  }
}

export function draw (seed) {
  const d = dice(seed)
  const props = {
    'level-type': d.weighed([[6, 'minecraft:normal'], [2, 'minecraft:flat'], [1, 'minecraft:amplified'], [1, 'minecraft:large_biomes']]),
    'level-seed': String(d.whole(-2000000000, 2000000000)),
    'view-distance': d.weighed([[1, 2], [2, 5], [5, 10], [1, 16], [1, 24]]),
    'simulation-distance': d.weighed([[1, 3], [2, 6], [4, 10]]),
    'pause-when-empty-seconds': d.weighed([[2, -1], [3, 1], [3, 5], [2, 20], [3, 60]]),
    'sync-chunk-writes': d.chance(0.5),
    'region-file-compression': d.weighed([[3, 'deflate'], [1, 'lz4'], [1, 'none']]),
    'generate-structures': d.chance(0.8)
  }
  const st = { last: 0, forced: [], on: new Set() }
  const boots = []
  const count = d.weighed([[5, 1], [4, 2], [1, 3]])
  for (let b = 0; b < count; b++) {
    const events = []
    // How long it stands empty before anybody comes.
    const empty = d.weighed([[2, () => 0], [3, () => d.whole(100, 6000)], [2, () => d.whole(6000, 30000)], [2, () => d.whole(30000, 90000)]])()
    st.on.clear()
    const first = d.one(NAMES)
    if (d.chance(0.5)) for (let n = d.whole(1, 3); n > 0; n--) { const e = anything(d, st); if (!e.who) events.push({ wait: d.whole(0, 1000), ...e }) }
    events.push({ wait: empty, do: 'join', who: first, view: d.one([5, 10, 10, 16]) })
    st.on.add(first)
    let total = empty
    for (let n = d.whole(4, 30); n > 0 && total < 150000; n--) { const wait = gap(d); total += wait; events.push({ wait, ...event(d, st) }) }
    // Right before or after an autosave, with the ticks sprinted there.
    if (d.chance(0.25)) {
      events.push({ wait: d.whole(0, 2000), do: 'sprint', ticks: d.whole(5800, 6000) })
      for (let n = d.whole(1, 5); n > 0; n--) events.push({ wait: d.whole(0, 1500), ...event(d, st) })
    }
    boots.push({ events, stop: { wait: gap(d), how: d.weighed([[4, 'console'], [3, 'term'], [2, 'rcon']]) } })
  }
  const plan = { seed, cpus: d.weighed([[2, 1], [3, 2], [3, 4], [2, 8]]), props, boots }
  return seed >= MORE_FROM ? addMore(plan) : plan
}

export const size = p => p.boots.reduce((s, b) => s + b.events.length + 1, 0)
export const lasts = p => p.boots.reduce((s, b) => s + b.stop.wait + b.events.reduce((t, e) => t + e.wait + (e.do === 'hold' ? e.ms : 0), 0), 0)
export const say = p => `${p.cpus} cpu; ${Object.entries(p.props).map(([k, v]) => `${k}=${v}`).join(' ')}\n` + p.boots.map((b, i) => `  start ${i + 1}\n` + b.events.map(e => { const { wait, do: what, ...rest } = e; return `    +${wait} ms  ${what} ${Object.entries(rest).map(([k, v]) => `${k}=${v}`).join(' ')}` }).join('\n') + `\n    +${b.stop.wait} ms  stop by ${b.stop.how}`).join('\n')

const without = (p, gone) => {
  let n = 0
  const boots = p.boots.map(b => {
    const events = []; let owed = 0
    for (const e of b.events) if (gone(n++)) owed += e.wait; else { events.push({ ...e, wait: e.wait + owed }); owed = 0 }
    return { events, stop: { ...b.stop, wait: b.stop.wait + owed } }
  })
  return { ...p, boots }
}

/** Smaller plans to try, the boldest first. Whoever is taken away leaves the time as it was; shorter waits are plans of their own. */
export function * smaller (p) {
  for (let i = 0; i < p.boots.length; i++) if (p.boots.length > 1) yield { ...p, boots: p.boots.filter((_, k) => k !== i) }
  const events = p.boots.reduce((s, b) => s + b.events.length, 0)
  for (let part = Math.ceil(events / 2); part >= 1; part = part === 1 ? 0 : Math.ceil(part / 2)) for (let at = 0; at < events; at += part) yield without(p, n => n >= at && n < at + part)
  const plain = { 'level-type': 'minecraft:flat', 'view-distance': 10, 'simulation-distance': 10, 'pause-when-empty-seconds': 60, 'sync-chunk-writes': true, 'region-file-compression': 'deflate', 'generate-structures': false }
  for (const [k, v] of Object.entries(plain)) if (p.props[k] !== v) yield { ...p, props: { ...p.props, [k]: v } }
  if (p.cpus !== 8) yield { ...p, cpus: 8 }
  for (let b = 0; b < p.boots.length; b++) for (let k = 0; k <= p.boots[b].events.length; k++) {
    const old = k < p.boots[b].events.length ? p.boots[b].events[k].wait : p.boots[b].stop.wait
    if (old < 100) continue
    for (const wait of [0, Math.floor(old / 2)]) yield { ...p, boots: p.boots.map((x, i) => i !== b ? x : k < x.events.length ? { ...x, events: x.events.map((e, j) => j === k ? { ...e, wait } : e) } : { ...x, stop: { ...x.stop, wait } }) }
  }
}
