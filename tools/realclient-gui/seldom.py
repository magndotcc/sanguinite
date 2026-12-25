"""Scenes about mobs with rarer manners, for scenes.py (`t` is that module): the allay that fetches and dances, piglins and a warden that take
offence, and mobs that ride mobs. A server that stops or drops the player shows at once."""
import math, re, time
import battle, hands, wild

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
    for name in ("flying_speed", "movement_speed"):  # without a will of its own it would not dance, so it only gets no speed
        t.con(f"attribute @e[type=allay,limit=1] minecraft:{name} base set 0", 0.05)
    t.con("data merge entity @e[type=allay,limit=1] {NoAI:0b,NoGravity:1b,Motion:[0.0d,0.0d,0.0d]}", 0.05)
    t.con("setblock 12 151 9 jukebox", 0.05)
    t.con(f"clear {t.N}", 0.1)
    hands.get("music_disc_cat")
    hands.face(12.5, 151.9, 9.5, at=(10.9, 7.9))
    t.play("click right; wait 1.5")
    t.check("the disc is in", t.ask_or_none("block 12 151 9 jukebox[has_record=true]"))
    dances = next((m["data"] for m in wild.mobs(["allay"])), {})
    t.check("it dances to the music", dances.get("16") is True, dances)
    hands.get("amethyst_shard")
    t.con("tp @e[type=allay,limit=1] 10.5 151.6 10.5", 0.05)
    hands.face(10.5, 151.9, 10.5, at=(10.5, 8.5), settle=1.2)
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
    mine = lambda: [f for f in t.since(mark, "hurt") if f["id"] in t.mine()]
    t.check("a piglin leaves a player in gold alone", not mine(), mine()[:1])
    t.play("hold left; wait 1.8; release left; wait 0.2; shot w3-piglin")
    t.need("the gold is broken", t.ask_or_none("block 10 151 9 air"))
    t.check("then it attacks", t.wait(mark, "hurt", 12, lambda f: f["id"] in t.mine()), told("piglin", "Pos"))
    t.con("kill @e[type=!player]", 0.3)
    t.con(f"clear {t.N}", 0.1)
    t.heal()
    t.con(f"effect give {t.N} resistance 120 3", 0.05)
    hands.get("wooden_sword")
    t.con("summon warden 10.5 151 10.0", 0.4)  # with data of its own it would dig itself in at once
    mark = t.poll()
    for _ in range(5):
        t.con(f"execute at @e[type=warden,limit=1] positioned ~ ~ ~-2.2 run tp {t.N} ~ ~ ~", 0.05)
        t.con(f"execute as {t.N} at @s anchored eyes facing entity @e[type=warden,limit=1] eyes run tp @s ~ ~ ~ ~ ~", 0.15)
        t.play("click left; wait 0.2")
        if t.since(mark, "attack"):
            break
    t.play("shot w4-warden")
    t.check("the warden is struck", t.since(mark, "attack"), "no attack was sent")
    t.check("it hits back", t.wait(mark, "hurt", 14, lambda f: f["id"] in t.mine()), told("warden", "anger")[:150])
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
        for _ in range(16):  # it may take its time to set out
            at = next((m for m in wild.mobs([beast]) if m["id"] == b["id"]), None)
            if not at or abs(at["x"] - 10.5) + abs(at["z"] - 16.5) > 0.5:
                break
            time.sleep(0.5)
        t.check("they move together", at and abs(at["x"] - 10.5) + abs(at["z"] - 16.5) > 0.5, at and (at["x"], at["z"]))
        t.check("the player is hurt", t.wait(mark, "hurt", 20, lambda f: f["id"] in t.mine()), told(beast, "Pos"))
        mark = t.poll()
        t.con(f"kill @e[type={beast}]", 0.05)
        t.check("the beast's death parts them", t.wait(mark, "riders", 3, lambda f: f["on"] == b["id"] and not f["ids"]) or t.wait(mark, "gone", 3, lambda f: b["id"] in f["ids"]))
        t.check(f"the {rider} goes on alone", t.ask_or_none(f"entity @e[type={rider}]"))
    end()
    t.heal()
    t.con("time set noon", 0.05)


