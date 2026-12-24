// What the server shows players besides the world: each other on the locator bar, dialogs, links and its resource pack.
import crypto from 'crypto'
import { assert, same, until, sleep, plus } from '../stage.mjs'
import { Writer } from '../../lib/wire.mjs'

/// `UUIDUtil.createOfflinePlayerUUID`.
function offline (name) {
  const h = crypto.createHash('md5').update(`OfflinePlayer:${name}`).digest()
  h[6] = (h[6] & 0x0f) | 0x30; h[8] = (h[8] & 0x3f) | 0x80
  return h.toString('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5')
}
const keyOf = id => String(id).replace(/-/g, '')
const onBar = (p, other) => { for (const [id, w] of p.bar) if (keyOf(id) === keyOf(offline(other.name))) return w }

async function locator_bar (s) {
  const a = await s.join(), b = await s.join(), o = await s.floor(8, 8)
  await s.bring(a, o); await s.bring(b, plus(o, 0, 0, 4))
  const w = await s.sign('the locator bar', () => onBar(a, b), 4000, 'nobody is on it')
  same('how somebody near is shown', w.form, 'block'); same('the style', w.style, 'minecraft:default'); same('the colour', w.color, null)
  await until(() => onBar(a, b).at.join() === `${o.x},${o.y},${o.z + 4}`, 2000, () => `they stand at ${o.x},${o.y},${o.z + 4}, on the bar at ${onBar(a, b).at}`)
  assert(onBar(b, a), 'only one of the two sees the other')
  assert(!onBar(a, a), 'one sees oneself')
  // `ServerPlayer`'s modifier waypoint_transmit_range_crouch.
  b.sneak(true); await until(() => !onBar(a, b), 2000, 'who sneaks is still on the bar')
  assert(onBar(b, a), 'who sneaks sees nobody any more')
  b.sneak(false); await until(() => onBar(a, b), 2000, 'who stands up again is not on the bar')
  // `Waypoint.addHideAttribute` on heads.
  await s.must(`item replace entity ${b.name} armor.head with carved_pumpkin`).catch(() => null)
  if (b.cells[39]?.name === 'carved_pumpkin') {
    await until(() => !onBar(a, b), 2000, 'who wears a pumpkin is still on the bar')
    await s.must(`item replace entity ${b.name} armor.head with air`)
    await until(() => onBar(a, b), 2000, 'without the pumpkin they are not on the bar')
  }
  // `TeamColor.RED` is 0xff5555, and black is drawn as 0x303030.
  await s.must('team add reds'); await s.must('team modify reds color red'); await s.must(`team join reds ${b.name}`)
  await until(() => onBar(a, b)?.color === 0xff5555, 2000, () => `one of a red team is on the bar in ${onBar(a, b)?.color}`)
  await s.must('team modify reds color black')
  await until(() => onBar(a, b)?.color === 0x303030, 2000, () => `one of a black team is on the bar in ${onBar(a, b)?.color}`)
  await s.must(`waypoint modify ${b.name} style set bowtie`); await s.must(`waypoint modify ${b.name} color hex 112233`)
  await until(() => { const x = onBar(a, b); return x?.style === 'minecraft:bowtie' && x.color === 0x112233 }, 2000, () => `/waypoint modify shows ${JSON.stringify(onBar(a, b))}`)
  assert(/2/.test(await s.must('waypoint list')), '/waypoint list does not have the two')
  await s.must('gamerule locator_bar false'); await until(() => !a.bar.size && !b.bar.size, 2000, 'the game rule leaves people on the bar')
  await s.must('gamerule locator_bar true'); await until(() => onBar(a, b) && onBar(b, a), 2000, 'the game rule does not bring them back')
  // Beyond the chunks they are sent the chunk is shown, beyond 332 blocks the direction: atan2 of the way, here due east.
  await s.must(`tp ${b.name} ${o.x + 200.5} ${o.y} ${o.z + 0.5}`)
  await until(() => onBar(a, b)?.form === 'chunk', 4000, () => `200 blocks away they are shown as ${JSON.stringify(onBar(a, b))}`)
  same('the chunk', onBar(a, b).at.join(), `${(o.x + 200) >> 4},${o.z >> 4}`)
  await s.must(`tp ${b.name} ${o.x + 400.5} ${o.y} ${o.z + 0.5}`)
  await until(() => onBar(a, b)?.form === 'direction', 4000, () => `400 blocks away they are shown as ${JSON.stringify(onBar(a, b))}`)
  assert(Math.abs(Math.abs(onBar(a, b).at[0]) - Math.PI / 2) < 0.02, `the direction due east is ${onBar(a, b).at[0]}`)
  await b.leave(); await until(() => !onBar(a, b), 3000, 'who left is still on the bar')
  return 'seen, sneaking, coloured, styled, by rule, far and gone'
}

