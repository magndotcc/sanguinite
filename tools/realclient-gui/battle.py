"""Scenes about fights and about commands typed by the player, for scenes.py (`t` is that module). They need DIR/names.json, see names.py."""
import collections, json, time
import wild

t = None
# Not to be summoned by a command, or the end of the test: a dragon and a wither break the platform.
NOT_ALONE = ("player", "fishing_bobber", "ender_dragon", "wither", "giant")
SHOWN = "zombie cow skeleton creeper villager warden iron_golem oak_boat minecart pig spider wolf".split()


def one(kind, x=10.5, z=14.5, more=""):
    """Summons one by the console; the client's fact about it."""
    mark = t.poll()
    said = t.con(f"summon {kind} {x} 151 {z} {more}".strip(), 0.05)
    f = t.wait(mark, "add", 2, name=kind)
    if not f:
        t.check(f"summon {kind} is shown", False, said.strip()[-120:])
        raise t.Broken
    return f


def arena():
    t.clean()
    t.heal()
    for c in ("gamerule spawn_monsters false", "gamerule mob_griefing true", "difficulty normal", "time set midnight", "kill @e[type=!player]"):
        t.con(c, 0.05)
    t.tp(10.5, 151, 5.5, 0, 0)


def skeleton():
    arena()
    s = one("skeleton", z=15.5)
    mark = t.poll()
    arrow = t.wait(mark, "add", 12, name="arrow")
    t.check("a skeleton shoots", arrow, "no arrow in 12 s")
    hit = t.wait(mark, "hurt", 12, lambda f: f["id"] in t.mine() and f["by"] == "arrow")
    t.check("an arrow hurts", hit, f"{[f['by'] for f in t.since(mark, 'hurt')]}")
    t.play("shot 50-skeleton")
    t.check("it holds a bow", any("bow" in m["wears"].values() for m in wild.mobs(["skeleton"])))
    t.check("shots are heard", [f for f in t.since(mark, "sound") if "skeleton.shoot" in str(f["name"])], sorted({str(f["name"]) for f in t.since(mark, "sound")})[:6])
    mark = t.poll()
    t.con("kill @e[type=skeleton]")
    t.check("it dies for the client", t.wait(mark, "event", 2, id=s["id"], event=t.DEATH) and t.wait(mark, "gone", 3, lambda f: s["id"] in f["ids"]))
    t.check("it may drop things", t.wait(mark, "add", 1, name="experience_orb") is None, "a mob killed by a command gives no experience")


def creeper():
    arena()
    t.con("kill @e[type=item]", 0.05)
    c = one("creeper", z=9.5)
    mark = t.poll()
    boom = t.wait(mark, "boom", 12)
    t.play("shot 51-creeper")
    if not t.check("a creeper explodes", boom, "no explosion in 12 s"):
        return
    t.check("it hisses first", [f for f in t.since(mark, "sound") if "creeper.primed" in str(f["name"])])
    t.check("the explosion hurts", t.wait(mark, "hurt", 1, lambda f: f["id"] in t.mine() and "explosion" in f["by"]))
    t.check("the creeper is gone", t.wait(mark, "gone", 2, lambda f: c["id"] in f["ids"]))
    t.told("it leaves a hole", f"block {int(boom['x'])} 150 {int(boom['z'])} air")
    if t.last("died") and t.last("died")["t"] > boom["t"] - 100:
        t.home()