ARRIVES = ("login change_difficulty player_abilities set_held_slot update_recipes entity_event commands recipe_book_settings recipe_book_add "
           "set_player_team set_objective set_display_objective set_score player_position server_data player_info_update player_info_update "
           "initialize_border set_time set_default_spawn_position game_event:1 game_event:7 game_event:8 game_event:13 ticking_state ticking_step").split()


def arrives():
    """What a client is told when it joins comes in vanilla's order (`PlayerList.placeNewPlayer`), with rain, a team, a score, a bar and an effect."""
    begin()
    for line in ("weather rain", "team add early", f"team join early {t.N}", "scoreboard objectives add tally dummy", "scoreboard objectives setdisplay sidebar tally",
                 f"scoreboard players set {t.N} tally 7", "bossbar add seldom:bar Bar", f"bossbar set seldom:bar players {t.N}", f"effect give {t.N} night_vision 600 0"):
        t.con(line, 0.1)
    time.sleep(6)  # till it rains wholly
    t.rc("stop", "client")
    time.sleep(1)
    mark = t.poll()
    t.join()
    f = t.wait(mark, "came", 5)
    t.need("the order is noted", f)
    names = [n.replace("game_event ", "game_event:").split(" ")[0] for n in f["names"]]
    print("       ", " ".join(f["names"]), flush=True)
    got = names[:len(ARRIVES)]
    wrong = next((k for k, (a, b) in enumerate(zip(got, ARRIVES)) if a != b), None)
    t.check("all of it, in vanilla's order", got == ARRIVES, wrong is not None and f"place {wrong}: {got[wrong:wrong + 4]} where vanilla has {ARRIVES[wrong:wrong + 4]}")
    rest = names[len(ARRIVES):]
    where = [rest.index(n) if n in rest else -1 for n in ("boss_event", "update_mob_effect", "post_effects", "container_set_content")]
    t.check("then bar, effect, looks and inventory", -1 not in where and where == sorted(where), list(zip(("bar", "effect", "looks", "inventory"), where)))
    t.play("shot w0-arrived")
    for line in ("weather clear", "team remove early", "scoreboard objectives remove tally", "bossbar remove seldom:bar"):
        t.con(line, 0.05)
    end()


SADDLE = 'equipment:{saddle:{id:"minecraft:saddle",count:1}}'


def place(kind):
    return [float(x.strip(" d")) for x in told(kind, "Pos").strip("[]").split(",")]


