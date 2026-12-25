# The playtest

Plays survival on the running server as a person would, over the network, and says what is broken.

```sh
tools/playtest                          # the lead's newest build
tools/playtest FOLDER                   # another one: FOLDER has bmc and its data files
tools/playtest --only farm,portal       # some of them
tools/playtest --long                     # the ten minutes of long_stay as well
tools/playtest --off                    # each without the packets it checks: every one must notice
```

It copies server and scenarios to the least busy rented machine that can run the program (`BMC_HOST=NAME` picks one),
runs them there on ports 28000 to 28099, and takes about four minutes; the longest scenarios start first. Of servers nothing runs on this machine. It ends with
`passed / failed / waiting`; the exit status is 1 when something failed. The details are in `$PLAYTEST_OUT/last.json`
(`~/.cache/bmc-ws/playtest-out`).

- **PASS**: does what vanilla does.
- **FAIL**: does something else, sends a packet a client cannot read, or the server ended.
- **saved entities were refused**: somebody with the same UUID was in the world already, so a saved mob or thing did not come back.
  Every scenario fails by it, and a slow machine is no excuse. `server.mayRefuse` allows the one line a scenario expects.
- **slow**: failed while the server could not keep up, most often because the shared machine stood still. It plays once more,
  alone. One that passes then is counted apart (`passed on the second try: NAME, first failure: ...`), for it may be a rare fault
  of the server. The log of the first failure is kept in `playtest-out/first/`, and `playtest-out/second-tries.jsonl` remembers it.
  Who needs that in two full runs is **OPEN** and fails the run, until a line `{"closed":"NAME","cause":"..."}` there tells the cause.
- **WAIT**: the server shows no sign of the feature yet. Never counted as passed.

Afterwards everything the players were sent is read once more by the strict client, `tools/realclient --recordings`, with
vanilla's own classes. `REJECT` names a scenario, the packet and why a real client would leave, fail or show something
wrong: bytes left over, numbers that are in no registry, packets about entities it was never told of or that went with
the last dimension, a mob that is woken up like a player, and the rest of that client's checks. One `REJECT` fails the run,
also when every scenario passed. `note` is what a real client puts up with but vanilla never sends. Each time it is also given
26 wrong packets of its own and 10 good ones; `BLIND` says that it missed one or refused a good one, and fails the run too.
Java and vanilla's jar are needed for this, here and not on the rented machine; no server of Mojang's is started.

Once a scenario passes, add it to `landed.json`: from then on it fails where it would have waited.

## Files

| File | What |
|---|---|
| `run.mjs` | Runs the scenarios, each with a server and a world of its own |
| `stage.mjs` | What scenarios are made of: `floor`, `bring`, `give`, `summon`, `sign`, and the asserts |
| `player.mjs` | A client with a body: walks, falls, digs, uses menus, and knows blocks, items, entities and health |
| `server.mjs` | Starts, stops and asks the server; `run` types at its console |
| `light.mjs` | Judges all light a player holds: no daylight from nowhere, none missing, at chunk borders neither. In a thread of its own |
| `saved.mjs` | Writes the mobs a scenario's `saved` list names into the world before the server starts |
| `ids.mjs`, `ids-26.4.1.json` | Names and numbers, from vanilla's reports by `gen-ids.mjs` |
| `scenarios/*.mjs` | `gathering`, `body`, `fighting`, `outdoors`, `people`, `keeping`, `social`, `maps`, `journeys`, `raids`, `nether`, `trials`, `monument`, `household` (four for an hour of the game), `career`, `machines` (an item sorter), `partings` (what the dead still held, a pet's death, a lead through a portal), `cold` (powder snow), `caves` (light after digging, leaving and coming back), `seeking` (`/locate` in all dimensions), `fresh` (twelve new worlds side by side on three processors, joined at once or after they stood empty for up to 15 s; plays after all others, since it keeps the bots busy, and is never played a second time when it fails), `long` (ten minutes, only when named or with `--long`) |

## Writing one

- Expected values come from vanilla's code or data, never from what our server does. Say where a number comes from.
- `s.sign(feature, ready, ms, saw)` is for the first sign of a feature only: without it the scenario waits. Everything after it is an assert.
- Mobs come from `saved` and `s.saved(p, type, at)`; `s.summon` is for scenarios about `/summon`.
- `off` names the packets without which it must not pass. Check with `--off --only NAME`.
- Wait for things with `until`; a fixed sleep fails on a busy machine. Measure time in server ticks (`s.server.tick()`).
- The console sets things up (`/give`, `/setblock`, `/tp`); what is tested is done by the player.
