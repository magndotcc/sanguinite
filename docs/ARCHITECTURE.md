# How bmc fits together

`pkg/bmc` is the server program. It wires the other packages together and owns threads, sockets and the tick loop.
Every other package is a library: no threads, no sockets, no global state.

## Threads
| Thread | Owns | Never does |
|---|---|---|
| **tick** (one) | All game state: worlds, entities, players, scheduled ticks. 20 ticks a second | Socket calls, disk, compression, chunk generation |
| **net** (one, epoll through `std.sys.Poll`) | Every socket, its inbound and outbound buffers, framing, decryption, inflating, packet decoding, and the handshake, status, login and configuration states | Touch game state |
| **workers** (pool) | Nothing. They take a job and return a value: load, generate, light, encode or save a chunk; compress; ask Mojang's session server | Keep references into tick or net state |

They talk only through bounded channels that carry owned values:
- net -> tick: `Joined`, `Packet { conn, packet }`, `Left`. The tick drains them at the start of each tick.
- tick -> net: per-connection byte batches, `Kick`, `Close`. Flushed once at the end of each tick.
- tick -> workers -> tick: jobs and results. A result for a chunk or player that is gone is dropped.
- **Chunks are made** by one planner thread and the makers (`mcchunk/threads.blood`), one maker for each processor, or as many as
  `chunk-threads` in `server.properties` says (0, the default, leaves it to the server; two processors get one). All but two of
  them always work. The others help while much land is wanted, behind all other threads, and begin a job only between two ticks, unless
  nobody is online. With up to 8 players (`FEW_PLAYERS` in `bmc/tick.blood`) the first of the two works through ticks as well.
- **A chunk's packet** is made ahead and made anew after many changes, but only once a second player was sent it (`ChunkCell.sent`):
  where one player alone finds new land, the changes are sent after the packet.
  Makers sleep until there are chunks for them, about one for 16 still to make.
- The tick asks for up to 256 chunks at once (`UNDER_WAY` in `bmc/chunks.blood`; vanilla has 4), because chunks made side by side
  share their neighbours. It takes finished ones in for at most 4 ms at a time (`CHUNK_TIME`), but always a quarter of those that
  wait. Without that limit they come in bursts and the 99th percentile of the tick rises.
- **Chunks nobody wants any more** leave the world over several ticks (`ChunkService.leaving`, `UNLOAD_TIME`): 3 ms in each, but at
  least a twentieth of them. Until then they are in the world without ticking; who wants one again finds it there.
- **How far players are from chunks** is worked out only to the view distance (`DistanceManager.follow_view_only`), not to vanilla's 32.
- **What new land is made with** (`Land` in `bmc/lands.blood`: the generator, what grows, the names of structures) is never changed.
  When `/reload` brings other tags or templates, a thread of its own makes another one, meanwhile the planner begins no job
  (`Ports.hold`), and then the new one takes its place; the old one goes when the last job with it is done. Threads take the land
  for one job at a time (`Wires.with_land`) and may keep nothing of it but the numbers of structures, templates and pool
  elements, which stay the same (`Library.number_like`). Searches for structures wait for a land that is on its way.
- A chunk the store has given up as damaged is announced with `Ports.lost`; the next `want` makes it anew.
- `/locate` typed by a player, at the console or over RCON is searched by a maker, with the generator it has anyway, while the game
  goes on; the command runs when the answer is there (`bmc/command_looks.blood`). Vanilla's server stands still meanwhile. In
  functions, command blocks and after an `execute` that picks entities the order of commands matters, so there the tick waits.
  The next commands of whoever asked (the console, an RCON connection, a player) are held back until then, so that their answers come in order.

## Rules that keep it fast
1. A packet for many players is encoded, and compressed, once; the bytes are shared.
2. The tick writes packet bodies straight into reusable `Bytes`. No packet objects outbound.
3. Work is proportional to what changed, never to world size or player count squared.
4. Uncompressed below the threshold (256). Encryption is the last step, on the net thread, through `mccrypt.AesNative`.
5. A tick that overruns does not try to catch up forever: like vanilla, it skips ahead and logs it.
6. With `idle-memory-to-disk` (off by default) `mcrest` puts what is loaded at the start into one stretch of memory, writes it to a file and lets go of it while the server is paused. After a failure the server goes on as if the setting were off.