def lives(wanted=5):
    """Dies again and again among zombies; after each return the client has to know every one the server has near."""
    arena()
    t.con("gamerule immediate_respawn true", 0.05)
    t.con("gamerule respawn_radius 0", 0.05)
    t.con("setworldspawn 10 151 5", 0.05)
    t.con("difficulty hard", 0.05)
    for k in range(5):
        one("zombie", 6.5 + 2 * k, 12.5, '{PersistenceRequired:1b,equipment:{mainhand:{id:"iron_sword"},head:{id:"iron_helmet"}}}')
    begin, unseen, numbers = t.poll(), [], set()
    end = time.time() + 55
    for life in range(wanted):
        mark = t.poll()
        if not t.wait(mark, "respawn", max(1, end - time.time())):
            break
        time.sleep(1.2)
        known = wild.mobs(["zombie"])
        if len(known) < 5 or any(4 not in map(int, m["wears"]) and "5" not in m["wears"] for m in known):
            unseen.append((life + 1, len(known), [m["wears"] for m in known][:2]))
        if life < 2:
            t.play(f"shot 52-life{life + 1}")
    deaths = t.since(begin, "died")
    t.check("the client stays connected", not t.since(begin, "left"))
    t.check(f"{wanted} deaths and back", len(t.since(begin, "respawn")) >= wanted, f"{len(deaths)} deaths, {len(t.since(begin, 'respawn'))} respawns")
    t.check("all mobs are sent again after each", not unseen, f"(life, known of 5, what they wear): {unseen}")
    hits = [f for f in t.since(begin, "hurt") if f["id"] in t.mine()]
    t.check("no hit by someone unseen", all(f.get("source") for f in hits if f["by"] == "mob_attack"), f"{sum(not f.get('source') for f in hits)} of {len(hits)}")
    t.check("the player keeps one number", {f["who"] for f in deaths} <= {t.me()}, f"client {t.me()}, deaths {[f['who'] for f in deaths]}")
    swings = t.since(begin, "swing")
    t.check("arms swing with swords", [f for f in swings if f.get("holds") == "iron_sword"], collections.Counter(f.get("holds") for f in swings))
    print(f"        {len(hits)} hits, {len(deaths)} deaths, {len(swings)} swings")
    for c in ("kill @e[type=zombie]", "gamerule immediate_respawn false", "difficulty normal", "time set noon"):
        t.con(c, 0.05)
    time.sleep(1)


def order(text, seconds=1.5):
    """The player types a command; what the chat answers."""
    mark = t.poll()
    t.play(f"cmd /{text}")
    f = t.wait(mark, "chat", seconds, lambda f: not f["bar"])
    return mark, f["text"] if f else ""


def orders():
    """The player as an operator, by the keyboard."""
    arena()
    t.con("time set noon", 0.05)
    t.con(f"deop {t.N}", 0.3)
    _, said = order("gamemode creative")
    t.check("no command without the right", "unknown" in said and t.ask(f"entity @a[name={t.N},gamemode=survival]"), said)
    mark = t.poll()
    t.con(f"op {t.N}")
    t.check("op sends the commands anew", t.wait(mark, "tree", 2) and t.wait(mark, "event", 2, lambda f: f["event"] in (24, 25, 26, 27, 28)))
    mark, said = order("gamemode creative")
    t.check("/gamemode", t.wait(mark, "game", 1, event=3) and t.ask(f"entity @a[name={t.N},gamemode=creative]"), said)
    t.check("it answers", "gamemode" in said, said or "nothing in the chat")
    mark, said = order("give @s diamond 5")
    t.check("/give", t.have("diamond") == 5, said)
    mark, said = order("tp @s 10.5 151 2.5 0 15")
    p = t.wait(mark, "put", 1)
    t.check("/tp", p and abs(p["z"] - 2.5) < 0.01, said)
    mark, said = order("effect give @s speed 30 1")
    t.check("/effect", t.wait(mark, "effect", 1), said)
    mark, said = order("time set midnight")
    time.sleep(0.5)
    t.check("/time", any(abs(v % 24000 - 18000) < 400 for v in t.clocks().values()), f"{said} {t.clocks()}")
    order("time set noon")
    mark, said = order("weather rain")
    t.check("/weather", t.wait(mark, "game", 4, lambda f: f["event"] == 1 or f["event"] == 7 and f["param"] > 0), said)
    order("weather clear")
    mark, said = order("gamemod creative")
    t.check("a wrong command is explained", "command.unknown" in said or "Unknown" in said, said or "nothing in the chat")
    mark, said = order("give @s diamnd")
    t.check("a wrong item is named", "diamnd" in said, said or "nothing in the chat")
    t.play("tap t; wait 0.6; tap ctrl+a; tap backspace; text /gamemode crea; wait 0.3; shot 53-errors; tap ctrl+a; tap backspace; tap esc")


