// Runs run.mjs against a tiny fake platform to check upload, polling, metrics, baseline handling and exit codes.
import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { mkdtempSync, writeFileSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { spawn } from 'node:child_process';
import { mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const script = fileURLToPath(new URL('./run.mjs', import.meta.url));

function fakePlatform(errorsForB) {
  let n = 0;
  const jobs = {};
  const server = http.createServer((q, r) => {
    const send = (c, b) => { r.writeHead(c, { 'Content-Type': 'application/json' }); r.end(JSON.stringify(b)); };
    const u = q.url.split('?')[0];
    if (q.method === 'POST' && u === '/api/v1/jobs') {
      const chunks = [];
      q.on('data', d => chunks.push(d));
      q.on('end', () => {
        const body = Buffer.concat(chunks).toString('latin1');
        const name = /filename="([^"]+)"/.exec(body)?.[1] ?? 'x.jar';
        const id = `JOB-${++n}`; jobs[id] = { name, polls: 0 };
        send(202, { jobId: id, status: 'QUEUED' });
      });
      return;
    }
    const m = /^\/api\/v1\/jobs\/(JOB-\d+)(?:\/(\w+))?$/.exec(u);
    if (!m) return send(404, {});
    const job = jobs[m[1]];
    if (!m[2]) { job.polls++; return send(200, { jobId: m[1], status: job.polls < 2 ? 'VALIDATING' : 'COMPLETED', currentStage: 'VALIDATING', decompilerEngine: 'VINEFLOWER' }); }
    const bad = job.name.startsWith('b') && errorsForB;
    if (m[2] === 'validation') return send(200, { buildStatus: bad ? 'COMPILATION' : 'SUCCESS', totalSourceFiles: 4, compilerErrors: bad ? [{ file: 'a.java' }] : [] });
    if (m[2] === 'decompilation') return send(200, { classes: 4, success: 4, partial: 0, failed: 0 });
    if (m[2] === 'equivalence') return send(200, bad ? { available: false } : { available: true, summary: { averageScore: 0.97, low: 0, missing: 0 } });
    send(404, {});
  });
  return new Promise(res => server.listen(0, () => res(server)));
}

// async on purpose: the fake platform lives in this process and must keep serving while the script runs
function run(dir, port, ...extra) {
  return new Promise(res => {
    const p = spawn('node', [script, '--api', `http://127.0.0.1:${port}`, '--jars', join(dir, 'jars'), '--baseline', join(dir, 'baseline.json'),
      '--out', join(dir, 'out'), '--poll', '20', ...extra]);
    let stdout = '', stderr = '';
    p.stdout.on('data', d => (stdout += d)); p.stderr.on('data', d => (stderr += d));
    p.on('close', status => res({ status, stdout, stderr }));
  });
}

test('baseline lifecycle: create, pass, then regress', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'qrun-'));
  const jars = join(dir, 'jars');
  mkdirSync(jars);
  writeFileSync(join(jars, 'a.jar'), 'x'); writeFileSync(join(jars, 'b.jar'), 'y');

  let server = await fakePlatform(false);
  try {
    let r = await run(dir, server.address().port, '--update-baseline');
    assert.equal(r.status, 0, r.stdout + r.stderr);
    const base = JSON.parse(readFileSync(join(dir, 'baseline.json'), 'utf8'));
    assert.equal(base.jars.a.similarity, 0.97);
    assert.equal(base.jars.b.compileRate, 1);

    r = await run(dir, server.address().port);
    assert.equal(r.status, 0, r.stdout + r.stderr);
    assert.match(r.stdout, /no regression/);
  } finally { server.close(); }

  server = await fakePlatform(true);
  try {
    const r = await run(dir, server.address().port);
    assert.equal(r.status, 1, r.stdout + r.stderr);
    assert.match(r.stdout, /REGRESSION\s+b: /);
    assert.match(r.stdout, /worse than baseline/);
  } finally { server.close(); }
});

test('unreachable platform gives a clear error and exit code 2', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'qrun-'));
  const jars = join(dir, 'jars');
  mkdirSync(jars, { recursive: true });
  writeFileSync(join(jars, 'a.jar'), 'x');
  const r = await run(dir, 1);
  assert.equal(r.status, 2);
  assert.match(r.stderr, /Cannot reach the platform/);
});
