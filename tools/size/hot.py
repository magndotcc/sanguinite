#!/usr/bin/env python3
"""Which functions of a program need speed: turns samples into tools/size/hot.txt.

    hot.py PROGRAM [--share 99] [--with OLD.txt] SAMPLES... > hot.txt
    hot.py PROGRAM --check hot.txt SAMPLES...      is the list still right? Fails if more than --slack 2 % of a run is outside it

PROGRAM is a --symbols build and each SAMPLES a file `sample` wrote while that very program ran. For each file the
functions that together took `share` per cent of its time are hot. The result is those of all files, and of the list OLD,
which may come from another build.
"""
import argparse, bisect, collections, re, subprocess

# Kept fast as a whole: making terrain spreads over so many small functions that building the rest of these packages small cost it 2 %.
# mcblock too (30 Dec): updates do as well, and which of them run depends on what players build. It is small.
WHOLE = "mcblock mcchunk mcfeat mcgen mcphys mcticket mcwire mcworld".split()

p = argparse.ArgumentParser()
p.add_argument("program"); p.add_argument("samples", nargs="+"); p.add_argument("--share", type=float, default=99); p.add_argument("--with", dest="old")
p.add_argument("--check"); p.add_argument("--slack", type=float, default=2)
a = p.parse_args()

starts, names = [], []
for line in subprocess.run(["nm", "-nC", "--defined-only", a.program], capture_output=True, text=True, check=True).stdout.splitlines():
    at, kind, name = line.split(" ", 2)
    if kind in "tTwW":
        starts.append(int(at, 16)); names.append(name)
if not starts:
    raise SystemExit("hot.py: %s has no symbols: build it with --symbols" % a.program)

def short(name):
    """`pkg.function` as tools/size/clang reads it, or None for the runtime's own, which always keep their speed."""
    m = re.match(r"blood\$(?:(\w+?)_\1|(std))\.([^$(]+)\$", name)
    return m and "%s.%s" % (m[1] or m[2], re.sub(r"_[0-9a-f]{16,}$", "", m[3]))

hot, runs, brief = collections.defaultdict(float), [], collections.Counter()
for f in a.samples:
    took = collections.Counter()
    for line in open(f):
        n, at = line.split(); at = int(at, 16)
        if not starts[0] <= at < starts[-1] + 65536:
            continue  # the C library's
        took[short(names[bisect.bisect_right(starts, at) - 1])] += int(n)
    if not took:
        raise SystemExit("hot.py: %s has no place in %s" % (f, a.program))
    if sum(took.values()) < 200:
        brief += took  # a start: too short to judge alone
    else:
        runs.append(took)
if a.check:
    known, bad = {l.partition("#")[0].strip() for l in open(a.check)}, False
    for i, took in enumerate(runs + ([brief] if brief else [])):
        all_ = sum(took.values())
        out = [(100 * n / all_, name) for name, n in took.most_common() if name and name not in known and name.split(".")[0] + ".*" not in known]
        share = sum(n for n, _ in out); bad |= share > a.slack
        print("run %d: %.1f %% outside the list%s" % (i + 1, share, "".join("\n  %5.2f  %s" % x for x in out[:8]) if share > a.slack else ""))
    raise SystemExit("hot.txt is out of date: run tools/size/profile" if bad else 0)
for took in runs + ([brief] if brief else []):
    all_ = sum(took.values())
    seen = took.pop(None, 0)
    for name, n in took.most_common():
        if 100 * seen / all_ >= a.share:
            break
        seen += n
        hot[name] = max(hot[name], 100 * n / all_)
for line in open(a.old) if a.old else []:
    name, _, share = line.partition("#")
    if name.strip():
        hot[name.strip()] = max(hot[name.strip()], float(share or 0))
print("# The functions a running server spends its time in, made by tools/size/hot.py. All others are built small.")
print("# Together 99 % of it (more made nothing faster). After each: the largest share of the time it took in one of the measured runs, in per cent.")
for name in sorted(hot):
    print("%s # %.2f" % (name, hot[name]))
for name in WHOLE:
    print("%s.*" % name)
