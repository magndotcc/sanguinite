"""Scenes about a player who comes back after the server was started anew, alive and dead: with effects, in a vehicle, in the Nether; and
`/reload` while windows are open. For scenes.py (`t` is that module)."""
import math, os, re, time
import battle, explore, hands, journeys, realms, seldom, wild

t = None
NETHER = "execute in minecraft:the_nether run"


def own(f):
    return f["id"] in t.mine()


def die(name):
    mark = t.poll()
    t.con(f"kill {t.N}", 0.1)
    t.need(f"{name}: the player dies", t.wait(mark, "died", 4))
    time.sleep(2)  # past the second in which the dead lie there


def bounce(name, test):
    """t.bounce with another proof of having joined: the usual one waits for steps, which neither the dead nor who sits in a vehicle makes."""
    def joining():
        mark = t.poll()
        t.rc("client", port=t.VIA)
        t.need(f"{name}: joining again", t.wait(mark, "join", 70), "no join")
        test(mark)
        time.sleep(4)
    real, t.join = t.join, joining
    try:
        return t.bounce()
    finally:
        t.join = real


def dead(name, shot):
    """The server is started anew while the death screen is open. Who joins then is still dead, and must be able to come back."""
    mark = bounce(name, lambda mark: t.check(f"{name}: the dead are told that they have no health", t.wait(mark, "health", 8, lambda f: f["health"] <= 0), t.since(mark, "health")[-2:]))
    t.play(f"shot {shot}")
    return mark, t.respawn()


def count(kind):
    return len([1 for m in wild.mobs([kind])])


def boosted():
    """Effects over a restart, the weaker one behind a stronger one too; and none is left for who died, also when the restart came between."""
    seldom.begin()
    for line in ("speed 600 0", "speed 60 2", "night_vision infinite 0", "absorption 600 1"):
        t.con(f"effect give {t.N} {line}", 0.1)
    time.sleep(1)
    mark = t.bounce()
    given = {f["effect"]: f for f in t.since(mark, "effect") if own(f)}
    fast = given.get("speed", {})
    t.check("effects: all three come back", set(given) >= {"speed", "night_vision", "absorption"}, sorted(given))
    t.check("effects: the stronger speed, with the time it had left", fast.get("level") == 2 and 200 < fast.get("ticks", 0) <= 1200, fast)
    t.check("effects: what has no end still has none", given.get("night_vision", {}).get("ticks") == -1, given.get("night_vision"))
    t.check("effects: the golden hearts too", t.ask_or_none(f"entity @a[name={t.N},nbt={{AbsorptionAmount:8f}}]"), t.con(f"data get entity {t.N} AbsorptionAmount", 0.1).strip()[-80:])
    weak = t.wait(mark, "effect", 62, lambda f: own(f) and f["effect"] == "speed" and f["level"] == 0)
    t.check("effects: then the weaker speed takes over", weak and 6000 < weak["ticks"] < 12000, weak)
    die("effects")
    mark, born = dead("effects", "aa-dead-with-effects")
    left = t.con(f"data get entity {t.N} active_effects", 0.1)
    t.check("effects: death took them", "effect" not in left.partition("entity data:")[2], left.strip()[-160:])
    t.check("effects: and the client is sent none", not [f for f in t.since(born, "effect") if own(f)], t.since(born, "effect")[-3:])
    t.play("shot ab-back-without")
    seldom.end()


def aboard():
    """In a boat with a pig over a restart: one boat, one pig, and both aboard. Then the player dies in it, and the server is started anew."""
    seldom.begin()
    t.con("gamerule spawn_mobs false", 0.05)
    t.con('summon oak_boat 10.5 151 10.5 {Passengers:[{id:"minecraft:pig",PersistenceRequired:1b}]}', 0.4)
    t.con(f"ride {t.N} mount @e[type=oak_boat,limit=1]", 0.6)
    on = lambda who: t.ask_or_none(f"entity @s[{who}]", "as @e[type=oak_boat] on passengers")
    t.need("vehicle: the player sits in it", on(f"name={t.N}"))
    me = lambda f: any(p in f["ids"] for p in t.mine())
    bounce("vehicle", lambda mark: t.check("vehicle: the client is told that it sits in it", t.wait(mark, "riders", 8, me), t.since(mark, "riders")[-3:]))
    t.check("vehicle: the server has them aboard", on(f"name={t.N}"))
    t.check("vehicle: the pig too", on("type=pig"))
    t.check("vehicle: there is one boat and one pig", (count("oak_boat"), count("pig")) == (1, 1), (count("oak_boat"), count("pig")))
    t.play("shot ac-aboard")
    mark = t.poll()
    t.play("down w; wait 1.2; up w; wait 0.3")
    t.check("vehicle: it can be rowed", any(f["left"] and f["right"] for f in t.since(mark, "paddle")), t.since(mark, "paddle")[-2:])
    die("vehicle")
    t.check("vehicle: the dead are put out", not on(f"name={t.N}"))
    dead("vehicle", "ad-dead-in-boat")
    t.check("vehicle: who came back is not in it", not on(f"name={t.N}"))
    t.con(f"tp {t.N} 10.5 151 5.5 0 20", 1.5)
    t.check("vehicle: still one boat and one pig", (count("oak_boat"), count("pig")) == (1, 1), (count("oak_boat"), count("pig")))
    t.check("vehicle: the pig still sits in it", on("type=pig"))
    t.play("shot ae-back-beside")
    seldom.end()


