#!/bin/bash
# Records vanilla's answers for mcspawn: run.sh [rules|finalize|natural|special|saved|shots|odd|light ...] (default: all). Never starts a server.
# It stands on mcentity's level for recordings, which is copied once and told which class of level to make; remove
# the work folder's src to take the newest.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
java=$here/../../../tools/java
base=$here/../../mcentity/fixtures
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcspawn
work=$HOME/.cache/bmc-ws/mcspawn-rig; cls=$work/classes; src=$work/src
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$src" "$out"
export BMC_JAVA_TIMEOUT=${LIMIT:-300}
exec 8> "$work/lock"; flock 8
if [ ! -e "$cls/built" ] || [ -n "$(find "$here" -name '*.java' -newer "$cls/built")" ]; then
  if [ ! -e "$src/RigLevel.java" ]; then
  cp "$base"/{Seeds,SeedAgent,Support,FakeLevel,RigLevel,Rig}.java "$src"
  sed -i 's/RigLevel l = FakeLevel.make(RigLevel.class);/RigLevel l = FakeLevel.make(KIND);/; s/^    protected RigLevel() {}/    public static Class<? extends RigLevel> KIND = RigLevel.class;\n&/' "$src/RigLevel.java"
  grep -q 'make(KIND)' "$src/RigLevel.java"
  fi
  "$java" -Xmx1g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$cls" -cp "$cp" "$src"/*.java "$here"/*.java 2>&1 | grep -v "^Note:" || true
  [ -e "$cls/mcspawnfixtures/SpawnRig.class" ]
  printf 'Premain-Class: mcentityfixtures.SeedAgent\n' > "$work/m.txt"
  "$java" -Xmx256m -m jdk.jartool/sun.tools.jar.Main cfm "$work/agent.jar" "$work/m.txt" -C "$cls" mcentityfixtures/SeedAgent.class
  printf 'Premain-Class: mcspawnfixtures.DayAgent\n' > "$work/m.txt"
  "$java" -Xmx256m -m jdk.jartool/sun.tools.jar.Main cfm "$work/day.jar" "$work/m.txt" -C "$cls" mcspawnfixtures/DayAgent.class
  touch "$cls/built"
fi
[ $# -gt 0 ] || set -- rules finalize natural special saved shots odd light
cd "$cls"
rest=()
for k in "$@"; do
  if [ "$k" = light ]; then "$java" -Xmx1g -cp "$cls:$cp" mcspawnfixtures.LightDraws "$out/light_draws.txt" 2>&1 | grep -v "^WARNING" || true; else rest+=("$k"); fi
done
[ ${#rest[@]} -gt 0 ] || exit 0
set -- "${rest[@]}"
"$java" -Xmx1g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xlog:disable --sun-misc-unsafe-memory-access=allow -javaagent:"$work/agent.jar" -javaagent:"$work/day.jar" -cp "$cls:$cp" mcspawnfixtures.SpawnRig "$out" "$@" 2>&1 | grep -vE "INFO|^WARNING" | cut -c1-300 | head -60
