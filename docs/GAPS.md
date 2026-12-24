# What is missing for full parity

| Updated (UTC) | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| 24 Dec 05:27 | 1896 | 1173 | 530 | 177 | 16 |
| 24 Dec 08:50 | 1906 | 1655 | 156 | 79 | 16 |
| 24 Dec 12:08 | 1914 | 1778 | 59 | 61 | 16 |
| 24 Dec 12:26 | 1916 | 1783 | 62 | 55 | 16 |
| 24 Dec 13:27 (statistics only) | 1916 | 1799 | 46 | 55 | 16 |
| 24 Dec 13:47 | 1919 | 1848 | 12 | 43 | 16 |

State of the live `pkg/bmc` on 24 Dec 2026, 13:47 UTC. Found by reading, not by running: a row says that the code that would do it is not there. The reverse is weaker: "connected" means a caller exists, not that it was tested against vanilla. The recorded tests are in `GOLDENS.md`.

- **missing**: neither in the live server nor in an agent's copy.
- **waits**: written in the copy named under "Where" (`~/.cache/bmc-ws/<name>`) and not merged. Copies count as they were at that time.
- **Seen**: whether players notice it: high, medium, low.
- Owners were given by the lead on 24 Dec. "nobody" has none yet.

## Totals

| Area | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| Hook methods of the packages, implemented by `bmc` | 964 | 918 | 10 | 36 | 0 |
| Serverbound play packets | 69 | 69 | 0 | 0 | 0 |
| Clientbound play packets | 145 | 132 | 0 | 4 | 9 |
| `server.properties` | 73 | 69 | 0 | 2 | 2 |
| Game rules | 59 | 59 | 0 | 0 | 0 |
| Commands | 94 | 94 | 0 | 0 | 0 |
| Block entities | 49 | 48 | 0 | 1 | 0 |
| Menus | 26 | 22 | 0 | 0 | 4 |
| Entity types and how they appear | 163 | 163 | 0 | 0 | 0 |
| Item classes and their use | 64 | 64 | 0 | 0 | 0 |
| Status effects | 41 | 41 | 0 | 0 | 0 |
| Enchantment effect functions (`mcitem.EffectBook`) | 27 | 25 | 2 | 0 | 0 |
| Advancement triggers | 58 | 57 | 0 | 0 | 1 |
| Statistics (78 custom, 9 kinds) | 87 | 87 | 0 | 0 | 0 |
| **All** | **1919** | **1848** | **12** | **43** | **16** |

One gap can count in two areas: a packet and the hook behind it, for example. The rows below group items, so there are fewer of them.

## Hook methods of the packages, implemented by `bmc`

A hook that keeps its default does nothing or gives a fixed value. About 30 of the 36 are harmless defaults (the drawing helpers of `mcblock.World`, text helpers of `mcexec.Reading`). Connected in another way, so counted as such: `check_brushing` (`bmc/ticking.blood`), `run_command` of command blocks (`bmc/command_blocks.blood`), and resolved text in signs, lecterns and books, three hooks (`bmc/texts.blood`, `bmc/books.blood`). The full list: `python3 ~/.cache/bmc-ws/gaps/cross.py`. Rows here are those with an effect.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Test instance block: its buttons to run, clear and keep loaded do nothing (`/test` works) | `mctile/level.blood:146` | mcitem agent | low |
| missing | Loot function `set_name`/`set_lore`: selectors and scores in the text are not resolved | `mcitem/scene.blood:263` | mcitem agent | low |
| waits | Text with selectors or scores in name displays is not resolved | `mcobject/host.blood:117`, `phase` | mcobject agent | low |
| waits | Friendly fire of teams for mobs with a brain and others in `mcentity` | `mcentity/world.blood:236`, `lives` | lead: to be named | low |
| waits | Who broke a painting, frame or knot is not known to mobs that care | `mcbrain/host.blood:137`, `brains` | brains agent | low |
| waits | Loot conditions about lightning (blocks set on fire, entities hit) | `mcitem/scene.blood:250`, `phase` | mcobject agent | low |
| waits | Loot conditions about components of an entity | `mcitem/scene.blood:258`, `life` | mcslot agent | low |
| waits | `/test`: the timelines of a test's environment | `mcexec/world.blood:593`, `item-b` | mcitem agent | low |
| waits | Enchantments of data packs that change the experience of mobs and tools | `mcentity/world.blood:234`, `item-b` | mcitem agent | low |