def below():
    """In the Nether over a restart, and dead there over another one: back in the overworld."""
    seldom.begin()
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"{NETHER} tp {t.N} 8.5 106 8.5 0 20", 5)
    t.con(f"{NETHER} fill 4 100 4 12 100 12 stone", 0.05)
    t.con(f"{NETHER} fill 4 101 4 12 104 12 air", 0.05)
    t.con(f"{NETHER} tp {t.N} 8.5 101 8.5 0 20", 0.5)
    t.con(f"gamemode survival {t.N}", 0.5)
    t.con(f"effect give {t.N} fire_resistance infinite", 0.1)
    mark = t.bounce()
    there = t.since(mark, "join")[-1]
    t.check("Nether: joining goes there", there["dim"].endswith("the_nether"), there["dim"])
    p = t.last("put")
    t.check("Nether: to the same place", math.dist((p["x"], p["y"], p["z"]), (8.5, 101, 8.5)) < 1.5, p)
    t.told("Nether: the server has them there", f"entity @a[name={t.N},x=8.5,y=101,z=8.5,distance=..2]", "in minecraft:the_nether")
    t.play("shot af-nether")
    die("Nether")
    mark, born = dead("Nether", "ag-dead-in-nether")
    there, back = t.since(mark, "join")[-1], t.since(born, "respawn")
    t.check("Nether: the dead join there", there["dim"].endswith("the_nether"), there["dim"])
    t.check("Nether: and come back in the overworld", back and back[-1]["dim"].endswith("overworld"), back)
    where = t.con(f"data get entity {t.N} LastDeathLocation", 0.1)
    t.check("Nether: the place of death is kept", "the_nether" in where and "8, 101, 8" in where, where.strip()[-140:])
    t.play("shot ah-back")
    seldom.end()


def has(item, n):
    """By the server: the client is not told of what it moved itself."""
    said = t.con(f"clear {t.N} {item} 0", 0.1)
    return f"Found {n} matching" in said, said.strip()[-100:]


def reload(name, files=None, without=()):
    """`/reload` with a window open; the window must stay."""
    files and wild.write_pack(files)
    for path in without:
        os.remove(f"{t.RUN}/world/datapacks/tour/{path}")
    mark = t.poll()
    said = t.con("reload", 3)
    t.check(f"{name}: the window stays open", not t.since(mark, "shut") and not t.since(mark, "closes"), said.strip()[-160:])


def turning():
    """`/reload` with a chest, a furnace and a trade open, and with a recipe that comes and goes while the furnace burns."""
    seldom.begin()
    x = lambda item: 496 + 35.8 * t.slot(item)
    recipe = "data/tour/recipe/stick_to_diamond.json"
    files = {"pack.mcmeta": wild.PACK["pack.mcmeta"]}
    smelts = {recipe: {"type": "minecraft:smelting", "ingredient": "minecraft:stick", "result": {"id": "minecraft:diamond"}, "experience": 1.0, "cookingtime": 100}}

    t.con("setblock 5 151 10 chest", 0.05)
    t.con("item replace block 5 151 10 container.0 with emerald 3", 0.1)
    hands.face(5.5, 151.5, 10.5, at=(5.5, 7.5))
    mark = t.poll()
    t.play("click right; wait 0.8")
    t.need("chest: it opens", t.wait(mark, "open", 3))
    reload("chest", files)
    t.play("at 492 246; wait 0.2; down shift; click; wait 0.2; up shift; wait 0.4; shot ai-chest")
    t.check("chest: the item is taken out", *has("emerald", 3))
    t.play("tap esc; wait 0.4")
    t.told("chest: and is no longer in it", "block 5 151 10 chest{Items:[]}")

    t.clean()
    t.con("setblock 9 151 10 furnace", 0.05)
    t.con("item replace block 9 151 10 container.1 with coal 8", 0.05)
    t.con("item replace block 9 151 10 container.0 with raw_gold 1", 0.05)
    hands.get("stick", 3)
    hands.face(9.5, 151.5, 10.5, at=(9.5, 7.5))
    mark = t.poll()
    t.play("click right; wait 0.8")
    t.need("furnace: it opens", t.wait(mark, "open", 3))
    t.told("furnace: it burns", "block 9 151 10 furnace[lit=true]", seconds=2)
    reload("furnace", smelts)
    t.check("furnace: what was in it is finished", t.wait(mark, "box", 14, at=2, id=t.ITEM["gold_ingot"]), "no ingot within 14 s")
    t.play("down shift; at 712 279; click; wait 0.3; up shift; wait 0.2")
    mark = t.poll()
    t.play(f"down shift; at {x('stick'):.0f} 493; click; wait 0.3; up shift")
    if not t.ask_or_none("items block 9 151 10 container.0 stick"):  # vanilla moves by shift only what its client knows as smeltable
        t.play(f"at {x('stick'):.0f} 493; click; wait 0.3; at 594 246; click; wait 0.3")
    t.told("furnace: the new recipe's stick lies in it", "items block 9 151 10 container.0 stick")
    t.check("furnace: it makes the pack's diamond", t.wait(mark, "box", 10, at=2, id=t.ITEM["diamond"]), "none within 10 s")
    t.play("shot aj-furnace")
    reload("furnace, recipe taken away", without=[recipe])
    had = t.con("data get block 9 151 10 Items", 0.1)
    time.sleep(7)
    t.check("furnace: nothing more is made without the recipe", t.con("data get block 9 151 10 Items", 0.1).partition("data:")[2] == had.partition("data:")[2], had.strip()[-200:])
    made = int((re.search(r"count: (\d+), Slot: 2b", t.con("data get block 9 151 10 Items", 0.1)) or [0, 0])[1])
    t.play("down shift; at 712 279; click; wait 0.4; up shift; wait 0.2; shot ak-furnace-taken; tap esc; wait 0.4")
    t.check("furnace: the diamond can be taken although its recipe is gone", *has("diamond", made))

    t.clean()
    battle.one("villager", z=7.8, more=hands.OFFER)
    t.give("wheat", 12)
    hands.face(10.5, 152.2, 7.8)
    mark = t.poll()
    t.play("tap 9; wait 0.2; click right; wait 0.8")
    t.need("trade: it opens", t.wait(mark, "open", 3) and t.wait(mark, "offers", 2))
    reload("trade", smelts)
    t.play("at 462 250; click; wait 0.5; shot al-trade; at 820 284; click; wait 0.5; tap esc; wait 0.5")
    t.check("trade: 5 wheat are paid", *has("wheat", 7))
    t.check("trade: and an emerald bought", *has("emerald", 1))
    t.told("trade: the stock goes down", "entity @e[type=villager,nbt={Offers:{Recipes:[{uses:1}]}}]")
    os.remove(f"{t.RUN}/world/datapacks/tour/{recipe}")
    t.con("reload", 2.5)
    for line in ("setblock 5 151 10 air", "setblock 9 151 10 air"):
        t.con(line, 0.05)
    seldom.end()


