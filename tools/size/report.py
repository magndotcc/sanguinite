#!/usr/bin/env python3
"""What is in a build of bmc made with --symbols: report.py BINARY [--top N] [--package NAME] [--json OUT] [--against OLD.json]

Code is counted under the package whose function it is. The code of std (generics are compiled again for every type)
and constants are counted twice over: as they are, and shared out to the packages whose functions use them, by the
calls and addresses in the machine code."""
import argparse, collections, json, re, subprocess, sys

def symbols(path):
    out = []
    for l in subprocess.run(["nm", "-S", "--defined-only", path], capture_output=True, text=True, check=True).stdout.splitlines():
        p = l.split(" ", 3)
        if len(p) == 4 and re.fullmatch(r"[0-9a-f]+", p[1]):
            out.append((int(p[0], 16), int(p[1], 16), p[2], p[3]))
    return sorted(set(out))

def readable(sym):
    """(package, name) of a symbol; the hash of an instance is left out, so its instances count together."""
    m = re.match(r"blood\$(.+)\$[0-9a-f]{16,}$", sym)
    if not m: return ("constants" if sym.startswith("qconst") else "runtime", sym)
    name = m.group(1)
    m = re.match(r"(\w+?)_(\1)\.(.*)$", name) or re.match(r"(std)()\.(.*)$", name)
    if not m: return ("other", name)
    rest = re.sub(r"_[0-9a-f]{40,}$|_[0-9a-f]{30,}$", "", m.group(3))
    rest = re.sub(r"_[0-9a-f]{16,}$", "", rest)
    return (m.group(1), rest)

def sections(path):
    out = {}
    for l in subprocess.run(["size", "-A", "-d", path], capture_output=True, text=True, check=True).stdout.splitlines():
        p = l.split()
        if len(p) == 3 and p[1].isdigit(): out[p[0]] = (int(p[1]), int(p[2]))
    return out

def references(path, syms):
    """symbol index -> set of the symbols whose code names its address."""
    import bisect
    starts = [s[0] for s in syms]
    def at(a):
        i = bisect.bisect_right(starts, a) - 1
        return i if i >= 0 and a < syms[i][0] + max(syms[i][1], 1) else None
    used = collections.defaultdict(set)
    cur = None
    proc = subprocess.Popen(["objdump", "-d", "--no-show-raw-insn", "-M", "intel", path], stdout=subprocess.PIPE, text=True)
    head = re.compile(r"^([0-9a-f]+) <"); ref = re.compile(r"(?:# |call +|jmp +)(?:0x)?([0-9a-f]+)\b")
    for l in proc.stdout:
        m = head.match(l)
        if m: cur = at(int(m.group(1), 16)); continue
        m = ref.search(l)
        if m and cur is not None:
            t = at(int(m.group(1), 16))
            if t is not None and t != cur: used[t].add(cur)
    return used

