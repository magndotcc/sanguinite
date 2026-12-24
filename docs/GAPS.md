# What is missing for full parity

| Updated (UTC) | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| 24 Dec 05:27 | 1896 | 1173 | 530 | 177 | 16 |

State of the live `pkg/bmc` on 24 Dec 2026, 05:27 UTC. Found by reading, not by running: a row says that the code that would do it is not there. The reverse is weaker: "connected" means a caller exists, not that it was tested against vanilla. The recorded tests are in `GOLDENS.md`.

- **missing**: neither in the live server nor in an agent's copy.
- **waits**: written in the copy named under "Where" (`~/.cache/bmc-ws/<name>`) and not merged. Copies count as they were at that time.
- **Seen**: whether players notice it: high, medium, low.
- Owners were given by the lead on 24 Dec. Rows with a bare package name have no agent yet.

## Totals

| Area | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| Hook methods of the packages, implemented by `bmc` | 941 | 510 | 322 | 109 | 0 |
| Serverbound play packets | 69 | 52 | 16 | 1 | 0 |
| Clientbound play packets | 145 | 114 | 14 | 8 | 9 |
| `server.properties` | 73 | 54 | 11 | 6 | 2 |
| Game rules | 59 | 52 | 3 | 4 | 0 |
| Commands | 94 | 65 | 27 | 2 | 0 |
| Block entities | 49 | 40 | 6 | 3 | 0 |
| Menus | 26 | 22 | 0 | 0 | 4 |
| Entity types and how they appear | 163 | 162 | 0 | 1 | 0 |
| Item classes and their use | 64 | 28 | 35 | 1 | 0 |
| Status effects | 41 | 39 | 2 | 0 | 0 |
| Enchantment effect functions (`mcitem.EffectBook`) | 27 | 8 | 17 | 2 | 0 |
| Advancement triggers | 58 | 0 | 33 | 24 | 1 |
| Statistics (78 custom, 9 kinds) | 87 | 27 | 44 | 16 | 0 |
| **All** | **1896** | **1173** | **530** | **177** | **16** |

One gap can count in two areas: a packet and the hook behind it, for example. The rows below group items, so there are fewer of them.

## Hook methods of the packages, implemented by `bmc`

