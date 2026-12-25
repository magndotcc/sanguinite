#!/bin/bash
# Records mcblock's vanilla fixtures: run.sh [OP,OP...] (default: every recording, one after the other, in one Java).
# `run.sh facts` writes facts_data.blood again instead. Never starts a server.
#   PER_BLOCK=48 SALT=1 BMC_FIXTURES=DIR run.sh   records another, larger set; replay it with BMC_SIM_OTHER=1.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcblock
cls=$HOME/.cache/bmc-ws/mcblock-classes
java=$(cd "$here/../../.." && pwd)/tools/java # waits for a free place
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out"
BMC_JAVA_TIMEOUT=200 "$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$cls" -cp "$cp" "$here"/*.java 2>&1 | grep -v "^Note:\|^WARNING\|Unsafe\|^ *^$" || true
cd "$cls"
ops=${1:-place,use,item,attack,break,blast,step,fall,inside,shot,pour,set,destroy,shape,neighbor,tick,random,survive,signal,precip,call,scene,machine,works,loose}
if [ "$ops" = facts ]; then what=(Facts "$here/../facts_data.blood"); else what=(Sim "$ops" "$out" "${PER_BLOCK:-24}"); fi
BMC_JAVA_TIMEOUT=${LIMIT:-560} "$java" "-Dsalt=${SALT:-0}" -Xmx1g -XX:ActiveProcessorCount=2 -cp "$cls:$cp" "${what[@]}" 2>&1 |
  grep -v '^WARN\|^$\|Cannot get prop\|Turning off\|Exception while up' | cut -c1-230
