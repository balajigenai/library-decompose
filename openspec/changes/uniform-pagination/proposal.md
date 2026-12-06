# Proposal

## Why

Jobs, Classes, and Dependencies currently use different paging controls and keep paging state only in component memory. A consistent pager and URL-backed list state will make navigation predictable and let users reload or revisit the same filtered page.

## What Changes

- Use the same pager controls, range display, and 20/50/100 page-size options on Jobs, Classes, and Dependencies, with 20 as the initial size for each.
- Keep each list's page, size, filters, and search independent in the URL so reloads, tab changes, and browser history restore the relevant list state.
- Reset a list to its first page when its filter, search term, or page size changes; debounce search-state updates without adding a history entry for every keystroke.
- When a requested page is no longer valid, show the last valid page and correct the URL without adding a history entry; use page 0 for an empty list.
- Preserve existing filter scope: Jobs filters and search use the existing API; Classes status and class-name filters remain limited to the currently loaded page; Dependencies has no filters.

Out of scope: backend or database changes, filtering the full Classes inventory server-side, changes to reconstruction behavior, and changes to API response contracts.

## Capabilities

### New Capabilities

- `list-pagination`: Consistent pager controls, paging state, and navigation behavior for the UI's paged lists.

### Modified Capabilities

None.

## Impact

- Affected UI: Jobs, the Classes and Dependencies tabs, and a shared pager.
- API: no contract changes; use existing page, size, status, and search parameters.
- Dependencies and database: none.
- Verification: focused tests for navigation, URL state, filters, page-size changes, and out-of-range pages; full UI tests and production build; browser checks for keyboard use, themes, and narrow widths.