def held_over(kind, data, y=151):
    """The rider of a cart or a horse over a restart: still on it, and it is there once."""
    t.con("kill @e[type=!player]", 0.1)
    t.con(f"summon {kind} 10.5 {y} 10.5 {data}", 0.4)
    t.con(f"ride {t.N} mount @e[type={kind},limit=1]", 0.6)
    on = lambda: t.ask_or_none(f"entity @s[name={t.N}]", f"as @e[type={kind}] on passengers")
    if not t.check(f"{kind}: the player sits on it", on()):
        return
    me = lambda f: any(p in f["ids"] for p in t.mine())
    bounce(kind, lambda mark: t.check(f"{kind}: the client is told that it sits on it", t.wait(mark, "riders", 8, me), t.since(mark, "riders")[-3:]))
    t.check(f"{kind}: the server has the player on it", on())
    t.check(f"{kind}: there is one", count(kind) == 1, count(kind))
    t.play(f"shot am-{kind}")


def mounted():
    """In a minecart and on a tame, saddled horse over a restart."""
    seldom.begin()
    held_over("minecart", "{}")
    t.play("tap shift 0.3; wait 0.5")
    owner = explore.uuid_of_player()
    held_over("horse", f"{{Tame:1b,Owner:[I; {owner}],PersistenceRequired:1b,{seldom.SADDLE}}}")
    t.check("horse: it is still tame", seldom.told("horse", "Tame") == "1b", seldom.told("horse", "Tame"))
    t.check("horse: and still its rider's", owner in seldom.told("horse", "Owner"), seldom.told("horse", "Owner"))
    t.check("horse: it wears its saddle", "saddle" in seldom.told("horse", "equipment"), seldom.told("horse", "equipment"))
    t.con(f"tp @e[type=horse,limit=1] 10.5 151 3.5 0 0", 0.3)
    t.con(f"rotate {t.N} 0 10", 0.3)
    a = seldom.place("horse")
    t.play("down w; wait 1; up w; wait 0.4")
    b = seldom.place("horse")
    t.check("horse: it goes where the rider wants", math.dist(a, b) > 1, (a, b))
    t.play("tap shift 0.3; wait 0.5")
    seldom.end()


IN_END = "in minecraft:the_end"


def ended():
    """A restart in the End, with the dragon hurt but alive, and another one after its death. In a world of its own."""
    hands.items()
    t.con("difficulty normal", 0.05)
    t.con(f"gamemode creative {t.N}", 0.05)
    begin = t.poll()
    t.con(f"{journeys.IN_END} run tp {t.N} 100 50 0 90 0")
    t.need("End: the client goes there", t.wait(begin, "respawn", 8, lambda f: f["dim"].endswith("the_end")))
    for _ in range(20):  # refused till the chunk there is loaded; from the platform the far crystals are out of sight
        t.con(f"{journeys.IN_END} positioned 20 0 0 positioned over motion_blocking run tp {t.N} ~ ~1 ~ 90 -15", 0.7)
        near = t.ask_or_none(f"entity @a[name={t.N},x=19,dx=2,y=0,dy=250,z=-1,dz=2]", IN_END)
        if near:
            break
    t.need("End: the client is put near the middle", near, t.last("put"))
    t.need("End: the dragon is there", t.wait(begin, "add", 20, name="ender_dragon"))
    t.con(f"damage @e[type=ender_dragon,limit=1] 80 minecraft:player_attack by {t.N}", 0.5)
    hurt = lambda: float((re.search(r"([\d.]+)f", t.con("data get entity @e[type=ender_dragon,limit=1] Health", 0.1).rpartition("data:")[2]) or [0, 0])[1])
    left = hurt()
    t.check("End: it is hurt", 0 < left < 200, left)
    mark = t.bounce()
    t.check("End: joining goes there", t.since(mark, "join")[-1]["dim"].endswith("the_end"), t.since(mark, "join")[-1]["dim"])
    t.check("End: the dragon is there again", t.wait(mark, "add", 15, name="ender_dragon"), "none within 15 s")
    time.sleep(2)
    t.check("End: only one", len({f["id"] for f in t.since(mark, "add", name="ender_dragon")}) == 1 and count("ender_dragon") == 1, count("ender_dragon"))
    t.check("End: with its bar", len({f.get("id", f.get("uuid", 0)) for f in t.since(mark, "boss", op=0)}) == 1, t.since(mark, "boss", op=0))
    now = hurt()
    crystals = len([m for m in wild.mobs(["end_crystal"]) if m["y"] > 72])
    t.check("End: as hurt as before", left - 1 <= now <= 200 and (now < 200 or crystals), f"{left} before, {now} after")  # crystals heal it
    t.check("End: ten crystals", crystals == 10, crystals)
    m = wild.mobs(["ender_dragon"])
    time.sleep(3)
    n = wild.mobs(["ender_dragon"])
    t.check("End: it flies on", m and n and n[0]["way"] > m[0]["way"] + 5, (m and m[0]["way"], n and n[0]["way"]))
    t.play("shot an-dragon-after-restart")
    t.con("kill @e[type=end_crystal]", 1)
    mark = t.poll()
    t.con(f"damage @e[type=ender_dragon,limit=1] 2000 minecraft:player_attack by {t.N}")
    t.need("End: it dies", t.wait(mark, "gone", 90, lambda f: "ender_dragon" in f["types"]), "still there after 90 s")
    time.sleep(1)
    portal = lambda: next((y for y in range(50, 80) if t.ask_or_none(f"block 1 {y} 0 end_portal", IN_END)), None)
    y = portal()
    t.need("End: the exit portal is open", y)
    mark = t.bounce()
    time.sleep(12)  # the fight looks for dragons and players now and then
    t.check("End: joining goes there, the dragon dead", t.since(mark, "join")[-1]["dim"].endswith("the_end"))
    t.check("End: no dragon comes back", not t.since(mark, "add", name="ender_dragon") and count("ender_dragon") == 0, count("ender_dragon"))
    t.check("End: and no bar", not t.since(mark, "boss", op=0), t.since(mark, "boss", op=0))
    t.check("End: the exit portal is still open", portal() == y, portal())
    t.told("End: the egg is on top", f"block 0 {y + 4} 0 dragon_egg", IN_END)
    t.play("shot ao-dead-after-restart")
    journeys.back()


