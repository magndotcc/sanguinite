# Which package answers which recorded set

Every case of every set must pass. "Open" means that no test compares it yet.
Update the row when a set starts to be tested. The counts are lines in `~/.cache/bmc-ref/goldens/<set>.jsonl`;
all of them match the checksums that Calcite publishes, except 3 `registries` cases, which match in another order.
Another exception on purpose: 17 `rng`, 30 `math` and 2 `mth` cases. Calcite records with `-XX:-UseLibmIntrinsic`, where Java's
`Math.log`, `pow`, `sin` and `cos` answer like `StrictMath`; a normal server runs without it, and so do our recordings
since 2026-12-23. In Blood, vanilla's `Math.*` is `mcphys.jvm_*` and its `StrictMath.*` is `mcphys.java_*`.

| Set | Cases | Package | State |
|---|---|---|---|
| nbt | 90 | mcnbt | All pass |
| text | 363 | mctext | All pass |
| kept_parts: what is kept of a text with mistakes, and the error (our own recording, in fixtures/mctext) | 42,384 | mctext | All pass |
| throws: where vanilla throws a Java exception while reading a text (our own recording, in fixtures/mctext) | 17,500 | mctext | All pass |
| item_nulls: nulls, removed and unknown keys in an item's components, whole texts (our own recording, in fixtures/mctext) | 22,742 | mctext | All pass |
| item_nulls: the component patches alone | 13,407 | mcslot | All pass |
| command_parse | 74,813 | mccommand | All pass |
| items | 1,155 | mcslot | All pass |
| items_extra (our own recording) | 1,905 | mcslot | All pass |
| items_pack: items with data-pack registries (our own recording) | 1,264 | mcslot | All pass |
| items_pack_names: items and items_extra again with every data-pack id moved | 648 + 347 | mcslot | All pass |
| items_text: text inside items, kept parts and errors (our own recording) | 9,827 | mcslot | All pass |
| registries | 167 | mcdata | All pass |
| block_state | 104 | mcdata (101), mccommand (3) | All pass |
| math, strictmath, mth | 73, 73, 16 | mcphys | All pass |
| rng, noise | 182, 1,001 | mcgen | All pass |
| density, terrain | 842, 83 | mcgen | All pass |
| biomes, surface, carvers | 210, 246, 227 | mcgen | All pass |
| features | 640 | mcfeat (448), mcstruct (192 with structures) | All pass |
| structures | 89 | mcstruct | All pass |
| structures alone, with mobs, saved starts, /locate, mob spawns (our own recordings, in fixtures/mcstruct) | 80, 294, 9,274, 287, 4,080 | mcstruct | All pass |
| palette, chunk, light | 129, 13, 35 | mcworld | All pass |
| chunk packets: new, loaded and changed chunks and light updates, 10 worlds (our own recording, in fixtures/mcworld) | 720 | mcworld | All pass; in 81 new terrain chunks the palette order is ours, contents compared |
| region, chunk_nbt, level_data, entities_poi | 6, 265, 128, 147 | mcanvil | All pass, but see below for chunk_nbt |
| chunk_nbt_current (our own recording) | 488 | mcanvil | All pass |
| world_folder | 258 | mcanvil (229), mcfix (29 `player-upgrade-*`) | 257; `player-upgrade-named-chicken-5022` waits for one line in mcanvil |
| saved_data: all 17 saved data types, and their defaults (our own recording) | 16,268 + 16 | mcanvil | All pass |
| levels, distance, tickets, ticks | 270, 102, 274, 193 | mcticket | All pass |
| spawn | 21 | mcentity | All pass |
| block_entity | 348 | mctile | All pass |
| block entities: saving and components, machines, other types, done by hand (our own recordings, in fixtures/mctile) | 5,017 cases; 224, 239 and 202 worlds | mctile | All pass |
| loot tables, menus (1,240 sessions), recipes and grids, enchanting, anvil, trades, fuel, brewing, item facts (our own recordings, in fixtures/mcitem) | 24,672; 95,496 steps; 58,000 and more | mcitem | All pass |
| what clients are told of recipes: vanilla's 2,107 recipes and 3,000 made-up ones with their 5,013 book entries, 257 ghost recipes, 2 `update_recipes`, and 60 recipe books over 900 steps with 424 packets and 211 saves (our own recording, in fixtures/mcitem) | 11,014 | mcitem | All pass |
| predicates, conditions and number providers (our own recordings, in fixtures/mcitem) | 125,094 | mcitem | All pass, the 58 where vanilla throws included |
| merchants' offers: loaded, sent, saved, priced before and after a restock; 12,240 damaged ones; the trade set of every job and level (our own recording, in fixtures/mcitem) | 16,455 | mcitem | All pass |
| loot tables made up to throw in the middle of a roll, 324 of which do (our own recording, in fixtures/mcitem) | 1,600 | mcitem | All pass |
| environment | 92 | mcenv | All pass |
| ease: easings, béziers and the sine table (our own recording, in fixtures/mcenv) | 993,761 | mcenv | All pass |
| stats | 31 | mcstats | All pass |
| advancement files: 14,523 files of all 58 triggers changed at random, their tree, vanilla's errors and 2,126 validation reports (our own recording, in fixtures/mcadv) | 14,523 | mcadv | All pass |
| advancement triggers: conditions on happenings for 57 triggers, all but `impossible` (our own, in fixtures/mcadv) | 205,200 | mcadv | All pass |
| advancement players: awards, revokes, files, packets and commands step by step, 400 random sets and the game's own (our own, in fixtures/mcadv) | 24,766 | mcadv | All pass |
| advancement trees: positions of 48,499 nodes, 9,000 visibility answers, and 20,000 dates of progress files (our own, in fixtures/mcadv) | 77,499 | mcadv | All pass |
| maps in use: 300 maps step by step, with every packet, mark, scan of the land and save (our own, in fixtures/mcmap) | 42,726 | mcmap | All pass |
| map colours of all 37,840 block states, 40 kinds of marks, 20,000 new maps and 400 explorers' maps (our own, in fixtures/mcmap) | 58,280 | mcmap | All pass |
| collections | 420 | mccoll | All pass |
| datafix, filefix | 1,701, 175 | mcfix | All pass |
| upgrades and damaged gzip files (our own recordings, in fixtures/mcfix) | 417, 540 | mcfix | All pass |
| packs, allow_list | 225, 379 | mcpack | All pass |
| generated registry entries against vanilla's codecs (our own recording) | 17,611 | mcpack | All pass |
| every form a pack may give each field of biomes, carvers, structures, structure sets, pools and processor lists, right and wrong, against vanilla's codecs (our own recording, mcstruct's `tools/FormCases.java`, in fixtures/mcpack) | 10,875 | mcpack | All pass |
| what vanilla has read of 2,999 of them, loaded as one pack: every number drawn, lists, tags, elements as they are saved (the same recording, in fixtures/mcstruct) | 2,999 | mcstruct | All pass; of 215 processor lists only that they are read, of biomes the climate and the number of carvers |
| the same pack loaded by the server from its folder up to the generator: each entry is handed on as vanilla writes it, and structures, carvers and features are taken | 2,999 | bmc (`form_packs_tests`) | All pass |
| packs that replace, add, remove or break files, with vanilla's log lines (our own recording, in fixtures/mcload) | 140 cases, 212 steps | mcload | All pass |
| loot named or written out in commands, in every context (our own recording, in fixtures/mcload) | 8,550 | mcload | All pass |
| management server: calls, connections, addresses, settings (our own recordings, in fixtures/mcmanage) | 2,156, 7,209, 6,000, 4,013 | mcmanage | All pass |
| keystores as Java reads them (our own recording, in fixtures/mctls) | 25 | mctls | All pass; RC2, AES-192 and keyless ones are refused, see the package's docs |
| damaged and hostile frames in every protocol state, with the text a kicked client reads (our own recording, in fixtures/bmc) | 4,009 | bmc, with mcwire and mcproto | All pass; zlib's inner reason and the name of Netty's buffer class are not compared |
| what authlib makes of a session service's answers, and what it asks (our own recordings, in fixtures/bmc) | 1,794, 32 | bmc | All pass; where an answer makes authlib throw, vanilla leaves the player waiting for 30 s, and bmc refuses them at once |
| locator bar steps, resource pack and bug link settings, dialogs (our own recordings, in fixtures/mcsocial) | 39,285, 12,000, 6,000 | mcsocial | All pass |
| mobs with brains tick by tick beside vanilla, with their sounds (our own recordings, in fixtures/mcbrain, as the next four) | 40 scenes, 140,195 ticks | mcbrain | All pass |
| such mobs saved and loaded | 840 | mcbrain | All pass |
| drawn scenes of mobs without a brain, tick by tick beside vanilla, with their random state, sounds and game events (our own recordings, in fixtures/mcentity-drawn): monsters by night, in water, in raids, riders with their mounts and leads | 210 scenes, 383,333 ticks | mcentity | All pass |
| the same, animals: wild ones, those in water, pets, horses and cattle | 300 scenes, 551,008 ticks, half of the scenes with saving and loading | mcentity | All pass |
| scenes of monsters whose mobs are saved, unloaded and loaded in the middle | 150 scenes, 268,678 ticks | mcentity | All pass; riders, the ridden and the leashed stay loaded |
| every such kind saved and loaded once by itself | 78 scenes, 26,520 ticks | mcentity | All pass |
| scenes out of about 2,400 more drawn ones that once showed a fault: nightfinds (monsters), wildfinds (animals) | 14 scenes, 22,024 ticks | mcentity | All pass |
| drawn scenes on uneven ground and among scaffolding: roughs, scaffolds, plates, and a creeper's potion cloud: cloud | 19 scenes, 28,409 ticks | mcentity | All pass |
| points of interest and gossip | 11,916, 3,000 | mcbrain | All pass |
| players using items on such mobs | 1,500, 1,000 | mcbrain | All pass |
| gossip and prices after a cure | 1,600 | mcbrain | All pass |
| block behaviour, 21 probes and 972 scenes (our own recording, in fixtures/mcblock) | 554,841 | mcblock | All pass; 4,050 `use` cases open a menu or need a block entity, which the server does |
| clicks on every kind of block that answers one, in its states, by hand and with what it reacts to, in all game modes (our own recording, in fixtures/mcblock: turns0 to 3) | 236,706 | bmc | All pass (the whole set on 25 Dec, in which order things sound and are felt in 1 of 5; each run takes 1 in 13). The off hand has a row of its own. Not compared: what blocks' own loot tables give, where drops lie |
| the same blocks clicked with something in each hand, by the main hand, the other one and both in turn, with the swings the player's own client is told (our own recording, in fixtures/mcblock: both0 to 3) | 108,854 | bmc | All pass (the whole set on 29 Dec; each run takes 1 in 13, and all on respawn anchors) |
| machines with loose items: thrown, carried by water, on ice, pushed by pistons, taken by hoppers, burning (our own recording, in fixtures/mcblock: sim-loose) | 510 machines of 100 ticks, places to the last bit; 3,308 more compared once | bmc | All pass. Not compared: machines whose items leave the chunk (after that tick), throw anything but items or hold more than 40 |
| changing dimension and place: border, nether and end portals, gateways, waiting in portals, teleporting, chorus fruit, pearls, spreadplayers, first spawn, beds and anchors, respawning (our own recordings, in fixtures/mctravel) | 8,900 | mctravel | All pass; leashes across dimensions and paintings are not recorded |
| vehicles: boats, old and new minecarts on and off rails, blows, hoppers, getting off, saved data (our own recordings, in fixtures/mcobject) | 3,780 | mcobject | All pass |
| frames, paintings, cushions, knots, armour stands, mannequins, and what they save (our own recordings, in fixtures/mcobject) | 3,520 | mcobject | All pass |
| end crystals, ominous item spawners, displays, interactions and text displays; names on dropped items (our own recordings, in fixtures/mcobject) | 1,700 | mcobject | All pass |
| light in worlds whose chunks come and go, 40 random histories through Mojang's engine (our own recording, in fixtures/mcworld) | 40 | mcworld | All pass: no block with wrong light that isn't as wrong in Mojang's |
| lightning, pistons that push these entities, the ender dragon, the same among players nothing can harm, its fight (our own recordings, in fixtures/mcobject) | 500, 800, 440, 220, 300 | mcobject | All pass |
| special spawners: phantoms, patrols, cats, village sieges, wandering traders | 2,100 | mcspawn | All pass |
| what every type of damage does to an armor stand (the lines of fixtures/mcentity/harm.txt that mcentity leaves to us) | 163 | mcobject | All pass |
| deaths of 90 kinds of mobs: what falls of what they wore, held and carried, what stays, experience and the random state after it (our own recording, in fixtures/mcentity) | 3,240 | bmc, with mcentity and mcbrain | All pass |

`chunk_nbt` proves little: all 265 inputs carry the old key `Status`, so vanilla's answer is "no chunk" for each.
`chunk_nbt_current` is the real test. `pkg/mcanvil/tools/chunk_goldens.mjs` records it with the vanilla oracle.
