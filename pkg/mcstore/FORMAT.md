# mcstore, format version 1

bmc's own world format. It stores what vanilla's chunk NBT holds, in the order and grouping that
compresses well, without building an NBT tree. Three layers, each usable alone:

| Layer | Code | Job |
|---|---|---|
| payload | `encode.blood`, `decode.blood` | one chunk as bytes, not yet compressed; no file access |
| record | `record.blood` | payload, compressed, with a checksum; no file access |
| container | `region.blood`, `packed.blood` | many records in a region file, or a whole small world in one file |

Integers are little-endian. **varint** is unsigned LEB128. **signed** is a varint of
`(v << 1) ^ (v >> 63)`. A **sector** is 64 bytes. Checksums are xxh64.

Until bmc's first release version 1 may still change. After that a changed payload gets a new
payload version, a changed container a new container version. A file or payload of a newer version
is refused, never guessed at and never overwritten.

## Names, not numbers

Files never hold registry ids. Every block state, biome, block, fluid, block entity type and
status is an index into the file's **string table**, so an update that renumbers a registry cannot
change a stored world. Block states are written `minecraft:oak_log[axis=y]`. The caller supplies
the registries through the trait `NameLookup`; the encoder and the decoder remember the answers.

String table: `MSTR`, `u32` count, then for each name `u16` length and UTF-8 bytes. At most 65,535
names (all states, biomes, blocks, fluids and block entity types of 26.4.1 together are about
39,300), 1,024 bytes a name, 16 MiB. Saving only adds to it: a name keeps its index until the file
is compacted. Compaction builds a new table with only the names its chunks still use, and gives the
chunks their new indices. When the table is full, a chunk that needs a new name fails to save and
the file stays as it was.

A name the game does not know is kept, never replaced: `KeepNames` gives it an id beyond the
game's own, so that a chunk can be stored, compacted, converted and exported with it.

## Region file

`r.X.Z.mcs` holds the 32 by 32 chunks whose coordinates, divided by 32 and rounded down, are X, Z.

| Sectors | Content |
|---|---|
| 0..128 | header slot 0 |
| 129..257 | header slot 1 |
| 258.. | records, each from the start of a sector, padded with zeros |

A header slot:

| Bytes | Content |
|---|---|
| 0..7 | `MCSTORE1` |
| 8..11 | container version, `u32`, 1 |
| 12..15 | sequence number, `u32` |
| 16..23 | region X and Z, two `i32` |
| 24..31 | string table record: first sector and length in bytes, two `u32`; 0, 0 without one |
| 32..39 | 0 |
| 40..8231 | for each chunk, `(x & 31) + (z & 31) * 32`: first sector and length in bytes of its record, two `u32`; 0, 0 without a chunk |
| 8232..8239 | checksum of bytes 0..8231 |
| ..8255 | 0 |

The valid slot with the later sequence number (compared modulo 2^32) counts. The checksum is
looked at before the version, so a torn write is not taken for a newer version. If either slot is
whole and of a newer version, the file is refused.

### Record

| Bytes | Content |
|---|---|
| 0..3 | length of the payload, `u32` |
| 4..7 | when the chunk was saved, `u32`, seconds since 1970, as Anvil's header has it |
| 8..15 | checksum of the frame, seeded with the length (low half) and the time (high half) |
| 16.. | one zstd frame, fast level, without a checksum of its own |

The checksum is verified before anything is decompressed, and the output is bounded by the length.
The string table is stored as such a record too.

### Writing

`stage_chunk` encodes and compresses; `flush` commits everything staged at once:

1. Records, and the string table if it grew, go to sectors that the current header does not use.
2. `fsync` (ordered).
3. The *other* header slot is written with the next sequence number.
4. `fsync` (stable).

So a crash anywhere leaves either all chunks of the last flush or none of them, and the old
records are still whole. The first flush of a new file writes a valid empty header first. A file no
longer than the two header slots and without a valid one is therefore an empty region.

Free space is not stored: it is whatever the header does not mention. A record takes the first hole
that fits. `compact` writes a new file without holes and puts it in the old one's place at once.

### Damage

An error names its chunk. The others stay readable.

**A stored chunk that this game cannot fully read is never replaced or dropped.** That is one whose
record is damaged, that is of a newer or older format or data version, that has a block state,
biome, block, fluid, block entity type or status this game lacks (also inside `extra`:
`noise_biomes`, `retrogen`, the ticks of `UpgradeData`), or that was damaged NBT when it was imported
(flag 4). `read_chunk` refuses it. `stage_chunk` refuses its place after such a read; `flush` reads any
record it is about to replace that nobody has read yet just as strictly, commits the other chunks,
and fails with `Unreadable`. Compaction copies such chunks with all their names, and refuses to run
if a record is damaged. `give_up_chunk` is the only way to allow the loss. `read_nbt` gives the NBT of
all but damaged ones, for an upgrade or an export.

