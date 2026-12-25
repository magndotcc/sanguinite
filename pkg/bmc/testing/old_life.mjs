#!/usr/bin/env node
// Opens the worlds of OldLife.java (old_content.sh live DIR lNNNN...) and sees whether the redstone runs on and the villagers live on:
// they keep home, work and trades, sleep in their beds and go to work. All of it again after a stop.
import assert from 'assert/strict'
import fs from 'fs'
import path from 'path'
import { join, reason, runTests, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { Server, freePort, sleep } from './server.mjs'

const [worlds, ...versions] = process.argv.slice(2)
async function live (v) {
  const old = parseInt(v.slice(1)) < 3465
  const s = new Server('life-' + v); fs.rmSync(s.dir, { recursive: true, force: true }); fs.mkdirSync(s.dir, { recursive: true }); fs.cpSync(path.join(worlds, v), path.join(s.dir, 'world'), { recursive: true })
  const port = await freePort(); const door = await freePort()
  fs.writeFileSync(path.join(s.dir, 'server.properties'), `server-ip=127.0.0.1\nonline-mode=false\nwhite-list=false\nview-distance=5\nserver-port=${port}\nenable-rcon=true\nrcon.password=pw\nrcon.port=${door}\n`)
  const faults = []; const seen = []
  const check = (ok, what) => { if (!ok) faults.push(what) }
  let offers, homes
  for (let visit = 1; visit <= 2; visit++) {
    await s.start({ keep: true }); const r = new Rcon(door); await r.ask(1, 3, 'pw'); let n = 1; const say = async line => (await r.ask(++n, 2, line)).text
    const is = async (x, y, z, block) => /passed/i.test(await say(`execute if block ${x} ${y} ${z} ${block}`))
    const get = async (who, what) => { const t = await say(`data get entity @e[type=villager,tag=${who},limit=1] ${what}`); return /has the following entity data/.test(t) ? t.replace(/^.*?entity data: /, '') : null }
    const b = await join(port, 'Anna'); assert.equal(b.state, 'play', reason(b)); await until_(() => b.chunks.length > 40, 20000, 'chunks')
    await say('gamemode creative Anna'); await say('tp Anna 16 80 24')
    const here = `visit ${visit}: `
    // ---- the redstone: how often each thing changes within some seconds, asked about every tick
    const ways = { ring: [1, 63, 1, 'redstone_lamp[lit=true]'], observers: [8, 64, 1, 'observer[powered=true]'], hoppers: [12, 64, 1, 'hopper{Items:[{id:"minecraft:diamond"}]}'] }
    const last = {}; const turns = { ring: 0, observers: 0, hoppers: 0 }
    for (const end = Date.now() + 6000; Date.now() < end;) for (const [k, w] of Object.entries(ways)) { const now = await is(...w); if (k in last && last[k] !== now) turns[k]++; last[k] = now }
    seen.push(here + JSON.stringify(turns))
    for (const [k, least] of [['ring', 4], ['observers', 4], ['hoppers', 4]]) check(turns[k] >= least, `${here}${k} changed ${turns[k]} times`)
    check(await is(2, 65, 7, 'piston_head[facing=up]') && await is(2, 66, 7, 'gold_block'), here + 'the piston didn\'t finish')
    let button = 'something else'; for (const q of ['air', 'stone_button[powered=true]', 'stone_button[powered=false]']) if (await is(7, 64, 7, q)) button = q
    check(button === 'stone_button[powered=false]', `${here}the button is ${button}`); check(await is(5, 64, 7, 'redstone_lamp[lit=false]'), here + 'the button\'s lamp stays lit')
    check(await is(12, 64, 7, 'comparator[powered=true]') && await is(13, 64, 7, 'redstone_wire[power=8]'), here + 'the comparator')
    // 1.12.2 kept ticks of water as those of a block, and vanilla's fixers leave them so: that water waits until something touches it.
    check(await is(9, 64, 12, 'water') === !old, here + 'the water')
    // ---- the village
    const jobs = old ? ['librarian', 'butcher', 'armorer'] : ['librarian', 'farmer', 'toolsmith']
    const trades = []; const where = []
    for (let i = 0; i < 3; i++) {
      const data = await get('v' + i, 'VillagerData'); check(data?.includes('minecraft:' + jobs[i]) && /level: 2/.test(data), `${here}v${i} is ${data}`)
      // Its uses and the demand change with the day's work.
      trades.push(((await get('v' + i, 'Offers')) ?? '').match(/(buy|sell): \{[^}]*\}/g)?.join(' '))
      if (!old) where.push(await get('v' + i, 'Brain.memories."minecraft:home"'), await get('v' + i, 'Brain.memories."minecraft:job_site"'))
    }
    check(trades.every(t => /wheat.*emerald.*emerald.*bread/.test(t)), here + 'trades: ' + trades); if (offers) { assert.deepEqual(trades, offers, 'trades after a stop') } else { offers = trades; seen.push(trades[0]) }
    if (!old) { check(where.every(Boolean), here + 'who has a home or work no more: ' + where); if (homes) assert.deepEqual(where, homes, 'homes after a stop'); else { homes = where; seen.push(where[0]) } }
    // Night: each goes to bed. Then a day: each has worked.
    await say('time set 13000'); await say('tick rate 60')
    const asleep = async () => { let k = 0; for (let i = 0; i < 3; i++) if (await get('v' + i, 'sleeping_pos')) k++; return k }
    let k = 0; for (const end = Date.now() + 20000; Date.now() < end && (k = await asleep()) < 3;) await sleep(200)
    seen.push(`${here}${k} sleep`); check(k === 3, `${here}${k} of 3 sleep`)
    if (k) for (let i = 0; i < 3; i++) { const p = await get('v' + i, 'sleeping_pos'); if (!old && p) check(p.replace(/ /g, '').includes(`${18 + 4 * i},64,2`), `${here}v${i} sleeps at ${p}`) }
    // Who worked has filled up what was sold. (That they did isn't among their saved memories: nothing asks for it, so vanilla's brain drops it too.)
    await say('time set 2500'); if (visit === 1 && !old) {
      const w = [false, false, false]; for (const end = Date.now() + 40000; Date.now() < end && w.includes(false);) { for (let i = 0; i < 3; i++) if (!/uses: 2/.test(await get('v' + i, 'Offers') ?? 'uses: 2')) w[i] = true; await sleep(300) }
      seen.push(`${here}worked ${w}`); check(!w.includes(false), `${here}worked: ${w}`)
    }
    await say('tick rate 20'); await sleep(300); b.close(); r.close?.(); const from = s.log.length; const t = Date.now(); const looks = setTimeout(() => { const at = path => { try { return fs.readFileSync(path, 'utf8').trim() } catch { return '' } }; const th = fs.readdirSync(`/proc/${s.pid}/task`).map(i => `${at(`/proc/${s.pid}/task/${i}/stat`).split(') ')[1].split(' ').filter((_, k) => k === 0 || k === 11).join('')} ${at(`/proc/${s.pid}/task/${i}/wchan`)}`); console.log(`still stopping after 5 s: ${th.join(', ')}`) }, 5000)
    const code = (await s.stop('SIGTERM', 40000)).code; clearTimeout(looks); seen.push(`${here}stopped in ${Date.now() - t} ms`); if (code !== 0 || Date.now() - t > 5000) console.log(s.log.slice(from).slice(-1500)); assert.equal(code, 0)
    const odd = s.log.split('\n').filter(l => /ERROR/.test(l)); check(!odd.length, here + odd.slice(0, 3).join(' | '))
  }
  console.log(`${v}: ${seen.join('; ')}`)
  assert.deepEqual(faults, [])
}
await runTests(Object.fromEntries(versions.map(v => [v, () => live(v)])), { limit: 170000, names: [] })
