// What of a recording cannot be asked of the running server, by name. Everything else is compared.
const RULES = [
  [/(^|run )stopwatch query/, 'stopwatch query: the time that really passed'],
  [/(^|run )tick (step|sprint) stop/, 'tick step stop, tick sprint stop: here the ticks asked for are over by then'],
  [/(^|run )(op|deop|whitelist (add|remove)|ban|pardon) Nobody/, 'op, deop, whitelist, ban of a name nobody has: a server in offline mode makes a player of any name, the recording refuses'],
  [/(^|run )tick query/, 'tick query: how long this server takes'],
  [/in (minecraft:)?the_(nether|end) run forceload/, 'forceload in the nether and the end: the setup keeps chunks loaded there'],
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
