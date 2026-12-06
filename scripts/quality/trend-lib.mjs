// Pure functions for the quality trend page: aggregate runs, pair comparable runs, and render one self-contained HTML page.
// No I/O, so they are unit-tested. The page needs no network and no scripts; every value is escaped.
import { compareJar } from './lib.mjs';

const sum = xs => { const v = xs.filter(x => x != null); return v.length ? v.reduce((a, b) => a + b, 0) : null; };
const mean = xs => { const v = xs.filter(x => x != null); return v.length ? v.reduce((a, b) => a + b, 0) / v.length : null; };
const round = (n, d = 3) => (n == null ? null : Math.round(n * 10 ** d) / 10 ** d);

/** Runs made with other options (repair off, a forced engine) are not comparable with each other. */
export const optionsKey = run => `${run.options?.strategy ?? 'AUTO'}|${run.options?.repair === false ? 'norepair' : 'repair'}`;
export const optionsLabel = run => {
  const s = run.options?.strategy ?? 'AUTO', r = run.options?.repair === false;
  return [s !== 'AUTO' ? `engine ${s}` : null, r ? 'repair off' : null].filter(Boolean).join(', ') || 'default options';
};
const isDefault = run => optionsKey(run) === 'AUTO|repair';

/** One row of totals and averages for a set of per-JAR metrics. A measure nobody has is null (a gap), never 0. */
export function aggregate(jars) {
  const m = Object.values(jars ?? {});
  const classes = sum(m.map(j => j.classes)), ok = sum(m.map(j => j.decompiled));
  return {
    jars: m.length,
    classes,
    decompiled: ok,
    decompiledShare: classes ? round(ok / classes) : null,
    failedPartial: sum(m.map(j => (j.failed == null && j.partial == null ? null : (j.failed ?? 0) + (j.partial ?? 0)))),
    compileErrors: sum(m.map(j => j.compileErrors)),
    compileRate: round(mean(m.map(j => j.compileRate))),
    similarity: round(mean(m.map(j => j.similarity))),
    lowSimilarity: sum(m.map(j => j.lowSimilarity)),
    repairsAccepted: sum(m.map(j => j.repairsAccepted)),
    fixesAccepted: sum(m.map(j => j.fixesAccepted)),
    seconds: round(sum(m.map(j => j.seconds)), 1),
    statuses: m.reduce((acc, j) => { const s = j.status ?? 'UNKNOWN'; acc[s] = (acc[s] ?? 0) + 1; return acc; }, {}),
  };
}

/** The measures drawn as charts and tiles. better: 'up' | 'down' | null (neutral). */
export const MEASURES = [
  { key: 'compileRate', title: 'Compile rate', note: 'share of source files without compile errors, averaged over JARs', better: 'up', fmt: pct, eps: 0.005, unit: 'pts' },
  { key: 'similarity', title: 'Bytecode similarity', note: 'average similarity of rebuilt and original classes', better: 'up', fmt: v => v.toFixed(3), eps: 0.01, unit: '' },
  { key: 'compileErrors', title: 'Compile errors', note: 'total over all JARs', better: 'down', fmt: int, eps: 0, unit: '' },
  { key: 'decompiledShare', title: 'Cleanly decompiled', note: 'share of all classes decompiled without markers', better: 'up', fmt: pct, eps: 0.005, unit: 'pts' },
  { key: 'failedPartial', title: 'Failed + partial classes', note: 'total over all JARs', better: 'down', fmt: int, eps: 0, unit: '' },
  { key: 'seconds', title: 'Run time', note: 'seconds, total over all JARs', better: null, fmt: v => `${v.toFixed(1)} s`, eps: 0, unit: '' },
];
function pct(v) { return `${(v * 100).toFixed(1)}%`; }
function int(v) { return String(Math.round(v)); }

/** Direction of a change for a measure: 'better' | 'worse' | 'same' | 'n/a'. */
export function verdict(measure, from, to) {
  if (from == null || to == null) return 'n/a';
  const d = to - from;
  if (Math.abs(d) <= measure.eps) return 'same';
  if (!measure.better) return 'same';
  return (measure.better === 'up') === (d > 0) ? 'better' : 'worse';
}

