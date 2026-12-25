"""Footsteps, the protected spawn point, half beds, things on the cursor on the way to another level, /locate in every level, and a world
made with a big data pack (its zip in DIR/packs). For scenes.py (`t` is that module)."""
import json, os, re, shutil, time
import explore, f3read, hands, journeys, realms, seldom

t = None
NETHER, END = "execute in minecraft:the_nether run", "execute in minecraft:the_end run"


def lit(seconds=1.5):
    """Whether the sculk sensor at 10 151 14 answers in that time."""
    end = time.time() + seconds
    while time.time() < end:
        if t.ask("block 10 151 14 sculk_sensor[sculk_sensor_phase=active]"):
            return True
    return False


def footsteps():
    """Others' steps are heard, one's own are not sent back; they sound like the ground; sculk hears who walks, not who sneaks."""
    seldom.begin()
    t.tp(10.5, 151, 2.5, 0, 10)
    t.with_second()
    t.con("fill 5 149 5 16 149 16 stone", 0.1)  # else the sand falls, and they with it
    for block, name in (("stone", "block.stone.step"), ("sand", "block.sand.step"), ("oak_planks", "block.wood.step")):
        t.con(f"fill 5 150 5 16 150 16 {block}", 0.1)
        t.con("tp Second 13.5 151 10.5", 0.3)
        mark = t.poll()
        t.bot("circle 10.5 151 10.5")
        time.sleep(3)
        n = len([f for f in t.since(mark, "sound") if name in str(f["name"])])
        t.check(f"steps on {block} are heard", 4 <= n <= 20, (n, sorted({f["name"] for f in t.since(mark, "sound")})[:5]))  # 14 blocks walked: about one each 1.7 blocks
        t.bot("stand")
        time.sleep(0.5)
        mark = t.poll()
        time.sleep(1)
        t.check(f"nobody walks on {block}: no steps", not [f for f in t.since(mark, "sound") if ".step" in str(f["name"])], t.since(mark, "sound")[:2])
    t.con("fill 5 151 5 16 151 16 white_carpet", 0.1)
    t.con("tp Second 13.5 151.0625 10.5", 0.3)
    mark = t.poll()
    t.bot("circle 10.5 151.0625 10.5")
    time.sleep(2)
    t.check("steps on a carpet sound like wool", [f for f in t.since(mark, "sound") if "block.wool.step" in str(f["name"])], sorted({f["name"] for f in t.since(mark, "sound")})[:5])
    t.bot("quit")
    t.second = None
    t.con("fill 5 151 5 16 151 16 air", 0.1)
    t.con("fill 5 150 5 16 150 16 stone", 0.1)
    t.con("kill @e[type=item]", 0.1)
    t.tp(10.5, 151, 5.5, 0, 0)
    mark = t.poll()
    t.play("down w; wait 1; up w; wait 0.3")
    t.check("one's own steps are not sent back", not [f for f in t.since(mark, "sound") if ".step" in str(f["name"])], [f["name"] for f in t.since(mark, "sound")][:3])
    t.con("setblock 10 151 14 sculk_sensor", 0.1)
    t.tp(7.5, 151, 7.5, 0, 0, settle=3)
    t.check("the sensor is quiet at first", lit(0.5) is False)
    t.play("down shift; wait 0.4; down w; wait 1.5; up w")
    t.check("sculk: who sneaks is not heard", lit(1) is False, "it lit up")
    t.play("up shift; wait 0.3")
    t.tp(7.5, 151, 6.5, 0, 0, settle=3)
    t.play("down w; wait 0.8; up w")
    t.check("sculk: who walks is heard", lit())
    t.play("shot ea-sensor")
    seldom.end()


