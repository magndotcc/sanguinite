# Benchmarks

bmc against Pumpkin (Rust) and Calcite (written in Calx), all for Minecraft 26.4.1, protocol 779, measured the same
way on the same machine by `tools/bench/run`. The tables below are written by that command; the rest is by hand.

<!-- measured: written by tools/bench/run -->
Measured 2026-12-23 21:01 UTC on AMD EPYC, server on 4 processors, 16 GB, Linux 6.18.60-instabox; 3 runs each, 20 s per load.

| Server | Version | Files, MB |
|---|---|---|
| bmc | build of 2026-12-23 20:38, sha256 24a3aa2c9c1c, x86-64-v3 (says 26.4.1, protocol 779) | bmc 8.39, bmc.dat 1.43, en_us.dat 0.10, mcgen.dat 0.10, structures.dat 0.31, vanilla.pack 2.94 |
| pumpkin | nightly of 2026-12-23, commit 782b55b, x86-64-v3 (says 26.4.1, protocol 779) | server 227 |
| calcite | nightly of 2026-12-23, commit 1675d8b, x86-64-v3 (says 26.4.1, protocol 779) | calcite 92.9, libwasmtime.so 29.9, boot.bin 3.30, vanilla-26.4.1.data 5.41 |
| bmc | build of 2026-12-23 20:38, sha256 24a3aa2c9c1c, x86-64-v3 (says 26.4.1, protocol 779) | bmc 8.39, bmc.dat 1.43, en_us.dat 0.10, mcgen.dat 0.10, structures.dat 0.31, vanilla.pack 2.94 |
| pumpkin | nightly of 2026-12-23, commit 782b55b, x86-64-v3 (says 26.4.1, protocol 779) | server 227 |
| calcite | nightly of 2026-12-23, commit 1675d8b, x86-64-v3 (says 26.4.1, protocol 779) | calcite 92.9, libwasmtime.so 29.9, boot.bin 3.30, vanilla-26.4.1.data 5.41 |

### Where bmc is behind

- Generating normal terrain for one player, view 32: chunks per second: bmc 159, calcite 462 (2.90 times worse)
- One chunk of the flat world on the wire: bytes sent: bmc 304, calcite 123 (2.47 times worse)
- Generating normal terrain for one player, view 32: CPU per chunk, ms: bmc 13.9, calcite 5.66 (2.45 times worse)
- One chunk of the flat world on the wire: bytes sent: bmc 304, pumpkin 129 (2.36 times worse)
- 1 bot walking away from each other: KB per second per bot, of servers that keep up: bmc 1.79, calcite 0.80 (2.25 times worse)
- Size and start: first start in an empty folder until it answers, ms: bmc 79.4, pumpkin 37.6 (2.11 times worse)
- Size and start: start with the world there, ms: bmc 73.6, pumpkin 38.4 (1.92 times worse)
- 1 bot walking away from each other: KB per second per bot, of servers that keep up: bmc 1.79, pumpkin 0.97 (1.85 times worse)
- Generating normal terrain for one player, view 32: peak memory, MB: bmc 802, pumpkin 564 (1.42 times worse)
- 200 bots join at once: KB sent per join with its chunks: bmc 201, calcite 147 (1.37 times worse)
- Generating normal terrain for one player, view 32: peak memory, MB: bmc 802, calcite 614 (1.31 times worse)
- 1 bot walking away from each other: CPU, % of one processor: bmc 2.80, calcite 2.45 (1.14 times worse)
- 1 bot walking away from each other: CPU of all threads per tick, ms: bmc 1.40, calcite 1.22 (1.14 times worse)
- Generating normal terrain for one player, view 32: KB sent per chunk: bmc 5.73, calcite 5.52 (1.04 times worse)
- 200 bots join at once: until the last one has every chunk, ms: bmc 1,211, calcite 1,186 (1.02 times worse)

Against pumpkin and calcite bmc is ahead in 69 of 84 comparisons that have a better side.

### Size and start

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Program and data files, MB | 13.3 | 227 | 132 |
| First start in an empty folder until it answers, ms | 79.4 (71.5–81.5) | 37.6 (33.9–39.9) | 187 (177–193) |
| Start with the world there, ms | 73.6 (73.6–83.7) | 38.4 (37.7–41.8) | 161 (149–174) |

### Nobody online

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Memory (PSS), MB | 34.2 (33.9–34.2) | 83.6 (83.4–83.7) | 66.8 (66.5–67.0) |
| CPU, % of one processor | 0.27 (0.27–0.33) | 0.73 (0.73–0.80) | 1.13 (1.07–1.13) |

