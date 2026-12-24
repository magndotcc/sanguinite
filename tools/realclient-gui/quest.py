"""Scenes that go the whole way as a player does: from a bed to the End, the dragon to its end by hand, the gateway and home; and scenes
about a bundle's choice, signs out of templates, clouds and thrown things as the client gets them, and named mobs over a restart, for
scenes.py (`t` is that module). They need DIR/names.json."""
import gzip, math, os, re, struct, time
import battle, hands, journeys, realms, wild

t = None
END = "in minecraft:the_end"
IN_END = f"execute {END}"
GEAR = {"head": "netherite_helmet", "chest": "netherite_chestplate", "legs": "netherite_leggings", "feet": "netherite_boots"}


# ---- the End, from a bed and back to it

def journey():
    """Sleeps in a bed, walks into the End, kills the dragon by bow and sword, takes the gateway, sees the credits and wakes at the bed.
    In a world whose dragon still lives. The End is crossed by command, and the dragon is told when to land; nothing else is given but gear."""
    hands.stage()
    t.con("difficulty normal", 0.05)
    realms.make_bed(3)
    t.con("time set 14000", 0.6)
    t.tp(3.5, 151, 10.5, 0, 38)
    mark = t.poll()
    t.play("click right; wait 1; shot q0-bed")
    t.check("the player lies in bed", t.wait(mark, "pose", 1, pose=t.SLEEPING), realms.chats(mark)[-2:])
    t.wait(mark, "pose", 9, lambda f: f["pose"] != t.SLEEPING)
    t.con(f"kill {t.N}")
    if t.check("the player dies", t.wait(mark, "died", 3, who=t.me())):
        time.sleep(1.5)
        t.respawn()
        p = t.last("put")
        t.check("and wakes at the bed", math.dist((p["x"], p["z"]), (3.5, 12.5)) < 4 and abs(p["y"] - 151) < 2, p)
    portal_room()
    t.con(f"clear {t.N}", 0.1)
    for slot, item in GEAR.items():
        t.con(f"item replace entity {t.N} armor.{slot} with {item}[enchantments={{protection:4,feather_falling:4}}]" if slot == "feet" else f"item replace entity {t.N} armor.{slot} with {item}[enchantments={{protection:4}}]", 0.05)
    for item, n in (("netherite_sword[enchantments={sharpness:5}]", 1), ("bow[enchantments={power:5}]", 1), ("arrow", 64), ("ender_pearl", 16)):
        t.con(f"give {t.N} {item} {n}", 0.2)
    t.con(f"effect give {t.N} regeneration 600 3", 0.05)
    t.tp(10.5, 151, 14.5, 180, 0)
    begin = t.poll()
    t.play("down w; wait 0.1; down space; wait 1.3; up w space")
    t.need("a jump into the portal leads to the End", t.wait(begin, "respawn", 12, lambda f: f["dim"].endswith("the_end")))
    time.sleep(3)
    t.play("shot q1-arrived")
    t.need("the dragon is there", t.wait(begin, "add", 20, name="ender_dragon"))
    t.con(f"{IN_END} positioned 20 0 0 positioned over motion_blocking run tp {t.N} ~ ~1 ~ 90 -15", 3)
    crystals()
    fight()


def portal_room():
    frames = [(x, 8, "south") for x in (9, 10, 11)] + [(x, 12, "north") for x in (9, 10, 11)] + [(8, z, "east") for z in (9, 10, 11)] + [(12, z, "west") for z in (9, 10, 11)]
    for x, z, way in frames:
        t.con(f"setblock {x} 151 {z} end_portal_frame[facing={way},eye=true]", 0.03)
    t.con("setblock 10 151 12 end_portal_frame[facing=north,eye=false]", 0.05)
    t.con("fill 9 150 9 11 150 11 stone", 0.05)
    hands.get("ender_eye")
    hands.face(10.5, 151.8, 12.5, at=(10.5, 14.5))
    t.play("click right; wait 0.6")
    t.need("the last eye opens the portal", t.ask("block 10 151 10 end_portal"))


