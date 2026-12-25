Data packs start faster, search without a pause and need far less memory; the last known ways of losing files while upgrading an old world are closed.

**Losses**
- Upgrading a world from before 26.3 no longer loses files whose names aren't UTF-8. The server stops before the upgrade and names such a file.
- An upgrade that is cut off on a drive without hard links (some USB sticks and network drives) goes on at the next start without losing chunks. (Tested on a simulated disk.)
- `--recreateRegionFiles` and a stopped `--forceUpgrade` leave folders called `new_region`, `new_entities` or `new_poi` alone when they belong to somebody else.
- An absolute path in `level-name` works together with `--universe`, and `level-name=w/.` opens.
- A dead player who is sent to another dimension, or closes a window after their body is gone, keeps or drops their things as in vanilla.

**Data packs**
- The first `/locate` no longer stops the game: it is searched beside it. With Dungeons and Taverns it answers after 0.1 seconds instead of 26, and the longest tick meanwhile is 7 ms. Whoever asked gets the answers to their next commands in order, as in vanilla. (In functions, command blocks and after an `execute` that picks entities the game still waits, as vanilla does.)
- The server starts faster: Dungeons and Taverns 12 s instead of 20, Trek 1.7 instead of 6.3.
- And with less memory. Peak during the start: Trek 390 MB instead of 1,414, Dungeons and Taverns 1,309 instead of 4,396. A machine still needs about 1.5 GB of free memory to start with Dungeons and Taverns. While players fly through new land it takes about 850 MB with that pack and 680 without one.
- Clicking blocks with an item whose pack brings its own transformers is fast.
- A pack's own sounds for placing blocks and loading crossbows are heard, each as far as the pack says.
- After a `/reload` that changes tags or structures, the console says what waits for a restart, and `/locate` goes by what the land is really made with.

**What players notice**
- `/tp` works for players who are riding something.
- Pillagers finish loading a crossbow when their target dies just before the end; ridden horses no longer rise in lava; an arrow that hits somebody as it enters water splashes; arrows stay stuck in the top of scaffolding; endermen don't teleport into it; potion clouds no longer touch mobs that are dying.
- These come from fresh random scenes against vanilla: 1,460 with monsters and about 1,500 with animals and water mobs, several million ticks.

**Memory**
- A list of places with flowing water, leaves and redstone grew for as long as the server ran. It no longer does.

**Checked on this version**
- Full suite: 1,461 of 1,462 tests. The one failure was a wrong count inside the new test for the order of answers after `/locate`; corrected, that test passes to its end. The server's code didn't change.
- Live tests against the finished program: 137 of 138, among them worlds from old versions under eight spellings of `level-name` (24 of 24), saving and hard kills. The one failure was a test that read a passing slime's attributes as the player's; corrected, it passed 18 of 18 times.
- 200 players joining at once, ten times: all 2,000 got in, longest pause 47 ms.
- A bot playing survival, five full runs of 72 scenarios: 359 of 360 right at the first try; the other one was traced to the bot's own clock. A strict client read 1.5 million of the packets and rejected none.
- The real Minecraft client: joins into new worlds 24 of 24, the highest possible world, restarts, old worlds, riding, and `/locate` typed by a player and at the console: all right, no wrong light seen. Its whole pass ran on the build before, which lacks only the order repair: 2,167 of 2,169, both others faults of the test.
- Console commands typed right after `/locate`: in order 6 of 6 times, where the build before failed 6 of 6; the same on an empty, paused server.
- Random timetables of joining, leaving, travelling, searching, saving and restarting: all 16 that once found a fault and 27 full of searches ran clean, and one stubborn seed 6 of 6 times.
- The long run of random commands was last done on the previous release, not on this one.

**Known gaps**
- When the server is killed hard (`kill -9`, power cut) in the middle of a save under load, items can be lost or doubled, because chunks and players lie in different files: in 5 to 9 of 100 such kills. A first repair had faults of its own and was left out. A normal stop is not affected; but on a very slow disk a stop can take 20 seconds, so give it that time before you kill it.
- When a player is killed by an arrow, shulker bullet or splash potion that nobody alive fired (a dispenser's, for example), the death message shows placeholders (`%1$s was shot by %2$s`) instead of the names (repair in its tests).
- Sky light can become wrong, mostly too bright by one level, when blocks are changed right at the edge of the loaded area (commands, explosions, forced chunks). With changes only where all neighbours are loaded, 4 of 72 random histories ended with some wrong light, 123 places altogether. No blocks are lost.
- With thousands of structure templates the start is still slow: Calcite needs about a second for Dungeons and Taverns. Incendium is refused, by vanilla too.
- After players have flown far and left, the server keeps more memory than before they came: 235 MB instead of 62 without a pack, 90 seconds later.
- A busy server like a real one is not yet at a comfortable speed: 48 players in three towns with villagers, animal pens, sorters, furnaces and fliers take about 50 ms a tick on our measuring machine (Calcite there: 100 to 121 ms, while its players got less done).
- Large worlds from old versions let the first player wait about 7 seconds.
- `/fill` with high walls is slow.
- With `player-idle-timeout` set, some packets that vanilla refuses still count as a sign of life, so such a player is sent away later than in vanilla.
- What `/reload` brings for new land waits for a restart.
- Kills, statistics and death messages don't name a thrower who has gone to another dimension before their arrow or trident lands (written, in its tests).
- Of 12,260 features on our checklist, all match a recording or have a test of their own. Such a list can't show what nobody thought of.
- Online mode has not been tried with a real account yet, and neither has a world that somebody really played in.
