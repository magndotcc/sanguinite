#!/bin/bash
# live_kills.mjs for both formats at once on the rented machine test-big, and then vanilla's own classes read the worlds here.
#   pkg/mcsave/tools/live_kills.sh PROGRAM [--rounds N] [--seed N] [--autosave] [--spoil]
# PROGRAM is a build of the server (tools/build with BMC_OUT). The worlds stay in ~/.cache/bmc-ws/mcsave-live/worlds.
set -eu
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd); bin=$1; shift
work=$HOME/.cache/bmc-ws/mcsave-live; mkdir -p "$work/worlds"; far=$work/run
read -r _ addr user key _ < <(grep '^test-big ' "$HOME/.cache/bmc-ws/hosts")
ssh="ssh -i $HOME/.ssh/id_ed25519 -o LogLevel=ERROR -o BatchMode=yes -o ConnectTimeout=15 -o ServerAliveInterval=5 -o ServerAliveCountMax=6 -o IdentitiesOnly=yes -o ControlPath=none -o HostKeyAlias=$key"
stage=$work/stage; mkdir -p "$stage/pkg/bmc" "$stage/pkg/mcsave" "$stage/build" "$stage/reports"
rsync -a --delete "$root/tools/bot" "$stage/tools/"; rsync -a --delete "$root/pkg/bmc/testing" "$stage/pkg/bmc/"; rsync -a --delete "$root/pkg/mcsave/tools" "$stage/pkg/mcsave/"
rsync -a --delete --exclude /bmc "$root/build/" "$stage/build/"; cp "$bin" "$stage/build/bmc"; cp /tmp/mc-ref-26/generated/reports/{registries,blocks}.json "$stage/reports/"
# An earlier run that was stopped here may still go on there, in the same folders.
$ssh -n "$user@$addr" "mkdir -p '$far'; pkill -f '[m]csave/tools/live_kills.mjs'; pkill -f '^$far/build/[b]mc'; sleep 1; true"
rsync -az --delete --exclude /worlds -e "$ssh" "$stage/" "$user@$addr:$far/"
rc=0
for f in vanilla compact; do
  $ssh -n "$user@$addr" "cd '$far' && BMC_SCRATCH='$far/worlds' BMC_REPORTS='$far/reports' timeout 1700 node pkg/mcsave/tools/live_kills.mjs $f $*" > "$work/$f.out" 2>&1 & pids="${pids:-} $!"
done
for p in $pids; do wait "$p" || rc=1; done
for f in vanilla compact; do tail -n 3 "$work/$f.out"; done
case " $* " in *" --spoil "*) exit $rc;; esac
# Vanilla's own classes read what the kills left; the compact world is converted first.
$ssh -n "$user@$addr" "cd '$far/worlds/live-compact' && rm -rf world2 && '$far/build/bmc' convert vanilla world2 > convert.out 2>&1 || { tail -n 5 convert.out; exit 1; }; tail -n 1 convert.out" || rc=1
rm -rf "$work/worlds"; mkdir -p "$work/worlds/vanilla" "$work/worlds/compact" "$work/classes"
rsync -az -e "$ssh" "$user@$addr:$far/worlds/live-vanilla/world/" "$work/worlds/vanilla/"; rsync -az -e "$ssh" "$user@$addr:$far/worlds/live-compact/world2/" "$work/worlds/compact/"
cp=/tmp/mc-oracle/probe-classes:$(cat /tmp/mc-oracle/classpath.txt)
"$root/tools/java" -Xmx1g -m jdk.compiler/com.sun.tools.javac.Main -nowarn -cp "$cp" -d "$work/classes" "$here/VanillaReads.java"
for f in vanilla compact; do
  "$root/tools/java" -Xmx1g -Dlog4j2.configurationFile=/tmp/calcite-ref/src/oracle/vanilla-adapter/log4j2.xml -cp "$work/classes:$cp" calcite.rig.vanilla.VanillaReads "$work/worlds/$f" "$work/result" live > "$work/log.$f" 2>&1 || rc=1
  grep -m 10 "BAD\|Exception" "$work/log.$f" || true; echo "$f world, read by vanilla: $(cat "$work/result")"
done
exit $rc
