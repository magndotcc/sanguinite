// A small black-box Minecraft 26.4.1 client built on Connection.
import crypto from 'crypto'
import { Connection } from './lib/connection.mjs'
import { Writer, Reader, ProtoError, uuidToBytes, bytesToUuid } from './lib/wire.mjs'
import * as P from './lib/packets.mjs'

const I = P.ID

export class Bot {
  constructor (opts = {}) {
    this.host = opts.host || '127.0.0.1'
    this.port = opts.port || 25565
    this.name = opts.name || ('Bot' + Math.random().toString(36).slice(2, 8))
    this.viewDistance = opts.viewDistance ?? 4
    this.signal = opts.signal
    this.record = opts.record !== false
    this.minimal = opts.minimal === true
    this.autoAckLogin = opts.autoAckLogin !== false
    this.autoEncrypt = opts.autoEncrypt === true
    this.conn = new Connection({ host: this.host, port: this.port, localAddress: opts.localAddress, signal: this.signal, connectTimeout: opts.connectTimeout || 5000 })
    this.state = 'handshake'
    this.packets = []
    this.waiters = []
    this.t0 = Date.now()
    this.closed = false
    this.closedByUser = false
    this.connectionError = null
    this.protocolError = null
    this.joined = false
    this.sawPlayLogin = false
    this.acceptedPosition = false
    this.sentPlayerLoaded = false
    this.compressionThreshold = null
    this.profile = null
    this.encryptionRequest = null
    this.loginDisconnect = null
    this.disconnectReason = null
    this.playLogin = null
    this.lastPosition = null
    this.lastRespawn = null
    this.registryData = new Map()
    this.registryOrder = []
    this.tagsData = new Map()
    this.commandsTree = null
    this.knownPacksOffered = null
    this.chunks = []
    this.chunkBatchStarts = 0
    this.chunkBatchFinishes = 0
    this.chunkBatchSizes = []
    this.keepAlives = []
    this.keepAliveReplies = 0
    this.gameMode = null
    this.uuid = null
    this.selfName = this.name
    this.chunkBatchReceivedSent = 0
    this.lastTime = null
    this.lastBlockUpdates = []
    this.playerEntities = new Map() // uuid -> { name, entityId }
    this.entityById = new Map() // entityId -> { uuid, ... }
    this.sentActions = []
    this.sequence = 0
    this.pendingEncryptionKeys = null
    this.started = false
  }

  start () {
    if (this.started) return
    this.started = true
    this._pump().catch(() => {})
  }

  async _pump () {
    let turn = performance.now()
    try {
      while (!this.closed) {
        let pkt
        try {
          pkt = await this.conn.next(60000)
        } catch (e) {
          if (!this.closedByUser) {
            this.connectionError = this.connectionError || e
          }
          break
        }
        this._onPacket(pkt)
        // Packets that are here already come without a pause. After 10 ms of them everybody else gets a turn: timers, and
        // so the client's own ticks, and the other bots of this program. `turn` is when the last one was.
        if (performance.now() - turn > 10) { await new Promise(resolve => setImmediate(resolve)); turn = performance.now() }
      }
    } catch (e) {
      this.connectionError = this.connectionError || e
    } finally {
      if (!this.closed) {
        this.closed = true
        this._failWaiters(this.connectionError || new Error('connection closed'))
      }
    }
  }

  _failWaiters (err) {
    for (const w of this.waiters.splice(0)) { clearTimeout(w.timer); w.reject(err) }
  }

  _notifyWaiters () {
    for (let i = 0; i < this.waiters.length;) {
      const w = this.waiters[i]
      let found = -1
      for (let j = w.from; j < this.packets.length; j++) {
        if (w.predicate(this.packets[j])) { found = j; break }
      }
      if (found !== -1) {
        clearTimeout(w.timer)
        this.waiters.splice(i, 1)
        w.resolve(this.packets[found])
      } else i++
    }
  }

  mark () { return this.packets.length }

  waitFor (predicate, timeout = this.patience ?? 5000, after = 0) {
    for (let j = after; j < this.packets.length; j++) {
      if (predicate(this.packets[j])) return Promise.resolve(this.packets[j])
    }
    if (this.closed) return Promise.reject(this.connectionError || new Error('connection closed'))
    return new Promise((resolve, reject) => {
      const w = { predicate, from: after, resolve, reject, timer: null }
      w.timer = setTimeout(() => {
        const i = this.waiters.indexOf(w)
        if (i !== -1) this.waiters.splice(i, 1)
        reject(new Error('timeout waiting for packet'))
      }, timeout)
      this.waiters.push(w)
    })
  }

