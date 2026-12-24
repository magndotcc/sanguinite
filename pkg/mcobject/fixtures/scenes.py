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
    s.say("rule news 1")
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


NEXT = {0: (0, -1, 0), 1: (0, 1, 0), 2: (0, 0, -1), 3: (0, 0, 1), 4: (-1, 0, 0), 5: (1, 0, 0)}
WALLS = ["stone", "stone", "stone", "oak_planks", "glass", "oak_fence", "dirt", "stone_slab[type=bottom]", "stone_slab[type=double]", "oak_leaves", "repeater", "comparator", "chest", "ice", "sand", "air", "oak_stairs[facing=north]", "soul_sand", "barrier"]
FILLS = ["water", "lava", "torch", "snow[layers=2]", "stone_pressure_plate", "cobweb", "stone", "short_grass", "stone_slab[type=bottom]", "ladder[facing=east]"]
BLOWS = ["player_attack", "player_attack", "player_attack", "mob_attack", "arrow", "trident", "explosion", "player_explosion", "in_fire", "on_fire", "campfire", "lava", "cactus", "fall", "generic", "generic_kill", "out_of_world", "lightning_bolt", "in_wall", "drown", "magic", "mace_smash", "fireball", "falling_anvil", "thorns", "wither_skull"]


def tell(s, grief=0.8, drops=0.85, blocks=0.9):
    s.say("rule news 1")
    if s.r.random() > grief: s.say("rule grief 0")
    if s.r.random() > drops: s.say("rule drops 0")
    if s.r.random() > blocks: s.say("rule blocks 0")


def people(s):
    """A player, maybe creative, maybe one who may not build, and a zombie: who strikes."""
    r = s.r
    p = s.player(3.0, 60.0, 0.5, 90.0, *(["creative"] if r.random() < 0.25 else []))
    if r.random() < 0.15: s.say(f"adventure {p}")
    if r.random() < 0.15: s.say("rule guarded 1")
    z = s.spawn("zombie", -3.0, 60.0, 0.5, 0.0, "goals=none")
    return p, z


def strike(s, who, p, z):
    how = s.r.choice(BLOWS)
    by = f" {p}" if how.startswith("player") or how == "mace_smash" else f" {z}" if how == "mob_attack" else s.r.choice(["", f" {p}", f" {z}"]) if how in ("arrow", "trident", "explosion", "fireball", "thorns") else ""
    s.say(f"strike {who} {how} {s.r.choice([0.5, 1.0, 4.0, 30.0])!r}{by}")


def wall(s, d, blocks=1.0):
    """What is behind something hanging around (0, 61, 0)."""
    dx, dy, dz = NEXT[d]
    r = s.r
    def span(v): return (-3 if v == 0 else -v, 3 if v == 0 else -v)
    (x0, x1), (y0, y1), (z0, z1) = span(dx), span(dy), span(dz)
    s.fill((x0, 61 + max(y0, -2), z0), (x1, 61 + y1, z1), r.choice(["stone", "stone", "oak_planks", "glass", "dirt"]))
    for _ in range(int(r.choice([0, 0, 1, 2, 5]) * blocks)):
        at = (r.randint(x0, x1), 61 + r.randint(max(y0, -2), y1), r.randint(z0, z1))
        s.fill(at, at, r.choice(WALLS))


