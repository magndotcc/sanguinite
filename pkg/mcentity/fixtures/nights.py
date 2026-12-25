#!/usr/bin/env python3
"""Writes scenarios/nights.txt, depths.txt, sieges.txt: long drawn scenes of monsters among players, animals, water, walls and
doors, with whatever may happen to them. Always the same text. `nights.py saves` writes them with `save` in the middle, as
nightreturns.txt, depthreturns.txt and siegereturns.txt."""
import random, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent / "scenarios"
SAVES = "saves" in sys.argv[1:]
UNDEAD = "zombie zombie husk drowned zombie_villager zombified_piglin skeleton skeleton stray bogged parched wither_skeleton".split()
OTHERS = "spider cave_spider creeper creeper enderman enderman witch slime magma_cube phantom silverfish endermite blaze vex zombie_horse skeleton_horse".split()
ILLAGERS = "pillager vindicator evoker ravager witch illusioner".split()
WATER = "guardian guardian elder_guardian drowned drowned squid glow_squid cod salmon tropical_fish pufferfish dolphin turtle".split()
TAME = "cow sheep pig chicken wolf cat iron_golem snow_golem horse rabbit turtle".split()
TOOLS = {"zombie": "iron_sword iron_axe iron_shovel iron_spear", "husk": "iron_sword stone_spear", "drowned": "trident trident fishing_rod nautilus_shell", "skeleton": "bow bow bow iron_sword", "stray": "bow", "bogged": "bow",
         "parched": "bow", "wither_skeleton": "stone_sword", "zombified_piglin": "golden_sword golden_spear crossbow", "zombie_villager": "stone_sword", "vex": "iron_sword", "pillager": "crossbow", "vindicator": "iron_axe",
         "illusioner": "bow", "zombie_horse": "", "skeleton_horse": ""}
# Who rides whom, and who else is about in scenes of riders, leads and the Nether's fliers.
CREWS = [("spider", "skeleton"), ("spider", "stray"), ("chicken", "zombie baby"), ("chicken", "husk baby"), ("zombie_horse", "zombie"), ("skeleton_horse", "skeleton"), ("ravager", "pillager"), ("ravager", "evoker"),
         ("ravager", "vindicator"), ("strider", "zombified_piglin"), ("pig", "husk"), ("cow", "drowned"), ("horse", "wither_skeleton"), ("cave_spider", "bogged")]
MORE = "blaze ghast shulker magma_cube wither_skeleton enderman enderman creeper creeper spider witch witch phantom slime silverfish".split()
LED = "cow sheep pig wolf horse zombie_horse skeleton_horse iron_golem snow_golem".split()
ARMOUR = "head,iron_helmet head,leather_helmet head,carved_pumpkin head,diamond_helmet chest,iron_chestplate chest,golden_chestplate legs,chainmail_leggings feet,iron_boots feet,leather_boots".split()
WALLS = "stone cobblestone oak_planks glass oak_leaves oak_fence cobblestone_wall stone_slab iron_bars cactus soul_sand slime_block honey_block hay_block magma_block sand cobweb torch oak_trapdoor ladder".split()
LYING = "iron_sword diamond_sword stone_axe bow crossbow iron_helmet golden_helmet leather_chestplate diamond_boots rotten_flesh*3 bone*5 arrow*12 carrot*2 trident shield turtle_egg gold_ingot*2 iron_spear".split()
EFFECTS = "speed slowness strength weakness resistance regeneration poison wither invisibility fire_resistance levitation slow_falling jump_boost glowing water_breathing blindness infested oozing weaving wind_charged".split()
HURTS = "mob_attack arrow magic on_fire fall explosion cactus thorns generic in_wall freeze lightning_bolt drown".split()


