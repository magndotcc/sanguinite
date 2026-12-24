# What is missing for full parity

| Updated (UTC) | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| 24 Dec 05:27 | 1896 | 1173 | 530 | 177 | 16 |
| 24 Dec 08:50 | 1906 | 1655 | 156 | 79 | 16 |

State of the live `pkg/bmc` on 24 Dec 2026, 08:50 UTC. Found by reading, not by running: a row says that the code that would do it is not there. The reverse is weaker: "connected" means a caller exists, not that it was tested against vanilla. The recorded tests are in `GOLDENS.md`.

- **missing**: neither in the live server nor in an agent's copy.
- **waits**: written in the copy named under "Where" (`~/.cache/bmc-ws/<name>`) and not merged. Copies count as they were at that time.
- **Seen**: whether players notice it: high, medium, low.
- Owners were given by the lead on 24 Dec. "nobody" has none yet.

## Totals

| Area | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| Hook methods of the packages, implemented by `bmc` | 951 | 806 | 89 | 56 | 0 |
| Serverbound play packets | 69 | 68 | 1 | 0 | 0 |
| Clientbound play packets | 145 | 125 | 4 | 7 | 9 |
| `server.properties` | 73 | 56 | 10 | 5 | 2 |
| Game rules | 59 | 54 | 2 | 3 | 0 |
| Commands | 94 | 90 | 3 | 1 | 0 |
| Block entities | 49 | 45 | 1 | 3 | 0 |
| Menus | 26 | 22 | 0 | 0 | 4 |
| Entity types and how they appear | 163 | 162 | 1 | 0 | 0 |
| Item classes and their use | 64 | 61 | 3 | 0 | 0 |
| Status effects | 41 | 39 | 2 | 0 | 0 |
| Enchantment effect functions (`mcitem.EffectBook`) | 27 | 25 | 0 | 2 | 0 |
| Advancement triggers | 58 | 33 | 22 | 2 | 1 |
| Statistics (78 custom, 9 kinds) | 87 | 69 | 18 | 0 | 0 |
| **All** | **1906** | **1655** | **156** | **79** | **16** |

One gap can count in two areas: a packet and the hook behind it, for example. The rows below group items, so there are fewer of them.

## Hook methods of the packages, implemented by `bmc`

