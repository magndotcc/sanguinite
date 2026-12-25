"""Scenes about everything a player does with the hands, for scenes.py (`t` is that module). They need DIR/names.json, see names.py.
Things are aimed at by looking at their place, and clicked with the real mouse."""
import json, math, re, time
import battle, wild

t = None
EYE = 1.62


def items():
    """Every item's number, by its name."""
    if "arrow" not in t.ITEM:
        t.ITEM.update({n: i for i, n in enumerate(json.load(open(f"{t.D}/names.json"))["item"])})


def stage(mode="survival"):
    items()
    battle.arena()
    t.con("time set noon", 0.05)
    t.con(f"gamemode {mode} {t.N}", 0.05)


def face(x, y, z, at=(10.5, 5.5), settle=0.4, feet=151):
    """Puts the player at a place, looking at a point."""
    dx, dy, dz = x - at[0], y - feet - EYE, z - at[1]
    yaw, pitch = math.degrees(math.atan2(-dx, dz)), -math.degrees(math.atan2(dy, math.hypot(dx, dz)))
    t.tp(at[0], feet, at[1], round(yaw, 1), round(pitch, 1), settle=settle)


def get(item, n=1):
    """Gives an item, maybe with components, into the selected hand."""
    name = item.split("[")[0]
    mark = t.poll()
    t.con(f"give {t.N} {item} {n}", 0.05)
    if not t.wait(mark, "item", 2, id=t.ITEM[name]):
        raise t.Broken(f"the client was not told of {name}")
    t.hold(name)


def hp(tag):
    m = re.search(r"data: (-?[\d.]+)f", t.con(f"data get entity @e[tag={tag},limit=1] Health", 0.05))
    return float(m[1]) if m else None


def heard(mark, name):
    return t.wait(mark, "sound", 0.5, lambda f: name in str(f["name"]))


def health():
    return t.last("health")["health"]


# ---- eating and drinking

def meals():
    stage()
    mark = t.poll()
    t.con(f"effect give {t.N} hunger 4 255 true")
    if not t.wait(mark, "health", 5, lambda f: f["food"] <= 10):
        raise t.Broken("the food bar does not go down")
    t.con(f"effect clear {t.N}", 0.6)
    get("mushroom_stew")
    before, mark = t.last("health")["food"], t.poll()
    t.play("hold right; wait 2; release right; wait 0.4")
    t.check("stew gives 6 food", t.last("health")["food"] == min(20, before + 6), f"{before} -> {t.last('health')['food']}")
    t.check("the bowl stays", t.have("bowl") == 1 and not t.have("mushroom_stew"), t.inventory())
    get("potion[potion_contents={potion:\"minecraft:swiftness\"}]")
    mark = t.poll()
    t.play("hold right; wait 2; release right; wait 0.4")
    f = t.wait(mark, "effect", 1, effect="speed")
    t.check("a potion of swiftness works", f and f["level"] == 0 and 3500 < f["ticks"] <= 3600, f)
    t.check("the bottle stays", t.have("glass_bottle") == 1 and not t.have("potion"), t.inventory())
    get("milk_bucket")
    mark = t.poll()
    t.play("hold right; wait 2; release right; wait 0.4")
    t.check("milk takes the effect away", t.wait(mark, "uneffect", 1, effect="speed"), t.since(mark, "uneffect"))
    t.check("the bucket stays", t.have("bucket") == 1 and not t.have("milk_bucket"), t.inventory())


# ---- fighting