def trodden():
    """Farmland and turtle eggs near the spawn point: spared by who is no operator while there are operators, trodden by an operator."""
    seldom.begin()
    t.con("setworldspawn 10 151 10", 0.1)
    t.with_second()  # an operator besides, else nothing is protected
    t.con("tp Second 1.5 151 1.5", 0.1)

    def fall(x, z):
        mark = t.poll()
        t.con(f"tp {t.N} {x} 153.6 {z} 0 60", 0.05)
        t.wait(mark, "put", 3)
        time.sleep(1.1)

    def field():
        t.con("fill 5 150 10 7 150 12 farmland[moisture=7]", 0.05)
        t.con("fill 13 150 10 15 150 12 stone", 0.05)
        t.con("setblock 14 151 11 turtle_egg[eggs=4]", 0.05)

    field()
    t.con(f"deop {t.N}", 0.3)
    spared = eggs = True
    for _ in range(3):
        fall(6.5, 11.5)
        spared = spared and t.ask("block 6 150 11 farmland")
    for _ in range(9):
        fall(14.5, 11.5)
        eggs = eggs and t.ask("block 14 151 11 turtle_egg[eggs=4]")
    t.check("protected: farmland is spared by who falls on it", spared)
    t.check("protected: turtle eggs too", eggs, "one broke in 9 falls")
    t.play("shot eb-protected")
    t.con(f"op {t.N}", 0.3)
    field()
    fall(6.5, 11.5)
    t.check("an operator treads farmland down", t.ask("block 6 150 11 dirt"))
    broken = 0
    for broken in range(1, 19):
        fall(14.5, 11.5)
        if not t.ask("block 14 151 11 turtle_egg[eggs=4]"):
            break
    else:
        broken = 0
    t.check("an operator breaks a turtle egg", broken, "none broke in 18 falls")
    t.play("shot ec-trodden")
    t.bot("quit")
    t.second = None
    seldom.end()


def half_bed():
    """Nobody lies down in half a bed; who sleeps wakes when the head of the bed goes."""
    seldom.begin()
    t.con("gamerule players_sleeping_percentage 100", 0.05)
    t.con("time set 14000", 0.6)
    down = lambda mark: t.wait(mark, "pose", 1, pose=t.SLEEPING)
    for name, foot, head, z in (("only the foot", "red_bed[part=foot,facing=south]", "air", 12), ("only the head", "air", "red_bed[part=head,facing=south]", 13)):
        t.con(f"setblock 5 151 12 {foot} strict", 0.05)
        t.con(f"setblock 5 151 13 {head} strict", 0.05)
        hands.face(5.5, 151.4, z + 0.5, at=(5.5, 10.6))
        t.told(f"{name}: it stands", f"block 5 151 {z} red_bed")
        mark = t.poll()
        t.play("click right; wait 0.8")
        t.check(f"{name}: nobody lies down in it", not t.since(mark, "pose", pose=t.SLEEPING), "the player sleeps")
        t.play(f"shot ed-{name.split()[-1]}")
    t.con("setblock 5 151 13 air strict", 0.05)
    realms.make_bed(5)
    t.tp(5.5, 151, 10.5, 0, 38)
    mark = t.poll()
    t.play("click right; wait 0.4")
    t.need("a whole bed: the player sleeps", down(mark))
    mark = t.poll()
    t.con("setblock 5 151 13 air", 0.1)
    t.check("the head goes: they wake", t.wait(mark, "pose", 2, lambda f: f["pose"] != t.SLEEPING), "still asleep")
    mark = t.poll()
    t.play("wait 0.5; down s; wait 0.6; up s; shot ee-woken")
    t.check("and can walk", len({(f["x"], f["z"]) for f in t.since(mark, "at")}) > 2)
    t.con("time set noon", 0.05)
    seldom.end()


