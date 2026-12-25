#!/usr/bin/env python3
"""Writes scenarios/mobfights.txt: mobs that fight mobs, put together by chance. Always the same text."""
import os, random

r = random.Random(26043)
FIGHTERS = "blaze bogged cave_spider dolphin drowned elder_guardian enderman endermite evoker ghast giant guardian husk illusioner iron_golem llama magma_cube panda parched phantom pillager polar_bear ravager shulker silverfish skeleton slime snow_golem spider stray vex vindicator witch wither_skeleton wolf fox bee zombie zombie_villager zombified_piglin".split()
VICTIMS = FIGHTERS + "cow sheep pig chicken horse turtle cat mooshroom strider rabbit creeper wandering_trader".split()
TOOLS = {"zombie": "iron_sword iron_axe stone_sword", "husk": "iron_sword iron_shovel", "drowned": "trident", "skeleton": "bow bow iron_sword", "stray": "bow", "bogged": "bow", "parched": "bow", "illusioner": "bow", "wither_skeleton": "stone_sword bow", "pillager": "crossbow", "vindicator": "iron_axe",
         "zombified_piglin": "golden_sword", "zombie_villager": "stone_sword", "vex": "iron_sword"}
ARMOUR = "head,iron_helmet head,leather_helmet head,diamond_helmet chest,iron_chestplate feet,iron_boots".split()
SIZED = ("slime", "magma_cube")
out = ["# Written by mobfights.py: mobs that fight mobs, with weapons, armour, effects, young ones, some hurt from outside on the way."]


def one(kind, x, z, turn):
    s = f"spawn {kind} {x} 61 {z} {turn} persist=1"
    if kind in SIZED:
        s += f" size={r.choice([1, 2, 4])}"
    if kind in TOOLS and r.random() < 0.85:
        s += f" equip=mainhand,{r.choice(TOOLS[kind].split())}"
    if kind in ("zombie", "husk", "skeleton", "drowned", "zombie_villager", "zombified_piglin", "stray", "cow") and r.random() < 0.4:
        s += f" equip={r.choice(ARMOUR)}"
    if kind in ("zombie", "husk", "zombified_piglin", "wolf", "polar_bear", "cow", "sheep", "fox") and r.random() < 0.2:
        s += " baby"
    if r.random() < 0.3:
        s += f" effect={r.choice(['strength', 'weakness', 'speed', 'slowness', 'resistance', 'absorption', 'fire_resistance', 'regeneration', 'poison', 'levitation', 'slow_falling'])},{r.randint(10, 200)},{r.randrange(3)}"
    if r.random() < 0.15:
        s += f" fire={r.randint(20, 120)}"
    return s


n = 0
for k in range(400):
    a, b = FIGHTERS[k % len(FIGHTERS)], r.choice(VICTIMS)
    n += 1
    out.append(f"case {a}_{b}_{k} {61000 + n * 13}")
    out.append(f"world hits=1 data=1 difficulty={r.choice([1, 2, 3])} day=18000 dark=11 drops={r.randrange(2)}")
    out.append("fill -12 60 -12 12 60 12 stone")
    if a in ("guardian", "elder_guardian", "dolphin"):
        out.append("fill -12 61 -12 12 64 12 water")
    far = r.choice([1.5, 3.5, 6.5])
    out.append(one(a, 0.5, 0.5, 0))
    out.append(one(b, round(r.uniform(-1, 2), 2), 0.5 + far, 180))
    out.append("do 1 target=2")
    if b in FIGHTERS and r.random() < 0.6:
        out.append("do 2 target=1")
    first = r.randint(10, 40)
    out.append(f"tick {first}")
    out.append(f"hurt {r.choice([1, 2])} {r.choice(['mob_attack', 'arrow', 'magic', 'on_fire', 'fall', 'explosion', 'cactus', 'thorns'])} {r.choice([0.5, 1, 3, 7.5])}")
    out.append(f"tick {60 - first}")
open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenarios", "mobfights.txt"), "w").write("\n".join(out) + "\n")
print(n, "cases,", n * 60, "ticks")
