#!/bin/bash
# Has some of mcsave's tests write worlds, and vanilla's own classes read them: chunks that came from vanilla must
# be vanilla's again, and every chunk the same after vanilla parsed and wrote it. No server is started.
#   pkg/mcsave/tools/vanilla_reads.sh
# Needs /tmp/mc-oracle and /tmp/calcite-ref.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$here/../../..; java=$root/tools/java
work=$HOME/.cache/bmc-ws/mcsave-reads; mkdir -p "$work/classes"
export MCSAVE_KEEP=$work/worlds-$$ BMC_HOST=local BMC_WS=$work/ws BMC_TIMEOUT=600; mkdir -p "$MCSAVE_KEEP"
trap 'rm -rf "$MCSAVE_KEEP"' EXIT
"$root/tools/pkgtest" mcsave test --timeout=500 -k "same: overworld 2, vanilla" -k "same: nether 2, vanilla" -k "same: end 2, vanilla" \
  -k "stop: overworld, vanilla" -k "stop: nether, vanilla" -k "everything else that is saved" | tail -3
cp=/tmp/mc-oracle/probe-classes:$(cat /tmp/mc-oracle/classpath.txt)
"$java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$cp" -d "$work/classes" "$here/VanillaReads.java"
ok=0; "$java" -Xmx1g -Dlog4j2.configurationFile=/tmp/calcite-ref/src/oracle/vanilla-adapter/log4j2.xml \
  -cp "$work/classes:$cp" calcite.rig.vanilla.VanillaReads "$MCSAVE_KEEP" "$work/result" > "$work/log" 2>&1 || ok=$?
grep -m 20 "BAD\|Exception" "$work/log" || true; cat "$work/result"; exit $ok