def frames(s, k):
    """Frames placed, filled, struck, shoved, and what happens when the wall goes."""
    r = s.r
    tell(s)
    s.fill((-6, 57, -6), (6, 57, 6), "stone")
    d = r.randint(0, 5)
    wall(s, d)
    dx, dy, dz = NEXT[d]
    if r.random() < 0.2: s.fill((0, 61, 0), (0, 61, 0), r.choice(FILLS))
    fs = []
    for i in range(r.randint(1, 3)):
        at = (0, 61, 0) if i == 0 or r.random() < 0.4 else tuple(a + r.randint(-1, 1) * (1 - abs(b)) for a, b in zip((0, 61, 0), (dx, dy, dz)))
        s.n += 1
        fs.append(s.n)
        s.say("hang %s %d %d %d %d" % (r.choice(["item_frame", "glow_item_frame"]), *at, d if r.random() < 0.8 else r.randint(0, 5)))
    for f in fs:
        if r.random() < 0.75:
            s.say(f"frame {f} item={r.choice(['stone', 'diamond_sword', 'filled_map', 'clock'])}" + r.choice(["", " turn=%d" % r.randint(1, 7)]) + r.choice(["", "", " chance=%r" % r.choice([0.0, 0.5, 0.25])]) + (" fixed" if r.random() < 0.15 else ""))
    s.say("show")
    p, z = people(s)
    for _ in range(r.randint(1, 3)):
        what = r.random()
        f = r.choice(fs)
        if what < 0.6: strike(s, f, p, z)
        elif what < 0.7: s.say("shove %d %r 0.0 0.0" % (f, r.choice([0.0, 0.1, -0.3])))
        elif what < 0.75: s.say(f"struck {f}")
        elif what < 0.9:
            at = (-dx, 61 - dy, -dz) if r.random() < 0.7 else (0, 61, 0)
            s.fill(at, at, r.choice(WALLS))
        s.say("tick %d" % r.randint(1, 3))
    if k % 2:
        s.say("skip 98")
        s.say("tick 5")


PAINTINGS = ["alban", "kebab", "wanderer", "graham", "pool", "courbet", "bust", "match", "skull_and_roses", "fighters", "pointer", "burning_skull", "skeleton", "donkey_kong", "earth", "wind", "backyard", "pond", "unpacked", "bouquet", "cavebird", "passage", "tides"]


def paintings(s, k):
    """Which painting goes up, whether it stays, and how it breaks."""
    r = s.r
    tell(s)
    s.fill((-6, 57, -6), (6, 57, 6), "stone")
    d = r.randint(2, 5)
    dx, _, dz = NEXT[d]
    w, h, down = r.randint(0, 4), r.randint(0, 4), r.randint(0, 3)
    s.fill((-dx if dx else -r.randint(0, w), 61 - down, -dz if dz else -r.randint(0, w)), (-dx if dx else w, 61 + h, -dz if dz else w), r.choice(["stone", "stone", "oak_planks", "repeater"]))
    for _ in range(r.choice([0, 0, 1, 3])):
        at = (r.randint(-2, 2) * (dx == 0), 61 + r.randint(-1, 3), r.randint(-2, 2) * (dz == 0))
        s.fill(at, at, r.choice(FILLS))
    ps = []
    for i in range(r.randint(1, 3)):
        at = (0, 61, 0) if i == 0 else (r.randint(-3, 3) * (dx == 0), 61 + r.randint(-1, 3), r.randint(-3, 3) * (dz == 0))
        s.n += 1
        kind = r.random()
        if kind < 0.6: s.say("paint %d %d %d %d" % (*at, d))
        elif kind < 0.7: s.say("hang item_frame %d %d %d %d" % (*at, d))
        else:
            ps.append(s.n)
            s.say("paintas %d %d %d %d %s" % (*at, d, r.choice(PAINTINGS)))
    s.say("show")
    p, z = people(s)
    for f in ps:
        if r.random() < 0.7: strike(s, f, p, z)
        elif r.random() < 0.3: s.say(f"shove {f} 0.1 0.0 0.0")
    s.say("tick 2")
    if r.random() < 0.5:
        at = (-dx, 61, -dz)
        s.fill(at, at, r.choice(WALLS))
    if k % 2: s.say("skip 101")


FLOORS = ["stone", "stone", "stone_slab[type=bottom]", "oak_fence", "white_carpet", "snow[layers=3]", "farmland", "oak_stairs[facing=east]", "hopper", "torch", "chest", "lectern", "cactus", "air", "white_bed[facing=north,part=foot]", "short_grass", "cauldron", "dirt_path", "soul_sand", "barrier", "scaffolding", "oak_trapdoor[open=false]"]


