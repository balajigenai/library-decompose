# Tasks

## 1. Shared pager

- [x] 1.1 Add a data-agnostic pager with page metadata inputs and page/size change outputs; verify it renders the range, supported sizes, all pages through seven, compact page numbers with ellipses above seven, and no navigation buttons for zero or one page.
- [x] 1.2 Add focused pager tests for first/last and previous/next boundaries, current-page `aria-current`, keyboard focusability, and empty and partial final-page ranges; verify with `npm test -- --watch=false` from `web/`.

## 2. Classes integration and finish

- [x] 2.1 Integrate the shared pager into the Classes tab and pass its current page, size, total, and page count; verify page changes request the selected page and size through `ApiService.classes`.
- [x] 2.2 Track a selected size (initially 20), pass it to the existing `size` API parameter, and reset to API page index 0 on size or status-filter changes; verify tests cover both resets and the existing current-page filter behavior.
- [ ] 2.3 Verify the integrated pager in light and dark themes, at a narrow window width, and using only the keyboard; confirm controls remain visible, usable, and visibly focused.
- [ ] 2.4 Update `web/README.md` to document Classes page sizes, range/navigation, and the current-page status filter; verify the complete UI test suite with `npm test -- --watch=false` and production compilation with `npm run build` from `web/`.
- [x] 2.5 Fix: the rows-per-page selector shows the size used by the request on first load (it showed the first option while a different size was requested); verified by pager and Classes-tab tests that fail on the old template and pass now.
