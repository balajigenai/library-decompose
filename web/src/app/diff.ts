export interface DiffLine { kind: 'same' | 'del' | 'add'; text: string; }

/** Line diff (longest common subsequence). Common head and tail are trimmed first; a very large middle is not diffed. */
export function diffLines(a: string[], b: string[]): DiffLine[] | null {
  let s = 0;
  while (s < a.length && s < b.length && a[s] === b[s]) s++;
  let ea = a.length, eb = b.length;
  while (ea > s && eb > s && a[ea - 1] === b[eb - 1]) { ea--; eb--; }
  const am = a.slice(s, ea), bm = b.slice(s, eb);
  const n = am.length, m = bm.length;
  if ((n + 1) * (m + 1) > 4_000_000) return null;
  const w = m + 1;
  const t = new Uint32Array((n + 1) * w);
  for (let i = n - 1; i >= 0; i--)
    for (let j = m - 1; j >= 0; j--)
      t[i * w + j] = am[i] === bm[j] ? t[(i + 1) * w + j + 1] + 1 : Math.max(t[(i + 1) * w + j], t[i * w + j + 1]);
  const out: DiffLine[] = a.slice(0, s).map(text => ({ kind: 'same', text }));
  let i = 0, j = 0;
  while (i < n && j < m) {
    if (am[i] === bm[j]) { out.push({ kind: 'same', text: am[i] }); i++; j++; }
    else if (t[(i + 1) * w + j] >= t[i * w + j + 1]) out.push({ kind: 'del', text: am[i++] });
    else out.push({ kind: 'add', text: bm[j++] });
  }
  while (i < n) out.push({ kind: 'del', text: am[i++] });
  while (j < m) out.push({ kind: 'add', text: bm[j++] });
  for (const text of a.slice(ea)) out.push({ kind: 'same', text });
  return out;
}

/** Keeps changed lines with `context` lines around them; longer unchanged runs become a single gap marker (text = number of lines skipped). */
export function withContext(d: DiffLine[], context = 3): (DiffLine | { kind: 'gap'; text: string })[] {
  const keep = new Array(d.length).fill(false);
  d.forEach((l, i) => { if (l.kind !== 'same') for (let k = Math.max(0, i - context); k <= Math.min(d.length - 1, i + context); k++) keep[k] = true; });
  const out: (DiffLine | { kind: 'gap'; text: string })[] = [];
  let skipped = 0;
  d.forEach((l, i) => {
    if (keep[i]) { if (skipped) { out.push({ kind: 'gap', text: String(skipped) }); skipped = 0; } out.push(l); } else skipped++;
  });
  if (skipped) out.push({ kind: 'gap', text: String(skipped) });
  return out;
}