def cushions(s, k):
    """Cushions laid on all kinds of floors, in fire, lava and water, struck, and undermined."""
    r = s.r
    tell(s)
    s.fill((-6, 57, -6), (6, 57, 6), "stone")
    for x in range(-1, 2):
        for z in range(-1, 2):
            if r.random() < 0.8: s.fill((x, 59, z), (x, 59, z), r.choice(FLOORS[:2]) if r.random() < 0.5 else r.choice(FLOORS))
    if r.random() < 0.45:
        at = (r.randint(-1, 1), 60, r.randint(-1, 1))
        s.fill(at, at, r.choice(["water", "lava", "fire", "soul_fire", "stone", "white_carpet", "torch", "stone_slab[type=top]", "oak_fence", "stone_slab[type=bottom]"]))
    y = r.choice([60.0, 60.0, 60.0, 59.5, 59.9375, 60.0625, 59.0, 60.01, 60.5, 59.875])
    s.n += 1
    c = s.n
    s.say("cushion %r %r %r" % (r.choice([0.5, 0.5, 0.0, 1.0, r.uniform(-1, 1.5)]), y, r.choice([0.5, 0.5, 0.0, r.uniform(-1, 1.5)])))
    s.say("show")
    p, z = people(s)
    if r.random() < 0.6: strike(s, c, p, z)
    elif r.random() < 0.3: s.say(f"struck {c}")
    elif r.random() < 0.3: s.say(f"shove {c} 0.0 0.2 0.0")
    s.say("tick 3")
    if r.random() < 0.4: s.fill((-1, 59, -1), (1, 59, 1), r.choice(["air", "stone_slab[type=bottom]", "water", "fire"]))
    s.say("skip %d" % r.choice([96, 97, 98, 99, 100, 101]))
    s.say("tick 2")


def knots(s, k):
    """Knots on fences and on what is none."""
    r = s.r
    tell(s)
    s.fill((0, 60, 0), (0, 60, 0), r.choice(["oak_fence", "nether_brick_fence", "oak_fence", "stone", "oak_fence_gate", "cobblestone_wall"]))
    s.n += 1
    c = s.n
    s.say("hang leash_knot 0 60 0 0")
    s.say("show")
    p, z = people(s)
    if r.random() < 0.5: strike(s, c, p, z)
    elif r.random() < 0.3: s.say(f"shove {c} 0.1 0.0 0.0")
    s.say("tick 2")
    if r.random() < 0.5: s.fill((0, 60, 0), (0, 60, 0), r.choice(["air", "birch_fence"]))
    s.say("skip %d" % r.choice([96, 97, 98, 99, 100, 101]))
    s.say("tick 2")


WEAR = ["head,iron_helmet", "chest,diamond_chestplate", "legs,leather_leggings", "feet,golden_boots", "mainhand,iron_sword", "offhand,shield"]


def ground(s):
    r = s.r
    s.fill((-6, 58, -6), (6, 59, 6), r.choice(["stone", "stone", "ice", "slime_block", "soul_sand"]))
    if r.random() < 0.35: s.fill((-2, 60, -2), (2, 60 + r.randint(0, 2), 2), r.choice(["water", "water", "water[level=3]", "lava", "cobweb", "powder_snow", "ladder[facing=north]", "fire"]))
    if r.random() < 0.15: s.fill((0, 61, 0), (0, 62, 0), "stone")


def stand_data(s):
    r = s.r
    f = [f"{n}:1b" for n in ("Small", "ShowArms", "NoBasePlate", "Invisible") if r.random() < 0.3]
    if r.random() < 0.15: f.append("Marker:1b")
    if r.random() < 0.2: f.append("DisabledSlots:%d" % r.choice([4144959, 7, 256]))
    return "{" + ",".join(f) + "}"


def stands(s, k):
    """Armor stands falling, floating, burning, pushed about and broken."""
    r = s.r
    tell(s)
    ground(s)
    y = r.choice([60.0, 60.0, 61.5, 64.0])
    a = s.spawn("armor_stand", r.uniform(-1, 1), y, r.uniform(-1, 1), r.uniform(-180, 180), *(["nogravity"] if r.random() < 0.15 else []), *([s.v(0.5, 0.4)] if r.random() < 0.4 else []))
    if r.random() < 0.6: s.say(f"load {a} {stand_data(s)}")
    for w in WEAR:
        if r.random() < 0.25: s.say(f"do {a} equip={w}")
    if r.random() < 0.15: s.say(f"do {a} attr=scale,{r.choice([0.5, 1.7])!r}")
    if r.random() < 0.3: s.spawn(r.choice(["minecart", "minecart", "chest_minecart", "oak_boat"]), r.uniform(-1.2, 1.2), 60.0, r.uniform(-1.2, 1.2), 0.0)
    p, z = people(s)
    s.say("tick %d" % r.randint(1, 12))
    for _ in range(r.randint(0, 4)):
        strike(s, a, p, z)
        if r.random() < 0.1: s.say(f"struck {a}")
        s.say("tick %d" % r.choice([1, 2, 5, 6, 8]))
    s.say("tick 10")


