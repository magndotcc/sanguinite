"""Scenes about maps, raids, the game rule screen, the locator bar, phantoms and other rarer mobs, for scenes.py (`t` is that
module). They need DIR/names.json. The village and the meadow are those of the test world's seed."""
import glob, json, math, re, time
import battle, hands, journeys, realms, wild

t = None
MEADOW = (-529, 66, 73)
OTHER = journeys.OTHER


def join_other(at):
    """The second real client, beside a place; back() must send it away again."""
    out = journeys.other("client", OTHER)
    t.need("the second client joins", t.wait_log(f"{OTHER} joined the game", 60), (out.stdout + out.stderr)[-300:])
    time.sleep(6)
    t.con(f"gamemode creative {OTHER}", 0.05)
    t.con(f"tp {OTHER} {at[0]} {at[1]} {at[2]} 0 0", 2)


def gone_other():
    journeys.other("stop", "client", OTHER)


def number(text):
    m = re.search(r"data: (-?[\d.]+)", text)
    return float(m[1]) if m else None


# ---- maps

def top(x, z):
    """The height of the ground there, by the server."""
    t.con(f"execute positioned {x} 0 {z} positioned over motion_blocking_no_leaves run summon marker ~ ~ ~ {{Tags:[\"top\"]}}", 0.1)
    m = re.search(r"data: (-?[\d.]+)d", t.con("data get entity @e[tag=top,limit=1] Pos[1]", 0.05))
    t.con("kill @e[tag=top]", 0.05)
    if not m:
        raise t.Missing(f"no height at {x} {z}")
    return round(float(m[1]))


def maps():
    """Draws a map by hand in the meadow, puts it in a frame, makes it bigger and locks it at the table."""
    hands.items()
    t.con(f"clear {t.N}", 0.1)  # the proxy reads an inventory only as far as the first item with much data, such as a treasure map
    t.con("kill @e[type=!player]", 0.05)
    t.con("time set noon", 0.05)
    t.con(f"gamemode creative {t.N}", 0.05)
    x, _, z = MEADOW
    t.con(f"tp {t.N} {x} 120 {z}", 5)
    y = top(x, z)
    t.con(f"gamemode survival {t.N}", 0.05)
    hands.get("map")
    t.tp(x + 0.5, y, z + 0.5, 0, -80, settle=1)  # at the sky: a click at a frame or a table would be taken by that
    mark = t.poll()
    t.play("click right; wait 0.8; shot g0-drawn; look 0 0; wait 0.3")
    t.need("an empty map becomes a map", t.have("filled_map") == 1 and not t.have("map"), t.inventory())
    f = t.wait(mark, "map", 3, lambda f: f.get("drawn"))
    t.need("the client is sent a drawing", f, t.since(mark, "map")[:2])
    time.sleep(5)
    drawn = t.since(mark, "map", id=f["id"])
    marks = [m for f in drawn for m in f.get("marks", [])]
    t.check("the whole of it is drawn", sum(f.get("drawn", 0) for f in drawn) > 10000, sum(f.get("drawn", 0) for f in drawn))
    t.check("in several colours", max(f.get("colours", 0) for f in drawn) > 4)
    t.check("the player is on it", any(m[0] == "player" for m in marks), marks[:3])
    t.play("look 0 50; wait 0.6; shot e0-map-in-hand; look 0 -50")
    mark = t.poll()
    t.con(f"tp {t.N} {x + 20.5} {y + 1} {z + 0.5} 0 0", 1.5)
    t.check("the mark follows the player", t.since(mark, "map", id=f["id"]) and any(m[0] == "player" and m[1] != marks[0][1] for g in t.since(mark, "map") for m in g.get("marks", [])), t.since(mark, "map")[-2:])

    # in a frame
    t.con(f"tp {t.N} {x + 0.5} {y} {z + 0.5} 0 0", 0.5)
    t.con(f"fill {x - 2} {y} {z + 3} {x + 2} {y + 3} {z + 3} oak_planks", 0.05)
    t.con(f"fill {x - 2} {y} {z - 1} {x + 2} {y + 3} {z + 2} air", 0.05)
    t.con(f"fill {x - 2} {y - 1} {z - 1} {x + 2} {y - 1} {z + 2} stone", 0.05)
    t.con(f"summon item_frame {x} {y + 1} {z + 2} {{Facing:2b}}", 0.3)
    hands.face(x + 0.5, y + 1.5, z + 2.95, at=(x + 0.5, z + 0.5), feet=y)
    t.hold("filled_map")
    mark = t.poll()
    t.play("click right; wait 1")
    t.told("the frame takes the map", f"items entity @e[type=item_frame,x={x},y={y},z={z},distance=..8] contents filled_map")
    t.check("it is sent for the frame", t.wait(mark, "map", 3, id=f["id"]), t.since(mark, "map"))
    t.play("shot e1-map-in-frame")
    t.con(f"give {t.N} filled_map[map_id={f['id']}]", 1)
    seen = t.wait(mark, "map", 3, lambda g: any(m[0] == "frame" for m in g.get("marks", [])))
    t.check("a second copy shows the frame's place", seen, t.since(mark, "map")[-1:])

    # at the table: bigger, then locked
    t.con(f"setblock {x + 1} {y} {z + 2} cartography_table", 0.05)
    for item, shot, better, what in (("paper", "e2-bigger", lambda g: g["scale"] == 1, "bigger by paper"), ("glass_pane", "e3-locked", lambda g: g["locked"], "locked by glass")):
        t.give(item, 1)
        hands.face(x + 1.5, y + 0.9, z + 2.3, at=(x + 1.5, z + 0.5), feet=y)
        t.con(f"item replace entity {t.N} weapon.offhand with air", 0.05)
        mark = t.poll()
        t.play("click right; wait 0.7")
        if not t.check("the table opens", t.wait(mark, "open", 1)):
            return
        for thing in ("filled_map", item):
            t.play(f"at {480 + 36 * t.slot(thing)} 494; wait 0.2; down shift; wait 0.1; click; wait 0.1; up shift; wait 0.3")
        t.play(f"shot {shot}; at 770 288; wait 0.2; down shift; wait 0.1; click; wait 0.1; up shift; wait 0.4; tap esc; wait 0.5")
        t.check(f"a map is made {what}", t.wait(mark, "map", 4, better), [(g["id"], g["scale"], g["locked"]) for g in t.since(mark, "map")[-3:]])
        t.con(f"clear {t.N} {item}", 0.05)