/**
 * runs: parsed run files {startedAt, options, jars}. baseline: {updatedAt, jars} or null.
 * Each run gets its totals, the nearest earlier run with the same options (`previous`) and the number of regressions against it,
 * using the same per-JAR rules as the baseline gate.
 */
export function buildTrend(runs, baseline, { last } = {}) {
  let rs = [...runs].filter(r => r?.jars).sort((a, b) => String(a.startedAt).localeCompare(String(b.startedAt)));
  if (last && rs.length > last) rs = rs.slice(-last);
  const rows = rs.map((run, i) => {
    const prev = rs.slice(0, i).reverse().find(p => optionsKey(p) === optionsKey(run)) ?? null;
    let regressions = null, improvements = null;
    if (prev) {
      regressions = 0; improvements = 0;
      for (const [name, cur] of Object.entries(run.jars)) {
        if (!prev.jars[name]) continue;
        const c = compareJar(prev.jars[name], cur);
        regressions += c.regressions.length; improvements += c.improvements.length;
      }
      for (const name of Object.keys(prev.jars)) if (!(name in run.jars)) regressions += 1;
    }
    return { index: i, startedAt: run.startedAt, optionsKey: optionsKey(run), optionsLabel: optionsLabel(run), comparable: isDefault(run),
      agg: aggregate(run.jars), previousIndex: prev ? rs.indexOf(prev) : null, regressions, improvements };
  });
  const latest = rs.at(-1) ?? null;
  const first = rs.find(r => latest && optionsKey(r) === optionsKey(latest)) ?? null;
  const perJar = latest ? Object.entries(latest.jars).map(([name, cur]) => {
    const vs = (other) => { if (!other) return null; const c = compareJar(other, cur); return c.regressions.length ? 'worse' : c.improvements.length ? 'better' : 'same'; };
    const b = baseline?.jars?.[name] ?? null, f = first && first !== latest ? first.jars[name] ?? null : null;
    return { name, latest: cur, baseline: b, first: f, vsBaseline: vs(b), vsFirst: vs(f) };
  }) : [];
  return { rows, baselineAgg: baseline?.jars ? aggregate(baseline.jars) : null, baselineAt: baseline?.updatedAt ?? null, perJar, runCount: rows.length };
}

// ---------------------------------------------------------------------------------------------------- HTML

export const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const stamp = iso => esc(String(iso ?? '').replace('T', ' ').slice(0, 16));
const dash = '–';
const val = (m, v) => (v == null ? dash : m.fmt(v));

const CSS = `
:root{color-scheme:light dark;--surface:#fff;--page:#f9f9f9;--ink:#191919;--ink2:#666;--grid:#e7e7e7;--axis:#c2c2c2;--series:#257de0;--good:#006c10;--bad:#dc3c3d;--ring:rgba(11,11,11,.10)}
@media(prefers-color-scheme:dark){:root{--surface:#191919;--page:#0b0b0b;--ink:#efefef;--ink2:#9c9c9c;--grid:#303030;--axis:#474747;--series:#338ced;--good:#53c556;--bad:#eb6263;--ring:rgba(255,255,255,.10)}}
*{box-sizing:border-box}body{margin:0;padding:20px 16px 40px;background:var(--page);color:var(--ink);font:15px/1.5 system-ui,-apple-system,"Segoe UI",sans-serif}
main{max-width:1040px;margin:0 auto}h1{font-size:1.5rem;margin:0 0 4px}h2{font-size:1.1rem;margin:28px 0 8px}h3{font-size:.95rem;margin:0}
.muted{color:var(--ink2)}.small{font-size:.85rem}
.tiles{display:grid;grid-template-columns:repeat(auto-fit,minmax(210px,1fr));gap:12px}
.tile,.card{background:var(--surface);border:1px solid var(--ring);border-radius:10px;padding:12px 14px}
.tile b{display:block;font-size:1.7rem;line-height:1.2}.tile .lbl{color:var(--ink2);font-size:.85rem}.tile .d{font-size:.82rem;margin-top:4px}
.charts{display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:12px}
figure{margin:0}figcaption{margin-bottom:6px}svg{display:block;width:100%;height:auto}
svg text{fill:var(--ink2);font-size:11px}.grid{stroke:var(--grid);stroke-width:1}.axis{stroke:var(--axis);stroke-width:1}
.line{fill:none;stroke:var(--series);stroke-width:2;stroke-linejoin:round;stroke-linecap:round}
.dot{fill:var(--series);stroke:var(--surface);stroke-width:2}.dot.hollow{fill:var(--surface);stroke:var(--series);stroke-width:2}
.base{stroke:var(--ink2);stroke-width:1.5;stroke-dasharray:5 4}
.v-better{color:var(--good)}.v-worse{color:var(--bad)}.v-same,.v-na{color:var(--ink2)}.v-better,.v-worse{font-weight:600}
.wrap{overflow-x:auto}table{border-collapse:collapse;width:100%;font-size:.88rem;background:var(--surface)}
th,td{border:1px solid var(--grid);padding:5px 8px;text-align:left;vertical-align:top}th{font-weight:600;white-space:nowrap}td.n{text-align:right;font-variant-numeric:tabular-nums}td:first-child{white-space:nowrap}
.key{display:flex;gap:6px 18px;flex-wrap:wrap;margin:6px 0}.key span{display:inline-flex;align-items:center;gap:6px}.key svg{width:24px;height:10px;flex:none}
:focus-visible{outline:2px solid var(--series);outline-offset:2px}
details summary{cursor:pointer;margin-top:8px}
`;