def mannequins(s, k):
    """Mannequins, which live like players nobody steers."""
    r = s.r
    s.say("rule news 0")
    ground(s)
    a = s.spawn("mannequin", r.uniform(-1, 1), r.choice([60.0, 60.0, 62.0, 66.0]), r.uniform(-1, 1), r.uniform(-180, 180), *(["nogravity"] if r.random() < 0.1 else []), *([s.v(0.5, 0.4)] if r.random() < 0.4 else []))
    f = ["pose:%s" % r.choice(["crouching", "swimming", "fall_flying", "sleeping", "standing"])] if r.random() < 0.5 else []
    if r.random() < 0.3: f.append("immovable:1b")
    if f: s.say(f"load {a} {{{','.join(f)}}}")
    for w in WEAR:
        if r.random() < 0.15: s.say(f"do {a} equip={w}")
    if r.random() < 0.3: s.spawn(r.choice(["pig", "minecart"]), r.uniform(-0.6, 0.6), 60.0, r.uniform(-0.6, 0.6), 0.0)
    p, z = people(s)
    s.say("tick %d" % r.randint(1, 10))
    for _ in range(r.randint(0, 3)):
        s.say("hurt %d %s %r%s" % (a, *r.choice([("player_attack", 3.0, f" {p}"), ("mob_attack", 5.0, f" {z}"), ("cactus", 1.0, ""), ("generic", 30.0, ""), ("in_fire", 1.0, "")])))
        s.say("tick %d" % r.choice([1, 4, 12]))
    s.say("tick 22")


