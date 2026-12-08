## Decisions
- Default stays "include", so scripts and the current behaviour do not change.
- Only the exact top-level `reports/` folder is dropped; `src/main/resources/reports/` or a file named `reports-old.txt` stay.
- The filtered zip is cached next to result.zip and rebuilt when result.zip is newer, so it expires and is deleted together with the job.
- The README inside the project still mentions the reports; the UI says so when reports are excluded rather than rewriting the README.