def riding():
    """Mounting by a click, riding, jumping, the animal's window and getting off: horse, pig, strider on lava and camel; and taming a horse."""
    begin()
    for line in ("fill 0 151 0 20 153 20 air", "fill 0 151 19 20 154 19 glass", "fill 1 149 2 5 149 18 stone", "fill 1 150 2 5 150 18 lava", "fill 0 150 2 0 150 18 stone"):
        t.con(line, 0.05)
    rides = (("horse", 12.5, "Tame:1b," + SADDLE, None, 152.2), ("pig", 15.5, SADDLE, "carrot_on_a_stick", 151.5),
             ("strider", 4.5, SADDLE, "warped_fungus_on_a_stick", 151.8), ("camel", 9.5, "Tame:1b," + SADDLE, None, 152.2))
    me = lambda f: any(p in f["ids"] for p in t.mine())
    for kind, x, data, stick, high in rides:
        t.con("kill @e[type=!player]", 0.1)
        t.con(f"clear {t.N}", 0.1)
        stick and hands.get(stick)
        feet, z = (151, 5.5)
        t.con(f"summon {kind} {x} {feet} {z} {{NoAI:1b,PersistenceRequired:1b,Rotation:[0f,0f],{data}}}", 0.4)
        beside = 6.5 if kind == "strider" else x  # from the shore
        hands.face(x, high, z, at=(beside, z if kind == "strider" else z - 2.2))
        mark = t.poll()
        for _ in range(3):  # after a window the client may take the first click only to catch the pointer
            t.play("click right; wait 0.6")
            if t.since(mark, "riders"):
                break
        if not t.check(f"{kind}: a click mounts it", t.wait(mark, "riders", 2, me), t.since(mark, "riders")[-2:]):
            t.play(f"shot w6-{kind}-not-mounted")
            continue
        t.con(f"data merge entity @e[type={kind},limit=1] {{NoAI:0b}}", 0.1)
        t.con(f"rotate {t.N} 0 10", 0.3)
        a = place(kind)
        t.play("down w; wait 1; up w; wait 0.4" if not stick else "wait 1.5")
        b = place(kind)
        t.check(f"{kind}: it goes where the rider wants", b[2] - a[2] > 1 and abs(b[0] - a[0]) < 1.5, (a, b))
        t.check(f"{kind}: the rider is on it", t.ask_or_none(f"entity @s[name={t.N}]", f"as @e[type={kind},limit=1] on passengers"))
        t.play(f"shot w6-{kind}")
        if stick:
            t.play("click right; wait 0.4")
            worn = t.con(f"data get entity {t.N} SelectedItem", 0.1)
            t.check(f"{kind}: the stick wears off by urging", "damage" in worn, worn[-120:])
        if kind == "strider":
            t.check("strider: lava does not burn the rider", not [f for f in t.since(mark, "hurt") if f["id"] in t.mine()] and not t.ask_or_none(f"entity @a[name={t.N},nbt={{Fire:300s}}]"))
        if kind in ("horse", "camel"):
            t.con(f"tp @e[type={kind},limit=1] {x} 151 5.5 0 0", 0.5)
            low, jump = place(kind), t.poll()
            t.play("down space; wait 0.7; up space; wait 0.12")
            up = place(kind)
            if kind == "horse":
                t.check("horse: it jumps", up[1] > low[1] + 0.4, (low[1], up[1]))
            else:
                time.sleep(0.8)
                t.check("camel: it dashes", place(kind)[2] - low[2] > 3, (low, place(kind)))
                t.con("summon pig 14.5 151 14.5 {Tags:[\"guest\"]}", 0.1)
                t.con("ride @e[tag=guest,limit=1] mount @e[type=camel,limit=1]", 0.3)
                t.check("camel: a second one finds room", t.wait(jump, "riders", 2, lambda f: len(f["ids"]) == 2), t.since(jump, "riders")[-2:])
                t.play("shot w6-camel-two")
            time.sleep(0.8)
            jump = t.poll()
            t.play(f"tap e; wait 0.6; shot w6-{kind}-window")
            t.check(f"{kind}: its window opens", t.wait(jump, "mount", 1.5), "no mount_screen_open")
            t.play("tap esc; wait 0.3")
        if kind == "strider":  # not into the lava
            t.con("tp @e[type=strider,limit=1] 9.5 151 9.5", 0.5)
        mark = t.poll()
        t.play("tap shift 0.3; wait 0.5")
        t.check(f"{kind}: getting off", t.wait(mark, "riders", 2, lambda f: not me(f)), t.since(mark, "riders")[-2:])
        t.check(f"{kind}: the player stands apart", not t.ask_or_none(f"entity @s[name={t.N}]", f"as @e[type={kind},limit=1] on passengers"))
    t.con("kill @e[type=!player]", 1.5)
    t.con("kill @e[type=!player]", 0.3)  # what the dead dropped too: a wild horse rears at whoever clicks it with pork in the hand
    t.con(f"clear {t.N}", 0.1)
    t.con("summon horse 12.5 151 5.5 {Temper:100}", 0.4)
    mark = t.poll()
    for _ in range(4):
        t.con(f"execute at @e[type=horse,limit=1] positioned ~ ~ ~-2 run tp {t.N} ~ ~ ~", 0.05)
        t.con(f"execute as {t.N} at @s anchored eyes facing entity @e[type=horse,limit=1] eyes run tp @s ~ ~ ~ ~ ~", 0.15)
        t.play("click right; wait 0.4")
        if t.since(mark, "riders"):
            break
    t.play("shot w7-wild-horse")
    horse = next(iter(wild.mobs(["horse"])), None)
    t.check("a wild horse is mounted and tamed at last", horse and t.wait(mark, "event", 25, id=horse["id"], event=7), (told("horse", "Tame"), told("horse", "Temper"), t.since(mark, "riders")[-4:], [f["event"] for f in t.since(mark, "event") if horse and f["id"] == horse["id"]]))
    t.play("tap shift 0.3; wait 0.5")
    for line in ("fill 0 151 0 20 154 20 air", "fill 0 149 0 20 150 20 stone", "fill 0 150 0 20 150 20 grass_block"):
        t.con(line, 0.05)
    end()