def decor_saved(s, k):
    """What decorations, stands and mannequins keep in NBT, with good, missing and odd values."""
    r = s.r
    s.fill((-2, 58, -2), (2, 59, 2), "stone")
    kind = ["item_frame", "glow_item_frame", "painting", "cushion", "leash_knot", "armor_stand", "armor_stand", "mannequin", "mannequin"][k % 9]
    if kind in ("item_frame", "glow_item_frame", "leash_knot"):
        s.n += 1
        v = s.n
        s.say(f"hang {kind} 0 60 0 {r.randint(0, 5)}")
    elif kind == "painting":
        s.n += 1
        v = s.n
        s.say(f"paintas 0 60 0 {r.randint(2, 5)} {r.choice(PAINTINGS)}")
    elif kind == "cushion":
        s.n += 1
        v = s.n
        s.say("cushion 0.5 60.0 0.5")
    else: v = s.spawn(kind, 0.5, 60.0, 0.5, 0.0, *(["nogravity"] if r.random() < 0.2 else []))
    def odd(*good): return r.choice([*good, *good, *good, '"text"', "[1,2]", "{a:1}", "-7b", "3.75f"])
    f = []
    def maybe(name, *good):
        if r.random() < 0.6: f.append(f"{name}:{odd(*good)}")
    maybe("block_pos", "[I;1,61,2]", "[I;0,60,0]", "[I;40,60,0]", "[1,60,3]", "[I;1,2]", "[I;1,60,1,7]", "[I;0,76,0]", "[I;0,75,0]")
    maybe("Item", '{id:"minecraft:stone",count:1}', '{id:"dirt",count:9}', '{id:"minecraft:nope",count:1}', '{id:"minecraft:air"}', "{}")
    maybe("ItemRotation", "3b", "9b", "-3b", "300")
    maybe("ItemDropChance", "0.5f", "1.0f", "2")
    maybe("Facing", "0b", "1b", "2b", "3b", "4b", "5b", "9b")
    maybe("facing", "0b", "1b", "2b", "3b", "7b", "-2b")
    maybe("Invisible", "1b", "0b")
    maybe("Fixed", "1b", "0b")
    maybe("variant", '"minecraft:pool"', '"earth"', '"minecraft:nope"', '"wanderer"')
    maybe("color", '"red"', '"light_gray"', '"white"', '"RED"', '"mauve"')
    maybe("Small", "1b", "0b")
    maybe("ShowArms", "1b", "0b")
    maybe("DisabledSlots", "16", "4144959", "-1", "70000000000L")
    maybe("NoBasePlate", "1b", "0b")
    maybe("Marker", "1b", "0b")
    if r.random() < 0.6:
        def turns(): return r.choice(["[1.0f,2.0f,3.0f]", "[-370.5f,720.0f,0.0f]", "[0.0f,0.0f,0.0f]", "[-10.0f,0.0f,-10.0f]", "[1,2,3]", "[I;4,5,6]", "[1.0f,2.0f]", "[1.0f,2.0f,3.0f,4.0f]", '"no"', "[-360.0f,0.0f,0.0f]", '[1.0f,"x",2.0f,3.0f]'])
        f.append("Pose:{" + ",".join(f"{q}:{turns()}" for q in ("Head", "Body", "LeftArm", "RightArm", "LeftLeg", "RightLeg") if r.random() < 0.5) + "}")
    maybe("profile", '{name:"Steve"}', '"Alex"', '{id:[I;1,2,3,4]}', '{id:[I;1,2,3,4],name:"Bob",properties:[{name:"textures",value:"abc"}]}', "{}", '{texture:"minecraft:a/b",model:"slim"}', '{name:"far too long a name for a player"}')
    maybe("hidden_layers", '["cape","hat"]', "[]", '["cape","nope","jacket"]', '["left_sleeve","right_sleeve","left_pants_leg","right_pants_leg"]')
    maybe("main_hand", '"left"', '"right"', '"both"')
    maybe("pose", '"crouching"', '"sleeping"', '"dying"', '"standing"', '"swimming"', '"fall_flying"')
    maybe("immovable", "1b", "0b")
    maybe("description", '"A friend"', '{text:"Bob",color:"red"}', '{translate:"entity.minecraft.mannequin.label"}')
    maybe("hide_description", "1b", "0b", "0b")
    s.say("load %d {%s}" % (v, ",".join(f)))
    s.say("show")
    s.say(f"save {v}")


COPPER = ["copper_block", "exposed_copper", "weathered_copper", "oxidized_copper", "waxed_copper_block", "waxed_oxidized_copper", "oxidized_cut_copper", "weathered_copper_grate", "exposed_chiseled_copper", "oxidized_cut_copper_stairs[facing=west,half=top]", "weathered_copper_bulb[lit=true]", "stone"]


def bolts(s, k):
    """Lightning on mobs, items, vehicles, decorations and copper."""
    r = s.r
    tell(s)
    s.fill((-7, 57, -7), (7, 58, 7), "stone")
    s.fill((-7, 59, -7), (7, 59, 7), r.choice(["stone", "stone", "dirt", "glass", "copper_block", "oxidized_copper"]))
    if r.random() < 0.5:
        for _ in range(r.randint(5, 40)):
            at = (r.randint(-3, 3), r.choice([58, 59, 59]), r.randint(-3, 3))
            s.fill(at, at, r.choice(COPPER))
    if r.random() < 0.2: s.fill((-1, 60, -1), (1, 60, 1), r.choice(["water", "fire", "stone"]))
    for _ in range(r.randint(0, 5)):
        x, z = r.uniform(-4.5, 4.5), r.uniform(-4.5, 4.5)
        kind = r.choice(["pig", "creeper", "cow", "armor_stand", "item", "minecart", "oak_boat", "end_crystal", "interaction", "marker", "block_display", "chicken", "zombie"])
        if kind == "item": s.spawn("item", x, 60.0, z, 0.0, "item=" + r.choice(["stone*3", "egg"]))
        else: s.spawn(kind, x, 60.0, z, 0.0, *(["goals=none"] if kind in ("pig", "creeper", "cow", "chicken", "zombie") else []))
    if r.random() < 0.3:
        s.n += 1
        s.say("cushion 1.5 60.0 1.5")
    if r.random() < 0.3: s.player(r.uniform(-4, 4), 60.0, r.uniform(-4, 4), 0.0, *(["creative"] if r.random() < 0.5 else []))
    for _ in range(r.choice([1, 1, 2])):
        s.n += 1
        s.say("zap %r %r %r%s" % (r.choice([0.5, r.uniform(-1, 1)]), r.choice([60.0, 60.0, 60.0, 61.0]), r.choice([0.5, r.uniform(-1, 1)]), " visual" if r.random() < 0.2 else ""))
    s.say("tick %d" % r.choice([12, 25, 40]))