  waitForName (state, name, timeout = this.patience ?? 5000, after = 0) {
    return this.waitFor(p => p.state === state && p.name === name, timeout, after)
  }

  async waitJoined (timeout = this.patience ?? 6000) {
    if (this.joined) return
    await this.waitFor(() => this.joined, timeout)
  }

  _decode (state, dir, id, payload) {
    const name = P.packetName(state, dir, id)
    if (!name) return { name: null, decoded: null }
    try {
      let decoded = null
      switch (name) {
        case 'status_response': decoded = null; break
        case 'login_disconnect': decoded = P.decodeLoginDisconnect(payload); break
        case 'disconnect': decoded = P.decodeDisconnect(payload); break
        case 'key':
          if (state === 'login') decoded = P.decodeKey(payload)
          break
        case 'setup_compression': decoded = P.decodeSetupCompression(payload); break
        case 'apply_options': decoded = P.decodeApplyOptions(payload); break
        case 'login_finished': decoded = P.decodeLoginFinished(payload); break
        case 'registry_data': decoded = P.decodeRegistryData(payload); break
        case 'update_tags': decoded = P.decodeUpdateTags(payload); break
        case 'select_known_packs': decoded = P.decodeSelectKnownPacks(payload); break
        case 'keep_alive': decoded = P.decodeKeepAlive(payload); break
        case 'ping': decoded = P.decodePing(payload); break
        case 'pong_response': decoded = state === 'status' ? P.decodePong(payload) : P.decodePong(payload); break
        case 'login': decoded = P.decodeLogin(payload); break
        case 'player_position': decoded = P.decodePlayerPosition(payload); break
        case 'chunk_batch_start': decoded = P.decodeChunkBatchStart(payload); break
        case 'chunk_batch_finished': decoded = P.decodeChunkBatchFinished(payload); break
        case 'set_time': decoded = P.decodeSetTime(payload); break
        case 'block_update': decoded = P.decodeBlockUpdate(payload); break
        case 'section_blocks_update': decoded = P.decodeSectionBlocksUpdate(payload); break
        case 'block_changed_ack': decoded = P.decodeBlockChangedAck(payload); break
        case 'commands': decoded = P.decodeCommands(payload); break
        case 'system_chat': decoded = P.decodeSystemChat(payload); break
        case 'player_chat': decoded = P.decodePlayerChat(payload); break
        case 'disguised_chat': decoded = P.decodeDisguisedChat(payload); break
        case 'player_info_update': decoded = P.decodePlayerInfoUpdate(payload); break
        case 'player_info_remove': decoded = P.decodePlayerInfoRemove(payload); break
        case 'add_entity': decoded = P.decodeAddEntity(payload); break
        case 'remove_entities': decoded = P.decodeRemoveEntities(payload); break
        case 'entity_position_sync': decoded = P.decodeEntityPositionSync(payload); break
        case 'teleport_entity': decoded = P.decodeTeleportEntity(payload); break
        case 'move_entity_pos': decoded = P.decodeMoveEntityPos(payload); break
        case 'move_entity_pos_rot': decoded = P.decodeMoveEntityPos(payload); break
        case 'move_entity_rot': decoded = P.decodeMoveEntityRot(payload); break
        case 'container_set_content': try { decoded = P.decodeContainerSetContent(payload) } catch {} break
        case 'container_set_slot': decoded = P.decodeContainerSetSlot(payload); break
        case 'set_player_inventory': decoded = P.decodeSetPlayerInventory(payload); break
        case 'set_health': decoded = P.decodeSetHealth(payload); break
        case 'game_event': decoded = P.decodeGameEvent(payload); break
        case 'player_abilities': decoded = P.decodePlayerAbilities(payload); break
        case 'change_difficulty': decoded = P.decodeChangeDifficulty(payload); break
        case 'respawn': decoded = P.decodeRespawn(payload); break
        case 'player_combat_kill': decoded = P.decodePlayerCombatKill(payload); break
        case 'set_default_spawn_position': decoded = P.decodeSetDefaultSpawn(payload); break
        case 'set_held_slot': decoded = P.decodeSetHeldSlot(payload); break
        case 'custom_payload': decoded = P.decodeCustomPayload(payload); break
      }
      return { name, decoded }
    } catch (e) {
      return { name, decoded: null, decodeError: e.message }
    }
  }

