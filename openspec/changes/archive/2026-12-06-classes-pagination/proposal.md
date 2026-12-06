# Proposal

## Why

The Classes tab currently exposes only Previous/Next navigation and a page summary, making large class inventories cumbersome to browse and preventing users from choosing a useful page size. A shared, accessible pager will make navigation clearer while preserving the existing API contract.

## What Changes

- Replace the Classes tab's current pager with a shared pager that offers numbered pages, ellipses for larger page counts, first/previous/next/last controls, a 20/50/100 rows-per-page selector, and an item-range summary.
- Use the existing classes endpoint `page` and `size` parameters; reset to the first page when page size or the existing status filter changes.
- Keep the pager keyboard accessible, responsive in narrow windows, and styled for light and dark themes.
- Keep the Dependencies tab unchanged in this change; the shared component will be available for it to reuse later.
- Out of scope: other screens, backend or API changes, server-side status filtering, and changes to Dependencies pagination behavior.

## Capabilities

### New Capabilities

- `web-ui`: Shared pagination behavior and its use for the Classes tab.

### Modified Capabilities

- None.

## Impact

- Affected UI: the job detail Classes tab and a new reusable pager component.
- API: no contract change; the UI will use the existing `page` and `size` parameters.
- Dependencies and database: none.
- Verification: focused UI tests for page ranges, page-window/ellipsis behavior, boundary controls, size/filter resets, accessibility attributes, and empty/single-page behavior; run the Angular test suite and production build, with a browser check at narrow width and in light/dark themes.
