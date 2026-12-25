# What is missing for full parity

Everything known to be missing stands in the three tables below, those that players notice first; gone through row by row against the code of 25 Dec 13:00 UTC, with what each owner said of it.
How sure the rest is: see "Calcite's checklist" below, `GOLDENS.md` for the recorded answers of vanilla, and `DIFFERENCES.md` for limits and deliberate differences.
New rows go into the table of who would notice; take a row out when its repair is merged and tested.

### What a player could notice

| Status | What | Where | Owner |
|---|---|---|---|
| partial | A start with big packs takes long, and the first `/locate` stops the game about as long. Candidate 21 on test-spot while it was very busy (upper values): start with Terralith 4.9 s, Trek 14.8 s, Dungeons and Taverns 48 s; first `/locate` 6.4 s, 17 s, and no answer within 60 s. Memory with Trek 1.6 GB, with Nullscape, Terralith and Trek together 3.3 GB. Calcite starts with them in 0.6 to 0.7 s. A repair is written, not merged (13:03) | `bmc/pack_structures.blood`, `Finder.open` | data pack agent |
| partial | A large world of 1.12.2 opens slowly the first time: all chunks up to 9 away are upgraded before the first can be shown. With 640 very dense chunks the first land comes after 6.4 to 6.9 s, 100 of 117 chunks after 7.2 to 7.7 s, with 325 to 331 MB at most (test-1, two runs, 25 Dec; Calcite 28.2 s; before the repairs none within 20 s). A further repair is being tested. The goal is 2 s | the upgrade of one chunk, `mcfix`; shared out by `Store.read_around` in `mcsave/generator.blood` | bmc agent |
| missing | A hopper placed where it already has power is never locked. Repaired, being merged (13:09) | hopper placing | mcphys agent |
| partial | A hopper (or comparator) beside a block that should have a block entity and has none doesn't wake it: a chest that an ocean ruin puts over suspicious gravel, or worlds that other programs wrote. Clicking it, setting it off or naming it in a command does. `mctile` asks since 03:43, the server's side is written and being tested | `missing_tile` in `bmc/tile_side.blood` | mctile agent |
| missing | Who owns a wolf, cat, parrot or another tame animal isn't told how it died | `TamableAnimal.die`; `bmc/pet_deaths.blood`, written, merged as soon as `mcentity` is published | mctravel agent |
| missing | A bobber goes at once when its owner goes to another level. Vanilla's stays while they hold a rod and are within 32 blocks of it by coordinates, whatever the level. Read, not tried | `gave_up` and `tick_hook` in `mcuse/fishing.blood`; vanilla's `FishingHook.shouldStopFishing` | nobody |
| missing | A blow by an arrow, trident or another projectile that lands after its thrower went to another level names nobody: no kill credit, no statistics, no anger at them. Who strikes first and leaves then gets the credit with the mctravel agent's next merge | `mcentity.Damage.cause` is a handle of the same level | nobody |

### What only the owner or an operator of a server could notice

| Status | What | Where | Owner |
|---|---|---|---|
| missing | Chat isn't sent to a text filter: `text-filtering-config` and `text-filtering-version` are read and written, but do nothing. Only a server with such a service of its own notices | `bmc/host.blood` always says it is off | network agent |
| not tested | Worlds somebody really played in | `pkg/bmc/testing/old_content.sh` | bmc agent |
| waits for Blood | `management-server-tls-keystore` with a certificate marked as an authority's (`CA:TRUE`, as `openssl req -x509` makes them): the server doesn't start. Until then make it with `-addext basicConstraints=critical,CA:FALSE` | Blood's `tls` refuses it (`CaAsLeaf`), Java takes it; see `blood-tls-ca-certificate.md` | network agent |
| partial | Clients hear of a world's upgrade (`world/upgrade_started`, `_progress`, `_finished`) only once it is over; vanilla tells them while it works | `mcfix` gives its notices back at the end; `bmc/start.blood` passes them on | network agent |
| missing | `execute on attacker` finds nobody once the attacker is in another level; vanilla for up to 100 ticks. `on owner` and `on origin` come with the mctravel agent's next merge | `mcentity/living.blood` forgets them in the next tick | nobody |
| missing | No console line for the death of a villager or of a mob with a name (`Villager.die`, `LivingEntity.die`) | `bmc/mob_deaths.blood`, written, merged right after the pets' messages | checklist agent |
| missing | Four `debug/*` packets for developer views. A normal client never asks for them, so nobody notices | `.DebugSubscriptionRequest` in `bmc/game.blood` keeps only the tick times | nobody |

### What only a data pack out of the ordinary could bring out

