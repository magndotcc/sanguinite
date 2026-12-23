// Writes vanilla.pack, the files of vanilla's own data pack and its feature packs, from Mojang's
// server jar: everything under data/minecraft/, in the format vanilla.blood reads.
//
//   node pkg/mcpack/tools/vanilla_pack.mjs SERVER_JAR OUT
//
// The contents are Mojang's: keep the file out of the repository.
import { readFileSync, writeFileSync } from "node:fs";
import { deflateRawSync, inflateRawSync } from "node:zlib";

const [jar, out] = process.argv.slice(2);
if (!jar || !out) {
  console.error("usage: vanilla_pack.mjs SERVER_JAR OUT");
  process.exit(2);
}

// The files of a zip, by name, each read as it's asked for.
const unzip = (b) => {
  let end = b.length - 22;
  while (end >= 0 && b.readUInt32LE(end) !== 0x06054b50) end--;
  if (end < 0) throw new Error("not a zip");
  const files = new Map();
  let at = b.readUInt32LE(end + 16);
  for (let i = b.readUInt16LE(end + 10); i > 0; i--) {
    const [method, size, name, extra, comment, local] = [
      b.readUInt16LE(at + 10), b.readUInt32LE(at + 20), b.readUInt16LE(at + 28),
      b.readUInt16LE(at + 30), b.readUInt16LE(at + 32), b.readUInt32LE(at + 42),
    ];
    files.set(b.toString("utf8", at + 46, at + 46 + name), () => {
      const from = local + 30 + b.readUInt16LE(local + 26) + b.readUInt16LE(local + 28);
      const raw = b.subarray(from, from + size);
      return method === 0 ? raw : inflateRawSync(raw);
    });
    at += 46 + name + extra + comment;
  }
  return files;
};

const outer = unzip(readFileSync(jar));
const line = outer.get("META-INF/versions.list")().toString().trim().split("\n")[0].split("\t");
const inner = unzip(outer.get(`META-INF/versions/${line[2]}`)());

const top = "data/minecraft/";
const names = [...inner.keys()].filter((n) => n.startsWith(top) && !n.endsWith("/")).sort();
// Files of one kind are compressed together, so that reading a registry inflates one group.
const groupOf = (n) => {
  const p = n.slice(top.length).split("/");
  return p[0] === "datapacks" || p[0] === "worldgen" ? p.slice(0, 2).join("/") : p[0];
};
const groups = new Map();
const files = names.map((n) => {
  const g = groupOf(n);
  if (!groups.has(g)) groups.set(g, { at: groups.size, size: 0, parts: [] });
  const group = groups.get(g);
  const bytes = inner.get(n)();
  const file = { name: n.slice(top.length), group: group.at, at: group.size, size: bytes.length };
  group.parts.push(bytes);
  group.size += bytes.length;
  return file;
});
const u32 = (n) => { const b = Buffer.alloc(4); b.writeUInt32LE(n); return b; };
const u16 = (n) => { const b = Buffer.alloc(2); b.writeUInt16LE(n); return b; };
const section = (raw) => { const c = deflateRawSync(raw, { level: 9 }); return Buffer.concat([u32(raw.length), u32(c.length), c]); };
const index = Buffer.concat(files.flatMap((f) => {
  const name = Buffer.from(f.name);
  return [u16(name.length), name, u16(f.group), u32(f.at), u32(f.size)];
}));
const all = Buffer.concat([
  Buffer.from("BMCPACK1"), u32(files.length), u32(groups.size), section(index),
  ...[...groups.values()].map((g) => section(Buffer.concat(g.parts))),
]);
writeFileSync(out, all);
console.log(`${files.length} files in ${groups.size} groups, ${all.length} bytes`);
