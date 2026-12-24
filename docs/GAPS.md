# What is missing for full parity

| Updated (UTC) | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| 24 Dec 05:27 | 1896 | 1173 | 530 | 177 | 16 |
| 24 Dec 08:50 | 1906 | 1655 | 156 | 79 | 16 |
| 24 Dec 12:08 | 1914 | 1778 | 59 | 61 | 16 |
| 24 Dec 12:26 | 1916 | 1783 | 62 | 55 | 16 |

State of the live `pkg/bmc` on 24 Dec 2026, 12:26 UTC. Found by reading, not by running: a row says that the code that would do it is not there. The reverse is weaker: "connected" means a caller exists, not that it was tested against vanilla. The recorded tests are in `GOLDENS.md`.

- **missing**: neither in the live server nor in an agent's copy.
- **waits**: written in the copy named under "Where" (`~/.cache/bmc-ws/<name>`) and not merged. Copies count as they were at that time.
- **Seen**: whether players notice it: high, medium, low.
- Owners were given by the lead on 24 Dec. "nobody" has none yet.

## Totals

| Area | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| Hook methods of the packages, implemented by `bmc` | 961 | 900 | 18 | 43 | 0 |
| Serverbound play packets | 69 | 68 | 1 | 0 | 0 |
| Clientbound play packets | 145 | 131 | 1 | 4 | 9 |
| `server.properties` | 73 | 69 | 0 | 2 | 2 |
| Game rules | 59 | 57 | 1 | 1 | 0 |
| Commands | 94 | 93 | 0 | 1 | 0 |
| Block entities | 49 | 45 | 3 | 1 | 0 |
| Menus | 26 | 22 | 0 | 0 | 4 |
| Entity types and how they appear | 163 | 163 | 0 | 0 | 0 |
| Item classes and their use | 64 | 63 | 1 | 0 | 0 |
| Status effects | 41 | 41 | 0 | 0 | 0 |
| Enchantment effect functions (`mcitem.EffectBook`) | 27 | 25 | 0 | 2 | 0 |
| Advancement triggers | 58 | 35 | 21 | 1 | 1 |
| Statistics (78 custom, 9 kinds) | 87 | 71 | 16 | 0 | 0 |
| **All** | **1916** | **1783** | **62** | **55** | **16** |

One gap can count in two areas: a packet and the hook behind it, for example. The rows below group items, so there are fewer of them.

## Hook methods of the packages, implemented by `bmc`

A hook that keeps its default does nothing or gives a fixed value. About 30 of the 43 are harmless defaults (the drawing helpers of `mcblock.World`, text helpers of `mcexec.Reading`). Connected in another way, so counted as such: `check_brushing` (`bmc/ticking.blood`) and `run_command` of command blocks (`bmc/command_blocks.blood`). The full list: `python3 ~/.cache/bmc-ws/gaps/cross.py`. Rows here are those with an effect.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Text with selectors or scores in name displays is not resolved | `mcobject/host.blood:117` | mcobject agent | low |
| missing | Friendly fire of teams for vehicles, stands and frames | `mcobject/host.blood:98` | mcobject agent | low |
| missing | `/summon` with `Team`: the new mob joins no team | `mcspawn/saved.blood:19` | mcitem agent | low |
| waits | Eyes of ender find the stronghold | `hands-live` | mcuse agent | high |
| waits | Ominous trial spawners drop arrows and potions instead of shooting them down | `phase` | mcobject agent | medium |

## Serverbound play packets

Match in `bmc/game.blood:386`, keep-alive in `game.blood` beside it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Clientbound play packets

Not applicable: vanilla itself never sends these in play (`cookie_request`, `store_cookie`, `ping`, `tab_list`, `delete_chat`, `custom_chat_completions`, `custom_report_details`) or only by developer commands (`start_configuration`, `resource_pack_pop`).

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Four `debug/*` packets for developer views; as far as read, a normal client never asks for them | `bmc/game.blood:455` | nobody | low |
| waits | `move_minecart_along_track`: only with the experiment `minecart_improvements` | `phase` | mcobject agent | low |

## `server.properties`

