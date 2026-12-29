#!/usr/bin/env node
// What Mojang's server completes at every node of its commands, for command_completions_tests.blood:
//   unshare -rn sh -c 'ip link set lo up && node pkg/bmc/testing/record_suggestions.mjs OUT [ours]'
// OUT is ~/.cache/bmc-ref/fixtures/bmc/completions.tsv; it never enters the repo. `unshare` leaves the server nobody to ask. With `ours` the
// program in BMC_BIN is asked instead. Lines: F a file of the data pack, S a command that sets the world up, L a number and a list, Q who asks, what, from, length, list; from -1: no answer.
import fs from 'fs'
import os from 'os'
import path from 'path'
import { spawn } from 'child_process'
import { join, reason, until_ } from './client.mjs'
import { Rcon } from './rcon.mjs'
import { ROOT, sleep } from './server.mjs'
import { Writer } from '../../../tools/bot/lib/wire.mjs'

const PREDICATE = '{"type":"minecraft:random_chance","chance":0.5}', MODIFIER = '{"type":"minecraft:set_count","count":1}'
export const SETUP = [
  'gamerule spawn_mobs false', 'time set 6000', 'gamerule advance_time false', 'tp Player1 8 -60 8',
  'scoreboard objectives add kills dummy', 'scoreboard objectives add Trig trigger', 'scoreboard objectives add trig2 trigger', 'scoreboard objectives add tRig_b trigger', 'scoreboard objectives add hearts health',
  'scoreboard players enable Player1 trig2', 'scoreboard players enable Player1 tRig_b', 'scoreboard players enable nobody_here Trig', 'scoreboard players set Player1 kills 3', 'scoreboard players set nobody_here kills 4',
  'team add red_team', 'team add Blue', 'team add blue', 'bossbar add a:one "x"', 'bossbar add two "y"', 'bossbar add zoo:lion_king "z"', 'data merge storage foo:bar {a:1}', 'data merge storage baz {b:2}', 'data merge storage foo:deep/er {b:2}',
  'stopwatch create a:w', 'stopwatch create timer', 'random value 1..2 my:seq', 'random roll 1..2 other', 'summon minecraft:armor_stand 9 -60 9 {Tags:["wood","a.b"],NoGravity:1b}', 'summon minecraft:pig 7 -60 7 {Tags:["pink"],NoAI:1b}', 'tag Player1 add alpha', 'tag Player1 add beta.x',
  'attribute Player1 minecraft:movement_speed modifier add my:mod 0.01 add_value', 'attribute Player1 minecraft:movement_speed modifier add other 0.01 add_value', 'attribute @e[type=minecraft:pig,limit=1] minecraft:movement_speed modifier add pig:mod 0.01 add_value',
  'ban Fred', 'ban fiona', 'ban-ip 10.0.0.1', 'ban-ip 10.0.0.23', 'whitelist add Bob', 'whitelist add Player1', 'op Carl',
  'schedule function zoo:feed 1000d', 'schedule function a:b 900d'
]
/** The pack `demo` of that world, by the place under `data/`. A second one, `other`, is there and off. */
export const PACK = [
  ['zoo/function/feed.mcfunction', 'time query gametime'], ['zoo/function/night/howl.mcfunction', 'time query gametime'], ['minecraft/function/hello.mcfunction', 'time query gametime'], ['a/function/b.mcfunction', 'time query gametime'],
  ['zoo/tags/function/all.json', '{"values":["zoo:feed","a:b"]}'], ['minecraft/tags/function/noon_bell.json', '{"values":[]}'], ['zoo/loot_table/den.json', '{"pools":[]}'], ['zoo/advancement/tamed.json', '{"criteria":{"second":{"trigger":"minecraft:impossible"},"First one":{"trigger":"minecraft:impossible"}}}'],
  ['zoo/recipe/pie.json', '{"type":"minecraft:crafting_shapeless","ingredients":["minecraft:stick"],"result":{"id":"minecraft:bread"}}'], ['zoo/predicate/luck.json', PREDICATE], ['zoo/item_modifier/one.json', MODIFIER]
]
const tree = fs.readFileSync(path.join(ROOT, 'pkg/mcexec/tree_data.blood'), 'utf8')
const block = name => tree.split(name + ': str = """')[1].split('"""')[0].split('\n').map(l => l.trim()).filter(Boolean)
const specs = block('TREE_ARGUMENTS')

