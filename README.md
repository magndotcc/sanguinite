<img src="assets/icon.svg" width="64" height="64" alt="">

# Sanguinite

[![CI](https://github.com/magndotcc/sanguinite/actions/workflows/ci.yml/badge.svg)](https://github.com/magndotcc/sanguinite/actions/workflows/ci.yml)

A Minecraft Java Edition server written from scratch in [Blood](https://github.com/anomalyco/blood), for **26.4.1** (protocol 779).
The goal is everything vanilla does, in a server that is smaller and faster than the ones written in Rust.

*Sanguinite is a blood-red mineral. Inside the code the server is still called `bmc`.*

> **Work in progress.** You can join with the real game, walk, chat, use commands, dig and build in real generated
> terrain, get hurt, get hungry, die and respawn, pick up items, and the world is there again after a restart. Mobs, eating
> and armour are still being connected, and dropped items are not saved yet, so a real survival game has to wait a little.
>
> **Do not open an existing world with it.** Worlds from older versions could lose what was built in them.

![The real Minecraft client on a Sanguinite server](assets/first-join.png)

## What works

| In the running server | Written and tested, being connected | Still being written |
|---|---|---|
| Joining, chat, basic commands | Mobs and villagers | Boats, minecarts, item frames |
| Vanilla's terrain, biomes, caves, structures | Using items: food, bows, buckets | The ender dragon |
| The Nether and the End, portals | Loot, enchanting and trading rules | Dialogs, waypoints |
| Health, hunger, falling, drowning, death, respawn | Sleeping, advancements, maps | |
| Digging, placing, creative mode, picking up items | Armour and weapon damage | |
| Redstone, pistons, fluids, TNT, dropped items | Data packs and `/reload` | |
| Chests, furnaces, signs, hoppers, crafting | Upgrading worlds of older versions | |
| Rain, snow, day and night | Vanilla's management server | |
| Saving, in vanilla's format or a compact one of its own | Most commands | |

"Tested" means compared with vanilla's own answers: hundreds of thousands of recorded cases, and every one has to match.
[docs/GOLDENS.md](docs/GOLDENS.md) lists them.

## Numbers

Medians on one rented machine (4 processors for the server), measured on 2026-12-23. **Not a fair fight yet:** the
others already do more in each tick, and mobs were switched off in all three. Since then Sanguinite has gained game rules
and data: it now takes about 75 MB with nobody online, more than the table says. A new measurement will follow.

| | Sanguinite | Pumpkin | Calcite |
|---|---:|---:|---:|
| Program and data files, MB | **13.3** | 227 | 132 |
| Memory with nobody online, MB | **34** | 84 | 67 |
| 200 bots joining at once, joins per second | **771** | 118 | 275 |
| Start in an empty folder, ms | 79 | **38** | 187 |
| New terrain, chunks per second | 159 | 130 | **462** |
| Peak memory while generating, MB | 802 | **564** | 614 |

How it was measured, and everything where Sanguinite is behind: [docs/BENCHMARKS.md](docs/BENCHMARKS.md).

## Building

There are no downloads yet. You need Linux on x86-64, Blood 0.0.19, Node.js, Java 25 and Mojang's 26.4.1 `server.jar`.
The game's data is made from that file on your own machine and is not part of this repository.

1. Put `server.jar` in a folder, and beside it, in `generated/`, what vanilla's data generator writes
   (`java -DbundlerMainClass=net.minecraft.data.Main -jar server.jar --all`).
2. `(cd tools/datagen && npm install)`, then `tools/datagen/all --ref FOLDER/generated`
3. `BMC_LTO=full tools/build` (takes minutes; without `BMC_LTO` it is quicker to build and up to a fifth slower)
4. `BMC_DATA=build/bmc.dat build/bmc` in the folder where the server should live

As in vanilla, the whitelist is on: type `whitelist add NAME` in the console, or set `white-list=false`.

The tools were written for the machines this is developed on, so expect rough edges.
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains how the server is put together.

## Credits

- [Calcite](https://calcitemc.com) (MIT) is the main reference for how vanilla behaves, and parts are ported from it.
- [Pumpkin](https://github.com/Pumpkin-MC/Pumpkin) (GPL-3.0) is the second one, also with ported parts.

Files ported closely say so in their first line. [NOTICE](NOTICE) has the licences. Most of the code was written by AI agents.

## Licence

GPL-3.0, see [LICENSE](LICENSE).

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