const ARROW = { better: '▲ better', worse: '▼ worse', same: '● no change', 'n/a': 'n/a' };
const mark = v => `<span class="v-${v === 'n/a' ? 'na' : v}">${ARROW[v]}</span>`;

function delta(m, from, to) {
  if (from == null || to == null) return null;
  const d = to - from;
  if (m.unit === 'pts') return `${d >= 0 ? '+' : ''}${(d * 100).toFixed(1)} pts`;
  if (m.key === 'seconds') return `${d >= 0 ? '+' : ''}${d.toFixed(1)} s`;
  return `${d >= 0 ? '+' : ''}${m.key === 'similarity' ? d.toFixed(3) : Math.round(d)}`;
}

function chart(m, rows, baselineValue) {
  const W = 460, H = 190, L = 44, R = 12, T = 12, B = 34, pw = W - L - R, ph = H - T - B;
  const pts = rows.map(r => ({ r, v: r.agg[m.key] }));
  const vals = pts.map(p => p.v).filter(v => v != null).concat(baselineValue != null ? [baselineValue] : []);
  if (!vals.length) return `<figure class="card"><figcaption><h3>${esc(m.title)}</h3><span class="muted small">${esc(m.note)}</span></figcaption><p class="muted">No run measured this.</p></figure>`;
  let lo = Math.min(...vals), hi = Math.max(...vals);
  if (m.unit === 'pts' || m.key === 'similarity') { lo = Math.max(0, Math.min(lo, hi - 0.05)); hi = Math.min(1, Math.max(hi, lo + 0.05)); }
  else { lo = m.better === 'down' ? Math.min(0, lo) : lo; if (hi === lo) hi = lo + 1; }
  const pad = (hi - lo) * 0.08; if (m.unit !== 'pts' && m.key !== 'similarity') hi += pad;
  const x = i => L + (rows.length === 1 ? pw / 2 : (i / (rows.length - 1)) * pw);
  const y = v => T + ph - ((v - lo) / (hi - lo)) * ph;
  const ticks = [lo, (lo + hi) / 2, hi];
  let out = `<svg viewBox="0 0 ${W} ${H}" role="img" aria-label="${esc(m.title)} over ${rows.length} run${rows.length === 1 ? '' : 's'}">`;
  for (const t of ticks) out += `<line class="grid" x1="${L}" x2="${W - R}" y1="${y(t).toFixed(1)}" y2="${y(t).toFixed(1)}"/><text x="${L - 6}" y="${(y(t) + 4).toFixed(1)}" text-anchor="end">${esc(m.fmt(t))}</text>`;
  out += `<line class="axis" x1="${L}" x2="${W - R}" y1="${T + ph}" y2="${T + ph}"/>`;
  const every = Math.max(1, Math.ceil(rows.length / 6));
  rows.forEach((r, i) => { if (i % every === 0 || i === rows.length - 1) out += `<text x="${x(i).toFixed(1)}" y="${H - 12}" text-anchor="${rows.length > 1 && i === rows.length - 1 ? 'end' : i === 0 && rows.length > 1 ? 'start' : 'middle'}">${esc(String(r.startedAt).slice(5, 10))}</text>`; });
  if (baselineValue != null) out += `<line class="base" x1="${L}" x2="${W - R}" y1="${y(baselineValue).toFixed(1)}" y2="${y(baselineValue).toFixed(1)}"><title>Baseline ${esc(m.fmt(baselineValue))}</title></line>`;
  // line segments only between consecutive measured, same-option points: a gap or a change of options breaks the line
  let d = '';
  pts.forEach((p, i) => {
    const prev = pts[i - 1];
    if (p.v == null) return;
    const connect = prev && prev.v != null && prev.r.optionsKey === p.r.optionsKey;
    d += `${connect ? 'L' : 'M'}${x(i).toFixed(1)},${y(p.v).toFixed(1)} `;
  });
  if (d.includes('L')) out += `<path class="line" d="${d.trim()}"/>`;
  pts.forEach((p, i) => {
    if (p.v == null) return;
    out += `<circle class="dot${p.r.comparable ? '' : ' hollow'}" cx="${x(i).toFixed(1)}" cy="${y(p.v).toFixed(1)}" r="4.5"><title>${stamp(p.r.startedAt)}: ${esc(m.fmt(p.v))} (${esc(p.r.optionsLabel)})</title></circle>`;
  });
  out += '</svg>';
  const measured = pts.filter(p => p.v != null);
  const summary = `${measured.length} of ${rows.length} runs measured; latest ${val(m, measured.at(-1)?.v)}`;
  return `<figure class="card"><figcaption><h3>${esc(m.title)}</h3><span class="muted small">${esc(m.note)}</span></figcaption>${out}<p class="muted small">${esc(summary)}${baselineValue != null ? ` · dashed line = baseline ${esc(m.fmt(baselineValue))}` : ''}</p></figure>`;
}

