# Proposal

## Why

A job that ends partially successful or failed can only be improved today by uploading the JAR again and starting a new job. Repair rules and source fixes keep improving, and some jobs were submitted with repair switched off, so users want to run the existing job again with repair on and see whether the result got better.

## What Changes

- A finished job that is partially successful or failed can be re-run from the JAR already stored for it, with repair switched on and no new upload.
- The re-run replaces the job's results and returns the job to the queue like a new run. The licence approval recorded for the job is unchanged and no new input is accepted.
- Before the re-run replaces the results, the job's previous outcome (status, build status, compile error count) is kept so the Validation tab can show "before → after".
- The Validation tab offers a "Re-run with repair" action for eligible jobs.

Out of scope: re-running only the repair step without the earlier stages, keeping the previous results or sources, changing the licence gate, re-running completed or cancelled jobs, and any change to repair rules themselves.

## Capabilities

### New Capabilities

- `job-api`: Re-running a finished job and reading its previous outcome.

### Modified Capabilities

- `web-ui`: The Validation tab can start a re-run and shows the before and after result.

## Impact

- Backend: two job endpoints, one job service method and a small helper; no schema change and no new dependency.
- UI: the Validation tab and the API service.
- Audit: a re-run is recorded as an audit event.
- Verification: unit tests for the eligibility rule and the previous-outcome summary, UI tests, `mvn -B package`, and one real re-run against PostgreSQL (the endpoint and queue are not covered by plain unit tests).
