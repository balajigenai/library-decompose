## 1. Backend
- [x] 1.1 Planner message for dotted class names and `RenamePlanner.check` (2 unit tests; 14 planner tests pass)
- [ ] 1.2 Upload part `renameMapping`, intake check and storage, `JobProcessor` hook, `RenameService.applyPendingAfterJob`, `/rename/plan` (written, not compiled here; needs `mvn -B package`; add an intake and worker test)
## 2. UI
- [x] 2.1 Upload form field, Rename tab hint and automatic-result view (build clean; 83 UI tests pass, 3 new)
## 3. Verification
- [ ] 3.1 Real job with a mapping chosen at upload: result shown in the Rename tab, `renamed.zip` downloads; a conflicting mapping leaves the job COMPLETED