def gui(x, y):
    """Where the slot at x y of a window of the usual size lies."""
    return f"at {464 + 2 * x + 16} {194 + 2 * y + 16}"


def benches():
    """`/reload` with a crafting table, an anvil and an enchanting table open, with things in them."""
    seldom.begin()
    files = dict(wild.PACK)
    hotbar = lambda item: gui(8 + 18 * t.slot(item), 142)
    lines = lambda: f"{t.con(f'data get entity {t.N} Inventory', 0.1).partition('entity data:')[2].strip()[:300]}"

    def opened(block, item, more):
        t.clean()
        t.con(f"setblock 10 151 10 {block}", 0.05)
        for thing, n in more:
            t.give(thing, n) if thing in t.ITEM else t.con(f"give {t.N} {thing} {n}", 0.6)
        hands.face(10.5, 151.5, 10.3, at=(10.5, 7.5))
        mark = t.poll()
        t.play("click right; wait 0.8")
        t.need(f"{block}: it opens", t.wait(mark, "open", 3))

    opened("crafting_table", None, [("gold_block", 2)])
    at = hotbar("gold_block")
    t.play(f"{at}; click; wait 0.4; {gui(48, 35)}; click right; wait 0.4; {at}; click; wait 0.4")
    reload("crafting_table", files)
    mark = t.poll()
    t.play(f"{gui(48, 35)}; click right; wait 0.5; click right; wait 0.5; shot ap-crafting")  # taken up and laid down: vanilla looks for a recipe only when the grid changes
    made = t.wait(mark, "box", 2, at=0, id=t.ITEM["diamond"])
    t.check("crafting_table: the pack's new recipe works at once", made and made["n"] == 3, "nothing in the result slot")
    t.play(f"down shift; {gui(124, 35)}; click; wait 0.4; up shift; wait 0.3; tap esc; wait 0.5")
    t.check("crafting_table: three diamonds come out", *has("diamond", 3))
    t.check("crafting_table: the other block comes back", *has("gold_block", 1))

    t.con(f"experience set {t.N} 30 levels", 0.05)
    opened("anvil", None, [("iron_sword[damage=200]", 1), ("iron_ingot", 3)])
    t.play(f"down shift; {hotbar('iron_sword')}; click; wait 0.4; {hotbar('iron_ingot')}; click; wait 0.4; up shift; wait 0.4")
    reload("anvil")
    t.play(f"shot aq-anvil; down shift; {gui(134, 47)}; click; wait 0.5; up shift; wait 0.3; tap esc; wait 0.4")
    said = lines()
    t.check("anvil: the sword is mended", "iron_sword" in said and "damage\": 200" not in said, said)
    t.check("anvil: it costs levels", not t.ask(f"entity @a[name={t.N},level=30..]"))

    t.con(f"experience set {t.N} 30 levels", 0.05)
    opened("enchanting_table", None, [("iron_sword", 1), ("lapis_lazuli", 9)])
    t.play(f"down shift; {hotbar('iron_sword')}; click; wait 0.4; {hotbar('lapis_lazuli')}; click; wait 0.4; up shift; wait 0.4")
    reload("enchanting_table")
    t.play("shot ar-enchanting; at 664 240; wait 0.3; click; wait 0.8; tap esc; wait 0.5")
    said = lines()
    t.check("enchanting_table: the sword is enchanted", "enchantments" in said, said)
    t.check("enchanting_table: lapis is used", "count: 9" not in said, said)
    t.con("setblock 10 151 10 air", 0.05)
    seldom.end()


# ---- what must outlive the player's coming and going, and what must not

def tame():
    """A wolf and a cat of the player's, and a function that checks whether both still obey."""
    seldom.begin()
    owner = explore.uuid_of_player()
    for kind in ("wolf", "cat"):
        t.con(f"summon {kind} 9.5 151 9.5 {{Owner:[I; {owner}],Sitting:0b,PersistenceRequired:1b}}", 0.2)

    def obey(after):
        for kind in ("wolf", "cat"):
            t.check(f"{after}: the {kind} has its owner", owner in seldom.told(kind, "Owner"), seldom.told(kind, "Owner")[:80])
            t.con(f"gamemode survival {t.N}", 0.05)
            t.con(f"tp {t.N} 2.5 151 2.5 -45 20", 0.2)
            t.con(f"tp @e[type={kind},limit=1] 18.5 151 18.5", 0.2)
            came = False
            for _ in range(24):
                time.sleep(0.5)
                x, _, z = seldom.place(kind)
                came = math.dist((x, z), (2.5, 2.5)) < 9
                if came:
                    break
            t.check(f"{after}: the {kind} comes to its owner", came, f"at {x:.0f} {z:.0f} after 12 s, the owner at 2 2")
            t.con(f"data merge entity @e[type={kind},limit=1] {{NoAI:1b}}", 0.1)  # else it walks out of the click's way
            t.con(f"tp @e[type={kind},limit=1] 10.5 151 10.5", 0.1)  # away from the edge: the player stands beside it
            for want in ("1b", "0b"):
                for _ in range(4):
                    if seldom.told(kind, "Sitting") == want:
                        break
                    t.con(f"execute at @e[type={kind},limit=1] positioned ~ ~ ~-1.6 run tp {t.N} ~ ~ ~", 0.05)
                    t.con(f"execute as {t.N} at @s anchored eyes facing entity @e[type={kind},limit=1] eyes run tp @s ~ ~ ~ ~ ~", 0.15)
                    t.play("click right; wait 0.4")
                t.check(f"{after}: the {kind} {'sits down' if want == '1b' else 'gets up'} at a click", seldom.told(kind, "Sitting") == want, seldom.told(kind, "Sitting"))
            # Given back, so that the next way is judged by itself.
            t.con(f"data merge entity @e[type={kind},limit=1] {{NoAI:0b,Sitting:0b,Owner:[I; {owner}]}}", 0.1)

    t.con(f"clear {t.N}", 0.05)
    obey("at first")
    return obey


