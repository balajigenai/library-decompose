// Quality trend page: reads the stored quality runs and the baseline and writes ONE self-contained HTML page.
//
//   node scripts/quality/trend.mjs                       reads quality/results/run-*.json and quality/baseline.json
//   node scripts/quality/trend.mjs --last 20             only the 20 most recent runs
//   node scripts/quality/trend.mjs --results D:\r --baseline D:\b.json --out D:\trend.html
//
// Local files only; no network, nothing is uploaded.
import { existsSync, readdirSync, readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildTrend, renderHtml } from './trend-lib.mjs';

const repo = resolve(fileURLToPath(new URL('../..', import.meta.url)));
const opt = {};
const args = process.argv.slice(2);
for (let i = 0; i < args.length; i++) if (args[i].startsWith('--')) opt[args[i].slice(2)] = args[i + 1] && !args[i + 1].startsWith('--') ? args[++i] : true;

const resultsDir = resolve(opt.results ?? join(repo, 'quality/results'));
const baselineFile = resolve(opt.baseline ?? join(repo, 'quality/baseline.json'));
const outFile = resolve(opt.out ?? join(resultsDir, 'trend.html'));

function readJson(file) { try { return JSON.parse(readFileSync(file, 'utf8')); } catch (e) { console.error(`Skipped ${file}: ${e.message}`); return null; } }

const files = existsSync(resultsDir) ? readdirSync(resultsDir).filter(f => /^run-.*\.json$/.test(f)).sort() : [];
const runs = files.map(f => readJson(join(resultsDir, f))).filter(Boolean);
if (!runs.length) {
  console.error(`No quality runs in ${resultsDir}. Run: node scripts/quality/run.mjs`);
  process.exit(1);
}
const baseline = existsSync(baselineFile) ? readJson(baselineFile) : null;
const last = opt.last ? Number(opt.last) : undefined;
if (opt.last && !(last > 0)) { console.error('--last must be a positive number'); process.exit(2); }
const trend = buildTrend(runs, baseline, { last });
mkdirSync(dirname(outFile), { recursive: true });
writeFileSync(outFile, renderHtml(trend));
console.log(`Trend page written: ${outFile} (${trend.runCount} run${trend.runCount === 1 ? '' : 's'}${baseline ? ', with baseline' : ', no baseline'})`);
