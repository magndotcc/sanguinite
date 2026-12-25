"""Scenes about sparks, eyes of ender, lightning rods, written books, picked blocks, eggs and buckets with data, /locate, creaking
hearts, shriekers and the statistics screen, for scenes.py (`t` is that module). They need DIR/names.json."""
import json, math, re, time
import battle, explore, hands, journeys, realms, wild

t = None


def held():
    """What the server says of the item in the hand."""
    return re.sub(r"\s+", " ", t.con(f"data get entity {t.N} SelectedItem", 0.15))


def sparks():
    """A critical hit and one with an enchanted sword: number, sound and sparks."""
    hands.stage()
    golem = battle.one("iron_golem", z=7.5, more="{NoAI:1b}")
    for item, action, jump in (("iron_sword", 1, True), ("iron_sword[enchantments={sharpness:5}]", 2, False)):
        t.con(f"clear {t.N}", 0.2)
        hands.get(item)
        hands.face(10.5, 152.4, 7.5, at=(10.5, 5.5), settle=1)
        mark = t.poll()
        t.play(("tap space; wait 0.33; " if jump else "") + f"click; wait 0.12; shot k0-sparks{action}; wait 0.3")
        what = "critical" if action == 1 else "enchanted"
        t.check(f"a {what} hit is shown as {action}", t.wait(mark, "animate", 1, id=golem["id"], action=action), t.since(mark, "animate"))
    t.con("kill @e[type=iron_golem]", 0.05)


def eyes():
    """An eye of ender flies towards the stronghold that /locate names."""
    hands.stage()
    said = t.con(f"execute at {t.N} run locate structure #eye_of_ender_located", 5)
    m = re.search(r"at \[(-?\d+), \S+, (-?\d+)\]", said)
    t.need("/locate finds a stronghold", m, said[-160:])
    x, z = int(m[1]), int(m[2])
    way = math.atan2(-(x - 10.5), z - 10.5)
    hands.get("ender_eye", 3)
    t.tp(10.5, 151, 10.5, round(math.degrees(way), 1), -25)
    mark = t.poll()
    t.play("click right; wait 1; shot k2-eye")
    f = t.wait(mark, "add", 4, name="eye_of_ender")
    t.need("the eye flies", f, t.inventory())
    time.sleep(1.2)
    m = next((m for m in wild.mobs(["eye_of_ender"]) if m["id"] == f["id"]), None)
    if t.check("it is on its way", m):
        off = (math.degrees(math.atan2(-(m["x"] - f["x"]), m["z"] - f["z"]) - way) + 180) % 360 - 180
        t.check("towards the stronghold", abs(off) < 6 and math.hypot(m["x"] - f["x"], m["z"] - f["z"]) > 3, f"{off:.1f} degrees off")
        t.check("and upwards", m["y"] > f["y"] + 1, (f["y"], m["y"]))
    gone = t.wait(mark, "gone", 6, lambda g: f["id"] in g["ids"])
    t.check("after four seconds it is gone", gone and 3.5 < (gone["t"] - f["t"]) / 1000 < 5, gone and (gone["t"] - f["t"]) / 1000)
    t.check("it falls or breaks", t.since(mark, "level", event=2003) or t.wait(mark, "add", 1, name="item"))
    t.check("one is used up", t.have("ender_eye") == 2 or t.since(mark, "take"), t.have("ender_eye"))


def rods():
    """In a thunderstorm a channeling trident calls lightning on a rod; a plain trident and an arrow do not."""
    hands.stage()
    t.con("weather thunder", 0.05)
    t.con("setblock 10 151 13 lightning_rod", 0.05)
    t.con("fill 10 152 13 10 153 13 lightning_rod", 1)
    try:
        for item, bolt in (("trident", False), ("bow", False), ("trident[enchantments={channeling:1}]", True)):
            t.con(f"clear {t.N}", 0.2)
            if item == "bow":
                t.give("arrow", 3)
            hands.get(item)
            hands.face(10.5, 152.55, 13.5, at=(10.5, 8.5), settle=0.8)
            mark = t.poll()
            t.play("hold right; wait 1.2; release right; wait 0.7" + ("; shot k3-rod" if bolt else ""))
            flew = t.wait(mark, "add", 1, lambda f: f["name"] in ("trident", "arrow"))
            struck = [f for f in t.since(mark, "add", name="lightning_bolt") if math.hypot(f["x"] - 10.5, f["z"] - 13.5) < 1.5]
            name = item.split("[")[0]
            if bolt:
                t.check("a channeling trident calls lightning", flew and struck, (flew, t.since(mark, "add", name="lightning_bolt")))
                t.check("its thunder is heard", [f for f in t.since(mark, "sound") if "trident.thunder" in str(f.get("name"))])
            else:
                t.check(f"a plain {name} does not", flew and not struck, (flew, struck))
            t.con("kill @e[type=!player]", 0.1)
    finally:
        t.con("weather clear", 0.05)