### 200 bots join at once

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Joins per second | 771 (745–778) | 118 (115–138) | 275 (265–275) |
| Median time to be in the world, ms | 243 (127–246) | 664 (624–907) | 700 (692–720) |
| Until the last one has every chunk, ms | 1,211 (1,208–1,214) | 2,694 (2,479–2,724) | 1,186 (1,180–1,196) |
| CPU per join with its chunks, ms | 4.75 (4.75–5.00) | 45.4 (44.8–45.5) | 8.90 (8.85–9.10) |
| KB sent per join with its chunks | 201 (201–201) | 327 (324–328) | 147 (145–152) |
| Peak memory, MB | 99.1 (97.3–99.6) | 460 (455–482) | 308 (305–315) |

### One chunk of the flat world on the wire

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Bytes sent | 304 | 129 | 123 (122–123) |
| Bytes before compression | 64,702 | 7,263 | 7,260 |
| Layers of sky light in it (2,048 bytes each) | 24.0 | 2.00 | 2.00 |

### Generating normal terrain for one player, view 32

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Chunks per second | 159 (158–164) | 130 (129–130) | 462 (454–477) |
| CPU per chunk, ms | 13.9 (13.8–13.9) | 16.0 (16.0–16.1) | 5.66 (5.59–5.86) |
| KB sent per chunk | 5.73 (5.73–5.74) | 5.86 (5.86–5.86) | 5.52 (5.52–5.54) |
| Peak memory, MB | 802 (796–809) | 564 (564–565) | 614 (609–616) |

### 1 bot walking away from each other

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 2.80 (2.79–2.89) | 3.54 (3.45–3.60) | 2.45 (2.30–2.50) |
| CPU of all threads per tick, ms | 1.40 (1.40–1.45) | 1.77 (1.72–1.80) | 1.22 (1.15–1.25) |
| Tick, ms (not the same measure, see below) | 1.12 (1.11–1.16) | 1.41 (1.32–1.41) | 0.70 (0.60–0.70) |
| Tick, 99th percentile, ms (same) | 15.1 (14.7–15.1) | 4.06 (4.01–4.09) | 3.10 (2.90–3.10) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 75.1 (75.0–75.9) | 124 (121–128) | 102 (102–103) |
| KB per second per bot, of servers that keep up | 1.79 (1.79–1.79) | 0.97 (0.97–0.97) | 0.80 (0.79–0.80) |
| Packets per second per bot, of servers that keep up | 13.8 (13.8–13.8) | 16.3 (16.3–16.3) | 20.8 (20.8–20.8) |
| Bots thrown out | 0 | 0 | 0 |

### 50 bots walking away from each other

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 9.05 (8.94–9.28) | 24.4 (17.3–25.2) | 11.6 (10.7–15.7) |
| CPU of all threads per tick, ms | 4.52 (4.47–4.64) | 12.2 (8.65–12.6) | 5.79 (5.36–7.84) |
| Tick, ms (not the same measure, see below) | 2.76 (2.75–2.81) | 4.67 (2.71–6.31) | 1.80 (1.60–2.00) |
| Tick, 99th percentile, ms (same) | 17.0 (16.5–17.6) | 13.4 (6.44–14.8) | 5.20 (3.70–5.90) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 93.1 (92.9–96.6) | 235 (233–235) | 122 (121–122) |
| KB per second per bot, of servers that keep up | 11.4 (11.4–11.4) | 18.2 (18.2–18.2) | 23.7 (23.5–23.8) |
| Packets per second per bot, of servers that keep up | 937 (932–938) | 1,886 (1,886–1,889) | 1,208 (1,207–1,220) |
| Bots thrown out | 0 | 0 | 0 |

### 50 bots walking in one crowd

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 3.99 (3.45–5.74) | 20.0 (19.1–27.2) | 7.25 (6.90–17.6) |
| CPU of all threads per tick, ms | 2.00 (1.72–2.87) | 10.00 (9.54–13.6) | 3.62 (3.45–8.79) |
| Tick, ms (not the same measure, see below) | 1.11 (1.06–1.21) | 2.97 (2.96–6.83) | 1.30 (1.20–1.60) |
| Tick, 99th percentile, ms (same) | 1.49 (1.26–2.25) | 7.68 (5.64–14.0) | 1.70 (1.70–6.00) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 77.6 (77.5–78.2) | 221 (217–223) | 116 (115–116) |
| KB per second per bot, of servers that keep up | 11.3 (11.3–11.3) | 28.0 (27.1–28.5) | 30.9 (30.6–31.0) |
| Packets per second per bot, of servers that keep up | 991 (991–993) | 2,504 (2,409–2,552) | 1,594 (1,584–1,598) |
| Bots thrown out | 0 | 0 | 0 |