def tab():
    """Tab completion: names the client knows itself, and those it asks the server for."""
    arena()
    t.con(f"op {t.N}")
    t.play("tap t; wait 0.6; tap ctrl+a; tap backspace; text /gamem; wait 0.3; tap tab; wait 0.2; tap space; text crea; wait 0.3; tap tab; wait 0.3; shot 54-tab; tap enter; wait 0.5")
    t.told("tab completes /gamemode creative", f"entity @a[name={t.N},gamemode=creative]")
    mark = t.poll()
    t.play("tap t; wait 0.6; tap ctrl+a; tap backspace; text /summon minecraft:ward; wait 0.7; shot 55-tab-list; tap tab; wait 0.3; tap space; text ~ ~ ~9; tap enter; wait 0.8")
    t.check("tab completes a mob's name", t.wait(mark, "add", 2, name="warden"), f"suggestions from the server: {t.since(mark, 'suggest')}")
    mark = t.poll()
    t.play(f"tap t; wait 0.6; tap ctrl+a; tap backspace; text /tp {t.N[:4]}; wait 0.7; tap tab; wait 0.3; tap space; text 10.5 151 3.5; tap enter; wait 0.8")
    t.check("tab completes a player's name", t.wait(mark, "put", 2), f"suggestions from the server: {t.since(mark, 'suggest')}")
    t.con("kill @e[type=warden]")


def summons():
    """The player summons one of each by the keyboard, and looks at them."""
    arena()
    t.con("time set noon", 0.05)
    t.con(f"op {t.N}")
    t.con(f"gamemode creative {t.N}")
    t.tp(10.5, 153, 1.5, 0, 20)
    for k, kind in enumerate(SHOWN):
        mark, said = order(f"summon {kind} {3 + k % 6 * 3} 151 {8 + k // 6 * 5} {{NoAI:1b}}", 0.5)
        t.check(f"/summon {kind}", t.wait(mark, "add", 1, name=kind), said)
    t.play("shot 56-summoned")
    t.con("kill @e[type=!player]")


def zoo():
    """Every kind of entity there is, for two seconds each batch: the client has to bear all of them."""
    arena()
    t.con(f"gamemode creative {t.N}")
    t.con("difficulty normal", 0.05)
    t.tp(10.5, 156, 0.5, 0, 35)
    kinds = [k for k in json.load(open(f"{t.D}/names.json"))["entity_type"] if k not in NOT_ALONE]
    begin, refused, unseen = t.poll(), [], []
    for n in range(0, len(kinds), 20):
        mark = t.poll()
        for k, kind in enumerate(kinds[n:n + 20]):
            said = t.con(f"summon {kind} {2 + k % 5 * 4} 151 {4 + k // 5 * 4}", 0.02)
            if "ummoned" not in said:
                refused.append(kind)
        time.sleep(1.5)
        seen = {f["name"] for f in t.since(mark, "add")}
        unseen += [k for k in kinds[n:n + 20] if k not in seen and k not in refused and k not in ("marker", "item")]  # vanilla never sends markers; an item without data is empty and gone
        t.rc("shot", f"57-zoo{n // 20}")
        t.con("kill @e[type=!player]", 0.05)
        if not t.check(f"the client bears {kinds[n]} to {kinds[n:n + 20][-1]}", not t.since(mark, "left"), "it left, see game-*/debug/disconnect-*"):
            t.rc("stop", "client")
            t.join()
    t.check("each can be summoned", not refused, f"{len(refused)}: {' '.join(refused)}")
    t.check("each is shown", not unseen, f"{len(unseen)}: {' '.join(unseen)}")