def books():
    """A written book with a player's name and a score in it, resolved when it is opened."""
    hands.stage()
    t.con("scoreboard objectives add tour dummy", 0.05)
    t.con(f"scoreboard players set {t.N} tour 4711", 0.1)
    page = '[{text:"Name: "},{selector:"@p"},{text:" Score: "},{score:{name:"@s",objective:"tour"}}]'
    hands.get('written_book[written_book_content={title:"Tour",author:"Us",pages:[' + page + ']}]')
    t.tp(10.5, 151, 10.5, 0, 0)
    t.check("at first it is not resolved", "4711" not in held())
    mark = t.poll()
    t.play("click right; wait 1; shot k4-book; tap esc; wait 0.3")
    t.check("it opens", t.wait(mark, "book", 1))
    said = held()
    t.check("name and score stand in it", "4711" in said and t.N in said.split("SelectedItem")[-1], said[-260:])
    t.con(f"scoreboard players set {t.N} tour 1", 0.1)
    t.play("click right; wait 0.6; tap esc; wait 0.3")
    t.check("and stay as they were", "4711" in held())


def picks():
    """Middle click with ctrl takes a block with what is in it; without, a bare one."""
    hands.stage("creative")
    t.con('setblock 10 151 10 chest{CustomName:"Tour chest",Items:[{Slot:0b,id:"minecraft:diamond",count:5}]}', 0.1)
    for ctrl in (False, True):
        t.con(f"clear {t.N}", 0.3)
        hands.face(10.5, 151.5, 10.3, at=(10.5, 7.5))
        t.play("down ctrl; wait 0.1; click middle; wait 0.1; up ctrl; wait 0.5" if ctrl else "click middle; wait 0.5")
        said = held()
        t.check(f"a chest is picked {'with' if ctrl else 'without'} its data", "minecraft:chest" in said and ("minecraft:diamond" in said) == ctrl, said[-220:])
    hands.face(12.5, 151, 8.5, at=(12.5, 6.5))
    t.play("click right; wait 0.5; shot k5-picked")
    t.told("placed again it still holds them", 'block 12 151 8 chest{Items:[{Slot:0b,id:"minecraft:diamond",count:5}]}')


def carried():
    """A spawn egg with data, and an axolotl through a bucket: colour and age are the same when it swims again."""
    hands.stage()
    hands.get('pig_spawn_egg[entity_data={id:"minecraft:pig",CustomName:"Egbert",Age:-5000}]')
    hands.face(10.5, 151, 9.5, at=(10.5, 7))
    mark = t.poll()
    t.play("click right; wait 0.6; shot k6-egbert")
    t.check("a pig comes out of the egg", t.wait(mark, "add", 1, name="pig"))
    t.told("it has the egg's name", 'entity @e[type=pig,name=Egbert]')
    t.told("and is a child", 'entity @e[type=pig,name=Egbert,nbt=!{Age:0}]')
    t.con("kill @e[type=pig]", 0.05)
    t.con("fill 8 151 10 12 151 14 glass", 0.05)
    t.con("fill 9 151 11 11 151 13 water", 0.05)
    t.con("summon axolotl 10.5 151 11.5 {Variant:4,Age:-9000,NoAI:1b,Health:9f,CustomName:\"Blue\"}", 0.3)
    t.con(f"clear {t.N}", 0.1)
    hands.get("water_bucket")
    hands.face(10.5, 151.1, 11.5, at=(10.5, 10.5), feet=152)  # a child is only 0.2 high, and hands reach 3 blocks
    mark = t.poll()
    t.play("click right; wait 0.6")
    t.check("the bucket takes the axolotl", t.wait(mark, "item", 1, id=t.ITEM["axolotl_bucket"]) and t.wait(mark, "gone", 1, lambda f: "axolotl" in f["types"]), t.inventory())
    said = held()
    hands.face(10.5, 151, 12.5, at=(10.5, 10.5), feet=152)
    mark = t.poll()
    t.play("click right; wait 0.6; shot k7-axolotl")
    t.check("it swims again", t.wait(mark, "add", 1, name="axolotl"), said[-200:])
    got = re.sub(r"\s+", " ", t.con("execute as @e[type=axolotl] run data get entity @s", 0.2))
    t.check("blue as before", "Variant: 4" in got, re.findall(r"Variant: \d+", got))
    t.check("named as before", "Blue" in got)
    age = re.search(r"\bAge: (-?\d+)", got)
    t.check("a child as before", age and int(age[1]) < -8000, age and age[1])
    t.check("as hurt as before", "Health: 9.0f" in got, re.findall(r"Health: [\d.]+f", got))
    t.con("fill 8 151 10 12 151 14 air", 0.05)