  _onPacket (pkt) {
    const state = this.state
    let decodedInfo
    if (this.minimal && state === 'configuration' && pkt.id === P.ID.configuration.s2c.registry_data) decodedInfo = { name: 'registry_data', decoded: null }
    else if (this.minimal && state === 'configuration' && pkt.id === P.ID.configuration.s2c.update_tags) decodedInfo = { name: 'update_tags', decoded: null }
    else if (this.minimal && state === 'configuration' && pkt.id === P.ID.configuration.s2c.commands) decodedInfo = { name: 'commands', decoded: null }
    else if (this.minimal && state === 'play' && ![
      P.ID.play.s2c.login, P.ID.play.s2c.player_position, P.ID.play.s2c.keep_alive,
      P.ID.play.s2c.ping, P.ID.play.s2c.pong_response, P.ID.play.s2c.chunk_batch_start,
      P.ID.play.s2c.chunk_batch_finished, P.ID.play.s2c.start_configuration
    ].includes(pkt.id)) decodedInfo = { name: P.packetName(state, 's2c', pkt.id), decoded: null }
    else decodedInfo = this._decode(state, 's2c', pkt.id, pkt.payload)
    const { name, decoded, decodeError } = decodedInfo
    const entry = { state, id: pkt.id, name, payload: this.record ? pkt.payload : null, decoded, decodeError, time: Date.now() - this.t0 }
    if (this.record) this.packets.push(entry)
    else if (name !== 'level_chunk_with_light' && name !== 'update_recipes' && name !== 'update_advancements') this.packets.push(entry)
    if (decodeError && ['keep_alive', 'ping', 'player_position', 'login', 'respawn', 'chunk_batch_start', 'chunk_batch_finished', 'set_time', 'commands'].includes(name)) {
      this.protocolError = new Error(`failed to decode ${state}/${name}: ${decodeError}`)
      if (this.record) entry.protocolError = true
    }
    try {
      this._handle(state, name, decoded, entry, pkt)
    } catch (e) {
      this.protocolError = this.protocolError || e
      this.connectionError = this.connectionError || e
      this.conn.destroy(e)
    }
    if (this.record) this._notifyWaiters()
    else this._notifyWaiters()
  }

  _send (state, name, w) {
    const id = I[state].c2s[name]
    if (id === undefined) throw new Error(`no c2s id for ${state}/${name}`)
    return this.conn.send(id, w === undefined ? new Writer() : w)
  }

  /// What is relative in a teleport counts from where this client is.
  _whereFrom (to) {
    const from = this.lastPosition ?? { x: 0, y: 0, z: 0, yaw: 0, pitch: 0 }
    for (const [bit, k] of [[1, 'x'], [2, 'y'], [4, 'z'], [8, 'yaw'], [16, 'pitch']]) if (to.relatives & bit) to[k] += from[k]
    to.pitch = Math.max(-90, Math.min(90, to.pitch))
    to.relatives = 0
  }