## Chunk payload

In this order:

1. **Header.** `u8` payload version; `u8` flags (1: light is stored, 2: `isLightOn`, 4: partial, the game could not have read the NBT it came
   from); `u8`
   dimension; signed x, z, lowest block; varint number of sections (1 to 254); signed
   `DataVersion`, `LastUpdate`, `InhabitedTime`; varint name of the status.
2. **Palette groups** of the blocks, then of the biomes.
3. **Heightmaps.**
4. **Scheduled ticks**: blocks, then fluids. A varint count, then field by field for all of them:
   signed y less the y before, x, z, delay, priority, varint name.
5. **Block entities**: a varint count, then for each varint type name, signed x, y, z, varint
   length of its NBT.
6. **Post-processing**: a varint number of lists, each a varint count and signed differences.
7. varint `extra`: 0 none, 1 the usual `{structures:{References:{},starts:{}}}`, else its length
   plus one. varint length of `exact`.
8. Six varints: how many flat masks, mixed masks and context bytes the blocks have, then the same
   for the biomes.
9. **Light tags**, if light is stored: one byte for each section from the one below the world to
   the one above it, first for block light, then for sky light.
10. The **streams** of the blocks: context bytes, flat masks, mixed masks, literals. Then those of
    the biomes. Then block light, then sky light.
11. The NBT of the block entities, `extra` (unless 0 or 1) and `exact`, one after the other.

Nothing may be left over. The four counts of a section (not air, fluid, ticking, ticking fluid) are
not stored: like vanilla, a load counts them with the rules of the running game.

### Palette groups

Sections next to each other share a palette of up to 250 entries. A group: varint number of
sections, `u8` number of entries, the low bytes of the entries' name indices, their high bytes, one
kind byte for each section. A kind below 250 means that the whole section is that entry; 255 means
that its cells are in the streams. Entries are ordered by how often the literals name them.

A section with more than 250 different values is a group of its own with 0 as the number of
entries: varint number of values, their name indices as above, then the low and the high bytes of
4,096 indices.

### Cell layers

The cells of a section are taken in order y, z, x. Let w be the cell before, n the one 16 before (a
row back) and d the one 256 before (the layer below, which for the lowest layer is the top layer of
the section below). The prediction is **n if n = d, else w**.

- Every eight cells have a mask byte with a bit for each cell that is not as predicted. It goes to
  the **flat** masks when n = d for all eight, else to the **mixed** masks. Flat masks are nearly
  always 0, so the two compress much better apart.
- Each wrong prediction has a **literal**. 0 is the first of d, n, w that was not predicted, 1 the
  second (which is n), and `2 + e` is entry e of the group.

A new group starts as if everything below it were a value of no section. The **context bytes** have
a bit for each value of the layer below a coded section, in order of first use: 1 if the section
does not hold it. Values it does hold take the first places in the section's palette, in this order;
the others follow in the order in which literals name them. So the decoder builds exactly the
palette that the container needs.

Masks are stored with **zero suppression**: a flag bit for each byte that is not 0, then those
bytes. The flags of the flat masks are suppressed once more. Block literals are stored as they are.
Biome literals, nearly all 0, are a bit each (suppressed) and then the ones that are not 0.

### Heightmaps

`u8` the kinds that exist, `u8` the kinds that are **learnt**. If any is learnt, one byte for each
entry of all block groups in order, with a bit for each kind that counts this entry. Then the words
of the other kinds as vanilla packs them.

A learnt map is not stored: for each column it is one more than the highest block whose entry has
the kind's bit. The encoder finds the bits from the chunk itself, computes the maps as a decoder
will, and stores as words any that do not come out exactly the same. No table of blocks is needed,
and a map that is wrong in vanilla's save stays wrong in the same way.

### Light

Tags: 0..15 the whole section has this level; 253 gradient; 254 plain; 255 vanilla's save has none
here. Gradient and plain sections have 2,048 bytes in the stream, two cells a byte as in vanilla's
arrays. Gradient bytes are the level less `n + d - nd` kept within 0..15, where nd is the cell a
row back in the layer below, modulo 16. The stream of each kind is suppressed twice.

A chunk may be saved without light (`save_light = false`); the loader must then compute it.

## NBT