def shared():
    """After `maps`: two real players hold the same map and see each other on it."""
    journeys.room()
    hands.items()
    x, _, z = MEADOW
    t.con(f"gamemode creative {t.N}", 0.05)
    t.con(f"tp {t.N} {x + 0.5} 75 {z - 5.5}", 3)
    y = top(x, z - 6)
    t.con(f"clear {t.N}", 0.1)
    hands.get("map")
    t.tp(x + 0.5, y, z - 5.5, 0, 0, settle=0.5)
    t.con(f"gamemode survival {t.N}", 0.3)  # in creative the empty map stays in the hand
    mark = t.poll()
    t.play("click right; wait 0.8")
    f = t.wait(mark, "map", 3, lambda f: f.get("drawn"))
    t.need("a map is drawn", f)
    try:
        join_other((x + 10, y + 3, z - 5))
        mark = t.poll()
        t.con(f"item replace entity {OTHER} weapon.mainhand with filled_map[map_id={f['id']}]", 2.5)
        two = t.wait(mark, "map", 3, lambda g: sum(m[0] == "player" for m in g.get("marks", [])) == 2, id=f["id"])
        t.check("both players are on it", two, t.since(mark, "map")[-1:])
        t.play("look 0 50; wait 0.5; shot e4-first-map; look 0 -50")
        journeys.other("play", "look 0 50; wait 0.5; shot e5-second-map")
        mark = t.poll()
        t.con(f"tp {OTHER} {x + 40} {y + 8} {z - 5}", 2)
        t.check("the other's mark moves", t.wait(mark, "map", 2, lambda g: g.get("marks"), id=f["id"]), "no new marks")
    finally:
        gone_other()


def treasure():
    """A treasure map out of a shipwreck's chest; its cross is where the chest is buried."""
    hands.items()
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"clear {t.N}", 0.1)
    t.tp(-529, 110, 73, settle=2)
    said = t.con(f"execute at {t.N} run locate structure buried_treasure", 6)
    m = re.search(r"at \[(-?\d+), \S+, (-?\d+)\]", said)
    t.need("the server finds a buried treasure", m, said[-160:])
    x, z = int(m[1]), int(m[2])
    t.con(f"gamemode creative {t.N}", 0.05)
    mark = t.poll()
    before = time.time()
    t.con(f"execute at {t.N} run loot give {t.N} loot chests/shipwreck_map", 0.1)
    t.need("a map comes out of the chest", t.wait(mark, "item", 12, id=t.ITEM["buried_treasure_map"]), t.inventory())
    print(f"        the map took {time.time() - before:.1f} s", flush=True)
    t.hold("buried_treasure_map")
    f = t.wait(mark, "map", 5, lambda f: any(k[0] == "red_x" for k in f.get("marks", [])))
    t.need("it has a red cross", f, t.since(mark, "map")[:3])
    t.play("look 0 50; wait 0.6; shot e6-treasure-map")
    cross, size = next(k for k in f["marks"] if k[0] == "red_x"), 1 << f["scale"]
    # the middle of the map that holds the place, then half a map pixel is one step of a mark
    middle = lambda v: math.floor((v + 64) / (128 * size)) * 128 * size + 64 * size - 64
    at = [middle(v) + c / 2 * size for v, c in ((x, cross[1]), (z, cross[2]))]
    t.check("the cross is at the treasure", max(abs(at[0] - x), abs(at[1] - z)) <= 9 + size, f"cross at {at}, treasure at {x} {z}, scale {f['scale']}")
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"tp {t.N} {x} 90 {z}", 4)
    chests = [(cx, y, cz) for cx in {x, (x >> 4) * 16 + 9} for cz in {z, (z >> 4) * 16 + 9} for y in range(30, 80) if t.ask_or_none(f"block {cx} {y} {cz} chest")]
    if t.check("a chest is buried there", chests, f"none in the column at {x} {z}"):
        cx, y, cz = chests[0]
        t.told("still unopened (in a new world)", f"data block {cx} {y} {cz} LootTable")
        t.con(f"fill {cx} {y + 1} {cz} {cx} {y + 12} {cz} air replace", 0.05)
        t.con(f"fill {cx} {y + 1} {cz - 2} {cx} {y + 3} {cz} air", 0.05)
        t.con(f"setblock {cx} {y} {cz - 2} stone", 0.05)
        t.con(f"gamemode creative {t.N}", 0.05)
        hands.face(cx + 0.5, y + 0.7, cz + 0.5, at=(cx + 0.5, cz - 1.5), feet=y + 1)
        mark = t.poll()
        t.play("click right; wait 0.8; shot e7-treasure; tap esc; wait 0.4")
        t.check("its chest holds a heart of the sea", t.wait(mark, "box", 2, id=t.ITEM["heart_of_the_sea"]), t.since(mark, "box")[:4])


