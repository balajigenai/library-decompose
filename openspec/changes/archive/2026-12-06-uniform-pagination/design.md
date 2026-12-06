# Design

## Context

See proposal.md and `specs/list-pagination/spec.md`. The UI uses Angular hash routing. Jobs are owned by `JobsComponent`; Classes and Dependencies share `JobDetailComponent`. The classes API response includes total pages, while the Dependencies response includes page, size, and total elements but no total-page count. The shared `PagerComponent` is being introduced by the active `classes-pagination` change.

## Goals / Non-Goals

**Goals:**
- Keep paging controls presentation-only; each screen remains responsible for its API request and URL state.
- Preserve independent Jobs, Classes, and Dependencies state, including each list's filters and search.
- Resolve stale page addresses using response metadata without changing API contracts.

**Non-Goals:**
- Add server-side class filtering or change the current page-local Classes filters.
- Change API response shapes, database schema, or result archive contents.

## Decisions

- Reuse `PagerComponent` for all three lists. `JobsComponent` and `JobDetailComponent` own the selected page, size, filters, and requests; the shared component emits page and size changes without making API calls.
- Use Angular Router query parameters for list state. Jobs uses its own page, size, status, and search values. The job-detail route records the active tab and keeps separate Classes and Dependencies paging values so switching tabs does not overwrite the other list's position.
- Page and size changes, and discrete status-filter changes, create navigable URL state. Search changes update the URL after the existing debounce and replace the current history entry to avoid one entry per keystroke. Restoring query parameters through Back or reload restores the matching list state.
- Offer 20, 50, and 100 items on every list, with 20 as the initial size unless the URL already contains a supported size. A change to a list's filter, search, or size resets that list to page index 0.
- Preserve the existing filtering scope. Jobs status and search continue to use the Jobs API. Classes status and class-name filters continue to filter only the fetched page; either change resets the Classes request to page 0. The displayed range remains based on the server-paged inventory rather than the locally filtered row count.
- Derive the Dependencies page count as `ceil(totalElements / size)` from its existing response. If response metadata shows that the requested page is past the end, request the last valid page and replace the stale page value in the URL. For an empty list, use page 0 and the `0 of 0` range.
- Keep requests latest-wins by cancelling or superseding older requests when the route state changes, so a slower earlier response cannot replace the selected page.

An alternative was to use one `page` and `size` pair for the active job-detail tab. That would make switching between Classes and Dependencies overwrite state, so the query state is namespaced per list instead. Moving URL and data-fetching logic into `PagerComponent` was also rejected because it would couple presentation to routes and APIs.

- In the address, `page` is 1-based (page 1 is omitted) and `size` is omitted when it is 20, so default views have clean links. Parsing and formatting live in `list-state.ts`; unsupported values fall back to the defaults.

## Risks / Trade-offs

- Classes filters remain page-local, so their visible row count can be smaller than the pager's server range. Keep the existing “All on this page” wording and calculate the range from response metadata.
- URL state for search values can make addresses longer. Keep existing search debounce behavior and replace history entries for settled input.
- A page may become invalid after a list changes. Use response totals to retry the last valid page, update the URL with replacement navigation, and handle an empty list as page 0.
- `classes-pagination` currently specifies an initial page size of 50. The confirmed uniform behavior changes the initial size to 20 for Classes as well; the uniform requirement takes precedence when this follow-up is implemented.

## Migration Plan

No backend, database, or archive migration is needed. Apply after the shared pager and Classes integration from `classes-pagination` are reviewed and verified. Rollback consists of restoring each screen's previous in-memory pagination state and inline controls; API contracts remain unchanged.