/** Something valid for an argument, and what somebody may have typed of it or in its place. */
const BLOCK = ['s', 'minecraft:oak_s', 'chest', 'chest[', 'chest[f', 'chest[facing', 'chest[facing=', 'chest[facing=no', 'chest[facing=north', 'chest[facing=north,', 'chest[facing=north,t', 'chest[facing=north]', 'chest[]', 'stone', 'stone[', 'wheat[age=', 'wheat[age=1', 'wheat[age=1 ', 'stone{', 'oak_stairs[ facing = north , ha', 'chest[facing=north,facing', 'chest[bad=', 'minecraft:nothing', 'AIR', 'chest{}', 'CHEST[']
const ITEM = ['s', 'diamond_s', 'stick', 'stick[', 'stick[!', 'stick[!da', 'stick[dam', 'stick[damage', 'stick[damage=', 'stick[damage=1', 'stick[damage=1,', 'stick[damage=1,!', 'stick[damage=1,!lore', 'stick[damage=1,damage', 'stick[creative_slot_lock', 'stick[]', 'minecraft:nothing', 'stick[minecraft:max', '_sword', 'pickaxe', 'stick[ ', 'stick[damage=1 ', 'stick[damage=1 , ']
const samples = {
  0: ['0', ['~']], 1: ['1 2 3', ['~', '^', '1', '1 ', '1 2', '1 2 ', '~ ~', '^ ', '^1 ^', 'a', '1 a', '1  ', '1.5', '1 2 3', '1 2 ~']], 5: ['1 2', ['~', '^', '1', '1 ', 'a', '1 2']],
  60: ['1 2', ['~', '^', '1', '1 ', 'a', '1.5 ']], 61: ['1 2 3', ['~', '^', '1', '1 ', '1 2', '1 2 ', '^ ', '1.5', 'a']], 47: ['0 0', ['~', '1 ']],
  2: ['stone', [...BLOCK, '#', '#s', '#minecraft:st', '#stairs', '#stairs[', '#stairs[f', '#stairs[facing=', '#stairs[facing=north', '#stairs[facing=north,', '#stairs[facing=north,h', '#stairs[facing=north]', '#nothing', '#buttons[powered=', '#shulker_boxes', '#all_signs[rotation=', '#all_signs[rotation=1', '#dirt', '#dirt[', '#crops[age=', '#stairs[zzz=', '#stairs[zzz=1']],
  3: ['stone', [...BLOCK, '#', '#stairs']], 4: ['true', ['t', 'T', 'x', 'fals']], 6: ['"x"', []], 7: ['1.0', ['m', '1']], 8: ['1', ['m', '1']], 9: ['server_links', ['s', 'minecraft:q', '{']], 10: ['overworld', ['the', 'minecraft:o', 'nether', 'END']],
  11: ['1.0', ['1']], 12: ['@s', ['P', '@', 'play', '@e[', 'Player1']], 13: ['eyes', ['e', 'F']], 14: ['oak', ['oak', 'minecraft:s', '{']], 15: ['1.0', ['2', '6', '1']], 16: ['1..2', ['1']], 17: ['a:b', ['a', '#', '#a', 'a:', 'tick', '#mine', 'load', 'z', '#z', 'ho', 'h', 'zoo:night', '#noon']],
  18: ['Player1', ['P', 'p', 'f', 'F', 'B', 'C', '@', 'Player2', '1', '@a[', 'x']], 19: ['creative', ['c', 'S', 'x']], 20: ['x', ['x']], 21: ['world_surface', ['w', 'm', 'surface', 'MOTION']], 22: ['F00', ['F', 'f', 'FF', '0']], 23: ['1..2', ['1']], 24: ['1', ['1']], 29: ['1', ['1']],
  25: ['stick', ['s', '*', '*[', '#', '#s', '#minecraft:sw', '#swords', '#swords[', '*[d', '*[!', '*[!d', '*[damage', '*[damage=', '*[damage~', '*[damage~1', '*[damage~1]', '*[damage]', '*[damage|', '*[damage,', '*[damage, ', '*[custom_data=', '*[custom_data={}', '*[custom_data={}]', '*[count', '*[count=1', '*[enchantments', '*[nothing', '*[]', '*[ ', 'stick', 'stick[', 'stic', 'minecraft:st', '*[damage=1,', '*[damage=1|', '*[damage=1,x', '*[jukebox_playable', '#nothing', '##', ' ', 'stick ', '*[!!', '*[map_post', '*[pre']],
  26: ['weapon', ['w', 'container.1', 'a', 'x', 'hotbar', 'mainhand', '1']], 27: ['weapon', ['w', 'container.', 'armor', '*', 'x', 'contents']], 28: ['stick', ITEM],
  30: ['minecraft:nothing', ['m', '{']], 31: ['minecraft:nothing', ['m', '{']], 32: ['blocks/stone', ['blocks/st', 'chests', 'minecraft:entities/z', '{', 'pig', 'x']], 33: ['x', ['x']], 34: ['{}', ['{']], 35: ['a', ['a', 'a.']], 36: ['1', []],
  37: ['kills', ['k', 'T', 't', 'b', 'x', 'hearts']], 38: ['dummy', ['d', 'minecraft.used:minecraft.st', 'teamkill', 'minecraft.custom:', 'jump', 'KILL', 'killedByTeam.bl', 'zombie']], 39: ['+=', ['+', '<', '=', 'x']], 40: ['flame', ['f', 'minecraft:s', 'dust', 'dust{', 'smoke']],
  41: ['x', ['x']], 42: ['vanilla', ['v', '"', '"v', 'x', 'f']], 44: ['a:b', ['a', 'a:', 'f', 'foo:d', 't', 'my', 'b', 'deep', 'king', 'x', 'block.stone', 'minecraft:entity.pig', 'noon', 'd', 'minecraft:m', 'zoo:f', '#', 'z']], 43: null, 45: null, 46: null,
  48: ['@s', ['P', '@', '*', 'nobody', '@e[']], 49: ['sidebar', ['s', 'sidebar.team.b', 'l', 'team', 'below']], 50: ['weapon', ['w', 'container', '{']], 51: ['{}', []], 52: ['whack', ['w', 'N']], 53: ['xy', ['x']], 54: ['Blue', ['b', 'B', 'r', 'team', 'x']], 55: ['red', ['r', 'dark', 'blue']],
  56: ['none', ['n', 'left', 'right']], 57: ['none', ['n', '1', '90', 'clock']], 58: ['1t', ['1', '1t', '1.5', '20', 't', '1x', '6', '-1', '1 ']], 59: ['0-0-0-0-0', ['0']], 62: ['x', ['p', 'a', 'w', 'b', 'x', '1', '10.', 'beta', 'PINK']]
}
const byRegistry = {
  advancement: ['story/root', ['story/r', 'minecraft:nether', 'recipes/misc/b', 'x', 'root']], attribute: ['movement_speed', ['m', 'minecraft:a', 'speed']], damage_type: ['generic', ['g', 'fire']], enchantment: ['sharpness', ['s', 'minecraft:f', 'protection']], entity_type: ['pig', ['p', 'minecraft:z', 'boat']],
  mob_effect: ['speed', ['s', 'jump']], point_of_interest_type: ['home', ['h', '#', '#v']], recipe: ['stick', ['stick', 'minecraft:oak', 'dye', 'armor']], test_instance: ['always_pass', ['a', '*', 'minecraft:a']], timeline: ['day', ['d', 'm', 'minecraft:v']],
  world_clock: ['overworld', ['o', 'the']], 'worldgen/biome': ['plains', ['p', '#', '#is_', '#minecraft:h', 'minecraft:d']], 'worldgen/structure': ['mineshaft', ['m', '#', '#v', 'minecraft:v']], 'worldgen/template_pool': ['empty', ['e', 'village/plains', 'bastion']]
}
const sample = i => { const s = specs[i].split(' '), r = s.find(x => x.startsWith('registry=')); return r ? byRegistry[r.slice(19)] : samples[s[0]] }
/** Who asks what: at each node nothing yet, and something of each argument; literals are tried by a letter. */
export function questions () {
  const out = new Set(), above = [''], tried = new Set()
  for (const l of block('TREE_NODES')) {
    const [, depth, name] = /^(\d+) (\S+)/.exec(l), d = Number(depth), arg = /^(\d+):(.*)$/.exec(name), before = d > 1 ? above[d - 1] + ' ' : '/'
    if (arg) {
      const s = sample(Number(arg[1])); if (!s) throw new Error('no sample for ' + specs[arg[1]])
      if (![6, 36, 51].includes(Number(specs[arg[1]].split(' ')[0]))) out.add(before)
      // The words once for each command: `/data` and `/execute` have the same argument in dozens of places.
      const once = above[1] + ' ' + arg[1]; if (!tried.has(once)) { tried.add(once); for (const t of s[1]) out.add(before + t) }
      // What stands before others must be there: objectives, bars and the like.
      above[d] = before + s[0]
    } else { out.add(before); if (d < 4) out.add(before + name[0]); above[d] = before + name }
    above.length = d + 1
  }
  for (const q of ['/attribute Player1 movement_speed modifier remove ', '/attribute Player1 movement_speed modifier value get o', '/attribute @s max_health modifier remove ', '/attribute @e[type=pig,limit=1] movement_speed modifier remove ', '/attribute @e[type=armor_stand,limit=1] movement_speed modifier remove ',
    '/tag @e[type=pig] remove ', '/tag @e remove ', '/tag @e remove b', '/tag @e[type=cow] remove ', '/tag @a remove ', '/tag nobody_here remove ', '/tag Player2 remove ', '/scoreboard players enable * ', '/scoreboard players enable @a ', '/scoreboard players enable nobody_here ', '/scoreboard players enable Player1 T', '/scoreboard players enable @e[type=pig] ',
    '/advancement grant @s only nothing ', '/advancement grant @s only story/mine_diamond ', '/advancement grant @s only husbandry/balanced_diet ', '/advancement grant @s only husbandry/balanced_diet app', '/time of the_end set ', '/time of the_end query ', '/time of nothing set ', '/time set ', '/time set m', '/time query ', '/time query d',
    '/execute run ', '/execute run tag Player1 remove ', '/execute as @e[type=pig] run tag @s remove ', '/execute in the_nether run time set ', '/execute if score @s kills = @s ', '/trigger ', '/trigger trig2 ', '/trigger T', 'trigger ', 'tag Player1 remove a', '/teammsg ', '/tellraw @s ["",{selector:"', '/me @', '/msg Player1 @e[', '/say P', '/', '', '/nothing ', '/whitelist remove ', '/whitelist add ', '/w', '/tm']) out.add(q)
  for (const q of ['/advancement grant @s only zoo:tamed ', '/advancement grant @s only z', '/recipe give @s z', '/loot give @s loot zoo:', '/execute if predicate z', '/item modify entity @s weapon z', '/datapack disable "file/d', '/datapack enable "file/']) out.add(q)
  return [...out]
}

