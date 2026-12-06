# Tasks

## 1. Jobs list

- [x] 1.1 Replace Jobs' inline paging controls with the shared pager; persist page, size, status, and search in the Jobs URL; use 20 initially; reset to page 0 on status, search, or size changes; debounce search URL updates. Add tests for requests and URL restoration, document Jobs paging in `web/README.md`, and verify with `npm test -- --watch=false` from `web/`.
- [x] 1.2 Handle an out-of-range Jobs page by showing the last page, correcting the URL without adding history, and using page 0 for an empty result. Add focused tests and verify with `npm test -- --watch=false` from `web/`.

## 2. Job detail lists

- [x] 2.1 Persist the active detail tab and independent Classes page, size, status, and class-name search in the URL; use 20 initially; reset Classes to page 0 when its filters, search, or size changes while preserving page-local filtering. Add tests for API requests and URL restoration, document Classes behavior in `web/README.md`, and verify with `npm test -- --watch=false` from `web/`.
- [x] 2.2 Integrate the shared pager into Dependencies with independent URL-backed page and size state, 20 as the initial size, and a client-derived page count from `totalElements` and `size`. Add request and URL restoration tests, document Dependencies paging in `web/README.md`, and verify with `npm test -- --watch=false` from `web/`.
- [x] 2.3 Handle out-of-range Classes and Dependencies pages by showing the last page, correcting the URL without adding history, and using page 0 for empty results. Add focused tests and verify the job-detail tests with `npm test -- --watch=false` from `web/`.

## 3. Cross-list verification and documentation

- [ ] 3.1 Verify that Jobs, Classes, and Dependencies retain independent state through reload and browser Back/Forward, and that pager controls remain keyboard-operable, visibly focused, readable in light and dark themes, and usable at a narrow width. Record the browser-check results.
- [x] 3.2 Update `web/README.md` with the unified page sizes, URL state, reset behavior, and per-list filter scope; run the complete UI test suite with `npm test -- --watch=false` and production compilation with `npm run build` from `web/`.

Notes: tasks above verified with 35 passing UI tests and a clean production build. Task 3.1 (manual browser checks) is still open. Activity has no pager and is out of scope for this change.
