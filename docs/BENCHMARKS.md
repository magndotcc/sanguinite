# Benchmarks

bmc against Pumpkin (Rust) and Calcite (written in Calx), all for Minecraft 26.4.1, protocol 779, measured the same
way on the same machine by `tools/bench/run`. The tables below are written by that command; the rest is by hand.

<!-- measured: written by tools/bench/run -->
All: offline mode, peaceful, compression from 256 bytes, 1,000 places, processors 0 to 3 for the server and 4 to 7 for the bots, natural spawning off. Measured 2026-12-24 20:35 UTC on AMD EPYC, server on 4 processors, 16 GB, Linux 6.18.60-instabox; 3 runs each, 20 s per load.

| Server | Version | Files, MB |
|---|---|---|
| bmc | build of 2026-12-24 19:37, sha256 53ee808d47c8, x86-64-v3 (says 26.4.1, protocol 779) | bmc 18.8, bmc.dat 1.46, en_us.dat 0.10, mcgen.dat 0.11, start.dat 1.64, structures.dat 0.31, vanilla.pack 2.94 |
| pumpkin | nightly of 2026-12-24, commit a8c53eb, x86-64-v3 (says 26.4.1, protocol 779) | server 227 |
| calcite | nightly of 2026-12-24, commit 0eab04c, x86-64-v3 (says 26.4.1, protocol 779) | calcite 93.7, libwasmtime.so 29.9, boot.bin 3.30, vanilla-26.4.1.data 5.41 |

### Where bmc is behind

- 500 bots walking away from each other: tick by its own report, ms: bmc 31.8, calcite 18.4 (1.73 times worse)
- 200 bots walking away from each other: tick by its own report, ms: bmc 7.70, calcite 5.20 (1.48 times worse)
- 200 bots walking away from each other: tick by its own report, 99th percentile, ms: bmc 13.4, calcite 9.10 (1.47 times worse)
- 1 bot walking away from each other: memory (PSS), MB: bmc 133, calcite 98.5 (1.35 times worse)
- 200 bots walking in one crowd: KB per second per bot, of servers that keep up: bmc 126, pumpkin 96.3 (1.31 times worse)
- 200 bots walking away from each other: KB per second per bot, of servers that keep up: bmc 95.5, pumpkin 73.4 (1.30 times worse)
- 50 bots walking away from each other: KB per second per bot, of servers that keep up: bmc 23.3, pumpkin 18.2 (1.28 times worse)
- 500 bots walking in one crowd: tick by its own report, 99th percentile, ms: bmc 44.5, calcite 35.4 (1.26 times worse)
- 50 bots walking in one crowd: tick by its own report, ms: bmc 1.60, calcite 1.30 (1.23 times worse; the runs overlap)
- 500 bots walking away from each other: tick by its own report, 99th percentile, ms: bmc 40.8, calcite 33.7 (1.21 times worse; the runs overlap)
- 200 bots join at once: until the last one has every chunk, ms: bmc 1,415, calcite 1,173 (1.21 times worse)
- 50 bots walking away from each other: tick by its own report, ms: bmc 1.80, calcite 1.50 (1.20 times worse; the runs overlap)
- 50 bots walking away from each other: memory (PSS), MB: bmc 137, calcite 119 (1.14 times worse)
- Generating normal terrain for one player, view 32: CPU per chunk, ms: bmc 6.34, calcite 5.58 (1.14 times worse; the runs overlap)
- 50 bots walking in one crowd: tick by its own report, 99th percentile, ms: bmc 2.60, calcite 2.30 (1.13 times worse; the runs overlap)
- 500 bots walking in one crowd: tick by its own report, ms: bmc 31.2, calcite 27.9 (1.12 times worse; the runs overlap)
- 200 bots walking in one crowd: tick by its own report, ms: bmc 7.40, calcite 6.70 (1.10 times worse; the runs overlap)
- Generating normal terrain for one player, view 32: KB sent per chunk: bmc 6.12, calcite 5.54 (1.10 times worse)
- 500 bots walking away from each other: CPU, % of one processor: bmc 92.8, calcite 85.9 (1.08 times worse; the runs overlap)
- 500 bots walking away from each other: CPU of all threads per tick, ms: bmc 46.4, calcite 42.9 (1.08 times worse; the runs overlap)
- 1 bot walking away from each other: tick by its own report, 99th percentile, ms: bmc 2.70, pumpkin 2.51 (1.08 times worse; the runs overlap)
- 200 bots walking away from each other: memory (PSS), MB: bmc 183, calcite 172 (1.06 times worse; the runs overlap)
- Generating normal terrain for one player, view 32: KB sent per chunk: bmc 6.12, pumpkin 5.86 (1.04 times worse)
- 1 bot walking away from each other: tick by its own report, 99th percentile, ms: bmc 2.70, calcite 2.60 (1.04 times worse; the runs overlap)
- 200 bots walking in one crowd: tick by its own report, 99th percentile, ms: bmc 12.0, calcite 11.6 (1.03 times worse; the runs overlap)
- 1 bot walking away from each other: memory (PSS), MB: bmc 133, pumpkin 129 (1.03 times worse)
- 200 bots join at once: CPU per join with its chunks, ms: bmc 8.90, calcite 8.70 (1.02 times worse; the runs overlap)
- 1 bot walking away from each other: KB per second per bot, of servers that keep up: bmc 0.81, calcite 0.80 (1.01 times worse; the runs overlap)
- 200 bots join at once: KB sent per join with its chunks: bmc 152, calcite 152 (1.00 times worse; the runs overlap)