`from_nbt` and `to_nbt` convert vanilla's chunk NBT without losing anything.

- Keys that `StoredChunk` has no field for go to `extra` unread: structures, entities of proto
  chunks, blending data, keys of mods. Unknown keys of sections go to `extra` under
  `mcstore:sections`.
- After an import the chunk is exported once and compared. Every root key that would not come back
  the same, order of keys included, is put in `exact`: a compound of keys to put and keys to drop.
  So broken input survives too.
- `exact` describes the chunk as it was. Clear it when the game changes the chunk. Vanilla's own
  output nearly never needs it.

## Packed world

A small world in one file, always read and written whole, as Slime does: `MCPACK01`; `u16` version 1;
`u16` 0; `u32` number of chunks; `u32` length of the body; `u32` length of its zstd frame; checksum
of the frame, seeded with the number of chunks in the high half and the body's length in the low
half; `u32` 0; the frame. The body: `u32` length and bytes of the string table; `u32` length and
bytes of the world's own data; then for each chunk `u32` length, `u32` time it was saved, and payload. The payloads are the
region file's, so both containers share one encoder.

At most 65,536 chunks and 512 MiB. It is replaced at once, so a crash leaves the old file or the
new one. A single changed chunk costs a complete save.

A file with a chunk this game cannot fully read is not replaced: `save` fails with `Unreadable`.

## Converting

`convert_world(source, target, options, names, progress)` makes a new world folder from a world of
vanilla's format or of this one, in the other. Every region file in a folder named `region` is
converted, in all dimensions. Everything else (entities, points of interest, players, `level.dat`,
`data`) is copied as it is. Only `session.lock` and `.mcc` files no region refers to are left out.

- The source is only read. If a file of it changes meanwhile, the conversion fails: a server is
  using it.
- Until all is done and on the disk, the target holds the file `mcstore-converting`, the journal of
  finished files with their sizes and times; `level.dat` is copied last. **A server must refuse a
  folder with that file.** Calling again with the same folders goes on where it stopped.
- Each new region is read back and compared with the source (`verify`).
- A chunk that cannot be read or stored is counted and named in the report, and its whole region
  is also kept as it was below `unconverted` in the target. If the source has a copy of the same region
  there from an earlier conversion, the new one goes below `unconverted/2`, then `3` and so on.
- Chunks of other data versions, and those the game cannot read, are converted without loss.

## Slime files

`import_slime(file, target, options, names)` makes a new dimension folder from a file of Slime World
Manager or Advanced Slime Paper. It never writes Slime files.

| Version | Chunks of | Tested with |
|---|---|---|
| 1, 2 | | refused: no published writer to test with |
| 3 to 9 | 1.8 to 1.17 | the importers of Slime World Manager at each version, on worlds of 1.12, 1.13, 1.14 and 1.15 |
| 9 | 1.18 | refused: only a server of that version could write it |
| 10 to 13 | 1.18 and later | the serializer of Advanced Slime Paper at each version, on vanilla's chunks of 26.4.1 |
| later | | refused as newer |

Not tested, because no writer of that kind runs without a server: worlds of 1.8 to 1.11 and of 1.16
and 1.17 in versions 6 to 9 (the layout is the same as 1.12's and 1.15's), and chunks older than 26.4.1
in versions 10 to 13.

- `region` is in the format asked for. `entities` and `poi` are vanilla's files. What has no place in
  a dimension folder (the world's extra data with its properties, maps, block entities outside any
  chunk) goes to `slime.dat`, gzipped NBT.
- Chunks up to version 9 come out as vanilla had them then, and need the game's upgrade. Those files do
  not hold a data version, only a range: the oldest is taken, as the published readers do. Version 5
  does not say that a world is of 1.14. Version 4's writer lost the biomes of 1.12 worlds.
- From version 10 on a file does not say how low the world starts: -4 for an overworld, 0 for the Nether
  and the End, or the caller's `min_section`.
- Parts of version 13 that this program does not know are kept in the chunk as `slime:part_N`.
- All parts together may have 512 MiB unpacked, chunks may lie in 4,096 regions, and one part's NBT may
  take 1 GiB in memory. Nothing damaged is guessed at: the import fails, and the target does not appear.

## Limits

| What | Most |
|---|---|
| payload | 64 MiB |
| record | 65 MiB |
| region file | 4 GiB |
| sections | 254 |
| NBT of one block entity, `extra`, `exact` | 32 MiB each |
| block entities; ticks of one kind | 65,536 each |

Every length is compared with these limits and with what is left of the input before memory is
taken. Payloads are untrusted: no input may trap.