def crystals(s, k):
    """End crystals struck, and ominous item spawners giving their item."""
    r = s.r
    tell(s)
    s.fill((-4, 58, -4), (4, 59, 4), "stone")
    if k % 2:
        s.n += 1
        s.say("ominous %r %r %r %s" % (r.uniform(-1, 1), r.uniform(60, 63), r.uniform(-1, 1), r.choice(["stone*3", "diamond", "iron_sword", "air"])))
        s.say("skip %d" % r.randint(20, 58))
        s.say("tick 5")
        s.say("skip 60")
        s.say("tick 2")
        return
    if r.random() < 0.3: s.fill((0, 60, 0), (0, 60, 0), r.choice(["fire", "water", "cobweb", "cactus"]))
    c = s.spawn("end_crystal", 0.5, 60.0, 0.5, 0.0)
    if r.random() < 0.4: s.say(f"load {c} {{beam_target:[I;{r.randint(-9, 9)},70,3],ShowBottom:0b}}")
    s.say("tick 2")
    p, z = people(s)
    d = s.spawn("arrow", 2.0, 63.0, 2.0, 0.0, "nogravity")
    for _ in range(r.randint(1, 2)):
        if r.random() < 0.15: s.say(f"struck {c}")
        elif r.random() < 0.2: s.say(f"strike {c} arrow 1.0 {p} {d}")
        else: strike(s, c, p, z)
        s.say("tick 1")


def num(r): return "%rf" % r.choice([0.0, 1.0, -1.0, 0.5, 2.0, r.uniform(-3, 3), r.uniform(-1, 1), r.uniform(-1, 1)])


def matrix(r):
    kind = r.random()
    if kind < 0.2: rows = [[r.choice([0.0, 1.0, -1.0, 2.0]) if i == j or r.random() < 0.2 else 0.0 for j in range(4)] for i in range(4)]
    elif kind < 0.6:
        a, b, c = (r.uniform(-math.pi, math.pi) for _ in range(3))
        x, y, z = (r.choice([1.0, 2.0, r.uniform(-2, 2), 0.0 if r.random() < 0.2 else 1.0]) for _ in range(3))
        ca, sa, cb, sb, cc, sc = math.cos(a), math.sin(a), math.cos(b), math.sin(b), math.cos(c), math.sin(c)
        m = [[cb * cc, -cb * sc, sb], [sa * sb * cc + ca * sc, ca * cc - sa * sb * sc, -sa * cb], [sa * sc - ca * sb * cc, ca * sb * sc + sa * cc, ca * cb]]
        rows = [[m[i][0] * x, m[i][1] * y, m[i][2] * z, r.uniform(-2, 2)] for i in range(3)] + [[0.0] * 4]
    else: rows = [[r.uniform(-2, 2) for _ in range(4)] for _ in range(4)]
    rows[3][3] = r.choice([1.0, 1.0, 1.0, 2.0, -0.5])
    return "[" + ",".join("%rf" % v for row in rows for v in row) + "]"


def turn(r):
    k = r.random()
    if k < 0.45: return "[%s,%s,%s,%s]" % (num(r), num(r), num(r), "%rf" % r.uniform(0.1, 1.0))
    if k < 0.55: return "[0f,0f,0f,1f]"
    if k < 0.9: return "{angle:%s,axis:[%s,%s,%s]}" % (r.choice(["%rf" % r.uniform(-10, 10), "3", "-1.5707964f"]), num(r), num(r), num(r))
    return r.choice(["[1f,2f]", "[1f,0f,0f,1f,5f]", '"x"', "{angle:1f}", "{angle:1f,axis:[1f,0f,0f,3f]}"])