  _handle (state, name, decoded, entry, raw) {
    if (state === 'login') {
      if (name === 'setup_compression') {
        if (!decoded) return
        // 26.4.1 only notes the threshold here: login_finished's options switch it on.
        this.compressionThreshold = decoded.threshold
      } else if (name === 'key') {
        this.encryptionRequest = decoded
        if (!this.autoEncrypt) {
          this.encryptionRequested = true
        } else if (decoded) {
          this._answerEncryption(decoded)
        }
      } else if (name === 'apply_options') {
        this._send('login', 'options_applied')
        if (decoded && (decoded.options & 1) && this.pendingEncryptionKeys) {
          const keys = this.pendingEncryptionKeys
          const ivs = this._ivPair(keys.integrityDigest())
          this.conn.startEncryption(keys.streamAToB, ivs.serverToClient, true)
          this.conn.startEncryption(keys.streamBToA, ivs.clientToServer, false)
        }
      } else if (name === 'login_finished') {
        this.profile = decoded
        if (this.autoAckLogin) {
          this._send('login', 'login_acknowledged')
          if (decoded && (decoded.options & 2) && this.compressionThreshold !== null) this.conn.setCompression(this.compressionThreshold)
          this.state = 'configuration'
          this._send('configuration', 'client_information', P.clientInformation({ viewDistance: this.viewDistance }))
        }
      } else if (name === 'login_disconnect') {
        this.loginDisconnect = decoded
        if (decoded) entry.text = decoded.text
      }
    } else if (state === 'configuration') {
      if (name === 'select_known_packs') {
        this.knownPacksOffered = decoded?.packs || []
        this._send('configuration', 'select_known_packs', P.selectKnownPacks([]))
      } else if (name === 'registry_data') {
        if (decoded) {
          this.registryData.set(decoded.registry, decoded)
          this.registryOrder.push(decoded.registry)
        }
      } else if (name === 'update_tags') {
        if (decoded) {
          for (const r of decoded.registries) {
            const m = new Map()
            for (const t of r.tags) m.set(t.name, t.ids)
            this.tagsData.set(r.registry, m)
          }
        }
      } else if (name === 'commands') {
        if (decoded) this.commandsTree = decoded
      } else if (name === 'keep_alive') {
        if (decoded) this._send('configuration', 'keep_alive', P.keepAlive(decoded.challenge))
      } else if (name === 'ping') {
        if (decoded) this._send('configuration', 'pong', P.pong(decoded.token))
      } else if (name === 'code_of_conduct') {
        this._send('configuration', 'accept_code_of_conduct')
      } else if (name === 'cookie_request') {
        const r = new Reader(raw.payload)
        const key = r.string(32767)
        const w = new Writer(); w.string(key); w.bool(false)
        this._send('configuration', 'cookie_response', w)
      } else if (name === 'resource_pack_push') {
        if (raw.payload.length >= 16) {
          const r = new Reader(raw.payload)
          const uuid = r.uuid()
          const w = new Writer(); w.uuid(uuid); w.varint(this.packAnswer ?? 1) // Declined
          this._send('configuration', 'resource_pack', w)
        }
      } else if (name === 'finish_configuration') {
        this._send('configuration', 'finish_configuration')
        this.state = 'play'
        this._send('play', 'client_information', P.clientInformation({ viewDistance: this.viewDistance }))
      } else if (name === 'disconnect') {
        this.disconnectReason = decoded
      }
    } else if (state === 'play') {
      if (name === 'login') {
        this.playLogin = decoded
        if (decoded) this.gameMode = decoded.spawn.gameType
        this.sawPlayLogin = true
        this._checkJoined()
      } else if (name === 'player_position') {
        if (decoded) {
          this._whereFrom(decoded)
          this.lastPosition = { x: decoded.x, y: decoded.y, z: decoded.z, yaw: decoded.yaw, pitch: decoded.pitch }
          this._send('play', 'accept_teleportation', P.acceptTeleportation(decoded.teleportId, decoded.x, decoded.y, decoded.z, decoded.yaw, decoded.pitch))
          if (!this.sentPlayerLoaded) {
            this.sentPlayerLoaded = true
            this._send('play', 'player_loaded')
          }
          this.acceptedPosition = true
          this._checkJoined()
        }
      } else if (name === 'keep_alive') {
        if (decoded) {
          this.keepAlives.push({ challenge: decoded.challenge.toString(), time: Date.now() - this.t0 })
          this._send('play', 'keep_alive', P.keepAlive(decoded.challenge))
          this.keepAliveReplies++
        }
      } else if (name === 'ping') {
        if (decoded) this._send('play', 'pong', P.pong(decoded.token))
      } else if (name === 'chunk_batch_start') {
        this.chunkBatchStarts++
      } else if (name === 'level_chunk_with_light') {
        if (this.record) this.chunks.push({ payload: raw.payload, time: Date.now() - this.t0 })
      } else if (name === 'chunk_batch_finished') {
        this.chunkBatchFinishes++
        if (decoded) this.chunkBatchSizes.push(decoded.batchSize)
        this._send('play', 'chunk_batch_received', P.chunkBatchReceived(7.0))
        this.chunkBatchReceivedSent++
      } else if (name === 'respawn') {
        this.lastRespawn = decoded
        if (decoded) this.gameMode = decoded.spawn.gameType
      } else if (name === 'set_time') {
        this.lastTime = decoded
      } else if (name === 'block_update') {
        if (decoded) this.lastBlockUpdates.push({ ...decoded, time: Date.now() - this.t0 })
      } else if (name === 'commands') {
        if (decoded) this.commandsTree = decoded
      } else if (name === 'player_info_update') {
        if (decoded) {
          for (const e of decoded.entries) {
            if (e.id === this.uuid && e.gameType !== undefined) this.gameMode = e.gameType
            if (e.name) {
              const prev = this.playerEntities.get(e.id) || {}
              this.playerEntities.set(e.id, { ...prev, ...e })
              if (prev.entityId !== undefined) this.entityById.set(prev.entityId, { ...(this.entityById.get(prev.entityId) || {}), uuid: e.id, name: e.name })
            } else {
              const prev = this.playerEntities.get(e.id)
              if (prev) this.playerEntities.set(e.id, { ...prev, ...e })
            }
          }
        }
      } else if (name === 'player_info_remove') {
        if (decoded) for (const id of decoded.ids) this.playerEntities.delete(id)
      } else if (name === 'add_entity') {
        if (decoded) {
          const pe = this.playerEntities.get(decoded.uuid)
          if (pe) {
            pe.entityId = decoded.entityId
            this.entityById.set(decoded.entityId, { uuid: decoded.uuid, ...decoded })
            // Update recorded entry so waiters can look up player link.
            entry.decoded = decoded
          } else {
            this.entityById.set(decoded.entityId, { uuid: decoded.uuid, ...decoded })
          }
        }
      } else if (name === 'remove_entities') {
        if (decoded) for (const id of decoded.entityIds) this.entityById.delete(id)
      } else if (name === 'disconnect') {
        this.disconnectReason = decoded
      } else if (name === 'start_configuration') {
        this._send('play', 'configuration_acknowledged')
        this.state = 'configuration'
      }
    }
  }