# ---- a raid

VILLAGE = (-952, 100, 184)


def raid():
    """From bad omen to victory in a real village, on easy: three waves. The raiders are struck down in the player's name."""
    hands.items()
    t.con("difficulty easy", 0.05)
    t.con("gamerule raids true", 0.05)
    t.con("gamerule spawn_monsters true", 0.05)
    t.con("time set noon", 0.05)
    t.con(f"gamemode creative {t.N}", 0.05)
    t.con(f"tp {t.N} {VILLAGE[0]} {VILLAGE[1] + 10} {VILLAGE[2]} 0 40", 6)
    y = top(VILLAGE[0], VILLAGE[2])
    t.tp(VILLAGE[0] + 0.5, y, VILLAGE[2] + 0.5, 0, 5, settle=1)
    t.play("tap space; wait 0.08; tap space; wait 0.1; down space; wait 0.8; up space")
    begin = t.poll()
    t.con(f"effect give {t.N} bad_omen 6000 0", 0.1)
    t.need("bad omen becomes raid omen in the village", t.wait(begin, "effect", 10, effect="raid_omen"), t.since(begin, "effect"))
    t.play("shot f0-raid-omen")
    bar = t.wait(begin, "boss", 45, lambda f: f["op"] == 0 and "raid" in f.get("name", ""))
    t.need("the raid begins, with its bar", bar, t.since(begin, "boss")[:3])
    kinds = ["pillager", "vindicator", "ravager", "witch", "evoker"]
    raiders = lambda: [m for m in wild.mobs(kinds) if m["born"] >= bar["t"]]  # a witch may live near by
    waves, end, hero = [], time.time() + 170, None
    while time.time() < end and not hero:
        mark = t.poll()
        got = t.wait(mark, "add", 1, lambda f: f["name"] in kinds) or raiders()
        if got:
            time.sleep(4 if waves else 9)  # lets the first wave come nearer
            there = raiders()
            waves.append(sorted(m["type"] for m in there))
            if len(waves) == 1:
                walked = [round(m["way"], 1) for m in there]
                t.check("raiders come for the village", any(w > 6 for w in walked), walked)
                p = t.last("put")
                t.play(f"con execute as {t.N} at @s facing entity @e[type=pillager,limit=1,sort=nearest] eyes run tp @s ~ ~ ~ ~ ~; wait 0.3; shot f1-wave")
                t.check("the horn is heard", [f for f in t.since(begin, "sound") if "raid.horn" in str(f.get("name"))], "no event.raid.horn")
            left = len([f for f in t.since(mark, "boss") if f["op"] == 2])
            t.con(f"execute as @e[type=#raiders] run damage @s 1000 minecraft:player_attack by {t.N}", 1.5)
            t.con("kill @e[type=vex]", 0.05)
        hero = t.wait(begin, "effect", 1, effect="hero_of_the_village")
    print(f"        waves {waves}, {t.poll() and len(t.since(begin, 'boss'))} bar packets", flush=True)
    t.check("the bar moves", len([f for f in t.since(begin, "boss") if f["op"] == 2]) > 3)
    t.check("three waves on easy", len(waves) == 3, len(waves))
    t.check("victory makes a hero of the village", hero, "no such effect")
    t.play("wait 1; shot f2-victory")
    t.check("the bar says so", [f for f in t.since(begin, "boss") if "victory" in f.get("name", "")], [f.get("name") for f in t.since(begin, "boss") if "name" in f])
    t.check("and the advancement", [x for x in realms.chats(begin) if "hero_of_the_village" in x or "Hero of the Village" in x], realms.chats(begin)[-3:])
    mark = t.poll()
    t.check("the bar goes", t.wait(begin, "boss", 40, op=1), "still there after 40 s")
    journeys.back()