def crystals():
    """Shoots the crystals from beside their pillars. Those behind bars, or missed three times, go by command, and are told of."""
    t.hold("bow")
    left = 0
    for c in [m for m in wild.mobs(["end_crystal"]) if m["y"] > 72]:
        far, mark = math.hypot(c["x"], c["z"]), t.poll()
        for _ in range(2):
            t.con(f"effect give {t.N} resistance 6 4", 0.02)
            journeys.facing((c["x"], c["y"] + 1.4, c["z"]), (c["x"] * (1 - 14 / far), c["z"] * (1 - 14 / far)), math.floor(c["y"]))
            t.play("hold right; wait 1.2; release right; wait 0.7")
            if t.wait(mark, "gone", 0.3, lambda f: c["id"] in f["ids"]):
                break
        else:
            left += 1
    t.check("most crystals fall to the bow", left <= 4, f"{left} left")  # two stand behind bars
    print(f"        {left} crystals went by command", flush=True)
    t.con("kill @e[type=end_crystal]", 0.1)


def fight():
    """Sword at the head while it sits, till it dies. Only blows of the client's own mouse."""
    t.hold("netherite_sword")
    begin, end, blows, last = t.poll(), time.time() + 300, 0, 200.0
    while time.time() < end and not any("ender_dragon" in f["types"] for f in t.since(begin, "gone")) and last > 0:
        try:
            journeys.lands()
            for _ in range(5):
                d = journeys.beast()
                if d["phase"] not in (5, 6, 7) or d["hp"] <= 0:
                    break
                head, _, way, _ = journeys.parts(d)
                t.con(f"effect give {t.N} resistance 3 4", 0.02)
                journeys.facing(head, (head[0] + 2.2 * way[0], head[2] + 2.2 * way[1]), math.floor(head[1] - 1.2), 0.25)
                t.play("click; wait 0.45")
                blows += 1
                last = d["hp"]
        except t.Broken:
            break
        dying = t.since(begin, "boss", op=2)
        if dying and dying[-1]["left"] <= 0:
            break
        if blows == 5:
            t.rc("shot", "q2-fight")
    bars = [f["left"] for f in t.since(begin, "boss", op=2)]
    t.need("the player's own blows kill the dragon", bars and bars[-1] <= 0, f"{blows} blows, bar at {bars[-3:]}")
    print(f"        {blows} blows", flush=True)
    t.play("wait 4; shot q3-dying")
    t.check("it dissolves", t.wait(begin, "gone", 60, lambda f: "ender_dragon" in f["types"]))
    y = next((y for y in range(50, 80) if t.ask_or_none(f"block 1 {y} 0 end_portal", END)), None)
    t.need("the exit portal opens", y)
    t.told("the egg is on top", f"block 0 {y + 4} 0 dragon_egg", END)
    t.told("the kill is the player's", f"entity @a[name={t.N},advancements={{minecraft:end/kill_dragon=true}}]")
    t.con(f"{IN_END} run tp {t.N} 8.5 {y + 3} 0.5 90 0", 0.8)
    t.con(f"{IN_END} run setblock 8 {y + 2} 0 obsidian", 0.05)
    t.con(f"{IN_END} run tp {t.N} 8.5 {y + 3} 0.5 90 0", 0.8)
    t.play("shot q4-portal-and-egg")
    egg(y + 4)
    outer()
    credits(y)


def egg(y):
    """A click makes the egg jump elsewhere."""
    t.con(f"{IN_END} run setblock 2 {y - 1} 0 obsidian", 0.05)
    t.con(f"{IN_END} run tp {t.N} 2.5 {y} 0.5 90 25", 0.6)
    t.play("click right; wait 0.6; shot q5-egg-gone")
    t.check("a clicked egg goes elsewhere", t.ask(f"block 0 {y} 0 dragon_egg", END) is False)


def outer():
    """Through the gateway by a pearl, as players do it: to an outer island."""
    ring = [(math.floor(96 * math.cos(2 * (-math.pi + math.pi / 20 * k))), math.floor(96 * math.sin(2 * (-math.pi + math.pi / 20 * k)))) for k in range(20)]
    at = next(((x, z) for x, z in ring if t.ask_or_none(f"block {x} 75 {z} end_gateway", END)), None)
    if not t.check("a gateway stands", at):
        return
    x, z = at
    far = math.hypot(x, z)
    sx, sz = x + 0.5 - 5 * x / far, z + 0.5 - 5 * z / far
    t.con(f"clear {t.N} ender_pearl", 0.1)
    t.give("ender_pearl", 4)
    t.hold("ender_pearl")
    journeys.facing((x + 0.5, 75.6, z + 0.5), (sx, sz), 74, 1.5)
    t.play("shot q6-gateway")
    mark = t.poll()
    t.play("click right; wait 1")
    f = t.wait(mark, "put", 15, lambda f: math.hypot(f["x"], f["z"]) > 500)
    if not t.check("a pearl brings the player to the outer islands", f, t.since(mark, "put")[-2:]):
        return
    time.sleep(4)
    t.play("shot q7-outer-island")
    t.told("there is ground to stand on", "block ~ ~-1 ~ end_stone", f"as {t.N} at @s")


