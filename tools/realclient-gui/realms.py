"""Scenes about beds, advancements, spectators, the Nether and the End, for scenes.py (`t` is that module). They need DIR/names.json."""
import collections, math, time
import battle, hands, wild

t = None


def chats(mark):
    return [f["text"] for f in t.since(mark, "chat")]


def make_bed(x, z=12):
    t.con(f"setblock {x} 151 {z + 1} red_bed[part=head,facing=south]", 0.05)
    t.con(f"setblock {x} 151 {z} red_bed[part=foot,facing=south]", 0.05)


def bed():
    """One player alone: refused by monsters, woken by a hit, sleeping till morning. And a bed in the Nether."""
    if t.second:  # left over from another scene: awake, they would keep the night going
        t.bot("quit")
        t.second = None
        time.sleep(1)
    hands.stage()
    t.con("gamerule players_sleeping_percentage 100", 0.05)
    make_bed(3)
    t.con("time set 14000", 0.6)
    clock = t.clock_near(14000)
    battle.one("zombie", 6.5, 13.5, '{NoAI:1b,PersistenceRequired:1b,equipment:{head:{id:"stone"}}}')
    t.tp(3.5, 151, 10.5, 0, 38)
    mark = t.poll()
    t.play("click right; wait 0.6")
    t.check("monsters nearby forbid sleep", not t.since(mark, "pose", pose=t.SLEEPING) and any("not_safe" in x or "monsters" in x for x in chats(mark)), chats(mark)[-2:])
    t.con("kill @e[type=zombie]", 1.5)
    mark = t.poll()
    t.play("click right; wait 1; shot 80-in-bed")
    if not t.check("the player lies in bed", t.wait(mark, "pose", 1, pose=t.SLEEPING), chats(mark)[-2:]):
        return
    mark = t.poll()
    t.con(f"damage {t.N} 1 minecraft:mob_attack")
    t.check("a hit wakes", t.wait(mark, "pose", 2, lambda f: f["pose"] != t.SLEEPING), "still the sleeping pose")
    t.check("the client is told to wake up", t.wait(mark, "animate", 1, action=0, type="player"), t.since(mark, "animate"))
    t.play("wait 0.5; shot 81-woken")
    t.tp(3.5, 151, 10.5, 0, 38)
    mark = t.poll()
    t.play("click right; wait 3; shot 82-asleep")
    t.check("asleep again", t.wait(mark, "pose", 1, pose=t.SLEEPING), chats(mark)[-2:])
    morning = t.wait(mark, "time", 8, lambda f: any(c[0] == clock and c[1] % 24000 < 1000 for c in f["clocks"]))
    t.check("one player alone sleeps till morning", morning, f"{t.clocks()}")
    t.check("and wakes up", t.wait(mark, "pose", 2, lambda f: f["pose"] != t.SLEEPING) and t.wait(mark, "animate", 1, action=0, type="player"))
    t.play("wait 0.6; shot 83-morning")
    mark = t.poll()
    t.play("down w; wait 0.5; up w; wait 0.2")
    t.check("the player can walk again", len({(f["x"], f["z"]) for f in t.since(mark, "at")}) > 2)
    t.con("difficulty normal", 0.05)
    t.con(f"execute in minecraft:the_nether run tp {t.N} 0.5 100 0.5")
    time.sleep(5)
    t.con("execute in minecraft:the_nether run fill -4 99 -4 4 103 4 air", 0.05)
    t.con("execute in minecraft:the_nether run fill -4 99 -4 4 99 4 stone", 0.05)
    t.con("execute in minecraft:the_nether run setblock 0 100 3 red_bed[part=head,facing=south]", 0.05)
    t.con("execute in minecraft:the_nether run setblock 0 100 2 red_bed[part=foot,facing=south]", 0.05)
    t.con(f"execute in minecraft:the_nether run tp {t.N} 0.5 100 0.5 0 38", 0.8)
    mark = t.poll()
    t.play("click right; wait 0.8; shot 84-nether-bed")
    t.check("a bed in the Nether explodes", t.wait(mark, "boom", 2), chats(mark)[-2:])
    died = t.wait(mark, "died", 1)
    if died:
        t.check("the death names the game's intention", "badRespawnPoint" in died["text"], died["text"])
        t.play("wait 1")
    t.home()
    t.con(f"gamemode spectator {t.N}")
    t.con(f"execute in minecraft:overworld run tp {t.N} 8.5 151 12.5")
    time.sleep(4)


