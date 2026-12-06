## Why
Renaming packages and classes is text-based, so some mistakes pass silently: a mistyped package name changes nothing, a rename can break serialized data or
database names, and after a rename nobody can map old stack traces and logs to the new names.

## What changes
- A package rename whose old name matches no package or resource folder in the project is a conflict (the apply step stops).
- Two files that would differ only by letter case are a conflict (they collide on Windows and macOS).
- New warnings: renamed classes that implement Serializable; renamed JPA entities without @Table.
- The plan lists the packages that change and counts the classes that get a new fully qualified name.
- Apply also writes `rename/retrace.txt` (`old.Fqn -> new.Fqn`, one per class); `GET /api/v1/jobs/{id}/rename/retrace` serves it; the Rename tab shows the
  package list and a download button.

Not in this change: bytecode-level remapping, ProGuard/R8 mapping import, name suggestions, making the Maven rebuild the default.

## Impact
`RenamePlanner` (Plan gains `packages`, `retrace`), `RenameService`, `JobController`, `rename.component.ts`, `api.service.ts`. No new dependency, no network.
