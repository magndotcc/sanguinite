#!/usr/bin/env python3
"""rc.py DIR COMMAND ...: a real client on a hidden desktop, against a bmc server on this machine only.

  server [key=value ...]   starts DIR/server/bmc on 127.0.0.1 (world and log in DIR/run)
  console TEXT             types a line into the server's console
  client [NAME]            opens the hidden desktop and starts the client, which joins the server
  play "STEP; STEP; ..."   keys and mouse (wlinput.py), also: cmd TEXT (a chat line), con TEXT (server console), shot NAME
  oma ARGS ...             oma-use bg ARGS on that hidden desktop
  shot NAME                screenshot to DIR/shots/NAME.png
  status                   what runs, and the last log lines
  stop [client|server]     ends what this script started, by its own process id

DIR/mc comes from fetch.py. PORT (default 25871) and SESSION (default bmcgui) come from the environment.
"""
import hashlib, json, os, re, signal, subprocess, sys, time, uuid

D = os.path.abspath(sys.argv[1])
CMD, ARGS = sys.argv[2], sys.argv[3:]
PORT = os.environ.get("PORT", "25871")
SESSION = os.environ.get("SESSION", "bmcgui")
RUN, MC = f"{D}/run", f"{D}/mc"
NAME = "BmcTester"


def offline_uuid(name):
    h = bytearray(hashlib.md5(f"OfflinePlayer:{name}".encode()).digest())
    h[6], h[8] = h[6] & 0x0F | 0x30, h[8] & 0x3F | 0x80
    return str(uuid.UUID(bytes=bytes(h)))


def game(name):
    return f"{D}/game-{name}"


def oma(*args, **kw):
    return subprocess.run(["oma-use", "bg", "--session", SESSION, *args], **kw)


def hidden():
    """The hidden display's environment. Ends the script unless that display runs and is not the live one."""
    out = oma("env", capture_output=True, text=True).stdout
    env = dict(re.findall(r"^export (\w+)=(.*)$", out.replace("\\,", ","), re.M))
    rt, sock = env.get("XDG_RUNTIME_DIR", ""), env.get("WAYLAND_DISPLAY", "")
    path = f"{rt}/{sock}"
    live = f"/run/user/{os.getuid()}"
    if not sock or "/" in sock or os.path.basename(rt) != f"oma-use-bg-{SESSION}" or os.path.realpath(rt) == live:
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
    fifo = f"{RUN}/console"
    if not os.path.exists(fifo):
        os.mkfifo(fifo)
    keep = os.open(fifo, os.O_RDWR)  # read and write: no end of file while the server lives
    out = open(f"{RUN}/server.log", "w")
    env = dict(os.environ, BMC_DATA=f"{D}/server/bmc.dat")
    p = subprocess.Popen(["nice", f"{D}/server/bmc"], cwd=RUN, stdin=keep, stdout=out, stderr=out, env=env, start_new_session=True)
    remember(f"{RUN}/server.pid", p.pid)
    for _ in range(300):
        if p.poll() is not None:
            break
        if f":{int(PORT):04X} " in open("/proc/net/tcp").read():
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
                    "narrator:0\nguiScale:2\nsoundCategory_master:0.0\nallowServerListing:false\nrealmsNotifications:false\n")
    L = json.load(open(f"{MC}/launch.json"))
    nat = f"{D}/natives"
    for d in ("java", "jna", "lwjgl", "netty"):
        os.makedirs(f"{nat}/{d}", exist_ok=True)
    cmd = ["nice", f"{MC}/java/bin/java", os.environ.get("CLIENT_HEAP", "-Xmx1500m"), "-Xms256m", "-XX:+UseSerialGC", "-XX:+UseCompactObjectHeaders", "-XX:StackShadowPages=32",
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


def console(text):
    if not alive(f"{RUN}/server.pid"):
        sys.exit("the server does not run")
    with open(f"{RUN}/console", "w") as f:
        f.write(text + "\n")


def shot(name):
    os.makedirs(f"{D}/shots", exist_ok=True)
    return oma("shot", "--out", f"{D}/shots/{name}.png", stdout=subprocess.DEVNULL).returncode


def play():
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import wlinput
    d = wlinput.Display(hidden())
    for line in " ".join(ARGS).split(";"):
        w = line.split()
        if not w:
            continue
        if w[0] == "cmd":
            for step in (["tap", "t"], ["wait", "0.7"], ["text", *w[1:]], ["wait", "0.1"], ["tap", "enter"], ["wait", "0.5"]):
                d.step(step[0], step[1:])
        elif w[0] == "con":
            console(" ".join(w[1:]))
            time.sleep(0.2)
        elif w[0] == "shot":
            shot(w[1])
        else:
            d.step(w[0], w[1:])


def stop():
    what = ARGS[0] if ARGS else "all"
    if what in ("all", "client"):
        for f in os.listdir(RUN) if os.path.isdir(RUN) else []:
            if f.startswith("client-") and f.endswith(".pid"):
                end(f"{RUN}/{f}", f[:-4])
        oma("stop")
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
elif CMD == "oma":
    sys.exit(oma(*ARGS).returncode)
elif CMD == "shot":
    sys.exit(shot(ARGS[0]))
else:
    {"server": server, "client": client, "play": play, "stop": stop, "status": status}[CMD]()