Against pumpkin and calcite bmc is ahead in 91 of 120 comparisons that have a better side.

### Size and start

Until a status ping is answered, in a new folder and again in the same one; flat world without structures, view and simulation distance 10, natural spawning off. Pumpkin gets its flat world ready-made. bmc answers before its world is loaded, so this is not how soon players can join.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Program and data files, MB | 25.4 | 227 | 132 |
| First start in an empty folder until it answers, ms | 8.17 (6.91–14.6) | 30.8 (24.4–38.9) | 159 (159–173) |
| Start with the world there, ms | 9.55 (8.30–16.5) | 30.1 (26.5–31.1) | 147 (126–152) |

### Nobody online

15 s, beginning 10 s after the start; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Memory (PSS), MB | 46.8 (46.1–53.7) | 85.4 (69.8–87.3) | 65.4 (63.7–66.0) |
| CPU, % of one processor | 0.53 (0.47–0.53) | 0.73 (0.47–0.73) | 1.07 (1.00–1.13) |

### 200 bots join at once

200 connections in the same moment, 3 s after the start, into a new world; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Joins per second | 451 (438–481) | 135 (133–148) | 278 (278–291) |
| Median time to be in the world, ms | 407 (390–415) | 698 (591–699) | 674 (667–684) |
| Until the last one has every chunk, ms | 1,415 (1,379–1,427) | 2,467 (2,404–2,472) | 1,173 (1,136–1,193) |
| CPU per join with its chunks, ms | 8.90 (8.20–9.30) | 45.3 (44.6–45.5) | 8.70 (8.60–8.85) |
| KB sent per join with its chunks | 152 (151–157) | 327 (326–327) | 152 (151–154) |
| Peak memory, MB | 199 (197–200) | 468 (455–476) | 311 (310–313) |

### One chunk of the flat world on the wire

Median of the chunks around the spawn point; compression from 256 bytes; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Bytes sent | 113 | 129 | 122 (122–123) |
| Bytes before compression | 7,260 | 7,263 | 7,260 |
| Layers of sky light in it (2,048 bytes each) | 2.00 | 2.00 | 2.00 |

### Generating normal terrain for one player, view 32

New normal world with structures, seed 114862964781274189, view distance 32, simulation distance 10, one bot that stands still, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Chunks per second | 543 (508–566) | 141 (118–145) | 528 (380–552) |
| CPU per chunk, ms | 6.34 (6.21–6.50) | 15.4 (15.1–16.5) | 5.58 (5.38–6.30) |
| KB sent per chunk | 6.12 (6.10–6.14) | 5.86 (5.86–5.86) | 5.54 (5.50–5.54) |
| Peak memory, MB | 539 (536–542) | 562 (559–569) | 608 (607–608) |

### 1,000 cows around one player

Summoned two blocks apart, the bot stands among them; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| Tick by its own report, ms | 5.50 (5.40–6.10) | 10.9 (10.4–15.5) | 8.60 (8.50–9.10) |
| Tick by its own report, 99th percentile, ms | 8.60 (8.20–9.40) | 16.4 (15.4–28.3) | 14.0 (12.9–14.1) |
| CPU of all threads per tick, ms | 5.57 (5.52–6.02) | 12.2 (12.0–14.6) | 10.1 (9.75–10.6) |
| Memory (PSS), MB | 93.0 (92.9–95.3) | 147 (145–152) | 144 (144–144) |

### 1 bot walking away from each other

20 s, beginning 3 s after the last bot has its chunks; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 1.80 (1.75–1.95) | 2.84 (2.50–2.90) | 2.10 (1.75–2.20) |
| CPU of all threads per tick, ms | 0.90 (0.87–0.97) | 1.42 (1.25–1.45) | 1.05 (0.87–1.10) |
| Tick by its own report, ms | 0.50 | 0.87 (0.74–0.96) | 0.60 (0.50–0.60) |
| Tick by its own report, 99th percentile, ms | 2.70 (2.60–2.70) | 2.51 (2.40–3.74) | 2.60 (2.50–3.00) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 133 (131–138) | 129 (124–130) | 98.5 (94.7–99.1) |
| KB per second per bot, of servers that keep up | 0.81 (0.73–0.91) | 0.97 (0.97–0.97) | 0.80 (0.79–0.95) |
| Packets per second per bot, of servers that keep up | 14.8 (14.0–17.4) | 16.3 (16.3–16.3) | 20.8 (20.8–24.7) |
| Entities but players at the end | 0 | 0 | 0 |
| Bots thrown out | 0 | 0 | 0 |

