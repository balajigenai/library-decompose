# Proposal

## Why

The Classes status and class-name filters only act on the rows already loaded for the current page. On a job with 230 classes, searching for a name finds matches from at most one page, while the pager still reports the unfiltered total. Users cannot find a class without paging through everything.

## What Changes

- The class list API accepts an optional status and an optional class-name search and applies them to the whole job inventory before paging, so totals, page counts and ranges describe the filtered result.
- The class list has a stable, documented order (by class name) so pages never repeat or skip rows.
- An unsupported status value is rejected with the common error body; omitting both filters behaves as before.
- The Classes tab sends its status and class-name values to the API instead of filtering the loaded page. The filter menu's first option is "All" instead of "All on this page".
- A changed status or search still returns the Classes list to page 0, and the values stay in the address as today.

Out of scope: filters on Dependencies or Jobs, new filter fields, changes to the response shape, database schema changes, and reconstruction behaviour.

## Capabilities

### New Capabilities

- `class-inventory-api`: Filtering and ordering of the paged class list returned for a job.

### Modified Capabilities

- `list-pagination`: Classes filters apply to the full inventory instead of the loaded page.
- `web-ui`: The Classes tab asks the API for filtered pages.

## Impact

- Backend: the class list endpoint and its repository query. No schema change, no new dependency.
- UI: the Classes tab and the API service call.
- API contract: two optional query parameters are added; the response shape is unchanged.
- Verification: unit tests for filter parsing, UI tests for requests and address state, `mvn -B package`, and a start against PostgreSQL to exercise the query (the query is not covered by plain unit tests).
