// Packet IDs and codecs for Minecraft 26.4.1 (protocol 779).
// IDs from /tmp/mc-ref-26/generated/reports/packets.json (identical to Calcite ids.calx);
// layouts from Calcite's src/protocol for 26.4.1.
import { Writer, Reader, ProtoError, readNbt, writeNbt, componentText, bytesToUuid, packBlockPos } from './wire.mjs'

export const PROTOCOL = 779
export const VERSION = '26.4.1'

export const ID = {
  handshake: { c2s: { intention: 0 }, s2c: {} },
  status: {
    c2s: { status_request: 0, ping_request: 1 },
    s2c: { status_response: 0, pong_response: 1 }
  },
  login: {
    c2s: { hello: 0, key: 1, custom_query_answer: 2, login_acknowledged: 3, cookie_response: 4, options_applied: 5 },
    s2c: { login_disconnect: 0, key: 1, login_finished: 2, setup_compression: 3, custom_query: 4, cookie_request: 5, apply_options: 6 }
  },
  configuration: {
    c2s: { client_information: 0, cookie_response: 1, custom_payload: 2, finish_configuration: 3, keep_alive: 4, pong: 5, resource_pack: 6, select_known_packs: 7, custom_click_action: 8, accept_code_of_conduct: 9 },
    s2c: { cookie_request: 0, custom_payload: 1, disconnect: 2, finish_configuration: 3, keep_alive: 4, ping: 5, reset_chat: 6, registry_data: 7, resource_pack_pop: 8, resource_pack_push: 9, post_effects: 10, store_cookie: 11, transfer: 12, update_enabled_features: 13, update_tags: 14, select_known_packs: 15, custom_report_details: 16, server_links: 17, clear_dialog: 18, show_dialog: 19, code_of_conduct: 20, commands: 21 }
  },
  play: {
    c2s: { accept_teleportation: 0, attack: 1, block_entity_tag_query: 2, bundle_item_selected: 3, change_difficulty: 4, change_game_mode: 5, chat_ack: 6, chat_command: 7, chat_command_signed: 8, chat: 9, chat_session_update: 10, chunk_batch_received: 11, client_command: 12, client_tick_end: 13, client_information: 14, command_suggestion: 15, configuration_acknowledged: 16, container_button_click: 17, container_click: 18, container_close: 19, container_slot_state_changed: 20, cookie_response: 21, custom_payload: 22, debug_subscription_request: 23, edit_book: 24, entity_tag_query: 25, interact: 26, jigsaw_generate: 27, keep_alive: 28, lock_difficulty: 29, move_player_pos: 30, move_player_pos_rot: 31, move_player_rot: 32, move_player_status_only: 33, move_vehicle: 34, paddle_boat: 35, pick_item_from_block: 36, pick_item_from_entity: 37, ping_request: 38, place_recipe: 39, player_abilities: 40, player_action: 41, player_command: 42, player_input: 43, player_loaded: 44, pong: 45, punch: 46, recipe_book_change_settings: 47, recipe_book_seen_recipe: 48, rename_item: 49, resource_pack: 50, seen_advancements: 51, select_trade: 52, set_beacon: 53, set_carried_item: 54, set_command_block: 55, set_command_minecart: 56, set_creative_mode_slot: 57, set_game_rule: 58, set_jigsaw_block: 59, set_structure_block: 60, set_test_block: 61, sign_update: 62, spectator_action: 63, teleport_to_entity: 64, test_instance_block_action: 65, use_item_on: 66, use_item: 67, custom_click_action: 68 },
    s2c: { bundle_delimiter: 0, add_entity: 1, add_entity_motion: 2, animate: 3, award_stats: 4, block_changed_ack: 5, block_destruction: 6, block_entity_data: 7, block_event: 8, block_update: 9, boss_event: 10, change_difficulty: 11, chunk_batch_finished: 12, chunk_batch_start: 13, chunks_biomes: 14, clear_titles: 15, command_suggestions: 16, commands: 17, container_close: 18, container_set_content: 19, container_set_data: 20, container_set_slot: 21, cookie_request: 22, cooldown: 23, custom_chat_completions: 24, custom_payload: 25, damage_event: 26, debug_block_value: 27, debug_chunk_value: 28, debug_entity_value: 29, debug_event: 30, debug_sample: 31, delete_chat: 32, disconnect: 33, disguised_chat: 34, entity_event: 35, entity_position_sync: 36, explode: 37, add_transient_block: 38, forget_level_chunk: 39, game_event: 40, game_rule_values: 41, game_test_highlight_pos: 42, mount_screen_open: 43, hurt_animation: 44, initialize_border: 45, keep_alive: 46, level_chunk_with_light: 47, level_event: 48, level_particles: 49, light_update: 50, login: 51, low_disk_space_warning: 52, map_item_data: 53, merchant_offers: 54, move_entity_pos: 55, move_entity_pos_rot: 56, move_minecart_along_track: 57, move_entity_rot: 58, move_vehicle: 59, open_book: 60, open_screen: 61, open_sign_editor: 62, ping: 63, pong_response: 64, place_ghost_recipe: 65, player_abilities: 66, player_chat: 67, player_combat_end: 68, player_combat_enter: 69, player_combat_kill: 70, player_info_remove: 71, player_info_update: 72, player_look_at: 73, player_position: 74, player_rotation: 75, recipe_book_add: 76, recipe_book_remove: 77, recipe_book_settings: 78, remove_entities: 79, remove_mob_effect: 80, reset_score: 81, resource_pack_pop: 82, resource_pack_push: 83, post_effects: 84, respawn: 85, rotate_head: 86, section_blocks_update: 87, select_advancements_tab: 88, server_data: 89, set_action_bar_text: 90, set_border_center: 91, set_border_lerp_size: 92, set_border_size: 93, set_border_warning_delay: 94, set_border_warning_distance: 95, set_camera: 96, set_chunk_cache_center: 97, set_chunk_cache_radius: 98, set_cursor_item: 99, set_default_spawn_position: 100, set_display_objective: 101, set_entity_data: 102, set_entity_link: 103, set_entity_motion: 104, set_equipment: 105, set_experience: 106, set_health: 107, set_held_slot: 108, set_objective: 109, set_passengers: 110, set_player_inventory: 111, set_player_team: 112, set_score: 113, set_simulation_distance: 114, set_subtitle_text: 115, set_time: 116, set_title_text: 117, set_titles_animation: 118, sound_entity: 119, sound: 120, start_configuration: 121, stop_sound: 122, store_cookie: 123, swing_animation: 124, system_chat: 125, tab_list: 126, tag_query: 127, take_item_entity: 128, teleport_entity: 129, test_instance_block_status: 130, ticking_state: 131, ticking_step: 132, transfer: 133, update_advancements: 134, update_attributes: 135, update_mob_effect: 136, update_recipes: 137, update_tags: 138, projectile_power: 139, custom_report_details: 140, server_links: 141, waypoint: 142, clear_dialog: 143, show_dialog: 144 }
  }
}