def credits(y):
    """Into the exit portal on foot; the credits roll, and the way home ends at the bed."""
    t.con(f"{IN_END} run tp {t.N} 3.5 {y + 1} 0.5 90 0", 3)
    mark = t.poll()
    t.play("down w; wait 0.6; up w; wait 0.5")
    t.check("the credits come", t.wait(mark, "game", 5, event=4), t.last("at"))
    t.play("wait 5; shot q8-poem; down space; wait 12; up space; shot q9-credits; tap esc; wait 1.5")
    t.check("and lead home", t.wait(mark, "respawn", 5, lambda f: f["dim"].endswith("overworld")))
    p = t.wait(mark, "put", 5)
    time.sleep(3)
    p = t.last("put")
    t.check("to the bed", p and math.dist((p["x"], p["z"]), (3.5, 12.5)) < 4, p)
    t.play("shot r0-home")


# ---- a bundle's choice

def chosen():
    """Our own bot chooses in a bundle and uses it: the third kind comes out, not the first."""
    hands.stage()
    t.with_second()
    t.bot("stand")
    for choice, want in ((2, "coal"), (1, "emerald"), (-1, "diamond")):
        t.con("kill @e[type=item]", 0.05)
        t.con("clear Second", 0.05)
        t.con("tp Second 10.5 151 10.5 0 0", 0.2)
        t.con('item replace entity Second hotbar.0 with bundle[bundle_contents=[{id:"minecraft:diamond",count:3},{id:"minecraft:emerald",count:3},{id:"minecraft:coal",count:3}]]', 0.3)
        t.bot(f"bundle 36 {choice}")
        time.sleep(0.8)
        said = t.con("execute as @e[type=item] run data get entity @s Item", 0.2)
        got = re.findall(r'id: "minecraft:(\w+)"', said)
        t.check(f"with {choice} chosen {want} comes first", got[:1] == [want], got)
    t.con("kill @e[type=item]", 0.05)


# ---- signs out of templates

def nbt(v):
    """(type, bytes) of a value: int, str, list or dict; ("b", n) is a byte."""
    if isinstance(v, tuple):
        return 1, struct.pack(">b", v[1])
    if isinstance(v, int):
        return 3, struct.pack(">i", v)
    if isinstance(v, str):
        return 8, struct.pack(">H", len(v)) + v.encode()
    if isinstance(v, list):
        parts = [nbt(x) for x in v]
        return 9, struct.pack(">bi", parts[0][0] if parts else 0, len(parts)) + b"".join(p for _, p in parts)
    return 10, b"".join(struct.pack(">bH", k_, len(k)) + k.encode() + p for k, (k_, p) in ((k, nbt(x)) for k, x in v.items())) + b"\0"


def template(orders):
    """A sign on a stone, with a jigsaw of the name `tour:start` under it."""
    line = {"text": "Hi ", "extra": [{"selector": "@p"}, {"text": " "}, {"score": {"name": "@p", "objective": "tour"}}]}
    blank = {"text": ""}
    sign = {"id": "minecraft:sign", "allow_op_features": ("b", orders), "is_waxed": ("b", 0),
            "front_text": {"messages": [line, blank, blank, blank], "color": "black", "has_glowing_text": ("b", 0)}}
    jigsaw = {"id": "minecraft:jigsaw", "name": "tour:start", "target": "minecraft:empty", "pool": "minecraft:empty", "final_state": "minecraft:gold_block", "joint": "rollable"}
    root = {"DataVersion": 5141, "size": [1, 2, 1], "entities": [],
            "palette": [{"id": "minecraft:jigsaw", "properties": {"orientation": "down_south"}}, {"id": "minecraft:oak_sign", "properties": {"rotation": "8", "waterlogged": "false"}}],
            "blocks": [{"pos": [0, 0, 0], "state": 0, "nbt": jigsaw}, {"pos": [0, 1, 0], "state": 1, "nbt": sign}]}
    return gzip.compress(b"\x0a\0\0" + nbt(root)[1])


