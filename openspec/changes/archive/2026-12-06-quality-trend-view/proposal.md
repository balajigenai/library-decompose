# Proposal

## Why

The quality loop compares each run with one baseline and prints a table. Nothing shows whether quality is rising or falling over many runs, or which change moved a number, so slow decline between baseline updates is easy to miss and improvements are hard to show.

## What Changes

- A new command reads the stored quality runs and the baseline and writes one self-contained HTML page showing quality over time: headline tiles, one line chart per measure, a table of every run, and a per-JAR comparison of the latest run with the baseline and the first run.
- Runs made with different options (repair off, a forced decompiler engine) are marked and are never compared with runs made with other options.
- Every chart has a table equivalent, works in light and dark mode, and needs no network and no scripts.
- The loop's documentation describes the command.

Out of scope: changing how runs are measured or stored, changing the baseline or the regression gate, an in-app page in the web UI, charts for individual classes, and any upload or sharing of results.

## Capabilities

### New Capabilities

- `quality-loop`: reporting of quality results over time.

### Modified Capabilities

None.

## Impact

- New scripts and their tests under the quality tooling folder; no change to the platform, API, database or web UI.
- Reads only the local results folder and baseline; writes one HTML file next to the results.
- Verification: unit tests for the aggregation and the page, a rendered check in light and dark mode, and a run against real results.
