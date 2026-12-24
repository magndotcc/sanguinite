#!/bin/sh
# Records chunks with structures and no features: record-bare.sh cases|mobs GOLDENS_DIR OUT_DIR, or pack testpack OUT_DIR
# Calcite's `features` probe places them ($PROBE_SOURCE), with its generator's features taken away;
# its other classes are compiled in $PROBE_CLASSES. With OLD=1 the world is at hard difficulty and 2,000,000
# ticks old, which gives mobs better gear. With KEEP=1 jigsaw blocks stay: `pack` for ../kept-pack, `mobs` for ../kept.
set -eu
. "$(dirname "$0")/java-env.sh"
source=${PROBE_SOURCE:-/tmp/calcite-ref/src/oracle/vanilla-adapter/src/calcite/rig/vanilla/FeaturesProbe.java}
rm -rf "$work/pack"; mkdir -p "$work/pack"
cp="${PROBE_CLASSES:-/tmp/mc-oracle/probe-classes}:$cp"
mkdir -p "$work/probe" "$3"
awk '{ print } /LevelHeightAccessor heights = LevelHeightAccessor.create\(minY, height\);/ && !done {
    print "Field per = ChunkGenerator.class.getDeclaredField(\"featuresPerStep\"); per.setAccessible(true);"
    print "per.set(generator, (java.util.function.Supplier<List<Object>>) List::of);"
    done = 1 }' "$source" > "$work/probe/FeaturesProbe.java"
[ -z "${OLD:-}" ] || sed -i 's/return Difficulty.NORMAL;/return Difficulty.HARD;/; /long getOverworldClockTime()/,/}/s/return 0L;/return 2000000L;/' "$work/probe/FeaturesProbe.java"
"$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$cp" -d "$work" "$work/probe/FeaturesProbe.java"
compile GenStruct RecordQueries RecordBare RecordPack
# KEEP=1: with the jigsaw block's "keep jigsaws". `PoolElementStructurePiece.postProcess`, which passes false on, passes true.
keep=
if [ -n "${KEEP:-}" ]; then keep=$work/keep.jar; "$java" -Xmx500m -cp "$cp" "$here/KeepJigsaws.java" "$keep"; fi
from=$(realpath "$2"); to=$(realpath "$3")
cd "$work"
exec "$java" -Xmx1500m -Xss64m -cp "$keep:$work:$work/pack:$cp" RecordBare "$1" "$from" "$to" "$work/pack"