### 50 bots walking away from each other

20 s, beginning 3 s after the last bot has its chunks; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 7.79 (6.64–9.23) | 19.6 (17.9–24.4) | 8.74 (6.85–15.5) |
| CPU of all threads per tick, ms | 3.89 (3.32–4.61) | 9.78 (8.94–12.2) | 4.37 (3.42–7.77) |
| Tick by its own report, ms | 1.80 (1.70–2.00) | 3.69 (2.79–5.24) | 1.50 (1.30–1.70) |
| Tick by its own report, 99th percentile, ms | 3.50 (3.00–6.40) | 9.27 (7.28–13.0) | 4.10 (2.40–5.60) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 137 (136–138) | 238 (232–240) | 119 (116–120) |
| KB per second per bot, of servers that keep up | 23.3 (23.3–23.5) | 18.2 (18.2–18.2) | 23.7 (23.6–23.8) |
| Packets per second per bot, of servers that keep up | 1,206 (1,200–1,216) | 1,887 (1,886–1,888) | 1,212 (1,208–1,217) |
| Entities but players at the end | 0 | 0 | 0 |
| Bots thrown out | 0 | 0 | 0 |

### 50 bots walking in one crowd

20 s, beginning 3 s after the last bot has its chunks; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 5.20 (5.09–5.74) | 22.1 (21.4–26.6) | 8.14 (7.99–12.2) |
| CPU of all threads per tick, ms | 2.60 (2.54–2.87) | 11.0 (10.7–13.3) | 4.07 (4.00–6.11) |
| Tick by its own report, ms | 1.60 (1.50–1.70) | 3.70 (3.60–5.28) | 1.30 (1.30–1.60) |
| Tick by its own report, 99th percentile, ms | 2.60 (1.90–3.60) | 8.91 (8.48–11.2) | 2.30 (1.80–4.30) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 91.9 (91.2–92.8) | 217 (216–221) | 113 (109–114) |
| KB per second per bot, of servers that keep up | 25.1 (25.0–25.6) | 27.6 (27.5–27.7) | 29.8 (29.8–30.8) |
| Packets per second per bot, of servers that keep up | 1,397 (1,374–1,422) | 2,467 (2,453–2,472) | 1,554 (1,546–1,587) |
| Entities but players at the end | 0 | 0 | 0 |
| Bots thrown out | 0 | 0 | 0 |

### 200 bots walking away from each other

20 s, beginning 3 s after the last bot has its chunks; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 25.4 (23.8–30.0) | 163 (157–181) | 30.8 (29.0–37.5) |
| CPU of all threads per tick, ms | 12.7 (11.9–15.0) | 81.5 (78.6–90.4) | 15.4 (14.5–18.8) |
| Tick by its own report, ms | 7.70 (7.10–9.00) | 25.4 (22.1–25.5) | 5.20 (5.00–5.40) |
| Tick by its own report, 99th percentile, ms | 13.4 (10.7–18.2) | 45.4 (43.0–55.3) | 9.10 (7.00–9.30) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 183 (168–183) | 478 (474–480) | 172 (170–173) |
| KB per second per bot, of servers that keep up | 95.5 (94.6–95.8) | 73.4 (73.1–73.5) | 98.8 (97.7–98.9) |
| Packets per second per bot, of servers that keep up | 5,109 (5,014–5,129) | 7,619 (7,589–7,637) | 5,113 (5,048–5,114) |
| Entities but players at the end | 0 | 0 | 0 |
| Bots thrown out | 0 | 0 | 0 |

### 200 bots walking in one crowd

20 s, beginning 3 s after the last bot has its chunks; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 23.5 (23.2–28.8) | 166 (145–190) | 37.3 (31.1–49.0) |
| CPU of all threads per tick, ms | 11.8 (11.6–14.4) | 83.0 (72.5–95.1) | 18.6 (15.5–24.5) |
| Tick by its own report, ms | 7.40 (7.30–9.00) | 25.6 (22.2–32.2) | 6.70 (5.70–7.70) |
| Tick by its own report, 99th percentile, ms | 12.0 (11.4–16.3) | 40.9 (38.3–62.5) | 11.6 (7.30–19.0) |
| Ticks per second | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 127 (124–129) | 465 (463–465) | 167 (166–169) |
| KB per second per bot, of servers that keep up | 126 (124–128) | 96.3 (95.8–97.2) | 161 (159–161) |
| Packets per second per bot, of servers that keep up | 7,744 (7,631–7,930) | 8,844 (8,797–8,929) | 8,626 (8,435–8,643) |
| Entities but players at the end | 0 | 0 | 0 |
| Bots thrown out | 0 | 0 | 0 |

