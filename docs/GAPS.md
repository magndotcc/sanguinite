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
| missing | Loot function `set_name`/`set_lore`: selectors and scores in the text are not resolved | `mcitem/scene.blood:263` | mcitem agent | low |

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

## Menus

Not applicable: chests of 1, 2, 4 and 5 rows, which no block of vanilla opens. Every block, vehicle and mount that has a window opens it.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

## Entity types and how they appear

Every type can be in the world and has its own behaviour.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Projectiles don't take over `can_break` of the item they were shot or thrown from (`Projectile.canBreak`), and nobody asks the one a saved projectile brings (`mcspawn/saved_shots.blood` keeps it), so an adventurer's special arrow breaks no pot or chorus flower | `bmc/live_touch.blood`, `Game.striker` | mcuse agent | low |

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

Every one of the 12837 entries of Calcite's `docs/parity/checklist` was held against our recordings, tests and code (24 Dec 18:46 UTC; script `~/.cache/bmc-ws/checklist/section.py`).
"Proven" means that a recorded answer of vanilla or a test of ours comes to this entry, not that every case of it was compared.
Since the evening of 24 Dec an entry with a gap that the running game shows counts as partly missing although its parts are tested; found by the compiler's list of what
the server never reaches (`blood lint --dead --entry bmc.main`) and by `tools/unused/hooks.py`, which lists what the game asks but the server leaves at its default.

