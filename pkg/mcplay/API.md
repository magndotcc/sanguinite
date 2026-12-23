# mcplay public API

Generated from the `pub` items in `pkg/mcplay`. Every item is in namespace `mcplay`.

## `ids.blood`

```blood
pub const CLIENTBOUND_PLAY_PACKET_COUNT: u64 = 145
pub const ID_BUNDLE_DELIMITER: i32 = 0
pub const ID_ADD_ENTITY: i32 = 1
pub const ID_ADD_ENTITY_MOTION: i32 = 2
pub const ID_ANIMATE: i32 = 3
pub const ID_AWARD_STATS: i32 = 4
pub const ID_BLOCK_CHANGED_ACK: i32 = 5
pub const ID_BLOCK_DESTRUCTION: i32 = 6
pub const ID_BLOCK_ENTITY_DATA: i32 = 7
pub const ID_BLOCK_EVENT: i32 = 8
pub const ID_BLOCK_UPDATE: i32 = 9
pub const ID_BOSS_EVENT: i32 = 10
pub const ID_CHANGE_DIFFICULTY: i32 = 11
pub const ID_CHUNK_BATCH_FINISHED: i32 = 12
pub const ID_CHUNK_BATCH_START: i32 = 13
pub const ID_CHUNKS_BIOMES: i32 = 14
pub const ID_CLEAR_TITLES: i32 = 15
pub const ID_COMMAND_SUGGESTIONS: i32 = 16
pub const ID_COMMANDS: i32 = 17
pub const ID_CONTAINER_CLOSE: i32 = 18
pub const ID_CONTAINER_SET_CONTENT: i32 = 19
pub const ID_CONTAINER_SET_DATA: i32 = 20
pub const ID_CONTAINER_SET_SLOT: i32 = 21
pub const ID_COOKIE_REQUEST: i32 = 22
pub const ID_COOLDOWN: i32 = 23
pub const ID_CUSTOM_CHAT_COMPLETIONS: i32 = 24
pub const ID_CUSTOM_PAYLOAD: i32 = 25
pub const ID_DAMAGE_EVENT: i32 = 26
pub const ID_DEBUG_BLOCK_VALUE: i32 = 27
pub const ID_DEBUG_CHUNK_VALUE: i32 = 28
pub const ID_DEBUG_ENTITY_VALUE: i32 = 29
pub const ID_DEBUG_EVENT: i32 = 30
pub const ID_DEBUG_SAMPLE: i32 = 31
pub const ID_DELETE_CHAT: i32 = 32
pub const ID_DISCONNECT: i32 = 33
pub const ID_DISGUISED_CHAT: i32 = 34
pub const ID_ENTITY_EVENT: i32 = 35
pub const ID_ENTITY_POSITION_SYNC: i32 = 36
pub const ID_EXPLODE: i32 = 37
pub const ID_ADD_TRANSIENT_BLOCK: i32 = 38
pub const ID_FORGET_LEVEL_CHUNK: i32 = 39
pub const ID_GAME_EVENT: i32 = 40
pub const ID_GAME_RULE_VALUES: i32 = 41
pub const ID_GAME_TEST_HIGHLIGHT_POS: i32 = 42
pub const ID_MOUNT_SCREEN_OPEN: i32 = 43
pub const ID_HURT_ANIMATION: i32 = 44
pub const ID_INITIALIZE_BORDER: i32 = 45
pub const ID_KEEP_ALIVE: i32 = 46
pub const ID_LEVEL_CHUNK_WITH_LIGHT: i32 = 47
pub const ID_LEVEL_EVENT: i32 = 48
pub const ID_LEVEL_PARTICLES: i32 = 49
pub const ID_LIGHT_UPDATE: i32 = 50
pub const ID_LOGIN: i32 = 51
pub const ID_LOW_DISK_SPACE_WARNING: i32 = 52
pub const ID_MAP_ITEM_DATA: i32 = 53
pub const ID_MERCHANT_OFFERS: i32 = 54
pub const ID_MOVE_ENTITY_POS: i32 = 55
pub const ID_MOVE_ENTITY_POS_ROT: i32 = 56
pub const ID_MOVE_MINECART_ALONG_TRACK: i32 = 57
pub const ID_MOVE_ENTITY_ROT: i32 = 58
pub const ID_MOVE_VEHICLE: i32 = 59
pub const ID_OPEN_BOOK: i32 = 60
pub const ID_OPEN_SCREEN: i32 = 61
pub const ID_OPEN_SIGN_EDITOR: i32 = 62
pub const ID_PING: i32 = 63
pub const ID_PONG_RESPONSE: i32 = 64
pub const ID_PLACE_GHOST_RECIPE: i32 = 65
pub const ID_PLAYER_ABILITIES: i32 = 66
pub const ID_PLAYER_CHAT: i32 = 67
pub const ID_PLAYER_COMBAT_END: i32 = 68
pub const ID_PLAYER_COMBAT_ENTER: i32 = 69
pub const ID_PLAYER_COMBAT_KILL: i32 = 70
pub const ID_PLAYER_INFO_REMOVE: i32 = 71
pub const ID_PLAYER_INFO_UPDATE: i32 = 72
pub const ID_PLAYER_LOOK_AT: i32 = 73
pub const ID_PLAYER_POSITION: i32 = 74
pub const ID_PLAYER_ROTATION: i32 = 75
pub const ID_RECIPE_BOOK_ADD: i32 = 76
pub const ID_RECIPE_BOOK_REMOVE: i32 = 77
pub const ID_RECIPE_BOOK_SETTINGS: i32 = 78
pub const ID_REMOVE_ENTITIES: i32 = 79
pub const ID_REMOVE_MOB_EFFECT: i32 = 80
pub const ID_RESET_SCORE: i32 = 81
pub const ID_RESOURCE_PACK_POP: i32 = 82
pub const ID_RESOURCE_PACK_PUSH: i32 = 83
pub const ID_POST_EFFECTS: i32 = 84
pub const ID_RESPAWN: i32 = 85
pub const ID_ROTATE_HEAD: i32 = 86
pub const ID_SECTION_BLOCKS_UPDATE: i32 = 87
pub const ID_SELECT_ADVANCEMENTS_TAB: i32 = 88
pub const ID_SERVER_DATA: i32 = 89
pub const ID_SET_ACTION_BAR_TEXT: i32 = 90
pub const ID_SET_BORDER_CENTER: i32 = 91
pub const ID_SET_BORDER_LERP_SIZE: i32 = 92
pub const ID_SET_BORDER_SIZE: i32 = 93
pub const ID_SET_BORDER_WARNING_DELAY: i32 = 94
pub const ID_SET_BORDER_WARNING_DISTANCE: i32 = 95
pub const ID_SET_CAMERA: i32 = 96
pub const ID_SET_CHUNK_CACHE_CENTER: i32 = 97
pub const ID_SET_CHUNK_CACHE_RADIUS: i32 = 98
pub const ID_SET_CURSOR_ITEM: i32 = 99
pub const ID_SET_DEFAULT_SPAWN_POSITION: i32 = 100
pub const ID_SET_DISPLAY_OBJECTIVE: i32 = 101
pub const ID_SET_ENTITY_DATA: i32 = 102
pub const ID_SET_ENTITY_LINK: i32 = 103
pub const ID_SET_ENTITY_MOTION: i32 = 104
pub const ID_SET_EQUIPMENT: i32 = 105
pub const ID_SET_EXPERIENCE: i32 = 106
pub const ID_SET_HEALTH: i32 = 107
pub const ID_SET_HELD_SLOT: i32 = 108
pub const ID_SET_OBJECTIVE: i32 = 109
pub const ID_SET_PASSENGERS: i32 = 110
pub const ID_SET_PLAYER_INVENTORY: i32 = 111
pub const ID_SET_PLAYER_TEAM: i32 = 112
pub const ID_SET_SCORE: i32 = 113
pub const ID_SET_SIMULATION_DISTANCE: i32 = 114
pub const ID_SET_SUBTITLE_TEXT: i32 = 115
pub const ID_SET_TIME: i32 = 116
pub const ID_SET_TITLE_TEXT: i32 = 117
pub const ID_SET_TITLES_ANIMATION: i32 = 118
pub const ID_SOUND_ENTITY: i32 = 119
pub const ID_SOUND: i32 = 120
pub const ID_START_CONFIGURATION: i32 = 121
pub const ID_STOP_SOUND: i32 = 122
pub const ID_STORE_COOKIE: i32 = 123
pub const ID_SWING_ANIMATION: i32 = 124
pub const ID_SYSTEM_CHAT: i32 = 125
pub const ID_TAB_LIST: i32 = 126
pub const ID_TAG_QUERY: i32 = 127
pub const ID_TAKE_ITEM_ENTITY: i32 = 128
pub const ID_TELEPORT_ENTITY: i32 = 129
pub const ID_TEST_INSTANCE_BLOCK_STATUS: i32 = 130
pub const ID_TICKING_STATE: i32 = 131
pub const ID_TICKING_STEP: i32 = 132
pub const ID_TRANSFER: i32 = 133
pub const ID_UPDATE_ADVANCEMENTS: i32 = 134
pub const ID_UPDATE_ATTRIBUTES: i32 = 135
pub const ID_UPDATE_MOB_EFFECT: i32 = 136
pub const ID_UPDATE_RECIPES: i32 = 137
pub const ID_UPDATE_TAGS: i32 = 138
pub const ID_PROJECTILE_POWER: i32 = 139
pub const ID_CUSTOM_REPORT_DETAILS: i32 = 140
pub const ID_SERVER_LINKS: i32 = 141
pub const ID_WAYPOINT: i32 = 142
pub const ID_CLEAR_DIALOG: i32 = 143
pub const ID_SHOW_DIALOG: i32 = 144
```