### 500 bots walking away from each other

20 s, beginning 3 s after the last bot has its chunks; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 92.8 (85.5–95.2) | 375 (326–386) | 85.9 (82.9–94.8) |
| CPU of all threads per tick, ms | 46.4 (42.7–47.4) | – | 42.9 (41.5–47.4) |
| Tick by its own report, ms | 31.8 (30.7–36.4) | 203 (174–210) | 18.4 (18.1–20.5) |
| Tick by its own report, 99th percentile, ms | 40.8 (37.6–71.6) | 4,599 (4,200–4,669) | 33.7 (31.3–38.0) |
| Ticks per second | 20.0 (20.0–20.1) | – | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 261 (249–271) | 1,007 (1,001–1,008) | 417 (416–423) |
| KB per second per bot, of servers that keep up | 250 (239–252) | – | 270 (270–274) |
| Packets per second per bot, of servers that keep up | 13,502 (12,760–13,692) | – | 13,870 (13,784–14,066) |
| Entities but players at the end | 0 | 0 | 0 |
| Bots thrown out | 0 | 0 | 0 |

### 500 bots walking in one crowd

20 s, beginning 3 s after the last bot has its chunks; flat world without structures, view and simulation distance 10, natural spawning off.

| | bmc | pumpkin | calcite |
|---|---:|---:|---:|
| CPU, % of one processor | 91.9 (91.1–95.7) | 389 (359–390) | 107 (104–108) |
| CPU of all threads per tick, ms | 45.9 (45.6–47.8) | – | 53.7 (51.8–54.2) |
| Tick by its own report, ms | 31.2 (29.7–31.5) | 185 (168–193) | 27.9 (27.7–30.1) |
| Tick by its own report, 99th percentile, ms | 44.5 (40.7–45.2) | 4,374 (2,326–4,509) | 35.4 (32.3–36.0) |
| Ticks per second | 20.0 (20.0–20.0) | – | 20.0 (20.0–20.0) |
| Memory (PSS), MB | 249 (244–254) | 1,000 (984–1,001) | 391 (382–392) |
| KB per second per bot, of servers that keep up | 373 (345–379) | – | 514 (509–518) |
| Packets per second per bot, of servers that keep up | 24,031 (22,087–24,368) | – | 27,576 (27,368–27,911) |
| Entities but players at the end | 0 | 0 | 0 |
| Bots thrown out | 0 | 0 | 0 |

### Were the bots the limit?

| Bots | | Highest CPU of the bots, % (of 400) | 99th percentile of their lateness, ms |
|---:|---|---:|---:|
| 1 | spread | 1.85 | 1.13 |
| 50 | spread | 11.1 | 3.13 |
| 50 | crowd | 10.4 | 2.20 |
| 200 | spread | 21.5 | 3.38 |
| 200 | crowd | 23.5 | 3.03 |
| 500 | spread | 53.1 | 6.35 |
| 500 | crowd | 73.9 | 10.5 |

The host took 0.95% (0.05–17.8) of this rented machine's processor time for others while it measured, which moves every time and rate in here.

### What went wrong

- pumpkin did not keep up with 500 bots (spread) in 3 runs: too few time packets reached the bots to count its ticks, 203 ms a tick by its own report
- pumpkin did not keep up with 500 bots (crowd) in 3 runs: too few time packets reached the bots to count its ticks, 185 ms a tick by its own report
<!-- end of measured -->

## What the numbers say (2026-12-24)

By hand, from the tables above: medians of three runs, spread over two hours (20:35 to 22:30 UTC) with other measurements
in between. All three servers now report their own tick time, so it counts as won or lost. Where bmc is behind, worst first:

1. **Ticks with many players who walk away from each other.** 500 players: 31.8 ms against Calcite's 18.4; 200: 7.7 against 5.2.
   The processor time of all threads is about the same (46 and 43 ms a tick with 500), less with 200 (12.7 and 15.4). In the
   morning of the same day bmc needed 12.0 ms with 500 (one run, further down), so much of it is new. The cause was the locator bar: the same
   program without it needed 15.7 ms with 500 and 5.2 with 200. **Made cheaper on 25 Dec**, with the same packets in the same order; old and new
   program by turns on one machine, three runs each, median (all runs), no player lost:

   | Players apart | Tick before | Tick now | Slowest 1% before | Slowest 1% now | Processor time a tick before | now |
   |---|---|---|---|---|---|---|
   | 500 | 34.3 ms (33.9 to 37.1) | 18.0 ms (17.8 to 23.2) | 78.7 ms | 39.3 ms | 45.8 ms | 30.2 ms |
   | 200 | 9.4 ms (8.4 to 10.1) | 6.7 ms (6.0 to 6.7) | 25.7 ms | 12.6 ms | 14.8 ms | 12.3 ms |

   **A small second step the same day**, for those who cross two block edges in one tick, measured with Calcite by turns, four runs each, no player
   lost. Machine and hour differ from the table above, so compare only within this one. The program with the second step also has other changes
   of about an hour and a half, and most of the difference is theirs: the bar's share of all processor time went from 15.9% to 13.5% only:

   | Players apart | First step | Second step | Calcite |
   |---|---|---|---|
   | 500, tick | 15.0 ms (13.7 to 16.0) | 12.4 ms (11.6 to 14.5) | 19.1 ms (17.0 to 21.2) |
   | 500, slowest 1% | 27.5 ms | 19.6 ms | 36.9 ms |
   | 200, tick | 4.8 ms (4.1 to 5.0) | 4.5 ms (3.8 to 5.0) | 5.0 ms (3.9 to 6.6) |

   With 200 the three are too close to tell apart. The tables above still show the program from before both.