def awards():
    """The first advancements: toast, chat, screen, and still there after joining again."""
    hands.stage()
    t.con(f"advancement revoke {t.N} everything")
    time.sleep(0.5)
    t.con(f"clear {t.N}", 0.3)
    for item, name in (("crafting_table", "story/root"), ("cobblestone", "story/mine_stone"), ("iron_ingot", "story/smelt_iron")):
        mark = t.poll()
        t.con(f"give {t.N} {item}")
        t.check(f"{name} is told to the client", t.wait(mark, "awards", 2, lambda f: name in f["names"]), [f["names"][:4] for f in t.since(mark, "awards")])
        t.told(f"the server has {name}", f"entity @a[name={t.N},advancements={{minecraft:{name}=true}}]")
        t.play(f"wait 0.5; shot 85-toast-{item}")
        said = chats(mark)
        t.check(f"the chat tells of {name}", any("advancement" in x and "Gave" not in x and "commands." not in x for x in said) or name == "story/root", said[-2:])
        time.sleep(1)
    t.play("tap l; wait 1; shot 86-screen; tap esc; wait 0.3")
    mark = t.bounce()
    f = t.wait(mark, "awards", 3)
    t.check("they are sent again after joining", f and {"story/root", "story/mine_stone", "story/smelt_iron"} <= set(f["names"]), f and f["names"][:8])
    t.told("the server still has them", f"entity @a[name={t.N},advancements={{minecraft:story/smelt_iron=true}}]")
    t.play("tap l; wait 1; shot 87-screen-after; tap esc")


def ghost():
    """A spectator: through walls, and through the eyes of a cow."""
    hands.stage()
    t.con("fill 5 151 9 16 155 10 stone", 0.05)
    t.con(f"gamemode spectator {t.N}")
    t.tp(10.5, 152, 5.5, 0, 0)
    mark = t.poll()
    t.play("down w; wait 1.5; up w; wait 0.4")
    p = t.since(mark, "at")[-1]
    t.check("flies through a wall", p["z"] > 11.5 and not t.since(mark, "put"), f"z {p['z']:.1f}, pulled back {len(t.since(mark, 'put'))} times")
    t.told("the server agrees", f"entity @a[name={t.N},x={p['x']},y={p['y']},z={p['z']},distance=..0.5]")
    cow = battle.one("cow", 10.5, 7.5, "{NoAI:1b,Rotation:[90f,0f]}")
    t.tp(10.5, 150.2, 5, 0, 10)
    mark = t.poll()
    t.play("click; wait 0.8; shot 88-cow-eyes")
    t.check("a click looks through its eyes", t.wait(mark, "camera", 1, id=cow["id"]), t.since(mark, "camera"))
    mark = t.poll()
    t.play("tap shift 0.3; wait 0.6; shot 89-own-eyes")
    f = t.wait(mark, "camera", 1)
    t.check("sneaking gives the own eyes back", f and f["id"] != cow["id"], t.since(mark, "camera"))
    t.con(f"op {t.N}")
    mark = t.poll()
    t.play("cmd /spectate @e[type=cow,limit=1]; wait 0.4; shot 90-spectate")
    t.check("/spectate does the same", t.wait(mark, "camera", 1, id=cow["id"]), chats(mark)[-2:])
    mark = t.poll()
    t.play("cmd /spectate; wait 0.4")
    f = t.wait(mark, "camera", 1)
    t.check("/spectate alone ends it", f and f["id"] != cow["id"], chats(mark)[-2:])
    t.con(f"gamemode survival {t.N}")
    t.tp(10.5, 151, 5.5)


def wander(seconds, name):
    """Runs about by foot, turning at obstacles; gives the way made and the time of each packet of the place."""
    begin, end, last, way, turns = t.poll(), time.time() + seconds, None, 0, 0
    shots = 0
    while time.time() < end and not t.since(begin, "left") and not t.since(begin, "died"):
        t.play("down w; wait 0.1; down ctrl space; wait 2.4; up w ctrl space")
        p = t.last("at") or t.last("put")
        step = math.dist((p["x"], p["z"]), last) if last else 9
        way, last = way + (step if step < 40 else 0), (p["x"], p["z"])
        if step < 4:
            turns += 1
            t.play("look 70 0; hold left; wait 0.4; release left")
        if shots < 4 and time.time() > end - seconds + (shots + 0.5) * seconds / 4:
            t.play(f"shot {name}{shots}")
            shots += 1
    return begin, way, turns


def server_well(mark):
    """The server runs, answers, and has written no error."""
    t.check("the client stays connected", not t.since(mark, "left"))
    t.check("the server runs and answers", "server runs as" in t.rc("status") and "] ALIVE" in t.con("say ALIVE", 0.4))
    bad = [x for x in t.log().splitlines() if "[ERROR]" in x]
    t.check("no error in the server's log", not bad, bad[:2])