def pets():
    """A tame wolf and cat stay their owner's: they come to them and sit down at a click, after logging out, death and the Nether."""
    obey = tame()
    t.rc("stop", "client")
    time.sleep(1)
    t.join()
    obey("after logging out")
    die("pets")
    t.respawn()
    t.con(f"tp {t.N} 8.5 151 12.5", 2)
    obey("after death")
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"{NETHER} tp {t.N} 8.5 100 8.5", 5)
    t.con(f"execute in minecraft:overworld run tp {t.N} 8.5 151 12.5", 3)
    obey("after the Nether")
    t.play("shot as-pets")
    seldom.end()


def pets_restart():
    """The same over a restart of the server; and once without one, which shows what the scene itself does to them."""
    obey = tame()
    obey("a second time")
    t.bounce()
    obey("after a restart")
    t.play("shot ay-pets-after-restart")
    seldom.end()


def pets_later():
    """Over a restart, with the owner far away: they are back first and reach their animals' chunk later."""
    obey = tame()
    there = lambda kind: t.ask_or_none(f"entity @e[type={kind},limit=1]")
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"tp {t.N} 2000.5 160 2000.5", 6)
    t.bounce()
    p = t.last("put")
    t.need("far away: the player joins there", math.dist((p["x"], p["z"]), (2000.5, 2000.5)) < 40, p)
    time.sleep(4)
    t.need("far away: the animals are not loaded", not there("wolf") and not there("cat"), (there("wolf"), there("cat")))
    t.con(f"tp {t.N} 8.5 151 12.5", 6)
    t.need("far away: they are when their owner comes", there("wolf") and there("cat"), (there("wolf"), there("cat")))
    obey("their owner back first")
    t.play("shot az-pets-later")
    seldom.end()


def aloft():
    """Who dies while flying in creative does not fly in the next life; also when the restart comes between."""
    seldom.begin("creative")
    flying = lambda: t.con(f"data get entity {t.N} abilities.flying", 0.1).rpartition("data:")[2].strip()
    for after in ("death", "death and a restart"):
        t.con(f"gamemode creative {t.N}", 0.1)
        t.tp(10.5, 151, 10.5, 0, 0)
        t.play("tap space; wait 0.08; tap space; wait 0.1; down space; wait 0.6; up space; wait 0.3")
        t.need(f"{after}: the player flies", flying() == "1b", flying())
        die(after)
        if after == "death":
            mark = t.respawn()
        else:
            _, mark = dead(after, "at-dead-flying")
        told = t.since(mark, "abilities")
        t.check(f"{after}: the server says that they do not fly", flying() == "0b", flying())
        t.check(f"{after}: and tells the client so", told and not told[-1]["flying"] and told[-1]["may"], told)
        t.tp(10.5, 156, 10.5, 0, 0)
        time.sleep(1.5)
        p = t.last("at")
        t.check(f"{after}: they fall to the ground", p and p["y"] < 151.6, p)
    seldom.end()


def rolled(name, flying):
    """Through the exit portal into the credits and home, for the first time."""
    t.con(f"{journeys.IN_END} run tp {t.N} 40.5 90 0.5 90 0", 4)
    for line in ("fill 36 88 -4 44 88 5 obsidian", "fill 36 89 -4 44 93 5 air", "setblock 38 89 0 end_portal"):
        t.con(f"{journeys.IN_END} run {line}", 0.05)
    t.con(f"{journeys.IN_END} run tp {t.N} 42.5 89 0.5 90 0", 0.5)
    if flying:
        t.play("tap space; wait 0.08; tap space; wait 0.1; down space; wait 0.15; up space; wait 0.3")
    else:
        t.con(f"effect give {t.N} fire_resistance 60", 0.05)
        t.con(f"{journeys.IN_END} run setblock 42 89 0 fire", 0.05)
        time.sleep(1.5)
    state = lambda path: t.con(f"data get entity {t.N} {path}", 0.1).rpartition("data:")[2].strip()
    path, before = ("abilities.flying", "1b") if flying else ("Fire", None)
    was = state(path)
    t.need(f"{name}: before it the player {'flies' if flying else 'burns'}", was == before if flying else int(was.strip("s")) > 20, was)
    mark = t.poll()
    t.con(f"{journeys.IN_END} run tp {t.N} 38.5 89.1 0.5 90 0")
    t.need(f"{name}: the credits come", t.wait(mark, "game", 5, event=4))
    t.play("wait 2; tap esc; wait 1.5")
    if not t.since(mark, "respawn"):
        t.play("tap esc; wait 1.5")
    t.need(f"{name}: and lead home", t.wait(mark, "respawn", 5, lambda f: f["dim"].endswith("overworld")))
    now = state(path)
    t.check(f"{name}: afterwards they no longer {'fly' if flying else 'burn'}", now == "0b" if flying else int(now.strip("s")) <= 0, now)
    time.sleep(1)
    t.play(f"shot au-{name}")
    if flying:
        told = t.since(mark, "abilities")
        t.check(f"{name}: the client is told so", told and not told[-1]["flying"], told)
    else:
        t.check(f"{name}: the effect stays", t.wait(mark, "effect", 1, effect="fire_resistance"), t.since(mark, "effect"))
    journeys.back()