## `particle_ids.blood`

```blood
pub const PARTICLE_TYPE_COUNT: u64 = 128
pub const PARTICLE_ANGRY_VILLAGER: i32 = 0
pub const PARTICLE_BLOCK: i32 = 1
pub const PARTICLE_BLOCK_MARKER: i32 = 2
pub const PARTICLE_BUBBLE: i32 = 3
pub const PARTICLE_SULFUR_BUBBLES: i32 = 4
pub const PARTICLE_NOXIOUS_GAS: i32 = 5
pub const PARTICLE_NOXIOUS_GAS_CLOUD: i32 = 6
pub const PARTICLE_GEYSER: i32 = 7
pub const PARTICLE_GEYSER_BASE: i32 = 8
pub const PARTICLE_GEYSER_POOF: i32 = 9
pub const PARTICLE_GEYSER_PLUME: i32 = 10
pub const PARTICLE_CLOUD: i32 = 11
pub const PARTICLE_COPPER_FIRE_FLAME: i32 = 12
pub const PARTICLE_CRIT: i32 = 13
pub const PARTICLE_DAMAGE_INDICATOR: i32 = 14
pub const PARTICLE_DRAGON_BREATH: i32 = 15
pub const PARTICLE_DRIPPING_LAVA: i32 = 16
pub const PARTICLE_FALLING_LAVA: i32 = 17
pub const PARTICLE_LANDING_LAVA: i32 = 18
pub const PARTICLE_DRIPPING_WATER: i32 = 19
pub const PARTICLE_FALLING_WATER: i32 = 20
pub const PARTICLE_DUST: i32 = 21
pub const PARTICLE_DUST_COLOR_TRANSITION: i32 = 22
pub const PARTICLE_EFFECT: i32 = 23
pub const PARTICLE_ELDER_GUARDIAN: i32 = 24
pub const PARTICLE_ENCHANTED_HIT: i32 = 25
pub const PARTICLE_ENCHANT: i32 = 26
pub const PARTICLE_END_ROD: i32 = 27
pub const PARTICLE_ENTITY_EFFECT: i32 = 28
pub const PARTICLE_EXPLOSION_EMITTER: i32 = 29
pub const PARTICLE_EXPLOSION: i32 = 30
pub const PARTICLE_FREEZING: i32 = 31
pub const PARTICLE_GUST: i32 = 32
pub const PARTICLE_SMALL_GUST: i32 = 33
pub const PARTICLE_GUST_EMITTER_LARGE: i32 = 34
pub const PARTICLE_GUST_EMITTER_SMALL: i32 = 35
pub const PARTICLE_SONIC_BOOM: i32 = 36
pub const PARTICLE_FALLING_DUST: i32 = 37
pub const PARTICLE_FIREWORK: i32 = 38
pub const PARTICLE_FISHING: i32 = 39
pub const PARTICLE_FLAME: i32 = 40
pub const PARTICLE_INFESTED: i32 = 41
pub const PARTICLE_CHERRY_LEAVES: i32 = 42
pub const PARTICLE_PALE_OAK_LEAVES: i32 = 43
pub const PARTICLE_RED_POPLAR_LEAVES: i32 = 44
pub const PARTICLE_ORANGE_POPLAR_LEAVES: i32 = 45
pub const PARTICLE_YELLOW_POPLAR_LEAVES: i32 = 46
pub const PARTICLE_TINTED_LEAVES: i32 = 47
pub const PARTICLE_SCULK_SOUL: i32 = 48
pub const PARTICLE_SCULK_CHARGE: i32 = 49
pub const PARTICLE_SCULK_CHARGE_POP: i32 = 50
pub const PARTICLE_SOUL_FIRE_FLAME: i32 = 51
pub const PARTICLE_SOUL: i32 = 52
pub const PARTICLE_FLASH: i32 = 53
pub const PARTICLE_HAPPY_VILLAGER: i32 = 54
pub const PARTICLE_COMPOSTER: i32 = 55
pub const PARTICLE_HEART: i32 = 56
pub const PARTICLE_INSTANT_EFFECT: i32 = 57
pub const PARTICLE_ITEM: i32 = 58
pub const PARTICLE_VIBRATION: i32 = 59
pub const PARTICLE_TRAIL: i32 = 60
pub const PARTICLE_PAUSE_MOB_GROWTH: i32 = 61
pub const PARTICLE_RESET_MOB_GROWTH: i32 = 62
pub const PARTICLE_ITEM_SLIME: i32 = 63
pub const PARTICLE_ITEM_COBWEB: i32 = 64
pub const PARTICLE_LARGE_SMOKE: i32 = 65
pub const PARTICLE_LAVA: i32 = 66
pub const PARTICLE_MYCELIUM: i32 = 67
pub const PARTICLE_NOTE: i32 = 68
pub const PARTICLE_POOF: i32 = 69
pub const PARTICLE_PORTAL: i32 = 70
pub const PARTICLE_RAIN: i32 = 71
pub const PARTICLE_SMOKE: i32 = 72
pub const PARTICLE_WHITE_SMOKE: i32 = 73
pub const PARTICLE_SNEEZE: i32 = 74
pub const PARTICLE_SPIT: i32 = 75
pub const PARTICLE_SQUID_INK: i32 = 76
pub const PARTICLE_SWEEP_ATTACK: i32 = 77
pub const PARTICLE_TOTEM_OF_UNDYING: i32 = 78
pub const PARTICLE_UNDERWATER: i32 = 79
pub const PARTICLE_SPLASH: i32 = 80
pub const PARTICLE_WITCH: i32 = 81
pub const PARTICLE_BUBBLE_POP: i32 = 82
pub const PARTICLE_CURRENT_DOWN: i32 = 83
pub const PARTICLE_BUBBLE_COLUMN_UP: i32 = 84
pub const PARTICLE_NAUTILUS: i32 = 85
pub const PARTICLE_DOLPHIN: i32 = 86
pub const PARTICLE_CAMPFIRE_COSY_SMOKE: i32 = 87
pub const PARTICLE_CAMPFIRE_SIGNAL_SMOKE: i32 = 88
pub const PARTICLE_DRIPPING_HONEY: i32 = 89
pub const PARTICLE_FALLING_HONEY: i32 = 90
pub const PARTICLE_LANDING_HONEY: i32 = 91
pub const PARTICLE_FALLING_NECTAR: i32 = 92
pub const PARTICLE_FALLING_SPORE_BLOSSOM: i32 = 93
pub const PARTICLE_ASH: i32 = 94
pub const PARTICLE_CRIMSON_SPORE: i32 = 95
pub const PARTICLE_WARPED_SPORE: i32 = 96
pub const PARTICLE_SPORE_BLOSSOM_AIR: i32 = 97
pub const PARTICLE_DRIPPING_OBSIDIAN_TEAR: i32 = 98
pub const PARTICLE_FALLING_OBSIDIAN_TEAR: i32 = 99
pub const PARTICLE_LANDING_OBSIDIAN_TEAR: i32 = 100
pub const PARTICLE_REVERSE_PORTAL: i32 = 101
pub const PARTICLE_WHITE_ASH: i32 = 102
pub const PARTICLE_SMALL_FLAME: i32 = 103
pub const PARTICLE_SNOWFLAKE: i32 = 104
pub const PARTICLE_DRIPPING_DRIPSTONE_LAVA: i32 = 105
pub const PARTICLE_FALLING_DRIPSTONE_LAVA: i32 = 106
pub const PARTICLE_DRIPPING_DRIPSTONE_WATER: i32 = 107
pub const PARTICLE_FALLING_DRIPSTONE_WATER: i32 = 108
pub const PARTICLE_GLOW_SQUID_INK: i32 = 109
pub const PARTICLE_GLOW: i32 = 110
pub const PARTICLE_WAX_ON: i32 = 111
pub const PARTICLE_WAX_OFF: i32 = 112
pub const PARTICLE_ELECTRIC_SPARK: i32 = 113
pub const PARTICLE_SCRAPE: i32 = 114
pub const PARTICLE_SHRIEK: i32 = 115
pub const PARTICLE_EGG_CRACK: i32 = 116
pub const PARTICLE_DUST_PLUME: i32 = 117
pub const PARTICLE_TRIAL_SPAWNER_DETECTION: i32 = 118
pub const PARTICLE_TRIAL_SPAWNER_DETECTION_OMINOUS: i32 = 119
pub const PARTICLE_VAULT_CONNECTION: i32 = 120
pub const PARTICLE_DUST_PILLAR: i32 = 121
pub const PARTICLE_OMINOUS_SPAWNING: i32 = 122
pub const PARTICLE_RAID_OMEN: i32 = 123
pub const PARTICLE_TRIAL_OMEN: i32 = 124
pub const PARTICLE_BLOCK_CRUMBLE: i32 = 125
pub const PARTICLE_FIREFLY: i32 = 126
pub const PARTICLE_SULFUR_CUBE_GOO: i32 = 127
```

