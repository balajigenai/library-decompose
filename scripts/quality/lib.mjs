// Pure functions: turn a finished job's reports into a few numbers, and compare two runs. No I/O, so they are unit-tested.

const STATUS_RANK = { FAILED: 0, CANCELLED: 0, PARTIAL_SUCCESS: 1, COMPLETED: 2 };

/** Numbers that describe one finished job. Missing reports give nulls, never made-up values. */
export function metrics({ status, validation, decompilation, equivalence }) {
  const v = validation ?? {}, d = decompilation ?? {}, eq = equivalence?.available ? equivalence.summary : null;
  const total = v.totalSourceFiles ?? d.classes ?? null;
  const errors = Array.isArray(v.compilerErrors) ? v.compilerErrors : [];
  const errorFiles = new Set(errors.map(e => e.file)).size;
  const built = v.buildStatus === 'SUCCESS';
  const checked = v.buildStatus && !['SKIPPED', 'SKIPPED_NO_SOURCES'].includes(v.buildStatus);
  return {
    status: status ?? null,
    classes: total,
    decompiled: d.success ?? null,
    partial: d.partial ?? null,
    failed: d.failed ?? null,
    buildStatus: v.buildStatus ?? null,
    compileErrors: checked ? errors.length : null,
    // when the build failed for a reason other than code errors (for example missing libraries) no file list exists, so no rate either
    compileRate: !checked || !total ? null : built ? 1 : errors.length ? round((total - errorFiles) / total) : null,
    missingPackages: v.missingPackages ? Object.keys(v.missingPackages).length : null,
    repairsAccepted: v.repairs?.accepted ?? 0,
    fixesAccepted: v.fixes?.accepted ?? 0,
    similarity: eq ? round(eq.averageScore) : null,
    lowSimilarity: eq ? eq.low : null,
    missingClasses: eq ? eq.missing : null,
  };
}

const round = n => Math.round(n * 1000) / 1000;

/**
 * Compare one jar's current metrics with its baseline. Returns {regressions, improvements}; each entry is a sentence.
 * A null on either side means "not measured", which is never counted as a change except when something that used to be measured is gone.
 */
export function compareJar(base, cur, tol = {}) {
  const t = { rate: 0.005, similarity: 0.01, ...tol };
  const regressions = [], improvements = [];
  const note = (worse, text) => (worse ? regressions : improvements).push(text);

  const rb = STATUS_RANK[base.status] ?? -1, rc = STATUS_RANK[cur.status] ?? -1;
  if (rc !== rb) note(rc < rb, `status ${base.status} -> ${cur.status}`);

  higherIsBetter('decompiled classes', base.decompiled, cur.decompiled, 0);
  lowerIsBetter('failed classes', base.failed, cur.failed, 0);
  lowerIsBetter('partial classes', base.partial, cur.partial, 0);
  higherIsBetter('compile rate', base.compileRate, cur.compileRate, t.rate);
  lowerIsBetter('compile errors', base.compileErrors, cur.compileErrors, 0);
  higherIsBetter('similarity', base.similarity, cur.similarity, t.similarity);
  lowerIsBetter('low-similarity classes', base.lowSimilarity, cur.lowSimilarity, 0);
  lowerIsBetter('missing classes', base.missingClasses, cur.missingClasses, 0);
  return { regressions, improvements };

  function higherIsBetter(name, b, c, eps) {
    if (b == null) return;
    if (c == null) return regressions.push(`${name}: was ${b}, now not measured`);
    if (c < b - eps) note(true, `${name} ${b} -> ${c}`); else if (c > b + eps) note(false, `${name} ${b} -> ${c}`);
  }
  function lowerIsBetter(name, b, c, eps) {
    if (b == null) return;
    if (c == null) return regressions.push(`${name}: was ${b}, now not measured`);
    if (c > b + eps) note(true, `${name} ${b} -> ${c}`); else if (c < b - eps) note(false, `${name} ${b} -> ${c}`);
  }
}

/** Compare a whole run with a baseline file {jars:{name:metrics}}. */
export function compareRun(baseline, run, tol) {
  const out = { jars: {}, newJars: [], missingJars: [], regressed: false };
  for (const [name, cur] of Object.entries(run.jars)) {
    const base = baseline?.jars?.[name];
    if (!base) { out.newJars.push(name); continue; }
    out.jars[name] = compareJar(base, cur, tol);
    if (out.jars[name].regressions.length) out.regressed = true;
  }
  for (const name of Object.keys(baseline?.jars ?? {})) if (!(name in run.jars)) { out.missingJars.push(name); out.regressed = true; }
  return out;
}

export function table(run) {
  const cols = ['jar', 'status', 'classes', 'ok', 'partial', 'failed', 'build', 'errors', 'compile%', 'similarity', 'low', 'repair', 'fix'];
  const rows = Object.entries(run.jars).map(([n, m]) => [n, m.status, m.classes, m.decompiled, m.partial, m.failed, m.buildStatus, m.compileErrors,
    m.compileRate == null ? '-' : Math.round(m.compileRate * 100), m.similarity ?? '-', m.lowSimilarity ?? '-', m.repairsAccepted, m.fixesAccepted]
    .map(x => (x == null ? '-' : String(x))));
  const w = cols.map((c, i) => Math.max(c.length, ...rows.map(r => r[i].length)));
  const line = r => r.map((x, i) => x.padEnd(w[i])).join('  ');
  return [line(cols), line(w.map(n => '-'.repeat(n))), ...rows.map(line)].join('\n');
}
