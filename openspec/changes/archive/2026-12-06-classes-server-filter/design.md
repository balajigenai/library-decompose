# Design

## Context

The class list endpoint pages the whole inventory of a job without sorting. The Classes tab filters the returned rows in the browser. Job search already uses optional `status` and `q` parameters and a LIKE pattern helper that removes user-typed wildcards.

## Goals / Non-Goals

**Goals:**
- Filter the full inventory by decompilation status and class name before paging.
- Give the list a stable order.
- Keep calls without the new parameters working unchanged.

**Non-Goals:**
- Filtering Dependencies, new filter fields, response changes, schema changes.

## Decisions

- Add optional `status` and `q` query parameters to the class list endpoint. `q` is a case-insensitive "contains" match on the class name, using the existing pattern helper so `%`, `_` and `\` typed by the user cannot widen the search (so a name containing `_` is matched without it, as in job search).
- `status` accepts one of SUCCESS, PARTIAL, FAILED or MISSING (case-insensitive). Anything else returns 400 with the code BAD_STATUS and the common error body. An empty value means no status filter.
- Add one repository query that applies the owner-checked job, the optional status and the name pattern, ordered by class name. The existing job lookup still checks that the job belongs to the caller before any query runs.
- The UI passes `cstatus` and `cq` straight through. The Classes request key includes the search value, so a settled search triggers a request for page 0. The debounce and history behaviour from the uniform pager are unchanged.
- The page-local filtering in the Classes tab is removed; the table shows the rows the API returns.
- Out-of-range handling is unchanged and now uses the filtered total.

## Risks / Trade-offs

- A name search is a LIKE scan over one job's rows; inventories are per job and small enough for this. No index is added.
- Stable ordering changes which rows appear on a given page compared with the old unsorted behaviour. That is intended.
- The new query runs only against PostgreSQL in a real start, so it must be exercised by hand or in the app test run, not just in unit tests.

## Migration Plan

No migration. Deploy backend and UI together; an old UI keeps working against the new API because the parameters are optional. Rollback restores the previous endpoint and page-local filtering.