# ---- the locator bar

def locator():
    """Two real clients on each other's locator bar, near, far and hidden by sneaking; and /waypoint."""
    journeys.room()
    hands.stage("creative")
    t.con("gamerule locator_bar true", 0.05)
    mark = t.poll()
    try:
        join_other((10.5, 151, 18.5))
        f = t.wait(mark, "waypoint", 5, lambda f: f["op"] == 0)
        t.check("the client is told where the other is", f, t.since(mark, "waypoint"))
        t.tp(10.5, 151, 3.5, 0, 0, settle=0.7)
        t.play("shot f4-locator-near")
        said = t.con("waypoint list", 0.3)
        t.check("/waypoint list knows both", t.N in said and OTHER in said, said[-200:])
        t.con(f"waypoint modify {OTHER} color red", 0.6)
        t.play("wait 0.3; shot f5-locator-red")
        mark = t.poll()
        t.con(f"tp {OTHER} 10 200 700", 3)
        far = t.since(mark, "waypoint")
        t.check("far away it is told by chunk or direction", any(f["kind"] in ("chunk", "way") for f in far), far[-3:])
        t.play("shot f6-locator-far")
        journeys.other("play", "shot f7-second-locator")
        mark = t.poll()
        t.con("gamerule locator_bar false", 1)
        t.check("the rule takes it away", t.wait(mark, "waypoint", 2, op=1), t.since(mark, "waypoint"))
    finally:
        t.con("gamerule locator_bar true", 0.05)
        gone_other()


