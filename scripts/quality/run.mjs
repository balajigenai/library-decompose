// Quality run: upload every JAR of a folder to a RUNNING platform, wait for the jobs, turn their reports into numbers and compare
// them with quality/baseline.json. Exit code 1 when anything got worse, so it can gate a change.
//
//   node scripts/quality/run.mjs                              uses quality/corpus/jars, http://localhost:8080
//   node scripts/quality/run.mjs --jars D:\my-jars --api http://localhost:8080
//   node scripts/quality/run.mjs --update-baseline            accept the current numbers as the new baseline
//
// Only talks to the platform's own API; nothing leaves your machine.
import { mkdirSync, readFileSync, readdirSync, writeFileSync, existsSync } from 'node:fs';
import { basename, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { compareRun, metrics, table } from './lib.mjs';

const repo = resolve(fileURLToPath(new URL('../..', import.meta.url)));
const opt = parse(process.argv.slice(2));
const api = (opt.api ?? 'http://localhost:8080').replace(/\/$/, '') + '/api/v1/jobs';
const headers = { 'X-Owner-Id': opt.owner ?? 'quality-run' };
const jarDir = resolve(opt.jars ?? join(repo, 'quality/corpus/jars'));
const baselineFile = resolve(opt.baseline ?? join(repo, 'quality/baseline.json'));
const outDir = resolve(opt.out ?? join(repo, 'quality/results'));
const timeoutMs = Number(opt.timeout ?? 900) * 1000;
const pollMs = Number(opt.poll ?? 2000);
const TERMINAL = new Set(['COMPLETED', 'PARTIAL_SUCCESS', 'FAILED', 'CANCELLED']);

function parse(args) {
  const o = {};
  for (let i = 0; i < args.length; i++) {
    if (!args[i].startsWith('--')) continue;
    const k = args[i].slice(2), next = args[i + 1];
    if (next === undefined || next.startsWith('--')) o[k] = true; else { o[k] = next; i++; }
  }
  return o;
}

async function call(path, init) {
  let res;
  try { res = await fetch(path, { ...init, headers: { ...headers, ...(init?.headers ?? {}) } }); }
  catch (e) { throw new Error(`Cannot reach the platform at ${api} (${e.cause?.code ?? e.message}). Is the backend running?`); }
  return res;
}

async function report(id, name) {
  const res = await call(`${api}/${id}/${name}`);
  return res.ok ? res.json() : null;
}

async function runJar(file) {
  const form = new FormData();
  form.set('file', new Blob([readFileSync(file)]), basename(file));
  for (const [k, v] of Object.entries({
    decompilerStrategy: opt.strategy ?? 'AUTO', validationEnabled: 'true', fallbackEnabled: 'true', includeNestedJars: 'true',
    repair: opt['no-repair'] ? 'false' : 'true', licenseBasis: opt.basis ?? 'OWNED', approvalReference: opt.approval ?? 'QUALITY-CORPUS',
  })) form.set(k, v);
  const created = await call(api, { method: 'POST', body: form });
  if (!created.ok) throw new Error(`Upload of ${basename(file)} failed: HTTP ${created.status} ${(await created.text()).slice(0, 300)}`);
  const { jobId } = await created.json();
  const started = Date.now();
  let st;
  for (;;) {
    const res = await call(`${api}/${jobId}`);
    if (!res.ok) throw new Error(`Status of ${jobId} failed: HTTP ${res.status}`);
    st = await res.json();
    if (TERMINAL.has(st.status)) break;
    if (Date.now() - started > timeoutMs) throw new Error(`${jobId} (${basename(file)}) did not finish within ${timeoutMs / 1000}s (last stage ${st.currentStage})`);
    await new Promise(r => setTimeout(r, pollMs));
  }
  const [validation, decompilation, equivalence] = await Promise.all(['validation', 'decompilation', 'equivalence'].map(n => report(jobId, n)));
  const m = metrics({ status: st.status, validation, decompilation, equivalence });
  if (opt.delete) await call(`${api}/${jobId}`, { method: 'DELETE' });
  return { jobId, engine: st.decompilerEngine ?? null, seconds: Math.round((Date.now() - started) / 100) / 10, ...m };
}

async function main() {
  if (!existsSync(jarDir)) throw new Error(`No JAR folder at ${jarDir}. Run: node scripts/quality/build-corpus.mjs`);
  const jars = readdirSync(jarDir).filter(f => f.toLowerCase().endsWith('.jar')).sort();
  if (!jars.length) throw new Error(`No .jar files in ${jarDir}. Run: node scripts/quality/build-corpus.mjs`);
  const run = { startedAt: new Date().toISOString(), api: opt.api ?? 'http://localhost:8080', options: { strategy: opt.strategy ?? 'AUTO', repair: !opt['no-repair'] }, jars: {} };
  for (const j of jars) {
    process.stdout.write(`${j} ... `);
    run.jars[j.replace(/\.jar$/i, '')] = await runJar(join(jarDir, j));
    console.log(run.jars[j.replace(/\.jar$/i, '')].status);
  }
  console.log('\n' + table(run) + '\n');

  mkdirSync(outDir, { recursive: true });
  const stamp = run.startedAt.replace(/[:.]/g, '-');
  writeFileSync(join(outDir, `run-${stamp}.json`), JSON.stringify(run, null, 2));
  writeFileSync(join(outDir, 'latest.json'), JSON.stringify(run, null, 2));

  const baseline = existsSync(baselineFile) ? JSON.parse(readFileSync(baselineFile, 'utf8')) : null;
  if (!baseline) console.log('No baseline yet. Run again with --update-baseline to accept these numbers.');
  const cmp = compareRun(baseline, run);
  for (const [name, c] of Object.entries(cmp.jars)) {
    for (const r of c.regressions) console.log(`REGRESSION  ${name}: ${r}`);
    for (const r of c.improvements) console.log(`improved    ${name}: ${r}`);
  }
  for (const n of cmp.newJars) console.log(`new         ${n} (not in baseline)`);
  for (const n of cmp.missingJars) console.log(`REGRESSION  ${n}: in the baseline but not in this run`);

  if (opt['update-baseline']) {
    mkdirSync(join(baselineFile, '..'), { recursive: true });
    writeFileSync(baselineFile, JSON.stringify({ updatedAt: run.startedAt, jars: run.jars }, null, 2));
    console.log(`Baseline written: ${baselineFile}`);
    return 0;
  }
  console.log(cmp.regressed ? '\nRESULT: worse than baseline' : '\nRESULT: no regression');
  return cmp.regressed ? 1 : 0;
}

main().then(code => process.exit(code), e => { console.error('ERROR: ' + e.message); process.exit(2); });
