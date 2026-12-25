#!/usr/bin/env python3
"""Writes scenarios/kills.txt: a player kills one of every kind, young and old, dressed and burning. Always the same text."""
import os, random

r = random.Random(26044)
KINDS = """bat bee blaze bogged cat cave_spider chicken cod cow creeper dolphin donkey drowned elder_guardian enderman endermite evoker fox ghast giant glow_squid guardian horse husk illusioner iron_golem llama
magma_cube mooshroom mule ocelot panda parched parrot phantom pig pillager polar_bear pufferfish rabbit ravager salmon sheep shulker silverfish skeleton skeleton_horse slime snow_golem spider squid stray strider
trader_llama tropical_fish turtle vex vindicator witch wither_skeleton wolf zombie zombie_horse zombie_villager zombified_piglin""".split()
DRESSED = "zombie husk drowned skeleton stray bogged parched wither_skeleton zombie_villager zombified_piglin pillager vindicator".split()
YOUNG = "cat chicken cow dolphin donkey fox horse llama mooshroom mule ocelot panda pig polar_bear rabbit sheep skeleton_horse strider turtle wolf zombie husk drowned zombie_villager zombified_piglin zombie_horse bee squid".split()
GEAR = "mainhand,iron_sword mainhand,bow offhand,torch head,iron_helmet chest,iron_chestplate feet,iron_boots legs,leather_leggings".split()
out = ["# Written by kills.py: a player kills one of every kind: experience, how it falls."]
n = 0
for kind in KINDS:
    for way in range(7):
        # A witch drinks against fire and wounds, and may drop that potion: the server's part again.
        if kind == "witch" and way in (2, 4):
            continue
        n += 1
        out.append(f"case {kind}_{way} {71000 + n * 17}")
        out.append(f"world hits=1 data=1 difficulty={r.choice([1, 2, 3])} drops={0 if way == 6 else 1}")
        out.append("fill -8 60 -8 8 60 8 stone")
        s = f"spawn {kind} 0.5 61 0.5 {r.randrange(360)}"
        if kind in ("slime", "magma_cube"):
            s += f" size={r.choice([1, 2, 4])}"
        if kind in YOUNG and way in (1, 4):
            s += " baby"
        # What the dead wore is the server's to drop (bmc, entity_deaths): only where nothing drops do they wear it here.
        if kind in DRESSED and way == 6:
            for g in r.sample(GEAR, r.randint(1, 4)):
                if not any(w.startswith(f" equip={g.split(',')[0]}") for w in s.split("|")):
                    s += f" equip={g}"
        if way == 2:
            s += " fire=100"
        out.append(s)
        out.append("player 0.5 61 3.5 180")
        out.append(f"tick {r.randint(1, 5)}")
        # Killed by the player, by nobody, or by nobody soon after the player hit it.
        if way == 3:
            out.append("hurt 1 fall 5000")
        elif way == 4:
            out.append("hurt 1 player_attack 0.5 2")
            out.append("tick 11")
            out.append("hurt 1 fall 5000")
        else:
            out.append("hurt 1 player_attack 5000 2")
        out.append("tick 24")
open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenarios", "kills.txt"), "w").write("\n".join(out) + "\n")
print(n, "cases")