2. **Memory with few players on the move.** One walking player: 133 MB, Calcite 98, Pumpkin 129.
3. **200 players who join at once** have all their chunks after 1.4 s, with Calcite after 1.2 s. They are in the world sooner, though.
4. **Terrain** costs 14% more processor time per chunk than Calcite's, with overlapping runs, and 10% more bytes.
5. **Traffic.** Pumpkin sends each of 200 players about a quarter less than bmc and Calcite do. Whether it leaves something out was not looked into.

With 1,000 cows around one player bmc's tick is the shortest: 5.5 ms, Calcite 8.6, Pumpkin 10.9. Pumpkin did not keep up with 500 players in any run.

In one early trial, before the runs of 23 December, chunks to all 200 bots stopped for at least 1.5 s after about 30 of 473 each. The cause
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

This is bmc alone on 24 December at 08:00 UTC, on the same machine as the tables above, which are of the evening: chunk loading,
entity tracking, collisions and spawning made faster since, and much added to what a tick does (mobs, eating and fighting,
statistics, saving). Players walk away from each other in a flat world. Tick times are now the server's own (`tick query`).
Middle of three runs, one run each for 50 and 500; Calcite's column is from tables of 23 December that stood above until the evening.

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
- **Joining after the light fix** (200 bots, `test-1`, full link-time optimisation, by turns, two runs each). A chunk that comes with
  its light no longer has its neighbours' light sent again. Against a build with shared packets but without that fix: 4.9 and 5.2 ms of
  processor time per join instead of 9.1 and 9.65; 2.75 and 2.7 instead of 7.3 and 7.45 when all chunks are made already. Longest pause 27
  and 7 ms instead of 180 and 324. Joins per second did not grow (607 and 555, before 626 and 585). The newer build (state of 24 December
  20:13 UTC) also has the new hot list and other work of these hours, so not all of it is the fix.
- **A limit for every build:** `tools/bench/tick-check FOLDER` (full link-time optimisation) fails when 200 walking bots, mobs on, cost more
  than 25 % more than noted in `tick.json`: 9.0 ms of the tick thread, 27 % of a processor, 99 KB a second for each player (24 December 20:53).
- **A new hot list** (`tools/size/hot.txt`, the functions built for speed): 3,527 names instead of 2,278, made from profiles of this day.
  Both full link-time optimisation, the same source of 24 December 18:12 UTC, by turns on `test-1`, mobs on. 200 walking bots: tick 11.2 and
  10.7 ms with the old list, 9.5 and 10.0 with the new one; tick thread 10.25 and 10.5 against 9.58 and 9.75 (7 % less). Start: 132 and 130 ms
  with a new world, 126 and 127 with a kept one. New terrain at view distance 32: 583 and 569 chunks a second, 5.99 and 6.10 ms of processor
  time each (means of three runs that overlap, so perhaps chance: both lists hold `mcgen`, `mcfeat` and `mcchunk` whole). The program grows from 19,805,712 to 20,734,336 bytes.
- **A changed chunk goes out once** (25 Dec). A chunk whose light, blocks or biomes changed after its packet was made ahead used to go out as it was, with
  corrections right behind it. Now the packet is made anew, once for everybody in that tick. Light updates per player while 20 join on normal
  land (`test-spot`): 337 before, 161 after, 3.4 to 0.5 MB unpacked; of those, about 190 came together with their chunk before and 20 do now. Flying: 607 and
  533, where nearly all come later. About half of all change nothing, which vanilla's rule makes too: it names every section
  around a block whose light is written. On flat land there are none. What a join costs did not change measurably (200 bots, `test-1`, full link-time
  optimisation, by turns, three runs each; the older build is of 24 Dec 20:26, so other changes are in it too): 4.75, 5.2 and 5.7 ms of processor time before,
  5.15, 5.2 and 6.1 after; with chunks made before 2.55, 2.85 and 2.75, and 2.7, 2.85 and 2.95. The host took up to 5% for others in the last run.
