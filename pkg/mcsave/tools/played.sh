#!/bin/bash
# Has vanilla's own classes load everything in worlds our server played on, and write it again: see VanillaPlayed.java.
#   pkg/mcsave/tools/played.sh WORLD...
# WORLD is a folder with level.dat, in vanilla's format. Needs /tmp/mc-oracle. No server is started.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$here/../../..; java=$root/tools/java; tiles=$root/pkg/mctile/tools
work=$HOME/.cache/bmc-ws/mcsave-played; mkdir -p "$work/classes"; cp=$(cat /tmp/mc-oracle/classpath.txt)
if [ ! -f "$work/classes/VanillaPlayed.class" ] || [ -n "$(find "$here/VanillaPlayed.java" "$tiles" -name '*.java' -newer "$work/classes/VanillaPlayed.class")" ]; then
  "$java" -Xmx1g -cp "$cp" "$tiles/Open.java" "$work/open" net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate
  "$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$work/open:$cp" -sourcepath "$tiles:$here" -d "$work/classes" "$here/VanillaPlayed.java"
fi
cd "$work"; all=0
for w in "$@"; do
  ok=0; rm -f result; "$java" -Xmx1g -cp "$work/classes:$cp" VanillaPlayed "$w" "$work/result" > log 2>&1 || ok=$?
  echo "$w:"; if [ -f result ]; then cat result; else tail -n 20 log; fi; [ $ok = 0 ] || all=1
done
exit $all
