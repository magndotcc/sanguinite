#!/usr/bin/env python3
"""Writes scenarios/beasts.txt and scenarios/beastreturns.txt: random scenes for the other mobs with a brain, in the
second one saved and read back again and again. Always the same text."""
import random
from pathlib import Path

HERE = Path(__file__).resolve().parent / "scenarios"
KINDS = ["allay", "axolotl", "frog", "goat", "sniffer", "camel", "armadillo", "breeze", "creaking", "copper_golem", "happy_ghast"]
GROUND = {"goat": "stone", "camel": "sand", "breeze": "stone", "sniffer": "dirt"}
CARRIED = ["cookie", "apple", "cobblestone", "stick"]
# Who else walks in, with what it is told: those without a brain stand still where mcentity's own scenes cover them.
GUESTS = {
    "allay": [], "goat": ["sheep noai=1", "cow noai=1"], "sniffer": ["cow noai=1"], "camel": ["cow noai=1"],
    "axolotl": ["cod noai=1", "tropical_fish noai=1", "drowned noai=1", "squid noai=1"],
    "frog": ["slime size=1 noai=1", "magma_cube size=1 noai=1", "slime size=2 noai=1"],
    "armadillo": ["zombie noai=1 equip=head,leather_helmet", "spider noai=1"], "breeze": ["iron_golem noai=1", "cow noai=1"],
    "creaking": ["cow noai=1"], "copper_golem": ["cow noai=1"], "happy_ghast": ["happy_ghast noai=1"],
}
BABIES = {"axolotl", "goat", "sniffer", "camel", "armadillo"}