def seek():
    """/locate structure, biome and poi, checked at the place; `execute if loaded`."""
    hands.items()
    t.con(f"gamemode spectator {t.N}", 0.05)
    x, y, z = explore.VILLAGE
    t.con(f"tp {t.N} {x} {y} {z}", 5)
    said = t.con(f"execute at {t.N} run locate structure #village", 3)
    m = re.search(r"at \[(-?\d+), \S+, (-?\d+)\]", said)
    t.check("the village is found where it is", m and math.hypot(int(m[1]) - x, int(m[2]) - z) < 100, said[-140:])
    said = t.con(f"execute at {t.N} run locate poi #village", 1)
    m = re.search(r"at \[(-?\d+), ~, (-?\d+)\]", said)  # vanilla shows no height here
    t.check("a bed, bell or work place is found", m, said[-140:])
    said = t.con(f"execute at {t.N} run locate biome desert", 8)
    m = re.search(r"at \[(-?\d+), (-?\d+), (-?\d+)\]", said)
    if t.check("a desert is found", m, said[-140:]):
        at = " ".join(m.groups())
        t.check("it is not loaded yet", t.ask(f"loaded {at}") is False)
        t.con(f"tp {t.N} {at}", 6)
        t.told("there it is loaded", f"loaded {at}", seconds=5)
        t.told("and is a desert", f"biome {at} desert", seconds=2)
        t.con(f"execute at {t.N} run tp {t.N} ~ 100 ~ 0 40", 2)
        t.play("shot k8-desert")
    journeys.back()


def creaking():
    """A creaking heart between pale logs wakes at night and calls a creaking, which ends when its heart breaks."""
    hands.stage()
    t.con("time set noon", 0.05)
    t.con("gamerule spawn_monsters true", 0.05)  # `stage` turned it off, and then no creaking comes either
    t.con("setblock 10 151 12 pale_oak_log", 0.05)
    t.con("setblock 10 152 12 creaking_heart[axis=y,natural=true]", 0.05)
    t.con("setblock 10 153 12 pale_oak_log", 0.05)
    t.con("effect give @a resistance 90 4", 0.05)
    t.con("effect give @a night_vision 90", 0.05)
    t.tp(10.5, 151, 5.5, 0, 0, settle=1.5)
    t.told("by day the heart sleeps", "block 10 152 12 creaking_heart[creaking_heart_state=dormant]", seconds=2)
    mark = t.poll()
    t.con("time set midnight", 0.05)
    t.told("at night it wakes", "block 10 152 12 creaking_heart[creaking_heart_state=awake]", seconds=4)
    f = t.wait(mark, "add", 25, name="creaking")
    if t.check("a creaking comes", f, "none within 25 s"):
        t.con("gamerule spawn_monsters false", 0.05)
        t.con("tp @e[type=creaking] 10.5 151 14.5", 0.05)  # looks count from less than 12 blocks away only
        time.sleep(1)
        t.play(f"con execute as {t.N} at @s facing entity @e[type=creaking,limit=1] eyes run tp @s ~ ~ ~ ~ ~; wait 0.5; shot k9-creaking")
        a = next(iter(wild.mobs(["creaking"])), None)
        time.sleep(1.5)
        b = next(iter(wild.mobs(["creaking"])), None)
        t.check("it stands still while looked at", a and b and math.dist((a["x"], a["z"]), (b["x"], b["z"])) < 0.3, (a and (a["x"], a["z"]), b and (b["x"], b["z"])))
        t.tp(10.5, 151, 5.5, 180, 0, settle=1)
        for _ in range(12):
            time.sleep(1)
            c = next(iter(wild.mobs(["creaking"])), None)
            if c and c["way"] > (b or c)["way"] + 0.5:
                break
        t.check("and walks when not", c and c["way"] > (b or c)["way"] + 0.5, (b and b["way"], c and c["way"]))
        mark = t.poll()
        t.con("setblock 10 152 12 air destroy", 0.1)
        t.check("without its heart it ends", t.wait(mark, "gone", 6, lambda g: "creaking" in g["types"]))
    t.con("effect clear @a", 0.05)


