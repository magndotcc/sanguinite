#!/bin/bash
# Faults that depend on when something happens, looked for on a rented machine; nothing runs here. See README.md.
#   tools/bot/when/run.sh [FOLDER] [options of run.mjs: --seeds 1-100  --at-once 24  --repeat 3  --minutes 30  --no-shrink  --plan FILE]
# FOLDER has the server, `bmc`, beside its data files. BMC_HOST=NAME picks the machine, else it is test-spot. Failures come back to WHEN_OUT.
# WHEN_SLOT=2 gives a run ports and a folder of its own, beside another one.
set -u
here=$(cd "$(dirname "$0")" && pwd)
from=${BMC_WS:-$HOME/.cache/bmc-ws}/lead-out
case "${1:-}" in ""|--*) ;; *) from=$(cd "$1" && pwd) || exit 2; shift;; esac
[ -x "$from/bmc" ] && [ -f "$from/bmc.dat" ] || { echo "when: no bmc and bmc.dat in $from" >&2; exit 2; }
name=${BMC_HOST:-test-spot}; slot=${WHEN_SLOT:-1}
read -r _ addr user alias _ < <(awk -v h="$name" '$1 == h' "$HOME/.cache/bmc-ws/hosts") || true
[ -n "${addr:-}" ] && [ "$name" != bench-host ] || { echo "when: no machine $name" >&2; exit 3; }
to=$user@$addr
ssh="ssh -o LogLevel=ERROR -o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=10 -o ServerAliveCountMax=6 -o HostKeyAlias=$alias -o IdentitiesOnly=yes"
case "$alias" in vm-*) ssh="$ssh -i $HOME/.config/vm/id_ed25519 -o UserKnownHostsFile=$HOME/.config/vm/known_hosts";; *) ssh="$ssh -i $HOME/.ssh/id_ed25519";; esac
echo "(on $name)"
there=/home/$user/when-$slot; out=${WHEN_OUT:-$HOME/.cache/bmc-ws/when-out/$slot}; mkdir -p "$out"
exec 8> "$out/.lock"; flock -n 8 || { echo "when: slot $slot is taken, set WHEN_SLOT" >&2; exit 3; }
args=""; plan=""
while [ $# -gt 0 ]; do if [ "$1" = --plan ]; then plan=$2; args="$args --plan plan.json"; shift 2; else args="$args $(printf %q "$1")"; shift; fi; done
$ssh -n "$to" "mkdir -p $there/build $there/bot" &&
  rsync -az --delete --timeout=60 --exclude world --exclude logs -e "$ssh" "$from/" "$to:$there/build/" &&
  rsync -az --delete --timeout=60 -e "$ssh" "$here/../" "$to:$there/bot/" &&
  { [ -z "$plan" ] || rsync -az -e "$ssh" "$plan" "$to:$there/plan.json"; } || { echo "when: $name cannot be reached" >&2; exit 3; }
# Servers of a run whose connection was lost; under the lock nobody else's can be in this folder.
$ssh -n "$to" "pkill -9 -f '[n]ode .*when-$slot/' ; rm -rf $there/runs; for p in \$(pgrep -x bmc); do case \$(readlink /proc/\$p/exe) in $there/build/bmc*) kill -9 \$p;; esac; done; true"
$ssh -n "$to" "cd $there && nice -n 10 node $there/bot/when/run.mjs --bin $there/build/bmc --data $there/build/bmc.dat --dir $there/runs --port $((28300 + slot * 200))$args"
rc=$?
rsync -az --delete --timeout=60 -e "$ssh" "$to:$there/runs/failed/" "$out/failed/" 2>/dev/null
exit $rc
