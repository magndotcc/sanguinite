# What is missing for full parity

| Updated (UTC) | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| 24 Dec 05:27 | 1896 | 1173 | 530 | 177 | 16 |
| 24 Dec 08:50 | 1906 | 1655 | 156 | 79 | 16 |
| 24 Dec 12:08 | 1914 | 1778 | 59 | 61 | 16 |
| 24 Dec 12:26 | 1916 | 1783 | 62 | 55 | 16 |
| 24 Dec 13:27 (statistics only) | 1916 | 1799 | 46 | 55 | 16 |
| 24 Dec 13:47 | 1919 | 1848 | 12 | 43 | 16 |
| 24 Dec 15:01 | 1925 | 1851 | 14 | 44 | 16 |

State of the live `pkg/bmc` on 24 Dec 2026, 15:01 UTC. Found by reading, not by running: a row says that the code that would do it is not there. The reverse is weaker: "connected" means a caller exists, not that it was tested against vanilla. The recorded tests are in `GOLDENS.md`.

- **missing**: neither in the live server nor in an agent's copy.
- **waits**: written in the copy named under "Where" (`~/.cache/bmc-ws/<name>`) and not merged. Copies count as they were at that time.
- **Seen**: whether players notice it: high, medium, low.
- Owners were given by the lead on 24 Dec. "nobody" has none yet.

## Totals

| Area | Looked at | Connected | Waits for a merge | Missing | Not applicable |
|---|---|---|---|---|---|
| Hook methods of the packages, implemented by `bmc` | 970 | 922 | 12 | 36 | 0 |
| Serverbound play packets | 69 | 69 | 0 | 0 | 0 |
| Clientbound play packets | 145 | 132 | 0 | 4 | 9 |
| `server.properties` | 73 | 69 | 0 | 2 | 2 |
| Game rules | 59 | 59 | 0 | 0 | 0 |
| Commands | 94 | 94 | 0 | 0 | 0 |
| Block entities | 49 | 47 | 0 | 2 | 0 |
| Menus | 26 | 22 | 0 | 0 | 4 |
| Entity types and how they appear | 163 | 163 | 0 | 0 | 0 |
| Item classes and their use | 64 | 64 | 0 | 0 | 0 |
| Status effects | 41 | 41 | 0 | 0 | 0 |
| Enchantment effect functions (`mcitem.EffectBook`) | 27 | 27 | 0 | 0 | 0 |
| Advancement triggers | 58 | 57 | 0 | 0 | 1 |
| Statistics (78 custom, 9 kinds) | 87 | 87 | 0 | 0 | 0 |
| **All** | **1925** | **1851** | **14** | **44** | **16** |

One gap can count in two areas: a packet and the hook behind it, for example. The rows below group items, so there are fewer of them.

## Hook methods of the packages, implemented by `bmc`

A hook that keeps its default does nothing or gives a fixed value. About 30 of the 36 are harmless defaults (the drawing helpers of `mcblock.World`, text helpers of `mcexec.Reading`). Connected in another way, so counted as such: `check_brushing` (`bmc/ticking.blood`), `run_command` of command blocks (`bmc/command_blocks.blood`), and resolved text in signs, lecterns and books, three hooks (`bmc/texts.blood`, `bmc/books.blood`). Not counted: `mctile.Workshop` and `mctile.Mobs`, 80 hooks into which `mctile.Level` is being split. The full list: `python3 ~/.cache/bmc-ws/gaps/cross.py`. Rows here are those with an effect.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Conditions of advancements that ask for command storage find none while a command runs (teams and scores are lent, `swap_scores`; storage is not) | `bmc/conditions.blood`, `stored` | mcitem agent with the mcexec agent | low |
| missing | Loot function `set_name`/`set_lore`: selectors and scores in the text are not resolved | `mcitem/scene.blood:263` | mcitem agent | low |
| waits | Whether mobs that care know who broke a leash knot is not tested; for paintings, frames and armor stands they do | `mcbrain/host.blood:140`, `brains` | brains agent | low |