def rolled_burning():
    """Burning into the credits: the fire is out afterwards. In a world of its own: only the first time brings them."""
    seldom.begin()
    rolled("credits, burning", False)


def rolled_flying():
    """Flying into the credits: on foot afterwards. In a world of its own."""
    seldom.begin("creative")
    rolled("credits, flying", True)


def abed():
    """The server is stopped while somebody sleeps: afterwards they are awake beside a free bed, and can lie down again."""
    seldom.begin()
    t.con("gamerule players_sleeping_percentage 100", 0.05)
    t.con("time set 13000", 0.05)
    realms.make_bed(3)
    t.tp(3.5, 151, 10.5, 0, 38)
    t.con("tick freeze", 0.05)  # nobody may wake before the server stops
    mark = t.poll()
    t.play("click right; wait 0.6; shot av-asleep")
    t.need("bed: the player lies in it", t.wait(mark, "pose", 2, pose=t.SLEEPING), realms.chats(mark)[-2:])
    t.told("bed: it is taken", "block 3 151 12 red_bed[occupied=true]")
    mark = t.bounce()
    t.told("bed: it is free after the restart", "block 3 151 12 red_bed[occupied=false]")
    t.told("bed: its other half too", "block 3 151 13 red_bed[occupied=false]")
    t.check("bed: the player is awake", not t.since(mark, "pose", pose=t.SLEEPING) and "sleeping_pos" not in t.con(f"data get entity {t.N}", 0.2), t.since(mark, "pose"))
    t.con("time set 14000", 0.3)
    t.tp(3.5, 151, 10.5, 0, 38)
    mark = t.poll()
    t.play("click right; wait 0.8; shot aw-again")
    t.check("bed: they can lie down again", t.wait(mark, "pose", 2, pose=t.SLEEPING), realms.chats(mark)[-2:])
    t.wait(mark, "pose", 10, lambda f: f["pose"] != t.SLEEPING)
    seldom.end()


DUST = {"type": "minecraft:dust", "color": [1.0, 0.2, 0.2], "scale": 1.5}
PLAIN = {"type": "minecraft:explosion"}
FADING = {"type": "minecraft:dust_color_transition", "from_color": [0.2, 1.0, 0.2], "to_color": [0.2, 0.2, 1.0], "scale": 2.0}


def explosion(**more):
    # Vanilla sends the small particle when no block may change, else the large one from a radius of 2 on; `trigger` breaks nothing.
    return {"type": "minecraft:explode", "radius": 3.0, "block_interaction": "none", "small_particle": PLAIN, "large_particle": PLAIN, "sound": "minecraft:entity.generic.explode"} | more


BURSTS = {  # what a blow does: the effect, and which packet carries the particle
    "plain": (explosion(), "boom"),
    "small_particle": (explosion(small_particle=DUST), "boom"),
    "large_particle": (explosion(large_particle=DUST, block_interaction="trigger"), "boom"),
    "block_particles": (explosion(block_particles=[{"particle": DUST, "scaling": 0.5, "speed": 1.0, "weight": 1}, {"particle": FADING, "weight": 2}], block_interaction="trigger"), "boom"),
    "small_particle_fading": (explosion(small_particle=FADING), "boom"),
    "spawn_particles": ({"type": "minecraft:spawn_particles", "particle": DUST, "speed": 1.0, "horizontal_position": {"type": "in_bounding_box"}, "vertical_position": {"type": "in_bounding_box"},
                         "horizontal_velocity": {"movement_scale": -0.2}, "vertical_velocity": {"base": 0.1}}, "particles"),
}


def bursting_dust():
    """Enchantments out of a pack whose explosion or particles have options, such as the colour of dust: the client must bear each."""
    seldom.begin()
    pack = {"pack.mcmeta": wild.PACK["pack.mcmeta"]}
    for name, (effect, _) in BURSTS.items():
        pack[f"data/tour/enchantment/{name}.json"] = {
            "description": {"text": name}, "supported_items": "#minecraft:enchantable/melee_weapon", "weight": 2, "max_level": 1, "anvil_cost": 4, "slots": ["mainhand"],
            "min_cost": {"base": 10, "per_level_above_first": 20}, "max_cost": {"base": 60, "per_level_above_first": 20},
            "effects": {"minecraft:post_attack": [{"enchanted": "attacker", "affected": "victim", "effect": effect}]}}
    wild.write_pack(pack)
    t.bounce()
    for name, (_, packet) in BURSTS.items():
        seldom.begin()
        t.con(f"clear {t.N}", 0.2)
        hands.get(f'iron_sword[enchantments={{"tour:{name}":1}}]')
        t.con("summon cow 10.5 151 12.5 {NoAI:1b,PersistenceRequired:1b}", 0.3)
        hands.face(10.5, 152, 12.5, at=(10.5, 10.4))
        mark = t.poll()
        t.play(f"click left; wait 0.15; shot ax-{name}; wait 1.2")
        t.check(f"{name}: the blow does it", t.wait(mark, packet, 1, **({"what": "dust"} if packet == "particles" else {})), t.since(mark, "attack") or "no attack was sent")
        left = t.since(mark, "left")
        if not t.check(f"{name}: the client bears it", not left, "it left the game"):
            t.play(f"shot ax-{name}-lost")
            for line in open(f"{t.D}/game-{t.N}/logs/latest.log", errors="replace").read().splitlines()[-60:]:
                if "disconnected with reason" in line:
                    print("        the client:", line, flush=True)
            t.rc("stop", "client")
            time.sleep(1)
            t.join()
    seldom.end()


