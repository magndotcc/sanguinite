"""Levels of a data pack in the real client: going there and back, sky, light and height, the border, new lives, restarts, and the pack taken
away. For scenes.py (`t` is that module). Each scene wants a world of its own."""
import json, math, re, shutil, time
import f3read, hands, journeys, realms, returns, seldom, wild

t = None
HALL, FAR = "my:hall", "my:far/noise"
PACK = {  # a flat hall 640 blocks high, and amplified land; nothing of them is vanilla's but the generators
    "data/my/dimension_type/deep.json": {"ambient_light": 0, "attributes": {}, "coordinate_scale": 2, "has_ceiling": False, "has_ender_dragon_fight": False, "has_skylight": True,
                                         "min_y": -320, "height": 640, "logical_height": 640, "infiniburn": "#minecraft:infiniburn_overworld",
                                         "monster_spawn_block_light_limit": 0, "monster_spawn_light_level": 7},
    "data/my/dimension/hall.json": {"type": "my:deep", "generator": {"type": "minecraft:flat", "settings": {
        "biome": "minecraft:cherry_grove", "layers": [{"block": "minecraft:gold_block", "height": 3}]}}},
    "data/my/dimension/far/noise.json": {"type": "minecraft:overworld", "generator": {"type": "minecraft:noise", "settings": "minecraft:amplified",
                                         "biome_source": {"type": "minecraft:multi_noise", "preset": "minecraft:overworld"}}},
}


def there(line, wait=0.1):
    return t.con(f"execute in {HALL} run {line}", wait)


def go(x, y, z, yaw=0, pitch=0, dim=HALL, settle=0.8):
    """Teleports there; the fact of the new level, when it is one."""
    mark = t.poll()
    t.con(f"execute in {dim} run tp {t.N} {x} {y} {z} {yaw} {pitch}", 0.05)
    if not t.wait(mark, "put", 8):
        raise t.Broken("the client was not teleported")
    time.sleep(settle)
    return (t.since(mark, "respawn") or [None])[-1]


def look(x, y, z, at, feet, settle=0.4):
    dx, dy, dz = x - at[0], y - feet - hands.EYE, z - at[1]
    go(at[0], feet, at[1], round(math.degrees(math.atan2(-dx, dz)), 1), round(-math.degrees(math.atan2(dy, math.hypot(dx, dz))), 1), settle=settle)


def f3():
    """What F3 shows, which is left open."""
    jar = f"{t.D}/mc/versions/{json.load(open(f'{t.D}/mc/launch.json'))['version']}.jar"
    for _ in range(3):
        t.rc("shot", "ba-f3")
        text = "\n".join(f3read.read(f"{t.D}/shots/ba-f3.png", jar))
        if "Dimension:" in text:
            return text
        t.play("tap f3; wait 0.8")
    raise t.Broken("F3 cannot be read, see shots/ba-f3.png")


def begin(mode="creative"):
    """The pack is in the world, and the server knows its levels."""
    seldom.begin(mode)
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"]} | PACK)
    t.bounce()
    t.con(f"gamemode {mode} {t.N}", 0.05)
    t.con("gamerule spawn_mobs false", 0.05)


def in_hall(name, mark, kind, x, y, z):
    """The client was sent into the hall, to this place."""
    f = (t.since(mark, kind) or [{}])[-1]
    t.check(f"{name}: in the hall", f.get("dim") == HALL, f)
    p = t.last("put")
    t.check(f"{name}: at the right place", p and math.dist((p["x"], p["y"], p["z"]), (x, y, z)) < 2, p)
    t.told(f"{name}: the server agrees", f"entity @a[name={t.N},x={x},y={y},z={z},distance=..2]", f"in {HALL}")


