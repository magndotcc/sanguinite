#!/bin/bash
# Plays vanilla's recorded commands on the running server, on a rented machine; nothing runs here. See README.md.
#   tools/bot/replay/run.sh [FOLDER] [options of replay.mjs: --only scores,gaps3  --off  --show N  --at-once N]
# FOLDER has the server, `bmc`, beside its data files; without one it is the lead's newest build. BMC_HOST=NAME picks the machine.
set -u
here=$(cd "$(dirname "$0")" && pwd)
from=${BMC_WS:-$HOME/.cache/bmc-ws}/lead-out
case "${1:-}" in ""|--*) ;; *) from=$(cd "$1" && pwd) || exit 2; shift;; esac
scenes=${REPLAY_SCENES:-$HOME/.cache/bmc-ref/fixtures/mcexec/live.json.gz}
[ -x "$from/bmc" ] && [ -f "$from/bmc.dat" ] || { echo "replay: no bmc and bmc.dat in $from" >&2; exit 2; }
[ -s "$scenes" ] || { echo "replay: no recordings in $scenes: see README.md" >&2; exit 2; }
reach() { # NAME: how to get there, in $ssh and $to
  read -r _ addr user alias _ < <(awk -v h="$1" '$1 == h' "$HOME/.cache/bmc-ws/hosts") || true
  [ -n "${addr:-}" ] || return 1
  to=$user@$addr
  ssh="ssh -o LogLevel=ERROR -o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=10 -o ServerAliveCountMax=6 -o HostKeyAlias=$alias -o IdentitiesOnly=yes"
  case "$alias" in vm-*) ssh="$ssh -i $HOME/.config/vm/id_ed25519 -o UserKnownHostsFile=$HOME/.config/vm/known_hosts";; *) ssh="$ssh -i $HOME/.ssh/id_ed25519";; esac
}
name=${BMC_HOST:-}
if [ -z "$name" ]; then
  need=$(grep -aoE 'GLIBC_2\.[0-9]+' "$from/bmc" | sort -t. -k2 -n | tail -1); need=${need#GLIBC_2.}
  name=$(for h in $(awk '$5 == "vm" && $6 == "" { print $1 }' "$HOME/.cache/bmc-ws/hosts"); do
    ( reach "$h" && timeout 25 $ssh -n "$to" 'command -v node >/dev/null && echo $(getconf GNU_LIBC_VERSION | cut -d. -f2) $(cut -d" " -f1 /proc/loadavg) $(nproc)' 2>/dev/null | awk -v h="$h" -v n="${need:-0}" '$1 >= n { printf "%.3f %s\n", $2 / $3, h }' ) &
  done | sort -n | awk 'NR == 1 { print $2 }')
fi
[ -n "$name" ] && [ "$name" != bench-host ] && reach "$name" || { echo "replay: no machine can run this program now" >&2; exit 3; }
echo "(on $name)"
there=$HOME/replay; out=$HOME/.cache/bmc-ws/replay-out; mkdir -p "$out"
# One run at a time on a machine: they share the ports 28100 to 28299.
exec 8> "$out/.lock-$name"; flock -w 1800 8 || { echo "replay: another run does not end" >&2; exit 3; }
$ssh -n "$to" "mkdir -p $there/build $there/bot" &&
  rsync -az --delete --timeout=60 --exclude world --exclude logs -e "$ssh" "$from/" "$to:$there/build/" &&
  rsync -az --delete --timeout=60 -e "$ssh" "$here/../" "$to:$there/bot/" && rsync -az --timeout=60 -e "$ssh" "$scenes" "$to:$there/live.json.gz" || { echo "replay: $name cannot be reached" >&2; exit 3; }
# Servers of a run whose connection was lost still hold the ports; under the lock nobody else's run can be in this folder.
$ssh -n "$to" "pkill -9 -f '^node bot/replay/replay.mjs'; rm -rf $there/runs; b=\$(realpath $there/build)/bmc; for p in \$(pgrep -x bmc); do case \$(readlink /proc/\$p/exe) in \$b|\$b\ *) kill -9 \$p && echo \"(stopped a server left over: \$p)\";; esac; done; true"
args=""; for a in "$@"; do args="$args $(printf %q "$a")"; done
timeout "${REPLAY_TIMEOUT:-3000}" $ssh -n "$to" "cd $there && timeout $((${REPLAY_TIMEOUT:-3000} - 60)) nice -n 10 node bot/replay/replay.mjs --bin build/bmc --data build/bmc.dat --scenes live.json.gz --dir $there/runs/$$ --json last.json$args; rc=\$?; rm -rf $there/runs/$$; exit \$rc"
rc=$?
rsync -az -e "$ssh" "$to:$there/last.json" "${REPLAY_JSON:-$out/last.json}" 2>/dev/null
exit $rc
