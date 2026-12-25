"""What must outlive a restart, another level or a death: grudges, thrown things, pets, the player's own data; and `/reload` for structure files
and for whoever is in another level. For scenes.py (`t` is that module)."""
import gzip, math, os, re, struct, time
import explore, hands, journeys, returns, seldom, wild

t = None
NETHER = returns.NETHER


def state(path):
    """A part of the player's data by the server, or nothing."""
    said = t.con(f"data get entity {t.N} {path}", 0.12)
    return said.partition("entity data:")[2].strip()


def nbt(tag):
    """A compound as a gzipped file; {name: value} with int, str, list and dict is all that is needed."""
    def kind(v):
        return {int: 3, str: 8, list: 9, dict: 10}[type(v)]

    def body(v):
        if isinstance(v, int):
            return struct.pack(">i", v)
        if isinstance(v, str):
            return struct.pack(">H", len(v)) + v.encode()
        if isinstance(v, list):
            return struct.pack(">bi", kind(v[0]) if v else 0, len(v)) + b"".join(map(body, v))
        return b"".join(struct.pack(">b", kind(x)) + body(k) + body(x) for k, x in v.items()) + b"\0"
    return gzip.compress(b"\x0a\0\0" + body(tag))


def pillar(block):
    """A template of three such blocks upon each other."""
    return nbt({"DataVersion": 5141, "size": [1, 3, 1], "palette": [{"id": block}], "blocks": [{"pos": [0, y, 0], "state": 0} for y in range(3)], "entities": []})


def rebuilt():
    """Structure files put there or changed while the server runs: `/reload` finds them, in a pack and in the world's own folder."""
    seldom.begin()
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"]})
    t.con("reload", 2)
    t.con('datapack enable "file/tour"', 1.5)
    places = {"tour:pillar": f"{t.RUN}/world/datapacks/tour/data/tour/structure/pillar.nbt", "minecraft:tour_own": f"{t.RUN}/world/generated/minecraft/structure/tour_own.nbt"}
    for name, path in places.items():
        said = t.con(f"place template {name} 10 151 10", 0.3)
        t.check(f"{name}: is not there at first", t.ask_or_none("block 10 151 10 air"), said.strip()[-120:])
        os.makedirs(os.path.dirname(path), exist_ok=True)
    for block in ("gold_block", "diamond_block"):
        for path in places.values():
            with open(path, "wb") as f:
                f.write(pillar(f"minecraft:{block}"))
        t.con("reload", 3)
        for name in places:
            t.con("fill 10 151 10 10 153 10 air", 0.1)
            mark = t.poll()
            said = t.con(f"place template {name} 10 151 10", 0.6)
            t.told(f"{name}: is placed with {block} after /reload", f"block 10 153 10 {block}", note=said.strip()[-140:])
            t.check(f"{name}: and the client sees it", t.since(mark, "laid") or t.since(mark, "crumbs") or t.sent(10, 153, 10), "no block came")
        t.play(f"shot da-{block}")
    for path in places.values():
        os.remove(path)
    t.con("fill 10 151 10 10 153 10 air", 0.05)
    t.con("reload", 2)
    seldom.end()


