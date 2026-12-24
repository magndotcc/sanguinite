#!/usr/bin/env node
// Players stay a while in every dimension and see many places, for faults that depend on where mobs walk:
//   node pkg/bmc/testing/wander.mjs [seed ...]      BMC_STAY: seconds for each seed (60)
import assert from 'assert/strict'
import { join, runTests, until_ } from './client.mjs'
import { Server, sleep } from './server.mjs'

const STAY = Number(process.env.BMC_STAY || 60) * 1000
const seeds = process.argv.slice(2).length ? process.argv.slice(2) : ['42', '1', '-7', '20261224']
const HEIGHTS = { overworld: 100, the_nether: 70, the_end: 70 }

const tests = {}
for (const seed of seeds) {
  tests['seed ' + seed] = async () => {
    const s = await new Server('wander-' + seed).start({ props: { 'level-type': 'minecraft:normal', 'level-seed': seed, 'view-distance': '6', gamemode: 'creative' } })
    s.proc.stdin.on('error', () => {})
    const alive = () => assert(s.code === undefined && !s.signal, `the server ended (${s.code ?? s.signal}): ${s.log.slice(-1500)}`)
    const players = []
    for (const dim of Object.keys(HEIGHTS)) players.push([dim, await join(s.port, 'In_' + dim, { until: b => b.joined })])
    const end = Date.now() + STAY
    let hops = 0
    while (Date.now() < end) {
      // Forty chunks on, along a spiral that is another for each dimension; mobs come and go on the way.
      players.forEach(([dim, b], i) => {
        const [a, r] = [hops * 0.9 + i * 2, 100 + hops * 40]
        s.type(`execute in minecraft:${dim} run tp ${b.name} ${Math.round(Math.cos(a) * r)} ${HEIGHTS[dim]} ${Math.round(Math.sin(a) * r)}`)
      })
      hops++
      for (let i = 0; i < 60; i++) { await sleep(100); alive() }
    }
    for (const [dim, b] of players) { assert(!b.closed, dim + ': the player is gone'); assert(b.chunks.length > 100, `${dim}: ${b.chunks.length} chunks`) }
    s.type('save-all')
    await until_(() => { alive(); return /Saved the game/.test(s.log) }, 20000, 'the save')
    const wrong = s.log.split('\n').filter(l => /\b(WARN|ERROR)\b/.test(l) && !/OFFLINE|authenticate|hacker|online-mode|start\.dat|Can't keep up/.test(l))
    assert.deepEqual(wrong, [])
    assert.equal((await s.stop()).code, 0)
  }
}
await runTests(tests, { limit: STAY + 60000, names: [] })
