#!/bin/bash
# Records mcanvil's fixtures into $BMC_FIXTURES/mcanvil: `run.sh` the LZ4 and pattern ones,
# `run.sh saved` the saved data types, `run.sh patterns` those
# with flags and Unicode sets; `run.sh tables` writes unicode_tables.blood. `run.sh FILE` instead has lz4-java read
# the streams in FILE, one a line: the data and the stream, both hex. Never starts a server.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}/mcanvil
mkdir -p "$out"
main=AnvilFixtures
if [ "${1:-}" = saved ]; then shift; main=SavedDataFixture; fi
if [ "${1:-}" = patterns ]; then shift; main=PatternFixtures; fi
if [ "${1:-}" = tables ]; then shift; main=UnicodeTables; out=$here/../unicode_tables.blood; fi
BMC_JAVA_TIMEOUT=300 exec "$here/../../../tools/java" -Xmx1g --enable-native-access=ALL-UNNAMED \
  --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/jdk.internal.util.regex=ALL-UNNAMED \
  --add-opens java.base/jdk.internal.icu.lang=ALL-UNNAMED \
  -cp "$(cat /tmp/mc-oracle/classpath.txt)" "$here/$main.java" "$out" "$@"