## `types.blood`

```blood
pub struct GlobalPos {
    /// The dimension's identifier, such as `minecraft:overworld`.
    pub dimension: str
    /// The block position.
    pub pos: mcwire.BlockPos
}
pub struct SpawnInfo {
    /// The dimension type's ID in the `dimension_type` registry.
    pub dimension_type: i32 = 0
    /// The dimension's identifier.
    pub dimension: str = "minecraft:overworld"
    /// The game mode's ID: 0 survival, 1 creative, 2 adventure, 3 spectator.
    pub game_type: i32 = 0
    /// The previous game mode's ID, or -1 for none.
    pub previous_game_type: i32 = -1
    /// Whether the dimension is a superflat world.
    pub is_flat: bool = false
    /// Whether a last death location follows.
    pub has_last_death: bool = false
    /// The last death location's dimension.
    pub last_death_dimension: str = "minecraft:overworld"
    /// The last death location's block position.
    pub last_death_pos: mcwire.BlockPos = mcwire.BlockPos { x: 0, y: 0, z: 0 }
    /// The portal cooldown, in ticks.
    pub portal_cooldown: i32 = 0
    /// The dimension's sea level.
    pub sea_level: i32 = 63
}
pub struct ItemSet {
    /// The property set's identifier, such as `minecraft:furnace_input`.
    pub key: str
    /// The item network IDs in the set.
    pub items: [i32]
}
pub struct GameRuleValue {
    /// The game rule's identifier.
    pub id: str
    /// Its value as text.
    pub value: str
}
pub struct StringEntry {
    /// The entry's key.
    pub key: str
    /// The entry's value.
    pub value: str
}
@derive(Copy)
pub struct ClockUpdate {
    /// The clock's ID in the `world_clock` registry.
    pub clock: i32
    /// How far the clock has run, in ticks.
    pub total_ticks: i64
    /// The clock's partial tick.
    pub partial_tick: f32
    /// How fast the clock runs, 0 when stopped.
    pub rate: f32
}
pub struct TagIds {
    /// The tag's name.
    pub name: str
    /// The entry IDs in the tag.
    pub ids: [i32]
}
pub struct RegistryTags {
    /// The registry's identifier.
    pub registry: str
    /// The registry's tags.
    pub tags: [TagIds]
}
pub struct ServerLink {
    /// Whether the kind is a known link type ID rather than a custom component.
    pub known: bool = true
    /// The known link type's ID when `known` is true.
    pub kind: i32 = 0
    /// The custom link kind's encoded text component when `known` is false.
    pub name: [u8]
    /// The link URL.
    pub link: str
}
@derive(Copy)
pub struct WornSlot {
    /// The slot's ID in `EquipmentSlot`'s order.
    pub slot: i32
    /// The slot's already-encoded `ItemStack.OPTIONAL_STREAM_CODEC` bytes.
    pub stack: [u8]
}
pub struct PlayerProperty {
    /// The property's name, such as `textures`.
    pub name: str = ""
    /// The property's value.
    pub value: str = ""
    /// Whether a signature follows.
    pub has_signature: bool = false
    /// The property's signature.
    pub signature: str = ""
}
pub struct PlayerInfoEntry {
    /// The player's UUID.
    pub id: mcwire.Uuid
    /// The player's name, sent with the add-player action (max 16 UTF-16 units).
    pub name: str = ""
    /// The player's profile properties, sent with the add-player action.
    pub properties: [PlayerProperty]
    /// Whether a chat session follows with the initialize-chat action.
    pub has_chat_session: bool = false
    /// The chat session's ID.
    pub session_id: mcwire.Uuid = mcwire.Uuid { high: 0, low: 0 }
    /// The chat key's expiry, in milliseconds since 1970.
    pub expires_at: i64 = 0
    /// The X.509 DER chat public key (max 512 bytes).
    pub chat_key: [u8]
    /// Mojang's signature of the chat key (max 4096 bytes).
    pub chat_key_signature: [u8]
    /// The game mode's ID.
    pub game_type: i32 = 0
    /// Whether the player is listed in the tab list.
    pub listed: bool = false
    /// The player's latency in milliseconds.
    pub latency: i32 = 0
    /// Whether a display name follows.
    pub has_display_name: bool = false
    /// The display name's encoded text component.
    pub display_name: [u8]
    /// The player's list order.
    pub list_order: i32 = 0
    /// Whether the player's hat layer shows.
    pub show_hat: bool = false
}
pub struct CommandNode {
    /// The node kind: 0 root, 1 literal, 2 argument.
    pub kind: u8 = 0
    /// Whether a command may end at this node.
    pub executable: bool = false
    /// Whether this node needs a permission the player may not have.
    pub restricted: bool = false
    /// The indices of the node's children in the packet's node list.
    pub children: [i32]
    /// Whether the node redirects to another node.
    pub has_redirect: bool = false
    /// The redirect target's index.
    pub redirect: i32 = 0
    /// The literal word (kind 1).
    pub literal: str = ""
    /// The argument's name (kind 2).
    pub arg_name: str = ""
    /// The argument parser ID in `command_argument_type`.
    pub parser: i32 = 0
    /// The parser's properties as `SerializableArgumentTypes` writes them.
    pub properties: [u8]
    /// Whether custom suggestions follow (kind 2).
    pub has_suggestions: bool = false
    /// The suggestion provider ID in `command_suggestion_type`.
    pub suggestion_kind: i32 = 0
    /// The literal suggestion strings when `suggestion_kind == 4`.
    pub suggestion_literals: [str]
}
pub struct SuggestionEntry {
    /// The suggestion's text.
    pub text: str
    /// Whether a tooltip follows.
    pub has_tooltip: bool = false
    /// The tooltip's encoded text component.
    pub tooltip: [u8]
}
@derive(Copy)
pub struct NumberFormat {
    /// The format type's ID in `number_format_type`: 0 blank, 1 styled, 2 fixed.
    pub kind: i32 = 0
    /// Whether a payload follows (false for blank).
    pub has_payload: bool = false
    /// The style or encoded text component payload.
    pub payload: [u8]
}
@derive(Copy)
pub struct ObjectiveBody {
    /// The objective's display name as encoded NBT.
    pub display_name: [u8]
    /// Whether the objective renders as hearts rather than integers.
    pub hearts: bool = false
    /// Whether a number format follows.
    pub has_format: bool = false
    /// The number format, when `has_format` is true.
    pub format: NumberFormat
}
@derive(Copy)
pub enum ObjectiveOperation {
    /// Method 0: add the objective.
    Add(ObjectiveBody)
    /// Method 1: remove the objective.
    Remove
    /// Method 2: change the objective.
    Change(ObjectiveBody)
}
@derive(Copy)
pub struct TeamParams {
    /// The team's display name as encoded NBT.
    pub display_name: [u8]
    /// The team's prefix as encoded NBT.
    pub prefix: [u8]
    /// The team's suffix as encoded NBT.
    pub suffix: [u8]
    /// The name tag visibility rule's ID.
    pub name_tags: i32 = 0
    /// The collision rule's ID.
    pub collision: i32 = 0
    /// Whether a team color follows.
    pub has_color: bool = false
    /// The team color's ID in `TeamColor`.
    pub color: i32 = 0
    /// Team option flags: friendly fire 1, friendly invisibles 2.
    pub options: i8 = 0
}
@derive(Copy)
pub enum TeamOperation {
    /// Method 0: add the team with its parameters and initial players.
    Add(TeamParams, [str])
    /// Method 1: remove the team.
    Remove
    /// Method 2: change the team's parameters.
    Change(TeamParams)
    /// Method 3: add players to the team.
    AddPlayers([str])
    /// Method 4: remove players from the team.
    RemovePlayers([str])
}
@derive(Copy)
pub struct MapDecorationShown {
    /// The decoration type's ID in `map_decoration_type`.
    pub kind: i32
    /// The decoration's x coordinate.
    pub x: i8
    /// The decoration's y coordinate.
    pub y: i8
    /// The decoration's rotation.
    pub rot: i8
    /// Whether a display name follows.
    pub has_name: bool = false
    /// The display name's encoded text component.
    pub name: [u8]
}
@derive(Copy)
pub struct BossShown {
    /// The boss bar's title as encoded NBT.
    pub name: [u8]
    /// The progress from 0 to 1.
    pub progress: f32
    /// The boss bar color's ID in `BossBarColor` (0..6).
    pub color: i32
    /// The boss bar overlay's ID in `BossBarOverlay` (0..4).
    pub overlay: i32
    /// Properties flags: darken screen 1, play boss music 2, create fog 4.
    pub flags: u8
}
@derive(Copy)
pub enum BossOperation {
    /// Operation 0: show the bar.
    Add(BossShown)
    /// Operation 1: remove the bar.
    Remove
    /// Operation 2: change progress.
    Progress(f32)
    /// Operation 3: change the name.
    Name([u8])
    /// Operation 4: change color and overlay.
    Style(i32, i32)
    /// Operation 5: change properties flags.
    Properties(u8)
}
pub struct SentModifier {
    /// The modifier's identifier.
    pub id: str
    /// The modifier's amount.
    pub amount: f64
    /// The operation's ID: 0 add, 1 multiply base, 2 multiply total.
    pub operation: i32 = 0
}
@derive(Copy)
pub struct SentAttribute {
    /// The attribute's ID in the `attribute` registry.
    pub attribute: i32
    /// The attribute's base value.
    pub base: f64
    /// The attribute's modifiers.
    pub modifiers: [SentModifier]
}
@derive(Copy)
pub struct SentStat {
    /// The stat type's ID in `stat_type`.
    pub kind: i32
    /// The value's ID in the stat type's registry.
    pub value: i32
    /// The count.
    pub count: i32
}
pub struct SoundHolder {
    /// The sound event's ID plus one in `sound_event`, or 0 for a direct sound.
    pub id: i32 = 0
    /// The direct sound's identifier when `id` is 0.
    pub name: str = ""
    /// Whether a fixed range follows for a direct sound.
    pub has_range: bool = false
    /// The direct sound's fixed range.
    pub range: f32 = 0.0
}
@derive(Copy)
pub struct RawParticle {
    /// The particle type's ID in `particle_type`.
    pub id: i32
    /// The particle type's option bytes.
    pub options: [u8]
}
@derive(Copy)
pub struct BlastParticle {
    /// The particle type's ID.
    pub particle_id: i32
    /// The particle type's option bytes.
    pub particle_options: [u8]
    /// The particle's scaling.
    pub scaling: f32
    /// The particle's speed.
    pub speed: f32
    /// The entry's weight.
    pub weight: i32
}
@derive(Copy)
pub struct ChunkBiomeData {
    /// The chunk position packed as `ChunkPos.toLong`.
    pub pos: i64
    /// The chunk's encoded biome data.
    pub buffer: [u8]
}
@derive(Copy)
pub struct MapPatch {
    /// The patch width; 0 means no patch.
    pub width: u8 = 0
    /// The patch height.
    pub height: u8 = 0
    /// The patch's starting x in the map.
    pub x: u8 = 0
    /// The patch's starting y in the map.
    pub y: u8 = 0
    /// The patch's colors, row by row.
    pub colors: [u8]
}
@derive(Copy)
pub struct PackedSignature {
    /// The cache ID, or -1 when the full signature follows.
    pub id: i32 = -1
    /// The full 256-byte signature when `id == -1`.
    pub full: [u8]
}
@derive(Copy)
pub struct PathStep {
    /// The step's x coordinate.
    pub x: f64
    /// The step's y coordinate.
    pub y: f64
    /// The step's z coordinate.
    pub z: f64
    /// The ticks since the step before.
    pub ticks: i32
}
@derive(Copy)
pub struct DeltaStep {
    /// The ticks since the step before.
    pub ticks: i32
    /// The x move in 4096ths.
    pub xa: i16
    /// The y move in 4096ths.
    pub ya: i16
    /// The z move in 4096ths.
    pub za: i16
}
@derive(Copy)
pub struct CartStep {
    /// The step's x coordinate.
    pub x: f64
    /// The step's y coordinate.
    pub y: f64
    /// The step's z coordinate.
    pub z: f64
    /// The step's x velocity.
    pub vx: f64
    /// The step's y velocity.
    pub vy: f64
    /// The step's z velocity.
    pub vz: f64
    /// The step's yaw in 256ths of a turn.
    pub y_rot: i8
    /// The step's pitch in 256ths of a turn.
    pub x_rot: i8
    /// The step's weight.
    pub weight: f32
}
@derive(Copy)
pub struct BookTab {
    /// Whether the tab is open.
    pub open: bool = false
    /// Whether the tab filters to craftable recipes.
    pub filtering: bool = false
}
pub struct DebugGoal {
    /// The goal's priority.
    pub priority: i32 = 0
    /// Whether the goal is running.
    pub running: bool = false
    /// The goal class's simple name (max 255 UTF-16 units).
    pub name: str = ""
}
@derive(Copy)
pub struct DebugBee {
    /// Whether a hive position follows.
    pub has_hive: bool = false
    /// The bee's hive position.
    pub hive: mcwire.BlockPos = mcwire.BlockPos { x: 0, y: 0, z: 0 }
    /// Whether a flower position follows.
    pub has_flower: bool = false
    /// The bee's flower position.
    pub flower: mcwire.BlockPos = mcwire.BlockPos { x: 0, y: 0, z: 0 }
    /// Ticks travelling to a hive or flower.
    pub travel: i32 = 0
    /// Hives the bee gave up on.
    pub blacklist: [mcwire.BlockPos]
}
pub struct DebugBrain {
    /// The brain owner's type name.
    pub name: str = ""
    /// The brain owner's profession.
    pub profession: str = ""
    /// The brain owner's experience.
    pub xp: i32 = 0
    /// The brain owner's health.
    pub health: f32 = 0.0
    /// The brain owner's maximum health.
    pub max_health: f32 = 0.0
    /// The brain owner's inventory text.
    pub inventory: str = ""
    /// Whether the owner wants a golem.
    pub wants_golem: bool = false
    /// The owner's anger level.
    pub anger: i32 = 0
    /// The owner's activities.
    pub activities: [str]
    /// The owner's behaviors.
    pub behaviors: [str]
    /// The owner's memories.
    pub memories: [str]
    /// The owner's gossips.
    pub gossips: [str]
    /// The owner's points of interest.
    pub pois: [mcwire.BlockPos]
    /// The owner's potential points of interest.
    pub potential_pois: [mcwire.BlockPos]
}
@derive(Copy)
pub struct DebugNode {
    /// The node's x coordinate.
    pub x: i32
    /// The node's y coordinate.
    pub y: i32
    /// The node's z coordinate.
    pub z: i32
    /// How far the search walked to the node.
    pub walked: f32
    /// The node's malus.
    pub malus: f32
    /// Whether the node is closed.
    pub closed: bool
    /// The path type's ID.
    pub kind: i32
    /// The node's cost.
    pub f: f32
}
pub struct DebugPath {
    /// Whether the path reaches its target.
    pub reached: bool
    /// The next node's index.
    pub next: i32
    /// The target block position.
    pub target: mcwire.BlockPos
    /// The path's nodes.
    pub nodes: [DebugNode]
    /// The search's open set.
    pub open: [DebugNode]
    /// The search's closed set.
    pub closed: [DebugNode]
    /// The search's targets.
    pub targets: [DebugNode]
    /// How close a mob must come to a node.
    pub max_node_distance: f32
    /// Ticks until the next stuck check.
    pub stuck_countdown: i32
}
@derive(Copy)
pub struct DebugHive {
    /// The hive block's ID.
    pub block: i32 = 0
    /// The hive's occupant count.
    pub occupants: i32 = 0
    /// The hive's honey level.
    pub honey: i32 = 0
    /// Whether the hive is sedated.
    pub sedated: bool = false
}
@derive(Copy)
pub struct DebugPoi {
    /// The point of interest's position.
    pub pos: mcwire.BlockPos
    /// The point of interest type's ID.
    pub kind: i32 = 0
    /// The number of free tickets.
    pub free_tickets: i32 = 0
}
@derive(Copy)
pub struct DebugBox {
    /// The least corner.
    pub min: mcwire.BlockPos
    /// The most corner.
    pub max: mcwire.BlockPos
}
@derive(Copy)
pub struct DebugPiece {
    /// The piece's bounding box.
    pub bounds: DebugBox
    /// Whether this is the start piece.
    pub start: bool = false
}
@derive(Copy)
pub struct DebugStructure {
    /// The structure's bounding box.
    pub bounds: DebugBox
    /// The structure's pieces.
    pub pieces: [DebugPiece]
}
pub struct WaypointIcon {
    /// The style asset's identifier, such as `minecraft:default`.
    pub style: str = "minecraft:default"
    /// Whether a color follows.
    pub has_color: bool = false
    /// The RGB color as 0xRRGGBB when `has_color` is true.
    pub color: i32 = 0
}
pub struct WaypointIdentity {
    /// Whether the identifier is a UUID rather than a string.
    pub is_uuid: bool = true
    /// The UUID when `is_uuid` is true.
    pub uuid: mcwire.Uuid = mcwire.Uuid { high: 0, low: 0 }
    /// The string key when `is_uuid` is false.
    pub name: str = ""
}
@derive(Copy)
pub enum WaypointBody {
    /// No contents (used by untrack operations).
    Empty
    /// A block position.
    Position(mcwire.BlockPos)
    /// A chunk column.
    Chunk(i32, i32)
    /// An azimuth angle in radians.
    Azimuth(f32)
}
@derive(Copy)
pub struct DebugGameEvent {
    /// The game event's ID in the `game_event` registry.
    pub event: i32 = 0
    /// The event's x coordinate.
    pub x: f64 = 0.0
    /// The event's y coordinate.
    pub y: f64 = 0.0
    /// The event's z coordinate.
    pub z: f64 = 0.0
}
pub enum DebugValue {
    /// `DebugBeeInfo` (subscription 1).
    Bee(DebugBee)
    /// `DebugBrainDump` (subscription 2).
    Brain(DebugBrain)
    /// `DebugBreezeInfo` (subscription 3): an optional attack target and optional jump position.
    Breeze(bool, i32, bool, mcwire.BlockPos)
    /// `DebugGoalInfo` (subscription 4).
    Goals([DebugGoal])
    /// `DebugPathInfo` (subscription 5).
    Path(DebugPath)
    /// `DebugEntityBlockIntersection` (subscription 6): 0 block, 1 fluid, 2 air.
    Intersection(i32)
    /// `DebugHiveInfo` (subscription 7).
    Hive(DebugHive)
    /// `DebugPoiInfo` (subscription 8).
    Poi(DebugPoi)
    /// `Orientation` (subscription 9).
    Orientation(i32)
    /// A village section (subscription 10).
    VillageSection
    /// Raid centers (subscription 11).
    Raids([mcwire.BlockPos])
    /// Structure starts (subscription 12).
    Structures([DebugStructure])
    /// A game event listener's radius (subscription 13).
    Listener(i32)
    /// A block whose neighbors were updated (subscription 14).
    Neighbor(mcwire.BlockPos)
    /// `DebugGameEventInfo` (subscription 15).
    GameEvent(DebugGameEvent)
}
```