def bar():
    """Mobs on the locator bar: by their range, colour, team and style, near, some chunks off and far; hidden, dead, and after a restart."""
    hands.stage("creative")
    for line in ("gamerule locator_bar true", "gamerule spawn_mobs false", "kill @e[type=!player]", "team add pinks", "team modify pinks color light_purple"):
        t.con(line, 0.05)
    t.tp(10.5, 151, 3.5, 0, 0)
    sends = 'attributes:[{id:"minecraft:waypoint_transmit_range",base:%s}]'
    who = {}

    def make(name, kind, x, z, reach, more=""):
        t.con(f'summon {kind} {x} 151 {z} {{NoAI:1b,NoGravity:1b,PersistenceRequired:1b,Silent:1b,Tags:["{name}"],{sends % reach}{more}}}', 0.15)
        n = [int(v) & 0xffffffff for v in re.findall(r"-?\d+", t.con(f"data get entity {one(name)} UUID", 0.05).split("[I;")[-1].split("]")[0])]
        who[name] = "".join(f"{v:08x}" for v in n)

    one = lambda name: f"@e[tag={name},limit=1]"
    told = lambda mark, name, op, seconds=2.0, **want: t.wait(mark, "waypoint", seconds, lambda f: all(f.get(k) == v for k, v in want.items()), who=who[name], op=op)
    said = lambda mark, name: [{k: v for k, v in f.items() if k not in ("t", "k", "who")} for f in t.since(mark, "waypoint", who=who[name])][-4:]

    mark = t.poll()
    make("near", "cow", 6.5, 12.5, "1000.0")
    t.check("a mob that sends is told by its place", told(mark, "near", 0, kind="place", at=[6, 151, 12], style="minecraft:default"), said(mark, "near"))
    make("mute", "pig", 14.5, 12.5, "0.0")
    make("short", "sheep", 10.5, 16.5, "8.0")
    time.sleep(0.6)
    t.check("one without a range is not told", not t.since(mark, "waypoint", who=who["mute"]), said(mark, "mute"))
    t.check("nor one whose range is too short", not t.since(mark, "waypoint", who=who["short"]), said(mark, "short"))
    t.play("shot l1-one")
    mark = t.poll()
    t.tp(10.5, 151, 10.5, 0, 0)
    t.check("but it is from nearby", told(mark, "short", 0), said(mark, "short"))
    t.tp(10.5, 151, 3.5, 0, 0)
    t.check("and goes when one leaves", told(mark, "short", 1), said(mark, "short"))
    mark = t.poll()
    t.con(f"attribute {one('mute')} minecraft:waypoint_transmit_range base set 500", 0.05)
    t.check("/attribute makes one send", told(mark, "mute", 0), said(mark, "mute"))

    mark = t.poll()
    t.con(f"waypoint modify {one('near')} color hex 12AB34", 0.05)
    t.check("a colour of one's own", told(mark, "near", 0, colour="12ab34"), said(mark, "near"))
    t.con(f"waypoint modify {one('mute')} color red", 0.05)
    t.check("a named colour", told(mark, "mute", 0, colour="ff5555"), said(mark, "mute"))
    t.con(f"waypoint modify {one('mute')} style set minecraft:bowtie", 0.05)
    t.check("another style", told(mark, "mute", 0, style="minecraft:bowtie", colour="ff5555"), said(mark, "mute"))
    t.play("wait 0.3; shot l2-green-and-red-bowtie")
    mark = t.poll()
    t.con(f"team join pinks {one('short')}", 0.05)
    t.con(f"attribute {one('short')} minecraft:waypoint_transmit_range base set 300", 0.05)
    t.check("a team's colour", told(mark, "short", 0, colour="ff55ff"), said(mark, "short"))
    t.play("wait 0.3; shot l3-pink-too")
    said3 = t.con("waypoint list", 0.3)
    t.check("/waypoint list counts them and the player", re.search(r"\b4 waypoint", said3), said3[-200:])
    mark = t.poll()
    t.con(f"waypoint modify {one('mute')} style reset", 0.05)
    t.con(f"waypoint modify {one('mute')} color reset", 0.05)
    t.check("both taken back", t.wait(mark, "waypoint", 2, lambda f: f["style"] == "minecraft:default" and "colour" not in f, who=who["mute"], op=0), said(mark, "mute"))

    mark = t.poll()
    t.con(f"tp {one('near')} 8.5 153 12.5", 0.05)
    t.check("moving is told", t.wait(mark, "waypoint", 2, lambda f: f["op"] in (0, 2) and f.get("at") == [8, 153, 12], who=who["near"]), said(mark, "near"))
    t.con("forceload add 200 0 215 15", 0.05)
    t.con("forceload add 600 0 615 15", 0.05)
    t.ask_or_none("loaded 205 151 5", seconds=15)
    t.ask_or_none("loaded 605 151 5", seconds=15)
    for name, x, kind, at in (("near", 205.5, "chunk", [12, 0]), ("short", 605.5, "way", None)):
        t.con(f"attribute {one(name)} minecraft:waypoint_transmit_range base set 5000", 0.05)
        mark = t.poll()
        t.con(f"tp {one(name)} {x} 151 5.5", 0.05)
        f = told(mark, name, 0, 3, kind=kind)
        t.check(f"{x:.0f} blocks off it is told by its {kind}", f and (at is None or f["at"] == at), said(mark, name))
        if kind == "way" and f:  # east of the player: this far a quarter turn, by vanilla's sum
            dx, dz = 10.5 - x, 3.5 - 5.5
            want = math.atan2(dx, -dz)
            t.check("and the direction is right", abs(f["at"][0] - want) < 0.02, (f["at"], want))
    t.tp(10.5, 151, 3.5, -90, 0)
    t.play("wait 0.3; shot l4-far-ones")
    t.tp(10.5, 151, 3.5, 0, 0)

    mark = t.poll()
    make("masked", "zombie", 10.5, 9.5, "1000.0")
    t.check("a zombie is told", told(mark, "masked", 0), said(mark, "masked"))
    mark = t.poll()
    t.con(f"item replace entity {one('masked')} armor.head with carved_pumpkin", 0.05)
    t.check("a pumpkin on its head hides it", told(mark, "masked", 1), said(mark, "masked"))
    mark = t.poll()
    t.con(f"attribute {t.N} minecraft:waypoint_receive_range base set 5", 0.05)
    t.check("a player who receives only 5 blocks loses the rest", told(mark, "mute", 1), said(mark, "mute"))
    t.con(f"attribute {t.N} minecraft:waypoint_receive_range base reset", 0.05)
    t.check("and gets them back", told(mark, "mute", 0), said(mark, "mute"))
    mark = t.poll()
    t.con(f"kill {one('mute')}", 0.05)
    t.check("a dead one goes", told(mark, "mute", 1, 4), said(mark, "mute"))

    t.con(f"tp {one('near')} 8.5 151 12.5", 0.3)
    mark = t.bounce()
    t.check("after a restart it is told in its colour", told(mark, "near", 0, 10, colour="12ab34"), said(mark, "near"))
    t.check("and the far one by its direction", told(mark, "short", 0, 10, kind="way", colour="ff55ff"), said(mark, "short"))
    t.play("shot l5-after-restart")
    mark = t.poll()
    t.con("gamerule locator_bar false", 0.05)
    t.check("the rule takes them away", told(mark, "near", 1) and told(mark, "short", 1), said(mark, "near"))
    for line in ("gamerule locator_bar true", "gamerule spawn_mobs true", "forceload remove all", "kill @e[type=!player]", "team remove pinks"):
        t.con(line, 0.05)


# ---- rarer mobs

def uuid_of_player():
    m = re.search(r"\[I; ([-\d, ]+)\]", t.con(f"data get entity {t.N} UUID", 0.1))
    if not m:
        raise t.Missing("the server does not say the player's UUID")
    return m[1]