WALK, RUN = 4.317, 5.612  # blocks a second on flat ground


def pace():
    """Walking and sprinting on flat ground, by the client's own packets: from the start, with speed, after eating on the run, after joining again."""
    begin()
    t.con("fill 7 150 0 13 150 100 stone", 0.1)
    t.con("fill 7 151 0 13 154 100 air", 0.1)
    begun = t.poll()

    def go(keys, seconds=5.0):
        """Blocks a second between the first second and the last packet, and whether all of it was on the ground."""
        t.con(f"tp {t.N} 10.5 151 1.5 0 0", 0.8)
        mark = t.poll()
        t.play(f"down {keys}; wait {seconds}; shot x0-{keys.replace(' ', '-')}; up {keys}; wait 0.3")
        at = t.since(mark, "at")
        way = [f for f in at if 20 < f["tick"] - at[0]["tick"] < seconds * 20]  # by the client's ticks: on a busy machine it stutters
        t.need("the player runs", len(way) > 20, len(at))
        return (way[-1]["z"] - way[0]["z"]) / (way[-1]["tick"] - way[0]["tick"]) * 20

    def both(when, times=1.0):
        for what, keys, want in (("walking", "w", WALK), ("sprinting", "ctrl w", RUN)):
            v = go(keys)
            print(f"        {when}: {what} {v:.3f} blocks a second, vanilla {want * times:.3f}", flush=True)
            t.check(f"{when}: {what} at vanilla's pace", abs(v / (want * times) - 1) < 0.03, f"{v:.3f}, not {want * times:.3f}")

    both("at first")
    t.con(f"effect give {t.N} speed 60 0", 0.3)
    both("with speed", 1.2)
    t.con(f"effect clear {t.N}", 0.3)
    both("when speed is over")
    mark = t.poll()
    t.con(f"effect give {t.N} hunger 20 255", 0.1)  # half hungry: at 6 and below nobody sprints; saturation left from before goes first
    t.need("the player gets hungry", t.wait(mark, "health", 15, lambda f: f["food"] <= 14), t.last("health"))
    t.con(f"effect clear {t.N}", 0.1)
    hands.get("bread", 8)
    t.con(f"tp {t.N} 10.5 151 1.5 0 0", 0.5)
    mark = t.poll()
    t.play("down ctrl w; wait 1; hold right; wait 2.2; release right; wait 1; up ctrl w; wait 0.3")
    t.check("it ate on the run", t.have("bread") < 8, t.have("bread"))
    both("after eating on the run")
    t.con(f"tp {t.N} 10.5 151 1.5 0 0", 0.5)
    t.play("down ctrl w; wait 1.5")
    t.rc("stop", "client")  # still sprinting
    time.sleep(1)
    t.join()
    t.play("up ctrl w; wait 0.3")
    t.con(f"effect give {t.N} saturation 2 5 true", 0.5)  # who is hungry cannot sprint
    both("after joining again")
    sent = sorted({(m[0], round(m[1], 3), m[2]) for f in t.since(begun, "attrs") for a in f["all"].values() for m in a["mods"]})
    print("        modifiers the server sent the player:", sent, flush=True)
    t.check("both boosts have vanilla's names", {m[0] for m in sent} == {"minecraft:sprinting", "minecraft:effect.speed"}, sent)
    t.con("fill 7 150 21 13 150 100 air", 0.05)
    end()