def blows():
    """What single hits do, measured on golems that do not move."""
    stage()
    for tag, x in (("a", 10.5), ("b", 12.0)):
        t.con(f'summon iron_golem {x} 151 7.6 {{NoAI:1b,Tags:["{tag}"]}}', 0.05)
    get("iron_sword")
    face(10.5, 152.4, 7.6, settle=1)
    mark = t.poll()
    t.play("click; wait 0.3")
    if not t.check("a full blow takes 6", hp("a") == 94, f"100 -> {hp('a')}"):
        t.need("the client attacks", t.since(mark, "attack"))
    t.check("it sweeps the one beside", hp("b") == 99, f"100 -> {hp('b')}")
    t.check("the sweep is heard", heard(mark, "attack.sweep"))
    time.sleep(1)
    before = hp("a")
    t.play("click; wait 0.45; click; wait 0.3")
    t.check("a hasty blow takes less", before - 12 < hp("a") < before - 7, f"{before} -> {hp('a')} with a full and a hasty one")
    time.sleep(1)
    before, mark = hp("a"), t.poll()
    t.play("tap space; wait 0.33; click; wait 0.4")
    t.check("a blow in falling is critical, 9", abs(before - hp("a") - 9) < 0.01, f"{before} -> {hp('a')}")
    t.check("and shown so", heard(mark, "attack.crit") and t.wait(mark, "animate", 0.5, action=1), "no sound or no animation")


def killed(kind, f, mark, drops):
    t.check(f"the {kind} dies", t.wait(mark, "event", 1.5, id=f["id"], event=t.DEATH), f"{len(t.since(mark, 'hurt', id=f['id']))} hits landed")
    t.check(f"the {kind} is removed", t.wait(mark, "gone", 2.5, lambda g: f["id"] in g["ids"]))
    t.check(f"the {kind} gives experience", t.wait(mark, "add", 1, name="experience_orb") or t.wait(mark, "xp", 1, lambda f: f["total"] > 0))
    if drops:
        t.check(f"the {kind} drops something", t.wait(mark, "add", 1, name="item") or t.since(mark, "take"))


def hunt():
    """A cow by the sword, a skeleton by the bow."""
    stage()
    get("iron_sword")
    cow = battle.one("cow", z=7.8, more='{Tags:["c"]}')
    face(10.5, 151.8, 7.8, settle=1)
    mark = t.poll()
    for _ in range(3):  # it walks about, so a blow may miss
        m = next(m for m in wild.mobs(["cow"]) if m["id"] == cow["id"])
        face(m["x"], 151.8, m["z"], at=(round(m["x"], 1), round(m["z"] - 2.3, 1)), settle=0.1)
        t.play("click; wait 0.3")
        if t.since(mark, "hurt", id=cow["id"]):
            break
    t.check("the cow is hurt and pushed", t.wait(mark, "hurt", 1, id=cow["id"], source=None) and t.wait(mark, "push", 1, id=cow["id"]), f"health {hp('c')}")
    for _ in range(9):
        m = [m for m in wild.mobs(["cow"]) if m["id"] == cow["id"]]
        if not m or t.since(mark, "event", id=cow["id"], event=t.DEATH):
            break
        face(m[0]["x"], 151.8, m[0]["z"], at=(round(m[0]["x"], 1), round(m[0]["z"] - 1.8, 1)), settle=0.08)
        t.play("click; wait 0.5")
    killed("cow", cow, mark, True)
    t.con("kill @e[type=item]", 0.05)
    t.con(f"clear {t.N}", 0.2)
    t.give("arrow", 8)
    get("bow")
    bones = battle.one("skeleton", z=14.5, more='{NoAI:1b,equipment:{head:{id:"stone"}}}')
    face(10.5, 152.3, 14.5)
    mark = t.poll()
    for _ in range(5):
        t.play("hold right; wait 1.15; release right; wait 0.6")
        if t.since(mark, "event", id=bones["id"], event=t.DEATH):
            break
    shots = len(t.since(mark, "add", name="arrow"))
    t.check("the bow shoots", shots and t.have("arrow") == 8 - shots, f"{shots} arrows flew, {t.have('arrow')} of 8 left")
    t.check("arrows hit the skeleton", t.since(mark, "hurt", id=bones["id"], by="arrow"))
    killed("skeleton", bones, mark, False)


