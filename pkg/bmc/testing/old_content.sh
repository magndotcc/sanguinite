#!/bin/bash
# Worlds of old versions full of everything a player can own, opened by our server and compared with what vanilla's own fixers make of them.
#   old_content.sh make DIR WORLD...       writes DIR/worlds/WORLD: vNNNN is 1.12.2's content in the form of data version NNNN, nNNNN that of 1.20.1 or 1.21.4,
#                                          lNNNN a village and running redstone (`live` opens those)
#   old_content.sh play DIR WORLD...       opens each on the server in build/ (build/bmc and its data), once with --forceUpgrade alone and once with a player in it, twice
#   old_content.sh compare DIR WORLD...    writes DIR/forced/WORLD.txt and DIR/played/WORLD.txt: one line per kind of difference, with an example
#   old_content.sh time DIR WORLD          how long vanilla's fixers take for one of its chunks
# Needs vanilla's classes (/tmp/mc-oracle) for make and compare; play needs none and may run on another machine.
set -e
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd); what=$1; dir=$(realpath -m "$2"); shift 2
if [ "$what" = play ]; then exec node "$here/old_content.mjs" "$dir/worlds" "$dir" "$@"; fi
if [ "$what" = live ]; then exec node "$here/old_life.mjs" "$dir/worlds" "$@"; fi
cp=$(cat /tmp/mc-oracle/classpath.txt); classes=$dir/classes; mkdir -p "$classes"
if [ "$here/OldContent.java" -nt "$classes/OldContent.class" ] || [ "$here/OldContentNewer.java" -nt "$classes/OldContent.class" ] || [ "$here/OldLife.java" -nt "$classes/OldContent.class" ]; then
  "$root/tools/java" -Xmx1g -cp "$cp" "$root/pkg/mctile/tools/Open.java" "$dir/open" net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate
  "$root/tools/java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$dir/open:$cp" -sourcepath "$root/pkg/mctile/tools:$root/pkg/mcsave/tools:$here" -d "$classes" "$here/OldContent.java" 2>&1 | grep -A3 "error" || true
fi

java() { (cd "$dir" && "$root/tools/java" -Xmx1500m -cp "$classes:$cp" OldContent "$@"); }
case $what in
  make) java make "$dir/worlds" "$@" ;;
  compare) for k in forced played; do java compare "$dir/worlds" "$dir/$k" "$@"; done; tail -qn 1 $(for w in "$@"; do echo "$dir/forced/$w.txt" "$dir/played/$w.txt"; done) ;;
  time) java time "$dir/worlds/$1" ;;
  *) sed -n 2,7p "$0"; exit 2 ;;
esac