def dims():
    """By command into both levels: their names, biome, light at top and bottom, the height that can be built to, rain and border."""
    begin()
    mark = t.poll()
    go(8.5, -317, 8.5, settle=4)
    in_hall("by command", mark, "respawn", 8.5, -317, 8.5)
    t.told("hall: the floor is of gold", "block 8 -318 8 gold_block", f"in {HALL}")
    t.play("shot bb-hall")
    there("fill 20 -320 20 26 -314 26 stone hollow")
    there("setblock 23 -319 23 glowstone")
    there("fill 40 313 40 46 319 46 stone hollow")
    there("setblock 43 318 43 glowstone")
    t.con(f"gamemode spectator {t.N}", 0.05)
    text = ""
    for name, x, y, z, sky, block in (("on the floor", 8, -317, 8, 15, 0), ("in a box at the bottom", 21, -318, 21, 0, 10), ("in a box at the top", 41, 317, 41, 0, 10), ("highest block", 30, 319, 30, 15, 0)):
        go(x + 400.5, y, z + 0.5, settle=4)  # away, so that the chunk is sent anew
        go(x + 0.5, y, z + 0.5, settle=3)
        text = f3()
        light = re.search(r"Light: \d+ \((\d+) sky, (\d+) block\)", text)
        cell = t.sent(x, y, z)
        t.check(f"light {name}: as F3 shows it", light and tuple(map(int, light.groups())) == (sky, block), f"{light and light[0]}, not {sky} sky, {block} block")
        t.check(f"light {name}: as it was sent", (cell.get("sky"), cell.get("block")) == (sky, block), cell)
        t.check(f"biome {name}", "Biome: minecraft:cherry_grove" in text and "cherry_grove" in str(cell.get("biome")), (re.findall("Biome.*", text), cell.get("biome")))
    t.check("F3 names the level", f"Dimension: {HALL}" in text, re.findall("Dimension.*", text))
    t.play("tap f3; wait 0.4")

    t.con(f"gamemode creative {t.N}", 0.05)
    for line in ("fill 6 317 4 10 317 14 stone", "setblock 8 318 8 stone", "setblock 8 318 10 stone"):
        there(line, 0.05)
    go(8.5, 319, 8.5, settle=2)
    hands.get("stone", 8)
    look(8.5, 319, 10.5, at=(8.5, 8.5), feet=319)
    t.play("click right; wait 0.5")
    t.told("a block can be put at 319", "block 8 319 10 stone", f"in {HALL}", seconds=1)
    look(8.5, 320, 10.5, at=(8.5, 8.5), feet=319)
    mark = t.poll()
    t.play("click right; wait 0.5; shot bc-top")
    t.check("and none at 320", any("tooHigh" in x for x in realms.chats(mark)), realms.chats(mark)[-2:])
    look(8.5, 319, 14.5, at=(8.5, 8.5), feet=319)
    t.play("wait 0.5; shot bd-sky")

    mark = t.poll()
    t.con("weather rain", 2)
    t.check("rain: the client is told in the hall", t.wait(mark, "game", 4, event=1) or t.wait(mark, "game", 1, event=7), t.since(mark, "game")[-3:])
    go(8.5, -317, 8.5, 0, -10, settle=4)
    t.play("wait 3; shot be-rain")
    t.con("weather clear", 0.5)
    before = t.con("worldborder get", 0.2)
    mark = t.poll()
    there("worldborder set 50", 0.5)
    t.check("border: the client is told", t.wait(mark, "border", 3, lambda f: f["size"] == 50), t.since(mark, "border"))
    t.check("border: the overworld keeps its own", t.con("worldborder get", 0.2).split("]: ")[-1] == before.split("]: ")[-1], before.strip()[-80:])
    go(8.5, -317, 20.5, 0, 0, settle=1)
    t.play("shot bf-border")
    mark = t.poll()
    back = go(8.5, 151, 12.5, dim="minecraft:overworld", settle=2)
    t.check("back in the overworld by command", back and back["dim"] == "minecraft:overworld", back)
    wide = t.since(mark, "border")
    t.check("border: the client is given the overworld's again", wide and wide[-1]["size"] > 1e7, wide)
    there("worldborder set 59999968", 0.1)

    t.con(f"gamemode spectator {t.N}", 0.05)
    came = go(0.5, 200, 0.5, 0, 35, dim=FAR, settle=8)
    t.check("far: by command", came and came["dim"] == FAR, came)
    text = f3()
    t.check("far: F3 names the level", f"Dimension: {FAR}" in text, re.findall("Dimension.*", text))
    t.play("tap f3; wait 0.4; shot bg-far")
    cell = t.sent(0, 200, 0)
    t.check("far: the chunk is there", cell and not cell.get("missing"), cell)
    go(200.5, 200, 200.5, 0, 35, dim=FAR, settle=8)
    cell = t.sent(200, 200, 200)
    t.check("far: and farther off too", cell and not cell.get("missing"), cell)
    highest = 0
    for x, z in ((900, 900), (-1500, 700), (2000, -2000), (-600, -2600), (3500, 400)):  # until there are amplified mountains
        go(x + 0.5, 300, z + 0.5, 45, 40, dim=FAR, settle=6)
        for dx, dz in ((0, 0), (-40, 0), (0, 40), (-40, 40), (40, -40)):
            said = t.con(f"execute in {FAR} positioned {x + dx} 0 {z + dz} positioned over motion_blocking run summon marker ~ ~ ~ {{Tags:[top]}}", 0.1)
            m = re.search(r"data: \[[-\d.]+d, ([-\d.]+)d", t.con("data get entity @e[type=marker,tag=top,limit=1] Pos", 0.1))
            t.con("kill @e[type=marker]", 0.05)
            highest = max(highest, float(m[1]) if m else 0)
        if highest > 150:
            t.con(f"execute in {FAR} positioned {x} 0 {z} positioned over motion_blocking run tp {t.N} ~ ~25 ~ 45 25", 3)
            break
    t.check("far: its mountains are high", highest > 150, f"{highest} at most, last {said.strip()[-100:]}")
    t.play("shot bh-farther")
    journeys.back()