| Covered whole by recorded answers (blocks, items, recipes, loot tables) | Proven one by one | Code is there, nothing proves it | Missing or partly missing | Not applicable (the client's, or not in the game) |
|---|---|---|---|---|
| 6577 | 5199 | 70 | 39 | 952 |

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| waits | `/kill` does nothing to an ender dragon, and the fight does not hear of an end crystal killed so | `maps-live/tf`: `bmc/command_life.blood` | checklist agent | medium |
| waits | Whoever puts something into a pot, shelf, bookshelf, lectern or cauldron, or treats a sign, does not hear it; the omens given by a command or a village are not heard by anybody | `maps-live/tf`: `bmc/live_blocks.blood`, `bmc/entity_tick.blood` | checklist agent | high |
| waits | A bed with a solid block over it lets people sleep; who is teleported by command while asleep is not woken first | `maps-live/tf`: `bmc/travel.blood` | checklist agent | medium |
| waits | Autosave does not follow `/tick rate`: at rate 1 it comes after 100 minutes instead of 5 | `maps-live/tf`: `bmc/saving.blood` | checklist agent | medium |
| waits | A furnace that burns already keeps its old recipe after `/reload`; `can_break` and `can_place_on` with `nbt` never fit; a pack's feature `redstone_experiments` does not reach the blocks | `maps-live/tf`: `bmc/packs.blood`, `hands_host.blood`, `game.blood` | checklist agent | low |
| missing | Loot: `set_name` and `set_lore` with `entity` do not look up selectors, scores and data; what block loot asks of who broke the block (tags, scores, data, slots, effects, team) is never true. Only packs do either | `bmc/tile_loot.blood`, `bmc/conditions.blood` | checklist agent | low |
| waits | `mob_visibility` given to a single stack | `mcentity`; the part in `bmc` is with its agent | mcentity agent | low |

There, but unproven: 69 sounds that no test names: each was looked up, and each is played by our code (by name, or out of data or names put together), or is made by the client; the placed feature `dark_oak_checked`.

## Memory: what is left to save

Goals: 30 MB with nobody online, 120 MB with one player. Reached on 24 Dec (`BMC_LTO=full`): 53 idle; with one player 121 on known terrain and 153 on new terrain, a minute after the last chunk. Numbers in `BENCHMARKS.md`, "One player, normal difficulty" and "Memory again". Sizes below come from heap records of the 13:13 and 14:05 states, by who allocated; they are estimates, and some overlap.

| What | MB | Risk | How |
|---|---|---|---|
| One data set for the block entities and the disk threads in place of two compact copies | 1.3 | medium to high | `std.sync.Shared<Dataset>`: read-only, counted. It is linear, so `Formats`, `Work` and every level that holds one become linear, and about 40 places must read inside `Shared.with` |
| The same for the game's own data set | 1.1 more | high | `g.data` is read directly nearly everywhere, and a view can't leave `with`. Not worth it before the rest |
| Structure templates | 1.6 | medium | Keep their block data packed, unpack a template when it is placed. Costs time where structures are made; not measured |
| `mcgen.ClimateList.tree`, two lists | 3.0 | medium | On the hot path of making terrain: only with a measurement of speed |
| Placed features, `mcchunk.read_features` | 2.9 | medium | One list alone has room for 0.5 MB; its slots may be wide |
| `Nature.new` 2.6, other dimensions 2.1, `DiskNeeds` 1.4, `Wires` 1.4, `mcchunk.Facts` twice 1.0, odd shapes twice about 1 | 9 | low to medium | Drop the second copies first. Not worth it: the second table of shapes in `entity_env` (0.4 MB when counted entry by entry; about 40 places in six packages would change) |

These add up to less than the 24 MB that idle is above its goal, so 30 MB also needs less of the program's code in memory.

Idle on 24 Dec, a build from just before the 16:26 merge (no LTO, test-2), 58 MB: heaps 36 (4 of them empty pages, 0.7 cached by threads), own mappings 4, code 11 to 13, thread stacks 1.6, libraries 1.8. The threads' arenas no longer matter: there are two for all of them. Of the code a quiet server uses 0.5 MB in 3 seconds. Tried on 24 Dec: linking the 366 functions that run while nobody plays next to each other (LTO, test-1, three rounds) saved about 0.7 MB in two rounds and 5 in one that did not come again, so it was left out; the trial is in `~/.cache/bmc-ws/size/tw/order`.

After a rush of 3000 logins 16 to 18 MB more stay after ten seconds with the world on a RAM disk, 31 to 33 MB on a busy real disk: the goal of 30 MB is missed there, since player files still wait to be written (`testing/memory.mjs`). About 2 MB are `mcentity.Entities`' lists, which keep the size of the crowd.

**Before leaving anything out of a copy of the data set:** look in the live server for every reader. On 24 Dec a copy without texts broke the checks of commands with loot (`Game.ask_loot`), and no type check saw it.

## Worlds on the disk, and back to vanilla

Checked 24 Dec by `pkg/mcsave/tools`: `played.sh` lets vanilla's own classes load a world played in bmc (three dimensions, structures, a raid, a dragon fight, vehicles with riders, every block entity, players) and write it again: about 6,470 things of 174 to 178 kinds and 4,500 chunks. In vanilla's format there is no difference left (17:21 UTC), nor in the compact one converted back (18:26 UTC). `live_disk.mjs` has a full, read-only, damaged, unreadable and very slow disk under a running server, `live_convert.mjs` the same for `bmc convert`.

| What is missing | State |
|---|---|
| On the way back to vanilla: its reader stays at 512 NBT levels, so it refuses a chunk or player of ours that nests deeper (at most 1100), as it refuses its own (docs/DIFFERENCES.md) | stays |
| Stopping on a very slow disk (0.1 s a write) takes about 13 s in vanilla's format and 8 s in the compact one, after 20 jumps through fresh land | every region file still waits four times, one after the other |
| As in vanilla the exit code is 0 even if saves were lost at the stop; the console says how many | left as it is |
| POI are compared by `VanillaReads.java`, players' statistics and advancements by the goldens of `mcanvil`, not by `played.sh` | |

## Fixed tables that a data pack can change

Looked for on 24 Dec (15:55 UTC) in every package: constants made from vanilla's data packs, and calls of `mcslot.registry_name`/`registry_find`, which know only vanilla's numbers.
Rule for new code: a constant may hold only what vanilla has in code. What is in vanilla's data pack comes from the data set, and its tags are read again by `/reload`.
A pack's entries are sorted between vanilla's (path first, then namespace), so numbers of a data-driven registry are never fixed.

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| partial | The range that a pack gives a sound written out in a block sound set is lost: it is heard as far as any other. The sound itself is heard, and those of mobs' sound variants keep their range | `mcdata` keeps only the name (`sound_type_step_sound`) | nobody | low |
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

## More gaps in data packs

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|
| missing | Dimensions a data pack adds (`data/<namespace>/dimension/*.json`): commands say "Unknown dimension"; the log names each one at the start. A pack that gives one of the three another dimension type under a new name: probably without effect on the running level (from reading, not tried) | `bmc/start.blood` makes exactly three levels; `bmc/dimension.blood` takes a level's name for its type's | mcpack agent, working on it since 24 Dec 17:50 | medium: any pack with a world of its own |
| partial | A dimension type of a pack whose `monster_spawn_light_level` is drawn in another way than evenly (`weighted_list`, `clamped`, `clamped_normal`, `trapezoid`, `biased_to_bottom`, `very_biased_to_bottom`): it is drawn evenly between its least and most, or 0 to 7 when it names none. A plain number and `uniform` are exact, and vanilla uses only those | `bmc/dimension.blood`, `monster_light`; `mcspawn.MonsterLight` knows no other draw | mcpack agent, mobs agent | low |