## `particles.blood`

```blood
@derive(Copy)
pub enum ParticleOption {
    /// A particle type with no options.
    Simple(i32)
    /// `block`: a block state ID.
    Block(i32)
    /// `block_marker`: a block state ID.
    BlockMarker(i32)
    /// `geyser`: the water block count.
    Geyser(i32)
    /// `geyser_base`: the water block count and burst impulse base.
    GeyserBase(i32, f32)
    /// `geyser_poof`: the water block count and burst impulse base.
    GeyserPoof(i32, f32)
    /// `geyser_plume`: the water block count.
    GeyserPlume(i32)
    /// `dragon_breath`: the power.
    DragonBreath(f32)
    /// `dust`: color and scale.
    Dust(i32, f32)
    /// `dust_color_transition`: from color, to color and scale.
    DustColorTransition(i32, i32, f32)
    /// `effect`: color and power.
    Effect(i32, f32)
    /// `entity_effect`: color.
    EntityEffect(i32)
    /// `falling_dust`: block state ID.
    FallingDust(i32)
    /// `tinted_leaves`: color.
    TintedLeaves(i32)
    /// `sculk_charge`: roll.
    SculkCharge(f32)
    /// `flash`: color.
    Flash(i32)
    /// `instant_effect`: color and power.
    InstantEffect(i32, f32)
    /// `item`: already-encoded `ItemStackTemplate` bytes.
    Item([u8])
    /// `vibration` from a block position and arrival ticks.
    VibrationBlock(mcwire.BlockPos, i32)
    /// `vibration` from an entity ID, y offset and arrival ticks.
    VibrationEntity(i32, f32, i32)
    /// `trail`: target position, color and duration.
    Trail(f64, f64, f64, i32, i32)
    /// `current_down`: radius.
    CurrentDown(f32)
    /// `bubble_column_up`: pop chance.
    BubbleColumnUp(f32)
    /// `shriek`: delay.
    Shriek(i32)
    /// `dust_pillar`: block state ID.
    DustPillar(i32)
    /// `block_crumble`: block state ID.
    BlockCrumble(i32)
}
pub fn write_particle(mut b: std.bytes.Bytes, p: ParticleOption)
```

