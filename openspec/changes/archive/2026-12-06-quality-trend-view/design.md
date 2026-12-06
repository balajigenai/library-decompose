# Design

## Context

A quality run writes a timestamped JSON file per run (start time, options and one metrics record per JAR) plus a latest copy, and the baseline file holds the accepted metrics per JAR. The comparison logic that classifies a change as worse or better already exists. The results live on the developer's machine and are not served by the platform.

## Goals / Non-Goals

**Goals:** show direction over time at a glance; be honest about runs that are not comparable; reuse the existing comparison rules; stay local and static.

**Non-Goals:** new measures, storage changes, an in-app page.

## Decisions

- A command reads every timestamped run file in the results folder (not the latest copy), orders them by start time, optionally keeps only the most recent N, and writes a single HTML file next to them. The input and output paths can be changed by options.
- Aggregation per run: totals for classes, cleanly decompiled, failed and partial classes, compile errors, accepted repairs and fixes and run time; averages for compile rate and similarity taken over the JARs that have a value. A measure with no value in a run is a gap, never zero.
- Comparable runs: a run is compared only with the nearest earlier run made with the same options. The existing per-JAR comparison produces the worse or better verdicts, so the page and the regression gate agree.
- Page contents: headline tiles for the latest run with change against the previous comparable run and against the baseline; one line chart per measure with the baseline as a dashed reference line; a run table; a per-JAR table of latest, baseline and first-run values with a verdict. Runs with other options are drawn as hollow points and flagged in the table.
- Each chart is a single series in one hue and has a text summary and a matching table, so meaning never depends on colour. Verdicts use an arrow and a word as well as colour. Light and dark values are separate, validated colour sets that follow the viewer's preference.
- The page is plain HTML and inline SVG with native hover text: no scripts, no external fonts or images, all values escaped.
- Aggregation and page rendering are pure functions; only reading files and writing the page touch the disk, so both are unit-tested.

## Risks / Trade-offs

- Averages hide which JAR moved; the per-JAR table and the run table carry that detail.
- With one or two runs a trend says little; the page says how many runs it has and draws single points rather than inventing a line.
- Results from different machines or JAR sets in the same folder are mixed; the run table shows options and JAR counts so this is visible.

## Migration Plan

None. New files only; delete them to roll back.
