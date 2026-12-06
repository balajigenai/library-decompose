## Why
A rename could only be set up after the job finished, and a class row with a full name (`com.neu.Widget`) gave the unhelpful "Invalid class name".

## What changes
- The upload form accepts an optional rename mapping file (.json, max 256 KB). It is checked at upload (400 `BAD_RENAME_MAPPING`), stored as
  `rename-on-complete.json` in the job folder, and applied by the worker after a COMPLETED or PARTIAL_SUCCESS job, without the Maven rebuild.
- The result or the conflicts go to `rename/plan.json`; a conflict never fails the job or touches `result.zip`. `GET /api/v1/jobs/{id}/rename/plan`
  returns it and the Rename tab shows it when opened.
- A class row with a dotted new name gets a clear message ("enter the new simple name only") in the planner and as a hint in the Rename tab.

## Impact
`JobController` (new part and endpoint), `JobIntakeService`, `JobProcessor` (new constructor argument), `RenameService`, `RenamePlanner.check`,
`upload.component.ts`, `rename.component.ts`, `api.service.ts`. No schema change, no network.
