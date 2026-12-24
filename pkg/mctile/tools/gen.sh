#!/bin/sh
# Writes the fixtures the tests of mctile read, from vanilla's own classes: gen.sh CLASS OUT_DIR [ARGS...]
# CLASS is a file here without its ending (GenData, GenTicks, GenOthers, GenHands, GenEdits, GenChains). No server is started.
# Java runs through tools/java, which lets only a few of them run at once; HEAP sets how much memory it may take.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
class=$1; out=$2; shift 2
java=$here/../../../tools/java
heap=-Xmx${HEAP:-1g}
work=${XDG_CACHE_HOME:-$HOME/.cache}/bmc-ws/mctile-classes
mkdir -p "$work" "$out"
out=$(cd "$out" && pwd)
cp=$(cat "${ORACLE_CLASSPATH:-/tmp/mc-oracle/classpath.txt}")
if [ ! -f "$work/$class.class" ] || [ -n "$(find "$here" -name '*.java' -newer "$work/$class.class")" ]; then
    # A structure template cannot be extended as it is; only the compiler sees this copy.
    "$java" "$heap" -cp "$cp" "$here/Open.java" "$work-open" net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate
    "$java" "$heap" -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$work-open:$cp" -sourcepath "$here" -d "$work" "$here/$class.java"
fi
cd "$work"
exec "$java" "$heap" -XX:ActiveProcessorCount=4 -cp "$work:$cp" "$class" "$out" "$@"