## `metadata.blood`

```blood
pub const META_BYTE: i32 = 0
pub const META_INT: i32 = 1
pub const META_LONG: i32 = 2
pub const META_FLOAT: i32 = 3
pub const META_STRING: i32 = 4
pub const META_COMPONENT: i32 = 5
pub const META_OPTIONAL_COMPONENT: i32 = 6
pub const META_ITEM_STACK: i32 = 7
pub const META_BOOLEAN: i32 = 8
pub const META_ROTATIONS: i32 = 9
pub const META_BLOCK_POS: i32 = 10
pub const META_OPTIONAL_BLOCK_POS: i32 = 11
pub const META_DIRECTION: i32 = 12
pub const META_OPTIONAL_LIVING_ENTITY_REFERENCE: i32 = 13
pub const META_BLOCK_STATE: i32 = 14
pub const META_OPTIONAL_BLOCK_STATE: i32 = 15
pub const META_PARTICLE: i32 = 16
pub const META_PARTICLES: i32 = 17
pub const META_VILLAGER_DATA: i32 = 18
pub const META_OPTIONAL_UNSIGNED_INT: i32 = 19
pub const META_POSE: i32 = 20
pub const META_CAT_VARIANT: i32 = 21
pub const META_CAT_SOUND_VARIANT: i32 = 22
pub const META_COW_VARIANT: i32 = 23
pub const META_COW_SOUND_VARIANT: i32 = 24
pub const META_WOLF_VARIANT: i32 = 25
pub const META_WOLF_SOUND_VARIANT: i32 = 26
pub const META_FROG_VARIANT: i32 = 27
pub const META_PIG_VARIANT: i32 = 28
pub const META_PIG_SOUND_VARIANT: i32 = 29
pub const META_CHICKEN_VARIANT: i32 = 30
pub const META_CHICKEN_SOUND_VARIANT: i32 = 31
pub const META_ZOMBIE_NAUTILUS_VARIANT: i32 = 32
pub const META_OPTIONAL_GLOBAL_POS: i32 = 33
pub const META_PAINTING_VARIANT: i32 = 34
pub const META_SNIFFER_STATE: i32 = 35
pub const META_ARMADILLO_STATE: i32 = 36
pub const META_COPPER_GOLEM_STATE: i32 = 37
pub const META_WEATHERING_COPPER_STATE: i32 = 38
pub const META_VECTOR3: i32 = 39
pub const META_QUATERNION: i32 = 40
pub const META_RESOLVABLE_PROFILE: i32 = 41
pub const META_HUMANOID_ARM: i32 = 42
pub const META_DYE_COLOR: i32 = 43
pub fn write_metadata_end(mut b: std.bytes.Bytes)
pub fn write_meta_byte(mut b: std.bytes.Bytes, index: u8, value: i8)
pub fn write_meta_int(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_long(mut b: std.bytes.Bytes, index: u8, value: i64)
pub fn write_meta_float(mut b: std.bytes.Bytes, index: u8, value: f32)
pub fn write_meta_string(mut b: std.bytes.Bytes, index: u8, value: str) fails
pub fn write_meta_component(mut b: std.bytes.Bytes, index: u8, component: [u8])
pub fn write_meta_optional_component(mut b: std.bytes.Bytes, index: u8, present: bool, component: [u8])
pub fn write_meta_item_stack(mut b: std.bytes.Bytes, index: u8, stack: [u8])
pub fn write_meta_bool(mut b: std.bytes.Bytes, index: u8, value: bool)
pub fn write_meta_rotations(mut b: std.bytes.Bytes, index: u8, pitch: f32, yaw: f32, roll: f32)
pub fn write_meta_block_pos(mut b: std.bytes.Bytes, index: u8, pos: mcwire.BlockPos)
pub fn write_meta_optional_block_pos(mut b: std.bytes.Bytes, index: u8, present: bool, pos: mcwire.BlockPos)
pub fn write_meta_direction(mut b: std.bytes.Bytes, index: u8, direction: i32)
pub fn write_meta_optional_uuid(mut b: std.bytes.Bytes, index: u8, present: bool, id: mcwire.Uuid)
pub fn write_meta_block_state(mut b: std.bytes.Bytes, index: u8, state: i32)
pub fn write_meta_optional_block_state(mut b: std.bytes.Bytes, index: u8, state: i32)
pub fn write_meta_particle(mut b: std.bytes.Bytes, index: u8, particle: ParticleOption)
pub fn write_meta_particles(mut b: std.bytes.Bytes, index: u8, count: i32, particles: [u8])
pub fn write_meta_effect_particles(mut b: std.bytes.Bytes, index: u8, colors: [i32])
pub fn write_meta_villager_data(mut b: std.bytes.Bytes, index: u8, kind: i32, profession: i32, level: i32)
pub fn write_meta_optional_unsigned_int(mut b: std.bytes.Bytes, index: u8, present: bool, value: i32)
pub fn write_meta_pose(mut b: std.bytes.Bytes, index: u8, pose: i32)
pub fn write_meta_cat_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_cat_sound_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_cow_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_cow_sound_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_wolf_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_wolf_sound_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_frog_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_pig_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_pig_sound_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_chicken_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_chicken_sound_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_zombie_nautilus_variant(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_painting_variant(mut b: std.bytes.Bytes, index: u8, id: i32)
pub fn write_meta_sniffer_state(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_armadillo_state(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_copper_golem_state(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_weathering_copper_state(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_vector3(mut b: std.bytes.Bytes, index: u8, x: f32, y: f32, z: f32)
pub fn write_meta_quaternion(mut b: std.bytes.Bytes, index: u8, x: f32, y: f32, z: f32, w: f32)
pub fn write_meta_resolvable_profile(mut b: std.bytes.Bytes, index: u8, profile: [u8])
pub fn write_meta_humanoid_arm(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_dye_color(mut b: std.bytes.Bytes, index: u8, value: i32)
pub fn write_meta_optional_global_pos(mut b: std.bytes.Bytes, index: u8, present: bool, dimension: str, pos: mcwire.BlockPos) fails
```

