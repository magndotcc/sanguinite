#!/usr/bin/env python3
"""desk.py [--session NAME] COMMAND: a hidden desktop of our own, for machines without oma-use, whose commands it takes: a sway without
screen, keyboard or graphics card (Mesa draws on the processor). Needs sway, swaymsg and grim, and Mesa's software drivers.

  start --size WxH | status --json | env | windows --json | run -- PROGRAM ARGS | shot --out FILE | stop

Its sockets are in a folder that only this user can read; nothing of a real desktop is used. DRAW_THREADS (8) limits the drawing.
"""
import json, os, shutil, signal, subprocess, sys, time

args = sys.argv[1:]
NAME = "desk"
if args[:1] == ["--session"]:
    NAME, args = args[1], args[2:]
if not NAME.replace("-", "").isalnum():
    sys.exit("a session's name has letters, digits and - only")
CMD, REST = args[0], args[1:]
DIR = f"/tmp/desks-{os.getuid()}/desk-{NAME}"  # short: a socket's path has at most 107 bytes
CONFIG = """output HEADLESS-1 resolution %s position 0 0 bg #000000 solid_color
default_border pixel 2
gaps outer 14
focus_follows_mouse no
xwayland disable
"""


def alive():
    """The pid of our sway, if that very process still runs."""
    try:
        pid, start = open(f"{DIR}/pid").read().split()
        stat = open(f"/proc/{pid}/stat").read().rsplit(")", 1)[1].split()
        return int(pid) if stat[19] == start and stat[0] != "Z" else None
    except (OSError, ValueError):
        return None


def env():
    inside = os.listdir(DIR) if alive() else []
    display = next((n for n in inside if n.startswith("wayland-") and not n.endswith(".lock")), "")
    control = next((f"{DIR}/{n}" for n in inside if n.startswith("sway-ipc")), "")
    return {"XDG_RUNTIME_DIR": DIR, "WAYLAND_DISPLAY": display, "SWAYSOCK": control}


def message(*words):
    return subprocess.run(["swaymsg", "-s", env()["SWAYSOCK"], *words], capture_output=True, text=True)


def start():
    if alive():
        return
    os.makedirs(os.path.dirname(DIR), mode=0o700, exist_ok=True)
    if os.stat(os.path.dirname(DIR)).st_uid != os.getuid():
        sys.exit("refused: the folder for the sockets belongs to somebody else")
    shutil.rmtree(DIR, ignore_errors=True)
    os.mkdir(DIR, 0o700)
    with open(f"{DIR}/config", "w") as f:
        f.write(CONFIG % (REST[REST.index("--size") + 1] if "--size" in REST else "1280x720"))
    clean = {k: v for k, v in os.environ.items() if k not in ("DISPLAY", "XAUTHORITY", "WAYLAND_DISPLAY", "SWAYSOCK")}
    clean |= {"XDG_RUNTIME_DIR": DIR, "WLR_BACKENDS": "headless", "WLR_RENDERER": "pixman", "WLR_LIBINPUT_NO_DEVICES": "1",
              "LIBGL_ALWAYS_SOFTWARE": "1", "LP_NUM_THREADS": os.environ.get("DRAW_THREADS", "8")}
    log = open(f"{DIR}/log", "w")
    p = subprocess.Popen(["sway", "-c", f"{DIR}/config"], stdin=subprocess.DEVNULL, stdout=log, stderr=log, env=clean, start_new_session=True)
    with open(f"{DIR}/pid", "w") as f:
        f.write(f"{p.pid} " + open(f"/proc/{p.pid}/stat").read().rsplit(")", 1)[1].split()[19])
    for _ in range(100):
        if all(env().values()) and not message("-t", "get_version").returncode:
            subprocess.Popen([sys.executable, "-I", os.path.abspath(__file__), "--session", NAME, "keep"], stdin=subprocess.DEVNULL, stdout=log, stderr=log, start_new_session=True)
            for _ in range(100):  # until it takes steps
                if os.path.exists(f"{DIR}/input"):
                    return
                time.sleep(0.1)
            break
        if p.poll() is not None:
            break
        time.sleep(0.1)
    sys.exit("the hidden desktop did not come up:\n" + open(f"{DIR}/log").read()[-1500:])


def windows(node):
    found = [{"title": node.get("name"), "app": node.get("app_id"), "pid": node["pid"], "rect": node.get("rect")}] if node.get("pid") else []
    return found + [w for n in node.get("nodes", []) + node.get("floating_nodes", []) for w in windows(n)]


def quote(word):
    return "'" + word.replace("'", "'\\''") + "'"


if CMD == "status":
    print(json.dumps({"up": bool(alive())}))
elif CMD == "start":
    start()
elif CMD == "env":
    print("\n".join(f"export {k}={v}" for k, v in env().items()))
elif CMD == "stop":
    pid = alive()
    if pid:
        os.kill(pid, signal.SIGTERM)
        for _ in range(50):
            if not alive():
                break
            time.sleep(0.1)
        else:
            os.kill(pid, signal.SIGKILL)
elif not alive():
    sys.exit("the hidden desktop does not run")
elif CMD == "keep":
    # One mouse and one keyboard, which stay as long as the desktop: plugged in and out for every step, a busy machine lost clicks and even
    # a shift that was held. Takes steps of wlinput.py, one JSON list a line, on the socket `input`, and answers each when it is done.
    # What was pressed stays pressed until it is released, also from one connection to the next.
    import socket
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import wlinput
    held = wlinput.Display(f"{DIR}/{env()['WAYLAND_DISPLAY']}")
    door = socket.socket(socket.AF_UNIX)
    door.bind(f"{DIR}/input")
    door.listen()
    door.settimeout(1)
    done = open(f"{DIR}/steps", "w", buffering=1)  # every step with its time, to look into a session afterwards
    while alive():
        try:
            line = door.accept()[0]
        except TimeoutError:
            continue
        with line, line.makefile("rw") as f:
            try:
                for text in f:
                    step = json.loads(text)
                    done.write(f"{time.time():.3f} {' '.join(step)} | {' '.join(sorted(held.pressed))}\n")
                    try:
                        held.step(step[0], step[1:])
                        f.write("ok\n")
                    except (SystemExit, KeyError, IndexError, ValueError) as e:
                        f.write(f"no: {step} {e!r}\n".replace("\n", " ").strip() + "\n")
                    f.flush()
            except (BrokenPipeError, ConnectionResetError):
                pass
elif CMD == "windows":
    print(json.dumps(windows(json.loads(message("-t", "get_tree").stdout))))
elif CMD == "run":
    out = message("exec", " ".join(quote(w) for w in REST[REST.index("--") + 1:]))
    sys.exit(out.stderr if out.returncode else 0)
elif CMD == "shot":
    sys.exit(subprocess.run(["grim", REST[REST.index("--out") + 1]], env=dict(os.environ, **env())).returncode)
else:
    sys.exit(__doc__)
