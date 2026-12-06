# Proposal

## Why

When a job ends with dependencies that could not be identified, or identified wrongly, the only remedy today is to fix the generated pom by hand after download. Users usually know the right coordinates (from their own build files or the original vendor documentation). Letting them state those coordinates on the job, and re-run, makes the shipped pom and the validation build use them.

## What Changes

- The Dependencies tab of a partially successful or failed job offers an editor: correct the coordinates of a listed dependency, add one that was missed, or exclude one that is wrong.
- The corrections are saved with the job (a small file next to the job's reports) and applied on every re-run, after automatic analysis and before the resolver and the pom generator.
- "Save and re-run" saves the corrections and starts the existing re-run.
- A corrected dependency is recorded as user-supplied (method `USER_OVERRIDE`, confidence `CONFIRMED`) with evidence saying so, so the Dependencies tab and the report show where it came from.

Out of scope: downloading artifacts, changing the approved repository, editing JDK entries, bulk import of a pom, and editing completed jobs (only jobs that can be re-run).

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `job-api`: read and replace a job's dependency corrections.
- `web-ui`: the dependency editor on the job page.

## Impact

- Backend: a plain-code overrides class (validation, apply, read/write), two endpoints, one hook in the pipeline; no schema change, no new dependency.
- UI: Dependencies tab and API service.
- Audit: saving corrections is recorded as an audit event.
- Licence gate and the local-only rule are untouched: nothing is fetched; a corrected dependency is only "resolved" when it is already in the approved local repository.
- Verification: unit tests for the overrides class, UI tests, `mvn -B package`, and a real re-run.