def carved():
    """Signs of a data pack's template with a player's name and score: by /place template, /place jigsaw and a jigsaw's button."""
    hands.stage("creative")
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"],
                     "data/tour/worldgen/template_pool/signs.json": {"fallback": "minecraft:empty", "elements": [{"weight": 1, "element": {
                         "element_type": "minecraft:single_pool_element", "location": "tour:sign", "processors": "minecraft:empty", "projection": "rigid"}}]}})
    for name, orders in (("sign", 1), ("plain", 0)):
        path = f"{t.RUN}/world/datapacks/tour/data/tour/structure/{name}.nbt"
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as f:
            f.write(template(orders))
    t.bounce()  # pools are read when the server starts
    hands.stage("creative")
    t.con(f"op {t.N}", 0.1)
    t.con("scoreboard objectives add tour dummy", 0.05)
    t.con(f"scoreboard players set {t.N} tour 246", 0.1)
    t.tp(10.5, 151, 7.5, 0, 20)
    t.con("setblock 13 150 11 jigsaw[orientation=up_south]{name:\"minecraft:x\",target:\"tour:start\",pool:\"tour:signs\",final_state:\"minecraft:stone\",joint:\"rollable\"}", 0.1)
    mark = t.poll()
    print("       ", t.con("place template tour:sign 7 151 11", 0.6).strip()[-110:])
    print("       ", t.con("place template tour:plain 5 151 11", 0.6).strip()[-110:])
    print("       ", t.con("place jigsaw tour:signs tour:start 1 10 151 11", 0.8).strip()[-110:], flush=True)
    t.con("setblock 13 152 8 air", 0.05)
    hands.face(13.5, 151, 11.5, at=(13.5, 9.2))
    t.play("click right; wait 0.8; at 366 405; wait 0.2; click; wait 0.3; at 860 405; wait 0.2; click; wait 1.2")
    t.tp(9.5, 151, 7.5, 0, 12, settle=0.8)
    t.play("shot r1-signs")
    t.tp(11.5, 151, 13.7, 180, 15, settle=0.8)  # a jigsaw turns its pieces: these two look the other way
    t.play("shot r2-signs-behind")
    for x, y, by, want in ((7, 152, "/place template", True), (5, 152, "/place template without the right to it", False), (10, 151, "/place jigsaw", True), (13, 151, "the jigsaw's button", True)):  # a pool's piece stands one deeper
        said = t.con(f"data get block {x} {y} 11 front_text", 0.2)
        t.check(f"a sign by {by} {'shows' if want else 'does not show'} name and score", "messages" in said and ("246" in said and t.N in said.split("block data")[-1]) == want, re.sub(r"\s+", " ", said)[-240:])
        sent = [f for f in t.since(mark, "tile") if (f["x"], f["y"], f["z"]) == (x, y, 11)]
        t.check(f"the client is sent the text of the one by {by}", sent and ("246" in sent[-1]["text"]) == want, [f["text"][:80] for f in sent])


# ---- clouds and thrown things

POTION = "potion_contents:{potion:\"minecraft:strong_healing\"}"
SHOWN = {  # what is summoned, and the numbers of the data the client needs to show it, from vanilla's classes
    "area_effect_cloud": ('{Radius:1.5f,Duration:900,WaitTime:0,' + POTION + '}', 10),
    "splash_potion": ('{NoGravity:1b,Item:{id:"minecraft:splash_potion",count:1,components:{"minecraft:' + POTION + '}}}', 8),
    "lingering_potion": ('{NoGravity:1b,Item:{id:"minecraft:lingering_potion",count:1,components:{"minecraft:' + POTION + '}}}', 8),
    "arrow": ('{NoGravity:1b,inGround:0b,item:{id:"minecraft:tipped_arrow",count:1,components:{"minecraft:' + POTION + '}}}', 11),
    "firework_rocket": ('{LifeTime:200,FireworksItem:{id:"minecraft:firework_rocket",count:1,components:{"minecraft:fireworks":{explosions:[{shape:"star",colors:[I;16711680,65280],fade_colors:[I;255],has_trail:1b,has_twinkle:1b}]}}}}', 8),
}
SHOWN = {k: (v.replace('"minecraft:potion_contents:', '"minecraft:potion_contents":'), n) for k, (v, n) in SHOWN.items()}