function tile(m, trend) {
  const latest = trend.rows.at(-1), cur = latest.agg[m.key];
  const prev = latest.previousIndex != null ? trend.rows[latest.previousIndex].agg[m.key] : null;
  const base = trend.baselineAgg?.[m.key] ?? null;
  const line = (label, from) => {
    const dl = delta(m, from, cur);
    return dl == null ? `<div class="d muted">${label}: n/a</div>` : `<div class="d">${label}: ${esc(dl)} ${mark(verdict(m, from, cur))}</div>`;
  };
  return `<div class="tile"><span class="lbl">${esc(m.title)}</span><b>${esc(val(m, cur))}</b>${line('vs previous comparable run', prev)}${line('vs baseline', base)}</div>`;
}

/** The whole page as a string. `trend` comes from buildTrend. */
export function renderHtml(trend, { generatedAt = new Date().toISOString(), title = 'Reconstruction quality over time' } = {}) {
  const { rows } = trend;
  const latest = rows.at(-1);
  let b = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${esc(title)}</title><style>${CSS}</style></head><body><main>`;
  b += `<h1>${esc(title)}</h1><p class="muted">${trend.runCount} run${trend.runCount === 1 ? '' : 's'} from ${stamp(rows[0].startedAt)} to ${stamp(latest.startedAt)}`;
  b += trend.baselineAt ? `; baseline accepted ${stamp(trend.baselineAt)}` : '; no baseline yet';
  b += `. Generated ${stamp(generatedAt)} from local result files only.</p>`;
  if (trend.runCount < 3) b += `<p class="card small">Only ${trend.runCount} run${trend.runCount === 1 ? '' : 's'} so far, so there is not much of a trend yet. Points are shown as they are; nothing is estimated.</p>`;
  b += `<h2>Latest run</h2><div class="tiles">${MEASURES.slice(0, 4).map(m => tile(m, trend)).join('')}</div>`;
  b += `<h2>Over time</h2><div class="key small muted"><span><svg width="24" height="10" aria-hidden="true"><circle cx="12" cy="5" r="4.5" fill="var(--series)" stroke="var(--surface)" stroke-width="2"/></svg>run with default options</span>`
    + `<span><svg width="24" height="10" aria-hidden="true"><circle cx="12" cy="5" r="4.5" fill="var(--surface)" stroke="var(--series)" stroke-width="2"/></svg>run with other options (not compared with the rest)</span>`
    + `<span><svg width="24" height="10" aria-hidden="true"><line x1="0" x2="24" y1="5" y2="5" stroke="var(--ink2)" stroke-width="1.5" stroke-dasharray="5 4"/></svg>baseline</span></div>`;
  b += `<div class="charts">${MEASURES.map(m => chart(m, rows, trend.baselineAgg?.[m.key] ?? null)).join('')}</div>`;

  b += `<h2>Every run</h2><div class="wrap"><table><thead><tr><th>Started</th><th>Options</th><th>JARs</th>${MEASURES.map(m => `<th>${esc(m.title)}</th>`).join('')}<th>Repairs / fixes</th><th>Against previous comparable run</th></tr></thead><tbody>`;
  for (const r of [...rows].reverse()) {
    const verdictText = r.regressions == null ? '<span class="v-na">no earlier comparable run</span>'
      : r.regressions ? `<span class="v-worse">▼ ${r.regressions} regression${r.regressions === 1 ? '' : 's'}</span>` : r.improvements ? `<span class="v-better">▲ ${r.improvements} improvement${r.improvements === 1 ? '' : 's'}</span>` : '<span class="v-same">● no change</span>';
    b += `<tr><td>${stamp(r.startedAt)}</td><td>${esc(r.optionsLabel)}</td><td class="n">${r.agg.jars}</td>${MEASURES.map(m => `<td class="n">${esc(val(m, r.agg[m.key]))}</td>`).join('')}<td class="n">${esc(r.agg.repairsAccepted ?? dash)} / ${esc(r.agg.fixesAccepted ?? dash)}</td><td>${verdictText}</td></tr>`;
  }
  b += `</tbody></table></div>`;

  b += `<h2>Latest run by JAR</h2><p class="muted small">Verdicts use the same rules and tolerances as the baseline gate: status, decompiled/failed/partial classes, compile rate and errors, similarity. A JAR can also count as worse because a measurement the baseline had is missing now (similarity, for example, exists only when the whole project compiles).</p><div class="wrap"><table><thead><tr><th>JAR</th><th>Status</th><th>Decompiled</th><th>Compile errors</th><th>Similarity</th><th>Baseline errors / similarity</th><th>Against baseline</th><th>Against first run</th></tr></thead><tbody>`;
  for (const j of trend.perJar) {
    const c = j.latest, bs = j.baseline;
    b += `<tr><td>${esc(j.name)}</td><td>${esc(c.status)}</td><td class="n">${esc(c.decompiled ?? dash)} / ${esc(c.classes ?? dash)}</td><td class="n">${esc(c.compileErrors ?? dash)}</td><td class="n">${esc(c.similarity ?? dash)}</td>`
      + `<td class="n">${bs ? `${esc(bs.compileErrors ?? dash)} / ${esc(bs.similarity ?? dash)}` : dash}</td><td>${j.vsBaseline ? mark(j.vsBaseline) : '<span class="v-na">not in baseline</span>'}</td><td>${j.vsFirst ? mark(j.vsFirst) : '<span class="v-na">n/a</span>'}</td></tr>`;
  }
  b += `</tbody></table></div>`;
  b += `<details><summary>How to read this</summary><p class="small muted">Compile rate and errors say whether the code compiles, not whether it is right; a missing library looks like many errors. Similarity compares the structure of original and rebuilt bytecode and exists only when the whole project compiles. Averages hide which JAR moved, so use the tables. Runs with other options are drawn as hollow points and are only compared with each other.</p></details>`;
  return b + '</main></body></html>';
}
