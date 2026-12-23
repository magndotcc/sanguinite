#!/bin/sh
# Makes the package's own cases of old data with vanilla's answers, in ~/.cache/bmc-ref/fixtures/mcfix.
set -e
here=$(dirname "$0")
out=${1:-$HOME/.cache/bmc-ref/fixtures/mcfix}
mkdir -p "$out"
work=$(mktemp -d "$HOME/.cache/bmc-ws/mcfix-gen.XXXXXX")
node "$here/cases.mjs" > "$work/cases.jsonl"
"$here/../../../tools/java" -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" "$here/Answers.java" "$work/cases.jsonl" "$out/datafix_own.jsonl" > "$work/log.txt" 2>&1 || { tail -n 20 "$work/log.txt"; exit 1; }
wc -l "$out/datafix_own.jsonl"
"$here/../../../tools/java" -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" "$here/Gzip.java" "$out/gzip.jsonl" > "$work/log.txt" 2>&1 || { tail -n 20 "$work/log.txt"; exit 1; }
wc -l "$out/gzip.jsonl"
