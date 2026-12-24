"""Input for a hidden Wayland display: real key codes and relative mouse motion, which a game that has
locked the pointer needs. Speaks the Wayland wire protocol itself, so nothing has to be installed.

run(socket_path, steps): each step is a list of words.
  tap KEY[+KEY..] [S] | down KEY.. | up KEY.. | text WORDS.. | wait S | look DYAW DPITCH (degrees)
  at X Y (pointer, in windows) | click [left|right|middle] [S] | hold BUTTON | release BUTTON | scroll N
"""
import array, json, os, socket, struct, tempfile, time

KEYS = {k: i + 2 for i, k in enumerate("1234567890-=")}
KEYS |= {k: i + 16 for i, k in enumerate("qwertyuiop[]")} | {k: i + 30 for i, k in enumerate("asdfghjkl;'`")}
KEYS |= {k: i + 43 for i, k in enumerate("\\zxcvbnm,./")}
KEYS |= {f"f{i}": 58 + i for i in range(1, 11)} | {"f11": 87, "f12": 88}
KEYS |= dict(esc=1, backspace=14, tab=15, enter=28, ctrl=29, shift=42, alt=56, space=57, up=103, left=105, right=106, down=108, delete=111)
SHIFTED = dict(zip('!@#$%^&*()_+{}:"~|<>?', "1234567890-=[];'`\\,./"))
BUTTONS = dict(left=0x110, right=0x111, middle=0x112)
KEYMAP = b"""xkb_keymap { xkb_keycodes { include "evdev+aliases(qwerty)" }; xkb_types { include "complete" };
xkb_compat { include "complete" }; xkb_symbols { include "pc+us+inet(evdev)"
key <FK09> { type = "ONE_LEVEL", symbols[Group1] = [ eacute ] }; key <FK10> { type = "ONE_LEVEL", symbols[Group1] = [ U1F600 ] }; }; };\0"""
KEYS |= {"\u00e9": 67, "\U0001f600": 68}  # e acute and a grinning face, in the places of F9 and F10


class Remote:
    """The same steps, done by the mouse and keyboard that stay on a desktop of desk.py."""
    def __init__(self, path):
        s = socket.socket(socket.AF_UNIX)
        s.settimeout(120)
        s.connect(path)
        self.f = s.makefile("rw")

    def step(self, op, a):
        self.f.write(json.dumps([op, *a]) + "\n")
        self.f.flush()
        said = self.f.readline().strip()
        if said != "ok":
            raise SystemExit(f"input: {said or 'the desktop is gone'}")


def on(path):
    """Input for the display with this socket: by what stays there, else by a mouse and keyboard of our own."""
    door = os.path.join(os.path.dirname(path), "input")
    return Remote(door) if os.path.exists(door) else Display(path)


