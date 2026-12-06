import test from 'node:test';
import assert from 'node:assert/strict';
import { compareJar, compareRun, metrics, table } from './lib.mjs';

const good = {
  status: 'COMPLETED',
  validation: { buildStatus: 'SUCCESS', totalSourceFiles: 10, compilerErrors: [], repairs: { accepted: 1 } },
  decompilation: { classes: 10, success: 10, partial: 0, failed: 0 },
  equivalence: { available: true, summary: { averageScore: 0.9876, low: 0, missing: 0 } },
};

test('metrics of a clean job', () => {
  const m = metrics(good);
  assert.equal(m.compileRate, 1);
  assert.equal(m.compileErrors, 0);
  assert.equal(m.similarity, 0.988);
  assert.equal(m.repairsAccepted, 1);
  assert.equal(m.fixesAccepted, 0);
});

test('compile rate counts files with errors, not errors', () => {
  const m = metrics({ ...good, status: 'PARTIAL_SUCCESS', equivalence: { available: false },
    validation: { buildStatus: 'COMPILATION', totalSourceFiles: 10, compilerErrors: [{ file: 'a' }, { file: 'a' }, { file: 'b' }] } });
  assert.equal(m.compileRate, 0.8);
  assert.equal(m.compileErrors, 3);
  assert.equal(m.similarity, null);
});

test('unmeasured values stay null', () => {
  const m = metrics({ status: 'FAILED', validation: { buildStatus: 'SKIPPED_NO_SOURCES' }, decompilation: {} });
  assert.equal(m.compileRate, null);
  assert.equal(m.compileErrors, null);
  assert.equal(m.classes, null);
});

test('regressions and improvements are told apart', () => {
  const base = metrics(good);
  const worse = { ...base, status: 'PARTIAL_SUCCESS', compileRate: 0.9, compileErrors: 4, similarity: 0.9, lowSimilarity: 2, failed: 1 };
  const r = compareJar(base, worse);
  assert.ok(r.regressions.length >= 5, r.regressions.join('; '));
  assert.equal(r.improvements.length, 0);
  const better = compareJar(worse, base);
  assert.equal(better.regressions.length, 0);
  assert.ok(better.improvements.length >= 5);
});

test('tolerance absorbs tiny noise', () => {
  const base = metrics(good);
  const r = compareJar(base, { ...base, similarity: base.similarity - 0.005, compileRate: base.compileRate - 0.002 });
  assert.deepEqual(r, { regressions: [], improvements: [] });
});

test('a measurement that disappeared is a regression', () => {
  const base = metrics(good);
  const r = compareJar(base, { ...base, similarity: null });
  assert.equal(r.regressions.length, 1);
  assert.match(r.regressions[0], /not measured/);
});

test('whole run: new, missing and regressed jars', () => {
  const base = { jars: { a: metrics(good), gone: metrics(good) } };
  const run = { jars: { a: { ...metrics(good), compileErrors: 2 }, fresh: metrics(good) } };
  const c = compareRun(base, run);
  assert.equal(c.regressed, true);
  assert.deepEqual(c.newJars, ['fresh']);
  assert.deepEqual(c.missingJars, ['gone']);
  assert.equal(compareRun(base, { jars: { a: metrics(good), gone: metrics(good) } }).regressed, false);
  assert.equal(compareRun(null, { jars: { a: metrics(good) } }).regressed, false);
});

test('table prints one row per jar', () => {
  const t = table({ jars: { a: metrics(good) } });
  assert.equal(t.split('\n').length, 3);
  assert.match(t, /COMPLETED/);
});