def guard():
    """Armour, shield and totem."""
    stage()
    t.con(f"effect clear {t.N}", 0.1)  # the totem of a run before still heals
    get("iron_chestplate")
    face(10.5, 153, 20)
    t.play("click right; wait 0.4")
    t.told("armour is put on by a click", f"items entity {t.N} armor.chest iron_chestplate")
    t.con("gamerule natural_health_regeneration false", 0.2)  # who is full of food heals before one has looked
    before = health()
    t.con(f"damage {t.N} 4 minecraft:mob_attack", 0.4)
    t.check("armour takes its part", abs(before - health() - 3.36) < 0.05, f"{before} -> {health()}, 3.36 less expected")
    t.con("gamerule natural_health_regeneration true", 0.1)
    t.heal()
    get("shield")
    face(10.5, 152.5, 14.5)
    battle.one("skeleton", z=14.5, more='{equipment:{head:{id:"stone"},mainhand:{id:"bow"}}}')
    t.play("hold right; wait 0.8")
    mark = t.poll()  # what flew before the shield was up doesn't count
    t.play("wait 7; shot 60-shield")
    hits = [f for f in t.since(mark, "hurt") if f["id"] in t.mine() and f["by"] == "arrow"]
    flew = len(t.since(mark, "add", name="arrow"))
    t.check("the shield stops arrows", flew and heard(mark, "shield.block") and not hits, f"{flew} arrows, {len(hits)} hurt")
    t.play("release right")
    t.con("kill @e[type=!player]", 0.05)
    t.con(f"clear {t.N}", 0.2)
    get("totem_of_undying")
    mark = t.poll()
    t.con(f"damage {t.N} 100 minecraft:mob_attack", 0.3)
    t.play("shot 61-totem; wait 0.5")
    t.check("the totem saves", not t.since(mark, "died") and t.wait(mark, "event", 1, event=35), f"health {health()}")
    t.check("and is used up", not t.have("totem_of_undying"))
    t.check("and gives its effects", {"regeneration", "absorption", "fire_resistance"} <= {f["effect"] for f in t.since(mark, "effect")}, [f["effect"] for f in t.since(mark, "effect")])


# ---- throwing, fishing, buckets

def throws():
    stage()
    t.give("snowball", 4)
    t.hold("snowball")
    face(10.5, 152, 14)
    mark = t.poll()
    t.play("click right; wait 0.8")
    t.check("a snowball flies", t.since(mark, "add", name="snowball"))
    t.check("one is gone", t.have("snowball") == 3, t.have("snowball"))
    t.con(f"clear {t.N}", 0.2)
    t.give("ender_pearl", 2)
    t.hold("ender_pearl")
    face(10.5, 152.6, 14, at=(10.5, 2.5))
    mark = t.poll()
    t.play("click right; wait 0.3")
    t.check("a pearl flies and cools down", t.since(mark, "add", name="ender_pearl") and t.wait(mark, "cooldown", 0.5, ticks=20), t.since(mark, "cooldown"))
    p = t.wait(mark, "put", 3)
    t.check("the pearl brings the player along", p, "no teleport in 3 s")
    t.check("and hurts by 5", t.wait(mark, "health", 1, lambda f: f["health"] == 15), health())
    t.con(f"clear {t.N}", 0.2)
    get('splash_potion[potion_contents={potion:"minecraft:poison"}]')
    t.tp(10.5, 151, 8.5, 0, 90)
    mark = t.poll()
    t.play("click right; wait 0.8; shot 62-splash")
    t.check("a splash potion bursts", heard(mark, "splash_potion.break") or t.wait(mark, "effect", 0.5), "neither sound nor effect")
    t.check("and poisons who stands there", t.wait(mark, "effect", 1, effect="poison"), t.since(mark, "effect"))
    t.check("it is used up", not t.have("splash_potion"))
    t.con(f"effect clear {t.N}")
    t.heal()


