# Vanilla's recorded commands on the running server

`pkg/mcexec` plays some 40,000 commands on a stand-in for a world and compares them with what vanilla 26.4.1 answered.
This plays the part of them that can be brought about on a real server: every command, by the console, over RCON and by
players, and compares what everybody is told, the chat, and the world afterwards.

    tools/bot/replay/run.sh [FOLDER] [options]     # on a rented machine; FOLDER holds bmc and its data files
      --only scores,gaps3   these groups or scenes
      --show 5              so many differences of each command
      --at-once 7           so many servers side by side
      --talk                what the setup says
      --off                 leaves out every tenth command: each scene has to notice, or the comparison is blind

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
A player who is hurt by the world itself is healed between two commands, and their health is not compared after that. `unlike.mjs` names every command that is not
compared, with its reason; the run prints how many there were.

## The recordings
They hold Mojang's texts and stay out of this repository, in `~/.cache/bmc-ref/fixtures/mcexec/live.json.gz`. Making them:

    cd pkg/mcexec/fixtures
    LIVE=1 SCENES=12 ONLY="scores teams data execute functions players blocks server chat show area gear items gaps" python3 gen_scenes.py SCENES 5
    LIVE=1 ./run.sh CommandOps LOGS SCENES/*.txt
    node tools/bot/replay/prepare.mjs SCENES LOGS blocks.json OUT.json.gz     # blocks.json: vanilla's report

Not in them, since a server cannot be told to do it: other permission levels for the console, commands by command
blocks, blocks and rules set behind the game's back, the clock of `/schedule`, and game tests. `pkg/mcexec` compares those.
