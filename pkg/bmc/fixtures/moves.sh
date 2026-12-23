#!/bin/bash
# Records what vanilla's own listener makes of moving players: moves.sh [CASES] [FIRST SEED]. NOBUILD=1 skips compiling; remove the folder when the shared files changed. Never starts a server.
# It needs the level of ../../mcentity/fixtures and the blocks of ../../mcphys/fixtures, which it compiles into its own folder.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/bmc
ws=$HOME/.cache/bmc-ws/bmc-moves
cls=$ws/classes
java=$here/../../../tools/java
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out" "$ws/src"
if [ ! -f "$ws/agent.jar" ]; then
cp "$here"/../../mcentity/fixtures/{Seeds,SeedAgent,Support,FakeLevel,RigLevel,Rig}.java "$ws/src"
sed 's/^package mcphysfixtures/package mcentityfixtures/' "$here/../../mcphys/fixtures/Palette.java" > "$ws/src/Palette.java"
# Our level and chunk source extend theirs, whose constructors are private.
sed -i 's/private FakeChunkSource()/protected FakeChunkSource()/' "$ws/src/FakeLevel.java"
sed -i 's/private Server() {/protected Server() {/' "$ws/src/RigLevel.java"
/usr/lib/jvm/java-25-openjdk-amd64/bin/javac -nowarn -proc:none -d "$cls" -cp "$cp" "$ws"/src/*.java 2>&1 | grep -v "^Note:" || true
(cd "$cls" && python3 -I -c "
import zipfile, glob
z = zipfile.ZipFile('$ws/agent.jar', 'w')
z.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\nPremain-Class: mcentityfixtures.SeedAgent\n')
for f in glob.glob('mcentityfixtures/SeedAgent*.class'): z.write(f)
z.close()")
fi
[ -n "${NOBUILD:-}" ] || /usr/lib/jvm/java-25-openjdk-amd64/bin/javac -nowarn -proc:none -d "$cls" -cp "$cls:$cp" "$here"/Moves.java 2>&1 | grep -v "^Note:" || true
cd "$ws"
exec "$java" -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xlog:disable --sun-misc-unsafe-memory-access=allow -Xmx1g -javaagent:"$ws/agent.jar" -cp "$cls:$cp" mcentityfixtures.Moves "$out" "$@" 2>&1 | grep -vE "INFO|WARN|schedule tick" | cut -c1-260 | head -"${LINES_MAX:-60}"
