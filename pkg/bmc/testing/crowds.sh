#!/bin/bash
# crowds.sh mojang|ours OUT.json [PATTERN]: one run of crowds.mjs (BED=ordinary.mjs: of that) under the lock for Minecraft servers, without a network.
# awake.c keeps one processor busy at the lowest priority meanwhile: on a machine that is nearly idle the clock goes down between two ticks, and the
# same tick costs up to four times as much. A server with many threads of its own keeps it up by itself, so without this light loads can't be compared.
here=$(cd "$(dirname "$0")" && pwd); asked=$SECONDS; tool=~/.cache/bmc-ws/crowds-tool; mkdir -p "$tool"
[ "$tool/awake" -nt "$here/awake.c" ] || gcc -O2 -pthread -o "$tool/awake" "$here/awake.c" || exit 1
exec 9>> ~/.cache/bmc-ws/sidebyside.lock; flock 9; echo "waited $((SECONDS - asked)) s for the lock"
exec unshare -rmnpf --kill-child --mount-proc bash -c 'ip link set lo up; "$0" 1 & exec timeout ${T:-150} node "$@"' "$tool/awake" "$here/${BED:-crowds.mjs}" "$@"
