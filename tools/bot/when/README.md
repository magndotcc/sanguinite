# When things happen

Most tests join at once, do their work and stop. Here the *when* is drawn: how long a server stands empty (0 to 90 s, also past
`pause-when-empty-seconds`), who comes, leaves, is cut off or comes back in the middle of coming, teleports far away and between
dimensions, `/forceload`, `/save-all`, `/save-off`, `/reload`, a stop at any moment and a restart, ticks sprinted up to an autosave,
moments in which the whole server stands still; on one to eight busy processors, with drawn view distances, world types and settings.

    tools/bot/when/run.sh [FOLDER] [--seeds 1-100] [--at-once 24] [--repeat 3] [--minutes 30] [--no-shrink]
    tools/bot/when/run.sh [FOLDER] --plan FILE.json [--repeat 10]     # a plan again, or each of a list of them
    tools/bot/when/run.sh [FOLDER] --check                            # can every condition fail?

**Before a candidate is published** all three must say `nothing went wrong`; `known.json` has the plans that found faults before, and some made for a known danger
(`/locate` on the chunk threads while the server stops or whoever asked is gone):

    tools/bot/when/run.sh FOLDER --plan $PWD/tools/bot/when/known.json --repeat 8 --at-once 16
    tools/bot/when/run.sh FOLDER --seeds 1-120 --at-once 16 --minutes 30
    tools/bot/when/run.sh FOLDER --seeds 10001-10120 --at-once 16 --minutes 30

Give a `timeout` around it at least ten minutes more than `--minutes`, or the summary is lost. Take new seeds each time.
It runs on test-spot (`BMC_HOST=NAME` for another), never here. Several runs at once need `WHEN_SLOT=2` and so on.

Plans of seeds from 10000 on have more: `/locate` at any moment in every level, and most of them a data pack with a level of its own, `when:land`,
in which things are placed and looked for too, and with functions that must still run after a `/reload`.

`order.mjs FOLDER PORT EMPTY_DIR`, started by hand on the rented machine, asks one thing: do lines sent right after a long `/locate` run after it, at the console
and over RCON? Candidate 23 fails it, 24 passes. It deletes EMPTY_DIR first. What a player types is not covered.

## What must always hold
- Everybody who joins is in within 30 s and has the nine chunks around them; also after a teleport, a walk and a death.
- The rest of their view comes, never standing still for 30 s.
- Nobody loses the connection who didn't leave. Who left comes back to the same place.
- No line of level ERROR, no crash.
- Barrels, armor stands, items given to players and entries in a storage that the server confirmed are there later, exactly once: at
  drawn moments, and all of them after one more start at the end. What had no answer before a stop may be there or not, but not twice.
- An armor stand in a chunk that stays loaded is found every quarter of a second.
- Every command has its answer within 60 s, and `/locate` the same answer each time for the same place.
- The server ends by itself within 120 s, with exit code 0.

Time in which the tool itself holds the server still doesn't count. Who is cut off within 5 s of a walk isn't looked for at an exact place.

## A failure
The same seed gives the same plan. The first failure of each kind is played again (`--repeat` times), and then made smaller by itself: fewer starts,
fewer events, ordinary settings, shorter waits, as long as the same fault still comes in one of the repeats. `failed/` (in
`~/.cache/bmc-ws/when-out/SLOT/`) has plan, story, server log and crash reports of each, and `seed-N-small.json` is the smallest plan.
A plan written by hand may stop a start with `"how": "kill"` (kill -9, which is then no fault): the next start shows what the disk had. With `"goes_on": true` the
next start is played also after a fault, such as an ERROR line; without it the plan ends there, and nothing was looked for.
`--keep-worlds` adds the world as each stop left it. Put the plan of a repaired fault into `known.json`.

The machine's load isn't drawn, so a rare fault may need more repeats. Never tested here: a server killed in the middle
(`pkg/bmc/testing/killed*.mjs` do that), several worlds formats, and what players build with their hands.
