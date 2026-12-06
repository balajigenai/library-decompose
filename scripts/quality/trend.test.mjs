import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, writeFileSync, readFileSync, existsSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { aggregate, buildTrend, esc, optionsKey, renderHtml, verdict, MEASURES } from './trend-lib.mjs';

const jar = (o = {}) => ({ status: 'COMPLETED', classes: 10, decompiled: 10, partial: 0, failed: 0, buildStatus: 'SUCCESS', compileErrors: 0, compileRate: 1,
  similarity: 0.98, lowSimilarity: 0, repairsAccepted: 0, fixesAccepted: 0, seconds: 5, ...o });
const run = (startedAt, jars, options = { strategy: 'AUTO', repair: true }) => ({ startedAt, api: 'x', options, jars });

test('aggregate totals, averages and gaps', () => {
  const a = aggregate({ A: jar({ classes: 10, decompiled: 8, failed: 1, partial: 1, compileErrors: 4, compileRate: 0.6, similarity: null }), B: jar({ classes: 10, decompiled: 10, compileRate: 1, similarity: 0.9, compileErrors: 0 }) });
  assert.equal(a.jars, 2);
  assert.equal(a.classes, 20);
  assert.equal(a.decompiledShare, 0.9);
  assert.equal(a.failedPartial, 2);
  assert.equal(a.compileErrors, 4);
  assert.equal(a.compileRate, 0.8);
  assert.equal(a.similarity, 0.9);                   // the JAR without similarity is skipped, not counted as 0
});

test('a measure nobody has is a gap, not zero', () => {
  const a = aggregate({ A: jar({ similarity: null, lowSimilarity: null, compileErrors: null, compileRate: null }) });
  assert.equal(a.similarity, null);
  assert.equal(a.compileErrors, null);
  assert.equal(a.compileRate, null);
  assert.equal(aggregate({}).classes, null);
});

test('verdict follows the direction of each measure and its tolerance', () => {
  const m = k => MEASURES.find(x => x.key === k);
  assert.equal(verdict(m('compileErrors'), 5, 2), 'better');
  assert.equal(verdict(m('compileErrors'), 2, 5), 'worse');
  assert.equal(verdict(m('similarity'), 0.9, 0.905), 'same');
  assert.equal(verdict(m('similarity'), 0.9, 0.95), 'better');
  assert.equal(verdict(m('seconds'), 5, 50), 'same');            // neutral measure
  assert.equal(verdict(m('similarity'), null, 0.9), 'n/a');
});

test('runs are ordered by start time and compared only with the nearest earlier run with the same options', () => {
  const runs = [
    run('2026-12-03T10:00:00Z', { A: jar({ compileErrors: 0 }) }),
    run('2026-12-01T10:00:00Z', { A: jar({ compileErrors: 5 }) }),
    run('2026-12-02T10:00:00Z', { A: jar({ compileErrors: 9, status: 'PARTIAL_SUCCESS' }) }, { strategy: 'AUTO', repair: false }),
  ];
  const t = buildTrend(runs, null);
  assert.deepEqual(t.rows.map(r => r.startedAt.slice(0, 10)), ['2026-12-01', '2026-12-02', '2026-12-03']);
  assert.equal(t.rows[0].previousIndex, null);
  assert.equal(t.rows[1].previousIndex, null);        // no earlier run with repair off
  assert.equal(t.rows[2].previousIndex, 0);           // skips the repair-off run
  assert.ok(t.rows[2].improvements > 0);
  assert.equal(t.rows[2].regressions, 0);
  assert.equal(t.rows[1].comparable, false);
  assert.equal(t.rows[1].optionsLabel, 'repair off');
});

test('a regression against the previous comparable run is counted, including a vanished JAR', () => {
  const t = buildTrend([
    run('2026-12-01T10:00:00Z', { A: jar(), B: jar() }),
    run('2026-12-02T10:00:00Z', { A: jar({ compileErrors: 3, compileRate: 0.7 }) }),
  ], null);
  assert.ok(t.rows[1].regressions >= 2);              // worse numbers on A, B missing
});

test('--last keeps the most recent runs', () => {
  const runs = [1, 2, 3, 4].map(d => run(`2026-12-0${d}T10:00:00Z`, { A: jar() }));
  const t = buildTrend(runs, null, { last: 2 });
  assert.equal(t.runCount, 2);
  assert.equal(t.rows[0].startedAt.slice(0, 10), '2026-12-03');
});

test('per-JAR verdicts agree with the baseline gate rules', () => {
  const baseline = { updatedAt: '2026-11-30T00:00:00Z', jars: { A: jar({ compileErrors: 1 }), B: jar() } };
  const t = buildTrend([
    run('2026-12-01T10:00:00Z', { A: jar({ compileErrors: 1 }), B: jar() }),
    run('2026-12-02T10:00:00Z', { A: jar({ compileErrors: 4 }), B: jar(), C: jar() }),
  ], baseline);
  const by = Object.fromEntries(t.perJar.map(j => [j.name, j]));
  assert.equal(by.A.vsBaseline, 'worse');
  assert.equal(by.B.vsBaseline, 'same');
  assert.equal(by.C.vsBaseline, null);                // not in the baseline
  assert.equal(by.A.vsFirst, 'worse');
  assert.ok(t.baselineAgg);
});