def fishing():
    stage()
    t.con("fill 5 146 8 16 150 19 stone", 0.05)
    t.con("fill 6 147 9 15 150 18 water", 0.05)
    get("fishing_rod[enchantments={lure:3}]")
    face(10.5, 151, 13.5)
    mark = t.poll()
    t.play("click right; wait 1.5; shot 63-fishing")
    if t.check("the float is cast", t.since(mark, "add", name="fishing_bobber")):
        bite = t.wait(mark, "sound", 28, lambda f: "fishing_bobber.splash" in str(f["name"]))
        if t.check("a fish bites", bite, "none in 28 s with Lure III"):
            t.play("click right; wait 1.5")
            t.check("something is caught", t.since(mark, "add", name="item") and t.wait(mark, "take", 2), t.inventory())
            t.check("fishing gives experience", t.wait(mark, "add", 1, name="experience_orb") or t.wait(mark, "xp", 1))
    t.con("fill 5 146 8 16 149 19 air", 0.05)


def once():
    """A right click that uses the item once. A client that stands still for a moment takes one click for two uses, which pour and take up again."""
    for _ in range(4):
        mark = t.poll()
        t.play("click right; wait 0.4")
        if len(t.since(mark, "use_item")) % 2 or not t.since(mark, "use_item"):
            return


def buckets():
    stage()
    for full, block, z in (("water_bucket", "water", 8), ("lava_bucket", "lava", 12)):
        t.con(f"fill 9 149 {z - 1} 11 149 {z + 1} stone", 0.05)
        t.con(f"setblock 10 150 {z} air", 0.05)  # a pit, so that nothing flows about
        get(full)
        face(10.5, 150.1, z + 0.5, at=(10.5, z - 0.6))
        once()
        t.told(f"{full} pours", f"block 10 150 {z} {block}[level=0]")
        t.check("the bucket is empty", t.have("bucket") == 1 and not t.have(full), t.inventory())
        once()
        t.told(f"the {block} is taken up again", f"block 10 150 {z} air")
        t.check(f"{full} is full again", t.have(full) == 1, t.inventory())
        t.con(f"clear {t.N}", 0.2)
    battle.one("cow", z=8, more="{NoAI:1b}")
    get("bucket")
    face(10.5, 151.8, 8)
    t.play("click right; wait 0.4")
    t.check("a cow gives milk", t.have("milk_bucket") == 1, t.inventory())


# ---- animals

def farm():
    stage()
    sheep = battle.one("sheep", z=8, more="{NoAI:1b}")
    get("shears")
    face(10.5, 151.8, 8)
    mark = t.poll()
    t.play("click right; wait 0.4; shot 64-shorn")
    t.check("a sheep is shorn", heard(mark, "sheep.shear") and t.wait(mark, "add", 1, name="item"))
    t.told("the server knows it", "entity @e[type=sheep,nbt={Sheared:1b}]")
    get("name_tag[custom_name='Bob']")
    t.play("click right; wait 0.4")
    t.told("a name tag names it", "entity @e[type=sheep,name=Bob]")
    t.check("the tag is used up", not t.have("name_tag"))
    get("lead")
    mark = t.poll()
    t.play("click right; wait 0.4; shot 65-lead")
    f = t.wait(mark, "leash", 1, id=sheep["id"])
    t.check("a lead ties it to the player", f and f["to"], t.since(mark, "leash"))
    t.con("kill @e[type=!player]", 0.05)
    t.con(f"clear {t.N}", 0.2)
    t.con("fill 8 151 7 13 152 7 glass", 0.05)
    t.con("fill 8 151 10 13 152 10 glass", 0.05)
    t.con("fill 8 151 8 8 152 9 glass", 0.05)
    t.con("fill 13 151 8 13 152 9 glass", 0.05)
    t.con("fill 9 151 7 12 152 7 air", 0.05)  # open towards the player
    t.con("fill 9 151 7 12 151 7 oak_slab", 0.05)
    a, b = battle.one("cow", 9.6, 8.8), battle.one("cow", 12.2, 8.8)
    t.give("wheat", 4)
    t.hold("wheat")
    mark = t.poll()
    for cow in (a, b):
        for _ in range(4):  # it walks about, so a click may miss
            m = next(m for m in wild.mobs(["cow"]) if m["id"] == cow["id"])
            face(m["x"], m["y"] + 0.9, m["z"], at=(round(m["x"], 1), 6.4), settle=0.15)
            t.play("click right; wait 0.3")
            if t.since(mark, "event", event=18, id=cow["id"]):
                break
    t.check("both cows fall in love", {f["id"] for f in t.since(mark, "event", event=18)} >= {a["id"], b["id"]}, f"{t.have('wheat')} of 4 wheat left")
    calf = t.wait(mark, "add", 12, name="cow")
    t.play("shot 66-calf")
    t.check("a calf is born", calf and next((m for m in wild.mobs(["cow"]) if m["id"] == calf["id"]), {"data": {}})["data"].get("16"), "no small cow in 12 s")
    t.con("fill 0 151 0 20 155 20 air", 0.05)
    t.con("kill @e[type=!player]", 0.05)
    t.give("pig_spawn_egg", 2)
    t.hold("pig_spawn_egg")
    face(10.5, 151, 8.5)
    mark = t.poll()
    t.play("click right; wait 0.5")
    t.check("a spawn egg makes a pig", t.since(mark, "add", name="pig") and t.have("pig_spawn_egg") == 1, f"{t.have('pig_spawn_egg')} of 2 left")


