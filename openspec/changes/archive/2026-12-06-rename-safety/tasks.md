## 1. Planner and service
- [x] 1.1 Package-not-found and letter-case conflicts, Serializable and JPA warnings, packages and retrace in the plan (4 new unit tests, 12 pass)
- [ ] 1.2 `RenameService` writes retrace.txt, `/rename/retrace` endpoint (written, not compiled here; needs `mvn -B package`, extend RenameServiceTest)
## 2. UI
- [x] 2.1 Package list and name-list download in the Rename tab (build clean, 80 existing UI tests pass; no new spec yet)
## 3. Verification
- [ ] 3.1 Run a real job: preview a prefix rename, apply, download retrace.txt, compare with the renamed sources