def phantoms():
    """Three nights without sleep bring phantoms; the statistic is written into the player's file while the server is down."""
    hands.stage()
    t.con("gamerule spawn_phantoms true", 0.05)
    t.con("gamerule advance_time false", 0.05)
    t.con("time set midnight", 0.05)
    begin = t.poll()
    t.con("summon phantom 10 158 10", 1)
    bird = t.wait(begin, "add", 2, name="phantom")
    t.need("a phantom can be summoned", bird)
    hurt = t.wait(begin, "hurt", 40, lambda f: f["id"] in t.mine() and f.get("source") == "phantom")
    m = [m for m in wild.mobs(["phantom"])]
    t.check("it flies", m and m[0]["way"] > 5, m and round(m[0]["way"]))
    t.check("and swoops on the player", hurt, "no blow within 40 s")
    t.con("kill @e[type=phantom]", 0.1)
    t.con(f"gamemode creative {t.N}", 0.05)

    def tired():
        for path in glob.glob(f"{t.RUN}/world/**/stats/*.json", recursive=True):
            stats = json.load(open(path))
            stats.setdefault("stats", {}).setdefault("minecraft:custom", {})["minecraft:time_since_rest"] = 200000
            json.dump(stats, open(path, "w"))
    t.bounce(tired)
    time.sleep(2)
    t.con(f"gamemode survival {t.N}", 0.05)
    t.con("difficulty hard", 0.05)
    t.tp(10.5, 151, 10.5, 0, -30)
    mark = t.poll()
    t.con("save-all flush", 1.5)
    awake = [json.load(open(p))["stats"].get("minecraft:custom", {}).get("minecraft:time_since_rest", 0) for p in glob.glob(f"{t.RUN}/world/**/stats/*.json", recursive=True)]
    t.check("the server knows how long they have not slept", max(awake) > 200000, awake)
    t.con("gamerule spawn_monsters true", 0.05)  # without it none come
    came = None
    for _ in range(5):  # one try every 60 to 120 seconds, each with about an even chance
        t.con("tick sprint 2400", 0.1)
        came = came or t.wait(mark, "add", 20, name="phantom")
        if came:
            break
    t.con("tick sprint stop", 0.1)
    t.check("sleepless nights bring phantoms", came, "none in about ten minutes of game time")
    t.play("shot g0-phantoms")
    t.con(f"gamemode creative {t.N}", 0.05)
    t.con("gamerule advance_time true", 0.05)
    t.con("gamerule spawn_monsters false", 0.05)
    t.con("difficulty normal", 0.05)
    t.con("kill @e[type=phantom]", 0.05)


def parrot():
    """A tame parrot settles on the shoulder and leaves it at a jump."""
    hands.stage()
    owner = uuid_of_player()
    t.tp(10.5, 151, 10.5, 0, 0)
    mark = t.poll()
    t.con(f"summon parrot 11.5 151 11.5 {{Owner:[I; {owner}],Variant:1,Sitting:0b}}", 0.1)
    bird = t.wait(mark, "add", 3, name="parrot")
    t.need("the parrot is there", bird)
    # It sits down only when its flight happens to touch its owner, so the owner goes away again and again and it comes after them.
    for turn in range(8):
        gone = t.wait(mark, "gone", 10, lambda f: bird["id"] in f["ids"])
        if gone:
            break
        t.tp(3.5 if turn % 2 == 0 else 17.5, 151, 10.5, 0, 0)
    if not t.check("it settles on the shoulder", gone, f"at {[(round(m['x']), round(m['y']), round(m['z'])) for m in wild.mobs(['parrot'])]} after 80 s"):
        return
    t.play("tap f5; wait 0.5; shot g1-parrot; tap f5; tap f5; wait 0.2")
    mark = t.poll()
    t.play("tap space; wait 1")
    t.check("a jump makes it leave", t.wait(mark, "add", 3, name="parrot"), "it did not come back")


def farmer():
    """A farmer from /summon has offers of its own."""
    hands.stage()
    battle.one("villager", 10.5, 8, '{NoAI:1b,VillagerData:{profession:"minecraft:farmer",level:1,type:"minecraft:plains"}}')
    hands.face(10.5, 152.3, 8, at=(10.5, 6))
    mark = t.poll()
    t.play("click right; wait 0.8; shot g2-farmer")
    f = t.wait(mark, "offers", 1)
    t.check("a fresh farmer has two offers", f and len(f["offers"]) == 2, f)
    t.play("tap esc; wait 0.3")


