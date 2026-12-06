# Proposal

## Why

A job's results are spread over several tabs and report files. To review a job, share its outcome or attach it to an approval, users have to collect the pieces by hand. One report file for a job removes that work and makes before-and-after results of a re-run easy to share.

## What Changes

- A finished job can produce a single report, as an HTML page or as JSON, covering the job facts, analysis, decompilation counts, build and validation results, repairs and source fixes applied, similarity summary, dependencies, warnings and the previous-run comparison.
- The report never contains decompiled source code: repair and fix entries list the rule, class or file and line, but not the code before or after.
- The report is built only from results already stored for the job, with no network access and no new processing.
- The job page offers "Report (HTML)" and "Report (JSON)" downloads for finished jobs.

Out of scope: including source code or the project files, the on-demand engine comparison and the rename plan (they are not stored with the job), exports in other formats, and sharing or emailing a report.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `job-api`: a job report endpoint.
- `web-ui`: report download actions on the job page.

## Impact

- Backend: one endpoint and a plain-code report builder; no schema change, no new dependency.
- UI: the job page header and the API service.
- Audit: each report download is recorded as an audit event.
- Verification: unit tests for the builder (sections, escaping, no source code, missing reports, caps), UI tests, `mvn -B package`, and a real download against a finished job.