### 200 bots walking away from each other

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 16.0 (15.7–20.7) | 141 (122–164) | 26.9 (25.9–37.8) |
| CPU of all threads per tick, ms | 8.01 (7.85–10.3) | 70.6 (60.9–82.1) | 13.4 (13.0–18.9) |
| Tick, ms (not the same measure, see below) | 4.66 (4.50–4.93) | 18.8 (16.4–27.8) | 4.60 (4.60–7.20) |
| Tick, 99th percentile, ms (same) | 19.0 (18.1–19.8) | 31.9 (30.8–55.1) | 6.80 (6.40–22.2) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 110 (107–110) | 478 (477–479) | 174 (174–174) |
| KB per second per bot, of servers that keep up | 40.2 (40.0–40.2) | 73.4 (73.4–73.5) | 98.3 (97.8–102) |
| Packets per second per bot, of servers that keep up | 3,747 (3,729–3,752) | 7,617 (7,616–7,633) | 5,083 (5,056–5,237) |
| Bots thrown out | 0 | 0 | 0 |

### 200 bots walking in one crowd

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 13.0 (12.4–14.9) | 198 (167–201) | 30.2 (28.6–35.3) |
| CPU of all threads per tick, ms | 6.49 (6.22–7.46) | 98.9 (83.5–100) | 15.1 (14.3–17.6) |
| Tick, ms (not the same measure, see below) | 3.08 (3.05–3.15) | 27.7 (21.5–28.5) | 5.50 (5.30–6.30) |
| Tick, 99th percentile, ms (same) | 4.86 (4.51–6.14) | 41.0 (37.7–42.9) | 7.80 (6.60–12.7) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 83.1 (82.9–83.5) | 463 (462–463) | 170 (170–171) |
| KB per second per bot, of servers that keep up | 42.3 (42.0–42.3) | 96.4 (95.5–96.8) | 160 (159–160) |
| Packets per second per bot, of servers that keep up | 3,997 (3,957–3,997) | 8,853 (8,769–8,887) | 8,554 (8,495–8,572) |
| Bots thrown out | 0 | 0 | 0 |

### 500 bots walking away from each other

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 57.3 (53.3–58.7) | 380 (379–386) | 91.1 (82.4–93.9) |
| CPU of all threads per tick, ms | 28.7 (26.6–29.3) | – | 45.6 (41.2–47.0) |
| Tick, ms (not the same measure, see below) | 17.2 (16.5–17.4) | 189 (184–197) | 19.8 (19.1–21.1) |
| Tick, 99th percentile, ms (same) | 34.4 (34.3–36.4) | 4,360 (4,070–4,500) | 36.7 (28.6–43.9) |
| Ticks per second | 20.0 (20.0–20.0) | – | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 147 (145–147) | 1,003 (998–1,007) | 408 (407–428) |
| KB per second per bot, of servers that keep up | 100 (99.4–100) | – | 273 (267–276) |
| Packets per second per bot, of servers that keep up | 9,305 (9,252–9,365) | – | 13,987 (13,681–14,205) |
| Bots thrown out | 0 | 0 | 0 |

### 500 bots walking in one crowd

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 52.4 (47.9–53.5) | 387 (373–387) | 118 (111–119) |
| CPU of all threads per tick, ms | 26.2 (23.9–26.8) | – | 58.9 (55.5–59.6) |
| Tick, ms (not the same measure, see below) | 14.6 (14.4–15.1) | 192 (183–198) | 31.6 (28.6–31.6) |
| Tick, 99th percentile, ms (same) | 18.6 (18.3–20.9) | 4,673 (4,468–4,739) | 42.5 (34.1–62.8) |
| Ticks per second | 20.0 (20.0–20.0) | – | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 121 (120–122) | 997 (997–1,001) | 398 (382–405) |
| KB per second per bot, of servers that keep up | 107 (106–107) | – | 494 (489–520) |
| Packets per second per bot, of servers that keep up | 9,980 (9,844–9,995) | – | 26,349 (25,591–27,915) |
| Bots thrown out | 0 | 0 | 0 |

### Were the bots the limit?

| Bots | | Highest CPU of the bots, % (of 400) | 99th percentile of their lateness, ms |
|---:|---|---:|---:|
| 1 | spread | 1.85 | 1.94 |
| 50 | spread | 10.9 | 3.19 |
| 50 | crowd | 11.2 | 4.45 |
| 200 | spread | 20.4 | 5.69 |
| 200 | crowd | 20.5 | 2.43 |
| 500 | spread | 50.0 | 6.44 |
| 500 | crowd | 75.1 | 8.02 |

The host took 2.10% (0.15–8.40) of this rented machine's processor time for others while it measured, which moves every time and rate in here.

### What went wrong

- pumpkin did not keep up with 500 bots (spread) in 3 runs: too few time packets reached the bots to count its ticks, 189 ms a tick by its own report
- pumpkin did not keep up with 500 bots (crowd) in 3 runs: too few time packets reached the bots to count its ticks, 192 ms a tick by its own report
<!-- end of measured -->

## What the numbers say (2026-12-23)

By hand, from the tables above. Where bmc is behind, worst first:

1. **Making terrain.** Calcite makes 2.9 times as many chunks a second with 2.4 times less processor time each. bmc also
   needs the most memory of the three for it.
