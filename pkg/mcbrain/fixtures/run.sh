#!/bin/bash
# Records mcbrain's vanilla traces: run.sh SCENARIO.txt ...   (default: all of scenarios/). NOBUILD=1 skips compiling.
# Never starts a server. Uses mcentity's recorder (its fixtures folder) and one JVM of 1 GB.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../../.." && pwd)
base=$HOME/.cache/bmc-ws/good/mcentity/fixtures
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcbrain/traces
cls=$HOME/.cache/bmc-ws/mcbrain-classes
agent=$HOME/.cache/bmc-ws/mcbrain-agent.jar
tmp=$HOME/.cache/bmc-ws/mcbrain-tmp
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out" "$tmp"
if [ -z "${NOBUILD:-}" ]; then
  "$root/tools/java" -Xmx700m -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$cls" -cp "$cp" "$base"/{Seeds,SeedAgent,Support,FakeLevel,RigLevel,Rig}.java "$here"/*.java 2>&1 | grep -v "^Note:" || true
  printf 'Premain-Class: mcentityfixtures.BrainAgent\n' > "$tmp/m.txt"
  "$root/tools/java" -Xmx200m -m jdk.jartool/sun.tools.jar.Main cfm "$agent" "$tmp/m.txt" -C "$cls" mcentityfixtures/SeedAgent.class -C "$cls" mcentityfixtures/BrainAgent.class -C "$cls" mcentityfixtures/OrderAgent.class
fi
[ $# -gt 0 ] || set -- "$here"/scenarios/*.txt
files=(); for f in "$@"; do files+=("$(realpath "$f")"); done
cd "$tmp"
"$root/tools/java" -Xlog:disable --sun-misc-unsafe-memory-access=allow --add-opens java.base/java.util=ALL-UNNAMED -Djava.io.tmpdir="$tmp" -Xmx1g -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.BrainRig "$out" "${files[@]}" 2>&1 | grep -vE "INFO|^WARNING" | cut -c1-260 | head -"${LINES_MAX:-40}"
rm -rf "$tmp"/poi*