def reload_below():
    """`/reload` while the player is in the Nether: its tags count there and at home, for the client and for the server."""
    seldom.begin()
    files = {"data/minecraft/tags/block/climbable.json": {"values": ["minecraft:structure_void"]}, "data/minecraft/tags/entity_type/undead.json": {"values": ["minecraft:cow"]}}
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"]})
    t.con("reload", 2)
    t.con('datapack enable "file/tour"', 1.5)
    t.con("fill 8 151 8 8 159 8 structure_void", 0.05)
    t.con('summon cow 14.5 151 14.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,attributes:[{id:"max_health",base:100}],Health:50f}', 0.05)
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"{NETHER} tp {t.N} 8.5 106 8.5 0 20", 5)
    for line in ("fill 4 100 4 12 100 12 stone", "fill 4 101 4 12 110 12 air", "fill 8 101 8 8 109 8 structure_void", 'summon cow 11.5 101 11.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,attributes:[{id:"max_health",base:100}],Health:50f}'):
        t.con(f"{NETHER} {line}", 0.05)
    t.con(f"gamemode survival {t.N}", 0.05)

    def climbs(where, y):
        t.con(f"{where} tp {t.N} 8.5 {y} 8.5 0 0", 1.5)
        mark = t.poll()
        t.play("down space; wait 1.6; up space; wait 0.2")
        return max([f["y"] for f in t.since(mark, "at")] or [y]) - y > 2.2

    def heals(where):
        """What an effect of healing does to the cow: undead are hurt by it."""
        health = lambda: float(re.search(r"data: ([\d.]+)f", t.con(f"{where} data get entity @e[type=cow,limit=1,distance=0..] Health", 0.1))[1])
        if not t.ask_or_none("entity @e[type=cow,distance=0..]", where.removeprefix("execute ").removesuffix(" run")):
            return "there is no cow"
        t.con(f"{where} data merge entity @e[type=cow,limit=1,distance=0..] {{Health:50f}}", 0.1)
        t.con(f"{where} effect give @e[type=cow,distance=0..] instant_health 1 0", 0.7)
        return health() > 50 if health() != 50 else None

    home = "execute in minecraft:overworld run"
    t.check("Nether, before: it cannot be climbed", not climbs(NETHER, 101))
    t.check("Nether, before: healing heals a cow", heals(NETHER) is True)
    wild.write_pack(files)
    mark = t.poll()
    t.con("reload", 3)
    t.check("Nether: nobody is sent elsewhere", not t.since(mark, "respawn"), t.since(mark, "respawn"))
    t.check("Nether: the new tag of blocks counts for the client", climbs(NETHER, 101))
    t.play("shot db-reload-below")
    t.check("Nether: the new tag of mobs counts at the server", heals(NETHER) is False, "healing did not hurt the cow")
    t.con(f"{home} tp {t.N} 10.5 151 5.5", 3)
    t.check("overworld: the new tag of blocks too", climbs(home, 151))
    t.check("overworld: the new tag of mobs too", heals(home) is False, "healing did not hurt the cow")
    for path in files:
        os.remove(f"{t.RUN}/world/datapacks/tour/{path}")
    t.con("reload", 2)
    t.con("fill 8 151 8 8 159 8 air", 0.05)
    t.con(f"{NETHER} kill @e[type=cow]", 0.05)
    seldom.end()


