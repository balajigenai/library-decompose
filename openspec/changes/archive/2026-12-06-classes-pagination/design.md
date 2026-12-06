# Design

## Context

See proposal.md for motivation. The job detail view currently renders class paging inline and calls `ApiService.classes(id, page)`; that service defaulted the request size to 50 (now 20). The class response already includes zero-based `page`, `size`, `totalElements`, and `totalPages`. The existing status and class-name filters operate on the returned page in the browser. Shared styles provide theme colors and visible `:focus-visible` outlines.

## Goals / Non-Goals

**Goals:**
- Keep page-window and range presentation independent of data loading so the pager can be reused by another tab.
- Preserve the current local filter behavior while ensuring status changes return to the first class page.
- Keep page size in the existing classes request and honor the API's response metadata.

**Non-Goals:**
- Applying status or class-name filters across the entire server-side inventory.
- Changing how Dependencies are loaded or paged in this change.

## Decisions

- Reuse `ApiService.classes`, its existing `Page<ClassItem>` response, the job detail view, and the shared theme/focus styles. Add a standalone shared pager that receives the current zero-based page, page size, total count, and page count, and emits page or size changes; data fetching remains with the host view.
- Set the initial page size to 20 (changed from 50 by request; the Classes request and the selector both start at 20). Offer only 20, 50, and 100. On size selection or status-filter change, the host requests API page index 0; page navigation requests the selected zero-based index with the current size.
- Show all page numbers for up to seven pages. For larger sets, show the first and last pages and a small window around the current page, with non-interactive ellipses for omitted ranges. Disable boundary navigation controls. Hide navigation controls for zero or one page while retaining the range and size selector.
- Calculate the displayed range from response metadata: the first item is `page × size + 1`, the last is the lesser of `(page + 1) × size` and `totalElements`; show `0 of 0` when the total is zero. Keep the existing status selector's current-page filtering behavior; the range describes the server-paged inventory, not the locally filtered subset.
- The rows-per-page selector marks the option equal to the active size as selected (`[selected]` on each option), not `[value]` on the select. The options are rendered after the select's value is bound, so a `[value]` binding leaves the first option (20) showing on first load while the request used 50.
- Use native buttons and a native select, a labeled navigation region, `aria-current="page"` for the current number, and existing theme and visible-focus tokens. Allow controls to wrap at narrow widths rather than requiring horizontal scrolling.
- Keep Dependencies on its current inline pager for now. The shared component's input/output boundary allows a later change to adopt it without coupling pagination state to the Classes tab.

Alternatives considered: keeping navigation inline would duplicate behavior when Dependencies adopts it; moving API calls into the shared component would couple it to one endpoint and response type. Neither is as reusable as a presentation component with host-owned fetching.

## Risks / Trade-offs

- [The status filter remains limited to the currently fetched page, so its displayed rows may not fill the reported server range.] → Preserve the existing “All on this page” semantics and make the range consistently describe the unfiltered server page; global filtering requires a separate API change.
- [A compact page window can make distant pages less immediately visible.] → Always retain first and last page numbers, indicate omitted ranges with ellipses, and provide first/last controls.
- [Rapid page requests could complete out of order.] → Ensure the host displays data corresponding to the latest requested page, using the existing request flow or canceling superseded requests if necessary.

## Migration Plan

No backend, database, or result archive migration is needed. Replace the Classes tab's inline pager with the shared component; rollback consists of restoring the existing inline controls and request wiring.