## Serverbound play packets

Match in `bmc/game.blood:406`, keep-alive in `game.blood` beside it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Clientbound play packets

Not applicable: vanilla itself never sends these in play (`cookie_request`, `store_cookie`, `ping`, `tab_list`, `delete_chat`, `custom_chat_completions`, `custom_report_details`) or only by developer commands (`start_configuration`, `resource_pack_pop`).

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Four `debug/*` packets for developer views; as far as read, a normal client never asks for them | `bmc/game.blood:476` | nobody | low |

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

Counted by command. All parse. `/test` runs tests since the merge of `item-b`.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Block entities

All 49 kinds load, save and tick through `mctile`; counted here is whether what they do reaches the world. "Missing" counts kinds where a part is missing.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Block transformers a data pack defines itself: dispensers (`transform_block`) know only axe, shovel, hoe and honeycomb | `bmc/dispensers.blood`, `dispense_as` | checklist agent, then mcblock agent | low |
| missing | A hopper that finds no room does not tell the comparators at the container it tries to take from (machine 363 of `works_tests.blood`; the other 407 match vanilla) | `mctile`, `pull_in` | mctile agent, being written | low |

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

Found by playing (`fortress`, build 13b, 24 Dec): a potion that is drunk shows one tick too little, fire resistance 3599 instead of 3600. `Game.tick_body` in `bmc/hands.blood` runs `mcuse.tick_use` before `mcentity.player_tick`; vanilla uses the item up after the effects have ticked. Open, mcuse agent (told 24 Dec). Not in the totals: the code is there, its order is wrong.

## Enchantment effect functions (`mcitem.EffectBook`)

Counted by the functions of `mcitem/effect_run.blood` that the server or `mcuse` calls. The 43 enchantments are data on top of them.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | `explode` with `offset`, `create_fire` or `damage_type`, `summon_entity` with `join_team`, and perhaps `replace_block`: only data packs use them | `mcitem/effect_run.blood`, `bmc/hands_magic.blood` | mcitem agent (told 24 Dec 15:17) | low |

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
| 5 | Selectors and scores in names given by loot tables | missing | mcitem agent |
| 8 | Text filtering | missing | network agent |
| 9 | Four `debug/*` packets | missing | nobody |

## What nothing runs

Marks at every function and branch of `pkg/bmc` (code of 24 Dec 13:27), counted over the whole suite, all live scripts, the playtest and the bots: **2910 of 3225 functions and 5423 of 7931 branches** were reached. Merges after 13:27 are not in these figures.

What was not reached, with file and line, is in `~/.cache/bmc-ws/cover/never-final.tsv`, by agent in `for/` beside it. `daily.sh` there counts again; `tool/mark.py` sets the marks and `tool/clang.pl` turns them into counters. It runs on the rented machines and needs others in `~/.cache/bmc-ws/hosts` once these are gone.

## Not looked at

World generation, loot tables, recipes, trades, sounds and particles entry by entry: their recorded tests cover them better than reading does. Calcite's `docs/parity/checklist` lists 12289 entries; its categories were used here, its single blocks, items and trades were not gone through.

<!-- Written by hand from here on: mk.py keeps it. Add your notes below. -->

Limits after a fault and deliberate differences from vanilla: see `DIFFERENCES.md`.

## Calcite's checklist, entry by entry

Every one of the 12837 entries of Calcite's `docs/parity/checklist` was held against our recordings, tests and code (24 Dec 17:13 UTC; script `~/.cache/bmc-ws/checklist/section.py`).
"Proven" means that a recorded answer of vanilla or a test of ours comes to this entry, not that every case of it was compared.

