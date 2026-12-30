# What is missing for full parity

Everything known to be missing stands in the three tables below, those that players notice first; gone through row by row against the code of 25 Dec, with what each owner said of it. They tell the state of candidate 23, the last version of 25 Dec (taken 15:09:40 UTC); what was merged after it stands below the tables.
How sure the rest is: see "Calcite's checklist" below, `GOLDENS.md` for the recorded answers of vanilla, and `DIFFERENCES.md` for limits and deliberate differences.
New rows go into the table of who would notice; take a row out when its repair is merged and tested.

### What a player could notice

| Status | What | Where | Owner |
|---|---|---|---|
| partial | A start with packs that bring very many templates still takes somewhat longer than Calcite's (0.5 to 1.1 s with Dungeons and Taverns, test-spot, 25 Dec; not measured again beside it). The whole server, version 28 against the build with the repair, three rounds by turns (home-host, 28 Dec): Dungeons and Taverns 18.4 to 19.7 s before, 1.8 to 2.2 s now, at most 1,343 MB before, 726 MB now; Trek 2.7 s before, 0.9 s now, 301 to 391 MB before, 249 to 265 MB now; no packs 0.21 to 0.27 s in both. The cause was a second, whole unpacking of templates that no feature names: a text `_structures` anywhere counted as naming them, and that pack's namespace is `nova_structures`. What is left: unpacking all templates once, on all threads (0.4 to 1.3 s), and making the library with them on one (0.5 to 0.6 s) | `bmc/pack_templates.blood`, `unpack_together`; `mcstruct/packs.blood`, `with_templates` | nobody |
| partial | Opening a large world of 1.12.2 for the first time: the goal of 2 s for the first land is reached where the land stays as it is, and not where it falls apart. 625 dense chunks, client with view distance 4, version 28 against the build with the repairs, three rounds by turns (home-host, 28 Dec): with blocks that keep standing the first land came after 4.5 to 4.8 s, now 1.8 to 2.0 s; all 83 or so chunks after 6.1 to 6.5 s, now 3.0 to 3.2 s; at most 179 to 183 MB, now 183 to 187 MB. With random blocks (doors, tall plants, banners without anything under them) the first land came after 9.8 to 10.6 s, now 3.2 to 3.6 s, and then each tick takes up to 5 to 9 s, with seven chunks sent after each: 43 chunks had dropped 96,446 items, which also take the memory (718 MB then, 2,075 MB after 45 s and 80 chunks). That is no fault of the upgrade: of 3 by 3 such chunks Mojang's own server drops the same kinds in the same numbers (4,084 and 4,104 items, ours 4,053 and 4,088, half a minute after the last land). Its first land came after 38 to 41 s. Real worlds hardly look like that; ticks with some 100,000 items are the gap that is left. Measured with `~/.cache/bmc-ws/w29/upgrades/live/more.mjs` (`CALM=all` for the first world) | what items cost each tick, `bmc` and `mcentity` | nobody |
| partial | In candidate 23 only: killed by an arrow, shulker bullet or splash potion that nobody alive fired (a dispenser's, or its shooter is gone), the death message shows its raw template, such as `%1$s was shot by %2$s`. 16 causes tried live on 25 Dec, the others read right | repaired after it, see "Merged after candidate 23" | players' life agent |
| partial | Sky light one step too dark on 3 blocks at a chunk border, once in 2,448 unseen test worlds: void 640 high, chunks going and coming for 90 rounds, seed 7013, at 47 128 69. The chunk came back right, the chunk beside it (without a layer there) was missing, and the light was taken away when another chunk came. Which comparison starts that isn't known. The same before the repair of 29 Dec; vanilla's rules, counted with our engine and not run on vanilla's own, leave 673 other blocks wrong in that world | `light_give_back` in `mcworld/light_run.blood`; remembering the whole side of the chunk instead of its corner didn't help. `lh_play(0, 2, 7013, true, false, false, true, ..)` in `light_histories_tests.blood` | nobody |
| deliberate | Block entities' numbers and scheduled ticks in the files are those of the last save of all. Vanilla also saves a chunk by itself at most every 10 s, and counting down marks no chunk, so after a crash its file may hold older ones (hopper cooldowns, cooking times, a moving block's progress) | `saveChunksEagerly`; seen side by side on 29 Dec | mcsave |
| partial | After a start, or when land is loaded again, chunks tick from the first tick on; vanilla's a tick later than the game time runs. Everything in them alike, so nothing shifts against anything else | seen side by side on 29 Dec: TNT 69 against 70, hoppers, campfires, pistons | mcchunk |
| partial | When the only player leaves a crowd of 10,000 entities, the server is silent for 144 to 151 ms, Mojang's for 44 to 87 once it is warm (29 Dec, three rounds by turns; before the repair 3.5 s). Each one that leaves is copied when it is taken out, copied back to be written and copied again. A version without the last two copies passed the packages' tests, but in five runs the whole server's tests did not finish within 40 to 90 minutes, for a reason not found | `EntityStore.put` and `take_known` in `bmc/entity_moves.blood`, `Game.save_absent` in `bmc/entity_saving.blood` | crowds |

