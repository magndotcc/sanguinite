#!/usr/bin/env python3
"""Makes the scenes run.sh records: scenes.py DIR [GROUP ...]. The same seeds give the same scenes."""
import math, random, sys

# A villager's brain draws random numbers of its own, which is the business of mcbrain.
CALM = {"villager": "noai"}
BOATS = ["oak_boat", "bamboo_raft", "spruce_chest_boat", "bamboo_chest_raft", "pale_oak_boat"]
CARTS = ["minecart", "minecart", "minecart", "chest_minecart", "hopper_minecart", "furnace_minecart", "tnt_minecart", "command_block_minecart"]
MOBS = ["pig", "chicken", "zombie", "villager", "iron_golem", "cow"]
ENDS = {  # way in (dx, dz) -> shapes
    "north_south": ((0, 0, -1), (0, 0, 1)), "east_west": ((-1, 0, 0), (1, 0, 0)),
    "south_east": ((0, 0, 1), (1, 0, 0)), "south_west": ((0, 0, 1), (-1, 0, 0)), "north_west": ((0, 0, -1), (-1, 0, 0)), "north_east": ((0, 0, -1), (1, 0, 0)),
}


class Scene:
    def __init__(self, out, name, seed, rng):
        self.out, self.r, self.n = out, rng, 0
        self.say(f"case {name} {seed}")

    def say(self, s): self.out.append(s)

    def fill(self, a, b, state): self.say("fill %d %d %d %d %d %d %s" % (*a, *b, state))

    def spawn(self, kind, x, y, z, yaw=0.0, *more):
        self.n += 1
        self.say(" ".join(["spawn", kind, repr(x), repr(y), repr(z), repr(yaw), *more]))
        return self.n

    def player(self, x, y, z, yaw=0.0, *more):
        self.n += 1
        self.say(" ".join(["player", repr(x), repr(y), repr(z), repr(yaw), *more]))
        return self.n

    def v(self, most, up=0.0):
        return "v=%r,%r,%r" % (self.r.uniform(-most, most), self.r.uniform(-up, up), self.r.uniform(-most, most))


def mob(s, x, y, z, yaw=0.0, *more):
    kind = s.r.choice(MOBS)
    return s.spawn(kind, x, y, z, yaw, CALM.get(kind, "goals=none"), *more)


def rider(s, vehicle, x, y, z, players=0.3):
    r = s.r
    if r.random() < players:
        return s.player(x, y, z, r.uniform(-180, 180), f"ride={vehicle}"), True
    return mob(s, x, y, z, r.uniform(-180, 180), f"ride={vehicle}"), False


def boats(s, k):
    """Boats on water, ice, land and in the air."""
    r = s.r
    land = ["water", "water", "deep", "ice", "stone", "mixed", "stream", "falling", "bubbles", "lava"][k % 10]
    s.fill((-12, 58, -12), (12, 59, 12), "stone")
    if land == "water": s.fill((-12, 60, -12), (12, 62, 12), "water")
    elif land == "deep": s.fill((-6, 60, -6), (6, 68, 6), "water")
    elif land == "ice":
        s.fill((-12, 60, -12), (12, 60, 12), r.choice(["ice", "packed_ice", "blue_ice", "slime_block", "soul_sand"]))
        if r.random() < 0.4: s.fill((-2, 60, -12), (2, 60, 12), "stone")
    elif land == "stone": s.fill((-12, 60, -12), (12, 60, 12), r.choice(["stone", "honey_block", "farmland", "dirt_path", "stone_slab[type=bottom]"]))
    elif land == "mixed":
        s.fill((-12, 60, -12), (12, 60, 12), "water")
        for _ in range(12):
            x, z = r.randint(-5, 5), r.randint(-5, 5)
            s.fill((x, 60, z), (x + r.randint(0, 2), 60, z), r.choice(["stone", "blue_ice", "stone_slab[type=top]", "oak_fence"]))
        for _ in range(6):
            x, z = r.randint(-5, 5), r.randint(-5, 5)
            s.fill((x, 61, z), (x, 61, z), "lily_pad")
    elif land == "stream":
        for i in range(8): s.fill((i - 4, 60, -3), (i - 4, 60, 3), f"water[level={i}]")
        if r.random() < 0.5: s.fill((-4, 61, -3), (3, 62, 3), "water[level=8]")
    elif land == "falling": s.fill((-12, 60, -12), (12, 60, 12), r.choice(["water", "stone", "slime_block", "hay_block"]))
    elif land == "bubbles":
        s.fill((-6, 60, -6), (6, 66, 6), "water")
        s.fill((-2, 60, -2), (2, 66, 2), "bubble_column[drag=%s]" % r.choice(["true", "false"]))
    elif land == "lava": s.fill((-12, 60, -12), (12, 60, 12), "lava")
    y = {"water": 62.9, "deep": r.uniform(61, 67), "ice": 61.0, "stone": 61.0, "mixed": 61.0, "stream": 60.8, "falling": r.uniform(63, 75), "bubbles": 66.6, "lava": 61.0}[land]
    x, z = r.uniform(-3, 3), r.uniform(-3, 3)
    b = s.spawn(r.choice(BOATS), x, y, z, r.uniform(-180, 180), s.v(0.8, 0.2))
    n = r.choice([0, 0, 1, 1, 2])
    driven = False
    for _ in range(n):
        _, p = rider(s, b, x, y, z)
        driven = driven or p
    if driven and r.random() < 0.7: s.say(f"paddle {b} {r.randint(0, 1)} {r.randint(0, 1)}")
    for _ in range(r.randint(0, 2)):
        a, d = r.uniform(0, 2 * math.pi), r.uniform(0.4, 1.8)
        px, pz = x + math.cos(a) * d, z + math.sin(a) * d
        if r.random() < 0.4: s.spawn(r.choice(BOATS), px, y, pz, r.uniform(-180, 180), s.v(0.3))
        else: mob(s, px, y, pz)
    s.say("tick %d" % (75 if land in ("bubbles", "deep") else 25))
    if n and r.random() < 0.5:
        s.say(f"off {b + 1}")
        s.say("tick 3")


