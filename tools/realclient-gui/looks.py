"""How thrown, shot and lingering things look, made as a player makes them: in flight, stuck, bursting, changed under the eyes and after their
chunk was away. The data is judged here by vanilla's colours; whether the picture is right a person must see (shots/v*.png)."""
import re, time
import hands, wild

t = None  # scenes.py sets this
COLOUR = {"strong_healing": "f82423", "night_vision": "c2ff66", "swiftness": "33ebff", "poison": "87a363"}
EFFECT, BREATH, FLAME, SOUL = "1c", "0f", "28", "33"  # numbers of particles, in hex: entity_effect, dragon_breath, flame, soul_fire_flame
LIQUID = '"minecraft:potion_contents":{potion:"minecraft:%s"}'
STAR = '{shape:"%s",colors:[I;%d],fade_colors:[I;%d],has_trail:%db,has_twinkle:%db}'


def ready(at=(10.5, 7.5), look=(10.5, 152.6, 13.5)):
    hands.stage("creative")
    if t.second:  # the other player would stand in the picture
        t.bot("quit")
        t.second = None
    t.con("gamerule mob_griefing false", 0.05)
    t.con("gamerule spawn_mobs false", 0.05)
    t.con("kill @e[type=!player]", 0.1)
    hands.face(*look, at=at)


def one(kind):
    m = next(iter(wild.mobs([kind])), None)
    return m and {**m["data"], **m.get("raw", {}), "id": m["id"]}


def particle(name, kind, want):
    """The particle a cloud has by the last word the client got."""
    got = one(kind)
    said = str((got or {}).get("10")).partition(":")[2]
    t.check(name, said.startswith(want), said[:16] or got)


def bottles():
    """1: splash and lingering potions in flight, from the hand and from a dispenser."""
    ready()
    for k, (item, potion) in enumerate((("splash_potion", "strong_healing"), ("splash_potion", "night_vision"), ("lingering_potion", "swiftness"))):
        t.con(f"clear {t.N}", 0.1)
        hands.get(item + '[potion_contents={potion:"minecraft:%s"}]' % potion)
        for who in ("hand", "dispenser"):
            if who == "dispenser":
                t.con(f'setblock 10 152 14 dispenser[facing=north]{{Items:[{{Slot:0b,id:"minecraft:{item}",count:1,components:{{{LIQUID % potion}}}}}]}}', 0.1)
            t.con("tick freeze", 0.1)
            if who == "hand":
                t.play("click right; wait 0.2")
            else:
                t.con("setblock 10 153 14 redstone_block", 0.1)
                t.con("tick step 5", 0.4)
            t.con("tick step 2", 0.3)
            got = one(item)
            t.play(f"shot v1-{k}-{who}")
            want = "3601" + {"strong_healing": "19", "night_vision": "04", "swiftness": "0d"}[potion]  # potion_contents, there is one, its number
            t.check(f"{potion} {item} from the {who} is told with its potion", got and want in str(got.get("8")), got)
            t.con("kill @e[type=!player]", 0.05)
            t.con("tick unfreeze", 0.1)
        t.con("fill 10 152 14 10 153 14 air", 0.1)


def clouds():
    """2 to 4: a thrown potion's cloud till it is gone, dragon's breath, a creeper's, and one with a particle of its own that changes."""
    ready()
    hands.get('lingering_potion[potion_contents={potion:"minecraft:swiftness"}]')
    mark = t.poll()
    t.play("look 0 10; click right")
    f = t.wait(mark, "add", 4, name="area_effect_cloud")
    if t.check("the bottle leaves a cloud", f):
        time.sleep(1)
        particle("in the potion's colour", "area_effect_cloud", EFFECT + "ff" + COLOUR["swiftness"])
        wide, start = [], time.time()
        t.play("shot v2-cloud-new")
        while time.time() < start + 36:
            c = one("area_effect_cloud")
            if not c:
                break
            wide.append(c.get("8"))
            if len(wide) == 18:
                t.play("shot v2-cloud-later")
            time.sleep(1)
        wide = [w for w in wide if w is not None]
        t.check("it shrinks", len(wide) > 5 and wide[-1] < wide[0] - 1 and wide == sorted(wide, reverse=True), wide)
        t.check("and goes away", t.wait(mark, "gone", 2, lambda g: f["id"] in g["ids"]), f"{time.time() - start:.0f} s")
    for name, summon, want in (("dragon's breath", "dragon_fireball 10.5 154 14.5 {Motion:[0.0,-0.6,0.0],acceleration_power:0.0d}", BREATH),
                               ("a creeper's poison", 'creeper 10.5 151 14.5 {ignited:1b,Fuse:1,active_effects:[{id:"minecraft:poison",duration:600,amplifier:0}]}', EFFECT + "ff" + COLOUR["poison"])):
        mark = t.poll()
        t.con("summon " + summon, 0.05)
        if t.check(f"{name}: a cloud", t.wait(mark, "add", 4, name="area_effect_cloud")):
            time.sleep(2)
            t.play(f"shot v3-{name.split()[-1]}")
            particle(f"{name}: its particle", "area_effect_cloud", want)
        t.con("kill @e[type=!player]", 0.3)
    t.con('summon area_effect_cloud 10.5 151 14.5 {Duration:400,Radius:3f,custom_particle:{type:"minecraft:flame"}}', 1.2)
    t.play("shot v4-flame")
    particle("a cloud of flames", "area_effect_cloud", FLAME)
    t.con('data merge entity @e[type=area_effect_cloud,limit=1] {custom_particle:{type:"minecraft:soul_fire_flame"}}', 2)
    t.play("shot v4-soul")
    particle("changed while one looks", "area_effect_cloud", SOUL)
    t.con("kill @e[type=!player]", 0.1)