7. An item that lies still looks at the blocks around it only after one of them changed (`tick_calm_item` in `mcentity/simple.blood`). It
   asks `World.stirred`, whose numbers come from `ChunkCell.edited`. `write` in `bmc/live_blocks.blood` and `LiveWorld.add_chunk` set it: whoever
   changes blocks of a loaded chunk in any other way has to set it too.
8. Links of the locator bar rest until one of the two has gone far enough for what it says to change (`Rests` in `mcsocial/waypoints.blood`).
   Whatever else decides about them (range, game mode, mount, view) has to be told with `disturbed` or `stirred`.

## Rules that keep it alive
1. A Blood trap stops the server for everybody: `mctrap` catches it, writes a crash report, saves the world and stops in
   order (a stack overflow or lack of memory still ends the process at once). So nothing a client, a world file or a config
   file says may reach one. Check first, then index. A bad client loses its own connection, nothing more.
2. Every queue, buffer and list a client can grow has a cap: inbound bytes per connection and per second, packets per
   tick, pending logins, connections per address, outbound backlog (a client that stops reading is dropped).
3. Every state has a timeout: 30 s for login as in vanilla, 15 s keep-alive interval, 30 s without an answer.
4. Shutdown (SIGINT, SIGTERM, `stop`) kicks players with a message, saves everything, then exits 0.
5. A deliberate difference from vanilla in when files are written (`bmc/joint_saving.blood`): a chunk that is saved by itself brings
   along the players who moved items in it since their own last save, and the other chunks they did that in. A player who leaves
   brings those chunks too. Vanilla writes such a chunk at once but its players only at the next autosave, which after a kill
   loses or doubles the items; that is known from reading its code, not from running it. The same holds for what passes without a player
   (`bmc/passing.blood`): hoppers, droppers, pistons and explosions over a chunk's border, carts and mobs that take something along,
   mounts, who goes to another level, claims on beds and workplaces, raids and the dragon fight. Whoever acts says in which chunk it stands
   (`LiveWorld.acts_from`), and a change in another one ties the two; entities are looked at once a tick (`Game.note_passings`). New code that
   lets something pass otherwise has to tie the chunks itself (`Moves.link`, `Game.link_far`, `Game.note_move`). What one command
   or one function changed in several places is tied as well (`bmc/orders.blood`): chunks, players, and what commands keep (scores, storage, boss
   bars, stopwatches, the schedule), if two of its lines changed something or one that moves by itself did (`clone ... move`, `execute store`).
   One line that does the same in many places ties nothing, nor does a copy; of more than 64 chunks those stay out where it only filled an area.
   Chunks that leave in one tick are held back until who was in them is put beside them, but each is a group of its own (`Store.hold`).
   What is tied to one that leaves is still in the world, or has left before and was saved with it then: both go into its group. The files of a group are made
   ready beside the old ones; then a note in `world/bmc_unfinished_saves` says which small steps (a region file's header, a renaming) make them count,
   and then these are done. After a kill between two of them the next start does the rest, before anything of the world is read (`mcsave/note.blood`).
   It does so only if the world is still the one that was killed: `session.lock`, `level.dat` and the note itself are the same files with the same times,
   and each file is just as it was or done. Else nothing is changed. If the disk doesn't answer, the server doesn't start and the note stays.
   So whatever opens a world to write goes through `mcsave.open_world`, and nobody else writes `session.lock` or `level.dat` while a store is open.

## Files
- `bmc.dat`, the generated game data, is found through `$BMC_DATA`, then beside the executable, then in the working
  directory. A missing, corrupt or wrong-version file stops the start with a clear message.
- Beside it, made by `tools/datagen/all` too: `mcgen.dat` (world generation settings), `structures.dat` (structure pieces and
  pools), `vanilla.pack` (vanilla's data pack) and `en_us.dat` (texts). They hold Mojang's data and are never committed.
- `server.properties` and the player lists go through `mcconf`. World storage goes through one store interface with
  two implementations: `mcanvil` (vanilla) and `mcstore` (compact).

## Release build
`tools/build` writes `build/bmc` (the server) and `build/bmc.dat`. Nothing else is needed to run it.