def strides():
    """Every tick around letting go of sprint and starting again, with and without a slow line: what the client moves tells its push in that
    tick, 0.098 for walking and 0.1274 for sprinting. A server that names the boost otherwise leaves it behind, or gives it twice."""
    begin()
    t.con("fill 7 150 0 13 150 100 stone", 0.1)
    t.con("fill 7 151 0 13 154 100 air", 0.1)
    t.con(f"effect give {t.N} saturation 100 0 true", 0.05)
    cases = (("sprint, let go, walk on", "down ctrl w; wait 1.3; up ctrl w; wait 0.06; down w; wait 0.9; up w; wait 0.4", 1),
             ("sprint, let go, sprint again at once", "down ctrl w; wait 1.3; up ctrl w; wait 0.06; down ctrl w; wait 0.9; up ctrl w; wait 0.4", 2),
             ("sprint, stop, sprint again after 0.3 s", "down ctrl w; wait 1.3; up ctrl w; wait 0.3; down ctrl w; wait 0.9; up ctrl w; wait 0.4", 2))
    try:
        for ms in (0, 80):
            t.rc("ask", f"delay {ms}")
            for name, keys, times in cases:
                t.con(f"tp {t.N} 10.5 151 1.5 0 0", 1)
                mark = t.poll()
                t.play(keys)
                time.sleep(0.4)
                at = {f["tick"]: f["z"] for f in t.since(mark, "at")}
                runs = [(f["tick"], f["action"]) for f in t.since(mark, "player_command")]
                first, final = min(at), max(at)
                z, line = at[first], {}
                for k in range(first, final + 1):
                    z = at.get(k, z)
                    line[k] = z
                step = {k: line[k] - line[k - 1] for k in range(first + 1, final + 1)}
                push = {k: step[k] - 0.546 * step[k - 1] for k in range(first + 2, final + 1)}
                stop = next((k for k, a in runs if a == "nosprint"), None)
                if not t.check(f"{name}, {2 * ms} ms: the client stops sprinting", stop, runs):
                    continue
                if times == 2 and [a for _, a in runs].count("sprint") < 2:
                    print(f"        {name}, {2 * ms} ms: the client did not notice the short stop, so this tells nothing: {runs}", flush=True)
                again = next((k for k, a in runs if a == "sprint" and k > stop), None)
                near = lambda k: " ".join(f"{push.get(i, 0):.3f}" for i in range(k - 2, k + 12))
                print(f"        {name}, {2 * ms} ms: push per tick from 2 before the stop: {near(stop)}; stop at {stop - first}, again at {again and again - first}", flush=True)
                sent = [(f["tick"] - first, [m for a in f["all"].values() for m in a["mods"]]) for f in t.since(mark, "attrs")]
                print("          the server's words:", sent, flush=True)
                late = [push[k] for k in push if k > stop and (again is None or k < again)]
                t.check(f"{name}, {2 * ms} ms: no boost is left behind", max(late, default=0) < 0.103, f"{max(late, default=0):.4f}, walking pushes 0.098")
                if again:
                    t.check(f"{name}, {2 * ms} ms: and none is doubled", max(push[k] for k in push if k >= again) < 0.134, f"{max(push[k] for k in push if k >= again):.4f}, sprinting pushes 0.1274")
    finally:
        t.rc("ask", "delay 0")
    t.con("fill 7 150 21 13 150 100 air", 0.05)
    end()