## Serverbound play packets

Match in `bmc/game.blood:393`, keep-alive in `game.blood` beside it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Clientbound play packets

Not applicable: vanilla itself never sends these in play (`cookie_request`, `store_cookie`, `ping`, `tab_list`, `delete_chat`, `custom_chat_completions`, `custom_report_details`) or only by developer commands (`start_configuration`, `resource_pack_pop`).

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Four `debug/*` packets for developer views; as far as read, a normal client never asks for them | `bmc/game.blood:463` | nobody | low |

## `server.properties`

Not applicable: `use-native-transport` and `enable-jmx-monitoring` are about Java.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `text-filtering-config`, `text-filtering-version` | `bmc/host.blood` always says it is off | network agent | low |

## Game rules

`max_minecart_speed` counts only with the experiment `minecart_improvements`, as in vanilla.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Commands

Counted by command. All parse. `/test` runs tests since the merge of `item-b`; its timelines wait, see the hooks.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Block entities

All 49 kinds load, save and tick through `mctile`; counted here is whether what they do reaches the world. "Missing" counts kinds where a part is missing.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Test instance block, see the hooks above | `mctile/level.blood:146` | mcitem agent | low |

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

## Status effects

All 41 are known to `mcentity`, which works them out each tick. Blindness, darkness, nausea and night vision are up to the client.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Enchantment effect functions (`mcitem.EffectBook`)

Counted by the functions of `mcitem/effect_run.blood` that the server or `mcuse` calls. The 43 enchantments are data on top of them.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | `mob_experience`, `block_experience`: only data packs use them | `mcitem/effect_run.blood:212`, `item-b` | mcitem agent | low |

## Advancement triggers

`impossible` never happens. Progress is saved.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Statistics (78 custom, 9 kinds)

All count, and they are saved.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## What a player or owner of a server would notice first

| # | What | Status | Owner |
|---|---|---|---|
| 1 | Selectors and scores in name displays are not resolved | waits | mcobject agent |
| 2 | Friendly fire of teams for mobs | waits | lead: to be named |
| 3 | Test instance block: its buttons | missing | mcitem agent |
| 4 | Selectors and scores in names given by loot tables | missing | mcitem agent |
| 5 | Loot conditions about lightning and entity components | waits | mcobject and mcslot agents |
| 6 | Enchantments of data packs that change experience | waits | mcitem agent |
| 7 | Text filtering | missing | network agent |
| 8 | Four `debug/*` packets | missing | nobody |

## Not looked at

World generation, loot tables, recipes, trades, sounds and particles entry by entry: their recorded tests cover them better than reading does. Calcite's `docs/parity/checklist` lists 12289 entries; its categories were used here, its single blocks, items and trades were not gone through.

## Known limits after a fault

- **A chunk whose making throws** (a fault in a data pack, in us, or a saved chunk that cannot be read). Vanilla stops with an error; bmc goes on without it and logs the cause once. The chunks up to 2 away (4 away from one that cannot be read) are missing then, and are neither handed out nor saved, so they are made again after the next start. Those further off are made and saved. If they had put something into a missing one (half a tree at the border, say), that is not put there a second time when it is made at last; and a missing one that is made again puts its own features once more into neighbours that are not finished. So a seam can stay. No cheap cure is known.

## Deliberate differences from vanilla

Only on numbers that no normal game reaches: an operator, a data pack or a damaged world has to set them. In the first three vanilla itself would hang or stall, and staying alive wins; in the last its clock wraps around.

- **Explosions next to a giant `interaction`** (`explosion_exposure` in `mcphys/raycast.blood`). Vanilla sends a line from points all over an entity's box, and an `interaction` may be of any size, so it counts for minutes or for ever. When the lines of one box would pass more than 536,870,912 blocks together, only the part of the box within 16 blocks of the centre counts. The greatest living thing, a ghast of 16 times its size, needs less than that and stays exact.
- **Lines of great length** (`clip_block` in the same file). A line ends after 1,048,576 blocks and then hits nothing. Vanilla walks all of it: a fireball with a damaged `acceleration_power` flies billions of blocks in a tick.
- **Experience at level 477218606** (`mcentity/xp.blood`). The points needed for the next level wrap to 0 there, and vanilla never leaves its loop; bmc divides by 1.
- **The age of a world** (`bmc/saving.blood`). A saved game time is held within ±2^62 when it is loaded, so that sums with it cannot overflow.
