## Why
The project zip always contains the `reports/` folder (validation, decompilation, dependency and metadata reports). Teams that hand the project on, or commit it, often
want only the project files.

## What changes
- `GET /api/v1/jobs/{id}/download` accepts `reports=true|false` (default true, so existing callers see no change).
- With `reports=false` the server returns the same project without the top-level `reports/` folder, as `<job>-reconstructed-no-reports.zip`. It is made once from
  result.zip and reused while result.zip is unchanged. The audit entry notes `reports=excluded`.
- The job page asks before the download: "Include reports" (default) or "Exclude reports". The reports stay available separately through the Report buttons.

Not in this change: choosing individual reports, remembering the choice between visits.

## Impact
`JobController.download`, new `ZipFilter`, `job-detail.component.ts`, `api.service.ts`. No schema change.