def grudges():
    """An angry mob and a thrown trident still mean the player who logged out, and who came back after a restart."""
    seldom.begin()
    owner = explore.uuid_of_player()
    t.con("gamerule natural_health_regeneration false", 0.05)
    hurt = lambda mark, seconds: t.wait(mark, "hurt", seconds, lambda f: f["id"] in t.mine())
    t.con("summon zombified_piglin 10.5 151 14.5 {PersistenceRequired:1b,Tags:[foe]}", 0.1)
    t.tp(10.5, 151, 10.5, 0, 0)
    mark = t.poll()
    t.check("a calm one leaves the player alone", not hurt(mark, 6), t.since(mark, "hurt"))

    def angry(name):
        t.con(f"effect give {t.N} instant_health 1 4", 0.1)
        t.tp(10.5, 151, 10.5, 0, 0)
        t.con("tp @e[tag=foe] 10.5 151 14.5", 0.05)
        mark = t.poll()
        t.check(f"{name}: it is still angry at the player", owner in seldom.told("zombified_piglin", "angry_at"), seldom.told("zombified_piglin", ""))
        t.check(f"{name}: and strikes them", hurt(mark, 15), "no blow within 15 s")

    calm = "data merge entity @e[tag=foe,limit=1] {NoAI:1b,anger_end_time:999999999L}"  # with a target it lasts 20 to 39 s only
    wake = "data merge entity @e[tag=foe,limit=1] {NoAI:0b}"
    t.con(f"data merge entity @e[tag=foe,limit=1] {{angry_at:[I; {owner}],anger_end_time:999999999L}}", 0.1)
    angry("at first")
    t.con(calm, 0.05)
    t.rc("stop", "client")
    time.sleep(2)
    t.join()
    t.con(wake, 0.05)
    angry("after logging out")
    t.con(calm, 0.05)
    t.con(f'summon trident 4.5 151.2 16.5 {{Owner:[I; {owner}],pickup:1b,Tags:[first],item:{{id:"minecraft:trident",count:1}}}}', 1)
    t.tp(4.5, 151, 16.5, 0, 0, settle=1.5)
    t.check("trident: the own one can be picked up", t.have("trident") == 1, (t.inventory(), seldom.told("trident", "")))
    t.con("kill @e[type=trident]", 0.1)
    t.con(f"clear {t.N}", 0.1)
    t.con(f'summon trident 4.5 151.2 4.5 {{Owner:[I; {owner}],pickup:1b,Tags:[mine],item:{{id:"minecraft:trident",count:1}}}}', 0.05)
    # Vanilla lets anybody take one whose owner is not there, so this owner is.
    t.con("summon cow 18.5 151 18.5 {UUID:[I; 1, 2, 3, 4],NoAI:1b,PersistenceRequired:1b}", 0.05)
    t.con('summon trident 16.5 151.2 4.5 {Owner:[I; 1, 2, 3, 4],pickup:1b,Tags:[other],item:{id:"minecraft:trident",count:1}}', 0.5)
    t.bounce()
    t.con(wake, 0.05)
    angry("after a restart")
    t.con("kill @e[tag=foe]", 0.1)
    t.con(f"clear {t.N}", 0.1)
    t.tp(16.5, 151, 4.5, 0, 0, settle=1.5)
    t.check("trident: another's cannot be picked up", t.ask_or_none("entity @e[tag=other]"), t.inventory())
    t.check("trident: and is not in the hand", t.have("trident") == 0, t.inventory())
    t.tp(4.5, 151, 4.5, 0, 0, settle=1.5)
    t.check("trident: the own one can, after a restart", t.have("trident") == 1 and not t.ask_or_none("entity @e[tag=mine]"), (t.inventory(), t.con("data get entity @e[tag=mine,limit=1]", 0.1).strip()[-600:]))
    t.con("gamerule natural_health_regeneration true", 0.05)
    seldom.end()


def pets_nether():
    """The server stops while the pets' owner is in the Nether; afterwards they come home."""
    obey = returns.tame()
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"{NETHER} tp {t.N} 8.5 100 8.5", 5)
    mark = t.bounce()
    t.need("owner in the Nether: they join there", t.since(mark, "join")[-1]["dim"].endswith("the_nether"))
    t.con(f"execute in minecraft:overworld run tp {t.N} 8.5 151 12.5", 4)
    obey("owner in the Nether at the stop")
    seldom.end()


def pets_dead():
    """The server stops while the pets' owner is dead; afterwards they begin a new life."""
    obey = returns.tame()
    returns.die("pets")
    returns.dead("owner dead at the stop", "dc-dead-owner")
    t.con(f"tp {t.N} 8.5 151 12.5", 3)
    obey("owner dead at the stop")
    seldom.end()


OWN = ("XpLevel", "XpP", "XpTotal", "XpSeed", "Score", "SelectedItemSlot", "Inventory", "EnderItems", "Tags", "respawn", "recipeBook", "attributes", "playerGameType", "abilities", "equipment")


def full():
    """A player with something in every field that commands can fill."""
    seldom.begin()
    for line in ("gamerule natural_health_regeneration false", f"experience set {t.N} 7 levels", f"experience set {t.N} 5 points", f"tag {t.N} add marked", f"attribute {t.N} luck base set 5",
                 f"item replace entity {t.N} enderchest.3 with emerald 9", f"item replace entity {t.N} armor.head with golden_helmet", f"item replace entity {t.N} weapon.offhand with shield",
                 f"spawnpoint {t.N} 12 151 12", f"effect give {t.N} speed 600 1", f"effect give {t.N} hunger 6 60", f"recipe give {t.N} minecraft:cake"):
        t.con(line, 0.1)
    t.give("diamond", 7)
    t.give("bread", 3)
    t.play("tap 5; wait 0.3")
    time.sleep(6)
    t.con(f"damage {t.N} 6 generic", 0.6)
    t.con(f"effect clear {t.N} hunger", 0.3)