def shown():
    """Clouds, thrown potions, dragon's breath, tipped arrows and firework stars as the client gets them: a picture and the data of each."""
    hands.stage()
    if t.second:  # the other player would stand in the picture
        t.bot("quit")
        t.second = None
    t.con("tick freeze", 0.05)
    try:
        for k, (kind, (data, number)) in enumerate(SHOWN.items()):
            hands.face(10.5, 152.3 if k else 151.2, 10.5, at=(10.5, 7.5))
            t.con(f"summon {kind} 10.5 {152.3 if k else 151.1} 10.5 {data}", 0.1)
            t.con("tick step 3", 0.5)
            m = next(iter(wild.mobs([kind])), None)
            t.play(f"wait 0.4; shot s{k}-{kind}")
            if t.check(f"the client gets a {kind}", m):
                got = {**m["data"], **m.get("raw", {})}
                print("       ", kind, got, flush=True)
                t.check(f"with what it is made of ({number})", str(number) in got, sorted(got))
            t.con(f"kill @e[type={kind}]", 0.05)
            t.con("tick step 2", 0.2)
    finally:
        t.con("tick unfreeze", 0.1)
    # and in motion
    hands.face(10.5, 151, 12.5, at=(10.5, 7.5))
    for k, (what, data) in enumerate((("splash_potion", SHOWN["splash_potion"][0]), ("lingering_potion", SHOWN["lingering_potion"][0]), ("dragon_fireball", "{acceleration_power:0.0d}"))):
        mark = t.poll()
        t.con(f"summon {what} 10.5 154 12.5 " + data.replace("{", "{Motion:[0.0,-0.6,0.0],", 1).replace("NoGravity:1b,", ""), 0.05)
        t.play(f"wait 0.75; shot s{5 + k}-{what}-bursts; wait 1.5; shot s{5 + k}-{what}-after")
        print("       ", what, "level events", [f["event"] for f in t.since(mark, "level")], "clouds", len(t.since(mark, "add", name="area_effect_cloud")), flush=True)
        t.con("kill @e[type=!player]", 0.1)
    t.con('summon firework_rocket 10.5 153 14.5 ' + SHOWN["firework_rocket"][0].replace("LifeTime:200", "LifeTime:6"), 0.05)
    mark = t.poll()
    t.play("look 0 -20; wait 0.35; shot s8-star; wait 0.25; shot s9-star-later")
    t.check("the rocket bursts at the client", t.wait(mark, "event", 2, event=17), t.since(mark, "event")[-3:])


# ---- named mobs over a restart

NAMED = ("cow", "pig", "sheep", "chicken", "wolf", "cat", "horse", "villager", "zombie", "skeleton", "iron_golem", "axolotl", "bee", "creeper", "rabbit")


def named():
    """Named mobs, saved, stopped and started; then as many new ones beside them, whose numbers may be the old ones' again. All stay."""
    hands.stage()
    t.con("gamerule spawn_mobs false", 0.05)
    for k, kind in enumerate(NAMED):
        helmet = ',equipment:{head:{id:"minecraft:stone",count:1}}' if kind in ("zombie", "skeleton") else ""
        t.con(f'summon {kind} {4 + k % 5 * 3}.5 151 {9 + k // 5 * 3}.5 {{NoAI:1b,PersistenceRequired:1b,CustomNameVisible:1b,CustomName:"Old {k}"{helmet}}}', 0.05)
    t.tp(10.5, 156, 1.5, 0, 35, settle=1)
    before = {m["uuid"]: m for m in wild.mobs(list(NAMED))}
    t.need("all stand there", len(before) == len(NAMED), len(before))
    t.con("fill 10 155 1 10 155 1 glass", 0.05)
    t.play("shot t0-named")
    t.con("save-all flush", 1.5)
    for again in (1, 2):
        t.bounce()
        t.con("gamerule spawn_mobs false", 0.05)
        for k in range(len(NAMED) * 2):
            t.con(f'summon armadillo {2 + k % 10 * 1.7:.1f} 151 {6 if k < 15 else 18}.5 {{NoAI:1b,CustomName:"New {again} {k}"}}', 0.02)
        time.sleep(3)
        t.tp(10.5, 156, 1.5, 0, 35, settle=1.5)
        t.play(f"shot t{again}-named")
        seen = {m["uuid"]: m for m in wild.mobs(list(NAMED))}
        t.check(f"the client still sees every named one ({again})", set(before) == set(seen), [before[u]["type"] for u in before if u not in seen])
        gone = [k for k in range(len(NAMED)) if not t.ask_or_none(f'entity @e[name="Old {k}"]')]
        t.check(f"the server still has every one ({again})", not gone, [NAMED[k] for k in gone])
        n = len(wild.mobs(["armadillo"]))
        t.check(f"and the new ones too ({again})", n == len(NAMED) * 2 * again, n)
    t.con("gamerule spawn_mobs true", 0.05)
    t.con("kill @e[type=!player]", 0.05)


