#!/bin/bash
# Records vanilla's chunk packets into ~/.cache/bmc-ref/fixtures/mcworld (see Packets.java). About a minute.
#   pkg/mcworld/tools/packets.sh [NAME,KIND,SEED,CHUNK_X,CHUNK_Z ...]
# Needs /tmp/mc-oracle and /tmp/calcite-ref.
set -eu
here=$(cd "$(dirname "$0")" && pwd); java=$here/../../../tools/java
work=$HOME/.cache/bmc-ws/mcworld-packets; mkdir -p "$work"
cp=/tmp/mc-oracle/probe-classes:$(cat /tmp/mc-oracle/classpath.txt)
"$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$cp" -d "$work" "$here/Packets.java"
[ $# -gt 0 ] || set -- flat,flat,1,0,0 plains,overworld,12345,0,0 far,overworld,-77,-300,420 west,overworld,4711,-1200,64 \
  south,overworld,99,37,2100 hills,overworld,2024,800,-800 nether,nether,-2815281200830974114,0,0 lava,nether,5,60,-90 \
  end,end,-26944054167015294,0,0 islands,end,8,90,70
"$java" -Xmx1g -Dlog4j2.configurationFile=/tmp/calcite-ref/src/oracle/vanilla-adapter/log4j2.xml \
  -cp "$work:$cp" calcite.rig.vanilla.Packets "$HOME/.cache/bmc-ref/fixtures/mcworld" "$@" > "$work/log"
