# Quality loop

Goal: every change to the reconstruction pipeline is judged by numbers, not by eye. Three layers, cheapest first.

## 1. Known-answer corpus
`quality/corpus/<module>/` holds Java sources that are hard for decompilers (generics, string/enum `switch`, labeled loops,
try-with-resources, inner/anonymous/local classes, records, sealed types, lambdas, streams). Because the sources are known you can
read what the platform produced and judge it against the original.

    node scripts/quality/build-corpus.mjs        # needs a JDK on PATH; writes quality/corpus/jars/<module>.jar

Add a module by adding a folder with `.java` files. Add your own vendor-style JARs to any folder you point `--jars` at
(do not commit licensed JARs).

## 2. Quality run against a running platform
Start the backend and worker, then:

    node scripts/quality/run.mjs                      # corpus JARs, http://localhost:8080, owner "quality-run"
    node scripts/quality/run.mjs --jars D:\jars       # any folder of JARs
    node scripts/quality/run.mjs --no-repair          # see what the repair passes add
    node scripts/quality/run.mjs --strategy CFR       # compare engines on the same JARs

It uploads each JAR, waits for the job, reads `validation`, `decompilation` and `equivalence` reports and prints one row per JAR:
classes decompiled, partial/failed, build status, compile errors, share of files that compile, average bytecode similarity,
low-similarity classes, accepted repairs and source fixes. Results go to `quality/results/` (`latest.json` and a timestamped copy).
It only talks to the platform's own API.

## 3. Baseline and regression gate
    node scripts/quality/run.mjs --update-baseline    # accept the current numbers (do this only when you have looked at them)
    node scripts/quality/run.mjs                      # later: exit code 1 if anything got worse

Worse means: job status dropped, fewer classes decompiled, more failed/partial classes, lower compile rate (tolerance 0.5 %),
more compile errors, lower similarity (tolerance 0.01), more low-similarity classes or missing classes, a JAR that vanished from
the run, or a measurement that used to exist and is gone. Improvements are listed too. Commit `quality/baseline.json` with the
change that caused it, so the history shows why numbers moved.

## How to read the numbers
* **Compile rate / errors** say whether the code compiles, not whether it is right. A missing library looks like many errors:
  check `missingPackages` in the Validation tab before blaming the decompiler.
* **Similarity** is a structure-and-behaviour fingerprint of the original and rebuilt bytecode. It exists only when the whole
  project compiles. Treat low scores as "review this class", not as proof of a bug.
* Neither proves behaviour. For JARs that matter, write characterization tests against the original JAR and run them against
  the rebuilt one.

## Quality trend

`node scripts/quality/trend.mjs` reads every `quality/results/run-*.json` and `quality/baseline.json` and writes one static page, `quality/results/trend.html` (no scripts, no network; light and dark).

Options: `--results <dir>`, `--baseline <file>`, `--out <file>`, `--last <N>` (only the newest N runs).

The page shows tiles for the latest run (against the previous comparable run and against the baseline), six line charts (compile rate, bytecode similarity, compile errors, cleanly decompiled share, failed + partial classes, run time) with the baseline as a dashed line, a table of every run, and a per-JAR table with verdicts that use the same rules as the baseline gate. A hollow point is a run made with other options (for example repair off); it is not compared with the others. Missing measurements are gaps, never zeros. Exit code 1 means there are no runs yet.

## Self-tests of the tooling
    node --test scripts/quality/lib.test.mjs scripts/quality/run.test.mjs

## Reference point
Recompiling the corpus sources with a different `javac` target (17 vs 21) scores 0.999 average similarity with 12 of 13 classes identical,
so that is what "as good as a real recompile" looks like on this corpus. Decompiled-and-rebuilt output will score lower; the baseline
records by how much.
