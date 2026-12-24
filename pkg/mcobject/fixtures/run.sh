#!/bin/bash
# Records what vanilla's own vehicles and decorations do in made-up scenes: run.sh [GROUP ...] (default: all that scenes.py makes).
# Never starts a server. It builds on the classes of ../../mcentity/fixtures, which it compiles into its own folder.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcobject
ws=$HOME/.cache/bmc-ws/mcobject-rig; cls=$ws/classes
java=$here/../../../tools/java
cp=$(cat /tmp/mc-oracle/classpath.txt)
mkdir -p "$cls" "$out" "$ws/src" "$ws/scenes"
if [ ! -e "$cls/built" ] || [ -n "$(find "$here" "$here/../../mcentity/fixtures" -maxdepth 1 -name '*.java' -newer "$cls/built")" ]; then
rm -f "$ws"/src/*.java
cp "$here"/../../mcentity/fixtures/{Seeds,SeedAgent,Support,FakeLevel,RigLevel,Rig}.java "$ws/src"
sed -i 's/RigLevel l = FakeLevel.make(RigLevel.class);/RigLevel l = (RigLevel) FakeLevel.make(KIND);/; s/^    protected RigLevel() {}/    static Class<? extends RigLevel> KIND = RigLevel.class;\n    protected RigLevel() {}/' "$ws/src/RigLevel.java"
# The parts of a dragon draw nothing, so their random sources do not count.
sed -i 's/new LegacyRandomSource(who.equals("net.minecraft.world.entity.Entity")/new LegacyRandomSource(who.equals("net.minecraft.world.entity.Entity") \&\& !WALK.walk(s -> s.anyMatch(f -> f.getClassName().endsWith(".EnderDragonPart")))/' "$ws/src/Seeds.java"
"$java" -Xmx1g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -m jdk.compiler/com.sun.tools.javac.Main -nowarn -proc:none -d "$cls" -cp "$cp" "$ws"/src/*.java "$here"/*.java 2>&1 | grep -v "^Note:" || true
printf 'Premain-Class: mcentityfixtures.SeedAgent\n' > "$cls/m.txt"
"$java" -Xmx256m -m jdk.jartool/sun.tools.jar.Main cfm "$ws/agent.jar" "$cls/m.txt" -C "$cls" mcentityfixtures/SeedAgent.class
[ -e "$cls/mcentityfixtures/ObjRig.class" ] && touch "$cls/built"
fi
python3 "$here/scenes.py" "$ws/scenes" "$@"
files=(); if [ $# -gt 0 ]; then for g in "$@"; do files+=("$ws/scenes/$g.txt"); done; else files=("$ws"/scenes/*.txt); fi
cd "$ws"
one() { "$java" -Xmx700m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xlog:disable --sun-misc-unsafe-memory-access=allow -javaagent:"$ws/agent.jar" -cp "$cls:$cp" mcentityfixtures.ObjRig "$out" "$1" 2>&1 | grep -vE "INFO|WARN" | cut -c1-300 | head -"${LINES_MAX:-30}"; }
# tools/java lets four run at once.
for f in "${files[@]}"; do one "$f" & done
wait
