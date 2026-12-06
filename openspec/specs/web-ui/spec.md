# web-ui Specification

## Purpose

Defines reusable, accessible pagination behavior for browsing paged data in the web interface, starting with the Classes tab on a job detail page.

## Requirements

### Requirement: Paginated lists provide compact page navigation
The web interface SHALL provide page-number navigation with first, previous, next, and last controls, and SHALL omit navigation controls when there are zero or one pages.

#### Scenario: All page numbers fit
- **WHEN** a paginated list has between two and seven pages
- **THEN** the pager shows each page number and first, previous, next, and last controls

#### Scenario: Page numbers exceed the compact limit
- **WHEN** a paginated list has more than seven pages
- **THEN** the pager shows a compact selection of page numbers with ellipses wherever page numbers are omitted

#### Scenario: Current page and boundaries are identified
- **WHEN** a paginated list has multiple pages
- **THEN** the current page is identified with `aria-current="page"`, and first/previous and next/last controls are unavailable at their respective boundaries

#### Scenario: Navigation controls are unnecessary
- **WHEN** a paginated list has zero or one page
- **THEN** no page-navigation buttons or numbered page buttons are shown

### Requirement: Page size and page range are communicated
The web interface SHALL let users select 20, 50, or 100 rows per page and show the displayed item range and total count.

#### Scenario: The default size is 20
- **WHEN** the Classes tab first loads
- **THEN** the first request uses size 20 and the selector shows 20

#### Scenario: A full page is displayed
- **WHEN** the current page is page 2 (zero-based), the selected size is 50, and the total is 230
- **THEN** the pager shows the range `101–150 of 230`

#### Scenario: The final page is partial
- **WHEN** the current page is page 4, the selected size is 50, and the total is 230
- **THEN** the pager shows the range `201–230 of 230`

#### Scenario: The list is empty
- **WHEN** the total number of rows is zero
- **THEN** the pager shows `0 of 0` without implying that any row is displayed

### Requirement: Pager changes load the correct first page
The Classes tab SHALL request class data using the selected page and page size through the existing API parameters, and SHALL return to the first page when page size or status filter changes.

#### Scenario: Page size changes
- **WHEN** the user selects a different supported page size on any page
- **THEN** the Classes tab requests the first page (API page index 0) using that size in the existing `size` parameter

#### Scenario: Status filter changes
- **WHEN** the user changes the status filter on any page
- **THEN** the Classes tab requests the first page (API page index 0) using the current page size and applies the selected filter to the returned page

#### Scenario: A page is selected
- **WHEN** the user selects a page number or a first, previous, next, or last control
- **THEN** the Classes tab requests that page using the current page size in the existing `page` and `size` parameters

### Requirement: Pager controls remain accessible and usable across themes and widths
Pager controls SHALL be operable by keyboard, expose the current page to assistive technology, remain visibly focused, and remain usable in light and dark themes and narrow windows.

#### Scenario: Keyboard operation
- **WHEN** a user navigates the pager using the keyboard
- **THEN** each available navigation control and the page-size selector can receive visible focus and be operated without a pointer

#### Scenario: Narrow window or dark theme
- **WHEN** the pager is shown in a narrow window or a dark theme
- **THEN** its controls and range remain readable and usable without obscured controls or page content

#### Scenario: Selector shows the active size
- **WHEN** the Classes tab first loads
- **THEN** the rows-per-page selector shows the size used by the request
