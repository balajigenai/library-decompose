// Builds one JAR per module folder under quality/corpus/ (javac + jar from the JDK on PATH). Output: quality/corpus/jars/<module>.jar
// The sources are known, so a JAR here is a known-answer test: whatever the platform produces can be judged against code you can read.
import { execFileSync } from 'node:child_process';
import { mkdirSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { join, resolve, relative } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(fileURLToPath(new URL('../../quality/corpus', import.meta.url)));
const outDir = join(root, 'jars');
const release = process.env.CORPUS_RELEASE ?? '17';

function javaFiles(dir) {
  return readdirSync(dir, { withFileTypes: true }).flatMap(e =>
    e.isDirectory() ? javaFiles(join(dir, e.name)) : e.name.endsWith('.java') ? [join(dir, e.name)] : []);
}

mkdirSync(outDir, { recursive: true });
for (const e of readdirSync(root, { withFileTypes: true })) {
  if (!e.isDirectory() || e.name === 'jars') continue;
  const src = join(root, e.name), classes = join(root, '.build', e.name);
  rmSync(classes, { recursive: true, force: true });
  mkdirSync(classes, { recursive: true });
  const files = javaFiles(src);
  if (!files.length) continue;
  // -g keeps line numbers and local variable names, like a normal build; the point is a realistic JAR, not a stripped one
  execFileSync('javac', ['--release', release, '-g', '-d', classes, ...files], { stdio: 'inherit' });
  const jar = join(outDir, `${e.name}.jar`);
  rmSync(jar, { force: true });
  execFileSync('jar', ['--create', '--file', jar, '-C', classes, '.'], { stdio: 'inherit' });
  console.log(`${relative(process.cwd(), jar)}  (${files.length} sources, ${(statSync(jar).size / 1024).toFixed(1)} KB)`);
}
rmSync(join(root, '.build'), { recursive: true, force: true });
writeFileSync(join(outDir, '.gitkeep'), '');