def homecoming():
    """Who slept far from the spawn, and dies before and twice after the server was started anew, comes back beside their bed, with nobody touching a bed."""
    begin()
    x, z = 400, 400
    t.con("gamerule players_sleeping_percentage 100", 0.05)
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"tp {t.N} {x}.5 156 {z}.5 0 30", 5)
    t.con(f"fill {x - 6} 150 {z - 6} {x + 6} 150 {z + 6} stone", 0.1)
    t.con(f"setblock {x} 151 {z + 3} red_bed[part=head,facing=south]", 0.05)
    t.con(f"setblock {x} 151 {z + 2} red_bed[part=foot,facing=south]", 0.05)
    t.con(f"tp {t.N} {x}.5 151 {z}.5 0 38", 0.5)
    t.con(f"gamemode survival {t.N}", 0.05)
    t.con("time set 14000", 1.2)
    mark = t.poll()
    t.play("click right; wait 1.5; shot y0-asleep")
    t.need("the player lies in bed", t.wait(mark, "pose", 2, pose=t.SLEEPING), [f["text"] for f in t.since(mark, "chat")][-2:])
    t.need("and gets up in the morning", t.wait(mark, "pose", 14, lambda f: f["pose"] != t.SLEEPING))
    data = lambda: t.con(f"data get entity {t.N} respawn", 0.1).partition("entity data:")[2].strip()[:160]
    print("        before the restart the server has", data(), flush=True)
    t.con(f"gamemode spectator {t.N}", 0.05)
    t.con(f"tp {t.N} 8.5 156 12.5", 4)  # far from the bed, whose chunk need not be loaded
    t.con(f"gamemode survival {t.N}", 0.05)
    for n in ("before the restart, a", "first", "second"):  # the one before shows whether it is the restart that matters
        if n == "first":
            t.con(f"tp {t.N} 8.5 151 12.5", 4)  # the bed's chunk need not be loaded when they join again
            t.bounce()
            print("        after it the server has", data(), flush=True)
        t.con(f"tp {t.N} 8.5 151 12.5", 2)
        mark = t.poll()
        t.con(f"kill {t.N}", 0.1)
        t.need(f"{n} death", t.wait(mark, "died", 4))
        t.play(f"wait 1.2; shot y1-{n.split()[0]}-death")
        mark = t.poll()
        t.respawn()
        time.sleep(3)
        t.play(f"shot y2-{n.split()[0]}-back")
        p = t.last("put")
        put = [f for f in t.since(mark, "put") if not f["relatives"]]
        p = put[-1] if put else p
        near = math.dist((p["x"], p["z"]), (x + 0.5, z + 2.5))
        lost = t.since(mark, "game", **{"event": 0})
        said = [f["text"] for f in t.since(mark, "chat") if "spawn.not_valid" in f["text"]]
        print(f"        {n} death: back at {p['x']:.1f} {p['y']:.1f} {p['z']:.1f}, {near:.0f} blocks from the bed; `no home bed` told: {bool(lost or said)}; the server has {data() or 'no bed'}", flush=True)
        t.check(f"{n} death: the player comes back beside the bed", near < 4, f"at {p['x']:.1f} {p['y']:.1f} {p['z']:.1f}, the bed is at {x} 151 {z + 2}")
        t.check(f"{n} death: and is not told that the bed is missing", not lost and not said, (lost, said))
        t.check(f"{n} death: the bed is remembered", f"{x}" in data(), data() or "the server knows none")
    t.con(f"clear {t.N}", 0.05)
    end()


def haggling():
    """A trade window stays while the villager's box is less than 7 blocks from the eyes, and is closed by the server beyond."""
    hands.stage()
    battle.one("villager", z=7.8, more=hands.OFFER)
    hands.face(10.5, 152.2, 7.8)
    mark = t.poll()
    t.play("tap 9; click right; wait 0.7")
    t.need("the window opens", t.wait(mark, "open", 1.5))
    for far, stays in ((5.0, True), (6.8, True), (7.2, False)):
        mark = t.poll()
        t.con(f"tp {t.N} 10.5 151 {7.5 - far:.2f} 0 0", 1.2)  # the box begins at 7.5
        shut = t.since(mark, "shut")
        t.check(f"{far} blocks away the window {'stays' if stays else 'is closed'}", bool(shut) != stays, shut)
    t.play("tap esc; wait 0.3; tap esc; wait 0.3" if not t.since(mark, "shut") else "wait 0.3")
    end()


FARM = ("sheep", "cow", "pig", "chicken", "horse", "donkey", "rabbit", "wolf", "fox", "llama", "goat")