## `primitives.blood`

```blood
pub fn write_identifier(mut b: std.bytes.Bytes, id: str) fails
pub fn write_count(mut b: std.bytes.Bytes, n: u64)
pub fn write_chunk_pos(mut b: std.bytes.Bytes, x: i32, z: i32)
pub fn write_spawn_info(mut b: std.bytes.Bytes, s: SpawnInfo) fails
pub fn write_chat_type(mut b: std.bytes.Bytes, chat_type: i32, has_target: bool, name: [u8], target: [u8],)
pub fn write_sound_holder(mut b: std.bytes.Bytes, s: SoundHolder) fails
pub fn write_optional_format(mut b: std.bytes.Bytes, has_format: bool, f: NumberFormat)
pub fn write_packed_signature(mut b: std.bytes.Bytes, s: PackedSignature)
pub fn write_delta_steps(mut b: std.bytes.Bytes, start_immediately: bool, steps: [DeltaStep])
pub fn write_path_steps(mut b: std.bytes.Bytes, start_immediately: bool, steps: [PathStep])
pub fn write_minecart_steps(mut b: std.bytes.Bytes, steps: [CartStep])
```

## `velocity.blood`

```blood
pub fn pack_degrees(angle: f32) -> i8
pub fn write_lp_vec3(mut b: std.bytes.Bytes, x0: f64, y0: f64, z0: f64)
```

## `chat.blood`

```blood
pub fn encode_disguised_chat(mut b: std.bytes.Bytes, message: [u8], chat_type: i32, has_target: bool, name: [u8], target: [u8],)
pub fn encode_player_chat(mut b: std.bytes.Bytes, global_index: i32, sender: mcwire.Uuid, index: i32, has_signature: bool, signature: [u8], content: str, time_stamp: i64, salt: i64, last_seen: [PackedSignature], has_unsigned_content: bool, unsigned_content: [u8], filter_kind: i32, filter_bits: [u8], chat_type: i32, chat_type_has_target: bool, chat_type_name: [u8], chat_type_target: [u8],) fails
```

## `common.blood`

```blood
pub fn encode_custom_payload(mut b: std.bytes.Bytes, channel: str, payload: [u8]) fails
pub fn encode_disconnect(mut b: std.bytes.Bytes, reason: [u8])
pub fn encode_keep_alive(mut b: std.bytes.Bytes, challenge: i64)
pub fn encode_ping(mut b: std.bytes.Bytes, token: i32)
pub fn encode_pong_response(mut b: std.bytes.Bytes, time: i64)
pub fn encode_resource_pack_pop(mut b: std.bytes.Bytes, has_pack: bool, pack: mcwire.Uuid)
pub fn encode_resource_pack_push(mut b: std.bytes.Bytes, pack: mcwire.Uuid, url: str, hash: str, required: bool, has_prompt: bool, prompt: [u8],) fails
pub fn encode_store_cookie(mut b: std.bytes.Bytes, key: str, payload: [u8]) fails
pub fn encode_cookie_request(mut b: std.bytes.Bytes, key: str) fails
pub fn encode_transfer(mut b: std.bytes.Bytes, host: str, port: i32, properties: [StringEntry]) fails
pub fn encode_show_dialog(mut b: std.bytes.Bytes, dialog_id: i32, inline_nbt: [u8])
pub fn encode_clear_dialog(mut b: std.bytes.Bytes)
pub fn encode_update_tags(mut b: std.bytes.Bytes, registries: [RegistryTags]) fails
pub fn encode_server_links(mut b: std.bytes.Bytes, links: [ServerLink]) fails
pub fn encode_post_effects(mut b: std.bytes.Bytes, effects: [str]) fails
pub fn encode_custom_report_details(mut b: std.bytes.Bytes, details: [StringEntry]) fails
pub fn encode_custom_chat_completions(mut b: std.bytes.Bytes, action: i32, entries: [str]) fails
pub fn encode_delete_chat(mut b: std.bytes.Bytes, signature: PackedSignature)
```

## `debug.blood`

```blood
pub const DEBUG_TICK_TIME: i32 = 0
pub const DEBUG_BEES: i32 = 1
pub const DEBUG_BRAINS: i32 = 2
pub const DEBUG_BREEZES: i32 = 3
pub const DEBUG_GOAL_SELECTORS: i32 = 4
pub const DEBUG_ENTITY_PATHS: i32 = 5
pub const DEBUG_ENTITY_BLOCK_INTERSECTIONS: i32 = 6
pub const DEBUG_BEE_HIVES: i32 = 7
pub const DEBUG_POIS: i32 = 8
pub const DEBUG_REDSTONE_WIRE_ORIENTATIONS: i32 = 9
pub const DEBUG_VILLAGE_SECTIONS: i32 = 10
pub const DEBUG_RAIDS: i32 = 11
pub const DEBUG_STRUCTURES: i32 = 12
pub const DEBUG_GAME_EVENT_LISTENERS: i32 = 13
pub const DEBUG_NEIGHBOR_UPDATES: i32 = 14
pub const DEBUG_GAME_EVENTS: i32 = 15
pub const DEBUG_SUBSCRIPTION_COUNT: i32 = 16
pub fn debug_subscription(value: DebugValue) -> i32
pub fn write_debug_value(mut b: std.bytes.Bytes, value: DebugValue) fails
pub fn write_debug_update(mut b: std.bytes.Bytes, subscription: i32, has_value: bool, value: DebugValue) fails
pub fn encode_debug_block_value(mut b: std.bytes.Bytes, pos: mcwire.BlockPos, subscription: i32, has_value: bool, value: DebugValue,) fails
pub fn encode_debug_chunk_value(mut b: std.bytes.Bytes, x: i32, z: i32, subscription: i32, has_value: bool, value: DebugValue,) fails
pub fn encode_debug_entity_value(mut b: std.bytes.Bytes, entity_id: i32, subscription: i32, has_value: bool, value: DebugValue,) fails
pub fn encode_debug_event(mut b: std.bytes.Bytes, value: DebugValue) fails
pub fn encode_debug_sample(mut b: std.bytes.Bytes, samples: [i64], kind: i32)
```

## `entities.blood`

