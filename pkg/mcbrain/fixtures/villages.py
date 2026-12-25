#!/usr/bin/env python3
"""Writes scenarios/villages.txt, days.txt and returns.txt: random villages, played for a good while each or for whole
days, with whatever may happen to villagers there. Always the same text."""
import random, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent / "scenarios"
JOBS = {"armorer": "blast_furnace", "butcher": "smoker", "cartographer": "cartography_table", "cleric": "brewing_stand", "farmer": "composter", "fisherman": "barrel",
        "fletcher": "fletching_table", "leatherworker": "cauldron", "librarian": "lectern", "mason": "stonecutter", "shepherd": "loom", "toolsmith": "smithing_table", "weaponsmith": "grindstone"}
FACING = {"south": (0, 1), "north": (0, -1), "east": (1, 0), "west": (-1, 0)}
FOOD = ["bread", "carrot", "potato", "beetroot", "wheat", "wheat_seeds", "beetroot_seeds", "bone_meal", "torchflower_seeds"]


class Village:
    def __init__(self, r, name, seed, far, saves=False):
        self.saves = saves
        self.r, self.far, self.used, self.out, self.n = r, far, set(), [f"case {name} {seed}", "fill -40 0 -40 40 0 40 grass_block"], 0
        self.beds, self.stations, self.villagers, self.players, self.bell = [], [], [], [], None
        self.traders = []

    def say(self, s): self.out.append(s)

    def spot(self, w=1, d=1):
        while True:
            x, z = self.r.randint(-self.far, self.far - w), self.r.randint(-self.far, self.far - d)
            cells = {(x + i, z + k) for i in range(-1, w + 1) for k in range(-1, d + 1)}
            if not cells & self.used:
                self.used |= cells
                return x, z

    def bed(self, x=None, z=None):
        f = self.r.choice(list(FACING))
        if x is None:
            x, z = self.spot(3, 3)
            x, z = x + 1, z + 1
        dx, dz = FACING[f]
        colour = self.r.choice(["red", "white", "blue"])
        self.say(f"fill {x} 1 {z} {x} 1 {z} {colour}_bed[part=foot,facing={f}]")
        self.say(f"fill {x+dx} 1 {z+dz} {x+dx} 1 {z+dz} {colour}_bed[part=head,facing={f}]")
        self.beds.append((x, z, x + dx, z + dz))

    def station(self, job=None):
        x, z = self.spot()
        self.say(f"fill {x} 1 {z} {x} 1 {z} {JOBS[job or self.r.choice(list(JOBS))]}")
        self.stations.append((x, z))

    def house(self):
        x, z = self.spot(7, 7)
        self.say(f"fill {x} 1 {z} {x+6} 4 {z+6} oak_planks")
        self.say(f"fill {x+1} 1 {z+1} {x+5} 3 {z+5} air")
        self.say(f"fill {x+3} 1 {z+6} {x+3} 1 {z+6} oak_door[half=lower,facing=south]")
        self.say(f"fill {x+3} 2 {z+6} {x+3} 2 {z+6} oak_door[half=upper,facing=south]")
        for _ in range(self.r.randint(1, 2)):
            bx = x + self.r.choice([1, 5])
            if any(b[0] == bx for b in self.beds): continue
            self.say(f"fill {bx} 1 {z+2} {bx} 1 {z+2} red_bed[part=foot,facing=south]")
            self.say(f"fill {bx} 1 {z+3} {bx} 1 {z+3} red_bed[part=head,facing=south]")
            self.beds.append((bx, z + 2, bx, z + 3))

    def field(self):
        x, z = self.spot(9, 9)
        self.say(f"fill {x} 0 {z} {x+8} 0 {z+8} farmland[moisture=7]")
        self.say(f"fill {x+4} 0 {z+4} {x+4} 0 {z+4} water")
        for row in range(0, 9):
            crop, ripe = self.r.choice([("wheat", 7), ("carrots", 7), ("potatoes", 7), ("beetroots", 3), (None, 0)])
            if crop and row != 4: self.say(f"fill {x} 1 {z+row} {x+8} 1 {z+row} {crop}[age={self.r.choice([ripe, ripe, self.r.randint(0, ripe)])}]")

    def someone(self):
        self.n += 1
        return self.n

    def at(self): return f"{self.r.randint(-self.far, self.far) + 0.5}", f"{self.r.randint(-self.far, self.far) + 0.5}"

    def player(self):
        x, z = self.at()
        more = ""
        if self.r.random() < 0.3: more = f" effect=hero_of_the_village,{self.r.randint(300, 9000)},{self.r.randint(0, 3)}"
        self.say(f"player {x} 1 {z} {self.r.randint(-180, 180)}{more}")
        self.players.append(self.someone())

    def villager(self):
        r = self.r
        x, z = self.at()
        acts = []
        if r.random() < 0.35:
            job, level = r.choice(list(JOBS)), r.randint(1, 5)
            acts += [f"job={job},{level}", f"xp={[0, 1, 10, 70, 150, 250][level] + r.randint(0, 9)}"]
        elif r.random() < 0.1: acts.append("job=nitwit")
        if r.random() < 0.15: acts.append(f"age={-r.randint(1, 6000)}")
        elif r.random() < 0.1: acts.append(f"age={r.randint(1, 6000)}")
        for _ in range(r.randint(0, 3)): acts.append(f"give={r.choice(FOOD)}*{r.randint(1, 40)}")
        if self.players:
            for _ in range(r.randint(0, 2)): acts.append(f"gossip={r.choice(self.players)},{r.choice(['major_negative', 'minor_negative', 'minor_positive', 'major_positive', 'trading'])},{r.randint(1, 25)}")
        self.say(f"spawn villager {x} 1 {z} {r.randint(-180, 180)}{''.join(' ' + a for a in acts)}")
        self.villagers.append(self.someone())
        if any(a.startswith("job=") and "nitwit" not in a for a in acts) and not any(a.startswith("age=-") for a in acts): self.traders.append(self.n)

    def happens(self, rough):
        """One thing that happens."""
        r = self.r
        who = r.choice(self.villagers)
        if self.saves and r.random() < 0.6:
            self.say("save " + " ".join(str(v) for v in (self.villagers if r.random() < 0.4 else [who])))
            return
        k = r.random()
        if k < 0.2:
            x, z = self.at()
            self.say(f"spawn item {x} 1 {z} 0 item={r.choice(FOOD)}*{r.randint(1, 64)}")
            self.someone()
        elif k < 0.32 and self.traders and self.players:
            who, p = r.choice(self.traders), r.choice(self.players)
            self.say(f"serve {who} {p}")
            self.run(r.randint(1, 40))
            for _ in range(r.randint(1, 14)): self.say(f"trade {who} {r.randint(0, 1)}")
            if r.random() < 0.9:
                self.say(f"do {who} trader=0")
            else:
                self.run(30)
                self.say(f"do {who} trader=0")
        elif k < 0.42 and self.beds:
            b = r.choice(self.beds)
            if r.random() < 0.7:
                self.say(f"fill {min(b[0], b[2])} 1 {min(b[1], b[3])} {max(b[0], b[2])} 1 {max(b[1], b[3])} air")
                self.beds.remove(b)
            else: self.bed()
        elif k < 0.52 and self.stations:
            s = r.choice(self.stations)
            if r.random() < 0.7:
                self.say(f"fill {s[0]} 1 {s[1]} {s[0]} 1 {s[1]} air")
                self.stations.remove(s)
            else: self.station()
        elif k < 0.6 and self.bell: self.say("ring %d 1 %d" % self.bell)
        elif k < 0.68 and self.players: self.say(f"hurt {who} player_attack {r.choice([1, 2, 4])} {r.choice(self.players)}")
        elif k < 0.72: self.say(f"hurt {who} {r.choice(['generic', 'cactus', 'fall', 'in_fire'])} {r.choice([1, 3, 30])}")
        elif k < 0.76: self.villager()
        elif k < 0.8:
            x, z = self.at()
            self.say(f"do {who} pos={x},1,{z}")
        elif k < 0.84: self.say(f"do {who} give={r.choice(FOOD)}*{r.randint(1, 64)}")
        elif k < 0.88 and self.players:
            x, z = self.at()
            self.say(f"do {r.choice(self.players)} pos={x},1,{z}")
        elif k < 0.91: self.say(f"do {who} age={r.choice([0, 0, -200, 100])}")
        elif rough:
            x, z = self.at()
            kind = r.choice(["zombie", "zombie", "husk", "iron_golem", "pillager", "vindicator", "zombie_villager"])
            self.say(f"spawn {kind} {x} 1 {z} 0")
            self.someone()

    def run(self, n, each=20): self.say(f"run {n} {each}")


