#!/bin/bash
# tour.sh DIR [SCENE ...] : a session with a real client that judges itself, see scenes.py. Without SCENE the basic tour: join, walk,
# dig, place, craft, chest, chat, rain, drop, pickup, redstone, furnace, a second player (our bot), portal, Nether, End.
# More scenes: see the lists at the end of scenes.py (fights, commands, hands, beds, dimensions, portals, dialogs, the dragon, two clients); `all` for everything. BOT=folder of our bot (default ../bot), KEEP=1 leaves it running.
# DIR holds mc/ (fetch.py DIR/mc) and server/ (bmc and its data files). Everything runs on a hidden desktop and against 127.0.0.1 only.
exec python3 -I "$(dirname "$0")/scenes.py" "$@"
