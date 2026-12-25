"""Footsteps, the protected spawn point, half beds, things on the cursor on the way to another level, /locate in every level, and a world
made with a big data pack (its zip in DIR/packs). For scenes.py (`t` is that module)."""
import json, os, random, re, shutil, time
import explore, f3read, hands, journeys, realms, seldom, wild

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


def anew(prepare, *settings):
    """Stops everything and starts the server on a new world; `prepare` puts something in it before."""
    t.con("stop", 1)
    for _ in range(80):
        if "server runs as" not in t.rc("status"):
            break
        time.sleep(0.5)
    t.rc("stop", "client")
    t.rc("fresh")
    prepare()
    began = time.time()
    print(t.rc("server", *settings).strip(), f"after {time.time() - began:.1f} s")


def terralith():
    """A world made with a big pack: the client joins it, its biomes and structures are there, and a restart keeps them."""
    pack = f"{t.D}/packs/terralith.zip"
    if not os.path.exists(pack):
        raise t.Missing(f"{pack} is not there")
    anew(lambda: (os.makedirs(f"{t.RUN}/world/datapacks"), shutil.copy(pack, f"{t.RUN}/world/datapacks/")))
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
        t.check(f"/locate {biome}: the game goes on meanwhile", "keep up" not in t.log()[before:], [x for x in t.log()[before:].splitlines() if "keep up" in x])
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


def lit_right(name, least=100, limit=60):
    """All light of the chunks the client has just been sent is possible: no stray daylight, no missing light, at chunk borders neither."""
    mark = t.poll()
    t.rc("ask", f"audit {AIR}")
    f = t.wait(mark, "audit", limit) or {}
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


ROCK = '{"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":127}],"biome":"minecraft:plains"}'


