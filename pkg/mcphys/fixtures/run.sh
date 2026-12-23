#!/bin/bash
# Records mcphys's vanilla fixtures: run.sh [CLASS ...]   (default: all, one after the other). Never starts a server.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcphys
cls=$HOME/.cache/bmc-ws/mcphys-classes
jdk=/usr/lib/jvm/java-25-openjdk-amd64/bin
java=$(cd "$here/../../.." && pwd)/tools/java # waits for a free place
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out"
"$jdk/javac" -nowarn -proc:none -d "$cls" -cp "$cp" "$here"/*.java 2>&1 | grep -v "^Note:" || true
cd "$cls"
[ $# -gt 0 ] || set -- StatesFixture MoveFixture NewHitFixture PassDownFixture TravelFixture ClipFixture PathFixture PathFixture:edge PathFixture:shared PushFixture TrigFixture BlastFixture BlastFixture:large
one() { # CLASS or CLASS:PART
  c=${1%%:*}; part=""; [ "$c" = "$1" ] || part=${1#*:}
  BMC_JAVA_TIMEOUT="${LIMIT:-600}" "$java" --sun-misc-unsafe-memory-access=allow "-Xmx${HEAP:-1g}" -cp "$cls:$cp" "mcphysfixtures.$c" "$out" $part 2>&1 | grep -E "tools/java|STDERR|STDOUT|Exception|Error|at mcphys|Caused" | sed "s,^.*\(STDERR\|STDOUT\)[^:]*: *,," | head -${LINES_MAX:-25}
}
# One Java at a time: the machine is shared.
for c in "$@"; do one "$c"; done
