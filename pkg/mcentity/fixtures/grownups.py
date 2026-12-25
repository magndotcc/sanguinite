#!/usr/bin/env python3
"""Writes scenarios/grownups.txt: young animals in the tick they grow up, and grown ones that may have young again. Always the same text."""
import os, random

r = random.Random(26042)
KINDS = "cow pig chicken mooshroom sheep cat wolf rabbit fox panda horse donkey mule llama trader_llama skeleton_horse zombie_horse bee ocelot strider polar_bear turtle parrot squid glow_squid dolphin".split()
# Another package thinks for these: without a will they still grow. Villagers get a new brain then, see mcbrain's scene families, hoglins and camels.
BRAINS = "axolotl nautilus goat frog armadillo sniffer happy_ghast".split()
out = ["# Written by grownups.py: the tick in which the young grow up, under roofs and between walls too, and the old ones' wait for new young."]
n = 0
for kind in KINDS + BRAINS:
    for way in range(18):
        n += 1
        out.append(f"case {kind}_{way} {52000 + n * 11}")
        out.append("world data=1 traits=1 drops=1")
        out.append("fill -4 60 -4 4 60 4 stone")
        x, z = round(r.uniform(0.2, 0.8), 3), round(r.uniform(0.2, 0.8), 3)
        if way % 6 == 1:
            out.append(f"fill -1 {62 + r.randrange(2)} -1 1 64 1 stone")
        if way % 6 == 2:
            out.append("fill 1 61 -1 1 63 1 stone")
            out.append("fill -1 61 -1 -1 63 1 stone")
        look = " noai" if kind in BRAINS else ""
        age = [f" age={-r.randint(1, 8)}", f" age={r.randint(1, 8)}", f" age={-r.randint(1, 8)} data=17,1", " age=-1"][r.choice([0, 0, 0, 1, 2, 3])]
        out.append(f"spawn {kind} {x} 61 {z} {r.randrange(360)}{age}{look}")
        if way % 6 == 3:
            out.append("spawn cow 0.5 61 0.5 0 noai")
            out.append("do 1 ride=2")
        if way % 6 == 4:
            out.append(f"spawn silverfish 0.5 61 0.5 0 noai ride=1")
        if way % 6 == 5:
            out.append(f"do 1 grow={r.choice([1, 20, 400, 1200])}")
        out.append("tick 10")
open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenarios", "grownups.txt"), "w").write("\n".join(out) + "\n")
print(n, "cases,", n * 10, "ticks")