def shows(s, k):
    """What displays, interactions, crystals, item spawners and rockets keep in NBT."""
    r = s.r
    s.fill((-2, 58, -2), (2, 59, 2), "stone")
    kind = ["block_display", "item_display", "text_display", "interaction", "end_crystal", "ominous_item_spawner", "marker", "firework_rocket", "block_display", "item_display", "text_display"][k % 11]
    v = s.spawn(kind, 0.5, 60.0, 0.5, 0.0)
    def odd(*good): return r.choice([*good, *good, *good, '"text"', "[1,2]", "{a:1}", "-7b", "3.75f"])
    f = []
    def maybe(name, *good):
        if r.random() < 0.6: f.append(f"{name}:{odd(*good)}")
    if r.random() < 0.9:
        if r.random() < 0.5: f.append("transformation:" + matrix(r))
        else:
            parts = [f"translation:[{num(r)},{num(r)},{num(r)}]", "left_rotation:" + turn(r), r.choice([f"scale:[{num(r)},{num(r)},{num(r)}]", "scale:[1f,1f]", "scale:[1f,2f,3f,4f]"]), "right_rotation:" + turn(r)]
            if r.random() < 0.1: parts.pop(r.randrange(4))
            f.append("transformation:{" + ",".join(parts) + "}")
    maybe("interpolation_duration", "5", "0")
    maybe("start_interpolation", "3", "-1")
    maybe("teleport_duration", "10", "99", "-4")
    maybe("billboard", '"center"', '"vertical"', '"fixed"', '"horizontal"')
    for n in ("view_range", "shadow_radius", "shadow_strength", "width", "height"): maybe(n, "0.5f", "2.0f", "3")
    maybe("glow_color_override", "255", "-1")
    maybe("brightness", "{block:7,sky:15}", "{sky:3,block:0}", "{block:16,sky:1}", "{sky:3}")
    maybe("block_state", '"minecraft:stone"', '{id:"minecraft:oak_log",properties:{axis:"x"}}', '{id:"minecraft:nothing"}')
    maybe("item", '{id:"minecraft:stone",count:5}', '{id:"dirt"}', '{id:"minecraft:nope"}')
    maybe("item_display", '"gui"', '"head"', '"on_shelf"', '"none"')
    maybe("text", '"Hello"', '{text:"Hi",color:"red"}', '{translate:"a.b",with:["x"]}', '["a",{text:"b",bold:1b}]')
    maybe("line_width", "50", "200")
    maybe("text_opacity", "100b", "-1b", "300")
    maybe("background", "0", "1073741824")
    for n in ("shadow", "see_through", "default_background", "response", "ShowBottom", "ShotAtAngle"): maybe(n, "1b", "0b")
    maybe("alignment", '"left"', '"right"', '"center"')
    maybe("attack", "{player:[I;1,2,3,-4],timestamp:77L}", "{player:[I;1,2,3,4]}", "{timestamp:5}")
    maybe("interaction", "{player:[I;1,2,3,-4],timestamp:77L}")
    maybe("beam_target", "[I;1,2,3]", "[I;1,2]", "[1,2,3]")
    maybe("spawn_item_after_ticks", "80L", "5")
    maybe("Life", "3", "0")
    maybe("LifeTime", "30", "12b")
    maybe("FireworksItem", '{id:"minecraft:firework_rocket",count:2}', '{id:"minecraft:stone"}', '{id:"minecraft:nope"}')
    s.say("load %d {%s}" % (v, ",".join(f)))
    s.say("show")
    s.say(f"save {v}")


GROUPS = {"boats": (boats, 500), "carts": (carts, 600), "new_carts": (new_carts, 600), "loose_carts": (loose_carts, 400), "hits": (hits, 400), "hoppers": (hoppers, 300), "getting_off": (getting_off, 500), "saved": (saved, 480),
          "frames": (frames, 600), "paintings": (paintings, 500), "cushions": (cushions, 500), "knots": (knots, 200), "stands": (stands, 600), "mannequins": (mannequins, 400), "decor_saved": (decor_saved, 720),
          "bolts": (bolts, 500), "crystals": (crystals, 300), "shows": (shows, 1100)}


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
