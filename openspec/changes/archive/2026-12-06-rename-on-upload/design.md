## Decisions
- The mapping is a file in the job folder, not a database column: no schema change, and it survives a rerun (the pipeline only cleans work and project folders).
- The check at upload uses `RenamePlanner.check` (names, duplicates, empty), so a malformed mapping is refused up front. Conflicts that need the sources
  (package not found, class not found) can only appear after the job and are shown in the Rename tab.
- The automatic run never throws and never rebuilds with Maven; the job status is unaffected. The user can still preview and apply by hand afterwards.
