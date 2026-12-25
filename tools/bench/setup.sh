#!/bin/bash
# Puts the other servers on the test machine, each in a folder of its own, from their projects' own
# finished builds, pinned by SHA-256. Runs there as the normal user and installs nothing on the system.
#   setup.sh pumpkin | calcite
# Neither server may meet Mojang's jars here without a person's word:
#  - Pumpkin is never built from source: its build downloads Mojang's server jar.
#  - Calcite starts only with `eula=true`, and its first start fetches 5,672,648 bytes of Mojang's client
#    jar. BENCH_CALCITE_EULA=accepted says that the person this runs for has agreed to both.
set -eu
root=${BENCH_ROOT:-/data/workspace/bench}; name=$1; dir=$root/$name; mkdir -p "$dir/dl"; cd "$dir/dl"
get() { # FILE URL SHA256
  [ -f "$1" ] && echo "$3  $1" | sha256sum -c --quiet 2>/dev/null && return
  curl -fsSL -o "$1" "$2"; echo "$3  $1" | sha256sum -c --quiet || { echo "$1 is not the pinned file: the nightly has moved on. Pin the new one in setup.sh." >&2; rm -f "$1"; exit 1; }
}
case $name in
pumpkin)
  get server https://github.com/Pumpkin-MC/Pumpkin/releases/download/nightly/pumpkin-X64-v3-Linux f12a5afc014e1fcf46140d6b4ac8113e4eb601bd64f813744cd74f6906bc06df
  chmod +x server; v="nightly of 2026-12-24, commit a8c53eb, x86-64-v3"
  # The flat world is made by the version that opens it.
  [ "$(cat ../version 2>/dev/null)" = "$v" ] || rm -rf ../flat-world
  echo "$v" > ../version
  # It needs a newer glibc than Debian 13 has: Debian's own package, unpacked beside it.
  get libc.deb https://deb.debian.org/debian/pool/main/g/glibc/libc6_2.43-9_amd64.deb 3fc8ff537fff1ef5f01e2d4a8d1002f912c06f3e53ef959996422da554eb70b9
  rm -rf x ../glibc; mkdir ../glibc; dpkg-deb -x libc.deb x
  cp -L $(find x -name "*.so*" -path "*x86_64-linux-gnu*" ! -type d | grep -v gconv) ../glibc/; cp /lib/x86_64-linux-gnu/libgcc_s.so.1 ../glibc/; rm -rf x
  # It makes flat worlds only from a world's own settings: one normal start without a network, then the generator changed.
  if [ ! -d ../flat-world ]; then
    rm -rf ../first; mkdir ../first; cd ../first
    printf 'seed = "114862964781274189"\n[networking.java]\naddress = "127.0.0.1:25599"\n[networking.bedrock]\nenabled = false\n[telemetry]\nenabled = false\n[update_checker]\nenabled = false\n[commands]\nuse_tty = false\n' > pumpkin.toml
    (sleep 6; echo stop; sleep 4) | timeout 40 unshare -rmn sh -c 'mount -t tmpfs none /data/home; exec ../glibc/ld-linux-x86-64.so.2 --library-path ../glibc ../dl/server' > first.log 2>&1
    python3 - world/data/minecraft/world_gen_settings.dat <<'P'
import gzip,sys
f=sys.argv[1]; d=open(f,'rb').read(); packed=d[:2]==b'\x1f\x8b'; d=gzip.decompress(d) if packed else d
s=lambda k,v: b'\x08'+len(k).to_bytes(2,'big')+k+len(v).to_bytes(2,'big')+v
old=b'\n\0\x0cbiome_source'+s(b'preset',b'minecraft:overworld')+s(b'type',b'minecraft:multi_noise')+b'\0'+s(b'settings',b'minecraft:overworld')+s(b'type',b'minecraft:noise')
assert d.count(old)==1
d=d.replace(old,s(b'settings',b'minecraft:classic_flat')+s(b'type',b'minecraft:flat'))
k=b'\x01\0\x13generate_structures'; assert d.count(k+b'\1')==1; d=d.replace(k+b'\1',k+b'\0')
open(f,'wb').write(gzip.compress(d) if packed else d)
P
    rm -rf world/dimensions; mv world ../flat-world
  fi ;;
calcite)
  [ "${BENCH_CALCITE_EULA:-}" = accepted ] || { echo "Calcite needs a person's agreement to Minecraft's EULA: see tools/bench/setup.sh" >&2; exit 3; }
  get c.tgz https://github.com/ellipog/calcite/releases/download/nightly-2026-12-24/calcite-linux-x64.tar.gz c4a07ad5d288ccfcf74cb559d51ec5e3dd0280cb09db90a99ce3bf8ac2ce5aec
  rm -rf ../app; mkdir ../app; tar xzf c.tgz --strip-components=1 -C ../app; echo "nightly of 2026-12-24, commit 0eab04c, x86-64-v3" > ../version
  # The one start with a network, for the data; the home folder is hidden from it.
  if [ ! -d ../first/cache ]; then
    rm -rf ../first; mkdir ../first; cd ../first
    echo eula=true > eula.txt
    printf 'online-mode=false\nserver-ip=127.0.0.1\nserver-port=25599\nlevel-type=minecraft:flat\n' > server.properties
    printf 'console-dashboard=off\nrecord-inputs=false\nheartbeat=false\nauto-update=off\nprofile-upload=false\n' > calcite.properties
    (sleep 15; echo stop; sleep 5) | HOME=$PWD timeout 60 unshare -rm sh -c 'mount -t tmpfs none /data/home; exec ../app/calcite' > first.log 2>&1 || true
    ls -l cache; rm -rf world
  fi ;;
esac