def wither():
    """Built by hand from its last skull: grows, bursts, shoots, and dies to leave a star."""
    hands.stage("creative")
    t.con("fill 9 151 12 11 153 12 air", 0.05)
    t.con("setblock 10 151 12 soul_sand", 0.05)
    t.con("fill 9 152 12 11 152 12 soul_sand", 0.05)
    for x in (9, 11):
        t.con(f"setblock {x} 153 12 wither_skeleton_skull", 0.05)
    t.give("wither_skeleton_skull", 1)
    t.hold("wither_skeleton_skull")
    begin = t.poll()
    hands.face(10.5, 153, 12.4, at=(10.5, 9.5), feet=152)
    t.con("setblock 10 151 9 stone", 0.05)
    hands.face(10.5, 153, 12.4, at=(10.5, 9.5), feet=152)
    t.play("click right; wait 0.6; shot g3-wither-born")
    born = t.wait(begin, "add", 2, name="wither")
    t.need("the last skull wakes the wither", born, "none came")
    t.check("with its bar", t.wait(begin, "boss", 2, lambda f: f["op"] == 0 and "wither" in f.get("name", "")), t.since(begin, "boss")[:1])
    boom = t.wait(begin, "boom", 16)
    took = (boom["t"] - born["t"]) / 1000 if boom else None
    t.check("it bursts after 11 seconds", boom and 10 < took < 12.5, took)
    t.check("the bar fills meanwhile", len(t.since(begin, "boss", op=2)) > 5)
    t.con(f"gamemode survival {t.N}", 0.05)
    t.con(f"effect give {t.N} resistance 60 4", 0.05)
    mark = t.poll()
    t.check("it shoots skulls", t.wait(mark, "add", 15, name="wither_skull"), "none within 15 s")
    t.play("shot g4-wither")
    t.con(f"damage @e[type=wither,limit=1] 1000 minecraft:player_attack by {t.N}", 0.1)
    t.check("it dies and the bar goes", t.wait(mark, "gone", 5, lambda f: born["id"] in f["ids"]) and t.wait(mark, "boss", 2, op=1))
    t.told("it leaves a nether star", 'entity @e[type=item,nbt={Item:{id:"minecraft:nether_star"}}]')
    t.con("effect clear @a", 0.05)


def spawner():
    """A spawner at work, changed by an egg; and a nest of bees, sheared."""
    hands.stage()
    t.con("setblock 10 151 12 spawner{Delay:20s,MinSpawnDelay:40s,MaxSpawnDelay:60s,SpawnData:{entity:{id:\"minecraft:pig\"}}}", 0.05)
    mark = t.poll()
    t.tp(10.5, 151, 7.5, 0, 10)
    pig = t.wait(mark, "add", 12, name="pig")
    t.check("a spawner makes pigs", pig, "none within 12 s")
    t.play("shot g5-spawner")
    t.con("kill @e[type=pig]", 0.05)
    t.con(f"gamemode creative {t.N}", 0.05)
    hands.get("cow_spawn_egg")
    hands.face(10.5, 151.6, 12, at=(10.5, 9), feet=151)
    t.con("kill @e[type=pig]", 0.05)  # one that stands before the spawner takes the click
    mark = t.poll()
    t.play("click right; wait 0.3; shot g5-changed")
    print("spawner now:", t.con("data get block 10 151 12 SpawnData", 0.1).strip()[-100:], "| a click without effect, or what it makes?")
    t.check("an egg changes what it makes", t.wait(mark, "add", 12, name="cow"), [f["name"] for f in t.since(mark, "add")][:5])
    t.con("setblock 10 151 12 air", 0.05)
    t.con("kill @e[type=!player]", 0.05)


def bees():
    """Bees leave their nest for a flower; shears take the honeycomb and anger them all, as one is still at home."""
    hands.stage()
    t.con("weather clear", 0.05)
    t.con("difficulty normal", 0.05)
    t.con("effect clear @a", 0.05)
    t.con("setblock 10 152 12 oak_log", 0.05)
    t.con("setblock 10 153 12 oak_log", 0.05)
    t.con("setblock 7 151 8 poppy", 0.05)
    bee = '{entity_data:{id:"minecraft:bee"},min_ticks_in_hive:%d,ticks_in_hive:0}'
    mark = t.poll()
    t.con(f"setblock 10 152 11 bee_nest[facing=north,honey_level=5]{{bees:[{bee % 40},{bee % 40},{bee % 99999}]}}", 0.05)
    t.check("bees come out by day", t.wait(mark, "add", 15, name="bee"), "none within 15 s")
    time.sleep(3)
    m = wild.mobs(["bee"])
    t.check("and fly", m and max(b["way"] for b in m) > 2, [round(b["way"], 1) for b in m])
    hands.get("shears")
    hands.face(10.5, 152.5, 11, at=(10.5, 8.5))
    mark = t.poll()
    t.play("click right; wait 0.5; shot g6-bees")
    combs = lambda: t.have("honeycomb") + sum(m["type"] == "item" for m in wild.mobs(["item"]))
    time.sleep(1)
    t.check("shears take three honeycombs", t.have("honeycomb") == 3 or combs(), t.inventory())
    t.told("the nest is empty of honey", "block 10 152 11 bee_nest[honey_level=0]")
    t.check("the bees sting", t.wait(mark, "hurt", 20, lambda f: f["id"] in t.mine() and f.get("source") == "bee"), "no sting within 20 s")
    t.con("kill @e[type=bee]", 0.05)
    t.con("effect clear @a", 0.05)


