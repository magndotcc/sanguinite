#!/usr/bin/env python3
"""rc.py DIR COMMAND ...: a real client on a hidden desktop, against a bmc server on this machine only.

  server [key=value ...]   starts DIR/server/bmc on 127.0.0.1 (world and log in DIR/run)
  proxy BOT_DIR LISTEN     starts proxy.mjs in between (facts in DIR/run/facts.jsonl); then join with PORT=LISTEN
  ask TEXT                 types a line into the proxy, see there
  console TEXT             types a line into the server's console
  client [NAME]            opens the hidden desktop and starts the client, which joins the server
  play "STEP; STEP; ..."   keys and mouse (wlinput.py), also: cmd TEXT (a chat line), con TEXT (server console), shot NAME
  oma ARGS ...             oma-use bg ARGS on that hidden desktop
  shot NAME                screenshot to DIR/shots/NAME.png
  fresh                    removes the world and the log of the last run
  status                   what runs, and the last log lines
  stop [client [NAME]|proxy|server]  ends what this script started, by its own process id

DIR/mc comes from fetch.py. PORT (default 25871) and SESSION (default bmcgui) come from the environment.
"""
import hashlib, json, os, random, re, shutil, signal, subprocess, sys, time, uuid

D = os.path.abspath(sys.argv[1])
CMD, ARGS = sys.argv[2], sys.argv[3:]
PORT = os.environ.get("PORT", "25871")
SESSION = os.environ.get("SESSION", "bmcgui")
NICE = os.environ.get("NICE", "10")
LOSE = float(os.environ.get("LOSE", 0))  # this share of the clicks, and of the held shifts, is lost on purpose: do the scenes bear it?
RUN, MC = f"{D}/run", f"{D}/mc"
NAME = "BmcTester"
F3 = ("player_position light_levels heightmap biome local_difficulty day_count looking_at_block_state looking_at_fluid_state "
      "looking_at_entity chunk_source_stats entity_render_stats tps player_speed fps").split()


def offline_uuid(name):
    h = bytearray(hashlib.md5(f"OfflinePlayer:{name}".encode()).digest())
    h[6], h[8] = h[6] & 0x0F | 0x30, h[8] & 0x3F | 0x80
    return str(uuid.UUID(bytes=bytes(h)))


def game(name):
    return f"{D}/game-{name}"


def oma(*args, **kw):
    """The hidden desktop: oma-use where there is one, else our own desk.py, which takes the same commands."""
    tool = ["oma-use", "bg"] if shutil.which("oma-use") else [sys.executable, "-I", os.path.join(os.path.dirname(os.path.abspath(__file__)), "desk.py")]
    return subprocess.run([*tool, "--session", SESSION, *args], **kw)


def hidden():
    """The hidden display's environment. Ends the script unless that display runs and is not the live one."""
    out = oma("env", capture_output=True, text=True).stdout
    env = dict(re.findall(r"^export (\w+)=(.*)$", out.replace("\\,", ","), re.M))
    rt, sock = env.get("XDG_RUNTIME_DIR", ""), env.get("WAYLAND_DISPLAY", "")
    path = f"{rt}/{sock}"
    live = f"/run/user/{os.getuid()}"
    if not sock or "/" in sock or os.path.basename(rt) not in (f"oma-use-bg-{SESSION}", f"desk-{SESSION}") or os.path.realpath(rt) == live:
        sys.exit("refused: no hidden display of our own")
    if not os.path.exists(path) or os.path.realpath(path) == f"{live}/{sock}":
        sys.exit("refused: the hidden display's socket is missing or is the live one")
    if subprocess.run(["swaymsg", "-s", env.get("SWAYSOCK", ""), "-t", "get_version"], capture_output=True).returncode:
        sys.exit("refused: the hidden display does not answer")
    return path


def alive(pidfile):
    """The pid in the file, if that very process (same start time) still runs."""
    try:
        pid, start = open(pidfile).read().split()
        stat = open(f"/proc/{pid}/stat").read().rsplit(")", 1)[1].split()
        return int(pid) if stat[19] == start and stat[0] != "Z" else None
    except (OSError, ValueError):
        return None


def remember(pidfile, pid):
    start = open(f"/proc/{pid}/stat").read().rsplit(")", 1)[1].split()[19]
    with open(pidfile, "w") as f:
        f.write(f"{pid} {start}")


def end(pidfile, what):
    pid = alive(pidfile)
    if not pid:
        return
    os.kill(pid, signal.SIGTERM)
    for _ in range(100):
        if not alive(pidfile):
            break
        time.sleep(0.1)
    else:
        os.kill(pid, signal.SIGKILL)
        print(f"{what} did not end on SIGTERM within 10 s, killed")
    os.path.exists(pidfile) and os.remove(pidfile)