class Scene:
    def __init__(self, r, name, seed, kind, saves):
        self.r, self.kind, self.saves, self.n, self.far = r, kind, saves, 0, r.choice([6, 9])
        self.wet = kind in ("axolotl", "frog") and r.random() < 0.8
        self.mine, self.players, self.others, self.chests = [], [], [], []
        self.out = [f"case {name} {seed}", f"fill -24 0 -24 24 0 24 {GROUND.get(kind, 'grass_block')}"]
        if self.wet:
            self.say("fill -10 -4 -10 10 0 10 clay")
            self.say("fill -9 -3 -9 9 0 9 water")
            for _ in range(r.randint(0, 6) if kind == "frog" else 0):
                x, z = r.randint(-8, 8), r.randint(-8, 8)
                self.say(f"fill {x} 1 {z} {x} 1 {z} lily_pad")
        elif kind != "copper_golem":
            for _ in range(r.randint(0, 5)):
                x, z = r.randint(-self.far, self.far), r.randint(-self.far, self.far)
                self.say(f"fill {x} 1 {z} {x + r.randint(0, 3)} {r.randint(1, 3)} {z + r.randint(0, 3)} {'honey_block' if kind == 'goat' and r.random() < 0.2 else 'stone'}")
        if kind == "copper_golem": self.shops()
        self.say(f"world time={r.choice([0, 2000])} difficulty={r.choice([1, 2, 3])}")
        for _ in range(r.randint(1 if kind in ("creaking", "breeze") else 0, 2)): self.player()
        for _ in range(r.randint(1, 3)): self.beast()

    def shops(self):
        r = self.r
        spots = [(x, z) for x in (-8, -4, 0, 4, 8) for z in (-7, 0, 7)]
        r.shuffle(spots)
        for k, (x, z) in enumerate(spots[: r.randint(3, 7)]):
            block = "copper_chest" if k < 2 else r.choice(["chest", "chest", "trapped_chest"])
            self.say(f"fill {x} 1 {z} {x} 1 {z} {block}[facing={r.choice(['west', 'east', 'north', 'south'])}]")
            if k == 0 or r.random() < 0.7: self.chests.append((x, z, " ".join(f"{r.choice(CARRIED)}*{r.randint(1, 60)}" for _ in range(r.randint(1, 4)))))
        for x, z, what in self.chests: self.say(f"chest {x} 1 {z} {what}")

    def say(self, s): self.out.append(s)
    def spot(self): return self.r.randint(-self.far, self.far) + 0.5, self.r.randint(-self.far, self.far) + 0.5

    def at(self, high):
        x, z = self.spot()
        if self.kind == "copper_golem": x, z = x // 4 * 4 + 2.5, z // 7 * 7 + 3.5
        return f"{x} {high} {z}"

    def new(self, line, group):
        self.n += 1
        self.say(line)
        group.append(self.n)

    def player(self):
        r = self.r
        food = {"axolotl": "tropical_fish_bucket", "frog": "slime_ball", "goat": "wheat", "sniffer": "torchflower_seeds", "camel": "cactus", "armadillo": "spider_eye", "happy_ghast": "snowball"}.get(self.kind)
        hand = f" equip=mainhand,{food}" if food and r.random() < 0.5 else ""
        x, z = self.spot()
        if self.wet: x, z = r.choice([-12.5, 12.5]), z
        self.new(f"player {x} 1 {z} {r.randint(-180, 180)}{hand}{' equip=head,carved_pumpkin' if self.kind == 'creaking' and r.random() < 0.2 else ''}", self.players)

    def beast(self):
        r, k = self.r, self.kind
        high = {"allay": 3, "happy_ghast": 6}.get(k, 4 if not self.wet else r.choice([-1.5, 1.5]))
        acts = ""
        if k in BABIES and r.random() < 0.3: acts += f" {r.choice(['baby=1', f'age=-{r.randint(20, 900)}'])}"
        if k == "happy_ghast": acts += " baby=1"
        if k == "allay":
            if r.random() < 0.8: acts += f" equip=mainhand,{r.choice(CARRIED)}"
            if r.random() < 0.2: acts += f" health={r.randint(3, 15)}"
        if k == "armadillo": acts += f" scute={r.randint(50, 1500)}"
        if k == "axolotl" and r.random() < 0.2: acts += f" air={r.randint(20, 300)}"
        self.new(f"spawn {k} {self.at(high)} {r.randint(-180, 180)}{acts}", self.mine)
        if k == "allay" and self.players and r.random() < 0.8: self.say(f"do {self.n} like={r.choice(self.players)}")

    def happens(self):
        r, k = self.r, self.kind
        who, p = r.choice(self.mine), r.random()
        if self.saves and r.random() < 0.6:
            self.say("save " + " ".join(str(v) for v in (self.mine if r.random() < 0.4 else [who])))
            return
        player = r.choice(self.players) if self.players else None
        if p < 0.12: self.say(f"hurt {who} {r.choice(['generic', 'fall'])} {r.choice([1, 1, 2, 5])}")
        elif p < 0.22 and player: self.say(f"hurt {who} player_attack {r.choice([1, 2, 4])} {player}")
        elif p < 0.42 and player:
            x, z = self.spot()
            if self.wet: x = r.choice([-12.5, 12.5])
            self.say(f"do {player} pos={x},1,{z}")
        elif p < 0.55 and player: self.say(f"do {player} rot={r.randint(-180, 180)},0")
        elif p < 0.62 and player and k == "armadillo": self.say(f"do {player} sprint={r.randint(0, 1)}")
        elif p < 0.65 and player: self.say(f"do {player} creative={r.randint(0, 1)}")
        elif p < 0.68 and len(self.mine) < 5: self.beast()
        elif p < 0.72 and not self.players: self.player()
        elif k == "allay":
            if p < 0.9: self.new(f"spawn item {self.at(1)} 0 item={r.choice(CARRIED)}*{r.randint(1, 12)}", self.others)
            else: self.say(f"do {who} hear={r.randint(-6, 6)},1,{r.randint(-6, 6)}")
        elif p < 0.86 and player and k in ("axolotl", "frog", "goat", "sniffer", "camel", "armadillo"):
            for v in self.mine[:2]: self.say(f"do {v} love={player}")
        elif GUESTS[k] and len(self.others) < 5:
            kind, _, acts = r.choice(GUESTS[k]).partition(" ")
            self.new(f"spawn {kind} {self.at(-1.5 if self.wet else 1)} {r.randint(-180, 180)} {acts}", self.others)


def write(name, head, base, each, saves):
    r, out, ticks, count = random.Random(base), [f"# {head} Written by beasts.py."], 0, 0
    for n in range(each):
        for kind in KINDS:
            count += 1
            s, left = Scene(r, f"{name}{count}", base + count, kind, saves), r.randint(800, 2000)
            ticks += left
            while left > 0:
                go = min(left, r.randint(5, 300))
                s.say(f"run {go} 10")
                left -= go
                if left > 0: s.happens()
            out += s.out
    (HERE / f"{name}.txt").write_text("\n".join(out) + "\n")
    print(name, count, "cases", ticks, "ticks")


write("beasts", "Random scenes for the other mobs with a brain.", 52000, 10, False)
write("beastreturns", "Random scenes for the other mobs with a brain, saved and read back again and again.", 53000, 8, True)
