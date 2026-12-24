#!/bin/bash
# live_old.mjs for both formats at once on the rented machine test-big, with worlds that a test of mcsave writes there.
#   pkg/mcsave/tools/live_old.sh PROGRAM
# PROGRAM is a build of the server (tools/build with BMC_OUT). The worlds stay there in ~/.cache/bmc-ws/mcsave-old.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd); bin=$1
work=$HOME/.cache/bmc-ws/mcsave-old; stage=$work/stage; far=$work/run; mkdir -p "$stage/pkg/bmc" "$stage/pkg/mcsave" "$stage/build" "$stage/reports"
read -r _ addr user key _ < <(grep '^test-big ' "$HOME/.cache/bmc-ws/hosts")
ssh="ssh -i $HOME/.ssh/id_ed25519 -o LogLevel=ERROR -o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=5 -o ServerAliveCountMax=6 -o IdentitiesOnly=yes -o ControlPath=none -o HostKeyAlias=$key"
$ssh -n "$user@$addr" "mkdir -p '$far'; pkill -f '[m]csave/tools/live_old.mjs'; rm -rf '$work/worlds'; mkdir -p '$work/worlds'"
said=$(MCSAVE_KEEP=$work/worlds BMC_HOST=test-big BMC_WS=$work/ws BMC_TIMEOUT=600 BMC_LIVE="${BMC_LIVE-}" "$root/tools/pkgtest" mcsave test -k "old worlds for the running server" 2>&1) || { echo "$said"; exit 1; }
echo "$said" | tail -n 1
# pkgtest may have taken another machine: the worlds are fetched from there.
made=$(echo "$said" | sed -n 's/^(on \(.*\))$/\1/p' | tail -n 1)
if [ -n "$made" ] && [ "$made" != test-big ]; then
  read -r _ addr2 user2 key2 _ < <(grep "^$made " "$HOME/.cache/bmc-ws/hosts")
  rm -rf "$work/worlds"; mkdir -p "$work/worlds"
  rsync -az -e "${ssh/HostKeyAlias=$key/HostKeyAlias=$key2}" "$user2@$addr2:$work/worlds/" "$work/worlds/"
  rsync -az --delete -e "$ssh" "$work/worlds/" "$user@$addr:$work/worlds/"
fi
rsync -a --delete "$root/tools/bot" "$stage/tools/"; rsync -a --delete "$root/pkg/bmc/testing" "$stage/pkg/bmc/"; rsync -a --delete "$root/pkg/mcsave/tools" "$stage/pkg/mcsave/"
rsync -a --delete --exclude /bmc "$root/build/" "$stage/build/"; cp "$bin" "$stage/build/bmc"; cp /tmp/mc-ref-26/generated/reports/blocks.json "$stage/reports/"
rsync -az --delete --exclude /servers -e "$ssh" "$stage/" "$user@$addr:$far/"
rc=0
for f in vanilla compact; do
  $ssh -n "$user@$addr" "cd '$far' && BMC_SCRATCH='$far/servers' BMC_REPORTS='$far/reports' timeout 1200 node pkg/mcsave/tools/live_old.mjs '$work/worlds' $f" > "$work/$f.out" 2>&1 & pids="${pids:-} $!"
done
for p in $pids; do wait "$p" || rc=1; done
for f in vanilla compact; do echo "== $f"; cut -c1-400 "$work/$f.out"; done
exit $rc