| Covered whole by recorded answers (blocks, items, recipes, loot tables) | Proven one by one | Code is there, nothing proves it | Missing or partly missing | Not applicable (the client's, or not in the game) |
|---|---|---|---|---|
| 6577 | 5217 | 76 | 15 | 952 |

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | Dust under who lands after a blow with a mace; smoke and scent of a brown mooshroom that is fed flowers | `maps-live/dust`, `maps-live/mace` | checklist agent | medium |
| waits | Particles of entities (landing dust, bubble columns, powder snow, children that grow, shulker bullets, trampled eggs): made by `mcentity`, not sent yet | `maps-live/dust` | checklist agent | medium |
| waits | `block_transformer` given to a single stack; roots dug out of rooted dirt fly off the clicked side; who opens a door or gate is the source of its vibration | `maps-live/dust`, `maps-live/mace` | checklist agent | low |
| waits | `mob_visibility` given to a single stack | `mcentity`; the part in `bmc` is with its agent | mcentity agent | low |

There, but unproven: 74 sounds that no test names: each was looked up, and each is played by our code (by name, or out of data or names put together), or is made by the client; the goal `DefendVillageTargetGoal` (iron golems against who harms villagers); the placed feature `dark_oak_checked`.

## Memory: what is left to save

Goals: 30 MB with nobody online, 120 MB with one player. Reached on 24 Dec (`BMC_LTO=full`): 53 idle; with one player 121 on known terrain and 153 on new terrain, a minute after the last chunk. Numbers in `BENCHMARKS.md`, "One player, normal difficulty" and "Memory again". Sizes below come from heap records of the 13:13 and 14:05 states, by who allocated; they are estimates, and some overlap.

| What | MB | Risk | How |
|---|---|---|---|
| Buffers of the save thread after its last save | 1.7 | low | Free them when nothing waits |
| One data set for the block entities and the disk threads in place of two compact copies | 1.3 | medium to high | `std.sync.Shared<Dataset>`: read-only, counted. It is linear, so `Formats`, `Work` and every level that holds one become linear, and about 40 places must read inside `Shared.with` |
| The same for the game's own data set | 1.1 more | high | `g.data` is read directly nearly everywhere, and a view can't leave `with`. Not worth it before the rest |
| Structure templates | 1.6 | medium | Keep their block data packed, unpack a template when it is placed. Costs time where structures are made; not measured |
| `mcgen.ClimateList.tree`, two lists | 3.0 | medium | On the hot path of making terrain: only with a measurement of speed |
| Placed features, `mcchunk.read_features` | 2.9 | medium | One list alone has room for 0.5 MB; its slots may be wide |
| `Nature.new` 2.6, other dimensions 2.1, `entity_env` with a second table of states 1.6, `DiskNeeds` 1.4, `Wires` 1.4, `mcchunk.Facts` twice 1.0, odd shapes twice about 1 | 11 | low to medium | Drop the second copies first |

These add up to less than the 24 MB that idle is above its goal, so 30 MB also needs less of the program's code in memory.

Idle on 24 Dec, a build from just before the 16:26 merge (no LTO, test-2), 58 MB: heaps 36 (4 of them empty pages, 0.7 cached by threads), own mappings 4, code 11 to 13, thread stacks 1.6, libraries 1.8. The threads' arenas no longer matter: there are two for all of them. Of the code a quiet server uses 0.5 MB in 3 seconds; the rest is there because the system maps 64 KB around every page that is used. Functions of the quiet tick next to each other in the program would save most of it.

After a rush of 3000 logins 16 to 18 MB more stay after ten seconds with the world on a RAM disk, 31 to 33 MB on a busy real disk: the goal of 30 MB is missed there, since player files still wait to be written (`testing/memory.mjs`). About 2 MB are `mcentity.Entities`' lists, which keep the size of the crowd.

**Before leaving anything out of a copy of the data set:** look in the live server for every reader. On 24 Dec a copy without texts broke the checks of commands with loot (`Game.ask_loot`), and no type check saw it.

## Worlds on the disk, and back to vanilla

Checked 24 Dec by `pkg/mcsave/tools`: `played.sh` lets vanilla's own classes load a world played in bmc (three dimensions, structures, a raid, a dragon fight, vehicles with riders, every block entity, players) and write it again: about 6,470 things of 178 kinds and 4,500 chunks, in vanilla's format and in the compact one converted back. `live_disk.mjs` has a full, read-only, damaged, unreadable and very slow disk under a running server, `live_convert.mjs` the same for `bmc convert`.

| What is missing | State |
|---|---|
| Entities made with the land have no UUID while their chunk is unfinished. Killed at the wrong moment, a chest minecart can come twice | with the mcgen agent |
| On the way back to vanilla: its reader stays at 512 NBT levels, so it refuses a chunk or player of ours that nests deeper (at most 1100), as it refuses its own (docs/DIFFERENCES.md) | stays |
| A very slow disk (0.1 s a write): reading waits behind writing, `/forceload` can stand for a minute | repair written, being tested |
| As in vanilla the exit code is 0 even if saves were lost at the stop; the console says how many | left as it is |
| POI are compared by `VanillaReads.java`, players' statistics and advancements by the goldens of `mcanvil`, not by `played.sh` | |

## Fixed tables that a data pack can change

Looked for on 24 Dec (15:55 UTC) in every package: constants made from vanilla's data packs, and calls of `mcslot.registry_name`/`registry_find`, which know only vanilla's numbers.
Rule for new code: a constant may hold only what vanilla has in code. What is in vanilla's data pack comes from the data set, and its tags are read again by `/reload`.
A pack's entries are sorted between vanilla's (path first, then namespace), so numbers of a data-driven registry are never fixed.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Jukebox songs: length and comparator signal come from vanilla's list, by vanilla's numbers. A pack's own disc plays nothing | `mctile/songs.blood`, `tables.blood` `SONGS` | mctile agent | medium |
| missing | Trial spawner configurations: vanilla's 28, as text. A pack's own name is refused, a changed one ignored | `mctile/trial.blood`, `tables.blood` `TRIAL_CONFIGS` | mctile agent | medium |
| partial | A sound that a pack's sound variant or block sound set writes out (`{sound_id: ..}`) in place of a registered name: silent for mobs' voices and steps, and a range of its own is lost | `mcentity` `WorldEvent.Sound` carries a registry number | nobody | low |
| missing | `block_transformer` (axes, shovels, hoes, honeycomb): the entries are not read from the data set. A pack's own does nothing, a changed one of vanilla's still acts as vanilla's, for tools and dispensers alike. The `block_transformer` a single stack names (merge pending) is looked up among vanilla's four only | `mcblock/tools.blood`; `mcuse/using_on.blood` `transforms` | checklist agent, next | low |

Looked at and in order: villager trades, enchantments and their providers, loot, recipes, advancements, paintings, instruments, potions, points of interest, game events, dispenser behaviours, sulfur cube archetypes, damage types, the horns goats lose, sound variants of mobs, the sounds of blocks and the tag `sounds_wooden`, entity type tags, looks of mobs (`mcspawn/looks_data.blood` stands in only for data sets without files), biomes, structures, features.

## More gaps in commands

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| partial | `/place feature` with a feature written out: a byte (`1b`) given for a whole number is taken for `true`, and the feature refused | `bmc/command_places.blood`, `feature_text` | mcexec agent | low |
| partial | Loot written in a command that does not fit its place works as in vanilla, but vanilla's line in the log is missing | `bmc/command_world.blood`, `loot_fits` | mcexec agent | low |

## More gaps in the management server

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits for Blood | `management-server-tls-keystore` with a certificate marked as an authority's (`CA:TRUE`, as `openssl req -x509` makes them): the server doesn't start. Until then make it with `-addext basicConstraints=critical,CA:FALSE` | Blood's `tls` refuses it (`CaAsLeaf`), Java takes it; see `blood-tls-ca-certificate.md` | network agent | low |
| partial | Clients hear of a world's upgrade (`world/upgrade_started`, `_progress`, `_finished`) only once it is over; vanilla tells them while it works | `mcfix` gives its notices back at the end; `bmc/start.blood` passes them on | network agent | low |
