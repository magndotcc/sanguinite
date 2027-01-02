# What is missing for full parity

Everything known to be missing stands in the three tables below, those that players notice first; gone through row by row against the code of 25 Dec, with what each owner said of it. They tell the state of candidate 23, the last version of 25 Dec (taken 15:09:40 UTC); what was merged after it stands below the tables.
How sure the rest is: see "Calcite's checklist" below, `GOLDENS.md` for the recorded answers of vanilla, and `DIFFERENCES.md` for limits and deliberate differences.
New rows go into the table of who would notice; take a row out when its repair is merged and tested.

### What a player could notice

| Status | What | Where | Owner |
|---|---|---|---|
| partial | A start with packs that bring very many templates still takes somewhat longer than Calcite's (0.5 to 1.1 s with Dungeons and Taverns, test-spot, 25 Dec; not measured again beside it). The whole server, version 28 against the build with the repair, three rounds by turns (home-host, 28 Dec): Dungeons and Taverns 18.4 to 19.7 s before, 1.8 to 2.2 s now, at most 1,343 MB before, 726 MB now; Trek 2.7 s before, 0.9 s now, 301 to 391 MB before, 249 to 265 MB now; no packs 0.21 to 0.27 s in both. The cause was a second, whole unpacking of templates that no feature names: a text `_structures` anywhere counted as naming them, and that pack's namespace is `nova_structures`. What is left: unpacking all templates once, on all threads (0.4 to 1.3 s), and making the library with them on one (0.5 to 0.6 s) | `bmc/pack_templates.blood`, `unpack_together`; `mcstruct/packs.blood`, `with_templates` | nobody |
| partial | Opening a large world of 1.12.2 for the first time: the goal of 2 s for the first land is reached where the land stays as it is, and not where it falls apart. 625 dense chunks, client with view distance 4, version 28 against the build with the repairs, three rounds by turns (home-host, 28 Dec): with blocks that keep standing the first land came after 4.5 to 4.8 s, now 1.8 to 2.0 s; all 83 or so chunks after 6.1 to 6.5 s, now 3.0 to 3.2 s; at most 179 to 183 MB, now 183 to 187 MB. With random blocks (doors, tall plants, banners without anything under them) the first land came after 9.8 to 10.6 s, now 3.2 to 3.6 s, and then each tick takes up to 5 to 9 s, with seven chunks sent after each: 43 chunks had dropped 96,446 items, which also take the memory (718 MB then, 2,075 MB after 45 s and 80 chunks). That is no fault of the upgrade: of 3 by 3 such chunks Mojang's own server drops the same kinds in the same numbers (4,084 and 4,104 items, ours 4,053 and 4,088, half a minute after the last land). Its first land came after 38 to 41 s. Real worlds hardly look like that; ticks with some 100,000 items are the gap that is left. Traced on 2 Jan (version 38, 45 s, 117 chunks, 290,000 items by then): 0.4 s a tick on average, the slowest 1.3 s; half of it is `gather_blocks` in `mcphys/collision.blood`, which looks for what a falling item meets. It passes over the outer blocks where a section has no fence, wall or piston, and these chunks, filled with blocks at random, have some everywhere. Items that lie still on plain ground cost less since 2 Jan (below), those beside such blocks do not. Measured with `~/.cache/bmc-ws/w29/upgrades/live/more.mjs` (`CALM=all` for the first world) | what items cost each tick, `bmc` and `mcentity` | nobody |
| partial | In candidate 23 only: killed by an arrow, shulker bullet or splash potion that nobody alive fired (a dispenser's, or its shooter is gone), the death message shows its raw template, such as `%1$s was shot by %2$s`. 16 causes tried live on 25 Dec, the others read right | repaired after it, see "Merged after candidate 23" | players' life agent |
| deliberate | Block entities' numbers and scheduled ticks in the files are those of the last save of all. Vanilla also saves a chunk by itself at most every 10 s, and counting down marks no chunk, so after a crash its file may hold older ones (hopper cooldowns, cooking times, a moving block's progress) | `saveChunksEagerly`; seen side by side on 29 Dec, and on 30 Dec in every one of 10 to 24 copies of the same scene: pistons 0 against 0.5, a plate t11 against t20, a button t8 against t27, bubble columns, chests | mcsave |
| deliberate | After a kill nothing that passes from one place to another is lost or doubled, which vanilla does not promise: by itself (hoppers, droppers, carts, mobs that take items, a change of level), by a player (chests, trades, leads, ender pearls, mounts), or by a command or function (`/clone ... move`, `/data`, `/item`, `execute store`, with scores and command storage). For that, chunks, players, scores and storage that one function changed are written together, so where a pack changes both in every tick `scoreboard.dat` is written about every ten seconds instead of every five minutes. Shown by tests that look after every single write, and by at least ten kills in the middle of a save for each of fifteen ways in both formats; for thirteen of them (not a ridden horse and an ender pearl, where it can't come to that) also by kills while the chunks a player jumped away from were leaving the world. Not tied: a command that fills an area, where a function changes more than 64 chunks in one tick; effects, attributes and damage; what a function that waits over several ticks did in the earlier ones | `bmc/passing.blood`, `bmc/orders.blood`, `testing/killed_passing.mjs`, `testing/passing_ways.mjs` | nobody |
| partial | When the only player leaves a crowd of 10,000 entities, one tick takes about 24 ms, of which some 12 to 15 are for the leaving (traced, 2 Jan, three runs each of version 38 and of today's state). The "silence of 71 ms against 47" written here before was mostly the measuring: RCON is answered once a tick here, so the longest wait in 2.5 s is 48 to 62 ms (median 50) also when nobody leaves, and 51 to 77 (75) when somebody does, 14 runs of version 38; Mojang's server has 59 to 202 (102) when nobody leaves and 37 to 220 (78) when somebody does, 12 looks in four starts. Beyond the first 1,000 who left, chunks nobody went to or from since their last save are saved in the next ticks; a crash within that half second finds them as they were last saved. What is left in the one tick: taking all of them out of the world with a copy of each, and saving the first 1,000. Left as it is: nobody would notice, and it is the part where nothing may be lost | `EntityStore.take_known` in `bmc/entity_moves.blood`, `EntityStore.can_wait` in `bmc/entity_saving.blood` | nobody |

### What only the owner or an operator of a server could notice

| Status | What | Where | Owner |
|---|---|---|---|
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

Goals: 30 MB with nobody online, 120 MB with one player. Measured 31 Dec: PSS in MB of the whole server, normal terrain with structures, view 10, on home-host, `BMC_LTO=full` builds from bench-host by turns, median and range of 3 runs. "Now" is version 35 with the four changes below.

| 31 Dec | Version 35 | Now |
|---|---|---|
| Nobody online, 10 s after the start | 54.9 (54.4-55.2) | 54.4 (54.3-55.8) |
| 60 s | 54.5 (54.2-55.1) | 54.1 (53.5-55.7) |
| 75 s, paused since 60 s | 54.0 (53.8-54.7) | 50.4 (49.9-52.4) |
| One player, 60 s after the last chunk on new land | 161.4 (161.0-161.4) | 159.6 (158.4-161.3) |
| 60 s after they left | 88.6 (86.0-89.0) | 86.4 (82.1-87.5) |
| 75 s after they left, paused | 90.8 (90.5-92.2) | 84.6 (84.2-85.5) |

What changed: free memory and code go back once more 2 s after the pause began (`PAUSED_FOR`); the two worker threads let go of the room for compressing and reading after 5 s without a job, the net thread when its last connection closes; the planner's queue has 4,096 places, not 16,384. New land by turns, 6 runs each on a busy machine: 8.59 ms of processor time per chunk (8.09-8.86), before 8.72 (8.27-9.26).

GitHub's program of version 35 keeps more code in memory than these builds: 59 to 61 MB idle and 88 to 92 after a visit (5 runs each), 10 of the 59 being code.

**Where it is.** Idle, about 36 MB of the heaps are in use, in hundreds of tables; nearly nothing there is free but not given back. After a visit (heap records of a build of 30 Dec):

| What stays after a visit | MB | State |
|---|---|---|
| Heap pages that are only partly free | about 18 | scattered between blocks in use. Cutting down the free ends of both heaps gave 0.4 in two runs |
| Slabs of Blood's store of small blocks | 5 to 6 | a thread gives them back only when its task ends, and a program can't ask for it. With `BLOOD_RT_NOCACHE=1` 81 MB stay in place of 88 to 92 (one run). It would take makers whose task ends when they rest: another thread, and changes to how they are woken |
| Structures' starts the planner remembers | about 2 | since 1 Jan gone once nobody is there and all is saved (`Planner.forget_land`): they are read again |
| `mcentity.Entities`' lists | 0.9 | left: entities are known by their place in them |

**What grows with the land that was ever made (1 Jan).** PSS in MB with nobody online, 17 s after four players left who had seen new land for 40 s, one process, home-host, builds with `BMC_LTO=full`, one run each:

| Chunks made | 14,111 | 26,335 | 38,270 | 50,105 | 61,814 | 73,509 | 85,084 |
|---|---|---|---|---|---|---|---|
| Version 36 | 151 | 183 | 205 | 229 | 255 | 289 | 310 |
| Now | 120 | 132 | 143 | 152 | 171 | 177 | 185 |

The planner kept a cell for each chunk and all starts, and the store the NBT of every structure whose pieces had changed, in hundreds of small blocks each, which also kept the pages around them. Now the planner starts its field over (at rest, or above 8,192 chunks when nothing is wanted) and remembers only which chunks were finished, and the store keeps one packed block for each such chunk (`Known.starts`). Left, about 0.9 KB a chunk. A restart gives it all back. Looked into block by block on the evening of 1 Jan:
- **Blood's small blocks, 18 MB after 10,000 chunks, 31 after 25,000, 41 after 56,000, 37 in a server played on for hours; 1 to 2 MB of them are in use.** The runtime keeps blocks up to 64 bytes in slabs of 16 KB that belong to the thread that made them. A block that another thread frees is only marked; its owner collects such marks when it needs a new slab, never while it rests. Chunks are made by one thread and let go of by another: short lists of every kind (palettes, marks, names out of NBT). Nothing a program can call gives them back: `std.mem.trim_heap()` in either thread, making as many again and the end of the owner's thread were all tried in a small program (400,000 lists made in one thread and freed in another: 13 MB stay). That is for Blood's runtime to repair.
- Pages of the C library's heaps with little left in them, from many places at once (the list of saves read, NBT of structures, points of interest): about 5 MB for 24,000 chunks.
- What is really in use grows by 4 MB for 24,000 chunks, 0.2 KB each: `Known.starts`, and region tables. `Known.chunks`, `Known.puts` and the chunks without points of interest now take a byte or four each in squares of 16 by 16 (`mcticket.LandMap`), before 30 to 60 in hash tables. In the table above that can't be told from chance. `Known.starts` could be dropped for a chunk that is saved whole and not in the world; not done, as a stale save that comes later would undo the pieces.

Exact second copies at idle, 5.4 MB in all: the data set for the block entities and the disk threads 1.5, `mcblock.Blocks` for the makers 1.0, tables by block state in each level 0.7, vanilla's English for the net thread's log lines 0.5, odd shapes 0.2, the sine table 0.3.

The sizes in the next table are older: they come from heap records of 24 Dec (13:13 and 14:05 states), by who allocated; they are estimates, and some overlap.

| What | MB | Risk | How |
|---|---|---|---|
| One data set for the block entities and the disk threads in place of two compact copies | 1.3 | medium to high | `std.sync.Shared<Dataset>`: read-only, counted. It is linear, so `Formats`, `Work` and every level that holds one become linear, and about 40 places must read inside `Shared.with` |
| The same for the game's own data set | 1.1 more | high | `g.data` is read directly nearly everywhere, and a view can't leave `with`. Not worth it before the rest |
| Structure templates | 1.6 | medium | Keep their block data packed, unpack a template when it is placed. Costs time where structures are made; not measured |
| `mcgen.ClimateList.tree`, two lists | 3.0 | medium | On the hot path of making terrain: only with a measurement of speed |
| Placed features, `mcchunk.read_features` | 2.9 | medium | One list alone has room for 0.5 MB; its slots may be wide |
| `Nature.new` 2.6, other dimensions 2.1, `DiskNeeds` 1.4, `Wires` 1.4, `mcchunk.Facts` twice 1.0, odd shapes twice about 1 | 9 | low to medium | Drop the second copies first. Not worth it: the second table of shapes in `entity_env` (0.4 MB when counted entry by entry; about 40 places in six packages would change), and making the four tables by block state (`BlockFacts`, `mcchunk.Facts`, `mcspawn.Book`, `mcmap.Palette`) without spare room: 0.8 MB on paper, but three starts each on test-1 gave 56 against 55 MB idle and 121 against 120 with a player, less than one start differs from the next |

**The slowest ticks (2 Jan).** Version 38 and today's state by turns, ten rounds each, builds with `BMC_LTO=full`, home-host, with `awake.c` beside them, medians with the lowest and highest. 200 players who walk apart for 45 s, most of them out of each other's sight: average tick 7.6 ms (7.2 to 8.5) before, 7.2 (7.0 to 7.4) now; the slowest 1 in 100 15.1 (10.9 to 31.8) before, 12.5 (10.9 to 22.2) now. In a crowd nothing changed: 50 players 1.1 ms both, slowest 1 in 100 1.9 and 1.6; 200 players 4.0 both, slowest 7.8 and 7.9. 10,000 stacks of 1,000 kinds lying on the ground: 12.4 ms a tick (12.1 to 13.5) before, 9.9 (9.5 to 11.1) now. What was in the slow ticks, by a sampler of the tick thread: first the machine, other programs on the same processors, which make single ticks of 7 ms last 26; then the locator bar, 2.6 ms a tick and up to 10 once players are far apart, whose links now rest until one can change (`Rests` in `mcsocial/waypoints.blood`; 200 far apart take 0.73 ms instead of 1.37 in a benchmark like the server's use); then chunks that come, whose blocks were all asked whether they take random ticks (now their palette is). Saving was in none of them. When 200 players leave in the same tick, `Waypoints.remove_player` takes 6.7 ms: left. Found and repaired beside it: who came back into the block they had once rested in was passed over, although a direction had been told meanwhile, so that clients missed a turn of the arrow.

**Four players jump far apart at once (1 Jan, evening).** The worst tick after each jump, 16 jumps each, old and new by turns, builds with `BMC_LTO=full`, on home-host while an emulator took several of its 8 cores (so take the ratio, not the figures): median 344 ms before, 166 now; highest 583 and 247. On a quieter machine the old code had 56 to 183. Joining costs the same as before. Two things were in those ticks: about 1,300 chunks left the world in one tick (44 to 119 ms); now they go over several ticks, 3 ms in each but at least a twentieth (`UNLOAD_TIME`; vanilla's `processUnloads` also stops when time is up, and such chunks neither tick nor are sent meanwhile). And how far each chunk is from the nearest player was worked out to 32 chunks, as in vanilla, though nothing asks beyond the view distance (`follow_view_only`): four far jumps take 5.8 ms instead of 31.5 in the benchmark `bench_four_far_jumps`. What is left is mostly the new chunks' blocks, light and animals.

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

These add up to less than the 20 MB that idle is above its goal, so 30 MB is out of reach with them alone.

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
- **A block with a flat underside in the lowest row of a section** (slab, stonecutter) lets the sky through when the section below holds only air while the chunk is read (`ChunkSkyLightSources.findLowestSourceY`). Set a block in that section later, and a fresh calculation says otherwise than the light in the world, which stays. Read the chunk again and set a block in that column, and the light goes up to it, in vanilla's engine too (histories 701, 3004, 3023 and 7019: the same blocks in the last, the same number in the others). One chunk, 59 places one level too bright; the place fits this, the history of it was not run through vanilla.
- **A moving piston without its block entity** is what `/clone` of one leaves, by vanilla's code too (`MovingPistonBlock.newBlockEntity` gives none). One was found in these worlds; that it came from a `/clone` is likely, not proven.

### Light where chunks come and go (repaired 25, 29 and 30 Dec), held against Mojang's engine
Random histories: 5 by 5 chunks that come in any order, or go and come back over 90 rounds, while blocks are set. `mcworld/light_histories_tests.blood` plays them as `LiveWorld` does and holds every light value at the
end against vanilla's rule for that block. Since 30 Dec `mcworld/tools/light/Hist.java` plays the same histories through Mojang's own light engine (26.4.1), driven as its server does: a chunk with light has all those around it, new ones are lit in the running world, saved ones bring their layers. Both end with the same blocks in every world.

| 30 Dec, bench-host and home-host | Played | Wrong light in Mojang's | Wrong here before | Wrong here now | Of them with a block wrong only here | Same light in every block |
|---|---|---|---|---|---|---|
| Seeds from 7001 | 2,448 | 109 | 7 | 1 | 0 | 2,322 |
| Seeds from 9001 | 2,448 | 113 | 9 | 1 | 0 | 2,322 |
| **Seeds from 11001, unseen until the repair was done** | 2,448 | 97 | not played | 2 | 0 | 2,341 |

- The sets are the same mix: 288 worlds whose chunks go and come and 960 new ones, of six lands (the Nether and the End too), and 1,200 new ones 640 blocks high, where most faults are. The share of wrong worlds says nothing about ordinary ones.
- The four that are left are wrong in the same blocks with the same light in Mojang's engine: 7019, 9049, 11006 and 12482. 7019 and 11006 are the slab above. In 9049 and 12482 a chunk was made darker beside a gap, as in (2) below, and the layer that shows it came over those blocks, not beside them; only the sides are compared.
- Where the light isn't the same, Mojang's is wrong, or (in 43 of the 7,344) both are right: beside a gap, a section without a layer, a block may have the light the gap shows or only that of the layers around it.
- Mojang's engine doesn't always agree with itself: with chunks taken in two other orders 4 and 8 of 408 worlds got other light, and 13, 14 and 18 were wrong.
- **The 16 that were wrong before 30 Dec.** Wrong in the same blocks in Mojang's: 7019, 8205, 8457, 8459, 9023, 9049, 10488, 10492. The same light as Mojang's in every block, only a layer more kept: 10598. Ours: 8009, 8216, 8295, 10325, 10446, and a part of 9003 and 10246.
- **What was ours.** Entries of the queues only come from layers, so light from a gap beside a block isn't given again once it is taken. (1) When a border was compared and a block worked out anew, the darkness went on along the side of the gap and nothing gave that light back (10325). (2) A chunk is made with light that may be darker at a gap than the gap shows; when a block then gave the gap a layer, nobody looked at that border again (the others). Mojang's engine does (2) too when such a chunk is read from a disk.
  Now the sides of every section that gets a layer are compared, and light from a gap is given back, and taken when its source goes (`light_give_back`, `light_return`, `light_take_from_gaps` in `mcworld/light_run.blood`). This replaces the lists `taken` and `owed` of 29 and 30 Dec.
- Tests: `light_mojang_tests.blood` holds 40 worlds against the recording (`fixtures/mcworld/light_histories.bin`, 40 KB); with the code before, 5 of its 8 tests and 5 of the new ones in `light_histories_tests.blood` fail.
- Speed on bench-host, medians of 4 runs by turns: an arriving chunk 19.1 microseconds (19.7 before; 448,150 and 452,370 instructions), a torch set and taken away 55.9 (55.8), a block set high in the air and taken away 34.7 (34.8).
- The real client looked at fresh caves three times on 25 Dec, 269 chunks at each of ten looks: no wrong light. Not repeated since the repair of 29 Dec.

## Fixed tables that a data pack can change

Looked for on 24 Dec (15:55 UTC) in every package: constants made from vanilla's data packs, and calls of `mcslot.registry_name`/`registry_find`, which know only vanilla's numbers.
Rule for new code: a constant may hold only what vanilla has in code. What is in vanilla's data pack comes from the data set, and its tags are read again by `/reload`.
A pack's entries are sorted between vanilla's (path first, then namespace), so numbers of a data-driven registry are never fixed.

Looked at and in order: villager trades, enchantments and their providers, loot, recipes, advancements, paintings, instruments, potions, points of interest, game events, dispenser behaviours, sulfur cube archetypes, damage types, the horns goats lose, sound variants of mobs, the sounds of blocks and the tag `sounds_wooden`, entity type tags, looks of mobs (`mcspawn/looks_data.blood` stands in only for data sets without files), biomes, structures, features.
