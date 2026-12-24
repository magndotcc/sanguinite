// A trial chamber: its spawners, its vaults, and both again under a bad omen.
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { UP, SOUTH } from '../player.mjs'
import { effect, propsOf } from '../ids.mjs'

async function trials (s) {
  const p = await s.join('Challenger')
  await s.must('gamemode spectator Challenger')
  const found = (await s.server.run('locate structure minecraft:trial_chambers')).text, at = /\[(-?\d+), [^,]*, (-?\d+)\]/.exec(found)
  assert(at, `no trial chambers: ${found}`)
  const x = Number(at[1]), z = Number(at[2])
  await s.must(`tp Challenger ${x + 0.5} -20 ${z + 0.5}`)
  await until(() => [-40, 0, 40].every(dx => [-40, 0, 40].every(dz => p.block({ x: x + dx, y: 0, z: z + dz }) !== undefined)), 40000, 'the land there does not come')
  const has = {}
  for (let dx = -56; dx <= 56; dx++) for (let dz = -56; dz <= 56; dz++) for (let y = -45; y < 5; y++) { const n = p.blockName({ x: x + dx, y, z: z + dz }); if (/^(trial_spawner|vault|tuff_bricks)$/.test(n)) has[n] = (has[n] ?? 0) + 1 }
  assert(has.tuff_bricks > 100 && has.trial_spawner > 0, `where the chambers are said to be there are ${JSON.stringify(has)}`)

  // A room of its own high above, eleven wide: spawners reach four blocks far.
  const o = { x, y: 250, z }, spot = plus(o, 0, 0, 0), chest = plus(o, 0, 0, -4)
  await s.untilRuns(`fill ${x - 6} 249 ${z - 6} ${x + 6} 255 ${z + 6} tuff_bricks hollow`)
  await s.must(`tp Challenger ${x + 0.5} 250 ${z + 3.5}`); await s.must('gamemode survival Challenger')
  await until(() => p.gameMode === 0 && Math.abs(p.at.y - 250) < 0.1, 3000, 'setting up: not in the room'); await p.settle()
  await s.must('effect give Challenger resistance infinite 10 true'); await s.must('effect give Challenger strength infinite 40 true')
  const state = (at, key) => propsOf(p.block(at))[key]
  const spawner = `trial_spawner{normal_config:"minecraft:trial_chamber/melee/zombie/normal",ominous_config:"minecraft:trial_chamber/melee/zombie/ominous"}`

  /// Fights until the spawner has given its reward; gives how many came, how many at once, and what it gave.
  const fight = async ominous => {
    const known = new Set([...p.entities.keys(), ...p.gone.keys()]), came = new Set(); let most = 0
    const things = new Set(p.near('item', 16).map(e => e.id)), given = new Map()
    await s.must(`setblock ${spot.x} ${spot.y} ${spot.z} ${spawner}`)
    await s.sign('trial spawners', () => state(spot, 'trial_spawner_state') === 'active', 6000, () => `the spawner stays ${JSON.stringify(propsOf(p.block(spot)))}`)
    if (ominous) await until(() => state(spot, 'ominous') === 'true', 3000, 'a bad omen does not make the spawner ominous')
    // First nobody strikes: three stand there and no more.
    await sleep(6000); most = p.near('zombie', 16).length
    await until(async () => {
      for (const e of [...p.entities.values(), ...p.gone.values()]) if (e.type === 'zombie' && !known.has(e.id)) came.add(e.id)
      for (const e of p.near('item', 16)) if (!things.has(e.id) && e.data[8] && Math.abs(e.x - spot.x - 0.5) < 3) given.set(e.id, e.data[8].name)
      const foe = p.near('zombie', 16)[0]
      if (foe) { await s.server.run(`tp Challenger ${Math.min(x + 5.5, Math.max(x - 4.5, foe.x + (foe.x > x + 0.5 ? 1 : -1))).toFixed(2)} 250 ${foe.z.toFixed(2)}`); await sleep(60); await p.lookAt({ x: foe.x, y: foe.y + 1, z: foe.z }); p.hit(foe); await sleep(500) }
      return state(spot, 'trial_spawner_state') === 'cooldown'
    }, 60000, () => `after ${came.size} zombies the spawner is ${JSON.stringify(propsOf(p.block(spot)))}`)
    return { came: came.size, most, given: [...given.values()] }
  }
  // While the rule forbids mobs it shows its mob and waits, `TrialSpawnerState.INACTIVE` and `canSpawnInLevel`.
  await s.must(`setblock ${spot.x} ${spot.y} ${spot.z} ${spawner}`); await p.sees(spot, 'trial_spawner'); await sleep(2500)
  const resting = state(spot, 'trial_spawner_state')
  await s.must(`setblock ${spot.x} ${spot.y} ${spot.z} air`); await s.must('gamerule spawn_mobs true')
  const first = await fight(false)
  same('zombies of a spawner at once', first.most, 3); same('zombies of a spawner in all', first.came, 6)

  /// Opens a vault with its key: what comes out, and that it is over then.
  const unlock = async (ominous, key) => {
    await s.server.run('kill @e[type=item]'); await s.must('clear Challenger'); await until(() => p.cells.every(c => !c), 2000, 'setting up: /clear')
    // Another vault, not the same one: that would remember who had their share.
    await s.server.run(`setblock ${chest.x} ${chest.y} ${chest.z} air`)
    await s.must(`setblock ${chest.x} ${chest.y} ${chest.z} vault[facing=south,ominous=${ominous}]${ominous ? '{config:{loot_table:"minecraft:chests/trial_chambers/reward_ominous",key_item:{id:"minecraft:ominous_trial_key",count:1}}}' : ''}`)
    await s.must(`tp Challenger ${x + 0.5} 250 ${z - 1.5}`)
    await s.sign('vaults', () => state(chest, 'vault_state') === 'active', 4000, () => `the vault stays ${JSON.stringify(propsOf(p.block(chest)))}`)
    await s.give(p, ominous ? 'trial_key' : 'stick'); await p.hold(ominous ? 'trial_key' : 'stick'); await p.use(chest, SOUTH); await sleep(500)
    same('the vault after a wrong key', state(chest, 'vault_state'), 'active'); await s.must('clear Challenger')
    await s.give(p, key, 2); await p.hold(key); await p.use(chest, SOUTH)
    await p.has(key, 1, 2000, 'the vault takes one key')
    await until(() => state(chest, 'vault_state') === 'ejecting', 4000, 'the vault does not open')
    await until(() => state(chest, 'vault_state') === 'inactive', 20000, 'the vault does not end')
    await sleep(500); const out = [...p.near('item', 8).map(e => e.data[8]?.name), ...p.cells.filter(c => c && c.name !== key).map(c => c.name)]
    assert(out.length >= 2, `the vault gave ${out.join(', ') || 'nothing'}, vanilla two things at least`)
    await p.use(chest, SOUTH); await sleep(800); same('keys after trying again', p.count(key), 1); same('the vault for who had their share', state(chest, 'vault_state'), 'inactive')
    return out.length
  }
  const things = await unlock(false, 'trial_key')

  // The same with a bad omen: 18000 ticks of the trial's for each level.
  await s.server.run('kill @e[type=item]'); await s.must('clear Challenger'); await s.must(`setblock ${spot.x} ${spot.y} ${spot.z} air`)
  await s.give(p, 'ominous_bottle'); await p.hold('ominous_bottle'); await p.useItem()
  await until(() => p.effects.has(effect('bad_omen')), 4000, 'an ominous bottle brings no omen')
  const dark = await fight(true)
  const omen = p.effects.get(effect('trial_omen'))
  assert(omen, 'the omen of the trials does not come'); assert(omen.ticks > 17900 && omen.ticks <= 18000, `the omen of the trials lasts ${omen.ticks} ticks, vanilla 18000`)
  assert(!p.effects.has(effect('bad_omen')), 'the bad omen stays beside that of the trials')
  assert(dark.came >= 6, `only ${dark.came} zombies of an ominous spawner`)
  const more = await unlock(true, 'ominous_trial_key')
  same('a trial spawner while the rule forbids mobs', resting, 'waiting_for_players')
  return `${JSON.stringify(has)}; ${first.came} zombies for ${first.given.join(', ') || 'what was picked up'}, ${things} things from the vault; ominous: ${dark.came}, ${more}`
}

export default [
  { name: 'trials', about: 'find trial chambers, beat a trial spawner, open a vault, and both with a bad omen', run: trials, props: { 'level-type': 'minecraft\\:normal', 'generate-structures': 'true' }, limit: 170, off: ['block_update', 'section_blocks_update'] }
]
