# Vanilla's recorded commands on the running server

`pkg/mcexec` plays some 40,000 commands on a stand-in for a world and compares them with what vanilla 26.4.1 answered.
This plays the part of them that can be brought about on a real server: every command, by the console, over RCON and by
players, and compares what everybody is told, the chat, and the world afterwards.

    tools/bot/replay/run.sh [FOLDER] [options]     # on a rented machine; FOLDER holds bmc and its data files
      --only scores,gaps3   these groups or scenes
      --show 5              so many differences of each command
      --at-once 7           so many servers side by side
      --talk                what the setup says
      --slow                for a server built without optimisation: no watchdog
      --off                 leaves out every tenth command, whose answers are expected all the same: each scene has to notice, or the comparison is blind

Each scene has a server of its own, a flat world with nothing in it but what the recording had, the same functions, and
four players with the recorded levels. Time stands still, as in the recording, unless a command changes that.

At its end every scene asks for everything it can have changed: scores, teams, boss bars, storages, rules, the data of
all entities, the inventories, effects and attributes of the players, block entities; and tests the changed blocks.

Numbers that commands draw (`@r`, `sort=random`, `/random`, `/spreadplayers`) are in the recording. The harness writes them to a file
and starts the server with `BMC_DRAWS=FILE`, so that both choose the same (`pkg/bmc/draws.blood`). A server built before that has
its random choices, and all that follows them, not compared.

What is not the same thing by nature is brought together first, and nothing else is: ids drawn at random must mean the
same one throughout a scene, and the game time counts from another start. Attributes a mob has
only because something once looked at them, with no modifier, are left out on both sides: in the recording no mob ticked.
Lists in the order of a hash of addresses or random ids (scores, names) are sorted. Answers that differ only in what a mob gets by lot
when it comes (sight, hand, voice, doors) or in the push a fallen item got count as the same, and so do
those that differ in what goes on with living players (falling, recipes earned, effects running out, full turns). The run says how many those were.
So do small sideways pushes that mobs get from players beside them, the place of a thrown item within the few ticks it may have flown,
and the random iron weapon of a zombie. Of attributes only the order is not compared: vanilla's follows the addresses of objects.
The recorder keeps no log lines. Of the server's only one kind is compared, the warning "Failed to validate" about loot that does not fit its command:
by vanilla's source there is one when a command is refused for that, and none otherwise.
The setup differs from an ordinary server's in three things: `spawn_mobs` is off except in scenes about that rule, since the recording's
world was made without generation; the players' waypoint range starts at 0, as in the recording; and it rains where a player
mounts a zombie, or the sun would burn it.
The recording's world tells no block that its neighbour changed and lets no player tick. So leaf litter hangs in the air there, and
spectators don't turn with whom they watch: both are named as not compared.
A scene also counts as broken off when the server wrote a crash report or lost a player's connection.
A player who is hurt by the world itself is healed between two commands, and their health is not compared after that. `unlike.mjs` names every command that is not
compared, with its reason; the run prints how many there were.

## The recordings
They hold Mojang's texts and stay out of this repository, in `~/.cache/bmc-ref/fixtures/mcexec/live.json.gz`. Making them:

    cd pkg/mcexec/fixtures
    LIVE=1 SCENES=12 ONLY="scores teams data execute functions players blocks server chat show area gear items gaps" python3 gen_scenes.py SCENES 5
    LIVE=1 ./run.sh CommandOps LOGS SCENES/*.txt
    node tools/bot/replay/prepare.mjs SCENES LOGS blocks.json OUT.json.gz     # blocks.json: vanilla's report

Every single form of `data`, `clone`, `execute store`, `gamerule` and others has recordings of its own, `live-forms.json.gz`: made the same way with
`LIVE=1 python3 gen_forms.py SCENES`, and played with `REPLAY_SCENES=.../live-forms.json.gz tools/bot/replay/run.sh FOLDER`.

Not in them, since a server cannot be told to do it: other permission levels for the console, commands by command
blocks, blocks and rules set behind the game's back, the clock of `/schedule`, and game tests. `pkg/mcexec` compares those.
