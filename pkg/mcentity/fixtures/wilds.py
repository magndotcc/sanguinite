#!/usr/bin/env python3
"""Writes scenarios/wilds.txt, waters.txt, homes.txt: long drawn scenes of animals and golems among players, crops, beds, hives, water
and now and then a monster. Always the same text. `wilds.py saves` writes them with `save` in the middle, as wildreturns.txt,
waterreturns.txt and homereturns.txt."""
import random, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent / "scenarios"
SAVES = "saves" in sys.argv[1:]
WILD = "wolf wolf cat ocelot fox fox bee bee rabbit rabbit horse donkey llama llama panda parrot polar_bear cow sheep pig chicken mooshroom iron_golem snow_golem bat trader_llama skeleton_horse zombie_horse mule strider".split()
HOME = "wolf wolf wolf cat cat parrot horse horse donkey mule llama llama cow sheep sheep pig chicken chicken iron_golem snow_golem fox bee rabbit".split()
WATER = "dolphin dolphin turtle turtle turtle cod cod salmon salmon tropical_fish pufferfish squid squid glow_squid".split()
FOES = "zombie skeleton spider creeper husk stray slime drowned phantom enderman witch pillager".split()
ANIMALS = set("wolf cat ocelot fox bee rabbit horse donkey llama panda polar_bear cow sheep pig chicken mooshroom turtle strider trader_llama".split())
TAMABLE = {"wolf", "cat", "parrot", "horse", "donkey", "mule", "llama", "trader_llama", "skeleton_horse", "zombie_horse"}
FOOD = {"wolf": "beef", "cat": "cod", "ocelot": "salmon", "fox": "sweet_berries", "bee": "poppy", "rabbit": "carrot", "horse": "golden_carrot", "donkey": "golden_apple", "llama": "hay_block", "panda": "bamboo", "cow": "wheat",
        "sheep": "wheat", "mooshroom": "wheat", "pig": "carrot", "chicken": "wheat_seeds", "turtle": "seagrass", "strider": "warped_fungus", "dolphin": "cod", "parrot": "wheat_seeds", "trader_llama": "hay_block"}
WALLS = "stone oak_planks glass oak_leaves oak_fence cobblestone_wall stone_slab iron_bars cactus honey_block hay_block sand oak_log snow_block sweet_berry_bush[age=3] ladder cobweb".split()
PLANTS = "poppy dandelion oxeye_daisy short_grass sweet_berry_bush[age=2] sweet_berry_bush[age=3] sunflower[half=lower] wither_rose bamboo snow".split()
LYING = "cod salmon sweet_berries*3 bamboo*4 beef*2 rotten_flesh*3 bone*2 seagrass egg feather turtle_scute iron_sword cake pufferfish chicken rabbit_foot emerald wheat*6".split()
EFFECTS = "speed slowness strength weakness resistance regeneration poison wither invisibility fire_resistance levitation slow_falling jump_boost glowing water_breathing blindness".split()
HURTS = "mob_attack arrow magic on_fire fall explosion cactus thorns generic in_wall freeze lightning_bolt drown sweet_berry_bush dry_out".split()
HELD = "wheat carrot bone beef cod sweet_berries poppy wheat_seeds bamboo hay_block seagrass iron_sword shield warped_fungus golden_carrot".split()


