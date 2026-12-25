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
Still running; the results follow here before this is merged.

**Known gaps**
- When the server is killed hard (`kill -9`, power cut) in the middle of a save under load, items can be lost or doubled, because chunks and players lie in different files: in 5 to 9 of 100 such kills. A first repair had faults of its own and was left out. A normal stop is not affected; but on a very slow disk a stop can take 20 seconds, so give it that time before you kill it.
- When a player is killed by an arrow, shulker bullet or splash potion that nobody alive fired (a dispenser's, for example), the death message shows placeholders (`%1$s was shot by %2$s`) instead of the names (repair in its tests).
- Sky light can become wrong, mostly too bright by one level, when blocks are changed right at the edge of the loaded area (commands, explosions, forced chunks). With changes only where all neighbours are loaded, 4 of 72 random histories ended with some wrong light, 123 places altogether. No blocks are lost.
- With thousands of structure templates the start is still slow: Calcite needs about a second for Dungeons and Taverns. Incendium is refused, by vanilla too.
- After players have flown far and left, the server keeps more memory than before they came: 235 MB instead of 62 without a pack, 90 seconds later.
- A busy server like a real one is not yet at a comfortable speed: 48 players in three towns with villagers, animal pens, sorters, furnaces and fliers take about 50 ms a tick on our measuring machine (Calcite there: 100 to 121 ms, while its players got less done).
- Large worlds from old versions let the first player wait about 7 seconds.
- `/fill` with high walls is slow.
- What `/reload` brings for new land waits for a restart.
- Kills, statistics and death messages don't name a thrower who has gone to another dimension before their arrow or trident lands (written, in its tests).
- Of 12,260 features on our checklist, all match a recording or have a test of their own. Such a list can't show what nobody thought of.
- Online mode has not been tried with a real account yet, and neither has a world that somebody really played in.