def track(s, y, length):
    """A track laid block by block: straight on, round corners, up and down. Returns its places."""
    r = s.r
    x, z = 0, 0
    d = r.choice([(1, 0), (-1, 0), (0, 1), (0, -1)])
    first = d
    used, places = set(), []
    for k in range(length):
        turn = r.random()
        nd = d
        if turn < 0.25: nd = (d[1], d[0]) if r.random() < 0.5 else (-d[1], -d[0])
        if (x + nd[0], z + nd[1]) in used or nd == (-d[0], -d[1]) or abs(x + nd[0]) > 10 or abs(z + nd[1]) > 10:
            nd = d
            if (x + nd[0], z + nd[1]) in used or abs(x + nd[0]) > 10 or abs(z + nd[1]) > 10: break
        used.add((x, z))
        kind, props = "rail", ""
        if nd != d:
            a, b = (-d[0], -d[1]), nd
            shape = next(n for n, (p, q) in ENDS.items() if {(p[0], p[2]), (q[0], q[2])} == {a, b})
        else:
            shape = "east_west" if d[0] else "north_south"
            slope = r.random()
            name = {(1, 0): "east", (-1, 0): "west", (0, 1): "south", (0, -1): "north"}
            up = False
            if slope < 0.15 and y < 68: shape, up = "ascending_" + name[d], True
            elif slope < 0.3 and y > 61: y, shape = y - 1, "ascending_" + name[(-d[0], -d[1])]
            kind = r.choice(["rail", "rail", "powered_rail", "powered_rail", "activator_rail", "detector_rail"])
            # An unpressed detector rail would change under the cart, which is the business of blocks.
            if kind != "rail": props = ",powered=" + ("true" if kind == "detector_rail" else r.choice(["true", "true", "false"]))
            if r.random() < 0.05: props += ",waterlogged=true"
        s.fill((x, y - 1, z), (x, y - 1, z), r.choice(["stone"] * 6 + ["ice", "soul_sand"]))
        s.fill((x, y, z), (x, y, z), f"{kind}[shape={shape}{props}]")
        places.append((x, y, z, shape, d))
        if shape.startswith("ascending") and nd == d and up: y += 1
        d = nd
        x, z = x + d[0], z + d[1]
    end = r.random()
    if end < 0.4: s.fill((x, y, z), (x, y, z), r.choice(["stone", "oak_fence", "stone_slab[type=bottom]"]))
    elif end < 0.7: s.fill((x, y - 1, z), (x, y - 1, z), "stone")
    bx, bz = -first[0], -first[1]
    if r.random() < 0.6: s.fill((bx, places[0][1], bz), (bx, places[0][1], bz), "stone")
    return places