```blood
pub fn encode_set_entity_data(mut b: std.bytes.Bytes, entity_id: i32, items: [u8])
pub fn encode_set_equipment(mut b: std.bytes.Bytes, entity_id: i32, slots: [WornSlot])
pub fn encode_set_health(mut b: std.bytes.Bytes, health: f32, food: i32, saturation: f32)
pub fn encode_set_experience(mut b: std.bytes.Bytes, progress: f32, level: i32, total: i32)
pub fn encode_award_stats(mut b: std.bytes.Bytes, stats: [SentStat])
pub fn encode_set_passengers(mut b: std.bytes.Bytes, vehicle: i32, passengers: [i32])
pub fn encode_recipe_book_remove(mut b: std.bytes.Bytes, recipes: [i32])
pub fn encode_remove_entities(mut b: std.bytes.Bytes, entity_ids: [i32])
pub fn encode_update_mob_effect(mut b: std.bytes.Bytes, entity_id: i32, effect: i32, amplifier: i32, duration: i32, flags: i8)
pub fn encode_remove_mob_effect(mut b: std.bytes.Bytes, entity_id: i32, effect: i32)
pub fn encode_take_item_entity(mut b: std.bytes.Bytes, item_id: i32, collector_id: i32, amount: i32)
pub fn encode_open_book(mut b: std.bytes.Bytes, hand: i32)
pub fn encode_open_sign_editor(mut b: std.bytes.Bytes, pos: mcwire.BlockPos, slot: i32)
pub fn encode_cooldown(mut b: std.bytes.Bytes, group: str, duration: i32) fails
pub fn encode_container_set_content(mut b: std.bytes.Bytes, container_id: i32, state_id: i32, items_count: i32, items_bytes: [u8], carried: [u8],)
pub fn encode_container_set_data(mut b: std.bytes.Bytes, container_id: i32, slot: i16, value: i16)
pub fn encode_container_set_slot(mut b: std.bytes.Bytes, container_id: i32, state_id: i32, slot: i16, stack: [u8])
pub fn encode_set_cursor_item(mut b: std.bytes.Bytes, stack: [u8])
pub fn encode_open_screen(mut b: std.bytes.Bytes, container_id: i32, menu_type: i32, title: [u8])
pub fn encode_merchant_offers(mut b: std.bytes.Bytes, container_id: i32, offers: [u8], level: i32, xp: i32, show_progress: bool, can_restock: bool,)
pub fn encode_container_close(mut b: std.bytes.Bytes, container_id: i32)
pub fn encode_set_player_inventory(mut b: std.bytes.Bytes, slot: i32, stack: [u8])
pub fn encode_update_attributes(mut b: std.bytes.Bytes, entity_id: i32, attributes: [SentAttribute]) fails
pub fn encode_mount_screen_open(mut b: std.bytes.Bytes, container_id: i32, columns: i32, entity_id: i32)
pub fn encode_move_vehicle(mut b: std.bytes.Bytes, x: f64, y: f64, z: f64, y_rot: f32, x_rot: f32)
pub fn encode_place_ghost_recipe(mut b: std.bytes.Bytes, container_id: i32, display: [u8])
pub fn encode_game_test_highlight_pos(mut b: std.bytes.Bytes, absolute: mcwire.BlockPos, relative: mcwire.BlockPos)
pub fn encode_test_instance_block_status(mut b: std.bytes.Bytes, status: [u8], has_size: bool, x: i32, y: i32, z: i32,)
pub fn encode_tag_query(mut b: std.bytes.Bytes, transaction_id: i32, tag: [u8])
pub fn encode_set_entity_link(mut b: std.bytes.Bytes, source: i32, dest: i32)
```

## `session.blood`

```blood
pub fn encode_login(mut b: std.bytes.Bytes, player_id: i32, hardcore: bool, levels: [str], max_players: i32, chunk_radius: i32, simulation_distance: i32, reduced_debug_info: bool, show_death_screen: bool, do_limited_crafting: bool, spawn: SpawnInfo, online_mode: bool, enforces_secure_chat: bool,) fails
pub fn encode_respawn(mut b: std.bytes.Bytes, spawn: SpawnInfo, data_to_keep: u8) fails
pub fn encode_change_difficulty(mut b: std.bytes.Bytes, difficulty: i32, locked: bool)
pub const ABILITY_INVULNERABLE: u8 = 1
pub const ABILITY_FLYING: u8 = 2
pub const ABILITY_MAY_FLY: u8 = 4
pub const ABILITY_INSTABUILD: u8 = 8
pub fn encode_player_abilities(mut b: std.bytes.Bytes, flags: u8, flying_speed: f32, walking_speed: f32)
pub fn encode_set_camera(mut b: std.bytes.Bytes, camera_id: i32)
pub fn encode_set_held_slot(mut b: std.bytes.Bytes, slot: i32)
pub fn encode_update_recipes(mut b: std.bytes.Bytes, item_sets: [ItemSet], stonecutter: [u8]) fails
pub fn encode_damage_event(mut b: std.bytes.Bytes, entity_id: i32, source_type: i32, source_cause: i32, source_direct: i32, has_position: bool, x: f64, y: f64, z: f64,)
pub fn encode_entity_event(mut b: std.bytes.Bytes, entity_id: i32, event: i8)
pub fn encode_server_data(mut b: std.bytes.Bytes, motd: [u8], has_icon: bool, icon: [u8]) fails
pub fn encode_initialize_border(mut b: std.bytes.Bytes, center_x: f64, center_z: f64, old_size: f64, new_size: f64, lerp_time: i64, absolute_max_size: i32, warning_blocks: i32, warning_time: i32,)
pub fn encode_set_border_size(mut b: std.bytes.Bytes, size: f64)
pub fn encode_set_border_lerp_size(mut b: std.bytes.Bytes, old_size: f64, new_size: f64, lerp_time: i64)
pub fn encode_set_border_center(mut b: std.bytes.Bytes, center_x: f64, center_z: f64)
pub fn encode_set_border_warning_delay(mut b: std.bytes.Bytes, warning_delay: i32)
pub fn encode_set_border_warning_distance(mut b: std.bytes.Bytes, warning_blocks: i32)
pub fn encode_set_time(mut b: std.bytes.Bytes, game_time: i64, clocks: [ClockUpdate])
pub fn encode_set_default_spawn_position(mut b: std.bytes.Bytes, dimension: str, pos: mcwire.BlockPos, yaw: f32, pitch: f32) fails
pub fn encode_game_event(mut b: std.bytes.Bytes, event: u8, param: f32)
pub fn encode_ticking_state(mut b: std.bytes.Bytes, tick_rate: f32, frozen: bool)
pub fn encode_low_disk_space_warning(mut b: std.bytes.Bytes)
pub fn encode_ticking_step(mut b: std.bytes.Bytes, steps: i32)
pub fn encode_set_chunk_cache_center(mut b: std.bytes.Bytes, x: i32, z: i32)
pub fn encode_set_chunk_cache_radius(mut b: std.bytes.Bytes, radius: i32)
pub fn encode_set_simulation_distance(mut b: std.bytes.Bytes, simulation_distance: i32)
pub fn encode_chunk_batch_start(mut b: std.bytes.Bytes)
pub fn encode_chunk_batch_finished(mut b: std.bytes.Bytes, batch_size: i32)
pub fn encode_start_configuration(mut b: std.bytes.Bytes)
pub fn encode_game_rule_values(mut b: std.bytes.Bytes, values: [GameRuleValue]) fails
pub fn encode_select_advancements_tab(mut b: std.bytes.Bytes, has_tab: bool, tab: str) fails
pub fn encode_tab_list(mut b: std.bytes.Bytes, header: [u8], footer: [u8])
pub fn encode_system_chat(mut b: std.bytes.Bytes, content: [u8], overlay: bool)
pub fn encode_player_combat_enter(mut b: std.bytes.Bytes)
pub fn encode_player_combat_end(mut b: std.bytes.Bytes, duration: i32)
pub fn encode_hurt_animation(mut b: std.bytes.Bytes, entity_id: i32, yaw: f32)
pub fn encode_player_combat_kill(mut b: std.bytes.Bytes, player_id: i32, message: [u8])
pub fn encode_player_look_at(mut b: std.bytes.Bytes, from: i32, x: f64, y: f64, z: f64, has_at: bool, entity: i32, anchor: i32,)
pub fn encode_player_position(mut b: std.bytes.Bytes, teleport_id: i32, x: f64, y: f64, z: f64, delta_x: f64, delta_y: f64, delta_z: f64, y_rot: f32, x_rot: f32, relatives: i32,)
pub fn encode_player_rotation(mut b: std.bytes.Bytes, y_rot: f32, relative_y: bool, x_rot: f32, relative_x: bool)
pub fn encode_set_objective(mut b: std.bytes.Bytes, name: str, op: ObjectiveOperation) fails
pub fn encode_set_display_objective(mut b: std.bytes.Bytes, slot: i32, objective: str) fails
pub fn encode_reset_score(mut b: std.bytes.Bytes, owner: str, has_objective: bool, objective: str) fails
pub fn encode_set_score(mut b: std.bytes.Bytes, owner: str, objective: str, value: i32, has_display: bool, display: [u8], has_format: bool, format: NumberFormat,) fails
pub fn encode_set_player_team(mut b: std.bytes.Bytes, name: str, op: TeamOperation) fails
```

## `ui.blood`

