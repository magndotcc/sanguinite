# tools/realclient: a strict Minecraft client

Joins `build/bmc` over TCP and reads everything it sends with **vanilla's own classes** from the 26.4.1 server jar.
Mojang's server is never started: only its classes are used (codecs, registries, chunk sections, menus, block entities).
Nothing of Mojang's is kept here. The jar is found through `/tmp/mc-oracle/classpath.txt` or `$MC_CLASSPATH`.

```sh
tools/realclient/run                          # everything
tools/realclient/run --only life --parts "fly,commands"
tools/realclient/run --list                   # the sessions
tools/realclient/run --build DIR              # another build than build/
```

It copies the build, starts servers of its own on free ports of 127.0.0.1 in `~/.cache/bmc-ws/realclient/` and ends with 1
when something was wrong. Beside each server's folder: `server.log`, `commands.txt` (every command and its answer) and
`trace-NAME.txt` (what went to `>` and fro `<`, with the client's tick; short packets in hex).

## What is checked
- **Every packet**: decodes without an exception, leaves no byte, and vanilla writes it again with the same bytes (or the same
  bytes in another order, where vanilla itself uses hash maps). The packet table shows which. Framing and compression too.
- **Configuration**: the registries and tags are built as the client builds them, and compared with vanilla's own data pack:
  entries, contents, members. Once with the vanilla pack known, once without.
- **Play**: view and chunk batches; section counts, palettes and heightmaps against the blocks; light masks; block entities
  that fit their blocks and whose data vanilla reads and would send the same; entity ids, uuids and the type of every synced
  field; attributes; menus' slots and data values; items; the command tree and recipe inputs against vanilla's own;
  advancements; teams, objectives, boss bars; chat order and signatures. What vanilla's classes log as a warning counts too.
- **A newcomer**: a third player joins and must see the same blocks, block entities and entity data as the one who
  watched every change.

`ERROR`: a real client disconnects, logs an error or shows a wrong world. `ODD`: it copes, but vanilla never sends this.

## Can it fail?
`changed-bytes` plays recorded sessions again with single bytes changed and counts how many changes are noticed. Values that
only the server knows (a coordinate, a time, a text) can't be noticed; the table lists the places. The same goes for the
light values themselves: only their masks and sizes are checked here, the values are covered by `mcworld`'s recorded cases.
`changed-stream` changes single bytes of the TCP stream itself while a player joins.

## Recordings of other clients
`run --recordings DIR` starts nothing: it reads what `tools/playtest` recorded, `SCENARIO.PLAYER.rec.gz`, with the same checks.
Its own test of whether it can fail is in `Recorded.spoil`; `RECORDED_WHY=1` prints why each wrong packet was refused.

## Sessions
`known`, `unknown` (joins, vanilla pack known or not) · `changed-bytes` (needs those two) · `changed-stream` · `extras` (server list ping, code of
conduct, resource pack, server links) · `carts` (a world with minecart_improvements) · `managed` (view and simulation distance over
the management server, kicked) · `online` (encryption, a made-up session
service on this machine, signed chat) · `life` (generated world, compressed) · `life-flat` (flat, not compressed).

| File | Holds |
|---|---|
| `Wire` | Framing, compression, encryption |
| `Game`, `Expected`, `Menus` | Vanilla's classes: registries, what vanilla would send, the menus' sizes |
| `Client`, `World` | One player: its answers, what it knows, the checks |
| `Keys` | The made-up session service and its keys |
| `Life`, `Online`, `Sessions`, `Status` | What the players do |
| `Mutate` | The changed bytes |
| `Recorded` | Recordings of `tools/playtest` |
| `Report`, `Server`, `Main` | Findings, a server process, the program |
