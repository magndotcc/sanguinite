# tools/bot — black-box conformance and load client

Hand-written Minecraft Java **26.4.1**, protocol **779** client with **no npm dependencies**.
It implements framing, zlib compression, AES-128-CFB8, the 26.4 X25519 session-key derivation,
network NBT and only the packets the scenarios need. Packet IDs come from
`/tmp/mc-ref-26/generated/reports/packets.json` (identical to Calcite's `protocol/ids.calx`);
layouts follow Calcite's 26.4.1 protocol sources. `expected-26.4.1.json` is generated from the
vanilla reports/data by `node gen-expected.mjs` (once `/tmp/mc-ref-26/generated` exists).

## Run

```sh
node tools/bot/run.mjs --host 127.0.0.1 --port 25565 [--only name] [--json] [--timeout ms]
node tools/bot/selftest.mjs
node tools/bot/load.mjs --host 127.0.0.1 --port 25565 [--bots 50] [--seconds 10] [--pid PID]
```

Scenarios run independently and concurrently, each with its own timeout (10 s default; `keep_alive`
uses 25 s plus its timeout). PASS/FAIL/SKIP is printed per scenario and the exit status is non-zero
on any FAIL. `load.mjs` refuses every host that is not loopback (`127.0.0.0/8`, `localhost`, `::1`).

## Scenarios

`status_ping`, `legacy_ping`, `offline_login`, `compression`, `encrypted_login`, `registry_tags`,
`chunk_sections`, `keep_alive`, `movement`, `two_clients`, `chat`, `chat_rules`, `command_help`, `dig_block`,
`place_block`, `creative_slot`, `time_updates`, `respawn`, `malformed_input`.

## Two clients and the blocks between them

```
node tools/bot/world.mjs --port N [--only chest_shared,hopper_line] [--off]
```

`world.mjs` needs a server with `gamemode=creative` in server.properties. Two players join, build in the air above the spawn, each
scenario at its own height, and check what the *other* one is told: `chest_shared`, `sign_edited`, `furnace_smelts`, `hopper_line`,
`piston_door`, `tree_grows`, `tnt_explodes`, `item_dropped`. With `--off` the packets that tell of the feature are thrown away on
their way in, and each scenario must then fail: one that passes checks nothing. All of them take about a minute.

## Playing survival

`tools/playtest` runs the scenarios of `play/` on a rented machine: see `play/README.md`.

## Server assumptions

- Target is vanilla-compatible 26.4.1 (protocol 779).
- `offline_login` needs `online-mode=false`. `encrypted_login` expects an online-mode X25519
  encryption request (and SKIPs on an offline-mode server).
- `compression` expects `network-compression-threshold` at least 0 (default 256); if compression
  is disabled the scenario SKIPs.
- `creative_slot` and `place_block` need creative mode for the test player (or an op able to run
  `/gamemode creative`); otherwise they SKIP with the reason.
- `respawn` uses `/kill @s`, so the test player must be op (or another plugin must kill them);
  otherwise it SKIPs.
- Scenarios do not assume any existing world state beyond the player spawning on/near solid ground.
- `load.mjs` reads CPU ticks and RSS from `/proc/<pid>/stat` and `/proc/<pid>/status` when `--pid`
  is given.

## Selftest

`selftest.mjs` starts a tiny fake 26.4.1 server in-process for each scenario twice: once replaying
correct packets (must PASS) and once replaying deliberately wrong packets for that scenario (must
FAIL), plus a check that `load.mjs` refuses non-loopback hosts and a small load smoke test.
