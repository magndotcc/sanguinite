#!/bin/bash
# Keeps the saved mobs with brains of mcspawn's recording (pkg/mcspawn/fixtures/SavedRig.java) as this package's
# own fixture, so that a new recording there does not change what is tested here until this runs again.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
base=${BMC_FIXTURES:-$HOME/.cache/bmc-ref/fixtures}
ids=""
for k in allay armadillo axolotl breeze camel camel_husk copper_golem creaking frog goat happy_ghast hoglin nautilus piglin piglin_brute sniffer tadpole villager warden zoglin zombie_nautilus; do
  n=$(sed -n "s/^pub const TYPE_${k^^}: u16 = \([0-9]*\).*/\1/p" "$here/../../mcentity/generated_types.blood"); [ -n "$n" ]; ids="$ids $n"
done
awk -v ids="$ids" 'BEGIN{split(ids,a," ");for(k in a)w[a[k]]=1} $1=="S" && ($2 in w) && $6!="threw" && $6!="nobody"' "$base/mcspawn/saved.txt" > "$base/mcbrain/saved.txt.part"
mv "$base/mcbrain/saved.txt.part" "$base/mcbrain/saved.txt"
wc -lc "$base/mcbrain/saved.txt"
