#!/bin/bash
# Makes the recorded chunks mcstore's tests read, with vanilla's own classes: gen.sh OUT
# OUT gets `*_64.nbts`, `regions/`, `names.txt` and `chunk_nbt_status.jsonl`; tools/slime/gen.sh makes the
# Slime files from them. Needs /tmp/mc-oracle (the server's classes and Calcite's probes, compiled).
set -eu
here=$(cd "$(dirname "$0")" && pwd); mkdir -p "$1/regions"; out=$(cd "$1" && pwd)
work=${MCSTORE_WORK:-$HOME/.cache/bmc-ws/mcstore-classes}; mkdir -p "$work/classes" "$work/out"
java=$here/../../../tools/java
probes=${PROBES:-/tmp/mc-oracle/probe-classes}
cp="$work/classes:$probes:$(cat "${CLASSPATH_FILE:-/tmp/mc-oracle/classpath.txt}")"
"$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$cp" -d "$work/classes" "$here/GenRegion.java" "$here/ChunkNbtRerun.java"
cd "$work"
log=${LOG4J:-/tmp/calcite-ref/src/oracle/vanilla-adapter/log4j2.xml}
region() { # NAME DIMENSION X Z
  "$java" -Xmx1500m -Xss64m -Dlog4j2.configurationFile="$log" -cp "$cp" calcite.rig.vanilla.GenRegion 20260 "$2" "$3" "$4" "$work/out/$1" "$1"
  cp "$work/out/$1/$1.r.$3.$4.mca" "$out/regions/"
  # Every sixteenth chunk, from the sixth.
  python3 -I - "$work/out/$1/$1.nbts" "$out/$1_64.nbts" << 'END'
import struct, sys
data = open(sys.argv[1], "rb").read()
chunks, at = [], 4
for _ in range(struct.unpack(">I", data[:4])[0]):
    end = at + 4 + struct.unpack(">I", data[at:at + 4])[0]
    chunks.append(data[at:end])
    at = end
kept = chunks[5::16]
open(sys.argv[2], "wb").write(struct.pack(">I", len(kept)) + b"".join(kept))
END
}
for one in ${ONLY:-overworld nether end status}; do
  case $one in
    overworld) region overworld minecraft:overworld 0 0; cp "$work/out/overworld/names.txt" "$out/";;
    nether) region nether minecraft:nether 0 0;;
    end) region end minecraft:end 2 0;;
    status) "$java" -Xmx1500m -Xss64m -Dlog4j2.configurationFile="$log" -cp "$cp" calcite.rig.vanilla.ChunkNbtRerun \
      "${BMC_GOLDENS:-$HOME/.cache/bmc-ref/goldens}/chunk_nbt.jsonl" "$out/chunk_nbt_status.jsonl";;
  esac
done
