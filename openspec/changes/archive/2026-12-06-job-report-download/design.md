# Design

## Context

Each run writes JSON reports (analysis, decompilation, validation, dependencies, equivalence, summary) next to the project, and a re-run keeps a small previous-run file. The job record holds status, timestamps, engine and the licence basis and approval reference. A finished job's downloads already require the owner.

## Goals / Non-Goals

**Goals:** one self-contained report per finished job; safe to share because it holds no source code; works with the reports that exist, even when some are missing.

**Non-Goals:** other formats, source code, on-demand results.

## Decisions

- A plain-code builder takes the job facts and the stored reports as parsed JSON and returns a report as nested maps; a second function renders those maps as an HTML page. Both are free of Spring and the file system so they can be unit-tested.
- Sections: job, analysis, decompilation, validation (build result, error count, up to 200 compiler errors with file, line, message and hint), repairs, source fixes, similarity summary, dependencies, previous run, warnings. A section whose report is missing is left out and named in a list of missing sections, so a reader can tell "none" from "not available".
- Repairs and source fixes keep the class or file, the engines or rule names, line numbers, whether the change was accepted and the reason. The before and after code lines stored in the fix report are dropped.
- The HTML page is a single file with inline styles that follow the reader's light or dark preference, no scripts and no external resources. Every value is escaped for HTML.
- Endpoint: GET on the job with a format of html (default) or json. Only finished jobs; a job still running returns the common 409 error. An unknown format returns 400. The response is an attachment named after the job.
- The job's licence basis and approval reference are included in the job section; they belong to the owner and are useful in an approval trail.
- Each download is recorded as an audit event for the caller and job.
- UI: two buttons in the job header for finished jobs, using the same blob download and error handling as the project download.

## Risks / Trade-offs

- Compiler error messages can quote identifiers from the JAR (class and method names). That is the same information the Validation tab shows, but it means a report should still be treated as confidential to the licensed work.
- Capping errors at 200 keeps the file small; the total count is always reported.
- Results come from the last run only, apart from the previous-run summary.

## Migration Plan

None. Rollback removes the endpoint and buttons.