def on_cursor():
    """A stack on the cursor when a command brings the player to another level: nothing is lost, nothing doubled."""
    seldom.begin()
    for line in ("forceload add 8 8", "fill 4 100 4 12 100 12 stone", "fill 4 101 4 12 104 12 air"):
        t.con(f"{NETHER} {line}", 1)
    t.give("diamond", 7)
    t.give("apple", 5)
    for name, where in (("Nether", f"{NETHER} tp {t.N} 8.5 101 8.5"), ("End", f"{END} tp {t.N} 100.5 49 0.5"), ("overworld", f"execute in minecraft:overworld run tp {t.N} 10.5 151 10.5")):
        at = 496 + 35.8 * t.slot("diamond")
        t.play(f"tap e; wait 0.5; at {at:.0f} 493; click; wait 0.4")
        held = t.con(f"execute if items entity {t.N} player.cursor diamond", 0.1)
        t.check(f"{name}: the stack is on the cursor", "passed" in held.lower(), held[-80:])
        mark = t.poll()
        t.con(where, 3)
        t.need(f"{name}: the client goes there", t.since(mark, "respawn"))
        t.play(f"shot ef-{name.lower()}")
        t.check(f"{name}: the server counts 7", t.server_has("diamond") == 7, t.server_has("diamond"))
        t.play("tap e; wait 0.5; shot eg-{0}; tap esc; wait 0.6".format(name.lower()))
        t.check(f"{name}: 7 are in the slots for the client, the apples too", (t.have("diamond"), t.have("apple")) == (7, 5), t.inventory())
        t.check(f"{name}: and for the server, none on the ground", t.server_has("diamond") == 7 and not t.ask("entity @e[type=item,distance=..20]", f"at {t.N}"), t.server_has("diamond"))
    t.con(f"{NETHER} forceload remove all", 0.05)
    t.con(f"clear {t.N}", 0.05)
    seldom.end()


def place(said):
    m = re.search(r"at \[(-?\d+), \S+, (-?\d+)\]", said)
    return m and (int(m[1]), int(m[2]))


def locate():
    """/locate structure in each level, checked by going there; what is of another level is not found."""
    seldom.begin("spectator")
    for level, thing, y in (("overworld", "mineshaft", 100), ("overworld", "monument", 90), ("overworld", "trial_chambers", 100), ("the_nether", "fortress", 90), ("the_nether", "bastion_remnant", 90), ("the_end", "end_city", 100)):
        run = f"execute in minecraft:{level}"
        said = t.con(f"{run} positioned 0 80 0 run locate structure {'#' if thing == 'mineshaft' else ''}{thing}", 6)
        at = place(said)
        if not t.check(f"{thing} is found", at, said[-140:]):
            continue
        t.con(f"{run} run tp {t.N} {at[0]} {y} {at[1]} 0 60", 6)
        names = "#minecraft:mineshaft" if thing == "mineshaft" else f"minecraft:{thing}"
        inside = json.dumps({"type": "minecraft:location_check", "predicate": {"structures": names}})
        hit = any(t.ask(f"predicate {inside}", f"in minecraft:{level} positioned {at[0] + dx} {h} {at[1] + dz}") for h in range(-60 if level == "overworld" else 20, 120, 12) for dx, dz in ((0, 0), (8, 8)))
        t.check(f"{thing}: it stands at that place", hit, at)
        t.play(f"shot eh-{thing}")
    for level, thing in (("the_nether", "ancient_city"), ("the_end", "fortress"), ("overworld", "end_city")):
        said = t.con(f"execute in minecraft:{level} run locate structure {thing}", 3)
        t.check(f"{thing} is not found in {level}", "ould not" in said and not place(said), said[-140:])
    journeys.back()