def crossing():
    """Into the Nether, the End and home: the player's things, levels, health, food, effects and the rest are as before."""
    full()
    asked = OWN + ("Health", "foodLevel", "foodSaturationLevel")
    before = {k: state(k) for k in asked}
    held, food = t.inventory(), t.last("health")
    t.need("levels: there is something to lose", before["XpLevel"] == "7" and "marked" in before["Tags"] and before["Health"] != "20.0f" and before["foodLevel"] != "20", before)
    for name, where in (("Nether", f"{NETHER} tp {t.N} 8.5 101 8.5"), ("End", f"{journeys.IN_END} run tp {t.N} 100.5 49 0.5"), ("overworld", f"execute in minecraft:overworld run tp {t.N} 10.5 151 10.5")):
        if name == "Nether":
            for line in ("forceload add 8 8", "fill 4 100 4 12 100 12 stone", "fill 4 101 4 12 104 12 air"):
                t.con(f"{NETHER} {line}", 1)
        mark = t.poll()
        t.con(where, 3)
        t.need(f"{name}: the client goes there", t.since(mark, "respawn"))
        now = {k: state(k) for k in asked}
        t.check(f"{name}: all of it is as before", now == before, {k: (before[k][:90], now[k][:90]) for k in asked if now[k] != before[k]})
        t.check(f"{name}: the effect too", "minecraft:speed" in state("active_effects"), state("active_effects")[:120])
        t.check(f"{name}: the client is told its effect again", [f for f in t.since(mark, "effect") if f["effect"] == "speed"], t.since(mark, "effect"))
        xp, health = t.last("xp"), t.last("health")
        t.check(f"{name}: the client knows its levels, health and food", xp["level"] == 7 and (health["health"], health["food"]) == (food["health"], food["food"]), (xp, food, health))
        t.check(f"{name}: and its things", t.inventory() == held, (held, t.inventory()))
    t.play("shot dd-crossed")
    t.con(f"{NETHER} forceload remove all", 0.05)
    clean()


def clean():
    for line in ("gamerule natural_health_regeneration true", f"experience set {t.N} 0 levels", f"experience set {t.N} 0 points", f"tag {t.N} remove marked", f"attribute {t.N} luck base set 0",
                 f"item replace entity {t.N} enderchest.3 with air", f"clear {t.N}"):
        t.con(line, 0.05)
    seldom.end()


def reborn():
    """A new life keeps what vanilla keeps (ender chest, tags, recipes, the spawn point, attributes) and nothing more."""
    full()
    keeps = ("EnderItems", "Tags", "respawn", "recipeBook", "XpSeed", "playerGameType", "attributes")
    before = {k: state(k) for k in keeps}
    returns.die("a new life")
    t.con("kill @e[type=experience_orb]", 0.1)
    mark = t.respawn()
    time.sleep(1)
    now = {k: state(k) for k in keeps}
    same = [k for k in keeps if k != "attributes"]
    t.check("a new life: it keeps what is kept", all(now[k] == before[k] for k in same), {k: (before[k][:90], now[k][:90]) for k in same if now[k] != before[k]})
    luck = t.con(f"attribute {t.N} luck base get", 0.1).strip()[-60:]
    t.check("a new life: the attribute set by command too", "5.0" in luck, luck)
    p = t.since(mark, "put")
    t.check("a new life: it begins at the spawn point", p and math.dist((p[-1]["x"], p[-1]["z"]), (12.5, 12.5)) < 1.5, p)
    for path, want in (("XpLevel", "0"), ("Score", "0"), ("Health", "20.0f"), ("foodLevel", "20"), ("Inventory", "[]"), ("SelectedItemSlot", "0")):
        t.check(f"a new life: {path} is {want}", state(path) == want, state(path)[:120])
    t.check("a new life: no effect and no armor is left", "speed" not in state("active_effects") and "golden_helmet" not in state("equipment"), (state("active_effects")[:80], state("equipment")[:120]))
    t.check("a new life: the client's inventory is empty", not t.inventory(), t.inventory())
    lying = returns.count("item")
    t.check("a new life: the old things lie where they died", lying >= 4, lying)
    t.play("shot de-reborn")
    clean()
