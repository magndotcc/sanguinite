#!/bin/bash
# Records what vanilla's own commands do: run.sh CLASS ARGS...   Never starts a server.
# Java runs through tools/java and one at a time; the classes are only built again when a source changed.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
java=$here/../../../tools/java
cls=$HOME/.cache/bmc-ws/mcexec-classes
agent=$HOME/.cache/bmc-ws/mcexec-agent.jar
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$HOME/.cache/bmc-ws/mcexec-run"
exec 8> "$HOME/.cache/bmc-ws/mcexec-rig.lock"; flock 8
export BMC_JAVA_TIMEOUT=${LIMIT:-300}
if [ ! -e "$cls/built" ] || [ -n "$(find "$here" -maxdepth 1 -name '*.java' -newer "$cls/built")" ]; then
"$java" -Xmx1g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -Xmaxerrs 60 -d "$cls" -cp "$cp" "$here"/{WatchAgent,Watch,WorldRig,CommandRig,CommandOps,ModifierOps}.java
printf 'Premain-Class: mcexecfixtures.WatchAgent\n' > "$cls/m.txt"
"$java" -Xmx256m -m jdk.jartool/sun.tools.jar.Main cfm "$agent" "$cls/m.txt" -C "$cls" mcexecfixtures/WatchAgent.class
touch "$cls/built"
fi
cd "$HOME/.cache/bmc-ws/mcexec-run"
main=$1; shift
"$java" -Xmx1g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xlog:disable --sun-misc-unsafe-memory-access=allow -Duser.timezone=UTC -Dtests.pack="$here/tests_pack" --add-opens java.base/java.util=ALL-UNNAMED \
  -javaagent:"$agent" -cp "$cls:$cp" "mcexecfixtures.$main" "$@"