# ---- riding and decorating

def cart():
    stage()
    t.con("fill 10 151 3 10 151 18 rail", 0.05)
    get("minecart")
    face(10.5, 151.1, 8.5, at=(12.5, 7))
    mark = t.poll()
    t.play("click right; wait 0.5")
    c = t.wait(mark, "add", 1, name="minecart")
    if not t.check("a minecart is put on the rails", c and not t.have("minecart"), t.inventory()):
        c = battle.one("minecart", 10.5, 8.5)
    face(c["x"], 151.4, c["z"], at=(12.5, 7))
    mark = t.poll()
    t.play("click right; wait 0.6; shot 67-cart")
    sits = t.check("the player sits in it", t.wait(mark, "riders", 1, lambda f: f["ids"], on=c["id"]), t.since(mark, "riders"))
    if sits:
        t.play("down w; wait 2; up w; wait 0.2")
        m = [m for m in wild.mobs(["minecart"]) if m["id"] == c["id"]]
        t.check("it can be pushed along", m and abs(m[0]["z"] - c["z"]) > 0.2, f"{m and m[0]['z'] - c['z']:.2f} blocks")
        t.play("tap shift 0.3; wait 0.6")
        t.check("getting out", t.wait(mark, "riders", 1, lambda f: not f["ids"], on=c["id"]))


def decor():
    stage()
    t.con("fill 6 151 9 14 154 9 oak_planks", 0.05)
    for item, kind, at in (("armor_stand", "armor_stand", (7.5, 151, 7.5)), ("item_frame", "item_frame", (10.5, 152.5, 9)), ("painting", "painting", (13.5, 152.5, 9))):
        get(item)
        face(*at, at=(at[0], 5.5))
        mark = t.poll()
        t.play("click right; wait 0.4")
        t.check(f"{item} is put up", t.wait(mark, "add", 1, name=kind), t.inventory())
        t.check(f"the {item} is used up", not t.have(item))
    get("diamond")
    face(10.5, 152.5, 9, at=(10.5, 6))
    t.play("click right; wait 0.4")
    t.told("the frame takes a diamond", 'entity @e[type=item_frame,nbt={Item:{id:"minecraft:diamond"}}]')
    get("iron_helmet")
    face(7.5, 152.5, 7.5, at=(7.5, 5.5))
    t.play("click right; wait 0.4")
    t.told("the armour stand puts a helmet on", "items entity @e[type=armor_stand] armor.head iron_helmet")
    t.tp(10.5, 151, 4, 0, 0)
    t.play("shot 68-decor")
    face(10.5, 152.5, 9, at=(10.5, 6))
    mark = t.poll()
    t.play("click; wait 0.6; click; wait 0.4")
    t.check("a frame hit twice falls", t.wait(mark, "gone", 1, lambda f: "item_frame" in f["types"]))


