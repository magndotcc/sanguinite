#!/bin/bash
# Records hashmap.trace again with Java's own HashMap: no Mojang code.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mccoll; mkdir -p "$out"
"$here/../../../tools/java" -Xmx512m --add-opens java.base/java.util=ALL-UNNAMED "$here/HashMaps.java" "$out/hashmap.trace.new"
mv "$out/hashmap.trace.new" "$out/hashmap.trace"
