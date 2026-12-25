#!/usr/bin/env python3
"""Writes scenarios/bands.txt and scenarios/bandreturns.txt: random piglins with whatever may happen to them, in the
second one saved and read back again and again. Always the same text."""
import random
from pathlib import Path

HERE = Path(__file__).resolve().parent / "scenarios"
LOVED = ["gold_ingot", "gold_ingot", "gold_ingot", "gold_block", "golden_apple", "golden_sword", "golden_helmet", "golden_boots", "golden_axe", "bell", "clock", "golden_carrot", "raw_gold", "light_weighted_pressure_plate"]
THINGS = LOVED + ["gold_nugget", "gold_nugget", "porkchop", "cooked_porkchop", "leather", "stone", "iron_sword", "iron_helmet", "iron_boots", "stone_axe", "crossbow", "arrow", "diamond_chestplate", "leather_leggings", "netherite_sword", "soul_torch", "string", "obsidian", "golden_spear", "iron_spear", "bow", "shield"]
HANDS = ["golden_sword", "golden_sword", "crossbow", "crossbow", "golden_spear", "golden_axe", "iron_sword", None, None]
WORN = {"head": ["golden_helmet", "iron_helmet"], "chest": ["golden_chestplate", "leather_chestplate"], "legs": ["golden_leggings"], "feet": ["golden_boots", "chainmail_boots"]}


class Band:
    def __init__(self, r, name, seed, saves):
        self.r, self.saves, self.n, self.far = r, saves, 0, r.choice([6, 9, 14])
        self.piglins, self.players, self.others = [], [], []
        self.out = [f"case {name} {seed}", "fill -40 0 -40 40 0 40 netherrack"]
        for _ in range(r.randint(0, 5)):
            x, z = r.randint(-self.far, self.far), r.randint(-self.far, self.far)
            self.say(f"fill {x} 1 {z} {x + r.randint(0, 3)} {r.randint(1, 3)} {z + r.randint(0, 3)} blackstone")
        if r.random() < 0.3:
            x, z = r.randint(-self.far, self.far), r.randint(-self.far, self.far)
            self.say(f"fill {x} 1 {z} {x} 1 {z} {r.choice(['soul_torch', 'soul_lantern', 'soul_campfire'])}")
        self.say(f"world time={r.choice([0, 5000])} difficulty={r.choice([1, 2, 2, 3])} gear=1")
        for _ in range(r.randint(0, 2)): self.player()
        for _ in range(r.randint(1, 5)): self.piglin()

    def say(self, s): self.out.append(s)
    def at(self): return f"{self.r.randint(-self.far, self.far) + 0.5} 3 {self.r.randint(-self.far, self.far) + 0.5}"

    def new(self, line, group):
        self.n += 1
        self.say(line)
        group.append(self.n)

    def player(self):
        r = self.r
        gold = " equip=head,golden_helmet" if r.random() < 0.7 else ""
        hand = r.choice(["", " equip=mainhand,gold_ingot*64", " equip=mainhand,gold_ingot*64", " equip=mainhand,stone"])
        self.new(f"player {self.at().replace(' 3 ', ' 1 ')} {r.randint(-180, 180)}{gold}{hand}", self.players)

    def piglin(self):
        r = self.r
        if r.random() < 0.08:
            self.new(f"spawn piglin_brute {self.at()} {r.randint(-180, 180)} equip=mainhand,golden_axe{' immune=1' if r.random() < 0.7 else ''}", self.piglins)
            return
        acts = ""
        hand = r.choice(HANDS)
        if r.random() < 0.2: acts += " baby=1"
        if hand: acts += f" equip=mainhand,{hand}"
        for slot, things in WORN.items():
            if r.random() < 0.15: acts += f" equip={slot},{r.choice(things)}"
        if r.random() < 0.7: acts += f" hunted={r.randint(100, 9000)}"
        if r.random() < 0.1: acts += " nohunt=1"
        if r.random() < 0.4: acts += " immune=1"
        for _ in range(r.choice([0, 0, 0, 1, 2, 7])): acts += f" give={r.choice(['gold_nugget', 'golden_carrot', 'porkchop', 'stone', 'string', 'iron_nugget'])}*{r.randint(1, 64)}"
        self.new(f"spawn piglin {self.at()} {r.randint(-180, 180)}{acts}", self.piglins)

    def happens(self):
        r = self.r
        who = r.choice(self.piglins)
        if self.saves and r.random() < 0.6:
            self.say("save " + " ".join(str(v) for v in (self.piglins + self.others if r.random() < 0.4 else [who])))
            return
        k = r.random()
        if k < 0.4:
            thing = r.choice(THINGS if r.random() < 0.6 else LOVED)
            many = r.randint(1, 16) if thing in ("gold_ingot", "gold_nugget", "porkchop", "arrow", "string", "stone") else 1
            self.new(f"spawn item {self.at()} 0 item={thing}*{many}", [])
        elif k < 0.5 and self.players: self.say(f"pay {who} {r.choice(self.players)}")
        elif k < 0.58 and self.players: self.say(f"hurt {who} player_attack {r.choice([1, 2, 5])} {r.choice(self.players)}")
        elif k < 0.62: self.say(f"hurt {who} {r.choice(['generic', 'fall', 'in_fire'])} {r.choice([1, 2, 40])}")
        elif k < 0.66 and self.players: self.say(f"theft {r.choice(self.players)} {r.randint(0, 1)}")
        elif k < 0.72 and self.players: self.say(f"do {r.choice(self.players)} pos={self.at().replace(' 3 ', ' 1 ').replace(' ', ',')}")
        elif k < 0.78 and self.players:
            what = r.choice(["equip=head,golden_helmet", "equip=head,iron_helmet", "equip=mainhand,gold_ingot*64", "equip=mainhand,stone"])
            self.say(f"do {r.choice(self.players)} {what}")
        elif k < 0.82: self.say(f"zombify {r.choice([1, 1, 0])}")
        elif k < 0.86: self.piglin()
        elif k < 0.96:
            kind = r.choice(["hoglin", "hoglin", "zombified_piglin", "wither_skeleton", "zoglin"])
            self.new(f"spawn {kind} {self.at()} {r.randint(-180, 180)}{' baby=1' if kind == 'hoglin' and r.random() < 0.3 else ''}{' immune=1' if kind == 'hoglin' else ''}", self.others)
        elif self.others and self.players: self.say(f"hurt {r.choice(self.others)} player_attack 4 {r.choice(self.players)}")


def write(name, head, base, count, saves):
    r, out, ticks = random.Random(base), [f"# {head} Written by bands.py."], 0
    for k in range(count):
        b, left = Band(r, f"{name}{k + 1}", base + k, saves), r.randint(800, 2000)
        ticks += left
        while left > 0:
            n = min(left, r.randint(5, 300))
            b.say(f"run {n} 10")
            left -= n
            if left > 0: b.happens()
        out += b.out
    (HERE / f"{name}.txt").write_text("\n".join(out) + "\n")
    print(name, count, "cases", ticks, "ticks")


write("bands", "Random piglins with all that happens to them.", 50000, 100, False)
write("bandreturns", "Random piglins, saved and read back again and again.", 51000, 80, True)