def pointers(path, syms, secs):
    """Constants that hold the addresses of others, through the relocations."""
    import bisect
    starts = [s[0] for s in syms]; out = collections.defaultdict(set)
    def at(a):
        i = bisect.bisect_right(starts, a) - 1
        return i if i >= 0 and a < syms[i][0] + max(syms[i][1], 1) else None
    if ".data.rel.ro" not in secs: return out
    data = open(path, "rb").read()
    size, addr = secs[".data.rel.ro"]
    off = None
    for l in subprocess.run(["readelf", "-SW", path], capture_output=True, text=True).stdout.splitlines():
        m = re.search(r"\.data\.rel\.ro\s+\S+\s+([0-9a-f]+)\s+([0-9a-f]+)", l)
        if m: off = int(m.group(2), 16)
    for i in range(0, size - 7, 8):
        v = int.from_bytes(data[off + i:off + i + 8], "little")
        t = at(v) if v else None
        h = at(addr + i)
        if t is not None and h is not None and t != h: out[t].add(h)
    return out

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("binary"); ap.add_argument("--top", type=int, default=25)
    ap.add_argument("--package"); ap.add_argument("--json"); ap.add_argument("--against"); a = ap.parse_args()
    secs = sections(a.binary); syms = symbols(a.binary); info = [readable(s[3]) for s in syms]
    used = references(a.binary, syms)
    for t, hs in pointers(a.binary, syms, secs).items(): used[t] |= hs
    # Who a symbol is for: its package, or for std and constants those of its users, found through them.
    memo = {}
    def owners(i, depth=0):
        if i in memo: return memo[i]
        p = info[i][0]
        if p not in ("std", "constants", "runtime", "other"): memo[i] = frozenset([p]); return memo[i]
        memo[i] = frozenset()
        got = set()
        if depth < 40:
            for u in used.get(i, ()): got |= owners(u, depth + 1)
        memo[i] = frozenset(got) or frozenset([p])
        return memo[i]
    sys.setrecursionlimit(10000)
    own = collections.Counter(); code = collections.Counter(); shared = collections.Counter(); consts = collections.Counter()
    fams = collections.defaultdict(lambda: [0, 0, collections.Counter()])
    for i, (addr, size, kind, sym) in enumerate(syms):
        p, name = info[i]
        if kind in "bB": continue
        own[p] += size
        who = owners(i)
        for w in who:
            (consts if p == "constants" else shared if p == "std" else code)[w] += size / len(who)
        if p != "constants":
            f = fams[(p, name)]; f[0] += size; f[1] += 1
            if p == "std":
                for w in who: f[2][w] += size / len(who)
    loaded = {k: v[0] for k, v in secs.items() if v[1] and not k.startswith(".tbss") and k != ".bss"}
    total = sum(loaded.values())
    print(f"loaded: {total:,} bytes   " + "  ".join(f"{k} {v:,}" for k, v in sorted(loaded.items(), key=lambda x: -x[1])[:7]))
    named = sum(s[1] for s in syms if s[2] in "rR"); print(f".rodata without a symbol (text, small constants): {secs['.rodata'][0] - named:,}\n")
    rows = sorted(set(code) | set(shared) | set(consts), key=lambda w: -(code[w] + shared[w] + consts[w]))
    print(f"{'package':12}{'own code':>12}{'std for it':>12}{'constants':>12}{'together':>12}")
    for w in rows: print(f"{w:12}{code[w]:12,.0f}{shared[w]:12,.0f}{consts[w]:12,.0f}{code[w] + shared[w] + consts[w]:12,.0f}")
    if a.package:
        print(f"\nfunctions of {a.package}")
        for (p, n), f in sorted(((k, v) for k, v in fams.items() if k[0] == a.package), key=lambda x: -x[1][0])[:a.top]: print(f"{f[0]:10,} {f[1]:5}x {n}")
        print(f"\nstd code for {a.package}")
        for (p, n), f in sorted(((k, v) for k, v in fams.items() if v[2][a.package]), key=lambda x: -x[1][2][a.package])[:a.top]: print(f"{f[2][a.package]:10,.0f} of {f[0]:9,} in {f[1]:4}x {n}")
    else:
        print("\nstd by function, all its instances")
        for (p, n), f in sorted(((k, v) for k, v in fams.items() if k[0] == "std"), key=lambda x: -x[1][0])[:a.top]:
            print(f"{f[0]:10,} {f[1]:5}x {n:44} {', '.join(f'{w} {int(b):,}' for w, b in f[2].most_common(4))}")
        print("\nlargest functions")
        for (p, n), f in sorted(((k, v) for k, v in fams.items() if k[0] != "std"), key=lambda x: -x[1][0])[:a.top]: print(f"{f[0]:10,} {f[1]:5}x {p}.{n}")
    print("\nlargest constants")
    big = sorted((i for i in range(len(syms)) if info[i][0] == "constants"), key=lambda i: -syms[i][1])
    if a.package: big = [i for i in big if a.package in owners(i)]
    for i in big[:a.top]:
        us = sorted({".".join(info[u]) for u in used.get(i, ())})
        print(f"{syms[i][1]:10,} {syms[i][3][11:23]} {', '.join(us[:4])}")
    if a.json:
        json.dump({"total": total, "packages": {w: [round(code[w]), round(shared[w]), round(consts[w])] for w in rows}}, open(a.json, "w"), indent=1)
    if a.against:
        old = json.load(open(a.against)); print(f"\nagainst {a.against}: {old['total']:,} -> {total:,} ({total - old['total']:+,})")
        for w in sorted(set(rows) | set(old["packages"]), key=lambda w: abs(sum(old['packages'].get(w, [0])) - code[w] - shared[w] - consts[w]), reverse=True)[:a.top]:
            d = code[w] + shared[w] + consts[w] - sum(old["packages"].get(w, [0]))
            if abs(d) >= 500: print(f"{w:12}{d:+12,.0f}")

main()