### What only the owner or an operator of a server could notice

| Status | What | Where | Owner |
|---|---|---|---|
| missing | A server killed (or a power cut) in the middle of a save under load can lose or double items: a chunk and the player or neighbour that belong together come from different saves. 14 of 283 kills in the middle of a save (vanilla's format 11 of 140, the compact one 3 of 143), in other rounds 8 to 9 of 100; a normal stop loses nothing. Vanilla has the same gap and a wider one: it writes a changed chunk soon and its players only at the next autosave (49 of 55 kills at random moments, bmc 0 of 102; see `DIFFERENCES.md`, "When files are written"). A note of what a save is about to write brought it to 0 of 280, but isn't in: in a review it could bring a mob back after vanilla or an older bmc had run in between, and write over a restored backup. It needs: the note tied to this run of the world; a read error at the start that refuses the start and keeps the note; no note when anything can't be noted; `.mcc` files moved in only after it; only its own files deleted; `bmc convert` that knows it | the finished part with its tests and `REVIEW.md` in `~/.cache/bmc-ws/kept-joint-note/`, `mcsave`, `mcstore` | mcanvil agent |
| partial | The text filter works with `text-filtering-version` 0. Version 1 asks a service of Microsoft's after a login there with a certificate; it can't be tried here, so the server warns and doesn't filter. | `filter_choice` in `mcconf/text_filter.blood` | nobody |
| not tested | Worlds somebody really played in | `pkg/bmc/testing/old_content.sh` | bmc agent |
| waits for Blood | `management-server-tls-keystore` with a certificate marked as an authority's (`CA:TRUE`, as `openssl req -x509` makes them): the server doesn't start. Until then make it with `-addext basicConstraints=critical,CA:FALSE` | Blood's `tls` refuses it (`CaAsLeaf`), Java takes it; see `blood-tls-ca-certificate.md` | network agent |
| partial | Whoever is meant in one level and is in another is found there since 28 Dec (`bmc/far_owners.blood`; not tried live); since 29 Dec also by conditions about a victim, and by mobs that were after a player who changes level. Left: owners that aren't players and whose chunk is loaded later are found up to a second late; effects that a data pack's enchantment gives to an attacker in another level don't reach them (harm and healing do). A tamed wolf doesn't join its owner's fight in another level in vanilla either (`hasLineOfSight`) | `bmc/far_owners.blood`, `mcentity/aside.blood` | nobody |
| partial | Big changes with high walls still take several ticks, though no longer many seconds: 48 long and 380 high in mcblock's bench on home-host (28 Dec) `/fill` 0.5 s instead of 4.1 s, `/clone` 0.6 s, `/fill ... destroy` over another such wall 1.6 s. Filters and `/place` go the short way too since 29 Dec; their time wasn't measured | `begin_area` in `mcblock/posts.blood`, called by `cmd_fill`, `cmd_clone` and `put_cells` | mcblock agent |
| partial | Debug views that a normal client never asks for: eight of the fifteen are not told: bees, brains, goals, paths, blocks an entity passes through, neighbour updates, directions of redstone and the reach of listeners. Structures, raids, hives, points of interest, villages, breezes and game events are | `bmc/debug_views.blood`; `mcentity`, `mcbrain`, `mcphys` and `mcblock` keep the rest to themselves or don't note it | nobody |
| missing | Nothing is suggested inside SNBT (`{`, a component's value, a text or its style). No command has such an argument beside one for which the game's own client asks the server, so only another client can notice; everything else is compared with Mojang's server by `command_completions_tests.blood`, where one recorded question waits for this (`WAITS_FOR_MCNBT`) | `suggest_arguments.blood` in `mccommand`; `mcnbt`'s reader would have to say what it expects | nobody |

### What only a data pack out of the ordinary could bring out

| Status | What | Where | Owner |
|---|---|---|---|
| partial | Dimensions of data packs are levels of their own since 24 Dec 22:01, also with their type written out in the file since 24 Dec 22:24, in a world preset or in a world's saved settings since 28 Dec (the last two not tried live). Tried live in such a level: a day and a night, sleeping, maps, lodestone compasses, a raid, a dragon fight, weather, border, forced chunks, portals. Left: more than 120 dimensions are refused (vanilla has no limit). Seen in the real client on 24 Dec: 105 of 105 checks, and 20 of 20 with two players and mobs | The 120 come from `mcbrain.place_with` | mcpack agent |
| partial | The reward *function* of an advancement runs right after the click or dug block that earned it (since 29 Dec; before the player's next packet), not in the middle of it: what the rest of the click does, such as taking the block out of the hand, is done already when a pack looks. For what the world's own tick earns it still runs at the end of the tick. In the middle it could move, kill or take away what the code in hand still holds by its place in a list, which would stop the server. Statistics, criteria and other rewards come in vanilla's order since 28 Dec | `Game.run_rewards` in `bmc/advances.blood` | nobody |

### Merged after candidate 24

These are in `pkg/`, but not in that version; for candidate 24 they still count as missing.

| Since (25 Dec, UTC) | What | Where |
|---|---|---|
| 16:20:12 | A villager that opens or closes a door, and everybody on their way there, looks for its path again at once and not a turn later: it then closes doors behind it in vanilla's tick | `after_turn` in `bmc/entity_world.blood`, `doors` in `mcbrain/common_acts.blood` |
| 16:17 | Sniffers that burn or stand in water find ways through water; wardens' ways don't count height; whoever wades in lava keeps to its way | `seeker_of`, `surface_y` in `mcentity/nav.blood` |
| 16:17 | At bedtime a villager goes to its bed and not first to an item lying about | order of behaviours in `mcbrain/plan.blood` |
| 16:17 | Frogs and others that look for land from the water take soul sand and mud as a shore too | `finds_land` in `mcbrain/swim.blood` |
| 16:17 | Zombie reinforcements judge the room by their own height, not the caller's: they also come into scaffolding below | `reinforce` in `mcentity/spawners.blood` |
| 16:17 | Small ones: a sniffer that stops digging where it is tight is moved before it walks; love ends in the tick a child grows up; a loaded warden finds those it hates after up to two seconds; one that has dug itself in pushes its neighbours a last time | `mcentity/living.blood`, `mob.blood`, `mcbrain/saved.blood`, `warden.blood` |

### Merged after candidate 23

These are in `pkg/`, but not in that version; for candidate 23 they still count as missing.

| Since (25 Dec, UTC) | What | Where |
|---|---|---|
| 16:17:35 | Only packets that vanilla's handlers accept count against `player-idle-timeout`: none while the client is loading (but swinging, menus, commands and chat), no slot outside 0 to 8, no click out of reach, no attack by a spectator, no chat while it is hidden. And a test of what `entity-broadcast-range-percentage` does | `Game.shows_life` in `bmc/game.blood`, `bmc/idle_range_tests.blood` |
| 15:55 | While a `/locate` is searched, the next commands of whoever typed it wait, so that their answers come in order, as in vanilla | `bmc/command_looks.blood` |
| 15:47:08 | An arrow, shulker bullet or splash potion that nobody alive fired is named in the death message, instead of the raw template | `Game.struck_with` in `bmc/combat.blood` |
| 15:47:08 | What strikes after its thrower went to another level is theirs: kill credit, statistics, drops for players only, their name in death messages and on the console | `bmc/far_owners.blood` |
| 15:19:30 | The console says how villagers and mobs with a name died, as vanilla's does (`Villager.die`, `LivingEntity.die`) | `bmc/mob_deaths.blood` |
| 15:12:59 | The lists of changed blocks for each chunk stay short even when the same places change again and again | `note_change`, test "high walls: a list of changes keeps each of them and stays short" |
| 15:14:57 | Statistics of washing something in a cauldron are counted before its water changes, as in vanilla | `count_wash` in `mcuse/cauldrons.blood` |
| 15:52:34 | A rider's client hears that it got off before it hears of the new place, as in vanilla; and a client that confirms a `/tp` within the same tick isn't sent there a second time | `tell_got_off` in `bmc/live_riding.blood`, `teleport_by` in `bmc/command_effects.blood` |
| 16:25:16 | Riders hear of their mount's effects: when they get on, when one changes, every 30 s, when it ends and when they get off. Tested with effects given by command; a first form of the test, with the effect in the summoned horse's own data (`active_effects`), failed at getting on, and why was not found out; on the real server a horse summoned that way has the effect (`data get`, 16:30). Not tried with a real client | `tell_mount_effects` in `bmc/live_riding.blood` |

## How it was counted

On 24 Dec every hook, packet, setting, game rule, command, block entity, menu, entity type, item class, effect, trigger and statistic of vanilla was looked up in the server (1,925 things,
`~/.cache/bmc-ws/gaps/`). At 15:01 UTC 44 of them were missing. What had an effect and is still missing is in the tables above; about 30 hooks that keep a harmless default are not.
That count only says that code is there. Whether it does what vanilla does is what the tests are for.

## What nothing runs

Marks at every function and branch of `pkg/bmc` (code of 25 Dec 12:55), counted over the whole suite, all live scripts, the playtest and the bots: **3590 of 3641 functions and 8004 of 9591 branches** were reached. Merges after 12:55 are not in these figures. Of the 1630 places on the list, 211 can't be reached on a healthy server as far as reading shows; most of the others are guards for things that are always there, but that has not been shown for each.

What was not reached, with file and line, is in `~/.cache/bmc-ws/cover/never.tsv`, by agent in `for5/` beside it (what is new since the count of 01:12 in `for6/`); `unreachable.md` says which were looked at. `daily.sh` there counts again; `tool/mark.py` sets the marks and `tool/clang.pl` turns them into counters. It runs on the rented machines and needs others in `~/.cache/bmc-ws/hosts` once these are gone.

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

**One player flying over new land (30 Dec; the table of 25 Dec, 690 MB at the end of a flight, is out of date).** Resident MB of the whole server, version 31, on home-host, one run each:

| Version 31 | Chunks | Peak | End of flight | Standing 8 s | 12 s after they left | On the disk |
|---|---|---|---|---|---|---|
| View 10, out for 45 s at 120 blocks a second (it kept up, 171 chunks a second) | 8,224 | 367 | 367 | 316 | 159 | 117 |
| View 10, 15 s out and 15 s back | 5,625 | 311 | 312 | 213 | 113 | 44 |
| View 32, waiting until all is there (209 chunks a second) | 3,725 | 627 | | 475 | 137 | 58 |

Of the 367 about 75 MB grew with the way flown: half-made chunks, which stayed until there were 8,192. Since 30 Dec (`Limits.spare`, `Planner.room` in `mcchunk/planner.blood`) those above 512 are saved when there is nothing else to do, and above 2,048 and 4 for each chunk still wanted before others are made. **Measured only without a server so far**: planner, 6 makers and the store (vanilla's format) on bench-host, MB of heap in use, before and after:

| | Chunks a second (median) | Processor, s | Most | At the end | Standing 6.5 s | MB written |
|---|---|---|---|---|---|---|
| Flight at 168 chunks a second, 4,200 chunks (2 runs each) | 168, 168 | 25.1, 24.7 | 172, 122 | 174, 119 | 114, 62 | 62.9, 66.7 |
| Flight as fast as it goes, 7,980 chunks (2 runs each) | 1,268, 1,184 | 40.5, 41.4 | 347, 336 | 305, 266 | 178, 79 | not measured |
| View 33 filled as fast as it goes, 4,489 chunks (8 runs each) | 1,119, 1,095 | 25.6, 25.7 | 246, 247 | 214, 195 | 87, 63 | 64.9, 65.0 |

With room for only 1,024 and 4 for each wanted while busy, filling a view took about 11 % more processor time. **Left:** the working room of the makers, most of what a short flight or a wide view needs. Fewer chunks with a number for each block at once (`Limits.raw` 128 in place of 256) saved about 30 MB at the peak, but the flight's median fell from 1,414 to 991 chunks a second (6 runs each, noisy), so it was left out. For the whole server before and after: `~/.cache/bmc-ws/w29/flight/tool/compare.sh OLD NEW`.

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

Candidate 21 and every program built from packages between 25 Dec 03:54:50 and 14:01:26 UTC lets nobody join worlds of 1.16.5 or 1.21.4 whose structures are switched off ("its biomes have to be made again, for which there is no generator"); repaired in `disk.blood`, `old_worlds.mjs` passes 3/3 with structures off and on. `old_content.sh` was last run in full before that change.

Also run live, not only compared (`old_content.sh live`, eight versions from 1.12.2 to 4790, each opened twice): a village whose people keep home, work and trades, sleep in their beds and restock, and redstone saved in the middle of its work (a ring of repeaters, two observers, two hoppers, a piston halfway, a pressed button, a comparator, flowing water), which goes on.

## Light that differs from a fresh calculation, as in vanilla

These are vanilla's.

Checked 25 Dec (14:27 UTC) with eight random worlds (overworld, Nether, a dimension 640 blocks high, the End; about 32,000 commands, restarts and kills), each saved light value held against what vanilla's own classes make of the blocks alone:

- **An old shadow in empty air.** A saved layer of sky light with no block in the sections around it isn't claimed by the engine when its chunk is loaded: no change of light reaches it, yet it is saved again and sent to clients, and holds once a block is set near it. Vanilla's own engine, run on such a case, does the same (`LayerLightSectionStorage.queuedSections`), so bmc leaves it. A repair is easy (drop such layers once all eight neighbours are there) should it ever be wanted. 9 of the 926 chunks below have whole layers of this kind.
- **Borders of chunks that were never in the world side by side.** A finished chunk is saved with the light it has; whether it fits the one beside it is looked at when both are loaded (`LiveWorld.join_light`). Until then such a border may be a level or more too dark in the file. Nobody in the game sees it, only a tool that reads the files, or vanilla opening the world. 926 of the chunks that differed in these worlds (at most 12 of a kind from each) were loaded again. One after another with the game running, 836 became right; the other 90, loaded together with time standing still, did too but for 10: the 9 above and the next one.
- **A block with a flat underside in the lowest row of a section** (slab, stonecutter) lets the sky through when the section below holds only air while the chunk is read (`ChunkSkyLightSources.findLowestSourceY`). Set a block in that section later, and a fresh calculation says otherwise than the light in the world, which stays. Read the chunk again and set a block in that column, and the light goes up to it, in vanilla's engine too (histories 701, 3004 and 3023 below: the same number of blocks). One chunk, 59 places one level too bright; the place fits this, the history of it was not run through vanilla.
- **A moving piston without its block entity** is what `/clone` of one leaves, by vanilla's code too (`MovingPistonBlock.newBlockEntity` gives none). One was found in these worlds; that it came from a `/clone` is likely, not proven.

### Light where chunks come and go (repaired 25 and 29 Dec)
Random histories: 5 by 5 chunks that come in any order, or go and come back over 90 rounds, while blocks are set. `mcworld/light_histories_tests.blood` plays them as `LiveWorld` does and holds every light value at the
end against vanilla's rule for that block; the counts are the same as through `LiveWorld` and `mcsave.Store` itself. "Ours": wrong in a place where neither a world that nothing leaves nor a fresh calculation is.

| Worlds (29 and 30 Dec, bench-host); seeds from 3001, with which faults were found | Played | Wrong before, of them ours | Wrong now, of them ours |
|---|---|---|---|
| Chunks go and come back, all lands | 288 | 11, 3 | 5, 0 |
| Fresh land, all lands | 960 | 3, 1 | 2, 0 |
| Fresh land, hollows 640 high | 600 | 1, 1 | 0, 0 |
| Fresh land, void 640 high | 600 | 22, 13 | 9, 0 |
| **Seeds from 7001, unseen until the repair was done:** go and come back, all lands | 288 | 5, 3 | 2, 1 |
| Fresh land, all lands | 960 | 3, 3 | 0, 0 |
| Fresh land, hollows 640 high | 600 | 2, 2 | 0, 0 |
| Fresh land, void 640 high | 600 | 16, 11 | 6, 0 |

- What was ours: light in a corner taken away while a third chunk was missing and not given back over sections without a layer; light in such a gap that changed while the chunk beside it was away; right light
  under a slab raised when two chunks were joined; a hole dug beside a missing chunk that stayed dark when it came, in ordinary caves too; layers dropped while a missing chunk might have needed them.
- What is left is vanilla's: histories 104, 601 and 901 run through its engine end with the same number of wrong blocks (3,314, 48 and 442) as our world that nothing leaves, and what is wrong with chunks coming and
  going lies in the same places. 701, 3004 and 3023 are the slab above. The others were held only against our own such world. The Nether isn't in the comparison with vanilla's engine.
- The real client looked at fresh caves three times on 25 Dec, 269 chunks at each of ten looks: no wrong light. Not repeated since the repair of 29 Dec.
- Speed, medians of 6 runs by turns on bench-host: an arriving chunk 20.5 microseconds (20.6 before), first light of hills 462 (460), a torch set and taken away 56.2 (56.8); a flat chunk takes the same number of instructions (433,485 and 433,539).

## Fixed tables that a data pack can change

Looked for on 24 Dec (15:55 UTC) in every package: constants made from vanilla's data packs, and calls of `mcslot.registry_name`/`registry_find`, which know only vanilla's numbers.
Rule for new code: a constant may hold only what vanilla has in code. What is in vanilla's data pack comes from the data set, and its tags are read again by `/reload`.
A pack's entries are sorted between vanilla's (path first, then namespace), so numbers of a data-driven registry are never fixed.

Looked at and in order: villager trades, enchantments and their providers, loot, recipes, advancements, paintings, instruments, potions, points of interest, game events, dispenser behaviours, sulfur cube archetypes, damage types, the horns goats lose, sound variants of mobs, the sounds of blocks and the tag `sounds_wooden`, entity type tags, looks of mobs (`mcspawn/looks_data.blood` stands in only for data sets without files), biomes, structures, features.