def crated():
    """In a chest boat with things in it over a restart: the player still sits there, and its chest is whole."""
    seldom.begin()
    things = '{id:"minecraft:emerald",count:5,Slot:3b}'
    held_over("oak_chest_boat", f"{{Items:[{things}]}}")
    kept = seldom.told("oak_chest_boat", "Items")
    t.check("oak_chest_boat: it keeps its things", "emerald" in kept and "5" in kept, kept)
    mark = t.poll()
    t.play("tap e; wait 0.8; shot ca-chest-boat")
    t.check("oak_chest_boat: its rider's key opens it", t.wait(mark, "open", 2) and t.wait(mark, "box", 1, id=t.ITEM["emerald"], n=5), t.since(mark, "box")[:2])
    t.play("tap esc; wait 0.4; tap shift 0.3; wait 0.5")
    seldom.end()


def hopping():
    """A hopper minecart over a restart: it keeps its things and still takes in what falls on it."""
    seldom.begin()
    t.con('summon hopper_minecart 10.5 151 10.5 {Items:[{id:"minecraft:coal",count:9,Slot:0b}]}', 0.4)
    t.bounce()
    t.check("hopper cart: there is one", count("hopper_minecart") == 1, count("hopper_minecart"))
    kept = seldom.told("hopper_minecart", "Items")
    t.check("hopper cart: it keeps its things", "coal" in kept and "9" in kept, kept)
    t.con('summon item 10.5 152 10.5 {Item:{id:"minecraft:emerald",count:2}}', 2)
    kept = seldom.told("hopper_minecart", "Items")
    t.check("hopper cart: it takes in what falls on it", "emerald" in kept, kept)
    seldom.end()


def afoot():
    """A tame, saddled horse beside its owner over a restart: whole, and it lets them mount by a click."""
    seldom.begin()
    owner = explore.uuid_of_player()
    t.con(f"summon horse 10.5 151 10.5 {{Tame:1b,Owner:[I; {owner}],PersistenceRequired:1b,NoAI:1b,Variant:3,Health:11f,{seldom.SADDLE}}}", 0.4)
    asked = ("Tame", "Owner", "Variant", "Health", "equipment", "attributes")
    before = {k: seldom.told("horse", k) for k in asked}
    t.need("horse on foot: it is tame", before["Tame"] == "1b" and owner in before["Owner"], before)
    t.bounce()
    t.check("horse on foot: there is one", count("horse") == 1, count("horse"))
    now = {k: seldom.told("horse", k) for k in asked}
    if float(now["Health"].rstrip("f") or 0) - 11 in (1, 2):  # a horse heals a point about every 45 seconds by itself
        now["Health"] = before["Health"]
    t.check("horse on foot: just as it was", now == before, {k: (before[k], now[k]) for k in asked if now[k] != before[k]})
    t.con("data merge entity @e[type=horse,limit=1] {NoAI:0b}", 0.05)
    x, _, z = seldom.place("horse")
    hands.face(x, 152.2, z, at=(x, z - 2.4))
    mark = t.poll()
    t.play("click right; wait 0.6; shot cb-horse-after")
    t.check("horse on foot: a click mounts it", t.wait(mark, "riders", 2, lambda f: any(p in f["ids"] for p in t.mine())), t.since(mark, "riders"))
    t.play("tap shift 0.3; wait 0.5")
    seldom.end()


def shouldered():
    """A parrot on the shoulder over a restart: it still sits there, and is its owner's when it flies off."""
    seldom.begin()
    owner = explore.uuid_of_player()
    on = lambda: "parrot" in t.con(f"data get entity {t.N} ShoulderEntityLeft", 0.1).partition("entity data:")[2]
    t.tp(10.5, 151, 10.5, 0, 0)
    t.con(f"summon parrot 11.5 151 11.5 {{Owner:[I; {owner}],Variant:1,Sitting:0b,PersistenceRequired:1b}}", 0.1)
    for turn in range(16):  # it settles when its flight happens to touch its owner
        for _ in range(8):
            time.sleep(0.6)
            if on():
                break
        if on():
            break
        t.tp(3.5 if turn % 2 == 0 else 17.5, 151, 10.5, 0, 0)
    t.need("parrot: it settles on the shoulder", on(), "not within 80 s")
    mark = t.bounce()
    t.check("parrot: it is still on the shoulder", on(), t.con(f"data get entity {t.N} ShoulderEntityLeft", 0.1).strip()[-120:])
    t.check("parrot: and nowhere else", count("parrot") == 0, count("parrot"))
    t.play("tap f5; wait 0.5; shot cc-shoulder; tap f5; tap f5; wait 0.2")
    mark = t.poll()
    t.play("tap space; wait 1")
    t.check("parrot: a jump makes it leave", t.wait(mark, "add", 3, name="parrot"), "it did not come")
    t.check("parrot: it is one, and its owner's", count("parrot") == 1 and owner in seldom.told("parrot", "Owner"), (count("parrot"), seldom.told("parrot", "Owner")))
    t.check("parrot: of the same colour", seldom.told("parrot", "Variant") == "1", seldom.told("parrot", "Variant"))
    seldom.end()