2. **Chunk packets.** A flat chunk is about 2.4 times as big as the others'. Before compression it is 64,702 bytes against
   about 7,260: bmc sends 24 layers of sky light where the others send 2, and 14,580 bytes of sections against 2,244.
   Terrain chunks are 4% bigger than Calcite's. It is also why a single walking player costs twice the traffic.
3. **Uneven ticks while chunks are loaded.** With players walking into new chunks the 99th percentile of bmc's tick
   thread is 15 to 19 ms with 1 to 200 bots, against 1.5 to 5 ms in a crowd that stays. Calcite reports 3 to 7 ms. The
   measures differ, and bmc's leaves waiting out, so the real gap is not smaller.
4. **Start.** Twice as long as Pumpkin, which opens a world that exists.
5. **One player.** 14% more processor time than Calcite while walking.

In one early trial, before these runs, chunks to all 200 bots stopped for at least 1.5 s after about 30 of 473 each. The cause
is found and fixed (2026-12-24). A chunk that became ready for entities while a worker was packing it was never reported as
ready. Only four chunks may owe that report; once four did, no player got chunks any more. Besides, the tick could wait on a
full queue to the network thread while that thread slept. `pkg/bmc` has a test that slows the workers down on purpose; it failed before.

## The start: two numbers (2026-12-24)

Since this day bmc opens its port before it loads the world. Two times therefore say different things:

- **First status answer**: from starting the program until the server list gets an answer. The tables above measure this for
  all servers. How soon after it players can join the others was not measured.
- **World ready**: until bmc says "Listening on", when players can play. Who joins earlier waits until then.

`test-1`, `BMC_LTO=full`, 25 starts each, median (lowest–highest), ms; "before" is a build of 02:46 the same day:

| | first status answer | world ready |
|---|---:|---:|
| bmc before, new world | 160 (154–229) | 160 (154–229) |
| bmc before, world there | 157 (155–161) | 157 (155–160) |
| bmc now, new world | 3.9 (3.4–6.6) | 322 (317–335) |
| bmc now, world there | 4.0 (3.7–6.0) | 320 (317–331) |

The world takes twice as long as before because tables for mobs came in the same night, not because of the open port: a build
with the open port but without those tables was ready after 185 ms. Compare "world ready", not the first answer, when the
question is how soon somebody can play.

**Since then** (same day, `test-1`, medians of 11 to 15 starts, new world / world there): 178 to 181 / 182 to 183 ms after the mob
tables stopped looking up tags for every block, and 161 to 162 / 160 to 164 ms with the generator loaded beside the rest. By 09:15
new tables of items had made it slower again, 241 / 241 ms. The first status answer stayed between 4 and 6 ms when nothing
else was wrong with the machine.

Four builds of that day by turns in one run (`test-1`, `BMC_LTO=full`, medians of 11 starts each, 15:44 UTC), ms:

| state of | world ready, new world | world ready, world there | first status answer |
|---|---:|---:|---:|
| 09:15 | 253 | 254 | 7 to 8 |
| 10:29 (the value noted until then) | 171 | 173 | 6 to 7 |
| 11:52 | 172 | 176 | 7 |
| 14:33 | 129 | 122 | 7 to 10 |

The last step comes mostly from working out the tables of mobs beside the rest of the start. The same programs were
up to a sixth faster in runs at other hours (the last one 109 / 105 ms), so compare only numbers of one run.

`tools/bench/start-check FOLDER` tells within half a minute whether a full-LTO build starts more than 15 % slower than the value in
`tools/bench/start.json` (129.4 / 123.0 ms, noted 24 December 16:07), and measures it by turns with the program that value came from, so that a slow machine is
not taken for a slow server. Run it after merges that add tables. After the start became faster on purpose, note the new value with
`--note`.

## bmc again, a day later (2026-12-24)

The tables above are of 23 December. This is bmc alone on 24 December at 08:00 UTC, on the same machine: chunk loading,
entity tracking, collisions and spawning made faster since, and much added to what a tick does (mobs, eating and fighting,
statistics, saving). Players walk away from each other in a flat world. Tick times are now the server's own (`tick query`).
Middle of three runs, one run each for 50 and 500; Calcite's column is from the tables above.

| | bmc, tick / 99th percentile, ms | Calcite, the same | bmc, CPU of all threads per tick, ms | Calcite |
|---|---|---|---|---|
| 1 bot | 0.60 / 3.0 | 0.70 / 3.1 | 0.84 | 1.22 |
| 50 bots | 1.8 / 4.0 | 1.8 / 5.2 | 3.2 | 5.8 |
| 200 bots | 4.9 / 9.2 | 4.6 / 6.8 | 9.4 | 13.4 |
| 500 bots | 12.0 / 19.7 | 19.8 / 36.7 | 23.1 | 45.6 |
| 200 bots, mobs on in bmc | 7.3 / 10.9 | not measured | 11.6 | not measured |