export function packetName (state, dir, id) {
  return NAMES[state]?.[dir]?.get(id) ?? null
}
/// The other way round, by number: asked for every packet that comes.
const NAMES = Object.fromEntries(Object.entries(ID).map(([state, ways]) => [state, Object.fromEntries(Object.entries(ways).map(([way, all]) => [way, new Map(Object.entries(all).map(([name, id]) => [id, name]))]))]))

// ---------- serverbound packet payload builders ----------
export function handshake (protocol, host, port, intent) {
  const w = new Writer()
  w.varint(protocol); w.string(host, 1024); w.u16(port); w.varint(intent)
  return w
}
export function statusRequest () { return new Writer() }
export function pingRequest (time) { const w = new Writer(); w.i64(time); return w }
export function hello (name, uuidBuf) { const w = new Writer(); w.string(name, 16); w.uuid(uuidBuf); return w }
export function emptyPayload () { return new Writer() }
export function clientInformation (opts = {}) {
  const w = new Writer()
  w.string(opts.language || 'en_us', 16)
  w.i8(opts.viewDistance ?? 4)
  w.varint(opts.chatVisibility ?? 0)
  w.bool(opts.chatColors ?? true)
  w.u8(opts.skinParts ?? 0x7f)
  w.varint(opts.mainHand ?? 1)
  w.bool(opts.textFiltering ?? false)
  w.bool(opts.allowsListing ?? true)
  w.varint(opts.particleStatus ?? 0)
  return w
}
export function selectKnownPacks (packs = []) {
  const w = new Writer()
  w.varint(packs.length)
  for (const p of packs) { w.string(p.namespace); w.string(p.id); w.string(p.version) }
  return w
}
export function keepAlive (challenge) { const w = new Writer(); w.i64(challenge); return w }
export function pong (token) { const w = new Writer(); w.i32(token); return w }
export function acceptTeleportation (id, x, y, z, yaw, pitch) {
  const w = new Writer()
  w.varint(id); w.f64(x); w.f64(y); w.f64(z); w.f32(yaw); w.f32(pitch)
  return w
}
export function chunkBatchReceived (desired = 7.0) { const w = new Writer(); w.f32(desired); return w }
export function movePlayerPos (x, y, z, flags = 1) { const w = new Writer(); w.f64(x); w.f64(y); w.f64(z); w.u8(flags); return w }
export function movePlayerPosRot (x, y, z, yaw, pitch, flags = 1) { const w = new Writer(); w.f64(x); w.f64(y); w.f64(z); w.f32(yaw); w.f32(pitch); w.u8(flags); return w }
export function movePlayerRot (yaw, pitch, flags = 1) { const w = new Writer(); w.f32(yaw); w.f32(pitch); w.u8(flags); return w }
export function movePlayerStatusOnly (flags = 1) { const w = new Writer(); w.u8(flags); return w }
export function chatMessage (message, timestamp = BigInt(Date.now()), salt = 0n) {
  const w = new Writer()
  w.string(message, 256)
  w.i64(timestamp)
  w.i64(salt)
  w.bool(false) // no signature
  w.varint(0) // last seen offset
  w.raw(Buffer.alloc(3)) // acknowledged bits
  w.i8(0) // checksum
  return w
}
export function chatCommand (command) { const w = new Writer(); w.string(command, 256); return w }
export function playerAction (action, pos, direction, sequence) {
  const w = new Writer(); w.varint(action); w.i64(packBlockPos(pos.x, pos.y, pos.z)); w.u8(direction); w.varint(sequence); return w
}
export function useItemOn (hand, pos, direction, cx, cy, cz, inside, border, sequence) {
  const w = new Writer()
  w.varint(hand); w.i64(packBlockPos(pos.x, pos.y, pos.z)); w.varint(direction)
  w.f32(cx); w.f32(cy); w.f32(cz); w.bool(inside); w.bool(border); w.varint(sequence)
  return w
}
export function setCarriedItem (slot) { const w = new Writer(); w.i16(slot); return w }
export function encodeStack (itemId, count = 1) {
  const w = new Writer()
  if (count <= 0) { w.varint(0); return w.bytes() }
  w.varint(count); w.varint(itemId); w.varint(0); w.varint(0)
  return w.bytes()
}
export function setCreativeModeSlot (slot, stackBuf) {
  const w = new Writer(); w.i16(slot); w.raw(stackBuf); return w
}
// container_click with nothing changed and an empty cursor.
export function containerClick (containerId, stateId, slot, button, input) {
  const w = new Writer()
  w.varint(containerId); w.varint(stateId); w.i16(slot); w.u8(button); w.varint(input); w.varint(0); w.bool(false)
  return w
}
export function clientCommand (action) { const w = new Writer(); w.varint(action); return w }
export function playerInput (flags) { const w = new Writer(); w.u8(flags); return w }
export function customPayload (channel, data) { const w = new Writer(); w.string(channel); w.raw(data); return w }