A hook that keeps its default does nothing or gives a fixed value. About 30 of the 56 are harmless defaults (the drawing helpers of `mcblock.World`, text helpers of `mcexec.Reading`). Three that exist but only answer "nothing" are not counted as connected (`new_map`, `treasure_map`, `sky_above`). The full list: `python3 ~/.cache/bmc-ws/gaps/cross.py`. Rows here are those with an effect.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Signs whose click runs a command | `mctile/level.blood:103` | mctile agent | medium |
| missing | Zombified piglins do not come out of nether portals | `mcblock/world.blood:240` | nobody | medium |
| missing | Worlds of older versions: new chunks do not blend into old ones | `mcgen/blending.blood:219` | mcgen agent | medium |
| missing | Ominous trial spawners drop arrows and potions instead of shooting them down | `mcobject/host.blood:110` | mcobject agent | medium |
| missing | Loot and advancement conditions with `can_see_sky` are false where they are asked about an entity without a place | `bmc/conditions.blood:24`, `bmc/tile_loot.blood:85` | nobody | low |
| missing | Suspicious sand and gravel do not go back when brushing stops | `mcblock/world.blood:330` | nobody | low |
| missing | The particles of a pale garden eyeblossom have no trail | `mcblock/world.blood:273` | nobody | low |
| missing | Ender pearls in flight are not saved with their thrower who leaves | `bmc/player_save.blood` | mccoll agent (this list's author) | low |
| missing | Written books are not resolved (selectors, scores) when opened or put on a lectern | `mcuse/host.blood:198`, `mctile/level.blood:114` | mcuse agent, mctile agent | low |
| missing | Text with selectors or scores on signs and name displays is not resolved | `mctile/level.blood:112`, `mcobject/host.blood:113` | mctile agent, mcobject agent | low |
| missing | Friendly fire of teams for vehicles, stands and frames | `mcobject/host.blood:98` | mcobject agent | low |
| missing | `/summon` with `Team`: the new mob joins no team | `mcspawn/saved.blood:19` | mcitem agent | low |
| missing | `/tp` of an entity into another dimension makes it anew by code of its own, not by the one way for all | `bmc/command_entities.blood:95` | mccoll agent (this list's author) | low |
| waits | Raids | `mobs` | mcstruct agent | high |
| waits | Ender dragon, its fight and the way home it opens | `objboth` | mcobject agent | high |
| waits | Eyes of ender find the stronghold | `hands-live` | mcuse agent | high |
| waits | Explorer and treasure maps from chests and loot, markers of banners and frames | `maps-live/two` | mctext agent (maps) | medium |
| waits | Signs that open a dialog | `levels` | mctile agent | low |
| waits | Loot conditions that ask for a structure or an attribute | `live` | mcblock agent | low |
| waits | Fireworks of villagers after a raid | `brains/wardens` | mcbrain agent | low |

## Serverbound play packets

Match in `bmc/game.blood:336`, keep-alive in `game.blood` beside it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | In packets that are handled. `client_command` 2: the game rule screen gets no values | `bmc/game.blood:401` | nobody | medium |
| waits | `jigsaw_generate` | `live/jg` | mcblock agent | low |

## Clientbound play packets

Not applicable: vanilla itself never sends these in play (`cookie_request`, `store_cookie`, `ping`, `tab_list`, `delete_chat`, `custom_chat_completions`, `custom_report_details`) or only by developer commands (`start_configuration`, `resource_pack_pop`).

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `game_rule_values`: see `client_command` above | `bmc/game.blood:401` | nobody | medium |
| missing | `add_transient_block`: what clients are told when a falling block lands | `bmc/live_entities.blood`, `land_block` | nobody | low |
| missing | `move_minecart_along_track`: only with the experiment `minecart_improvements` | `mcobject/host.blood:117` | mcobject agent | low |
| missing | Four `debug/*` packets for the F3 developer views | `bmc/game.blood:403` | nobody | low |
| waits | `map_item_data` | `maps-live` | mctext agent (maps) | high |
| waits | `waypoint`: the locator bar | `manage2`, `social` | bmc agent | medium |
| waits | `set_chunk_cache_radius`, `set_simulation_distance`: changed while the server runs | `manage2` | bmc agent | low |

## `server.properties`

Not applicable: `use-native-transport` and `enable-jmx-monitoring` are about Java.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `max-tick-time`: no watchdog, a server that hangs stays up | `mcconf/server_properties.blood` reads it, `bmc` never does | network agent | medium |
| missing | `log-ips=false` is ignored: addresses are logged anyway | `bmc/net.blood`, "lost connection" | network agent | medium |
| missing | `max-world-size`: the border may go past it | `bmc/border.blood` | network agent | low |
| missing | `text-filtering-config`, `text-filtering-version` | `bmc/host.blood` always says it is off | network agent | low |
| waits | Eight `management-server-*`, `status-heartbeat-interval`, `entity-broadcast-range-percentage` | `manage2` | bmc agent | medium |

## Game rules

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `global_sound_events`: withers, dragons and end portals | no use in `bmc` | mcobject agent | low |
| missing | `spectators_generate_chunks` | no use in `bmc` | nobody | low |
| missing | `max_minecart_speed`: only with the experiment | `mcobject/host.blood:118` | mcobject agent | low |
| waits | `spawn_phantoms` | `brains/wardens` | mcbrain agent | high |
| waits | `locator_bar` | `manage2` | bmc agent | medium |

## Commands

Counted by command. All parse.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `/test` (game tests): it lists and finds them, but none runs | `mctile/level.blood:144` | nobody | low |
| waits | `/advancement` | `cb2` | mcitem agent | high |
| waits | `/place jigsaw`, `/place structure` (`feature` and `template` work) | `live/jg` | mcblock agent | medium |
| waits | `/waypoint` | `manage2`, `social` | bmc agent | low |

## Block entities

All 49 kinds load, save and tick through `mctile`; counted here is whether what they do reaches the world. "Missing" counts kinds where a part is missing.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Signs, both kinds: commands and resolved text, see the hooks above | `mctile/level.blood:103` | mctile agent | medium |
| missing | Test instance block: its tests do not run | `mctile/level.blood:144` | nobody | low |
| waits | Beacon: `construct_beacon` is not told | `life/trig` | mcslot agent | low |

## Menus

Not applicable: chests of 1, 2, 4 and 5 rows, which no block of vanilla opens. Every block, vehicle and mount that has a window opens it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Entity types and how they appear

Every type can be in the world and has its own behaviour. Counted as waiting: phantoms, which never appear by themselves yet.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | Phantoms | `brains/wardens` | mcbrain agent | high |
| waits | A wither built from blocks charges up and has its boss bar | `objboth` | mcobject agent | high |
| waits | Cats of villages and swamp huts (the type also appears in new chunks), zombie sieges | `brains/wardens` | mcbrain agent | medium |

## Item classes and their use

By class of item.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | Maps: an empty map makes none (`bmc/hands_host.blood:132`), a filled one shows nothing | `maps-live` | mctext agent (maps) | high |
| waits | Ender eye thrown: see the stronghold above. Setting one into a portal frame works | `hands-live` | mcuse agent | high |

## Status effects

All 41 are known to `mcentity`, which works them out each tick. Blindness, darkness, nausea and night vision are up to the client.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | `bad_omen`, `raid_omen` | `mobs` | mcstruct agent | medium |

## Enchantment effect functions (`mcitem.EffectBook`)

Counted by the functions of `mcitem/effect_run.blood` that the server or `mcuse` calls. The 43 enchantments are data on top of them.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `mob_experience`: only data packs use it | `mcitem/effect_run.blood:212` | mcitem agent | low |
| missing | `block_experience`: only data packs notice, since `mcblock` answers for silk touch by itself | `mcitem/effect_run.blood:189` | mcitem agent | low |

## Advancement triggers

`impossible` never happens. Progress is saved.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `voluntary_exile` (killing a raid captain) | `mcadv/trigger.blood:45` | mcstruct agent (raids) | low |
| missing | `kill_mob_near_sculk_catalyst` | `mcadv/trigger.blood:62` | mcslot agent | low |
| waits | 22 triggers: `villager_trade`, `bred_animals`, `enchanted_item`, `brewed_potion`, `construct_beacon`, `enter_block`, `summoned_entity`, `cured_zombie_villager`, `killed_by_arrow`, `hero_of_the_village`, `target_hit`, `lightning_strike`, `channeled_lightning`, `fall_after_explosion`, `player_generates_container_loot`, `crafter_recipe_crafted`, `slide_down_block`, `bee_nest_destroyed`, `thrown_item_picked_up_by_entity`, `thrown_item_picked_up_by_player`, `allay_drop_item_on_block`, `avoid_vibration` | `life/trig` | mcslot agent | high |

## Statistics (78 custom, 9 kinds)

62 custom ones and seven kinds count, and they are saved.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | 16 custom ones: distances by vehicle and mount, `jump`, `leave_game`, `damage_blocked_by_shield`, `animals_bred`, `enchant_item`, `play_record`, `target_hit`, `raid_trigger`, `raid_win` | `stats` | playtest agent | medium |
| waits | Kinds `crafted` and `picked_up` | `stats` | playtest agent | medium |

## The 20 a player or owner of a server would notice first

| # | What | Status | Owner |
|---|---|---|---|
| 1 | Raids and bad omen | waits | mcstruct agent |
| 2 | Ender dragon fight and the way home it opens | waits | mcobject agent |
| 3 | Wither built from blocks: charging up, boss bar | waits | mcobject agent |
| 4 | Maps: empty maps make none, filled ones show nothing | waits | mctext agent (maps) |
| 5 | Eyes of ender find no stronghold | waits | mcuse agent |
| 6 | Phantoms | waits | mcbrain agent |
| 7 | 22 advancement triggers (trading, breeding, enchanting, brewing ...) | waits | mcslot agent |
| 8 | `/advancement` | waits | mcitem agent |
| 9 | Zombie sieges, cats of villages | waits | mcbrain agent |
| 10 | Explorer and treasure maps in chests | waits | mctext agent (maps) |
| 11 | Locator bar and `/waypoint` | waits | bmc agent |
| 12 | Statistics of distances by vehicle, jumps, crafted and picked up things | waits | playtest agent |
| 13 | The game rule screen of the client stays empty | missing | nobody |
| 14 | Zombified piglins out of nether portals | missing | nobody |
| 15 | Signs whose click runs a command | missing | mctile agent |
| 16 | Ominous trial spawners shoot nothing | missing | mcobject agent |
| 17 | Borders between old and new chunks in worlds of older versions | missing | mcgen agent |
| 18 | `/place jigsaw` and `/place structure` | waits | mcblock agent |
| 20 | No watchdog (`max-tick-time`), `log-ips` ignored | missing | network agent |

## Not looked at

World generation, loot tables, recipes, trades, sounds and particles entry by entry: their recorded tests cover them better than reading does. Calcite's `docs/parity/checklist` lists 12289 entries; its categories were used here, its single blocks, items and trades were not gone through.