class Scene:
    def __init__(self, r, name, seed, theme):
        self.r, self.theme, self.n, self.far, self.floor = r, theme, 0, r.choice([7, 11, 16]), 61
        self.doors, self.leads = [], []
        self.mobs, self.players, self.out = [], [], [f"case {name} {seed}"]
        ground = r.choice(["grass_block", "stone", "sand", "grass_block"])
        self.say(f"fill -40 56 -40 40 60 40 {ground}")
        if theme == "depths":
            self.say(f"fill {-self.far - 3} 57 {-self.far - 3} {self.far + 3} {r.choice([60, 63, 66])} {self.far + 3} water")
        for _ in range(r.randint(0, 6)):
            x, z = self.spot()
            self.say(f"fill {x} 61 {z} {x + r.randint(0, 4)} {61 + r.randint(0, 2)} {z + r.randint(0, 4)} {r.choice(WALLS)}")
        for _ in range(r.randint(0, 2) if theme != "depths" else 0):
            x, z = self.spot()
            self.say(f"fill {x} {r.choice([58, 60])} {z} {x + r.randint(1, 5)} 60 {z + r.randint(1, 5)} {r.choice(['water', 'water', 'water', 'lava', 'powder_snow'])}")
        if r.random() < 0.4: self.hut()
        self.night = r.random() < 0.7
        self.homes = []
        village = ""
        if theme == "sieges":
            self.homes = [self.spot() for _ in range(r.randint(1, 4))]
            village = " village=1" + "".join(f" home={x},61,{z}" for x, z in self.homes)
        self.say(f"world drawn=1 keep=1 hits=1 gear=1 difficulty={r.choice([1, 2, 2, 3, 3])}{village} {self.sky()} time={r.choice([0, 1000, 24000])}")
        for _ in range(r.choice([0, 1, 1, 1, 2, 2]) if theme != "sieges" else r.randint(1, 2)): self.player()
        for _ in range(r.randint(2, 7)): self.mob()

    def say(self, s): self.out.append(s)
    def spot(self): return self.r.randint(-self.far, self.far), self.r.randint(-self.far, self.far)
    def sky(self): return "day=18000 dark=11 burn=0 light=0" if self.night else f"day=6000 dark=0 burn=1 light={self.r.choice([0, 0, 12])}"

    def hut(self):
        """A room with a closed door, as those they break and those they are kept out by."""
        r = self.r
        x, z = self.spot()
        self.say(f"fill {x} 61 {z} {x + 5} 64 {z + 5} oak_planks")
        self.say(f"fill {x + 1} 61 {z + 1} {x + 4} 63 {z + 4} air")
        if r.random() < 0.7:
            side, op = r.choice(["oak", "iron"]), r.choice(["false", "false", "true"])
            self.doors.append((x + 2, z))
            self.say(f"fill {x + 2} 61 {z} {x + 2} 61 {z} {side}_door[half=lower,facing=south,open={op}]")
            self.say(f"fill {x + 2} 62 {z} {x + 2} 62 {z} {side}_door[half=upper,facing=south,open={op}]")
        else:
            self.say(f"fill {x + 2} 61 {z} {x + 2} 62 {z} air")

    def at(self):
        x, z = self.spot()
        y = 61 if self.theme != "depths" else self.r.choice([58, 59, 61, 67])
        return f"{x + self.r.choice([0.5, 0.5, 0.3])} {y} {z + 0.5}"

    def new(self, line, group):
        self.n += 1
        self.say(line)
        if group is not None: group.append(self.n)

    def player(self):
        r = self.r
        s = f"player {self.at()} {r.randint(-180, 180)}"
        if r.random() < 0.2: s += " creative"
        if r.random() < 0.15: s += " sneak=1"
        for a in ARMOUR:
            if r.random() < 0.12: s += f" equip={a}"
        if r.random() < 0.6: s += f" equip=mainhand,{r.choice(['iron_sword', 'bow', 'shield', 'wheat', 'bone', 'cod'])}"
        self.new(s, self.players)

    def mob(self):
        r = self.r
        pool = {"nights": UNDEAD + OTHERS + TAME, "depths": WATER + WATER + UNDEAD, "sieges": ILLAGERS + ILLAGERS + ["zombie", "iron_golem", "wolf", "creeper"], "crews": MORE + MORE + LED}[self.theme]
        if self.theme == "crews" and r.random() < 0.45:
            mount, rider = r.choice(CREWS)
            at = self.at()
            self.new(f"spawn {mount} {at} {r.randint(-180, 180)} persist=1", self.mobs)
            kind = rider.split()[0]
            tool = f" equip=mainhand,{r.choice(TOOLS[kind].split())}" if TOOLS.get(kind) else ""
            self.new(f"spawn {kind} {at} 0{' baby' if 'baby' in rider else ''} ride={self.n} persist=1{tool}", self.mobs)
            return
        kind = r.choice(pool)
        s = f"spawn {kind} {self.at()} {r.randint(-180, 180)}"
        if r.random() < 0.75: s += " persist=1"
        if kind in ("slime", "magma_cube"): s += f" size={r.choice([1, 2, 4])}"
        if kind == "phantom": s = s.replace(" 61 ", " 80 ") + f" size={r.choice([0, 0, 3])}"
        if TOOLS.get(kind) and r.random() < 0.8: s += f" equip=mainhand,{r.choice(TOOLS[kind].split())}"
        if kind in UNDEAD:
            for a in ARMOUR:
                if r.random() < 0.08: s += f" equip={a}"
            if r.random() < 0.4: s += " call=setCanPickUpLoot,1"
        if kind in ("zombie", "husk", "drowned", "zombie_villager", "zombified_piglin", "cow", "sheep", "pig", "chicken", "wolf", "cat", "rabbit", "turtle") and r.random() < 0.2: s += " baby"
        if kind == "zombie" and r.random() < 0.4: s += " call=setCanBreakDoors,1"
        if kind == "creeper" and r.random() < 0.15: s += " charge"
        if kind == "enderman" and r.random() < 0.3: s += " carry=9"
        if kind in ILLAGERS and r.random() < 0.3: s += " set=canJoinRaid,1"
        if kind in ("wolf", "cat") and self.players and r.random() < 0.6: s += f" owner={r.choice(self.players)}"
        if r.random() < 0.12: s += f" effect={r.choice(EFFECTS)},{r.randint(20, 900)},{r.randint(0, 2)}"
        self.new(s, self.mobs)
        if kind in LED: self.leads.append(self.n)

    def happens(self):
        r = self.r
        k = r.random()
        who = r.choice(self.mobs)
        by = r.choice(self.players) if self.players else None
        if SAVES and r.random() < 0.5:
            some = self.mobs if r.random() < 0.4 else r.sample(self.mobs, r.randint(1, min(3, len(self.mobs))))
            self.say("save " + " ".join(map(str, some)))
        elif k < 0.16 and by: self.say(f"hurt {who} player_attack {r.choice([0.5, 1, 4, 7, 30])} {by}")
        elif k < 0.24: self.say(f"hurt {who} {r.choice(HURTS)} {r.choice([0.5, 1, 3, 8, 100])}")
        elif k < 0.30: self.say(f"hurt {who} mob_attack {r.choice([1, 3])} {r.choice(self.mobs)}")
        elif k < 0.42 and by: self.say(f"do {by} pos={self.at().replace(' ', ',')} rot={r.randint(-180, 180)},{r.randint(-60, 60)}")
        elif self.theme == "crews" and k < 0.46: self.say(f"do {who} off=1")
        elif self.theme == "crews" and k < 0.54 and by and self.leads:
            self.say(f"do {self.leads.pop()} leash={by}")
        elif k < 0.48 and by: self.say(f"do {by} health=20 {r.choice(['sneak=1', 'sneak=0', 'creative', 'sprint=1'])}")
        elif k < 0.54 and by: self.say(f"do {by} health=20 equip={r.choice(ARMOUR + ['mainhand,iron_sword', 'mainhand,shield', 'head,carved_pumpkin'])}")
        elif k < 0.62: self.new(f"spawn item {self.at()} 0 item={r.choice(LYING)}", None)
        elif k < 0.70: self.mob()
        elif k < 0.75: self.say(f"do {who} effect={r.choice(EFFECTS)},{r.randint(20, 400)},{r.randint(0, 2)}")
        elif k < 0.78: self.say(f"do {who} fire={r.randint(20, 160)}")
        elif k < 0.81: self.say(f"do {who} pos={self.at().replace(' ', ',')}")
        elif k < 0.85:
            self.night = not self.night
            self.say(f"world {self.sky()}")
        elif k < 0.88: self.say(f"world difficulty={r.choice([1, 2, 3])}")
        elif k < 0.91: self.say(f"world rain={r.randint(0, 1)}")
        elif k < 0.94: self.say(f"bolt {who}")
        elif k < 0.97:
            x, z = self.spot()
            x2, y2, z2 = x + r.randint(0, 2), 61 + r.randint(0, 1), z + r.randint(0, 2)
            line = f"wall {x} 61 {z} {x2} {y2} {z2} {r.choice(['stone', 'air', 'air', 'water', 'oak_fence'])}"
            # Half a door is no door: paths would notice each half on its own.
            if not any(x <= a <= x2 and z <= b <= z2 for a, b in self.doors): self.say(line)
        elif by and self.theme == "sieges": self.say(f"slay {by} {r.choice(['pillager', 'vindicator', 'witch'])}")
        elif by: self.say(f"do {by} spectator" if r.random() < 0.3 else f"do {who} target={by}")

    def run(self):
        r = self.r
        if self.theme == "sieges":
            self.say(f"do {self.players[0]} effect=raid_omen,600,0")
            self.say(f"raid {self.players[0]} 0 61 0{r.choice(['', ' 2', ' 5'])}")
        for _ in range(r.randint(8, 16)):
            self.say(f"run {r.randint(5, 260)} 50")
            for _ in range(r.choice([1, 1, 2, 3])): self.happens()
        self.say(f"run {r.randint(100, 400)} 50")
        return self.out


for k, (theme, name) in enumerate([("nights", "nightreturns"), ("depths", "depthreturns"), ("sieges", "siegereturns")] + ([] if SAVES else [("crews", "")])):
    name = name if SAVES else theme
    out, r = [f"# Drawn scenes of monsters, written by nights.py{' saves' if SAVES else ''}."], random.Random(77000 + k + 10 * SAVES)
    for n in range({"nights": 70, "depths": 40, "sieges": 40, "crews": 60}[theme]): out += Scene(r, f"{name}{n + 1}", 80000 + 10000 * k + 5000 * SAVES + n * 7, theme).run()
    (HERE / f"{name}.txt").write_text("\n".join(out) + "\n")
    print(name, sum(int(l.split()[1]) for l in out if l.startswith("run ")), "ticks")
