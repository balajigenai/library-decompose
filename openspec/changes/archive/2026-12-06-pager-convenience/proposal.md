# Proposal

## Why

Users who prefer 50 or 100 rows must pick that size again on every visit, and on lists with many pages the numbered buttons cannot reach an arbitrary page quickly.

## What Changes

- Remember the page size chosen on each list (Jobs, Classes, Dependencies) in the browser and use it when the address has no `size`.
- Add a "Go to page" entry to the pager when a list has eight or more pages (the point at which numbered pages start to be hidden).

Out of scope: backend or API changes, remembering filters, search or page position, storing anything outside the browser, changes to the supported sizes (20, 50, 100) or the default of 20.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `list-pagination`: remembered page size and direct page entry.

## Impact

- Affected UI: the shared pager and the Jobs and job-detail screens.
- API, database, dependencies: none.
- Verification: unit tests for the pager entry, remembered size and address precedence; full UI tests and production build; browser check for keyboard use, themes and narrow width, and with browser storage blocked.