class Scene:
    def __init__(self, r, name, seed, theme):
        self.r, self.theme, self.n, self.far = r, theme, 0, r.choice([7, 11, 16])
        self.mobs, self.players, self.kinds, self.out = [], [], {}, [f"case {name} {seed}"]
        self.say(f"fill -40 56 -40 40 60 40 {r.choice(['grass_block', 'grass_block', 'sand', 'snow_block', 'podzol'] if theme != 'waters' else ['sand', 'sand', 'gravel', 'grass_block'])}")
        if theme == "waters":
            self.deep = r.choice([60, 63, 66])
            self.say(f"fill {-self.far - 3} 57 {-self.far - 3} {self.far + 3} {self.deep} {self.far + 3} water")
            if r.random() < 0.6:
                x, z = self.spot()
                self.say(f"fill {x} 57 {z} {x + r.randint(3, 9)} {self.deep} {z + r.randint(3, 9)} sand")
        for _ in range(r.randint(0, 5)):
            x, z = self.spot()
            self.say(f"fill {x} 61 {z} {x + r.randint(0, 4)} {61 + r.randint(0, 2)} {z + r.randint(0, 4)} {r.choice(WALLS)}")
        for _ in range(r.randint(0, 7) if theme != "waters" else 0):
            x, z = self.spot()
            self.say(f"fill {x} 61 {z} {x + r.randint(0, 2)} 61 {z + r.randint(0, 2)} {r.choice(PLANTS)}")
        for _ in range(r.randint(0, 2) if theme != "waters" else 0):
            x, z = self.spot()
            self.say(f"fill {x} {r.choice([58, 60])} {z} {x + r.randint(1, 5)} 60 {z + r.randint(1, 5)} {r.choice(['water', 'water', 'powder_snow', 'lava'])}")
        more = ""
        if theme != "waters" and r.random() < 0.5:
            x, z = self.spot()
            self.say(f"fill {x} 60 {z} {x + 3} 60 {z + 3} farmland[moisture=7]\nfill {x} 61 {z} {x + 3} 61 {z + 3} {r.choice(['carrots[age=7]', 'wheat[age=3]', 'carrots[age=2]'])}")
        if theme != "waters" and r.random() < 0.6:
            for _ in range(r.randint(1, 2)):
                x, z = self.spot()
                self.say(f"fill {x} 63 {z} {x} 63 {z} bee_nest")
                more += f" hive={x},63,{z},{r.choice([0, 0, 2, 3])}"
        if theme == "homes":
            for _ in range(r.randint(1, 2)):
                x, z = self.spot()
                self.say(f"fill {x} 61 {z} {x} 61 {z} red_bed[facing=north,part=head]\nfill {x} 61 {z + 1} {x} 61 {z + 1} red_bed[facing=north,part=foot]")
        if theme == "waters" and r.random() < 0.6: more += f" treasure={r.randint(-30, 30)},{r.randint(50, 60)},{r.randint(-30, 30)}"
        self.night = r.random() < 0.4
        self.say(f"world drawn=1 fresh=1 keep=1 hits=1 gear=1 difficulty={r.choice([1, 2, 2, 3])}{more} {self.sky()} time={r.choice([0, 1000, 24000])}")
        for _ in range(r.randint(1, 3) if theme == "homes" else r.choice([0, 1, 1, 2])): self.player()
        for _ in range(r.randint(3, 9)): self.mob()

    def say(self, s): self.out.extend(s.split("\n"))
    def spot(self): return self.r.randint(-self.far, self.far), self.r.randint(-self.far, self.far)
    def sky(self): return f"day={self.r.choice([14000, 18000])} dark=11 burn=0 bees=1 light=0" if self.night else f"day={self.r.choice([1000, 6000])} dark=0 burn=1 bees=0 light={self.r.choice([0, 0, 12])}"

    def at(self):
        x, z = self.spot()
        y = 61 if self.theme != "waters" else self.r.choice([58, 59, 61, 67])
        return f"{x + self.r.choice([0.5, 0.5, 0.3])} {y} {z + 0.5}"

    def new(self, line, group):
        self.n += 1
        self.say(line)
        if group is not None: group.append(self.n)

    def player(self):
        r = self.r
        s = f"player {self.at()} {r.randint(-180, 180)}"
        if r.random() < 0.15: s += " creative"
        if r.random() < 0.15: s += " sneak=1"
        if r.random() < 0.8: s += f" equip=mainhand,{r.choice(HELD)}"
        self.new(s, self.players)

    def mob(self):
        r = self.r
        pool = {"wilds": WILD, "homes": HOME, "waters": WATER}[self.theme]
        kind = r.choice(FOES if r.random() < 0.1 else pool)
        # Most kinds here keep company: often one more of a kind that is there already.
        if self.kinds and r.random() < 0.35: kind = r.choice(list(self.kinds.values()))
        s = f"spawn {kind} {self.at()} {r.randint(-180, 180)}"
        if r.random() < 0.6: s += " persist=1"
        if kind == "slime": s += f" size={r.choice([1, 2])}"
        if kind == "phantom": s = s.replace(" 61 ", " 80 ") + " size=0"
        if kind in ANIMALS and r.random() < 0.25: s += " baby"
        elif kind in ANIMALS and r.random() < 0.15: s += " love" + (f"={r.choice(self.players)}" if self.players else "=")
        if kind in TAMABLE and self.players and r.random() < (0.75 if self.theme == "homes" else 0.3):
            s += f" owner={r.choice(self.players)}"
            if kind in ("wolf", "cat", "parrot") and r.random() < 0.3: s += " call=setOrderedToSit,1"
        if kind == "wolf" and " owner" in s and r.random() < 0.3: s += " equip=body,wolf_armor"
        if kind in ("cat", "wolf") and " owner" in s: s += f" data={23 if kind == 'cat' else 21},{r.randint(0, 15)}"
        if kind == "fox": s += f" fox={r.randint(0, 1)}" + (f" trust={r.choice(self.players)}" if self.players and r.random() < 0.3 else "") + (f" equip=mainhand,{r.choice(['sweet_berries', 'egg', 'chicken', 'beef'])}" if r.random() < 0.3 else "")
        if kind == "rabbit": s += f" kind={r.choice([0, 1, 2, 3, 4, 5, 99])}"
        if kind == "panda": s += f" gene={r.randint(0, 6)},{r.randint(0, 6)}"
        if kind == "bee" and r.random() < 0.4: s += " call=setHasNectar,1"
        if kind == "sheep": s += f" dye={r.randint(0, 15)}"
        if kind == "turtle" and r.random() < 0.3 and " baby" not in s: s += " call=setHasEgg,1"
        if kind == "llama" or kind == "trader_llama": s += f" strength={r.randint(1, 5)}"
        if kind == "dolphin" and r.random() < 0.3: s += " call=setGotFish,1"
        if kind == "skeleton": s += " equip=mainhand,bow"
        if r.random() < 0.1: s += f" effect={r.choice(EFFECTS)},{r.randint(20, 900)},{r.randint(0, 2)}"
        self.new(s, self.mobs)
        self.kinds[self.n] = kind

    def happens(self):
        r = self.r
        k = r.random()
        who = r.choice(self.mobs)
        kind = self.kinds[who]
        by = r.choice(self.players) if self.players else None
        if SAVES and r.random() < 0.5:
            some = self.mobs if r.random() < 0.4 else r.sample(self.mobs, r.randint(1, min(3, len(self.mobs))))
            self.say("save " + " ".join(map(str, some)))
        elif k < 0.12 and by: self.say(f"hurt {who} player_attack {r.choice([0.5, 1, 4, 30])} {by}")
        elif k < 0.18: self.say(f"hurt {who} {r.choice(HURTS)} {r.choice([0.5, 1, 3, 8, 100])}")
        elif k < 0.23: self.say(f"hurt {who} mob_attack {r.choice([1, 3])} {r.choice(self.mobs)}")
        elif k < 0.27 and by: self.say(f"hurt {by} mob_attack 1 {who}")
        elif k < 0.40 and by: self.say(f"do {by} pos={self.at().replace(' ', ',')} rot={r.randint(-180, 180)},{r.randint(-60, 60)}")
        elif k < 0.44 and by: self.say(f"do {by} health=20 {r.choice(['sneak=1', 'sneak=0', 'creative', 'sprint=1', 'sprint=0'])}")
        elif k < 0.54 and by: self.say(f"do {by} health=20 equip=mainhand,{FOOD.get(kind, r.choice(HELD))}")
        elif k < 0.61 and kind in ANIMALS: self.say(f"do {who} love{'=' + str(by) if by and r.random() < 0.7 else '='}")
        elif k < 0.67: self.new(f"spawn item {self.at()} 0 item={r.choice(LYING)}", None)
        elif k < 0.73: self.mob()
        elif k < 0.76: self.say(f"do {who} effect={r.choice(EFFECTS)},{r.randint(20, 400)},{r.randint(0, 2)}")
        elif k < 0.78: self.say(f"do {who} fire={r.randint(20, 160)}")
        elif k < 0.81: self.say(f"do {who} pos={self.at().replace(' ', ',')}")
        elif k < 0.86:
            self.night = not self.night
            self.say(f"world {self.sky()}")
        elif k < 0.89: self.say(f"world rain={r.randint(0, 1)}")
        elif k < 0.91: self.say(f"bolt {who}")
        elif k < 0.94:
            x, z = self.spot()
            self.say(f"wall {x} 61 {z} {x + r.randint(0, 2)} {61 + r.randint(0, 1)} {z + r.randint(0, 2)} {r.choice(['stone', 'air', 'air', 'water', 'oak_fence', 'poppy'])}")
        elif k < 0.97 and kind in ("wolf", "cat", "parrot"): self.say(f"do {who} call=setOrderedToSit,{r.randint(0, 1)}")
        elif kind in ANIMALS and "baby" not in kind: self.say(f"do {who} age={r.choice([-100, -40, 0, 0, 200])}")

    def run(self):
        r = self.r
        for _ in range(r.randint(8, 16)):
            self.say(f"run {r.randint(5, 260)} 50")
            for _ in range(r.choice([1, 1, 2, 3])): self.happens()
        self.say(f"run {r.randint(100, 400)} 50")
        return self.out


for k, (theme, name) in enumerate([("wilds", "wildreturns"), ("waters", "waterreturns"), ("homes", "homereturns")]):
    name = name if SAVES else theme
    out, r = [f"# Drawn scenes of animals, written by wilds.py{' saves' if SAVES else ''}."], random.Random(88000 + k + 10 * SAVES)
    for n in range({"wilds": 60, "waters": 40, "homes": 50}[theme]): out += Scene(r, f"{name}{n + 1}", 200000 + 10000 * k + 5000 * SAVES + n * 7, theme).run()
    (HERE / f"{name}.txt").write_text("\n".join(out) + "\n")
    print(name, sum(int(l.split()[1]) for l in out if l.startswith("run ")), "ticks")
