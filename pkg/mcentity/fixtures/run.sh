#!/bin/bash
# Records mcentity's vanilla traces: run.sh SCENARIO.txt ...   (default: all of scenarios/). Never starts a server.
# Java runs through tools/java and one at a time; the classes are only built again when a source changed.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
java=$here/../../../tools/java
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcentity/traces
cls=$HOME/.cache/bmc-ws/mcentity-classes
agent=$HOME/.cache/bmc-ws/mcentity-agent.jar
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out"
exec 8> "$HOME/.cache/bmc-ws/mcentity-rig.lock"; flock 8
export RIG_DATA=1
export BMC_JAVA_TIMEOUT=${LIMIT:-300}
if [ ! -e "$cls/built" ] || [ -n "$(find "$here" -maxdepth 1 -name '*.java' -newer "$cls/built")" ]; then
"$java" -Xmx1g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$cls" -cp "$cp" "$here"/{Seeds,SeedAgent,Support,FakeLevel,RigLevel,Rig,Kinds,Offsets,Modifiers,Voices,Tables,Seats,Harm,Synced,Douse,Instances,Drops}.java 2>&1 | grep -v "^Note:" || true
printf 'Premain-Class: mcentityfixtures.SeedAgent\n' > "$cls/m.txt"
"$java" -Xmx256m -m jdk.jartool/sun.tools.jar.Main cfm "$agent" "$cls/m.txt" -C "$cls" mcentityfixtures/SeedAgent.class
[ ! -e "$cls/mcentityfixtures/Rig.class" ] || touch "$cls/built"
fi
[ $# -gt 0 ] || set -- "$here"/scenarios/*.txt
files=(); for f in "$@"; do files+=("$(realpath "$f")"); done
cd "$cls"
run() { "$java" -Xmx1g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xlog:disable --sun-misc-unsafe-memory-access=allow "$@"; }
[ -z "${KINDS:-}" ] || { run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Kinds "$out/.."; exit; }
[ -z "${OFFSETS:-}" ] || { run -cp "$cls:$cp" mcentityfixtures.Offsets "$out/.."; exit; }
[ -z "${VOICES:-}" ] || { run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Voices "$out/.."; exit; }
[ -z "${SYNCED:-}" ] || { run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Synced "${SYNCED}"; exit; }
[ -z "${TABLES:-}" ] || { run -cp "$cls:$cp" mcentityfixtures.Tables "$out/.."; exit; }
[ -z "${DROPS:-}" ] || { python3 -I "$here/drops.py" "${REGISTRIES:-/tmp/mc-ref-26/generated/reports/registries.json}" > "$cls/drops_in.txt"; run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Drops "$cls/drops_in.txt" "$out/../drops.tsv"; exit; }
[ -z "${INSTANCES:-}" ] || { run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Instances "$out/.."; exit; }
[ -z "${DOUSE:-}" ] || { run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Douse "$out/.."; exit; }
[ -z "${HARM:-}" ] || { run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Harm "$out/.."; exit; }
[ -z "${SEATS:-}" ] || { run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Seats "$out/.."; exit; }
[ -z "${MODIFIERS:-}" ] || { run -cp "$cls:$cp" mcentityfixtures.Modifiers "$out/.."; exit; }
run -javaagent:"$agent" -cp "$cls:$cp" mcentityfixtures.Rig "$out" "${files[@]}" 2>&1 | grep -vE "INFO|^WARNING" | cut -c1-260 | head -"${LINES_MAX:-40}"