def windows():
    """What is put by hand into a hopper minecart and a chest boat stays over a restart."""
    hands.stage()
    at = {"hopper_minecart": 6.5, "oak_chest_boat": 13.5}
    for kind, x in at.items():
        battle.one(kind, x, 8.5)

    def opened(kind, shot):
        hands.face(at[kind], 151.4, 8.5, at=(at[kind], 6.4))
        mark = t.poll()
        t.play(f"down shift; wait 0.2; click right; wait 0.7; up shift; shot {shot}")
        return mark if t.wait(mark, "open", 0.5) else None

    held = {}
    for kind, item, n, y in (("hopper_minecart", "coal", 9, 461), ("oak_chest_boat", "bread", 12, 508)):
        t.con(f"clear {t.N}", 0.2)
        t.give(item, n)
        if not t.check(f"the {kind} opens its window", opened(kind, f"h0-{kind}")):
            continue
        t.play(f"at {480 + 36 * t.slot(item)} {y}; wait 0.2; down shift; wait 0.1; click; wait 0.1; up shift; wait 0.4; shot h1-{kind}; tap esc; wait 0.4")
        if t.check(f"{item} goes into it", t.ask_or_none(f"items entity {t.N} container.* {item}") is False, "the player still has it"):
            held[kind] = (item, n)
    t.bounce()
    time.sleep(3)
    for kind, (item, n) in held.items():
        mark = opened(kind, f"h2-{kind}-after")
        t.check(f"the {kind} still has its {item}", mark and t.wait(mark, "box", 1, id=t.ITEM[item], n=n), mark and t.since(mark, "box")[:3])
        t.play("tap esc; wait 0.4")


def switcher():
    """F3+F4 changes the game mode."""
    hands.stage()
    t.con(f"op {t.N}", 0.3)
    t.con(f"gamemode survival {t.N}", 0.3)
    for k in range(1, 3):
        mark = t.poll()
        t.play(f"down f3; wait 0.1; tap f4; wait 0.3; {'tap f4; wait 0.3; ' * (k - 1)}shot h4-switcher{k}; up f3; wait 0.6")
        asked = t.since(mark, "asksmode")
        t.check(f"the client asks for a mode ({k})", asked)
        if asked:
            mode = ("survival", "creative", "adventure", "spectator")[asked[-1]["mode"]]
            t.told(f"the server gives {mode}", f"entity @a[name={t.N},gamemode={mode}]", seconds=1)
    t.con(f"gamemode survival {t.N}", 0.05)


def rules():
    """The game rule screen and the difficulty, changed with the mouse through Esc, World Options."""
    hands.stage("creative")
    t.con(f"op {t.N}", 0.3)
    for line in ("difficulty normal", "gamerule show_death_messages true", "gamerule random_tick_speed 3"):
        t.con(line, 0.1)
    mark = t.poll()
    t.play("tap esc; wait 0.8; at 747 372; wait 0.2; click; wait 0.8; at 797 160; wait 0.2; click; wait 1")
    f = t.wait(mark, "rules", 2)
    t.need("the client gets the rules", f and len(f["rules"]) > 40 and f["rules"].get("random_tick_speed") == "3", f and len(f["rules"]))
    t.play("at 810 355; wait 0.2; click; wait 0.3; shot h5-rules; at 640 66; click; text random tick; wait 0.5; shot h6-search")
    t.play("at 810 162; wait 0.2; click; wait 0.1; tap ctrl+a; tap backspace; text 7; wait 0.3; shot h7-number; at 482 672; wait 0.2; click; wait 0.8")
    t.play("at 462 160; wait 0.2; click; wait 0.3; shot h8-difficulty; at 482 672; wait 0.2; click; wait 1; shot h9-applied; tap esc; wait 0.3")
    t.check("the client sends the rules", t.wait(mark, "setsrule", 1))
    for rule, want in (("show_death_messages", "false"), ("random_tick_speed", "7")):
        said = t.con(f"gamerule {rule}", 0.2)
        t.check(f"the server has {rule} {want}", said.rstrip().endswith(want), said[-90:])
    said = t.con("difficulty", 0.2)
    t.check("the server has the difficulty hard", "Hard" in said, said[-90:])
    for line in ("difficulty normal", "gamerule show_death_messages true", "gamerule random_tick_speed 3"):
        t.con(line, 0.1)


def packed():
    """A dialog out of a data pack, shown by its name and out of the pause screen."""
    hands.items()
    t.con(f"op {t.N}", 0.1)
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"],
                     "data/tour/dialog/hello.json": {"type": "minecraft:notice", "title": "Out of a pack", "body": {"type": "minecraft:plain_message", "contents": "PACKED"}},
                     "data/minecraft/tags/dialog/pause_screen_additions.json": {"values": ["tour:hello"]}})
    t.bounce()  # dialogs are read when the server starts
    t.con(f"op {t.N}", 0.1)
    mark = t.poll()
    said = t.con(f"dialog show {t.N} tour:hello", 0.5)
    t.check("a dialog of a pack is shown", t.wait(mark, "dialog", 1), said[-160:])
    t.play("shot i0-packed; tap esc; wait 0.3; tap esc; wait 0.8; shot i1-pause; tap esc; wait 0.3")
