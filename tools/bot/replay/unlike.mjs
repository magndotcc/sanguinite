// What of a recording cannot be asked of the running server, by name. Everything else is compared.
const RULES = [
  [/^(execute .* run )?random (value|roll) \S+$/, 'random: the level draws its own numbers'],
  [/(^|run )stopwatch query/, 'stopwatch query: the time that really passed'],
  [/(^|run )tick (step|sprint) stop/, 'tick step stop, tick sprint stop: here the ticks asked for are over by then'],
  [/(^|run )(op|deop|whitelist (add|remove)|ban|pardon) Nobody/, 'op, deop, whitelist, ban of a name nobody has: a server in offline mode makes a player of any name, the recording refuses'],
  [/(^|run )tick query/, 'tick query: how long this server takes'],
  [/in (minecraft:)?the_(nether|end) run forceload/, 'forceload in the nether and the end: the setup keeps chunks loaded there'],
]
/// Commands after which the two worlds go apart for good. The scenes have them last.
const ENDINGS = [
  [/@r\b|sort=random|(^|run )spreadplayers/, 'after a random choice'],
  [/(^|run )(kick|ban|ban-ip|stop|transfer)\b/, 'after players were thrown out: in the recording they stay'],
  [/(^|run )(kill|damage)\b/, 'after somebody was hurt: in the recording nobody dies'],
]
/// Why this command is not compared, or null.
export function unlike (run) {
  for (const [test, why] of RULES) if (test.test(run.text)) return why
  if (ENDINGS[0][0].test(run.text)) return 'a random choice'
  return null
}
/// Why nothing after this command can be compared, or null.
export function ending (run) {
  if (/(^|run )(kill|damage) @[en]\[[^\]]*type=(?!player)/.test(run.text)) return null
  for (const [test, why] of ENDINGS) if (test.test(run.text)) return why
  return null
}