def fifo(name):
    path = f"{RUN}/{name}"
    if not os.path.exists(path):
        os.mkfifo(path)
    return os.open(path, os.O_RDWR)  # read and write: no end of file while its reader lives


def listening(port):
    return any(f":{int(port):04X} " in line and " 0A " in line for line in open("/proc/net/tcp"))


def proxy():
    if alive(f"{RUN}/proxy.pid"):
        sys.exit("the proxy runs already")
    here = os.path.dirname(os.path.abspath(__file__))
    out = open(f"{RUN}/proxy.log", "w")
    open(f"{RUN}/facts.jsonl", "w").close()
    os.path.exists(f"{RUN}/pulse") and os.remove(f"{RUN}/pulse")
    p = subprocess.Popen(["nice", "-n", NICE, "node", f"{here}/proxy.mjs", os.path.abspath(ARGS[0]), ARGS[1], PORT], stdin=fifo("proxy-in"),
                         stdout=out, stderr=out, env=dict(os.environ, FACTS=f"{RUN}/facts.jsonl", **({"NAMES": f"{D}/names.json"} if os.path.exists(f"{D}/names.json") else {})), start_new_session=True)
    remember(f"{RUN}/proxy.pid", p.pid)
    for _ in range(100):
        if p.poll() is None and listening(ARGS[1]):
            return
        time.sleep(0.1)
    print(open(f"{RUN}/proxy.log").read()[-2000:])
    sys.exit("the proxy did not open its port within 10 s")


def fresh():
    if alive(f"{RUN}/server.pid"):
        sys.exit("the server still runs")
    shutil.rmtree(f"{RUN}/world", ignore_errors=True)


def server():
    if alive(f"{RUN}/server.pid"):
        sys.exit("the server runs already")
    os.makedirs(RUN, exist_ok=True)
    props = {"online-mode": "false", "white-list": "false", "server-port": PORT, "server-ip": "127.0.0.1",
             "view-distance": "8", "simulation-distance": "6", "level-seed": "1234"}
    props.update(a.split("=", 1) for a in ARGS)
    props["server-ip"] = "127.0.0.1"
    with open(f"{RUN}/server.properties", "w") as f:
        f.writelines(f"{k}={v}\n" for k, v in props.items())
    with open(f"{RUN}/ops.json", "w") as f:
        json.dump([{"uuid": offline_uuid(NAME), "name": NAME, "level": 4, "bypassesPlayerLimit": False}], f)
    keep = fifo("console")
    if os.path.exists(f"{RUN}/server.log"):
        os.replace(f"{RUN}/server.log", f"{RUN}/server-before.log")
    out = open(f"{RUN}/server.log", "w")
    env = dict(os.environ, BMC_SESSION_SERVER="http://127.0.0.1:1", BMC_DATA=f"{D}/server/bmc.dat")
    p = subprocess.Popen(["nice", "-n", NICE, f"{D}/server/bmc"], cwd=RUN, stdin=keep, stdout=out, stderr=out, env=env, start_new_session=True)
    remember(f"{RUN}/server.pid", p.pid)
    for _ in range(300):
        if p.poll() is not None:
            break
        if listening(PORT):
            print("server up,", hashlib.sha256(open(f"{D}/server/bmc", "rb").read()).hexdigest()[:16])
            return
        time.sleep(0.1)
    print(open(f"{RUN}/server.log").read()[-2000:])
    sys.exit("the server did not open its port within 30 s")


