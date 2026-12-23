#!/usr/bin/env python3
"""fetch.py DIR [VERSION]: downloads the official client into DIR from Mojang's version manifest.

Client jar, libraries, assets, log config and the Java runtime Mojang ships with that version. Every
file's SHA-1 is checked. Files already there and correct are kept, so it can be run again after a stop.
"""
import concurrent.futures as cf, hashlib, http.client, json, os, sys, threading, time, urllib.parse

ROOT = os.path.abspath(sys.argv[1])
VERSION = sys.argv[2] if len(sys.argv) > 2 else "26.4.1"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
RUNTIMES = "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json"


local = threading.local()


def get(url):
    """Fetches over a connection kept open per thread and host: most files are tiny."""
    u = urllib.parse.urlsplit(url)
    pool = local.__dict__.setdefault("pool", {})
    for attempt in range(4):
        try:
            if u.netloc not in pool:
                pool[u.netloc] = http.client.HTTPSConnection(u.netloc, timeout=30)
            pool[u.netloc].request("GET", u.path, headers={"User-Agent": "Mozilla/5.0"})
            r = pool[u.netloc].getresponse()
            data = r.read()
            if r.status != 200:
                raise OSError(f"HTTP {r.status} for {url}")
            return data
        except (OSError, http.client.HTTPException):
            pool.pop(u.netloc, None)
            if attempt == 3:
                raise
            time.sleep(1 + attempt)


def inside(rel):
    path = os.path.realpath(os.path.join(ROOT, rel))
    if not path.startswith(os.path.realpath(ROOT) + os.sep):
        sys.exit(f"refused path outside the folder: {rel}")
    return path


def fetch(rel, url, sha1, executable=False):
    path = inside(rel)
    if os.path.exists(path):
        with open(path, "rb") as f:
            if hashlib.sha1(f.read()).hexdigest() == sha1:
                return 0
    data = get(url)
    if hashlib.sha1(data).hexdigest() != sha1:
        raise SystemExit(f"wrong SHA-1: {url}")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path + ".part", "wb") as f:
        f.write(data)
    if executable:
        os.chmod(path + ".part", 0o755)
    os.replace(path + ".part", path)
    return len(data)


def allowed(lib):
    ok = "rules" not in lib
    for r in lib.get("rules", []):
        if r.get("os", {}).get("name", "linux") == "linux" and r.get("os", {}).get("arch", "x86_64") == "x86_64":
            ok = r["action"] == "allow"
    return ok


entry = next(v for v in json.loads(get(MANIFEST))["versions"] if v["id"] == VERSION)
fetch(f"versions/{VERSION}.json", entry["url"], entry["sha1"])
ver = json.load(open(inside(f"versions/{VERSION}.json")))
jobs = [(f"versions/{VERSION}.jar", ver["downloads"]["client"]["url"], ver["downloads"]["client"]["sha1"])]
log = ver["logging"]["client"]["file"]
jobs.append(("versions/log4j2.xml", log["url"], log["sha1"]))
classpath = []
for lib in ver["libraries"]:
    if not allowed(lib) or "artifact" not in lib.get("downloads", {}):
        continue
    a = lib["downloads"]["artifact"]
    classpath.append("libraries/" + a["path"])
    jobs.append(("libraries/" + a["path"], a["url"], a["sha1"]))
idx = ver["assetIndex"]
fetch(f"assets/indexes/{idx['id']}.json", idx["url"], idx["sha1"])
for h in {o["hash"] for o in json.load(open(inside(f"assets/indexes/{idx['id']}.json")))["objects"].values()}:
    jobs.append((f"assets/objects/{h[:2]}/{h}", f"https://resources.download.minecraft.net/{h[:2]}/{h}", h))
rt = json.loads(get(RUNTIMES))["linux"][ver["javaVersion"]["component"]][0]["manifest"]
fetch("java.json", rt["url"], rt["sha1"])
links = []
for rel, f in json.load(open(inside("java.json")))["files"].items():
    if f["type"] == "file":
        raw = f["downloads"]["raw"]
        jobs.append(("java/" + rel, raw["url"], raw["sha1"], f.get("executable", False)))
    elif f["type"] == "link":
        links.append((rel, f["target"]))
with cf.ThreadPoolExecutor(16) as pool:
    sizes = list(pool.map(lambda j: fetch(*j), jobs))
for rel, target in links:
    path = os.path.join(ROOT, "java", rel)
    inside(os.path.relpath(os.path.join(os.path.dirname(path), target), ROOT))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if not os.path.lexists(path):
        os.symlink(target, path)
with open(inside("launch.json"), "w") as f:
    json.dump({"version": VERSION, "main": ver["mainClass"], "assets": idx["id"],
               "classpath": classpath + [f"versions/{VERSION}.jar"]}, f)
print(f"{len(jobs)} files checked, {sum(sizes) // 1000000} MB downloaded")