// ---------- clientbound decoders ----------
function done (r, what) {
  if (r.left() !== 0) throw new ProtoError(`${what}: ${r.left()} trailing bytes`)
}

export function decodeStatusResponse (payload) {
  const r = new Reader(payload)
  const json = r.string(32767)
  done(r, 'status_response')
  return { json, data: JSON.parse(json) }
}
export function decodePong (payload) {
  const r = new Reader(payload); const time = r.i64(); done(r, 'pong'); return { time }
}
export function decodeDisconnect (payload) {
  const r = new Reader(payload); const reason = readNbt(r); return { reason, text: componentText(reason), raw: payload }
}
export function decodeLoginDisconnect (payload) {
  const r = new Reader(payload); const reasonJson = r.string(262144); done(r, 'login_disconnect')
  let data = null
  try { data = JSON.parse(reasonJson) } catch {}
  return { reasonJson, data, text: componentText(data) || reasonJson }
}
export function decodeKey (payload) {
  const r = new Reader(payload)
  const salt = r.i64()
  const serverId = r.identifier()
  const serverKey = r.byteArray(384)
  const shouldAuthenticate = r.bool()
  done(r, 'login key')
  return { salt, serverId, serverKey, shouldAuthenticate }
}
export function decodeSetupCompression (payload) {
  const r = new Reader(payload); const threshold = r.varint(); done(r, 'setup_compression'); return { threshold }
}
export function decodeApplyOptions (payload) {
  const r = new Reader(payload); const options = r.u8(); done(r, 'apply_options'); return { options }
}
export function decodeLoginFinished (payload) {
  const r = new Reader(payload)
  const id = r.uuid()
  const name = r.string(16)
  const propCount = r.count(16)
  const properties = []
  for (let i = 0; i < propCount; i++) {
    const pname = r.string(64)
    const value = r.string(32767)
    const signature = r.bool() ? r.string(1024) : null
    properties.push({ name: pname, value, signature })
  }
  const sessionId = r.uuid()
  const options = r.left() > 0 ? r.u8() : 0
  done(r, 'login_finished')
  return { id, uuid: bytesToUuid(id), name, properties, sessionId, options }
}
export function decodeRegistryData (payload) {
  const r = new Reader(payload)
  const registry = r.identifier()
  const n = r.count(100000)
  const entries = []
  for (let i = 0; i < n; i++) {
    const id = r.identifier()
    const hasData = r.bool()
    const data = hasData ? readNbt(r) : null
    entries.push({ id, hasData, data })
  }
  done(r, 'registry_data')
  return { registry, entries }
}
export function decodeUpdateTags (payload) {
  const r = new Reader(payload)
  const regCount = r.count(10000)
  const registries = []
  for (let i = 0; i < regCount; i++) {
    const registry = r.identifier()
    const tagCount = r.count(100000)
    const tags = []
    for (let j = 0; j < tagCount; j++) {
      const name = r.identifier()
      const n = r.count(1000000)
      const ids = new Array(n)
      for (let k = 0; k < n; k++) ids[k] = r.varint()
      tags.push({ name, ids })
    }
    registries.push({ registry, tags })
  }
  done(r, 'update_tags')
  return { registries }
}
export function decodeSelectKnownPacks (payload) {
  const r = new Reader(payload)
  const n = r.count(64)
  const packs = []
  for (let i = 0; i < n; i++) packs.push({ namespace: r.string(), id: r.string(), version: r.string() })
  done(r, 'select_known_packs')
  return { packs }
}
export function decodeKeepAlive (payload) {
  const r = new Reader(payload); const challenge = r.i64(); done(r, 'keep_alive'); return { challenge }
}
export function decodePing (payload) {
  const r = new Reader(payload); const token = r.i32(); done(r, 'ping'); return { token }
}
export function decodePlayerPosition (payload) {
  const r = new Reader(payload)
  const teleportId = r.varint()
  const x = r.f64(), y = r.f64(), z = r.f64()
  const dx = r.f64(), dy = r.f64(), dz = r.f64()
  const yaw = r.f32(), pitch = r.f32()
  const relatives = r.i32()
  done(r, 'player_position')
  return { teleportId, x, y, z, dx, dy, dz, yaw, pitch, relatives }
}
export function decodeSpawnInfo (r) {
  const dimensionType = r.varint()
  const dimension = r.identifier()
  const gameType = r.varint()
  const prevRaw = r.varint()
  const previousGameType = prevRaw === 0 ? null : prevRaw - 1
  const isFlat = r.bool()
  let lastDeath = null
  if (r.bool()) {
    const dimensionId = r.identifier()
    const pos = r.instruction()
    lastDeath = { dimension: dimensionId, pos }
  }
  const portalCooldown = r.varint()
  const seaLevel = r.varint()
  return { dimensionType, dimension, gameType, previousGameType, isFlat, lastDeath, portalCooldown, seaLevel }
}
export function decodeLogin (payload) {
  const r = new Reader(payload)
  const playerId = r.i32()
  const hardcore = r.bool()
  const levelCount = r.count(1000)
  const levels = []
  for (let i = 0; i < levelCount; i++) levels.push(r.identifier())
  const maxPlayers = r.varint()
  const chunkRadius = r.varint()
  const simulationDistance = r.varint()
  const reducedDebug = r.bool()
  const showDeathScreen = r.bool()
  const limitedCrafting = r.bool()
  const spawn = decodeSpawnInfo(r)
  const onlineMode = r.bool()
  const enforcesSecureChat = r.bool()
  done(r, 'login play')
  return { playerId, hardcore, levels, maxPlayers, chunkRadius, simulationDistance, reducedDebug, showDeathScreen, limitedCrafting, spawn, onlineMode, enforcesSecureChat }
}
export function decodeRespawn (payload) {
  const r = new Reader(payload)
  const spawn = decodeSpawnInfo(r)
  const dataToKeep = r.u8()
  done(r, 'respawn')
  return { spawn, dataToKeep }
}
export function decodeSetTime (payload) {
  const r = new Reader(payload)
  const gameTime = r.i64()
  const n = r.count(1000)
  const clocks = []
  for (let i = 0; i < n; i++) clocks.push({ clock: r.varint(), totalTicks: r.varlong(), partialTick: r.f32(), rate: r.f32() })
  done(r, 'set_time')
  return { gameTime, clocks }
}
export function decodeBlockUpdate (payload) {
  const r = new Reader(payload)
  const pos = r.instruction()
  const state = r.varint()
  done(r, 'block_update')
  return { pos, state }
}
export function decodeSectionBlocksUpdate (payload) {
  const r = new Reader(payload)
  const section = r.i64()
  const n = r.count(100000)
  const blocks = []
  for (let i = 0; i < n; i++) blocks.push(r.varlong())
  done(r, 'section_blocks_update')
  return { section, blocks }
}
export function decodeBlockChangedAck (payload) {
  const r = new Reader(payload); const sequence = r.varint(); done(r, 'block_changed_ack'); return { sequence }
}
export function decodeChunkBatchFinished (payload) {
  const r = new Reader(payload); const batchSize = r.varint(); done(r, 'chunk_batch_finished'); return { batchSize }
}
export function decodeChunkBatchStart (payload) {
  const r = new Reader(payload); done(r, 'chunk_batch_start'); return {}
}
export function decodeSystemChat (payload) {
  const r = new Reader(payload)
  const content = readNbt(r)
  const overlay = r.bool()
  done(r, 'system_chat')
  return { content, text: componentText(content), overlay }
}
export function decodeChatTypeBound (r) {
  const holder = r.varint()
  if (holder === 0) throw new ProtoError('inline chat type not supported')
  const name = readNbt(r)
  const targetName = r.bool() ? readNbt(r) : null
  return { chatType: holder - 1, name, targetName }
}
export function decodePlayerChat (payload) {
  const r = new Reader(payload)
  const globalIndex = r.varint()
  const sender = bytesToUuid(r.uuid())
  const index = r.varint()
  let signature = null
  if (r.bool()) { r.need(256); signature = r.buf.subarray(r.pos, r.pos + 256); r.pos += 256 }
  const content = r.string(256)
  const timestamp = r.i64()
  const salt = r.i64()
  const seenN = r.count(20)
  const seen = []
  for (let i = 0; i < seenN; i++) {
    const id = r.varint() - 1
    if (id >= 0) { seen.push({ id }); continue }
    r.need(256); seen.push({ id, full: Buffer.from(r.buf.subarray(r.pos, r.pos + 256)) }); r.pos += 256
  }
  const unsignedContent = r.bool() ? readNbt(r) : null
  const filterKind = r.varint()
  if (filterKind === 2) r.byteArray()
  const chatType = decodeChatTypeBound(r)
  done(r, 'player_chat')
  return { globalIndex, sender, index, signature: signature && Buffer.from(signature), timestamp, salt, seen, content, unsignedContent, text: unsignedContent ? componentText(unsignedContent) : content, chatType }
}
export function decodeDisguisedChat (payload) {
  const r = new Reader(payload)
  const message = readNbt(r)
  const chatType = decodeChatTypeBound(r)
  done(r, 'disguised_chat')
  return { message, text: componentText(message), chatType }
}
export function decodePlayerInfoUpdate (payload) {
  const r = new Reader(payload)
  const actions = r.u8()
  const n = r.count(1000)
  const entries = []
  for (let i = 0; i < n; i++) {
    const id = bytesToUuid(r.uuid())
    const e = { id }
    if (actions & 1) {
      e.name = r.string(16)
      const pc = r.count(16)
      e.properties = []
      for (let j = 0; j < pc; j++) {
        const name = r.string(64); const value = r.string(32767); const sig = r.bool() ? r.string(1024) : null
        e.properties.push({ name, value, signature: sig })
      }
    }
    if (actions & 2) {
      if (r.bool()) {
        r.uuid(); r.i64(); r.byteArray(512); r.byteArray(4096)
        e.chatSession = true
      } else e.chatSession = false
    }
    if (actions & 4) e.gameType = r.varint()
    if (actions & 8) e.listed = r.bool()
    if (actions & 16) e.latency = r.varint()
    if (actions & 32) e.displayName = r.bool() ? readNbt(r) : null
    if (actions & 64) e.listOrder = r.varint()
    if (actions & 128) e.showHat = r.bool()
    entries.push(e)
  }
  done(r, 'player_info_update')
  return { actions, entries }
}
export function decodePlayerInfoRemove (payload) {
  const r = new Reader(payload)
  const n = r.count(1000)
  const ids = []
  for (let i = 0; i < n; i++) ids.push(bytesToUuid(r.uuid()))
  done(r, 'player_info_remove')
  return { ids }
}
export function decodeRemoveEntities (payload) {
  const r = new Reader(payload)
  const n = r.count(100000)
  const ids = new Array(n)
  for (let i = 0; i < n; i++) ids[i] = r.varint()
  done(r, 'remove_entities')
  return { entityIds: ids }
}
function readLpVec3 (r) {
  const first = r.u8()
  if (first === 0) return [0, 0, 0]
  const second = r.u8()
  const high = r.i32()
  let scale = first & 3
  if (first & 4) scale |= r.varint() << 2
  const buffer = (BigInt(high >>> 0) << 16n) | (BigInt(second) << 8n) | BigInt(first)
  const axis = (v) => Math.min(v & 32767, 32766) * 2 / 32766 - 1
  const s = scale
  return [axis(Number(buffer >> 3n)) * s, axis(Number(buffer >> 18n)) * s, axis(Number(buffer >> 33n)) * s]
}
export function decodeAddEntity (payload) {
  const r = new Reader(payload)
  const entityId = r.varint()
  const uuid = bytesToUuid(r.uuid())
  const typeId = r.varint()
  const x = r.f64(), y = r.f64(), z = r.f64()
  const motion = readLpVec3(r)
  const pitch = r.i8(), yaw = r.i8(), headYaw = r.i8()
  const data = r.varint()
  done(r, 'add_entity')
  return { entityId, uuid, typeId, x, y, z, motion, pitch, yaw, headYaw, data }
}
export function decodeEntityPositionSync (payload) {
  const r = new Reader(payload)
  const entityId = r.varint()
  const kind = r.varint()
  if (kind !== 0) return { entityId, kind, raw: r.rest() }
  const x = r.f64(), y = r.f64(), z = r.f64()
  const yaw = r.f32(), pitch = r.f32(), headYaw = r.f32()
  const onGround = r.bool()
  done(r, 'entity_position_sync')
  return { entityId, kind, x, y, z, yaw, pitch, headYaw, onGround }
}
export function decodeTeleportEntity (payload) {
  const r = new Reader(payload)
  const entityId = r.varint()
  const x = r.f64(), y = r.f64(), z = r.f64()
  const dx = r.f64(), dy = r.f64(), dz = r.f64()
  const yaw = r.f32(), pitch = r.f32()
  const relatives = r.i32()
  const onGround = r.bool()
  done(r, 'teleport_entity')
  return { entityId, x, y, z, yaw, pitch, onGround }
}
export function decodeMoveEntityPos (payload) {
  const r = new Reader(payload)
  const entityId = r.varint()
  return { entityId }
}
export function decodeMoveEntityRot (payload) {
  const r = new Reader(payload); return { entityId: r.varint() }
}
// container_set_content; stacks with component patches are not understood.
export function decodeContainerSetContent (payload) {
  const r = new Reader(payload)
  const containerId = r.varint(), stateId = r.varint()
  const stack = () => {
    const count = r.varint()
    if (count <= 0) return { count: 0, item: 0, added: 0, removed: 0 }
    const s = { count, item: r.varint(), added: r.varint(), removed: r.varint() }
    if (s.added || s.removed) throw new Error('a stack with component patches')
    return s
  }
  const slots = []
  for (let n = r.count(256); n > 0; n--) slots.push(stack())
  const carried = stack()
  done(r, 'container_set_content')
  return { containerId, stateId, slots, carried }
}
export function decodeContainerSetSlot (payload) {
  const r = new Reader(payload)
  const containerId = r.varint()
  const stateId = r.varint()
  const slot = r.i16()
  const stack = { count: r.varint() }
  if (stack.count > 0) {
    stack.item = r.varint()
    stack.added = r.varint()
    stack.removed = r.varint()
  } else stack.item = 0
  return { containerId, stateId, slot, stack }
}
export function decodeSetPlayerInventory (payload) {
  const r = new Reader(payload)
  const slot = r.varint()
  const stack = { count: r.varint() }
  if (stack.count > 0) { stack.item = r.varint(); stack.added = r.varint(); stack.removed = r.varint() } else stack.item = 0
  return { slot, stack }
}
export function decodeSetHealth (payload) {
  const r = new Reader(payload)
  const health = r.f32(); const food = r.varint(); const saturation = r.f32()
  done(r, 'set_health')
  return { health, food, saturation }
}
export function decodeGameEvent (payload) {
  const r = new Reader(payload); const event = r.u8(); const param = r.f32(); done(r, 'game_event'); return { event, param }
}
export function decodePlayerAbilities (payload) {
  const r = new Reader(payload); const flags = r.u8(); const flying = r.f32(); const walking = r.f32(); done(r, 'player_abilities'); return { flags, flying, walking }
}
export function decodeChangeDifficulty (payload) {
  const r = new Reader(payload); const difficulty = r.u8(); const locked = r.bool(); done(r, 'change_difficulty'); return { difficulty, locked }
}
export function decodePlayerCombatKill (payload) {
  const r = new Reader(payload); const playerId = r.varint(); const message = readNbt(r); return { playerId, message, text: componentText(message) }
}
export function decodeSetDefaultSpawn (payload) {
  const r = new Reader(payload)
  const dimension = r.identifier(); const pos = r.instruction(); const yaw = r.f32(); const pitch = r.f32()
  return { dimension, pos, yaw, pitch }
}
export function decodeSetHeldSlot (payload) {
  const r = new Reader(payload); const slot = r.varint(); done(r, 'set_held_slot'); return { slot }
}
export function decodeCustomPayload (payload) {
  const r = new Reader(payload); const channel = r.identifier(); const data = r.rest(); return { channel, data }
}