def cart_on(s, places, *more):
    r = s.r
    x, y, z, shape, d = r.choice(places)
    kind = r.choice(CARTS)
    if kind == "furnace_minecart" and r.random() < 0.8:
        more += ("set=fuel,%d" % r.choice([5, 200, 3600]),)
    px, pz = x + 0.5 + (r.uniform(-0.45, 0.45) if d[0] else 0.0), z + 0.5 + (r.uniform(-0.45, 0.45) if d[1] else 0.0)
    speed = r.choice([0.0, 0.05, 0.2, 0.5, 1.2]) * r.choice([1, 1, -1])
    c = s.spawn(kind, px, y + 0.0625 + (0.5 if shape.startswith("asc") else 0.0), pz, r.choice([0.0, 90.0, r.uniform(-180, 180)]), "v=%r,0.0,%r" % (speed * d[0], speed * d[1]), *more)
    if kind in ("chest_minecart", "hopper_minecart"):
        for k in r.sample(range(5), r.randint(0, 3)): s.say(f"put {c} {k} {r.choice(['stone', 'egg', 'iron_sword'])}*{1 if r.random() < 0.3 else 13}".replace("iron_sword*13", "iron_sword*1"))
    if kind == "furnace_minecart": s.say("load %d {PushX:%rd,PushZ:%rd,Fuel:%ds}" % (c, r.uniform(-1, 1), r.uniform(-1, 1), r.choice([0, 6, 400])))
    return c, kind, px, y, pz


def carts(s, k, fresh=False):
    r = s.r
    if fresh:
        s.say("rule fresh 1")
        if r.random() < 0.5: s.say("rule speed %d" % r.choice([1, 8, 16, 40, 100, 1000]))
    s.fill((-14, 56, -14), (14, 57, 14), "stone")
    if k % 9 == 0: s.fill((-14, 58, -14), (14, 58 + r.randint(0, 6), 14), "water")
    places = track(s, r.choice([60, 62, 64]), r.randint(4, 24))
    for _ in range(r.choice([1, 1, 2, 3])):
        c, kind, x, y, z = cart_on(s, places)
        if kind == "minecart" and r.random() < 0.5:
            p, player = rider(s, c, x, y, z, 0.5)
            if player and r.random() < 0.7: s.say(f"keys {p} " + r.choice(["f", "b", "fl", "r", "fr"]))
    if r.random() < 0.35:
        x, y, z, *_ = r.choice(places)
        mob(s, x + 0.5, y + 0.1, z + 0.5)
    s.say("tick 30")


def new_carts(s, k): carts(s, k, True)


def loose_carts(s, k):
    """Carts off the rails: on the ground, falling, pushed, in water and lava."""
    r = s.r
    if k % 3 == 0: s.say("rule fresh 1")
    s.fill((-12, 58, -12), (12, 59, 12), r.choice(["stone", "ice", "slime_block", "hay_block"]))
    wet = r.random()
    if wet < 0.25: s.fill((-12, 60, -12), (12, 60 + r.randint(0, 2), 12), "water")
    elif wet < 0.35: s.fill((-12, 60, -12), (12, 60, 12), "lava")
    y = r.choice([60.0, 60.0, r.uniform(60, 63), r.uniform(63, 76)])
    for _ in range(r.randint(1, 3)):
        kind = r.choice(CARTS)
        x, z = r.uniform(-1.5, 1.5), r.uniform(-1.5, 1.5)
        c = s.spawn(kind, x, y, z, r.uniform(-180, 180), s.v(0.6, 0.1))
        if kind == "minecart" and r.random() < 0.5: rider(s, c, x, y, z)
    if r.random() < 0.4: mob(s, r.uniform(-1.5, 1.5), y, r.uniform(-1.5, 1.5))
    if r.random() < 0.2: s.fill((2, 60, -3), (2, 62, 3), "stone")
    s.say("tick 30")


def hits(s, k):
    """Boats and carts struck until they break."""
    r = s.r
    s.fill((-6, 58, -6), (6, 59, 6), "stone")
    if r.random() < 0.2: s.say("rule drops 0")
    if r.random() < 0.2: s.say("rule tnt 0")
    kind = r.choice(BOATS + CARTS + ["tnt_minecart"] * 3 + ["chest_minecart"])
    v = s.spawn(kind, 0.3, 60.0, 0.4, r.uniform(-180, 180), *([s.v(0.4)] if r.random() < 0.3 else []))
    if "chest" in kind or "hopper" in kind:
        for i in r.sample(range(5 if "hopper" in kind else 27), r.randint(1, 5)): s.say(f"put {v} {i} {r.choice(['stone', 'dirt', 'egg'])}*{r.choice([1, 9, 16])}")
    p = s.player(2.0, 60.0, 0.0, 90.0, *(["creative"] if r.random() < 0.3 else []))
    a = s.spawn("arrow", 1.5, 61.0, 1.5, 0.0, "nogravity", "v=%r,0.0,0.3" % r.uniform(-2, 2), *(["fire=100"] if r.random() < 0.6 else []))
    for _ in range(r.randint(1, 5)):
        how = r.choice(["player_attack", "player_attack", "arrow", "cactus", "explosion", "in_fire", "lava", "fall", "out_of_world", "lightning_bolt"])
        by = f" {p}" if how == "player_attack" else f" {p} {a}" if how == "arrow" else ""
        s.say(f"hurt {v} {how} {r.choice([0.5, 1.0, 2.0, 3.5, 6.0])!r}{by}")
        if r.random() < 0.6: s.say("tick %d" % r.randint(1, 4))
    s.say("tick 5")
    if kind == "tnt_minecart": s.say("tick 60")


