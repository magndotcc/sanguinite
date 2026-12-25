#!/usr/bin/env python3
"""Writes scenarios/children.txt: random pairs of animals and their children. Always the same text."""
import os, random

r = random.Random(26041)
out = ["# Written by children.py: random parents, bred without the walk to each other, and what their children take after them."]
MASK = (1 << 48) - 1


def seed_for(bound):
    """A state of Java's generator whose next nextInt(bound) is 0."""
    while True:
        s = r.getrandbits(48)
        n = ((s * 0x5DEECE66D + 11) & MASK) >> 17
        if (n * bound >> 31 if bound & (bound - 1) == 0 else n % bound) == 0:
            return s


def num(low, high):
    return repr(round(r.uniform(low, high), 4))


def horse(kind):
    a = f" attr=max_health,{num(12, 34)} attr=jump_strength,{num(0.3, 1.1)} attr=movement_speed,{num(0.09, 0.38)}"
    if r.random() < 0.2:
        a = r.choice([" attr=max_health,30 attr=jump_strength,1 attr=movement_speed,0.3375", " attr=max_health,15 attr=jump_strength,0.4 attr=movement_speed,0.1125"])
    if kind == "horse":
        a += f" data=19,{r.randrange(7) | r.randrange(5) << 8}"
    return a + r.choice(["", f" owner={r.randint(1, 2)}"])


def llama():
    return horse("llama") + f" data=20,{r.randint(1, 5)} data=21,{r.randrange(4)}"


def tame():
    return r.choice(["", f" owner={r.randint(1, 2)}", f" owner={r.randint(1, 2)}"])


LOOKS = {
    "cow": lambda: f" data=18,{r.randrange(3)} data=19,{r.randrange(2)}",
    "pig": lambda: f" data=19,{r.randrange(3)} data=20,{r.randrange(2)}",
    "chicken": lambda: f" data=18,{r.randrange(3)} data=19,{r.randrange(2)}",
    "mooshroom": lambda: f" data=18,{r.randrange(2)}" + (f" seed={seed_for(1024)}" if r.random() < 0.3 else ""),
    "sheep": lambda: f" data=18,{r.randrange(32)}",
    "cat": lambda: f" data=20,{r.randrange(11)}{tame()} data=23,{r.randrange(16)}",
    "wolf": lambda: f" data=23,{r.randrange(9)}{tame()} data=21,{r.randrange(16)} data=24,{r.randrange(7)}",
    "rabbit": lambda: f" kind={r.randrange(6)}",
    "axolotl": lambda: f" data=18,{r.randrange(5)}" + (f" seed={seed_for(1200)}" if r.random() < 0.3 else ""),
    "fox": lambda: f" fox={r.randrange(2)}",
    "panda": lambda: f" gene={r.randrange(7)},{r.randrange(7)}",
    "nautilus": tame,
    "horse": lambda: horse("horse"),
    "donkey": lambda: horse("donkey"),
    "llama": llama,
    "trader_llama": llama,
}
PAIRS = [(k, k) for k in LOOKS] + [("horse", "donkey"), ("donkey", "horse"), ("llama", "trader_llama"), ("trader_llama", "llama")]
PAIRS += [(k, k) for k in ("bee", "ocelot", "strider", "hoglin")]
BRAINS = ("axolotl", "hoglin", "nautilus")  # another package thinks for these: they are only looked at

n = 0
for a, b in PAIRS:
    for c in range(60):
        n += 1
        out.append(f"case {a}_{b}_{c} {26000 + n * 7}")
        out.append(f"world data=1 traits=1 drops={int(r.random() < 0.7)}")
        out.append("fill -4 60 -4 4 60 4 grass_block")
        out.append("player 3.5 61 3.5 0")
        out.append("player -3.5 61 -3.5 90")
        for k in (a, b):
            look = LOOKS.get(k, lambda: "")()
            if a == b == "sheep" and r.random() < 0.3:
                look = f" data=18,{r.choice([0, 4, 6, 7, 10, 11, 13, 14, 15])}"
            love = r.choice([" love", " love=1", " love=2"])
            out.append(f"spawn {k} {num(-2, 2)} 61 {num(-2, 2)} {r.randrange(360)}{look}{love}")
        for _ in range(2):
            out.append("do 3 breed=4")
            out.append("show")
        if a not in BRAINS:
            out.append("tick 1")
open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "scenarios", "children.txt"), "w").write("\n".join(out) + "\n")
print(n, "pairs")
