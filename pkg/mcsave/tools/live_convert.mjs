// `bmc convert` when something is wrong: no world, a world in use, damaged chunks, a full disk. The source stays as it is to the byte,
// what can't be converted is kept and told, and a conversion that was stopped goes on.
//   node pkg/mcsave/tools/live_convert.mjs [vanilla|compact]     the format of the world that is converted
// The full disk is a small memory disk in a namespace of its own (`unshare -rm`), never a real one.
import assert from 'assert/strict'
import { spawnSync } from 'child_process'
import { createHash } from 'crypto'
import fs from 'fs'
import path from 'path'
import { fileURLToPath } from 'url'
import { Server, freePort } from '../../bmc/testing/server.mjs'
import { until_ } from '../../bmc/testing/client.mjs'
import { Rcon } from '../../bmc/testing/rcon.mjs'

const ROOT = path.join(path.dirname(fileURLToPath(import.meta.url)), '../../..'), BIN = process.env.BMC_BIN || path.join(ROOT, 'build/bmc')
const from = process.argv[2] ?? 'vanilla', to = from === 'vanilla' ? 'compact' : 'vanilla'
const X = [1, 20, 40, 60, 513, 532]

async function open (dir, props) {
  const s = new Server(dir), port = await freePort()
  await s.start({ keep: props === null, props: { 'enable-rcon': 'true', 'rcon.port': port, 'rcon.password': 'pw', 'chunk-format': from, ...props } })
  const r = new Rcon(props === null ? Number(/^rcon.port=(\d+)/m.exec(fs.readFileSync(path.join(s.dir, 'server.properties'), 'utf8'))[1]) : port); await r.ask(1, 3, 'pw'); let n = 10
  s.say = async line => { const id = ++n; let a; r.s.write(Rcon.packet(id, 2, line)); await until_(() => (a = r.got.find(p => p.id === id)), 30000, 'the answer to ' + line); return a.text }
  s.near = async () => { for (const x of X) await s.say(`forceload add ${x} 5`); await until_(async () => (await Promise.all(X.map(x => s.say(`execute if loaded ${x} 0 5`)))).every(t => /passed/.test(t)), 20000, 'the chunks') }
  return s
}
const run = (cwd, args, before = '') => {
  const env = { ...process.env, BMC_DATA: path.join(ROOT, 'build/bmc.dat') }
  const r = before ? spawnSync('unshare', ['-rm', 'sh', '-c', before + '\n"$0" "$@"; code=$?\n' + 'after; exit $code', BIN, ...args], { cwd, encoding: 'utf8', env, timeout: 60000 }) : spawnSync(BIN, args, { cwd, encoding: 'utf8', env, timeout: 60000 })
  return { code: r.status, text: r.stdout + r.stderr }
}
/** Every file with its contents; the lock is touched by whoever looks. */
const all = top => fs.readdirSync(top, { recursive: true }).filter(f => fs.statSync(path.join(top, f)).isFile() && !/session\.lock$/.test(f)).sort().map(f => f + ' ' + createHash('sha1').update(fs.readFileSync(path.join(top, f))).digest('hex'))
const refused = (r, says) => { assert.notEqual(r.code, 0, 'it says that all went well: ' + r.text); assert.equal(typeof r.code, 'number', 'it was killed'); assert.match(r.text, says) }

const s = await open('convert-' + from, {}); const at = s.dir, world = path.join(at, 'world')
await s.near(); for (const x of X) assert.match(await s.say(`setblock ${x} -50 5 gold_block`), /Changed/)
await s.say('save-all flush')
refused(run(at, ['convert', to, 'used']), /could not be opened|already locked|in use|another process|lock/i); assert(!fs.existsSync(path.join(at, 'used')), 'something was made of a world in use')
assert.equal((await s.stop()).code, 0)
const whole = all(world)

refused(run(at, ['convert', to]), /usage: bmc convert/); refused(run(at, ['convert', to, '']), /usage: bmc convert/); refused(run(at, ['convert', 'zip', 'x']), /usage: bmc convert/)
const empty = path.join(at, 'nothing'); fs.mkdirSync(empty); fs.copyFileSync(path.join(at, 'server.properties'), path.join(empty, 'server.properties'))
refused(run(empty, ['convert', to, 'x']), /there is no world in/); assert(!fs.existsSync(path.join(empty, 'world')), 'a world was made')
fs.mkdirSync(path.join(at, 'taken')); fs.writeFileSync(path.join(at, 'taken/mine'), 'x')
refused(run(at, ['convert', to, 'taken']), /./); assert.deepEqual(fs.readdirSync(path.join(at, 'taken')), ['mine'])
refused(run(at, ['convert', to, 'world']), /./); refused(run(at, ['convert', to, 'world/inside']), /./)
assert.deepEqual(all(world), whole, 'the source changed')
console.log('  refusals: 7 of 7, the source untouched')

// A disk that is full on the way; what was done stays, and with room the conversion goes on.
const half = path.join(at, 'half'); fs.mkdirSync(half)
let r = run(at, ['convert', to, 'half/w'], `after() { cp -r half/w kept 2>/dev/null; }; mount -t tmpfs -o size=24k none half || exit 77`)
assert.notEqual(r.code, 77, 'no memory disk'); refused(r, /No space left on device/)
assert.deepEqual(all(world), whole, 'the source changed')
console.log('  full disk: ' + r.text.trim().split('\n').at(-1).slice(0, 160))
r = run(at, ['convert', to, 'kept']); assert.equal(r.code, 0, r.text); assert.match(r.text, /Converted \d+ chunks/)

async function holds (name, gone) {
  const p = path.join(at, 'server.properties'); fs.writeFileSync(p, fs.readFileSync(p, 'utf8').replace(/^level-name=.*\n?/mg, '').replace(/^chunk-format=.*\n?/mg, '') + `\nlevel-name=${name}\nchunk-format=${to}\n`)
  const t = await open('convert-' + from, null); await t.near()
  for (const x of X) assert.equal(/passed/.test(await t.say(`execute if block ${x} -50 5 gold_block`)), !gone.includes(x), `gold at ${x} in ${name}`)
  assert.equal((await t.stop()).code, 0); assert(!/ERROR/.test(t.log), t.log)
  fs.writeFileSync(p, fs.readFileSync(p, 'utf8').replace(/^level-name=.*\n/mg, '').replace(/^chunk-format=.*\n/mg, '') + `chunk-format=${from}\n`)
}
await holds('kept', [])

// One region whose chunks are spoilt: the other is converted, the bytes are kept.
const region = path.join(world, 'dimensions/minecraft/overworld/region'), far = fs.readdirSync(region).find(f => /^r\.1\.0\./.test(f)), bytes = fs.readFileSync(path.join(region, far))
bytes.fill(0xab, from === 'compact' ? Math.floor(bytes.length / 3) : 8192); fs.writeFileSync(path.join(region, far), bytes)
const spoilt = all(world); r = run(at, ['convert', to, 'rest'])
refused(r, /\d+ chunks could not be converted; their regions are in rest\/unconverted/); assert.deepEqual(all(world), spoilt, 'the source changed')
const saved = fs.readdirSync(path.join(at, 'rest/unconverted'), { recursive: true }).filter(f => f.endsWith(path.basename(far)))
assert.equal(saved.length, 1); assert(fs.readFileSync(path.join(at, 'rest/unconverted', saved[0])).equals(bytes), 'the kept region differs')
console.log('  damaged: ' + r.text.trim().split('\n').slice(-3).map(l => l.slice(0, 150)).join(' | '))
await holds('rest', [513, 532])
console.log(`PASS convert from ${from}`); process.exit(0)