def client():
    name = ARGS[0] if ARGS else NAME
    pidfile = f"{RUN}/client-{name}.pid"
    if alive(pidfile):
        sys.exit("that client runs already")
    os.makedirs(game(name), exist_ok=True)
    opts = f"{game(name)}/options.txt"
    if not os.path.exists(opts):
        with open(opts, "w") as f:
            f.write("renderDistance:8\nsimulationDistance:6\nmaxFps:30\nenableVsync:false\nonboardAccessibility:false\n"
                    "skipMultiplayerWarning:true\njoinedFirstServer:true\ntutorialStep:none\npauseOnLostFocus:false\n"
                    "narrator:0\nguiScale:2\nsoundCategory_master:0.0\nallowServerListing:true\nrealmsNotifications:false\n")
    debug = f"{game(name)}/debug-profile.json"  # what F3 shows: f3read.py needs biome, light and position
    if not os.path.exists(debug):
        with open(debug, "w") as f:
            json.dump({"custom": {f"minecraft:{k}": "inOverlay" for k in F3}}, f)
    L = json.load(open(f"{MC}/launch.json"))
    nat = f"{D}/natives"
    for d in ("java", "jna", "lwjgl", "netty"):
        os.makedirs(f"{nat}/{d}", exist_ok=True)
    cmd = ["nice", "-n", NICE, f"{MC}/java/bin/java", os.environ.get("CLIENT_HEAP", "-Xmx1500m"), "-Xms256m", "-XX:+UseCompactObjectHeaders", "-XX:StackShadowPages=32",
           "--enable-native-access=ALL-UNNAMED", "--add-exports", "java.base/jdk.internal.misc=ALL-UNNAMED",
           f"-Djava.library.path={nat}/java", f"-Djna.tmpdir={nat}/jna", f"-Dorg.lwjgl.system.SharedLibraryExtractPath={nat}/lwjgl",
           f"-Dio.netty.native.workdir={nat}/netty", "-Dminecraft.launcher.brand=script", "-Dminecraft.launcher.version=1",
           "-cp", ":".join(f"{MC}/{p}" for p in L["classpath"]), L["main"],
           "--username", name, "--version", L["version"], "--gameDir", game(name), "--assetsDir", f"{MC}/assets",
           "--assetIndex", L["assets"], "--uuid", offline_uuid(name).replace("-", ""), "--accessToken", "0",
           "--versionType", "release", "--width", "1280", "--height", "720",
           "--quickPlayPath", f"{game(name)}/quickplay.json", "--quickPlayMultiplayer", f"127.0.0.1:{PORT}"]
    if '"up": true' not in re.sub(r'"up":\s*', '"up": ', oma("status", "--json", capture_output=True, text=True).stdout.lower()):
        oma("start", "--size", "1280x720", check=True)
    path = hidden()  # before anything is started
    # The hidden desktop starts this wrapper, which checks again, notes its own pid and becomes the client.
    # Without DISPLAY the client cannot use the live desktop's X server, which it would prefer.
    sh = f"{RUN}/client-{name}.sh"
    with open(sh, "w") as f:
        f.write("#!/bin/bash\nunset DISPLAY XAUTHORITY\n"
                f"[ \"$XDG_RUNTIME_DIR/$WAYLAND_DISPLAY\" = '{path}' ] && [ -S '{path}' ] || {{ echo 'refused: not the hidden display' >&2; exit 1; }}\n"
                f"cd '{game(name)}' || exit 1\n"
                f"echo $$ $(sed 's/.*) //' /proc/$$/stat | cut -d' ' -f20) > '{pidfile}'\n"
                + "exec " + " ".join("'" + c + "'" for c in cmd) + f" > '{RUN}/client-{name}.out' 2>&1\n")
    os.chmod(sh, 0o755)
    os.path.exists(pidfile) and os.remove(pidfile)
    oma("run", "--", sh, check=True)
    for _ in range(45):
        if "minecraft" in oma("windows", "--json", capture_output=True, text=True).stdout.lower():
            print("client window is on the hidden desktop")
            return
        time.sleep(1)
        if not alive(pidfile):
            break
    end(pidfile, "client")
    print(open(f"{RUN}/client-{name}.out", errors="replace").read()[-2500:])
    sys.exit("no client window on the hidden desktop: client ended")


def console(text, who="server", pipe="console"):
    if not alive(f"{RUN}/{who}.pid"):
        sys.exit(f"the {who} does not run")
    with open(f"{RUN}/{pipe}", "w") as f:
        f.write(text + "\n")


def shot(name):
    os.makedirs(f"{D}/shots", exist_ok=True)
    return oma("shot", "--out", f"{D}/shots/{name}.png", stdout=subprocess.DEVNULL).returncode


def pulse():
    """What the proxy last told of the client: its ticks, the packets by which it did something, its clicks in menus without shift, and
    whether a menu is open. None without a proxy, and for a client that does not go through it (PROOF=0)."""
    try:
        return [int(x) for x in open(f"{RUN}/pulse").read().split()]
    except OSError:
        return None


def until(test, ticks, seconds=8):
    """Waits until the test holds for the pulse, at most so many ticks of the client: a slow client gets more time."""
    first, end = pulse(), time.time() + seconds
    while True:
        p = pulse()
        if test(p):
            return True
        if p[0] - first[0] >= ticks or p[0] < first[0] or time.time() > end:  # its ticks start again when it joins anew
            return False
        time.sleep(0.01)


def again(what):
    with open(f"{RUN}/again.log", "a") as f:
        f.write(f"{time.time():.1f} {what}: {' '.join(ARGS)[:300]}\n")


