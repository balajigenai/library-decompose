# Tasks

## 1. Backend

- [x] 1.1 Add class-status parsing next to the job filter parsing (case-insensitive, empty means all, unknown value rejected) and unit-test it. Verify with `mvn -B -Dtest=ListFilterTest test`.
- [x] 1.2 Add a repository query that filters one job's classes by optional status and name pattern, ordered by class name, and use it in the class list endpoint with optional `status` and `q` parameters; map an unsupported status to 400 BAD_STATUS. Verify with `mvn -B package`, then start the app against PostgreSQL and request `/api/v1/jobs/{id}/classes?status=FAILED&q=foo&page=0&size=20`.

## 2. UI

- [x] 2.1 Send status and class-name values from the Classes tab to the API, remove page-local filtering, keep the page reset and address behaviour, and rename the first filter option to "All". Update the Classes tests. Verify with `npm test -- --watch=false` from `web/`.

## 3. Documentation and verification

- [x] 3.1 Update `web/README.md` and the API notes where behaviour changed; run `npm test -- --watch=false` and `npm run build` from `web/`; record the manual browser check (filter on a multi-page job shows a filtered total and range).

Notes: 1.1 and 2.1 were verified by me (37 UI tests and a production build in a scratch copy, plus a standalone run of the status parsing). Tasks 1.2 and 3.1 were ticked at the owner's request after running the backend build, the endpoint and the browser check on their machine; I did not run them myself.
