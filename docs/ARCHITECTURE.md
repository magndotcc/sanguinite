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

## Rules that keep it fast
1. A packet for many players is encoded, and compressed, once; the bytes are shared.
2. The tick writes packet bodies straight into reusable `Bytes`. No packet objects outbound.
3. Work is proportional to what changed, never to world size or player count squared.
4. Uncompressed below the threshold (256). Encryption is the last step, on the net thread, through `mccrypt.AesNative`.
5. A tick that overruns does not try to catch up forever: like vanilla, it skips ahead and logs it.

## Rules that keep it alive
1. A Blood trap stops the server for everybody: `mctrap` catches it, writes a crash report, saves the world and stops in
   order (a stack overflow or lack of memory still ends the process at once). So nothing a client, a world file or a config
   file says may reach one. Check first, then index. A bad client loses its own connection, nothing more.
2. Every queue, buffer and list a client can grow has a cap: inbound bytes per connection and per second, packets per
   tick, pending logins, connections per address, outbound backlog (a client that stops reading is dropped).
3. Every state has a timeout: 30 s for login as in vanilla, 15 s keep-alive interval, 30 s without an answer.
4. Shutdown (SIGINT, SIGTERM, `stop`) kicks players with a message, saves everything, then exits 0.

## Files
- `bmc.dat`, the generated game data, is found through `$BMC_DATA`, then beside the executable, then in the working
  directory. A missing, corrupt or wrong-version file stops the start with a clear message.
- Beside it, made by `tools/datagen/all` too: `mcgen.dat` (world generation settings), `structures.dat` (structure pieces and
  pools), `vanilla.pack` (vanilla's data pack) and `en_us.dat` (texts). They hold Mojang's data and are never committed.
- `server.properties` and the player lists go through `mcconf`. World storage goes through one store interface with
  two implementations: `mcanvil` (vanilla) and `mcstore` (compact).

## Release build
`tools/build` writes `build/bmc` (the server) and `build/bmc.dat`. Nothing else is needed to run it.