def strangers():
    """Mobs made first thing after a start, before anybody joins and with nothing else loaded; the same made elsewhere, in the same way,
    after the next start; then the old ones are loaded. A server whose random begins alike after every start gives both the same UUIDs,
    and refuses the old ones. Nothing may stay force-loaded over a restart: what lives there would draw from the same random."""
    hands.stage()
    t.con("gamerule spawn_mobs false", 0.05)
    old, new = 400, 700
    for x in (old, new):
        t.con(f"gamemode spectator {t.N}", 0.05)
        t.con(f"tp {t.N} {x}.5 156 8.5 0 35", 5)
        t.con(f"fill {x - 2} 150 0 {x + 18} 150 20 stone", 0.1)
        t.con("kill @e[type=!player]", 0.3)
    t.con("forceload remove all", 0.05)
    t.con(f"tp {t.N} 10.5 156 -3.5 0 30", 3)
    t.con("kill @e[type=!player]", 0.3)

    def make(name, x):
        """Kinds, order and data are the same each time, and all come in one tick."""
        t.con(f"forceload add {x} 0 {x + 16} 16", 0.05)
        t.ask_or_none("loaded %d 151 14" % (x + 14), seconds=15)
        time.sleep(0.3)
        lines = []
        for k, kind in enumerate(NAMED):
            helmet = ',equipment:{head:{id:"minecraft:stone",count:1}}' if kind in ("zombie", "skeleton") else ""  # else the sun burns them
            lines.append(f'summon {kind} {x + 1 + k % 5 * 3}.5 151 {4 + k // 5 * 3}.5 {{NoAI:1b,PersistenceRequired:1b,CustomNameVisible:1b,CustomName:"{name} {k}"{helmet}}}')
        t.con("\n".join(lines), 0.5)

    def ids(name):
        said = [re.search(r"\[I; [-\d, ]+\]", t.con(f'data get entity @e[name="{name} {k}",limit=1] UUID', 0.05)) for k in range(len(NAMED))]
        return [m and m[0] for m in said]

    kept = []
    t.bounce(first=lambda: (make("Far", old), kept.extend(ids("Far"))))
    t.check("the old ones stand there", all(kept) and len(kept) == len(NAMED), kept)
    t.con("forceload remove all", 1)
    fresh = []
    t.bounce(first=lambda: (make("New", new), fresh.extend(ids("New"))))
    t.check("the new ones stand there", all(fresh) and len(fresh) == len(NAMED), fresh)
    same = len(set(kept) & set(fresh) - {None})
    t.check("no new one has an old one's UUID", not same, f"{same} of {len(NAMED)}: {kept[:2]} {fresh[:2]}")
    t.con(f"tp {t.N} {old + 7}.5 156 -3.5 0 30", 7)
    t.play("shot t4-far")
    seen = [m for m in wild.mobs(list(NAMED)) if "2" in m["data"]]
    t.check("the client sees every old one", len(seen) == len(NAMED), f"{len(seen)} of {len(NAMED)}")
    now = ids("Far")
    t.check("the server has every old one", now == kept, [k for k in range(len(NAMED)) if now[k] != kept[k]])
    refused = [x for x in t.log().splitlines() if "already exists" in x]
    t.check("the server's log refuses nobody", not refused, refused[:2])
    t.con("forceload remove all", 0.05)
    t.con("gamerule spawn_mobs true", 0.05)
    t.con("kill @e[type=!player]", 0.05)
