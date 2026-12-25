#!/bin/bash
# joins.sh DIR [N [DELAY [VIEW]]] : N times a new world, and DELAY seconds after the start its first player, our bot. Whoever is not in the
# game within 15 s has failed. DIR as for tour.sh, with `server` in it; PORT and SESSION as for rc.py. Run several at once: load belongs to it.
# The delay matters: 24 Dec 2026 a server that had stood some seconds without a player threw away chunks which the first one needed.
here=$(cd "$(dirname "$0")" && pwd); d=$(cd "$1" && pwd); n=${2:-4}; delay=${3:-6}; export VIEW=${4:-8}
rc() { python3 -I "$here/rc.py" "$d" "$@"; }
bot=${BOT_DIR:-$here/../bot}; [ -d "$bot" ] || bot=$here/../../bot
bad=0
for _ in $(seq "$n"); do
  rc stop server > /dev/null 2>&1; rc fresh; rc server > /dev/null || { echo "FAILED  the server starts"; bad=$((bad + 1)); continue; }
  sleep "$delay"
  node "$here/second.mjs" "$bot" "${PORT:-25871}" < <(sleep 20) > "$d/run/first.log" 2>&1 & p=$!
  for _ in $(seq 30); do grep -q "joined the game\|\[ERROR\]" "$d/run/server.log" && break; sleep 0.5; done
  if ! grep -q "joined the game" "$d/run/server.log"; then
    bad=$((bad + 1)); echo "FAILED  the first player of a new world gets in   ($(grep -m1 ERROR "$d/run/server.log" | cut -c1-120))"
  fi
  kill $p 2> /dev/null; wait $p 2> /dev/null
done
rc stop server > /dev/null 2>&1
echo "$((n - bad)) of $n ok, $bad failed, 0 missing"
