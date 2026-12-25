"""Scenes about living things and data packs, for scenes.py (`t` is that module). They need DIR/names.json, see names.py.
The places belong to seed 1234."""
import collections, json, math, os, time

t = None
MEADOW, VILLAGE = (-529, 66, 73), (-952, 100, 184)
ANIMALS = "cow pig sheep chicken horse donkey rabbit wolf cat fox goat llama".split()
UNDEAD = ("zombie", "skeleton", "zombie_villager")  # husks and the like stand the sun


def mobs(kinds=None):
    mark = t.poll()
    t.rc("ask", "mobs")
    f = t.wait(mark, "mobs", 5)
    if not f:
        raise t.Broken("the proxy did not answer")
    if f["all"] and not isinstance(f["all"][0]["type"], str):
        raise t.Broken("DIR/names.json is missing, see names.py")
    return [m for m in f["all"] if not kinds or m["type"] in kinds]


def watch(place, mode="spectator"):
    t.con(f"gamemode {mode} {t.N}")
    t.tp(*place, 0, 30, settle=5)


def lively(what, seen):
    """What holds for every kind: some walk, none faster than its legs, and bodies look where they go."""
    moved = [m for m in seen if m["way"] > 1]
    t.check(f"{what} walk about", len(moved) >= max(1, len(seen) // 5), f"{len(moved)} of {len(seen)} moved")
    fast = [(m["type"], round(m["fastest"], 2)) for m in seen if m["fastest"] > 1.2]
    t.check(f"no {what} leap along", not fast, fast[:4])


def heard(what, mark, seconds, names):
    f = t.wait(mark, "sound", seconds, lambda f: any(f"entity.{n}." in str(f["name"]) for n in names))
    t.check(f"{what} are heard", f, f"no sound of them in {seconds} s; heard: {sorted({f['name'] for f in t.since(mark, 'sound')})[:5]}")


def wild():
    t.con("time set 1000")
    watch(MEADOW)
    mark = t.poll()
    time.sleep(12)
    seen = mobs(ANIMALS)
    kinds = collections.Counter(m["type"] for m in seen)
    if not t.check("animals live here", len(kinds) >= 3, dict(kinds)):
        return
    lively("animals", seen)
    near = max(seen, key=lambda m: sum(math.dist((m["x"], m["z"]), (o["x"], o["z"])) < 12 for o in seen))
    t.tp(round(near["x"], 1), round(near["y"] + 2, 1), round(near["z"], 1), 0, 40)
    t.play("shot 40-animals")
    heard("animals", mark, 25, ANIMALS)


def village():
    t.con("time set 1500")
    watch(VILLAGE)
    time.sleep(15)
    folk = mobs(["villager"])
    if not t.check("villagers live here", len(folk) >= 5, f"{len(folk)} of them"):
        return
    lively("villagers", folk)
    t.check("some have a profession", [m for m in folk if m["data"].get("19", [0, 0])[1] not in (0, 12)], [m["data"].get("19") for m in folk][:6])
    t.check("a golem or a cat is with them", mobs(["iron_golem", "cat"]))
    m = min(folk, key=lambda m: math.dist((m["x"], m["z"]), VILLAGE[::2]))
    mark = t.poll()
    t.tp(round(m["x"], 1), round(m["y"] + 2, 1), round(m["z"], 1), 0, 40)
    t.play("shot 41-village")
    heard("villagers", mark, 25, ["villager"])


def night():
    """Monsters come at night, hurt and kill without breaking the client, and the undead burn at dawn."""
    t.clean("creative")
    for a in ("-40 150 -40 0 150 59", "1 150 -40 59 150 59"):
        t.con(f"fill {a} grass_block")
    t.con("difficulty normal")
    t.con("gamerule spawn_monsters true")
    t.con("time set 14000")
    t.tp(8.5, 151, 8.5)
    up = lambda: [m for m in mobs() if m["y"] > 149 and m["type"] in UNDEAD + ("creeper", "spider", "witch", "enderman")]
    end = time.time() + 40
    while time.time() < end and len({m["type"] for m in up()}) < 3:
        time.sleep(3)
    came = up()
    kinds = collections.Counter(m["type"] for m in came)
    t.check("monsters come at night", len(kinds) >= 3, dict(kinds))
    bows = [m for m in came if m["type"] == "skeleton"]
    t.check("skeletons carry bows", all("bow" in m["wears"].values() for m in bows), [m["wears"] for m in bows][:3])
    mark = t.poll()
    t.con(f"gamemode survival {t.N}")
    hurt = t.wait(mark, "hurt", 25, lambda f: f["id"] in t.mine() and f.get("source"))
    t.check("they attack the player", hurt, "no damage by a mob in 25 s")
    died = hurt and t.wait(mark, "died", 25)
    t.play("shot 42-night")
    left = t.wait(mark, "left", 1)
    if not t.check("the client stays connected", not left, "it left, see game-*/debug/disconnect-*"):
        t.rc("stop", "client")
        t.join()
    if died:
        t.check("the death names the killer", "entity.minecraft" in died["text"] or "death.attack" in died["text"], died["text"])
        t.home()
    t.con(f"gamemode creative {t.N}")
    t.tp(8.5, 151, 8.5, settle=3)
    mark = t.poll()
    t.con("time set 500")
    time.sleep(14)
    burned = {f["id"] for f in t.since(mark, "burns")}
    undead = [m for m in mobs(UNDEAD) if m["y"] > 149 and "head" not in m["wears"] and "5" not in m["wears"]]
    t.check("the undead burn at dawn", burned and all(m["data"].get("0", 0) & 1 or m["id"] in burned for m in undead), f"{len(burned)} burned, not: {[m['type'] for m in undead if m['id'] not in burned][:5]}")
    t.check("others do not", not [m for m in mobs(["creeper", "spider"]) if m["id"] in burned])
    t.con("gamerule spawn_monsters false")


def melee(wanted=12):
    """Lets monsters hit the player again and again, some with a sword they picked up: the client has to stay, and arms have to swing."""
    t.clean("creative")
    for a in ("-40 150 -40 0 150 59", "1 150 -40 59 150 59"):
        t.con(f"fill {a} grass_block", 0.05)
    for c in ("difficulty hard", "gamerule spawn_monsters true", "gamerule mob_griefing false", "gamerule immediate_respawn true", "gamerule respawn_radius 0", "setworldspawn 8 151 8", "time set 14000"):
        t.con(c, 0.05)
    t.give("iron_sword")
    for _ in range(6):
        t.con(f"give {t.N} iron_sword", 0.05)
    t.tp(8.5, 151, 8.5, settle=22)
    t.con("gamerule mob_griefing true", 0.05)  # without it no mob picks anything up
    for x in (6.5, 10.5):
        t.con(f"summon zombie {x} 151 10.5 {{CanPickUpLoot:1b}}", 0.05)
    time.sleep(0.5)
    near = sorted(mobs(["zombie"]), key=lambda m: math.dist((m["x"], m["z"]), (8, 8)))
    for k, m in enumerate([m for m in near if m["y"] > 149][:6]):
        t.tp(round(m["x"], 1), 151, round(m["z"], 1), 0, 80, settle=0.2)
        t.play(f"tap {k + 1}; wait 0.1; tap q; wait 0.2")
    t.tp(8.5, 151, 8.5, 0, 0, settle=2)
    t.con("gamerule mob_griefing false", 0.05)
    begin = t.poll()
    t.con(f"gamemode survival {t.N}")
    end, shots = time.time() + 70, 0
    hits = lambda: [f for f in t.since(begin, "hurt") if f["id"] in t.mine() and f.get("by") == "mob_attack"]
    swings = lambda: [f for f in t.since(begin, "swing") if f.get("type") != "player"]
    deaths = lambda: len(t.since(begin, "died"))
    while time.time() < end and not t.since(begin, "left") and not (len(hits()) >= wanted and deaths() >= 2 and any(f.get("holds") for f in swings())):
        mark = t.poll()
        if t.wait(mark, "swing", 3, lambda f: f.get("type") != "player") and shots < 8:
            t.rc("shot", f"44-swing{shots}")
            shots += 1
    lives = deaths()
    t.check("the client stays connected", not t.since(begin, "left"), "it left, see game-*/debug/disconnect-*")
    t.check(f"hit {wanted} times by hand", len(hits()) >= wanted, f"{len(hits())} hits: {collections.Counter(f.get('source') for f in hits())}")
    t.check("two deaths and back", lives >= 2 and len(t.since(begin, "respawn")) >= lives - 1, f"{lives} deaths, {len(t.since(begin, 'respawn'))} respawns")
    kinds = collections.Counter((f.get("type"), f.get("holds")) for f in swings())
    t.check("each hit comes with a swing", len(swings()) >= len(hits()) * 0.8, f"{len(swings())} swings for {len(hits())} hits")
    t.check("one of them holds something", any(f.get("holds") for f in swings()), dict(kinds))
    wrong = [f for f in t.since(begin, "animate") if f["action"] == 0 and f.get("type") != "player"]
    t.check("no mob is told to wake up", not wrong, wrong[:2])
    print(f"        {len(hits())} hits, {lives} deaths, swings {dict(kinds)}, packets {sorted({f['rest'] for f in swings()})}")
    for c in ("gamerule spawn_monsters false", "gamerule mob_griefing true", "difficulty peaceful", "time set noon"):
        t.con(c, 0.05)
    time.sleep(2)  # the monsters go, and who is dead comes back
    for c in ("gamerule immediate_respawn false", "difficulty normal"):
        t.con(c, 0.05)


def roam(seconds=60):
    """A minute's run over land nobody has seen: the chunks have to be there before the player, and the server must not pull them back."""
    t.con("time set 1000")
    t.con(f"gamemode creative {t.N}")
    t.tp(*MEADOW, 180, 0, settle=6)
    t.play("shot 45-roam-begin")
    begin, end, yaw, lifted = t.poll(), time.time() + seconds, 180, 0
    path, lost, late = [(MEADOW[0], MEADOW[2])], 0, []
    while time.time() < end and not t.since(begin, "left"):
        t.play("down w; wait 0.1; down ctrl space; wait 2.5; up w ctrl space")
        p = t.last("at")
        # Three chunks ahead of the player.
        x, z = p["x"] - 48 * math.sin(math.radians(yaw)), p["z"] + 48 * math.cos(math.radians(yaw))
        mark = t.poll()
        t.rc("ask", f"cell {int(x)} {int(p['y'])} {int(z)}")
        cell = t.wait(mark, "cell", 3)
        if not cell or cell.get("missing"):
            late.append((int(x) >> 4, int(z) >> 4))
        if math.dist(path[-1], (p["x"], p["z"])) < 4:  # a tree or a wall: turn
            yaw, lost = (yaw + 65) % 360, lost + 1
            t.play("look 65 0")
            if lost % 3 == 0:  # in a cave or a pit: up to the surface
                t.con(f"execute at {t.N} positioned over motion_blocking run tp {t.N} ~ ~2 ~", 0.05)
                lifted += 1
        path.append((p["x"], p["z"]))
    t.play("wait 1; shot 46-roam-end")
    way = sum(math.dist(a, b) for a, b in zip(path, path[1:]))
    seen = {(int(x) >> 4, int(z) >> 4) for x, z in path}
    pulled = len(t.since(begin, "put")) - lifted
    t.check("the client stays connected", not t.since(begin, "left"))
    t.check("got far", way > 150, f"{way:.0f} blocks in {seconds} s, turned {lost} times")
    t.check("chunks ahead are there in time", not late, f"{len(late)} times not: {late[:4]}")
    t.check("never pulled back", pulled <= 0, f"{pulled} times")
    p = t.last("at")
    t.told("server agrees where", f"entity @a[name={t.N},x={p['x']},y={p['y']},z={p['z']},distance=..0.5]")
    print(f"        {way:.0f} blocks through {len(seen)}+ chunks, turned {lost} times")


def herd():
    """The same animals and villagers, by their UUIDs, are there after two restarts."""
    watch(VILLAGE)
    time.sleep(4)
    kinds = ANIMALS + ["villager", "iron_golem"]
    mark = t.poll()
    before = {m["uuid"]: m for m in mobs(kinds)}
    t.need("there are some to keep", len(before) >= 5, len(before))
    for _ in range(2):
        t.bounce()
        time.sleep(8)
    after = {m["uuid"]: m for m in mobs(kinds)}
    lost = [m["type"] for u, m in before.items() if u not in after]
    dead = len(t.since(mark, "event", event=t.DEATH))  # cats hunt rabbits, and a smith's lava takes villagers
    t.check("they are still there after two restarts", len(lost) <= dead + len(before) // 20, f"{len(lost)} of {len(before)} gone, {dead} seen dying: {collections.Counter(lost)}")
    t.check("none came twice", len(after) <= len(before) + 3, f"{len(before)} before, {len(after)} after")
    way = {u: math.dist((m["x"], m["z"]), (after[u]["x"], after[u]["z"])) for u, m in before.items() if u in after}
    far = [(before[u]["type"], round(d), "had walked " + str(round(after[u]["way"]))) for u, d in way.items() if d > 25]
    # a villager on its way to work, bell or bed may go further in this minute, but only on foot
    t.check("near where they were", len(far) <= 2 and all(k == "villager" and d < 60 for k, d, _ in far), far)
    if far:
        print("        far walks:", far)
    jobs = lambda all_: {u: m["data"].get("19", [0, 0])[1] for u, m in all_.items() if m["type"] == "villager" and m["data"].get("19", [0, 0])[1]}
    a, b = jobs(before), jobs(after)
    t.check("villagers keep their profession", all(b.get(u) == j for u, j in a.items() if u in after), f"{a} -> {b}")


PACK = {
    "pack.mcmeta": {"pack": {"description": "tour", "min_format": 129, "max_format": 129}},
    "data/tour/tags/block/gems.json": {"values": ["minecraft:gold_block"]},
    "data/tour/recipe/gift.json": {"type": "minecraft:crafting_shapeless", "ingredients": ["minecraft:gold_block"], "result": {"id": "minecraft:diamond", "count": 3}},
    "data/minecraft/loot_table/blocks/dirt.json": {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:diamond"}]}]},
    "data/tour/function/hello.mcfunction": "say HELLO1\nsetblock 5 151 10 gold_block\n",
}


def write_pack(files):
    for path, body in files.items():
        path = f"{t.RUN}/world/datapacks/tour/{path}"
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w") as f:
            f.write(body if isinstance(body, str) else json.dumps(body))


def reload():
    """A small data pack put into the running world: function, tag, recipe and loot table, then a changed function."""
    t.clean()
    write_pack(PACK)
    said = t.con("reload", 2.5)
    t.check("reload finds the pack", "tour" in t.con("datapack list enabled", 0.5), said.strip()[-200:])
    said = t.con("function tour:hello", 0.8)
    t.check("its function runs", "HELLO1" in said, said.strip()[-200:])
    t.told("its tag counts", "block 5 151 10 #tour:gems")
    t.give("gold_block")
    t.con("setblock 8 151 10 crafting_table")
    t.tp(8.5, 151, 12.5, 180, 30)
    x = 497 + 35.6 * t.slot("gold_block")
    mark = t.poll()
    t.play(f"click right; wait 0.8; at {x:.0f} 496; click; wait 0.2; at 576 279; click; wait 0.5; shot 43-recipe; tap esc; wait 0.3")
    made = t.wait(mark, "box", 1, at=0, id=t.ITEM["diamond"])
    t.check("its recipe works in the client", made and made["n"] == 3, "nothing in the result slot")
    t.con("gamerule random_tick_speed 0", 0.05)  # else the grass beside may spread to it first, and that drops dirt
    t.con("setblock 8 150 10 dirt")
    t.con("setblock 8 151 10 air")
    t.tp(8.5, 151, 12.5, 180, 45)
    mark = t.poll()
    t.play("hold left; wait 1.6; release left; wait 0.4")
    t.told("dirt is dug", "block 8 150 10 air")
    t.con("gamerule random_tick_speed 3", 0.05)
    new = {f["id"] for f in t.since(mark, "add")}
    fell = [m["data"].get("8", {}).get("id") for m in mobs(["item"]) if m["id"] in new]
    t.check("its loot table drops a diamond", fell == [t.ITEM["diamond"]], f"items that fell: {fell}")
    write_pack({"data/tour/function/hello.mcfunction": "say HELLO2\n"})
    t.con("reload", 2.5)
    t.check("a second reload takes the changed function", "HELLO2" in t.con("function tour:hello", 0.8))
    write_pack({"data/tour/recipe/gift.json": "{ broken"})
    said = t.con("reload", 2.5)
    t.check("a broken file does not stop the server", "HELLO2" in t.con("function tour:hello", 0.8), said.strip()[-200:])
    os.remove(f"{t.RUN}/world/datapacks/tour/data/tour/recipe/gift.json")
    t.con("fill 8 150 10 8 150 10 grass_block")
