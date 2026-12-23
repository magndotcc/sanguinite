#!/bin/bash
# Makes the Slime files the tests read, each with the published writer of its version:
#   gen.sh ASP_REPO OUT
# ASP_REPO is a full clone of https://github.com/InfernalSuite/AdvancedSlimePaper, whose history
# starts with Slime World Manager. Versions 3 to 9 come from that project's importer run on worlds
# OldWorlds.java makes, versions 10 to 13 from the serializer given vanilla's chunks (../GenRegion.java).
# Versions 1 and 2 and version 9 of 1.18 have no writer that runs without a server.
set -eu
here=$(cd "$(dirname "$0")" && pwd); repo=$(cd "$1" && pwd); mkdir -p "$2"; out=$(cd "$2" && pwd)
fixtures=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcstore
java=$(ls -d /usr/lib/jvm/java-25*/bin | head -n1)
work=${SLIME_WORK:-$HOME/.cache/bmc-ws/mcstore-slime}; mkdir -p "$work/jars" "$work/own"
central=https://repo1.maven.org/maven2 paper=https://repo.papermc.io/repository/maven-public/io/papermc/paper/paper-api
get() { [ -s "$work/$1" ] || curl -sfL -m 120 -o "$work/$1" "$2"; }
api() { [ -s "$work/own/paper-$1.jar" ] || get "own/paper-$1.jar" "$paper/$1-R0.1-SNAPSHOT/paper-api-$(curl -sfL "$paper/$1-R0.1-SNAPSHOT/maven-metadata.xml" | sed -n 's/.*<value>\(.*\)<\/value>.*/\1/p' | tail -n1).jar"; }
for j in com/github/luben/zstd-jni/1.5.6-9/zstd-jni-1.5.6-9 net/kyori/adventure-api/4.17.0/adventure-api-4.17.0 \
  net/kyori/adventure-key/4.17.0/adventure-key-4.17.0 net/kyori/adventure-nbt/4.17.0/adventure-nbt-4.17.0 \
  net/kyori/examination-api/1.3.0/examination-api-1.3.0 net/kyori/examination-string/1.3.0/examination-string-1.3.0 \
  org/projectlombok/lombok/1.18.42/lombok-1.18.42 com/github/tomas-langer/chalk/1.0.2/chalk-1.0.2 org/fusesource/jansi/jansi/1.18/jansi-1.18 \
  org/jetbrains/annotations/26.0.1/annotations-26.0.1 org/jspecify/jspecify/1.0.0/jspecify-1.0.0 com/google/guava/guava/33.4.0-jre/guava-33.4.0-jre \
  org/slf4j/slf4j-api/2.0.16/slf4j-api-2.0.16 it/unimi/dsi/fastutil/8.5.15/fastutil-8.5.15; do get "jars/${j##*/}.jar" "$central/$j.jar"; done