def terralith():
    """A world made with a big pack: the client joins it, its biomes and structures are there, and a restart keeps them."""
    pack = f"{t.D}/packs/terralith.zip"
    if not os.path.exists(pack):
        raise t.Missing(f"{pack} is not there")
    t.con("stop", 1)
    for _ in range(80):
        if "server runs as" not in t.rc("status"):
            break
        time.sleep(0.5)
    t.rc("stop", "client")
    t.rc("fresh")
    os.makedirs(f"{t.RUN}/world/datapacks")
    shutil.copy(pack, f"{t.RUN}/world/datapacks/")
    began = time.time()
    print(t.rc("server").strip(), f"after {time.time() - began:.1f} s")
    t.join()
    t.check("the pack is on", "terralith" in t.con("datapack list enabled", 0.5))
    t.con(f"gamemode spectator {t.N}", 0.1)
    t.con("time set noon", 0.1)
    for biome in ("terralith:yellowstone", "terralith:volcanic_peaks", "terralith:moonlight_grove", "terralith:siberian_grove"):
        before, began = len(t.log()), time.time()
        x, _, z = (t.last("at")[c] for c in "xyz")  # not `execute at`: that keeps silent about failures
        t.con(f"execute positioned {x:.0f} 100 {z:.0f} run locate biome {biome}", 0.2)
        while not re.search("nearest|ould not", said := t.log()[before:]) and time.time() < began + 60:
            time.sleep(0.2)
        print(f"/locate biome {biome}: {time.time() - began:.1f} s")
        m = re.search(r"at \[(-?\d+), (-?\d+), (-?\d+)\]", said)
        if not t.check(f"{biome} is found", m, said[-140:]):
            continue
        x, y, z = m.groups()
        t.con(f"tp {t.N} {x} 160 {z} 0 35", 9)
        near = [f"biome {int(x) + a} {y} {int(z) + b} {biome}" for a in (0, 4, -4) for b in (0, 4, -4)]  # its very edge may belong to the next one
        t.check(f"{biome}: it is that biome there", any(t.ask(c) for c in near), (x, y, z))
        t.play(f"shot ei-{biome.split(':')[1]}")
    t.con(f"gamemode survival {t.N}", 0.1)
    t.bounce()
    t.check("after a restart the pack is still on", "terralith" in t.con("datapack list enabled", 0.5))
    t.play("shot ej-restarted")
    t.check("no fault in the server's log", not re.search(r"panick|trap:|cannot be made", t.log()), "see run/server.log")


AIR = "0 19478 19479"  # air, void_air, cave_air


def lit_right(name, least=100):
    """All light of the chunks the client has just been sent is possible: no stray daylight, no missing light, at chunk borders neither."""
    mark = t.poll()
    t.rc("ask", f"audit {AIR}")
    f = t.wait(mark, "audit", 60) or {}
    print("light", name, {k: v for k, v in f.items() if k not in ("t", "k", "some")})
    if t.check(f"{name}: enough chunks to judge", f.get("chunks", 0) >= least, f):
        t.check(f"{name}: all light is right", f["stray"] == f["dark"] == 0, (f["stray"], f["dark"], f["some"]))


def caves():
    """Light under ground and at chunk borders in new land, after shafts were dug and closed there, after leaving it and after a restart."""
    seldom.begin("spectator")
    t.con("effect clear @a", 0.05)
    spots = ((-529, 100, 73), (1500, 100, -900), (-3000, 100, 2600))
    for k, (x, y, z) in enumerate(spots):
        t.tp(x, y, z, 0, 40, settle=9)
        lit_right(f"new land {k + 1}")
        t.play(f"shot ek-land-{k + 1}")
        cx, cz = x >> 4 << 4, z >> 4 << 4
        for a, b in ((0, 0), (15, 0), (16, 31), (-1, 16), (32, 8), (8, -16)):  # at borders and corners of chunks
            t.con(f"fill {cx + a} -40 {cz + b} {cx + a} 120 {cz + b} air", 0.05)
        time.sleep(1)
        for a, b in ((0, 0), (15, 0), (16, 31)):  # half of them closed again
            t.con(f"fill {cx + a} 62 {cz + b} {cx + a} 120 {cz + b} stone", 0.05)
        t.con(f"setblock {cx + 15} 20 {cz} glowstone", 0.05)
        t.con(f"setblock {cx + 32} 10 {cz + 8} torch", 0.05)
        t.con(f"setblock {cx + 32} 10 {cz + 8} air", 0.5)
    mark = t.poll()
    t.rc("ask", f"audit {AIR} spoil")
    f = t.wait(mark, "audit", 60) or {}
    t.check("light: two cells made wrong are noticed", f.get("stray") and f.get("dark"), f)
    for k, (x, y, z) in enumerate(spots[:2]):
        t.tp(x, y, z, 0, 40, settle=8)
        lit_right(f"shafts {k + 1}")
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.bounce()
    for k, (x, y, z) in enumerate(spots):
        t.tp(x, y, z, 0, 40, settle=8)
        lit_right(f"after a restart {k + 1}")
        t.tp(x, -20, z, 0, 0, settle=1)
        t.play(f"shot el-under-{k + 1}")
    journeys.back()


