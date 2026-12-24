# Where bmc differs from vanilla on purpose, and its known limits

Kept by hand. (`GAPS.md` is written anew by a script, which dropped these sections on 24 Dec, 15:12 UTC.)

## Known limits after a fault

- **A chunk whose making throws** (a fault in a data pack, in us, or a saved chunk that cannot be read). Vanilla stops with an error; bmc goes on without it and logs the cause once. The chunks up to 2 away (4 away from one that cannot be read) are missing then, and are neither handed out nor saved, so they are made again after the next start. Those further off are made and saved. If they had put something into a missing one (half a tree at the border, say), that is not put there a second time when it is made at last; and a missing one that is made again puts its own features once more into neighbours that are not finished. So a seam can stay. No cheap cure is known.

## Deliberate differences from vanilla

Only on numbers that no normal game reaches: an operator, a data pack or a damaged world has to set them. In all but the last vanilla itself would hang or stall, and staying alive wins; in the last its clock wraps around.

- **Explosions next to a giant `interaction`** (`explosion_exposure` in `mcphys/raycast.blood`). Vanilla sends a line from points all over an entity's box, and an `interaction` may be of any size, so it counts for minutes or for ever. When the lines of one box would pass more than 536,870,912 blocks together, only the part of the box within 16 blocks of the centre counts. The greatest living thing, a ghast of 16 times its size, needs less than that and stays exact.
- **Lines of great length** (`clip_block` in the same file). A line ends after 1,048,576 blocks and then hits nothing. Vanilla walks all of it: a fireball with a damaged `acceleration_power` flies billions of blocks in a tick.
- **Experience at level 477218606** (`mcentity/xp.blood`). The points needed for the next level wrap to 0 there, and vanilla never leaves its loop; bmc divides by 1.
- **Huge rotations of thrown things and fireballs** (`lerp_part` in `mcentity/thrown.blood`). Vanilla turns the old rotation by 360 degrees until it is near the new one, which never ends once 360 is lost in a number so great. Beyond 100,000 degrees bmc takes the remainder at once, and 0 for infinity.
- **The age of a world** (`bmc/saving.blood`). A saved game time is held within ±2^62 when it is loaded, so that sums with it cannot overflow.

On the disk:

- **A `server.properties` that is there but cannot be read** (`mcconf/server_properties.blood`). bmc does not start, and names the file and the reason. Vanilla logs the error and starts with the defaults, so without the whitelist and with any port or password changed: a hole. A missing file is made with the defaults, as in vanilla.
- **Player lists with mistakes** (`bmc/player_lists.blood`). As in vanilla the server starts with what it can read of `ops.json` and `whitelist.json`, and writes `ops.json` anew. Vanilla loses the rest of the file that way. bmc first copies it to `ops.json.broken` (then `.broken2` and so on; the same mistake twice gives one copy), also for the other lists and when only single entries were left out, and the log names the wrong entry and the copy. A list of bans that cannot be read stops the start, so that nobody banned gets in; vanilla does so only for some mistakes.
- **A code of conduct too long for its packet** (`bmc/config_extras.blood`). bmc does not start and names the file. Vanilla starts, and then no player gets in.
- **How deep the files of a world may nest** (`FILE_MAX_DEPTH` in `mcnbt/tag.blood`). Chunks, entities, players and saved data are written and read down to 1100 levels. Vanilla writes any depth and reads 512, so one item with a name nested in hover texts, which a creative client can send, costs it the whole chunk and the whole player at the next start. The network stays at 512, and so does `level.dat`. What is deeper than 1100 is left out when saving, only the inside of that one item, and a WARN line names the chunk, player or file. Vanilla itself still refuses a chunk or player between 512 and 1100 levels, as it refuses its own.
- **Upgrading a whole world at once** (`Store.upgrade_all` in `mcsave/force.blood`, for `--forceUpgrade`, `--eraseCache` and `--recreateRegionFiles`). When region files are written anew, vanilla moves only the `.mca` file into place and deletes the new `.mcc` files, so that chunks too great for a region file keep their old state; bmc moves both. A chunk whose upgrade fails ends vanilla's whole upgrade; bmc tells it, leaves it as it is and goes on. In the compact format chunks of this version need no upgrade, `--eraseCache` erases only the light (heightmaps are saved there only where they differ from the blocks), and `--recreateRegionFiles` writes the files again without holes.
- **A player file whose place is infinite.** Vanilla looks for the land there first and only then moves the player to the edge of the world (read in its source, not tried). bmc puts them at the spawn point.

At the start:

- **Options on the command line** (`bmc/options.blood`). All of vanilla's are read as its own library reads them, shortened ones too. `--nogui` and `--jfrProfile` change nothing, for there is no window and no Java. `--initSettings` writes `server.properties` alone, no `eula.txt`. What vanilla only logs before it ends, such as an unknown option, ends bmc with the code 1. An option given twice or a port that is no number is refused before the world is opened.
- **An icon too big for the server list** (`bmc/icon.blood`), about 24000 bytes. As in vanilla such a server gives the list no answer; bmc says so at the start.
- **Fewer threads and less memory than usual** (`bmc/crew.blood`). A limit of processes (`ulimit -u`, a container's pid limit) below 60, or 68 in online mode, is too little: bmc says so and ends. With little room it runs fewer threads that make chunks, and also with less than about 300 MB of memory, where they would be too many at once: 1 up to 212 MB. It warns below 200 MB. On a machine with 8 processors one player in a new normal world with view distance 10 was served within 190 MB; 140 MB were too few. `testing/limits.mjs` provokes these, a clock that jumps and a full disk.

## Names asked of Mojang

- **Untried against the real service.** `/op`, `/ban`, `/whitelist` and `/fetchprofile` with a name the server does not know ask Mojang, in offline mode too, as vanilla does. That was only tried against stand-ins on the same machine, never against Mojang itself. No test may ask there: every script that starts a server names a session service nobody is (`tools/bot/play/nobody.mjs`), and `tools/bot/selftest.mjs` fails when one does not.
- **Without internet** (`bmc/names.blood`). The game stands still for the first unknown name as long as vanilla waits for an answer: 5 seconds for the list of addresses and 5 for the name, 10 at most. Vanilla fetches that list in the background when it starts, bmc when the first name is asked for. While the list cannot be had, both answer at once and try again after 5 minutes, then 10, and so on.
- **The watchdog does not count such waits**, and later ticks do not catch them up, so there is no "Can't keep up!" for them. When only the service for names is down, vanilla waits anew for every name, and a function with a dozen of them passes `max-tick-time` and ends the server; bmc goes on.

## Where bmc saves more than vanilla

- **When files are written** (`bmc/joint_saving.blood`). When a chunk is saved by itself, the players who moved items in it since their own last save are saved with it, one file right after the other, and so are the other chunks they did that in. Who leaves brings those chunks too. Vanilla writes the chunk at once and its players only at the next autosave (known from reading its code), so a kill between the two loses or doubles the items.
  What remains: the files of a group are still separate, so a kill between two of them can part them. Measured by `testing/killed_midway.mjs`, killing 200 to 300 ms after a move, which is when the files are being written: 2 of the first 60 kills parted player and chest, 22 of 639 over all runs, against 19 of 75 without the change. The same holds for `save-all` without `flush`, whose files different threads write (as before, and as in vanilla). With 40 bots moving items all the time a tick got slower by 0.3 ms at the median (3.4 to 3.7) and 0.5 ms at P99 (6.6 to 7.1). There is no journal, by decision of the lead.