get jars/flow-nbt-2.0.0.jar https://repo.glaremasters.me/repository/concuncan/com/flowpowered/flow-nbt/2.0.0/flow-nbt-2.0.0.jar
get own/flow-nbt-1.0.0.jar $central/com/flowpowered/flow-nbt/1.0.0/flow-nbt-1.0.0.jar
get own/adventure-nbt-4.25.0.jar $central/net/kyori/adventure-nbt/4.25.0/adventure-nbt-4.25.0.jar
api 1.21.4; api 1.20.1; api 1.21.11
base=$(ls "$work"/jars/*.jar | tr '\n' ':')$work/own/paper-1.21.4.jar
# Interfaces the serializers name but never use here.
stub() { mkdir -p "$work/stub-$1/$2"; echo "package ${2//\//.}; public $4 $3 {}" > "$work/stub-$1/$2/$3.java"; }
stub aswm com/infernalsuite/aswm/api SlimePlugin interface; stub aswm com/infernalsuite/aswm/api/world SlimeWorldInstance interface
stub asp com/infernalsuite/asp/api AdvancedSlimePaperAPI interface; stub asp com/infernalsuite/asp/api/world SlimeWorldInstance interface
stub aswm javax/annotation Nullable @interface; stub asp javax/annotation Nullable @interface; mkdir -p "$work/stub-old"
build() { # VERSION COMMIT STUBS OWN_JARS FOLDERS...: compiles what the writer needs
  v=$1 c=$2 s=$3 x=$4; shift 4
  [ ! -f "$work/v$v/done" ] || return 0
  rm -rf "$work/v$v"; mkdir -p "$work/v$v/src" "$work/v$v/cls"
  git -C "$repo" archive "$c" "$@" | tar -x -C "$work/v$v/src"
  if [ "$s" = old ]; then keep='importer/|api/utils|api/world/|api/exceptions|api/loaders|CraftSlimeChunk' drop=xxxx
  else keep='api/utils|api/world/|api/exceptions|api/loaders|slime/SlimeSerializer|ChunkPruner|skeleton/|v13/v13Add|pdc/|SlimeLogger|SlimeNMSBridge|SlimeDataConverter|serialization/SlimeWorldReader|ChunkPos|/util/|Util.java' drop='SlimeWorldInstance|api/events|SlimePlugin|AdvancedSlimePaperAPI'; fi
  find "$work/stub-$s" "$work/v$v/src" -name '*.java' | grep -E "$keep|/stub-" | grep -vE "/v$v/src/.*($drop)" > "$work/v$v/files"
  "$java/javac" -nowarn -proc:full -processorpath "$work/jars/lombok-1.18.42.jar" -cp "$x$base" -d "$work/v$v/cls" @"$work/v$v/files" 2> "$work/v$v/log" || { grep -A1 error: "$work/v$v/log" | head; exit 1; }
  touch "$work/v$v/done"
}
old="slimeworldmanager-importer slimeworldmanager-api slimeworldmanager-nms-common"
build 3 81ea4959 old "$work/own/flow-nbt-1.0.0.jar:" $old
build 4 4d85d0ba old "" $old; build 5 ee2bea90 old "" $old; build 6 ae674177 old "" $old
build 7 e5b3a00e old "" $old; build 8 c93a13cd old "" $old; build 8a b36df87e old "" $old; build 9 eb5b99e9 old "" $old
build 10 5c2ea3a9^ aswm "" api core; build 11 9277fc8b aswm "$work/own/paper-1.20.1.jar:" api core
build 12 9bb8e04b asp "" api core; build 13 0319139150 asp "$work/own/adventure-nbt-4.25.0.jar:$work/own/paper-1.21.11.jar:" api core
"$java/javac" -nowarn -cp "$base" -d "$work/worlds" "$here/OldWorlds.java"
"$java/java" -cp "$work/worlds:$base" OldWorlds "$out"
importer() { # VERSION OWN_JARS CLASS WORLDS...
  v=$1 x=$2 c=$3; shift 3
  for w in "$@"; do
    (cd "$out" && echo Y | "$java/java" -cp "$work/v$v/cls:$x$base" "com.grinderwolf.$c" "$out/$w" > "$work/v$v/$w.log" 2>&1 && mv "$w.slime" "v$v-$w.slime")
  done
}
importer 3 "$work/own/flow-nbt-1.0.0.jar:" smw.importer.SMWImporter w1343
importer 4 "" smw.importer.SMWImporter w1343 w1513
for v in 5 6 7; do importer $v "" swm.importer.SWMImporter w1343 w1513 w1976; done
# The first writers of version 8 put a length into old worlds that later ones leave out.
importer 8a "" swm.importer.SWMImporter w1343
for v in 8 9; do importer $v "" swm.importer.SWMImporter w1343 w1513 w1976 w2230; done
writer() { # VERSION OWN_JARS CLASS
  cp="$work/v$1/cls:$2$base"; "$java/javac" -nowarn -cp "$cp" -d "$work/v$1/own" "$here/$3.java" 2> /dev/null
  run() { "$java/java" --enable-native-access=ALL-UNNAMED -cp "$work/v$v/own:$cp" "$@" 2> "$work/v$v/run.log"; }
  v=$1; run "$3" "$fixtures/overworld_64.nbts" "$out/v$v-overworld.slime" normal 8
  run "$3" "$fixtures/nether_64.nbts" "$out/v$v-nether.slime" nether 6
  [ "$v" != 13 ] || run "$3" "$fixtures/overworld_64.nbts" "$out/v$v-all.slime" normal 8 all
}
writer 10 "" FlowWriter; writer 11 "$work/own/paper-1.20.1.jar:" FlowWriter; writer 12 "" AdventureWriter
writer 13 "$work/own/adventure-nbt-4.25.0.jar:$work/own/paper-1.21.11.jar:" AdventureWriter
rm -rf "$out"/w*/data "$out"/w*/level.dat
ls "$out" | wc -l