def hoppers(s, k):
    """Hopper carts over and under things, and what they pick up."""
    r = s.r
    if k % 2: s.say("rule fresh 1")
    s.fill((-12, 58, -12), (12, 58, 12), "stone")
    s.fill((-8, 60, 0), (8, 60, 0), "rail[shape=east_west]")
    s.fill((-8, 59, 0), (8, 59, 0), "stone")
    if r.random() < 0.2: s.fill((0, 60, 0), (3, 60, 0), "activator_rail[shape=east_west,powered=%s]" % r.choice(["true", "false"]))
    h = s.spawn("hopper_minecart", 0.5, 60.0625, 0.5, 90.0, "v=%r,0.0,0.0" % r.choice([0.0, 0.1, 0.4]))
    for i in range(r.randint(0, 5)): s.say(f"put {h} {i} {r.choice(['stone*60', 'stone*64', 'egg*15', 'dirt*1', 'iron_sword*1'])}")
    if r.random() < 0.35:
        s.fill((-8, 62, 0), (8, 62, 0), "rail[shape=east_west]")
        s.fill((-8, 61, 0), (8, 61, 0), "air")
        for _ in range(r.randint(1, 2)):
            c = s.spawn(r.choice(["chest_minecart", "hopper_minecart", "oak_chest_boat"]), 0.5 + r.uniform(-0.4, 0.4), 61.6, 0.5, 90.0, "nogravity")
            for i in r.sample(range(5), r.randint(1, 4)): s.say(f"put {c} {i} {r.choice(['stone', 'dirt', 'egg'])}*{r.choice([1, 5, 16])}")
    for _ in range(r.randint(0, 5)):
        s.spawn("item", 0.5 + r.uniform(-1, 2.5), 60.2 + r.uniform(0, 1.5), 0.5 + r.uniform(-0.5, 0.5), 0.0, "item=" + r.choice(["stone*3", "stone*40", "egg*9", "dirt*64", "iron_sword"]), "set=pickupDelay,%d" % r.choice([0, 40]), "v=0.0,0.0,0.0")
    s.say("tick 20")


def getting_off(s, k):
    """Riders leaving boats and carts where there is little room."""
    r = s.r
    s.fill((-6, 58, -6), (6, 59, 6), "stone")
    for _ in range(r.randint(10, 60)):
        x, y, z = r.randint(-2, 2), r.choice([59, 60, 60, 61, 61, 62]), r.randint(-2, 2)
        s.fill((x, y, z), (x, y, z), r.choice(["stone", "stone", "oak_fence", "stone_slab[type=bottom]", "stone_slab[type=top]", "ladder[facing=north]", "oak_trapdoor[open=true]", "oak_trapdoor[open=false]", "water", "lava", "air", "snow[layers=5]", "scaffolding", "powder_snow"]))
    kind = r.choice(["minecart", "minecart", "oak_boat", "bamboo_raft", "oak_chest_boat"])
    s.fill((0, 60, 0), (0, 60, 0), r.choice(["air", "air", "rail[shape=north_south]", "activator_rail[shape=east_west,powered=true]", "activator_rail[shape=north_south,powered=true]"]))
    v = s.spawn(kind, 0.5, 60.0625, 0.5, r.choice([0.0, 45.0, 90.0, 180.0, r.uniform(-180, 180)]), *(["set=flipped,1"] if kind == "minecart" and r.random() < 0.4 else []))
    p, _ = rider(s, v, 0.5, 60.0625, 0.5, 0.6)
    s.say("tick 1")
    if r.random() < 0.7:
        s.say(f"off {p}")
        s.say("show")
    s.say("tick 3")