A hook that keeps its default does nothing or gives a fixed value. Some of the 109 are harmless defaults (the drawing helpers of `mcblock.World`, text helpers of `mcexec.Reading`). The full list: `python3 ~/.cache/bmc-ws/gaps/cross.py`. Rows here are those with an effect.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Entities that are not players do not change dimension: portals, gateways, `/tp` across dimensions | `bmc/travel.blood:242`, `bmc/travel.blood:231`, `mcentity/world.blood:437` | mccoll agent (this list's author) | high |
| missing | Eyes of ender find no stronghold | `mcuse/host.blood:194` | mcuse agent | high |
| missing | Hoppers and droppers ignore chest and hopper minecarts | `mctile/level.blood:155` and the next three | mctile agent | high |
| missing | Explorer and treasure maps from chests and loot stay empty | `bmc/tile_loot.blood:69`, `bmc/hand.blood:94` | mctext agent (maps) | medium |
| missing | Zombified piglins do not come out of nether portals | `mcblock/world.blood:240` | mcblock | medium |
| missing | Signs whose click runs a command or opens a dialog | `mctile/level.blood:103`, `mctile/level.blood:125` | mctile agent | medium |
| missing | Loot conditions and functions that ask for a structure, storage or an entity attribute | `mcitem/scene.blood:225`, `mcitem/scene.blood:261` | mcitem agent | medium |
| missing | Worlds of older versions: new chunks do not blend into old ones | `mcgen/blending.blood:219` | mcgen agent | medium |
| missing | Chests opened by an entity or player do not tell their loot was made (`player_generates_container_loot`) | `mctile/level.blood:100` | mcslot agent (triggers) | low |
| missing | Suspicious sand and gravel do not go back when brushing stops | `mcblock/world.blood:330` | mcblock / mctile | low |
| missing | The particles of a pale garden eyeblossom have no trail | `mcblock/world.blood:273` | mcblock | low |
| missing | Dolphins lead nobody to treasure | `mcentity/world.blood:470` | mcentity + mcstruct | low |
| missing | Sulfur cubes: what changes when their block does | `mcentity/world.blood:426` | mcitem agent (mcentity agent's note) | low |
| missing | Villagers launch no fireworks after a raid | `mcbrain/host.blood:71` | mcbrain agent | low |
| missing | Written books are not resolved (selectors, scores) when opened or put on a lectern | `mcuse/host.blood:196`, `mctile/level.blood:114` | mcuse agent, mctile agent | low |
| missing | Text with selectors or scores on signs and name displays is not resolved | `mctile/level.blood:112`, `mcobject/host.blood:113` | mctile agent, mcobject agent | low |
| missing | Friendly fire of teams for vehicles, stands and frames | `mcobject/host.blood:98` | mcobject agent | low |
| missing | A framed map leaves its marker on the map when the frame loses it | `mcobject/host.blood:86` | maps-live | low |
| waits | Combat, armour, protection, shields, totems, leads, thrown potions | `lives` | mcentity agent | high |
| waits | Beds, sleeping, spectating | `life` | mcslot agent | high |
| waits | Mob spawners, bees and hives | `levels` | mctile agent | high |
| waits | Raids | `mobs` | mcstruct agent | high |
| waits | Ender dragon, end portals of its fight | `dragon-live` | mcobject agent | high |

## Serverbound play packets

Match in `bmc/game.blood:275`, keep-alive in `game.blood` beside it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | In packets that are handled. `player_command` 3, 4, 5: jumping on a mount, opening its window | `bmc/player_events.blood:27` | mcblock agent | high |
| missing | In packets that are handled. `client_command` 2: the game rule screen gets no values | `bmc/game.blood:331` | mcblock agent | medium |
| missing | `jigsaw_generate` | `bmc/game.blood:275`, falls into `_ => {}` | mcstruct | low |
| waits | `attack`, `interact`, `pick_item_from_entity`: hitting and clicking entities does nothing | `hands-live` | mcuse agent | high |
| waits | `seen_advancements`, `spectator_action`, `teleport_to_entity` | `life` | mcslot agent | medium |
| waits | `change_difficulty`, `change_game_mode` (F3+F4), `lock_difficulty`, `set_game_rule`, `entity_tag_query`, `custom_click_action`, `resource_pack`, `cookie_response`, `custom_payload`, `pong` | `live` | mcblock agent | medium |

## Clientbound play packets

Not applicable: vanilla itself never sends these in play (`cookie_request`, `store_cookie`, `ping`, `tab_list`, `delete_chat`, `custom_chat_completions`, `custom_report_details`) or only by developer commands (`start_configuration`, `resource_pack_pop`).

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `hurt_animation`: the screen does not tilt towards where a blow came from | `mcplay` has it, `bmc` never sends it | mcentity agent | medium |
| missing | `game_rule_values`: see `client_command` above | `bmc/game.blood:331` | mcblock agent | medium |
| missing | `add_transient_block`: what clients are told when a falling block lands | `bmc/live_entities.blood`, `land_block` | mcblock | low |
| missing | `move_minecart_along_track`: only with the experiment `minecart_improvements` | `mcobject/host.blood:117` | mcobject agent | low |
| missing | Four `debug/*` packets for the F3 developer views | `bmc/game.blood:333` | nobody | low |
| waits | `cooldown`, `open_book`, `sound_entity`, `set_entity_link` | `hands-live`, `lives` | mcuse agent, mcentity agent | high |
| waits | `update_advancements`, `select_advancements_tab` | `life` | mcslot agent | high |
| waits | `map_item_data` | `maps-live` | see the threads | high |
| waits | `mount_screen_open` | `live/sb` | mcblock agent | high |
| waits | `waypoint`, `show_dialog` | `social` | see the threads | medium |
| waits | `chunks_biomes`, `set_chunk_cache_radius`, `set_simulation_distance`, `low_disk_space_warning` | `item-b`, `manage2`, `mcsave-live` | mcitem agent and others | low |

## `server.properties`

Not applicable: `use-native-transport` and `enable-jmx-monitoring` are about Java.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `max-tick-time`: no watchdog, a server that hangs stays up | `mcconf/server_properties.blood` reads it, `bmc` never does | network agent | medium |
| missing | `generator-settings`: a flat world always has the standard layers | `bmc/flat.blood` | mcgen agent | medium |
| missing | `log-ips=false` is ignored: addresses are logged anyway | `bmc/net.blood`, "lost connection" | network agent | medium |
| missing | `max-world-size`: the border may go past it | `bmc/border.blood` | network agent | low |
| missing | `text-filtering-config`, `text-filtering-version` | `bmc/host.blood` always says it is off | network agent | low |
| waits | Eight `management-server-*`, `status-heartbeat-interval`, `player-idle-timeout`, `entity-broadcast-range-percentage` | `manage2` | see the threads | medium |

## Game rules

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `spawn_phantoms`: there is no phantom spawner | `bmc/nature.blood:206` | mcbrain agent | high |
| missing | `global_sound_events`: withers, dragons and end portals | no use in `bmc` | mcobject agent | low |
| missing | `spectators_generate_chunks` | no use in `bmc` | mcchunk | low |
| missing | `max_minecart_speed`: only with the experiment | `mcobject/host.blood:118` | mcobject agent | low |
| waits | `pvp` | `hands-live` | mcuse agent | high |
| waits | `show_advancement_messages`, `locator_bar` | `life`, `social` | mcslot agent | medium |

## Commands

Counted by command. All parse. The 65 work, but until `cb` is in, their selectors find only players.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `/advancement` | `mcexec/world.blood:722` and the next five | bmc agent | high |
| missing | `/give`: with a full inventory the rest is lost instead of dropped | `bmc/command_world.blood:253` | mcitem agent | medium |
| missing | `/test` (game tests) | `mcexec/world.blood:549` and the hooks after it | nobody | low |
| waits | `@e` and `kill`, `summon`, `effect`, `damage`, `ride`, `tag`, `attribute`, `enchant`, `experience`, `xp`, `item`, `loot`, `recipe`, `locate`, `place`, `fillbiome`, `spreadplayers`, `tick`, `compute`, `swing`, `setidletimeout`, `dialog`, `fetchprofile`, `perf`, `jfr` | `cb`, `item-b` | mcitem agent | high |
| waits | `waypoint`, `spectate` | `social`, `life` | see the threads | low |

## Block entities

All 49 kinds load, save and tick through `mctile`; counted here is whether what they do reaches the world. "Missing" counts kinds where a part is missing.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Hopper: minecarts, see above | `mctile/level.blood:155` | mctile agent | high |
| missing | Beacon: `construct_beacon` is not told | `mctile/level.blood:230` | mcslot agent (triggers) | low |
| missing | Test instance block: its tests do not run | `mctile/level.blood:144` | nobody | low |
| waits | Mob spawner, trial spawner, beehive | `levels` | mctile agent | high |
| waits | Brushable block, structure block, end gateway for arrivals | `hands-live`, `live/sb`, `dragon-live` | mcuse, mcblock and mcobject agents | medium |

## Menus

Not applicable: chests of 1, 2, 4 and 5 rows, which no block of vanilla opens. Every block that has a window opens it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Chest boats, chest and hopper minecarts cannot be opened | `hands-live`: `hands_news.blood` drops `OpenEntity` | mcblock agent | high |
| waits | Window of horses, donkeys, llamas, camels, nautiluses: `open_mount` has no caller, and `OpenMount` is dropped in the other copy | `live/sb` + `hands-live` | mcblock agent | high |

## Entity types and how they appear

Every type can be in the world and has its own behaviour. Counted as missing: never appears by itself.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Phantoms | `bmc/nature.blood:206` | mcbrain agent | high |
| missing | A wither built from blocks does not charge up, has full health, and has no boss bar | `bmc/live_blocks.blood:187`, `mcentity/wither.blood:40` | mcobject agent | high |
| missing | Cats of villages and swamp huts (the type also appears in new chunks) | `bmc/nature.blood:206` | mcbrain agent | medium |
| missing | Zombie sieges | `bmc/nature.blood:206` | mcbrain agent | medium |
| missing | Items destroyed as an entity (a shulker box in lava) do not drop what they held | `ItemDestroyed` is lost in `bmc/entity_tick.blood:161` | mctile agent | medium |
| missing | Splash water puts out no fires, candles or campfires | `Douse` is lost in `bmc/entity_tick.blood:161` | mcentity agent | medium |
| missing | Parrots do not sit on shoulders | `OnShoulder` is lost in `bmc/entity_tick.blood:161` | mcentity agent | low |
| missing | Doors that zombies break show no cracks | `BlockCracks` is lost in `bmc/entity_tick.blood:161` | mcentity agent | low |
| missing | Squids give no ink particles | `Ink` is lost in `bmc/entity_tick.blood:161` | mcentity agent | low |
| missing | Command block minecarts never run their command | `bmc/live_objects.blood:119` | mctile agent | low |

## Item classes and their use

By class of item. Connected: what is placed as a block, buckets, tools on blocks, dyes and ink on signs, bone meal, books to write in, and items that only lie in menus.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Ender eye thrown: see the stronghold above. Setting one into a portal frame works | `mcuse/host.blood:194` | mcuse agent | high |
| waits | Food, potions, bows, crossbows, tridents, maces, shields, pearls, snowballs, eggs, fishing rods, leads, name tags, spawn eggs, maps, books, horns, brushes, fireworks, frames, paintings, crystals, cushions | `hands-live` | mcuse agent | high |

## Status effects

All 41 are known to `mcentity`, which works them out each tick. Blindness, darkness, nausea and night vision are up to the client.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | Effects players get by drinking or eating | `hands-live` | mcuse agent | high |
| waits | `bad_omen`, `raid_omen` | `mobs` | mcstruct agent | medium |

## Enchantment effect functions (`mcitem.EffectBook`)

Counted by the functions of `mcitem/effect_run.blood` that the server or `mcuse` calls. The 43 enchantments are data on top of them.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `mob_experience`: only data packs use it | `mcitem/effect_run.blood:211` | mcitem agent | low |
| missing | `block_experience`: only data packs notice, since `mcblock` answers for silk touch by itself | `mcitem/effect_run.blood:188` | mcitem agent | low |
| waits | Sharpness, protection, thorns, mending, multishot, loyalty, frost walker and the rest | `hands-live`, `lives` | mcuse agent, mcentity agent | high |

## Advancement triggers

`impossible` never happens. Nothing about advancements is live yet.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | 24 triggers nobody sends: `villager_trade`, `bred_animals`, `enchanted_item`, `brewed_potion`, `construct_beacon`, `enter_block`, `summoned_entity`, `cured_zombie_villager`, `killed_by_arrow`, `hero_of_the_village`, `voluntary_exile`, `target_hit`, `lightning_strike`, `channeled_lightning`, `fall_after_explosion`, `player_generates_container_loot`, `crafter_recipe_crafted`, `slide_down_block`, `bee_nest_destroyed`, `thrown_item_picked_up_by_entity`, `thrown_item_picked_up_by_player`, `kill_mob_near_sculk_catalyst`, `allay_drop_item_on_block`, `avoid_vibration` | `mcadv/trigger.blood:9` | mcslot agent | high |
| waits | Progress lives in one copy, its file in another: joined by nobody yet | `life` + `bmc-manage` | bmc agent | high |
| waits | 17 triggers of the player's life | `life` | mcslot agent | high |
| waits | 16 triggers of the hands: only in `hands-live/onlife`, `tell_deed` is empty in `hands-live/repo` | `hands-live/onlife` | mcuse and mcslot agents | high |

## Statistics (78 custom, 9 kinds)

Live: 24 custom ones, `custom`, `killed`, `killed_by`. They are not on disk until `bmc-manage` is in, so they are lost when a player leaves.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | 14 custom ones nobody counts: `leave_game`, `jump`, `damage_blocked_by_shield`, `animals_bred`, `enchant_item`, `play_record`, `target_hit`, and the distances by minecart, boat, pig, horse, strider, nautilus and happy ghast | `bmc/player_stats.blood:24` | playtest agent | medium |
| missing | Kinds `crafted` and `picked_up` | `bmc/menus.blood:558` drops `Crafted` | playtest agent | medium |
| waits | Saving them | `bmc-manage` | bmc agent | high |
| waits | Kinds `mined`, `used`, `broken`, `dropped` and 40 custom ones (opened chests and the like) | `hands-live`, `life`, `mobs` | mcuse agent | medium |

## Not looked at

World generation, loot tables, recipes, trades, sounds and particles entry by entry: their recorded tests cover them better than reading does. Calcite's `docs/parity/checklist` lists 12289 entries; its categories were used here, its single blocks, items and trades were not gone through.
