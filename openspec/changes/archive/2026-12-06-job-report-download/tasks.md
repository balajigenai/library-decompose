# Tasks

## 1. Backend

- [x] 1.1 Add the report builder (JSON structure and HTML rendering) as plain code and unit-test it: all sections present, missing sections listed, errors capped with the total reported, source lines dropped from fixes, HTML escaping, previous-run section. Verify with `mvn -B -Dtest=JobReportBuilderTest test`.
- [ ] 1.2 Add the job report endpoint (finished jobs only, html or json, attachment name, audit event) that reads the stored reports and uses the builder. Verify with `mvn -B package`, then start the app and download both formats for a finished job.

## 2. UI

- [x] 2.1 Add the API call and the two download buttons for finished jobs with the shared error handling. Add tests. Verify with `npm test -- --watch=false` from `web/`.

## 3. Documentation and verification

- [ ] 3.1 Update `web/README.md` and the API notes; run `npm test -- --watch=false` and `npm run build` from `web/`; record the manual check (open the HTML report in light and dark mode, check the JSON, confirm no source code appears).

Notes: 1.1 was run standalone (6 cases pass with a small JUnit stand-in); the HTML was rendered in light and dark mode. 2.1: 60 UI tests and a clean production build in a scratch copy. 1.2 (endpoint) is written but not compiled or run; it needs `mvn -B package` and a real download. 3.1 stays open.
