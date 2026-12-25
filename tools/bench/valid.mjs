// A result in which a player was lost or never got all chunks says nothing about speed: the server had fewer players to
// serve than the result claims (24 December 2026: 356 of 500 were thrown out, and the tick looked five times as fast).
// Such a result keeps its numbers only under `refused`, so that no table and no script can take them for a measurement.
export function checked (r) {
  if (r.broke || r.skipped || !(r.failed > 0 || r.unfinished)) return r
  const { what, name, run, bots, mode, stolenPercent, ...numbers } = r
  const why = r.failed > 0 ? `${r.failed} of ${bots ?? 1} players failed${r.why?.length ? ` (${r.why.join('; ')})` : ''}` : `not all players got their chunks, the last one ${r.fewestChunks ?? 'none'}`
  return { what, name, run, bots, mode, stolenPercent, broke: `REFUSED, no measurement: ${why}`, refused: numbers }
}
