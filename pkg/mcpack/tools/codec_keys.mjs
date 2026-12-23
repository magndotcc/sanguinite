// The names of the fields of each of vanilla's classes, one class a line, for CodecCases.java.
//   node codec_keys.mjs DECOMPILED_SOURCE_DIR > KEYS
import { readFileSync, readdirSync } from "node:fs";

const lines = new Set();
for (const f of readdirSync(process.argv[2], { recursive: true })) {
  if (!f.endsWith(".java")) continue;
  const text = readFileSync(`${process.argv[2]}/${f}`, "utf8");
  const names = [...text.matchAll(/[fF]ieldOf\(\s*"([^"\s]+)"/g)].map((m) => m[1]);
  if (names.length) lines.add([...new Set(names)].sort().join(" "));
}
console.log([...lines].sort().join("\n"));