def hollow():
    """A roofed hollow in the air, whole sections of nothing: a block is set at the edge of what is loaded, the chunk beside it comes back
    from the disk only then, and must still be dark."""
    seldom.begin("spectator")
    cx, cz = 250, 250  # the chunk that stays loaded; the hollow is over the six to the east of it
    x0, x1, z0, z1, low, high = cx * 16 + 8, (cx + 7) * 16 + 8, (cz - 1) * 16 - 3, (cz + 2) * 16 + 2, 159, 224
    t.tp((x0 + x1) // 2, 190, cz * 16 + 8, 0, 0, settle=9)
    for a in range(x0, x1 + 1, 16):  # in parts, a command fills no more than 32768 blocks
        b = min(a + 15, x1)
        for box in (f"{a} {low} {z0} {b} {low} {z1}", f"{a} {high} {z0} {b} {high} {z1}", f"{a} {low} {z0} {b} {high} {z0}", f"{a} {low} {z1} {b} {high} {z1}"):
            t.con(f"fill {box} stone", 0.05)
    for x in (x0, x1):
        t.con(f"fill {x} {low} {z0} {x} {high} {z1} stone", 0.05)
    time.sleep(3)
    lit_right("hollow: before, as changed here")
    middle = [(c * 16 + 8, y, cz * 16 + 8) for c in range(cx + 1, cx + 7) for y in (168, 184, 200)]
    told = lambda: {(x >> 4) - cx: [t.sent(x, y, z).get("sky") for (a, y, z) in middle if a == x] for x in sorted({m[0] for m in middle})}
    t.tp(100, 200, 100, 0, 0, settle=1)
    t.con(f"forceload add {cx * 16 + 8} {cz * 16 + 8}", 1)
    loaded = lambda c: t.ask(f"loaded {c * 16 + 8} 184 {cz * 16 + 8}")
    for _ in range(45):
        time.sleep(1)
        if not loaded(cx + 6):
            break
    last = [c for c in range(cx, cx + 7) if loaded(c)]
    t.need("hollow: a part of it is loaded, the rest is not", last and max(last) < cx + 6, last)
    edge = max(last)
    t.con(f"setblock {edge * 16 + 15} 184 {cz * 16 + 8} stone", 2)  # one only: more of them could set right what the first did
    t.tp((edge + 1) * 16 + 8, 190, cz * 16 + 8, 90, 0, settle=8)
    sky = told()
    t.check("hollow: all of it is dark", all(v == [0, 0, 0] for v in sky.values()), sky)
    lit_right("hollow: after its neighbour came back")
    t.play("shot em-hollow")
    t.tp(100, 200, 100, 0, 0, settle=1)
    t.con("forceload remove all", 0.5)
    t.bounce()
    t.tp((edge + 1) * 16 + 8, 190, cz * 16 + 8, 90, 0, settle=8)
    sky = told()
    t.check("hollow: after a restart all of it is dark", all(v == [0, 0, 0] for v in sky.values()), sky)
    lit_right("hollow: after a restart")
    journeys.back()