- **A walking mob's move** (25 Dec, `tools/pkgtest mcphys bench`, `test-3`, medians of two rounds): 325 and 333 ns before, 314 and 313 with a leaner walk
  over the blocks around, 195 and 194 where the world can say that no fence, wall or moving piston is near (`BlockAccess.may_have_large`; the server keeps
  one bit per section for it). On the server that is little: 200 walking bots with mobs, the same source with and without the bits, full link-time optimisation, by
  turns on `test-1`, three runs each: tick thread 9.0, 9.4 and 10.1 ms with them, 9.7, 9.65 and 10.1 without. The runs overlap, and the host took 1 to 6 %
  for others, so 3 % is a guess and no proof.
- **A blast beside a great body** (25 Dec, the same benchmark and machine): what a body is exposed to is worked out from lines to every half block of it. The blocks between
  are now looked up once for all lines (`mcphys/blast_shade.blood`): beside the dragon 1.8 and 1.9 ms instead of 3.15, beside a body of 32 blocks 19 and 20
  instead of 37 and 38, beside a ravager 24 microseconds instead of 32 and 34. Small bodies are done as before.
- **What joining costs, taken apart** (200 bots, full link-time optimisation, two runs each): builds of 08:31 and 09:19 took 3.5 to
  3.9 and 6.0 to 6.6 ms for each join, but 2.9 to 3.3 and 4.2 to 4.3 when somebody had been there before and every chunk was made
  (`--only joinmade`). So about half of that step is the flat world's chunks, made once by the real generator.
- What one walking player is sent went from 1.79 to 0.73 KB a second, mostly through smaller chunk packets.

## Where time and memory go when making terrain (2026-12-24)

One player, view distance 32, 3,725 chunks, `test-1`, a `BMC_LTO=full` build (12.8 MB).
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

The state of about 21:20, again three runs each in turns, median (lowest-highest), 0.3 to 0.5% taken away. Since 18:00 a chunk
that arrives with its light no longer counts as changed light of its neighbours, and the first block count is not done twice:

| | bmc | Calcite |
|---|---:|---:|
| CPU per chunk sent, ms | 5.81 (5.76-5.81) | 5.15 (5.11-5.22) |
| Chunks sent per second | 624 (617-638) | 567 (559-569) |
| KB sent per chunk | 5.70 (5.66-5.70) | 5.50 (5.48-5.54) |
| Peak memory, MB | 535 (534-539) | 608 (606-617) |

bmc needs 13% more processor time, makes chunks 10% faster and needs 12% less memory at its peak. Against its own state of 18:00, in turns
with 1.2 to 2.3% taken away: 6.01 ms (5.98-6.02) instead of 6.34 (6.24-6.40).

The state of 2026-12-25, about 13:00, four runs each in turns on both measuring machines, median (lowest-highest). Most runs had 0.2 to
1.2% taken away; on `test-1` the last run of each had 1.6 and 1.9%:

| | bmc, `test-1` | Calcite, `test-1` | bmc, `test-3` | Calcite, `test-3` |
|---|---:|---:|---:|---:|
| CPU per chunk sent, ms | 5.71 (5.50-5.97) | 5.30 (5.22-5.81) | 4.59 (4.51-4.64) | 4.45 (4.33-4.58) |
| Chunks sent per second | 632 (587-656) | 553 (484-567) | 750 (738-766) | 629 (615-641) |
| KB sent per chunk | 5.54 (5.53-5.56) | 5.49 (5.48-5.52) | 5.56 (5.56-5.59) | 5.52 (5.48-5.54) |
| Peak memory, MB | 536 (534-538) | 610 (604-615) | 535 (533-539) | 613 (611-615) |

bmc needs 8% and 3% more processor time, makes chunks 14% and 19% faster and needs 12% less memory at its peak. When the host took 4 to 7%
away, both needed the same (6.20 and 6.09 ms, 4.92 and 5.01, 6.23 and 6.19): Calcite loses more by that, so such runs don't show a tie.
Three savings in terrain since 21:20, 2 to 5% each in a benchmark of terrain alone, don't show in the whole server: 6.21 against 6.22 ms,
5.94 against 5.98, 6.03 against 6.02, in turns.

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

## A server people live on: `town` (2026-12-25)

`tools/bench/run --only town`: 48 players on normal land, difficulty normal, mobs on. Three towns with twelve players each (they mine, build, trade
with villagers, sort chests, breed cows, harvest, fight at a spawner, walk about), eight people alone 1,500 to 3,000 blocks out, four with elytra
between the towns, one of them always into new land. In every town: 10 villagers, 60 animals in pens, 18 slices of item sorters, 16 furnaces with
hoppers, 56 item frames, redstone clocks, a dark mob farm with water, carts that go through a nether portal. Console commands build it, the same ones for
every server. What everybody did is counted by what the server confirmed; when more than two players did less than a minimum, or the
sorters did not work, the run is refused.

First numbers, test-1, three runs of 30 s by turns, candidate 20 (LTO full) and Calcite's nightly of 24 December, about 4,650 entities:

| | bmc | Calcite (all three runs refused) |
|---|---|---|
| Time per tick, P50, ms | 57 / 64 / 55 | 121 / 113 / 104 |
| Time per tick, P95, ms | 68 / 79 / 69 | 153 / 144 / 128 |
| Memory (RSS), GB | 1.18 / 1.20 / 1.19 | 1.78 / 1.75 / 1.76 |

- **Neither reaches 20 ticks a second.** bmc runs at about 17, Calcite at about 9.
- **Calcite's players did less** (4 to 13 of 48 below the minimum: miners and builders wait for its answers), so its numbers stand for less work and are no fair
  measurement; with as much work they would hardly be better.
- **bmc had a fault then that made its sorters work too much:** a hopper put down beside power was never locked. The scene found it. These runs
  were made before the repair, without the carts' check and with a sorter chest that brought its kinds one after another.
- The host took 2 to 9 % of the processors' time meanwhile.

After the repair of the hoppers (all 54 sorter filters stay whole), and with an index of who is saved in which chunk (`write_homes` no longer asks every
entity for every chunk). test-1, by turns, 60 s a run, LTO full, the same source but for the index, about 4,900 entities:

| | without the index | with it |
|---|---|---|
| Processor time of the server thread per tick, ms | 55.1 / 62.5 / 52.7 | 53.7 / 58.0 / 49.5 |
| Time per tick, P50, ms | 54.7 / 63.2 / 52.3 | 54.1 / 58.4 / 48.7 |
| Time per tick, P95, ms | 67.0 / 80.1 / 64.8 | 65.7 / 74.1 / 60.1 |

- **What the index saves can't be told from this.** It was cheaper in all three rounds (1.4, 4.5 and 3.2 ms), but the same program with the index, measured
  six times that afternoon, lay between 49.5 and 58.0 ms. The host took 1.5 to 8.5 % of the processors' time, most of it in the second round.
- The goal selector that copies no goals and the team lookup that is skipped without teams, measured together in the same way: without 55.6 / 55.3 / 53.2,
  with 57.8 / 50.7 / 52.3 ms. No gain can be shown.
- One round is left out: one server was stopped by mistake, and in the other run (P50 63.2, P95 81.6) the host took 11.5 %.
- The repair of the hoppers shows no visible difference against the first numbers above; those were 30 s runs of an older build, so this is no exact comparison.

bmc with the repaired hoppers and the index against Calcite's nightly of 24 December, on **test-3** (a machine of the same kind, so don't compare with the tables above),
three rounds of 30 s by turns, about 4,600 entities:

| Round | 1 | 2 | 3 |
|---|---|---|---|
| Time per tick, P50, ms: bmc / Calcite | 64.8 / 121 | 52.2 / 113 | 49.1 / 100 |
| Time per tick, P95, ms: bmc / Calcite | 90.8 / 152 | 64.8 / 153 | 58.1 / 128 |
| Memory (RSS), GB: bmc / Calcite | 1.18 / 1.76 | 1.19 / 1.76 | 1.19 / 1.77 |
| Players below the minimum: bmc / Calcite | 0 / 14 | 0 / 13 | 0 / 5 |
| Processor time the host took, %: bmc / Calcite | 21 / 14 | 7 / 12 | 3.4 / 3.6 |

- **All three runs of Calcite are refused**, as in the first comparison: 5 to 14 of its 48 players did less than the minimum, so its numbers stand for less work.
- Round 3 is the cleanest: the host took little, and as much from both. Round 1 says least.
- bmc is now at the edge of 20 ticks a second when the host leaves it alone (50 ms), and has nothing to spare.

Where bmc's tick went (build without LTO, test-big, 6,380 samples): entities 37 %, random ticks 15 %, natural spawning 15 %, saving 8 %, chunk tickets
and loading 8 %, tracking 3 %, packets 3 %.

## How it is measured

- One rented machine, `test-1`, that does nothing else meanwhile, under a lock that all measurements share. The
  server has processors 0 to 3, the bots 4 to 7. The servers take turns within every run.
- Each start is in an empty folder. No server has internet (a network namespace of its own), nor sees the home folder
  or the other servers' folders.
- The same settings for all: offline mode, view and simulation distance 10, compression from 256 bytes, peaceful, no
  natural spawning, 1000 places. The world is flat for everything but the generation of terrain, which uses seed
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

- **The servers don't do the same in a tick.** Natural spawning is off in all three for these tables (`gamerule spawn_mobs false`; `--mobs on`
  leaves it on), because it fills the flat world differently: after a minute with it on there were 48 animals with bmc, which follows
  vanilla's rules, 579 with Pumpkin, which gives new flat chunks their first animals, and 0 to 113 with Calcite, which spawns them by
  and by. What mobs cost is therefore measured with 1,000 cows that the console summons.