```blood
pub fn encode_command_suggestions(mut b: std.bytes.Bytes, request: i32, start: i32, length: i32, suggestions: [SuggestionEntry],) fails
pub fn encode_set_title_text(mut b: std.bytes.Bytes, text: [u8])
pub fn encode_set_subtitle_text(mut b: std.bytes.Bytes, text: [u8])
pub fn encode_set_action_bar_text(mut b: std.bytes.Bytes, text: [u8])
pub fn encode_clear_titles(mut b: std.bytes.Bytes, reset: bool)
pub fn encode_set_titles_animation(mut b: std.bytes.Bytes, fade_in: i32, stay: i32, fade_out: i32)
pub fn encode_commands(mut b: std.bytes.Bytes, nodes: [CommandNode], root: i32) fails
pub fn encode_recipe_book_settings(mut b: std.bytes.Bytes, crafting: BookTab, furnace: BookTab, blast_furnace: BookTab, smoker: BookTab,)
pub const RECIPE_BOOK_FLAG_NOTIFICATION: u8 = 1
pub const RECIPE_BOOK_FLAG_HIGHLIGHT: u8 = 2
pub fn write_recipe_book_entry(mut b: std.bytes.Bytes, display_entry: [u8], flags: u8)
pub fn encode_recipe_book_add(mut b: std.bytes.Bytes, recipes_count: i32, entries: [u8], replace: bool)
pub fn encode_update_advancements(mut b: std.bytes.Bytes, update: [u8])
pub const PLAYER_INFO_ADD_PLAYER: u8 = 1
pub const PLAYER_INFO_INITIALIZE_CHAT: u8 = 2
pub const PLAYER_INFO_UPDATE_GAME_MODE: u8 = 4
pub const PLAYER_INFO_UPDATE_LISTED: u8 = 8
pub const PLAYER_INFO_UPDATE_LATENCY: u8 = 16
pub const PLAYER_INFO_UPDATE_DISPLAY_NAME: u8 = 32
pub const PLAYER_INFO_UPDATE_LIST_ORDER: u8 = 64
pub const PLAYER_INFO_UPDATE_HAT: u8 = 128
pub fn encode_player_info_update(mut b: std.bytes.Bytes, actions: u8, entries: [PlayerInfoEntry]) fails
pub fn encode_player_info_remove(mut b: std.bytes.Bytes, ids: [mcwire.Uuid])
pub fn encode_boss_event(mut b: std.bytes.Bytes, bar: mcwire.Uuid, operation: BossOperation)
```

## `world.blood`

```blood
pub fn encode_add_transient_block(mut b: std.bytes.Bytes, pos: mcwire.BlockPos, state: i32)
pub fn encode_forget_level_chunk(mut b: std.bytes.Bytes, x: i32, z: i32)
pub fn encode_block_update(mut b: std.bytes.Bytes, pos: mcwire.BlockPos, state: i32)
pub fn encode_block_changed_ack(mut b: std.bytes.Bytes, sequence: i32)
pub fn encode_block_destruction(mut b: std.bytes.Bytes, entity_id: i32, pos: mcwire.BlockPos, progress: u8)
pub fn encode_block_entity_data(mut b: std.bytes.Bytes, pos: mcwire.BlockPos, kind: i32, tag: [u8])
pub fn encode_level_event(mut b: std.bytes.Bytes, kind: i32, pos: mcwire.BlockPos, data: i32, global: bool)
pub fn encode_block_event(mut b: std.bytes.Bytes, pos: mcwire.BlockPos, b0: u8, b1: u8, block: i32)
pub fn encode_chunks_biomes(mut b: std.bytes.Bytes, chunks: [ChunkBiomeData]) fails
pub fn encode_section_blocks_update(mut b: std.bytes.Bytes, section: i64, blocks: [i64])
pub fn encode_light_update(mut b: std.bytes.Bytes, x: i32, z: i32, light_data: [u8])
pub fn encode_level_chunk_with_light(mut b: std.bytes.Bytes, x: i32, z: i32, chunk_data: [u8], light_data: [u8])
pub fn encode_map_item_data(mut b: std.bytes.Bytes, map: i32, scale: i8, locked: bool, has_decorations: bool, decorations: [MapDecorationShown], patch: MapPatch,) fails
pub fn encode_level_particles(mut b: std.bytes.Bytes, particle: ParticleOption, override_limiter: bool, always_show: bool, x: f64, y: f64, z: f64, x_dist: f32, y_dist: f32, z_dist: f32, x_speed: f32, y_speed: f32, z_speed: f32, count: i32, randomization: i32,)
pub fn encode_level_particles_raw(mut b: std.bytes.Bytes, particle_id: i32, particle_options: [u8], override_limiter: bool, always_show: bool, x: f64, y: f64, z: f64, x_dist: f32, y_dist: f32, z_dist: f32, x_speed: f32, y_speed: f32, z_speed: f32, count: i32, randomization: i32,)
pub fn encode_explode(mut b: std.bytes.Bytes, center_x: f64, center_y: f64, center_z: f64, radius: f32, block_count: i32, has_particle: bool, particle_id: i32, particle_options: [u8], has_sound: bool, sound: SoundHolder, block_particles: [BlastParticle],) fails
pub fn encode_animate(mut b: std.bytes.Bytes, entity_id: i32, action: u8)
pub fn encode_swing_animation(mut b: std.bytes.Bytes, entity_id: i32, hand: i32, kind: i32, duration: i32)
pub fn encode_bundle_delimiter(mut b: std.bytes.Bytes)
pub fn encode_add_entity(mut b: std.bytes.Bytes, entity_id: i32, body: [u8])
pub fn write_add_entity_body(mut b: std.bytes.Bytes, id: mcwire.Uuid, entity_type: i32, x: f64, y: f64, z: f64, vx: f64, vy: f64, vz: f64, pitch: i8, yaw: i8, head_yaw: i8, data: i32,)
pub fn encode_waypoint(mut b: std.bytes.Bytes, operation: i32, body: [u8])
pub fn write_waypoint_icon(mut b: std.bytes.Bytes, icon: WaypointIcon) fails
pub fn write_waypoint_body(mut b: std.bytes.Bytes, id: WaypointIdentity, icon: WaypointIcon, body: WaypointBody,) fails
pub fn encode_tracked_waypoint(mut b: std.bytes.Bytes, operation: i32, id: WaypointIdentity, icon: WaypointIcon, body: WaypointBody,) fails
pub fn encode_rotate_head(mut b: std.bytes.Bytes, entity_id: i32, y_head_rot: i8)
pub fn encode_set_entity_motion(mut b: std.bytes.Bytes, entity_id: i32, vx: f64, vy: f64, vz: f64)
pub fn encode_set_entity_motion_raw(mut b: std.bytes.Bytes, entity_id: i32, motion: [u8])
pub fn encode_add_entity_motion(mut b: std.bytes.Bytes, entity_id: i32, vx: f64, vy: f64, vz: f64)
pub fn encode_add_entity_motion_raw(mut b: std.bytes.Bytes, entity_id: i32, impulse: [u8])
pub fn encode_projectile_power(mut b: std.bytes.Bytes, entity_id: i32, power: f64)
pub fn encode_move_entity_pos(mut b: std.bytes.Bytes, entity_id: i32, properties: i32, dx: i16, dy: i16, dz: i16)
pub fn encode_move_entity_steps(mut b: std.bytes.Bytes, entity_id: i32, properties: i32, start_immediately: bool, steps: [DeltaStep])
pub fn encode_move_entity_pos_rot(mut b: std.bytes.Bytes, entity_id: i32, properties: i32, dx: i16, dy: i16, dz: i16, y_rot: i8, x_rot: i8,)
pub fn encode_move_entity_steps_rot(mut b: std.bytes.Bytes, entity_id: i32, properties: i32, start_immediately: bool, steps: [DeltaStep], y_rot: i8, x_rot: i8,)
pub fn encode_move_minecart_along_track(mut b: std.bytes.Bytes, entity_id: i32, steps: [CartStep])
pub fn encode_move_minecart_along_track_raw(mut b: std.bytes.Bytes, entity_id: i32, steps: [u8])
pub fn encode_move_entity_rot(mut b: std.bytes.Bytes, entity_id: i32, on_ground: bool, y_rot: i8, x_rot: i8)
pub fn encode_entity_position_sync(mut b: std.bytes.Bytes, entity_id: i32, x: f64, y: f64, z: f64, y_rot: f32, x_rot: f32, y_head_rot: f32, on_ground: bool,)
pub fn encode_entity_path_sync(mut b: std.bytes.Bytes, entity_id: i32, start_immediately: bool, steps: [PathStep], y_rot: f32, x_rot: f32, y_head_rot: f32, on_ground: bool,)
pub fn encode_teleport_entity(mut b: std.bytes.Bytes, entity_id: i32, x: f64, y: f64, z: f64, delta_x: f64, delta_y: f64, delta_z: f64, y_rot: f32, x_rot: f32, relatives: i32, on_ground: bool,)
pub fn encode_sound(mut b: std.bytes.Bytes, sound: SoundHolder, source: i32, x: i32, y: i32, z: i32, volume: f32, pitch: f32, seed: i64,) fails
pub fn encode_sound_entity(mut b: std.bytes.Bytes, sound: SoundHolder, source: i32, entity: i32, volume: f32, pitch: f32, seed: i64,) fails
pub fn encode_stop_sound(mut b: std.bytes.Bytes, has_source: bool, source: i32, has_sound: bool, sound: str) fails
```