- **The machine adds to the longest ticks**, by how much changes with the hour. `tools/bench/noise.c` times exactly 4.00 ms
  of work 20 times a second with nothing else running: 99th percentile 7.1 ms on this day. With the least disturbance seen
  (0.8 % of the time taken by the host instead of about 3 %) 200 bots gave 4.0 and 5.8 ms, one run. The Calcite numbers are of
  another day, so small differences in the 99th percentile say nothing.
- **Joining got slower.** 200 bots had all their chunks after 1,436 ms instead of 1,211, since chunks are looked for on the
  disk before they are made. Then flat worlds began to be made by the real generator, as in vanilla, instead of copying
  one chunk: 1,885 ms. Taking in finished chunks between two ticks, as vanilla does, brings that to 1,371 ms (each the
  middle or mean of three runs). A join costs 6.7 ms of processor time now, 4.75 ms on 23 December.
- **Not every difference of this day was the server's.** `tools/build --symbols` left link-time optimisation out until 24 December
  19:30 UTC, even with `BMC_LTO=full`. Programs with and without it were compared with each other, and it alone makes some
  milliseconds of a tick with 200 players. `size bmc` tells them apart: the column `data` was 162 to 167 KB with it and 118 to
  120 KB without. The 7.4 to 9.4 ms per join that were measured for builds of 12:07 and 13:11 are such cases.
- **200 bots, mobs on, in the evening** (`test-1`, full link-time optimisation on both sides, by turns, three runs each):
  build of 11:22, tick 6.7 to 7.4 ms, 99th percentile 12.7 to 15.8, 46 KB a second for each player; state of 16:01, which has the
  locator bar, 9.6 to 11.3 ms, 13.1 to 21.9, 100 KB. The locator bar was far dearer at first: made cheaper it took the tick from
  14.7 and 16.2 ms to 10.4 and 10.7 (two runs each, both without link-time optimisation).
- **A new hot list** (`tools/size/hot.txt`, the functions built for speed): 3,527 names instead of 2,278, made from profiles of this day.
  Both full link-time optimisation, the same source of 24 December 18:12 UTC, by turns on `test-1`, mobs on. 200 walking bots: tick 11.2 and
  10.7 ms with the old list, 9.5 and 10.0 with the new one; tick thread 10.25 and 10.5 against 9.58 and 9.75 (7 % less). Start: 132 and 130 ms
  with a new world, 126 and 127 with a kept one. New terrain at view distance 32: 583 and 569 chunks a second, 5.99 and 6.10 ms of processor
  time each (means of three runs that overlap, so perhaps chance: both lists hold `mcgen`, `mcfeat` and `mcchunk` whole). The program grows from 19,805,712 to 20,734,336 bytes.
- **What joining costs, taken apart** (200 bots, full link-time optimisation, two runs each): builds of 08:31 and 09:19 took 3.5 to
  3.9 and 6.0 to 6.6 ms for each join, but 2.9 to 3.3 and 4.2 to 4.3 when somebody had been there before and every chunk was made
  (`--only joinmade`). So about half of that step is the flat world's chunks, made once by the real generator.
- What one walking player is sent went from 1.79 to 0.73 KB a second, mostly through smaller chunk packets.

## Where time and memory go when making terrain (2026-12-24)

One player, view distance 32, 3,725 chunks, `test-1`, a `BMC_LTO=full` build (12.8 MB). The tables above are older and
from a build without link-time optimisation.
Newer numbers are in the next two sections.

| | median of 3 (lowest–highest) |
|---|---:|
| Chunks per second | 290 (282–295) |
| CPU per chunk, ms | 7.83 (7.64–7.98) |
| Peak memory, MB | 536 (534–539) |

The goals are 4.5 ms and 500 MB: both are missed. Since the same morning bmc also saves chunks while it makes them, 0.94 ms
of the 7.83. Before the two last changes to what is kept in memory (chunks given back early, buffers shared) the peak was 578 MB.

Largest costs, with all that they call, from 1,000 samples a second with callers (`CALLERS=1 tools/size/sample`); the
sampled run took 8.5 ms per chunk, so read them as shares:

| ms per chunk | what | package |
|---:|---|---|
| 3.2 | terrain: noise and density 1.29, blocks and surface 0.97, carvers 0.28 | `mcgen` |
| 1.9 | light 1.4 and unpacking of blocks and biomes; 0.56 of the light is on the tick thread | `mcworld`, `bmc` |
| 1.5 | ores, plants and other features (`place_ore` alone 0.41) | `mcfeat`, `mcchunk` |
| 0.9 | saving: zlib level 6 alone 0.69 | `mcsave`, `mcanvil` |
| 0.9 | packing and unpacking half-made chunks between steps | `mcchunk` |
| 0.35 | compressing the packets | `mcwire` |

Memory at the peak before those two changes, estimated from one allocation in every 32 KB (`tools/size/live.c`), 495 MB in all:
`mcchunk` 145 (111 of it chunks the workers hold), `bmc` 92, `mcworld` 80 (light), `mcgen` 63, packets kept for players who
come later 32, `mcticket` 21.