- **Tick times** are each server's own report (`tick query`); nobody checked that all three count the same work. "CPU of all threads per tick"
  is measured from outside, the same for all. Results from before 24 December gave the time of bmc's tick thread instead; the tables say so when they hold any.
- **The start is not how soon players can join.** bmc answers a status ping before its world is loaded and lets players in later; see "The start: two numbers".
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


## Idle memory with `idle-memory-to-disk` (2026-12-25, 01:39 state)

The setting is an experiment and off by default. It writes what was loaded at the start into a file while the server is
paused, and lets go of that memory. `BMC_LTO=full` builds of the same state on `test-3`, without the change and with it,
setting off and on. Three rounds with all three servers side by side: new world with seed 1, view 10, `pause-when-empty-seconds`
60. MB, median (lowest-highest); "own" is `RssAnon`, the rest of `VmRSS` is mostly the program's code.

| | without the change | setting off | setting on |
|---|---:|---:|---:|
| Nobody came yet, 145 s after the start, resident | 61.1 (60.3-61.2) | 61.7 (60.4-61.7) | 31.9 (31.8-32.2) |
| The same, own | 47.0 (46.8-47.5) | 47.4 (46.3-47.5) | 15.0 (14.9-15.1) |
| One player, 30 s after the login, resident | 147.7 (146.9-150.3) | 149.0 (148.9-152.1) | 154.4 (152.9-154.9) |
| 145 s after they left, resident | 80.5 (79.0-80.8) | 81.0 (80.4-81.2) | 53.1 (52.2-54.3) |
| Login of the first player, ms | 246 (242-335) | 269 (263-276) | 247 (236-279) |

Again with the merged server (state of 13:20 UTC, matching `start.dat`, same machine and way, only off and on, side by side):

| | setting off | setting on |
|---|---:|---:|
| Nobody came yet, 145 s after the start, resident | 54.9 (54.5-55.2) | 25.5 (25.2-26.2) |
| The same, own | 46.8 (46.3-46.9) | 14.7 (14.5-15.1) |
| One player, 30 s after the login, resident | 144.9 (142.3-145.4) | 150.0 (148.4-152.4) |
| 145 s after they left, resident | 72.9 (72.6-74.1) | 45.1 (44.5-45.3) |
| Login of the first player, ms | 270 (233-272) | 287 (270-308) |

Reading everything back took 9 to 14 ms. With the setting off the server has the same threads, open files and signal handlers as
without the change, and starts as fast: ready after 113 against 110 ms in a new world, 108 against 112 ms in a kept one (medians of
15 starts by turns). What always runs: one comparison more for each `free`, and two counters of the workers' jobs.

With little memory the first who comes waits longer: 0.43 to 0.6 s in a group that was short of memory, 1.6 to 3.6 s with a busy
disk as well (`test-1`, 20 players at once, 24 Dec).

The setting needs a disk that gives the file (about 36 MB) back within 500 ms. Otherwise it switches itself off until the next
start, says so in the log, and everything stays in memory.
While `/forceload` keeps chunks loaded, nothing is let go either.

Don't switch it on where a limit without swap is close to what the server needs. At a memory limit without swap that is too small
(below about 180 MB with 20 players) the server can stand still for a minute instead of being killed. Seen with and without this
setting, more often with it (3 of 10 against 1 of 10 runs, few runs). The setting's own data was back in memory by then; the system
kept throwing out and rereading the program's code.

A standstill of 29 s was seen once in a soak test with the setting on. It was not reproduced; its cause is unknown, possibly the same.

In the last soak (190 minutes on `test-big` from 02:28 UTC, 25 Dec, one server with the setting and one without, side by side)
the side with the setting on had 265 cycles of people coming and going, 521 logins, 134 rests, 27 hard kills and 34 stops. No block
was lost in 121,055 checks, and no login or status ping failed. Once the disk was too slow (635 ms) and the server stayed in memory
until its next start, as it should; three times nothing was let go because the test had force-loaded a chunk. On the side with the
setting off `save-all flush` got no answer in time in three cases (five errors with the logins that timed out with them).
The cause was very probably the machine's disk: around the last case a 4 KB fsync took 0.5 to 2.5 s for over a minute (normally
3 ms). The two earlier cases have no such measurement.

### Saving beside a slow disk

`save-all flush` holds the tick until the disk has everything, as vanilla's does (its server thread waits until every open region
file is forced to the disk), so on a slow disk the server stands still for that long and players may lose their connection. The
autosave and plain `save-all` only queue what is to be written. Measured on `test-2` with one player on a normal world, every
fsync and rename made 400 ms longer and every write 40 ms, longest time without a tick as the console sees it:

| | normal disk | slowed disk |
|---|---:|---:|
| Play without the autosave, 211 s | 106 ms | 106 ms |
| Around the autosave after five minutes, 75 s | 116 ms | 109 ms |
| `save-all`, 22 s | 103 ms | 104 ms |
| `save-all flush` | 102 ms | 8383 ms |