def nether():
    """Two minutes among the mobs of the Nether, on foot, hard to kill but not left alone."""
    hands.stage()
    t.con("gamerule spawn_monsters true", 0.05)
    t.con(f"gamemode spectator {t.N}")
    t.con(f"execute in minecraft:the_nether run tp {t.N} -80.5 70 40.5 0 10")
    time.sleep(7)
    t.con(f"execute at {t.N} run fill ~-2 ~-1 ~-2 ~2 ~3 ~2 air", 0.05)
    t.con(f"execute at {t.N} run fill ~-2 ~-1 ~-2 ~2 ~-1 ~2 netherrack", 0.05)
    t.con(f"gamemode survival {t.N}", 0.05)
    for effect in ("resistance infinite 3", "fire_resistance infinite 0", "regeneration infinite 2"):
        t.con(f"effect give {t.N} {effect} true", 0.05)
    begin, way, turns = wander(115, "91-nether")
    kinds = collections.Counter(f["name"] for f in t.since(begin, "add"))
    server_well(begin)
    t.check("mobs of the Nether are about", len([k for k in kinds if k in ("zombified_piglin", "piglin", "ghast", "magma_cube", "hoglin", "enderman", "strider", "skeleton", "blaze", "piglin_brute")]) >= 3, dict(kinds))
    hits = [f for f in t.since(begin, "hurt") if f["id"] in t.mine()]
    print(f"        {way:.0f} blocks, turned {turns} times, {len(hits)} hits on the player, deaths {[f['text'] for f in t.since(begin, 'died')]}, seen {dict(kinds)}")
    t.home()
    t.con(f"effect clear {t.N}", 0.05)
    t.con(f"gamemode spectator {t.N}")
    t.con(f"execute in minecraft:overworld run tp {t.N} 8.5 151 12.5")
    time.sleep(4)


def end():
    """The End: the platform, the dragon and the endermen on the main island."""
    hands.stage()
    t.con("gamerule spawn_monsters true", 0.05)
    begin = t.poll()
    t.con(f"execute in minecraft:the_end run tp {t.N} 100 50 0 90 0")
    t.check("the client goes there", t.wait(begin, "respawn", 6, lambda f: f["dim"].endswith("the_end")))
    for effect in ("resistance infinite 3", "regeneration infinite 2", "slow_falling infinite 0"):
        t.con(f"effect give {t.N} {effect} true", 0.05)
    time.sleep(5)
    t.con(f"execute in minecraft:the_end positioned 40 0 0 positioned over motion_blocking run tp {t.N} ~ ~2 ~ 90 0")
    time.sleep(3)
    mark, way, turns = wander(45, "92-end")
    kinds = collections.Counter({f["id"]: f["name"] for f in t.since(begin, "add")}.values())  # who leaves the view and comes back counts once
    server_well(begin)
    t.check("the dragon flies there", kinds["ender_dragon"] == 1, dict(kinds))
    fought = any("end_crystal" in f["types"] for f in t.since(0, "gone"))  # an earlier scene took the crystals
    t.check("so do endermen" + ("" if fought else " and crystals"), (fought or kinds["end_crystal"]) and kinds["enderman"], dict(kinds))
    print(f"        {way:.0f} blocks, turned {turns} times, deaths {[f['text'] for f in t.since(begin, 'died')]}, seen {dict(kinds)}")
    t.home()
    t.con(f"effect clear {t.N}", 0.05)
    t.con(f"gamemode spectator {t.N}")
    t.con(f"execute in minecraft:overworld run tp {t.N} 8.5 151 12.5")
    time.sleep(4)


def taken():
    """A bed never used before: the first click by day sets the spawn point; and one that somebody else sleeps in is refused."""
    hands.stage()
    make_bed(15)
    t.tp(15.5, 151, 10.5, 0, 38)
    mark = t.poll()
    t.play("click right; wait 0.6")
    t.check("the first click sets the spawn point", any("set_spawn" in x or "Respawn point" in x for x in chats(mark)), chats(mark)[-2:])
    t.with_second()
    t.bot("stand")
    t.con("gamerule players_sleeping_percentage 100", 0.05)
    t.con("tp Second 16.5 151 10.5", 0.3)
    t.con("time set 14000", 1.2)
    t.bot("use 15 151 12")
    time.sleep(1)
    mark = t.poll()
    t.play("click right; wait 0.6; shot 93-taken")
    t.check("a bed in use is refused", not t.since(mark, "pose", pose=t.SLEEPING) and any("occupied" in x for x in chats(mark)), chats(mark)[-2:])
    t.con("time set noon", 0.05)
