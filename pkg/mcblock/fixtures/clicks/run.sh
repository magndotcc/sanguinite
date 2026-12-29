#!/bin/bash
# Records clicks on blocks in all their states with vanilla's own classes: run.sh [PART ...] (0 to 3, default all, one after the other).
# KIND=Both records clicks with something in each hand instead (both0.txt to both3.txt).
# It stands on the rig of pkg/mcuse/fixtures, compiled into a folder of its own; NOBUILD=1 skips that. Never starts a server.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
export RIG_WS=$HOME/.cache/bmc-ws/mcblock-clicks
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcblock
java=$here/../../../../tools/java
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$RIG_WS/none" "$out"
if [ -z "${NOBUILD:-}" ]; then
# Builds the rig and records none of its groups.
BMC_FIXTURES=$RIG_WS/none "$here/../../../mcuse/fixtures/run.sh" nothing
"$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$RIG_WS/classes" -cp "$RIG_WS/classes:$cp" "$here"/*.java 2>&1 | grep -v "^Note:\|^WARNING" || true
fi
cd "$RIG_WS"
[ $# -gt 0 ] || set -- 0 1 2 3
for part in "$@"; do
BMC_JAVA_TIMEOUT=${LIMIT:-1200} "$java" -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:-OmitStackTraceInFastThrow -Xlog:disable --sun-misc-unsafe-memory-access=allow -Xmx1g "-Dmost=${MOST:-40}" -javaagent:"$RIG_WS/agent.jar" -cp "$RIG_WS/classes:$cp" "mcentityfixtures.${KIND:-States}" "$out" "$part" 4 2>&1 |
  grep -vE "INFO|main/WARN|Invalid recipe|^WARNING" | cut -c1-260 | head -40
done