  _checkJoined () {
    if (this.sawPlayLogin && this.acceptedPosition) this.joined = true
  }

  async login () {
    await this.conn.connect()
    this.start()
    this._send('handshake', 'intention', P.handshake(P.PROTOCOL, this.host, this.port, 2))
    this.state = 'login'
    const uuid = crypto.randomBytes(16)
    this.uuid = bytesToUuid(uuid)
    this._send('login', 'hello', P.hello(this.name, uuid))
    if (!this.autoAckLogin) return
    await this.waitFor(() => this.joined || this.loginDisconnect || this.connectionError, this.patience ?? 6000)
    if (this.protocolError) throw this.protocolError
    if (this.loginDisconnect) throw new Error('login disconnected: ' + (this.loginDisconnect.text || JSON.stringify(this.loginDisconnect.reason)))
    if (this.encryptionRequested) throw new Error('server requested encryption (online-mode)')
    if (this.connectionError) throw this.connectionError
    if (!this.joined) throw new Error('join did not complete')
  }

  _ivPair (seed) {
    // avoid importing crypto module twice; local import
    return ivPairLocal(seed)
  }

  _answerEncryption (decoded) {
    // Optional full 26.4 client key exchange (used by selftests).
    const { SessionKeys, newX25519, ivPair } = cryptoModule
    const ck = newX25519()
    const keys = SessionKeys.deriveClient(P.PROTOCOL, decoded.salt, decoded.shouldAuthenticate, ck, this.name, decoded.serverKey, decoded.serverId)
    this.pendingEncryptionKeys = keys
    const w = new Writer()
    w.byteArray(ck.der)
    w.raw(keys.integrityDigest())
    this._send('login', 'key', w)
  }

  send (state, name, w) { return this._send(state, name, w) }

  nextSequence () { return ++this.sequence }

  async moveTo (x, y, z, { yaw = 0, pitch = 0, onGround = true } = {}) {
    this._send('play', 'move_player_pos_rot', P.movePlayerPosRot(x, y, z, yaw, pitch, onGround ? 1 : 0))
    // A client ends every tick with this; vanilla kicks for two positions in one tick.
    this._send('play', 'client_tick_end')
  }

  async chat (text) {
    this._send('play', 'chat', P.chatMessage(text))
  }

  async command (cmd) {
    this._send('play', 'chat_command', P.chatCommand(cmd))
  }

  close () {
    this.closedByUser = true
    this.closed = true
    this.conn.close()
    this._failWaiters(new Error('closed by user'))
  }
}

// Imported separately to keep the top of the file readable.
import { SessionKeys, newX25519, ivPair as ivPairLocal } from './lib/crypto.mjs'
const cryptoModule = { SessionKeys, newX25519, ivPair: ivPairLocal }