// ---------- commands tree ----------
function readArgumentProperties (r, parser) {
  if ([11, 15, 24, 29, 58].includes(parser)) {
    const size = (parser === 11 || parser === 29) ? 8 : 4
    const flags = r.u8()
    if (flags & 1) r.need(size), (r.pos += size)
    if (flags & 2) r.need(size), (r.pos += size)
    return
  }
  if ([12, 48, 60, 61].includes(parser)) { r.u8(); return }
  if ([7, 8, 30, 31, 32, 50].includes(parser)) { r.varint(); return }
  if (parser === 41) {
    r.string(32767)
    if (r.bool()) readNbt(r)
    return
  }
  if ([43, 45, 46].includes(parser)) { r.string(32767); return }
}
export function decodeCommands (payload) {
  const r = new Reader(payload)
  const count = r.count(1000000)
  if (count === 0) throw new ProtoError('commands tree is empty')
  const nodes = []
  for (let i = 0; i < count; i++) {
    const flags = r.u8()
    const kindBits = flags & 3
    if (kindBits === 3) throw new ProtoError(`command node ${i}: unknown kind 3`)
    const childCount = r.count(Math.min(r.left(), count))
    const children = []
    for (let j = 0; j < childCount; j++) children.push(r.varint())
    const redirect = (flags & 8) ? r.varint() : null
    let kind, literal, argument
    if (kindBits === 0) kind = 'root'
    else if (kindBits === 1) { kind = 'literal'; literal = r.string(32767) }
    else {
      kind = 'argument'
      const name = r.string(32767)
      const parser = r.varint()
      readArgumentProperties(r, parser)
      let suggestions = null
      if (flags & 16) {
        const sk = r.varint()
        const lits = []
        if (sk === 4) { const n = r.count(1000000); for (let k = 0; k < n; k++) lits.push(r.string(32767)) }
        suggestions = { kind: sk, literals: lits }
      }
      argument = { name, parser, suggestions }
    }
    nodes.push({ flags, kind, literal, argument, executable: (flags & 4) !== 0, restricted: (flags & 32) !== 0, children, redirect })
  }
  const root = r.varint()
  done(r, 'commands')
  return { nodes, root }
}