| Status | What | Where | Owner |
|---|---|---|---|
| partial | Dimensions of data packs are levels of their own since 24 Dec 22:01, also with their type written out in the file since 24 Dec 22:24. Tried live in such a level: a day and a night, sleeping, maps, lodestone compasses, a raid, a dragon fight, weather, border, forced chunks, portals. Left: a type written out inside a world preset or in a world's saved settings stops the start with a message (vanilla loads it); more than 120 dimensions are refused (vanilla has no limit). Seen in the real client on 24 Dec: 105 of 105 checks, and 20 of 20 with two players and mobs | `kind_in` in `bmc/generators.blood`; the 120 come from `mcbrain.place_with` | mcpack agent |
| partial | What `/reload` brings for new land waits for a restart. Vanilla (`MinecraftServer.reloadResources`) gives its generator two things at once: the tags of all registries (blocks, fluids, biomes, structures...), and an empty cache of structure templates, so that they are read again. The entries themselves (biomes, features, noise settings) wait for a restart there too. `/place` and `/locate` already use the new ones here. The real repair: make a second `mcchunk.Maker` in the background when tags or templates differ, and let the chunk, disk and map threads, to which one is lent for the server's whole life, change over to it | `load_maker` and `run_threads` in `bmc/start.blood`, `chunk_worker` in `bmc/workers.blood`, `make_with` in `bmc/disk.blood`, `bmc/chart_work.blood` | nobody |
| partial | The range a pack gives a block's sound written out in place: read since 25 Dec 04:39, but not yet heard. Placing blocks waits for the server's side, steps and falls for `mcentity`; both written | `sound_within` in `bmc/live_blocks.blood` | checklist agent, mcentity |
| partial | An enchantment's own crossbow loading sounds: a `mid` sound is never played, and one written out in place isn't heard. Read since 25 Dec 04:36; the server's side is written and waits for `mcentity` | `Game.crossbow_says` in `bmc/entity_gear.blood` | checklist agent, mcentity |
| partial | A `clamped` number inside another `clamped` one, where the inner source lies wholly outside the inner limits and the outer limits move the value again: source 9, limits 2 to 4, inside limits 5 to 10 gives 4 instead of vanilla's 5 | `mcpack` hands entries on as vanilla rewrites them, which loses it; `read_clamped` in `mcgen/providers.blood` can't tell | `mcpack` |
| partial | A structure written out within a structure set (allowed, but it has no name): it takes its turn among the set's others and is never placed, as in vanilla. Vanilla also shapes the land around such a start and then fails to save that chunk; we leave the start out and save the chunk | `mcstruct/starts.blood` | nobody |
| partial | A name repeated within one object of a JSON file or message: `mcpack`'s reader keeps the last one, Gson (which vanilla reads with) refuses the whole object. Where bmc reads an answer about a player's profile this only changes the wording of the kick | `parse_lenient_json`, `put_member` in `mcpack`; `is_map` in `bmc/session.blood` refers to it | nobody |
| partial | A jigsaw in a feature's template whose `final_state` names a property or value the block doesn't have: it counts as the default, vanilla leaves the block out | `learn_finals` in `mcfeat/processors.blood` | nobody |
| missing | Vanilla's two log lines for jigsaws in a feature's template that have no data or data that doesn't read | `mcfeat/processors.blood` | nobody |
| partial | A processor's position test whose `min_dist` is not below `max_dist` counts as left out. Vanilla's constructor throws, and the pack doesn't load | `read_position_test` in `mcfeat/processors.blood` | nobody |

## How it was counted

On 24 Dec every hook, packet, setting, game rule, command, block entity, menu, entity type, item class, effect, trigger and statistic of vanilla was looked up in the server (1,925 things,
`~/.cache/bmc-ws/gaps/`). At 15:01 UTC 44 of them were missing. What had an effect and is still missing is in the tables above; about 30 hooks that keep a harmless default are not.
That count only says that code is there. Whether it does what vanilla does is what the tests are for.

## What nothing runs

Marks at every function and branch of `pkg/bmc` (code of 25 Dec 01:12), counted over the whole suite, all live scripts, the playtest and the bots: **3537 of 3606 functions and 7827 of 9485 branches** were reached. Merges after 01:12 are not in these figures. Of the 1686 places on the list, 213 can't be reached on a healthy server as far as reading shows; most of the others are guards for things that are always there, but that has not been shown for each.

What was not reached, with file and line, is in `~/.cache/bmc-ws/cover/never.tsv`, by agent in `for5/` beside it; `unreachable.md` says which were looked at. `daily.sh` there counts again; `tool/mark.py` sets the marks and `tool/clang.pl` turns them into counters. It runs on the rented machines and needs others in `~/.cache/bmc-ws/hosts` once these are gone.

<!-- Written by hand from here on: section.py puts the checklist behind this line. -->

Limits after a fault and deliberate differences from vanilla: see `DIFFERENCES.md`.

## Calcite's checklist, entry by entry

