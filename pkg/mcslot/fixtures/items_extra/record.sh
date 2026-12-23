#!/bin/bash
# Records vanilla's answers to gen.py's cases beside the other goldens: items_extra.jsonl, and
# items_pack.jsonl with items_pack_names.jsonl for those read with a data pack, and
# items_text.jsonl for gen_text.py. They come from
# Mojang's code: keep them out of the repository. It never starts a Minecraft server.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${BMC_GOLDENS:-$HOME/.cache/bmc-ref/goldens}
work=${BMC_SCRATCH:-$HOME/.cache/bmc-ws}/items-extra
java=${JAVA25:-$here/../../../../tools/java}
cp=$(cat "${MC_ORACLE:-/tmp/mc-oracle}/classpath.txt")
mkdir -p "$work"; cd "$work"
python3 -B "$here/gen.py" "$work" "${MC_REPORTS:-/tmp/mc-ref-26/generated}/data/minecraft"
run() { "$java" -Xmx1000m -Xss64m -XX:+UnlockExperimentalVMOptions -XX:hashCode="$hash" -Dfile.encoding=UTF-8 -cp "$cp" "$here/RecordItems.java" "$@" > "$2.log" 2>&1 || { tail -20 "$2.log"; return 1; }; }
# Twice, with Java's own identity hashes and with others: an answer that depends on them is none.
# One after the other: each takes a gigabyte. `record.sh text` records only that set; without a name it does all three.
for set in ${1:-text extra pack}; do
    more() { [ "$set" != pack ] || echo pack "names.$1.jsonl"; }
    hash=5; run "$set.json" "$set.5.jsonl" $(more 5)
    hash=3; run "$set.json" "$set.3.jsonl" $(more 3)
    files=$set
    if [ "$set" = pack ]; then
        files="pack names"
        for hash in 5 3; do LC_ALL=C sort -o "names.$hash.jsonl" "names.$hash.jsonl"; done
    fi
    for f in $files; do cmp "$f.5.jsonl" "$f.3.jsonl"; done
    cat "$set.5.jsonl.count"
    mv "$set.5.jsonl" "$out/items_$set.jsonl"
    if [ "$set" = pack ]; then mv names.5.jsonl "$out/items_pack_names.jsonl"; fi
done
