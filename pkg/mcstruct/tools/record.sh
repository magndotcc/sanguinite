#!/bin/sh
# Records vanilla's answers about saved, nearest and surrounding structures: record.sh GOLDENS_DIR OUT_DIR [reloads|nearest|inside]
set -eu
. "$(dirname "$0")/java-env.sh"
mkdir -p "$2"
compile GenStruct RecordQueries
cd "$work"
exec "$java" -Xmx1g -cp "$work:$cp" RecordQueries "$1/structures.jsonl" "$2" ${3:-}