def newborn():
    """Land nobody has seen comes with animals; they are the same ones after leaving."""
    begin("spectator")
    t.con("gamerule spawn_mobs true", 0.05)  # the first animals heed it too; others do not come, as nobody but a spectator is there
    said = t.con(f"execute positioned 3000 100 3000 run locate biome minecraft:plains", 4)
    m = re.search(r"at \[(-?\d+), \S+, (-?\d+)\]", said)
    t.need("there are plains far away", m, said[-160:])
    x, z = int(m[1]), int(m[2])
    t.con(f"tp {t.N} {x}.5 160 {z}.5 0 40", 1)
    seen, before = [], -1
    for _ in range(25):  # till no more come
        time.sleep(2)
        seen = wild.mobs(list(FARM))
        if len(seen) == before and before > 0:
            break
        before = len(seen)
    kinds = {k: sum(m["type"] == k for m in seen) for k in FARM}
    print("       ", {k: n for k, n in kinds.items() if n}, flush=True)
    t.check("animals are about in new chunks", len(seen) >= 8, len(seen))
    t.check("of more than one kind", sum(n > 0 for n in kinds.values()) >= 2, kinds)
    t.check("in groups on the ground", all(m["y"] < 150 for m in seen))
    t.play("shot z1-newborn")
    near = {m["uuid"] for m in seen if abs(m["x"] - x) < 60 and abs(m["z"] - z) < 60}
    t.con(f"tp {t.N} 8.5 156 12.5", 8)
    t.con(f"tp {t.N} {x}.5 160 {z}.5 0 40", 9)
    again = {m["uuid"] for m in wild.mobs(list(FARM))}
    t.check("the same ones are there after leaving", near and near <= again, f"{len(near - again)} of {len(near)} are missing")
    t.con("gamerule spawn_mobs true", 0.05)


def homemade():
    """An enchantment out of a data pack: found in the creative menu, put into a chest, still there after joining again and a restart; and it works."""
    hands.items()
    begin()
    wild.write_pack({"pack.mcmeta": wild.PACK["pack.mcmeta"], "data/tour/enchantment/scorching.json": {
        "description": {"text": "Scorching"}, "supported_items": "#minecraft:enchantable/melee_weapon", "weight": 2, "max_level": 3, "anvil_cost": 4, "slots": ["mainhand"],
        "min_cost": {"base": 10, "per_level_above_first": 20}, "max_cost": {"base": 60, "per_level_above_first": 20},
        "effects": {"minecraft:post_attack": [{"enchanted": "attacker", "affected": "victim", "effect": {"type": "minecraft:ignite", "duration": 8.0}}]}}})
    t.bounce()  # registries are read when the server starts
    begin("creative")
    t.con("setblock 10 151 10 chest", 0.05)
    t.con(f"clear {t.N}", 0.2)
    t.play("tap e; wait 0.8; tap t; wait 0.4; text scorching; wait 0.8; shot z2-menu; at 479 276; click; wait 0.3; at 479 464; click; wait 0.3; shot z3-taken; tap esc; wait 0.4")
    held = lambda: t.con(f"data get entity {t.N} Inventory", 0.1).partition("entity data:")[2].strip()[:300]
    t.need("the creative menu has a book with it, and the server takes it", "tour:scorching" in held(), held())
    t.con(f"gamemode survival {t.N}", 0.1)
    hands.face(10.5, 151.5, 10.3, at=(10.5, 7.5))
    t.play("click right; wait 0.7; down shift; at 480 508; click; wait 0.2; up shift; wait 0.3; shot z4-chest; tap esc; wait 0.4")
    inside = lambda: t.con("data get block 10 151 10 Items", 0.1).partition("block data:")[2].strip()[:300]
    t.check("it goes into the chest", "tour:scorching" in inside() and "scorching" not in held(), inside() or held())
    t.rc("stop", "client")
    time.sleep(1)
    t.join()
    t.check("and is there after joining again", "tour:scorching" in inside(), inside())
    t.bounce()
    hands.face(10.5, 151.5, 10.3, at=(10.5, 7.5), settle=2)
    t.check("and after a restart", "tour:scorching" in inside(), inside())
    t.play("click right; wait 0.7; at 492 246; wait 0.4; shot z5-after-restart; down shift; at 492 246; click; wait 0.2; up shift; wait 0.3; tap esc; wait 0.4")
    t.check("the player takes it out again", "tour:scorching" in held(), held() or inside())
    t.con(f"clear {t.N}", 0.1)
    hands.get('iron_sword[enchantments={"tour:scorching":2}]')
    t.con("summon cow 10.5 151 12.5 {NoAI:1b,PersistenceRequired:1b}", 0.3)
    t.con("setblock 10 151 10 air", 0.05)
    hands.face(10.5, 152, 12.5, at=(10.5, 10.4))
    mark = t.poll()
    t.play("click left; wait 0.6; shot z6-burning")
    t.check("a blow with it sets a cow on fire", t.wait(mark, "burns", 1.5), t.since(mark, "attack") or "no attack was sent")
    end()