def shriek():
    """A shrieker trodden on four times: three warnings with darkness, then the warden."""
    hands.stage()
    t.con("gamerule spawn_wardens true", 0.05)
    t.con("effect give @a resistance 120 4", 0.05)
    t.con("setblock 10 151 10 sculk_shrieker[can_summon=true]", 0.05)
    begin = t.poll()
    for n in range(1, 5):
        mark, since = t.poll(), time.time()
        t.con(f"tp {t.N} 10.5 151.6 10.5", 0.7)
        t.con(f"tp {t.N} 7.5 151 7.5 -45 0", 0.05)
        t.check(f"it shrieks ({n})", t.wait(mark, "sound", 2, lambda f: "sculk_shrieker.shriek" in str(f.get("name"))) or t.wait(mark, "level", 0.2, event=3007), t.since(mark, "sound")[-3:])
        t.check("the player's sight darkens", t.wait(mark, "effect", 7, effect="darkness"), t.since(mark, "effect"))
        if n < 4:
            t.check("no warden yet", not t.since(begin, "add", name="warden"))
            time.sleep(max(0, 11.5 - (time.time() - since)))
    t.check("the fourth brings the warden", t.wait(mark, "add", 9, name="warden"), "none within 9 s")
    time.sleep(6)
    t.con("effect clear @a darkness", 0.05)
    t.play(f"con execute as {t.N} at @s facing entity @e[type=warden,limit=1] eyes run tp @s ~ ~ ~ ~ ~; wait 0.5; shot l0-warden")
    t.con("kill @e[type=warden]", 0.05)
    t.con("effect clear @a", 0.05)


CHEST, PLAYED = "8:59", "8:1"  # stat type `custom` and its numbers for opened chests and ticks played, from vanilla's registries report


def shown(shot):
    """Opens the statistics screen and gives what the server sends for it."""
    mark = t.poll()
    t.play(f"tap esc; wait 0.8; at 747 277; wait 0.2; click; wait 1.2; shot {shot}; tap esc; wait 0.3; tap esc; wait 0.3")
    f = t.wait(mark, "stats", 2)
    t.need("the server sends the statistics", f)
    return f["all"]


def counts():
    """The statistics screen: an opened chest counts, and still does after leaving and after a restart."""
    hands.stage()
    t.con("setblock 10 151 10 chest", 0.05)
    hands.face(10.5, 151.5, 10.3, at=(10.5, 7.5))
    t.play("click right; wait 0.6; tap esc; wait 0.4")
    first = shown("l1-statistics")
    t.check("the chest is counted", first.get(CHEST, 0) >= 1, first)
    t.check("and the time", first.get(PLAYED, 0) > 0, first)
    t.rc("stop", "client")
    time.sleep(1)
    t.join()
    second = shown("l2-statistics-rejoined")
    t.check("after leaving and joining the chest still counts", second.get(CHEST, 0) == first.get(CHEST), second)
    t.check("and the time goes on", second.get(PLAYED, 0) > first.get(PLAYED, 0), (first.get(PLAYED), second.get(PLAYED)))
    t.bounce()
    third = shown("l3-statistics-restarted")
    t.check("after a restart the chest still counts", third.get(CHEST, 0) == first.get(CHEST), third)
    t.check("and the time still goes on", third.get(PLAYED, 0) > second.get(PLAYED, 0), (second.get(PLAYED), third.get(PLAYED)))
