#!/bin/bash
# crowds.sh mojang|ours OUT.json [PATTERN]: one run of crowds.mjs under the lock for Minecraft servers, without a network
here=$(cd "$(dirname "$0")" && pwd); asked=$SECONDS
exec 9>> ~/.cache/bmc-ws/sidebyside.lock; flock 9; echo "waited $((SECONDS - asked)) s for the lock"
exec unshare -rmnpf --kill-child --mount-proc bash -c 'ip link set lo up && exec timeout ${T:-150} node "$@"' x "$here/crowds.mjs" "$@"
