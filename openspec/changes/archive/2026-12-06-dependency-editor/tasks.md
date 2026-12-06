# Tasks

## 1. Backend

- [x] 1.1 Add the corrections class (parse, validate, apply, read and write file) as plain code and unit-test it: replace by coordinates, replace an entry without a group, add, exclude, JDK refused, invalid characters, duplicates, limit, empty file, unreadable file. Verify with `mvn -B -Dtest=DependencyOverridesTest test`.
- [ ] 1.2 Apply corrections in the pipeline before the resolver, and add the GET and PUT endpoints (owner only, re-runnable jobs, audit event). Verify with `mvn -B package`, then save corrections for a partial job through the API and re-run it.

## 2. UI

- [x] 2.1 Add the API calls and the editor on the Dependencies tab (per-row Edit, add, exclude, save and re-run, error handling, keyboard use). Add tests. Verify with `npm test -- --watch=false` from `web/`.

## 3. Documentation and verification

- [ ] 3.1 Update `web/README.md` and the API notes; run `npm test -- --watch=false` and `npm run build` from `web/`; record the manual check (light and dark, keyboard only, narrow window, a real re-run showing the corrected dependency).

Notes: 1.1 run standalone with a small JUnit stand-in (20 cases pass). 2.1: 80 UI tests (15 new) and a clean production build in a scratch copy; the editor was also driven in a browser with mocked API calls in light and dark (narrow) and the saved payload checked. 1.2 (pipeline hook and endpoints) is written but not compiled or run; it needs `mvn -B package` and a real re-run. 3.1 stays open.