def dims_gates():
    """No portal to the Nether burns there; the End's portal leads out and home again; and a new life begins in the hall."""
    begin()
    go(8.5, -317, 8.5, settle=4)
    there("fill 14 -317 4 17 -313 4 obsidian")
    there("fill 15 -316 4 16 -314 4 air")
    hands.get("flint_and_steel")
    look(15.5, -316, 4.5, at=(15.5, 6.5), feet=-317)
    t.play("click right; wait 0.8; shot bi-frame")
    t.check("frame: fire, but no portal", t.ask_or_none("block 15 -316 4 fire", f"in {HALL}") and not t.ask_or_none("block 15 -316 4 nether_portal", f"in {HALL}"), "see shots/bi-frame.png")
    there("fill 14 -317 4 17 -313 4 air")

    t.con(f"gamemode survival {t.N}", 0.05)
    there(f"spawnpoint {t.N} 8 -317 8", 0.3)
    go(20.5, -317, 20.5, settle=1)
    returns.die("a new life")
    mark = t.respawn()
    in_hall("a new life", mark, "respawn", 8.5, -317, 8.5)
    time.sleep(3)
    cell = t.sent(8, -317, 8)
    t.check("a new life: with the hall's chunk and light", (cell.get("sky"), cell.get("block")) == (15, 0), cell)
    t.play("shot bj-new-life")
    at = t.last("at")
    t.play("down w; wait 1; up w; wait 0.4")
    now = t.last("at")
    t.check("a new life: they can walk", math.dist((at["x"], at["z"]), (now["x"], now["z"])) > 2, (at, now))

    there("setblock 12 -317 12 end_portal")
    mark = t.poll()
    go(12.5, -317, 12.5, settle=0)
    t.need("End portal: leads from the hall to the End", t.wait(mark, "respawn", 8, lambda f: f["dim"].endswith("the_end")), t.since(mark, "respawn"))
    time.sleep(4)
    t.play("shot bk-end")
    t.con(f"{journeys.IN_END} run setblock 97 49 0 end_portal", 0.1)
    mark = t.poll()
    t.con(f"{journeys.IN_END} run tp {t.N} 97.5 49 0.5", 0.1)
    if t.wait(mark, "game", 5, event=4):
        t.play("wait 2; tap esc; wait 1.5")
        if not t.since(mark, "respawn"):
            t.play("tap esc; wait 1.5")
    t.need("End portal: and home", t.wait(mark, "respawn", 5), "nothing came")
    in_hall("End portal, home", mark, "respawn", 8.5, -317, 8.5)
    t.play("wait 2; shot bl-home")
    there("setblock 12 -317 12 air")
    journeys.back()


