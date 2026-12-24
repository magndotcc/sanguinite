// Vanilla's own chunks for the recorders: Calcite's `features` probe (MIT), changed and compiled in a folder of the recorder's own.
// Nothing of it enters the repo. record_structures.mjs and record_animals.mjs use it.
import { execFileSync } from 'child_process'
import fs from 'fs'
import path from 'path'
import { ROOT } from './server.mjs'

const PROBE = '/tmp/calcite-ref/src/oracle/vanilla-adapter/src/calcite/rig/vanilla/FeaturesProbe.java', tools = path.join(ROOT, 'pkg/mcstruct/tools')
const java = (args, cwd) => execFileSync(path.join(ROOT, 'tools/java'), args, { cwd, stdio: ['ignore', 'ignore', 'pipe'], maxBuffer: 1 << 28 })
/** Replaces what must be there exactly once. */
export const change = (s, from, to) => { if (s.split(from).length !== 2) throw new Error('the probe has changed: ' + from); return s.replace(from, () => to) }
/** NBT for JSON: longs as in SNBT. */
export const plain = v => JSON.parse(JSON.stringify(v, (k, w) => typeof w === 'bigint' ? w + 'L' : w))

/** The probe as `edit` changes its source, compiled in `work`: a function that runs a folder's features.jsonl; `System.getProperty("dump")` is DIR/dump. */
export function probe (work, edit) {
  const classes = path.join(work, 'classes'), cp = '/tmp/mc-oracle/probe-classes:' + fs.readFileSync('/tmp/mc-oracle/classpath.txt', 'utf8').trim()
  const source = edit(fs.readFileSync(PROBE, 'utf8')), file = path.join(work, 'FeaturesProbe.java'), done = path.join(classes, 'done')
  if (!fs.existsSync(done) || fs.readFileSync(file, 'utf8') !== source) {
    fs.mkdirSync(classes, { recursive: true }); fs.rmSync(done, { force: true }); fs.writeFileSync(file, source)
    const compile = ['-Xmx1g', '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-nowarn', '-cp', `${classes}:${cp}`, '-d', classes]
    java([...compile, file], work)
    java([...compile, ...['GenStruct', 'RecordQueries', 'RecordBare', 'RecordPack'].map(n => n + '.java')], tools)
    fs.writeFileSync(done, '')
  }
  return dir => java(['-Xmx1500m', '-Xss64m', `-Ddump=${dir}/dump`, '-cp', `${classes}:${cp}`, 'RecordBare', 'cases', dir, path.join(dir, 'out')], work)
}

export const LEVELS = {
  overworld: { settings: 'minecraft:overworld', level: [-64, 384], source: { type: 'minecraft:multi_noise', preset: 'minecraft:overworld' } },
  the_nether: { settings: 'minecraft:nether', level: [0, 256], source: { type: 'minecraft:multi_noise', preset: 'minecraft:nether' } },
  the_end: { settings: 'minecraft:end', level: [0, 256], source: { type: 'minecraft:the_end' } }
}