def village(r, name, seed, whole, saves):
    v = Village(r, name, seed, r.choice([8, 12, 18]), saves)
    v.used |= {(x, z) for x in range(-1, 2) for z in range(-1, 2)} if r.random() < 0.7 else set()
    if v.used:
        v.bell = (0, 0)
        v.say("fill 0 1 0 0 1 0 bell")
    rough = r.random() < (0.5 if not whole else 0.35)
    v.far += 4
    if r.random() < 0.5: v.house()
    if r.random() < 0.5: v.field()
    for _ in range(r.randint(1, 5)): v.bed()
    for _ in range(r.randint(1, 5)): v.station()
    if r.random() < 0.4: v.station("farmer")
    v.far -= 4
    start = r.choice([0, 0, 500, 1900, 8900, 11900, 23900]) if not whole else 0
    v.say(f"world time={r.choice([0, 100000])} day={start} light=15 difficulty={r.randint(1, 3)}")
    for _ in range(r.randint(0, 2)): v.player()
    for _ in range(r.randint(2, 6)): v.villager()
    left = 26000 if whole else r.randint(1200, 3000)
    while left > 0:
        n = min(left, r.randint(20, 3000 if whole else 500))
        v.run(n, 40 if whole else 20)
        left -= n
        if left <= 0: break
        if not whole and r.random() < 0.15: v.say(f"world day={r.choice([0, 1990, 8990, 11990, 24000, 26000, 35000])}")
        else: v.happens(rough)
    return v.out


def write(name, head, base, count, whole, saves=False):
    r = random.Random(base)
    out = [f"# {head} Written by villages.py."]
    for k in range(count): out += village(r, f"{name}{k + 1}", base + k, whole, saves)
    (HERE / f"{name}.txt").write_text("\n".join(out) + "\n")
    ticks = sum(int(l.split()[1]) for l in out if l.startswith("run "))
    print(name, count, "cases", ticks, "ticks")


write("villages", "Random villages with all that happens to villagers.", 40000, 60, False)
write("days", "Random villages for more than a whole day.", 41000, 8, True)
write("returns", "Random villages whose people are saved and read back again and again.", 42000, 60, False, True)
