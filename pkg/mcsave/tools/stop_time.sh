#!/bin/bash
# stop_time.mjs on the quiet machine, under the lock measurements share:
#   pkg/mcsave/tools/stop_time.sh PROGRAM[,PROGRAM...] "FORMAT PLAYERS [settled|fresh] [flat|normal]"...
# PROGRAM is a build with BMC_LTO=full. Several take turns, so that they can be compared.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd); bin=$1; shift; ws=$HOME/.cache/bmc-ws; work=$ws/mcsave-stop; stage=$work/stage
mkdir -p "$stage/pkg/bmc" "$stage/pkg/mcsave" "$stage/build" "$stage/tools"
rsync -a --delete "$root/tools/bot" "$stage/tools/"; rsync -a --delete "$root/pkg/bmc/testing" "$stage/pkg/bmc/"; rsync -a --delete "$root/pkg/mcsave/tools" "$stage/pkg/mcsave/"
rsync -a --delete --exclude '/bmc' --exclude '/bmc-*' "$root/build/" "$stage/build/"; n=0; for b in ${bin//,/ }; do cp "$b" "$stage/build/bmc-$n"; n=$((n + 1)); done
read -r _ addr user alias _ < <(grep '^test-1 ' "$ws/hosts")
ssh=(ssh -n -o BatchMode=yes -o LogLevel=ERROR -o ConnectTimeout=15 -o ServerAliveInterval=20 -o HostKeyAlias="$alias" -i "$HOME/.config/vm/id_ed25519" -o IdentitiesOnly=yes -o UserKnownHostsFile="$HOME/.config/vm/known_hosts")
far=/data/workspace/stoptime
exec 8> "$ws/bench.lock"; echo "waiting for the measuring lock" >&2; flock 8
"${ssh[@]}" "$user@$addr" "mkdir -p $far"
rsync -az --delete --exclude /servers -e "${ssh[*]/-n/}" "$stage/" "$user@$addr:$far/"
for one in "$@"; do for k in $(seq 0 $((n - 1))); do
  echo "program $k: $one"
  "${ssh[@]}" "$user@$addr" "cd $far && ulimit -n 65536 2>/dev/null; rm -rf servers; STOP_CHECK=${STOP_CHECK:-1} BMC_BIN=$far/build/bmc-$k BMC_SCRATCH=$far/servers timeout 900 node pkg/mcsave/tools/stop_time.mjs $one 2>&1 | tail -n 15" || true
done; done
"${ssh[@]}" "$user@$addr" "rm -rf $far/servers"