Every one of the 12837 entries of Calcite's `docs/parity/checklist` was held against our recordings, tests and code (25 Dec 13:21 UTC; script `~/.cache/bmc-ws/checklist/section.py`).
"Proven" means that a recorded answer of vanilla or a test of ours comes to this entry, not that every case of it was compared.
Since the evening of 24 Dec an entry with a gap that the running game shows counts as partly missing although its parts are tested; found by the compiler's list of what
the server never reaches (`blood lint --dead --entry bmc.main`) and by `tools/unused/hooks.py`, which lists what the game asks but the server leaves at its default.

| Covered whole by recorded answers (blocks, items, recipes, loot tables) | Proven one by one | Code is there, nothing proves it | Missing or partly missing | Not applicable (the client's, or not in the game) |
|---|---|---|---|---|
| 6577 | 5683 | 0 | 0 | 577 |

| Status | What | Where | Owner | Seen |
|---|---|---|---|---|

There, but unproven: nothing.

## Memory: what is left to save

Goals: 30 MB with nobody online, 120 MB with one player. Reached on 24 Dec (`BMC_LTO=full`): 53 idle; with one player 121 on known terrain and 153 on new terrain, a minute after the last chunk. Numbers in `BENCHMARKS.md`, "One player, normal difficulty" and "Memory again". Sizes below come from heap records of the 13:13 and 14:05 states, by who allocated; they are estimates, and some overlap.

| What | MB | Risk | How |
|---|---|---|---|
| One data set for the block entities and the disk threads in place of two compact copies | 1.3 | medium to high | `std.sync.Shared<Dataset>`: read-only, counted. It is linear, so `Formats`, `Work` and every level that holds one become linear, and about 40 places must read inside `Shared.with` |
| The same for the game's own data set | 1.1 more | high | `g.data` is read directly nearly everywhere, and a view can't leave `with`. Not worth it before the rest |
| Structure templates | 1.6 | medium | Keep their block data packed, unpack a template when it is placed. Costs time where structures are made; not measured |
| `mcgen.ClimateList.tree`, two lists | 3.0 | medium | On the hot path of making terrain: only with a measurement of speed |
| Placed features, `mcchunk.read_features` | 2.9 | medium | One list alone has room for 0.5 MB; its slots may be wide |
| `Nature.new` 2.6, other dimensions 2.1, `DiskNeeds` 1.4, `Wires` 1.4, `mcchunk.Facts` twice 1.0, odd shapes twice about 1 | 9 | low to medium | Drop the second copies first. Not worth it: the second table of shapes in `entity_env` (0.4 MB when counted entry by entry; about 40 places in six packages would change), and making the four tables by block state (`BlockFacts`, `mcchunk.Facts`, `mcspawn.Book`, `mcmap.Palette`) without spare room: 0.8 MB on paper, but three starts each on test-1 gave 56 against 55 MB idle and 121 against 120 with a player, less than one start differs from the next |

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

### Worlds of older versions

Checked 25 Dec by `pkg/bmc/testing/old_content.sh`: worlds made in the form of 26 data versions from 1.12.2 to 4903, with every block state, 400 kinds of items of 1.12.2 or every item of today, books, maps, banners, shulker boxes, every kind of mob with its equipment, block entities, three dimensions, scores, raids, command storage, boss bars and a player. Each was brought to this version by `--forceUpgrade`, and in a second copy opened, walked through and saved twice; then compared with what vanilla's own fixers make of the same world. The content is written by hand, not taken from a world somebody played in.

Nothing is known that a player loses and vanilla keeps. Six faults found this way were repaired on 25 Dec: the block an enderman of 1.12.2 carries, the block inside a spawn egg for a falling block or TNT, the hearts of a golden apple on the first join, a lead and a suspicious stew's effect of a mob that left with its chunk, and a `LastPlayed` of 0 after a stop before the first tick. All 26 worlds were upgraded and played again with the repairs; ten of them were compared with vanilla again.

Also run live, not only compared (`old_content.sh live`, eight versions from 1.12.2 to 4790, each opened twice): a village whose people keep home, work and trades, sleep in their beds and restock, and redstone saved in the middle of its work (a ring of repeaters, two observers, two hoppers, a piston halfway, a pressed button, a comparator, flowing water), which goes on.

## Fixed tables that a data pack can change

Looked for on 24 Dec (15:55 UTC) in every package: constants made from vanilla's data packs, and calls of `mcslot.registry_name`/`registry_find`, which know only vanilla's numbers.
Rule for new code: a constant may hold only what vanilla has in code. What is in vanilla's data pack comes from the data set, and its tags are read again by `/reload`.
A pack's entries are sorted between vanilla's (path first, then namespace), so numbers of a data-driven registry are never fixed.

Looked at and in order: villager trades, enchantments and their providers, loot, recipes, advancements, paintings, instruments, potions, points of interest, game events, dispenser behaviours, sulfur cube archetypes, damage types, the horns goats lose, sound variants of mobs, the sounds of blocks and the tag `sounds_wooden`, entity type tags, looks of mobs (`mcspawn/looks_data.blood` stands in only for data sets without files), biomes, structures, features.