def spilled():
    """`/kill` on a vehicle with a chest: what was in it lies there and can be picked up; the vehicle itself is not dropped."""
    seldom.begin()
    for kind in ("chest_minecart", "hopper_minecart", "oak_chest_boat"):
        t.con("kill @e[type=item]", 0.05)
        t.con(f"clear {t.N}", 0.1)
        t.tp(3.5, 151, 3.5, -45, 10, settle=0.3)
        t.con(f'summon {kind} 10.5 151 10.5 {{Items:[{{id:"minecraft:diamond",count:3,Slot:0b}},{{id:"minecraft:bread",count:2,Slot:4b}}]}}', 0.3)
        t.need(f"{kind}: it is there with its things", "diamond" in seldom.told(kind, "Items"), seldom.told(kind, "Items"))
        said = t.con(f"kill @e[type={kind}]", 0.6)
        t.check(f"{kind}: it is gone", count(kind) == 0, said.strip()[-100:])
        t.check(f"{kind}: its things lie there", count("item") == 2, f"{count('item')} items lie there")
        t.play(f"shot cd-{kind}")
        t.con(f"tp @e[type=item] {t.N}", 1)  # they jump off to all sides
        for item, n in (("diamond", 3), ("bread", 2)):
            t.check(f"{kind}: {item} can be picked up", *has(item, n))
        t.check(f"{kind}: `/kill` drops no vehicle", t.have(kind) == 0, t.inventory())
    seldom.end()


def settled():
    """What commands set for the whole server, over a restart, as a player sees it; and a tag that was taken away stays away."""
    seldom.begin()
    asks = (("gamerule random_tick_speed 717", "gamerule random_tick_speed", "717"), ("worldborder set 4873", "worldborder get", "4873"),
            ("execute in minecraft:the_nether run worldborder set 321", "execute in minecraft:the_nether run worldborder get", "321"),
            ("scoreboard players set Berta kept 41", "scoreboard players get Berta kept", "41"), ("bossbar set a:b value 43", "bossbar get a:b value", "43"),
            ("data merge storage a:b {x:47}", "data get storage a:b x", "47"), ("team add reds", "team list", "reds"), ("forceload add 1600 1600", "forceload query 1600 1600", "is marked"))
    for line in ("difficulty hard", 'scoreboard objectives add kept dummy "Kept"', "scoreboard objectives setdisplay sidebar kept", 'bossbar add a:b "Held"', f"bossbar set a:b players {t.N}", "bossbar set a:b max 50",
                 "gamerule advance_time false", "gamerule advance_weather false", "time set 5000", "weather thunder 100000", f"tag {t.N} add one", f"tag {t.N} add two"):
        t.con(line, 0.05)
    answer = lambda line: t.con(line, 0.15).strip()[-160:]
    for line, ask, says in asks:
        t.con(line, 0.1)
        t.need(f"settings: {ask}", says in answer(ask), answer(ask))
    t.bounce()
    t.con(f"tag {t.N} remove one", 0.1)
    mark = t.bounce()
    for _, ask, says in asks:
        t.check(f"settings, after it: {ask}", says in answer(ask), answer(ask))
    left = answer(f"tag {t.N} list")
    t.check("settings: the tag taken away is gone, the other is there", "two" in left and "one" not in left.split("tags:")[-1], left)
    t.check("settings: the client sees the border", (t.since(mark, "border") or [{}])[0].get("size") == 4873, t.since(mark, "border"))
    t.check("settings: the client sees the bar", t.since(mark, "boss", op=0), "no bar was sent")
    t.check("settings: the client sees the storm", t.since(mark, "game", event=1) or t.since(mark, "game", event=7), t.since(mark, "game")[-4:])
    clock = t.con("time query day", 0.1).strip()[-80:]
    t.check("settings: the time stands still", "5000" in clock, clock)
    t.play("wait 1; shot ce-settings")
    said = answer("difficulty")  # `/difficulty` changes the world alone: at each start vanilla takes the one of server.properties, here none, so easy
    t.check("settings: the difficulty is the one of server.properties again", "Easy" in said, said)
    for line in ("worldborder set 59999968", "execute in minecraft:the_nether run worldborder set 59999968", "scoreboard objectives remove kept", "bossbar remove a:b", "team remove reds", "forceload remove all",
                 "gamerule random_tick_speed 3", "gamerule advance_time true", "gamerule advance_weather true", "weather clear", "time set noon", "difficulty normal"):
        t.con(line, 0.05)
    seldom.end()


def rolled_leaving():
    """Leaving while the credits roll: the effects of now are kept, not those of when the player came. In a world of its own."""
    seldom.begin()
    t.con(f"effect give {t.N} haste 600", 0.2)
    t.rc("stop", "client")
    time.sleep(1)
    t.join()
    t.con(f"effect clear {t.N}", 0.1)
    t.con(f"effect give {t.N} speed 600 1", 0.1)
    t.con(f"attribute {t.N} luck base set 5", 0.1)
    t.con(f"{journeys.IN_END} run tp {t.N} 40.5 90 0.5 90 0", 4)
    for line in ("fill 36 88 -4 44 88 5 obsidian", "fill 36 89 -4 44 93 5 air", "setblock 38 89 0 end_portal"):
        t.con(f"{journeys.IN_END} run {line}", 0.05)
    mark = t.poll()
    t.con(f"{journeys.IN_END} run tp {t.N} 38.5 89.1 0.5 90 0")
    t.need("leaving in the credits: they come", t.wait(mark, "game", 5, event=4))
    t.play("wait 1")
    t.rc("stop", "client")
    time.sleep(1)
    mark = t.poll()
    t.rc("client", port=t.VIA)
    t.need("leaving in the credits: joining again", t.wait(mark, "join", 70), "no join")
    time.sleep(5)
    left = t.con(f"data get entity {t.N} active_effects", 0.1).partition("entity data:")[2]
    t.check("leaving in the credits: the effect of now is kept", "minecraft:speed" in left, left.strip()[:160])
    t.check("leaving in the credits: the old one does not come back", "minecraft:haste" not in left, left.strip()[:160])
    luck = t.con(f"attribute {t.N} luck base get", 0.1).strip()[-80:]
    t.check("leaving in the credits: the attribute is kept", "5.0" in luck, luck)
    mark = t.poll()
    t.play("shot cf-after-credits")
    journeys.back()
    t.con(f"attribute {t.N} luck base set 0", 0.05)
    seldom.end()
