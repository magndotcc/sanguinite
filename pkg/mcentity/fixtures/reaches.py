#!/usr/bin/env python3
"""Writes scenarios/reaches.txt: mobs without a way of their own to use a spear that hold one, before enemies near and far. Always the same text."""
import os, random

r = random.Random(26051)
FIGHTERS = "polar_bear vindicator wolf iron_golem spider cave_spider enderman silverfish endermite vex slime magma_cube panda ravager fox bee wither_skeleton skeleton".split()
# None with a brain: what those think is played by mcbrain, not here.
VICTIMS = "cow pig iron_golem horse mooshroom chicken turtle sheep".split()
out = ["# Written by reaches.py: mobs that hold a spear reach further, but not to who is too near."]
n = 0
for k in range(216):
    a = FIGHTERS[k % len(FIGHTERS)]
    b = r.choice([v for v in VICTIMS if v != a and not (a in ("slime", "magma_cube") and v != "iron_golem")])
    n += 1
    out.append(f"case {a}_{b}_{k} {83000 + n * 17}")
    out.append(f"world hits=1 data=1 difficulty={r.choice([1, 2, 3])} day=18000 dark=11")
    out.append("fill -12 60 -12 12 60 12 stone")
    s = f"spawn {a} 0.5 61 0.5 0 persist=1"
    if a in ("slime", "magma_cube"):
        s += f" size={r.choice([2, 4])}"
    if r.random() < 0.85:
        s += f" equip=mainhand,{r.choice(['wooden_spear', 'stone_spear', 'iron_spear', 'golden_spear', 'netherite_spear'])}"
    out.append(s)
    out.append(f"spawn {b} {round(r.uniform(0, 1), 2)} 61 {round(0.5 + r.choice([0.4, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 5.0]), 2)} 180 persist=1{r.choice(['', ' noai'])}")
    out.append("do 1 target=2")
    out.append("tick 50")
open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenarios", "reaches.txt"), "w").write("\n".join(out) + "\n")
print(n, "cases,", n * 50, "ticks")