zlib levels for saving, 1,296 saved chunks, one core: level 6 takes 220 µs and 7,939 bytes on disk a chunk, level 3 takes
118 µs and 8,545 bytes (7.6% more), level 2 75 µs and 9,083 bytes (14% more).

## Making terrain against Calcite, and what both really make (2026-12-24, evening)

One player, view distance 32, a new world, 4 cores (`test-1`), two runs each in turns; the host took 2.2 to 2.6% of the
processor time away (`stolenPercent`). bmc is the merged state of about 15:10, `BMC_LTO=full`; Calcite is the nightly of
2026-12-23. Both runs of each:

| | bmc | Calcite |
|---|---:|---:|
| CPU per chunk sent, ms | 6.73, 6.77 | 5.43, 5.65 |
| Chunks sent per second | 496, 502 | 513, 474 |
| KB sent per chunk | 6.13, 6.12 | 5.51, 5.52 |
| Peak memory, MB | 551, 551 | 607, 611 |

bmc alone, with 0.8 to 0.9% taken away, needed 6.51 and 6.60 ms. So bmc still needs about a fifth more processor time than Calcite.

Later the same evening, with four savings in features and in unpacking half-made chunks, and with a test client that needs
less processor time: three runs each in turns, median (lowest-highest), 1.6 to 3.3% taken away. bmc is the state of about 18:00.

| | bmc | Calcite |
|---|---:|---:|
| CPU per chunk sent, ms | 6.48 (6.30-6.56) | 5.46 (5.40-5.47) |
| Chunks sent per second | 503 (499-536) | 509 (502-510) |
| KB sent per chunk | 6.10 (6.09-6.11) | 5.51 (5.50-5.54) |
| Peak memory, MB | 539 (539-541) | 616 (612-616) |

So bmc needs 19% more processor time, makes chunks about as fast and needs 12% less memory at its peak. The savings alone, bmc against
bmc in turns while 0.2 to 0.4% was taken away, three runs each: 6.14 ms (5.95-6.14) instead of 6.25 (6.24-6.36). How much
the host takes away changes bmc's figure by more than the savings do, so compare only runs made in turns.

The benchmark divides by the 3,725 chunks the player is sent, which form a circle. Servers finish more than that: vanilla's
tickets spread in a square, so 69 x 69 = 4,761 chunks are finished. Counted in the world each server had saved after a run:

| Chunks saved, by how far they were made | bmc | Calcite |
|---|---:|---:|
| finished (`full`) | 4,761 | 4,761 |
| `initialize_light` | 0 | 280 |
| `features` | 568 | 0 |
| `terrain` | 296 | 288 |
| `noise_biomes` | 0 | 296 |
| `structure_starts` | 2 | 2,656 |
| Saved world, MB | 79 | 252 |

- Both finish the same square, so the figures compare the same finished work. Per finished chunk bmc needs 5.1 to 5.3 ms, Calcite 4.2 to 4.4.
- bmc also makes 866 chunks partly. It does more in the outer rings than Calcite: 288 more chunks decorated and 296 more with
  terrain. It lights a chunk only when the blocks of its eight neighbours are final, so that a seed always gives the same light.
  By the profile's shares that costs about 0.2 ms per chunk sent (an estimate). It matters only at the edge
  of what is made: a player who walks on needs those chunks anyway.
- bmc doesn't save chunks that have only structure starts; it works them out again.

## Memory, and 200 mobs (2026-12-24, 07:05 state)

`BMC_LTO=full` builds on `test-1`, one player. RSS in MB. "Before" is the build of 01:48 the same day, "now" the
state of 07:05 with the allocator setting published at 07:41; median (lowest-highest) of the rounds.

| | before | now | rounds |
|---|---:|---:|---:|
| Nobody online, 20 s after the start | 101 | 64 (64-64) | 3 |
| Player standing, view 10 | 243 | 152 (152-153) | 3 |
| 15 s after they left | 244 | 97 (96-97) | 3 |
| Tick while walking, view 10, ms | 1.37 | 2.01 (1.95-2.01) | 3 |
| View 32, peak | 543-547 | 512 (511-515) | 5 |
| View 32, CPU per chunk, ms | 6.3-6.5 | 6.92 (6.84-7.79) | 5 |
| View 32, chunks per second | 322-337 | 306 (257-309) | 5 |
| View 32, CPU per chunk with zlib level 6 for saving, ms | 6.3-6.5 | 7.16 (7.15-7.24) | 3 |

The goals of 30 MB idle and 120 MB with one player are missed. The server did less at 01:48. In a profile of the tick
(45 s of walking, `--symbols` build) natural spawning is 25% and living mobs 14%, both new; random block ticks are 28%.
The difference per chunk at view 32 is saving: at 01:48 chunks were not saved while they were made. The same build (07:04,
zlib level 6, three rounds in turns) takes 7.97 ms (7.88-7.97) with saving, 41 MB of region files, and 7.15 ms (7.10-7.16)
after `save-off`. A build of 00:30, before saving, took 7.37 and 7.40 ms on the same morning, so making terrain has not become slower.

