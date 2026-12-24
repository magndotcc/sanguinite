"""Scenes about mobs with rarer manners, for scenes.py (`t` is that module): the allay that fetches and dances, piglins and a warden that take
offence, and mobs that ride mobs. A server that stops or drops the player shows at once."""
import time
import hands, wild

t = None
HELMET = 'equipment:{head:{id:"minecraft:stone",count:1}}'  # else the sun burns them


def begin(mode="survival"):
    hands.stage(mode)
    for line in ("gamerule spawn_mobs false", "difficulty normal", "kill @e[type=!player]"):
        t.con(line, 0.05)


def end():
    for line in ("kill @e[type=!player]", "effect clear @a", "gamerule spawn_mobs true"):
        t.con(line, 0.05)


def told(kind, path):
    return t.con(f"data get entity @e[type={kind},limit=1] {path}", 0.1).partition("entity data:")[2].strip()


def allay():
    """It takes an item from the hand, fetches the same ones and brings them, gives its own back, dances to music and doubles for a shard."""
    begin()
    t.con("summon allay 10.5 151.6 10.5 {NoAI:1b,PersistenceRequired:1b}", 0.3)
    hands.get("bread")
    hands.face(10.5, 151.9, 10.5, at=(10.5, 8.5))
    t.play("shot w1-allay; click right; wait 0.6")
    t.need("the allay takes the bread", "bread" in told("allay", "equipment.mainhand"), told("allay", "equipment"))
    t.check("and the hand is empty", t.have("bread") == 0, t.have("bread"))
    t.con("data merge entity @e[type=allay,limit=1] {NoAI:0b}", 0.05)
    t.con('summon item 14.5 151.2 14.5 {PickupDelay:0s,Item:{id:"minecraft:bread",count:3}}', 0.05)
    t.con('summon item 4.5 151.2 14.5 {PickupDelay:0s,Item:{id:"minecraft:dirt",count:1}}', 0.05)
    end_at = time.time() + 30
    while t.have("bread") < 3 and time.time() < end_at:
        time.sleep(0.5)
    t.check("it brings the three others", t.have("bread") == 3, t.have("bread"))
    t.check("but leaves the dirt", t.have("dirt") == 0 and t.ask_or_none('entity @e[type=item,nbt={Item:{id:"minecraft:dirt"}}]'), t.have("dirt"))
    t.con("kill @e[type=item]", 0.05)
    t.con(f"clear {t.N}", 0.1)
    t.con("data merge entity @e[type=allay,limit=1] {NoAI:1b}", 0.05)
    t.con("tp @e[type=allay,limit=1] 10.5 151.6 10.5", 0.3)
    hands.face(10.5, 151.9, 10.5, at=(10.5, 8.5))
    t.play("click right; wait 0.6")
    t.check("an empty hand gets its bread back", t.have("bread") == 1, t.have("bread"))
    t.con("setblock 12 151 9 jukebox", 0.05)
    t.con(f"clear {t.N}", 0.1)
    hands.get("music_disc_cat")
    hands.face(12.5, 151.9, 9.5, at=(10.9, 7.9))
    t.play("click right; wait 1.5")
    t.check("the disc is in", t.ask_or_none("block 12 151 9 jukebox[has_record=true]"))
    hands.get("amethyst_shard")
    hands.face(10.5, 151.9, 10.5, at=(10.5, 8.5))
    t.play("click right; wait 0.8; shot w2-two-allays")
    there = wild.mobs(["allay"])
    t.check("dancing it doubles for a shard", len(there) == 2, len(there))
    t.con("setblock 12 151 9 air", 0.3)
    t.con("kill @e[type=allay]", 0.5)
    t.check("the server still answers", t.ask_or_none(f"entity {t.N}"))
    end()