class Display:
    def __init__(self, path):
        self.s = socket.socket(socket.AF_UNIX)
        self.s.settimeout(5)
        self.s.connect(path)
        self.last, self.buf, self.mods, self.pressed = 1, b"", 0, set()
        reg = self.new()
        self.send(1, 1, struct.pack("=I", reg))
        self.globals = {}
        self.sync(reg)
        self.seat = self.bind(reg, "wl_seat", 1)
        pm = self.bind(reg, "zwlr_virtual_pointer_manager_v1", 1)
        km = self.bind(reg, "zwp_virtual_keyboard_manager_v1", 1)
        self.p, self.k = self.new(), None
        self.send(pm, 0, struct.pack("=II", self.seat, self.p))
        self.k = self.new()
        self.send(km, 0, struct.pack("=II", self.seat, self.k))
        with tempfile.TemporaryFile() as f:
            f.write(KEYMAP)
            f.flush()
            self.send(self.k, 0, struct.pack("=II", 1, len(KEYMAP)), f.fileno())
            self.sync()
        time.sleep(0.15)

    def new(self):
        self.last += 1
        return self.last

    def send(self, obj, op, body=b"", fd=None):
        msg = struct.pack("=II", obj, (8 + len(body)) << 16 | op) + body
        anc = [] if fd is None else [(socket.SOL_SOCKET, socket.SCM_RIGHTS, array.array("i", [fd]))]
        self.s.sendmsg([msg], anc)

    def bind(self, reg, name, version):
        if name not in self.globals:
            raise SystemExit(f"the display has no {name}")
        i, raw = self.new(), name.encode() + b"\0"
        raw += b"\0" * (-len(raw) % 4)
        self.send(reg, 0, struct.pack("=II", self.globals[name], len(name) + 1) + raw + struct.pack("=II", version, i))
        return i

    def sync(self, reg=None):
        cb = self.new()
        self.send(1, 0, struct.pack("=I", cb))
        while True:
            while len(self.buf) < 8 or len(self.buf) < struct.unpack_from("=I", self.buf, 4)[0] >> 16:
                data = self.s.recv(65536)
                if not data:
                    raise SystemExit("the display closed the connection")
                self.buf += data
            obj, so = struct.unpack_from("=II", self.buf)
            body, self.buf = self.buf[8:so >> 16], self.buf[so >> 16:]
            if obj == 1 and so & 0xFFFF == 0:
                raise SystemExit(f"display error: {body!r}")
            if obj == reg and so & 0xFFFF == 0:
                n, ln = struct.unpack_from("=II", body)
                self.globals[body[8:7 + ln].decode()] = n
            if obj == cb:
                return

    def now(self):
        return int(time.monotonic() * 1000) & 0xFFFFFFFF

    def key(self, name, on):
        if (name in self.pressed) == bool(on):  # released twice, a shift counted as held: only what changes something is passed on
            return
        (self.pressed.add if on else self.pressed.discard)(name)
        code = KEYS[name]
        self.send(self.k, 1, struct.pack("=III", self.now(), code, on))
        bit = {"shift": 1, "ctrl": 4, "alt": 8}.get(name, 0)
        if bit:
            self.mods = self.mods | bit if on else self.mods & ~bit
            self.send(self.k, 2, struct.pack("=IIII", self.mods, 0, 0, 0))

    def button(self, name, on):
        if self.mods:  # said again: a click with a held shift must not lose it
            self.send(self.k, 2, struct.pack("=IIII", self.mods, 0, 0, 0))
        self.send(self.p, 2, struct.pack("=III", self.now(), BUTTONS[name], on))
        self.send(self.p, 4)

    def step(self, op, a):
        if op == "wait":
            time.sleep(float(a[0]))
        elif op in ("down", "up"):
            for k in a:
                self.key(k, op == "down")
        elif op == "tap":
            keys = a[0].split("+")
            for k in keys:
                self.key(k, 1)
                time.sleep(0.03)
            time.sleep(float(a[1]) if len(a) > 1 else 0.07)
            for k in reversed(keys):
                self.key(k, 0)
        elif op == "text":
            for c in " ".join(a):
                base = SHIFTED.get(c, c.lower())
                shift = c in SHIFTED or c.isupper()
                name = "space" if c == " " else base
                shift and self.key("shift", 1)
                self.key(name, 1)
                self.key(name, 0)
                shift and self.key("shift", 0)
                time.sleep(0.012)
        elif op == "look":  # 0.15 degrees a pixel at the default sensitivity
            dx, dy = float(a[0]) / 0.15, float(a[1]) / 0.15
            n = max(1, int(max(abs(dx), abs(dy)) / 40))
            for _ in range(n):
                self.send(self.p, 0, struct.pack("=Iii", self.now(), round(dx / n * 256), round(dy / n * 256)))
                self.send(self.p, 4)
                time.sleep(0.012)
        elif op == "at":
            self.send(self.p, 1, struct.pack("=IIIII", self.now(), int(a[0]), int(a[1]), 1280, 720))
            self.send(self.p, 4)
            self.sync()
            time.sleep(0.08)  # a frame, also where the processor draws: a click must not come before the client knows the place
        elif op == "click":
            self.button(a[0] if a else "left", 1)
            time.sleep(float(a[1]) if len(a) > 1 else 0.07)
            self.button(a[0] if a else "left", 0)
        elif op in ("hold", "release"):
            self.button(a[0], op == "hold")
        elif op == "scroll":
            n = int(a[0])
            for _ in range(abs(n)):
                d = 1 if n > 0 else -1
                self.send(self.p, 5, struct.pack("=I", 0))
                self.send(self.p, 7, struct.pack("=IIii", self.now(), 0, d * 15 * 256, d))
                self.send(self.p, 4)
                time.sleep(0.05)
        else:
            raise SystemExit(f"unknown step {op}")
        self.sync()
