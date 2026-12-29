#!/bin/bash
# all.sh TAG [WHO...]: every scene, in batches that each hold the lock for about a minute; BIN chooses our program
cd "$(dirname "$0")"; tag=$1; shift; out=${OUT:-~/.cache/bmc-ws/crowds-out}/$tag; mkdir -p $out
for b in '^(same|full|kinds)-1000-' '^(same|full|kinds)-10000-' '^same-100000-' '^(full|kinds)-100000-(heap|water)' '^kinds-100000-spread' '^(orb|stand)-1000-|^cart-1000|^cow-1000' '^(orb|stand)-10000-' '^(tnt|hover)-' '^sand|-(100|500)-hole'; do
  for w in "${@:-ours}"; do n=$(echo "$b" | tr -dc 'a-z0-9' | cut -c1-40); T=${T:-170} ./crowds.sh $w $out/$w-$n.json "$b" 2>&1; done
done
