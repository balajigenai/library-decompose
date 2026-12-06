# Tasks

## 1. Backend

- [x] 1.1 Add the eligibility rule and the previous-outcome summary as plain code and unit-test them (eligible states, refused states, summary with and without a validation report). Verify with `mvn -B -Dtest=RerunPolicyTest test`.
- [ ] 1.2 Add the job service method that re-queues an eligible job (reset fields, repair on, owner check), the re-run endpoint with stored-JAR check, previous-outcome snapshot and audit event, and the previous-outcome endpoint. Verify with `mvn -B package`, then start the app, re-run a partially successful job and request the previous outcome.

## 2. UI

- [x] 2.1 Add the API calls and the Validation tab action with before and after display, state reset and polling. Add tests. Verify with `npm test -- --watch=false` from `web/`.

## 3. Documentation and verification

- [ ] 3.1 Update `web/README.md` and the API notes; run `npm test -- --watch=false` and `npm run build` from `web/`; record the manual check (re-run a partial job, watch it finish, see before and after).

Notes: 1.1 was run standalone against the real helper class with a small JUnit shim (5 cases pass); run `mvn -B -Dtest=RerunPolicyTest test` to confirm with JUnit. 2.1: 56 UI tests and a clean production build in a scratch copy. 1.2 (service method, endpoints) is written but not compiled or run: it needs `mvn -B package` and a real re-run. 3.1 stays open.
