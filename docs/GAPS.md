# What is missing for full parity

Everything known to be missing stands in the three tables below, those that players notice first; gone through row by row against the code of 25 Dec, with what each owner said of it. They tell the state of candidate 23, the last version of 25 Dec (taken 15:09:40 UTC); what was merged after it stands below the tables.
How sure the rest is: see "Calcite's checklist" below, `GOLDENS.md` for the recorded answers of vanilla, and `DIFFERENCES.md` for limits and deliberate differences.
New rows go into the table of who would notice; take a row out when its repair is merged and tested.

### What a player could notice

| Status | What | Where | Owner |
|---|---|---|---|
| partial | A start with packs that bring very many templates still takes much longer than Calcite's. Dungeons and Taverns starts in 12.3 s (candidate 21 on the same machine: 20.2 s), Trek in 1.7 s (6.3 s), Terralith in 0.6 s, no packs 0.15 s. Beside Calcite, by turns on test-spot while others worked there, two rounds: Dungeons and Taverns 13.5 and 24.1 s against 0.5 and 1.1 s, Trek 2.7 and 3.6 s against 0.6 and 1.0 s, Terralith 0.7 and 1.2 s against 0.8 and 1.6 s. The time goes into bringing thousands of old templates up to this version, all at the start. At its peak the start needs 390 MB with Trek and 1,309 MB with Dungeons and Taverns (candidate 21's way: 1,414 and 4,396 MB; three servers starting at once, one run each), so a machine with less than about 1.5 GB free can still fail with the latter. Repaired in candidate 23 (merged 14:44): the first `/locate` no longer stops the game. It answers after about 0.1 s, and the longest tick in the 5 seconds around it was 6.6 ms with Dungeons and Taverns, 19 ms with Trek and 4 ms with Terralith (candidate 21 with Dungeons and Taverns: 26.3 s). Memory a while after the start: Dungeons and Taverns 791 MB (before 4347 MB), Trek 523 MB (before 2481 MB), Terralith 510 MB. Times and memory after the start on test-3 with nothing else running, the peak on test-2 | `bmc/pack_templates.blood`, `unpack_templates` | data pack agent |
| partial | A large world of 1.12.2 opens slowly the first time: all chunks up to 9 away are upgraded before the first can be shown. With 640 very dense chunks the first land mostly comes after 6.4 to 7.5 s (once 8.5 s), 100 of 117 chunks 0.6 to 1 s later, with 325 to 383 MB at most (test-1, 25 Dec; Calcite 28.2 s; before the repairs none within 20 s). **The goal of 2 s is not reached.** Tried without a reliable gain and left out: upgrading only the lowest section of the neighbours to learn how far they are (6.9 and 9.0 s), and threads asking for old chunks in different orders (6.0 to 8.9 s; both together 5.9 and 6.3 s, once none within 9 s). In the first 3.5 s only 1.5 to 2 processors are busy; why isn't known | the upgrade of one chunk, `mcfix`; shared out by `Store.read_around` in `mcsave/generator.blood` | bmc agent |
| missing | A bobber goes at once when its owner goes to another level. Vanilla's stays while they hold a rod and are within 32 blocks of it by coordinates, whatever the level. Read, not tried | `gave_up` and `tick_hook` in `mcuse/fishing.blood`; vanilla's `FishingHook.shouldStopFishing` | nobody |
| partial | In candidate 23 only: killed by an arrow, shulker bullet or splash potion that nobody alive fired (a dispenser's, or its shooter is gone), the death message shows its raw template, such as `%1$s was shot by %2$s`. 16 causes tried live on 25 Dec, the others read right | repaired after it, see "Merged after candidate 23" | players' life agent |
| partial | A projectile that lands after its thrower went to another level: their Looting isn't counted, `player_hurt_entity` isn't triggered, mobs don't get angry at them, and a wither skull whose shooter is elsewhere does the damage of one without a shooter. (In candidate 23 such a blow names nobody at all) | `mcentity.Damage.cause` is a handle of the same level | nobody |
| partial | Sky light can stay wrong, mostly too bright, after blocks were changed beside a chunk that isn't loaded (commands, explosions, chunks kept loaded with an edge of their own), and in the sections of air near it. Only light, no blocks are lost. A test of 24 long histories full of such changes had wrong light in 17 (up to 38,391 blocks of a world 80 by 80); with changes only where all eight chunks around are loaded, and fewer chunks going, in 1. It isn't vanilla's behaviour: there the chunks around a finished one are always in the light engine. A repair is written and is being judged | `take_chunk` and `light_settle` in `mcworld`; the engine drops layers that only a missing neighbour's blocks held | mcworld agent |

### What only the owner or an operator of a server could notice

| Status | What | Where | Owner |
|---|---|---|---|
| partial | Only where files can't have second names (hard links; some USB sticks and network drives): if a `.dat` is broken and only its `.dat_old` whole, a kill or a refused renaming in the middle of the next save can leave neither whole. Everywhere else a whole one always stays | `replace_keeping` in `mcanvil/world.blood`; needs a copy where a second name is refused | mcanvil agent |
| partial | An upgrade of a world from before 26.3 where files can't have hard links, stopped just after the new world was put beside the old one: the next start refuses with "Not a regular file" and doesn't say that the whole world is in `NAME upgraded`. Nothing is lost. By reading and from the power-cut test, 25 Dec | `make_moves` and `move_world` in `mcfix` | mcfix agent |
| partial | With `chunk-format` changed, a world whose dimension folder (not its `region`) is a symbolic link isn't recognised as being in the other format: new chunks are made beside the old ones instead of a refusal. The old files stay as they are. By reading, 25 Dec | `find_regions` in `mcsave/open.blood` | mcsave agent |
| partial | `bmc convert` of a world that already has an `unconverted` folder from an earlier conversion: if the same region breaks again, the copy kept in the new world is the earlier one, not the new one. The source world keeps both. Seen in a test, 25 Dec | `convert_world` in `mcstore/convert.blood` | mcstore agent |
| missing | A server killed (or a power cut) in the middle of a save under load can lose or double items: a chunk and the player or neighbour that belong together come from different saves. 14 of 283 kills in the middle of a save (vanilla's format 11 of 140, the compact one 3 of 143), in other rounds 8 to 9 of 100; a normal stop loses nothing. Vanilla has the same gap and a wider one: it writes a changed chunk soon and its players only at the next autosave (read in its code, not measured; see `DIFFERENCES.md`, "When files are written"). A note of what a save is about to write brought it to 0 of 280, but isn't in: in a review it could bring a mob back after vanilla or an older bmc had run in between, and write over a restored backup. It needs: the note tied to this run of the world; a read error at the start that refuses the start and keeps the note; no note when anything can't be noted; `.mcc` files moved in only after it; only its own files deleted; `bmc convert` that knows it | the finished part with its tests and `REVIEW.md` in `~/.cache/bmc-ws/kept-joint-note/`, `mcsave`, `mcstore` | mcanvil agent |
| missing | Chat isn't sent to a text filter: `text-filtering-config` and `text-filtering-version` are read and written, but do nothing. Only a server with such a service of its own notices | `bmc/host.blood` always says it is off | network agent |
| not tested | Worlds somebody really played in | `pkg/bmc/testing/old_content.sh` | bmc agent |
| waits for Blood | `management-server-tls-keystore` with a certificate marked as an authority's (`CA:TRUE`, as `openssl req -x509` makes them): the server doesn't start. Until then make it with `-addext basicConstraints=critical,CA:FALSE` | Blood's `tls` refuses it (`CaAsLeaf`), Java takes it; see `blood-tls-ca-certificate.md` | network agent |
| partial | Clients hear of a world's upgrade (`world/upgrade_started`, `_progress`, `_finished`) only once it is over; vanilla tells them while it works | `mcfix` gives its notices back at the end; `bmc/start.blood` passes them on | network agent |
| missing | `execute on attacker` finds nobody once the attacker is in another level; vanilla for up to 100 ticks. `on owner` and `on origin` find them (since 25 Dec 13:42) | `mcentity/living.blood` forgets them in the next tick | nobody |
| partial | A mob that changes a block (an enderman taking or putting one) meets the new block in its movement only on its next tick, vanilla in the same one: up to one step (0.16 blocks) of difference for a tick, seen in 4 of 1,460 freshly drawn scenes. Nothing is lost by it | `mcentity/monsters.blood` sends `SetBlock`, which the server carries out after the mob's turn | mcentity agent |
| partial | `/fill` and other big changes with high walls stop the server for seconds: 49 long and 380 high takes 3.6 s (5.1 s before 25 Dec 15:13; the same in oak fence 0.05 s). Every new layer sends the change of its post down the whole column, as vanilla's rule says; the steps are cheaper now, not fewer | `wall_update_shape` in `mcblock/building.blood` | mcblock agent |
| missing | Four `debug/*` packets for developer views. A normal client never asks for them, so nobody notices | `.DebugSubscriptionRequest` in `bmc/game.blood` keeps only the tick times | nobody |
| partial | A client that asks the server for suggestions inside a selector gets only option names and the values of `sort` and `gamemode`. Vanilla also offers `type=`, tags, teams, `,`, `]`, `=` and names selected in the world. The game's own client works these out itself and never asks, so only other programs notice. By reading, 25 Dec | `suggest_selector_prefix` in `mccommand/suggest.blood` | nobody |

### What only a data pack out of the ordinary could bring out

| Status | What | Where | Owner |
|---|---|---|---|
| partial | Dimensions of data packs are levels of their own since 24 Dec 22:01, also with their type written out in the file since 24 Dec 22:24. Tried live in such a level: a day and a night, sleeping, maps, lodestone compasses, a raid, a dragon fight, weather, border, forced chunks, portals. Left: a type written out inside a world preset or in a world's saved settings stops the start with a message (vanilla loads it); more than 120 dimensions are refused (vanilla has no limit). Seen in the real client on 24 Dec: 105 of 105 checks, and 20 of 20 with two players and mobs | `kind_in` in `bmc/generators.blood`; the 120 come from `mcbrain.place_with` | mcpack agent |
| partial | What `/reload` brings for new land waits for a restart. Vanilla (`MinecraftServer.reloadResources`) gives its generator two things at once: the tags of all registries (blocks, fluids, biomes, structures...), and an empty cache of structure templates, so that they are read again. The entries themselves (biomes, features, noise settings) wait for a restart there too. Since 25 Dec 14:33 the console says so when a `/reload` brings other tags or templates than the server started with (a world that started without packs isn't told of changed tags of biomes, structures and the like). In candidate 23 `/place` takes the new templates and tags at once (tested with a new template, not with a changed tag). `/locate` asks the threads that make chunks, so it finds what new land really gets, which is by the old tags and templates until a restart. The real repair: make a second `mcchunk.Maker` in the background when tags or templates differ, and let the chunk, disk and map threads, to which one is lent for the server's whole life, change over to it | `load_maker` and `run_threads` in `bmc/start.blood`, `chunk_worker` in `bmc/workers.blood`, `make_with` in `bmc/disk.blood`, `bmc/chart_work.blood` | nobody |
| partial | A pack's placing sound under a name that doesn't end in `.place` or `.plant` is heard twice by the player who places the block: from their own client and from the server. Not when it is written out with a range | `BlockWork.client_made` in `mcuse/block_work.blood` goes by the sound's name | nobody |
| partial | A `clamped` number inside another `clamped` one, where the inner source lies wholly outside the inner limits and the outer limits move the value again: source 9, limits 2 to 4, inside limits 5 to 10 gives 4 instead of vanilla's 5 | `mcpack` hands entries on as vanilla rewrites them, which loses it; `read_clamped` in `mcgen/providers.blood` can't tell | `mcpack` |
| partial | A structure written out within a structure set (allowed, but it has no name): it takes its turn among the set's others and is never placed, as in vanilla. Vanilla also shapes the land around such a start and then fails to save that chunk; we leave the start out and save the chunk | `mcstruct/starts.blood` | nobody |
| partial | A name repeated within one object of a JSON file or message: `mcpack`'s reader keeps the last one, Gson (which vanilla reads with) refuses the whole object. Where bmc reads an answer about a player's profile this only changes the wording of the kick | `parse_lenient_json`, `put_member` in `mcpack`; `is_map` in `bmc/session.blood` refers to it | nobody |
| partial | A jigsaw in a feature's template whose `final_state` names a property or value the block doesn't have: it counts as the default, vanilla leaves the block out | `learn_finals` in `mcfeat/processors.blood` | nobody |
| partial | Within one click or dug block, statistics and criteria come later than in vanilla: `placed_block` after the sound instead of before it, `item_used_on_block` after the block has changed, a bucket's statistics after its cauldron has changed, wear and `mined` after the loot. The contents are the same (1,170 recorded cases in another order). A pack notices when an advancement's reward function looks at the block. In 3 bone meal cases `item_interact_finish` comes after level event 1505. Sounds and level events, and game events, are in vanilla's order when blocks answer a click | `mcblock` would have to call `mcuse` at the right moment; `settle_hand` in `mcuse/using_on.blood`, `player_break` in `mcblock/breaking.blood` | mcblock and mcuse agents |
| missing | Vanilla's two log lines for jigsaws in a feature's template that have no data or data that doesn't read | `mcfeat/processors.blood` | nobody |
| partial | A processor's position test whose `min_dist` is not below `max_dist` counts as left out. Vanilla's constructor throws, and the pack doesn't load | `read_position_test` in `mcfeat/processors.blood` | nobody |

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

**One player flying over new land for 5 minutes (25 Dec, test-2, view distance 10, 8,109 chunks sent; one run each, not `BMC_LTO=full`).** Resident: 62 MB before anybody came, 690 at the end of the flight, 507 after standing for 65 s, 235 at 90 s after they left (with Trek 814, 638, 480). It is not freed memory that is held: of the 690, about 570 MB are in use. By who allocated it, from a heap record of a program of 14:09 UTC (samples, so a few MB either way):

| In use, MB | End of the flight | Standing 65 s | 65 s after they left | What to do |
|---|---|---|---|---|
| All | 534 | 389 | 103 | |
| Half-made chunks, packed: blocks, biomes, quarter biomes, light, their features' ticks (`mcchunk`, `mcgen`, `mcfeat`) | about 230 | about 215 | 5 | The planner puts none on the disk before it holds `Limits.kept` = 8,192 of them, and keeps them all while anybody is there. A smaller limit (2,048) should save most of it. NOT tried: the build did not get done. The owner agrees that it is safe; needed first: mcchunk's suite, chunks a second at view 10 and 32, bytes written, a flight out and back with equal chunks |
| Finished chunks (`seal_chunk`) | about 60 | about 60 | under 1 | The player's own surroundings are among them |
| Working room of the threads that make chunks: terrain, noise, light | about 170 | about 25 | under 1 | They let go of it after 10 s without work |
| `LiveWorld.running`, the places whose block ticks run now | 16 | 16 | 16 | A leak: it only grew, by every new place that ever ticked. Repaired on 25 Dec in `mcticket` (`PlaceSet.room`) |
| Stacks and other room of Blood's own threads | 17 | 17 | 17 | |

The numbers in between are estimates: some functions pack both kinds of chunk. After they left, 103 MB are in use, but 235 resident without the recorder: the rest is free memory in pages that something small still lies in, and `malloc_trim` can't give those back. With Trek that is more (480 resident); why is not measured.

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

These are vanilla's. The fault of our own is in the first table (blocks changed beside a chunk that isn't loaded).

Checked 25 Dec (14:27 UTC) with eight random worlds (overworld, Nether, a dimension 640 blocks high, the End; about 32,000 commands, restarts and kills), each saved light value held against what vanilla's own classes make of the blocks alone:

- **An old shadow in empty air.** A saved layer of sky light with no block in the sections around it isn't claimed by the engine when its chunk is loaded: no change of light reaches it, yet it is saved again and sent to clients, and holds once a block is set near it. Vanilla's own engine, run on such a case, does the same (`LayerLightSectionStorage.queuedSections`), so bmc leaves it. A repair is easy (drop such layers once all eight neighbours are there) should it ever be wanted. 9 of the 926 chunks below have whole layers of this kind.
- **Borders of chunks that were never in the world side by side.** A finished chunk is saved with the light it has; whether it fits the one beside it is looked at when both are loaded (`LiveWorld.join_light`). Until then such a border may be a level or more too dark in the file. Nobody in the game sees it, only a tool that reads the files, or vanilla opening the world. 926 of the chunks that differed in these worlds (at most 12 of a kind from each) were loaded again. One after another with the game running, 836 became right; the other 90, loaded together with time standing still, did too but for 10: the 9 above and the next one.
- **A block with a flat underside in the lowest row of a section** (slab, stonecutter) lets the sky through when the section below holds only air while the chunk is read (`ChunkSkyLightSources.findLowestSourceY`). Set a block in that section later, and a fresh calculation says otherwise than the light in the world, which stays. One chunk, 59 places one level too bright; the place fits this, the history of it was not run through vanilla.
- **A moving piston without its block entity** is what `/clone` of one leaves, by vanilla's code too (`MovingPistonBlock.newBlockEntity` gives none). One was found in these worlds; that it came from a `/clone` is likely, not proven.

### Wrong light where chunks come and go (25 Dec, open)
Different from the cases above: here vanilla would have the right light. An independent test plays random histories (5 by 5 chunks, 90 rounds of unloading, saving, loading and
setting blocks) through the server's own `LiveWorld` and `mcsave.Store`, in both save formats, and holds every light value at the end against vanilla's rule for that block, against the
same edits in a world where nothing leaves, and against a fresh calculation. Cells whose light breaks the rule, in four histories each:

| World | Public version (cand21b) | Today (mcworld of 25 Dec 14:01) |
|---|---|---|
| Caves | 30368, 78359, 129199, 41062 | 0, 318, 6338, 69 |
| Large hollows | 17880, 89758, 37188, 48331 | 16, 16, 144, 0 |
| Large hollows, 640 high | 29915, 97190, 102265, 139227 | 1371, 3557, 5677, 3312 |
| The End | 124067, 288333, 124904, 83646 | 4807, 19917, 0, 2795 |
| The Nether | 441, 204, 777, 444 | 0, 0, 0, 0 |
| Platforms in the void, 640 high | 403468, 239967, 569064, 190531 | 528, 21555, 30775, 38391 |

- 17 of the 24 histories go wrong today, 24 of 24 in the public version. On 72 further histories: 52 wrong, 437,136 cells.
- These histories are harsher than a server: they set blocks beside chunks that are away. With blocks set only where all eight neighbours are loaded, 23 of the 24 are right (the End, seed 1, has 1188 wrong
  cells), and 68 of the 72 (123 wrong cells altogether). A player could therefore see a patch with wrong light, mostly too bright, but seldom.
- Where no chunk ever leaves, some histories break the rule too. That is vanilla's: its own `LevelLightEngine`, given the same histories in Java, has exactly as many wrong cells in all 11 compared
  (16 to 3473, and one with none); in two of them sky light, block light and layers are the same after each of 441 light runs.
- Freshly made land that nobody leaves: 0 of 157 lands wrong with blocks set among loaded chunks, 72 of 151 with blocks set beside chunks that are not there yet.
- Two repairs (w26-1544, w28-1613) mend most of this but are not in: each gets 1 to 2 of about 150 fresh lands wrong that the published version has right, and with the first the real client missed block light at
  chunk borders (scene `caves`). The test isn't in the repository yet either, because it would fail. Test, results, seeds and how to run it: `~/.cache/bmc-ws/lightx/keep/README.md` on the development machine.

## Fixed tables that a data pack can change

Looked for on 24 Dec (15:55 UTC) in every package: constants made from vanilla's data packs, and calls of `mcslot.registry_name`/`registry_find`, which know only vanilla's numbers.
Rule for new code: a constant may hold only what vanilla has in code. What is in vanilla's data pack comes from the data set, and its tags are read again by `/reload`.
A pack's entries are sorted between vanilla's (path first, then namespace), so numbers of a data-driven registry are never fixed.

Looked at and in order: villager trades, enchantments and their providers, loot, recipes, advancements, paintings, instruments, potions, points of interest, game events, dispenser behaviours, sulfur cube archetypes, damage types, the horns goats lose, sound variants of mobs, the sounds of blocks and the tag `sounds_wooden`, entity type tags, looks of mobs (`mcspawn/looks_data.blood` stands in only for data sets without files), biomes, structures, features.