test('page: tiles, charts, tables and baseline line for several runs', () => {
  const runs = [1, 2, 3].map(d => run(`2026-12-0${d}T10:00:00Z`, { 'Lib&Co': jar({ compileErrors: 5 - d, compileRate: 0.8 + d / 20 }) }));
  const html = renderHtml(buildTrend(runs, { updatedAt: '2026-11-30T00:00:00Z', jars: { 'Lib&Co': jar() } }), { generatedAt: '2026-12-06T10:00:00Z' });
  assert.ok(html.startsWith('<!doctype html>'));
  for (const s of ['Latest run', 'Over time', 'Every run', 'Latest run by JAR', 'Compile rate', 'Bytecode similarity', 'Lib&amp;Co', 'class="base"', 'role="img"', 'prefers-color-scheme:dark', '▲ better']) assert.ok(html.includes(s), s);
  assert.equal((html.match(/<svg viewBox/g) ?? []).length, MEASURES.length);
  assert.ok(html.includes('3 runs'));
  assert.ok(!html.includes('Only 3 runs'));
});

test('page: one run says so and draws single points without a line', () => {
  const html = renderHtml(buildTrend([run('2026-12-01T10:00:00Z', { A: jar() })], null));
  assert.ok(html.includes('Only 1 run so far'));
  assert.ok(html.includes('no baseline yet'));
  assert.ok(!html.includes('class="line"'));
  assert.ok(html.includes('class="dot"'));
});

test('page: a gap is not drawn as zero and runs with other options are hollow and break the line', () => {
  const runs = [
    run('2026-12-01T10:00:00Z', { A: jar({ similarity: null }) }),
    run('2026-12-02T10:00:00Z', { A: jar() }, { strategy: 'AUTO', repair: false }),
    run('2026-12-03T10:00:00Z', { A: jar() }),
    run('2026-12-04T10:00:00Z', { A: jar({ similarity: 0.95 }) }),
  ];
  const html = renderHtml(buildTrend(runs, null));
  assert.ok(html.includes('class="dot hollow"'));
  assert.ok(html.includes('3 of 4 runs measured'));   // similarity: first run is a gap
  assert.ok(html.includes('repair off'));
});

test('page escapes hostile names and loads nothing from the network', () => {
  const html = renderHtml(buildTrend([run('2026-12-01T10:00:00Z', { '<img src=x onerror=alert(1)>': jar() })], null));
  assert.ok(!html.includes('<img'));
  assert.ok(html.includes('&lt;img src=x onerror=alert(1)&gt;'));
  assert.ok(!/<script|https?:\/\/|<link|@import|url\(/i.test(html));
  assert.equal(esc(`<>&"'`), '&lt;&gt;&amp;&quot;&#39;');
});

test('page: nothing depends on colour alone', () => {
  const html = renderHtml(buildTrend([
    run('2026-12-01T10:00:00Z', { A: jar({ compileErrors: 0 }) }),
    run('2026-12-02T10:00:00Z', { A: jar({ compileErrors: 6 }) }),
  ], null));
  assert.ok(html.includes('▼ worse'));
  assert.ok(html.includes('<table'));
  assert.ok(html.includes('<title>'));                // native hover text on the points
});

test('optionsKey treats missing options as the defaults', () => {
  assert.equal(optionsKey({ jars: {} }), optionsKey({ options: { strategy: 'AUTO', repair: true }, jars: {} }));
  assert.notEqual(optionsKey({ options: { strategy: 'CFR' }, jars: {} }), optionsKey({ jars: {} }));
});

test('command: writes the page from result files; fails clearly without runs; stays offline', () => {
  const dir = mkdtempSync(join(tmpdir(), 'trend-'));
  const script = fileURLToPath(new URL('./trend.mjs', import.meta.url));
  const empty = spawnSync(process.execPath, [script, '--results', dir, '--baseline', join(dir, 'none.json'), '--out', join(dir, 'out.html')], { encoding: 'utf8' });
  assert.equal(empty.status, 1);
  assert.match(empty.stderr, /No quality runs/);
  assert.ok(!existsSync(join(dir, 'out.html')));

  writeFileSync(join(dir, 'run-2026-12-01T10-00-00-000Z.json'), JSON.stringify(run('2026-12-01T10:00:00Z', { A: jar() })));
  writeFileSync(join(dir, 'run-2026-12-02T10-00-00-000Z.json'), JSON.stringify(run('2026-12-02T10:00:00Z', { A: jar({ compileErrors: 2 }) })));
  writeFileSync(join(dir, 'latest.json'), JSON.stringify(run('2026-12-02T10:00:00Z', { A: jar() })));   // must not be counted twice
  writeFileSync(join(dir, 'run-broken.json'), '{ not json');
  const ok = spawnSync(process.execPath, [script, '--results', dir, '--baseline', join(dir, 'none.json'), '--out', join(dir, 'out.html')], { encoding: 'utf8' });
  assert.equal(ok.status, 0, ok.stderr);
  assert.match(ok.stdout, /2 runs/);
  assert.match(ok.stderr, /Skipped .*run-broken/);
  assert.ok(readFileSync(join(dir, 'out.html'), 'utf8').includes('2 runs'));

  const bad = spawnSync(process.execPath, [script, '--results', dir, '--last', '0'], { encoding: 'utf8' });
  assert.equal(bad.status, 2);
});
