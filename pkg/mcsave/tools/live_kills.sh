#!/bin/bash
# live_kills.mjs for both formats at once on the rented machine test-big, and then vanilla's own classes read the worlds here.
#   pkg/mcsave/tools/live_kills.sh PROGRAM [--rounds N] [--seed N] [--autosave]
# PROGRAM is a build of the server (tools/build with BMC_OUT). The worlds stay in ~/.cache/bmc-ws/mcsave-live/worlds.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd); bin=$1; shift
work=$HOME/.cache/bmc-ws/mcsave-live; mkdir -p "$work/worlds"; far=$work/run
read -r _ addr user key _ < <(grep '^test-big ' "$HOME/.cache/bmc-ws/hosts")
ssh="ssh -i $HOME/.ssh/id_ed25519 -o LogLevel=ERROR -o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=5 -o ServerAliveCountMax=6 -o IdentitiesOnly=yes -o ControlPath=none -o HostKeyAlias=$key"
stage=$work/stage; mkdir -p "$stage/pkg/bmc" "$stage/pkg/mcsave" "$stage/build" "$stage/reports"
rsync -a --delete "$root/tools/bot" "$stage/tools/"; rsync -a --delete "$root/pkg/bmc/testing" "$stage/pkg/bmc/"; rsync -a --delete "$root/pkg/mcsave/tools" "$stage/pkg/mcsave/"
rsync -a --delete --exclude /bmc "$root/build/" "$stage/build/"; cp "$bin" "$stage/build/bmc"; cp /tmp/mc-ref-26/generated/reports/registries.json "$stage/reports/"
$ssh -n "$user@$addr" "mkdir -p '$far'"
rsync -az --delete --exclude /worlds -e "$ssh" "$stage/" "$user@$addr:$far/"
rc=0
for f in vanilla compact; do
  $ssh -n "$user@$addr" "cd '$far' && BMC_SCRATCH='$far/worlds' BMC_REPORTS='$far/reports' timeout 1700 node pkg/mcsave/tools/live_kills.mjs $f $*" > "$work/$f.out" 2>&1 & pids="${pids:-} $!"
done
for p in $pids; do wait "$p" || rc=1; done
tail -n 3 "$work/vanilla.out" "$work/compact.out"
exit $rc
