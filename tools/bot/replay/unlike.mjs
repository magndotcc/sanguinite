// What of a recording cannot be asked of the running server, by name. Everything else is compared.
const RULES = [
  [/^(execute .* run )?random (value|roll) \S+$/, 'random: the level draws its own numbers'],
]
/// Why this command is not compared, or null.
export function unlike (run) {
  for (const [test, why] of RULES) if (test.test(run.text)) return why
  return null
}