async function dialogs (s) {
  const p = await s.join()
  await s.must(`dialog show ${p.name} server_links`)
  await s.sign('dialogs', () => p.dialog, 2000, '/dialog show shows nothing')
  // data/minecraft/dialog in the order of the registry: custom_options, quick_actions, server_links.
  same('the dialog\'s number', p.dialog.number, 2)
  await s.must(`dialog clear ${p.name}`); await until(() => !p.dialog, 2000, '/dialog clear leaves it')
  await s.must(`dialog show ${p.name} {type:"minecraft:notice",title:"Hello"}`)
  await until(() => p.dialog?.written, 2000, 'a written dialog is not shown')
  assert(JSON.stringify(p.dialog.written, (k, v) => typeof v === 'bigint' ? String(v) : v).includes('Hello'), `the dialog came as ${JSON.stringify(p.dialog.written, (k, v) => typeof v === 'bigint' ? String(v) : v)}`)
  return 'by name, cleared, written'
}

const PACK = 'http://127.0.0.1:9/pack.zip'
async function required_pack (s) {
  const refused = 'multiplayer.requiredTexturePrompt.disconnect'
  const no = await s.join(undefined, { packAnswer: 1 }).then(() => null, e => e)
  const first = s.players[0]
  assert(no, 'who refuses the pack plays all the same')
  await until(() => first.disconnectReason, 2000, 'who refuses the pack is not told why they go')
  assert(JSON.stringify(first.disconnectReason).includes(refused), `they go with ${JSON.stringify(first.disconnectReason)}`)
  // UUID.nameUUIDFromBytes of the address, and `server_links` with KnownServerLinks.BUG_REPORT, 0.
  const asked = first.packets.find(x => x.name === 'resource_pack_push'), links = first.packets.find(x => x.name === 'server_links')
  assert(asked && links, 'the configuration has no pack or no links')
  await until(() => /due to resource pack [0-9a-f-]{36} rejection/.test(s.server.log), 2000, 'the log does not say why')
  const p = await s.join(undefined, { packAnswer: 0 })
  await sleep(200); assert(!p.closed, 'who takes the pack is disconnected')
  const w = new Writer(); w.uuid(Buffer.alloc(16, 1)); w.varint(1); p.send('play', 'resource_pack', w)
  await until(() => p.disconnectReason, 3000, 'who refuses it later stays')
  assert(JSON.stringify(p.disconnectReason).includes(refused), `they go with ${JSON.stringify(p.disconnectReason)}`)
  p.disconnectReason = null; first.disconnectReason = null
  return 'refused at once, taken, refused later'
}

export default [
  { name: 'locator_bar', about: 'two players on each other\'s locator bar', run: locator_bar, limit: 90, off: ['waypoint'] },
  { name: 'dialogs', about: '/dialog show and clear', run: dialogs, off: ['show_dialog'] },
  { name: 'required_pack', about: 'a resource pack one must have, and the link for reports', run: required_pack, off: ['disconnect'], props: { 'resource-pack': PACK.replace(/:/g, '\\:'), 'require-resource-pack': 'true', 'bug-report-link': 'https\\://example.org/bugs' } }
]