Not applicable: `use-native-transport` and `enable-jmx-monitoring` are about Java.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `text-filtering-config`, `text-filtering-version` | `bmc/host.blood` always says it is off | network agent | low |

## Game rules

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `global_sound_events`: withers, dragons and end portals | no use in `bmc` | mcobject agent | low |
| waits | `max_minecart_speed`: only with the experiment | `phase` | mcobject agent | low |

## Commands

Counted by command. All parse.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `/test` (game tests): it lists and finds them, but none runs. Its environments wait in `item-b` | `mctile/level.blood:146` | mcitem agent | low |

## Block entities

All 49 kinds load, save and tick through `mctile`; counted here is whether what they do reaches the world. "Missing" counts kinds where a part is missing.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Test instance block: its tests do not run | `mctile/level.blood:146` | mcitem agent | low |
| waits | Beacon: `construct_beacon` is not told | `life/trig` | mcslot agent | low |

## Menus

Not applicable: chests of 1, 2, 4 and 5 rows, which no block of vanilla opens. Every block, vehicle and mount that has a window opens it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Entity types and how they appear

Every type can be in the world and has its own behaviour.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Item classes and their use

By class of item.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | Ender eye thrown: see the stronghold above. Setting one into a portal frame works | `hands-live` | mcuse agent | high |

## Status effects

All 41 are known to `mcentity`, which works them out each tick. Blindness, darkness, nausea and night vision are up to the client.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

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
| missing | `kill_mob_near_sculk_catalyst` | `mcadv/trigger.blood:62` | mcslot agent | low |
| waits | 21 triggers, among them: `villager_trade`, `bred_animals`, `enchanted_item`, `brewed_potion`, `construct_beacon`, `enter_block`, `summoned_entity`, `cured_zombie_villager`, `killed_by_arrow`, `target_hit`, `lightning_strike`, `channeled_lightning`, `fall_after_explosion`, `player_generates_container_loot`, `crafter_recipe_crafted`, `slide_down_block`, `bee_nest_destroyed`, `thrown_item_picked_up_by_entity`, `thrown_item_picked_up_by_player`, `allay_drop_item_on_block`, `avoid_vibration` | `life/trig` | mcslot agent | high |

## Statistics (78 custom, 9 kinds)

64 custom ones and seven kinds count, and they are saved.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | 14 custom ones: distances by vehicle and mount, `jump`, `leave_game`, `damage_blocked_by_shield`, `animals_bred`, `enchant_item`, `play_record`, `target_hit` | `stats` | playtest agent | medium |
| waits | Kinds `crafted` and `picked_up` | `stats` | playtest agent | medium |

## What a player or owner of a server would notice first

| # | What | Status | Owner |
|---|---|---|---|
| 1 | Eyes of ender find no stronghold | waits | mcuse agent |
| 2 | 21 advancement triggers (trading, breeding, enchanting, brewing ...) | waits | mcslot agent |
| 3 | Statistics of distances by vehicle, jumps, crafted and picked up things | waits | playtest agent |
| 4 | Ominous trial spawners shoot nothing | waits | mcobject agent |
| 6 | Selectors and scores in name displays | missing | mcobject agent |
| 7 | Withers, dragons and end portals are not heard everywhere (`global_sound_events`) | missing | mcobject agent |
| 10 | Beacon: the advancement for building one | waits | mcslot agent |
| 11 | Friendly fire of teams for vehicles, stands and frames | missing | mcobject agent |
| 12 | `/summon` with `Team` | missing | mcitem agent |
| 13 | `/test` and the test instance block run no test | missing | mcitem agent |
| 14 | Text filtering | missing | network agent |
| 15 | Minecart experiment: new carts, their packet and speed rule | waits | mcobject agent |
| 16 | Enchantments of data packs that change experience | missing | mcitem agent |
| 17 | `kill_mob_near_sculk_catalyst` | missing | mcslot agent |
| 18 | Four `debug/*` packets | missing | nobody |

## Not looked at

World generation, loot tables, recipes, trades, sounds and particles entry by entry: their recorded tests cover them better than reading does. Calcite's `docs/parity/checklist` lists 12289 entries; its categories were used here, its single blocks, items and trades were not gone through.