def dims_kept():
    """Leaving in the hall, coming back, a restart; and then without the pack, and with it again."""
    begin()
    go(8.5, 151, 8.5, settle=1)
    there("fill 4 150 4 13 150 13 stone")
    there("setblock 6 151 6 chest")
    there("item replace block 6 151 6 container.0 with emerald 5")
    go(8.5, 151, 8.5, 90, 10, settle=3)
    t.con(f"gamemode survival {t.N}", 0.05)
    t.con(f"clear {t.N}", 0.1)
    t.give("diamond", 7)
    there(f"spawnpoint {t.N} 8 151 8", 0.2)

    def whole(name, mark):
        in_hall(name, mark, "join", 8.5, 151, 8.5)
        time.sleep(3)
        cell = t.sent(8, 151, 8)
        t.check(f"{name}: with its light", (cell.get("sky"), cell.get("block")) == (15, 0), cell)
        t.check(f"{name}: and their things", *returns.has("diamond", 7))
        text = f3()
        t.check(f"{name}: F3 names the hall", f"Dimension: {HALL}" in text, re.findall("Dimension.*", text))
        t.play("tap f3; wait 0.3")

    t.rc("stop", "client")
    time.sleep(1)
    mark = t.poll()
    t.join()
    whole("coming back", mark)
    t.play("shot bm-back")
    mark = t.bounce()
    whole("after a restart", mark)
    t.told("after a restart: the chest there keeps its things", 'block 6 151 6 chest{Items:[{id:"minecraft:emerald",count:5}]}', f"in {HALL}")
    t.play("shot bn-restart")

    # Vanilla: a level that is gone is as none at all, so the overworld, but at the place that was saved.
    folder = f"{t.RUN}/world/datapacks/tour"
    mark = t.bounce(meanwhile=lambda: shutil.move(folder, f"{t.RUN}/tour-aside"))
    f, p = t.since(mark, "join")[-1], t.last("put")
    t.check("without the pack: they join in the overworld", f["dim"] == "minecraft:overworld", f)
    t.check("without the pack: at the same place", math.dist((p["x"], p["y"], p["z"]), (8.5, 151, 8.5)) < 2, p)
    t.check("without the pack: with their things", *returns.has("diamond", 7))
    t.check("without the pack: the level is not known", t.ask_or_none("block 6 151 6 chest", f"in {HALL}") is None, "it is")
    at = t.last("at")
    t.play("shot bo-without; down w; wait 1; up w; wait 0.4")
    t.check("without the pack: they can walk", math.dist([at[c] for c in "xz"], [t.last("at")[c] for c in "xz"]) > 1, (at, t.last("at")))
    returns.die("without the pack")
    mark = t.respawn()
    f = t.since(mark, "respawn")[-1]
    t.check("without the pack: a new life begins in the overworld", f["dim"] == "minecraft:overworld", f)

    t.bounce(meanwhile=lambda: shutil.move(f"{t.RUN}/tour-aside", folder))
    came = go(8.5, 151, 8.5, settle=4)
    t.check("with the pack again: the hall is back", came and came["dim"] == HALL, came)
    t.told("with the pack again: and what was built there", 'block 6 151 6 chest{Items:[{id:"minecraft:emerald",count:5}]}', f"in {HALL}")
    journeys.back()


