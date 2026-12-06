# Tasks

## 1. Remembered page size

- [x] 1.1 Add guarded storage helpers and resolve the effective size as address, then stored value, then 20; save the size when the user picks one on Jobs, Classes and Dependencies, with separate keys per list. Add tests for precedence, invalid stored values, unavailable storage and independence between lists. Verify with `npm test -- --watch=false` from `web/`.

## 2. Go to page

- [x] 2.1 Add the "Go to page" field to the pager for eight or more pages with clamping, ignoring invalid or unchanged input, and keyboard use. Add pager tests. Verify with `npm test -- --watch=false` from `web/`.

## 3. Documentation and verification

- [ ] 3.1 Update `web/README.md`; run `npm test -- --watch=false` and `npm run build` from `web/`; record the browser check (keyboard, light and dark themes, narrow width, storage blocked).

Notes: 1.1 and 2.1 verified with 50 passing UI tests and a clean production build (scratch copy). 3.1 stays open until the browser check is done.
