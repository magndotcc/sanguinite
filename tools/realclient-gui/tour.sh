#!/bin/bash
# tour.sh DIR [BOT_DIR] : a basic tour with a real client: join, stand, walk, dig, place, craft table, chest, pickup, redstone,
# furnace, a second player (our bot, tools/bot), portal, Nether, End.
# DIR holds mc/ (fetch.py DIR/mc) and server/ (bmc and its data files). Pictures land in DIR/shots, logs in DIR/run.
# Everything runs on a hidden desktop and against 127.0.0.1 only. Takes about two minutes.
set -eu
D=$1; BOT=${2:-$(dirname "$0")/../bot}; H=$(cd "$(dirname "$0")" && pwd); N=BmcTester
rc() { python3 -I "$H/rc.py" "$D" "$@"; }
free=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
[ "$free" -gt 3000 ] || { echo "only $free MB of memory free, the client needs about 3000" >&2; exit 1; }
[ -n "${KEEP:-}" ] || trap 'rc stop' EXIT  # KEEP=1 leaves server and client running
rc server; rc client
for _ in $(seq 60); do grep -q "$N joined the game" "$D/run/server.log" && break; sleep 1; done
grep -q "$N joined the game" "$D/run/server.log" || { rc status; echo "FAILED: did not join" >&2; exit 1; }
sleep 4
rc play "con time set day; tap f3; wait 1; shot 01-spawn; look 90 0; down w; wait 2; up w; wait 0.5; shot 02-walked;
 con gamemode spectator $N; con tp $N 8.5 151 12.5 180 45; wait 6; con fill 0 150 0 20 150 20 grass_block; con gamemode survival $N; con tp $N 8.5 151 12.5 180 45; con give $N diamond_shovel; con give $N oak_planks 64; con give $N flint_and_steel; wait 3;
 con execute if block 8 150 10 grass_block run say CHECK platform;
 hold left; wait 1.5; release left; wait 0.4; con execute if block 8 150 10 air run say CHECK dug; shot 03-dug;
 con setblock 8 151 10 crafting_table; con setblock 11 151 10 chest; con tp $N 8.5 151 12.5 180 30; wait 0.7; click right; wait 0.8; shot 04-crafting; tap esc;
 con tp $N 11.5 151 12.5 180 30; wait 0.7; click right; wait 0.8; shot 05-chest; tap esc; wait 0.3;
 cmd /gamemode creative; con execute if entity @a[gamemode=creative] run say CHECK chat command; con weather rain; wait 4; shot 06-rain; con weather clear"
# If "items command" fails, `execute if items` is not there yet: then dropped, pickup and smelted say nothing, see the pictures.
# Pickup: a dropped apple comes back when walked over. The server's own count decides, the picture shows the client's.
rc play "con gamemode survival $N; con tp $N 3.5 151 18.5 180 0; con execute if items entity $N hotbar.0 diamond_shovel run say CHECK items command; con give $N apple 3; wait 0.6; tap 4; wait 0.2; tap q; wait 0.5; con execute if items entity $N hotbar.3 apple[count=2] run say CHECK dropped;
 wait 2.5; down w; wait 1.4; up w; wait 0.8; con execute if items entity $N hotbar.3 apple[count=3] run say CHECK pickup; shot 10-pickup;
 con setblock 2 151 3 lever[face=floor]; con setblock 2 151 2 redstone_wire; con setblock 2 151 1 redstone_lamp; con tp $N 2.5 151 5.2 180 35; wait 0.8; click right; wait 0.8;
 con execute if block 2 151 1 redstone_lamp[lit=true] run say CHECK redstone on; shot 11-redstone; click right; wait 0.8; con execute if block 2 151 1 redstone_lamp[lit=false] run say CHECK redstone off;
 con setblock 5 151 3 furnace; con tp $N 5.5 151 5.5 180 30; con give $N raw_iron 1; con give $N coal 1; wait 0.7; click right; wait 0.8; down shift; at 639 493; click; wait 0.2; at 675 493; click; up shift; wait 0.5;
 con execute if block 5 151 3 furnace[lit=true] run say CHECK furnace burns; wait 10.5; shot 12-furnace; con execute if items block 5 151 3 container.2 iron_ingot run say CHECK furnace smelted; tap esc"
timeout 30 node "$H/second.mjs" "$BOT" "${PORT:-25871}" 12 15.5 151 12.5 > "$D/run/second.log" 2>&1 & second=$!
rc play "con tp $N 15.5 151 19.5 180 10; wait 4; con tp Second 18.5 151 12.5; wait 4; shot 13-second-player; con execute if entity @a[name=Second,x=15,y=151,z=12,distance=..5] run say CHECK second player"
wait $second || true
rc play "con gamemode creative $N"
rc play "con fill 14 151 4 17 155 4 obsidian; con fill 15 152 4 16 154 4 air; con tp $N 15.5 151 6.5 180 17.2; tap 3; wait 1.2; click right; wait 0.8;
 con execute if block 15 152 4 nether_portal run say CHECK portal lit; shot 07-portal; con tp $N 15.5 152 4.5; wait 12;
 con execute as $N at @s if dimension minecraft:the_nether run say CHECK nether; shot 08-nether;
 con execute in minecraft:the_end run tp $N 100 50 0 90 0; wait 6; con execute as $N at @s if dimension minecraft:the_end run say CHECK end; shot 09-end"
bad=0
for c in platform dug "chat command" "items command" dropped pickup "redstone on" "redstone off" "furnace burns" "furnace smelted" "second player" "portal lit" nether end; do
  grep -q "CHECK $c" "$D/run/server.log" && echo "ok      $c" || { echo "FAILED  $c"; bad=1; }
done
grep -n "$N.*lost connection" "$D/run/server.log" && bad=1
grep -nE "/(ERROR|FATAL)\]" "$D/game-$N/logs/latest.log" | grep -v "user properties\|narrator\|Realms\|SoundSystem" && bad=1
exit $bad
