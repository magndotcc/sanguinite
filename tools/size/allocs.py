#!/usr/bin/env python3
"""Names the places allocs.so counted: allocs.py PROGRAM ALLOCS.txt TICKS [--top N]. PROGRAM is the --symbols build that ran.
Prints allocations a tick, by the first function outside the runtime and std, with the callers above it."""
import argparse, bisect, collections, re, subprocess
p = argparse.ArgumentParser(); p.add_argument("program"); p.add_argument("counts"); p.add_argument("ticks", type=float); p.add_argument("--top", type=int, default=40)
a = p.parse_args()
starts, names = [], []
for l in subprocess.run(["nm", "-n", "--defined-only", a.program], capture_output=True, text=True, check=True).stdout.splitlines():
    at, kind, name = l.split(" ", 2)
    if kind in "tTwW":
        starts.append(int(at, 16)); names.append(name)
def short(at):
    n = names[bisect.bisect_right(starts, int(at, 16)) - 1]
    m = re.match(r"blood\$(?:(\w+?)_\1|(std))\.([^$(]+)", n)
    return "%s.%s" % (m[1] or m[2], re.sub(r"_[0-9a-f]{16,}$", "", m[3])) if m else "runtime." + n[:40]
total, bytes_, rows = 0, 0, collections.defaultdict(lambda: [0, 0])
for l in open(a.counts):
    f = l.split(); total += int(f[0]); bytes_ += int(f[1])
    chain = [short(x) for x in f[2:]]
    own = [c for c in chain if not c.startswith(("std.", "runtime."))] or chain or ["?"]
    r = rows[" < ".join(own[:4])]; r[0] += int(f[0]); r[1] += int(f[1])
print("%.2f allocations and %.0f bytes a tick" % (total / a.ticks, bytes_ / a.ticks))
for k, (n, b) in sorted(rows.items(), key=lambda x: -x[1][0])[:a.top]:
    print("%9.2f %9.0f  %s" % (n / a.ticks, b / a.ticks, k))