Flat world, view 10, 200 mobs of 20 kinds within 20 blocks of the player, three rounds:

| | player alone | with 200 mobs |
|---|---:|---:|
| Memory, MB | 76 (76-76) | 84 (84-84) |
| Tick, ms | 0.50 (0.47-0.51) | 2.45 (2.31-2.46) |
| Tick, 99th percentile, ms | 0.94 (0.90-0.96) | 5.73 (5.65-5.80) |
| Allocations per tick (one run, 06:08 state, Blood's store of freed memory off) | 17 | 76 |

The most allocations come from telling clients about mobs (16), step sounds (about 17) and path finding (13).

The allocator gives blocks from 1 MB on a mapping of their own (`OWN_MAPPING` in `pkg/bmc/idle.blood`). With 128 KB, as
before, the peak at view 32 was about 10 MB lower, but page faults cost 0.2 to 0.3 ms per chunk.

What the heap holds with nobody online, 49.6 MB, from samples of the 04:54 state: `mcdata` 9.3, `mcitem` 7.4, `bmc` 5.5,
`mcgen` 5.0, `mcadv` 3.7 (smaller since), `mcstruct` 2.9, `mcfeat` 2.8, `mcphys` 2.0, `mcchunk` 1.7, `mcanvil` 1.4,
`mcbrain` 1.2, `mcblock` 1.2, others below 1 each.

## Memory again (2026-12-24, 12:40 state)

What one merge saved: compact copies of the data set for the threads beside the tick, vanilla's English held once in the
game, and the generator's files let go after the start. Both `BMC_LTO=full` builds have the same other packages, on
`test-1`, view 10, RSS in MB. On known terrain the world had been walked before, so runs can be compared; three starts
of each build on one kept world. New terrain: two rounds, in turns.

| | before | with it |
|---|---:|---:|
| Known terrain: nobody online, 9 s after the start | 58 (58-58) | 54 (54-54) |
| Known terrain: player standing, 10 s after the last chunk | 132 (131-134) | 128 (128-129) |
| Known terrain: player standing, after 20 s | 129, 128 | 124, 124 |
| Known terrain: player standing, after 60 s | 126, 126 | 122, 122 |
| New terrain: nobody online, 20 s after the start | 63, 63 | 59, 59 |
| New terrain: player standing | 153, 153 | 150, 149 |
| New terrain: 15 s after they left | 96, 96 | 94, 92 |
| New terrain: tick while walking, ms | 1.78, 1.96 | 2.01, 1.75 |

Freed memory goes back 13 and 45 s after the last new chunk (`STILL_AFTER` in `pkg/bmc/idle.blood`), so the value after 60 s
is the lasting one. The goals of 30 MB idle and 120 MB with one player are still missed, the second by 2 MB. What is left to save: `GAPS.md`, "Memory".

## One player, normal difficulty (2026-12-24, 16:23 state)

One `BMC_LTO=full` build on `test-1`, the server on 4 processors, view 10, normal terrain with structures, difficulty
normal, a player in survival who stands still. Resident memory (`VmRSS`) in MB, the program's own code included; "own" is what
belongs to the server alone (`RssAnon`).

| | resident | own |
|---|---:|---:|
| New terrain, right after the last chunk (3 starts) | 244 (243-248) | 224 (224-228) |
| New terrain, 10 s later | 227 (225-229) | 208 (205-209) |
| New terrain, 60 s later | 153 (150-153) | 133 (131-134) |
| Known terrain, 60 s after its last chunk (6 starts) | 121 (118-123) | 102 (99-103) |

One more start on known terrain is left out: at 60 s it had 68 MB, with heap and stacks nearly gone. Most likely the system
had moved part of it to the swap file, which was in use later that hour. That isn't proven: the server's log wasn't kept, so it may also
have been ending. The kernel's log shows no crash, and four more starts with their logs kept were normal.
The next measurement should count `VmSwap` too. The goal of 120 MB with one player is missed on known terrain by 1 MB, on new terrain by 33.

## How it is measured

- One rented machine, `test-1`, that does nothing else meanwhile, under a lock that all measurements share. The
  server has processors 0 to 3, the bots 4 to 7. The servers take turns within every run.
- Each start is in an empty folder. No server has internet (a network namespace of its own), nor sees the home folder
  or the other servers' folders.
- The same settings for all: offline mode, view and simulation distance 10, compression from 256 bytes, peaceful, no
  mobs, 1000 places. The world is flat for everything but the generation of terrain, which uses seed
  114862964781274189 with structures.
- **Start**: from starting the program until it answers a status ping, asked every 2 ms.
- **Memory**: PSS of the server's whole process tree, so shared libraries count once. "Peak" is the largest resident
  size (`VmHWM`), which counts the pages of the program file as well.
- **Joins**: 200 bots connect at the same moment, log in as a client does and ask for view distance 10.
- **Load**: bots log in 20 ms apart, wait for their chunks, then send a position every tick at walking speed. "Away
  from each other" is each in its own direction, so new chunks are needed all the time; "one crowd" is a circle of 3
  blocks. They stay in sight of each other in both.
- **Generation**: one player with view distance 32 enters a new world; the time until the last of about 3,725 chunks
  is there. It includes sending them, and the players' chunk rate that the server allows.
- The bots (`tools/bench/swarm.mjs`) read every frame's length but unpack only what they must answer. The table "Were
  the bots the limit?" shows how busy they were and how late their ticks came.

- A bot counts as settled when it has all 473 chunks of its view (3,725 at view distance 32) and none came for 1.5 s.
  A server that pauses for 10 s before that is listed under "What went wrong".
- The machine is a virtual one. Its host takes some processor time for other tenants, and all times and rates move
  with that. The share is recorded with every result ("stolen") and stands below the tables. Differences below about
  a third between servers whose runs overlap mean little.

## What is not comparable

- **bmc does less in a tick.** Mobs were missing in it when these tables were made, so they are switched off in the others
  (`gamerule spawn_mobs false`; now in bmc too, unless `tools/bench/run` is given `--mobs on`), but the others still run code that bmc does not have yet. Block entities have no
  contents in bmc's chunks. Its size will grow with what is still to be wired in. Measure again when that is done.
- **"Tick, ms" is not the same measure.** Pumpkin and Calcite report the time of their ticks themselves (`tick query`).
  bmc did not when the tables above were made, so for it they give the processor time of its tick thread in every 50 ms,
  which leaves out time spent waiting, and no winner is named. Since 2026-12-24 it answers `tick query` too, and `tools/bench` asks it. "CPU of all threads per tick" is measured from outside, the same for all.
- **A server that does not keep up looks cheaper than it is.** Traffic and use per tick are left out below 19 ticks a second.
- **Whether the generated terrain is right was not checked here**, only how fast it comes.
- All three are built for x86-64-v3 processors (AVX2): Pumpkin and Calcite are their projects' own nightly builds, and
  Blood compiles for x86-64-v3 unless told otherwise. (Until 24 December this page said that bmc ran on any x86-64: wrong.)
  bmc's portable build (`BMC_CPU=generic tools/build`, any x86-64) makes the same chunks bit for bit but needs more
  processor time for them. One player, view distance 32, 2 threads making chunks, both without `BMC_LTO`, 2 runs in turns on
  `test-1`: 239 and 249 chunks a second at 8.8 ms of CPU each, against 281 and 235 at 7.8 and 8.5 ms for x86-64-v3.
- Pumpkin's build needs glibc 2.43, newer than the machine's 2.41. It runs with Debian's `libc6` 2.43-9, unpacked in its
  own folder. Its flat world is a world of its own whose saved generator settings were changed to flat, as it has no
  setting for that; its start therefore opens an existing world, while bmc and Calcite make theirs.
- Pumpkin's compression level is its default, 4. The others have their own defaults.
- Switched off, as they would only fail without internet: telemetry, update checks, server list heartbeat, profile
  uploads, Bedrock support, and Calcite's recording of inputs and console dashboard.

## The others' own numbers

Calcite publishes these, measured by its authors on their Core i9-13900K. They were **not** checked here and cannot be
compared with the tables above.

| Chunks generated per second | 1 thread | 8 threads | 32 threads |
|---|---:|---:|---:|
| Calcite | 599 | 3,721 | 5,539 |
| Pumpkin | 129 | 519 | 1,346 |
| Fabric with C2ME | 83 | 665 | 1,265 |
| Paper | 90 | 668 | 797 |
| Vanilla | 63 | 230 | 253 |

With 100 bots in a flat world Calcite gives itself 0.472 ms a tick (99th percentile 1.259) and 68.3 MiB at its peak.
Mojang's own server was not started for any of this.

## Running it again

    tools/build && tools/bench/run --write

About 80 minutes; `--runs 1 --bots 50 --seconds 10` gives a first idea in a few. Raw results stay in
`~/.cache/bmc-ws/bench-results/`. The other servers are pinned by SHA-256 in `tools/bench/setup.sh`. Their projects
replace nightly builds, so a pinned file may be gone one day: the script then stops, and the new one has to be pinned.

**Calcite is measured only with `BENCH_CALCITE_EULA=accepted`**, which a person has to decide. It starts only when
Minecraft's EULA is accepted, and its first start fetches 5,672,648 bytes of the game's data from Mojang into its own
cache folder. Both were agreed to for these measurements. Calcite's folder with that data is
deleted when the measurements end, as it was after these, so a later run has to fetch it again, and needs that agreement. `BENCH_KEEP=1`
keeps the folder between runs that belong together. Pumpkin asks for neither; it is never built from source here,
because its build downloads Mojang's server.
