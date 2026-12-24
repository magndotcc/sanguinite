#!/usr/bin/env node
// /fetchprofile and /perf on a running server whose profiles come from a service made up here:
//   node tools/bot/errands.mjs --bin bmc --data bmc.dat --dir DIR [--port 28200]
// Written to be able to fail: what the service is asked is compared too.
import fs from 'fs'
import http from 'http'
import path from 'path'
import { Server } from './play/server.mjs'

const arg = (name, other) => { const i = process.argv.indexOf(name); return i < 0 ? other : process.argv[i + 1] }
const port = Number(arg('--port', 28200)), dir = path.resolve(arg('--dir', 'errands'))
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
const id = '0123456789abcdef0123456789abcdef', asked = []
const service = http.createServer((q, a) => {
  asked.push(q.url)
  const say = (status, body) => { a.writeHead(status, { 'content-type': 'application/json' }); a.end(body === undefined ? '' : JSON.stringify(body)) }
  const at = `http://127.0.0.1:${port + 1}`
  if (q.url === '/discovery') return say(200, { discovery: { profiles: { endpoints: { getByName: { uri: `${at}/name/{name}` } } }, session: { endpoints: { getProfileById: { uri: `${at}/id/{profileId}` } } } } })
  if (q.url === '/name/someone') return say(200, { id, name: 'SomeOne' })
  if (q.url === `/id/${id}?unsigned=false`) return say(200, { id, name: 'SomeOne', properties: [{ name: 'textures', value: 'dmFsdWU=', signature: 'c2ln' }], profileActions: [] })
  if (q.url.startsWith('/id/')) return say(204)
  say(404, { path: q.url, errorMessage: 'none' })
})
await new Promise(resolve => service.listen(port + 1, '127.0.0.1', resolve))
fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true })
fs.writeFileSync(path.join(dir, 'server.properties'), `server-ip=127.0.0.1\nserver-port=${port}\nonline-mode=false\nlevel-type=minecraft\\:flat\npause-when-empty-seconds=0\n`)
fs.writeFileSync(path.join(dir, 'eula.txt'), 'eula=true\n')
const server = new Server({ bin: path.resolve(arg('--bin')), data: path.resolve(arg('--data')), dir, port, args: ['--discovery-url', `http://127.0.0.1:${port + 1}/discovery`] })
await server.start({}, { keep: true })
const wrong = []
async function expect (command, sign, ms = 8000) {
  const from = server.log.length, end = Date.now() + ms
  server.proc.stdin.write(`${command}\n`)
  while (!sign.test(server.log.slice(from))) { if (Date.now() > end) { wrong.push(`/${command}: no ${sign} but ${server.log.slice(from)}`); return } await sleep(20) }
}
const same = (what, got, want) => { if (JSON.stringify(got) !== JSON.stringify(want)) wrong.push(`${what}: ${JSON.stringify(got)}, not ${JSON.stringify(want)}`) }
await expect('fetchprofile name SomeOne', /Resolved profile for name SomeOne: \[Copy Component\]/)
same('asked for a name', asked.splice(0), ['/discovery', '/name/someone', `/id/${id}?unsigned=false`])
await expect('fetchprofile name SomeOne', /Resolved profile for name SomeOne:/)
await expect('fetchprofile id 01234567-89ab-cdef-0123-456789abcdef', /Resolved profile for ID 01234567-89ab-cdef-0123-456789abcdef:/)
same('asked again', asked.splice(0), [])
await expect('fetchprofile name nobody', /Failed to resolve profile for name nobody/)
await expect('fetchprofile id 11111111-1111-1111-1111-111111111111', /Failed to resolve profile for ID 11111111/)
same('asked for nobody', asked.splice(0), ['/name/nobody', '/id/11111111111111111111111111111111?unsigned=false'])
await expect('perf start', /Started a 10-second performance/)
await sleep(300)
await expect('perf stop', /Stopped performance profiling after [\d.]+ second\(s\) and \d+ tick\(s\)[^]*report in [^\n]*\.zip/)
await expect('perf start', /Started a 10-second/)
await expect('list', /Stopped performance profiling after 10\.\d+ second/, 14000)
const folder = path.join(dir, 'debug/profiling'), files = fs.existsSync(folder) ? fs.readdirSync(folder) : []
if (files.length < 1 || !files.every(f => fs.readFileSync(path.join(folder, f)).readUInt32LE(0) === 0x04034b50)) wrong.push(`reports: ${files}`)
const how = await server.stop(); service.close()
if (how.code !== 0) wrong.push(`the server ended with ${JSON.stringify(how)}`)
if (arg('--talk')) console.log(server.log)
console.log(wrong.length ? wrong.join('\n') : 'errands: all as asked')
process.exit(wrong.length ? 1 : 0)
