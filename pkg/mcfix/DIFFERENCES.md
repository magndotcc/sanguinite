# Where mcfix knowingly differs from vanilla

Every recorded case and every case of our own passes. Besides those, 7,500 cases were made from the recorded ones by giving
them another data version or replacing values at random (`tools/Mutate.java`), and compared with vanilla's fixers. These 33
come out differently. None of them is data a game version wrote.

**A text saved as NBT by a version that saved texts as JSON strings.** Texts became NBT with data version 4290, so before it no
game wrote a text compound; each of these is a case of 4290 or later given an older version.
- `versions-1-265`, `-1365`, `-1390`, `-1415`, `-1890`, `-2115`, `-2515`, `-2540`, `damage-2-990`: a scoreboard's `DisplayName`.
- `versions-1-885`, `versions-1-1185`: the name of a banner on a map.
- `versions-1-1473`, `versions-1-2598`: the lines of a sign.

**An item stack in the form of 3818.5 (`count`, `components`) in an older version.**
- `versions-1-876`: thrown potions of data version 2500.

**A value of the wrong kind in a list whose other elements are right**, for which vanilla reads the whole list as unknown
data. The game writes these lists from typed objects, so all elements have one form.
- `damage-3-178`, `damage-3-1279`: a text among a chunk's sections. `damage-2-1350`: an int array among them.
- `damage-3-1095`, `damage-3-989`: a long array for a section's block palette.
- `damage-2-1923`: a byte array for a structure's palette.
- `damage-3-900`: an int array among a pig's hand items.
- `damage-2-48`: a text among a chest's items.
- `damage-2-1223`: a text among a villager's trades.
- `damage-2-273`: a text among a structure's entities. `damage-2-2173`: a number among its blocks.
- `damage-2-1501`: a number among an entity's passengers.
- `damage-2-942`, `damage-2-67`: an array for a structure start's `Children`, which is a list of pieces.
- `damage-2-231`, `damage-2-1406`, `damage-2-1881`: a number or a text among the boss bars.

**An ID that isn't a string.** The game writes a block entity's and an entity's ID from its registry.
- `damage-3-70`: a jukebox whose `id` is a number. `damage-2-1703`: a horse whose `id` is a compound.