async function main () {
  const out = path.resolve(process.argv[2]), ours = process.argv[3] === 'ours', dir = path.join(os.homedir(), '.cache/bmc-ws/record-suggestions-' + (ours ? 'ours' : 'mojang')), port = 24201
  fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true }); fs.writeFileSync(dir + '/eula.txt', 'eula=true\n')
  fs.writeFileSync(dir + '/server.properties', Object.entries({ 'server-port': port, 'server-ip': '127.0.0.1', 'online-mode': false, 'white-list': false, 'level-type': 'minecraft\\:flat', 'generate-structures': false, 'enable-rcon': true, 'rcon.port': port + 1, 'rcon.password': 'x', 'view-distance': 3, 'simulation-distance': 3, 'level-seed': 1, 'spawn-protection': 0, 'max-tick-time': -1, 'initial-disabled-packs': 'file/other' }).map(e => e.join('=')).join('\n') + '\n')
  for (const name of ['demo', 'other']) { const at = `${dir}/world/datapacks/${name}`; fs.mkdirSync(at, { recursive: true }); fs.writeFileSync(at + '/pack.mcmeta', '{"pack":{"description":"p","min_format":129,"max_format":129}}') }
  for (const [f, text] of PACK) { const at = `${dir}/world/datapacks/demo/data/${f}`; fs.mkdirSync(path.dirname(at), { recursive: true }); fs.writeFileSync(at, text) }
  const java = fs.readdirSync('/usr/lib/jvm').find(x => /^java-25/.test(x))
  const proc = ours ? spawn(process.env.BMC_BIN, [], { cwd: dir, env: { ...process.env, BMC_SESSION_SERVER: 'http://127.0.0.1:1' } }) : spawn(`/usr/lib/jvm/${java}/bin/java`, ['-Xmx1500M', '-jar', os.homedir() + '/.cache/bmc-ws/vbench/vanilla/server.jar', 'nogui'], { cwd: dir })
  process.on('exit', () => proc.kill('SIGKILL'))
  let log = ''; for (const s of [proc.stdout, proc.stderr]) s.on('data', d => { log += d })
  await until_(() => /RCON running on/.test(log) && /Done \(|Listening on/.test(log) || proc.exitCode !== null, 90000, 'the start').catch(e => { throw new Error(e.message + log.slice(-1500)) })
  await sleep(500)
  const rc = new Rcon(port + 1); await rc.ask(1, 3, 'x'); const cmd = async t => (await rc.ask(2, 2, t)).text
  const bots = []; for (const n of ['Player1', 'Player2']) { const b = await join(port, n); if (b.state !== 'play') throw new Error(reason(b)); bots.push(b) }
  await cmd('op Player1'); await sleep(300)
  const lines = PACK.map(f => 'F\t' + f.join('\t'))
  for (const c of SETUP) { const a = await cmd(c); if (/Unknown|Incorrect|No entity|Expected|<--/.test(a)) throw new Error(c + ': ' + a); lines.push('S\t' + c) }
  await cmd('tick rate 1000')
  const lists = new Map(), silent = []; let id = 10, n = 0
  const ask = async (who, line) => {
    const b = bots[who], w = new Writer(); id++; w.varint(id); w.string(line, 32500); b.packets.length = 0; b._send('play', 'command_suggestion', w)
    let p; const till = Date.now() + 600; while (!(p = b.packets.find(p => p.name === 'command_suggestions')) && !b.closed && Date.now() < till) await sleep(1)
    if (b.closed) throw new Error('closed at ' + line)
    // An argument that isn't there throws where nobody catches it: the client never hears.
    if (!p) { silent.push(line); lines.push(`Q\t${who}\t${line}\t-1\t0\t0`); n++; return }
    const d = p.payload; let at = 0; const varint = () => { let v = 0, s = 0, x; do { x = d[at++]; v |= (x & 127) << s; s += 7 } while (x & 128); return v }, text = () => { const l = varint(); at += l; return d.subarray(at - l, at).toString() }
    if (varint() !== id) throw new Error('another answer'); const from = varint(), length = varint(), found = []
    for (let k = varint(); k > 0; k--) { let t = text(); if (d[at++]) { const start = at; const { value, end } = tip(d, start); at = end; t += '\x02' + value }; found.push(t) }
    if (at !== d.length) throw new Error('bytes left for ' + line)
    const all = found.join('\x01'); if (!lists.has(all)) { lists.set(all, lists.size); lines.push(`L\t${lists.size - 1}\t${all}`) }
    lines.push(`Q\t${who}\t${line}\t${from}\t${length}\t${lists.get(all)}`); n++
  }
  console.error('asking after', Math.round(performance.now()), 'ms'); const all = questions(); for (const q of all) await ask(0, q)
  // Without rights: every command's name, and what everybody may use.
  for (const q of all.filter(q => /^\/?\w?$|^\/(trigger|msg|help|list|me|random|teammsg|tell|w|tm|tag|op|whitelist|function) \S*$/.test(q))) await ask(1, q)
  for (const q of ['/random value 1..2 ', '/random value 1..2 m', '/random reset ', '/tag Player1 remove ', '/trigger trig2 ', '/msg @', '/execute if ']) await ask(1, q)
  // With a tag among the scheduled ones vanilla throws at its `#`, and never answers.
  const late = 'schedule function #zoo:all 900d'; await cmd(late); lines.push('S\t' + late)
  for (const q of ['/schedule clear ', '/schedule clear z', '/schedule ']) await ask(0, q)
  fs.writeFileSync(out, lines.join('\n') + '\n'); console.log(n, 'questions', lists.size, 'lists; no answer to', silent.length, JSON.stringify(silent.slice(0, 40)), (log.match(/.*(ERROR|WARN).*/g) ?? []).slice(0, 5)); console.log('ms', Math.round(performance.now())); process.exit(0)
}
/** A tooltip: a string, or {translate: KEY}, as network NBT. */
function tip (d, at) {
  const str = () => { const l = d.readUInt16BE(at); at += 2 + l; return d.subarray(at - l, at).toString() }
  const kind = d[at++]; if (kind === 8) { const value = '"' + str(); return { value, end: at } }
  if (kind !== 10) throw new Error('a tooltip of kind ' + kind)
  const parts = []; for (;;) { const k = d[at++]; if (!k) break; const name = str(); if (k !== 8) throw new Error(name + ' has kind ' + k); parts.push(name === 'translate' ? str() : name + '=' + str()) }
  return { value: parts.join(','), end: at }
}
if (process.argv[2]) await main()