# ---- trading

OFFER = '{NoAI:1b,VillagerData:{profession:"minecraft:farmer",level:1,type:"minecraft:plains"},Offers:{Recipes:[{buy:{id:"minecraft:wheat",count:5},sell:{id:"minecraft:emerald",count:1},maxUses:3,xp:2,rewardExp:1b}]}}'


def trade():
    stage()
    battle.one("villager", z=7.8, more=OFFER)
    t.give("wheat", 12)
    face(10.5, 152.2, 7.8)
    mark = t.poll()
    t.play("tap 9; click right; wait 0.7; shot 69-trade")
    t.need("the window opens", t.wait(mark, "open", 1) and t.wait(mark, "offers", 1), "no window or no offers")
    o = t.last("offers")
    t.check("it shows the offer", len(o["offers"]) == 1 and o["offers"][0]["buy"] == {"id": t.ITEM["wheat"], "n": 5} and o["offers"][0]["max"] == 3, o)
    mark = t.poll()
    t.play("at 462 250; click; wait 0.5; shot 70-trade; at 820 284; click; wait 0.5; tap esc; wait 0.5; shot 71-traded")
    t.check("5 wheat become an emerald", t.have("wheat") == 7 and t.have("emerald") == 1, f"wheat {t.have('wheat')}, emerald {t.have('emerald')}")
    t.told("the stock goes down", "entity @e[type=villager,nbt={Offers:{Recipes:[{uses:1}]}}]")
    t.told("the villager learns", "entity @e[type=villager,nbt={Xp:2}]")
    t.check("the player gets experience", t.wait(mark, "add", 1, name="experience_orb") or t.wait(mark, "xp", 1))
    mark = t.poll()
    t.play("click right; wait 0.7; tap esc")
    o = t.wait(mark, "offers", 1)
    t.check("the window shows the use", o and o["offers"][0]["uses"] == 1, o)
    t.con("kill @e[type=villager]", 1.6)  # the dying one would stand in the way of the click
    battle.one("villager", z=7.8, more='{NoAI:1b,VillagerData:{profession:"minecraft:farmer",level:1,type:"minecraft:plains"}}')
    mark = t.poll()
    t.play("click right; wait 0.7; shot 72-farmer; tap esc")
    o = t.wait(mark, "offers", 1)
    t.check("a fresh farmer has two offers of its own", o and len(o["offers"]) == 2, o)


# ---- things in every place, over a restart

PLACES = [("block 2 151 2", "container.4", "diamond", 5), ("block 4 151 2", "container.0", "raw_iron", 7), ("block 6 151 2", "container.3", "gold_ingot", 9),
          ("block 8 151 2", "container.1", "apple", 3), ("block 12 151 2", "container.0", "potion", 1), ("block 14 151 2", "container.2", "book", 1),
          ("entity BmcTester", "hotbar.3", "stick", 11), ("entity BmcTester", "inventory.20", "string", 13), ("entity BmcTester", "weapon.offhand", "torch", 17),
          ("entity BmcTester", "armor.head", "iron_helmet", 1), ("entity BmcTester", "armor.feet", "iron_boots", 1), ("entity BmcTester", "enderchest.5", "emerald", 19),
          ("entity @e[type=armor_stand,limit=1]", "armor.chest", "iron_chestplate", 1), ("entity @e[type=item_frame,limit=1]", "contents", "clock", 1),
          ("entity @e[type=chest_minecart,limit=1]", "container.7", "coal", 21), ("entity @e[type=chicken,limit=1]", "weapon.mainhand", "feather", 1)]