def offended():
    """Piglins let a player in gold be, till gold is broken before their eyes; a struck warden hits back."""
    begin()
    t.con(f"effect give {t.N} resistance 120 3", 0.05)
    t.con(f"item replace entity {t.N} armor.head with golden_helmet", 0.05)
    t.con("setblock 10 151 9 gold_block", 0.05)
    hands.get("golden_pickaxe")
    hands.face(10.5, 151.5, 9.5, at=(10.5, 7.5))
    mark = t.poll()
    t.con('summon piglin 10.5 151 14.5 {IsImmuneToZombification:1b,CannotHunt:1b,equipment:{mainhand:{id:"minecraft:golden_sword",count:1}}}', 5)
    mine = lambda: [f for f in t.since(mark, "hurt") if f["id"] in t.players()]
    t.check("a piglin leaves a player in gold alone", not mine(), mine()[:1])
    t.play("hold left; wait 1.8; release left; wait 0.2; shot w3-piglin")
    t.need("the gold is broken", t.ask_or_none("block 10 151 9 air"))
    t.check("then it attacks", t.wait(mark, "hurt", 12, lambda f: f["id"] in t.players()), told("piglin", "Pos"))
    t.con("kill @e[type=!player]", 0.3)
    t.con(f"clear {t.N}", 0.1)
    t.heal()
    t.con(f"effect give {t.N} resistance 120 3", 0.05)
    hands.get("wooden_sword")
    t.con("summon warden 10.5 151 10.0 {PersistenceRequired:1b}", 0.4)
    hands.face(10.5, 152.6, 10.0, at=(10.5, 7.8), settle=0.2)
    mark = t.poll()
    t.play("click left; wait 0.3; shot w4-warden")
    t.check("the warden is struck", t.since(mark, "attack"), "no attack was sent")
    t.check("it hits back", t.wait(mark, "hurt", 14, lambda f: f["id"] in t.players()), told("warden", "anger")[:150])
    t.con("kill @e[type=!player]", 0.05)
    t.heal()
    end()


def jockeys():
    """A small zombie on a chicken, a skeleton on a spider and a pillager on a ravager: shown as riders, they come, hurt and are parted."""
    for beast, rider, data, seat in (("chicken", "zombie", "IsBaby:1b," + HELMET, "IsChickenJockey:1b,"), ("spider", "skeleton", 'equipment:{mainhand:{id:"minecraft:bow",count:1},head:{id:"minecraft:stone",count:1}}', ""),
                                     ("ravager", "pillager", 'equipment:{mainhand:{id:"minecraft:crossbow",count:1}}', "")):
        begin()
        t.con("time set midnight", 0.05)
        t.heal()
        t.con(f"effect give {t.N} resistance 60 3", 0.05)
        t.con(f"tp {t.N} 10.5 151 5.5 0 5", 0.5)
        mark = t.poll()
        t.con(f'summon {beast} 10.5 151 16.5 {{{seat}PersistenceRequired:1b,Passengers:[{{id:"minecraft:{rider}",PersistenceRequired:1b,{data}}}]}}', 0.05)
        b, r = t.wait(mark, "add", 3, name=beast), t.wait(mark, "add", 3, name=rider)
        t.need(f"{rider} and {beast} come to the client", b and r)
        t.check("the client is told who rides", t.wait(mark, "riders", 2, lambda f: f["on"] == b["id"] and r["id"] in f["ids"]), t.since(mark, "riders")[-3:])
        time.sleep(1.2)
        t.play(f"shot w5-{beast}")
        t.check(f"the {rider} still rides after a while", t.ask_or_none(f"entity @e[type={rider}]", f"as @e[type={beast}] on passengers"))
        at = next((m for m in wild.mobs([beast]) if m["id"] == b["id"]), None)
        t.check("they move together", at and abs(at["x"] - 10.5) + abs(at["z"] - 16.5) > 0.5, at and (at["x"], at["z"]))
        t.check("the player is hurt", t.wait(mark, "hurt", 20, lambda f: f["id"] in t.players()), told(beast, "Pos"))
        mark = t.poll()
        t.con(f"kill @e[type={beast}]", 0.05)
        t.check("the beast's death parts them", t.wait(mark, "riders", 3, lambda f: f["on"] == b["id"] and not f["ids"]) or t.wait(mark, "gone", 3, lambda f: b["id"] in f["ids"]))
        t.check(f"the {rider} goes on alone", t.ask_or_none(f"entity @e[type={rider}]"))
    end()
    t.heal()
    t.con("time set noon", 0.05)