def saved(s, k):
    """What boats and carts keep in NBT, with good, missing and odd values."""
    r = s.r
    s.fill((-2, 58, -2), (2, 59, 2), "stone")
    kind = (["minecart", "chest_minecart", "hopper_minecart", "furnace_minecart", "tnt_minecart", "command_block_minecart", "spawner_minecart"] + BOATS)[k % 12]
    v = s.spawn(kind, 0.5, 60.0, 0.5, 0.0)
    def odd(*good): return r.choice([*good, *good, '"text"', "[1,2]", "{a:1}", "-7b", "3.75f"])
    f = []
    def maybe(name, *good):
        if r.random() < 0.6: f.append(f"{name}:{odd(*good)}")
    maybe("DisplayState", '"minecraft:stone"', '"oak_log"', '{id:"minecraft:oak_log",properties:{axis:"x"}}', '{id:"minecraft:nothing"}', '{id:"minecraft:oak_log",properties:{axis:"q"}}', '{id:"air"}', '{id:"minecraft:furnace",properties:{lit:"true",facing:3}}', '{Name:"minecraft:stone"}')
    maybe("DisplayOffset", "3", "6", "8", "1", "-20", "40000000000L")
    maybe("FlippedRotation", "1b", "0b", "true")
    maybe("HasTicked", "1b", "0b")
    maybe("Fuel", "100s", "3600", "70000", "-5s")
    maybe("PushX", "0.5d", "-1.0f", "2")
    maybe("PushZ", "0.25d", "3.0d")
    maybe("Enabled", "1b", "0b")
    maybe("fuse", "20", "-1", "0")
    maybe("explosion_power", "4.0f", "2.5f", "900.0f", "-3.0f")
    maybe("explosion_speed_factor", "1.0f", "0.25d", "1000")
    maybe("Command", '"say hi"', '""', '"Searge"')
    maybe("SuccessCount", "3", "0")
    maybe("CustomName", '"Bob"', '{text:"Bob",color:"red"}', '{translate:"a.b"}')
    maybe("TrackOutput", "1b", "1b", "0b")
    maybe("LastOutput", '"done"', '{text:"no",italic:1b}')
    maybe("UpdateLastExecution", "1b", "1b", "0b")
    maybe("LastExecution", "1234L", "-1L")
    maybe("Delay", "7s", "-1s")
    maybe("SpawnData", '{entity:{id:"minecraft:pig"}}', '{entity:{id:"zombie",Health:3.0f},custom_spawn_rules:{block_light_limit:[0,7]}}', "{}")
    maybe("SpawnPotentials", '[{data:{entity:{id:"minecraft:cow"}},weight:2},{data:{entity:{}},weight:1}]', "[]")
    maybe("SpawnRange", "9", "4s")
    maybe("MaxSpawnDelay", "100000", "300s")
    if r.random() < 0.3: maybe("LootTable", '"minecraft:chests/simple_dungeon"', '"chests/abandoned_mineshaft"', '"Bad Name"')
    maybe("LootTableSeed", "0L", "77L", "-5")
    if r.random() < 0.7:
        items = []
        for _ in range(r.randint(0, 6)):
            slot = r.choice(["%db" % r.randint(0, 30), "%db" % r.randint(0, 4), "-3b", "200", '"x"'])
            items.append("{" + ",".join(x for x in [f"Slot:{slot}" if r.random() < 0.95 else "", 'id:"%s"' % r.choice(["minecraft:stone", "dirt", "minecraft:egg", "minecraft:nope", "minecraft:air"]), "count:%s" % r.choice(["1", "5", "64", "0", "99", "120", "3b"]) if r.random() < 0.9 else ""] if x) + "}")
        f.append("Items:[%s]" % ",".join(items))
    s.say("load %d {%s}" % (v, ",".join(f)))
    s.say("show")
    s.say(f"save {v}")


GROUPS = {"boats": (boats, 500), "carts": (carts, 600), "new_carts": (new_carts, 600), "loose_carts": (loose_carts, 400), "hits": (hits, 400), "hoppers": (hoppers, 300), "getting_off": (getting_off, 500), "saved": (saved, 480)}


def main():
    where, names = sys.argv[1], sys.argv[2:] or list(GROUPS)
    for name in names:
        make, count = GROUPS[name]
        out = []
        for k in range(count):
            seed = (sum(map(ord, name)) * 100003 + k * 7919) & 0x7FFFFFFF
            make(Scene(out, f"{name}{k}", seed, random.Random(f"{name}/{k}")), k)
        with open(f"{where}/{name}.txt", "w") as f: f.write("\n".join(out) + "\n")


if __name__ == "__main__": main()
