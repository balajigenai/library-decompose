# Tasks

## 1. Data

- [x] 1.1 Add the aggregation (per-run totals and averages with gaps, comparable-run pairing, baseline aggregate, per-JAR latest/baseline/first verdicts) as pure functions with unit tests, including runs with different options, missing values and a single run. Verify with `node --test scripts/quality/trend.test.mjs`.

## 2. Page

- [x] 2.1 Add the page renderer (tiles, line charts with baseline, run table, per-JAR table, light and dark values, table equivalents, escaping) and the command that reads the results and writes the page, with unit tests. Verify with `node --test scripts/quality/trend.test.mjs`, then render the page and check it in light and dark mode.

## 3. Documentation and verification

- [ ] 3.1 Document the command in `docs/QUALITY.md`; run the existing quality tool tests (`node --test scripts/quality/lib.test.mjs scripts/quality/run.test.mjs scripts/quality/trend.test.mjs`); generate the page from real results and record what it shows.
