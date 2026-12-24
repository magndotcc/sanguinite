# The playtest

Plays survival on the running server as a person would, over the network, and says what is broken.

```sh
tools/playtest                          # the lead's newest build
tools/playtest FOLDER                   # another one: FOLDER has bmc and its data files
tools/playtest --only farm,portal       # some of them
tools/playtest --off                    # each without the packets it checks: every one must notice
```

It copies server and scenarios to the least busy rented machine that can run the program (`BMC_HOST=NAME` picks one),
runs them there on ports 28000 to 28099, and takes about half a minute. Nothing runs on this machine. It ends with
`passed / failed / waiting`; the exit status is 1 when something failed. The details are in `$PLAYTEST_OUT/last.json`
(`~/.cache/bmc-ws/playtest-out`).

- **PASS**: does what vanilla does.
- **FAIL**: does something else, sends a packet a client cannot read, or the server ended.
- **WAIT**: the server shows no sign of the feature yet. Never counted as passed.

Once a scenario passes, add it to `landed.json`: from then on it fails where it would have waited.

## Files

| File | What |
|---|---|
| `run.mjs` | Runs the scenarios, each with a server and a world of its own |
| `stage.mjs` | What scenarios are made of: `floor`, `bring`, `give`, `summon`, `sign`, and the asserts |
| `player.mjs` | A client with a body: walks, falls, digs, uses menus, and knows blocks, items, entities and health |
| `server.mjs` | Starts, stops and asks the server; `run` types at its console |
| `ids.mjs`, `ids-26.4.1.json` | Names and numbers, from vanilla's reports by `gen-ids.mjs` |
| `scenarios/*.mjs` | `gathering`, `body`, `fighting`, `outdoors`, `people`, `keeping` |

## Writing one

- Expected values come from vanilla's code or data, never from what our server does. Say where a number comes from.
- `s.sign(feature, ready, ms, saw)` is for the first sign of a feature only: without it the scenario waits. Everything after it is an assert.
- `off` names the packets without which it must not pass. Check with `--off --only NAME`.
- Wait for things with `until`; a fixed sleep fails on a busy machine. Measure time in server ticks (`s.server.tick()`).
- The console sets things up (`/give`, `/setblock`, `/tp`); what is tested is done by the player.