def hollow():
    """A closed hollow in the rock that was never lit: one block is set at the edge of what is loaded, the chunk beside it comes back from the
    disk only then, and must still be dark. The dark is not saved, and the ground ends with a section, so the lowest saved light is bright."""
    anew(lambda: None, "level-type=minecraft:flat", "generate-structures=false", f"generator-settings={ROCK}")
    t.join()
    for line in ("gamerule spawn_mobs false", "time set noon", f"gamemode spectator {t.N}"):
        t.con(line, 0.2)
    cx, z = 60, 968
    x0, x1 = (cx + 1) * 16 + 8, (cx + 7) * 16 + 7
    t.tp((x0 + x1) // 2, 100, z, settle=9)
    t.told("hollow: the ground is as asked for", f"block {x0} 63 {z} stone")
    for x in range(x0, x1 + 1, 16):
        t.con(f"fill {x} -48 960 {x + 15} 31 975 air", 0.1)
    time.sleep(1)
    t.told("hollow: it is there", f"block {x1} 0 {z} air")
    t.con(f"forceload add {cx * 16 + 8} {z}", 0.5)
    t.tp(-1000, 100, z, settle=1)
    loaded = lambda c: t.ask(f"loaded {c * 16 + 8} 0 {z}")
    for _ in range(45):
        time.sleep(1)
        if not loaded(cx + 6):
            break
    edge = cx
    while edge < cx + 7 and loaded(edge + 1):
        edge += 1
    t.need("hollow: a part of it is loaded, the rest is not", cx < edge < cx + 6, edge - cx)
    time.sleep(1)
    t.con(f"setblock {edge * 16 + 15} -8 {z} stone", 1)  # one only: more of them could set right what the first did

    def dark(name):
        t.tp((edge + 1) * 16 + 8, -8, z, 90, 0, settle=8)
        cells = {(x, y): t.sent(x, y, z) for x in range((cx + 2) * 16 + 8, x1, 16) for y in (-40, -24, -8, 8, 24)}
        bad = {k: (v.get("sky"), v.get("block")) for k, v in cells.items() if (v.get("sky"), v.get("block")) != (0, 0)}
        t.check(f"{name}: all of it is dark", not bad, bad)
        lit_right(name)
        t.play("shot em-" + name.replace(" ", "-").replace(":", ""))
    dark("hollow: after its neighbour came back")
    t.tp(-1000, 100, z, settle=1)
    t.con("forceload remove all", 0.5)
    t.bounce()
    dark("hollow: after a restart")


MONSTERS = "zombie skeleton creeper spider witch enderman zombie_villager husk stray drowned bogged parched cave_spider silverfish phantom".split()  # no slimes: those come in flat worlds by day too


def flat_noon():
    """A flat world at noon: no monster appears where a player arrives. At midnight they do."""
    anew(lambda: None, "level-type=minecraft:flat", "generate-structures=false")
    for line in ("time set noon", "gamerule advance_time false", "weather clear", "difficulty normal"):
        t.con(line, 0.2)
    mark = t.poll()
    t.join()
    came = lambda: sorted((f["name"], round(f["x"]), round(f["y"]), round(f["z"])) if "x" in f else (f["name"],) for f in t.since(mark, "add") if f["name"] in MONSTERS)
    names = " ".join(MONSTERS)
    known = lambda: [n for n in MONSTERS if t.ask(f"entity @e[type={n}]")]
    t.con("effect give @a resistance 600 4", 0.05)
    time.sleep(10)
    t.check("noon: none where they join", not came() and not known(), (came()[:6], known()))
    t.play("shot en-flat")
    for k, (x, z) in enumerate(((1000, 0), (0, 1500), (-2000, -700), (3000, 3000))):
        mark = t.poll()
        t.con(f"tp {t.N} {x} -60 {z}", 12)
        t.check(f"noon: none at new place {k + 1}", not came() and not known(), (came()[:6], known()))
    mark = t.poll()
    t.con("time set midnight", 25)
    t.check("midnight: monsters come", came() or known(), f"none of {names} in 25 s")
    t.play("shot eo-flat-midnight")


def leather():
    """Leather boots carry the player over powder snow, and any piece of leather keeps the frost off; without they sink in and freeze."""
    seldom.begin()
    t.con("fill 6 151 6 14 153 14 powder_snow", 0.1)
    frost = lambda: int(re.sub(r"\D", "", t.con(f"data get entity {t.N} TicksFrozen", 0.15).partition("entity data:")[2]) or 0)
    wear = lambda slot, item: t.con(f"item replace entity {t.N} armor.{slot} with {item}", 0.2)

    def over(name):
        """Walks over the snow for a second: the heights the client was at, and how often the server put it back."""
        t.tp(10.5, 154.05, 7.5, 0, 0, settle=0.7)
        mark = t.poll()
        t.play("down w; wait 1; up w; wait 0.5; shot ep-" + name)
        return [f["y"] for f in t.since(mark, "at")], len(t.since(mark, "put")), t.last("at")["y"]
    ys, back, y = over("bare")
    t.check("barefoot: the player sinks in", y < 153.5, y)
    wear("feet", "leather_boots")
    said = len(t.log())
    ys, back, y = over("boots")
    time.sleep(5)  # long enough to be thrown out for floating
    t.check("leather boots: they walk on top", ys and min(ys) > 153.9, (min(ys, default=None), y))
    t.check("leather boots: the server doesn't put them back", back == 0, back)
    t.check("leather boots: the server knows that they stand on something", "standing on air" not in t.log()[said:], [x for x in t.log()[said:].splitlines() if "standing on air" in x][:1])
    t.told("leather boots: the server has them on top too", f"entity @a[name={t.N},x=0,dx=20,y=153.9,dy=3,z=0,dz=20]")
    wear("feet", "air")
    for slot, item in (("head", "leather_helmet"), ("chest", "leather_chestplate"), ("legs", "leather_leggings")):
        wear(slot, item)
        t.tp(10.5, 151, 10.5, 0, 0, settle=4)
        t.check(f"{item}: no frost after 4 seconds in the snow", frost() == 0, frost())
        wear(slot, "air")
    t.con("effect clear @a", 0.05)
    tick = lambda: int(re.search(r"(\d+)\D*$", t.con("time query gametime", 0.15).strip())[1])
    t.tp(2.5, 151, 2.5, 0, 0, settle=5)
    t.check("out of the snow: the frost goes", frost() == 0, frost())
    t.tp(10.5, 151, 10.5, 0, 0, settle=0.5)
    a, begin = frost(), tick()
    time.sleep(3)
    b, end = frost(), tick()
    t.check("without leather: the frost grows by one a tick", abs((b - a) - (end - begin)) <= 6 and b > a, (b - a, end - begin))
    before = hands.health()
    time.sleep(9)
    t.check("without leather: and hurts at last", hands.health() < before and frost() >= 140, (before, hands.health(), frost()))
    t.play("shot eq-frozen")
    seldom.end()


def mourned():
    """A tame wolf dies: its owner is told, beside it, and also while they are in the Nether."""
    seldom.begin()
    owner = explore.uuid_of_player()
    t.con("forceload add 10 10", 0.3)
    for name, how, where in (("Rex", "damage @e[type=wolf,limit=1] 100 minecraft:cactus", None), ("Bello", "damage @e[type=wolf,limit=1] 100 minecraft:cactus", f"{NETHER} tp {t.N} 8.5 101 8.5"), ("Fido", "kill @e[type=wolf]", f"{NETHER} tp {t.N} 8.5 101 8.5")):
        t.tp(10.5, 151, 5.5, 0, 10)
        t.con(f"summon wolf 10.5 151 10.5 {{Owner:[I; {owner}],Sitting:1b,PersistenceRequired:1b,CustomName:'{name}'}}", 0.4)
        if where:
            for line in ("forceload add 8 8", "fill 6 100 6 10 100 10 stone", "fill 6 101 6 10 103 10 air"):
                t.con(f"{NETHER} {line}", 1)
            t.con(where, 4)
            t.told(f"{name}: the owner is in the Nether", f"entity @a[name={t.N},distance=..50]", "in minecraft:the_nether positioned 8 101 8")
        t.told(f"{name}: the wolf is alive", "entity @e[type=wolf,distance=..9]", "in minecraft:overworld positioned 10 151 10")
        mark = t.poll()
        said = t.con(f"execute in minecraft:overworld positioned 10 151 10 run {how}", 1)
        told = [x for x in realms.chats(mark) if name in str(x) and "death" in str(x) or name in str(x) and "died" in str(x) or name in str(x) and "pricked" in str(x)]
        t.check(f"{name}: its owner is told of its death", len(told) == 1, (realms.chats(mark)[-4:], said.strip()[-120:]))
        t.play(f"shot er-{name.lower()}")
        t.con(f"execute in minecraft:overworld run tp {t.N} 10.5 151 5.5", 3)
    t.con(f"{NETHER} forceload remove all", 0.1)
    t.con("forceload remove all", 0.1)
    seldom.end()


def old_world():
    """Worlds of older versions, in DIR/old: a real client joins, sees the village and its people, plays, and finds it again after a restart."""
    olds = sorted(os.listdir(f"{t.D}/old")) if os.path.isdir(f"{t.D}/old") else []
    if not olds:
        raise t.Missing(f"{t.D}/old holds no worlds")
    for name in olds:
        anew(lambda: shutil.copytree(f"{t.D}/old/{name}", f"{t.RUN}/world"), "view-distance=6")
        t.join()
        for line in (f"gamemode creative {t.N}", "time set noon", "gamerule spawn_mobs false"):
            t.con(line, 0.2)
        people = [f"entity @e[type=villager,tag=v{i}]" for i in range(3)]
        goods = {}
        for when in ("", " again"):
            t.tp(12, 72, -6, 0, 30, settle=5)
            t.check(f"{name}{when}: the piston's gold block is there", t.ask("block 2 66 7 gold_block"))
            t.check(f"{name}{when}: three villagers live", all(t.ask(p) for p in people), [t.ask(p) for p in people])
            t.check(f"{name}{when}: and the client sees them", len(wild.mobs(["villager"])) >= 3, len(wild.mobs(["villager"])))
            trades = [t.con(f"data get entity @e[type=villager,tag=v{i},limit=1] Offers", 0.15).partition("entity data:")[2].strip() for i in range(3)]
            trades = [re.sub(r"(, )?(uses|demand): -?\d+", "", x) for x in trades]  # who works at noon fills up again
            t.check(f"{name}{when}: with trades" + (", the same" if goods else ""), all("bread" in x for x in trades) and goods.get("trades", trades) == trades, [x[:90] for x in trades])
            goods["trades"] = trades
            lit_right(f"{name}{when}", 20)
            t.play(f"shot es-{name}{when.strip()}")
            if not when:
                t.con("setblock 12 80 -4 chest", 0.1)
                t.con("item replace block 12 80 -4 container.3 with emerald 9", 0.1)
                t.give("diamond", 5)
                t.bounce()
        t.told(f"{name}: the chest set there is kept", "items block 12 80 -4 container.3 emerald[count=9]")
        t.check(f"{name}: and the player's things", t.server_has("diamond") == 5, t.server_has("diamond"))
        t.check(f"{name}: no fault in the server's log", not re.search(r"panick|trap:|cannot be|Failed to|ERROR", t.log()), [x for x in t.log().splitlines() if re.search(r"panick|trap:|cannot be|Failed to|ERROR", x)][:3])


def many_ways():
    """The player hops to and fro, so that chunks go and come again and again, while blocks change at the borders of what is loaded; now and
    then all light the client gets is judged."""
    seldom.begin("spectator")
    random.seed(5)
    x0, z0 = 5000, 5000
    t.tp(x0, 110, z0, settle=8)
    done = 0
    for k in range(24):
        at = x0 + random.choice((-260, -180, -120, 120, 180, 260)) if k % 2 == 0 else x0
        t.tp(at, 110, z0 + random.choice((-40, 0, 40)), -90, 20, settle=0.6)
        for _ in range(14):
            cx, cz = (x0 >> 4) + random.randint(-11, 11), (z0 >> 4) + random.randint(-4, 4)
            x, z = cx * 16 + random.choice((0, 15, 0, 15, 7)), cz * 16 + random.choice((0, 15, 8))
            low = random.randint(-40, 60)
            high = low + random.choice((0, 3, 12, 60))
            said = t.con(f"fill {x} {low} {z} {x + random.choice((0, 1))} {high} {z} {random.choice(('air', 'air', 'stone', 'glass', 'glowstone'))}", 0.03)
            done += "uccessfully" in said
        time.sleep(random.choice((0.5, 2, 4)))
        if k % 6 == 5:
            t.tp(-3000, 110, z0, settle=6)  # all of it goes, and is sent anew
            t.tp(x0, 110, z0, 0, 30, settle=7)
            lit_right(f"after {k + 1} ways")
    t.check("blocks were changed at the borders", done > 60, done)
    t.bounce()
    t.tp(x0, 110, z0, 0, 30, settle=7)
    lit_right("after a restart")
    journeys.back()

HIGH = {"ambient_light": 0, "coordinate_scale": 1, "has_ceiling": False, "has_skylight": True, "has_ender_dragon_fight": False, "height": 4064, "logical_height": 4064, "min_y": -2032,
        "infiniburn": "#minecraft:infiniburn_overworld", "monster_spawn_block_light_limit": 0, "monster_spawn_light_level": 7, "attributes": {}, "timelines": "#minecraft:in_overworld", "default_clock": "minecraft:overworld"}


def highest():
    """The highest world a pack may ask for, 254 sections: joining, a night on the ground with monsters, its top and bottom, light, a restart."""
    anew(lambda: wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"], "data/minecraft/dimension_type/overworld.json": HIGH}), "view-distance=4")
    mark = t.poll()
    t.join()
    for line in ("difficulty normal", "gamerule advance_time false", "time set midnight", f"effect give {t.N} resistance 600 4"):
        t.con(line, 0.2)
    time.sleep(20)  # animals and monsters are looked for all the time now
    alive = lambda: "highest-lives" in t.con("say highest-lives", 1)
    t.check("highest: the server lives after a night with monsters", alive() and not t.since(mark, "left"), t.log()[-300:])
    mobs = [f["name"] for f in t.since(mark, "add") if f["name"] in MONSTERS]
    t.check("highest: monsters came", mobs, "none in 20 s")
    t.play("shot et-night")
    t.con(f"gamemode creative {t.N}", 0.1)
    t.con("time set noon", 0.1)
    t.con(f"tp {t.N} 8.5 2020 8.5", 3)
    t.con("fill 4 2015 4 12 2015 12 stone", 0.1)
    t.tp(8.5, 2016, 8.5, 0, 40, settle=2)
    t.con("setblock 8 2031 8 gold_block", 0.1)
    t.con("setblock 8 -2032 8 diamond_block", 0.1)
    t.told("highest: the uppermost block can be set", "block 8 2031 8 gold_block")
    t.told("highest: the lowest too", "block 8 -2032 8 diamond_block")
    p = t.last("at")
    t.check("highest: the player stands up there", abs(p["y"] - 2016) < 0.1, p)
    t.play("shot eu-top")
    t.bounce()
    t.told("highest: after a restart the uppermost block is there", "block 8 2031 8 gold_block")
    t.told("highest: the lowest too, after it", "block 8 -2032 8 diamond_block")
    p = t.last("at")
    t.check("highest: and the player where they were", abs(p["y"] - 2016) < 0.1, p)
    lit_right("highest", 20, 240)  # 254 sections a chunk
    t.check("highest: no fault in the server's log", not re.search(r"panick|trap", t.log()), t.log()[-200:])


def sent_off():
    """Who rides gets off when /tp sends them somewhere, near, far, or to another level, is there, and can walk; their mount stays."""
    seldom.begin()
    t.con("execute in minecraft:overworld run forceload add 14 12", 0.2)
    t.con(f"{NETHER} forceload add 8 8", 1)
    for line in ("fill 4 100 4 12 100 16 stone", "fill 4 101 4 12 104 16 air"):
        t.con(f"{NETHER} {line}", 0.3)
    mine = lambda f: any(p in f["ids"] for p in t.mine())
    for kind, more in (("oak_boat", ""), ("minecart", ""), ("horse", "Tame:1b,NoAI:1b,")):
        for name, line, (x, y, z), level in (("near", f"tp {t.N} 5.5 151 5.5", (5.5, 151, 5.5), "overworld"), ("by steps", f"execute as {t.N} at @s run tp @s ~-6 ~ ~", (8.5, 151, 12.5), "overworld"),
                                             ("far", f"tp {t.N} 400.5 200 400.5", (400.5, 200, 400.5), "overworld"), ("Nether", f"{NETHER} tp {t.N} 8.5 101 8.5", (8.5, 101, 8.5), "the_nether")):
            what = f"{kind}, {name}"
            t.con("kill @e[type=!player]", 0.1)
            t.con(f"execute in minecraft:overworld run tp {t.N} 14.5 151 10.5 0 0", 2 if name != "near" else 0.5)
            t.con(f"summon {kind} 14.5 151 12.5 {{{more}Tags:[\"mount\"]}}", 0.4)
            mark = t.poll()
            t.con(f"ride {t.N} mount @e[tag=mount,limit=1]", 0.5)
            if not t.check(f"{what}: rides at first", t.wait(mark, "riders", 2, mine), t.since(mark, "riders")):
                continue
            t.con(f"effect give {t.N} slow_falling 20 0 true", 0.1)
            mark = t.poll()
            t.con(line, 1.5 if level == "overworld" else 4)
            t.check(f"{what}: the client is told that they got off", t.since(mark, "respawn") if level != "overworld" else t.wait(mark, "riders", 2, lambda f: not mine(f)), t.since(mark, "riders"))
            t.check(f"{what}: the server says so too", not t.ask_or_none(f"entity @s[name={t.N}]", "as @e[tag=mount] on passengers"))
            p = t.last("put")
            if p.get("relatives", 0) & 7:  # only a step from where they are: then the first place the client says it is at counts (from
                p = next(iter(t.since(mark, "at")), p)  # a boat the feet are below the floor's top, so they fall on through it, as in vanilla)
            t.check(f"{what}: they are there", abs(p["x"] - x) < 0.1 and abs(p["z"] - z) < 0.1 and abs(p["y"] - y) < 1.6, p)
            mark = t.poll()
            t.play("down w; wait 0.6; up w; wait 0.3")
            ways = t.since(mark, "at")
            t.check(f"{what}: and can walk", len({(round(f["x"], 2), round(f["z"], 2)) for f in ways}) > 2 and not t.since(mark, "put"), (len(ways), t.since(mark, "put")))
            t.told(f"{what}: the mount stays", "entity @e[tag=mount,distance=..3]", "in minecraft:overworld positioned 14.5 151 12.5")
        t.play(f"shot ev-{kind}")
    t.con(f"execute in minecraft:overworld run tp {t.N} 10.5 151 5.5", 3)
    t.con(f"{NETHER} forceload remove all", 0.1)
    t.con("execute in minecraft:overworld run forceload remove all", 0.1)
    seldom.end()


def pack_sounds():
    """The sound a data pack writes out for steps on stone, with a range of its own, is heard from others and not sent to who walks."""
    seldom.begin()
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"], "data/minecraft/block_sound_set/stone.json": {"place_sound": {"sound_id": "tour:clonk", "range": 33.0}, "step_sound": {"sound_id": "tour:tap", "range": 40.0}}})
    t.bounce()
    t.con("fill 5 150 5 16 150 16 stone", 0.1)
    t.tp(10.5, 151, 2.5, 0, 10)
    t.with_second()
    t.con("tp Second 13.5 151 10.5", 0.3)
    mark = t.poll()
    t.bot("circle 10.5 151 10.5")
    time.sleep(3)
    names = [str(f["name"]) for f in t.since(mark, "sound")]
    t.check("pack sounds: others' steps on stone sound as the pack says", 4 <= names.count("tour:tap") <= 20, sorted(set(names)))
    t.check("pack sounds: and not as before", "minecraft:block.stone.step" not in names and "block.stone.step" not in names, sorted(set(names)))
    t.bot("quit")
    t.second = None
    t.tp(10.5, 151, 6.5, 0, 60)
    t.give("stone", 3)
    t.hold("stone")
    mark = t.poll()
    t.play("click right; wait 0.5; tap s 0.3; wait 0.3")
    t.check("pack sounds: a stone was placed", t.have("stone") == 2, t.have("stone"))
    t.check("pack sounds: who does it is not sent it", not [f for f in t.since(mark, "sound") if "tour:" in str(f["name"])], t.since(mark, "sound"))
    seldom.end()


def in_order():
    """Commands typed after a long /locate are answered after it, from the console and from the player's chat, and the game goes on meanwhile."""
    seldom.begin()
    for name, line, answer in (("a far biome", "locate biome minecraft:mushroom_fields", "mushroom_fields"), ("what is not there", "locate biome minecraft:the_void", "the_void"), ("a structure", "locate structure minecraft:mansion", "mansion")):
        for who in ("console", "chat"):
            size = len(t.log())
            word = f"tour-{name.split()[-1]}-{who}"
            tell = "say" if who == "console" else "tellraw @a"  # what the console says stands in the log, what the player is told in their packets
            lines = (f'{tell} "{word}-1"', f"execute positioned 9000 100 {9000 if who == 'chat' else -9000} run {line}", f'{tell} "{word}-2"', "scoreboard objectives add tour_order dummy", f'{tell} "{word}-3"')
            mark = t.poll()
            if who == "console":
                for x in lines:
                    t.con(x, 0)
                t.wait_log(f"{word}-3", 60)
                said = t.log()[size:].splitlines()
            else:
                t.play("; ".join(f"cmd /{x}" for x in lines))
                t.wait(mark, "chat", 60, lambda f: f"{word}-3" in f["text"])
                said = [f["text"] for f in t.since(mark, "chat")]
            at = lambda s: next((i for i, x in enumerate(said) if s in x), None)
            places = [at(f"{word}-1"), at("commands.locate") if who == "chat" else at(answer), at(f"{word}-2"), at(f"{word}-3")]
            t.check(f"{name}, {who}: answered in the order they were typed", None not in places and places == sorted(places), (places, said[-6:]))
            t.check(f"{name}, {who}: the game goes on meanwhile", "keep up" not in t.log()[size:], "it fell behind")
            t.con("scoreboard objectives remove tour_order", 0.1)
    seldom.end()


def mount_effects():
    """Effects of a horse the player rides: told to them when given, when mounting one that has them and when they end; jump boost lifts it higher."""
    seldom.begin()
    t.con("fill 0 151 0 20 158 20 air", 0.1)
    t.con(f"summon horse 10.5 151 10.5 {{Tame:1b,PersistenceRequired:1b,Rotation:[0f,0f],Tags:[\"mount\"],{seldom.SADDLE}}}", 0.4)
    t.con("attribute @e[tag=mount,limit=1] jump_strength base set 0.7", 0.1)
    t.con("attribute @e[tag=mount,limit=1] movement_speed base set 0.0001", 0.1)
    mark = t.poll()
    t.con(f"ride {t.N} mount @e[tag=mount,limit=1]", 0.6)
    on = next((f["on"] for f in t.since(mark, "riders") if any(p in f["ids"] for p in t.mine())), None)
    t.need("mount: the player rides", on, t.since(mark, "riders"))

    def jump(name):
        best = 0
        for _ in range(3):
            t.con("tp @e[tag=mount,limit=1] 10.5 151 10.5 0 0", 0.6)
            mark = t.poll()
            t.play("down space; wait 0.75; up space; wait 1.3")
            best = max([best] + [f["y"] - 151 for f in t.since(mark, "vehicle") if "y" in f])
        print(f"mount: jumps {best:.2f} high {name}")
        return best
    plain = jump("without")
    mark = t.poll()
    t.con("effect give @e[tag=mount] jump_boost 60 3", 0.6)
    told = [f for f in t.since(mark, "effect") if f["id"] == on]
    t.check("mount: the client is told of its jump boost", any(f["effect"] == "jump_boost" and f["level"] == 3 for f in told), t.since(mark, "effect"))
    high = jump("with jump boost IV")
    t.check("mount: and it jumps higher by it", high > plain + 0.5, (plain, high))
    t.play("shot ew-mount")
    mark = t.poll()
    t.con(f"ride {t.N} dismount", 0.6)
    t.check("mount: getting off, the effect is taken back", [f for f in t.since(mark, "uneffect") if f["id"] == on], t.since(mark, "uneffect"))
    mark = t.poll()
    t.con(f"ride {t.N} mount @e[tag=mount,limit=1]", 0.6)
    t.check("mount: getting on, it is told anew", [f for f in t.since(mark, "effect") if f["id"] == on and f["effect"] == "jump_boost"], t.since(mark, "effect"))
    mark = t.poll()
    t.con("effect clear @e[tag=mount]", 0.6)
    t.check("mount: its end is told too", [f for f in t.since(mark, "uneffect") if f["id"] == on], t.since(mark, "uneffect"))
    seldom.end()