def keeping():
    stage()
    for x, block in ((2, "chest"), (4, "furnace"), (6, "barrel"), (8, "shulker_box"), (12, "brewing_stand"), (14, "chiseled_bookshelf")):
        t.con(f"setblock {x} 151 2 {block}", 0.05)
    t.con("setblock 16 151 16 oak_planks", 0.05)
    for one in ("armor_stand 4.5 151 16.5", "item_frame 16.5 151.5 15.96 {Facing:2b}", "chest_minecart 7.5 151 16.5", "chicken 12.5 151 16.5 {NoAI:1b,PersistenceRequired:1b}"):
        t.con(f"summon {one}", 0.05)
    t.con('summon item 19.5 151 19.5 {Item:{id:"minecraft:clay_ball",count:23},PickupDelay:32767}', 0.05)
    held = []
    for where, slot, item, n in PLACES:
        where_ = where.replace("BmcTester", t.N)
        t.con(f"item replace {where_} {slot} with {item} {n}", 0.05)
        if t.ask_or_none(f"items {where_} {slot} {item}[count={n}]"):
            held.append((where_, slot, item, n))
        else:
            t.missing(f"{item} into {where} {slot}", "`item replace` or `execute if items` does not do it, so not judged")
    t.tp(10.5, 151, 10.5, 0, 0, settle=1)
    t.bounce()
    time.sleep(4)
    lost = [f"{item} in {where} {slot}" for where, slot, item, n in held if not t.ask_or_none(f"items {where} {slot} {item}[count={n}]", seconds=1)]
    t.check(f"everything is still in its place, {len(held)} of them", held and not lost, "; ".join(lost))
    t.told("a dropped item still lies there", 'entity @e[type=item,nbt={Item:{id:"minecraft:clay_ball",count:23}}]')
    t.play("tap e; wait 0.6; shot 73-kept; tap esc")


def vessels():
    """What was put by hand into a frame and a chest minecart, over a restart."""
    stage()
    t.con("setblock 7 152 9 oak_planks", 0.05)
    get("item_frame")
    face(7.5, 152.5, 9, at=(7.5, 6))
    t.play("click right; wait 0.4")
    get("diamond")
    t.play("click right; wait 0.4")
    shown = lambda: any(isinstance(v, dict) and v.get("id") == t.ITEM["diamond"] for m in wild.mobs(["item_frame"]) for v in m["data"].values())
    t.check("the client sees the diamond in the frame", shown(), [m["data"] for m in wild.mobs(["item_frame"])])
    t.play("click right; wait 0.4; click right; wait 0.4")
    t.told("two clicks turn it", "entity @e[type=item_frame,nbt={ItemRotation:2b}]")
    t.bounce()
    time.sleep(3)
    t.told("it is still turned", "entity @e[type=item_frame,nbt={ItemRotation:2b}]")
    face(7.5, 152.5, 9, at=(7.5, 6))
    t.play("shot 78-frame-after")
    t.told("the server still has the diamond in the frame", 'entity @e[type=item_frame,nbt={Item:{id:"minecraft:diamond"}}]')
    t.check("the client sees it", shown(), [m["data"] for m in wild.mobs(["item_frame"])])
    t.con(f"clear {t.N}", 0.2)
    battle.one("chest_minecart", 12.5, 8.5)
    t.give("coal", 21)
    x = 288 + 192 + 36 * t.slot("coal")  # a chest window of three rows, scale 2
    face(12.5, 151.4, 8.5, at=(12.5, 6.8))
    mark = t.poll()
    t.play("click right; wait 0.7; shot 74-cart-chest")
    t.need("a chest minecart opens", t.wait(mark, "open", 1))
    t.play(f"at {x} 508; wait 0.2; down shift; wait 0.1; click; wait 0.1; up shift; wait 0.4; shot 75-cart-filled; tap esc; wait 0.4")
    t.need("coal goes into it", t.ask_or_none(f"items entity {t.N} container.* coal") is False, "the player still has it")
    t.bounce()
    time.sleep(3)
    face(12.5, 151.4, 8.5, at=(12.5, 6.8))
    mark = t.poll()
    t.play("click right; wait 0.7; shot 76-cart-after; tap esc")
    t.check("the coal is still in the cart", t.wait(mark, "box", 1, id=t.ITEM["coal"], n=21), t.since(mark, "box")[:2])
