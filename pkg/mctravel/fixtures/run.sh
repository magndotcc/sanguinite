#!/bin/bash
# Records what vanilla's own classes make of travelling: run.sh [GROUP ...]. NOBUILD=1 skips compiling. Never starts a server.
# It needs the classes of ../../mcentity/fixtures, which it compiles into its own folder.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mctravel
ws=$HOME/.cache/bmc-ws/mctravel-rig
cls=$ws/classes
java=$here/../../../tools/java
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out"
if [ -z "${NOBUILD:-}" ]; then
mkdir -p "$ws/src"
cp "$here"/../../mcentity/fixtures/{Seeds,Support,FakeLevel,RigLevel,Rig}.java "$ws/src"
# Our classes extend theirs, whose constructors are private.
sed -i 's/private FakeChunkSource()/protected FakeChunkSource()/' "$ws/src/FakeLevel.java"
"$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$cls" -cp "$cp" "$ws"/src/*.java "$here"/*.java 2>&1 | grep -v "^Note:" || true
(cd "$cls" && python3 -I -c "
import zipfile, glob
z = zipfile.ZipFile('$ws/agent.jar', 'w')
z.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\nPremain-Class: mcentityfixtures.TravelAgent\n')
for f in glob.glob('mcentityfixtures/TravelAgent*.class'): z.write(f)
z.close()")
fi
[ -n "${NORUN:-}" ] && exit 0
cd "$ws"
exec "$java" -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xlog:disable --sun-misc-unsafe-memory-access=allow -Xmx1g -javaagent:"$ws/agent.jar" -cp "$cls:$cp" mcentityfixtures.Travel "$out" "$@" 2>&1 | grep -vE "INFO|^WARNING" | cut -c1-260 | head -"${LINES_MAX:-60}"