def dims_shared():
    """A second player and mobs in such levels: seen by whoever is there, and by nobody at the same place of another level."""
    begin("survival")
    go(8.5, -317, 8.5, settle=4)
    t.with_second()
    of_player = t.ENTITY["player"]
    mark = t.poll()
    t.con(f"execute in {HALL} run tp Second 8.5 -317 14.5", 0.5)
    came = t.wait(mark, "add", 6, type=of_player)
    t.check("two in the hall: the client sees the second player", came, "not told of the player")
    t.bot("circle 8.5 -317 15.5")
    t.play("wait 1.5; shot bp-second")
    t.told("two in the hall: the second one walks there", "entity @a[name=Second,x=8.5,y=-317,z=15.5,distance=..4]", f"in {HALL}")
    t.bot("stand")
    # The same place in both levels: the platform is at 151 in the overworld, so the hall gets one too.
    there("fill 0 150 0 20 150 20 stone")
    go(8.5, 151, 8.5, settle=3)
    mark = t.poll()
    t.con("execute in minecraft:overworld run tp Second 8.5 151 12.5", 1.5)
    t.check("one in each: the second player is gone for the client", came and t.wait(mark, "gone", 4, lambda f: came["id"] in f["ids"]), t.since(mark, "gone")[-3:])
    mark = t.poll()
    t.bot("circle 8.5 151 12.5")
    t.con("setblock 9 151 10 gold_block", 0.05)
    t.con("summon cow 6.5 151 11.5 {NoAI:1b,Tags:[other]}", 2)
    t.check("one in each: nobody of the overworld is shown at the same place", not t.since(mark, "add"), t.since(mark, "add")[:3])
    t.check("one in each: nor a block of it", not t.since(mark, "laid"), t.since(mark, "laid")[:3])
    t.told("one in each: the block is not in the hall", "block 9 151 10 air", f"in {HALL}")
    t.bot("stand")
    t.con("setblock 9 151 10 air", 0.05)
    t.con("kill @e[type=cow]", 0.05)
    mark = t.poll()
    back = go(8.5, 151, 6.5, dim="minecraft:overworld", settle=2)
    t.check("together again in the overworld", back and t.wait(mark, "add", 5, type=of_player), t.since(mark, "add")[:3])

    go(8.5, -317, 8.5, settle=3)
    t.con("difficulty normal", 0.05)
    mark = t.poll()
    there('summon zombie 8.5 -317 13.5 {PersistenceRequired:1b,equipment:{head:{id:"stone"}}}')
    z = t.wait(mark, "add", 3, name="zombie")
    t.need("a zombie in the hall is shown", z)
    t.check("it comes and hurts the player", t.wait(mark, "hurt", 15, lambda f: f["id"] in t.mine()), "no blow within 15 s")
    t.play("shot bq-zombie")
    away = go(8.5, 151, 6.5, dim="minecraft:overworld", settle=2)
    mark = t.poll()
    go(8.5, -317, 30.5, settle=2)
    t.check("after a visit elsewhere the zombie is still there, once", away and len(wild.mobs(["zombie"])) == 1, wild.mobs(["zombie"]))
    t.con("kill @e[type=zombie]", 0.2)

    t.con(f"gamemode creative {t.N}", 0.05)
    t.con("time set midnight", 0.05)
    go(900.5, 300, 900.5, 0, 40, dim=FAR, settle=6)
    t.con(f"execute in {FAR} positioned 900 0 900 positioned over motion_blocking run tp {t.N} ~ ~1 ~ 0 20", 2)
    mark = t.poll()
    t.con("gamerule spawn_mobs true", 0.05)
    t.con("gamerule spawn_monsters true", 0.05)
    monsters = ("zombie", "skeleton", "creeper", "spider", "witch", "stray", "enderman", "slime", "husk", "drowned")
    seen = t.wait(mark, "add", 60, lambda f: f.get("name") in monsters)
    t.check("far: monsters come by themselves at night", seen, sorted({f.get("name") for f in t.since(mark, "add")}))
    for line in ("gamerule spawn_mobs false", "gamerule spawn_monsters false", "time set noon"):
        t.con(line, 0.05)
    t.con(f"execute in {FAR} run kill @e[type=!player]", 0.05)
    journeys.back()