def proven(d, w, shift):
    """A click counts only when the client has told the server something: until then it is done again, which cannot do anything twice.
    One in a menu that came without the held shift is taken back and done again."""
    for turn in range(5):
        before = pulse()
        if shift and before[3] and random.random() < LOSE:
            again("LOSE: shift let go")
            d.step("up", ["shift"])
        if random.random() >= LOSE:
            d.step(w[0], w[1:])
        if until(lambda p: p[1] != before[1], 6):
            break
        if turn < 4:
            again(f"click {turn + 1} sent nothing")
            if w[0] == "hold":
                d.step("release", w[1:])
    if shift and before[3] and pulse()[2] > before[2]:
        again("shift was lost")
        d.step("up", ["shift"])
        for held in (False, True):  # puts it back, then takes it rightly; in less than 0.25 s two clicks would be a double click
            held and d.step("down", ["shift"])
            d.step("wait", ["0.4"])
            now = pulse()
            d.step("click", [])
            until(lambda p: p[1] != now[1], 6)  # the client asks for shift when it draws, not when the button moves: no key before that


def play():
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import wlinput
    d = wlinput.on(hidden())
    sure = os.environ.get("PROOF") != "0" and alive(f"{RUN}/proxy.pid") and pulse()
    pointing = used = shift = False  # pointing: at a place in a window, which may be one the server knows nothing of
    late = 0.0  # what the proofs took is taken off the next wait
    for line in " ".join(ARGS).split(";"):
        w = line.split()
        if not w:
            continue
        start = time.time()
        if w[0] == "cmd":
            for step in (["tap", "t"], ["wait", "0.7"], ["text", *w[1:]], ["wait", "0.1"], ["tap", "enter"], ["wait", "0.5"]):
                d.step(step[0], step[1:])
        elif w[0] == "con":
            console(" ".join(w[1:]))
            time.sleep(0.2)
        elif w[0] == "shot":
            shot(w[1])
        elif w[0] == "wait":
            time.sleep(max(0.05, float(w[1]) - late))
            late = 0.0
        elif sure and w[0] in ("click", "hold") and (not pointing or pulse()[3]):
            proven(d, w, shift)
            used = w[1:2] == ["right"]
            late += max(0.0, time.time() - start - 0.1)
        elif sure and w == ["tap", "esc"] and pulse()[3]:
            d.step(w[0], w[1:])
            if not until(lambda p: not p[3], 6):
                again("esc closed nothing")
                d.step(w[0], w[1:])
            pointing = False
        else:
            if w[0] == "at":
                if sure and used and not pointing and until(lambda p: p[3], 30):
                    until(lambda p: False, 3)  # the menu is there; the client draws it
                pointing = True
            elif w[:2] == ["tap", "esc"]:
                pointing = False
            elif "shift" in w[1:] and w[0] in ("down", "up"):
                shift = w[0] == "down"
            d.step(w[0], w[1:])


def stop():
    what = ARGS[0] if ARGS else "all"
    if what == "client" and len(ARGS) > 1:  # one client alone, with the hidden desktop of this SESSION
        end(f"{RUN}/client-{ARGS[1]}.pid", f"client {ARGS[1]}")
        oma("stop")
    elif what in ("all", "client"):
        for f in os.listdir(RUN) if os.path.isdir(RUN) else []:
            if f.startswith("client-") and f.endswith(".pid"):
                end(f"{RUN}/{f}", f[:-4])
        oma("stop")
    if what in ("all", "proxy"):
        end(f"{RUN}/proxy.pid", "the proxy")
    if what in ("all", "server"):
        end(f"{RUN}/server.pid", "the server")


def status():
    for f in sorted(os.listdir(RUN)):
        if f.endswith(".pid"):
            print(f[:-4], "runs as" if alive(f"{RUN}/{f}") else "ended", alive(f"{RUN}/{f}") or "")
    for f in [f"{RUN}/server.log"] + [f"{D}/{g}/logs/latest.log" for g in os.listdir(D) if g.startswith("game-")]:
        if os.path.exists(f):
            print("==", f[len(D) + 1:])
            print("".join(open(f, errors="replace").readlines()[-int(os.environ.get("LINES_", 12)):]), end="")


if CMD == "console":
    console(" ".join(ARGS))
elif CMD == "ask":
    console(" ".join(ARGS), "proxy", "proxy-in")
elif CMD == "oma":
    sys.exit(oma(*ARGS).returncode)
elif CMD == "shot":
    sys.exit(shot(ARGS[0]))
else:
    {"server": server, "proxy": proxy, "fresh": fresh, "client": client, "play": play, "stop": stop, "status": status}[CMD]()
