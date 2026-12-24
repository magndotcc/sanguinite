// What of a recording cannot be asked of the running server, by name. Everything else is compared.
const RULES = [
  [/(^|run )stopwatch query/, 'stopwatch query: the time that really passed'],
  [/(^|run )tick (step|sprint) stop/, 'tick step stop, tick sprint stop: here the ticks asked for are over by then'],
  [/(^|run )(op|deop|whitelist (add|remove)|ban|pardon) Nobody/, 'op, deop, whitelist, ban of a name nobody has: a server in offline mode makes a player of any name, the recording refuses'],
  [/(^|run )tick query/, 'tick query: how long this server takes'],
  [/in (minecraft:)?the_(nether|end) run forceload/, 'forceload in the nether and the end: the setup keeps chunks loaded there'],
  [/^worldborder warning time 15$/, 'worldborder warning time 15: the recorder\'s border began with 15 ticks, a server\'s with 300'],
]
const DRAWS = /@r\b|sort=random|(^|run )spreadplayers/
/// Commands after which the two worlds go apart for good. The scenes have them last.
const ENDINGS = [
  [/(^|run )(kick|ban|ban-ip|stop|transfer)\b/, 'after players were thrown out: in the recording they stay'],
  [/(^|run )(kill|damage)\b/, 'after somebody was hurt: in the recording nobody dies'],
]
/// Why this command is not compared, or null.
export function unlike (run, scene, feeds) {
  if (run.refused) return 'place feature: the recording says at random whether there was room'
  for (const [test, why] of RULES) if (test.test(run.text)) return why
  if (!feeds && (DRAWS.test(run.text) || run.draws?.length)) return 'a random choice, by a server that cannot be told its numbers'
  // It moves on under them although time stands still, in vanilla too; in the recording nothing does.
  const on = scene.runs.findIndex(r => /\bride (@[aps]\S*|\w+) mount @\S*pig/.test(r.text) && r.end == 1 && !/ride @e/.test(r.text))
  if (on >= 0 && scene.runs.indexOf(run) > on && /run data get entity @s( Pos| RootVehicle)?$/.test(run.text)) return 'a pig with a player on it: it falls, in the recording it does not move'
  // `ServerPlayer.tick`: whoever spectates somebody stands and looks as they do.
  const watched = scene.runs.findIndex(r => /\bspectate \S/.test(r.text) && r.end > 0)
  if (watched >= 0 && scene.runs.indexOf(run) > watched && /^execute as @a run data get entity @s Rotation$/.test(run.text)) return 'where players look after /spectate: with whom they watch, in the recording no player ticks'
  // Alice stands in the air at the border of two sections. In each tick the server lets her fall a bit and puts her back, vanilla's
  // too (`doTick`, `absSnapTo`): so she is the last of her section, behind the pig that came to the same spot after her.
  // `named` in replay.mjs says who is meant.
  // `DedicatedServer.getForcedGameType` is the world's own mode.
  if (scene.flags?.forced && /playerGameType$/.test(run.text) && scene.runs.some(r => /^defaultgamemode /.test(r.text) && r.end > 0)) return 'force-gamemode: players follow /defaultgamemode, as in vanilla; the recorder kept the first mode'
  if (/stopwatch a:w 1\.5\.\./.test(run.text)) return 'whether more than 1.5 seconds have passed since the stopwatch was made: here they have, or not'
  if (/^spreadplayers .*@p\[nbt=\{OnGround:1b\}/.test(run.text)) return 'who stands on the ground: players who live on do, once /spreadplayers has set them down, in the recording nobody does'
  // Where the ticks themselves are asked about they go on.
  if (scene.runs.some(r => /\btick /.test(r.text))) {
    if (/run data get entity @[es]|^execute as @e/.test(run.text)) return 'entities in scenes with /tick: they fall, in the recording they do not move'
    if (/time query gametime/.test(run.text)) return 'the game time in scenes with /tick: it goes on'
  }
  return null
}
/// Why nothing after this command can be compared, or null.
export function ending (run, feeds) {
  if (!feeds && DRAWS.test(run.text)) return 'after a random choice, by a server that cannot be told its numbers'
  if (/(^|run )(kill|damage) @[en]\[[^\]]*type=(?!player)/.test(run.text)) return null
  for (const [test, why] of ENDINGS) if (test.test(run.text)) return why
  return null
}
