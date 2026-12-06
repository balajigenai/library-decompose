# Design

## Context

The shared pager only emits page and size changes; each screen owns requests and address state (see the archived uniform-pagination change). Page size is read from the address and falls back to 20.

## Goals / Non-Goals

**Goals:** remember the chosen size per list; allow direct entry of a page number; keep the pager presentation-only.

**Non-Goals:** remembering page, filter or search; any server-side storage.

## Decisions

- Store the chosen size per list under separate browser-storage keys for Jobs, Classes and Dependencies. Helpers live next to the other address helpers so screens share one rule: a valid size in the address wins; otherwise the stored size if it is one of 20, 50, 100; otherwise 20.
- A size is saved when the user selects it in the pager, before the address changes, so removing `size` from the address (when 20 is chosen) does not bring back an older stored value.
- All storage reads and writes are guarded; if storage is unavailable or holds an invalid value, behaviour is exactly the current default.
- The pager gets a "Go to page" number field with a Go button, shown only when there are eight or more pages. Submitting a whole number emits a page change; numbers below 1 or above the page count are clamped to the first or last page; empty or non-numeric input does nothing; entering the current page does nothing. It is a form so Enter submits.
- The pager stays free of storage and routing: the screens call the storage helpers when handling the size change.

## Risks / Trade-offs

- A remembered size means two people sharing a machine share the preference; it is per browser, not per user.
- An address that omits `size` can show a size other than 20 on a browser with a stored preference; links that must be exact should include `size`.

## Migration Plan

None; there is no stored data to migrate. Rollback removes the helpers and the field; stored values are then ignored.