def signed(rgb):
    return int("ff" + rgb, 16) - 2 ** 32


def leave_and_return():
    """Till the chunk was unloaded, by the server's word."""
    t.con("forceload remove all", 0.05)
    t.con(f"tp {t.N} 1000.5 200 1000.5", 1)
    end = time.time() + 25
    while t.ask_or_none("loaded 10 151 14") and time.time() < end:
        time.sleep(0.5)
    t.check("the chunk was away", not t.ask_or_none("loaded 10 151 14"), "still loaded after 25 s")


def tipped():
    """5: tipped arrows in flight, stuck and after the chunk was away; a plain one has no colour."""
    ready()
    for item in ('tipped_arrow[potion_contents={potion:"minecraft:swiftness"}]', "arrow"):
        name = item.split("[")[0]
        t.con(f"clear {t.N}", 0.1)
        t.con("kill @e[type=!player]", 0.1)
        t.con(f"give {t.N} {item} 5", 0.2)
        hands.get("bow")
        hands.face(10.5, 151, 13.5, at=(10.5, 7.5))
        fine = (lambda c: c == signed(COLOUR["swiftness"])) if name == "tipped_arrow" else (lambda c: c in (None, -1))
        t.play("hold right; wait 1.2")
        t.con("tick freeze", 0.05)
        t.play("release right; wait 0.2")
        t.con("tick step 1", 0.4)
        t.play(f"shot v5-{name}-flies")
        got = one("arrow")
        t.check(f"{name} in flight", got and fine(got.get("11")), got)
        t.con("tick unfreeze", 2)
        t.play(f"shot v5-{name}-stuck")
        got = one("arrow")
        t.check(f"{name} in the ground", got and got.get("10") in (True, 1) and fine(got.get("11")), got)
        leave_and_return()
        hands.face(10.5, 151, 13.5, at=(10.5, 7.5), settle=5)
        t.play(f"shot v5-{name}-again")
        got = one("arrow")
        t.check(f"{name} after the chunk was away", got and fine(got.get("11")), got)


def rockets():
    """6: rockets and their stars, and what looks like its item, also after the chunk was away."""
    ready()
    stars = (("small_ball", 0xff0000, 0xff0000, 0, 0), ("large_ball", 0x00ff00, 0x00ff00, 0, 0), ("star", 0x3355ff, 0xffff00, 1, 0), ("creeper", 0xff00ff, 0xff00ff, 0, 1), ("burst", 0xffffff, 0xff8800, 1, 1))
    t.con("time set midnight", 0.05)
    for shape, a, b, trail, twinkle in stars:
        hands.face(10.5, 163, 24.5, at=(10.5, 4.5), settle=0.6)
        mark = t.poll()
        t.con(f'summon firework_rocket 10.5 160 24.5 {{LifeTime:4,FireworksItem:{{id:"minecraft:firework_rocket",count:1,components:{{"minecraft:fireworks":{{explosions:[{STAR % (shape, a, b, trail, twinkle)}]}}}}}}}}', 0.02)
        f = t.wait(mark, "event", 2, event=17)
        t.play(f"wait 0.3; shot v6-{shape}")
        t.check(f"{shape} bursts", f)
        time.sleep(1.5)
    t.con("time set noon", 0.05)
    row = (("snowball", ""), ("egg", ""), ("ender_pearl", ""), ("eye_of_ender", ""), ("splash_potion", 'Item:{id:"minecraft:splash_potion",count:1,components:{%s}},' % (LIQUID % "strong_healing")),
           ("firework_rocket", 'LifeTime:2000,FireworksItem:{id:"minecraft:firework_rocket",count:1},'))
    t.con("tick freeze", 0.05)
    try:
        for k, (kind, data) in enumerate(row):
            t.con(f"summon {kind} {13 - k}.0 152.4 11.5 {{{data}NoGravity:1b}}", 0.05)
        for when in ("before", "again"):
            hands.face(10.5, 152.4, 11.5, at=(10.5, 7.5), settle=1 if when == "before" else 5)
            t.con("tick step 1", 0.5)
            t.play(f"shot v7-row-{when}")
            there = [kind for kind, _ in row if one(kind)]
            t.check(f"all six are there, {when}", len(there) == len(row), there)
            if when == "before":
                leave_and_return()
    finally:
        t.con("tick unfreeze", 0.05)
    t.con("kill @e[type=!player]", 0.1)
    for item in ("snowball", "egg", "ender_pearl", "ender_eye", "firework_rocket"):  # and from the hand
        t.con(f"clear {t.N}", 0.1)
        hands.get(item)
        hands.face(10.5, 151.0 if item == "firework_rocket" else 152.6, 9.5 if item == "firework_rocket" else 13.5, at=(10.5, 7.5))
        t.con("tick freeze", 0.05)
        t.play("click right; wait 0.2")
        t.con("tick step 2", 0.4)
        kind = "eye_of_ender" if item == "ender_eye" else item
        t.check(f"{item} from the hand", one(kind), "nothing came")
        t.play(f"shot v8-{item}")
        t.con("kill @e[type=!player]", 0.05)
        t.con("tick unfreeze", 0.05)
    t.con("gamerule spawn_mobs true", 0.05)
    t.con("gamerule mob_griefing true", 0.05)