// Validate a decoded command tree structurally.
export function validateCommandTree (tree) {
  const { nodes, root } = tree
  if (!nodes.length) throw new Error('empty command tree')
  if (root < 0 || root >= nodes.length) throw new Error(`root index ${root} out of range ${nodes.length}`)
  if (nodes[root].kind !== 'root') throw new Error(`root node ${root} is ${nodes[root].kind}, not root`)
  let literalRoots = 0
  for (let i = 0; i < nodes.length; i++) {
    const n = nodes[i]
    if (n.kind === 'root' && i !== root) throw new Error(`extra root node at ${i}`)
    if (n.kind === 'literal' && n.literal.length === 0) throw new Error(`node ${i} has empty literal`)
    for (const c of n.children) if (c < 0 || c >= nodes.length) throw new Error(`node ${i} child ${c} out of range`)
    if (n.redirect !== null && (n.redirect < 0 || n.redirect >= nodes.length)) throw new Error(`node ${i} redirect out of range`)
  }
  for (const c of nodes[root].children) {
    if (nodes[c].kind === 'literal') literalRoots++
  }
  if (literalRoots === 0) throw new Error('root has no literal commands')
  return { nodeCount: nodes.length, rootLiterals: nodes[root].children.filter(c => nodes[c].kind === 'literal').length }
}

// Validate stack encoding used by creative/clientbound tests.
export function validateEmptyStack (stack) {
  if (stack.count === 0) return 'empty'
  if ((stack.added || 0) !== 0 || (stack.removed || 0) !== 0) throw new ProtoError('unexpected item components in stack')
  return 'item'
}

export { readNbt, writeNbt, componentText, packBlockPos }
